package com.rexmee.app.ui

import android.animation.ValueAnimator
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
    private var discoveryField: Diffusion.Field? = null
    private var discoveryAccent: Int? = null
    private var transition: ValueAnimator? = null
    private var transitionGeneration = 0

    private fun cancelTransition() {
        transitionGeneration++
        transition?.cancel()
        transition = null
    }

    init {
        show(route)
        SurfaceInk.install(root, colors)
        content.viewTreeObserver.addOnPreDrawListener {
            paintExposedText()
            true
        }
    }
    fun show(next: PageRoute) {
        cancelTransition()
        discoveryField = null
        discoveryAccent = null
        route = next
        fill = colors.pageFill(next)
        // Both are the same continuous page, including viewport filler and
        // floating navigation gaps. Loading preserves its spinner/touch barrier.
        paintField(Diffusion.page(next, dark))
    }

    private fun paintField(field: Diffusion.Field) {
        root.background = DiffuseDrawable(field,fill)
        scroll.background = null
        loading.background = DiffuseDrawable(field,fill)
        paintExposedText()
    }

    /** The category and selected strip receive the same transition frames.
     * Leaving Discover cancels the animator, so stale callbacks cannot tint
     * another destination or overwrite a newly selected category. */
    fun showDiscovery(category: com.rexmee.app.core.DiscoveryCategory,
                      animate: Boolean, updateSelectedAccent: (Int) -> Unit) {
        if (route != PageRoute.DISCOVER) return
        val from = discoveryField
        val fromAccent = discoveryAccent
        cancelTransition()
        val target = DiscoveryPalette.field(category, dark)
        val targetAccent = DiscoveryPalette.accent(category, dark)
        val generation = transitionGeneration
        fun frame(field: Diffusion.Field, accent: Int) {
            if (route != PageRoute.DISCOVER || generation != transitionGeneration) return
            discoveryField = field
            discoveryAccent = accent
            fill = field.stops.last()
            paintField(field)
            updateSelectedAccent(accent)
        }
        if (!animate || from == null || fromAccent == null || from == target) {
            frame(target, targetAccent)
        } else {
            transition = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 200L
                addUpdateListener { value ->
                    val t = value.animatedValue as Float
                    frame(DiscoveryPalette.blend(from,target,t),
                        DiscoveryPalette.blendColor(fromAccent,targetAccent,t))
                }
                start()
            }
        }
    }

    internal fun paintExposedText() {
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
                if (PageTextRoles.isBareBlueAction(view)) {
                    // Only adjust the two approved accent-colored text actions;
                    // never recolor another ink/state supplied by the caller.
                    val previous = adjusted[view]
                    if (previous != null && current == previous.ink &&
                        GroupColorPool.contrast(fill, colors.accent) >= 4.5) {
                        view.setTextColor(previous.original)
                        adjusted.remove(view)
                    } else if (current == colors.accent && GroupColorPool.contrast(fill,current) < 4.5) {
                        val ink = colors.pageBlueActionText()
                        adjusted[view] = Applied(view.textColors,ink)
                        view.setTextColor(ink)
                    }
                } else {
                    val secondary = current == colors.secondaryText || PageTextRoles.isSecondary(view)
                    if (!dark && current != colors.pageSecondaryText() && secondary &&
                        GroupColorPool.contrast(fill,current) < 4.5) {
                        adjusted[view] = Applied(view.textColors,colors.pageSecondaryText())
                        view.setTextColor(colors.pageSecondaryText())
                    }
                }
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(content)
    }
}

/** Explicit roles for existing secondary labels and the only two approved
 * bare blue actions. No persistent tags or other view/business metadata. */
internal object PageTextRoles {
    private val secondary = WeakHashMap<TextView, Unit>()
    private val bareBlueActions = WeakHashMap<TextView, Unit>()
    fun markSecondary(view: TextView) { secondary[view] = Unit }
    fun isSecondary(view: TextView) = secondary.containsKey(view)
    fun markBareBlueAction(view: TextView) { bareBlueActions[view] = Unit }
    fun isBareBlueAction(view: TextView) = bareBlueActions.containsKey(view)
}
