#!/usr/bin/env python3
"""M6-80: seamless native TMDB poster pagination."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
panel = (r/'app/src/main/java/com/rexmee/app/ui/DiscoveryPanel.kt').read_text()
main = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
ui = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()

# Rows must continue across page boundaries without a blank third cell.
assert 'private var openRow: LinearLayout? = null' in panel
assert 'private var openRowCount = 0' in panel
assert 'items.forEach { movie ->' in panel
assert 'items.chunked(3)' not in panel
assert 'repeat(3) { slot ->' in panel
assert 'row.removeViewAt(i)' in panel
assert 'row.addView(col, i, LinearLayout.LayoutParams(0, -2, 1f)' in panel
assert 'openRowCount++' in panel
assert 'if (openRowCount == 3)' in panel
assert 'results.addView(newRow)' in panel
# Across-page identity, not just dedupe within one network response.
assert 'private val seenTitles = HashSet<String>()' in panel
assert 'seenTitles.add("${it.mediaType}:${it.id}")' in panel
assert 'append(uniqueTitles)' in panel
assert 'seenTitles.clear()' in panel
assert 'autoLoadPaused = uniqueTitles.isEmpty() && page <= maxPage' in panel

# Poster requests from page N can finish after page N+1 starts.
assert 'private var posterGeneration = 0' in panel
assert 'loadPoster(movie.posterPath, poster, posterGeneration)' in panel
assert 'if (validPoster(generation)) {\n                        target.setImageBitmap(bitmap)\n                        if (target === previewSource) previewTarget?.setImageBitmap(bitmap)' in panel
assert 'generation == posterGeneration' in panel
assert panel.count('posterGeneration++') == 2

# Inline loader on later pages never activates the opaque full-page scrim.
assert 'val firstPage = p == 1' in panel
assert 'if (firstPage) onBusyChanged(true)' in panel
assert 'else paginationLoading.visibility = View.VISIBLE' in panel
assert panel.count('if (firstPage) onBusyChanged(false)') == 2
assert 'inlineLoadingSpinner(activity, colors)' in panel
assert 'paginationLoading.visibility = View.GONE' in panel
assert 'internal fun centeredLoadingLayer(' in ui
assert 'onBusyChanged = loadingSink(), viewport = homeScroll' in main

# Retry, category isolation and security identity remain unchanged.
assert 'viewport.viewTreeObserver.addOnScrollChangedListener(scrollListener)' in panel
assert 'observer.removeOnScrollChangedListener(scrollListener)' in panel
assert 'more = ui.action("重试加载", ActionRole.ORDINARY)' in panel
assert 'if (!valid(id)) return@runOnUiThread' in panel
assert 'launchDiscoveryResourceSearch(title)' in main
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-80-seamless-discovery.py' in wf
print('PASS M6-80: no duplicate pages, no white flash, no row seam')
