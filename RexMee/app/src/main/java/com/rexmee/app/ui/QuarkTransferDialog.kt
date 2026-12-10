package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkShareEntry
import com.rexmee.app.core.QuarkSharePage
import com.rexmee.app.core.QuarkShareRef
import com.rexmee.app.core.QuarkShareTransfer
import com.rexmee.app.core.QuarkTransferError
import com.rexmee.app.core.QuarkTransferState
import com.rexmee.app.core.QuarkTransferProvider
import com.rexmee.app.core.plugins.HostDispatchException
import com.rexmee.app.core.QuarkWebReadStatus
import com.rexmee.app.core.QuarkWebSessionReader

/** User-driven Quark share preview, destination folder picker and confirmed single-item transfer. */
internal class QuarkTransferDialog(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val provider: QuarkTransferProvider
) {
    private val ui = HubWidgets(activity, colors)
    private fun px(dp: Int) = (dp * activity.resources.displayMetrics.density + 0.5f).toInt()
    private data class Folder(val id: String, val label: String)
    private var dialog: AlertDialog? = null
    private var closed = false
    private var ticket = 0
    private var busy = false
    private var saving = false
    private val shareFolders = mutableListOf(Folder("0", "分享根目录"))
    private var sharePage = 1
    private var shareMore = false
    private val shareEntries = mutableListOf<QuarkShareEntry>()
    private var selected: QuarkShareEntry? = null
    private var selectedParent = "0"
    private var destination: Folder? = null
    private var destinationPath = ""
    private var destinationIsDefault = false
    private var defaultLookupTicket = 0
    private var defaultDestinationStatus = ""
    private var stoken: String? = null
    private lateinit var share: QuarkShareRef
    private var cookie: String? = null
    private var ua: String? = null
    private lateinit var status: TextView
    private lateinit var breadcrumb: TextView
    private lateinit var selectedLabel: TextView
    private lateinit var destinationLabel: TextView
    private lateinit var list: LinearLayout
    private lateinit var more: android.widget.Button
    private lateinit var save: android.widget.Button
    private var shareLoadingLayer: FrameLayout? = null

    private fun showShareBusy(visible: Boolean) {
        shareLoadingLayer?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun active(id: Int) = !closed && ticket == id &&
        !activity.isFinishing && !activity.isDestroyed
    private fun fail(e: Exception) = if (e is HostDispatchException) e.message.orEmpty()
        else when ((e as? QuarkTransferError)?.reason) {
            QuarkTransferError.Reason.LINK -> "不是有效的夸克分享链接"
            QuarkTransferError.Reason.SESSION -> "未获取到夸克电脑版登录会话，请先在 RexMee 登录"
            QuarkTransferError.Reason.LOGIN -> "夸克要求重新登录，当前会话不可用"
            QuarkTransferError.Reason.PASSWORD -> "提取码缺失或不正确，请填写后重试"
            QuarkTransferError.Reason.EXPIRED -> "分享已失效或受限制"
            QuarkTransferError.Reason.REJECTED -> "夸克拒绝了这次请求，接口可能已变更"
            QuarkTransferError.Reason.FORMAT -> "夸克返回的数据格式不受支持"
            else -> "网络或接口异常，没有确认成功"
        }
    private fun session() {
        // CookieManager is read on UI thread; never copy cookies into storage/logs.
        cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        ua = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
    }
    private fun button(label: String, click: () -> Unit) = ui.action(label, false, click)
    private fun line() = ui.divider().apply { minimumHeight = px(1) }
    private fun box(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(4), px(5), px(4), px(5))
    }
    private fun add(parent: LinearLayout, v: View, margin: Int = 8) {
        parent.addView(v, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = px(margin)
        })
    }

    fun show(link: String) {
        if (activity.isFinishing || activity.isDestroyed) {
            provider.close()
            return
        }
        try { share = QuarkShareTransfer.parseLink(link) }
        catch (e: Exception) {
            provider.close()
            RexMeeAlertBuilder(activity).setMessage(fail(e))
                .show()
            return
        }
        session()
        val shell = box()
        status = ui.caption("").apply { visibility = View.GONE }
        breadcrumb = ui.caption("分享根目录")
        selectedLabel = ui.caption("")
        destinationLabel = ui.caption(defaultDestinationStatus)
        list = box()
        more = button("加载更多分享文件") { loadShare() }
        save = ui.action("确认转存所选文件", true) { confirmSave() }
        val pass = EditText(activity).apply {
            hint = "提取码（需要时填写）"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            setText(share.passcode)
            filters = arrayOf(android.text.InputFilter.LengthFilter(8))
        }
        add(shell, ui.subheading("夸克分享"), 0)
        add(shell, status)
        add(shell, pass)
        add(shell, button("重新读取分享") {
            val candidate = pass.text.toString().trim()
            if (candidate.isNotEmpty() && !candidate.matches(Regex("[A-Za-z0-9]{4,8}"))) {
                status.text = "提取码格式不正确"
            } else {
                share = share.copy(passcode = candidate)
                shareFolders.clear(); shareFolders.add(Folder("0", "分享根目录"))
                shareEntries.clear(); selected = null; stoken = null
                selectedParent = "0"; updateSelected()
                readTokenAndRoot()
            }
        })
        add(shell, breadcrumb)
        add(shell, button("‹ 返回分享上级") {
            if (shareFolders.size > 1) {
                shareFolders.removeAt(shareFolders.lastIndex)
                sharePage = 1; shareEntries.clear(); selected = null
                updateSelected(); list.removeAllViews()
                loadShare()
            }
        })
        add(shell, list)
        add(shell, more)
        add(shell, line())
        add(shell, selectedLabel)
        add(shell, destinationLabel)
        add(shell, button("选择夸克网盘目标文件夹") { chooseDestination() })
        add(shell, save)
        val previewHost = FrameLayout(activity).apply { minimumHeight = px(320) }
        previewHost.addView(shell)
        shareLoadingLayer = centeredLoadingLayer(activity, colors).apply {
            setBackgroundColor(colors.surface)
        }
        previewHost.addView(shareLoadingLayer, FrameLayout.LayoutParams(-1, -1))
        val scroll = ScrollView(activity).apply {
            addView(previewHost)
            isFillViewport = false
        }
        closed = false
        dialog = RexMeeAlertBuilder(activity).setTitle("转存到夸克网盘")
            .setView(scroll).create().apply {
                setOnDismissListener {
                    closed = true; ticket++
                    provider.close()
                    showShareBusy(false)
                    shareLoadingLayer = null
                }
                show()
            }
        updateSelected()
        readTokenAndRoot()
        resolveDefaultDestination()
    }

    /** Find an existing, exact-name folder in the real Quark drive root.
     * The display path is not an ID: only a verified server FID may be saved to.
     * Missing/unreadable/ambiguous paths never silently fall back to root.
     */
    private fun resolveDefaultDestination() {
        if (closed || saving || destination != null) return
        val lookup = ++defaultLookupTicket
        defaultDestinationStatus = ""
        updateSelected()
        session()
        val c = cookie
        val agent = ua
        Thread {
            var found: Folder? = null
            var duplicate = false
            var verified = false
            var unreadable = false
            for (page in 1..1000) {
                val result = runCatching { provider.folder("0", page, c, agent) }.getOrNull()
                if (result == null || result.status != QuarkWebReadStatus.VERIFIED_READ) {
                    unreadable = true
                    break
                }
                result.entries.filter { it.isDirectory && it.name == "Library" }.forEach { folder ->
                    if (found != null && found!!.id != folder.fid) duplicate = true
                    else found = Folder(folder.fid, folder.name)
                }
                if (duplicate) break
                if (!result.hasMore) {
                    verified = true
                    break
                }
            }
            activity.runOnUiThread {
                if (closed || activity.isFinishing || activity.isDestroyed ||
                    lookup != defaultLookupTicket || destination != null) return@runOnUiThread
                if (verified && !duplicate && found != null) {
                    destination = found
                    destinationPath = "根目录 / Library"
                    destinationIsDefault = true
                    defaultDestinationStatus = ""
                } else {
                    defaultDestinationStatus = when {
                        duplicate -> "根目录发现多个 Library 文件夹，请手动选择目标位置"
                        verified -> "根目录未找到 Library；请先在夸克网盘创建此文件夹，或手动选择其他目录"
                        unreadable -> "无法验证 /Library，请确认夸克电脑版已登录，或手动选择目录"
                        else -> "默认目录查询未完成，请手动选择目标目录"
                    }
                }
                updateSelected()
            }
        }.start()
    }

    private fun updateSelected() {
        if (!::selectedLabel.isInitialized) return
        selectedLabel.text = selected?.let { "分享文件：" + it.name } ?: ""
        destinationLabel.text = if (destination == null) defaultDestinationStatus
            else (if (destinationIsDefault) "默认目标：" else "目标位置：") + destinationPath
        save.isEnabled = selected != null && destination != null && stoken != null && !busy && !saving
    }

    private fun readTokenAndRoot() {
        if (busy || saving) return
        val run = ++ticket
        busy = true
        status.text = ""
        status.visibility = View.GONE
        showShareBusy(true)
        updateSelected()
        session()
        val ref = share; val c = cookie; val agent = ua
        Thread {
            try {
                val t = provider.token(ref, c, agent)
                val data = provider.list(ref, t, "0", 1, c, agent)
                activity.runOnUiThread {
                    if (!active(run)) return@runOnUiThread
                    stoken = t; sharePage = 2; shareEntries.clear(); shareEntries.addAll(data.entries)
                    shareMore = data.more; busy = false
                    status.text = ""
                    status.visibility = View.GONE
                    renderShare()
                    showShareBusy(false)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!active(run)) return@runOnUiThread
                    busy = false; status.text = fail(e)
                    status.visibility = View.VISIBLE
                    showShareBusy(false)
                    updateSelected()
                }
            }
        }.start()
    }

    private fun loadShare() {
        val token = stoken ?: return
        if (busy || saving || (sharePage > 1 && !shareMore)) return
        val run = ++ticket
        busy = true
        status.text = ""
        status.visibility = View.GONE
        showShareBusy(true)
        updateSelected()
        val ref = share; val parent = shareFolders.last().id
        val page = sharePage; val c = cookie; val agent = ua
        Thread {
            try {
                val data: QuarkSharePage = provider.list(ref, token, parent, page, c, agent)
                activity.runOnUiThread {
                    if (!active(run)) return@runOnUiThread
                    shareEntries.addAll(data.entries)
                    sharePage = page + 1
                    shareMore = data.more; busy = false
                    status.text = ""
                    status.visibility = View.GONE
                    renderShare()
                    showShareBusy(false)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!active(run)) return@runOnUiThread
                    busy = false; status.text = fail(e)
                    status.visibility = View.VISIBLE
                    showShareBusy(false)
                    updateSelected()
                }
            }
        }.start()
    }

    private fun renderShare() {
        list.removeAllViews()
        breadcrumb.text = shareFolders.joinToString(" / ") { it.label }
        for (entry in shareEntries) {
            val row = ui.row()
            val icon = if (entry.directory) com.rexmee.app.R.drawable.ms_folder
                else QuarkFileTypeIcons.resourceFor(entry.name)
            row.addView(materialSymbolView(activity, icon, colors.secondaryText),
                LinearLayout.LayoutParams(px(24), px(24)).apply { rightMargin = px(10) })
            val title = ui.text(entry.name, 14f).apply { maxLines = 2 }
            row.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            val selectedHere = selected?.fid == entry.fid && selectedParent == shareFolders.last().id
            row.addView(button(if (selectedHere) "已选" else "选择") {
                selected = entry; selectedParent = shareFolders.last().id
                updateSelected(); renderShare()
            }, LinearLayout.LayoutParams(px(72), px(42)))
            if (entry.directory) row.addView(button("进入") {
                shareFolders.add(Folder(entry.fid, entry.name))
                sharePage = 1; shareMore = true; shareEntries.clear(); selected = null
                updateSelected(); list.removeAllViews()
                loadShare()
            }, LinearLayout.LayoutParams(px(62), px(42)))
            add(list, row, 4)
            add(list, line(), 2)
        }
        more.visibility = if (shareMore) View.VISIBLE else View.GONE
        updateSelected()
    }

    private fun chooseDestination() {
        if (saving) return
        val folders = mutableListOf(Folder("0", "根目录"))
        val pageList = box()
        val location = ui.caption("根目录")
        val message = ui.caption("").apply { visibility = View.GONE }
        val moreButton = button("加载更多文件夹") {}
        val holder = box()
        add(holder, location, 0); add(holder, message); add(holder, pageList); add(holder, moreButton)
        val pickerHost = FrameLayout(activity).apply { minimumHeight = px(300) }
        pickerHost.addView(holder)
        val pickerLoading = centeredLoadingLayer(activity, colors).apply {
            setBackgroundColor(colors.surface)
        }
        pickerHost.addView(pickerLoading, FrameLayout.LayoutParams(-1, -1))
        val picker = RexMeeAlertBuilder(activity).setTitle("选择保存位置")
            .setView(ScrollView(activity).apply { addView(pickerHost) })
            .setNegativeButton("取消", null).create()
        var localTicket = 0
        var next = 1
        var hasMore = true
        var inFlight = false
        var verified = false
        lateinit var load: () -> Unit
        fun renderPath() { location.text = folders.joinToString(" / ") { it.label } }
        val up = button("‹ 上一级") {
            if (folders.size > 1 && !inFlight) {
                folders.removeAt(folders.lastIndex); next = 1; hasMore = true; verified = false
                pageList.removeAllViews(); localTicket++; load()
            }
        }
        holder.addView(up, 2)
        val choose = button("选择此文件夹") {
            if (!verified || inFlight || saving) return@button
            defaultLookupTicket++ // Manual selection wins over any pending default lookup.
            destination = folders.last()
            destinationIsDefault = false
            destinationPath = folders.joinToString(" / ") { it.label }
            updateSelected()
            picker.dismiss()
        }
        holder.addView(choose)
        fun updateControls() {
            renderPath()
            choose.isEnabled = verified && !inFlight
            moreButton.visibility = if (hasMore && !inFlight) View.VISIBLE else View.GONE
            up.isEnabled = folders.size > 1 && !inFlight
        }
        load = {
            if (!inFlight && hasMore && next <= 1000) {
                val number = next
                val parent = folders.last().id
                val stamp = ++localTicket
                inFlight = true; verified = false
                message.text = ""
                message.visibility = View.GONE
                pickerLoading.visibility = View.VISIBLE
                updateControls()
                session()
                val c = cookie; val agent = ua
                Thread {
                    val result = runCatching { provider.folder(parent, number, c, agent) }.getOrNull()
                    activity.runOnUiThread {
                        if (closed || !picker.isShowing || stamp != localTicket ||
                            activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        inFlight = false
                        pickerLoading.visibility = View.GONE
                        if (result?.status == QuarkWebReadStatus.VERIFIED_READ) {
                            verified = true
                            next = number + 1; hasMore = result.hasMore
                            message.text = ""
                            message.visibility = View.GONE
                            for (folder in result.entries.filter { it.isDirectory }) {
                                val itemRow = ui.row()
                                itemRow.addView(materialSymbolView(activity,
                                    com.rexmee.app.R.drawable.ms_folder, colors.accent),
                                    LinearLayout.LayoutParams(px(24), px(24)).apply {
                                        rightMargin = px(8)
                                    })
                                itemRow.addView(button(folder.name) {
                                    folders.add(Folder(folder.fid, folder.name))
                                    next = 1; hasMore = true; verified = false
                                    pageList.removeAllViews(); localTicket++; load()
                                }, LinearLayout.LayoutParams(0, px(44), 1f))
                                add(pageList, itemRow, 3)
                            }
                        } else {
                            hasMore = false
                            message.text = "目标目录读取失败"
                            message.visibility = View.VISIBLE
                        }
                        updateControls()
                    }
                }.start()
            }
        }
        moreButton.setOnClickListener { load() }
        picker.setOnDismissListener { localTicket++ }
        picker.show()
        updateControls()
        load()
    }

    private fun confirmSave() {
        val entry = selected ?: return
        val target = destination ?: return
        val t = stoken ?: return
        if (busy || saving) return
        val ref = share
        val parent = selectedParent
        RexMeeAlertBuilder(activity).setTitle("确认转存")
            .setMessage("分享文件：" + entry.name + "\n目标目录：" + destinationPath +
                "\n\n转存会在你的夸克网盘中创建文件。只提交一次，不能自动撤销。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认转存") { _, _ ->
                if (saving || closed) return@setPositiveButton
                saving = true; status.text = ""
                showShareBusy(true)
                updateSelected()
                val run = ++ticket
                val c = cookie; val agent = ua
                Thread {
                    var submitted = false
                    try {
                        val taskId = provider.save(ref, t, parent, entry, target.id, c, agent) {
                            submitted = true
                        }
                        var current = QuarkTransferState.UNKNOWN
                        var saved = emptyList<String>()
                        for (i in 0 until 18) {
                            val check = QuarkShareTransfer.task(taskId, c, agent)
                            current = check.state; saved = check.savedIds
                            if (current !in setOf(QuarkTransferState.PENDING, QuarkTransferState.RUNNING)) break
                            Thread.sleep(800)
                        }
                        val message = when (current) {
                            QuarkTransferState.DONE ->
                                if (QuarkShareTransfer.verify(target.id, entry.name, saved, c, agent))
                                    "转存完成：任务成功，目标目录已回读并匹配文件 ID"
                                else "任务报告完成，但未能在目标目录确认新文件；请刷新目录核实"
                            QuarkTransferState.FAILED -> "夸克报告转存任务失败，请检查分享与容量"
                            else -> "转存任务未确认完成，请稍后在目标目录核实，不要重复提交"
                        }
                        activity.runOnUiThread {
                            if (active(run)) {
                                saving = false
                                showShareBusy(false)
                                status.text = message
                                status.visibility = View.VISIBLE
                                updateSelected()
                            }
                        }
                    } catch (e: Exception) {
                        activity.runOnUiThread {
                            if (active(run)) {
                                saving = false
                                showShareBusy(false)
                                status.text = if (submitted)
                                    "转存请求可能已被接收，请到目标目录核实，勿重复提交"
                                else fail(e)
                                status.visibility = View.VISIBLE
                                updateSelected()
                            }
                        }
                    }
                }.start()
            }.show()
    }
}
