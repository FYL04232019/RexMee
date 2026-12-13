package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryPublishDraft
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.MediaNaming
import com.rexmee.app.core.MediaOrganizePlan
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.QuarkMovieOrganizer
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.QuarkMediaMaintainer
import com.rexmee.app.core.MovieOrganizePreparation
import com.rexmee.app.core.PublishMediaType
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkOrganizeProbe
import com.rexmee.app.core.QuarkMediaReturner
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.storage.LibraryMovieBindingStore
import com.rexmee.app.core.plugins.MediaOrganizerProvider

/**
 * One selected Library VIDEO FILE -> existing Media movie/series directory.
 * Manual category, naming and publication eligibility review are mandatory.
 * The test Move panel and all existing cloud browsing remain independent.
 */
internal class LibraryPublishPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val mediaOrganizer: MediaOrganizerProvider,
    private val onCloudMutation: () -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var matchBusy = false
    private fun setWriteBusy(value: Boolean) {
        busy = value
        onBusyChanged(busy || matchBusy)
    }
    private var scanned: DualScanResult? = null
    private var source: ScannedCloudItem? = null
    private var target: ScannedCloudItem? = null
    private var category: PublishMediaType? = null
    private val movieMatch = LibraryMovieMatchPanel(activity, ui, colors,
        onChanged = { refresh() }, onBusyChanged = { active ->
            matchBusy = active
            onBusyChanged(busy || matchBusy)
        })
    private val sourceText = ui.caption("来源：未选择")
    private val categoryText = ui.caption("分类：待确认")
    private val targetText = ui.caption("目标：待选择现有 Media 目录")
    private val namingText = ui.caption("命名：未生成")
    private val organizeText = ui.caption("整理：未生成")
    private val status = ui.caption("")
    private val publicationStatus = ui.caption("")
    private val typeButton = ui.action("选择电影 / 剧集分类") { chooseCategory() }
    private val targetButton = ui.action("选择 Media 目标文件夹") { chooseTarget() }
    private val organizeButton = ui.action("执行单步正式整理", true) { confirmOrganize() }
    private val organizeRecovery = ui.action("只读核实未决正式整理") { reconcileOrganize() }
    private val publishButton = ui.action("确认单资源上架", true) { confirm() }
    private val recoveryButton = ui.action("核实未决上架（只读）") { reconcile() }
    private val approved = CheckBox(activity).apply {
        text = "我已核对资源身份、现有文件名及发布资格，确认可以上架"
        textSize = 13f
        setTextColor(colors.text)
        isChecked = false
        setOnCheckedChangeListener { _, _ -> refresh() }
    }
    val view = ui.panel()
    private val workflowBody = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        view.addView(ui.subheading("单资源上架 · Library → Media"))
        view.addView(sourceText)
        view.addView(workflowBody)
        workflowBody.addView(movieMatch.view, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(10)
        })
        workflowBody.addView(typeButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        workflowBody.addView(categoryText)
        workflowBody.addView(targetButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        workflowBody.addView(targetText)
        workflowBody.addView(namingText.apply { setPadding(0, dp(8), 0, dp(8)) })
        workflowBody.addView(organizeText.apply { setPadding(0, dp(8), 0, dp(12)) })
        workflowBody.addView(organizeButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        view.addView(organizeRecovery, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8); bottomMargin = dp(12)
        })
        workflowBody.addView(publicationStatus, LinearLayout.LayoutParams(-1, -2))
        workflowBody.addView(approved, LinearLayout.LayoutParams(-1, -2))
        workflowBody.addView(publishButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(10)
        })
        view.addView(status.apply { setPadding(0, dp(10), 0, dp(10)) })
        view.addView(recoveryButton, LinearLayout.LayoutParams(-1, dp(48)))
        refresh()
    }

    fun isRunning() = busy

    fun dispose() {
        generation++
        disposed = true
        movieMatch.dispose()
        matchBusy = false
        onBusyChanged(false)
        // A submitted cloud request completes on its worker. The persistent pending
        // record prevents a second POST even if the activity is recreated.
    }

    fun acceptScan(snapshot: DualScanResult) {
        if (disposed || busy) return
        scanned = snapshot
        source = null
        movieMatch.selectSource(null)
        target = null
        category = null
        approved.isChecked = false
        status.text = if (snapshot.library.complete) "" else "Library 扫描未完成"
        refresh()
    }

    fun selectSource(item: ScannedCloudItem) {
        if (disposed || busy) return
        val snapshot = scanned ?: return
        if (!snapshot.library.readable(item) || item.folder || item.area != "Library") {
            status.text = "来源不属于已读取的 Library 文件，请刷新。"
            return
        }
        source = item
        movieMatch.selectSource(item)
        target = null
        category = null
        approved.isChecked = false
        status.text = if (!LibraryResourcePolicy.canPublish(activity.applicationContext, item))
            "文件受保全、受限或记录异常拦截；禁止上架，但可检查 TMDB 元数据。"
        else if (snapshot.jointlyScanned)
            "已选择来源。请核对分类和现有 Media 目录。"
        else "已选择 Library 文件。确认分类后按目录选择 Media 目标。 "
        refresh()
    }

    private fun chooseCategory() {
        if (disposed || busy || source == null) return
        val labels = arrayOf("电影 · Movies", "剧集 · TV Shows")
        RexMeeDialogs.options(activity, "确认真实作品类型", labels) { i ->
            category = if (i == 0) PublishMediaType.MOVIE else PublishMediaType.SERIES
            target = null
            approved.isChecked = false
            status.text = "分类已人工指定。下一步选择实际存在的 Media 文件夹。"
            refresh()
        }
    }

    private fun chooseTarget() {
        if (disposed || busy) return
        val file = source ?: return
        val kind = category ?: return
        val publishTarget = runCatching { mediaOrganizer.targetFilter(kind) }.getOrNull()
        if (publishTarget == null && kind == PublishMediaType.SERIES) {
            status.text = mediaOrganizer.unavailableReason() ?: "Media Organizer 无法读取上架规则"
            return
        }
        val (cookie, ua) = session()
        ScopedOrganizeDestinationPicker(activity, "Media", cookie, ua,
            valid = { !disposed && source == file && category == kind &&
                !activity.isFinishing && !activity.isDestroyed },
            busy = { setWriteBusy(it); refresh() },
            allowed = { item ->
                (kind == PublishMediaType.MOVIE && QuarkMovieOrganizer.categoryParent(item)) ||
                    publishTarget?.invoke(item.path) == true
            },
            onError = { status.text = it; refresh() },
            selected = { candidate -> loadTargetScope(file, candidate, kind) }
        ).open()
    }

    private fun loadTargetScope(file: ScannedCloudItem, candidate: ScannedCloudItem,
                                kind: PublishMediaType) {
        if (disposed || busy || source != file || category != kind) return
        val ticket = ++generation
        setWriteBusy(true)
        val (cookie, ua) = session()
        val formalTarget = kind == PublishMediaType.MOVIE &&
            QuarkMovieOrganizer.categoryParent(candidate)
        val optional = if (formalTarget) {
            val binding = LibraryMovieBindingStore(activity.applicationContext).read(file)
            val title = binding?.let { MediaOrganizePlan.englishTitle(it, file) }
            val path = if (binding != null && title != null) runCatching {
                candidate.path + "/" + MediaScrapeNaming.propose(file.name, title,
                    binding.year.toInt(), binding.id).folder
            }.getOrNull() else null
            setOfNotNull(path)
        } else emptySet()
        Thread {
            val result = runCatching {
                if (formalTarget)
                    QuarkDualLibraryScanner.scanOperation(file, candidate, optional, cookie, ua)
                else mediaOrganizer.readScope(file, candidate, kind, cookie, ua) {
                    disposed || generation != ticket
                }
            }
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                result.fold(onSuccess = { fresh ->
                    if (!fresh.coversOperation(file, candidate) ||
                        fresh.library.entries.none { it == file } ||
                        fresh.media.entries.none { it == candidate }) {
                        status.text = "来源或目标目录读取失败或已变化：" +
                            fresh.library.message + "；" + fresh.media.message
                    } else {
                        scanned = fresh
                        target = candidate
                        approved.isChecked = false
                        status.text = "已核对来源及目标目录。"
                    }
                }, onFailure = { status.text = it.message ?: "目录读取失败" })
                refresh()
            }
        }.start()
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to agent
    }

    private fun currentDraft(): LibraryPublishDraft? {
        val s = scanned ?: return null
        val a = source ?: return null
        if (!LibraryResourcePolicy.canPublish(activity.applicationContext, a)) return null
        val b = target ?: return null
        val t = category ?: return null
        return try { mediaOrganizer.plan(s, a, b, t) }
            catch (_: Exception) { null }
    }

    fun refreshLibraryPolicy() {
        if (disposed || busy) return
        approved.isChecked = false
        val item = source
        if (item != null) {
            status.text = if (LibraryResourcePolicy.canPublish(activity.applicationContext, item))
                "当前 Library 状态允许继续人工上架审核。请重新确认发布资格。"
            else "该资源受到保全、受限或状态异常拦截；不能进行上架 Move。"
        }
        refresh()
    }

    private fun currentOrganize(): MovieOrganizePreparation? {
        val scan = scanned ?: return null
        val item = source ?: return null
        val parent = target ?: return null
        if (category != PublishMediaType.MOVIE || !QuarkMovieOrganizer.categoryParent(parent))
            return null
        return try {
            QuarkMovieOrganizer.prepare(activity.applicationContext, scan, item, parent)
        } catch (_: Exception) { null }
    }

    private fun refresh() {
        val s = source
        val t = target
        sourceText.text = "来源：" + (s?.path ?: "未选择")
        categoryText.text = "分类：" + when (category) {
            PublishMediaType.MOVIE -> "电影 Movies · 人工确认"
            PublishMediaType.SERIES -> "剧集 TV Shows · 人工确认"
            null -> "待人工选择"
        }
        targetText.text = "目标：" + (t?.path ?: "尚未选择")
        val kind = category
        // Only the current stage is expanded; recovery controls remain reachable.
        workflowBody.visibility = if (s == null) View.GONE else View.VISIBLE
        targetButton.visibility = if (kind == null) View.GONE else View.VISIBLE
        targetText.visibility = targetButton.visibility
        namingText.visibility = if (kind == null) View.GONE else View.VISIBLE
        organizeText.visibility = if (kind == null || t == null) View.GONE else View.VISIBLE
        organizeButton.visibility = if (kind == PublishMediaType.MOVIE && t != null)
            View.VISIBLE else View.GONE
        approved.visibility = if (t == null) View.GONE else View.VISIBLE
        publishButton.visibility = approved.visibility
        val publicationProblem = if (t == null) null else mediaOrganizer.unavailableReason()
        publicationStatus.text = publicationProblem.orEmpty()
        publicationStatus.visibility = if (publicationProblem == null) View.GONE else View.VISIBLE
        namingText.text = if (s == null || kind == null) "命名建议：等待选择"
        else when (kind) {
            PublishMediaType.MOVIE -> movieMatch.previewFor(s) ?: MediaNaming.movieIdentity(s.name)?.let {
                "建议作品目录：" + MediaNaming.movieFolder(it) + "（正式整理需要 TMDB 身份确认）"
            } ?: "文件名缺少可靠电影标题和年份，不允许上架"
            PublishMediaType.SERIES -> MediaNaming.episodeIdentity(s.name)?.let {
                "建议剧集标记：" + MediaNaming.episodeBase(it) + "（本版不执行重命名）"
            } ?: "文件名缺少 SxxExx 标记，不允许上架"
        }
        val match = s?.let { LibraryMovieBindingStore(activity.applicationContext).read(it) }
        val englishTitle = if (s != null && match != null)
            MediaOrganizePlan.englishTitle(match, s) else null
        val moviePlan = if (s != null && match != null && scanned != null &&
            englishTitle != null)
            MediaOrganizePlan.preview(s, englishTitle, match.year.toInt(),
                scanned!!.media, t, match.id)
        else null
        organizeText.text = when {
            kind == PublishMediaType.MOVIE && t != null &&
                MediaDirectoryRules.movieWorkFolder(t.path) ->
                "已选择现有电影作品目录：" + t.path +
                "\n正式整理需选择电影分类根目录；若名称已经规范，可审核后单独人工 Move。"
            s == null -> "作品整理计划：未选择 Library 文件"
            match == null -> "作品整理计划：尚无有效 TMDB 人工绑定，仅可按文件名建议；不能自动整理"
            moviePlan == null -> "作品整理计划：英文作品名、年份或文件格式无法安全确认；请人工核对"
            else -> "整理目标：" + moviePlan.suggestedFolder +
                "/" + moviePlan.suggestedName +
                "\n是否需要 Rename：" + (if (moviePlan.namingRequired) "是" else "否") +
                " · 是否需要 Create Folder：" + (if (moviePlan.needsNewFolder) "是" else "否") +
                "\n" + moviePlan.note +
                "\n单次操作必须二次确认，完成后刷新当前目录；上架仍是独立的人工 Move。"
        }
        val prep = currentOrganize()
        val pending = QuarkMovieOrganizer.hasPending(activity.applicationContext)
        organizeButton.isEnabled = !disposed && !busy && !pending &&
            prep?.operation != null &&
            !QuarkLibraryPublisher.hasPending(activity.applicationContext) &&
            !QuarkMediaReturner.hasPending(activity.applicationContext) &&
            !QuarkMoveProbe.hasPending(activity.applicationContext) &&
            !QuarkOrganizeProbe.hasPending(activity.applicationContext) &&
            !QuarkMediaMaintainer.hasPending(activity.applicationContext)
        organizeRecovery.isEnabled = !disposed && !busy && pending
        typeButton.isEnabled = !disposed && !busy && s != null
        targetButton.isEnabled = !disposed && !busy && s != null && kind != null
        publishButton.isEnabled = !disposed && !busy && approved.isChecked && publicationProblem == null &&
            currentDraft()?.let {
                QuarkMovieOrganizer.readyForPublication(activity.applicationContext, it)
            } == true &&
            !QuarkLibraryPublisher.hasPending(activity.applicationContext) &&
            !QuarkMoveProbe.hasPending(activity.applicationContext) &&
            !QuarkMediaReturner.hasPending(activity.applicationContext) &&
            !QuarkOrganizeProbe.hasPending(activity.applicationContext) &&
            !QuarkMovieOrganizer.hasPending(activity.applicationContext) &&
            !QuarkMediaMaintainer.hasPending(activity.applicationContext)
        recoveryButton.isEnabled = !disposed && !busy &&
            QuarkLibraryPublisher.hasPending(activity.applicationContext)
    }

    private fun confirmOrganize() {
        if (disposed || busy) return
        val scan = scanned ?: return
        val file = source ?: return
        val mediaParent = target ?: return
        val preparation = currentOrganize() ?: run {
            status.text = "请确认 TMDB，选中 /Media/Movies（标准电影分类根目录）。"
            return
        }
        val action = preparation.operation ?: run {
            status.text = "目录和文件均已整理；重扫后选择作品目录，人工上架。"
            return
        }
        val detail = if (action == "mkdir")
            "创建目录：" + preparation.plan.suggestedFolder
        else "重命名 Library 文件：\n" + file.name +
            "\n→ " + preparation.plan.suggestedName +
            "\nFID：" + file.fid
        RexMeeAlertBuilder(activity)
            .setTitle(if (action == "mkdir") "确认真实创建电影目录" else "确认真实重命名电影文件")
            .setMessage(detail +
                "\n\n每次只执行一个写操作。不会复制、删除或自动上架。" +
                "\n所有操作都要重新读取网盘；结果不明时不重试。" +
                "\n完成后须刷新当前目录。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认执行当前一步") { _, _ ->
                submitOrganize(scan, file, mediaParent, preparation)
            }.show()
    }

    private fun submitOrganize(scan: DualScanResult, file: ScannedCloudItem,
                               parent: ScannedCloudItem, preparation: MovieOrganizePreparation) {
        if (disposed || busy) return
        onCloudMutation()
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "正在重新核实相关目录，准备单次正式整理写入…"
        val (cookie, ua) = session()
        Thread {
            val result = QuarkMovieOrganizer.execute(activity.applicationContext,
                scan, file, parent, true, cookie, ua, preparation)
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                scanned = null
                source = null
                movieMatch.selectSource(null)
                target = null
                category = null
                approved.isChecked = false
                status.text = result.message + if (result.verified)
                    "；刷新当前目录，再选择资源和目标目录。" else
                    "；如存在未决防重锁，请使用下方只读核实。"
                refresh()
            }
        }.start()
    }

    private fun reconcileOrganize() {
        if (disposed || busy || !QuarkMovieOrganizer.hasPending(activity.applicationContext))
            return
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "只读 GET 核实正式整理中断状态，不会再发 POST…"
        val (cookie, ua) = session()
        Thread {
            val result = QuarkMovieOrganizer.reconcile(
                activity.applicationContext, cookie, ua)
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                scanned = null
                source = null
                movieMatch.selectSource(null)
                target = null
                category = null
                approved.isChecked = false
                status.text = result.message + if (result.verified)
                    "；防重锁已解除，请刷新当前目录。" else
                    "；保留锁定，禁止重复提交。"
                refresh()
            }
        }.start()
    }

    private fun confirm() {
        if (disposed || busy || !approved.isChecked) return
        val draft = currentDraft() ?: run {
            status.text = "文件名、类型或目标路径不符合本版条件，请重新检查"
            return
        }
        if (QuarkLibraryPublisher.hasPending(activity) ||
            QuarkMoveProbe.hasPending(activity) ||
            QuarkOrganizeProbe.hasPending(activity) ||
            QuarkMovieOrganizer.hasPending(activity) ||
            QuarkMediaMaintainer.hasPending(activity) ||
            !QuarkMovieOrganizer.readyForPublication(activity, draft) ||
            !LibraryResourcePolicy.canPublish(activity.applicationContext, draft.source)) {
            status.text = "存在未决操作，不能重复上架"
            refresh()
            return
        }
        RexMeeAlertBuilder(activity).setTitle("确认上架 · 真实 Move")
            .setMessage("来源：" + draft.source.path +
                "\n目标：" + draft.target.path + "/" + draft.source.name +
                "\n类型：" + (if (draft.type == PublishMediaType.MOVIE) "电影" else "剧集") +
                "\n命名预览：" + draft.namingPreview +
                "\n\n本次仅移动这一份实际文件；不会重命名、复制、删除或补齐字幕等配套资源。" +
                "确认后只提交一次 Move；网络超时、状态未知时禁止重复提交。" +
                "\n\n你已确认此资源符合当前发布要求吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认真实上架") { _, _ -> submit(draft) }
            .show()
    }

    private fun submit(draft: LibraryPublishDraft) {
        if (disposed || busy || !approved.isChecked) return
        if (currentDraft() != draft) {
            approved.isChecked = false
            refresh()
            status.text = "上架选择已变化，请重新预览并确认"
            return
        }
        onCloudMutation()
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "重新检查源文件与 Media 目录，准备执行一次原生 Move…"
        val (cookie, ua) = session()
        Thread {
            val result = mediaOrganizer.execute(activity.applicationContext, draft, cookie, ua)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                if (result.published) {
                    scanned = null // All pre-Move scan positions are now stale.
                    source = null
                    movieMatch.selectSource(null)
                    target = null
                    category = null
                    approved.isChecked = false
                }
                status.text = result.message + if (result.published)
                    "；请重新扫描两库。播放器和 STRM 发布仍未接通。"
                else "；若存在待核实记录，请点击下方只读核实，不要重复移动。"
                refresh()
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy || !QuarkLibraryPublisher.hasPending(activity)) return
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        status.text = "仅执行 GET 回读，核实上一次上架；不会重发 Move…"
        val (cookie, ua) = session()
        Thread {
            val result = QuarkLibraryPublisher.reconcile(activity.applicationContext,
                cookie, ua)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                setWriteBusy(false)
                if (result.published) {
                    scanned = null
                    source = null
                    movieMatch.selectSource(null)
                    target = null
                    category = null
                    approved.isChecked = false
                }
                status.text = result.message + if (result.published)
                    "；上架结果已核实，重新扫描后继续。"
                else "；继续保留防重锁，请核实云盘实际状态。"
                refresh()
            }
        }.start()
    }
}
