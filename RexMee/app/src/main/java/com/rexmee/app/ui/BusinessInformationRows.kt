package com.rexmee.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.MovieNamingReviewParameter

/** Presentation-only information components. All values/actions are supplied by the
 * reviewed plan or the verified result. No provider identity or execution callback. */
internal data class BusinessAssetRow(val label: String, val name: String,
    val action: String, val source: String? = null, val original: String? = null,
    val control: View? = null, val paths: List<String> = emptyList(),
    val bindAction: ((TextView) -> Unit)? = null, val issue: String? = null)

internal fun HubWidgets.auditSummary(value: String, tone: FlowTone = FlowTone.PREVIEW): TextView =
    caption(value).apply {
        tag = "business_audit_summary"
        flowBlock(tone,rowPalette())
    }

internal fun HubWidgets.businessActionRow(title: String, value: String?,
    action: String, role: GroupRole, heading: Boolean = false, inlineValue: Boolean = false,
    bindAction: ((TextView) -> Unit)? = null): LinearLayout {
    val label = groupText(title, role, if (heading) 16f else 14f, true)
    val ctx = label.context
    val actionText = action.takeIf { it.isNotBlank() }?.let {
        groupText(it, role, 13f).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            tag = "business_action"
            bindAction?.invoke(this)
        }
    }
    val row = if (inlineValue && !value.isNullOrBlank()) InformationColumns(ctx,label,
        groupText(value,role).apply { tag = "business_asset_value"; setTextIsSelectable(true) },
        actionText)
    else LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        val left: View = if (value.isNullOrBlank()) label else column().apply {
            addView(label)
            addView(groupText(value, role).apply { setTextIsSelectable(true) })
        }
        if (heading && actionText != null) {
            addView(left, LinearLayout.LayoutParams(-2,-2))
            addView(actionText, LinearLayout.LayoutParams(0,-2,1f))
        } else {
            addView(left, LinearLayout.LayoutParams(0,-2,1f))
            actionText?.let { addView(it, LinearLayout.LayoutParams(-2,-2)) }
        }
    }
    return row.apply {
        applyCardGeometry()
        colorKey("business:$title:$value")
        if (heading) tag = "business_heading"
    }
}

private fun HubWidgets.businessValue(label: String, value: String, role: GroupRole,
    key: String, bold: Boolean, valueTag: String? = null): View =
    field(label, groupText(value,role,14f,bold).apply {
        setTextIsSelectable(true)
        tag = valueTag
    },role).apply { colorKey(key) }

/** Target before original; only a verified value may use 最终. */
internal fun HubWidgets.businessDirectory(host: LinearLayout, target: String?,
    original: String?, actions: String, result: Boolean = false,
    extra: List<View> = emptyList(), locationTag: Boolean = false,
    originals: List<String> = emptyList(), bindAction: ((TextView) -> Unit)? = null, issue: String? = null) {
    val role = GroupRole.TARGET
    val rows = mutableListOf<View>(businessActionRow("目录信息",null,actions,role,true,bindAction=bindAction))
    issue?.let { rows.add(groupText(it,role,14f,true).apply { tag = "business_issue" }) }
    if (!target.isNullOrBlank()) rows.add(businessValue(if (result) "最终路径" else "目标路径",
        target,role,"directory:target",true,if (locationTag) "organize_result_path" else "business_target_path").apply {
            if (locationTag) tag = "organize_result_location"
        })
    for (path in (listOfNotNull(original) + originals).distinct()) if (path.isNotBlank() && path != target)
        rows.add(businessValue("原始路径",path,role,"directory:original:$path",false,"business_original_path"))
    rows.addAll(extra)
    group(host,rows,role)
}

internal fun HubWidgets.businessFile(host: LinearLayout, target: String?,
    original: String?, actions: String, result: Boolean = false, fullPath: String? = null, relativeDir: String? = null,
    originalFullPath: String? = null, bindAction: ((TextView) -> Unit)? = null,
    selection: View? = null, issue: String? = null) {
    val role = GroupRole.PLAN
    val rows = mutableListOf<View>(businessActionRow("正片文件",null,actions,role,true,bindAction=bindAction))
    issue?.let { rows.add(groupText(it,role,14f,true).apply { tag = "business_issue" }) }
    if (!target.isNullOrBlank()) {
        val targetRow = businessValue(if (result) "最终名称" else "目标名称",
            target,role,"file:target",true,"business_target_name")
        val value = targetRow.findViewWithTag<TextView>("business_target_name")
        if (fullPath != null) value.copyPath(fullPath,
            originalFullPath?.takeIf { original == target && it != fullPath })
        rows.add(if (selection == null) targetRow else LinearLayout(value.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            colorKey("file:target")
            applyCardGeometry()
            targetRow.setPadding(0,0,0,0)
            addView(targetRow,LinearLayout.LayoutParams(0,-2,1f))
            addView(selection,LinearLayout.LayoutParams(
                value.context.rexDp(48f).toInt(),value.context.rexDp(48f).toInt()))
        })
    }
    if (!relativeDir.isNullOrBlank())
        rows.add(businessValue("所在目录",relativeDir,role,"file:relative",false))
    if (!original.isNullOrBlank() && original != target)
        rows.add(businessValue("原始名称",original,role,"file:original",false,"business_original_name").apply {
            if (originalFullPath != null) findViewWithTag<TextView>("business_original_name").copyPath(originalFullPath)
        })
    group(host,rows,role)
}

