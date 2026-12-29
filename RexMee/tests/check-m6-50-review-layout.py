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
assert 'candidatePosterRows.addRow(body, movie' in panel
assert 'posterRows.addRow(selectedHost, current' in picker

# Search remains available inside the compound work-card details (visible for unresolved identity).
assert 'ui.input("搜索 TMDB 作品")' in picker
assert "view.addView(selectedHost" in picker
assert "details.addView(searchRow)" in picker and "ui.addSection(details,alternativesHost)" in picker
assert "MetadataCapabilityHost.searchMovie(identity, apiToken)" in picker

# Shared fold controls visibility, preserves original initial state and review callbacks.
assert "private var expanded = false" in picker
assert "expanded = byId.isNotEmpty() && selected == null" in picker
assert "ReviewCardControls(details,onSelect=" in picker
assert "initiallyExpanded=expanded,onExpandedChanged=" in picker
assert "onExpandedChanged={ expanded=it }" in picker
assert "if (alternatives.isEmpty()) return" in picker
assert "details.visibility = if (expanded) View.VISIBLE else View.GONE" in (ui / "ReviewCardControls.kt").read_text()
assert "ms_chevron_right" not in picker and "toggleIcon" not in picker
shared = (ui / "HubWidgets.kt").read_text()
assert "body.visibility = if (expanded) View.VISIBLE else View.GONE" in shared
assert 'toggle.showFoldState(expanded)' in shared
fold = (ui / "RexMeeFoldIndicator.kt").read_text()
assert "ms_chevron_right" in fold and "if (expanded) -90f else 90f" in fold

assert "matchingSummary = match(current)?.label" in picker and "matchingSummary = match(movie)?.label" in picker
assert "review.source.fid to picker.selectedMatch" in panel and "matches[sourceId]?.label" in panel
assert 'MatchEvidence(candidatePolicy.score(movie, it),candidatePolicy.isExact(movie,it))' in picker
assert '"匹配评分：" + score + if (exact) " · 精确匹配"' in (ui / "WorkSelection.kt").read_text()
assert '"匹配分 "' not in picker
assert "showScrapeReview(preview.copy(items = approvedItems), token," in panel
assert 'requestMethod = "POST"' not in poster + picker + panel

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-50-review-layout.py" in workflow
print("PASS M6-50: inline score, elevated search, shared fold and no preview divider")
