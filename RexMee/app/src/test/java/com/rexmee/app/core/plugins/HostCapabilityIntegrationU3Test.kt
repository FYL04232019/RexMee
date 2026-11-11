package com.rexmee.app.core.plugins

import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.storage.ExtensionPackageStore
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

/**
 * Real signed fixture + real extension storage + real read-only media adapter.
 * This is not a static string test and never opens network or cloud files.
 */
class HostCapabilityIntegrationU3Test {
    @Test fun signedMediaProviderDispatchesAndDisabledProviderCannotPublish() {
        val dir = Files.createTempDirectory("rexmee-u3-dispatcher").toFile()
        try {
            val bytes = javaClass.getResourceAsStream("/extensions/MediaIntelligence-1.1.0.rxp")!!
                .use { it.readBytes() }
            val store = ExtensionPackageStore(dir)
            val proposal = store.preview(ByteArrayInputStream(bytes))
            val installed = store.install(proposal, approvePublisher = true)
            val id = installed.manifest.id
            val registry = {
                UnifiedPluginRegistry(store.all().map { active ->
                    UnifiedPluginEntry(
                        PluginFamily.EXTENSION, active.manifest.id,
                        active.manifest.name, active.manifest.version,
                        active.enabled,
                        publisherFingerprint = active.publisherFingerprint,
                        capabilities = active.manifest.capabilities.map {
                            UnifiedPluginCapability(it.id, it.version)
                        }
                    )
                })
            }
            val gate = HostCapabilityDispatcher(registry,
                verifiedEvidence = { entry -> store.find(entry.legacyId)?.packageHash })
            val capability = UnifiedPluginCapability(ExtensionMediaEngine.PARSE)
            val request = HostCapabilityRequest(capability,
                providerKey = "extensions:" + id,
                hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES))
            assertEquals(HostCapabilityState(true, true, false, false),
                gate.state(requireNotNull(request.providerKey), capability))
            expectNotEnabled(gate, request)
            store.setEnabled(id, true)
            assertTrue(gate.state(requireNotNull(request.providerKey), capability).callable)
            val filename = "Avatar.2009.2160p.WEB-DL.H265.mkv"
            val result = gate.execute(request, {
                store.runMediaCapability(id, ExtensionMediaEngine.PARSE, filename)
            }) { it.pluginId == id && it.pluginVersion == "1.1.0" &&
                it.capability == ExtensionMediaEngine.PARSE && it.originalName == filename }
            assertEquals(id, result.pluginId)
            assertEquals(filename, result.originalName)

            val ticket = gate.begin(request)
            store.setEnabled(id, false)
            assertFalse(gate.state(requireNotNull(request.providerKey), capability).callable)
            try {
                gate.complete(ticket, result)
                fail("disabled signed provider must not publish old results")
            } catch (e: HostDispatchException) {
                assertEquals(HostDispatchError.STALE, e.code)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun expectNotEnabled(gate: HostCapabilityDispatcher, request: HostCapabilityRequest) {
        try {
            gate.authorize(request)
            fail("not enabled")
        } catch (e: HostDispatchException) {
            assertEquals(HostDispatchError.NOT_ENABLED, e.code)
        }
    }
}
