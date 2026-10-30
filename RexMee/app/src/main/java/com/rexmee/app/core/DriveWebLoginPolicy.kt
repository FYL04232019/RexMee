package com.rexmee.app.core

import java.net.URI

/** Quark-only desktop website policy. Never authenticates or extracts credentials. */
object DriveWebLoginPolicy {
    fun isQuarkDriveUrl(rawUrl: String?): Boolean {
        val uri = try { URI(rawUrl ?: return false) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", true) && uri.host.equals("pan.quark.cn", true) &&
            uri.port == -1 && uri.userInfo == null
    }

    /** Do not fall back to mobile UA if the installed Chromium version is unknown. */
    fun desktopBrowserUserAgent(webViewUserAgent: String): String? {
        val version = Regex("Chrome/([0-9]{2,3}\\.[0-9]+\\.[0-9]+\\.[0-9]+)")
            .find(webViewUserAgent)?.groupValues?.getOrNull(1) ?: return null
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
    }

    fun isBlockedQuarkMobileUrl(rawUrl: String?): Boolean {
        val uri = try { URI(rawUrl ?: return false) } catch (_: Exception) { return false }
        if (!uri.scheme.equals("https", true) || uri.port != -1 || uri.userInfo != null) return false
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().lowercase()
        if (host == "h5.sm.cn" && path.startsWith("/blm/mobile-entry-")) return true
        if (host in setOf("m.quark.cn", "h5.quark.cn", "m.pan.quark.cn", "h5.pan.quark.cn")) return true
        if (host != "pan.quark.cn" && host != "www.pan.quark.cn") return false
        if (Regex("^/(mobile|m|h5)(/|$)").containsMatchIn(path)) return true
        val hash = uri.rawFragment.orEmpty().lowercase()
        if (Regex("^/?(mobile|m|h5)(/|$)").containsMatchIn(hash)) return true
        return uri.rawQuery.orEmpty().lowercase().split('&').any {
            it in setOf("mobile=1", "mobile=true", "wap=1", "device=mobile", "from=mobile", "from=h5")
        }
    }

    /** Legacy helper used by M6-01 regression tests. */
    fun isQuarkMobilePromotion(rawUrl: String?): Boolean {
        val uri = try { URI(rawUrl ?: return false) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", true) && uri.host.equals("h5.sm.cn", true) &&
            uri.path.orEmpty().startsWith("/blm/mobile-entry-")
    }
}
