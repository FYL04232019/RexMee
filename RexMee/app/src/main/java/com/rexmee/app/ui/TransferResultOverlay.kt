package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** A short, non-modal result overlay. Unknown results are never shown as success. */
internal enum class TransferFeedbackState { SUCCESS, FAILURE, UNCERTAIN }

internal object TransferResultOverlay {
    private const val RESULT_TAG = "rexmee_transfer_result_overlay"

    fun show(activity: Activity, colors: RexMeeColors,
             state: TransferFeedbackState, detail: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val root = activity.window.decorView as? FrameLayout ?: return
        val iconRes: Int
        val tone: FlowTone
        val label: String
        val duration: Long
        when (state) {
            TransferFeedbackState.SUCCESS -> {
                iconRes = com.rexmee.app.R.drawable.ms_check_circle
                tone = FlowTone.DONE
                label = "已转存"
                duration = 1200L
            }
            TransferFeedbackState.FAILURE -> {
                iconRes = com.rexmee.app.R.drawable.ms_highlight_off
                tone = FlowTone.ERROR
                label = "转存失败"
                duration = 1900L
            }
            TransferFeedbackState.UNCERTAIN -> {
                iconRes = com.rexmee.app.R.drawable.ms_error_outline
                tone = FlowTone.WARNING
                label = "状态待确认"
                duration = 2300L
            }
        }
        root.findViewWithTag<View>(RESULT_TAG)?.let { old ->
            val layer = old.parent as? RexMeeShadowHost
            if (layer != null) root.removeView(layer) else (old.parent as? ViewGroup)?.removeView(old)
        }
        val px = { value: Float -> activity.rexDp(value).toInt() }
        val surface = LinearLayout(activity).apply {
            tag = RESULT_TAG
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(px(10f), px(16f), px(10f), px(12f))
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = "$label。$detail"
        }
        surface.addView(materialSymbolView(activity, iconRes, colors.flowField(tone).foreground),
            LinearLayout.LayoutParams(px(40f), px(40f)))
        surface.addView(RexMeeTextView(activity).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(colors.flowField(tone).foreground)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(9f) })
        surface.flowBlock(tone, colors)
        surface.cleanSurfaceShadow(colors, SurfaceDepth.FLOATING, capsule = false)
        val chrome = ChromeMetrics(activity)
        val card = RexMeeShadowHost(activity).apply {
            setPadding(chrome.side,chrome.gap,chrome.side,chrome.gap)
            gravity = Gravity.CENTER
            val width = root.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            addView(surface, LinearLayout.LayoutParams(minOf(px(180f),width - 2*chrome.side), -2))
        }
        root.addView(card, FrameLayout.LayoutParams(-1, -1))
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(140L).start()
        surface.announceForAccessibility("$label。$detail")
        Handler(Looper.getMainLooper()).postDelayed({
            if (card.parent != null) {
                card.animate().alpha(0f).setDuration(140L).withEndAction {
                    (card.parent as? ViewGroup)?.removeView(card)
                }.start()
            }
        }, duration)
    }
}
