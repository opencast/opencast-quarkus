# Golden files for XACMLUtils

Recorded once by running the **old** `XACMLUtils` code (jboss-xacml 2.0.5.final on JAXB RI 2.3.3, verbatim copy of
`getXacml` / `parseXacml`, input parsed through the same safe DOM parser settings as `XmlSafeParser`) on 2026-10-26.
The new implementation is plain JDK code and must reproduce them.

* `gen/<case>.acl`: first line the media package id, then one `role<TAB>action<TAB>allow` line per entry.
  `\\`, `\t`, `\n`, `\r` are escaped.
* `gen/<case>.xacml`: what the old `getXacml` produced for it. The new output must be byte-identical.
* `parse/<case>.xacml`: input for `parseXacml`; `parse/<case>.expected`: the entries the old parser returned (same line
  format), or the single line `REJECT` if it threw. `roundtrip-*` inputs are the `gen/*.xacml` documents.

`GoldenGen.java.txt` is the throwaway program that recorded them (needs jboss-xacml, jboss-sunxacml, Jakarta XML Bind API 2.3.2
(javax namespace), JAXB RI 2.3.3 on the classpath; args: output dir, path of `xacml.xml`). It is not built.
