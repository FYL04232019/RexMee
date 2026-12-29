#!/usr/bin/env python3
"""M6-27: automatic bilingual search and still manual TMDB identity approval."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
app=r/'app/src/main/java/com/rexmee/app'
read=lambda x:(app/x).read_text()
parser=read('core/MediaAutoMovieQuery.kt')
panel=read('ui/MediaMaintenancePanel.kt')
posters=read('ui/MovieCandidatePosterRows.kt')
search=read('core/TmdbMovieLookup.kt')
store=historical("storage/MediaMovieBindingStore.kt")
writer=read('core/QuarkMediaMaintainer.kt')
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
for phrase in ['data class AutoMovieSearchHints(', 'fun fromPlugin(analysis: FilenameAnalysis)',
    'analysis.searchTitles', 'analysis.year', 'fun prioritize(']:
    assert phrase in parser,phrase
assert 'fun infer(' not in parser and 'yearToken' not in parser
auto=read('core/extensions/TransferMovieRecognitionRules.kt')
assert "requests.review(" in auto
auto += read("core/extensions/WorkRecognition.kt")
provider=read('core/plugins/MediaOrganizerProvider.kt')
picker=read('ui/TmdbCandidateReview.kt')
wb=read('ui/OrganizeWorkbenchPanel.kt')
for phrase in ['ranking::fromPlugin', 'ranking.ordered(byId.values,evidence)',
               'ranking.merge(byId,page)', 'reviews=listOf(review)']:
    assert phrase in auto,phrase
for phrase in ['MetadataCapabilityHost.searchMovie(', 'var selected: DiscoveryTitle?',
               'MovieCandidatePosterRows', 'fun close()']:
    assert phrase in picker,phrase
assert 'MetadataCapabilityHost.searchMovie(' in provider
assert 'TmdbCandidateReview(activity, ui, candidatePosterRows,' in wb
assert 'showScrapeReview(preview.copy(items = approvedItems), token,' in wb
for phrase in ['BitmapFactory.decodeByteArray', 'movie.posterPath',
    'DiscoveryCatalog.posterUrl(', 'posterExecutor.shutdownNow()',
    'loadPoster(movie, poster, valid)']:
    assert phrase in posters, phrase
assert 'requestMethod = "GET"' in search and 'requestMethod = "POST"' not in search
assert 'reviewed = file to MediaMovieMatch(' not in panel
assert 'QuarkMediaMaintainer.executeMovie(' not in panel
assert 'MediaMovieBindingStore' not in writer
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
