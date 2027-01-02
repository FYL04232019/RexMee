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
    if (this is ObjectCardIcon) {
        actionField?.cardIndex?.let(::applyIdentity)
        return
    }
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
    val field = palette.flowField(tone)
    backgroundTintList = null
    background = DiffuseDrawable(field, fill, semanticStatus = true).apply {
        cornerRadius = context.rexDp(20f)
    }
    minimumHeight = maxOf(minimumHeight, px(48))
    applyCardGeometry()
    paintGroupForeground(field.foreground, field.foreground, actionColors = palette, actionField = field)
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

internal fun styleFlowButtons(dialog: AlertDialog, palette: RexMeeColors, actions: AlertActions) {
    val buttons = listOf(
        AlertDialog.BUTTON_NEUTRAL to actions.neutral,
        AlertDialog.BUTTON_NEGATIVE to actions.negative,
        AlertDialog.BUTTON_POSITIVE to if (palette.darkTheme) actions.darkPositive else actions.positive
    ).mapNotNull { (slot, role) ->
        val button = dialog.getButton(slot)?.takeUnless { it.visibility == View.GONE } ?: return@mapNotNull null
        button to requireNotNull(role) { "Missing explicit role for alert button $slot" }
    }
    val original = buttons.firstOrNull()?.first?.parent as? ViewGroup ?: return
    if (original is FlowFooter || buttons.any { it.first.parent !== original }) return
    val container = original.parent as? ViewGroup ?: return
    val index = container.indexOfChild(original)
    val footer = FlowFooter(original.context).apply { id = original.id }
    // Keep AlertController's actual buttons, including their listeners and enabled state.
    for ((button, role) in buttons) {
        original.removeView(button)
        footer.addView(button, -2, -2)
        button.paintFlowAction(palette, role)
    }
    container.removeViewAt(index)
    container.addView(footer, index, original.layoutParams.apply {
        width = -1
        height = -2
    })
}

/** Own the painted bounds independently of the platform button bar and its spacer. */
internal fun flowActions(palette: RexMeeColors, vararg actions: Pair<TextView, ActionRole>): FlowFooter =
    FlowFooter(actions.first().first.context).apply {
        for ((button, role) in actions) {
            button.paintFlowAction(palette, role)
            addView(button, -2, -2)
        }
    }

private fun TextView.paintFlowAction(palette: RexMeeColors, role: ActionRole) {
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
            semanticAction(palette, role, 999f)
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
    private var side = SheetGeometry.px(context,SheetGeometry.SIDE_DP)
    private var verticalGap = SheetGeometry.px(context,SheetGeometry.HALF_SECTION_DP)
    private var stacked = false
    fun useEnclosingSheet() {
        side = 0
        verticalGap = 0
        requestLayout()
    }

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
        val height = 2 * verticalGap + if (stacked) childCount * tallest + (childCount - 1) * gap else tallest
        // AlertDialogLayout reserves this height before assigning space to the scroll body.
        if (minimumHeight != height) minimumHeight = height
        setMeasuredDimension(limit, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var end = width - side
        var bottom = height - verticalGap
        for (i in childCount - 1 downTo 0) {
            val child = getChildAt(i)
            child.layout(end - child.measuredWidth, bottom - child.measuredHeight, end, bottom)
            if (stacked) bottom = child.top - gap else end = child.left - gap
        }
    }
}

/** One semantic surface for a title and its own real summary. Other warnings or
 * distinct information remain separate. The summary may change during review. */
internal class FlowStatusCard(context: android.content.Context, private val palette: RexMeeColors,
    title: CharSequence, private val tone: FlowTone, summary: CharSequence? = null) : LinearLayout(context) {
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

    private fun titleRow(): LinearLayout {
        val title = findViewWithTag<TextView>("flow_status_title")
        if (title.parent !== this) return title.parent as LinearLayout
        removeView(title)
        val row = LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            addView(title,LayoutParams(0,-2,1f))
        }
        addView(row,0,LayoutParams(-1,-2))
        return row
    }

    fun selectAll() = android.widget.CheckBox(context).trailingChoice(palette).apply {
        text = "全选"
        compactLabelledChoice()
        tag = "work_select_all"
        titleRow().addView(this,LayoutParams(-2,-2))
        this@FlowStatusCard.flowBlock(tone,palette)
    }

    fun backButton(up: () -> Unit) = OpticalFoldIndicator(context,palette.text,true,
        com.rexmee.app.R.drawable.ms_arrow_back).apply {
        visibility = View.GONE
        contentDescription = "返回上一级"
        val row = titleRow()
        row.addView(this,0,foldIndicatorParams())
        independentAction(row,up)
        this@FlowStatusCard.flowBlock(tone,palette)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val title = findViewWithTag<TextView>("flow_status_title")
        val row = title.parent as? LinearLayout
        if (row == null || row === this) {
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
            return
        }
        val hasControl = (0 until row.childCount).any { row.getChildAt(it) !== title &&
            row.getChildAt(it).visibility == View.VISIBLE }
        val touch = if (hasControl) CardGeometry.px(context,48) else 0
        if (row.minimumHeight != touch) row.minimumHeight = touch
        // Measure actual text/controls first. The unused top half of the
        // hit target contributes to the existing 12dp visual inset once.
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        val inset = CardGeometry.px(context,CardGeometry.INSET_DP)
        val visibleHeight = title.measuredHeight.coerceAtLeast(
            if (hasControl) CardGeometry.px(context,24) else 0)
        val spare = (row.measuredHeight-visibleHeight).coerceAtLeast(0)/2
        val top = (inset-spare).coerceAtLeast(0)
        val lp = summaryView.layoutParams as LayoutParams
        val margin = (CardGeometry.px(context,CardGeometry.LINE_DP)-spare).coerceAtLeast(0)
        if (paddingTop != top || lp.topMargin != margin) {
            setPadding(paddingLeft,top,paddingRight,paddingBottom)
            lp.topMargin = margin
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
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
    return LinearLayout(host).apply {
        SheetGeometry.heading(this)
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
