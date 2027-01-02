package com.rexmee.app.ui

import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.extensions.WorkApproval
import com.rexmee.app.core.extensions.WorkBatchTransfer
import com.rexmee.app.core.extensions.WorkTransfer.Kind
import com.rexmee.app.core.extensions.WorkTransfer
import com.rexmee.app.core.MediaAutoItem
import com.rexmee.app.core.MediaSidecarCandidate
import com.rexmee.app.core.MediaCompanionSelection
import com.rexmee.app.core.extensions.scraped
import com.rexmee.app.core.ScrapeReadyMovieName

internal class CompanionReviewChoice(val candidate: MediaSidecarCandidate, val selection: MediaCompanionSelection,
                            val control: () -> View)

/** Presentation grouping for several actual versions of one work. Duplicate
 * directory and material identities may share a row, not a plan or permission. */
internal class WorkReviewInformation(val directories: LinearLayout, val files: LinearLayout,
                                     val materials: LinearLayout) {
    val choices = linkedMapOf<String,CompanionReviewChoice>()
    private val displayed = mutableSetOf<String>()
    fun control(id: String): View? {
        displayed.add(id)
        return choices[id]?.control?.invoke()
    }
    fun remaining() = choices.filterKeys { it !in displayed }.values
    val directoryKeys = mutableSetOf<List<String?>>()
    val materialKeys = mutableSetOf<String>()
    val assets = mutableListOf<BusinessAssetRow>()
    val companions = linkedMapOf<Pair<String,String?>,() -> Unit>()
    val parameters = mutableListOf<ScrapeReadyMovieName>()
    fun reset() {
        displayed.clear()
        companions.clear()
        parameters.clear()
        directories.removeAllViews()
        materials.removeAllViews()
        directoryKeys.clear()
        materialKeys.clear()
        assets.clear()
    }
    fun asset(key: String, value: BusinessAssetRow) {
        if (materialKeys.add(key)) assets.add(value)
    }
}

private fun HubWidgets.namingRows(host: LinearLayout, naming: ScrapeReadyMovieName) {
    businessParameters(host,naming.reviewParameters)
    if (naming.reviewNotes.isNotEmpty()) group(host,listOf(field("命名审核提示",
        naming.reviewNotes.joinToString("\n"),GroupRole.PARAMETER)),GroupRole.PARAMETER)
}

internal fun HubWidgets.finishReview(shared: WorkReviewInformation) {
    shared.companions.values.forEach { it() }
    // Deselected or unavailable candidates must still be actionable/visible.
    for (choice in shared.remaining()) {
        val candidate = choice.candidate
        val original = candidate.source
        val issue = candidate.reason.takeUnless { candidate.selectable && candidate.suggested }
        val action = if (candidate.selectable) "未选择" else "保留原位"
        if (candidate.kind.scraped) {
            shared.assets.add(BusinessAssetRow(candidate.kind.label,original.name,action,
                control=choice.control(),issue=issue,paths=listOf(original.path)))
        } else businessFile(shared.materials,choice.selection.targetName.takeIf { candidate.selectable },
            original.name,action,originalFullPath=original.path,selection=choice.control(),issue=issue,companion=true)
    }
    shared.parameters.forEach { namingRows(shared.materials,it) }
    businessAssets(shared.materials,shared.assets)
}

/** Read-only presentation of the frozen plan, not a plan builder. Group by
 * actual objects; never change order, permission, or canonical inputs to execution. */
