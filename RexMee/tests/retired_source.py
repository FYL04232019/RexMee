"""Read-only historical source fixtures, never built or used by the App."""
from pathlib import Path
from hashlib import sha256
import json
ROOT=Path(__file__).resolve().parent/"fixtures/retired-0.7.156"
HASHES=json.loads((ROOT/"SHA256.json").read_text())
NEW_ROOT=ROOT.parent/"retired-0.7.157"
NEW_HASHES=json.loads((NEW_ROOT/"SHA256.json").read_text())
def historical(path):
    if path in NEW_HASHES:
        raw=(NEW_ROOT/(path+".txt")).read_bytes()
        assert sha256(raw).hexdigest()==NEW_HASHES[path], path
        return raw.decode("utf-8")
    raw=(ROOT/(path+".txt")).read_bytes()
    assert sha256(raw).hexdigest()==HASHES[path], path
    return raw.decode("utf-8")
