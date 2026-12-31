package com.rexmee.app.core.plugins

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.*
import com.rexmee.app.storage.DefaultMovieTitle
import com.rexmee.app.storage.ExtensionPackageStore

/** Tickets are short-lived. Review keeps exact provider identities, never a credential
 * or a live permission. Each subsequent operation must reacquire the entire set. */
internal class HierarchySession(private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher, private val ctx: Context,
    private val cancelled: () -> Boolean, private val token: String?,
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage) : AutoCloseable {
    private val tickets = mutableListOf<HostInvocationTicket>()
    private val language = DefaultMovieTitle(ctx).key()
    private val epoch = QuarkMoveGate.epoch
    private fun authorized() = dispatcher.areCurrent(tickets)
    private fun current() = !cancelled() && authorized()
    private fun identities() = tickets.map { ScrapeProviderIdentity(it.providerKey,it.capability.id,
        it.version,it.publisherFingerprint,it.packageEvidence,it.epoch) }
    private fun begin(provider: String, capability: String, permission: HostPermission) =
        dispatcher.begin(HostCapabilityRequest(UnifiedPluginCapability(capability),provider,
            setOf(permission),true,600_000L)).also { tickets.add(it) }
    private fun drive(capability: String, permission: HostPermission) = begin("drives:quark",capability,permission)
    private fun extension(id: String, cap: String, permission: HostPermission) =
        begin("extensions:$id",cap,permission)
    private fun rules(ticket: HostInvocationTicket, entry: String, operation: String? = "hierarchy") =
        store.operationData(ticket.providerKey.substringAfter(':'),ticket.capability.id,entry,
            requireNotNull(ticket.packageEvidence),operation)
    private val index by lazy {
        val ticket = extension("org.rexmee.media-intelligence",MovieNamingRuleEngine.PLAN,HostPermission.LOCAL_FILENAME_RULES)
        require(com.rexmee.app.storage.PluginVersionPolicy.compare(ticket.version,"1.16.0") >= 0) { "请更新 Media Intelligence 至 1.16.0" }
        HierarchyIndex(rules(ticket,"planMovieName"),rules(ticket,"planMovieName",null))
    }
    private val organizer by lazy { extension(MediaOrganizerRules.PLUGIN_ID,MediaOrganizerRules.CAPABILITY,
        HostPermission.LOCAL_ORGANIZE_RULES) }
    private val business by lazy { store.workBusinessRules(requireNotNull(organizer.packageEvidence)) }
    private val conflicts by lazy { extension(OrganizeConflictRules.PLUGIN_ID,OrganizeConflictRules.CAPABILITY,
        HostPermission.LOCAL_ORGANIZE_RULES) }
    private var action = WorkTransfer.Action.ORGANIZE
    private var withWorks = false
    private fun workRecipe(): BatchWorkRecipe {
        val hash = business.packageHash
        val provider = "org.rexmee.media-intelligence"
        val parse = extension(provider,ExtensionMediaEngine.PARSE,HostPermission.LOCAL_FILENAME_RULES)
        require(parse.packageEvidence == tickets.first { it.capability.id == MovieNamingRuleEngine.PLAN }.packageEvidence)
        require(extension(MediaOrganizerRules.PLUGIN_ID,ScrapePlanRules.CAPABILITY,
            HostPermission.LOCAL_ORGANIZE_RULES).packageEvidence == hash)
        for (id in listOf(MetadataCapabilityIds.SEARCH,MetadataCapabilityIds.DETAIL,MetadataCapabilityIds.TITLES,MetadataCapabilityIds.IMAGES))
            extension(MetadataPluginPolicy.PLUGIN_ID,id.id,HostPermission.METADATA_HOST_READ)
        fun credential(): String {
            check(current())
            return requireNotNull(token?.takeIf { it.isNotBlank() }) { "请配置 TMDB 凭据" }
        }
        return BatchWorkRecipe(business,store.scrapeRules(hash),store.organizePreviewRules(hash),
            store.transferRecognitionRules(hash),
            { check(current()); store.runMediaCapability(provider,ExtensionMediaEngine.PARSE,it) },
            { MetadataCapabilityHost.searchMovie(it,credential()) },
            { MetadataCapabilityHost.movieDetail(it,credential()) },
            { id,title -> MetadataCapabilityHost.movieTitles(id,title,credential()) },
            { file,title,year,id -> store.runMovieNaming(provider,file,title,year,id).also {
                check(current() && it.packageHash == parse.packageEvidence)
            } }, { id -> MetadataCapabilityHost.movieImages(id,credential()) }, MovieRequests({ MetadataCapabilityHost.searchMovie(it,credential()) }) {
                MetadataCapabilityHost.findMovie(it,credential())
            })
    }
    private val recipe by lazy {
        val names = index
        require(com.rexmee.app.storage.PluginVersionPolicy.compare(organizer.version,"1.18.0") >= 0) { "请更新 Media Organizer 至 1.18.0" }
        val body = rules(organizer,MediaOrganizerRules.ENTRY)
        val work = store.publicationRules(requireNotNull(organizer.packageEvidence))
        require(work.workEnabled && work.driveProvider == "quark")
        val catalog = extension(MetadataPluginPolicy.PLUGIN_ID,MetadataCapabilityIds.CATALOG.id,
            HostPermission.METADATA_HOST_READ)
        require(com.rexmee.app.storage.PluginVersionPolicy.compare(catalog.version,"1.7.0") >= 0) { "请更新 TMDB 至 1.7.0" }
        require(store.metadataSnapshot().packageHash == catalog.packageEvidence)
        val service = HierarchyCatalog(rules(catalog,"discover"),language) { route ->
            check(current())
            require(!token.isNullOrBlank()) { "请配置 TMDB 凭据" }
            DiscoveryCatalog.readRelative(route,token).also { check(current()) }
        }
        extension(MetadataPluginPolicy.PLUGIN_ID,MetadataCapabilityIds.IMAGE_DOWNLOAD.id,HostPermission.METADATA_HOST_READ)
        conflicts
        drive("drive.folder.list",HostPermission.DRIVE_FOLDER_READ)
        if (business.work.route(action).members) {
            if (business.work.route(action).transfer != "never" && business.work.route(action).folder == "reviewed") {
                drive("drive.folder.move",HostPermission.DRIVE_FOLDER_MOVE)
                drive("drive.folder.rename",HostPermission.DRIVE_FOLDER_RENAME)
            }
            drive("drive.folder.create",HostPermission.DRIVE_FOLDER_CREATE)
            drive("drive.file.move",HostPermission.DRIVE_FILE_MOVE)
            drive("drive.file.rename",HostPermission.DRIVE_FILE_RENAME)
        }
        drive("drive.sidecar.write",HostPermission.DRIVE_SIDECAR_WRITE)
        HierarchyRecipe(body,business,names,service,if (withWorks) workRecipe() else null,work::guardPath)
    }
    private fun claims(item: ScannedCloudItem, existing: WorkBusinessPolicy): Boolean {
        if (item.path.startsWith(existing.directory.seriesRoot + "/")) return true
        val classifier = runCatching { index }.getOrNull()
        return classifier?.claims(item) ?: (existing.directory.filenameEpisode(item.name) ||
            existing.directory.episode(item.name) != null ||
            existing.directory.season(if (item.folder) item.path else item.path.substringBeforeLast('/')) != null)
    }

    fun discover(area: ScannedArea, selected: List<ScannedCloudItem>?, existing: WorkBusinessPolicy,
                 requested: WorkTransfer.Action = WorkTransfer.Action.ORGANIZE): HierarchyReview? {
        action = requested
        val files = MediaAutoOrganize.selectedVideoFiles(area,selected,existing.ownership::video)
        val indexed = files.filter { claims(it,existing) }
        withWorks = files.size > indexed.size
        return try {
            val active = recipe
            require(existing.packageHash == business.packageHash)
            active.discover(area,selected,language,identities(),epoch,action,::current).also {
                check(current() && epoch == QuarkMoveGate.epoch && !QuarkMoveGate.active)
            }
        } catch (e: Exception) {
            check(!cancelled()) { "已取消" }
            HierarchyReview(area,emptyList(),files.ifEmpty { selected.orEmpty() }.map { it.path +
                " · 请从官方目录更新并启用 Media Intelligence、Media Organizer、TMDB 及依赖：" + e.message },
                files.map { it.fid }.toSet(),false,language,emptyList(),epoch,action)
        }
    }
    private fun requireReview(review: HierarchyReview) {
        action = review.action
        withWorks = review.identities.any { it.capability == ExtensionMediaEngine.PARSE }
        recipe
        require(current() && review.identities == identities() && review.language == language &&
            epoch == review.epoch && !QuarkMoveGate.active) { "插件、片名语言或网盘已变化，请重新审核" }
    }
    fun candidates(review: HierarchyReview, source: IndexedSource, input: String?): List<CatalogOption> {
        requireReview(review)
        require(review.rows.any { it.source == source })
        val query = if (input == null) MovieIdentity(source.query,0) else
            requireNotNull(store.transferRecognitionRules(business.packageHash).manual.query(input)) { "请输入有效片名" }
        return recipe.candidates(source,query).also { requireReview(review) }
    }

    private fun read(area: String, paths: Set<String>, cookie: String?, agent: String?, settling: Boolean = false) =
        QuarkDualLibraryScanner.scanPaths(area,emptySet(),paths,cookie,agent,{ if (settling) !authorized() else !current() },reader,strictParents=true)
            .also { require(it.complete) { it.message } }

    // The target area supplies the root for directory creation and uploads. Entries keep
    // their actual area and parent FIDs. The other root is pinned by the source review.
    private fun inventory(review: HierarchyReview, paths: Set<String>, cookie: String?, agent: String?, settling: Boolean = false): ScannedArea {
        val source = review.before.name
        val target = review.destination?.removePrefix("/")?.substringBefore('/') ?: source
        val local = paths.filter { it == "/$source" || it.startsWith("/$source/") }.toSet()
        val before = read(source,local,cookie,agent,settling)
        require(before.rootFid == review.before.rootFid) { "来源根目录已变化" }
        if (target == source) {
            require(local.size == paths.size) { "当前队列含非来源根目录的路径" }
            return before
        }
        val after = read(target,paths - local,cookie,agent,settling)
        require(after.rootFid != before.rootFid && (before.entries + after.entries).none {
            it.fid == before.rootFid || it.fid == after.rootFid
        }) { "跨库目录身份冲突" }
        return after.copy(entries=before.entries + after.entries,listedPaths=before.listedPaths + after.listedPaths)
    }

    fun unresolvedSeasons(review: HierarchyReview, choices: Map<String,Int>): List<UnresolvedSeason> {
        requireReview(review)
        return recipe.unresolvedSeasons(review,choices,::current).also { requireReview(review) }
    }

    fun plan(review: HierarchyReview, choices: Map<String,Int>, cookie: String?, agent: String?): HierarchyPlan {
        requireReview(review)
        return recipe.freeze(review,choices,::current,{ inventory(review,it,cookie,agent) }) { targets,area ->
            store.runOrganizeConflictCheck(targets,area,requireNotNull(conflicts.packageEvidence))
        }.also { requireReview(review) }
    }
    fun execute(approval: HierarchyApproval, cookie: String?, agent: String?, progress: (ExecutionStage) -> Unit): MediaAutoOutcome {
        val review = approval.plan.review
        requireReview(review)
        val mutation by lazy { DriveMutationHost.session(::authorized) }
        val spec = if (approval.steps.any { it.asset != null }) DriveUploadHost.requireSpec() else null
        var expected = epoch
        val adapter = object : HierarchyDrive {
            override fun read(paths: Set<String>) = inventory(review,paths,cookie,agent)
            override fun settle(paths: Set<String>): ScannedArea {
                check(authorized() && expected == QuarkMoveGate.epoch) { "插件授权或网盘已变化" }
                return inventory(review,paths,cookie,agent,settling=true).also {
                    check(authorized() && expected == QuarkMoveGate.epoch)
                }
            }
            override fun image(url: String): ByteArray {
                check(spec != null && DriveUploadHost.currentSpec() == spec && current())
                return MetadataCapabilityHost.downloadImage(url)
            }
            override fun mutate(step: HierarchyStep, parent: String) {
                val issue = QuarkLibraryPublisher.reserveMove(expected,::current) { LibraryResourcePolicy.guard(ctx,step.target) }
                check(issue == null) { issue?.message.orEmpty() }
                try {
                    check(current()) { "已取消" }
                    val task = when (step.kind) {
                        WorkTransfer.Kind.CREATE -> mutation.create(parent,step.name,cookie,agent)
                        WorkTransfer.Kind.RENAME -> mutation.rename(requireNotNull(step.sourceId),step.name,cookie,agent)
                        WorkTransfer.Kind.MOVE, WorkTransfer.Kind.TRANSFER -> mutation.move(requireNotNull(step.sourceId),parent,cookie,agent)
                        else -> error("未授权操作")
                    }
                    mutation.observe(DrivePollPurpose.MOVE,task,cookie,agent)
                } finally { QuarkLibraryPublisher.releaseMove() }
                expected++
            }
            override fun upload(area: ScannedArea, folder: ScannedCloudItem, step: HierarchyStep, bytes: ByteArray): String {
                check(spec != null && DriveUploadHost.currentSpec() == spec && current())
                val stopped = { !current() || expected != QuarkMoveGate.epoch || spec != DriveUploadHost.currentSpec() }
                val result = if (step.asset?.replace != null)
                    QuarkSidecarReplacement.replacePlanned(ctx,area,approval,step,bytes,cookie,agent,stopped)
                else {
                    val uploadArea = if (step.finalTarget != null && area.name != folder.area) {
                        require(folder.area == review.before.name)
                        area.copy(name=folder.area,rootFid=review.before.rootFid,
                            entries=area.entries.filter { it.area == folder.area },
                            listedPaths=area.listedPaths.filter { it == "/${folder.area}" || it.startsWith("/${folder.area}/") }.toSet())
                    } else area
                    QuarkScrapeAssetUploader.uploadPlanned(ctx,uploadArea,folder,approval,step,bytes,cookie,agent,stopped)
                }
                check(result.verified) { result.message }
                expected++
                return requireNotNull(result.verifiedFid)
            }
        }
        return VerifiedDirectoryScope.run(business.directory) {
            HierarchyExecution.execute(approval,true,adapter,{ current() && expected == QuarkMoveGate.epoch },progress)
                .let { if (cancelled() && it.stopped && !it.uncertain) it.copy(message="已取消") else it }
        }
    }
    override fun close() = tickets.forEach(dispatcher::cancel)
}
