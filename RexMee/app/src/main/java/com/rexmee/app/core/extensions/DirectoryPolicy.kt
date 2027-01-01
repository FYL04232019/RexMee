package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/** Interpreter of the verified organizer directory/audit/write configuration. */
internal class DirectoryPolicy private constructor(
    private val work: WorkPlanPolicy,
    private val ownership: WorkBusinessPolicy.Ownership,
    private val movieNames: Set<String>,
    private val showNames: Set<String>,
    private val legacyIntermediate: String,
    private val filmFolder: Regex,
    private val folderMin: Int,
    private val folderMax: Int,
    private val seasonName: Regex,
    private val specialsName: String,
    private val episodeMark: Regex,
    private val episodeIdentityMark: Regex,
    private val auditMovieMark: Regex,
    val seriesIdentity: Regex,
    val seriesNfo: String,
    val seriesCompanion: Regex,
    val seriesTitleSeparators: List<String>,
    val auditExtras: Set<String>,
    val auditMaxFindings: Int,
    val auditLegacyDepth: Int,
    val assetWriteNames: Set<String>,
    val replacementKinds: Set<String>,
    val replacementExtensions: Set<String>
) {
    val movieRoot = requireNotNull(work.destinationPath(WorkTransfer.Action.PUBLISH))
    val seriesRoot = requireNotNull(work.destinationPath(WorkTransfer.Action.PUBLISH,true))
    fun canonicalRoot(type: MediaCollectionType) = if (type == MediaCollectionType.MOVIE) movieRoot else seriesRoot
    fun filenameEpisode(name: String): Boolean = episodeIdentityMark.find(name)?.groupValues?.get(1)
        ?.replace(Regex("[._]+"), " ")?.replace(Regex("\\s+"), " ")?.trim(' ', '-', '.')?.isNotBlank() == true
    fun replacementName(name: String): Boolean =
        name.substringBefore('.', "").lowercase(Locale.ROOT) in replacementKinds &&
            name.substringAfterLast('.').lowercase(Locale.ROOT) in replacementExtensions
    fun canWriteName(name: String) = name in assetWriteNames

    /** Audit proposal only, never an executable name. */
    fun auditMovieFolder(filename: String): String? {
        val match = auditMovieMark.find(filename) ?: return null
        val title = match.groupValues[1].replace(Regex("[._]+"), " ")
            .replace(Regex("\\s+"), " ").trim(' ', '-', '.')
        if (title.isBlank()) return null
        val year = match.groupValues[2].ifBlank { match.groupValues[3] }.toInt()
        val safe = title.replace(Regex("[\\x00-\\x1f<>:\"/\\\\|?*]"), "_").trim().trimEnd('.', ' ').take(150)
        return "$safe ($year)".takeIf(::movieFolderName)
    }
    fun segments(path: String) = MediaDirectoryRules.segments(path)

    /** Canonical target is exact, never inferred from the user's existing tree. */
    fun collectionRoot(path: String, type: MediaCollectionType): Boolean =
        path == canonicalRoot(type)

    /** Read-only legacy classification for finding content that must be migrated. */
    fun legacyCollectionRoot(path: String, type: MediaCollectionType): Boolean {
        val nodes = segments(path)
        if (nodes.firstOrNull() != "Media") return false
        val container = when (nodes.size) {
            2 -> nodes[1]
            3 -> if (nodes[1].equals(legacyIntermediate, true)) nodes[2] else return false
            else -> return false
        }.lowercase(Locale.ROOT)
        return container in if (type == MediaCollectionType.MOVIE) movieNames else showNames
    }

    fun collectionRoots(area: ScannedArea, type: MediaCollectionType): List<ScannedCloudItem> =
        if (!area.complete || area.name != "Media") emptyList()
        else area.entries.filter {
            it.area == "Media" && it.folder && collectionRoot(it.path, type)
        }

    fun legacyRoots(area: ScannedArea, type: MediaCollectionType): List<ScannedCloudItem> =
        if (!area.complete || area.name != "Media") emptyList()
        else area.entries.filter {
            it.area == "Media" && it.folder &&
                legacyCollectionRoot(it.path, type) && !collectionRoot(it.path, type)
        }

    fun parentPath(path: String) = MediaDirectoryRules.parentPath(path)

    fun inCollectionWorkFolder(folderPath: String, type: MediaCollectionType): Boolean =
        collectionRoot(parentPath(folderPath), type)

    fun legacyWorkFolder(folderPath: String, type: MediaCollectionType): Boolean =
        legacyCollectionRoot(parentPath(folderPath), type)

    fun movieFolderName(name: String): Boolean =
        name.length in folderMin..folderMax && name.none { it.isISOControl() } &&
            name.none { it in "<>:\"/\\|?*" } &&
            filmFolder.matches(name)

    fun movieWorkFolder(path: String): Boolean =
        inCollectionWorkFolder(path, MediaCollectionType.MOVIE) &&
            movieFolderName(segments(path).last())

    fun seriesWorkFolder(path: String): Boolean =
        inCollectionWorkFolder(path, MediaCollectionType.SERIES)

    fun season(folderPath: String): Int? {
        val value = segments(folderPath).lastOrNull() ?: return null
        if (value == specialsName) return 0
        val match = seasonName.matchEntire(value) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    /** Only the final extension reaches the authorized file type rule. */
    fun subtitleExtension(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext.takeIf { it.isNotEmpty() && ownership.subtitle.matches(".$it") }
    }

    fun video(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in ownership.videoExtensions

    fun episode(name: String): Pair<Int, Int>? {
        val match = episodeMark.find(name) ?: return null
        val season = match.groupValues[1].toIntOrNull() ?: return null
        val ep = match.groupValues[2].toIntOrNull() ?: return null
        return season to ep
    }

    fun movieVideoMatchesFolder(filename: String, folder: String): Boolean {
        if (!video(filename)) return false
        val stem = filename.substringBeforeLast('.')
        // Plex/Jellyfin: exact prefix then optional edition/version/source suffix.
        if (stem == folder) return true
        return ownership.videoFolderSeparators.any { stem.startsWith(folder + it) }
    }

    companion object {
        const val OPERATION = "directoryPolicy"
        fun parse(o: JSONObject, work: WorkPlanPolicy, ownership: WorkBusinessPolicy.Ownership): DirectoryPolicy {
            val keys = setOf("schemaVersion","legacyMovieNames","legacySeriesNames","legacyIntermediate","movieFolderPattern",
                "folderMin","folderMax","seasonPattern","specialsName","episodePattern","episodeIdentityPattern",
                "auditMoviePattern","seriesIdentityPattern","seriesNfo","seriesCompanionPattern","seriesTitleSeparators",
                "auditExtras","auditMaxFindings","auditLegacyDepth","assetWriteNames","replacementKinds","replacementExtensions")
            require(o.get("schemaVersion") == 1 && o.keys().asSequence().toSet() == keys) { "目录业务规则字段不受支持" }
            fun text(key: String) = o.getString(key).also { require(o.get(key) is String && it.length in 1..512) }
            fun rx(key: String) = Regex(text(key))
            fun strings(key:String): List<String> {
                val a=o.getJSONArray(key)
                return (0 until a.length()).map { require(a.get(it) is String); a.getString(it) }
                    .also { require(it.size in 1..48 && it.distinct().size == it.size && it.all { v -> v.length in 1..160 && v.none(Char::isISOControl) }) }
            }
            fun names(key:String) = strings(key).toSet().also { require(it.all { v -> '/' !in v && '\\' !in v && v != "." && v != ".." }) }
            fun int(key:String,max:Int) = o.getInt(key).also { require(o.get(key) is Int && it in 1..max) }
            val min=int("folderMin",240); val max=int("folderMax",240)
            require(min <= max)
            return DirectoryPolicy(work,ownership,names("legacyMovieNames"),names("legacySeriesNames"),
                text("legacyIntermediate"),rx("movieFolderPattern"),min,max,rx("seasonPattern"),text("specialsName"),
                rx("episodePattern"),rx("episodeIdentityPattern"),rx("auditMoviePattern"),rx("seriesIdentityPattern"),
                text("seriesNfo"),rx("seriesCompanionPattern"),strings("seriesTitleSeparators"),names("auditExtras"),
                int("auditMaxFindings",1000),int("auditLegacyDepth",64),names("assetWriteNames"),
                names("replacementKinds"),names("replacementExtensions"))
        }
    }
}
