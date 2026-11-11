#!/usr/bin/env python3
"""M6-49: no short-circuit TMDB scoring, reviewable unmatched, inline search, guarded approval."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui"
query = (core / "MediaAutoMovieQuery.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
picker = (ui / "TmdbCandidateReview.kt").read_text()
workbench = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
workflow = (r.parent / ".github/workflows/build.yml").read_text()
for phrase in (
    "val hanMatch = han.find(prefix)",
    "prefix.substring(hanMatch.range.last + 1)",
    "fun pushSequelForms(raw: String)",
    "fun score(movie: DiscoveryTitle, hints: AutoMovieSearchHints)",
    "fun isExact(movie: DiscoveryTitle, hints: AutoMovieSearchHints)",
    "fun rank(results: Collection<DiscoveryTitle>, hints: AutoMovieSearchHints)",
    "querySequels.intersect(candidateSequels)",
    "queries.take(4)",
):
    assert phrase in query, phrase
for phrase in (
    "internal data class MediaAutoReview(",
    "val reviews: List<MediaAutoReview> = emptyList()",
    "val reviews = mutableListOf<MediaAutoReview>()",
    "for (query in hints.queries.take(4))",
    "byId.putIfAbsent(movie.id, movie)",
    "reviews.add(MediaAutoReview(file, hints,",
    "MediaAutoMovieQuery.rank(byId.values, hints)",
    "return MediaAutoPreview(choices, skipped, limited.size, false, reviews)",
    "bindings.save(file, item.candidate,",
    "if (QuarkMediaMaintainer.hasPending(ctx))",
    "QuarkMediaMaintainer.executeMovie(ctx, area, file,",
    "if (!outcome.verified) return",
):
    assert phrase in auto, phrase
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
    "fun close() { searchTicket++ }",
    "MetadataCapabilityHost.searchMovie(MovieIdentity(query, hints.year), apiToken)",
    "byId.putIfAbsent(movie.id, movie)",
    "MediaAutoMovieQuery.score(movie, hints)",
):
    assert phrase in picker, phrase
for phrase in (
    "for (review in preview.reviews)",
    "TmdbCandidateReview(activity, ui, candidatePosterRows,",
    "dialog.setButton(AlertDialog.BUTTON_POSITIVE, \"确认\")",
    "dialog.setOnShowListener",
    "val movie = picker.selected",
    "MediaScrapeNaming.propose(review.source.name,",
    "approvedItems.add(MediaAutoItem(",
    "showScrapeReview(preview.copy(items = grouped), token)",
):
    assert phrase in workbench, phrase
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'testImplementation("junit:junit:4.13.2")' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-49-tmdb-review.py" in workflow
print("PASS M6-49: reviewable scored TMDB candidates, no search short-circuit, in-dialog search, guarded confirm")
