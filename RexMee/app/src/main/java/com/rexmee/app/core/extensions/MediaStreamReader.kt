package com.rexmee.app.core.extensions

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns

/**
 * Selected-document-only, host-owned media container inspection.
 * MediaExtractor reads track headers. No video decoding, full-frame scan,
 * TMDB request, cloud account access, modification or upload.
 */
data class MediaTrackFacts(
    val index: Int,
    val mime: String,
    val width: Int? = null,
    val height: Int? = null,
    val frameRate: Int? = null,
    val channels: Int? = null,
    val sampleRate: Int? = null,
    val language: String? = null,
    val bitRate: Int? = null,
    val durationUs: Long? = null
) {
    val kind: String get() = when {
        mime.startsWith("video/") -> "video"
        mime.startsWith("audio/") -> "audio"
        mime.startsWith("text/") || mime in setOf(
            "application/x-subrip", "application/cea-608", "application/cea-708",
            "application/ttml+xml", "application/vobsub") -> "subtitle"
        else -> "other"
    }
}

data class MediaStreamFacts(
    val fileName: String,
    val tracks: List<MediaTrackFacts>
)

/**
 * This host API never forwards the selected URI or file descriptor to an
 * extension. The only extension input is a bounded summary of track headers.
 */
object MediaStreamReader {
    private fun MediaFormat.optionalInteger(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull()
        else null

    private fun MediaFormat.optionalLong(key: String): Long? =
        if (containsKey(key)) runCatching { getLong(key) }.getOrNull()
        else null

    private fun MediaFormat.optionalString(key: String): String? =
        if (containsKey(key)) runCatching { getString(key) }.getOrNull()
            ?.take(128)?.takeIf { it.isNotBlank() }
        else null

    /**
     * Remote seekable Quark stream inspection. Caller must resolve and range-
     * verify the signed URL; never pass provider cookies to a signed CDN URL.
     * This method runs on a worker thread only.
     */
    fun inspectRemote(url: java.net.URL, originalName: String, desktopUserAgent: String):
        MediaStreamFacts {
        require(url.protocol == "https" &&
            (url.host == "quark.cn" || url.host.endsWith(".quark.cn"))) {
            "媒体流地址不受支持"
        }
        require(originalName.length in 1..1024 &&
            originalName.none { it == '/' || it == '\\' || it.isISOControl() }) {
            "文件名无效"
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(url.toExternalForm(),
                mapOf("User-Agent" to desktopUserAgent,
                    "Accept-Encoding" to "identity"))
            return readTrackFacts(extractor, originalName)
        } finally {
            extractor.release()
        }
    }

    fun inspect(context: Context, uri: Uri): MediaStreamFacts {
        require(uri.scheme == "content") { "仅支持主动选择的文档" }
        // Do not persist URI permission, copy media, or retain a file descriptor.
        val name = context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0) cursor.getString(column) else null
            } else null
        }.orEmpty().take(1024)
        val displayName = name.takeIf {
            it.isNotBlank() && it.none { c -> c == '\n' || c == '\r' ||
                c == '\u0000' || c == '/' || c == '\\' }
        } ?: "未提供文件名"
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            return readTrackFacts(extractor, displayName)
        } finally {
            extractor.release()
        }
    }

    private fun readTrackFacts(extractor: MediaExtractor, displayName: String): MediaStreamFacts {
        val trackCount = extractor.trackCount
            require(trackCount in 1..64) { "未发现可读取的媒体轨道，或轨道过多" }
            val tracks = (0 until trackCount).map { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.optionalString(MediaFormat.KEY_MIME)
                    ?: "application/octet-stream"
                MediaTrackFacts(
                    index = index,
                    mime = mime.lowercase(java.util.Locale.ROOT),
                    width = format.optionalInteger(MediaFormat.KEY_WIDTH)?.takeIf { it > 0 },
                    height = format.optionalInteger(MediaFormat.KEY_HEIGHT)?.takeIf { it > 0 },
                    frameRate = format.optionalInteger(MediaFormat.KEY_FRAME_RATE)?.takeIf { it > 0 },
                    channels = format.optionalInteger(MediaFormat.KEY_CHANNEL_COUNT)?.takeIf { it > 0 },
                    sampleRate = format.optionalInteger(MediaFormat.KEY_SAMPLE_RATE)?.takeIf { it > 0 },
                    language = format.optionalString(MediaFormat.KEY_LANGUAGE)?.take(40),
                    bitRate = format.optionalInteger(MediaFormat.KEY_BIT_RATE)?.takeIf { it > 0 },
                    durationUs = format.optionalLong(MediaFormat.KEY_DURATION)?.takeIf { it > 0L }
                )
            }
            require(tracks.any { it.kind == "video" || it.kind == "audio" }) {
                "所选文件不包含系统可识别的音视频轨道"
            }
        return MediaStreamFacts(displayName, tracks)
    }
}
