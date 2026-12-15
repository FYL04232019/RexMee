package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem

/** Input is a complete parent listing, never the visible page of the browser. */
internal object MovieOwnership {
    val artwork = Regex("""(poster|fanart)\.(jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE)
    private val subtitle = Regex("""(?:\.(?:[a-z]{2,3}(?:[-_](?:hans|hant|cn|tw|us|gb))?|forced|sdh|default|简体|繁体|双语))*\.(ass|srt|ssa|vtt|sup)""",
        RegexOption.IGNORE_CASE)
    private val identity = Regex("""\{tmdb-(\d+)\}""", RegexOption.IGNORE_CASE)
    private val excluded = Regex("(?i)合集|系列|电影|分类|广告|招募|collection|anthology|pack|^media$|^library$")
    private fun titleEvidence(folder: String, stem: String): Boolean =
        folder.isNotBlank() && folder.lowercase() !in workCategoryNames &&
            !excluded.containsMatchIn(folder) && (folder.equals(stem,true) ||
                stem.contains("[$folder]",true) || stem.startsWith("$folder (",true))

    fun ids(name: String) = identity.findAll(name).map { it.groupValues[1].toInt() }.toSet()

    fun workTitle(area: ScannedArea, video: ScannedCloudItem): String? {
        val parent = area.entries.singleOrNull { it.folder && it.fid == video.parentFid } ?: return null
        if (area.entries.count { it.parentFid == video.parentFid && !it.folder &&
                MediaDirectoryRules.video(it.name) } != 1) return null
        return parent.name.takeIf { titleEvidence(it,video.name.substringBeforeLast('.')) }
    }

    fun ownedNfo(video: ScannedCloudItem, rows: List<ScannedCloudItem>,
                 dedicated: Boolean, sharedStem: Boolean): ScannedCloudItem? {
        val name = video.name.substringBeforeLast('.') + ".nfo"
        val candidate = rows.singleOrNull { !it.folder && it.area == video.area &&
            it.parentFid == video.parentFid && (it.name.equals("movie.nfo",true) ||
                it.name.equals(name,true)) } ?: return null
        return candidate.takeIf {
            if (it.name.equals("movie.nfo",true)) dedicated else !sharedStem
        }
    }

    fun subtitleSuffix(video: ScannedCloudItem, row: ScannedCloudItem): String? {
        val stem = video.name.substringBeforeLast('.')
        if (row.folder || row.area != video.area || row.parentFid != video.parentFid ||
            !row.name.startsWith("$stem.",true)) return null
        return row.name.drop(stem.length).takeIf { subtitle.matches(it) }
    }

    data class Bundle(val names: Map<String,String>, val missing: Set<String>,
                      val retained: List<ScannedCloudItem>, val dedicated: Boolean)

    fun classify(video: ScannedCloudItem, siblings: List<ScannedCloudItem>,
                 canonicalName: String, workId: Int, folderName: String,
                 root: Boolean, excludedIds: Set<String> = emptySet()): Bundle {
        require(video in siblings && !video.folder && MediaDirectoryRules.video(video.name))
        require(siblings.all { it.parentFid == video.parentFid && it.area == video.area })
        require(siblings.distinctBy { it.fid }.size == siblings.size && workId > 0)
        val stem = video.name.substringBeforeLast('.')
        val normalized = canonicalName.substringBeforeLast('.')
        val videos = siblings.filter { !it.folder && MediaDirectoryRules.video(it.name) }
        val unique = videos.size == 1 && !root
        require(ids(video.name).all { it == workId }) { "正片身份冲突" }
        val folderIds = if (root) emptySet() else ids(folderName)
        val linked = unique && folderIds == setOf(workId)
        val names = mutableMapOf(video.fid to canonicalName)
        val slots = mutableSetOf("poster","fanart","movie.nfo")
        require(!unique || folderIds.all { it == workId }) { "作品夹身份冲突" }
        val dedicated = unique && (linked || titleEvidence(folderName,stem))
        val shared = videos.count { it.name.substringBeforeLast('.').equals(stem,true) } > 1
        val nfo = ownedNfo(video,siblings,dedicated,shared)
        if (nfo != null && nfo.fid !in excludedIds) {
            names[nfo.fid] = "movie.nfo"
            slots.remove("movie.nfo")
        }
        for (row in siblings.filterNot { it.folder || it.fid in names || it.fid in excludedIds }) {
            val match = artwork.matchEntire(row.name)
            if (match != null && dedicated) {
                val key = match.groupValues[1].lowercase()
                require(slots.remove(key)) { "同类图片存在多个版本：$key" }
                names[row.fid] = row.name
            } else if (!shared) {
                subtitleSuffix(video,row)?.let { names[row.fid] = normalized + it }
            }
        }
        val retained = siblings.filterNot { it.fid in names }
        val exclusive = unique && retained.isEmpty() && folderIds.isEmpty()
        return Bundle(names, slots, retained, dedicated || exclusive)
    }
}
