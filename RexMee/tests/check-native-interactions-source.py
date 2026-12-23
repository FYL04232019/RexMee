#!/usr/bin/env python3
"""M6-03: no website screens for normal source/drive workflow."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
for token in ('private fun showSourceDetail(', 'private fun showDriveDetail(',
              'private fun showNativeAccountDialog(', 'private fun showSiteReplyDialog(',
              'private fun extractSiteResults(', 'private fun inspectSiteThread(',
              'private fun startSiteDetailCheck(', 'private fun showSourceHome(',
              'private fun showDriveHome(', 'private fun openMainMenu('):
    assert token in s, token
assert 'private fun openExternal(' not in s
assert 'Intent.ACTION_VIEW' not in s
assert '"打开网站"' not in s and '"打开官方网页"' not in s
assert '"网站登录 / 手动浏览"' not in s
assert 'driveWebLogin' not in s and 'driveDesktopMode' not in s
assert 'toolbar.addView' not in s
assert 'home.visibility = View.GONE' not in s
assert 'shell.addView(browser, FrameLayout.LayoutParams(-1, -1))' in s
assert s.count('openBrowser(') == 5  # dispatcher + selected plugin operations only
assert 'if (!siteSearch && !siteThread)' in s
assert 'showNativeAccountDialog(item.name, false)' in s
assert 'showNativeAccountDialog(item.name, true)' in s
assert '"复制分享链接"' in s
assert 'getCookie(' not in s
assert 'applicationId = "com.rexmee.app"' in (r/'app/build.gradle.kts').read_text()
print('PASS M6-03 native source/drive UI; bounded hidden site DOM executor; no official-page entry')
