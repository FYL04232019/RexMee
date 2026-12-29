package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt
import android.widget.LinearLayout
import android.widget.TextView

internal enum class FlowTone {
    PREVIEW, ACTIVE, DONE, WARNING, ERROR;
    fun fill(palette: RexMeeColors) = palette.flowFill(this)
}

/** Paint only foregrounds on the grouped surface. Nested badges, independent
 * buttons, image tiles and input fields keep their own contrasting surfaces.
 * No business view/listener or displayed value is replaced. */
internal fun View.paintGroupForeground(ink: Int, disabledInk: Int, root: Boolean = true,
    actionColors: RexMeeColors? = null, actionField: Diffusion.Field? = null) {
    if (!root && background != null && this !is android.widget.CompoundButton) return
    when (this) {
        is TextView -> {
            if (actionColors == null || actionField == null ||
                !SurfaceInk.applyBlueAction(this,actionColors,actionField))
                setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                    intArrayOf(disabledInk, ink)))
            if (this is android.widget.CompoundButton) {
                tintChoice(if (isEnabled) ink else disabledInk)
            }
            if (this is android.widget.EditText) setHintTextColor(ink)
            else {
                setSingleLine(false)
                maxLines = Int.MAX_VALUE
                ellipsize = null
            }
        }
        is android.widget.ImageView -> if (colorFilter != null) { SurfaceInk.forgetTint(this); setColorFilter(ink) }
        is ViewGroup -> for (i in 0 until childCount) getChildAt(i).paintGroupForeground(ink, disabledInk, false, actionColors, actionField)
    }
}

internal fun View.flowBlock(tone: FlowTone, palette: RexMeeColors) {
    fun px(n: Int) = context.rexDp(n.toFloat()).toInt()
    removeSurfaceShadow()
    elevation = 0f
    stateListAnimator = null
    // A state block has a fixed semantic identity, never an ordinary color
    // allocation. Reused rows must release their former decoration.
    GroupedRowColors.release(this)
    ExteriorDepth.bind(this, SurfaceDepth.CARD, palette)
    SurfaceInk.releaseOrdinary(this)
    val fill = tone.fill(palette)
    val field = Diffusion.single(fill, ink = palette.flowInk())
    backgroundTintList = null
    background = DiffuseDrawable(field, fill, semanticStatus = true).apply {
        cornerRadius = context.rexDp(20f)
    }
    minimumHeight = maxOf(minimumHeight, px(48))
    applyCardGeometry()
    paintGroupForeground(palette.flowInk(), palette.flowInk(), actionColors = palette, actionField = field)
}

internal fun HubWidgets.groupRow(row: View, index: Int, count: Int, current: Boolean = false,
                                 role: GroupRole = GroupRole.LIST): LinearLayout.LayoutParams {
    val ctx = row.context
    val palette = rowPalette()
    val outer = ctx.rexDp(20f).toFloat()
    val inner = ctx.rexDp(4f).toFloat()
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    row.removeSurfaceShadow()
    row.elevation = 0f
    row.stateListAnimator = null
    row.minimumHeight = maxOf(row.minimumHeight, ctx.rexDp(48f).toInt())
    row.isSelected = current
    if (row is android.widget.RadioButton) row.isChecked = current
    GroupedRowColors.bind(row, palette, role, top, bottom, current)
    ExteriorDepth.bind(row, SurfaceDepth.CARD, palette, index)
    row.applyCardGeometry()
    if (row is TextView) VisualAlignment.groupedText(row)
    return LinearLayout.LayoutParams(-1, -2).apply {
        if (index > 0) topMargin = ctx.rexDp(2f).toInt().coerceAtLeast(1)
    }
}

internal fun styleFlowButtons(dialog: AlertDialog, palette: RexMeeColors) {
    val buttons = listOfNotNull(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), dialog.getButton(AlertDialog.BUTTON_NEGATIVE),
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)).filter { it.visibility != View.GONE }
    val original = buttons.firstOrNull()?.parent as? ViewGroup ?: return
    if (original is FlowFooter || buttons.any { it.parent !== original }) return
    val container = original.parent as? ViewGroup ?: return
    val index = container.indexOfChild(original)
    val footer = FlowFooter(original.context).apply { id = original.id }
    // Keep AlertController's actual buttons, including their listeners and enabled state.
    for (button in buttons) {
        val primary = button === dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        original.removeView(button)
        footer.addView(button, -2, -2)
        button.paintFlowAction(palette, primary)
    }
    container.removeViewAt(index)
    container.addView(footer, index, original.layoutParams.apply {
        width = -1
        height = -2
    })
}

/** Own the painted bounds independently of the platform button bar and its spacer. */
internal fun flowActions(palette: RexMeeColors, primary: android.widget.TextView,
                         cancel: android.widget.TextView? = null): ViewGroup =
    FlowFooter(primary.context).apply {
        listOfNotNull(cancel, primary).forEach {
            it.paintFlowAction(palette, it === primary)
            addView(it, -2, -2)
        }
    }

