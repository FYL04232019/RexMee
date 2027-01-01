package com.rexmee.app.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.rexmee.app.core.*

/** One controller per source work, independent of the number of files or episodes.
 * Only an explicit card action can modify the decision. The original evidence
 * and the current query page have different lifetimes. */
internal class WorkCandidateGroup<T : Any>(
    private val activity: Activity, private val ui: HubWidgets,
    private val decision: WorkSelection, initial: List<T>, private val term: String,
    private val id: (T) -> Int, private val valid: () -> Boolean,
    private val lookup: (String?) -> List<T>,
    private val bind: (LinearLayout,T,Boolean,ReviewCardControls,() -> Boolean) -> Unit,
    private val changed: () -> Unit, private val lockedId: Int? = null,
    private val initialFailure: String? = null,
    private val accepted: (List<T>) -> Unit = {}
) {
    val view = ui.column()
    val companionDetails = ui.column()
    private val selectedHost = ui.column()
    private val alternativesHost = ui.column()
    private val original = initial.distinctBy(id)
    private val evidence = original.associateByTo(linkedMapOf(),id)
    private var anchor = decision.id?.let(evidence::get) ?: original.firstOrNull()
    private var page: List<T>? = null
    private var expanded = false
    private var expandedOnce = false
    private var message: String? = null
    private var submitted: String? = null
    private var mainControls: ReviewCardControls? = null
    private var searchTicket = 0
    private var generation = 0
    private var listGeneration = 0
    private var closed = false
    private var busy = false
    private val searchInput = ui.input("搜索 TMDB 作品").apply {
        setText(term)
        textSize = 14f
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { search(); true } else false
        }
    }
    private val searchButton = ui.iconAction(com.rexmee.app.R.drawable.ms_search,"搜索 TMDB") { search() }
    private val spinner = inlineLoadingSpinner(activity,RexMeeDialogs.palette(activity))
    private val searchRow = ui.row().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(searchInput,LinearLayout.LayoutParams(0,-2,1f))
        val action = FrameLayout(activity).apply {
            addView(searchButton,FrameLayout.LayoutParams(-1,-1))
            val size = activity.rexDp(24f).toInt()
            addView(spinner,FrameLayout.LayoutParams(size,size,Gravity.CENTER))
        }
        val touch = activity.rexDp(48f).toInt()
        addView(action,LinearLayout.LayoutParams(touch,touch).apply { marginStart = activity.rexDp(12f).toInt() })
    }
    private fun loading(value: Boolean) {
        busy = value
        searchButton.isEnabled = !value
        searchButton.visibility = if (value) View.INVISIBLE else View.VISIBLE
        spinner.visibility = if (value) View.VISIBLE else View.GONE
    }

    init {
        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = Unit
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {
                if (submitted == null || submitted == s.toString()) return
                searchTicket++
                loading(false)
                message = null
                if (s.isNullOrBlank()) {
                    submitted = null
                    page = null
                } else {
                    page = emptyList()
                    message = "请搜索新关键词"
                }
                displayPage()
            }
        })
        loading(false)
        render()
    }

    // The header may restore the current card, never a search hit or a
    // placeholder. Keep the original preselection status across bulk toggles.
    val selectable get() = anchor != null
    val checked get() = decision.id != null
    private var restorePreselection = decision.preselected
    fun include(value: Boolean) {
        val movie = anchor ?: return
        if (closed || !valid() || value == checked) return
        if (!value) restorePreselection = decision.preselected
        decision.set(if (value) id(movie) else null,value && restorePreselection)
        searchTicket++
        loading(false)
        render()
        changed()
    }

    private fun choose(movie: T) {
        if (closed || !valid() || lockedId != null && id(movie) != lockedId) return
        restorePreselection = false
        decision.toggle(id(movie))
        anchor = movie
        if (decision.id != null) {
            searchTicket++
            loading(false)
            page = null
            submitted = null
            message = null
        }
        render()
        changed()
    }

    private fun render() {
        val stamp = ++generation
        view.removeAllViews()
        selectedHost.removeAllViews()
        if (decision.id == null) view.addView(searchRow)
        val current = anchor
        val controls = ReviewCardControls(alternativesHost,onSelect={ current?.let(::choose) },
            enabled=current != null,initiallyExpanded=expanded,onExpandedChanged={ open ->
                expanded = open
                if (open && original.size == 1 && !expandedOnce && page == null && !busy) request(null)
                else displayPage()
            })
        mainControls = controls
        if (current != null) {
            bind(selectedHost,current,decision.id == id(current),controls) { !closed && stamp == generation && valid() }
        } else {
            // No catalog identity: show only the source query and unavailable
            // state. No fake ID, score or selectable recommendation.
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                applyCardGeometry()
            }
            controls.bindLeading(row,ui.rowPalette())
            val poster = RexMeeArtworkView(activity).apply { setImageResource(com.rexmee.app.R.drawable.ms_image) }
            row.addView(poster,LinearLayout.LayoutParams(activity.rexDp(84f).toInt(),activity.rexDp(126f).toInt()))
            val labels = ui.column()
            if (term.isNotBlank()) labels.addView(ui.text(term,14f,true))
            labels.addView(ui.caption(if (initialFailure == null) "无匹配候选" else "匹配未完成"))
            row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
            controls.bindTrailing(row,ui.rowPalette().text)
            controls.refresh(ReviewChoice.NONE)
            selectedHost.addView(row,ui.groupRow(row,0,1,current=false,role=GroupRole.CHOICE))
        }
        ui.addSection(view,selectedHost)
        initialFailure?.let { ui.addSection(view,ui.auditSummary("初次查询失败 · $it",FlowTone.WARNING)) }
        ui.addSection(view,alternativesHost)
        view.addView(companionDetails)
        displayPage()
    }

    private fun displayPage() {
        val stamp = ++listGeneration
        alternativesHost.removeAllViews()
        alternativesHost.visibility = if (expanded) View.VISIBLE else View.GONE
        if (!expanded) return
        val current = anchor?.let(id)
        val alternatives = (page ?: evidence.values.toList()).filter { id(it) != current }
        val caption = when {
            busy -> "正在搜索 TMDB…"
            message != null -> message
            page?.isEmpty() == true -> "未找到匹配作品"
            page != null && alternatives.isEmpty() -> "搜索结果仅包含当前作品"
            alternatives.isEmpty() -> "没有其他候选"
            lockedId != null -> "源文件或目录已有核实的作品 ID，其他身份不可选"
            page != null -> "搜索结果 · 请选择 TMDB 作品"
            decision.id == null -> "请选择 TMDB 作品"
            else -> null
        }
        if (caption != null) alternativesHost.addView(ui.caption(caption))
        for (movie in alternatives) {
            val controls = ReviewCardControls(null,onSelect={ choose(movie) },enabled=lockedId == null)
            bind(alternativesHost,movie,false,controls) { !closed && stamp == listGeneration && valid() }
        }
    }

    private fun search() {
        if (closed || !valid() || decision.id != null) return
        expanded = true
        mainControls?.setExpanded(true)
        request(searchInput.text.toString())
    }

    private fun request(input: String?) {
        if (closed || !valid()) return
        val ticket = ++searchTicket
        submitted = input
        if (input != null) page = emptyList()
        message = null
        loading(true)
        displayPage()
        Thread {
            val result = try { Result.success(lookup(input).distinctBy(id)) }
                catch (e: Exception) { Result.failure(e) }
            activity.runOnUiThread {
                if (closed || ticket != searchTicket || !valid()) return@runOnUiThread
                loading(false)
                result.onSuccess { hits ->
                    accepted(hits)
                    hits.forEach { evidence.putIfAbsent(id(it),it) }
                    if (input == null) expandedOnce = true else page = hits
                }.onFailure { error ->
                    message = "搜索失败 · " + (error as Exception).searchReason()
                }
                displayPage()
            }
        }.start()
    }

    fun close() { closed = true; searchTicket++; generation++; listGeneration++ }
}

