package com.rexmee.app.core

import java.util.Locale

/** Fixed RexMee destination hierarchy based on Plex/Jellyfin naming conventions.
 * Legacy directories are DISCOVERY SOURCES only, never publish destinations.
 */
enum class MediaCollectionType { MOVIE, SERIES }

object MediaDirectoryRules {
    const val MOVIES = "/Media/Movies"
    const val SHOWS = "/Media/TV Shows"
    fun canonicalRoot(type: MediaCollectionType): String =
        if (type == MediaCollectionType.MOVIE) MOVIES else SHOWS

    private val movieNames = setOf("movies", "movie", "films")
    private val showNames = setOf("tv shows", "tv show", "shows", "series")
    private val filmFolder = Regex(
        "^.+ \\((?:19|20)\\d{2}\\)(?: \\{(?:tmdb-\\d+|imdb-tt\\d+)\\}| \\[imdbid-tt\\d+\\])?$"
    )
    private val seasonName = Regex("^Season (\\d{1,2})$")
    private val episodeMark = Regex("(?i)(?:^|[ ._\\-])S(\\d{1,2})E(\\d{1,3})(?=[ ._\\-]|$)")
    private val videoTypes = setOf("mkv", "mp4", "avi", "mov", "m4v",
        "webm", "wmv", "m2ts", "mts", "ts", "mpg", "mpeg")

    fun segments(path: String): List<String> =
        path.split('/').filter { it.isNotBlank() }

    /** Canonical target is exact, never inferred from the user's existing tree. */
    fun collectionRoot(path: String, type: MediaCollectionType): Boolean =
        path == canonicalRoot(type)

    /** Read-only legacy classification for finding content that must be migrated. */
    fun legacyCollectionRoot(path: String, type: MediaCollectionType): Boolean {
        val nodes = segments(path)
        if (nodes.firstOrNull() != "Media") return false
        val container = when (nodes.size) {
            2 -> nodes[1]
            3 -> if (nodes[1].equals("Videos", true)) nodes[2] else return false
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

    fun parentPath(path: String): String = path.substringBeforeLast('/', "")

    fun inCollectionWorkFolder(folderPath: String, type: MediaCollectionType): Boolean =
        collectionRoot(parentPath(folderPath), type)

    fun legacyWorkFolder(folderPath: String, type: MediaCollectionType): Boolean =
        legacyCollectionRoot(parentPath(folderPath), type)

    fun movieFolderName(name: String): Boolean =
        name.length in 8..190 && name.none { it.isISOControl() } &&
            name.none { it in "<>:\"/\\|?*" } &&
            filmFolder.matches(name)

    fun movieWorkFolder(path: String): Boolean =
        inCollectionWorkFolder(path, MediaCollectionType.MOVIE) &&
            movieFolderName(segments(path).last())

    fun seriesWorkFolder(path: String): Boolean =
        inCollectionWorkFolder(path, MediaCollectionType.SERIES)

    fun season(folderPath: String): Int? {
        val value = segments(folderPath).lastOrNull() ?: return null
        if (value == "Specials") return 0
        val match = seasonName.matchEntire(value) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun video(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in videoTypes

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
        return listOf(" - ", ".", "_", " [", " {").any { stem.startsWith(folder + it) }
    }
}
