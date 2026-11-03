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
    private val colors: RexMeeColors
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
    private val status = ui.caption("尚未扫描 Media；请在上方执行完整的只读审计。")
    private val summary = ui.caption("目标标准固定为 /Media/Movies 与 /Media/TV Shows。")
    private val selection = ui.caption("尚未选择要整理的 Media 文件。")
    private val planText = ui.caption("先选择 Media 视频，然后人工确认 TMDB 电影身份。")
    private val identityText = ui.caption("尚未绑定 TMDB；手动填写名称不能直接授权网盘改名。")
    private val searchMovie = ui.action("TMDB · 手动搜索") { searchIdentity() }
    private val manualToggle = ui.action("手动修正搜索关键词") {
        manualMode = !manualMode
        renderSearchMode()
    }
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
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
        view.addView(createMovies, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(createSeries, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        view.addView(status.apply { setPadding(0, dp(12), 0, dp(8)) })
        view.addView(ui.subheading("选择现有 Media 电影文件"))
        view.addView(filter, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(list)
        view.addView(more, LinearLayout.LayoutParams(-1, dp(44)))
        more.visibility = View.GONE
        view.addView(selection.apply { setPadding(0, dp(12), 0, dp(8)) })
        view.addView(manualToggle, LinearLayout.LayoutParams(-1, dp(44)))
        view.addView(englishName, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(year, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(searchMovie, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(identityText.apply { setPadding(0, dp(8), 0, dp(8)) })
        view.addView(planText.apply { setPadding(0, dp(12), 0, dp(10)) })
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
            val button = ui.action("选择：" + file.name) {
                if (disposed || busy || media?.entries?.contains(file) != true) return@action
                generation++ // previous TMDB dialog must never bind this different source
                lookupBusy = false
                selected = file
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
            list.addView(button, LinearLayout.LayoutParams(-1, dp(44)).apply {
                bottomMargin = dp(5)
            })
        }
        shown = end
        more.visibility = if (shown < files.size) View.VISIBLE else View.GONE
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
        val yearValue = year.text.toString().toIntOrNull()
        if (term.isBlank() || term.length > 180 || yearValue == null ||
            yearValue !in 1900..2099) {
            status.text = "请先填写 TMDB 搜索关键词和四位年份"
            return
        }
        if (!discoverySettings.configured()) {
            status.text = "请先在设置 → TMDB 配置 Read Access Token"
            return
        }
        val token = try { discoverySettings.token() } catch (_: Exception) {
            status.text = "TMDB Token 无法读取，请检查设置"
            return
        }
        val ticket = ++generation
        lookupBusy = true
        status.text = "正在只读搜索 TMDB 电影候选…"
        refresh()
        Thread {
            val result = try {
                Pair(TmdbMovieLookup.search(MovieIdentity(term, yearValue), token), null)
            } catch (e: DiscoveryException) {
                Pair(emptyList<DiscoveryTitle>(), e.type)
            } catch (_: Exception) {
                Pair(emptyList<DiscoveryTitle>(), DiscoveryFailure.NETWORK)
            }
            activity.runOnUiThread {
                if (disposed || generation != ticket || selected != file ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                lookupBusy = false
                refresh()
                if (result.second != null) {
                    status.text = when(result.second) {
                        DiscoveryFailure.AUTH -> "TMDB 凭证无效"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求受限"
                        else -> "TMDB 网络或结果异常；未确认任何身份"
                    }
                    return@runOnUiThread
                }
                if (result.first.isEmpty()) {
                    status.text = "无可靠 TMDB 电影候选；未绑定"
                    return@runOnUiThread
                }
                val candidates = result.first
                val labels = candidates.map { candidate ->
                    candidate.title + " (" + candidate.year + ") · TMDB #" + candidate.id +
                        (if (candidate.year != yearValue.toString()) " · 年份不同" else "")
                }.toTypedArray()
                AlertDialog.Builder(activity)
                    .setTitle("选择 TMDB 作品（不会自动绑定）")
                    .setItems(labels) { _, index ->
                        if (disposed || generation != ticket || selected != file) return@setItems
                        val movie = candidates[index]
                        AlertDialog.Builder(activity)
                            .setTitle("确认 TMDB #" + movie.id)
                            .setMessage("云端文件：" + file.path +
                                "\nTMDB 电影：" + movie.title + " (" + movie.year + ")" +
                                "\n原名：" + movie.originalTitle +
                                "\n\n只会绑定本机作品身份，不会执行云端 Rename 或 Move。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("确认绑定") { _, _ ->
                                if (disposed || generation != ticket || selected != file ||
                                    busy) return@setPositiveButton
                                status.text = try {
                                    movieBindings.save(file, movie)
                                    "TMDB #" + movie.id + " 绑定成功，可核对下方整理计划"
                                } catch (_: Exception) { "本机 TMDB 绑定保存失败" }
                                refresh()
                            }.show()
                    }
                    .setNegativeButton("取消", null).show()
            }
        }.start()
    }

    private fun refresh() {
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
        identityText.text = if (match == null)
            "未绑定 TMDB ID；片名／年份只用于搜索，不是云端修改授权。"
        else "已确认 TMDB #" + match.tmdbId + " · " + match.title +
            " (" + match.year + ")，原名：" + match.originalTitle
        val p = proposal()
        execute.isEnabled = can && !lookupBusy && match != null && p?.operation != null
        recover.isEnabled = !disposed && !busy && pending
        val rootInfo = if (a?.complete == true) {
            "Movies：" + (if (movie == null) "已存在／冲突（请查看审计）" else "待创建") +
            " · TV Shows：" + (if (shows == null) "已存在／冲突（请查看审计）" else "待创建")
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

    private fun startRoot(area: ScannedArea, type: MediaCollectionType) {
        if (disposed || busy) return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实创建唯一标准分类目录并核实…"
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
            }
        }.start()
    }

    private fun confirmMovie() {
        if (disposed || busy) return
        val area = media ?: return
        val file = selected ?: return
        val match = confirmed() ?: return
        val title = identityTitle(match)
        val releaseYear = match.year
        val p = proposal() ?: return
        if (p.operation == null) return
        AlertDialog.Builder(activity)
            .setTitle("确认 Media 真实单步整理")
            .setMessage("已人工确认 TMDB #" + match.tmdbId +
                "：\n片名 " + title + " (" + releaseYear + ")" +
                "\n来源：" + p.from + "\n目标：" + p.to +
                "\n本次操作：" + p.operation +
                "\n\n这会真实修改云端路径。已发布资源的本机路径记录将在 GET 核验后同步；" +
                "第三方播放器已缓存的链接可能需要刷新。" +
                "\n禁止批量、复制、覆盖、删除和未确认的自动继续。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认当前一步") { _, _ ->
                startMovie(area, file, title, releaseYear)
            }.show()
    }

    private fun startMovie(area: ScannedArea, file: ScannedCloudItem,
                           title: String, releaseYear: Int) {
        if (disposed || busy) return
        val ticket = ++generation
        busy = true
        refresh()
        status.text = "正在真实整理，提交单次写入并重新验证 FID…"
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
            }
        }.start()
    }
}
