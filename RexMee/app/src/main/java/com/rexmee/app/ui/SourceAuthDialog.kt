package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.SiteShareUrlDecoder
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import android.content.DialogInterface
import android.net.http.SslError
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.LinearLayout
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
        drive: DrivePluginSpec? = null,
        resolveShare: ((pageUrl: String, linkUrl: String) -> SiteShareUrlDecoder.Resolved?)? = null
    ) {
        val web = drive?.webSession
        val quarkDesktopOnly = drive != null
        fun current() = drive == null || (web != null && drive == QuarkDriveBrowser.currentSpec())
        if (drive != null && (!current() || web?.loginUrl != sourceUrl ||
                loginUrl != null || onContinue != null || resolveShare != null)) {
            RexMeeAlertBuilder(activity).setMessage(QuarkDriveBrowser.PLUGIN_REQUIRED).show()
            return
        }
        val origin = try { URI(sourceUrl) } catch (_: Exception) { null }
        val host = origin?.host?.lowercase()
        if (origin == null || !origin.scheme.equals("https", true) ||
            host.isNullOrBlank() || !host.contains('.') ||
            origin.port != -1 || origin.userInfo != null) {
            RexMeeAlertBuilder(activity)
                .setMessage("来源 HTTPS 地址无效，不能启动站点认证")
                .show()
            return
        }

        // Permit only the registered host and its canonical www/non-www form.
        // Arbitrary subdomains, external SSO and non-HTTPS navigation stay blocked.
        val canonicalHost = host.removePrefix("www.")
        fun permitted(url: String): Boolean = try {
            val uri = URI(url)
            val targetHost = uri.host?.lowercase()
            current() && (web == null || web.permits(url)) &&
            uri.scheme.equals("https", true) && uri.port == -1 &&
                uri.userInfo == null && targetHost != null &&
                (targetHost == canonicalHost || targetHost == "www.$canonicalHost")
        } catch (_: Exception) { false }

        val target = if (quarkDesktopOnly) sourceUrl else loginUrl?.takeIf(::permitted)
            ?: sourceUrl.takeIf(::permitted) ?: "https://$host/"
        val desktopUa = if (quarkDesktopOnly)
            web?.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))?.takeIf { web.accepts(it) }
        else null
        if (quarkDesktopOnly && desktopUa == null) {
            RexMeeAlertBuilder(activity)
                .setMessage("当前 WebView 不支持电脑版浏览器标识，已阻止打开夸克，不会自动切换手机版。")
                .show()
            return
        }
        var closed = false
        val shareBrowser = if (resolveShare != null) ShareBrowserTab(activity) else null

        val dialog = RexMeeDialogs.bottomDialog(activity)

        val colors = RexMeeDialogs.palette(activity)
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(6))
        }

        val title = RexMeeTextView(activity).apply {
            text = "$name · 官方网页"
            textSize = 18f
            setTextColor(colors.text)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        content.addView(title, LinearLayout.LayoutParams(-1, dp(35)))

        val tools = RexMeeActionRow(activity).apply { background = colors.panel(activity,Diffusion.Panel.BROWSER,0f) }
        fun navButton(iconRes: Int, description: String): ImageButton = ImageButton(activity).apply {
            // The actual graphic is an official Google Material Symbols Outlined vector.
            setImageResource(iconRes)
            setColorFilter(colors.text)
            SurfaceInk.register(this,iconRes)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            background = null
            contentDescription = description
            // Preserve the 22dp vector viewport inside the independent 48dp target.
            setPadding(dp(13), dp(13), dp(13), dp(13))
        }
        val back = navButton(com.rexmee.app.R.drawable.ms_arrow_back, "返回上一网页")
        val forward = navButton(com.rexmee.app.R.drawable.ms_arrow_forward, "前往下一网页")
        val reload = navButton(com.rexmee.app.R.drawable.ms_refresh, "刷新官方网站")
        val address = RexMeeTextView(activity).apply {
            text = host
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(CardGeometry.px(activity,CardGeometry.INSET_DP), 0, 0, 0)
        }
        tools.addView(address, LinearLayout.LayoutParams(0, dp(48), 1f))
        for (button in listOf(back, forward, reload)) {
            tools.addView(button, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        content.addView(tools, LinearLayout.LayoutParams(-1, -2))

        val progress = roundedProgress(activity,progressInk(colors.accent,colors.outline),colors.outline).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            isIndeterminate = false
        }
        content.addView(progress, LinearLayout.LayoutParams(-1, dp(4)))

        val problem = RexMeeTextView(activity).apply {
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

        if (onContinue != null) {
            val retry = flatActionButton(activity, "完成并重试", colors, ActionRole.PRIMARY) {
                CookieManager.getInstance().flush()
                dialog.dismiss()
                // Explicitly retry the original operation without assuming login succeeded.
                if (!activity.isFinishing && !activity.isDestroyed) onContinue()
            }
            val footer = flowActions(colors, retry to ActionRole.PRIMARY)
            content.addView(footer, LinearLayout.LayoutParams(-1, -2))
        }

        fun updateControls() {
            if (closed) return
            back.isEnabled = site.canGoBack()
            forward.isEnabled = site.canGoForward()
            val current = site.url?.let { try { URI(it).host } catch (_: Exception) { null } }
            address.text = current ?: host
        }

        back.setOnClickListener { if (current() && site.canGoBack()) site.goBack() }
        forward.setOnClickListener { if (current() && site.canGoForward()) site.goForward() }
        reload.setOnClickListener { if (!closed && current()) site.reload() }
        dialog.setOnKeyListener(DialogInterface.OnKeyListener { _, code, event ->
            if (code == KeyEvent.KEYCODE_BACK && current() && site.canGoBack()) {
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
                if (closed) return true
                val next = request.url.toString()
                if (shareBrowser != null && request.hasGesture() && !request.isRedirect &&
                    request.method == "GET" && permitted(next)) {
                    val share = view.url?.let { resolveShare?.invoke(it, next) }
                    if (share != null) {
                        if (shareBrowser.open(share)) clearProblem()
                        else showProblem("没有可用的浏览器打开分享链接。")
                        return true
                    }
                }
                if (permitted(next)) return false
                showProblem(if (web?.isBlockedMobileUrl(next) == true)
                    "已拦截夸克移动版网页或推广跳转。仅允许电脑版。"
                    else "此链接无法在应用内打开。")
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (quarkDesktopOnly && (!current() || web?.isBlockedMobileUrl(request.url.toString()) != false ||
                        (request.isForMainFrame && !permitted(request.url.toString()))))
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                return super.shouldInterceptRequest(view, request)
            }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (closed) return
                if (!permitted(url)) {
                    view.stopLoading()
                    showProblem(if (web?.isBlockedMobileUrl(url) == true)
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
            shareBrowser?.close()
            CookieManager.getInstance().flush()
            site.stopLoading()
            content.removeView(site)
            site.destroy()
        }

        // The sheet adjusts the WebView viewport around the keyboard.
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            )
        }
        RexMeeDialogs.showBottomForm(activity, dialog, content)
        // Focus the WebView once on the newly shown dialog, not on every tap.
        // Per-touch requestFocusFromTouch() can reset document scroll and
        // interfere with DOM hit testing on scrollable mobile pages.
        site.requestFocus()
        updateControls()
        if (quarkDesktopOnly && !permitted(target)) showProblem(QuarkDriveBrowser.PLUGIN_REQUIRED)
        else site.loadUrl(target)
    }
}
