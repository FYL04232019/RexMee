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

}
