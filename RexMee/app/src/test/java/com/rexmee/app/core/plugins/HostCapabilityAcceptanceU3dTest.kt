package com.rexmee.app.core.plugins

import com.rexmee.app.core.DriveLoginGuard
import com.rexmee.app.core.DrivePluginCapability
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.DriveSessionStage
import com.rexmee.app.core.SitePluginAction
import com.rexmee.app.core.SitePluginCapability
import com.rexmee.app.core.SitePluginFailure
import com.rexmee.app.core.SitePluginRegistry
import com.rexmee.app.core.SitePluginRuntime
import com.rexmee.app.core.SitePluginSpec
import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.core.extensions.FilenameParameters
import com.rexmee.app.storage.ExtensionPackageStore
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

/** Actual signed archive + legacy adapters + host gate; no network or cloud writes. */
class HostCapabilityAcceptanceU3dTest {
    private fun rejects(code: HostDispatchError, task: () -> Unit) {
        try {
            task()
            fail("Expected U3d rejection: " + code)
        } catch (e: HostDispatchException) {
            assertEquals(code, e.code)
        }
    }

    private fun mediaRegistry(store: ExtensionPackageStore) = UnifiedPluginRegistry(
        store.all().map { item -> UnifiedPluginEntry(
            family = PluginFamily.EXTENSION,
            legacyId = item.manifest.id,
            name = item.manifest.name,
            version = item.manifest.version,
            enabled = item.enabled,
            publisherFingerprint = item.publisherFingerprint,
            capabilities = item.manifest.capabilities.map {
                UnifiedPluginCapability(it.id, it.version)
            }
        ) }
    )

    private fun archive(version: String) =
        javaClass.getResourceAsStream("/extensions/MediaIntelligence-" + version + ".rxp")!!
            .use { it.readBytes() }

    private fun receipt(
        store: ExtensionPackageStore,
        gate: HostCapabilityDispatcher,
        id: String,
        name: String
    ): HostCapabilityOutput.FilenameResult {
        val cap = UnifiedPluginCapability(ExtensionMediaEngine.PARSE)
        val request = HostCapabilityRequest(cap, "extensions:" + id,
            setOf(HostPermission.LOCAL_FILENAME_RULES))
        val typed = gate.beginTyped(request, HostCapabilityInput.Filename(name))
        val actual = store.runMediaCapability(id, ExtensionMediaEngine.PARSE, name)
        return gate.completeTyped(typed, HostCapabilityOutput.FilenameResult(
            actual.pluginId, actual.pluginVersion, actual.capability, actual.originalName,
            actual.tags.size
        )) as HostCapabilityOutput.FilenameResult
    }

