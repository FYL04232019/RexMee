#!/usr/bin/env python3
"""M6-28: no more bright-blue dead write controls when a prior mkdir is pending."""
from pathlib import Path
from retired_source import historical
root=Path(__file__).resolve().parents[1]
app=root/"app/src/main/java/com/rexmee/app"
ui=(app/"ui/MediaMaintenancePanel.kt").read_text()
writer=(app/"core/QuarkMediaMaintainer.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
workflow=(root.parent/".github/workflows/build.yml").read_text()
provider=(app/"core/plugins/MediaOrganizerProvider.kt").read_text()
assert 'drive.create(approved.plan)' in provider
assert provider.count('drive.create(approved.plan)') == 1
assert 'rules.plan(approved.plan.type,fresh) == approved.plan' in provider
assert '不会自动重试' in provider
assert 'fun postOnce(' not in writer
for file in ['LibraryPublisher','MediaReturner','MovieOrganizer',
             'MoveProbe','OrganizeProbe','ScrapeAssetUploader','SidecarReplacement','MediaEmptyFolderCleaner']:
    source=historical('core/Quark'+file+'.kt') if file in ('MediaReturner','MovieOrganizer') else (app/('core/Quark'+file+'.kt')).read_text()
    for forbidden in ['hasPending(', 'putString(PENDING', 'getString(PENDING','fun reconcile(', 'fun recover(']:
        assert forbidden not in source, (file, forbidden)
    assert 'QuarkMoveGate' in source
for file in ['OrganizeWorkbenchPanel','MediaMaintenancePanel','LibraryPublishPanel','MediaReturnPanel']:
    text=historical('ui/'+file+'.kt') if file in ('LibraryPublishPanel','MediaReturnPanel') else (app/('ui/'+file+'.kt')).read_text()
    assert '核实未决' not in text and 'hasPending(' not in text
assert ui.count('showOutcome(result)') == 1
assert 'createMovies.isEnabled = rootReady' in ui
assert 'createSeries.isEnabled = rootReady' in ui
assert 'QuarkMediaMaintainer.executeMovie(' not in ui
assert 'requestMethod = "POST"' not in ui
import re
ver = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert ver and int(ver.group(1)) >= 91
assert 'versionName = "' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-pending-recovery.py' in workflow
print("PASS M6-28: visible pending-state guidance, GET-only recovery, explicit mkdir/move outcomes")
