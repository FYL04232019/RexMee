package com.rexmee.app.ui

import com.rexmee.app.core.ExecutionStage
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.widget.EditText
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.rexmee.app.core.QuarkShareEntry
import com.rexmee.app.core.QuarkSharePage
import com.rexmee.app.core.QuarkShareRef
import com.rexmee.app.core.QuarkShareTransfer
import com.rexmee.app.core.QuarkTransferError
import com.rexmee.app.core.QuarkTransferState
import com.rexmee.app.core.QuarkTransferProvider
import com.rexmee.app.core.plugins.HostDispatchException
import com.rexmee.app.core.QuarkWebReadStatus

/** User-driven Quark share preview, destination folder picker and confirmed single-item transfer. */
internal class QuarkTransferDialog(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val provider: QuarkTransferProvider
) {
    private val ui = HubWidgets(activity, colors)
    private fun px(dp: Int) = (dp * activity.resources.displayMetrics.density + 0.5f).toInt()
    private data class Folder(val id: String, val label: String)
    private var closed = false
    private var ticket = 0
    private var busy = false
    private var saving = false
    private var execution: ExecutionProgress? = null
    private val shareFolders = mutableListOf(Folder("0", "分享根目录"))
    private var sharePage = 1
    private var shareMore = false
    private val shareEntries = mutableListOf<QuarkShareEntry>()
    private var selected: QuarkShareEntry? = null
    private var selectedParent = "0"
    private var destination: Folder? = null
    private var destinationPath = ""
    private var defaultLookupTicket = 0
    private var defaultDestinationStatus = ""
    private var stoken: String? = null
    private lateinit var share: QuarkShareRef
    private var cookie: String? = null
    private var ua: String? = null
    private lateinit var status: TextView
    private lateinit var breadcrumb: RexMeePathBar
    private lateinit var up: View
    private lateinit var passRow: View
    private lateinit var pass: EditText
    private lateinit var retryRead: View
    private lateinit var changeDestination: View
    private var selectedCheck: android.widget.CompoundButton? = null
    private lateinit var destinationLabel: TextView
    private lateinit var list: LinearLayout
    private lateinit var more: android.widget.Button
    private lateinit var save: android.widget.Button
    private var shareSpinner: View? = null

    private fun showShareBusy(visible: Boolean) {
        shareSpinner?.visibility = if (visible) View.VISIBLE else View.GONE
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
            QuarkTransferError.Reason.PLUGIN_UNAVAILABLE -> QuarkShareTransfer.PLUGIN_REQUIRED
            QuarkTransferError.Reason.FORMAT -> "夸克返回的数据格式不受支持"
            else -> "网络或接口异常，没有确认成功"
        }
    private fun session() {
        // CookieManager is read on UI thread; never copy cookies into storage/logs.
        val snapshot = DriveWebCredentials.capture(activity)
        cookie = snapshot.cookie
        ua = snapshot.agent
    }
    private fun button(label: String, click: () -> Unit) = ui.action(label, ActionRole.ORDINARY, click)
    private fun line() = ui.divider().apply { minimumHeight = px(1) }
    private fun box(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        applyCardGeometry()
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
        try { share = provider.parseLink(link) }
        catch (e: Exception) {
            provider.close()
            RexMeeAlertBuilder(activity).setMessage(fail(e))
                .show()
            return
        }
        session()
        val body = column()
        status = ui.caption("").apply {
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        pass = ui.input("提取码").apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(share.passcode)
            filters = arrayOf(android.text.InputFilter.LengthFilter(provider.web.maxLength))
        }
        passRow = ui.row().apply {
            visibility = View.GONE
            addView(pass, LinearLayout.LayoutParams(0, -2, 1f))
            addView(textAction("重试") { retryWithPasscode() }, LinearLayout.LayoutParams(-2, px(48)))
        }
        retryRead = textAction("重试") {
            if (stoken == null) readTokenAndRoot() else loadShare()
        }.apply {
            visibility = View.GONE
        }
        breadcrumb = RexMeePathBar(activity, colors).apply { showPath(listOf("分享根目录")) }
        up = FrameLayout(activity).apply {
            // The path bar is a separate painted surface. End the arrow
            // 12dp before its outer edge inside the existing 48dp action.
            val arrow = OpticalFoldIndicator(activity,colors.accent,true,
                com.rexmee.app.R.drawable.ms_arrow_back,20)
            val slot = arrow.foldIndicatorParams()
            addView(arrow, FrameLayout.LayoutParams(slot.width,slot.height,Gravity.END or Gravity.CENTER_VERTICAL).apply {
                rightMargin = OpticalSpacing.gap(arrow)-arrow.guard
            })
            contentDescription = "返回分享上级"
            isFocusable = true
            visibility = View.GONE
            setOnClickListener {
                if (shareFolders.size > 1 && !busy && !saving) {
                    shareFolders.removeAt(shareFolders.lastIndex)
                    reloadShareFolder()
                }
            }
        }
        val pathRow = ui.row().apply {
            minimumHeight = px(32)
            addView(up, LinearLayout.LayoutParams(px(48), px(48)))
            addView(breadcrumb, LinearLayout.LayoutParams(0, -2, 1f))
        }
        list = column()
        more = textAction("加载更多") { loadShare() }.apply { visibility = View.GONE }
        add(body, status, 0)
        add(body, passRow, 0)
        add(body, retryRead, 0)
        add(body, pathRow, 0)
        shareSpinner = inlineLoadingSpinner(activity, colors).apply { visibility = View.GONE }
            .also { spinner ->
                body.addView(spinner, LinearLayout.LayoutParams(px(28), px(28)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = px(12)
                    bottomMargin = px(12)
                })
            }
        add(body, list, 0)
        add(body, more, 0)

        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            defaultFocusHighlightEnabled = false
            minimumHeight = px(84)
            addView(body)
        }
        val footer = column()
        add(footer, line(), 0)
        destinationLabel = ui.text("", 14f).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        changeDestination = textAction("更改") { chooseDestination() }.apply {
            contentDescription = "更改保存位置"
        }
        val destinationRow = ui.row().apply {
            minimumHeight = px(48)
            addView(destinationLabel, LinearLayout.LayoutParams(0, -2, 1f))
            addView(changeDestination, LinearLayout.LayoutParams(-2, px(48)))
        }
        footer.addView(destinationRow, ui.groupRow(destinationRow, 0, 1, role = GroupRole.TARGET))
        val dialog = RexMeeDialogs.bottomDialog(activity)
        save = ui.action("转存", ActionRole.PRIMARY) { confirmSave(dialog) }
        add(footer, flowActions(colors, save to ActionRole.PRIMARY), 8)

        val heading = ui.heading("转存预览").apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        closed = false
        dialog.setTitle("转存预览")
        dialog.setOnDismissListener {
            closed = true
            execution?.close()
            execution = null
            ticket++
            provider.close()
            showShareBusy(false)
            shareSpinner = null
        }
        RexMeeDialogs.showBottomReview(activity, dialog, heading, scroll, footer)
        updateSelected()
        readTokenAndRoot()
        resolveDefaultDestination()
    }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private fun textAction(label: String, onClick: () -> Unit) =
        flatActionButton(activity, label, colors, ActionRole.ORDINARY, 14f, onClick)

    private fun retryWithPasscode() {
        if (busy || saving) return
        val candidate = pass.text.toString().trim()
        if (!provider.web.validPasscode(candidate)) {
            status.text = "请输入有效的提取码"
            status.visibility = View.VISIBLE
            return
        }
        pass.clearFocus()
        (activity.getSystemService(Activity.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(pass.windowToken, 0)
        share = share.copy(passcode = candidate)
        shareFolders.subList(1, shareFolders.size).clear()
        shareEntries.clear()
        selected = null
        stoken = null
        renderShare()
        readTokenAndRoot()
    }

    private fun reloadShareFolder() {
        sharePage = 1
        shareMore = false
        shareEntries.clear()
        selected = null
        renderShare()
        loadShare()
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
                    destinationPath = "/Library"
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
        destinationLabel.text = if (destination != null) "保存到  " + destinationPath
            else defaultDestinationStatus.ifEmpty { "保存位置" }
        changeDestination.isEnabled = !saving
        save.text = if (selected == null) "转存" else "转存（1 项）"
        save.isEnabled = selected != null && destination != null && stoken != null && !busy && !saving
    }

    private fun readTokenAndRoot() {
        if (busy || saving) return
        val run = ++ticket
        busy = true
        status.text = ""
        status.visibility = View.GONE
        retryRead.visibility = View.GONE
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
                    passRow.visibility = View.GONE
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
                    val needsPasscode = (e as? QuarkTransferError)?.reason == QuarkTransferError.Reason.PASSWORD
                    if (needsPasscode) passRow.visibility = View.VISIBLE
                    retryRead.visibility = if (passRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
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
        retryRead.visibility = View.GONE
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
                    retryRead.visibility = View.VISIBLE
                    status.visibility = View.VISIBLE
                    showShareBusy(false)
                    updateSelected()
                }
            }
        }.start()
    }

    private fun renderShare() {
        list.removeAllViews()
        selectedCheck = null
        breadcrumb.showPath(shareFolders.map { it.label })
        up.visibility = if (shareFolders.size > 1) View.VISIBLE else View.GONE
        for (entry in shareEntries) {
            val selectedHere = selected?.fid == entry.fid && selectedParent == shareFolders.last().id
            val check = selectionIndicator(activity, colors, selectedHere, multiple = false).compactChoice(visualOnly = true).apply {
                isClickable = true
                isFocusable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                contentDescription = "选择 " + entry.name
                compoundDrawableTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(colors.accent, colors.secondaryText))
            }
            if (selectedHere) selectedCheck = check
            fun toggleSelection() {
                if (busy || saving) {
                    check.isChecked = selectedCheck === check
                    return
                }
                val wasSelected = selectedCheck === check
                selectedCheck?.isChecked = false
                selected = if (wasSelected) null else entry
                selectedCheck = if (wasSelected) null else check
                selectedParent = shareFolders.last().id
                check.isChecked = !wasSelected
                updateSelected()
            }
            check.setOnClickListener { toggleSelection() }
            val details = ui.row().apply {
                minimumHeight = px(48)
                isFocusable = true
                contentDescription = if (entry.directory) "进入 " + entry.name else entry.name
                setOnClickListener {
                    if (!entry.directory) toggleSelection()
                    else if (!busy && !saving) {
                        shareFolders.add(Folder(entry.fid, entry.name))
                        reloadShareFolder()
                    }
                }
                val icon = if (entry.directory) com.rexmee.app.R.drawable.ms_folder
                    else QuarkFileTypeIcons.resourceFor(entry.name)
                addView(ui.objectIcon(icon), ui.objectIconParams())
                addView(ui.text(entry.name, 16f).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            val row = ui.row().apply {
                addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                addView(check, LinearLayout.LayoutParams(check.selectionSlotWidth(), check.selectionSlotHeight()))
                check.expandIndependentTouch(this)
            }
            row.colorKey("share-file:" + entry.fid)
            ui.appendGroupRow(list, row, role = GroupRole.CHOICE)
        }
        more.visibility = if (shareMore) View.VISIBLE else View.GONE
        updateSelected()
    }

    private fun chooseDestination() {
        if (saving) return
        val folders = mutableListOf(Folder("0", "根目录"))
        val pageList = box()
        val location = RexMeePathBar(activity, colors).apply { showPath(listOf("根目录")) }
        val message = ui.caption("").apply { visibility = View.GONE }
        val moreButton = button("加载更多文件夹") {}
        val holder = box()
        add(holder, location, 0); add(holder, message); add(holder, pageList); add(holder, moreButton)
        val pickerHost = FrameLayout(activity).apply { minimumHeight = px(300) }
        pickerHost.addView(holder)
        val pickerLoading = centeredLoadingLayer(activity, colors)
        pickerHost.addView(pickerLoading, FrameLayout.LayoutParams(-1, -1))
        val picker = RexMeeAlertBuilder(activity,
            actions = AlertActions(negative = ActionRole.SECONDARY)).setTitle("选择保存位置")
            .setView(ScrollView(activity).apply { addView(pickerHost) })
            .setNegativeButton("取消", null).create()
        var localTicket = 0
        var next = 1
        var hasMore = true
        var inFlight = false
        var verified = false
        lateinit var load: () -> Unit
        fun renderPath() { location.showPath(folders.map { it.label }) }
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
            destinationPath = folders.drop(1).joinToString("/", prefix = "/") { it.label }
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
                                itemRow.addView(ui.objectIcon(com.rexmee.app.R.drawable.ms_folder),
                                    ui.objectIconParams())
                                itemRow.setPadding(px(12), px(8), px(12), px(8))
                                itemRow.addView(ui.text(folder.name), LinearLayout.LayoutParams(0, -2, 1f))
                                itemRow.setOnClickListener {
                                    folders.add(Folder(folder.fid, folder.name))
                                    next = 1; hasMore = true; verified = false
                                    pageList.removeAllViews(); localTicket++; load()
                                }
                                itemRow.isFocusable = true
                                itemRow.colorKey("cloud:" + folder.fid)
                                ui.appendGroupRow(pageList, itemRow, role = GroupRole.CHOICE)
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

    private fun confirmSave(preview: Dialog) {
        val entry = selected ?: return
        val target = destination ?: return
        val t = stoken ?: return
        if (busy || saving) return
        val ref = share
        val parent = selectedParent
        RexMeeAlertBuilder(activity,FlowTone.PREVIEW,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setCustomTitle(flowHeading(activity,"转存预览",FlowTone.PREVIEW,"待转存 1 项"))
            .setView(transferPreview(activity, colors, destinationPath, listOf(entry.name),
                "转存会在你的夸克网盘中创建文件。只提交一次，不能自动撤销。"))
            .setNegativeButton("取消", null)
            .setPositiveButton("确认转存") { _, _ ->
                if (saving || closed) return@setPositiveButton
                saving = true; status.text = ""
                retryRead.visibility = View.GONE
                val task = ExecutionProgress(activity, "转存中", ExecutionStage("正在提交：" + entry.name))
                execution = task
                updateSelected()
                val run = ++ticket
                val c = cookie; val agent = ua
                Thread {
                    var submitted = false
                    try {
                        val taskId = provider.save(ref, t, parent, entry, target.id, c, agent) {
                            submitted = true
                        }
                        activity.runOnUiThread { task.stage("等待网盘处理…") }
                        val (current, saved) = provider.awaitTask(taskId, c, agent) { !active(run) }
                        if (current == QuarkTransferState.DONE)
                            activity.runOnUiThread { task.stage("核验目标文件：" + entry.name) }
                        val verified = current == QuarkTransferState.DONE &&
                            provider.verify(target.id, entry.name, saved, c, agent)
                        activity.runOnUiThread {
                            task.close()
                            if (execution === task) execution = null
                            if (!active(run)) return@runOnUiThread
                            if (verified) {
                                preview.dismiss()
                                TransferResultOverlay.show(activity, colors, TransferFeedbackState.SUCCESS,
                                    "目标目录已回读并匹配文件 ID")
                                return@runOnUiThread
                            }
                            saving = false
                            status.text = when (current) {
                                QuarkTransferState.DONE ->
                                    "任务报告完成，但未能在目标目录确认新文件；请刷新目录核实"
                                QuarkTransferState.FAILED ->
                                    "夸克报告转存任务失败，请检查分享与容量"
                                else -> "转存任务未确认完成，请稍后在目标目录核实，不要重复提交"
                            }
                            status.visibility = View.VISIBLE
                            updateSelected()
                        }
                    } catch (e: Exception) {
                        activity.runOnUiThread {
                            task.close()
                            if (execution === task) execution = null
                            if (active(run)) {
                                saving = false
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
