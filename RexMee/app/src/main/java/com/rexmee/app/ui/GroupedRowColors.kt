package com.rexmee.app.ui

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Presentation metadata only (hashed keys, weak View references, bounded
 * process-memory preferences). No tags used by business code are overwritten. */
internal fun View.colorKey(key: String) { GroupedRowColors.key(this, key) }
internal fun View.colorScope(scope: String) { GroupedRowColors.scope(this, scope) }
internal object GroupedRowColors {
    private data class Row(val palette: RexMeeColors, val role: GroupRole,
                           val top: Float, val bottom: Float, var selected: Boolean,
                           var index: Int = -1, var enabled: Boolean = true, var identity: Long = 0,
                           var reconciled: Boolean = false)
    private val bindings = WeakHashMap<View, Row>()
    private val listeners = WeakHashMap<View, Unit>()
    private val keys = WeakHashMap<View, Long>()
    private val scopes = WeakHashMap<View, Long>()
    private val roots = WeakHashMap<View, Unit>()
    private val preferences = object : LinkedHashMap<GroupColorPool.Key, Int>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GroupColorPool.Key, Int>?) = size > 8192
    }
    // Related screens prefer an already assigned object identity when there
    // is no existing preference specific to the new list context.
    private val related = object : LinkedHashMap<Long, Int>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Int>?) = size > 8192
    }
    private val iconPreferences = object : LinkedHashMap<GroupColorPool.Key, Int>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GroupColorPool.Key, Int>?) = size > 8192
    }
    private val relatedIcons = object : LinkedHashMap<Long, Int>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Int>?) = size > 8192
    }
    private fun objectIcon(view: View): ObjectCardIcon? {
        if (view is ObjectCardIcon) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            val child = view.getChildAt(i)
            if (bindings.containsKey(child)) continue
            objectIcon(child)?.let { return it }
        }
        return null
    }
    fun key(view: View, key: String) { keys[view] = GroupColorPool.hash(key) }
    fun scope(view: View, scope: String) { scopes[view] = GroupColorPool.hash(scope) }
    private fun firstLabel(view: View): String? {
        if (view is TextView && view !is android.widget.EditText)
            return view.text.toString().takeIf { it.isNotBlank() }
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            firstLabel(view.getChildAt(i))?.let { return it }
        }
        return null
    }
    private fun identity(view: View, row: Row): Long = keys[view] ?: GroupColorPool.hash(
        "label:${row.role}:" + (firstLabel(view) ?: view.javaClass.name))
    fun stableKey(view: View) = keys[view]
    fun identityIndex(view: View): Int? = bindings[view]?.index
    /** A reused view now represents a fixed semantic surface, not a group row. */
    fun release(view: View) { bindings.remove(view) }

    fun bind(view: View, palette: RexMeeColors, role: GroupRole,
             top: Float, bottom: Float, selected: Boolean) {
        SurfaceInk.releaseOrdinary(view)
        val old = bindings[view]
        val row = Row(palette, role, top, bottom, selected)
        bindings[view] = row
        val id = identity(view, row)
        row.identity = id
        val start = if (old != null && old.index >= 0 && old.identity == id) old.index else GroupColorPool.preferred(id)
        paint(view,row,SurfaceInk.initialSlot(view,palette,start))
        if (listeners.put(view, Unit) == null) view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = register(v.rootView)
            override fun onViewDetachedFromWindow(v: View) {}
        })
        if (view.isAttachedToWindow) register(view.rootView)
    }
    fun updateSelection(view: View, selected: Boolean) {
        val row = bindings[view] ?: return
        if (row.selected != selected) {
            row.selected = selected
            if (row.index >= 0) paint(view,row,row.index)
        }
    }
    fun register(root: View) {
        if (roots.put(root, Unit) != null) return
        val weak = WeakReference(root)
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            private var last = emptyList<Pair<GroupColorPool.Key, WeakReference<View>>>()
            private var blue = emptyList<Boolean>()
            override fun onPreDraw(): Boolean {
                val view = weak.get() ?: return true
                val rows = collect(view)
                val same = rows.size == last.size && rows.indices.all {
                    rows[it].second === last[it].second.get() && rows[it].first == last[it].first &&
                        SurfaceInk.requiresBlue(rows[it].second) == blue[it]
                }
                if (!same) {
                    blue = rows.map { SurfaceInk.requiresBlue(it.second) }
                    applyRows(rows)
                    last = rows.map { it.first to WeakReference(it.second) }
                } else rows.forEach { (_, child) ->
                    val row = bindings[child] ?: return@forEach
                    if (!row.reconciled || row.enabled != child.isEnabled) {
                        paint(child, row, row.index)
                        row.reconciled = true
                    }
                }
                return true
            }
        })
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { roots.remove(v) }
        })
    }
    /** One window traversal, not one allocator per visual section. GONE
     * sections do not consume visible colors; on expansion existing preferences
     * are honored unless a new adjacency/uniqueness conflict requires repair. */
    private fun collect(root: View): List<Pair<GroupColorPool.Key, View>> {
        val result = mutableListOf<Pair<GroupColorPool.Key, View>>()
        fun visit(view: View, scope: Long) {
            if (view.visibility != View.VISIBLE) return
            val own = scopes[view] ?: scope
            bindings[view]?.let { result.add(GroupColorPool.Key(own, identity(view,it)) to view) }
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i), own)
        }
        visit(root, GroupColorPool.hash(root.context.javaClass.name))
        return result
    }
    internal fun reconcile(root: View) = applyRows(collect(root))
    private fun applyRows(rows: List<Pair<GroupColorPool.Key, View>>) {
        if (rows.isEmpty()) return
        val dark = bindings.getValue(rows.first().second).palette.darkTheme
        val keyList = rows.map { it.first }
        val repeated = keyList.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val prior = rows.filterNot { it.first in repeated }.mapNotNull { (key, view) ->
            (preferences[key] ?: if (keys.containsKey(view)) related[key.identity] else null)?.let { key to it }
        }.toMap()
        val blue = rows.map { (_,view) -> SurfaceInk.requiresBlue(view) }
        val assignments = if (blue.none { it }) GroupColorPool.assign(keyList, prior,dark)
            else GroupColorPool.assignConstrained(keyList,prior,blue,dark) { i,slot ->
                SurfaceInk.supportsBlue(bindings.getValue(rows[i].second).palette,slot)
            }
        rows.forEachIndexed { i, (key, view) ->
            val row = bindings[view] ?: return@forEachIndexed
            val index = assignments[i]
            if (!row.reconciled || row.index != index || row.enabled != view.isEnabled) paint(view,row,index)
            row.reconciled = true
            row.identity = key.identity
            if (key !in repeated) {
                preferences[key] = index
                if (keys.containsKey(view)) related[key.identity] = index
            }
        }
        // All existing object icons share the same cross-group/page allocation.
        // This runs AFTER the unmodified card allocator.
        val iconRows = rows.mapNotNull { (key, view) ->
            val icon = objectIcon(view) ?: return@mapNotNull null
            val card = bindings[view]?.index ?: return@mapNotNull null
            Triple(ObjectIconPool.Item(key, card), view, icon)
        }
        val iconPrior = iconRows.filterNot { it.first.key in repeated }.mapNotNull { (item, view, _) ->
            (iconPreferences[item.key] ?: if (keys.containsKey(view)) relatedIcons[item.key.identity] else null)
                ?.let { item.key to it }
        }.toMap()
        val iconAssignments = ObjectIconPool.assign(iconRows.map { it.first }, iconPrior,dark)
        iconRows.forEachIndexed { i, (item, view, icon) ->
            val index = iconAssignments[i]
            icon.applyIdentity(index)
            if (item.key !in repeated) {
                iconPreferences[item.key] = index
                if (keys.containsKey(view)) relatedIcons[item.key.identity] = index
            }
        }
    }
    private fun paint(view: View, row: Row, index: Int) {
        row.index = index; row.enabled = view.isEnabled
        val palette = row.palette
        val fill = when {
            !view.isEnabled -> palette.groupDisabledFill(index)
            row.selected -> palette.groupSelectedFill(index)
            else -> palette.groupFill(index)
        }
        val ink = palette.groupInk(fill)
        val shape = DiffuseDrawable(Diffusion.ordinary(fill,index), fill, true).apply {
            cornerRadii = floatArrayOf(row.top,row.top,row.top,row.top,row.bottom,row.bottom,row.bottom,row.bottom)
        }
        view.backgroundTintList = null
        view.background = shape
        view.paintGroupForeground(ink, ink, actionColors = palette, actionField = shape.active)
        objectIcon(view)?.let { icon ->
            if (icon.identityIndex < 0 || !ObjectIconPool.compatibleWithCard(index, icon.identityIndex,palette.darkTheme))
                icon.applyIdentity(ObjectIconPool.initial(index, row.identity,palette.darkTheme))
        }
    }
}
