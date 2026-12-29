package com.rexmee.app.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.DiscoveryTitle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class)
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
        lateinit var controls: ReviewCardControls
        controls = ReviewCardControls(details,onSelect={
            toggleWork(versions,selected)
            controls.refresh(workChoice(versions,selected))
        },onPoster={ posterClicks++ })
        val posters = MovieCandidatePosterRows(activity,ui)
        try {
            posters.addRow(host,DiscoveryTitle(1,"示例作品","Example","","2020",null,null,"movie"),
                2020,{ true },selectionChecked=true,controls=controls)
            val row = host.getChildAt(0) as LinearLayout
            ui.addSection(host,details)
            assertTrue(row.getChildAt(0) is CompoundButton)
            val fold = row.tree().single { it.contentDescription == "展开详情" }
            val poster = row.tree().single { it.contentDescription == "选择海报与背景图：示例作品" }
            assertEquals(View.GONE,details.visibility)
            selected.remove("video1080")
            controls.refresh(workChoice(versions,selected))
            assertEquals(ReviewChoice.PARTIAL,workChoice(versions,selected))
            assertTrue(row.tree().filterIsInstance<TextView>().single { it.text == "部分选择" }.visibility == View.VISIBLE)
            assertTrue(fold.performClick())
            assertEquals(View.VISIBLE,details.visibility)
            assertTrue(poster.performClick())
            assertEquals(1,posterClicks)
            assertEquals(setOf("video2160"),selected)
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
}
