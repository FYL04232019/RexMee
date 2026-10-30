package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.storage.DiscoverySettingsStore
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** Three-column native TMDB poster wall. Source search is a separate explicit action. */
internal class DiscoveryPanel(private val activity: Activity,
    private val colors: RexMeeColors, private val store: DiscoverySettingsStore,
    private val searchResource: (String) -> Unit
) {
    private val ui = SearchWidgets(activity, colors)
    private val images = Executors.newFixedThreadPool(4)
    private var disposed = false
    private var ticket = 0
    private var loading = false
    private var page = 1
    private var maxPage = 1
    private var category = DiscoveryCategory.TRENDING
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var more: View
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
    private fun valid(id: Int) = !disposed && id == ticket &&
        !activity.isFinishing && !activity.isDestroyed
    fun dispose() { disposed = true; ticket++; images.shutdownNow() }

    fun attach(parent: LinearLayout) {
        val panel = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(panel)
        val head = ui.row()
        head.addView(ui.heading("发现"), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(ui.action("搜索资源") { searchResource("") },
            LinearLayout.LayoutParams(dp(100), dp(44)))
        panel.addView(head)
        panel.addView(ui.caption("影视发现 · 点击海报可搜索对应资源站资源").apply {
            setPadding(0, 0, 0, dp(9))
        })
        val strip = android.widget.HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
        val categories = ui.row()
        DiscoveryCategory.entries.forEach { c ->
            val chip = ui.chip(c.label, c == category).apply {
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (category != c) {
                        category = c
                        page = 1; maxPage = 1
                        ticket++; loading = false
                        results.removeAllViews()
                        for (i in 0 until categories.childCount) {
                            val v = categories.getChildAt(i) as TextView
                            val active = DiscoveryCategory.entries[i] == category
                            v.background = roundedFill(activity, if (active) colors.selected else colors.subtle, 8f)
                            v.setTextColor(if (active) colors.accent else colors.secondaryText)
                        }
                        fetch()
                    }
                }
            }
            categories.addView(chip, LinearLayout.LayoutParams(-2, dp(36)).apply { rightMargin = dp(8) })
        }
        strip.addView(categories)
        panel.addView(strip)
        status = ui.caption("")
        panel.addView(status, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(results)
        more = ui.action("加载更多") { fetch() }
        panel.addView(more, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        panel.addView(ui.caption("评分为 TMDB 评分，不是豆瓣评分。").apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        panel.addView(ui.caption("This product uses the TMDB API but is not endorsed or certified by TMDB."))
        panel.addView(ui.action("TMDB 数据源设置") { configure() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        if (store.configured()) fetch() else setup()
    }

    private fun setup() {
        status.text = "配置 TMDB 读取令牌即可加载真实热门影视数据。"
        results.removeAllViews()
        more.visibility = View.GONE
        val card = ui.panel()
        card.addView(ui.text("影视发现", 17f, true))
        card.addView(ui.caption("不使用虚构海报或榜单。未配置 TMDB 时仍可正常搜索资源站。")
            .apply { setPadding(0, dp(8), 0, dp(12)) })
        card.addView(ui.action("设置 TMDB 令牌", true) { configure() })
        results.addView(card)
    }

    private fun configure() {
        val input = EditText(activity).apply {
            hint = if (store.configured()) "留空保留现有令牌" else "TMDB API Read Access Token"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(ui.caption("在 themoviedb.org 账户设置的 API 页面取得 API Read Access Token；令牌仅加密保存在本机，只发送给 api.themoviedb.org。"))
            addView(input)
        }
        val dialog = AlertDialog.Builder(activity).setTitle("影视发现 · TMDB 配置")
            .setView(box).setNegativeButton("取消", null)
            .setNeutralButton("清除令牌", null)
            .setPositiveButton("保存并加载", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val entered = input.text.toString().trim()
                    if (entered.isNotEmpty()) store.save(entered)
                    if (!store.configured()) { input.error = "请填写读取令牌"; return@setOnClickListener }
                    dialog.dismiss()
                    ticket++; loading = false; page = 1; maxPage = 1
                    results.removeAllViews(); fetch()
                } catch (_: Exception) { input.error = "令牌无法保存" }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                store.clear()
                dialog.dismiss()
                ticket++; loading = false; page = 1; maxPage = 1; setup()
            }
        }
        dialog.show()
    }

    private fun fetch() {
        if (disposed || loading || !store.configured() || page > maxPage || page > 20) return
        val token = try { store.token() } catch (_: Exception) { setup(); return }
        val p = page; val c = category; val id = ++ticket
        loading = true
        status.text = "正在加载 ${c.label}…"
        more.visibility = View.GONE
        Thread {
            try {
                val response = DiscoveryCatalog.load(c, p, token)
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    maxPage = response.totalPages; page = p + 1
                    append(response.titles, id)
                    status.text = if (response.titles.isEmpty() && p == 1) "当前没有可展示的影视"
                        else "${c.label} · TMDB · 第 $p 页"
                    more.visibility = if (page <= maxPage) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!valid(id)) return@runOnUiThread
                    loading = false
                    status.text = when ((e as? DiscoveryException)?.type) {
                        DiscoveryFailure.AUTH -> "TMDB 令牌无效或未授权"
                        DiscoveryFailure.RATE_LIMIT -> "TMDB 请求过于频繁，请稍后再试"
                        DiscoveryFailure.UNEXPECTED -> "TMDB 数据格式不支持"
                        else -> "影视数据加载失败，请检查网络后重试"
                    }
                    more.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    private fun append(items: List<DiscoveryTitle>, id: Int) {
        val width = ((activity.resources.displayMetrics.widthPixels - dp(80)) / 3).coerceAtLeast(dp(70))
        items.chunked(3).forEach { titles ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0..2) {
                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(2), dp(4), dp(2), dp(10))
                }
                if (i < titles.size) {
                    val movie = titles[i]
                    val poster = ImageView(activity).apply {
                        setImageResource(com.rexmee.app.R.drawable.ms_image)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = roundedFill(activity, colors.subtle, 8f)
                    }
                    col.addView(poster, LinearLayout.LayoutParams(-1, (width * 1.5f).toInt()))
                    col.addView(ui.text(movie.title, 12f, true).apply {
                        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(5), 0, 0)
                    })
                    val label = movie.rating?.let { String.format(Locale.US, "TMDB %.1f", it) } ?: "暂无评分"
                    col.addView(ui.caption((if (movie.year.isNotBlank()) movie.year + " · " else "") + label))
                    col.isClickable = true; col.isFocusable = true
                    col.setOnClickListener { detail(movie) }
                    loadPoster(movie.posterPath, poster, id)
                }
                row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i > 0) leftMargin = dp(8)
                })
            }
            results.addView(row)
        }
    }

    private fun detail(movie: DiscoveryTitle) {
        val text = buildString {
            append(if (movie.mediaType == "tv") "剧集" else "电影")
            if (movie.year.isNotBlank()) append(" · ").append(movie.year)
            movie.rating?.let { append(" · TMDB ").append(String.format(Locale.US, "%.1f", it)) }
            if (movie.originalTitle.isNotBlank() && movie.originalTitle != movie.title)
                append("\n原名：").append(movie.originalTitle)
            if (movie.overview.isNotBlank()) append("\n\n").append(movie.overview)
        }
        AlertDialog.Builder(activity).setTitle(movie.title).setMessage(text)
            .setNegativeButton("关闭", null)
            .setPositiveButton("搜索资源") { _, _ -> searchResource(movie.title) }.show()
    }

    private fun loadPoster(path: String?, target: ImageView, id: Int) {
        val url = DiscoveryCatalog.posterUrl(path) ?: return
        images.execute {
            var conn: HttpsURLConnection? = null
            try {
                conn = (url.openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"; instanceFollowRedirects = false
                    connectTimeout = 9000; readTimeout = 9000; useCaches = false
                }
                if (conn.responseCode != 200) return@execute
                val bitmap = conn.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    val out = ByteArrayOutputStream()
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (out.size() + n > 2 * 1024 * 1024) return@execute
                        out.write(buffer, 0, n)
                    }
                    val data = out.toByteArray()
                    BitmapFactory.decodeByteArray(data, 0, data.size)
                }
                if (bitmap != null) activity.runOnUiThread {
                    if (valid(id)) target.setImageBitmap(bitmap)
                }
            } catch (_: Exception) {} finally { conn?.disconnect() }
        }
    }
}
