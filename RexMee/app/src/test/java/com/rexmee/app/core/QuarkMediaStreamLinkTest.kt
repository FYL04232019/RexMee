package com.rexmee.app.core

import org.junit.Assert.*
import org.junit.Test

class QuarkMediaStreamLinkTest {
    @Test fun retiredMediaRoutesFailBeforeAnyNetworkOrExtractorCall() {
        val url = java.net.URL("https://dl-pc.pds.quark.cn/movie.mp4")
        listOf<() -> Unit>(
            { QuarkMediaStreamLink.resolve("abc123", "cookie", "user-agent") },
            { QuarkMediaStreamLink.verifyRange(url, "user-agent") },
            { com.rexmee.app.core.extensions.MediaStreamReader.inspectRemote(url, "Movie.mp4", "user-agent") }
        ).forEach { action ->
            try {
                action()
                fail("retired route must not perform I/O")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("permanently retired"))
            }
        }
    }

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
    @Test fun httpFailuresExposeSafeStatusWithoutClaimingTheFileIsBlocked() {
        val forbidden = QuarkMediaStreamLink.httpFailureMessage(403,
            """{"code":23018,"message":"https://secret.example/?token=abc"}""")
        assertTrue(forbidden.contains("HTTP 403"))
        assertTrue(forbidden.contains("业务码 23018"))
        assertTrue(forbidden.contains("不代表文件被禁止上架或不能播放"))
        assertFalse(forbidden.contains("secret.example"))
        assertFalse(forbidden.contains("token"))
        assertTrue(QuarkMediaStreamLink.httpFailureMessage(401).contains("会话"))
        assertTrue(QuarkMediaStreamLink.httpFailureMessage(429).contains("频率"))
        assertTrue(QuarkMediaStreamLink.httpFailureMessage(503).contains("服务异常"))
        assertTrue(QuarkMediaStreamLink.httpFailureMessage(302).contains("重定向"))
        assertFalse(QuarkMediaStreamLink.httpFailureMessage(502,
            "<html><script>credentials</script></html>").contains("credentials"))
    }

    @Test fun providerBusinessCodeIsReportedWithoutDisplayingOpaqueServerText() {
        try {
            QuarkMediaStreamLink.parseDownloadResponse(
                """{"code":23018,"message":"https://secret.example/?token=abc","data":[]}""",
                "abc123")
            fail("unsupported response must not be treated as a signed stream")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("业务码 23018"))
            assertFalse(e.message.orEmpty().contains("token"))
        }
    }

}
