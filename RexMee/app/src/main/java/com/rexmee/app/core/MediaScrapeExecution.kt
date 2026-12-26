package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.ScrapeAction
import com.rexmee.app.core.extensions.ScrapePlanRules
import com.rexmee.app.core.extensions.ScrapeStep

internal data class MediaScrapeAssetRecord(val label: String, val name: String?,
    val status: String, val detail: String? = null)

internal data class MediaScrapeOutcome(
    val verifiedWrites: Int = 0,
    val missing: List<String> = emptyList(),
    val stoppedReason: String? = null,
    val assetResults: List<String> = emptyList(),
    val records: List<MediaScrapeAssetRecord> = emptyList(),
    val verifiedUpload: ScrapeUploadResult? = null
)

/**
 * Execute exactly one signed/reviewed supply instruction. No TMDB re-query,
 * ownership decision, image selection, default URL or replacement fallback.
 * WorkTransfer owns the verified before/after inventory and the host upload
 * adapter verifies the actual write. New TMDB bytes only; no cloud content reads.
 */
internal object MediaScrapeExecution {
    fun runApproved(ctx: Context, item: MediaAutoItem, area: ScannedArea,
        folder: ScannedCloudItem, owner: ScannedCloudItem, step: ScrapeStep,
        rules: ScrapePlanRules, cookie: String?, agent: String?, cancelled: () -> Boolean): MediaScrapeOutcome {
        fun stopped(reason: String): MediaScrapeOutcome {
            RexMeeDiagnostics.record("scrape", "stopped", "reason=" + reason.take(500))
            return MediaScrapeOutcome(stoppedReason=reason)
        }
        RexMeeDiagnostics.record("scrape","start","tmdb=" + item.tmdbId)
        val target = requireNotNull(step.name)
        require(step.action in setOf(ScrapeAction.DOWNLOAD,ScrapeAction.GENERATE) && step.replace == null)
        require(item.source == owner && item.tmdbId == item.scrape?.id)
        if (cancelled()) return stopped("刮削已取消；已核实的文件保持原状")
        if (!area.complete || area.entries.count { it == folder } != 1 ||
            area.entries.count { it == owner && it.parentFid == folder.fid } != 1)
            return stopped("刮削目标目录或正片身份发生变化")
        val siblings = area.entries.filter { !it.folder && it.parentFid == folder.fid }
        // Existing matching files are a failed precondition, not grounds for a new plan.
        if (siblings.any { rules.matches(step.key,it.name,owner.name) })
            return stopped("已有同名资料，请重新预览")
        val spec = DriveUploadHost.currentSpec() ?: return stopped(DriveUploadHost.PLUGIN_REQUIRED)
        val interrupted = { cancelled() || DriveUploadHost.currentSpec() != spec }
        if (interrupted()) return stopped("插件或授权已变化，未下载")
        val content = when(step.action) {
            ScrapeAction.DOWNLOAD -> try {
                MetadataCapabilityHost.downloadImage(requireNotNull(step.url))
            } catch (e: Exception) {
                val reason = item.source.name + "：" + step.key + " 下载失败（" + (e.message ?: "网络错误") + "）"
                return MediaScrapeOutcome(missing=listOf(reason))
            }
            ScrapeAction.GENERATE -> {
                val names = siblings.map { it.name }
                TmdbMovieScraper.movieNfo(requireNotNull(item.scrape),item.title,item.year,
                    rules.imageReference("poster",names,owner.name),rules.imageReference("fanart",names,owner.name))
                    .toByteArray(Charsets.UTF_8)
            }
            else -> error("非审核补齐动作")
        }
        if (interrupted()) return stopped("刮削已取消或授权已变化")
        val mime = when (target.substringAfterLast('.')) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "nfo" -> "application/xml"
            else -> "image/jpeg"
        }
        val result = QuarkScrapeAssetUploader.uploadApproved(ctx,area,folder,target,content,mime,cookie,agent,interrupted)
        if (!result.verified || result.verifiedFid == null || result.verifiedSize != content.size.toLong()) return stopped(step.label + " " + target + " 云端核验未完成：" + result.message)
        RexMeeDiagnostics.record("scrape","complete","verified-writes=1")
        return MediaScrapeOutcome(verifiedWrites=1,verifiedUpload=result,assetResults=listOf(step.label + "：已补全并核验（" + target + "）"))
    }
}
