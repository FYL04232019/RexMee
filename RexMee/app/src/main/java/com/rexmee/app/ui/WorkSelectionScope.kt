package com.rexmee.app.ui

import android.widget.CheckBox

/** Primary keys govern eligibility. Optional choices are owned by their display
 * page, so even a season with only one episode keeps its own artwork. */
internal class WorkSelectionScope(private val pages: WorkPages,
    private val selected: MutableSet<String>, private val all: CheckBox,
    private val changed: () -> Unit) {
    private class Option(val page: () -> WorkPages.Page?, val checked: () -> Boolean,
        val set: (Boolean) -> Unit)
    private val options = mutableListOf<Option>()
    private val cards = mutableListOf<Pair<WorkPages.Page,ReviewCardControls>>()
    private val primaries = mutableMapOf<String,CheckBox>()
    private val dependent = mutableListOf<() -> Unit>()
    private val incomplete = mutableSetOf<WorkPages.Page>()
    var updating = false
        private set

    init {
        pages.changed = ::refresh
        all.setOnClickListener { set(pages.current,state(pages.current) != ReviewChoice.ALL) }
    }
    fun primary(key: String,box: CheckBox) { primaries[key] = box }

    fun option(page: WorkPages.Page, keys: Set<String>, box: CheckBox,
               checked: () -> Boolean, change: (Boolean) -> Unit) {
        // Disabled rows show the effective selection. Keep the preference
        // separately so toggling a video never grants new companion consent.
        box.setOnCheckedChangeListener { _,value ->
            if (!updating) {
                change(value)
                changed()
            }
        }
        dependent.add {
            box.isEnabled = keys.any { it in selected }
            box.isChecked = box.isEnabled && checked()
        }
        if (keys.isNotEmpty()) options.add(Option({ page },checked,change))
    }
    fun subtitle(owner: () -> String?, checked: () -> Boolean, set: (Boolean) -> Unit) {
        options.add(Option({ owner()?.let(pages::owner) },checked,set))
    }
    fun card(page: WorkPages.Page, poster: (() -> Unit)? = null): ReviewCardControls {
        val control = ReviewCardControls(page.body,onSelect={
            set(page,page.keys.none { it in selected })
        },onPoster=poster,enabled=page.keys.isNotEmpty(),enter=page::enter)
        cards.add(page to control)
        return control
    }
    private fun state(page: WorkPages.Page): ReviewChoice {
        val choice = workChoice(page.keys,selected)
        return if (choice == ReviewChoice.ALL && page in incomplete) ReviewChoice.PARTIAL else choice
    }
    private fun set(page: WorkPages.Page,include: Boolean) {
        updating = true
        try {
            page.keys.forEach { primaries.getValue(it).isChecked = include }
            options.forEach { if (it.page()?.let(page::contains) == true) it.set(include) }
        } finally { updating = false }
        changed()
    }
    fun refresh() {
        updating = true
        try { dependent.forEach { it() } } finally { updating = false }
        incomplete.clear()
        for (option in options) if (!option.checked()) {
            var page = option.page()
            while (page != null && incomplete.add(page)) page = page.parent
        }
        cards.forEach { (page,control) -> control.refresh(state(page)) }
        all.isEnabled = pages.current.keys.isNotEmpty()
        all.showChoice(state(pages.current))
    }
}
