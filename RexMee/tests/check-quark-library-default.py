#!/usr/bin/env python3
"""Default Quark transfer destination is existing /Library, never inferred from a path string."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
dialog = (root/'app/src/main/java/com/rexmee/app/ui/QuarkTransferDialog.kt').read_text()
browser = (root/'app/src/main/java/com/rexmee/app/core/QuarkDriveBrowser.kt').read_text()
build = (root/'app/build.gradle.kts').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()
assert 'resolveDefaultDestination()' in dialog
assert 'QuarkDriveBrowser.listFolder("0", page, c, agent)' in dialog
assert 'it.isDirectory && it.name == "Library"' in dialog
assert 'QuarkWebReadStatus.VERIFIED_READ' in dialog
assert 'destinationPath = "根目录 / Library"' in dialog
assert 'destination = found' in dialog
assert 'destinationIsDefault = true' in dialog
assert 'defaultLookupTicket++ // Manual selection wins' in dialog
assert 'destinationIsDefault = false' in dialog
assert 'defaultDestinationStatus' in dialog
assert 'verified && !duplicate && found != null' in dialog
assert '根目录未找到 Library' in dialog
assert '保存到根目录' not in dialog
assert 'save.isEnabled = selected != null && destination != null' in dialog
assert 'QuarkShareTransfer.save(ref, t, parent, entry, target.id, c, agent)' in dialog
assert 'QuarkShareTransfer.verify(target.id, entry.name, saved, c, agent)' in dialog
assert 'fun validFolderId(fid: String)' in browser
# Preserve the original transfer guard across newer compatible versions.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "0.6.' in build
assert 'python3 tests/check-quark-library-default.py' in workflow
print('PASS default /Library root lookup, fail-closed destination, manual override, verified transfer')
