package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

internal data class IndexReview(val source: IndexedSource, val id: Int?, val options: List<CatalogOption>,
    val group: List<String>, val recommendedId: Int? = null, val searchFailure: String? = null)
// Input order already contains the provider's tie-breaks. Keep them when
// combining a work's rows, without inferring identity or scoring again.
internal fun List<IndexReview>.rankedOptions() = flatMap { it.options }
    .sortedByDescending { it.score }.distinctBy { it.id }

internal data class SeasonPick(val workId: Int, val number: Int)

internal data class UnresolvedSeason(val fid: String, val parent: String, val work: String,
    val id: Int, val filename: String, val candidates: List<SeasonCandidate>)

internal data class HierarchyReview(val before: ScannedArea, val rows: List<IndexReview>, val skipped: List<String>,
    val claimed: Set<String>, val batch: Boolean, val language: String,
    val identities: List<ScrapeProviderIdentity>, val epoch: Long,
    val action: WorkTransfer.Action = WorkTransfer.Action.ORGANIZE, val destination: String? = null,
    val selectedFolders: Set<String> = emptySet(),
    val naming: Map<Int,MovieTitleChoice> = emptyMap(),
    val workNaming: Map<Int,MovieTitleChoice> = emptyMap(),
    val workDestination: String? = null,
    val movieArtwork: Map<Int,Pair<String?,String?>> = emptyMap(),
    val seasonSelections: Map<String,SeasonPick> = emptyMap()) {
    fun title(source: IndexedSource, id: Int) = if (source.type == "movie") workNaming[id] else naming[id]
    fun titled(source: IndexedSource, id: Int, title: MovieTitleChoice) =
        if (source.type == "movie") copy(workNaming=workNaming + (id to title))
        else copy(naming=naming + (id to title))
}
internal data class HierarchyMember(val file: ScannedCloudItem, val target: String,
    val reviewable: Boolean = false, val retainedSubtitle: Boolean = false)
internal data class HierarchyAsset(val paths: List<String>, val xml: String? = null,
    val url: String? = null, val mime: String? = null, val level: String, val kind: String?,
    val replace: ScannedCloudItem? = null, val chosen: Boolean = false) {
    val available get() = xml != null || url != null
}
internal data class HierarchyItem(val source: IndexedSource, val name: IndexedName,
    val directory: String, val members: List<HierarchyMember>,
    val assets: List<HierarchyAsset>, val existing: List<String> = emptyList(),
    val reason: String? = null, val workPath: String,
    val sharedMembers: List<HierarchyMember>, val option: CatalogOption,
    val inventory: List<HierarchyAsset> = emptyList(),
    val gallery: TmdbArtworkGallery? = null, val originalLanguage: String = "") {
    val key get() = source.file.fid
    val target get() = members.first().target
}
internal data class HierarchyPlan(val review: HierarchyReview, val snapshot: ScannedArea,
    val scope: Set<String>, val items: List<HierarchyItem>, val skipped: List<String>,
    val phases: List<String>, val stopOnDownloadFailure: Boolean, val reviewedFolder: Boolean,
    val protectedFolders: Set<String> = emptySet(),
    val requiredReuses: Map<String,String> = emptyMap(),
    val reviewedMovieReplacement: Boolean = false,
    val movieStageParents: Map<String,String> = emptyMap(),
    val movieSupplyOrder: List<String> = emptyList(),
    // One physical source, zero or one user-selected primary. Never default to the first option.
    val subtitleOptions: Map<String,Map<String,HierarchyMember>> = emptyMap(),
    val blockedSubtitles: Set<HierarchyMember> = emptySet(),
    val defaultSubtitleOwners: Map<String,String> = emptyMap()) {
    fun restrictTo(selected: Set<String>): HierarchyReview {
        val keep = items.filter { it.key in selected && it.reason == null }
        require(keep.isNotEmpty() && keep.size == selected.size && keep.size < items.size)
        val excluded = items.filterNot { it.key in selected }.map {
            it.source.file.path + " · " + (it.reason ?: "未选择")
        }
        return review.copy(rows=review.rows.filter { it.source.file.fid in selected }.map { row ->
            if (row.source.seasonInferred) row.copy(source=row.source.copy(branch=UNRESOLVED_SEASON,seasonInferred=false)) else row
        },skipped=skipped + excluded)
    }
}

/** The signed organizer program joins catalog identities and index records, then
 * produces immutable paths. No network or drive mutation is available here. */
