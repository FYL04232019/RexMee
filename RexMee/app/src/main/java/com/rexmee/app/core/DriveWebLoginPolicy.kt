package com.rexmee.app.core

import java.net.URI
import java.net.URLDecoder
import org.json.JSONObject

/** Non-delegable origin and desktop constraints. A manifest cannot add a cookie
 * destination, change WebView origin or supply code, regex or request headers. */
object DriveWebLoginPolicy {
    const val WEBSITE = "https://pan.quark.cn/"
    fun isQuarkDriveUrl(rawUrl: String?): Boolean {
        val uri = try { URI(rawUrl ?: return false) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", true) && uri.rawAuthority?.lowercase() in setOf(URI(WEBSITE).host, "www.pan.quark.cn")
    }

    private val chrome = Regex("Chrome/([0-9]{2,3}\\.[0-9]+\\.[0-9]+\\.[0-9]+)")
    internal fun browserVersion(agent: String) = chrome.find(agent)?.groupValues?.get(1)
}

enum class DrivePollPurpose(val key: String) {
    TRANSFER("transfer"), MOVE("move"), MOVE_PROBE("moveProbe"), CLEANUP("cleanup"), REPLACEMENT("replacement")
}

data class DrivePollPolicy(val attempts: Int, val delayMs: Long, val retryUnknown: Boolean)

/** webSession v1. Values are data from the verified installed manifest only.
 * Reuse folderListing for the probe body, and shareTransfer for task decoding. */
@ConsistentCopyVisibility
data class DriveWebSessionProtocol private constructor(
    val loginUrl: String, val cookieOrigin: String, private val desktopAgent: String,
    private val blockedHosts: Set<String>, private val blockedPrefix: URI,
    private val blockedSegments: Set<String>, private val blockedQuery: Set<String>,
    private val loginHttp: Set<Int>, val probeFolder: String, val probePage: Int,
    val sharePrefix: String, private val passcodeKey: String, private val minLength: Int,
    val maxLength: Int, val polling: Map<DrivePollPurpose, DrivePollPolicy>
) {
    fun desktopBrowserUserAgent(webViewAgent: String): String? =
        DriveWebLoginPolicy.browserVersion(webViewAgent)?.let { desktopAgent.replace("{version}", it) }

    fun accepts(agent: String?): Boolean = agent != null && agent.length <= 512 &&
        agent.none(Char::isISOControl) && desktopBrowserUserAgent(agent) == agent

    fun requiresLogin(http: Int) = http in 300..399 || http in loginHttp

    fun isBlockedMobileUrl(raw: String): Boolean {
        val uri = try { URI(raw) } catch (_: Exception) { return true }
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().lowercase()
        if (host in blockedHosts || host == blockedPrefix.host && path.startsWith(blockedPrefix.path)) return true
        if (host.removePrefix("www.") != URI(loginUrl).host) return false
        fun mobile(value: String) = value.lowercase().removePrefix("/").substringBefore('/')
            .substringBefore('?') in blockedSegments
        return mobile(path) || mobile(uri.fragment.orEmpty()) ||
            uri.query.orEmpty().lowercase().split('&').any { it in blockedQuery }
    }

    fun permits(url: String): Boolean {
        val uri = try { URI(url) } catch (_: Exception) { return false }
        val host = URI(loginUrl).host
        return uri.scheme.equals("https", true) &&
            uri.rawAuthority?.lowercase() in setOf(host, "www.$host") && !isBlockedMobileUrl(url)
    }

    fun validPasscode(value: String) = value.length in minLength..maxLength &&
        value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }

