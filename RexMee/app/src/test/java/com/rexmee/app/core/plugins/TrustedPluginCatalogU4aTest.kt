package com.rexmee.app.core.plugins

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.UnifiedInstallPreview
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class TrustedPluginCatalogU4aTest {
    private fun originalBytes() =
        javaClass.getResourceAsStream("/plugin_catalog/catalog-v1.json")!!.use { it.readBytes() }

    private fun catalog(): TrustedPluginCatalog = TrustedPluginCatalog.parse(originalBytes())

    private fun signedMedia(version: String = "1.5.0") =
        if (version == "1.5.0") java.io.File("../../plugins/metadata/MediaIntelligence.rxp").readBytes()
        else javaClass.getResourceAsStream("/extensions/MediaIntelligence-$version.rxp")!!
            .use { it.readBytes() }

    private fun signedOlderMedia() = javaClass.getResourceAsStream(
        "/extensions/MediaIntelligence-1.0.0.rxp")!!.use { it.readBytes() }

    private fun mutatingIndex(transform: (JSONObject) -> Unit): ByteArray {
        val value = JSONObject(originalBytes().toString(Charsets.UTF_8))
        transform(value)
        return value.toString().toByteArray(Charsets.UTF_8)
    }

    private fun reject(task: () -> Unit) {
        try {
            task()
            fail("Untrusted catalog or archive unexpectedly accepted")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun historicalStreamDeclarationDoesNotGrantRuntimePermission() {
        val stream = UnifiedPluginCapability("media.stream.inspect")
        val original = catalog()
        assertTrue(original.entries.any { it.family == PluginFamily.EXTENSION &&
            stream in it.capabilities })
        assertNull(HostCapabilityPolicy.permission(PluginFamily.EXTENSION, stream))
    }

    @Test fun previouslyEnabledStreamPluginIsExcludedFromStoreAndAvailableCatalog() {
        val catalog = catalog()
        val item = requireNotNull(catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.stream-intelligence"))
        assertTrue(item.capabilities.contains(UnifiedPluginCapability("media.filename.parse")))
        assertFalse(item in catalog.availableEntries)
        assertTrue(catalog.availableEntries.any { it.id == "org.rexmee.media-intelligence" })

        val bytes = java.io.File("../../plugins/samples/StreamIntelligence.rxp").readBytes()
        val dir = Files.createTempDirectory("rexmee-retired-stream-").toFile()
        try {
            val store = ExtensionPackageStore(dir)
            val pluginDir = dir.resolve(item.id)
            val objects = pluginDir.resolve("objects").apply { mkdirs() }
            val archive = objects.resolve(item.sha256 + ".rxp").apply { writeBytes(bytes) }
            val legacyState = JSONObject().put("active", item.sha256)
                .put("previous", JSONObject.NULL).put("fingerprint", item.publisherFingerprint)
                .put("enabled", true).toString()
            pluginDir.resolve("state.json").writeText(legacyState)

            assertNull(store.find(item.id))
            assertTrue(store.all().isEmpty())
            reject { store.setEnabled(item.id, true) }
            reject { store.preview(ByteArrayInputStream(bytes)) }
            assertArrayEquals(bytes, archive.readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun approvedEightEntriesHaveExactIdentityAndImmutableSourceUrls() {
        val catalog = catalog()
        assertEquals(8, catalog.entries.size)
        assertEquals(2, catalog.entries.count { it.family == PluginFamily.SITE })
        assertEquals(1, catalog.entries.count { it.family == PluginFamily.DRIVE })
        assertEquals(5, catalog.entries.count { it.family == PluginFamily.EXTENSION })
        assertEquals(3, catalog.entries.count { it.sample })
        assertEquals(8, catalog.entries.map { it.registryKey }.distinct().size)
        val trustedPrefix =
            "https://raw.githubusercontent.com/FYL04232019/RexMee/" +
                TrustedPluginCatalog.SNAPSHOT_COMMIT + "/plugins/"
        for (entry in catalog.entries) {
            assertTrue(catalog.downloadUrl(entry).startsWith(trustedPrefix))
            assertFalse(catalog.downloadUrl(entry).contains("/main/"))
            assertTrue(entry.sha256.matches(Regex("[a-f0-9]{64}")))
            assertTrue(entry.capabilities.isNotEmpty())
            assertEquals(CatalogVersionState.NOT_INSTALLED,
                catalog.versionState(entry, null))
            assertEquals(CatalogVersionState.SAME_VERSION,
                catalog.versionState(entry, entry.version))
            assertEquals(CatalogVersionState.LOCAL_NEWER,
                catalog.versionState(entry, "99.0.0"))
        }
        val media = requireNotNull(catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.media-intelligence"))
        assertEquals(CatalogVersionState.UPDATE_AVAILABLE,
            catalog.versionState(media, "1.0.0"))
        assertEquals("metadata", media.category)
        assertEquals("plugins/metadata/MediaIntelligence.rxp", media.path)
        assertEquals(CatalogVersionState.UPDATE_AVAILABLE, catalog.versionState(media, "1.1.0"))
        assertFalse(media.sample)
        assertTrue(requireNotNull(catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.demo-media")).sample)
        assertFalse(requireNotNull(catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.tmdb")).sample)
    }

    @Test fun alteredCatalogOriginFilesCapsSignersAndDuplicateKeysNeverBecomeTrusted() {
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.put("origin", "evil-user/other-project")
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.getJSONArray("entries").getJSONObject(0)
                    .put("path", "plugins/drives/../samples/Evil.rxp")
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.getJSONArray("entries").getJSONObject(1)
                    .put("publisherFingerprint", "b".repeat(64))
                    .put("declaredPermissions", JSONObject()
                        .put("cloudWrite", true)
                        .put("mediaBytes", false)
                        .put("networkDomains", org.json.JSONArray()))
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.getJSONArray("entries").getJSONObject(0)
                    .getJSONArray("capabilities").getJSONObject(0)
                    .put("id", "cloud.file.write")
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.getJSONArray("entries").put(
                    root.getJSONArray("entries").getJSONObject(0))
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.put("schemaVersion", 99)
            })
        }
        reject {
            TrustedPluginCatalog.parse(mutatingIndex { root ->
                root.getJSONArray("entries").getJSONObject(0)
                    .put("sha256", "0")
            })
        }
    }

    @Test fun fullVerifiedSignedPackageUpgradesViaOriginalStoreAndRollsBack() {
        val dir = Files.createTempDirectory("rexmee-u4a-catalog-").toFile()
        try {
            val store = ExtensionPackageStore(dir)
            val media = requireNotNull(catalog().find(PluginFamily.EXTENSION,
                "org.rexmee.media-intelligence"))
            val before = store.install(
                store.preview(ByteArrayInputStream(signedMedia("1.1.0"))), approvePublisher = true)
            assertEquals("1.1.0", before.manifest.version)
            store.setEnabled(before.manifest.id, true)

            val approved = TrustedCatalogInstaller(catalog())
            val updated = approved.verifyAndPreview(media, signedMedia()) { input ->
                UnifiedInstallPreview.Extension(store.preview(input))
            }
            assertEquals(media.id, updated.preview.id)
            assertEquals(media.version, updated.preview.version)
            assertEquals(media.publisherFingerprint,
                (updated.preview as UnifiedInstallPreview.Extension)
                    .preview.inspected.publisherFingerprint)
            assertEquals(media.sha256, updated.packageSha256)
            assertEquals("1.1.0", updated.preview.previousVersion)

            val change = (updated.preview as UnifiedInstallPreview.Extension).preview
            assertNotNull(change.publisherChange)
            reject { store.install(change, approvePublisher = false) }
            assertEquals(before.packageHash, store.find(media.id)?.packageHash)
            val installed = store.install(change, approvePublisher = false, approvePublisherChange = true)
            assertEquals("1.5.0", installed.manifest.version)
            assertEquals("1.1.0", installed.rollbackVersion)
            assertTrue(installed.enabled)
            store.rollback(media.id)
            assertEquals("1.1.0", store.find(media.id)?.manifest?.version)
            assertEquals(before.packageHash, store.find(media.id)?.packageHash)
            assertEquals(before.publisherFingerprint, store.find(media.id)?.publisherFingerprint)
            assertTrue(store.find(media.id)?.enabled == true)
        } finally { dir.deleteRecursively() }
    }

    @Test fun corruptOrAlternateDownloadsFailBeforeInstallerPreviewOrStorageMutation() {
        val catalog = catalog()
        val media = requireNotNull(catalog.find(PluginFamily.EXTENSION,
            "org.rexmee.media-intelligence"))
        val installer = TrustedCatalogInstaller(catalog)
        var previews = 0
        val checkedPreview: (java.io.InputStream) -> UnifiedInstallPreview = {
            previews++
            throw IllegalStateException("Byte verification must run first")
        }
        reject {
            installer.verifyAndPreview(media, signedOlderMedia(), checkedPreview)
        }
        val modified = signedMedia().clone()
        modified[modified.size - 1] = (modified.last().toInt() xor 0x01).toByte()
        reject {
            installer.verifyAndPreview(media, modified, checkedPreview)
        }
        reject {
            installer.verifyAndPreview(media, byteArrayOf(), checkedPreview)
        }
        assertEquals(0, previews)
    }

    @Test fun offlineAndUnexpectedPackageFailureCannotChangeActiveSignedPlugin() {
        val folder = Files.createTempDirectory("rexmee-u4a-offline-").toFile()
        try {
            val catalog = catalog()
            val item = requireNotNull(catalog.find(PluginFamily.EXTENSION,
                "org.rexmee.media-intelligence"))
            val store = ExtensionPackageStore(folder)
            store.install(store.preview(ByteArrayInputStream(signedOlderMedia())),
                approvePublisher = true)
            store.setEnabled(item.id, true)
            val original = requireNotNull(store.find(item.id))
            val noNetwork = TrustedCatalogInstaller(catalog,
                CatalogPackageTransport { url, _ ->
                    assertTrue(url.contains(TrustedPluginCatalog.SNAPSHOT_COMMIT))
                    throw IllegalStateException("Airplane mode")
                })
            try {
                noNetwork.downloadAndPreview(item) {
                    UnifiedInstallPreview.Extension(store.preview(it))
                }
                fail("offline unexpectedly downloaded a package")
            } catch (e: IllegalStateException) {
                assertTrue(e.message.orEmpty().contains("Airplane"))
            }
            assertEquals(original.packageHash, store.find(item.id)?.packageHash)
            assertEquals(original.manifest.version, store.find(item.id)?.manifest?.version)
            assertTrue(store.find(item.id)?.enabled == true)
            val corrupted = TrustedCatalogInstaller(catalog,
                CatalogPackageTransport { _, _ -> signedOlderMedia() })
            reject {
                corrupted.downloadAndPreview(item) {
                    UnifiedInstallPreview.Extension(store.preview(it))
                }
            }
            assertEquals(original.packageHash, store.find(item.id)?.packageHash)
        } finally { folder.deleteRecursively() }
    }
}
