package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.PublicationAssets
import java.util.Locale

internal data class MediaScrapeAssetRecord(val label: String, val name: String?,
    val status: String, val detail: String? = null)

internal data class MediaScrapeOutcome(
    val verifiedWrites: Int = 0,
    val missing: List<String> = emptyList(),
    val stoppedReason: String? = null,
    val assetResults: List<String> = emptyList(),
    val records: List<MediaScrapeAssetRecord> = emptyList()
)

/** Complete existing-file awareness + real TMDB poster, fanart and NFO generation. */
internal object MediaScrapeExecution {
    fun complete(ctx: Context, item: MediaAutoItem, cookie: String?, agent: String?,
                 tmdbToken: String?, cancelled: () -> Boolean,
                 progress: (String) -> Unit, workPath: String,
                 publicationAssets: PublicationAssets? = null,
                 onlyMissing: String? = null): MediaScrapeOutcome {
        val missing = mutableListOf<String>()
        val assetResults = mutableListOf<String>()
        var writes = 0
        RexMeeDiagnostics.record("scrape", "start", "tmdb=" + item.tmdbId)
        progress("读取 TMDB 作品资料：" + item.source.name)
        val details = item.scrape?.takeIf { it.id == item.tmdbId } ?: try {
            tmdbToken?.takeIf { it.isNotBlank() }?.let {
                MetadataCapabilityHost.movieDetail(item.tmdbId, it)
            }
        } catch (_: Exception) { null }
        if (details == null) return MediaScrapeOutcome(
            missing = listOf(item.source.name + "：TMDB 详情未能取得，资料待补全"),
            assetResults = listOf("封面、背景图、电影信息：未检查（未能取得 TMDB 资料）"))

        fun snapshot(): ScannedArea {
            progress("核验云端目录：" + workPath)
            return QuarkDualLibraryScanner.scanPaths(
                item.source.area, setOf(workPath), emptySet(), cookie, agent, cancelled)
        }

        fun fail(reason: String): MediaScrapeOutcome {
            RexMeeDiagnostics.record("scrape", "stopped",
                "reason=" + reason.take(500))
            return MediaScrapeOutcome(writes, missing, reason,
                assetResults.toList() + ("当前处理未完成：" + reason))
        }

        for ((base, defaultUrl) in listOf("poster" to details.posterUrl,
                "fanart" to details.backdropUrl)) {
            if (onlyMissing != null && onlyMissing.substringBefore('.') != base) continue
            val label = if (base == "poster") "封面" else "背景图"
            val selectedUrl = if (base == "poster") item.selectedPosterUrl
                else item.selectedBackdropUrl
            val allowed = item.gallery?.let { gallery ->
                val candidates = if (base == "poster") gallery.posters else gallery.backdrops
                candidates.any { it.originalUrl == selectedUrl }
            } ?: false
            val chosenUrl = if (allowed) selectedUrl else null
            val url = chosenUrl ?: defaultUrl
            if (cancelled()) return fail("刮削已取消；已核实的文件保持原状")
            progress("核验 " + base + " 图片：" + item.source.name)
            val media = snapshot()
            if (!media.complete) return fail("刮削作品目录读取失败：" + media.message)
            val owner = media.entries.singleOrNull {
                !it.folder && it.fid == item.source.fid && it.size == item.source.size
            } ?: return fail("刮削时正片文件身份发生变化")
            if (publicationAssets != null && (owner != item.source ||
                !publicationAssets.matches(media, owner, base)))
                return fail("上架后正片或图片发生变化，已停止补全")
            val existing = media.entries.filter {
                it.parentFid == owner.parentFid && !it.folder &&
                    it.name.matches(Regex("^" + base + "\\.(jpg|jpeg|png|webp)$",
                        RegexOption.IGNORE_CASE))
            }
            if (existing.isNotEmpty()) {
                if (onlyMissing != null) return fail("已有同名图片，请重新预览")
                if (publicationAssets != null && chosenUrl != null) return fail("上架不替换已有图片：" + base)
                if (chosenUrl == null) {
                    progress("跳过 " + base + "：已有图片，未选择替换")
                    assetResults.add(label + "：原有文件已保留（" + existing.first().name + "）")
                    continue
                }
                progress("同名洗版 " + base + "：" + item.source.name)
                val targetFile = existing.firstOrNull { it.name.equals(base + ".jpg", true) }
                    ?: existing.first()
                val result = QuarkSidecarReplacement.replace(ctx, media, owner,
                    targetFile, chosenUrl, cookie, agent, cancelled)
                if (!result.verified) return fail("图片 " + targetFile.name +
                    " 同名洗版未核实：" + result.message)
                writes++
                assetResults.add(label + "：已替换并核验（" + targetFile.name + "）")
                progress("同名洗版已核验：" + targetFile.name)
                continue
            }
            if (url == null) {
                missing.add(item.source.name + "：" + base + " 无可用图片")
                assetResults.add(label + "：未补全（TMDB 没有可用图片）")
                continue
            }
            val ext = url.substringAfterLast('.').lowercase(Locale.ROOT).let {
                if (it == "jpeg") "jpg" else it
            }
            val target = base + "." + ext
            if (onlyMissing != null && onlyMissing != target) return fail("图片格式发生变化")
            progress("下载 " + target + "：" + item.source.name)
            val content = try { MetadataCapabilityHost.downloadImage(url) } catch (e: Exception) {
                missing.add(item.source.name + "：" + base +
                    " 下载失败（" + (e.message ?: "网络错误") + "）")
                assetResults.add(label + "：下载失败，未上传（" +
                    (e.message ?: "网络错误") + "）")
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
            assetResults.add(label + "：已补全并核验（" + target + "）")
            progress("图片已核验：" + target)
        }

        if (onlyMissing != null && onlyMissing != "movie.nfo") return MediaScrapeOutcome(writes,missing,null,assetResults)
        if (cancelled()) return fail("刮削已取消，NFO 尚未生成")
        progress("核验 movie.nfo：" + item.source.name)
        val media = snapshot()
        if (!media.complete) return fail("NFO 作品目录读取失败：" + media.message)
        val owner = media.entries.singleOrNull {
            !it.folder && it.fid == item.source.fid && it.size == item.source.size
        } ?: return fail("生成 NFO 前正片身份变化")
        if (publicationAssets != null && (owner != item.source ||
            !publicationAssets.matches(media, owner, "movie")))
            return fail("上架后正片或 NFO 发生变化，已停止补全")
        val siblings = media.entries.filter {
            !it.folder && it.parentFid == owner.parentFid
        }
        val stemNfo = owner.name.substringBeforeLast('.') + ".nfo"
        if (siblings.none { it.name.equals("movie.nfo", true) || it.name.equals(stemNfo, true) }) {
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
            assetResults.add("电影信息：已生成并核验（movie.nfo）")
            progress("movie.nfo 已核验：" + item.source.name)
        } else {
            assetResults.add("电影信息：原有文件已保留（movie.nfo）")
            progress("跳过 movie.nfo：已有文件")
        }
        progress("刮削流程核验结束：" + item.source.name)
        RexMeeDiagnostics.record("scrape", "complete",
            "verified-writes=" + writes + " missing=" + missing.size)
        return MediaScrapeOutcome(writes, missing,
            assetResults = assetResults.toList())
    }
}
