#!/usr/bin/env python3
"""Build M6-102A signed declarative stream comparison sample (.rxp).

Publisher key is ephemeral per GitHub Release. The sample must be imported
as a fresh plugin, not treated as a key-stable production update channel.
Neither the APK signing identity nor cloud credentials are used here.
"""
import hashlib
import json
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def canonical_json(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def sha256(value):
    return hashlib.sha256(value).hexdigest()


def build(folder: Path):
    folder.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="rexmee-stream-plugin-") as temporary:
        work = Path(temporary)
        priv = work / "publisher.pem"
        pub = work / "publisher-pub.pem"
        subprocess.run(["openssl", "ecparam", "-name", "prime256v1",
                        "-genkey", "-noout", "-out", str(priv)], check=True)
        subprocess.run(["openssl", "pkey", "-in", str(priv), "-pubout",
                        "-out", str(pub)], check=True, capture_output=True)
        spki = subprocess.check_output(["openssl", "pkey", "-pubin",
                                        "-in", str(pub), "-outform", "DER"])
        entries = [
            ("resolution", "2160p", ["2160p", "4K"]),
            ("resolution", "1080p", ["1080p"]),
            ("resolution", "720p", ["720p"]),
            ("videoCodec", "H.265", ["H265", "x265", "HEVC"]),
            ("videoCodec", "H.264", ["H264", "x264", "AVC"]),
            ("videoCodec", "AV1", ["AV1"]),
            ("audio", "E-AC-3", ["DDP5.1", "DDP", "EAC3"]),
            ("audio", "AC-3", ["AC3", "DD5.1"]),
            ("audio", "AAC", ["AAC2.0", "AAC"]),
            ("audio", "Opus", ["Opus"]),
            ("source", "WEB-DL", ["WEB-DL", "WEBDL"]),
            ("source", "BluRay", ["BluRay", "BDRip"]),
        ]
        rules = {
            "schemaVersion": 1,
            "entries": [{"field": field, "value": value, "aliases": aliases}
                        for field, value, aliases in entries],
            "naming": {"separator": ".", "normalizeKnown": True},
            "streamMappings": {
                "videoCodec": {
                    "video/avc": "H.264",
                    "video/hevc": "H.265",
                    "video/av01": "AV1",
                    "video/x-vnd.on2.vp9": "VP9",
                },
                "audio": {
                    "audio/mp4a-latm": "AAC",
                    "audio/eac3": "E-AC-3",
                    "audio/ac3": "AC-3",
                    "audio/opus": "Opus",
                    "audio/vorbis": "Vorbis",
                    "audio/mpeg": "MP3",
                },
            },
        }
        manifest = {
            "packageType": "rexmee.extension",
            "formatVersion": 1,
            "id": "org.rexmee.stream-intelligence",
            "name": "Stream Intelligence",
            "version": "1.0.0",
            "publisherKeyId": sha256(spki),
            "hostApi": {"min": 1, "max": 1},
            "runtime": {"type": "declarative", "rulesPath": "rules/filename.json"},
            "capabilities": [
                {"id": "media.filename.parse", "version": 1, "entry": "parseFilename"},
                {"id": "media.naming.suggest", "version": 1, "entry": "suggestName"},
                {"id": "media.stream.inspect", "version": 1, "entry": "inspectStream"},
            ],
            # Host extracts a bounded summary after an explicit file selection.
            # The plugin sees no media bytes, file descriptors or cloud accounts.
            "permissions": {"networkDomains": [], "mediaBytes": False, "cloudWrite": False},
        }
        files = {
            "manifest.json": canonical_json(manifest),
            "rules/filename.json": canonical_json(rules),
        }
        checksums = canonical_json({name: sha256(data) for name, data in files.items()})
        checksum_file = work / "checksums.json"
        checksum_file.write_bytes(checksums)
        signature_file = work / "package.ecdsa"
        subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(priv),
                        "-out", str(signature_file), str(checksum_file)], check=True)
        subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(pub),
                        "-signature", str(signature_file), str(checksum_file)],
                       check=True, capture_output=True)
        output = folder / "M6-102A-StreamIntelligence-1.0.0.rxp"
        with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name, data in files.items():
                archive.writestr(name, data)
            archive.writestr("checksums.json", checksums)
            archive.writestr("signatures/publisher.spki", spki)
            archive.writestr("signatures/package.ecdsa", signature_file.read_bytes())
        with zipfile.ZipFile(output) as archive:
            assert sha256(archive.read("signatures/publisher.spki")) == manifest["publisherKeyId"]
            assert set(archive.namelist()) == {
                "manifest.json", "rules/filename.json", "checksums.json",
                "signatures/publisher.spki", "signatures/package.ecdsa"
            }
        (folder / "M6-102A-StreamIntelligence-SHA256SUMS.txt").write_text(
            f"{sha256(output.read_bytes())}  {output.name}\n", encoding="utf-8"
        )
        print(f"PASS signed {output.name}, SHA256 {sha256(output.read_bytes())}")


if __name__ == "__main__":
    build(Path(sys.argv[1] if len(sys.argv) > 1 else "dist"))
