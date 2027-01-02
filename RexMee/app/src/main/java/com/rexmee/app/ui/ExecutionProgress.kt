package com.rexmee.app.ui

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.PixelFormat
import kotlin.math.roundToInt
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import com.rexmee.app.core.ExecutionStage

/** One instance per running operation. All mutations and rendering are on the
 * UI thread. Detaching a surface never runs a worker or invokes cancellation. */
internal class ExecutionProgress(
    private val host: Activity,
    private val title: String,
    initial: ExecutionStage,
    private val stop: (() -> Unit)? = null
) : Application.ActivityLifecycleCallbacks {
    private var state = initial
    private var stopping = false
    private var closed = false
    private var dialog: Dialog? = null
    private var render: (() -> Unit)? = null

    init {
        host.application.registerActivityLifecycleCallbacks(this)
        attach()
    }

    fun update(stage: ExecutionStage) {
        if (closed) return
        state = stage
        render?.invoke()
    }

    fun stage(message: String) = update(ExecutionStage(message, state.position))

    fun close() {
        if (closed) return
        closed = true
        host.application.unregisterActivityLifecycleCallbacks(this)
        render = null
        dialog?.dismiss()
        dialog = null
    }

    private fun attach() {
        if (closed || host.isFinishing || host.isDestroyed || dialog?.isShowing == true) return
        val sheet = RexMeeDialogs.bottomDialog(host)
        dialog = sheet
        sheet.setCancelable(false)
        val colors = RexMeeDialogs.palette(host)
        fun dp(n: Int) = host.rexDp(n.toFloat()).roundToInt()
        val card = FlowStatusCard(host, colors, title, FlowTone.ACTIVE, state.message)
        val rail = if(colors.darkTheme) 0xFF092951.toInt() else 0xFF4C6277.toInt()
        val bar = roundedProgress(host,progressInk(colors.flowFill(FlowTone.ACTIVE),rail),rail).apply { max = 1000 }
        card.addView(bar, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(12) })
        val button = stop?.let { request ->
            HubWidgets(host, colors).text("停止", 15f, true).apply {
                contentDescription = "停止" + title.removeSuffix("中")
                setOnClickListener {
                    if (closed || stopping || dialog !== sheet || !sheet.isShowing) return@setOnClickListener
                    stopping = true
                    render?.invoke()
                    request()
                }
            }
        }
        if (button != null) card.addView(flowActions(colors, button to ActionRole.STOP).apply { useEnclosingSheet() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        render = {
            val count = state.position?.let { " · ${it.current}/${it.total}" }.orEmpty()
            card.updateTitle(title + count)
            card.updateSummary(if (stopping) "停止中，等待当前操作结束…\n" + state.summary else state.summary)
            val value = state.permille
            bar.isIndeterminate = value == null
            if (value != null) bar.setProgress(value, false)
            button?.isEnabled = !stopping
            button?.text = if (stopping) "停止中" else "停止"
        }
        render?.invoke()
        sheet.setOnDismissListener {
            if (dialog === sheet) {
                dialog = null
                render = null
            }
        }
        fun empty() = View(host).apply { visibility = View.GONE }
        RexMeeDialogs.showBottomReview(host, sheet, empty(),
            ScrollView(host).apply { addView(card) }, empty())
    }

    override fun onActivityResumed(activity: Activity) { if (activity === host) attach() }
    override fun onActivityDestroyed(activity: Activity) { if (activity === host) close() }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}

/** ProgressBar drives the indeterminate drawable level while visible. This
 * animation never feeds an estimate back to the task or its accessibility value. */
internal class MovingTrack(private val ink: Int, private val rail: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onLevelChange(level: Int): Boolean { invalidateSelf(); return true }
    override fun draw(canvas: Canvas) {
        val r = bounds.height() / 2f
        val width = bounds.width().toFloat()
        paint.color = rail
        canvas.drawRoundRect(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),
            bounds.bottom.toFloat(),r,r,paint)
        val travel = (1f - kotlin.math.cos(level * Math.PI * 2 / 10000).toFloat()) / 2f
        val start = bounds.left + width * .65f * travel
        paint.color = ink
        canvas.drawRoundRect(start,bounds.top.toFloat(),start + width * .35f,bounds.bottom.toFloat(),r,r,paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The progress stroke is drawn over the original rail, not over the outer
 * status card. Resolve the fixed semantic hue on that actually painted face. */
internal fun progressInk(base: Int, rail: Int): Int =
    ForegroundTone.resolve(base, GroupColorPool.luminance(rail) < .30,45,3.0) {
        GroupColorPool.contrast(it,rail)
    }

internal fun roundedProgress(host: android.content.Context, ink: Int, rail: Int): ProgressBar {
    fun dp(n: Int) = host.rexDp(n.toFloat()).roundToInt()
    fun track(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(2).toFloat()
    }
    return ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = false
        setPadding(0,0,0,0)
        progressTintList = null
        progressBackgroundTintList = null
        progressDrawable = LayerDrawable(arrayOf(track(rail),
            ScaleDrawable(track(ink), Gravity.LEFT, 1f, -1f))).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        indeterminateDrawable = MovingTrack(ink,rail)
    }
}
