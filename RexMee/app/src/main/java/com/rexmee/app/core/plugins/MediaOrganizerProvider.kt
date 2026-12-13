package com.rexmee.app.core.plugins

import android.content.Context
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryPublishDraft
import com.rexmee.app.core.LibraryPublishResult
import com.rexmee.app.core.PublishMediaType
import com.rexmee.app.core.QuarkDrivePage
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.extensions.MediaOrganizerRules
import com.rexmee.app.storage.ExtensionPackageStore

internal class MediaOrganizerProvider(
    private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher,
    private val readFolder: (String, Int, String?, String?) -> QuarkDrivePage
) {
    private val publication = HostCapabilityRequest(
        capability = UnifiedPluginCapability(MediaOrganizerRules.CAPABILITY),
        providerKey = "extensions:" + MediaOrganizerRules.PLUGIN_ID,
        hostPermissions = setOf(HostPermission.LOCAL_ORGANIZE_RULES),
        userInitiated = true,
        timeoutMillis = 600_000L
    )
    private val move = HostCapabilityRequest(
        capability = UnifiedPluginCapability("drive.file.move"),
        providerKey = "drives:quark",
        hostPermissions = setOf(HostPermission.DRIVE_FILE_MOVE),
        userInitiated = true,
        timeoutMillis = 600_000L
    )

    fun unavailableReason(): String? = when {
        !dispatcher.state(requireNotNull(publication.providerKey), publication.capability).callable ->
            "请从官方目录安装并启用 Media Organizer"
        !dispatcher.state(requireNotNull(move.providerKey), move.capability).enabled ->
            "请更新并启用官方夸克网盘插件"
        else -> null
    }

    fun targetFilter(type: PublishMediaType): (String) -> Boolean {
        val ticket = dispatcher.begin(publication)
        return try {
            val rules = store.publicationRules(requireNotNull(ticket.packageEvidence))
            dispatcher.complete(ticket, rules)
            val accepts: (String) -> Boolean = { path -> rules.acceptsDestination(type, path) }
            accepts
        } finally {
            dispatcher.cancel(ticket)
        }
    }

    fun readScope(source: ScannedCloudItem, target: ScannedCloudItem, type: PublishMediaType,
                  cookie: String?, ua: String?, cancelled: () -> Boolean): DualScanResult {
        val ticket = dispatcher.begin(publication)
        return try {
            val rules = store.publicationRules(requireNotNull(ticket.packageEvidence))
            val result = rules.readScope(source, target, type, cookie, ua,
                { cancelled() || !dispatcher.isCurrent(ticket) }, readFolder)
            dispatcher.complete(ticket, result)
        } finally {
            dispatcher.cancel(ticket)
        }
    }

    fun plan(scan: DualScanResult, source: ScannedCloudItem, target: ScannedCloudItem,
             type: PublishMediaType): LibraryPublishDraft {
        val ticket = dispatcher.begin(publication)
        return try {
            val rules = store.publicationRules(requireNotNull(ticket.packageEvidence))
            require(move.providerKey == "drives:" + rules.driveProvider)
            val driver = dispatcher.begin(move)
            try {
                val result = rules.plan(scan, source, target, type).copy(
                    drivePluginVersion = driver.version, organizerEpoch = ticket.epoch,
                    driveEpoch = driver.epoch
                )
                dispatcher.complete(driver, result)
                dispatcher.complete(ticket, result) { it.organizerPackageHash == ticket.packageEvidence }
            } finally {
                dispatcher.cancel(driver)
            }
        } finally {
            dispatcher.cancel(ticket)
        }
    }

    fun execute(context: Context, draft: LibraryPublishDraft,
                cookie: String?, userAgent: String?): LibraryPublishResult = try {
        val organizer = dispatcher.begin(publication)
        try {
            val rules = store.publicationRules(requireNotNull(organizer.packageEvidence))
            require(draft.organizerPackageHash == rules.packageHash && draft.organizerEpoch == organizer.epoch &&
                move.providerKey == "drives:" + rules.driveProvider) {
                "Media Organizer 已变化，请重新预览并确认"
            }
            val driver = dispatcher.begin(move)
            try {
                require(draft.drivePluginVersion == driver.version && draft.driveEpoch == driver.epoch) {
                    "夸克网盘插件已变化，请重新预览并确认"
                }
                rules.execute(context, draft, cookie, userAgent) {
                    dispatcher.isCurrent(organizer) && dispatcher.isCurrent(driver)
                }
            } finally {
                dispatcher.cancel(driver)
            }
        } finally {
            dispatcher.cancel(organizer)
        }
    } catch (error: Exception) {
        LibraryPublishResult(false, unavailableReason() ?: error.message ?: "上架插件无法执行")
    }
}
