#!/usr/bin/env python3
"""M6-95 immutable business policy regression, while preserving genuine cloud write protections."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
up = (core / "QuarkScrapeAssetUploader.kt").read_text()
ex = historical("core/MediaScrapeExecution.kt")
rec = (core / "MediaScrapeRecovery.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
policy = (r.parent / "docs/M6-85-ORGANIZE-BUSINESS-POLICY.md").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
for banned in ["validSidecarPayload(", "刮削文件内容签名或格式无效", "check(siblings.size <= 1)"]:
    assert banned not in up, banned
for banned in ["existingArtwork.size > 1", "existingNfo.size > 1"]:
    assert banned not in ex, banned
assert "check(posterFiles.size <= 1" not in rec
assert 'if (siblings.none { it.name.equals("movie.nfo", true) || it.name.equals(stemNfo, true) })' in ex
recipe = (core/"extensions/TransferMovieRecognitionRules.kt").read_text()
assert "requests.review(" in recipe
recipe += (core/"extensions/WorkRecognition.kt").read_text()
assert "ranking.ordered(byId.values,evidence)" in recipe
assert "禁止静默跳过" in policy and "安全校验与业务流程分离" in policy
for needed in ["data.isEmpty()", "mime !in setOf(", "QuarkMoveGate.active", "it.name.equals(name, ignoreCase = true)", "fresh.rootFid != area.rootFid", "verify(ctx, record, cookie, agent)"]:
    assert needed in up, needed
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
print("PASS M6-95: unauthorized business gates removed; cloud write safety preserved")