/** Movie adapter. Keep the signed ranking and original match independent of manual searches. */
internal class TmdbCandidateReview(
    private val activity: Activity, private val ui: HubWidgets,
    private val posterRows: MovieCandidatePosterRows,
    private val hints: AutoMovieSearchHints?, initialCandidates: List<DiscoveryTitle>,
    private val token: String?, private val valid: () -> Boolean,
    private val candidatePolicy: MovieCandidatePolicy = MediaAutoMovieQuery.legacyPolicy,
    private val requireCurrent: () -> Unit = {},
    private val manualPolicy: MovieManualSearchPolicy? = null,
    initialFailure: String? = null,
    private val onSelectionChanged: () -> Unit = {}
) {
    private val byId = LinkedHashMap<Int, DiscoveryTitle>().apply { candidatePolicy.merge(this,initialCandidates) }
    private val selection = WorkSelection(candidatePolicy.initial(byId.values,hints)?.id)
    private val names = mutableMapOf<Int,MovieTitleChoice>()
    private val defaultLocale = com.rexmee.app.storage.DefaultMovieTitle(activity).key()
    private val evidence = mutableMapOf<DiscoveryTitle,MatchEvidence>()
    private fun match(movie: DiscoveryTitle) = hints?.let {
        evidence.getOrPut(movie) { MatchEvidence(candidatePolicy.score(movie, it),candidatePolicy.isExact(movie,it)) }
    }
    val selectedMatch get() = selected?.let(::match)
    val preselected get() = selection.preselected
    val selected: DiscoveryTitle? get() = selection.id?.let(byId::get)
    val namingChoice: MovieTitleChoice? get() = selection.id?.let(names::get)
    var namingPending = false
        private set

    private fun search(input: String?): List<DiscoveryTitle> {
        requireCurrent()
        val apiToken = requireNotNull(token?.takeIf { it.isNotBlank() }) { "TMDB 未配置" }
        val identity = if (input == null) MovieIdentity(hints?.primaryTitle ?: byId.values.first().title,0)
            else requireNotNull(requireNotNull(manualPolicy) { "请更新 Media Organizer" }.query(input)) { "请输入有效片名" }
        val results = MetadataCapabilityHost.searchMovie(identity, apiToken)
        requireCurrent()
        return candidatePolicy.ordered(results.filter(candidatePolicy::accepts).distinctBy { it.id },hints)
    }

    private val group = WorkCandidateGroup(activity,ui,selection,byId.values.toList(),hints?.primaryTitle.orEmpty(),
        DiscoveryTitle::id,valid,::search,bind={ host,movie,checked,controls,active ->
            if (controls.details != null) namingPending = false
            posterRows.addRow(host,movie,hints?.year ?: 0,active,posterToken=token,
                controls=controls,selectionChecked=checked,
                initialNamingTitle=names[movie.id]?.title,initialNamingLocale=names[movie.id]?.key ?: "original",
                autoSelectNamingLocale=defaultLocale.takeIf { checked && names[movie.id] == null },
                onNamingLoading={ pending -> if (active()) { namingPending = pending; onSelectionChanged() } },
                onNamingSelected={ if (active()) names[movie.id] = it },
                matchingSummary = match(movie)?.label)
        },changed=onSelectionChanged,initialFailure=initialFailure,
        accepted={ results -> candidatePolicy.merge(byId,results) })
    val companionDetails get() = group.companionDetails
    val view get() = group.view
    fun close() { group.close(); namingPending = false }
}
