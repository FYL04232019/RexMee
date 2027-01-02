package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal typealias PublicationConflicts =
    (List<OrganizeConflictTarget>, ScannedArea) -> List<OrganizeConflictStatus>?

internal val MediaSidecarKind.scraped: Boolean
    get() = this == MediaSidecarKind.POSTER || this == MediaSidecarKind.BACKDROP || this == MediaSidecarKind.NFO

internal data class ApprovedArtwork(val fid: String, val name: String, val url: String)

internal data class WorkApproval(val plan: WorkTransfer.Plan, val source: ScannedCloudItem,
    val action: Action, val item: MediaAutoItem?, val hash: String, val epoch: Long,
    val driverEpoch: Long, val identity: Int,
    val missingAssets: List<String> = emptyList(), val artwork: List<ApprovedArtwork> = emptyList(),
    val folderScope: FolderPublicationScope? = null,
    val versionNamings: Map<String,ScrapeReadyMovieName> = emptyMap(),
    val supplies: List<ScrapeStep> = emptyList(),
    val continueAfterDownloadFailure: Boolean = false,
    val verifiedWork: DiscoveryTitle? = null,
    val materialKinds: Map<String,String> = emptyMap()) {
    fun material(id: String): MediaSidecarKind? = when (materialKinds[id]) {
        "poster" -> MediaSidecarKind.POSTER
        "background" -> MediaSidecarKind.BACKDROP
        "nfo" -> MediaSidecarKind.NFO
        else -> item?.companions?.firstOrNull { it.source.fid == id }?.kind?.takeIf { it.scraped }
    }

    fun describe() = buildString {
        appendLine("最终位置：" + plan.finalPath)
        if (plan.review.destination == WorkBatchTransfer.PENDING_CATEGORY)
            appendLine("创建缺失分类目录：" + plan.before.path(WorkBatchTransfer.PENDING_CATEGORY) + "（本次仅一次）")
        for (step in plan.steps) {
            val title = when (step.kind) {
                Kind.CREATE -> "创建作品目录"
                Kind.MOVE -> "归入作品夹"
                Kind.RENAME -> "改名 " + plan.before.one(step.id).name + " →"
                Kind.SUPPLY -> "补齐"
                Kind.TRANSFER -> "整夹移动"
            }
            appendLine(title + " " + step.name)
        }
        if (plan.steps.isEmpty() && artwork.isEmpty()) appendLine("已到位，无需写入")
        for (asset in artwork) appendLine("已选同名图片替换：" + asset.name)
        for (slot in missingAssets) appendLine("待补全：" + slot)
        for (name in plan.review.names.values) appendLine("最终文件：" + name)
        val retained = plan.retained.filter { it.id != WorkBatchTransfer.PENDING_CATEGORY }
        if (retained.isNotEmpty()) appendLine("原位保留：" + retained.joinToString("、") { it.name })
    }
}

