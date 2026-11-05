package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.widget.ImageView
import android.widget.ScrollView
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.EditText
import android.widget.LinearLayout
import com.rexmee.app.core.*
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.storage.MediaMovieBindingStore
import com.rexmee.app.storage.MediaMovieMatch

/**
 * M6-25: select and explicitly authorize ONE Media write at a time.
 * Can only receive a fresh complete Media scan. Does not batch or auto-continue.
 */
internal class MediaMaintenancePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val onCloudMutation: () -> Unit = {},
    private val onFileSelected: (String) -> Unit = {},
    private val embedded: Boolean = false
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var lookupBusy = false
    private var manualMode = false
    private val posterExecutor = Executors.newFixedThreadPool(2)
    private val discoverySettings = DiscoverySettingsStore(activity.applicationContext)
    private val movieBindings = MediaMovieBindingStore(activity.applicationContext)
    private var media: ScannedArea? = null
    private var selected: ScannedCloudItem? = null
    private var files = emptyList<ScannedCloudItem>()
    private var shown = 0
    private val pageSize = 24
    val view = ui.panel()
    private val status = ui.caption("尚未扫描 Media；请先读取当前资源库。")
    private val summary = ui.caption("目标标准固定为 /Media/Movies 与 /Media/TV Shows。")
    private val selection = ui.caption("尚未选择要整理的 Media 文件。")
    private val planText = ui.caption("先选择 Media 视频，然后人工确认 TMDB 电影身份。")
    private val pendingHint = ui.caption("").apply { visibility = View.GONE }
    private val writeFeedback = ui.caption("").apply { visibility = View.GONE }
    private val identityText = ui.caption("尚未绑定 TMDB；手动填写名称不能直接授权网盘改名。")
    private val searchMovie = ui.action("TMDB · 手动搜索") { searchIdentity() }
    private val manualToggle = ui.action("手动修正搜索关键词") {
        manualMode = !manualMode
        renderSearchMode()
    }
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val rootControls = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val selectedDetails = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }
    private val filter = EditText(activity).apply {
        hint = "按文件名／路径筛选 Media 视频"
        textSize = 13f
        isSingleLine = true
    }
    private val englishName = EditText(activity).apply {
        hint = "TMDB 搜索关键词（允许中文／英文）"
        textSize = 14f
        isSingleLine = true
    }
    private val year = EditText(activity).apply {
        hint = "TMDB 搜索年份（4 位）"
        textSize = 14f
        isSingleLine = true
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
    }
    private val createMovies = ui.action("创建标准 Movies 分类目录") {
        confirmRoot(MediaCollectionType.MOVIE)
    }
    private val createSeries = ui.action("创建标准 TV Shows 分类目录") {
        confirmRoot(MediaCollectionType.SERIES)
    }
    private val execute = ui.action("确认单部电影下一步整理", true) { confirmMovie() }
    private val recover = ui.action("只读核实未决 Media 整理") { reconcile() }
    private val more = ui.action("查看更多 Media 视频") { addFiles() }
    private fun dp(x: Int) = activity.rexDp(x.toFloat()).toInt()

    private fun listen(field: EditText, callback: () -> Unit) {
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                callback()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    init {
        view.addView(ui.subheading("Media · 实际标准化整理"))
        view.addView(ui.caption(
            "正式目标：Movies/Title (Year)/Title (Year).mkv，" +
            "TV Shows/Series (Year)/Season 01/Series S01E01.mkv。" +
            "电影目标采用 Title (Year) {tmdb-ID}，视频多版本使用「 - 版本」后缀。" +
            "必须先人工选择 TMDB 搜索结果；旧目录只作来源。一次只确认一项云端写入。" +
            "外挂字幕和音轨等配套文件暂不支持孤立迁移。"
        ).apply { setPadding(0, dp(8), 0, dp(12)) })
        view.addView(summary)
        view.addView(rootControls)
        rootControls.addView(createMovies, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        rootControls.addView(createSeries, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        view.addView(status.apply { setPadding(0, dp(12), 0, dp(8)) })
        if (!embedded) {
            view.addView(ui.subheading("选择现有 Media 电影文件"))
            view.addView(filter, LinearLayout.LayoutParams(-1, dp(48)))
            view.addView(list)
            view.addView(more, LinearLayout.LayoutParams(-1, dp(44)))
        }
        more.visibility = View.GONE
        view.addView(selectedDetails)
        selectedDetails.addView(selection.apply { setPadding(0, dp(12), 0, dp(8)) })
        selectedDetails.addView(manualToggle, LinearLayout.LayoutParams(-1, dp(44)))
        selectedDetails.addView(englishName, LinearLayout.LayoutParams(-1, dp(48)))
        selectedDetails.addView(year, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        selectedDetails.addView(searchMovie, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        selectedDetails.addView(identityText.apply { setPadding(0, dp(8), 0, dp(8)) })
        selectedDetails.addView(planText.apply { setPadding(0, dp(12), 0, dp(10)) })
        view.addView(pendingHint.apply { setPadding(0, dp(10), 0, dp(10)) })
        view.addView(writeFeedback.apply { setPadding(0, dp(8), 0, dp(10)) })
        view.addView(execute, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(recover, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        listen(filter) { updateCandidates() }
        listen(englishName) { refresh() }
        listen(year) { refresh() }
        renderSearchMode()
        refresh()
    }

    fun dispose() {
        generation++
        disposed = true
        posterExecutor.shutdownNow()
    }
    fun isRunning() = busy || lookupBusy

    /** One workbench file is the only entrypoint; no second Media picker. */
    fun selectSource(file: ScannedCloudItem) {
        if (media?.complete != true || !MediaDirectoryRules.video(file.name)) return
        val verified = media?.entries?.singleOrNull {
            !it.folder && it.fid == file.fid && it.path == file.path &&
                it.name == file.name && it.size == file.size
        } ?: return
        selectFile(verified)
    }

    /** Restore selection only when present in an accepted complete Media scan. */
    fun restoreSelection(fid: String) {
        if (media?.complete != true) return
        val file = media?.entries?.singleOrNull {
            it.fid == fid && !it.folder && MediaDirectoryRules.video(it.name)
        } ?: return
        if (!disposed && !busy) selectFile(file)
    }

    private fun renderSearchMode() {
        englishName.visibility = if (manualMode) View.VISIBLE else View.GONE
        year.visibility = if (manualMode) View.VISIBLE else View.GONE
        searchMovie.visibility = if (manualMode) View.VISIBLE else View.GONE
        manualToggle.visibility = if (selected != null) View.VISIBLE else View.GONE
        refresh()
    }

    fun acceptScan(area: ScannedArea) {
        if (disposed || busy) return
        media = area
        selected = null
        generation++ // invalidate a pending TMDB search for an earlier cloud snapshot
        lookupBusy = false
        if (area.complete && area.name == "Media") {
            status.text = "已取得本次完整的 Media 扫描。请逐项选择进行规范化。"
        } else status.text = "Media 扫描不完整，正式整理已禁止。"
        englishName.setText("")
        year.setText("")
        manualMode = false
        updateCandidates()
        renderSearchMode()
    }

    private fun updateCandidates() {
        val area = media
        val query = filter.text.toString().trim()
        files = if (area?.complete != true) emptyList() else area.entries
            .filter { !it.folder && MediaDirectoryRules.video(it.name) &&
                (query.isEmpty() || it.path.contains(query, ignoreCase = true)) }
            .sortedBy { it.path.lowercase(java.util.Locale.ROOT) }
        shown = 0
        list.removeAllViews()
        addFiles()
    }

    private fun addFiles() {
        if (disposed) return
        val end = minOf(shown + pageSize, files.size)
        for (i in shown until end) {
            val file = files[i]
            val button = ui.action("选择：" + file.name) { selectFile(file) }
            list.addView(button, LinearLayout.LayoutParams(-1, dp(44)).apply {
                bottomMargin = dp(5)
            })
        }
        shown = end
        more.visibility = if (shown < files.size) View.VISIBLE else View.GONE
    }

    private fun selectFile(file: ScannedCloudItem) {
        if (disposed || busy || media?.entries?.contains(file) != true) return
        generation++
        lookupBusy = false
        selected = file
        onFileSelected(file.fid)
        val hints = MediaAutoMovieQuery.infer(
            file.name, MediaDirectoryRules.parentPath(file.path))
        englishName.setText(hints?.primaryTitle.orEmpty())
        year.setText(hints?.year?.toString().orEmpty())
        selection.text = "当前选择：" + file.path +
            "\nFID：" + file.fid +
            (if (hints != null) "\n自动提取：" +
                hints.primaryTitle + " (" + hints.year + ")"
             else "\n无法可靠提取标题／年份，请手动修正搜索")
        val existing = movieBindings.read(file)
        manualMode = existing == null && hints == null
        renderSearchMode()
        when {
            existing != null ->
                status.text = "已确认 TMDB #" + existing.tmdbId + "，无需重复搜索"
            hints == null ->
                status.text = "无法可靠识别电影名或年份，请手动搜索 TMDB"
            !discoverySettings.configured() -> {
                status.text = "已自动识别，但尚未配置 TMDB Token；请到设置 → TMDB"
                manualMode = true
                renderSearchMode()
            }
            else -> searchQueries(file, hints.queries, hints.year, true)
        }
        refresh()
    }

    private fun confirmed(): MediaMovieMatch? =
        selected?.let { movieBindings.read(it) }

    private fun identityTitle(match: MediaMovieMatch): String =
        MediaScrapeNaming.safeTitle(match.originalTitle.ifBlank { match.title })

    private fun proposalError(): String? {
        val area = media ?: return null
        val file = selected ?: return null
        val match = confirmed() ?: return "请先通过 TMDB 搜索并人工确认电影 ID"
        return try {
            QuarkMediaMaintainer.prepare(activity.applicationContext, area, file,
                identityTitle(match), match.year)
            null
        } catch (e: MediaMaintainBlocked) { e.reason }
        catch (e: IllegalArgumentException) { e.message ?: "命名验证失败" }
        catch (_: Exception) { "请重新核实作品身份、文件版本和目标路径" }
    }

    private fun proposal(): MediaMaintainStep? {
        val area = media ?: return null
        val file = selected ?: return null
        val match = confirmed() ?: return null
        return try {
            QuarkMediaMaintainer.prepare(activity.applicationContext, area, file,
                identityTitle(match), match.year)
        } catch (_: Exception) { null }
    }

    private fun searchIdentity() {
        val file = selected ?: return
        if (disposed || busy || lookupBusy) return
        val term = englishName.text.toString().trim()
        val requestedYear = year.text.toString().toIntOrNull()
        if (term.isBlank() || term.length > 180 ||
            requestedYear == null || requestedYear !in 1900..2099) {
            status.text = "请修正 TMDB 搜索关键词和四位年份"
            manualMode = true
            renderSearchMode()
            return
        }
        searchQueries(file, listOf(term), requestedYear, false)
    }

    /** Auto lookup is a GET-only discovery action, not an automatic identity binding. */
    private fun searchQueries(file: ScannedCloudItem, queries: List<String>,
                              yearHint: Int, automatic: Boolean) {
        if (disposed || busy || lookupBusy || selected != file ||
            queries.isEmpty() || yearHint !in 1900..2099) return
        if (!discoverySettings.configured()) {
            status.text = "未配置 TMDB Token，请先到设置 → TMDB"
            manualMode = true
            renderSearchMode()
            return
        }
        val token = try { discoverySettings.token() } catch (_: Exception) {
            status.text = "TMDB Token 无法读取，请检查设置"
            manualMode = true
            renderSearchMode()
            return
        }
        val ticket = ++generation
        lookupBusy = true
        status.text = if (automatic) "已从文件名识别片名和年份，正在自动搜索 TMDB…"
                      else "正在按修改后的关键词搜索 TMDB…"
        refresh()
        Thread {
            val byId = LinkedHashMap<Int, DiscoveryTitle>()
            var failure: DiscoveryFailure? = null
            for (query in queries.distinct().take(3)) {
                if (disposed || generation != ticket) break
                try {
                    val results = TmdbMovieLookup.search(MovieIdentity(query, yearHint), token)
                    for (movie in results) {
                        if (movie.id > 0 && movie.mediaType == "movie")
                            byId.putIfAbsent(movie.id, movie)
                    }
                    // If the query itself produces a strong title+year match,
                    // stop instead of sending redundant alias searches.
                    if (results.any { movie ->
                        movie.year == yearHint.toString() &&
                            (movie.title.equals(query, ignoreCase = true) ||
                                movie.originalTitle.equals(query, ignoreCase = true))
                    }) break
                } catch (e: DiscoveryException) {
                    failure = e.type
                    if (failure == DiscoveryFailure.AUTH ||
                        failure == DiscoveryFailure.RATE_LIMIT) break
                } catch (_: Exception) {
                    failure = DiscoveryFailure.NETWORK
                }
            }
            val ranked = MediaAutoMovieQuery.prioritize(byId.values, yearHint)
            activity.runOnUiThread {
                if (!selectionValid(file, ticket)) return@runOnUiThread
                lookupBusy = false
                refresh()
                if (ranked.isEmpty()) {
                    status.text = when (failure) {
                        DiscoveryFailure.AUTH -> "TMDB Token 无效或未授权，请到设置中检查"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求受限，请稍后手动搜索"
                        DiscoveryFailure.UNEXPECTED -> "TMDB 结果无法识别，可手动修正关键词"
                        DiscoveryFailure.NETWORK -> "TMDB 网络连接失败，可手动重试"
                        else -> "没有找到可靠候选，请手动修改关键词"
                    }
                    manualMode = true
                    renderSearchMode()
                } else {
                    status.text = "已找到 " + ranked.size +
                        " 个 TMDB 候选，请选择正确作品；尚未自动绑定"
                    showCandidates(file, ticket, yearHint, ranked, automatic)
                }
            }
        }.start()
    }

    private fun selectionValid(file: ScannedCloudItem, ticket: Int): Boolean =
        !disposed && generation == ticket && selected == file &&
            media?.entries?.contains(file) == true &&
            !activity.isFinishing && !activity.isDestroyed

    /** Native movie list with poster, localized/original title, year and TMDB ID. */
    private fun showCandidates(file: ScannedCloudItem, ticket: Int, yearHint: Int,
                               candidates: List<DiscoveryTitle>, automatic: Boolean) {
        if (!selectionValid(file, ticket)) return
        val vertical = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        val scroll = ScrollView(activity).apply {
            addView(vertical)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(if (automatic) "自动识别候选 · 请人工确认" else "TMDB 搜索候选")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setNeutralButton("修改搜索") { _, _ ->
                if (selectionValid(file, ticket)) {
                    manualMode = true
                    renderSearchMode()
                }
            }.create()
        for (movie in candidates.take(12)) {
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(7), dp(4), dp(7))
                isClickable = true
                isFocusable = true
            }
            val poster = ImageView(activity).apply {
                setImageResource(com.rexmee.app.R.drawable.ms_image)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            line.addView(poster, LinearLayout.LayoutParams(dp(62), dp(92)))
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            labels.addView(ui.text(movie.title, 14f, true))
            val original = movie.originalTitle.trim().ifBlank { movie.title }
            labels.addView(ui.caption("原名：" + original))
            labels.addView(ui.caption("年份：" + movie.year +
                " · TMDB #" + movie.id +
                if (movie.year != yearHint.toString()) " · 年份不同，需核实" else ""))
            line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            line.setOnClickListener {
                if (!selectionValid(file, ticket)) return@setOnClickListener
                dialog.dismiss()
                confirmCandidate(file, ticket, yearHint, movie)
            }
            vertical.addView(line, LinearLayout.LayoutParams(-1, -2))
            vertical.addView(ui.divider(), LinearLayout.LayoutParams(-1, dp(1)))
            loadCandidatePoster(movie, poster, file, ticket)
        }
        dialog.show()
    }

    private fun loadCandidatePoster(movie: DiscoveryTitle, target: ImageView,
                                    file: ScannedCloudItem, ticket: Int) {
        val url = DiscoveryCatalog.posterUrl(movie.posterPath) ?: return
        try {
            posterExecutor.execute {
                var connection: HttpsURLConnection? = null
                try {
                    connection = (url.openConnection() as HttpsURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 9000
                        readTimeout = 9000
                        useCaches = false
                    }
                    if (connection.responseCode != 200) return@execute
                    val bitmap = connection.inputStream.use { stream ->
                        val out = ByteArrayOutputStream()
                        val data = ByteArray(4096)
                        while (true) {
                            val count = stream.read(data)
                            if (count < 0) break
                            if (out.size() + count > 1024 * 1024) return@execute
                            out.write(data, 0, count)
                        }
                        BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
                    }
                    if (bitmap != null) activity.runOnUiThread {
                        if (selectionValid(file, ticket)) target.setImageBitmap(bitmap)
                    }
                } catch (_: Exception) {
                    // Poster loading failure must not block identity confirmation.
                } finally { connection?.disconnect() }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // UI has already been disposed; no further poster work.
        }
    }

    private fun confirmCandidate(file: ScannedCloudItem, ticket: Int, hintYear: Int,
                                 movie: DiscoveryTitle) {
        if (!selectionValid(file, ticket)) return
        AlertDialog.Builder(activity)
            .setTitle("人工确认 TMDB #" + movie.id)
            .setMessage("云端文件：" + file.path +
                "\n电影：" + movie.title + " (" + movie.year + ")" +
                "\n原名：" + movie.originalTitle +
                (if (movie.year != hintYear.toString())
                    "\n警告：TMDB 年份与文件名推测年份不同，请人工确认" else "") +
                "\n\n只保存本机 TMDB 绑定，不会执行 Create Folder、Move 或 Rename。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认绑定") { _, _ ->
                if (!selectionValid(file, ticket) || busy) return@setPositiveButton
                status.text = try {
                    movieBindings.save(file, movie)
                    "已确认 TMDB #" + movie.id + "，已生成整理目标预览"
                } catch (_: Exception) { "本机 TMDB 身份保存失败，云端未修改" }
                refresh()
            }.show()
    }

    private fun refresh() {
        selectedDetails.visibility = if (selected != null) View.VISIBLE else View.GONE
        rootControls.visibility = if (selected == null) View.VISIBLE else View.GONE
        execute.visibility = if (selected != null ||
            QuarkMediaMaintainer.hasPending(activity.applicationContext)) View.VISIBLE else View.GONE
        recover.visibility = if (QuarkMediaMaintainer.hasPending(activity.applicationContext))
            View.VISIBLE else View.GONE
        val a = media
        val pending = QuarkMediaMaintainer.hasPending(activity.applicationContext)
        val can = !disposed && !busy && a?.complete == true &&
            a.name == "Media" && !pending
        val movie = a?.let {
            try { QuarkMediaMaintainer.rootStep(it, MediaCollectionType.MOVIE) }
            catch (_: Exception) { null }
        }
        val shows = a?.let {
            try { QuarkMediaMaintainer.rootStep(it, MediaCollectionType.SERIES) }
            catch (_: Exception) { null }
        }
        createMovies.isEnabled = can && movie != null
        createSeries.isEnabled = can && shows != null
        val match = confirmed()
        searchMovie.isEnabled = !disposed && !busy && !lookupBusy &&
            selected != null && a?.complete == true
        manualToggle.isEnabled = !disposed && !busy && !lookupBusy && selected != null
        identityText.text = if (match == null)
            "未绑定 TMDB ID；片名／年份只用于搜索，不是云端修改授权。"
        else "已确认 TMDB #" + match.tmdbId + " · " + match.title +
            " (" + match.year + ")，原名：" + match.originalTitle
        val p = proposal()
        // Previous write may already exist in Quark while its GET verification is
        // pending. Never show an opaque bright-blue but disabled action.
        val pendingDescription = QuarkMediaMaintainer.pendingSummary(
            activity.applicationContext)
        val recoveryNeeded = pendingDescription != null
        execute.text = when {
            recoveryNeeded -> "上一步未决 · 点此只读核实"
            p?.operation == "mkdir_root" -> "确认创建 Movies 分类目录"
            p?.operation == "mkdir_work" -> "确认创建电影作品目录"
            p?.operation == "move" -> "确认移动当前视频文件"
            p?.operation == "rename" -> "确认重命名当前视频文件"
            else -> "确认单部电影下一步整理"
        }
        execute.isEnabled = !disposed && !busy &&
            (recoveryNeeded ||
                (can && !lookupBusy && match != null && p?.operation != null))
        execute.alpha = if (execute.isEnabled) 1f else 0.42f
        recover.isEnabled = !disposed && !busy && recoveryNeeded
        recover.alpha = if (recover.isEnabled) 1f else 0.42f
        createMovies.alpha = if (createMovies.isEnabled) 1f else 0.42f
        createSeries.alpha = if (createSeries.isEnabled) 1f else 0.42f
        pendingHint.visibility = if (recoveryNeeded) View.VISIBLE else View.GONE
        pendingHint.text = if (recoveryNeeded)
            "上一步云端操作尚未完成 App 核实：\n" + pendingDescription +
                "\n当前禁止继续创建、Move 或 Rename。点蓝色按钮或下方按钮执行 GET 只读核实；绝不重复提交。"
        else ""
        val rootInfo = if (a?.complete == true) {
            "Movies：" + (if (movie == null) "已存在或需要核实" else "待创建") +
            " · TV Shows：" + (if (shows == null) "已存在或需要核实" else "待创建")
        } else "请先完成 Media 只读扫描"
        summary.text = "行业标准目标：/Media/Movies、/Media/TV Shows\n" + rootInfo
        val companions = selected?.let { source -> a?.let {
            MediaCompanionInspector.inspect(it, source)
        } }
        planText.text = if (p == null) {
            "尚无有效整理计划：" + (proposalError()
                ?: "请选择一部 Media 电影，并明确填写英文片名和年份。")
        } else "当前步骤：" + (p.operation ?: "无需修改") +
            "\n来源：" + p.from + "\n目标：" + p.to +
            "\nTMDB #" + (match?.tmdbId ?: 0) + " · " + p.summary +
            "\n每次只执行当前一步，完成后必须重新扫描。"
        if (companions != null && companions.paths.isNotEmpty())
            planText.text = planText.text.toString() +
                "\n配套文件：" + companions.paths.take(6).joinToString("\n") +
                (if (companions.paths.size > 6) "\n（其余略）" else "")
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to agent
    }

    private fun confirmRoot(type: MediaCollectionType) {
        if (disposed || busy) return
        val a = media ?: return
        val p = try { QuarkMediaMaintainer.rootStep(a, type) }
            catch (_: Exception) { null } ?: return
        AlertDialog.Builder(activity)
            .setTitle("真实创建标准分类目录")
            .setMessage("目标：" + p.to +
                "\n\n仅创建这个目录；不会移动、改名或删除旧目录。" +
                "\n需要真实写入夸克网盘，操作前会重新完整读取 Media。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认创建") { _, _ -> startRoot(a, type) }.show()
    }

    /** Readable success/failure feedback at the action, not at a distant panel top. */
    private fun showOutcome(result: MediaMaintainResult) {
        writeFeedback.text = result.message
        writeFeedback.visibility = View.VISIBLE
        AlertDialog.Builder(activity)
            .setTitle(if (result.verified) "已通过云端只读核实"
                else if (QuarkMediaMaintainer.hasPending(activity.applicationContext))
                    "仍有未决操作，禁止重复执行"
                else "本次操作未完成")
            .setMessage(result.message)
            .setPositiveButton("确定", null)
            .show()
    }

    private fun startRoot(area: ScannedArea, type: MediaCollectionType) {
        if (disposed || busy) return
        onCloudMutation()
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实创建唯一标准分类目录并核实…"
        writeFeedback.text = "正在提交一次分类目录 Create Folder，之后只读核实。"
        writeFeedback.visibility = View.VISIBLE
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.executeRoot(
                activity.applicationContext, area, type, true, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                status.text = result.message
                updateCandidates()
                refresh()
                showOutcome(result)
            }
        }.start()
    }

    private fun confirmMovie() {
        if (disposed || busy) return
        val pending = QuarkMediaMaintainer.pendingSummary(activity.applicationContext)
        if (pending != null) {
            AlertDialog.Builder(activity)
                .setTitle("上一步仍待只读核实")
                .setMessage(pending +
                    "\n\n云端目标可能已经存在，但本机防重锁尚未核实完成。" +
                    "不能再次创建或提交下一项操作。只读核实不会写入云端。")
                .setNegativeButton("取消", null)
                .setPositiveButton("只读核实") { _, _ -> reconcile() }
                .show()
            return
        }
        val area = media
        val file = selected
        val match = confirmed()
        val p = proposal()
        if (area == null || !area.complete || file == null ||
            match == null || p?.operation == null || lookupBusy) {
            val reason = proposalError() ?: "Media 扫描、候选结果或操作状态已变化"
            writeFeedback.text = "暂不能执行：" + reason + "；请重新扫描并选择资源"
            writeFeedback.visibility = View.VISIBLE
            refresh()
            return
        }
        val title = identityTitle(match)
        val releaseYear = match.year
        val actionExplanation = when (p.operation) {
            "mkdir_root" -> "仅创建 Movies 分类目录；不移动、不更名原视频。"
            "mkdir_work" -> "仅创建该电影的标准作品文件夹；原视频和旧目录完全不动。"
            "move" -> "仅移动这一份原视频文件，不移动旧文件夹、不复制。"
            "rename" -> "仅重命名已移动的视频文件，不更改其他配套文件。"
            else -> "当前动作不明确，禁止继续。"
        }
        AlertDialog.Builder(activity)
            .setTitle("确认 Media 单步：" + p.operation)
            .setMessage("已人工确认 TMDB #" + match.tmdbId +
                "：\n片名 " + title + " (" + releaseYear + ")" +
                "\n来源：" + p.from + "\n目标：" + p.to +
                "\n本次操作：" + p.operation +
                "\n\n" + actionExplanation +
                "\n操作后需 GET 核实才能继续下一步，缓存的播放器链接可能需刷新。" +
                "\n禁止批量、复制、覆盖、删除和未确认的自动继续。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认当前一步") { _, _ ->
                startMovie(area, file, title, releaseYear)
            }.show()
    }

    private fun startMovie(area: ScannedArea, file: ScannedCloudItem,
                           title: String, releaseYear: Int) {
        if (disposed || busy) return
        onCloudMutation()
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实整理，提交单次写入并重新验证 FID…"
        writeFeedback.text = "单步真实整理正在核实中；请勿重复点击。"
        writeFeedback.visibility = View.VISIBLE
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.executeMovie(activity.applicationContext,
                area, file, title, releaseYear, true, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                englishName.setText("")
                year.setText("")
                status.text = result.message
                updateCandidates()
                refresh()
                showOutcome(result)
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy || !QuarkMediaMaintainer.hasPending(activity.applicationContext))
            return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "仅使用 GET 核实未决 Media 操作，不会再提交写入…"
        writeFeedback.text = "只读核实中：不会重复创建文件夹或提交 Move／Rename。"
        writeFeedback.visibility = View.VISIBLE
        val (cookie, agent) = session()
        Thread {
            val result = QuarkMediaMaintainer.reconcile(
                activity.applicationContext, cookie, agent)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                busy = false
                media = null
                selected = null
                status.text = result.message
                updateCandidates()
                refresh()
                showOutcome(result)
            }
        }.start()
    }
}
