package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

internal data class CleanupResult(val cleared: Int, val skipped: Int, val message: String)

internal interface CleanupDrive {
    fun list(id: String): List<QuarkDriveEntry>
    fun trash(folder: QuarkDriveEntry)
    fun absent(folder: QuarkDriveEntry): Boolean
}

/** Interpreter for the signed media.folder.cleanup v1 contract. */
internal class MediaCleanupRules private constructor(
    private val areas: List<String>, private val extensions: Set<String>
) {
    companion object {
        fun parse(json: String): MediaCleanupRules {
            val obj = JSONObject(json)
            fun strings(key: String) = obj.getJSONArray(key).let { a ->
                (0 until a.length()).map(a::getString)
            }
            require(obj.get("schemaVersion") == 1 && obj.getString("provider") == "quark")
            val areas = strings("areas")
            require(areas == listOf("Library", "Media"))
            val formats = strings("extensions")
            require(formats.size == 12 && formats.toSet().size == 12 &&
                formats.all { '.' !in it && HostMediaFormats.video("x.$it") && it == it.lowercase() })
            require(strings("steps") == listOf("scanSelectedRoot", "postorderNoVideo",
                "highestSafeFolders", "revalidateSubtree", "drive.folder.trash", "readBack"))
            return MediaCleanupRules(areas, formats.toSet())
        }
    }

    private class Node(val row: QuarkDriveEntry, val path: String, val parent: Node?) {
        var safe = true
        val children = mutableListOf<Node>()
        fun snapshot(): Map<String, QuarkDriveEntry> {
            val result = mutableMapOf<String, QuarkDriveEntry>()
            val stack = ArrayDeque<Node>()
            stack.add(this)
            while (stack.isNotEmpty()) {
                val node = stack.removeLast()
                result[node.row.fid] = node.row
                stack.addAll(node.children)
            }
            return result
        }
    }

    fun cleanFolders(area: String, drive: CleanupDrive, writable: (String) -> Boolean,
                     cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit): CleanupResult {
        require(area in areas)
        var done = 0
        var skipped = 0
        fun result(msg: String) = CleanupResult(done, skipped, msg)
        fun checkActive() = check(!cancelled())
        fun root() = drive.list("0").single { it.name == area }.also {
            require(it.isDirectory && it.parentFid == "0" && it.fid != "0")
        }
        fun locate(target: Node) {
            val chain = generateSequence(target) { it.parent }.toList().asReversed()
            var current = root()
            require(chain.size > 1 && current.fid == chain.first().row.fid)
            for (child in chain.drop(1)) {
                checkActive()
                current = drive.list(current.fid).single { it.fid == child.row.fid }
                require(current.isDirectory && current.name == child.row.name &&
                    current.parentFid == child.row.parentFid && writable(child.path))
            }
        }
        // Reverse parent-first order gives postorder without a call-stack depth bound.
        fun scan(start: Node, position: ObjectPosition? = null): List<Node> {
            val nodes = mutableListOf(start)
            val seen = generateSequence(start) { it.parent }.map { it.row.fid }.toMutableSet()
            var index = 0
            while (index < nodes.size) {
                checkActive()
                val node = nodes[index++]
                if (!writable(node.path)) { node.safe = false; continue }
                if (!node.row.isDirectory) {
                    node.safe = node.row.name.substringAfterLast('.', "").lowercase() !in extensions
                    continue
                }
                progress(ExecutionStage(node.path, position))
                val entries = try { drive.list(node.row.fid) } catch (_: Exception) {
                    checkActive()
                    node.safe = false
                    skipped++
                    continue
                }
                for (entry in entries) {
                    require(seen.add(entry.fid))
                    val child = Node(entry, node.path + "/" + entry.name, node)
                    node.children.add(child)
                    nodes.add(child)
                }
            }
            for (node in nodes.asReversed()) if (!node.safe) node.parent?.safe = false
            return nodes
        }
        try {
            checkActive()
            val base = Node(root(), "/$area", null)
            val targets = scan(base).filter { it !== base && it.row.isDirectory && it.safe &&
                (it.parent === base || it.parent?.safe == false) }
            for ((index, target) in targets.withIndex()) {
                checkActive()
                val position = ObjectPosition(index + 1, targets.size)
                progress(ExecutionStage("复核 · " + target.path, position))
                val valid = try {
                    locate(target)
                    val copy = Node(target.row, target.path, target.parent)
                    scan(copy, position)
                    if (!copy.safe || copy.snapshot() != target.snapshot()) false else {
                        locate(target)
                        true
                    }
                } catch (_: Exception) { false }
                checkActive()
                if (!valid) { skipped++; continue }
                try { drive.trash(target.row) } catch (_: Exception) {
                    // A lost response may still mean the server accepted the request.
                }
                if (!runCatching { locateParent(target, ::locate, ::root); drive.absent(target.row) }
                        .getOrDefault(false)) return result("云端结果未确认，已停止，未重发")
                done++
            }
            checkActive()
            return result("清理完成")
        } catch (_: Exception) {
            return result(if (cancelled()) "已停止清理" else "目录身份或授权无法核实，已停止")
        }
    }

    private fun locateParent(target: Node, locate: (Node) -> Unit, root: () -> QuarkDriveEntry) {
        val parent = requireNotNull(target.parent)
        if (parent.parent == null) require(parent.row.fid == root().fid) else locate(parent)
    }
}
