package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/** Read-only interpreter for a verified single-file publication/return recognition recipe.
 * Known IDs, series, folder transfer and approved execution are owned by WorkSession.
 */
internal class TransferMovieRecognitionRules private constructor(
    private val actions: Map<WorkTransfer.Action, ActionRule>,
    private val extensions: Set<String>,
    private val excludedPrefix: String,
    private val ranking: MovieCandidatePolicy,
    private val manual: MovieManualSearchPolicy,
    val packageHash: String, private val ownership: MovieOwnership
) {
    private data class ActionRule(val area: String, val care: String, val episode: String)
    private fun video(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions

    fun preview(area: ScannedArea, file: ScannedCloudItem, action: WorkTransfer.Action,
                inspect: (String) -> Unit, guard: (String) -> Unit,
                filenameAnalysis: (String) -> FilenameAnalysis?,
                search: ((MovieIdentity) -> List<DiscoveryTitle>)?,
                cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit,
                requests: MovieRequests = MovieRequests(search),
                identified: ((ScannedCloudItem,Int) -> MediaAutoItem)? = null): MediaAutoPreview {
        val rule = requireNotNull(actions[action]) { "不支持此影片识别操作" }
        // Scope and object identity are host preconditions, not candidate rules.
        require(area.name == rule.area && area.complete && area.rootFid != null &&
            !file.folder && area.readable(file) &&
            (area.recursive || MediaDirectoryRules.parentPath(file.path) in area.listedPaths) &&
            area.entries.map { it.fid }.distinct().size == area.entries.size) { "选中资源与完整扫描不一致" }
        fun result(skipped: List<String> = emptyList(), reviews: List<MediaAutoReview> = emptyList(),
                   inspected: Int = 1) =
            MediaAutoPreview(emptyList(),skipped,inspected,false,reviews,
                transferRecognitionHash=packageHash)
        if (!video(file.name)) return result(listOf(file.path + "：不是受支持的视频文件",
            "选中范围内没有可整理的电影视频"),inspected=0)
        if (cancelled()) return result()
        progress(ExecutionStage("准备整理计划：" + file.name, ObjectPosition(1, 1)))
        val eligible = !ownership.recognition.excluded.containsMatchIn(file.name) && file.size != null && file.size >= 0 &&
            file.path.startsWith("/${rule.area}/") &&
            file.path.split('/').none { it.startsWith(excludedPrefix) } &&
            (rule.episode != "filenameEpisodeIdentity" || !ownership.directory.filenameEpisode(file.name))
        if (rule.care == "guard") {
            try { guard(file.path) } catch (e: LibraryCareBlocked) {
                return result(listOf(file.path + "：" + e.detail))
            }
            if (!eligible) return result(listOf(file.path + "：非安全单部电影，需人工处理"))
        } else {
            require(eligible) { "选中资源不是安全的单部电影" }
            inspect(file.path)
        }
        return try {
            val id = requests.identity(area,file,ownership,null,filenameAnalysis)
            if (cancelled()) result()
            else if (id != null) result().copy(items=listOf(requireNotNull(identified) { "请核对作品 ID" }(file,id)))
            else {
                val review = requests.review(area,file,ownership,ranking,filenameAnalysis,cancelled,manual)
                if (cancelled()) result() else result(reviews=listOf(review))
            }
        } catch (e: Exception) {
            result(listOf(file.path + "：" + (e.message ?: "无法识别作品")))
        }
    }

    internal fun hasVideos(rows: Collection<ScannedCloudItem>) = rows.any { !it.folder && video(it.name) }

    internal fun hasMovies(rows: Collection<ScannedCloudItem>) = rows.any {
        !it.folder && video(it.name) && !ownership.directory.filenameEpisode(it.name)
    }

    /** Resolve the selected folder to work candidates using this signed recipe's
     * supported videos and filename identity hints. Recognition still receives a
     * verified single representative; versions of a known work stay together.
     * No descendants or episode files enter the movie candidate set.
     */
    fun folderCandidates(area: ScannedArea, folder: ScannedCloudItem,
                         filenameAnalysis: (String) -> FilenameAnalysis?): List<FolderPublicationScope> {
        val rows = FolderPublicationScope.checkedRows(area, folder)
        val videos = rows.filter { !it.folder && video(it.name) }
        require(videos.isNotEmpty()) { "选中目录没有同层正片" }
        val movies = videos.filter { !ownership.recognition.excluded.containsMatchIn(it.name) && !ownership.directory.filenameEpisode(it.name) }
        require(movies.isNotEmpty()) { "选中目录为剧集，请沿现有剧集入口上架；未扩大扫描范围" }
        require(movies.all { it.size != null && it.size >= 0 &&
            it.path.split('/').none { segment -> segment.startsWith(excludedPrefix) } }) {
            "选中目录包含未核实的正片"
        }
        data class Identity(val source: ScannedCloudItem, val id: Int?, val hint: String?, val external: String?)
        val identities = movies.map { file ->
            val ids = ownership.ids(file.name)
            require(ids.size <= 1 && ids.all { it > 0 }) { "正片作品 ID 冲突：" + file.name }
            val parsed = if (movies.size == 1) null else filenameAnalysis(file.name)
            val external = parsed?.work?.imdb.orEmpty()
            require(external.size <= 1) { "IMDb 身份冲突" }
            val hint = parsed?.let(ranking::fromPlugin)
                ?.takeIf { it.year != 0 }?.let {
                    it.primaryTitle.trim().lowercase(Locale.ROOT) + "|" + it.year
                }
            Identity(file, ids.singleOrNull(), hint,external.singleOrNull())
        }
        val parentIds = ownership.ids(folder.name)
        require(parentIds.size <= 1 && parentIds.all { it > 0 }) { "作品夹 ID 冲突" }
        val groups = identities.groupBy { identity ->
            val matching = identity.hint?.let { hint ->
                identities.filter { it.hint == hint && it.external == identity.external }.mapNotNull { it.id }.distinct()
            }.orEmpty()
            val id = identity.id ?: matching.singleOrNull()
            when {
                identity.external != null -> "imdb:${identity.external}:$id"
                id != null -> "id:$id"
                matching.size > 1 -> "file:" + identity.source.fid
                identity.hint != null -> "hint:" + identity.hint
                else -> "file:" + identity.source.fid
            }
        }
        return groups.values.map { group ->
            val versions = group.map { it.source }.sortedBy { it.path.lowercase(Locale.ROOT) }
            val ids = group.mapNotNull { it.id }.toSet()
            val allVideos = videos.toSet() == versions.toSet()
            val id = if (allVideos) (ids + parentIds).also {
                require(it.size <= 1) { "源文件与作品夹身份不一致" }
            }.singleOrNull() else ids.singleOrNull()
            val representative = group.firstOrNull { it.id != null }?.source ?: versions.first()
            FolderPublicationScope(folder, rows, representative, versions, id, allVideos, packageHash)
        }.sortedBy { it.representative.path.lowercase(Locale.ROOT) }
    }

    companion object {
        const val OPERATION = "transferMovieRecognition"
        fun parse(json: String, hash: String, ownership: MovieOwnership): TransferMovieRecognitionRules {
            val r = JSONObject(json)
            require(r.keys().asSequence().toSet() == setOf("schemaVersion","operation","selection",
                "actions","extensions","excludedPrefix","search","manual"))
            require(r.getInt("schemaVersion") == 1 && r.getString("operation") == OPERATION &&
                r.getString("selection") == "verifiedSingleFile")
            val actions = r.getJSONObject("actions")
            require(actions.keys().asSequence().toSet() == setOf("publish","return"))
            fun action(key: String, area: String, care: String, episode: String): ActionRule {
                val a = actions.getJSONObject(key)
                require(a.keys().asSequence().toSet() == setOf("area","care","episode"))
                require(a.getString("area") == area && a.getString("care") == care &&
                    a.getString("episode") == episode)
                return ActionRule(a.getString("area"),a.getString("care"),a.getString("episode"))
            }
            val supported = mapOf(
                WorkTransfer.Action.PUBLISH to action("publish","Library","inspect","handledByWorkSession"),
                WorkTransfer.Action.RETURN to action("return","Media","guard","filenameEpisodeIdentity"))
            val entries = r.getJSONArray("extensions")
            val extensions = (0 until entries.length()).map(entries::getString)
            require(extensions.isNotEmpty() && extensions.size == extensions.toSet().size &&
                extensions.all { it.matches(Regex("[a-z0-9]{1,8}")) })
            val prefix = r.getString("excludedPrefix")
            require(prefix.isNotBlank() && '/' !in prefix)
            val manual = r.getJSONObject("manual")
            require(manual.keys().asSequence().toSet() == setOf("minLength","maxLength","queryYear","merge","selection") &&
                manual.getString("queryYear") == "hintOnly" && manual.getString("merge") == "retainValid" &&
                manual.getString("selection") == "singleOrExplicit")
            val min = manual.getInt("minLength")
            val max = manual.getInt("maxLength")
            require(min in 1..180 && max in min..180)
            return TransferMovieRecognitionRules(supported,extensions.toSet(),prefix,
                parseMovieCandidatePolicy(r.getJSONObject("search")),MovieManualSearchPolicy(min,max),hash,ownership)
        }
    }
}
