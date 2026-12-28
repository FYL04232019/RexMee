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
    "RexMeeArtworkView(activity)",
    "scaleType = ImageView.ScaleType.CENTER_CROP",
    "val posterParams = LinearLayout.LayoutParams(dp(84), dp(126))",
    "LinearLayout.LayoutParams(dp(84), dp(126))",
    "internal data class CandidateCard(",
    "line.addView(poster, posterParams)",
    'labels.addView(ui.caption("TMDB ID：" + movie.id))',
    'labels.addView(ui.caption("年份：" + movie.year +',
    "if (onNamingSelected != null && canChoose) {",
    'nameRow.addView(ui.caption("片名："))',
    "currentTitle.setOnClickListener",
    "loadPoster(movie, poster, valid, posterToken)",
):
    assert token in poster, token

assert "dp(62)" not in poster and "dp(92)" not in poster
assert "TMDB #" not in poster and 'ui.caption("原名："' not in poster
assert "posterRows.addRow(listHost," in (ui / "TmdbCandidateReview.kt").read_text()
assert 'posters.addRow(host,option.card(src.type)' in (ui / "HierarchyReviewSheet.kt").read_text()

artwork = (ui / "RexMeeArtwork.kt").read_text()
assert "RADIUS_DP = 8f" in artwork and "clip.addRoundRect(bounds, radius, radius" in artwork
assert 'flowHeading(activity,"预览审核",FlowTone.PREVIEW,summary)' in organize
assert 'setTitle("确认整理")' not in organize
assert 'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步")' in organize
assert 'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认整理")' not in organize
assert '.setNegativeButton("取消", null)' in organize
assert 'showScrapeReview(preview.copy(items = approvedItems), token,' in organize
assert 'startAutoMovies(preview.copy(items = items), approved)' in organize
assert 'candidatePosterRows.addRow(body, movie, item.year,' in organize
assert 'sourcePath = if (publishing) item.source.name else null' in organize
assert 'ui.collapsible("原路径", ui.caption(owner.path)' not in organize
assert 'val identity = if ((sourceNames[owner.name] ?: 0) > 1) owner.path else owner.name' in organize
assert 'text = companionReviewLabel(candidate)' in organize
assert '核对片名与配套文件，下一步' not in organize
assert 'onNamingSelected = { choice ->' in organize
assert 'requestMethod = "POST"' not in poster + organize

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-48-review-preview.py" in workflow
print("PASS M6-48: review title, confirm action, 84x126 rounded poster, separate TMDB ID")
