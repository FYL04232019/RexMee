package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class DiscoveryTitle(val id: Int, val title: String, val originalTitle: String,
    val overview: String, val year: String, val rating: Double?,
    val posterPath: String?, val mediaType: String, val completePage: Boolean = true)
data class DiscoveryResult(val titles: List<DiscoveryTitle>, val totalPages: Int)
enum class DiscoveryCategory(val label: String, val path: String) {
    TRENDING("本周热门", "trending/all/week"),
    MOVIES("热门电影", "movie/popular"),
    SERIES("热门剧集", "tv/popular"),
    TOP_RATED("高分电影", "movie/top_rated")
}
enum class DiscoveryFailure { NETWORK, AUTH, RATE_LIMIT, UNEXPECTED }
class DiscoveryException(val type: DiscoveryFailure) : Exception()
internal fun Exception.searchReason(): String = when (this) {
    is DiscoveryException -> when (type) {
        DiscoveryFailure.AUTH -> "TMDB 认证失败，请检查凭据"
        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求过于频繁，请稍后重试"
        DiscoveryFailure.NETWORK -> "TMDB 网络请求失败"
        DiscoveryFailure.UNEXPECTED -> "TMDB 返回数据异常"
    }
    else -> message?.takeIf { it.isNotBlank() } ?: "TMDB 查询失败"
}

/** TMDB read-only metadata. Never attribute its scores to Douban. */
object DiscoveryCatalog {
    private const val API_HOST = "api.themoviedb.org"
    private val POSTER = Regex("/[A-Za-z0-9_.-]{1,180}")

    fun posterUrl(path: String?): URL? {
        if (path == null || !POSTER.matches(path)) return null
        return URL("https://image.tmdb.org/t/p/w342$path")
    }

    fun load(category: DiscoveryCategory, page: Int, token: String): DiscoveryResult {
        require(page in 1..20)
        val url = URL("https://$API_HOST/3/${category.path}?language=zh-CN&page=$page")
        return fetch(url, category, token)
    }

    fun searchTitles(keyword: String, page: Int, token: String): DiscoveryResult {
        require(keyword.isNotBlank() && keyword.length <= 180 && page in 1..20)
        val query = URLEncoder.encode(keyword, "UTF-8")
        val url = URL("https://$API_HOST/3/search/multi?query=$query&language=zh-CN&page=$page&include_adult=false")
        // The mixed catalog parser accepts only movies and TV entries.
        return fetch(url, DiscoveryCategory.TRENDING, token)
    }

    private fun fetch(url: URL, category: DiscoveryCategory, token: String): DiscoveryResult =
        parse(request(url, token), category)

    internal fun detail(key: DiscoveryKey, token: String): DiscoveryFacts {
        val url = URL("https://$API_HOST/3/${key.type}/${key.id}?language=zh-CN")
        return parseDetail(key, JSONObject(request(url, token)))
    }

    private val regionCodes by lazy { Locale.getISOCountries().toSet() }

    private fun productionRegions(data: JSONObject): String {
        val rows = data.optJSONArray("production_countries") ?: return ""
        return (0 until rows.length()).mapNotNull { index ->
            val raw = rows.optJSONObject(index)?.opt("iso_3166_1") as? String
            val code = raw?.trim()?.uppercase(Locale.ROOT) ?: return@mapNotNull null
            if (code !in regionCodes) return@mapNotNull null
            Locale("", code).getDisplayCountry(Locale.SIMPLIFIED_CHINESE)
                .takeIf { name -> name.any { it in '一'..'鿿' } }
        }.distinct().joinToString(" / ")
    }

    internal fun parseDetail(key: DiscoveryKey, data: JSONObject): DiscoveryFacts {
        require(data.opt("id") == key.id && !data.has("status_code"))
        fun names(field: String): String {
            val rows = data.optJSONArray(field) ?: return ""
            return (0 until rows.length()).mapNotNull {
                (rows.optJSONObject(it)?.opt("name") as? String)?.trim()?.takeUnless { name ->
                    name.isBlank() || name.lowercase() in setOf("null", "unknown", "n/a", "未知")
                }
            }.distinct().joinToString(" / ")
        }
        val tv = key.type == "tv"
        val count = data.opt(if (tv) "number_of_episodes" else "runtime") as? Int
        val length = count?.takeIf { it > 0 }?.let { if (tv) "$it 集" else "$it 分钟" }
        return DiscoveryFacts(listOfNotNull(names("genres").ifBlank { null }, length)
            .joinToString(" · "), productionRegions(data))
    }

