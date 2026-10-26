package org.opencastproject.node.client;

import org.opencastproject.security.api.TrustedHttpClientException;

import org.apache.http.client.methods.HttpUriRequest;

/**
 * Hook for beans that need to change every request of {@link NodeHttpClient} before it is sent, e.g. to sign URLs
 * (the old client signed GET/HEAD requests with the URL signing service; that is not part of this module).
 */
public interface RequestCustomizer {

  /** @return the request to send, either the given one or a replacement */
  HttpUriRequest customize(HttpUriRequest request) throws TrustedHttpClientException;
}
