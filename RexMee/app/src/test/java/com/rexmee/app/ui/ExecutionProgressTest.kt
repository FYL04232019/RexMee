package com.rexmee.app.ui

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import com.rexmee.app.core.ExecutionStage
import com.rexmee.app.core.ObjectPosition
import com.rexmee.app.core.OperationStep
import com.rexmee.app.core.workPositions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-night")
class ExecutionProgressTest {
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()
    private fun sheet() = ShadowDialog.getShownDialogs().single { it.isShowing }
    private fun views() = requireNotNull(sheet().window).decorView.tree()
    private fun title() = (views().single { it.tag == "flow_status_title" } as TextView).text.toString()
    private fun bar() = views().filterIsInstance<ProgressBar>().single()
    private fun stop() = views().filterIsInstance<TextView>().single { it.contentDescription == "停止上架" }

    @Test fun oneSurfaceRebindsWithoutRepeatingStopOrAcceptingLateEvents() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val host = controller.get()
        host.setTheme(com.rexmee.app.R.style.RexMeeThemeDark)
        val res = host.resources
        @Suppress("DEPRECATION")
        res.updateConfiguration(android.content.res.Configuration(res.configuration).apply {
            fontScale = 1.6f
        }, res.displayMetrics)
        var requests = 0
        val task = ExecutionProgress(host, "上架中", ExecutionStage("复核来源、目标与素材", ObjectPosition(1,1))) {
            requests++
        }
        assertEquals("上架中 · 1/1", title())
        assertTrue(bar().isIndeterminate)
        val path = "/Media/Movies/作品 (2026) {tmdb-1}/poster.jpg"
        task.update(ExecutionStage("文件移动中…", ObjectPosition(3,8), 1, 5, OperationStep(2,4,path)))
        assertTrue(views().filterIsInstance<TextView>().any { it.text.toString().contains("2/4 · $path") })
        assertEquals("上架中 · 3/8", title())
        assertEquals(200, bar().progress)
        val card = views().filterIsInstance<FlowStatusCard>().single()
        assertTrue(bar() in card.tree() && stop() in card.tree())
        val width = host.rexDp(280f).toInt()
        card.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        card.layout(0,0,width,card.measuredHeight)
        assertTrue(stop().measuredHeight >= host.rexDp(48f).toInt())
        for (label in card.tree().filterIsInstance<TextView>()) {
            val layout = requireNotNull(label.layout)
            assertTrue(label.measuredWidth in 1..width)
            assertEquals(0, layout.getEllipsisCount(layout.lineCount - 1))
        }
        task.stage("替换已选图片：poster.jpg")
        assertEquals("上架中 · 3/8", title())
        assertTrue(bar().isIndeterminate)
        val stale = stop()
        controller.pause()
        sheet().dismiss()
        shadowOf(Looper.getMainLooper()).idle()
        task.update(ExecutionStage("核验中…", ObjectPosition(8,8), 4, 5))
        controller.resume()
        assertEquals("上架中 · 8/8", title())
        assertEquals(800, bar().progress)
        stale.performClick()
        assertEquals(0,requests)
        stop().performClick()
        stop().performClick()
        task.stage("核验中…")
        assertEquals(1,requests)
        assertFalse(stop().isEnabled)
        assertEquals("停止中",stop().text.toString())
        task.close()
        task.close()
        val next = ExecutionProgress(host, "获取插件中", ExecutionStage("校验中…"))
        task.update(ExecutionStage("旧任务"))
        assertEquals("获取插件中",title())
        assertTrue(bar().isIndeterminate)
        assertTrue(views().filterIsInstance<TextView>().none { it.text.toString().contains("停止") })
        controller.pause().stop().destroy()
        next.stage("迟到回调")
        assertTrue(ShadowDialog.getShownDialogs().none { it.isShowing })
        assertEquals(1,requests)
    }

    @Test fun unknownWorkAndFinalByteNeverMeanVerifiedCompletion() {
        assertEquals(listOf(ObjectPosition(1,2),ObjectPosition(1,2),ObjectPosition(2,2)),workPositions(listOf("tv:42","tv:42","movie:42")))
        assertNull(ExecutionStage("扫描中",ObjectPosition(8,8)).permille)
        assertNull(ExecutionStage("下载中",completed = 4,denominator = 0).permille)
        assertEquals(990,ExecutionStage("核验中",completed = 100,denominator = 100).permille)
    }
}
