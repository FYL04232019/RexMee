package com.rexmee.app.ui

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.app.Activity
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Assert actual row surface and color identity as well as palette math. */
internal fun assertGroupColorSequence(rows: List<View>, palette: RexMeeColors) {
    val identities = rows.map { requireNotNull(GroupedRowColors.identityIndex(it)) }
    identities.chunked(GroupColorPool.size).forEach { assertEquals(it.size, it.distinct().size) }
    identities.zipWithNext().forEach { (a,b) -> assertTrue("adjacent $a/$b", GroupColorPool.compatible(a,b,palette.darkTheme)) }
    rows.forEachIndexed { i, row ->
        val drawable = row.background as DiffuseDrawable
        assertTrue(drawable.field.perceptual)
        val fill = drawable.color!!.defaultColor
        val id = identities[i]
        assertTrue(fill in listOf(palette.groupFill(id),palette.groupSelectedFill(id),palette.groupDisabledFill(id)))
        assertEquals(255, android.graphics.Color.alpha(fill))
        assertTrue(GroupColorPool.contrast(fill, palette.groupInk(fill)) >= 4.5)
    }
}

class GroupColorPoolTest {
    private fun key(id: String) = GroupColorPool.Key(GroupColorPool.hash("fixture"), GroupColorPool.hash(id))
    @Test fun themePoolsAndStateContrast() {
        for (dark in listOf(false,true)) {
            val pool = GroupColorPool.colors(dark)
            assertTrue(pool.distinct().size >= 24)
            // v2.32 harmonizes ordinary surfaces per theme instead of mixing
            // high/low contrast poles inside the same list.
            assertTrue(pool.all { GroupColorPool.ink(it) == if (dark) -1 else 0xff000000.toInt() })
            for (fill in pool) for (amount in listOf(0.0,.14,.27,.40)) {
                val variant = GroupColorPool.variant(fill,amount)
                assertEquals(255, variant ushr 24)
                assertTrue(GroupColorPool.contrast(variant,GroupColorPool.ink(fill)) >= 4.5)
            }
        }
    }
    @Test fun longListsRefreshPaginationAndLocalReallocation() {
        for (seed in 0..15) {
            val all = (0 until 144).map { key("fid:$seed:$it") }
            val first = GroupColorPool.assign(all.take(50))
            val previous = all.take(50).zip(first).toMap()
            val second = GroupColorPool.assign(all,previous)
            assertEquals(first,second.take(50))
            assertEquals(second,GroupColorPool.assign(all,all.zip(second).toMap()))
            for (block in second.chunked(GroupColorPool.size)) assertEquals(block.size,block.distinct().size)
            second.zipWithNext().forEach { (a,b) -> assertTrue(GroupColorPool.compatible(a,b)) }
            val small = all.take(12)
            val before = GroupColorPool.assign(small)
            val map = small.zip(before).toMap()
            val inserted = small.toMutableList().apply { add(5,key("new:$seed")) }
            val after = GroupColorPool.assign(inserted,map)
            assertTrue(inserted.zip(after).count { (k,c) -> map[k] == c } >= 9)
            val filtered = small.filterIndexed { i,_ -> i != 3 }
            val filteredColors = GroupColorPool.assign(filtered,map)
            assertTrue(filtered.zip(filteredColors).count { (k,c) -> map[k] == c } >= 9)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w320dp-h568dp-night")
class GroupedColorViewTest {
    @Test fun crossGroupAppendRefreshFoldAndClicksKeepRealRows() {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = RexMeeColors.forDark(true)
        val ui = HubWidgets(host,palette)
        val list = ui.column().apply { colorScope("fixture-screen") }
        host.setContentView(list)
        var clicked = ""
        fun row(id: String): TextView = ui.text(id).apply {
            colorKey("fixture:$id")
            setOnClickListener { clicked = id }
        }
        val first = (0..9).map { row("old-$it") }
        val second = (10..23).map { row("old-$it") }
        ui.group(list,first); ui.group(list,second)
        GroupedRowColors.reconcile(list)
        assertGroupColorSequence(first+second,palette)
        val ids = (first+second).map { GroupedRowColors.identityIndex(it) }
        val page = ui.column()
        val rest = (24..54).map { row("old-$it") }
        ui.addSection(list,page)
        rest.forEach { ui.appendGroupRow(page,it) }
        GroupedRowColors.reconcile(list)
        assertGroupColorSequence(first+second+rest,palette)
        assertEquals(ids,(first+second).map { GroupedRowColors.identityIndex(it) })
        first[2].performClick()
        assertEquals("old-2",clicked)
        list.removeAllViews()
        val recreated = (0..54).map { row("old-$it") }
        ui.group(list,recreated)
        GroupedRowColors.reconcile(list)
        assertGroupColorSequence(recreated,palette)
        assertEquals(ids,recreated.take(24).map { GroupedRowColors.identityIndex(it) })
        // Some existing result rows are assembled after groupRow binds their geometry.
        val late = ui.column().apply { colorKey("fixture:late") }
        list.addView(late,ui.groupRow(late,0,1))
        val text = ui.text("真实完整结果")
        late.addView(text)
        GroupedRowColors.reconcile(list)
        val lateId = requireNotNull(GroupedRowColors.identityIndex(late))
        assertEquals(palette.groupInk(palette.groupFill(lateId)),text.currentTextColor)
    }
}
