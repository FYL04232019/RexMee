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
            assertEquals("https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/" +
                "plugins/samples/MediaIntelligence.rxp",
                TrustedOnlinePluginFeed.packageUrl(feed, requireNotNull(
                    feed.catalog.find(PluginFamily.EXTENSION,
                        "org.rexmee.media-intelligence"))))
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
        val (first, sig1) = signedEnvelope(key, sequence = 11)
        val accepted = TrustedOnlinePluginFeed.verify(first, sig1, key.public)
        assertEquals(11, accepted.sequence)
        val (old, oldSig) = signedEnvelope(key, sequence = 10)
        reject {
            TrustedOnlinePluginFeed.verify(old, oldSig, key.public,
                accepted.sequence, accepted.digest)
        }
        val changed = originalCatalog().apply {
            getJSONArray("entries").getJSONObject(2).put("version", "1.2.0")
        }
        val (substitution, subSignature) = signedEnvelope(key, sequence = 11,
            catalog = changed)
        reject {
            TrustedOnlinePluginFeed.verify(substitution, subSignature, key.public,
                accepted.sequence, accepted.digest)
        }
        val (next, nextSignature) = signedEnvelope(key, sequence = 12,
            catalog = changed)
        val latest = TrustedOnlinePluginFeed.verify(next, nextSignature,
            key.public, accepted.sequence, accepted.digest)
        assertEquals(12, latest.sequence)
        assertEquals("1.2.0", latest.catalog.entries[2].version)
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
        val bytes = javaClass.getResourceAsStream(
            "/extensions/MediaIntelligence-1.1.0.rxp")!!.use { it.readBytes() }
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
        val invalid = listOf(
            "http://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/feed/catalog-v1.json",
            "https://evil.example/FYL04232019/RexMee-Plugin-Feed/main/feed/catalog-v1.json",
            "https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/plugins/sites/../../Evil.rxp",
            "https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/feed/catalog-v1.json?version=2",
            "https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main/plugins/extensions/Injected.dex"
        )
        invalid.forEach { uri ->
            reject { OnlinePluginFeedHttpsTransport.fetch(uri, 65536) }
        }
    }
}
