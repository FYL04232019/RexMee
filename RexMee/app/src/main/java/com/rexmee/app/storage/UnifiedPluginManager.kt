package com.rexmee.app.storage

import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.SitePluginCapability
import com.rexmee.app.core.plugins.PluginFamily
import com.rexmee.app.core.plugins.PluginPackageFamily
import com.rexmee.app.core.plugins.PluginPackageFormat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** U2: one immutable installation proposal, with each original store retaining authority. */
sealed class UnifiedInstallPreview {
    abstract val family: PluginFamily
    abstract val id: String
    abstract val name: String
    abstract val version: String
    abstract val previousVersion: String?

    data class Site(val preview: SitePluginImportPreview) : UnifiedInstallPreview() {
        override val family get() = PluginFamily.SITE
        override val id get() = preview.plugin.id
        override val name get() = preview.plugin.name
        override val version get() = preview.plugin.version
        override val previousVersion get() = preview.previousVersion
    }
    data class Drive(val spec: DrivePluginSpec, val archive: ByteArray,
                     override val previousVersion: String?,
                     internal val catalogSha256: String? = null,
                     internal val addedCapabilities: Set<com.rexmee.app.core.DrivePluginCapability> = emptySet()) : UnifiedInstallPreview() {
        override val family get() = PluginFamily.DRIVE
        override val id get() = spec.id
        override val name get() = spec.name
        override val version get() = spec.version
    }
    data class Extension(val preview: ExtensionInstallPreview) : UnifiedInstallPreview() {
        override val family get() = PluginFamily.EXTENSION
        override val id get() = preview.inspected.manifest.id
        override val name get() = preview.inspected.manifest.name
        override val version get() = preview.inspected.manifest.version
        override val previousVersion get() = preview.previousVersion
    }
}

data class UnifiedInstallResult(
    val family: PluginFamily, val id: String, val name: String, val version: String,
    val replacedSiteIds: Set<String> = emptySet()
)

/**
 * U2 compatibility coordinator. There is one SAF input, one typed preview and
 * one lifecycle command surface. The original stores still own verification,
 * persistence, permissions, session data and recovery. There is no new state
 * database, no "last installed provider" and no double-write of enabled state.
 */
