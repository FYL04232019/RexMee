#!/usr/bin/env python3
"""M6-12B: one explicit GET, exact Quark PC API origin, no credential exposure."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
reader = (r/'app/src/main/java/com/rexmee/app/core/QuarkWebSessionReader.kt').read_text()
ui = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
dialog = (r/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
workflow = (r.parent/'.github/workflows/build.yml').read_text()
core = (r/'app/src/main/java/com/rexmee/app/core/QuarkDriveBrowser.kt').read_text()
protocol = (r/'app/src/main/java/com/rexmee/app/core/DriveFolderProtocol.kt').read_text()
assert 'const val COOKIE_ORIGIN = "https://drive-pc.quark.cn/"' in reader
assert 'QuarkDriveBrowser.probe(domainCookie, desktopUserAgent, expected)' in reader
assert 'executePage(spec, web.probeFolder, web.probePage, cookie, ua,' in core
assert 'url.protocol == "https" && url.host == HOST && url.port == -1' in core
assert 'instanceFollowRedirects = false' in core and 'requestMethod = "GET"' in core
assert 'import android.webkit.CookieManager' not in core + reader
assert 'setRequestProperty("Cookie", domainCookie)' in core
assert 'MAX_RESPONSE_BYTES' in core and 'readTimeout = 12_000' in core
assert 'optJSONArray(field("rows"))' in protocol and 'code == successCode' in protocol
assert 'QuarkWebReadStatus.VERIFIED_READ' in protocol
credentials=(r/'app/src/main/java/com/rexmee/app/ui/DriveWebCredentials.kt').read_text()
assert 'web.cookieOrigin != QuarkWebSessionReader.COOKIE_ORIGIN' in credentials
assert 'CookieManager.getInstance().getCookie(it)' in credentials and 'read(web.cookieOrigin)' in credentials
assert 'DriveWebCredentials.capture(' in ui
assert 'QuarkWebSessionReader.probe(' in ui
assert 'Thread {' in ui and 'runOnUiThread {' in ui
assert '验证网页版文件读取（只读）' in ui
assert 'drive = drive)' in ui and 'isBlockedMobileUrl' in dialog
assert 'setOnTouchListener' not in dialog
assert 'document.cookie' not in reader and 'document.cookie' not in ui
for bad in ['requestMethod = "POST"', 'requestMethod = "DELETE"', '/file/delete', '/share/sharepage/save',
            'setInstanceFollowRedirects(true)', 'removeAllCookies', 'removeSessionCookies']:
    assert bad not in reader + core
assert 'python3 tests/check-quark-web-read-only.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow
print("PASS M6-12B Quark PC web API GET-only; no redirects or token export")
