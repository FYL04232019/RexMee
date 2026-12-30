#!/usr/bin/env python3
"""Rollback regression: companion discovery cannot veto TMDB matching or cloud organization."""
from pathlib import Path
from retired_source import historical
root=Path(__file__).resolve().parents[1]
src=root/"app/src/main/java/com/rexmee/app/core"
auto=(src/"MediaAutoOrganize.kt").read_text()
writer=(src/"QuarkMediaMaintainer.kt").read_text()
companion=historical("core/MediaCompanionInspector.kt")
wf=(root.parent/".github/workflows/build.yml").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
assert 'MediaCompanionInspector.inspect(media, file)' not in auto
assert 'if (!companions.safeForSingleVideoWrite)' not in auto
assert 'MediaCompanionInspector.inspect(area, file)' not in writer
assert 'companions.safeForSingleVideoWrite' not in writer
assert 'MovieBindingStore' not in auto
recipe = (src/"extensions/TransferMovieRecognitionRules.kt").read_text()
assert "requests.review(" in recipe
recipe += (src/"extensions/WorkRecognition.kt").read_text()
assert "ranking.ordered(byId.values,evidence)" in recipe
assert 'reviews=listOf(review)' in recipe
session=(src/'extensions/WorkSession.kt').read_text()
transfer=(src/'extensions/WorkTransfer.kt').read_text()
assert 'MediaScrapeNaming.requireCurrent(naming)' in session
assert 'safeForSingleVideoWrite' not in session
assert 'MediaMovieBindingStore' not in writer
assert 'require(occupied.put(name.lowercase(), file) == null)' in transfer
assert 'check(expected == actual)' in transfer
assert 'putString(PENDING, r.toString()).commit()' not in writer
assert '仅供核对，不阻断 TMDB 匹配和整理' in companion
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'python3 tests/check-m6-85-no-companion-gates.py' in wf
print("PASS restore: no companion veto in pre-match or Move/Rename; TMDB and no-overwrite gates remain")
