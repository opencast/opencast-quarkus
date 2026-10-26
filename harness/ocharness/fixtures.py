"""Generated media fixtures (no adopter data, no network). Cached under harness/work/fixtures by parameter hash."""
import hashlib
import json
import os
import shutil
import subprocess

WORK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "work", "fixtures")


def generate(spec):
    kind = spec.get("type")
    if kind != "ffmpeg-testsrc":
        raise ValueError("unknown fixture type %r" % kind)
    key = hashlib.sha256(json.dumps(spec, sort_keys=True).encode()).hexdigest()[:16]
    ext = spec.get("container", "mp4")
    path = os.path.abspath(os.path.join(WORK, "%s.%s" % (key, ext)))
    if os.path.exists(path):
        return path
    if not shutil.which("ffmpeg"):
        raise RuntimeError("ffmpeg is needed on the host to generate fixtures")
    os.makedirs(WORK, exist_ok=True)
    d, size, rate = spec.get("duration", 5), spec.get("size", "320x240"), spec.get("rate", 25)
    cmd = ["ffmpeg", "-loglevel", "error", "-y"]
    if spec.get("video", True):
        cmd += ["-f", "lavfi", "-i", "testsrc=duration=%s:size=%s:rate=%s" % (d, size, rate)]
    if spec.get("audio", True):
        cmd += ["-f", "lavfi", "-i", "sine=duration=%s" % d]
    if spec.get("video", True):
        cmd += ["-c:v", "libx264", "-pix_fmt", "yuv420p"]
    if spec.get("audio", True):
        cmd += ["-c:a", spec.get("audio_codec", "aac")] + (["-shortest"] if spec.get("video", True) else [])
    cmd += [path + ".tmp." + ext]
    subprocess.run(cmd, check=True)
    os.rename(path + ".tmp." + ext, path)
    return path
