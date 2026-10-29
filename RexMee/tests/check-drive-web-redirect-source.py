#!/usr/bin/env python3
"""The prior website promotion flow is dead; native account dialog never opens it."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
assert 'showNativeAccountDialog(item.name, true)' in s
assert 'DriveWebLoginPolicy' not in s
assert 'openDriveLogin(' not in s
assert 'driveDesktopMode' not in s
assert 'setAcceptThirdPartyCookies(view, false)' in s
assert 'versionCode = 43' in (r/'app/build.gradle.kts').read_text()
print('PASS: cloud native account UI has no website promotion/login route')
