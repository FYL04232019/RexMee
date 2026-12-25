package com.rexmee.app.core

data class MovieIdentity(val title: String, val year: Int)
data class EpisodeIdentity(val title: String, val season: Int, val episode: Int)

/** Preview-only naming. Does not rename or delete remote files. */
object MediaNaming {
    // Plex/Jellyfin Title (Year) and legacy Title.Year are both previewable.
    private val movie = Regex("^(.+?)[ ._\\-]+(?:\\((19\\d{2}|20\\d{2})\\)|(19\\d{2}|20\\d{2}))(?=[ ._\\-]|$)")
    private val episode = Regex("^(.+?)[ ._\\-]+[sS](\\d{1,2})[eE](\\d{1,3})(?=[ ._\\-]|$)")
    fun movieIdentity(filename: String): MovieIdentity? {
        val match = movie.find(filename) ?: return null
        val title = tidy(match.groupValues[1])
        if (title.isBlank()) return null
        val year = match.groupValues[2].ifBlank { match.groupValues[3] }.toInt()
        return MovieIdentity(title, year)
    }
    fun episodeIdentity(filename: String): EpisodeIdentity? {
        val match = episode.find(filename) ?: return null
        val title = tidy(match.groupValues[1])
        if (title.isBlank()) return null
        return EpisodeIdentity(title, match.groupValues[2].toInt(), match.groupValues[3].toInt())
    }
    fun safeComponent(title: String): String = tidy(title)
        .replace(Regex("[\\x00-\\x1f<>:\"/\\\\|?*]"), "_")
        .trim().trimEnd('.', ' ').take(150)
    fun movieFolder(movie: MovieIdentity): String = "${safeComponent(movie.title)} (${movie.year})"
    fun episodeBase(ep: EpisodeIdentity): String =
        "${safeComponent(ep.title)} S${ep.season.toString().padStart(2,'0')}E${ep.episode.toString().padStart(2,'0')}"
    private fun tidy(s: String): String = s.replace(Regex("[._]+"), " ").replace(Regex("\\s+"), " ").trim(' ', '-', '.')
}
