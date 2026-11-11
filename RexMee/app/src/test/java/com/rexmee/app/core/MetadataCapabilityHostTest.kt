package com.rexmee.app.core

import com.rexmee.app.core.extensions.MetadataPluginPolicy
import com.rexmee.app.storage.ExtensionPackageStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MetadataCapabilityHostTest {
    private lateinit var folder: File
    private lateinit var store: ExtensionPackageStore

    @Before fun setUp() {
        folder = Files.createTempDirectory("tmdb-extension-test-").toFile()
        store = ExtensionPackageStore(File(folder, "packages"))
        MetadataCapabilityHost.clearForTests()
    }

    @After fun tearDown() {
        MetadataCapabilityHost.clearForTests()
        folder.deleteRecursively()
    }

    private fun load(version: String) =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(
            "extensions/TMDB-$version.rxp")) { "Missing signed TMDB test fixture $version" }

    @Test fun installEnablesRealCapabilitiesAndDisableBlocksAllEntryPoints() {
        assertTrue(MetadataCapabilityHost.providersFor(MetadataCapabilityIds.SEARCH).isEmpty())
        val preview = load("1.0.0").use { store.preview(it) }
        assertEquals(MetadataPluginPolicy.PLUGIN_ID, preview.inspected.manifest.id)
        assertEquals(MetadataPluginPolicy.BUNDLED_SHA256, preview.inspected.packageSha256)
        store.install(preview, approvePublisher = true)
        MetadataCapabilityHost.bind(store)
        assertTrue(MetadataCapabilityHost.providersFor(MetadataCapabilityIds.SEARCH).isEmpty())

        store.setEnabled(MetadataPluginPolicy.PLUGIN_ID, true)
        assertEquals(6, MetadataCapabilityIds.ALL.size)
        MetadataCapabilityIds.ALL.forEach { cap ->
            assertEquals(MetadataPluginPolicy.PLUGIN_ID,
                MetadataCapabilityHost.providersFor(cap).single().id)
        }
        assertEquals("zh-CN", store.metadataSnapshot().rules.locale)

        store.setEnabled(MetadataPluginPolicy.PLUGIN_ID, false)
        assertTrue(MetadataCapabilityHost.providersFor(MetadataCapabilityIds.SEARCH).isEmpty())
        try {
            MetadataCapabilityHost.searchMovie(MovieIdentity("Test", 2020), "not-a-real-token")
            fail("Disabled plugin must block before sending a network request")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("停用"))
        }
    }

    @Test fun samePublisherUpgradeRollbackAndExplicitUninstall() {
        val first = load("1.0.0").use { store.preview(it) }
        store.install(first, approvePublisher = true)
        store.setEnabled(MetadataPluginPolicy.PLUGIN_ID, true)
        val second = load("1.1.0").use { store.preview(it) }
        assertEquals("1.0.0", second.previousVersion)
        store.install(second, approvePublisher = false)
        assertEquals("1.1.0", store.metadataSnapshot().pluginVersion)
        assertEquals("1.0.0", store.find(MetadataPluginPolicy.PLUGIN_ID)?.rollbackVersion)
        store.rollback(MetadataPluginPolicy.PLUGIN_ID)
        assertEquals("1.0.0", store.metadataSnapshot().pluginVersion)
        store.uninstall(MetadataPluginPolicy.PLUGIN_ID)
        MetadataCapabilityHost.bind(store)
        assertTrue(MetadataCapabilityHost.providersFor(MetadataCapabilityIds.DETAIL).isEmpty())
    }

    @Test fun unknownOrFutureCapabilityCannotResolveSilently() {
        try {
            MetadataCapabilityHost.providersFor(MetadataCapability("metadata.movie.search", 2))
            fail("Unsupported capability version must be rejected")
        } catch (_: IllegalArgumentException) {}
        try {
            MetadataCapabilityHost.providersFor(MetadataCapability("metadata.movie.unknown"))
            fail("Unknown capability must be rejected")
        } catch (_: IllegalArgumentException) {}
    }
}
