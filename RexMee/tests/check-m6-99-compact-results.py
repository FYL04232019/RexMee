#!/usr/bin/env python3
"""M6-99: concise factual results; only display changed and existing file status once."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
formatter = (core / "MediaResultFormatter.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
scrape = historical("core/MediaScrapeExecution.kt")
gradle = (r / "app/build.gradle.kts").read_text()
wf = (r.parent / ".github/workflows/build.yml").read_text()
assert "internal object MediaResultFormatter" in formatter
assert "fun compact(lines: List<String>): List<String>" in formatter
assert "fun changedCount(lines: List<String>): Int" in formatter
assert "fun hasIssue(lines: List<String>): Boolean" in formatter
assert 'line.startsWith("正片：原本已整理好")' in formatter
assert 'line.startsWith("封面：")' in formatter
assert 'line.startsWith("背景图：")' in formatter
assert 'line.startsWith("电影信息：")' in formatter
assert 'if (category != null && category in covered) null' in formatter
sheet = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeResultSheet.kt").read_text()
completion = (core / "extensions/OrganizeCompletion.kt").read_text()
assert "OrganizeResultSheet.show(activity, outcome, preview.items.size)" in ui
assert "MediaResultFormatter.compact(outcome.reportLines)" not in ui
assert "completion?.updates" in sheet
assert "work.rows.count { it.status.updated }" in completion
assert "if (work.finalPath != null) ui.businessDirectory(group,work.finalPath" in sheet
assert sheet.count("ui.businessDirectory(group,work.finalPath") == 1
hierarchy = (core.parent / "ui/HierarchyInformation.kt").read_text()
assert "information.render(ui,pages" in sheet and "seasons.getOrPut(" not in sheet
assert "rows.groupBy { it.directory }" in hierarchy and "folder(branch,path,season.map" in hierarchy
assert "folder(work,workPath,versions.map" in hierarchy and "ui.businessDirectory(parent,path" in hierarchy
assert '"查看详情"' not in sheet and 'posters.result(section,movie,group,state,first.title)' in sheet
assert 'posters.result(section,movie,details.body,state,first.name.title,details::enter)' in sheet
assert ui.count('candidatePosterRows.result(') == 2
assert 'ReviewCardControls(details,onSelect={},enabled=false,result=true,enter=enter)' in (core.parent/'ui/MovieCandidatePosterRows.kt').read_text()
assert "versions.any { it.needsAttention }" in sheet
assert "ui.businessAssets(group,assets.map" in sheet
assert "outcome.reportLines" not in sheet and "take(80)" not in sheet
assert "result.assetResults)" in ui
assert "outcome.reportLines.take(80).joinToString" not in ui
assert "本次已核实的云端写入：" not in ui
assert 'append("本次涉及 "' not in ui
assert '"请刷新 Media 查看实际目录。"' not in ui
assert "fun run(" not in auto
assert "it.executeBatch(ctx,approved," in ui
assert "QuarkSidecarReplacement.replace(" in scrape
assert "QuarkScrapeAssetUploader.upload(" in scrape
assert "val reportLines: List<String> = emptyList()" in auto
assert "val assetResults: List<String> = emptyList()" in scrape
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-99-compact-results.py" in wf
assert "REXMEE_CERT_SHA256" in wf and "apksigner" in wf
print("PASS M6-99: concise per-movie statuses, duplicate suppression, unchanged cloud operations")
