package com.rexmee.app.core.extensions

import android.content.Context
import android.net.Uri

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

/** Retired ABI: neither local documents nor remote media may be opened. */
@Suppress("UNUSED_PARAMETER")
object MediaStreamReader {
    fun inspectRemote(url: java.net.URL, originalName: String, desktopUserAgent: String):
        MediaStreamFacts = throw IllegalArgumentException("Media stream inspection permanently retired")

    fun inspect(context: Context, uri: Uri): MediaStreamFacts =
        throw IllegalArgumentException("Media stream inspection permanently retired")
}
