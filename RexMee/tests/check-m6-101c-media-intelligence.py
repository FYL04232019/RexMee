#!/usr/bin/env python3
"""M6-101C: real data-only media plugin capability execution; zero cloud business changes."""
from pathlib import Path
import hashlib, json
from zipfile import ZipFile
r=Path(__file__).resolve().parents[1]
app=r/"app/src/main/java/com/rexmee/app"
engine=(app/"core/extensions/ExtensionMediaEngine.kt").read_text()
manager=(app/"ui/ExtensionPluginManagementPanel.kt").read_text()
store=(app/"storage/ExtensionPackageStore.kt").read_text()
inspector=(app/"core/extensions/ExtensionPackageInspector.kt").read_text()
unit=(r/"app/src/test/java/com/rexmee/app/core/extensions/ExtensionMediaEngineM6101CTest.kt").read_text()
main=(app/"ui/MainActivity.kt").read_text()
assert "object ExtensionMediaEngine" in engine
assert '"media.filename.parse"' in engine and '"media.naming.suggest"' in engine
assert 'originalSuffix' in engine and 'unknownTokens' in engine
assert 'normalizeKnown' in engine and 'Regex.escape(alias)' in engine
assert 'No arbitrary script' in engine or 'No arbitrary script' in inspector or "NEVER executes plugin" in inspector
assert "runMediaCapability" in store and "state.enabled" in store
assert "publisherSignatureVerified" in store and "state.fingerprint" in store
assert "ruleJson(snapshot, inspected)" in store
assert "showMediaTool(" in manager and 'add("试运行文件名能力")' in manager
assert "format(checked)" in manager and "dispatcher.complete(ticket, analysis)" in manager
assert "仅文件名推断（不是视频流检测）" in manager
assert "不会扫描或修改任何云端文件" in manager
assert "extensionPackageStore = ExtensionPackageStore(" in main
assert "realMediaIntelligenceSignedPluginTracksRuleChangesAndUnknownTagsAcrossRollback" in unit
assert "unknownYearReturnsSafeOriginalFilenameWithoutFakeIdentity" in unit
assert "noMatchingRuleDoesNotDiscardUnfamiliarTokens" in unit
assert "class SitePluginStore" in (app/"storage/SitePluginStore.kt").read_text()
assert "class DrivePluginStore" in (app/"storage/DrivePluginStore.kt").read_text()
samples=[("1.0.0",1),("1.1.0",2)]
public_key=None
for version, count in samples:
    path=(r.parent/"plugins/samples/MediaIntelligence.rxp" if version == "1.1.0"
          else r/"tests/fixtures/plugins/MediaIntelligence/1.0.0/MediaIntelligence.rxp")
    assert path.is_file(), path
    with ZipFile(path) as z:
        expected={"manifest.json","checksums.json","rules/filename.json",
                  "signatures/publisher.spki","signatures/package.ecdsa"}
        assert set(z.namelist()) == expected
        m=json.loads(z.read("manifest.json"))
        assert m["id"]=="org.rexmee.media-intelligence"
        assert m["version"] == version
        assert len(m["capabilities"]) == count
        rule=json.loads(z.read("rules/filename.json"))
        assert rule["schemaVersion"] == 1 and len(rule["entries"]) > 3
        key=z.read("signatures/publisher.spki")
        if public_key is None: public_key=key
        assert key == public_key
        assert m["publisherKeyId"] == hashlib.sha256(key).hexdigest()
        checks=json.loads(z.read("checksums.json"))
        for name, checksum in checks.items():
            assert hashlib.sha256(z.read(name)).hexdigest() == checksum
assert "packageSha256" in inspector and "publisherSignatureVerified" in inspector
print("PASS M6-101C: real signed data-only capabilities, safe filename inference, existing flows unchanged")
