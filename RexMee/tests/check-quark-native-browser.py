#!/usr/bin/env python3
"""M6-13A native Quark browsing: fixed-origin paginated GET and no file changes."""
from pathlib import Path
from zipfile import ZipFile
import json
root = Path(__file__).resolve().parents[1]
core = (root/'app/src/main/java/com/rexmee/app/core/QuarkDriveBrowser.kt').read_text()
panel = (root/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
ui = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()
assert 'https://drive-pc.quark.cn/1/clouddrive/file/sort?' in core
assert 'url.protocol == "https" && url.host == HOST && url.port == -1' in core
assert 'requestMethod = "GET"' in core and 'instanceFollowRedirects = false' in core
assert 'pdir_fid=$fid' in core and '_page=$page' in core
assert 'URLEncoder.encode(folderId, "UTF-8")' in core and 'page in 1..MAX_PAGE' in core
assert 'optJSONArray("list")' in core and 'opt("dir")' in core
assert 'PAGE_SIZE = 50' in core and 'MAX_PAGE = 1000' in core
assert 'MAX_RESPONSE_BYTES' in core and 'hasMore' in core
assert 'setRequestProperty("Cookie", domainCookie)' in core
assert 'Thread {' in panel and 'runOnUiThread' in panel
assert 'CookieManager.getInstance().getCookie(' in panel
assert 'QuarkWebSessionReader.COOKIE_ORIGIN' in panel
assert 'fun back(): Boolean' in panel and 'fun loadRoot()' in panel
assert 'private fun enter(' in panel and 'private fun loadNext()' in panel
assert 'fun dispose()' in panel and 'if (disposed || ticket != generation' in panel
assert 'activeQuarkBrowser?.dispose()' in ui
assert not (root / "app/src/main/assets/drive_plugins/quark.rxp").exists()
with ZipFile(root.parent / "plugins/drives/Quark.rxp") as archive:
    manifest = json.loads(archive.read("manifest.json"))
assert manifest["schemaVersion"] == 8 and manifest["version"] == "1.8.0"
assert manifest["capabilities"] == ["WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE", "FILE_RENAME", "FOLDER_TRASH", "FOLDER_MOVE", "FOLDER_RENAME", "FOLDER_CREATE", "SIDECAR_WRITE"]
assert manifest["folderPageSize"] == 50 and manifest["searchPageSize"] == 50
store = (root / "app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt").read_text()
assert "catalogSha256 == hash" in store and "official-quark:$hash" in store
assert "VerifiedOnlineCatalogInstaller(online).downloadAndPreview(item)" in ui
assert "manager.previewOfficialDrive(input, item.sha256)" in ui
assert "readFolder = ::readQuarkPluginFolder" in ui
folder_adapter = ui.split("private fun readQuarkPluginFolder(", 1)[1].split("private fun showDriveActions(", 1)[0]
assert "HostPermission.DRIVE_FOLDER_READ" in folder_adapter
assert 'providerKey = "drives:quark"' in folder_adapter
assert folder_adapter.index("capabilityDispatcher.beginTyped(") < folder_adapter.index("QuarkDriveBrowser.listFolder(")
assert folder_adapter.index("QuarkDriveBrowser.listFolder(") < folder_adapter.index("capabilityDispatcher.completeTyped(")
assert "QuarkDriveBrowser.listFolder(" not in panel
assert 'QuarkNativeBrowserPanel(' in ui and 'nativeBrowser.loadRoot()' in ui
assert 'activeQuarkBrowser?.back()' in ui
assert 'quarkDesktopOnly = quarkDesktopOnly' in ui
assert 'python3 tests/check-quark-native-browser.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow
for blocked in ['requestMethod = "POST"', 'requestMethod = "DELETE"', '/file/delete',
                '/file/rename', '/share/sharepage/save', 'document.cookie',
                'removeAllCookies', 'removeSessionCookies']:
    assert blocked not in core and blocked not in panel
print("PASS M6-13A read-only native file browsing and navigation")

# The production host must have no file fetch or byte-probe surface, even behind a flag.
import re
production = root / "app/src/main/java"
for source in production.rglob("*.kt"):
    code = source.read_text()
    for retired in ("QuarkNfoReader", "SourceNfo", "sourceNfo", "NFO_READ", "drive.nfo.read",
                    "download_url", "file/download", "file/v2/download", "file/play",
                    'setRequestProperty("Range"', "MediaExtractor(", ".setDataSource("):
        assert retired not in code, (source, retired)
    for endpoint in re.findall(r"/clouddrive/file/([a-zA-Z0-9_/-]+)", code):
        assert endpoint in {"sort", "search", "move", "delete", "rename"}, (source, endpoint)
with ZipFile(root.parent / "plugins/metadata/MediaOrganizer.rxp") as organizer:
    assert json.loads(organizer.read("rules/publication.json"))["work"]["identity"] == ["tmdbId", "review"]
print("PASS no drive file content or stream acquisition")
