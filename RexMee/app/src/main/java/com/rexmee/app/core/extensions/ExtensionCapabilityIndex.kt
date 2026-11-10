package com.rexmee.app.core.extensions

/** A declaration index, NOT a plugin executor or installed-plugin authority. */
data class ExtensionCapabilityProvider(
    val pluginId: String,
    val pluginVersion: String,
    val capabilityId: String,
    val capabilityVersion: Int,
    val entry: String
)

/**
 * No implicit last-installed-wins policy. Multiple providers can coexist.
 * Ambiguous resolution returns null until a provider is explicitly chosen.
 */
class ExtensionCapabilityIndex(manifests: Collection<ExtensionManifest>) {
    private val providers: List<ExtensionCapabilityProvider>

    init {
        require(manifests.map { it.id }.distinct().size == manifests.size) {
            "插件 ID 重复"
        }
        providers = manifests.flatMap { manifest ->
            require(manifest.supportsHost(ExtensionManifest.CURRENT_HOST_API)) {
                "插件 Host API 不兼容"
            }
            manifest.capabilities.map { cap ->
                ExtensionCapabilityProvider(manifest.id, manifest.version,
                    cap.id, cap.version, cap.entry)
            }
        }.sortedWith(compareBy<ExtensionCapabilityProvider> { it.capabilityId }
            .thenBy { it.capabilityVersion }.thenBy { it.pluginId })
    }

    fun providersFor(id: String, version: Int): List<ExtensionCapabilityProvider> =
        providers.filter { it.capabilityId == id && it.capabilityVersion == version }

    fun resolve(
        id: String,
        version: Int,
        preferredPluginId: String? = null
    ): ExtensionCapabilityProvider? {
        val options = providersFor(id, version)
        return if (preferredPluginId != null) options.singleOrNull {
            it.pluginId == preferredPluginId
        } else options.singleOrNull()
    }
}