    @Test fun confirmedMoviePlanOnlyRunsWithEnabledVerifiedPlugin() {
        val folder = Files.createTempDirectory("rexmee-confirmed-movie-plan-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val archive = java.io.File("../../plugins/metadata/MediaIntelligence.rxp").readBytes()
            val installed = store.install(store.preview(ByteArrayInputStream(archive)), approvePublisher = true)
            val catalog = TrustedPluginCatalog.parse(requireNotNull(
                javaClass.getResourceAsStream("/plugin_catalog/catalog-v1.json")).use { it.readBytes() })
            val gate = HostCapabilityDispatcher(
                registry = { mediaRegistry(store) },
                verifiedEvidence = { entry -> store.find(entry.legacyId)?.packageHash })
            val adapter = MediaFilenameCapabilities(store, gate)
            val promotion = " 『韩×影特效字幕公众号： Movie、徒』 "
            val turtle = "[x265 高码]红海龟.La tortue rouge.2016.BluRay.1080P.H265.10bit.无台词"
            fun plan() = adapter.plan(turtle + promotion + ".mp4", "红海龟", 2016, 337703, catalog)
            rejects(HostDispatchError.NOT_ENABLED) { plan() }
            store.setEnabled(installed.manifest.id, true)
            val approved = plan()
            assertEquals("红海龟 (2016) {tmdb-337703} - BluRay.1080p.H265.10bit.mp4",
                approved.filename)
            val porco = adapter.plan(
                "[x265 高码]红猪.1992.H265.1080P.国粤日英韩五语.中日特效字幕" + promotion + ".mp4",
                "红猪", 1992, 11621, catalog)
            assertEquals("红猪 (1992) {tmdb-11621} - 1080p.H265.mp4",
                porco.filename)
            val yamadaSource =
                "[x265 高码]我的邻居山田君.1999.BluRay.1080P.H265.10bit.国日双语.中日特效字幕"
            val yamada = adapter.plan(yamadaSource + promotion + ".mkv", "我的邻居山田君", 1999, 16198, catalog)
            assertEquals("我的邻居山田君 (1999) {tmdb-16198} - BluRay.1080p.H265.10bit.mkv",
                yamada.filename)
            assertEquals(yamadaSource + promotion + ".mkv", yamada.originalFilename)
            val mixed = adapter.plan(
                "CD1.红猪.1992.1080p.H265.DDP5.1.Extended Cut.CHS.『珍藏版』" + promotion + ".mkv",
                "红猪", 1992, 11621, catalog)
            assertEquals("红猪 (1992) {tmdb-11621} - 1080p.H265.DDP5.1.mkv",
                mixed.filename)
            fun checkName(raw: String, title: String, year: Int, id: Int, expected: String) {
                val result = adapter.plan(raw, title, year, id, catalog)
                assertEquals("$title ($year) {tmdb-$id}", result.folder)
                assertEquals(expected, result.filename)
                assertEquals(result.filename, adapter.plan(result.filename, title, year, id, catalog).filename)
            }
            val asura = "阿修罗 (2016) {tmdb-408620}"
            checkName("$asura - 1080p.BluRay.DTS.x265-10bit-HDS.mkv", "阿修罗", 2016, 408620,
                "$asura - BluRay.1080p.H265.10bit.DTS.mkv")
            checkName("[WEB-DL][HEVC][HDR10][DDP5.1][PROPER][REPACK][V2].mkv", "Film", 2024, 99,
                "Film (2024) {tmdb-99} - WEB-DL.H265.HDR10.DDP5.1.mkv")
            checkName("The.Web.1080P.{tmdb-265}.V2.HDS.mkv", "The Web 1080P", 2024, 265,
                "The Web 1080P (2024) {tmdb-265}.mkv")
            checkName("Movie.2020.WEBster.NotHDR.1080Plus.mkv", "Movie", 2020, 1080,
                "Movie (2020) {tmdb-1080}.mkv")
            val packageHash = requireNotNull(approved.packageHash)
            assertTrue(adapter.isCurrentPlan(packageHash))
            store.setEnabled(installed.manifest.id, false)
            assertFalse(adapter.isCurrentPlan(packageHash))
            rejects(HostDispatchError.NOT_ENABLED) { plan() }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun organizeParseRequiresEnabledOfficialSignerAndReturnsOnlyRecognition() {
        val folder = Files.createTempDirectory("rexmee-organize-suggestions-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val installed = store.install(
                store.preview(ByteArrayInputStream(archive("1.1.0"))), approvePublisher = true)
            val catalog = requireNotNull(javaClass.getResourceAsStream("/plugin_catalog/catalog-v1.json"))
                .use { it.readBytes() }
            val trusted = TrustedPluginCatalog.parse(catalog)
            val gate = HostCapabilityDispatcher(
                registry = { mediaRegistry(store) },
                verifiedEvidence = { entry -> store.find(entry.legacyId)?.packageHash })
            val suggestions = MediaFilenameCapabilities(store, gate)
            val filename = "Avatar.2009.2160p.WEB-DL.H265.mkv"
            rejects(HostDispatchError.NOT_ENABLED) { suggestions.parse(filename, trusted) }

            store.setEnabled(installed.manifest.id, true)
            val wrongSigner = catalog.toString(Charsets.UTF_8)
                .replace(requireNotNull(trusted.find(PluginFamily.EXTENSION,
                    installed.manifest.id)?.publisherFingerprint), "f".repeat(64))
            assertThrows(IllegalArgumentException::class.java) {
                suggestions.parse(filename, TrustedPluginCatalog.parse(wrongSigner.toByteArray()))
            }
            val obsolete = assertThrows(IllegalArgumentException::class.java) {
                suggestions.parse(filename, trusted)
            }
            assertEquals(FilenameParameters.UPDATE,obsolete.message)
            val updated = store.preview(java.io.File("../../plugins/metadata/MediaIntelligence.rxp").inputStream())
            store.install(updated, approvePublisher = false, approvePublisherChange = true)
            val result = suggestions.parse(filename, trusted)
            assertEquals(installed.manifest.id, result.pluginId)
            assertEquals("1.16.0", result.pluginVersion)
            assertEquals("Avatar", result.title)
            assertEquals(2009, requireNotNull(result.year))
            assertEquals("2160p", result.fields()["resolution"])
            assertEquals(filename, result.originalName)
            assertEquals(ExtensionMediaEngine.PARSE, result.capability)
            val undated = suggestions.parse("Avatar.mkv", trusted)
            assertNull(undated.year)
            assertEquals("Avatar.mkv", undated.originalName)
            store.setEnabled(installed.manifest.id, false)
            rejects(HostDispatchError.NOT_ENABLED) { suggestions.parse(filename, trusted) }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun legacyAdvisoryDeclarationCannotBeInvokedOrSelected() {
        val folder = Files.createTempDirectory("rexmee-retired-advice-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val installed = store.install(store.preview(ByteArrayInputStream(archive("1.1.0"))), approvePublisher = true)
            store.setEnabled(installed.manifest.id, true)
            val gate = HostCapabilityDispatcher({ mediaRegistry(store) },
                { entry -> store.find(entry.legacyId)?.packageHash })
            val cap = UnifiedPluginCapability("media.naming.suggest")
            val key = "extensions:" + installed.manifest.id
            val request = HostCapabilityRequest(cap, key, setOf(HostPermission.LOCAL_FILENAME_RULES), true)
            val state = gate.state(key, cap)
            assertTrue(state.declared)
            assertFalse(state.supported)
            assertFalse(state.callable)
            assertFalse(HostCapabilityContracts.inputValid(cap, HostCapabilityInput.Filename("Avatar.2009.mkv")))
            assertTrue(runCatching { gate.begin(request) }.isFailure)
            assertTrue(runCatching { gate.beginTyped(request, HostCapabilityInput.Filename("Avatar.2009.mkv")) }.isFailure)
            assertTrue(runCatching { store.runMediaCapability(installed.manifest.id, cap.id, "Avatar.2009.mkv") }.isFailure)
            assertEquals("1.1.0", receipt(store, gate, installed.manifest.id, "Avatar.2009.mkv").pluginVersion)
        } finally { folder.deleteRecursively() }
    }

    @Test fun signedAdvisoryRetirementPreservesParsingAndCanonicalPlanAcrossUpgrade() {
        val folder = Files.createTempDirectory("rexmee-naming-retirement-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val previous = java.io.File("../tests/fixtures/plugins/MediaIntelligence/1.6.0/MediaIntelligence.rxp").readBytes()
            val current = java.io.File("../../plugins/metadata/MediaIntelligence.rxp").readBytes()
            val old = store.install(store.preview(ByteArrayInputStream(previous)), approvePublisher = true)
            val id = old.manifest.id
            store.setEnabled(id, true)
            val file = "Zootopia.2.2025.2160p.x265.10bit.DDP5.1.English.Cantonese.Taiwanes.CHS.ENG.mp4"
            fun requiresUpdate() {
                val parse = assertThrows(IllegalArgumentException::class.java) {
                    store.runMediaCapability(id, ExtensionMediaEngine.PARSE, file)
                }
                assertTrue(filenameAnalysisFailure(parse).contains("更新 Media Intelligence"))
                val plan = assertThrows(IllegalArgumentException::class.java) {
                    store.runMovieNaming(id, file, "疯狂动物城2", 2025, 1084242)
                }
                assertEquals(parse.message, plan.message)
            }
            requiresUpdate()
            val prior = java.io.File("../tests/fixtures/plugins/MediaIntelligence/1.10.0/MediaIntelligence.rxp")
            val priorState = store.install(store.preview(prior.inputStream()), approvePublisher = false)
            assertTrue(priorState.enabled)
            requiresUpdate()
            val update = store.preview(ByteArrayInputStream(current))
            val now = store.install(update, approvePublisher = false)
            assertEquals("1.16.0", now.manifest.version)
            assertEquals(old.publisherFingerprint, now.publisherFingerprint)
            assertTrue(now.enabled)
            assertEquals(setOf("media.filename.parse", "media.naming.plan"),
                now.manifest.capabilities.map { it.id }.toSet())
            val after = store.runMediaCapability(id, ExtensionMediaEngine.PARSE, file)
            assertEquals(file, after.originalName)
            assertEquals(listOf("Zootopia 2"), after.searchTitles)
            assertEquals("H265", after.fields()["videoCodec"])
            assertEquals("x265", after.tags.single { it.field == "videoCodec" }.original)
            val canonical = store.runMovieNaming(id, file, "疯狂动物城2", 2025, 1084242)
            assertEquals("疯狂动物城2 (2025) {tmdb-1084242}", canonical.folder)
            assertEquals(after.fields(), canonical.reviewParameters.associate { it.field to it.value })
            assertNotEquals(priorState.packageHash, canonical.packageHash)
            assertEquals("疯狂动物城2 (2025) {tmdb-1084242} - 2160p.H265.10bit.DDP5.1.mp4",
                canonical.filename)
            assertTrue(runCatching { store.runMediaCapability(id, "media.naming.suggest", file) }.isFailure)
        } finally { folder.deleteRecursively() }
    }

    @Test fun signedMediaPackageInstallUpgradeRollbackDisableAndReenableInvalidateOldResults() {
        val folder = Files.createTempDirectory("rexmee-u3d-signed-").toFile()
        try {
            val store = ExtensionPackageStore(folder)
            val installed = store.install(
                store.preview(ByteArrayInputStream(archive("1.0.0"))), approvePublisher = true)
            val id = installed.manifest.id
            assertFalse(installed.enabled)
            val gate = HostCapabilityDispatcher(
                registry = { mediaRegistry(store) },
                verifiedEvidence = { entry -> store.find(entry.legacyId)?.packageHash })
            val request = HostCapabilityRequest(UnifiedPluginCapability(ExtensionMediaEngine.PARSE),
                providerKey = "extensions:" + id,
                hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
            val input = HostCapabilityInput.Filename("Avatar.2009.2160p.WEB-DL.H265.mkv")
            rejects(HostDispatchError.NOT_ENABLED) { gate.beginTyped(request, input) }
            store.setEnabled(id, true)
            assertEquals("1.0.0", receipt(store, gate, id, input.name).pluginVersion)

            val beforeUpgrade = gate.beginTyped(request, input)
            val old = store.runMediaCapability(id, ExtensionMediaEngine.PARSE, input.name)
            val upgraded = store.install(
                store.preview(ByteArrayInputStream(archive("1.1.0"))), approvePublisher = false)
            assertEquals("1.1.0", upgraded.manifest.version)
            assertEquals(listOf(upgraded.packageHash + ".rxp"),
                folder.resolve(upgraded.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
            assertTrue(upgraded.enabled)
            rejects(HostDispatchError.STALE) {
                gate.completeTyped(beforeUpgrade, HostCapabilityOutput.FilenameResult(
                    old.pluginId, old.pluginVersion, old.capability, old.originalName,
                    old.tags.size))
            }
            assertEquals("1.1.0", receipt(store, gate, id, input.name).pluginVersion)

            assertTrue(runCatching {
                store.preview(ByteArrayInputStream(archive("1.0.0")))
            }.isFailure)
            val beforeDisable = gate.beginTyped(request, input)
            store.setEnabled(id, false)
            rejects(HostDispatchError.STALE) {
                gate.completeTyped(beforeDisable, HostCapabilityOutput.FilenameResult(
                    id, "1.0.0", request.capability.id, input.name, 0))
            }
            rejects(HostDispatchError.NOT_ENABLED) { gate.beginTyped(request, input) }

            store.setEnabled(id, true)
            val pending = gate.beginTyped(request, input)
            gate.invalidate("extensions:" + id)
            assertFalse(gate.isCurrent(pending.invocation))
            rejects(HostDispatchError.STALE) {
                gate.completeTyped(pending, HostCapabilityOutput.FilenameResult(
                    id, "1.0.0", request.capability.id, input.name, 0))
            }
            assertEquals("1.1.0", receipt(store, gate, id, input.name).pluginVersion)
            val restarted = ExtensionPackageStore(folder)
            assertEquals("1.1.0", restarted.find(id)?.manifest?.version)
            assertEquals(listOf(restarted.find(id)!!.packageHash + ".rxp"),
                folder.resolve(restarted.find(id)!!.manifest.id + "/objects").list().orEmpty().filter { it.endsWith(".rxp") })
            assertTrue(restarted.find(id)?.enabled == true)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun actualSiteRuntimeAndHostAuthorizationRejectOldAndDisabledSources() {
        val original = SitePluginSpec(
            id = "filmy-hub", name = "Filmy Hub", version = "1.0.0",
            baseUrl = "https://filmy.example.org/",
            searchUrlTemplate = "https://filmy.example.org/search?q={query}",
            capabilities = setOf(SitePluginCapability.OPEN,
                SitePluginCapability.SEARCH_NAVIGATION))
        var active = original
        var enabled = true
        val siteRegistry = { SitePluginRegistry(installed = listOf(active),
            enabledIds = if (enabled) setOf(active.id) else emptySet()) }
        val runtime = SitePluginRuntime(siteRegistry)
        val gate = HostCapabilityDispatcher(registry = {
            UnifiedPluginRegistry(listOf(UnifiedPluginEntry(
                family = PluginFamily.SITE, legacyId = active.id, name = active.name,
                version = active.version, enabled = siteRegistry().isEnabled(active.id),
                capabilities = active.capabilities.map { LegacyPluginCapabilities.site(it.name) }
            )))
        })
        val cap = LegacyPluginCapabilities.site(SitePluginCapability.SEARCH_NAVIGATION.name)
        val request = HostCapabilityRequest(cap, "sites:" + original.id,
            setOf(HostPermission.SITE_BROWSE))
        assertEquals(original.id, gate.authorizeTyped(request,
            HostCapabilityInput.Site(original.id, cap.id)).legacyId)
        val ticket = runtime.begin(original.id, SitePluginAction.SEARCH)
        assertTrue(runtime.isCurrent(ticket))
        assertTrue(siteRegistry().searchUrl(original.id, "A Movie").contains("A+Movie"))
        rejects(HostDispatchError.INVALID_OUTPUT) {
            gate.authorizeTyped(request,
                HostCapabilityInput.Site(original.id, "site.thread.reply"))
        }
        rejects(HostDispatchError.NO_PROVIDER) {
            gate.authorizeTyped(request.copy(capability = UnifiedPluginCapability(
                "site.thread.reply")), HostCapabilityInput.Site(original.id, "site.thread.reply"))
        }
        active = original.copy(version = "1.1.0")
        assertFalse(runtime.isCurrent(ticket))
        assertEquals("插件状态已变化，本次结果已丢弃",
            runtime.failed(ticket, SitePluginFailure.NETWORK))
        val next = runtime.begin(original.id, SitePluginAction.SEARCH)
        runtime.invalidate(original.id)
        gate.invalidate("sites:" + original.id)
        assertFalse(runtime.isCurrent(next))
        enabled = false
        rejects(HostDispatchError.NOT_ENABLED) {
            gate.authorizeTyped(request, HostCapabilityInput.Site(original.id, cap.id))
        }
        try {
            runtime.begin(original.id, SitePluginAction.SEARCH)
            fail("Disabled site executed")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun actualDriveWebLoginNeedsGestureAndNeverGrantsFileAccess() {
        val drive = DrivePluginSpec(
            id = "quark", name = "Quark", version = "1.0.0",
            baseUrl = "https://pan.quark.cn/",
            capabilities = setOf(DrivePluginCapability.WEB_LOGIN))
        var enabled = true
        val gate = HostCapabilityDispatcher(registry = {
            UnifiedPluginRegistry(listOf(UnifiedPluginEntry(
                PluginFamily.DRIVE, drive.id, drive.name, drive.version, enabled,
                capabilities = drive.capabilities.map {
                    LegacyPluginCapabilities.drive(it.name)
                })))
        })
        val request = HostCapabilityRequest(
            UnifiedPluginCapability("drive.website.login"), "drives:quark",
            setOf(HostPermission.DRIVE_WEB_LOGIN), userInitiated = true)
        val page = HostCapabilityInput.DriveWebsite(drive.baseUrl)
        assertEquals("quark", gate.authorizeTyped(request, page).legacyId)
        rejects(HostDispatchError.PERMISSION_DENIED) {
            gate.authorizeTyped(request.copy(userInitiated = false), page)
        }
        rejects(HostDispatchError.PERMISSION_DENIED) {
            gate.authorizeTyped(request.copy(hostPermissions = setOf(
                HostPermission.SITE_BROWSE)), page)
        }
        assertNull(HostCapabilityPolicy.permission(PluginFamily.DRIVE,
            UnifiedPluginCapability("drive.file.write")))
        assertEquals(DriveSessionStage.NOT_STARTED,
            DriveLoginGuard.restart(DriveLoginGuard.webReported(DriveSessionStage.NOT_STARTED)))
        enabled = false
        rejects(HostDispatchError.NOT_ENABLED) {
            gate.authorizeTyped(request, page)
        }
    }

    @Test fun activeHostRoutesHaveOneFamilyAndCorrectTypedInput() {
        val matrix = listOf(
            Triple(PluginFamily.SITE, "site.page.open", HostPermission.SITE_BROWSE),
            Triple(PluginFamily.SITE, "site.search.navigate", HostPermission.SITE_BROWSE),
            Triple(PluginFamily.SITE, "site.search.results", HostPermission.SITE_BROWSE),
            Triple(PluginFamily.SITE, "site.thread.inspect", HostPermission.SITE_BROWSE),
            Triple(PluginFamily.SITE, "site.share.extract", HostPermission.SITE_BROWSE),
            Triple(PluginFamily.SITE, "site.thread.reply", HostPermission.SITE_REPLY),
            Triple(PluginFamily.DRIVE, "drive.website.login", HostPermission.DRIVE_WEB_LOGIN),
            Triple(PluginFamily.EXTENSION, "metadata.catalog.discover", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "metadata.movie.search", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "metadata.movie.detail", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "metadata.movie.titles", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "metadata.movie.images", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "metadata.image.download", HostPermission.METADATA_HOST_READ),
            Triple(PluginFamily.EXTENSION, "media.filename.parse", HostPermission.LOCAL_FILENAME_RULES),
            Triple(PluginFamily.EXTENSION, "media.naming.plan", HostPermission.LOCAL_FILENAME_RULES),
            Triple(PluginFamily.EXTENSION, "compute.i32.binary", HostPermission.ISOLATED_WASM))
        assertEquals(16, matrix.size)
        matrix.forEach { (family, id, permission) ->
            val cap = UnifiedPluginCapability(id)
            assertEquals(permission, HostCapabilityPolicy.permission(family, cap))
            assertNull(HostCapabilityPolicy.permission(family, UnifiedPluginCapability(id, 2)))
            PluginFamily.values().filter { it != family }.forEach { wrong ->
                assertNull(HostCapabilityPolicy.permission(wrong, cap))
            }
            val input = when (family) {
                PluginFamily.SITE -> HostCapabilityInput.Site("filmy-hub", id)
                PluginFamily.DRIVE -> HostCapabilityInput.DriveWebsite("https://pan.quark.cn/")
                PluginFamily.EXTENSION -> when {
                    id.startsWith("metadata.") -> HostCapabilityInput.MetadataRead(id)
                    id == "media.stream.inspect" ->
                        HostCapabilityInput.SelectedMedia("fid_123", "Movie.2026.mkv")
                    id == "media.naming.plan" -> HostCapabilityInput.MovieNaming("Movie.2026.mkv", "Movie", 2026, 123)
                    id == "compute.i32.binary" -> HostCapabilityInput.I32Binary(5, 7)
                    else -> HostCapabilityInput.Filename("Movie.2026.mkv")
                }
            }
            assertTrue("Missing typed ABI for " + id,
                HostCapabilityContracts.inputValid(cap, input))
            assertEquals(permission in setOf(HostPermission.SITE_REPLY,
                HostPermission.DRIVE_WEB_LOGIN, HostPermission.SELECTED_MEDIA_READ,
                HostPermission.ISOLATED_WASM),
                HostCapabilityPolicy.requiresGesture(permission))
        }
        for (id in listOf("cloud.file.write", "cloud.file.delete", "cookies.export",
            "network.raw.request", "plugin.dex.execute", "media.stream.inspect", "media.naming.suggest")) {
            PluginFamily.values().forEach { family ->
                assertNull(HostCapabilityPolicy.permission(family, UnifiedPluginCapability(id)))
            }
        }
    }

    @Test fun everyHostRouteNeedsTheMatchingPermissionAndInteractiveOperationsNeedGesture() {
        val siteCaps = listOf("site.page.open", "site.search.navigate",
            "site.search.results", "site.thread.inspect", "site.share.extract",
            "site.thread.reply")
        val extCaps = listOf("metadata.catalog.discover", "metadata.movie.search",
            "metadata.movie.detail", "metadata.movie.titles",
            "metadata.movie.images", "metadata.image.download",
            "media.filename.parse", "media.naming.plan",
            "compute.i32.binary")
        val site = UnifiedPluginEntry(PluginFamily.SITE, "filmy-hub", "Source",
            "1.0.0", true, capabilities = siteCaps.map { UnifiedPluginCapability(it) })
        val drive = UnifiedPluginEntry(PluginFamily.DRIVE, "quark", "Quark",
            "1.0.0", true,
            capabilities = listOf(UnifiedPluginCapability("drive.website.login")))
        val ext = UnifiedPluginEntry(PluginFamily.EXTENSION,
            "org.rexmee.matrix", "Matrix", "1.0.0", true,
            publisherFingerprint = "a".repeat(64),
            capabilities = extCaps.map { UnifiedPluginCapability(it) })
        val gate = HostCapabilityDispatcher(
            { UnifiedPluginRegistry(listOf(site, drive, ext)) },
            { "f".repeat(64) })
        (siteCaps + listOf("drive.website.login") + extCaps).forEach { id ->
            val cap = UnifiedPluginCapability(id)
            val target = when {
                id.startsWith("site.") -> site
                id.startsWith("drive.") -> drive
                else -> ext
            }
            val permission = requireNotNull(HostCapabilityPolicy.permission(target.family, cap))
            val input = when (target.family) {
                PluginFamily.SITE -> HostCapabilityInput.Site(site.legacyId, id)
                PluginFamily.DRIVE -> HostCapabilityInput.DriveWebsite("https://pan.quark.cn/")
                PluginFamily.EXTENSION -> when {
                    id.startsWith("metadata.") -> HostCapabilityInput.MetadataRead(id)
                    id == "media.stream.inspect" ->
                        HostCapabilityInput.SelectedMedia("fid_123", "Movie.2026.mkv")
                    id == "media.naming.plan" -> HostCapabilityInput.MovieNaming("Movie.2026.mkv", "Movie", 2026, 123)
                    id == "compute.i32.binary" -> HostCapabilityInput.I32Binary(5, 7)
                    else -> HostCapabilityInput.Filename("Movie.2026.mkv")
                }
            }
            val request = HostCapabilityRequest(cap, target.registryKey)
            rejects(HostDispatchError.PERMISSION_DENIED) { gate.authorizeTyped(request, input) }
            if (HostCapabilityPolicy.requiresGesture(permission)) {
                rejects(HostDispatchError.PERMISSION_DENIED) {
                    gate.authorizeTyped(request.copy(hostPermissions = setOf(permission)), input)
                }
            }
            assertEquals(target.registryKey,
                gate.authorizeTyped(request.copy(hostPermissions = setOf(permission),
                    userInitiated = true), input).registryKey)
        }
    }

    @Test fun adapterExceptionNeverPublishesAResultOrDisablesTheProvider() {
        val entry = UnifiedPluginEntry(
            PluginFamily.EXTENSION, "org.rexmee.test", "Test", "1.0.0", true,
            publisherFingerprint = "a".repeat(64),
            capabilities = listOf(UnifiedPluginCapability("metadata.movie.detail")))
        val gate = HostCapabilityDispatcher(
            { UnifiedPluginRegistry(listOf(entry)) }, { "f".repeat(64) })
        val request = HostCapabilityRequest(
            UnifiedPluginCapability("metadata.movie.detail"), entry.registryKey,
            setOf(HostPermission.METADATA_HOST_READ))
        try {
            gate.executeTypedRead(request,
                HostCapabilityInput.MetadataRead("metadata.movie.detail")) {
                throw IllegalStateException("Simulated trusted metadata adapter failure")
            }
            fail("Adapter failure silently published")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("Simulated"))
        }
        val next = gate.beginTyped(request,
            HostCapabilityInput.MetadataRead("metadata.movie.detail"))
        assertTrue(gate.isCurrent(next.invocation))
        gate.cancelTyped(next)
        assertFalse(gate.isCurrent(next.invocation))
        rejects(HostDispatchError.STALE) {
            gate.completeTyped(next, HostCapabilityOutput.Acknowledged("metadata.movie.detail"))
        }
    }
}
