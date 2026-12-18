package com.rexmee.app.core.plugins

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.*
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

    fun mark(file: ScannedCloudItem, state: LibraryCareState, confirmed: Boolean,
             cookie: String?, agent: String?): MediaOrganizerRules.MarkResult {
        val organizer = dispatcher.begin(publication.copy(capability = UnifiedPluginCapability("organize.name.mark")))
        try {
            val rules = store.markRules()
            require(rules.packageHash == organizer.packageEvidence)
            val driver = dispatcher.begin(move.copy(capability = UnifiedPluginCapability("drive.file.rename"),
                hostPermissions = setOf(HostPermission.DRIVE_FILE_RENAME)))
            try {
                val result = rules.markCloudName(file, state, confirmed, cookie, agent, readFolder) {
                    dispatcher.isCurrent(organizer) && dispatcher.isCurrent(driver)
                }
                dispatcher.complete(driver, result)
                return dispatcher.complete(organizer, result)
            } finally { dispatcher.cancel(driver) }
        } finally { dispatcher.cancel(organizer) }
    }

    fun unavailableReason(): String? {
        val organizer = dispatcher.state(requireNotNull(publication.providerKey), publication.capability)
        if (!organizer.declared)
            return "请在官方插件目录安装并启用 Media Organizer。"
        if (!organizer.enabled)
            return "Media Organizer 未启用。请在插件管理中启用后重新上架。"
        if (!organizer.callable)
            return "Media Organizer 无法通过身份校验。请在官方插件目录检查该插件。"

        val driver = dispatcher.state(requireNotNull(move.providerKey), move.capability)
        if (!driver.declared)
            return "请在官方插件目录安装或更新夸克网盘插件至 1.5.0，再重新上架。"
        if (!driver.enabled)
            return "夸克网盘插件未启用。请在插件管理中启用后重新上架。"
        return null
    }

    private fun <T> withMovieRules(action: (MediaOrganizerRules, HostInvocationTicket,
        HostInvocationTicket) -> T): T {
        val organizer = dispatcher.begin(publication)
        try {
            val rules = store.publicationRules(requireNotNull(organizer.packageEvidence))
            require(move.providerKey == "drives:" + rules.driveProvider)
            val driver = dispatcher.begin(move)
            try {
                val result = action(rules, organizer, driver)
                dispatcher.complete(driver, result)
                return dispatcher.complete(organizer, result)
            } finally { dispatcher.cancel(driver) }
        } finally { dispatcher.cancel(organizer) }
    }

    fun <T> work(file: ScannedCloudItem, action: WorkTransfer.Action, approvedFolder: String?,
                 cookie: String?, agent: String?, cancelled: () -> Boolean,
                 conflicts: PublicationConflicts, run: (WorkSession) -> T): T =
        workScope(listOf(file to approvedFolder),action,cookie,agent,cancelled,conflicts,run)

    fun <T> workItems(items: List<MediaAutoItem>, cookie: String?, agent: String?,
                      cancelled: () -> Boolean, conflicts: PublicationConflicts,
                      run: (WorkSession) -> T): T =
        workScope(items.map { it.source to requireNotNull(it.approvedNaming).folder },
            WorkTransfer.Action.ORGANIZE,cookie,agent,cancelled,conflicts,run)

    private fun <T> workScope(files: List<Pair<ScannedCloudItem,String?>>, action: WorkTransfer.Action,
        cookie: String?, agent: String?, cancelled: () -> Boolean, conflicts: PublicationConflicts,
        run: (WorkSession) -> T): T =
        withMovieRules { rules, organizer, driver ->
            val permissions = mapOf("drive.folder.move" to HostPermission.DRIVE_FOLDER_MOVE,
                "drive.folder.rename" to HostPermission.DRIVE_FOLDER_RENAME,
                "drive.folder.create" to HostPermission.DRIVE_FOLDER_CREATE,
                "drive.sidecar.write" to HostPermission.DRIVE_SIDECAR_WRITE,
                "drive.file.rename" to HostPermission.DRIVE_FILE_RENAME,
                "drive.folder.list" to HostPermission.DRIVE_FOLDER_READ)
            val tickets = mutableMapOf("drive.file.move" to driver)
            fun authorize(key: String) {
                tickets.getOrPut(key) {
                    dispatcher.begin(move.copy(capability=UnifiedPluginCapability(key),
                        hostPermissions=setOf(permissions.getValue(key))))
                }
                check(dispatcher.isCurrent(organizer) && tickets.values.all { dispatcher.isCurrent(it) }) {
                    "插件授权已变化，请重新审核"
                }
            }
            try {
                val scan = {
                    authorize("drive.folder.list")
                    readMovieScopes(files,action,cookie,agent,readFolder) { false }
                }
                check(!cancelled())
                run(WorkSession(rules,organizer.epoch,driver.epoch,cookie,agent,scan,conflicts,::authorize))
            } finally { tickets.values.filterNot { it == driver }.forEach { dispatcher.cancel(it) } }
        }

    fun identifiedMovie(ctx: Context, area: ScannedArea, source: ScannedCloudItem, id: Int, token: String?) =
        withMovieRules { rules, _, _ ->
            require(rules.workEnabled && area.complete && source in area.entries)
            rules.guardPath(source.path)
            require(!token.isNullOrBlank()) { "补齐缺项需要 TMDB 凭据" }
            identifiedPreview(ctx,area,source,id,token)
        }

    fun reviewMovie(item: MediaAutoItem, library: ScannedArea, media: ScannedArea) =
        withMovieRules { rules, organizer, driver ->
            rules.reviewMovie(item, library, media, organizer.epoch, driver.epoch)
        }

    fun publishMovie(ctx: Context, review: PublicationReview, item: MediaAutoItem,
        cookie: String?, agent: String?, token: String?, conflicts: PublicationConflicts,
        cancelled: () -> Boolean, progress: (String) -> Unit): MediaAutoOutcome {
        val trace = PublicationTrace()
        return try {
            withMovieRules { rules, organizer, driver ->
                require(review.organizerEpoch == organizer.epoch && review.driveEpoch == driver.epoch) {
                    "插件已变化，请重新审核"
                }
                rules.publishMovie(ctx, review, item, cookie, agent, token, readFolder, conflicts,
                    { !cancelled() && dispatcher.isCurrent(organizer) && dispatcher.isCurrent(driver) },
                    progress, trace)
            }
        } catch (e: Exception) {
            trace.failed(e)
        }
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


internal fun identifiedPreview(ctx: Context, area: ScannedArea, source: ScannedCloudItem,
                               id: Int, token: String): MediaAutoPreview {
    val details = MetadataCapabilityHost.movieDetail(id,token)
    require(details.id == id && details.year in 1900..2099)
    val original = details.originalTitle.ifBlank { details.title }
    val existing = MovieOwnership.existingTitle(area,source,id,details.year)
    val title = MediaScrapeNaming.safeTitle(existing ?: original)
    val locale = if (existing != null) "zh-CN" else "original"
    return MediaAutoPreview(listOf(MediaAutoItem(source,title,details.year,id,null,original,
        selectedLocale=locale, scrape=details)),emptyList(),1,false)
}
