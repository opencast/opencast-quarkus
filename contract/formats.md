# Wire formats and non-HTTP external items

Companion to `endpoints.yaml` (task P0-2). Describes what external systems exchange besides plain REST paths. Items are
facts read from the Opencast sources (`opencast/`, read-only) unless marked **(to verify)**. Paths are relative to
`opencast/modules/`. Unknown or unverified points are collected in `unknowns-manual.md`.

## 1. Published-media URL layout

Players and external hosting depend on this.

| Item | Layout | Source |
|---|---|---|
| Download distribution file | `<org.opencastproject.download.directory>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/<fileName>` (default directory `${storage.dir}/downloads`) | `distribution-service-download/.../DownloadDistributionServiceImpl.getDistributionFile` |
| Published element URL | `<org.opencastproject.download.url>/<orgId>/<channelId>/<mediaPackageId>/<elementId>/<fileName>`, default base `${server.url}/static` | `getDistributionUri`, `etc/custom.properties` |
| Serving | `GET/HEAD /static/**` (permitAll), `StaticResourceServlet`: HTTP `Range`, `Accept-Ranges: bytes`, `?download=1` -> `Content-Disposition: attachment`, optional `X-Accel-Redirect` (reverse-proxy offload), optional authentication (`authentication.required`, default true) with `StaticFileAuthorization` plug-ins (`etc/org.opencastproject.fsresources.*`, `asset-manager-static-file-authorization`) | `static/.../StaticResourceServlet` |
| Channel ids | `engage-player` (Engage / players), `api` (External API), `oaipmh`, others configurable (`EngagePublicationChannel.CHANNEL_ID`, `ConfigurablePublicationService`) | `distribution-workflowoperation`, `common/.../MediaPackageElements` |
| Streaming (Wowza) | separate URL scheme configured in `...WowzaStreamingDistributionService.cfg` **(to verify)** | `distribution-service-streaming-wowza` |
| S3 distribution | element URLs point at S3/CloudFront bucket layout configured in `...AwsS3DistributionServiceImpl.cfg` **(to verify)** | `distribution-service-aws-s3` |
| URL signing | query parameters `policy`, `signature`, `keyId` (+ `validUntil`, `validFrom`, `ip` inside the policy); applies to `/static/**`, `/files/**`, `/staticfiles/{uuid}`, `/assets/**`; signing and verification are a service API (`/signing/sign`, `/signing/accepts`, `POST /api/security/sign`) | `urlsigning-common/.../ResourceRequest`, `etc/org.opencastproject.security.urlsigning.*` |
| Working file repository | `/files/mediapackage/{mediaPackageId}/{elementId}[/{fileName}]` and `/files/collection/{collectionId}/{fileName}`; these URLs appear inside mediapackages ingested and processed before publication and inside SMIL (`partial-import`) | `working-file-repository-service-impl` |
| Asset manager | `/assets/assets/{mediaPackageId}/{elementId}/{version}/{fileName}` | `asset-manager-impl` |
| Static files (themes) | `/staticfiles/{uuid}` | `static-file-service-api` |
| Player short link | `/play/{id}` redirects to the player for an event/series | `engage-ui/PlayerRedirect` |

Open: whether the physical directory layout under `downloads/` must stay (external web servers such as nginx serve it
directly in common setups). Filesystem layout is "not part of the contract" in SPEC section 3 but this one is shared
with external web servers: **needs a human decision** (see unknowns-manual).

## 2. Mediapackage XML

- Root element `mediapackage`, namespace `http://mediapackage.opencastproject.org`, JAXB-mapped by
  `common/.../mediapackage/MediaPackageImpl` (`@XmlRootElement`, ordered `propOrder`). Attributes: `id`, `start`,
  `duration`. Children: `title`, `series`, `seriestitle`, `language`, `license`, `creators`, `contributors`,
  `subjects`, `media`, `metadata`, `attachments`, `publications`.
- Element types: `Manifest, Timeline, Track, Catalog, Attachment, Publication, Other` (`MediaPackageElement.Type`).
  Elements carry `id`, `type` (= flavor `main/sub`), `ref`, `mimetype`, `tags`, `url`, `checksum` (type + value),
  `size`, type-specific children (`duration`, `live`, `audio`/`video` streams for tracks).
