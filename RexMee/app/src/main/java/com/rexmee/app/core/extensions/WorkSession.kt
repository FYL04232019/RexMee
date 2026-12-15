package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal data class WorkApproval(val plan: WorkTransfer.Plan, val source: ScannedCloudItem,
    val action: Action, val item: MediaAutoItem?, val hash: String, val epoch: Long,
    val driverEpoch: Long, val identity: Int, val files: Map<String,Int>) {
    fun describe() = buildString {
        appendLine("最终位置：" + plan.finalPath)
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
        if (plan.steps.isEmpty()) appendLine("已到位，无需写入")
        if (plan.retained.isNotEmpty()) appendLine("原位保留：" + plan.retained.joinToString("、") { it.name })
    }
}

internal class WorkSession(val rules: MediaOrganizerRules, val epoch: Long,
    val driverEpoch: Long, val cookie: String?, val agent: String?,
    val read: () -> DualScanResult, val conflict: PublicationConflicts,
    val authorize: (String) -> Unit) {


    var recognizedId: Int? = null
        private set

    private fun series(scan: DualScanResult, video: ScannedCloudItem, action: Action): WorkApproval {
        require(action == Action.PUBLISH || action == Action.RETURN) { "当前剧集仅支持规范季目录整夹上架和下架" }
        val state = scan.workInventory()
        val season = state.one(video.parentFid)
        val show = state.one(season.parent)
        val match = Regex("""^(.+) \(\d{4}\) \{tmdb-(\d+)\}$""").matchEntire(show.name)
            ?: error("无法核实剧集作品夹 ID，请核对季目录和作品名")
        require(show.id !in state.protectedRoots && season.id !in state.protectedRoots)
        val id = match.groupValues[2].toInt()
        require(id > 0)
        val title = match.groupValues[1]
        val owned = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Int,Int>>()
        val target = if (action == Action.PUBLISH) {
            require(video.area == "Library")
            MediaDirectoryRules.collectionRoots(scan.media,MediaCollectionType.SERIES).single().fid
        } else {
            require(video.area == "Media" && state.path(show.parent) == MediaDirectoryRules.SHOWS)
            requireNotNull(scan.library.rootFid)
        }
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
                if (child.name == "tvshow.nfo") {
                    authorize("drive.nfo.read")
                    val area = if (video.area == "Media") scan.media else scan.library
                    val nfo = area.entries.single { it.fid == child.id }
                    require(SourceNfo.tmdb(QuarkNfoReader.read(nfo,cookie,agent),false) == id)
                }
                continue
            }
            val number = MediaDirectoryRules.season(state.path(child.id)) ?: error("存在未确认的子目录")
            val files = state.children(child.id)
            val episodes = files.filter { !it.directory && MediaDirectoryRules.video(it.name) }
            require(episodes.isNotEmpty())
            for (episode in episodes) {
                val pair = requireNotNull(MediaDirectoryRules.episode(episode.name))
                require(pair.first == number && seen.add(pair) &&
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
        return WorkApproval(plan,video,action,null,rules.packageHash,epoch,driverEpoch,id,emptyMap())
    }

    private val canonicalFolder = Regex("""^(.+) \(((?:19|20)\d{2})\) \{tmdb-(\d+)\}$""")

    fun sourceIdentity(area: ScannedArea, video: ScannedCloudItem): Int? {
        val parent = area.entries.singleOrNull { it.folder && it.fid == video.parentFid }
        val root = video.parentFid == area.rootFid || parent == null ||
            (parent.parentFid == area.rootFid && parent.name.lowercase() in workCategoryNames)
        return identity(area,video,parent?.name.orEmpty(),root).first
    }

    private fun identity(area: ScannedArea, video: ScannedCloudItem, folderName: String,
                 root: Boolean): Pair<Int?, Map<String,Int>> {
        require(rules.workEnabled && area.complete && video in area.entries)
        rules.guardPath(video.path)
        val siblings = area.entries.filter { it.parentFid == video.parentFid && !it.folder }
        val nfos = siblings.filter { it.name.equals("movie.nfo",true) ||
            it.name.equals(video.name.substringBeforeLast('.') + ".nfo",true) }
        val ids = mutableMapOf<String,Int>()
        if (siblings.count { MediaDirectoryRules.video(it.name) } == 1 &&
            !root) {
            for (file in nfos) {
                rules.guardPath(file.path)
                authorize("drive.nfo.read")
                val id = SourceNfo.tmdb(QuarkNfoReader.read(file,cookie,agent),true)
                if (id != null) ids[file.fid] = id
            }
        }
        val match = canonicalFolder.matchEntire(folderName)
        val hints = ids.values.toMutableSet()
        if (match != null && !root &&
            siblings.count { MediaDirectoryRules.video(it.name) } == 1)
            hints.add(match.groupValues[3].toInt())
        Regex("""\{tmdb-(\d+)\}""").findAll(video.name).forEach { hints.add(it.groupValues[1].toInt()) }
        require(hints.size <= 1) { "源文件与作品夹身份不一致" }
        require(hints.all { it > 0 }) { "无效作品 ID" }
        return hints.singleOrNull() to ids
    }

    fun review(video: ScannedCloudItem, action: Action, item: MediaAutoItem?): WorkApproval? {
        require(rules.workEnabled) { "请更新 Media Organizer 至 1.2.0" }
        val scan = read()
        val inventory = scan.workInventory()
        val parent = inventory.one(video.parentFid)
        val area = if (video.area == "Library") scan.library else scan.media
        check(video in area.entries) { "所选正片已变化" }
        rules.guardPath(video.path)
        if (MediaDirectoryRules.episode(video.name) != null) return series(scan,video,action)
        val (sourceId, ids) = identity(area,video,parent.name,parent.id in inventory.protectedRoots)
        recognizedId = sourceId
        val match = canonicalFolder.matchEntire(parent.name)
        val ready = match != null && parent.id !in inventory.protectedRoots &&
            MediaDirectoryRules.movieVideoMatchesFolder(video.name,parent.name)
        val naming = item?.approvedNaming
        if (item == null && !ready) return null
        if (item != null) {
            require(item.source == video && naming != null && naming.metadataId == item.tmdbId &&
                naming.originalFilename == video.name)
            MediaScrapeNaming.requireCurrent(naming)
        }
        val id = item?.tmdbId ?: requireNotNull(match).groupValues[3].toInt()
        require(sourceId == null || sourceId == id) { "源 NFO 与作品 ID 冲突" }
        val excluded = if (item != null && action == Action.ORGANIZE)
            MediaSidecarPlanner.candidates(area,video).filter { it.selectable &&
                item.companions.none { picked -> picked.source == it.source } }.map { it.source.fid }.toSet()
        else emptySet()
        val initial = rules.movieWorkPlan(scan,video,action,id,naming?.folder ?: parent.name,
            naming?.filename ?: video.name,ids,excluded)
        val plan = initial.copy(steps = initial.steps.map { step ->
            if (step.kind != Kind.SUPPLY || step.name == "movie.nfo") step
            else {
                val url = if (step.name.startsWith("poster")) item?.selectedPosterUrl ?: item?.scrape?.posterUrl
                    else item?.selectedBackdropUrl ?: item?.scrape?.backdropUrl
                val ext = url?.substringAfterLast('.')?.lowercase()?.let { if (it=="jpeg") "jpg" else it } ?: "jpg"
                require(ext in setOf("jpg","png","webp"))
                step.copy(name = step.name.substringBeforeLast('.') + "." + ext)
            }
        })
        if (plan.steps.any { it.kind == Kind.SUPPLY } && item == null) return null
        if (plan.steps.isNotEmpty()) {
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
        if (plan.steps.any { it.kind == Kind.SUPPLY }) {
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
        return WorkApproval(plan,video,action,item,rules.packageHash,epoch,driverEpoch,id,ids)
    }

    fun execute(ctx: Context, approval: WorkApproval, cancelled: () -> Boolean): WorkTransfer.Result {
        require(approval.hash == rules.packageHash && approval.epoch == epoch && approval.driverEpoch == driverEpoch)
        require(review(approval.source,approval.action,approval.item) == approval) { "审核后网盘或授权已变化" }
        val drive = object: WorkTransfer.Drive {
            override fun read() = this@WorkSession.read.invoke().workInventory()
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
                    val result = MediaScrapeExecution.complete(ctx,item,cookie,agent,null,cancelled,{},folder.path,
                        onlyMissing = step.name)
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
        return WorkTransfer.execute(approval.plan,drive,true,cancelled)
    }
}
