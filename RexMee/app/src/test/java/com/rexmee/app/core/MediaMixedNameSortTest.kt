package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class MediaMixedNameSortTest {
    private fun item(name: String, folder: Boolean = true, area: String = "Media") =
        ScannedCloudItem(area, name, "root", "/" + area + "/" + name,
            name, folder, if (folder) null else 123L)
    private fun names(items: List<ScannedCloudItem>) = items.map { it.name }

    @Test fun mixedChineseEnglishAndDigitsShareOneAlphabet() {
        val input = listOf("Zootopia", "戏台", "捕风追影", "哪吒之魔童降世",
            "Oppenheimer", "Avatar", "1917", "Interstellar", "哭泣的男人",
            "浪浪山小妖怪", "侵略机器人")
        assertEquals(listOf("1917", "Avatar", "捕风追影", "Interstellar",
            "哭泣的男人", "浪浪山小妖怪", "哪吒之魔童降世",
            "Oppenheimer", "侵略机器人", "戏台", "Zootopia"),
            names(MediaMixedNameSort.sorted(input.map(::item))))
    }

    @Test fun caseInsensitiveAndDeterministicTies() {
        val names = listOf("beta", "Alpha", "alpha", "BETA")
        val result = MediaMixedNameSort.sorted(names.map(::item))
        assertEquals(listOf("Alpha", "alpha", "BETA", "beta"), names(result))
        assertEquals(MediaMixedNameSort.key("Media"), MediaMixedNameSort.key("mEDIA"))
    }

    @Test fun foldersAlwaysBeforeFiles() {
        val rows = listOf(item("Avatar.mkv", false), item("Zoo", true),
            item("捕风追影.mp4", false), item("Alpha", true))
        assertEquals(listOf("Alpha", "Zoo", "Avatar.mkv", "捕风追影.mp4"),
            names(MediaMixedNameSort.sorted(rows)))
    }

    @Test fun filteredSearchAndNormalListingUseIdenticalSorter() {
        val scanned = listOf(item("戏台"), item("Avatar"), item("哪吒"), item("Media"))
        val normal = MediaMixedNameSort.sorted(scanned)
        val searched = MediaMixedNameSort.sorted(scanned.filter { it.name.contains("a", true) })
        assertEquals(normal.filter { it.name.contains("a", true) }, searched)
    }

    @Test fun keepOriginalNamePathAndFileId() {
        val original = listOf(item("侵略机器人"), item("Avatar"))
        val sorted = MediaMixedNameSort.sorted(original)
        assertEquals(original.toSet(), sorted.toSet())
        assertEquals("侵略机器人", original[0].name)
    }
}
