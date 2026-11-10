package com.rexmee.app.ui

import android.app.Activity
import android.widget.LinearLayout
import com.rexmee.app.storage.ExtensionPackageStore

/**
 * Dedicated presentation for signed declarative extensions.
 * Legacy source and drive plugin cards and stores are not touched.
 */
internal class ExtensionPluginManagementPanel(
    private val activity: Activity,
    private val store: ExtensionPackageStore
) {
    private fun dp(n: Int): Int = (n * activity.resources.displayMetrics.density + .5f).toInt()

    fun show(
        content: LinearLayout,
        ui: HubWidgets,
        importPackage: () -> Unit,
        refresh: () -> Unit,
        showError: (String) -> Unit
    ) {
        val heading = ui.row()
        heading.addView(ui.subheading("扩展插件"), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(ui.action("导入 .rxp") { importPackage() },
            LinearLayout.LayoutParams(-2, dp(46)))
        content.addView(heading, LinearLayout.LayoutParams(-1, dp(58)).apply {
            topMargin = dp(12)
        })
        val installed = store.all()
        if (installed.isEmpty()) {
            val panel = ui.panel()
            panel.addView(ui.caption("暂无扩展插件。可以导入已签名的声明式 .rxp 包。"))
            panel.addView(ui.caption("此阶段支持管理和能力登记；插件实际解析执行将在后续阶段接入。"))
            content.addView(panel, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
        installed.forEach { item ->
            val manifest = item.manifest
            val panel = ui.panel()
            val line = ui.row()
            line.addView(ui.threadLabel(manifest.name), LinearLayout.LayoutParams(0, -2, 1f))
            line.addView(ui.pill(if (item.enabled) "已启用" else "未启用", item.enabled))
            panel.addView(line)
            panel.addView(ui.caption(manifest.id + " · v" + manifest.version).apply {
                setPadding(0, dp(6), 0, dp(6))
            })
            panel.addView(ui.caption("声明能力：" + manifest.capabilities.joinToString("、") {
                it.id + "@" + it.version
            }))
            panel.addView(ui.caption("已验证签名 · 密钥 " +
                item.publisherFingerprint.take(16) + "…").apply {
                setPadding(0, dp(6), 0, 0)
            })
            panel.addView(ui.caption("运行状态：仅注册能力，尚未开放执行").apply {
                setPadding(0, dp(6), 0, dp(4))
            })
            val controls = ui.row()
            controls.addView(ui.action(if (item.enabled) "停用" else "启用") {
                try {
                    store.setEnabled(manifest.id, !item.enabled)
                    refresh()
                } catch (e: Exception) {
                    showError(e.message ?: "插件状态保存失败")
                }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(8) })
            controls.addView(ui.action("卸载") {
                RexMeeAlertBuilder(activity).setTitle("卸载扩展插件")
                    .setMessage("卸载 " + manifest.name + " 及本地规则与历史版本？不会清理 RexMee 电影、云盘文件、账号或来源插件。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("卸载") { _, _ ->
                        try {
                            store.uninstall(manifest.id)
                            refresh()
                        } catch (e: Exception) {
                            showError(e.message ?: "卸载失败")
                        }
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            panel.addView(controls, LinearLayout.LayoutParams(-1, dp(48)).apply {
                topMargin = dp(9)
            })
            if (item.rollbackVersion != null) {
                val previous = item.rollbackVersion
                panel.addView(ui.action("回退上一版 · v$previous") {
                    RexMeeAlertBuilder(activity).setTitle("回退扩展插件")
                        .setMessage("将 " + manifest.name + " 从 v" + manifest.version +
                            " 回退到 v" + previous +
                            "？当前版会保留为可切换的上一版，插件启用状态不变。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认回退") { _, _ ->
                            try {
                                store.rollback(manifest.id)
                                refresh()
                            } catch (e: Exception) {
                                showError(e.message ?: "回退失败")
                            }
                        }.show()
                }, LinearLayout.LayoutParams(-1, dp(48)).apply {
                    topMargin = dp(8)
                })
            }
            content.addView(panel, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
    }
}
