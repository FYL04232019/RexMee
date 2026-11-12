package com.rexmee.app.core.plugins

/**
 * U3b: one per-capability, host-controlled provider choice.
 * This is NOT a plugin permission grant or an alternate plugin state store.
 * Backing storage only contains public identity metadata (no token/cookie/key).
 */
interface HostProviderPreferenceBackend {
    fun read(key: String): String?
    /** Must commit before returning; throwing means the previous choice survives. */
    fun write(key: String, value: String)
    fun remove(key: String)
}

enum class HostProviderSelectionStatus { NONE, READY, REVIEW_REQUIRED }

data class HostProviderSelection(
    val status: HostProviderSelectionStatus,
    val registryKey: String? = null
)

class HostProviderPreferences(
    private val backend: HostProviderPreferenceBackend,
    private val registry: () -> UnifiedPluginRegistry,
    private val verifiedEvidence: (UnifiedPluginEntry) -> String? = { null }
) {
    private val digest = Regex("[a-f0-9]{64}")
    private val identifier = Regex("(sites|drives|extensions):[A-Za-z0-9._-]+")
    private val cleanVersion = Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")

    private fun key(cap: UnifiedPluginCapability): String =
        "selected:" + cap.id + "@" + cap.apiVersion

    private fun snapshot(entry: UnifiedPluginEntry): String {
        require(identifier.matches(entry.registryKey) && cleanVersion.matches(entry.version)) {
            "插件身份或版本格式不受支持"
        }
        val fingerprint = entry.publisherFingerprint
        val evidence = if (entry.family == PluginFamily.EXTENSION) {
            require(fingerprint?.matches(digest) == true) { "扩展发布者身份未验证" }
            verifiedEvidence(entry).also {
                require(it?.matches(digest) == true) { "扩展活动包未经验证" }
            }
        } else null
        return listOf(entry.registryKey, entry.version, fingerprint ?: "-", evidence ?: "-")
            .joinToString("\n")
    }

    /** Persist ONLY an explicit user choice of an enabled, supported provider. */
    @Synchronized fun select(cap: UnifiedPluginCapability, providerKey: String) {
        val entry = registry().declaredProviders(cap.id, cap.apiVersion)
            .find { it.registryKey == providerKey } ?: throw IllegalArgumentException("插件未声明该能力")
        require(entry.enabled) { "插件未启用" }
        require(HostCapabilityPolicy.permission(entry.family, cap) != null) {
            "宿主不支持该能力"
        }
        backend.write(key(cap), snapshot(entry))
    }

    @Synchronized fun resolve(cap: UnifiedPluginCapability): HostProviderSelection {
        val stored = backend.read(key(cap)) ?: return HostProviderSelection(HostProviderSelectionStatus.NONE)
        val parts = stored.split('\n')
        if (parts.size != 4 || !identifier.matches(parts[0]) ||
            !cleanVersion.matches(parts[1]) ||
            (parts[2] != "-" && !digest.matches(parts[2])) ||
            (parts[3] != "-" && !digest.matches(parts[3]))) {
            return HostProviderSelection(HostProviderSelectionStatus.REVIEW_REQUIRED)
        }
        val entry = registry().declaredProviders(cap.id, cap.apiVersion)
            .find { it.registryKey == parts[0] }
            ?: return HostProviderSelection(HostProviderSelectionStatus.REVIEW_REQUIRED)
        if (!entry.enabled || HostCapabilityPolicy.permission(entry.family, cap) == null) {
            return HostProviderSelection(HostProviderSelectionStatus.REVIEW_REQUIRED)
        }
        val expected = runCatching { snapshot(entry) }.getOrNull()
        return if (expected != null && expected == stored)
            HostProviderSelection(HostProviderSelectionStatus.READY, entry.registryKey)
        else HostProviderSelection(HostProviderSelectionStatus.REVIEW_REQUIRED)
    }

    /** Never silently switch to another installed package when the chosen one disappears. */
    @Synchronized fun clear(cap: UnifiedPluginCapability) {
        backend.remove(key(cap))
    }
}
