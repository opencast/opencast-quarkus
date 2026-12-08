# access-matrix.yaml: notes for spot checks

Regenerate: `python3 -I tools/make-access-matrix.py` (from the repository root, reads `old-opencast/`; run twice, output is byte-identical).
The script prints XML vs. YAML rule counts and exits non-zero if they differ. Current: XML 303, YAML 303.

## Oddities found (also listed in the YAML header under `oddities`)
- **Duplicate:** `/admin-ng/index.html` (any method) appears twice, XML lines 402 and 403 (orders 299, 300), identical
  access. The second is dead; kept so the count matches the XML.
- **Not a rule:** `<sec:http pattern="/favicon.ico" security="none"/>` (line 26) is outside the rule list; recorded under
  `unsecured`.
- **Shadowed rules:** none detected. The check is a heuristic (Ant patterns, sample paths), so it can miss exotic cases.
- **Unparsed expressions:** none. Only `permitAll`, `hasRole('X')` and `hasAnyRole('X',...)` occur (49 / 19 / 235).
- Catch-all `/**` -> `ROLE_ADMIN` is the last rule (order 303), as intended.

## Things worth a human glance
- `ROLE_ANONYMOUS` is used as a role in 2 rules (e.g. `GET /series/**`); in Spring it is the role of anonymous users, so
  later enforcement must grant it to unauthenticated requests.
- Many rules are method-specific; a method not listed for a pattern falls through to later rules and finally to
  `/**` (admin only). Keep that behaviour when enforcing.
- `OPTIONS /graphql` and `HEAD /static/**` are the only OPTIONS/HEAD rules.
- `section` is the nearest preceding XML comment, so it can be slightly off where a comment block covers several
  groups. `line` points to the XML for checking.
- Roles are copied verbatim; dynamic roles (`ROLE_USER_<name>`, `ROLE_GROUP_*`) are not in this file.
- Commented-out XML config (x509, LTI OAuth filter) is not part of the matrix.
- Matching is against the servlet path with `AntPathRequestMatcher` semantics (case-sensitive, `/x/**` also matches
  `/x`). The matrix does not encode that; the later policy must.
