package com.rexmee.app.core

import java.net.URI

/** Web-only compatibility hints; never attempt app-client impersonation or login automation. */
object DriveWebLoginPolicy {
    /** Use the installed WebView Chromium version, but ask user before desktop UA mode. */
    fun desktopBrowserUserAgent(webViewUserAgent: String): String? {
        val version = Regex("Chrome/([0-9]{2,3}\\.[0-9]+\\.[0-9]+\\.[0-9]+)")
            .find(webViewUserAgent)?.groupValues?.getOrNull(1) ?: return null
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
    }

    /** Quark's observed Android-WebView promotion URL, not an authorized web login. */
    fun isQuarkMobilePromotion(rawUrl: String?): Boolean {
        val uri = try { URI(rawUrl ?: return false) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", true) && uri.host.equals("h5.sm.cn", true) &&
            uri.path.orEmpty().startsWith("/blm/mobile-entry-")
    }
}
