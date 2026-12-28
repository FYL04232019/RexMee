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
    private val label = ui.text(model, 13f)
    private var keyboard = false

    init {
        isFocusableInTouchMode = true
        setPadding(chrome.inset,chrome.inset,chrome.inset,chrome.inset)
        val column = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        addView(column, LayoutParams(-1, -2))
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
        column.addView(input, LinearLayout.LayoutParams(-1, -2))
        label.apply {
            SurfaceInk.ordinary(this,"model",colors,20f)
            setPadding(px(12), px(7), px(12), px(7))
            minimumHeight = chrome.touch
            isFocusable = true
            setOnClickListener { onModels() }
        }
        column.addView(label, LinearLayout.LayoutParams(-2, -2).apply {
            setMargins(px(10), px(4), px(56), px(10))
        })
        val action = FrameLayout(host).apply {
            contentDescription = if (busy) "停止" else "发送"
            isFocusable = true
            val disk = FrameLayout(host).apply {
                background = DiffuseDrawable(Diffusion.single(colors.accent), interactive = true).apply {
                    cornerRadius = host.rexDp(20f)
                }
                isDuplicateParentStateEnabled = true
            }
            addView(disk, LayoutParams(px(36), px(36), Gravity.CENTER))
            if (busy) {
                disk.addView(View(host).apply { background = roundedFill(host, colors.buttonText, 3f) },
                    LayoutParams(px(14), px(14), Gravity.CENTER))
            } else {
                disk.addView(materialSymbolView(host, R.drawable.ms_arrow_back, Color.WHITE).apply {
                    rotation = 90f
                }, LayoutParams(px(24), px(24), Gravity.CENTER))
            }
            setOnClickListener {
                val value = input.text.toString()
                if (busy || value.isNotBlank()) onSubmit(value)
            }
        }
        addView(action, LayoutParams(px(48), px(48), Gravity.END or Gravity.BOTTOM))
        expand(false)
    }

    private fun expand(editing: Boolean) {
        background = colors.panel(context,Diffusion.Panel.COMPOSER,if (editing) 20f else 48f)
        cleanSurfaceShadow(colors, SurfaceDepth.FLOATING, capsule = !editing)
        label.visibility = if (editing) VISIBLE else GONE
        input.minimumHeight = chrome.touch
        input.maxLines = if (editing) 4 else 1
        input.setPadding(px(16), px(9), px(if (editing) 16 else 52), px(9))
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
