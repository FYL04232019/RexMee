package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

/** ABI interpreter: only the verified plugin selects the destination and action.
 * No bundled/default recipe, and no ability to overwrite or rename. */
internal class CategoryCreateRules private constructor(
    val area: String, val driveProvider: String, private val targets: Map<String, String>,
    private val actions: Map<String, CategoryAction>, val packageHash: String
) {
    fun plan(type: MediaCollectionType, inventory: CategoryInventory): CategoryPlan {
        require(inventory.root.name == area && inventory.root.isDirectory)
        val name = targets.getValue(type.name)
        val same = inventory.children.filter { it.name.equals(name, ignoreCase = true) }
        val condition = when {
            same.isEmpty() -> "missing"
            same.size == 1 && same.single().isDirectory && same.single().name == name -> "exactFolder"
            else -> "conflict"
        }
        return CategoryPlan(type, "/$area/$name", name, inventory, actions.getValue(condition), packageHash)
    }

    companion object {
        const val OPERATION = "categoryCreate"
        fun parse(json: String, hash: String): CategoryCreateRules {
            val r = JSONObject(json)
            require(r.keys().asSequence().toSet() == setOf("schemaVersion","operation","area","driveProvider","targets","matching","actions","steps") &&
                r.getInt("schemaVersion") == 1 && r.getString("operation") == OPERATION && r.getString("matching") == "caseInsensitive")
            val area = r.getString("area")
            val drive = r.getString("driveProvider")
            val t = r.getJSONObject("targets")
            val targets = t.keys().asSequence().associateWith(t::getString)
            // Closed ABI: only the two existing manual entry targets are supported.
            require(area == "Media" && drive == "quark" &&
                targets == mapOf("MOVIE" to "Movies", "SERIES" to "TV Shows"))
            val a = r.getJSONObject("actions")
            val actions = a.keys().asSequence().associateWith { CategoryAction.valueOf(a.getString(it)) }
            require(actions.keys == setOf("missing","exactFolder","conflict") &&
                actions.getValue("missing") in setOf(CategoryAction.CREATE,CategoryAction.BLOCK) &&
                actions.getValue("exactFolder") in setOf(CategoryAction.EXISTS,CategoryAction.BLOCK) &&
                actions.getValue("conflict") == CategoryAction.BLOCK)
            val steps = r.getJSONArray("steps")
            require((0 until steps.length()).map(steps::getString) ==
                listOf("verifyInventory","createFolder","verifyCreated"))
            return CategoryCreateRules(area,drive,targets,actions,hash)
        }
    }
}

internal enum class CategoryAction { CREATE, EXISTS, BLOCK }
internal data class CategoryInventory(val root: QuarkDriveEntry, val children: Set<QuarkDriveEntry>)
internal data class CategoryPlan(val type: MediaCollectionType, val target: String, val name: String,
    val before: CategoryInventory, val action: CategoryAction, val packageHash: String)
internal data class CategoryApproval(val plan: CategoryPlan, val identities: List<ScrapeProviderIdentity>,
    val writeEpoch: Long)
