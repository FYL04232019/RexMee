package com.rexmee.app.core.extensions

import com.rexmee.app.core.HostMediaFormats
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.MovieNamingReviewParameter
import com.rexmee.app.core.ScrapeReadyMovieName
import java.util.Locale

/** Interprets the verified publisher's naming profile. */
internal object MovieNamingRuleEngine {
    const val PLAN = "media.naming.plan"

    private val field = Regex("[{](title|year|id|edition)[}]")
    private fun render(template: String, values: Map<String, String>): String {
        require(template.length in 1..160)
        return field.replace(template) { values.getValue(it.groupValues[1]) }
    }

    fun plan(rules: String, sourceName: String, tmdbTitle: String,
             year: Int, tmdbId: Int): ScrapeReadyMovieName {
        require(rules.length <= 256 * 1024)
        val parameters = FilenameParameters.load(rules)
        val suffixPrefix = parameters.suffixPrefix
        require(suffixPrefix.length in 1..12 && suffixPrefix.none { it.isISOControl() })
        require(year in 1900..2099 && tmdbId > 0) { "缺少已经确认的 TMDB 作品身份" }
        val ext = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(HostMediaFormats.video(sourceName)) { "当前文件不是受支持的视频格式" }
        val title = MediaScrapeNaming.safeTitle(tmdbTitle)
        val folder = render(parameters.folderTemplate,
            mapOf("title" to title, "year" to year.toString(), "id" to tmdbId.toString()))
        require(folder.length <= 190) { "作品名称超过网盘允许长度，请人工选择短标题" }
        val sourceStem = sourceName.substringBeforeLast('.', sourceName)
        val notes = mutableListOf<String>()
        if (parameters.ids.findAll(sourceStem).any {
                it.groupValues.drop(1).firstOrNull { v -> v.isNotBlank() }?.toIntOrNull() != tmdbId
            }) notes.add("原文件名包含不同的 TMDB ID；以人工确认的身份为准，请核对")
        val groups = parameters.extract(sourceStem, title).groups
        val review = groups.map { (key, values) ->
            MovieNamingReviewParameter(key, values.joinToString(parameters.reviewSeparator))
        }
        val version = groups.values.flatten().joinToString(parameters.fieldSeparator)
        val filename = folder + (if (version.isEmpty()) "" else suffixPrefix + version) + "." + ext
        require(filename.length <= 240) { "文件名超过 240 字符，请人工调整" }
        return ScrapeReadyMovieName(folder, filename.component(), version.ifEmpty { null }, tmdbId,
            sourceName, notes, reviewParameters = review)
    }
}
