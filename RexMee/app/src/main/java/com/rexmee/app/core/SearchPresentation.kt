package com.rexmee.app.core

/** Only observed original-post state can authorize Copy or Reply in Resource Detail.
 * Search cards are plain navigation entries; checking starts only on detail open.
 */
object SearchPresentation {
    fun resourceStatus(checked: Boolean, state: String, urlCount: Int, commandCount: Int,
                       scanning: Boolean = false): String {
        require(urlCount >= 0 && commandCount >= 0)
        if (!checked) return if (scanning) "正在检查原帖…" else "尚未检查原帖"
        if (urlCount > 0 && commandCount > 0) return "已取得分享信息 · 未验证有效性"
        if (urlCount > 0) return "已提取分享链接 · 未验证有效性"
        if (commandCount > 0) return "已提取分享口令 · 未验证有效性"
        return when (state) {
            "REPLY_REQUIRED" -> "需要回复"
            "LOGIN_REQUIRED" -> "需要登录"
            "UNRECOGNIZED" -> "帖子未识别 · 可重试"
            "CHECK_FAILED" -> "检查失败 · 可重试"
            else -> "原帖未找到分享信息"
        }
    }

    /** View model for each individually tappable, exact source value. */
    data class ShareEntry(
        val label: String, val raw: String, val isAppCommand: Boolean,
        val title: String = "", val passcode: String? = null
    )

    fun shareEntries(links: List<String>, commands: List<String>): List<ShareEntry> =
        links.mapIndexed { index, raw ->
            ShareEntry("分享链接${if (links.size > 1) " ${index + 1}" else ""}", raw, false)
        } + commands.mapIndexed { index, raw ->
            ShareEntry("分享口令${if (commands.size > 1) " ${index + 1}" else ""}", raw, true)
        }

    /** Render real, already-validated share values as full text in Resource Detail.
     * No truncation, URL fabrication, or substitution of App commands with URLs.
     */
    fun displayShares(links: List<String>, commands: List<String>): String {
        val visibleLinks = links.mapIndexed { index, link ->
            "分享链接${if (links.size > 1) " ${index + 1}" else ""}：\n$link"
        }
        val visibleCommands = commands.mapIndexed { index, command ->
            "分享口令${if (commands.size > 1) " ${index + 1}" else ""}：\n$command"
        }
        return (visibleLinks + visibleCommands).joinToString("\n\n")
    }

    fun resourceAction(checked: Boolean, state: String, urlCount: Int, commandCount: Int,
                       scanning: Boolean = false): String {
        require(urlCount >= 0 && commandCount >= 0)
        if (!checked) return if (scanning) "检查中" else "检查原帖"
        if (urlCount + commandCount > 0) return "复制"
        return when (state) {
            "REPLY_REQUIRED" -> "回复"
            "LOGIN_REQUIRED" -> "登录"
            "UNRECOGNIZED", "CHECK_FAILED" -> "重试"
            else -> "查看原帖"
        }
    }
}
