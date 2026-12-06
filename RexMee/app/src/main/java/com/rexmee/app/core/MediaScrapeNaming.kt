package com.rexmee.app.core

data class MovieNamingReviewParameter(val field: String, val value: String)

/** Read-only naming contract, not a permission to Move, Rename or create files. */
data class ScrapeReadyMovieName(
    val folder: String, val filename: String,
    val versionLabel: String?, val metadataId: Int, val originalFilename: String,
    val reviewNotes: List<String> = emptyList(),
    val packageHash: String? = null,
    val reviewParameters: List<MovieNamingReviewParameter> = emptyList()
)

object MediaScrapeNaming {
    private val invalid = Regex("[\\x00-\\x1f<>:\"/\\\\|?*]")
    private data class Provider(
        val plan: (String, String, Int, Int) -> ScrapeReadyMovieName,
        val current: (String) -> Boolean
    )
    @Volatile private var provider: Provider? = null

    internal fun bind(plan: (String, String, Int, Int) -> ScrapeReadyMovieName,
                      current: (String) -> Boolean) {
        provider = Provider(plan, current)
    }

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

    fun propose(sourceName: String, tmdbTitle: String, year: Int, tmdbId: Int): ScrapeReadyMovieName {
        val provider = requireNotNull(provider) { "Media Intelligence 命名插件不可用" }
        val result = provider.plan(sourceName, safeTitle(tmdbTitle), year, tmdbId)
        require(result.originalFilename == sourceName && result.metadataId == tmdbId &&
            result.folder.length in 1..190 && result.filename.length in 1..240 &&
            safeComponent(result.folder) && safeComponent(result.filename) &&
            result.filename.substringAfterLast('.').equals(sourceName.substringAfterLast('.'), true)) {
            "Media Intelligence 返回的目标名称无效"
        }
        requireCurrent(result)
        return result
    }

    internal fun requireCurrent(result: ScrapeReadyMovieName) {
        require(result.packageHash?.let { provider?.current?.invoke(it) } == true) {
            "Media Intelligence 未启用或版本已变化，请重新审核"
        }
    }

    private fun safeComponent(value: String): Boolean =
        value.isNotBlank() && value != "." && value != ".." &&
            value == value.trim(' ', '.') && !invalid.containsMatchIn(value) &&
            value.none { it.isISOControl() }
}
