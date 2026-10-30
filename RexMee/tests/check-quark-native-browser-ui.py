#!/usr/bin/env python3
"""M6-13A-r1 menu relocation and consistent native outline glyphs."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
files = (r/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
workflow = (r.parent/'.github/workflows/build.yml').read_text()
detail = ui.split('private fun showDriveDetail(')[1].split('private fun showDriveActions(')[0]
menu = ui.split('private fun showDriveActions(')[1].split('private fun verifyQuarkWebRead(')[0]
verify = ui.split('private fun verifyQuarkWebRead(')[1].split('private fun confirmRemoveDrive(')[0]
assert 'option("打开夸克电脑版 / 登录")' in menu
assert 'option("验证网页版文件读取（只读）")' in menu
assert 'openDriveOfficialWebsite(item, external = false)' in menu
assert 'verifyQuarkWebRead(item)' in menu
assert 'if (isQuark)' in detail
assert 'ui.action("打开夸克电脑版 / 登录"' not in detail
assert 'ui.action("验证网页版文件读取（只读）"' not in detail
assert 'activeQuarkVerificationStatus = statusLabel' in detail
assert 'QuarkWebSessionReader.probe(cookie, ua)' in verify
assert 'quarkWebReadGeneration' in verify
assert 'class QuarkFileGlyph' in files
assert 'strokeWidth = 1.8f' in files and 'canvas.drawPath(' in files
assert 'QuarkFileGlyph(activity, true, colors.accent)' in files
assert 'android.R.drawable.ic_menu_agenda' not in files
assert 'android.R.drawable.ic_menu_save' not in files
assert 'minimumHeight = dp(60)' in files
assert 'setPadding(0, dp(11), 0, dp(11))' in files
assert 'python3 tests/check-quark-native-browser-ui.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print("PASS M6-13A-r1 menu and native outline icons")
