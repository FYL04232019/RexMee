package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaResultFormatterTest {
    @Test fun compactSingleMovieSuppressesDuplicateArtworkCompanions() {
        val original = listOf(
            "《阿修罗》（2016）",
            "正片：原本已整理好，没有重复移动或改名",
            "配套 poster.jpg：原本已就绪",
            "配套 fanart.jpg：原本已就绪",
            "配套 movie.nfo：原本已就绪",
            "封面：已替换并核验（poster.jpg）",
            "背景图：原有文件已保留（fanart.jpg）",
            "电影信息：原有文件已保留（movie.nfo）")
        val compact = MediaResultFormatter.compact(original)
        assertEquals(listOf("《阿修罗》（2016）", "正片：已就绪",
            "封面：已替换", "背景图：已存在", "NFO：已存在"), compact)
        assertEquals("1 部电影 · 1 项更新", MediaResultFormatter.summary(1, compact))
        assertFalse(MediaResultFormatter.hasIssue(compact))
    }

    @Test fun retainActualSelectedOtherCompanionOnly() {
        val compact = MediaResultFormatter.compact(listOf(
            "《甲》（2020）", "正片：已整理并完成云端核验",
            "配套 subtitle.srt：已整理并核验", "配套文件：本次没有勾选（未改动）",
            "封面：已补全并核验（poster.jpg）", "背景图：未补全（TMDB 没有可用图片）",
            "电影信息：已生成并核验（movie.nfo）"))
        assertEquals(listOf("《甲》（2020）", "正片：已整理",
            "配套 subtitle.srt：已整理", "封面：已补全",
            "背景图：缺失（无可用图片）", "NFO：已生成"), compact)
        assertTrue(MediaResultFormatter.hasIssue(compact))
        assertEquals(4, MediaResultFormatter.changedCount(compact))
    }

    @Test fun twoMoviesDeduplicateWithinOwnGroupOnly() {
        val result = MediaResultFormatter.compact(listOf(
            "《甲》（2021）", "配套 poster.png：原本已就绪",
            "封面：原有文件已保留（poster.png）",
            "《乙》（2022）", "配套 poster.jpg：已整理并核验",
            "背景图：原有文件已保留（fanart.jpg）"))
        assertEquals(listOf("《甲》（2021）", "封面：已存在", "",
            "《乙》（2022）", "封面：已整理", "背景图：已存在"), result)
    }

    @Test fun partialStatusNeverReportsUnverifiedFileAsSuccess() {
        val result = MediaResultFormatter.compact(listOf(
            "《甲》（2021）", "正片：原本已整理好，没有重复移动或改名",
            "封面：下载失败，未上传（网络错误）", "当前处理未完成：连接中断"))
        assertEquals(listOf("《甲》（2021）", "正片：已就绪",
            "封面：下载失败（网络错误）"), result)
        assertTrue(MediaResultFormatter.hasIssue(result))
        assertEquals(0, MediaResultFormatter.changedCount(result))
    }
}
