package com.rexmee.app.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.widget.CompoundButton
import java.util.WeakHashMap

/** The shell supplies the full continuous backdrop. It never recolors child
 * card surfaces, navigation, dialog windows, inputs or status surfaces. */
internal class PageBackdrop(
    private val colors: RexMeeColors,
    private val root: View,
    private val scroll: View,
    private val content: ViewGroup,
    private val loading: View
) {
    private val dark = Color.luminance(colors.surface) < .5f
    internal var route: PageRoute = PageRoute.DISCOVER
        private set
    internal var fill: Int = colors.pageFill(route)
        private set

    private data class Applied(val original: android.content.res.ColorStateList, val ink: Int)
    private val adjusted = WeakHashMap<TextView, Applied>()

    init {
        show(route)
        content.viewTreeObserver.addOnPreDrawListener {
            paintExposedText()
            true
        }
    }
    fun show(next: PageRoute) {
        route = next
        fill = colors.pageFill(next)
        // Both are the same continuous page, including viewport filler and
        // floating navigation gaps. Loading preserves its spinner/touch barrier.
        root.setBackgroundColor(fill)
        scroll.setBackgroundColor(fill)
        loading.setBackgroundColor(fill)
        paintExposedText()
    }

    internal fun paintExposedText() {
        if (dark) return // existing dark secondary ink passes the entire pool
        fun noSurface(view: View): Boolean {
            val bg = view.background
            return view === content || bg == null || (bg is ColorDrawable && Color.alpha(bg.color) == 0)
        }
        fun remainsBare(view: View): Boolean {
            var node: View? = view
            while (node != null && node !== content) {
                if (!noSurface(node)) return false
                node = node.parent as? View
            }
            return node === content
        }
        // Only walk previously adjusted views that could have moved onto a
        // card; ordinary opaque card/controls are not traversed at every draw.
        adjusted.entries.toList().forEach { (view, previous) ->
            if (!remainsBare(view)) {
                if (view.currentTextColor == previous.ink) view.setTextColor(previous.original)
                adjusted.remove(view)
            }
        }
        fun visit(view: View) {
            if (view.visibility != View.VISIBLE || !noSurface(view)) return
            if (view is TextView && view !is Button && view !is EditText && view !is CompoundButton) {
                val current = view.currentTextColor
                val secondary = current == colors.secondaryText || PageTextRoles.isSecondary(view)
                if (current != colors.pageSecondaryText() && secondary &&
                    GroupColorPool.contrast(fill,current) < 4.5) {
                    adjusted[view] = Applied(view.textColors,colors.pageSecondaryText())
                    view.setTextColor(colors.pageSecondaryText())
                }
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(content)
    }
}

/** Explicit role for existing secondary labels with a specialized ink (e.g.
 * discovery year). No persistent tags or other view/business metadata. */
internal object PageTextRoles {
    private val secondary = WeakHashMap<TextView, Unit>()
    fun markSecondary(view: TextView) { secondary[view] = Unit }
    fun isSecondary(view: TextView) = secondary.containsKey(view)
}
