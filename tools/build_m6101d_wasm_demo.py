#!/usr/bin/env python3
"""Generate TWO related, independently signed M6-101D test-only .rxp modules.

The transient key is generated once per invocation and never written into Git.
Both modules are signed by the same key, allowing 1.0 -> 1.1 -> rollback.
Do not reuse these ephemeral test publishers for permanent production plugins.
"""
import hashlib
import json
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

MOD = "0061736d0100000001070160027f7f017f030201000707010361646400000a0901070020002001"
# Actual Wasm MVP i32 binary function; replacing opcode changes the algorithm.
VERSIONS = (("1.0.0", "6a"), ("1.1.0", "6b"))


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def compact_json(item) -> bytes:
    return json.dumps(item, separators=(",", ":"), sort_keys=True).encode("utf-8")


def build(folder: Path):
    folder.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="rexmee-m6101d-signer-") as temp:
        base = Path(temp)
        private = base / "publisher.pem"
        public_pem = base / "public.pem"
        subprocess.run(["openssl", "ecparam", "-name", "prime256v1",
                        "-genkey", "-noout", "-out", str(private)], check=True)
        subprocess.run(["openssl", "pkey", "-in", str(private), "-pubout",
                        "-out", str(public_pem)], check=True, capture_output=True)
        pub = subprocess.check_output(["openssl", "pkey", "-pubin", "-in",
                                       str(public_pem), "-outform", "DER"])
        key_id = digest(pub)
        outputs = []
        for version, opcode in VERSIONS:
            module = bytes.fromhex(MOD + opcode + "0b")
            assert module[:8] == b"\x00asm\x01\x00\x00\x00"
            manifest = {
                "packageType": "rexmee.extension",
                "formatVersion": 1,
                "id": "org.rexmee.wasm-demo",
                "name": "Wasm 算法演示",
                "version": version,
                "publisherKeyId": key_id,
                "hostApi": {"min": 1, "max": 1},
                "runtime": {"type": "wasm", "modulePath": "modules/main.wasm"},
                "capabilities": [
                    {"id": "compute.i32.binary", "version": 1, "entry": "add"}
                ],
                "permissions": {
                    "networkDomains": [], "mediaBytes": False, "cloudWrite": False
                },
            }
            files = {"manifest.json": compact_json(manifest), "modules/main.wasm": module}
            checksums = compact_json({name: digest(data) for name, data in files.items()})
            source = base / "checksums.json"
            source.write_bytes(checksums)
            sig = base / "package.ecdsa"
            subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(private),
                            "-out", str(sig), str(source)], check=True)
            subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(public_pem),
                            "-signature", str(sig), str(source)], check=True,
                           capture_output=True)
            archive = folder / version / "WasmDemo.rxp"
            archive.parent.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED) as z:
                for name, data in files.items():
                    z.writestr(name, data)
                z.writestr("checksums.json", checksums)
                z.writestr("signatures/publisher.spki", pub)
                z.writestr("signatures/package.ecdsa", sig.read_bytes())
            with zipfile.ZipFile(archive) as z:
                assert set(z.namelist()) == {
                    "manifest.json", "modules/main.wasm", "checksums.json",
                    "signatures/publisher.spki", "signatures/package.ecdsa"
                }
                assert digest(z.read("signatures/publisher.spki")) == key_id
            outputs.append(archive)
            print("PASS signed", archive.name, "SHA256", digest(archive.read_bytes()))
        (folder / "WasmDemo-SHA256SUMS.txt").write_text(
            "".join(f"{digest(p.read_bytes())}  {p.parent.name}/{p.name}\n" for p in outputs),
            encoding="utf-8")
    print("PASS M6-101D signed same-publisher upgrade/rollback demo packages")


if __name__ == "__main__":
    build(Path(sys.argv[1] if len(sys.argv) > 1 else "dist"))
