package com.rexmee.app.core.plugins

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Both official catalog acquisition paths use the GitHub Contents API's raw
 * media type. The API returns the original file bytes (including binary RXP),
 * not a remote download link or a JSON representation to be reserialized.
 * Trust still comes from the signed index and exact package digest.
 */
internal class GithubCatalogContentsTransport(
    repository: String,
    private val ref: String,
    private val allowFeed: Boolean,
    private val open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) : CatalogPackageTransport {
    private val base = "https://api.github.com/repos/$repository/contents/"
    private val packagePath = Regex("plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*\\.rxp")

    init {
        require(
            (repository == "FYL04232019/RexMee-Plugin-Feed" && allowFeed && ref == "main") ||
            (repository == "FYL04232019/RexMee" && !allowFeed &&
                ref == TrustedPluginCatalog.SNAPSHOT_COMMIT)
        ) { "官方目录来源无效" }
    }

    fun url(path: String): String {
        require(packagePath.matches(path) || (allowFeed &&
            path in setOf(TrustedOnlinePluginFeed.FEED_PATH, TrustedOnlinePluginFeed.SIGNATURE_PATH))) {
            "官方目录路径无效"
        }
        return "$base$path?ref=$ref"
    }

    override fun fetch(url: String, maxBytes: Int): ByteArray {
        require(maxBytes in 1..(16 * 1024 * 1024)) { "官方目录文件限制无效" }
        require(url.startsWith(base)) { "官方目录来源不可信" }
        val path = url.removePrefix(base).substringBefore('?')
        // Reconstruct exactly, rejecting alternate hosts, escaped traversal,
        // arbitrary refs, query parameters, fragments and redirects.
        require(url == this.url(path)) { "官方目录地址无效" }
        val connection = open(URL(url))
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 20_000
        connection.requestMethod = "GET"
        connection.useCaches = false
        connection.setRequestProperty("Accept", RAW_MEDIA_TYPE)
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("Accept-Encoding", "identity")
        connection.setRequestProperty("User-Agent", "RexMee-Official-Catalog")
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_FOUND ||
                status == HttpURLConnection.HTTP_FORBIDDEN ||
                status == HttpURLConnection.HTTP_UNAUTHORIZED ||
                status == 429 || status in 500..599) {
                throw CatalogTransportUnavailable("官方插件目录暂不可用（HTTP $status）")
            }
            require(status == HttpURLConnection.HTTP_OK) { "官方目录收到非预期 HTTP 响应" }
            require(connection.contentType?.substringBefore(';')?.trim()
                .equals(RAW_MEDIA_TYPE, ignoreCase = true)) {
                "官方目录未返回原始文件字节"
            }
            val declaredLength = connection.contentLengthLong
            require(declaredLength in -1L..maxBytes.toLong()) { "官方目录文件超过大小限制" }
            return ByteArrayOutputStream().use { out ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= maxBytes) { "官方目录文件超过大小限制" }
                        out.write(buffer, 0, count)
                    }
                }
                require(out.size() > 0 && (declaredLength < 0 || out.size().toLong() == declaredLength)) {
                    "官方目录文件长度不匹配"
                }
                out.toByteArray()
            }
        } catch (e: CatalogTransportUnavailable) {
            throw e
        } catch (e: IOException) {
            throw CatalogTransportUnavailable("官方插件目录网络不可用", e)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val RAW_MEDIA_TYPE = "application/vnd.github.raw+json"
    }
}
