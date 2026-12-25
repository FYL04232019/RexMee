package com.rexmee.app.core.plugins

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.UnifiedInstallPreview
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** No network, no user credentials: signed feed integrity and real P256 plugin package. */
class TrustedOnlinePluginFeedU4cTest {
    private fun originalCatalog(): JSONObject {
        val text = javaClass.getResourceAsStream("/plugin_catalog/catalog-v1.json")!!
            .use { it.readBytes().toString(Charsets.UTF_8) }
        return JSONObject(text)
    }

    private fun signedEnvelope(
        key: KeyPair, sequence: Long = 1,
        catalog: JSONObject = originalCatalog(),
        channel: String = TrustedOnlinePluginFeed.CHANNEL
    ): Pair<ByteArray, String> {
        val doc = JSONObject()
            .put("schemaVersion", 1)
            .put("channel", channel)
            .put("sequence", sequence)
            .put("catalog", catalog)
        val raw = (doc.toString() + "\n").toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance(
            TrustedOnlinePluginFeed.signatureAlgorithm(key.public)).apply {
            initSign(key.private)
            update(raw)
        }
        return raw to Base64.getEncoder().encodeToString(signer.sign())
    }

    private fun ec(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    private fun reject(block: () -> Unit) {
        try {
            block()
            fail("Unsigned, tampered or rollback feed accepted")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun genuineEcAndRsaSignaturesValidateOverTheExactFeedBytes() {
        for (pair in listOf(ec(), KeyPairGenerator.getInstance("RSA").apply {
            initialize(2048)
        }.generateKeyPair())) {
            val (raw, signature) = signedEnvelope(pair)
            val feed = TrustedOnlinePluginFeed.verify(raw, signature, pair.public)
            assertEquals(1L, feed.sequence)
            assertEquals(8, feed.catalog.entries.size)
            assertEquals(raw.toList(), feed.signedBytes.toList())
            assertEquals(signature, feed.signatureText)
            assertEquals("https://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/" +
                "plugins/metadata/MediaIntelligence.rxp?ref=main",
                TrustedOnlinePluginFeed.packageUrl(feed, requireNotNull(
                    feed.catalog.find(PluginFamily.EXTENSION,
                        "org.rexmee.media-intelligence"))))
        }
    }

    @Test fun fetchAndVerifyUsesOfficialApiForBothOriginalSignedFiles() {
        val pair = ec()
        val (raw, signature) = signedEnvelope(pair, sequence = 28)
        val paths = mutableListOf<String>()
        val prefix = "https://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/"
        val indexUrl = prefix + "feed/catalog-v1.json?ref=main"
        val signatureUrl = prefix + "feed/catalog-v1.sig?ref=main"
        val transport = CatalogPackageTransport { url, max ->
            paths += url
            when (url) {
                indexUrl -> { assertEquals(96 * 1024, max); raw }
                signatureUrl -> { assertEquals(8 * 1024, max); (signature + "\n").toByteArray() }
                else -> error("Unexpected URL $url")
            }
        }
        val feed = TrustedOnlinePluginFeed.fetchAndVerify(transport, pair.public)
        assertEquals(28L, feed.sequence)
        assertArrayEquals(raw, feed.signedBytes)
        assertEquals(listOf(indexUrl, signatureUrl), paths)
        reject {
            TrustedOnlinePluginFeed.fetchAndVerify(transport, pair.public, 29L)
        }
    }

    @Test fun signatureForgeryAndModifiedIndexAndWrongSignerFailClosed() {
        val key = ec()
        val (raw, signature) = signedEnvelope(key)
        reject { TrustedOnlinePluginFeed.verify(raw, signature, ec().public) }
        reject {
            val altered = raw.clone()
            altered[altered.size - 2] = (altered[altered.size - 2].toInt() xor 1).toByte()
            TrustedOnlinePluginFeed.verify(altered, signature, key.public)
        }
        reject {
            TrustedOnlinePluginFeed.verify(raw, Base64.getEncoder().encodeToString(
                byteArrayOf(1, 2, 3)), key.public)
        }
        reject { TrustedOnlinePluginFeed.verify(raw, "not-base64<>", key.public) }
        reject {
            val (otherRaw, otherSignature) = signedEnvelope(key,
                channel = "untrusted-rxp-feed-v1")
            TrustedOnlinePluginFeed.verify(otherRaw, otherSignature, key.public)
        }
        assertNotNull(TrustedOnlinePluginFeed.verify(raw, signature, key.public))
    }

    @Test fun replayOfOlderSequenceAndChangedSameSequenceCannotBeAccepted() {
        val key = ec()
        val mediaId = "org.rexmee.media-intelligence"
        val formerCatalog = originalCatalog().apply {
            val entries = getJSONArray("entries")
            (0 until entries.length()).map { entries.getJSONObject(it) }
                .single { it.getString("id") == mediaId }
                .put("category", "samples")
                .put("path", "plugins/samples/MediaIntelligence.rxp")
        }
        val (first, sig1) = signedEnvelope(key, sequence = 11, catalog = formerCatalog)
        val accepted = TrustedOnlinePluginFeed.verify(first, sig1, key.public)
        assertEquals(11, accepted.sequence)
        val installed = requireNotNull(accepted.catalog.find(PluginFamily.EXTENSION, mediaId))
        assertTrue(installed.sample)
        val (old, oldSig) = signedEnvelope(key, sequence = 10, catalog = formerCatalog)
        reject {
            TrustedOnlinePluginFeed.verify(old, oldSig, key.public,
                accepted.sequence, accepted.digest)
        }
        val (substitution, subSignature) = signedEnvelope(key, sequence = 11)
        reject {
            TrustedOnlinePluginFeed.verify(substitution, subSignature, key.public,
                accepted.sequence, accepted.digest)
        }
        val (next, nextSignature) = signedEnvelope(key, sequence = 12)
        val latest = TrustedOnlinePluginFeed.verify(next, nextSignature,
            key.public, accepted.sequence, accepted.digest)
        assertEquals(12, latest.sequence)
        val promoted = requireNotNull(latest.catalog.find(PluginFamily.EXTENSION, mediaId))
        assertEquals("metadata", promoted.category)
        assertEquals("plugins/metadata/MediaIntelligence.rxp", promoted.path)
        assertFalse(promoted.sample)
        assertEquals(installed.version, promoted.version)
        assertEquals(installed.sha256, promoted.sha256)
        assertEquals(installed.publisherFingerprint, promoted.publisherFingerprint)
        assertEquals(CatalogVersionState.SAME_VERSION, latest.catalog.versionState(promoted, installed.version))
        assertNotEquals(accepted.digest, latest.digest)
    }

    @Test fun signedOnlineFeedCanDiscoverPluginVersionBeyondBundledApk() {
        val pair = ec()
        val catalog = originalCatalog()
        val media = (0 until catalog.getJSONArray("entries").length())
            .map { catalog.getJSONArray("entries").getJSONObject(it) }
            .single { it.getString("id") == "org.rexmee.media-intelligence" }
        media.put("version", "2.0.0")
        val (body, signature) = signedEnvelope(pair, 20, catalog)
        val feed = TrustedOnlinePluginFeed.verify(body, signature, pair.public)
        val installed = UnifiedPluginRegistry(listOf(UnifiedPluginEntry(
            PluginFamily.EXTENSION, "org.rexmee.media-intelligence", "Media Intelligence",
            "1.1.0", true, publisherFingerprint = media.getString("publisherFingerprint"),
            capabilities = listOf(UnifiedPluginCapability("media.filename.parse")))))
        assertEquals(listOf("org.rexmee.media-intelligence"),
            feed.catalog.updateSummary(installed) { null }.updates.map { it.id })
        assertEquals("2.0.0",
            feed.catalog.find(PluginFamily.EXTENSION,
                "org.rexmee.media-intelligence")?.version)
    }

    @Test fun signedFeedStillRequiresTheRealPackagePublisherAndDigest() {
        val key = ec()
        val (body, signature) = signedEnvelope(key)
        val feed = TrustedOnlinePluginFeed.verify(body, signature, key.public)
        val item = requireNotNull(feed.catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.media-intelligence"))
        val bytes = java.io.File("../../plugins/metadata/MediaIntelligence.rxp").readBytes()
        val folder = Files.createTempDirectory("rexmee-u4c-signed-package-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val installer = VerifiedOnlineCatalogInstaller(feed,
                CatalogPackageTransport { url, max ->
                    assertEquals(TrustedOnlinePluginFeed.packageUrl(feed, item), url)
                    assertEquals(item.size, max)
                    bytes
                })
            val preview = installer.downloadAndPreview(item) {
                UnifiedInstallPreview.Extension(store.preview(it))
            }
            assertEquals(item.sha256, preview.packageSha256)
            assertNull(store.find(item.id))
            val installed = store.install(
                (preview.preview as UnifiedInstallPreview.Extension).preview,
                approvePublisher = true)
            assertEquals(item.sha256, installed.packageHash)
            val altered = bytes.clone().also {
                it[it.lastIndex] = (it.last().toInt() xor 0x01).toByte()
            }
            val changed = VerifiedOnlineCatalogInstaller(feed,
                CatalogPackageTransport { _, _ -> altered })
            reject {
                changed.downloadAndPreview(item) {
                    UnifiedInstallPreview.Extension(store.preview(it))
                }
            }
            assertEquals(item.sha256, store.find(item.id)?.packageHash)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun onlineTransportRejectsUntrustedOriginsAndTraversalBeforeNetworking() {
        val base = "https://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/"
        val invalid = listOf(
            "http://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/feed/catalog-v1.json?ref=main",
            "https://evil.example/repos/FYL04232019/RexMee-Plugin-Feed/contents/feed/catalog-v1.json?ref=main",
            "https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/feed/catalog-v1.json",
            base + "plugins/sites/../../Evil.rxp?ref=main",
            base + "plugins/sites/%2e%2e/Evil.rxp?ref=main",
            base + "feed/catalog-v1.json?ref=other",
            base + "feed/catalog-v1.json?ref=main&version=2",
            base + "feed/catalog-v1.json?ref=main#fragment",
            base + "plugins/extensions/Injected.dex?ref=main"
        )
        invalid.forEach { uri ->
            reject { OnlinePluginFeedHttpsTransport.fetch(uri, 65536) }
        }
    }
}
