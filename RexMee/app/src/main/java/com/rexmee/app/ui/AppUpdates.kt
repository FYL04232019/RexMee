package com.rexmee.app.ui

import com.rexmee.app.core.ExecutionStage
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

@Suppress("DEPRECATION")
internal fun verifyUpdate(installed: PackageInfo, archive: PackageInfo, version: String) {
    fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
    fun PackageInfo.signers() = requireNotNull(if (Build.VERSION.SDK_INT >= 28)
        signingInfo?.apkContentsSigners else signatures).toSet().also { require(it.isNotEmpty()) }
    require(archive.packageName == installed.packageName &&
        archive.versionName?.substringBefore('-') == version && archive.code() > installed.code() &&
        archive.signers() == installed.signers())
}

internal class AppUpdates(
    private val host: Activity,
    private val lookup: (String) -> OfficialRelease? = { OfficialFeed.latest(it) },
    private val worker: java.util.concurrent.Executor = serial,
    private val allowed: () -> Boolean = { host.packageManager.canRequestPackageInstalls() },
    private val download: (String, (java.io.InputStream) -> Unit) -> Unit = { url, read ->
        OfficialFeed.request(url, read)
    },
    private val inspect: (File, String) -> Unit = { file, version ->
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val manager = host.packageManager
        verifyUpdate(manager.getPackageInfo(host.packageName, flags),
            requireNotNull(manager.getPackageArchiveInfo(file.path, flags)), version)
    }
) {
    companion object {
        private val serial = Executors.newSingleThreadExecutor()
    }

    private val prefs = host.getSharedPreferences("app_updates", Activity.MODE_PRIVATE)
    private val folder = File(host.cacheDir, "app-updates")
    private val pm = host.packageManager
    private var started = false
    private var dialog: AlertDialog? = null
    private var execution: ExecutionProgress? = null

    private fun endExecution() {
        execution?.close()
        execution = null
    }
    @Volatile private var generation = 0

    private fun display(next: AlertDialog) {
        dialog?.dismiss()
        dialog = next
        next.show()
    }

    private fun cancel() {
        endExecution()
        generation++
        dialog?.dismiss()
        dialog = null
    }

    fun close() = cancel()

    private fun busy(title: String) {
        display(RexMeeAlertBuilder(host,
            actions = AlertActions(negative = ActionRole.SECONDARY)).setTitle(title).setMessage("请稍候…")
            .setNegativeButton("取消") { _, _ -> cancel() }
            .setOnCancelListener { cancel() }.create())
    }

    private fun failed(message: String, retry: () -> Unit) {
        display(RexMeeAlertBuilder(host,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("应用更新").setMessage(message)
            .setNegativeButton("取消", null).setPositiveButton("重试") { _, _ -> retry() }.create())
    }

    private fun post(id: Int, block: () -> Unit) {
        host.runOnUiThread {
            if (generation == id && !host.isFinishing && !host.isDestroyed) block()
        }
    }

    fun resume() {
        // Android may kill the process while Settings is in front.
        val hash = prefs.getString("pending", null)
        if (hash != null) {
            started = true
            val version = prefs.getString("version", "")!!
            prefs.edit().remove("pending").remove("version").apply()
            val file = File(folder, "$hash.apk")
            if (allowed()) {
                prepare(version, hash, null)
            } else {
                failed("尚未允许 RexMee 安装应用") {
                    if (file.exists()) prepare(version, hash, null) else checkForRelease(true)
                }
            }
        } else if (!started) {
            started = true
            checkForRelease(false)
        }
    }

    fun checkForRelease(manual: Boolean) {
        if (execution != null) return
        val id = ++generation
        if (manual) busy("检查更新")
        worker.execute {
            try {
                val installed = pm.getPackageInfo(host.packageName, 0)
                val currentVersion = installed.versionName ?: error("Missing version")
                val release = lookup(currentVersion)
                post(id) {
                    if (release == null) {
                        if (manual) showUpToDate()
                    } else if (manual || prefs.getString("later", null) != release.version) {
                        offer(release, currentVersion)
                    }
                }
            } catch (_: Exception) {
                if (manual) post(id) { failed("无法获取正式版本或校验信息") { checkForRelease(true) } }
            }
        }
    }

    private fun showUpToDate() {
        display(RexMeeDialogs.updateStatus(host, "已是最新版", FlowTone.DONE))
    }

    private fun offer(release: OfficialRelease, currentVersion: String) {
        val palette = RexMeeDialogs.palette(host)
        val ui = HubWidgets(host, palette)
        fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
        fun versionLabel(version: String) = "v" + version.substringBefore('-').trimStart('v', 'V')
        // This is the selected APK asset's metadata, not the Release's total size.
        val size = release.size.takeIf { it > 0 }?.let {
            when {
                it >= 1024L * 1024 -> String.format(Locale.getDefault(), "%.2f MB", it / 1048576.0)
                it >= 1024L -> String.format(Locale.getDefault(), "%.2f KB", it / 1024.0)
                else -> "$it B"
            }
        }
        fun block(title: String, detail: String, newest: Boolean) = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), px(10), px(16), px(10))
            addView(ui.text(title, if (newest) 21f else 16f, bold = newest).apply {
                if (newest) setTextColor(palette.accent)
            })
            addView(ui.text(detail, 14f, secondary = true).apply {
                setPadding(0, px(4), 0, 0)
            })
        }
        val body = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(8), px(16), px(8))
            val versions = block(versionLabel(release.version),
                "当前 ${versionLabel(currentVersion)}", newest = true)
            addView(versions, ui.groupRow(versions, 0, 2, role = GroupRole.TARGET))
            val packageInfo = block(size?.let { "安装包 · $it" } ?: "安装包",
                "安装后自动删除安装包", newest = false)
            addView(packageInfo, ui.groupRow(packageInfo, 1, 2, role = GroupRole.TARGET))
        }
        display(RexMeeAlertBuilder(host,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("发现新版本")
            .setView(body)
            .setNegativeButton("稍后") { _, _ ->
                prefs.edit().putString("later", release.version).apply()
            }.setPositiveButton("更新") { _, _ ->
                prepare(release.version, release.sha256, release)
            }.create())
    }

    @Suppress("DEPRECATION")
    private fun prepare(version: String, hash: String, release: OfficialRelease?) {
        if (execution != null) return
        val id = ++generation
        dialog?.dismiss()
        dialog = null
        val task = ExecutionProgress(host, "更新 RexMee $version",
            ExecutionStage(if (release == null) "正在验证安装包…" else "正在下载安装包…"), ::cancel)
        execution = task
        worker.execute {
            val apk = File(folder, "$hash.apk")
            val part = File(folder, "$hash.part")
            var verifying = release == null
            try {
                if (id != generation) return@execute
                if (release != null) {
                    folder.mkdirs()
                    var last = -1
                    download(release.url) { input ->
                        OfficialFeed.copy(input, part, release) { percent ->
                            check(id == generation)
                            if (last != percent) {
                                last = percent
                                post(id) {
                                    if (percent == 100) task.stage("下载结束，正在核对文件…")
                                    else task.update(ExecutionStage("已下载 $percent%", completed = percent, denominator = 100))
                                }
                            }
                        }
                    }
                    check(part.renameTo(apk))
                    verifying = true
                    post(id) { task.stage("正在验证安装包…") }
                }
                OfficialFeed.verifyDigest(apk, hash)
                inspect(apk, version)
                check(id == generation)
                post(id) {
                    endExecution()
                    try {
                        if (!allowed()) {
                            prefs.edit().putString("pending", hash).putString("version", version).apply()
                            host.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", host.packageName, null)))
                        } else {
                            val uri = FileProvider.getUriForFile(host, host.packageName + ".updates", apk)
                            host.startActivity(Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }
                    } catch (_: Exception) {
                        prefs.edit().remove("pending").remove("version").apply()
                        failed("无法打开系统安装或授权页面") { prepare(version, hash, null) }
                    }
                }
            } catch (_: Exception) {
                apk.delete()
                post(id) {
                    endExecution()
                    failed(if (verifying) "安装包校验失败，已停止安装" else "下载失败，请检查网络或存储空间") {
                        if (release == null) checkForRelease(true) else prepare(version, hash, release)
                    }
                }
            } finally {
                part.delete()
            }
        }
    }
}
