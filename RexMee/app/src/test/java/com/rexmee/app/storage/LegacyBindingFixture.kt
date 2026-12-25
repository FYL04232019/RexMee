package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.ScannedCloudItem
import org.json.JSONObject

/** Device-local metadata binding; not a publication grant. */
internal data class ConfirmedMovieMatch(
    val id: Int, val title: String, val year: String, val originalTitle: String = ""
)

internal class LibraryMovieBindingStore(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee.library.movie-match.v1", Context.MODE_PRIVATE)
    private fun key(file: ScannedCloudItem) = "movie:" + file.fid

    fun read(file: ScannedCloudItem): ConfirmedMovieMatch? {
        if (file.area != "Library" || file.folder || file.fid.isBlank()) return null
        val raw = prefs.getString(key(file), null) ?: return null
        return try {
            val obj = JSONObject(raw)
            if (obj.optString("fid") != file.fid ||
                obj.optString("parentFid") != file.parentFid ||
                obj.optString("path") != file.path ||
                obj.optString("name") != file.name ||
                !obj.has("size") ||
                (if (obj.isNull("size")) null else obj.getLong("size")) != file.size
            ) return null
            val id = obj.getInt("tmdbId")
            val title = obj.getString("title").trim()
            val year = obj.getString("year")
            if (id <= 0 || title.isBlank() || !Regex("^(19|20)\\d{2}$").matches(year)) null
            else ConfirmedMovieMatch(id, title, year, obj.optString("originalTitle").take(180))
        } catch (_: Exception) { null }
    }

    fun save(file: ScannedCloudItem, title: DiscoveryTitle) {
        require(file.area == "Library" && !file.folder && file.fid.isNotBlank())
        require(title.mediaType == "movie" && title.id > 0 && title.title.isNotBlank())
        require(Regex("^(19|20)\\d{2}$").matches(title.year)) { "TMDB 年份缺失" }
        val obj = JSONObject()
            .put("fid", file.fid).put("parentFid", file.parentFid)
            .put("path", file.path).put("name", file.name)
            .put("size", file.size ?: JSONObject.NULL)
            .put("tmdbId", title.id).put("title", title.title.take(180))
            .put("year", title.year)
            .put("originalTitle", title.originalTitle.take(180))
        check(prefs.edit().putString(key(file), obj.toString()).commit()) {
            "电影绑定本机保存失败"
        }
    }

    /**
     * Called only after a fresh cloud GET verified the same FID, same file size and
     * new exact Library path. Idempotent if the first metadata write succeeded
     * but the enclosing pending ticket could not be cleared after a crash.
     */
    fun migrateVerifiedRename(before: ScannedCloudItem, newName: String,
                              expectedTmdbId: Int): Boolean {
        if (before.area != "Library" || before.folder ||
            before.name == newName || expectedTmdbId <= 0 ||
            newName.isBlank() || newName.contains('/')) return false
        val raw = prefs.getString(key(before), null) ?: return false
        return try {
            val obj = JSONObject(raw)
            if (obj.optString("fid") != before.fid ||
                obj.optString("parentFid") != before.parentFid ||
                !obj.has("size") ||
                (if (obj.isNull("size")) null else obj.getLong("size")) != before.size ||
                obj.optInt("tmdbId") != expectedTmdbId) return false
            val newPath = before.path.substringBeforeLast('/') + "/" + newName
            val original = obj.optString("path") == before.path &&
                obj.optString("name") == before.name
            val migrated = obj.optString("path") == newPath &&
                obj.optString("name") == newName
            if (!original && !migrated) return false
            if (migrated) return true
            obj.put("path", newPath).put("name", newName)
                .put("renamedAt", System.currentTimeMillis())
            prefs.edit().putString(key(before), obj.toString()).commit()
        } catch (_: Exception) { false }
    }

    fun clear(file: ScannedCloudItem) {
        check(prefs.edit().remove(key(file)).commit()) { "解除电影绑定失败" }
    }
}
