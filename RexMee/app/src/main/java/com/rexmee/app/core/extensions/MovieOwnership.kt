package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.ScannedCloudItem

/** Input is a complete parent listing, never the visible page of the browser. */
internal object MovieOwnership {
    val artwork = Regex("""(poster|fanart)\.(jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE)
    private val subtitle = Regex("""(?:\.[a-zA-Z0-9_-]{1,16})*\.(ass|srt|ssa|vtt|sup)""",
        RegexOption.IGNORE_CASE)
    private val identity = Regex("""\{tmdb-(\d+)\}""", RegexOption.IGNORE_CASE)
    data class Bundle(val names: Map<String,String>, val missing: Set<String>,
                      val retained: List<ScannedCloudItem>, val dedicated: Boolean)

    fun classify(video: ScannedCloudItem, siblings: List<ScannedCloudItem>,
                 canonicalName: String, workId: Int, folderName: String,
                 root: Boolean, nfoIds: Map<String,Int>): Bundle {
        require(video in siblings && !video.folder && MediaDirectoryRules.video(video.name))
        require(siblings.all { it.parentFid == video.parentFid && it.area == video.area })
        require(siblings.distinctBy { it.fid }.size == siblings.size && workId > 0)
        val stem = video.name.substringBeforeLast('.')
        val normalized = canonicalName.substringBeforeLast('.')
        val videos = siblings.filter { !it.folder && MediaDirectoryRules.video(it.name) }
        val unique = videos.size == 1 && !root
        fun ids(name: String) = identity.findAll(name).map { it.groupValues[1].toInt() }.toSet()
        require(ids(video.name).all { it == workId }) { "正片身份冲突" }
        val folderIds = if (root) emptySet() else ids(folderName)
        val linked = unique && folderIds == setOf(workId)
        val names = mutableMapOf(video.fid to canonicalName)
        val slots = mutableSetOf("poster","fanart","movie.nfo")
        val nfos = siblings.filter { !it.folder && (it.name.equals("movie.nfo",true) ||
            it.name.equals("$stem.nfo",true)) }
        val nfo = nfos.singleOrNull()
        val verified = nfo != null && nfoIds[nfo.fid] == workId
        if (unique && nfo != null && nfo.fid in nfoIds)
            require(verified) { "源 NFO 与正片身份冲突" }
        val dedicated = unique && folderIds.all { it == workId } &&
            (linked || verified || folderName == stem || ids(video.name) == setOf(workId))
        if (unique && nfo != null && (verified || (linked && nfo.name.equals("movie.nfo",true)))) {
            names[nfo.fid] = "movie.nfo"
            slots.remove("movie.nfo")
        }
        val shared = videos.count { it.name.substringBeforeLast('.').equals(stem,true) } > 1
        for (row in siblings.filterNot { it.folder || it.fid in names }) {
            val match = artwork.matchEntire(row.name)
            if (match != null && dedicated && (linked || verified)) {
                val key = match.groupValues[1].lowercase()
                require(slots.remove(key)) { "同类图片存在多个版本：$key" }
                names[row.fid] = row.name
            } else if (!shared && row.name.startsWith(stem + ".",true) &&
                subtitle.matches(row.name.drop(stem.length))) {
                names[row.fid] = normalized + row.name.drop(stem.length)
            }
        }
        val retained = siblings.filterNot { it.fid in names }
        val exclusive = unique && retained.isEmpty() && folderIds.isEmpty()
        return Bundle(names, slots, retained, dedicated || exclusive)
    }
}
