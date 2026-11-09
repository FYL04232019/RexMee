package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.Locale

/** A TMDB detail belongs to the already human-confirmed ID; no title-based guess. */
internal data class TmdbMovieMetadata(
    val id: Int, val title: String, val originalTitle: String, val plot: String,
    val year: Int, val released: String, val rating: Double, val runtime: Int,
    val tagline: String, val genres: List<String>, val directors: List<String>,
    val cast: List<String>, val imdbId: String?, val posterUrl: String?,
    val backdropUrl: String?, val originalLanguage: String = ""
)

internal object TmdbMovieScraper {
    private fun imagePath(json: JSONObject, key: String): String? {
        val path = json.optString(key)
        return if (Regex("^/[A-Za-z0-9_/-]{5,160}\\.(jpg|jpeg|png|webp)$",
                RegexOption.IGNORE_CASE).matches(path)) path else null
    }

    fun parse(expectedId: Int, json: String): TmdbMovieMetadata {
        require(expectedId > 0)
        val body = JSONObject(json)
        require(body.optInt("id") == expectedId) { "TMDB 返回的作品 ID 与确认结果不同" }
        val released = body.optString("release_date").takeIf {
            Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it)
        }.orEmpty()
        val year = released.take(4).toIntOrNull() ?: 0
        fun names(field: String, max: Int = 30): List<String> {
            val array = body.optJSONArray(field) ?: return emptyList()
            return (0 until minOf(array.length(), max)).mapNotNull {
                array.optJSONObject(it)?.optString("name")?.trim()
                    ?.takeIf { name -> name.isNotBlank() && name.length <= 160 }
            }.distinct()
        }
        val credits = body.optJSONObject("credits")
        val people = credits?.optJSONArray("crew")
        val directors = if (people == null) emptyList() else
            (0 until minOf(people.length(), 500)).mapNotNull {
                val person = people.optJSONObject(it)
                person?.optString("name")?.takeIf { name ->
                    person.optString("job") == "Director" && name.isNotBlank()
                }
            }.distinct().take(10)
        val stars = credits?.optJSONArray("cast")
        val cast = if (stars == null) emptyList() else
            (0 until minOf(stars.length(), 25)).mapNotNull {
                stars.optJSONObject(it)?.optString("name")?.takeIf { name ->
                    name.isNotBlank() && name.length <= 160
                }
            }.distinct()
        val poster = imagePath(body, "poster_path")
        val backdrop = imagePath(body, "backdrop_path")
        val imdb = body.optString("imdb_id").takeIf { Regex("^tt\\d{5,12}$").matches(it) }
        return TmdbMovieMetadata(expectedId, body.optString("title").take(180),
            body.optString("original_title").take(180), body.optString("overview").take(12000),
            year, released, body.optDouble("vote_average", 0.0).coerceIn(0.0, 10.0),
            body.optInt("runtime").coerceIn(0, 1000), body.optString("tagline").take(300),
            names("genres"), directors, cast, imdb,
            poster?.let { "https://image.tmdb.org/t/p/original" + it },
            backdrop?.let { "https://image.tmdb.org/t/p/original" + it },
            body.optString("original_language").lowercase(Locale.ROOT))
    }

    private fun escape(value: String): String = buildString {
        for (ch in value) when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> if (ch == '\t' || ch == '\n' || ch == '\r' ||
                ch.code >= 32 && ch.code !in 0xD800..0xDFFF) append(ch)
        }
    }
    /** Kodi-compatible XML; Jellyfin and Emby can read these standard fields. */
    fun movieNfo(metadata: TmdbMovieMetadata, namingTitle: String,
                 confirmedYear: Int, posterName: String?, fanartName: String?): String {
        require(metadata.id > 0 && confirmedYear in 1900..2099)
        fun value(key: String, data: String): String =
            if (data.isBlank()) "" else "  <$key>" + escape(data) + "</$key>\n"
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<movie>\n")
            append(value("title", namingTitle))
            append(value("originaltitle", metadata.originalTitle))
            append(value("year", confirmedYear.toString()))
            append(value("premiered", metadata.released))
            append(value("plot", metadata.plot))
            append(value("tagline", metadata.tagline))
            append(value("runtime", metadata.runtime.toString()))
            append(value("rating", String.format(Locale.US, "%.1f", metadata.rating)))
            append("  <uniqueid type=\"tmdb\" default=\"true\">")
                .append(metadata.id).append("</uniqueid>\n")
            append(value("tmdbid", metadata.id.toString()))
            metadata.imdbId?.let {
                append("  <uniqueid type=\"imdb\">").append(escape(it))
                    .append("</uniqueid>\n")
            }
            metadata.genres.forEach { append(value("genre", it)) }
            metadata.directors.forEach { append(value("director", it)) }
            metadata.cast.forEach {
                append("  <actor><name>").append(escape(it))
                    .append("</name></actor>\n")
            }
            if (posterName != null) append("  <thumb aspect=\"poster\">")
                .append(escape(posterName)).append("</thumb>\n")
            if (fanartName != null) append("  <fanart><thumb>")
                .append(escape(fanartName)).append("</thumb></fanart>\n")
            append("</movie>\n")
        }
    }

    fun load(movieId: Int, token: String): TmdbMovieMetadata {
        require(movieId > 0 && token.length in 10..4096 &&
            token.none { it == '\r' || it == '\n' })
        val url = URL("https://api.themoviedb.org/3/movie/" + movieId +
            "?language=zh-CN&append_to_response=credits")
        require(url.protocol == "https" && url.host == "api.themoviedb.org")
        val connection = (url.openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
        }
        try {
            check(connection.responseCode == 200) { "无法取得 TMDB 作品资料" }
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { stream ->
                val chunk = ByteArray(8192)
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    check(bytes.size() + n <= 1024 * 1024) { "TMDB 详情超过上限" }
                    bytes.write(chunk, 0, n)
                }
            }
            return parse(movieId, bytes.toString("UTF-8"))
        } finally { connection.disconnect() }
    }

    /** Only approved TMDB image endpoints; never fetch arbitrary external URLs. */
    fun downloadImage(urlString: String): ByteArray {
        val url = URL(urlString)
        require(url.protocol == "https" && url.host == "image.tmdb.org" &&
            url.port == -1 && Regex("^/t/p/original/[A-Za-z0-9_/-]{5,160}\\.(jpg|jpeg|png|webp)$",
                RegexOption.IGNORE_CASE).matches(url.path))
        val conn = (url.openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("Accept", "image/jpeg,image/png,image/webp")
        }
        try {
            check(conn.responseCode == 200) { "TMDB 图片下载失败" }
            val bytes = ByteArrayOutputStream()
            conn.inputStream.use { stream ->
                val chunk = ByteArray(8192)
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    check(bytes.size() + n <= 15 * 1024 * 1024) { "图片过大" }
                    bytes.write(chunk, 0, n)
                }
            }
            return bytes.toByteArray().also { check(it.isNotEmpty()) }
        } finally { conn.disconnect() }
    }
}
