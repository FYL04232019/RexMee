#!/usr/bin/env python3
"""Real signed package release-delta tests; temporary keys only."""
import importlib.util
import json
import base64
import os
from pathlib import Path
import tempfile
import unittest
from unittest import mock
import zipfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("release", ROOT / "RexMee/tools/prepare-extension-release.py")
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)
signer = release.stage.signer


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.repo = self.root / "repo"
        self.target = "plugins/metadata/PublisherTest.rxp"
        self.key = self.root / "test.pem"
        self.key.write_bytes(signer.openssl(["genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"]))
        self.fingerprint = signer.sha(signer.openssl(["pkey", "-in", str(self.key), "-pubout", "-outform", "DER"]))
        self.old = self.signed("1.0.0", self.repo / self.target)
        self.new = self.signed("1.1.0", self.root / "next/PublisherTest.rxp")
        release.catalog_builder.ROOT = self.repo
        release.catalog_builder.PLUGIN_ROOT = self.repo / "plugins"
        self.catalog = release.catalog_builder.build()
        for path in release.CATALOGS:
            self.write(path, self.catalog)
        self.write(release.CHANNEL, b'{"channel":"rexmee-plugin-feed-v1","sequence":7}\n')
        self.write(release.LOCK, b"")
        self.bundle = self.root / "release.zip"
        self.before = self.snapshot()

    def write(self, path, data):
        output = self.repo / path
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(data)

    def snapshot(self):
        return {p.relative_to(self.repo).as_posix(): p.read_bytes()
                for p in self.repo.rglob("*") if p.is_file()}

    def signed(self, version, output):
        manifest = {"packageType": "rexmee.extension", "formatVersion": 1,
                    "id": "org.rexmee.publisher-test", "name": "Publisher Test", "version": version,
                    "hostApi": {"min": 1, "max": 1}, "publisherKeyId": self.fingerprint,
                    "runtime": {"type": "declarative", "rulesPath": "rules/main.json"},
                    "capabilities": [{"id": "media.filename.parse", "version": 1, "entry": "parseFilename"}],
                    "permissions": {"networkDomains": [], "mediaBytes": False, "cloudWrite": False}}
        unsigned = self.root / "unsigned.zip"
        with zipfile.ZipFile(unsigned, "w") as archive:
            archive.writestr("manifest.json", json.dumps(manifest))
            archive.writestr("rules/main.json", '{"tag":"WEB-DL"}')
        output.parent.mkdir(parents=True, exist_ok=True)
        signer.sign_package(unsigned, self.key, self.fingerprint, output)
        return output

    def prepare(self, package=None, sequence=7, catalog_hash=None, package_hash=None):
        package = package or self.new
        return release.prepare(self.repo, package, package_hash or signer.sha(package.read_bytes()),
                               catalog_hash or signer.sha(self.catalog), sequence, self.bundle)

    def rejected(self, **kwargs):
        before = self.snapshot()
        with self.assertRaises((ValueError, AssertionError, KeyError)):
            self.prepare(**kwargs)
        self.assertFalse(self.bundle.exists())
        self.assertEqual(before, self.snapshot())

    def test_release_delta_and_existing_generators(self):
        report = self.prepare()
        self.assertEqual("PREPARED_NOT_PUBLISHED", report["status"])
        self.assertEqual(8, report["sequence"])
        self.assertEqual(self.before, self.snapshot())
        with zipfile.ZipFile(self.bundle) as archive:
            for path, digest in report["files"].items():
                self.assertEqual(digest, signer.sha(archive.read(path)))
            self.assertEqual(self.old.read_bytes(), archive.read(
                "RexMee/tests/fixtures/plugins/PublisherTest/1.0.0/PublisherTest.rxp"))
            self.assertEqual(self.new.read_bytes(), archive.read(self.target))
            for path in report["files"]:
                self.write(path, archive.read(path))
        release.catalog_builder.ROOT = self.repo
        release.catalog_builder.PLUGIN_ROOT = self.repo / "plugins"
        rebuilt = release.catalog_builder.build()
        for path in release.CATALOGS:
            self.assertEqual(rebuilt, (self.repo / path).read_bytes())
        release.feed_builder.ROOT = self.repo
        release.feed_builder.CATALOG = self.repo / release.CATALOGS[0]
        release.feed_builder.CHANNEL = self.repo / release.CHANNEL
        feed, _ = release.feed_builder.build_bytes()
        self.assertEqual(report["unsignedFeedSha256"], signer.sha(feed))
        self.assertEqual("1.1.0", json.loads(feed)["catalog"]["entries"][0]["version"])

    def test_wrong_base_sequence_hash_and_catalog_parity(self):
        self.rejected(sequence=6)
        self.rejected(catalog_hash="0" * 64)
        self.rejected(package_hash="0" * 64)
        self.write(release.CATALOGS[1], b"{}")
        self.rejected()

    def test_same_version_and_wrong_publisher(self):
        self.rejected(package=self.old)
        self.key.write_bytes(signer.openssl(["genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"]))
        self.fingerprint = signer.sha(signer.openssl(["pkey", "-in", str(self.key), "-pubout", "-outform", "DER"]))
        other = self.signed("1.2.0", self.root / "other/PublisherTest.rxp")
        self.rejected(package=other)

    def test_tampered_signed_package_even_with_matching_archive_hash(self):
        target = self.root / "tampered/PublisherTest.rxp"
        target.parent.mkdir()
        with zipfile.ZipFile(self.new) as original, zipfile.ZipFile(target, "w") as output:
            for name in original.namelist():
                output.writestr(name, b'{}' if name == "rules/main.json" else original.read(name))
        self.rejected(package=target)

    def test_original_lock_and_history_conflict(self):
        self.write(release.LOCK, (signer.sha(self.old.read_bytes()) + "  " + self.target + "\n").encode())
        self.rejected()
        self.write(release.LOCK, b"")
        self.write("RexMee/tests/fixtures/plugins/PublisherTest/1.0.0/PublisherTest.rxp", b"conflict")
        self.rejected()

    def test_sequence_exhaustion_and_existing_output(self):
        self.write(release.CHANNEL, b'{"channel":"rexmee-plugin-feed-v1","sequence":2147483647}')
        self.rejected(sequence=2147483647)
        self.write(release.CHANNEL, self.before[release.CHANNEL])
        self.prepare()
        original = self.bundle.read_bytes()
        with self.assertRaises(ValueError):
            self.prepare()
        self.assertEqual(original, self.bundle.read_bytes())

    def protected_request(self):
        protected = release.module("protected_release", ROOT / "RexMee/tools/run-protected-plugin-release.py")
        source_path = "RexMee/publisher-inputs/PublisherTest/1.1.0/unsigned.zip"
        unsigned = (self.root / "unsigned.zip").read_bytes()
        self.write(source_path, unsigned)
        request_path = "RexMee/publisher-requests/PublisherTest.json"
        request = {"schemaVersion": 1, "pluginId": "org.rexmee.publisher-test",
                   "sourcePath": source_path, "sourceSha256": signer.sha(unsigned),
                   "catalogSha256": signer.sha(self.catalog), "sequence": 7}
        raw = json.dumps(request).encode()
        self.write(request_path, raw)
        return protected, request_path, signer.sha(raw)

    def test_protected_signing_to_release_bundle_with_encrypted_test_key(self):
        protected, request_path, digest = self.protected_request()
        encrypted = signer.openssl(["pkcs8", "-topk8", "-in", str(self.key),
                                    "-passout", "pass:temporary-test-only"])
        before = self.snapshot()
        with mock.patch.dict(os.environ, {protected.KEY_ENV: base64.b64encode(encrypted).decode(),
                                         signer.PASSPHRASE: "temporary-test-only"}):
            report = protected.execute(self.repo, request_path, digest, self.bundle)
        self.assertEqual("PREPARED_NOT_PUBLISHED", report["status"])
        self.assertEqual(self.fingerprint, report["publisherFingerprint"])
        self.assertEqual(before, self.snapshot())
        self.assertEqual(signer.sha(self.bundle.read_bytes()), report["bundleSha256"])
        with zipfile.ZipFile(self.bundle) as archive:
            for name in archive.namelist():
                self.assertNotIn(b"PRIVATE KEY", archive.read(name))
                self.assertNotIn(b"temporary-test-only", archive.read(name))
                self.assertNotIn("publisher-inputs", name)
                self.assertNotIn("publisher-requests", name)

    def test_protected_rotation_and_following_same_key_upgrade(self):
        old_fingerprint = self.fingerprint
        old_key = self.key.read_bytes()
        next_key = self.root / "next.pem"
        next_key.write_bytes(signer.openssl([
            "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"]))
        self.fingerprint = signer.sha(signer.openssl([
            "pkey", "-in", str(next_key), "-pubout", "-outform", "DER"]))
        self.key = next_key
        self.signed("1.1.0", self.root / "unapproved/PublisherTest.rxp")
        protected, request_path, _ = self.protected_request()
        request = json.loads((self.repo / request_path).read_bytes())
        request.update(schemaVersion=2, nextPublisherFingerprint=self.fingerprint)
        raw = json.dumps(request).encode()
        self.write(request_path, raw)
        env = {protected.KEY_ENV: base64.b64encode(old_key).decode(), signer.PASSPHRASE: "",
               protected.NEXT_KEY_ENV: base64.b64encode(next_key.read_bytes()).decode(),
               protected.NEXT_PASSPHRASE: ""}
        with mock.patch.dict(os.environ, {**env, protected.KEY_ENV: env[protected.NEXT_KEY_ENV]}):
            with self.assertRaisesRegex(ValueError, "Signing key does not match"):
                protected.execute(self.repo, request_path, signer.sha(raw), self.bundle)
        self.assertFalse(self.bundle.exists())
        with mock.patch.dict(os.environ, env):
            report = protected.execute(self.repo, request_path, signer.sha(raw), self.bundle)
        self.assertEqual(self.fingerprint, report["publisherFingerprint"])
        with zipfile.ZipFile(self.bundle) as archive:
            delta = json.loads(archive.read("release-review.json"))
            self.assertEqual(old_fingerprint, delta["previousPublisherFingerprint"])
            self.assertEqual(self.fingerprint, delta["publisherFingerprint"])
            signed_bytes = archive.read(self.target)
            for path in delta["files"]:
                self.assertNotIn(b"PRIVATE KEY", archive.read(path))
                self.write(path, archive.read(path))
        signed = self.root / "rotated" / "PublisherTest.rxp"
        signed.parent.mkdir()
        signed.write_bytes(signed_bytes)
        with zipfile.ZipFile(signed) as archive:
            manifest_bytes = archive.read("manifest.json")
            self.assertEqual(signer.rotation_statement(json.loads(manifest_bytes), manifest_bytes,
                old_fingerprint, self.fingerprint), json.loads(archive.read(signer.ROTATION_STATEMENT)))
        self.bundle.unlink()
        self.catalog = (self.repo / release.CATALOGS[0]).read_bytes()
        subsequent = self.signed("1.2.0", self.root / "subsequent/PublisherTest.rxp")
        after = self.prepare(package=subsequent, sequence=8)
        self.assertEqual("1.1.0", after["previousVersion"])
        self.assertEqual("1.2.0", after["version"])
        self.assertEqual(self.fingerprint, after["previousPublisherFingerprint"])

    def test_protected_request_and_key_rejections_do_not_emit_bundle(self):
        protected, request_path, digest = self.protected_request()
        with mock.patch.dict(os.environ, {protected.KEY_ENV: ""}):
            protected.reviewed_request(self.repo, request_path, digest)
            with self.assertRaises(ValueError):
                protected.execute(self.repo, request_path, digest, self.bundle)
        unrelated = signer.openssl(["genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"])
        with mock.patch.dict(os.environ, {protected.KEY_ENV: base64.b64encode(unrelated).decode(),
                                         signer.PASSPHRASE: ""}):
            with self.assertRaises(ValueError):
                protected.execute(self.repo, request_path, digest, self.bundle)
            with self.assertRaises(ValueError):
                protected.execute(self.repo, request_path, "0" * 64, self.bundle)
        self.write("RexMee/publisher-inputs/PublisherTest/1.1.0/unsigned.zip", b"changed")
        with self.assertRaises(ValueError):
            protected.reviewed_request(self.repo, request_path, digest)
        self.assertFalse(self.bundle.exists())


if __name__ == "__main__":
    unittest.main()
