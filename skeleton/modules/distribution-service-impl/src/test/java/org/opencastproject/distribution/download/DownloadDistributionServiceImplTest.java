/*
 * Licensed to The Apereo Foundation under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 *
 * The Apereo Foundation licenses this file to you under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License
 * at:
 *
 *   http://opensource.org/licenses/ecl2.txt
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.  See the
 * License for the specific language governing permissions and limitations under
 * the License.
 *
 */

package org.opencastproject.distribution.download;

import org.opencastproject.job.api.Job;
import org.opencastproject.job.api.JobBarrier;
import org.opencastproject.mediapackage.MediaPackage;
import org.opencastproject.mediapackage.MediaPackageElement;
import org.opencastproject.mediapackage.MediaPackageElementParser;
import org.opencastproject.mediapackage.MediaPackageParser;
import org.opencastproject.security.api.DefaultOrganization;
import org.opencastproject.security.api.JaxbRole;
import org.opencastproject.security.api.JaxbUser;
import org.opencastproject.security.api.Organization;
import org.opencastproject.security.api.OrganizationDirectoryService;
import org.opencastproject.security.api.SecurityService;
import org.opencastproject.security.api.TrustedHttpClient;
import org.opencastproject.security.api.User;
import org.opencastproject.security.api.UserDirectoryService;
import org.opencastproject.serviceregistry.api.IncidentService;
import org.opencastproject.serviceregistry.api.ServiceRegistry;
import org.opencastproject.serviceregistry.api.ServiceRegistryInMemoryImpl;
import org.opencastproject.util.UrlSupport;
import org.opencastproject.workspace.api.Workspace;

