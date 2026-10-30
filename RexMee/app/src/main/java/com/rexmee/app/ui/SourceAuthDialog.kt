package com.rexmee.app.ui

import android.app.Activity
import android.app.Dialog
import com.rexmee.app.core.DriveWebLoginPolicy
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import android.content.DialogInterface
import android.net.http.SslError
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.net.URI

/**
 * An explicitly opened native Android dialog which hosts the website itself.
 * No DOM rewriting, fake account form, cookie extraction, or background auth probe.
 * The live site controls login, CAPTCHA, and the page's mobile UI.
 */
internal class SourceAuthDialog(private val activity: Activity) {
    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    fun show(
        name: String,
        sourceUrl: String,
        loginUrl: String? = null,
        onContinue: (() -> Unit)? = null,
        quarkDesktopOnly: Boolean = false
    ) {
        val origin = try { URI(sourceUrl) } catch (_: Exception) { null }
        val host = origin?.host?.lowercase()
        if (origin == null || !origin.scheme.equals("https", true) ||
            host.isNullOrBlank() || !host.contains('.') ||
            origin.port != -1 || origin.userInfo != null) {
            android.app.AlertDialog.Builder(activity)
                .setMessage("来源 HTTPS 地址无效，不能启动站点认证")
                .setPositiveButton("知道了", null).show()
            return
        }

        // Permit only the registered host and its canonical www/non-www form.
        // Arbitrary subdomains, external SSO and non-HTTPS navigation stay blocked.
        val canonicalHost = host.removePrefix("www.")
        fun permitted(url: String): Boolean = try {
            val uri = URI(url)
            val targetHost = uri.host?.lowercase()
            (!quarkDesktopOnly || !DriveWebLoginPolicy.isBlockedQuarkMobileUrl(url)) &&
            uri.scheme.equals("https", true) && uri.port == -1 &&
                uri.userInfo == null && targetHost != null &&
                (targetHost == canonicalHost || targetHost == "www.$canonicalHost")
        } catch (_: Exception) { false }

        val target = loginUrl?.takeIf(::permitted)
            ?: sourceUrl.takeIf(::permitted) ?: "https://$host/"
        val desktopUa = if (quarkDesktopOnly)
            DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        else null
        if (quarkDesktopOnly && desktopUa == null) {
            android.app.AlertDialog.Builder(activity)
                .setMessage("当前 WebView 不支持电脑版浏览器标识，已阻止打开夸克，不会自动切换手机版。")
                .setPositiveButton("知道了", null).show()
            return
        }
        var closed = false

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(false)

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(6))
        }

        val title = TextView(activity).apply {
            text = "$name · 官方网页"
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        content.addView(title, LinearLayout.LayoutParams(-1, dp(35)))

        val tools = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        fun navButton(iconRes: Int, description: String): ImageButton = ImageButton(activity).apply {
            // The actual graphic is an official Google Material Symbols Outlined vector.
            setImageResource(iconRes)
            setColorFilter(android.graphics.Color.DKGRAY)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            background = null
            contentDescription = description
            setPadding(dp(9), dp(9), dp(9), dp(9))
        }
        val back = navButton(com.rexmee.app.R.drawable.ms_arrow_back, "返回上一网页")
        val forward = navButton(com.rexmee.app.R.drawable.ms_arrow_forward, "前往下一网页")
        val reload = navButton(com.rexmee.app.R.drawable.ms_refresh, "刷新官方网站")
        val address = TextView(activity).apply {
            text = host
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(7), 0, 0, 0)
        }
        for (button in listOf(back, forward, reload)) {
            tools.addView(button, LinearLayout.LayoutParams(dp(43), dp(40)))
        }
        tools.addView(address, LinearLayout.LayoutParams(0, dp(40), 1f))
        content.addView(tools, LinearLayout.LayoutParams(-1, dp(42)))

        val progress = ProgressBar(
            activity, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            isIndeterminate = false
        }
        content.addView(progress, LinearLayout.LayoutParams(-1, dp(2)))

        val problem = TextView(activity).apply {
            textSize = 12f
            visibility = View.GONE
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        content.addView(problem, LinearLayout.LayoutParams(-1, -2))
        fun showProblem(message: String) {
            if (closed) return
            problem.text = message
            problem.visibility = View.VISIBLE
        }
        fun clearProblem() {
            if (!closed) problem.visibility = View.GONE
        }

        val site = WebView(activity).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                javaScriptCanOpenWindowsAutomatically = false
                // A user-initiated target=_blank link navigates this same WebView.
                // No hidden popup that bypasses host restrictions.
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                safeBrowsingEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = quarkDesktopOnly
                if (quarkDesktopOnly && desktopUa != null) userAgentString = desktopUa
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = 100
                // Non-Quark sources retain their normal mobile user-agent.
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(site, false)
        // WebView fills remaining dialog height; no fixed 410dp browsing window.
        content.addView(site, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
        }
        val cancel = Button(activity).apply {
            text = "取消"
            isAllCaps = false
        }
        val done = Button(activity).apply {
            text = if (onContinue == null) "完成" else "完成并重试"
            isAllCaps = false
        }
        footer.addView(cancel, LinearLayout.LayoutParams(-2, dp(52)))
        footer.addView(done, LinearLayout.LayoutParams(-2, dp(52)))
        content.addView(footer, LinearLayout.LayoutParams(-1, dp(58)))

        dialog.setContentView(content)
        fun updateControls() {
            if (closed) return
            back.isEnabled = site.canGoBack()
            forward.isEnabled = site.canGoForward()
            val current = site.url?.let { try { URI(it).host } catch (_: Exception) { null } }
            address.text = current ?: host
        }

        back.setOnClickListener { if (site.canGoBack()) site.goBack() }
        forward.setOnClickListener { if (site.canGoForward()) site.goForward() }
        reload.setOnClickListener { if (!closed) site.reload() }
        cancel.setOnClickListener { dialog.dismiss() }
        done.setOnClickListener {
            CookieManager.getInstance().flush()
            dialog.dismiss()
            // User-requested retry is not evidence that the login succeeded.
            if (!activity.isFinishing && !activity.isDestroyed) onContinue?.invoke()
        }
        dialog.setOnKeyListener(DialogInterface.OnKeyListener { _, code, event ->
            if (code == KeyEvent.KEYCODE_BACK && site.canGoBack()) {
                if (event.action == KeyEvent.ACTION_UP) site.goBack()
                true
            } else false
        })

        site.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (closed) return
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }
        }
        site.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView, request: WebResourceRequest
            ): Boolean {
                if (!request.isForMainFrame) return false
                val next = request.url.toString()
                if (permitted(next)) return false
                showProblem(if (quarkDesktopOnly && DriveWebLoginPolicy.isBlockedQuarkMobileUrl(next))
                    "已拦截夸克移动版网页或推广跳转。仅允许电脑版。"
                    else "网站请求跳转至其他域名或非 HTTPS 页面。此站点尚未接入跨站认证。")
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (quarkDesktopOnly && DriveWebLoginPolicy.isBlockedQuarkMobileUrl(request.url.toString()))
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                return super.shouldInterceptRequest(view, request)
            }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (closed) return
                if (!permitted(url)) {
                    view.stopLoading()
                    showProblem(if (quarkDesktopOnly && DriveWebLoginPolicy.isBlockedQuarkMobileUrl(url))
                        "已阻止夸克移动版网页。仅允许电脑版。"
                        else "已阻止非本站的网页跳转。")
                    return
                }
                clearProblem()
                updateControls()
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (closed) return
                if (quarkDesktopOnly && !permitted(url)) {
                    view.stopLoading()
                    showProblem("已阻止夸克移动版或非本站网页。仅使用电脑版。")
                    return
                }
                CookieManager.getInstance().flush()
                updateControls()
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                updateControls()
            }
            override fun onReceivedError(
                view: WebView, request: WebResourceRequest, error: WebResourceError
            ) {
                if (!closed && request.isForMainFrame)
                    showProblem("官网网页加载失败，请检查网络或刷新。")
            }
            override fun onReceivedSslError(
                view: WebView, handler: SslErrorHandler, error: SslError
            ) {
                handler.cancel()
                showProblem("官网 HTTPS 证书验证失败，已阻止加载。")
            }
        }
        site.setDownloadListener { _, _, _, _, _ ->
            showProblem("登录弹窗不支持文件下载；此操作不会保存文件。")
        }
        dialog.setOnDismissListener {
            closed = true
            CookieManager.getInstance().flush()
            site.stopLoading()
            content.removeView(site)
            site.destroy()
        }

        dialog.show()
        val dm = activity.resources.displayMetrics
        // Android IME shrinks this dialog and, via weight=1, the WebView
        // viewport. No JS viewport overrides or focus-changing resize handlers.
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            )
            setLayout(
                (dm.widthPixels - dp(16)).coerceAtMost(dp(720)),
                (dm.heightPixels * 0.90f).toInt()
            )
        }
        // Focus the WebView once on the newly shown dialog, not on every tap.
        // Per-touch requestFocusFromTouch() can reset document scroll and
        // interfere with DOM hit testing on scrollable mobile pages.
        site.requestFocus()
        updateControls()
        site.loadUrl(target)
    }
}
