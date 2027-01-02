package com.rexmee.app.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.WeakHashMap

/** The shell owns outer geometry; painted cards own their own internal insets. */
internal object SheetGeometry {
    const val SIDE_DP = CardGeometry.INSET_DP
    const val SECTION_DP = CardGeometry.COMPONENT_DP
    const val HALF_SECTION_DP = SECTION_DP / 2
    fun px(context: Context, dp: Int) = CardGeometry.px(context, dp)

    private val headings = WeakHashMap<View,Boolean>()
    fun heading(view: View) {
        headings[view] = true
        val side = px(view.context,SIDE_DP)
        val half = px(view.context,HALF_SECTION_DP)
        view.setPadding(side,half,side,half)
    }

    // The alert scroll viewport is the single owner of the outside gap.
    // Do not strip the internal padding of a painted surface or input control.
    private fun clearOuterColumn(view: View?) {
        if (view is LinearLayout && view.orientation == LinearLayout.VERTICAL && view.background == null)
            view.setPadding(0,0,0,0)
    }

    fun alertBody(scroll: ScrollView) {
        clearOuterColumn(scroll.getChildAt(0))
        val side = px(scroll.context,SIDE_DP)
        val half = px(scroll.context,HALF_SECTION_DP)
        scroll.setPadding(side,half,side,half)
        scroll.clipToPadding = true
    }

    // ReviewContent already owns all three panel gaps. Remove only their
    // known outer geometry, never a painted row's padding.
    fun enclosedReview(heading: View, scroll: ScrollView, footer: View) {
        if (headings.containsKey(heading)) heading.setPadding(0,0,0,0)
        clearOuterColumn(scroll.getChildAt(0))
        scroll.setPadding(0,0,0,0)
        fun enclosed(view: View) {
            if (view is FlowFooter) view.useEnclosingSheet()
            else if (view is LinearLayout && view.background == null)
                for (i in 0 until view.childCount) enclosed(view.getChildAt(i))
        }
        enclosed(footer)
    }
}

/** Stable inter-section rhythm is based on visible siblings, not childCount.
 * Only sections registered by the common section/group functions are managed.
 * Independently authored text, fields and their own margins are untouched. */
internal class SectionColumn(context: Context) : LinearLayout(context) {
    init { orientation = VERTICAL }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        SectionSpacing.normalize(this)
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}

internal object SectionSpacing {
    private val managed = WeakHashMap<View,Boolean>()
    fun add(host: LinearLayout, section: View) {
        managed[section] = true
        host.addView(section, LinearLayout.LayoutParams(-1,-2))
        normalize(host)
    }
    fun normalize(host: LinearLayout) {
        var previous = false
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i)
            if (child.visibility != View.GONE) {
                if (managed.containsKey(child)) {
                    val lp = child.layoutParams as LinearLayout.LayoutParams
                    val gap = if (previous) SheetGeometry.px(host.context,SheetGeometry.SECTION_DP) else 0
                    if (lp.topMargin != gap) lp.topMargin = gap
                }
                previous = true
            }
        }
    }
}
