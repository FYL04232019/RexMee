package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/** Interpreter for the signed, read-only organizer preview operation. No default recipe. */
internal class OrganizePreviewRules private constructor(
    private val area: String, private val extensions: Set<String>, private val excludedPrefix: String,
    private val rootCategories: Set<String>, private val ranking: MovieCandidatePolicy,
    val packageHash: String
) {
    private fun video(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions

    private fun eligible(file: ScannedCloudItem) = file.area == area && !file.folder &&
        file.size != null && file.size >= 0 && file.path.startsWith("/$area/") &&
        file.path.split('/').none { it.startsWith(excludedPrefix) } &&
        video(file.name) && MediaNaming.episodeIdentity(file.name) == null

    private fun identity(media: ScannedArea, file: ScannedCloudItem): Int? {
        val parent = media.entries.singleOrNull { it.folder && it.fid == file.parentFid }
        val root = file.parentFid == media.rootFid || parent == null ||
            (parent.parentFid == media.rootFid && parent.name.lowercase(Locale.ROOT) in rootCategories)
        val hints = MovieOwnership.ids(file.name).toMutableSet()
        if (!root && media.entries.count { !it.folder && it.parentFid == file.parentFid && video(it.name) } == 1)
            hints.addAll(MovieOwnership.ids(requireNotNull(parent).name))
        require(hints.size <= 1) { "源文件与作品夹身份不一致" }
        require(hints.all { it > 0 }) { "无效作品 ID" }
        return hints.singleOrNull()
    }

    fun preview(media: ScannedArea, selectedResources: List<ScannedCloudItem>?,
                guard: (String) -> Unit, filenameAnalysis: (String) -> FilenameAnalysis?,
                identified: (ScannedCloudItem,Int) -> MediaAutoItem,
                search: ((MovieIdentity) -> List<DiscoveryTitle>)?,
                cancelled: () -> Boolean, progress: (String) -> Unit): MediaAutoPreview {
        require(media.name == area && media.complete && media.rootFid != null &&
            (selectedResources != null || media.recursive)) { "必须完整读取本次整理范围" }
        val directFile = selectedResources?.singleOrNull()?.folder == false
        val files = MediaAutoOrganize.selectedVideoFiles(media,selectedResources,::video)
        val choices = mutableListOf<MediaAutoItem>()
        val skipped = mutableListOf<String>()
        val reviews = mutableListOf<MediaAutoReview>()
        for ((index,file) in files.withIndex()) {
            if (cancelled()) break
            progress("准备整理计划 ${index + 1}/${files.size}：${file.name}")
            try { guard(file.path) } catch (e: LibraryCareBlocked) {
                skipped.add(file.path + "：" + e.detail)
                continue
            }
            if (!eligible(file) || (directFile && MediaDirectoryRules.episode(file.name) != null)) {
                skipped.add(file.path + "：非安全单部电影，需人工处理")
                continue
            }
            try {
                val id = identity(media,file)
                if (id != null) {
                    choices.add(identified(file,id))
                    continue
                }
            } catch (e: Exception) {
                skipped.add(file.path + "：" + (e.message ?: "作品身份无法确认"))
                continue
            }
            try {
                val parsed = filenameAnalysis(file.name)?.let(ranking::fromPlugin)
                val hints = if (parsed == null || parsed.primaryTitle.contains("][")) {
                    MovieOwnership.workTitle(media,file)?.let { filenameAnalysis(it + ".mkv") }
                        ?.let(ranking::fromPlugin) ?: parsed
                } else parsed
                val byId = linkedMapOf<Int,DiscoveryTitle>()
                if (hints != null && search != null) {
                    for (query in hints.queries) {
                        if (cancelled()) break
                        try { ranking.merge(byId,search(MovieIdentity(query,hints.year))) }
                        catch (_: Exception) { /* Retain valid results for explicit dialog retry. */ }
                    }
                }
                if (cancelled()) break
                reviews.add(MediaAutoReview(file,hints,ranking.ordered(byId.values,hints),ranking))
            } catch (_: Exception) { skipped.add(file.path + "：无法识别作品") }
        }
        if (selectedResources != null) {
            for (item in selectedResources.filter { !it.folder && !video(it.name) })
                skipped.add(item.path + "：不是受支持的视频文件")
            if (files.isEmpty()) skipped.add("选中范围内没有可整理的电影视频")
        }
        return MediaAutoPreview(choices,skipped,files.size,false,reviews,organizePreviewHash=packageHash)
    }

    companion object {
        const val OPERATION = "organizePreview"
        fun parse(json: String, hash: String): OrganizePreviewRules {
            val r = JSONObject(json)
            fun JSONObject.strings(key: String): Set<String> {
                val items = getJSONArray(key)
                val values = (0 until items.length()).map(items::getString)
                require(values.isNotEmpty() && values.size == values.toSet().size &&
                    values.all { it.isNotBlank() && it.length <= 32 })
                return values.toSet()
            }
            require(r.keys().asSequence().toSet() == setOf("schemaVersion","operation","area","selection",
                "extensions","excludedPrefix","episode","order","identity","search"))
            require(r.getInt("schemaVersion") == 1 && r.getString("operation") == OPERATION &&
                r.getString("area") == "Media" && r.getString("selection") == "verifiedDescendants" &&
                r.getString("episode") == "filenameEpisodeIdentity" && r.getString("order") == "pathIgnoreCase")
            val extensions = r.strings("extensions")
            require(extensions.all { it.matches(Regex("[a-z0-9]{1,8}")) })
            val prefix = r.getString("excludedPrefix")
            require(prefix.isNotBlank() && '/' !in prefix)
            val identity = r.getJSONObject("identity")
            require(identity.keys().asSequence().toSet() == setOf("mode","rootCategories","conflict","known","unknown") &&
                identity.getString("mode") == "fileAndUniqueParent" &&
                identity.getString("conflict") == "skip" && identity.getString("known") == "detail" &&
                identity.getString("unknown") == "review")
            val ranking = parseMovieCandidatePolicy(r.getJSONObject("search"))
            return OrganizePreviewRules(r.getString("area"),extensions,prefix,identity.strings("rootCategories"),ranking,hash)
        }
    }
}

/** Shared declarative candidate-policy interpreter. No default recipe. */
internal fun parseMovieCandidatePolicy(search: JSONObject): MovieCandidatePolicy {
    fun JSONObject.number(key: String, range: IntRange): Int = getInt(key).also { require(it in range) }
    require(search.keys().asSequence().toSet() == setOf("minYear","maxYear","maxTerms","maxTermLength",
        "parentFallback","queryYear","candidateType","maxCandidates","titleWeight","yearExact","yearAdjacent",
        "sequelMatch","sequelMismatch","sequelMissing","selection","retry","unconfirmed") &&
        search.getString("parentFallback") == "missingOrBracketed" && search.getString("queryYear") == "hintOnly" &&
        search.getString("candidateType") == "movie" &&
        search.getString("selection") == "singleOrExplicit" && search.getString("retry") == "retainValid" &&
        search.getString("unconfirmed") == "skip")
    val min = search.number("minYear",1900..2099)
    val max = search.number("maxYear",min..2099)
    return MovieCandidatePolicy(min,max,search.number("maxTerms",1..16),
        search.number("maxTermLength",1..180),search.getString("candidateType"),
        search.number("maxCandidates",1..100),search.number("titleWeight",0..100),
        search.number("yearExact",0..100),search.number("yearAdjacent",0..100),
        search.number("sequelMatch",0..100),search.number("sequelMismatch",-100..0),
        search.number("sequelMissing",-100..0))
}
