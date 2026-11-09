package com.rexmee.app.core

import android.content.Context
import java.util.Locale

internal data class MediaScrapeOutcome(
    val verifiedWrites: Int = 0,
    val missing: List<String> = emptyList(),
    val stoppedReason: String? = null
)

/** Complete existing-file awareness + real TMDB poster, fanart and NFO generation. */
internal object MediaScrapeExecution {
    fun complete(ctx: Context, item: MediaAutoItem, cookie: String?, agent: String?,
                 tmdbToken: String?, cancelled: () -> Boolean,
                 progress: (String) -> Unit): MediaScrapeOutcome {
        val missing = mutableListOf<String>()
        var writes = 0
        RexMeeDiagnostics.record("scrape", "start", "tmdb=" + item.tmdbId)
        val details = item.scrape?.takeIf { it.id == item.tmdbId } ?: try {
            tmdbToken?.takeIf { it.isNotBlank() }?.let {
                TmdbMovieScraper.load(item.tmdbId, it)
            }
        } catch (_: Exception) { null }
        if (details == null) return MediaScrapeOutcome(
            missing = listOf(item.source.name + "：TMDB 详情未能取得，资料待补全"))

        fun snapshot(): ScannedArea = QuarkDualLibraryScanner.scanSelected(
            ScanScope.MEDIA, cookie, agent, cancelled, {}).media

        fun fail(reason: String): MediaScrapeOutcome {
            RexMeeDiagnostics.record("scrape", "stopped",
                "reason=" + reason.take(500))
            return MediaScrapeOutcome(writes, missing, reason)
        }

        for ((base, defaultUrl) in listOf("poster" to details.posterUrl,
                "fanart" to details.backdropUrl)) {
            val selectedUrl = if (base == "poster") item.selectedPosterUrl
                else item.selectedBackdropUrl
            val allowed = item.gallery?.let { gallery ->
                val candidates = if (base == "poster") gallery.posters else gallery.backdrops
                candidates.any { it.originalUrl == selectedUrl }
            } ?: false
            val chosenUrl = if (allowed) selectedUrl else null
            val url = chosenUrl ?: defaultUrl
            if (cancelled()) return fail("刮削已取消；已核实的文件保持原状")
            val media = snapshot()
            if (!media.complete) return fail("刮削前 Media 扫描不完整")
            val owner = media.entries.singleOrNull {
                !it.folder && it.fid == item.source.fid && it.size == item.source.size
            } ?: return fail("刮削时正片文件身份发生变化")
            val existing = media.entries.filter {
                it.parentFid == owner.parentFid && !it.folder &&
                    it.name.matches(Regex("^" + base + "\\.(jpg|jpeg|png|webp)$",
                        RegexOption.IGNORE_CASE))
            }
            if (existing.isNotEmpty()) {
                if (chosenUrl == null) continue
                val targetFile = existing.firstOrNull { it.name.equals(base + ".jpg", true) }
                    ?: existing.first()
                val result = QuarkSidecarReplacement.replace(ctx, media, owner,
                    targetFile, chosenUrl, cookie, agent, cancelled)
                if (!result.verified) return fail("图片 " + targetFile.name +
                    " 同名洗版未核实：" + result.message)
                writes++
                continue
            }
            if (url == null) {
                missing.add(item.source.name + "：" + base + " 无可用图片")
                continue
            }
            val ext = url.substringAfterLast('.').lowercase(Locale.ROOT).let {
                if (it == "jpeg") "jpg" else it
            }
            val target = base + "." + ext
            val content = try { TmdbMovieScraper.downloadImage(url) } catch (e: Exception) {
                missing.add(item.source.name + "：" + base +
                    " 下载失败（" + (e.message ?: "网络错误") + "）")
                continue
            }
            val folder = media.entries.singleOrNull {
                it.folder && it.fid == owner.parentFid
            } ?: return fail("刮削目标目录身份发生变化")
            val mime = when (ext) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            progress("补全 " + target + "：" + item.source.name)
            val result = QuarkScrapeAssetUploader.upload(ctx, media, folder, target,
                content, mime, cookie, agent)
            if (!result.verified) return fail("图片 " + target + " 云端核验未完成：" + result.message)
            writes++
        }

        if (cancelled()) return fail("刮削已取消，NFO 尚未生成")
        val media = snapshot()
        if (!media.complete) return fail("NFO 前 Media 扫描不完整")
        val owner = media.entries.singleOrNull {
            !it.folder && it.fid == item.source.fid && it.size == item.source.size
        } ?: return fail("生成 NFO 前正片身份变化")
        val siblings = media.entries.filter {
            !it.folder && it.parentFid == owner.parentFid
        }
        if (siblings.none { it.name.equals("movie.nfo", true) }) {
            val poster = siblings.map { it.name }.firstOrNull {
                it.matches(Regex("^poster\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE))
            }
            val fanart = siblings.map { it.name }.firstOrNull {
                it.matches(Regex("^fanart\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE))
            }
            val nfo = TmdbMovieScraper.movieNfo(details, item.title,
                item.year, poster, fanart).toByteArray(Charsets.UTF_8)
            val folder = media.entries.singleOrNull {
                it.folder && it.fid == owner.parentFid
            } ?: return fail("NFO 目标目录身份变化")
            progress("生成 movie.nfo：" + item.source.name)
            val result = QuarkScrapeAssetUploader.upload(ctx, media, folder,
                "movie.nfo", nfo, "application/xml", cookie, agent)
            if (!result.verified) return fail("movie.nfo 云端核验未完成：" + result.message)
            writes++
        }
        RexMeeDiagnostics.record("scrape", "complete",
            "verified-writes=" + writes + " missing=" + missing.size)
        return MediaScrapeOutcome(writes, missing)
    }
}
