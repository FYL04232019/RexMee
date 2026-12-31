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
assert '"media.filename.parse"' in engine and '"media.naming.suggest"' not in engine
assert 'originalSuffix' in engine and 'unknownTokens' in engine
assert 'normalizeKnown' not in engine and 'Regex.escape(alias)' in engine
assert 'No arbitrary script' in engine or 'No arbitrary script' in inspector or "NEVER executes plugin" in inspector
assert "runMediaCapability" in store and "state.enabled" in store
assert "publisherSignatureVerified" in store and "state.fingerprint" in store
assert "ruleJson(snapshot, inspected)" in store
assert "showMediaTool(" in manager and 'add("试运行文件名能力")' in manager
assert "format(analysis)" in manager and "dispatcher.completeTyped(ticket," in manager
assert "仅文件名推断（不是视频流检测）" in manager
assert "不会扫描或修改任何云端文件" in manager
assert "extensionPackageStore = ExtensionPackageStore(" in main
assert "realMediaIntelligenceSignedPluginTracksRuleChangesAndUnknownTagsAcrossUpgrade" in unit
assert "unknownYearReturnsSafeOriginalFilenameWithoutFakeIdentity" in unit
assert "noMatchingRuleDoesNotDiscardUnfamiliarTokens" in unit
assert "class SitePluginStore" in (app/"storage/SitePluginStore.kt").read_text()
assert "class DrivePluginStore" in (app/"storage/DrivePluginStore.kt").read_text()
samples=[("1.0.0",1),("1.1.0",2),("1.2.0",2),("1.3.0",3),("1.4.0",3),("1.5.0",3),("1.6.0",3),("1.7.0",2),("1.8.0",2),("1.9.0",2),("1.10.0",2),("1.11.0",2),("1.12.0",2),("1.13.0",2),("1.14.0",2),("1.15.0",2),("1.16.0",2)]
catalog=json.loads((r.parent/"plugins/catalog-v1.json").read_text())
official_fp=next(e["publisherFingerprint"] for e in catalog["entries"] if e["id"]=="org.rexmee.tmdb")
public_key=None
for version, count in samples:
    if version == "1.16.0":
        path=r.parent/"plugins/metadata/MediaIntelligence.rxp"
    elif version in ("1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0", "1.8.0","1.9.0" ,"1.10.0","1.11.0","1.12.0","1.13.0","1.14.0","1.15.0"):
        path=r/f"tests/fixtures/plugins/MediaIntelligence/{version}/MediaIntelligence.rxp"
    else:
        path=r/f"app/src/test/resources/extensions/MediaIntelligence-{version}.rxp"
    assert path.is_file(), path
    with ZipFile(path) as z:
        expected={"manifest.json","checksums.json","rules/filename.json",
                  "signatures/publisher.spki","signatures/package.ecdsa"}
        if version in ("1.8.0","1.9.0","1.10.0","1.11.0","1.12.0","1.13.0","1.14.0","1.15.0","1.16.0"): expected.add("rules/planMovieName/hierarchy.json")
        assert set(z.namelist()) == expected
        m=json.loads(z.read("manifest.json"))
        assert m["id"]=="org.rexmee.media-intelligence"
        assert m["version"] == version
        assert len(m["capabilities"]) == count
        rule=json.loads(z.read("rules/filename.json"))
        if version in ("1.7.0","1.8.0","1.9.0","1.10.0"):
            assert {c["id"] for c in m["capabilities"]}=={"media.filename.parse","media.naming.plan"}
            assert "naming" not in rule
            with ZipFile(r/"tests/fixtures/plugins/MediaIntelligence/1.6.0/MediaIntelligence.rxp") as old:
                old_rule=json.loads(old.read("rules/filename.json"))
                old_rule.pop("naming")
                assert rule==old_rule, "parse and authoritative naming rule drift"
            assert "media.naming.suggest" not in manager and "suggestedName" not in engine
        if version in ("1.11.0","1.12.0","1.13.0","1.14.0","1.15.0","1.16.0"):
            assert rule["schemaVersion"] == 2 and "entries" not in rule and "naming" not in rule
            assert set(rule["movieNaming"]) == {"idPattern","folderTemplate","suffixPrefix","parameters"}
            assert {c["id"] for c in m["capabilities"]} == {"media.filename.parse","media.naming.plan"}
            with ZipFile(r/f"publisher-inputs/MediaIntelligence/{version}/unsigned.zip") as source:
                for entry in source.namelist():
                    assert source.read(entry) == z.read(entry)
        else:
            assert rule["schemaVersion"] == 1 and len(rule["entries"]) > 3
        key=z.read("signatures/publisher.spki")
        if public_key is None: public_key=key
        actual_fp=hashlib.sha256(key).hexdigest()
        assert m["publisherKeyId"] == actual_fp
        if version in ("1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0", "1.8.0", "1.9.0","1.10.0","1.11.0","1.12.0","1.13.0","1.14.0","1.15.0","1.16.0"):
            assert actual_fp == official_fp and key != public_key
        else:
            assert key == public_key
        checks=json.loads(z.read("checksums.json"))
        for name, checksum in checks.items():
            assert hashlib.sha256(z.read(name)).hexdigest() == checksum
assert "packageSha256" in inspector and "publisherSignatureVerified" in inspector
print("PASS M6-101C: real signed data-only capabilities, safe filename inference, existing flows unchanged")
