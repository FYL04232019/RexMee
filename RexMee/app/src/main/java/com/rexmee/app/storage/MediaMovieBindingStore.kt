package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.storage.ConfirmedMovieMatch
import com.rexmee.app.core.ScannedCloudItem
import org.json.JSONObject

/** A human-verified TMDB movie ID pinned to a single exact Media FID/path/size. */
internal data class MediaMovieMatch(
    val tmdbId: Int, val title: String, val originalTitle: String, val year: Int,
    val namingTitle: String, val namingLocale: String
)

internal class MediaMovieBindingStore(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee.media.movie-match.v1", Context.MODE_PRIVATE)
    private fun key(fid: String) = "tmdb:" + fid

    /** An existing binding at this FID must never be silently overwritten when stale. */
    fun hasStoredIdentity(fid: String): Boolean = prefs.contains(key(fid))

    fun read(file: ScannedCloudItem): MediaMovieMatch? {
        if (file.area != "Media" || file.folder || file.size == null) return null
        val raw = prefs.getString(key(file.fid), null) ?: return null
        return try {
            val j = JSONObject(raw)
            if (j.optString("fid") != file.fid ||
                j.optString("name") != file.name ||
                j.optString("path") != file.path ||
                j.optString("parentFid") != file.parentFid ||
                j.optLong("size", -1) != file.size) return null
            val id = j.optInt("tmdbId")
            val year = j.optInt("year")
            val title = j.optString("title").trim()
            if (id <= 0 || year !in 1900..2099 || title.isBlank()) null
            else {
                val original = j.optString("originalTitle").trim()
                MediaMovieMatch(id, title, original, year,
                    j.optString("namingTitle").trim().ifBlank { original.ifBlank { title } },
                    j.optString("namingLocale").ifBlank { "original" })
            }
        } catch (_: Exception) { null }
    }

    fun save(file: ScannedCloudItem, match: DiscoveryTitle,
             namingTitle: String? = null, namingLocale: String = "original") {
        require(file.area == "Media" && !file.folder &&
            file.fid.isNotBlank() && file.size != null)
        require(match.mediaType == "movie" && match.id > 0 &&
            match.title.isNotBlank() && Regex("^(19|20)\\d{2}$").matches(match.year))
        val j = JSONObject().put("fid", file.fid)
            .put("parentFid", file.parentFid).put("path", file.path)
            .put("name", file.name).put("size", file.size)
            .put("tmdbId", match.id).put("title", match.title.take(180))
            .put("originalTitle", match.originalTitle.take(180))
            .put("namingTitle", (namingTitle ?: match.originalTitle.ifBlank { match.title }).take(180))
            .put("namingLocale", namingLocale.take(64))
            .put("year", match.year.toInt()).put("verifiedAt", System.currentTimeMillis())
        check(prefs.edit().putString(key(file.fid), j.toString()).commit()) {
            "TMDB 绑定无法持久保存"
        }
    }


    /**
     * Only after a user-selected TMDB candidate: repair a stale FID/path binding.
     * The old record is journaled locally, never silently discarded.
     */
    fun replaceAfterReview(file: ScannedCloudItem, match: DiscoveryTitle,
                           naming: String, locale: String): Boolean {
        val oldRaw = prefs.getString(key(file.fid), null) ?: return false
        val old = try { JSONObject(oldRaw) } catch (_: Exception) { return false }
        if (old.optString("fid") != file.fid ||
            old.optLong("size", -1) != file.size || file.size == null ||
            match.mediaType != "movie" || match.id <= 0 ||
            match.year.toIntOrNull()?.let { it in 1900..2099 } != true ||
            naming.isBlank() || naming.length > 180) return false
        val updated = JSONObject().put("fid", file.fid)
            .put("name", file.name).put("path", file.path)
            .put("parentFid", file.parentFid).put("size", file.size)
            .put("tmdbId", match.id).put("year", match.year.toInt())
            .put("title", match.title.take(180))
            .put("originalTitle", match.originalTitle.take(180))
            .put("namingTitle", naming).put("namingLocale", locale.take(64))
            .put("verifiedAt", System.currentTimeMillis())
            .put("revisedAfterHumanReview", true)
        val historyKey = "review-history:" + file.fid + ":" + System.currentTimeMillis()
        return prefs.edit().putString(historyKey, oldRaw)
            .putString(key(file.fid), updated.toString()).commit()
    }

    /** The named option was explicitly chosen in the same batch approval.
     * Never replace the TMDB ID, year, FID, file or size. */
    fun chooseNaming(file: ScannedCloudItem, expectedId: Int, expectedYear: Int,
                     title: String, locale: String): Boolean {
        val bound = read(file) ?: return false
        if (bound.tmdbId != expectedId || bound.year != expectedYear ||
            title.isBlank() || title.length > 180 || locale.isBlank() || locale.length > 64 ||
            title.any { it.isISOControl() }) return false
        val json = try { JSONObject(prefs.getString(key(file.fid), null) ?: return false) }
            catch (_: Exception) { return false }
        json.put("namingTitle", title).put("namingLocale", locale)
            .put("namingChosenAt", System.currentTimeMillis())
        return prefs.edit().putString(key(file.fid), json.toString()).commit()
    }

    /** Import an already manually confirmed Library identity after cloud-verified Move. */
    fun importVerifiedPublication(before: ScannedCloudItem,
                                  after: ScannedCloudItem,
                                  match: ConfirmedMovieMatch): Boolean {
        if (before.area != "Library" || after.area != "Media" ||
            before.folder || after.folder ||
            before.fid != after.fid || before.name != after.name ||
            before.size != after.size || after.size == null || match.id <= 0 ||
            match.year.toIntOrNull()?.let { it in 1900..2099 } != true ||
            after.path != after.path.substringBeforeLast('/') + "/" + after.name)
            return false
        val existing = prefs.getString(key(after.fid), null)
        if (existing != null) return read(after)?.let {
            it.tmdbId == match.id && it.year == match.year.toInt()
        } ?: false
        val j = JSONObject().put("fid", after.fid)
            .put("name", after.name).put("parentFid", after.parentFid)
            .put("path", after.path).put("size", after.size)
            .put("tmdbId", match.id).put("title", match.title)
            .put("originalTitle", match.originalTitle)
            .put("year", match.year.toInt()).put("verifiedAt", System.currentTimeMillis())
        return prefs.edit().putString(key(after.fid), j.toString()).commit()
    }

    /** Used only after full cloud GET confirms an unchanged FID and file size. */
    fun migrateVerified(before: ScannedCloudItem, after: ScannedCloudItem,
                        expectedId: Int): Boolean {
        if (before.area != "Media" || after.area != "Media" ||
            before.folder || after.folder || expectedId <= 0 ||
            before.fid != after.fid || before.size != after.size ||
            before.fid.isBlank() || before.size == null) return false
        val raw = prefs.getString(key(before.fid), null) ?: return false
        return try {
            val j = JSONObject(raw)
            if (j.optString("fid") != before.fid ||
                j.optLong("size", -1) != before.size ||
                j.optInt("tmdbId") != expectedId) return false
            val old = j.optString("path") == before.path &&
                j.optString("name") == before.name &&
                j.optString("parentFid") == before.parentFid
            val current = j.optString("path") == after.path &&
                j.optString("name") == after.name &&
                j.optString("parentFid") == after.parentFid
            if (!old && !current) return false
            if (current) return true
            j.put("path", after.path).put("name", after.name)
                .put("parentFid", after.parentFid).put("migratedAt", System.currentTimeMillis())
            prefs.edit().putString(key(before.fid), j.toString()).commit()
        } catch (_: Exception) { false }
    }
}
