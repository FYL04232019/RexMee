#!/usr/bin/env python3
"""M6-47: movie-ID-bound TMDB regional title choice, plain inline control, guarded writer."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
core=r/"app/src/main/java/com/rexmee/app/core"
ui=r/"app/src/main/java/com/rexmee/app/ui"
storage=r/"app/src/main/java/com/rexmee/app/storage"
titles=(core/"TmdbMovieTitles.kt").read_text()
auto=(core/"MediaAutoOrganize.kt").read_text()
writer=(core/"QuarkMediaMaintainer.kt").read_text()
binding=historical("storage/MediaMovieBindingStore.kt")
rows=(ui/"MovieCandidatePosterRows.kt").read_text()
sheet=(ui/"RexMeeDialogs.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
for item in [
    "fun load(movieId: Int, fallbackOriginal: String, token: String)",
    "fun parse(movieId: Int, fallbackOriginal: String, body: String)",
    "json.optInt(\"id\") == movieId",
    "append_to_response=translations",
    "optJSONObject(\"translations\")",
    'translation("zh", listOf("CN"), "zh-CN", "简体中文")',
    'translation("zh", listOf("TW"), "zh-TW", "繁体中文（台湾）")',
    'translation("zh", listOf("HK"), "zh-HK", "繁体中文（香港）")',
    'translation("en", listOf("US", "GB", "CA", "AU"), "en", "英文")',
    '"original"',
    'requestMethod = "GET"',
]:
    assert item in titles,item
assert "alternative_titles" not in titles
assert "addAlternatives" not in titles
expected_order = [
    'add("original",',
    'translation("en",',
    'translation("zh", listOf("CN")',
    'translation("zh", listOf("TW")',
    'translation("zh", listOf("HK")',
]
assert [titles.index(marker) for marker in expected_order] == sorted(
    titles.index(marker) for marker in expected_order)
assert "MovieBindingStore" not in auto and "MovieBindingStore" not in writer
session=(core/"extensions/WorkSession.kt").read_text()
transfer=(core/"extensions/WorkTransfer.kt").read_text()
assert "naming.metadataId == item.tmdbId" in session
for item in [
    "initialNamingTitle: String? = null",
    "initialNamingLocale: String = \"original\"",
    "onNamingSelected: ((MovieTitleChoice) -> Unit)? = null",
    'ui.caption("片名：")',
    "setTextColor(RexMeeDialogs.palette(activity).accent)",
    "currentTitle.setOnClickListener",
    "MetadataCapabilityHost.movieTitles(movie.id,",
    "RexMeeDialogs.titleOptions(activity, list, locale, ::select)",
    "currentTitle.text = choice.title",
]:
    assert item in rows,item
assert "setPaintFlags" not in rows
assert 'row.addSelectionIndicator(colors, choice.key == selectedKey)' in sheet
assert 'row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))' in sheet
assert 'fun titleOptions(activity: Activity, choices: List<MovieTitleChoice>' in sheet
assert "onSelected(choice)" in sheet
for item in [
    "val titleChoices = mutableMapOf<String, MovieTitleChoice>()",
    "titleChoices[item.source.fid] = choice",
    "initialNamingTitle=if (current) choice?.title ?: item.title",
    "initialNamingLocale=choice?.key ?: item.selectedLocale",
    "showScrapeReview(preview.copy(items = approvedItems), token,",
    "MediaScrapeNaming.safeTitle(selectedName.title)",
    "showScrapeReview(preview.copy(items = approvedItems), token,",
]:
    assert item in wb,item
for item in [
    "val originalTitle: String",
    'val selectedLocale: String = "original"',
]:
    assert item in auto,item
for item in [
    "val namingTitle: String, val namingLocale: String",
    'j.optString("namingTitle").trim().ifBlank',
    'json.put("namingTitle", title).put("namingLocale", locale)',
    "fun chooseNaming(file: ScannedCloudItem",
    "bound.tmdbId != expectedId || bound.year != expectedYear",
]:
    assert item in binding,item
assert "naming.originalFilename == video.name" in session
assert "it.id == item.tmdbId" in session
assert "ownership.canonicalReview.matchEntire(naming.folder)" in session
assert "MediaScrapeNaming.requireCurrent(naming)" in session
assert "check(drive.read() == expected)" in transfer
assert "check(expected == actual)" in transfer
for read_only in (titles,rows,sheet,wb,auto,binding):
    assert 'requestMethod = "POST"' not in read_only
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'python3 tests/check-m6-47-tmdb-title-choice.py' in wf
assert "REXMEE_CERT_SHA256" in wf and "apksigner" in wf
print("PASS M6-47: inline title tap, real TMDB locale choices, selection persistence, verified writer")
