package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.AutoMovieSearchHints
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem

/** Input is a complete parent listing, never the visible page of the browser. */
internal class MovieOwnership(private val rules: WorkBusinessPolicy.Ownership,
                              private val categories: Set<String>, val directory: DirectoryPolicy) {
    val recognition get() = rules.recognition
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
                    "parsedTitle" -> false // Requires two parsed inputs, see related().
                    else -> error("不支持的作品目录证据")
                }
            }

    fun ids(name: String) = rules.identity.findAll(name).map { it.groupValues.drop(1).single(String::isNotEmpty).toInt() }.toSet()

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
        val id = tag.groupValues.drop(1).single(String::isNotEmpty).toIntOrNull() ?: return null
        val label = folder.removeRange(tag.range).trim().substringBeforeLast(" (").trim()
        if (id <= 0 || label.isEmpty() || label.lowercase() in categories ||
            rules.excludedTitle.containsMatchIn(label) || '{' in label || '}' in label) return null
        return id.takeIf { ids(video) == setOf(id) }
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

    /** Exact current canonical identity is sufficient for a move-only action.
     * No alternate names, fuzzy guesses, or file-content reads are involved. */
    fun canonicalIdentity(file: ScannedCloudItem, parent: ScannedCloudItem?, id: Int): Pair<String,Int>? {
        fun parse(value: String): Pair<String,Int>? {
            val (title,date,number) = rules.canonical.matchEntire(value)?.destructured ?: return null
            val year = date.toIntOrNull()?.takeIf { it in 1900..2099 } ?: return null
            if (number.toIntOrNull() != id || com.rexmee.app.core.MediaScrapeNaming.safeTitle(title) != title) return null
            return title to year
        }
        if (parent != null && parent.fid == file.parentFid && movieVideoMatchesFolder(file.name,parent.name)) {
            parse(parent.name)?.let { return it }
        }
        val stem = file.name.substringBeforeLast('.')
        return (listOf(stem) + rules.videoFolderSeparators.flatMap { separator ->
            Regex(Regex.escape(separator)).findAll(stem).map { stem.substring(0,it.range.first) }.toList()
        }).mapNotNull(::parse).distinct().singleOrNull()
    }

    fun searchParent(area: ScannedArea, file: ScannedCloudItem): ScannedCloudItem? {
        if (!area.complete || file !in area.entries || file.parentFid == area.rootFid) return null
        val parent = area.entries.singleOrNull {
            it.folder && it.fid == file.parentFid && it.area == file.area && it.path + "/" + file.name == file.path
        } ?: return null
        if (parent.name.lowercase() in categories || rules.excludedTitle.containsMatchIn(parent.name) ||
            !area.recursive && parent.path !in area.listedPaths) return null
        return parent.takeIf {
            area.entries.singleOrNull { row -> row.parentFid == parent.fid && !row.folder &&
                video(row.name) && !recognition.excluded.containsMatchIn(row.name) } == file
        }
    }

    fun related(parent: String, file: ScannedCloudItem, parsed: AutoMovieSearchHints?,
                context: AutoMovieSearchHints): Boolean {
        if (parsed != null && parsed.year != 0 && context.year != 0 && parsed.year != context.year) return false
        return titleEvidence(parent,file.name.substringBeforeLast('.')) ||
            "parsedTitle" in rules.titleEvidence && parsed != null && recognition.related(parsed,context)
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
        if (row.folder || row.fid == video.fid || row.area != video.area || row.parentFid != video.parentFid)
            return null
        return directory.subtitleExtension(row.name)?.let { ".$it" }
    }

    /** Naming only. Preserve an existing signed, structured tail verbatim.
     * Never search arbitrary source text for language or episode clues. */
    fun subtitleTail(video: ScannedCloudItem, row: ScannedCloudItem): String {
        val extension = requireNotNull(subtitleSuffix(video,row))
        val stem = video.name.substringBeforeLast('.')
        val tail = row.name.drop(stem.length)
        return if (row.name.startsWith(stem,true) && rules.subtitle.matches(tail))
            tail.substringBeforeLast('.') + extension else extension
    }

    data class Bundle(val names: Map<String,String>, val missing: Set<String>,
                      val retained: List<ScannedCloudItem>, val dedicated: Boolean)

    fun classify(video: ScannedCloudItem, siblings: List<ScannedCloudItem>,
                 canonicalName: String, workId: Int, folderName: String,
                 root: Boolean, excludedIds: Set<String> = emptySet(),
                 selectedDedicated: Boolean? = null, approvedSubtitles: Set<String> = emptySet()): Bundle {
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
            } else if ((videos.size == 1 || row.fid in approvedSubtitles) && subtitleSuffix(video,row) != null) {
                names[row.fid] = normalized + subtitleTail(video,row)
            }
        }
        val retained = siblings.filterNot { it.fid in names }
        val exclusive = rules.exclusiveWithoutId && unique && retained.isEmpty() && folderIds.isEmpty()
        return Bundle(names, slots, retained, dedicated || exclusive)
    }
}
