package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

/** M6-94: pure payload and logical sidecar-slot checks. */
class MediaM694Test {
    @Test fun namesShareOneLogicalSlotAcrossExtensionsAndCase() {
        assertEquals("poster", QuarkScrapeAssetUploader.sidecarKind("poster.jpg"))
        assertEquals("poster", QuarkScrapeAssetUploader.sidecarKind("POSTER.png"))
        assertEquals("poster", QuarkScrapeAssetUploader.sidecarKind("poster.jpeg"))
        assertEquals("fanart", QuarkScrapeAssetUploader.sidecarKind("fanart.webp"))
        assertEquals("nfo", QuarkScrapeAssetUploader.sidecarKind("MOVIE.NFO"))
        assertNull(QuarkScrapeAssetUploader.sidecarKind("other.jpg"))
    }

    @Test fun rejectsNonImageBytesAndMimeMismatchBeforeCloudWrites() {
        assertFalse(QuarkScrapeAssetUploader.validSidecarPayload(
            "poster.jpg", "<html>not an image</html>".toByteArray(), "image/jpeg"))
        assertTrue(QuarkScrapeAssetUploader.validSidecarPayload(
            "poster.jpg", byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()),
            "image/jpeg"))
        assertFalse(QuarkScrapeAssetUploader.validSidecarPayload(
            "poster.jpg", byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()),
            "image/png"))
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        assertTrue(QuarkScrapeAssetUploader.validSidecarPayload(
            "fanart.png", png, "image/png"))
        assertTrue(QuarkScrapeAssetUploader.validSidecarPayload(
            "fanart.webp", "RIFF0000WEBP".toByteArray(), "image/webp"))
    }

    @Test fun generatedNfoRequiresExpectedMovieIdentityMarkup() {
        val xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<movie>\n" +
            "<uniqueid type=\"tmdb\" default=\"true\">42</uniqueid>\n</movie>\n"
        assertTrue(QuarkScrapeAssetUploader.validSidecarPayload(
            "movie.nfo", xml.toByteArray(Charsets.UTF_8), "application/xml"))
        assertFalse(QuarkScrapeAssetUploader.validSidecarPayload(
            "movie.nfo", "<movie/>".toByteArray(), "application/xml"))
    }
}
