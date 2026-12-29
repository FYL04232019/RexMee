package com.rexmee.app.core

import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

/** Explicit TMDB read-only movie search. Never writes to Quark. */
object TmdbMovieLookup {
    internal fun endpoint(identity: MovieIdentity, yearFilter: String): URL {
        require(identity.title.isNotBlank() && identity.title.length <= 180)
        require(yearFilter.isEmpty() || yearFilter.matches(Regex("&[a-z_]{1,48}=" + identity.year)))
        val query = URLEncoder.encode(identity.title, "UTF-8")
        val url = URL("https://api.themoviedb.org/3/search/movie?query=" + query +
            "&language=zh-CN&page=1&include_adult=false" + yearFilter)
        check(url.protocol == "https" && url.host == "api.themoviedb.org" && url.port == -1)
        return url
    }

    fun search(identity: MovieIdentity, token: String, yearFilter: String = ""): List<DiscoveryTitle> {
        require(token.isNotBlank() && token.length <= 4096 &&
            token.none { it == '\r' || it == '\n' })
        val url = endpoint(identity,yearFilter)
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Accept", "application/json")
            }
            when (conn.responseCode) {
                401, 403 -> throw DiscoveryException(DiscoveryFailure.AUTH)
                429 -> throw DiscoveryException(DiscoveryFailure.RATE_LIMIT)
                200 -> {}
                else -> throw DiscoveryException(DiscoveryFailure.NETWORK)
            }
            val body = conn.inputStream.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = stream.read(buffer)
                    if (n == -1) break
                    if (out.size() + n > 1024 * 1024)
                        throw DiscoveryException(DiscoveryFailure.UNEXPECTED)
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
            val result = DiscoveryCatalog.parse(body, DiscoveryCategory.MOVIES)
            return result.titles.map { it.copy(completePage = result.totalPages == 1 && result.titles.size <= 12) }
                .filter { it.mediaType == "movie" &&
                    Regex("^(19|20)\\d{2}$").matches(it.year) }
                .sortedWith(compareByDescending<DiscoveryTitle> {
                    it.year == identity.year.toString()
                }.thenBy { it.title }).take(12)
        } catch (e: DiscoveryException) {
            throw e
        } catch (_: Exception) {
            throw DiscoveryException(DiscoveryFailure.NETWORK)
        } finally {
            conn?.disconnect()
        }
    }
}
