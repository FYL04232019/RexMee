package com.rexmee.app.ui

import android.app.Activity
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.rexmee.app.R

/** Keep one editor (and its IME connection) throughout expansion and collapse. */
internal class AiComposer(host: Activity, private val colors: RexMeeColors,
                          model: String, draft: String, busy: Boolean,
                          onDraft: (String) -> Unit, onModels: () -> Unit,
                          onSubmit: (String) -> Unit) : FrameLayout(host) {
    private fun px(n: Int) = context.rexDp(n.toFloat()).toInt()
    private val chrome = ChromeMetrics(context)
    private val ui = HubWidgets(host, colors)
    private val input = ui.input("输入消息…", multiline = true, role = InputRole.COMPOUND_FIELD)
    private val body = LinearLayout(host).apply {
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
    }
    private val controls = FrameLayout(host)
    private val modelTarget = FrameLayout(host)
    private var keyboard = false

    init {
        isFocusableInTouchMode = true
        setPadding(chrome.inset,chrome.inset,chrome.inset,chrome.inset)
        addView(body, LayoutParams(-1, -2))
        input.apply {
            minLines = 1
            isEnabled = !busy
            setText(draft)
            setSelection(length())
            onFocusChangeListener = OnFocusChangeListener { _, focused -> expand(focused) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) { onDraft(s.toString()) }
            })
        }
        body.addView(input)
        body.addView(controls)
        // Only the transparent target owns the touch minimum. The painted
        // label keeps its natural text height, including at large font scales.
        modelTarget.apply {
            minimumWidth = chrome.touch
            minimumHeight = chrome.touch
            contentDescription = model
            isFocusable = true
            setOnClickListener { onModels() }
            addView(ui.text(model, 13f).apply {
                SurfaceInk.ordinary(this, "model", colors, 20f)
                setPadding(px(12), px(7), px(12), px(7))
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                isDuplicateParentStateEnabled = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(-2, -2, Gravity.CENTER))
        }
        controls.addView(modelTarget, LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = px(10)
            marginEnd = chrome.touch + px(8)
        })
        val action = FrameLayout(host).apply {
            contentDescription = if (busy) "停止" else "发送"
            isFocusable = true
            val role = if (busy) ActionRole.STOP else ActionRole.PRIMARY
            // The dark composer retains its original blue disk in both states.
            val field = colors.actionField(if (colors.darkTheme) ActionRole.PRIMARY else role)
            val disk = FrameLayout(host).apply {
                background = DiffuseDrawable(field, interactive = true, semanticStatus = !colors.darkTheme).apply {
                    cornerRadius = host.rexDp(20f)
                }
                isDuplicateParentStateEnabled = true
            }
            addView(disk, LayoutParams(px(36), px(36), Gravity.CENTER))
            if (busy) {
                disk.addView(View(host).apply {
                    val mark = roundedFill(host, field.foreground, 3f)
                    background = mark
                    SurfaceInk.solidMark(this,mark)
                }, LayoutParams(px(14), px(14), Gravity.CENTER))
            } else {
                disk.addView(materialSymbolView(host, R.drawable.ms_arrow_back, field.foreground).apply {
                    rotation = 90f
                }, LayoutParams(px(24), px(24), Gravity.CENTER))
            }
            setOnClickListener {
                val value = input.text.toString()
                if (busy || value.isNotBlank()) onSubmit(value)
            }
        }
        controls.addView(action, LayoutParams(chrome.touch, chrome.touch, Gravity.END or Gravity.CENTER_VERTICAL))
        expand(false)
    }

    private fun expand(editing: Boolean) {
        background = colors.panel(context,Diffusion.Panel.COMPOSER,if (editing) 20f else 48f)
        cleanSurfaceShadow(colors, SurfaceDepth.FLOATING, capsule = !editing)
        // Keep both controls on one centerline. In the collapsed row the
        // action occupies its own 48dp of the original 52dp end reservation.
        body.orientation = if (editing) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        modelTarget.visibility = if (editing) VISIBLE else GONE
        controls.layoutParams = LinearLayout.LayoutParams(if (editing) -1 else chrome.touch, -2)
        input.layoutParams = if (editing) LinearLayout.LayoutParams(-1, -2)
            else LinearLayout.LayoutParams(0, -2, 1f)
        input.minimumHeight = chrome.touch
        input.maxLines = if (editing) 4 else 1
        input.setPadding(px(16), px(9), if (editing) px(16) else px(52) - chrome.touch, px(9))
    }

    fun onKeyboard(visible: Boolean) {
        if (keyboard && !visible) collapse()
        keyboard = visible
    }

    fun collapse(): Boolean {
        if (!input.hasFocus()) return false
        requestFocus()
        return true
    }
}
