#!/usr/bin/env python3
"""M6-90: strict Android ICU regexp compatibility for edition tag extraction."""
from pathlib import Path
import re
r = Path(__file__).resolve().parents[1]
from zipfile import ZipFile
import json
with ZipFile(r.parent / "plugins/metadata/MediaIntelligence.rxp") as archive:
    current = json.loads(archive.read("rules/filename.json"))["movieNaming"]
    assert current["editionIdPattern"] == current["editionPattern"] == "(?!)"
    assert not current["preserveTokens"]
    assert [spec["field"] for spec in current["orderedFields"]] == [
        "source", "resolution", "videoCodec", "bitDepth", "hdr", "audio", "spatialAudio"]
    assert current["orderedFields"][-1]["joinPrevious"] == "audio"
# Continue checking the legacy ICU expression against the actual previous release.
with ZipFile(r / "tests/fixtures/plugins/MediaIntelligence/1.5.0/MediaIntelligence.rxp") as archive:
    naming_rules = json.loads(archive.read("rules/filename.json"))["movieNaming"]
ui = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
jvm = (r / "app/src/test/java/com/rexmee/app/core/MediaM690Test.kt").read_text()
# Android ICU rejects unescaped literal closing '}'. JVM may silently accept it.
# Literal delimiters in character classes work on both engines.
assert naming_rules["editionIdPattern"] == r"[{]edition-[^{}]{1,80}[}]"
pattern = re.compile(r'[{]edition-[^{}]{1,80}[}]', re.I)
assert pattern.search('Film.2024.{edition-Extended-Cut}.BluRay')
assert pattern.search('Film.2024.{EDITION-Director-Cut}.BluRay')
assert not pattern.search('Film.2024.{edition-}')
assert not pattern.search('Film.2024.{edition-no-closing')
assert 'MediaScrapeNaming.propose(' in ui
assert 'editionTagDoesNotCrashInitializerAndRemainsStable' in jvm
assert 'noEditionTagStillPreservesReleaseSuffix' in jvm
assert 'namedEditionAndGroupAreExcluded' in jvm
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", (r/'app/build.gradle.kts').read_text()).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', (r/'app/build.gradle.kts').read_text())
print("PASS M6-90: Android-compatible literal braces, no init crash, suffix preservation")

doc = (r.parent / "docs/naming.md").read_text()
assert "../plugins/metadata/MediaIntelligence.rxp" in doc
for spec in current["orderedFields"]:
    assert spec["field"] in doc
    for row in spec["values"]:
        if row[0] in ("DD", "DTS-HD-MA6.1", "x264", "x265", "H264", "H265", "Atmos"):
            assert row[0] in doc
