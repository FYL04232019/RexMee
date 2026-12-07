package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.MovieTitleChoice
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Global app-owned option sheet. Confirmations, credential forms and poster
 * previews remain Android AlertDialogs, globally styled via styles.xml.
 * No action is automatically authorized: onSelected fires only after a tap.
 */
internal object RexMeeDialogs {
    private fun dp(activity: Activity, n: Int) =
        activity.rexDp(n.toFloat()).toInt()

    fun palette(activity: Activity): RexMeeColors {
        val typed = TypedValue()
        val got = activity.theme.resolveAttribute(android.R.attr.colorBackground, typed, true)
        val value = if (got && typed.type in TypedValue.TYPE_FIRST_COLOR_INT..
            TypedValue.TYPE_LAST_COLOR_INT) typed.data else Color.WHITE
        val luminance = (Color.red(value) * 299 + Color.green(value) * 587 +
            Color.blue(value) * 114) / 1000
        return RexMeeColors.forDark(luminance < 135)
    }

    private fun iconFor(value: String): Int? {
        val t = value.lowercase()
        return when {
            "下架" in t || "回库" in t -> com.rexmee.app.R.drawable.ms_move_to_inbox
            "上架" in t || "发布" in t -> com.rexmee.app.R.drawable.ms_publish
            "删除" in t || "移除" in t || "清除" in t -> com.rexmee.app.R.drawable.ms_highlight_off
            "取消" in t || "关闭" in t -> com.rexmee.app.R.drawable.ms_close
            "整理" in t -> com.rexmee.app.R.drawable.ms_auto_mode
            "刷新" in t || "扫描" in t || "重新" in t -> com.rexmee.app.R.drawable.ms_refresh
            "搜索" in t || "查找" in t -> com.rexmee.app.R.drawable.ms_search
            "tmdb" in t || "电影" in t || "剧集" in t -> com.rexmee.app.R.drawable.ms_video_file
            "保全" in t || "受限" in t || "权限" in t || "配置" in t ||
                "主题" in t || "设置" in t -> com.rexmee.app.R.drawable.ms_policy
            "关于" in t || "详情" in t || "信息" in t -> com.rexmee.app.R.drawable.ms_info
            "添加" in t || "导入" in t || "创建" in t -> com.rexmee.app.R.drawable.ms_add
            "登录" in t || "网页" in t || "授权" in t -> com.rexmee.app.R.drawable.ms_open_in_new
            "转存" in t || "网盘" in t || "分享" in t -> com.rexmee.app.R.drawable.ms_cloud
            "回复" in t || "帖子" in t -> com.rexmee.app.R.drawable.ms_description
            "返回" in t || "上一级" in t -> com.rexmee.app.R.drawable.ms_arrow_back
            "目录" in t || "文件夹" in t -> com.rexmee.app.R.drawable.ms_folder
            else -> null
        }
    }

