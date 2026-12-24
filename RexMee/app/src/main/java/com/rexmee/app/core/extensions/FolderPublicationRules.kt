package com.rexmee.app.core.extensions

import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import org.json.JSONObject
import java.util.Locale

/** Interpreter for the separately signed discovery rule. The host supplies complete
 * directory inventories, never file bodies. Discovery does not change execution scope. */
internal class FolderPublicationRules private constructor(val packageHash: String) {
    fun discover(folder: ScannedCloudItem, recognition: TransferMovieRecognitionRules,
                 scan: (Boolean) -> ScannedArea,
                 cancelled: () -> Boolean,
                 filenameAnalysis: (String) -> FilenameAnalysis?): List<FolderPublicationScope> {
        require(recognition.packageHash == packageHash)
        fun fresh(descend: Boolean): ScannedArea {
            check(!cancelled()) { "预览已停止" }
            val area = scan(descend)
            check(area.complete && !cancelled()) { area.message }
            return area
        }
        val first = fresh(false)
        val direct = FolderPublicationScope.checkedRows(first, folder)
        // A same-level video (including episodes) keeps the original boundary.
        if (recognition.hasVideos(direct))
            return recognition.folderCandidates(first, folder, filenameAnalysis)
        val expanded = fresh(true)
        require(FolderPublicationScope.checkedRows(expanded, folder) == direct) {
            "选中目录成员已变化，请重新审核"
        }
        val descendants = expanded.entries.filter { it.folder && it.path.startsWith(folder.path + "/") }
        // Validate all listed descendant identities; never use siblings/ancestors as candidates.
        require(descendants.all { it.path in expanded.listedPaths || expanded.recursive }) {
            "选中目录清单不完整"
        }
        val byParent = expanded.entries.groupBy { it.parentFid }
        val movieFolders = descendants.filter { recognition.hasMovies(byParent[it.fid].orEmpty()) }
        require(movieFolders.isNotEmpty()) {
            if (descendants.any { recognition.hasVideos(byParent[it.fid].orEmpty()) })
                "选中目录为剧集，请沿现有剧集入口上架"
            else "选中目录及子目录没有正片"
        }
        val scopes = movieFolders.sortedBy { it.path.lowercase(Locale.ROOT) }.flatMap { parent ->
            check(!cancelled()) { "预览已停止" }
            recognition.folderCandidates(expanded, parent, filenameAnalysis)
        }
        check(!cancelled()) { "预览已停止" }
        return scopes
    }

    companion object {
        const val OPERATION = "folderPublication"
        fun parse(json: String, hash: String): FolderPublicationRules {
            val r = JSONObject(json)
            val fields = mapOf("operation" to OPERATION, "area" to "Library",
                "selection" to "directFirstOtherwiseVerifiedDescendants", "candidate" to "actualParent",
                "multiple" to "explicit", "episode" to "existingSeriesEntry",
                "inventory" to "complete", "execution" to "existingWorkReview")
            require(r.keys().asSequence().toSet() == fields.keys + setOf("schemaVersion","contentRead") &&
                r.get("schemaVersion") == 1 && r.get("contentRead") == false &&
                fields.all { (k,v) -> r.get(k) == v }) { "不支持的整夹上架规则，请更新插件" }
            return FolderPublicationRules(hash)
        }
    }
}
