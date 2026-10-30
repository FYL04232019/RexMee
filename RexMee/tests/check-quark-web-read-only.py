#!/usr/bin/env python3
"""M6-12B: one explicit GET, exact Quark PC API origin, no credential exposure."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
reader = (r/'app/src/main/java/com/rexmee/app/core/QuarkWebSessionReader.kt').read_text()
ui = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
dialog = (r/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
workflow = (r.parent/'.github/workflows/build.yml').read_text()
assert 'https://drive-pc.quark.cn/1/clouddrive/file/sort?' in reader
assert 'const val COOKIE_ORIGIN = "https://drive-pc.quark.cn/"' in reader
assert 'url.protocol == "https" && url.host == HOST && url.port == -1' in reader
assert 'instanceFollowRedirects = false' in reader and 'requestMethod = "GET"' in reader
assert 'import android.webkit.CookieManager' not in reader and 'domainCookie' in reader
assert 'setRequestProperty("Cookie", domainCookie)' in reader
assert 'MAX_RESPONSE_BYTES' in reader and 'readTimeout = 12_000' in reader
assert 'optJSONArray("list")' in reader and 'code != "0"' in reader
assert 'QuarkWebReadStatus.VERIFIED_READ' in reader
assert 'QuarkWebSessionReader.COOKIE_ORIGIN' in ui
assert 'CookieManager.getInstance().getCookie(' in ui
assert 'QuarkWebSessionReader.probe(' in ui
assert 'Thread {' in ui and 'runOnUiThread {' in ui
assert '验证网页版文件读取（只读）' in ui
assert 'quarkDesktopOnly = quarkDesktopOnly' in ui and 'isBlockedQuarkMobileUrl' in dialog
assert 'setOnTouchListener' not in dialog
assert 'document.cookie' not in reader and 'document.cookie' not in ui
for bad in ['requestMethod = "POST"', 'requestMethod = "DELETE"', '/file/delete', '/share/sharepage/save',
            'setInstanceFollowRedirects(true)', 'removeAllCookies', 'removeSessionCookies']:
    assert bad not in reader
assert 'python3 tests/check-quark-web-read-only.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow
print("PASS M6-12B Quark PC web API GET-only; no redirects or token export")