    internal fun readRelative(path: String, token: String): String {
        require(path.length in 2..2048 && path.startsWith("/") && !path.startsWith("//") &&
            ".." !in path && path.none { it.isISOControl() || it in "#@\\" })
        return request(URL("https", API_HOST, path),token)
    }

    private fun request(url: URL, token: String): String {
        require(token.isNotBlank() && token.length <= 4096 && token.none { it == '\r' || it == '\n' })
        require(url.protocol == "https" && url.host == API_HOST && url.port == -1)
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            when (conn.responseCode) {
                401, 403 -> throw DiscoveryException(DiscoveryFailure.AUTH)
                429 -> throw DiscoveryException(DiscoveryFailure.RATE_LIMIT)
                200 -> {}
                else -> throw DiscoveryException(DiscoveryFailure.NETWORK)
            }
            val body = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (out.size() + n > 1024 * 1024)
                        throw DiscoveryException(DiscoveryFailure.UNEXPECTED)
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
            return body
        } catch (e: DiscoveryException) { throw e }
        catch (_: Exception) { throw DiscoveryException(DiscoveryFailure.NETWORK) }
        finally { conn?.disconnect() }
    }

    fun parse(body: String, category: DiscoveryCategory): DiscoveryResult {
        val json = try { JSONObject(body) }
            catch (_: Exception) { throw DiscoveryException(DiscoveryFailure.UNEXPECTED) }
        val array = json.optJSONArray("results") ?: throw DiscoveryException(DiscoveryFailure.UNEXPECTED)
        val items = ArrayList<DiscoveryTitle>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            if (row.optBoolean("adult", false)) continue
            val kind = when (category) {
                DiscoveryCategory.MOVIES, DiscoveryCategory.TOP_RATED -> "movie"
                DiscoveryCategory.SERIES -> "tv"
                else -> row.optString("media_type")
            }
            if (kind != "movie" && kind != "tv") continue
            val id = row.optInt("id", 0)
            val title = (if (kind == "movie") row.optString("title") else row.optString("name")).trim()
            if (id <= 0 || title.isBlank() || !seen.add("$kind:$id")) continue
            val original = if (kind == "movie") row.optString("original_title") else row.optString("original_name")
            val date = if (kind == "movie") row.optString("release_date") else row.optString("first_air_date")
            val year = if (date.length >= 4) date.substring(0, 4) else ""
            val rating = row.optDouble("vote_average", Double.NaN).takeIf {
                it.isFinite() && it in 0.0..10.0 && row.optInt("vote_count", 0) > 0
            }
            val poster = row.optString("poster_path").takeIf { POSTER.matches(it) }
            items.add(DiscoveryTitle(id, title.take(180), original.take(180),
                row.optString("overview").take(1200), year, rating, poster, kind))
        }
        return DiscoveryResult(items, json.optInt("total_pages", 1).coerceIn(1, 20))
    }
}

internal data class DiscoveryKey(val type: String, val id: Int) {
    init { require((type == "movie" || type == "tv") && id > 0) }
}

internal data class DiscoveryFacts(val summary: String, val countries: String)

// Confined to the UI thread. Reopening a pending entry replaces its consumer.
internal class DiscoverySession {
    private val cache = LinkedHashMap<DiscoveryKey, DiscoveryFacts>()
    private val pending = mutableSetOf<DiscoveryKey>()
    private var current: DiscoveryKey? = null
    private var render: ((DiscoveryFacts) -> Unit)? = null

    fun open(key: DiscoveryKey, show: (DiscoveryFacts) -> Unit, start: () -> Unit) {
        current = key
        render = show
        val hit = cache[key]
        if (hit != null) show(hit) else if (pending.add(key)) start()
    }

    fun finish(key: DiscoveryKey, result: DiscoveryFacts?) {
        pending.remove(key)
        if (result == null) return
        cache[key] = result
        if (cache.size > 32) cache.remove(cache.keys.first())
        if (current == key) render?.invoke(result)
    }

    fun close() {
        current = null
        render = null
    }
}
