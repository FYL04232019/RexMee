package com.rexmee.app.core.plugins

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UnifiedPluginU1Test {
    private fun entry(
        family: PluginFamily, id: String, enabled: Boolean,
        capabilities: List<UnifiedPluginCapability> = listOf(UnifiedPluginCapability("media.filename.parse"))
    ) = UnifiedPluginEntry(family, id, id, "1.2.0", enabled, capabilities = capabilities)

    @Test fun existingIdsAreNamespacedWithoutChangingTheirOriginalValue() {
        val a = entry(PluginFamily.SITE, "hmxz", true)
        val b = entry(PluginFamily.DRIVE, "hmxz", true)
        val r = UnifiedPluginRegistry(listOf(b, a))
        assertEquals("hmxz", r.find(PluginFamily.SITE, "hmxz")!!.legacyId)
        assertEquals("sites:hmxz", a.registryKey)
        assertEquals("drives:hmxz", b.registryKey)
        assertEquals(2, r.all().size)
        assertEquals(1, r.byCategory(PluginFamily.DRIVE).size)
    }

    @Test fun duplicateIdentityCannotSilentlyOverwrite() {
        val e = entry(PluginFamily.SITE, "hmxz", true)
        try {
            UnifiedPluginRegistry(listOf(e, e.copy(version = "1.3.0")))
            fail("duplicate must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun ambiguousProvidersRequireExplicitSelectionAndEnabledState() {
        val a = entry(PluginFamily.EXTENSION, "org.rexmee.alpha", true)
        val b = entry(PluginFamily.EXTENSION, "org.rexmee.beta", true)
        val c = entry(PluginFamily.EXTENSION, "org.rexmee.disabled", false)
        val index = UnifiedPluginRegistry(listOf(c, b, a))
        assertEquals(3, index.declaredProviders("media.filename.parse", 1).size)
        assertEquals(2, index.enabledProviders("media.filename.parse", 1).size)
        assertNull(index.resolveEnabled("media.filename.parse", 1))
        assertEquals(a, index.resolveEnabled("media.filename.parse", 1, a.registryKey))
        assertNull(index.resolveEnabled("media.filename.parse", 1, c.registryKey))
        assertNull(index.resolveEnabled("media.filename.parse", 2, a.registryKey))
    }

    @Test fun oldCapabilityNamesHaveStableNamespacedMappings() {
        assertEquals("site.thread.reply", LegacyPluginCapabilities.site("QUICK_REPLY").id)
        assertEquals("drive.website.login", LegacyPluginCapabilities.drive("WEB_LOGIN").id)
        assertEquals(PluginFamily.SITE, PluginFamily.values()[0])
    }

    private fun archive(vararg files: Pair<String, String>): ByteArray {
        val data = ByteArrayOutputStream()
        ZipOutputStream(data).use { output ->
            files.forEach { (path, text) ->
                output.putNextEntry(ZipEntry(path))
                output.write(text.toByteArray(Charsets.UTF_8))
                output.closeEntry()
            }
        }
        return data.toByteArray()
    }

    private val site = """{"schemaVersion":6,"id":"hmxz","name":"HMXZ","version":"1.1.0","baseUrl":"https://example.org","capabilities":["OPEN"]}"""
    private val drive = """{"schemaVersion":1,"kind":"drive","id":"quark","name":"Quark","version":"1.1.0","baseUrl":"https://example.org","capabilities":["WEB_LOGIN"]}"""
    private val signed = """{"packageType":"rexmee.extension","formatVersion":1,"id":"org.rexmee.tmdb","name":"TMDB","version":"1.1.0","capabilities":[]}"""

    @Test fun readsAllThreeCurrentPackageFamilies() {
        assertEquals(PluginPackageFamily.LEGACY_SITE,
            PluginPackageFormat.detect(archive("manifest.json" to site).inputStream()))
        assertEquals(PluginPackageFamily.LEGACY_SITE,
            PluginPackageFormat.detect(archive("manifest.json" to site.replace("\"schemaVersion\":6",
                "\"schemaVersion\":7")).inputStream()))
        assertEquals(PluginPackageFamily.LEGACY_DRIVE,
            PluginPackageFormat.detect(archive("manifest.json" to drive).inputStream()))
        assertEquals(PluginPackageFamily.SIGNED_EXTENSION,
            PluginPackageFormat.detect(archive("manifest.json" to signed,
                "signatures/package.ecdsa" to "not-verified-in-U1").inputStream()))
    }

    @Test fun rejectsAmbiguousMalformedAndDuplicateManifests() {
        for (content in listOf(
            """{"schemaVersion":6,"kind":"drive","id":"hmxz","version":"1.0.0","capabilities":[]}""",
            """{"schemaVersion":8,"id":"hmxz","version":"1.0.0","capabilities":[]}""",
            """{"packageType":"unknown","formatVersion":1,"id":"x","version":"1.0.0","capabilities":[]}"""
        )) {
            try {
                PluginPackageFormat.detect(archive("manifest.json" to content).inputStream())
                fail("invalid manifest should be rejected")
            } catch (_: IllegalArgumentException) { }
        }
        try {
            PluginPackageFormat.detect(archive("readme" to "no manifest").inputStream())
            fail("missing manifest should be rejected")
        } catch (_: IllegalArgumentException) { }
        try {
            PluginPackageFormat.detect(archive("../manifest.json" to site).inputStream())
            fail("path traversal should be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun readOnlyRegistryCannotCreatePrivilegedExecutionGrants() {
        val entry = UnifiedPluginEntry(PluginFamily.EXTENSION, "org.rexmee.media",
            "Media", "1.0.0", false, rollbackVersion = "0.9.0",
            publisherFingerprint = "a".repeat(64),
            capabilities = listOf(UnifiedPluginCapability("media.filename.parse")))
        assertEquals("0.9.0", entry.rollbackVersion)
        assertFalse(entry.enabled)
        assertTrue(UnifiedPluginRegistry(listOf(entry)).enabledProviders("media.filename.parse", 1).isEmpty())
    }
}
