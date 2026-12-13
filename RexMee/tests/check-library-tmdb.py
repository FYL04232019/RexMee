#!/usr/bin/env python3
from pathlib import Path
root = Path(__file__).resolve().parents[1]
app = root / "app/src/main/java/com/rexmee/app"
lookup = (app / "core/TmdbMovieLookup.kt").read_text()
store = (app / "storage/LibraryMovieBindingStore.kt").read_text()
panel = (app / "ui/LibraryMovieMatchPanel.kt").read_text()
publish = (app / "ui/LibraryPublishPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
assert "/3/search/movie" in lookup and 'requestMethod = "GET"' in lookup
assert "instanceFollowRedirects = false" in lookup
assert "DiscoveryCatalog.parse" in lookup and ".take(12)" in lookup
assert "setPositiveButton(\"确认绑定\")" in panel and "bindings.save(file, chosen)" in panel
assert "generation" in panel and "onChanged()" in panel
for key in ('"fid"', '"parentFid"', '"path"', '"name"', '"size"', '"tmdbId"'):
    assert key in store
assert "commit()" in store
assert "movieMatch.selectSource(item)" in publish
assert "movieMatch.dispose()" in publish
assert 'searchButton.visibility = if (inferred != null && match == null)' in panel
assert 'manageButton.visibility = if (match != null)' in panel
assert '"重新搜索电影"' in panel and '"解除本机 TMDB 绑定"' in panel
assert "mediaOrganizer.execute" in publish
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert version_match and int(version_match.group(1)) >= 83
assert 'versionName = "' in gradle
for source in (lookup, store, panel):
    assert "/file/move" not in source and "/file/delete" not in source
print("M6-20 manual Library TMDB matching source checks PASS")
