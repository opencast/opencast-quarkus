# Proposal: replace `jboss-xacml` with a small own XACML-subset reader/writer

Task P0-11. Status: **ACCEPTED 2026-10-15** (human decision in chat: go with the recommendation). Originally: proposed, needs a human decision (SPEC section 9: new/removed dependency).
Recommendation in one line: **drop `jboss-xacml`, port `XACMLUtils` as ~150 lines of plain JDK XML code (no JAXB, no new dependency).**

## 1. What Opencast actually uses

Module `authorization-xacml` (`opencast/modules/authorization-xacml`, 3 main classes, ~700 lines).

- `jboss-xacml` 2.0.5.final is used **only for its JAXB bean classes** (`org.jboss.security.xacml.core.model.policy.*`,
  39 classes) inside `XACMLUtils`:
  - `getXacml(MediaPackage, AccessControlList)` builds a `PolicyType` tree and marshals it.
  - `parseXacml(InputStream)` unmarshals and walks the tree.
- **No XACML evaluation engine is used.** `XACMLAuthorizationService.hasPermission` compares ACL entries against the
  user's roles in plain Java. The sunxacml PDP in the jar (and its OpenDS/hsqldb/servlet dependencies) is dead weight.
- Users of `XACMLUtils` outside the module: `IngestServiceImpl` (parse series XACML), `IngestRestService` (generate
  XACML from an ACL, otherwise treat the upload as XACML), `SchedulerServiceImplTest` (generate). Nothing else.
- The generated shape is fixed: one `Policy` (XACML 2.0 namespace `urn:oasis:names:tc:xacml:2.0:policy:schema:os`,
  `permit-overrides`), a resource `Target`, then one `Rule` per ACE (action `Target`, `Condition` with `string-is-in`
  on `subject:role`), then a `DenyRule`. See `src/test/resources/xacml.xml`. The parser only accepts that structure.

So "keep the ACL format" = keep reading and writing exactly this subset. Documents already stored in media packages
(workspace/asset manager, `security-policy-episode/series` attachments) must stay readable, and generated documents
should stay byte-identical so that checksums, diffs and external consumers do not change.

## 2. Findings (all run in a scratch dir outside the repos)

| Question | Result |
|---|---|
| Does the unmodified jar work with Jakarta JAXB 4 (`jakarta.xml.bind-api` 4.0.5 + `jaxb-runtime` 4.0.9)? | **No.** `JAXBContext.newInstance` fails with `NoClassDefFoundError: javax/xml/bind/JAXBElement`. All 39 classes carry `javax.xml.bind` annotations. |
| Fork: take `jboss-xacml-2.0.5.final-sources.jar`, `sed javax.xml.bind -> jakarta.xml.bind` on the 39 model classes, compile against Jakarta JAXB | **Works.** Output is byte-identical to the original lib for a sample policy. The model package has no other `javax.*` or `org.jboss` imports. |
| Own implementation (`XacmlAcl`, JDK DOM for reading, string builder for writing, no JAXB) compared with the original code path | **0 differences** in 25 checks (see below). |
| Eclipse Transformer | Not tried (not in the local Maven repo, I did not download tools). Given the fork result it would very likely work too, but gives a binary we do not own and a non-Jakarta-coordinates artifact; see option B. |
| AuthzForce / other libraries | Not tested. Not recommended on principle: all are full PDP/PAP stacks for XACML 3.0 (AuthzForce) or are unmaintained (Sun XACML, already inside the jboss jar). They would add a large dependency to read and write ~10 element types and would also not emit the XACML 2.0 documents we have to stay compatible with. I did not verify their current Jakarta status. |

The 25 checks compare the original `XACMLUtils` code (copied verbatim, running on javax JAXB 2.3 + jboss-xacml) against
`XacmlAcl`:
- Generation for empty ACL, normal ACL, and strings with `& < > " '`, newline, tab, CR, non-ASCII and emoji, in policy
  id, role, action: output **byte-identical** (after matching the JAXB RI escaping: attributes escape `& < > "`,
  `\r` -> `&#13;`, `\n` -> `&#10;`; text escapes `& < >` and `\r` -> `&#13;`).
- Parsing of the real test resource and of the output of both writers: same ACEs.
- Parsing of malformed/edge inputs gives the same accept/reject result and same ACEs as before: whitespace inside
  values (preserved as before), non-`DenyRule` rule without target (rejected), `Description` child (ignored), unknown
  child element (ignored), `CombinerParameters`/`VariableDefinition` children (rejected), wrong namespace (rejected),
  prefixed namespaces (accepted), missing `Condition` (rejected), invalid `Effect` value (rejected), DOCTYPE/XXE
  (rejected), garbage (rejected), several `AttributeValue`s in the `Apply` (first one wins).

