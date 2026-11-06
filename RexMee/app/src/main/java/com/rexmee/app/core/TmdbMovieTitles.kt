package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Read-only TMDB title variants for one exact movie ID. */
internal data class MovieTitleChoice(val key: String, val title: String, val label: String)

internal object TmdbMovieTitles {
    private fun originalLabel(code: String): String = when (code.lowercase()) {
        "ko" -> "原名（韩文）"
        "ja" -> "原名（日文）"
        "zh" -> "原名（中文）"
        "en" -> "原名（英文）"
        "fr" -> "原名（法文）"
        "es" -> "原名（西班牙文）"
        else -> "原名"
    }

    /** Only TMDB's primary translations. Never include regional aliases. */
    internal fun parse(movieId: Int, fallbackOriginal: String, body: String): List<MovieTitleChoice> {
        val json = JSONObject(body)
        require(json.optInt("id") == movieId && movieId > 0) { "TMDB 身份不一致" }
        val options = mutableListOf<MovieTitleChoice>()
        fun add(key: String, label: String, text: String): Boolean {
            val title = text.trim()
            if (title.isBlank() || title.length > 180 || title.any { it.isISOControl() })
                return false
            options.add(MovieTitleChoice(key, title, label))
            return true
        }
        add("original", originalLabel(json.optString("original_language")),
            json.optString("original_title").ifBlank { fallbackOriginal })

        val translations = json.optJSONObject("translations")?.optJSONArray("translations")
        fun translation(language: String, regions: List<String>, key: String, label: String) {
            if (translations == null) return
            for (region in regions) {
                for (i in 0 until translations.length()) {
                    val item = translations.optJSONObject(i) ?: continue
                    if (item.optString("iso_639_1") == language &&
                        item.optString("iso_3166_1") == region &&
                        add(key, label,
                            item.optJSONObject("data")?.optString("title").orEmpty())) return
                }
            }
        }
        translation("en", listOf("US", "GB", "CA", "AU"), "en", "英文")
        translation("zh", listOf("CN"), "zh-CN", "简体中文")
        translation("zh", listOf("TW"), "zh-TW", "繁体中文（台湾）")
        translation("zh", listOf("HK"), "zh-HK", "繁体中文（香港）")
        require(options.isNotEmpty()) { "TMDB 未返回有效片名" }
        return options
    }

    fun load(movieId: Int, fallbackOriginal: String, token: String): List<MovieTitleChoice> {
        require(movieId > 0 && fallbackOriginal.isNotBlank() && fallbackOriginal.length <= 180)
        require(token.isNotBlank() && token.length <= 4096 &&
            token.none { it == '\r' || it == '\n' })
        val endpoint = URL("https://api.themoviedb.org/3/movie/" + movieId +
            "?language=en-US&append_to_response=translations")
        check(endpoint.protocol == "https" && endpoint.host == "api.themoviedb.org" &&
            endpoint.port == -1)
        var connection: HttpsURLConnection? = null
        try {
            connection = (endpoint.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Accept", "application/json")
            }
            check(connection.responseCode == 200) { "TMDB 读取失败" }
            val body = connection.inputStream.use { stream ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    check(bytes.size() + count <= 1024 * 1024) { "TMDB 数据超限" }
                    bytes.write(buffer, 0, count)
                }
                bytes.toString("UTF-8")
            }
            return parse(movieId, fallbackOriginal, body)
        } finally { connection?.disconnect() }
    }
}
