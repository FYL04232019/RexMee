#!/usr/bin/env python3
"""M6-27: automatic bilingual search and still manual TMDB identity approval."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
app=r/'app/src/main/java/com/rexmee/app'
read=lambda x:(app/x).read_text()
parser=read('core/MediaAutoMovieQuery.kt')
panel=read('ui/MediaMaintenancePanel.kt')
posters=read('ui/MovieCandidatePosterRows.kt')
search=read('core/TmdbMovieLookup.kt')
store=read('storage/MediaMovieBindingStore.kt')
writer=read('core/QuarkMediaMaintainer.kt')
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
for phrase in ['data class AutoMovieSearchHints(', 'fun infer(filename: String, parentPath: String)',
    'yearToken', 'han.find(prefix)', 'val latin =', 'queries.take(4)',
    'MediaNaming.episodeIdentity(filename)', 'MediaDirectoryRules.video(filename)',
    'fun prioritize(', 'LinkedHashSet<String>', 'genericFolder']:
    assert phrase in parser,phrase
for phrase in ['private fun searchIdentity()', 'private fun searchQueries(',
    'private fun showCandidates(', 'posterRows.addRow(',
    'private fun confirmCandidate(', 'MediaAutoMovieQuery.infer(',
    'MediaAutoMovieQuery.prioritize(', 'MetadataCapabilityHost.searchMovie(',
    'searchQueries(file, hints.queries, hints.year, true)',
    'setPositiveButton("确认绑定")', 'movieBindings.save(file, movie)',
    'posterRows.dispose()', 'MovieCandidatePosterRows(activity, ui)',
    'posterRows.addRow(vertical, movie, yearHint,',
    'manualMode = true', 'renderSearchMode()', 'lookupBusy = true',
    'selected != file', 'generation != ticket', 'setNeutralButton("修改搜索")']:
    assert phrase in panel,phrase
for phrase in ['BitmapFactory.decodeByteArray', 'movie.posterPath',
    'DiscoveryCatalog.posterUrl(', 'posterExecutor.shutdownNow()',
    'loadPoster(movie, poster, valid, posterToken)']:
    assert phrase in posters, phrase
assert 'requestMethod = "GET"' in search and 'requestMethod = "POST"' not in search
assert panel.count('movieBindings.save(file, movie)') == 1
assert panel.count('QuarkMediaMaintainer.executeMovie(') == 1
assert 'MediaMovieBindingStore(ctx).read(file)' in writer
assert 'fun read(file: ScannedCloudItem)' in store
for forbidden in ['requestMethod = "POST"', '/file/delete', '/file/move', 'saveBatch(']:
    assert forbidden not in parser,forbidden
import re
m = re.search(r'versionCode\s*=\s*(\d+)', build)
assert m and int(m.group(1)) >= 90
assert 'versionName = "' in build
assert 'applicationId = "com.rexmee.app"' in build
assert 'python3 tests/check-auto-tmdb-candidates.py' in workflow
print("PASS M6-27: automatic bilingual movie lookup, poster candidates, manual-only TMDB confirmation")
