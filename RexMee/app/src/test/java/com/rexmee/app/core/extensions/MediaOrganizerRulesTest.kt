package com.rexmee.app.core.extensions

import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryPublishBlocked
import com.rexmee.app.core.PublishMediaType
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.storage.ExtensionPackageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaOrganizerRulesTest {
    @Test fun officialPackagePlansOnlyFromScopedDataAndRejectsStaleOrDisabledRules() {
        val directory = Files.createTempDirectory("rexmee-media-organizer").toFile()
        try {
            val store = ExtensionPackageStore(directory)
            val proposal = File("../../plugins/metadata/MediaOrganizer.rxp").inputStream()
                .use { store.preview(it) }
            val installed = store.install(proposal, approvePublisher = true)
            val source = ScannedCloudItem(
                "Library", "video", "library", "/Library/Example (2024).mkv",
                "Example (2024).mkv", false, 42L
            )
            val movies = ScannedCloudItem(
                "Media", "movies", "media", "/Media/Movies", "Movies", true, null
            )
            val target = ScannedCloudItem(
                "Media", "work", "movies", "/Media/Movies/Example (2024)", "Example (2024)", true, null
            )
            val scan = DualScanResult(
                ScannedArea("Library", "library", listOf(source), true, "verified",
                    recursive = false, listedPaths = setOf("/Library")),
                ScannedArea("Media", "media", listOf(movies, target), true, "verified",
                    recursive = false, listedPaths = setOf("/Media", "/Media/Movies", target.path)),
                operationScoped = true
            )

            store.setEnabled(installed.manifest.id, true)
            val rules = store.publicationRules(installed.packageHash)
            val draft = rules.plan(scan, source, target, PublishMediaType.MOVIE)
            assertEquals(installed.packageHash, store.markRules().packageHash)
            assertEquals("[受限] Sample.mkv", store.markRules().markedName("Sample.mkv", com.rexmee.app.core.LibraryCareState.RESTRICTED))

            assertEquals(source, draft.source)
            assertEquals(target, draft.target)
            assertEquals(listOf("library"), draft.from.map { it.id })
            assertEquals(listOf("media", "movies", "work"), draft.to.map { it.id })
            assertEquals(installed.packageHash, draft.organizerPackageHash)
            assertFalse(rules.acceptsDestination(PublishMediaType.MOVIE, movies.path))
            assertThrows(LibraryPublishBlocked::class.java) {
                rules.plan(scan.copy(operationScoped = false), source, target, PublishMediaType.MOVIE)
            }
            assertThrows(IllegalArgumentException::class.java) {
                store.publicationRules("0".repeat(64))
            }
            store.setEnabled(installed.manifest.id, false)
            assertThrows(IllegalArgumentException::class.java) { store.markRules() }
            assertThrows(IllegalArgumentException::class.java) {
                store.publicationRules(installed.packageHash)
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
