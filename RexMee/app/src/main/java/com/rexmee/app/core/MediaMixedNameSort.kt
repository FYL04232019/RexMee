package com.rexmee.app.core

import com.github.promeg.pinyinhelper.Pinyin
import java.text.Normalizer
import java.util.Locale

/**
 * Display-only ordering. A–Z mixes Han-character pinyin and English; numeric
 * prefixes are before letters. Never modifies the cloud inventory, names or FIDs.
 */
internal object MediaMixedNameSort {
    private val accentMarks = Regex("\\p{M}+")

    fun key(name: String): String {
        val raw = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC)
        val key = StringBuilder(raw.length * 2)
        for (char in raw) {
            val pinyin = if (Pinyin.isChinese(char)) Pinyin.toPinyin(char) else null
            key.append(pinyin ?: char.lowercaseChar())
        }
        return Normalizer.normalize(key.toString(), Normalizer.Form.NFD)
            .replace(accentMarks, "").lowercase(Locale.ROOT)
    }

    fun sorted(items: List<ScannedCloudItem>): List<ScannedCloudItem> {
        // Cache once per visible page, rather than transliterating during every compare.
        val keys = HashMap<String, String>()
        return items.sortedWith(compareByDescending<ScannedCloudItem> { it.folder }
            .thenBy { keys.getOrPut(it.name) { key(it.name) } }
            .thenBy { it.name.lowercase(Locale.ROOT) }
            .thenBy { it.path }
            .thenBy { it.fid })
    }
}
