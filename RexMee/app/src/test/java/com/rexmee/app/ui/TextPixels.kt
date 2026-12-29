package com.rexmee.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.widget.TextView
import org.junit.Assert.assertTrue

/** Draw in the same viewport as ViewGroup.drawChild. Subtract a second
 * rendering without text so surfaces, icons and selection rings cannot pass. */
internal fun TextView.assertTextPixels(): Rect {
    assertTrue("No viewport for $text", width > 0 && height > 0)
    fun sample(): IntArray {
        val b = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.translate(-scrollX.toFloat(),-scrollY.toFloat())
        draw(c)
        return IntArray(width*height).also { b.getPixels(it,0,width,0,0,width,height); b.recycle() }
    }
    val ink = sample()
    val colors = textColors
    val hints = hintTextColors
    val blank = try {
        setTextColor(Color.TRANSPARENT)
        setHintTextColor(Color.TRANSPARENT)
        sample()
    } finally {
        setTextColor(colors)
        if (hints != null) setHintTextColor(hints)
    }
    val bounds = Rect()
    var count = 0
    for (i in ink.indices) if (ink[i] != blank[i]) {
        val x = i % width
        val y = i / width
        bounds.union(x,y,x+1,y+1)
        count++
    }
    assertTrue("Missing glyphs '$text' ${width}x$height scroll=$scrollX,$scrollY layout=${layout.width} left=${layout.getLineLeft(0)} correction=${VisualAlignment.correction(this)} pixels=$count", count >= 3 && bounds.height() > 1)
    return bounds
}
