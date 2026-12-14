package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.*
import com.rexmee.app.core.plugins.MediaOrganizerProvider
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.storage.LibraryMovieBindingStore
import io.mockk.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryPublicationUiTest {
    private val raw = "download_007.mkv"
    private val folder = "Arrival (2016)"
    private val finalName = "$folder.mkv"
    private val movie = DiscoveryTitle(329865, "Arrival", "Arrival", "", "2016", null, null, "movie")
    private val source = ScannedCloudItem("Library", "film", "lib", "/Library/$raw", raw, false, 1234L)
    private val files = mutableListOf(
        QuarkDriveEntry("lib", "Library", true, null, null, "0"),
        QuarkDriveEntry("media", "Media", true, null, null, "0"),
        QuarkDriveEntry("movies", "Movies", true, null, null, "media"),
        QuarkDriveEntry("film", raw, false, source.size, null, "lib"))
    private val writes = mutableListOf<String>()
    private val rules = MediaOrganizerRules.parse("""{"schemaVersion":2,"sourceArea":"Library",
        "targetArea":"Media","driveProvider":"quark","extensions":["mkv"],
        "destinations":{"MOVIE":"movieWork","SERIES":"seriesSeason"},
        "markers":{"preserve":"[保全] ","restrict":"[受限] ","inherit":true,"precedence":["restrict","preserve"],"guard":["source","destination"],"rename":"drive.file.rename"},
        "steps":["verifySourceAndDestination","moveFile","verifyMove","recordPublished"]}""", "test")
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage = { id, _, _, _ ->
        val rows = files.filter { it.parentFid == id }
        QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, rows, rows.size)
    }
    private val conflicts: PublicationConflicts = { targets, inventory ->
        OrganizeConflictRules.evaluate("""{"schemaVersion":1,"caseSensitive":false,
            "order":["batchConflict","occupied","incomplete","sameFile","available"]}""", targets, inventory)
    }

    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun dialog() = ShadowDialog.getLatestDialog()
    private fun contents() = dialog()?.window?.decorView?.tree().orEmpty()
    private fun labels() = contents().filterIsInstance<TextView>().map { it.text.toString() }
    private fun await(predicate: () -> Boolean) {
        repeat(600) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(10)
        }
        error("Timed out: " + labels() + " writes=" + writes)
    }
    private fun button() = (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)

    @Test fun discoveryCardsOpenScrollableDetailsAndKeepSearch() = discoveryCards(false)

    @Config(qualifiers = "w320dp-h568dp-night")
    @Test fun narrowDiscoveryWithLargeText() = discoveryCards(true)

    private fun discoveryCards(dark: Boolean) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        if (dark) {
            val res = activity.resources
            @Suppress("DEPRECATION")
            res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
                fontScale = 1.6f
            }, res.displayMetrics)
        }
        val list = android.widget.LinearLayout(activity)
        val viewport = android.widget.ScrollView(activity)
        viewport.addView(list)
        activity.setContentView(viewport)
        var searched = ""
        val panel = DiscoveryPanel(activity, RexMeeColors.forDark(dark),
            DiscoverySettingsStore(activity), { searched = it }, viewport = viewport)
        val rows = listOf(
            DiscoveryTitle(1, "泥面人", "Clayface", "简介".repeat(300), "2026", 7.7, null, "movie"),
            DiscoveryTitle(2, "青春共体", "The Body", "简介", "2026", 8.0, null, "tv"),
            DiscoveryTitle(3, "片名".repeat(36), "", "", "", null, null, "movie"))
        try {
            panel.javaClass.getDeclaredField("results").apply { isAccessible = true }.set(panel, list)
            panel.javaClass.getDeclaredMethod("append", List::class.java)
                .apply { isAccessible = true }.invoke(panel, rows)
            rows.forEachIndexed { i, title ->
                val card = list.tree().single { it.contentDescription?.startsWith(title.title) == true }
                val before = card.tree().filterIsInstance<TextView>().map { it.textSize to it.currentTextColor }
                card.performClick()
                val kind = if (i == 1) "剧集" else "电影"
                val score = if (i == 0) "7.7" else "8.0"
                assertTrue(labels().containsAll(listOf(title.title, kind)))
                assertFalse(labels().contains("搜索"))
                if (i < 2) {
                    assertTrue(labels().containsAll(listOf(title.originalTitle, "TMDB $score", title.year, title.overview)))
                } else {
                    assertFalse(labels().any { it == "2026" || it == "0.0" })
                }
                val badge = contents().filterIsInstance<TextView>().single { it.text.toString() == kind }
                val tags = badge.parent as ViewGroup
                val limit = (140 * activity.resources.displayMetrics.density).toInt()
                tags.measure(View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                tags.layout(0, 0, limit, tags.measuredHeight)
                assertEquals(if (i < 2) 3 else 1, tags.childCount)
                for (index in 0 until tags.childCount) {
                    val child = tags.getChildAt(index)
                    assertFalse(child.isClickable)
                    assertTrue(child.width > 0 && child.right <= limit && child.bottom <= tags.height)
                    assertEquals(child.paddingTop, child.paddingRight)
                }
                assertFalse(labels().any { "原名：" in it || (i == 2 && "TMDB" in it) })
                assertTrue(contents().any { it is android.widget.ScrollView })
                contents().filterIsInstance<TextView>().single { it.text.toString() == title.title }.performClick()
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(title.title, searched)
                assertFalse(dialog().isShowing)
                assertEquals(before, card.tree().filterIsInstance<TextView>().map { it.textSize to it.currentTextColor })
            }
        } finally { panel.dispose() }
    }

    @Test fun nativeDriveCardDropsLateChild() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(true)
        val title = TextView(activity)
        val gate = java.util.concurrent.CountDownLatch(1)
        val started = java.util.concurrent.CountDownLatch(1)
        val finished = java.util.concurrent.CountDownLatch(1)
        val card = "个人云盘"
        lateinit var browser: QuarkNativeBrowserPanel
        browser = QuarkNativeBrowserPanel(activity, HubWidgets(activity, colors), { true }, colors,
            readFolder = { id, _, _, _ ->
                if (id == "22") {
                    started.countDown()
                    gate.await(5, java.util.concurrent.TimeUnit.SECONDS)
                    finished.countDown()
                }
                val name = when (id) { "0" -> "同名"; "11" -> "二层"; else -> "旧结果" }
                val child = when (id) { "0" -> "11"; "11" -> "22"; else -> "33" }
                QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                    listOf(QuarkDriveEntry(child, name, true, null, null, id)), 1)
            }, searchDrive = reader, resolveSearchPath = { _, _, _ -> null },
            rootTitle = card, onFolderChanged = { _, root ->
                title.text = card
                if (root) title.rootAction(null) else title.rootAction { browser.returnToRoot() }
            })
        activity.setContentView(browser.view)
        fun row(name: String) = browser.view.tree().find { it.contentDescription == "文件夹 $name" }
        browser.loadRoot()
        await { row("同名") != null }
        assertFalse(title.performClick())
        row("同名")!!.performClick()
        await { row("二层") != null }
        assertTrue(browser.back())
        await { row("同名") != null }
        row("同名")!!.performClick()
        await { row("二层") != null }
        row("二层")!!.performClick()
        await { started.count == 0L }
        assertEquals(card, title.text.toString())
        assertTrue(title.performClick())
        gate.countDown()
        await { finished.count == 0L && row("同名") != null }
        assertNull(row("旧结果"))
        assertFalse(browser.back())
        assertFalse(title.performClick())
        browser.dispose()
        assertTrue(writes.isEmpty())
    }

    @Test fun bothCardsKeepTheirOwnRoots() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val title = TextView(activity)
        val organizer = mockk<MediaOrganizerProvider>(relaxed = true)
        lateinit var panel: OrganizeWorkbenchPanel
        for ((id, parent) in listOf("a" to "lib", "b" to "media")) {
            files.add(QuarkDriveEntry(id, "同名", true, null, null, parent))
            files.add(QuarkDriveEntry(id+"2", "二层", true, null, null, id))
        }
        panel = OrganizeWorkbenchPanel(activity, RexMeeColors.forDark(false),
            readFolder = reader, onSuggestFilename = { error("unexpected suggestion") },
            onCheckConflicts = conflicts, mediaOrganizer = organizer,
            onPageChanged = { title.text = it?.let(::areaTitle) ?: "整理" },
            onRootAvailable = { enabled ->
                if (enabled) title.rootAction { panel.returnToRoot() } else title.rootAction(null)
            })
        activity.setContentView(panel.view)
        fun row(name: String) = panel.view.tree().find { it.contentDescription == "文件夹 $name" }
        fun path(value: String) = await { !panel.isRunning() &&
            panel.view.tree().filterIsInstance<TextView>().any { it.text.toString() == value } }
        for ((area, label) in listOf("Library" to "资源库", "Media" to "媒体库")) {
            panel.view.tree().first { it.contentDescription == area + "，进入资源库" }.performClick()
            await { !panel.isRunning() && row("同名") != null }
            assertFalse(title.performClick())
            row("同名")!!.performClick()
            path("/$area/同名")
            row("二层")!!.performClick()
            path("/$area/同名/二层")
            assertTrue(panel.navigateBack())
            path("/$area/同名")
            panel.view.tree().first { it.contentDescription == "选择资源：二层" }.performClick()
            assertFalse(panel.returnToRoot())
            panel.leaveMultiSelection()
            row("二层")!!.performClick()
            path("/$area/同名/二层")
            assertEquals(label, title.text.toString())
            assertTrue(title.contentDescription.toString().contains("返回卡片根目录"))
            assertTrue(title.performClick())
            path("/$area")
            assertFalse(title.performClick())
            assertTrue(panel.navigateBack())
            assertEquals("整理", title.text.toString())
        }
        verify(exactly = 0) { organizer.mark(any(), any(), any(), any(), any()) }
        panel.dispose()
        assertTrue(writes.isEmpty())
    }

    @After fun clean() = unmockkAll()
    @Test fun afterLostMoveResponseUseLiveDestination() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        val target = ScannedCloudItem("Media", "work", "movies", "/Media/Movies/$folder", folder, true, null)
        files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
        files.removeAll { it.fid == "film" }
        files.add(QuarkDriveEntry("film", finalName, false, source.size, null, "work"))
        val draft = LibraryPublishDraft(source.copy(name = finalName, path = "/Library/$finalName"),
            target, PublishMediaType.MOVIE, listOf(PublishFolder("lib", "Library")),
            listOf(PublishFolder("media", "Media"), PublishFolder("movies", "Movies"),
                PublishFolder("work", folder)), finalName, "test")
        mockkObject(QuarkDriveBrowser, QuarkFileMove, QuarkMovieOrganizer)
        every { QuarkDriveBrowser.listFolder(any(), any(), any(), any()) } answers {
            reader(firstArg(), 1, null, null)
        }
        every { QuarkMovieOrganizer.readyForPublication(any(), any()) } returns true
        every { QuarkFileMove.moveAndWait(any(), any(), any(), any()) } answers { error("duplicate move") }
        assertTrue(rules.execute(ctx, draft, "fixture", "fixture") { true }.published)
        files.add(QuarkDriveEntry("other", finalName, false, source.size, null, "work"))
        assertFalse(rules.execute(ctx, draft, "fixture", "fixture") { true }.published)
        verify(exactly = 0) { QuarkFileMove.moveAndWait(any(), any(), any(), any()) }
    }
    @Test fun retire097OnlyOnce() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        val stores = mapOf(
            "rexmee_library_resource_policy_v1" to listOf("audit","audit_seq","policy:normal","policy:restricted","policy:kept"),
            "rexmee_quark_publication_v1" to listOf("pending","pending_return"),
            "rexmee.quark.movie-organize.v1" to listOf("pending"),
            "rexmee.media.maintenance.v1" to listOf("pending"),
            "rexmee.media.empty.cleanup.v1" to listOf("pending_delete"),
            "rexmee.scrape.upload.v1" to listOf("pending"),
            "rexmee.scrape.image.replacement.v1" to listOf("pending"),
            "rexmee_quark_move_probe" to listOf("pending_move"),
            "rexmee_quark_organize_probe_v1" to listOf("pending")
        )
        val keep = listOf("returned:film","published:done","login","plugin","tmdb")
        for ((store, keys) in stores) {
            val edit = ctx.getSharedPreferences(store, 0).edit()
            keys.forEach { edit.putString(it, "old") }
            keep.forEach { edit.putString(it, "untouched") }
            edit.commit()
        }
        val pub = ctx.getSharedPreferences("rexmee_quark_publication_v1", 0)
        pub.edit().putString("published:film", """{"state":"MEDIA_REVOKED_PENDING_RETURN","fileId":"film","revokedAt":123}""").commit()
        LibraryMovieBindingStore(ctx).save(source, movie)
        repeat(2) {
            com.rexmee.app.RetiredCloudState.clean(ctx)
            for ((store, keys) in stores) {
                val prefs = ctx.getSharedPreferences(store, 0)
                keys.forEach { assertFalse(prefs.contains(it)) }
                keep.forEach { assertEquals("untouched", prefs.getString(it, null)) }
            }
            val row = JSONObject(pub.getString("published:film", null)!!)
            assertEquals("MEDIA_PUBLISHED_VERIFIED", row.getString("state"))
            assertFalse(row.has("revokedAt"))
            assertNotNull(LibraryMovieBindingStore(ctx).read(source))
        }
    }

    @Test fun inheritedRestrictionWins() {
        val path = "/Library/[受限] parent/[保全] child/[保全] clip.mp4"
        assertEquals(LibraryCareState.RESTRICTED, rules.effective(path).state)
        assertTrue(rules.effective(path).reason.endsWith("/Library/[受限] parent"))
        assertEquals("clip.mp4", rules.markedName("[保全] [受限] clip.mp4", LibraryCareState.NORMAL))
        assertTrue(runCatching { rules.guardPath(path) }.isFailure)
    }

    @Test fun protectedOverflow() = exercise(false, true, "protected")
    @Test fun protectedLongPress() = exercise(true, true, "protected")
    @Test fun newlyRestrictedOverflow() = exercise(false, true, "lateMark")
    @Test fun newlyRestrictedLongPress() = exercise(true, true, "lateMark")
    @Test fun markInheritedDetail() = exercise(false, false, "inherited")
    @Test fun markLibraryFile() = exercise(true, false, "markFile")
    @Test fun markMediaFolder() = exercise(true, false, "markFolder")

    private fun exercise(longPress: Boolean, bound: Boolean, mode: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val raw = when (mode) {
            "protected" -> "[保全] " + this.raw
            "inherited" -> "[保全] " + "大话西游之月光宝盒".repeat(12) + ".mkv"
            else -> this.raw
        }
        val source = this.source.copy(name = raw, path = "/Library/$raw")
        val filmIndex = files.indexOfFirst { it.fid == "film" }
        files[filmIndex] = files[filmIndex].copy(name = raw)
        if (mode == "inherited") {
            files.add(QuarkDriveEntry("parent", "[受限] 上级目录", true, null, null, "lib"))
            files[filmIndex] = files[filmIndex].copy(parentFid = "parent")
            val res = activity.resources
            @Suppress("DEPRECATION")
            res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
                fontScale = 1.5f
            }, res.displayMetrics)
        }
        mockkObject(LibraryResourcePolicy)
        every { LibraryResourcePolicy.rules(any()) } returns rules
        if (bound) LibraryMovieBindingStore(ctx).save(source, movie)
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(MetadataCapabilityHost, QuarkDriveBrowser, QuarkFileMove,
            QuarkScrapeAssetUploader, MediaScrapeNaming)
        mockkObject(QuarkMovieOrganizer, recordPrivateCalls = true)
        every { MetadataCapabilityHost.searchMovie(any(), any()) } returns listOf(movie)
        every { MetadataCapabilityHost.movieTitles(any(), any(), any()) } returns emptyList()
        every { MetadataCapabilityHost.movieDetail(any(), any()) } returns TmdbMovieMetadata(
            movie.id, "Arrival", "Arrival", "plot", 2016, "2016-11-11", 8.0, 116, "",
            emptyList(), emptyList(), emptyList(), null, "https://fixture.invalid/front.jpg",
            "https://fixture.invalid/back.jpg")
        every { MetadataCapabilityHost.downloadImage(any()) } returns byteArrayOf(1,2,3)
        every { MediaScrapeNaming.propose(raw, "Arrival", 2016, movie.id) } returns
            ScrapeReadyMovieName(folder, finalName, null, movie.id, raw, packageHash = "fixture")
        every { MediaScrapeNaming.requireCurrent(any()) } just Runs
        every { QuarkDriveBrowser.listFolder(any(), any(), any(), any()) } answers {
            reader(firstArg(), 1, null, null)
        }
        every { QuarkMovieOrganizer["post"](any<String>(), any<JSONObject>(), any<String>(), any<String>()) } answers {
            val request = secondArg<JSONObject>()
            val name = request.getString("file_name")
            writes.add(name)
            if (request.has("fid")) {
                val i = files.indexOfFirst { it.fid == request.getString("fid") }
                files[i] = files[i].copy(name = name)
                if (mode.startsWith("mark")) throw java.io.IOException("response lost after rename")
            } else files.add(QuarkDriveEntry("work", name, true, null, null, request.getString("pdir_fid")))
            Unit
        }
        every { QuarkFileMove.moveAndWait(any(), any(), any(), any()) } answers {
            writes.add("move")
            val i = files.indexOfFirst { it.fid == firstArg<String>() }
            if (mode != "pending") files[i] = files[i].copy(parentFid = secondArg())
            ""
        }
        every { QuarkScrapeAssetUploader.upload(any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            val name = arg<String>(3)
            val data = arg<ByteArray>(4)
            if (name == "movie.nfo") check(String(data).contains("Arrival"))
            writes.add(name)
            if (mode == "partial" && name == "movie.nfo")
                return@answers ScrapeUploadResult(false, "测试上传失败")
            files.add(QuarkDriveEntry(name, name, false, data.size.toLong(), null, arg<ScannedCloudItem>(2).fid))
            ScrapeUploadResult(true, "verified")
        }
        val stages = listOf("复核来源、目标与素材", "创建并核实作品目录", "改名并核实文件名",
            "移动正片至作品目录", "回读来源与最终位置", "补全 海报.jpg", "补全 背景图.jpg",
            "生成 NFO", "收尾核验 · 汇总回读结果")
        val resume = java.util.concurrent.Semaphore(0)
        val organizer = mockk<MediaOrganizerProvider>()
        every { organizer.unavailableReason() } returns null
        every { organizer.mark(any(), any(), any(), any(), any()) } answers {
            rules.markCloudName(firstArg(), secondArg(), thirdArg(), "fixture", "fixture", reader) { true }
        }
        every { organizer.reviewMovie(any(), any(), any()) } answers {
            rules.reviewMovie(firstArg(), secondArg(), thirdArg(), 1L, 1L)
        }
        every { organizer.publishMovie(any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            val deliver = arg<(String) -> Unit>(8)
            val cancelled = arg<() -> Boolean>(7)
            rules.publishMovie(ctx, secondArg(), thirdArg(), "fixture", "fixture", "fixture", reader,
                conflicts, { !cancelled() }, { message ->
                    deliver(message)
                    if (mode in setOf("execute", "partial", "pending", "stop") && message in stages)
                        check(resume.tryAcquire(15, java.util.concurrent.TimeUnit.SECONDS))
                })
        }
        val existing = mode in setOf("retain", "cancelExisting", "lateImage", "lateNfo")
        if (existing) {
            files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
            if (mode != "lateImage") files.add(QuarkDriveEntry("oldP", "Poster.PNG", false, 21L, null, "work"))
            files.add(QuarkDriveEntry("oldF", "fanart.webp", false, 22L, null, "work"))
            if (mode != "lateNfo") files.add(QuarkDriveEntry("oldN", "movie.nfo", false, 23L, null, "work"))
        }
        if (mode == "conflict") {
            files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
            files.add(QuarkDriveEntry("other", finalName, false, 42L, null, "work"))
        }
        if (mode == "media" || mode == "batch") {
            files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
            files.removeAll { it.fid == "film" }
            files.add(QuarkDriveEntry("film", finalName, false, source.size, null, "work"))
            val organized = source.copy(area = "Media", parentFid = "work", name = finalName,
                path = "/Media/Movies/$folder/$finalName")
            com.rexmee.app.storage.MediaMovieBindingStore(ctx).save(organized, movie)
            every { MediaScrapeNaming.propose(finalName, "Arrival", 2016, movie.id) } returns
                ScrapeReadyMovieName(folder, finalName, null, movie.id, finalName, packageHash = "fixture")
        }
        val panel = OrganizeWorkbenchPanel(activity, RexMeeColors.forDark(false),
            readFolder = reader, onSuggestFilename = { error("manual search") },
            onCheckConflicts = conflicts, mediaOrganizer = organizer)
        activity.setContentView(panel.view)
        fun option(title: String) = contents().filterIsInstance<TextView>().single { it.text.toString() == title }
        if (mode == "inherited") {
            panel.view.tree().first { it.contentDescription == "Library，进入资源库" }.performClick()
            fun circleFor(name: String) = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
            await { circleFor("[受限] 上级目录") != null && !panel.isRunning() }
            (circleFor("[受限] 上级目录")!!.parent as View).performClick()
            await { circleFor(raw) != null && !panel.isRunning() }
            (circleFor(raw)!!.parent as View).performClick()
            fun detail() = panel.view.tree().filterIsInstance<TextView>()
            assertTrue(detail().any { it.text.toString() == raw && it.maxLines == 2 })
            detail().first { it.text.startsWith("状态") && it.text.contains("上级限制") }.performClick()
            assertTrue(option("保全").isSelected)
            option("普通").performClick()
            assertTrue(labels().any { "上级限制仍然有效" in it })
            assertTrue(labels().any { "/Library/[受限] 上级目录" in it })
            val decor = requireNotNull(dialog().window).decorView
            fun px(dp: Int) = activity.rexDp(dp.toFloat()).toInt()
            fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(px(dp), View.MeasureSpec.EXACTLY)
            decor.measure(exact(320), exact(560))
            decor.layout(0, 0, px(320), px(560))
            for (group in listOf(listOf("普通","保全","限制"), listOf("取消","确认"))) {
                val controls = group.map { option(it) }
                assertTrue(controls.all { it.width > 0 && it.height >= px(48) })
                assertEquals(1, controls.map { it.height }.distinct().size)
                assertEquals(1, controls.map { it.width }.distinct().size)
            }
            assertEquals(px(8), option("确认").left - option("取消").right)
            val pos = IntArray(2)
            option("确认").getLocationInWindow(pos)
            assertTrue(pos[1] + option("确认").height <= decor.height)
            assertEquals(2, option(raw).maxLines)
            assertTrue(writes.isEmpty())
            option("确认").performClick()
            await { !panel.isRunning() && writes.isNotEmpty() }
            assertEquals(listOf(raw.removePrefix("[保全] ")), writes)
            assertTrue(detail().any { it.text.contains("上级限制") })
            panel.dispose()
            return
        }
        if (mode.startsWith("mark")) {
            val folderMode = mode == "markFolder"
            val area = if (folderMode) "Media" else "Library"
            val name = if (folderMode) "Movies" else raw
            val item = if (folderMode) ScannedCloudItem("Media", "movies", "media", "/Media/Movies", name, true, null) else source
            panel.view.tree().first { it.contentDescription == area + "，进入资源库" }.performClick()
            fun control() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
            await { control() != null && !panel.isRunning() }
            control()!!.performClick()
            fun open() {
                val action = panel.selectedActions().single { it.label == "状态" }
                assertEquals(com.rexmee.app.R.drawable.ms_tune, action.iconRes)
                action.run()
                assertTrue(labels().contains("状态"))
            }
            open()
            assertTrue(option("普通").isSelected)
            option("限制").performClick()
            assertTrue(option("限制").isSelected)
            option("取消").performClick()
            open()
            option("确认").performClick()
            open()
            option("保全").performClick()
            assertTrue(writes.isEmpty())
            verify(exactly = 0) { organizer.mark(any(), any(), any(), any(), any()) }
            val confirm = option("确认")
            confirm.performClick()
            confirm.performClick()
            await { !panel.isRunning() }
            val marked = "[保全] " + name
            assertEquals(listOf(marked), writes)
            fun applyMark(file: ScannedCloudItem, state: LibraryCareState) =
                rules.markCloudName(file, state, true, "fixture", "fixture", reader) { true }
            assertTrue(applyMark(item, LibraryCareState.PROTECTED).message.contains("未重复"))
            val changed = item.copy(name = marked, path = "/$area/$marked")
            files.add(QuarkDriveEntry("conflict", name, folderMode, null, null, item.parentFid))
            assertTrue(runCatching { applyMark(changed, LibraryCareState.NORMAL) }.isFailure)
            assertEquals(1, writes.size)
            fun selectMarked(current: String, state: String, next: String) {
                val row = panel.view.tree().first { it.contentDescription == "选择资源：$current" }
                row.performClick()
                open()
                assertTrue(option(state).isSelected)
                option(next).performClick()
                option("确认").performClick()
                await { !panel.isRunning() }
            }
            selectMarked(marked, "保全", "普通")
            assertTrue(dialog().isShowing && labels().any { "同名" in it })
            assertEquals(1, writes.size)
            option("取消").performClick()
            files.removeAll { it.fid == "conflict" }
            open()
            option("普通").performClick()
            option("确认").performClick()
            await { !panel.isRunning() }
            assertEquals(listOf(marked, name), writes)
            selectMarked(name, "普通", "限制")
            val restricted = "[受限] " + name
            assertEquals(listOf(marked, name, restricted), writes)
            selectMarked(restricted, "限制", "普通")
            assertEquals(name, files.single { it.fid == item.fid }.name)
            assertEquals(listOf(marked, name, restricted, name), writes)
            assertFalse(QuarkMoveGate.active)
            assertFalse(ctx.getSharedPreferences("rexmee_quark_publication_v1", 0).contains("pending"))
            return
        }
        fun visibleText(value: String) = panel.view.tree().filterIsInstance<TextView>()
            .any { it.isShown && it.text.toString() == value }
        if (mode == "media" || mode == "batch") {
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            fun select(name: String): View {
                fun control() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
                await { control() != null && !panel.isRunning() }
                return control()!!
            }
            (select("Movies").parent as View).performClick()
            (select(folder).parent as View).performClick()
            if (mode == "batch") {
                select(finalName)
                panel.showMoreActions()
                contents().single { it.contentDescription == "批量整理" && it.isClickable }.performClick()
            } else {
                select(finalName).performClick()
                panel.organizeSelectedResources()
            }
            await { "确认" in labels() }
            button().performClick()
            await { "确认执行" in labels() }
            button().performClick()
            await { labels().any { it.startsWith("整理完成") } }
            assertEquals(listOf("poster.jpg", "fanart.jpg", "movie.nfo"), writes)
            assertTrue(files.any { it.fid == "film" && it.parentFid == "work" && it.name == finalName })
            verify(exactly = 0) { organizer.publishMovie(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
            panel.dispose()
            return
        }
        panel.view.tree().first { it.contentDescription == "Library，进入资源库" }.performClick()
        fun circle() = panel.view.tree().find { it.contentDescription == "选择资源：$raw" }
        await { circle() != null }
        val row = circle()!!.parent as View
        if (longPress) assertTrue(row.performLongClick()) else {
            row.performClick()
            panel.showMoreActions()
        }
        val action = if (longPress) "上架" else "上架至 Media"
        val label = contents().filterIsInstance<TextView>().first { it.text.toString() == action }
        (label.parent as View).performClick()
        await { "查看上架预览" in labels() }
        if (!bound) {
            contents().filterIsInstance<EditText>().first().setText("Arrival")
            contents().first { it.contentDescription == "搜索 TMDB" }.performClick()
            await { labels().any { "Arrival" in it && it != "Arrival" } ||
                labels().count { it == "Arrival" } >= 2 }
        } else verify(exactly = 0) { MetadataCapabilityHost.searchMovie(any(), any()) }
        button().performClick()
        if (mode == "protected") {
            await { "禁止上架" in labels() }
            assertFalse(button().isEnabled)
            assertTrue(labels().any { it.contains("此文件已保全") })
            assertTrue(finalName in labels())
            assertTrue(labels().any { "movie.nfo" in it.lowercase() })
            dialog().cancel()
            assertTrue(writes.isEmpty())
            panel.dispose()
            return
        }
        await { "确认执行" in labels() }
        if (mode == "lateMark") {
            files[filmIndex] = files[filmIndex].copy(name = "[受限] " + raw)
            button().performClick()
            await { "重新审核" in labels() }
            assertTrue(writes.isEmpty())
            panel.dispose()
            return
        }
        check(labels().any { "/Media/Movies/$folder/$finalName" in it })
        check(labels().any { "movie.nfo" in it.lowercase() })
        assertTrue(writes.isEmpty())
        if (existing) {
            val before = files.toList()
            val summary = labels().first { "背景图：保留 fanart.webp" in it }
            check((if (mode == "lateImage") "海报：从 TMDB 补全" else "海报：保留 Poster.PNG") in summary)
            check((if (mode == "lateNfo") "生成 movie.nfo" else "保留 movie.nfo") in summary)
            assertFalse(button().isEnabled)
            val keep = contents().filterIsInstance<android.widget.CheckBox>().single {
                it.text.toString() == "保留以上已有素材，不替换"
            }
            keep.performClick()
            assertTrue(button().isEnabled)
            assertTrue(writes.isEmpty())
            when (mode) {
                "cancelExisting" -> {
                    dialog().cancel()
                    shadowOf(Looper.getMainLooper()).idle()
                    assertTrue(writes.isEmpty())
                    assertEquals(before, files)
                }
                "retain" -> {
                    button().performClick()
                    await { !panel.isRunning() }
                    assertEquals(listOf(finalName, "move"), writes)
                    assertEquals(before.filter { it.parentFid == "work" },
                        files.filter { it.parentFid == "work" && it.fid != "film" })
                    assertEquals("work", files.single { it.fid == "film" }.parentFid)
                }
                else -> {
                    val added = if (mode == "lateImage") "poster.jpg" else "MOVIE.NFO"
                    files.add(QuarkDriveEntry("late", added, false, 77L, null, "work"))
                    val changed = files.toList()
                    button().performClick()
                    await { "重新审核" in labels() }
                    assertTrue(writes.isEmpty())
                    assertEquals(changed, files)
                    button().performClick()
                    await { "查看上架预览" in labels() }
                    button().performClick()
                    await { "确认执行" in labels() }
                    check(labels().any { "保留 $added" in it })
                    assertFalse(button().isEnabled)
                    dialog().cancel()
                    assertTrue(writes.isEmpty())
                }
            }
        } else if (mode in setOf("cancel", "conflict")) {
            if (mode == "conflict") assertFalse(button().isEnabled)
            dialog().cancel()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(writes.isEmpty())
        } else {
            assertTrue(button().isEnabled)
            button().performClick()
            val expected = when (mode) {
                "pending" -> stages.take(5)
                "stop" -> stages.take(1)
                else -> stages
            }
            for (stage in expected) {
                await { visibleText(stage) }
                assertTrue(panel.isRunning())
                val bar = panel.view.tree().filterIsInstance<android.widget.ProgressBar>()
                    .first { it.isShown && it.max == 1000 }
                assertTrue(bar.isIndeterminate)
                if (stage == stages.first()) {
                    assertTrue(writes.isEmpty())
                    panel.showMoreActions()
                    if (mode == "stop") panel.view.tree().first {
                        it.contentDescription == "停止电影上架（完成当前核验后）"
                    }.performClick()
                }
                resume.release()
            }
            await { !panel.isRunning() }
            assertFalse(panel.view.tree().filterIsInstance<android.widget.ProgressBar>()
                .any { it.isShown && it.max == 1000 })
            verify(exactly = 1) { organizer.publishMovie(any(), any(), any(), any(), any(), any(), any(), any(), any()) }
            val result = labels().joinToString("\n")
            when (mode) {
                "stop" -> {
                    assertTrue(result, result.contains("上架未写入"))
                    assertTrue(writes.isEmpty())
                }
                "pending" -> {
                    assertTrue(result, result.contains("上架结果未决") && result.contains("不要重复上架"))
                    assertEquals(listOf(folder, finalName, "move"), writes)
                }
                "partial" -> {
                    assertTrue(result, result.contains("上架部分完成") && result.contains("movie.nfo") &&
                        result.contains("/Media/Movies/$folder/$finalName") && result.contains("不要再次上架"))
                    assertEquals(1, writes.count { it == "move" })
                    assertFalse(files.any { it.name == "movie.nfo" })
                }
                else -> assertTrue(result, result.contains("上架全部完成"))
            }
            if (mode != "execute") {
                panel.dispose()
                return
            }
            assertEquals(listOf(folder, finalName, "move", "poster.jpg", "fanart.jpg", "movie.nfo"), writes)
            assertEquals(setOf(finalName, "poster.jpg", "fanart.jpg", "movie.nfo"),
                files.filter { it.parentFid == "work" }.map { it.name }.toSet())
        }
        panel.dispose()
    }
    @Test fun batchFromOverflow() = exercise(false, true, "batch")
    @Test fun mediaStillOrganizesInPlace() = exercise(false, true, "media")
    @Test fun overflowPartial() = exercise(false, true, "partial")
    @Test fun longPressPartial() = exercise(true, true, "partial")
    @Test fun overflowPending() = exercise(false, true, "pending")
    @Test fun longPressPending() = exercise(true, true, "pending")
    @Test fun overflowStopsBeforeWrite() = exercise(false, true, "stop")
    @Test fun longPressStopsBeforeWrite() = exercise(true, true, "stop")
    @Test fun overflowKeepsAssets() = exercise(false, true, "retain")
    @Test fun longPressKeepsAssets() = exercise(true, true, "retain")
    @Test fun overflowCancelsWithAssets() = exercise(false, true, "cancelExisting")
    @Test fun longPressCancelsWithAssets() = exercise(true, true, "cancelExisting")
    @Test fun overflowLateImage() = exercise(false, true, "lateImage")
    @Test fun longPressLateImage() = exercise(true, true, "lateImage")
    @Test fun overflowLateNfo() = exercise(false, true, "lateNfo")
    @Test fun longPressLateNfo() = exercise(true, true, "lateNfo")
    @Test fun overflowExecutes() = exercise(false, false, "execute")
    @Test fun longPressExecutes() = exercise(true, true, "execute")
    @Test fun overflowCancels() = exercise(false, true, "cancel")
    @Test fun longPressCancels() = exercise(true, true, "cancel")
    @Test fun overflowConflict() = exercise(false, true, "conflict")
    @Test fun longPressConflict() = exercise(true, true, "conflict")
}
