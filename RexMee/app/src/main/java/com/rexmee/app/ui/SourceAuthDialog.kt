package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.net.URI

/**
 * One user-initiated authentication step, displayed inside a native dialog.
 * The site owns its own credentials, forms, CSRF and CAPTCHA. RexMee never
 * reads or submits credentials and never invents an authentication status.
 */
internal class SourceAuthDialog(private val activity: Activity) {
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    fun show(name: String, sourceUrl: String, loginUrl: String? = null, onContinue: (() -> Unit)? = null) {
        val origin = try { URI(sourceUrl) } catch (_: Exception) { null }
        val host = origin?.host
        if (origin == null || origin.scheme != "https" || host.isNullOrEmpty() ||
            !host.contains('.') || origin.port != -1 || origin.userInfo != null) {
            AlertDialog.Builder(activity).setMessage("来源地址无效，不能启动站点认证")
                .setPositiveButton("知道了", null).show()
            return
        }
        fun permitted(url: String): Boolean = try {
            val target = URI(url)
            target.scheme == "https" && target.host.equals(host, true) &&
                target.port == -1 && target.userInfo == null
        } catch (_: Exception) { false }
        val target = loginUrl?.takeIf(::permitted) ?: "https://$host/"
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }
        val hint = TextView(activity).apply {
            text = "请在下面完成网站自己的登录或验证码步骤。完成后点击「完成并重试」。"
            textSize = 13f
            setPadding(0, 0, 0, dp(8))
        }
        container.addView(hint, LinearLayout.LayoutParams(-1, -2))
        val site = WebView(activity).apply {
            // AlertDialog's content is a WebView, not an Android EditText.
            // Explicit focus is required so HTML inputs can create an InputConnection.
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
            }
        }
        site.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                view.requestFocusFromTouch()
            }
            false // Preserve the website's own click, field focus and typing events.
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(site, false)
        container.addView(site, LinearLayout.LayoutParams(-1, dp(410)))
        val dialog = AlertDialog.Builder(activity)
            .setTitle("$name · 登录 / 授权")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("完成并重试") { _, _ ->
                CookieManager.getInstance().flush()
                if (!activity.isFinishing && !activity.isDestroyed) onContinue?.invoke()
            }
            .create()
        site.webChromeClient = WebChromeClient()
        site.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val url = request.url.toString()
                if (permitted(url)) return false
                hint.text = "网站要求跳转到另一域名认证；当前来源尚未接入该跨站认证流程。"
                return true
            }
            override fun onPageFinished(view: WebView, url: String) {
                CookieManager.getInstance().flush()
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest,
                error: WebResourceError) {
                if (request.isForMainFrame) hint.text = "认证页面加载失败，请检查网络。"
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                hint.text = "网站 HTTPS 证书异常，已阻止认证。"
            }
        }
        site.setDownloadListener { _, _, _, _, _ ->
            hint.text = "认证对话框不提供文件下载。"
        }
        dialog.setOnDismissListener {
            CookieManager.getInstance().flush()
            site.stopLoading()
            container.removeView(site)
            site.destroy()
        }
        dialog.show()
        // Android may classify a WebView-only AlertDialog as a non-text-input
        // window and set FLAG_ALT_FOCUSABLE_IM, which blocks the soft keyboard.
        // Clear it AFTER show(), when AlertDialog has applied its window flags.
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            )
        }
        site.loadUrl(target)
    }
}