- Flavors (`presenter/source`, `presentation/delivery`, `dublincore/episode`, `security/xacml+episode`, ...) and tags are
  user-visible configuration of workflows and players; they are data, not a fixed enum.
- JSON form of the mediapackage is exchanged by the External API (`/api/events/{id}/media`, `/publications`) and the
  Admin UI; field names differ from the XML. The XML is exchanged on ingest (`/ingest/*`, `addMediaPackage`,
  `addZippedMediaPackage`), scheduler (`/recordings/{id}/mediapackage.xml`), workflow instances (embedded) and
  search/OAI-PMH (`matterhorn` formats). Namespaces of related JAXB types: `http://workflow.opencastproject.org`,
  `http://job.opencastproject.org`, `http://serviceregistry.opencastproject.org`, `http://org.opencastproject.security`,
  `http://smil.opencastproject.org`, `http://usertracking.opencastproject.org`.
- Serialisation is done by `MediaPackageParser` / `MediaPackageSerializer` (the latter also rewrites URLs on output,
  e.g. URL signing, `SigningMediaPackageSerializer`). Any port must keep byte-level compatible semantics for ingest
  of old mediapackages (whitespace-insensitive, unknown elements ignored) **(to verify with corpus)**.

## 3. Metadata catalogs

- Dublin Core XML (`dublincore/.../DublinCore`): namespaces `http://purl.org/dc/terms/` (`dcterms`),
  `http://purl.org/dc/elements/1.1/` (`dc`), Opencast extension namespace `http://www.opencastproject.org/matterhorn/`
  (`oc`) for non-DC properties; root element `dublincore` in `http://www.opencastproject.org/xsd/1.0/dublincore/`
  (event: flavor `dublincore/episode`; series: `dublincore/series`).
- Extended metadata catalogs (additional flavors, `etc/org.opencastproject.ui.metadata.CatalogUIAdapterFactory-*.cfg`)
  are configuration-driven and exposed through the Admin UI (`/admin-ng/event/new/metadata`, `catalogAdapters`) and
  the External API (`/api/events/{id}/metadata`, field lists with `id`, `type`, `required`, `readOnly`, `collection`).
  The metadata field JSON shape (`MetadataJson`) is part of the Admin UI and External API contract.
- iCalendar for capture agents: `GET /recordings/calendars` returns `text/calendar; charset=UTF-8` with VEVENT per
  recording, DTSTART/DTEND, the agent properties and the **dublincore and mediapackage as attachments**
  (base64 or inline) **(to verify the exact layout against the reference)**; the capture-agent schedule is an external
  consumer (pyCA, Galicaster).
- Capture agent properties and workflow properties are Java `.properties` text (`/recordings/{id}/agent.properties`,
  `.../workflow.properties`).

## 4. Access control (ACL)

- XML: `acl` / `ace` elements in namespace `http://org.opencastproject.security` (`AccessControlParser`,
  `common/.../security/api/`): `<acl><ace><role>..</role><action>..</action><allow>true|false</allow></ace></acl>`.
- JSON: `{"acl": {"ace": [{"role": "ROLE_ANONYMOUS", "action": "read", "allow": true}]}}`; shipped templates in
  `etc/acl/*.json` (`public`, `private`, `authenticated`) are loaded as ACL templates through the ACL manager.
  The External API uses the flat list form `[{"allow": true, "role": "..", "action": ".."}]`.
- XACML 2.0 policy documents attached to mediapackages as a `security/xacml+episode` / `security/xacml+series`
  catalog: written/read by `authorization-xacml` (`XACMLUtils`, `jboss-xacml`), `permit-overrides`,
  identifiers `urn:oasis:names:tc:xacml:1.0:action:action-id` and `urn:oasis:names:tc:xacml:2.0:subject:role`. The
  format is exchanged with old archives and the asset manager; **it must be kept** (task P0-11 decides the library).
