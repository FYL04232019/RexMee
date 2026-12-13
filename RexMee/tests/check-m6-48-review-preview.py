#!/usr/bin/env python3
"""M6-48: review preview polish; no change to cloud writer or other movie matching screens."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
poster = (ui / "MovieCandidatePosterRows.kt").read_text()
organize = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for token in (
    "background = GradientDrawable().apply",
    "setColor(Color.TRANSPARENT)",
    "cornerRadius = dp(10).toFloat()",
    "clipToOutline = true",
    "val posterParams = if (onNamingSelected != null)",
    "LinearLayout.LayoutParams(dp(84), dp(126))",
    "else LinearLayout.LayoutParams(dp(62), dp(92))",
    "line.addView(poster, posterParams)",
    'labels.addView(ui.caption("TMDB ID：" + movie.id))',
    'labels.addView(ui.caption("年份：" + movie.year +',
    "if (onNamingSelected != null) {",
    'nameRow.addView(ui.caption("片名："))',
    "currentTitle.setOnClickListener",
    "loadPoster(movie, poster, valid, posterToken)",
):
    assert token in poster, token

assert 'setTitle("预览审核")' in organize
assert 'setTitle("确认整理")' not in organize
assert 'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认")' in organize
assert 'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认整理")' not in organize
assert '.setNegativeButton("取消", null)' in organize
assert 'showScrapeReview(preview.copy(items = approvedItems), token,' in organize
assert 'val approved = preview.copy(items = includedItems().map { item ->' in organize
assert 'if (review == null) startAutoMovies(approved)' in organize
assert 'else executeReviewedMovies(approved, review)' in organize
assert 'candidatePosterRows.addRow(body, movie, item.year,' in organize
assert 'sourcePath = item.source.path' in organize
assert 'onNamingSelected = { choice ->' in organize
assert 'requestMethod = "POST"' not in poster + organize

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-48-review-preview.py" in workflow
print("PASS M6-48: review title, confirm action, 84x126 rounded poster, separate TMDB ID")
