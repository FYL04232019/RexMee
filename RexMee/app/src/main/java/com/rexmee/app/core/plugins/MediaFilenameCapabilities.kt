package com.rexmee.app.core.plugins

import com.rexmee.app.core.ScrapeReadyMovieName
import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.core.extensions.FilenameParameters
import com.rexmee.app.core.extensions.MovieNamingRuleEngine
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.OfficialPluginPublisherRecovery
import com.rexmee.app.storage.PluginVersionPolicy

/** Pure filename parsing and authoritative confirmed naming from the verified publisher. */
internal class MediaFilenameCapabilities(
    private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher
) {
    fun identityProfile(): com.rexmee.app.core.extensions.FilenameIdentity {
        val ticket = dispatcher.begin(HostCapabilityRequest(
            UnifiedPluginCapability(ExtensionMediaEngine.PARSE),"extensions:$PROVIDER_ID",
            setOf(HostPermission.LOCAL_FILENAME_RULES),true))
        try {
            requireCurrentRules(ticket.version)
            val rules = store.operationData(PROVIDER_ID,ExtensionMediaEngine.PARSE,"parseFilename",
                requireNotNull(ticket.packageEvidence),null)
            val profile = requireNotNull(FilenameParameters.load(rules).identity) { FilenameParameters.UPDATE }
            check(dispatcher.isCurrent(ticket)) { "识别插件已变化，请重新审核" }
            return profile
        } finally { dispatcher.cancel(ticket) }
    }

    fun parse(filename: String, catalog: TrustedPluginCatalog): FilenameAnalysis {
        val official = requireNotNull(catalog.find(PluginFamily.EXTENSION, PROVIDER_ID))
        val fingerprint = requireNotNull(official.publisherFingerprint)
        val capability = UnifiedPluginCapability(ExtensionMediaEngine.PARSE)
        val ticket = dispatcher.beginTyped(HostCapabilityRequest(
            capability = capability,
            providerKey = "extensions:" + PROVIDER_ID,
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES),
            userInitiated = true
        ), HostCapabilityInput.Filename(filename))
        try {
            if (ticket.invocation.publisherFingerprint != fingerprint &&
                !isVerifiedPreviousPackage(official, ticket.invocation)) {
                throw HostDispatchException(HostDispatchError.UNVERIFIED,
                    "Media Intelligence 发布者与官方目录不匹配")
            }
            requireCurrentRules(ticket.invocation.version)
            val analysis = store.runMediaCapability(PROVIDER_ID, capability.id, filename)
            dispatcher.completeTyped(ticket, HostCapabilityOutput.FilenameResult(
                analysis.pluginId, analysis.pluginVersion, analysis.capability,
                analysis.originalName, analysis.tags.size
            ))
            return analysis
        } finally {
            dispatcher.cancelTyped(ticket)
        }
    }

    fun plan(filename: String, title: String, year: Int, tmdbId: Int,
             catalog: TrustedPluginCatalog): ScrapeReadyMovieName {
        val official = requireNotNull(catalog.find(PluginFamily.EXTENSION, PROVIDER_ID))
        val input = HostCapabilityInput.MovieNaming(filename, title, year, tmdbId)
        val ticket = dispatcher.beginTyped(HostCapabilityRequest(
            capability = UnifiedPluginCapability(MovieNamingRuleEngine.PLAN),
            providerKey = "extensions:" + PROVIDER_ID,
            hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES),
            userInitiated = true
        ), input)
        try {
            requireCurrentRules(ticket.invocation.version)
            if (ticket.invocation.publisherFingerprint != official.publisherFingerprint) {
                throw HostDispatchException(HostDispatchError.UNVERIFIED,
                    "Media Intelligence 发布者与官方目录不匹配")
            }
            val name = store.runMovieNaming(PROVIDER_ID, filename, title, year, tmdbId)
            dispatcher.completeTyped(ticket, HostCapabilityOutput.MovieNamingResult(
                input, name.folder, name.filename, requireNotNull(name.packageHash)))
            return name
        } finally {
            dispatcher.cancelTyped(ticket)
        }
    }

    fun isCurrentPlan(packageHash: String): Boolean =
        store.find(PROVIDER_ID)?.let {
            it.enabled && it.publisherTrusted && it.packageHash == packageHash
        } == true

    private fun requireCurrentRules(version: String) {
        require(PluginVersionPolicy.compare(version, "1.15.0") >= 0) { FilenameParameters.UPDATE }
    }

    private fun isVerifiedPreviousPackage(
        current: TrustedCatalogEntry,
        invocation: HostInvocationTicket
    ): Boolean {
        val anchors = OfficialPluginPublisherRecovery.anchors
        val previous = anchors.singleOrNull {
            it.id == PROVIDER_ID && it.version == current.version &&
                it.publisherFingerprint == current.publisherFingerprint &&
                it.packageSha256 == current.sha256
        }?.previousPublisherFingerprint ?: return false
        return invocation.publisherFingerprint == previous && anchors.any {
            it.id == PROVIDER_ID && it.version == invocation.version &&
                it.publisherFingerprint == previous && it.packageSha256 == invocation.packageEvidence
        }
    }

    private companion object {
        const val PROVIDER_ID = "org.rexmee.media-intelligence"
    }
}

internal fun filenameAnalysisFailure(error: Throwable): String =
    when ((error as? HostDispatchException)?.code) {
        HostDispatchError.NOT_ENABLED -> "Media Intelligence 未启用"
        HostDispatchError.NO_PROVIDER -> "未安装可用的 Media Intelligence"
        HostDispatchError.UNVERIFIED -> "Media Intelligence 签名校验失败"
        HostDispatchError.STALE -> "Media Intelligence 状态已变更，请重新预览"
        HostDispatchError.TIMEOUT -> "Media Intelligence 分析超时"
        else -> if (error.message == FilenameParameters.UPDATE) FilenameParameters.UPDATE else "Media Intelligence 分析失败"
    }
