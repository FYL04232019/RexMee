#!/usr/bin/env python3
from pathlib import Path
from retired_source import historical
root = Path(__file__).resolve().parents[1]
app = root / "app/src/main/java/com/rexmee/app"
lookup = (app / "core/TmdbMovieLookup.kt").read_text()
store = (app / "storage/LibraryMovieBindingStore.kt").read_text()
panel = (app / "ui/LibraryMovieMatchPanel.kt").read_text()
publish = historical("ui/LibraryPublishPanel.kt")
gradle = (root / "app/build.gradle.kts").read_text()
assert "/3/search/movie" in lookup and 'requestMethod = "GET"' in lookup
assert "instanceFollowRedirects = false" in lookup
assert "DiscoveryCatalog.parse" in lookup and ".take(12)" in lookup
assert "setPositiveButton(\"确认\", null)" in panel and "bindings.save(file, chosen)" in panel
assert "generation" in panel and "onChanged()" in panel
for key in ('"fid"', '"parentFid"', '"path"', '"name"', '"size"', '"tmdbId"'):
    assert key in store
assert "commit()" in store
assert "movieMatch.selectSource(item)" in publish
assert "movieMatch.dispose()" in publish
assert 'searchButton.visibility = if (file != null && match == null)' in panel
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

work = (app / "ui/OrganizeWorkbenchPanel.kt").read_text()
assert 'reviewFolder(file, WorkTransfer.Action.PUBLISH)' in work
assert 'reviewFilenameDetails' not in work and 'reviewFilenameDetails' not in panel
assert '命名建议' not in work and '命名建议' not in panel
assert 'filenameAnalysisFailure(error)' in work and 'filenameAnalysisFailure(error)' in panel
assert 'TmdbCandidateReview(activity, ui, posterRows' in panel
assert 'bound != null -> listOf(DiscoveryTitle(bound.id' in panel
assert 'if (bindings.read(file) != bound)' in panel
assert 'if (!accepted) cancel()' in panel and 'picker?.close()' in panel
assert 'if (movie) PublishMediaType.MOVIE else PublishMediaType.SERIES' in publish
assert 'if (target == null && publicationStatus.text.isEmpty()) chooseTarget()' in publish
assert 'approved.isChecked = false' in publish.split('private fun reviewed(')[1].split('private fun resetBinding')[0]
