#!/usr/bin/env python3
"""M6-50: compact review dialog, score next to metadata, shared fold and solid candidate groups."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
poster = (ui / "MovieCandidatePosterRows.kt").read_text()
picker = (ui / "TmdbCandidateReview.kt").read_text()
panel = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

assert "matchingSummary: String? = null" in poster
assert "showDivider" not in poster
assert 'labels.addView(ui.caption("TMDB ID：" + movie.id))' in poster
assert "labels.addView(ui.caption(matchingSummary))" in poster
assert poster.index('labels.addView(ui.caption("TMDB ID：" + movie.id))') < poster.index(
    "labels.addView(ui.caption(matchingSummary))") < poster.index(
    'labels.addView(ui.caption("文件：" + sourcePath)')
assert "ui.groupRow(line, 0, 1, current = selectionChecked == true, role = GroupRole.CHOICE)" in poster
assert "ui.divider()" not in poster
assert 'candidatePosterRows.addRow(parent,entry' in panel
assert 'bind(selectedHost,current' in picker

# Search remains available for unresolved identity with an independent first-stage fold.
assert 'ui.input("搜索 TMDB 作品")' in picker
assert picker.index("if (decision.id == null) view.addView(searchRow)") < picker.index("ui.addSection(view,selectedHost)")
assert picker.index("ui.addSection(view,selectedHost)") < picker.index("ui.addSection(view,alternativesHost)")
assert "MetadataCapabilityHost.searchMovie(identity, apiToken)" in picker

# First-stage fold owns candidates only. Second-stage fold preserves real details.
assert "ReviewCardControls(null,onSelect=" in picker
assert "排除此作品" not in picker and "取消排除" not in picker
assert "alternatives.isEmpty() ->" in picker and "没有其他候选" in picker
assert "ReviewCardControls(alternativesHost,onSelect={ current?.let(::choose) }" in picker
controls = (ui / "ReviewCardControls.kt").read_text()
assert "val content = details ?: return" in controls
assert "content.visibility = if (expanded) View.VISIBLE else View.GONE" in controls
assert "ms_chevron_right" not in picker and "toggleIcon" not in picker
shared = (ui / "HubWidgets.kt").read_text()
assert "body.visibility = if (expanded) View.VISIBLE else View.GONE" in shared
assert 'toggle.showFoldState(expanded)' in shared
fold = (ui / "RexMeeFoldIndicator.kt").read_text()
assert "ms_chevron_right" in fold and "if (expanded) -90f else 90f" in fold

assert "bind(alternativesHost,movie,false,controls)" in picker and "matchingSummary = match(movie)?.label" in picker
assert "review.source.fid to picker.selectedMatch" in panel and "matches[sourceId]?.label" in panel
assert 'MatchEvidence(candidatePolicy.score(movie, it),candidatePolicy.isExact(movie,it))' in picker
assert '"匹配评分：" + score + if (exact) " · 精确匹配"' in (ui / "WorkSelection.kt").read_text()
assert '"匹配分 "' not in picker
assert "showScrapeReview(preview.copy(items = approvedItems), token," in panel
assert 'requestMethod = "POST"' not in poster + picker + panel

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-50-review-layout.py" in workflow
print("PASS M6-50: inline score, elevated search, shared fold and no preview divider")
