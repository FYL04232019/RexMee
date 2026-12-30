#!/usr/bin/env python3
"""M6-56: Quark folder browser renders independent search/breadcrumb, solid file groups."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
quark = (root / "app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

# Neutral page background; no square-corner white monolith.
assert 'setBackgroundColor(colors.surface)' not in quark
assert 'setPadding(0, dp(8), 0, dp(20))' in quark
assert quark.count('background = colors.panel(activity,Diffusion.Panel.SEARCH,16f)') == 1
pathbar=(root / 'app/src/main/java/com/rexmee/app/ui/RexMeePathBar.kt').read_text()
assert 'background = colors.panel(context, Diffusion.Panel.BREADCRUMB, 16f)' in pathbar
assert 'HorizontalScrollView(context)' in pathbar
assert 'setOnClickListener { navigate(index) }' in pathbar
assert 'private val breadcrumbCard = RexMeePathBar(activity, colors).apply' in quark
assert 'private val searchCard = LinearLayout(activity).apply' in quark
assert 'private val filesCard = LinearLayout(activity).apply' in quark
assert 'minimumHeight = dp(84)' in quark

# Search is globally floating; actual file rows own the solid surface.
assert "background =" not in quark.split("private val filesCard", 1)[1].split("private val searchField", 1)[0]
assert "ui.appendGroupRow(items, row)" in quark
assert 'breadcrumbCard.showPath(stack.mapIndexed' in quark
assert 'searchCard.addView(searchRow, LinearLayout.LayoutParams(-1, -2))' in quark
assert 'filesCard.addView(status.apply { setPadding(0, dp(4), 0, dp(8)) })' in quark
assert 'filesCard.addView(items)' in quark
assert 'filesCard.addView(moreButton, LinearLayout.LayoutParams(-1, dp(44)).apply' in quark
assert 'view.addView(breadcrumbCard, LinearLayout.LayoutParams(-1, -2).apply {' in quark
assert 'view.addView(searchCard, LinearLayout.LayoutParams(-1, -2).apply {' in quark
assert 'view.addView(filesCard, LinearLayout.LayoutParams(-1, -2))' in quark
assert quark.count('bottomMargin = dp(12)') == 2
assert 'searchCard.visibility = View.GONE' in quark
assert 'breadcrumbCard.visibility = if (root) View.GONE else View.VISIBLE' in quark
assert 'navigate = ::navigateTo)' in quark
assert 'background = roundedFill(activity, colors.subtle, 12f)' not in quark

# Breadcrumb behavior and source visibility must survive purely visual refactoring.
for fragment in (
    'navigate = ::navigateTo)',
    'while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)',
    'onFolderChanged(if (root) rootTitle else stack.last().title, root)',
    'entries.forEach(::addEntry)',
    '.forEach(::addEntry)',
    'if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)',
    'if (nextPage > 1 && !hasMore) return',
    'fun refreshCurrentFolder(): Boolean {',
    'status.visibility = View.VISIBLE',
    'onBusyChanged(true)',
    'onBusyChanged(false)',
):
    assert fragment in quark, fragment
assert 'content.addView(nativeBrowser.view, LinearLayout.LayoutParams(-1, -2))' in main
assert 'updateDriveFolderToolbar(item, folderTitle, root)' in main

# No new cloud writes or altered signing policy.
assert 'requestMethod = "POST"' not in quark
assert 'requestMethod = "DELETE"' not in quark
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-56-quark-rounded-cards.py' in workflow
print('PASS M6-56: Quark root and nested folders use solid shared file rows with independent search and breadcrumb controls')