private fun TextView.copyPath(path: String, other: String? = null) {
    contentDescription = path
    fun copy(value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("完整路径",value))
        android.widget.Toast.makeText(context,"已复制完整路径",android.widget.Toast.LENGTH_SHORT).show()
    }
    setOnLongClickListener {
        if (other == null) copy(path)
        else RexMeeDialogs.options(context as android.app.Activity,"复制完整路径",arrayOf("复制目标路径","复制原始路径")) { i ->
            copy(if (i == 0) path else other)
        }
        true
    }
}

internal fun HubWidgets.businessParameters(host: LinearLayout, parameters: List<MovieNamingReviewParameter>) {
    if (parameters.isEmpty()) return
    val role = GroupRole.PARAMETER
    val labels = mapOf("source" to "片源","resolution" to "分辨率","videoCodec" to "视频编码",
        "bitDepth" to "位深","audio" to "音频","spatialAudio" to "空间音频","hdr" to "HDR",
        "edition" to "版本","releaseGroup" to "发布组")
    group(host,listOf(businessActionRow("命名参数",null,"",role,true)) +
        parameters.map { field(labels[it.field] ?: it.field,it.value,role,short = true) },role)
}

/** Display order is independent of the reviewed/executable sequence.
 * Stable sort preserves each kind's original relative order and all unknown rows. */
internal fun businessAssetDisplayLabel(label: String): String =
    if (label == "封面") "海报" else label

internal fun businessAssetDisplayRank(label: String): Int = when (businessAssetDisplayLabel(label)) {
    "海报" -> 0
    "背景图" -> 1
    "集缩略图" -> 2
    "NFO" -> 3
    else -> 4
}

internal fun HubWidgets.businessAssets(host: LinearLayout, assets: List<BusinessAssetRow>) {
    if (assets.isEmpty()) return
    val role = GroupRole.ASSET
    val rows = listOf(businessActionRow("刮削资料",null,"",role,true)) + assets.sortedBy { businessAssetDisplayRank(it.label) }.flatMap { asset ->
        val value = listOfNotNull(asset.name.takeIf { it.isNotBlank() },asset.source)
            .joinToString(" · ") + (asset.original?.takeIf { it != asset.name }
                ?.let { "\n原始名称：$it" } ?: "")
        val line = businessActionRow(businessAssetDisplayLabel(asset.label),value,asset.action,role,inlineValue = true,bindAction=asset.bindAction).apply {
            asset.control?.let { addView(it) }
            if (asset.paths.isNotEmpty()) findViewWithTag<TextView>("business_asset_value")?.apply {
                contentDescription = asset.paths.joinToString("\n")
                if (asset.paths.size == 1) copyPath(asset.paths.single())
            }
            colorKey("asset:${asset.label}:${asset.name}")
        }
        listOfNotNull(line,asset.issue?.let {
            groupText(asset.label + " · " + it,role,14f,true).apply { tag = "business_issue" }
        })
    }
    group(host,rows,role)
}

/** Display label only; classification cannot control the plan or the write path. */
internal fun businessAssetLabel(name: String): String = when (name.substringBeforeLast('.').lowercase(java.util.Locale.ROOT)) {
    "poster" -> "海报"
    "fanart" -> "背景图"
    "movie", "tvshow" -> if (name.endsWith(".nfo",true) || name == "movie") "NFO" else name
    else -> if (name.endsWith(".nfo",true)) "NFO" else "配套文件"
}

/** Only the already-confirmed ordinary match explanation is redundant.
 * Preserve the input reason for uncertain/disabled or other candidate states. */
internal fun companionReviewLabel(candidate: com.rexmee.app.core.MediaSidecarCandidate): String =
    businessAssetDisplayLabel(candidate.kind.label) + " · " + candidate.source.name +
        if (candidate.suggested && candidate.selectable && candidate.reason == "与正片或专属作品目录相符")
            "" else candidate.reason.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
