package com.rexmee.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView

/** The shared media-only shape. No bitmap data is persisted or transformed. */
internal object ArtworkGeometry {
    const val RADIUS_DP = 8f
    fun radius(context: Context) = context.rexDp(RADIUS_DP)
    fun clipViewport(view: View, fill: Int) {
        view.background = roundedFill(view.context, fill, RADIUS_DP)
        view.outlineProvider = ViewOutlineProvider.BACKGROUND
        view.clipToOutline = true
    }
    fun frame(context: Context, fill: Int) = FrameLayout(context).apply {
        clipViewport(this, fill)
    }
}

/** FIT_CENTER clips the actual displayed image, not the letterboxed View.
 * CENTER_CROP clips the viewport, retaining the original scaling behavior. */
internal class RexMeeArtworkView(context: Context) : ImageView(context) {
    private val clip = Path()
    internal fun visibleArtworkBounds(): RectF {
        val content = RectF(paddingLeft.toFloat(), paddingTop.toFloat(),
            (width - paddingRight).toFloat(), (height - paddingBottom).toFloat())
        val image = drawable ?: return content
        val bounds = RectF(image.bounds)
        imageMatrix.mapRect(bounds)
        bounds.offset(paddingLeft.toFloat(), paddingTop.toFloat())
        return if (bounds.intersect(content)) bounds else content
    }

    override fun onDraw(canvas: Canvas) {
        val bounds = visibleArtworkBounds()
        val radius = minOf(ArtworkGeometry.radius(context), bounds.width() / 2, bounds.height() / 2)
        if (radius <= 0f) { super.onDraw(canvas); return }
        clip.reset()
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipPath(clip)
        super.onDraw(canvas)
        canvas.restoreToCount(saved)
    }
}
