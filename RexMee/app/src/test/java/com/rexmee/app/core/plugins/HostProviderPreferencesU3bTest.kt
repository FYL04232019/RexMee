package com.rexmee.app.core.plugins

import org.junit.Assert.*
import org.junit.Test

class HostProviderPreferencesU3bTest {
    private class MemoryBackend : HostProviderPreferenceBackend {
        val data = mutableMapOf<String, String>()
        override fun read(key: String): String? = data[key]
        override fun write(key: String, value: String) { data[key] = value }
        override fun remove(key: String) { data.remove(key) }
    }
    private val siteCap = UnifiedPluginCapability("site.search.navigate")
    private val mediaCap = UnifiedPluginCapability("media.naming.suggest")
    private fun entry(family: PluginFamily, id: String, version: String = "1.0.0",
                      enabled: Boolean = true, fingerprint: String? = null,
                      capability: UnifiedPluginCapability = siteCap) =
        UnifiedPluginEntry(family, id, id, version, enabled,
            publisherFingerprint = fingerprint, capabilities = listOf(capability))

    @Test fun chosenSiteSurvivesRestartButNotVersionChangeOrDisable() {
        val storage = MemoryBackend()
        var selected = entry(PluginFamily.SITE, "filmy-hub")
        val another = entry(PluginFamily.SITE, "hmxz")
        val current = { UnifiedPluginRegistry(listOf(selected, another)) }
        HostProviderPreferences(storage, current).select(siteCap, selected.registryKey)
        assertEquals(HostProviderSelection(HostProviderSelectionStatus.READY,
            selected.registryKey), HostProviderPreferences(storage, current).resolve(siteCap))
        selected = selected.copy(version = "1.1.0")
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED,
            HostProviderPreferences(storage, current).resolve(siteCap).status)
        selected = selected.copy(enabled = false)
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED,
            HostProviderPreferences(storage, current).resolve(siteCap).status)
        selected = selected.copy(enabled = true)
        HostProviderPreferences(storage, current).select(siteCap, selected.registryKey)
        assertEquals(HostProviderSelectionStatus.READY,
            HostProviderPreferences(storage, current).resolve(siteCap).status)
        HostProviderPreferences(storage, current).clear(siteCap)
        assertEquals(HostProviderSelectionStatus.NONE,
            HostProviderPreferences(storage, current).resolve(siteCap).status)
    }

    @Test fun signedSelectionRequiresSameSignerExactPackageAndSupportedCapability() {
        val storage = MemoryBackend()
        var current = entry(PluginFamily.EXTENSION, "org.rexmee.stream-intelligence",
            fingerprint = "a".repeat(64), capability = mediaCap)
        var sha = "b".repeat(64)
        val registry = { UnifiedPluginRegistry(listOf(current)) }
        val choices = HostProviderPreferences(storage, registry, { sha })
        choices.select(mediaCap, current.registryKey)
        assertEquals(HostProviderSelectionStatus.READY, choices.resolve(mediaCap).status)
        sha = "c".repeat(64)
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED, choices.resolve(mediaCap).status)
        sha = "b".repeat(64)
        current = current.copy(publisherFingerprint = "c".repeat(64))
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED, choices.resolve(mediaCap).status)
        current = current.copy(publisherFingerprint = "a".repeat(64),
            capabilities = listOf(UnifiedPluginCapability("media.filename.parse")))
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED, choices.resolve(mediaCap).status)
        current = current.copy(capabilities = listOf(mediaCap))
        assertEquals(HostProviderSelectionStatus.READY, choices.resolve(mediaCap).status)
    }

    @Test fun retiredStreamDeclarationCannotBecomeSelectedProvider() {
        val cap = UnifiedPluginCapability("media.stream.inspect")
        val current = entry(PluginFamily.EXTENSION, "org.rexmee.stream-intelligence",
            fingerprint = "a".repeat(64), capability = cap)
        val storage = MemoryBackend()
        val choices = HostProviderPreferences(storage, { UnifiedPluginRegistry(listOf(current)) },
            { "b".repeat(64) })
        try {
            choices.select(cap, current.registryKey)
            fail("retired stream capability must never be selected")
        } catch (_: IllegalArgumentException) {}
        assertTrue(storage.data.isEmpty())
        assertNull(HostCapabilityPolicy.permission(PluginFamily.EXTENSION, cap))
    }

    @Test fun selectingAnUnsupportedDisabledOrUnverifiedProviderIsRejected() {
        val storage = MemoryBackend()
        var current = entry(PluginFamily.EXTENSION, "org.rexmee.stream-intelligence",
            fingerprint = "a".repeat(64), capability = mediaCap, enabled = false)
        var hash: String? = "b".repeat(64)
        val selections = HostProviderPreferences(storage, {
            UnifiedPluginRegistry(listOf(current))
        }, { hash })
        try {
            selections.select(mediaCap, current.registryKey)
            fail("disabled provider accepted")
        } catch (_: IllegalArgumentException) {}
        current = current.copy(enabled = true)
        hash = null
        try {
            selections.select(mediaCap, current.registryKey)
            fail("unsigned provider accepted")
        } catch (_: IllegalArgumentException) {}
        current = current.copy(capabilities = listOf(UnifiedPluginCapability("cloud.file.write")))
        hash = "b".repeat(64)
        try {
            selections.select(mediaCap, current.registryKey)
            fail("undeclared provider accepted")
        } catch (_: IllegalArgumentException) {}
        assertTrue(storage.data.isEmpty())
    }

    @Test fun dispatcherRejectsInvalidSavedChoiceRatherThanSilentlySwitchingProvider() {
        val storage = MemoryBackend()
        var a = entry(PluginFamily.SITE, "filmy-hub")
        val b = entry(PluginFamily.SITE, "hmxz")
        val entries = { UnifiedPluginRegistry(listOf(a, b)) }
        val prefs = HostProviderPreferences(storage, entries)
        prefs.select(siteCap, a.registryKey)
        val gate = HostCapabilityDispatcher(entries, selectedProvider = { prefs.resolve(it) })
        val request = HostCapabilityRequest(siteCap,
            hostPermissions = setOf(HostPermission.SITE_BROWSE))
        assertEquals(a.registryKey, gate.authorize(request).registryKey)
        a = a.copy(version = "2.0.0")
        try {
            gate.authorize(request)
            fail("stale preference must not route to another plugin")
        } catch (e: HostDispatchException) {
            assertEquals(HostDispatchError.PROVIDER_REVIEW_REQUIRED, e.code)
        }
        assertEquals(b.registryKey, gate.authorize(request.copy(providerKey = b.registryKey)).registryKey)
        prefs.select(siteCap, b.registryKey)
        assertEquals(b.registryKey, gate.authorize(request).registryKey)
    }

    @Test fun malformedChoiceCannotBecomeAnExecutableOrUnverifiedIdentity() {
        val storage = MemoryBackend()
        val a = entry(PluginFamily.SITE, "filmy-hub")
        val prefs = HostProviderPreferences(storage, { UnifiedPluginRegistry(listOf(a)) })
        prefs.select(siteCap, a.registryKey)
        val key = storage.data.keys.single()
        storage.data[key] = "sites:filmy-hub\n1.0.0\n-\n-\nother"
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED, prefs.resolve(siteCap).status)
        storage.data[key] = "drives:quark\n1.0.0\n-\n-"
        assertEquals(HostProviderSelectionStatus.REVIEW_REQUIRED, prefs.resolve(siteCap).status)
    }
}
