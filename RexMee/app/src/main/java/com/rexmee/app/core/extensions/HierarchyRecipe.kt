package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

internal data class IndexReview(val source: IndexedSource, val id: Int?, val options: List<CatalogOption>,
    val group: List<String>)
internal data class HierarchyReview(val before: ScannedArea, val rows: List<IndexReview>, val skipped: List<String>,
    val claimed: Set<String>, val batch: Boolean, val language: String,
    val identities: List<ScrapeProviderIdentity>, val epoch: Long,
    val action: WorkTransfer.Action = WorkTransfer.Action.ORGANIZE, val destination: String? = null)
internal data class HierarchyMember(val file: ScannedCloudItem, val target: String)
internal data class HierarchyAsset(val paths: List<String>, val xml: String? = null,
    val url: String? = null, val mime: String? = null, val level: String, val kind: String?,
    val replace: ScannedCloudItem? = null) {
    val available get() = xml != null || url != null
}
internal data class HierarchyItem(val source: IndexedSource, val name: IndexedName,
    val directory: String, val rename: ScannedCloudItem?, val members: List<HierarchyMember>,
    val assets: List<HierarchyAsset>, val existing: List<String> = emptyList(),
    val reason: String? = null, val workPath: String,
    val sharedMembers: List<HierarchyMember>, val option: CatalogOption) {
    val key get() = source.file.fid
    val target get() = members.first().target
}
internal data class HierarchyPlan(val review: HierarchyReview, val snapshot: ScannedArea,
    val scope: Set<String>, val items: List<HierarchyItem>, val skipped: List<String>,
    val phases: List<String>, val stopOnDownloadFailure: Boolean, val reviewedFolder: Boolean) {
    fun restrictTo(selected: Set<String>): HierarchyReview {
        val keep = items.filter { it.key in selected && it.reason == null }
        require(keep.isNotEmpty() && keep.size == selected.size && keep.size < items.size)
        val excluded = items.filterNot { it.key in selected }.map {
            it.source.file.path + " · " + (it.reason ?: "未选择")
        }
        return review.copy(rows=review.rows.filter { it.source.file.fid in selected },skipped=skipped + excluded)
    }
}

/** The signed organizer program joins catalog identities and index records, then
 * produces immutable paths. No network or drive mutation is available here. */
