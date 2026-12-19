#!/usr/bin/env python3
"""M6-98: actual cloud outcomes are rendered as readable per-film/per-asset results."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
scrape = (core / "MediaScrapeExecution.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
panel = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
workflow = (r.parent / ".github/workflows/build.yml").read_text()
assert "val assetResults: List<String> = emptyList()" in scrape
assert "val assetResults = mutableListOf<String>()" in scrape
assert "assetResults = assetResults.toList()" in scrape
assert 'assetResults.toList() + ("当前处理未完成：" + reason)' in scrape
for marker in (
    "封面、背景图、电影信息：未检查",
    "原有文件已保留（", "已替换并核验（",
    "未补全（TMDB 没有可用图片）", "下载失败，未上传（",
    "已补全并核验（", "电影信息：已生成并核验（movie.nfo）",
    "电影信息：原有文件已保留（movie.nfo）",
):
    assert marker in scrape, marker
assert "if (!result.verified) return fail(" in scrape
assert scrape.index('assetResults.add(label + "：已补全并核验') > scrape.index('if (!result.verified) return fail("图片 " + target')
assert scrape.index('assetResults.add(label + "：已替换并核验') > scrape.index('if (!result.verified) return fail("图片 " + targetFile.name')
assert "val reportLines: List<String> = emptyList()" in auto
assert "MediaAutoOutcome(f, u, w, stopped, message, reportLines.toList())" in auto
assert "return reported(finished," in auto
assert 'reportLines.add("《" + item.title' in auto
assert "正片：原本已整理好，没有重复移动或改名" in auto
assert "正片：已整理并完成云端核验" in auto
assert "配套文件：本次没有勾选（未改动）" in auto
assert "reportLines.addAll(scrapeResult.assetResults)" in auto
sheet = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeResultSheet.kt").read_text()
completion = (core / "extensions/OrganizeCompletion.kt").read_text()
session = (core / "extensions/WorkSession.kt").read_text()
assert "OrganizeResultSheet.show(activity, outcome, preview.items.size)" in panel
assert "OrganizeCompletion.from(approvals,execution,replaced)" in session
assert "val result = execution.items.getOrNull(index)" in completion
assert "index >= execution.completed || result == null" in completion
assert "Work(title, null, rows, notices, false)" in completion
assert "Work(title, plan.finalPath, ordered, result.missing, true)" in completion
assert "result.verified.filter { it.kind == Kind.SUPPLY }" in completion
assert '"整理完成"' in sheet and '"整理未完成"' in sheet
assert "outcome.reportLines" not in sheet and "MediaResultFormatter" not in sheet
assert "work.needsAttention" in sheet and "FlowTone.WARNING" in sheet
assert "result.assetResults)" in panel
assert 'val report = "完成 " + outcome.finished' not in panel
assert "云端 GET 已核对新文件（目录、名称、FID、大小）" not in panel
assert "QuarkSidecarReplacement.replace(" in scrape
assert "QuarkScrapeAssetUploader.upload(" in scrape
assert "QuarkMediaMaintainer.executeMovie(ctx, area, file," in auto
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-98-readable-results.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS M6-98: truthful per-film/per-asset results, no changed cloud write policy")
