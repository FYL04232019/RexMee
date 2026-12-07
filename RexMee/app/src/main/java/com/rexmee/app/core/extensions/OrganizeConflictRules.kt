package com.rexmee.app.core.extensions

import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.ScannedArea
import org.json.JSONObject

internal data class OrganizeConflictTarget(val path: String, val sourceId: String)

internal enum class OrganizeConflictStatus(val rule: String) {
    BATCH_CONFLICT("batchConflict"),
    OCCUPIED("occupied"),
    INCOMPLETE("incomplete"),
    SAME_FILE("sameFile"),
    AVAILABLE("available")
}

/** Interpret the installed plugin's rules against the review's existing read-only scan. */
internal object OrganizeConflictRules {
    const val PLUGIN_ID = "org.rexmee.organize-conflict-check"
    const val CAPABILITY = "organize.conflict.check"
    const val ENTRY = "checkOrganizeConflicts"

    fun evaluate(json: String, targets: List<OrganizeConflictTarget>, inventory: ScannedArea):
        List<OrganizeConflictStatus> {
        val rules = JSONObject(json)
        require(rules.keys().asSequence().toSet() == setOf("schemaVersion", "order", "caseSensitive"))
        require(rules.get("schemaVersion") == 1)
        val caseSensitive = rules.get("caseSensitive") as? Boolean
            ?: throw IllegalArgumentException("Invalid path matching rule")
        val order = rules.getJSONArray("order")
        val statuses = OrganizeConflictStatus.entries.associateBy { it.rule }
        val priorities = (0 until order.length()).map { statuses.getValue(order.getString(it)) }
        require(priorities.size == statuses.size && priorities.toSet().size == statuses.size &&
            priorities.last() == OrganizeConflictStatus.AVAILABLE)

        fun key(path: String) = if (caseSensitive) path else path.lowercase(java.util.Locale.ROOT)
        val planned = targets.groupingBy { key(it.path) }.eachCount()
        val observed = inventory.entries.groupBy { key(it.path) }
        return targets.map { target ->
            val path = key(target.path)
            val occupants = observed[path].orEmpty()
            val parent = key(MediaDirectoryRules.parentPath(target.path))
            val occupiedParent = observed[parent].orEmpty().any { !it.folder }
            priorities.first { status ->
                when (status) {
                    OrganizeConflictStatus.BATCH_CONFLICT -> planned.getValue(path) > 1
                    OrganizeConflictStatus.OCCUPIED -> occupiedParent ||
                        occupants.any { it.folder || it.fid != target.sourceId }
                    OrganizeConflictStatus.INCOMPLETE -> !inventory.complete
                    OrganizeConflictStatus.SAME_FILE -> occupants.any { it.fid == target.sourceId }
                    OrganizeConflictStatus.AVAILABLE -> true
                }
            }
        }
    }
}
