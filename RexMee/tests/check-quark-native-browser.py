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
protocol = (root/'app/src/main/java/com/rexmee/app/core/DriveFolderProtocol.kt').read_text()
assert 'url.protocol == "https" && url.host == HOST && url.port == -1' in core
assert 'requestMethod = "GET"' in core and 'instanceFollowRedirects = false' in core
assert 'protocol.requestUrl(folderId, page, pageSize)' in core
assert 'URLEncoder.encode(actual, "UTF-8")' in protocol and 'page in 1..maxPage' in protocol
assert 'optJSONArray(field("rows"))' in protocol and 'item.opt(field("directory"))' in protocol
assert 'maxPage in 1..1000' in protocol and 'MAX_RESPONSE_BYTES' in core
assert 'hasMore' in protocol and 'setRequestProperty("Cookie", domainCookie)' in core
assert 'https://drive-pc.quark.cn/1/clouddrive/file/sort?' not in core
assert 'store.find("quark")' in core and 'store.isEnabled(it.id)' in core
assert 'current() != spec' in core and 'it.folderListing != null' in core
assert 'protocol.parsePage(requireNotNull(reply.body), page, pageSize)' in core
assert 'Thread {' in panel and 'runOnUiThread' in panel
assert 'DriveWebCredentials.capture(' in panel
credentials=(root/'app/src/main/java/com/rexmee/app/ui/DriveWebCredentials.kt').read_text()
assert 'web.cookieOrigin != QuarkWebSessionReader.COOKIE_ORIGIN' in credentials
assert 'CookieManager.getInstance().getCookie(it)' in credentials and 'read(web.cookieOrigin)' in credentials
assert 'fun back(): Boolean' in panel and 'fun loadRoot()' in panel
assert 'private fun enter(' in panel and 'private fun loadNext()' in panel
assert 'fun dispose()' in panel and 'if (disposed || ticket != generation' in panel
assert 'activeQuarkBrowser?.dispose()' in ui
assert not (root / "app/src/main/assets/drive_plugins/quark.rxp").exists()
with ZipFile(root.parent / "plugins/drives/Quark.rxp") as archive:
    manifest = json.loads(archive.read("manifest.json"))
assert manifest["schemaVersion"] == 14 and manifest["version"] == "1.14.0"
assert manifest["capabilities"] == ["WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE", "FILE_RENAME", "FOLDER_TRASH", "FOLDER_MOVE", "FOLDER_RENAME", "FOLDER_CREATE", "SIDECAR_WRITE"]
assert manifest["folderPageSize"] == 50 and manifest["searchPageSize"] == 50
listing = manifest["folderListing"]
assert listing["endpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file/sort"
assert listing["query"] == {"pr":"ucpro","fr":"pc","pdir_fid":"{folder}","_page":"{page}",
    "_size":"{size}","_fetch_total":"1","_fetch_sub_dirs":"0","_sort":"file_name:asc"}
assert listing["fields"] == {"code":"code","data":"data","rows":"list","metadata":"metadata",
    "total":"_total","id":"fid","name":"file_name","directory":"dir","size":"size",
    "updated":"updated_at","parent":"pdir_fid","path":"file_path","fullPath":"full_path"}
assert listing["maxPage"] == 1000 and listing["probePageSize"] == 20
assert listing["fullPathQuery"] == {"_fetch_full_path":"1"}
store = (root / "app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt").read_text()
assert "catalogSha256 == hash" in store and "official-quark:$hash" in store
assert 'DriveFolderProtocol.parse(j.getJSONObject("folderListing"))' in store
assert 'QuarkDriveBrowser.initialize(this)' in (root/'app/src/main/java/com/rexmee/app/RexMeeApplication.kt').read_text()
assert 'QuarkDriveBrowser.probe(domainCookie, desktopUserAgent, expected)' in (root/'app/src/main/java/com/rexmee/app/core/QuarkWebSessionReader.kt').read_text()
assert 'QuarkDriveBrowser.folderPath(spec, folderId, cookie, agent, current, open)' in (root/'app/src/main/java/com/rexmee/app/core/QuarkCloudSearch.kt').read_text()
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
assert 'drive = drive)' in ui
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
        if source.name == "DriveUploadProtocol.kt":
            assert endpoint in {"upload/pre", "update/hash", "upload/auth", "upload/finish"}, endpoint
            continue
        assert endpoint in {"sort", "search", "move", "delete", "rename"}, (source, endpoint)
with ZipFile(root.parent / "plugins/metadata/MediaOrganizer.rxp") as organizer:
    assert json.loads(organizer.read("rules/publication.json"))["work"]["identity"] == ["tmdbId", "review"]
print("PASS no drive file content or stream acquisition")
