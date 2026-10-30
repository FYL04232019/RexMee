import com.rexmee.app.core.DriveWebLoginPolicy

fun main() {
    val android = "Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/140.0.7339.0 Mobile Safari/537.36 wv"
    val desktop = DriveWebLoginPolicy.desktopBrowserUserAgent(android) ?: error("missing desktop UA")
    check(desktop.contains("Chrome/140.0.7339.0"))
    check(!desktop.contains("Android") && !desktop.contains("Mobile") && !desktop.contains("wv"))
    check(DriveWebLoginPolicy.desktopBrowserUserAgent("UnknownBrowser/2") == null)
    check(DriveWebLoginPolicy.isQuarkMobilePromotion("https://h5.sm.cn/blm/mobile-entry-97/index?utm_source=track"))
    check(DriveWebLoginPolicy.isQuarkMobilePromotion("https://h5.sm.cn/blm/mobile-entry-97/index#/"))
    check(!DriveWebLoginPolicy.isQuarkMobilePromotion("https://pan.quark.cn/"))
    check(!DriveWebLoginPolicy.isQuarkMobilePromotion("https://h5.sm.cn.evil.example/blm/mobile-entry-97"))
    check(!DriveWebLoginPolicy.isQuarkMobilePromotion("http://h5.sm.cn/blm/mobile-entry-97"))
    check(!DriveWebLoginPolicy.isQuarkMobilePromotion("https://h5.sm.cn/other"))
    check(DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn/"))
    check(DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn/list#/list/all"))
    check(!DriveWebLoginPolicy.isQuarkDriveUrl("https://m.quark.cn/"))
    check(!DriveWebLoginPolicy.isQuarkDriveUrl("https://pan.quark.cn.evil.com/"))
    check(DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://h5.sm.cn/blm/mobile-entry-97/"))
    check(DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://m.quark.cn/"))
    check(DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://h5.quark.cn/"))
    check(DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://pan.quark.cn/mobile/"))
    check(DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://pan.quark.cn/?mobile=1"))
    check(!DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://pan.quark.cn/list#/list/all"))
    check(!DriveWebLoginPolicy.isBlockedQuarkMobileUrl("https://filmy-hub.com/"))
    println("PASS DriveWebLoginPolicySmoke")
}
