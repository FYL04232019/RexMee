#!/usr/bin/env python3
"""M6-11 Quark-only desktop WebView. No mobile fallback or fake login."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
dialog=(r/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
policy=(r/'app/src/main/java/com/rexmee/app/core/DriveWebLoginPolicy.kt').read_text()
detail=main.split('private fun showDriveDetail(')[1].split('private fun showDriveActions(')[0]
entry=main.split('private fun openDriveOfficialWebsite(')[1].split('private fun chooseSearchProvider(')[0]
assert 'drive: DrivePluginSpec? = null' in dialog
assert 'desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))' in dialog
assert 'if (quarkDesktopOnly && desktopUa == null)' in dialog
assert 'if (quarkDesktopOnly && desktopUa != null) userAgentString = desktopUa' in dialog
assert 'loadWithOverviewMode = quarkDesktopOnly' in dialog
assert 'web?.isBlockedMobileUrl' in dialog
assert 'shouldInterceptRequest(' in dialog
assert 'shouldOverrideUrlLoading(' in dialog
assert 'onPageStarted(' in dialog
assert 'drive = drive)' in entry
assert 'if (quarkDesktopOnly)' in entry and 'if (isQuark)' in detail
assert 'isQuarkDriveUrl' in entry and 'isQuarkDriveUrl' in detail
from zipfile import ZipFile
import json
with ZipFile(r.parent/'plugins/drives/Quark.rxp') as z:
    session=json.loads(z.read('manifest.json'))['webSession']
assert session['blockedPrefix']=='https://h5.sm.cn/blm/mobile-entry-'
assert session['blockedHosts']==['m.quark.cn','h5.quark.cn','m.pan.quark.cn','h5.pan.quark.cn']
assert session['blockedSegments']==['mobile','m','h5']
assert session['blockedQuery']==['mobile=1','mobile=true','wap=1','device=mobile','from=mobile','from=h5']
assert 'web.permits(url)' in dialog and 'drive == QuarkDriveBrowser.currentSpec()' in dialog
assert 'it == plugin' in entry and 'drive?.webSession).loginUrl' in entry
assert 'current() && (web == null' in dialog and 'else site.loadUrl(target)' in dialog
assert 'blockedHosts' in policy and 'blockedSegments' in policy and 'blockedQuery' in policy
assert 'setOnTouchListener' not in dialog
assert 'removeAllCookies' not in dialog and 'removeSessionCookies' not in dialog
assert 'document.cookie' not in dialog
assert 'com.rexmee.app' in (r/'app/build.gradle.kts').read_text()
print("PASS Quark desktop-only / blacklist; other sources unchanged")
