#!/usr/bin/env python3
"""M6-54: centered, silent, lifecycle-bound native loading instead of status copy."""
from pathlib import Path
from retired_source import historical
root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
read = lambda file: (ui / file).read_text(encoding="utf-8")
main = read("MainActivity.kt")
common = read("RexMeeUi.kt")
scanner = read("LibraryMediaScanPanel.kt")
workbench = read("OrganizeWorkbenchPanel.kt")
drive = read("QuarkNativeBrowserPanel.kt")
discover = read("DiscoveryPanel.kt")
transfer = read("QuarkTransferDialog.kt")
maintenance = read("MediaMaintenancePanel.kt")
match = historical("ui/LibraryMovieMatchPanel.kt")
publish = historical("ui/LibraryPublishPanel.kt")
audit = historical("ui/MediaInventoryAuditPanel.kt")
wf = (root.parent / ".github/workflows/build.yml").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
# One shared content-area centered spinner; no timer or normal loading text.
assert 'internal fun centeredLoadingLayer(' in common
assert 'FrameLayout.LayoutParams(size, size, Gravity.CENTER)' in common
assert 'contentDescription = "加载中"' in common
assert 'colors.panel(context, Diffusion.Panel.LOADING, 0f)' in common
assert 'isClickable = true' in common
assert 'private lateinit var loadingOverlay: FrameLayout' in main
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in main
assert 'searchBackdropLayer.addView(loadingOverlay, FrameLayout.LayoutParams(-1, -1))' in main
assert 'home.addView(contentHost, LinearLayout.LayoutParams(-1, 0, 1f))' in main
assert 'private fun loadingSink(): (Boolean) -> Unit' in main
assert 'busyOwners.clear()' in main
assert 'pullRefreshHint' not in main and 'showPullRefreshHint' not in main
assert 'if (!refreshCurrentScreen()) Toast.makeText(this,' in main
assert 'refreshCurrentScreen(): Boolean' in main
# Scan never renders paths/progress/empty prompts. Actual task drives overlay.
assert 'onBusyChanged = readBusySink()' in workbench
assert 'private val readOwners = mutableSetOf<Any>()' in workbench
assert 'onBusyChanged(readOwners.isNotEmpty())' in workbench
assert 'onBusyChanged(true)' in scanner and 'onBusyChanged(false)' in scanner
assert 'status.visibility = View.GONE' in scanner
assert 'browserEmpty.visibility = View.GONE' in scanner
assert 'status.text = presentation.reason ?: if (folderRead) current.message else if (complete) "" else {' in scanner
assert '"正在扫描 Media（只读）…"' not in scanner
assert '"暂无可显示的资源。点击右上角刷新读取。"' not in scanner
# Drive, Discover and transfer preview share the silent lifecycle grammar.
for source in (drive, discover, match):
    assert 'onBusyChanged(true)' in source, source[:40]
    assert 'onBusyChanged(false)' in source, source[:40]
assert 'onBusyChanged(busy)' in maintenance
assert 'setWriteBusy(true)' in maintenance and 'setWriteBusy(false)' in maintenance
assert 'onBusyChanged = loadingSink()' in main
assert 'onBusyChanged = { active ->' in publish
assert 'status.visibility = View.GONE' in drive
assert 'status.visibility = View.VISIBLE' in drive  # failed cloud GET still visible
assert 'onBusyChanged(false)' in drive.split('private fun loadNext()', 1)[1]
assert 'status.visibility = View.GONE' in discover
assert 'status.visibility = View.VISIBLE' in discover  # TMDB/auth errors stay visible
assert 'status.text = ""' in discover
assert 'showShareBusy(true)' in transfer and 'showShareBusy(false)' in transfer
assert 'shareSpinner = inlineLoadingSpinner(activity, colors)' in transfer
assert 'body.addView(spinner, LinearLayout.LayoutParams(px(28), px(28))' in transfer
assert 'pickerLoading.visibility = View.VISIBLE' in transfer
assert 'pickerLoading.visibility = View.GONE' in transfer
assert 'status.visibility = View.VISIBLE' in transfer  # share reading errors retained
assert '"正在读取分享文件…"' not in transfer
assert 'onBusyChanged(true)' in audit and 'onBusyChanged(false)' in audit
assert 'status.text = if (r.complete) "" else "审计扫描未完成"' in audit
# Explicit write/approval flows are unchanged and not reclassified as ordinary loading.
assert 'it.executeBatch(ctx,approved,{ batchCancel || disposed },' in workbench
assert 'val task = showBatchProgress("整理中",' in workbench
assert 'QuarkMediaMaintainer.hasPending(' not in workbench
assert 'onBusyChanged = readBusySink()' in workbench
assert 'if (hasPending()) {' not in workbench
for source in (main, scanner, workbench, drive, discover, maintenance, match):
    assert 'requestMethod = "POST"' not in source
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-54-centered-loading.py' in wf
print("PASS M6-54: silent centered native loaders, exact lifecycle, preserved failures and guards")
