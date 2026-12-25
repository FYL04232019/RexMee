package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal data class ApprovedArtwork(val fid: String, val name: String, val url: String)

internal data class WorkApproval(val plan: WorkTransfer.Plan, val source: ScannedCloudItem,
    val action: Action, val item: MediaAutoItem?, val hash: String, val epoch: Long,
    val driverEpoch: Long, val identity: Int,
    val missingAssets: List<String> = emptyList(), val artwork: List<ApprovedArtwork> = emptyList(),
    val folderScope: FolderPublicationScope? = null,
    val versionNamings: Map<String,ScrapeReadyMovieName> = emptyMap()) {
    fun describe() = buildString {
        appendLine("最终位置：" + plan.finalPath)
        if (plan.review.destination == WorkBatchTransfer.PENDING_MOVIES)
            appendLine("创建缺失分类目录：" + plan.before.path(WorkBatchTransfer.PENDING_MOVIES) + "（本次仅一次）")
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
        val retained = plan.retained.filter { it.id != WorkBatchTransfer.PENDING_MOVIES }
        if (retained.isNotEmpty()) appendLine("原位保留：" + retained.joinToString("、") { it.name })
    }
}

internal class WorkSession(val rules: MediaOrganizerRules, val policy: WorkPlanPolicy, val epoch: Long,
    val driverEpoch: Long, val cookie: String?, val agent: String?,
    val read: () -> DualScanResult, val conflict: PublicationConflicts,
    val authorize: (String) -> Unit) {


    init { require(policy.packageHash == rules.packageHash) { "作品计划规则身份不一致" } }

    var recognizedId: Int? = null
        private set

    private fun series(scan: DualScanResult, video: ScannedCloudItem, action: Action): WorkApproval {
        require(policy.destinationPath(action,series=true) != null) { "当前剧集仅支持规范季目录整夹上架和下架" }
        val state = scan.workInventory(policy)
        val season = state.one(video.parentFid)
        val show = state.one(season.parent)
        val match = Regex("""^(.+) \(\d{4}\) \{tmdb-(\d+)\}$""").matchEntire(show.name)
            ?: error("无法核实剧集作品夹 ID，请核对季目录和作品名")
        require(show.id !in state.protectedRoots && season.id !in state.protectedRoots)
        val id = match.groupValues[2].toInt()
        require(id > 0 && MovieOwnership.ids(show.name) == setOf(id))
        val title = match.groupValues[1]
        val owned = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Int,Int>>()
        val route = policy.route(action)
        require(video.area == route.source)
        if (action == Action.RETURN) require(state.path(show.parent) ==
            policy.destinationPath(Action.PUBLISH,series=true))
        val target = requireNotNull(policy.destination(scan,action,series=true))
        require(route.transfer == "always" || route.transfer == "different" && target != show.parent)
        val final = state.path(target) + "/" + show.name
        rules.guardPath(state.path(show.id))
        rules.guardPath(final)
        require(state.children(target).none { it.name.equals(show.name,true) || it.name.contains("{tmdb-$id}",true) }) { "剧集目标同名冲突" }
        for (child in state.children(show.id)) {
            rules.guardPath(state.path(child.id))
            if (!child.directory) {
                require(child.name == "tvshow.nfo" || MovieOwnership.artwork.matches(child.name)) {
                    "剧集夹含未确认内容，未移动"
                }
                continue
            }
            val number = MediaDirectoryRules.season(state.path(child.id)) ?: error("存在未确认的子目录")
            require(MovieOwnership.ids(child.name).all { it == id }) { "季目录作品 ID 冲突" }
            val files = state.children(child.id)
            val episodes = files.filter { !it.directory && MediaDirectoryRules.video(it.name) }
            require(episodes.isNotEmpty())
            for (episode in episodes) {
                val pair = requireNotNull(MediaDirectoryRules.episode(episode.name))
                require(MovieOwnership.ids(episode.name).all { it == id } && pair.first == number && seen.add(pair) &&
                    (episode.name.startsWith("$title ") || episode.name.startsWith("$title."))) {
                    "剧集名称、季集或版本冲突"
                }
                owned.add(episode.id)
            }
            for (file in files) {
                rules.guardPath(state.path(file.id))
                if (file in episodes) continue
                require(!file.directory && episodes.any {
                    val prefix = it.name.substringBeforeLast('.') + "."
                    file.name.startsWith(prefix) && file.name.removePrefix(prefix)
                        .matches(Regex("""(?i)(?:[a-z0-9_-]+\.)*(srt|ass|ssa|vtt|nfo)"""))
                }) { "季目录含未确认内容，未移动" }
            }
        }
        require(video.fid in owned)
        val review = WorkTransfer.Review(action,video.fid,show.name,owned.associateWith { state.one(it).name },
            emptySet(),target,true)
        val plan = WorkTransfer.Plan(state,review,listOf(
            WorkTransfer.Step(Kind.TRANSFER,show.id,target,show.name)),emptySet(),final)
        return WorkApproval(plan,video,action,null,rules.packageHash,epoch,driverEpoch,id)
    }

    private val canonicalFolder = Regex("""^(.+) \(((?:19|20)\d{2})\) \{tmdb-(\d+)\}$""")

    private fun identity(area: ScannedArea, video: ScannedCloudItem, folderName: String,
                 root: Boolean): Int? {
        require(rules.workEnabled && area.complete && video in area.entries)
        rules.guardPath(video.path)
        val siblings = area.entries.filter { it.parentFid == video.parentFid && !it.folder }
        val hints = MovieOwnership.ids(video.name).toMutableSet()
        if (!root && siblings.count { MediaDirectoryRules.video(it.name) } == 1)
            hints.addAll(MovieOwnership.ids(folderName))
        require(hints.size <= 1) { "源文件与作品夹身份不一致" }
        require(hints.all { it > 0 }) { "无效作品 ID" }
        return hints.singleOrNull()
    }

    private fun withOrganizeCategory(scan: DualScanResult): DualScanResult {
        // A virtual approved category row; creation remains a reviewed step.
        val route = policy.route(Action.ORGANIZE)
        if (!route.createTarget) return scan
        val path = requireNotNull(route.movieTarget)
        require(path.substringBeforeLast('/') == "/" + scan.media.name)
        val step = QuarkMediaMaintainer.rootStep(scan.media,path) ?: return scan
        val root = requireNotNull(step.rootId)
        rules.guardPath(path)
        val virtual = ScannedCloudItem(scan.media.name,WorkBatchTransfer.PENDING_MOVIES,root,
            path,path.substringAfterLast('/'),true,null)
        return scan.copy(media=scan.media.copy(entries=scan.media.entries+virtual))
    }

    fun review(video: ScannedCloudItem, action: Action, item: MediaAutoItem?,
               folderScope: FolderPublicationScope? = null): WorkApproval? {
        val scan = read()
        return reviewAt(if (action == Action.ORGANIZE && item != null) withOrganizeCategory(scan) else scan,
            video,action,item,folderScope)
    }

    fun reviewBatch(items: List<MediaAutoItem>): List<WorkApproval> {
        require(items.isNotEmpty())
        val scan = withOrganizeCategory(read())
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
            require(folderScope.versions.all { MediaDirectoryRules.episode(it.name) == null })
        }
        if (MediaDirectoryRules.episode(video.name) != null) return series(scan,video,action)
        val sourceId = if (folderScope != null) folderScope.identity
            else identity(area,video,parent.name,parent.id in inventory.protectedRoots)
        recognizedId = sourceId
        val match = canonicalFolder.matchEntire(parent.name)
        val ready = match != null && parent.id !in inventory.protectedRoots &&
            MediaDirectoryRules.movieVideoMatchesFolder(video.name,parent.name)
        // A matching prefix can still carry an unreviewed edition suffix.
        if (item == null && action == Action.ORGANIZE) return null
        val naming = item?.approvedNaming
        if (item == null && (!ready || folderScope?.versions?.size?.let { it > 1 } == true)) return null
        if (item != null) {
            require(item.source == video && naming != null && naming.metadataId == item.tmdbId &&
                naming.originalFilename == video.name)
            MediaScrapeNaming.requireCurrent(naming)
            if (action == Action.ORGANIZE || action == Action.RETURN || action == Action.PUBLISH) {
                require((action != Action.ORGANIZE || MediaAutoOrganize.eligibleFile(video)) &&
                    QuarkDriveBrowser.validFolderId(video.fid) && QuarkDriveBrowser.validFolderId(video.parentFid) &&
                    naming.folder == "${item.title} (${item.year}) {tmdb-${item.tmdbId}}") { "审核身份与命名不一致" }
                item.candidate?.let {
                    require(it.id == item.tmdbId && it.year == item.year.toString() &&
                        MediaScrapeNaming.safeTitle(it.originalTitle.ifBlank { it.title }) ==
                        MediaScrapeNaming.safeTitle(item.originalTitle)) { "TMDB 审核身份已变化" }
                }
            }
        }
        val id = item?.tmdbId ?: requireNotNull(match).groupValues[3].toInt()
        require(sourceId == null || sourceId == id) { "源名称与作品 ID 冲突" }
        val publishingReview = item != null && action == Action.PUBLISH
        if (publishingReview) require(item?.scrape?.id == id) { "未取得匹配的 TMDB 资料，请检查配置后重试" }
        val reviewedCompanions = folderScope == null && item != null && (action == Action.ORGANIZE || action == Action.RETURN || publishingReview)
        val excluded = if (item != null && reviewedCompanions)
            MediaSidecarPlanner.candidates(area,video,id.takeIf { publishingReview }).filter { it.selectable &&
                item.companions.none { picked -> picked.source == it.source } }.map { it.source.fid }.toSet()
        else emptySet()
        val missingAssets = mutableListOf<String>()
        val organizerReview = action == Action.ORGANIZE && item != null
        fun selectedImage(base: String): String? {
            val picked = if (base == "poster") item?.selectedPosterUrl else item?.selectedBackdropUrl
            val choices = if (base == "poster") item?.gallery?.posters else item?.gallery?.backdrops
            if (picked != null) require(choices.orEmpty().any { it.originalUrl == picked }) { "图片选择已失效" }
            return picked
        }
        fun supplyName(slot: String): String? {
            val details = item?.scrape?.takeIf { it.id == id }
            val url = if (slot == "movie.nfo") null else selectedImage(slot) ?:
                if (slot == "poster") details?.posterUrl else details?.backdropUrl
            val ext = url?.substringAfterLast('.')?.lowercase()?.let { if (it == "jpeg") "jpg" else it }
            if (details == null || (slot != "movie.nfo" && ext !in setOf("jpg","png","webp"))) {
                missingAssets.add(slot)
                return null
            }
            return if (slot == "movie.nfo") slot else "$slot.$ext"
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
            naming?.filename ?: video.name,policy,excluded,
            approvedCompanions = if (reviewedCompanions) item?.companions else null,
            supplyName = if (organizerReview) ::supplyName else null,
            folderScope=folderScope,versionNames=versionNames)
        // A mixed selected folder with its canonical name needs a reviewed staging
        // path, so resolve naming before offering the frozen plan.
        if (folderScope != null && item == null && initial.retained.isNotEmpty()) return null
        val plan = if (organizerReview) initial else initial.copy(steps = initial.steps.map { step ->
            if (step.kind != Kind.SUPPLY || step.name == "movie.nfo") step
            else {
                val url = if (action == Action.RETURN || publishingReview) {
                    val slot = if (step.name.startsWith("poster")) "poster" else "fanart"
                    selectedImage(slot) ?: if (slot == "poster") item?.scrape?.posterUrl else item?.scrape?.backdropUrl
                } else if (step.name.startsWith("poster")) item?.selectedPosterUrl ?: item?.scrape?.posterUrl
                    else item?.selectedBackdropUrl ?: item?.scrape?.backdropUrl
                val ext = url?.substringAfterLast('.')?.lowercase()?.let { if (it=="jpeg") "jpg" else it } ?: "jpg"
                require(ext in setOf("jpg","png","webp"))
                step.copy(name = step.name.substringBeforeLast('.') + "." + ext)
            }
        })
        if (publishingReview) for (slot in listOf("poster","fanart")) {
            if (selectedImage(slot) != null) require(plan.review.names.values.none {
                MovieOwnership.artwork.matches(it) && it.substringBefore('.').equals(slot,true)
            }) { "已选图片与保留素材冲突，上架不会替换已有图片" }
        }
        val artwork = if (!organizerReview) emptyList() else listOf("poster","fanart").mapNotNull { slot ->
            val url = selectedImage(slot) ?: return@mapNotNull null
            if (item?.scrape?.id != id) return@mapNotNull null
            val asset = plan.review.names.entries.singleOrNull {
                MovieOwnership.artwork.matches(it.value) && it.value.substringBefore('.').equals(slot,true)
            } ?: return@mapNotNull null
            ApprovedArtwork(asset.key,asset.value,url)
        }
        if (plan.steps.any { it.kind == Kind.SUPPLY } && item == null) return null
        if (plan.steps.isNotEmpty() || artwork.isNotEmpty()) {
            val destination = if (action == Action.RETURN) scan.library else scan.media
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
        if (!organizerReview && plan.steps.any { it.kind == Kind.SUPPLY }) {
            val approvedItem = requireNotNull(item)
            val info = requireNotNull(approvedItem.scrape) { "缺少刮削资料，未写入" }
            require(info.id == id)
            for (step in plan.steps.filter { it.kind == Kind.SUPPLY }) {
                if (step.name == "movie.nfo") continue
                val url = if (step.name.startsWith("poster")) approvedItem.selectedPosterUrl ?: info.posterUrl
                    else approvedItem.selectedBackdropUrl ?: info.backdropUrl
                require(!url.isNullOrBlank()) { "图片来源缺失，未开始移动" }
            }
        }
        return WorkApproval(plan,video,action,item,rules.packageHash,epoch,driverEpoch,id,missingAssets,artwork,folderScope,versionNamings)
    }

    fun execute(ctx: Context, approval: WorkApproval, cancelled: () -> Boolean): WorkTransfer.Result {
        require(approval.hash == rules.packageHash && approval.epoch == epoch && approval.driverEpoch == driverEpoch)
        approval.versionNamings.values.forEach(MediaScrapeNaming::requireCurrent)
        require(review(approval.source,approval.action,approval.item,approval.folderScope) == approval) { "审核后网盘或授权已变化" }
        return WorkTransfer.execute(approval.plan,drive(ctx,approval,cancelled),true,cancelled=cancelled)
    }

    private fun drive(ctx: Context, approval: WorkApproval, cancelled: () -> Boolean): WorkTransfer.Drive =
        object: WorkTransfer.Drive {
            override fun read() = this@WorkSession.read.invoke().workInventory(policy)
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
                    val result = if (approval.action == Action.ORGANIZE)
                        ReviewedStagedSupply.run(folder,step.name) {
                            MediaScrapeExecution.complete(ctx,item,cookie,agent,null,cancelled,{},folder.path,
                                onlyMissing = step.name)
                        }
                    else MediaScrapeExecution.complete(ctx,item,cookie,agent,null,cancelled,{},folder.path,
                        onlyMissing = step.name)
                    if (approval.action == Action.ORGANIZE && result.verifiedWrites == 0 &&
                        result.stoppedReason == null && result.missing.isNotEmpty())
                        throw WorkTransfer.MissingSupply(result.missing.joinToString("；"))
                    check(result.verifiedWrites == 1 && result.stoppedReason == null) { "未能补齐 " + step.name }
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
                     progress: (MediaAutoObjectProgress) -> Unit,
                     message: (String) -> Unit): MediaAutoOutcome {
        require(approvals.isNotEmpty())
        for (approval in approvals) {
            require(approval.action == Action.ORGANIZE && approval.hash == rules.packageHash &&
                approval.epoch == epoch && approval.driverEpoch == driverEpoch)
            MediaScrapeNaming.requireCurrent(requireNotNull(approval.item?.approvedNaming))
        }
        val batch = WorkBatchTransfer.preview(approvals.map { it.plan })
        val counts = IntArray(approvals.size)
        val replaced = mutableMapOf<Int,MutableList<String>>()
        val execution = WorkBatchTransfer.execute(batch,
            { index -> drive(ctx,approvals[index],cancelled) },cancelled,
            preflight = { index ->
                if (approvals[index].artwork.isNotEmpty()) {
                    authorize("drive.sidecar.write")
                    authorize("drive.file.rename")
                }
            }, progress = { index, step, verified ->
                if (verified) counts[index]++
                val operation = when (step?.kind) {
                    Kind.CREATE -> if (step.id.isEmpty()) "mkdir_root" else "mkdir_work"
                    Kind.RENAME -> "rename"
                    Kind.MOVE,Kind.TRANSFER -> "move"
                    Kind.SUPPLY -> "supply"
                    null -> null
                }
                progress(MediaAutoObjectProgress(index+1,approvals.size,operation,counts[index],
                    approvals[index].plan.steps.size + approvals[index].artwork.size +
                        if (index == 0 && batch.before.rows.any { it.id == WorkBatchTransfer.PENDING_MOVIES }) 1 else 0))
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
                    message("替换已选图片：" + asset.name)
                    val result = QuarkSidecarReplacement.replace(ctx,scan.media,owner,original,asset.url,
                        cookie,agent,cancelled)
                    val actual = read().workInventory(policy)
                    val prior = expected.one(asset.fid)
                    val added = (actual.rows - expected.rows).singleOrNull()
                    check(result.verified && added != null && added.id != prior.id &&
                        added.id !in expected.rows.map { it.id } && !added.directory &&
                        added.parent == prior.parent && added.name == prior.name &&
                        actual == expected.copy(rows=expected.rows-prior+added)) {
                        "同名图片替换结果未核实：" + result.message
                    }
                    expected = actual
                    replaced.getOrPut(index) { mutableListOf() }.add(asset.name)
                }
                expected
            })
        val lines = mutableListOf<String>()
        if (execution.categoryCreated) lines.add("分类目录：已创建并核实 " + batch.before.path(WorkBatchTransfer.PENDING_MOVIES))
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
