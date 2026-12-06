package com.rexmee.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/** Read-only candidates from the exact human-confirmed TMDB movie ID. */
internal data class TmdbArtworkChoice(
    val filePath: String,
    val language: String?,
    val width: Int,
    val height: Int,
    val votes: Int,
    val rating: Double
) {
    val originalUrl: String get() = "https://image.tmdb.org/t/p/original" + filePath
    fun thumbnailUrl(backdrop: Boolean): String =
        "https://image.tmdb.org/t/p/" + (if (backdrop) "w780" else "w342") + filePath
}

internal data class TmdbArtworkGallery(
    val posters: List<TmdbArtworkChoice>,
    val backdrops: List<TmdbArtworkChoice>
) {
    /** Rank (never filter) all TMDB candidates; the limit only applies to the displayed list. */
    fun visible(backdrop: Boolean, selectedLocale: String, originalLanguage: String): List<TmdbArtworkChoice> {
        val selected = if (selectedLocale == "original")
            originalLanguage.substringBefore('-').lowercase(Locale.ROOT)
        else selectedLocale.substringBefore('-').lowercase(Locale.ROOT)
        val original = originalLanguage.substringBefore('-').lowercase(Locale.ROOT)
        fun priority(language: String?): Int {
            val lang = language?.lowercase(Locale.ROOT)
            return if (backdrop && lang == null) 0
            else if (lang != null && selected.isNotEmpty() && lang == selected) 1
            else if (lang != null && original.isNotEmpty() && lang == original) 2
            else if (lang == "en") 3
            else if (lang == null) 4
            else 5
        }
        return (if (backdrop) backdrops else posters)
            .sortedWith(compareBy<TmdbArtworkChoice> { priority(it.language) }
                .thenByDescending { it.rating }
                .thenByDescending { it.votes }
                .thenByDescending { it.width.toLong() * it.height })
            .take(MAX_VISIBLE_CANDIDATES)
    }

    companion object {
        const val MAX_VISIBLE_CANDIDATES = 15

        private val validPath = Regex("^/[A-Za-z0-9_/-]{5,160}\\.(jpg|jpeg|png|webp)$",
            RegexOption.IGNORE_CASE)
        fun parse(movieId: Int, body: String): TmdbArtworkGallery {
            val json = JSONObject(body)
            require(movieId > 0 && json.optInt("id") == movieId) { "TMDB 图片身份不一致" }
            fun read(key: String): List<TmdbArtworkChoice> {
                val source: JSONArray = json.optJSONArray(key) ?: return emptyList()
                val all = ArrayList<TmdbArtworkChoice>()
                val seen = HashSet<String>()
                for (i in 0 until source.length()) {
                    val entry = source.optJSONObject(i) ?: continue
                    val path = entry.optString("file_path")
                    if (!validPath.matches(path) || !seen.add(path)) continue
                    val locale = entry.optString("iso_639_1").takeUnless {
                        it.isBlank() || it == "null"
                    }?.lowercase(Locale.ROOT)
                    all.add(TmdbArtworkChoice(path, locale, entry.optInt("width").coerceAtLeast(0),
                        entry.optInt("height").coerceAtLeast(0), entry.optInt("vote_count").coerceAtLeast(0),
                        entry.optDouble("vote_average", 0.0).takeIf { it.isFinite() } ?: 0.0))
                }
                return all
            }
            return TmdbArtworkGallery(read("posters"), read("backdrops"))
        }

        fun load(movieId: Int, token: String): TmdbArtworkGallery {
            require(movieId > 0 && token.length in 10..4096 &&
                token.none { it == '\r' || it == '\n' })
            // No language parameter: TMDB would otherwise filter out other languages.
            val url = URL("https://api.themoviedb.org/3/movie/" + movieId + "/images")
            check(url.protocol == "https" && url.host == "api.themoviedb.org")
            val conn = (url.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Accept", "application/json")
            }
            try {
                check(conn.responseCode == 200) { "TMDB 图片候选读取失败" }
                val bytes = ByteArrayOutputStream()
                conn.inputStream.use { stream ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        check(bytes.size() + n <= 12 * 1024 * 1024) { "TMDB 图片清单超出读取容量" }
                        bytes.write(buffer, 0, n)
                    }
                }
                return parse(movieId, bytes.toString("UTF-8"))
            } finally { conn.disconnect() }
        }
    }
}
