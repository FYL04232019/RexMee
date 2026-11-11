package com.rexmee.app.core.plugins

import com.rexmee.app.core.DrivePluginCapability
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.storage.PluginVersionPolicy
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UnifiedPluginU2Test {
    private fun zip(vararg parts: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            parts.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun versionsAreNumericAndAllowRollbackCandidateComparisons() {
        assertTrue(PluginVersionPolicy.compare("1.10.0", "1.9.9") > 0)
        assertTrue(PluginVersionPolicy.compare("0.9.0", "1.0.0") < 0)
        assertTrue(PluginVersionPolicy.compare("1.1.0", "1.0.99") > 0)
        assertEquals(0, PluginVersionPolicy.compare("1.0.0", "1.0.0"))
        for (bad in listOf("-1.0.0", "1.0", "1.0.0.0", "v1.0.0")) {
            try {
                PluginVersionPolicy.compare(bad, "1.0.0")
                fail("invalid version accepted: $bad")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun originalDriveIdentityCannotChangeDuringUpgrade() {
        val a = DrivePluginSpec("quark", "夸克", "1.0.0",
            "https://pan.quark.cn", setOf(DrivePluginCapability.WEB_LOGIN))
        val b = a.copy(version = "1.1.0")
        val renamedOrigin = b.copy(baseUrl = "https://untrusted.example.org")
        assertTrue(a.sameIdentity(b))
        assertFalse(a.sameIdentity(renamedOrigin))
        assertEquals("quark", b.id)
    }

    @Test fun singlePackageSelectionRequiresOnlyContentNotFilenameOrCategory() {
        val site = """{"schemaVersion":6,"id":"sample","name":"Sample","version":"1.0.0","baseUrl":"https://example.org","capabilities":["OPEN"]}"""
        val drive = """{"schemaVersion":1,"kind":"drive","id":"quark","name":"Quark","version":"1.0.0","baseUrl":"https://pan.quark.cn","capabilities":["WEB_LOGIN"]}"""
        val extension = """{"packageType":"rexmee.extension","formatVersion":1,"id":"org.rexmee.sample","name":"Sample","version":"1.0.0","capabilities":[]}"""
        val archives = listOf(
            PluginPackageFamily.LEGACY_SITE to zip("manifest.json" to site),
            PluginPackageFamily.LEGACY_DRIVE to zip("manifest.json" to drive),
            PluginPackageFamily.SIGNED_EXTENSION to zip("manifest.json" to extension)
        )
        archives.forEach { (expected, bytes) ->
            assertEquals(expected, PluginPackageFormat.detect(bytes.inputStream()))
        }
    }

    @Test fun probeRejectsZipBombEvenWhenCompressedArchiveIsSmall() {
        val drive = """{"schemaVersion":1,"kind":"drive","id":"quark","name":"Quark","version":"1.0.0","baseUrl":"https://pan.quark.cn","capabilities":["WEB_LOGIN"]}"""
        val archive = zip("manifest.json" to drive,
            "payload.txt" to "Z".repeat(4 * 1024 * 1024 + 1))
        assertTrue(archive.size < 1024 * 1024)
        try {
            PluginPackageFormat.detect(archive.inputStream())
            fail("inflated content must be bounded")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun malformedAmbiguousInputIsNeverRoutedToAnyStore() {
        val invalid = """{"schemaVersion":1,"kind":"drive","packageType":"rexmee.extension","formatVersion":1,"id":"quark","version":"1.0.0","capabilities":["WEB_LOGIN"]}"""
        try {
            PluginPackageFormat.detect(zip("manifest.json" to invalid).inputStream())
            fail("ambiguous family accepted")
        } catch (_: IllegalArgumentException) { }
    }
}
