package com.rexmee.app.core.plugins

import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.storage.ExtensionPackageStore

/** Advisory filename-only result from the official Media Intelligence publisher. */
internal class OrganizeFilenameSuggestions(
    private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher
) {
    fun suggest(filename: String, catalog: TrustedPluginCatalog): FilenameAnalysis {
        val official = requireNotNull(catalog.find(PluginFamily.EXTENSION, PROVIDER_ID))
        val fingerprint = requireNotNull(official.publisherFingerprint)
        val capability = UnifiedPluginCapability(ExtensionMediaEngine.SUGGEST)
        val ticket = dispatcher.beginTyped(HostCapabilityRequest(
            capability = capability,
            providerKey = "extensions:" + PROVIDER_ID,
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES),
            userInitiated = true
        ), HostCapabilityInput.Filename(filename))
        try {
            require(ticket.invocation.publisherFingerprint == fingerprint) {
                "Media Intelligence 发布者与官方目录不匹配"
            }
            val analysis = store.runMediaCapability(PROVIDER_ID, capability.id, filename)
            dispatcher.completeTyped(ticket, HostCapabilityOutput.FilenameResult(
                analysis.pluginId, analysis.pluginVersion, analysis.capability,
                analysis.originalName, analysis.tags.size, analysis.suggestedName
            ))
            return analysis
        } finally {
            dispatcher.cancelTyped(ticket)
        }
    }

    private companion object {
        const val PROVIDER_ID = "org.rexmee.media-intelligence"
    }
}
