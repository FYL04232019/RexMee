package com.rexmee.app.core

import java.util.Locale

/** Read-only naming contract, not a permission to Move, Rename or create files. */
data class ScrapeReadyMovieName(
    val folder: String, val filename: String,
    val versionLabel: String?, val metadataId: Int, val originalFilename: String,
    val reviewNotes: List<String> = emptyList()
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

    // Only recognized tokens are normalized. Anything else stays in the suffix.
    // An unrecognized audio format or release group MUST NOT be discarded.
    private val standardTags = Regex(
        "(?i)(?<![a-z0-9])(blu[-._ ]?ray|web[-._ ]?dl|web[-._ ]?rip|h[-._ ]?264|h[-._ ]?265)(?![a-z0-9])"
    )
    // Android ICU treats an unmatched literal closing brace as a PatternSyntaxException.
    // Use character classes for both literal braces: [{] ... [}].
    private val editionId = Regex("[{]edition-[^{}]{1,80}[}]", RegexOption.IGNORE_CASE)

    private fun normalizeKnownTokens(raw: String): String = standardTags.replace(raw) { hit ->
        when (hit.value.lowercase(Locale.ROOT).replace(Regex("[ ._-]"), "")) {
            "bluray" -> "BluRay"
            "webdl" -> "WEB-DL"
            "webrip" -> "WEBRip"
            "h264" -> "H264"
            "h265" -> "H265"
            else -> hit.value
        }
    }

    /** Return null if a yearless source cannot be separated from its title. */
    private fun afterConfirmedTitle(raw: String, title: String): String? {
        val words = title.split(Regex("[ ._-]+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        val prefix = Regex(
            "^" + words.joinToString("[ ._-]+") { Regex.escape(it) } +
                "(?=$|[ ._-])", RegexOption.IGNORE_CASE
        )
        val match = prefix.find(raw) ?: return null
        return raw.substring(match.range.last + 1).trim(' ', '.', '-', '_')
    }

    /**
     * M6-86: TMDB confirms work identity, never release contents.
     * Keep the COMPLETE source suffix after the work year, including unknown
     * codecs, audio labels, edition variants, and release groups. A whitelist
     * is only used to normalize familiar spellings, NEVER to filter values.
     * Yearless ambiguous names remain visible in the target and review notes.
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
        val notes = mutableListOf<String>()

        val editionOriginal = editionId.find(raw)?.value
        val edition = editions.find(raw)?.value?.trim(' ', '.', '_', '-')
        val editionTag = when {
            editionOriginal != null -> " " + editionOriginal
            !edition.isNullOrBlank() ->
                " {edition-" + safeTitle(edition).take(48) + "}"
            else -> ""
        }
        val base = folder + editionTag

        // Only work-identity tokens are replaced. Source release data is not filtered.
        val embeddedIds = idPattern.findAll(raw).map { hit ->
            hit.groupValues[1].ifBlank { hit.groupValues[2] }.toIntOrNull()
        }.toList()
        if (embeddedIds.any { it != tmdbId })
            notes.add("原文件名包含不同的 TMDB ID；以人工确认的身份为准，请核对")
        val withoutId = idPattern.replace(raw, "").trim()
        val found = yearToken.find(withoutId)
        val titleTail = if (found == null) afterConfirmedTitle(withoutId, title) else null
        val sourceTail = when {
            raw.equals(base, ignoreCase = true) -> ""
            raw.startsWith(base + " - ", ignoreCase = true) ->
                raw.substring(base.length + 3)
            raw.equals(folder, ignoreCase = true) -> ""
            raw.startsWith(folder + " - ", ignoreCase = true) ->
                raw.substring(folder.length + 3)
            found != null -> withoutId.substring(found.range.last + 1)
            titleTail != null -> titleTail
            else -> withoutId.also {
                notes.add("原名缺少年份且无法可靠区分片名和版本信息；残留内容已保留，请审核")
            }
        }
        if (found != null && !found.value.contains(year.toString()) &&
            !raw.startsWith(folder, ignoreCase = true))
            notes.add("原文件名年份与已确认的 TMDB 年份不同，请审核身份")

        // Editions have an explicit metadata tag; remove only that same text
        // from the suffix to avoid duplicates. Do not remove any unknown token.
        var suffix = sourceTail.trim(' ', '.', '-', '_')
        if (editionOriginal != null)
            suffix = suffix.replace(editionOriginal, "", ignoreCase = true)
        else if (!edition.isNullOrBlank())
            suffix = suffix.replace(edition, "", ignoreCase = true)
        suffix = suffix.trim(' ', '.', '-', '_')
        // Parts and extras located BEFORE a source year must also survive.
        for (token in listOfNotNull(
            parts.find(raw)?.value?.trim(' ', '.', '_', '-'),
            extras.find(raw)?.value?.trim(' ', '.', '_', '-')
        )) {
            if (token.isNotBlank() && !suffix.contains(token, ignoreCase = true))
                suffix += (if (suffix.isBlank()) "" else ".") + token
        }
        require(!invalid.containsMatchIn(suffix) && suffix.none { it.isISOControl() }) {
            "发布信息含文件系统非法字符；保留原文件，请人工核对命名"
        }
        val version = normalizeKnownTokens(suffix)
        val filename = base + (if (version.isBlank()) "" else " - " + version) +
            "." + ext
        require(filename.length <= 240) {
            "完整保留发布信息后文件名超过 240 字符；禁止静默截断，请人工调整"
        }
        return ScrapeReadyMovieName(folder, filename,
            version.ifBlank { null }, tmdbId, sourceName, notes)
    }
}
