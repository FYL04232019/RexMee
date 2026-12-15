package com.rexmee.app.core.plugins

/**
 * U1: one read-only identity and capability index over existing plugin stores.
 *
 * This is NOT an installation authority or execution grant. Business actions and
 * persisted state remain owned by the existing site/drive/extension stores.
 */
enum class PluginFamily(val category: String) {
    SITE("sites"), DRIVE("drives"), EXTENSION("extensions")
}

data class UnifiedPluginCapability(
    val id: String,
    val apiVersion: Int = 1
) {
    init {
        require(id.matches(Regex("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,7}"))) {
            "插件能力 ID 无效"
        }
        require(apiVersion in 1..1000) { "插件能力版本无效" }
    }
}

data class UnifiedPluginEntry(
    val family: PluginFamily,
    val legacyId: String,
    val name: String,
    val version: String,
    val enabled: Boolean,
    val builtIn: Boolean = false,
    val rollbackVersion: String? = null,
    val publisherFingerprint: String? = null,
    val capabilities: List<UnifiedPluginCapability>
) {
    /** Keep pre-existing IDs unchanged and namespace them ONLY in this index. */
    val registryKey: String get() = family.category + ":" + legacyId

    init {
        require(legacyId.isNotBlank() && !legacyId.contains(':') && !legacyId.contains('/')) {
            "插件身份无效"
        }
        require(name.isNotBlank()) { "插件名称无效" }
        require(version.matches(Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"))) {
            "插件版本无效"
        }
        require(capabilities.distinct().size == capabilities.size) { "插件能力重复" }
        if (publisherFingerprint != null) {
            require(publisherFingerprint.matches(Regex("[a-f0-9]{64}"))) {
                "发布者指纹无效"
            }
        }
    }
}

/**
 * A predictable, non-mutating view. An enabled declaration is not proof of
 * callable runtime support, network privileges or access to user files.
 */
class UnifiedPluginRegistry(entries: Collection<UnifiedPluginEntry>) {
    private val values: List<UnifiedPluginEntry>

    init {
        require(entries.map { it.registryKey }.distinct().size == entries.size) {
            "同类型插件身份冲突"
        }
        values = entries.sortedWith(compareBy<UnifiedPluginEntry> { it.family.ordinal }
            .thenBy { it.name.lowercase() }.thenBy { it.legacyId })
    }

    fun all(): List<UnifiedPluginEntry> = values.toList()

    fun find(family: PluginFamily, originalId: String): UnifiedPluginEntry? =
        values.find { it.family == family && it.legacyId == originalId }

    fun byCategory(family: PluginFamily): List<UnifiedPluginEntry> =
        values.filter { it.family == family }

    /** Declared providers; only the corresponding trusted host adapter may execute. */
    fun declaredProviders(capabilityId: String, apiVersion: Int): List<UnifiedPluginEntry> =
        values.filter { entry -> entry.capabilities.any {
            it.id == capabilityId && it.apiVersion == apiVersion
        } }

    fun enabledProviders(capabilityId: String, apiVersion: Int): List<UnifiedPluginEntry> =
        declaredProviders(capabilityId, apiVersion).filter { it.enabled }

    /**
     * Never resolve ambiguous providers by installation order. Provider choice
     * and invocation will be implemented by the later unified dispatcher.
     */
    fun resolveEnabled(
        capabilityId: String, apiVersion: Int,
        preferredRegistryKey: String? = null
    ): UnifiedPluginEntry? {
        val providers = enabledProviders(capabilityId, apiVersion)
        return if (preferredRegistryKey == null) providers.singleOrNull()
        else providers.singleOrNull { it.registryKey == preferredRegistryKey }
    }
}

/** Stable compatibility names; neither changes a legacy manifest nor grants a permission. */
object LegacyPluginCapabilities {
    private val siteMap = mapOf(
        "OPEN" to "site.page.open",
        "SEARCH_NAVIGATION" to "site.search.navigate",
        "SEARCH_RESULTS" to "site.search.results",
        "THREAD_INSPECT" to "site.thread.inspect",
        "QUICK_REPLY" to "site.thread.reply",
        "SHARE_EXTRACT" to "site.share.extract"
    )

    fun site(raw: String): UnifiedPluginCapability =
        UnifiedPluginCapability(requireNotNull(siteMap[raw]) { "站点能力不受支持" })

    fun drive(raw: String): UnifiedPluginCapability = when (raw) {
        "WEB_LOGIN" -> UnifiedPluginCapability("drive.website.login")
        "FOLDER_LIST" -> UnifiedPluginCapability("drive.folder.list")
        "CLOUD_SEARCH" -> UnifiedPluginCapability("drive.file.search")
        "FOLDER_MOVE" -> UnifiedPluginCapability("drive.folder.move")
            "FOLDER_RENAME" -> UnifiedPluginCapability("drive.folder.rename")
            "FOLDER_CREATE" -> UnifiedPluginCapability("drive.folder.create")
            "SIDECAR_WRITE" -> UnifiedPluginCapability("drive.sidecar.write")
            "NFO_READ" -> UnifiedPluginCapability("drive.nfo.read")
            "FILE_MOVE" -> UnifiedPluginCapability("drive.file.move")
        "FOLDER_TRASH" -> UnifiedPluginCapability("drive.folder.trash")
        "FILE_RENAME" -> UnifiedPluginCapability("drive.file.rename")
        "SHARE_TRANSFER" -> UnifiedPluginCapability("drive.share.transfer")
        else -> throw IllegalArgumentException("网盘能力不受支持")
    }
}
