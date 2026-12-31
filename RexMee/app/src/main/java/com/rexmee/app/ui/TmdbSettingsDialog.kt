package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.FrameLayout
import com.rexmee.app.core.DiscoveryCatalog
import com.rexmee.app.core.DiscoveryCategory
import com.rexmee.app.core.DiscoveryException
import com.rexmee.app.core.DiscoveryFailure
import com.rexmee.app.storage.DiscoverySettingsStore

/** The only UI entry point for TMDB credential management and attribution. */
internal class TmdbSettingsDialog(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val store: DiscoverySettingsStore,
    private val onCredentialsChanged: () -> Unit
) {
    private val ui = SearchWidgets(activity, colors)
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val configured = store.configured()
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }
        body.addView(ui.text("状态：" + if (configured) "已配置" else "未配置", 16f, true))

        val dialog = RexMeeAlertBuilder(activity)
            .setTitle("TMDB 数据源")
            .setView(body)
            .create()
        var index = 0
        fun action(label: String, run: () -> Unit) {
            val row = ui.text(label, 15f).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isFocusable = true
                setOnClickListener { dialog.dismiss(); run() }
            }
            body.addView(row, HubWidgets(activity, colors).groupRow(row, index++, if (configured) 3 else 1, role = GroupRole.ACTION).apply { if (index == 1) topMargin = dp(12) })
        }
        action(if (configured) "修改读取令牌" else "配置读取令牌") { editToken() }
        if (configured) {
            action("测试连接") { testConnection() }
            action("清除令牌") { confirmClear() }
        }
        HubWidgets(activity, colors).addSection(body, ui.caption(
            "This product uses the TMDB API but is not endorsed or certified by TMDB."
        ))
        dialog.show()
    }

    private fun editToken() {
        val input = flatTextInput(activity, colors).apply {
            hint = "TMDB API Read Access Token"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(input)
        }
        val dialog = RexMeeAlertBuilder(activity,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setTitle("TMDB 读取令牌")
            .setView(body)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val entered = input.text.toString().trim()
                if (entered.isEmpty()) {
                    input.error = "请输入读取令牌"
                    return@setOnClickListener
                }
                try {
                    store.save(entered)
                    dialog.dismiss()
                    onCredentialsChanged()
                    show()
                } catch (_: Exception) {
                    input.error = "令牌格式无效或保存失败"
                }
            }
        }
        dialog.show()
    }

    private fun confirmClear() {
        RexMeeAlertBuilder(activity,
            actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY))
            .setTitle("清除 TMDB 令牌")
            .setMessage("将清除本机保存的 TMDB 令牌，发现页将不再加载影视内容。资源站搜索不受影响。")
            .setNegativeButton("取消") { _, _ -> show() }
            .setPositiveButton("清除") { _, _ ->
                try {
                    store.clear()
                    onCredentialsChanged()
                    show()
                } catch (_: Exception) {
                    RexMeeAlertBuilder(activity).setTitle("清除失败")
                        .setMessage("无法清除本机令牌，请重试。")
                        .show()
                }
            }.show()
    }

    private fun testConnection() {
        val token = try { store.token() }
        catch (_: Exception) {
            RexMeeAlertBuilder(activity).setTitle("TMDB 连接测试")
                .setMessage("无法读取已保存的令牌，请重新配置。")
                .show()
            return
        }
        val spinner = inlineLoadingSpinner(activity, colors)
        val resultLabel = ui.text("", 14f).apply {
            gravity = android.view.Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val spinnerHolder = FrameLayout(activity).apply {
            minimumHeight = dp(96)
            addView(spinner, FrameLayout.LayoutParams(dp(28), dp(28),
                android.view.Gravity.CENTER))
            addView(resultLabel, FrameLayout.LayoutParams(-1, -2,
                android.view.Gravity.CENTER))
        }
        val dialog = RexMeeAlertBuilder(activity)
            .setTitle("TMDB 连接测试")
            .setView(spinnerHolder)
            .create()
        dialog.show()
        Thread {
            val message = try {
                MetadataCapabilityHost.discover(DiscoveryCategory.TRENDING, 1, token)
                "连接成功，TMDB 影视数据可正常读取。"
            } catch (e: DiscoveryException) {
                when (e.type) {
                    DiscoveryFailure.AUTH -> "连接失败：读取令牌无效或未授权。"
                    DiscoveryFailure.RATE_LIMIT -> "连接受限：请求过于频繁，请稍后重试。"
                    DiscoveryFailure.UNEXPECTED -> "连接失败：TMDB 返回了无法识别的数据。"
                    DiscoveryFailure.NETWORK -> "连接失败：请检查网络后重试。"
                }
            } catch (e: Exception) {
                if (e.message.orEmpty().contains("TMDB 插件"))
                    "连接失败：" + e.message.orEmpty()
                else "连接失败：请检查网络或重新配置令牌。"
            }
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed && dialog.isShowing) {
                    spinner.visibility = View.GONE
                    resultLabel.text = message
                    resultLabel.visibility = View.VISIBLE
                }
            }
        }.start()
    }
}
