package com.rexmee.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.MovieTitleChoice
import org.robolectric.shadows.ShadowDialog
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w320dp-h568dp-mdpi",application=android.app.Application::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ReviewCardControlsTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    @Test fun compoundActionsAndTwoRealVersionsAreIndependent() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(false)
        val ui = HubWidgets(activity,colors)
        val host = ui.column()
        activity.setContentView(host)
        val details = ui.column()
        val versions = linkedSetOf("video1080","video2160")
        val selected = versions.toMutableSet()
        var posterClicks = 0
        var chosenTitle: MovieTitleChoice? = null
        lateinit var controls: ReviewCardControls
        controls = ReviewCardControls(details,onSelect={
            toggleWork(versions,selected)
            controls.refresh(workChoice(versions,selected))
        },onPoster={ posterClicks++ })
        val posters = MovieCandidatePosterRows(activity,ui)
        try {
            posters.addRow(host,DiscoveryTitle(1,"示例作品","Example","","2020",null,null,"movie"),
                2020,{ true },selectionChecked=true,controls=controls,
                titles=listOf(MovieTitleChoice("original","Example","原名"),MovieTitleChoice("zh-CN","示例作品","简体中文")),
                onNamingSelected={ chosenTitle=it })
            val row = host.getChildAt(0) as LinearLayout
            ui.addSection(host,details)
            assertTrue(row.getChildAt(0) is CompoundButton)
            val fold = row.tree().single { it.contentDescription == "展开详情" }
            assertSame(fold,row.getChildAt(row.childCount - 1))
            host.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            host.layout(0,0,320,host.measuredHeight)
            assertTrue(fold.width < 24 && fold.height < 24)
            assertEquals(12,row.width-fold.right+1)
            assertEquals(12,fold.left-row.getChildAt(row.childCount-2).right+1)
            assertEquals(row.height/2f,(fold.top+fold.bottom)/2f,1f)
            // Real visible ink lies in the compact slot; neither the original icon
            // viewport nor the 48dp independent hit target adds visual whitespace.
            val bitmap = android.graphics.Bitmap.createBitmap(fold.width,fold.height,android.graphics.Bitmap.Config.ARGB_8888)
            fold.draw(android.graphics.Canvas(bitmap))
            val pixels = (0 until bitmap.width).flatMap { x -> (0 until bitmap.height).map { y -> x to y } }
                .filter { (x,y) -> android.graphics.Color.alpha(bitmap.getPixel(x,y)) > 16 }
            assertTrue(pixels.isNotEmpty())
            assertTrue(pixels.maxOf { it.first } >= bitmap.width-3)
            assertTrue(pixels.minOf { it.first } <= 2)
            assertNotNull(row.touchDelegate)
            val clock=android.os.SystemClock.uptimeMillis()
            val x=(row.width-48).toFloat()
            val y=row.height/2f
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                val event=android.view.MotionEvent.obtain(clock,clock,action,x,y,0)
                row.dispatchTouchEvent(event)
                event.recycle()
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(View.VISIBLE,details.visibility)
            assertEquals(versions,selected)
            fold.performClick()
            assertEquals(View.GONE,details.visibility)
            val poster = row.tree().single { it.contentDescription == "选择海报与背景图：示例作品" }
            assertEquals(View.GONE,details.visibility)
            selected.remove("video1080")
            controls.refresh(workChoice(versions,selected))
            assertEquals(ReviewChoice.PARTIAL,workChoice(versions,selected))
            assertEquals("部分选择",row.stateDescription)
            assertFalse(row.tree().filterIsInstance<TextView>().any { it.text == "部分选择" })
            assertTrue(fold.performClick())
            assertEquals(View.VISIBLE,details.visibility)
            assertTrue(poster.performClick())
            assertEquals(1,posterClicks)
            assertEquals(setOf("video2160"),selected)
            val title = row.tree().filterIsInstance<TextView>().single { it.text == "Example" }
            val titleBounds = android.graphics.Rect(0,0,title.width,title.height)
            row.offsetDescendantRectToMyCoords(title,titleBounds)
            assertTrue("independent fold target",titleBounds.right <= row.width-48)
            val start = android.os.SystemClock.uptimeMillis()
            // Just outside the short label but inside its own row-level target.
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                val e = android.view.MotionEvent.obtain(start,start,action,titleBounds.exactCenterX(),titleBounds.top-1f,0)
                try { assertTrue(row.dispatchTouchEvent(e)) } finally { e.recycle() }
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            val dialog = requireNotNull(ShadowDialog.getLatestDialog())
            val choice = dialog.window!!.decorView.tree().filterIsInstance<TextView>().single { it.text == "简体中文" }
            (choice.parent.parent as View).performClick()
            assertEquals("zh-CN",chosenTitle?.key)
            assertEquals(setOf("video2160"),selected)
            assertEquals(1,posterClicks)
            fold.performClick()
            assertEquals(View.GONE,details.visibility)
            assertEquals(setOf("video2160"),selected)
            row.performClick()
            assertTrue(selected.isEmpty())
            assertFalse((row.getChildAt(0) as CompoundButton).isChecked)
            row.performClick()
            assertEquals(versions,selected)
            assertTrue((row.getChildAt(0) as CompoundButton).isChecked)
        } finally {
            posters.dispose()
        }
    }

    @Test fun partialMarkUsesNativeSquareAndChangesVisiblePixels() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeColors.forDark(false)
        val box = selectionIndicator(host,palette,false,true).compactChoice(visualOnly=true)
        host.setContentView(box)
        val side = box.selectionSlotWidth()
        val exact = View.MeasureSpec.makeMeasureSpec(side,View.MeasureSpec.EXACTLY)
        box.measure(exact,exact)
        box.layout(0,0,side,side)
        fun pixels(choice: ReviewChoice): android.graphics.Bitmap {
            box.showChoice(choice)
            box.jumpDrawablesToCurrentState()
            return android.graphics.Bitmap.createBitmap(side,side,android.graphics.Bitmap.Config.ARGB_8888)
                .also { box.draw(android.graphics.Canvas(it)) }
        }
        val empty = pixels(ReviewChoice.NONE)
        val partial = pixels(ReviewChoice.PARTIAL)
        assertFalse(box.isChecked)
        assertTrue(box.isActivated)
        val y = side/2
        assertTrue((0 until side).count { empty.getPixel(it,y) != partial.getPixel(it,y) } >= side/4)
        assertFalse(partial.sameAs(pixels(ReviewChoice.ALL)))
        assertTrue(box.isChecked)
    }

    @Test fun resultKeepsAdoptedTitleAndNaturalActionWidth() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(activity,RexMeeColors.forDark(false))
        val posters = MovieCandidatePosterRows(activity,ui)
        val host = ui.column()
        activity.setContentView(host)
        val details = ui.column()
        val problem = "整夹移动 · 待核实，目标位置与原始目录不一致，请刷新后核对".repeat(4)
        try {
            posters.result(host,DiscoveryTitle(4689,"我要复仇","복수는 나의 것","","2002",null,null,"movie"),
                details,"已核实","我要复仇")
            val labels = host.tree().filterIsInstance<TextView>().map { it.text.toString() }
            assertEquals(2,labels.count { it == "我要复仇" })
            assertTrue(labels.containsAll(listOf("片名：","年份：2002","TMDB ID：4689","已核实")))
            assertTrue(host.tree().none { it is CompoundButton })
            assertEquals(View.GONE,details.visibility)
            val action = "重命名 · 整夹移动"
            ui.businessDirectory(details,"/Media/Movies/我要复仇 (2002)",null,action,true)
            ui.businessFile(details,"电影.mkv","旧名.mkv","重命名",issue=problem)
            host.tree().single { it.tag == "organize_result_toggle" }.performClick()
            host.measure(View.MeasureSpec.makeMeasureSpec(288,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            host.layout(0,0,host.measuredWidth,host.measuredHeight)
            val fields = host.tree().filterIsInstance<TextView>()
            val left = fields.single { it.text.toString() == "目录信息" }
            val right = fields.single { it.text.toString() == action }
            assertEquals(1,right.lineCount)
            assertEquals((left.top+left.bottom)/2f,(right.top+right.bottom)/2f,1f)
            val issue = fields.single { it.tag == "business_issue" }
            assertTrue(issue.lineCount > 1)
            assertEquals(problem.length,issue.layout.getLineEnd(issue.lineCount-1))
            assertNull(issue.ellipsize)
        } finally { posters.dispose() }
    }

    @Test fun identityCardUsesCheckboxAndNoFold() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(activity,RexMeeColors.forDark(false))
        val host = ui.column()
        val rows = MovieCandidatePosterRows(activity,ui)
        lateinit var controls: ReviewCardControls
        var selected = true
        controls = ReviewCardControls(null,onSelect={
            selected = !selected
            controls.refresh(if (selected) ReviewChoice.ALL else ReviewChoice.NONE)
        })
        try {
            rows.addRow(host,DiscoveryTitle(1,"起风了","The Wind Rises","","2013",null,null,"movie"),
                2013,{ true },selectionChecked=true,controls=controls)
            val row=host.getChildAt(0)
            val circle=row.tree().filterIsInstance<android.widget.CheckBox>().single()
            assertTrue(circle.isChecked)
            assertTrue(row.tree().none { it is OpticalFoldIndicator })
            row.performClick()
            assertFalse(circle.isChecked)
            row.performClick()
            assertTrue(circle.isChecked)
        } finally { rows.dispose() }
    }

    @Test fun dynamicReviewEditorParticipatesInImeOnlyWhileVisible() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val res = activity.resources
        val saved = android.content.res.Configuration(res.configuration)
        res.updateConfiguration(android.content.res.Configuration(saved).apply { fontScale=1.6f },res.displayMetrics)
        val ui = HubWidgets(activity,RexMeeColors.forDark(false))
        val posters = MovieCandidatePosterRows(activity,ui)
        val movie = DiscoveryTitle(13,"秒速五厘米","秒速五厘米","","2007",null,null,"movie")
        val picker = TmdbCandidateReview(activity,ui,posters,
            com.rexmee.app.core.AutoMovieSearchHints(2007,movie.title,listOf(movie.title),"original"),
            listOf(movie),null,{true})
        val dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW, AlertActions(positive = ActionRole.PRIMARY)).setView(picker.view)
            .setPositiveButton("下一步",null).show()
        val window = requireNotNull(dialog.window)
        val root = window.decorView
        val alternate = android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        fun layout() {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            repeat(3) {
                root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(568,View.MeasureSpec.EXACTLY))
                root.layout(0,0,320,568)
                root.viewTreeObserver.dispatchOnGlobalLayout()
                root.viewTreeObserver.dispatchOnPreDraw()
            }
            val frame = android.graphics.Bitmap.createBitmap(320,568,android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(frame))
            frame.recycle()
        }
        fun card() = picker.view.tree().filterIsInstance<CompoundButton>().single().parent as LinearLayout
        fun touch(target: View,x: Float,y: Float) {
            val time = android.os.SystemClock.uptimeMillis()
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                val event = android.view.MotionEvent.obtain(time,time,action,x,y,0)
                try { assertTrue(target.dispatchTouchEvent(event)) } finally { event.recycle() }
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        try {
            layout()
            assertTrue(window.attributes.flags and alternate != 0)
            assertEquals(100,picker.selectedMatch?.score)
            assertTrue(picker.preselected)
            assertTrue(card().tree().any { it.contentDescription == "展开详情" })
            touch(card(),18f,card().height/2f)
            layout()
            assertNull(picker.selected)
            assertEquals(0,window.attributes.flags and alternate)
            assertEquals(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                window.attributes.softInputMode and android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
            val input = picker.view.tree().filterIsInstance<android.widget.EditText>().single()
            assertTrue(input.isShown && input.width > 0 && input.height >= 48)
            assertTrue(input.showSoftInputOnFocus)
            assertFalse(input.hasFocus())
            touch(input,input.width/2f,input.height/2f)
            assertTrue(input.hasFocus())
            val editor = android.view.inputmethod.EditorInfo()
            val connection = requireNotNull(input.onCreateInputConnection(editor))
            input.selectAll()
            assertTrue(connection.commitText("碟中谍",1))
            assertEquals("碟中谍",input.text.toString())
            val insets = android.view.WindowInsets.Builder().setInsets(android.view.WindowInsets.Type.ime(),
                android.graphics.Insets.of(0,0,0,210)).setVisible(android.view.WindowInsets.Type.ime(),true).build()
            root.dispatchApplyWindowInsets(insets)
            layout()
            assertTrue(root.tree().any { it.paddingBottom == 210 })
            assertTrue(input.hasFocus())
            input.visibility = View.GONE
            layout()
            assertTrue(window.attributes.flags and alternate != 0)
            input.visibility = View.VISIBLE
            layout()
            assertEquals(0,window.attributes.flags and alternate)
            card().performClick()
            layout()
            assertTrue(window.attributes.flags and alternate != 0)
            assertTrue(root.tree().none { it is android.widget.EditText })
            assertEquals(movie,picker.selected)
        } finally {
            dialog.dismiss()
            picker.close()
            posters.dispose()
            res.updateConfiguration(saved,res.displayMetrics)
        }
    }
}
