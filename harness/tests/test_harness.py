"""Offline tests (no reference needed): python3 -I -m unittest discover -s tests   (run from harness/ with PYTHONPATH=.)"""
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from ocharness import diff, golden_l1, normalize, paths, scenario  # noqa: E402

FIX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures")
RULES = normalize.load_rules()


class Norm(unittest.TestCase):
    def test_uuid_numbering_is_consistent_and_sort_ignores_generated_values(self):
        n = normalize.Normalizer(RULES + [{"id": "s", "type": "json-sort", "paths": ["l"]}])
        a = "aaaaaaaa-0000-4000-8000-000000000001"
        b = "bbbbbbbb-0000-4000-8000-000000000002"
        out = n.json_value({"l": ["x " + b, "x " + a, "y " + a]})
        self.assertEqual(sorted(out["l"]), ["x <uuid:1>", "x <uuid:2>", "y <uuid:2>"])
        self.assertEqual(len(set(out["l"])), 3)

    def test_two_runs_with_different_ids_normalise_equal(self):
        def run(i1, i2):
            n = normalize.Normalizer(RULES, ["http://h:1"], ids={i1: "ev"})
            return n.json_value({"id": i1, "url": "http://h:1/x/" + i1 + "/" + i2, "t": "2026-01-01T10:00:00Z"})
        self.assertEqual(run("aaaaaaaa-0000-4000-8000-000000000001", "cccccccc-0000-4000-8000-000000000003"),
                         run("bbbbbbbb-0000-4000-8000-000000000002", "dddddddd-0000-4000-8000-000000000004"))

    def test_numeric_id_whole_token_only(self):
        n = normalize.Normalizer(RULES, ids={"588": "wf"})
        self.assertEqual(n.string('id="588" x=15880'), 'id="<id:wf>" x=15880')

    def test_numeric_json_ids_are_replaced_only_when_captured_and_long_enough(self):
        n = normalize.Normalizer(RULES, ids={"1689": "wf", "42": "short"})
        self.assertEqual(n.json_value({"id": 1689, "n": [1689, 16890], "short": 42, "dur": 5000, "flag": True}),
                         {"id": "<id:wf>", "n": ["<id:wf>", 16890], "short": 42, "dur": 5000, "flag": True})

    def test_declared_json_or_xml_that_does_not_parse_is_compared_as_text(self):
        n = normalize.Normalizer(RULES)
        self.assertEqual(n.body("json", b"Unable to parse device\n"), ("text", ["Unable to parse device", ""]))
        self.assertEqual(n.body("xml", b"<broken"), ("text", ["<broken"]))

    def test_host_aliases_given_as_host_port_are_normalised(self):
        n = normalize.Normalizer(RULES, ["http://127.0.0.1:8080", "localhost:8080"])
        self.assertEqual(n.string("http://localhost:8080/a http://127.0.0.1:8080/b localhost:8080"), "<base>/a <base>/b <host>")

    def test_uuid_ids_match_case_insensitively(self):
        n = normalize.Normalizer(RULES, ids={"aaaaaaaa-0000-4000-8000-000000000001": "ev"})
        self.assertEqual(n.string("ROLE_EPISODE_AAAAAAAA-0000-4000-8000-000000000001_READ x aaaaaaaa-0000-4000-8000-000000000001"), "ROLE_EPISODE_<id:ev>_READ x <id:ev>")

    def test_random_hex_ids_match_inside_names_and_case_insensitively(self):
        n = normalize.Normalizer(RULES, ids={"1a2b3c4d": "tag"})
        self.assertEqual(n.string("acl-1a2b3c4d g1a2b3c4d ROLE_USER_U1A2B3C4D"), "acl-<id:tag> g<id:tag> ROLE_USER_U<id:tag>")

    def test_json_drop_where_keeps_static_collections(self):
        rules = RULES + [{"id": "d", "type": "json-drop-where", "paths": ["**.fields.*"], "keys": ["collection"], "unless": {"id": ["language"]}}]
        n = normalize.Normalizer(rules)
        out = n.json_value([{"fields": [{"id": "language", "collection": {"eng": "English"}}, {"id": "creator", "collection": {"Someone": "x"}}]}])
        self.assertEqual(out, [{"fields": [{"collection": {"eng": "English"}, "id": "language"}, {"id": "creator"}]}])

    def test_json_sort_by_several_keys(self):
        rules = RULES + [{"id": "s", "type": "json-sort", "paths": ["m"], "by": ["flavor", "width"]}]
        n = normalize.Normalizer(rules)
        out = n.json_value({"m": [{"flavor": "b", "width": 1}, {"flavor": "a", "width": 9}, {"flavor": "a", "width": 2}]})
        self.assertEqual([(x["flavor"], x["width"]) for x in out["m"]], [("a", 2), ("a", 9), ("b", 1)])

    def test_compact_iso_timestamp(self):
        n = normalize.Normalizer(RULES)
        self.assertEqual(n.string("ingest_start_date=20261021T160805Z"), "ingest_start_date=<timestamp>")

    def test_text_blocks_are_sorted(self):
        rules = RULES + [{"id": "b", "type": "text-sort-blocks", "begin": "BEGIN:VEVENT", "end": "END:VEVENT"}]
        n = normalize.Normalizer(rules)
        _, out = n.body("text", b"BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:b\nEND:VEVENT\nBEGIN:VEVENT\nUID:a\nEND:VEVENT\nEND:VCALENDAR\n")
        self.assertEqual(out[:6], ["BEGIN:VCALENDAR", "BEGIN:VEVENT", "UID:a", "END:VEVENT", "BEGIN:VEVENT", "UID:b"])

    def test_base64_payload_is_decoded_before_ids_are_replaced(self):
        import base64
        payload = base64.b64encode(b"event.location=agent-1a2b3c4d\nx=y").decode()
        rules = RULES + [{"id": "b", "type": "regex-base64", "pattern": "^ATTACH[^:]*:([A-Za-z0-9+/=]+)$", "fields": ["$text"]}]
        n = normalize.Normalizer(rules, ids={"1a2b3c4d": "agent"})
        _, out = n.body("text", ("ATTACH;X=1:%s\n" % payload).encode())
        self.assertEqual(out[0], "ATTACH;X=1:event.location=agent-<id:agent>\\nx=y")

    def test_xml_canonical(self):
        n = normalize.Normalizer(RULES)
        a = n.xml_text('<m:a xmlns:m="urn:x" b="1" a="2"><m:c>t</m:c></m:a>')
        b = normalize.Normalizer(RULES).xml_text("<q:a  a='2' b='1' xmlns:q='urn:x'>\n <q:c>t</q:c></q:a>")
        self.assertEqual(a, b)


