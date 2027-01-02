package com.rexmee.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.view.TouchDelegate
import android.view.MotionEvent
import java.util.WeakHashMap
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageView

/** Measure the original Material vector's visible pixels, not its transparent
 * 24dp viewport. Matrix transforms retain its size and original artwork. */
internal class OpticalFoldIndicator(context: Context, ink: Int, private val horizontal: Boolean,
    resource: Int = com.rexmee.app.R.drawable.ms_chevron_right, sizeDp: Int = 24) : ImageView(context) {
    val guard = 1 // physical pixel for antialiasing, counted once in the visible gap
    private val artSize = CardGeometry.px(context, sizeDp)
    private val sourceBounds: RectF
    internal var foldAngle = 0f
        private set
    private var slotWidth = artSize
    private var slotHeight = artSize
    init {
        setImageResource(resource)
        SurfaceInk.register(this,resource)
        setColorFilter(ink)
        scaleType = ScaleType.MATRIX
        val art = requireNotNull(drawable)
        val old = Rect(art.bounds)
        val bitmap = Bitmap.createBitmap(artSize,artSize,Bitmap.Config.ARGB_8888)
        art.setBounds(0,0,artSize,artSize)
        art.draw(Canvas(bitmap))
        var l=artSize; var t=artSize; var r=0; var b=0
        for (y in 0 until artSize) for (x in 0 until artSize) {
            if (Color.alpha(bitmap.getPixel(x,y)) != 0) {
                l=minOf(l,x); t=minOf(t,y); r=maxOf(r,x+1); b=maxOf(b,y+1)
            }
        }
        bitmap.recycle()
        art.bounds=old
        // A non-rendering graphics backend cannot prove transparent insets.
        sourceBounds=if (l<r && t<b) RectF(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat())
            else RectF(0f,0f,artSize.toFloat(),artSize.toFloat())
        minimumWidth=0
        minimumHeight=0
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable=false
        isFocusable=false
        showFoldState(false)
    }
    fun showFoldState(expanded: Boolean) {
        foldAngle=if (horizontal) { if (expanded) 180f else 0f } else { if (expanded) -90f else 90f }
        val art=requireNotNull(drawable)
        val size=artSize.toFloat()
        val turn=Matrix().apply { setRotate(foldAngle,size/2,size/2) }
        val bounds=RectF(sourceBounds)
        turn.mapRect(bounds)
        // One physical pixel on each side protects antialiasing, not a dp pad.
        slotWidth=kotlin.math.ceil(bounds.width().toDouble()).toInt()+2*guard
        slotHeight=kotlin.math.ceil(bounds.height().toDouble()).toInt()+2*guard
        val matrix=Matrix().apply {
            setScale(size/art.intrinsicWidth.coerceAtLeast(1),size/art.intrinsicHeight.coerceAtLeast(1))
            postConcat(turn)
            postTranslate(guard-bounds.left,guard-bounds.top)
        }
        imageMatrix=matrix
        layoutParams?.let { lp ->
            if (lp.width!=slotWidth || lp.height!=slotHeight) {
                lp.width=slotWidth; lp.height=slotHeight; layoutParams=lp
            }
        }
    }
    fun foldIndicatorParams()=LinearLayout.LayoutParams(slotWidth,slotHeight)
    /** A separate action is expanded only at hit-testing time. It never adds
     * transparent measurement space or steals clicks from independent children. */
    fun independentAction(row: LinearLayout, click: () -> Unit) {
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable=true
        isFocusable=true
        setOnClickListener { click() }
        expandIndependentTouch(row)
    }
}

/** Ordinary folding rows keep the existing up/down direction and row click. */
internal fun foldIndicator(context: Context, ink: Int): OpticalFoldIndicator =
    OpticalFoldIndicator(context,ink,false)

/** One router per row. Resolve current bounds on DOWN (visibility, enabled
 * state and parentage can change without a layout), and keep that owner until
 * UP/CANCEL. Android dispatches directly to clickable children first. */
private class RowTargets(private val row: LinearLayout, private val previous: TouchDelegate?) :
    TouchDelegate(Rect(),row) {
    val targets = WeakHashMap<View,Int>()
    private var active: TouchDelegate? = null

    private fun pick(event: MotionEvent): TouchDelegate? {
        val size = CardGeometry.px(row.context,48)
        val x = event.x.toInt()
        val y = event.y.toInt()
        val hit = Rect()
        var distance = Int.MAX_VALUE
        var owner: TouchDelegate? = null
        for (i in 0 until row.childCount) {
            val peer = row.getChildAt(i)
            if (peer.visibility != View.VISIBLE || peer.width == 0 || peer.height == 0) continue
            peer.getHitRect(hit)
            if (hit.contains(x,y) && (peer.isClickable || peer.isLongClickable)) return null
        }
        for ((peer,endInset) in targets) {
            if (!peer.isEnabled || !peer.isClickable || peer.width == 0 || peer.height == 0) continue
            var ancestor = peer
            while (ancestor.visibility == View.VISIBLE && ancestor.parent !== row) {
                ancestor = ancestor.parent as? View ?: break
            }
            if (ancestor.visibility != View.VISIBLE || ancestor.parent !== row) continue
            hit.set(0,0,peer.width,peer.height)
            row.offsetDescendantRectToMyCoords(peer,hit)
            val right = (row.width-endInset).coerceAtLeast(0)
            val w = maxOf(hit.width(),size).coerceAtMost(right)
            val h = maxOf(hit.height(),size).coerceAtMost(row.height)
            val left = (hit.centerX()-w/2).coerceIn(0,right-w)
            val top = (hit.centerY()-h/2).coerceIn(0,row.height-h)
            val area = Rect(left,top,left+w,top+h)
            if (!area.contains(x,y)) continue
            val delta = kotlin.math.abs(hit.centerX()-x) + kotlin.math.abs(hit.centerY()-y)
            if (delta < distance) {
                owner = TouchDelegate(area,peer)
                distance = delta
            }
        }
        return owner
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            active = null
            if (previous?.onTouchEvent(event) == true) {
                active = previous
                return true
            }
            active = pick(event)
        }
        val delegate = active ?: return false
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
            active = null
        return delegate.onTouchEvent(event)
    }
}

internal fun View.expandIndependentTouch(row: LinearLayout, endInset: Int = 0) {
    val current = row.touchDelegate
    val router = current as? RowTargets ?: RowTargets(row,current).also { row.touchDelegate = it }
    router.targets[this] = endInset
}