internal fun HubWidgets.showReviewedPlan(host: LinearLayout, approval: WorkApproval?,
    verifiedResult: WorkTransfer.Result? = null, select: ((String) -> View?)? = null,
    shared: WorkReviewInformation? = null) {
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
    if (plan.review.destination == WorkBatchTransfer.PENDING_CATEGORY)
        extra.add(field("创建缺失分类目录",before.path(WorkBatchTransfer.PENDING_CATEGORY) + "（本次仅一次）",GroupRole.TARGET))
    // If a work must be staged in a different parent, retain that distinct
    // condition, without repeating the final path or recreating business logic.
    for (step in directorySteps.filter { it.kind == Kind.CREATE }) {
        val staging = runCatching { before.path(step.parent) }.getOrNull()
        val created = staging?.trimEnd('/')?.plus("/")?.plus(step.name)
        if (created != null && created != plan.finalPath)
            extra.add(field("创建位置",created,GroupRole.TARGET))
    }
    val directoryKey = listOf(plan.finalPath,originalDirectory) +
        directorySteps.map { "${it.kind}:${it.id}:${it.parent}:${it.name}" }
    if (shared == null || shared.directoryKeys.add(directoryKey))
        businessDirectory(shared?.directories ?: host,plan.finalPath,originalDirectory,
            dirActions.joinToString(" · ").ifEmpty { "保留" },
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
        businessFile(host,name,entries[id]?.name,actions(id).joinToString(" · ").ifEmpty { "保留" },result = result,fullPath = fullPath,relativeDir = parentInWork,
            originalFullPath = entries[id]?.let { before.path(it.parent) + "/" + it.name },selection=select?.invoke(id))
    }
    val parameters = primaryIds.mapNotNull { id ->
        approval.versionNamings[id] ?: approval.item?.approvedNaming?.takeIf { id == primary }
    }
    val assets = mutableListOf<BusinessAssetRow>()
    fun addAsset(key: String, row: BusinessAssetRow) {
        if (shared == null) assets.add(row) else shared.asset(key,row)
    }
    for ((id,name) in plan.review.names.filterKeys { it !in primaryIds }) {
        val picked = approval.artwork.any { it.fid == id }
        val label = approval.material(id)?.label
        val action = (actions(id) + if (picked) listOf("替换") else emptyList())
            .distinct().joinToString(" · ").ifEmpty { "保留" }
        val path = "${plan.finalPath}/$name"
        if (label == null) {
            val render = {
                businessFile(shared?.materials ?: host,name,entries[id]?.name,action,result=result,
                    fullPath=path,originalFullPath=before.path(id),selection=shared?.control(id) ?: select?.invoke(id),companion=true)
            }
            if (shared == null) render() else shared.companions.putIfAbsent(id to path,render)
        } else addAsset("$id:$path:$action",BusinessAssetRow(label,name,action,if (picked) "TMDB" else null,
            entries[id]?.name,control=shared?.control(id) ?: select?.invoke(id),paths=listOf(path)))
    }
    if (shared == null) parameters.forEach { namingRows(host,it) } else shared.parameters.addAll(parameters)
    for (step in plan.steps.filter { it.kind == Kind.SUPPLY }) {
        val supply = approval.supplies.firstOrNull { it.name == step.name }
        val nfo = supply?.action == com.rexmee.app.core.extensions.ScrapeAction.GENERATE
        val action = if (result) {
            if (verifiedResult!!.verified.any { it.kind == Kind.SUPPLY && it.name == step.name })
                if (nfo) "生成" else "补齐"
            else "未核实"
        } else if (nfo) "生成" else "补齐"
        addAsset("supply:${plan.finalPath}/${step.name}:$action",BusinessAssetRow(supply?.let { businessAssetLabel(it.key) } ?: "资料",step.name,action,
            if (nfo) null else "TMDB"))
    }
    for (slot in approval.missingAssets)
        addAsset("missing:${plan.finalPath}/$slot",BusinessAssetRow(businessAssetLabel(slot),slot,"待补全"))
    if (shared == null) businessAssets(host,assets)
    if (plan.steps.isEmpty() && approval.artwork.isEmpty())
        addSection(host,auditSummary("已到位，无需写入"))
    // Unselected files/outer wrapper content is never moved. Preserve these
    // distinct facts, not a second copy of the reviewed filenames.
    group(host,plan.retained.filter { it.id != WorkBatchTransfer.PENDING_CATEGORY && shared?.choices?.containsKey(it.id) != true }.map {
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
    requestedTarget: String?, selection: View? = null, shared: WorkReviewInformation? = null) {
    host.removeAllViews()
    host.colorScope("review:" + item.source.fid)
    addSection(host,auditSummary("执行计划未核实",FlowTone.WARNING))
    val naming = item.approvedNaming
    val targetDirectory = requestedTarget?.substringBeforeLast('/')
    val sourceDirectory = item.source.path.substringBeforeLast('/')
    if (shared == null || shared.directoryKeys.add(listOf(targetDirectory,sourceDirectory,"待核实")))
        businessDirectory(shared?.directories ?: host,targetDirectory,sourceDirectory,"待核实")
    businessFile(host,naming?.filename,item.source.name,"待核实",fullPath=requestedTarget,
        originalFullPath=item.source.path,selection=selection)
    val materials = mutableListOf<BusinessAssetRow>()
    for (it in item.companions) {
        if (!it.kind.scraped) {
            val path = targetDirectory?.let { dir -> "$dir/${it.targetName}" }
            val render = {
                businessFile(shared?.materials ?: host,it.targetName,it.source.name,"待核实",
                    fullPath=path,originalFullPath=it.source.path,selection=shared?.control(it.source.fid),companion=true)
            }
            if (shared == null) render() else shared.companions.putIfAbsent(it.source.fid to path,render)
        } else {
            val row = BusinessAssetRow(it.kind.label,it.targetName,"待核实",original=it.source.name,control=shared?.control(it.source.fid))
            if (shared == null) materials.add(row)
            else shared.asset("unverified:${it.source.fid}:$targetDirectory/${it.targetName}",row)
        }
    }
    if (naming != null) {
        if (shared == null) namingRows(host,naming) else shared.parameters.add(naming)
    }
    if (shared == null) businessAssets(host,materials)
}
