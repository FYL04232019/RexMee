package com.rexmee.app.ui

import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.extensions.WorkApproval
import com.rexmee.app.core.extensions.WorkBatchTransfer
import com.rexmee.app.core.extensions.WorkTransfer.Kind
import com.rexmee.app.core.extensions.WorkTransfer
import com.rexmee.app.core.MediaAutoItem

/** Read-only presentation of the frozen plan, not a plan builder. Group by
 * actual objects; never change order, permission, or canonical inputs to execution. */
internal fun HubWidgets.showReviewedPlan(host: LinearLayout, approval: WorkApproval?,
    verifiedResult: WorkTransfer.Result? = null, select: ((String) -> View?)? = null) {
    host.removeAllViews()
    if (approval == null) {
        addSection(host,auditSummary("执行计划未核实",FlowTone.WARNING))
        return
    }
    host.colorScope("review:" + approval.source.fid)
    val result = verifiedResult != null
    check(verifiedResult == null || verifiedResult.issue == null && !verifiedResult.uncertain)
    val plan = approval.plan
    val before = plan.before
    val entries = before.rows.associateBy { it.id }
    val primary = plan.review.video
    val primaryParent = entries[primary]?.parent
    val movedDirectory = plan.steps.firstOrNull { it.kind == Kind.TRANSFER && entries[it.id]?.directory == true }?.id
    val originalDirectory = (movedDirectory ?: primaryParent)?.let { before.path(it) }
    val directorySteps = plan.steps.filter {
        it.kind == Kind.CREATE || it.kind == Kind.TRANSFER ||
            (it.kind == Kind.RENAME && entries[it.id]?.directory == true)
    }
    val dirActions = directorySteps.map { when(it.kind) {
        Kind.CREATE -> "创建"
        Kind.RENAME -> "重命名"
        Kind.TRANSFER -> "整夹移动"
        else -> error("Unexpected directory step")
    }}.distinct()
    val extra = mutableListOf<View>()
    if (plan.review.destination == WorkBatchTransfer.PENDING_MOVIES)
        extra.add(field("创建缺失分类目录",before.path(WorkBatchTransfer.PENDING_MOVIES) + "（本次仅一次）",GroupRole.TARGET))
    // If a work must be staged in a different parent, retain that distinct
    // condition, without repeating the final path or recreating business logic.
    for (step in directorySteps.filter { it.kind == Kind.CREATE }) {
        val staging = runCatching { before.path(step.parent) }.getOrNull()
        val created = staging?.trimEnd('/')?.plus("/")?.plus(step.name)
        if (created != null && created != plan.finalPath)
            extra.add(field("创建位置",created,GroupRole.TARGET))
    }
    businessDirectory(host,plan.finalPath,originalDirectory,
        dirActions.joinToString(" · ").ifEmpty { "保留" }.let { if (result) "已核实 · $it" else it },
        result = result, extra = extra)

    // A reviewed representative and explicitly supplied version names are
    // videos; series approvals contain only episode names in review.names.
    val primaryIds = if (approval.item == null && movedDirectory != null &&
        movedDirectory != primaryParent) plan.review.names.keys
    else setOf(primary) + approval.versionNamings.keys
    fun actions(id: String): List<String> = plan.steps.filter { it.id == id }.mapNotNull {
        when (it.kind) {
            Kind.RENAME -> "重命名"
            Kind.MOVE -> "归入作品夹"
            else -> null
        }
    }.distinct()

    for ((id,name) in plan.review.names.filterKeys { it in primaryIds }) {
        val parentInWork = if (movedDirectory != null && movedDirectory != primaryParent)
            entries[id]?.parent?.let { before.path(it) }?.takeIf { it.startsWith(originalDirectory + "/") }
                ?.removePrefix(originalDirectory + "/") else null
        val fullPath = plan.finalPath.trimEnd('/') + "/" + (parentInWork?.let { "$it/" } ?: "") + name
        businessFile(host,name,entries[id]?.name,actions(id).joinToString(" · ").ifEmpty { "保留" }
            .let { if (result) "已核实 · $it" else it },result = result,fullPath = fullPath,relativeDir = parentInWork,
            originalFullPath = entries[id]?.let { before.path(it.parent) + "/" + it.name },selection=select?.invoke(id))
        val naming = approval.versionNamings[id] ?: approval.item?.approvedNaming?.takeIf { id == primary }
        if (naming != null) {
            businessParameters(host,naming.reviewParameters)
            if (naming.reviewNotes.isNotEmpty()) group(host,listOf(field("命名审核提示",
                naming.reviewNotes.joinToString("\n"),GroupRole.PARAMETER)),GroupRole.PARAMETER)
        }
    }
    val assets = mutableListOf<BusinessAssetRow>()
    for ((id,name) in plan.review.names.filterKeys { it !in primaryIds }) {
        val picked = approval.artwork.any { it.fid == id }
        val label = approval.item?.companions?.firstOrNull { it.source.fid == id }?.kind?.label
            ?.let { if (it == "封面") "海报" else it } ?: businessAssetLabel(name)
        val action = (actions(id) + if (picked) listOf("替换") else emptyList())
            .distinct().joinToString(" · ").ifEmpty { "保留" }
        assets.add(BusinessAssetRow(label,name,if (result) "已核实 · $action" else action,if (picked) "TMDB" else null,entries[id]?.name))
    }
    for (step in plan.steps.filter { it.kind == Kind.SUPPLY }) {
        val nfo = step.name.endsWith(".nfo",true)
        val action = if (result) {
            if (verifiedResult!!.verified.any { it.kind == Kind.SUPPLY && it.name == step.name })
                if (nfo) "已生成" else "已补齐"
            else "未核实"
        } else if (nfo) "生成" else "补齐"
        assets.add(BusinessAssetRow(businessAssetLabel(step.name),step.name,action,
            if (nfo) null else "TMDB"))
    }
    for (slot in approval.missingAssets)
        assets.add(BusinessAssetRow(businessAssetLabel(slot),slot,"待补全"))
    businessAssets(host,assets)
    if (plan.steps.isEmpty() && approval.artwork.isEmpty())
        addSection(host,auditSummary("已到位，无需写入"))
    // Unselected files/outer wrapper content is never moved. Preserve these
    // distinct facts, not a second copy of the reviewed filenames.
    group(host,plan.retained.filter { it.id != WorkBatchTransfer.PENDING_MOVIES }.map {
        businessActionRow("原位保留",it.name,"保留",GroupRole.LIST).apply { colorKey("plan-retained:" + it.id) }
    })
}

