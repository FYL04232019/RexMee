package com.rexmee.app.core.plugins

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.UnifiedInstallPreview
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

/**
 * Signed catalog source separation: a private GitHub repo can be offline, but
 * no failed network read may overwrite an already installed signed package.
 */
class TrustedPluginCatalogU4bTest {
    private fun catalog() = TrustedPluginCatalog.parse(
        javaClass.getResourceAsStream("/plugin_catalog/catalog-v1.json")!!.use { it.readBytes() })

    private fun media() = requireNotNull(catalog().find(
        PluginFamily.EXTENSION, "org.rexmee.media-intelligence"))

    private fun archive(version: String) =
        if (version == "1.13.0") java.io.File("../../plugins/metadata/MediaIntelligence.rxp").readBytes()
        else javaClass.getResourceAsStream("/extensions/MediaIntelligence-" + version + ".rxp")!!
            .use { it.readBytes() }

    private fun rejects(block: () -> Unit) {
        try {
            block()
            fail("Unverified remote or embedded plugin unexpectedly accepted")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun trustedUpdateCountsNeverClaimUnknownRemoteVersionsAreKnown() {
        val index = catalog()
        val media = media()
        val tmdb = requireNotNull(index.find(PluginFamily.EXTENSION, "org.rexmee.tmdb"))
        val organizer = requireNotNull(index.find(PluginFamily.EXTENSION, "org.rexmee.media-organizer"))
        fun installed(item: TrustedCatalogEntry, version: String) = UnifiedPluginEntry(
            item.family, item.id, item.name, version, true,
            publisherFingerprint = item.publisherFingerprint,
            capabilities = item.capabilities)
        val local = UnifiedPluginRegistry(listOf(
            installed(media, "1.0.0"),
            installed(tmdb, tmdb.version),
            installed(organizer, "99.0.0")))
        val result = index.updateSummary(local) { id ->
            if (id == tmdb.id) "0".repeat(64) else null
        }
        assertEquals(listOf(media), result.updates)
        assertEquals(listOf(tmdb), result.identityReviews)
        assertEquals(listOf(organizer), result.localNewer)
        assertFalse(result.updates.contains(organizer))
        assertFalse(result.updates.contains(tmdb))
        assertEquals(8, index.entries.size)
    }

    @Test fun exactPinnedOnlineArchiveUsesOriginalSignedPreviewWithoutEmbeddedFallback() {
        val dir = Files.createTempDirectory("rexmee-u4b-online-").toFile()
        try {
            val item = media()
            val stored = ExtensionPackageStore(dir)
            var requested = 0
            var fallback = 0
            val reader = CatalogPackageTransport { url, maxBytes ->
                requested++
                assertEquals(catalog().downloadUrl(item), url)
                assertEquals(item.size, maxBytes)
                archive("1.13.0")
            }
            val acquired = TrustedCatalogInstaller(catalog(), reader).acquire(
                item, embeddedBytes = {
                    fallback++
                    error("Pinned online package must not invoke embedded fallback")
                }, previewer = {
                    UnifiedInstallPreview.Extension(stored.preview(it))
                })
            assertEquals(TrustedCatalogPackageSource.PINNED_REMOTE, acquired.source)
            assertEquals(item.sha256, acquired.proposal.packageSha256)
            assertEquals(item.id, acquired.proposal.preview.id)
            assertEquals(1, requested)
            assertEquals(0, fallback)
            assertNull(stored.find(item.id))
            // No store state changes before explicit approval by the caller.
            val approved = acquired.proposal.preview as UnifiedInstallPreview.Extension
            val active = stored.install(approved.preview, approvePublisher = true)
            assertEquals(item.sha256, active.packageHash)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun privateGithubAndNetworkOutageUseExactEmbeddedBytesAfterReadOnlyFailure() {
        val dir = Files.createTempDirectory("rexmee-u4b-private-").toFile()
        try {
            val index = catalog()
            val item = media()
            val store = ExtensionPackageStore(dir)
            val initial = store.install(
                store.preview(ByteArrayInputStream(archive("1.0.0"))),
                approvePublisher = true)
            store.setEnabled(item.id, true)
            var calls = 0
            val unavailable = TrustedCatalogInstaller(index,
                CatalogPackageTransport { _, _ ->
                    calls++
                    throw CatalogTransportUnavailable("Private repository: HTTP 404")
                })
            val result = unavailable.acquire(item,
                embeddedBytes = { archive("1.13.0") },
                previewer = { UnifiedInstallPreview.Extension(store.preview(it)) })
            assertEquals(TrustedCatalogPackageSource.SIGNED_APK, result.source)
            assertEquals(1, calls)
            assertEquals(initial.packageHash, store.find(item.id)?.packageHash)
            val upgraded = store.install(
                (result.proposal.preview as UnifiedInstallPreview.Extension).preview,
                approvePublisher = false, approvePublisherChange = true)
            assertEquals(item.sha256, upgraded.packageHash)
            assertEquals(listOf(upgraded.packageHash + ".rxp"),
                dir.resolve(upgraded.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
            assertTrue(upgraded.enabled)
            // Once private source is known, caller may skip further network attempts.
            val offline = unavailable.acquire(item,
                embeddedBytes = { archive("1.13.0") },
                previewer = { UnifiedInstallPreview.Extension(store.preview(it)) },
                allowRemote = false)
            assertEquals(TrustedCatalogPackageSource.SIGNED_APK, offline.source)
            assertEquals(1, calls)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun corruptOnlineResponseNeverSilentlyFallsBackToAPKAndCannotChangeStore() {
        val dir = Files.createTempDirectory("rexmee-u4b-corrupt-").toFile()
        try {
            val index = catalog()
            val item = media()
            val store = ExtensionPackageStore(dir)
            val installed = store.install(store.preview(
                ByteArrayInputStream(archive("1.0.0"))), approvePublisher = true)
            store.setEnabled(item.id, true)
            var fallback = 0
            val altered = archive("1.13.0").clone().also {
                it[it.size - 1] = (it.last().toInt() xor 0x40).toByte()
            }
            val downloader = TrustedCatalogInstaller(index,
                CatalogPackageTransport { _, _ -> altered })
            rejects {
                downloader.acquire(item,
                    embeddedBytes = { fallback++; archive("1.13.0") },
                    previewer = { UnifiedInstallPreview.Extension(store.preview(it)) })
            }
            assertEquals(0, fallback)
            assertEquals(installed.packageHash, store.find(item.id)?.packageHash)
            assertEquals("1.0.0", store.find(item.id)?.manifest?.version)

            val badAsset = TrustedCatalogInstaller(index,
                CatalogPackageTransport { _, _ ->
                    throw CatalogTransportUnavailable("Offline")
                })
            rejects {
                badAsset.acquire(item,
                    embeddedBytes = { altered },
                    previewer = { UnifiedInstallPreview.Extension(store.preview(it)) })
            }
            assertEquals(installed.packageHash, store.find(item.id)?.packageHash)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun rejectedUnexpectedHttpPolicyDoesNotMasqueradeAsOfflineAvailability() {
        val index = catalog()
        val item = media()
        var fallback = false
        val blocked = TrustedCatalogInstaller(index,
            CatalogPackageTransport { _, _ -> throw IllegalArgumentException("HTTP redirect blocked") })
        rejects {
            blocked.acquire(item, embeddedBytes = {
                fallback = true
                archive("1.13.0")
            }, previewer = { error("Unexpected preview") })
        }
        assertFalse(fallback)
    }
}
