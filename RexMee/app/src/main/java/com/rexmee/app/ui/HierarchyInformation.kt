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
    private fun status(step: HierarchyStep): String {
        val action = when (step.kind) {
            Kind.CREATE -> "创建"
            Kind.TRANSFER -> "整夹移动"
            Kind.MOVE -> "移入"
            Kind.RENAME -> "重命名"
            Kind.SUPPLY -> when {
                step.asset?.replace != null -> "同名替换"
                step.asset?.xml != null -> "生成"
                else -> "补齐"
            }
            else -> step.kind.name
        }
        if (report == null) return action
        return when {
            step in done -> if (step.finalTarget != null && report.state.entries.none { it.path == step.reviewedTarget && it.folder == (step.kind == Kind.CREATE) })
                "来源已核实 · 未流转" else "已核实 · $action"
            step.reviewedTarget in report.failures -> report.failures.getValue(step.reviewedTarget)
            step == report.uncertainStep -> "$action · 待核实"
            else -> "$action · 未执行"
        }
    }

    fun category() = steps.filter { step ->
        step.kind == Kind.CREATE && items.none { step.reviewedTarget == it.directory || step.reviewedTarget == it.workPath }
    }.joinToString("\n") { "分类目录 · " + status(it) + " · " + it.target }

    private fun directory(path: String): String = byPath[path]?.let { step ->
        bySource[step.sourceId]?.joinToString(" · ") { status(it) } ?: status(step)
    }
        ?: when {
            report != null -> if (report.directoryVerified(path)) "已核实" else "待核实"
            steps.any { it.kind == Kind.TRANSFER && path.startsWith(it.target + "/") } -> "随目录移动"
            else -> "保留"
        }

    fun memberStatus(member: HierarchyMember): String {
        if (member.file.fid in excludedCompanions) return "未选择 · 保留原位"
        val actions = bySource[member.file.fid].orEmpty()
        if (actions.isNotEmpty()) return actions.joinToString(" · ") { status(it) }
        if (report != null && !report.memberVerified(member)) return "待核实"
        val action = if (member.file.path == member.target) "保留" else "随目录移动"
        return if (report == null) action else "已核实 · $action"
    }

    fun materials(rows: List<HierarchyItem>, level: String): List<ScopedMaterial> {
        val entries = linkedMapOf<List<String>,ScopedMaterial>()
        for (row in rows.sortedBy { it.reason != null }) {
            fun record(paths: List<String>, spec: HierarchyAsset?, member: HierarchyMember? = null,
                       supply: Boolean = false) {
                val scope = spec?.level ?: "leaf"
                if (scope != level) return
                val type = when {
                    spec != null -> spec.kind ?: "nfo"
                    else -> "companion"
                }
                entries.putIfAbsent(paths,ScopedMaterial(level,type,paths,member?.file?.path,
                    spec?.takeIf { supply },member))
            }
            for (a in row.assets) if (a.level == level) record(a.paths,a,supply=true)
            for (path in row.existing) record(listOf(path),row.inventory.lastOrNull { path in it.paths })
            for (member in row.members.drop(1) + row.sharedMembers) {
                val spec = row.inventory.firstOrNull { a -> a.paths.any { target ->
                    target == member.target || (a.kind != null &&
                        target.substringBeforeLast('.') == member.target.substringBeforeLast('.'))
                } }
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
            else -> businessAssetLabel(m.paths.first().substringAfterLast('/'))
        }
        val a = m.asset
        fun action(path: String): String = when {
            m.member != null -> memberStatus(m.member)
            a == null -> if (report == null) "保留" else if (report.checked && report.state.entries.any { !it.folder && it.path == path }) "已核实 · 保留" else "待核实"
            !a.available -> "缺少来源"
            report == null -> if (control == null) "不可执行" else if (a.replace != null) "同名替换" else if (a.xml != null) "生成" else "补齐"
            else -> byPath[path]?.let(::status) ?: if (a.replace == null) "未选择" else "保留"
        }
        val evidence = m.paths.map(::action)
        val mixed = evidence.distinct().size > 1
        val names = m.paths.joinToString("\n") { path ->
            path.substringAfterLast('/') + if (mixed) " · " + action(path) else ""
        }
        return BusinessAssetRow(label,names,if (mixed) "" else evidence.first(),
            original=m.original?.substringAfterLast('/'),control=control,paths=m.paths,
            bindAction=when {
                m.member != null -> bind(rows.filter { m.member in it.members || m.member in it.sharedMembers }) {
                    it.memberStatus(m.member)
                }
                a != null && control != null -> bind(rows.filter { a in it.assets }) { current ->
                    if (m.paths.none { it in current.byPath }) {
                        if (a.replace != null) "保留" else "未选择"
                    } else m.paths.mapNotNull { current.byPath[it] }.map(current::status).distinct().joinToString(" · ")
                }
                else -> null
            })
    }

    fun render(ui: HubWidgets, host: LinearLayout,
               candidate: (LinearLayout,HierarchyItem) -> Unit,
               select: ((HierarchyItem) -> View)? = null,
               toggle: ((HierarchyAsset) -> View?)? = null,
               memberToggle: ((HierarchyMember) -> View?)? = null,
               compound: ((LinearLayout,List<HierarchyItem>,LinearLayout) -> Unit)? = null) {
        fun assets(parent: LinearLayout, rows: List<HierarchyItem>, level: String) {
            ui.businessAssets(parent,materials(rows,level).map { material ->
                assetRow(material,material.asset?.takeIf { it.available }?.let { toggle?.invoke(it) }
                    ?: material.member?.takeIf { it.reviewable }?.let { memberToggle?.invoke(it) },rows)
            })
        }
        fun folder(parent: LinearLayout, path: String, originals: List<String>, owners: List<HierarchyItem>) {
            val verified = report?.directoryVerified(path) == true
            ui.businessDirectory(parent,path,null,directory(path),result=verified,
                originals=originals,locationTag=verified,bindAction=bind(owners) { it.directory(path) })
        }
        for (rows in items.groupBy { it.source.type to it.workPath }.values) {
            val workPath = rows.first().workPath
            val section = ui.column()
            val work = if (compound == null) section else ui.column()
            if (compound == null) candidate(work,rows.first())
            else {
                compound(section,rows,work)
                rows.filter { it.reason != null }.forEach { row ->
                    section.addView(ui.auditSummary(row.source.file.name + " · " + row.reason,FlowTone.WARNING))
                }
                if (work.parent == null) ui.addSection(section,work)
            }
            folder(work,workPath,rows.map { it.source.container?.path ?: it.source.file.path.substringBeforeLast('/') },rows)
            for ((path,season) in rows.groupBy { it.directory }) {
                val branch = if (path == workPath) work else ui.column()
                if (branch !== work) {
                    folder(branch,path,season.map { it.source.file.path.substringBeforeLast('/') },season)
                }
                for (row in season) {
                    val file = row.source.file
                    val primary = row.members.first()
                    if (compound == null) row.reason?.let { branch.addView(ui.auditSummary(it,FlowTone.WARNING)) }
                    val member = ui.column().apply { colorScope("cloud:" + file.fid) }
                    val verified = report?.memberVerified(primary) == true
                    ui.businessFile(member,primary.target.substringAfterLast('/'),file.name,memberStatus(primary),
                        result=verified,fullPath=primary.target,originalFullPath=file.path,
                        bindAction=bind(listOf(row)) { it.memberStatus(primary) },selection=select?.invoke(row))
                    ui.businessParameters(member,row.name.shared.reviewParameters)
                    if (branch !== work) assets(member,listOf(row),"leaf")
                    val incomplete = report != null && !report.complete(row)
                    val heading = if (report == null) row.name.filename else row.name.index +
                        if (incomplete) " · 未完成" else " · 已核实"
                    if (branch === work) ui.addSection(branch,member)
                    else ui.addSection(branch,ui.collapsible(heading,member,season.size == 1 || incomplete,compact=true))
                }
                if (branch !== work) {
                    assets(branch,season,"branch")
                    ui.addSection(work,ui.collapsible(season.first().name.branch + " · ${season.size} 项",branch,true))
                }
            }
            // Movies have no season. Merge their companions and supplied artwork
            // in one stable type order after every primary file and its parameters.
            if (rows.first().source.type == "movie") {
                val materials = materials(rows,"work") + materials(rows,"leaf")
                ui.businessAssets(work,materials.map { m ->
                    assetRow(m,m.asset?.takeIf { it.available }?.let { toggle?.invoke(it) }
                        ?: m.member?.takeIf { it.reviewable }?.let { memberToggle?.invoke(it) },rows)
                })
            } else assets(work,rows,"work")
            ui.addSection(host,section)
        }
    }
}
