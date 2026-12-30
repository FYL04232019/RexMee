#!/usr/bin/env python3
"""M6-90: strict Android ICU regexp compatibility for edition tag extraction."""
from pathlib import Path
import re
r = Path(__file__).resolve().parents[1]
from zipfile import ZipFile
import json
with ZipFile(r.parent / "plugins/metadata/MediaIntelligence.rxp") as archive:
    naming = json.loads(archive.read("rules/filename.json"))["movieNaming"]
    assert not any(k in naming for k in ("editionIdPattern","editionPattern","preserveTokens","orderedFields"))
    current = naming["parameters"]
    assert [row["field"] for row in current["orderedFields"]] == [
        "source","resolution","videoCodec","bitDepth","hdr","audio","spatialAudio","remux"]
    assert current["orderedFields"][-2]["joinPrevious"] == "audio"
    assert current["orderedFields"][-1]["whenValue"] == "BluRay"
with ZipFile(r / "tests/fixtures/plugins/MediaIntelligence/1.10.0/MediaIntelligence.rxp") as archive:
    previous = json.loads(archive.read("rules/filename.json"))["movieNaming"]
    assert all(previous[k] == naming[k] for k in ("folderTemplate","suffixPrefix"))
    with ZipFile(r.parent / "plugins/metadata/MediaOrganizer.rxp") as organizer:
        work = json.loads(organizer.read("rules/publishLibraryFile/workBusiness.json"))
        assert naming["idPattern"] == work["ownership"]["identity"]
        assert r"\{tmdb(?:id)?[-= :]+(\d+)\}" in naming["idPattern"]
        assert r"\[tmdb(?:id)?[-= :]+(\d+)\]" in naming["idPattern"]
    aliases = {a.lower() for spec in current["orderedFields"] for row in spec["values"] for a in row}
    for spec in previous["orderedFields"]:
        for row in spec["values"]:
            for alias in row:
                assert alias.lower() in aliases
                if spec["field"] == "audio":
                    assert alias.lower().replace(" ", ".") in aliases
    current = previous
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
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', (r/'app/build.gradle.kts').read_text())
print("PASS M6-90: Android-compatible literal braces, no init crash, suffix preservation")

doc = (r.parent / "docs/naming.md").read_text()
assert "../plugins/metadata/MediaIntelligence.rxp" in doc
for spec in current["orderedFields"]:
    assert spec["field"] in doc
    for row in spec["values"]:
        if row[0] in ("DD", "DTS-HD-MA6.1", "x264", "x265", "H264", "H265", "Atmos"):
            assert row[0] in doc

# M6-216: Robolectric uses java.util.regex on the desktop JVM. Exercise the
# actual Kotlin literals with ICU4C from the existing Ubuntu runner as well.
import ctypes as ct
from ctypes.util import find_library


def check_upload_patterns():
    library = find_library("icui18n")
    assert library, "ICU4C runtime required for Android regex checks"
    icu = ct.CDLL(library)
    suffix = library.rsplit(".", 1)[-1]

    def bind(name, result, *args):
        func = getattr(icu, f"uregex_{name}_{suffix}")
        func.restype, func.argtypes = result, args
        return func

    ptr, integer = ct.c_void_p, ct.c_int32
    compile_rx = bind("open", ptr, ptr, integer, ct.c_uint32, ptr, ptr)
    set_text = bind("setText", None, ptr, ptr, integer, ptr)
    matches = bind("matches", ct.c_int8, ptr, integer, ptr)
    close = bind("close", None, ptr)

    def check(pattern, good, bad):
        status = integer()
        raw = pattern.encode("utf-16-le")
        regex = compile_rx(raw, len(raw) // 2, 0, None, ct.byref(status))
        assert regex and status.value <= 0, (pattern, status.value)
        try:
            for sample in good + bad:
                text = sample.encode("utf-16-le")
                set_text(regex, text, len(text) // 2, ct.byref(status))
                actual = matches(regex, 0, ct.byref(status))
                assert status.value <= 0 and bool(actual) == (sample in good), (pattern, sample, status.value)
        finally:
            close(regex)

    source = (r / "app/src/main/java/com/rexmee/app/core/DriveUploadProtocol.kt").read_text()
    # Both literals are ordinary Kotlin strings with JSON-compatible escapes.
    token, = re.findall(r'val token = Regex\(("[^"]+")\)', source)
    query, = re.findall(r"""query\.split\('&'\)\.all \{ it\.matches\(Regex\(("[^"]+")\)""", source)
    check(json.loads(token), ["{bucket}", "{mdFive}"], ["bucket", "{x", "{x}}", "{}", "{a1}"])
    check(json.loads(query), ["partNumber={index}", "A" * 40 + "={upload}"],
          ["a={Upload}", "a={upload", "a={upload}}", "a1={upload}", "A" * 41 + "={upload}"])
    print(f"PASS ICU4C {suffix}: upload token and query compilation and strict matching")


check_upload_patterns()
