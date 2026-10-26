# Normalisers

They make two runs comparable. A difference that survives normalisation is a bug in the new system, an accepted
deviation, or a missing rule here (then the rule is added here, reviewed, and all recordings are re-checked).
Code: [../ocharness/normalize.py](../ocharness/normalize.py). Data: [rules.json](rules.json) (global) and the
`normalize.rules` block of a scenario (local). A scenario cannot switch off a global rule; change the rule instead
(reviewed) and re-check all recordings.

## Built-in (code, always on)

| Rule | What it does | Why / limits |
|---|---|---|
| **ids** | Values of variables with `id: true` and of captures with `kind: id` become `<id:name>`. Matching depends on the value: numeric ids match whole tokens only (`588` does not touch `15880`); UUIDs match case-insensitively wherever they stand (also in `ROLE_EPISODE_<ID>_READ`); other random strings (the `hex8` tags scenarios put into names, e.g. `acl-1a2b3c4d`, `g1a2b3c4d`, `agent-1a2b3c4d`, and everything derived from them) match as substrings, case-insensitively. | Generated per run (ingest identifier, workflow instance id, names built from a per-run tag). Declared in the scenario, so the intent is reviewable. `hex8` values always contain a letter so that they are never mistaken for numeric ids. |
| **numeric ids** (P0-6) | A JSON *number* equal to a captured id (`kind: id`, value of at least 3 digits) becomes the string `<id:name>`, like string occurrences do. | Workflow, ACL, theme, setting and comment ids are database sequence values (the External API returns the workflow id as a number). Risk: an unrelated number with the same value (a duration of 5000 and a captured id 5000); ids shorter than 3 digits are never replaced for that reason. Only ids the scenario captured are touched, so the intent is visible in the scenario. |
| **uuids** | Any other UUID becomes `<uuid:N>`, N numbered by first appearance in the normalised, sorted output. | Consistency is kept (the same UUID twice is `<uuid:1>` twice), absolute values are not. Sort keys ignore the number so ordering does not depend on generated values. |
| **hosts** | The target base URL becomes `<base>`, its `host:port` `<host>`; extra `--alias` values likewise. A target on `localhost` / `127.0.0.1` automatically aliases the other spelling (P0-6: the reference answers with `localhost:8080` URLs when it was addressed as `127.0.0.1:8080`). | Reference runs at localhost:8080 inside compose, the new system elsewhere. URL *paths* are kept: the URL layout is part of the contract. |
| **canonical JSON** | Object keys sorted, `json-drop`/`json-sort`/`json-epoch` rules applied before strings are normalised. | Key order in JSON objects is not significant. List order *is* significant unless a `json-sort` rule says otherwise. |
| **declared type that does not parse** (P0-6) | A body declared (or observed with `"body": "json"/"xml"`) as JSON / XML that does not parse is compared as text instead of aborting the scenario. | Error pages and mislabelled responses (`Content-Type: application/json` with a plain-text message, `application/octet-stream` XML) are part of the contract and must be comparable. |
| **canonical XML** | Parsed, optional `xml-sort`/`xml-drop`, C14N 2.0 with rewritten namespace prefixes and stripped insignificant whitespace, one tag per line. | Attribute order, prefixes, whitespace and empty-element style are not significant. Prefix values inside attribute text (`xsi:type="mp:x"`) are not rewritten. |
| **text** | CRLF → LF, trailing whitespace stripped, per line. | |
| **headers** | Only headers listed in `observe.headers` are compared, values go through the string rules. | `Date`, `Set-Cookie`, `Server`, … are never compared. Authentication challenges are therefore ignored on the new side (ADR-0008). |

## Global rules ([rules.json](rules.json))

| id | type | effect |
|---|---|---|
| `timestamp-iso8601` | regex | ISO-8601 date-times → `<timestamp>` (wall-clock; the *presence* is still compared) |
| `version-snapshot` | regex | `22-SNAPSHOT`-style versions → `<oc-version>` |
| `git-sha` | regex | 40-hex ids → `<git-sha>` |
| `hex32-id` | regex | 32-hex tokens (UUIDs without dashes) → `<hex32>` |
| `compact-iso8601` | regex | compact ISO-8601 UTC date-times (`20261021T160805Z`, workflow `ingest_start_date`) → `<timestamp>` |
| `metadata-suggestion-collections` | json-drop-where | `collection` of metadata fields except `language` and `license`: the system fills it from values already stored in other events / series (creators, series for `isPartOf`, ...), so it is data, not contract |
| `workflow-volatile-fields` | json-drop | `executionTime`, `job`, `job_id`, `root_job_id` of workflow operations / errors (durations and sequence ids) |
| `epoch-ms-paths` | json-epoch | numeric wall-clock JSON fields → `<epoch-ms>`; no paths by default, scenarios add them |

## Rule types (for scenario-local rules)

| type | fields | effect |
|---|---|---|
| `regex` | `pattern`, `replace`, `flags` (`i`), `fields` (glob list of JSON keys; `$xml`, `$text`, `$header` for the other body kinds) | substitution on every string |
| `json-sort` | `paths`, `by` (path inside each element, or a list of paths used as a composite key; default: whole element; `$` addresses the root list) | sort a list that is a set in the contract. The key is built from the *masked* element (generated ids replaced), so random ids do not influence the order |
| `json-drop-where` | `paths`, `keys`, `unless` (`{field: [values]}`) | remove `keys` from the objects at `paths` unless one of the `unless` fields has one of the listed values |
| `json-drop` | `paths` | remove volatile fields (list elements are replaced by `<dropped>`) |
| `json-epoch` | `paths` | replace numbers by `<epoch-ms>` |
| `text-sort-blocks` | `begin`, `end` (exact lines) | sort the blocks of a text body that start/end with these lines (iCalendar `BEGIN:VEVENT` ... `END:VEVENT`) |
| `regex-base64` | `pattern` (one group = base64 payload), `fields` | decode base64 payloads before any other rule runs, so that ids / times inside them are normalised (iCalendar `ATTACH` lines) |
| `xml-sort` | `elements` (local names) | sort the children of these elements by canonical content |
| `xml-drop` | `elements`, `attributes` (local names) | remove children / attributes |

Every rule carries `id` and a `doc` sentence saying what and why. Rules with an unknown `type` are ignored (a typo then shows as an unexpected diff, not as a silent pass).

## Not normalised on purpose
API version in `Content-Type` (`application/v1.12.0+json`), URL paths, status codes, list order, numeric values such as
durations (they come from the generated media and must match), error message texts.

## Scenario-local rules
Declared in the scenarios with a `doc` sentence; the generated list with reasons and scenarios is in [../corpus/INDEX.md](../corpus/INDEX.md) (P0-6: `json-drop` for volatile fields such as agent update times, `current_acl` and ACE ids; `json-epoch` for numeric database ids in lists; `json-sort` for sets; `json-drop` of encoder-dependent sizes / checksums / bit rates).

## Pending (add when a scenario needs it)
Generated file names that are not UUID-based; ordering rules per endpoint.
