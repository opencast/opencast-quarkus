# Scenario format (schema 1)

One JSON file per scenario in `corpus/`; the file name (without `.json`) is the scenario name. JSON was chosen
because the Python and the Java standard libraries only read JSON; unknown keys are rejected so typos fail early.
Example: [../corpus/ingest-fast-event.json](../corpus/ingest-fast-event.json).

```jsonc
{
  "schema": 1, "name": "…", "description": "…", "level": "L2", "tags": ["ingest"],
  "vars":     { "event_id": {"gen": "uuid", "id": true}, "title": "Some title" },
  "fixtures": { "clip": {"type": "ffmpeg-testsrc", "duration": 5, "size": "320x240", "rate": 25, "audio": true} },
  "normalize": { "rules": [ /* extra normalisation rules, same schema as normalizers/rules.json */ ] },
  "steps": [ /* ordered */ ]
}
```

## vars
Plain value, or `{"gen": "uuid" | "hex8"}`, or `{"gen": "now", "offset_s": 7200, "format": "iso" | "ms"}` (wall clock plus offset, rounded down to the minute; for scheduling relative to "now", e.g. capture agent calendars; the observed values need a timestamp / `json-epoch` normalisation) or `{"value": …}`, each with optional `"id": true`. Variables are used as
`${name}` in request path, query, headers, bodies, multipart parts and poll conditions. The built-in variable `${base_url}` is the base URL of the target (for requests that hand the system one of its own URLs, such as ingest by `url`); it is normalised to `<base>` in observations. `id: true` registers the value as a
generated id for the normaliser (it becomes `<id:name>` in every observation). `--set VAR=VALUE` overrides a variable
at run time (used for deliberate-change checks; never when recording).

## fixtures
Generated, never downloaded: `ffmpeg-testsrc` (test pattern + sine tone, mp4; `"video": false` gives audio only, `"audio": false` video only, `"container"` and `"audio_codec"` select the file type). Cached in `work/fixtures`.

## steps
```jsonc
{
  "id": "ingest",                      // unique
  "request": {
    "method": "POST", "path": "/ingest/addMediaPackage/fast",   // relative to the base URL
    "query": {"k": "v"}, "headers": {"Accept": "application/json"},
    // exactly one body kind:
    "json": {…} | "form": {…} | "body": "text", "content_type": "…" |
    "multipart": [ {"name": "flavor", "value": "presenter/source"},
                   {"name": "BODY", "fixture": "clip", "filename": "clip.mp4", "content_type": "video/mp4"},
                   {"name": "file", "file": "media/x.srt"} ]       // "file" is relative to the scenario's directory
  },
  "expect":  {"status": "2xx"},        // exact code, class ("2xx"), or a list; default "2xx". Failing = scenario error
  "poll":    { "until": <condition>, "fail_if": <condition>, "timeout_s": 300, "interval_s": 3 },
  "capture": { "workflow_id": {"xpath": ".", "attr": "id", "kind": "id"} },
  "observe": { "headers": ["Content-Type"], "body": "auto|json|xml|text|none", "select": ["a.b"], "ignore": ["a.c"] }
}
```
- **poll** repeats the request until `until` holds. Wait conditions are therefore just HTTP conditions: a job or
  workflow state in the External API, an index/search result containing the event, a 404 turning into a 200.
  Only the final response is used (the number of polls is not observable). `fail_if` aborts early.
- **Condition**: one source — `{"json": "a.b[0]"}`, `{"xpath": "ns:path", "attr": "id", "ns": {…}}`, `{"header": "Location"}`,
  `{"status": true}`, `{"regex": "…", "group": 1}` — plus one test: `equals`, `in`, `exists`, `matches`.
- **capture**: same sources; `"kind": "id"` also registers the value with the normaliser, `"optional": true` tolerates absence.
  Captured values become variables for later steps.
- **observe** decides what is compared. Steps without `observe` (set-up, waiting) are executed but not compared.
  The status code is always compared; `headers` lists the response headers to compare (none by default: `Date`,
  `Set-Cookie`, … are noise); `select` keeps only the listed JSON paths, `ignore` removes some.
  Body kind is sniffed from the content type (`json`, `xml` → canonicalised, `text`, otherwise only the byte length).
- JSON path: `a.b[0].c`, `*` / `[*]` for any key or index, `**` for any depth.

## Results
`record` stores the normalised observations under `golden/l2/<name>.json`. A recording contains no credentials, base URL or
timestamps of the run. `replay` runs the scenario against a target and diffs with the recording; `compare` runs it against
two live targets (for example reference vs. new system, or to see how stable the reference is).
