package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.extensions.*

internal fun WorkTransfer.Action.label() = when (this) {
    WorkTransfer.Action.ORGANIZE -> "整理"
    WorkTransfer.Action.SCRAPE -> "刮削"
    WorkTransfer.Action.PUBLISH -> "上架"
    WorkTransfer.Action.RETURN -> "下架"
}

internal class HierarchyReviewSheet(private val activity: Activity, private val colors: RexMeeColors,
                                   private val posters: MovieCandidatePosterRows,
                                   private val token: String?,
                                   private val search: (HierarchyReview,IndexedSource,String?) -> List<CatalogOption>) {
    private val ui = HubWidgets(activity,colors)
    // File names can change on replan. A replacement can only retain consent
    // for the same existing FID and image. Never carry it across works.
    private data class Slot(val type: String, val id: Int, val level: String,
        val season: Int?, val file: String?, val kind: String?, val replacement: String?, val url: String?)
    private val remembered = mutableMapOf<Slot,Boolean>()
    private data class SubtitleChoice(val owner: String, val work: Int, val season: Int)
    private val rememberedSubtitles = mutableMapOf<String,SubtitleChoice?>()
    private val rememberedCompanions = mutableMapOf<Triple<String,Int,String>,Boolean>()
    private fun slot(row: HierarchyItem, asset: HierarchyAsset) =
        Slot(row.source.type,row.option.id,asset.level,row.source.branch.takeIf { asset.level == "branch" },
            row.key.takeIf { asset.level == "leaf" },asset.kind,asset.replace?.fid,asset.url)

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun body() = column().apply {
        val pad = activity.rexDp(12f).toInt()
        setPadding(pad,pad/2,pad,pad)
    }
    private fun CatalogOption.card(type: String) = DiscoveryTitle(id,title,original,"",year,null,poster,type)

    private fun candidate(host: LinearLayout, option: CatalogOption, src: IndexedSource,
                          language: String, chosen: MovieTitleChoice?, selected: Boolean,
                          valid: () -> Boolean, pick: (() -> Unit)? = null,
                          controls: ReviewCardControls? = null,
                          loading: (Boolean) -> Unit = {},
                          change: (MovieTitleChoice) -> Unit) {
        val title = chosen?.title ?: if (pick != null && language == "original")
            option.original.ifBlank { option.title } else option.title
        val key = chosen?.key ?: option.choices.firstOrNull { it.title == title && it.key == language }?.key
        val lookup = token.takeIf { pick != null && src.type == "movie" && option.choices.isEmpty() }
        posters.addRow(host,option.card(src.type),src.year ?: 0,valid,onClick=pick,
            initialNamingTitle=title,initialNamingLocale=key.orEmpty(),titles=option.choices.takeUnless { lookup != null },
            posterToken=lookup,autoSelectNamingLocale=language.takeIf { lookup != null && chosen == null && selected },
            onNamingLoading=loading,onNamingSelected=change,selectionChecked=selected.takeIf { pick != null || controls != null },controls=controls,
            matchingSummary=option.score?.let { MatchEvidence(it,option.exact).label })
    }

    private fun notices(host: LinearLayout, skipped: List<String>) {
        for ((reason,paths) in skipped.groupBy { it.substringAfter(" · ") }.filterKeys {
            it != "已选择跳过" && it != "未选择"
        }) {
            host.addView(ui.auditSummary("$reason · ${paths.size} 项",FlowTone.WARNING))
            ui.addSection(host,ui.collapsible("查看文件",ui.caption(paths.joinToString("\n") {
                it.substringBefore(" · ")
            }),compact=true))
        }
    }

    fun identify(review: HierarchyReview, next: (HierarchyReview,Map<String,Int>) -> Unit) {
        val pending = review.rows.filter { it.id == null }.groupBy { it.group }
        if (pending.isEmpty() && review.rows.isNotEmpty()) return next(review,emptyMap())
        var named = review
        var titleLoading = 0
        val ranked = pending.mapValues { (_,rows) -> rows.rankedOptions() }
        // Initialize once, independently of verified IDs and later search pages.
        val decisions = ranked.mapValues { (_,options) -> WorkSelection(options.firstOrNull()?.id) }
        val verifiedRows = review.rows.filter { it.id != null }
        val verifiedSelected = verifiedRows.mapTo(mutableSetOf()) { it.source.file.fid }
        val host = body()
        val summary = FlowStatusCard(activity,colors,
            if (review.rows.isEmpty()) review.action.label() + "预览失败" else "预览审核",
            if (review.rows.isEmpty()) FlowTone.WARNING else FlowTone.PREVIEW)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setCustomTitle(flowHeading(activity,summary)).setView(host).setNegativeButton("取消",null)
            .apply { if (review.rows.isNotEmpty()) setPositiveButton("下一步",null) }.create()
        val groups = mutableListOf<WorkCandidateGroup<CatalogOption>>()
        val all = if (review.rows.isEmpty()) null else summary.selectAll()
        all?.setOnClickListener {
            val include = groups.any { it.selectable && !it.checked }
            groups.forEach { it.include(include) }
        }
        fun refresh() {
            val eligible = groups.filter { it.selectable }
            all?.isEnabled = eligible.isNotEmpty()
            all?.showChoice(when {
                eligible.none { it.checked } -> ReviewChoice.NONE
                eligible.all { it.checked } -> ReviewChoice.ALL
                else -> ReviewChoice.PARTIAL
            })
            val unresolved = decisions.values.count { it.id == null }
            val confirmed = review.rows.count { if (it.id != null) it.source.file.fid in verifiedSelected else (decisions[it.group]?.id ?: 0) > 0 }
            val preselected = review.rows.count { decisions[it.group]?.preselected == true }
            val suggested = if (preselected > 0) " · 已预选 $preselected 项" else ""
            summary.updateSummary("待确认 $unresolved 部 · 已确认 ${confirmed-preselected} 项$suggested · 跳过 ${review.skipped.size + verifiedRows.size - verifiedSelected.size} 项")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = confirmed > 0 && titleLoading == 0
        }
        fun attach(rows: List<IndexReview>, decision: WorkSelection, verified: Int? = null) {
            val src = rows.first().source
            val original = if (verified == null) ranked.getValue(rows.first().group) else rows.rankedOptions()
            val options = if (verified == null) original else listOf(
                original.firstOrNull { it.id == verified } ?: CatalogOption(verified,src.query,
                    src.year?.toString().orEmpty(),src.query,null,false,emptyList()))
            val keys = rows.mapTo(linkedSetOf()) { it.source.file.fid }
            val controller = WorkCandidateGroup(activity,ui,decision,options,src.query,CatalogOption::id,
                { dialog.isShowing },{ input -> search(review,src,input) },
                bind={ parent,option,selected,controls,active ->
                    candidate(parent,option,src,review.language,named.title(src,option.id),selected,
                        active,pick=controls.onSelect.takeIf { controls.enabled },controls=controls,
                        loading={ busy ->
                            titleLoading += if (busy) 1 else -1
                            refresh()
                        }) { choice ->
                        named = named.titled(src,option.id,choice)
                        refresh()
                    }
                },changed={
                    if (verified != null) {
                        if (decision.id == null) verifiedSelected.removeAll(keys) else verifiedSelected.addAll(keys)
                    }
                    refresh()
                },lockedId=verified,initialFailure=rows.firstNotNullOfOrNull { it.searchFailure },
                accepted={ hits ->
                    // Preserve the original evidence per file. A manual result is
                    // eligible for explicit review only, never a verified ID.
                    if (verified == null) named = named.copy(rows=named.rows.map { row ->
                        if (row.source.file.fid !in keys) row else
                            row.copy(options=(row.options + hits).distinctBy { it.id })
                    })
                })
            groups.add(controller)
            ui.addSection(host,controller.view)
        }
        for (rows in verifiedRows.groupBy { it.source.type to it.id }.values) {
            val verified = requireNotNull(rows.first().id)
            attach(rows,WorkSelection(verified),verified)
        }
        for ((group,rows) in pending) attach(rows,decisions.getValue(group))
        dialog.setOnDismissListener { groups.forEach { it.close() } }
        notices(host,review.skipped)
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (!it.isEnabled || !dialog.isShowing) return@setOnClickListener
            val choices = pending.values.flatten().associate { row ->
                row.source.file.fid to (decisions.getValue(row.group).id ?: 0)
            }
            dialog.dismiss()
            val unchecked = verifiedRows.filter { it.source.file.fid !in verifiedSelected }.map { it.source.file.fid }.toSet()
            val scoped = named.copy(rows=named.rows.map { row ->
                if (row.source.file.fid in unchecked) row.copy(id=null) else row
            })
            next(scoped,choices + unchecked.associateWith { 0 })
        }
    }

    /** Only genuinely ambiguous, verified season choices reach this sheet. */
    fun seasons(review: HierarchyReview, candidates: List<UnresolvedSeason>, next: (HierarchyReview) -> Unit) {
        if (candidates.isEmpty()) return next(review)
        val host = body()
        val groups = candidates.map { listOf(it) }
        val selections = review.seasonSelections.toMutableMap()
        val summary = FlowStatusCard(activity,colors,"确认季号",FlowTone.PREVIEW)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setCustomTitle(flowHeading(activity,summary)).setView(host)
            .setNegativeButton("取消",null).setPositiveButton("下一步",null).create()
        fun refresh() {
            val pending = candidates.count { it.fid !in selections }
            summary.updateSummary("待确认 $pending 项")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = pending == 0
        }
        for (group in groups) {
            val first = group.first()
            val options = first.candidates + SeasonCandidate(UNRESOLVED_SEASON,"暂不处理")
            val saved = group.map { selections[it.fid]?.takeIf { pick -> pick.workId == it.id }?.number }.distinct().singleOrNull()
            val selected = saved?.takeIf { value -> options.any { it.number == value } }
            val title = ui.field("作品 · 季号待确认",first.work,GroupRole.PLAN)
            ui.addSection(host,title)
            ui.addSection(host,ui.collapsible("查看文件 · ${group.size} 项",
                ui.caption(group.joinToString("\n") { it.filename }),compact=true))
            val controls = options.map { option ->
                val label = if (option.number == UNRESOLVED_SEASON) option.label else
                    "第 ${option.number} 季" + option.label.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                radioChoice(activity,colors,label,selected == option.number)
            }
            val block = ui.column()
            fun pick(number: Int) {
                group.forEach { selections[it.fid] = SeasonPick(it.id,number) }
                controls.forEachIndexed { i,control ->
                    control.isChecked = options[i].number == number
                    control.isSelected = control.isChecked
                    control.layoutParams = ui.groupRow(control,i,controls.size,control.isChecked,GroupRole.CHOICE)
                }
                refresh()
            }
            for ((i,control) in controls.withIndex()) {
                control.colorKey("season:${first.id}:${options[i].number}")
                block.addView(control,ui.groupRow(control,i,controls.size,control.isChecked,GroupRole.CHOICE))
                control.setOnClickListener { pick(options[i].number) }
            }
            if (selected == null) group.forEach { selections.remove(it.fid) }
            ui.addSection(host,block)
        }
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (!it.isEnabled) return@setOnClickListener
            dialog.dismiss()
            next(review.copy(seasonSelections=selections))
        }
    }

    fun show(plan: HierarchyPlan, execute: (HierarchyApproval) -> Unit, excluded: Set<String>,
             recheck: (HierarchyReview, Set<String>) -> Unit) {
        val host = body()
        val verb = plan.review.action.label()
        val selected = plan.items.filter { it.reason == null && it.key !in excluded }.mapTo(mutableSetOf()) { it.key }
        val supplies = mutableSetOf<String>()
        val excludedCompanions = mutableSetOf<String>()
        val subtitleOwners = plan.defaultSubtitleOwners.toMutableMap()
        fun choiceFor(row: HierarchyItem) = SubtitleChoice(row.key,row.option.id,row.source.branch)
        for ((fid,choice) in rememberedSubtitles) {
            subtitleOwners.remove(fid)
            if (choice != null && plan.subtitleOptions[fid]?.containsKey(choice.owner) == true &&
                plan.items.any { choiceFor(it) == choice }) subtitleOwners[fid] = choice.owner
        }
        fun assign(fid: String, owner: String?) {
            if (owner == null) subtitleOwners.remove(fid) else subtitleOwners[fid] = owner
            rememberedSubtitles[fid] = owner?.let { key -> choiceFor(plan.items.single { it.key == key }) }
        }
        val subtitleRows = mutableListOf<(HierarchyInformation) -> Unit>()
        val category = ui.caption("")
        val summary = FlowStatusCard(activity,colors,verb + "审核",FlowTone.PREVIEW)
        val failure = ui.auditSummary("",FlowTone.WARNING)
        host.addView(failure)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setCustomTitle(flowHeading(activity,summary)).setView(host)
            .setNegativeButton("取消",null).setPositiveButton("确认$verb",null).create()
        var approval: HierarchyApproval? = null
        var replan = false
        val invalidTitles = mutableMapOf<Pair<String,Int>,String>()
        val information = HierarchyInformation(plan.items,emptyList())
        val pages = WorkPages(host,plan.items,summary)
        pages.attach(dialog)
        pages.root.body.addView(category)
        val artworkPickers = mutableListOf<TmdbArtworkPicker>()
        lateinit var scope: WorkSelectionScope
        fun refresh() {
            if (scope.updating) return
            scope.refresh()
            val activeOwners = subtitleOwners.filterValues { it in selected }
            val result = runCatching { HierarchyApproval.freeze(plan,selected,supplies,excludedCompanions,activeOwners) }
            approval = result.getOrNull().takeIf { invalidTitles.isEmpty() }
            val steps = approval?.steps.orEmpty()
            summary.updateSummary("已选 ${selected.size} 项 · ${steps.size} 步 · 跳过 ${plan.skipped.size + plan.items.size - selected.size} 项")
            val current = HierarchyInformation(plan.items,steps,excludedCompanions=excludedCompanions)
            information.refresh(current,selected,result.isSuccess)
            subtitleRows.forEach { it(current) }
            category.text = current.category()
            category.visibility = if (category.text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            val problem = result.exceptionOrNull() ?: invalidTitles.values.firstOrNull()?.let(::IllegalArgumentException)
            failure.text = if (problem == null) "" else problem.message?.takeIf { it.isNotBlank() }
                ?: "执行计划无法核实，请重新审核"
            failure.visibility = if (problem == null) android.view.View.GONE else android.view.View.VISIBLE
            if (problem == null && steps.isEmpty() && selected.isNotEmpty()) {
                failure.text = "已到位，无需写入"
                failure.visibility = android.view.View.VISIBLE
            }
            replan = invalidTitles.isEmpty() && result.exceptionOrNull() is SelectionReviewNeeded
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                text = if (replan) "按所选重新审核" else "确认$verb"
                isEnabled = selected.isNotEmpty() && (approval != null || replan)
            }
        }
        scope = WorkSelectionScope(pages,selected,summary.selectAll(),::refresh)
        fun choice(label: String, checked: Boolean, change: (Boolean) -> Unit) =
            CheckBox(activity).trailingChoice(colors).apply {
                text = label
                minimumHeight = activity.rexDp(48f).toInt()
                isChecked = checked
                setOnCheckedChangeListener { _,value -> change(value); refresh() }
            }
        val owners = plan.items.filter { it.reason == null }.flatMap { row -> row.assets.map { it.paths to row.key } }
            .groupBy({ it.first },{ it.second })
        information.render(ui,pages,
            navigate = { scope.card(it) },
            compound = { work,rows,details ->
                val first = rows.first()
                val option = first.option
                val picker = first.gallery?.takeIf { it.posters.isNotEmpty() || it.backdrops.isNotEmpty() }?.let { gallery ->
                    val existing = rows.flatMap { it.existing } + rows.flatMap { it.members.drop(1) + it.sharedMembers }.map { it.target }
                    TmdbArtworkPicker(activity,ui,gallery,plan.review.title(first.source,option.id)?.key ?: plan.review.language,
                        first.originalLanguage,existing.any { it.substringAfterLast('/').startsWith("poster.",true) },
                        existing.any { it.substringAfterLast('/').startsWith("fanart.",true) },
                        missingOnly=!plan.reviewedMovieReplacement).also { picker ->
                        val prior = plan.review.movieArtwork[option.id]
                        picker.restore(prior?.first,prior?.second)
                        artworkPickers.add(picker)
                    }
                }
                val controls = scope.card(details,picker?.let { art -> {
                    art.showChoices {
                        val choice = art.selectedPosterUrl() to art.selectedBackdropUrl()
                        val previous = plan.review.movieArtwork[option.id] ?: (null to null)
                        if (choice != previous && dialog.isShowing) {
                            approval = null
                            val unchecked = plan.items.filter { it.reason == null && it.key !in selected }
                                .mapTo(mutableSetOf()) { it.key }
                            val updated = plan.review.copy(movieArtwork=plan.review.movieArtwork + (option.id to choice))
                            dialog.dismiss()
                            recheck(updated,unchecked)
                        }
                    }
                } })
                candidate(work,option,first.source,plan.review.language,plan.review.title(first.source,option.id),
                    details.keys.any { it in selected },{ dialog.isShowing },controls=controls) { title ->
                    val key = first.source.type to option.id
                    val invalid = runCatching { MediaScrapeNaming.safeTitle(title.title) }.exceptionOrNull()
                    if (invalid != null) {
                        invalidTitles[key] = invalid.message.orEmpty()
                        refresh()
                    } else {
                        val corrected = invalidTitles.remove(key) != null
                        if (title == plan.review.title(first.source,option.id)) {
                            if (corrected) refresh()
                            return@candidate
                        }
                        approval = null
                        dialog.dismiss()
                        val unchecked = plan.items.filter { it.reason == null && it.key !in selected }
                            .mapTo(mutableSetOf()) { it.key }
                        val review = plan.review.copy(
                            rows=plan.review.rows.filter { row -> plan.items.any { it.key == row.source.file.fid } },
                            skipped=plan.skipped).titled(first.source,option.id,title)
                        recheck(review,unchecked)
                    }
                }
            },
            select = { row ->
                choice("",row.key in selected) {
                    if (it) selected.add(row.key) else selected.remove(row.key)
                }.apply {
                    contentDescription = "选择 " + row.name.filename
                    isEnabled = row.reason == null; if (isEnabled) scope.primary(row.key,this)
                }
            },
            memberToggle = { member,page ->
                val rows = plan.items.filter { member in it.members.drop(1) || member in it.sharedMembers }
                val owner = rows.first()
                val key = Triple(owner.source.type,owner.option.id,member.file.fid)
                val checked = rememberedCompanions[key] ?: true
                if (!checked) excludedCompanions.add(member.file.fid)
                CheckBox(activity).trailingChoice(colors).apply {
                    contentDescription = "选择配套文件 · " + member.file.name
                    scope.option(page,rows.filter { it.reason == null }.mapTo(hashSetOf()) { it.key },
                        this,{ member.file.fid !in excludedCompanions }) {
                        rememberedCompanions[key] = it
                        if (it) excludedCompanions.remove(member.file.fid) else excludedCompanions.add(member.file.fid)
                    }
                }
            },
            toggle = { asset,page ->
                owners[asset.paths]?.let { keys ->
                    val replace = asset.replace != null
                    val slot = slot(plan.items.first { it.key == keys.first() },asset)
                    val checked = remembered[slot] ?: (!replace || asset.chosen)
                    if (checked) supplies.addAll(asset.paths)
                    CheckBox(activity).trailingChoice(colors).apply {
                        contentDescription = (if (replace) "同名替换" else "补齐") + " · " + asset.paths.joinToString("、")
                        scope.option(page,keys.toSet(),this,{ supplies.containsAll(asset.paths) }) {
                            remembered[slot] = it
                            if (it) supplies.addAll(asset.paths) else supplies.removeAll(asset.paths.toSet())
                        }
                    }
                }
            })
        // A physical subtitle appears once, even when only one of its many
        // possible owners is in the current selection.
        for ((fid,options) in plan.subtitleOptions) {
            val source = options.values.first().file
            val block = ui.column()
            var placement = subtitleOwners[fid] ?: plan.defaultSubtitleOwners[fid]
            val unassigned = pages.common(options.keys).let { page ->
                // A single reviewed episode need not be the only video in its source folder.
                if (page.depth == 3) requireNotNull(page.parent) else page
            }
            fun eligible() = placement?.takeIf { it in pages.root.keys && it in options }
            scope.subtitle(::eligible,{ fid in subtitleOwners }) { include ->
                assign(fid,if (include) eligible() else null)
            }
            val label = "选择字幕归属 · " + source.name
            fun chooseOwner() {
                val owners = plan.items.filter { it.key in selected && it.key in options }
                val labels = listOf("保留原位") + owners.map { it.target + "\n" + it.source.file.path }
                RexMeeDialogs.options(activity,"选择字幕归属 · " + source.name,labels.toTypedArray(),
                    owners.indexOfFirst { it.key == subtitleOwners[fid] } + 1) { index ->
                    if (dialog.isShowing) {
                        if (index != 0) placement = owners[index-1].key
                        assign(fid,if (index == 0) null else placement)
                        refresh()
                    }
                }
            }
            subtitleRows.add { current ->
                val owner = subtitleOwners[fid]?.takeIf { it in selected }
                val member = options[owner]
                block.removeAllViews()
                val target = (placement?.let(pages::owner) ?: unassigned).companions
                if (block.parent !== target) {
                    (block.parent as? LinearLayout)?.let { previous ->
                        previous.removeView(block)
                        if (previous.childCount == 0) previous.visibility = android.view.View.GONE
                    }
                    target.visibility = android.view.View.VISIBLE
                    ui.addSection(target,block)
                }
                val default = eligible()?.takeIf { it in selected }
                val toggle = if (default != null) {
                    choice("",member != null) { assign(fid,if (it) default else null) }.apply {
                        contentDescription = "选择配套文件 · " + source.name
                    }
                } else ui.iconAction(com.rexmee.app.R.drawable.ms_more_horiz,label) { chooseOwner() }.apply {
                    isEnabled = options.keys.any { it in selected }
                }
                val action = when {
                    member == null -> "选择归属 · 未选保留原位"
                    approval == null -> "待重新审核"
                    else -> current.companionAction(member)
                }
                ui.businessFile(block,member?.target?.substringAfterLast('/'),source.name,
                    if (default != null && member != null) "$action · 调整归属" else action,
                    bindAction={ view -> if (default != null) {
                        view.contentDescription = label
                        view.setOnClickListener { chooseOwner() }
                    } },
                    fullPath=member?.target,originalFullPath=source.path,selection=toggle,companion=true,
                    relativeDir=(member?.target ?: source.path).substringBeforeLast('/'))
            }
        }
        notices(pages.root.body,plan.skipped)
        dialog.setOnDismissListener { artworkPickers.forEach { it.close() } }
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (!it.isEnabled || !dialog.isShowing) return@setOnClickListener
            if (replan) {
                dialog.dismiss()
                recheck(plan.restrictTo(selected),emptySet())
                return@setOnClickListener
            }
            val frozen = approval ?: return@setOnClickListener
            dialog.dismiss()
            execute(frozen)
        }
    }
}
