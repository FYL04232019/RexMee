import com.rexmee.app.core.DriveWebLoginPolicy

fun main() {
    val web = java.util.zip.ZipFile(System.getProperty("quark.archive", "../plugins/drives/Quark.rxp")).use {
        val manifest = org.json.JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText())
        com.rexmee.app.core.DriveWebSessionProtocol.parse(manifest.getJSONObject("webSession"))
    }
    val android = "Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/140.0.7339.0 Mobile Safari/537.36 wv"
    val desktop = web.desktopBrowserUserAgent(android) ?: error("missing desktop UA")
    check(desktop.contains("Chrome/140.0.7339.0"))
    check(!desktop.contains("Android") && !desktop.contains("Mobile") && !desktop.contains("wv"))
    check(web.desktopBrowserUserAgent("UnknownBrowser/2") == null)
    check(web.isBlockedMobileUrl("https://h5.sm.cn/blm/mobile-entry-97/index?utm_source=track"))
    check(web.isBlockedMobileUrl("https://h5.sm.cn/blm/mobile-entry-97/index#/"))
    check(!web.isBlockedMobileUrl("https://pan.quark.cn/"))
    check(!web.isBlockedMobileUrl("https://h5.sm.cn.evil.example/blm/mobile-entry-97"))
    check(!web.permits("http://h5.sm.cn/blm/mobile-entry-97"))
    check(!web.isBlockedMobileUrl("https://h5.sm.cn/other"))
    check(DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn/"))
    check(DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn/list#/list/all"))
    check(!DriveWebLoginPolicy.isQuarkDriveUrl("https://m.quark.cn/"))
    check(!DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn.evil.com/"))
    check(web.isBlockedMobileUrl("https://h5.sm.cn/blm/mobile-entry-97/"))
    check(web.isBlockedMobileUrl("https://m.quark.cn/"))
    check(web.isBlockedMobileUrl("https://h5.quark.cn/"))
    check(web.isBlockedMobileUrl("https://pan.quark.cn/mobile/"))
    check(web.isBlockedMobileUrl("https://pan.quark.cn/?mobile=1"))
    check(!web.isBlockedMobileUrl("https://pan.quark.cn/list#/list/all"))
    check(!web.isBlockedMobileUrl("https://filmy-hub.com/"))
    println("PASS DriveWebLoginPolicySmoke")
}
