#!/usr/bin/env python3
"""M6-10: drive WEB_LOGIN is a real user-initiated website entry, not API authorization."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
dialog = (root / "app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt").read_text()
capabilities = (root / "app/src/main/java/com/rexmee/app/core/DrivePlugins.kt").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
detail = ui.split("private fun showDriveDetail(")[1].split("private fun showDriveActions(")[0]
entry = ui.split("private fun openDriveOfficialWebsite(")[1].split("private fun requestDrivePluginImport(")[0]
menu = ui.split("private fun showDriveActions(")[1].split("private fun verifyQuarkWebRead(")[0]
assert 'option("打开夸克电脑版 / 登录")' in menu
assert 'option("验证网页版文件读取（只读）")' in menu
assert 'openDriveOfficialWebsite(item, external = false)' in menu
assert 'openDriveOfficialWebsite(item, external = false)' in detail
assert 'openDriveOfficialWebsite(item, external = true)' in detail
assert 'showNativeAccountDialog(item.name, true)' not in ui
assert 'SourceAuthDialog(this).show(item.name, uri.toASCIIString(),' in entry
assert 'quarkDesktopOnly = quarkDesktopOnly' in entry
assert 'Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri.toASCIIString()))' in entry
assert 'if (quarkDesktopOnly)' in entry
assert 'if (isQuark)' in detail and 'activeQuarkBrowser = nativeBrowser' in detail
assert 'drivePluginStore.isEnabled(plugin.id)' in entry
assert 'uri.scheme.equals("https", true)' in entry
assert 'WEB_LOGIN' in capabilities and 'IMPORT_SHARE' not in capabilities
assert 'CookieManager.getInstance().flush()' in dialog
assert 'setOnTouchListener' not in dialog
assert not any('requestFocusFromTouch()' in line for line in dialog.splitlines()
               if not line.strip().startswith('//'))
assert 'removeAllCookies' not in dialog and 'document.cookie' not in dialog
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print("PASS: manual drive web entry, native dialog, browser fallback, no fabricated file API")
