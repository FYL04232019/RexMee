#!/usr/bin/env python3
"""M6-13A: overflow actions and Android-native Material file browser."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
files = (r/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
workflow = (r.parent/'.github/workflows/build.yml').read_text()
detail=ui.split('private fun showDriveDetail(')[1].split('private fun showDriveActions(')[0]
menu=ui.split('private fun showDriveActions(')[1].split('private fun verifyQuarkWebRead(')[0]
verify=ui.split('private fun verifyQuarkWebRead(')[1].split('private fun confirmRemoveDrive(')[0]
assert 'option("打开夸克电脑版 / 登录")' in menu
assert 'option("验证网页版文件读取（只读）")' in menu
assert 'openDriveOfficialWebsite(item, external = false)' in menu
assert 'verifyQuarkWebRead(item)' in menu
assert 'if (isQuark)' in detail
assert 'ui.action("打开夸克电脑版 / 登录"' not in detail
assert 'ui.action("验证网页版文件读取（只读）"' not in detail
assert 'activeQuarkVerificationStatus = statusLabel' in detail
assert 'QuarkWebSessionReader.probe(cookie, ua, expected)' in verify
assert 'quarkWebReadGeneration' in verify
assert 'R.drawable.ms_folder' in files
assert 'QuarkFileGlyph' not in files
assert 'R.drawable.ms_chevron_right' not in files
assert 'ui.appendGroupRow(items, row)' in files
assert 'if (activeQuery != null) openSearchResult(entry) else enter(entry)' in files
assert 'android.R.drawable.ic_menu_agenda' not in files
assert 'android.R.drawable.ic_menu_save' not in files
assert 'minimumHeight = dp(60)' in files
assert 'setPadding(dp(12), dp(8), dp(12), dp(8))' in files
assert 'python3 tests/check-quark-native-browser-ui.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print('PASS native Quark browser Material file icons and menu actions')
