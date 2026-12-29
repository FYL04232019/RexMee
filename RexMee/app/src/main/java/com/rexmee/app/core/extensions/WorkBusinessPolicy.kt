package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import java.util.Locale

/** Verified recipe parameters and interpreters. No bundled defaults. All facts are
 * file names, directory listing metadata and user-approved TMDB data, never cloud bytes. */
internal class WorkBusinessPolicy private constructor(
    val packageHash: String,
    val work: WorkPlanPolicy,
    val ownershipRules: Ownership,
    val companionRules: Companions,
    val assetRules: Assets,
    val directory: DirectoryPolicy
) {
    data class Ownership(
        val identity: Regex, val canonical: Regex, val reviewIdentity: Regex,
        val artwork: Regex, val subtitle: Regex, val excludedTitle: Regex,
        val titleEvidence: Set<String>, val linkedIdArea: String,
        val allowParentIdAreas: Set<String>, val exclusiveWithoutId: Boolean,
        val originalTitleRequired: Regex, val originalTitleExcluded: Regex,
        val videoExtensions: Set<String>, val videoFolderSeparators: List<String>,
        val nfoName: String, val artworkKeys: List<String>, val fallbackSearchExtension: String,
        val recognition: WorkRecognition
    )
    data class Companions(
        val candidateAreas: Set<String>, val libraryRequiresIdentity: Boolean,
        val priority: List<String>, val order: List<MediaSidecarKind>,
        val artworkKinds: Map<String,MediaSidecarKind>, val language: Regex,
        val maxTags: Int, val defaultLanguage: String, val sanitizeBase: Regex,
        val maxBase: Int, val defaultBase: String, val maxName: Int,
        val templates: Map<MediaSidecarKind,String>,
        val reviewActions: Set<WorkTransfer.Action>, val autoSelectActions: Set<WorkTransfer.Action>
    )
    data class AssetMode(val existingSelected: String, val missingUnavailable: String,
                         val downloadFailure: String, val requireDetails: Boolean)
    data class Assets(val modes: Map<WorkTransfer.Action,AssetMode>,
                      val imageExtensions: Set<String>, val extensionAliases: Map<String,String>,
                      val defaultImageExtension: String) {
        fun mode(action: WorkTransfer.Action) = modes.getValue(action)
        fun imageExtension(url: String): String? {
            val raw = url.substringAfterLast('.').lowercase(Locale.ROOT)
            return (extensionAliases[raw] ?: raw).takeIf { it in imageExtensions }
        }
    }
    val ownership = MovieOwnership(ownershipRules,work.protectedCategories,directory)
    val companions = MediaSidecarPlanner(ownership,companionRules,packageHash)

    fun reviewedCompanions(action: WorkTransfer.Action) = action in companionRules.reviewActions
    fun automaticallySelected(action: WorkTransfer.Action) = action in companionRules.autoSelectActions

    // All plans use the same package snapshot for every interpreter.
    companion object {
        const val OPERATION = "workBusiness"
        fun parse(json: String, hash: String, work: WorkPlanPolicy, directoryJson: String): WorkBusinessPolicy {
            require(hash == work.packageHash)
            val r = JSONObject(json)
            fun keys(o: JSONObject, expected: Set<String>) {
                require(o.keys().asSequence().toSet() == expected) { "作品业务规则字段不受支持" }
            }
            fun string(o: JSONObject,key:String): String {
                require(o.get(key) is String)
                return o.getString(key).also { require(it.isNotEmpty() && it.length <= 512) }
            }
            fun strings(o: JSONObject,key:String): List<String> {
                val a = o.getJSONArray(key)
                require(a.length() in 1..48)
                return (0 until a.length()).map {
                    require(a.get(it) is String)
                    a.getString(it).also { v -> require(v.isNotEmpty() && v.length <= 160) }
                }.also { require(it.distinct().size == it.size) }
            }
            fun bool(o: JSONObject,key:String): Boolean {
                require(o.get(key) is Boolean)
                return o.getBoolean(key)
            }
            fun int(o: JSONObject,key:String,max:Int): Int {
                require(o.get(key) is Int)
                return o.getInt(key).also { require(it in 1..max) }
            }
            fun rx(o: JSONObject,key:String,ignore:Boolean=false): Regex =
                if (ignore) Regex(string(o,key),RegexOption.IGNORE_CASE) else Regex(string(o,key))
            fun fixedName(v:String) = v.also { require(it.matches(Regex("[a-z][a-z0-9._-]{0,63}"))) }
            keys(r,setOf("schemaVersion","ownership","companions","assets"))
            require(r.get("schemaVersion")==1)
            val o=r.getJSONObject("ownership")
            require(o.has("recognition")) { "请从官方目录更新 Media Organizer 至 1.16.0" }
            keys(o,setOf("recognition","identity","canonical","reviewIdentity","artwork","subtitle","excludedTitle",
                "titleEvidence","linkedIdArea","allowParentIdAreas","exclusiveWithoutId","originalTitleRequired",
                "originalTitleExcluded","videoExtensions","videoFolderSeparators","nfoName","artworkKeys","fallbackSearchExtension"))
            val evidence=strings(o,"titleEvidence").toSet()
            require(evidence.all { it in setOf("exact","bracket","yearPrefix","parsedTitle") })
            val artworkKeys=strings(o,"artworkKeys").map(::fixedName)
            val ownership=Ownership(rx(o,"identity",true),rx(o,"canonical"),rx(o,"reviewIdentity"),
                rx(o,"artwork",true),rx(o,"subtitle",true),rx(o,"excludedTitle"),evidence,
                string(o,"linkedIdArea"),strings(o,"allowParentIdAreas").toSet(),bool(o,"exclusiveWithoutId"),
                rx(o,"originalTitleRequired"),rx(o,"originalTitleExcluded"),
                strings(o,"videoExtensions").map(::fixedName).toSet(),strings(o,"videoFolderSeparators"),
                fixedName(string(o,"nfoName")),artworkKeys,fixedName(string(o,"fallbackSearchExtension")),
                WorkRecognition(o.getJSONObject("recognition")))
            require(ownership.linkedIdArea in setOf("Library","Media") &&
                ownership.allowParentIdAreas.all { it in setOf("Library","Media") })
            val c=r.getJSONObject("companions")
            keys(c,setOf("candidateAreas","libraryRequiresIdentity","priority","order","artworkKinds",
                "language","maxTags","defaultLanguage","sanitizeBase","maxBase","defaultBase","maxName",
                "templates","reviewActions","autoSelectActions"))
            val priority=strings(c,"priority")
            require(priority.toSet()==setOf("NFO","SUBTITLE","ARTWORK","OTHER") && priority.last()=="OTHER")
            val order=strings(c,"order").map(MediaSidecarKind::valueOf)
            require(order.toSet()==MediaSidecarKind.entries.toSet())
            val kinds=c.getJSONObject("artworkKinds")
            keys(kinds,artworkKeys.toSet())
            val artKinds=artworkKeys.associateWith { MediaSidecarKind.valueOf(string(kinds,it)) }
            require(artKinds.values.all { it in setOf(MediaSidecarKind.POSTER,MediaSidecarKind.BACKDROP) })
            val t=c.getJSONObject("templates")
            keys(t,MediaSidecarKind.entries.map { it.name }.toSet())
            val variables=Regex("\\{(?:videoStem|language|extension|originalBase)\\}")
            val templates=MediaSidecarKind.entries.associateWith {
                string(t,it.name).also { template ->
                    require(variables.replace(template,"x").matches(Regex("[a-zA-Z0-9._-]+")))
                }
            }
            val companions=Companions(strings(c,"candidateAreas").toSet(),bool(c,"libraryRequiresIdentity"),
                priority,order,artKinds,rx(c,"language"),int(c,"maxTags",20),fixedName(string(c,"defaultLanguage")),
                rx(c,"sanitizeBase"),int(c,"maxBase",240),fixedName(string(c,"defaultBase")),int(c,"maxName",240),
                templates,strings(c,"reviewActions").map(WorkTransfer.Action::valueOf).toSet(),
                strings(c,"autoSelectActions").map(WorkTransfer.Action::valueOf).toSet())
            require(companions.candidateAreas.all { it in setOf("Library","Media") } &&
                companions.autoSelectActions.all { it in companions.reviewActions })
            val a=r.getJSONObject("assets")
            keys(a,setOf("modes","imageExtensions","extensionAliases","defaultImageExtension"))
            val mr=a.getJSONObject("modes")
            keys(mr,WorkTransfer.Action.entries.map { it.name }.toSet())
            val modes=WorkTransfer.Action.entries.associateWith { action ->
                val v=mr.getJSONObject(action.name)
                keys(v,setOf("existingSelected","missingUnavailable","downloadFailure","requireDetails"))
                AssetMode(string(v,"existingSelected"),string(v,"missingUnavailable"),
                    string(v,"downloadFailure"),bool(v,"requireDetails")).also {
                    require(it.existingSelected in setOf("REPLACE","REJECT","RETAIN") &&
                        it.missingUnavailable in setOf("UNAVAILABLE","REJECT") &&
                        it.downloadFailure in setOf("continue","stop"))
                }
            }
            val imageExtensions=strings(a,"imageExtensions").map(::fixedName).toSet()
            val aliases=a.getJSONObject("extensionAliases")
            val aliasMap=aliases.keys().asSequence().associateWith {
                fixedName(it); fixedName(string(aliases,it)).also { v -> require(v in imageExtensions) }
            }
            val assets=Assets(modes,imageExtensions,aliasMap,fixedName(string(a,"defaultImageExtension")))
            require(assets.defaultImageExtension in imageExtensions)
            return WorkBusinessPolicy(hash,work,ownership,companions,assets,
                DirectoryPolicy.parse(JSONObject(directoryJson),work,ownership))
        }
    }
}
