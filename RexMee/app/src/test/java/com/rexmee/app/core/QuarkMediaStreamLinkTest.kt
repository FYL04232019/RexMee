package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class QuarkMediaStreamLinkTest {
    @Test fun onlyMediaFilesCanShowExplicitCloudInspectAction() {
        assertTrue(QuarkMediaStreamLink.allowedMediaName("1.mp4"))
        assertTrue(QuarkMediaStreamLink.allowedMediaName("Movie.2026.2160p.mkv"))
        assertTrue(QuarkMediaStreamLink.allowedMediaName("clip.webm"))
        assertFalse(QuarkMediaStreamLink.allowedMediaName("poster.jpg"))
        assertFalse(QuarkMediaStreamLink.allowedMediaName("../1.mp4"))
        assertFalse(QuarkMediaStreamLink.allowedMediaName("image.mp4\n"))
    }

    @Test fun signedMediaUrlsAreHttpsAndRestrictedToQuark() {
        val good = QuarkMediaStreamLink.signedUrl(
            "https://dl-pc-zb.pds.quark.cn/mymedia?token=example")
        assertEquals("dl-pc-zb.pds.quark.cn", good.host)
        listOf(
            "http://dl-pc-zb.pds.quark.cn/path",
            "https://dl-pc-zb.pds.quark.cn.evil.example/path",
            "https://user:password@dl-pc-zb.pds.quark.cn/path",
            "https://127.0.0.1/path",
            "file:///data/local/tmp/movie.mp4"
        ).forEach { bad ->
            try {
                QuarkMediaStreamLink.signedUrl(bad)
                fail("untrusted URL should be rejected")
            } catch (_: IllegalArgumentException) {}
        }
    }

    @Test fun QuarkResponseMustBeExactlyOneMatchingFile() {
        val url = QuarkMediaStreamLink.parseDownloadResponse(
            """{"code":0,"data":[{"fid":"abc123","download_url":"https://dl-pc.pds.quark.cn/movie.mp4?token=x"}]}""",
            "abc123")
        assertEquals("dl-pc.pds.quark.cn", url.host)

        listOf(
            """{"code":401,"data":[]}""",
            """{"code":0,"data":[]}""",
            """{"code":0,"data":[{"fid":"other","download_url":"https://dl-pc.pds.quark.cn/m.mp4"}]}""",
            """{"code":0,"data":[{"fid":"abc123","download_url":"https://example.com/m.mp4"}]}"""
        ).forEach { invalid ->
            try {
                QuarkMediaStreamLink.parseDownloadResponse(invalid, "abc123")
                fail("invalid response should be rejected")
            } catch (_: IllegalArgumentException) {}
        }
    }
}
