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
    private val readFolder: (String, Int, String?, String?) -> QuarkDrivePage,
    private val categoryCreate: (String, String, String?, String?) -> Unit = QuarkMovieOrganizer::createOne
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

    private fun <T> categoryScope(cookie: String?, agent: String?, cancelled: () -> Boolean,
        run: (CategoryCreateRules, QuarkCategoryDrive, List<ScrapeProviderIdentity>, () -> Boolean) -> T): T {
        val tickets = mutableListOf<HostInvocationTicket>()
        fun begin(request: HostCapabilityRequest) =
            dispatcher.begin(request).also { tickets.add(it) }
        try {
            val rules = try {
                val organizer = begin(publication)
                store.categoryRules(requireNotNull(organizer.packageEvidence))
            } catch (e: Exception) {
                throw IllegalArgumentException("Media Organizer 不可用，请检查官方目录中的安装、更新及启用状态：" + e.message)
            }
            require(move.providerKey == "drives:" + rules.driveProvider)
            try {
                begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                    hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
                begin(move.copy(capability=UnifiedPluginCapability("drive.folder.create"),
                    hostPermissions=setOf(HostPermission.DRIVE_FOLDER_CREATE)))
            } catch (e: Exception) {
                throw IllegalArgumentException("夸克网盘目录能力不可用：" + e.message)
            }
            val identities = tickets.map { ScrapeProviderIdentity(it.providerKey,it.capability.id,
                it.version,it.publisherFingerprint,it.packageEvidence,it.epoch) }
            fun current() = !cancelled() && tickets.all(dispatcher::isCurrent)
            val result = run(rules,QuarkCategoryDrive(cookie,agent,readFolder,::current,categoryCreate),
                identities,::current)
            return result
        } finally { tickets.forEach(dispatcher::cancel) }
    }

    fun previewCategory(type: MediaCollectionType, scannedRoot: String, cookie: String?, agent: String?,
                        cancelled: () -> Boolean): CategoryApproval =
        categoryScope(cookie,agent,cancelled) { rules, drive, identities, current ->
            val epoch = QuarkMoveGate.epoch
            require(!QuarkMoveGate.active) { "已有网盘操作正在执行" }
            val inventory = drive.read(rules.area)
            require(inventory.root.fid == scannedRoot && epoch == QuarkMoveGate.epoch &&
                !QuarkMoveGate.active && current()) { "Media 根或授权已变化，请重新扫描" }
            CategoryApproval(rules.plan(type,inventory),identities,epoch)
        }

    fun executeCategory(approved: CategoryApproval, confirmed: Boolean, cookie: String?, agent: String?,
                        cancelled: () -> Boolean): MediaMaintainResult {
        if (!confirmed || cancelled() || approved.plan.action != CategoryAction.CREATE)
            return MediaMaintainResult(false,"未确认创建或计划无需写入")
        return try {
            categoryScope(cookie,agent,cancelled) { rules, drive, identities, current ->
                require(approved.identities == identities && approved.plan.packageHash == rules.packageHash) {
                    "插件或授权已变化，请重新审核"
                }
                val issue = QuarkLibraryPublisher.reserveMove(approved.writeEpoch,current) {}
                require(issue == null) { issue?.message.orEmpty() }
                try {
                    val fresh = drive.read(rules.area)
                    require(rules.plan(approved.plan.type,fresh) == approved.plan && current()) {
                        "确认后 Media 根或目录清单已变化，请重新审核；未写入"
                    }
                    // Do not retry, even on timeout or an ambiguous response.
                    try { drive.create(approved.plan) }
                    catch (_: Exception) {
                        return@categoryScope MediaMaintainResult(false,"创建结果未确认，请刷新目录核实；不会自动重试")
                    }
                    val verified = runCatching { drive.verify(rules.area,approved.plan) }.getOrDefault(false)
                    if (verified) MediaMaintainResult(true,"已创建并核实：" + approved.plan.target)
                    else MediaMaintainResult(false,"创建结果未核实，请刷新目录；不会自动重试")
                } finally { QuarkLibraryPublisher.releaseMove() }
            }
        } catch (error: Exception) {
            MediaMaintainResult(false,error.message ?: "分类创建插件、授权或扫描不可用")
        }
    }

    private val scrapeRequest = publication.copy(
        capability = UnifiedPluginCapability(ScrapePlanRules.CAPABILITY))

    private fun <T> scrapeScope(action: (ScrapePlanRules, List<ScrapeProviderIdentity>, () -> Boolean) -> T): T {
        val tickets = mutableListOf<HostInvocationTicket>()
        fun begin(request: HostCapabilityRequest) = dispatcher.begin(request).also { tickets.add(it) }
        try {
            val organizer = try { begin(scrapeRequest) }
                catch (e: HostDispatchException) {
                    throw IllegalArgumentException("请在官方目录安装、更新并启用支持独立刮削的 Media Organizer：" + e.message)
                }
            val rules = store.scrapeRules(requireNotNull(organizer.packageEvidence))
            begin(move.copy(capability = UnifiedPluginCapability("drive.folder.list"),
                hostPermissions = setOf(HostPermission.DRIVE_FOLDER_READ)))
            begin(move.copy(capability = UnifiedPluginCapability("drive.sidecar.write"),
                hostPermissions = setOf(HostPermission.DRIVE_SIDECAR_WRITE)))
            for (id in listOf("metadata.movie.detail","metadata.movie.images","metadata.movie.titles","metadata.image.download")) {
                begin(HostCapabilityRequest(UnifiedPluginCapability(id), "extensions:org.rexmee.tmdb",
                    setOf(HostPermission.METADATA_HOST_READ), true, 600_000L))
            }
            val identities = tickets.map { ScrapeProviderIdentity(it.providerKey,it.capability.id,
                it.version,it.publisherFingerprint,it.packageEvidence,it.epoch) }
            return action(rules, identities) { tickets.all(dispatcher::isCurrent) }
        } finally { tickets.forEach(dispatcher::cancel) }
    }

    fun previewScrape(ctx: Context, file: ScannedCloudItem, cookie: String?, agent: String?,
                      token: String?, cancelled: () -> Boolean): ScrapeResumePreview =
        scrapeScope { rules, identities, current ->
            LibraryResourcePolicy.guard(ctx,file.path)
            require(!token.isNullOrBlank()) { "请先在设置中配置 TMDB 凭据" }
            val area = QuarkDualLibraryScanner.scanPaths(file.area,
                setOf(MediaDirectoryRules.parentPath(file.path)),emptySet(),cookie,agent,
                { cancelled() || !current() },readFolder)
            val subject = rules.identify(area,file)
            val details = MetadataCapabilityHost.movieDetail(subject.tmdbId,token)
            require(details.id == subject.tmdbId) { "TMDB 返回的身份与审核目录不一致" }
            val gallery = try { MetadataCapabilityHost.movieImages(subject.tmdbId,token) }
                catch (_: Exception) { null }
            val choices = try { MetadataCapabilityHost.movieTitles(subject.tmdbId,
                details.originalTitle.ifBlank { subject.title }, token) } catch (_: Exception) { emptyList() }
            val item = MediaAutoItem(subject.movie,subject.title,subject.year,subject.tmdbId,null,
                details.originalTitle.ifBlank { subject.title },
                selectedLocale = if (subject.title.any { it in '一'..'鿿' }) "zh-CN" else "original",
                scrape = details, gallery = gallery)
            check(current() && !cancelled()) { "插件或授权已变化，请重新审核" }
            ScrapeResumePreview(rules.plan(subject,item,null,null),choices,rules,identities)
        }

    fun confirmScrape(review: ScrapeResumePreview, poster: String?, fanart: String?): ApprovedScrape =
        ApprovedScrape(review.rules.plan(review.plan.subject,review.item,poster,fanart),review.identities)

    fun executeScrape(ctx: Context, approved: ApprovedScrape, cookie: String?, agent: String?,
                      cancelled: () -> Boolean, progress: (String) -> Unit): MediaScrapeOutcome =
        try {
            scrapeScope { _, identities, current ->
                require(approved.identities == identities &&
                    approved.plan.packageHash == identities.first().hash) { "插件或授权已变化，请重新审核" }
                val subject = approved.plan.subject
                LibraryResourcePolicy.guard(ctx,subject.movie.path)
                val stopped = { cancelled() || !current() }
                MediaScrapeRecovery.execute(approved, {
                    QuarkDualLibraryScanner.scanPaths(subject.movie.area,setOf(subject.folder.path),
                        emptySet(),cookie,agent, { false },readFolder)
                }, MetadataCapabilityHost::downloadImage,
                    { area, folder, name, data, mime ->
                        QuarkScrapeAssetUploader.uploadApproved(ctx,area,folder,name,data,mime,cookie,agent,stopped)
                    }, { area, owner, old, url ->
                        QuarkSidecarReplacement.replaceApproved(ctx,area,owner,old,url,cookie,agent,stopped)
                    }, stopped, progress)
            }
        } catch (e: Exception) {
            MediaScrapeOutcome(stoppedReason = e.message ?: "插件不可用，请重新审核")
        }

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
                 conflicts: PublicationConflicts, folderPublication: Boolean = false, run: (WorkSession) -> T): T =
        workScope(listOf(file to approvedFolder),action,cookie,agent,cancelled,conflicts,folderPublication,run)

    fun <T> workItems(items: List<MediaAutoItem>, cookie: String?, agent: String?,
                      cancelled: () -> Boolean, conflicts: PublicationConflicts,
                      run: (WorkSession) -> T): T =
        workScope(items.map { it.source to requireNotNull(it.approvedNaming).folder },
            WorkTransfer.Action.ORGANIZE,cookie,agent,cancelled,conflicts,false,run)

    private fun <T> workScope(files: List<Pair<ScannedCloudItem,String?>>, action: WorkTransfer.Action,
        cookie: String?, agent: String?, cancelled: () -> Boolean, conflicts: PublicationConflicts,
        folderPublication: Boolean, run: (WorkSession) -> T): T =
        withMovieRules { rules, organizer, driver ->
            val policy = try { store.workPlanRules(rules.packageHash) } catch (e: Exception) {
                throw IllegalArgumentException("请更新 Media Organizer 至 1.9.0：" + e.message, e)
            }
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
                    readMovieScopes(files,action,cookie,agent,readFolder,policy,folderPublication) { false }
                }
                check(!cancelled())
                run(WorkSession(rules,policy,organizer.epoch,driver.epoch,cookie,agent,scan,conflicts,::authorize))
            } finally { tickets.values.filterNot { it == driver }.forEach { dispatcher.cancel(it) } }
        }

    /** Use only the signed organizer recipe and read-only metadata capability. */
    fun previewOrganize(ctx: Context, scan: () -> ScannedArea, selected: List<ScannedCloudItem>?,
                        token: String?, cancelled: () -> Boolean, progress: (String) -> Unit,
                        filenameAnalysis: (String) -> FilenameAnalysis?): MediaAutoPreview {
        val ticket = try { dispatcher.begin(publication) } catch (e: Exception) {
            throw IllegalArgumentException("Media Organizer 不可用，请检查官方目录中的安装、更新及启用状态：" + e.message)
        }
        try {
            val hash = requireNotNull(ticket.packageEvidence)
            val recipe = try { store.organizePreviewRules(hash) } catch (e: Exception) {
                throw IllegalArgumentException("Media Organizer 整理预览规则不可用，请从官方目录更新到 1.6.0：" + e.message)
            }
            val work = store.publicationRules(hash)
            store.workPlanRules(hash)
            require(work.workEnabled) { "Media Organizer 不支持整理" }
            val list = dispatcher.begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
            try {
                fun current() = dispatcher.isCurrent(ticket) && dispatcher.isCurrent(list)
                val search: ((MovieIdentity) -> List<DiscoveryTitle>)? =
                    if (token.isNullOrBlank()) null else { identity -> MetadataCapabilityHost.searchMovie(identity,token) }
                check(current() && !cancelled()) { "预览已停止" }
                val area = scan()
                val result = recipe.preview(area,selected,work::guardPath,filenameAnalysis,
                    { file,id ->
                        require(!token.isNullOrBlank()) { "补齐缺项需要 TMDB 凭据" }
                        identifiedPreview(ctx,area,file,id,token).items.single()
                    },search,{ cancelled() || !current() },progress)
                check(current()) { "Media Organizer 或夸克授权已变化，请重新审核" }
                return dispatcher.complete(ticket,result)
            } finally { dispatcher.cancel(list) }
        } finally { dispatcher.cancel(ticket) }
    }

    fun requirePreviewCurrent(hash: String) {
        val ticket = dispatcher.begin(publication)
        try {
            require(ticket.packageEvidence == hash) { "Media Organizer 已变化，请重新预览" }
            store.organizePreviewRules(hash)
            store.workPlanRules(hash)
            check(dispatcher.isCurrent(ticket)) { "Media Organizer 授权已变化" }
        } finally { dispatcher.cancel(ticket) }
    }

    /** Selected folder input is reduced by the signed organizer to explicit work
     * candidates, with the complete immediate inventory retained as evidence.
     */
    fun folderPublicationCandidates(folder: ScannedCloudItem, cookie: String?, agent: String?,
                                    cancelled: () -> Boolean,
                                    filenameAnalysis: (String) -> FilenameAnalysis?): List<FolderPublicationScope> =
        withMovieRules { rules, organizer, _ ->
            require(rules.workEnabled && folder.folder && folder.area == "Library")
            rules.guardPath(folder.path)
            val recipe = store.transferRecognitionRules(rules.packageHash)
            val discovery = try { store.folderPublicationRules(rules.packageHash) } catch (e: Exception) {
                throw IllegalArgumentException("请更新 Media Organizer 至 1.8.0：" + e.message, e)
            }
            store.workPlanRules(rules.packageHash)
            val list = dispatcher.begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
            try {
                fun current() = dispatcher.isCurrent(organizer) && dispatcher.isCurrent(list)
                check(current() && !cancelled()) { "预览已停止" }
                val result = discovery.discover(folder,recipe,{ descend ->
                    QuarkDualLibraryScanner.scanPaths("Library",setOf(folder.path),emptySet(),
                        cookie,agent,{ cancelled() || !current() },reader=readFolder,
                        descend=if (descend) setOf(folder.path) else emptySet(),
                        expectedDirectories=mapOf(folder.path to folder.fid))
                },{ cancelled() || !current() },filenameAnalysis)
                check(current() && !cancelled()) { "插件或授权已变化，请重新审核" }
                result
            } finally { dispatcher.cancel(list) }
        }

    /** Signed recognition only for an unknown-ID single-file publication/return. */
    fun previewTransferRecognition(scan: () -> ScannedArea, selected: ScannedCloudItem,
                                   action: WorkTransfer.Action, token: String?,
                                   cancelled: () -> Boolean, progress: (String) -> Unit,
                                   filenameAnalysis: (String) -> FilenameAnalysis?): MediaAutoPreview {
        require(!selected.folder && ((action == WorkTransfer.Action.PUBLISH && selected.area == "Library") ||
            (action == WorkTransfer.Action.RETURN && selected.area == "Media"))) { "流转识别仅适用于选中的单个文件" }
        val ticket = try { dispatcher.begin(publication) } catch (e: Exception) {
            throw IllegalArgumentException("Media Organizer 不可用，请检查官方目录中的安装、更新及启用状态：" + e.message)
        }
        try {
            val hash = requireNotNull(ticket.packageEvidence)
            val recipe = try { store.transferRecognitionRules(hash) } catch (e: Exception) {
                throw IllegalArgumentException("Media Organizer 流转影片识别规则不可用，请从官方目录更新到 1.7.0：" + e.message)
            }
            val work = store.publicationRules(hash)
            store.workPlanRules(hash)
            require(work.workEnabled) { "Media Organizer 不支持作品流转" }
            val list = dispatcher.begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
            try {
                fun current() = dispatcher.isCurrent(ticket) && dispatcher.isCurrent(list)
                val search: ((MovieIdentity) -> List<DiscoveryTitle>)? =
                    if (token.isNullOrBlank()) null else { identity -> MetadataCapabilityHost.searchMovie(identity,token) }
                check(current() && !cancelled()) { "预览已停止" }
                val area = scan()
                val result = recipe.preview(area,selected,action,{ work.effective(it); Unit },work::guardPath,
                    filenameAnalysis,search,{ cancelled() || !current() },progress)
                check(current()) { "Media Organizer 或夸克授权已变化，请重新审核" }
                return dispatcher.complete(ticket,result)
            } finally { dispatcher.cancel(list) }
        } finally { dispatcher.cancel(ticket) }
    }

    fun requireTransferRecognitionCurrent(hash: String) {
        val ticket = dispatcher.begin(publication)
        try {
            require(ticket.packageEvidence == hash) { "Media Organizer 已变化，请重新预览" }
            store.transferRecognitionRules(hash)
            store.workPlanRules(hash)
            check(dispatcher.isCurrent(ticket)) { "Media Organizer 授权已变化" }
        } finally { dispatcher.cancel(ticket) }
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
