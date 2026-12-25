package com.rexmee.app.core

import java.util.Locale

enum class MediaCollectionType { MOVIE, SERIES }

/** Pure path utilities; no media classification or naming decisions. */
object MediaDirectoryRules {
    fun segments(path: String): List<String> = path.split('/').filter { it.isNotBlank() }
    fun parentPath(path: String): String = path.substringBeforeLast('/', "")
}

/** Host boundary: supported media-file formats for naming input validation and
 * destructive-cleanup recipe safety. Not an organizer classification or routing rule. */
internal object HostMediaFormats {
    private val videoTypes = setOf("mkv", "mp4", "avi", "mov", "m4v", "webm",
        "wmv", "m2ts", "mts", "ts", "mpg", "mpeg")
    fun video(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in videoTypes
}
