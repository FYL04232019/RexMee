package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem

/** Read-only native folder navigation. Never builds a recursive destination inventory. */
internal class ScopedOrganizeDestinationPicker(
    private val activity: Activity,
    private val area: String,
    private val cookie: String?,
    private val agent: String?,
    private val valid: () -> Boolean,
    private val busy: (Boolean) -> Unit,
    private val allowed: (ScannedCloudItem) -> Boolean,
    private val onError: (String) -> Unit,
    private val selected: (ScannedCloudItem) -> Unit
) {
    private var cache: ScannedArea? = null
    private val rootPath = "/$area"

    fun open() = browse(rootPath)

    private fun browse(path: String) {
        if (!valid()) return
        val existing = cache
        if (existing?.complete == true && path in existing.listedPaths) {
            display(path, existing)
            return
        }
        busy(true)
        Thread {
            val result = runCatching {
                QuarkDualLibraryScanner.browseFolder(area, path, existing,
                    cookie, agent, { Thread.currentThread().isInterrupted })
            }
            activity.runOnUiThread {
                if (!valid()) return@runOnUiThread
                busy(false)
                result.fold(onSuccess = {
                    if (!it.complete) onError(it.message)
                    else { cache = it; display(path, it) }
                }, onFailure = { onError(it.message ?: "目录读取失败") })
            }
        }.start()
    }

    private fun display(path: String, listing: ScannedArea) {
        if (!valid()) return
        val root = listing.rootFid ?: return
        val current = if (path == rootPath)
            ScannedCloudItem(area, root, "0", rootPath, area, true, null)
        else listing.entries.singleOrNull { it.folder && it.path == path } ?: return
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        fun option(label: String, run: () -> Unit) {
            labels.add(label)
            actions.add(run)
        }
        if (path != rootPath)
            option("返回上一级") { browse(MediaDirectoryRules.parentPath(path)) }
        if (allowed(current))
            option("选择当前目录") { selected(current) }
        for (folder in listing.entries.filter { it.folder && it.parentFid == current.fid }
            .sortedBy { it.name.lowercase(java.util.Locale.ROOT) }) {
            option(folder.name + " ›") { browse(folder.path) }
        }
        if (labels.isEmpty()) {
            onError("当前目录没有可选目标")
            return
        }
        RexMeeDialogs.options(activity, path, labels.toTypedArray()) { index ->
            if (valid()) actions.getOrNull(index)?.invoke()
        }
    }
}
