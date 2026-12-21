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
    val packageHash: String
) {
    private data class ActionRule(val area: String, val care: String, val episode: String)
    private fun video(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions

    fun preview(area: ScannedArea, file: ScannedCloudItem, action: WorkTransfer.Action,
                inspect: (String) -> Unit, guard: (String) -> Unit,
                filenameAnalysis: (String) -> FilenameAnalysis?,
                search: ((MovieIdentity) -> List<DiscoveryTitle>)?,
                cancelled: () -> Boolean, progress: (String) -> Unit): MediaAutoPreview {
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
        progress("准备整理计划 1/1：" + file.name)
        val eligible = file.size != null && file.size >= 0 &&
            file.path.startsWith("/${rule.area}/") &&
            file.path.split('/').none { it.startsWith(excludedPrefix) } &&
            (rule.episode != "filenameEpisodeIdentity" || MediaNaming.episodeIdentity(file.name) == null)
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
            val parsed = filenameAnalysis(file.name)?.let(ranking::fromPlugin)
            val hints = if (parsed == null || parsed.primaryTitle.contains("][")) {
                MovieOwnership.workTitle(area,file,::video)?.let { filenameAnalysis(it + ".mkv") }
                    ?.let(ranking::fromPlugin) ?: parsed
            } else parsed
            val byId = linkedMapOf<Int,DiscoveryTitle>()
            if (hints != null && search != null) {
                for (query in hints.queries) {
                    if (cancelled()) break
                    try { ranking.merge(byId,search(MovieIdentity(query,hints.year))) }
                    catch (_: Exception) { /* Retain successful terms for explicit retry. */ }
                }
            }
            if (cancelled()) result()
            else result(reviews=listOf(MediaAutoReview(file,hints,
                ranking.ordered(byId.values,hints),ranking,manual)))
        } catch (_: Exception) {
            result(listOf(file.path + "：无法识别作品"))
        }
    }

    companion object {
        const val OPERATION = "transferMovieRecognition"
        fun parse(json: String, hash: String): TransferMovieRecognitionRules {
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
                parseMovieCandidatePolicy(r.getJSONObject("search")),MovieManualSearchPolicy(min,max),hash)
        }
    }
}
