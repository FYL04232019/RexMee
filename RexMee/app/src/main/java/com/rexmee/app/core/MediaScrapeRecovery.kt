package com.rexmee.app.core

import com.rexmee.app.core.extensions.*

/** Immutable review returned by the signed organizer interpreter. */
internal data class ScrapeResumePreview(
    val plan: ScrapePlan,
    val titleChoices: List<MovieTitleChoice>,
    val rules: ScrapePlanRules,
    val identities: List<ScrapeProviderIdentity>
) {
    val item get() = plan.item
    val existing get() = plan.steps.filter { it.action == ScrapeAction.RETAIN }.map { it.key }
    val missing get() = plan.steps.filter { it.action in setOf(ScrapeAction.DOWNLOAD, ScrapeAction.GENERATE) }.map { it.key }
    val unavailable get() = plan.steps.mapNotNull { it.reason }
    val folderPath get() = plan.subject.folder.path
    val retained get() = plan.subject.retained
}

internal data class ScrapeProviderIdentity(val provider: String, val capability: String,
    val version: String, val publisher: String?, val hash: String?, val epoch: Long)
internal data class ApprovedScrape(val plan: ScrapePlan, val identities: List<ScrapeProviderIdentity>) {
    val item get() = plan.item
}

/** Execution consumes exact approved steps. No ownership classification, target selection,
 * TMDB re-match or fallback to shared organize/publication execution is permitted here. */
internal object MediaScrapeRecovery {
    fun execute(approved: ApprovedScrape, read: () -> ScannedArea,
                download: (String) -> ByteArray,
                upload: (ScannedArea, ScannedCloudItem, String, ByteArray, String) -> ScrapeUploadResult,
                replace: (ScannedArea, ScannedCloudItem, ScannedCloudItem, String) -> ScrapeUploadResult,
                cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit): MediaScrapeOutcome {
        val plan = approved.plan
        val subject = plan.subject
        val results = mutableListOf<String>()
        val records = mutableListOf<MediaScrapeAssetRecord>()
        val missing = mutableListOf<String>()
        val references = mutableMapOf<String,String>()
        var writes = 0
        var verifiedSteps = 0
        var expected = subject.inventory
        fun stopped(reason: String) = MediaScrapeOutcome(writes, missing.toList(), reason, results.toList(), records.toList())
        fun checkSnapshot(area: ScannedArea, inventory: Set<ScannedCloudItem>) {
            check(area.complete && area.rootFid == subject.rootFid &&
                area.entries.count { it == subject.folder } == 1 &&
                area.entries.count { it == subject.movie } == 1 &&
                area.entries.filter { it.parentFid == subject.folder.fid }.toSet() == inventory) {
                "审核后正片或目录内容已变化，请重新审核"
            }
        }
        try {
            if (cancelled()) return stopped("刮削已取消，未执行")
            checkSnapshot(read(), expected)
            for ((index, step) in plan.steps.withIndex()) {
                if (cancelled()) return stopped("刮削已暂停；已核实文件保持原状，后续步骤未执行")
                progress(ExecutionStage(step.label + "处理中…", ObjectPosition(1, 1),
                    verifiedSteps, plan.steps.size + 1, OperationStep(index+1,plan.steps.size,
                        step.name?.let { subject.folder.path + "/" + it })))
                when (step.action) {
                    ScrapeAction.RETAIN -> {
                        references[step.key] = requireNotNull(step.name)
                        results.add(step.label + "：原有文件已保留（" + step.name + "）")
                        records.add(MediaScrapeAssetRecord(step.label,step.name,"保留"))
                        verifiedSteps++
                        continue
                    }
                    ScrapeAction.UNAVAILABLE -> {
                        val reason = step.reason ?: "插件未提供该动作"
                        missing.add(reason)
                        results.add(step.label + "：未补全（" + reason + "）")
                        records.add(MediaScrapeAssetRecord(step.label,step.name,"","未补全 · $reason"))
                        continue
                    }
                    else -> Unit
                }
                val target = requireNotNull(step.name)
                // Prepare newly sourced bytes before the last pre-write directory verification.
                val content = when (step.action) {
                    ScrapeAction.DOWNLOAD -> try { download(requireNotNull(step.url)) }
                        catch (e: Exception) {
                            missing.add(step.label + " 下载失败")
                            results.add(step.label + "：下载失败，未上传（" + (e.message ?: "网络错误") + "）")
                            records.add(MediaScrapeAssetRecord(step.label,step.name,"","下载失败，未上传 · " + (e.message ?: "网络错误")))
                            if (!plan.continueAfterDownloadFailure) return stopped(step.label + "下载失败，后续步骤未执行")
                            continue
                        }
                    ScrapeAction.GENERATE -> TmdbMovieScraper.movieNfo(requireNotNull(plan.item.scrape),
                        plan.item.title, plan.item.year, references["poster"], references["fanart"])
                        .toByteArray(Charsets.UTF_8)
                    else -> null
                }
                if (cancelled()) return stopped("刮削已暂停，后续步骤未执行")
                val area = read()
                checkSnapshot(area, expected)
                if (cancelled()) return stopped("刮削已暂停，后续步骤未执行")
                val result = if (step.action == ScrapeAction.REPLACE) {
                    replace(area, subject.movie, requireNotNull(step.replace), requireNotNull(step.url))
                } else {
                    val mime = when (target.substringAfterLast('.')) {
                        "png" -> "image/png"
                        "webp" -> "image/webp"
                        "nfo" -> "application/xml"
                        else -> "image/jpeg"
                    }
                    upload(area, subject.folder, target, requireNotNull(content), mime)
                }
                if (!result.verified) return stopped(step.label + "未核实：" + result.message)
                writes++
                results.add(step.label + "：已" +
                    (if (step.action == ScrapeAction.REPLACE) "替换" else "补全") + "并核验（" + target + "）")
                records.add(MediaScrapeAssetRecord(step.label,target,
                    when (step.action) {
                        ScrapeAction.REPLACE -> "同名替换"
                        ScrapeAction.GENERATE -> "生成"
                        else -> "补齐"
                    }))
                references[step.key] = target
                // Reconcile only the exact planned delta, never adopt an arbitrary new inventory.
                val after = read()
                val rows = after.entries.filter { it.parentFid == subject.folder.fid }.toSet()
                val base = expected - listOfNotNull(step.replace).toSet()
                val added = (rows - base).singleOrNull()
                check(added != null && !added.folder && added.name == target &&
                    added.path == subject.folder.path + "/" + target &&
                    added.fid == result.verifiedFid && added.fid !in expected.map { it.fid } &&
                    added.size != null && added.size == result.verifiedSize &&
                    (content == null || added.size == content.size.toLong())) {
                    "已执行步骤后目录出现非计划变化，请重新审核"
                }
                expected = base + added
                checkSnapshot(after, expected)
                verifiedSteps++
            }
        } catch (e: Exception) {
            return stopped(e.message ?: "未完成核验，请重新审核")
        }
        return MediaScrapeOutcome(writes, missing, assetResults = results, records = records)
    }
}
