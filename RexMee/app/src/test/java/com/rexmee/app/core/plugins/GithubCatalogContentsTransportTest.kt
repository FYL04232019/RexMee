package com.rexmee.app.core.plugins

import java.io.ByteArrayInputStream
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.*
import org.junit.Test

class GithubCatalogContentsTransportTest {
    private class Reply(
        url: URL, private val bytes: ByteArray,
        private val status: Int = 200,
        private val type: String = "application/vnd.github.raw+json; charset=utf-8",
        private val length: Long = bytes.size.toLong()
    ) : HttpsURLConnection(url) {
        var closed = false
        var bodyRead = false
        override fun getResponseCode() = status
        override fun getContentType() = type
        override fun getContentLengthLong() = length
        override fun getInputStream(): ByteArrayInputStream {
            bodyRead = true
            return ByteArrayInputStream(bytes)
        }
        override fun getCipherSuite() = "mock"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
    }

    private fun client(open: (URL) -> HttpsURLConnection) =
        GithubCatalogContentsTransport("FYL04232019/RexMee-Plugin-Feed", "main", true, open)

    private inline fun <reified T : Exception> rejects(block: () -> Unit) {
        try {
            block()
            fail("Expected " + T::class.java.simpleName)
        } catch (e: Exception) {
            assertTrue("Unexpected exception ${e.javaClass}: ${e.message}", e is T)
        }
    }

    @Test fun rawMediaTypeRequestsExactBytesWithoutAuthOrRedirect() {
        val original = byteArrayOf(0x50, 0x4b, 0, -1, 10)
        lateinit var response: Reply
        val transport = client { Reply(it, original).also { response = it } }
        val url = transport.url("plugins/metadata/MediaOrganizer.rxp")
        assertEquals("https://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/" +
            "plugins/metadata/MediaOrganizer.rxp?ref=main", url)
        assertArrayEquals(original, transport.fetch(url, original.size))
        assertEquals("application/vnd.github.raw+json", response.getRequestProperty("Accept"))
        assertEquals("2022-11-28", response.getRequestProperty("X-GitHub-Api-Version"))
        assertNull(response.getRequestProperty("Authorization"))
        assertFalse(response.instanceFollowRedirects)
        assertTrue(response.closed)
    }

    @Test fun actualFeedFetchUsesBothApiPathsAndPreservesExactSignedBytes() {
        val paths = mutableListOf<String>()
        val transport = client {
            paths += it.toString()
            Reply(it, "raw\n".toByteArray())
        }
        val index = transport.url(TrustedOnlinePluginFeed.FEED_PATH)
        val signature = transport.url(TrustedOnlinePluginFeed.SIGNATURE_PATH)
        assertArrayEquals("raw\n".toByteArray(), transport.fetch(index, 65536))
        assertArrayEquals("raw\n".toByteArray(), transport.fetch(signature, 8192))
        assertEquals(listOf(index, signature), paths)
        assertTrue(index.endsWith("feed/catalog-v1.json?ref=main"))
        assertTrue(signature.endsWith("feed/catalog-v1.sig?ref=main"))
    }

    @Test fun rateLimitAndServiceErrorsNeverReadOrAcceptResponse() {
        for (code in listOf(401, 403, 404, 429, 503)) {
            lateinit var response: Reply
            val transport = client { Reply(it, byteArrayOf(1), status = code).also { response = it } }
            rejects<CatalogTransportUnavailable> { transport.fetch(transport.url("feed/catalog-v1.json"), 8) }
            assertFalse(response.bodyRead)
            assertTrue(response.closed)
        }
    }

    @Test fun redirectsWrongFormatAndLengthViolationsFailClosed() {
        val payload = byteArrayOf(1, 2, 3)
        val cases = listOf<(URL) -> Reply>(
            { Reply(it, payload, status = 302) },
            { Reply(it, payload, type = "application/json") },
            { Reply(it, payload, length = 10) },
            { Reply(it, payload, length = -1) },
            { Reply(it, byteArrayOf(1), length = 2) }
        )
        cases.forEach { make ->
            lateinit var response: Reply
            val transport = client { make(it).also { response = it } }
            rejects<IllegalArgumentException> { transport.fetch(transport.url("feed/catalog-v1.json"), 2) }
            assertTrue(response.closed)
        }
    }

    @Test fun pinnedSnapshotOnlyAllowsExactPackagePathsAndRef() {
        val transport = GithubCatalogContentsTransport(
            TrustedPluginCatalog.ORIGIN, TrustedPluginCatalog.SNAPSHOT_COMMIT, false
        ) { fail("Invalid URL must be rejected before networking"); error("unreachable") }
        val url = transport.url("plugins/metadata/MediaOrganizer.rxp")
        assertEquals("https://api.github.com/repos/FYL04232019/RexMee/contents/plugins/metadata/" +
            "MediaOrganizer.rxp?ref=" + TrustedPluginCatalog.SNAPSHOT_COMMIT, url)
        rejects<IllegalArgumentException> { transport.fetch(url.substringBefore('?') + "?ref=main", 10) }
        rejects<IllegalArgumentException> { transport.url("feed/catalog-v1.json") }
        rejects<IllegalArgumentException> {
            GithubCatalogContentsTransport("FYL04232019/RexMee", "main", false)
        }
    }
}
