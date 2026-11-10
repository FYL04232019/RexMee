package com.rexmee.app.core

/**
 * Human-facing display only. This never changes, infers or authorizes cloud operations.
 * Source results remain intact; overlapping companion/artwork lines are folded per movie.
 */
internal object MediaResultFormatter {
    private val artworkCompanion = Regex(
        "^(poster|fanart)\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE)

    private fun companionCategory(filename: String): String? = when {
        filename.equals("movie.nfo", ignoreCase = true) -> "NFO"
        artworkCompanion.matches(filename) ->
            if (filename.startsWith("poster.", true)) "封面" else "背景图"
        else -> null
    }

    private fun compactAsset(raw: String): String {
        val name = raw.substringBefore("：")
        val label = if (name == "电影信息") "NFO" else name
        val detail = raw.substringAfter("：", "")
        val short = when {
            detail.startsWith("原有文件已保留") -> "已存在"
            detail.startsWith("已替换并核验") -> "已替换"
            detail.startsWith("已补全并核验") -> "已补全"
            detail.startsWith("已生成并核验") -> "已生成"
            detail.startsWith("未补全（TMDB 没有可用图片）") -> "缺失（无可用图片）"
            detail.startsWith("下载失败，未上传") ->
                "下载失败" + detail.removePrefix("下载失败，未上传")
            else -> detail
        }
        return "$label：$short"
    }

    fun compact(lines: List<String>): List<String> {
        val groups = mutableListOf<MutableList<String>>()
        for (line in lines) {
            if (groups.isEmpty() || line.startsWith("《")) groups.add(mutableListOf())
            groups.last().add(line)
        }
        val result = mutableListOf<String>()
        for (group in groups) {
            if (result.isNotEmpty()) result.add("")
            val covered = group.mapNotNull {
                when {
                    it.startsWith("封面：") -> "封面"
                    it.startsWith("背景图：") -> "背景图"
                    it.startsWith("电影信息：") -> "NFO"
                    else -> null
                }
            }.toSet()
            for (line in group) {
                val shortened: String? = when {
                    line.startsWith("《") -> line
                    line.startsWith("正片：原本已整理好") -> "正片：已就绪"
                    line.startsWith("正片：已整理并完成云端核验") -> "正片：已整理"
                    line.startsWith("配套文件：本次没有勾选") -> null
                    line.startsWith("配套 ") -> {
                        val file = line.substringAfter("配套 ").substringBefore("：")
                        val category = companionCategory(file)
                        if (category != null && category in covered) null
                        else {
                            val status = if (line.endsWith("已整理并核验")) "已整理"
                                else if (line.endsWith("原本已就绪")) "已存在"
                                else line.substringAfter("：", "未确认")
                            if (category != null) "$category：$status"
                            else "配套 $file：$status"
                        }
                    }
                    line.startsWith("封面：") || line.startsWith("背景图：") ||
                        line.startsWith("电影信息：") -> compactAsset(line)
                    line.startsWith("封面、背景图、电影信息：未检查") ->
                        "刮削资料：未检查（无法获取 TMDB 资料）"
                    line.startsWith("当前处理未完成：") -> null // shown once in the dialog title/reason
                    else -> line
                }
                if (shortened != null) result.add(shortened)
            }
        }
        return result
    }

    fun hasIssue(lines: List<String>): Boolean = lines.any {
        it.contains("：缺失") || it.contains("：下载失败") ||
            it.contains("：未完成") || it.contains("：未检查") ||
            it.contains("：失败")
    }

    fun changedCount(lines: List<String>): Int = lines.count {
        it.endsWith("：已整理") || it.endsWith("：已替换") ||
            it.endsWith("：已补全") || it.endsWith("：已生成")
    }

    fun summary(movieCount: Int, lines: List<String>): String {
        val changed = changedCount(lines)
        return "$movieCount 部电影 · $changed 项更新"
    }
}
