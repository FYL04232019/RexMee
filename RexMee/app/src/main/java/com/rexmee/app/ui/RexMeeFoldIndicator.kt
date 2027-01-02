package com.rexmee.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.view.TouchDelegate
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageView

/** Measure the original Material vector's visible pixels, not its transparent
 * 24dp viewport. Matrix transforms retain its size and original artwork. */
internal class OpticalFoldIndicator(context: Context, ink: Int, private val horizontal: Boolean,
    resource: Int = com.rexmee.app.R.drawable.ms_chevron_right) : ImageView(context) {
    private val artSize = CardGeometry.px(context, 24)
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
        slotWidth=kotlin.math.ceil(bounds.width().toDouble()).toInt()+2
        slotHeight=kotlin.math.ceil(bounds.height().toDouble()).toInt()+2
        val matrix=Matrix().apply {
            setScale(size/art.intrinsicWidth.coerceAtLeast(1),size/art.intrinsicHeight.coerceAtLeast(1))
            postConcat(turn)
            postTranslate(1f-bounds.left,1f-bounds.top)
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

/** A single independent compact target in a row delegates at least 48dp,
 * clamped to the row's real hit area; it does not enlarge layout measurement. */
internal fun View.expandIndependentTouch(row: LinearLayout) {
    fun updateTouchRegion() {
        if (row.width == 0 || row.height == 0) return
        if (visibility != View.VISIBLE || !isEnabled) {
            row.touchDelegate = null
            return
        }
        val target = CardGeometry.px(context,48)
        val rect = Rect()
        getHitRect(rect)
        val x = (rect.centerX()-target/2).coerceIn(0,(row.width-target).coerceAtLeast(0))
        val y = (rect.centerY()-target/2).coerceIn(0,(row.height-target).coerceAtLeast(0))
        row.touchDelegate = TouchDelegate(Rect(x,y,minOf(x+target,row.width),minOf(y+target,row.height)),this)
    }
    row.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> updateTouchRegion() }
    addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> updateTouchRegion() }
}
