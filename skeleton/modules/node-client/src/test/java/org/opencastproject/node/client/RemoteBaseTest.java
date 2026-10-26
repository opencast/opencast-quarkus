package org.opencastproject.node.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.security.api.TrustedHttpClientException;
import org.opencastproject.serviceregistry.api.RemoteBase;
import org.opencastproject.serviceregistry.api.ServiceRegistration;
import org.opencastproject.serviceregistry.api.ServiceRegistry;

import org.apache.http.HttpResponse;
import org.apache.http.HttpVersion;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicStatusLine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.ConnectException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Behaviour of RemoteBase (now in opencast-common) with a fake registry and a scripted client: target selection in the
 * order given by the registry (by load), failover, and the mapping of failures to "no response".
 */
@org.junit.jupiter.api.Timeout(20)
class RemoteBaseTest {

  /** Maps request URL to a status (200, 503, ...) or to an exception to throw. */
  private final List<String> requested = new CopyOnWriteArrayList<>();
  private final List<HttpResponse> closed = new CopyOnWriteArrayList<>();
  private Function<String, Object> script = url -> 200;

  private final TrustedHttpClient client = new TrustedHttpClient() {
    @Override
    public HttpResponse execute(HttpUriRequest request) throws TrustedHttpClientException {
      String url = request.getURI().toString();
      requested.add(url);
      Object outcome = script.apply(url);
      if (outcome instanceof Exception) {
        throw new TrustedHttpClientException((Exception) outcome);
      }
      return new BasicHttpResponse(new BasicStatusLine(HttpVersion.HTTP_1_1, (Integer) outcome, "x"));
    }

    @Override
    public HttpResponse execute(HttpUriRequest request, int connectionTimeout, int socketTimeout)
        throws TrustedHttpClientException {
      return execute(request);
    }

    @Override
    public void close(HttpResponse response) throws IOException {
      closed.add(response);
    }
  };

  static class TestProxy extends RemoteBase {
    TestProxy() {
      super("org.opencastproject.test.svc");
    }

    HttpResponse call(String suffix, Integer... expected) {
      return expected.length == 0 ? getResponse(new HttpGet(suffix)) : getResponse(new HttpGet(suffix), expected);
    }

    <A> Optional<A> run(String suffix, Function<HttpResponse, Optional<A>> f) {
      return runRequest(new HttpGet(suffix), f);
    }
  }

  private static ServiceRegistration registration(String host, String path) {
    return (ServiceRegistration) Proxy.newProxyInstance(RemoteBaseTest.class.getClassLoader(),
        new Class<?>[] {ServiceRegistration.class}, (proxy, method, args) -> switch (method.getName()) {
          case "getHost" -> host;
          case "getPath" -> path;
          case "toString" -> host + path;
          default -> throw new UnsupportedOperationException(method.getName());
        });
  }

