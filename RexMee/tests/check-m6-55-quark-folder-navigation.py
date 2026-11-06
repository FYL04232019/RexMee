#!/usr/bin/env python3
"""M6-55: flat native Quark root and folder breadcrumbs, loaded-page search only."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
main = (ui / "MainActivity.kt").read_text()
drive = (ui / "QuarkNativeBrowserPanel.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
wf = (root.parent / ".github/workflows/build.yml").read_text()

detail = main.split("private fun showDriveDetail(item: DriveHomeItem) {",1)[1].split(
    "private fun showDriveActions(item: DriveHomeItem) {",1)[0]
toolbar = main.split("private fun updateDriveFolderToolbar(",1)[1].split(
    "private fun showDriveDetail(",1)[0]

# No redundant domain or heading; the native browser now owns two distinct rounded cards.
assert 'ui.subheading("网盘文件 · 原生浏览")' not in detail
assert 'content.addView(nativeBrowser.view, LinearLayout.LayoutParams(-1, -2))' in detail
assert 'val panel = ui.panel()' in detail.split("} else {",1)[1]
assert 'rootTitle = item.name' in detail
assert 'onFolderChanged = { folderTitle, root ->' in detail
assert 'updateDriveFolderToolbar(item, folderTitle, root)' in detail
assert 'homeScroll.scrollTo(0, 0)' in detail

# Shared top toolbar: current folder title, single back, secondary search and overflow.
assert 'setToolbar(if (root) item.name else title,' in toolbar
assert 'back = { navigateDriveBack() }' in toolbar
assert 'actionIcon = com.rexmee.app.R.drawable.ms_more_horiz' in toolbar
assert 'com.rexmee.app.R.drawable.ms_search, palette.text' in toolbar
assert 'toolbarActions.addView(searchAction, 0,' in toolbar
assert 'activeQuarkBrowser?.toggleSearch()' in toolbar
assert 'if (!root) {' in toolbar
assert 'if (activeQuarkBrowser?.back() != true) showTab(RexMeeDestinations.DRIVES)' in main

# Folder navigation is backed by the real fid stack, breadcrumbs pop to actual ancestors.
for expected in (
    'private data class Folder(val fid: String, val title: String)',
    'private val stack = mutableListOf(Folder("0", "根目录"))',
    'private val breadcrumb = HorizontalScrollView(activity).apply',
    'breadcrumbItems.addView(part, LinearLayout.LayoutParams(-2, dp(44)))',
    'breadcrumbCard.addView(breadcrumb, LinearLayout.LayoutParams(-1, dp(44)))',
    'breadcrumbCard.visibility = if (root) View.GONE else View.VISIBLE',
    'if (index < stack.lastIndex)',
    'setOnClickListener { navigateTo(index) }',
    'while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)',
    'onFolderChanged(if (root) rootTitle else stack.last().title, root)',
    'private fun resetSearchForFolderChange()',
    'searchCard.visibility = if (root || searchExpanded) View.VISIBLE else View.GONE',
    'fun toggleSearch()',
    'private fun focusSearch()',
    'private fun hideKeyboard()',
):
    assert expected in drive, expected
assert 'view.addView(path.apply' not in drive
assert 'view.addView(filesCard, LinearLayout.LayoutParams(-1, -2))' in drive
assert 'ui.caption("根目录")' not in drive

# Never claim global search: only actual pages already returned by GET are filtered.
assert 'ui.input("搜索已加载文件")' in drive
assert 'val term = searchField.text.toString().trim()' in drive
assert 'entries.filter { term.isEmpty() || it.name.contains(term, ignoreCase = true) }' in drive
assert '.forEach(::addEntry)' in drive
assert 'private fun renderEntries()' in drive
assert 'renderEntries()' in drive.split('if (result.status == QuarkWebReadStatus.VERIFIED_READ)',1)[1]
assert 'if (nextPage > 1 && !hasMore) return' in drive
assert 'QuarkDriveBrowser.listFolder(fid, page, cookie, ua)' in drive
assert 'status.visibility = View.VISIBLE' in drive  # read failures remain visible
assert 'onBusyChanged(true)' in drive and 'onBusyChanged(false)' in drive
assert 'if (entry.isDirectory)' in drive and 'date(entry.updatedAtMillis).orEmpty()' in drive
assert 'items.addView(row, LinearLayout.LayoutParams(-1, -2))' in drive

# Existing cloud-write policies, package identity and Release-only fixed signing untouched.
for source in (main,drive):
    assert 'requestMethod = "POST"' not in source
assert 'versionCode = 120' in build
assert 'versionName = "0.6.83-m6-56-quark-rounded-cards"' in build
assert 'applicationId = "com.rexmee.app"' in build
assert 'beforeVariants(selector().withBuildType("debug"))' in build
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-55-quark-folder-navigation.py' in wf
print("PASS M6-55: root search, folder toolbar/breadcrumbs, flat native file list and honest paged filtering")
