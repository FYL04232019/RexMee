package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import com.rexmee.app.core.AutoMovieSearchHints
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.MediaAutoMovieQuery
import com.rexmee.app.core.MovieCandidatePolicy
import com.rexmee.app.core.MovieIdentity
import com.rexmee.app.core.MovieManualSearchPolicy
import com.rexmee.app.core.MovieTitleChoice

/**
 * One safe read-only TMDB selector per Media file. First recommendation stays
 * visible, alternatives are collapsed, and search remains inside the dialog.
 * A candidate isn't bound to a FID until the outer explicit confirmation.
 */
internal class TmdbCandidateReview(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val posterRows: MovieCandidatePosterRows,
    private val sourcePath: String,
    private val hints: AutoMovieSearchHints?,
    initialCandidates: List<DiscoveryTitle>,
    private val token: String?,
    private val valid: () -> Boolean,
    private val showSelectedSource: Boolean = true,
    private val candidatePolicy: MovieCandidatePolicy = MediaAutoMovieQuery.legacyPolicy,
    private val requireCurrent: () -> Unit = {},
    private val manualPolicy: MovieManualSearchPolicy? = null,
    private val allowSkip: Boolean = false,
    private val onSelectionChanged: () -> Unit = {}
) {
    private fun dp(x: Int) = activity.rexDp(x.toFloat()).toInt()
    private val byId = LinkedHashMap<Int, DiscoveryTitle>()
    private val selectedHost = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val listHost = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val alternativesHost = ui.column()
    private val searchInput: EditText = ui.input("搜索 TMDB 作品").apply {
        setText(hints?.primaryTitle.orEmpty())
        textSize = 14f
        isSingleLine = true
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
    }
    private val searchButton = ui.iconAction(
        com.rexmee.app.R.drawable.ms_search, "搜索 TMDB") { search() }
    private val searchSpinner = inlineLoadingSpinner(
        activity, RexMeeDialogs.palette(activity)).apply { visibility = View.GONE }
    val view = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private var expanded = false
    private var searchTicket = 0
    private var searching = false
    private var rowGeneration = 0
    private val defaultLocale = com.rexmee.app.storage.DefaultMovieTitle(activity).key()
    var namingPending = false
        private set

    var preselected = false
        private set
    var skipped = false
        private set
    var selected: DiscoveryTitle? = null
        private set
    var namingChoice: MovieTitleChoice? = null
        private set

    init {
        initialCandidates.forEach { byId[it.id] = it }
        selected = candidatePolicy.initial(byId.values,hints)
        preselected = selected != null
        expanded = byId.isNotEmpty() && selected == null
        val searchRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        searchRow.addView(searchInput,
            LinearLayout.LayoutParams(0, -2, 1f))
        val actionHolder = FrameLayout(activity).apply {
            addView(searchButton, FrameLayout.LayoutParams(-1, -1))
            addView(searchSpinner,
                FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }
        searchRow.addView(actionHolder,
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(8) })
        view.addView(searchRow)
        view.addView(selectedHost, LinearLayout.LayoutParams(-1, -2))
        ui.addSection(view, alternativesHost)
        searchInput.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                search()
                true
            } else false
        }
        render()
    }

    private fun ordered(): List<DiscoveryTitle> =
        candidatePolicy.ordered(byId.values,hints)

    private fun choose(movie: DiscoveryTitle) {
        if (!valid() || !candidatePolicy.accepts(movie)) return
        selected = movie
        preselected = false
        skipped = false
        namingChoice = null
        expanded = false
        render()
    }

    private fun render() {
        if (!valid()) return
        val generation = ++rowGeneration
        namingPending = false
        selectedHost.removeAllViews()
        val current = selected
        hints?.directoryEvidence?.let { selectedHost.addView(ui.caption("目录依据：" + it)) }
        if (current == null) {
            if (sourcePath.isNotBlank()) selectedHost.addView(ui.caption("文件：" + sourcePath).apply {
                maxLines = 3
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
            selectedHost.addView(ui.caption(if (byId.isEmpty()) "无匹配候选" else "请选择 TMDB 作品"))
        } else {
            posterRows.addRow(selectedHost, current, hints?.year?.takeIf { it > 0 } ?: (current.year.toIntOrNull() ?: 0),
                valid = { valid() && rowGeneration == generation && selected?.id == current.id },
                sourcePath = sourcePath.takeIf { showSelectedSource },
                posterToken = token,
                onClick = {
                    if (preselected) {
                        preselected = false
                        onSelectionChanged()
                    }
                },
                selectionChecked = true,
                initialNamingTitle = namingChoice?.title
                    ?: current.originalTitle.ifBlank { current.title },
                initialNamingLocale = namingChoice?.key ?: "original",
                autoSelectNamingLocale = defaultLocale.takeIf { namingChoice == null },
                onNamingLoading = { pending ->
                    if (rowGeneration == generation) namingPending = pending
                },
                onNamingSelected = { choice ->
                    if (valid() && selected?.id == current.id)
                        namingChoice = choice
                },
                matchingSummary = hints?.let {
                    "匹配评分：" + candidatePolicy.score(current, it) +
                        (if (candidatePolicy.isExact(current, it)) " · 精确匹配" else "")
                })
        }
        if (allowSkip) {
            val skip = android.widget.CheckBox(activity).trailingChoice(ui.rowPalette()).apply {
                text = "跳过此作品"
                isChecked = skipped
                setOnClickListener {
                    skipped = isChecked
                    preselected = false
                    selected = null
                    namingChoice = null
                    expanded = true
                    render()
                }
            }
            ui.group(selectedHost,listOf(skip),GroupRole.CHOICE)
        }
        onSelectionChanged()
        val ordered = ordered()
        val alternatives = ordered.filter { it.id != current?.id }
        alternativesHost.removeAllViews()
        (listHost.parent as? android.view.ViewGroup)?.removeView(listHost)
        listHost.removeAllViews()
        if (alternatives.isEmpty()) return
        val fold = ui.collapsible("候选作品 · " + alternatives.size + " 部", listHost,
            initiallyExpanded = expanded, role = GroupRole.CHOICE,
            onExpandedChanged = { if (valid()) { expanded = it; render() } })
        fold.getChildAt(0).colorKey("tmdb-candidates")
        alternativesHost.addView(fold)
        if (!expanded) return
        for (movie in alternatives.take(candidatePolicy.maxCandidates)) {
            posterRows.addRow(listHost, movie, hints?.year ?: 0,
                valid = { valid() && rowGeneration == generation },
                onClick = { choose(movie) }, posterToken = token, selectionChecked = false,
                onNamingSelected = { choice ->
                    if (valid() && rowGeneration == generation) {
                        selected = movie
                        preselected = false
                        skipped = false
                        namingChoice = choice
                        expanded = false
                        render()
                    }
                },
                matchingSummary = hints?.let {
                    "匹配评分：" + candidatePolicy.score(movie, it) +
                        (if (candidatePolicy.isExact(movie,it)) " · 精确匹配" else "")
                })
        }
    }

    private fun search() {
        if (!valid() || searching) return
        try { requireCurrent() } catch (e: Exception) {
            Toast.makeText(activity,e.message ?: "Media Organizer 不可用，请重新预览",Toast.LENGTH_LONG).show()
            return
        }
        val input = searchInput.text.toString()
        val identity = if (manualPolicy != null) manualPolicy.query(input,hints)
            else input.trim().takeIf { it.length in 2..180 }?.let { MovieIdentity(it,hints?.year ?: 0) }
        if (identity == null) {
            Toast.makeText(activity, "请输入有效片名", Toast.LENGTH_SHORT).show()
            return
        }
        val apiToken = token
        if (apiToken.isNullOrBlank()) {
            Toast.makeText(activity, "TMDB 未配置", Toast.LENGTH_SHORT).show()
            return
        }
        val ticket = ++searchTicket
        searching = true
        searchButton.isEnabled = false
        searchButton.visibility = View.INVISIBLE
        searchSpinner.visibility = View.VISIBLE
        Thread {
            val results = try {
                MetadataCapabilityHost.searchMovie(identity, apiToken)
            } catch (_: Exception) { emptyList() }
            activity.runOnUiThread {
                if (ticket != searchTicket || !valid()) return@runOnUiThread
                searching = false
                searchButton.isEnabled = true
                searchButton.visibility = View.VISIBLE
                searchSpinner.visibility = View.GONE
                try { requireCurrent() } catch (e: Exception) {
                    Toast.makeText(activity,e.message ?: "Media Organizer 不可用，请重新预览",Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                candidatePolicy.merge(byId,results)
                if (selected == null && !skipped) {
                    selected = candidatePolicy.initial(byId.values,hints)
                    preselected = selected != null
                }
                expanded = true
                render()
                if (results.isEmpty())
                    Toast.makeText(activity, "未找到候选或 TMDB 搜索失败",
                        Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    fun close() { searchTicket++; rowGeneration++; namingPending = false }
}
