#!/usr/bin/env python3
"""M6-26: TMDB movie identity and scraper-ready naming/companion safety."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
a=r/'app/src/main/java/com/rexmee/app'
get=lambda p:(a/p).read_text()
store=historical("storage/MediaMovieBindingStore.kt")
naming=get('core/MediaScrapeNaming.kt')
companions=historical("core/MediaCompanionInspector.kt")
maint=get('core/QuarkMediaMaintainer.kt')
publish=historical("core/QuarkLibraryPublisher.kt")
organ=historical("core/QuarkMovieOrganizer.kt")
plan=historical("core/MediaOrganizePlan.kt")
panel=get('ui/MediaMaintenancePanel.kt')
libpanel=historical("ui/LibraryPublishPanel.kt")
rules=get('core/extensions/DirectoryPolicy.kt')
for token in ['fun read(', 'fun save(', 'fun migrateVerified(',
              'fun importVerifiedPublication(', '"tmdbId"', '"parentFid"',
              '"path"', '"size"', 'commit()']:
    assert token in store, token
for token in ['fun propose(', 'fun safeTitle(', 'provider.plan(', 'requireCurrent(result)']:
    assert token in naming, token
engine=get('core/extensions/MovieNamingRuleEngine.kt') + get('core/extensions/FilenameParameters.kt')
for token in ['getJSONObject("movieNaming")',  'getJSONArray("orderedFields")',
              'ids.findAll(sourceStem)', 'parameters.extract(sourceStem, title).groups',
              'groups.values.flatten()', 'reviewParameters = review' ]:
    assert token in engine, token
for token in ['fun inspect(', 'safeForSingleVideoWrite', 'srt', 'ass', 'mka',
              'nfo', 'poster', 'BDMV', 'VIDEO_TS', 'parts']:
    assert token in companions, token
assert 'MovieBindingStore' not in maint and 'migratePublication' not in maint
session=get('core/extensions/WorkSession.kt')
transfer=get('core/extensions/WorkTransfer.kt')
for token in ['ownership.resolveId(area,video,folderName,root)',
              'MediaScrapeNaming.requireCurrent(naming)', 'naming.metadataId == item.tmdbId',
              'sourceId == null || sourceId == id']:
    assert token in session,token
assert 'check(drive.read() == expected)' in transfer
assert 'check(expected == actual)' in transfer
assert 'MediaCompanionInspector.inspect(area, file)' not in maint
assert 'companions.safeForSingleVideoWrite' not in maint
assert 'MediaMovieBindingStore(ctx).importVerifiedPublication(' not in publish
assert 'LibraryMovieBindingStore(ctx).read(draft.source)' not in publish
assert 'MediaScrapeNaming.propose(' in plan and 'approved.plan.approvedNaming' in organ
assert 'MediaScrapeNaming.propose(' in libpanel
assert 'fun movieFolderName(' in rules and 'name.none { it.isISOControl() }' in rules
workbench=get('ui/OrganizeWorkbenchPanel.kt')
assert 'TmdbCandidateReview(activity, ui, candidatePosterRows,' in workbench
assert 'showScrapeReview(preview.copy(items = approvedItems), token,' in workbench
assert 'MetadataCapabilityHost.searchMovie(' not in panel
assert 'QuarkMediaMaintainer' not in panel
for forbidden in ['requestMethod = "POST"', '/file/move', '/file/rename', '/file/delete']:
    for readOnly in [store,naming,companions]:
        assert forbidden not in readOnly,forbidden
gradle=(r/'app/build.gradle.kts').read_text()
wf=(r.parent/'.github/workflows/build.yml').read_text()
import re
m = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert m and int(m.group(1)) >= 89
assert 'versionName = "' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-scrape-identity.py' in wf
print('PASS M6-26: metadata-first movie naming, TMDB identity migration, companion inventory without organizing gates')