private fun android.widget.TextView.paintFlowAction(palette: RexMeeColors, primary: Boolean) {
        apply {
            fun px(dp: Int) = context.rexDp(dp.toFloat()).roundToInt()
            setSingleLine(false)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            includeFontPadding = false
            stateListAnimator = null
            elevation = 0f
            backgroundTintList = null
            semanticAction(palette,primary,999f)
            val pad = px(16)
            setPadding(pad, px(6), pad, px(6))
            minHeight = px(48)
            minimumHeight = minHeight
            minWidth = px(48)
            minimumWidth = minWidth
        }
}

internal class FlowFooter(context: android.content.Context) : ViewGroup(context) {
    // Layout only: the sheet or page paints the single background.
    init { background = null }
    private val gap = context.rexDp(8f).roundToInt()
    private val side = context.rexDp(16f).roundToInt()
    private var stacked = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = MeasureSpec.getSize(widthMeasureSpec)
        val available = (limit - 2 * side).coerceAtLeast(0)
        val maxWidth = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST)
        val natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var total = 0
        var tallest = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(maxWidth, natural)
            total += child.measuredWidth + if (i == 0) 0 else gap
            tallest = maxOf(tallest, child.measuredHeight)
        }
        VisualAlignment.footerControls((0 until childCount).mapNotNull { getChildAt(it) as? TextView },
            context.rexDp(6f).roundToInt())
        stacked = total > available
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.measure(MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY))
        }
        val height = 2 * gap + if (stacked) childCount * tallest + (childCount - 1) * gap else tallest
        // AlertDialogLayout reserves this height before assigning space to the scroll body.
        if (minimumHeight != height) minimumHeight = height
        setMeasuredDimension(limit, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var end = width - side
        var bottom = height - gap
        for (i in childCount - 1 downTo 0) {
            val child = getChildAt(i)
            child.layout(end - child.measuredWidth, bottom - child.measuredHeight, end, bottom)
            if (stacked) bottom = child.top - gap else end = child.left - gap
        }
    }
}

/** One semantic surface for a title and its own real summary. Other warnings or
 * distinct information remain separate. The summary may change during review. */
internal class FlowStatusCard(context: android.content.Context, palette: RexMeeColors,
    title: CharSequence, tone: FlowTone, summary: CharSequence? = null) : LinearLayout(context) {
    private val summaryView = RexMeeTextView(context).apply {
        tag = "flow_status_summary"
        textSize = 14f
        setLineSpacing(0f, 1.1f)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    init {
        orientation = VERTICAL
        tag = "flow_status_card"
        addView(RexMeeTextView(context).apply {
            tag = "flow_status_title"
            text = title
            textSize = 21f
            setLineSpacing(0f, 1.1f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }, LayoutParams(-1, -2))
        addView(summaryView, LayoutParams(-1, -2))
        updateSummary(summary)
        flowBlock(tone, palette)
    }

    fun updateTitle(title: CharSequence) {
        findViewWithTag<TextView>("flow_status_title").text = title
    }

    fun updateSummary(summary: CharSequence?) {
        summaryView.text = summary ?: ""
        summaryView.visibility = if (summary.isNullOrBlank()) View.GONE else View.VISIBLE
        // Geometry is calculated from visible children, also on a subsequent
        // dynamic transition from an empty to a non-empty summary.
        applyCardGeometry()
    }
}

internal fun flowHeading(host: Activity, card: FlowStatusCard): LinearLayout {
    val margin = host.rexDp(16f).toInt()
    return LinearLayout(host).apply {
        setPadding(margin, margin / 2, margin, margin / 2)
        addView(card, LinearLayout.LayoutParams(-1, -2))
    }
}

internal fun flowHeading(host: Activity, title: CharSequence, tone: FlowTone,
    summary: CharSequence? = null): LinearLayout =
    flowHeading(host, FlowStatusCard(host,RexMeeDialogs.palette(host),title,tone,summary))

internal fun transferPreview(host: Activity, colors: RexMeeColors, path: String,
                             names: List<String>, warning: String? = null): View {
    val ui = HubWidgets(host, colors)
    fun px(n: Int) = host.rexDp(n.toFloat()).roundToInt()
    return ui.column().apply {
        setPadding(px(16), px(8), px(16), px(8))
        ui.group(this, listOf(ui.field("目标目录", path, GroupRole.TARGET)), GroupRole.TARGET)
        ui.group(this, names.map { name ->
            ui.groupText(name, GroupRole.PLAN).apply { setPadding(px(12), px(8), px(12), px(8)) }
        }, GroupRole.PLAN)
        warning?.let { addView(ui.caption(it).apply { flowBlock(FlowTone.WARNING, colors) }) }
    }
}
