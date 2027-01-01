package com.rexmee.app.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.extensions.*
import com.rexmee.app.core.extensions.WorkTransfer.Kind

/** Scope is supplied by the signed asset specification even for an alternate
 * physical location outside the owning season. Never infer it from step.owner. */
internal data class ScopedMaterial(val level: String, val type: String, val paths: List<String>,
    val original: String?, val asset: HierarchyAsset?, val member: HierarchyMember? = null)

internal class HierarchyInformation(val items: List<HierarchyItem>, val steps: List<HierarchyStep>,
                                   val report: HierarchyReport? = null,
                                   val excludedCompanions: Set<String> = emptySet()) {
    // A selection can turn a whole-folder transfer into individual moves.
    // Keep the views and their focus, and rebind from the new immutable queue.
    private val actions = mutableListOf<(HierarchyInformation,Set<String>,Boolean) -> Unit>()
    private fun bind(rows: List<HierarchyItem>, label: (HierarchyInformation) -> String): ((TextView) -> Unit)? {
        if (report != null) return null
        val keys = rows.filter { it.reason == null }.map { it.key }
        return { view ->
            actions.add { current,selected,ready ->
                view.text = when {
                    keys.isEmpty() -> "不可执行"
                    keys.none { it in selected } -> "未选择"
                    !ready -> "待重新审核"
                    else -> label(current)
                }
            }
        }
    }
    fun refresh(current: HierarchyInformation, selected: Set<String>, ready: Boolean) {
        actions.forEach { it(current,selected,ready) }
    }

    private val byPath = steps.associateBy { it.reviewedTarget }
    private val bySource = steps.filter { it.sourceId != null }.groupBy { it.sourceId }
    private val done = report?.verifiedSteps.orEmpty()
    private data class Evidence(val action: String = "", val issue: String? = null)

    private fun evidence(queue: List<HierarchyStep>): Evidence {
        val actions = linkedSetOf<String>()
        val issues = linkedSetOf<String>()
        for (step in queue) {
            val action = when (step.kind) {
                Kind.SUPPLY -> when {
                    step.asset?.replace != null -> "同名替换"
                    step.asset?.xml != null -> "生成"
                    else -> "补齐"
                }
                Kind.MOVE -> "移入"
                else -> reviewedStepAction(step.kind)
            }
            when {
                report == null -> actions.add(action)
                step in done -> {
                    actions.add(action)
                    if (step.finalTarget != null && report.state.entries.none {
                            it.path == step.reviewedTarget && it.folder == (step.kind == Kind.CREATE)
                        }) issues.add("$action · 来源已核实 · 未流转")
                }
                step.reviewedTarget in report.failures ->
                    issues.add("$action · " + report.failures.getValue(step.reviewedTarget))
                step == report.uncertainStep -> issues.add("$action · 待核实")
                else -> issues.add("$action · 未执行")
            }
        }
        return Evidence(actions.joinToString(" · "),issues.takeIf { it.isNotEmpty() }?.joinToString("\n"))
    }

    fun category() = steps.filter { step ->
        step.kind == Kind.CREATE && items.none { step.reviewedTarget == it.directory || step.reviewedTarget == it.workPath }
    }.joinToString("\n") {
        val result = evidence(listOf(it))
        listOfNotNull("分类目录",result.action.takeIf(String::isNotEmpty),result.issue,it.target).joinToString(" · ")
    }

    private fun directory(path: String): Evidence {
        val direct = steps.filter { it.reviewedTarget == path }
        if (direct.isNotEmpty()) {
            val ids = direct.mapNotNull { it.sourceId }.toSet()
            return evidence(steps.filter { it in direct || it.sourceId in ids })
        }
        if (report != null && !report.directoryVerified(path)) return Evidence(issue="目录待核实")
        return Evidence(if (steps.any { it.kind == Kind.TRANSFER && path.startsWith(it.target + "/") })
            "随目录移动" else "保留")
    }

    fun companionAction(member: HierarchyMember) = memberStatus(member).action

    private fun memberStatus(member: HierarchyMember): Evidence {
        if (member.file.fid in excludedCompanions) return Evidence("未选择 · 保留原位")
        val queue = bySource[member.file.fid].orEmpty()
        val verified = report == null || report.memberVerified(member)
        if (queue.isNotEmpty()) {
            val result = evidence(queue)
            return if (!verified && result.issue == null) result.copy(issue="最终位置待核实") else result
        }
        if (!verified) return Evidence(issue="待核实")
        return Evidence(if (member.file.path == member.target) "保留" else "随目录移动")
    }

    fun materials(rows: List<HierarchyItem>, level: String): List<ScopedMaterial> {
        val entries = linkedMapOf<Pair<List<String>,String?>,ScopedMaterial>()
        for (row in rows.sortedBy { it.reason != null }) {
            fun record(paths: List<String>, spec: HierarchyAsset?, member: HierarchyMember? = null,
                       supply: Boolean = false) {
                val scope = if (member?.retainedSubtitle == true && row.source.type == "tv") "branch"
                    else spec?.level ?: "leaf"
                if (scope != level) return
                val type = when {
                    spec != null -> spec.kind ?: "nfo"
                    member != null -> "companion"
                    else -> "existing"
                }
                // A conflict can give two independent files the same target.
                val identity = if (type == "companion") member?.file?.fid else null
                val key = paths to identity
                val prior = entries[key]
                if (prior == null || prior.asset == null && member != null && prior.member == null)
                    entries[key] = ScopedMaterial(level,type,paths,member?.file?.path,spec?.takeIf { supply },member)
            }
            for (a in row.assets) if (a.level == level) record(a.paths,a,supply=true)
            for (path in row.existing) record(listOf(path),row.inventory.lastOrNull { path in it.paths })
            for (member in row.members.drop(1) + row.sharedMembers) {
                val spec = row.inventory.firstOrNull { member.target in it.paths }
                record(listOf(member.target),spec,member)
            }
        }
        return entries.values.toList()
    }

    private fun assetRow(m: ScopedMaterial, control: View?, rows: List<HierarchyItem>): BusinessAssetRow {
        val label = when (m.type) {
            "poster" -> "海报"
            "background" -> "背景图"
            "thumbnail" -> "集缩略图"
            "nfo" -> "NFO"
            else -> "资料"
        }
        val a = m.asset
        fun action(path: String): Evidence = when {
            m.member != null -> memberStatus(m.member)
            a == null -> if (report == null || report.checked && report.state.entries.any { !it.folder && it.path == path })
                Evidence("保留") else Evidence(issue="待核实")
            !a.available -> Evidence(issue="缺少来源")
            report == null -> Evidence(if (control == null) "不可执行" else if (a.replace != null) "同名替换" else if (a.xml != null) "生成" else "补齐")
            else -> byPath[path]?.let { evidence(listOf(it)) } ?: when {
                a.replace == null -> Evidence(issue="未选择")
                report.checked && report.state.entries.any { !it.folder && it.path == path } -> Evidence("保留")
                else -> Evidence(issue="待核实")
            }
        }
        val results = m.paths.associateWith(::action)
        val mixed = results.values.distinct().size > 1
        val names = results.entries.joinToString("\n") { (path,result) ->
            path.substringAfterLast('/') + if (mixed && result.action.isNotEmpty()) " · " + result.action else ""
        }
        val issues = results.mapNotNull { (path,result) ->
            result.issue?.let { if (mixed) path.substringAfterLast('/') + " · " + it else it }
        }.distinct()
        return BusinessAssetRow(label,names,if (mixed) "" else results.values.first().action,
            issue=issues.takeIf { it.isNotEmpty() }?.joinToString("\n"),
            original=m.original?.substringAfterLast('/'),control=control,paths=m.paths,
            bindAction=when {
                m.member != null -> bind(rows.filter { m.member in it.members || m.member in it.sharedMembers }) {
                    it.memberStatus(m.member).action
                }
                a != null && control != null -> bind(rows.filter { a in it.assets }) { current ->
                    if (m.paths.none { it in current.byPath }) {
                        if (a.replace != null) "保留" else "未选择"
                    } else current.evidence(current.steps.filter { it.reviewedTarget in m.paths }).action
                }
                else -> null
            })
    }

    fun render(ui: HubWidgets, pages: WorkPages,
               compound: (LinearLayout,List<HierarchyItem>,WorkPages.Page) -> Unit,
               select: ((HierarchyItem) -> View)? = null,
               toggle: ((HierarchyAsset,WorkPages.Page) -> View?)? = null,
               memberToggle: ((HierarchyMember,WorkPages.Page) -> View?)? = null,
               navigate: ((WorkPages.Page) -> ReviewCardControls)? = null) {
        val shown = mutableSetOf<String>()
        fun materialsFor(page: WorkPages.Page, rows: List<HierarchyItem>, levels: List<String>,
                         parameters: () -> Unit = {}) {
            val parent = page.body
            val (files,assets) = levels.flatMap { materials(rows,it) }.partition { it.type == "companion" }
            fun choice(m: HierarchyMember) = if (m.reviewable) memberToggle?.invoke(m,page) else null
            for (file in files) {
                val m = requireNotNull(file.member)
                if (!shown.add(m.file.fid)) continue
                val status = memberStatus(m)
                val owners = rows.filter { m in it.members || m in it.sharedMembers }
                ui.businessFile(parent,m.target.substringAfterLast('/'),m.file.name,status.action,
                    result=report?.memberVerified(m) == true,fullPath=m.target,originalFullPath=m.file.path,
                    bindAction=bind(owners) { it.memberStatus(m).action },selection=choice(m),
                    issue=status.issue,companion=true)
            }
            if (report == null) ui.addSection(parent,page.companions)
            parameters()
            ui.businessAssets(parent,assets.map { m ->
                assetRow(m,m.asset?.takeIf { it.available }?.let { toggle?.invoke(it,page) }
                    ?: m.member?.let(::choice),rows)
            })
        }
        fun folder(parent: LinearLayout, path: String, originals: List<String>, owners: List<HierarchyItem>) {
            val verified = report?.directoryVerified(path) == true
            val result = directory(path)
            ui.businessDirectory(parent,path,null,result.action,result=verified,issue=result.issue,
                originals=originals,locationTag=verified,bindAction=bind(owners) { it.directory(path).action })
        }
        fun link(parent: LinearLayout, page: WorkPages.Page, label: String) {
            val control = navigate?.invoke(page) ?: ReviewCardControls(null,{},enabled=false,
                result=true,enter=page::enter)
            val row = LinearLayout(parent.context).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                colorKey("cloud:" + page.items.first().key + ":" + page.depth)
                control.bindLeading(this,ui.rowPalette())
                addView(ui.groupText(label,GroupRole.LIST,if (page.depth == 2) 16f else 15f,page.depth == 2),LinearLayout.LayoutParams(0,-2,1f))
                control.bindTrailing(this,ui.rowPalette().text)
                if (control.enabled) {
                    isFocusable = true
                    setOnClickListener { control.onSelect() }
                }
            }
            ui.group(parent,listOf(row),GroupRole.CHOICE)
        }
        fun primary(page: WorkPages.Page,row: HierarchyItem) {
            val file = row.source.file
            val primary = row.members.first()
            val result = memberStatus(primary)
            val member = ui.column().apply { colorScope("cloud:" + file.fid) }
            ui.businessFile(member,primary.target.substringAfterLast('/'),file.name,result.action,issue=result.issue,
                result=report?.memberVerified(primary) == true,fullPath=primary.target,originalFullPath=file.path,
                bindAction=bind(listOf(row)) { it.memberStatus(primary).action },selection=select?.invoke(row))
            ui.addSection(page.body,member)
        }
        for (rows in items.groupBy { it.source.type to it.option.id }.values) {
            val page = pages.root.child(rows)
            val work = page.body
            val section = ui.column()
            compound(section,rows,page)
            rows.filter { it.reason != null }.forEach { row ->
                section.addView(ui.auditSummary(row.source.file.name + " · " + row.reason,FlowTone.WARNING))
            }
            ui.addSection(pages.root.body,section)
            for ((workPath,versions) in rows.groupBy { it.workPath }) {
                folder(work,workPath,versions.map { it.source.container?.path ?: it.source.file.path.substringBeforeLast('/') },versions)
            }
            if (rows.first().source.type == "movie") {
                rows.forEach { primary(page,it) }
                materialsFor(page,rows,listOf("work","leaf")) {
                    for (row in rows) ui.businessParameters(work,row.name.shared.reviewParameters)
                }
                continue
            }
            for ((path,season) in rows.groupBy { it.directory }) {
                val seasonPage = page.child(season)
                val branch = seasonPage.body
                link(work,seasonPage,season.first().name.branch + " · ${season.size} 项")
                folder(branch,path,season.map { it.source.file.path.substringBeforeLast('/') },season)
                for (row in season) {
                    val episode = seasonPage.child(listOf(row))
                    val heading = if (report == null) row.name.filename else row.name.index +
                        if (!report.complete(row)) " · 未完成" else ""
                    link(branch,episode,heading)
                    primary(episode,row)
                    materialsFor(episode,listOf(row),listOf("leaf")) {
                        ui.businessParameters(episode.body,row.name.shared.reviewParameters)
                    }
                }
                materialsFor(seasonPage,season,listOf("branch"))
            }
            materialsFor(page,rows,listOf("work"))
        }
        if (report == null) ui.addSection(pages.root.body,pages.root.companions)
    }
}
