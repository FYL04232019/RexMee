package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

/** Closed MO recognition operation. Absence is an upgrade condition, never a default policy. */
internal class WorkRecognition(spec: JSONObject) {
    val excluded = Regex(spec.getString("exclude").also { require(it.length in 1..512) })
    private val ignore = Regex(spec.getString("comparable").also { require(it.length in 1..128) })
    init {
        require(spec.get("revision") == 1 && spec.words("priority") ==
            listOf("tmdb","imdb","titleYear","ownedParent") && spec.getString("conflict") == "skip" &&
            spec.getString("unknown") == "review" && spec.getString("context") == "singleVideo" &&
            spec.getString("idSource") == "filenameProfile" &&
            spec.words("reuse") == listOf("type","id","query","year"))
    }

    fun related(file: AutoMovieSearchHints, parent: AutoMovieSearchHints): Boolean {
        if (file.year != 0 && parent.year != 0 && file.year != parent.year) return false
        fun key(value: String) = ignore.replace(value,"").lowercase()
        return parent.queries.any { p -> key(p).isNotEmpty() && file.queries.any { key(it) == key(p) } }
    }

    fun resolve(native: Set<Int>, external: Set<String>, find: (String) -> Int): Int? {
        require(native.size <= 1 && external.size <= 1 && native.all { it > 0 }) { "作品 ID 冲突" }
        val direct = native.singleOrNull()
        val mapped = external.singleOrNull()?.let(find)
        require(mapped == null || mapped > 0 && (direct == null || mapped == direct)) { "TMDB 与 IMDb 身份冲突" }
        return direct ?: mapped
    }
}

/** Lifetime is one read-only task. Results, including empty pages, never become bindings. */
internal class MovieRequests(
    private val search: ((MovieIdentity) -> List<DiscoveryTitle>)?,
    private val find: (String) -> Int = { error("请更新并配置 TMDB 后核实 IMDb 身份") }
) {
    private val results = mutableMapOf<MovieIdentity,List<DiscoveryTitle>>()
    private val external = mutableMapOf<String,Int>()
    fun mapId(id: String) = external.getOrPut(id) { find(id) }

    private val inputs = mutableMapOf<String,FilenameAnalysis?>()
    fun analyze(name: String, parse: (String) -> FilenameAnalysis?): FilenameAnalysis? {
        if (!inputs.containsKey(name)) inputs[name] = parse(name)
        return inputs[name]
    }

    fun identity(area: ScannedArea, file: ScannedCloudItem, ownership: MovieOwnership,
                 native: Int?, parse: (String) -> FilenameAnalysis?): Int? {
        val data = analyze(file.name,parse)?.work
        val parent = ownership.searchParent(area,file)
        val context = parent?.let { analyze(it.name + "." + ownership.fallbackSearchExtension,parse)?.work }
        return ownership.recognition.resolve(setOfNotNull(native) + data?.tmdb.orEmpty() + context?.tmdb.orEmpty(),
            data?.imdb.orEmpty() + context?.imdb.orEmpty(),::mapId)
    }

    fun review(area: ScannedArea, file: ScannedCloudItem, ownership: MovieOwnership,
               ranking: MovieCandidatePolicy, analysis: (String) -> FilenameAnalysis?,
               cancelled: () -> Boolean, manual: MovieManualSearchPolicy? = null): MediaAutoReview {
        val parsed = analyze(file.name,analysis)?.let(ranking::fromPlugin)
        val byId = linkedMapOf<Int,DiscoveryTitle>()
        var failure: String? = null
        val attempted = mutableSetOf<MovieIdentity>()
        fun query(hints: AutoMovieSearchHints): Boolean {
            if (search == null) return false
            for (title in hints.queries) {
                if (cancelled()) break
                val key = MovieIdentity(title,hints.year)
                if (!attempted.add(key)) continue
                val page = try { results.getOrPut(key) { search.invoke(key) } }
                    catch (e: DiscoveryException) { failure = e.searchReason(); break }
                ranking.merge(byId,page)
                if (ranking.uniqueExact(byId.values,hints) != null) return true
            }
            return false
        }
        var evidence = parsed
        if ((parsed == null || !query(parsed)) && !cancelled()) {
            val parent = ownership.searchParent(area,file)
            if (parent != null) {
                val candidate = analyze(parent.name + "." + ownership.fallbackSearchExtension,analysis)?.let(ranking::fromPlugin)
                if (candidate != null && ownership.related(parent.name,file,parsed,candidate)) {
                    val context = candidate.copy(sourceFilename=file.name,
                        year=candidate.year.takeIf { it != 0 } ?: parsed?.year ?: 0,
                        directoryEvidence=parent.path)
                    if (query(context) || byId.isEmpty() || parsed == null) evidence = context
                }
            }
        }
        return MediaAutoReview(file,evidence,ranking.ordered(byId.values,evidence),ranking,manual,failure)
    }
}
