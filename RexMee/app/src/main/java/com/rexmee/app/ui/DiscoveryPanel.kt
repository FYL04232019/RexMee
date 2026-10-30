package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.graphics.Bitmap
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.net.URI
import java.util.Locale

/**
 * The Discover destination displays Douban's own website, not copied posters or scraped
 * ratings. This is a normal visible, touch-enabled WebView in a dedicated page slot.
 * It is NOT placed inside RexMee's ScrollView or the invisible site automation WebView.
 */
internal class DiscoveryPanel(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val searchResource: (String) -> Unit
) {
    private val ui = SearchWidgets(activity, colors)
    private val homeUrl = "https://movie.douban.com/explore"
    private var currentUrl = homeUrl
    private var disposed = false
    private var site: WebView? = null
    private lateinit var error: TextView
    private lateinit var progress: ProgressBar
    private lateinit var back: android.widget.Button

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    /** Only official Douban HTTPS navigation; no intent:// or arbitrary off-domain jump. */
    private fun official(url: String): Boolean = try {
        val uri = URI(url)
        val host = uri.host?.lowercase(Locale.ROOT)
        uri.scheme.equals("https", true) && uri.port == -1 && uri.userInfo == null &&
            (host == "douban.com" || (host != null && host.endsWith(".douban.com")))
    } catch (_: Exception) { false }

    fun attach(host: FrameLayout) {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colors.background)
            setPadding(dp(12), dp(2), dp(12), 0)
        }
        host.addView(column, FrameLayout.LayoutParams(-1, -1))

        val header = ui.row()
        header.addView(ui.heading("发现 · 豆瓣"), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(ui.action("搜索资源") { searchResource("") },
            LinearLayout.LayoutParams(dp(100), dp(44)))
        column.addView(header, LinearLayout.LayoutParams(-1, -2))

        val actions = RexMeeActionRow(activity)
        back = ui.action("返回") { goBack() }
        actions.addView(back, LinearLayout.LayoutParams(dp(64), dp(40)))
        actions.addView(ui.action("刷新") { site?.reload() },
            LinearLayout.LayoutParams(dp(64), dp(40)))
        actions.addView(ui.action("片名搜索") { enterMovieName() },
            LinearLayout.LayoutParams(dp(88), dp(40)))
        actions.addView(ui.action("浏览器") { openExternal(currentUrl) },
            LinearLayout.LayoutParams(dp(78), dp(40)))
        val actionStrip = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        }
        column.addView(actionStrip, LinearLayout.LayoutParams(-1, dp(44)))

        val sections = RexMeeActionRow(activity)
        listOf(
            "选电影" to "https://movie.douban.com/explore",
            "排行榜" to "https://movie.douban.com/chart",
            "Top 250" to "https://movie.douban.com/top250"
        ).forEach { (label, url) ->
            sections.addView(ui.action(label) { navigate(url) },
                LinearLayout.LayoutParams(-2, dp(38)))
        }
        val strip = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(sections)
        }
        column.addView(strip, LinearLayout.LayoutParams(-1, dp(42)))

        error = ui.caption("").apply {
            visibility = View.GONE
            setPadding(dp(5), dp(3), dp(5), dp(7))
        }
        column.addView(error, LinearLayout.LayoutParams(-1, -2))
        progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        column.addView(progress, LinearLayout.LayoutParams(-1, dp(2)))
        val web = WebView(activity).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                safeBrowsingEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = false
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }
            // Cookies stay under the ordinary website's session, not a RexMee login API.
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        }
        site = web
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (!disposed) progress.progress = newProgress
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val url = request.url.toString()
                if (official(url)) return false
                AlertDialog.Builder(activity).setTitle("打开外部网站？")
                    .setMessage("此链接已离开豆瓣。仅在系统浏览器中打开，不会传递 RexMee 的网盘或资源站数据。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("浏览器打开") { _, _ -> openExternal(url) }
                    .show()
                return true
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (disposed) return
                if (official(url)) currentUrl = url
                error.visibility = View.GONE
                progress.visibility = View.VISIBLE
                back.isEnabled = view.canGoBack()
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (disposed) return
                if (official(url)) currentUrl = url
                progress.visibility = View.GONE
                back.isEnabled = view.canGoBack()
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                if (disposed || !request.isForMainFrame) return
                showFailure("豆瓣网页无法在应用内加载。可点「浏览器」继续使用官网。")
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (disposed || !request.isForMainFrame) return
                if (response.statusCode >= 400)
                    showFailure("豆瓣返回 HTTP ${response.statusCode}；若被网站限制，可点「浏览器」打开官网。")
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, failure: SslError) {
                handler.cancel()
                if (!disposed) showFailure("豆瓣网页证书验证失败，已停止加载。")
            }
        }
        column.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(ui.caption("内容来自豆瓣官网。长按复制影片名后点「片名搜索」，可进入 RexMee 资源站搜索。").apply {
            setPadding(0, dp(6), 0, dp(8))
        })
        back.isEnabled = false
        web.loadUrl(homeUrl)
    }

    private fun showFailure(message: String) {
        error.text = message
        error.visibility = View.VISIBLE
        progress.visibility = View.GONE
    }

    private fun navigate(url: String) {
        if (!disposed && official(url)) site?.loadUrl(url)
    }

    fun goBack(): Boolean {
        val view = site ?: return false
        if (disposed || !view.canGoBack()) return false
        view.goBack()
        return true
    }

    private fun openExternal(url: String) {
        val target = try {
            val uri = URI(url)
            if (uri.scheme.equals("https", true) && uri.host != null &&
                uri.userInfo == null && uri.port == -1) url else homeUrl
        } catch (_: Exception) { homeUrl }
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))
                .addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: Exception) {
            if (!disposed) showFailure("找不到可打开链接的系统浏览器。")
        }
    }

    /** User-triggered clipboard read; inspect/edit before using it as a search query. */
    private fun enterMovieName() {
        val copied = try {
            val board = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            board.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString()
                ?.lineSequence()?.firstOrNull()?.trim()?.take(120).orEmpty()
        } catch (_: Exception) { "" }
        val preset = copied.takeUnless { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()
        val input = EditText(activity).apply {
            isSingleLine = true
            hint = "粘贴或输入电影、电视剧名称"
            setText(preset)
            setSelection(text.length)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(activity).setTitle("按片名搜索资源")
            .setMessage("你可以在豆瓣网页长按并复制片名。确认片名后，仅搜索现有资源站。")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("搜索资源") { _, _ ->
                val name = input.text.toString().trim().replace(Regex("\\s+"), " ").take(120)
                if (name.isNotEmpty()) searchResource(name)
            }.show()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        site?.let { web ->
            web.stopLoading()
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.webChromeClient = null
            web.webViewClient = WebViewClient()
            web.destroy()
        }
        site = null
    }
}
