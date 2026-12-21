#!/usr/bin/env python3
"""M6-49: no short-circuit TMDB scoring, reviewable unmatched, inline search, guarded approval."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui"
query = (core / "MediaAutoMovieQuery.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
recipe = (core / "extensions/TransferMovieRecognitionRules.kt").read_text()
picker = (ui / "TmdbCandidateReview.kt").read_text()
workbench = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
workflow = (r.parent / ".github/workflows/build.yml").read_text()
for phrase in (
    "fun fromPlugin(analysis: FilenameAnalysis)",
    "analysis.searchTitles",
    "fun score(movie: DiscoveryTitle, hints: AutoMovieSearchHints)",
    "fun isExact(movie: DiscoveryTitle, hints: AutoMovieSearchHints)",
    "fun rank(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints)",
    "querySequels.intersect(candidateSequels)",
    ".take(maxTerms)",
):
    assert phrase in query, phrase
for phrase in (
    "internal data class MediaAutoReview(",
    "val reviews: List<MediaAutoReview> = emptyList()",
    "for (query in hints.queries)",
    "ranking.merge(byId,search",
    "reviews=listOf(MediaAutoReview(file,hints,",
    "ranking.ordered(byId.values,hints)",
    "transferRecognitionHash=packageHash",
    "if (cancelled())",
):
    assert phrase in auto + recipe, phrase
assert "exactCandidate(" not in auto
assert "TMDB 片名与年份不是严格唯一匹配" not in auto
assert 'requestMethod = "POST"' not in auto + picker + workbench
for phrase in (
    "class TmdbCandidateReview(",
    'ui.input("搜索 TMDB 作品")',
    "private val byId = LinkedHashMap<Int, DiscoveryTitle>()",
    "var selected: DiscoveryTitle? = null",
    "var namingChoice: MovieTitleChoice? = null",
    "private var expanded = false",
    "if (expanded) View.VISIBLE else View.GONE",
    '"展开候选，共" + alternatives.size + "部"',
    "fun close() { searchTicket++; rowGeneration++; namingPending = false }",
    "MetadataCapabilityHost.searchMovie(identity, apiToken)",
    "manualPolicy.query(input,hints)",
    "candidatePolicy.merge(byId,results)",
    "candidatePolicy.score(movie, it)",
):
    assert phrase in picker, phrase
for phrase in (
    "for (review in preview.reviews)",
    "TmdbCandidateReview(activity, ui, candidatePosterRows,",
    "dialog.setButton(AlertDialog.BUTTON_POSITIVE, \"下一步\")",
    "dialog.setOnShowListener",
    "val movie = picker.selected",
    "item.copy(companions = associations, approvedNaming = naming)",
    "approvedItems.add(MediaAutoItem(",
    "showScrapeReview(preview.copy(items = approvedItems), token,",
):
    assert phrase in workbench, phrase
final_review = workbench.split("private fun showScrapeReview(", 1)[1].split(
    "private fun startAutoMovies(", 1)[0]
for phrase in (
    "val name = requireNotNull(item.approvedNaming)",
    "MediaScrapeNaming.requireCurrent(name)",
    'addNamingField("原文件名", item.source.name)',
    'addNamingField("最终文件名", finalName, primary = true)',
    'addNamingField("目标目录", folder)',
    'body.addNamingField("命名审核提示", name.reviewNotes.joinToString("\\n"))',
    "addView(ui.text(value, if (primary) 17f else 14f, bold = primary).apply {",
    'ui.collapsible("原文件名与原路径", original, compact = true)',
    'ui.collapsible("刮削资料", scrapeDetails, compact = true)',
    "for ((index, parameter) in name.reviewParameters.withIndex())",
    "ui.text(parameter.value).apply { includeFontPadding = false }",
    "minimumHeight = dp(32)",
    "isBaselineAligned = false",
    "row.addView(label, LinearLayout.LayoutParams(dp(108), -2))",
    "row.addView(value, LinearLayout.LayoutParams(-1, -2))",
    "if (index < name.reviewParameters.lastIndex)",
    'flowHeading(activity, if (publishing) "上架预览" else "整理与刮削审核", tone)',
    ".setCustomTitle(title)",
    "dialog.getButton(AlertDialog.BUTTON_POSITIVE)",
    "styleFlowButtons(dialog, colors)",
    "startAutoMovies(preview.copy(items = items), approved)",
):
    assert phrase in final_review, phrase
assert final_review.index('addNamingField("最终文件名"') < final_review.index('ui.collapsible("原文件名与原路径"')
assert 'scrapeDetails.addView(openChoices)' in final_review
parameter_table = final_review.split("for ((index, parameter) in name.reviewParameters.withIndex())", 1)[1].split(
    "if (name.reviewNotes.isNotEmpty())", 1)[0]
assert "LinearLayout.LayoutParams(0, -2," not in parameter_table
session = (core/"extensions/WorkSession.kt").read_text()
assert "naming.metadataId == item.tmdbId" in session
assert "it.id == item.tmdbId" in session
assert "approvedNaming = naming" in workbench
assert "it.executeBatch(ctx,approved," in workbench
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'testImplementation("junit:junit:4.13.2")' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
# Multi-item review keeps full-width, wrap-content rows inside one scroll body.
assert 'addView(body, FrameLayout.LayoutParams(-1, -2))' in final_review
assert 'body.addView(result, LinearLayout.LayoutParams(-1, -2)' in final_review
assert 'val reviewRows = (firstRow until body.childCount).map(body::getChildAt)' in final_review
assert 'body.addView(conflictNotice)' in final_review
assert 'body.addView(skip, LinearLayout.LayoutParams(-2, -2).apply { skip.minimumHeight = dp(48) })' in final_review
flow = (ui / "FlowViews.kt").read_text()
assert 'roundedFill(context, if (primary) palette.accent else Color.rgb(228, 236, 247), 999f)' in flow
assert 'val pad = px(16)' in flow and 'minWidth = px(48)' in flow
assert 'minHeight = px(48)' in flow
assert 'textSize = 19f' in flow and 'flowBlock(tone, palette)' in flow
assert "python3 tests/check-m6-49-tmdb-review.py" in workflow
print("PASS M6-49: reviewable scored TMDB candidates, no search short-circuit, in-dialog search, guarded confirm")

# 0.7.135: single publication uses the same displayed frozen plan, not a second confirmation.
assert 'if (transferring)' in final_review
assert 'it.review(item.source, action, item)' in final_review
assert 'reviewFolder(frozen.source, frozen.action, frozen.item, frozen, preview.transferRecognitionHash)' in final_review
assert 'current.map { it.item } == selectedItems()' in final_review
assert 'mediaOrganizer.reviewMovie(' not in final_review
assert 'mediaOrganizer.publishMovie(' not in workbench
assert 'session.execute(ctx,approved)' in workbench
