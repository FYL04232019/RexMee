#!/usr/bin/env python3
"""M6-24 regression: Media-first real path policy, inventory review and no-write UI."""
from pathlib import Path
from retired_source import historical
import re
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/rexmee/app'
rules=(src/'core/MediaDirectoryRules.kt').read_text()
auditor=(src/'core/MediaInventoryAuditor.kt').read_text()
panel=(src/'ui/MediaInventoryAuditPanel.kt').read_text()
organizer=historical("core/QuarkMovieOrganizer.kt")
publisher=historical("core/extensions/MediaOrganizerRules.kt")
scanner=(src/'core/QuarkDualLibraryScanner.kt').read_text()
scanpanel=(src/'ui/LibraryMediaScanPanel.kt').read_text()
main=(src/'ui/MainActivity.kt').read_text()
planner=historical("core/MediaOrganizePlan.kt")
build=(root/'app/build.gradle.kts').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
for text in [rules, auditor, panel]:
    for forbidden in ['requestMethod = "POST"', 'requestMethod = "DELETE"',
                      '/file/rename', '/file/move', '/file/delete', 'saveBatch(']:
        assert forbidden not in text, forbidden
for s in ['enum class MediaCollectionType', 'fun collectionRoot(',
          'nodes.size', 'equals("Videos", true)', 'nodes[2]',
          'MediaCollectionType.MOVIE', 'MediaCollectionType.SERIES',
          'fun movieWorkFolder(', 'fun season(', 'fun episode(',
          'fun movieVideoMatchesFolder(']:
    assert s in rules, s
# Explicit reference logic for the contract: root only, not nested arbitrary names.
def category(path, names):
    s=[x for x in path.split('/') if x]
    if not s or s[0]!='Media': return False
    if len(s)==2: return s[1].lower() in names
    if len(s)==3 and s[1].lower()=='videos': return s[2].lower() in names
    return False
movies={'movies','movie','films'}
shows={'tv shows','tv show','shows','series'}
assert category('/Media/Movies',movies)
assert category('/Media/Videos/Movies',movies)
assert category('/Media/Films',movies)
assert category('/Media/Videos/TV Shows',shows)
assert category('/Media/TV Shows',shows)
for path in ['/Library/Movies','/Media/A/Movies','/Media/Movies/A/Movies',
             '/Media/Videos/Movies/Film (2000)', '/Media/Films/Movies',
             '/Media/TV Shows/Some Movies']:
    assert not category(path,movies),path
for token in ['if (!area.complete', 'MediaDirectoryRules.collectionRoots',
              'MediaAuditFinding(', 'MOVIE_FOLDER', 'SEASON_FOLDER',
              'FLAT_MOVIE', 'EPISODE_SEASON', 'DUPLICATE_NAME',
              'DUPLICATE_FOLDER',
              'MAX_FINDINGS = 600', 'omittedFindings', 'unclassifiedCount']:
    assert token in auditor,token
for token in ['fun acceptScan(', 'ScanScope.MEDIA', 'private val pageSize = 25',
              '只读', '查看更多审计问题', 'MediaInventoryAuditor.audit(snapshot.media)',
              'CookieManager.getInstance().getCookie(', 'fun dispose()']:
    assert token in panel,token
assert 'MediaDirectoryRules.collectionRoot(parent.path' in organizer
assert 'draft.target.path == MediaDirectoryRules.MOVIES + "/" + reviewed.folder' in organizer
assert 'MediaDirectoryRules.movieWorkFolder(path)' in publisher
assert 'MediaDirectoryRules.season(path) != null' in publisher
assert 'MediaDirectoryRules.collectionRoot(' in planner
assert 'MediaDirectoryRules.legacyCollectionRoot' in auditor
assert 'MediaInventoryAuditor.audit(root)' in scanner
assert 'onMediaAreaScanned(scanned.media)' in scanpanel
assert 'scope != ScanScope.LIBRARY' in scanpanel
assert 'MediaInventoryAuditor.audit(snapshot.media)' in scanpanel
assert 'MediaInventoryAuditPanel(' not in main
workbench=(src/'ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'maintenance.acceptScan(newResult.media)' in workbench
assert 'scanner.scanActiveArea()' in workbench
import re
m = re.search(r'versionCode\s*=\s*(\d+)', build)
assert m and int(m.group(1)) >= 87
assert 'versionName = "' in build
assert 'applicationId = "com.rexmee.app"' in build
assert 'python3 tests/check-media-inventory-audit.py' in workflow
print("PASS M6-24: unified real Media roots; bounded read-only inventory and retained write gates")