import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.http.HttpResponse;
import org.apache.http.StatusLine;
import org.apache.http.client.methods.HttpUriRequest;
import org.easymock.Capture;
import org.easymock.EasyMock;
import org.easymock.IAnswer;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public class DownloadDistributionServiceImplTest {

  private final Logger logger = LoggerFactory.getLogger(DownloadDistributionServiceImplTest.class);
  private DownloadDistributionServiceImpl service = null;
  private MediaPackage mp = null;
  private File distributionRoot = null;
  private ServiceRegistry serviceRegistry = null;
  private DefaultOrganization defaultOrganization;

  @Before
  public void setUp() throws Exception {
    final File mediaPackageRoot = new File(getClass().getResource("/mediapackage.xml").toURI()).getParentFile();
    mp = MediaPackageParser.getFromXml(IOUtils.toString(getClass().getResourceAsStream("/mediapackage.xml"), "UTF-8"));

    distributionRoot = new File(mediaPackageRoot, "static");
    service = new DownloadDistributionServiceImpl();

    StatusLine statusLine = EasyMock.createNiceMock(StatusLine.class);
    EasyMock.expect(statusLine.getStatusCode()).andReturn(200).anyTimes();
    EasyMock.replay(statusLine);

    HttpResponse response = EasyMock.createNiceMock(HttpResponse.class);
    EasyMock.expect(response.getStatusLine()).andReturn(statusLine).anyTimes();
    EasyMock.replay(response);

    final TrustedHttpClient httpClient = EasyMock.createNiceMock(TrustedHttpClient.class);
    EasyMock.expect(httpClient.execute((HttpUriRequest) EasyMock.anyObject())).andReturn(response).anyTimes();
    EasyMock.replay(httpClient);

    defaultOrganization = new DefaultOrganization();
    User anonymous = new JaxbUser("anonymous", "test", defaultOrganization,
            new JaxbRole(DefaultOrganization.DEFAULT_ORGANIZATION_ANONYMOUS, defaultOrganization));
    UserDirectoryService userDirectoryService = EasyMock.createMock(UserDirectoryService.class);
    EasyMock.expect(userDirectoryService.loadUser((String) EasyMock.anyObject())).andReturn(anonymous).anyTimes();
    EasyMock.replay(userDirectoryService);
    service.setUserDirectoryService(userDirectoryService);

    Organization organization = new DefaultOrganization();
    OrganizationDirectoryService organizationDirectoryService = EasyMock.createMock(OrganizationDirectoryService.class);
    EasyMock.expect(organizationDirectoryService.getOrganization((String) EasyMock.anyObject())).andReturn(organization)
            .anyTimes();
    EasyMock.replay(organizationDirectoryService);
    service.setOrganizationDirectoryService(organizationDirectoryService);

    SecurityService securityService = EasyMock.createNiceMock(SecurityService.class);
    EasyMock.expect(securityService.getUser()).andReturn(anonymous).anyTimes();
    EasyMock.expect(securityService.getOrganization()).andReturn(organization).anyTimes();
    EasyMock.replay(securityService);
    service.setSecurityService(securityService);

    serviceRegistry = new ServiceRegistryInMemoryImpl(service, securityService, userDirectoryService,
            organizationDirectoryService, EasyMock.createNiceMock(IncidentService.class));
    service.setServiceRegistry(serviceRegistry);
    service.setTrustedHttpClient(httpClient);

    final Workspace workspace = EasyMock.createNiceMock(Workspace.class);
    service.setWorkspace(workspace);

    EasyMock.expect(workspace.get((URI) EasyMock.anyObject())).andAnswer(new IAnswer<File>() {
      @Override
      public File answer() throws Throwable {
        final URI uri = (URI) EasyMock.getCurrentArguments()[0];
        final String[] pathElems = uri.getPath().split("/");
        final String file = pathElems[pathElems.length - 1];
        return new File(mediaPackageRoot, file);
      }
    }).anyTimes();
    final Capture<String> myId1 = Capture.newInstance();
    final Capture<String> myId2 = Capture.newInstance();
    final Capture<String> name = Capture.newInstance();
    final Capture<InputStream> in = Capture.newInstance();
    EasyMock.expect(workspace.put(EasyMock.capture(myId1), EasyMock.capture(myId2), EasyMock.capture(name),
            EasyMock.capture(in))).andAnswer(new IAnswer<URI>() {
              @Override
              public URI answer() throws Throwable {
                File file = new File(distributionRoot,
                        myId1.getValue() + "/" + myId2.getValue() + "/" + name.getValue());
                FileUtils.copyInputStreamToFile(in.getValue(), file);
                return file.toURI();
              }
            }).anyTimes();

    EasyMock.replay(workspace);

    SmallRyeConfig config = new SmallRyeConfigBuilder()
        .addDefaultInterceptors()
        .withMapping(DownloadDistributionConfig.class)
        .withDefaultValue("opencast.distribution-download.directory", distributionRoot.toString())
        .withDefaultValue("opencast.distribution-download.url", UrlSupport.DEFAULT_BASE_URL)
        .withDefaultValue("opencast.distribution-download.system-user", "opencast_system_account")
        .build();
    service.config = config.getConfigMapping(DownloadDistributionConfig.class);
    service.init();
  }

  @After
  public void tearDown() throws Exception {
    FileUtils.deleteDirectory(distributionRoot);
    ((ServiceRegistryInMemoryImpl) serviceRegistry).dispose();
  }

  @Test
  public void testPartialDistribution() throws Exception {
    // Distribute only some of the elements in the mediapackage
    Job job1 = service.distribute("engage-player", mp, "track-1");
    Job job2 = service.distribute("engage-player", mp, "catalog-1");
    Job job3 = service.distribute("oai-pmh", mp, "catalog-1");
    JobBarrier jobBarrier = new JobBarrier(null, serviceRegistry, 500, job1, job2, job3);
    jobBarrier.waitForJobs();

    File mpDir = new File(distributionRoot,
            Paths.get(defaultOrganization.getId(), "engage-player", mp.getIdentifier().toString()).toString());
    Assert.assertTrue(mpDir.exists());
    File mediaDir = new File(mpDir, "track-1");
    File metadataDir = new File(mpDir, "catalog-1");
    File attachmentsDir = new File(mpDir, "notes");
    Assert.assertTrue(mediaDir.exists());
    Assert.assertTrue(metadataDir.exists());
    Assert.assertFalse(attachmentsDir.exists());
    Assert.assertTrue(new File(mediaDir, "media.mov").exists()); // the filenames are changed to reflect the element ID
    Assert.assertTrue(new File(metadataDir, "dublincore.xml").exists());
    Assert.assertFalse(new File(metadataDir, "mpeg7.xml").exists());
    Assert.assertFalse(new File(attachmentsDir, "attachment.txt").exists());
  }

  @Test
  public void testRetractByOriginal() throws Exception {
    // Distribute the mediapackage and all of its elements
    Job job1 = service.distribute("engage-player", mp, "track-1");
    Job job2 = service.distribute("engage-player", mp, "catalog-1");
    Job job3 = service.distribute("engage-player", mp, "catalog-2");
    Job job4 = service.distribute("engage-player", mp, "notes");
    Job job5 = service.distribute("oai-pmh", mp, "track-1");
    JobBarrier jobBarrier = new JobBarrier(null, serviceRegistry, 500, job1, job2, job3, job4, job5);
    jobBarrier.waitForJobs();

    // Add the new elements to the mediapackage
    mp.add(MediaPackageElementParser.getFromXml(job1.getPayload()));
    mp.add(MediaPackageElementParser.getFromXml(job2.getPayload()));
    mp.add(MediaPackageElementParser.getFromXml(job3.getPayload()));
    mp.add(MediaPackageElementParser.getFromXml(job4.getPayload()));
    mp.add(MediaPackageElementParser.getFromXml(job5.getPayload()));

    File mpDir = new File(distributionRoot,
            Paths.get(defaultOrganization.getId(), "engage-player", mp.getIdentifier().toString()).toString());
    File mediaDir = new File(mpDir, "track-1");
    File metadata1Dir = new File(mpDir, "catalog-1");
    File metadata2Dir = new File(mpDir, "catalog-2");
    File attachmentsDir = new File(mpDir, "notes");
    Assert.assertTrue(mediaDir.exists());
    Assert.assertTrue(metadata1Dir.exists());
    Assert.assertTrue(metadata2Dir.exists());
    Assert.assertTrue(attachmentsDir.exists());
    Assert.assertTrue(new File(mediaDir, "media.mov").exists()); // the filenames are changed to reflect the element ID
    Assert.assertTrue(new File(metadata1Dir, "dublincore.xml").exists());
    Assert.assertTrue(new File(metadata2Dir, "mpeg7.xml").exists());
    Assert.assertTrue(new File(attachmentsDir, "attachment.txt").exists());

    // Now retract the mediapackage and ensure that the distributed files have been removed
    Job job6 = service.retract("engage-player", mp, "track-1");
    Job job7 = service.retract("engage-player", mp, "catalog-1");
    Job job8 = service.retract("engage-player", mp, "catalog-2");
    Job job9 = service.retract("engage-player", mp, "notes");
    jobBarrier = new JobBarrier(null, serviceRegistry, 500, job6, job7, job8, job9);
    jobBarrier.waitForJobs();

    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("track-1")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("catalog-1")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("catalog-2")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("notes")).isFile());
    Assert.assertTrue(service.getDistributionFile("oai-pmh", mp, mp.getElementById("track-1")).isFile());
  }

  @Test
  public void testRetractByDistributed() throws Exception {
    int elementCount = mp.getElements().length;

    // Distribute the mediapackage and all of its elements
    Job job1 = service.distribute("engage-player", mp, "track-1");
    Job job2 = service.distribute("engage-player", mp, "catalog-1");
    Job job3 = service.distribute("engage-player", mp, "catalog-2");
    Job job4 = service.distribute("engage-player", mp, "notes");
    Job job5 = service.distribute("oai-pmh", mp, "notes");
    JobBarrier jobBarrier = new JobBarrier(null, serviceRegistry, 500, job1, job2, job3, job4, job5);
    jobBarrier.waitForJobs();

    // Add the new elements to the mediapackage
    MediaPackageElement job1Element = MediaPackageElementParser.getFromXml(job1.getPayload());
    mp.add(job1Element);
    MediaPackageElement job2Element = MediaPackageElementParser.getFromXml(job2.getPayload());
    mp.add(job2Element);
    MediaPackageElement job3Element = MediaPackageElementParser.getFromXml(job3.getPayload());
    mp.add(job3Element);
    MediaPackageElement job4Element = MediaPackageElementParser.getFromXml(job4.getPayload());
    mp.add(job4Element);
    MediaPackageElement job5Element = MediaPackageElementParser.getFromXml(job5.getPayload());
    mp.add(job5Element);

    File mpDir = new File(distributionRoot,
            Paths.get(defaultOrganization.getId(), "engage-player", mp.getIdentifier().toString()).toString());
    File mediaDir = new File(mpDir, "track-1");
    File metadata1Dir = new File(mpDir, "catalog-1");
    File metadata2Dir = new File(mpDir, "catalog-2");
    File attachmentsDir = new File(mpDir, "notes");
    Assert.assertTrue(mediaDir.exists());
    Assert.assertTrue(metadata1Dir.exists());
    Assert.assertTrue(metadata2Dir.exists());
    Assert.assertTrue(attachmentsDir.exists());
    Assert.assertTrue(new File(mediaDir, "media.mov").exists()); // the filenames are changed to reflect the element ID
    Assert.assertTrue(new File(metadata1Dir, "dublincore.xml").exists());
    Assert.assertTrue(new File(metadata2Dir, "mpeg7.xml").exists());
    Assert.assertTrue(new File(attachmentsDir, "attachment.txt").exists());

    // Now retract the mediapackage and ensure that the distributed files have been removed
    Job job6 = service.retract("engage-player", mp, job1Element.getIdentifier());
    Job job7 = service.retract("engage-player", mp, job2Element.getIdentifier());
    Job job8 = service.retract("engage-player", mp, job3Element.getIdentifier());
    Job job9 = service.retract("engage-player", mp, job4Element.getIdentifier());
    jobBarrier = new JobBarrier(null, serviceRegistry, 500, job6, job7, job8, job9);
    jobBarrier.waitForJobs();

    // Remove the distributed elements from the mediapackage
    mp.remove(MediaPackageElementParser.getFromXml(job6.getPayload()));
    mp.remove(MediaPackageElementParser.getFromXml(job7.getPayload()));
    mp.remove(MediaPackageElementParser.getFromXml(job8.getPayload()));
    mp.remove(MediaPackageElementParser.getFromXml(job9.getPayload()));

    // +1 since the oai-pmh distribution has not been retracted
    Assert.assertEquals(elementCount + 1, mp.getElements().length);
    Assert.assertNotNull(mp.getElementById("track-1"));
    Assert.assertNotNull(mp.getElementById("catalog-1"));
    Assert.assertNotNull(mp.getElementById("catalog-2"));
    Assert.assertNotNull(mp.getElementById("notes"));

    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("track-1")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("catalog-1")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("catalog-2")).isFile());
    Assert.assertFalse(service.getDistributionFile("engage-player", mp, mp.getElementById("notes")).isFile());
    Assert.assertTrue(service.getDistributionFile("oai-pmh", mp, mp.getElementById("notes")).isFile());
  }

  @Test
  public void testHLSDistribution() throws Exception {
    // Distribute only some of the elements in the mediapackage
    mp = MediaPackageParser
            .getFromXml(IOUtils.toString(getClass().getResourceAsStream("/hls_1_var_mediapackage.xml"), "UTF-8"));

    String[] elementIds = { "master", "variant", "segments", "dublincore", "mpeg7" };
    Job job = service.distribute("engage-player", mp, Arrays.stream(elementIds).collect(Collectors.toSet()), true);
    JobBarrier jobBarrier = new JobBarrier(null, serviceRegistry, 500, job);
    jobBarrier.waitForJobs();

    File mpDir = new File(distributionRoot,
            Paths.get(defaultOrganization.getId(), "engage-player", mp.getIdentifier().toString()).toString());
    Assert.assertTrue(mpDir.exists());
    File mediaDir = new File(mpDir, "master");
    File variantDir = new File(mpDir, "variant");
    File segmentDir = new File(mpDir, "segments");
    File metadataDir = new File(mpDir, "dublincore");
    File attachmentsDir = new File(mpDir, "mpeg7");
    Assert.assertTrue(mediaDir.exists());
    Assert.assertTrue(variantDir.exists());
    Assert.assertTrue(segmentDir.exists());
    Assert.assertTrue(metadataDir.exists());
    Assert.assertTrue(attachmentsDir.exists());
    Assert.assertTrue(new File(mediaDir, "master.m3u8").exists()); // the filenames are changed to reflect the element
                                                                   // ID
    Assert.assertTrue(new File(variantDir, "variant_0.m3u8").exists()); // the filenames are changed to reflect the
                                                                      // element ID
    Assert.assertTrue(new File(segmentDir, "file_0.mp4").exists()); // the filenames are changed to reflect the element
                                                                    // ID
    Assert.assertTrue(new File(metadataDir, "dublincore.xml").exists());
    Assert.assertTrue(new File(attachmentsDir, "mpeg7.xml").exists()); // the filenames are changed to reflect the
                                                                       // element ID
    Assert.assertFalse(new File(metadataDir, "mpeg7.xml").exists());
    Assert.assertFalse(new File(attachmentsDir, "attachment.txt").exists());
    File playlist = new File(mediaDir, "master.m3u8");
    logger.info("Reading playlist " + playlist);
    Optional<String> hasRelativeLink = Files.lines(playlist.toPath())
            .filter(s -> s.contains("../variant/variant_0.m3u8"))
            .findFirst();
    Assert.assertTrue(hasRelativeLink.isPresent());
    playlist = new File(variantDir, "variant_0.m3u8");
    hasRelativeLink = Files.lines(playlist.toPath()).filter(s -> s.contains("../segments/file_0.mp4"))
            .findFirst();
    Assert.assertTrue(hasRelativeLink.isPresent());
  }

  // ---- External contract (contract/formats.md section 1): directory layout and URLs of published media ----

  private static final String ORG = "mh_default_org";

  private void useConfig(String url) {
    SmallRyeConfig config = new SmallRyeConfigBuilder().addDefaultInterceptors()
        .withMapping(DownloadDistributionConfig.class)
        .withDefaultValue("opencast.distribution-download.directory", distributionRoot.toString())
        .withDefaultValue("opencast.distribution-download.url", url).build();
    service.config = config.getConfigMapping(DownloadDistributionConfig.class);
    service.init();
  }

  @Test
  public void testDistributeProducesTheContractedPathsAndUrls() throws Exception {
    final String mpId = mp.getIdentifier().toString();
    Assert.assertEquals("10.0000/1", mpId);

    MediaPackageElement track = service.distributeSync("engage-player", mp, "track-1").get(0);
    MediaPackageElement catalog = service.distributeSync("api", mp, "catalog-1").get(0);
    MediaPackageElement notes = service.distributeSync("engage-player", mp, "notes").get(0);

    // <url>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/<fileName>
    Assert.assertEquals("http://localhost:8080/" + ORG + "/engage-player/10.0000/1/track-1/media.mov",
        track.getURI().toString());
    Assert.assertEquals("http://localhost:8080/" + ORG + "/api/10.0000/1/catalog-1/dublincore.xml",
        catalog.getURI().toString());
    Assert.assertEquals("http://localhost:8080/" + ORG + "/engage-player/10.0000/1/notes/attachment.txt",
        notes.getURI().toString());
    // everything but the URI is carried over
    Assert.assertEquals("track-1", track.getIdentifier());
    Assert.assertEquals(mp.getElementById("track-1").getFlavor(), track.getFlavor());

    // <directory>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/<fileName>
    Assert.assertTrue(Paths.get(distributionRoot.toString(), ORG, "engage-player", "10.0000", "1", "track-1",
        "media.mov").toFile().isFile());
    Assert.assertTrue(Paths.get(distributionRoot.toString(), ORG, "api", "10.0000", "1", "catalog-1",
        "dublincore.xml").toFile().isFile());
    Assert.assertTrue(Paths.get(distributionRoot.toString(), ORG, "engage-player", "10.0000", "1", "notes",
        "attachment.txt").toFile().isFile());
    Assert.assertEquals(Paths.get(distributionRoot.toString(), ORG, "engage-player", "10.0000", "1", "track-1",
        "media.mov").toFile(), service.getDistributionFile("engage-player", mp, mp.getElementById("track-1")));
  }

  @Test
  public void testUrlBaseOfTheConfigurationIsUsedAndTrailingSlashIsIgnored() throws Exception {
    useConfig("https://media.example.org/static/");
    MediaPackageElement track = service.distributeSync("engage-player", mp, "track-1").get(0);
    Assert.assertEquals("https://media.example.org/static/" + ORG + "/engage-player/10.0000/1/track-1/media.mov",
        track.getURI().toString());
  }

  @Test
  public void testRetractRemovesTheElementDirectoryAndTheEmptyMediaPackageDirectory() throws Exception {
    mp.add(service.distributeSync("engage-player", mp, "track-1").get(0));
    service.distributeSync("engage-player", mp, "catalog-1");
    File mpDir = Paths.get(distributionRoot.toString(), ORG, "engage-player", "10.0000", "1").toFile();
    Assert.assertTrue(new File(mpDir, "track-1/media.mov").isFile());

    // retracting the original element address the distributed file (the URI is calculated)
    service.retractSync("engage-player", mp, "catalog-1");
    Assert.assertFalse(new File(mpDir, "catalog-1").exists());
    Assert.assertTrue(new File(mpDir, "track-1/media.mov").isFile());

    // the last element takes the media package directory with it ("10.0000/1" only; the parent stays)
    service.retractSync("engage-player", mp, "track-1");
    Assert.assertFalse(mpDir.exists());
    Assert.assertTrue(mpDir.getParentFile().exists());

    // retracting what was never distributed is not an error
    service.retractSync("engage-player", mp, "notes");
  }

  @Test
  public void testUrlWithPlainMediaPackageIdMapsBackToTheFile() throws Exception {
    mp = MediaPackageParser.getFromXml(IOUtils.toString(
        getClass().getResourceAsStream("/hls_1_var_mediapackage.xml"), "UTF-8"));
    MediaPackageElement dublincore = mp.getElementById("dublincore");
    dublincore.setURI(new URI("http://localhost:8080/" + ORG + "/engage-player/" + mp.getIdentifier()
        + "/dublincore/dublincore.xml?x=1"));
    Assert.assertEquals(Paths.get(distributionRoot.toString(), ORG, "engage-player", mp.getIdentifier().toString(),
        "dublincore", "dublincore.xml").toFile(), service.getDistributionFile("engage-player", mp, dublincore));

    // a URL without the channel segment (older layout): 4 segments, taken as org/mediapackage/element/file with the
    // second segment in the channel position, as before (the old code logs a warning)
    dublincore.setURI(new URI("http://localhost:8080/" + ORG + "/" + mp.getIdentifier() + "/dublincore/dublincore.xml"));
    Assert.assertEquals(Paths.get(distributionRoot.toString(), ORG, mp.getIdentifier().toString(), "dublincore",
        "dublincore.xml").toFile(), service.getDistributionFile("engage-player", mp, dublincore));
  }

  @Test
  public void testElementsOfOtherUrlsAreNamedAfterElementIdAndFileName() throws Exception {
    // the element id is the directory, the last path segment of the source URI the file name (file path: query ignored)
    MediaPackageElement notes = mp.getElementById("notes");
    notes.setURI(new URI("http://somewhere.else/files/mediapackage/x/notes/Slides%20v2.pdf?token=1"));
    File file = service.getDistributionFile("engage-player", mp, notes);
    Assert.assertEquals(Paths.get(distributionRoot.toString(), ORG, "engage-player", "10.0000", "1", "notes",
        "Slides%20v2.pdf").toFile(), file);
    URI uri = service.getDistributionUri("engage-player", "10.0000/1", notes);
    // the old code takes the file name from the URI string as it is: a query string stays in the URL
    Assert.assertEquals("http://localhost:8080/" + ORG + "/engage-player/10.0000/1/notes/Slides%20v2.pdf?token=1",
        uri.toString());
  }

  @Test
  public void testRetractFindsElementsInPublicationsOfTheChannel() throws Exception {
    try {
      service.retractSync("engage-player", mp, "no-such-element");
      Assert.fail("an unknown element id must be rejected");
    } catch (Exception e) {
      Assert.assertTrue(e.toString(), e.getMessage() != null && e.getMessage().contains("no-such-element")
          || e.getCause() != null);
    }
  }
}
