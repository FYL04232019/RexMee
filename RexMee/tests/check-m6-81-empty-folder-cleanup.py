#!/usr/bin/env python3
"""M6-81: Signed two-area cleanup and four-item About drawer."""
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
ruleset=(root/"app/src/main/java/com/rexmee/app/core/extensions/MediaCleanupRules.kt").read_text()
provider=(root/"app/src/main/java/com/rexmee/app/core/plugins/MediaCleanupProvider.kt").read_text()
assert 'RexMeeDialogs.Action("清理", "本库无视频目录移入回收站") { cleanArea(area) }' in ui
assert '清理空目录' not in ui and 'showEmptyFolderReview' not in ui
assert 'batchCancel || disposed' in ui and 'provider.clean(area' in ui
assert 'requestMethod = "POST"' not in ui and '/file/delete' not in ui
assert 'HostPermission.DRIVE_FOLDER_TRASH' in provider and 'store.cleanupRules' in provider
assert 'QuarkMoveGate.active' in provider and 'tickets.all(dispatcher::isCurrent)' in provider
assert 'LibraryCareState.NORMAL' in provider
assert 'node in nodes.asReversed()' in ruleset and 'it !== base' in ruleset
assert 'it.parent === base || it.parent?.safe == false' in ruleset
assert 'MediaDirectoryRules.video' in ruleset and 'copy.snapshot() != target.snapshot()' in ruleset
assert 'drive.trash(target.row)' in ruleset and 'drive.absent(target.row)' in ruleset
assert 'row.parentFid == fid' in scanner and 'response.reliableForCleanup' in scanner
assert 'need(url.protocol == "https" && url.host == HOST' in core
assert 'put("action_type", 2)' in core and 'JSONArray().put(fid)' in core
assert 'instanceFollowRedirects = false' in core and 'setFixedLengthStreamingMode' in core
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
assert "appUpdates.checkForRelease(manual = true)" in about
assert "Intent.ACTION_VIEW" not in about and "startActivity(" not in about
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
print('PASS M6-81: two-area signed recycle cleanup + drawer + About')