class UnifiedPluginManager(
    private val sites: SitePluginStore,
    private val drives: DrivePluginStore,
    private val extensions: ExtensionPackageStore
) {
    fun snapshot() = UnifiedPluginCatalog(sites, drives, extensions).snapshot()

    fun previewInstall(
        input: InputStream,
        extensionOrigin: ExtensionInstallOrigin = ExtensionInstallOrigin.LOCAL_IMPORT
    ): UnifiedInstallPreview = previewInstall(input, extensionOrigin, null)

    internal fun previewOfficialDrive(input: InputStream, sha256: String): UnifiedInstallPreview =
        previewInstall(input, ExtensionInstallOrigin.OFFICIAL_CATALOG, sha256)

    private fun previewInstall(
        input: InputStream, extensionOrigin: ExtensionInstallOrigin, catalogSha256: String?
    ): UnifiedInstallPreview {
        val bytes = readBounded(input)
        val kind = PluginPackageFormat.detect(ByteArrayInputStream(bytes))
        return when (kind) {
            PluginPackageFamily.LEGACY_SITE ->
                UnifiedInstallPreview.Site(sites.preview(ByteArrayInputStream(bytes)))
            PluginPackageFamily.LEGACY_DRIVE -> {
                val (spec, checked) = drives.preview(ByteArrayInputStream(bytes), catalogSha256)
                val previous = drives.find(spec.id)
                if (previous != null) {
                    require(previous.canReplace(spec)) { "网盘插件身份或权限改变" }
                    require(PluginVersionPolicy.compare(spec.version, previous.version) >= 0) {
                        "网盘插件版本不能倒退"
                    }
                    if (previous.version == spec.version) require(spec == previous) {
                        "同版本网盘插件内容不一致"
                    }
                }
                UnifiedInstallPreview.Drive(spec, checked, previous?.version, catalogSha256,
                    spec.capabilities - previous?.capabilities.orEmpty())
            }
            PluginPackageFamily.SIGNED_EXTENSION ->
                UnifiedInstallPreview.Extension(extensions.preview(ByteArrayInputStream(bytes), extensionOrigin))
        }
    }

    /**
     * Called ONLY after the UI asks for explicit approval. All stores re-check
     * the bytes and persisted state before committing. No auto-enable.
     */
    fun install(
        preview: UnifiedInstallPreview,
        approved: Boolean,
        approvedPublisherChange: Boolean = false,
        approvedSourceChange: Boolean = false
    ): UnifiedInstallResult {
        require(approved) { "安装或升级需要确认" }
        return when (preview) {
            is UnifiedInstallPreview.Site -> {
                val original = preview.preview
                val fresh = sites.preview(ByteArrayInputStream(original.packageBytes))
                require(fresh.plugin == original.plugin &&
                    fresh.previousVersion == original.previousVersion &&
                    fresh.newCapabilities == original.newCapabilities &&
                    fresh.replacesInstalledIds == original.replacesInstalledIds) {
                    "站点插件状态或内容已变化，请重新预览"
                }
                val installed = sites.install(ByteArrayInputStream(original.packageBytes),
                    original.newCapabilities, original.replacesInstalledIds)
                UnifiedInstallResult(PluginFamily.SITE, installed.id, installed.name,
                    installed.version, original.replacesInstalledIds)
            }
            is UnifiedInstallPreview.Drive -> {
                val fresh = drives.preview(ByteArrayInputStream(preview.archive), preview.catalogSha256)
                require(fresh.first == preview.spec && fresh.second.contentEquals(preview.archive) &&
                    drives.find(preview.id)?.version == preview.previousVersion) {
                    "网盘插件状态或内容已变化，请重新预览"
                }
                drives.install(preview.spec, preview.archive, preview.catalogSha256)
                // Preserve an explicitly pinned or unpinned home state during upgrades.
                if (preview.previousVersion == null) drives.addAfterFirstInstall(preview.id)
                UnifiedInstallResult(PluginFamily.DRIVE, preview.id, preview.name, preview.version)
            }
            is UnifiedInstallPreview.Extension -> {
                val installed = extensions.install(preview.preview, approvePublisher = true,
                    approvePublisherChange = approvedPublisherChange,
                    approveSourceChange = approvedSourceChange)
                UnifiedInstallResult(PluginFamily.EXTENSION, installed.manifest.id,
                    installed.manifest.name, installed.manifest.version)
            }
        }
    }

    /** Semantics are identical; an unsupported action fails, never becomes a no-op. */
    fun setEnabled(family: PluginFamily, id: String, enabled: Boolean) {
        when (family) {
            PluginFamily.SITE -> sites.setEnabled(id, enabled)
            PluginFamily.DRIVE -> drives.setEnabled(id, enabled)
            PluginFamily.EXTENSION -> extensions.setEnabled(id, enabled)
        }
    }

    fun rollback(family: PluginFamily, id: String) {
        when (family) {
            PluginFamily.SITE -> sites.rollback(id)
            PluginFamily.DRIVE -> drives.rollback(id)
            PluginFamily.EXTENSION -> extensions.rollback(id)
        }
    }

    fun uninstall(family: PluginFamily, id: String) {
        when (family) {
            PluginFamily.SITE -> sites.uninstall(id)
            PluginFamily.DRIVE -> drives.uninstall(id)
            PluginFamily.EXTENSION -> extensions.uninstall(id)
        }
    }

    fun rollbackVersion(family: PluginFamily, id: String): String? = when (family) {
        PluginFamily.SITE -> sites.rollbackVersion(id)
        PluginFamily.DRIVE -> drives.rollbackVersion(id)
        PluginFamily.EXTENSION -> extensions.find(id)?.rollbackVersion
    }

    fun resetSiteBuiltin(id: String) = sites.resetBuiltinRules(id)
    fun setDriveHomeAdded(id: String, added: Boolean) = drives.setAdded(id, added)

    private fun readBounded(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= 1024 * 1024) { "插件包超过安装限制" }
            output.write(buffer, 0, count)
        }
        require(output.size() > 0) { "插件包为空" }
        return output.toByteArray()
    }
}

/** Shared three-segment numeric comparison. Site and extension stores also recheck independently. */
object PluginVersionPolicy {
    fun compare(left: String, right: String): Int {
        fun parse(raw: String): List<Int> {
            require(raw.matches(Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"))) {
                "插件版本格式无效"
            }
            return raw.split('.').map { it.toInt() }
        }
        val a = parse(left)
        val b = parse(right)
        for (i in 0..2) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return 0
    }
}
