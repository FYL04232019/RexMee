#!/usr/bin/env python3
"""M4-05: author metadata belongs to an observed SEARCH row, never a second GET."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
js = (root/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
ui = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
search = ui[ui.index('private fun showSearch()'):ui.index('private fun showOrganize()')]
extract = ui[ui.index('private fun extractSiteResults('):ui.index('private fun showSiteQuickReplies(')]
card = search[search.index('siteItems.forEachIndexed { index, item ->'):search.index('if (siteItems.isEmpty()')]
assert 'const author = row.querySelector(' in js
assert "authorSelector" in js
assert "row.querySelector(${js(authorSelector)})" in js
assert "author:((author && author.textContent)" in js
assert 'val author = row.optString("author")' in extract
assert 'tags, author))' in extract
assert 'item.author?.let { " · $it" }' in card
assert 'panel.addView(ui.caption(metadata)' in card
assert 'panel.setOnClickListener { showResourceDetail(item) }' in card
assert 'startSiteDetailCheck' not in card
assert 'loadUrl(' not in card
assert 'versionCode = 43' in (root/'app/build.gradle.kts').read_text()
print('PASS: optional search-row author, same DOM only, no result-card network or inspection')
