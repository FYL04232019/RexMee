package com.rexmee.app.ui

import android.app.Activity
import android.widget.LinearLayout
import android.view.ViewGroup
import android.widget.ScrollView
import com.rexmee.app.core.extensions.ExtensionWasmClient
import com.rexmee.app.core.extensions.MediaStreamComparisonEngine
import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.storage.ExtensionPackageStore

/**
 * Dedicated presentation for signed declarative and limited Wasm extensions.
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
            panel.addView(ui.caption("导入并启用后，可使用插件已实现的只读分析能力。"))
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
            val hasParse = manifest.capabilities.any {
                it.id == ExtensionMediaEngine.PARSE && it.version == 1 && it.entry == "parseFilename"
            }
            val hasSuggest = manifest.capabilities.any {
                it.id == ExtensionMediaEngine.SUGGEST && it.version == 1 && it.entry == "suggestName"
            }
            val hasStream = manifest.capabilities.any {
                it.id == MediaStreamComparisonEngine.INSPECT &&
                    it.version == 1 && it.entry == "inspectStream"
            }
            val isWasm = manifest.runtimeType == "wasm"
            val isTmdb = manifest.id ==
                com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID &&
                manifest.capabilities.any { it.id == "metadata.movie.search" }
            panel.addView(ui.caption(if (isWasm)
                "运行状态：独立 Wasm 算法（隔离进程，只读 i32 测试能力）"
                else if (hasStream)
                "运行状态：可读取主动选择文件的媒体轨道信息（只读）"
                else if (isTmdb)
                "运行状态：TMDB 元数据接口由宿主代执行，供发现、Library、Media 与刮削调用"
                else if (hasParse || hasSuggest)
                "运行状态：文件名能力可用（只读，不读取媒体码流）"
                else "运行状态：仅注册能力，尚未开放执行").apply {
                setPadding(0, dp(6), 0, dp(4))
            })
            if (item.enabled && (hasParse || hasSuggest)) {
                panel.addView(ui.action("试运行文件名能力", true) {
                    showMediaTool(ui, manifest.id, manifest.name, hasParse, hasSuggest)
                }, LinearLayout.LayoutParams(-1, dp(48)).apply {
                    topMargin = dp(8)
                })
            }
            if (isTmdb) {
                panel.addView(ui.caption(
                    "TMDB 凭据仍由 RexMee 保存。停用插件即停用所有 TMDB 数据调用；" +
                        "不会清除原有电影绑定或改变云端文件。"
                ))
            }
            if (item.enabled && hasStream) {
                panel.addView(ui.caption(
                    "真实媒体识别由 RexMee 的资源详情、整理等操作按需调用，插件不负责选择文件。"
                ))
            }
            if (item.enabled && isWasm) {
                panel.addView(ui.action("运行独立 Wasm 算法", true) {
                    showWasmTool(ui, manifest.id, manifest.name)
                }, LinearLayout.LayoutParams(-1, dp(48)).apply {
                    topMargin = dp(8)
                })
            }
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

    /**
     * Explicit on-device test surface; no auto-organize, rename, account
     * access or cloud write. Only signed active .rxp rules are evaluated.
     */
    private fun showMediaTool(
        ui: HubWidgets, pluginId: String, pluginName: String,
        hasParse: Boolean, hasSuggest: Boolean
    ) {
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val filename = ui.input("粘贴或输入包含影片信息的文件名").apply {
            isSingleLine = false
            maxLines = 3
            setText("Avatar.2009.2160p.WEB-DL.H265.DDP5.1.Atmos-NTb.mkv")
        }
        body.addView(ui.caption("本地试运行：输入完整文件名，不会扫描或修改任何云端文件。"))
        body.addView(filename, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8); bottomMargin = dp(10)
        })
        val output = ui.text("选择一项能力查看解析结果。", 13f)
        fun format(result: FilenameAnalysis): String = buildString {
            append("插件：").append(pluginName).append(" · v")
                .append(result.pluginVersion).append("\n")
            append("证据：仅文件名推断（不是视频流检测）\n\n")
            append("标题：").append(result.title.ifBlank { "未识别" }).append("\n")
            append("年份：").append(result.year ?: "未识别").append("\n")
            append("扩展名：").append(result.extension.ifBlank { "未识别" }).append("\n")
            if (result.tags.isNotEmpty()) {
                append("\n识别参数：\n")
                result.tags.forEach { append("  ").append(it.field).append(" = ")
                    .append(it.canonical).append("（").append(it.original).append("）\n") }
            }
            append("\n未识别参数：")
                .append(result.unknownTokens.joinToString("、") { it.original }.ifEmpty { "无" })
            append("\n完整原始后缀：").append(result.originalSuffix.ifEmpty { "无" })
            if (result.suggestedName != null) {
                append("\n\n命名建议：\n").append(result.suggestedName)
                append("\n仅提供建议，不执行重命名。")
            }
            if (result.year == null) append("\n未发现可靠年份，未对原文件名作重排。")
        }
        fun execute(capability: String) {
            val input = filename.text.toString()
            output.text = "正在本地解析…"
            Thread {
                val result = try { Result.success(store.runMediaCapability(pluginId, capability, input)) }
                    catch (e: Exception) { Result.failure<FilenameAnalysis>(e) }
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    result.fold(onSuccess = { analysis ->
                        val current = try { store.find(pluginId) } catch (_: Exception) { null }
                        output.text = if (current?.enabled == true &&
                            current.manifest.version == analysis.pluginVersion)
                            format(analysis) else "插件版本或启用状态已变化，请重新执行。"
                    }, onFailure = {
                        output.text = "执行失败：" + (it.message ?: it.javaClass.simpleName)
                    })
                }
            }.start()
        }
        if (hasParse) body.addView(ui.action("解析文件名") {
            execute(ExtensionMediaEngine.PARSE)
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        if (hasSuggest) body.addView(ui.action("生成命名建议") {
            execute(ExtensionMediaEngine.SUGGEST)
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        body.addView(output, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        RexMeeAlertBuilder(activity).setTitle(pluginName + " · 文件名能力")
            .setView(ScrollView(activity).apply { addView(body) })
            .setPositiveButton("关闭", null).show()
    }
    /** Explicit user action only. No cloud access or business interception. */
    private fun showWasmTool(ui: HubWidgets, pluginId: String, pluginName: String) {
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        body.addView(ui.caption("此插件在 Android 隔离进程执行签名 Wasm 模块。" +
            "输入两个整数，测试算法结果。不会读取或修改任何云端文件。"))
        val a = ui.input("第一个整数").apply { setText("5"); isSingleLine = true }
        val b = ui.input("第二个整数").apply { setText("7"); isSingleLine = true }
        body.addView(a, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        body.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val output = ui.text("等待执行。", 13f)
        body.addView(ui.action("执行算法", true) {
            val first = a.text.toString().trim().toIntOrNull()
            val second = b.text.toString().trim().toIntOrNull()
            if (first == null || second == null) {
                output.text = "请输入两个 32 位整数"
            } else {
                output.text = "正在隔离进程执行…"
                Thread {
                    val result = try {
                        val snapshot = store.wasmSnapshot(pluginId)
                        val answer = ExtensionWasmClient(activity.applicationContext)
                            .run(snapshot, first, second)
                        val current = store.find(pluginId)
                        require(current?.enabled == true &&
                            current.packageHash == snapshot.packageHash) {
                            "插件已升级、回退或停用，本次结果已废止"
                        }
                        Result.success("插件：$pluginName · v${snapshot.pluginVersion}\n" +
                            "算法结果：${answer.value}\n" +
                            "独立进程 PID：${answer.isolatedPid}\n" +
                            "隔离 UID：${answer.isolatedUid}\n" +
                            "仅限 i32 演示能力，无云端写入")
                    } catch (e: Exception) {
                        Result.failure<String>(e)
                    }
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            output.text = result.getOrElse {
                                "运行失败：" + (it.message ?: it.javaClass.simpleName)
                            }
                        }
                    }
                }.start()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(10); bottomMargin = dp(10)
        })
        body.addView(output, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        RexMeeAlertBuilder(activity).setTitle(pluginName + " · Wasm 算法")
            .setView(ScrollView(activity).apply { addView(body) })
            .setPositiveButton("关闭", null).show()
    }

}