internal class WorkSession(val rules: MediaOrganizerRules, val business: WorkBusinessPolicy,
    private val assetRules: ScrapePlanRules, private val previewRules: OrganizePreviewRules, val epoch: Long,
    val driverEpoch: Long, val cookie: String?, val agent: String?,
    val read: () -> DualScanResult, val conflict: PublicationConflicts,
    val authorize: (String) -> Unit,
    private val checkKnown: (List<String>,Int) -> Unit = { _,_ -> }) {


    private val policy = business.work
    private val ownership = business.ownership
    init { require(policy.packageHash == rules.packageHash && assetRules.packageHash == rules.packageHash && previewRules.packageHash == rules.packageHash) { "作品计划规则身份不一致" } }

    var recognizedId: Int? = null
        private set

    private fun series(scan: DualScanResult, video: ScannedCloudItem, action: Action): WorkApproval {
        // This legacy whole-folder operation cannot represent a partial selection.
        require(policy.route(action).transfer == "always" && policy.destinationPath(action,series=true) != null) {
            "请从剧集审核入口按所选范围操作"
        }
        val state = scan.workInventory(policy)
        val season = state.one(video.parentFid)
        val show = state.one(season.parent)
        val match = business.directory.seriesIdentity.matchEntire(show.name)
            ?: error("无法核实剧集作品夹 ID，请核对季目录和作品名")
        require(show.id !in state.protectedRoots && season.id !in state.protectedRoots)
        val id = match.groupValues[2].toInt()
        require(id > 0 && ownership.ids(show.name) == setOf(id))
        val title = match.groupValues[1]
        val owned = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Int,Int>>()
        val route = policy.route(action)
        require(video.area == route.source)
        if (action == Action.RETURN) require(state.path(show.parent) ==
            policy.destinationPath(Action.PUBLISH,series=true))
        val target = requireNotNull(policy.destination(scan,action,series=true))
        require(target != show.parent)
        val final = state.path(target) + "/" + show.name
        rules.guardPath(state.path(show.id))
        rules.guardPath(final)
        require(state.children(target).none { it.name.equals(show.name,true) || it.name.contains("{tmdb-$id}",true) }) { "剧集目标同名冲突" }
        for (child in state.children(show.id)) {
            rules.guardPath(state.path(child.id))
            if (!child.directory) {
                require(child.name == business.directory.seriesNfo || ownership.artwork.matches(child.name)) {
                    "剧集夹含未确认内容，未移动"
                }
                continue
            }
            val number = business.directory.season(state.path(child.id)) ?: error("存在未确认的子目录")
            require(ownership.ids(child.name).all { it == id }) { "季目录作品 ID 冲突" }
            val files = state.children(child.id)
            val episodes = files.filter { !it.directory && business.directory.video(it.name) }
            require(episodes.isNotEmpty())
            for (episode in episodes) {
                val pair = requireNotNull(business.directory.episode(episode.name))
                require(ownership.ids(episode.name).all { it == id } && pair.first == number && seen.add(pair) &&
                    business.directory.seriesTitleSeparators.any { episode.name.startsWith(title + it) }) {
                    "剧集名称、季集或版本冲突"
                }
                owned.add(episode.id)
            }
            for (file in files) {
                rules.guardPath(state.path(file.id))
                if (file in episodes) continue
                require(!file.directory && (business.directory.subtitleExtension(file.name) != null ||
                    file.name.endsWith("." + business.directory.seriesNfo.substringAfterLast('.'),true) && episodes.any {
                    val prefix = it.name.substringBeforeLast('.') + "."
                    file.name.startsWith(prefix) && file.name.removePrefix(prefix)
                        .matches(business.directory.seriesCompanion)
                })) { "季目录含未确认内容，未移动" }
            }
        }
        require(video.fid in owned)
        val review = WorkTransfer.Review(action,video.fid,show.name,owned.associateWith { state.one(it).name },
            emptySet(),target,true)
        val plan = WorkTransfer.Plan(state,review,listOf(
            WorkTransfer.Step(Kind.TRANSFER,show.id,target,show.name)),emptySet(),final)
        return WorkApproval(plan,video,action,null,rules.packageHash,epoch,driverEpoch,id,
            verifiedWork=DiscoveryTitle(id,title,title,"",
                ownership.canonicalReview.matchEntire(show.name)?.groupValues?.get(2).orEmpty(),null,null,"tv"))
    }

    private val canonicalFolder get() = ownership.canonicalReview

    private fun identity(area: ScannedArea, video: ScannedCloudItem, folderName: String,
                 root: Boolean): Int? {
        require(rules.workEnabled && area.complete && video in area.entries)
        rules.guardPath(video.path)
        return ownership.resolveId(area,video,folderName,root)
    }

    private fun withCategory(scan: DualScanResult, action: Action, series: Boolean = false): DualScanResult {
        // A virtual approved category row; creation remains a reviewed step.
        val route = policy.route(action)
        if (!route.createTarget) return scan
        val path = requireNotNull(policy.destinationPath(action,series))
        require(path.substringBeforeLast('/') == "/" + scan.media.name)
        val step = QuarkMediaMaintainer.rootStep(scan.media,path) ?: return scan
        val root = requireNotNull(step.rootId)
        rules.guardPath(path)
        val virtual = ScannedCloudItem(scan.media.name,WorkBatchTransfer.PENDING_CATEGORY,root,
            path,path.substringAfterLast('/'),true,null)
        return scan.copy(media=scan.media.copy(entries=scan.media.entries+virtual))
    }

    fun review(video: ScannedCloudItem, action: Action, item: MediaAutoItem?,
               folderScope: FolderPublicationScope? = null): WorkApproval? {
        val scan = read()
        return reviewAt(withCategory(scan,action,business.directory.episode(video.name) != null),
            video,action,item,folderScope)
    }

    fun reviewBatch(items: List<MediaAutoItem>): List<WorkApproval> {
        require(items.isNotEmpty())
        val scan = withCategory(read(),Action.ORGANIZE)
        val approvals = items.map { requireNotNull(reviewAt(scan,it.source,Action.ORGANIZE,it)) }
        WorkBatchTransfer.preview(approvals.map { it.plan })
        return approvals
    }

    private fun reviewAt(scan: DualScanResult, video: ScannedCloudItem, action: Action,
                         item: MediaAutoItem?, folderScope: FolderPublicationScope? = null): WorkApproval? {
        require(rules.workEnabled) { "请更新 Media Organizer 至 1.3.0" }
        require(video.area == policy.route(action).source) { "流转方向不符" }
        val inventory = scan.workInventory(policy)
        val parent = inventory.one(video.parentFid)
        val area = if (video.area == "Library") scan.library else scan.media
        check(video in area.entries) { "所选正片已变化" }
        rules.guardPath(video.path)
        if (folderScope != null) {
            require(action == Action.PUBLISH && folderScope.hash == rules.packageHash &&
                folderScope.representative == video && folderScope.folder.fid == parent.id)
            folderScope.verify(area)
            rules.guardPath(folderScope.folder.path)
            require(folderScope.versions.all { business.directory.episode(it.name) == null })
        }
        if (business.directory.episode(video.name) != null) return series(scan,video,action)
        val sourceId = if (folderScope != null) folderScope.identity
            else identity(area,video,parent.name,parent.id in inventory.protectedRoots)
        if (item == null && sourceId != null) {
            val names = (folderScope?.versions ?: listOf(video)).map { it.name }
            val context = if (folderScope?.allVideos == true) folderScope.folder
                else ownership.searchParent(area,video)
            checkKnown(names + listOfNotNull(context?.name),sourceId)
        }
        recognizedId = sourceId
        val match = canonicalFolder.matchEntire(parent.name)
        val ready = match != null && parent.id !in inventory.protectedRoots &&
            ownership.movieVideoMatchesFolder(video.name,parent.name)
        // A matching prefix can still carry an unreviewed edition suffix.
        if (item == null && action == Action.ORGANIZE) return null
        val naming = item?.approvedNaming
        if (item == null && (!ready || folderScope?.versions?.size?.let { it > 1 } == true)) return null
        if (item != null) {
            require(item.source == video && naming != null && naming.metadataId == item.tmdbId &&
                naming.originalFilename == video.name)
            MediaScrapeNaming.requireCurrent(naming)
            if (action == Action.ORGANIZE || action == Action.RETURN || action == Action.PUBLISH) {
                require((action != Action.ORGANIZE || previewRules.eligible(video)) &&
                    QuarkDriveBrowser.validFolderId(video.fid) && QuarkDriveBrowser.validFolderId(video.parentFid) &&
                    ownership.canonicalReview.matchEntire(naming.folder)?.destructured?.let { (title,year,id) ->
                        title == item.title && year == item.year.toString() && id == item.tmdbId.toString()
                    } == true) { "审核身份与命名不一致" }
                item.candidate?.let {
                    require(it.id == item.tmdbId && it.year == item.year.toString() &&
                        MediaScrapeNaming.safeTitle(it.originalTitle.ifBlank { it.title }) ==
                        MediaScrapeNaming.safeTitle(item.originalTitle)) { "TMDB 审核身份已变化" }
                }
            }
        }
        val id = item?.tmdbId ?: requireNotNull(match).groupValues[3].toInt()
        require(sourceId == null || sourceId == id) { "源名称与作品 ID 冲突" }
        val publishingReview = item != null && business.automaticallySelected(action)
        if (item != null) assetRules.requireMetadata(action,item)
        val reviewedCompanions = folderScope == null && item != null && business.reviewedCompanions(action)
        val excluded = if (item != null && reviewedCompanions)
            business.companions.candidates(area,video,id.takeIf { publishingReview }).filter { it.selectable &&
                item.companions.none { picked -> picked.source == it.source } }.map { it.source.fid }.toSet()
        else emptySet()
        val missingAssets = mutableListOf<String>()
        val supplies = mutableListOf<ScrapeStep>()
        var needsMetadata = false
        fun supplyName(slot: String): String? {
            // An unidentified/form-only work can be reviewed for scope, never executed.
            if (item == null) {
                needsMetadata = true
                return assetRules.placeholderName(slot)
            }
            val step = assetRules.missingWorkStep(slot,item,action)
            if (step.action == ScrapeAction.UNAVAILABLE) {
                missingAssets.add(slot)
                return null
            }
            supplies.add(step)
            return requireNotNull(step.name)
        }
        val versionNamings = if (folderScope == null || item == null) emptyMap() else
            folderScope.versions.associate { version ->
                val proposal = if (version == video) requireNotNull(naming) else
                    MediaScrapeNaming.propose(version.name,item.title,item.year,id)
                require(proposal.folder == naming?.folder && proposal.metadataId == id)
                MediaScrapeNaming.requireCurrent(proposal)
                version.fid to proposal
            }
        val versionNames = if (folderScope == null) emptyMap() else if (item == null)
            mapOf(video.fid to video.name) else versionNamings.mapValues { it.value.filename }
        val initial = rules.movieWorkPlan(scan,video,action,id,naming?.folder ?: parent.name,
            naming?.filename ?: video.name,business,excluded,
            approvedCompanions = if (reviewedCompanions) item?.companions else null,
            supplyName = ::supplyName,
            folderScope=folderScope,versionNames=versionNames)
        // A mixed selected folder with its canonical name needs a reviewed staging
        // path, so resolve naming before offering the frozen plan.
        if (folderScope != null && item == null && initial.retained.isNotEmpty()) return null
        if (needsMetadata) return null
        val plan = initial
        val artwork = assetRules.approvedReplacements(action,item,plan.review.names)
        if (plan.steps.isNotEmpty() || artwork.isNotEmpty()) {
            val destination = if (plan.finalPath.startsWith("/" + scan.library.name + "/")) scan.library else scan.media
            val targets = plan.review.names.map { (fid,name) ->
                OrganizeConflictTarget(plan.finalPath + "/" + name,fid)
            } + plan.steps.filter { it.kind == Kind.SUPPLY }.map {
                OrganizeConflictTarget(plan.finalPath + "/" + it.name,video.fid)
            }
            val verdict = conflict(targets,destination)
            check(verdict != null && verdict.size == targets.size && verdict.all {
                it == OrganizeConflictStatus.AVAILABLE || it == OrganizeConflictStatus.SAME_FILE
            }) {
                "目标已占用或冲突检查未通过"
            }
        }
        return WorkApproval(plan,video,action,item,rules.packageHash,epoch,driverEpoch,id,
            missingAssets,artwork,folderScope,versionNamings,supplies.toList(),assetRules.continueAfterDownloadFailure(action),
            materialKinds=plan.review.names.mapNotNull { (fid,target) ->
                assetRules.materialKind(target,plan.review.names.getValue(video.fid))?.let { fid to it }
            }.toMap(),
            verifiedWork=if (item != null) null else requireNotNull(match).groupValues.let {
                DiscoveryTitle(id,it[1],it[1],"",it[2],null,null,"movie")
            })
    }

    fun execute(ctx: Context, approval: WorkApproval,
                progress: (ExecutionStage) -> Unit = {},
                cancelled: () -> Boolean): WorkTransfer.Result {
        require(approval.hash == rules.packageHash && approval.epoch == epoch && approval.driverEpoch == driverEpoch)
        approval.versionNamings.values.forEach(MediaScrapeNaming::requireCurrent)
        require(review(approval.source,approval.action,approval.item,approval.folderScope) == approval) { "审核后网盘或授权已变化" }
        val pending = approval.plan.before.rows.singleOrNull { it.id == WorkBatchTransfer.PENDING_CATEGORY }
        val total = approval.plan.steps.size + if (pending != null) 1 else 0
        var ordinal = 0
        var verified = 0
        if (pending != null) {
            val batch = WorkBatchTransfer.preview(listOf(approval.plan))
            val result = WorkBatchTransfer.execute(batch,{ drive(ctx,approval,cancelled) },cancelled,
                progress = { _,step,path,done ->
                    if (step != null) {
                        if (done) verified++ else ordinal++
                        progress(ExecutionStage(operation(step),ObjectPosition(1,1),verified,total+1,
                            OperationStep(ordinal,total,path)))
                    }
                })
            val item = result.items.singleOrNull()
            val category = if (result.categoryCreated) listOf(WorkTransfer.Step(Kind.CREATE,"",pending.parent,pending.name)) else emptyList()
            return WorkTransfer.Result(category + item?.verified.orEmpty(),result.issue,result.uncertain,item?.missing.orEmpty())
        }
        return WorkTransfer.execute(approval.plan,drive(ctx,approval,cancelled),true,
            telemetry = { step,path,done ->
                if (done) verified++ else ordinal++
                progress(ExecutionStage(operation(step),ObjectPosition(1,1),verified,total+1,
                    OperationStep(ordinal,total,path)))
            }, cancelled=cancelled)
    }

    private fun operation(step: WorkTransfer.Step?) = when (step?.kind) {
        Kind.CREATE -> if (step.id.isEmpty()) "创建分类目录中…" else "创建对象目录中…"
        Kind.RENAME -> "对象重命名中…"
        Kind.MOVE -> "文件移动中…"
        Kind.TRANSFER -> "整夹移动中…"
        Kind.SUPPLY -> "资料补全中…"
        null -> "核验中…"
    }

    private fun supplyStopped(cancelled: () -> Boolean): Boolean =
        cancelled() || runCatching { authorize("drive.sidecar.write") }.isFailure

    private fun drive(ctx: Context, approval: WorkApproval, cancelled: () -> Boolean): WorkTransfer.Drive =
        object: WorkTransfer.Drive {
            private var supplied: WorkTransfer.Entry? = null
            override fun read() = this@WorkSession.read.invoke().workInventory(policy).also { actual ->
                supplied?.let {
                    check(it in actual.rows) { "补齐文件的身份或大小已变化" }
                    supplied = null
                }
            }
            override fun authorize(step: WorkTransfer.Step) {
                val capability = when (step.kind) {
                    Kind.TRANSFER -> "drive.folder.move"
                    Kind.CREATE -> "drive.folder.create"
                    Kind.MOVE -> "drive.file.move"
                    Kind.RENAME -> if (approval.plan.before.one(step.id).directory) "drive.folder.rename" else "drive.file.rename"
                    Kind.SUPPLY -> "drive.sidecar.write"
                }
                this@WorkSession.authorize(capability)
            }
            override fun write(step: WorkTransfer.Step) {
                authorize(step)
                if (step.kind == Kind.SUPPLY) {
                    val scan = this@WorkSession.read.invoke()
                    val area = if (approval.source.area == "Library") scan.library else scan.media
                    val folder = area.entries.single { it.fid == step.parent && it.folder }
                    val video = area.entries.single { it.fid == approval.source.fid && it.parentFid == folder.fid }
                    val item = requireNotNull(approval.item).copy(source=video)
                    val instruction = approval.supplies.single { it.name == step.name }
                    val run = {
                        MediaScrapeExecution.runApproved(ctx,item,area,folder,video,instruction,
                            assetRules,cookie,agent) { supplyStopped(cancelled) }
                    }
                    val result = VerifiedDirectoryScope.run(business.directory) {
                        if (approval.action == Action.ORGANIZE)
                            ReviewedStagedSupply.run(folder,step.name,run) else run()
                    }
                    if (approval.continueAfterDownloadFailure && result.verifiedWrites == 0 &&
                        result.stoppedReason == null && result.missing.isNotEmpty())
                        throw WorkTransfer.MissingSupply(result.missing.joinToString("；"))
                    check(result.verifiedWrites == 1 && result.stoppedReason == null) {
                        result.stoppedReason ?: ("未能补齐 " + step.name)
                    }
                    val evidence = checkNotNull(result.verifiedUpload)
                    supplied = WorkTransfer.Entry(checkNotNull(evidence.verifiedFid),step.parent,step.name,
                        size=checkNotNull(evidence.verifiedSize))
                    return
                }
                val issue = QuarkLibraryPublisher.reserveMove(QuarkMoveGate.epoch,{ !cancelled() }) {
                    authorize(step)
                }
                check(issue == null) { issue?.message.orEmpty() }
                try {
                    check(!cancelled())
                    when (step.kind) {
                        Kind.TRANSFER,Kind.MOVE -> check(QuarkFileMove.moveAndWait(step.id,step.parent,cookie,agent).isEmpty())
                        Kind.CREATE -> QuarkMovieOrganizer.createOne(step.parent,step.name,cookie,agent)
                        Kind.RENAME -> QuarkMovieOrganizer.renameOne(step.id,step.name,cookie,agent)
                        Kind.SUPPLY -> error("资料步骤错误")
                    }
                } finally { QuarkLibraryPublisher.releaseMove() }
            }
        }
    /**
     * The initial approved inventory and exact steps are authoritative. Explicit
     * artwork selection remains the existing narrow wash operation, separate from
     * the signed work recipe (which never overwrites/deletes a file).
     */
    fun executeBatch(ctx: Context, approvals: List<WorkApproval>, cancelled: () -> Boolean,
                     progress: (ExecutionStage) -> Unit): MediaAutoOutcome {
        require(approvals.isNotEmpty())
        for (approval in approvals) {
            require(approval.action == Action.ORGANIZE && approval.hash == rules.packageHash &&
                approval.epoch == epoch && approval.driverEpoch == driverEpoch)
            MediaScrapeNaming.requireCurrent(requireNotNull(approval.item?.approvedNaming))
        }
        val batch = WorkBatchTransfer.preview(approvals.map { it.plan })
        val positions = workPositions(approvals.map { it.identity })
        val total = approvals.sumOf { it.plan.steps.size + it.artwork.size } +
            if (batch.before.rows.any { it.id == WorkBatchTransfer.PENDING_CATEGORY }) 1 else 0
        var ordinal = 0
        var verifiedCount = 0
        fun report(index: Int, message: String, path: String?) {
            progress(ExecutionStage(message,positions[index],verifiedCount,total.takeIf { it > 0 }?.plus(1),
                path?.let { OperationStep(ordinal,total,it) }))
        }
        val replaced = mutableMapOf<Int,MutableList<String>>()
        val execution = WorkBatchTransfer.execute(batch,
            { index -> drive(ctx,approvals[index],cancelled) },cancelled,
            preflight = { index ->
                if (approvals[index].artwork.isNotEmpty()) {
                    authorize("drive.sidecar.write")
                    authorize("drive.file.rename")
                }
            }, progress = { index, step, path, verified ->
                if (step != null) { if (verified) verifiedCount++ else ordinal++ }
                report(index,operation(step),path)
            }, after = { index, inventory ->
                var expected = inventory
                val approval = approvals[index]
                for (asset in approval.artwork) {
                    if (cancelled()) throw WorkBatchTransfer.AfterFailure("已取消",false)
                    authorize("drive.sidecar.write")
                    authorize("drive.file.rename")
                    val scan = read()
                    if (scan.workInventory(policy) != expected)
                        throw WorkBatchTransfer.AfterFailure("作品目录已变化，未开始替换",false)
                    val owner = scan.media.entries.single { it.fid == approval.source.fid }
                    val original = scan.media.entries.single { it.fid == asset.fid &&
                        it.parentFid == owner.parentFid && it.name == asset.name }
                    rules.guardPath(original.path)
                    check(owner.path == approval.plan.finalPath + "/" +
                        approval.plan.review.names.getValue(owner.fid))
                    ordinal++
                    report(index,"资料替换中…",original.path)
                    val result = VerifiedDirectoryScope.run(business.directory) {
                        QuarkSidecarReplacement.replaceApproved(ctx,scan.media,owner,original,asset.url,cookie,agent) { supplyStopped(cancelled) }
                    }
                    val actual = read().workInventory(policy)
                    val prior = expected.one(asset.fid)
                    val added = (actual.rows - expected.rows).singleOrNull()
                    check(result.verified && added != null && added.id != prior.id &&
                        added.id == result.verifiedFid && added.size != null && added.size == result.verifiedSize &&
                        added.id !in expected.rows.map { it.id } && !added.directory &&
                        added.parent == prior.parent && added.name == prior.name &&
                        actual == expected.copy(rows=expected.rows-prior+added)) {
                        "同名图片替换结果未核实：" + result.message
                    }
                    expected = actual
                    verifiedCount++
                    report(index,"资料替换中…",original.path)
                    replaced.getOrPut(index) { mutableListOf() }.add(asset.name)
                }
                expected
            })
        val lines = mutableListOf<String>()
        if (execution.categoryCreated) lines.add("分类目录：已创建并核实 " + batch.before.path(WorkBatchTransfer.PENDING_CATEGORY))
        for ((index,result) in execution.items.withIndex()) {
            val ap = approvals[index]
            val item = requireNotNull(ap.item)
            lines.add("《" + item.title + "》（" + item.year + "）")
            val placed = result.issue == null && !result.uncertain
            lines.add(if (!placed) "正片：未完成" else if (result.verified.none { it.kind != Kind.SUPPLY })
                "正片：原本已整理好" else "正片：已整理并完成云端核验")
            if (placed) lines.add("最终位置：" + ap.plan.finalPath)
            for ((fid,name) in ap.plan.review.names) {
                if (fid == ap.source.fid || !placed) continue
                val changed = result.verified.any { it.id == fid || it.kind == Kind.TRANSFER }
                lines.add("配套 " + name + "：" + if (changed) "已整理并核验" else "原本已就绪")
            }
            for (step in result.verified) if (step.kind == Kind.SUPPLY)
                lines.add(step.name + "：已补全")
            for (name in replaced[index].orEmpty()) lines.add(name + "：已替换")
            for (slot in ap.missingAssets) lines.add(slot + "：缺失（待补全）")
            for (missing in result.missing) lines.add("图片：下载失败（" + missing + "）")
            result.issue?.let { lines.add("当前处理未完成：" + it) }
        }
        val finished = execution.completed
        return MediaAutoOutcome(finished,
            execution.items.take(finished).withIndex().count {
                it.value.verified.isEmpty() && replaced[it.index].isNullOrEmpty()
            },
            execution.items.sumOf { it.verified.size } + replaced.values.sumOf { it.size } + if (execution.categoryCreated) 1 else 0,
            execution.issue != null,execution.issue ?: "整理完成",lines,uncertain=execution.uncertain,
            organizeCompletion=OrganizeCompletion.from(approvals,execution,replaced))
    }
}
