#!/usr/bin/env python3
"""Rollback regression: companion discovery cannot veto TMDB matching or cloud organization."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
src=root/"app/src/main/java/com/rexmee/app/core"
auto=(src/"MediaAutoOrganize.kt").read_text()
writer=(src/"QuarkMediaMaintainer.kt").read_text()
companion=(src/"MediaCompanionInspector.kt").read_text()
wf=(root.parent/".github/workflows/build.yml").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
assert 'MediaCompanionInspector.inspect(media, file)' not in auto
assert 'if (!companions.safeForSingleVideoWrite)' not in auto
assert 'MediaCompanionInspector.inspect(area, file)' not in writer
assert 'companions.safeForSingleVideoWrite' not in writer
assert 'val bound: MediaMovieMatch? = bindings.read(file)' in auto
assert 'MediaAutoMovieQuery.rank(byId.values, hints)' in auto
assert 'reviews.add(MediaAutoReview(file, hints,' in auto
assert 'MediaScrapeNaming.propose(file.name, title, confirmed.year, confirmed.tmdbId)' in writer
assert 'MediaMovieBindingStore(ctx).read(file)' in writer
assert 'need(!conflictAtWork && !newNameConflict,' in writer
assert 'putString(PENDING, r.toString()).commit()' in writer
assert '仅供核对，不阻断 TMDB 匹配和整理' in companion
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'python3 tests/check-m6-85-no-companion-gates.py' in wf
print("PASS restore: no companion veto in pre-match or Move/Rename; TMDB and no-overwrite gates remain")
