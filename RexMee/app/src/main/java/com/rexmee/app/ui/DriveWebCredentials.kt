package com.rexmee.app.ui

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.QuarkWebSessionReader

/** UI-thread snapshot only. Never persist, print, return to a plugin or read a
 * website cookie as a substitute for a missing API cookie. */
internal class DriveWebCredentials private constructor(val cookie: String?, val agent: String?) {
    operator fun component1() = cookie
    operator fun component2() = agent

    companion object {
        fun capture(context: Context, expected: DrivePluginSpec? = QuarkDriveBrowser.currentSpec()) =
            resolve(expected, QuarkDriveBrowser::currentSpec,
                { WebSettings.getDefaultUserAgent(context) }, { CookieManager.getInstance().getCookie(it) })

        internal fun resolve(expected: DrivePluginSpec?, current: () -> DrivePluginSpec?,
                             browser: () -> String, read: (String) -> String?): DriveWebCredentials {
            val empty = DriveWebCredentials(null, null)
            val web = expected?.webSession ?: return empty
            if (web.cookieOrigin != QuarkWebSessionReader.COOKIE_ORIGIN || current() != expected) return empty
            val ua = web.desktopBrowserUserAgent(browser())?.takeIf(web::accepts) ?: return empty
            val cookie = read(web.cookieOrigin)?.takeIf { value ->
                value.isNotBlank() && value.length <= 16384 && value.none(Char::isISOControl)
            }
            return if (current() == expected) DriveWebCredentials(cookie, ua) else empty
        }
    }
}
