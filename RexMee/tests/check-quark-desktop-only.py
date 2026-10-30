#!/usr/bin/env python3
"""M6-11 Quark-only desktop WebView. No mobile fallback or fake login."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
dialog=(r/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
policy=(r/'app/src/main/java/com/rexmee/app/core/DriveWebLoginPolicy.kt').read_text()
detail=main.split('private fun showDriveDetail(')[1].split('private fun showDriveActions(')[0]
entry=main.split('private fun openDriveOfficialWebsite(')[1].split('private fun requestDrivePluginImport(')[0]
assert 'quarkDesktopOnly: Boolean = false' in dialog
assert 'desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))' in dialog
assert 'if (quarkDesktopOnly && desktopUa == null)' in dialog
assert 'if (quarkDesktopOnly && desktopUa != null) userAgentString = desktopUa' in dialog
assert 'loadWithOverviewMode = quarkDesktopOnly' in dialog
assert 'DriveWebLoginPolicy.isBlockedQuarkMobileUrl' in dialog
assert 'shouldInterceptRequest(' in dialog
assert 'shouldOverrideUrlLoading(' in dialog
assert 'onPageStarted(' in dialog
assert 'quarkDesktopOnly = quarkDesktopOnly' in entry
assert 'if (quarkDesktopOnly)' in entry and 'if (!quarkDesktopOnly)' in detail
assert 'isQuarkDriveUrl' in entry and 'isQuarkDriveUrl' in detail
assert 'h5.sm.cn' in policy and 'm.quark.cn' in policy
assert 'setOnTouchListener' not in dialog
assert 'removeAllCookies' not in dialog and 'removeSessionCookies' not in dialog
assert 'document.cookie' not in dialog
assert 'com.rexmee.app' in (r/'app/build.gradle.kts').read_text()
print("PASS Quark desktop-only / blacklist; other sources unchanged")
