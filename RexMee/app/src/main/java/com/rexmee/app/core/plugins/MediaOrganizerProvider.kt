package com.rexmee.app.core.plugins

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.*
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.QuarkDrivePage
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.extensions.MediaOrganizerRules
import com.rexmee.app.storage.ExtensionPackageStore

internal class MediaOrganizerProvider(
    private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher,
    private val readFolder: (String, Int, String?, String?) -> QuarkDrivePage,
    private val profile: () -> FilenameIdentity = MediaFilenameCapabilities(store,dispatcher)::identityProfile,
    private val credential: () -> String = { error("请先配置 TMDB 凭据") },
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
            currentBusiness(organizer)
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
            val external = profile().externalIds(subject.movie.name)
            val details = MetadataCapabilityHost.movieDetail(subject.tmdbId,token)
            require(external.isEmpty() || external == setOf(details.imdbId)) { "TMDB 与 IMDb 身份冲突" }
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
                      cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit): MediaScrapeOutcome =
        try {
            scrapeScope { rules, identities, current ->
                require(approved.identities == identities &&
                    approved.plan.packageHash == identities.first().hash) { "插件或授权已变化，请重新审核" }
                val subject = approved.plan.subject
                LibraryResourcePolicy.guard(ctx,subject.movie.path)
                val uploadSpec = if (approved.plan.steps.any {
                    it.action in setOf(ScrapeAction.DOWNLOAD, ScrapeAction.GENERATE, ScrapeAction.REPLACE)
                }) DriveUploadHost.requireSpec() else null
                val stopped = { cancelled() || !current() ||
                    (uploadSpec != null && DriveUploadHost.currentSpec() != uploadSpec) }
                VerifiedDirectoryScope.run(rules.directory) { MediaScrapeRecovery.execute(approved, {
                    QuarkDualLibraryScanner.scanPaths(subject.movie.area,setOf(subject.folder.path),
                        emptySet(),cookie,agent, { false },readFolder)
                }, { url ->
                    check(!stopped() && uploadSpec != null) { "插件或授权已变化，未下载" }
                    MetadataCapabilityHost.downloadImage(url)
                },
                    { area, folder, name, data, mime ->
                        QuarkScrapeAssetUploader.uploadApproved(ctx,area,folder,name,data,mime,cookie,agent,stopped)
                    }, { area, owner, old, url ->
                        QuarkSidecarReplacement.replaceApproved(ctx,area,owner,old,url,cookie,agent,stopped)
                    }, stopped, progress) }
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

    private fun currentBusiness(ticket: HostInvocationTicket): WorkBusinessPolicy {
        require(com.rexmee.app.storage.PluginVersionPolicy.compare(ticket.version, "1.16.0") >= 0) {
            "Media Organizer ${ticket.version} 不兼容，请从官方目录更新至 1.16.0"
        }
        return store.workBusinessRules(requireNotNull(ticket.packageEvidence))
    }

    data class DirectoryPresentation(val videos: Set<String>, val states: Map<String,String>,
        val audit: MediaInventoryReport?, val reason: String? = null) {
        companion object {
            fun from(snapshot: DualScanResult, directory: DirectoryPolicy): DirectoryPresentation {
                val audit = MediaInventoryAuditor(directory).audit(snapshot.media)
                val problems = if (audit.complete) audit.findings.map { it.path }.toSet() else emptySet()
                val items = snapshot.library.entries + snapshot.media.entries
                val videos = items.filter { !it.folder && directory.video(it.name) }.map { it.fid }.toSet()
                val states = snapshot.media.entries.filterNot { it.folder }.associate { item ->
                    val parent = MediaDirectoryRules.parentPath(item.path)
                    item.fid to when {
                        item.fid !in videos -> "其他文件"
                        item.path in problems -> "待核对"
                        directory.movieWorkFolder(parent) && directory.movieVideoMatchesFolder(item.name,parent.substringAfterLast('/')) -> "目录规范"
                        else -> "待整理／待确认"
                    }
                }
                return DirectoryPresentation(videos,states,audit)
            }
        }
    }

    fun directoryPresentation(snapshot: DualScanResult): DirectoryPresentation = try {
        businessQuery { DirectoryPresentation.from(snapshot,it.directory) }
    } catch (e: Exception) { DirectoryPresentation(emptySet(),emptyMap(),null,e.message ?: "Media Organizer 不可用") }

    fun videoNames(names: Collection<String>): Set<String> =
        businessQuery { business -> names.filter(business.directory::video).toSet() }

    private fun <T> businessQuery(operation: (WorkBusinessPolicy) -> T): T {
        val ticket = try { dispatcher.begin(publication) } catch (e: HostDispatchException) {
            throw IllegalArgumentException("Media Organizer 不可用：" + e.message,e)
        }
        try {
            val business = currentBusiness(ticket)
            val result = operation(business)
            check(dispatcher.isCurrent(ticket)) { "Media Organizer 授权已变化，请重新审核" }
            return dispatcher.complete(ticket,result)
        } finally { dispatcher.cancel(ticket) }
    }

    fun companionCandidates(area: ScannedArea, video: ScannedCloudItem, publishingId: Int? = null) =
        businessQuery { it.companions.candidates(area,video,publishingId) }

    fun companionTargetName(videoFilename: String, candidate: MediaSidecarCandidate) =
        businessQuery { it.companions.targetName(videoFilename,candidate) }

    fun selectedCompanions(area: ScannedArea, item: MediaAutoItem, action: WorkTransfer.Action,
                           picked: Set<String>): List<MediaCompanionSelection> =
        businessQuery { business ->
            val name = requireNotNull(item.approvedNaming)
            business.companions.candidates(area,item.source,item.tmdbId.takeIf { business.automaticallySelected(action) })
                .filter { it.selectable && (if (business.automaticallySelected(action)) it.suggested else it.source.fid in picked) }
                .map { MediaCompanionSelection(it.source,business.companions.targetName(name.filename,it),it.kind) }
        }

    /** Provisional conflict targets from the signed destination, never reconstructed by UI.
     * Actual approval still requires the complete work scope and exact plugin plan. */
    fun preflightTargets(items: List<MediaAutoItem>, action: WorkTransfer.Action):
        Map<String,List<OrganizeConflictTarget>> = businessQuery { business ->
        val destination = requireNotNull(business.work.destinationPath(action))
        items.associate { item ->
            val naming = requireNotNull(item.approvedNaming)
            val folder = "$destination/${naming.folder}"
            item.source.fid to (listOf(OrganizeConflictTarget("$folder/${naming.filename}",item.source.fid)) +
                item.companions.map { OrganizeConflictTarget("$folder/${it.targetName}",it.source.fid) })
        }
    }

    fun unavailableReason(): String? {
        val organizer = dispatcher.state(requireNotNull(publication.providerKey), publication.capability)
        if (!organizer.declared)
            return "请在官方插件目录安装并启用 Media Organizer。"
        if (!organizer.enabled)
            return "Media Organizer 未启用。请在插件管理中启用后重新上架。"
        if (!organizer.callable)
            return "Media Organizer 无法通过身份校验。请在官方插件目录检查该插件。"

        try { businessQuery { Unit } } catch (e: Exception) { return e.message ?: "Media Organizer 业务规则不可用" }
        val driver = dispatcher.state(requireNotNull(move.providerKey), move.capability)
        if (!driver.declared)
            return "请在官方插件目录安装或更新夸克网盘插件至 1.5.0，再重新上架。"
        if (!driver.enabled)
            return "夸克网盘插件未启用。请在插件管理中启用后重新上架。"
        return null
    }

    private fun <T> withMovieRules(action: (MediaOrganizerRules, WorkBusinessPolicy, HostInvocationTicket,
        HostInvocationTicket) -> T): T {
        val organizer = dispatcher.begin(publication)
        try {
            val business = currentBusiness(organizer)
            val rules = store.publicationRules(requireNotNull(organizer.packageEvidence))
            require(move.providerKey == "drives:" + rules.driveProvider)
            val driver = dispatcher.begin(move)
            try {
                val result = action(rules, business, organizer, driver)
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
        withMovieRules { rules, business, organizer, driver ->
            val assetRules = store.scrapeRules(rules.packageHash)
            val previewRules = store.organizePreviewRules(rules.packageHash)
            val permissions = mapOf("drive.folder.move" to HostPermission.DRIVE_FOLDER_MOVE,
                "drive.folder.rename" to HostPermission.DRIVE_FOLDER_RENAME,
                "drive.folder.create" to HostPermission.DRIVE_FOLDER_CREATE,
                "drive.sidecar.write" to HostPermission.DRIVE_SIDECAR_WRITE,
                "drive.file.rename" to HostPermission.DRIVE_FILE_RENAME,
                "drive.folder.list" to HostPermission.DRIVE_FOLDER_READ)
            val tickets = mutableMapOf("drive.file.move" to driver)
            var uploadSpec: DrivePluginSpec? = null
            fun authorize(key: String) {
                if (key == "drive.sidecar.write") {
                    val active = DriveUploadHost.requireSpec()
                    check(uploadSpec == null || active == uploadSpec) { "网盘插件已变化，请重新审核" }
                    uploadSpec = active
                }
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
                    readMovieScopes(files,action,cookie,agent,readFolder,business,folderPublication) { false }
                }
                check(!cancelled())
                run(WorkSession(rules,business,assetRules,previewRules,organizer.epoch,driver.epoch,cookie,agent,scan,conflicts,::authorize) { names,id ->
                    val parser = profile()
                    val external = names.flatMap(parser::externalIds).toSet()
                    business.ownership.recognition.resolve(setOf(id),external) {
                        check(!cancelled() && dispatcher.isCurrent(organizer))
                        MetadataCapabilityHost.findMovie(it,credential())
                    }
                })
            } finally { tickets.values.filterNot { it == driver }.forEach { dispatcher.cancel(it) } }
        }

    /** Use only the signed organizer recipe and read-only metadata capability. */
    fun previewOrganize(ctx: Context, scan: () -> ScannedArea, selected: List<ScannedCloudItem>?,
                        token: String?, cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit,
                        filenameAnalysis: (String) -> FilenameAnalysis?): MediaAutoPreview {
        val ticket = try { dispatcher.begin(publication) } catch (e: Exception) {
            throw IllegalArgumentException("Media Organizer 不可用，请检查官方目录中的安装、更新及启用状态：" + e.message)
        }
        try {
            val hash = requireNotNull(ticket.packageEvidence)
            val business = currentBusiness(ticket)
            val recipe = store.organizePreviewRules(hash)
            val work = store.publicationRules(hash)
            require(work.workEnabled) { "Media Organizer 不支持整理" }
            val list = dispatcher.begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
            try {
                fun current() = dispatcher.isCurrent(ticket) && dispatcher.isCurrent(list)
                val search: ((MovieIdentity) -> List<DiscoveryTitle>)? =
                    if (token.isNullOrBlank()) null else { identity -> MetadataCapabilityHost.searchMovie(identity,token) }
                check(current() && !cancelled()) { "预览已停止" }
                val epoch = QuarkMoveGate.epoch
                val area = scan()
                check(!QuarkMoveGate.active && QuarkMoveGate.epoch == epoch) { "扫描期间网盘已变化，请重新扫描" }
                val hierarchy = HierarchySession(store,dispatcher,ctx,{ cancelled() || !current() },token,readFolder)
                    .use { it.discover(area,selected?.distinct(),business) }
                val details = mutableMapOf<Int,TmdbMovieMetadata>()
                val result = if (hierarchy != null)
                    MediaAutoPreview(emptyList(),emptyList(),0,false,organizePreviewHash=hash,hierarchy=hierarchy)
                else {
                    // Indexed selections are classified by HierarchySession first.
                    // If its signed providers are unavailable, it returns its
                    // explicit upgrade notice; never dispatch a movie fallback.
                    profile()
                    val preview = recipe.preview(area,selected?.distinct(),work::guardPath,filenameAnalysis,
                        { file,id ->
                            require(!token.isNullOrBlank()) { "补齐缺项需要 TMDB 凭据" }
                            identifiedPreview(ctx,area,file,id,token,business.ownership,details).items.single()
                        },search,{ cancelled() || !current() },progress,requests=MovieRequests(search) {
                            check(current() && !cancelled())
                            MetadataCapabilityHost.findMovie(it,requireNotNull(token))
                        })
                    if (preview.reviews.isEmpty()) preview else {
                        val manual = store.transferRecognitionRules(hash).manual
                        preview.copy(reviews=preview.reviews.map { it.copy(manualPolicy=manual) })
                    }
                }
                check(current()) { "Media Organizer 或夸克授权已变化，请重新审核" }
                return dispatcher.complete(ticket,result)
            } finally { dispatcher.cancel(list) }
        } finally { dispatcher.cancel(ticket) }
    }

    /** Classify the entire selection before dispatching any single-work movie review. */
    fun previewHierarchy(ctx: Context, selected: List<ScannedCloudItem>, action: WorkTransfer.Action,
                         token: String?, cookie: String?, agent: String?, cancelled: () -> Boolean): HierarchyReview? =
        businessQuery { business ->
            val source = business.work.route(action).source
            require(selected.isNotEmpty() && selected.all { it.area == source })
            val folders = selected.filter { it.folder }.associate { it.path to it.fid }
            val ticket = dispatcher.begin(move.copy(capability=UnifiedPluginCapability("drive.folder.list"),
                hostPermissions=setOf(HostPermission.DRIVE_FOLDER_READ)))
            try {
                val stopped = { cancelled() || !dispatcher.isCurrent(ticket) }
                fun scan(descend: Set<String>) = QuarkDualLibraryScanner.scanPaths(source,
                    selected.map { if (it.folder) it.path else MediaDirectoryRules.parentPath(it.path) }.toSet(),
                    emptySet(),cookie,agent,stopped,readFolder,descend=descend,
                    expectedDirectories=folders,strictParents=true).also {
                        require(it.complete && !stopped()) { it.message }
                    }
                HierarchySession(store,dispatcher,ctx,stopped,token,readFolder).use { session ->
                    val area = scan(folders.keys)
                    session.discover(area,selected.distinct(),business,action)
                }.also { check(!stopped()) }
            } finally { dispatcher.cancel(ticket) }
        }

    fun hierarchyCandidates(ctx: Context, review: HierarchyReview, source: IndexedSource,
                            input: String?, token: String?, cancelled: () -> Boolean): List<CatalogOption> =
        HierarchySession(store,dispatcher,ctx,cancelled,token,readFolder).use {
            it.candidates(review,source,input)
        }

    fun manualSearchPolicy() = businessQuery { store.transferRecognitionRules(it.packageHash).manual }

    fun hierarchyPlan(ctx: Context, review: HierarchyReview, choices: Map<String,Int>, token: String?,
        cookie: String?, agent: String?, cancelled: () -> Boolean): HierarchyPlan =
        HierarchySession(store,dispatcher,ctx,cancelled,token,readFolder).use { it.plan(review,choices,cookie,agent) }

    fun executeHierarchy(ctx: Context, approval: HierarchyApproval, confirmed: Boolean, cookie: String?,
        agent: String?, cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit): MediaAutoOutcome {
        if (!confirmed || cancelled()) return MediaAutoOutcome(0,0,0,true,"已取消")
        return HierarchySession(store,dispatcher,ctx,cancelled,null,readFolder).use {
            it.execute(approval,cookie,agent,progress)
        }
    }

    fun requirePreviewCurrent(hash: String) {
        val ticket = dispatcher.begin(publication)
        try {
            require(ticket.packageEvidence == hash) { "Media Organizer 已变化，请重新预览" }
            currentBusiness(ticket)
            store.organizePreviewRules(hash)
            check(dispatcher.isCurrent(ticket)) { "Media Organizer 授权已变化" }
        } finally { dispatcher.cancel(ticket) }
    }

    /** Selected folder input is reduced by the signed organizer to explicit work
     * candidates, with the complete immediate inventory retained as evidence.
     */
    fun folderPublicationCandidates(folder: ScannedCloudItem, cookie: String?, agent: String?,
                                    cancelled: () -> Boolean,
                                    filenameAnalysis: (String) -> FilenameAnalysis?): List<FolderPublicationScope> =
        withMovieRules { rules, _, organizer, _ ->
            require(rules.workEnabled && folder.folder && folder.area == "Library")
            rules.guardPath(folder.path)
            val discovery = store.folderPublicationRules(rules.packageHash)
            val recipe = store.transferRecognitionRules(rules.packageHash)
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
                                   cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit,
                                   filenameAnalysis: (String) -> FilenameAnalysis?): MediaAutoPreview {
        require(!selected.folder && ((action == WorkTransfer.Action.PUBLISH && selected.area == "Library") ||
            (action == WorkTransfer.Action.RETURN && selected.area == "Media"))) { "流转识别仅适用于选中的单个文件" }
        val ticket = try { dispatcher.begin(publication) } catch (e: Exception) {
            throw IllegalArgumentException("Media Organizer 不可用，请检查官方目录中的安装、更新及启用状态：" + e.message)
        }
        try {
            val hash = requireNotNull(ticket.packageEvidence)
            val business = currentBusiness(ticket)
            val recipe = store.transferRecognitionRules(hash)
            profile()
            val work = store.publicationRules(hash)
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
                    filenameAnalysis,search,{ cancelled() || !current() },progress,MovieRequests(search) {
                        check(current() && !cancelled())
                        MetadataCapabilityHost.findMovie(it,requireNotNull(token))
                    }) { file,id ->
                        identifiedPreview(null,area,file,id,requireNotNull(token),business.ownership).items.single()
                    }
                check(current()) { "Media Organizer 或夸克授权已变化，请重新审核" }
                return dispatcher.complete(ticket,result)
            } finally { dispatcher.cancel(list) }
        } finally { dispatcher.cancel(ticket) }
    }

    fun requireTransferRecognitionCurrent(hash: String) {
        val ticket = dispatcher.begin(publication)
        try {
            require(ticket.packageEvidence == hash) { "Media Organizer 已变化，请重新预览" }
            currentBusiness(ticket)
            store.transferRecognitionRules(hash)
            check(dispatcher.isCurrent(ticket)) { "Media Organizer 授权已变化" }
        } finally { dispatcher.cancel(ticket) }
    }

    fun identifiedMovie(ctx: Context, area: ScannedArea, source: ScannedCloudItem, id: Int, token: String?) =
        withMovieRules { rules, business, _, _ ->
            require(rules.workEnabled && area.complete && source in area.entries)
            rules.guardPath(source.path)
            require(!token.isNullOrBlank()) { "补齐缺项需要 TMDB 凭据" }
            identifiedPreview(ctx,area,source,id,token,business.ownership)
        }


}


internal fun identifiedPreview(ctx: Context?, area: ScannedArea, source: ScannedCloudItem,
                               id: Int, token: String, ownership: MovieOwnership,
                               cache: MutableMap<Int,TmdbMovieMetadata> = mutableMapOf()): MediaAutoPreview {
    val details = cache.getOrPut(id) { MetadataCapabilityHost.movieDetail(id,token) }
    require(details.id == id && details.year in 1900..2099)
    val original = details.originalTitle.ifBlank { details.title }
    val existing = ownership.existingTitle(area,source,id,details.year)
    val title = MediaScrapeNaming.safeTitle(existing ?: original)
    val locale = if (existing != null) "zh-CN" else "original"
    return MediaAutoPreview(listOf(MediaAutoItem(source,title,details.year,id,null,original,
        selectedLocale=locale, scrape=details)),emptyList(),1,false)
}
