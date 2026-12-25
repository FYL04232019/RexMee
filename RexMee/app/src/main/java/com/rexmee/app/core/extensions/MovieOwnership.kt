package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem

/** Input is a complete parent listing, never the visible page of the browser. */
internal class MovieOwnership(private val rules: WorkBusinessPolicy.Ownership,
                              private val categories: Set<String>, val directory: DirectoryPolicy) {
    val artwork get() = rules.artwork
    val canonicalReview get() = rules.reviewIdentity
    val fallbackSearchExtension get() = rules.fallbackSearchExtension
    fun video(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in rules.videoExtensions
    fun movieVideoMatchesFolder(filename: String, folder: String): Boolean {
        if (!this.video(filename)) return false
        val stem = filename.substringBeforeLast('.')
        return stem == folder || rules.videoFolderSeparators.any { stem.startsWith(folder + it) }
    }
    private fun titleEvidence(folder: String, stem: String): Boolean =
        folder.isNotBlank() && folder.lowercase() !in categories &&
            !rules.excludedTitle.containsMatchIn(folder) && rules.titleEvidence.any { mode ->
                when (mode) {
                    "exact" -> folder.equals(stem,true)
                    "bracket" -> stem.contains("[$folder]",true)
                    "yearPrefix" -> stem.startsWith("$folder (",true)
                    else -> error("不支持的作品目录证据")
                }
            }

    fun ids(name: String) = rules.identity.findAll(name).map { it.groupValues[1].toInt() }.toSet()

    /** One authority for filename and unique non-root parent identity evidence. */
    fun resolveId(area: ScannedArea, file: ScannedCloudItem, folderName: String?, root: Boolean,
                  videoName: (String) -> Boolean = this::video): Int? {
        require(area.complete && file in area.entries)
        val hints = ids(file.name).toMutableSet()
        if (!root && area.entries.count { it.parentFid == file.parentFid && !it.folder && videoName(it.name) } == 1)
            hints.addAll(ids(requireNotNull(folderName)))
        require(hints.size <= 1) { "源文件与作品夹身份不一致" }
        require(hints.all { it > 0 }) { "无效作品 ID" }
        return hints.singleOrNull()
    }

    private fun linkedId(folder: String, video: String): Int? {
        val tag = rules.identity.findAll(folder).singleOrNull() ?: return null
        val id = tag.groupValues[1].toIntOrNull() ?: return null
        val label = folder.removeRange(tag.range).trim().substringBeforeLast(" (").trim()
        if (id <= 0 || label.isEmpty() || label.lowercase() in categories ||
            rules.excludedTitle.containsMatchIn(label) || '{' in label || '}' in label) return null
        return id.takeIf { rules.identity.findAll(video).singleOrNull()?.groupValues?.get(1) == id.toString() }
    }

    private fun dedicated(video: ScannedCloudItem, folder: String, unique: Boolean): Boolean {
        if (!unique) return false
        if (video.area == rules.linkedIdArea && folder.contains("{tmdb-",true))
            return linkedId(folder,video.name) != null
        return titleEvidence(folder,video.name.substringBeforeLast('.'))
    }

    fun mediaFolder(area: ScannedArea, video: ScannedCloudItem): String? {
        if (!area.complete || area.name != rules.linkedIdArea || video.area != area.name ||
            video.parentFid == area.rootFid || video.folder || video !in area.entries) return null
        val parent = area.entries.singleOrNull {
            it.folder && it.area == video.area && it.fid == video.parentFid
        } ?: return null
        val unique = area.entries.count { it.area == video.area && !it.folder &&
            it.parentFid == video.parentFid && this.video(it.name) } == 1
        return parent.name.takeIf { dedicated(video,it,unique) }
    }

    /** Library companion candidates use the same dedicated-folder evidence as the
     * signed movie work plan, after the user has selected the movie identity. */
    fun libraryDedicated(area: ScannedArea, video: ScannedCloudItem, workId: Int): Boolean {
        if (!area.complete || area.name !in rules.allowParentIdAreas || video.area != area.name ||
            video.parentFid == area.rootFid || video !in area.entries) return false
        val parent = area.entries.singleOrNull { it.folder && it.fid == video.parentFid } ?: return false
        if (parent.parentFid == area.rootFid && parent.name.lowercase() in categories) return false
        val unique = area.entries.count { it.parentFid == video.parentFid && !it.folder &&
            this.video(it.name) } == 1
        return dedicated(video,parent.name,unique) || (unique && ids(parent.name) == setOf(workId))
    }

    fun existingTitle(area: ScannedArea, video: ScannedCloudItem, id: Int, year: Int): String? {
        val folder = mediaFolder(area,video) ?: return null
        val (title, date, number) = rules.canonical.matchEntire(folder)?.destructured ?: return null
        if (date != year.toString() || number != id.toString() ||
            !movieVideoMatchesFolder(video.name,folder) ||
            !rules.originalTitleRequired.containsMatchIn(title) || rules.originalTitleExcluded.containsMatchIn(title) ||
            com.rexmee.app.core.MediaScrapeNaming.safeTitle(title) != title) return null
        return title
    }

    fun workTitle(area: ScannedArea, video: ScannedCloudItem,
                  videoName: (String) -> Boolean = this::video): String? {
        val parent = area.entries.singleOrNull { it.folder && it.fid == video.parentFid } ?: return null
        if (area.entries.count { it.parentFid == video.parentFid && !it.folder &&
                videoName(it.name) } != 1) return null
        return parent.name.takeIf { titleEvidence(it,video.name.substringBeforeLast('.')) }
    }

    fun ownedNfo(video: ScannedCloudItem, rows: List<ScannedCloudItem>,
                 dedicated: Boolean, sharedStem: Boolean): ScannedCloudItem? {
        val name = video.name.substringBeforeLast('.') + ".nfo"
        val candidate = rows.singleOrNull { !it.folder && it.area == video.area &&
            it.parentFid == video.parentFid && (it.name.equals(rules.nfoName,true) ||
                it.name.equals(name,true)) } ?: return null
        return candidate.takeIf {
            if (it.name.equals(rules.nfoName,true)) dedicated else !sharedStem
        }
    }

    fun subtitleSuffix(video: ScannedCloudItem, row: ScannedCloudItem): String? {
        val stem = video.name.substringBeforeLast('.')
        if (row.folder || row.area != video.area || row.parentFid != video.parentFid ||
            !row.name.startsWith("$stem.",true)) return null
        return row.name.drop(stem.length).takeIf { rules.subtitle.matches(it) }
    }

    data class Bundle(val names: Map<String,String>, val missing: Set<String>,
                      val retained: List<ScannedCloudItem>, val dedicated: Boolean)

    fun classify(video: ScannedCloudItem, siblings: List<ScannedCloudItem>,
                 canonicalName: String, workId: Int, folderName: String,
                 root: Boolean, excludedIds: Set<String> = emptySet(),
                 selectedDedicated: Boolean? = null): Bundle {
        require(video in siblings && !video.folder && this.video(video.name))
        require(siblings.all { it.parentFid == video.parentFid && it.area == video.area })
        require(siblings.distinctBy { it.fid }.size == siblings.size && workId > 0)
        val stem = video.name.substringBeforeLast('.')
        val normalized = canonicalName.substringBeforeLast('.')
        val videos = siblings.filter { !it.folder && this.video(it.name) }
        val unique = videos.size == 1 && !root
        require(ids(video.name).all { it == workId }) { "正片身份冲突" }
        val folderIds = if (root) emptySet() else ids(folderName)
        val linked = unique && folderIds == setOf(workId)
        val names = mutableMapOf(video.fid to canonicalName)
        val slots = (rules.artworkKeys + rules.nfoName).toMutableSet()
        require(!unique || folderIds.all { it == workId }) { "作品夹身份冲突" }
        val dedicated = selectedDedicated ?: (dedicated(video,folderName,unique) || (video.area in rules.allowParentIdAreas && linked))
        val shared = videos.count { it.name.substringBeforeLast('.').equals(stem,true) } > 1
        if (selectedDedicated == true) require(siblings.count {
            !it.folder && (it.name.equals(rules.nfoName,true) || it.name.equals(stem + ".nfo",true))
        } <= 1) { "作品 NFO 存在归属冲突" }
        val nfo = ownedNfo(video,siblings,dedicated,shared)
        if (nfo != null && nfo.fid !in excludedIds) {
            names[nfo.fid] = rules.nfoName
            slots.remove(rules.nfoName)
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
        val exclusive = rules.exclusiveWithoutId && unique && retained.isEmpty() && folderIds.isEmpty()
        return Bundle(names, slots, retained, dedicated || exclusive)
    }
}
