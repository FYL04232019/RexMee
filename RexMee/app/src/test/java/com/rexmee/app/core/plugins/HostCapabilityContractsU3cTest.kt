package com.rexmee.app.core.plugins

import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class HostCapabilityContractsU3cTest {
    private val sha = "f".repeat(64)
    private val extension = UnifiedPluginEntry(
        PluginFamily.EXTENSION, "org.rexmee.stream", "Stream", "1.1.0",
        enabled = true, publisherFingerprint = "a".repeat(64),
        capabilities = listOf(
            UnifiedPluginCapability("media.filename.parse"),
            UnifiedPluginCapability("media.stream.inspect"),
            UnifiedPluginCapability("compute.i32.binary")
        )
    )
    private val site = UnifiedPluginEntry(
        PluginFamily.SITE, "filmy-hub", "Source", "1.0.0",
        enabled = true, capabilities = listOf(
            UnifiedPluginCapability("site.search.navigate"),
            UnifiedPluginCapability("site.thread.reply")
        )
    )
    private val drive = UnifiedPluginEntry(
        PluginFamily.DRIVE, "quark", "Quark", "1.0.0",
        enabled = true, capabilities = listOf(UnifiedPluginCapability("drive.website.login"))
    )
    private val metadata = UnifiedPluginEntry(
        PluginFamily.EXTENSION, "org.rexmee.tmdb", "TMDB", "1.0.0",
        enabled = true, publisherFingerprint = "b".repeat(64),
        capabilities = listOf(UnifiedPluginCapability("metadata.movie.detail"))
    )

    private fun gate(clock: () -> Long = System::nanoTime): HostCapabilityDispatcher =
        HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(extension, site, drive, metadata)) },
            verifiedEvidence = { sha }, clock = clock)

    private fun request(id: String, provider: String, permission: HostPermission,
                        gesture: Boolean = false) =
        HostCapabilityRequest(UnifiedPluginCapability(id), provider,
            setOf(permission), userInitiated = gesture, timeoutMillis = 100L)

    private fun rejects(code: HostDispatchError, action: () -> Unit) {
        try {
            action()
            fail("Expected $code")
        } catch (e: HostDispatchException) {
            assertEquals(code, e.code)
        }
    }

    @Test fun typedInputsAllowOnlyBoundedKnownVersionOneHostRoutes() {
        val search = UnifiedPluginCapability("site.search.navigate")
        assertTrue(HostCapabilityContracts.inputValid(search,
            HostCapabilityInput.Site("filmy-hub", search.id)))
        assertFalse(HostCapabilityContracts.inputValid(search,
            HostCapabilityInput.Site("filmy-hub", "site.thread.reply")))
        assertFalse(HostCapabilityContracts.inputValid(search,
            HostCapabilityInput.Site("../etc/passwd", search.id)))
        assertFalse(HostCapabilityContracts.inputValid(
            UnifiedPluginCapability(search.id, 2),
            HostCapabilityInput.Site("filmy-hub", search.id)))

        val web = UnifiedPluginCapability("drive.website.login")
        for (url in listOf("http://drive.quark.cn", "https://user:password@drive.quark.cn",
            "https://drive.quark.cn:444/", "file:///storage/emulated/0/private")) {
            assertFalse(HostCapabilityContracts.inputValid(web,
                HostCapabilityInput.DriveWebsite(url)))
        }
        assertTrue(HostCapabilityContracts.inputValid(web,
            HostCapabilityInput.DriveWebsite("https://pan.quark.cn/list?sort=asc")))
        val filename = UnifiedPluginCapability("media.filename.parse")
        for (name in listOf("", "../a.mkv", "folder\\a.mkv", "movie\n.mkv",
            "a".repeat(1025))) {
            assertFalse(HostCapabilityContracts.inputValid(filename,
                HostCapabilityInput.Filename(name)))
        }
        assertTrue(HostCapabilityContracts.inputValid(filename,
            HostCapabilityInput.Filename("Avatar.2009.2160p.mkv")))
        assertFalse(HostCapabilityContracts.inputValid(
            UnifiedPluginCapability("cloud.file.write"),
            HostCapabilityInput.Filename("Avatar.mkv")))
    }

    @Test fun allSelectedSiteDriveAndMetadataRequestsPassThroughOriginalHostPermissions() {
        val g = gate()
        val siteReq = request("site.search.navigate", site.registryKey, HostPermission.SITE_BROWSE)
        assertEquals(site, g.authorizeTyped(siteReq,
            HostCapabilityInput.Site(site.legacyId, siteReq.capability.id)))
        rejects(HostDispatchError.INVALID_OUTPUT) {
            g.authorizeTyped(siteReq, HostCapabilityInput.Site(site.legacyId, "site.thread.reply"))
        }
        rejects(HostDispatchError.PERMISSION_DENIED) {
            g.authorizeTyped(request("site.thread.reply", site.registryKey, HostPermission.SITE_REPLY),
                HostCapabilityInput.Site(site.legacyId, "site.thread.reply"))
        }
        val driveReq = request("drive.website.login", drive.registryKey,
            HostPermission.DRIVE_WEB_LOGIN, true)
        assertEquals(drive, g.authorizeTyped(driveReq,
            HostCapabilityInput.DriveWebsite("https://pan.quark.cn/")))
        rejects(HostDispatchError.PERMISSION_DENIED) {
            g.authorizeTyped(driveReq.copy(userInitiated = false),
                HostCapabilityInput.DriveWebsite("https://pan.quark.cn/"))
        }
        val metaReq = request("metadata.movie.detail", metadata.registryKey,
            HostPermission.METADATA_HOST_READ)
        assertEquals(12, g.executeTypedRead(metaReq,
            HostCapabilityInput.MetadataRead("metadata.movie.detail")) { 12 })
        rejects(HostDispatchError.INVALID_OUTPUT) {
            g.executeTypedRead(metaReq, HostCapabilityInput.MetadataRead("metadata.image.download")) {
                fail("invalid metadata input reached adapter")
            }
        }
    }

    @Test fun directoryReadRequiresTheEnabledOfficialProviderAndBoundedRequest() {
        val capability = UnifiedPluginCapability("drive.folder.list")
        var active = drive.copy(version = "1.1.0", capabilities = drive.capabilities + capability)
        val dispatcher = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(active)) })
        val req = request(capability.id, drive.registryKey, HostPermission.DRIVE_FOLDER_READ)
        val root = HostCapabilityInput.DriveFolder("0", 1)
        assertEquals("page", dispatcher.executeTypedRead(req, root) { "page" })
        for (bad in listOf(root.copy(folderId = "../folder"), root.copy(page = 0), root.copy(page = 1001))) {
            rejects(HostDispatchError.INVALID_OUTPUT) {
                dispatcher.executeTypedRead(req, bad) { fail("Invalid input reached provider") }
            }
        }
        rejects(HostDispatchError.PERMISSION_DENIED) {
            dispatcher.executeTypedRead(req.copy(hostPermissions = setOf(HostPermission.DRIVE_WEB_LOGIN)),
                root) { fail("Web login permitted a folder read") }
        }
        rejects(HostDispatchError.STALE) {
            dispatcher.executeTypedRead(req, root) {
                active = active.copy(enabled = false)
                "obsolete page"
            }
        }
        rejects(HostDispatchError.NOT_ENABLED) {
            dispatcher.executeTypedRead(req, root) { fail("Disabled provider was called") }
        }
        active = drive
        rejects(HostDispatchError.NO_PROVIDER) {
            dispatcher.executeTypedRead(req, root) { fail("Legacy provider was called") }
        }
    }

    @Test fun driveSearchAndLocationRequireTheOfficialSearchCapability() {
        val capability = UnifiedPluginCapability("drive.file.search")
        val query = HostCapabilityInput.DriveSearch("电影", 2)
        val path = HostCapabilityInput.DriveSearchPath("result_folder")
        val permission = HostPermission.DRIVE_SEARCH_READ
        val req = request(capability.id, drive.registryKey, permission)
        var active = drive
        val dispatcher = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(active)) }, clock = { 0L })
        rejects(HostDispatchError.NO_PROVIDER) {
            dispatcher.executeTypedRead(req, query) { fail("Legacy plugin reached search") }
        }
        active = drive.copy(version = "1.2.0", capabilities = drive.capabilities + capability)
        assertEquals("page", dispatcher.executeTypedRead(req, query) { "page" })
        assertEquals("path", dispatcher.executeTypedRead(req, path) { "path" })
        for (invalid in listOf(query.copy(query = " "), query.copy(page = 1001),
            query.copy(query = "电影\n测试"), path.copy(folderId = "../folder"))) {
            rejects(HostDispatchError.INVALID_OUTPUT) {
                dispatcher.executeTypedRead(req, invalid) { fail("Invalid search reached provider") }
            }
        }
        rejects(HostDispatchError.PERMISSION_DENIED) {
            dispatcher.executeTypedRead(req.copy(hostPermissions = setOf(HostPermission.DRIVE_FOLDER_READ)),
                query) { fail("Folder read permission allowed search") }
        }
        rejects(HostDispatchError.STALE) {
            dispatcher.executeTypedRead(req, path) {
                dispatcher.invalidate(drive.registryKey)
                "obsolete folder path"
            }
        }
        active = active.copy(enabled = false)
        rejects(HostDispatchError.NOT_ENABLED) {
            dispatcher.executeTypedRead(req, query) { fail("Disabled plugin reached search") }
        }
        active = active.copy(legacyId = "other-drive", enabled = true)
        rejects(HostDispatchError.UNVERIFIED) {
            dispatcher.executeTypedRead(req.copy(providerKey = active.registryKey), query) {
                fail("Unofficial plugin reached search")
            }
        }
    }

    @Test fun quarkTransferRequiresAnEnabledOfficialProviderAndRevokesOpenPreviews() {
        val capability = com.rexmee.app.core.QuarkTransferProvider.capability
        val permission = HostPermission.DRIVE_SHARE_TRANSFER
        var active = drive.copy(version = "1.2.0")
        val dispatcher = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(active)) })
        rejects(HostDispatchError.NO_PROVIDER) {
            com.rexmee.app.core.QuarkTransferProvider.begin(dispatcher)
        }
        active = active.copy(version = "1.3.0", capabilities = active.capabilities + capability)
        rejects(HostDispatchError.PERMISSION_DENIED) {
            dispatcher.begin(request(capability.id, drive.registryKey, permission))
        }
        rejects(HostDispatchError.UNSUPPORTED) { com.rexmee.app.core.QuarkTransferProvider.begin(dispatcher) }
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        com.rexmee.app.core.QuarkDriveBrowser.initialize(context)
        val store = com.rexmee.app.storage.DrivePluginStore(context)
        val bytes = java.io.File("../../plugins/drives/Quark.rxp").readBytes()
        val hash = com.rexmee.app.core.extensions.ExtensionPackageInspector.sha256(bytes)
        val spec = store.preview(bytes.inputStream(),hash).first
        store.install(spec,bytes,hash)
        active = active.copy(version = spec.version)
        val open = com.rexmee.app.core.QuarkTransferProvider.begin(dispatcher)
        open.checkCurrent()
        active = active.copy(enabled = false)
        rejects(HostDispatchError.NOT_ENABLED) {
            com.rexmee.app.core.QuarkTransferProvider.begin(dispatcher)
        }
        dispatcher.invalidate(drive.registryKey)
        active = active.copy(enabled = true)
        val ref = com.rexmee.app.core.QuarkShareRef("share", "")
        val item = com.rexmee.app.core.QuarkShareEntry("file", "movie.mkv", false, "token")
        rejects(HostDispatchError.STALE) {
            open.save(ref, "token", "0", item, "target", null, null) {
                fail("Revoked preview reached single save")
            }
        }
        rejects(HostDispatchError.STALE) {
            open.saveBatch(ref, "token", listOf(item), "target", null, null) {
                fail("Revoked preview reached batch save")
            }
        }
        open.close()
        store.uninstall("quark")
        active = active.copy(legacyId = "other-drive")
        rejects(HostDispatchError.UNVERIFIED) {
            dispatcher.begin(request(capability.id, active.registryKey, permission, gesture = true))
        }
    }

    @Test fun signedFilenameContractRequiresSameInputProviderAndValidBoundedOutput() {
        val g = gate()
        val r = request("media.filename.parse", extension.registryKey,
            HostPermission.LOCAL_FILENAME_RULES)
        val input = HostCapabilityInput.Filename("Avatar.2009.WEB-DL.mkv")
        val t = g.beginTyped(r, input)
        rejects(HostDispatchError.INVALID_OUTPUT) {
            g.completeTyped(t, HostCapabilityOutput.FilenameResult(
                extension.legacyId, extension.version, r.capability.id,
                "other.mkv", 1))
        }
        val again = g.beginTyped(r, input)
        assertEquals(HostCapabilityOutput.FilenameResult(extension.legacyId, extension.version,
            r.capability.id, input.name, 1),
            g.completeTyped(again, HostCapabilityOutput.FilenameResult(
                extension.legacyId, extension.version, r.capability.id,
                input.name, 1)))
        rejects(HostDispatchError.STALE) {
            g.completeTyped(again, HostCapabilityOutput.FilenameResult(
                extension.legacyId, extension.version, r.capability.id, input.name, 1))
        }
    }

    @Test fun selectedStreamAndWasmHaveDifferentContractsAndPermissions() {
        val g = gate()
        val streamReq = request("media.stream.inspect", extension.registryKey,
            HostPermission.SELECTED_MEDIA_READ, true)
        val media = HostCapabilityInput.SelectedMedia("file_12345", "Movie.2026.mkv")
        assertNull(HostCapabilityPolicy.permission(PluginFamily.EXTENSION, streamReq.capability))
        assertFalse(HostCapabilityContracts.inputValid(streamReq.capability, media))
        rejects(HostDispatchError.INVALID_OUTPUT) { g.beginTyped(streamReq, media) }

        val wasmReq = request("compute.i32.binary", extension.registryKey,
            HostPermission.ISOLATED_WASM, true)
        val wasm = g.beginTyped(wasmReq, HostCapabilityInput.I32Binary(5, 7))
        rejects(HostDispatchError.INVALID_OUTPUT) {
            g.completeTyped(wasm, HostCapabilityOutput.I32Result(-2, 0, 99801))
        }
        val accepted = g.beginTyped(wasmReq, HostCapabilityInput.I32Binary(5, 7))
        assertEquals(-2, (g.completeTyped(accepted,
            HostCapabilityOutput.I32Result(-2, 16896, 99801)) as
            HostCapabilityOutput.I32Result).value)
        rejects(HostDispatchError.PERMISSION_DENIED) {
            g.beginTyped(wasmReq.copy(userInitiated = false),
                HostCapabilityInput.I32Binary(5, 7))
        }
    }

    @Test fun forgingATicketCannotExtendTimeoutConsumeAnotherRequestOrCancelIt() {
        var now = 1_000_000_000L
        val g = gate { now }
        val request = request("media.filename.parse", extension.registryKey,
            HostPermission.LOCAL_FILENAME_RULES)
        val genuine = g.begin(request)
        val fake = genuine.copy(timeoutNanos = Long.MAX_VALUE)
        rejects(HostDispatchError.STALE) { g.complete(fake, "forged") }
        g.cancel(fake)
        assertTrue(g.isCurrent(genuine))
        val other = genuine.copy(providerKey = site.registryKey)
        rejects(HostDispatchError.STALE) { g.complete(other, "forged route") }
        assertEquals("authentic", g.complete(genuine, "authentic"))
        rejects(HostDispatchError.STALE) { g.complete(genuine, "replay") }

        val typed = g.beginTyped(request, HostCapabilityInput.Filename("Avatar.mkv"))
        val forged = typed.copy(input = HostCapabilityInput.Filename("Malicious.mkv"))
        rejects(HostDispatchError.STALE) {
            g.completeTyped(forged, HostCapabilityOutput.FilenameResult(
                extension.legacyId, extension.version, request.capability.id,
                "Malicious.mkv", 0))
        }
        g.cancelTyped(forged)
        assertTrue(g.isCurrent(typed.invocation))
        now += 101_000_000L
        assertFalse(g.isCurrent(typed.invocation))
        rejects(HostDispatchError.TIMEOUT) {
            g.completeTyped(typed, HostCapabilityOutput.FilenameResult(
                extension.legacyId, extension.version, request.capability.id,
                "Avatar.mkv", 0))
        }
    }

    @Test fun routePermissionMatrixNeverIntroducesCloudWriteOrRemoteCode() {
        for (cap in listOf("cloud.file.write", "cloud.file.delete", "plugin.dex.execute",
            "cookies.export", "network.raw.request", "media.stream.inspect")) {
            for (family in PluginFamily.values()) {
                assertNull(HostCapabilityPolicy.permission(family, UnifiedPluginCapability(cap)))
            }
        }
        for (id in listOf("site.thread.reply", "drive.website.login",
            "compute.i32.binary")) {
            val family = when {
                id.startsWith("site.") -> PluginFamily.SITE
                id.startsWith("drive.") -> PluginFamily.DRIVE
                else -> PluginFamily.EXTENSION
            }
            val permission = requireNotNull(HostCapabilityPolicy.permission(family,
                UnifiedPluginCapability(id)))
            assertTrue(HostCapabilityPolicy.requiresGesture(permission))
        }
    }
}
