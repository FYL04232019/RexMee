import com.rexmee.app.core.*

fun main() {
    fun rejects(test: () -> Unit) {
        var rejected = false
        try { test() } catch (_: IllegalArgumentException) { rejected = true }
        check(rejected) { "Expected rejection" }
    }
    check(WebUrlPolicy.normalize("example.org") == "https://example.org")
    check(WebUrlPolicy.normalize("https://example.org/#/login") == "https://example.org/#/login")
    rejects { WebUrlPolicy.normalize("http://example.org") }
    rejects { WebUrlPolicy.normalize("javascript:alert(1)") }
    rejects { WebUrlPolicy.normalize("https://user:pw@example.org") }
    check(AccountKind.WEB_SOURCE != AccountKind.WEB_DRIVE)
    check( AccountKind.valueOf("RSS") == AccountKind.RSS ) // M1 backward compatibility
    check(EndpointPolicy.validateHttps(" https://example.org/feed.xml ") == "https://example.org/feed.xml")
    rejects { EndpointPolicy.validateHttps("http://example.org") }
    rejects { EndpointPolicy.validateHttps("https://user:pw@example.org") }
    rejects { EndpointPolicy.validateHttps("https://example.org/path#fragment") }
    rejects { SourceQuery("   ") }
    check(TaskStateMachine.move(TaskStage.CREATED, TaskStage.PRECHECK) == TaskStage.PRECHECK)
    check(!TaskStateMachine.canMove(TaskStage.CREATED, TaskStage.COMPLETE))
    rejects { TaskStateMachine.move(TaskStage.CREATED, TaskStage.COMPLETE) }
    val film = MediaNaming.movieIdentity("Interstellar.2014.2160p.WEB-DL.mkv")!!
    check(film == MovieIdentity("Interstellar", 2014))
    check(MediaNaming.movieFolder(film) == "Interstellar (2014)")
    val episode = MediaNaming.episodeIdentity("Breaking.Bad.S01E02.1080p.mkv")!!
    check(episode == EpisodeIdentity("Breaking Bad", 1, 2))
    check(MediaNaming.episodeBase(episode) == "Breaking Bad S01E02")
    check(MediaNaming.safeComponent("Movie: Name/2020") == "Movie_ Name_2020")
    check(AiPolicy.model(" deepseek-flash ") == "deepseek-flash")
    rejects { AiPolicy.model("not a model id") }
    check(AiPolicy.model("provider/model:v1") == "provider/model:v1")
    rejects { AiPolicy.model("") }
    rejects { AiPolicy.apiKey("bad key") }
    rejects { AiPolicy.prompt(" ") }
    check(AiPolicy.context((1..20).map { AiMessage("user", "item$it") }).size == 16)
    check(AiPolicy.endpoint("https://api.deepseek.com", AiApiProtocol.OPENAI_CHAT) == "https://api.deepseek.com/chat/completions")
    check(AiPolicy.endpoint("https://api.deepseek.com/v1", AiApiProtocol.OPENAI_CHAT) == "https://api.deepseek.com/v1/chat/completions")
    check(AiPolicy.endpoint("https://example.org/compatible-mode/v1/chat/completions", AiApiProtocol.OPENAI_CHAT) == "https://example.org/compatible-mode/v1/chat/completions")
    check(AiPolicy.endpoint("https://api.anthropic.com", AiApiProtocol.ANTHROPIC_MESSAGES) == "https://api.anthropic.com/v1/messages")
    check(AiPolicy.endpoint("https://api.anthropic.com/v1", AiApiProtocol.ANTHROPIC_MESSAGES) == "https://api.anthropic.com/v1/messages")
    rejects { AiPolicy.baseUrl("http://api.deepseek.com") }
    rejects { AiPolicy.baseUrl("https://user:password@api.example.com") }
    rejects { AiPolicy.baseUrl("https://api.example.com?api_key=secret") }
    rejects { AiPolicy.baseUrl("https://localhost/v1") }
    rejects { AiPolicy.baseUrl("https://127.0.0.1/v1") }
    rejects { AiPolicy.baseUrl("https://api.example.com/#test") }
    rejects { AiPolicy.baseUrl("https://api.example.com/../admin") }
    val p = AiPolicy.profile("11111111-1111-4111-8111-111111111111", " My API ",
        AiApiProtocol.ANTHROPIC_MESSAGES, "https://api.anthropic.com", "claude-test-model")
    check(p.name == "My API" && p.protocol == AiApiProtocol.ANTHROPIC_MESSAGES)
    val eventParser = AiSseEventParser()
    check(eventParser.line("event: content_block_delta") == null)
    check(eventParser.line("data: {\"type\":\"content_block_delta\"}") == null)
    val e = eventParser.line("")!!
    check(e.type == "content_block_delta" && e.data.contains("content_block_delta"))
    val sse = AiSseParser()
    check(sse.line(": heartbeat") == null)
    check(sse.line("data: {\"choices\":[]}" ) == null)
    check(sse.line("") == "{\"choices\":[]}")
    check(sse.line("data: first") == null)
    check(sse.line("data: second") == null)
    check(sse.line("\r") == "first\nsecond")
    check(sse.line("data: [DONE]") == null)
    check(sse.flush() == "[DONE]")
    val urlA = "https://pan.quark.cn/s/abc123?pwd=7890"
    val urlB = "https://pan.quark.cn/s/xyz890"
    val appCommand = "复制整段内容，打开夸克APP。 奇咯咧 /~98a83alRlk~:/"
    val entries = SearchPresentation.shareEntries(listOf(urlA, urlB), listOf(appCommand))
    check(entries.map { it.label } == listOf("分享链接 1", "分享链接 2", "分享口令"))
    check(entries.map { it.raw } == listOf(urlA, urlB, appCommand))
    check(entries.map { it.isAppCommand } == listOf(false, false, true))
    check(SearchPresentation.shareEntries(emptyList(), emptyList()).isEmpty())
    check(SearchPresentation.shareEntries(emptyList(), listOf(appCommand)).single().raw == appCommand)
    // Site URLs and reply options are now provided by a plugin manifest, not Kotlin.
    val site = SitePluginSpec("example-site", "Example", "1.0.0", "https://example.org",
        "https://example.org/search.htm?keyword={query}",
        setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION))
    check(site.searchUrl("超级马力欧") ==
        "https://example.org/search.htm?keyword=%E8%B6%85%E7%BA%A7%E9%A9%AC%E5%8A%9B%E6%AC%A7")
    rejects { site.searchUrl(" ") }
    rejects { site.searchUrl("x".repeat(81)) }
    check(SharePayloadValidator.quarkAppShareText(
        "复制整段内容，打开「夸克网盘APP」即可获取。 祄低并咧及并诶了期有袄汢 /~98a83alRlk~:/"
    ).contains("/~98a83alRlk~:/"))
    rejects { SharePayloadValidator.quarkAppShareText("https://pan.quark.cn/s/abc123") }
    rejects { SharePayloadValidator.quarkAppShareText("复制整段内容，打开夸克网盘APP，马上获取（没有口令）") }
    check(SharePayloadValidator.quarkShareUrl("https://pan.quark.cn/s/abc123?pwd=test") == "https://pan.quark.cn/s/abc123?pwd=test")
    rejects { SharePayloadValidator.quarkShareUrl("https://pan.quark.cn.evil.com/s/abc123") }
    val baseNavigation = NavigationPolicy.default
    check(baseNavigation.visibleOrder == listOf(2, 0, 1, 3, 4))
    check(baseNavigation.startTab == RexMeeDestinations.SEARCH)
    check(NavigationPolicy.restore(null, null, null, null) == baseNavigation)
    val noAi = NavigationPolicy.toggle(baseNavigation, RexMeeDestinations.AI, false)
    check(noAi.visibleOrder == listOf(2, 0, 1, 3))
    val noOrganize = NavigationPolicy.toggle(noAi, RexMeeDestinations.ORGANIZE, false)
    check(noOrganize.visibleOrder == listOf(2, 0, 1))
    rejects { NavigationPolicy.toggle(noOrganize, RexMeeDestinations.DRIVES, false) }
    val reordered = NavigationPolicy.moveVisible(noAi, RexMeeDestinations.DRIVES, -1)
    check(reordered.visibleOrder == listOf(2, 1, 0, 3))
    check(NavigationPolicy.moveVisible(noAi, RexMeeDestinations.SEARCH, -1) == noAi)
    check(NavigationPolicy.moveVisible(noAi, RexMeeDestinations.AI, 1) == noAi)
    val launch = NavigationPolicy.selectStart(noAi, RexMeeDestinations.DRIVES)
    check(launch.startTab == RexMeeDestinations.DRIVES)
    val afterHide = NavigationPolicy.toggle(launch, RexMeeDestinations.DRIVES, false)
    check(afterHide.startTab == RexMeeDestinations.SEARCH)
    rejects { NavigationPolicy.selectStart(noAi, RexMeeDestinations.AI) }
    check(NavigationPolicy.restore("1,2,0,3,4", "1,2,0", "1", "DARK") ==
        NavigationConfig(listOf(1, 2, 0, 3, 4), setOf(0, 1, 2), 1, RexMeeThemeMode.DARK))
    check(NavigationPolicy.restore("0,0,0", "", "99", "BOGUS") == baseNavigation)
    check(NavigationPolicy.restore("2,0,1,3,4", "2,0,1", "4", "LIGHT").startTab == 2)
    check(NavigationPolicy.toggle(noAi, RexMeeDestinations.AI, true).visible.size == 5)
    check(baseNavigation.visibleOrder.size == 5)
    val realLink = "https://pan.quark.cn/s/abc123?pwd=K9Za"
    val realCommand = "复制整段内容，打开夸克网盘APP /~98a83alRlk~:/"
    val visible = SearchPresentation.displayShares(listOf(realLink), listOf(realCommand))
    check(visible.contains(realLink) && visible.contains(realCommand))
    check(visible.indexOf(realLink) < visible.indexOf(realCommand))
    check(!visible.contains("未验证有效性") && !visible.contains("..."))
    val many = SearchPresentation.displayShares(listOf(realLink, "https://pan.quark.cn/s/abc456"), listOf(realCommand))
    check(many.contains("分享链接 1") && many.contains("分享链接 2"))
    check(SearchPresentation.displayShares(emptyList(), emptyList()).isEmpty())
    check(SearchPresentation.resourceStatus(false, "", 0, 0) == "尚未检查原帖")
    check(SearchPresentation.resourceStatus(false, "", 0, 0, true) == "正在检查原帖…")
    check(SearchPresentation.resourceAction(false, "", 0, 0, true) == "检查中")
    check(SearchPresentation.resourceAction(false, "", 0, 0) == "检查原帖")
    check(SearchPresentation.resourceAction(true, "REPLY_REQUIRED", 0, 0) == "回复")
    check(SearchPresentation.resourceAction(true, "LOGIN_REQUIRED", 0, 0) == "登录")
    check(SearchPresentation.resourceAction(true, "CHECK_FAILED", 0, 0) == "重试")
    check(SearchPresentation.resourceAction(true, "NO_LINK_VISIBLE", 0, 0) == "查看原帖")
    check(SearchPresentation.resourceAction(true, "REPLY_REQUIRED", 1, 0) == "复制")
    check(SearchPresentation.resourceAction(true, "LOGIN_REQUIRED", 0, 1) == "复制")
    check(SearchPresentation.resourceStatus(true, "REPLY_REQUIRED", 0, 0) == "需要回复")
    check(SearchPresentation.resourceStatus(true, "LOGIN_REQUIRED", 0, 0) == "需要登录")
    check(SearchPresentation.resourceStatus(true, "REPLY_REQUIRED", 0, 1).startsWith("已提取分享口令"))
    check(SearchPresentation.resourceStatus(true, "", 1, 0).startsWith("已提取分享链接"))
    check(SearchPresentation.resourceStatus(true, "", 1, 1).startsWith("已取得分享信息"))
    check(!SearchPresentation.resourceStatus(true, "", 1, 1).contains(realLink))
    check(!SearchPresentation.resourceStatus(true, "", 0, 1).contains(realCommand))
    check(SearchPresentation.displayShares(listOf(realLink), listOf(realCommand)).contains(realLink))
    check(!SearchPresentation.resourceStatus(true, "", 0, 1).contains("已转存"))
    rejects { SearchPresentation.resourceStatus(true, "", -1, 0) }
    println("PASS: M2 + AI-02 + M3-04 + UI-01 + UI-02 search presentation")
}
// M5-01 plugin tests run separately in PluginSmoke.kt.
