#!/usr/bin/env python3
"""M6-81: Media-only reviewed empty-folder cleanup and four-item About drawer."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
core=(root/"app/src/main/java/com/rexmee/app/core/QuarkMediaEmptyFolderCleaner.kt").read_text()
scanner=(root/"app/src/main/java/com/rexmee/app/core/QuarkDualLibraryScanner.kt").read_text()
browser=(root/"app/src/main/java/com/rexmee/app/core/QuarkDriveBrowser.kt").read_text()
ui=(root/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
main=(root/"app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
rules=(root/"app/src/main/java/com/rexmee/app/core/MediaDirectoryRules.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
workflow=(root.parent/".github/workflows/build.yml").read_text()
spec=(root.parent/"docs/architecture/LIBRARY_MEDIA_LIFECYCLE.md").read_text()

# Permanent exclusions only. No preserved legacy/country/music classifications.
assert '"/Media", MediaDirectoryRules.MOVIES, MediaDirectoryRules.SHOWS' in core
assert 'it.path !in protectedPaths && it.fid !in nonEmpty' in core
assert 'MediaDirectoryRules.MOVIES = ' not in core
for unwanted in ("Animations", "Cartoons", "Music", "Videos", "CN", "US", "UK"):
    assert ('"' + unwanted + '"') not in core,unwanted

# Files of every type make every ancestor nonempty, including hidden files.
assert 'for (file in area.entries.filter { !it.folder })' in core
assert 'nonEmpty.add(parent)' in core
assert 'parent = byId[parent]?.parentFid' in core
assert 'area.complete' in core
assert 'val folders = area.entries.filter {' in core
assert 'compareByDescending<ScannedCloudItem>' in core
assert 'need(steps <= 32' in core
assert 'item.name != "." && item.name != ".."' in core
assert 'QuarkDualLibraryScanner.scanSelected(' in core
assert 'ScanScope.MEDIA, cookie, agent' in core
assert 'fresh.entries == review.media.entries' in core
assert 'this.review(fresh).candidates.filter' in core
assert 'if (readAll(folder.fid, cookie, agent).isNotEmpty())' in core

# Single-folder recycle POST; durable ticket is stored first, never silently retried.
assert '/1/clouddrive/file/delete?pr=ucpro&fr=pc&uc_param_str=' in core
assert 'requestMethod = "POST"' in core
assert '.put("action_type", 2)' in core
assert '.put("filelist", JSONArray().put(fid))' in core
assert '.put("exclude_fids", JSONArray())' in core
assert 'prefs(ctx).edit().putString(PENDING, record).commit()' in core
assert core.count('sendOnce(folder.fid, cookie, agent)') == 1
assert 'checkAncestry(fresh, folder, cookie, agent)' in core
assert 'instanceFollowRedirects = false' in core
assert 'fun recover(ctx: Context, cookie: String?, agent: String?)' in core
assert 'readAll(parent, cookie, agent).none { it.fid == fid }' in core
assert 'if (!removed) throw Blocked(' in core
assert 'QuarkMoveGate.active' in core
assert 'otherPending(ctx)' in core
assert 'QuarkWebReadStatus.VERIFIED_READ' in core
assert 'response.total == null || rows.size == response.total' in core
assert 'QuarkDriveBrowser.listFolder(' in core
assert 'fun scanSelected(scope: ScanScope' in scanner
assert 'validFolderId(fid: String)' in browser
assert 'const val MOVIES = "/Media/Movies"' in rules
assert 'const val SHOWS = "/Media/TV Shows"' in rules

# Entry inside Media's actual overflow; two-step explicit review/approval.
assert 'if (activeArea == "Media") {' in ui
assert 'option("清理空目录") { previewEmptyFolders() }' in ui
assert 'private fun previewEmptyFolders()' in ui
assert 'private fun showEmptyFolderReview(review: EmptyFolderReview)' in ui
assert 'CheckBox(activity).apply' in ui
assert 'isChecked = true' in ui
assert 'setOnCheckedChangeListener' in ui
assert 'confirmEmptyFolderCleanup(review, approved)' in ui
assert 'setPositiveButton("确认清理")' in ui
assert 'QuarkMediaEmptyFolderCleaner.clean(' in ui
assert 'QuarkMediaEmptyFolderCleaner.recover(' in ui
assert 'QuarkMediaEmptyFolderCleaner.hasPending(' in ui
assert 'batchCancel || disposed' in ui
assert 'invalidateAfterCloudAction()' in ui
assert 'requestMethod = "POST"' not in ui
assert '/file/delete' not in ui

# Stable drawer entries and genuine installed metadata in About.
drawer = main.split('private fun openDrawer() {', 1)[1].split('private fun closeDrawer()', 1)[0]
entries = ['entry("插件管理")', 'entry("设置")', 'entry("关于")']
assert all(e in drawer for e in entries),drawer
assert [drawer.index(e) for e in entries] == sorted(drawer.index(e) for e in entries)
assert 'entry("关于 RexMee")' not in main
about = main.split('private fun showAbout()', 1)[1].split('private fun showPreviousCrash()', 1)[0]
assert 'setTitle("关于")' in about
assert 'packageManager.getPackageInfo(packageName, 0)' in about
assert 'R.drawable.ic_rexmee_adaptive_art' in about
assert "version.substringBefore('-')" in about
assert '版本详情' in about and 'visibility = View.GONE' in about
assert '完整版本：$version ($code)' in about and '更新渠道：GitHub' in about
assert 'ui.action("检查更新")' in about
assert 'github.com/FYL04232019/RexMee/releases' in about
assert 'RexMeeDialogs.showBottomReview(this, dialog, heading, detailsScroll, footer)' in about
assert 'versionLine.setOnClickListener' in about and 'versionTapCount >= 5' in about
assert 'Resources × Media' not in about

# Release only, same app ID / signing identity; scope documented.
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-81-empty-folder-cleanup.py' in workflow
assert 'M6-81' in spec and '空文件夹' in spec
print('PASS M6-81: full Media scan + reviewed recycle cleanup + drawer + About')
