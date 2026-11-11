package com.rexmee.app.storage

import com.rexmee.app.core.plugins.LegacyPluginCapabilities
import com.rexmee.app.core.plugins.PluginFamily
import com.rexmee.app.core.plugins.UnifiedPluginCapability
import com.rexmee.app.core.plugins.UnifiedPluginEntry
import com.rexmee.app.core.plugins.UnifiedPluginRegistry

/**
 * U1 compatibility adapter. Snapshots CURRENT store state on every call.
 * It does not copy files, modify preferences, issue network requests or
 * bypass each store's established validation/enablement authority.
 */
class UnifiedPluginCatalog(
    private val sites: SitePluginStore,
    private val drives: DrivePluginStore,
    private val extensions: ExtensionPackageStore
) {
    fun snapshot(): UnifiedPluginRegistry {
        val siteRegistry = sites.registry()
        val sourceEntries = siteRegistry.all().map { spec ->
            UnifiedPluginEntry(
                family = PluginFamily.SITE,
                legacyId = spec.id,
                name = spec.name,
                version = spec.version,
                enabled = siteRegistry.isEnabled(spec.id),
                builtIn = spec.builtin,
                rollbackVersion = sites.rollbackVersion(spec.id),
                capabilities = spec.capabilities.map { LegacyPluginCapabilities.site(it.name) }
                    .sortedBy { it.id }
            )
        }
        val driveEntries = drives.all().map { spec ->
            UnifiedPluginEntry(
                family = PluginFamily.DRIVE,
                legacyId = spec.id,
                name = spec.name,
                version = spec.version,
                enabled = drives.isEnabled(spec.id),
                capabilities = spec.capabilities.map { LegacyPluginCapabilities.drive(it.name) }
            )
        }
        val extensionEntries = extensions.all().map { installed ->
            val manifest = installed.manifest
            UnifiedPluginEntry(
                family = PluginFamily.EXTENSION,
                legacyId = manifest.id,
                name = manifest.name,
                version = manifest.version,
                enabled = installed.enabled,
                rollbackVersion = installed.rollbackVersion,
                publisherFingerprint = installed.publisherFingerprint,
                capabilities = manifest.capabilities.map { cap ->
                    UnifiedPluginCapability(cap.id, cap.version)
                }
            )
        }
        return UnifiedPluginRegistry(sourceEntries + driveEntries + extensionEntries)
    }
}