- Actions in use: `read`, `write`, plus custom actions (`comment`, `annotate`, `view`, ...) **(to verify)**.
  Special role names: `ROLE_ADMIN`, `ROLE_ANONYMOUS`, `ROLE_USER`, `ROLE_USER_<name>`, `ROLE_GROUP_<name>`,
  `ROLE_API_*`, `ROLE_UI_*`, `ROLE_CAPTURE_AGENT`, `ROLE_STUDIO` (see `etc/security/mh_default_org.xml`, task P0-3).

## 5. Protocol-level formats

| Item | Detail | Source |
|---|---|---|
| External API versions | Media types `application/v1.0.0+json` ... `application/v1.12.0+json` selected through `Accept`; `GET /api/version` and `/api/version/default`; current version 1.12.0; error and paging conventions in `docs/guides/developer/docs/architecture/api` | `external-api/.../ApiMediaType`, `ApiVersion` |
| JSON/XML suffix convention | many legacy endpoints select format by URL suffix (`.json`, `.xml`) and a few by `Accept` | endpoints.yaml paths |
| OAI-PMH 2.0 | endpoint `/oaipmh[/{repositoryId}]` (mount point configurable via `org.opencastproject.oaipmh.mountpoint`), verbs Identify, ListMetadataFormats, ListSets, ListIdentifiers, ListRecords, GetRecord, resumption tokens; metadata formats `oai_dc` (`http://www.openarchives.org/OAI/2.0/oai_dc/`), `matterhorn` and `matterhorn-inlined` (namespace `http://www.opencastproject.org/oai/matterhorn`, schema `.../matterhorn.xsd`) | `oaipmh/.../server`, `matterhorn/` |
| Search results | `GET /search/episode.json` and `series.json`: JSON (`search-results` wrapper with `result` array and mediapackage JSON) used by the player; XML variants where present | `search-service-impl` |
| GraphQL | `/graphql` endpoint, schema served at `/graphql/schema.json` | `graphql` |
| Tobira | harvest API `/tobira/harvest` (JSON), `/tobira/version`, callback | `tobira` |
| Job XML | `job` documents (`http://job.opencastproject.org`) are node-to-node only (not external) | `serviceregistry-api` |
| Authentication | form login `/j_spring_security_check`, logout `/j_spring_security_logout`; HTTP Basic and Digest for API/capture-agent/node calls (Digest for node-to-node replaced by mTLS, ADR-0006); LTI 1.1 OAuth 1 launches at `/lti`; CAS/Shibboleth/JWT/LDAP are deferred (ADR-0008) | `etc/security/mh_default_org.xml` |
| Rest docs | `/docs.html`, `/rest-docs`, per-service `/<service>/docs`; derived from `@RestQuery` | `runtime-info`, `kernel/rest/RestPublisher` |

## 6. UI static paths

See `endpoints.yaml` sections `servlets`, `static_aliases`, `manual`. The ledger marks these modules `ui-assets`.

| Path | Module | Note |
|---|---|---|
| `/admin-ui`, `/admin-ng/**` assets | `admin` | submodule not present here; Admin UI calls `/admin-ng/*` and some generic services (see unknowns) |
| `/editor-ui` | `editor` | Editor app; calls `/editor/*` |
| `/studio` | `studio` | Studio app; calls `/ingest/*`, `/info/me.json`, `/studio-api/*` |
| `/engage/ui`, `/paella8/ui` | `engage-ui`, `engage-paella-player-8` | players; call `/search/*`, `/info/me.json`, `/usertracking`, `/ui/config/*`, `/play/*` and the published media in `/static/*` |
| `/ltitools` | `lti` | LTI tools UI; calls `/lti-service-gui`, `/lti-service` |
| `/graphql-ui`, `/rest-docs`, `/docs.html` | `graphql-ui`, `runtime-info-openapi-ui`, `runtime-info` | developer UIs |
| `/` | `runtime-info-ui` | welcome page |
| `/ui/config/{component}/{file}` | `user-interface-configuration` | per-tenant configuration files from `etc/ui-config/<org>/<component>/` served to UIs |

## 7. Not part of this contract (for reference)

Node-to-node REST (`internal`/`node_to_node` entries), job XML, config file keys, DB schema, `etc/` layout. Workflow
definitions, encoding profiles, list providers and `etc/ui-config` are user-authored content that keeps its format by
default (ADR-0004) but is not an exchange format with external systems.