class Paths(unittest.TestCase):
    def test_walk(self):
        d = {"a": [{"b": 1}, {"b": 2}], "c": {"b": 3}}
        self.assertEqual(paths.get(d, "a[1].b"), 2)
        self.assertEqual(sorted(v for _, _, v, _ in paths.walk(d, paths.parse("**.b"))), [1, 2, 3])


class Diff(unittest.TestCase):
    def test_json_and_text(self):
        e = [{"step": "s", "status": 200, "body_kind": "json", "body": {"a": 1, "b": [1, 2]}}]
        a = [{"step": "s", "status": 200, "body_kind": "json", "body": {"a": 2, "b": [1], "c": 0}}]
        kinds = sorted((d["kind"], d["path"]) for d in diff.diff_observations(e, a))
        self.assertEqual(kinds, [("changed", "body.a"), ("extra", "body.c"), ("missing", "body.b[1]")])
        self.assertTrue(diff.render(diff.diff_observations(e, a)))


class Scenarios(unittest.TestCase):
    def test_corpus_loads(self):
        corpus = os.path.join(os.path.dirname(FIX), "..", "corpus")
        for f in sorted(os.listdir(corpus)):
            if f.endswith(".json"):
                scenario.load(os.path.join(corpus, f))

    def test_condition(self):
        class R:
            status, body, headers = 200, b'{"s": "OK"}', [("Content-Type", "application/json")]
            def header(self, n): return "application/json"
        parsed = scenario.parse_body(R())
        self.assertTrue(scenario.condition_holds({"json": "s", "equals": "OK"}, R(), parsed))
        self.assertFalse(scenario.condition_holds({"json": "s", "in": ["X"]}, R(), parsed))


class L1(unittest.TestCase):
    def test_same_after_normalisation(self):
        self.assertEqual(golden_l1.compare(os.path.join(FIX, "l1-expected.json"), os.path.join(FIX, "l1-actual-same.json"), RULES), [])

    def test_changed(self):
        d = golden_l1.compare(os.path.join(FIX, "l1-expected.json"), os.path.join(FIX, "l1-actual-changed.json"), RULES)
        self.assertEqual({x["step"] for x in d}, {"mp", "list", "err"})


if __name__ == "__main__":
    unittest.main()
