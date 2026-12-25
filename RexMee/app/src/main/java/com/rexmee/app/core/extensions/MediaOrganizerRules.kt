package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryCareBlocked
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.MediaNaming
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.QuarkDrivePage
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.QuarkFileMove
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkMovieOrganizer
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.MediaDirectoryRules
import org.json.JSONObject

/** Declarative single-file publication recipe. Cloud operations are dispatched by the host. */
internal class MediaOrganizerRules private constructor(
    val workEnabled: Boolean,
    val packageHash: String,
    val sourceArea: String,
    val targetArea: String,
    val driveProvider: String,
    val extensions: Set<String>,
    private val prefixes: Map<LibraryCareState, String>
) {
    fun effective(path: String): LibraryCareInfo {
        var result = LibraryCareInfo(LibraryCareState.NORMAL, "普通")
        var position = ""
        for (segment in path.split('/').filter { it.isNotEmpty() }) {
            position += "/" + segment
            var rest = segment
            while (true) {
                val prefix = prefixes.entries.firstOrNull { rest.startsWith(it.value) } ?: break
                if (prefix.key.ordinal >= result.state.ordinal)
                    result = LibraryCareInfo(prefix.key, prefix.value.trim() + " 生效于 " + position, position)
                rest = rest.removePrefix(prefix.value)
            }
        }
        return result
    }

    fun guardPath(path: String) {
        val info = effective(path)
        if (info.state != LibraryCareState.NORMAL) throw LibraryCareBlocked(info.reason)
    }

    fun markedName(name: String, state: LibraryCareState): String {
        var body = name
        while (true) {
            val prefix = prefixes.values.firstOrNull { body.startsWith(it) } ?: break
            body = body.removePrefix(prefix)
        }
        require(body.isNotBlank() && body !in setOf(".", "..") && '/' !in body && '\\' !in body)
        return prefixes[state].orEmpty() + body
    }

    data class MarkResult(val message: String, val verified: ScannedCloudItem? = null)

    fun markCloudName(file: ScannedCloudItem, state: LibraryCareState, confirmed: Boolean,
        cookie: String?, agent: String?, reader: (String, Int, String?, String?) -> QuarkDrivePage,
        current: () -> Boolean): MarkResult {
        val parent = MediaDirectoryRules.parentPath(file.path)
        require(file.path == parent + "/" + file.name && parent.startsWith("/" + file.area))
        val name = markedName(file.name, state)
        val target = parent + "/" + name
        fun read(): List<ScannedCloudItem> {
            val area = QuarkDualLibraryScanner.scanPaths(file.area, setOf(parent), emptySet(),
                cookie, agent, reader = reader)
            check(area.complete) { "无法核实父目录，请刷新" }
            return area.entries.filter { it.parentFid == file.parentFid }
        }
        fun arrived(rows: List<ScannedCloudItem>) = rows.singleOrNull { it.fid == file.fid } ==
            file.copy(name = name, path = target) && rows.count { it.name.equals(name, true) } == 1
        val gate = QuarkMoveGate
        synchronized(gate.monitor) {
            check(!gate.active) { "已有网盘操作正在执行" }
            gate.active = true
        }
        try {
            val rows = read()
            if (arrived(rows)) return MarkResult("已在目标位置，未重复改名", rows.single { it.fid == file.fid })
            check(rows.singleOrNull { it.fid == file.fid } == file) { "来源已变化，请刷新" }
            check(rows.none { it.name.equals(name, true) }) { "目标存在同名项，未改名" }
            val summary = file.path + "\n→ " + target + "\n" + effective(target).reason
            if (!confirmed) return MarkResult(summary)
            check(current()) { "授权已变化，请重新确认" }
            try { QuarkMovieOrganizer.renameOne(file.fid, name, cookie, agent) }
            catch (_: Exception) { /* Read back the exact FID even after losing the response. */ }
            val observed = try { read() } catch (_: Exception) {
                return MarkResult("改名结果未核实，请刷新父目录，不要重复提交")
            }
            return if (arrived(observed)) MarkResult("已回读核实", observed.single { it.fid == file.fid })
                else MarkResult("改名未核实，请刷新父目录，不要重复提交")
        } finally { synchronized(gate.monitor) { gate.active = false } }
    }


    companion object {
        const val PLUGIN_ID = "org.rexmee.media-organizer"
        const val CAPABILITY = "organize.library.publish"
        const val ENTRY = "publishLibraryFile"
        const val OFFICIAL_PUBLISHER =
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61"

        fun parse(json: String, packageHash: String): MediaOrganizerRules {
            val rules = JSONObject(json)
            val workEnabled = rules.getInt("schemaVersion") == 3
            if (workEnabled) {
                val work = rules.getJSONObject("work")
                // Retire the first identity source only in the exact signed 1.2.0 package.
                if (packageHash == "e95416897b782501c87f62105058be87c29b3a91c872defb7c894f4e2de70bdf")
                    work.getJSONArray("identity").remove(0)
                val expected = JSONObject("""{"actions":["organize","scrape","publish","return"],"identity":["tmdbId","review"],"placement":["reuseDedicated","stageSibling","stageUnderRoot"],"steps":["verifyInventory","collectOwned","renameReviewed","supplyMissing","moveFolder","verifyBoth"],"scrape":["supplyMissing"],"unknown":"retain","overwrite":false,"delete":false}""")
                require(work.length() == expected.length() &&
                    expected.keys().asSequence().all { work.get(it).toString() == expected.get(it).toString() &&
                        work.get(it).javaClass == expected.get(it).javaClass }) { "作品流转规则无效" }
                rules.remove("work")
            }
            require(rules.keys().asSequence().toSet() == setOf(
                "schemaVersion", "sourceArea", "targetArea", "driveProvider",
                "extensions", "destinations", "steps", "markers"
            ) && rules.get("schemaVersion") == (if (workEnabled) 3 else 2)) { "Media Organizer 规则版本无效" }
            val sourceArea = rules.getString("sourceArea")
            val targetArea = rules.getString("targetArea")
            val provider = rules.getString("driveProvider")
            require(sourceArea == "Library" && targetArea == "Media" && provider == "quark") {
                "Media Organizer 上架范围无效"
            }
            val extensions = rules.getJSONArray("extensions")
            require(extensions.length() in 1..32)
            val formats = (0 until extensions.length()).map(extensions::getString)
            require(formats.distinct().size == formats.size &&
                formats.all { it.matches(Regex("[a-z0-9]{1,8}")) })
            val destinations = rules.getJSONObject("destinations")
            require(destinations.keys().asSequence().toSet() == setOf("MOVIE","SERIES") &&
                destinations.getString("MOVIE") == "movieWork" &&
                destinations.getString("SERIES") == "seriesSeason")
            val steps = rules.getJSONArray("steps")
            require((0 until steps.length()).map(steps::getString) == listOf(
                "verifySourceAndDestination", "moveFile", "verifyMove", "recordPublished"
            )) { "Media Organizer 上架步骤无效" }
            val marks = rules.getJSONObject("markers")
            require(marks.getBoolean("inherit") && marks.getString("rename") == "drive.file.rename" &&
                marks.getJSONArray("precedence").toString() == """["restrict","preserve"]""" &&
                marks.getJSONArray("guard").toString() == """["source","destination"]""" &&
                marks.getString("preserve") == "[保全] " && marks.getString("restrict") == "[受限] ")
            return MediaOrganizerRules(workEnabled, packageHash, sourceArea, targetArea, provider, formats.toSet(),
                mapOf(LibraryCareState.PROTECTED to marks.getString("preserve"),
                    LibraryCareState.RESTRICTED to marks.getString("restrict")))
        }
    }
}
