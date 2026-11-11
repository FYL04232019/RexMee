#!/usr/bin/env python3
"""M6-102B: plugin execution is host-invoked from an existing resource context."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = r / "app/src/main/java/com/rexmee/app/ui"
main = (ui / "MainActivity.kt").read_text()
panel = (ui / "ExtensionPluginManagementPanel.kt").read_text()
workbench = (ui / "OrganizeWorkbenchPanel.kt").read_text()
browser = (ui / "QuarkNativeBrowserPanel.kt").read_text()
store = (r / "app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle

# Plugin UI is lifecycle/permissions management, never the source selector.
assert 'pickStream:' not in panel
assert 'pickStream = ' not in main
assert 'requestMediaStreamInspect(' not in main
assert 'extensionStreamPickerRequestCode' not in main
assert 'handleSelectedMediaStream(' not in main
assert 'hasStream = manifest.capabilities.any' in panel
assert 'showMediaTool(ui, manifest.id, manifest.name, hasParse, hasSuggest)' in panel

# Host passes the currently selected file, rather than opening a second picker.
assert 'onInspectMedia: (ScannedCloudItem) -> Unit' in workbench
assert workbench.count('onInspectMedia(item)') == 1
assert 'option("分析媒体参数") { onInspectMedia(file) }' in workbench
assert 'onInspectMedia = { file ->' in main
assert 'chooseCloudMediaInspector(QuarkDriveEntry(' in main
assert 'file.fid, file.name, false, file.size, null' in main
assert 'onMediaInspect = { entry -> chooseCloudMediaInspector(entry) }' in main

# This is an additive, explicitly requested read-only command. The legacy
# business operation plans still own every move/rename/upload.
assert 'MediaAutoOrganize' in workbench
assert 'onCloudMutation = { invalidateAfterCloudAction() }' in workbench
assert 'runCloudMediaInspector(entry, installed.manifest.id)' in main
assert 'QuarkMediaStreamLink.resolve(entry.fid, cookie, userAgent)' in main
assert 'extensionPackageStore.runStreamCapability(pluginId, facts)' in main
assert 'publisherSignatureVerified' in store
assert 'onMediaInspect(entry)' in browser
print("PASS M6-102B: source already selected by host; contextual plugin, no extra picker or write gate")
