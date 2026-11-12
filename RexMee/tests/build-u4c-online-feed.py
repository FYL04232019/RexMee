#!/usr/bin/env python3
"""Build the public-only catalog and archives. Signing happens with fixed APK key in Actions."""
import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "plugins/catalog-v1.json"
CHANNEL = ROOT / "plugins/feed-channel.json"
OUT = ROOT / "RexMee/tests/fixtures/u4c-online-feed"

def build_bytes():
    manifest = json.loads(CATALOG.read_text(encoding="utf-8"))
    control = json.loads(CHANNEL.read_text(encoding="utf-8"))
    assert set(control) == {"channel", "sequence"}
    assert control["channel"] == "rexmee-plugin-feed-v1"
    assert type(control["sequence"]) is int and 1 <= control["sequence"] <= 2147483647
    assert manifest["origin"] == "FYL04232019/RexMee"
    assert len(manifest["entries"]) in range(1, 65)
    for entry in manifest["entries"]:
        path = entry["path"]
        assert re.fullmatch(
            r"plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*[.]rxp",
            path), path
        payload = (ROOT / path).read_bytes()
        assert len(payload) == entry["size"], path
        assert hashlib.sha256(payload).hexdigest() == entry["sha256"], path
    signed = {
        "schemaVersion": 1,
        "channel": "rexmee-plugin-feed-v1",
        "sequence": control["sequence"],
        "catalog": manifest,
    }
    return (json.dumps(signed, ensure_ascii=False, sort_keys=True,
                       separators=(",", ":")) + "\n").encode("utf-8"), manifest

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, default=OUT)
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    body, index = build_bytes()
    if args.verify:
        assert (args.out / "feed/catalog-v1.json").read_bytes() == body, "unsigned feed is stale"
        for entry in index["entries"]:
            assert (args.out / entry["path"]).read_bytes() == (ROOT / entry["path"]).read_bytes()
        print("PASS U4c: signed-feed payload canonical and all .rxp bytes match")
        return
    (args.out / "feed").mkdir(parents=True, exist_ok=True)
    (args.out / "feed/catalog-v1.json").write_bytes(body)
    for entry in index["entries"]:
        p = args.out / entry["path"]
        p.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / entry["path"], p)
    (args.out / "index.html").write_text(
        "<!doctype html><html><meta charset='utf-8'><title>RexMee Plugin Feed</title>"
        "<body>RexMee official signed plugin catalog</body></html>\n",
        encoding="utf-8")
    print("Prepared U4c feed and", len(index["entries"]), "original .rxp archives")

if __name__ == "__main__":
    main()
