#!/usr/bin/env python3
"""M6-98: actual cloud outcomes are rendered as readable per-film/per-asset results."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
scrape = historical("core/MediaScrapeExecution.kt")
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
assert 'fun run(' not in auto
sheet = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeResultSheet.kt").read_text()
completion = (core / "extensions/OrganizeCompletion.kt").read_text()
session = (core / "extensions/WorkSession.kt").read_text()
assert "OrganizeResultSheet.show(activity, outcome, preview.items.size)" in panel
assert "OrganizeCompletion.from(approvals,execution,replaced)" in session
assert "val result = execution.items.getOrNull(index)" in completion
assert "index >= execution.completed || result == null" in completion
assert "Work(title, null, rows, notices, false,identity=identity)" in completion
assert "Work(title, plan.finalPath, ordered, result.missing, true," in completion
assert "result.verified.filter { it.kind == Kind.SUPPLY }" in completion
assert 'verb: String = "整理"' in sheet
assert '"${verb}完成"' in sheet and '"${verb}未完成"' in sheet
assert 'val review = approval.plan.review' in panel and 'approval.items.size,review.action.label(),onRecheck=retry' in panel
assert "outcome.reportLines" not in sheet and "MediaResultFormatter" not in sheet
assert "versions.any { it.needsAttention }" in sheet and "FlowTone.WARNING" in sheet
assert "result.assetResults)" in panel
assert "result.records.map" in panel
assert 'val report = "完成 " + outcome.finished' not in panel
assert "云端 GET 已核对新文件（目录、名称、FID、大小）" not in panel
assert "QuarkSidecarReplacement.replace(" in scrape
assert "QuarkScrapeAssetUploader.upload(" in scrape
assert "QuarkMediaMaintainer.executeMovie(" not in auto
assert "WorkBatchTransfer.execute(batch," in session
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-98-readable-results.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS M6-98: truthful per-film/per-asset results, no changed cloud write policy")