internal fun reviewedStepAction(kind: Kind): String = when (kind) {
    Kind.CREATE -> "创建"
    Kind.MOVE -> "归入作品夹"
    Kind.RENAME -> "重命名"
    Kind.SUPPLY -> "补齐"
    Kind.TRANSFER -> "整夹移动"
}

/** Show real supplied naming data and the already-requested conflict target
 * when an execution plan is not available. No executable plan/fallback is
 * synthesized; no action is claimed. A transfer without a target stays unknown. */
internal fun HubWidgets.showUnverifiedInformation(host: LinearLayout, item: MediaAutoItem,
    requestedTarget: String?, selection: View? = null) {
    host.removeAllViews()
    host.colorScope("review:" + item.source.fid)
    addSection(host,auditSummary("执行计划未核实",FlowTone.WARNING))
    val naming = item.approvedNaming
    businessDirectory(host,requestedTarget?.substringBeforeLast('/'),
        item.source.path.substringBeforeLast('/'),"待核实")
    businessFile(host,naming?.filename,item.source.name,"待核实",fullPath = requestedTarget,selection=selection)
    if (naming != null) {
        businessParameters(host,naming.reviewParameters)
        if (naming.reviewNotes.isNotEmpty()) group(host,listOf(field("命名审核提示",
            naming.reviewNotes.joinToString("\n"),GroupRole.PARAMETER)),GroupRole.PARAMETER)
    }
    businessAssets(host,item.companions.map {
        BusinessAssetRow(if (it.kind.label == "封面") "海报" else it.kind.label,
            it.targetName,"待核实",original = it.source.name)
    })
}