internal class HierarchyRecipe(raw: String, private val policy: WorkBusinessPolicy,
    private val index: HierarchyIndex, private val catalog: HierarchyCatalog,
    private val works: BatchWorkRecipe? = null, private val guard: (String) -> Unit) {
    private val data = hierarchyData(raw)
    private val contract = BatchContract(data)
    private val ownership = policy.ownership
    private val category = policy.directory.seriesRoot
    private val audio = Regex(data.getString("audio"),RegexOption.IGNORE_CASE)
    private val linked = Regex(data.getString("linked"))
    private val depth = data.getInt("contextDepth").also { require(it in 1..4) }
    private val phases = data.words("phases")
    private val fields = data.words("names")
    private val group = data.words("group")
    private val sharedLevels = data.words("shared")
    private fun mode(action: WorkTransfer.Action) = data.getJSONObject("actions").getJSONObject(action.name)
    init {
        require(fields == listOf("title","original")) { "请更新 Media Organizer 至 1.17.0" }
        for (action in WorkTransfer.Action.entries) {
            val spec = mode(action)
            if (policy.work.route(action).members) require(spec.opt("folderTransfer") is Boolean) { "请更新 Media Organizer 的目标路径规则" }
            destination(action)
        }
        require(data.getString("scope") == "verifiedDescendants" && data.getString("category") == "seriesRoot" &&
            data.getString("recognition") == "workBusiness" &&
            data.getString("parentFallback") == "unmatchedWork" &&
            data.getString("match") == "uniqueTitleAndYearOrReviewed" && data.getString("range") == "continuous" &&
            data.getString("duplicates") == "distinctParameters" && data.getBoolean("keepExisting") &&
            data.words("join") == listOf("id","branch","leaf") &&
            data.words("sort") == listOf("work","branch","leaf","path") &&
            phases.first() == "directories" && phases.last() == "missing" &&
            phases.size == 4 && phases.toSet() == setOf("directories","members","companions","missing"))
    }
    private fun destination(action: WorkTransfer.Action, series: Boolean = true): String {
        val route = policy.work.route(action)
        val config = mode(action)
        val targetAction = when (config.getString("destination")) {
            "route" -> action.also { require(route.members && route.transfer != "never") }
            "canonicalSource" -> WorkTransfer.Action.valueOf(config.getString("verifyAgainst")).also {
                require(!route.members && route.transfer == "never" && policy.work.route(it).source == route.source)
            }
            else -> error("请更新 Media Organizer 的目标路径规则")
        }
        return requireNotNull(policy.work.destinationPath(targetAction,series)) { "缺少已签名目标" }
    }

    private fun parentsOf(file: ScannedCloudItem, area: ScannedArea,
                          byId: Map<String,ScannedCloudItem>): List<ScannedCloudItem> {
        val parents = mutableListOf<ScannedCloudItem>()
        var node = file
        while (node.parentFid != area.rootFid && parents.size < depth) {
            val parent = byId.getValue(node.parentFid)
            require(parent.folder && parent.path + "/" + node.name == node.path)
            if (parent.parentFid == area.rootFid && parent.name.lowercase() in policy.work.protectedCategories) break
            parents.add(parent)
            node = parent
        }
        return parents
    }

    private fun workIds(file: ScannedCloudItem, parents: List<ScannedCloudItem>, src: IndexedSource): Set<Int> {
        val evidence = mapOf("file" to file,"branch" to parents.firstOrNull()?.takeIf { src.nested },
            "work" to src.container)
        return data.words("identity").mapNotNull { evidence.getValue(it) }
            .flatMap { ownership.ids(it.name) }.toSet()
    }

    fun discover(area: ScannedArea, selected: List<ScannedCloudItem>?, language: String,
                 identities: List<ScrapeProviderIdentity>, epoch: Long,
                 action: WorkTransfer.Action = WorkTransfer.Action.ORGANIZE, current: () -> Boolean): HierarchyReview {
        require(area.name == policy.work.route(action).source)
        val destination = destination(action)
        val files = MediaAutoOrganize.selectedVideoFiles(area,selected?.distinct(),ownership::video)
        val byId = area.entries.associateBy { it.fid }
        val skipped = mutableListOf<String>()
        for (item in selected.orEmpty().distinct()) {
            if (item.folder && files.none { it.path.startsWith(item.path + "/") })
                skipped.add(item.path + " · 未找到可处理的正片")
            if (!item.folder && item !in files) skipped.add(item.path + " · 非正片，仅按配套归属处理")
        }
        val rows = files.mapNotNull { file ->
            check(current()) { "预览已停止" }
            try {
                if (contract.channel(index.claims(file) || file.path.startsWith("$category/")) == "work")
                    return@mapNotNull requireNotNull(works) { "请更新并启用作品计划依赖" }
                        .discover(area,file,action,contract.operation(action),guard,current)
                guard(file.path)
                require(file.size != null && file.size >= 0) { "文件大小未核实" }
                val parents = parentsOf(file,area,byId)
                val src = index.parse(file,parents,policy.ownershipRules.identity)
                val ids = workIds(file,parents,src)
                val explicit = ownership.recognition.resolve(ids,src.external,catalog::find)
                fun matches(o: CatalogOption) = o.names(fields).map(index::key).contains(index.key(src.query))
                fun trusted(options: List<CatalogOption>) = options.singleOrNull()?.takeIf {
                    it.complete && it.exact && matches(it)
                }
                var failure: String? = null
                val options = if (explicit != null) emptyList() else try {
                    val primary = catalog.search(src).map { index.scored(src,it) }
                    if (trusted(primary) != null || src.alternate == null || !current()) primary
                    else (primary + catalog.search(src.copy(query=src.alternate)).map { index.scored(src,it) })
                        .distinctBy { it.id }
                } catch (e: Exception) {
                    failure = e.searchReason()
                    emptyList()
                }
                val ordered = options.sortedWith(compareByDescending<CatalogOption> { matches(it) }
                    .thenByDescending { src.year != null && it.year.toIntOrNull() == src.year })
                val facts = mapOf("query" to index.key(src.query),"year" to src.year?.toString().orEmpty())
                val recommendation = trusted(options)?.id
                val grouping = if (explicit != null) listOf(src.type,"id",explicit.toString())
                    else if (recommendation != null) listOf(src.type,"recommendation",recommendation.toString())
                    else listOf(src.type,"review") + group.map(facts::getValue) +
                        listOf(src.container?.fid.orEmpty(),options.map { it.id }.sorted().joinToString())
                IndexReview(src,explicit,ordered,grouping,recommendation,failure)
            } catch (e: Exception) {
                skipped.add(file.path + " · " + (e.message ?: "身份未核实"))
                null
            }
        }
        return HierarchyReview(area,rows,skipped,files.map { it.fid }.toSet(),
            selected == null || selected.size > 1,language,identities,epoch,action,destination,
            selected.orEmpty().filter { it.folder }.map { it.fid }.toSet(),
            workDestination=destination(action,false).takeIf { rows.any { it.source.type == "movie" } })
    }

    private fun linkedAssets(area: ScannedArea, file: ScannedCloudItem): List<ScannedCloudItem> {
        val stem = file.name.substringBeforeLast('.')
        val siblings = area.entries.filter { !it.folder && it.parentFid == file.parentFid }
        if (siblings.count { ownership.video(it.name) && it.name.substringBeforeLast('.').equals(stem,true) } != 1)
            return emptyList()
        return siblings.filter { row ->
            if (row == file || !row.name.startsWith(stem,true)) return@filter false
            val suffix = row.name.drop(stem.length)
            audio.matches(suffix) || linked.matches(suffix)
        }
    }

    private fun supplies(src: IndexedSource, name: IndexedName, path: CatalogPath,
                         work: String, folder: String): List<HierarchyAsset> {
        val alias = if (src.branch == data.getInt("special")) data.getString("specialAlias")
            else data.getString("alias").expand(mapOf("branch" to name.number))
        val args = mapOf("stem" to name.filename.substringBeforeLast('.'),"alias" to alias)
        return data.rows("assets").map { spec ->
            val level = spec.getString("level")
            val rows = when (level) {
                "work" -> listOf(path.root)
                "branch" -> listOf(path.branch)
                "leaf" -> path.leaves
                else -> error("资料层级无效")
            }
            val targets = spec.words("targets").map { value ->
                val base = if (level == "work" || value.startsWith("../")) work else folder
                val component = value.removePrefix("../").expand(args).component()
                "$base/$component"
            }
            if (spec.has("image")) {
                val url = rows.singleOrNull()?.let { catalog.image(it[spec.getString("image")]) }
                val ext = url?.let(policy.assetRules::imageExtension)
                val mime = when (ext) {
                    "jpg" -> "image/jpeg"
                    "png","webp" -> "image/$ext"
                    else -> null
                }
                HierarchyAsset(targets.map { if (ext == null) it else it.substringBeforeLast('.') + "." + ext },
                    url=url?.takeIf { mime != null },mime=mime,level=level,kind=spec.getString("image"))
            } else HierarchyAsset(targets,xml=xml(spec,rows),mime=spec.getString("mime"),level=level,kind=null)
        }
    }

    private fun xml(spec: JSONObject, rows: List<Map<String,String>>): String {
        fun tag(value: String) = value.also { require(it.matches(Regex("[a-zA-Z][a-zA-Z0-9_]{0,48}"))) }
        val root = tag(spec.getString("element"))
        val fields = spec.getJSONObject("fields")
        return buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            for (row in rows) {
                appendLine("<$root>")
                for (key in fields.keys().asSequence().sorted()) {
                    val value = row[fields.getString(key)]?.takeIf { it.isNotBlank() } ?: continue
                    val safe = value.filter { it >= ' ' || it == '\n' }.replace("&","&amp;")
                        .replace("<","&lt;").replace(">","&gt;")
                    appendLine("  <${tag(key)}>$safe</$key>")
                }
                appendLine("</$root>")
            }
        }
    }

    private fun matches(path: String, target: String, asset: HierarchyAsset) =
        path.equals(target,true) || (asset.kind != null &&
            path.substringBeforeLast('.').equals(target.substringBeforeLast('.'),true) &&
            policy.assetRules.imageExtension(path) != null)

    private fun sharedScope(review: HierarchyReview, directory: ScannedCloudItem, id: Int,
                            src: IndexedSource, level: String, moving: Boolean): Boolean {
        val area = review.before
        if (!area.recursive && directory.path !in area.listedPaths) return false
        val tree = area.entries.filter { it.path.startsWith(directory.path + "/") }
        val owned = review.rows.filter { it.source.type == src.type && it.id == id &&
            (level == "work" || it.source.branch == src.branch) }.map { it.source.file }.toSet()
        // An exact, identified work may receive missing artwork without opening
        // sibling seasons. Moving any shared source still needs full ownership.
        val verifiedWork = !moving && level == "work" && ownership.ids(directory.name).singleOrNull() == id
        return tree.all { child ->
            when {
                child.folder && verifiedWork && child.parentFid == directory.fid &&
                    policy.directory.season(child.path) != null -> true
                child.folder -> (area.recursive || child.path in area.listedPaths) &&
                    (!moving || owned.any { it.path.startsWith(child.path + "/") })
                !ownership.video(child.name) -> true
                child in owned -> true
                moving -> false
                else -> verifiedWork && ownership.ids(child.name).none { it != id }
            }
        }
    }

    private fun item(review: HierarchyReview, src: IndexedSource, id: Int): HierarchyItem {
        if (src.type == "movie") {
            val target = destination(review.action,false)
            require(target == review.workDestination) { "作品目标已变化" }
            return requireNotNull(works).item(review,src,id,target,mode(review.action).getBoolean("supply"),
                mode(review.action).getBoolean("carry"),guard)
        }
        val option = review.rows.single { it.source.file.fid == src.file.fid }.options.singleOrNull { it.id == id }
        val path = catalog.resolve(id,src,option,review.naming[id])
        val name = index.name(src,path.root.getValue("title"),path.root.getValue("year").toInt(),id)
        val file = src.file
        val owned = linkedAssets(review.before,file)
        val parent = src.container
        val config = mode(review.action)
        val inPlace = config.getString("destination") == "canonicalSource"
        val work = "${requireNotNull(review.destination)}/${name.work.component()}"
        val folder = "$work/${name.branch}"
        guard(work)
        guard(folder)
        if (inPlace) require(src.nested && parent?.path == work && file.path == "$folder/${name.filename}") {
            "作品、季或集位置不规范，请先整理 · $folder/${name.filename}"
        }
        val members = if (inPlace) listOf(HierarchyMember(file,file.path)) else listOf(HierarchyMember(file,"$folder/${name.filename}")) + owned.map {
            val suffix = it.name.drop(file.name.substringBeforeLast('.').length)
            val target = (name.filename.substringBeforeLast('.') + suffix).component()
            HierarchyMember(it,"$folder/$target")
        }
        members.forEach { guard(it.file.path); guard(it.target) }
        val known = supplies(src,name,path,work,folder)
        val assets = if (!config.getBoolean("supply")) emptyList() else known.mapNotNull { a ->
            // Shared artwork requires its own identified directory.
            if (!inPlace || a.level !in sharedLevels) return@mapNotNull a
            val base = if (a.level == "work") work else folder
            val scope = if (a.level == "work") parent else review.before.entries.singleOrNull { it.fid == file.parentFid }
            if (scope == null || base == "/${review.before.name}" || a.level == "branch" && !src.nested ||
                !sharedScope(review,scope,id,src,a.level,false)) return@mapNotNull null
            val paths = a.paths.filter { it.substringBeforeLast('/') == base ||
                parent != null && sharedScope(review,parent,id,src,"work",false) }
            a.copy(paths=paths)
        }
        assets.flatMap { it.paths }.forEach(guard)
        val shared = if (inPlace || !config.getBoolean("carry")) emptyList() else
            known.filter { it.level in sharedLevels }.flatMap { asset ->
                asset.paths.mapNotNull { target ->
                    val atWork = target.substringBeforeLast('/') == work
                    val directory = if (atWork) parent else if (src.nested)
                        review.before.entries.singleOrNull { it.fid == file.parentFid } else null
                    if (directory == null || directory.path == target.substringBeforeLast('/') || !sharedScope(review,directory,id,src,
                        if (atWork) "work" else "branch",true)) return@mapNotNull null
                    val original = directory.path + "/" + target.substringAfterLast('/')
                    val found = review.before.entries.singleOrNull { !it.folder && matches(it.path,original,asset) }
                        ?: return@mapNotNull null
                    val dest = target.substringBeforeLast('/') + "/" + found.name
                    guard(found.path)
                    guard(dest)
                    HierarchyMember(found,dest)
                }
            }
        // Record exact physical paths using the same recipe match as the
        // inventory check. The UI must not infer image ownership from a stem.
        val carriedMaterials = (members.drop(1) + shared).mapNotNull { member ->
            known.firstOrNull { a -> a.paths.any { matches(member.target,it,a) } }
                ?.copy(paths=listOf(member.target))
        }
        return HierarchyItem(src,name,folder,members,assets,workPath=work,sharedMembers=shared,
            option=path.option.copy(score=option?.score,exact=option?.exact == true,
                choices=if (inPlace) emptyList() else path.option.choices),inventory=known + carriedMaterials)
    }

    fun candidates(source: IndexedSource, query: MovieIdentity): List<CatalogOption> {
        if (source.type == "movie") return requireNotNull(works).candidates(source,query)
        val request = source.copy(query=query.title,year=query.year.takeIf { it > 0 })
        return catalog.search(request).map { index.scored(source,it) }
            .sortedByDescending { it.score }
    }

    private fun identity(row: IndexReview, choices: Map<String,Int>) =
        row.id ?: choices[row.source.file.fid]?.takeIf { choice -> row.options.any { it.id == choice } }

    // The same candidate list is recomputed when freezing, not accepted from the UI.
    fun unresolvedSeasons(review: HierarchyReview, choices: Map<String,Int>, current: () -> Boolean): List<UnresolvedSeason> =
        review.rows.mapNotNull { row ->
            check(current()) { "审核已停止" }
            val src = row.source
            val id = identity(row,choices) ?: return@mapNotNull null
            if (src.type != "tv" || src.branch != UNRESOLVED_SEASON) return@mapNotNull null
            // A failed catalog lookup is reported by freeze for the same item.
            val options = runCatching { catalog.seasons(id,src) }.getOrNull() ?: return@mapNotNull null
            if (options.size <= 1) return@mapNotNull null
            UnresolvedSeason(src.file.fid,src.file.parentFid, row.options.firstOrNull { it.id == id }?.title ?: src.query,
                id,src.file.name,options)
        }

    // A partial selection cannot prove that its folder contains only one
    // episode. Check unselected siblings against the same signed index and
    // reviewed work. They never become targets or enter the execution queue.
    private fun episodeDefaults(review: HierarchyReview, rows: List<HierarchyItem>,
                                siblings: List<ScannedCloudItem>, byId: Map<String,ScannedCloudItem>): Map<String,String> {
        val first = rows.first()
        val season = first.source.branch
        val id = first.option.id
        if (rows.any { it.source.type != "tv" || it.option.id != id || it.source.branch != season })
            return emptyMap()
        val videos = siblings.filter { ownership.video(it.name) }
        if (videos.size < 2) return emptyMap()
        val subtitles = siblings.filter { ownership.subtitleSuffix(first.source.file,it) != null }
        if (subtitles.isEmpty()) return emptyMap()
        val reviewed = rows.associateBy { it.key }
        val episodes = mutableMapOf<Int,String>()
        for (video in videos) {
            val source = reviewed[video.fid]?.source ?: run {
                if (video.fid in review.claimed || video.size == null || video.size < 0) return emptyMap()
                try {
                    val parents = parentsOf(video,review.before,byId)
                    val other = index.parse(video,parents,policy.ownershipRules.identity)
                    val ids = workIds(video,parents,other)
                    if (other.external.isNotEmpty() || ids.isNotEmpty()) {
                        if (ownership.recognition.resolve(ids,other.external,catalog::find) != id) return emptyMap()
                    } else if (other.query.isBlank() || rows.none {
                        index.key(it.source.query) == index.key(other.query) && it.source.year == other.year
                    }) return emptyMap()
                    val branch = if (other.branch == UNRESOLVED_SEASON)
                        catalog.seasons(id,other).singleOrNull()?.number else other.branch
                    if (branch != season) return emptyMap()
                    other.copy(branch=season).also { catalog.resolve(id,it) }
                } catch (_: Exception) {
                    return emptyMap()
                }
            }
            val episode = source.numbers.singleOrNull() ?: return emptyMap()
            if (episodes.put(episode,video.fid) != null) return emptyMap()
        }
        return buildMap {
            for (subtitle in subtitles) {
                val number = index.subtitleEpisode(subtitle.name,season) ?: continue
                val owner = episodes[number] ?: continue
                if (owner in reviewed) put(subtitle.fid,owner)
            }
        }
    }

    fun freeze(review: HierarchyReview, choices: Map<String,Int>, current: () -> Boolean,
               scan: (Set<String>) -> ScannedArea, conflict: PublicationConflicts): HierarchyPlan {
        val target = destination(review.action)
        require(review.destination == target) { "目标规则已变化，请重新审核" }
        guard(target)
        val route = policy.work.route(review.action)
        val skipped = review.skipped.toMutableList()
        fun selectedIdentity(row: IndexReview) = identity(row,choices)
        require(review.rows.groupBy { it.group }.values.all { rows ->
            rows.map(::selectedIdentity).distinct().size == 1
        }) { "同一作品的选择不一致" }
        // Resolve all selected identities and seasons before constructing any
        // path; shared-scope decisions see only positively verified seasons.
        val resolvedRows = review.rows.map { row ->
            check(current()) { "审核已停止" }
            val id = selectedIdentity(row)
            try {
                requireNotNull(id) { if (choices[row.source.file.fid] == 0) "已选择跳过" else "未确认作品" }
                val src = row.source
                if (src.type != "tv" || src.branch != UNRESOLVED_SEASON) row.copy(id=id) else {
                    val options = catalog.seasons(id,src)
                    val picked = review.seasonSelections[src.file.fid]?.takeIf { it.workId == id }?.number
                    require(picked != UNRESOLVED_SEASON) { "已选择跳过" }
                    val season = if (picked != null) {
                        require(options.any { it.number == picked }) { "所选季已变化，请重新审核" }
                        picked
                    } else options.singleOrNull()?.number ?: error(if (options.isEmpty()) "未找到对应集号的季" else "季号待确认")
                    row.copy(id=id,source=src.copy(branch=season,seasonInferred=true))
                }
            } catch (e: Exception) {
                skipped.add(row.source.file.path + " · " + (e.message ?: "资料未核实"))
                row.copy(id=null)
            }
        }
        val resolved = review.copy(rows=resolvedRows)
        val candidates = resolvedRows.mapNotNull { row ->
            check(current()) { "审核已停止" }
            val id = row.id ?: return@mapNotNull null
            try {
                item(resolved,row.source,id)
            } catch (e: Exception) {
                skipped.add(row.source.file.path + " · " + (e.message ?: "资料未核实"))
                null
            }
        }.groupBy { it.source.type to it.option.id }.values.flatMap { rows ->
            rows.sortedWith(compareBy({ it.source.branch },{ it.source.numbers.first },{ it.source.file.path }))
        }
        // Never carry shared files on behalf of an unverified member.
        val accepted = candidates.map { it.key }.toSet()
        val options = linkedMapOf<String,MutableMap<String,HierarchyMember>>()
        val subtitles = mutableSetOf<HierarchyMember>()
        val parentsById = review.before.entries.filterNot { it.folder }.groupBy { it.area to it.parentFid }
        val defaults = mutableMapOf<String,String>()
        if (route.members && review.before.complete) {
            val byId = review.before.entries.associateBy { it.fid }
            for ((parent,rows) in candidates.groupBy { it.source.file.area to it.source.file.parentFid }) {
                defaults.putAll(episodeDefaults(review,rows,parentsById.getValue(parent),byId))
            }
        }
        val draft = candidates.map { row ->
            val primary = row.source.file
            val siblings = parentsById.getValue(primary.area to primary.parentFid)
            val multiple = siblings.count { ownership.video(it.name) } > 1
            val extras = siblings.mapNotNull { source ->
                if (ownership.subtitleSuffix(primary,source) == null) return@mapNotNull null
                if (!route.members) {
                    // Inventory only. The original path is never normalized by a scrape.
                    return@mapNotNull HierarchyMember(source,source.path,retainedSubtitle=true)
                }
                require(mode(review.action).getBoolean("carry") && policy.reviewedCompanions(review.action)) {
                    "Media Organizer 不支持当前配套审核，请更新插件"
                }
                guard(source.path)
                val tail = ownership.subtitleTail(primary,source)
                val name = if (multiple && row.source.type == "movie") {
                    policy.companions.subtitleName(row.name.filename,tail)
                } else row.name.filename.substringBeforeLast('.') + tail
                name.component()
                val member = HierarchyMember(source,"${row.directory}/$name",reviewable=true)
                guard(member.target)
                subtitles.add(member)
                if (!multiple) member else {
                    options.getOrPut(source.fid) { linkedMapOf() }[row.key] = member
                    null
                }
            }
            row.copy(members=row.members + extras,sharedMembers=row.sharedMembers.filter { member ->
                val base = member.file.path.substringBeforeLast('/') + "/"
                resolved.rows.none { it.source.file.path.startsWith(base) && it.source.file.fid !in accepted }
            })
        }
        val targetsInUse = draft.map { it.workPath.substringBeforeLast('/') }.toSet()
        targetsInUse.forEach(guard)
        // Project the existing signed movie staging decision once. Only the
        // exact approved queue can use it; no unrelated source is guessed.
        val movieStageParents = linkedMapOf<String,String>()
        if (route.members && route.folder == "reviewed" && route.transfer != "never") {
            for ((work,group) in draft.filter { it.source.type == "movie" }.groupBy { it.workPath }) {
                val sourcePath = group.map { it.source.file.path.substringBeforeLast('/') }.distinct().singleOrNull() ?: continue
                val source = review.before.listedFolder(sourcePath) ?: continue
                val root = source.fid == review.before.rootFid || source.parentFid == review.before.rootFid &&
                    source.name.lowercase() in policy.work.protectedCategories
                val inside = route.stageMixedInside || review.selectedFolders.any { fid ->
                    review.before.entries.singleOrNull { it.fid == fid }?.let {
                        source.path == it.path || source.path.startsWith(it.path + "/")
                    } == true
                }
                val stageParent = if (policy.work.stageInside(root,false,source.name.equals(work.substringAfterLast('/'),true),
                        work.substringBeforeLast('/') != source.path.substringBeforeLast('/'),inside))
                    source.path else source.path.substringBeforeLast('/')
                val path = stageParent + "/" + work.substringAfterLast('/')
                if (path != work && (stageParent == "/${review.before.name}" || stageParent.startsWith("/${review.before.name}/"))) {
                    guard(path)
                    movieStageParents[work] = stageParent
                }
            }
        }
        val stageScope = movieStageParents.flatMap { (work,parent) -> listOf(parent,parent + "/" + work.substringAfterLast('/')) }
        val scope = draft.flatMap { row ->
            val source = row.source.file.path.substringBeforeLast('/')
            listOfNotNull(source,row.directory,row.workPath,row.source.container?.path)
        }.toSet() + targetsInUse + review.before.listedPaths + stageScope
        val fresh = scan(scope)
        require(fresh.complete && !fresh.rootFid.isNullOrBlank() &&
            fresh.entries.distinctBy { it.fid }.size == fresh.entries.size) { "目录清单不完整、根目录未核实或FID重复" }
        require(fresh.name == target.removePrefix("/").substringBefore('/')) { "目标根目录不一致" }
        if (fresh.name == review.before.name) require(fresh.rootFid == review.before.rootFid) { "来源根目录FID变化" }
        for (target in targetsInUse) if (target != "/" + fresh.name) {
            if (route.createTarget) {
                QuarkMediaMaintainer.rootStep(fresh,target)
            } else require(fresh.entries.singleOrNull { it.path.equals(target,true) }?.let {
                it.folder && it.path == target && it.parentFid == fresh.rootFid && it.area == fresh.name
            } == true) { "找不到唯一目标分类：$target；请核对目录或更新 Media Organizer" }
        }
        if (!review.before.recursive) {
            val sourcePaths = review.before.listedPaths
            require(sourcePaths.all { it in fresh.listedPaths } &&
                fresh.entries.filter { it.path.substringBeforeLast('/') in sourcePaths }.toSet() ==
                    review.before.entries.filter { it.path.substringBeforeLast('/') in sourcePaths }.toSet()) {
                "选中范围或来源目录已变化，请重新扫描"
            }
        }
        val parents = draft.flatMap { listOfNotNull(it.source.file.parentFid,it.source.container?.fid) }.toSet()
        require(fresh.entries.filter { it.parentFid in parents }.toSet() ==
            review.before.entries.filter { it.parentFid in parents }.toSet() &&
            draft.all { it.source.container == null || it.source.container in fresh.entries }) { "源目录已变化" }
        // Alternatives are not simultaneous writes. Check each against the same
        // fresh snapshot, then check collisions on the actual selection at freeze.
        val blockedSubtitles = mutableSetOf<HierarchyMember>()
        val grouped = subtitles.groupBy { it.target.lowercase() }.values
        for (i in 0 until (grouped.maxOfOrNull { it.size } ?: 0)) {
            val batch = grouped.mapNotNull { it.getOrNull(i) }
            val verdicts = requireNotNull(conflict(batch.map { OrganizeConflictTarget(it.target,it.file.fid) },fresh))
            require(verdicts.size == batch.size) { "字幕目标核验数量不一致" }
            batch.zip(verdicts).filter { it.second != OrganizeConflictStatus.SAME_FILE &&
                it.second != OrganizeConflictStatus.AVAILABLE }.mapTo(blockedSubtitles) { it.first }
        }
        val members = draft.flatMap { row -> row.members.filterNot {
            it in subtitles || it.retainedSubtitle
        } } + draft.flatMap { it.sharedMembers }.distinct()
        val targets = members.map { OrganizeConflictTarget(it.target,it.file.fid) }
        val checks = if (targets.isEmpty()) emptyList() else requireNotNull(conflict(targets,fresh))
        require(checks.size == targets.size) { "文件目标冲突核验数量不一致" }
        val blocked = members.zip(checks).filter { it.second !in setOf(OrganizeConflictStatus.SAME_FILE,
            OrganizeConflictStatus.AVAILABLE) }.map { it.first }.toSet()
        val repeated = members.groupBy { it.file.fid }.filterValues { it.size > 1 }.keys
        val collisions = members.groupBy { it.target.lowercase() }.filterValues { it.size > 1 }.keys
        val replace = mode(review.action).getJSONArray("replace")
        val allowed = List(replace.length()) { replace.getString(it) }
        val planned = members.map { it.target }.toSet()
        val byPath = fresh.entries.groupBy { it.path.substringBeforeLast('/') }
        val protectedFolders = fresh.entries.filter { it.folder && it.parentFid == review.before.rootFid &&
            it.name.lowercase() in policy.work.protectedCategories }.mapTo(mutableSetOf()) { it.fid }
        val reviewedFolder = route.transfer != "never" && route.folder == "reviewed" && mode(review.action).getBoolean("folderTransfer") &&
            mode(review.action).getBoolean("carry")
        // Same-ID sibling folders are a conflict unless the exact source directory
        // is being renamed in place and the complete approved tree proves ownership.
        val requiredReuses = mutableMapOf<String,String>()
        fun selectedFolder(folder: ScannedCloudItem) = review.before.recursive ||
            review.selectedFolders.any { fid -> fresh.entries.singleOrNull { it.fid == fid }?.let {
                folder.path == it.path || folder.path.startsWith(it.path + "/")
            } == true }
        // For reuse this is only a coverage proof. Execution proves the tree
        // again using the actual assignments, never these possible destinations.
        fun coverage(group: List<HierarchyItem>): List<HierarchyItem> {
            val possible = options.values.mapNotNull { byOwner ->
                group.mapNotNull { byOwner[it.key] }.distinctBy { it.target.substringBeforeLast('/') }.singleOrNull()
            }
            return if (possible.isEmpty()) group else group.mapIndexed { i,item ->
                if (i == 0) item.copy(members=item.members + possible) else item
            }
        }
        fun sameWorkReuse(row: HierarchyItem, other: ScannedCloudItem): Boolean {
            val group = draft.filter { it.source.type == row.source.type && it.option.id == row.option.id && it.workPath == row.workPath }
            if (!reviewedFolder || group.any { it.source.container != other } ||
                row.source.type != "movie" && !selectedFolder(other) ||
                group.flatMap { it.members + it.sharedMembers }.any { !it.file.path.startsWith(other.path + "/") } ||
                verifiedFolderMap(fresh,protectedFolders,other,row.workPath,coverage(group)) == null) return false
            requiredReuses[row.workPath] = other.fid
            return true
        }
        fun sameSeasonReuse(row: HierarchyItem, other: ScannedCloudItem): Boolean {
            val group = draft.filter { it.source.type == row.source.type && it.option.id == row.option.id && it.directory == row.directory }
            if (!reviewedFolder || !selectedFolder(other) ||
                group.any { !it.source.nested || it.source.file.parentFid != other.fid } ||
                verifiedFolderMap(fresh,protectedFolders,other,row.directory,coverage(group)) == null) return false
            requiredReuses[row.directory] = other.fid
            return true
        }
        val items = draft.map { row ->
            val work = row.workPath
            val flat = row.source.type == "movie"
            val duplicate = draft.any { other ->
                other != row && row.source.type == other.source.type && row.name.shared.metadataId == other.name.shared.metadataId &&
                    (flat || row.source.branch == other.source.branch && row.source.numbers.first <= other.source.numbers.last &&
                    other.source.numbers.first <= row.source.numbers.last) &&
                    (!flat && (row.name.shared.versionLabel == null || other.name.shared.versionLabel == null) ||
                        row.name.shared.versionLabel == other.name.shared.versionLabel)
            }
            val existingOverlap = if (flat) byPath[work].orEmpty().any { other ->
                !other.folder && other.fid != row.key && ownership.video(other.name) &&
                    (!ownership.movieVideoMatchesFolder(other.name,row.name.work) ||
                        index.versionConflict(row,other))
            } else byPath[row.directory].orEmpty().any { other ->
                !other.folder && other.fid != row.key && ownership.video(other.name) &&
                    !(review.action == WorkTransfer.Action.SCRAPE && (draft.any {
                        it.key == other.fid && (it.option.id != row.option.id || it.source.branch != row.source.branch)
                    } || ownership.ids(other.name).singleOrNull()?.let { it != row.option.id } == true)) &&
                    index.overlaps(row,other,fresh.entries.filter { it.path == row.directory },policy.ownershipRules.identity)
            }
            val destinationFolder = fresh.entries.singleOrNull { it.folder && it.path == work }
            val targetUnowned = flat && destinationFolder != null &&
                draft.none { it.source.type == row.source.type && it.option.id == row.option.id &&
                    it.source.container?.fid == destinationFolder.fid } &&
                byPath[work].orEmpty().none { child ->
                    !child.folder && ownership.video(child.name) && ownership.ids(child.name) == setOf(row.option.id) &&
                        ownership.movieVideoMatchesFolder(child.name,row.name.work)
                }
            val conflictReason = when {
                draft.any { it.workPath.equals(work,true) && it.source.type != row.source.type } -> "作品类型目标冲突"
                targetUnowned -> "目标目录已存在，作品归属未核实"
                existingOverlap -> "已有文件编号重叠或版本不明确"
                byPath[work.substringBeforeLast('/')].orEmpty().any { other ->
                    other.folder && other.path != work &&
                        row.name.shared.metadataId in ownership.ids(other.name) && !sameWorkReuse(row,other)
                } -> "同一作品已有其他目录，请核对"
                duplicate -> "编号重复或版本不明确"
                (row.members + row.sharedMembers).any { it in blocked || it.file.fid in repeated || it.target.lowercase() in collisions } -> "配套归属或目标冲突"
                draft.any { it.source.type == row.source.type && it.option.id == row.option.id && it.workPath != work } -> "同一作品目标不一致"
                listOf(work,row.directory).any { path ->
                    val found = fresh.entries.filter { it.path.equals(path,true) }
                    found.isNotEmpty() && found.singleOrNull()?.let {
                        it.folder && it.path == path && it.area == fresh.name &&
                            it.parentFid == fresh.listedFolder(path.substringBeforeLast('/'))?.fid &&
                            (fresh.recursive || path in fresh.listedPaths)
                    } != true
                } -> "目录路径或身份冲突"
                !flat && byPath[work].orEmpty().any { child ->
                    child.folder && child.path != row.directory && policy.directory.season(child.path) == row.source.branch && !sameSeasonReuse(row,child)
                } -> "同一季已有其他目录，请核对"
                flat && byPath[work].orEmpty().any { it.folder && policy.directory.season(it.path) != null } -> "电影目标包含季目录"
                byPath[row.directory].orEmpty().any { child ->
                    !child.folder && ownership.video(child.name) && ownership.ids(child.name).any { it != row.option.id }
                } -> "目标季存在其他作品"
                else -> null
            }
            val existing = mutableListOf<String>()
            val retained = mutableListOf<HierarchyAsset>()
            val replacements = mutableListOf<HierarchyAsset>()
            var assetConflict = false
            val missing = row.assets.mapNotNull { asset ->
                if (asset.replace != null) {
                    val member = (row.members.drop(1) + row.sharedMembers).singleOrNull {
                        it.file == asset.replace && asset.paths == listOf(it.target)
                    }
                    if (row.source.type != "movie" || policy.assetRules.mode(review.action).existingSelected != "REPLACE" ||
                        member == null || member.file !in fresh.entries || !asset.chosen || asset.url == null ||
                        asset.kind !in setOf("poster","background")) assetConflict = true
                    else replacements.add(asset)
                    return@mapNotNull null
                }
                val paths = asset.paths.filter { target ->
                    val found = fresh.entries.filter { matches(it.path,target,asset) }
                    if (found.size > 1 || found.any { it.folder }) assetConflict = true
                    val present = found.singleOrNull()
                    if (present != null) {
                        existing.add(present.path)
                        retained.add(asset.copy(paths=listOf(present.path)))
                        if (asset.kind in allowed && asset.url != null && present.size != null &&
                            policy.assetRules.mode(review.action).existingSelected == "REPLACE")
                            replacements.add(asset.copy(paths=listOf(present.path),replace=present))
                    }
                    found.isEmpty() && planned.none { matches(it,target,asset) }
                }
                if (paths.isEmpty()) null else asset.copy(paths=paths)
            }
            if (row.members.drop(1).any { m ->
                policy.ownership.artwork.matches(m.file.name) && byPath[work].orEmpty().any {
                    it.fid != m.file.fid && policy.ownership.artwork.matches(it.name) &&
                        it.name.substringBeforeLast('.').equals(m.file.name.substringBeforeLast('.'),true)
                }
            }) assetConflict = true
            row.copy(reason=conflictReason ?: if (assetConflict) "资料路径冲突" else null,
                assets=missing + replacements,existing=existing,inventory=row.inventory + retained)
        }
        val pending = items.filter { it.reason == null }.flatMap { row ->
            row.assets.filter { it.available && it.replace == null }.flatMap { a -> a.paths.map { path ->
                OrganizeConflictTarget(path,row.key)
            } }
        }.distinctBy { it.path }
        val assetBlocks = if (pending.isEmpty()) emptySet() else {
            val verdicts = requireNotNull(conflict(pending,fresh))
            require(verdicts.size == pending.size) { "资料目标冲突核验数量不一致" }
            pending.zip(verdicts).filter { it.second != OrganizeConflictStatus.AVAILABLE }.map { it.first.path }.toSet()
        }
        val checked = items.map { row ->
            if (row.assets.any { a -> a.paths.any { it in assetBlocks } }) row.copy(reason="资料目标冲突") else row
        }
        val safeItems = checked.map { row ->
            row.copy(sharedMembers=row.sharedMembers.filter { member ->
                checked.none { it.reason != null && member in it.sharedMembers }
            })
        }
        return HierarchyPlan(resolved,fresh,scope,safeItems,skipped,phases,
            policy.assetRules.mode(review.action).downloadFailure == "stop",
            reviewedFolder,protectedFolders,requiredReuses.toMap(),
            policy.assetRules.mode(review.action).existingSelected == "REPLACE",movieStageParents.toMap(),
            policy.work.supplyOrder(safeItems.filter { it.source.type == "movie" }.flatMap { it.assets }
                .flatMap { it.paths }.map { it.substringAfterLast('/') }.toSet()),
            options.mapValues { it.value.toMap() },blockedSubtitles.toSet(),defaults.toMap())
    }
}