    /**
     * Center alerts: 24dp side margins, max 560dp, 75% viewport height.
     * Built-in title/positive-negative button panels remain outside a
     * scrollable content panel (including wrapped custom views).
     */
    fun installAlertSizing(activity: Activity, dialog: android.app.AlertDialog) {
        val window = dialog.window ?: return
        val width = (activity.resources.displayMetrics.widthPixels -
            dp(activity, 48)).coerceAtLeast(dp(activity, 200))
            .coerceAtMost(dp(activity, 560))
        val maxHeight = (activity.resources.displayMetrics.heightPixels * 0.75f).toInt()

        // Set width and gravity while the dialog is still detached so its first frame is centered.
        window.setGravity(Gravity.CENTER)
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                if (activity.isFinishing || activity.isDestroyed || !dialog.isShowing ||
                    decor.height <= maxHeight) return true

                // Measure wrapped content once, then lay out an oversized alert before it is drawn.
                window.setLayout(window.attributes.width, maxHeight)
                return false
            }
        })
    }

    data class Action(val label: String, val icon: Int, val run: () -> Unit)

    fun actions(activity: Activity, title: String, choices: List<Action>) =
        optionSheet(activity, title, choices.map { it.label }, choices.map { it.icon },
            selectedIndex = null) { choice -> choices[choice].run() }

    fun options(activity: Activity, title: String, choices: Array<String>,
                selectedIndex: Int? = null, onSelected: (Int) -> Unit) =
        optionSheet(activity, title, choices.asList(), choices.map(::iconFor), selectedIndex, onSelected)

    private fun optionSheet(activity: Activity, title: String, choices: List<String>,
                            icons: List<Int?>, selectedIndex: Int?, onSelected: (Int) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return
        val colors = palette(activity)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 24), 0, dp(activity, 24), dp(activity, 16))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedFill(activity, colors.surface, 22f)
            clipToOutline = true
            setPadding(dp(activity, 8), dp(activity, 12),
                dp(activity, 8), dp(activity, 10))
        }
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 12), 0, dp(activity, 4), dp(activity, 8))
        }
        titleRow.addView(TextView(activity).apply {
            text = title
            textSize = 16f
            setTextColor(colors.text)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val close = FrameLayout(activity).apply {
            contentDescription = "关闭菜单"
            isClickable = true
            isFocusable = true
            addView(materialSymbolView(activity,
                com.rexmee.app.R.drawable.ms_close, colors.secondaryText),
                FrameLayout.LayoutParams(dp(activity, 20), dp(activity, 20), Gravity.CENTER))
            setOnClickListener { dialog.dismiss() }
        }
        titleRow.addView(close, LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44)))
        card.addView(titleRow)

        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        for (i in choices.indices) {
            val titleText = choices[i]
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 52)
                setPadding(dp(activity, 14), dp(activity, 7),
                    dp(activity, 14), dp(activity, 7))
                isClickable = true
                isFocusable = true
                contentDescription = titleText
                background = RippleDrawable(ColorStateList.valueOf(colors.selected),
                    roundedFill(activity, colors.surface, 12f), null)
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(i)
                }
            }
            val drawable = icons[i]
            if (drawable != null) {
                row.addView(materialSymbolView(activity, drawable, colors.accent),
                    LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22)).apply {
                        rightMargin = dp(activity, 14)
                    })
            }
            row.addView(TextView(activity).apply {
                text = titleText
                textSize = 15f
                setTextColor(colors.text)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (selectedIndex == i) {
                row.addView(materialSymbolView(activity,
                    com.rexmee.app.R.drawable.ms_check_circle_filled, colors.accent),
                    LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)))
            }
            rows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        val scroller = ScrollView(activity).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(rows)
        }
        card.addView(scroller, LinearLayout.LayoutParams(-1, -2))
        root.addView(card, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(root)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.32f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout((activity.resources.displayMetrics.widthPixels).coerceAtMost(
                    dp(activity, 608)), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        // Keep extra-long menus scrollable, never fill the entire screen.
        val maxList = (activity.resources.displayMetrics.heightPixels * 0.55f).toInt()
        scroller.layoutParams = scroller.layoutParams.apply { height = maxList.coerceAtMost(
            choices.size * dp(activity, 60)) }
    }

    /** Compact two-line TMDB title radio sheet. No linked-text decoration. */
    fun titleOptions(activity: Activity, choices: List<MovieTitleChoice>,
                     selectedKey: String, onSelected: (MovieTitleChoice) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || choices.isEmpty()) return
        val colors = palette(activity)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)
        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 24), 0, dp(activity, 24), dp(activity, 16))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedFill(activity, colors.surface, 22f)
            clipToOutline = true
            setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 8), dp(activity, 10))
        }
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        choices.forEach { choice ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 66)
                setPadding(dp(activity, 12), dp(activity, 8),
                    dp(activity, 12), dp(activity, 8))
                isClickable = true
                isFocusable = true
                contentDescription = choice.title + "，" + choice.label
                background = RippleDrawable(ColorStateList.valueOf(colors.selected),
                    roundedFill(activity, colors.surface, 12f), null)
                setOnClickListener {
                    dialog.dismiss()
                    onSelected(choice)
                }
            }
            row.addView(materialSymbolView(activity,
                if (choice.key == selectedKey)
                    com.rexmee.app.R.drawable.ms_check_circle_filled
                else com.rexmee.app.R.drawable.ms_radio_button_unchecked,
                if (choice.key == selectedKey) colors.accent else colors.secondaryText),
                LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22)).apply {
                    rightMargin = dp(activity, 14)
                })
            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(activity).apply {
                text = choice.title
                textSize = 16f
                setTextColor(colors.text)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 3
            })
            texts.addView(TextView(activity).apply {
                text = choice.label
                textSize = 13f
                setTextColor(colors.secondaryText)
            })
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            rows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(rows)
        }
        card.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        outer.addView(card, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(outer)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.32f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(activity.resources.displayMetrics.widthPixels.coerceAtMost(
                dp(activity, 608)), WindowManager.LayoutParams.WRAP_CONTENT)
        }
        val maxList = (activity.resources.displayMetrics.heightPixels * 0.62f).toInt()
        scroll.layoutParams = scroll.layoutParams.apply {
            height = maxList.coerceAtMost(choices.size * dp(activity, 76))
        }
    }
}
