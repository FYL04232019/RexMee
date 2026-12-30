package com.rexmee.app.ui

import android.app.Activity
import android.content.res.Configuration
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InputLayoutTest {
    private fun layout(view: View, width: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    @Test fun singleFieldsAreCompactAndWholeRowCanFocusEditor() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val ui = HubWidgets(host,RexMeeColors.forDark(false))
        val root = ui.column().apply { isFocusableInTouchMode = true }
        val fields = listOf("名称","接口地址","API Key").mapIndexed { i,label ->
            ui.input(label,role = InputRole.CARD_FIELD).apply {
                setText(listOf("DeepSeek","https://api.deepseek.com","secret")[i])
                if (i == 2) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
        val rows = fields.mapIndexed { i, field ->
            ui.editableField(listOf("名称","接口地址","API Key")[i],field)
        }
        ui.group(root,rows,GroupRole.PARAMETER)
        host.setContentView(root)
        root.requestFocus()
        layout(root,320)
        for ((row,field) in rows.zip(fields)) {
            assertTrue("row height ${row.height}",row.height in 48..60)
            assertEquals(12,row.paddingTop)
            assertEquals(12,row.paddingBottom)
            assertEquals(12,row.paddingLeft)
            assertEquals(12,row.paddingRight)
            assertNull(field.background)
            assertTrue(field.minHeight <= 0)
            assertEquals(0,field.minimumHeight)
            assertEquals(0,field.paddingTop+field.paddingBottom+field.paddingLeft+field.paddingRight)
            assertTrue(row.isClickable)
            assertTrue(field.isFocusable && field.isEnabled)
        }
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            fields.last().inputType and InputType.TYPE_MASK_VARIATION)
        assertEquals(1,rows.map { it.height }.distinct().size)
        val target = rows[1]
        val down = MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,4f,target.height/2f,0)
        val up = MotionEvent.obtain(0,20,MotionEvent.ACTION_UP,4f,target.height/2f,0)
        try {
            assertTrue(target.dispatchTouchEvent(down))
            assertTrue(target.dispatchTouchEvent(up))
            shadowOf(Looper.getMainLooper()).idle()
        } finally { down.recycle(); up.recycle() }
        assertTrue(fields[1].hasFocus())
        assertEquals("https://api.deepseek.com",fields[1].text.toString())
        fields[1].setSelection(4)
        assertEquals(4,fields[1].selectionStart)
        fields[1].append("/v1")
        assertTrue(fields[1].text.toString().endsWith("/v1"))
    }

    @Test fun standaloneInputsShareStableDecorativeToneWithoutReadingValues() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val colors = RexMeeColors.forDark(false)
        val ui = HubWidgets(host,colors)
        val root = ui.column()
        val first = ui.input("名称")
        val second = ui.input("接口地址")
        root.addView(first); root.addView(second)
        host.setContentView(root)
        SurfaceInk.reconcile(root,colors)
        fun fill(field: EditText) = (field.background as DiffuseDrawable).field
        val a = fill(first); val b = fill(second)
        assertTrue(a.perceptual && b.perceptual)
        assertNotEquals(a.stops,b.stops)
        assertTrue(PerceptualTone.separated(PerceptualTone.sampled(a.stops),
            PerceptualTone.sampled(b.stops),GroupColorPool.MIN_DISTANCE))
        first.setText("Changed contents")
        SurfaceInk.reconcile(root,colors)
        assertEquals(a,fill(first))
        assertTrue(SurfaceInk.limits(fill(first)).contrast(first.currentHintTextColor)>=4.5)
        assertEquals(48,first.minimumHeight)
    }

    @Test fun largeFontAndCompoundInputsRetainTheirOwnTouchAndGrowNaturally() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val old = Configuration(host.resources.configuration)
        try {
            for (dark in listOf(false,true)) {
                val colors = RexMeeColors.forDark(dark)
                val ui = HubWidgets(host,colors)
                val standalone = ui.input("输入").apply { setText("Example") }
                val compound = ui.input("输入模型名称",role = InputRole.COMPOUND_FIELD)
                val card = ui.input("多行",multiline = true,role = InputRole.CARD_FIELD).apply {
                    setText("第一行\n第二行\n第三行")
                }
                val row = ui.editableField("多行",card)
                val group = ui.column().apply { addView(row,ui.groupRow(row,0,1,role = GroupRole.PARAMETER)) }
                assertTrue(standalone.background is DiffuseDrawable)
                assertNull(compound.background)
                assertEquals(48,standalone.minimumHeight)
                assertEquals(48,compound.minimumHeight)
                assertEquals(0,card.minimumHeight)
                layout(group,320)
                val natural = row.height
                assertTrue(natural > 48)
                @Suppress("DEPRECATION")
                host.resources.updateConfiguration(Configuration(old).apply { fontScale=2f },host.resources.displayMetrics)
                // Recreate to use the new font scale.
                val big = ui.input("输入").apply { setText("Example") }
                val search = RexMeeSearchBar.create(host,colors,big,"执行搜索") {}
                layout(search,320)
                assertTrue(big.height >= 48)
                assertTrue(big.height <= search.height)
                assertEquals(-2,big.layoutParams.height)
                assertTrue(big.height >= big.lineHeight+big.paddingTop+big.paddingBottom)
                val large = ui.input("多行",multiline = true,role = InputRole.CARD_FIELD).apply {
                    setText("第一行\n第二行\n第三行")
                }
                val largeRow = ui.editableField("多行",large)
                val largeGroup = ui.column().apply { addView(largeRow,ui.groupRow(largeRow,0,1,role=GroupRole.PARAMETER)) }
                layout(largeGroup,320)
                assertTrue(largeRow.height >= natural)
                assertTrue(large.height >= large.layout.height + large.paddingTop + large.paddingBottom)
                @Suppress("DEPRECATION")
                host.resources.updateConfiguration(old,host.resources.displayMetrics)
            }
        } finally {
            @Suppress("DEPRECATION")
            host.resources.updateConfiguration(old,host.resources.displayMetrics)
        }
    }
}
