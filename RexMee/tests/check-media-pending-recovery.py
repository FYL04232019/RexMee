#!/usr/bin/env python3
"""M6-28: no more bright-blue dead write controls when a prior mkdir is pending."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
app=root/"app/src/main/java/com/rexmee/app"
ui=(app/"ui/MediaMaintenancePanel.kt").read_text()
writer=(app/"core/QuarkMediaMaintainer.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
workflow=(root.parent/".github/workflows/build.yml").read_text()
for text in [
    'QuarkMoveGate.active = true', 'QuarkMoveGate.active = false',
    'private fun verify(ctx: Context',
    'outcome = verify(ctx, r, cookie, agent)',
    'if (!outcome.verified && step.operation in setOf("mkdir_root", "mkdir_work"))',
    'Thread.sleep(750)',
]:
    assert text in writer,text
# Re-verification may be repeated by GET, but the single cloud POST is NOT retried.
assert writer.count('postOnce(url, data, cookie, agent)') == 1
assert 'verify(ctx, r, cookie, agent)' in writer
for file in ['LibraryPublisher','MediaReturner','MovieOrganizer','MediaMaintainer',
             'MoveProbe','OrganizeProbe','ScrapeAssetUploader','SidecarReplacement','MediaEmptyFolderCleaner']:
    source=(app/('core/Quark'+file+'.kt')).read_text()
    for forbidden in ['hasPending(', 'putString(PENDING', 'getString(PENDING','fun reconcile(', 'fun recover(']:
        assert forbidden not in source, (file, forbidden)
    assert 'QuarkMoveGate' in source
for file in ['OrganizeWorkbenchPanel','MediaMaintenancePanel','LibraryPublishPanel','MediaReturnPanel']:
    text=(app/('ui/'+file+'.kt')).read_text()
    assert '核实未决' not in text and 'hasPending(' not in text
assert ui.count('showOutcome(result)') == 2
assert 'execute.isEnabled = !disposed && !busy' in ui
assert 'QuarkMediaMaintainer.executeMovie(' in ui
assert 'requestMethod = "POST"' not in ui
import re
ver = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert ver and int(ver.group(1)) >= 91
assert 'versionName = "' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-pending-recovery.py' in workflow
print("PASS M6-28: visible pending-state guidance, GET-only recovery, explicit mkdir/move outcomes")