    fun parseLink(raw: String): QuarkShareRef {
        try {
            // Independent safety ceiling shared with clipboard/site payloads.
            val uri = URI(SharePayloadValidator.quarkShareUrl(raw.trim()))
            require(uri.rawPath.startsWith(sharePrefix))
            val id = uri.rawPath.removePrefix(sharePrefix)
            val rawCode = uri.rawQuery.orEmpty().split('&').firstOrNull {
                it.substringBefore('=').equals(passcodeKey, ignoreCase = true)
            }?.substringAfter('=', "").orEmpty()
            val code = URLDecoder.decode(rawCode, "UTF-8")
            require(QuarkDriveBrowser.validFolderId(id) && (code.isEmpty() || validPasscode(code)))
            return QuarkShareRef(id, code)
        } catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.LINK) }
    }

    companion object {
        private fun JSONObject.exact(vararg names: String) =
            require(keys().asSequence().toSet() == names.toSet())
        private fun JSONObject.integer(key: String, range: IntRange): Int =
            (get(key) as Int).also { require(it in range) }
        private fun JSONObject.text(key: String): String = (get(key) as String).also {
            require(it.length in 1..256 && it.all { c -> c.code in 32..126 })
        }
        private fun JSONObject.words(key: String, syntax: Regex): Set<String> {
            val values = getJSONArray(key)
            require(values.length() in 1..32)
            return (0 until values.length()).map { values.get(it) as String }.toSet().also {
                require(it.size == values.length() && it.all(syntax::matches))
            }
        }

        fun parse(j: JSONObject): DriveWebSessionProtocol {
            j.exact("version","loginUrl","cookieOrigin","desktopAgent","blockedHosts","blockedPrefix",
                "blockedSegments","blockedQuery","loginHttp","probeFolder","probePage","shareLink","polling")
            require(j.get("version") == 1)
            val login = j.text("loginUrl")
            val cookie = j.text("cookieOrigin")
            require(login == DriveWebLoginPolicy.WEBSITE && cookie == QuarkWebSessionReader.COOKIE_ORIGIN)
            val agent = j.text("desktopAgent")
            require(agent.startsWith("Mozilla/5.0 (X11; Linux x86_64) ") &&
                agent.contains(" Chrome/{version} ") && agent.count { it == '{' } == 1 &&
                agent.count { it == '}' } == 1 && !agent.contains("Mobile", true) && !agent.contains("Android", true))
            val prefix = URI(j.text("blockedPrefix"))
            require(prefix.scheme == "https" && prefix.rawAuthority == prefix.host &&
                prefix.path.length > 1 && prefix.query == null && prefix.fragment == null)
            val statuses = j.getJSONArray("loginHttp")
            require(statuses.length() in 2..16)
            val codes = (0 until statuses.length()).map { statuses.get(it) as Int }.toSet()
            require(codes.containsAll(setOf(401,403)) && codes.all { it in 400..499 })
            val folder = j.text("probeFolder")
            require(folder == "0")
            val link = j.getJSONObject("shareLink")
            link.exact("prefix","passcodeKey","minLength","maxLength")
            val path = link.text("prefix")
            val key = link.text("passcodeKey")
            require(path.matches(Regex("/[a-z]{1,16}/")) && key.matches(Regex("[a-z_]{1,24}")))
            val min = link.integer("minLength", 4..8)
            val policies = j.getJSONObject("polling")
            require(policies.keys().asSequence().toSet() == DrivePollPurpose.entries.map { it.key }.toSet())
            val polling = DrivePollPurpose.entries.associateWith { purpose ->
                val profile = policies.getJSONObject(purpose.key)
                profile.exact("attempts","delayMs","retryUnknown")
                DrivePollPolicy(profile.integer("attempts", 1..18),
                    profile.integer("delayMs", 250..1000).toLong(), profile.get("retryUnknown") as Boolean)
            }
            return DriveWebSessionProtocol(login, cookie, agent,
                j.words("blockedHosts", Regex("[a-z0-9.-]{1,100}")), prefix,
                j.words("blockedSegments", Regex("[a-z0-9-]{1,32}")),
                j.words("blockedQuery", Regex("[a-z_]{1,32}=[a-z0-9]{1,32}")),
                codes, folder, j.integer("probePage", 1..1), path, key, min,
                link.integer("maxLength", min..8), polling)
        }
    }
}
