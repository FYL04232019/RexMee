package com.rexmee.app.ui

import com.rexmee.app.ai.AiProviderClient
import com.rexmee.app.storage.AiSettingsStore
import android.app.Activity
import android.app.AlertDialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.officialWorkPolicy
import com.rexmee.app.core.extensions.officialBusiness
import com.rexmee.app.core.extensions.officialAssets
import com.rexmee.app.core.extensions.officialPreview
import com.rexmee.app.core.extensions.*
import com.rexmee.app.core.plugins.MediaOrganizerProvider
import com.rexmee.app.core.plugins.*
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
    @Test fun companionPreviewOmitsOnlyOrdinaryConfirmedMatchExplanation() {
        val file = ScannedCloudItem("Media","poster","work","/Media/Movies/Example/poster.jpg","poster.jpg",false,null)
        val candidate = MediaSidecarCandidate(file,MediaSidecarKind.POSTER,true,"与正片或专属作品目录相符",true)
        assertEquals("海报 · poster.jpg",companionReviewLabel(candidate))
        val uncertain = candidate.copy(suggested = false,reason = "未确认归属，留在原位",selectable = false)
        assertEquals("海报 · poster.jpg\n未确认归属，留在原位",companionReviewLabel(uncertain))
        assertEquals("海报 · poster.jpg\n需要人工核对",companionReviewLabel(candidate.copy(reason = "需要人工核对")))
        assertTrue(candidate.selectable && candidate.suggested)
        assertFalse(uncertain.selectable)
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun artworkDisplayOrderingIsStableAndPresentationOnly() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val assets = listOf(
            BusinessAssetRow("集缩略图","episode-thumb.jpg","补齐"),
            BusinessAssetRow("背景图","fanart.jpg","补齐","TMDB"),
            BusinessAssetRow("NFO","movie.nfo","生成"),
            BusinessAssetRow("封面","poster.png","替换","TMDB"),
            BusinessAssetRow("海报","poster.jpg","保留"),
            BusinessAssetRow("集缩略图","second-thumb.jpg","保留"))
        val original = assets.toList()
        val layout = ui.column()
        ui.businessAssets(layout,assets)
        val texts = layout.tree().filterIsInstance<TextView>()
        assertEquals(listOf("poster.png · TMDB","poster.jpg","fanart.jpg · TMDB",
            "episode-thumb.jpg","second-thumb.jpg","movie.nfo"),
            texts.filter { it.tag == "business_asset_value" }.map { it.text.toString() })
        assertEquals(listOf("替换","保留","补齐","补齐","保留","生成"),
            texts.filter { it.tag == "business_action" }.map { it.text.toString() })
        assertEquals(2,texts.count { it.text == "海报" })
        assertFalse(texts.any { it.text == "封面" })
        assertFalse(texts.any { it.text == "配套文件" })
        assertEquals(original,assets)
        val missing = ui.column()
        ui.businessAssets(missing,listOf(BusinessAssetRow("NFO","movie.nfo","待补全")))
        assertEquals(listOf("movie.nfo"),missing.tree().filterIsInstance<TextView>()
            .filter { it.tag == "business_asset_value" }.map { it.text.toString() })
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun fileNamesUseFullWidthAndKeepSelectionAndPaths() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val layout = ui.column()
        val target = "悲情三角 (2022) {tmdb-497828} - BluRay.1080p.sup"
        val raw = "Triangle.of.Sadness.CC蓝光1080P.中英特效字幕.亿万同人字幕组.sup"
        val audio = "movie.audio.zh.mka"
        val toggles = mutableListOf<String>()
        fun box(id: String) = android.widget.CheckBox(host).trailingChoice(ui.rowPalette()).apply {
            isChecked = true
            setOnCheckedChangeListener { _,_ -> toggles.add(id) }
        }
        val first = box("sub")
        val second = box("audio")
        ui.businessFile(layout,target,raw,"重命名",fullPath="/Media/$target",originalFullPath="/Library/$raw",
            selection=first,companion=true)
        ui.businessFile(layout,audio,audio,"移入",fullPath="/Media/$audio",originalFullPath="/Library/$audio",
            selection=second,companion=true)
        ui.businessParameters(layout,listOf(MovieNamingReviewParameter("resolution","1080p")))
        ui.businessAssets(layout,listOf(BusinessAssetRow("集缩略图","VeryLongEpisodeName".repeat(6) + "-thumb.jpg",
            "补齐",control=box("thumb"))))
        val texts = layout.tree().filterIsInstance<TextView>()
        assertEquals(listOf(target,raw,audio),texts.filter { it.tag in listOf("business_target_name","business_original_name") }
            .map { it.text.toString() })
        assertEquals(2,texts.count { it.text == "配套文件" })
        assertEquals(1,texts.count { it.text.toString() == audio })
        assertEquals(1,texts.count { it.text == "原始名称" })
        val values = listOf(target,raw,audio).map { text -> texts.single { it.text.toString() == text } }
        val action = (first.parent as View).tree().filterIsInstance<TextView>().single { it.tag == "business_action" }
        assertEquals("重命名",action.text.toString())
        for (width in listOf(320,412,600,280)) {
            layout.measure(View.MeasureSpec.makeMeasureSpec(host.rexDp(width.toFloat()).toInt(),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            layout.layout(0,0,layout.measuredWidth,layout.measuredHeight)
            for (v in values + texts.single { it.tag == "business_asset_value" }) {
                val row = v.parent as View
                assertEquals(layout.width - row.paddingLeft - row.paddingRight,v.width)
                assertTrue(v.lineCount >= 1)
                assertEquals(v.text.length,v.layout.getLineEnd(v.lineCount-1))
                assertNull(v.ellipsize)
            }
            assertTrue(first.left >= action.right && action.width > 0)
        }
        second.performClick()
        assertTrue(first.isChecked)
        assertEquals(listOf("audio"),toggles)
        val clipboard = host.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        for ((index,path) in listOf("/Media/$target","/Library/$raw").withIndex()) {
            assertTrue(values[index].performLongClick())
            assertEquals(path,clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
        assertTrue(values.last().performLongClick())
        assertTrue(labels().containsAll(listOf("复制目标路径","复制原始路径")))
        dialog().dismiss()
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun artworkPickerContainsSharedHeadingsAndEmptyStateWithoutChangingDefault() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.6f
        }, res.displayMetrics)
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val emptyGallery = TmdbArtworkGallery(emptyList(),emptyList())
        val picker = TmdbArtworkPicker(host,ui,emptyGallery,"zh-CN","en",true,false)
        try {
            val root = picker.view
            GroupedRowColors.reconcile(root)
            fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(px(320),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,root.measuredWidth,root.measuredHeight)
            fun text(v: View) = v.tree().filterIsInstance<TextView>().map { it.text.toString() }
            val language = root.tree().single { it.tag == "artwork_language" }
            assertEquals(listOf("图片语言","简体中文"),text(language))
            assertTrue(language.background is DiffuseDrawable)
            val headings = root.tree().filter { it.tag == "artwork_heading" }
            assertEquals(listOf(listOf("海报候选","保留"),listOf("背景图候选","补齐")),headings.map(::text))
            for (heading in headings) {
                assertTrue(heading.background is DiffuseDrawable)
                val group = heading.parent as ViewGroup
                assertSame(heading,group.getChildAt(0))
                assertEquals(3,group.childCount)
                assertTrue(group.getChildAt(1) is android.widget.RadioButton)
                assertTrue((group.getChildAt(1) as android.widget.RadioButton).isChecked)
                assertEquals("artwork_empty",group.getChildAt(2).tag)
                assertTrue(group.getChildAt(2).background is DiffuseDrawable)
                val action = heading.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }
                assertTrue(action.right <= heading.width)
                assertTrue(action.left >= (heading as ViewGroup).getChildAt(0).right)
            }
            assertFalse(text(root).any { it.contains("最多15张") || it.contains("不选择即") || it.contains("语言、评分") })
            assertFalse(picker.hasSelection())
            assertNull(picker.selectedPosterUrl())
            assertNull(picker.selectedBackdropUrl())
            picker.setLocale("zh-TW")
            assertEquals(listOf("图片语言","繁体中文（台湾）"),text(root.tree().single { it.tag == "artwork_language" }))
            assertFalse(picker.hasSelection())
        } finally { picker.close() }
        val missing = TmdbArtworkPicker(host,ui,emptyGallery,"en","en",true,false,missingOnly = true)
        try {
            val headings = missing.view.tree().filter { it.tag == "artwork_heading" }
            assertEquals(1,headings.size)
            assertEquals(listOf("背景图候选","补齐"),headings.single().tree().filterIsInstance<TextView>().map { it.text.toString() })
            assertFalse(missing.hasSelection())
        } finally { missing.close() }
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun businessInformationGroupsKeepValuesAndTrailingActionsAtLargeScale() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.6f
        }, res.displayMetrics)
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val layout = ui.column()
        ui.addSection(layout,ui.auditSummary("待审核 1 项 · 跳过 0 项"))
        val long = "疯狂动物城2 (2025) {tmdb-1084242} - 2160p.H265.10bit.DDP5.1.mp4"
        ui.businessDirectory(layout,"/Media/Movies/疯狂动物城2 (2025) {tmdb-1084242}",
            "/Library/Cartoons/Cartoon Movies/US/Zootopia","重命名 · 整夹移动")
        ui.businessFile(layout,long,"Zootopia.2.2025.2160p.x265.10bit.DDP5.1.English.Cantonese.Taiwanes.CHS.ENG.mp4","重命名")
        ui.businessParameters(layout,listOf(MovieNamingReviewParameter("resolution","2160p")))
        ui.businessAssets(layout,listOf(BusinessAssetRow("背景图","fanart.jpg","补齐","TMDB")))
        GroupedRowColors.reconcile(layout)
        fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
        layout.measure(View.MeasureSpec.makeMeasureSpec(px(320),View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        layout.layout(0,0,layout.measuredWidth,layout.measuredHeight)
        val summary = layout.tree().single { it.tag == "business_audit_summary" }
        assertTrue(summary.background is DiffuseDrawable)
        val texts = layout.tree().filterIsInstance<TextView>()
        val columns = layout.tree().filterIsInstance<InformationColumns>()
        assertEquals(2,columns.size)
        assertEquals(columns[0].getChildAt(1).left,columns[1].getChildAt(1).left)
        for (row in columns) {
            assertEquals(px(12),row.paddingTop)
            assertEquals(px(12),row.paddingBottom)
            assertTrue(row.getChildAt(1).width > 0)
        }
        val target = texts.single { it.tag == "business_target_name" }
        assertEquals(long,target.text.toString())
        assertTrue(target.lineCount > 1)
        assertEquals(target.text.length,target.layout.getLineEnd(target.lineCount-1))
        assertTrue((0 until target.lineCount).all { target.layout.getEllipsisCount(it) == 0 })
        for (action in texts.filter { it.tag == "business_action" }) {
            val row = action.parent as ViewGroup
            assertEquals(row.childCount-1,row.indexOfChild(action))
            assertTrue(action.left >= row.getChildAt(0).right)
            assertTrue(action.right <= row.width)
            assertTrue(action.height > 0)
        }
        val duplicate = ui.column()
        ui.businessFile(duplicate,long,long,"保留")
        val labels = duplicate.tree().filterIsInstance<TextView>().map { it.text.toString() }
        assertEquals(1,labels.count { it == long })
        assertFalse("原始名称" in labels)
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun flowButtonsFitTextAtLargeScale() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.6f
        }, res.displayMetrics)
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n), View.MeasureSpec.EXACTLY)
        val widths = listOf("下一步", "确认执行").map { label ->
            val sheet = RexMeeAlertBuilder(host, if (label == "下一步") null else FlowTone.PREVIEW, actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("预览审核")
                .setNegativeButton("取消", null).setPositiveButton(label, null).show()
            val decor = requireNotNull(sheet.window).decorView
            repeat(3) {
                decor.measure(exact(320), exact(568))
                decor.layout(0, 0, px(320), px(568))
                decor.viewTreeObserver.dispatchOnPreDraw()
            }
            val a = sheet.getButton(AlertDialog.BUTTON_NEGATIVE)
            val b = sheet.getButton(AlertDialog.BUTTON_POSITIVE)
            assertEquals(a.height, b.height)
            assertEquals(a.top + a.baseline, b.top + b.baseline)
            a.assertTextPixels()
            b.assertTextPixels()
            assertEquals(px(12),a.paddingTop + a.paddingBottom)
            assertEquals(a.paddingTop,b.paddingTop)
            assertEquals(a.paddingBottom,b.paddingBottom)
            assertEquals(a.paddingLeft, b.paddingRight)
            assertEquals(a.paddingRight, b.paddingLeft)
            val footer = b.parent as ViewGroup
            assertEquals(px(8), b.left - a.right)
            assertTrue(a.left >= 0 && b.right <= footer.width)
            val frame = android.graphics.Bitmap.createBitmap(footer.width, footer.height,
                android.graphics.Bitmap.Config.ARGB_8888)
            footer.draw(android.graphics.Canvas(frame))
            val y = a.top + a.height / 2
            val base = android.graphics.Bitmap.createBitmap(footer.width,footer.height,android.graphics.Bitmap.Config.ARGB_8888)
            assertNull(footer.background) // The parent sheet owns the single background.
            fun painted(x: Int) = frame.getPixel(x,y) != base.getPixel(x,y)
            val last = (a.right - 1 downTo a.left).first { painted(it) }
            val first = (b.left until b.right).first { painted(it) }
            assertEquals(px(8), first - last - 1)
            assertTrue((last + 1 until first).none { painted(it) })
            println("DiscoveryLayout $label last=$last first=$first gap=${first - last - 1} density=${res.displayMetrics.density}")
            listOf(a, b).forEach {
                assertTrue(it.isClickable && it.height >= px(48) && it.width >= px(48))
                assertEquals(it.text.length, it.layout.getLineEnd(it.lineCount - 1))
                assertEquals(0, it.layout.getEllipsisCount(it.lineCount - 1))
            }
            sheet.dismiss()
            b.width
        }
        assertTrue(widths.last() > widths.first())
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    fun singleActionAndLongPublicationLabel() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
        for (single in listOf(true, false)) {
            val builder = RexMeeAlertBuilder(host, FlowTone.ERROR, actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("预览失败")
            if (!single) builder.setNegativeButton("取消", null)
            val sheet = builder.setPositiveButton(if (single) "知道了" else "查看上架预览", null).show()
            val decor = requireNotNull(sheet.window).decorView
            val ok = sheet.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.textSize = 30f
            repeat(3) {
                decor.measure(View.MeasureSpec.makeMeasureSpec(px(320), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(px(568), View.MeasureSpec.EXACTLY))
                decor.layout(0, 0, px(320), px(568))
                decor.viewTreeObserver.dispatchOnPreDraw()
                if (!single) ok.textSize = 30f
            }
            val row = ok.parent as ViewGroup
            assertEquals(if (single) 1 else 2, row.childCount)
            assertEquals(px(12), row.width - ok.right)
            assertTrue(ok.left >= 0 && ok.height >= px(48))
            assertEquals(ok.text.length, ok.layout.getLineEnd(ok.lineCount - 1))
            if (!single) {
                val cancel = sheet.getButton(AlertDialog.BUTTON_NEGATIVE)
                assertEquals(px(8), if (cancel.top == ok.top) ok.left - cancel.right else ok.top - cancel.bottom)
            }
            sheet.dismiss()
        }
    }

    @Test fun verifiedCatalogStatusKeepsReviewWarnings() {
        val host = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun checkResult(updates: Int, reviews: Int, expected: String, tone: FlowTone?) {
            host.showCatalogSummary(updates, reviews)
            val label = contents().filterIsInstance<TextView>().single { it.text.toString() == expected }
            val palette = RexMeeDialogs.palette(host)
            val semantic = tone ?: FlowTone.WARNING
            val fill = label.background as DiffuseDrawable
            assertTrue(fill.semanticStatus)
            assertEquals(semantic.fill(palette), requireNotNull(fill.color).defaultColor)
            assertEquals(palette.flowField(semantic), fill.field)
            if (palette.darkTheme) assertTrue(fill.field.strength().meets())
            else {
                val pixels = fill.field.pixels()
                assertTrue(RenderedColorPolicy.diameter(pixels) <= RenderedColorPolicy.SEMANTIC_MAX_DISTANCE)
                assertTrue(pixels.all {
                    val tone = PerceptualTone.tone(it)
                    tone.l in 75.0..80.0 && tone.c in 35.0..50.0 && android.graphics.Color.alpha(it) == 255
                })
            }
            assertEquals(fill.field.foreground,label.currentTextColor)
            assertTrue(SurfaceInk.limits(fill.field).contrast(label.currentTextColor)>=4.5)
            assertEquals(255,android.graphics.Color.alpha(fill.color!!.defaultColor))
            assertTrue(dialog() is AlertDialog)
            assertTrue(contents().filterIsInstance<TextView>().any { it.text.toString() == "检查更新" })
            assertFalse(contents().any { it is android.widget.Button && it.visibility == View.VISIBLE })
            dialog().dismiss()
        }
        checkResult(3, 0, "可更新 3 项", FlowTone.ACTIVE)
        checkResult(0, 0, "已是最新版", FlowTone.DONE)
        checkResult(0, 1, "身份待核对 1 项", null)
        checkResult(2, 1, "可更新 2 项 · 身份待核对 1 项", null)
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun chatPickerFitsVisibleRowsAndScrollsOnlyOnOverflow() {
        mockkConstructor(com.rexmee.app.storage.CredentialVault::class)
        every { anyConstructed<com.rexmee.app.storage.CredentialVault>().decrypt("fixture") } returns "sk-fixture000000000000000000000000"
        val host = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val store = AiSettingsStore(host)
        val profile = store.save(null, "DeepSeek", AiApiProtocol.OPENAI_CHAT, "https://alpha.invalid", "flash", "")
        host.getSharedPreferences("rexmee.ai02",0).edit().putString("key.${profile.id}", "fixture").commit()
        val api = com.rexmee.app.ai.AiModels
        mockkObject(api)
        val gate = java.util.concurrent.CountDownLatch(1)
        every { api.fetch(any(),any(),any(),any()) } answers {
            gate.await(10, java.util.concurrent.TimeUnit.SECONDS)
            listOf("flash","pro")
        }
        val root = host.window.decorView
        val title = RexMeeDestinations.title(RexMeeDestinations.AI)
        root.tree().first { it.isClickable && it.contentDescription?.startsWith("$title，") == true }.performClick()
        val dock = root.tree().filterIsInstance<AiComposer>().single()
        dock.tree().filterIsInstance<EditText>().single().requestFocusFromTouch()
        assertTrue(dock.tree().single { it.isClickable && it.contentDescription == "flash" }.performClick())
        val sheet = contents().first { it.contentDescription == "收起弹层" }.parent as ViewGroup
        val scroll = sheet.tree().filterIsInstance<android.widget.ScrollView>().single()
        fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
        fun paint() {
            sheet.measure(View.MeasureSpec.makeMeasureSpec(px(320), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(px(568), View.MeasureSpec.AT_MOST))
            sheet.layout(0,0,sheet.measuredWidth,sheet.measuredHeight)
            val bitmap = android.graphics.Bitmap.createBitmap(sheet.width,sheet.height,android.graphics.Bitmap.Config.ARGB_8888)
            sheet.draw(android.graphics.Canvas(bitmap))
            assertTrue(bitmap.getPixel(sheet.width/2,sheet.height-2) != 0)
            assertEquals(sheet.height-sheet.paddingBottom, scroll.bottom)
        }
        paint()
        assertTrue(sheet.height < px(340))
        gate.countDown()
        await { labels().contains("pro") }
        paint()
        assertTrue(sheet.height < px(340))
        assertFalse(scroll.canScrollVertically(1))
        val last = contents().first { it.contentDescription == "pro" }
        val rect = android.graphics.Rect(0,0,last.width,last.height)
        scroll.offsetDescendantRectToMyCoords(last,rect)
        assertEquals(px(6), scroll.height - rect.bottom)
        every { api.fetch(any(),any(),any(),any()) } returns List(40) { "model-$it" }
        contents().filterIsInstance<TextView>().first { it.text.toString() == "刷新" }.performClick()
        await { labels().contains("model-39") }
        paint()
        assertTrue(scroll.canScrollVertically(1))
        scroll.scrollTo(0,px(3000))
        assertTrue(scroll.scrollY > 0)
        dialog().dismiss()
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    fun chatUsesStoredProfileAndDock() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val settings = com.rexmee.app.storage.AiSettingsStore(activity)
        val before = settings.save(null, "DeepSeek", AiApiProtocol.OPENAI_CHAT,
            "https://api.deepseek.com", "fixture-first", "")
        val title = RexMeeDestinations.title(RexMeeDestinations.AI)
        activity.window.decorView.tree().first {
            it.isClickable && it.contentDescription?.startsWith("$title，") == true
        }.performClick()
        val texts = activity.window.decorView.tree().filterIsInstance<TextView>()
        assertTrue(texts.any { it.text.toString() == "想聊点什么？" })
        val root = activity.window.decorView
        fun dock() = root.tree().filterIsInstance<AiComposer>().single()
        fun editor() = dock().tree().filterIsInstance<EditText>().single()
        fun model() = dock().tree().single { it.isClickable && it.contentDescription == before.model }
        val input = editor()
        val send = dock().tree().single { it.contentDescription == "发送" }
        assertEquals(View.GONE, model().visibility)
        assertEquals(1, input.maxLines)
        input.requestFocusFromTouch()
        assertEquals(View.VISIBLE, model().visibility)
        assertEquals(4, input.maxLines)
        input.setText("  ")
        assertEquals(1f, send.alpha, 0f)
        send.performClick()
        assertSame(input, editor())
        val draft = "第一行\n第二行"
        input.setText(draft)
        dock().onKeyboard(true)
        dock().onKeyboard(false)
        assertEquals(View.GONE, model().visibility)
        input.requestFocusFromTouch()
        activity.onBackPressed()
        assertEquals(View.GONE, model().visibility)
        assertEquals(draft, input.text.toString())
        input.requestFocusFromTouch()
        model().performClick()
        assertTrue(labels().toString(), labels().containsAll(listOf("选择模型", before.name, before.model, "刷新")))
        assertFalse(labels().contains("当前"))
        val modelPickerRefresh = contents().filterIsInstance<TextView>().single { it.text.toString() == "刷新" }
        assertEquals(RexMeeDialogs.palette(activity).accent,modelPickerRefresh.currentTextColor)
        dialog().dismiss()
        root.tree().first { it.contentDescription == "AI 设置" }.performClick()
        contents().first { it.contentDescription == "服务商，DeepSeek" }.performClick()
        fun control(desc: String) = root.tree().first { it.contentDescription == desc }
        fun clickText(label: String) = root.tree().filterIsInstance<TextView>()
            .first { it.isClickable && it.text.toString() == label }.performClick()
        assertFalse(root.tree().any { it.contentDescription == "更多操作" })
        control("DeepSeek，api.deepseek.com").performClick()
        assertFalse(root.tree().any { it.contentDescription == "DeepSeek，api.deepseek.com" })
        control("更多操作").performClick()
        assertTrue(labels().containsAll(listOf("测试连接","删除")))
        dialog().dismiss()
        control("返回").performClick()
        control("DeepSeek，api.deepseek.com").performClick()
        assertTrue(root.tree().filterIsInstance<TextView>().map { it.text.toString() }
            .containsAll(listOf("连接", "模型", "刷新")))
        assertFalse(root.tree().any { it is android.widget.Spinner })
        val pageBackdrop = MainActivity::class.java.getDeclaredField("pageBackdrop").apply { isAccessible = true }
            .get(activity) as PageBackdrop
        assertEquals(PageRoute.PROVIDER_DETAIL,pageBackdrop.route)
        pageBackdrop.paintExposedText()
        val pageRefresh = root.tree().filterIsInstance<TextView>().single { it.text.toString() == "刷新" }
        assertTrue(PageTextRoles.isBareBlueAction(pageRefresh))
        assertTrue(GroupColorPool.contrast(pageBackdrop.fill,pageRefresh.currentTextColor) >= 4.5)
        assertTrue(pageRefresh.isClickable)
        val cancel = root.tree().filterIsInstance<TextView>().first { it.text.toString() == "取消" }
        val save = root.tree().filterIsInstance<TextView>().first { it.text.toString() == "保存" }
        assertSame(cancel.parent, save.parent)
        assertEquals(cancel.paddingLeft, save.paddingLeft)
        (control("名称") as EditText).setText("未保存")
        assertTrue(root.tree().none { it is android.widget.CheckBox })
        clickText("取消")
        assertEquals(before.name, settings.active().name)
        control("DeepSeek，api.deepseek.com").performClick()
        (control("名称") as EditText).setText("Edited")
        clickText("保存")
        assertEquals("Edited", settings.active().name)
        control("Edited，api.deepseek.com").performClick()
        (control("名称") as EditText).setText(before.name)
        clickText("保存")
        control("添加服务商").performClick()
        assertTrue(labels().containsAll(listOf("OpenAI", "Anthropic", "自定义", "DeepSeek")))
        contents().first { it.contentDescription == "DeepSeek" }.performClick()
        clickText("保存")
        val manual = control("输入模型名称") as EditText
        for (value in listOf("fixture-extra", "fixture-model")) {
            manual.setText(value)
            control("添加模型").performClick()
        }
        clickText("取消")
        val other = settings.profiles().single { it.id != before.id }
        assertEquals(before.id, settings.active().id)
        control("返回").performClick()
        control("AI 设置").performClick()
        assertTrue(labels().containsAll(listOf("服务商", before.name, "提示词", "Skill")))
        contents().first { it.contentDescription == "服务商，DeepSeek" }.performClick()
        control("返回").performClick()
        editor().requestFocusFromTouch()
        model().performClick()
        val option = contents().first { it.contentDescription == "fixture-model" }
        assertTrue((option.layoutParams as android.widget.LinearLayout.LayoutParams).topMargin > 0)
        option.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(other.id, settings.active().id)
        assertEquals("fixture-model", settings.active().model)
        assertEquals(draft, editor().text.toString())

        val store = mockk<AiSettingsStore>()
        every { store.active() } returns other
        every { store.key(other) } returns "fixture"
        MainActivity::class.java.getDeclaredField("aiSettings").apply {
            isAccessible = true
            set(activity, store)
        }
        mockkConstructor(AiProviderClient::class)
        val callback = slot<AiProviderClient.Callback>()
        every { anyConstructed<AiProviderClient>().start(any(), any(), any(), any(), capture(callback)) } just Runs
        every { anyConstructed<AiProviderClient>().cancel() } answers { callback.captured.onCancelled() }
        fun tap(label: String) = dock().tree().first { it.contentDescription == label }.performClick()
        editor().setText("  ")
        tap("发送")
        assertFalse(callback.isCaptured)
        editor().setText(draft)
        tap("发送")
        assertTrue(callback.isCaptured)
        tap("停止")
        assertTrue(dock().tree().any { it.contentDescription == "发送" })
        verify(exactly = 1) { anyConstructed<AiProviderClient>().cancel() }
    }

    @Test @Config(qualifiers = "w320dp-h568dp")
    fun directPreviewKeepsEveryNameAndCancelNeverSaves() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeLight)
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.6f
        }, res.displayMetrics)
        val provider = mockk<QuarkTransferProvider>(relaxed = true)
        val direct = QuarkDirectTransfer(host, RexMeeColors.forDark(false), provider)
        val loading = mutableListOf<Boolean>()
        direct.onLoading = { loading.add(it) }
        val type = direct.javaClass.declaredClasses.single { it.simpleName == "Preview" }
        val show = direct.javaClass.declaredMethods.single { it.name == "showPreview" }.apply { isAccessible = true }
        for (n in listOf(1, 8)) {
            val entries = (1..n).map { QuarkShareEntry("id$it", "  [原样] " + "蓝光.2160p.".repeat(9) + "$it.mkv ", false, "t") }
            val preview = type.declaredConstructors.first { it.parameterCount == 4 }.apply {
                isAccessible = true
            }.newInstance(QuarkShareRef("fixture", ""), "t", entries, "folder")
            var finished = false
            val done: () -> Unit = { finished = true }
            loading.clear()
            show.invoke(direct, preview, null, null, done)
            assertEquals(listOf(false), loading)
            assertFalse(finished)
            val sheet = dialog() as AlertDialog
            val decor = requireNotNull(sheet.window).decorView
            fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
            fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n), View.MeasureSpec.EXACTLY)
            repeat(3) {
                decor.measure(exact(320), exact(568))
                decor.layout(0, 0, px(320), px(568))
                decor.viewTreeObserver.dispatchOnPreDraw()
            }
            assertTrue(labels().containsAll(listOf("目标目录", "/Library", "待转存 $n 项") + entries.map { it.name }))
            val title = decor.findViewWithTag<TextView>("flow_status_title")
            val summary = decor.findViewWithTag<TextView>("flow_status_summary")
            assertEquals("转存预览",title.text.toString())
            assertEquals("待转存 $n 项",summary.text.toString())
            assertSame(title.parent,summary.parent)
            if (n == 1) sheet.cancel() else sheet.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(finished)
        }
        verify(exactly = 0) { provider.saveBatch(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    fun expandedSearchSourcesUseSolidChoiceRowsAndKeepQuery() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = activity.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply { fontScale = 1.6f }, res.displayMetrics)
        activity.setTheme(com.rexmee.app.R.style.RexMeeThemeDark)
        val palette = RexMeeColors.forDark(true)
        val search = RexMeeFloatingSearch(activity, palette)
        activity.setContentView(search.view)
        var picked: Pair<String, String>? = null
        val names = listOf("当前来源", "其他来源（完整名称）", "第三来源", "第四来源")
        val choices = names.mapIndexed { i, name ->
            RexMeeFloatingSearch.Choice(name, i == 0) { query -> picked = name to query }
        }
        search.configure(RexMeeFloatingSearch.Spec("搜索", "原始关键词", "当前来源",
            com.rexmee.app.R.drawable.ms_filter_list, choices) { error("Unexpected submit") })
        search.view.tree().single { it.contentDescription == "展开当前页面搜索" }.performClick()
        search.view.tree().single {
            it.contentDescription?.toString()?.startsWith("展开搜索站点列表") == true
        }.performClick()
        val rows = search.view.tree().filterIsInstance<TextView>().filter {
            it.text.toString() in listOf(names[0], names[1], names[2], "其他来源…")
        }
        assertEquals(4, rows.size)
        val nativeChoices = rows.filterIsInstance<android.widget.RadioButton>()
        assertEquals(3, nativeChoices.size)
        assertTrue(nativeChoices.first().isChecked)
        assertEquals(1, nativeChoices.count { it.isChecked })
        assertTrue(nativeChoices.all { it.buttonDrawable == null && it.compoundDrawables[2] != null })
        GroupedRowColors.reconcile(search.view)
        assertGroupColorSequence(rows, palette)
        for ((i, row) in rows.withIndex()) {
            val paint = row.background as DiffuseDrawable
            val identity = requireNotNull(GroupedRowColors.identityIndex(row))
            assertEquals(if (i == 0) palette.groupSelectedFill(identity)
                else palette.groupFill(identity), paint.color!!.defaultColor)
            assertEquals(palette.groupInk(paint.color!!.defaultColor), row.currentTextColor)
            assertEquals(if (i == 0) 0 else activity.rexDp(2f).toInt(),
                (row.layoutParams as android.widget.LinearLayout.LayoutParams).topMargin)
        }
        assertTrue(rows[1].performClick())
        assertEquals(names[1] to "原始关键词", picked)
    }

    @Test fun detailCardsCopyOnlyTheirOwnShareAndSourceMenuCanCancel() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val type = MainActivity::class.java
        val hit = ResourceHit("fixture", "123", "合成原帖", "https://fixture.invalid/thread-123.htm",
            ResourceKind.WEB_LINK, "本地夹具")
        val itemType = type.declaredClasses.single { it.simpleName == "SiteResultItem" }
        val item = itemType.declaredConstructors.first { it.parameterCount == 3 }.apply {
            isAccessible = true
        }.newInstance(hit, emptyList<String>(), null)
        val links = listOf("https://pan.quark.cn/s/abcdef123456", "https://pan.quark.cn/s/111122223333")
        val entries = org.json.JSONArray()
        val payloads = links.mapIndexed { i, url ->
            entries.put(JSONObject().put("kind", "url").put("raw", url)
                .put("title", "资源完整标题 2026 1080p $i").put("passcode", "Abc$i"))
            SharePayloadValidator.withQuarkPasscode(url, "Abc$i")
        }
        val json = JSONObject().put("state","LINK_AVAILABLE").put("links", org.json.JSONArray(links))
            .put("entries",entries)
        val checked = type.getDeclaredMethod("parseSiteThreadState", String::class.java)
            .apply { isAccessible = true }.invoke(activity, JSONObject.quote(json.toString()))
        @Suppress("UNCHECKED_CAST")
        val cache = type.getDeclaredField("siteChecked").apply { isAccessible = true }
            .get(activity) as MutableMap<String, Any>
        cache["fixture:123"] = requireNotNull(checked)
        type.getDeclaredMethod("showResourceDetail", itemType).apply { isAccessible = true }
            .invoke(activity, item)
        val all = activity.window.decorView.tree()
        val cards = all.filter { it.contentDescription?.endsWith("点按复制完整内容") == true }
        assertEquals(2, cards.size)
        val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        for (i in listOf(1, 0)) {
            cards[i].performClick()
            assertEquals(payloads[i], clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
        all.first { it.isClickable && it.contentDescription == "资源详情 · 更多操作" }.performClick()
        assertTrue(labels().containsAll(listOf("转存","重新检查")))
        contents().first { it.isClickable && it.contentDescription == "转存" }.performClick()
        for (i in payloads.indices) {
            assertTrue(contents().any { it.contentDescription?.toString()?.let { row ->
                row.contains("资源完整标题 2026 1080p $i") && row.contains(payloads[i]) && row.contains("提取码：Abc$i")
            } == true })
        }
        val provider = mockk<QuarkTransferProvider>(relaxed = true)
        mockkObject(QuarkTransferProvider.Companion)
        every { QuarkTransferProvider.begin(any()) } returns provider
        every { provider.parseLink(any()) } returns QuarkShareRef("fixture", "")
        every { provider.transfer.maxBatch } returns 200
        every { provider.transfer.pageSize } returns 50
        every { provider.transfer.maxPage } returns 1000
        every { provider.token(any(), any(), any()) } returns "fixture"
        every { provider.list(any(), "fixture", "0", 1, any(), any()) } returns
            QuarkSharePage(listOf(QuarkShareEntry("f", "  完整名称.mkv ", false, "t")), false)
        every { provider.folder("0", 1, any(), any()) } returns
            QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, listOf(files.first()), 1)
        every { provider.saveBatch(any(), any(), any(), any(), any(), any(), any()) } throws
            IllegalStateException("替身拒绝")
        fun field(name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(activity)
        fun locked() = field("directQuarkTransferBusy") as Boolean
        val overlay = field("loadingOverlay") as View
        val scroll = field("homeScroll") as View
        val offset = scroll.scrollY
        val choice = contents().first { it.contentDescription?.contains(payloads[0]) == true && it.isClickable }
        choice.performClick()
        assertTrue(locked())
        await { "  完整名称.mkv " in labels() }
        assertEquals(View.GONE, overlay.visibility)
        assertTrue(locked())
        assertEquals(offset, scroll.scrollY)
        assertTrue(cards.all { it.isAttachedToWindow })
        choice.performClick()
        verify(exactly = 1) { provider.token(any(), any(), any()) }
        currentDialog()?.cancel()
        await { !locked() }
        verify(exactly = 0) { provider.saveBatch(any(), any(), any(), any(), any(), any(), any()) }
        all.first { it.contentDescription == "资源详情 · 更多操作" }.performClick()
        contents().first { it.contentDescription == "转存" }.performClick()
        contents().first { it.contentDescription?.contains(payloads[1]) == true && it.isClickable }.performClick()
        await { "  完整名称.mkv " in labels() && currentDialog()?.isShowing == true }
        button().performClick()
        await { !locked() }
        assertEquals(View.GONE, overlay.visibility)
        verify(exactly = 1) { provider.saveBatch(any(), any(), any(), any(), any(), any(), any()) }
        currentDialog()?.dismiss()
        assertEquals(payloads[0], clipboard.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test fun resourceChoiceKeepsPayloadUntilExplicitTap() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val selected = mutableListOf<String>()
        val values = listOf("https://pan.quark.cn/s/abcdef123456", "https://pan.quark.cn/s/111122223333")
            .mapIndexed { i, link -> SharePayloadValidator.withQuarkPasscode(link, "Abc$i") }
        val rows = values.mapIndexed { i, value ->
            activity.transferChoice("原始标题$i", "完整说明\n$value", value) { selected.add(it) }
        }
        fun open() = RexMeeDialogs.actions(activity, "选择转存资源", rows)
        open()
        currentDialog()?.dismiss()
        assertTrue(selected.isEmpty())
        for (i in listOf(1, 0)) {
            open()
            contents().first { it.isClickable && it.contentDescription?.contains(values[i]) == true }.performClick()
            assertEquals(values[i], selected.last())
        }
        assertEquals(values.reversed(), selected)
    }

    @Test fun settingsAndPluginMenusUseRealRows() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val decor = activity.window.decorView
        val store = com.rexmee.app.storage.SitePluginStore(activity.applicationContext)
        for (name in listOf("FilmyHub", "HMXZ")) {
            val file = java.io.File("../../plugins/sites/$name.rxp")
            file.inputStream().use { store.install(it) }
        }
        val drive = com.rexmee.app.storage.DrivePluginStore(activity.applicationContext)
        val bytes = java.io.File("../../plugins/drives/Quark.rxp").readBytes()
        val digest = ExtensionPackageInspector.sha256(bytes)
        drive.install(drive.preview(bytes.inputStream(),digest).first,bytes,digest)
        drive.setAdded("quark",true)
        val extension = MainActivity::class.java.getDeclaredField("extensionPackageStore").apply { isAccessible = true }
            .get(activity) as com.rexmee.app.storage.ExtensionPackageStore
        java.io.File("../../plugins/metadata/MediaOrganizer.rxp").inputStream().use {
            extension.install(extension.preview(it, com.rexmee.app.storage.ExtensionInstallOrigin.OFFICIAL_CATALOG),
                approvePublisher = true)
        }
        val palette = RexMeeDialogs.palette(activity)
        fun tap(list: List<View>, name: String) {
            assertTrue(name, list.first { it.contentDescription == name && it.isClickable }.performClick())
        }
        val backdrop = MainActivity::class.java.getDeclaredField("pageBackdrop").apply { isAccessible = true }
            .get(activity) as PageBackdrop
        val nav = decor.tree().first { it.isClickable && it.contentDescription?.toString()?.startsWith("来源，") == true }
        nav.performClick()
        assertEquals(PageRoute.SOURCES,backdrop.route)
        val sourceBackground = backdrop.fill
        val sourceRows = decor.tree().filter { it.contentDescription?.toString()?.endsWith("，来源操作") == true }
        assertEquals(2,sourceRows.size)
        GroupedRowColors.reconcile(decor)
        assertGroupColorSequence(sourceRows,palette)
        assertObjectIconSequence(sourceRows, palette)
        val sourceIcons = sourceRows.associate {
            it.contentDescription.toString().substringBefore("，") to it.tree().filterIsInstance<ObjectCardIcon>().single().identityIndex
        }
        val sourceColors = sourceRows.associate {
            it.contentDescription.toString().substringBefore("，") to GroupedRowColors.identityIndex(it)
        }
        sourceRows.first().performClick()
        assertTrue(labels().isNotEmpty())
        currentDialog()?.dismiss()
        decor.tree().first { it.isClickable && it.contentDescription?.toString()?.startsWith("网盘，") == true }.performClick()
        assertEquals(PageRoute.DRIVES,backdrop.route)
        assertNotEquals(sourceBackground,backdrop.fill)
        val driveRows = decor.tree().filter { it.contentDescription?.toString()?.endsWith("，查看网盘详情") == true }
        assertEquals(1,driveRows.size)
        GroupedRowColors.reconcile(decor)
        assertObjectIconSequence(driveRows,palette)
        val driveIcon = driveRows.single().tree().filterIsInstance<ObjectCardIcon>().single().identityIndex
        decor.tree().first { it.isClickable && it.contentDescription?.toString()?.startsWith("来源，") == true }.performClick()
        assertEquals(sourceBackground,backdrop.fill)
        tap(decor.tree(), "打开主菜单")
        assertTrue(labels().containsAll(listOf("插件管理","设置","关于")))
        tap(contents(), "设置")
        assertTrue(labels().containsAll(listOf("导航", "主题", "配置")))
        tap(contents(), "配置")
        tap(contents(), "TMDB")
        assertTrue("配置读取令牌" in labels())
        currentDialog()?.dismiss()
        tap(decor.tree(), "打开主菜单")
        tap(contents(), "插件管理")
        assertEquals(PageRoute.PLUGINS,backdrop.route)
        assertNotEquals(sourceBackground,backdrop.fill)
        val title = decor.tree().filterIsInstance<TextView>().first { it.text.startsWith("全部插件") }
        GroupedRowColors.reconcile(decor)
        val pluginRows = decor.tree().filter { it.contentDescription?.toString()?.endsWith(" · 插件操作") == true }
        assertTrue(pluginRows.size >= 4)
        assertGroupColorSequence(listOf(title.parent as View) + pluginRows,palette)
        assertObjectIconSequence(pluginRows, palette)
        val drivePluginRow = pluginRows.single { it.contentDescription.toString().startsWith("夸克网盘 ·") }
        val drivePluginIcon = drivePluginRow.tree().filterIsInstance<ObjectCardIcon>().single()
        // A related icon follows the actual card, including any adjacency repair.
        assertEquals(GroupedRowColors.identityIndex(driveRows.single()),driveIcon)
        assertEquals(GroupedRowColors.identityIndex(drivePluginRow),drivePluginIcon.identityIndex)
        pluginRows.filter { it.contentDescription.toString().substringBefore(" ·") in sourceIcons }.forEach {
            assertEquals(sourceIcons[it.contentDescription.toString().substringBefore(" ·")],
                it.tree().filterIsInstance<ObjectCardIcon>().single().identityIndex)
        }
        pluginRows.filter { it.contentDescription.toString().substringBefore(" ·") in sourceColors }.forEach {
            assertEquals(sourceColors[it.contentDescription.toString().substringBefore(" ·")],
                GroupedRowColors.identityIndex(it))
        }
        assertTrue((title.parent as View).performClick())
        assertTrue(labels().containsAll(listOf("官方目录", "检查更新", "导入插件")))
    }

    private fun archiveOf(text: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use {
            it.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
            it.write(text.toByteArray())
            it.closeEntry()
        }
        return out.toByteArray()
    }

    @Test fun detachedSitePreservesEffectiveRulesAndRecoversBeforeCleanup() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val root = ctx.getDir("site_plugins", 0)
        val active = root.resolve("hmxz.json")
        val prior = root.resolve("hmxz.rollback")
        val bytes = listOf("../../plugins", "../plugins", "plugins").map {
            java.io.File(it, "sites/HMXZ.rxp")
        }.first { it.isFile }.readBytes()
        val original = java.util.zip.ZipInputStream(bytes.inputStream()).use {
            requireNotNull(it.nextEntry)
            it.readBytes().toString(Charsets.UTF_8)
        }
        fun store() = com.rexmee.app.storage.SitePluginStore(ctx).apply { prepareMigration() }
        assertTrue(store().registry().all().none { it.id == "hmxz" })
        ctx.getSharedPreferences("rexmee_site_plugins_v1", 0).edit().clear().commit()
        ctx.getSharedPreferences("rexmee.tmdb.bootstrap.v1", 0).edit().putBoolean("initialized", true).commit()
        val upgrade = store()
        assertTrue(upgrade.needsCatalogMigration())
        assertTrue(upgrade.installed().isEmpty())
        upgrade.install(bytes.inputStream())
        assertTrue(store().registry().isEnabled("hmxz"))
        assertFalse(store().registry().find("hmxz")!!.builtin)
        val newer = original.replace("1.2.0", "1.10.0")
        ctx.getSharedPreferences("rexmee_site_plugins_v1", 0).edit().clear().commit()
        prior.writeText(newer)
        assertTrue(active.delete())
        root.resolve("hmxz.tmp").writeText("{")
        val restored = store()
        assertEquals("1.10.0", restored.installed().single().version)
        assertTrue(restored.isEnabled("hmxz"))
        assertFalse(prior.exists())
        prior.writeText(original)
        restored.setEnabled("hmxz", false)
        assertFalse(prior.exists())
        assertTrue(runCatching { restored.preview(bytes.inputStream()) }.isFailure)
        assertTrue(runCatching { restored.install(bytes.inputStream()) }.isFailure)
        assertTrue(runCatching { restored.install(archiveOf(newer.replace("海绵小站", "changed")).inputStream()) }.isFailure)
        assertEquals(newer, active.readText())
        assertFalse(store().isEnabled("hmxz"))
        active.writeText("{")
        prior.writeText(newer)
        assertTrue(store().installed().isEmpty())
        assertEquals(newer, prior.readText())
        assertEquals("{", active.readText())
    }

    @Test fun driveCommitRefusesStalePreviewAndCleansOnlyRecognizedBackups() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val store = com.rexmee.app.storage.DrivePluginStore(ctx)
        val root = ctx.getDir("drive_plugins", 0)
        fun pack(v: String) = archiveOf("""{"schemaVersion":1,"kind":"drive","id":"demo","baseUrl":"https://demo.example.org/","name":"Demo","version":"$v","capabilities":["WEB_LOGIN"]}""")
        val old = store.preview(pack("1.9.9").inputStream())
        val next = store.preview(pack("1.10.0").inputStream())
        store.install(old.first, old.second)
        store.setEnabled("demo", true)
        store.install(next.first, next.second)
        val backup = root.resolve("demo.rollback")
        assertFalse(backup.exists())
        backup.writeBytes(old.second)
        root.resolve("user.rollback").writeText("custom")
        assertTrue(runCatching { store.install(old.first, old.second) }.isFailure)
        assertFalse(backup.exists())
        assertEquals("custom", root.resolve("user.rollback").readText())
        assertTrue(store.isEnabled("demo"))
        assertEquals(next.first, store.find("demo"))
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun groupedLight() = measureFlow(false)

    @Config(qualifiers = "w320dp-h568dp-night")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun groupedDarkLarge() = measureFlow(true)

    private fun measureFlow(dark: Boolean) {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = if (dark) 1.6f else 1f
        }, res.displayMetrics)
        host.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
        val palette = RexMeeColors.forDark(dark)
        val ui = HubWidgets(host, palette)
        fun px(dp: Int) = host.rexDp(dp.toFloat()).toInt()
        fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(px(dp), View.MeasureSpec.EXACTLY)
        // Render the parent's actual paint pass, including nested catalog panels.
        val shadowHost = RexMeeShadowHost(host).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val rows = android.widget.LinearLayout(host).apply { orientation = android.widget.LinearLayout.VERTICAL }
        shadowHost.addView(rows)
        for (count in listOf(1, 3)) repeat(count) { index ->
            val card = if (count == 1) ui.panel().apply {
                addView(ui.threadLabel("官方插件目录"))
                addView(ui.pill("已安装"))
            } else ui.pluginCard("插件 $index", "1.0", true, com.rexmee.app.R.drawable.ms_chevron_right) {}
            rows.addView(card, ui.groupRow(card, index, count))
        }
        fun paintCards(): android.graphics.Bitmap {
            shadowHost.measure(exact(320), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            shadowHost.layout(0, 0, shadowHost.measuredWidth, shadowHost.measuredHeight)
            val bitmap = android.graphics.Bitmap.createBitmap(shadowHost.width, shadowHost.height,
                android.graphics.Bitmap.Config.ARGB_8888)
            shadowHost.draw(android.graphics.Canvas(bitmap))
            return bitmap
        }
        val grouped = paintCards()
        // Exterior falloff is allowed outside the corner, never inside the 2dp seams.
        assertTrue(android.graphics.Color.alpha(grouped.getPixel(0,0)) in 0..8)
        for (i in 2 until rows.childCount) {
            val gap = rows.getChildAt(i-1).bottom until rows.getChildAt(i).top
            assertEquals(px(2),gap.count())
            for (y in gap) for (x in 0 until grouped.width)
                assertEquals(0,android.graphics.Color.alpha(grouped.getPixel(x,y)))
        }
        val standalone = ui.panel().apply { minimumHeight = px(64) }
        shadowHost.addView(standalone)
        val separate = paintCards()
        assertTrue(android.graphics.Color.alpha(separate.getPixel(0,standalone.top)) in 0..16)
        assertTrue(android.graphics.Color.alpha(separate.getPixel(px(100), standalone.top + px(30))) > 0)
        val list = android.widget.LinearLayout(host).apply { orientation = android.widget.LinearLayout.VERTICAL }
        for (count in listOf(1, 3)) repeat(count) { i ->
            val row = ui.text("选项").apply { setOnClickListener { } }
            val params = ui.groupRow(row, i, count)
            list.addView(row, params)
            val surface = row.background as DiffuseDrawable
            val radii = requireNotNull(surface.cornerRadii)
            assertEquals(px(if (i == 0) 20 else 4), radii[0].toInt())
            assertEquals(px(if (i == count - 1) 20 else 4), radii[4].toInt())
            assertEquals(if (i == 0) 0 else px(2), params.topMargin)
        }
        // v2.2: all palette identities are opaque and readable; every ordinary role
        // still uses the same measured group geometry on the small-screen fixture.
        fun contrast(fill: Int, ink: Int): Float {
            val first = android.graphics.Color.luminance(fill)
            val second = android.graphics.Color.luminance(ink)
            return (maxOf(first,second) + .05f) / (minOf(first,second) + .05f)
        }
        assertTrue(contrast(palette.accent,palette.buttonText) >= 4.5f)
        val secondary = palette.actionField(ActionRole.SECONDARY)
        assertTrue(secondary.pixels().all { contrast(it, secondary.ink) >= 4.5f })
        val multi = ui.column()
        assertTrue(palette.groupColors().distinct().size >= 24)
        for (identity in palette.groupColors().indices) {
            val fill = palette.groupFill(identity)
            assertEquals(255, android.graphics.Color.alpha(fill))
            for (stateFill in listOf(fill, palette.groupSelectedFill(identity), palette.groupDisabledFill(identity))) {
                assertTrue(contrast(stateFill, palette.groupInk(stateFill)) >= 4.5f)
            }
            assertNotEquals(fill, palette.groupSelectedFill(identity))
            assertNotEquals(fill, palette.groupDisabledFill(identity))
        }
        for (role in GroupRole.entries) {
            val name = "电影 (2016) - " + "BluRay-1080p-x265-10bit-".repeat(8) + ".mkv"
            ui.group(multi,listOf(ui.field("原名称",name,role),ui.field("新名称",name,role)),role)
        }
        GroupedRowColors.reconcile(multi)
        assertGroupColorSequence((0 until multi.childCount).flatMap { i ->
            val group = multi.getChildAt(i) as ViewGroup
            (0 until group.childCount).map { group.getChildAt(it) }
        }, palette)
        multi.measure(exact(320),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        multi.layout(0,0,multi.measuredWidth,multi.measuredHeight)
        for (i in 0 until multi.childCount) {
            val block = multi.getChildAt(i) as ViewGroup
            assertEquals(if (i == 0) 0 else px(12),(block.layoutParams as android.widget.LinearLayout.LayoutParams).topMargin)
            val first = block.getChildAt(0) as ViewGroup
            val last = block.getChildAt(1) as ViewGroup
            assertEquals(px(2),last.top - first.bottom)
            for (row in listOf(first,last)) {
                val value = row.getChildAt(1) as TextView
                assertTrue(value.lineCount > 1)
                assertEquals(value.text.length,value.layout.getLineEnd(value.lineCount - 1))
                assertTrue((0 until value.lineCount).all { value.layout.getEllipsisCount(it) == 0 })
                assertTrue(row.height >= px(48))
            }
        }
        val filename = ui.text("阿修罗 (2016) - " + "BluRay.1080P.x265.10bit.DTS.".repeat(8) + "mkv", 17f)
        list.addView(filename)
        for (tone in FlowTone.entries) {
            assertEquals(255, android.graphics.Color.alpha(tone.fill(palette)))
            assertTrue(SurfaceInk.limits(palette.flowField(tone)).contrast(palette.flowField(tone).foreground) >= 4.5)
        }
        val warning = ui.text("目标已占用").apply { flowBlock(FlowTone.WARNING, palette) }
        val failure = ui.text("未核实").apply { flowBlock(FlowTone.ERROR, palette) }
        list.addView(warning)
        list.addView(failure)
        repeat(20) { list.addView(ui.text("记录").apply { minimumHeight = px(48) }) }
        val scroll = android.widget.ScrollView(host).apply { addView(list) }
        val dialog = RexMeeDialogs.bottomDialog(host)
        val confirm = ui.text("确认执行").apply { minimumHeight = px(48) }
        RexMeeDialogs.showBottomReview(host, dialog, flowHeading(host, "整理预览", FlowTone.PREVIEW), scroll, confirm)
        val decor = requireNotNull(dialog.window).decorView
        decor.measure(exact(320), exact(568))
        decor.layout(0, 0, px(320), px(568))
        repeat(4) { assertTrue(list.getChildAt(it).height >= px(48)) }
        val frame = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
        // The window starts fully transparent during its entrance animation.
        // Draw the actual sheet at its final layout coordinates.
        val content = confirm.parent as ViewGroup
        val sheet = content.parent as ViewGroup
        sheet.clearAnimation()
        val canvas = android.graphics.Canvas(frame)
        val sheetY = decor.height - sheet.height
        canvas.translate(0f, sheetY.toFloat())
        sheet.draw(canvas)
        val pixels = IntArray(frame.width * frame.height)
        frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        println("DiscoveryLayout RexMeeFlow native dark=$dark bitmap=${frame.width}x${frame.height} pixels=${pixels.contentHashCode()} filename=${filename.width}x${filename.height} lines=${filename.lineCount}")
        assertTrue(pixels.count { android.graphics.Color.alpha(it) > 0 } > pixels.size / 2)
        assertTrue(pixels.toSet().size > 5)
        assertTrue(filename.lineCount > 1)
        assertEquals(filename.text.length, filename.layout.getLineEnd(filename.lineCount - 1))
        assertTrue((0 until filename.lineCount).all { filename.layout.getEllipsisCount(it) == 0 })
        assertTrue(list.height > scroll.height && scroll.height > 0)
        assertTrue(warning.visibility == View.VISIBLE && failure.visibility == View.VISIBLE)
        assertEquals(5, FlowTone.values().map { it.fill(palette) }.distinct().size)
        val footerY = sheetY + content.top + confirm.top
        assertTrue(confirm.top >= scroll.bottom && confirm.bottom <= content.height)
        assertTrue(confirm.height >= px(48) && footerY > 0 && footerY + confirm.height <= decor.height)
        scroll.scrollTo(0, list.height)
        assertTrue(scroll.scrollY > 0)
        assertEquals(footerY, sheetY + content.top + confirm.top)
        println("DiscoveryLayout RexMeeFlow dark=$dark viewport=320x568 lines=${filename.lineCount} scroll=${scroll.height}/${list.height} footerY=$footerY height=${confirm.height}")
        dialog.dismiss()
    }
    private var sample = "[酷漫字幕组][黑亚当][Black.Adam][WEB][1080P][DDP5.1 Atmos][特效中英字幕][HEVC-10bit][MKV][V2].mkv"
    private val contentAttempts = java.util.concurrent.atomic.AtomicInteger()
    private val reads = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val raw = "download_007.mkv"
    private val folder = "Arrival (2016) {tmdb-329865}"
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
        if (files.any { it.fid == id && !it.isDirectory }) {
            contentAttempts.incrementAndGet()
            error("File bytes forbidden")
        }
        reads.add(id)
        val rows = files.filter { it.parentFid == id }
        QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, rows, rows.size)
    }
    private val conflicts: PublicationConflicts = { targets, inventory ->
        OrganizeConflictRules.evaluate("""{"schemaVersion":1,"caseSensitive":false,
            "order":["batchConflict","occupied","incomplete","sameFile","available"]}""", targets, inventory)
    }

    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    // Polling may run before the first asynchronous review is displayed.
    // Prefer the top visible dialog (including nested artwork sheets), but
    // retain the latest dismissed dialog for existing dismissal assertions.
    private fun currentDialog(): android.app.Dialog? =
        ShadowDialog.getShownDialogs().lastOrNull { it.isShowing } ?: ShadowDialog.getLatestDialog()
    private fun dialog(): android.app.Dialog = requireNotNull(currentDialog()) { "Expected a dialog" }
    private fun contents() = currentDialog()?.window?.decorView?.tree().orEmpty()

    @Test fun dialogLookupBeforeShowAndAfterNestedDismissal() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertNull(currentDialog())
        assertTrue(contents().isEmpty())
        val parent = RexMeeAlertBuilder(host).setTitle("原审核").show()
        assertSame(parent, dialog())
        val child = RexMeeAlertBuilder(host).setTitle("图片预览").show()
        assertSame(child, dialog())
        child.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(parent, dialog())
        assertTrue(parent.isShowing)
        parent.dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dialog().isShowing)
    }
    private fun labels() = contents().filterIsInstance<TextView>().map { it.text.toString() }
    private fun assignSubtitle(source: String, targetVideo: String) {
        val parent = dialog()
        val choose = contents().single { it.contentDescription == "选择字幕归属 · $source" }
        assertTrue("Owner action must be visible",choose.isShown)
        assertTrue(choose.performClick())
        await { dialog() !== parent && "保留原位" in labels() }
        val target = contents().single {
            it.isClickable && it.contentDescription?.toString()?.substringBefore('\n') == targetVideo
        }
        assertTrue(target.performClick())
        await { dialog() === parent }
        assertTrue(writes.isEmpty())
    }
    private fun visibleLabels() = contents().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun allWorks() = contents().filterIsInstance<android.widget.CheckBox>().single { it.tag == "work_select_all" }
    private fun backLevel() {
        assertTrue(contents().single { it.contentDescription == "返回上一级" && it.isShown }.performClick())
    }
    private fun enterLevel(text: String = "") {
        val arrow = contents().first { arrow ->
            arrow.isShown && arrow.contentDescription == "进入详情" &&
                (arrow.parent as View).tree().filterIsInstance<TextView>().any { text in it.text }
        }
        assertTrue(arrow.performClick())
        assertFalse(arrow.isShown)
    }
    private fun expandWorkCards() {
        if (contents().any { it.tag == "work_page_0" && it.isShown }) enterLevel()
    }
    private fun episodeChoice(episode: String): android.widget.CheckBox {
        while (contents().any { it.contentDescription == "返回上一级" && it.isShown }) backLevel()
        enterLevel(when {
            "TMDB ID：72710" in labels() -> "TMDB ID：72710"
            labels().count { it == "TMDB ID：66732" } > 1 -> "怪奇物语" // Same numeric movie ID.
            else -> "TMDB ID：66732"
        })
        enterLevel("Season 01")
        enterLevel(episode)
        return contents().filterIsInstance<android.widget.CheckBox>().single {
            it.contentDescription?.toString()?.let { desc -> desc.startsWith("选择 ") && episode in desc } == true
        }.also { assertTrue("Episode checkbox must be reachable",it.isShown) }
    }
    private fun openArtwork() {
        contents().first { it.contentDescription?.toString()?.startsWith("选择海报与背景图：") == true }.performClick()
    }

    // Inspect the entire inflated tree, including GONE views, not just the visible screen.
    private fun assertLegacyOrganizerAbsent(root: View) {
        val texts = root.tree().filterIsInstance<TextView>().flatMap {
            listOf(it.text.toString(), it.hint?.toString().orEmpty())
        }
        val obsolete = listOf("确认单部电影下一步整理", "确认创建电影作品目录",
            "确认移动当前视频文件", "确认重命名当前视频文件", "确认当前一步",
            "选择现有 Media 电影文件", "按文件名／路径筛选 Media 视频",
            "TMDB · 手动搜索", "手动修正搜索关键词", "查看更多 Media 视频")
        assertTrue(texts.none { text -> obsolete.any { it == text } })
    }
    private fun await(predicate: () -> Boolean) {
        repeat(600) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(10)
        }
        error("Timed out: " + labels() + " writes=" + writes)
    }
    private fun button(): android.widget.Button {
        // New asynchronous title metadata must settle before advancing an actual review.
        if (contents().any { it.contentDescription == "正在读取片名" })
            await { contents().none { it.contentDescription == "正在读取片名" } }
        if (currentDialog() !is AlertDialog || currentDialog()?.isShowing != true)
            await { currentDialog() is AlertDialog && currentDialog()?.isShowing == true }
        return (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
    }
    @Test @Config(qualifiers = "w320dp-h568dp-night")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun freshModelsAreScopedToVisibleProvider() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.5f
        }, res.displayMetrics)
        mockkConstructor(com.rexmee.app.storage.CredentialVault::class)
        every { anyConstructed<com.rexmee.app.storage.CredentialVault>().decrypt("fixture") } returns "sk-fixture000000000000000000000000"
        val store = AiSettingsStore(host)
        val alpha = store.save(null, "Alpha", AiApiProtocol.OPENAI_CHAT, "https://alpha.invalid", "shared", "")
        val beta = store.save(null, "Beta", AiApiProtocol.OPENAI_CHAT, "https://beta.invalid", "shared", "")
        val prefs = host.getSharedPreferences("rexmee.ai02", 0)
        prefs.edit().putString("key.${alpha.id}", "fixture").putString("key.${beta.id}", "fixture").commit()
        assertTrue(store.key(alpha).startsWith("sk-fixture"))
        val api = com.rexmee.app.ai.AiModels
        mockkObject(api)
        val count = java.util.concurrent.atomic.AtomicInteger()
        val slow = java.util.concurrent.CountDownLatch(1)
        val replied = java.util.concurrent.CountDownLatch(1)
        every { api.fetch(any(),any(),any(),any()) } answers {
            when (count.incrementAndGet()) {
                1 -> error("offline")
                2 -> listOf("shared","ephemeral")
                3 -> { slow.await(10,java.util.concurrent.TimeUnit.SECONDS); replied.countDown(); listOf("late") }
                else -> listOf("shared","other")
            }
        }
        val root = android.widget.LinearLayout(host).apply { orientation = android.widget.LinearLayout.VERTICAL }
        host.setContentView(root)
        val page = ProviderPage(host, RexMeeColors.forDark(true), root, store, {}, {}, {}, { error(it) })
        page.render()
        fun control(name: String) = root.tree().first { it.contentDescription == name }
        fun texts() = root.tree().filterIsInstance<TextView>()
        fun has(value: String) = texts().any { it.text.toString() == value }
        control("Alpha，alpha.invalid").performClick()
        await { has("获取失败，请刷新") }
        assertEquals(1, count.get())
        texts().first { it.text.toString() == "刷新" }.performClick()
        await { has("ephemeral") }
        assertFalse(prefs.all.values.any { "ephemeral" in it.toString() })
        fun layout() {
            root.measure(View.MeasureSpec.makeMeasureSpec(host.rexDp(320f).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,root.measuredWidth,root.measuredHeight)
        }
        layout()
        val cancel = texts().first { it.text.toString() == "取消" }
        val save = texts().first { it.text.toString() == "保存" }
        assertEquals(cancel.height,save.height)
        assertEquals((host.rexDp(8f)+0.5f).toInt(),save.left-cancel.right)
        val height = root.height
        fun frame(v: View) = android.graphics.Bitmap.createBitmap(v.width, v.height,
            android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        val footer = frame(save.parent as View)
        for ((button, fill) in listOf(cancel to 0xff174271.toInt(), save to RexMeeColors.forDark(true).accent)) {
            val surface = button.background as DiffuseDrawable
            assertEquals(fill,surface.color!!.defaultColor)
            val own = frame(button)
            assertEquals(own.getPixel(4, button.height/2), footer.getPixel(button.left+4,button.top+button.height/2))
            assertEquals(0,android.graphics.Color.alpha(own.getPixel(0,0)))
            assertEquals(0,android.graphics.Color.alpha(footer.getPixel(button.left,button.top)))
            assertNull((button.parent as View).background)
            assertTrue(SurfaceInk.limits(surface.active).contrast((button as TextView).currentTextColor) >= 4.5)
        }
        val connectionGroup = (control("名称").parent as View).parent as ViewGroup
        assertEquals(4, connectionGroup.childCount)
        assertNull(control("名称").background)
        assertNull(control("接口地址").background)
        for (name in listOf("名称","接口地址","API Key")) {
            val editor = control(name) as EditText
            val fieldRow = editor.parent as View
            assertNull(editor.background)
            assertTrue(editor.minHeight <= 0)
            assertEquals(0,editor.minimumHeight)
            assertEquals(0,editor.paddingTop+editor.paddingBottom+editor.paddingLeft+editor.paddingRight)
            assertTrue(fieldRow.isClickable)
            assertTrue(fieldRow.height >= host.rexDp(48f).toInt())
            assertEquals(host.rexDp(12f).toInt(),fieldRow.paddingTop)
            assertEquals(host.rexDp(12f).toInt(),fieldRow.paddingBottom)
        }
        assertTrue(connectionGroup.getChildAt(1).contentDescription == "协议")
        val addressTop = (control("接口地址").parent as View).top
        control("协议").performClick()
        layout()
        assertTrue(root.height > height)
        assertTrue((control("接口地址").parent as View).top > addressTop)
        assertEquals(6, connectionGroup.childCount)
        val protocolOptions = (0 until connectionGroup.childCount).map { connectionGroup.getChildAt(it) }.filterIsInstance<android.widget.RadioButton>()
        assertEquals(2, protocolOptions.size)
        assertEquals(1, protocolOptions.count { it.isChecked })
        assertTrue(protocolOptions.all { it.buttonDrawable == null && it.compoundDrawables[0] == null && it.compoundDrawables[2] != null })
        page.back()
        control("Alpha，alpha.invalid").performClick()
        assertFalse(has("ephemeral"))
        await { count.get() == 3 }
        page.back()
        control("Beta，beta.invalid").performClick()
        await { has("other") }
        assertEquals(alpha.id, store.active().id)
        layout()
        fun shape(name: String): List<Int> {
            val bitmap = frame(control(name))
            return (0 until bitmap.height).map { y ->
                (0 until bitmap.width).first { x -> android.graphics.Color.alpha(bitmap.getPixel(x,y)) > 127 }
            }
        }
        val first = shape("shared")
        val second = shape("other")
        assertTrue(first.first() > first.last() && second.last() > second.first())
        assertEquals(control("shared").height, control("other").height)
        fun fill(): Int = frame(control("shared")).let { it.getPixel(5, it.height / 2) }
        val modelPalette = RexMeeColors.forDark(true)
        GroupedRowColors.reconcile(root)
        val modelIdentity = requireNotNull(GroupedRowColors.identityIndex(control("shared")))
        assertEquals(modelPalette.groupFill(modelIdentity), (control("shared").background as DiffuseDrawable).color!!.defaultColor)
        assertTrue(GroupColorPool.contrast(fill(),modelPalette.groupInk(modelPalette.groupFill(modelIdentity))) >= 4.5)
        assertFalse(control("shared").isSelected)
        control("shared").performClick()
        slow.countDown()
        assertTrue(replied.await(2, java.util.concurrent.TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        layout()
        assertEquals(first, shape("shared"))
        assertEquals(second, shape("other"))
        GroupedRowColors.reconcile(root)
        assertEquals(modelIdentity, GroupedRowColors.identityIndex(control("shared")))
        assertEquals(modelPalette.groupSelectedFill(modelIdentity), (control("shared").background as DiffuseDrawable).color!!.defaultColor)
        assertTrue(GroupColorPool.contrast(fill(),modelPalette.groupInk(modelPalette.groupFill(modelIdentity))) >= 4.5)
        assertTrue(control("shared").isSelected)
        assertEquals(beta.id, AiSettingsStore(host).active().id)
        assertEquals(4, count.get())
        assertFalse(has("late"))
    }


    @Test fun discoveryCardsOpenScrollableDetailsAndKeepSearch() = discoveryCards(false)

    @Test fun aiMigrationAndModelLookupStayLocal() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val prefs = host.getSharedPreferences("rexmee.ai02", 0)
        val id = java.util.UUID.randomUUID().toString()
        val base = "https://api.openai.com/v1"
        val protocol = AiApiProtocol.OPENAI_CHAT
        val data = JSONObject().put("id", id).put("name", "OpenAI").put("protocol", protocol.name)
            .put("baseUrl", base).put("model", "legacy")
        prefs.edit().putString("profiles", org.json.JSONArray().put(data).toString())
            .putString("active", id).putString("key.$id", "ciphertext").commit()
        val store = AiSettingsStore(host)
        assertEquals(listOf("legacy"), store.selected(store.active()))
        store.save(id, "Renamed", protocol, base, "legacy", "", listOf("legacy", "second"))
        store.select(id, "second")
        assertEquals("second", AiSettingsStore(host).active().model)
        assertEquals("ciphertext", prefs.getString("key.$id", null))
        assertTrue(runCatching { store.save(id, "Other", protocol, "https://other.example/v1", "second", "") }.isFailure)
        val models = com.rexmee.app.ai.AiModels
        assertEquals("$base/models", models.endpoint("$base/chat/completions", protocol))
        assertEquals("https://api.deepseek.com/models", models.endpoint("https://api.deepseek.com", protocol))
        assertEquals("https://api.anthropic.com/v1/models",
            models.endpoint("https://api.anthropic.com", AiApiProtocol.ANTHROPIC_MESSAGES))
        val fake = mockk<java.net.HttpURLConnection>(relaxed = true)
        every { fake.responseCode } returns 302
        assertTrue(runCatching { models.fetch(base, protocol, "sk-fixture000000000000000000000000") { fake } }.isFailure)
        verify { fake.instanceFollowRedirects = false }
        assertEquals(listOf("second"), store.selected(store.active()))
        assertFalse(prefs.contains("models.$id"))
        every { fake.responseCode } returns 200
        every { fake.inputStream } returns """{"data":[{"id":"first"},{"id":"first"}]}""".byteInputStream()
        assertEquals(listOf("first"), models.fetch(base, protocol, "sk-fixture000000000000000000000000") { fake })
        assertEquals("second", store.active().model)
    }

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

    private fun assertObjectIconSequence(rows: List<View>, palette: RexMeeColors) {
        val icons = rows.map { row ->
            val icon = row.tree().filterIsInstance<ObjectCardIcon>().single()
            val p = icon.layoutParams as android.widget.LinearLayout.LayoutParams
            fun px(dp: Int) = icon.context.rexDp(dp.toFloat()).toInt()
            assertEquals(px(48), p.width)
            assertEquals(px(48), p.height)
            assertEquals(px(12), p.rightMargin)
            val fill = icon.background as android.graphics.drawable.GradientDrawable
            assertEquals(icon.context.rexDp(24f), fill.cornerRadius, .01f)
            assertEquals(icon.pairing.circle, fill.color!!.defaultColor)
            assertEquals(px(24), icon.getChildAt(0).layoutParams.width)
            assertEquals(px(24), icon.getChildAt(0).layoutParams.height)
            assertFalse(icon.isClickable)
            val card = requireNotNull(GroupedRowColors.identityIndex(row))
            assertEquals(card,icon.identityIndex)
            assertTrue(GroupColorPool.contrast(icon.pairing.circle, icon.pairing.symbol) >= 3.0)
            assertEquals(ObjectIconPool.pair(card,palette.darkTheme),icon.pairing)
            icon.identityIndex
        }
        icons.chunked(GroupColorPool.size).forEach { assertEquals(it.size, it.distinct().size) }
        icons.zipWithNext().forEach { (a,b) -> assertTrue(GroupColorPool.compatible(a,b,palette.darkTheme)) }
    }

    @Test fun nativeDrivePaginationUsesOneMulticolorAllocation() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(false)
        val calls = mutableListOf<Pair<String,Int>>()
        val routes = mutableListOf<PageRoute>()
        val browser = QuarkNativeBrowserPanel(activity, HubWidgets(activity, colors), { true }, colors,
            readFolder = { id, page, _, _ ->
                synchronized(calls) { calls.add(id to page) }
                val start = (page - 1) * 18
                val rows = if (id == "0") (start until start + 18).map {
                    QuarkDriveEntry("fixture-$it", "目录 $it", true, null, null, id)
                } else emptyList()
                QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,rows,if (id == "0") 36 else 0,
                    id == "0" && page == 1)
            }, searchDrive = reader, resolveSearchPath = { _, _, _ -> null }, onBrowsePageChanged = { routes.add(it) })
        activity.setContentView(browser.view)
        fun rows() = browser.view.tree().filter { it.contentDescription?.toString()?.startsWith("文件夹 目录 ") == true }
        browser.loadRoot()
        await { rows().size == 18 }
        assertEquals(PageRoute.DRIVE_ROOT,routes.last())
        GroupedRowColors.reconcile(browser.view)
        assertGroupColorSequence(rows(),colors)
        assertObjectIconSequence(rows(), colors)
        val firstIcons = rows().map { it.tree().filterIsInstance<ObjectCardIcon>().single().identityIndex }
        val first = rows().map { GroupedRowColors.identityIndex(it) }
        browser.view.tree().filterIsInstance<android.widget.Button>().single { it.text == "加载更多" }.performClick()
        await { rows().size == 36 }
        assertEquals(PageRoute.DRIVE_ROOT,routes.last())
        GroupedRowColors.reconcile(browser.view)
        assertGroupColorSequence(rows(),colors)
        assertEquals(first, rows().take(18).map { GroupedRowColors.identityIndex(it) })
        assertObjectIconSequence(rows(), colors)
        assertEquals(firstIcons, rows().take(18).map { it.tree().filterIsInstance<ObjectCardIcon>().single().identityIndex })

        rows().first().performClick()
        await { synchronized(calls) { calls.contains("fixture-0" to 1) } }
        assertEquals(PageRoute.DRIVE_FOLDER,routes.last())
        assertTrue(browser.back())
        await { rows().size >= 18 }
        assertEquals(PageRoute.DRIVE_ROOT,routes.last())
        browser.dispose()
        assertTrue(writes.isEmpty())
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
        val directory = officialBusiness().directory
        every { organizer.directoryPresentation(any()) } answers {
            MediaOrganizerProvider.DirectoryPresentation.from(firstArg(),directory)
        }
        every { organizer.videoNames(any()) } answers {
            firstArg<Collection<String>>().filter(directory::video).toSet()
        }
        lateinit var panel: OrganizeWorkbenchPanel
        for ((id, parent) in listOf("a" to "lib", "b" to "media")) {
            files.add(QuarkDriveEntry(id, "同名", true, null, null, parent))
            files.add(QuarkDriveEntry(id+"2", "二层", true, null, null, id))
        }
        panel = OrganizeWorkbenchPanel(activity, RexMeeColors.forDark(false),
            readFolder = reader, onParseFilename = { error("unexpected suggestion") },
            onCheckConflicts = conflicts, mediaOrganizer = organizer,
            onPageChanged = { title.text = it?.let(::areaTitle) ?: "整理" },
            onRootAvailable = { enabled ->
                if (enabled) title.rootAction { panel.returnToRoot() } else title.rootAction(null)
            })
        activity.setContentView(panel.view)
        GroupedRowColors.reconcile(panel.view)
        assertObjectIconSequence(panel.view.tree().filter {
            it.contentDescription?.toString()?.endsWith("，进入资源库") == true
        }, RexMeeColors.forDark(false))
        fun row(name: String) = panel.view.tree().find { it.contentDescription == "文件夹 $name" }
        fun path(value: String) = await { !panel.isRunning() &&
            panel.view.tree().filterIsInstance<RexMeePathBar>().any { it.contentDescription?.toString() == value } }
        for ((area, label) in listOf("Library" to "资源库", "Media" to "媒体库")) {
            panel.view.tree().first { it.contentDescription == area + "，进入资源库" }.performClick()
            await { !panel.isRunning() && row("同名") != null }
            GroupedRowColors.reconcile(panel.view)
            assertObjectIconSequence(listOf(requireNotNull(row("同名"))), RexMeeColors.forDark(false))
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

    private val previousProxy = java.net.ProxySelector.getDefault()

    @org.junit.Before fun blockRealDriveTraffic() {
        java.net.ProxySelector.setDefault(object : java.net.ProxySelector() {
            override fun select(uri: java.net.URI): List<java.net.Proxy> {
                if (uri.host?.endsWith(".quark.cn") == true || uri.host == "quark.cn") {
                    contentAttempts.incrementAndGet()
                    error("Only the simulated directory and write APIs are allowed")
                }
                return previousProxy?.select(uri) ?: listOf(java.net.Proxy.NO_PROXY)
            }
            override fun connectFailed(uri: java.net.URI, address: java.net.SocketAddress,
                error: java.io.IOException) = Unit
        })
    }

    @After fun clean() {
        LibraryResourcePolicy.store = null
        java.net.ProxySelector.setDefault(previousProxy)
        unmockkAll()
        assertEquals(0, contentAttempts.get())
    }
    @Test fun installedLegacyDriveOnlyLosesReadPermission() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        val drive = com.rexmee.app.storage.DrivePluginStore(ctx)
        val old = java.util.Base64.getDecoder().decode("UEsDBBQAAAAAAAAAIQBYtbAkXgEAAF4BAAANAAAAbWFuaWZlc3QuanNvbnsic2NoZW1hVmVyc2lvbiI6OCwia2luZCI6ImRyaXZlIiwiaWQiOiJxdWFyayIsIm5hbWUiOiLlpLjlhYvnvZHnm5giLCJ2ZXJzaW9uIjoiMS43LjAiLCJiYXNlVXJsIjoiaHR0cHM6Ly9wYW4ucXVhcmsuY24vIiwiY2FwYWJpbGl0aWVzIjpbIldFQl9MT0dJTiIsIkZPTERFUl9MSVNUIiwiQ0xPVURfU0VBUkNIIiwiU0hBUkVfVFJBTlNGRVIiLCJGSUxFX01PVkUiLCJGSUxFX1JFTkFNRSIsIkZPTERFUl9UUkFTSCIsIkZPTERFUl9NT1ZFIiwiRk9MREVSX1JFTkFNRSIsIkZPTERFUl9DUkVBVEUiLCJORk9fUkVBRCIsIlNJREVDQVJfV1JJVEUiXSwiZm9sZGVyUGFnZVNpemUiOjUwLCJzZWFyY2hQYWdlU2l6ZSI6NTB9UEsBAhQDFAAAAAAAAAAhAFi1sCReAQAAXgEAAA0AAAAAAAAAAAAAAIABAAAAAG1hbmlmZXN0Lmpzb25QSwUGAAAAAAEAAQA7AAAAiQEAAAAA")
        val hash = ExtensionPackageInspector.sha256(old)
        java.io.File(ctx.getDir("drive_plugins",0),"quark.rxp").writeBytes(old)
        ctx.getSharedPreferences("rexmee_drive_plugins_v1",0).edit()
            .putBoolean("official-quark:$hash", true).commit()
        val before = requireNotNull(drive.find("quark"))
        drive.setStage("quark",DriveSessionStage.WEB_REPORTED)
        drive.setAdded("quark",true)
        assertThrows(IllegalArgumentException::class.java) { drive.preview(old.inputStream(),hash) }
        assertThrows(IllegalArgumentException::class.java) { LegacyPluginCapabilities.drive("NFO_READ") }
        for (family in PluginFamily.values()) {
            assertNull(HostCapabilityPolicy.permission(family,UnifiedPluginCapability("drive.nfo.read")))
            assertNull(HostCapabilityPolicy.permission(family,UnifiedPluginCapability("media.stream.inspect")))
        }
        val fresh = java.io.File("../../plugins/drives/Quark.rxp").readBytes()
        val digest = ExtensionPackageInspector.sha256(fresh)
        val spec = drive.preview(fresh.inputStream(),digest).first
        assertEquals(before.capabilities,spec.capabilities)
        drive.install(spec,fresh,digest)
        assertEquals(DriveSessionStage.WEB_REPORTED,drive.stage("quark"))
        assertTrue("quark" in drive.addedIds())
        assertEquals(spec,drive.find("quark"))
    }

    @Test fun legacyOrganizerRuleIsOnlyMigratedForOfficialHash() {
        val old = java.io.File("../tests/fixtures/plugins/MediaOrganizer/1.2.0/MediaOrganizer.rxp")
        val legacy = java.util.zip.ZipFile(old).use { z ->
            z.getInputStream(z.getEntry("rules/publication.json")).bufferedReader().use { it.readText() }
        }
        assertThrows(IllegalArgumentException::class.java) { MediaOrganizerRules.parse(legacy,"other") }
        assertTrue(MediaOrganizerRules.parse(legacy,
            ExtensionPackageInspector.sha256(old.readBytes())).workEnabled)
    }

    @Test fun officialPackagesRoundTripThroughSelectedActions() = roundTrip(false)
    @Test fun officialSeriesSeasonRoundTrip() = roundTrip(true)

    // Keep the old scenario-specific fake drive outcomes, but bind them at the
    // common queue's mutation interface. No network request can escape this fixture.
    private fun bindQueueMutationFixture(defaults: Boolean) {
        if (!isMockKMock(DriveMutationHost)) mockkObject(DriveMutationHost)
        if (!isMockKMock(QuarkScrapeAssetUploader)) mockkObject(QuarkScrapeAssetUploader)
        if (!isMockKMock(QuarkSidecarReplacement)) mockkObject(QuarkSidecarReplacement)
        if (defaults) {
            mockkObject(QuarkMovieOrganizer,QuarkFileMove)
            every { QuarkMovieOrganizer.createOne(any(),any(),any(),any()) } throws AssertionError("Unexpected directory create")
            every { QuarkMovieOrganizer.renameOne(any(),any(),any(),any()) } throws AssertionError("Unexpected rename")
            every { QuarkFileMove.moveAndWait(any(),any(),any(),any()) } throws AssertionError("Unexpected move")
        }
        val mutation = mockk<DriveMutationSession>()
        every { DriveMutationHost.session(any()) } returns mutation
        every { mutation.observe(any(),any(),any(),any()) } just Runs
        every { mutation.create(any(),any(),any(),any()) } answers {
            QuarkMovieOrganizer.createOne(firstArg(),secondArg(),thirdArg(),arg(3))
            null
        }
        every { mutation.rename(any(),any(),any(),any(),any()) } answers {
            QuarkMovieOrganizer.renameOne(firstArg(),secondArg(),thirdArg(),arg(3))
            null
        }
        every { mutation.move(any(),any(),any(),any()) } answers {
            val result = QuarkFileMove.moveAndWait(firstArg(),secondArg(),thirdArg(),arg(3))
            check(result.isEmpty()) { result }
            null
        }
        every { QuarkScrapeAssetUploader.uploadPlanned(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val step = arg<HierarchyStep>(4)
            val result = QuarkScrapeAssetUploader.uploadApproved(firstArg(),secondArg(),thirdArg(),
                step.name,arg(5),requireNotNull(step.asset?.mime),arg(6),arg(7),arg(8),false)
            if (result.verified) { QuarkMoveGate.active = true; QuarkMoveGate.active = false }
            result
        }
        every { QuarkSidecarReplacement.replacePlanned(any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val approval = arg<HierarchyApproval>(2)
            val step = arg<HierarchyStep>(3)
            val asset = requireNotNull(step.asset)
            val area = secondArg<ScannedArea>()
            val expectedOwner = approval.items.single { it.key == step.owner }.source.file
            val owner = area.entries.single { it.fid == expectedOwner.fid }
            val old = area.entries.single { it.fid == requireNotNull(asset.replace).fid }
            val result = QuarkSidecarReplacement.replaceApproved(firstArg(),area,
                owner,old,requireNotNull(asset.url),arg(5),arg(6),arg(7))
            if (result.verified) { QuarkMoveGate.active = true; QuarkMoveGate.active = false }
            result
        }
    }

    private lateinit var hierarchyDispatcher: HostCapabilityDispatcher
    private fun signedOrganizer(ctx: android.content.Context, mode: String = "current",
                                folderReader: (String,Int,String?,String?) -> QuarkDrivePage = reader,
                                mutationDefaults: Boolean = true): MediaOrganizerProvider {
        val store = com.rexmee.app.storage.ExtensionPackageStore(java.nio.file.Files.createTempDirectory("work").toFile())
        val path = when (mode) {
            "old" -> "../tests/fixtures/plugins/MediaOrganizer/1.5.0/MediaOrganizer.rxp"
            "transferOld" -> "../tests/fixtures/plugins/MediaOrganizer/1.6.0/MediaOrganizer.rxp"
            "folderOld" -> "../tests/fixtures/plugins/MediaOrganizer/1.7.0/MediaOrganizer.rxp"
            "workOld" -> "../tests/fixtures/plugins/MediaOrganizer/1.8.0/MediaOrganizer.rxp"
            "businessOld" -> "../tests/fixtures/plugins/MediaOrganizer/1.9.0/MediaOrganizer.rxp"
            "directoryOld" -> "../tests/fixtures/plugins/MediaOrganizer/1.10.0/MediaOrganizer.rxp"
            "hierarchyPriorBatch" -> "../tests/fixtures/plugins/MediaOrganizer/1.14.0/MediaOrganizer.rxp"
            "hierarchyPriorMO" -> "../tests/fixtures/plugins/MediaOrganizer/1.13.0/MediaOrganizer.rxp"
            else -> "../../plugins/metadata/MediaOrganizer.rxp"
        }
        val installed = if (mode == "absent") null else store.install(
            java.io.File(path).inputStream().use { store.preview(it) }, approvePublisher=true)
        installed?.let { store.setEnabled(it.manifest.id,mode != "disabled") }
        val drive = com.rexmee.app.storage.DrivePluginStore(ctx)
        val bytes = java.io.File("../../plugins/drives/Quark.rxp").readBytes()
        val hash = ExtensionPackageInspector.sha256(bytes)
        assertThrows(IllegalArgumentException::class.java) { drive.preview(bytes.inputStream()) }
        val spec = drive.preview(bytes.inputStream(),hash).first
        drive.install(spec,bytes,hash)
        QuarkDriveBrowser.initialize(ctx)
        assertEquals("1.14.0",drive.find("quark")?.version)
        if (mode == "current" || mode.startsWith("hierarchy")) {
            if (mode == "current") bindQueueMutationFixture(mutationDefaults)
            LibraryResourcePolicy.store = store
            for (name in listOf("MediaIntelligence","TMDB","OrganizeConflictCheck")) {
                if (mode == "hierarchyMissing" && name == "MediaIntelligence") continue
                val archive = if (mode == "hierarchyPrior" && name == "TMDB")
                    "../tests/fixtures/plugins/TMDB/1.3.0/TMDB.rxp" else "../../plugins/metadata/$name.rxp"
                val pack = store.install(java.io.File(archive).inputStream()
                    .use { store.preview(it,com.rexmee.app.storage.ExtensionInstallOrigin.OFFICIAL_CATALOG) },true)
                store.setEnabled(pack.manifest.id,mode != "hierarchyDisabled" || name != "TMDB")
            }
            val packs = store.all()
            val registry = UnifiedPluginRegistry(listOf(
                UnifiedPluginEntry(PluginFamily.DRIVE,"quark",spec.name,spec.version,true,
                    capabilities=spec.capabilities.map { LegacyPluginCapabilities.drive(it.name) })) +
                packs.map { item -> UnifiedPluginEntry(PluginFamily.EXTENSION,item.manifest.id,item.manifest.id,
                    item.manifest.version,item.enabled,publisherFingerprint=item.publisherFingerprint,
                    capabilities=item.manifest.capabilities.map { UnifiedPluginCapability(it.id,it.version) }) })
            val dispatcher = HostCapabilityDispatcher({registry},{ entry ->
                packs.singleOrNull { it.manifest.id == entry.legacyId }?.packageHash ?: hash })
            hierarchyDispatcher = dispatcher
            return MediaOrganizerProvider(store,dispatcher,folderReader)
        }
        val registry = UnifiedPluginRegistry(listOf(
            UnifiedPluginEntry(PluginFamily.DRIVE,"quark",spec.name,spec.version,true,
                capabilities=spec.capabilities.map { LegacyPluginCapabilities.drive(it.name) })) +
            listOfNotNull(installed?.let { UnifiedPluginEntry(PluginFamily.EXTENSION,it.manifest.id,"Media Organizer",
                it.manifest.version,mode != "disabled",
                capabilities=listOf(UnifiedPluginCapability(MediaOrganizerRules.CAPABILITY))) }))
        val dispatcher = HostCapabilityDispatcher({registry},{ if (it.family == PluginFamily.EXTENSION) installed?.packageHash else hash })
        return MediaOrganizerProvider(store,dispatcher,folderReader,::signedProfile)
    }


    private fun signedProfile() = java.util.zip.ZipFile("../../plugins/metadata/MediaIntelligence.rxp").use { zip ->
        val raw = zip.getInputStream(zip.getEntry("rules/filename.json")).bufferedReader().readText()
        requireNotNull(com.rexmee.app.core.extensions.FilenameParameters.load(raw).identity)
    }

    @Test fun signedOrganizeReviewKeepsSupOutOfScrapeAssets() = reviewSup(false)
    @Test fun mediaBrowserShowsUnrelatedSupAndSingleMovieIncludesIt() = reviewSup(true)

    @Test fun sawXSingleMovieDefaultsUnrelatedSupWithoutReadingIt() = reviewSup(true,true)

    private fun reviewSup(single: Boolean, saw: Boolean = false) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        val title = if (saw) "电锯惊魂10" else "悲情三角"
        val year = if (saw) 2023 else 2022
        val movieId = if (saw) 951491 else 497828
        val originalTitle = if (saw) "Saw X" else "Triangle of Sadness"
        val folderName = if (saw) "SawX" else "Triangle.of.Sadness"
        val video = if (saw) "SawX.蓝光1080P.中英特效字幕.亿万同人字幕组.mp4" else "Triangle.of.Sadness.CC蓝光1080P.中英特效字幕.亿万同人字幕组.mp4"
        val original = if (single) "Saw.x.2023.1080p.chseng.sup" else video.removeSuffix(".mp4") + ".sup"
        val target = "$title ($year) {tmdb-$movieId} - BluRay.1080p.sup"
        files.add(QuarkDriveEntry("rawFolder",folderName,true,null,null,"media"))
        files.add(QuarkDriveEntry("sourceMovie",video,false,99L,null,"rawFolder"))
        files.add(QuarkDriveEntry("subtitle",original,false,10L,null,"rawFolder"))
        val before = files.toList()
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(MetadataCapabilityHost)
        val calls = java.util.concurrent.CopyOnWriteArrayList<MovieIdentity>()
        every { MetadataCapabilityHost.searchMovie(any(),any()) } answers {
            calls.add(firstArg<MovieIdentity>())
            listOf(DiscoveryTitle(movieId,title,originalTitle,"",year.toString(),null,null,"movie"))
        }
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
        every { MetadataCapabilityHost.movieImages(any(),any()) } returns TmdbArtworkGallery(emptyList(),emptyList())
        every { MetadataCapabilityHost.movieDetail(movieId,any()) } returns TmdbMovieMetadata(
            movieId,title,originalTitle,"",year,"",8.0,116,"",emptyList(),emptyList(),
            emptyList(),null,"https://fixture.invalid/front.jpg","https://fixture.invalid/back.jpg")
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ requireNotNull(LibraryResourcePolicy.store).runMediaCapability(
                "org.rexmee.media-intelligence",ExtensionMediaEngine.PARSE,it) },
            onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        run {
            fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$folderName" }
            await { row()!=null && !panel.isRunning() }
            if (single) {
                (row()!!.parent as View).performClick()
                await { panel.view.tree().any { it.contentDescription == "文件 $original" } && !panel.isRunning() }
                val subtitle = panel.view.tree().single { it.contentDescription == "文件 $original" }
                assertTrue(subtitle.tree().filterIsInstance<TextView>().any { it.text == "字幕文件" })
                panel.view.tree().single { it.contentDescription == "选择资源：$video" }.performClick()
            } else row()!!.performClick()
        }
        panel.selectedActions().single { it.label=="整理" }.run()
        await { "下一步" in labels() && !panel.isRunning() }
        if (saw) assertTrue(calls.isNotEmpty()) else assertEquals(listOf(MovieIdentity("Triangle of Sadness",0)),calls.toList())
        assertTrue(labels().contains("TMDB ID：$movieId"))
        await { button().isEnabled }
        button().performClick()
        await { "确认整理" in labels() && !panel.isRunning() }
        expandWorkCards()
        val sections = listOf("目录信息","正片文件","配套文件","命名参数","刮削资料")
        assertEquals(sections,labels().filter { it in sections })
        val texts = contents().filterIsInstance<TextView>()
        val current = texts.single { it.text.toString() == target }
        val source = texts.single { it.text.toString() == original }
        assertTrue(current.isShown && source.isShown && texts.indexOf(current) < texts.indexOf(source))
        assertEquals("business_target_name",current.tag)
        assertEquals("business_original_name",source.tag)
        assertEquals("/Media/Movies/$title ($year) {tmdb-$movieId}/$target",current.contentDescription)
        assertEquals("/Media/$folderName/$original",source.contentDescription)
        val group = current.parent.parent as View
        val box = group.tree().filterIsInstance<android.widget.CheckBox>().single()
        assertEquals("选择配套文件 · $original",box.contentDescription)
        val header = box.parent as View
        val action = header.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }
        assertEquals("重命名",action.text.toString())
        assertTrue(box.isChecked && box.isEnabled)
        box.performClick()
        assertFalse(box.isChecked)
        assertEquals("未选择 · 保留原位",action.text.toString())
        box.performClick()
        assertTrue(box.isChecked)
        assertEquals("重命名",action.text.toString())
        assertTrue(button().isEnabled)
        dialog().cancel()
        assertEquals(before,files.toList())
        assertEquals(0,contentAttempts.get())
        assertTrue(writes.isEmpty())
        panel.dispose()
    }

    @Test fun signedFolderWithConsecutivePrefixesSearchesOnlyTheRealMovie() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        val title = "请以你的名字呼唤我"
        val folderName = "$title.2017.中英特效字幕"
        val video = "[V1][x265 高码]$title.Call Me By Your Name.2017.BluRay.1080P.H265.10bit.原音.中英特效字幕『韩×影特效字幕公众号：Movie、徒』.mp4"
        files.add(QuarkDriveEntry("rawFolder",folderName,true,null,null,"media"))
        files.add(QuarkDriveEntry("sourceMovie",video,false,99L,null,"rawFolder"))
        val before = files.toList()
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(MetadataCapabilityHost)
        val calls = java.util.concurrent.CopyOnWriteArrayList<MovieIdentity>()
        every { MetadataCapabilityHost.searchMovie(any(),any()) } answers {
            calls.add(firstArg<MovieIdentity>())
            listOf(DiscoveryTitle(398818,title,"Call Me by Your Name","","2017",null,null,"movie"))
        }
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ requireNotNull(LibraryResourcePolicy.store).runMediaCapability(
                "org.rexmee.media-intelligence",ExtensionMediaEngine.PARSE,it) },
            onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        run {
            fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$folderName" }
            await { row()!=null && !panel.isRunning() }
            row()!!.performClick()
        }
        panel.selectedActions().single { it.label=="整理" }.run()
        await { "下一步" in labels() && !panel.isRunning() }
        assertEquals(listOf(MovieIdentity(title,2017)),calls.toList())
        assertTrue(labels().contains("TMDB ID：398818"))
        assertTrue(button().isEnabled)
        dialog().cancel()
        verify(exactly=0) { MetadataCapabilityHost.movieDetail(any(),any()) }
        assertEquals(before,files.toList())
        assertEquals(0,contentAttempts.get())
        assertTrue(writes.isEmpty())
        panel.dispose()
    }

    @Test fun signedSelectedMovieRequestsUseOneWorkQueryAndCancelCleanly() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        val first = "[x264 标清]菊次郎的夏天.1999.BluRay.1080P.H264.国日双语.中日特效字幕.mkv"
        val second = "[x265 高码]鲁邦三世： 卡里奥斯特罗城.1979.BluRay.1080P.H265.10bit.mp4"
        val selected = listOf(first,first.replace("1080P","2160p"),second)
        selected.forEachIndexed { i,name -> files.add(QuarkDriveEntry("selected$i",name,false,99L,null,"media")) }
        val before = files.toList()
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(MetadataCapabilityHost)
        val calls = java.util.concurrent.CopyOnWriteArrayList<MovieIdentity>()
        every { MetadataCapabilityHost.searchMovie(any(),any()) } answers {
            val work = firstArg<MovieIdentity>()
            calls.add(work)
            if (work.year == 0) listOf(10001,999,999).map {
                DiscoveryTitle(it,work.title,work.title,"",if (it == 999) "2001" else "1999",null,null,"movie")
            } else listOf(DiscoveryTitle(if (work.year == 1979) 15371 else 10001,
                work.title,work.title,"",work.year.toString(),null,null,"movie"))
        }
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ requireNotNull(LibraryResourcePolicy.store).runMediaCapability(
                "org.rexmee.media-intelligence",ExtensionMediaEngine.PARSE,it) },
            onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        for (name in selected) {
            fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
            await { row()!=null && !panel.isRunning() }
            row()!!.performClick()
        }
        panel.selectedActions().single { it.label=="整理" }.run()
        await { "下一步" in labels() && !panel.isRunning() }
        assertEquals(listOf(MovieIdentity("鲁邦三世：卡里奥斯特罗城",1979),MovieIdentity("菊次郎的夏天",1999)),
            calls.sortedBy { it.year })
        assertEquals(1,labels().count { it=="TMDB ID：10001" })
        assertEquals(1,labels().count { it=="TMDB ID：15371" })
        assertTrue(button().isEnabled)
        assertTrue(labels().any { it.contains("已预选 3 项") })
        fun card(id: Int): View {
            val label = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：$id" }
            return label.parent.parent as View
        }
        val header = allWorks()
        assertSame(header.parent,contents().single { it.tag == "flow_status_title" }.parent)
        assertTrue(header.isChecked)
        header.performClick()
        assertFalse(button().isEnabled)
        assertEquals(2,contents().filterIsInstance<EditText>().size)
        header.performClick()
        await { button().isEnabled }
        assertTrue(labels().any { "已预选 3 项" in it })
        assertEquals(2,contents().count { it.contentDescription == "展开详情" })
        val section = card(10001).parent.parent as View
        val secondSection = card(15371).parent.parent as View
        assertTrue(listOf(section,secondSection).any {
            (it.layoutParams as android.widget.LinearLayout.LayoutParams).topMargin == activity.rexDp(12f).toInt()
        })
        assertTrue(card(10001).tree().filterIsInstance<TextView>().any { PageTextRoles.isBareBlueAction(it) })
        await { button().isEnabled }
        repeat(2) {
            assertTrue(card(10001).tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
            card(10001).performClick()
            assertTrue(button().isEnabled)
            assertFalse(card(10001).tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
            assertTrue(labels().any { "待确认 1 部" in it })
            card(10001).performClick()
            await { button().isEnabled }
            assertTrue(labels().any { "已确认 2 项" in it && "已预选 1 项" in it })
        }
        assertEquals(2,contents().count { it.contentDescription == "展开详情" })
        assertTrue(contents().none { it is EditText })
        fun arrow(id: Int) = card(id).tree().filterIsInstance<OpticalFoldIndicator>().single()
        assertTrue(arrow(10001).performClick())
        await { "TMDB ID：999" in labels() }
        assertEquals(1,labels().count { it == "TMDB ID：999" })
        assertEquals(1,calls.count { it.year == 0 })
        assertEquals("收起详情",arrow(10001).contentDescription)
        assertEquals("展开详情",arrow(15371).contentDescription)
        assertTrue(card(10001).isSelected && card(15371).isSelected)
        assertSame(section,card(999).parent.parent)
        assertTrue(arrow(10001).performClick())
        assertTrue(arrow(10001).performClick())
        card(10001).performClick()
        assertSame(section,contents().filterIsInstance<EditText>().single().parent.parent)
        assertTrue(card(15371).isSelected)
        assertFalse(card(10001).isSelected)
        assertEquals("收起详情",arrow(10001).contentDescription)
        arrow(10001).performClick()
        assertEquals("展开详情",arrow(10001).contentDescription)
        assertEquals(1,contents().filterIsInstance<EditText>().size)
        card(10001).performClick()
        await { button().isEnabled }
        assertEquals(1,calls.count { it.year == 0 })
        assertTrue(labels().none { it == "排除此作品" || it == "取消排除" })
        card(10001).performClick()
        card(15371).performClick()
        assertFalse(button().isEnabled)
        card(10001).performClick()
        await { button().isEnabled }
        verify(exactly=0) { MetadataCapabilityHost.movieDetail(any(),any()) }
        dialog().cancel()
        assertEquals(before,files.toList())
        assertTrue(writes.isEmpty())
        assertEquals(0,contentAttempts.get())
        panel.dispose()
    }

    @Test fun hierarchySelectionShowsPostersAndRequiresOneDecisionForAllEight() = seasonReview("Media")
    @Test fun hierarchyLibrarySelectionShowsOneDecisionForEightBeforePublishing() = seasonReview("Library")

    private fun seasonReview(area: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        val fixture = HierarchyTest()
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(DiscoveryCatalog)
        val searches = java.util.concurrent.CopyOnWriteArrayList<String>()
        every { DiscoveryCatalog.readRelative(any(),any()) } answers {
            val route = firstArg<String>()
            if ("search/tv" in route) searches.add(route)
            fixture.stranger(route,true)
        }
        val season = "Stranger.Things.Season.01.2016"
        files.add(QuarkDriveEntry("tv","TV Shows",true,null,null,"media"))
        files.add(QuarkDriveEntry("season",season,true,null,null,if (area=="Media") "media" else "lib"))
        for (i in 1..8) files.add(QuarkDriveEntry("e$i",
             (if (i == 1) "[V3][x264 标清]" else "") +
                "Stranger.Things.S01E0$i.HD2160P.BluRay.AAC5.1.H264.CHS-ENG.星球放映室4K小组@一番.mp4",
            false,700L,null,"season"))
        val before = files.toList()
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ error("movie fallback") },onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "$area，进入资源库" }.performClick()
        fun folder() = panel.view.tree().find { it.contentDescription == "选择资源：$season" }
        await { folder() != null && !panel.isRunning() }
        folder()!!.performClick()
        for (action in if (area=="Media") listOf("整理","刮削","下架") else listOf("上架")) {
            panel.selectedActions().single { it.label == action }.run()
            await { "下一步" in labels() && !panel.isRunning() }
            assertTrue(button().isEnabled)
            assertTrue(labels().any { "已预选 8 项" in it })
            assertFalse("TMDB ID：17" in labels())
            assertFalse(contents().any { it is EditText })
            val top = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：66732" }.parent.parent as View
            assertTrue(top.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
            assertTrue(top.tree().single { it.contentDescription == "展开详情" }.performClick())
            assertTrue("TMDB ID：17" in labels())
            assertEquals(2,contents().count { it.contentDescription == "TMDB 海报：怪奇物语" &&
                it.layoutParams.width == activity.rexDp(84f).toInt() && it.layoutParams.height == activity.rexDp(126f).toInt() })
            assertEquals(2,labels().count { it == "片名：" })
            assertEquals(2,labels().count { it.startsWith("年份：2016") })
            assertEquals(2,labels().count { it.startsWith("匹配评分：") })
            assertTrue(labels().none { " · TMDB #" in it || it.startsWith("原名：") })
            assertTrue(top.tree().single { it.contentDescription == "收起详情" }.performClick())
            assertTrue(top.performClick())
            assertFalse(button().isEnabled)
            assertFalse("TMDB ID：17" in labels())
            val beforeSearch = searches.size
            val search = contents().filterIsInstance<EditText>().single()
            search.setText("Different series")
            contents().single { it.contentDescription == "搜索 TMDB" }.performClick()
            await { contents().any { it.contentDescription == "搜索 TMDB" && it.isEnabled } }
            assertTrue("TMDB ID：17" in labels())
            assertEquals(beforeSearch + 1,searches.size)
            assertTrue(searches.last().contains("Different+series"))
            assertFalse(searches.last().contains("year="))
            assertFalse(button().isEnabled)
            assertEquals(1,labels().count { it == "TMDB ID：66732" })
            val id = contents().filterIsInstance<TextView>().single { "TMDB ID：66732" in it.text }
            ((id.parent as View).parent as View).performClick()
            assertTrue(button().isEnabled)
            button().performClick()
            await { "确认$action" in labels() && !panel.isRunning() }
            if (action == "刮削") {
                assertFalse(button().isEnabled)
                assertTrue(labels().any { "请先整理" in it })
            } else {
                val episodeChoices = contents().filterIsInstance<android.widget.CheckBox>().filter {
                    it.contentDescription?.toString()?.let { desc ->
                        desc.startsWith("选择 ") && Regex("S01E0[1-8]").containsMatchIn(desc)
                    } == true
                }
                assertEquals(8,episodeChoices.size)
                assertTrue(episodeChoices.all { it.isChecked })
                assertTrue(episodeChoices.all { box ->
                    (box.parent as View).tag == "business_heading" &&
                        (box.parent.parent as View).tree().filterIsInstance<TextView>().single {
                            it.tag == "business_target_name"
                        }.text.toString() == box.contentDescription.toString().removePrefix("选择 ")
                })
                assertTrue(button().isEnabled)
                assertEquals(1,labels().count { "TMDB ID：66732" in it })
                if (action == "整理") {
                    fun lastEpisode() = episodeChoice("S01E08")
                    fun unselected() = contents().filterIsInstance<TextView>()
                        .count { it.tag == "business_action" && it.text.toString() == "未选择" }
                    val initialCount = unselected()
                    lastEpisode().performClick()
                    assertTrue(unselected() > initialCount)
                    lastEpisode().performClick()
                    assertEquals(initialCount,unselected())
                    lastEpisode().performClick()
                    fun sharedNfo() = contents().filterIsInstance<android.widget.CheckBox>().single {
                        it.contentDescription?.toString()?.endsWith("/tvshow.nfo") == true
                    }
                    backLevel()
                    backLevel()
                    assertTrue(sharedNfo().isShown && sharedNfo().isChecked)
                    sharedNfo().performClick()
                    backLevel()
                    contents().filterIsInstance<TextView>().single {
                        it.text.toString() == "怪奇物语" && it.isClickable
                    }.performClick()
                    contents().first { it.contentDescription == "Stranger Things，原名" && it.isClickable }.performClick()
                    await { "确认整理" in labels() && !panel.isRunning() }
                    assertFalse(lastEpisode().isChecked)
                    assertFalse(sharedNfo().isChecked)
                    assertTrue(unselected() > initialCount)
                    assertTrue(labels().any { "Stranger Things (2016) {tmdb-66732}" in it })
                    assertEquals(before,files)
                    assertTrue(writes.isEmpty())
                }
            }
            (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            if (area=="Media" && !panel.selectedActions().any { it.label == "整理" }) folder()!!.performClick()
        }
        panel.dispose()
        assertEquals(before,files)
        assertTrue(writes.isEmpty())
    }

    private var lost = false
    @Test fun mixedFoldersAndLooseVideosUseOneApprovalForEveryAction() = batchEntry(true)
    @Test fun movieBatchesUseOneApprovalForEveryAction() = batchEntry(false)


    @Test fun seriesFromSelectionThroughCompletion() = batchEntry(true,"series")
    @Test fun mixedSelectionLeavesUncheckedEpisodeAndMaterialsUntouched() = batchEntry(true,"partial")
    @Test fun mixedLooseFilesFromSelectionThroughCompletion() = batchEntry(true,"loose")
    @Test fun looseMovieTransfersFromSelectionThroughCompletion() = batchEntry(false,"loose")
    private fun batchEntry(mixed: Boolean, variant: String = "default") {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        seriesDrive()
        mockkObject(MetadataCapabilityHost)
        every { MetadataCapabilityHost.movieDetail(any(),any()) } answers {
            val id = firstArg<Int>()
            val label = if (id == movie.id) "Arrival" else "Second"
            TmdbMovieMetadata(id,label,label,"",2016,"",8.0,116,"",emptyList(),emptyList(),
                emptyList(),null,"https://fixture.invalid/front.jpg","https://fixture.invalid/back.jpg")
        }
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
        every { MetadataCapabilityHost.downloadImage(any()) } returns byteArrayOf(1,2,3)
        val roots = files.filterNot { it.fid == "film" } + QuarkDriveEntry("tv","TV Shows",true,null,null,"media")
        fun path(id: String): String {
            if (id == "0") return ""
            val row = files.single { it.fid == id }
            return path(requireNotNull(row.parentFid)) + "/" + row.name
        }
        // Standalone scrape is always in place. Flat movie organize has its
        // own tests for subtitle approval, stop, missing category and aliases.
        val actions = when {
            variant != "loose" -> listOf("整理","刮削","上架","下架")
            mixed -> listOf("整理","上架","下架")
            else -> listOf("上架","下架")
        }
        for (verb in actions) {
            files.clear()
            files.addAll(roots)
            writes.clear()
            val area = if (verb == "上架") "Library" else "Media"
            val root = if (area == "Library") "lib" else "media"
            val scrape = verb == "刮削"
            val series = "怪奇物语 (2016) {tmdb-66732}"
            val second = "Second (2016) {tmdb-66732}"
            fun dir(id: String, name: String, parent: String) {
                files.add(QuarkDriveEntry(id,name,true,null,null,parent))
            }
            fun file(id: String, name: String, parent: String) {
                files.add(QuarkDriveEntry(id,name,false,527L,null,parent))
            }
            val picks = mutableListOf<String>()
            if (scrape) {
                dir("first",folder,"movies")
                dir("next",second,"movies")
                picks.add("Movies")
                if (mixed) {
                    dir("show",series,"tv")
                    dir("season","Season 01","show")
                    picks.add("TV Shows")
                }
            } else {
                dir("incoming","US",root)
                picks.add("US")
                if (mixed) dir("season","Season 01","incoming")
                picks.add("$second.mkv")
            }
            file("film",finalName,if (scrape) "first" else "incoming")
            file("second","$second.mkv",if (scrape) "next" else root)
            file("untouched","untouched.txt",if (scrape) "first" else "incoming")
            file("unselected","Other.2012.mkv",root)
            if (mixed) for (n in 1..8) file("ep$n","$series S01E0$n.mp4","season")
            val seriesOnly = variant == "series"
            val partial = variant == "partial"
            if (seriesOnly) {
                files.removeAll { it.fid in setOf("film","second","first","next","untouched") }
                picks.removeAll { it == "Movies" || it == "$second.mkv" }
            }
            if (!scrape && variant == "loose") {
                picks.clear()
                for (ix in files.indices) if (files[ix].fid in setOf("film","second") || files[ix].fid.startsWith("ep")) {
                    files[ix] = files[ix].copy(parentFid=root)
                    picks.add(files[ix].name)
                }
            }
            val before = files.toList()
            if (mixed && variant == "default" && verb == "上架") {
                fun audit(): HierarchyPlan {
                    val scan = QuarkDualLibraryScanner.scanPaths(area,setOf("/Library"),emptySet(),null,null,
                        reader=reader,descend=setOf("/Library/US"))
                    val selection = listOf("incoming","season","ep1","ep1","film","second").map { key ->
                        scan.entries.single { it.fid == key }
                    }
                    val review = requireNotNull(provider.previewHierarchy(ctx,selection,WorkTransfer.Action.PUBLISH,
                        "fixture",null,null) { false })
                    assertEquals(10,review.rows.size)
                    return provider.hierarchyPlan(ctx,review,emptyMap(),"fixture",null,null) { false }
                }
                fun approve(plan: HierarchyPlan) = HierarchyApproval.freeze(plan,plan.items.map { it.key }.toSet(),
                    plan.items.flatMap { it.assets }.flatMap { it.paths }.toSet())
                fun run(a: HierarchyApproval, confirm: Boolean = true, stop: () -> Boolean = {false}) =
                    provider.executeHierarchy(ctx,a,confirm,null,null,stop,{})
                val old = approve(audit())
                assertTrue(run(old,false).stopped)
                hierarchyDispatcher.invalidate("extensions:org.rexmee.media-intelligence")
                assertTrue(runCatching { run(old) }.isFailure)
                val changed = approve(audit())
                dir("late",folder,"movies")
                file("conflict",finalName,"late")
                assertTrue(run(changed).stopped)
                val conflict = audit()
                assertNotNull(conflict.items.single { it.key == "film" }.reason)
                assertTrue(conflict.items.filter { it.key.startsWith("ep") }.all { it.reason == null })
                assertTrue(writes.isEmpty())
                files.removeAll { it.fid in setOf("late","conflict") }
                val a = approve(audit())
                val b = approve(audit())
                lost = true
                val outcome = run(a)
                assertTrue(outcome.stopped && outcome.uncertain)
                lost = false
                assertTrue(runCatching { run(a) }.isFailure)
                assertTrue(runCatching { run(b) }.isFailure)
                assertEquals(1,writes.size)
                files.clear()
                files.addAll(before)
                writes.clear()
                assertTrue(run(approve(audit())) { writes.isNotEmpty() }.stopped)
                assertEquals(1,writes.size)
                files.clear()
                files.addAll(before)
                writes.clear()
            }
            val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
                onParseFilename={ error("unexpected fallback") },onCheckConflicts=conflicts,mediaOrganizer=provider)
            activity.setContentView(panel.view)
            panel.view.tree().first { it.contentDescription == "$area，进入资源库" }.performClick()
            for (name in picks) {
                fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
                await { row() != null && !panel.isRunning() }
                row()!!.performClick()
            }
            val count = if (seriesOnly) 8 else if (mixed) 10 else 2
            panel.selectedActions().single { it.label == verb }.run()
            await { "确认$verb" in labels() && !panel.isRunning() }
            assertEquals(labels().toString(),count,labels().count { it == "正片文件" })
            assertTrue(labels().none { it == "操作明细" || it == "执行证据" })
            if (!mixed) {
                val sections = labels().filter { it in listOf("目录信息","正片文件","命名参数","刮削资料") }
                assertEquals(2,sections.count { it == "目录信息" })
                for ((i,field) in sections.withIndex()) if (field == "目录信息") {
                    val work = sections.drop(i+1).takeWhile { it != "目录信息" }
                    assertEquals("正片文件",work.first())
                    assertEquals(work.sortedBy { listOf("正片文件","命名参数","刮削资料").indexOf(it) },work)
                }
            }
            assertEquals(if (mixed && !seriesOnly) 2 else 1,labels().count { "TMDB ID：66732" in it })
            val all = contents().filterIsInstance<android.widget.CheckBox>().single { it.text == "全选" }
            all.performClick()
            assertFalse(button().isEnabled)
            assertTrue(contents().filterIsInstance<TextView>().any {
                "请选择无冲突的文件" in it.text && it.visibility == View.VISIBLE
            })
            all.performClick()
            assertTrue(labels().toString(),button().isEnabled)
            if (partial) {
                episodeChoice("S01E08").performClick()
                assertTrue(button().isEnabled)
            }
            assertEquals(before,files)
            assertTrue(writes.isEmpty())
            button().performClick()
            await { !panel.isRunning() && contents().any { it.tag == "organize_result_status" } }
            assertTrue(labels().toString(),labels().any { it.startsWith(verb + "完成") })
            val completed = contents().filter { it.tag == "organize_result_details" }
            val arrows = contents().filter { it.tag == "organize_result_toggle" }
            assertEquals(if (seriesOnly) 1 else if (mixed) 3 else 2,completed.size)
            assertEquals(completed.size,arrows.size)
            assertTrue(completed.all { it.visibility == View.GONE })
            assertTrue(contents().none { it is android.widget.CompoundButton })
            arrows.first().performClick()
            assertTrue(completed.first().isShown)
            assertTrue(completed.drop(1).all { it.visibility == View.GONE })
            assertEquals(if (partial) count-1 else count,labels().count { it == "正片文件" })
            val base = if (verb == "下架") "/Library" else "/Media/Movies"
            if (!seriesOnly) assertEquals("$base/$folder/$finalName",path("film"))
            if (!seriesOnly) assertEquals("$base/$second/$second.mkv",path("second"))
            if (mixed) for (n in 1..8) {
                if (partial && n == 8) {
                    assertTrue(before.single { it.fid=="ep8" } in files)
                    assertTrue("ep8" !in writes)
                    assertTrue(files.none { "S01E08" in it.name && it.fid != "ep8" })
                    continue
                }
                val showRoot = if (verb == "下架") "/Library" else "/Media/TV Shows"
                assertEquals("$showRoot/$series/Season 01/$series S01E0$n.mp4",path("ep$n"))
            }
            assertTrue(files.containsAll(before.filter { scrape || it.fid in setOf("untouched","unselected") }))
            assertEquals(0,contentAttempts.get())
            dialog().dismiss()
            panel.dispose()
        }
    }

    private fun seriesDrive() {
        val fixture = HierarchyTest()
        mockkObject(DiscoveryCatalog,DriveMutationHost,QuarkScrapeAssetUploader)
        every { DiscoveryCatalog.readRelative(any(),any()) } answers { fixture.stranger(firstArg()) }
        val mutation = mockk<DriveMutationSession>()
        every { DriveMutationHost.session(any()) } returns mutation
        every { mutation.observe(any(),any(),any(),any()) } just Runs
        fun wrote(id: String): String? {
            writes.add(id)
            if (lost) error("response lost")
            return null
        }
        every { mutation.create(any(),any(),any(),any()) } answers {
            val id = "new" + files.size
            files.add(QuarkDriveEntry(id,secondArg(),true,null,null,firstArg()))
            wrote(id)
        }
        every { mutation.rename(any(),any(),any(),any(),any()) } answers {
            val i = files.indexOfFirst { it.fid == firstArg<String>() }
            files[i] = files[i].copy(name=secondArg())
            wrote(files[i].fid)
        }
        every { mutation.move(any(),any(),any(),any()) } answers {
            val i = files.indexOfFirst { it.fid == firstArg<String>() }
            files[i] = files[i].copy(parentFid=secondArg())
            wrote(files[i].fid)
        }
        every { QuarkScrapeAssetUploader.uploadPlanned(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val step = arg<HierarchyStep>(4)
            val id = "asset" + files.size
            val length = arg<ByteArray>(5).size.toLong()
            files.add(QuarkDriveEntry(id,step.name,false,length,null,arg<ScannedCloudItem>(2).fid))
            QuarkMoveGate.active = true
            QuarkMoveGate.active = false
            wrote(id)
            ScrapeUploadResult(true,"ok",id,length)
        }
    }

    @Test fun reviewRestoresPositionAndScopesSeasonArtworkAndSiblingSelections() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeColors.forDark(false)
        val posters = MovieCandidatePosterRows(activity,HubWidgets(activity,palette))
        val plan = HierarchyTest().twoSeasonReview()
        val poster = plan.items.first { it.source.branch == 1 }.assets.single {
            it.level == "branch" && it.kind == "poster"
        }
        assertEquals(2,poster.paths.map { it.substringBeforeLast('/') }.distinct().size)
        var approval: HierarchyApproval? = null
        HierarchyReviewSheet(activity,palette,posters,null) { _,_,_ -> error("search") }
            .show(plan,{ approval = it },emptySet()) { _,_ -> error("replan") }
        try {
            val decor = dialog().window!!.decorView
            fun layout() {
                fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(activity.rexDp(n.toFloat()).toInt(),
                    View.MeasureSpec.EXACTLY)
                repeat(2) {
                    decor.measure(exact(320),exact(568))
                    decor.layout(0,0,decor.measuredWidth,decor.measuredHeight)
                    decor.viewTreeObserver.dispatchOnPreDraw()
                }
            }
            fun artwork() = contents().filter { it.isShown && it.tag=="business_asset_value" }
                .flatMap { it.contentDescription.toString().lines() }
            enterLevel()
            assertTrue(artwork().none { it in poster.paths })
            enterLevel("Season 01")
            assertTrue(artwork().containsAll(poster.paths))
            layout()
            val visible = visibleLabels()
            assertTrue(visible.indexOf("目录信息") < visible.indexOfFirst { "S01E01" in it })
            assertTrue(visible.indexOfFirst { "S01E02" in it } < visible.indexOf("刮削资料"))
            val scroll = contents().filterIsInstance<android.widget.ScrollView>().single {
                it.tree().any { child -> child.tag == "work_page_0" }
            }
            scroll.scrollTo(0,100)
            val position = scroll.scrollY
            assertTrue(position > 0)
            enterLevel("S01E01")
            layout()
            assertTrue(artwork().none { it in poster.paths })
            assertTrue(visibleLabels().filter { it in listOf("正片文件","配套文件","命名参数","刮削资料") }
                == listOf("正片文件","配套文件","命名参数","刮削资料"))
            allWorks().performClick()
            assertTrue(button().isEnabled)
            for (action in listOf(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.ACTION_UP))
                assertTrue(dialog().dispatchKeyEvent(android.view.KeyEvent(action,android.view.KeyEvent.KEYCODE_BACK)))
            layout()
            assertEquals(position,scroll.scrollY)
            assertTrue(allWorks().isActivated)
            allWorks().performClick()
            assertTrue(allWorks().isChecked)
            allWorks().performClick()
            backLevel()
            assertTrue(allWorks().isActivated)
            enterLevel("Season 02")
            assertTrue(allWorks().isChecked)
            button().performClick()
            assertEquals(listOf(2),requireNotNull(approval).items.map { it.source.branch })
        } finally {
            dialog().dismiss()
            posters.dispose()
        }
    }

    @Test fun continentalFromLibrarySelectionToVerifiedSubtitlePaths() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val provider = signedOrganizer(activity.applicationContext,"hierarchy")
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        seriesDrive()
        val fixture = HierarchyTest()
        every { DiscoveryCatalog.readRelative(any(),any()) } answers {
            fixture.stranger(firstArg()).replace("怪奇物语","大陆饭店").replace("Stranger Things","The Continental")
                .replace("2016-07-15","2023-09-22").replace("66732","72710")
                .replace(""",{"id":1002,"season_number":2}""","")
        }
        val roots = files.toList()
        val folderName = "大陆饭店"
        fun stem(n: Int) = "大陆饭店.The Continental-From the World of John Wick.EP0$n.1080P.中英特效字幕.亿万同人字幕组"
        fun path(fid: String): String {
            if (fid == "0") return ""
            val file = files.single { it.fid == fid }
            return path(requireNotNull(file.parentFid)) + "/" + file.name
        }
        for (single in listOf(true,false)) {
            files.clear()
            files.addAll(roots)
            writes.clear()
            files.add(QuarkDriveEntry("flat",folderName,true,null,null,"media"))
            for (n in listOf(3,1,2)) files.add(QuarkDriveEntry("ep$n",stem(n)+".mp4",false,900L,null,"flat"))
            for (n in listOf(2,3,1)) files.add(QuarkDriveEntry("sub$n",
                if (single) "乱码.eP0$n.SuP" else stem(n)+".sup",false,30L,null,"flat"))
            val before = files.toList()
            val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
                onParseFilename={ error("movie fallback") },onCheckConflicts=conflicts,mediaOrganizer=provider)
            activity.setContentView(panel.view)
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            fun pick(name: String): View {
                fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
                await { row() != null && !panel.isRunning() }
                return requireNotNull(row())
            }
            (pick(folderName).parent as View).performClick()
            val picked = if (single) listOf(2) else listOf(1,2,3)
            for (n in picked) pick(stem(n)+".mp4").performClick()
            panel.selectedActions().single { it.label == "整理" }.run()
            await { "下一步" in labels() && !panel.isRunning() }
            button().performClick()
            await { "确认整理" in labels() && !panel.isRunning() }
            assertEquals(1,visibleLabels().count { it == "TMDB ID：72710" })
            assertFalse("配套文件" in visibleLabels())
            assertTrue(allWorks().isChecked)
            expandWorkCards()
            assertTrue("目录信息" in visibleLabels() && "配套文件" !in visibleLabels())
            enterLevel("Season 01")
            assertFalse("正片文件" in visibleLabels())
            assertEquals(3-picked.size,visibleLabels().count { it == "选择归属 · 未选保留原位" })
            enterLevel("S01E02")
            fun source(n: Int) = before.single { it.fid == "sub$n" }.name
            fun box(n: Int) = contents().filterIsInstance<android.widget.CheckBox>().single {
                it.contentDescription == "选择配套文件 · " + source(n)
            }
            assertEquals(3,labels().count { it == "配套文件" })
            assertEquals(3-picked.size,labels().count { it == "选择归属 · 未选保留原位" })
            for (n in picked) assertTrue(box(n).isChecked)
            assertTrue(box(2).isShown)
            assertEquals(1,visibleLabels().count { it == "配套文件" })
            if (!single) assertFalse(box(1).isShown || box(3).isShown)
            box(2).performClick()
            assertFalse(box(2).isChecked)
            assertTrue(allWorks().isActivated && !allWorks().isChecked)
            repeat(3) {
                backLevel()
                assertTrue(allWorks().isActivated && !allWorks().isChecked)
            }
            val video = episodeChoice("S01E02")
            assertTrue(video.isChecked && !box(2).isChecked)
            allWorks().performClick()
            assertTrue(box(2).isChecked && allWorks().isChecked)
            allWorks().performClick()
            assertFalse(video.isChecked || allWorks().isChecked || allWorks().isActivated)
            if (!single) assertTrue(box(1).isChecked && box(3).isChecked)
            allWorks().performClick()
            assertTrue(video.isChecked && box(2).isChecked)
            if (!single) {
                val targets = contents().filter { it.tag == "business_target_name" }
                    .mapNotNull { it.contentDescription?.toString() }.filter { it.endsWith(".mp4") }
                fun videoPath(n: Int) = targets.single { "S01E0$n" in it }
                assignSubtitle(source(2),videoPath(1))
                assertFalse(box(2).isShown)
                assertFalse(button().isEnabled)
                episodeChoice("S01E01")
                assertTrue(box(1).isShown && box(2).isShown)
                assertEquals(3,labels().count { it == "配套文件" })
                assignSubtitle(source(2),videoPath(2))
                assertFalse(box(2).isShown)
                assertTrue(button().isEnabled)
                backLevel()
                allWorks().performClick()
                assertFalse(button().isEnabled)
                allWorks().performClick()
                assertTrue(button().isEnabled && box(1).isChecked && box(3).isChecked)
                backLevel()
                allWorks().performClick()
                assertFalse(button().isEnabled)
                allWorks().performClick()
                assertTrue(allWorks().isChecked)
            }
            assertTrue(box(2).isChecked)
            assertTrue(writes.isEmpty() && button().isEnabled)
            assertEquals(before,files)
            button().performClick()
            await { !panel.isRunning() && contents().any { it.tag == "organize_result_status" } }
            assertTrue(labels().toString(),labels().any { it.startsWith("整理完成") })
            contents().single { it.tag == "organize_result_toggle" }.performClick()
            enterLevel("Season 01")
            for (n in 1..3) {
                if (n !in picked) {
                    for (key in listOf("ep$n","sub$n")) assertEquals(before.single { it.fid == key },files.single { it.fid == key })
                    continue
                }
                val video = path("ep$n")
                assertTrue(video,video.startsWith("/Media/TV Shows/") && "/Season 01/" in video && "S01E0$n" in video)
                val subtitle = video.removeSuffix(".mp4") + ".sup"
                assertEquals(subtitle,path("sub$n"))
                enterLevel("S01E0$n")
                assertEquals(1,visibleLabels().count { it == "配套文件" })
                assertTrue(contents().single { it.tag == "business_target_name" && it.contentDescription == subtitle }.isShown)
                backLevel()
            }
            assertEquals(0,contentAttempts.get())
            dialog().dismiss()
            panel.dispose()
        }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    @Test fun hierarchyStrangerThingsRealSeasonFromFolderClickToVerifiedResult() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        seriesDrive()
        val initial = files.toList() + QuarkDriveEntry("tv","TV Shows",true,null,null,"media")
        val sourceFolders = listOf("Videos","TV shows","US","Stranger.Things","Stranger.Things.Season.01.2016")
        for (verb in listOf("整理","刮削","上架","下架")) {
            val area = if (verb == "上架") "Library" else "Media"
            files.clear()
            files.addAll(initial.filterNot { it.fid == "tv" && verb in listOf("整理","刮削") })
            val title = "怪奇物语 (2016) {tmdb-66732}"
            val folders = if (verb=="刮削") listOf("TV Shows",title,"Season 01") else sourceFolders
            writes.clear()
            var parent = if (area == "Library") "lib" else "media"
            for ((n,name) in folders.withIndex()) {
                files.add(QuarkDriveEntry("folder$n",name,true,null,null,parent))
                parent = "folder$n"
            }
            val show = "folder" + (folders.size - 2)
            for ((i,tail) in listOf("02.2017","03.2019","04.2022","05.2025").withIndex()) {
                val other = if (verb=="刮削") "Season 0${i+2}" else "Stranger.Things.Season.$tail"
                files.add(QuarkDriveEntry("other$i",other,true,null,null,show))
                files.add(QuarkDriveEntry("video$i","Stranger.Things.S0${i+2}E01.mp4",false,30L,null,"other$i"))
                files.add(QuarkDriveEntry("art$i","poster.jpg",false,22L,null,"other$i"))
            }
            for (n in 1..8) files.add(QuarkDriveEntry("ep$n",
                if (verb=="刮削") "$title S01E0$n - BluRay.2160p.H264.AAC5.1.mp4" else "Stranger.Things.S01E0$n.HD2160P.BluRay.AAC5.1.H264.CHS-ENG.星球放映室4K小组@一番.mp4",
                false,700L,null,parent))
            val extras = if (verb == "刮削") emptyList() else listOf(".sup",".audio.zh.mka")
            if (verb == "刮削") files.add(QuarkDriveEntry("epSub","乱码.SuP",false,15L,null,parent))
            val stem = files.single { it.fid == "ep1" }.name.substringBeforeLast('.')
            for ((n,suffix) in extras.withIndex())
                files.add(QuarkDriveEntry("epExtra$n",stem+suffix,false,18L,null,parent))
            val before = files.toList()
            val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
                onParseFilename={ error("movie fallback") },onCheckConflicts=conflicts,mediaOrganizer=provider)
            activity.setContentView(panel.view)
            panel.view.tree().first { it.contentDescription == "$area，进入资源库" }.performClick()
            for (folder in folders) {
                fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$folder" }
                await { row() != null && !panel.isRunning() }
                if (folder == folders.last()) row()!!.performClick() else (row()!!.parent as View).performClick()
            }
            panel.selectedActions().single { it.label == verb }.run()
            fun layoutHeading(back: Boolean, body: View? = null) {
                val active = dialog()
                val decor = active.window!!.decorView as ViewGroup
                fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(activity.rexDp(dp.toFloat()).toInt(),View.MeasureSpec.EXACTLY)
                repeat(3) {
                    decor.measure(exact(320),exact(568))
                    decor.layout(0,0,decor.measuredWidth,decor.measuredHeight)
                    decor.viewTreeObserver.dispatchOnPreDraw()
                }
                val heading = contents().filterIsInstance<FlowStatusCard>().single { it.isShown }
                heading.checkHeadingPixels(back)
                if (body != null) assertPanelEdges(decor,heading,body,(active as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE))
            }
            if (verb != "刮削") {
                await { "下一步" in labels() && !panel.isRunning() }
                // The first-ranked real candidate is preselected, not verified or executed.
                fun candidateCard(): View = contents().filterIsInstance<TextView>()
                    .single { "TMDB ID：66732" in it.text }.parent.parent as View
                assertTrue(button().isEnabled)
                assertTrue(labels().any { "已预选 8 项" in it && "已确认 0 项" in it })
                assertTrue(candidateCard().tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                layoutHeading(false,candidateCard())
                assertTrue(candidateCard().tree().any { it.contentDescription == "展开详情" })
                assertTrue(writes.isEmpty())
                assertEquals(before,files)
                // The entire work toggles off/on; confirmation remains explicit.
                assertTrue(candidateCard().performClick())
                assertFalse(button().isEnabled)
                assertFalse(candidateCard().tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                assertTrue(candidateCard().performClick())
                assertTrue(button().isEnabled)
                assertTrue(candidateCard().tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                assertTrue(writes.isEmpty())
                assertEquals(before,files)
                button().performClick()
            }
            await { "确认$verb" in labels() && !panel.isRunning() }
            assertEquals(1,labels().count { "TMDB ID：66732" in it })
            assertTrue(contents().none { it.tag == "organize_result_details" || it.tag == "organize_result_toggle" })
            val workCard = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：66732" }.parent.parent as View
            assertTrue(workCard.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
            layoutHeading(false,workCard)
            assertTrue(workCard.tree().single { it.contentDescription == "进入详情" }.performClick())
            assertFalse(workCard.isShown)
            assertEquals(1,visibleLabels().count { it=="目录信息" })
            assertTrue(visibleLabels().none { it == "正片文件" || it.contains("S01E01") })
            layoutHeading(true)
            enterLevel("Season 01")
            layoutHeading(true)
            assertEquals(1,visibleLabels().count { it=="目录信息" })
            assertTrue("正片文件" !in visibleLabels())
            if (verb == "刮削") assertEquals(1,visibleLabels().count { it == "乱码.SuP" })
            enterLevel("S01E01")
            assertEquals(1,visibleLabels().count { it == "正片文件" })
            layoutHeading(true,contents().single { it.isShown && it.tag == "business_heading" &&
                it.tree().filterIsInstance<TextView>().any { label -> label.text == "正片文件" } })
            assertFalse("目录信息" in visibleLabels())
            assertEquals(2,labels().count { it == "目录信息" })
            assertEquals(8,labels().count { it == "正片文件" })
            assertTrue(labels().any { "已选 8 项" in it && "跳过 0 项" in it })
            assertTrue(writes.isEmpty() && button().isEnabled)
            val target = (if (verb=="下架") "/Library" else "/Media/TV Shows") + "/$title/Season 01"
            assertTrue(labels().toString(),labels().any { target in it })
            if (verb != "刮削") {
                assertTrue(contents().filterIsInstance<android.widget.CheckBox>().single {
                    it.contentDescription == "选择配套文件 · $stem.sup"
                }.isChecked)
                assignSubtitle("$stem.sup","$target/$title S01E01 - BluRay.2160p.H264.AAC5.1.mp4")
            }
            fun verifyExtras(label: String) {
                if (verb == "刮削") {
                    assertEquals(1,labels().count { it == "乱码.SuP" })
                    assertEquals(before.single { it.fid == "epSub" },files.single { it.fid == "epSub" })
                    return
                }
                assertEquals(extras.size,labels().count { it == "配套文件" })
                for (suffix in extras) {
                    val name = "$title S01E01 - BluRay.2160p.H264.AAC5.1$suffix"
                    val field = contents().filterIsInstance<TextView>().single {
                        it.tag == "business_target_name" && it.text.toString() == name
                    }
                    assertEquals("$target/$name",field.contentDescription.toString())
                    assertTrue((field.parent as View).tree().filterIsInstance<TextView>().any { it.text == label })
                    assertTrue(labels().contains(stem+suffix))
                    assertFalse(contents().filterIsInstance<TextView>().any { it.tag == "business_asset_value" && suffix in it.text })
                }
            }
            verifyExtras("目标名称")
            assertEquals(before,files)
            button().performClick()
            await { !panel.isRunning() && contents().any { it.tag == "organize_result_status" } }
            assertTrue(labels().toString(),labels().any { it.startsWith(verb + "完成") })
            assertEquals(View.GONE,contents().single { it.tag == "organize_result_details" }.visibility)
            layoutHeading(false)
            contents().single { it.tag == "organize_result_toggle" }.performClick()
            assertTrue(contents().single { it.tag == "organize_result_details" }.isShown)
            assertTrue("正片文件" !in visibleLabels())
            layoutHeading(true)
            enterLevel("Season 01")
            layoutHeading(true)
            assertEquals(1,visibleLabels().count { it == "目录信息" })
            assertTrue(contents().none { it is android.widget.CompoundButton })
            enterLevel("S01E01")
            layoutHeading(true)
            assertEquals(1,visibleLabels().count { it == "正片文件" })
            assertEquals(extras.size,visibleLabels().count { it == "配套文件" })
            assertEquals(2,labels().count { it == "目录信息" })
            assertEquals(8,labels().count { it == "正片文件" })
            verifyExtras("最终名称")
            assertFalse(labels().contains("资料"))
            assertTrue(writes.isNotEmpty())
            assertTrue(files.containsAll(before.filterNot { it.fid.startsWith("ep") || (verb != "刮削" && it.fid == parent) }))
            if (verb != "刮削") {
                val season = files.single { it.fid == parent }
                assertEquals("Season 01",season.name)
                assertTrue(files.filter { it.fid.startsWith("ep") }.all { it.parentFid == parent })
                assertTrue(writes.contains(parent))
            }
            assertEquals(1,files.count { it.name == "TV Shows" && it.parentFid == "media" })
            assertEquals(0,contentAttempts.get())
            fun path(id: String): String {
                if (id=="0") return ""
                val entry = files.single { it.fid == id }
                return path(requireNotNull(entry.parentFid)) + "/" + entry.name
            }
            for (n in 1..8) {
                val fid = "ep$n"
                if (verb=="刮削") assertEquals(before.single { it.fid==fid },files.single { it.fid==fid })
                else {
                    val prefix = when (verb) {
                        "上架" -> "/Media/TV Shows"
                        "下架" -> "/Library"
                        else -> "/Media/TV Shows"
                    }
                    assertEquals("$prefix/$title/Season 01/$title S01E0$n - BluRay.2160p.H264.AAC5.1.mp4",path(fid))
                }
            }
            if (verb!="下架") {
                assertEquals(target.substringBeforeLast('/') + "/tvshow.nfo",path(files.single { it.name=="tvshow.nfo" }.fid))
                assertEquals("$target/season.nfo",path(files.single { it.name=="season.nfo" }.fid))
                assertEquals(1,files.count { it.name=="tvshow.nfo" })
                assertEquals(1,files.count { it.name=="season.nfo" })
                assertEquals(8,files.count { "S01E" in it.name && it.name.endsWith(".nfo") })
            }
            dialog().dismiss()
            panel.dispose()
        }
    }

    @Test fun signedHierarchyFourActionsFromSelectionThroughRealSessionAndReadback() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        val provider = signedOrganizer(ctx,"hierarchy")
        seriesDrive()
        val initial = files.toList() + QuarkDriveEntry("tv","TV Shows",true,null,null,"media")
        for (action in WorkTransfer.Action.entries) {
            val publishing = action == WorkTransfer.Action.PUBLISH
            val area = if (publishing) "Library" else "Media"
            val root = if (publishing) "lib" else "media"
            val scrape = action == WorkTransfer.Action.SCRAPE
            val title = "怪奇物语 (2016) {tmdb-66732}"
            val other = "怪奇物语 (2016) {tmdb-88}"
            fun seed() {
                files.clear()
                files.addAll(initial)
                if (scrape) {
                    files.add(QuarkDriveEntry("show",title,true,null,null,"tv"))
                    files.add(QuarkDriveEntry("season","Season 01",true,null,null,"show"))
                    for (i in 1..2) files.add(QuarkDriveEntry("e$i","$title S01E0$i.mp4",false,42L,null,"season"))
                    files.add(QuarkDriveEntry("other",other,true,null,null,"tv"))
                    files.add(QuarkDriveEntry("otherSeason","Season 02",true,null,null,"other"))
                    files.add(QuarkDriveEntry("second","$other S02E01.mp4",false,46L,null,"otherSeason"))
                } else {
                    files.add(QuarkDriveEntry("show","Stranger.Things",true,null,null,root))
                    files.add(QuarkDriveEntry("season","Stranger.Things.Season.01.2016",true,null,null,"show"))
                    for (i in 1..2) files.add(QuarkDriveEntry("e$i","Stranger.Things.S01E0$i.mp4",false,42L,null,"season"))
                    files.add(QuarkDriveEntry("second","Other {tmdb-88} S02E01.mp4",false,46L,null,root))
                }
                files.add(QuarkDriveEntry("extra","notes.txt",false,12L,null,"season"))
                writes.clear()
            }
            fun plan(vararg ids: String): HierarchyPlan {
                val listing = QuarkDualLibraryScanner.scanPaths(area,setOf("/$area"),emptySet(),null,null,
                    reader=reader,descend=if (scrape) setOf("/$area/TV Shows") else setOf("/$area/" + files.single { it.fid == "show" }.name))
                val selection = ids.map { id -> listing.entries.single { it.fid == id } }
                val review = if (action == WorkTransfer.Action.ORGANIZE)
                    provider.previewOrganize(ctx,{listing},selection,"fixture",{false},{},{ error("movie fallback") }).hierarchy
                else provider.previewHierarchy(ctx,selection,action,"fixture",null,null) { false }
                val decisions = requireNotNull(review).rows.filter { it.id == null }.associate {
                    it.source.file.fid to it.options.single().id
                }
                return provider.hierarchyPlan(ctx,review,decisions,"fixture",null,null) { false }
            }
            fun freeze(p: HierarchyPlan) = HierarchyApproval.freeze(p,p.items.map { it.key }.toSet(),
                p.items.flatMap { it.assets }.filter { it.replace == null }.flatMap { it.paths }.toSet())
            fun execute(a: HierarchyApproval, confirmed: Boolean = true, stop: () -> Boolean = {false}) =
                provider.executeHierarchy(ctx,a,confirmed,null,null,stop,{})
            if (action == WorkTransfer.Action.PUBLISH || action == WorkTransfer.Action.RETURN) {
                seed()
                files.removeAll { it.fid in setOf("extra","e2") }
                for ((id,label) in listOf("show" to title,"season" to "Season 01")) {
                    val i = files.indexOfFirst { it.fid == id }
                    files[i] = files[i].copy(name=label)
                }
                val completeSeason = freeze(plan("season"))
                assertTrue(completeSeason.steps.any { it.sourceId == "season" && it.kind == WorkTransfer.Kind.TRANSFER })
                assertTrue(completeSeason.steps.none { it.sourceId == "show" })
                val episode = freeze(plan("e1"))
                assertTrue(episode.steps.none { it.sourceId in setOf("show","season") })
                assertTrue(episode.steps.any { it.sourceId == "e1" })
                assertTrue(freeze(plan("show")).steps.any { it.sourceId == "show" })
                assertTrue(writes.isEmpty())
            }
            for (ids in listOf(arrayOf("e1"),arrayOf("season"),arrayOf("show"),arrayOf("show","second"))) {
                seed()
                val before = files.toList()
                val a = freeze(plan(*ids))
                assertEquals(if (ids.size == 2) 3 else if (ids.single() == "e1") 1 else 2,a.items.size)
                assertTrue(execute(a,false).stopped)
                assertTrue(execute(a,true) { true }.stopped)
                assertTrue(writes.isEmpty())
                assertEquals(before,files)
                val outcome = execute(a)
                assertFalse("$action ${ids.toList()} ${outcome.message}",outcome.stopped)
                assertEquals(a.items.size,outcome.finished)
                assertEquals(a.steps.size,writes.size)
                assertTrue(before.single { it.fid=="extra" } in files)
                if (ids.first() == "e1") assertTrue(before.single { it.fid=="e2" } in files)
                fun path(fid: String): String {
                    if (fid=="0") return ""
                    val f = files.single { it.fid == fid }
                    return path(requireNotNull(f.parentFid)) + "/" + f.name
                }
                for (item in a.items) {
                    assertEquals(item.target,path(item.key))
                    when (action) {
                        WorkTransfer.Action.SCRAPE -> assertEquals(item.source.file.path,item.target)
                        WorkTransfer.Action.RETURN -> assertTrue(item.target.startsWith("/Library/"))
                        WorkTransfer.Action.PUBLISH -> assertTrue(item.target.startsWith("/Media/TV Shows/"))
                        else -> assertTrue(item.target.startsWith("/Media/TV Shows/"))
                    }
                }
                assertTrue(runCatching { execute(a) }.isFailure)
                assertEquals(a.steps.size,writes.size)
            }
            seed()
            val a = freeze(plan("season"))
            hierarchyDispatcher.invalidate("drives:quark")
            assertTrue(runCatching { execute(a) }.isFailure)
            assertTrue(writes.isEmpty())
            val fresh = freeze(plan("season"))
            val changed = files.indexOfFirst { it.fid == "e1" }
            files[changed] = files[changed].copy(fid="different")
            assertTrue(execute(fresh).stopped)
            assertTrue(writes.isEmpty())
            seed()
            files.add(QuarkDriveEntry("duplicate",if (scrape) "$title S01E01.mkv" else "Stranger.Things.S01E01.mkv",false,10L,null,"season"))
            val conflict = plan("season")
            assertEquals(2,conflict.items.count { it.reason != null })
            assertTrue(runCatching { freeze(conflict) }.isFailure)
            assertTrue(writes.isEmpty())
            seed()
            val partial = execute(freeze(plan("show"))) { writes.isNotEmpty() }
            assertTrue(partial.stopped && writes.size == 1)
            seed()
            lost = true
            val result = execute(freeze(plan("show")))
            assertTrue(result.stopped && result.uncertain && writes.size == 1)
            lost = false
        }
        assertEquals(0,contentAttempts.get())
    }

    @Test fun hierarchyAllActionsRejectMissingDisabledAndPreviousContractWithoutMovieDispatch() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        files.add(QuarkDriveEntry("in","Stranger.Things.S01E01.mp4",false,12L,null,"lib"))
        files.add(QuarkDriveEntry("out","Stranger.Things.S01E01.mp4",false,12L,null,"media"))
        val before = files.toList()
        for (mode in listOf("absent","disabled","hierarchyPriorBatch","hierarchyPriorMO","hierarchyPrior","hierarchyMissing","hierarchyDisabled")) {
            val provider = signedOrganizer(ctx,mode)
            for (action in WorkTransfer.Action.entries) {
                val library = action == WorkTransfer.Action.PUBLISH
                val area = if (library) "Library" else "Media"
                val scan = QuarkDualLibraryScanner.scanPaths(area,setOf("/$area"),emptySet(),null,null,reader=reader)
                val selected = listOf(scan.entries.single { it.fid == if (library) "in" else "out" })
                var movie = false
                val result = runCatching {
                    if (action == WorkTransfer.Action.ORGANIZE)
                        provider.previewOrganize(ctx,{scan},selected,"fixture",{false},{},{ movie = true; null }).hierarchy
                    else provider.previewHierarchy(ctx,selected,action,"fixture",null,null) { false }
                }
                if (mode.startsWith("hierarchy") && mode !in setOf("hierarchyPriorBatch","hierarchyPriorMO")) {
                    val review = requireNotNull(result.getOrThrow())
                    assertTrue(review.rows.isEmpty() && review.skipped.single().contains("官方目录"))
                } else assertTrue(result.exceptionOrNull()?.message?.contains("Media Organizer") == true)
                assertFalse(movie)
                assertEquals(before,files)
                assertTrue(writes.isEmpty())
                assertEquals(0,contentAttempts.get())
            }
        }
    }

    @Test fun signedHierarchyFromMediaSelectionCancelAndScopedFolders() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val fixture = HierarchyTest()
        val provider = signedOrganizer(ctx,"hierarchy")
        val name = "Test {tmdb-1396} S01E01.mkv"
        files.add(QuarkDriveEntry("member",name,false,900L,null,"media"))
        files.add(QuarkDriveEntry("show","Test (2008) {tmdb-1396}",true,null,null,"media"))
        files.add(QuarkDriveEntry("branch","Season 01",true,null,null,"show"))
        files.add(QuarkDriveEntry("next","Season 02",true,null,null,"show"))
        files.add(QuarkDriveEntry("range","S01E02-E03.mkv",false,300L,null,"branch"))
        files.add(QuarkDriveEntry("missing","S01E04.mkv",false,300L,null,"branch"))
        files.add(QuarkDriveEntry("later","第3集.mkv",false,400L,null,"next"))
        files.add(QuarkDriveEntry("other","Other {tmdb-42} S00E01.mkv",false,400L,null,"media"))
        val before = files.toList()
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        mockkObject(DiscoveryCatalog)
        every { DiscoveryCatalog.readRelative(any(),any()) } answers { fixture.read(firstArg()) }
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ throw AssertionError("wrong provider") },onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        fun row() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
        await { row() != null && !panel.isRunning() }
        row()!!.performClick()
        panel.selectedActions().single { it.label == "整理" }.run()
        await { labels().any { "确认整理" in it } }
        assertTrue(labels().any { "S01E01" in it })
        assertTrue(button().isEnabled)
        (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        panel.dispose()

        fun plan(vararg ids: String): HierarchyPlan {
            val area = QuarkDualLibraryScanner.scanPaths("Media",setOf("/Media"),emptySet(),null,null,
                reader=reader,descend=setOf("/Media/Test (2008) {tmdb-1396}"))
            val picked = ids.map { id -> area.entries.single { it.fid == id } }
            val preview = provider.previewOrganize(ctx,{area},picked,"fixture",{false},{},{ error("movie fallback") })
            assertEquals(0,preview.inspected)
            return provider.hierarchyPlan(ctx,requireNotNull(preview.hierarchy),emptyMap(),"fixture",null,null) { false }
        }
        assertEquals(listOf("S01E02-E03"),plan("branch").items.map { it.name.index })
        val all = plan("show")
        assertEquals(listOf("S01E02-E03","S02E03"),all.items.map { it.name.index })
        assertEquals(1,all.skipped.size)
        val batch = plan("show","other")
        assertEquals(2,batch.items.map { it.name.work }.distinct().size)
        val approval = HierarchyApproval.freeze(batch,batch.items.map { it.key }.toSet(),emptySet())
        assertTrue(provider.executeHierarchy(ctx,approval,false,null,null,{false},{}).stopped)
        assertEquals(before,files.toList())
        assertEquals(0,contentAttempts.get())
        assertTrue(writes.isEmpty())
    }

    @Test fun organizePreviewAbsentDoesNotFallback() = unavailableOrganizePreview("absent")
    @Test fun organizePreviewDisabledDoesNotFallback() = unavailableOrganizePreview("disabled")
    @Test fun organizePreviewOldDoesNotFallback() = unavailableOrganizePreview("old")
    @Test fun organizePreviewWithoutWorkPlanDoesNotFallback() = unavailableOrganizePreview("workOld")
    @Test fun organizePreviewWithoutBusinessRulesDoesNotFallback() = unavailableOrganizePreview("businessOld")
    @Test fun organizePreviewWithoutDirectoryRulesDoesNotFallback() = unavailableOrganizePreview("directoryOld")

    private fun unavailableOrganizePreview(mode: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val organizer = signedOrganizer(activity.applicationContext,mode)
        files.add(QuarkDriveEntry("candidate","Arrival.mkv",false,1234L,null,"media"))
        mockkObject(MetadataCapabilityHost)
        val before = files.toList()
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ throw AssertionError("Unavailable organizer must not call filename rules") },
            onCheckConflicts=conflicts,mediaOrganizer=organizer)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        fun row() = panel.view.tree().find { it.contentDescription == "选择资源：Arrival.mkv" }
        await { row() != null && !panel.isRunning() }
        row()!!.performClick()
        val beforeReads = reads.toList()
        panel.selectedActions().single { it.label == "整理" }.run()
        await { "预览失败" in labels() }
        assertTrue(labels().any { "Media Organizer" in it })
        if (mode in setOf("old","workOld","businessOld","directoryOld"))
            assertTrue(labels().any { "1.16.0" in it })
        assertFalse("下一步" in labels())
        assertEquals(beforeReads,reads.toList())
        assertEquals(before,files.toList())
        verify(exactly=0) { MetadataCapabilityHost.searchMovie(any(),any()) }
        verify(exactly=0) { MetadataCapabilityHost.movieDetail(any(),any()) }
        assertTrue(writes.isEmpty())
        assertEquals(0,contentAttempts.get())
        panel.dispose()
    }

    @Test fun publishUnknownIdUsesSignedRecognitionAndKeepsTarget() = transferRecognitionEntry(true,"first")
    @Test fun publishUnknownIdExecutesSingleReviewedPlan() = transferRecognitionEntry(true,"publishExecute")
    @Test fun selectedFileCollapsedReviewCancelDoesNotWrite() = transferRecognitionEntry(true,"publishCancel")
    @Test fun publishKnownIdExecutesSingleReviewedPlan() = transferRecognitionEntry(true,"publishKnownExecute")
    @Test fun publishCompanionsAndSelectedArtworkUseReviewedPlan() = transferRecognitionEntry(true,"publishCompanions")
    @Test fun publishDestinationChangesAfterReviewRequireNewReview() = transferRecognitionEntry(true,"publishChanged")
    @Test fun returnUnknownIdUsesSignedRecognitionAndKeepsTarget() = transferRecognitionEntry(false,"first")
    @Test fun publishAmbiguousManualSearchRequiresChoice() = transferRecognitionEntry(true,"ambiguous")
    @Test fun publishNoMatchDoesNotAdvance() = transferRecognitionEntry(true,"noMatch")
    @Test fun publishUnknownIdOldPluginDoesNotFallback() = transferRecognitionEntry(true,"transferOld")
    @Test fun returnUnknownIdOldPluginDoesNotFallback() = transferRecognitionEntry(false,"transferOld")
    @Test fun publishUnknownIdWithoutDirectoryRulesDoesNotFallback() = transferRecognitionEntry(true,"directoryOld")
    @Test fun returnUnknownIdWithoutDirectoryRulesDoesNotFallback() = transferRecognitionEntry(false,"directoryOld")
    @Test fun publishUnknownIdMissingPluginStops() = transferRecognitionEntry(true,"absent")
    @Test fun returnUnknownIdDisabledPluginStops() = transferRecognitionEntry(false,"disabled")
    @Test fun publishReReviewCallbackUsesSameSignedRecognition() = transferRecognitionEntry(true,"reReview")
    @Test fun publishReReviewCallbackRejectsOldRecipe() = transferRecognitionEntry(true,"transferOldReReview")
    @Test fun knownIdDoesNotNeedNewRecognitionRecipe() = transferRecognitionEntry(true,"known")
    @Test fun returnKnownIdDoesNotNeedNewRecognitionRecipe() = transferRecognitionEntry(false,"known")
    @Test fun returnAmbiguousManualSearchRequiresChoice() = transferRecognitionEntry(false,"ambiguous")
    @Test fun returnMediaSameNameDoesNotBlockAndExecutesReviewedLibraryPlan() = transferRecognitionEntry(false,"returnExecute")
    @Test fun returnDeselectedCompanionStaysInMedia() = transferRecognitionEntry(false,"returnCompanions")
    @Test fun returnRealLibraryCollisionBlocksConfirmation() = transferRecognitionEntry(false,"returnConflict")
    @Test fun returnTargetChangesAfterReviewRequireNewReviewWithoutWrite() = transferRecognitionEntry(false,"returnChanged")

    /** Selected action -> WorkSession -> recognition -> candidate dialog/target review.
     * The obsolete publication outcome's re-review callback directly invokes previewMovies;
     * exercise that exact callback target with an already selected source too.
     */
    @Test fun selectedFolderReusesUnnormalizedDedicatedFidAndAttachments() = transferRecognitionEntry(true,"folderReuse")
    @Test fun selectedFolderListsNestedVideosAndRetainsUnselectedItems() = transferRecognitionEntry(true,"folderMixed")
    @Test fun selectedFolderOnlySuppliesMissingNfo() = transferRecognitionEntry(true,"folderMissing")
    @Test fun selectedFolderCanonicalOnlyMovesFolder() = transferRecognitionEntry(true,"folderCanonical")
    @Test fun selectedFolderMultipleWorksRequireExplicitChoice() = transferRecognitionEntry(true,"folderMulti")
    @Test fun singlePublicationRecalculatesTitleWithoutWriting() = transferRecognitionEntry(true,"renameTitle")
    @Test fun selectedFolderVersionsUseOneWorkAndKeepBothFids() = transferRecognitionEntry(true,"folderVersions")
    @Test fun selectedFolderNoVideoStopsBeforeReview() = transferRecognitionEntry(true,"folderEmpty")
    @Test fun selectedFolderEpisodeDoesNotEnterMovieFlow() = transferRecognitionEntry(true,"folderEpisodes")
    @Test fun selectedFolderIncompleteListingStops() = transferRecognitionEntry(true,"folderIncomplete")
    @Test fun nestedFolderPublishesOnlyConcreteWork() = transferRecognitionEntry(true,"folderNested")
    @Test fun nestedMultipleWorksRequireExplicitChoice() = transferRecognitionEntry(true,"folderNestedMulti")
    @Test fun nestedIncompleteListingStops() = transferRecognitionEntry(true,"folderNestedIncomplete")
    @Test fun nestedFolderSourceChangeBlocksWrite() = transferRecognitionEntry(true,"folderNestedChanged")
    @Test fun nestedFolderOldPluginDoesNotFallback() = transferRecognitionEntry(true,"folderNestedOld")
    @Test fun selectedFolderConflictDisablesConfirmation() = transferRecognitionEntry(true,"folderConflict")
    @Test fun selectedFolderCancelDoesNotWrite() = transferRecognitionEntry(true,"folderCancel")
    @Test fun selectedFolderLateSourceChangeDoesNotWrite() = transferRecognitionEntry(true,"folderSourceChanged")
    @Test fun selectedFolderLateTargetChangeDoesNotWrite() = transferRecognitionEntry(true,"folderTargetChanged")

    private fun transferRecognitionEntry(publishing: Boolean, mode: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        // Keep FIDs independent of the display names, as required by the drive listing contract.
        fun assetId(name: String) = "sidecar-" + name.replace(Regex("[^A-Za-z0-9_-]"),"_")
        val area = if (publishing) "Library" else "Media"
        val dedicatedReturn = mode in setOf("returnExecute","returnCompanions","returnConflict","returnChanged")
        val folderEntry = mode.startsWith("folder")
        val nestedEntry = mode.startsWith("folderNested")
        val wrapperName = "US"
        val dedicatedPublish = folderEntry || mode in setOf("publishExecute","publishCancel","publishCompanions","publishChanged")
        val foldReview = mode in setOf("publishExecute","publishCancel","publishChanged","folderReuse","folderCancel","folderTargetChanged")
        val dedicated = dedicatedReturn || dedicatedPublish
        val directoryName = if (mode == "folderCanonical") folder else if (folderEntry) "raw-download" else "Arrival.2016"
        val root = if (dedicated) "sourceWork" else if (publishing) "lib" else "media"
        val known = mode in setOf("known","publishKnownExecute")
        val name = if (known || mode == "folderCanonical") finalName else if (mode == "folderEpisodes")
            "Arrival.S01E01.mkv" else "Arrival.2016.mkv"
        val file = ScannedCloudItem(area,"film",root,
            if (nestedEntry) "/$area/$wrapperName/$directoryName/$name"
            else if (dedicated) "/$area/$directoryName/$name" else "/$area/$name",name,false,source.size)
        files.removeAll { it.fid == "film" }
        files.add(QuarkDriveEntry(file.fid,name,false,file.size,null,root))
        if (dedicatedReturn) {
            files.add(QuarkDriveEntry(root,"Arrival.2016",true,null,null,"media"))
            for (asset in listOf("poster.jpg","fanart.jpg","movie.nfo","Arrival.2016.zh.srt"))
                files.add(QuarkDriveEntry(assetId(asset),asset,false,42L,null,root))
            // A same-name film under the *organize* target is unrelated to this return.
            files.add(QuarkDriveEntry("otherWork",folder,true,null,null,"movies"))
            files.add(QuarkDriveEntry("unrelated",finalName,false,99L,null,"otherWork"))
            if (mode == "returnConflict") {
                files.add(QuarkDriveEntry("occupied",folder,true,null,null,"lib"))
                files.add(QuarkDriveEntry("occupiedFilm",finalName,false,99L,null,"occupied"))
            }
        }
        if (dedicatedPublish) {
            if (nestedEntry) files.add(QuarkDriveEntry("wrapper",wrapperName,true,null,null,"lib"))
            files.add(QuarkDriveEntry(root,directoryName,true,null,null,if (nestedEntry) "wrapper" else "lib"))
            val subtitle = if (mode == "folderCanonical") "$folder.zh.srt" else "Arrival.2016.zh.srt"
            for (asset in listOf("poster.jpg","fanart.jpg","movie.nfo",subtitle).filterNot {
                mode == "publishCompanions" && it == "poster.jpg" || mode == "folderMissing" && it == "movie.nfo" })
                files.add(QuarkDriveEntry(assetId(asset),asset,false,42L,null,root))
        }
        if (mode == "folderEmpty") files.removeAll { it.fid == "film" }
        if (mode == "folderMixed") {
            files.add(QuarkDriveEntry("junk","unrelated.txt",false,9,null,root))
            files.add(QuarkDriveEntry("nested","nested",true,null,null,root))
            files.add(QuarkDriveEntry("nestedFilm","NotSelected.mkv",false,9,null,"nested"))
        }
        if (mode == "folderNestedMulti") {
            files.add(QuarkDriveEntry("otherNested","Other",true,null,null,"wrapper"))
            files.add(QuarkDriveEntry("otherNestedFilm","Other.2000 {tmdb-12}.mkv",false,321L,null,"otherNested"))
        }
        if (mode == "folderMulti") files.add(QuarkDriveEntry("otherFilm","Other.2000 {tmdb-12}.mkv",false,321L,null,root))
        if (mode == "folderVersions") files.add(QuarkDriveEntry("version","Arrival.2016.2160p.mkv",false,321L,null,root))
        if (mode == "folderConflict") files.add(QuarkDriveEntry("occupied",folder,true,null,null,"movies"))
        val canWrite = mode in setOf("returnExecute","returnCompanions","publishExecute","publishCompanions","publishKnownExecute",
            "folderReuse","folderMixed","folderMissing","folderCanonical","folderVersions","folderNested","folderNestedMulti")
        val confirmedReturn = java.util.concurrent.atomic.AtomicBoolean(false)
        val checkedTargets = java.util.concurrent.CopyOnWriteArrayList<String>()
        if (!publishing) {
            mockkObject(OrganizeConflictRules)
            every { OrganizeConflictRules.evaluate(any(),any(),any()) } answers {
                val targets = secondArg<List<OrganizeConflictTarget>>()
                val inventory = thirdArg<ScannedArea>()
                assertEquals("Library",inventory.name)
                assertTrue(targets.all { it.path.startsWith("/Library/") })
                checkedTargets.addAll(targets.map { it.path })
                callOriginal()
            }
        }
        val returnConflicts: PublicationConflicts = { targets, inventory ->
            if (!publishing) {
                check(inventory.name == "Library")
                check(targets.all { it.path.startsWith("/Library/") })
                checkedTargets.addAll(targets.map { it.path })
            }
            conflicts(targets,inventory)
        }
        val before = files.toList()
        val scopedReader: (String,Int,String?,String?) -> QuarkDrivePage = { id,page,cookie,agent ->
            val result = reader(id,page,cookie,agent)
            if (mode in setOf("folderIncomplete","folderNestedIncomplete") && id == root) result.copy(total = result.entries.size + 1)
            else result
        }
        val grouped = mode in setOf("folderMixed","folderMulti","folderNestedMulti","folderVersions")
        val organizer = signedOrganizer(ctx,when (mode) {
            "folderMixed","folderMulti","folderNestedMulti","folderVersions" -> "hierarchy"
            "transferOldReReview" -> "transferOld"
            "folderNestedOld" -> "folderOld"
            "absent","disabled","transferOld","directoryOld" -> mode
            else -> "current"
        },scopedReader)
        mockkObject(LibraryResourcePolicy,MetadataCapabilityHost,QuarkDriveBrowser,QuarkFileMove,
            QuarkMovieOrganizer,QuarkScrapeAssetUploader,MediaScrapeNaming)
        every { LibraryResourcePolicy.rules(any()) } returns rules
        every { QuarkDriveBrowser.listFolder(any(),any(),any(),any()) } answers {
            reader(firstArg(),secondArg(),thirdArg(),arg(3))
        }
        every { QuarkFileMove.moveAndWait(any(),any(),any(),any()) } answers {
            check(canWrite && confirmedReturn.get()) { "Preview must not move" }
            val fid = firstArg<String>()
            val target = secondArg<String>()
            writes.add("move:$fid:$target")
            val index = files.indexOfFirst { it.fid == fid }
            files[index] = files[index].copy(parentFid = target)
            ""
        }
        every { QuarkMovieOrganizer.createOne(any(),any(),any(),any()) } answers {
            check(canWrite && confirmedReturn.get()) { "Preview must not create" }
            val parent = firstArg<String>()
            val newName = secondArg<String>()
            writes.add("create:$parent:$newName")
            files.add(QuarkDriveEntry("createdWork",newName,true,null,null,parent))
        }
        every { QuarkMovieOrganizer.renameOne(any(),any(),any(),any()) } answers {
            check(canWrite && confirmedReturn.get()) { "Preview must not rename" }
            val fid = firstArg<String>()
            val newName = secondArg<String>()
            writes.add("rename:$fid:$newName")
            val index = files.indexOfFirst { it.fid == fid }
            files[index] = files[index].copy(name = newName)
        }
        every { QuarkScrapeAssetUploader.uploadApproved(any(),any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            check(publishing && canWrite && confirmedReturn.get()) { "Preview must not upload" }
            val name = arg<String>(3)
            val data = arg<ByteArray>(4)
            writes.add("upload:$name")
            files.add(QuarkDriveEntry("new-$name",name,false,data.size.toLong(),null,arg<ScannedCloudItem>(2).fid))
            ScrapeUploadResult(true,"verified",files.last().fid,files.last().sizeBytes)
        }
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        val queries = java.util.concurrent.CopyOnWriteArrayList<MovieIdentity>()
        val other = movie.copy(id=12,year="1999")
        every { MetadataCapabilityHost.searchMovie(any(),any()) } answers {
            queries.add(firstArg())
            when (mode) {
                "noMatch" -> emptyList()
                "ambiguous" -> listOf(other,movie,movie,movie.copy(id=0),movie.copy(id=1,mediaType="tv"))
                else -> listOf(movie,movie)
            }
        }
        val rename = mode == "renameTitle" || mode == "folderVersions"
        val translated = "降临 (2016) {tmdb-329865}"
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns if (rename)
            listOf(MovieTitleChoice("original","Arrival","原名"),MovieTitleChoice("zh-CN","降临","简体中文"),
                MovieTitleChoice("fr-FR","...","法语"))
            else emptyList()
        if (rename) every { MediaScrapeNaming.propose(name,"降临",2016,movie.id) } returns
            ScrapeReadyMovieName(translated,"$translated.mkv",null,movie.id,name,packageHash="fixture")
        fun changeTitle(label: String) {
            val link = contents().filterIsInstance<TextView>().single { PageTextRoles.isBareBlueAction(it) && it.isClickable }
            assertTrue(link.performClick())
            await { "简体中文" in labels() }
            contents().single { it.contentDescription == label && it.isClickable }.performClick()
        }
        val chosenPoster = TmdbArtworkChoice("/approved-poster.png","en",500,750,1,8.0)
        every { MetadataCapabilityHost.movieImages(any(),any()) } returns
            TmdbArtworkGallery(listOf(chosenPoster),emptyList())
        every { MetadataCapabilityHost.downloadImage(any()) } returns byteArrayOf(1,2,3)
        every { MetadataCapabilityHost.movieDetail(any(),any()) } returns TmdbMovieMetadata(
            movie.id,"Arrival","Arrival","",2016,"",8.0,116,"",
            emptyList(),emptyList(),emptyList(),null,"https://fixture.invalid/front.jpg",
            "https://fixture.invalid/back.jpg")
        every { MediaScrapeNaming.propose(name,"Arrival",2016,movie.id) } returns
            ScrapeReadyMovieName(folder,finalName,null,movie.id,name,packageHash="fixture",
                reviewParameters = if (foldReview) listOf(MovieNamingReviewParameter("resolution","1080p")) else emptyList())
        if (mode == "folderVersions") every { MediaScrapeNaming.propose("Arrival.2016.2160p.mkv","Arrival",2016,movie.id) } returns
            ScrapeReadyMovieName(folder,"$folder-2160p.mkv",null,movie.id,"Arrival.2016.2160p.mkv",packageHash="fixture")
        every { MediaScrapeNaming.requireCurrent(any()) } just Runs
        if (grouped) {
            seriesDrive()
            every { MetadataCapabilityHost.movieDetail(12,any()) } returns TmdbMovieMetadata(
                12,"Other","Other","",2000,"",8.0,95,"",emptyList(),emptyList(),emptyList(),
                null,"https://fixture.invalid/front.jpg","https://fixture.invalid/back.jpg")
        }
        if (!grouped && mode !in setOf("absent","disabled","transferOld","directoryOld","transferOldReReview","folderNestedOld")) {
            bindQueueMutationFixture(false)
            every { QuarkScrapeAssetUploader.uploadPlanned(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
                check(publishing && canWrite && confirmedReturn.get()) { "Preview must not upload" }
                val folder = arg<ScannedCloudItem>(2)
                val approval = arg<HierarchyApproval>(3)
                val step = arg<HierarchyStep>(4)
                val data = arg<ByteArray>(5)
                assertTrue(approval.steps.any { it === step })
                assertEquals(folder.path,step.parent)
                assertTrue(step.reviewedTarget in requireNotNull(step.asset).paths)
                writes.add("upload:${step.name}")
                val id = "new-${writes.size}"
                files.add(QuarkDriveEntry(id,step.name,false,data.size.toLong(),null,folder.fid))
                QuarkMoveGate.active = true
                QuarkMoveGate.active = false
                ScrapeUploadResult(true,"verified",id,data.size.toLong())
            }
        }
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=scopedReader,
            onParseFilename={ filename ->
                FilenameAnalysis("org.rexmee.media-intelligence","fixture",ExtensionMediaEngine.PARSE,
                    filename,if (filename.startsWith("Other")) "Other" else "Arrival",
                    if (filename.startsWith("Other")) 2000 else 2016,"mkv","",emptyList(),emptyList())
            },onCheckConflicts=returnConflicts,mediaOrganizer=organizer)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "$area，进入资源库" }.performClick()
        if (dedicated && !folderEntry) {
            fun folderRow() = panel.view.tree().find { it.contentDescription == "选择资源：$directoryName" }
            await { folderRow() != null && !panel.isRunning() }
            (folderRow()!!.parent as View).performClick()
        }
        fun row() = panel.view.tree().find { it.contentDescription == "选择资源：" + (if (nestedEntry) wrapperName else if (folderEntry) directoryName else name) }
        await { row() != null && !panel.isRunning() }
        row()!!.performClick()
        val beforeActionReads = reads.toList()
        panel.selectedActions().single { it.label == (if (publishing) "上架" else "下架") }.run()
        val next = "下一步"
        val confirmation = if (publishing) "确认上架" else "确认下架"
        val reviewTitleText = if (publishing) "上架审核" else "下架审核"
        if (mode in setOf("folderEmpty","folderEpisodes","folderIncomplete","folderNestedIncomplete","folderNestedOld")) {
            if (mode == "folderNestedOld") {
                await { "暂时无法上架" in labels() }
                assertTrue(labels().any { it.contains("1.7.0") && it.contains("1.16.0") })
                assertEquals(beforeActionReads,reads.toList())
            } else if (mode == "folderEpisodes") {
                await { "下一步" in labels() || "上架预览失败" in labels() }
                assertTrue(queries.isEmpty())
                if ("下一步" in labels()) assertFalse(button().isEnabled)
            } else await { "上架预览失败" in labels() }
            assertFalse(confirmation in labels())
            assertTrue(writes.isEmpty())
            assertEquals(before,files.toList())
            assertEquals(0,contentAttempts.get())
            panel.dispose()
            return
        }
        if (grouped) {
            await { "下一步" in labels() && !panel.isRunning() }
            if (mode == "folderMixed") {
                assertTrue("nested" in reads)
                assertTrue(labels().none { "NotSelected.mkv" in it })
                assertEquals(2,contents().count { it.contentDescription == "展开详情" })
                assertTrue(contents().none { it is EditText })
                val nested = contents().filterIsInstance<TextView>().filter { it.text == "TMDB ID：329865" }.last()
                (nested.parent.parent as View).performClick()
                assertEquals("NotSelected",contents().filterIsInstance<EditText>().single().text.toString())
                assertTrue(labels().none { it == "排除此作品" })
            }
            val ids = contents().filterIsInstance<TextView>().filter { "TMDB ID：329865" in it.text }
            assertEquals(if (mode == "folderMixed") 2 else 1,ids.size)
            val evidence = labels().first { it.startsWith("匹配评分：") }
            if (mode == "folderVersions") {
                // One identity decision, two independently selectable files.
                assertEquals(listOf(MovieIdentity("Arrival",2016)),queries.toList())
            }
            fun toggleArrival() {
                val id = contents().filterIsInstance<TextView>().first { it.text == "TMDB ID：329865" }
                (id.parent.parent as View).performClick()
            }
            if (!button().isEnabled) toggleArrival()
            assertTrue(button().isEnabled)
            if (mode == "folderVersions") {
                assertTrue("精确匹配" in evidence)
                toggleArrival()
                assertFalse(button().isEnabled)
                toggleArrival()
                assertTrue(button().isEnabled)
                changeTitle("降临，简体中文")
            }
            button().performClick()
            await { "确认上架" in labels() && !panel.isRunning() }
            if (mode == "folderVersions") {
                assertTrue(evidence in labels())
                assertEquals(2,labels().count { it=="正片文件" })
                val workCard = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：329865" }.parent.parent as View
                val fold = workCard.tree().single { it.contentDescription == "进入详情" }
                assertTrue(fold.performClick())
                val versions = contents().filterIsInstance<android.widget.CheckBox>().filter {
                    it.contentDescription?.toString()?.startsWith("选择 ") == true && it.isShown
                }
                assertEquals(2,versions.size)
                assertTrue(versions[0].isChecked && versions[1].isChecked)
                versions[0].performClick()
                assertFalse(versions[0].isChecked); assertTrue(versions[1].isChecked)
                assertTrue(allWorks().isActivated)
                backLevel()
                assertTrue(workCard.tree().filterIsInstance<android.widget.CheckBox>().single().isActivated)
                fold.performClick()
                backLevel()
                assertFalse(versions[0].isChecked); assertTrue(versions[1].isChecked)
                workCard.performClick()
                assertTrue(versions.none { it.isChecked }); assertFalse(button().isEnabled)
                workCard.performClick()
                assertTrue(versions.all { it.isChecked })
                assertTrue(button().isEnabled)
                assertTrue(labels().toString(),"/Media/Movies/$translated" in labels())
                assertTrue(writes.isEmpty())
                changeTitle("Arrival，原名")
                await { "/Media/Movies/$folder" in labels() && !panel.isRunning() }
                assertTrue(evidence in labels())
                assertFalse("/Media/Movies/$translated" in labels())
                enterLevel("TMDB ID：329865")
                assertFalse(visibleLabels().any { it.startsWith("Season ") })
                assignSubtitle("Arrival.2016.zh.srt","/Media/Movies/$folder/$finalName")
            }
            if (mode == "folderMulti" || mode == "folderNestedMulti") {
                enterLevel("Other")
                contents().filterIsInstance<android.widget.CheckBox>().single {
                    it.isShown && it.contentDescription?.toString()?.startsWith("选择 Other") == true
                }.performClick()
            }
            assertTrue(labels().toString(),button().isEnabled)
            assertTrue(writes.isEmpty())
            assertEquals(before,files)
            if (mode == "folderMulti") {
                dialog().cancel()
                assertTrue(writes.isEmpty())
            } else {
                button().performClick()
                await { !panel.isRunning() && contents().any { it.tag == "organize_result_status" } }
                val target = files.single { it.parentFid == "movies" && it.name == folder }
                assertEquals(target.fid,files.single { it.fid == "film" }.parentFid)
                assertEquals(finalName,files.single { it.fid == "film" }.name)
                if (mode == "folderVersions") {
                    val version = files.single { it.fid == "version" }
                    assertEquals(target.fid,version.parentFid)
                    assertEquals("$folder - 2160p.mkv",version.name)
                }
                assertEquals(target.fid,files.single { it.fid == assetId("Arrival.2016.zh.srt") }.parentFid)
                for (asset in listOf("poster.jpg","fanart.jpg","movie.nfo"))
                    assertEquals(target.fid,files.single { it.fid == assetId(asset) }.parentFid)
                assertTrue(files.containsAll(before.filter { it.fid in setOf("nested","nestedFilm","junk",
                    "wrapper","otherNested","otherNestedFilm") }))
            }
            panel.dispose()
            return
        }
        if (mode == "folderCanonical") {
            await { reviewTitleText in labels() }
            val reviewTitle = contents().filterIsInstance<TextView>().single { it.tag == "flow_status_title" }
            val reviewSummary = contents().filterIsInstance<TextView>().single { it.tag == "flow_status_summary" }
            assertSame(reviewTitle.parent,allWorks().parent)
            assertSame(reviewTitle.parent.parent,reviewSummary.parent)
            assertTrue(reviewSummary.text.toString().contains("已选 1 项") && reviewSummary.text.toString().contains("1 步"))
            assertTrue(writes.isEmpty())
            confirmedReturn.set(true)
            button().performClick()
            await { "上架完成" in labels() }
            assertEquals(listOf("move:$root:movies"),writes)
            assertEquals(root,files.single { it.fid == "film" }.parentFid)
            assertEquals("movies",files.single { it.fid == root }.parentFid)
            assertEquals(0,contentAttempts.get())
            panel.dispose()
            return
        }
        if (mode in setOf("absent","disabled","transferOld","transferOldReReview","directoryOld")) {
            await { "预览失败" in labels() || "上架预览失败" in labels() || "下架预览失败" in labels() || "流程已停止" in labels() || "暂时无法上架" in labels() }
            if (mode == "transferOldReReview") {
                val previous = dialog()
                previous.dismiss()
                // Existing "重新审核" callback target, without going through reviewFolder.
                panel.javaClass.declaredMethods.single { it.name == "dispatchSelection" }.apply {
                    isAccessible = true
                }.invoke(panel,listOf(file),WorkTransfer.Action.PUBLISH)
                await { dialog() !== previous && ("预览失败" in labels() || "上架预览失败" in labels()) }
            }
            assertTrue(labels().any { "Media Organizer" in it || "插件" in it })
            assertFalse(next in labels())
            assertTrue(queries.isEmpty())
        } else {
            await { next in labels() || confirmation in labels() }
            if (known) {
                assertTrue(queries.isEmpty())
                if (publishing) verify(exactly=1) { MetadataCapabilityHost.movieDetail(movie.id,any()) }
            } else {
                assertEquals(listOf(MovieIdentity("Arrival",2016)),queries.toList())
                if (mode == "reReview") {
                    val previous = dialog()
                    previous.cancel()
                    panel.javaClass.declaredMethods.single { it.name == "dispatchSelection" }.apply {
                        isAccessible = true
                    }.invoke(panel,listOf(file),WorkTransfer.Action.PUBLISH)
                    await { dialog() !== previous && next in labels() }
                    assertEquals(listOf(MovieIdentity("Arrival",2016),MovieIdentity("Arrival",2016)),queries.toList())
                }
                if (mode == "noMatch") {
                    assertTrue(labels().any { it.startsWith("无匹配候选") })
                    button().performClick()
                    assertTrue(next in labels())
                    assertFalse(confirmation in labels())
                } else if (mode == "ambiguous") {
                    await { button().isEnabled }
                    assertTrue(labels().any { "已预选 1 项" in it })
                    assertTrue("TMDB ID：12" !in labels())
                    val top = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：329865" }
                    assertTrue((top.parent.parent as View).performClick())
                    assertFalse(button().isEnabled)
                    button().performClick()
                    assertFalse(confirmation in labels())
                    contents().filterIsInstance<EditText>().single().setText("Arrival alternate")
                    contents().first { it.contentDescription == "搜索 TMDB" }.performClick()
                    await { queries.size == 2 && contents().any {
                        it.contentDescription == "搜索 TMDB" && it.isEnabled } }
                    assertEquals(MovieIdentity("Arrival alternate",0),queries.last())
                    assertTrue(labels().any { "请选择 TMDB 作品" in it })
                    assertEquals(1,labels().count { it == "TMDB ID：${movie.id}" })
                    assertTrue(labels().any { it.startsWith("年份：2016") })
                    assertFalse(labels().any { "TMDB ID：0" in it || "TMDB ID：1" == it })
                    val candidate = contents().filterIsInstance<TextView>().single {
                        it.text.toString() == "TMDB ID：${movie.id}" }
                    ((candidate.parent as View).parent as View).performClick()
                }
            }
            if (mode == "renameTitle") {
                await { button().isEnabled }
                val evidence = labels().single { it.startsWith("匹配评分：") }
                assertTrue("精确匹配" in evidence)
                fun toggle() {
                    val id = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：329865" }
                    (id.parent.parent as View).performClick()
                }
                toggle()
                assertFalse(button().isEnabled)
                toggle()
                await { button().isEnabled }
                changeTitle("降临，简体中文")
                button().performClick()
                await { confirmation in labels() && !panel.isRunning() }
                assertTrue(evidence in labels())
                assertTrue(labels().toString(),"/Media/Movies/$translated" in labels())
                assertEquals(1,labels().count { it == "TMDB ID：329865" })
                changeTitle("...，法语")
                assertFalse(button().isEnabled)
                assertTrue(labels().any { "不适合用作文件夹名称" in it })
                assertTrue(writes.isEmpty())
                changeTitle("降临，简体中文")
                await { confirmation in labels() && button().isEnabled && !panel.isRunning() }
                changeTitle("Arrival，原名")
                await { "/Media/Movies/$folder" in labels() && !panel.isRunning() }
                assertTrue(evidence in labels())
                assertFalse("/Media/Movies/$translated" in labels())
                dialog().cancel()
                assertTrue(writes.isEmpty())
                assertEquals(before,files)
                assertEquals(0,contentAttempts.get())
                panel.dispose()
                return
            }
            if (mode != "noMatch") {
                if (next in labels()) {
                    assertTrue(button().isEnabled)
                    button().performClick()
                }
                await { confirmation in labels() }
                if (mode == "returnCompanions") {
                    expandWorkCards()
                    val subtitle = contents().filterIsInstance<android.widget.CheckBox>().single {
                        it.contentDescription?.toString() == "选择配套文件 · Arrival.2016.zh.srt"
                    }
                    assertTrue(subtitle.isChecked)
                    subtitle.isChecked = false
                }
                assertTrue(writes.isEmpty())
                if (publishing) {
                    if (mode == "folderConflict") {
                        assertFalse(button().isEnabled)
                        assertTrue(labels().any { "冲突" in it || "相同作品 ID" in it || "已有文件编号重叠" in it || "目标目录已存在" in it })
                        assertTrue(writes.isEmpty())
                        panel.dispose()
                        return
                    }
                    assertTrue(labels().any { "/Media/Movies/$folder" in it })
                    assertTrue(button().isEnabled)
                    val reviewedText = if (foldReview) assertPublicationGroups(directoryName, name) else null
                    if (foldReview) {
                        // Refresh must preserve the same frozen object groups.
                        openArtwork()
                        await { "完成" in labels() }
                        contents().filterIsInstance<TextView>().single { it.text == "完成" }.performClick()
                        await { button().isEnabled }
                        assertEquals(reviewedText, assertPublicationGroups(directoryName, name))
                        assertTrue(writes.isEmpty())
                        assertEquals(before,files.toList())
                    }
                    if (mode == "folderMissing") {
                        expandWorkCards()
                        val nfo = contents().filterIsInstance<TextView>().single {
                            it.isShown && it.tag == "business_asset_value" && it.text.toString() == "movie.nfo" }
                        val row = nfo.parent as InformationColumns
                        assertTrue(row.tree().filterIsInstance<TextView>().any { it.tag == "business_action" && it.text == "生成" })
                        assertTrue(writes.isEmpty())
                    }
                    if (mode in setOf("folderSourceChanged","folderNestedChanged")) {
                        files.add(QuarkDriveEntry("changed","late.txt",false,1L,null,root))
                        button().performClick()
                        await { "上架未完成" in labels() || "上架结果未核实" in labels() || "流程已停止" in labels() || "操作未全部完成" in labels() }
                        assertTrue(writes.isEmpty())
                        files.removeAll { it.fid == "changed" }
                    } else if (mode == "publishChanged" || mode == "folderTargetChanged") {
                        files.add(QuarkDriveEntry("lateTarget",folder,true,null,null,"movies"))
                        button().performClick()
                        await { "${if (publishing) "上架" else "下架"}未完成" in labels() || "发现冲突" in labels() || "流程已停止" in labels() }
                        assertTrue(labels().any { "重新审核" in it })
                        assertTrue(writes.isEmpty())
                        files.removeAll { it.fid == "lateTarget" }
                        // Follow the real failure dialog's re-review action, not reflection.
                        assertTrue(contents().filterIsInstance<TextView>().single { it.text == "重新审核" }.performClick())
                        await { next in labels() }
                        assertTrue(button().performClick())
                        await { confirmation in labels() && button().isEnabled }
                        assertEquals(reviewedText, assertPublicationGroups(directoryName, name))
                        assertTrue(writes.isEmpty())
                    } else if (canWrite) {
                        val reviewDialog = dialog()
                        if (mode == "publishCompanions") {
                            val subtitle = contents().filterIsInstance<android.widget.CheckBox>().single {
                                it.contentDescription?.toString() == "选择配套文件 · Arrival.2016.zh.srt" }
                            assertTrue(subtitle.isChecked)
                            subtitle.isChecked = false
                            await { button().isEnabled }
                            openArtwork()
                            await { labels().contains("点图片看大图，点此行选择") }
                            val choice = contents().filterIsInstance<TextView>().first {
                                it.text.toString() == "点图片看大图，点此行选择" }
                            ((choice.parent as View).parent as View).performClick()
                            contents().filterIsInstance<TextView>().single { it.text == "完成" }.performClick()
                            await { button().isEnabled && labels().any { "poster.png" in it } }
                            // New artwork selection refreezes the same work in a new
                            // review dialog, without any write or lost selection.
                            assertNotSame(reviewDialog,dialog())
                            assertTrue(writes.isEmpty())
                            assertEquals(1,labels().count { it == "TMDB ID：329865" })
                        }
                        assertTrue(writes.isEmpty())
                        confirmedReturn.set(true)
                        button().performClick()
                        await { "上架完成" in labels() || "操作未全部完成" in labels() || reviewTitleText in labels() }
                        assertTrue("上架完成" in labels())
                        assertFalse(reviewTitleText in labels())
                        assertTrue(labels().any { "/Media/Movies/$folder" in it })
                        val actualFolder = files.single { it.parentFid == "movies" && it.name == folder }
                        if (reviewedText != null) {
                            val headings = contents().filter { it.tag == "business_heading" }
                            fun resultAction(label: String) = headings.single { row ->
                                row.tree().filterIsInstance<TextView>().any { it.text == label }
                            }.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }.text.toString()
                            assertEquals("重命名 · 整夹移动",resultAction("目录信息"))
                            assertEquals("重命名",resultAction("正片文件"))
                            assertEquals("重命名",resultAction("配套文件"))
                            val sub = contents().filterIsInstance<TextView>().single {
                                it.tag == "business_target_name" && it.text.toString() == "$folder.zh.srt"
                            }
                            assertTrue((sub.parent as View).tree().filterIsInstance<TextView>().any { it.text == "最终名称" })
                            assertTrue(sub.performLongClick())
                            val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            assertEquals("/Media/Movies/$folder/$folder.zh.srt",clipboard.primaryClip!!.getItemAt(0).text.toString())
                            assertFalse(labels().any { it.startsWith("已核实 · 重命名") })
                            // Compare the visible reviewed operation lines with all actual fake-drive
                            // writes, in order, and the complete final inventory with the plan.
                            val expectedOperations = writes.map { write ->
                                val parts = write.split(":",limit=3)
                                when (parts[0]) {
                                    "rename" -> "改名 " + before.single { it.fid == parts[1] }.name + " → " + parts[2]
                                    "move" -> {
                                        assertEquals(root,parts[1])
                                        assertEquals("movies",parts[2])
                                        "整夹移动 $folder"
                                    }
                                    else -> error("Unexpected dedicated-folder write: $write")
                                }
                            }
                            val lines = reviewedText.lines().filter { it.isNotBlank() }
                            val displayed = lines.filter { it.startsWith("改名 ") || it.startsWith("整夹移动 ") }
                            assertEquals(expectedOperations.toSet(),displayed.toSet())
                            assertEquals(expectedOperations.size,displayed.size)
                            assertTrue(expectedOperations.last().startsWith("整夹移动 "))
                            assertEquals(files.filter { it.parentFid == actualFolder.fid }.map { "最终文件：" + it.name }.toSet(),
                                lines.filter { it.startsWith("最终文件：") }.toSet())
                            assertEquals(1 + expectedOperations.size + files.count { it.parentFid == actualFolder.fid },lines.size)
                        }
                        assertEquals(finalName,files.single { it.fid == "film" }.name)
                        assertEquals(actualFolder.fid,files.single { it.fid == "film" }.parentFid)
                        if (folderEntry) {
                            assertEquals(root,actualFolder.fid)
                            for (asset in listOf("poster.jpg","fanart.jpg","Arrival.2016.zh.srt")) {
                                assertEquals(actualFolder.fid,files.single { it.fid == assetId(asset) }.parentFid)
                            }
                            if (mode == "folderMissing") assertEquals(listOf("upload:movie.nfo"),writes.filter { it.startsWith("upload:") })
                            else {
                                assertEquals(actualFolder.fid,files.single { it.fid == assetId("movie.nfo") }.parentFid)
                                assertFalse(writes.any { it.startsWith("upload:") })
                            }
                            assertFalse(writes.any { it.startsWith("create:") })
                            if (nestedEntry) {
                                assertEquals("lib",files.single { it.fid == "wrapper" }.parentFid)
                                assertFalse(writes.any { it.startsWith("rename:wrapper:") || it.startsWith("move:wrapper:") })
                            }
                            assertEquals(0,contentAttempts.get())
                            panel.dispose()
                            return
                        }
                        assertEquals(setOf(finalName,"fanart.jpg","movie.nfo",
                            if (mode == "publishCompanions") "poster.png" else "poster.jpg") +
                            if (mode == "publishExecute") setOf("$folder.zh.srt") else emptySet(),
                            files.filter { it.parentFid == actualFolder.fid }.map { it.name }.toSet())
                        if (mode == "publishCompanions") {
                            assertEquals(root,files.single { it.fid == assetId("Arrival.2016.zh.srt") }.parentFid)
                            verify(exactly=1) { MetadataCapabilityHost.downloadImage(chosenPoster.originalUrl) }
                            assertFalse(writes.contains("upload:movie.nfo"))
                            assertFalse(writes.contains("upload:fanart.jpg"))
                        }
                        assertEquals(0,contentAttempts.get())
                        panel.dispose()
                        return
                    }
                } else {
                    assertTrue("下架审核" in labels())
                    assertFalse("整理与刮削审核" in labels())
                    assertFalse(labels().any { "/Media/Movies/$folder" in it })
                    if (mode == "returnConflict") {
                        assertFalse(button().isEnabled)
                        assertTrue(labels().any { "目标已有相同作品 ID" in it || "同名冲突" in it || "已有文件编号重叠" in it })
                    } else {
                        assertTrue(labels().any { it == "/Library/$folder" })
                        assertTrue(button().isEnabled)
                        assertTrue(checkedTargets.contains("/Library/$folder/$finalName"))
                        assertFalse(reads.contains("otherWork"))
                        if (mode == "returnChanged") {
                            files.add(QuarkDriveEntry("lateTarget",folder,true,null,null,"lib"))
                            button().performClick()
                            await { "${if (publishing) "上架" else "下架"}未完成" in labels() || "发现冲突" in labels() || "流程已停止" in labels() }
                            assertTrue(labels().any { "重新审核" in it })
                            assertTrue(writes.isEmpty())
                            files.removeAll { it.fid == "lateTarget" }
                        } else if (canWrite) {
                            confirmedReturn.set(true)
                            button().performClick()
                            await { "下架完成" in labels() }
                            assertTrue(labels().any { "/Library/$folder" in it })
                            val actualFolder = files.single { it.parentFid == "lib" && it.name == folder }
                            assertEquals(finalName,files.single { it.fid == "film" }.name)
                            assertEquals(actualFolder.fid,files.single { it.fid == "film" }.parentFid)
                            for (asset in listOf("poster.jpg","fanart.jpg","movie.nfo"))
                                assertEquals(actualFolder.fid,files.single { it.fid == assetId(asset) }.parentFid)
                            val subtitle = files.single { it.fid == assetId("Arrival.2016.zh.srt") }
                            assertEquals(if (mode == "returnCompanions") root else actualFolder.fid,subtitle.parentFid)
                            assertEquals("otherWork",files.single { it.fid == "unrelated" }.parentFid)
                            assertTrue(writes.isNotEmpty())
                            assertEquals(0,contentAttempts.get())
                            panel.dispose()
                            return
                        }
                    }
                }
            }
            if (foldReview && confirmation in labels())
                assertTrue((dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick())
            else dialog().cancel()
        }
        assertEquals(before,files.toList())
        assertTrue(writes.isEmpty())
        assertEquals(0,contentAttempts.get())
        panel.dispose()
    }

    /** Inspect the real, rendered shared object groups, compare their data/actions
     * with the eventual fake-drive writes, and ensure all duplicate blocks are gone. */
    private fun assertPublicationGroups(originalFolder: String, originalName: String): String {
        expandWorkCards()
        val shown = contents().filterIsInstance<TextView>().filter { it.isShown }
        fun value(tag: String) = shown.single { it.tag == tag }
        val target = value("business_target_path")
        val original = value("business_original_path")
        val names = shown.filter { it.tag == "business_target_name" }
        val originals = shown.filter { it.tag == "business_original_name" }
        assertEquals(2,names.size)
        assertEquals(2,originals.size)
        val (name,sub) = names
        val (oldName,oldSub) = originals
        assertEquals("Arrival.2016.zh.srt",oldSub.text.toString())
        assertEquals("$folder.zh.srt",sub.text.toString())
        assertEquals("/Media/Movies/$folder/$folder.zh.srt",sub.contentDescription.toString())
        assertTrue(oldSub.contentDescription.toString().endsWith("/$originalFolder/Arrival.2016.zh.srt"))
        assertEquals("/Media/Movies/$folder",target.text.toString())
        assertTrue(original.text.toString().endsWith("/$originalFolder"))
        assertEquals(finalName,name.text.toString())
        assertEquals(originalName,oldName.text.toString())
        assertEquals("/Media/Movies/$folder/$finalName",name.contentDescription.toString())
        assertTrue(name.performLongClick())
        val clipboard = name.context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        assertEquals(name.contentDescription.toString(),clipboard.primaryClip!!.getItemAt(0).text.toString())
        val headings = contents().filter { it.tag == "business_heading" && it.isShown }
        // This fixture's "Arrival.2016.mkv" has no source/resolution/codec
        // tokens. The signed parser must not fabricate the old mocked 1080p.
        assertEquals(listOf("目录信息","正片文件","配套文件","刮削资料"),headings.map {
            it.tree().filterIsInstance<TextView>().first().text.toString()
        })
        fun action(index: Int) = headings[index].tree().filterIsInstance<TextView>().single {
            it.tag == "business_action"
        }.text.toString()
        assertEquals("重命名 · 整夹移动",action(0))
        assertEquals("重命名",action(1))
        assertEquals("重命名",action(2))
        assertTrue(shown.indexOf(sub) < shown.indexOf(oldSub))
        assertEquals(1,shown.count { it.text.toString() == sub.text.toString() })
        assertFalse(shown.any { it.tag == "business_asset_value" && ".srt" in it.text })
        assertTrue(shown.indexOf(target) < shown.indexOf(original))
        assertTrue(shown.indexOf(name) < shown.indexOf(oldName))
        assertEquals(1,shown.count { it.text.toString() == finalName })
        assertEquals(1,shown.count { it.text.toString() == target.text.toString() })
        assertFalse(shown.any { it.text.toString() in listOf("完整上架路径","原文件名与原路径","查看执行计划","上架资料","最终文件") })
        assertTrue(shown.map { it.text.toString() }.containsAll(listOf(
            "目标路径","原始路径","目标名称","原始名称","确认上架","取消")))
        assertFalse("1080p" in shown.map { it.text.toString() })
        assertTrue(button().isEnabled)
        assertTrue(writes.isEmpty())
        // Reconstruct actual rename identities from all displayed object groups,
        // including companions. The UI is grouped by object, while the frozen
        // plan executes the dedicated directory rename, FID-ordered file
        // renames, then whole-folder transfer. Verify both independently.
        val assets = shown.filter { it.tag == "business_asset_value" }
        val renamePairs = mutableListOf<Pair<String,String>>()
        if ("重命名" in action(1)) renamePairs.add(oldName.text.toString() to name.text.toString())
        renamePairs.add(oldSub.text.toString() to sub.text.toString())
        for (asset in assets) {
            val row = asset.parent as InformationColumns
            val operation = row.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }.text.toString()
            if ("重命名" in operation) {
                val value = asset.text.toString()
                assertTrue("原始名称：" in value)
                renamePairs.add(value.substringAfter("原始名称：") to value.substringBefore(" · ").substringBefore("\n"))
            }
        }
        val sourceParent = files.single { it.fid == "film" }.parentFid
        return buildString {
            appendLine("最终位置：" + target.text)
            if ("重命名" in action(0)) appendLine("改名 ${original.text.toString().substringAfterLast('/')} → ${target.text.toString().substringAfterLast('/')}")
            for ((old,new) in renamePairs.sortedBy { (old,_) ->
                files.single { it.parentFid == sourceParent && it.name == old }.fid
            }) appendLine("改名 $old → $new")
            if ("整夹移动" in action(0)) appendLine("整夹移动 ${target.text.toString().substringAfterLast('/')}")
            appendLine("最终文件：" + name.text)
            appendLine("最终文件：" + sub.text)
            assets.forEach {
                appendLine("最终文件：" + it.text.toString().substringBefore(" · ").substringBefore("\n"))
            }
        }
    }

    private fun roundTrip(series: Boolean) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val organizer = signedOrganizer(ctx,if (series) "hierarchy" else "current")
        files.removeAll { it.fid == "film" }
        files.add(QuarkDriveEntry("work",folder,true,null,null,"lib"))
        val selectedName = if (series) "Arrival S01E01.mkv" else finalName
        if (series) {
            files.add(QuarkDriveEntry("shows","TV Shows",true,null,null,"media"))
            files.add(QuarkDriveEntry("season","Season 01",true,null,null,"work"))
            files.add(QuarkDriveEntry("tv","tvshow.nfo",false,23L,null,"work"))
            files.add(QuarkDriveEntry("episode","Arrival S01E01.nfo",false,31L,null,"season"))
        } else for (name in listOf("poster.jpg","fanart.jpg","movie.nfo","$folder.zh.srt"))
            files.add(QuarkDriveEntry("asset" + files.size,name,false,42L,null,"work"))
        files.add(QuarkDriveEntry("film",selectedName,false,1234L,null,if (series) "season" else "work"))
        mockkObject(QuarkFileMove,MetadataCapabilityHost,LibraryResourcePolicy)
        every { LibraryResourcePolicy.rules(any()) } returns rules
        every { QuarkFileMove.moveAndWait(any(),any(),any(),any()) } answers {
            check(firstArg<String>()=="work")
            val i = files.indexOfFirst { it.fid=="work" }
            val destination = secondArg<String>()
            writes.add(destination)
            files[i] = files[i].copy(parentFid=destination)
            ""
        }
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        if (series) {
            seriesDrive()
            val fixture = HierarchyTest()
            every { DiscoveryCatalog.readRelative(any(),any()) } answers {
                fixture.stranger(firstArg()).replace("怪奇物语","Arrival").replace("Stranger Things","Arrival")
            }
        } else {
            every { MetadataCapabilityHost.movieDetail(movie.id,any()) } returns TmdbMovieMetadata(
                movie.id,"Arrival","Arrival","",2016,"",8.0,116,"",emptyList(),emptyList(),emptyList(),null,null,null)
            every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
            every { MetadataCapabilityHost.movieImages(any(),any()) } returns TmdbArtworkGallery(emptyList(),emptyList())
            bindQueueMutationFixture(false)
        }
        val children = files.filter { it.parentFid=="work" }
        for ((i, area) in listOf("Library","Media","Library").withIndex()) {
            val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
                onParseFilename={ error("already identified") },onCheckConflicts=conflicts,mediaOrganizer=organizer)
            activity.setContentView(panel.view)
            panel.view.tree().first { it.contentDescription == "$area，进入资源库" }.performClick()
            fun control(name:String):View {
                fun row()=panel.view.tree().find { it.contentDescription=="选择资源：$name" }
                await { row()!=null && !panel.isRunning() }
                return row()!!
            }
            if (area=="Media") (control(if (series) "TV Shows" else "Movies").parent as View).performClick()
            if (series) control(folder).performClick() else {
                (control(folder).parent as View).performClick()
                control(files.single { it.fid == "film" }.name).performClick()
            }
            val snapshot = files.toList()
            val count = writes.size
            val label = if(area=="Media") "下架" else "上架"
            panel.selectedActions().single { it.label==label }.run()
            if (series) {
                await { "确认$label" in labels() }
                assertEquals(snapshot,files)
                assertEquals(count,writes.size)
                assertTrue(labels().any { "整夹移动" in it })
                button().performClick()
                await { !panel.isRunning() && contents().any { it.tag == "organize_result_status" } }
                assertTrue(labels().toString(),labels().any { it.startsWith(label+"完成") })
                assertEquals(if (area=="Media") "lib" else "shows",files.single { it.fid=="work" }.parentFid)
                assertEquals(i+1,writes.count { it=="work" })
                assertEquals(children,files.filter { it.parentFid=="work" })
                assertEquals("season",files.single { it.fid=="film" }.parentFid)
                assertEquals("season",files.single { it.fid=="episode" }.parentFid)
                assertEquals("$folder S01E01.mkv",files.single { it.fid=="film" }.name)
                assertEquals("$folder S01E01.nfo",files.single { it.fid=="episode" }.name)
                assertEquals(0,contentAttempts.get())
                currentDialog()?.dismiss()
                panel.dispose()
                continue
            }
            await { "确认$label" in labels() }
            assertEquals(i,writes.size)
            button().performClick()
            await { label + "完成" in labels() }
            assertEquals(children,files.filter { it.parentFid=="work" })
            currentDialog()?.dismiss()
            panel.dispose()
        }
        if (series) assertEquals(3,writes.count { it == "work" })
        else assertEquals(listOf("movies","lib","movies"),writes)
        verify(exactly=0) { MetadataCapabilityHost.searchMovie(any(),any()) }
        verify(exactly=if (series) 0 else 2) { MetadataCapabilityHost.movieDetail(any(),any()) }
    }
    @Test fun afterLostMoveResponseUseLiveDestination() {
        val work=WorkTransfer.Entry("work","lib",folder,true)
        val video=WorkTransfer.Entry("film","work",finalName,false,source.size)
        val inventory=WorkTransfer.Inventory(setOf(WorkTransfer.Entry("lib","","Library",true),
            WorkTransfer.Entry("media","","Media",true),WorkTransfer.Entry("movies","media","Movies",true),
            work,video),true,setOf("lib","media","movies"))
        val review=WorkTransfer.Review(WorkTransfer.Action.PUBLISH,"film",folder,
            mapOf("film" to finalName),emptySet(),"movies",true)
        val approval=WorkTransfer.preview(inventory,review,officialWorkPolicy()) {}
        val arrived=inventory.copy(rows=inventory.rows-work+work.copy(parent="movies"))
        var writes=0
        val drive=object: WorkTransfer.Drive {
            override fun read()=arrived
            override fun authorize(step: WorkTransfer.Step) {}
            override fun write(step: WorkTransfer.Step) { writes++; error("duplicate move") }
        }
        val result=WorkTransfer.execute(approval,drive,true){false}
        assertNotNull(result.issue)
        assertFalse(result.uncertain)
        assertEquals(0,writes)
        assertEquals("/Media/Movies/$folder/$finalName",arrived.path("film"))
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
        pub.edit().putString("published:movie1", """{"type":"MOVIE","fileId":"movie1"}""").putString("published:series1", """{"type":"SERIES","fileId":"series1"}""").commit()
        val mediaPrefs = ctx.getSharedPreferences("rexmee.media.movie-match.v1", 0)
        mediaPrefs.edit().putString("tmdb:old","obsolete").putString("login","keep").commit()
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
            assertNull(LibraryMovieBindingStore(ctx).read(source))
            assertFalse(mediaPrefs.contains("tmdb:old"))
            assertEquals("keep", mediaPrefs.getString("login", null))
            assertFalse(pub.contains("published:movie1"))
            assertTrue(pub.contains("published:series1"))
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
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun markInheritedDetail() = exercise(false, false, "inherited")
    @Test fun markLibraryFile() = exercise(true, false, "markFile")
    @Test fun markMediaFolder() = exercise(true, false, "markFolder")

    private fun exercise(longPress: Boolean, bound: Boolean, mode: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ctx = activity.applicationContext
        val berlin = mode == "berlinTagged"
        if (berlin) {
            val res = activity.resources
            @Suppress("DEPRECATION")
            res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
                fontScale = 1.6f
            }, res.displayMetrics)
            activity.setTheme(com.rexmee.app.R.style.RexMeeThemeDark)
        }
        val raw = when (mode) {
            "berlinTagged" -> "柏林谍变 (2013) {tmdb-160704} - 1080p.BluRay.DTS.5.1.mkv"
            "adam" -> sample
            "asuraTagged","asuraTaggedFile" -> "阿修罗 (2016) {tmdb-408620} - 1080p.BluRay.DTS.x265-10bit-HDS.mkv"
            "asuraFolder","asuraFile" -> "[阿修罗][Asura][BluRay][1080P][x265][10bit][DTS].mkv"
            "publishVersion" -> "Arrival.DDP5.1.Atmos.HEVC.WEB.1080p.HDS.mkv"
            "protected" -> "[保全] " + this.raw
            "inherited" -> "[保全] " + "大话西游之月光宝盒".repeat(12) + ".mkv"
            else -> this.raw
        }
        val finalName = if (mode == "publishVersion")
            "$folder - WEB.1080p.H265.DDP5.1-Atmos.mkv" else this.finalName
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
        every { MetadataCapabilityHost.movieImages(any(), any()) } throws IllegalStateException("offline")
        every { MetadataCapabilityHost.movieTitles(any(), any(), any()) } returns
            if (mode.startsWith("title")) listOf(
                MovieTitleChoice("original", "Arrival", "原名"),
                MovieTitleChoice("zh-CN", "降临", "简体中文")) else emptyList()
        every { MetadataCapabilityHost.movieDetail(any(), any()) } returns TmdbMovieMetadata(
            movie.id, "Arrival", "Arrival", "plot", 2016, "2016-11-11", 8.0, 116, "",
            emptyList(), emptyList(), emptyList(), null, "https://fixture.invalid/front.jpg",
            "https://fixture.invalid/back.jpg")
        every { MetadataCapabilityHost.downloadImage(any()) } returns byteArrayOf(1,2,3)
        every { MediaScrapeNaming.propose(raw, "Arrival", 2016, movie.id) } returns
            ScrapeReadyMovieName(folder, finalName, null, movie.id, raw, packageHash = "fixture")
        every { MediaScrapeNaming.requireCurrent(any()) } just Runs
        if (mode == "adam" || berlin || mode.startsWith("asura") || mode == "publishVersion") {
            val store = com.rexmee.app.storage.ExtensionPackageStore(java.io.File(ctx.cacheDir, "naming-$mode"))
            val preview = java.io.File("../../plugins/metadata/MediaIntelligence.rxp").inputStream().use { store.preview(it) }
            val plugin = store.install(preview, approvePublisher = true)
            store.setEnabled(plugin.manifest.id, true)
            every { MediaScrapeNaming.propose(any(), any(), any(), any()) } answers {
                store.runMovieNaming(plugin.manifest.id, firstArg(), secondArg(), thirdArg(), arg(3))
            }
            every { MediaScrapeNaming.requireCurrent(any()) } answers {
                check(firstArg<ScrapeReadyMovieName>().packageHash == plugin.packageHash)
            }
        }
        every { QuarkDriveBrowser.listFolder(any(), any(), any(), any()) } answers {
            reader(firstArg(), 1, null, null)
        }
        every { QuarkMovieOrganizer.renameOne(any(),any(),any(),any()) } answers {
            val name=secondArg<String>()
            writes.add(name)
            val i=files.indexOfFirst { it.fid==firstArg<String>() }
            files[i]=files[i].copy(name=name)
            if(mode.startsWith("mark")) throw java.io.IOException("response lost after rename")
        }
        every { QuarkMovieOrganizer.createOne(any(),any(),any(),any()) } answers {
            val name=secondArg<String>()
            writes.add(name)
            files.add(QuarkDriveEntry(if(files.none {it.fid=="work"}) "work" else "created-"+writes.size,
                name,true,null,null,firstArg<String>()))
        }
        every { QuarkFileMove.moveAndWait(any(), any(), any(), any()) } answers {
            writes.add("move")
            val i = files.indexOfFirst { it.fid == firstArg<String>() }
            if (mode != "pending") files[i] = files[i].copy(parentFid = secondArg())
            ""
        }
        every { QuarkScrapeAssetUploader.uploadApproved(any(), any(), any(), any(), any(), any(), any(), any(), any(),any()) } answers {
            val name = arg<String>(3)
            val data = arg<ByteArray>(4)
            if (name == "movie.nfo") check(String(data).contains(if (arg<ScannedCloudItem>(2).name.startsWith("Interstellar")) "Interstellar" else "Arrival"))
            writes.add(name)
            if (mode == "partial" && name == "movie.nfo")
                return@answers ScrapeUploadResult(false, "测试上传失败")
            files.add(QuarkDriveEntry("asset-${writes.size}",name,false,data.size.toLong(),null,arg<ScannedCloudItem>(2).fid))
            ScrapeUploadResult(true, "verified",files.last().fid,files.last().sizeBytes)
        }
        val organizer = mockk<MediaOrganizerProvider>()
        val directory = officialBusiness().directory
        every { organizer.directoryPresentation(any()) } answers {
            MediaOrganizerProvider.DirectoryPresentation.from(firstArg(),directory)
        }
        every { organizer.videoNames(any()) } answers {
            firstArg<Collection<String>>().filter(directory::video).toSet()
        }
        val signedPreviewProvider = signedOrganizer(ctx,mutationDefaults=false,folderReader={ id,page,cookie,agent ->
            if (mode == "selectedTreeIncomplete" && id == "deep") {
                reads.add(id)
                QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
            } else reader(id,page,cookie,agent)
        })
        every { organizer.hierarchyCandidates(any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.hierarchyCandidates(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5))
        }
        var latestHierarchy: HierarchyPlan? = null
        every { organizer.hierarchyPlan(any(),any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.hierarchyPlan(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5),arg(6)).also { latestHierarchy = it }
        }
        every { organizer.executeHierarchy(any(),any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.executeHierarchy(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5),arg(6))
        }
        every { organizer.previewHierarchy(any(),any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.previewHierarchy(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5),arg(6))
        }
        every { organizer.previewOrganize(any(),any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.previewOrganize(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5),arg(6))
        }
        every { organizer.companionCandidates(any(),any(),any()) } answers {
            signedPreviewProvider.companionCandidates(firstArg(),secondArg(),thirdArg())
        }
        every { organizer.companionTargetName(any(),any()) } answers {
            signedPreviewProvider.companionTargetName(firstArg(),secondArg())
        }
        every { organizer.selectedCompanions(any(),any(),any(),any()) } answers {
            signedPreviewProvider.selectedCompanions(firstArg(),secondArg(),thirdArg(),arg(3))
        }
        every { organizer.preflightTargets(any(),any()) } answers {
            signedPreviewProvider.preflightTargets(firstArg(),secondArg())
        }
        every { organizer.requirePreviewCurrent(any()) } answers { signedPreviewProvider.requirePreviewCurrent(firstArg()) }
        every { organizer.previewTransferRecognition(any(),any(),any(),any(),any(),any(),any()) } answers {
            signedPreviewProvider.previewTransferRecognition(firstArg(),secondArg(),thirdArg(),arg(3),arg(4),arg(5),arg(6))
        }
        every { organizer.requireTransferRecognitionCurrent(any()) } answers {
            signedPreviewProvider.requireTransferRecognitionCurrent(firstArg())
        }
        val signedRules = MediaOrganizerRules.parse("""{"schemaVersion":3,"sourceArea":"Library","targetArea":"Media","driveProvider":"quark","extensions":["avi","m2ts","m4v","mkv","mov","mp4","mpeg","mpg","mts","ts","webm","wmv"],"destinations":{"MOVIE":"movieWork","SERIES":"seriesSeason"},"steps":["verifySourceAndDestination","moveFile","verifyMove","recordPublished"],"markers":{"preserve":"[保全] ","restrict":"[受限] ","inherit":true,"precedence":["restrict","preserve"],"guard":["source","destination"],"rename":"drive.file.rename"},"work":{"actions":["organize","scrape","publish","return"],"identity":["tmdbId","review"],"placement":["reuseDedicated","stageSibling","stageUnderRoot"],"steps":["verifyInventory","collectOwned","renameReviewed","supplyMissing","moveFolder","verifyBoth"],"scrape":["supplyMissing"],"unknown":"retain","overwrite":false,"delete":false}}""", "test")
        every { organizer.work<Any?>(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val file = firstArg<ScannedCloudItem>()
            val action = secondArg<WorkTransfer.Action>()
            val targetFolder = args[2] as String?
            val session = WorkSession(signedRules,officialBusiness(signedRules.packageHash),officialAssets(signedRules.packageHash),officialPreview(signedRules.packageHash),1L,1L,"fixture","fixture",
                { readMovieScope(file,action,targetFolder,"fixture","fixture",reader,officialBusiness(signedRules.packageHash)){ false } },
                conflicts, { })
            arg<(WorkSession) -> Any?>(8)(session)
        }
        every { organizer.workItems<Any?>(any(),any(),any(),any(),any(),any()) } answers {
            val items = firstArg<List<MediaAutoItem>>()
            val session = WorkSession(signedRules,officialBusiness(signedRules.packageHash),officialAssets(signedRules.packageHash),officialPreview(signedRules.packageHash),1L,1L,"fixture","fixture",
                { readMovieScopes(items.map { it.source to requireNotNull(it.approvedNaming).folder },
                    WorkTransfer.Action.ORGANIZE,"fixture","fixture",reader,officialBusiness(signedRules.packageHash)){ false } },
                conflicts, { })
            arg<(WorkSession) -> Any?>(5)(session)
        }
        every { organizer.identifiedMovie(any(),any(),any(),any(),any()) } answers {
            if ((mode.startsWith("asuraTagged") || berlin || mode == "batchTwoReady")) com.rexmee.app.core.plugins.identifiedPreview(
                ctx,secondArg(),thirdArg(),arg(3),"fixture",officialBusiness().ownership)
            else MediaAutoPreview(listOf(MediaAutoItem(thirdArg(),"Arrival",2016,movie.id,null,"Arrival")),
                emptyList(),1,false)
        }
        every { organizer.unavailableReason() } returns null
        every { organizer.mark(any(), any(), any(), any(), any()) } answers {
            rules.markCloudName(firstArg(), secondArg(), thirdArg(), "fixture", "fixture", reader) { true }
        }
        val existing = mode in setOf("retain", "cancelExisting")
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
        if (mode.startsWith("scrape") || mode in setOf("media","batch","mixed","mixedExecute","batchTwoReady","return","titleMedia","titleBatch")) {
            files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
            files.removeAll { it.fid == "film" }
            files.add(QuarkDriveEntry("film", finalName, false, source.size, null, "work"))
            val organized = source.copy(area = "Media", parentFid = "work", name = finalName,
                path = "/Media/Movies/$folder/$finalName")
            every { MediaScrapeNaming.propose(finalName, "Arrival", 2016, movie.id) } returns
                ScrapeReadyMovieName(folder, finalName, null, movie.id, finalName, packageHash = "fixture")
        }
        if (mode in setOf("selectedTree", "selectedTreeIncomplete")) {
            files.add(QuarkDriveEntry("work", folder, true, null, null, "movies"))
            files.removeAll { it.fid == "film" }
            files.add(QuarkDriveEntry("film", finalName, false, source.size, null, "work"))
            files.add(QuarkDriveEntry("deep", "Deeper", true, null, null, "work"))
            files.add(QuarkDriveEntry("film2", "Second.mkv", false, 4321L, null, "deep"))
            files.add(QuarkDriveEntry("ignored", "Ignore", true, null, null, "media"))
            files.add(QuarkDriveEntry("ignoredFilm", "Ignore.mkv", false, 4321L, null, "ignored"))
            files.add(QuarkDriveEntry("outside", "Outside.mkv", false, 4321L, null, "media"))
            files.add(QuarkDriveEntry("nfo", "movie.nfo", false, 42L, null, "work"))
        }
        if (mode == "batchTwoReady") {
            val secondFolder = "Interstellar (2014) {tmdb-157336}"
            val secondName = "$secondFolder.mkv"
            files.add(QuarkDriveEntry("work2",secondFolder,true,null,null,"movies"))
            files.add(QuarkDriveEntry("film2",secondName,false,4321L,null,"work2"))
            for (parent in listOf("work","work2")) {
                for ((i,name) in listOf("poster.jpg","fanart.jpg","movie.nfo").withIndex()) {
                    files.add(QuarkDriveEntry("$parent-asset$i",name,false,42L,null,parent))
                }
            }
            every { MetadataCapabilityHost.movieDetail(157336,any()) } returns TmdbMovieMetadata(
                157336,"Interstellar","Interstellar","",2014,"",8.0,169,"",emptyList(),emptyList(),emptyList(),
                null,null,null)
            every { MediaScrapeNaming.propose(secondName,"Interstellar",2014,157336) } returns
                ScrapeReadyMovieName(secondFolder,secondName,null,157336,secondName,packageHash="fixture")
        }
        if (mode == "return") {
            for (name in listOf("poster.jpg","fanart.jpg","movie.nfo"))
                files.add(QuarkDriveEntry("sidecar" + files.size,name,false,42L,null,"work"))
        }
        val asura = mode.startsWith("asura") || berlin
        val tagged = (mode.startsWith("asuraTagged") || berlin)
        val title = if (berlin) "柏林谍变 (2013) {tmdb-160704}" else if (tagged) "阿修罗 (2016) {tmdb-408620}" else if (asura) "阿修罗" else "黑亚当"
        val adam = mode == "adam" || asura
        if (adam) {
            files[filmIndex] = files[filmIndex].copy(parentFid = "work")
            files.add(QuarkDriveEntry("work",title,true,null,null,if (tagged) "movies" else "media"))
            if (tagged) {
                files.add(QuarkDriveEntry("fanart","fanart.jpg",false,42L,null,"work"))
                if (berlin) every { MetadataCapabilityHost.movieDetail(160704,any()) } returns TmdbMovieMetadata(
                    160704,"柏林谍变","베를린","",2013,"",7.0,120,"",emptyList(),emptyList(),
                    emptyList(),null,null,null,"ko")
                every { MetadataCapabilityHost.movieDetail(408620,any()) } returns TmdbMovieMetadata(
                    408620,"阿修罗","아수라","",2016,"",7.0,120,"",emptyList(),emptyList(),
                    emptyList(),null,null,null,"ko")
            }
            files.add(QuarkDriveEntry("sup","SUP",true,null,null,"work"))
            val sub = raw.substringBeforeLast('.') + ".zh.srt"
            for (name in listOf("字幕组招募.jpg","unknown.jpg","poster.jpg",sub))
                files.add(QuarkDriveEntry("fixture-${files.size}",name,false,10L,null,"work"))
            files.add(QuarkDriveEntry("foreign",sub,false,10L,null,"sup"))
            if (asura) {
                files.add(QuarkDriveEntry("n","movie.nfo",false,40L,null,"work"))
            }
            if (!tagged) every { MetadataCapabilityHost.movieDetail(any(),any()) } answers {
                val id = firstArg<Int>()
                val name = if (id == 408620) "阿修罗" else "黑亚当"
                TmdbMovieMetadata(id,name,name,"",if (id == 408620) 2016 else if (id == 436270) 2022 else 1999,
                    "",7.0,120,"",emptyList(),emptyList(),emptyList(),null,null,null)
            }
            every { MetadataCapabilityHost.searchMovie(any(),any()) } returns listOf(
                if (asura) DiscoveryTitle(408620,title,title,"","2016",null,null,"movie")
                else DiscoveryTitle(436270,"黑亚当","黑亚当","","2022",null,null,"movie"),
                DiscoveryTitle(12,"黑亚当","Black Adam","","1999",null,null,"movie"))
        }
        if (mode in setOf("mixed","mixedExecute")) {
            listOf("Interstellar", "Dune", "UnknownFilm", "Bad {tmdb-3} {tmdb-4}").forEachIndexed { i, title ->
                files.add(QuarkDriveEntry("extra$i", "$title.mkv", false, 4321L, null, "media"))
            }
            every { MetadataCapabilityHost.searchMovie(any(), any()) } answers {
                val query = firstArg<MovieIdentity>()
                check(query.year == 0)
                when (query.title) {
                    "Interstellar" -> listOf(DiscoveryTitle(157336,"Interstellar","Interstellar","","2014",null,null,"movie"))
                    "Dune" -> listOf(438631,841).map { DiscoveryTitle(it,"Dune","Dune","","2021",null,null,"movie") }
                    else -> emptyList()
                }
            }
            val target = "Interstellar (2014) {tmdb-157336}"
            every { MediaScrapeNaming.propose("Interstellar.mkv","Interstellar",2014,157336) } returns
                ScrapeReadyMovieName(target, "$target.mkv", null, 157336, "Interstellar.mkv", packageHash="fixture")
            every { MetadataCapabilityHost.movieDetail(157336,any()) } returns TmdbMovieMetadata(
                157336,"Interstellar","Interstellar","",2014,"",8.0,169,"",emptyList(),emptyList(),emptyList(),null,null,null)
        }
        val standalone = mode.startsWith("scrape")
        val selection = TmdbArtworkChoice("/approved-poster.jpg","en",500,750,1,8.0)
        val realOrganizer = if (mode == "selectedTree") signedOrganizer(ctx,"hierarchy") else if (standalone) {
            val store = com.rexmee.app.storage.ExtensionPackageStore(
                java.nio.file.Files.createTempDirectory("scrape-organizer").toFile())
            val signed = java.io.File(if (mode == "scrapeOld")
                "../tests/fixtures/plugins/MediaOrganizer/1.3.0/MediaOrganizer.rxp"
                else "../../plugins/metadata/MediaOrganizer.rxp")
            val installed = if (mode == "scrapeAbsent") null else
                store.install(signed.inputStream().use { store.preview(it) }, approvePublisher=true)
            installed?.let { store.setEnabled(it.manifest.id,mode != "scrapeDisabled") }
            val hash = installed?.packageHash ?: "absent"
            val capabilities = installed?.manifest?.capabilities.orEmpty().map {
                UnifiedPluginCapability(it.id,if (mode == "scrapeIncompatible" && it.id == ScrapePlanRules.CAPABILITY) 2 else it.version)
            }
            val entries = listOf(
                UnifiedPluginEntry(PluginFamily.DRIVE,"quark","Quark","1.8.0",true,capabilities=listOf(
                    UnifiedPluginCapability("drive.folder.list"),UnifiedPluginCapability("drive.sidecar.write"))),
                UnifiedPluginEntry(PluginFamily.EXTENSION,"org.rexmee.tmdb","TMDB","1.2.0",true,
                    capabilities=listOf("metadata.movie.detail","metadata.movie.images","metadata.movie.titles",
                        "metadata.image.download").map { UnifiedPluginCapability(it) }),
                UnifiedPluginEntry(PluginFamily.EXTENSION,MediaOrganizerRules.PLUGIN_ID,"Media Organizer",installed?.manifest?.version ?: "0.0.0",
                    mode != "scrapeDisabled",capabilities=capabilities)
            ).filterNot { mode == "scrapeAbsent" && it.legacyId == MediaOrganizerRules.PLUGIN_ID }
            val dispatcher = HostCapabilityDispatcher({ UnifiedPluginRegistry(entries) },{ hash })
            every { QuarkScrapeAssetUploader.uploadApproved(any(),any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
                val name = arg<String>(3)
                val data = arg<ByteArray>(4)
                if (mode == "scrapePartial" && name == "fanart.jpg") return@answers ScrapeUploadResult(false,"测试上传未核实")
                writes.add(name)
                files.add(QuarkDriveEntry("created-"+name,name,false,data.size.toLong(),null,"work"))
                ScrapeUploadResult(true,"verified","created-"+name,data.size.toLong())
            }
            mockkObject(QuarkSidecarReplacement)
            every { QuarkSidecarReplacement.replaceApproved(any(),any(),any(),any(),any(),any(),any(),any()) } answers {
                val old = arg<ScannedCloudItem>(3)
                assertEquals(selection.originalUrl,arg<String>(4))
                writes.add("replace:"+old.name)
                files.removeAll { it.fid == old.fid }
                files.add(QuarkDriveEntry("replacement",old.name,false,42L,null,"work"))
                ScrapeUploadResult(true,"verified","replacement",42L)
            }
            if (mode in setOf("scrapeRetain","scrapeReplace")) {
                files.add(QuarkDriveEntry("oldP","Poster.PNG",false,21L,null,"work"))
                files.add(QuarkDriveEntry("oldF","fanart.webp",false,22L,null,"work"))
                files.add(QuarkDriveEntry("oldN","movie.nfo",false,23L,null,"work"))
            }
            if (mode == "scrapeReplace") every { MetadataCapabilityHost.movieImages(any(),any()) } returns
                TmdbArtworkGallery(listOf(selection),emptyList())
            if (mode == "scrapeNoImages") every { MetadataCapabilityHost.movieDetail(any(),any()) } returns
                TmdbMovieMetadata(movie.id,"Arrival","Arrival","plot",2016,"2016-11-11",8.0,116,"",
                    emptyList(),emptyList(),emptyList(),null,null,null)
            if (mode in setOf("scrapeOld","scrapeAbsent","scrapeDisabled","scrapeIncompatible"))
                MediaOrganizerProvider(store,dispatcher,reader,::signedProfile) else signedPreviewProvider
        } else organizer
        if (mode !in setOf("scrapeOld","scrapeAbsent","scrapeDisabled","scrapeIncompatible","selectedTree")) {
            bindQueueMutationFixture(false)
            every { QuarkScrapeAssetUploader.uploadPlanned(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
                val folder = arg<ScannedCloudItem>(2)
                val approval = arg<HierarchyApproval>(3)
                val step = arg<HierarchyStep>(4)
                val data = arg<ByteArray>(5)
                assertTrue(approval.steps.any { it === step })
                assertEquals(folder.path,step.parent)
                assertTrue(step.reviewedTarget in requireNotNull(step.asset).paths)
                val name = step.name
                if (mode == "scrapePartial" && name == "fanart.jpg") return@answers ScrapeUploadResult(false,"测试上传未核实")
                if (name == "movie.nfo") check(String(data).contains(if (folder.name.startsWith("Interstellar")) "Interstellar" else "Arrival"))
                writes.add(name)
                if (mode == "partial" && name == "movie.nfo") return@answers ScrapeUploadResult(false,"测试上传失败")
                val id = "asset-${writes.size}"
                files.add(QuarkDriveEntry(id,name,false,data.size.toLong(),null,folder.fid))
                QuarkMoveGate.active = true
                QuarkMoveGate.active = false
                ScrapeUploadResult(true,"verified",id,data.size.toLong())
            }
            if (mode == "scrapeReplace") every { QuarkSidecarReplacement.replacePlanned(any(),any(),any(),any(),any(),any(),any(),any()) } answers {
                val area = secondArg<ScannedArea>()
                val approval = arg<HierarchyApproval>(2)
                val step = arg<HierarchyStep>(3)
                assertTrue(approval.steps.any { it === step })
                val asset = requireNotNull(step.asset)
                assertEquals(selection.originalUrl,asset.url)
                val old = area.entries.single { it.fid == requireNotNull(asset.replace).fid && it.path == step.target }
                writes.add("replace:" + old.name)
                files.removeAll { it.fid == old.fid }
                files.add(QuarkDriveEntry("replacement",old.name,false,42L,null,old.parentFid))
                QuarkMoveGate.active = true
                QuarkMoveGate.active = false
                ScrapeUploadResult(true,"verified","replacement",42L)
            }
        }
        val panel = OrganizeWorkbenchPanel(activity, RexMeeColors.forDark(berlin),
            readFolder = { id, page, cookie, agent ->
                if (mode == "selectedTreeIncomplete" && id == "deep") {
                    reads.add(id)
                    QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
                } else reader(id, page, cookie, agent)
            }, onParseFilename = { name ->
                if (!adam && mode !in setOf("mixed","mixedExecute")) error("manual search")
                val profile = java.util.zip.ZipFile("../../plugins/metadata/MediaIntelligence.rxp").use { zip ->
                    zip.getInputStream(zip.getEntry("rules/filename.json")).bufferedReader().use { it.readText() }
                }
                ExtensionMediaEngine.run(name,profile,"org.rexmee.media-intelligence","1.7.0",ExtensionMediaEngine.PARSE)
            },
            onCheckConflicts = conflicts, mediaOrganizer = realOrganizer)
        activity.setContentView(panel.view)
        fun verifyBlueNamingAction() {
            await { contents().filterIsInstance<TextView>().any {
                PageTextRoles.isBareBlueAction(it) && it.isEnabled && it.text.toString() == "降临"
            } }
            val decor = requireNotNull(dialog().window).decorView
            val palette = RexMeeDialogs.palette(activity)
            GroupedRowColors.reconcile(decor)
            SurfaceInk.reconcile(decor,palette)
            val link = contents().filterIsInstance<TextView>().first {
                PageTextRoles.isBareBlueAction(it) && it.isEnabled && it.text.toString() == "降临"
            }
            val field = generateSequence<View>(link) { it.parent as? View }
                .mapNotNull { (it.background as? DiffuseDrawable)?.active }.first()
            assertEquals(SurfaceInk.blueActionInk(palette,field),link.currentTextColor)
            assertTrue(SurfaceInk.limits(field).contrast(link.currentTextColor) >= 4.5)
            assertNotEquals(field.ink,link.currentTextColor)
            assertNull(link.background)
            assertTrue(link.performClick())
            await { "简体中文" in labels() }
            val original = contents().first { it.contentDescription == "Arrival，原名" && it.isClickable }
            original.performClick()
            assertEquals("Arrival",link.text.toString())
            assertTrue(writes.isEmpty())
        }
        fun option(title: String) = contents().filterIsInstance<TextView>().single { it.text.toString() == title }
        if (mode in setOf("selectedTree", "selectedTreeIncomplete")) {
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            fun circle() = panel.view.tree().find { it.contentDescription == "选择资源：Movies" }
            await { circle() != null && !panel.isRunning() }
            reads.clear()
            circle()!!.performClick()
            panel.selectedActions().single { it.label == "整理" }.run()
            if (mode == "selectedTreeIncomplete") {
                await { "预览失败" in labels() }
                assertFalse("下一步" in labels())
                assertTrue(reads.contains("deep"))
                assertFalse(reads.contains("ignored"))
                assertTrue(writes.isEmpty())
                assertEquals(0, contentAttempts.get())
                panel.dispose()
                return
            }
            await { "下一步" in labels() }
            assertTrue(labels().any { it.contains("已确认 1 项") })
            assertTrue(labels().any { "已预选 1 项" in it })
            val second = contents().filterIsInstance<TextView>().filter { it.text == "TMDB ID：329865" }.last()
            (second.parent.parent as View).performClick()
            val pending = contents().filterIsInstance<EditText>().single()
            assertTrue(pending.isShown)
            assertEquals("Second",pending.text.toString())
            assertFalse(labels().any { it.contains("Second.mkv") })
            verify(exactly=1) { MetadataCapabilityHost.searchMovie(MovieIdentity("Second",0),"fixture") }
            assertFalse(labels().any { it.contains("Outside.mkv") || it.contains("Ignore.mkv") })
            assertTrue(reads.containsAll(listOf("movies", "work", "deep")))
            assertFalse(reads.contains("ignored"))
            assertTrue(writes.isEmpty())
            dialog().cancel()
            assertTrue(writes.isEmpty())
            assertEquals(0, contentAttempts.get())
            panel.dispose()
            return
        }
        if (mode == "defaultMenu") {
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            await { !panel.isRunning() }
            panel.showMoreActions()
            assertTrue(labels().containsAll(listOf("清理", "刷新", "批量整理", "默认片名", "简体中文")))
            assertFalse(labels().any { it.contains("本库无视频目录") })
            (option("默认片名").parent as View).performClick()
            option("英文").parent.let { (it as View).performClick() }
            assertEquals("en", com.rexmee.app.storage.DefaultMovieTitle(activity).key())
            panel.navigateBack()
            panel.view.tree().first { it.contentDescription == "Library，进入资源库" }.performClick()
            await { !panel.isRunning() }
            panel.showMoreActions()
            assertTrue(labels().containsAll(listOf("清理", "刷新", "默认片名", "英文")))
            assertFalse("批量整理" in labels())
            dialog().cancel()
            assertTrue(writes.isEmpty())
            panel.dispose()
            return
        }
        if (mode == "inherited") {
            panel.view.tree().first { it.contentDescription == "Library，进入资源库" }.performClick()
            fun circleFor(name: String) = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
            await { circleFor("[受限] 上级目录") != null && !panel.isRunning() }
            (circleFor("[受限] 上级目录")!!.parent as View).performClick()
            await { circleFor(raw) != null && !panel.isRunning() }
            (circleFor(raw)!!.parent as View).performClick()
            fun detail() = panel.view.tree().filterIsInstance<TextView>()
            val fullName = detail().first { it.text.toString() == raw && it.maxLines == Int.MAX_VALUE }
            assertNull(fullName.ellipsize)
            fullName.measure(View.MeasureSpec.makeMeasureSpec(activity.rexDp(280f).toInt(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            assertEquals(raw.length, requireNotNull(fullName.layout).getLineEnd(fullName.lineCount - 1))
            assertEquals(0, fullName.layout.getEllipsisCount(fullName.lineCount - 1))
            fun measureStatus(view: View) {
                val width = activity.rexDp(320f).toInt()
                view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(activity.rexDp(568f).toInt(),View.MeasureSpec.AT_MOST))
                view.layout(0,0,width,view.measuredHeight)
                view.viewTreeObserver.dispatchOnPreDraw()
                view.tree().filterIsInstance<TextView>().first { it.text.startsWith("状态") &&
                    it.text.contains("上级限制") }.assertTextPixels()
            }
            measureStatus(panel.view)
            panel.showMoreActions()
            (option("详情").parent as View).performClick()
            measureStatus(requireNotNull(dialog().window).decorView)
            dialog().cancel()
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
        if (adam) {
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            if (tagged) {
                fun moviesRow() = panel.view.tree().find { it.contentDescription == "选择资源：Movies" }
                await { moviesRow() != null && !panel.isRunning() }
                (moviesRow()!!.parent as View).performClick()
            }
            fun circleAdam() = panel.view.tree().find { it.contentDescription == "选择资源：$title" }
            await { circleAdam() != null && !panel.isRunning() }
            if (mode == "asuraFile" || mode == "asuraTaggedFile") {
                (circleAdam()!!.parent as View).performClick()
                fun fileRow() = panel.view.tree().find { it.contentDescription == "选择资源：$raw" }
                await { fileRow() != null && !panel.isRunning() }
                fileRow()!!.performClick()
            } else circleAdam()!!.performClick()
            panel.selectedActions().single { it.label == "整理" }.run()
            await { "下一步" in labels() || "确认整理" in labels() }
            assertFalse(labels().any { it.contains("Media Intelligence · 文件名推断") || it.contains("命名建议") })
            if (tagged) {
                verify(exactly=0) { MetadataCapabilityHost.searchMovie(any(),any()) }
                assertTrue((if (berlin) "柏林谍变" else "阿修罗") in labels())
                assertFalse("原路径" in labels())
                assertFalse(labels().any { it.contains("核对片名与配套文件，下一步") || it.contains("与正片或专属作品目录相符") })
                val titleView = contents().filterIsInstance<TextView>().single { it.tag == "flow_status_title" }
                val summaryView = contents().filterIsInstance<TextView>().single { it.tag == "flow_status_summary" }
                assertEquals("整理审核",titleView.text.toString())
                assertTrue(summaryView.text.toString().startsWith("已选 "))
                assertSame(titleView.parent,allWorks().parent)
                assertSame(titleView.parent.parent,summaryView.parent)
                assertTrue("目标路径" in labels())
                assertTrue(contents().any { it is android.widget.ImageView })
                fun renderStep(label: String) {
                    val decor = requireNotNull(dialog().window).decorView
                    fun px(n: Int) = activity.rexDp(n.toFloat()).toInt()
                    fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n), View.MeasureSpec.EXACTLY)
                    repeat(2) {
                        decor.measure(exact(320), exact(568))
                        decor.layout(0, 0, px(320), px(568))
                        decor.viewTreeObserver.dispatchOnPreDraw()
                    }
                    val ok = button()
                    val cancel = (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE)
                    val frame = android.graphics.Bitmap.createBitmap(decor.width, decor.height,
                        android.graphics.Bitmap.Config.ARGB_8888)
                    decor.draw(android.graphics.Canvas(frame))
                    val metrics = "$label ${ok.width}x${ok.height} cancel=${cancel.width}x${cancel.height} edges=${cancel.right},${ok.left}"
                    println("DiscoveryLayout $title $metrics")
                    assertEquals(label, ok.text.toString())
                    assertEquals("取消", cancel.text.toString())
                    assertEquals(cancel.textSize, ok.textSize, 0f)
                    assertTrue(metrics, ok.width >= px(48) && ok.paddingLeft == cancel.paddingLeft && ok.paddingRight == cancel.paddingRight && ok.height >= px(48))
                    assertTrue(metrics, cancel.width >= px(48) && cancel.height == ok.height)
                    assertEquals(metrics, px(8), ok.left - cancel.right)
                    assertTrue(metrics, cancel.left >= 0 && ok.right <= (ok.parent as View).width)
                    assertEquals(cancel.top + cancel.baseline, ok.top + ok.baseline)
                    assertEquals(1, ok.lineCount)
                    assertTrue(writes.isEmpty())
                    assertEquals(0, contentAttempts.get())
                }
                assertFalse("아수라" in labels())
                if ("下一步" in labels()) button().performClick()
                await { "确认整理" in labels() }
                expandWorkCards()
                val checks = contents().filterIsInstance<android.widget.CheckBox>()
                for (name in listOf("movie.nfo","poster.jpg","fanart.jpg"))
                    assertTrue(checks.single { it.contentDescription == "选择配套文件 · $name" }.isChecked)
                if (berlin || mode == "asuraTagged") renderStep("确认整理")
                assertTrue("/Media/Movies/$title" in labels())
                val primary = option("正片文件").parent.parent as ViewGroup
                val target = primary.tree().filterIsInstance<TextView>().single {
                    it.tag == "business_target_name" && it.text.endsWith(".mkv")
                }.text.toString()
                assertTrue(primary.tree().filterIsInstance<TextView>().any { it.text.toString() == "目标名称" })
                assertTrue(target.startsWith("$title - "))
                if (!berlin) assertEquals("$title - BluRay.1080p.H265.10bit.DTS.mkv", target)
                if (berlin || mode == "asuraTagged") {
                    val field = option(target)
                    assertTrue(field.lineCount > 1)
                    assertEquals(target.length, field.layout.getLineEnd(field.lineCount - 1))
                }
                for (label in listOf("海报","背景图","NFO")) {
                    val row = contents().filterIsInstance<TextView>().filter { it.text == label }
                        .map { it.parent as ViewGroup }
                        .single { node -> (0 until node.childCount).map(node::getChildAt).filterIsInstance<TextView>()
                            .any { it.tag == "business_action" && it.text.toString() in listOf("保留","待核实") } }
                    val action = row.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }.text.toString()
                    if (action == "待核实") {
                        assertFalse(button().isEnabled)
                        assertTrue("执行计划未核实" in labels())
                    } else assertEquals("保留", action)
                }
                dialog().cancel()
                assertTrue(writes.isEmpty())
                assertEquals(0,contentAttempts.get())
                panel.dispose()
                return
            }
            if (mode == "adam") {
                verify { MetadataCapabilityHost.searchMovie(MovieIdentity("黑亚当",0),"fixture") }
                if (sample.startsWith("[酷漫字幕组]")) {
                    verify { MetadataCapabilityHost.searchMovie(MovieIdentity("Black Adam",0),"fixture") }
                }
                assertTrue(labels().any { "已预选 1 项" in it })
                assertEquals(1,labels().count { it.startsWith("TMDB ID：") })
                assertTrue(contents().single { it.contentDescription == "展开详情" }.performClick())
                assertTrue(labels().containsAll(listOf("TMDB ID：436270","TMDB ID：12")))
                assertTrue(writes.isEmpty())
            } else {
                verify { MetadataCapabilityHost.searchMovie(any(),any()) }
                val card = option("TMDB ID：408620").parent.parent as View
                if (!card.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked) card.performClick()
                assertTrue(button().isEnabled)
                button().performClick()
                await { "确认整理" in labels() }
                assertTrue(labels().toString(),"阿修罗 (2016) {tmdb-408620} - BluRay.1080p.H265.10bit.DTS.mkv" in labels())
                assertEquals("movie.nfo",files.single { it.fid == "n" }.name)
                dialog().cancel()
                assertTrue(writes.isEmpty())
                panel.dispose()
                return
            }
            // Unknown items remain outside the reviewed ownership instead of
            // adding redundant disabled rows to the identity step.
            assertTrue("sup" in reads)
            if (mode == "adam") {
                val card = option("TMDB ID：436270").parent.parent as View
                if (!card.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked) card.performClick()
                assertTrue(button().isEnabled)
                button().performClick()
                await { "确认整理" in labels() }
                expandWorkCards()
                val checks = contents().filterIsInstance<android.widget.CheckBox>()
                assertEquals(1,checks.count { it.contentDescription?.toString()?.endsWith(".zh.srt") == true && it.isChecked })
                assertTrue(checks.single { it.contentDescription == "选择配套文件 · poster.jpg" }.isChecked)
                for (name in listOf("字幕组招募.jpg","unknown.jpg"))
                    assertTrue(checks.none { it.contentDescription == "选择配套文件 · $name" && it.isEnabled })
                assertTrue("黑亚当 (2022) {tmdb-436270} - $expectedSuffix.mkv" in labels())
                assertEquals(1, labels().count { it == "音频" })
                assertTrue(expectedAudio in labels())
                assertEquals(if ("BluRay" in expectedSuffix || "WEB" in expectedSuffix) 1 else 0,
                    labels().count { it == "片源" })
                assertTrue(writes.isEmpty())
                dialog().cancel()
                assertEquals(0, contentAttempts.get())
            } else option("取消").performClick()
            assertTrue(writes.isEmpty())
            assertEquals("work",files.single { it.fid == "film" }.parentFid)
            panel.dispose()
            return
        }
        if (mode.startsWith("scrape") || mode in setOf("media","batch","mixed","mixedExecute","batchTwoReady","return","titleMedia","titleBatch")) {
            panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
            fun select(name: String): View {
                fun control() = panel.view.tree().find { it.contentDescription == "选择资源：$name" }
                await { control() != null && !panel.isRunning() }
                return control()!!
            }
            (select("Movies").parent as View).performClick()
            (select(folder).parent as View).performClick()
            if (mode == "return" || mode.startsWith("scrape")) {
                select(finalName).performClick()
                val label = if (mode == "return") "下架" else "刮削"
                panel.selectedActions().single { it.label == label }.run()
                if (mode in setOf("scrapeAbsent","scrapeOld","scrapeDisabled","scrapeIncompatible")) {
                    await { "刮削预览失败" in labels() || "无法生成补全计划" in labels() }
                    assertTrue(labels().any { "Media Organizer" in it })
                    assertTrue(writes.isEmpty())
                    assertEquals(0,contentAttempts.get())
                    panel.dispose()
                    return
                }
                await { (if (mode == "return") "确认下架" else "确认刮削") in labels() }
                assertTrue(writes.isEmpty())
                if (mode == "scrapeCancel") {
                    dialog().cancel()
                    assertTrue(writes.isEmpty())
                    assertEquals(0,contentAttempts.get())
                    panel.dispose()
                    return
                }
                if (mode == "scrapeChanged") files.add(QuarkDriveEntry("late","poster.jpg",false,42L,null,"work"))
                if (mode == "scrapeReplace") {
                    openArtwork()
                    fun posterHeaderAction(): String {
                        val group = contents().filter { it.tag == "artwork_heading" }.first {
                            it.tree().filterIsInstance<TextView>().any { title -> title.text == "海报候选" }
                        }
                        return group.tree().filterIsInstance<TextView>().single { it.tag == "business_action" }.text.toString()
                    }
                    assertEquals("保留",posterHeaderAction())
                    val candidate = contents().filterIsInstance<TextView>().first { it.text.toString() == "点图片看大图，点此行选择" }
                    ((candidate.parent as View).parent as View).performClick()
                    assertEquals("替换",posterHeaderAction())
                    contents().filterIsInstance<TextView>().single { it.text == "完成" }.performClick()
                }
                button().performClick()
                await { !panel.isRunning() }
                if (mode == "return") {
                    assertEquals(listOf("move"),writes)
                    assertEquals("lib",files.single { it.fid=="work" }.parentFid)
                    assertEquals(4,files.count { it.parentFid=="work" })
                } else {
                    val expected = when (mode) {
                        "scrape" -> listOf("poster.jpg","fanart.jpg","movie.nfo")
                        "scrapeReplace" -> listOf("replace:Poster.PNG")
                        "scrapeNoImages" -> listOf("movie.nfo")
                        "scrapePartial" -> listOf("poster.jpg")
                        else -> emptyList()
                    }
                    assertEquals(expected,writes)
                    assertEquals("movies",files.single { it.fid=="work" }.parentFid)
                    assertEquals(finalName,files.single { it.fid=="film" }.name)
                    assertEquals("work",files.single { it.fid=="film" }.parentFid)
                    if (mode in setOf("scrapeRetain","scrapeReplace")) {
                        assertEquals("fanart.webp",files.single { it.fid=="oldF" }.name)
                        assertEquals("movie.nfo",files.single { it.fid=="oldN" }.name)
                    }
                    assertEquals(0,contentAttempts.get())
                }
                panel.dispose()
                return
            }
            assertLegacyOrganizerAbsent(panel.view)
            if (mode in setOf("batch","mixed","mixedExecute","batchTwoReady","titleBatch")) {
                select(finalName)
                panel.showMoreActions()
                contents().single { it.contentDescription == "批量整理" && it.isClickable }.performClick()
            } else {
                select(finalName).performClick()
                panel.organizeSelectedResources()
            }
            await { "下一步" in labels() || "确认整理" in labels() }
            if (mode in setOf("titleMedia", "titleBatch")) {
                await { "降临" in labels() }
                verifyBlueNamingAction()
                dialog().cancel()
                assertTrue(writes.isEmpty())
                assertEquals(0, contentAttempts.get())
                panel.dispose()
                return
            }
            if (mode in setOf("mixed","mixedExecute")) {
                assertTrue(labels().any { "源文件与作品夹身份不一致" in it })
                assertTrue(labels().any { it.startsWith("无匹配候选") })
                assertTrue(contents().none { it.contentDescription == "收起详情" })
                val dune = option("TMDB ID：841").parent.parent as View
                assertTrue(dune.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                assertTrue("TMDB ID：438631" !in labels())
                dune.tree().single { it.contentDescription == "展开详情" }.performClick()
                assertTrue("TMDB ID：438631" in labels())
                dune.performClick()
                assertTrue("请选择 TMDB 作品" in labels())
                assertTrue((option("TMDB ID：157336").parent.parent as View).tree()
                    .filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                assertTrue(labels().none { it == "排除此作品" || it == "取消排除" })
                assertTrue(contents().any { it.contentDescription == "展开详情" })
                assertTrue(contents().any { it.contentDescription == "收起详情" })
                await { button().isEnabled }
                button().performClick()
                await { "确认整理" in labels() }
                val currentPlan = requireNotNull(latestHierarchy)
                assertEquals(setOf(157336,movie.id),currentPlan.items.map { it.option.id }.toSet())
                assertTrue(currentPlan.items.none { it.source.file.name == "Dune.mkv" })
                val interstellarFolder = "Interstellar (2014) {tmdb-157336}"
                val displayedPath = "/Media/Movies/$interstellarFolder"
                assertTrue(labels().containsAll(listOf(displayedPath, "/Media/Movies/$folder")))
                assertTrue(button().isEnabled)
                assertTrue(writes.isEmpty())
                val interstellar = currentPlan.items.single { it.option.id == 157336 }
                assertEquals(displayedPath,interstellar.workPath)
                assertEquals(setOf("poster","background"),interstellar.assets.filter { !it.available }.mapNotNull { it.kind }.toSet())
                val frozen = HierarchyApproval.freeze(currentPlan,
                    currentPlan.items.filter { it.reason == null }.map { it.key }.toSet(),
                    currentPlan.items.flatMap { it.assets.filter { a -> a.available }.flatMap { a -> a.paths } }.toSet())
                assertTrue(frozen.steps.any { it.kind == WorkTransfer.Kind.TRANSFER && it.target == displayedPath })
                if (mode == "mixedExecute") {
                    button().performClick()
                    await { labels().any { it.startsWith("整理完成") } }
                    val destination = files.single { it.name == interstellarFolder && it.parentFid == "movies" }
                    assertEquals(destination.fid,files.single { it.fid == "extra0" }.parentFid)
                    assertEquals("$interstellarFolder.mkv",files.single { it.fid == "extra0" }.name)
                    assertEquals(3,files.count { it.fid.startsWith("extra") && it.parentFid == "media" })
                } else {
                    dialog().cancel()
                    assertTrue(writes.isEmpty())
                    assertEquals(4, files.count { it.fid.startsWith("extra") && it.parentFid == "media" })
                }
                panel.dispose()
                return
            }
            if (mode == "batchTwoReady") {
                val before = files.toList()
                if ("下一步" in labels()) button().performClick()
                await { "确认整理" in labels() }
                assertTrue(labels().containsAll(listOf("/Media/Movies/$folder",
                    "/Media/Movies/Interstellar (2014) {tmdb-157336}")))
                assertTrue(writes.isEmpty())
                button().performClick()
                await { "整理完成" in labels() }
                assertTrue(labels().containsAll(listOf("Arrival","年份：2016","Interstellar","年份：2014")))
                assertEquals(2, contents().count { it.tag == "organize_result_work" })
                assertEquals(2, contents().count { it.tag == "organize_result_location" })
                val toggles = contents().filter { it.tag == "organize_result_toggle" }
                val sections = contents().filter { it.tag == "organize_result_details" }
                assertEquals(2, toggles.size)
                assertEquals(2, sections.size)
                assertTrue(sections.all { it.visibility == View.GONE })
                toggles[0].performClick()
                assertEquals(View.VISIBLE, sections[0].visibility)
                assertEquals(View.GONE, sections[1].visibility)
                backLevel()
                toggles[1].performClick()
                assertEquals(View.GONE, sections[0].visibility)
                assertEquals(View.VISIBLE, sections[1].visibility)
                assertTrue("2 部电影 · 0 项更新" in labels())
                // The obsolete entry is absent, rather than merely not invoked.
                assertLegacyOrganizerAbsent(panel.view)
                assertEquals(before,files.toList())
                assertTrue(writes.isEmpty())
                panel.dispose()
                return
            }
            if ("下一步" in labels()) button().performClick()
            await { "确认整理" in labels() }
            button().performClick()
            await { "整理完成" in labels() }
            assertEquals(setOf("poster.jpg", "fanart.jpg", "movie.nfo"), writes.toSet())
            assertTrue(files.any { it.fid == "film" && it.parentFid == "work" && it.name == finalName })
            assertFalse(MediaOrganizerProvider::class.java.declaredMethods.any { it.name == "publishMovie" })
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
        if (mode == "protected") {
            await { "上架预览失败" in labels() || "流程已停止" in labels() }
            assertTrue(writes.isEmpty())
            panel.dispose()
            return
        }
        await { "下一步" in labels() || "确认上架" in labels() }
        assertFalse(labels().any { it.contains("Media Intelligence · 文件名推断") || it.contains("命名建议") })
        if (!raw.contains("{tmdb-") && "下一步" in labels()) {
            if (contents().none { it is EditText }) {
                val top = option("TMDB ID：${movie.id}").parent.parent as View
                assertTrue(top.tree().filterIsInstance<android.widget.CompoundButton>().single().isChecked)
                assertTrue(top.performClick())
                assertFalse(button().isEnabled)
            }
            contents().filterIsInstance<EditText>().single().setText("Arrival")
            contents().first { it.contentDescription == "搜索 TMDB" }.performClick()
            await { "TMDB ID：${movie.id}" in labels() && contents().any {
                it.contentDescription == "搜索 TMDB" && it.isEnabled } }
            fun candidateCard(): View = option("TMDB ID：${movie.id}").parent.parent as View
            fun indicator() = candidateCard().tree().filterIsInstance<android.widget.CompoundButton>().single()
            if (!indicator().isChecked) candidateCard().performClick()
            await { button().isEnabled && indicator().isChecked }
        } else verify(exactly = 0) { MetadataCapabilityHost.searchMovie(any(), any()) }
        if (mode == "titlePublish") {
            await { "降临" in labels() }
            verifyBlueNamingAction()
            dialog().cancel()
            assertTrue(writes.isEmpty())
            assertEquals(0, contentAttempts.get())
            panel.dispose()
            return
        }
        if ("下一步" in labels()) {
            assertTrue(button().isEnabled)
            button().performClick()
        }
        await { "确认上架" in labels() }
        if (mode == "lateMark") {
            files[filmIndex] = files[filmIndex].copy(name = "[受限] " + raw)
            button().performClick()
            await { "上架未完成" in labels() }
            assertTrue(labels().any { "目录或文件已变化" in it })
            assertTrue("重新审核" in labels())
            assertTrue(writes.isEmpty())
            panel.dispose()
            return
        }
        assertTrue(writes.isEmpty())
        if (existing || mode == "conflict") {
            val before = files.toList()
            assertFalse(button().isEnabled)
            assertTrue(labels().any { "同名冲突" in it || "目标已有相同作品 ID" in it || "目标已占用" in it || "目标目录已存在" in it || "已有文件编号重叠" in it })
            dialog().cancel()
            assertTrue(writes.isEmpty())
            assertEquals(before,files.toList())
        } else {
            check(contents().any { it.tag == "business_target_name" && it.contentDescription == "/Media/Movies/$folder/$finalName" })
            check(labels().any { "movie.nfo" in it.lowercase() })
            assertTrue(button().isEnabled)
            if (mode in setOf("cancel","stop")) {
                dialog().cancel()
                assertTrue(writes.isEmpty())
            } else if (mode in setOf("lateImage","lateNfo")) {
                val before = files.toList()
                files.add(QuarkDriveEntry("lateWork",folder,true,null,null,"movies"))
                files.add(QuarkDriveEntry("late",if (mode == "lateImage") "poster.jpg" else "movie.nfo",
                    false,77L,null,"lateWork"))
                button().performClick()
                await { "上架未完成" in labels() }
                assertTrue(labels().any { "目录或文件已变化" in it })
                assertTrue(labels().any { "重新审核" in it })
                assertTrue(writes.isEmpty())
                assertEquals(before,files.filterNot { it.fid in setOf("late","lateWork") })
            } else {
                button().performClick()
                await { "上架完成" in labels() || "上架未完成" in labels() || "作品目录审核" in labels() }
                assertFalse("作品目录审核" in labels())
                when(mode) {
                    "pending" -> {
                        assertTrue(labels().any { "未核实" in it })
                        assertEquals(listOf(folder,"move"),writes)
                    }
                    "partial" -> {
                        assertTrue("上架未完成" in labels())
                        assertTrue(labels().any { "测试上传失败" in it && "原因" in it })
                        assertEquals("lib",files.single { it.fid=="work" }.parentFid)
                        assertFalse(files.any { it.name=="movie.nfo" })
                    }
                    else -> {
                        assertTrue("上架完成" in labels())
                        assertEquals(listOf(folder,"move",finalName,"fanart.jpg","poster.jpg","movie.nfo","move"),writes)
                        assertEquals("movies",files.single { it.fid=="work" }.parentFid)
                        assertEquals(setOf(finalName,"poster.jpg","fanart.jpg","movie.nfo"),
                            files.filter { it.parentFid=="work" }.map { it.name }.toSet())
                    }
                }
            }
        }
        assertEquals(0,contentAttempts.get())
        panel.dispose()
    }
    @Test fun publishWithSignedVersion() = exercise(true,true,"publishVersion")
    private var expectedSuffix = "WEB.1080p.H265.10bit.DDP5.1-Atmos"
    private var expectedAudio = "DDP5.1-Atmos"

    @Test fun reviewCompoundSourceAndLosslessAudio() {
        sample = "[黑亚当][Black.Adam][1080p.BluRay.Remux.AVC.DTS-HD.MA.6.1].mkv"
        expectedSuffix = "BluRay-REMUX.1080p.H264.DTS-HD-MA6.1"
        expectedAudio = "DTS-HD-MA6.1"
        exercise(true,false,"adam")
    }

    @Test fun reviewMultipleAudioOnOneLine() {
        sample = "[黑亚当][Black.Adam][HD2160P.X265.10Bit.AC3.DDP5.1.Mandarin&English.CHS-ENG].mkv"
        expectedSuffix = "2160p.H265.10bit.AC3.DDP5.1"
        expectedAudio = "AC3、DDP5.1"
        exercise(true,false,"adam")
    }

    @Test fun yearlessFolderReview() = exercise(true,false,"adam")
    @Config(qualifiers = "w320dp-h568dp-night")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun berlinTaggedFolder() = exercise(true,false,"berlinTagged")
    @Config(qualifiers = "w320dp-h568dp-notnight")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun asuraTaggedFolder() = exercise(true,false,"asuraTagged")
    @Test fun asuraTaggedFile() = exercise(true,false,"asuraTaggedFile")
    @Test fun asuraFolderWithNfo() = exercise(true,false,"asuraFolder")
    @Test fun asuraFileWithNfo() = exercise(true,false,"asuraFile")
    @Test fun liveReturnWithoutPublicationHistory() = exercise(true,false,"return")
    @Test fun scrapeOnlySuppliesMissing() = exercise(true,false,"scrape")
    @Test fun scrapeRetainsExisting() = exercise(true,false,"scrapeRetain")
    @Test fun scrapeExplicitPosterReplace() = exercise(true,false,"scrapeReplace")
    @Test fun scrapeNoTmdbImages() = exercise(true,false,"scrapeNoImages")
    @Test fun scrapeChangedDirectoryStops() = exercise(true,false,"scrapeChanged")
    @Test fun scrapeCancelledReviewDoesNotWrite() = exercise(true,false,"scrapeCancel")
    @Test fun scrapePartialResults() = exercise(true,false,"scrapePartial")
    @Test fun scrapeMissingPlugin() = exercise(true,false,"scrapeAbsent")
    @Test fun scrapeOldPlugin() = exercise(true,false,"scrapeOld")
    @Test fun scrapeDisabledPlugin() = exercise(true,false,"scrapeDisabled")
    @Test fun scrapeIncompatiblePlugin() = exercise(true,false,"scrapeIncompatible")

    /** Actual production Media workbench menu -> manual category buttons -> confirmation.
     * All cloud access is the injected metadata-only fake; no real create request. */
    private fun categoryCreation(series: Boolean, mode: String) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = com.rexmee.app.storage.ExtensionPackageStore(java.io.File(activity.cacheDir, "category-$mode"))
        val name = if (series) "TV Shows" else "Movies"
        files.removeAll { it.parentFid == "media" }
        files.add(QuarkDriveEntry("unrelated","Other",true,null,null,"media"))
        if (mode in setOf("exists","fileConflict","caseConflict")) {
            files.add(QuarkDriveEntry("existing",if (mode == "caseConflict") name.lowercase() else name,
                mode != "fileConflict",null,null,"media"))
        }
        val pkg = if (mode == "old") java.io.File("../tests/fixtures/plugins/MediaOrganizer/1.4.0/MediaOrganizer.rxp")
            else java.io.File("../../plugins/metadata/MediaOrganizer.rxp")
        val installed = pkg.inputStream().use { store.install(store.preview(it), approvePublisher=true) }
        store.setEnabled(installed.manifest.id,true)
        val plugin = UnifiedPluginEntry(PluginFamily.EXTENSION,installed.manifest.id,installed.manifest.name,
            installed.manifest.version,mode != "disabled",publisherFingerprint=installed.publisherFingerprint,
            capabilities=installed.manifest.capabilities.map { UnifiedPluginCapability(it.id,it.version) })
        val driveStore = com.rexmee.app.storage.DrivePluginStore(activity)
        val driveBytes = java.io.File("../../plugins/drives/Quark.rxp").readBytes()
        val driveHash = ExtensionPackageInspector.sha256(driveBytes)
        val driveSpec = driveStore.preview(driveBytes.inputStream(),driveHash).first
        driveStore.install(driveSpec,driveBytes,driveHash)
        val drive = UnifiedPluginEntry(PluginFamily.DRIVE,"quark",driveSpec.name,driveSpec.version,mode != "driveDisabled",
            capabilities=driveSpec.capabilities.map { LegacyPluginCapabilities.drive(it.name) })
        var entries = listOf(plugin,drive).filterNot {
            mode == "absent" && it == plugin || mode == "driveAbsent" && it == drive
        }
        val dispatch = HostCapabilityDispatcher({UnifiedPluginRegistry(entries)},
            { if (it.family == PluginFamily.EXTENSION) installed.packageHash else driveHash })
            .let { if (mode in setOf("permission","permissionAfter")) spyk(it) else it }
        if (mode == "permission") every { dispatch.begin(match { it.capability.id == "drive.folder.create" }) } throws
            HostDispatchException(HostDispatchError.PERMISSION_DENIED,"缺少授权")
        var strictIncomplete = false
        val fakeReader: (String,Int,String?,String?) -> QuarkDrivePage = { id,page,cookie,agent ->
            if (strictIncomplete && id == "media") QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ,
                emptyList(),total=1,hasMore=false,reliableForCleanup=false)
            else reader(id,page,cookie,agent)
        }
        val provider = MediaOrganizerProvider(store,dispatch,fakeReader) { parent,target,_,_ ->
            assertEquals("media",parent)
            assertEquals(name,target)
            writes.add("$parent/$target")
            if (mode == "unknown") throw IllegalStateException("timeout")
            if (mode != "unverified") files.add(QuarkDriveEntry("created",target,true,null,null,
                if (mode == "wrongParent") "lib" else parent))
        }
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(false),readFolder=reader,
            onParseFilename={ error("分类创建不读取片名") },onCheckConflicts=conflicts,mediaOrganizer=provider)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        await { !panel.isRunning() && reads.contains("media") }
        panel.showMoreActions()
        contents().single { it.contentDescription == "创建标准分类目录" }.performClick()
        val target = panel.view.tree().filterIsInstance<android.widget.Button>().single {
            it.text.toString() == "创建标准 $name 分类目录"
        }
        val categoryButtons = (target.parent as View).tree().filterIsInstance<android.widget.Button>()
        assertEquals(setOf("创建标准 Movies 分类目录","创建标准 TV Shows 分类目录"),
            categoryButtons.map { it.text.toString() }.toSet())
        assertEquals(2, categoryButtons.size)
        assertTrue(categoryButtons.all { it.isEnabled })
        assertLegacyOrganizerAbsent(panel.view)
        if (mode == "incomplete") strictIncomplete = true
        if (mode == "rootBefore") {
            files.removeAll { it.fid == "media" }
            files.add(QuarkDriveEntry("newRoot","Media",true,null,null,"0"))
        }
        target.performClick()
        await { !panel.isRunning() && currentDialog()?.isShowing == true }
        val blocked = mode in setOf("exists","fileConflict","caseConflict","absent","disabled","old",
            "driveAbsent","driveDisabled","permission","incomplete","rootBefore")
        if (blocked) {
            assertFalse(labels().contains("确认创建"))
            assertTrue(labels().any { it.contains(if (mode=="exists") "已存在" else
                if (mode in setOf("fileConflict","caseConflict")) "冲突" else "无法预览分类创建") })
        } else {
            assertTrue(labels().any { it.contains("/Media/$name") })
            assertTrue(writes.isEmpty())
            if (mode == "cancel") {
                (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                assertTrue(writes.isEmpty())
                panel.dispose()
                return
            }
            when (mode) {
                "rootAfter" -> {
                    files.removeAll { it.fid == "media" }
                    files.add(QuarkDriveEntry("newRoot","Media",true,null,null,"0"))
                }
                "directoryAfter" -> files.add(QuarkDriveEntry("late",name,true,null,null,"media"))
                "incompleteAfter" -> strictIncomplete = true
                "disabledAfter" -> entries = listOf(plugin.copy(enabled=false),drive)
                "permissionAfter" -> every { dispatch.begin(match { it.capability.id == "drive.folder.create" }) } throws
                    HostDispatchException(HostDispatchError.PERMISSION_DENIED,"缺少授权")
            }
            button().performClick()
            await { !panel.isRunning() && currentDialog()?.isShowing == true &&
                labels().none { it == "确认创建" } }
            val once = mode in setOf("success","unknown","unverified","wrongParent")
            assertEquals(if (once) listOf("media/$name") else emptyList<String>(),writes)
            assertEquals(mode == "success",labels().any { it.contains("已创建并核实") })
            if (mode in setOf("unknown","unverified","wrongParent"))
                assertTrue(labels().any { it.contains("不会自动重试") })
        }
        if (blocked) assertTrue(writes.isEmpty())
        currentDialog()?.dismiss()
        assertEquals(0,contentAttempts.get())
        assertTrue(reads.all { it in setOf("0","media","newRoot") })
        panel.dispose()
    }

    @Test fun categoryMoviesSuccess() = categoryCreation(false,"success")
    @Test fun categoryShowsSuccess() = categoryCreation(true,"success")
    @Test fun categoryMoviesExists() = categoryCreation(false,"exists")
    @Test fun categoryShowsExists() = categoryCreation(true,"exists")
    @Test fun categoryMoviesFileConflict() = categoryCreation(false,"fileConflict")
    @Test fun categoryShowsFileConflict() = categoryCreation(true,"fileConflict")
    @Test fun categoryMoviesCaseConflict() = categoryCreation(false,"caseConflict")
    @Test fun categoryShowsCaseConflict() = categoryCreation(true,"caseConflict")
    @Test fun categoryMoviesAbsent() = categoryCreation(false,"absent")
    @Test fun categoryShowsAbsent() = categoryCreation(true,"absent")
    @Test fun categoryMoviesDisabled() = categoryCreation(false,"disabled")
    @Test fun categoryShowsDisabled() = categoryCreation(true,"disabled")
    @Test fun categoryMoviesOld() = categoryCreation(false,"old")
    @Test fun categoryShowsOld() = categoryCreation(true,"old")
    @Test fun categoryMoviesDriveAbsent() = categoryCreation(false,"driveAbsent")
    @Test fun categoryShowsDriveAbsent() = categoryCreation(true,"driveAbsent")
    @Test fun categoryMoviesDriveDisabled() = categoryCreation(false,"driveDisabled")
    @Test fun categoryShowsDriveDisabled() = categoryCreation(true,"driveDisabled")
    @Test fun categoryMoviesPermission() = categoryCreation(false,"permission")
    @Test fun categoryShowsPermission() = categoryCreation(true,"permission")
    @Test fun categoryMoviesCancel() = categoryCreation(false,"cancel")
    @Test fun categoryShowsCancel() = categoryCreation(true,"cancel")
    @Test fun categoryMoviesIncomplete() = categoryCreation(false,"incomplete")
    @Test fun categoryShowsIncomplete() = categoryCreation(true,"incomplete")
    @Test fun categoryMoviesRootBefore() = categoryCreation(false,"rootBefore")
    @Test fun categoryShowsRootBefore() = categoryCreation(true,"rootBefore")
    @Test fun categoryMoviesRootAfter() = categoryCreation(false,"rootAfter")
    @Test fun categoryShowsRootAfter() = categoryCreation(true,"rootAfter")
    @Test fun categoryMoviesDirectoryAfter() = categoryCreation(false,"directoryAfter")
    @Test fun categoryShowsDirectoryAfter() = categoryCreation(true,"directoryAfter")
    @Test fun categoryMoviesIncompleteAfter() = categoryCreation(false,"incompleteAfter")
    @Test fun categoryShowsIncompleteAfter() = categoryCreation(true,"incompleteAfter")
    @Test fun categoryMoviesDisabledAfter() = categoryCreation(false,"disabledAfter")
    @Test fun categoryShowsDisabledAfter() = categoryCreation(true,"disabledAfter")
    @Test fun categoryMoviesPermissionAfter() = categoryCreation(false,"permissionAfter")
    @Test fun categoryShowsPermissionAfter() = categoryCreation(true,"permissionAfter")
    @Test fun categoryMoviesUnknown() = categoryCreation(false,"unknown")
    @Test fun categoryShowsUnknown() = categoryCreation(true,"unknown")
    @Test fun categoryMoviesUnverified() = categoryCreation(false,"unverified")
    @Test fun categoryShowsUnverified() = categoryCreation(true,"unverified")
    @Test fun categoryMoviesWrongParent() = categoryCreation(false,"wrongParent")
    @Test fun categoryShowsWrongParent() = categoryCreation(true,"wrongParent")

    @Test fun approvedBatchArtworkChoiceIsNotAWorkTransferSupplyStep() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get().applicationContext
        val pkg = java.io.File("../../plugins/metadata/MediaOrganizer.rxp")
        val signedRules = java.util.zip.ZipFile(pkg).use { zip ->
            val manifest = JSONObject(zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().use { it.readText() })
            assertEquals("1.18.0",manifest.getString("version"))
            val recipe = zip.getInputStream(zip.getEntry("rules/publication.json")).bufferedReader().use { it.readText() }
            val work = JSONObject(recipe).getJSONObject("work")
            assertFalse(work.getBoolean("overwrite"))
            assertFalse(work.getBoolean("delete"))
            MediaOrganizerRules.parse(recipe,ExtensionPackageInspector.sha256(pkg.readBytes()))
        }
        files.removeAll { it.fid == "film" }
        files.add(QuarkDriveEntry("work",folder,true,null,null,"movies"))
        files.add(QuarkDriveEntry("film",finalName,false,source.size,null,"work"))
        listOf("poster.jpg","fanart.jpg","movie.nfo").forEachIndexed { i, name ->
            files.add(QuarkDriveEntry("asset$i",name,false,42L,null,"work"))
        }
        val file = source.copy(area="Media",parentFid="work",path="/Media/Movies/$folder/$finalName",name=finalName)
        val scan = readMovieScope(file,WorkTransfer.Action.ORGANIZE,folder,"fixture","fixture",reader,officialBusiness(signedRules.packageHash)) { false }
        val naming = ScrapeReadyMovieName(folder,finalName,null,movie.id,finalName,packageHash="fixture")
        val companions = officialBusiness().companions.candidates(scan.media,file).filter { it.selectable }.map {
            MediaCompanionSelection(it.source,officialBusiness().companions.targetName(finalName,it),it.kind)
        }
        assertEquals(3, companions.size)
        val chosen = TmdbArtworkChoice("/approved-poster.jpg","en",500,750,1,8.0)
        val details = TmdbMovieMetadata(movie.id,"Arrival","Arrival","plot",2016,"2016-11-11",8.0,116,"",
            emptyList(),emptyList(),emptyList(),null,"https://fixture.invalid/default.jpg",null)
        val approved = MediaAutoItem(file,"Arrival",2016,movie.id,null,"Arrival",companions=companions,
            scrape=details,gallery=TmdbArtworkGallery(listOf(chosen),emptyList()),
            selectedPosterUrl=chosen.originalUrl,approvedNaming=naming)
        mockkObject(MediaScrapeNaming,QuarkDriveBrowser,QuarkSidecarReplacement)
        every { MediaScrapeNaming.requireCurrent(any()) } just Runs
        every { QuarkDriveBrowser.listFolder(any(),any(),any(),any()) } answers {
            reader(firstArg(),secondArg(),thirdArg(),arg(3))
        }
        every { QuarkSidecarReplacement.replaceApproved(any(),any(),any(),any(),any(),any(),any(),any()) } returns
            ScrapeUploadResult(false,"Fixture intercepted before write")
        val before = files.toList()
        val session = WorkSession(signedRules,officialBusiness(signedRules.packageHash),officialAssets(signedRules.packageHash),officialPreview(signedRules.packageHash),1L,1L,"fixture","fixture",{ scan },conflicts,
            { })
        val plan = requireNotNull(session.review(file,WorkTransfer.Action.ORGANIZE,approved)).plan
        assertTrue(plan.steps.isEmpty())
        // This is the same completion call following each movie in the existing batch.
        // The replacement request is intercepted before any actual mutation or bytes read.
        val completion = session.executeBatch(ctx,listOf(requireNotNull(
            session.review(file,WorkTransfer.Action.ORGANIZE,approved))),{false},{})
        assertTrue(completion.message.contains("同名图片替换结果未核实"))
        verify(exactly=1) { QuarkSidecarReplacement.replaceApproved(any(),any(),eq(file),
            match { it.fid == "asset0" },eq(chosen.originalUrl),any(),any(),any()) }
        assertEquals(before,files.toList())
        assertTrue(writes.isEmpty())
    }

    @Test fun asuraWholeFolderMovesToMovies() = organizePlacement("dedicated")
    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun organizeResultLongPathOnSmallDarkScreen() = organizePlacement("dedicated", true, true)
    @Test @Config(qualifiers = "w320dp-h568dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun organizeResultLongPathOnSmallLightScreen() = organizePlacement("dedicated", false, true)
    @Test fun asuraMixedFolderKeepsUnrelatedFiles() = organizePlacement("mixed")
    @Test fun asuraAlreadyInMoviesIsNoOp() = organizePlacement("ready")
    @Test fun asuraConfirmedDestinationConflictDoesNotWrite() = organizePlacement("conflict")
    @Test fun asuraReviewCancelDoesNotWrite() = organizePlacement("cancel")
    @Test fun failedOrganizeResultShowsUnverifiedReasonImmediately() = organizePlacement("failedTransfer")
    @Test fun twoWorksInSameSourceUseFrozenPlansAndApprovedSubtitle() = organizePlacement("sameSource")
    @Test fun batchStopAfterFirstVerifiedMoveRetainsItsResult() = organizePlacement("cancelAfterFirst")
    @Test fun missingMoviesUsesOneReviewedCategoryCreation() = organizePlacement("missingCategory")
    @Test fun explicitArtworkSelectionReplacesOnlyReviewedFile() = organizePlacement("artwork")

    /** Actual selected/overflow UI entry, installed official signed rule package,
     * complete fake directory listings and the real WorkSession -> WorkTransfer
     * adapter. Every cloud mutation is intercepted and applied to the fake graph. */
    @Test fun movieAliasesShowBothOriginalsAndOnlyUniqueVersionCanProceed() = organizePlacement("aliases")
    @Test fun movieAliasCannotReplaceTargetOwnedByAnotherId() = organizePlacement("aliasOccupied")

    private fun organizePlacement(mode: String, dark: Boolean = false, longPath: Boolean = false) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(if (dark) com.rexmee.app.R.style.RexMeeThemeDark else com.rexmee.app.R.style.RexMeeThemeLight)
        val asuraTitle = if (longPath) "阿修罗一段漫长而遥远的旅程穿越山川与星空归来" else "阿修罗"
        val ctx = activity.applicationContext
        val organizer = signedOrganizer(ctx)
        val asura = "$asuraTitle (2016) {tmdb-408620}"
        val aliasCase = mode == "aliases" || mode == "aliasOccupied"
        val asuraName = if (aliasCase) "$asura - 1080p.x265.mkv" else "$asura.mkv"
        val alternate = "$asura - 1080p.HEVC.mkv"
        val high = "$asura - 2160p.HEVC.mkv"
        val normalized = "$asura - 1080p.H265.mkv"
        val interstellar = "Interstellar (2014) {tmdb-157336}"
        val sameSource = mode in setOf("sameSource","cancelAfterFirst","missingCategory")
        val inMovies = mode == "ready" || mode == "artwork"
        val sourceDir = if (sameSource || aliasCase) "Raw" else asura
        files.removeAll { it.fid == "film" || mode == "missingCategory" && it.fid == "movies" }
        files.add(QuarkDriveEntry("original",sourceDir,true,null,null,if(inMovies) "movies" else "media"))
        files.add(QuarkDriveEntry("a",asuraName,false,100L,null,"original"))
        if (aliasCase) {
            if (mode == "aliases") {
                files.add(QuarkDriveEntry("b",alternate,false,100L,null,"original"))
                files.add(QuarkDriveEntry("c",high,false,300L,null,"original"))
                files.add(QuarkDriveEntry("subb",alternate.removeSuffix(".mkv")+".en.srt",false,19L,null,"original"))
            } else {
                files.add(QuarkDriveEntry("occupied",asura,true,null,null,"movies"))
                files.add(QuarkDriveEntry("owner",normalized,false,70L,null,"occupied"))
            }
            files.add(QuarkDriveEntry("suba",asuraName.removeSuffix(".mkv")+".en.srt",false,18L,null,"original"))
        } else if (sameSource) {
            files.add(QuarkDriveEntry("b","$interstellar.mkv",false,200L,null,"original"))
            files.add(QuarkDriveEntry("subtitle","$asura.srt",false,10L,null,"original"))
        } else {
            for (name in listOf("poster.jpg","fanart.jpg","movie.nfo"))
                files.add(QuarkDriveEntry("asset-" + name.replace(Regex("[^A-Za-z0-9_-]"),"_"),name,false,42L,null,"original"))
            if (mode == "mixed") files.add(QuarkDriveEntry("unknown","readme.txt",false,20L,null,"original"))
        }
        if (mode == "conflict") files.add(QuarkDriveEntry("occupied",asura,true,null,null,"movies"))
        mockkObject(LibraryResourcePolicy,MetadataCapabilityHost,QuarkDriveBrowser,QuarkFileMove,
            QuarkScrapeAssetUploader,MediaScrapeNaming,QuarkSidecarReplacement)
        mockkObject(QuarkMovieOrganizer,recordPrivateCalls=true)
        mockkConstructor(DiscoverySettingsStore::class)
        every { anyConstructed<DiscoverySettingsStore>().token() } returns "fixture"
        every { LibraryResourcePolicy.rules(any()) } returns rules
        every { MetadataCapabilityHost.movieDetail(any(),any()) } answers {
            val id = firstArg<Int>()
            val title = if (id == 408620) asuraTitle else "Interstellar"
            TmdbMovieMetadata(id,title,title,"plot",if(id==408620)2016 else 2014,"",8.0,116,"",
                emptyList(),emptyList(),emptyList(),null,null,null)
        }
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
        every { MetadataCapabilityHost.searchMovie(any(),any()) } throws AssertionError("Tagged identity should bypass search")
        val chosen = TmdbArtworkChoice("/approved-poster.jpg","zh",500,750,1,8.0)
        every { MetadataCapabilityHost.movieImages(any(),any()) } returns TmdbArtworkGallery(listOf(chosen),emptyList())
        every { MetadataCapabilityHost.downloadImage(eq(chosen.originalUrl)) } returns byteArrayOf(1,2,3)
        every { MediaScrapeNaming.propose(any(),any(),any(),any()) } answers {
            val id = arg<Int>(3)
            val target = if (id == 408620) asura else interstellar
            ScrapeReadyMovieName(target,"$target.mkv",null,id,firstArg(),packageHash="fixture")
        }
        every { MediaScrapeNaming.requireCurrent(any()) } just Runs
        val checkTargets = if (!aliasCase) conflicts else {
            val store = com.rexmee.app.storage.ExtensionPackageStore(java.io.File(ctx.cacheDir,"names-$mode"))
            fun install(name: String) = store.install(java.io.File("../../plugins/metadata/$name.rxp")
                .inputStream().use { store.preview(it) },true).also { store.setEnabled(it.manifest.id,true) }
            val mi = install("MediaIntelligence")
            val occ = install("OrganizeConflictCheck")
            every { MediaScrapeNaming.propose(any(),any(),any(),any()) } answers {
                store.runMovieNaming(mi.manifest.id,firstArg(),secondArg(),thirdArg(),arg(3))
            }
            every { MediaScrapeNaming.requireCurrent(any()) } answers {
                require(firstArg<ScrapeReadyMovieName>().packageHash == mi.packageHash)
            }
            val signedCheck: PublicationConflicts = { targets,area ->
                store.runOrganizeConflictCheck(targets,area,occ.packageHash)
            }
            signedCheck
        }
        every { QuarkDriveBrowser.listFolder(any(),any(),any(),any()) } answers {
            reader(firstArg(),secondArg(),thirdArg(),arg(3))
        }
        every { QuarkMovieOrganizer.renameOne(any(),any(),any(),any()) } answers {
            val fid=firstArg<String>();val name=secondArg<String>()
            writes.add("rename:$fid:$name")
            val i=files.indexOfFirst { it.fid==fid }
            files[i]=files[i].copy(name=name)
        }
        every { QuarkMovieOrganizer.createOne(any(),any(),any(),any()) } answers {
            val parent=firstArg<String>();val name=secondArg<String>()
            writes.add("create:$parent:$name")
            files.add(QuarkDriveEntry(if(name=="Movies" && parent=="media") "movies" else "created-"+writes.size,
                name,true,null,null,parent))
        }
        val firstTransfer = java.util.concurrent.atomic.AtomicBoolean()
        val releaseTransfer = java.util.concurrent.Semaphore(0)
        every { QuarkFileMove.moveAndWait(any(),any(),any(),any()) } answers {
            val fid = firstArg<String>()
            val target = secondArg<String>()
            writes.add("move:$fid:$target")
            if (mode == "failedTransfer" && target == "movies") return@answers "模拟移动失败"
            val i = files.indexOfFirst { it.fid == fid }
            files[i] = files[i].copy(parentFid=target)
            if (mode == "cancelAfterFirst" && target == "movies" && firstTransfer.compareAndSet(false,true))
                check(releaseTransfer.tryAcquire(12,java.util.concurrent.TimeUnit.SECONDS))
            ""
        }
        every { QuarkScrapeAssetUploader.uploadApproved(any(),any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val target = arg<ScannedCloudItem>(2)
            val name = arg<String>(3)
            check(ReviewedStagedSupply.accepts(target,name))
            check(target.path.startsWith("/Media/") && !target.path.startsWith("/Media/Movies/"))
            writes.add("supply:${target.fid}:$name")
            files.add(QuarkDriveEntry("asset-${writes.size}",name,false,arg<ByteArray>(4).size.toLong(),null,target.fid))
            ScrapeUploadResult(true,"verified",files.last().fid,files.last().sizeBytes)
        }
        every { QuarkSidecarReplacement.replaceApproved(any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val asset = arg<ScannedCloudItem>(3)
            assertEquals("asset-poster_jpg",asset.fid)
            assertEquals(chosen.originalUrl,arg<String>(4))
            writes.add("replace:${asset.fid}")
            files.removeAll { it.fid == asset.fid }
            files.add(QuarkDriveEntry("new-poster",asset.name,false,65L,null,asset.parentFid))
            ScrapeUploadResult(true,"verified",files.last().fid,files.last().sizeBytes)
        }
        bindQueueMutationFixture(false)
        every { QuarkSidecarReplacement.replacePlanned(any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val area = secondArg<ScannedArea>()
            val approval = arg<HierarchyApproval>(2)
            val step = arg<HierarchyStep>(3)
            assertTrue(approval.steps.any { it === step })
            val material = requireNotNull(step.asset)
            assertEquals(chosen.originalUrl,material.url)
            val old = area.entries.single { it.fid == requireNotNull(material.replace).fid && it.path == step.target }
            assertEquals("asset-poster_jpg",old.fid)
            writes.add("replace:${old.fid}")
            files.removeAll { it.fid == old.fid }
            files.add(QuarkDriveEntry("new-poster",old.name,false,65L,null,old.parentFid))
            QuarkMoveGate.active = true
            QuarkMoveGate.active = false
            ScrapeUploadResult(true,"verified","new-poster",65L)
        }
        every { QuarkScrapeAssetUploader.uploadPlanned(any(),any(),any(),any(),any(),any(),any(),any(),any()) } answers {
            val target = arg<ScannedCloudItem>(2)
            val approval = arg<HierarchyApproval>(3)
            val step = arg<HierarchyStep>(4)
            val data = arg<ByteArray>(5)
            assertTrue(approval.steps.any { it === step })
            assertEquals(target.path,step.parent)
            assertTrue(step.reviewedTarget in requireNotNull(step.asset).paths)
            assertTrue(target.path.startsWith("/Media/") && !target.path.startsWith("/Media/Movies/"))
            assertTrue(step.stagedFolderId == target.fid || step.createdSource == target.path)
            writes.add("supply:${target.fid}:${step.name}")
            val id = "asset-${writes.size}"
            files.add(QuarkDriveEntry(id,step.name,false,data.size.toLong(),null,target.fid))
            QuarkMoveGate.active = true
            QuarkMoveGate.active = false
            ScrapeUploadResult(true,"verified",id,data.size.toLong())
        }
        val before = files.toList()
        val panel = OrganizeWorkbenchPanel(activity,RexMeeColors.forDark(dark),readFolder=reader,
            onParseFilename={ error("Tagged fixture: no fallback filename search") },
            onCheckConflicts=checkTargets,mediaOrganizer=organizer)
        activity.setContentView(panel.view)
        panel.view.tree().first { it.contentDescription == "Media，进入资源库" }.performClick()
        fun control(name:String): View {
            fun row()=panel.view.tree().find { it.contentDescription == "选择资源：$name" }
            await { row()!=null && !panel.isRunning() }
            return row()!!
        }
        if (inMovies) (control("Movies").parent as View).performClick()
        (control(sourceDir).parent as View).performClick()
        assertLegacyOrganizerAbsent(panel.view)
        if (mode == "aliases") {
            listOf(asuraName,alternate,high).forEach { control(it).performClick() }
            panel.selectedActions().single { it.label == "整理" }.run()
        } else if (sameSource) {
            control(asuraName).performClick()
            control("$interstellar.mkv").performClick()
            panel.selectedActions().single { it.label == "整理" }.run()
        } else {
            control(asuraName).performClick()
            panel.selectedActions().single { it.label == "整理" }.run()
        }
        await { "下一步" in labels() || "确认整理" in labels() }
        if ("下一步" in labels()) button().performClick()
        await { "确认整理" in labels() }
        assertTrue("/Media/Movies/$asura" in labels())
        assertTrue(asuraName in labels())
        assertEquals(before,files.toList())
        assertTrue(writes.isEmpty())
        if (aliasCase) {
            val target = "/Media/Movies/$asura/$normalized"
            if (mode == "aliases") {
                assertTrue(labels().toString(),listOf(asuraName,alternate,high).all { it in labels() })
                assertEquals(2,labels().count { "编号重复或版本不明确" in it })
                assertTrue(labels().any { "$asura - 2160p.H265.mkv" in it })
                expandWorkCards()
                val controls = contents().filterIsInstance<android.widget.CheckBox>()
                    .filter { it.contentDescription?.toString()?.startsWith("选择 ") == true }
                assertEquals(1,controls.count { it.isChecked && it.isEnabled })
                assertEquals(2,controls.count { !it.isEnabled && !it.isChecked })
                assertTrue(button().isEnabled)
                assertTrue(writes.isEmpty())
                button().performClick()
                await { "整理完成 · 部分待补全" in labels() }
                val destination = files.single { it.parentFid == "movies" && it.name == asura }
                assertEquals(destination.fid,files.single { it.fid == "c" }.parentFid)
                assertTrue(writes.any { it == "move:c:${destination.fid}" })
                assertTrue(writes.none { it.startsWith("move:original:") })
                assertEquals("$asura - 2160p.H265.mkv",files.single { it.fid == "c" }.name)
                assertTrue(files.containsAll(before.filter { it.fid in setOf("a","b","suba","subb") }))
                assertTrue(writes.none { "1080p" in it })
            } else {
                assertFalse(button().isEnabled)
                assertTrue(labels().toString(),labels().any { "已有文件编号重叠" in it || "目标已被占用：$target" in it })
                dialog().cancel()
                assertEquals(before,files.toList())
                assertTrue(writes.isEmpty())
            }
            assertEquals(0,contentAttempts.get())
            panel.dispose()
            return
        }
        if (mode == "conflict" || mode == "cancel") {
            if (mode == "conflict") assertFalse(button().isEnabled)
            dialog().cancel()
            assertEquals(before,files.toList())
        } else {
            if (sameSource) assignSubtitle("$asura.srt","/Media/Movies/$asura/$asuraName")
            if (mode == "artwork") {
                openArtwork()
                await { labels().contains("点图片看大图，点此行选择") }
                val choice = contents().filterIsInstance<TextView>().first { it.text.toString() == "点图片看大图，点此行选择" }
                ((choice.parent as View).parent as View).performClick()
                contents().filterIsInstance<TextView>().single { it.text == "完成" }.performClick()
                await { button().isEnabled && contents().filterIsInstance<TextView>().any {
                    it.tag == "business_asset_value" && it.text.toString().startsWith("poster.jpg") &&
                        (it.parent as InformationColumns).tree().filterIsInstance<TextView>().any { action ->
                            action.tag == "business_action" && "替换" in action.text
                        }
                } }
            }
            assertTrue(button().isEnabled)
            button().performClick()
            if (mode == "cancelAfterFirst") {
                try {
                    await { firstTransfer.get() }
                    await { "整理中 · 1/2" in labels() }
                    assertTrue(panel.view.tree().filterIsInstance<TextView>().none { it.text.toString() == "停止" })
                    val card = contents().filterIsInstance<FlowStatusCard>().single()
                    val palette = RexMeeDialogs.palette(activity)
                    val field = (card.background as DiffuseDrawable).field
                    assertEquals(palette.flowField(FlowTone.ACTIVE),field)
                    val stop = card.tree().filterIsInstance<TextView>().single { it.text.toString()=="停止" }
                    assertEquals(palette.stopField(),(stop.background as DiffuseDrawable).field)
                    assertTrue(card.tree().filterIsInstance<android.widget.ProgressBar>().single().isShown)
                    assertTrue(stop.performClick())
                    assertFalse(stop.isEnabled)
                    stop.performClick()
                    assertEquals("停止中",stop.text.toString())
                } finally { releaseTransfer.release() }
                await { "整理未完成" in labels() }
                assertEquals(1,files.count { it.parentFid=="movies" && it.isDirectory })
                assertEquals(1,files.count { it.parentFid=="original" && officialBusiness().directory.video(it.name) })
                assertEquals(1, contents().count { it.tag == "organize_result_path" })
                assertTrue(contents().filterIsInstance<TextView>().any {
                    it.tag == "organize_result_path" && it.text.toString().startsWith("/Media/Movies/")
                })
                assertTrue(contents().filterIsInstance<TextView>().any {
                    it.tag == "business_issue" && "未执行" in it.text
                })
                assertTrue(labels().contains("原因：已取消"))
                assertTrue(labels().contains("未执行"))
                val card = contents().single { it.tag == "organize_result_status" }
                assertEquals(FlowTone.WARNING.fill(RexMeeColors.forDark(dark)),
                    (card.background as android.graphics.drawable.GradientDrawable).color!!.defaultColor)
                panel.dispose()
                return
            }
            if (mode == "failedTransfer") {
                await { "整理结果未核实" in labels() }
                assertEquals(before, files.toList())
                assertTrue(contents().none { it.tag == "organize_result_path" })
                assertEquals(1,contents().count { it.tag == "organize_result_toggle" })
                assertEquals(View.GONE,contents().single { it.tag == "organize_result_details" }.visibility)
                assertTrue(labels().any { it.startsWith("原因：") })
                assertTrue(labels().any { it.startsWith("最后一步未核实，请刷新后核对") })
                assertTrue(contents().filterIsInstance<TextView>().any {
                    it.tag == "business_issue" && "整夹移动 · 待核实" in it.text
                })
                assertFalse(contents().filterIsInstance<TextView>().any {
                    it.tag == "business_action" && "整夹移动" in it.text
                })
                val card = contents().single { it.tag == "organize_result_status" }
                assertEquals(FlowTone.WARNING.fill(RexMeeColors.forDark(dark)),
                    (card.background as android.graphics.drawable.GradientDrawable).color!!.defaultColor)
                assertEquals(0, contentAttempts.get())
                panel.dispose()
                return
            }
            await { labels().any { it.startsWith("整理完成") } }
            val resultViews = contents()
            val groups = resultViews.filter { it.tag == "organize_result_work" }
            assertEquals(if (sameSource) 2 else 1, groups.size)
            val pathViews = resultViews.filterIsInstance<TextView>().filter { it.tag == "organize_result_path" }
            assertEquals(groups.size, pathViews.size)
            val path = pathViews.single { it.text.toString() == "/Media/Movies/$asura" }
            assertEquals("organize_result_location", (path.parent as View).tag)
            assertNull(path.ellipsize)
            assertEquals(Int.MAX_VALUE, path.maxLines)
            assertEquals(1, labels().count { it == "/Media/Movies/$asura" })
            val card = resultViews.single { it.tag == "organize_result_status" }
            val expectedTone = if (sameSource) FlowTone.WARNING else FlowTone.DONE
            assertEquals(expectedTone.fill(RexMeeColors.forDark(dark)),
                (card.background as android.graphics.drawable.GradientDrawable).color!!.defaultColor)
            if (sameSource) {
                // Both works have missing image sources. They must remain
                // visible and receive warning treatment, not green success.
                assertEquals(2,resultViews.count { it.tag == "organize_result_toggle" })
                assertTrue(resultViews.filter { it.tag == "organize_result_details" }.all { it.visibility == View.GONE })
                assertEquals(2,resultViews.filterIsInstance<TextView>().count { it.isShown && "缺失（待补全）" in it.text })
                assertTrue("缺失（待补全）" in labels())
                assertTrue("/Media/Movies/$interstellar" in labels())
            } else {
                assertFalse("$asuraTitle (2016)" in labels())
                assertEquals(2,labels().count { it == asuraTitle })
                assertTrue(labels().containsAll(listOf("片名：","年份：2016","TMDB ID：408620")))
                assertFalse(labels().any { it.startsWith("匹配评分：") })
                assertTrue(resultViews.filterIsInstance<TextView>().none {
                    it.tag == "business_action" && "已核实" in it.text
                })
                val expectedUpdates = if (mode == "ready") 0 else if (mode == "artwork") 1 else 4
                assertTrue("1 部电影 · $expectedUpdates 项更新" in labels())
                val detail = resultViews.single { it.tag == "organize_result_details" }
                val toggle = resultViews.single { it.tag == "organize_result_toggle" }
                assertEquals(View.GONE, detail.visibility)
                assertEquals("进入详情", toggle.contentDescription)
                assertTrue(toggle is OpticalFoldIndicator)
                assertTrue("查看详情" !in labels())
                assertTrue(groups.single().tree().none { it is android.widget.CompoundButton })
                toggle.performClick()
                assertEquals(View.VISIBLE, detail.visibility)
                assertTrue(detail.tree().filterIsInstance<TextView>().map { it.text.toString() }
                    .containsAll(listOf("正片文件", "海报", "背景图", "NFO")))
                assertEquals(1,detail.tree().filterIsInstance<TextView>().count { it.text.toString() == path.text.toString() })
                assertTrue((detail as ViewGroup).childCount in 3..4)
                if (longPath) {
                    fun px(n: Int) = activity.rexDp(n.toFloat()).toInt()
                    val decor = requireNotNull(dialog().window).decorView
                    repeat(3) {
                        decor.measure(View.MeasureSpec.makeMeasureSpec(px(320), View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(px(568), View.MeasureSpec.EXACTLY))
                        decor.layout(0, 0, px(320), px(568))
                        decor.viewTreeObserver.dispatchOnPreDraw()
                    }
                    assertTrue(path.lineCount > 1)
                    assertEquals(path.text.length, path.layout.getLineEnd(path.lineCount - 1))
                    assertTrue((0 until path.lineCount).all { path.layout.getEllipsisCount(it) == 0 })
                    val scroll = resultViews.filterIsInstance<android.widget.ScrollView>().single()
                    assertTrue(scroll.height > 0 && scroll.height <= px(568))
                    assertTrue(path.width <= px(320))
                }
                backLevel()
                assertEquals(View.GONE, detail.visibility)
            }
            val destination = files.single { it.name == asura && it.parentFid == "movies" }
            assertEquals(destination.fid,files.single { it.fid == "a" }.parentFid)
            assertEquals(asuraName,files.single { it.fid == "a" }.name)
            when(mode) {
                "dedicated" -> assertEquals(listOf("move:original:movies"),writes)
                "ready" -> assertTrue(writes.isEmpty())
                "artwork" -> {
                    assertEquals(listOf("replace:asset-poster_jpg"),writes)
                    assertEquals("original",files.single { it.fid == "new-poster" }.parentFid)
                    assertFalse(files.any { it.fid == "asset-poster_jpg" })
                }
                "mixed" -> {
                    assertEquals("original",files.single { it.fid=="unknown" }.parentFid)
                    assertEquals("media",files.single { it.fid=="original" }.parentFid)
                    assertEquals(setOf(asuraName,"poster.jpg","fanart.jpg","movie.nfo"),
                        files.filter { it.parentFid==destination.fid }.map { it.name }.toSet())
                    assertTrue(writes.last() == "move:${destination.fid}:movies")
                }
                "sameSource","missingCategory" -> {
                    val second = files.single { it.name==interstellar && it.parentFid=="movies" }
                    assertEquals(second.fid,files.single { it.fid=="b" }.parentFid)
                    assertEquals(destination.fid,files.single { it.fid=="subtitle" }.parentFid)
                    assertEquals("$asura.und.srt",files.single { it.fid=="subtitle" }.name)
                    assertTrue(files.none { it.parentFid=="original" })
                    assertTrue(files.any { it.fid=="original" && it.parentFid=="media" })
                    assertEquals(if(mode=="missingCategory") 3 else 2,writes.count { it.startsWith("create:") })
                    assertEquals(2,writes.count { it.startsWith("supply:") })
                    assertTrue(writes.none { it == "move:original:movies" })
                }
            }
            assertLegacyOrganizerAbsent(panel.view)
        }
        assertEquals(0,contentAttempts.get())
        panel.dispose()
    }

    @Test fun mixedBatchActuallyMoves() = exercise(false,false,"mixedExecute")
    @Test fun mixedBatchFromOverflow() = exercise(false, false, "mixed")
    @Test fun automaticTitleUsesSharedPreferenceAndManualChoiceIsOnlyLocal() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val prefs = com.rexmee.app.storage.DefaultMovieTitle(activity)
        assertEquals("zh-CN", prefs.key())
        mockkObject(MetadataCapabilityHost)
        val choices = listOf(MovieTitleChoice("original", "Arrival", "原名"),
            MovieTitleChoice("en", "Arrival", "英文"), MovieTitleChoice("zh-CN", "降临", "简体中文"))
        every { MetadataCapabilityHost.movieTitles(movie.id, any(), any()) } returns choices
        val rows = MovieCandidatePosterRows(activity, HubWidgets(activity, RexMeeColors.forDark(false)))
        val exact = AutoMovieSearchHints(2016, "Arrival", listOf("Arrival"), "Arrival.2016.mkv")
        fun picker(hints: AutoMovieSearchHints? = exact) = TmdbCandidateReview(activity, HubWidgets(activity, RexMeeColors.forDark(false)),
            rows, hints, listOf(movie), "fixture", { true })
        val unproven = picker(null)
        assertEquals(movie,unproven.selected)
        assertTrue(unproven.preselected)
        assertNull(unproven.selectedMatch)
        await { !unproven.namingPending }
        assertEquals("降临",unproven.namingChoice?.title)
        unproven.close()
        val first = picker()
        await { !first.namingPending }
        assertEquals("降临", first.namingChoice?.title)
        first.view.tree().filterIsInstance<TextView>().single { it.text == "降临" }.performClick()
        contents().filterIsInstance<TextView>().first { it.text == "英文" }.let { (it.parent.parent as View).performClick() }
        assertEquals("en", first.namingChoice?.key)
        fun toggle() {
            val id = first.view.tree().filterIsInstance<TextView>().single { it.text == "TMDB ID：329865" }
            (id.parent.parent as View).performClick()
        }
        repeat(2) {
            toggle()
            assertNull(first.selected)
            assertFalse(first.preselected)
            toggle()
            assertEquals(movie,first.selected)
            assertEquals("en",first.namingChoice?.key)
        }
        assertEquals("zh-CN", prefs.key())
        val second = picker()
        await { !second.namingPending }
        assertEquals("zh-CN", second.namingChoice?.key)
        prefs.set("zh-HK")
        val third = picker()
        await { !third.namingPending }
        assertNull(third.namingChoice)
        assertTrue(third.view.tree().filterIsInstance<TextView>().any { it.text == "Arrival" })
        first.close(); second.close(); third.close(); rows.dispose()
    }

    @Test fun actualCatalogUpdateKeepsRowAndPublisherAndDoesNotClaimCancelledSuccess() {
        val host = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun field(name: String) = host.javaClass.getDeclaredField(name).apply { isAccessible = true }
        fun invoke(name: String) = host.javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(host)
        val store = field("extensionPackageStore").get(host) as com.rexmee.app.storage.ExtensionPackageStore
        val origin = com.rexmee.app.storage.ExtensionInstallOrigin.OFFICIAL_CATALOG
        val old = java.io.File("../tests/fixtures/plugins/MediaOrganizer/1.3.0/MediaOrganizer.rxp")
            .inputStream().use { store.install(store.preview(it, origin), approvePublisher = true) }
        store.setEnabled(old.manifest.id, true)
        // Exact APK catalog acquisition, no external network in the test.
        field("catalogRemoteUnavailableThisSession").setBoolean(host, true)
        invoke("showTrustedPluginCatalog")
        val screen = host.window.decorView
        val row = screen.tree().single { it.contentDescription == "Media Organizer · 可更新" }
        val paint = row.background as DiffuseDrawable
        val palette = RexMeeDialogs.palette(host)
        assertEquals(palette.groupFill(requireNotNull(GroupedRowColors.identityIndex(row))), paint.color!!.defaultColor)
        assertEquals(palette.groupInk(paint.color!!.defaultColor), row.tree().filterIsInstance<TextView>()
            .single { it.text == "Media Organizer" }.currentTextColor)
        assertEquals(palette.groupInk(paint.color!!.defaultColor), row.tree().filterIsInstance<TextView>()
            .single { it.text == "v1.18.0" }.currentTextColor)
        val scroll = field("homeScroll").get(host) as android.widget.ScrollView
        val decor = host.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 360, 400)
        scroll.scrollTo(0, 200)
        val before = scroll.scrollY
        row.performClick()
        await { "发现新版本" in labels() && "v1.18.0" in labels() }
        assertEquals("1.3.0", store.find(old.manifest.id)?.manifest?.version)
        assertTrue(labels().any { it.contains("新增能力") })
        (dialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        await { !dialog().isShowing }
        assertEquals("1.3.0", store.find(old.manifest.id)?.manifest?.version)
        assertEquals("Media Organizer · 可更新", row.contentDescription)
        val catalog = invoke("readTrustedPluginCatalog") as TrustedPluginCatalog
        val item = requireNotNull(catalog.find(PluginFamily.EXTENSION, old.manifest.id))
        val invalidated = TrustedCatalogInstaller(catalog).verifyAndPreview(item,
            java.io.File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()) {
            com.rexmee.app.storage.UnifiedInstallPreview.Extension(store.preview(it, origin))
        }
        host.javaClass.getDeclaredMethod("showTrustedCatalogInstallConfirmation", TrustedCatalogProposal::class.java)
            .apply { isAccessible = true }.invoke(host, invalidated)
        (invalidated.preview as com.rexmee.app.storage.UnifiedInstallPreview.Extension).preview.archiveBytes.fill(0)
        button().performClick()
        await { labels().any { it.contains("插件安装失败") } }
        assertEquals("1.3.0", store.find(old.manifest.id)?.manifest?.version)
        assertEquals("Media Organizer · 可更新", row.contentDescription)
        assertTrue(labels().any { it.contains("插件安装失败") })
        assertNotEquals("已更新", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        dialog().dismiss()
        row.performClick()
        await { dialog().isShowing && "发现新版本" in labels() && "v1.18.0" in labels() }
        button().performClick()
        await { store.find(old.manifest.id)?.manifest?.version == "1.18.0" && !dialog().isShowing }
        val installed = requireNotNull(store.find(old.manifest.id))
        assertEquals("1.18.0", installed.manifest.version)
        assertEquals(old.publisherFingerprint, installed.publisherFingerprint)
        assertTrue(installed.enabled)
        assertEquals("Media Organizer · 已安装", row.contentDescription)
        assertSame(row, screen.tree().single { it.contentDescription == "Media Organizer · 已安装" })
        assertEquals(before, scroll.scrollY)
        assertEquals("已更新", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        assertFalse(dialog().isShowing)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun pluginUpdateDetailsFoldButRiskRemainsVisible() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val body = pluginUpdateBody(activity, "Media Organizer", "1.4.0", "1.3.0",
            "来源：官方目录\n发布者公钥指纹：fixture\n能力：organize.scrape.plan", "发布者身份已变化，必须明确确认")
        val sheet = RexMeeAlertBuilder(activity, actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)).setTitle("发现新版本").setView(body)
            .setNegativeButton("取消", null).setPositiveButton("更新", null).show()
        val nodes = body.tree().filterIsInstance<TextView>()
        fun node(label: String) = nodes.single { it.text == label }
        assertEquals(node("Media Organizer").textSize, node("v1.4.0").textSize)
        assertTrue(node("v1.4.0").typeface.isBold)
        assertTrue(node("当前 v1.3.0").textSize < node("v1.4.0").textSize)
        val detail = nodes.single { it.text.startsWith("来源：") }
        val risk = node("发布者身份已变化，必须明确确认")
        assertEquals(View.VISIBLE, risk.visibility)
        assertEquals(View.GONE, detail.visibility)
        val toggle = node("查看详情").parent as View
        toggle.performClick()
        assertEquals(View.VISIBLE, detail.visibility)
        toggle.performClick()
        assertEquals(View.GONE, detail.visibility)
        assertEquals("更新", sheet.getButton(AlertDialog.BUTTON_POSITIVE).text)
        sheet.cancel()
    }

    @Test fun titlePreferenceFromSingleOrganize() = exercise(false, false, "titleMedia")
    @Test fun titlePreferenceFromBatchOrganize() = exercise(false, false, "titleBatch")
    @Test fun titlePreferenceFromLibraryPublish() = exercise(false, false, "titlePublish")
    @Test fun selectedMoviesFolderRecursesOnlySelectedTree() = exercise(false, false, "selectedTree")
    @Test fun incompleteSelectedTreeNeverOffersExecution() = exercise(false, false, "selectedTreeIncomplete")
    @Test fun defaultTitleMenuIsSharedAcrossLibraries() = exercise(false, false, "defaultMenu")
    @Test fun batchFromOverflow() = exercise(false, false, "batch")
    @Test fun twoAlreadyReadyWorksFromOverflow() = exercise(false, false, "batchTwoReady")
    @Test fun mediaStillOrganizesInPlace() = exercise(false, false, "media")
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

    @Test fun manualMovieQueryIsolatedFromTheOriginalYearEvidenceAndFailures() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(activity,RexMeeColors.forDark(false))
        val posters = MovieCandidatePosterRows(activity,ui)
        val basis = movie.copy(id=31,title="秒速五厘米",originalTitle="秒速五厘米",year="2007")
        val target = movie.copy(id=62,title="碟中谍",originalTitle="Mission Impossible",year="1996")
        val calls = java.util.concurrent.CopyOnWriteArrayList<MovieIdentity>()
        mockkObject(MetadataCapabilityHost)
        every { MetadataCapabilityHost.movieTitles(any(),any(),any()) } returns emptyList()
        every { MetadataCapabilityHost.searchMovie(any(),any()) } answers {
            val value = firstArg<MovieIdentity>()
            calls.add(value)
            when (value.title) {
                "失败" -> throw DiscoveryException(DiscoveryFailure.AUTH)
                "碟中谍" -> listOf(target,target,target.copy(id=63,year="2000"))
                else -> emptyList()
            }
        }
        val picker = TmdbCandidateReview(activity,ui,posters,AutoMovieSearchHints(2007,basis.title,
            listOf(basis.title),"original"),listOf(basis),"fixture",{true},
            manualPolicy=MovieManualSearchPolicy(2,180))
        val dialog = RexMeeAlertBuilder(activity).setView(picker.view).show()
        fun card(id: Int) = contents().filterIsInstance<TextView>().single { it.text == "TMDB ID：$id" }.parent.parent as View
        fun arrow() = card(31).tree().filterIsInstance<OpticalFoldIndicator>().single()
        fun submit(query: String) {
            contents().filterIsInstance<EditText>().single().setText(query)
            contents().single { it.contentDescription == "搜索 TMDB" }.performClick()
            await { contents().any { it.contentDescription == "搜索 TMDB" && it.isEnabled } }
            assertNull(picker.selected)
        }
        try {
            await { !picker.namingPending }
            val evidence = picker.selectedMatch
            assertEquals(100,evidence?.score)
            arrow().performClick()
            await { "没有其他候选" in labels() }
            assertEquals(listOf(MovieIdentity("秒速五厘米",0)),calls.toList())
            assertTrue(picker.preselected)
            assertEquals(basis,picker.selected)
            card(31).performClick()
            submit("不存在")
            assertTrue("未找到匹配作品" in labels())
            assertTrue((arrow().parent.parent.parent as View).tree().none { it.contentDescription == "TMDB 海报：碟中谍" })
            submit("失败")
            assertTrue(labels().any { it.contains("认证失败") })
            assertFalse("未找到匹配作品" in labels())
            submit("碟中谍 (1996)")
            assertEquals(MovieIdentity("碟中谍",1996),calls.last())
            submit("碟中谍")
            assertEquals(MovieIdentity("碟中谍",0),calls.last())
            assertEquals(1,labels().count { it == "TMDB ID：62" })
            assertTrue(card(63).isShown)
            assertNotSame(card(31).parent,card(62).parent)
            assertTrue(card(62).performClick())
            assertEquals(target,picker.selected)
            assertFalse(picker.preselected)
            assertTrue(contents().none { it is EditText })
            assertTrue(card(31).performClick())
            assertEquals(evidence,picker.selectedMatch)
            assertFalse(picker.preselected)
            assertTrue(writes.isEmpty())
            assertEquals(0,contentAttempts.get())
        } finally { dialog.dismiss(); picker.close(); posters.dispose() }
    }
}
