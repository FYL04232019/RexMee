#!/usr/bin/env python3
"""M6-49: no short-circuit TMDB scoring, reviewable unmatched, inline search, guarded approval."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui"
query = (core / "MediaAutoMovieQuery.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
recipe = (core / "extensions/TransferMovieRecognitionRules.kt").read_text()
assert "requests.review(" in recipe
recipe += (core / "extensions/WorkRecognition.kt").read_text()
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
    "for (title in hints.queries)",
    "ranking.merge(byId,page)",
    "reviews=listOf(review)",
    "ranking.ordered(byId.values,evidence)",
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
    "val selected: DiscoveryTitle? get() = selection.id?.let(byId::get)",
    "val namingChoice: MovieTitleChoice? get() = selection.id?.let(names::get)",
    'ReviewCardControls(alternativesHost,onSelect={ current?.let(::choose) }',
    'ReviewCardControls(null,onSelect={ choose(movie) }',
    "fun close() { closed = true; searchTicket++; generation++; listGeneration++ }",
    "MetadataCapabilityHost.searchMovie(identity, apiToken)",
    "requireNotNull(manualPolicy)",
    ".query(input)",
    "ticket != searchTicket || !valid()",
    "if (input == null) expandedOnce = true else page = hits",
    "group.close(); namingPending = false",
    "candidatePolicy.merge(byId,results)",
    "candidatePolicy.score(movie, it)",
):
    assert phrase in picker, phrase
assert "fun query(input: String): MovieIdentity?" in query
assert "hints?.year" not in query.split("class MovieManualSearchPolicy",1)[1].split("object MediaAutoMovieQuery",1)[0]
assert 'MovieIdentity(hints?.primaryTitle ?: byId.values.first().title,0)' in picker
assert 'WorkCandidateGroup(activity,ui,decision,options' in (ui/"HierarchyReviewSheet.kt").read_text()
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
    'ui.showReviewedPlan(label,plan,select=',
    'ui.showUnverifiedInformation(label,enriched.single { it.source.fid == id }',
    'val information = ui.column().apply { colorScope("review:$sourceId") }',
    'ui.addSection(shared.files, information)',
    'val title = flowHeading(activity,reviewHeading)',
    'reviewHeading.updateSummary(',
    ".setCustomTitle(title)",
    "dialog.getButton(AlertDialog.BUTTON_POSITIVE)",
    "styleFlowButtons(dialog, colors, actions)",
    "startAutoMovies(preview.copy(items = items), approved)",
):
    assert phrase in final_review, phrase
rows = (ui / "ReviewedPlanRows.kt").read_text()
components = (ui / "BusinessInformationRows.kt").read_text()
for phrase in ("businessDirectory(shared?.directories ?: host", "businessFile(host", "businessParameters(host", "businessAssets(host"):
    assert phrase in rows, phrase
for title in ("目录信息", "正片文件", "命名参数", "刮削资料"):
    assert title in components, title
assert components.index('"目标路径"') < components.index('"原始路径"')
assert components.index('"目标名称"') < components.index('"原始名称"')
assert 'ui.auditSummary(' in workbench
for obsolete in ("完整上架路径", "原文件名与原路径", "查看执行计划", "上架资料"):
    assert obsolete not in final_review, obsolete
assert 'picker.showChoices()' in final_review
shared = (ui / "HubWidgets.kt").read_text()
assert 'value.maxLines = Int.MAX_VALUE' in shared
assert 'InformationColumns(context,labelView,value)' in shared
assert 'InformationColumns(ctx,label,' in components
assert 'groupRow(row, i, rows.size, current = row.isSelected, role = role)' in shared
session = (core/"extensions/WorkSession.kt").read_text()
assert "naming.metadataId == item.tmdbId" in session
assert "it.id == item.tmdbId" in session
assert "approvedNaming = naming" in workbench
assert "it.executeBatch(ctx,approved," in workbench
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'testImplementation("junit:junit:4.13.2")' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
# Multi-item review keeps full-width, wrap-content rows inside one scroll body.
assert 'addView(body, FrameLayout.LayoutParams(-1, -2))' in final_review
assert 'ui.addSection(shared.files, information)' in final_review
assert 'for (versions in enriched.groupBy { it.tmdbId }.values)' in final_review
assert 'body.addView(conflictNotice)' in final_review
assert 'ReviewCardControls(workDetail,onSelect={ toggleSkipped(keys) }' in final_review
flow = (ui / "FlowViews.kt").read_text()
assert 'semanticAction(palette, role, 999f)' in flow
assert 'button === dialog.getButton' not in flow and 'it === primary' not in flow
assert 'button to requireNotNull(role)' in flow
assert 'AlertDialog.BUTTON_NEGATIVE to actions.negative' in flow
assert 'AlertDialog.BUTTON_NEUTRAL to actions.neutral' in flow
assert 'AlertDialog.BUTTON_POSITIVE to if (palette.darkTheme) actions.darkPositive else actions.positive' in flow
ink = (ui / "SurfaceInk.kt").read_text().split('internal fun TextView.semanticAction', 1)[1]
assert 'primary: Boolean' not in ink and 'text.toString()' not in ink
assert 'if (role == ActionRole.ORDINARY)' in ink and 'SurfaceInk.ordinary(' in ink
assert 'colors.actionField(role)' in ink
assert 'actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)' in workbench
assert 'val pad = px(16)' in flow and 'minWidth = px(48)' in flow
assert 'minHeight = px(48)' in flow
assert 'textSize = 21f' in flow and 'flowBlock(tone, palette)' in flow
assert 'class FlowStatusCard' in flow and 'fun updateSummary' in flow
assert "python3 tests/check-m6-49-tmdb-review.py" in workflow
print("PASS M6-49: reviewable scored TMDB candidates, stop on unique exact evidence, in-dialog search, guarded confirm")

# 0.7.135: single publication uses the same displayed frozen plan, not a second confirmation.
assert 'if (transferring)' in final_review
assert 'it.review(item.source, action, item)' in final_review
assert 'reviewFolder(frozen.source, frozen.action, frozen.item, frozen, preview.transferRecognitionHash)' in final_review
assert 'current.map { it.item } == selectedItems()' in final_review
assert 'mediaOrganizer.reviewMovie(' not in final_review
assert 'mediaOrganizer.publishMovie(' not in workbench
assert 'session.execute(ctx,approved, { event ->' in workbench