internal class HierarchyRecipe(raw: String, private val policy: WorkBusinessPolicy,
    private val index: HierarchyIndex, private val catalog: HierarchyCatalog,
    private val guard: (String) -> Unit) {
    private val data = hierarchyData(raw)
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
        require(data.getString("scope") == "verifiedDescendants" && data.getString("category") == "seriesRoot" &&
            data.getString("match") == "uniqueExactOrReviewed" && data.getString("range") == "continuous" &&
            data.getString("duplicates") == "distinctParameters" && data.getBoolean("keepExisting") &&
            data.words("join") == listOf("id","branch","leaf") &&
            data.words("sort") == listOf("work","branch","leaf","path") &&
            phases.first() == "directories" && phases.last() == "missing" &&
            phases.size == 4 && phases.toSet() == setOf("directories","members","companions","missing"))
    }
    fun discover(area: ScannedArea, selected: List<ScannedCloudItem>?, language: String,
                 identities: List<ScrapeProviderIdentity>, epoch: Long,
                 action: WorkTransfer.Action = WorkTransfer.Action.ORGANIZE, current: () -> Boolean): HierarchyReview {
        val route = policy.work.route(action)
        require(area.name == route.source)
        val destination = when (mode(action).getString("destination")) {
            "route" -> requireNotNull(route.seriesTarget).also { require(route.transfer == "always") }
            "source" -> null.also { require(!route.members && route.transfer == "never") }
            "placements" -> null.also { require(route.members && route.transfer == "different") }
            else -> error("不支持该操作")
        }
        val selection = MediaAutoOrganize.selectedVideoFiles(area,selected,ownership::video)
        val files = selection.filter { index.claims(it) || it.path.startsWith("$category/") }
        val byId = area.entries.associateBy { it.fid }
        val skipped = mutableListOf<String>()
        if (action != WorkTransfer.Action.ORGANIZE) {
            val claimed = files.mapTo(hashSetOf()) { it.fid }
            selection.filterNot { it.fid in claimed }.forEach {
                skipped.add(it.path + " · 不属于本次剧集范围，请单独选择")
            }
        }
        val rows = files.mapNotNull { file ->
            check(current()) { "预览已停止" }
            try {
                guard(file.path)
                require(file.size != null && file.size >= 0) { "文件大小未核实" }
                val parents = mutableListOf<ScannedCloudItem>()
                var node = file
                while (node.parentFid != area.rootFid && parents.size < depth) {
                    val parent = byId.getValue(node.parentFid)
                    require(parent.folder && parent.path + "/" + node.name == node.path)
                    if (parent.parentFid == area.rootFid && parent.name.lowercase() in policy.work.protectedCategories) break
                    parents.add(parent)
                    node = parent
                }
                val src = index.parse(file,parents,policy.ownershipRules.identity)
                val evidence = mapOf("file" to file,"branch" to parents.firstOrNull()?.takeIf { src.nested },
                    "work" to src.container)
                val ids = data.words("identity").mapNotNull { evidence.getValue(it) }
                    .flatMap { ownership.ids(it.name) }.toSet()
                require(ids.size <= 1 && ids.all { it > 0 }) { "作品 ID 冲突" }
                val names = src.clues.map(index::key)
                val options = if (ids.isNotEmpty()) emptyList() else try {
                    catalog.search(src)
                } catch (e: Exception) {
                    error("作品查询失败 · " + (e.message ?: "请检查 TMDB"))
                }
                require(ids.isNotEmpty() || options.isNotEmpty()) { "未找到可核实作品" }
                fun match(o: CatalogOption) = o.names(fields).map(index::key).filter { it in names }
                val hits = options.filter { match(it).isNotEmpty() }
                // A container alone cannot authorize a file whose own clue disagrees.
                val exact = hits.singleOrNull()?.takeIf { it.complete && index.key(src.query) in match(it) }
                val ordered = options.sortedWith(compareByDescending<CatalogOption> { it in hits }
                    .thenByDescending { src.year != null && it.year.toIntOrNull() == src.year })
                val facts = mapOf("query" to index.key(src.query),"year" to src.year?.toString().orEmpty())
                val id = ids.singleOrNull() ?: exact?.id
                IndexReview(src,id,ordered,id?.let { listOf(it.toString()) } ?: group.map(facts::getValue))
            } catch (e: Exception) {
                skipped.add(file.path + " · " + (e.message ?: "身份未核实"))
                null
            }
        }
        return HierarchyReview(area,rows,skipped,files.map { it.fid }.toSet(),
            selected == null || selected.size > 1,language,identities,epoch,action,destination)
    }

    private fun companions(area: ScannedArea, file: ScannedCloudItem): List<ScannedCloudItem> {
        val stem = file.name.substringBeforeLast('.')
        val siblings = area.entries.filter { !it.folder && it.parentFid == file.parentFid }
        if (siblings.count { ownership.video(it.name) && it.name.substringBeforeLast('.').equals(stem,true) } != 1)
            return emptyList()
        return siblings.filter { row ->
            if (row == file || !row.name.startsWith(stem,true)) return@filter false
            val suffix = row.name.drop(stem.length)
            ownership.subtitleSuffix(file,row) != null || audio.matches(suffix) || linked.matches(suffix)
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

    // A directory rename is possible only when every descendant has an explicit
    // owner in the selection. A sibling directory with no listing is never assumed empty.
    private fun dedicated(review: HierarchyReview, sources: List<IndexedSource>): Boolean {
        val parent = sources.first().container ?: return false
        val owned = sources.flatMap { listOf(it.file) + companions(review.before,it.file) }.toSet()
        val folders = sources.filter { it.nested }.map { it.file.parentFid }.toSet()
        val tree = review.before.entries.filter { it.parentFid == parent.fid || it.parentFid in folders }
        return tree.all { it in owned || (it.folder && it.fid in folders) } &&
            tree.containsAll(owned) && tree.count { it.folder } == folders.size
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
        val owned = review.rows.filter { it.id == id &&
            (level == "work" || it.source.branch == src.branch) }.map { it.source.file }.toSet()
        return tree.all { child ->
            when {
                child.folder -> area.recursive || child.path in area.listedPaths
                !ownership.video(child.name) -> true
                child in owned -> true
                moving -> false
                else -> ownership.ids(directory.name).singleOrNull() == id
            }
        }
    }

    private fun item(review: HierarchyReview, src: IndexedSource, id: Int, dedicated: Boolean): HierarchyItem {
        val option = review.rows.single { it.source.file.fid == src.file.fid }.options.singleOrNull { it.id == id }
        val path = catalog.resolve(id,src,option)
        val name = index.name(src,path.root.getValue("title"),path.root.getValue("year").toInt(),id)
        val file = src.file
        val owned = companions(review.before,file)
        val parent = src.container
        val canonical = parent?.name == name.work
        val facts = mapOf("canonical" to canonical,"dedicated" to dedicated,"batch" to review.batch,
            "nested" to src.nested)
        val config = mode(review.action)
        val inPlace = config.getString("destination") == "source"
        val placement = if (inPlace) "source" else if (review.destination != null) "route"
        else data.rows("placements").first { rule ->
            val conditions = rule.getJSONObject("when")
            conditions.keys().asSequence().all { facts.getValue(it) == conditions.getBoolean(it) }
        }.getString("base")
        val rename = parent?.takeIf { placement == "rename" && dedicated }
        val local = file.path.substringBeforeLast('/')
        val work = when (placement) {
            "route" -> "${review.destination}/${name.work}"
            "source" -> parent?.path ?: local
            "existing" -> requireNotNull(parent).path.also { require(canonical) }
            "category" -> "$category/${name.work}"
            "rename" -> requireNotNull(rename).path.substringBeforeLast('/') + "/" + name.work
            "local" -> "$local/${name.work}"
            "sibling" -> (parent?.path ?: local.substringBeforeLast('/')) + "/" + name.work
            else -> error("无法确定目标位置")
        }
        val folder = if (inPlace) local else "$work/${name.branch}"
        require(folder.startsWith((review.destination ?: "/${review.before.name}") + "/") ||
            inPlace && folder == "/${review.before.name}")
        val members = if (inPlace) listOf(HierarchyMember(file,file.path)) else listOf(HierarchyMember(file,"$folder/${name.filename}")) + owned.map {
            val suffix = it.name.drop(file.name.substringBeforeLast('.').length)
            val target = (name.filename.substringBeforeLast('.') + suffix).component()
            HierarchyMember(it,"$folder/$target")
        }
        members.forEach { guard(it.file.path); guard(it.target) }
        val layout = if (inPlace) name.copy(filename=file.name) else name
        val known = supplies(src,layout,path,work,folder)
        val assets = if (!config.getBoolean("supply")) emptyList() else known.mapNotNull { a ->
            // Shared artwork requires its own identified directory. Flat episodes still own their sidecars.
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
        return HierarchyItem(src,layout,folder,rename,members,assets,workPath=work,sharedMembers=shared,
            option=CatalogOption(id,name.title,name.year.toString(),path.root["original"].orEmpty(),
                emptyList(),path.root["poster"],true))
    }

    fun freeze(review: HierarchyReview, choices: Map<String,Int>, current: () -> Boolean,
               scan: (Set<String>) -> ScannedArea, conflict: PublicationConflicts): HierarchyPlan =
        freeze(review,choices,current,scan,conflict,emptySet())

    private fun freeze(review: HierarchyReview, choices: Map<String,Int>, current: () -> Boolean,
               scan: (Set<String>) -> ScannedArea, conflict: PublicationConflicts,
               excluded: Set<ScannedCloudItem?>): HierarchyPlan {
        val skipped = review.skipped.toMutableList()
        fun identity(row: IndexReview) = row.id ?: choices[row.source.file.fid]?.takeIf { choice ->
            row.options.any { it.id == choice }
        }
        require(review.rows.groupBy { it.group }.values.all { rows ->
            rows.map(::identity).distinct().size == 1
        }) { "同一作品的选择不一致" }
        val resolved = review.copy(rows=review.rows.map { it.copy(id=identity(it)) })
        val dedicated = review.rows.groupBy { it.source.container }.filter { (parent,rows) ->
            parent != null && parent !in excluded && rows.map(::identity).distinct().singleOrNull() != null &&
                dedicated(review,rows.map { it.source })
        }.keys
        val candidates = review.rows.mapNotNull { row ->
            check(current()) { "审核已停止" }
            try {
                val id = requireNotNull(identity(row)) { if (choices[row.source.file.fid] == 0) "已选择跳过" else "未确认作品" }
                item(resolved,row.source,id,row.source.container in dedicated)
            } catch (e: Exception) {
                skipped.add(row.source.file.path + " · " + (e.message ?: "资料未核实"))
                null
            }
        }.sortedWith(compareBy({ it.name.work },{ it.source.branch },{ it.source.numbers.first },{ it.source.file.path }))
        // Never carry shared files on behalf of an unverified member.
        val accepted = candidates.map { it.key }.toSet()
        val draft = candidates.map { row ->
            row.copy(sharedMembers=row.sharedMembers.filter { member ->
                val base = member.file.path.substringBeforeLast('/') + "/"
                resolved.rows.none { it.source.file.path.startsWith(base) && it.source.file.fid !in accepted }
            })
        }
        val scope = draft.flatMap { row ->
            val source = row.source.file.path.substringBeforeLast('/')
            val after = row.rename?.let { row.workPath + source.removePrefix(it.path) }
            listOfNotNull(source,row.directory,after,row.workPath,row.source.container?.path)
        }.toSet()
        val fresh = scan(scope)
        require(fresh.complete && !fresh.rootFid.isNullOrBlank() &&
            fresh.entries.distinctBy { it.fid }.size == fresh.entries.size)
        if (review.destination == null) require(fresh.rootFid == review.before.rootFid && fresh.name == review.before.name)
        else {
            val target = review.destination
            require(target == "/" + fresh.name || fresh.entries.singleOrNull {
                it.area == fresh.name && it.path == target && it.folder } != null) { "找不到唯一目标分类：$target" }
        }
        val parents = draft.flatMap { listOfNotNull(it.source.file.parentFid,it.source.container?.fid) }.toSet()
        require(fresh.entries.filter { it.parentFid in parents }.toSet() ==
            review.before.entries.filter { it.parentFid in parents }.toSet() &&
            draft.all { it.source.container == null || it.source.container in fresh.entries }) { "源目录已变化" }
        val members = draft.flatMap { it.members } + draft.flatMap { it.sharedMembers }.distinct()
        val targets = members.map { OrganizeConflictTarget(it.target,it.file.fid) }
        val checks = if (targets.isEmpty()) emptyList() else requireNotNull(conflict(targets,fresh))
        require(checks.size == targets.size)
        val blocked = members.zip(checks).filter { it.second !in setOf(OrganizeConflictStatus.SAME_FILE,
            OrganizeConflictStatus.AVAILABLE) }.map { it.first }.toSet()
        val repeated = members.groupBy { it.file.fid }.filterValues { it.size > 1 }.keys
        val replace = mode(review.action).getJSONArray("replace")
        val allowed = List(replace.length()) { replace.getString(it) }
        val planned = members.map { it.target }.toSet()
        val byPath = fresh.entries.groupBy { it.path.substringBeforeLast('/') }
        val items = draft.map { row ->
            val work = row.workPath
            val duplicate = draft.any { other ->
                other != row && row.name.shared.metadataId == other.name.shared.metadataId &&
                    row.source.branch == other.source.branch && row.source.numbers.first <= other.source.numbers.last &&
                    other.source.numbers.first <= row.source.numbers.last &&
                    (row.name.shared.versionLabel == null || other.name.shared.versionLabel == null ||
                        row.name.shared.versionLabel == other.name.shared.versionLabel)
            }
            val existingOverlap = byPath[row.directory].orEmpty().any { other ->
                !other.folder && other.fid != row.key && ownership.video(other.name) &&
                    !(review.action == WorkTransfer.Action.SCRAPE && (draft.any {
                        it.key == other.fid && (it.option.id != row.option.id || it.source.branch != row.source.branch)
                    } || ownership.ids(other.name).singleOrNull()?.let { it != row.option.id } == true)) &&
                    index.overlaps(row,other,fresh.entries.filter { it.path == row.directory },policy.ownershipRules.identity)
            }
            val conflictReason = when {
                existingOverlap -> "已有文件编号重叠或版本不明确"
                byPath[work.substringBeforeLast('/')].orEmpty().any { other ->
                    other.folder && other.path != work && other.fid != row.rename?.fid &&
                        row.name.shared.metadataId in ownership.ids(other.name)
                } -> "同一作品已有其他目录，请核对"
                duplicate -> "编号重复或版本不明确"
                (row.members + row.sharedMembers).any { it in blocked || it.file.fid in repeated } -> "配套归属或目标冲突"
                row.rename != null && fresh.entries.any { it.path.equals(work,true) } -> "作品目录已存在"
                fresh.entries.any { entry -> (work.startsWith(entry.path + "/",true) ||
                    row.directory.equals(entry.path,true) || work.equals(entry.path,true)) &&
                    (!entry.folder || !row.directory.startsWith(entry.path)) } -> "目录路径冲突"
                else -> null
            }
            val existing = mutableListOf<String>()
            val replacements = mutableListOf<HierarchyAsset>()
            var assetConflict = false
            val missing = row.assets.mapNotNull { asset ->
                val paths = asset.paths.filter { target ->
                    val found = fresh.entries.filter { matches(it.path,target,asset) }
                    if (found.size > 1 || found.any { it.folder }) assetConflict = true
                    val present = found.singleOrNull()
                    if (present != null) {
                        existing.add(present.path)
                        if (asset.kind in allowed && asset.url != null && present.size != null &&
                            policy.assetRules.mode(review.action).existingSelected == "REPLACE")
                            replacements.add(asset.copy(paths=listOf(present.path),replace=present))
                    }
                    found.isEmpty() && planned.none { matches(it,target,asset) }
                }
                if (paths.isEmpty()) null else asset.copy(paths=paths)
            }
            row.copy(reason=conflictReason ?: if (assetConflict) "资料路径冲突" else null,
                assets=missing + replacements,existing=existing)
        }
        // Unresolved or conflicting members must never be carried by an ancestor rename.
        val unsafe = items.filter { it.rename != null }.groupBy { it.rename }.filter { (_,group) ->
            group.any { it.reason != null } || !dedicated(review,group.map { it.source })
        }.keys
        if (unsafe.isNotEmpty()) return freeze(review,choices,current,scan,conflict,dedicated)
        val safeItems = items.map { row ->
            row.copy(sharedMembers=row.sharedMembers.filter { member ->
                items.none { it.reason != null && member in it.sharedMembers }
            })
        }
        return HierarchyPlan(resolved,fresh,scope,safeItems,skipped,phases,
            policy.assetRules.mode(review.action).downloadFailure == "stop",
            review.destination != null && policy.work.route(review.action).folder == "reviewed" &&
                mode(review.action).getBoolean("carry"))
    }
}
