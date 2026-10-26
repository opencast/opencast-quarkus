"""Minimal HTTP client (http.client): no redirects followed, multipart builder, basic auth."""
import base64
import http.client
import json
import os
import uuid
import urllib.parse


class Response:
    def __init__(self, status, headers, body, elapsed):
        self.status, self.headers, self.body, self.elapsed = status, headers, body, elapsed

    def header(self, name):
        for k, v in self.headers:
            if k.lower() == name.lower():
                return v
        return None


def build_body(req, resolve_file):
    """req: dict with json / form / multipart / body. Returns (content_type or None, bytes or None)."""
    if "json" in req:
        return "application/json", json.dumps(req["json"]).encode()
    if "form" in req:
        return "application/x-www-form-urlencoded", urllib.parse.urlencode(req["form"], doseq=True).encode()
    if "body" in req:
        return req.get("content_type"), req["body"].encode()
    if "multipart" in req:
        boundary = "----ocharness" + uuid.uuid4().hex
        out = []
        for part in req["multipart"]:
            head = 'Content-Disposition: form-data; name="%s"' % part["name"]
            if "file" in part or "fixture" in part:
                path = resolve_file(part)
                head += '; filename="%s"' % part.get("filename", os.path.basename(path))
                head += "\r\nContent-Type: %s" % part.get("content_type", "application/octet-stream")
                with open(path, "rb") as f:
                    data = f.read()
            else:
                data = str(part["value"]).encode()
                if "content_type" in part:
                    head += "\r\nContent-Type: %s" % part["content_type"]
            out.append(("--%s\r\n%s\r\n\r\n" % (boundary, head)).encode() + data + b"\r\n")
        out.append(("--%s--\r\n" % boundary).encode())
        return "multipart/form-data; boundary=" + boundary, b"".join(out)
    return None, None


def send(base_url, method, path, query=None, headers=None, content_type=None, body=None, auth=None, timeout=120):
    import time
    u = urllib.parse.urlsplit(base_url)
    full = (u.path.rstrip("/") + path)
    if query:
        full += ("&" if "?" in full else "?") + urllib.parse.urlencode(query, doseq=True)
    hdrs = {"Accept": "*/*"}
    hdrs.update(headers or {})
    if content_type:
        hdrs["Content-Type"] = content_type
    if auth:
        hdrs["Authorization"] = "Basic " + base64.b64encode(auth.encode()).decode()
    cls = http.client.HTTPSConnection if u.scheme == "https" else http.client.HTTPConnection
    conn = cls(u.hostname, u.port, timeout=timeout)
    t0 = time.time()
    try:
        conn.request(method, full, body=body, headers=hdrs)
        r = conn.getresponse()
        data = r.read()
        return Response(r.status, r.getheaders(), data, time.time() - t0)
    finally:
        conn.close()
