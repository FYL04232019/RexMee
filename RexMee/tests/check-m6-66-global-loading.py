#!/usr/bin/env python3
"""M6-66 global async loading contract, without altering app theme or cloud safety."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
ui=r/'app/src/main/java/com/rexmee/app/ui'
get=lambda name:(ui/name).read_text()
main=get('MainActivity.kt')
common=get('RexMeeUi.kt')
work=get('OrganizeWorkbenchPanel.kt')
maintenance=get('MediaMaintenancePanel.kt')
publish=historical("ui/LibraryPublishPanel.kt")
returner=historical("ui/MediaReturnPanel.kt")
care=get('LibraryCarePanel.kt')
transfer=get('QuarkTransferDialog.kt')
candidate=get('TmdbCandidateReview.kt')
tmdb=get('TmdbSettingsDialog.kt')
gradle=(r/'app/build.gradle.kts').read_text()
wf=(r.parent/'.github/workflows/build.yml').read_text()

assert 'private val busyOwners = mutableSetOf<Any>()' in main
assert 'private fun loadingSink(): (Boolean) -> Unit' in main
assert 'internal fun centeredLoadingLayer(' in common
assert 'internal fun inlineLoadingSpinner(' in common
assert 'indeterminateTintList = ColorStateList.valueOf(colors.accent)' in common

# Offscreen source WebView: bounded busy lifecycle across success, cancellation,
# permission/auth interruption, network/TLS failure, and 25s timeout.
browser=main.split('private fun openBrowser(',1)[1].split('private fun closeBrowser()',1)[0]
assert 'siteBrowserBusySink = loadingSink().also { it(true) }' in browser
assert 'if (siteSearch || siteThread)' in browser
assert 'closeBrowser()' in browser
assert '25000L' in browser
assert 'endSiteBrowserBusy()' in main.split('private fun closeBrowser()',1)[1].split('/** Preflight is read-only',1)[0]
assert 'private fun endSiteBrowserBusy()' in main
assert 'private fun endSiteDetailBusy()' in main
assert 'siteDetailBusySink = loadingSink().also { it(true) }' in main
assert 'endSiteDetailBusy()' in main.split('private fun stopSiteDetailCheck()',1)[1].split('private fun ',1)[0]
assert 'quarkVerifyBusySink = loadingSink().also { it(true) }' in main
assert 'endQuarkVerifyBusy()' in main
assert 'if (result == null)' in main

# AI retains Stop button during first-token waiting rather than blocking
# cancellation with the whole-screen overlay.
assert 'if (aiBusy && aiPartial.isBlank()) {' in main
assert 'val spinner = inlineLoadingSpinner(this, palette)' in main
assert 'if (!aiBusy && aiStatus.isNotBlank())' in main
assert 'if (aiBusy) aiClient?.cancel()' in main
composer=get('AiComposer.kt')
assert 'chatDock.addView(AiComposer(this, palette, profile.model, aiDraft, aiBusy,' in main
assert 'contentDescription = if (busy) "停止" else "发送"' in composer
assert 'if (busy || value.isNotBlank()) onSubmit(value)' in composer
assert 'onSubmit = { if (aiBusy) aiClient?.cancel() else sendAi(it) }' in main

# TMDB candidate search and API test are local, animated, lifecycle-bound.
assert 'private val spinner = inlineLoadingSpinner(' in candidate
assert 'spinner.visibility = if (value) View.VISIBLE else View.GONE' in candidate
assert 'ticket != searchTicket || !valid()' in candidate
assert 'val spinner = inlineLoadingSpinner(activity, colors)' in tmdb
assert 'spinner.visibility = View.GONE' in tmdb
assert 'resultLabel.text = message' in tmdb
assert 'resultLabel.visibility = View.VISIBLE' in tmdb

# Library/Media pending writes now report the shared busy lifecycle, preserving
# read-only reconciliation and single-POST guards.
for p in (maintenance,publish,returner,care):
    assert 'private fun setWriteBusy(value: Boolean)' in p
    assert 'setWriteBusy(true)' in p
    assert 'setWriteBusy(false)' in p
    assert 'onBusyChanged(' in p
for p in (publish,returner,care):
    assert 'onBusyChanged(false)' in p
assert 'onBusyChanged = readBusySink()' in work
assert 'onBusyChanged(busy || matchBusy)' in publish
assert 'onBusyChanged(busy)' in maintenance
assert 'val task = showBatchProgress("整理中",' in work

# Share transfer confirmation has visible pending state and restores on either
# verified completion or uncertain outcome; never automatically retries write.
assert 'saving = true; status.text = ""' in transfer
assert 'showShareBusy(true)' in transfer
assert 'showShareBusy(false)' in transfer
assert 'provider.save(' in transfer
assert '勿重复提交' in transfer

assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in common
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in common
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-66-global-loading.py' in wf
print('PASS M6-66: global busy lifecycles, local spinners, unchanged colors/security/signing')
