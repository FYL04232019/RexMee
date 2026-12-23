package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.QuarkOrganizePager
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
    private val pager = QuarkOrganizePager(area)
    private val rootPath = "/$area"

    fun open() = browse(rootPath)

    private fun browse(path: String, nextPage: Boolean = false) {
        if (!valid()) return
        if (!nextPage && pager.cached(path)) {
            display(path, pager.snapshot(path))
            return
        }
        busy(true)
        Thread {
            val result = runCatching {
                pager.load(path, cookie, agent, { Thread.currentThread().isInterrupted })
            }
            activity.runOnUiThread {
                if (!valid()) return@runOnUiThread
                busy(false)
                result.fold(onSuccess = {
                    if (it.message.isNotEmpty()) onError(it.message)
                    if (pager.cached(path)) display(path, it)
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
        val keys = mutableListOf<String>()
        fun option(label: String, key: String = "operation:$label", run: () -> Unit) {
            labels.add(label)
            keys.add(key)
            actions.add(run)
        }
        if (path != rootPath)
            option("返回上一级") { browse(MediaDirectoryRules.parentPath(path)) }
        if (allowed(current))
            option("选择当前目录") { selected(current) }
        for (folder in listing.entries.filter { it.folder && it.parentFid == current.fid }
            .sortedBy { it.name.lowercase(java.util.Locale.ROOT) }) {
            option(folder.name, "cloud:" + folder.fid) { browse(folder.path) }
        }
        if (pager.more(path)) option("加载更多") { browse(path, nextPage = true) }
        if (labels.isEmpty()) {
            onError("当前目录没有可选目标")
            return
        }
        RexMeeDialogs.options(activity, path, labels.toTypedArray(), keys = keys) { index ->
            if (valid()) actions.getOrNull(index)?.invoke()
        }
    }
}
