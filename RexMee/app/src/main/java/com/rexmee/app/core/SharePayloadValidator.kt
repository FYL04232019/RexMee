package com.rexmee.app.core

import java.net.URI

/** Host-enforced payload validation. A site plugin cannot emit arbitrary URLs or commands. */
object SharePayloadValidator {
    /** Site display/copy can work without an installed drive. Never grants transfer. */
    fun isQuarkPayload(raw: String) = runCatching { quarkShareUrl(raw) }.isSuccess
    fun displayPasscodeKey(key: String) = key.equals("pwd", ignoreCase = true)

    /** Only observed, canonical Quark share URLs are accepted; no tracker redirects. */
    fun quarkShareUrl(raw: String): String {
        val uri = try { URI(raw) } catch (_: Exception) { throw IllegalArgumentException("无效分享链接") }
        require(uri.scheme.equals("https", true) && uri.host.equals("pan.quark.cn", true) &&
            uri.userInfo == null && uri.port == -1 &&
            (uri.path ?: "").matches(Regex("/s/[A-Za-z0-9]+"))) { "不是有效的夸克分享链接" }
        // Preserve the share password query (?pwd=...) when the original link has one.
        return uri.toASCIIString().substringBefore('#')
    }


    /** Pair a code with a single observed Quark share URL, never with an arbitrary domain.
     * A pre-existing pwd parameter is authoritative and must not be overwritten.
     */
    fun withQuarkPasscode(rawUrl: String, candidate: String?): String {
        val url = quarkShareUrl(rawUrl)
        val code = candidate?.trim().orEmpty()
        if (!code.matches(Regex("[A-Za-z0-9]{4,8}"))) return url
        val uri = URI(url)
        val hasPwd = uri.rawQuery.orEmpty().split('&').any {
            displayPasscodeKey(it.substringBefore('='))
        }
        if (hasPwd) return url
        return url + (if (uri.rawQuery == null) "?" else "&") + "pwd=$code"
    }

    /** A Quark App share command is not an HTTPS link. Keep the exact visible text
     * for clipboard handoff to the official App; never pretend it is a direct URL.
     */
    fun quarkAppShareText(raw: String): String {
        val value = raw.trim().replace(Regex("\\s+"), " ")
        require(value.length in 20..500 && value.none { it.isISOControl() } &&
            value.contains("夸克") &&
            Regex("""/~[A-Za-z0-9]{6,64}~:/""").containsMatchIn(value) &&
            Regex("复制|口令|打开").containsMatchIn(value)) { "不是有效的夸克 App 分享口令" }
        return value
    }

}
