package com.rexmee.app.ui

import android.app.Dialog
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.ScrollView
import com.rexmee.app.core.extensions.HierarchyItem

/** Siblings in the scroll viewport. Only one page participates in layout.
 * Page identity is independent of the selection and of a file's target path. */
internal class WorkPages(private val host: LinearLayout, rows: List<HierarchyItem>,
                         private val heading: FlowStatusCard) {
    inner class Page(val parent: Page?, val items: List<HierarchyItem>, val depth: Int) {
        val keys = items.filter { it.reason == null }.mapTo(linkedSetOf()) { it.key }
        val body = SectionColumn(host.context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (depth == 0) View.VISIBLE else View.GONE
            tag = "work_page_$depth"
        }
        val companions = SectionColumn(host.context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        var position = 0
        init {
            SectionSpacing.add(host,body)
            items.forEach { leaves[it.key] = this }
        }
        fun child(rows: List<HierarchyItem>) = Page(this,rows,depth+1)
        fun enter() {
            if (current === parent) display(this)
        }
        fun contains(page: Page): Boolean = page === this || page.parent?.let(::contains) == true
    }

    private val leaves = mutableMapOf<String,Page>()
    val root = Page(null,rows,0)
    var current = root
        private set
    var changed: () -> Unit = {}
    fun owner(key: String) = leaves.getValue(key)
    fun common(keys: Set<String>): Page {
        val choices = keys.mapNotNull { leaves[it] }.distinct()
        var page = choices.firstOrNull() ?: root
        while (!choices.all(page::contains)) page = page.parent ?: return root
        return page
    }

    private val back = heading.backButton { up() }
    private var bindSystemBack: (Boolean) -> Unit = {}
    fun attach(dialog: Dialog) {
        dialog.setOnKeyListener { _,key,event ->
            if (key != KeyEvent.KEYCODE_BACK || current === root) false else {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) up()
                true
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val callback = android.window.OnBackInvokedCallback { up() }
            val dispatcher = requireNotNull(dialog.window).onBackInvokedDispatcher
            bindSystemBack = { active ->
                if (active) dispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,callback)
                else dispatcher.unregisterOnBackInvokedCallback(callback)
            }
        }
    }
    private fun up() { current.parent?.let(::display) }
    private fun display(page: Page) {
        val scroll = generateSequence(host.parent) { it.parent }.filterIsInstance<ScrollView>().firstOrNull()
        current.position = scroll?.scrollY ?: 0
        if (current === root || page === root) bindSystemBack(page !== root)
        current.body.visibility = View.GONE
        current = page
        page.body.visibility = View.VISIBLE
        back.visibility = if (page === root) View.GONE else View.VISIBLE
        changed()
        if (scroll != null) {
            scroll.scrollTo(0,page.position)
            scroll.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    scroll.viewTreeObserver.removeOnPreDrawListener(this)
                    if (current === page) scroll.scrollTo(0,page.position)
                    return true
                }
            })
        }
    }
}
