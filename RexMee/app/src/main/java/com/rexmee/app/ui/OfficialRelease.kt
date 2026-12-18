package com.rexmee.app.ui

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal data class OfficialRelease(val version: String, val notes: String, val url: String,
                                    val size: Long, val sha256: String)

internal object OfficialFeed {
    private const val repo = "FYL04232019/RexMee"
    private val tag = Regex("""v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)""")
    private fun key(version: String) = version.split('.').map { it.toInt() }
        .let { Triple(it[0], it[1], it[2]) }
    private val order = compareBy<Triple<Int, Int, Int>>({ it.first }, { it.second }, { it.third })

    fun latest(current: String, page: (Int) -> JSONArray = ::readPage): OfficialRelease? {
        var best = key(current.substringBefore('-'))
        var selected: JSONObject? = null
        var index = 1
        do {
            val rows = page(index++)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val name = row.optString("tag_name")
                if (row.optBoolean("draft", true) || row.optBoolean("prerelease", true) ||
                    !tag.matches(name)) continue
                val candidate = key(name.drop(1))
                if (order.compare(candidate, best) > 0) {
                    best = candidate
                    selected = row
                }
            }
        } while (rows.length() == 30)
        val row = selected ?: return null
        val name = row.getString("tag_name")
        val assets = row.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .single { it.getString("name").endsWith(".apk") }
        val file = apk.getString("name")
        require(file.matches(Regex("""[A-Za-z0-9_-][A-Za-z0-9._-]*\.apk""")))
        val url = "https://github.com/$repo/releases/download/$name/$file"
        val digest = apk.getString("digest")
        require(digest.matches(Regex("sha256:[a-f0-9]{64}")))
        val size = apk.getLong("size")
        require(size in 1L..268435456L)
        return OfficialRelease(name.drop(1), if (row.isNull("body")) "" else row.getString("body"),
            url, size, digest.substringAfter(':'))
    }

    private fun readPage(index: Int) =
        request("https://api.github.com/repos/$repo/releases?per_page=30&page=$index") {
            JSONArray(it.bufferedReader().readText())
        }

    fun <T> request(address: String, read: (InputStream) -> T): T {
        var url = URL(address)
        repeat(6) {
            require(url.protocol == "https" && url.host in setOf("api.github.com", "github.com",
                "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val connection = url.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.setRequestProperty("User-Agent", "RexMee-Android")
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> url = URL(url, connection.getHeaderField("Location"))
                    else -> error("HTTP ${connection.responseCode}")
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    fun copy(input: InputStream, file: File, release: OfficialRelease, progress: (Int) -> Unit) {
        try {
            file.outputStream().use { out ->
                var count = 0L
                val buffer = ByteArray(32768)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    require(count <= release.size)
                    out.write(buffer, 0, n)
                    progress((count * 100 / release.size).toInt())
                }
                require(count == release.size)
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun verifyDigest(file: File, hash: String) {
        require(sha256(file) == hash)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
