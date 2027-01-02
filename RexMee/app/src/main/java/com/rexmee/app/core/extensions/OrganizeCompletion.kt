package com.rexmee.app.core.extensions

import com.rexmee.app.core.extensions.WorkTransfer.Kind
import com.rexmee.app.core.MovieNamingReviewParameter

/** Read-only projection of the frozen approval and verified execution result.
 * No new reads, writes, naming decisions or interpretation of display text. */
internal data class OrganizeCompletion(
    val works: List<Work>,
    val categoryCreated: Boolean,
    val categoryPath: String? = null,
    val unitLabel: String = "部电影",
    val hierarchy: HierarchyReport? = null
) {
    enum class Status(val updated: Boolean = false) {
        UPDATED(true), UNCHANGED, SUPPLIED(true), REPLACED(true), MISSING, VERIFIED_STEP
    }

    enum class Role { PRIMARY, COMPANION, ASSET }
    data class Row(val label: String, val status: Status,
        val name: String? = null, val originalName: String? = null,
        val actions: List<Kind> = emptyList(), val role: Role = Role.ASSET,
        val originalPath: String? = null)
    data class Episode(val work: String, val season: String, val index: String)
    data class Work(
        val title: String,
        val finalPath: String?,
        val rows: List<Row>,
        val notices: List<String>,
        val completed: Boolean,
        val originalPath: String? = null,
        val parameters: List<MovieNamingReviewParameter> = emptyList(),
        val episode: Episode? = null,
        val identity: com.rexmee.app.core.DiscoveryTitle? = null,
        val directoryActions: List<Kind> = emptyList()
    ) {
        val needsAttention: Boolean
            get() = !completed || notices.isNotEmpty() || rows.any { it.status == Status.MISSING }
    }

    val updates: Int get() = hierarchy?.verifiedSteps?.size ?: works.sumOf { work -> work.rows.count { it.status.updated } }
    val needsAttention: Boolean get() = hierarchy?.attention == true || works.any { it.needsAttention }

    companion object {
        private fun assetLabel(name: String) = when (name.substringBeforeLast('.').lowercase(java.util.Locale.ROOT)) {
            "poster" -> "封面"
            "fanart" -> "背景图"
            "movie" -> if (name.endsWith(".nfo", true)) "NFO" else name
            else -> name
        }

        fun from(approvals: List<WorkApproval>, execution: WorkBatchTransfer.Result,
                 replaced: Map<Int, List<String>>): OrganizeCompletion {
            val works = approvals.mapIndexed { index, approval ->
                val item = requireNotNull(approval.item)
                val title = item.title
                val identity = com.rexmee.app.core.DiscoveryTitle(item.tmdbId,item.candidate?.title ?: title,item.originalTitle,"",
                    item.year.toString(),null,(item.selectedPosterUrl ?: item.scrape?.posterUrl)
                        ?.substringAfterLast('/')?.let { "/$it" } ?: item.candidate?.posterPath,"movie")
                val result = execution.items.getOrNull(index)
                val replacements = replaced[index].orEmpty()
                if (index >= execution.completed || result == null) {
                    // A stopped work may contain verified individual writes, but
                    // its final destination must not be presented as confirmed.
                    val rows = result?.verified.orEmpty().map { step ->
                        val operation = when (step.kind) {
                            Kind.CREATE -> "创建目录"
                            Kind.MOVE -> "归入作品夹"
                            Kind.RENAME -> "改名"
                            Kind.SUPPLY -> "补全"
                            Kind.TRANSFER -> "整夹移动"
                        }
                        Row("$operation · ${step.name}", Status.VERIFIED_STEP)
                    } + replacements.map { Row(assetLabel(it), Status.REPLACED) }
                    val notices = buildList {
                        if (result == null) add("未执行")
                        else {
                            add(result.issue ?: "当前作品未全部核实")
                            if (result.uncertain) add("最后一步未核实，请刷新后核对")
                            addAll(result.missing)
                        }
                    }
                    Work(title, null, rows, notices, false,identity=identity)
                } else {
                    val plan = approval.plan
                    // Only completed works have passed the existing final
                    // path/name readback. Count distinct updated file outcomes,
                    // not the number of directory operations or POST requests.
                    val rows = buildList {
                        for ((fid, name) in plan.review.names.entries.sortedBy { it.key != approval.source.fid }) {
                            val status = when {
                                name in replacements -> Status.REPLACED
                                plan.before.path(fid) != plan.finalPath + "/" + name -> Status.UPDATED
                                else -> Status.UNCHANGED
                            }
                            val material = approval.material(fid)
                            val role = when {
                                fid == approval.source.fid || fid in approval.versionNamings -> Role.PRIMARY
                                material != null -> Role.ASSET
                                else -> Role.COMPANION
                            }
                            val label = when (role) {
                                Role.PRIMARY -> "正片"
                                Role.ASSET -> requireNotNull(material).label
                                Role.COMPANION -> "配套文件"
                            }
                            add(Row(label,status,name,plan.before.one(fid).name,
                                result.verified.filter { it.id == fid }.map { it.kind },role,plan.before.path(fid)))
                        }
                        val supplied = result.verified.filter { it.kind == Kind.SUPPLY }.map { it.name }.toSet()
                        for (step in plan.steps.filter { it.kind == Kind.SUPPLY }) {
                            add(Row(assetLabel(step.name), if (step.name in supplied) Status.SUPPLIED else Status.MISSING, step.name))
                        }
                        for (slot in approval.missingAssets) add(Row(assetLabel(slot), Status.MISSING, slot))
                    }
                    // Keep the specific download failure reason, without parsing
                    // it to determine a row, status or success count.
                    val ordered = rows.sortedBy { row ->
                        when (row.label) {
                            "正片" -> 0
                            "封面" -> 1
                            "背景图" -> 2
                            "NFO" -> 3
                            else -> 4
                        }
                    }
                    Work(title, plan.finalPath, ordered, result.missing, true,
                        plan.before.path(plan.before.one(approval.source.fid).parent),
                        item.approvedNaming?.reviewParameters.orEmpty(),identity=identity,
                        directoryActions=result.verified.filter { step ->
                            step.kind == Kind.CREATE || step.kind == Kind.TRANSFER ||
                                step.kind == Kind.RENAME && plan.before.one(step.id).directory
                        }.map { it.kind })
                }
            }
            return OrganizeCompletion(works, execution.categoryCreated,
                if (execution.categoryCreated) approvals.first().plan.before.path(WorkBatchTransfer.PENDING_CATEGORY) else null)
        }
    }
}
