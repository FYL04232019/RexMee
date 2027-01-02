package com.rexmee.app.ui

import com.rexmee.app.core.ExecutionStage
import android.app.Activity
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.BitmapFactory
import android.util.Base64
import android.graphics.Typeface
import android.content.res.Configuration
import android.widget.CheckBox
import android.widget.RadioButton
import android.widget.FrameLayout
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.net.http.SslError
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import com.rexmee.app.core.SearchPresentation
import com.rexmee.app.core.SharePayloadValidator
import com.rexmee.app.core.SitePluginCapability
import com.rexmee.app.core.SitePluginRuntime
import com.rexmee.app.core.SitePluginAction
import com.rexmee.app.core.SitePluginFailure
import com.rexmee.app.core.SitePluginTicket
import com.rexmee.app.core.SitePluginSpec
import com.rexmee.app.core.SiteReplyRules
import com.rexmee.app.core.SiteReadRules
import com.rexmee.app.core.SiteTabbedShares
import com.rexmee.app.core.SiteShareUrlDecoder
import com.rexmee.app.storage.SitePluginStore
import com.rexmee.app.storage.DrivePluginStore
import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.ExtensionInstallOrigin
import com.rexmee.app.storage.UnifiedPluginManager
import com.rexmee.app.storage.UnifiedInstallPreview
import com.rexmee.app.storage.PluginVersionPolicy
import com.rexmee.app.core.plugins.TrustedPluginCatalog
import com.rexmee.app.core.plugins.TrustedCatalogEntry
import com.rexmee.app.core.plugins.TrustedCatalogInstaller
import com.rexmee.app.core.plugins.CatalogVersionState
import com.rexmee.app.core.plugins.TrustedCatalogProposal
import com.rexmee.app.core.plugins.TrustedCatalogAcquisition
import com.rexmee.app.core.plugins.TrustedCatalogPackageSource
import com.rexmee.app.core.plugins.TrustedOnlinePluginFeed
import com.rexmee.app.core.plugins.VerifiedOnlinePluginFeed
import com.rexmee.app.core.plugins.VerifiedOnlineCatalogCache
import com.rexmee.app.core.plugins.VerifiedOnlineCatalogInstaller
import com.rexmee.app.core.plugins.CatalogTransportUnavailable
import com.rexmee.app.core.plugins.PluginFamily
import com.rexmee.app.core.plugins.HostCapabilityDispatcher
import com.rexmee.app.core.plugins.HostProviderPreferences
import com.rexmee.app.core.plugins.HostProviderPreferenceBackend
import com.rexmee.app.core.plugins.HostProviderSelectionStatus
import com.rexmee.app.core.plugins.MediaFilenameCapabilities
import com.rexmee.app.core.extensions.OrganizeConflictRules
import com.rexmee.app.core.plugins.HostDispatchError
import com.rexmee.app.core.plugins.HostDispatchException
import com.rexmee.app.core.plugins.HostCapabilityRequest
import com.rexmee.app.core.plugins.HostCapabilityInput
import com.rexmee.app.core.plugins.HostCapabilityOutput
import com.rexmee.app.core.plugins.HostPermission
import com.rexmee.app.core.plugins.UnifiedPluginCapability
import com.rexmee.app.core.plugins.LegacyPluginCapabilities
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.QuarkCloudSearch
import com.rexmee.app.core.QuarkTransferProvider
import com.rexmee.app.core.DriveSessionStage
import com.rexmee.app.core.DriveHomeIndex
import com.rexmee.app.core.DriveHomeItem
import com.rexmee.app.core.DriveBookmark
import com.rexmee.app.core.SourceHomeIndex
import com.rexmee.app.core.SourceHomeItem
import com.rexmee.app.core.SourceBookmark
import com.rexmee.app.core.ResourceHit
import com.rexmee.app.core.ResourceKind
import com.rexmee.app.ai.AiProviderClient
import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiProfile
import com.rexmee.app.core.AiMessage
import com.rexmee.app.core.AiPolicy
import com.rexmee.app.core.AccountKind
import com.rexmee.app.core.AuthMode
import com.rexmee.app.core.WebUrlPolicy
import com.rexmee.app.storage.AccountRecord
import com.rexmee.app.storage.AccountStore
import com.rexmee.app.storage.AiSettingsStore
import com.rexmee.app.storage.NavigationPreferences
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.core.RexMeeDiagnostics
import com.rexmee.app.core.RexMeeDestinations
import com.rexmee.app.core.NavigationConfig
import com.rexmee.app.core.NavigationPolicy
import com.rexmee.app.core.RexMeeThemeMode

/** Native-first source and drive management. Site plugins may use an offscreen read-only HTML adapter. */
class MainActivity : Activity() {
    private lateinit var store: AccountStore
    private lateinit var sitePluginStore: SitePluginStore
    private lateinit var sitePluginRuntime: SitePluginRuntime
    private lateinit var drivePluginStore: DrivePluginStore
    private lateinit var extensionPackageStore: ExtensionPackageStore
    private lateinit var capabilityDispatcher: HostCapabilityDispatcher
    private lateinit var providerPreferences: HostProviderPreferences
    private var siteSelectionNeedsReview = false
    private fun pluginManager() = UnifiedPluginManager(sitePluginStore, drivePluginStore, extensionPackageStore)
    private fun readPluginRules(id: String = activeSearchPluginId) = sitePluginStore.readRules(id)
    private fun replyPluginRules(id: String = activeSearchPluginId) = sitePluginStore.replyRules(id)
    private fun activePluginName(): String = sitePluginStore.registry().find(activeSearchPluginId)?.name ?: "来源"
    private fun activePluginBase(): String = sitePluginStore.registry().find(activeSearchPluginId)?.baseUrl.orEmpty()
    private var activeSearchPluginId = ""
    // An older release may still own an outstanding Android document-picker request.
    private val legacyPluginImportRequestCodes = setOf(3501, 3502, 3504)
    private val unifiedPluginImportRequestCode = 3505
    private var catalogDownloadInProgress = false
    private var catalogRemoteUnavailableThisSession = false
    private var onlineCatalogRefreshBusy = false
    private var verifiedOnlineCatalog: VerifiedOnlinePluginFeed? = null
    private var catalogScreenActive = false
    private val catalogRowRefresh = mutableListOf<(com.rexmee.app.core.plugins.UnifiedPluginRegistry) -> Unit>()
    private val diagnosticExportRequestCode = 3503
    private var versionTapCount = 0
    private var lastVersionTapAt = 0L
    private lateinit var pageBackdrop: PageBackdrop
    private lateinit var home: LinearLayout
    private lateinit var browser: LinearLayout
    private val chrome by lazy { ChromeMetrics(this) }
    private lateinit var tabs: RexMeeShadowHost
    private lateinit var content: LinearLayout
    private lateinit var toolbarLeading: FrameLayout
    private lateinit var toolbarTitle: TextView
    private lateinit var toolbarActions: LinearLayout
    private lateinit var organizeSelectionDock: LinearLayout
    private lateinit var organizeSelectionActionRow: LinearLayout
    private var organizeSelectionShown = false
    private var webView: WebView? = null
    private var activeTab: Int = 0
    private var activeDriveDetail: DriveHomeItem? = null
    private var quarkWebReadGeneration = 0
    private var quarkWebReadBusy = false
    private var activeQuarkBrowser: QuarkNativeBrowserPanel? = null
    private var activeQuarkVerificationStatus: TextView? = null

    private var activeOrganizeWorkbench: OrganizeWorkbenchPanel? = null

    /** One workbench owns the active cloud scan and its guarded operation panels. */
    private fun organizeRunning(): Boolean = activeOrganizeWorkbench?.isRunning() == true

    private var showingSourcePluginManagement = false
    private var mainMenu: android.app.Dialog? = null
    private val menuVisible get() = mainMenu?.isShowing == true
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    private lateinit var aiSettings: AiSettingsStore
    private lateinit var chatDock: LinearLayout
    private lateinit var homeScroll: ScrollView
    private lateinit var scrollStartSpacer: View
    private lateinit var scrollEndSpacer: View
    private lateinit var loadingOverlay: FrameLayout
    private lateinit var floatingSearch: RexMeeFloatingSearch
    private lateinit var searchBackdropLayer: FrameLayout
    private lateinit var searchTouchBlocker: View
    private var searchBlurAnimator: ValueAnimator? = null
    private var searchBlurRadiusDp = 0f
    private val busyOwners = mutableSetOf<Any>()
    private var siteBrowserBusySink: ((Boolean) -> Unit)? = null
    private var siteDetailBusySink: ((Boolean) -> Unit)? = null
    private var quarkVerifyBusySink: ((Boolean) -> Unit)? = null

    private fun endSiteBrowserBusy() {
        siteBrowserBusySink?.invoke(false)
        siteBrowserBusySink = null
    }
    private fun endSiteDetailBusy() {
        siteDetailBusySink?.invoke(false)
        siteDetailBusySink = null
    }
    private fun endQuarkVerifyBusy() {
        quarkVerifyBusySink?.invoke(false)
        quarkVerifyBusySink = null
    }
    private fun loadingSink(): (Boolean) -> Unit {
        val owner = Any()
        return { busy ->
            if (busy) busyOwners.add(owner) else busyOwners.remove(owner)
            updateLoadingOverlay()
        }
    }
    private fun updateLoadingOverlay() {
        if (::loadingOverlay.isInitialized)
            loadingOverlay.visibility = if (busyOwners.isEmpty()) View.GONE else View.VISIBLE
    }
    private var pullStartInScroll = false
    private var pullStartedAtTop = false
    private var lastPullRefreshAt = 0L
    private var activeSearchRefresh: (() -> Unit)? = null
    private lateinit var navigationPrefs: NavigationPreferences
    private var navigationConfig = NavigationPolicy.default
    private var palette = RexMeeColors.forDark(false)
    private var aiClient: AiProviderClient? = null
    private var aiRequestId = 0
    private var aiDraft = ""
    private var aiBusy = false
    private var aiStatus = ""
    private var aiPartial = ""
    private var aiPartialView: TextView? = null
    private val aiHistory = mutableListOf<AiMessage>()
    private data class SiteResultItem(val hit: ResourceHit, val tags: List<String>, val author: String? = null)
    private var siteQuery = ""
    private var pendingDiscoveryResourceSearch: String? = null
    private data class ResourceSearchSelection(val pluginId: String, val needsReview: Boolean)
    private var selectionBeforeDiscoverySearch: ResourceSearchSelection? = null
    private var discoveryMode = true
    private lateinit var discoverySettings: DiscoverySettingsStore
    private var activeDiscoveryPanel: DiscoveryPanel? = null
    private var siteStatus = ""
    private var siteItems = emptyList<SiteResultItem>()
    // Results are kept only for this app session; no link is invented or cached persistently.
    private data class SitePlatformLink(val platform: String, val name: String,
        val date: String, val url: String, val passcode: String?)
    private data class SitePlatformStatus(val platform: String, val state: String)
    private data class SiteThreadState(
        val status: String, val links: List<String>, val shareTexts: List<String>, val state: String,
        val passcode: String? = null,
        val platforms: List<SitePlatformLink> = emptyList(),
        val platformStatus: List<SitePlatformStatus> = emptyList(),
        val entries: List<SearchPresentation.ShareEntry> = emptyList()
    )
    private val siteChecked = mutableMapOf<String, SiteThreadState>()
    private fun checkedKey(id: String, siteId: String = activeSearchPluginId): String = "$siteId:$id"
    private var siteRequest = 0
    // Detail-only, one-thread, read-only inspection. Search pages never
    // fetch thread bodies. Reuse observed results within this search session.
    private var siteDetailView: WebView? = null
    private var siteDetailGeneration = 0
    private var siteActiveDetailScanId: String? = null
    private var siteDetailId: String? = null
    private val siteDetailHandler = Handler(Looper.getMainLooper())
    private var siteDetailTimeout: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        navigationPrefs = NavigationPreferences(this)
        navigationConfig = navigationPrefs.load()
        val dark = navigationConfig.theme == RexMeeThemeMode.DARK ||
            (navigationConfig.theme == RexMeeThemeMode.SYSTEM &&
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        sitePluginStore = SitePluginStore(this)
        sitePluginStore.prepareMigration()
        drivePluginStore = DrivePluginStore(this)
        extensionPackageStore = ExtensionPackageStore(java.io.File(filesDir, "extension_packages_v1"))
        com.rexmee.app.core.LibraryResourcePolicy.store = extensionPackageStore
        bootstrapTmdbPlugin()
        sitePluginRuntime = SitePluginRuntime { sitePluginStore.registry() }
        val choicePrefs = getSharedPreferences("rexmee_host_provider_choices_v1", MODE_PRIVATE)
        providerPreferences = HostProviderPreferences(
            backend = object : HostProviderPreferenceBackend {
                override fun read(key: String): String? = choicePrefs.getString(key, null)
                override fun write(key: String, value: String) {
                    check(choicePrefs.edit().putString(key, value).commit()) {
                        "提供者选择保存失败"
                    }
                }
                override fun remove(key: String) {
                    check(choicePrefs.edit().remove(key).commit()) {
                        "提供者选择清理失败"
                    }
                }
            },
            registry = { pluginManager().snapshot() },
            verifiedEvidence = { entry ->
                if (entry.family == PluginFamily.EXTENSION)
                    extensionPackageStore.find(entry.legacyId)?.packageHash else null
            }
        )
        capabilityDispatcher = HostCapabilityDispatcher(
            registry = { pluginManager().snapshot() },
            verifiedEvidence = { entry ->
                if (entry.family == PluginFamily.EXTENSION)
                    extensionPackageStore.find(entry.legacyId)?.packageHash
                else null
            },
            selectedProvider = { capability -> providerPreferences.resolve(capability) }
        )
        com.rexmee.app.core.MetadataCapabilityHost.bind(extensionPackageStore, capabilityDispatcher)
        val organizerNaming = MediaFilenameCapabilities(extensionPackageStore, capabilityDispatcher)
        val namingCatalog by lazy { readTrustedPluginCatalog() }
        com.rexmee.app.core.MediaScrapeNaming.bind(
            { name, title, year, tmdbId -> organizerNaming.plan(name, title, year, tmdbId, namingCatalog) },
            organizerNaming::isCurrentPlan
        )
        val priorSource = providerPreferences.resolve(UnifiedPluginCapability("site.search.navigate"))
        siteSelectionNeedsReview =
            priorSource.status == HostProviderSelectionStatus.REVIEW_REQUIRED
        activeSearchPluginId = when (priorSource.status) {
            HostProviderSelectionStatus.READY -> priorSource.registryKey.orEmpty().removePrefix("sites:")
            HostProviderSelectionStatus.REVIEW_REQUIRED -> ""
            HostProviderSelectionStatus.NONE -> sitePluginStore.defaultPluginId()
        }
        aiSettings = AiSettingsStore(this)
        discoverySettings = DiscoverySettingsStore(this)
        updateColors()
        CookieManager.getInstance().setAcceptCookie(true)
        buildShell()
        showTab(navigationConfig.startTab)
        RexMeeDiagnostics.record("activity", "created", "MainActivity")
        if (savedInstanceState == null && sitePluginStore.needsCatalogMigration()) {
            RexMeeAlertBuilder(this,
                actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("迁移海绵小站")
                .setMessage("旧版规则仅随原安装包提供。请在官方目录安装海绵小站，沿用原有启用状态、登录和来源设置。")
                .setNegativeButton("稍后", null)
                .setPositiveButton("官方目录") { _, _ -> openTrustedPluginCatalog() }.show()
        }
        if (RexMeeDiagnostics.unlocked() && RexMeeDiagnostics.hasUnseenCrash())
            showPreviousCrash()
    }

    /**
     * Once-only install of the APK-signed, publisher-signed TMDB 1.0.0 provider.
     * Do NOT reinstall after explicit disable/uninstall. Later 1.1.0 upgrades
     * are imported from plugins/metadata/TMDB.rxp with the same publisher key.
     */
    private fun bootstrapTmdbPlugin() {
        val prefs = getSharedPreferences("rexmee.tmdb.bootstrap.v1", MODE_PRIVATE)
        if (prefs.getBoolean("initialized", false)) return
        try {
            if (extensionPackageStore.find(
                    com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID) == null) {
                val preview = assets.open("extensions/TMDB.rxp").use {
                    extensionPackageStore.preview(it, ExtensionInstallOrigin.BUNDLED_APK)
                }
                require(preview.inspected.manifest.id ==
                    com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID &&
                    preview.inspected.packageSha256 ==
                    com.rexmee.app.core.extensions.MetadataPluginPolicy.BUNDLED_SHA256) {
                    "内置 TMDB 插件身份不匹配"
                }
                val installed = extensionPackageStore.install(preview, approvePublisher = true)
                extensionPackageStore.setEnabled(installed.manifest.id, true)
            }
            check(prefs.edit().putBoolean("initialized", true).commit()) {
                "TMDB 首次安装标记写入失败"
            }
        } catch (e: Exception) {
            RexMeeDiagnostics.error("tmdb-plugin", "bootstrap-failed", e)
        }
    }

    private val appUpdates by lazy { AppUpdates(this) }

    override fun onResume() {
        super.onResume()
        appUpdates.resume()
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        appUpdates.close()
        searchBlurAnimator?.cancel()
        searchBlurAnimator = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ::searchBackdropLayer.isInitialized) {
            searchBackdropLayer.setRenderEffect(null)
        }
        activeOrganizeWorkbench?.dispose()
        activeOrganizeWorkbench = null
        organizeSelectionShown = false
        organizeSelectionDock.visibility = View.GONE
        tabs.visibility = View.VISIBLE
        activeDiscoveryPanel?.dispose()
        activeDiscoveryPanel = null
        activeQuarkVerificationStatus = null
        activeQuarkBrowser?.dispose()
        activeQuarkBrowser = null
        quarkWebReadGeneration++
        quarkWebReadBusy = false
        aiRequestId++
        aiClient?.cancel()
        stopSiteDetailCheck()
        closeBrowser()
        store.close()
        RexMeeDiagnostics.record("activity", "destroyed", "MainActivity")
        super.onDestroy()
    }

    @Deprecated("Android back navigation compatibility")
    private var providerBack: (() -> Unit)? = null

