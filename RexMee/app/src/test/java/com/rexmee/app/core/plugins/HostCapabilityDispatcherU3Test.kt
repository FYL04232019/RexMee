package com.rexmee.app.core.plugins

import org.junit.Assert.*
import org.junit.Test

class HostCapabilityDispatcherU3Test {
    private fun entry(
        family: PluginFamily = PluginFamily.EXTENSION,
        id: String = "org.rexmee.sample",
        enabled: Boolean = true,
        caps: List<String> = listOf("media.filename.parse"),
        version: String = "1.0.0"
    ) = UnifiedPluginEntry(family, id, id, version, enabled,
        publisherFingerprint = if (family == PluginFamily.EXTENSION) "a".repeat(64) else null,
        capabilities = caps.map { UnifiedPluginCapability(it) })

    private fun expect(code: HostDispatchError, operation: () -> Unit) {
        try {
            operation()
            fail("Expected host dispatch rejection: $code")
        } catch (e: HostDispatchException) {
            assertEquals(code, e.code)
        }
    }

    @Test fun multipleProvidersNeedExplicitChoiceEvenWhenTheyAreEnabled() {
        val a = entry(id = "org.rexmee.a")
        val b = entry(id = "org.rexmee.b")
        val disabled = entry(id = "org.rexmee.c", enabled = false)
        val dispatcher = HostCapabilityDispatcher(
            { UnifiedPluginRegistry(listOf(disabled, b, a)) }, { "f".repeat(64) })
        val call = HostCapabilityRequest(UnifiedPluginCapability("media.filename.parse"),
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
        expect(HostDispatchError.AMBIGUOUS_PROVIDER) { dispatcher.authorize(call) }
        expect(HostDispatchError.NOT_ENABLED) {
            dispatcher.authorize(call.copy(providerKey = disabled.registryKey))
        }
        expect(HostDispatchError.NO_PROVIDER) {
            dispatcher.authorize(call.copy(providerKey = "extensions:org.rexmee.unknown"))
        }
        assertEquals(a.registryKey,
            dispatcher.authorize(call.copy(providerKey = a.registryKey)).registryKey)
    }

    @Test fun noDeclaredProviderWrongAbiAndWrongFamilyAreDistinctErrors() {
        val site = entry(PluginFamily.SITE, "filmy-hub", caps = listOf("media.filename.parse"))
        val gate = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(site)) })
        val req = HostCapabilityRequest(UnifiedPluginCapability("media.filename.parse"),
            providerKey = site.registryKey,
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
        expect(HostDispatchError.UNSUPPORTED) { gate.authorize(req) }
        expect(HostDispatchError.ABI_MISMATCH) {
            gate.authorize(req.copy(capability = UnifiedPluginCapability("media.filename.parse", 2)))
        }
        expect(HostDispatchError.NO_PROVIDER) {
            gate.authorize(req.copy(capability = UnifiedPluginCapability("metadata.movie.search")))
        }
    }

    @Test fun userGestureAndExplicitHostPermissionAreBothRequired() {
        val reply = entry(PluginFamily.SITE, "filmy-hub", caps = listOf("site.thread.reply"))
        val drive = entry(PluginFamily.DRIVE, "quark", caps = listOf("drive.website.login"))
        val wasm = entry(id = "org.rexmee.wasm", caps = listOf("compute.i32.binary"))
        val gate = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(reply, drive, wasm)) },
            { "e".repeat(64) })
        for ((target, capability, permission) in listOf(
            Triple(reply, "site.thread.reply", HostPermission.SITE_REPLY),
            Triple(drive, "drive.website.login", HostPermission.DRIVE_WEB_LOGIN),
            Triple(wasm, "compute.i32.binary", HostPermission.ISOLATED_WASM)
        )) {
            val call = HostCapabilityRequest(UnifiedPluginCapability(capability),
                providerKey = target.registryKey)
            expect(HostDispatchError.PERMISSION_DENIED) { gate.authorize(call) }
            expect(HostDispatchError.PERMISSION_DENIED) {
                gate.authorize(call.copy(hostPermissions = setOf(permission)))
            }
            assertEquals(target.registryKey, gate.authorize(call.copy(
                hostPermissions = setOf(permission), userInitiated = true)).registryKey)
        }
        val noCloudWrite = entry(id = "org.rexmee.rogue", caps = listOf("cloud.file.write"))
        val rogue = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(noCloudWrite)) },
            { "e".repeat(64) })
        expect(HostDispatchError.UNSUPPORTED) {
            rogue.authorize(HostCapabilityRequest(UnifiedPluginCapability("cloud.file.write"),
                providerKey = noCloudWrite.registryKey, userInitiated = true,
                hostPermissions = HostPermission.values().toSet()))
        }
    }

    @Test fun aSignedExtensionNeedsVerifiedActivePackageEvidence() {
        val a = entry()
        var hash: String? = null
        val gate = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(a)) }, { hash })
        val req = HostCapabilityRequest(UnifiedPluginCapability("media.filename.parse"),
            providerKey = a.registryKey,
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
        assertEquals(HostCapabilityState(true, true, true, false),
            gate.state(a.registryKey, req.capability))
        expect(HostDispatchError.UNVERIFIED) { gate.authorize(req) }
        hash = "f".repeat(64)
        assertTrue(gate.state(a.registryKey, req.capability).callable)
        assertEquals(a, gate.authorize(req))
    }

    @Test fun completedResultIsRejectedWhenDisabledUpdatedOrSameVersionReplaced() {
        val a = entry()
        var active = a
        var hash = "f".repeat(64)
        val gate = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(active)) }, { hash })
        val request = HostCapabilityRequest(UnifiedPluginCapability("media.filename.parse"),
            providerKey = a.registryKey, hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
        val first = gate.begin(request)
        active = a.copy(enabled = false)
        expect(HostDispatchError.STALE) { gate.complete(first, "outdated") }
        active = a
        val second = gate.begin(request)
        hash = "e".repeat(64)
        expect(HostDispatchError.STALE) { gate.complete(second, "old hash") }
        val third = gate.begin(request)
        active = a.copy(version = "1.1.0")
        expect(HostDispatchError.STALE) { gate.complete(third, "old version") }
        active = a
        val fourth = gate.begin(request)
        gate.invalidate(a.registryKey)
        expect(HostDispatchError.STALE) { gate.complete(fourth, "invalidated") }
    }

    @Test fun timeoutCancellationOutputValidationAndSuccessfulHostAdapter() {
        val a = entry()
        var now = 100_000_000L
        val gate = HostCapabilityDispatcher({ UnifiedPluginRegistry(listOf(a)) },
            { "f".repeat(64) }, { now })
        val request = HostCapabilityRequest(UnifiedPluginCapability("media.filename.parse"),
            providerKey = a.registryKey, hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES),
            timeoutMillis = 100L)
        val expired = gate.begin(request)
        now += 100_000_001L
        expect(HostDispatchError.TIMEOUT) { gate.complete(expired, "late") }
        val canceled = gate.begin(request)
        gate.cancel(canceled)
        expect(HostDispatchError.STALE) { gate.complete(canceled, "canceled") }
        val badOutput = gate.begin(request)
        expect(HostDispatchError.INVALID_OUTPUT) {
            gate.complete(badOutput, -1) { it >= 0 }
        }
        assertEquals("ok", gate.execute(request, { "ok" }) { it.length == 2 })
        assertEquals(HostCapabilityState(false, false, false, false),
            gate.state(a.registryKey, UnifiedPluginCapability("unknown.capability")))
    }
}
