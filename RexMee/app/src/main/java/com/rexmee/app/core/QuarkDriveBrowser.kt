package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.storage.DrivePluginStore
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Quark PC website compatibility reader. Never confers OAuth or write authorization. */
data class QuarkDriveEntry(
    val fid: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?,
    val updatedAtMillis: Long?,
    val parentFid: String? = null,
    val filePath: String? = null
)
data class QuarkDrivePage(
    val status: QuarkWebReadStatus,
    val entries: List<QuarkDriveEntry> = emptyList(),
    val total: Int? = null,
    val hasMore: Boolean = false,
    val httpStatus: Int? = null,
    val reliableForCleanup: Boolean = true
)


/** Single process-level admission for all existing folder-read callers. The
 * currently enabled, catalog-verified archive is resolved before every request
 * and checked again before exposing its results. No bundled protocol fallback.
 */
object QuarkDriveBrowser {
    private const val HOST = "drive-pc.quark.cn"
    private const val MAX_RESPONSE_BYTES = 512 * 1024
    const val PLUGIN_REQUIRED = "请从官方目录安装、更新并启用夸克网盘 1.14.0 或更新版本"
    private val FID = Regex("[A-Za-z0-9_-]{1,128}")
    @Volatile private var application: Context? = null

    internal fun initialize(context: Context) {
        application = context.applicationContext
    }
    fun validFolderId(fid: String) = FID.matches(fid)

    internal fun currentSpec(): DrivePluginSpec? {
        val context = application ?: return null
        return runCatching {
            val store = DrivePluginStore(context)
            val spec = store.find("quark")
            spec?.takeIf { store.isEnabled(it.id) &&
                DrivePluginCapability.FOLDER_LIST in it.capabilities && it.folderListing != null && it.webSession != null }
        }.getOrNull()
    }

    private fun capped(input: InputStream, limit: Int): String? {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            if (out.size() + n > limit) return null
            out.write(chunk, 0, n)
        }
        return out.toString("UTF-8")
    }

    internal data class Reply(val status: QuarkWebReadStatus, val body: String? = null,
                             val http: Int? = null)

    /** Network execution only; request URL and reply mapping come from the plugin.
     * The immutable host boundary prevents credential exfiltration or writes.
     */
    internal fun read(
        spec: DrivePluginSpec, url: URL, domainCookie: String?, desktopUserAgent: String?,
        limit: Int = MAX_RESPONSE_BYTES,
        current: () -> DrivePluginSpec? = ::currentSpec,
        open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    ): Reply {
        val protocol = spec.folderListing ?: return Reply(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (current() != spec) return Reply(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        val web = spec.webSession ?: return Reply(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (!web.accepts(desktopUserAgent))
            return Reply(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE)
        if (domainCookie.isNullOrBlank() || domainCookie.length > 16_384 ||
            domainCookie.any { it == '\r' || it == '\n' })
            return Reply(QuarkWebReadStatus.NO_DOMAIN_COOKIE)
        var connection: HttpsURLConnection? = null
        return try {
            require(url.protocol == "https" && url.host == HOST && url.port == -1 &&
                url.userInfo == null && url.ref == null &&
                url.path in listOfNotNull(protocol.endpoint, spec.cloudSearch?.endpoint,
                    spec.cloudSearch?.infoEndpoint).map { java.net.URI(it).path } &&
                limit in 1..MAX_RESPONSE_BYTES)
            connection = open(url).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                useCaches = false
                setRequestProperty("Cookie", domainCookie)
                setRequestProperty("User-Agent", desktopUserAgent)
                setRequestProperty("Origin", protocol.origin)
                setRequestProperty("Referer", protocol.referer)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-store")
            }
            if (current() != spec) return Reply(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
            val http = connection.responseCode
            val result = when {
                web.requiresLogin(http) -> Reply(QuarkWebReadStatus.LOGIN_REQUIRED, http = http)
                http == 200 -> {
                    val body = connection.inputStream.use { capped(it, limit) }
                    if (body == null) Reply(QuarkWebReadStatus.UNEXPECTED_RESPONSE, http = http)
                    else Reply(QuarkWebReadStatus.VERIFIED_READ, body, http)
                }
                else -> Reply(QuarkWebReadStatus.HTTP_FAILURE, http = http)
            }
            if (current() != spec) Reply(QuarkWebReadStatus.PLUGIN_UNAVAILABLE) else result
        } catch (_: Exception) {
            Reply(QuarkWebReadStatus.NETWORK_FAILURE)
        } finally {
            connection?.disconnect()
        }
    }

    internal fun executePage(
        spec: DrivePluginSpec, folderId: String, page: Int, cookie: String?, ua: String?,
        pageSize: Int = spec.folderPageSize ?: 0, limit: Int = MAX_RESPONSE_BYTES,
        current: () -> DrivePluginSpec? = ::currentSpec,
        open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    ): QuarkDrivePage {
        val protocol = spec.folderListing ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (current() != spec) return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (!validFolderId(folderId) || page !in 1..protocol.maxPage ||
            pageSize !in 1..(spec.folderPageSize ?: 0))
            return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        val url = protocol.requestUrl(folderId, page, pageSize)
        val reply = read(spec, url, cookie, ua, limit, current, open)
        val result = if (reply.status == QuarkWebReadStatus.VERIFIED_READ)
            protocol.parsePage(requireNotNull(reply.body), page, pageSize).copy(httpStatus = reply.http)
        else QuarkDrivePage(reply.status, httpStatus = reply.http)
        return if (current() == spec) result else QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
    }

    /** Every native, workbench, cleanup and transfer listing uses this entry. */
    fun listFolder(folderId: String, page: Int, domainCookie: String?,
                   desktopUserAgent: String?): QuarkDrivePage {
        val spec = currentSpec() ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        return executePage(spec, folderId, page, domainCookie, desktopUserAgent)
    }

    internal fun listFolder(folderId: String, page: Int, domainCookie: String?,
                            desktopUserAgent: String?, pageSize: Int): QuarkDrivePage {
        val spec = currentSpec() ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (pageSize != spec.folderPageSize) return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        return executePage(spec, folderId, page, domainCookie, desktopUserAgent, pageSize)
    }

    internal fun probe(cookie: String?, ua: String?, expected: DrivePluginSpec? = currentSpec(),
                       current: () -> DrivePluginSpec? = ::currentSpec,
                       open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }): QuarkDrivePage {
        val spec = expected ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        val web = spec.webSession ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        return executePage(spec, web.probeFolder, web.probePage, cookie, ua,
            requireNotNull(spec.folderListing).probePageSize, 256 * 1024, current, open)
    }

    internal fun folderPath(spec: DrivePluginSpec, folderId: String, cookie: String?,
                            ua: String?, current: () -> DrivePluginSpec? = ::currentSpec,
                            open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }): List<QuarkDriveEntry>? {
        val protocol = spec.folderListing ?: return null
        if (!validFolderId(folderId) || current() != spec) return null
        val result = read(spec, protocol.requestUrl(folderId, 1, 1, fullPath = true), cookie, ua, current = current, open = open)
        val path = if (result.status == QuarkWebReadStatus.VERIFIED_READ)
            protocol.parsePath(requireNotNull(result.body), folderId) else null
        return path.takeIf { current() == spec }
    }
}
