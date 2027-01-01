package com.rexmee.app.ui

import android.view.View
import android.widget.CompoundButton
import android.widget.LinearLayout

/** Selection is supplied by the reviewed plan, never inferred from visibility. */
internal enum class ReviewChoice { NONE, PARTIAL, ALL }
internal fun workChoice(keys: Set<String>, selected: Set<String>): ReviewChoice =
    when {
        keys.isEmpty() || keys.none { it in selected } -> ReviewChoice.NONE
        keys.all { it in selected } -> ReviewChoice.ALL
        else -> ReviewChoice.PARTIAL
    }
internal fun toggleWork(keys: Set<String>, selected: MutableSet<String>) {
    if (keys.any { it in selected }) selected.removeAll(keys) else selected.addAll(keys)
}

/** The shared compound-card control: leading selection, trailing independent
 * horizontal fold. It never changes execution authority or a plan on fold. */
internal class ReviewCardControls(
    val details: View?, val onSelect: () -> Unit, val onPoster: (() -> Unit)? = null,
    val enabled: Boolean = true, initiallyExpanded: Boolean = false,
    val result: Boolean = false,
    val enter: (() -> Unit)? = null,
    val onExpandedChanged: (Boolean) -> Unit = {}
) {
    private var expanded = initiallyExpanded
    private var updateFold: (() -> Unit)? = null
    fun setExpanded(open: Boolean) {
        expanded = open
        updateFold?.invoke()
    }
    private var selector: CompoundButton? = null
    private var card: LinearLayout? = null
    fun bindLeading(row: LinearLayout, colors: RexMeeColors) {
        if (result) return
        card = row
        val choice = selectionIndicator(row.context,colors,false,multiple=true).compactChoice(visualOnly = true)
        selector = choice
        row.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host,info)
                info.isCheckable = enabled
                info.isChecked = choice.isChecked
            }
        }
        row.addView(choice,LinearLayout.LayoutParams(choice.selectionSlotWidth(),requireNotNull(choice.compoundDrawables[2]).intrinsicHeight))
    }
    fun bindTrailing(row: LinearLayout, ink: Int) {
        val icon = OpticalFoldIndicator(row.context,ink,true)
        if (result && details != null) icon.tag = "organize_result_toggle"
        if (enter != null) {
            icon.contentDescription = "进入详情"
            row.addView(icon,icon.foldIndicatorParams())
            icon.independentAction(row,enter)
            return
        }
        val content = details ?: return
        fun display() {
            icon.showFoldState(expanded)
            content.visibility = if (expanded) View.VISIBLE else View.GONE
            icon.contentDescription = if (expanded) "收起详情" else "展开详情"
        }
        updateFold = ::display
        display()
        row.addView(icon,icon.foldIndicatorParams())
        icon.independentAction(row) { expanded = !expanded; display(); onExpandedChanged(expanded) }
    }
    fun refresh(state: ReviewChoice) {
        selector?.showChoice(state)
        selector?.isEnabled = enabled
        card?.let {
            it.isSelected = state != ReviewChoice.NONE
            GroupedRowColors.updateSelection(it,it.isSelected)
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) card?.stateDescription = when(state) {
            ReviewChoice.NONE -> "未选择"
            ReviewChoice.PARTIAL -> "部分选择"
            ReviewChoice.ALL -> "已选择"
        }
    }
}
