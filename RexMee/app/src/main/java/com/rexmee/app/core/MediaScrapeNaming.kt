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

    fun propose(sourceName: String, tmdbTitle: String,
                year: Int, tmdbId: Int): ScrapeReadyMovieName {
        require(year in 1900..2099 && tmdbId > 0) { "必须先确认有效的 TMDB ID 与年份" }
        val ext = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext in video && sourceName.length <= 260) { "不是可识别的单个视频文件" }
        require(MediaNaming.episodeIdentity(sourceName) == null) { "季集视频不允许按电影整理" }
        val title = safeTitle(tmdbTitle)
        val folder = title + " (" + year + ") {tmdb-" + tmdbId + "}"
        require(folder.length <= 190) { "作品文件夹路径过长" }
        val raw = sourceName.substringBeforeLast('.')

        val ids = idPattern.findAll(raw).toList()
        require(ids.all { hit ->
            hit.groupValues[1].ifBlank { hit.groupValues[2] }.toIntOrNull() == tmdbId
        }) { "原名包含不同的 TMDB ID，请先核对资源身份" }
        val suffix = if (raw == folder) "" else if (raw.startsWith(folder + " - ")) {
            raw.removePrefix(folder + " - ").trim()
        } else {
            val found = yearToken.find(raw)
            if (found == null) {
                require(raw == tmdbTitle || raw == title) {
                    "原文件名缺少年份，不能可靠拆分片名与发布信息"
                }
                ""
            } else {
                require(found.value.contains(year.toString())) {
                    "原文件名年份与人工确认的 TMDB 年份不一致"
                }
                idPattern.replace(raw.substring(found.range.last + 1)
                    .trim(' ', '.', '_', '-'), "").trim(' ', '.', '_', '-')
            }
        }
        require(suffix.length <= 108 && !invalid.containsMatchIn(suffix) &&
            suffix.none { it.isISOControl() }) {
            "版本／发布信息过长或含非法字符，不允许自动丢弃"
        }
        require(!parts.containsMatchIn(raw) && !parts.containsMatchIn(suffix)) {
            "多段电影应先整体识别，不允许单独整理某一段"
        }
        require(!extras.containsMatchIn(raw) && !extras.containsMatchIn(suffix)) {
            "预告片／花絮不能按正片整理"
        }
        require(!editions.containsMatchIn(raw) && !editions.containsMatchIn(suffix) &&
            !raw.contains("{edition-", ignoreCase = true)) {
            "剪辑版需单独识别 Edition，不能混作普通清晰度版本"
        }
        val filename = folder + if (suffix.isBlank()) "." + ext else " - " + suffix + "." + ext
        require(filename.length <= 240) { "规范文件名过长" }
        return ScrapeReadyMovieName(folder, filename,
            suffix.takeIf { it.isNotEmpty() }, tmdbId, sourceName)
    }
}