    override fun onBackPressed() {
        providerBack?.let { it(); return }
        when {
            ::floatingSearch.isInitialized && floatingSearch.dismissOneLayer() -> Unit
            menuVisible -> mainMenu?.dismiss()
            activeTab == RexMeeDestinations.AI &&
                (chatDock.getChildAt(0) as? AiComposer)?.collapse() == true -> Unit
            webView != null -> {
                closeBrowser()
                siteStatus = "后台操作已取消"
                siteItems.find { it.hit.id == siteDetailId }?.let { showResourceDetail(it) } ?: showTab(activeTab)
                notice(siteStatus)
            }
            showingSourcePluginManagement -> showTab(RexMeeDestinations.SOURCES)
            activeTab == RexMeeDestinations.ORGANIZE && organizeRunning() ->
                Toast.makeText(this, "扫描或整理操作尚未结束，不能退出当前页面",
                    Toast.LENGTH_SHORT).show()
            activeTab == RexMeeDestinations.ORGANIZE &&
                activeOrganizeWorkbench?.navigateBack() == true -> Unit
            activeDriveDetail != null -> navigateDriveBack()
            activeTab == RexMeeDestinations.SEARCH && discoveryMode &&
                activeDiscoveryPanel?.clearTitleSearch() == true -> Unit
            activeTab == RexMeeDestinations.SEARCH && !discoveryMode && siteDetailId != null ->
                showTab(RexMeeDestinations.SEARCH)
            activeTab == RexMeeDestinations.SEARCH && !discoveryMode -> {
                discoveryMode = true
                showTab(RexMeeDestinations.SEARCH)
            }
            else -> super.onBackPressed()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun updateColors() {
        val dark = when (navigationConfig.theme) {
            RexMeeThemeMode.DARK -> true
            RexMeeThemeMode.LIGHT -> false
            RexMeeThemeMode.SYSTEM ->
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        palette = RexMeeColors.forDark(dark)
        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background
        // Native edge-to-edge: app content may draw under system bars. Only
        // floating controls and the scrollable start/end spacers use insets.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    private fun label(value: String, size: Float = 15f, bold: Boolean = false): TextView =
        RexMeeTextView(this).apply {
            text = value
            textSize = size
            setTextColor(palette.text)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(5), 0, dp(5))
        }

    private fun muted(value: String) = label(value, 13f).apply {
        setTextColor(palette.secondaryText)
    }

    private fun button(value: String, tap: () -> Unit): Button =
        flatActionButton(this, value, palette, ActionRole.ORDINARY, 14f, tap)

    private fun column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    /** One shared bottom menu. Bottom destinations never duplicate inside it. */
    private fun buildShell() {
        val root = column()
        home = object : LinearLayout(this) {
            override fun drawChild(canvas: android.graphics.Canvas, child: View, drawingTime: Long): Boolean {
                if (child === organizeSelectionDock && child.visibility == View.VISIBLE) {
                    val saved = canvas.save()
                    canvas.translate(child.x,child.y)
                    ExteriorDepth.children(canvas,organizeSelectionDock)
                    canvas.restoreToCount(saved)
                }
                return super.drawChild(canvas,child,drawingTime)
            }
        }.apply { orientation = LinearLayout.VERTICAL }
        // Floating chrome is layered over the scroll surface, never a full-width bar.
        val header = RexMeeShadowHost(this, equalChromeHeight = true).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            isBaselineAligned = false
            setPadding(chrome.side, 0, chrome.side, 0)
        }
        toolbarLeading = FrameLayout(this).apply {
            isFocusable = true
            isClickable = true
            background = palette.panel(this@MainActivity, Diffusion.Panel.LEADING, ChromeMetrics.RADIUS_DP)
            cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
        }
        header.addView(toolbarLeading, LinearLayout.LayoutParams(chrome.bar, chrome.bar).apply {
            rightMargin = chrome.gap
        })
        toolbarTitle = label("", 21f, true).apply {
            gravity = Gravity.CENTER
            SurfaceInk.title(this)
            background = palette.panel(this@MainActivity, Diffusion.Panel.TITLE, ChromeMetrics.RADIUS_DP)
            cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
            minimumHeight = chrome.bar
            setPadding(chrome.gap, chrome.inset, chrome.gap, chrome.inset)
        }
        header.addView(toolbarTitle, LinearLayout.LayoutParams(0, -2, 1f))
        toolbarActions = ChromeActionStrip(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        header.addView(toolbarActions, LinearLayout.LayoutParams(-2, -2).apply {
            leftMargin = chrome.gap
        })
        content = RexMeeShadowHost(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(24))
            clipChildren = false
            clipToPadding = false
        }
        // Both spacers are *children of the scroll content*. They can scroll
        // completely away; the viewport itself reserves no top/bottom strip.
        // A dynamic page may add more rows to content without moving the tail.
        scrollStartSpacer = View(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        scrollEndSpacer = View(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val scrollBody = column().apply {
            clipChildren = false
            clipToPadding = false
            addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, chrome.start))
            addView(content, LinearLayout.LayoutParams(-1, -2))
            addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, chrome.tail))
        }
        homeScroll = ScrollView(this).apply {
            setPadding(0, 0, 0, 0)
            clipToPadding = false
            clipChildren = false
            isFillViewport = false
            addView(scrollBody, FrameLayout.LayoutParams(-1, -2))
        }
        val contentHost = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        // One render layer for all content *behind* the floating search.
        // Header, scrolling cards, loading indication and bottom navigation
        // are blurred together; the separate search overlay stays sharp.
        searchBackdropLayer = RexMeeChromeLayer(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        contentHost.addView(searchBackdropLayer, FrameLayout.LayoutParams(-1, -1))
        searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))
        loadingOverlay = centeredLoadingLayer(this, palette)
        searchBackdropLayer.addView(loadingOverlay, FrameLayout.LayoutParams(-1, -1))
        searchBackdropLayer.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            topMargin = dp(10)
        })
        header.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val top = (view.layoutParams as FrameLayout.LayoutParams).topMargin
            val start = scrollStartSpacer.layoutParams
            val needed = top + view.height + dp(16)
            if (start.height != needed) {
                start.height = needed
                scrollStartSpacer.layoutParams = start
            }
        }
        home.addView(contentHost, LinearLayout.LayoutParams(-1, 0, 1f))
        chatDock = RexMeeShadowHost(this).apply { orientation = LinearLayout.VERTICAL }
        searchBackdropLayer.addView(chatDock, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            bottomMargin = chrome.rest
            leftMargin = chrome.side
            rightMargin = chrome.side
        })
        chatDock.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val params = homeScroll.layoutParams as FrameLayout.LayoutParams
            val extra = if (chatDock.childCount == 0) 0 else chatDock.height +
                ((chatDock.layoutParams as FrameLayout.LayoutParams).bottomMargin - chrome.rest).coerceAtLeast(0)
            if (params.bottomMargin != extra) {
                params.bottomMargin = extra
                homeScroll.layoutParams = params
            }
        }
        // Floating Quark-like action panel. Bottom destinations are hidden only
        // while circles are selected; no cloud mutation is initiated by selection.
        organizeSelectionDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(chrome.side, chrome.gap, chrome.side, dp(20))
            // Transparent dock: rounded corners never expose a grey rectangle.
            setBackgroundColor(Color.TRANSPARENT)
            visibility = View.GONE
        }
        val selectionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(12), dp(10), dp(10))
            background = palette.panel(this@MainActivity, Diffusion.Panel.SELECTION, 20f)
            cleanSurfaceShadow(palette, SurfaceDepth.FLOATING, capsule = false)
        }
        organizeSelectionActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        selectionCard.addView(organizeSelectionActionRow,
            LinearLayout.LayoutParams(-1, -2))
        organizeSelectionDock.addView(selectionCard, LinearLayout.LayoutParams(-1, -2))
        home.addView(organizeSelectionDock, LinearLayout.LayoutParams(-1, -2))
        tabs = RexMeeShadowHost(this, equalChromeHeight = true, squareChromePeers = true).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(chrome.side, 0, chrome.side, chrome.gap)
            setBackgroundColor(Color.TRANSPARENT)
            clipChildren = false
            clipToPadding = false
        }
        searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        // An invisible clickable modal barrier prevents taps, scrolling, drawer
        // swipes and pull-refresh over the blurred page. No tinted backdrop.
        searchTouchBlocker = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            visibility = View.GONE
            contentDescription = "收起搜索选项"
            setOnClickListener {
                if (::floatingSearch.isInitialized) floatingSearch.dismissOneLayer()
            }
        }
        contentHost.addView(searchTouchBlocker, FrameLayout.LayoutParams(-1, -1))
        floatingSearch = RexMeeFloatingSearch(this, palette,
            onExpansionChanged = { expanded -> setSearchBackgroundBlur(expanded) })
        // Separate search button, vertically above the AI circle.
        contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))
        var navigationInset = 0
        var imeInset = 0
        fun alignBottom() {
            val resting = maxOf(tabs.height,chrome.bar + chrome.gap) + chrome.gap
            floatingSearch.onNavigationHeight(resting)
            val dockParams = chatDock.layoutParams as FrameLayout.LayoutParams
            val dockMargin = maxOf(resting + navigationInset, imeInset + chrome.gap)
            if (dockParams.bottomMargin != dockMargin) {
                dockParams.bottomMargin = dockMargin
                chatDock.layoutParams = dockParams
            }
            val endParams = scrollEndSpacer.layoutParams as LinearLayout.LayoutParams
            val endHeight = resting + chrome.bar + chrome.gap + navigationInset
            if (endParams.height != endHeight) {
                endParams.height = endHeight
                scrollEndSpacer.layoutParams = endParams
            }
        }
        tabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> alignBottom() }
        root.addView(home, LinearLayout.LayoutParams(-1, 0, 1f))
        val shell = FrameLayout(this)
        // Site HTML compatibility executor is attached *behind* the opaque native UI.
        // Its DOM can be evaluated for the narrowly scoped plugin operation, but its
        // pages, toolbars and controls never replace RexMee's own Android screens.
        browser = column().apply {
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            isFocusable = false
        }
        shell.addView(browser, FrameLayout.LayoutParams(-1, -1))
        shell.addView(root, FrameLayout.LayoutParams(-1, -1))
        setContentView(shell)
        SurfaceInk.install(browser,palette)
        pageBackdrop = PageBackdrop(palette, root, homeScroll, content, loadingOverlay)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            shell.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                // Do not shrink the whole window: scrolling content must be
                // visible behind the status/navigation bars and floating chrome.
                view.setPadding(0, 0, 0, 0)
                val topParams = header.layoutParams as FrameLayout.LayoutParams
                val topMargin = dp(10) + bars.top
                if (topParams.topMargin != topMargin) {
                    topParams.topMargin = topMargin
                    header.layoutParams = topParams
                }
                val bottomParams = tabs.layoutParams as FrameLayout.LayoutParams
                if (bottomParams.bottomMargin != bars.bottom) {
                    bottomParams.bottomMargin = bars.bottom
                    tabs.layoutParams = bottomParams
                }
                navigationInset = bars.bottom
                imeInset = insets.getInsets(WindowInsets.Type.ime()).bottom
                (chatDock.getChildAt(0) as? AiComposer)?.onKeyboard(insets.isVisible(WindowInsets.Type.ime()))
                alignBottom()
                header.setPadding(chrome.side + bars.left,0,chrome.side + bars.right,0)
                tabs.setPadding(chrome.side + bars.left,0,chrome.side + bars.right,chrome.gap)
                chatDock.setPadding(bars.left,0,bars.right,0)
                floatingSearch.view.setPadding(bars.left,bars.top,bars.right,0)
                browser.setPadding(0, bars.top, 0, bars.bottom)
                val startParams = scrollStartSpacer.layoutParams as LinearLayout.LayoutParams
                val startHeight = chrome.start + bars.top + (header.height - chrome.bar).coerceAtLeast(0)
                if (startParams.height != startHeight) {
                    startParams.height = startHeight
                    scrollStartSpacer.layoutParams = startParams
                }
                organizeSelectionDock.setPadding(chrome.side + bars.left, chrome.gap,
                    chrome.side + bars.right, dp(20) + bars.bottom)
                floatingSearch.onSystemNavigationInset(bars.bottom)
                floatingSearch.onImeInsets(insets.isVisible(WindowInsets.Type.ime()),
                    insets.getInsets(WindowInsets.Type.ime()).bottom)
                insets
            }
        }
    }

    /**
     * Blur ONLY the page background group, never its separately drawn search
     * circles or the system keyboard. RenderEffect is native on API 31+.
     * Legacy Android keeps the original clean UI rather than a fake grey plate.
     */
    private fun setSearchBackgroundBlur(expanded: Boolean) {
        // Interception works on every Android version, even without blur.
        if (::searchTouchBlocker.isInitialized) {
            searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !::searchBackdropLayer.isInitialized) return
        val targetRadius = if (expanded) 10f else 0f
        searchBlurAnimator?.cancel()
        searchBlurAnimator = null
        if (kotlin.math.abs(searchBlurRadiusDp - targetRadius) < 0.01f) return

        searchBlurAnimator = ValueAnimator.ofFloat(searchBlurRadiusDp, targetRadius).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                val radius = animation.animatedValue as Float
                searchBlurRadiusDp = radius
                if (radius < 0.1f) {
                    searchBackdropLayer.setRenderEffect(null)
                } else {
                    val radiusPx = radius * resources.displayMetrics.density
                    searchBackdropLayer.setRenderEffect(RenderEffect.createBlurEffect(
                        radiusPx, radiusPx, Shader.TileMode.CLAMP))
                }
            }
            start()
        }
    }

    /** One shared top bar for five destinations and their native subpages. */
    private fun setToolbar(
        title: String,
        back: (() -> Unit)? = null,
        actionIcon: Int? = null,
        actionLabel: String = "",
        verticalDots: Boolean = false,
        action: (() -> Unit)? = null
    ) {
        toolbarTitle.rootAction(null)
        toolbarTitle.text = title
        toolbarTitle.gravity = Gravity.CENTER
        toolbarLeading.removeAllViews()
        toolbarLeading.contentDescription = if (back == null) "打开主菜单" else "返回"
        val leadingIcon = if (back == null) RexMeeMenuIcon(this, palette.text)
            else materialSymbolView(this, com.rexmee.app.R.drawable.ms_arrow_back, palette.text)
        toolbarLeading.addView(leadingIcon,
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        toolbarLeading.setOnClickListener { if (back == null) openMainMenu() else back() }
        toolbarActions.removeAllViews()
        toolbarActions.visibility = if (actionIcon != null && action != null) View.VISIBLE else View.GONE
        if (actionIcon != null && action != null) {
            val control = FrameLayout(this).apply {
                contentDescription = actionLabel
                isClickable = true
                isFocusable = true
                background = palette.panel(this@MainActivity, Diffusion.Panel.ACTION, ChromeMetrics.RADIUS_DP)
                cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
                addView(materialSymbolView(this@MainActivity, actionIcon, palette.accent).apply {
                    if (verticalDots) rotation = 90f
                },
                    FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
                setOnClickListener { action() }
            }
            toolbarActions.addView(control, LinearLayout.LayoutParams(chrome.bar, chrome.bar))
        }
    }

    /**
     * Quark-style native selection chrome. Unlike the previous inline toolbar,
     * the whole header and bottom navigation change for the selection task.
     * All cloud writes still go through the existing preview/approve engine.
     */
    private fun showOrganizeSelectionChrome(active: Boolean, count: Int,
                                            allCurrentFolder: Boolean, area: String) {
        if (!active && !organizeSelectionShown) return
        organizeSelectionShown = active
        tabs.visibility = if (active) View.GONE else View.VISIBLE
        organizeSelectionDock.visibility = if (active) View.VISIBLE else View.GONE
        if (!active) {
            setToolbar(areaTitle(area),
                back = { activeOrganizeWorkbench?.navigateBack() },
                actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
                actionLabel = "$area · 更多操作") {
                activeOrganizeWorkbench?.showMoreActions()
            }
            return
        }
        toolbarTitle.rootAction(null)
        toolbarTitle.text = "已选择" + count + "项"
        toolbarTitle.gravity = Gravity.CENTER
        toolbarLeading.removeAllViews()
        toolbarLeading.contentDescription = "退出多选"
        toolbarLeading.addView(materialSymbolView(this,
            com.rexmee.app.R.drawable.ms_close, palette.text),
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        toolbarLeading.setOnClickListener {
            activeOrganizeWorkbench?.leaveMultiSelection()
        }
        toolbarActions.removeAllViews()
        toolbarActions.visibility = View.VISIBLE
        val selectAll = LinearLayout(this).apply {
            background = palette.panel(this@MainActivity, Diffusion.Panel.ACTION, ChromeMetrics.RADIUS_DP)
            cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = if (allCurrentFolder)
                "取消全选当前目录" else "全选当前目录"
            setOnClickListener {
                activeOrganizeWorkbench?.toggleSelectAllCurrentFolder()
            }
        }
        val caption = label("全选", 15f, true)
        val allIndicator = selectionIndicator(this, palette, allCurrentFolder, multiple = true).compactChoice()
        selectAll.spaceChoiceCapsule(caption,allIndicator)
        selectAll.addView(caption, LinearLayout.LayoutParams(-2,-2))
        selectAll.addView(allIndicator, LinearLayout.LayoutParams(allIndicator.selectionSlotWidth(),
            allIndicator.selectionSlotHeight()))
        toolbarActions.addView(selectAll, LinearLayout.LayoutParams(-2,-2))

        // Every button below is wired to its existing guarded workbench action.
        organizeSelectionActionRow.removeAllViews()
        val actions = activeOrganizeWorkbench?.selectedActions().orEmpty()
        if (actions.isEmpty()) {
            organizeSelectionActionRow.addView(
                muted(if (count > 1 && area == "Library")
                    "当前不支持 Library 批量上架或修改状态，请选择单个资源"
                else "当前所选资源没有适用操作").apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(14), dp(6), dp(14))
                }, LinearLayout.LayoutParams(-1, -2))
        } else {
            for (action in actions) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    minimumHeight = dp(70)
                    minimumWidth = chrome.touch
                    contentDescription = action.label
                    setOnClickListener { action.run() }
                    setPadding(dp(2), dp(4), dp(2), dp(2))
                }
                cell.addView(materialSymbolView(this, action.iconRes, palette.accent),
                    LinearLayout.LayoutParams(dp(26), dp(26)))
                cell.addView(label(action.label, 11f, false).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(7), 0, 0)
                }, LinearLayout.LayoutParams(-1, -2))
                organizeSelectionActionRow.addView(cell,
                    LinearLayout.LayoutParams(0, -2, 1f))
            }
        }
    }

    private fun setMainToolbar(id: Int) {
        val route = when (id) {
            RexMeeDestinations.SEARCH -> PageRoute.DISCOVER
            RexMeeDestinations.SOURCES -> PageRoute.SOURCES
            RexMeeDestinations.DRIVES -> PageRoute.DRIVES
            RexMeeDestinations.ORGANIZE -> PageRoute.ORGANIZE
            RexMeeDestinations.AI -> PageRoute.AI
            else -> return
        }
        pageBackdrop.show(route)
        when (id) {
            RexMeeDestinations.SEARCH -> setToolbar("发现")
            RexMeeDestinations.SOURCES -> setToolbar("来源",
                actionIcon = com.rexmee.app.R.drawable.ms_add,
                actionLabel = "添加来源") { showAddSourceMenu() }
            RexMeeDestinations.DRIVES -> setToolbar("网盘",
                actionIcon = com.rexmee.app.R.drawable.ms_add,
                actionLabel = "添加网盘") { showAddDriveMenu() }
            RexMeeDestinations.ORGANIZE -> setToolbar("整理")
            RexMeeDestinations.AI -> setToolbar("AI",
                actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
                actionLabel = "AI 设置") { showAiProfiles() }
        }
    }

    /** Draw real, reachable navigation actions. No hidden tab is lost. */
    private fun openMainMenu() {
        if (menuVisible) return
        val entries = mutableListOf<RexMeeDialogs.Action>()
        fun entry(name: String, run: () -> Unit) { entries.add(RexMeeDialogs.Action(name, run)) }
        navigationConfig.order.filterNot { it in navigationConfig.visible }.distinct().forEach { id ->
            entry(RexMeeDestinations.title(id)) { showTab(id) }
        }
        entry("插件管理") { showSourcePluginManagement() }
        entry("设置") { showSettings() }
        entry("关于") { showAbout() }
        mainMenu = RexMeeDialogs.mainMenu(this, entries)
    }

    /** A shared downward pull only from the TOP of the visible native page.
     * No dependency on AndroidX and no gesture interception inside WebView.
     */
    private fun touchStartsInHomeScroll(ev: MotionEvent): Boolean {
        if (menuVisible || webView != null || home.visibility != View.VISIBLE ||
            homeScroll.visibility != View.VISIBLE) return false
        val xy = IntArray(2)
        homeScroll.getLocationOnScreen(xy)
        return ev.rawX >= xy[0] && ev.rawX < xy[0] + homeScroll.width &&
            ev.rawY >= xy[1] && ev.rawY < xy[1] + homeScroll.height
    }

    /** Route a pull to the existing read-only/page-only operation.
     * A pull never posts a cloud write, sends AI, replies or starts login.
     */
    private fun refreshCurrentScreen(): Boolean {
        if (menuVisible || webView != null || isFinishing || isDestroyed) return false
        return when (activeTab) {
            RexMeeDestinations.SOURCES -> {
                if (showingSourcePluginManagement) {
                    showSourcePluginManagement()
                } else {
                    content.removeAllViews()
                    showSourceHome()
                }
                true
            }
            RexMeeDestinations.DRIVES -> {
                val detail = activeDriveDetail
                if (detail == null) {
                    content.removeAllViews()
                    showDriveHome()
                    true
                } else if (quarkWebReadBusy) false
                else {
                    val browser = activeQuarkBrowser
                    if (browser != null) browser.refreshCurrentFolder()
                    else {
                        showDriveDetail(detail)
                        true
                    }
                }
            }
            RexMeeDestinations.SEARCH -> when {
                siteActiveDetailScanId != null -> false
                !discoveryMode && siteDetailId != null -> {
                    val id = siteDetailId!!
                    if (siteItems.none { it.hit.id == id }) false
                    else {
                        // Existing GET-only original-thread/reply-gate check.
                        retrySiteDetailCheck(id)
                        true
                    }
                }
                discoveryMode -> {
                    activeDiscoveryPanel?.dispose()
                    activeDiscoveryPanel = null
                    content.removeAllViews()
                    setMainToolbar(RexMeeDestinations.SEARCH)
                    showSearch()
                    true
                }
                else -> {
                    val repeat = activeSearchRefresh
                    if (repeat != null && siteQuery.isNotBlank()) repeat()
                    else {
                        content.removeAllViews()
                        showSearch()
                    }
                    true
                }
            }
            RexMeeDestinations.ORGANIZE -> {
                if (organizeSelectionShown || organizeRunning()) false
                else activeOrganizeWorkbench?.refreshFromPull() == true
            }
            RexMeeDestinations.AI -> {
                if (aiBusy) false
                else if (providerBack != null) false
                else {
                    content.removeAllViews()
                    showAi() // Reread local profile, never re-send a prompt.
                    true
                }
            }
            else -> false
        }
    }

    /** Search expansion makes the whole blurred page non-interactive. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::floatingSearch.isInitialized && floatingSearch.isExpanded) {
            // Skip pull refresh and underlying page gesture handlers.
            // The transparent blocker receives all touches outside search.
            return super.dispatchTouchEvent(ev)
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartX = ev.x
                gestureStartY = ev.y
                pullStartInScroll = touchStartsInHomeScroll(ev)
                pullStartedAtTop = pullStartInScroll && homeScroll.scrollY == 0
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                pullStartedAtTop = false
                pullStartInScroll = false
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - gestureStartX
                val dy = ev.y - gestureStartY
                val canPull = pullStartInScroll && pullStartedAtTop &&
                    homeScroll.scrollY <= 0 && dy > dp(96) &&
                    dy > kotlin.math.abs(dx) * 1.65f
                pullStartedAtTop = false
                pullStartInScroll = false
                if (canPull) {
                    // Cancel the child touch so no item is clicked when releasing.
                    val cancel = MotionEvent.obtain(ev)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastPullRefreshAt > 1000L) {
                        lastPullRefreshAt = now
                        if (!refreshCurrentScreen()) Toast.makeText(this,
                            "当前操作进行中或已选择资源，请完成后刷新",
                            Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** No diagnostics entry is shown to an ordinary user. */
    @Suppress("DEPRECATION")
    private fun showAbout() {
        val installed = try { packageManager.getPackageInfo(packageName, 0) }
            catch (_: Exception) { null }
        val version = installed?.versionName ?: "未知"
        val code = if (android.os.Build.VERSION.SDK_INT >= 28)
            installed?.longVersionCode ?: 0L
        else installed?.versionCode?.toLong() ?: 0L
        val type = if ((applicationInfo.flags and
                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            "Debug" else "Release"
        val ui = HubWidgets(this, palette)
        val dialog = RexMeeDialogs.bottomDialog(this).apply { setTitle("关于") }
        val versionLine = ui.text("版本 " + version.substringBefore('-'), 14f, secondary = true)
            .apply {
                minHeight = dp(32)
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
            }
        val brand = ui.row().apply {
            addView(ImageView(this@MainActivity).apply {
                setImageResource(com.rexmee.app.R.drawable.ic_rexmee_adaptive_art)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(68), dp(68)).apply { marginEnd = dp(14) })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(ui.text(getString(com.rexmee.app.R.string.app_name), 25f, bold = true))
                addView(versionLine)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
            addView(brand)
            addView(ui.text("资源发现、网盘管理与媒体整理", 14f, secondary = true),
                LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(14)
                    bottomMargin = dp(16)
                })
        }
        val details = ui.text(
            "完整版本：$version ($code)\n应用标识：$packageName\n构建类型：$type\n更新渠道：GitHub",
            13f, secondary = true
        ).apply {
            visibility = View.GONE
            setPadding(0, 0, 0, dp(12))
        }
        details.visibility = View.VISIBLE
        val detailsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(ui.collapsible("版本详情", details, role = GroupRole.ORIGINAL))
        }
        val footer = flowActions(palette, ui.action("检查更新", ActionRole.PRIMARY) {
            dialog.dismiss()
            appUpdates.checkForRelease(manual = true)
        } to ActionRole.PRIMARY)
        versionLine.setOnClickListener {
            val now = android.os.SystemClock.elapsedRealtime()
            versionTapCount = if (now - lastVersionTapAt <= 2000) versionTapCount + 1 else 1
            lastVersionTapAt = now
            if (versionTapCount >= 5) {
                versionTapCount = 0
                RexMeeDiagnostics.unlockForOneDay()
                RexMeeDiagnostics.record("diagnostics", "unlocked", "expires-in=24h")
                dialog.dismiss()
                Toast.makeText(this, "调试入口已临时解锁 24 小时",
                    Toast.LENGTH_SHORT).show()
                if (RexMeeDiagnostics.hasUnseenCrash()) showPreviousCrash()
                else showDiagnostics()
            }
        }
        RexMeeDialogs.showBottomReview(this, dialog, heading, detailsScroll, footer)
    }

    /** Crash details stay hidden until the version-tap gate is unlocked. */
    private fun showPreviousCrash() {
        if (!RexMeeDiagnostics.unlocked() || isFinishing || isDestroyed) return
        RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.PRIMARY)).setTitle("检测到上一次异常退出")
            .setMessage(RexMeeDiagnostics.crashSummary().take(15000))
            .setOnDismissListener { RexMeeDiagnostics.markCrashSeen() }
            .setPositiveButton("调试信息") { _, _ -> showDiagnostics() }.show()
    }

    private fun showDiagnostics() {
        if (!RexMeeDiagnostics.unlocked()) return
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(10))
        }
        val clearAction = RexMeeTextView(this).apply {
            text = "清空诊断记录"
            textSize = 14f
            setTextColor(palette.accent)
            PageTextRoles.markBareBlueAction(this)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(14))
            isClickable = true
            isFocusable = true
            contentDescription = "选择并清空运行日志或崩溃报告"
        }
        body.addView(clearAction)
        body.addView(RexMeeTextView(this).apply {
            text = RexMeeDiagnostics.status() +
                "\n\n运行日志（最近事件）：\n" + RexMeeDiagnostics.recent()
            textSize = 12f
            setTextIsSelectable(true)
        })
        val dialog = RexMeeAlertBuilder(this,
            actions = AlertActions(negative = ActionRole.SECONDARY, neutral = ActionRole.SECONDARY)).setTitle("调试信息")
            .setView(body)
            .setNeutralButton("导出 TXT") { _, _ -> requestDiagnosticsExport() }
            .setNegativeButton("崩溃报告") { _, _ ->
                if (RexMeeDiagnostics.unlocked()) {
                    RexMeeAlertBuilder(this,
                        actions = AlertActions(negative = ActionRole.SECONDARY)).setTitle("崩溃报告")
                        .setMessage(RexMeeDiagnostics.crashSummary().take(24000))
                        .setNegativeButton("返回") { _, _ -> showDiagnostics() }
                        .show()
                }
            }
            .create()
        clearAction.setOnClickListener {
            if (!RexMeeDiagnostics.unlocked()) return@setOnClickListener
            RexMeeDialogs.options(this, "清空诊断记录",
                arrayOf("仅清空运行日志", "仅清空崩溃报告", "全部清空")) { choice ->
                val runs = choice == 0 || choice == 2
                val crashes = choice == 1 || choice == 2
                val summary = when (choice) {
                    0 -> "运行日志（5 个轮转文件）"
                    1 -> "崩溃历史（最多 10 条）"
                    else -> "运行日志与崩溃历史"
                }
                RexMeeAlertBuilder(this,
                    actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("确认清空？")
                    .setMessage("将永久清空" + summary +
                        "。不会清理应用配置。此操作不可撤销。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认清空") { _, _ ->
                        val success = RexMeeDiagnostics.clearHistory(runs, crashes)
                        if (success) {
                            dialog.dismiss()
                            showDiagnostics()
                        } else {
                            RexMeeAlertBuilder(this).setTitle("清空未完成")
                                .setMessage("诊断记录清空失败或未完全完成，请重新打开调试信息检查。网盘恢复记录未受影响。")
                                .show()
                        }
                    }.show()
            }
        }
        dialog.show()
    }

    private fun requestDiagnosticsExport() {
        if (!RexMeeDiagnostics.unlocked()) return
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "RexMee-debug-latest.txt")
        }
        try { startActivityForResult(intent, diagnosticExportRequestCode) }
        catch (e: Exception) {
            RexMeeDiagnostics.error("diagnostics", "export-picker-failed", e)
            Toast.makeText(this, "无法打开保存位置：" + e.javaClass.simpleName,
                Toast.LENGTH_LONG).show()
        }
    }

    private fun showTab(index: Int) {
        providerBack = null
        if (index == RexMeeDestinations.ORGANIZE && activeTab == index &&
            activeOrganizeWorkbench != null) return
        if (activeTab == RexMeeDestinations.ORGANIZE && organizeRunning()) {
            Toast.makeText(this, "整理操作或扫描尚未结束，请完成后再切换页面",
                Toast.LENGTH_SHORT).show()
            return
        }
        activeOrganizeWorkbench?.dispose()
        activeOrganizeWorkbench = null
        activeDiscoveryPanel?.dispose()
        activeDiscoveryPanel = null
        activeQuarkVerificationStatus = null
        activeQuarkBrowser?.dispose()
        activeQuarkBrowser = null
        quarkWebReadGeneration++
        quarkWebReadBusy = false
        endQuarkVerifyBusy()
        busyOwners.clear()
        updateLoadingOverlay()
        floatingSearch.configure(null)
        if (index !in RexMeeDestinations.all) return
        if (index != RexMeeDestinations.SEARCH || discoveryMode) restoreDiscoveryResourceSelection()
        val switched = index != activeTab
        activeTab = index
        activeDriveDetail = null
        showingSourcePluginManagement = false
        if (menuVisible) mainMenu?.dismiss()
        if (webView != null) closeBrowser() // cancel an offscreen site operation on navigation
        // Navigation away from a detail screen cancels its one pending read.
        stopSiteDetailCheck()
        drawNavigation()
        setMainToolbar(index)
        content.removeAllViews()
        content.colorScope("tab:$index")
        chatDock.removeAllViews()
        if (switched) homeScroll.scrollTo(0, 0)
        when (index) {
            RexMeeDestinations.SOURCES -> showSourceHome()
            RexMeeDestinations.DRIVES -> showDriveHome()
            RexMeeDestinations.SEARCH -> showSearch()
            RexMeeDestinations.ORGANIZE -> showOrganize()
            RexMeeDestinations.AI -> showAi()
        }
    }

    /** Four original destinations share one floating segmented pill; AI floats separately. */
    private fun drawNavigation() {
        tabs.removeAllViews()

        fun tabItem(id: Int, selected: Boolean): LinearLayout = column().apply {
            SurfaceInk.destination(this,id)
            gravity = Gravity.CENTER
            contentDescription = RexMeeDestinations.title(id) +
                if (selected) "，当前页面" else "，切换页面"
            isSelected = selected
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (id == RexMeeDestinations.SEARCH) discoveryMode = true
                showTab(id)
            }
            val iconHolder = FrameLayout(this@MainActivity).apply {
                addView(RexMeeTabIcon(this@MainActivity, id,
                    if (selected) palette.accent else palette.secondaryText),
                    FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            }
            addView(iconHolder, LinearLayout.LayoutParams(dp(28), dp(24)))
            addView(label(RexMeeDestinations.title(id), 11f, selected).apply {
                setTextColor(if (selected) palette.accent else palette.secondaryText)
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            }, LinearLayout.LayoutParams(-1, -2))
        }

        // Preserve user-configured visibility and ordering of non-AI destinations.
        val primary = navigationConfig.visibleOrder.filter { it != RexMeeDestinations.AI }
        if (primary.isNotEmpty()) {
            val segments = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = palette.panel(this@MainActivity, Diffusion.Panel.NAVIGATION, ChromeMetrics.RADIUS_DP)
                cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
                isBaselineAligned = false
                minimumHeight = chrome.bar
                val pad = chrome.segmentPad
                setPadding(pad,pad,pad,pad)
            }
            primary.forEach { id ->
                val selected = id == activeTab
                val item = tabItem(id, selected).apply {
                    minimumHeight = chrome.bar - 2 * chrome.segmentPad
                    background = if (selected) NavigationIndicator(palette) else null
                }
                segments.addView(item, LinearLayout.LayoutParams(0, -1, 1f))
            }
            tabs.addView(segments, LinearLayout.LayoutParams(0, -2, 1f))
        }

        // AI stays detached on the right; its original Material Symbol is unchanged.
        if (RexMeeDestinations.AI in navigationConfig.visible) {
            val selected = activeTab == RexMeeDestinations.AI
            val ai = tabItem(RexMeeDestinations.AI, selected).apply {
                background = palette.panel(this@MainActivity, Diffusion.Panel.ASSISTANT, ChromeMetrics.RADIUS_DP)
                cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)
            }
            tabs.addView(ai, LinearLayout.LayoutParams(chrome.bar, chrome.bar).apply {
                if (primary.isNotEmpty()) leftMargin = chrome.gap
            })
        }
    }

    private fun showSettings() {
        val entries = mutableListOf("导航", "主题", "配置")
        if (RexMeeDiagnostics.unlocked()) entries.add("调试信息")
        RexMeeDialogs.options(this, "设置",
            entries.toTypedArray()) { choice ->
            when (choice) {
                0 -> showNavigationSettings()
                1 -> showThemeSettings()
                2 -> RexMeeDialogs.options(this, "配置", arrayOf("TMDB")) { showTmdbSettings() }
                3 -> if (RexMeeDiagnostics.unlocked()) showDiagnostics()
            }
        }
    }

    private fun showTmdbSettings() {
        TmdbSettingsDialog(this, palette, discoverySettings) {
            // Immediately refresh the currently visible native Discover panel after credential changes.
            if (activeTab == RexMeeDestinations.SEARCH && discoveryMode) {
                showTab(RexMeeDestinations.SEARCH)
            }
        }.show()
    }

    private fun showThemeSettings() {
        val labels = arrayOf("跟随系统", "浅色", "深色")
        val modes = RexMeeThemeMode.entries
        val current = modes.indexOf(navigationConfig.theme)
        RexMeeDialogs.options(this, "外观主题", labels,
            selectedIndex = current) { choice ->
            if (aiBusy) { notice("请先停止正在进行的 AI 请求再切换主题"); return@options }
            val updated = navigationConfig.copy(theme = modes[choice])
            navigationPrefs.save(updated)
            navigationConfig = updated
            recreate()
        }
    }

    private fun showNavigationSettings() {
        val ui = HubWidgets(this, palette)
        var draft = navigationConfig
        val scroller = ScrollView(this)
        val body = column().apply { setPadding(dp(18), dp(10), dp(18), dp(16)) }
        scroller.addView(body)
        fun redraw() {
            val oldY = scroller.scrollY
            body.removeAllViews()
            body.addView(muted("显示 3–5 个主入口。隐藏的模块可从主菜单进入。"))
            ui.addSection(body, label("显示与排序", 17f, true))
            val reorder = column()
            val dragRows = mutableMapOf<Int, View>()
            val rowIds = draft.order.toList()
            var activeDrag: Int? = null
            var proposed = -1
            fun clearTranslations() {
                dragRows.values.forEach { it.translationY = 0f; it.alpha = 1f }
            }
            rowIds.forEachIndexed { index, id ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(48)
                    applyCardGeometry()
                    isFocusable = true
                    colorKey("navigation:$id")
                }
                row.addView(ui.text(RexMeeDestinations.title(id), 15f), LinearLayout.LayoutParams(0, -2, 1f))
                val check = selectionIndicator(this, palette, id in draft.visible, multiple = true).compactChoice(visualOnly = true).apply {
                    isClickable = true
                    isFocusable = true
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    contentDescription = "显示" + RexMeeDestinations.title(id)
                    background = null
                    setOnClickListener {
                        try { draft = NavigationPolicy.toggle(draft, id, isChecked); redraw() }
                        catch (error: IllegalArgumentException) { isChecked = true; notice(error.message ?: "不能隐藏") }
                    }
                }
                row.addView(check, LinearLayout.LayoutParams(check.selectionSlotWidth(), check.selectionSlotHeight()))
                check.expandIndependentTouch(row)
                row.setOnLongClickListener {
                    if (id !in draft.visible) false else {
                        activeDrag = id
                        proposed = draft.visibleOrder.indexOf(id)
                        val started = row.startDragAndDrop(android.content.ClipData.newPlainText("", ""),
                            View.DragShadowBuilder(row), id, 0)
                        if (!started) activeDrag = null
                        started
                    }
                }
                // Accessibility exposes reorder actions without adding visible arrow buttons.
                row.accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        val position = draft.visibleOrder.indexOf(id)
                        if (position > 0) info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "上移"))
                        if (position >= 0 && position < draft.visibleOrder.lastIndex)
                            info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                                android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "下移"))
                    }
                    override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?): Boolean {
                        val direction = when (action) {
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
                            else -> return super.performAccessibilityAction(host, action, args)
                        }
                        if (id !in draft.visible) return false
                        draft = NavigationPolicy.moveVisible(draft, id, direction)
                        redraw()
                        return true
                    }
                }
                dragRows[id] = row
                reorder.addView(row, ui.groupRow(row, index, rowIds.size))
            }
            reorder.setOnDragListener { _, event ->
                val id = activeDrag
                when (event.action) {
                    android.view.DragEvent.ACTION_DRAG_STARTED -> id != null && event.localState == id
                    android.view.DragEvent.ACTION_DRAG_LOCATION -> {
                        if (id == null) return@setOnDragListener false
                        val visible = draft.visibleOrder
                        val target = visible.indices.minByOrNull { ix ->
                            val row = dragRows.getValue(visible[ix])
                            kotlin.math.abs(event.y - (row.top + row.height / 2f))
                        } ?: return@setOnDragListener false
                        proposed = target
                        val order = visible.toMutableList().apply { remove(id); add(target, id) }
                        for (i in visible.indices) {
                            val row = dragRows.getValue(visible[i])
                            val next = dragRows.getValue(order[i])
                            next.translationY = (row.top - next.top).toFloat()
                            next.alpha = if (order[i] == id) 0f else 1f
                        }
                        val screen = IntArray(2)
                        reorder.getLocationOnScreen(screen)
                        val scrollLocation = IntArray(2)
                        scroller.getLocationOnScreen(scrollLocation)
                        val y = screen[1] + event.y - scrollLocation[1]
                        if (y < dp(44)) scroller.smoothScrollBy(0, -dp(24))
                        else if (y > scroller.height - dp(44)) scroller.smoothScrollBy(0, dp(24))
                        true
                    }
                    android.view.DragEvent.ACTION_DROP -> {
                        if (id != null && proposed >= 0) draft = NavigationPolicy.moveVisibleTo(draft, id, proposed)
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_ENDED -> {
                        clearTranslations()
                        activeDrag = null
                        if (event.result) reorder.post { redraw() }
                        true
                    }
                    else -> true
                }
            }
            ui.addSection(body, reorder)
            ui.addSection(body, label("默认启动页面", 17f, true))
            val startRows = column()
            draft.visibleOrder.forEachIndexed { index, id ->
                val choice = radioChoice(this, palette, RexMeeDestinations.title(id), draft.startTab == id).apply {
                    setOnClickListener { draft = NavigationPolicy.selectStart(draft, id); redraw() }
                }
                choice.colorKey("startup:$id")
                startRows.addView(choice, ui.groupRow(choice, index, draft.visibleOrder.size, draft.startTab == id, GroupRole.CHOICE))
            }
            body.addView(startRows, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            ui.addSection(body, button("恢复默认五入口布局") {
                draft = NavigationPolicy.default.copy(theme = draft.theme)
                redraw()
            })
            scroller.post { scroller.scrollTo(0, oldY) }
        }
        redraw()
        RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("自定义主导航")
            .setView(scroller)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存布局") { _, _ ->
                navigationPrefs.save(draft)
                navigationConfig = draft
                if (activeTab !in draft.visible) showTab(draft.startTab)
                else showTab(activeTab)
            }.show()
    }

    private fun card(body: LinearLayout.() -> Unit) {
        val box = RexMeeCardColumn(this).apply {
            applyCardGeometry()
            SurfaceInk.ordinary(this, "card", palette, 14f)
            cleanSurfaceShadow(palette, SurfaceDepth.CARD)
            body()
        }
        content.addView(box, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
    }

    /** M6-02B: source and drive homes have the same one-add-button, native-card grammar. */
    private fun sourceHomeItems(): List<SourceHomeItem> = SourceHomeIndex.build(
        sitePluginStore.registry().all(),
        store.all(AccountKind.WEB_SOURCE).map { SourceBookmark(it.id, it.name, it.endpoint) }
    )

    private fun homeAddIcon(description: String, tap: () -> Unit): View = FrameLayout(this).apply {
        SurfaceInk.ordinary(this, description, palette, 14f)
        contentDescription = description
        isClickable = true
        isFocusable = true
        addView(materialSymbolView(this@MainActivity,
            com.rexmee.app.R.drawable.ms_add, palette.accent),
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        setOnClickListener { tap() }
    }

    private fun showSourceHome() {
        pageBackdrop.show(PageRoute.SOURCES)
        val ui = HubWidgets(this, palette)
        val items = sourceHomeItems()
        if (items.isEmpty()) {
            val panel = ui.panel()
            panel.addView(ui.subheading("还没有添加来源"))
            
            content.addView(panel)
        }
        val registry = sitePluginStore.registry()
        items.forEachIndexed { index, item ->
            val panel = ui.panel().apply {
                contentDescription = "${item.name}，来源操作"
                isClickable = true
                isFocusable = true
                setOnClickListener { showSourceActions(item) }
            }
            val row = ui.row()
            row.addView(ui.objectIcon(com.rexmee.app.R.drawable.ms_language), ui.objectIconParams())
            val body = column()
            body.addView(ui.threadLabel(item.name))
            body.addView(ui.caption(item.domain).apply { setPadding(0, dp(5), 0, 0) })
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            val plugin = item.pluginId?.let { registry.find(it) }
            row.addView(ui.pill(when {
                plugin == null -> "网页收藏"
                registry.isEnabled(plugin.id) -> "已启用"
                else -> "未启用"
            }))
            panel.addView(row)
            panel.colorKey(item.pluginId?.let { "plugin:site:$it" } ?: "source:" + (item.recordId ?: item.website))
            content.addView(panel, ui.groupRow(panel, index, items.size))
        }
    }

    private fun showAddSourceMenu() {
        RexMeeDialogs.options(this, "添加来源",
            arrayOf("添加 HTTPS 来源", "导入来源插件")) { choice ->
            when (choice) {
                0 -> addWebsiteDialog(AccountKind.WEB_SOURCE)
                1 -> requestUnifiedPluginImport()
            }
        }
    }

    /** Actions for the selected source card. */
    private fun showSourceActions(item: SourceHomeItem) {
        val plugin = item.pluginId?.let { sitePluginStore.registry().find(it) }
        val actions = mutableListOf<RexMeeDialogs.Action>()
        fun add(label: String, action: () -> Unit) {
            actions.add(RexMeeDialogs.Action(label, action))
        }
        // The redundant detail screen has been removed. All functions are reachable here.
        add("登录") {
            showSourceAuthentication(item.name, item.website, sourcePluginId = item.pluginId)
        }
        if (plugin != null && sitePluginStore.registry().isEnabled(plugin.id) &&
            SitePluginAction.SEARCH in sitePluginRuntime.supported(plugin.id)) {
            add("搜索") {
                if (chooseSearchProvider(plugin.id)) {
                    discoveryMode = false
                    showTab(RexMeeDestinations.SEARCH)
                }
            }
        }
        add("详情") {
            val abilities = if (plugin == null) "网页收藏 · 尚无原生搜索适配器"
                else buildList {
                    val supported = sitePluginRuntime.supported(plugin.id)
                    if (SitePluginAction.OPEN in supported) add("站点适配")
                    if (SitePluginAction.SEARCH in supported) add("后台搜索")
                    if (SitePluginAction.RESULTS in supported) add("搜索解析")
                    if (SitePluginAction.THREAD in supported) add("后台原帖检查")
                    if (SitePluginCapability.SHARE_EXTRACT in plugin.capabilities) add("分享提取")
                    if (SitePluginAction.REPLY in supported) add("人工回复")
                }.joinToString(" · ").ifBlank { "暂无可用适配能力" }
            val details = buildString {
                append("网站：").append(item.domain).append("\n")
                if (plugin != null) {
                    append("插件：v").append(plugin.version)
                        .append(" · 已安装").append("\n")
                }
                append("能力：").append(abilities)
            }
            RexMeeAlertBuilder(this).setTitle(item.name)
                .setMessage(details).show()
        }
        if (plugin != null) {
            val enabled = sitePluginStore.registry().isEnabled(plugin.id)
            add(if (enabled) "停用" else "启用") {
                try {
                    sitePluginStore.setEnabled(plugin.id, !sitePluginStore.registry().isEnabled(plugin.id))
                    onSitePluginChanged(plugin.id)
                    showTab(RexMeeDestinations.SOURCES)
                } catch (e: Exception) { notice(e.message ?: "更新插件状态失败") }
            }
            add("卸载") {
                RexMeeAlertBuilder(this,
                    actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("卸载来源插件")
                    .setMessage("卸载 ${plugin.name} 的本地配置？不会清除网站 Cookie 或其他来源。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("卸载") { _, _ ->
                        try { sitePluginStore.uninstall(plugin.id); onSitePluginChanged(plugin.id); showTab(RexMeeDestinations.SOURCES) }
                        catch (e: Exception) { notice(e.message ?: "卸载失败") }
                    }.show()
            }
        }
        if (item.recordId != null) add("移除网页收藏") {
            store.all(AccountKind.WEB_SOURCE).find { it.id == item.recordId }?.let { confirmDelete(it) }
        }
        RexMeeDialogs.actions(this, item.name, actions)
    }

    private fun showSourcePluginManagement() {
        pageBackdrop.show(PageRoute.PLUGINS)
        catalogScreenActive = false
        catalogRowRefresh.clear()
        showingSourcePluginManagement = true
        activeTab = RexMeeDestinations.SOURCES
        drawNavigation()
        setToolbar("插件管理", back = { showTab(RexMeeDestinations.SOURCES) })
        content.removeAllViews()
        content.colorScope("plugins")
        homeScroll.scrollTo(0, 0)
        val ui = HubWidgets(this, palette)
        showUnifiedPluginOverview(ui)
        showSitePluginManager(ui)
        showDrivePluginManager(ui)
        ExtensionPluginManagementPanel(this, extensionPackageStore, pluginManager(),
            capabilityDispatcher).show(
            content, ui,
            refresh = { showSourcePluginManagement() },
            showError = { notice(it) }
        )
        // Legacy RSS/WebDAV records are not auto-migrated or silently dropped.
        val oldKinds = listOf(AccountKind.RSS, AccountKind.WEBDAV)
        val legacy = oldKinds.flatMap { store.all(it) }
        if (legacy.isNotEmpty()) {
            content.addView(ui.subheading("旧版配置").apply { setPadding(0, dp(12), 0, dp(8)) })
            
            legacy.forEachIndexed { index, record ->
                val panel = ui.panel().apply {
                    contentDescription = record.name + " · 旧版配置操作"
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        RexMeeDialogs.actions(this@MainActivity, record.name, listOf(
                            RexMeeDialogs.Action("删除旧配置") {
                                confirmDelete(record)
                            }
                        ))
                    }
                    addView(ui.threadLabel(record.name))
                }
                panel.colorKey("legacy:" + record.id)
                content.addView(panel, ui.groupRow(panel, index, legacy.size))
            }
        }
    }

    /** U1 catalog remains read-only; M6-104C renders only useful aggregate counts. */
    private fun showUnifiedPluginOverview(ui: HubWidgets) {
        val catalog = com.rexmee.app.storage.UnifiedPluginCatalog(
            sitePluginStore, drivePluginStore, extensionPackageStore
        ).snapshot()
        val entries = catalog.all()
        val panel = ui.panel().apply {
            contentDescription = "全部插件 · " + entries.size + " · 插件管理操作"
            isClickable = true
            isFocusable = true
            addView(ui.subheading("全部插件 · " + entries.size))
            setOnClickListener {
                RexMeeDialogs.actions(this@MainActivity, "插件管理", listOf(
                    RexMeeDialogs.Action("官方目录") {
                        openTrustedPluginCatalog()
                    },
                    RexMeeDialogs.Action("检查更新") {
                        checkTrustedCatalogUpdates()
                    },
                    RexMeeDialogs.Action("导入插件") {
                        requestUnifiedPluginImport()
                    }
                ))
            }
        }
        val families = listOf(
            com.rexmee.app.core.plugins.PluginFamily.SITE to "站点",
            com.rexmee.app.core.plugins.PluginFamily.DRIVE to "网盘",
            com.rexmee.app.core.plugins.PluginFamily.EXTENSION to "扩展"
        )
        panel.addView(ui.caption(families.joinToString(" · ") { (family, name) ->
            name + " " + catalog.byCategory(family).size
        }).apply { setPadding(0, dp(8), 0, 0) })
        panel.colorKey("plugin-overview")
        content.addView(panel, ui.groupRow(panel, 0, 1, role = GroupRole.ACTION).apply {
            topMargin = dp(12); bottomMargin = dp(12)
        })
    }

    /** APK-authenticated U4a catalog. Listing requires no network or new permission. */
    private fun readTrustedPluginCatalog(): TrustedPluginCatalog =
        assets.open(TrustedPluginCatalog.ASSET_PATH).use { input ->
            TrustedPluginCatalog.parse(input.readBytes())
        }

    /** Opening the existing directory never blocks the UI on network access. */
    private fun openTrustedPluginCatalog() {
        verifiedOnlineCatalog = VerifiedOnlineCatalogCache(this).cached()
        showTrustedPluginCatalog()
        checkTrustedCatalogUpdates()
    }

    /** U4c: obtain and verify a new signed feed, or explicitly report offline state. */
    private fun checkTrustedCatalogUpdates() {
        if (onlineCatalogRefreshBusy || catalogDownloadInProgress) return
        if (!catalogScreenActive) showTrustedPluginCatalog()
        onlineCatalogRefreshBusy = true
        Thread {
            val result = runCatching { VerifiedOnlineCatalogCache(this).refresh() }
            runOnUiThread {
                onlineCatalogRefreshBusy = false
                if (isFinishing || isDestroyed || !catalogScreenActive) return@runOnUiThread
                result.fold(
                    onSuccess = { feed ->
                        verifiedOnlineCatalog = feed
                        showTrustedPluginCatalog()
                        val summary = feed.catalog.updateSummary(pluginManager().snapshot()) { id ->
                            extensionPackageStore.find(id)?.packageHash
                        }
                        showCatalogSummary(summary.updates.size, summary.identityReviews.size)
                    },
                    onFailure = {
                        // Never call a live feed "verified" after a failed signature
                        // or network lookup. A previously verified cached snapshot
                        // is still usable, but is not reported as current.
                        if (verifiedOnlineCatalog == null) {
                            verifiedOnlineCatalog = VerifiedOnlineCatalogCache(this).cached()
                        }
                        showTrustedPluginCatalog()
                        notice("在线目录暂不可用，已显示已验证的" +
                            if (verifiedOnlineCatalog == null) "内置目录" else "缓存目录")
                    }
                )
            }
        }.start()
    }

    internal fun showCatalogSummary(updates: Int, reviews: Int) {
        if (reviews > 0) {
            val prefix = if (updates > 0) "可更新 $updates 项 · " else ""
            RexMeeDialogs.updateStatus(this, "${prefix}身份待核对 $reviews 项", FlowTone.WARNING).show()
        } else if (updates > 0) {
            RexMeeDialogs.updateStatus(this, "可更新 $updates 项", FlowTone.ACTIVE).show()
        } else {
            RexMeeDialogs.updateStatus(this, "已是最新版", FlowTone.DONE).show()
        }
    }

    private fun showTrustedPluginCatalog() {
        val catalog = try {
            verifiedOnlineCatalog?.catalog ?: readTrustedPluginCatalog()
        } catch (e: Exception) {
            notice("插件目录验证失败：" + (e.message ?: "可信目录不可用"))
            return
        }
        pageBackdrop.show(PageRoute.CATALOG)
        showingSourcePluginManagement = true
        catalogScreenActive = true
        activeTab = RexMeeDestinations.SOURCES
        drawNavigation()
        setToolbar("插件目录", back = { showSourcePluginManagement() })
        content.removeAllViews()
        content.colorScope("catalog")
        catalogRowRefresh.clear()
        homeScroll.scrollTo(0, 0)
        val ui = HubWidgets(this, palette)
        val available = pluginManager().snapshot()
        val sections = listOf(
            "sites" to "站点",
            "drives" to "网盘",
            "metadata" to "元数据",
            "samples" to "示例"
        )
        for ((category, name) in sections) {
            val items = catalog.availableEntries.filter { it.category == category }
            if (items.isEmpty()) continue
            content.addView(ui.subheading(name), LinearLayout.LayoutParams(-1, -2).apply {
                if (content.childCount > 0) topMargin = dp(12)
                bottomMargin = dp(12)
            })
            for ((position, item) in items.withIndex()) {
                val card = ui.panel().apply {
                    isClickable = true
                    isFocusable = true
                }
                val line = ui.row()
                val label = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(ui.threadLabel(item.name))
                    addView(ui.caption("v" + item.version).apply {
                        setPadding(0, dp(3), 0, 0)
                    })
                }
                label.minimumHeight = dp(48)
                line.isBaselineAligned = false
                line.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
                fun refreshRow(snapshot: com.rexmee.app.core.plugins.UnifiedPluginRegistry) {
                    val installed = snapshot.find(item.family, item.id)
                    val state = catalog.versionState(item, installed?.version)
                    val originalSameVersion = state == CatalogVersionState.SAME_VERSION &&
                        item.family == PluginFamily.EXTENSION &&
                        extensionPackageStore.find(item.id)?.packageHash != item.sha256
                    val status = when {
                        originalSameVersion -> "身份待核对"
                        state == CatalogVersionState.NOT_INSTALLED -> "未安装"
                        state == CatalogVersionState.UPDATE_AVAILABLE -> "可更新"
                        state == CatalogVersionState.LOCAL_NEWER -> "已安装较新版本"
                        else -> "已安装"
                    }
                    card.contentDescription = item.name + " · " + status
                    card.setOnClickListener {
                        showTrustedCatalogEntry(catalog, item, installed?.version, originalSameVersion)
                    }
                    if (line.childCount > 1) line.removeViewAt(1)
                    line.addView(ui.pill(status, state == CatalogVersionState.UPDATE_AVAILABLE),
                        LinearLayout.LayoutParams(-2, -2))
                }
                refreshRow(available)
                catalogRowRefresh.add(::refreshRow)
                card.addView(line)
                card.colorKey("plugin:" + item.family.name.lowercase(java.util.Locale.ROOT) + ":" + item.id)
                content.addView(card, ui.groupRow(card, position, items.size))
            }
        }
    }

    private fun showTrustedCatalogEntry(
        catalog: TrustedPluginCatalog,
        item: TrustedCatalogEntry,
        installedVersion: String?,
        sameVersionDifferentPackage: Boolean
    ) {
        val state = catalog.versionState(item, installedVersion)
        // The verified proposal is still required before displaying the update offer.
        if (state == CatalogVersionState.UPDATE_AVAILABLE) {
            downloadTrustedCatalogItem(catalog, item)
            return
        }
        val eligible = state == CatalogVersionState.NOT_INSTALLED || sameVersionDifferentPackage
        val labels = if (eligible) arrayOf(
            if (installedVersion == null) "安装插件" else "验证并更新",
            "查看能力"
        ) else arrayOf("查看能力")
        RexMeeDialogs.options(this, item.name, labels) { selected ->
            if (eligible && selected == 0) {
                downloadTrustedCatalogItem(catalog, item)
            } else {
                RexMeeAlertBuilder(this).setTitle(item.name)
                    .setMessage("v" + item.version + " · " + item.capabilities
                        .joinToString("、") { it.id })
                    .show()
            }
        }
    }

    private fun embeddedTrustedCatalogBytes(item: TrustedCatalogEntry): ByteArray {
        val assetPath = item.path.removePrefix("plugins/")
        return assets.open(assetPath).use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                require(output.size() + read <= item.size) {
                    "可信插件包大小不匹配"
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    /** Only signed-feed entries may introduce versions newer than the APK. */
    private fun downloadTrustedCatalogItem(
        catalog: TrustedPluginCatalog,
        item: TrustedCatalogEntry
    ) {
        if (catalogDownloadInProgress) return
        catalogDownloadInProgress = true
        val task = ExecutionProgress(this, "获取插件中", ExecutionStage(item.name + " · v" + item.version))
        val manager = pluginManager()
        val online = verifiedOnlineCatalog?.takeIf { it.catalog === catalog }
        val allowRemote = !catalogRemoteUnavailableThisSession
        Thread {
            val result = runCatching {
                val previewer: (java.io.InputStream) -> UnifiedInstallPreview = { input ->
                    runOnUiThread { task.stage("正在校验插件包…" + item.name) }
                    manager.previewInstall(input, ExtensionInstallOrigin.OFFICIAL_CATALOG)
                }
                if (item.family == PluginFamily.DRIVE && item.id == "quark") {
                    requireNotNull(online) { "请联网刷新官方插件目录后再安装夸克网盘" }
                    val proposal = VerifiedOnlineCatalogInstaller(online).downloadAndPreview(item) { input ->
                        manager.previewOfficialDrive(input, item.sha256)
                    }
                    TrustedCatalogAcquisition(proposal, TrustedCatalogPackageSource.PINNED_REMOTE)
                } else if (item.family == PluginFamily.EXTENSION && item.id == "org.rexmee.media-cleanup") {
                    requireNotNull(online) { "请联网刷新官方插件目录后再安装 Media Cleanup" }
                    TrustedCatalogAcquisition(VerifiedOnlineCatalogInstaller(online).downloadAndPreview(item, previewer),
                        TrustedCatalogPackageSource.PINNED_REMOTE)
                } else if (item.family == PluginFamily.SITE && item.id == "hmxz") {
                    requireNotNull(online) { "请联网刷新官方目录后再安装海绵小站" }
                    TrustedCatalogAcquisition(VerifiedOnlineCatalogInstaller(online).downloadAndPreview(item, previewer),
                        TrustedCatalogPackageSource.PINNED_REMOTE)
                } else if (online != null) {
                    val signedOnlineInstaller = VerifiedOnlineCatalogInstaller(online)
                    try {
                        TrustedCatalogAcquisition(
                            signedOnlineInstaller.downloadAndPreview(item, previewer),
                            TrustedCatalogPackageSource.PINNED_REMOTE)
                    } catch (failure: CatalogTransportUnavailable) {
                        // Offline fallback is allowed only when the signed feed
                        // describes precisely the SAME package already in the APK.
                        // New online-only versions cannot silently become old ones.
                        val embeddedIndex = readTrustedPluginCatalog()
                        val pinned = embeddedIndex.find(item.family, item.id)
                        if (pinned != item) throw failure
                        TrustedCatalogAcquisition(
                            TrustedCatalogInstaller(embeddedIndex).verifyAndPreview(
                                pinned, embeddedTrustedCatalogBytes(pinned), previewer),
                            TrustedCatalogPackageSource.SIGNED_APK)
                    }
                } else {
                    TrustedCatalogInstaller(catalog).acquire(item, embeddedBytes = {
                        embeddedTrustedCatalogBytes(item)
                    }, previewer = previewer, allowRemote = allowRemote)
                }
            }
            runOnUiThread {
                task.close()
                catalogDownloadInProgress = false
                if (!isFinishing && !isDestroyed && catalogScreenActive) {
                    result.fold(
                        onSuccess = { acquired ->
                            if (allowRemote && online == null &&
                                acquired.source == TrustedCatalogPackageSource.SIGNED_APK) {
                                catalogRemoteUnavailableThisSession = true
                            }
                            showTrustedCatalogInstallConfirmation(acquired.proposal)
                        },
                        onFailure = { notice("插件下载或验证失败：" +
                            (it.message ?: "可信包校验失败")) }
                    )
                }
            }
        }.start()
    }

    // Ordinary installs and upgrades remain primary. A change of trust boundary
    // or replacement of installed plugins requires the risk presentation.
    private fun installAction(proposal: UnifiedInstallPreview): ActionRole {
        val risk = when (proposal) {
            is UnifiedInstallPreview.Site -> proposal.preview.replacesInstalledIds.isNotEmpty()
            is UnifiedInstallPreview.Drive -> false
            is UnifiedInstallPreview.Extension ->
                proposal.preview.publisherChange != null || proposal.preview.sourceChange != null
        }
        return if (risk) ActionRole.DANGER else ActionRole.PRIMARY
    }

    private fun StringBuilder.appendSitePluginReplacements(proposal: UnifiedInstallPreview) {
        val replacements = (proposal as? UnifiedInstallPreview.Site)?.preview?.replacesInstalledIds
        if (!replacements.isNullOrEmpty()) {
            append("\n合并旧插件：").append(replacements.sorted().joinToString("、"))
        }
    }

    private fun showTrustedCatalogInstallConfirmation(packageOffer: TrustedCatalogProposal) {
        val proposal = packageOffer.preview
        val recovery = (proposal as? UnifiedInstallPreview.Extension)?.preview?.publisherChange
        val sourceChange = (proposal as? UnifiedInstallPreview.Extension)?.preview?.sourceChange
        val added = when (proposal) {
            is UnifiedInstallPreview.Site ->
                proposal.preview.newCapabilities.map { it.name }
            is UnifiedInstallPreview.Drive -> proposal.addedCapabilities.map {
                when (it) {
                    com.rexmee.app.core.DrivePluginCapability.SHARE_TRANSFER -> "分享转存（写入网盘）"
                    com.rexmee.app.core.DrivePluginCapability.FILE_MOVE -> "移动单个文件（写入网盘）"
                    com.rexmee.app.core.DrivePluginCapability.FOLDER_TRASH -> "清理时将单个目录移入回收站"
                    com.rexmee.app.core.DrivePluginCapability.FILE_RENAME -> "重命名单个文件或目录（写入网盘）"
                    else -> it.name
                }
            }
            is UnifiedInstallPreview.Extension ->
                proposal.preview.newCapabilities.toList()
        }
        val details = buildString {
            append(packageOffer.item.name).append(" · v").append(proposal.version)
            if (proposal.previousVersion != null) {
                append("\n当前版本：v").append(proposal.previousVersion)
            }
            if (packageOffer.item.sample) append("\n示例插件")
            appendSitePluginReplacements(proposal)
            if (proposal is UnifiedInstallPreview.Extension) {
                append("\n来源：").append(proposal.preview.installOrigin.displayName)
                append("\n发布者公钥指纹：\n")
                    .append(proposal.preview.inspected.publisherFingerprint.orEmpty())
                if (sourceChange != null) {
                    append("\n来源变更：").append(sourceChange.oldOrigin.displayName)
                        .append(" → ").append(sourceChange.newOrigin.displayName)
                    append("\n来源变化需要明确确认，不自动更改发布者信任。")
                }
            }
            if (added.isNotEmpty()) append("\n新增能力：").append(added.joinToString("、"))
            if (recovery != null) {
                val crossSigned = (proposal as? UnifiedInstallPreview.Extension)
                    ?.preview?.inspected?.publisherRotation != null
                append("\n发布者身份已变化，必须明确确认")
                append(if (crossSigned) "\n已验证旧发布者交叉签名轮换授权"
                    else "\n已验证 APK 固定的官方历史恢复包")
                append("\n原身份：").append(recovery.oldFingerprint.take(16))
                append("\n新身份：").append(recovery.newFingerprint.take(16))
            }
        }
        val newVersion = proposal.previousVersion?.let {
            com.rexmee.app.storage.PluginVersionPolicy.compare(proposal.version, it) > 0
        } == true
        val title = if (recovery != null &&
                (proposal as? UnifiedInstallPreview.Extension)?.preview?.inspected?.publisherRotation != null)
            "确认已交叉签名的发布者轮换"
        else if (recovery != null) "确认官方身份迁移"
        else if (sourceChange != null) "确认安装来源变更"
        else if (proposal.previousVersion == null) "确认安装插件" else "确认插件更新"
        val action = when {
            recovery != null -> "迁移并安装"
            sourceChange != null -> "确认来源并安装"
            newVersion -> "更新"
            else -> "确认"
        }
        val builder = RexMeeAlertBuilder(this,
            actions = AlertActions(positive = installAction(proposal), negative = ActionRole.SECONDARY, darkPositive = ActionRole.PRIMARY))
        if (newVersion) {
            val risks = buildString {
                if (packageOffer.item.sample) append("示例插件\n")
                appendSitePluginReplacements(proposal)
                if (added.isNotEmpty()) {
                    append("\n新增能力，请核对授权")
                    if (proposal is UnifiedInstallPreview.Drive)
                        append("：").append(added.joinToString("、"))
                }
                if (sourceChange != null) {
                    append("\n来源变更：").append(sourceChange.oldOrigin.displayName)
                        .append(" → ").append(sourceChange.newOrigin.displayName)
                    append("\n来源变化需要明确确认，不自动更改发布者信任。")
                }
                if (recovery != null) {
                    append("\n发布者身份已变化，必须明确确认")
                    append(if ((proposal as? UnifiedInstallPreview.Extension)?.preview?.inspected?.publisherRotation != null)
                        "\n已验证旧发布者交叉签名轮换授权" else "\n已验证 APK 固定的官方历史恢复包")
                    append("\n原身份：").append(recovery.oldFingerprint.take(16))
                    append("\n新身份：").append(recovery.newFingerprint.take(16))
                }
            }.trim()
            val detailText = buildString {
                append("来源：官方目录")
                if (proposal is UnifiedInstallPreview.Extension) {
                    append("\n发布者公钥指纹：\n")
                        .append(proposal.preview.inspected.publisherFingerprint.orEmpty())
                }
                append("\n能力：").append(packageOffer.item.capabilities.joinToString("、") { it.id })
                if (added.isNotEmpty()) append("\n新增能力：").append(added.joinToString("、"))
            }
            builder.setTitle("发现新版本").setView(pluginUpdateBody(this, packageOffer.item.name,
                proposal.version, requireNotNull(proposal.previousVersion), detailText, risks))
        } else builder.setTitle(title).setMessage(details)
        builder.setNegativeButton("取消", null)
            .setPositiveButton(action) { _, _ ->
                try {
                    // U2 repeats preview against its current backing store on commit.
                    val installed = pluginManager().install(
                        proposal, approved = true, approvedPublisherChange = recovery != null,
                        approvedSourceChange = sourceChange != null)
                    if (installed.family == PluginFamily.SITE) {
                        val replacedActive = activeSearchPluginId in installed.replacedSiteIds
                        installed.replacedSiteIds.forEach { onSitePluginChanged(it) }
                        if (replacedActive) activeSearchPluginId = installed.id
                        onSitePluginChanged(installed.id)
                    }
                    if (installed.family == PluginFamily.DRIVE) {
                        capabilityDispatcher.invalidate("drives:" + installed.id)
                    }
                    if (newVersion) {
                        // Rebind the existing visible rows; never rebuild or reset the scroll.
                        val snapshot = pluginManager().snapshot()
                        catalogRowRefresh.forEach { it(snapshot) }
                        android.widget.Toast.makeText(this, "已更新", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        notice("已安装 " + installed.name + " · v" + installed.version)
                        showTrustedPluginCatalog()
                    }
                } catch (e: Exception) {
                    notice("插件安装失败：" + (e.message ?: "状态或签名已变化"))
                }
            }.show()
    }

    /** One SAF entry; classify the selected package by verified manifest content. */
    private fun requestUnifiedPluginImport() {
        notice("请选择 .rxp 插件文件")
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, unifiedPluginImportRequestCode)
    }

    private fun handleUnifiedPluginImport(data: Intent?) {
        val uri = data?.data ?: return
        try {
            val proposal = contentResolver.openInputStream(uri)?.use {
                pluginManager().previewInstall(it)
            } ?: throw IllegalArgumentException("无法读取插件文件")
            val publisherRecovery = (proposal as? UnifiedInstallPreview.Extension)
                ?.preview?.publisherChange
            val sourceChange = (proposal as? UnifiedInstallPreview.Extension)
                ?.preview?.sourceChange
            val sameVersionRecovery = publisherRecovery != null &&
                proposal.previousVersion == proposal.version
            val familyName = when (proposal.family) {
                PluginFamily.SITE -> "来源插件"
                PluginFamily.DRIVE -> "网盘插件"
                PluginFamily.EXTENSION -> "扩展插件"
            }
            val details = buildString {
                append(proposal.name).append(" · v").append(proposal.version)
                    .append("\n").append(familyName)
                if (proposal.previousVersion != null) append("\n当前版本：v")
                    .append(proposal.previousVersion)
                when (proposal) {
                    is UnifiedInstallPreview.Site -> {
                        append("\n网站：").append(proposal.preview.plugin.baseUrl)
                        if (proposal.preview.newCapabilities.isNotEmpty()) {
                            append("\n新增能力：").append(proposal.preview.newCapabilities
                                .joinToString("、") { it.name })
                        }
                        appendSitePluginReplacements(proposal)
                    }
                    is UnifiedInstallPreview.Drive ->
                        append("\n网站：").append(proposal.spec.baseUrl)
                    is UnifiedInstallPreview.Extension -> {
                        append("\n来源：").append(proposal.preview.installOrigin.displayName)
                        if (sourceChange != null) {
                            append("\n来源变更：").append(sourceChange.oldOrigin.displayName)
                                .append(" → ").append(sourceChange.newOrigin.displayName)
                            append("\n来源变化须主动确认，不代表新发布者已得到信任。")
                        }
                        append("\n能力：").append(proposal.preview.inspected.manifest.capabilities
                            .joinToString("、") { it.id })
                        if (proposal.preview.newCapabilities.isNotEmpty()) {
                            append("\n新增能力：").append(proposal.preview.newCapabilities
                                .joinToString("、"))
                        }
                        if (publisherRecovery != null) {
                            append("\n\n发布者身份与已安装版本不同。")
                            val crossSigned =
                                proposal.preview.inspected.publisherRotation != null
                            append(if (crossSigned) "\n旧发布者已签署有效轮换授权。"
                                else "\n此文件已通过 RexMee 内置官方发布包校验。")
                            append("\n确认后原有启用状态不变。")
                            append("\n旧身份：").append(publisherRecovery.oldFingerprint.take(16))
                            append("\n新身份：").append(publisherRecovery.newFingerprint.take(16))
                        } else {
                            append("\n发布者公钥 SHA-256：\n")
                                .append(proposal.preview.inspected.publisherFingerprint.orEmpty())
                        }
                    }
                }
            }
            RexMeeAlertBuilder(this,
                actions = AlertActions(positive = installAction(proposal), negative = ActionRole.SECONDARY, darkPositive = ActionRole.PRIMARY))
                .setTitle(when {
                    sameVersionRecovery -> "确认同版本官方身份恢复"
                    publisherRecovery != null &&
                        (proposal as? UnifiedInstallPreview.Extension)
                            ?.preview?.inspected?.publisherRotation != null ->
                        "确认已交叉签名的发布者轮换"
                    publisherRecovery != null -> "确认官方插件身份迁移"
                    sourceChange != null -> "确认安装来源变更"
                    proposal.previousVersion == null -> "确认安装插件"
                    else -> "确认插件升级"
                })
                .setMessage(details)
                .setNegativeButton("取消", null)
                .setPositiveButton(when {
                    sameVersionRecovery -> "恢复官方身份"
                    publisherRecovery != null -> "迁移并升级"
                    sourceChange != null -> "确认来源并升级"
                    else -> "确认"
                }) { _, _ ->
                    try {
                        val installed = pluginManager().install(proposal, approved = true,
                            approvedPublisherChange = publisherRecovery != null,
                            approvedSourceChange = sourceChange != null)
                        if (installed.family == PluginFamily.SITE) {
                            val switchFromLegacy = activeSearchPluginId in installed.replacedSiteIds
                            installed.replacedSiteIds.forEach { onSitePluginChanged(it) }
                            if (switchFromLegacy) activeSearchPluginId = installed.id
                            onSitePluginChanged(installed.id)
                        }
                        showSourcePluginManagement()
                        notice("已安装 " + installed.name + " · v" + installed.version)
                    } catch (e: Exception) {
                        notice("插件安装失败：" + (e.message ?: "安装校验失败"))
                    }
                }.show()
        } catch (e: Exception) {
            notice("插件导入失败：" + (e.message ?: "无法识别或验证插件文件"))
        }
    }

    /** M6-02A: only added drives appear here. The plugin registry is not the home list. */
    private fun driveHomeItems(): List<DriveHomeItem> = DriveHomeIndex.build(
        drivePluginStore.all(), drivePluginStore.addedIds(),
        store.all(AccountKind.WEB_DRIVE).map { DriveBookmark(it.id, it.name, it.endpoint) }
    )

    private fun showDriveHome() {
        pageBackdrop.show(PageRoute.DRIVES)
        val ui = HubWidgets(this, palette)
        val items = driveHomeItems()

        if (items.isEmpty()) {
            val panel = ui.panel()
            panel.addView(ui.subheading("还没有添加网盘"))
            if (drivePluginStore.find("quark") == null) {
                panel.addView(ui.action("官方目录", ActionRole.ORDINARY) { openTrustedPluginCatalog() },
                    LinearLayout.LayoutParams(-1, dp(48)))
            }
            content.addView(panel, LinearLayout.LayoutParams(-1, -2))
            return
        }
        items.forEachIndexed { index, item ->
            val panel = ui.panel().apply {
                contentDescription = "${item.name}，查看网盘详情"
                isClickable = true
                isFocusable = true
                setOnClickListener { showDriveDetail(item) }
            }
            val row = ui.row()
            row.addView(ui.objectIcon(com.rexmee.app.R.drawable.ms_cloud), ui.objectIconParams())
            val body = column()
            body.addView(ui.threadLabel(item.name))
            body.addView(ui.caption(item.domain).apply { setPadding(0, dp(5), 0, 0) })
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            val plugin = item.pluginId?.let { drivePluginStore.find(it) }
            // A website login is not proof that RexMee can read files or capacity.
            row.addView(ui.pill(if (plugin != null && !drivePluginStore.isEnabled(plugin.id)) "未启用" else "已添加"))
            val arrow = OpticalFoldIndicator(this,palette.secondaryText,true,com.rexmee.app.R.drawable.ms_chevron_right)
            row.addView(arrow,arrow.foldIndicatorParams())
            panel.addView(row)
            panel.colorKey(item.pluginId?.let { "plugin:drive:$it" } ?: "drive:" + (item.recordId ?: item.website))
            content.addView(panel, ui.groupRow(panel, index, items.size))
        }
    }

    private fun showAddDriveMenu() {
        val existing = driveHomeItems().mapNotNull { it.pluginId }.toSet()
        val available = drivePluginStore.all().filter { it.id !in existing }
        val choices = available.map { "添加 ${it.name}" } +
            listOf("导入网盘插件（.rxp）", "添加自定义网页入口")
        RexMeeDialogs.options(this, "添加网盘", choices.toTypedArray(),
            keys = available.map { "plugin:drive:" + it.id } + listOf("operation:import-drive", "operation:custom-drive")) { which ->
            when {
                which < available.size -> {
                    val plugin = available[which]
                    drivePluginStore.setAdded(plugin.id, true)
                    showTab(RexMeeDestinations.DRIVES)
                }
                which == available.size -> requestUnifiedPluginImport()
                else -> addWebsiteDialog(AccountKind.WEB_DRIVE)
            }
        }
    }

    /** Shared toolbar and Android Back: parent folder first, drive home at root. */
    private fun navigateDriveBack() {
        if (activeDriveDetail == null) return
        if (activeQuarkBrowser?.back() != true) showTab(RexMeeDestinations.DRIVES)
    }

    /** Keep the native folder stack, title and one-line search action in sync. */
    private fun updateDriveFolderToolbar(item: DriveHomeItem, title: String, root: Boolean) {
        setToolbar(item.name,
            back = { navigateDriveBack() },
            actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
            actionLabel = "网盘操作") { showDriveActions(item) }
        if (!root) toolbarTitle.rootAction {
            if (!floatingSearch.isExpanded) activeQuarkBrowser?.returnToRoot()
        }
        floatingSearch.configure(RexMeeFloatingSearch.Spec(
            placeholder = "搜索整个网盘",
            initialQuery = activeQuarkBrowser?.floatingSearchQuery().orEmpty(),
            submit = { keyword -> activeQuarkBrowser?.searchFromFloating(keyword) }
        ))
    }

    /** Native detail shell, never an HTML mirror. File operations require a provider. */
    private fun showDriveDetail(item: DriveHomeItem) {
        pageBackdrop.show(PageRoute.DRIVE_ROOT)
        activeQuarkVerificationStatus = null
        activeQuarkBrowser?.dispose()
        activeQuarkBrowser = null
        quarkWebReadGeneration++
        quarkWebReadBusy = false
        endQuarkVerifyBusy()
        floatingSearch.configure(null)
        val ui = HubWidgets(this, palette)
        activeDriveDetail = item
        setToolbar(item.name,
            back = { navigateDriveBack() },
            actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
            actionLabel = "网盘操作") { showDriveActions(item) }
        content.removeAllViews()
        content.colorScope("drive:" + (item.pluginId ?: item.website))
        homeScroll.scrollTo(0, 0)
        val isQuark = item.pluginId == "quark" ||
            com.rexmee.app.core.DriveWebLoginPolicy.isQuarkDriveUrl(item.website)
        if (isQuark) {
            // One flat content surface: no domain, duplicate heading or rounded card.
            val nativeBrowser = QuarkNativeBrowserPanel(this, ui, {
                item.pluginId?.let { drivePluginStore.isEnabled(it) } ?: true
            }, palette, readFolder = ::readQuarkPluginFolder,
                searchDrive = { query, page, cookie, ua ->
                    readQuarkPluginSearch(HostCapabilityInput.DriveSearch(query, page)) { pageSize ->
                        QuarkCloudSearch.search(query, page, cookie, ua, pageSize)
                    }
                },
                resolveSearchPath = { folderId, cookie, ua ->
                    readQuarkPluginSearch(HostCapabilityInput.DriveSearchPath(folderId)) {
                        QuarkCloudSearch.folderPath(folderId, cookie, ua)
                    }
                },
                onBusyChanged = loadingSink(),
                rootTitle = item.name,
                onBrowsePageChanged = { route -> if (activeDriveDetail == item) pageBackdrop.show(route) },
                onFolderChanged = { folderTitle, root ->
                    if (activeDriveDetail == item) {
                        updateDriveFolderToolbar(item, folderTitle, root)
                        homeScroll.scrollTo(0, 0)
                    }
                })
            activeQuarkBrowser = nativeBrowser
            content.addView(nativeBrowser.view, LinearLayout.LayoutParams(-1, -2))
            val statusLabel = ui.caption("")
            activeQuarkVerificationStatus = statusLabel
            content.addView(statusLabel)
            nativeBrowser.loadRoot()
        } else {
            val panel = ui.panel()
            panel.addView(ui.caption(item.domain).apply { setPadding(0, dp(2), 0, dp(12)) })
            panel.addView(ui.subheading("官方网站"))
            panel.addView(ui.action("打开官网 / 登录", ActionRole.PRIMARY) {
                openDriveOfficialWebsite(item, external = false)
            }, LinearLayout.LayoutParams(-1, dp(48)))
            panel.addView(ui.action("系统浏览器打开官网", if (palette.darkTheme) ActionRole.ORDINARY else ActionRole.SECONDARY) {
                openDriveOfficialWebsite(item, external = true)
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
            content.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        }
    }

    private fun readQuarkPluginFolder(folderId: String, page: Int, cookie: String?,
                                      userAgent: String?): com.rexmee.app.core.QuarkDrivePage {
        val capability = UnifiedPluginCapability("drive.folder.list")
        val ticket = try {
            capabilityDispatcher.beginTyped(HostCapabilityRequest(
                capability = capability,
                providerKey = "drives:quark",
                hostPermissions = setOf(HostPermission.DRIVE_FOLDER_READ)
            ), HostCapabilityInput.DriveFolder(folderId, page))
        } catch (error: HostDispatchException) {
            val message = when (error.code) {
                HostDispatchError.NOT_ENABLED -> "夸克网盘插件已停用"
                HostDispatchError.NO_PROVIDER, HostDispatchError.UNSUPPORTED ->
                    "目录浏览需要新版夸克网盘插件，请从官方插件目录安装或更新。"
                else -> throw error
            }
            throw HostDispatchException(error.code, message)
        }
        try {
            val spec = drivePluginStore.find("quark")
            val pageSize = spec?.folderPageSize
            if (pageSize == null || spec?.version != ticket.invocation.version ||
                !capabilityDispatcher.isCurrent(ticket.invocation)) {
                throw HostDispatchException(HostDispatchError.STALE, "目录插件已变化，请刷新")
            }
            val result = com.rexmee.app.core.QuarkDriveBrowser.listFolder(folderId, page, cookie,
                userAgent, pageSize)
            capabilityDispatcher.completeTyped(ticket, HostCapabilityOutput.Acknowledged(capability.id))
            return result
        } finally {
            capabilityDispatcher.cancelTyped(ticket)
        }
    }

    private fun <T> readQuarkPluginSearch(input: HostCapabilityInput, read: (Int) -> T): T {
        val capability = UnifiedPluginCapability("drive.file.search")
        val ticket = try {
            capabilityDispatcher.beginTyped(HostCapabilityRequest(
                capability = capability,
                providerKey = "drives:quark",
                hostPermissions = setOf(HostPermission.DRIVE_SEARCH_READ)
            ), input)
        } catch (error: HostDispatchException) {
            val message = when (error.code) {
                HostDispatchError.NOT_ENABLED -> "夸克网盘插件已停用"
                HostDispatchError.NO_PROVIDER, HostDispatchError.UNSUPPORTED ->
                    "全盘搜索需要新版夸克网盘插件，请从官方插件目录安装或更新。"
                else -> throw error
            }
            throw HostDispatchException(error.code, message)
        }
        try {
            val spec = drivePluginStore.find("quark")
            val pageSize = spec?.searchPageSize
            if (pageSize == null || spec.version != ticket.invocation.version ||
                !capabilityDispatcher.isCurrent(ticket.invocation)) {
                throw HostDispatchException(HostDispatchError.STALE, "搜索插件已变化，请刷新")
            }
            if (spec.folderListing == null || spec.cloudSearch == null) throw HostDispatchException(
                HostDispatchError.UNSUPPORTED, QuarkCloudSearch.PLUGIN_REQUIRED)
            val result = read(pageSize)
            capabilityDispatcher.completeTyped(ticket, HostCapabilityOutput.Acknowledged(capability.id))
            return result
        } finally {
            capabilityDispatcher.cancelTyped(ticket)
        }
    }

    private fun showDriveActions(item: DriveHomeItem) {
        val plugin = item.pluginId?.let { drivePluginStore.find(it) }
        val isQuark = plugin?.id == "quark" ||
            com.rexmee.app.core.DriveWebLoginPolicy.isQuarkDriveUrl(item.website)
        val choices = mutableListOf<String>()
        val commands = mutableListOf<() -> Unit>()
        fun option(label: String, action: () -> Unit) {
            choices.add(label)
            commands.add(action)
        }
        if (isQuark) {
            option("打开夸克电脑版 / 登录") {
                openDriveOfficialWebsite(item, external = false)
            }
            option("验证网页版文件读取（只读）") {
                verifyQuarkWebRead(item)
            }
            option("转存夸克分享链接") {
                promptQuarkTransfer()
            }
        }
        if (plugin != null) {
            option(if (drivePluginStore.isEnabled(plugin.id))
                "停用网盘插件" else "启用网盘插件") {
                drivePluginStore.setEnabled(plugin.id, !drivePluginStore.isEnabled(plugin.id))
                capabilityDispatcher.invalidate("drives:" + plugin.id)
                showDriveDetail(item)
            }
        }
        option("从首页移除") { confirmRemoveDrive(item) }
        RexMeeDialogs.options(this, item.name, choices.toTypedArray()) { which ->
            commands[which].invoke()
        }
    }

    // Block duplicate direct submissions while the current operation is active.
    private var directQuarkTransferBusy = false

    internal fun transferChoice(title: String, description: String, payload: String,
                                preview: (String) -> Unit) =
        RexMeeDialogs.Action(title, description) { preview(payload) }

    private fun directQuarkShareTransfer(raw: String) {
        if (directQuarkTransferBusy) return
        val provider = beginQuarkTransfer() ?: return
        directQuarkTransferBusy = true
        val busy = loadingSink()
        busy(true)
        val transfer = QuarkDirectTransfer(this, palette, provider)
        transfer.onLoading = busy
        fun release() {
            directQuarkTransferBusy = false
            busy(false)
        }
        try { transfer.start(raw, ::release) }
        catch (_: Exception) {
            provider.close()
            release()
            notice("未能准备转存")
        }
    }
    private fun beginQuarkTransfer(): QuarkTransferProvider? = try {
        QuarkTransferProvider.begin(capabilityDispatcher)
    } catch (error: HostDispatchException) {
        notice(if (error.code == HostDispatchError.NOT_ENABLED) "夸克网盘插件已停用"
            else "请在官方插件目录安装或更新夸克网盘插件")
        null
    }

    private fun openQuarkShareTransfer(raw: String, provider: QuarkTransferProvider) {
        QuarkTransferDialog(this, palette, provider).show(raw)
    }

    private fun promptQuarkTransfer() {
        val input = flatTextInput(this, palette).apply {
            hint = com.rexmee.app.core.QuarkDriveBrowser.currentSpec()?.webSession?.let {
                it.loginUrl.removeSuffix("/") + it.sharePrefix + "..."
            } ?: "夸克分享链接"
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_URI
            filters = arrayOf(android.text.InputFilter.LengthFilter(2048))
        }
        RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("转存夸克分享")
                        .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("预览") { _, _ ->
                val provider = beginQuarkTransfer() ?: return@setPositiveButton
                openQuarkShareTransfer(input.text.toString(), provider)
            }
            .show()
    }

    private fun verifyQuarkWebRead(item: DriveHomeItem) {
        val statusLabel = activeQuarkVerificationStatus ?: return
        val current = item.pluginId?.let { drivePluginStore.find(it) }
        if (current != null && !drivePluginStore.isEnabled(current.id)) {
            notice("夸克插件未启用")
        } else if (!quarkWebReadBusy) {
            // CookieManager must be accessed on the UI/WebView thread.
            // Never substitute cookies from pan.quark.cn for this API host.
            val expected = com.rexmee.app.core.QuarkDriveBrowser.currentSpec()
            val (cookie, ua) = DriveWebCredentials.capture(this, expected)
            val generation = ++quarkWebReadGeneration
            quarkWebReadBusy = true
            quarkVerifyBusySink = loadingSink().also { it(true) }
            statusLabel.text = ""
            Thread {
                val result = try {
                    com.rexmee.app.core.QuarkWebSessionReader.probe(cookie, ua, expected)
                } catch (_: Exception) { null }
                runOnUiThread {
                    if (generation == quarkWebReadGeneration) {
                        quarkWebReadBusy = false
                        endQuarkVerifyBusy()
                    }
                    if (generation == quarkWebReadGeneration && !isFinishing && !isDestroyed &&
                        activeDriveDetail == item) {
                        statusLabel.text = if (result == null)
                            "网盘只读验证失败，请检查网络并重试。"
                        else when (result.status) {
                            com.rexmee.app.core.QuarkWebReadStatus.VERIFIED_READ ->
                                "网页版文件读取成功（非官方 OAuth 授权）。本页 ${result.pageCount} 项" +
                                    (result.totalCount?.let { "，目录总计 ${it} 项" } ?: "") +
                                    (if (result.sampleNames.isNotEmpty())
                                        "\n示例：" + result.sampleNames.joinToString("、")
                                     else "，目录为空") +
                                    "\n此结果不代表已获得转存权限。"
                            com.rexmee.app.core.QuarkWebReadStatus.PLUGIN_UNAVAILABLE -> com.rexmee.app.core.QuarkDriveBrowser.PLUGIN_REQUIRED
                            com.rexmee.app.core.QuarkWebReadStatus.NO_DOMAIN_COOKIE ->
                                "未获取到适用于 drive-pc.quark.cn 的登录 Cookie。请先在 RexMee 内登录夸克电脑版后重试；不会复制其他域名的 Cookie。"
                            com.rexmee.app.core.QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE ->
                                "当前 WebView 无法提供电脑版标识，已停止验证。"
                            com.rexmee.app.core.QuarkWebReadStatus.LOGIN_REQUIRED ->
                                "网页文件接口要求重新登录或拒绝当前会话，请检查夸克电脑版登录状态。"
                            com.rexmee.app.core.QuarkWebReadStatus.REJECTED ->
                                "夸克接口未认可此次请求；不能据此认定文件读取已授权。"
                            com.rexmee.app.core.QuarkWebReadStatus.HTTP_FAILURE ->
                                "夸克文件接口返回 HTTP ${result.httpStatus ?: 0}，未取得读取权限。"
                            com.rexmee.app.core.QuarkWebReadStatus.UNEXPECTED_RESPONSE ->
                                "夸克返回的数据不是受支持的文件列表，验证未通过。"
                            com.rexmee.app.core.QuarkWebReadStatus.NETWORK_FAILURE ->
                                "网络或 HTTPS 请求失败，未取得读取验证。"
                        }
                    }
                }
            }.start()
        }
    }

    private fun confirmRemoveDrive(item: DriveHomeItem) {
        RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("移除 ${item.name}")
            .setMessage("仅从 RexMee 网盘首页移除。不会注销官网账号、清除 Cookie 或删除网盘文件。")
            .setNegativeButton("取消", null)
            .setPositiveButton("移除") { _, _ ->
                item.recordId?.let { store.remove(it) }
                item.pluginId?.let { drivePluginStore.setAdded(it, false) }
                showTab(RexMeeDestinations.DRIVES)
            }.show()
    }

    /** Explicitly invoked login within RexMee; not a background authorization check. */
    private fun showSourceAuthentication(
        name: String, sourceUrl: String, loginUrl: String? = null,
        sourcePluginId: String? = null,
        onContinue: (() -> Unit)? = null
    ) {
        val plugin = sourcePluginId?.let { id ->
            val registry = sitePluginStore.registry()
            registry.find(id)?.takeIf {
                registry.isEnabled(id) && it.tabbedShares != null &&
                    it.baseUrl.trimEnd('/') == sourceUrl.trimEnd('/')
            }
        }
        val resolveShare: ((String, String) -> SiteShareUrlDecoder.Resolved?)? = plugin?.let { source ->
            resolve@{ pageUrl, linkUrl ->
                val share = SiteShareUrlDecoder.resolveFromDetail(source, pageUrl, linkUrl)
                    ?: return@resolve null
                val registry = sitePluginStore.registry()
                if (!registry.isEnabled(source.id) || registry.find(source.id) != source) return@resolve null
                val capability = LegacyPluginCapabilities.site(SitePluginCapability.SHARE_EXTRACT.name)
                try {
                    capabilityDispatcher.authorizeTyped(HostCapabilityRequest(
                        capability = capability,
                        providerKey = "sites:" + source.id,
                        hostPermissions = setOf(HostPermission.SITE_BROWSE),
                        userInitiated = true
                    ), HostCapabilityInput.Site(source.id, capability.id))
                    share
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        SourceAuthDialog(this).show(name, sourceUrl, loginUrl, onContinue, resolveShare = resolveShare)
    }

    /**
     * The WEB_LOGIN operation only opens the official website. WebView is
     * opened solely after the user taps the button and shares this app's
     * existing WebView cookies. Only Quark enforces desktop-only; other drives keep fallback.
     */
    private fun openDriveOfficialWebsite(item: DriveHomeItem, external: Boolean) {
        val plugin = item.pluginId?.let { drivePluginStore.find(it) }
        if (plugin != null && !drivePluginStore.isEnabled(plugin.id)) {
            notice("网盘插件尚未启用，请先在右上角菜单启用")
            return
        }
        val quarkDesktopOnly = item.pluginId == "quark" ||
            DriveWebLoginPolicy.isQuarkDriveUrl(item.website) ||
            DriveWebLoginPolicy.isQuarkDriveUrl(plugin?.baseUrl)
        val drive = if (quarkDesktopOnly) {
            com.rexmee.app.core.QuarkDriveBrowser.currentSpec()?.takeIf { it == plugin } ?: run {
                notice(com.rexmee.app.core.QuarkDriveBrowser.PLUGIN_REQUIRED)
                return
            }
        } else null
        val url = if (quarkDesktopOnly) requireNotNull(drive?.webSession).loginUrl
            else plugin?.baseUrl ?: item.website
        try {
            if (plugin != null) {
                // WEB_LOGIN grants website opening only; not Quark file APIs,
                // cookies, credential export or cloud write capabilities.
                capabilityDispatcher.authorizeTyped(HostCapabilityRequest(
                    capability = UnifiedPluginCapability("drive.website.login"),
                    providerKey = "drives:" + plugin.id,
                    hostPermissions = setOf(HostPermission.DRIVE_WEB_LOGIN),
                    userInitiated = true
                ), HostCapabilityInput.DriveWebsite(url))
            }
            val uri = java.net.URI(url)
            require(uri.scheme.equals("https", true) &&
                !uri.host.isNullOrBlank() && uri.host.contains('.') &&
                uri.port == -1 && uri.userInfo == null) {
                "仅支持 HTTPS 官网地址"
            }
            if (quarkDesktopOnly && drive?.webSession?.permits(uri.toASCIIString()) != true) {
                notice("夸克移动版入口已加入黑名单")
                return
            }
            if (external) {
                if (quarkDesktopOnly) {
                    notice("夸克仅允许应用内电脑版，已禁用无法保证桌面 UA 的系统浏览器入口")
                    return
                }
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri.toASCIIString())))
            } else {
                // Quark is desktop-only from the first load; other sites retain mobile defaults.
                // Closing the dialog never marks drive file authorization as granted.
                SourceAuthDialog(this).show(item.name, uri.toASCIIString(),
                    drive = drive)
            }
        } catch (e: Exception) {
            notice("无法打开官网：${e.message ?: "未找到可用的网页应用"}")
        }
    }

    /** Plugin changes invalidate in-memory resource state; do not keep old rules in a live check. */
    /**
     * Reuse SitePluginRuntime tickets for WebView callback epochs, but authorize
     * the explicit legacy site adapter through U3 first. The host owns the grant.
     */
    /** Explicit site selection survives restart only for the same verified provider identity. */
    private fun chooseSearchProvider(id: String): Boolean = try {
        providerPreferences.select(UnifiedPluginCapability("site.search.navigate"), "sites:" + id)
        selectionBeforeDiscoverySearch = null
        activeSearchPluginId = id
        siteSelectionNeedsReview = false
        true
    } catch (e: Exception) {
        notice(e.message ?: "来源选择保存失败")
        false
    }

    private fun beginAuthorizedSiteAction(id: String, action: SitePluginAction):
        com.rexmee.app.core.SitePluginTicket {
        val permission = if (action == SitePluginAction.REPLY)
            HostPermission.SITE_REPLY else HostPermission.SITE_BROWSE
        val capability = LegacyPluginCapabilities.site(action.capability.name)
        capabilityDispatcher.authorizeTyped(HostCapabilityRequest(
            capability = capability,
            providerKey = "sites:" + id,
            hostPermissions = setOf(permission),
            userInitiated = action == SitePluginAction.REPLY
        ), HostCapabilityInput.Site(id, capability.id))
        return sitePluginRuntime.begin(id, action)
    }

    private fun onSitePluginChanged(id: String) {
        capabilityDispatcher.invalidate("sites:" + id)
        sitePluginRuntime.invalidate(id)
        if (id == "hmxz" && activeSearchPluginId.isEmpty() && sitePluginStore.registry().isEnabled(id)) {
            val saved = providerPreferences.resolve(UnifiedPluginCapability("site.search.navigate"))
            if (saved.registryKey == "sites:hmxz" && saved.status == HostProviderSelectionStatus.READY ||
                saved.status == HostProviderSelectionStatus.NONE && sitePluginStore.defaultPluginId() == id) {
                activeSearchPluginId = id
                siteSelectionNeedsReview = false
            }
        }
        if (activeSearchPluginId == id) {
            stopSiteDetailCheck()
            closeBrowser()
            siteItems = emptyList()
            siteChecked.clear()
            siteDetailId = null
            siteStatus = ""
            val remembered = providerPreferences.resolve(
                UnifiedPluginCapability("site.search.navigate"))
            if (remembered.status == HostProviderSelectionStatus.REVIEW_REQUIRED) {
                activeSearchPluginId = ""
                siteSelectionNeedsReview = true
            } else if (!sitePluginStore.registry().isEnabled(id)) {
                activeSearchPluginId = sitePluginStore.defaultPluginId()
            }
        }
    }

    @Deprecated("Android SAF result compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == diagnosticExportRequestCode) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null &&
                RexMeeDiagnostics.unlocked()) {
                Thread {
                    val message = try {
                        contentResolver.openOutputStream(uri, "w")?.use {
                            RexMeeDiagnostics.exportTo(it)
                        } ?: throw IllegalStateException("文件输出流不可用")
                        RexMeeDiagnostics.record("diagnostics", "export-success")
                        "诊断日志已导出"
                    } catch (e: Exception) {
                        RexMeeDiagnostics.error("diagnostics", "export-failed", e)
                        "导出失败：" + e.javaClass.simpleName
                    }
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed)
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                }.start()
            }
            return
        }
        if (resultCode == RESULT_OK &&
            (requestCode == unifiedPluginImportRequestCode ||
                requestCode in legacyPluginImportRequestCodes)) {
            handleUnifiedPluginImport(data)
        }
    }

    /** Drive plugin cards open their own action menus. */
    private fun showDrivePluginManager(ui: HubWidgets) {
        content.addView(ui.subheading("网盘插件"),
            LinearLayout.LayoutParams(-1, dp(48)))
        val added = drivePluginStore.addedIds()
        val cards = mutableListOf<LinearLayout>()
        drivePluginStore.all().forEach { spec ->
            val enabled = drivePluginStore.isEnabled(spec.id)
            val card = ui.pluginCard(spec.name, spec.version, enabled,
                com.rexmee.app.R.drawable.ms_cloud) {
                showDrivePluginActions(spec.id)
            }
            card.colorKey("plugin:drive:" + spec.id)
            cards.add(card)
        }
        cards.forEachIndexed { position, card ->
            content.addView(card, ui.groupRow(card, position, cards.size))
        }
    }

    private fun showDrivePluginActions(id: String) {
        val spec = drivePluginStore.find(id) ?: return
        val enabled = drivePluginStore.isEnabled(id)
        val added = id in drivePluginStore.addedIds()
        val manager = pluginManager()
        val actions = mutableListOf<RexMeeDialogs.Action>()
        fun add(label: String, action: () -> Unit) {
            actions.add(RexMeeDialogs.Action(label, action))
        }

        add(if (enabled) "停用" else "启用") {
            try {
                manager.setEnabled(PluginFamily.DRIVE, id, !enabled)
                capabilityDispatcher.invalidate("drives:" + id)
                showSourcePluginManagement()
            } catch (e: Exception) { notice(e.message ?: "网盘插件状态更新失败") }
        }
        add(if (added) "从网盘首页移除" else "添加到网盘首页") {
            try {
                manager.setDriveHomeAdded(id, !added)
                showSourcePluginManagement()
            } catch (e: Exception) { notice(e.message ?: "网盘首页状态更新失败") }
        }
        add("卸载") {
            RexMeeAlertBuilder(this,
                actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("卸载网盘插件")
                .setMessage("卸载 " + spec.name + " 的本地插件？")
                .setNegativeButton("取消", null)
                .setPositiveButton("卸载") { _, _ ->
                    try {
                        manager.uninstall(PluginFamily.DRIVE, id)
                        capabilityDispatcher.invalidate("drives:" + id)
                        showSourcePluginManagement()
                    } catch (e: Exception) { notice(e.message ?: "网盘插件卸载失败") }
                }.show()
        }
        RexMeeDialogs.actions(this, spec.name, actions)
    }

    private fun showSitePluginManager(ui: HubWidgets) {
        val registry = sitePluginStore.registry()
        content.addView(ui.subheading("来源插件"),
            LinearLayout.LayoutParams(-1, dp(48)))
        val plugins = registry.all().toList()
        plugins.forEachIndexed { position, spec ->
            val card = ui.pluginCard(spec.name, spec.version,
                registry.isEnabled(spec.id), com.rexmee.app.R.drawable.ms_language) {
                showSitePluginActions(spec.id)
            }
            card.colorKey("plugin:site:" + spec.id)
            content.addView(card, ui.groupRow(card, position, plugins.size))
        }
    }

    private fun showSitePluginActions(id: String) {
        val registry = sitePluginStore.registry()
        val spec = registry.find(id) ?: return
        val actions = mutableListOf<RexMeeDialogs.Action>()
        fun add(label: String, action: () -> Unit) {
            actions.add(RexMeeDialogs.Action(label, action))
        }

        add("登录") { showSourceAuthentication(spec.name, spec.baseUrl, sourcePluginId = spec.id) }
        if (registry.isEnabled(spec.id) &&
            com.rexmee.app.core.SitePluginAction.SEARCH in sitePluginRuntime.supported(spec.id)) {
            add("搜索") {
                if (chooseSearchProvider(spec.id)) {
                    discoveryMode = false
                    showTab(RexMeeDestinations.SEARCH)
                }
            }
        }
        val enabled = registry.isEnabled(spec.id)
        add(if (enabled) "停用" else "启用") {
            try {
                pluginManager().setEnabled(PluginFamily.SITE, spec.id, !registry.isEnabled(spec.id))
                onSitePluginChanged(spec.id)
                showSourcePluginManagement()
            } catch (e: Exception) { notice(e.message ?: "更新插件状态失败") }
        }
        add("卸载") {
            RexMeeAlertBuilder(this,
                actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("卸载来源插件")
                .setMessage("卸载 " + spec.name + " 的本地插件配置？不会清除网站 Cookie 和收藏网址。")
                .setNegativeButton("取消", null)
                .setPositiveButton("卸载") { _, _ ->
                    try {
                        pluginManager().uninstall(PluginFamily.SITE, spec.id)
                        onSitePluginChanged(spec.id)
                        showSourcePluginManagement()
                    } catch (e: Exception) { notice(e.message ?: "卸载失败") }
                }.show()
        }
        RexMeeDialogs.actions(this, spec.name, actions)
    }

    private fun addWebsiteDialog(kind: AccountKind) {
        val box = column().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(muted("显示名称"))
        val name = flatTextInput(this, palette).apply {
            hint = if (kind == AccountKind.WEB_SOURCE) "例如：我的来源" else "例如：我的网盘"
            isSingleLine = true
        }
        box.addView(name)
        box.addView(muted("网站地址（HTTPS）"))
        val address = flatTextInput(this, palette).apply {
            hint = "https://example.com"
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        box.addView(address)
        val dialog = RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setTitle(if (kind == AccountKind.WEB_SOURCE) "添加来源" else "添加网盘")
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton("取消", null)
            .setPositiveButton("添加", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val n = name.text.toString().trim()
                    require(n.isNotBlank() && n.length <= 100) { "请输入不超过 100 字的名称" }
                    val url = WebUrlPolicy.normalize(address.text.toString())
                    store.add(kind, n, url, "", AuthMode.NONE, "")
                    dialog.dismiss()
                    showTab(if (kind == AccountKind.WEB_SOURCE) RexMeeDestinations.SOURCES else RexMeeDestinations.DRIVES)
                    // No browser launch: added sources remain visible in RexMee native cards.
                } catch (e: Exception) {
                    notice(e.message ?: "添加网站失败")
                }
            }
        }
        dialog.show()
    }

    private fun confirmDelete(record: AccountRecord) {
        RexMeeAlertBuilder(this,
            actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY))
            .setTitle("删除收藏")
            .setMessage("确定删除 ${record.name} 吗？不会清除浏览器 Cookie，也不会删除网站账号。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                if (store.remove(record.id)) showTab(activeTab)
            }.show()
    }

    private fun openBrowser(
        address: String, siteSearch: Boolean = false, siteThread: Boolean = false,
        quickReplyChoice: Int? = null
    ) {
        if (!siteSearch && !siteThread) {
            notice("该站点没有可用的原生操作适配器")
            return
        }
        val url = try { WebUrlPolicy.normalize(address) } catch (e: Exception) {
            notice(e.message ?: "网址无效")
            return
        }
        stopSiteDetailCheck()
        closeBrowser()
        if (siteSearch || siteThread) {
            siteBrowserBusySink = loadingSink().also { it(true) }
        }
        val request = ++siteRequest
        val browserRequest = request
        val threadPlugin = sitePluginStore.registry().find(activeSearchPluginId)
        val browserTicket = if (siteSearch || siteThread) try {
            beginAuthorizedSiteAction(activeSearchPluginId,
                if (siteSearch) SitePluginAction.SEARCH else SitePluginAction.THREAD)
        } catch (_: IllegalArgumentException) { null } else null
        val threadReadRules = readPluginRules()
        val threadReplyRules = replyPluginRules()
        val threadBase = threadPlugin?.baseUrl.orEmpty()
        fun currentThreadId(raw: String?): String? =
            if (siteThread) threadReadRules?.threadId(threadBase, raw) else null
        val requestedThreadId = currentThreadId(url)
        var pendingQuickReply = quickReplyChoice
        var siteFormVisible = false
        var checkingThread = false
        var replySubmitted = false
        var formSearchAttempted = false
        var promptedForLogin = false
        val interruptedUrl = url
        val interruptedSourceId = activeSearchPluginId
        // Keep RexMee's native screens visible while the site plugin's DOM rules
        // execute in a bounded, offscreen WebView behind the opaque app shell.
        home.visibility = View.VISIBLE
        browser.visibility = View.VISIBLE
        browser.removeAllViews()
        val view = WebView(this)
        webView = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            // Do not grant downloads, direct filesystem access, or implicit authentication.
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.webChromeClient = WebChromeClient()
        fun requestSiteLogin(loginUrl: String) {
            if (promptedForLogin || webView !== view || request != siteRequest) return
            promptedForLogin = true
            siteStatus = "当前操作需要登录：请先完成站点认证"
            closeBrowser()
            showSourceAuthentication(threadPlugin?.name ?: activePluginName(), threadBase, loginUrl) {
                if (!isFinishing && !isDestroyed && activeSearchPluginId == interruptedSourceId) {
                    siteStatus = "认证步骤结束，重新检查…"
                    if (siteThread && requestedThreadId != null) retrySiteDetailCheck(requestedThreadId)
                    else openBrowser(interruptedUrl, siteSearch = siteSearch, siteThread = siteThread,
                        quickReplyChoice = null)
                }
            }
        }
        fun finishThread(reason: String, refresh: Boolean = false) {
            if (webView !== view || request != siteRequest || isFinishing || isDestroyed) return
            closeBrowser()
            if (activeTab == RexMeeDestinations.SEARCH && activeSearchPluginId == interruptedSourceId) {
                siteItems.find { it.hit.id == requestedThreadId }?.let {
                    if (refresh) siteChecked.remove(checkedKey(it.hit.id))
                    showResourceDetail(it)
                }
            }
            if (reason.isNotBlank()) notice(reason)
        }
        fun stateOf(encoded: String?): String = runCatching {
            JSONObject(JSONTokener(encoded ?: "").nextValue() as String).getString("state")
        }.getOrDefault("ERROR")

        val guidance = RexMeeTextView(this)
        fun presentForm(id: String, choice: Int, read: SiteReadRules, reply: SiteReplyRules) {
            view.evaluateJavascript(reply.inspectFormJs(threadBase, read, id)) inspect@{ raw ->
                if (webView !== view || request != siteRequest || currentThreadId(view.url) != id) return@inspect
                val check = stateOf(raw)
                if (check != "CAPTCHA" && check != "PLAIN") {
                    finishThread(if (check == "LOGIN") "请登录后重新选择回复" else "原帖表单尚未就绪，请重新检查")
                    return@inspect
                }
                if (replyPluginRules() != reply || activeSearchPluginId != interruptedSourceId ||
                    runCatching { beginAuthorizedSiteAction(interruptedSourceId, SitePluginAction.REPLY) }.isFailure) {
                    finishThread("站点授权已变化，请重新检查")
                    return@inspect
                }
                siteFormVisible = true
                endSiteBrowserBusy()
                browser.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                browser.background = palette.panel(this@MainActivity,Diffusion.Panel.BROWSER,0f)
                browser.bringToFront()
                guidance.setTextColor(palette.text)
                guidance.setPadding(dp(16), dp(28), dp(16), dp(8))
                guidance.text = "等待网站响应，请勿重复提交"
                browser.addView(guidance, 0, LinearLayout.LayoutParams(-1, -2))
                val ui = HubWidgets(this, palette)
                browser.addView(flowActions(palette,
                    ui.action("取消", ActionRole.SECONDARY) { finishThread("已退出，未自动补发") } to ActionRole.SECONDARY,
                    ui.action("返回并重新检查", ActionRole.PRIMARY) { finishThread("", true) } to ActionRole.PRIMARY))
                view.evaluateJavascript(reply.prefillJs(threadBase, read, id, choice)) selected@{ result ->
                    if (webView !== view || request != siteRequest || replySubmitted) return@selected
                    val captcha = if (check == "CAPTCHA") "请按网站要求手动完成验证码。" else ""
                    guidance.text = captcha + when (stateOf(result)) {
                        "SITE" -> "网站已发起回复，请勿重复提交。"
                        "FILLED" -> "如网站仅预填，请在原帖确认提交。"
                        "PENDING" -> "请等待网站处理，勿重复提交。"
                        else -> { finishThread("无法确认网站响应，请重新检查"); return@selected }
                    }
                }
            }
        }
        val replyPath = if (siteThread && requestedThreadId != null)
            runCatching { threadReplyRules?.postPath(requestedThreadId) }.getOrNull() else null
        if (siteThread && (browserTicket == null || requestedThreadId == null ||
                (quickReplyChoice != null && replyPath == null))) {
            finishThread("无法核实原帖或回复权限，请重新检查")
            return
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(web: WebView, req: WebResourceRequest): android.webkit.WebResourceResponse? {
                // Observe the real website POST, including AJAX. Never read its body or replay it.
                if (replyPath != null && req.method == "POST" && req.url.path == replyPath &&
                    req.url.scheme == "https" && req.url.host == android.net.Uri.parse(threadBase).host) {
                    web.post {
                        if (webView === web && siteFormVisible && request == siteRequest) {
                            replySubmitted = true
                            guidance.text = "网站已发起回复，请等待结果并按网站要求完成验证，勿重复提交。"
                        }
                    }
                }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                if (uri.scheme?.lowercase() != "https") {
                    if (siteThread) finishThread("已阻止非 HTTPS 站点跳转")
                    else notice("已阻止非 HTTPS 站点跳转")
                    return true
                }
                // Limit all top-frame navigation to the installed site plugin host.
                // A site's login/third-party redirect cannot silently turn a read
                // operation into browsing a different origin in the background.
                val allowedHost = try { java.net.URI(threadBase).host?.lowercase() } catch (_: Exception) { null }
                if (uri.host?.lowercase() != allowedHost || uri.userInfo != null || uri.port != -1) {
                    siteStatus = "站点请求跳转至其他域名，需要独立授权适配器"
                    if (siteThread) finishThread(siteStatus) else notice(siteStatus)
                    return true
                }
                return false
            }
            override fun onReceivedHttpError(view: WebView, req: WebResourceRequest, response: android.webkit.WebResourceResponse) {
                if (siteThread && req.isForMainFrame) finishThread("原帖请求失败（HTTP ${response.statusCode}），请重新检查")
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (webView !== view || request != siteRequest) return
                CookieManager.getInstance().flush()
                // Do not preflight authentication. Only react when this actual search
                // or thread request redirects onto an explicit same-origin login page.
                val currentHost = try { java.net.URI(url).host?.lowercase() } catch (_: Exception) { null }
                val requestedHost = try { java.net.URI(threadBase).host?.lowercase() } catch (_: Exception) { null }
                val lastPathSegment = try {
                    java.net.URI(url).path.orEmpty().trimEnd('/').substringAfterLast('/').lowercase()
                } catch (_: Exception) { "" }
                if (!promptedForLogin && (siteSearch || siteThread) &&
                    currentHost != null && currentHost == requestedHost &&
                    lastPathSegment in setOf("login", "signin", "sign-in", "dologin", "login.php", "signin.php")) {
                    requestSiteLogin(url)
                    return
                }
                if (siteSearch && readPluginRules()?.isSearchPage(activePluginBase(), url) == true) {
                    val spec = sitePluginStore.registry().find(activeSearchPluginId)
                    val form = spec?.searchFormRules
                    if (form != null && !formSearchAttempted) {
                        formSearchAttempted = true
                        val searchTicket = try { beginAuthorizedSiteAction(spec.id, SitePluginAction.SEARCH) }
                            catch (_: Exception) { null }
                        // Let the site's SPA hydrate the search input and click handler.
                        Handler(Looper.getMainLooper()).postDelayed({
                        if (webView !== view || request != siteRequest || searchTicket == null ||
                            !sitePluginRuntime.isCurrent(searchTicket)) return@postDelayed
                        view.evaluateJavascript(form.searchScript(spec.baseUrl, siteQuery, threadReadRules)) { raw ->
                            if (webView !== view || request != siteRequest || searchTicket == null ||
                                !sitePluginRuntime.isCurrent(searchTicket)) return@evaluateJavascript
                            val submission = try { JSONObject(JSONTokener(raw).nextValue() as String) }
                                catch (_: Exception) { JSONObject() }
                            val result = submission.optString("state", "FORM_NOT_FOUND")
                            if (result != "SEARCH_REQUESTED") {
                                siteStatus = "站点搜索表单未就绪（$result）。需要更新原生适配规则。"
                                closeBrowser()
                                if (activeTab == RexMeeDestinations.SEARCH)
                                    showTab(RexMeeDestinations.SEARCH)
                                notice(siteStatus)
                            } else {
                                // SPA search does not necessarily trigger page navigation.
                                val initial = submission.optString("initial")
                                listOf(1100L, 2400L, 4400L, 8000L, 12000L, 18000L).forEach { delay ->
                                    Handler(Looper.getMainLooper()).postDelayed({
                                        if (webView === view && request == siteRequest &&
                                            sitePluginRuntime.isCurrent(searchTicket))
                                            extractSiteResults(view, request, requireItems = true, initial = initial) {
                                                threadReadRules?.searchLoginPath?.let {
                                                    requestSiteLogin(spec.baseUrl.trimEnd('/') + it)
                                                }
                                            }
                                    }, delay)
                                }
                            }
                        }
                        }, 750L)
                    } else if (form == null) extractSiteResults(view, request)
                }
                if (!siteThread || webView !== view || request != siteRequest) return
                if (siteFormVisible) {
                    if (replySubmitted && currentThreadId(url) == requestedThreadId && view.url == url)
                        finishThread("", true)
                    return
                }
                if (requestedThreadId == null || currentThreadId(url) != requestedThreadId) {
                    finishThread("未进入原帖，请登录后重新检查")
                    return
                }
                if (checkingThread) return
                checkingThread = true
                inspectSiteThread(view, request, null, null, false) checkedResult@{ checked ->
                    if (webView !== view || request != siteRequest || siteFormVisible) return@checkedResult
                    if (checked.state == "REPLY_REQUIRED") {
                        val choice = pendingQuickReply
                        if (choice != null && threadReadRules != null && threadReplyRules != null) {
                            pendingQuickReply = null
                            presentForm(requestedThreadId, choice, threadReadRules, threadReplyRules)
                        } else finishThread("请重新选择快捷回复")
                    } else finishThread(checked.status)
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && webView === view && this@MainActivity.siteRequest == browserRequest) {
                    val message = if (browserTicket != null && sitePluginRuntime.isCurrent(browserTicket))
                        sitePluginRuntime.failed(browserTicket, SitePluginFailure.NETWORK)
                    else "网页加载失败：${error.description}"
                    if (siteThread) finishThread(message) else {
                        closeBrowser()
                        if (activeTab == RexMeeDestinations.SEARCH) showTab(RexMeeDestinations.SEARCH)
                        notice(message)
                    }
                }
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel() // Never bypass invalid HTTPS certificates.
                if (webView === view) {
                    val message = if (browserTicket != null && sitePluginRuntime.isCurrent(browserTicket))
                        sitePluginRuntime.failed(browserTicket, SitePluginFailure.TLS)
                    else "网站 HTTPS 证书校验失败，已阻止加载"
                    if (siteThread) finishThread(message) else {
                        closeBrowser()
                        if (activeTab == RexMeeDestinations.SEARCH) showTab(RexMeeDestinations.SEARCH)
                        notice(message)
                    }
                }
            }
        }
        view.setDownloadListener { _, _, _, _, _ ->
            notice("后台站点适配器不下载文件；请使用 RexMee 原生授权操作")
        }
        if (siteThread) {
            Handler(Looper.getMainLooper()).postDelayed({
                if (!siteFormVisible) finishThread("原帖检查超时，请重新检查")
            }, 25000L)
            Handler(Looper.getMainLooper()).postDelayed({
                finishThread("网站操作超时，请核实原帖，勿重复提交")
            }, 180000L)
        }
        browser.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        view.loadUrl(url)
        if (siteSearch) {
            // Never leave an invisible site operation waiting forever for a SPA,
            // login redirect or captcha that the native adapter cannot complete.
            Handler(Looper.getMainLooper()).postDelayed({
                if (webView === view && request == siteRequest && !isFinishing && !isDestroyed) {
                    siteStatus = "来源搜索超时：可能需要登录验证或更新适配规则。"
                    closeBrowser()
                    if (activeTab == RexMeeDestinations.SEARCH) showTab(RexMeeDestinations.SEARCH)
                    RexMeeAlertBuilder(this).setTitle("后台搜索未完成")
                        .setMessage(siteStatus)
                        .show()
                }
            }, 25000L)
        }
    }

    private fun closeBrowser() {
        endSiteBrowserBusy()
        val old = webView
        webView = null
        if (old != null) {
            CookieManager.getInstance().flush()
            old.stopLoading()
            browser.removeView(old)
            old.destroy()
        }
        if (::browser.isInitialized) {
            browser.removeAllViews()
            browser.visibility = View.GONE
            browser.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            (browser.parent as? ViewGroup)?.let { parent ->
                parent.removeView(browser)
                parent.addView(browser, 0)
            }
        }
        if (::home.isInitialized) home.visibility = View.VISIBLE
    }

    /** Preflight is read-only; only CLEAR may enter any resource extractor. */
    private fun checkSiteReplyGate(
        view: WebView, plugin: SitePluginSpec, read: SiteReadRules,
        threadId: String, isCurrent: () -> Boolean,
        onResult: (String) -> Unit
    ) {
        if (!isCurrent() || read.threadId(plugin.baseUrl, view.url) != threadId) return
        view.evaluateJavascript(read.replyGateScript(plugin.baseUrl)) { encoded ->
            if (!isCurrent() || read.threadId(plugin.baseUrl, view.url) != threadId) return@evaluateJavascript
            val gate = try {
                JSONObject(JSONTokener(encoded).nextValue() as String).optString("state")
            } catch (_: Exception) { "UNRECOGNIZED" }
            onResult(gate.takeIf {
                it in setOf("CLEAR", "REPLY_REQUIRED", "LOGIN_REQUIRED")
            } ?: "UNRECOGNIZED")
        }
    }

    private fun blockedThreadState(gate: String): SiteThreadState {
        val message = when (gate) {
            "REPLY_REQUIRED" -> "原帖仍有回复后可见内容，请先完成回复再提取资源"
            "LOGIN_REQUIRED" -> "原帖提示登录后才可查看资源"
            else -> "无法确认是否需要回复，已停止资源提取；可重新检查原帖"
        }
        return SiteThreadState(message, emptyList(), emptyList(), gate)
    }

    /** Host-controlled, bounded tab collection. Plugins only supply validated selectors.
     * A tab click is never a link open or a form submission; every result is checked again
     * against the currently loaded detail URL and the active plugin ticket.
     */
    private fun inspectAllSitePlatforms(view: WebView, plugin: SitePluginSpec,
        read: SiteReadRules, threadId: String, isCurrent: () -> Boolean,
        onDone: (SiteThreadState) -> Unit) {
        val rules = plugin.tabbedShares ?: return
        val handler = siteDetailHandler
        val statuses = mutableListOf<SitePlatformStatus>()
        val shares = mutableListOf<SitePlatformLink>()
        var labels = emptyList<String>()
        var originalTab = 0
        var nextTab = 0
        var attempts = 0
        var previousFingerprint = ""
        fun stillCurrent(): Boolean = isCurrent() && read.threadId(plugin.baseUrl, view.url) == threadId
        fun jsonOf(encoded: String): JSONObject? = try {
            JSONObject(JSONTokener(encoded).nextValue() as String)
        } catch (_: Exception) { null }
        fun finish() {
            if (!stillCurrent()) return
            val combined = shares.distinctBy { it.platform + "|" + it.url }.take(80)
            val problems = statuses.count { it.state == "FAILED" }
            val state = when {
                combined.isNotEmpty() -> "LINK_AVAILABLE"
                problems > 0 -> "CHECK_FAILED"
                else -> "NO_LINK_VISIBLE"
            }
            val message = "已检查 ${statuses.size} 个网盘平台，获取 ${combined.size} 条分享链接" +
                if (problems > 0) "，${problems} 个平台加载或解析失败" else "（未验证链接有效性）"
            onDone(SiteThreadState(message, combined.map { it.url }, emptyList(), state,
                platforms = combined, platformStatus = statuses.toList()))
        }
        fun snapshot(callback: (JSONObject?) -> Unit) {
            if (!stillCurrent()) return
            view.evaluateJavascript(rules.snapshotJs(plugin.baseUrl, read, threadId)) { encoded ->
                if (stillCurrent()) callback(jsonOf(encoded))
            }
        }
        lateinit var poll: () -> Unit
        lateinit var advance: () -> Unit
        advance = advance@{
            if (!stillCurrent()) return@advance
            nextTab++
            attempts = 0
            previousFingerprint = ""
            // Never expose a redirected page as a valid share source.
            if (nextTab >= labels.size) {
                // Restore the user's originally selected tab without reading/copying again.
                if (labels.isNotEmpty() && originalTab != labels.lastIndex) {
                    view.evaluateJavascript(rules.activateJs(plugin.baseUrl, read, threadId, originalTab)) {
                        if (stillCurrent()) finish()
                    }
                } else finish()
            } else {
                view.evaluateJavascript(rules.activateJs(plugin.baseUrl, read, threadId, nextTab)) { encoded ->
                    if (!stillCurrent()) return@evaluateJavascript
                    val result = jsonOf(encoded)?.optString("state")
                    if (result !in setOf("CLICK_REQUESTED", "ALREADY_ACTIVE")) {
                        statuses.add(SitePlatformStatus(labels[nextTab], "FAILED"))
                        advance()
                    } else handler.postDelayed({ poll() }, 420L)
                }
            }
        }
        fun readActive(result: JSONObject) {
            val values = result.optJSONArray("items") ?: JSONArray()
            var invalid = false
            for (i in 0 until minOf(values.length(), 25)) {
                val value = values.optJSONObject(i) ?: continue
                val url = value.optString("href")
                try {
                    val decoded = SiteShareUrlDecoder.decode(plugin.baseUrl, rules.encodedPathPrefix, url)
                    shares.add(SitePlatformLink(labels[nextTab], value.optString("name").take(180),
                        value.optString("date").take(40), decoded.url, decoded.passcode))
                } catch (_: Exception) { invalid = true }
            }
            statuses.add(SitePlatformStatus(labels[nextTab],
                if (invalid) "FAILED" else result.optString("state")))
            advance()
        }
        poll = poll@{
            if (!stillCurrent()) return@poll
            snapshot { result ->
                if (!stillCurrent()) return@snapshot
                attempts++
                val state = result?.optString("state").orEmpty()
                val active = result?.optInt("active", -1) ?: -1
                // Two matching snapshots after a tab change protect against stale Vue DOM.
                val fingerprint = if (active == nextTab && state in setOf("FOUND", "EMPTY"))
                    result.toString() else ""
                if (fingerprint.isNotEmpty() && fingerprint == previousFingerprint) {
                    readActive(result!!)
                } else if (attempts >= 8) {
                    statuses.add(SitePlatformStatus(labels[nextTab], "FAILED"))
                    advance()
                } else {
                    previousFingerprint = fingerprint
                    handler.postDelayed({ poll() }, 300L)
                }
            }
        }
        snapshot { first ->
            if (!stillCurrent()) return@snapshot
            val a = first?.optJSONArray("tabs")
            if (a == null || a.length() !in 1..8) {
                onDone(SiteThreadState("未识别到可读取的网盘标签", emptyList(), emptyList(), "UNRECOGNIZED"))
                return@snapshot
            }
            labels = (0 until a.length()).map { a.optString(it).take(48).ifBlank { "平台 ${it+1}" } }
            originalTab = first.optInt("active", 0).coerceIn(labels.indices)
            // Walk every declared tab in DOM order, then restore the user's selection.
            nextTab = 0
            if (originalTab == 0) handler.postDelayed({ poll() }, 250L)
            else view.evaluateJavascript(rules.activateJs(plugin.baseUrl, read, threadId, 0)) {
                if (stillCurrent()) handler.postDelayed({ poll() }, 420L)
            }
        }
    }

    /** Read only human-visible first-post content on the actual thread. */
    private fun inspectSiteThread(
        view: WebView, request: Int, statusView: TextView?, copyButton: Button?, interactive: Boolean,
        onChecked: ((SiteThreadState) -> Unit)? = null
    ) {
        if (webView !== view || request != siteRequest) return
        val plugin = sitePluginStore.registry().find(activeSearchPluginId) ?: return
        val ticket = try { beginAuthorizedSiteAction(plugin.id, SitePluginAction.THREAD) }
            catch (e: IllegalArgumentException) { notice(e.message ?: "插件不支持原帖检查"); return }
        val rules = readPluginRules(plugin.id) ?: return
        val threadId = rules.threadId(plugin.baseUrl, view.url)
        if (threadId == null) {
            statusView?.text = "资源状态：" + sitePluginRuntime.failed(ticket, SitePluginFailure.WRONG_PAGE)
            copyButton?.isEnabled = false
            if (interactive) notice("请返回原帖后重新检查")
            return
        }
        fun apply(checked: SiteThreadState) {
            if (webView !== view || request != siteRequest || !sitePluginRuntime.isCurrent(ticket)) return
            if (checked.state in setOf("UNRECOGNIZED", "CHECK_FAILED"))
                sitePluginRuntime.failed(ticket, SitePluginFailure.PARSE)
            else sitePluginRuntime.succeeded(ticket)
            val hasShare = checked.links.isNotEmpty() || checked.shareTexts.isNotEmpty()
            siteChecked[checkedKey(threadId)] = checked
            statusView?.text = "资源状态：${checked.status}"
            copyButton?.isEnabled = hasShare
            onChecked?.invoke(checked)
            if (!interactive && onChecked == null && webView === view &&
                activeTab == RexMeeDestinations.SEARCH && siteDetailId == threadId) {
                siteItems.find { it.hit.id == threadId }?.let { showResourceDetail(it) }
            }
            if (interactive && hasShare) chooseSiteShare(checked.links, checked.shareTexts)
            else if (interactive) notice(checked.status)
        }
        checkSiteReplyGate(view, plugin, rules, threadId, {
            webView === view && request == siteRequest && sitePluginRuntime.isCurrent(ticket)
        }) { gate ->
            if (gate != "CLEAR") {
                apply(blockedThreadState(gate))
                return@checkSiteReplyGate
            }
            if (plugin.tabbedShares != null) {
                inspectAllSitePlatforms(view, plugin, rules, threadId, {
                    webView === view && request == siteRequest && sitePluginRuntime.isCurrent(ticket)
                }, ::apply)
            } else view.evaluateJavascript(rules.threadScript(plugin.baseUrl)) { encoded ->
                if (webView !== view || request != siteRequest || !sitePluginRuntime.isCurrent(ticket))
                    return@evaluateJavascript
                try { apply(parseSiteThreadState(encoded)) } catch (_: Exception) {
                    statusView?.text = "资源状态：" + sitePluginRuntime.failed(ticket, SitePluginFailure.PARSE)
                    copyButton?.isEnabled = false
                    if (interactive) notice("帖子状态读取失败，请稍后重试")
                }
            }
        }
    }

    /** Both user-opened original posts and automatic checks use exactly this
     * parser, with the same host-locked DOM extraction and local validators.
     */
    private fun parseSiteThreadState(encoded: String): SiteThreadState {
        val raw = JSONTokener(encoded).nextValue() as? String
            ?: throw IllegalArgumentException("无法读取帖子内容")
        val json = JSONObject(raw)
        val state = json.optString("state")
        if (state in setOf("REPLY_REQUIRED", "LOGIN_REQUIRED", "UNRECOGNIZED")) {
            // Do not trust or expose share fields returned alongside a locked state.
            return blockedThreadState(state)
        }
        val list = json.optJSONArray("links") ?: JSONArray()
        val links = (0 until minOf(list.length(), 10)).mapNotNull { index ->
            try { SharePayloadValidator.quarkShareUrl(list.optString(index)) }
            catch (_: Exception) { null }
        }.distinct().take(5)
        // The read-only plugin can pair a labelled code only with a unique share URL.
        val passcode = json.optString("passcode").trim().takeIf {
            links.size == 1 && it.matches(Regex("[A-Za-z0-9]{4,8}"))
        }
        val textsJson = json.optJSONArray("shareTexts") ?: JSONArray()
        val shareTexts = (0 until minOf(textsJson.length(), 10)).mapNotNull { index ->
            try { SharePayloadValidator.quarkAppShareText(textsJson.optString(index)) }
            catch (_: Exception) { null }
        }.distinct().take(5)
        // The plugin's ordered grouping is advisory until every raw payload
        // is validated and proved to be one of the already-approved shares.
        // Never attach a title, URL or access code to another resource.
        val entriesJson = json.optJSONArray("entries") ?: JSONArray()
        val entries = (0 until minOf(entriesJson.length(), 20)).mapNotNull { index ->
            val candidate = entriesJson.optJSONObject(index) ?: return@mapNotNull null
            val isCommand = when (candidate.optString("kind")) {
                "url" -> false
                "app" -> true
                else -> return@mapNotNull null
            }
            val raw = try {
                if (isCommand) SharePayloadValidator.quarkAppShareText(candidate.optString("raw"))
                else SharePayloadValidator.quarkShareUrl(candidate.optString("raw"))
            } catch (_: Exception) { return@mapNotNull null }
            if (if (isCommand) raw !in shareTexts else raw !in links) return@mapNotNull null
            val title = candidate.optString("title").trim().replace(Regex("\\s+"), " ")
                .takeIf { it.length in 8..240 && it.none(Char::isISOControl) }.orEmpty()
            val entryCode = candidate.optString("passcode").trim()
                .takeIf { !isCommand && it.matches(Regex("[A-Za-z0-9]{4,8}")) }
            SearchPresentation.ShareEntry(
                if (isCommand) "分享口令" else "分享链接",
                raw, isCommand, title, entryCode
            )
        }.distinctBy { Triple(it.isAppCommand, it.title, it.raw) }.take(10)
        val status = when {
            links.isNotEmpty() || shareTexts.isNotEmpty() ->
                "已获取 ${links.size} 条分享链接、${shareTexts.size} 条夸克 App 分享口令（未验证有效性）"
            state == "REPLY_REQUIRED" -> "原帖明确提示回复后可见，可选择网站快捷回复"
            state == "LOGIN_REQUIRED" -> "原帖提示登录后查看资源"
            state == "UNRECOGNIZED" -> "未识别到原帖正文，可重试"
            state == "NO_LINK_VISIBLE" -> "原帖当前没有可提取的分享信息"
            else -> "帖子状态无法确认，请查看原帖"
        }
        return SiteThreadState(status, links, shareTexts, state, passcode, entries = entries)
    }

    /** Inspect only the thread whose Resource Detail the user opened.
     * Uses the same Android WebView cookies as site login; strictly read-only,
     * with a finite timeout and no per-result queue or background bulk fetch.
     */
    private fun startSiteDetailCheck(id: String) {
        if (activeTab != RexMeeDestinations.SEARCH || siteDetailId != id ||
            siteItems.none { it.hit.id == id } || checkedKey(id) in siteChecked ||
            webView != null || isFinishing || isDestroyed) return
        if (siteActiveDetailScanId == id) return
        stopSiteDetailCheck()
        val generation = ++siteDetailGeneration
        siteActiveDetailScanId = id
        fun unavailable() {
            siteChecked[checkedKey(id)] = SiteThreadState("来源不可用，请检查插件", emptyList(), emptyList(), "CHECK_FAILED")
            stopSiteDetailCheck()
        }
        val plugin = sitePluginStore.registry().find(activeSearchPluginId) ?: return unavailable()
        val ticket = try { beginAuthorizedSiteAction(plugin.id, SitePluginAction.THREAD) }
            catch (e: IllegalArgumentException) {
                siteChecked[checkedKey(id)] = SiteThreadState(
                    e.message ?: "插件不支持原帖检查", emptyList(), emptyList(), "CHECK_FAILED")
                stopSiteDetailCheck()
                return
            }
        val rules = readPluginRules(plugin.id) ?: return unavailable()
        val target = rules.threadUrl(plugin.baseUrl, id)
        val originHost = SitePluginSpec.validHttps(plugin.baseUrl).host
        val scanner = WebView(this).apply {
            // Visible layout width for host DOM visibility checks, but never
            // an interactive or accessibility focus target.
            alpha = 0.01f
            isEnabled = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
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
        CookieManager.getInstance().setAcceptThirdPartyCookies(scanner, false)
        siteDetailView = scanner
        home.addView(scanner, LinearLayout.LayoutParams(-1, dp(1)))
        scanner.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                return uri.scheme != "https" || !uri.host.equals(originHost, true) ||
                    uri.userInfo != null || uri.port != -1
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (siteDetailView !== view || siteDetailGeneration != generation ||
                    siteActiveDetailScanId != id || !sitePluginRuntime.isCurrent(ticket)) return
                if (rules.threadId(plugin.baseUrl, url) != id) {
                    finishSiteDetailCheck(generation, id, null, ticket, SitePluginFailure.WRONG_PAGE)
                    return
                }
                checkSiteReplyGate(view, plugin, rules, id, {
                    siteDetailView === view && siteDetailGeneration == generation &&
                        siteActiveDetailScanId == id && sitePluginRuntime.isCurrent(ticket)
                }) { gate ->
                    if (gate != "CLEAR") {
                        finishSiteDetailCheck(generation, id, blockedThreadState(gate), ticket)
                        return@checkSiteReplyGate
                    }
                    if (plugin.tabbedShares != null) {
                        inspectAllSitePlatforms(view, plugin, rules, id, {
                            siteDetailView === view && siteDetailGeneration == generation &&
                                siteActiveDetailScanId == id && sitePluginRuntime.isCurrent(ticket)
                        }) { state -> finishSiteDetailCheck(generation, id, state, ticket) }
                    } else view.evaluateJavascript(rules.threadScript(plugin.baseUrl)) { encoded ->
                        if (siteDetailView !== view || siteDetailGeneration != generation ||
                            siteActiveDetailScanId != id || !sitePluginRuntime.isCurrent(ticket))
                            return@evaluateJavascript
                        val state = try { parseSiteThreadState(encoded) } catch (_: Exception) { null }
                        finishSiteDetailCheck(generation, id, state, ticket)
                    }
                }
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest,
                error: WebResourceError) {
                if (request.isForMainFrame && siteDetailView === view &&
                    siteDetailGeneration == generation && siteActiveDetailScanId == id)
                    finishSiteDetailCheck(generation, id, null, ticket, SitePluginFailure.NETWORK)
            }
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel() // Never bypass HTTPS certificate failures.
                if (siteDetailView === view && siteDetailGeneration == generation &&
                    siteActiveDetailScanId == id)
                    finishSiteDetailCheck(generation, id, null, ticket, SitePluginFailure.TLS)
            }
        }
        val timeout = Runnable {
            if (siteDetailGeneration == generation && siteActiveDetailScanId == id)
                finishSiteDetailCheck(generation, id, null, ticket, SitePluginFailure.TIMEOUT)
        }
        siteDetailTimeout = timeout
        siteDetailHandler.postDelayed(timeout, if (plugin.tabbedShares != null) 30000L else 12000L)
        siteDetailBusySink = loadingSink().also { it(true) }
        scanner.loadUrl(target)
    }

    private fun finishSiteDetailCheck(generation: Int, id: String, result: SiteThreadState?,
        ticket: SitePluginTicket, failure: SitePluginFailure? = null) {
        if (siteDetailGeneration != generation || siteActiveDetailScanId != id) return
        if (!sitePluginRuntime.isCurrent(ticket)) {
            stopSiteDetailCheck()
            notice("站点状态已变化，请重新检查")
            return
        }
        val problem = failure ?: if (result == null || result.state == "UNRECOGNIZED")
            SitePluginFailure.PARSE else null
        val message = if (problem != null) sitePluginRuntime.failed(ticket, problem)
            else { sitePluginRuntime.succeeded(ticket); "" }
        siteChecked[checkedKey(id, ticket.siteId)] = result ?: SiteThreadState(
            message, emptyList(), emptyList(), "CHECK_FAILED")
        stopSiteDetailCheck()
        if (siteDetailId == id && activeTab == RexMeeDestinations.SEARCH &&
            webView == null && !isFinishing && !isDestroyed) {
            siteItems.find { it.hit.id == id }?.let { showResourceDetail(it) }
        }
    }

    private fun stopSiteDetailCheck() {
        endSiteDetailBusy()
        siteDetailGeneration++
        siteDetailTimeout?.let(siteDetailHandler::removeCallbacks)
        siteDetailTimeout = null
        siteActiveDetailScanId = null
        val old = siteDetailView
        siteDetailView = null
        old?.let {
            it.stopLoading()
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
    }

    private fun retrySiteDetailCheck(id: String) {
        if (siteDetailId != id || siteItems.none { it.hit.id == id }) return
        stopSiteDetailCheck()
        siteChecked.remove(checkedKey(id))
        siteItems.find { it.hit.id == id }?.let { showResourceDetail(it) }
    }

    private fun chooseSiteShare(links: List<String>, shareTexts: List<String>) {
        val options = links.map { "分享 URL：$it" to it } +
            shareTexts.map { "夸克 App 口令：$it" to it }
        if (options.isEmpty()) { notice("当前没有已提取的资源链接或口令"); return }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        RexMeeDialogs.options(this, "从原帖读取的分享信息",
            options.map { it.first }.toTypedArray()) { index ->
            val isAppCommand = index >= links.size
            clipboard.setPrimaryClip(ClipData.newPlainText(
                if (isAppCommand) "Quark App Share Text" else "Cloud Share URL",
                options[index].second))
            notice(if (isAppCommand)
                "已复制夸克 App 分享口令，请打开夸克官方 App 识别；尚未执行网盘转存。"
            else "已复制原帖分享 URL。尚未执行网盘转存。")
        }
    }

    /** Search results are taken from the real, loaded website DOM in this app's WebView. */
    private fun extractSiteResults(
        view: WebView,
        request: Int,
        requireItems: Boolean = false,
        initial: String = "",
        onLoginRequired: (() -> Unit)? = null
    ) {
        if (webView !== view || siteRequest != request) return
        val plugin = sitePluginStore.registry().find(activeSearchPluginId) ?: return
        val ticket = try { beginAuthorizedSiteAction(plugin.id, SitePluginAction.RESULTS) }
            catch (e: IllegalArgumentException) { notice(e.message ?: "站点解析不可用"); return }
        val rules = readPluginRules(plugin.id) ?: return
        if (!rules.isSearchPage(plugin.baseUrl, view.url)) {
            notice(sitePluginRuntime.failed(ticket, SitePluginFailure.WRONG_PAGE))
            return
        }
        view.evaluateJavascript(rules.searchScript(plugin.baseUrl)) { encoded ->
            if (webView !== view || siteRequest != request ||
                !sitePluginRuntime.isCurrent(ticket)) return@evaluateJavascript
            try {
                val raw = JSONTokener(encoded).nextValue() as? String
                    ?: throw IllegalArgumentException("网站未返回有效数据")
                val parsed = JSONObject(raw)
                val state = parsed.optString("state")
                if (state == "LOGIN_REQUIRED" && onLoginRequired != null) {
                    onLoginRequired()
                    return@evaluateJavascript
                }
                if (raw == initial) return@evaluateJavascript
                if (state != "RESULTS" && state != "EMPTY") {
                    sitePluginRuntime.failed(ticket, SitePluginFailure.PARSE)
                    siteStatus = "未识别到搜索结果。可能需要授权、验证码或更新站点解析规则。"
                    notice(siteStatus)
                    return@evaluateJavascript
                }
                val data = parsed.optJSONArray("items") ?: JSONArray()
                val parsedItems = mutableListOf<SiteResultItem>()
                for (index in 0 until minOf(data.length(), 50)) {
                    val row = data.optJSONObject(index) ?: continue
                    val id = row.optString("id")
                    val title = row.optString("title").trim()
                    val url = row.optString("url")
                    if (title.isBlank() || title.length > 500) continue
                    try { rules.validatedThreadUrl(plugin.baseUrl, id, url) } catch (_: Exception) { continue }
                    val tagsJson = row.optJSONArray("tags") ?: JSONArray()
                    val tags = (0 until minOf(tagsJson.length(), 12)).mapNotNull { j ->
                        tagsJson.optString(j).trim().take(30).takeIf { it.isNotBlank() }
                    }
                    // Optional real original-poster nickname from the same search page.
                    // Missing names do not trigger a thread request or placeholder.
                    val author = row.optString("author").trim()
                        .replace(Regex("\\s+"), " ").take(40).takeIf { it.isNotBlank() }
                    if (parsedItems.none { it.hit.id == id }) {
                        parsedItems.add(SiteResultItem(ResourceHit(plugin.id, id, title, url,
                            ResourceKind.WEB_LINK, tags.joinToString(" / ")), tags, author))
                    }
                }
                if (requireItems && parsedItems.isEmpty() && state != "EMPTY") {
                    siteStatus = "尚未获取搜索结果。需要登录、验证或更新站点适配规则。"
                    return@evaluateJavascript
                }
                sitePluginRuntime.succeeded(ticket)
                siteChecked.clear()
                siteItems = parsedItems
                siteStatus = "${plugin.name}：已解析 ${parsedItems.size} 条真实资源（仅当前搜索页）。"
                closeBrowser()
                showTab(2)
            } catch (_: Exception) {
                siteStatus = sitePluginRuntime.failed(ticket, SitePluginFailure.PARSE)
                notice(siteStatus)
            }
        }
    }

    private fun showSiteQuickReplies(item: SiteResultItem) {
        // Present choices from the captured site, then verify the exact choice on
        // this specific live thread before prefill. The user submits in the website.
        val plugin = sitePluginStore.registry().find(item.hit.sourceId) ?: return
        val replyTicket = try { beginAuthorizedSiteAction(plugin.id, SitePluginAction.REPLY) }
            catch (e: IllegalArgumentException) { notice(e.message ?: "插件不支持人工回复"); return }
        val reply = replyPluginRules(plugin.id) ?: run { notice("站点未提供受限回复协议"); return }
        RexMeeDialogs.options(this,
            "帖子 #${item.hit.id} · 选择快捷回复", reply.quickReplies.toTypedArray()) { selected ->
            if (!sitePluginRuntime.isCurrent(replyTicket)) {
                notice("插件已变更，请重新打开资源详情")
                return@options
            }
            openBrowser(item.hit.originalUrl, siteThread = true, quickReplyChoice = selected + 1)
        }
    }

    // UI-02: screen state is driven by actual results, not fabricated film metadata.
    private fun siteUiStatus(checked: SiteThreadState?): String =
        if (checked?.state == "CHECK_FAILED" || checked?.platformStatus?.isNotEmpty() == true)
            checked.status else
        SearchPresentation.resourceStatus(
            checked != null, checked?.state.orEmpty(),
            checked?.links?.size ?: 0, checked?.shareTexts?.size ?: 0
        )

    /** Explicit tap only; never copies on screen load or background inspection. */
    private fun copyDetailShare(raw: String, isAppCommand: Boolean) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(
            if (isAppCommand) "RexMee App share command" else "RexMee share URL", raw))
        Toast.makeText(this,
            if (isAppCommand) "已复制完整分享口令" else "已复制完整分享链接",
            Toast.LENGTH_SHORT).show()
    }

    private fun copySiteShare(checked: SiteThreadState) {
        val items = checked.links + checked.shareTexts
        if (items.size != 1) {
            chooseSiteShare(checked.links, checked.shareTexts)
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("RexMee share information", items.first()))
        notice(if (checked.shareTexts.isNotEmpty())
            "已复制原帖分享口令，请在对应网盘 App 中识别。尚未转存。"
        else "已复制原帖分享链接。尚未转存。")
    }

    private fun showResourceDetail(item: SiteResultItem) {
        pageBackdrop.show(PageRoute.RESOURCE_DETAIL)
        siteDetailId = item.hit.id
        floatingSearch.configure(null)
        // Only reading the selected detail is permitted. Cached results avoid
        // needless duplicate GETs when returning to a previously opened item.
        if (checkedKey(item.hit.id, item.hit.sourceId) !in siteChecked) startSiteDetailCheck(item.hit.id)
        val ui = SearchWidgets(this, palette)
        val groups = HubWidgets(this, palette)
        val state = siteChecked[checkedKey(item.hit.id, item.hit.sourceId)]
        val inspecting = siteActiveDetailScanId == item.hit.id
        content.removeAllViews()
        content.colorScope("resource:" + item.hit.sourceId + ":" + item.hit.id)
        homeScroll.scrollTo(0, 0)
        val hero = groups.column()
        hero.addView(ui.text(item.hit.title, 18f, true), LinearLayout.LayoutParams(-1, -2))
        val displayId = item.hit.id.substringBefore('~')
        hero.addView(ui.caption("${activePluginName()}  ·  ${if (replyPluginRules(item.hit.sourceId) == null) "资源" else "帖子"} #$displayId").apply {
            setPadding(0, dp(12), 0, dp(10))
        })
        if (item.tags.isNotEmpty()) {
            hero.addView(ui.chips(item.tags), LinearLayout.LayoutParams(-1, -2))
        }
        content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        val transfers = mutableListOf<RexMeeDialogs.Action>()
        val share = groups.column()
        share.addView(ui.text("资源获取", 16f, true))
        share.addView(ui.text(if (inspecting) "正在检查当前原帖…" else siteUiStatus(state), 14f, true).apply {
            setTextColor(if (state != null && (state.links.isNotEmpty() || state.shareTexts.isNotEmpty()))
                palette.accent else palette.text)
            setPadding(0, dp(14), 0, dp(10))
        })
        if (state != null && (state.links.isNotEmpty() || state.shareTexts.isNotEmpty())) {
            val count = state.links.size + state.shareTexts.size
            val shareType = when {
                state.links.isNotEmpty() && state.shareTexts.isNotEmpty() -> "分享链接与 App 口令"
                state.links.isNotEmpty() -> "分享链接"
                else -> "App 分享口令"
            }
            share.addView(ui.caption("$count 项$shareType"))
            if (state.platformStatus.isNotEmpty()) {
                val byProvider = state.platforms.groupBy { it.platform }
                state.platformStatus.forEach { platform ->
                    val quantity = byProvider[platform.platform]?.size ?: 0
                    val status = when (platform.state) {
                        "FOUND" -> "${quantity} 条"
                        "EMPTY" -> "暂无资源"
                        else -> "加载或解析失败，可重试"
                    }
                    val rows = (listOf("${platform.platform} · $status") +
                        byProvider[platform.platform].orEmpty().map { entry -> "${entry.name}  ${entry.date}".trim() })
                        .map { groups.groupText(it, GroupRole.LIST).apply { setPadding(dp(12), dp(8), dp(12), dp(8)) } }
                    groups.group(share, rows, GroupRole.LIST)
                }
            }
            // Each raw share is an independent touch target: tap copies its exact,
            // original payload, not the display label or all other shares.
            val entries = state.entries.ifEmpty {
                SearchPresentation.shareEntries(state.links, state.shareTexts)
            }
            entries.forEachIndexed { index, entry ->
                // A code is bound to this record only. Legacy tabbed readers
                // retain their existing single-link fallback.
                val platformLink = state.platforms.firstOrNull { it.url == entry.raw }
                val entryCode = if (state.entries.isNotEmpty()) entry.passcode
                    else platformLink?.passcode ?: state.passcode.takeIf { state.links.size == 1 }
                val copiedValue = if (!entry.isAppCommand && entryCode != null &&
                    SharePayloadValidator.isQuarkPayload(entry.raw))
                    SharePayloadValidator.withQuarkPasscode(entry.raw, entryCode)
                    else entry.raw
                val effectiveCode = if (entry.isAppCommand) null else
                    android.net.Uri.parse(copiedValue).let { uri ->
                        if (!uri.isHierarchical) null else uri.queryParameterNames
                            .firstOrNull { SharePayloadValidator.displayPasscodeKey(it) }?.let { uri.getQueryParameter(it) }
                    } ?: entryCode
                val copyTile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    isClickable = true
                    isFocusable = true
                    contentDescription = "${entry.label}，点按复制完整内容"
                    setOnClickListener { copyDetailShare(copiedValue, entry.isAppCommand) }
                }
                if (entry.title.isNotBlank()) {
                    copyTile.addView(ui.text(entry.title, 14f, true).apply {
                        setTextColor(palette.text)
                        setPadding(0, 0, 0, dp(9))
                    })
                }
                val titleRow = ui.row()
                val shareLabel = platformLink?.let {
                    "${it.platform} · ${it.name.ifBlank { "分享资源" }}${it.date.takeIf { d -> d.isNotBlank() }?.let { d -> " · $d" } ?: ""}"
                } ?: entry.label
                titleRow.addView(ui.text(if (!entry.isAppCommand && entryCode != null)
                    "访问链接（已附提取码）" else shareLabel, 13f, true).apply {
                    setTextColor(palette.accent)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                
                copyTile.addView(titleRow)
                copyTile.addView(ui.text(copiedValue, 14f).apply {
                    // Keep every byte visible, including App command prefixes and symbols.
                    setTextColor(palette.text)
                    setPadding(0, dp(8), 0, 0)
                })
                if (!effectiveCode.isNullOrBlank()) {
                    copyTile.addView(ui.caption("提取码：$effectiveCode"))
                }
                copyTile.colorKey("share:" + copiedValue)
                share.addView(copyTile, groups.groupRow(copyTile, index, entries.size).apply {
                    if (index == 0) topMargin = dp(12)
                })
                if (!entry.isAppCommand &&
                    SharePayloadValidator.isQuarkPayload(copiedValue)) {
                    val heading = entry.title.ifBlank { shareLabel }
                    val description = listOfNotNull(shareLabel.takeIf { it != heading },
                        copiedValue, effectiveCode?.let { "提取码：$it" }).joinToString("\n")
                    transfers.add(transferChoice(heading, description, copiedValue, ::directQuarkShareTransfer))
                }
            }
        } else {
            if (state?.platformStatus?.isNotEmpty() == true) {
                state.platformStatus.forEach { platform ->
                    share.addView(ui.caption("${platform.platform} · " + when(platform.state) {
                        "EMPTY" -> "暂无资源"
                        "FOUND" -> "有资源，但链接未通过校验"
                        else -> "加载或解析失败，可重试"
                    }))
                }
            }
            share.addView(ui.caption(when (state?.state) {
                "REPLY_REQUIRED" -> "需要回复"
                "LOGIN_REQUIRED" -> "需要登录"
                else -> if (inspecting) "正在检查" else "未找到链接"
            }))
            if (state?.state == "REPLY_REQUIRED" && replyPluginRules(item.hit.sourceId) != null) {
                share.addView(ui.action("选择快捷回复", ActionRole.PRIMARY) { showSiteQuickReplies(item) },
                    LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(14) })
            }
            if (state?.state == "LOGIN_REQUIRED") {
                share.addView(ui.action("登录", ActionRole.ORDINARY) {
                    showSourceAuthentication(activePluginName(), activePluginBase(), sourcePluginId = item.hit.sourceId) {
                        retrySiteDetailCheck(item.hit.id)
                    }
                }, LinearLayout.LayoutParams(-1, -2))
            }
            if (state?.state == "CHECK_FAILED" || state?.state == "UNRECOGNIZED") {
                share.addView(ui.action("重新检查此帖", ActionRole.ORDINARY) { retrySiteDetailCheck(item.hit.id) },
                    LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
            }
        }
        content.addView(share, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        setToolbar("资源详情", back = { showTab(RexMeeDestinations.SEARCH) },
            actionIcon = com.rexmee.app.R.drawable.ms_more_horiz, verticalDots = true,
            actionLabel = "资源详情 · 更多操作") {
            val actions = mutableListOf<RexMeeDialogs.Action>()
            if (transfers.isNotEmpty()) actions.add(RexMeeDialogs.Action("转存") {
                if (transfers.size == 1) transfers.single().run()
                else RexMeeDialogs.actions(this, "选择转存资源", transfers)
            })
            actions.add(RexMeeDialogs.Action("重新检查") { retrySiteDetailCheck(item.hit.id) })
            RexMeeDialogs.actions(this, "资源操作", actions)
        }
    }

    /** One user action moves from Discover or a poster into live resource search. */
    private fun launchDiscoveryResourceSearch(keyword: String) {
        val query = keyword.trim()
        siteQuery = query
        // Consumed once after the resource screen has installed its real
        // search callback. Returning to the screen never repeats this request.
        pendingDiscoveryResourceSearch = query.takeIf { it.isNotEmpty() }
        discoveryMode = false
        showTab(RexMeeDestinations.SEARCH)
    }

    private fun restoreDiscoveryResourceSelection() {
        val previous = selectionBeforeDiscoverySearch ?: return
        selectionBeforeDiscoverySearch = null
        if (activeSearchPluginId != previous.pluginId) {
            siteItems = emptyList()
            siteChecked.clear()
            siteStatus = ""
        }
        activeSearchPluginId = previous.pluginId
        siteSelectionNeedsReview = previous.needsReview
    }

    private fun configureDiscoverySearch(panel: DiscoveryPanel, sourceId: String? = null,
                                         keyword: String = "", keepExpanded: Boolean = false) {
        val siteChoices = sitePluginStore.registry().enabled()
            .filter { SitePluginCapability.SEARCH_NAVIGATION in it.capabilities }
        val source = siteChoices.find { it.id == sourceId }
        val tmdb = RexMeeFloatingSearch.Choice("TMDB", selected = source == null, key = "plugin:extension:" + com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID) { query ->
            configureDiscoverySearch(panel, keyword = query, keepExpanded = true)
        }
        val alternatives = siteChoices.map { site ->
            RexMeeFloatingSearch.Choice(site.name, selected = site.id == source?.id, key = "plugin:site:" + site.id) { query ->
                configureDiscoverySearch(panel, site.id, query, keepExpanded = true)
            }
        }
        floatingSearch.configure(RexMeeFloatingSearch.Spec(
            placeholder = if (source == null) "搜索电影、剧集" else "搜索资源关键词",
            initialQuery = keyword,
            scopeLabel = "当前来源：" + (source?.name ?: "TMDB"),
            scopeIcon = com.rexmee.app.R.drawable.ms_filter_list,
            choices = listOf(tmdb) + alternatives,
            onCollapse = source?.let {
                { configureDiscoverySearch(panel, keyword = floatingSearch.currentQuery()) }
            },
            submit = submit@{ query ->
                if (query.isBlank()) return@submit
                if (source == null) {
                    panel.searchTitles(query)
                } else {
                    val current = sitePluginStore.registry()
                    if (!current.isEnabled(source.id) || current.find(source.id) != source) {
                        notice("搜索来源已变化，请重新选择")
                        return@submit
                    }
                    selectionBeforeDiscoverySearch =
                        ResourceSearchSelection(activeSearchPluginId, siteSelectionNeedsReview)
                    if (activeSearchPluginId != source.id) {
                        siteItems = emptyList()
                        siteChecked.clear()
                        siteStatus = ""
                    }
                    activeSearchPluginId = source.id
                    siteSelectionNeedsReview = false
                    launchDiscoveryResourceSearch(query)
                }
            }
        ), keepExpanded = keepExpanded)
    }

    /** Discover is the main destination. Resource search stays a nested screen. */
    private fun showSearch() {
        pageBackdrop.show(if (discoveryMode) PageRoute.DISCOVER else PageRoute.RESOURCE_SEARCH)
        if (discoveryMode) {
            activeSearchRefresh = null
            val panel = DiscoveryPanel(this, palette, discoverySettings,
                searchResource = { title -> launchDiscoveryResourceSearch(title) },
                onBusyChanged = loadingSink(), viewport = homeScroll,
                onCategoryChanged = { category, animate, tint ->
                    pageBackdrop.showDiscovery(category, animate, tint)
                })
            activeDiscoveryPanel = panel
            panel.attach(content)
            configureDiscoverySearch(panel)
            return
        }
        siteDetailId = null
        setToolbar("资源搜索", back = {
            discoveryMode = true
            showTab(RexMeeDestinations.SEARCH)
        }, actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
            actionLabel = "资源搜索 · 更多操作") {
            RexMeeDialogs.options(this, "资源搜索",
                arrayOf("登录", "来源管理")) { choice ->
                when (choice) {
                    0 -> {
                        val url = activePluginBase()
                        if (url.isBlank()) notice("请先选择搜索站点")
                        else showSourceAuthentication(activePluginName(), url, sourcePluginId = activeSearchPluginId)
                    }
                    1 -> showTab(RexMeeDestinations.SOURCES)
                }
            }
        }
        val ui = SearchWidgets(this, palette)
        // Recheck even during a running Activity: an upgraded or rolled-back
        // source must never silently inherit a previously selected identity.
        if (selectionBeforeDiscoverySearch == null &&
            providerPreferences.resolve(UnifiedPluginCapability("site.search.navigate"))
                .status == HostProviderSelectionStatus.REVIEW_REQUIRED) {
            siteSelectionNeedsReview = true
            activeSearchPluginId = ""
        }
        val availablePlugins = sitePluginStore.registry().enabled()
            .filter { SitePluginCapability.SEARCH_NAVIGATION in it.capabilities }
        if (availablePlugins.none { it.id == activeSearchPluginId }) {
            activeSearchPluginId = if (siteSelectionNeedsReview || selectionBeforeDiscoverySearch != null)
                "" else availablePlugins.firstOrNull()?.id.orEmpty()
            siteItems = emptyList()
            siteChecked.clear()
        }
        fun searchNow(keyword: String) {
            try {
                val registry = sitePluginStore.registry()
                val plugin = registry.find(activeSearchPluginId)
                    ?: throw IllegalArgumentException("请选择已启用的站点插件")
                beginAuthorizedSiteAction(plugin.id, SitePluginAction.SEARCH)
                val url = registry.searchUrl(plugin.id, keyword)
                siteQuery = keyword.trim()
                stopSiteDetailCheck()
                siteItems = emptyList()
                siteChecked.clear()
                if (readPluginRules(plugin.id) != null) {
                    siteStatus = "${plugin.name}：正在搜索…"
                    openBrowser(url, siteSearch = true)
                } else {
                    siteStatus = "${plugin.name}：未提供受支持的搜索结果适配规则。"
                    notice("来源缺少搜索解析适配器，无法直接执行搜索")
                }
            } catch (e: Exception) { notice(e.message ?: "搜索关键词不合法") }
        }
        activeSearchRefresh = { searchNow(siteQuery) }
        floatingSearch.configure(RexMeeFloatingSearch.Spec(
            placeholder = "搜索资源名称、关键词",
            initialQuery = siteQuery,
            scopeLabel = if (activeSearchPluginId.isNotBlank())
                "当前来源：${activePluginName()}" else "选择搜索来源",
            scopeIcon = com.rexmee.app.R.drawable.ms_filter_list,
            choices = availablePlugins.map { spec ->
                RexMeeFloatingSearch.Choice(
                    spec.name, selected = spec.id == activeSearchPluginId, key = "plugin:site:" + spec.id
                ) { keyword ->
                    if (activeSearchPluginId != spec.id) {
                        siteItems = emptyList()
                        siteStatus = if (readPluginRules(spec.id) != null) "" else
                            "${spec.name}：仅提供网页搜索，未声明只读解析规则。"
                        siteChecked.clear()
                    }
                    siteQuery = keyword
                    if (chooseSearchProvider(spec.id)) {
                        showTab(RexMeeDestinations.SEARCH)
                        // Retain input/keyword; only source options close on selection.
                        floatingSearch.reopenWithoutKeyboard()
                    }
                }
            },
            submit = { keyword -> searchNow(keyword) }
        ))

        if (siteItems.isNotEmpty()) {
            val row = ui.row()
            row.addView(ui.text("搜索结果", 17f, true), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(ui.caption("本页 ${siteItems.size} 条 · ${activePluginName()}"))
            content.addView(row, LinearLayout.LayoutParams(-1, dp(42)))
        } else if (siteStatus.isNotBlank() &&
            !siteStatus.contains("正在") && !siteStatus.contains("已解析")) {
            val groups = HubWidgets(this, palette)
            val status = groups.listRow().apply { addView(ui.caption(siteStatus)) }
            content.addView(status, groups.groupRow(status, 0, 1).apply { bottomMargin = dp(12) })
        }

        siteItems.forEachIndexed { index, item ->
            val panel = HubWidgets(this, palette).listRow()
            panel.contentDescription = "${item.hit.title}，${activePluginName()}，打开资源详情"
            panel.isClickable = true
            panel.isFocusable = true
            panel.setOnClickListener { showResourceDetail(item) }
            panel.addView(ui.resultTitle(item.hit.title))
            val metadata = "${activePluginName()} · #${item.hit.id.substringBefore('~')}" +
                (item.author?.let { " · $it" } ?: "")
            panel.addView(ui.caption(metadata).apply {
                setPadding(0, dp(8), 0, dp(7))
            })
            if (item.tags.isNotEmpty()) panel.addView(ui.chips(item.tags),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            panel.colorKey("resource:" + item.hit.sourceId + ":" + item.hit.id)
            content.addView(panel, HubWidgets(this, palette).groupRow(panel, index, siteItems.size))
        }

        // Search the already-selected source immediately after this screen is ready.
        // Consume the handoff first so back navigation and refresh cannot retrigger.
        val pendingQuery = pendingDiscoveryResourceSearch
        pendingDiscoveryResourceSearch = null
        if (!pendingQuery.isNullOrBlank()) searchNow(pendingQuery)
    }

    private fun bindOrganizeRoot(available: Boolean) {
        if (!available) toolbarTitle.rootAction(null)
        else toolbarTitle.rootAction {
            if (!floatingSearch.isExpanded && activeOrganizeWorkbench?.returnToRoot() == true)
                homeScroll.scrollTo(0, 0)
        }
    }

    private fun configureOrganizeFloatingSearch(workbench: OrganizeWorkbenchPanel, area: String?) {
        if (area == null || !workbench.searchAllowed()) {
            floatingSearch.configure(null)
            return
        }
        floatingSearch.configure(RexMeeFloatingSearch.Spec(
            placeholder = "搜索文件名或路径",
            initialQuery = workbench.currentFileFilter(),
            submit = { keyword -> workbench.filterCurrentResources(keyword) }
        ))
    }

    private data class OrganizeDrive(
        val id: String,
        val name: String,
        val readFolder: (String, Int, String?, String?) -> com.rexmee.app.core.QuarkDrivePage
    )

    private fun organizeDrives(): List<OrganizeDrive> =
        drivePluginStore.all().mapNotNull { spec ->
            when (spec.id) {
                // This is the only provider with an existing organize workflow and session.
                "quark" -> OrganizeDrive(spec.id, spec.name, ::readQuarkPluginFolder)
                else -> null
            }
        }

    private fun showOrganizeHomeToolbar(
        drives: List<OrganizeDrive>, current: OrganizeDrive, select: (OrganizeDrive) -> Unit
    ) {
        pageBackdrop.show(PageRoute.ORGANIZE)
        if (drives.size < 2) {
            setToolbar("整理")
            return
        }
        setToolbar("整理",
            actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
            actionLabel = "接入的网盘") {
            RexMeeDialogs.options(this, "接入的网盘", drives.map { it.name }.toTypedArray(),
                selectedIndex = drives.indexOf(current), keys = drives.map { "plugin:drive:" + it.id }) { index ->
                select(drives[index])
            }
        }
    }

    private var selectedOrganizeDrive: String? = null

    private fun showOrganize() {
        pageBackdrop.show(PageRoute.ORGANIZE)
        val drives = organizeDrives()
        val currentDrive = drives.find { it.id == selectedOrganizeDrive } ?: drives.firstOrNull()
        if (currentDrive == null) {
            setToolbar("整理")
            val ui = HubWidgets(this, palette)
            content.addView(ui.caption("尚未接入可整理的网盘"))
            if (drivePluginStore.find("quark") == null) {
                content.addView(ui.action("官方目录", ActionRole.ORDINARY) { openTrustedPluginCatalog() },
                    LinearLayout.LayoutParams(-1, dp(48)))
            }
            return
        }
        lateinit var workbench: OrganizeWorkbenchPanel
        fun updateHomeToolbar() {
            showOrganizeHomeToolbar(drives, currentDrive) { next ->
                if (next.id != currentDrive.id && activeOrganizeWorkbench === workbench &&
                    !workbench.isRunning()) {
                    selectedOrganizeDrive = next.id
                    workbench.dispose()
                    activeOrganizeWorkbench = null
                    floatingSearch.configure(null)
                    content.removeAllViews()
                    homeScroll.scrollTo(0, 0)
                    showOrganize()
                }
            }
        }
        val filenameCapabilities = MediaFilenameCapabilities(extensionPackageStore, capabilityDispatcher)
        val catalog by lazy { runCatching { readTrustedPluginCatalog() } }
        workbench = OrganizeWorkbenchPanel(this, palette,
            cleanup = com.rexmee.app.core.plugins.MediaCleanupProvider(
                extensionPackageStore, capabilityDispatcher, currentDrive.readFolder),
            mediaOrganizer = com.rexmee.app.core.plugins.MediaOrganizerProvider(
                extensionPackageStore, capabilityDispatcher, currentDrive.readFolder,
                credential = discoverySettings::token),
            readFolder = currentDrive.readFolder,
            onParseFilename = { name ->
                filenameCapabilities.parse(name, catalog.getOrThrow())
            },
            onCheckConflicts = check@{ targets, inventory ->
                val ticket = try {
                    capabilityDispatcher.begin(HostCapabilityRequest(
                        capability = UnifiedPluginCapability(OrganizeConflictRules.CAPABILITY),
                        providerKey = "extensions:" + OrganizeConflictRules.PLUGIN_ID,
                        hostPermissions = setOf(HostPermission.LOCAL_ORGANIZE_RULES),
                        userInitiated = true))
                } catch (error: HostDispatchException) {
                    if (error.code == HostDispatchError.NO_PROVIDER ||
                        error.code == HostDispatchError.NOT_ENABLED) return@check null
                    throw error
                }
                try {
                    val results = extensionPackageStore.runOrganizeConflictCheck(
                        targets, inventory, requireNotNull(ticket.packageEvidence))
                    capabilityDispatcher.complete(ticket, results) { it.size == targets.size }
                } finally {
                    capabilityDispatcher.cancel(ticket)
                }
            },
            onBusyChanged = loadingSink(),
            onRootAvailable = { available ->
                if (activeOrganizeWorkbench != null && activeOrganizeWorkbench === workbench) bindOrganizeRoot(available)
            },
            onPublicationPageChanged = { publishing ->
                pageBackdrop.show(if (publishing) PageRoute.PUBLICATION else PageRoute.LIBRARY)
                toolbarTitle.text = if (publishing) "上架至 Media" else areaTitle("Library")
                if (publishing) homeScroll.scrollTo(0, 0)
            },
            onPageChanged = { area ->
                if (area == null) {
                    updateHomeToolbar()
                } else {
                    pageBackdrop.show(if (area == "Library") PageRoute.LIBRARY else PageRoute.MEDIA)
                    setToolbar(areaTitle(area),
                        back = { workbench.navigateBack() },
                        actionIcon = com.rexmee.app.R.drawable.ms_more_horiz,
                        actionLabel = "$area · 更多操作") { workbench.showMoreActions() }
                }
                bindOrganizeRoot(workbench.canReturnToRoot())
                configureOrganizeFloatingSearch(workbench, area)
            },
            onSearchContextChanged = { area ->
                if (activeOrganizeWorkbench != null && activeOrganizeWorkbench === workbench)
                    bindOrganizeRoot(area != null && workbench.canReturnToRoot())
                if (area == null) floatingSearch.configure(null)
                else configureOrganizeFloatingSearch(workbench, area)
            },
            onSelectionChanged = { active, count, all, area ->
                showOrganizeSelectionChrome(active, count, all, area)
                if (active) floatingSearch.configure(null)
                else activeOrganizeWorkbench?.let { current ->
                    bindOrganizeRoot(current.canReturnToRoot())
                    configureOrganizeFloatingSearch(current, current.searchContext())
                }
            })
        activeOrganizeWorkbench = workbench
        content.addView(workbench.view, LinearLayout.LayoutParams(-1, -2))
        updateHomeToolbar()
    }

    private fun showAi() {
        pageBackdrop.show(PageRoute.AI)
        chatDock.removeAllViews()
        val ui = HubWidgets(this, palette)
        val profile = try { aiSettings.active() } catch (_: Exception) { null }
        if (profile == null) {
            val empty = ui.panel()
            empty.addView(ui.subheading("连接你的 AI 模型"))
            empty.addView(ui.action("AI 设置", ActionRole.PRIMARY) { showAiProfiles() }, LinearLayout.LayoutParams(-1, dp(48)))
            content.addView(empty, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            return
        }
        if (aiHistory.isEmpty() && !aiBusy) content.addView(ui.heading("想聊点什么？"))
        aiHistory.forEach { message ->
            val mine = message.role == "user"
            val row = ui.row()
            val bubble = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                SurfaceInk.ordinary(this, "message:$mine:" + message.content.hashCode(), palette, 14f)
                cleanSurfaceShadow(palette, SurfaceDepth.CARD)
                setPadding(dp(13), dp(12), dp(13), dp(12))
            }
            bubble.addView(ui.caption(if (mine) "你" else profile.name))
            bubble.addView(ui.text(message.content, 14f).apply { setPadding(0, dp(6), 0, 0) })
            if (mine) row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 0.18f))
            row.addView(bubble, LinearLayout.LayoutParams(0, -2, 0.82f))
            if (!mine) row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 0.18f))
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        aiPartialView = null
        if (aiBusy && aiPartial.isBlank()) {
            val spinner = inlineLoadingSpinner(this, palette)
            val waitRow = FrameLayout(this).apply {
                addView(spinner, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
            }
            content.addView(waitRow, LinearLayout.LayoutParams(-1, dp(54)).apply {
                bottomMargin = dp(8)
            })
        }
        if (aiBusy && aiPartial.isNotBlank()) {
            val bubble = ui.panel()
            bubble.addView(ui.caption("${profile.name} · 正在生成"))
            val stream = ui.text(aiPartial, 14f).apply { setPadding(0, dp(7), 0, 0) }
            aiPartialView = stream
            bubble.addView(stream)
            content.addView(bubble, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        if (!aiBusy && aiStatus.isNotBlank()) content.addView(ui.caption(aiStatus).apply {
            setPadding(0, dp(6), 0, dp(10))
        })
        chatDock.addView(AiComposer(this, palette, profile.model, aiDraft, aiBusy,
            onDraft = { aiDraft = it }, onModels = { showModels(profile) },
            onSubmit = { if (aiBusy) aiClient?.cancel() else sendAi(it) }),
            LinearLayout.LayoutParams(-1, -2))
        if (!aiBusy) {
            if (aiHistory.isNotEmpty()) content.addView(ui.action("清空本次对话", if (palette.darkTheme) ActionRole.ORDINARY else ActionRole.DANGER) {
                RexMeeAlertBuilder(this,
                    actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY)).setTitle("清空对话")
                    .setMessage("只清除当前内存里的对话，不删除 API 配置。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空") { _, _ ->
                        aiHistory.clear()
                        aiStatus = "对话已清空"
                        showTab(RexMeeDestinations.AI)
                    }.show()
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        }
        
    }

    private fun showModels(active: AiProfile) {
        if (aiBusy) { notice("请先停止当前 AI 请求"); return }
        val dialog = RexMeeDialogs.bottomDialog(this)
        val ui = HubWidgets(this, palette)
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        aiSettings.profiles().forEach { p ->
            ui.addSection(rows, ModelRows(this, palette, aiSettings, p, false) { choice ->
                dialog.dismiss()
                if (choice.id != active.id) {
                    aiHistory.clear()
                    aiStatus = ""
                }
                showTab(RexMeeDestinations.AI)
            }.view)
        }
        RexMeeDialogs.showModelPicker(this, dialog, ui.subheading("选择模型"), rows)
    }

    private fun showAiProfiles() {
        if (aiBusy) { notice("请先停止当前 AI 请求"); return }
        val current = runCatching { aiSettings.active().name }.getOrDefault("未选择")
        RexMeeDialogs.actions(this, "AI 设置", listOf(
            RexMeeDialogs.Action("服务商", current) { openProviders() },
            RexMeeDialogs.Action("提示词") { notice("提示词暂未开放") },
            RexMeeDialogs.Action("Skill") { notice("Skill 暂未开放") }
        ))
    }

    private fun openProviders() {
        if (aiBusy) return
        chatDock.removeAllViews()
        homeScroll.scrollTo(0, 0)
        lateinit var page: ProviderPage
        page = ProviderPage(this, palette, content, aiSettings,
            exit = { showTab(RexMeeDestinations.AI) },
            changed = { aiHistory.clear(); aiStatus = "" },
            test = ::testAi, message = ::notice,
            toolbar = { title, detail, tap ->
                pageBackdrop.show(if (detail) PageRoute.PROVIDER_DETAIL else PageRoute.PROVIDERS)
                setToolbar(title, back = page::back,
                    actionIcon = when {
                        tap == null -> null
                        detail -> com.rexmee.app.R.drawable.ms_more_horiz
                        else -> com.rexmee.app.R.drawable.ms_add
                    },
                    actionLabel = if (detail) "更多操作" else "添加服务商",
                    action = tap)
            })
        providerBack = page::back
        page.render()
    }

    private fun sendAi(raw: String) {
        if (aiBusy) return
        try {
            val prompt = AiPolicy.prompt(raw)
            val profile = aiSettings.active()
            val key = aiSettings.key(profile)
            val message = AiMessage("user", prompt)
            val context = AiPolicy.context(aiHistory + message)
            aiDraft = ""
            aiHistory.add(message)
            if (aiHistory.size > 50) aiHistory.subList(0, aiHistory.size - 50).clear()
            startAi(profile, key, context, false)
        } catch (e: Exception) { notice(e.message ?: "发送失败") }
    }

    private fun testAi(profile: AiProfile) {
        if (aiBusy) return
        try {
            startAi(profile, aiSettings.key(profile), listOf(AiMessage("user", "请只回复：连接成功")), true)
        } catch (e: Exception) { notice(e.message ?: "无法测试连接") }
    }

    private fun startAi(profile: AiProfile, key: String, context: List<AiMessage>, isTest: Boolean) {
        aiRequestId++
        val requestId = aiRequestId
        aiBusy = true
        aiPartial = ""
        aiStatus = if (isTest) "正在测试 ${profile.name} API …" else "正在等待 ${profile.name} 回复…"
        val client = AiProviderClient()
        aiClient = client
        showTab(4)
        fun finish(status: String, answer: String? = null) {
            if (requestId != aiRequestId || isFinishing || isDestroyed) return
            aiBusy = false
            aiClient = null
            aiPartial = ""
            aiStatus = status
            if (answer != null && !isTest) aiHistory.add(AiMessage("assistant", answer))
            if (activeTab == 4) {
                showTab(4)
                homeScroll.post { homeScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
        client.start(profile, key, context, isTest, object : AiProviderClient.Callback {
            override fun onChunk(text: String) { runOnUiThread {
                if (requestId == aiRequestId && aiBusy && !isTest) {
                    aiPartial += text
                    aiPartialView?.text = aiPartial
                    if (aiPartialView == null && activeTab == 4) showTab(4)
                }
            } }
            override fun onSuccess(text: String) { runOnUiThread {
                finish(if (isTest) "连接测试成功：${profile.name} 已返回真实回复" else "回复完成", text)
            } }
            override fun onError(message: String) { runOnUiThread { finish("请求失败：$message") } }
            override fun onCancelled() { runOnUiThread { finish("本次请求已停止；不完整的回复未加入历史") } }
        })
    }

    private fun notice(value: String) {
        if (!isFinishing && !isDestroyed) RexMeeAlertBuilder(this)
            .setMessage(value).show()
    }
}

internal fun areaTitle(area: String) = when (area) {
    "Library" -> "资源库"
    "Media" -> "媒体库"
    else -> area
}

internal fun TextView.rootAction(action: (() -> Unit)?) {
    setOnClickListener(null)
    isClickable = action != null
    isFocusable = action != null
    contentDescription = if (action == null) null else "$text，返回卡片根目录"
    if (action != null) setOnClickListener { action() }
}
