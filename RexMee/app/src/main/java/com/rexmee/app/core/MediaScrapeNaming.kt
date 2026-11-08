package com.rexmee.app.core

import java.util.Locale

/** Read-only naming contract, not a permission to Move, Rename or create files. */
data class ScrapeReadyMovieName(
    val folder: String, val filename: String,
    val versionLabel: String?, val metadataId: Int, val originalFilename: String
)

object MediaScrapeNaming {
    private val yearToken = Regex("(?:\\((?:19|20)\\d{2}\\)|(?:19|20)\\d{2})(?=[ ._\\-]|$)")
    private val idPattern = Regex("\\{tmdb-(\\d+)\\}|\\[tmdbid-(\\d+)\\]", RegexOption.IGNORE_CASE)
    private val parts = Regex("(?i)(?:^|[ ._\\-])(?:cd|dvd|disk|disc|part|pt)[1-9](?=$|[ ._\\-])")
    private val extras = Regex("(?i)(?:^|[ ._\\-])(?:trailer|sample|featurette|behindthescenes|deletedscene)(?=$|[ ._\\-])")
    private val editions = Regex("(?i)(?:^|[ ._\\-])(?:director'?s[ ._-]*cut|extended[ ._-]*(?:cut|edition)|final[ ._-]*cut|theatrical[ ._-]*(?:cut|edition)|unrated)(?=$|[ ._\\-])")
    private val invalid = Regex("[\\x00-\\x1f<>:\"/\\\\|?*]")
    private val video = setOf("mkv", "mp4", "avi", "mov", "m4v",
        "webm", "wmv", "m2ts", "mts", "ts", "mpg", "mpeg")

    /** Unicode title is allowed. Reserved filesystem characters get stable replacements. */
    fun safeTitle(raw: String): String {
        val title = raw.trim().replace(':', '－')
            .replace(invalid, "_").replace(Regex("\\s+"), " ")
            .trim(' ', '.').take(126).trimEnd(' ', '.')
        require(title.isNotBlank() && title != "." && title != ".." &&
            title.none { it.isISOControl() } && title.none { it == '/' || it == '\\' }) {
            "TMDB 标题不适合用作文件夹名称"
        }
        return title
    }

    /**
     * M6-85: a confirmed TMDB work identity is authoritative for the folder and year.
     * An unstructured source filename is NEVER a reason to drop the matched movie.
     * Preserve only recognizable release/part/edition tokens; keep originalFilename for audit.
     */
    fun propose(sourceName: String, tmdbTitle: String,
                year: Int, tmdbId: Int): ScrapeReadyMovieName {
        require(year in 1900..2099 && tmdbId > 0) { "缺少已经确认的 TMDB 作品身份" }
        val ext = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext in video) { "当前文件不是受支持的视频格式" }
        val title = safeTitle(tmdbTitle)
        val folder = title + " (" + year + ") {tmdb-" + tmdbId + "}"
        require(folder.length <= 190) { "作品名称超过网盘允许长度，请人工选择短标题" }
        val raw = sourceName.substringBeforeLast('.', sourceName)
        // Old names may have a different year or embedded database ID.
        // The separately reviewed TMDB choice, not the source string, owns both.
        val withoutId = idPattern.replace(raw, "").trim()
        val found = yearToken.find(withoutId)
        val sourceTail = when {
            withoutId.startsWith(folder + " - ", true) ->
                withoutId.substring(folder.length + 3)
            found != null -> withoutId.substring(found.range.last + 1)
            else -> withoutId
        }
        // Extract objectively recognizable tags instead of copying a broken filename.
        val tags = LinkedHashSet<String>()
        val quality = Regex("(?i)(?:^|[^a-z0-9])(4320p|2160p|1080p|720p|480p|8k|4k|uhd|remux|bluray|blu-ray|bdrip|brrip|web[- .]?dl|webrip|hdtv|dvdrip|hdr10\\+?|hdr|dv|dolby[ ._-]?vision|x264|x265|h264|h265|hevc|av1|10bit|atmos)(?=$|[^a-z0-9])")
        for (hit in quality.findAll(sourceTail)) tags.add(hit.groupValues[1].replace(' ', '.'))
        val part = parts.find(raw)?.value?.trim(' ', '.', '_', '-')
        if (!part.isNullOrBlank()) tags.add(part.uppercase(Locale.ROOT))
        val extraTag = extras.find(raw)?.value?.trim(' ', '.', '_', '-')
        if (!extraTag.isNullOrBlank()) tags.add(extraTag.lowercase(Locale.ROOT))
        val edition = editions.find(raw)?.value?.trim(' ', '.', '_', '-')
        val editionTag = if (!edition.isNullOrBlank())
            " {edition-" + safeTitle(edition).take(48) + "}" else ""
        val version = tags.joinToString(".").take(104)
        val base = folder + editionTag
        val stem = base + (if (version.isBlank()) "" else " - " + version)
        val filename = stem.take(235 - ext.length) + "." + ext
        require(filename.length <= 240) { "规范文件名过长" }
        return ScrapeReadyMovieName(folder, filename,
            version.ifBlank { null }, tmdbId, sourceName)
    }
}
