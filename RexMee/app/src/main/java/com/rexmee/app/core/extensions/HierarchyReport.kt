package com.rexmee.app.core.extensions

import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.extensions.WorkTransfer.Kind

/** Immutable evidence from the frozen queue. The step owner is only the progress
 * cursor. Directory, file and material ownership are independent of that cursor. */
internal class HierarchyReport private constructor(
    val items: List<HierarchyItem>, val skipped: List<String>, val steps: List<HierarchyStep>,
    val verifiedSteps: Set<HierarchyStep>, val failures: Map<String,String>,
    val checked: Boolean, val state: ScannedArea, val uncertainStep: HierarchyStep?,
    val stopped: String?
) {
    private val completedTargets = verifiedSteps.filter { it.finalTarget == null ||
        state.entries.any { entry -> entry.path == it.reviewedTarget && !entry.folder } }
        .mapTo(hashSetOf()) { it.reviewedTarget }
    private val byId = state.entries.associateBy { it.fid }
    private val folders = state.entries.filter { it.folder }.mapTo(hashSetOf()) { it.path }

    fun directoryVerified(path: String) = checked && path in folders
    fun memberVerified(member: HierarchyMember) = checked && (byId[member.file.fid]?.let {
        it.path == member.target && it.size == member.file.size
    } == true || verifiedSteps.any { step ->
        step.kind == Kind.SUPPLY && step.target == member.target && step.asset?.replace?.fid == member.file.fid &&
            state.entries.singleOrNull { it.path == member.target && !it.folder && it.fid != member.file.fid } != null
    })
    fun complete(row: HierarchyItem): Boolean {
        val members = row.members + row.sharedMembers
        val required = row.assets.flatMap { it.paths }.toSet()
        return members.all(::memberVerified) && steps.all { step ->
            step in verifiedSteps || when (step.kind) {
                Kind.SUPPLY -> step.reviewedTarget !in required ||
                    (stopped == null && uncertainStep == null && step.reviewedTarget in failures)
                Kind.CREATE, Kind.TRANSFER -> !row.directory.startsWith(step.reviewedTarget + "/") && row.directory != step.reviewedTarget
                else -> members.none { it.file.fid == step.sourceId }
            }
        }
    }
    // An update counts a verified affected file, not a transport step. A
    // whole-folder move changes every selected member's path; rename+move of
    // one file remains one update, and a new/explicitly replaced asset is one.
    val updatedObjects: Int get() = (items.flatMap { it.members + it.sharedMembers }
        .filter { it.file.path != it.target && memberVerified(it) }.map { it.target } +
        verifiedSteps.filter { it.kind == Kind.SUPPLY && state.entries.any { row ->
            !row.folder && row.path == it.reviewedTarget
        } }.map { it.reviewedTarget }).distinct().size
    val attention get() = failures.isNotEmpty() || items.any { row ->
        row.assets.any { asset -> asset.paths.any { it !in completedTargets && asset.replace == null } }
    }

    companion object {
        fun from(approval: HierarchyApproval, done: List<HierarchyStep>, failed: Map<String,String>,
                 checked: Boolean, state: ScannedArea, uncertain: Boolean, stopped: String?) =
            HierarchyReport(approval.items,approval.skipped,approval.steps,done.toSet(),failed.toMap(),
                checked,state,if (uncertain) approval.steps.firstOrNull { it !in done && it.reviewedTarget !in failed } else null,stopped)
    }
}
