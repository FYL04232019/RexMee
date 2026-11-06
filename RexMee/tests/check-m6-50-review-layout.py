#!/usr/bin/env python3
"""M6-50: compact review dialog, score next to metadata, centered icon toggle."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
poster = (ui / "MovieCandidatePosterRows.kt").read_text()
picker = (ui / "TmdbCandidateReview.kt").read_text()
panel = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

assert "matchingSummary: String? = null" in poster
assert "showDivider: Boolean = true" in poster
assert 'labels.addView(ui.caption("TMDB ID：" + movie.id))' in poster
assert "labels.addView(ui.caption(matchingSummary))" in poster
assert poster.index('labels.addView(ui.caption("TMDB ID：" + movie.id))') < poster.index(
    "labels.addView(ui.caption(matchingSummary))") < poster.index(
    'labels.addView(ui.caption("文件：" + sourcePath)')
assert "if (showDivider)" in poster
assert "host.addView(ui.divider()" in poster
assert 'showDivider = false' in panel
assert 'showDivider = false' in picker

# Search stays inside the current popup but appears ABOVE the poster/metadata.
assert 'ui.input("搜索 TMDB 作品")' in picker
assert picker.index("view.addView(searchRow)") < picker.index(
    "view.addView(selectedHost") < picker.index("view.addView(toggleRow")
assert "TmdbMovieLookup.search(MovieIdentity(query, hints.year), apiToken)" in picker

# Default collapsed single chevron: no separate fill, no text label, touch 48dp.
assert "private var expanded = false" in picker
assert "com.rexmee.app.R.drawable.ms_chevron_right" in picker
assert "private val toggle = FrameLayout(activity)" in picker
assert "LinearLayout.LayoutParams(dp(48), dp(48))" in picker
assert "FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)" in picker
assert "toggleIcon.rotation = if (expanded) 270f else 90f" in picker
assert "toggle.contentDescription = if (expanded)" in picker
assert "toggleRow.visibility = if (alternatives.isEmpty())" in picker
assert 'toggle.text = if (expanded)' not in picker

assert 'matchingSummary = "匹配评分：" +' in picker
assert '"匹配评分：" + MediaAutoMovieQuery.score(movie, hints)' in picker
assert "selectedHost.addView(ui.caption(" not in picker.split(
    "if (current == null) {", 1)[-1].split("val ordered = ordered()", 1)[0]
assert "startAutoMovies(preview.copy(items = approvedItems))" in panel
assert 'requestMethod = "POST"' not in poster + picker + panel

assert "versionCode = 114" in gradle
assert 'versionName = "0.6.77-m6-50-review-layout"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-50-review-layout.py" in workflow
print("PASS M6-50: inline score, elevated search, single centered chevron and no preview divider")
