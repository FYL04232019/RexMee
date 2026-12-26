package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

internal data class IndexReview(val source: IndexedSource, val id: Int?, val options: List<CatalogOption>)
internal data class HierarchyReview(val before: ScannedArea, val rows: List<IndexReview>, val skipped: List<String>,
    val claimed: Set<String>, val batch: Boolean, val language: String,
    val identities: List<ScrapeProviderIdentity>, val epoch: Long)
internal data class HierarchyMember(val file: ScannedCloudItem, val target: String)
internal data class HierarchyAsset(val paths: List<String>, val xml: String? = null,
    val url: String? = null, val mime: String? = null) {
    val available get() = xml != null || url != null
}
internal data class HierarchyItem(val source: IndexedSource, val name: IndexedName,
    val directory: String, val rename: ScannedCloudItem?, val members: List<HierarchyMember>,
    val assets: List<HierarchyAsset>, val existing: List<String> = emptyList(),
    val reason: String? = null) {
    val key get() = source.file.fid
    val target get() = members.first().target
}
internal data class HierarchyPlan(val review: HierarchyReview, val snapshot: ScannedArea,
    val scope: Set<String>, val items: List<HierarchyItem>, val skipped: List<String>,
    val phases: List<String>) {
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
    init {
        require(data.getString("scope") == "verifiedDescendants" && data.getString("category") == "seriesRoot" &&
            data.getString("match") == "uniqueOrReviewed" && data.getString("range") == "continuous" &&
            data.getString("duplicates") == "distinctParameters" && data.getBoolean("keepExisting") &&
            data.words("join") == listOf("id","branch","leaf") &&
            data.words("sort") == listOf("work","branch","leaf","path") &&
            phases.first() == "directories" && phases.last() == "missing" &&
            phases.size == 4 && phases.toSet() == setOf("directories","members","companions","missing"))
    }
    fun discover(area: ScannedArea, selected: List<ScannedCloudItem>?, language: String,
                 identities: List<ScrapeProviderIdentity>, epoch: Long, current: () -> Boolean): HierarchyReview {
        require(area.name == data.getString("area"))
        val files = MediaAutoOrganize.selectedVideoFiles(area,selected,ownership::video).filter { index.claims(it) || it.path.startsWith("$category/") }
        val byId = area.entries.associateBy { it.fid }
        val skipped = mutableListOf<String>()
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
                val options = if (ids.isEmpty()) catalog.search(src) else emptyList()
                require(ids.isNotEmpty() || options.isNotEmpty()) { "未找到可核实作品" }
                val exact = options.singleOrNull()?.takeIf { it.title.equals(src.query,true) &&
                    (src.year == null || it.year.toInt() == src.year) }
                IndexReview(src,ids.singleOrNull() ?: exact?.id,options)
            } catch (e: Exception) {
                skipped.add(file.path + " · " + (e.message ?: "身份未核实"))
                null
            }
        }
        return HierarchyReview(area,rows,skipped,files.map { it.fid }.toSet(),
            selected == null || selected.size > 1,language,identities,epoch)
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
                    url=url?.takeIf { mime != null },mime=mime)
            } else HierarchyAsset(targets,xml=xml(spec,rows),mime=spec.getString("mime"))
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

    private fun item(review: HierarchyReview, src: IndexedSource, id: Int, dedicated: Boolean): HierarchyItem {
        val path = catalog.resolve(id,src)
        val name = index.name(src,path.root.getValue("title"),path.root.getValue("year").toInt(),id)
        val file = src.file
        val owned = companions(review.before,file)
        val parent = src.container
        val canonical = parent?.name == name.work
        val facts = mapOf("canonical" to canonical,"dedicated" to dedicated,"batch" to review.batch,
            "nested" to src.nested)
        val placement = data.rows("placements").first { rule ->
            val conditions = rule.getJSONObject("when")
            conditions.keys().asSequence().all { facts.getValue(it) == conditions.getBoolean(it) }
        }.getString("base")
        val rename = parent?.takeIf { placement == "rename" && dedicated }
        val local = file.path.substringBeforeLast('/')
        val work = when (placement) {
            "existing" -> requireNotNull(parent).path.also { require(canonical) }
            "category" -> "$category/${name.work}"
            "rename" -> requireNotNull(rename).path.substringBeforeLast('/') + "/" + name.work
            "local" -> "$local/${name.work}"
            "sibling" -> (parent?.path ?: local.substringBeforeLast('/')) + "/" + name.work
            else -> error("无法确定目标位置")
        }
        val folder = "$work/${name.branch}"
        require(folder.startsWith("/${review.before.name}/"))
        val members = listOf(HierarchyMember(file,"$folder/${name.filename}")) + owned.map {
            val suffix = it.name.drop(file.name.substringBeforeLast('.').length)
            val target = (name.filename.substringBeforeLast('.') + suffix).component()
            HierarchyMember(it,"$folder/$target")
        }
        members.forEach { guard(it.file.path); guard(it.target) }
        val assets = supplies(src,name,path,work,folder)
        assets.flatMap { it.paths }.forEach(guard)
        return HierarchyItem(src,name,folder,rename,members,assets)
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
        val dedicated = review.rows.groupBy { it.source.container }.filter { (parent,rows) ->
            parent != null && parent !in excluded && rows.map(::identity).distinct().singleOrNull() != null &&
                dedicated(review,rows.map { it.source })
        }.keys
        val draft = review.rows.mapNotNull { row ->
            check(current()) { "审核已停止" }
            try {
                val id = requireNotNull(identity(row)) { "未确认作品" }
                item(review,row.source,id,row.source.container in dedicated)
            } catch (e: Exception) {
                skipped.add(row.source.file.path + " · " + (e.message ?: "资料未核实"))
                null
            }
        }.sortedWith(compareBy({ it.name.work },{ it.source.branch },{ it.source.numbers.first },{ it.source.file.path }))
        val scope = draft.flatMap { row ->
            val source = row.source.file.path.substringBeforeLast('/')
            val after = row.rename?.let { row.directory.substringBeforeLast('/') + source.removePrefix(it.path) }
            listOfNotNull(source,row.directory,after)
        }.toSet()
        val fresh = scan(scope)
        require(fresh.complete && fresh.rootFid == review.before.rootFid && fresh.name == review.before.name)
        val parents = draft.flatMap { listOfNotNull(it.source.file.parentFid,it.rename?.fid) }.toSet()
        require(fresh.entries.filter { it.parentFid in parents }.toSet() ==
            review.before.entries.filter { it.parentFid in parents }.toSet() &&
            draft.all { it.source.container == null || it.source.container in fresh.entries }) { "源目录已变化" }
        val members = draft.flatMap { it.members }
        val targets = members.map { OrganizeConflictTarget(it.target,it.file.fid) }
        val checks = if (targets.isEmpty()) emptyList() else requireNotNull(conflict(targets,fresh))
        require(checks.size == targets.size)
        val blocked = members.zip(checks).filter { it.second !in setOf(OrganizeConflictStatus.SAME_FILE,
            OrganizeConflictStatus.AVAILABLE) }.map { it.first }.toSet()
        val repeated = members.groupBy { it.file.fid }.filterValues { it.size > 1 }.keys
        val planned = members.map { it.target.lowercase() }.toSet()
        val byPath = fresh.entries.groupBy { it.path.substringBeforeLast('/') }
        val items = draft.map { row ->
            val work = row.directory.substringBeforeLast('/')
            val duplicate = draft.any { other ->
                other != row && row.name.shared.metadataId == other.name.shared.metadataId &&
                    row.source.branch == other.source.branch && row.source.numbers.first <= other.source.numbers.last &&
                    other.source.numbers.first <= row.source.numbers.last &&
                    (row.name.shared.versionLabel == null || other.name.shared.versionLabel == null ||
                        row.name.shared.versionLabel == other.name.shared.versionLabel)
            }
            val existingOverlap = byPath[row.directory].orEmpty().any { other ->
                !other.folder && other.fid != row.key && ownership.video(other.name) &&
                    index.overlaps(row,other,fresh.entries.filter { it.path == row.directory },policy.ownershipRules.identity)
            }
            val conflictReason = when {
                existingOverlap -> "已有文件编号重叠或版本不明确"
                byPath[work.substringBeforeLast('/')].orEmpty().any { other ->
                    other.folder && other.path != work && other.fid != row.rename?.fid &&
                        row.name.shared.metadataId in ownership.ids(other.name)
                } -> "同一作品已有其他目录，请核对"
                duplicate -> "编号重复或版本不明确"
                row.members.any { it in blocked || it.file.fid in repeated } -> "配套归属或目标冲突"
                row.rename != null && fresh.entries.any { it.path.equals(work,true) } -> "作品目录已存在"
                fresh.entries.any { entry -> (work.startsWith(entry.path + "/",true) ||
                    row.directory.equals(entry.path,true) || work.equals(entry.path,true)) &&
                    (!entry.folder || !row.directory.startsWith(entry.path)) } -> "目录路径冲突"
                else -> null
            }
            val existing = mutableListOf<String>()
            val missing = row.assets.mapNotNull { asset ->
                val paths = asset.paths.filter { target ->
                    val present = fresh.entries.firstOrNull { entry ->
                        entry.path.equals(target,true) || (asset.mime != "application/xml" &&
                            entry.path.substringBeforeLast('.').equals(target.substringBeforeLast('.'),true) &&
                            policy.assetRules.imageExtension(entry.path) != null)
                    }
                    if (present != null) existing.add(present.path)
                    present == null && target.lowercase() !in planned
                }
                if (paths.isEmpty()) null else asset.copy(paths=paths)
            }
            row.copy(reason=conflictReason,assets=missing,existing=existing)
        }
        // Unresolved or conflicting members must never be carried by an ancestor rename.
        val unsafe = items.filter { it.rename != null }.groupBy { it.rename }.filter { (_,group) ->
            group.any { it.reason != null } || !dedicated(review,group.map { it.source })
        }.keys
        if (unsafe.isNotEmpty()) return freeze(review,choices,current,scan,conflict,dedicated)
        return HierarchyPlan(review,fresh,scope,items,skipped,phases)
    }
}
