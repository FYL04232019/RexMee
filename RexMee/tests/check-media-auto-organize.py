#!/usr/bin/env python3
"""M6-34: bounded user-approved movie-only automation over the guarded writer."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = (r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
wb = (r/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
writer = (r/"app/src/main/java/com/rexmee/app/core/QuarkMediaMaintainer.kt").read_text()
wf = (r.parent/".github/workflows/build.yml").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
for token in [
    'val items: List<MediaAutoItem>',
    'val skipped: List<String>',
    'MediaAutoOutcome(',
]:
    assert token in core, token
for token in [
    'option("批量整理") { previewAutoMovies() }',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'private fun startAutoMovies(preview: MediaAutoPreview, approved: List<WorkApproval>)',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步")',
    'mediaOrganizer.previewOrganize(',
    'it.executeBatch(ctx,approved,',
    'if (!guardIdle() || atHome || activeArea != "Media") return',
    'batchBusy || scanner.isRunning()',
    'batchCancel = true',
    'invalidateAfterCloudAction()',
    'execution?.close()',
]:
    assert token in wb, token
execution = wb.split('private fun startAutoMovies(',1)[1].split('private fun showResourceInfo(',1)[0]
assert 'MediaAutoOrganize.run(' not in execution
assert 'require(approved.map { it.item } == preview.items)' in execution
assert 'it.reviewBatch(items)' in wb
session = (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
batch = (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkBatchTransfer.kt").read_text()
assert 'WorkBatchTransfer.execute(batch,' in session
assert 'WorkTransfer.execute(plan.copy(before=expected)' in batch
assert 'check(drive.read() == expected)' in (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkTransfer.kt").read_text()
assert 'if (!companions.safeForSingleVideoWrite)' not in core
assert 'MediaCompanionInspector.inspect(media, file)' not in core
assert 'requestMethod = "POST"' not in core
assert '/file/move' not in core and '/file/rename' not in core
assert 'fun run(' not in core and 'fun executeStep(' not in writer
assert 'naming.metadataId == item.tmdbId' in session
assert 'item.source == video' in session
assert 'it.id == item.tmdbId' in session
assert 'if (result.issue != null || result.uncertain)' in batch
assert 'expected.path(id) == plan.finalPath' in batch
assert 'if (hasPending(ctx) || otherPending(ctx))' not in writer
assert 'fun reconcile(' not in writer
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-auto-organize.py' in wf
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'private const val MAX_MOVIES' not in core
print("PASS M6-34: reviewed movie-only batch preview, explicit approval, per-step GET verification, no direct writes")

# 0.7.132: The actual single/selected tree/whole Media route must require
# signature-selected rules; flow recognition has its own signed operation.
root = r / "app/src/main/java/com/rexmee/app"
provider = (root/"core/plugins/MediaOrganizerProvider.kt").read_text()
recipe = (root/"core/extensions/OrganizePreviewRules.kt").read_text()
assert "requests.review(" in recipe
recipe += (root/"core/extensions/WorkRecognition.kt").read_text()
store = (root/"storage/ExtensionPackageStore.kt").read_text()
preview_ui = wb.split("private fun previewAutoMovies(",1)[1].split("private fun showAutoPosterConfirmation(",1)[0]
assert 'if (organizing) {' in preview_ui and 'mediaOrganizer.previewOrganize(ctx, ::scan, selectedTargets, token,' in preview_ui
assert 'result.organizePreviewHash != null' in preview_ui and 'requireNotNull(workDirection)' in preview_ui
assert 'fun sourceIdentity(' not in session
assert 'previewLegacy(' not in core + wb
assert 'mediaOrganizer.previewTransferRecognition(::scan,file,' in preview_ui
assert 'result.transferRecognitionHash != null' in preview_ui
assert 'candidatePolicy = review.candidatePolicy' in wb and 'manualPolicy = review.manualPolicy' in wb
preview_provider = provider.split('fun previewOrganize(',1)[1].split('fun requirePreviewCurrent(',1)[0]
assert preview_provider.index('store.organizePreviewRules(hash)') < preview_provider.index('val area = scan()')
assert 'drive.folder.list' in preview_provider and 'DRIVE_FOLDER_READ' in preview_provider
assert 'drive.file.move' not in preview_provider and 'DRIVE_FILE_MOVE' not in preview_provider
assert 'store.organizePreviewRules(hash)' in provider and 'pkg.packageSha256 == hash' in store
assert 'separate = true' in store and 'OrganizePreviewRules.OPERATION' in store
for token in ['selectedVideoFiles(media,selectedResources,::video)', 'requests.identity(media,file,ownership,identity(media,file)',
              'ranking.merge(byId,page)', 'ranking.ordered(byId.values,evidence)',
              'organizePreviewHash=packageHash', 'val extensions = r.strings("extensions")']:
    assert token in recipe,token
assert '!ownership.directory.filenameEpisode(file.name)' in recipe
assert 'previewRules.eligible(video)' in session
assert 'legacyPolicy' not in recipe and 'previewLegacy(' not in recipe and 'requestMethod = "POST"' not in recipe
assert 'mediaOrganizer.requirePreviewCurrent(requireNotNull(preview.organizePreviewHash))' in execution
print("PASS 0.7.132: signed organizer preview, scoped read-only scan, no legacy fallback, hash-bound confirmation")

# 0.7.133: read-only unknown-ID flow recognition, including direct re-review callback.
transfer = (root/"core/extensions/TransferMovieRecognitionRules.kt").read_text()
assert "requests.review(" in transfer
transfer += (root/"core/extensions/WorkRecognition.kt").read_text()
transfer_provider = provider.split('fun previewTransferRecognition(',1)[1].split('fun requireTransferRecognitionCurrent(',1)[0]
assert transfer_provider.index('store.transferRecognitionRules(hash)') < transfer_provider.index('val area = scan()')
assert 'DRIVE_FOLDER_READ' in transfer_provider and 'DRIVE_FILE_MOVE' not in transfer_provider
assert 'store.transferRecognitionRules(hash)' in provider and 'TransferMovieRecognitionRules.OPERATION' in store
assert 'previewMovies(listOf(review.source), publishing = true)' in wb
assert 'legacyPolicy' not in preview_ui and 'legacyPolicy' not in transfer
assert 'preview.transferRecognitionHash?.let(mediaOrganizer::requireTransferRecognitionCurrent)' in wb
assert 'recognitionHash?.let(mediaOrganizer::requireTransferRecognitionCurrent)' in wb
for token in ('ranking::fromPlugin', 'ranking.merge(byId,page)', 'ranking.ordered(byId.values,evidence)',
              'transferRecognitionHash=packageHash','MovieManualSearchPolicy(min,max)'):
    assert token in transfer,token
assert 'requestMethod = "POST"' not in transfer and '/file/move' not in transfer
print("PASS 0.7.133: signed transfer recognition, verified scope, no legacy fallback, pinned manual search")

# 0.7.150: signed folder discovery precedes listing, while actual parent scope remains immutable.
folder_provider = provider.split('fun folderPublicationCandidates(',1)[1].split('fun previewTransferRecognition(',1)[0]
folder_rule = (root/"core/extensions/FolderPublicationRules.kt").read_text()
folder_scope = (root/"core/extensions/FolderPublicationScope.kt").read_text()
assert folder_provider.index('store.folderPublicationRules(rules.packageHash)') < folder_provider.index('QuarkDualLibraryScanner.scanPaths(')
assert 'FolderPublicationRules.OPERATION' in store and 'MediaOrganizerRules.OFFICIAL_PUBLISHER' in store
assert 'discovery.discover(folder,recipe' in folder_provider and 'expectedDirectories=mapOf(folder.path to folder.fid)' in folder_provider
assert 'recognition.hasVideos(direct)' in folder_rule and 'fresh(true)' in folder_rule
assert 'recognition.folderCandidates(expanded, parent, filenameAnalysis)' in folder_rule
assert 'it.parentFid == folder.fid' in folder_scope
assert 'folderScope.folder.fid == parent.id' in session and 'folderScope.verify(area)' in session
assert 'folderPublication = scope' in wb and 'reviewFolder(scope.representative,WorkTransfer.Action.PUBLISH)' in wb
assert all(token not in folder_rule for token in ['moveAndWait','download','readBytes','requestMethod'])
print("PASS 0.7.150: signed directory discovery separated from actual-parent review and execution")