Prototype source is in the shared notes folder: `xacml-prototype/{XacmlAcl,Ace,Compare}.java`. `Compare.java` needs
the old jar on the classpath, as a reference oracle; it is a throwaway harness, not meant for the repo.

## 3. Options

| | A. Own minimal implementation (recommended) | B. Fork or transform `jboss-xacml` | C. Alternative XACML library |
|---|---|---|---|
| Dependencies | none added; `jboss-xacml`, `jboss-sunxacml`, and their transitive jars (OpenDS, hsqldb, servlet-api, activation, xml-apis) are gone | Keeps a 39-class JAXB model; needs JAXB runtime (Quarkus ships `quarkus-jaxb`) | New large library, new transitive tree |
| Format compatibility | Byte-identical output, same parse behaviour in all tested cases | Identical by construction | Needs proof; XACML 3.0 libs write a different schema |
| Maintenance | ~150 lines we own, plain DOM | We own an LGPL-2.1 fork (or a repackaged jar, licence/provenance duties; sources of an unmaintained project) | Third-party release cadence |
| Native image / Quarkus | Trivial, no reflection | JAXB works in Quarkus but adds reflection config, startup cost | Unknown |
| Effort | 0.5 day incl. port of `XACMLUtilsTest`, `XACMLSecurityTest` | 0.5-1 day plus a published fork artifact | days, plus risk |
| Risk | Edge-case drift from old JAXB behaviour (mitigated by differential tests, below) | Low technically, but permanent liability | Highest |

Why not B despite being trivially working: we would keep an unmaintained library alive only to use its bean classes,
carry LGPL obligations, and keep JAXB in a module that otherwise needs none (the rest of the XML in the codebase is
moving to Jackson/DOM where possible). The jboss model has no behaviour worth keeping.

## 4. Recommendation

Option A. Concretely, when `authorization-xacml` is ported:

1. Replace `XACMLUtils` internals with the `XacmlAcl`-style reader/writer. Keep the public surface of the old class
   (`getXacml(MediaPackage, AccessControlList): String`, `parseXacml(InputStream): AccessControlList`,
   `XACMLParsingException`, the URN constants) so `IngestServiceImpl`, `IngestRestService` and the scheduler test
   change only their imports. `getXacml` no longer throws `JAXBException`; callers' `catch (JAXBException)` blocks go.
2. Parse with a hardened `DocumentBuilderFactory` (secure processing, `disallow-doctype-decl`, no XInclude, no entity
   expansion), or the project's `XmlSafeParser` replacement if one exists by then. Keep the "namespace-aware, Policy root in the
   XACML 2.0 namespace" rule.
3. Port the existing tests and add a **differential/golden test**: keep `xacml.xml` and a few more fixtures from real
   installations (from the corpus, SPEC section 8) and assert (a) parse results equal the old implementation's, (b)
   generate output equals the old output byte for byte. Escaping/whitespace edge cases from section 2 become unit tests.
4. Remove `jboss-xacml` from the dependency lists and the `Embed-Dependency` / `Private-Package` OSGi plumbing; no
   BOM change needed. Update ADR-0011 item 7 ("needs a spike") to "resolved: own implementation, see proposal".

## 5. Impact

- **External contract:** none. Stored and ingested XACML documents stay readable, generated ones are byte-identical
  (verified for the tested inputs; the corpus differential test is the real gate).
- **Behaviour differences found:** none after fixes in the prototype. One theoretical class remains: schema-level
  oddities in documents that JAXB tolerated differently (for example odd mixed content in `AttributeValue`); the old
  code took `content.get(0)` of the first child node while the DOM version takes `getTextContent()`. These agree for
  plain text values, which is all Opencast has ever written. Worth checking in the corpus.
- **Dependencies:** net removal (no additions), consistent with ADR-0011. No new-dependency decision is needed for A.
- **Operators:** nothing to change; no config keys or formats move.
- **Modules affected:** `authorization-xacml` (rewrite of `XACMLUtils`, `XACMLAuthorizationService` is a normal CDI
  port), `ingest-service-impl` (imports), `scheduler-impl` (test import).

## 6. Not verified

- Eclipse Transformer, AuthzForce and Sun XACML were not run (see table).
- The prototype was exercised on JDK 21 with the JDK's built-in DOM parser only, not inside Quarkus or native image.
- Behaviour on real production documents (corpus) is untested; fixtures were derived from `xacml.xml` and synthetic
  edge cases.
- Antipattern flagged but left out of scope: `XACMLAuthorizationService.getAclByFlavor` keeps the ACL of the *last*
  matching attachment; I kept that unexamined since it is not part of this spike.

## 7. Decision needed

Approve option A (no dependency added, `jboss-xacml` dropped), or choose B/C. The `authorization-xacml` port should
not start before this is decided.