  /** A registry that only knows service registrations by load, in the order given (least loaded first). */
  private static ServiceRegistry registry(List<ServiceRegistration> byLoad) {
    return (ServiceRegistry) Proxy.newProxyInstance(RemoteBaseTest.class.getClassLoader(),
        new Class<?>[] {ServiceRegistry.class}, (proxy, method, args) -> {
          if (method.getName().equals("getServiceRegistrationsByLoad")) {
            assertEquals("org.opencastproject.test.svc", args[0]);
            return byLoad;
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }

  private TestProxy proxy(ServiceRegistration... byLoad) {
    var proxy = new TestProxy();
    proxy.setTrustedHttpClient(client);
    proxy.setRemoteServiceManager(registry(List.of(byLoad)));
    return proxy;
  }

  @AfterEach
  void clearInterrupt() {
    Thread.interrupted();
  }

  @Test
  void callsTheFirstHostByLoadAtTheInternalAlias() {
    var proxy = proxy(registration("https://a:8443", "/svc"), registration("https://b:8443", "/svc"));
    HttpResponse response = proxy.call("/extra/path.xml");
    assertEquals(200, response.getStatusLine().getStatusCode());
    assertEquals(List.of("https://a:8443/internal/svc/extra/path.xml"), requested);
  }

  @Test
  void withoutSuffixTheServiceRootIsCalled() {
    var proxy = proxy(registration("https://a:8443", "/svc"));
    proxy.call("");
    assertEquals(List.of("https://a:8443/internal/svc"), requested);
  }

  @Test
  void aServicePathThatIsAlreadyInternalIsNotPrefixedTwice() {
    var proxy = proxy(registration("https://a:8443", "/internal/svc"));
    proxy.call("/x");
    assertEquals(List.of("https://a:8443/internal/svc/x"), requested);
  }

  @Test
  void aSubclassCanKeepTheRegisteredPath() {
    var proxy = new TestProxy() {
      @Override
      protected String getRemotePath(ServiceRegistration service) {
        return service.getPath();
      }
    };
    proxy.setTrustedHttpClient(client);
    proxy.setRemoteServiceManager(registry(List.of(registration("https://a:8443", "/svc"))));
    proxy.call("/x");
    assertEquals(List.of("https://a:8443/svc/x"), requested);
  }

  @Test
  void failsOverToTheNextHostWhenTheFirstIsNotReachable() {
    script = url -> url.startsWith("https://a") ? new ConnectException("refused") : 200;
    var proxy = proxy(registration("https://a:8443", "/svc"), registration("https://b:8443", "/svc"));
    HttpResponse response = proxy.call("/x");
    assertEquals(200, response.getStatusLine().getStatusCode());
    assertEquals(List.of("https://a:8443/internal/svc/x", "https://b:8443/internal/svc/x"), requested);
  }

  @Test
  void failsOverWhenTheFirstHostIsUnavailable_503AndClosesTheRejectedResponse() {
    script = url -> url.startsWith("https://a") ? 503 : 200;
    var proxy = proxy(registration("https://a:8443", "/svc"), registration("https://b:8443", "/svc"));
    assertEquals(200, proxy.call("/x").getStatusLine().getStatusCode());
    assertEquals(1, closed.size());
    assertEquals(503, closed.get(0).getStatusLine().getStatusCode());
  }

  @Test
  void anExpectedStatusOtherThan200IsReturned() {
    script = url -> 201;
    var proxy = proxy(registration("https://a:8443", "/svc"));
    assertEquals(201, proxy.call("/x", 200, 201).getStatusLine().getStatusCode());
  }

  @Test
  void returnsNullWhenNoHostIsReachable() {
    script = url -> new ConnectException("refused");
    var proxy = proxy(registration("https://a:8443", "/svc"), registration("https://b:8443", "/svc"));
    assertNull(proxy.call("/x"));
    assertEquals(2, requested.size());
  }

  @Test
  void returnsNullWhenAHostAnswersWithAnUnexpectedStatus() {
    script = url -> 404;
    var proxy = proxy(registration("https://a:8443", "/svc"));
    assertNull(proxy.call("/x"));
    assertEquals(1, requested.size());
    assertEquals(1, closed.size());
  }

  @Test
  void waitsAndRetriesWhileAllHostsAreUnavailable_andGivesUpWhenInterrupted() {
    script = url -> 503;
    var proxy = proxy(registration("https://a:8443", "/svc"), registration("https://b:8443", "/svc"));
    Thread.currentThread().interrupt(); // the wait between the rounds ends at once
    assertNull(proxy.call("/x"));
    assertEquals(2, requested.size());
  }

  @Test
  void returnsNullWhenThereIsNoServiceOfThatTypeAndTheWaitIsInterrupted() {
    var proxy = proxy();
    Thread.currentThread().interrupt();
    assertNull(proxy.call("/x"));
    assertTrue(requested.isEmpty());
  }

  @Test
  void runRequestAppliesTheFunctionAndClosesTheResponse() {
    var proxy = proxy(registration("https://a:8443", "/svc"));
    Optional<Integer> result = proxy.run("/x", r -> Optional.of(r.getStatusLine().getStatusCode()));
    assertEquals(Optional.of(200), result);
    assertEquals(1, closed.size());
  }

  @Test
  void runRequestIsEmptyWithoutResponse() {
    script = url -> new ConnectException("refused");
    var proxy = proxy(registration("https://a:8443", "/svc"));
    assertEquals(Optional.empty(), proxy.run("/x", r -> Optional.of(1)));
  }

  @Test
  void theServiceTypeIsRequired() {
    var e = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
        () -> new RemoteBase(null) { });
    assertNotNull(e.getMessage());
  }
}
