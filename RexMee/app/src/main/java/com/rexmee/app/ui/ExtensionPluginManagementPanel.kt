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
import com.rexmee.app.storage.UnifiedPluginManager
import com.rexmee.app.core.plugins.PluginFamily
import com.rexmee.app.core.plugins.HostCapabilityDispatcher
import com.rexmee.app.core.plugins.HostCapabilityRequest
import com.rexmee.app.core.plugins.HostCapabilityInput
import com.rexmee.app.core.plugins.HostCapabilityOutput
import com.rexmee.app.core.plugins.HostPermission
import com.rexmee.app.core.plugins.UnifiedPluginCapability

/**
 * Dedicated presentation for signed declarative and limited Wasm extensions.
 * Legacy source and drive plugin cards and stores are not touched.
 */
internal class ExtensionPluginManagementPanel(
    private val activity: Activity,
    private val store: ExtensionPackageStore,
    private val lifecycle: UnifiedPluginManager,
    private val dispatcher: HostCapabilityDispatcher
) {
    private fun dp(n: Int): Int = (n * activity.resources.displayMetrics.density + .5f).toInt()

    fun show(
        content: LinearLayout,
        ui: HubWidgets,
        refresh: () -> Unit,
        showError: (String) -> Unit
    ) {
        content.addView(ui.subheading("扩展插件"),
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        store.all().forEach { item ->
            val manifest = item.manifest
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
            val retiredStreamOnly = hasStream && manifest.capabilities.all { it.id == MediaStreamComparisonEngine.INSPECT }
            val isWasm = manifest.runtimeType == "wasm"
            val isTmdb = manifest.id ==
                com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID &&
                manifest.capabilities.any { it.id == "metadata.movie.search" }
            val iconRes = when {
                isTmdb -> com.rexmee.app.R.drawable.ms_image
                isWasm -> com.rexmee.app.R.drawable.ms_code
                hasStream -> com.rexmee.app.R.drawable.ms_graphic_eq
                else -> com.rexmee.app.R.drawable.ms_rule_folder
            }
            val card = ui.pluginCard(manifest.name, manifest.version, item.enabled, iconRes) {
                val actions = mutableListOf<RexMeeDialogs.Action>()
                fun add(label: String, icon: Int, action: () -> Unit) {
                    actions.add(RexMeeDialogs.Action(label, icon, action))
                }
                if (item.enabled && (hasParse || hasSuggest)) {
                    add("试运行文件名能力", com.rexmee.app.R.drawable.ms_rule_folder) {
                        showMediaTool(ui, manifest.id, manifest.name, hasParse, hasSuggest)
                    }
                }
                if (item.enabled && isWasm) {
                    add("运行独立 Wasm 算法", com.rexmee.app.R.drawable.ms_code) {
                        showWasmTool(ui, manifest.id, manifest.name)
                    }
                }
                add("发布者信息", com.rexmee.app.R.drawable.ms_info) {
                    RexMeeAlertBuilder(activity).setTitle("插件发布者")
                        .setMessage(buildString {
                            append("插件：").append(manifest.name)
                            append("\n来源：").append(item.installOrigin.displayName)
                            append("\n状态：").append(if (item.publisherTrusted) "已授权" else "信任已撤销")
                            append("\n公钥 SHA-256：\n").append(item.publisherFingerprint)
                            append("\n\n签名证明文件未被篡改，但本地导入不等于现实身份认证。")
                        })
                        .setPositiveButton("关闭", null).show()
                }
                if (item.publisherTrusted) {
                    if (!retiredStreamOnly) add(if (item.enabled) "停用插件" else "启用插件",
                        if (item.enabled) com.rexmee.app.R.drawable.ms_radio_button_unchecked
                        else com.rexmee.app.R.drawable.ms_check_circle) {
                        try {
                            lifecycle.setEnabled(PluginFamily.EXTENSION, manifest.id, !item.enabled)
                            refresh()
                        } catch (e: Exception) {
                            showError(e.message ?: "插件状态保存失败")
                        }
                    }
                    add("撤销发布者信任", com.rexmee.app.R.drawable.ms_policy) {
                        RexMeeAlertBuilder(activity).setTitle("撤销发布者信任")
                            .setMessage("停用 " + manifest.name +
                                " 并阻止其能力运行？保留当前和回退插件包、发布者记录与 RexMee 业务数据。" +
                                "\n\n发布者指纹：\n" + item.publisherFingerprint)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("撤销信任") { _, _ ->
                                try {
                                    store.revokePublisherTrust(manifest.id,
                                        item.publisherFingerprint, item.packageHash)
                                    refresh()
                                } catch (e: Exception) {
                                    showError(e.message ?: "撤销信任失败")
                                }
                            }.show()
                    }
                } else {
                    add("重新授权发布者", com.rexmee.app.R.drawable.ms_policy) {
                        RexMeeAlertBuilder(activity).setTitle("重新授权发布者")
                            .setMessage("仅为此插件重新信任当前已验签的发布者。" +
                                "\n来源：" + item.installOrigin.displayName +
                                "\n发布者 SHA-256：\n" + item.publisherFingerprint +
                                "\n\n授权后插件仍保持停用，需要自行启用。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("确认授权") { _, _ ->
                                try {
                                    store.reauthorizePublisher(manifest.id,
                                        item.publisherFingerprint, item.packageHash, approved = true)
                                    refresh()
                                } catch (e: Exception) {
                                    showError(e.message ?: "发布者重新授权失败")
                                }
                            }.show()
                    }
                }
                add("卸载插件", com.rexmee.app.R.drawable.ms_highlight_off) {
                    RexMeeAlertBuilder(activity).setTitle("卸载扩展插件")
                        .setMessage("卸载 " + manifest.name +
                            " 及本地规则与历史版本？不会清理 RexMee 电影、云盘文件、账号或来源插件。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("卸载") { _, _ ->
                            try {
                                lifecycle.uninstall(PluginFamily.EXTENSION, manifest.id)
                                refresh()
                            } catch (e: Exception) {
                                showError(e.message ?: "卸载失败")
                            }
                        }.show()
                }
                val previous = item.rollbackVersion
                if (previous != null) {
                    val sameVersion = previous == manifest.version
                    add(if (sameVersion) "恢复迁移前发行包 · v" + previous
                        else "回退插件 · v" + previous, com.rexmee.app.R.drawable.ms_arrow_back) {
                        RexMeeAlertBuilder(activity).setTitle(
                            if (sameVersion) "恢复迁移前发行包" else "回退扩展插件")
                            .setMessage(if (sameVersion)
                                "恢复 " + manifest.name + " 的迁移前发行包（同为 v" +
                                    previous + "，但签名身份不同）？插件启用状态不变。"
                                else "将 " + manifest.name + " 从 v" + manifest.version +
                                    " 回退到 v" + previous + "？插件启用状态不变。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("确认回退") { _, _ ->
                                try {
                                    lifecycle.rollback(PluginFamily.EXTENSION, manifest.id)
                                    refresh()
                                } catch (e: Exception) {
                                    showError(e.message ?: "回退失败")
                                }
                            }.show()
                    }
                }
                RexMeeDialogs.actions(activity, manifest.name, actions)
            }
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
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
            val ticket = try {
                dispatcher.beginTyped(HostCapabilityRequest(
                    capability = UnifiedPluginCapability(capability),
                    providerKey = "extensions:" + pluginId,
                    hostPermissions = setOf(HostPermission.LOCAL_FILENAME_RULES),
                    userInitiated = true
                ), HostCapabilityInput.Filename(input))
            } catch (e: Exception) {
                output.text = "执行失败：" + (e.message ?: "能力不可调用")
                return
            }
            output.text = "正在本地解析…"
            Thread {
                val result = try { Result.success(store.runMediaCapability(pluginId, capability, input)) }
                    catch (e: Exception) { Result.failure<FilenameAnalysis>(e) }
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) {
                        dispatcher.cancelTyped(ticket)
                        return@runOnUiThread
                    }
                    result.fold(onSuccess = { analysis ->
                        output.text = try {
                            dispatcher.completeTyped(ticket,
                                HostCapabilityOutput.FilenameResult(
                                    analysis.pluginId, analysis.pluginVersion,
                                    analysis.capability, analysis.originalName,
                                    analysis.tags.size, analysis.suggestedName
                                ))
                            format(analysis)
                        } catch (e: Exception) {
                            "执行失败：" + (e.message ?: "插件结果已失效")
                        }
                    }, onFailure = {
                        dispatcher.cancelTyped(ticket)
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
                val ticket = try {
                    dispatcher.beginTyped(HostCapabilityRequest(
                        capability = UnifiedPluginCapability("compute.i32.binary"),
                        providerKey = "extensions:" + pluginId,
                        hostPermissions = setOf(HostPermission.ISOLATED_WASM),
                        userInitiated = true,
                        timeoutMillis = 30_000L
                    ), HostCapabilityInput.I32Binary(first, second))
                } catch (e: Exception) {
                    output.text = "运行失败：" + (e.message ?: "能力不可调用")
                    return@action
                }
                output.text = "正在隔离进程执行…"
                Thread {
                    val result = try {
                        val snapshot = store.wasmSnapshot(pluginId)
                        require(snapshot.packageHash == ticket.invocation.packageEvidence &&
                            snapshot.pluginVersion == ticket.invocation.version) {
                            "插件版本或签名快照已变化"
                        }
                        val answer = ExtensionWasmClient(activity.applicationContext)
                            .run(snapshot, first, second)
                        Result.success(snapshot to answer)
                    } catch (e: Exception) {
                        Result.failure<Pair<com.rexmee.app.storage.VerifiedWasmSnapshot,
                            com.rexmee.app.core.extensions.ExtensionWasmResult>>(e)
                    }
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) {
                            dispatcher.cancelTyped(ticket)
                            return@runOnUiThread
                        }
                        output.text = result.fold(onSuccess = { pair ->
                            try {
                                val snapshot = pair.first
                                val answer = pair.second
                                require(snapshot.pluginVersion == ticket.invocation.version &&
                                    snapshot.packageHash == ticket.invocation.packageEvidence) {
                                    "插件签名或版本已变化"
                                }
                                dispatcher.completeTyped(ticket, HostCapabilityOutput.I32Result(
                                    answer.value, answer.isolatedPid, answer.isolatedUid
                                ))
                                "插件：" + pluginName + " · v" + snapshot.pluginVersion + "\n" +
                                    "算法结果：" + answer.value + "\n" +
                                    "独立进程 PID：" + answer.isolatedPid + "\n" +
                                    "隔离 UID：" + answer.isolatedUid + "\n" +
                                    "仅限 i32 演示能力，无云端写入"
                            } catch (e: Exception) {
                                "运行失败：" + (e.message ?: "插件结果已失效")
                            }
                        }, onFailure = {
                            dispatcher.cancelTyped(ticket)
                            "运行失败：" + (it.message ?: it.javaClass.simpleName)
                        })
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
