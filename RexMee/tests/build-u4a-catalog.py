#!/usr/bin/env python3
"""Create/verify the U4a APK-pinned official catalog from actual distribution .rxp bytes.

No publisher private key is available or needed here. The catalog is included in
the RexMee APK and authenticated by the original APK signature. Remote packages
must match its SHA-256 before the existing installer can even preview them.
"""
import argparse
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
PLUGIN_ROOT = ROOT / "plugins"
REPO_INDEX = PLUGIN_ROOT / "catalog-v1.json"
APP_INDEX = ROOT / "RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json"
TEST_INDEX = ROOT / "RexMee/app/src/test/resources/plugin_catalog/catalog-v1.json"
CATEGORIES = ("sites", "drives", "metadata", "samples")
SITE_CAPABILITIES = {
    "OPEN": "site.page.open",
    "SEARCH_NAVIGATION": "site.search.navigate",
    "SEARCH_RESULTS": "site.search.results",
    "THREAD_INSPECT": "site.thread.inspect",
    "SHARE_EXTRACT": "site.share.extract",
    "QUICK_REPLY": "site.thread.reply",
}


def build() -> bytes:
    entries = []
    seen_ids, seen_paths = set(), set()
    archives = sorted(PLUGIN_ROOT.glob("*/*.rxp"))
    assert 1 <= len(archives) <= 64
    for archive in archives:
        category = archive.parent.name
        assert category in CATEGORIES and re.fullmatch(r"[A-Z][A-Za-z0-9]*[.]rxp", archive.name)
        assert archive.is_file() and archive.stat().st_size <= 16 * 1024 * 1024
        relative = archive.relative_to(ROOT).as_posix()
        assert relative not in seen_paths
        seen_paths.add(relative)
        payload = archive.read_bytes()
        with ZipFile(archive) as zip_file:
            assert not zip_file.testzip(), relative
            manifest = json.loads(zip_file.read("manifest.json"))
        extension = manifest.get("packageType") == "rexmee.extension"
        drive = manifest.get("kind") == "drive"
        family = "extension" if extension else "drive" if drive else "site"
        assert (category == "sites" and family == "site" or
                category == "drives" and family == "drive" or
                category in ("metadata", "samples") and family == "extension"), relative
        plugin_id = manifest["id"]
        key = (family, plugin_id)
        assert key not in seen_ids
        seen_ids.add(key)
        version = manifest["version"]
        assert re.fullmatch(r"[0-9]{1,4}(?:[.][0-9]{1,4}){2}", version)
        assert 1 <= len(manifest["name"]) <= 80
        if extension:
            assert manifest["formatVersion"] == 1
            fingerprint = manifest["publisherKeyId"].lower()
            assert re.fullmatch(r"[0-9a-f]{64}", fingerprint)
            host_api = manifest.get("hostApi", {"min": 1, "max": 1})
            capabilities = [{"id": item["id"], "apiVersion": item["version"]}
                            for item in manifest["capabilities"]]
            declared_permissions = manifest["permissions"]
        elif drive:
            assert plugin_id == "quark" and manifest["schemaVersion"] in (4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)
            drive_capabilities = {
                "WEB_LOGIN": "drive.website.login", "FOLDER_LIST": "drive.folder.list",
                "CLOUD_SEARCH": "drive.file.search", "SHARE_TRANSFER": "drive.share.transfer",
            }
            if manifest["schemaVersion"] >= 5:
                drive_capabilities["FILE_MOVE"] = "drive.file.move"
            if manifest["schemaVersion"] >= 6:
                drive_capabilities["FILE_RENAME"] = "drive.file.rename"
            if manifest["schemaVersion"] >= 7:
                drive_capabilities["FOLDER_TRASH"] = "drive.folder.trash"
            if manifest["schemaVersion"] >= 8:
                drive_capabilities["FOLDER_MOVE"] = "drive.folder.move"
                drive_capabilities["FOLDER_RENAME"] = "drive.folder.rename"
                drive_capabilities["FOLDER_CREATE"] = "drive.folder.create"
                drive_capabilities["SIDECAR_WRITE"] = "drive.sidecar.write"
            assert manifest["capabilities"] == list(drive_capabilities)
            assert all(type(manifest[k]) is int and 1 <= manifest[k] <= 50
                       for k in ("folderPageSize", "searchPageSize"))
            if manifest["schemaVersion"] >= 9:
                listing = manifest["folderListing"]
                assert listing["version"] == 1 and listing["endpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file/sort"
                assert set(listing["query"].values()) >= {"{folder}", "{page}", "{size}"}
                assert listing["maxPage"] in range(1, 1001)
                assert 1 <= listing["probePageSize"] <= manifest["folderPageSize"]
            if manifest["schemaVersion"] >= 10:
                search = manifest["cloudSearch"]
                assert search["version"] == 1
                assert search["endpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file/search"
                assert search["infoEndpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file"
                assert set(search["query"].values()) >= {"{query}", "{page}", "{size}"}
                assert set(search["infoQuery"].values()) >= {"{folder}"}
                assert 1 <= search["maxPage"] <= listing["maxPage"]
                assert 1 <= search["maxQuery"] <= 120 and 1 <= search["maxPathDepth"] <= 32
            if manifest["schemaVersion"] >= 11:
                transfer = manifest["shareTransfer"]
                assert transfer["version"] == 1
                assert transfer["endpoints"] == {k:"https://drive-pc.quark.cn/1/clouddrive/"+v for k,v in {
                    "token":"share/sharepage/token","detail":"share/sharepage/detail","save":"share/sharepage/save","task":"task"}.items()}
                assert 1 <= transfer["pageSize"] <= 50 and 1 <= transfer["maxPage"] <= 1000 and 1 <= transfer["maxBatch"] <= 200
                assert transfer["saveAll"] is False and transfer["scene"] == "link"
            if manifest["schemaVersion"] >= 12:
                mutations = manifest["mutations"]
                assert mutations["version"] == 1
                assert mutations["endpoints"] == {k:"https://drive-pc.quark.cn/1/clouddrive/file"+v for k,v in {
                    "create":"","move":"/move","rename":"/rename","trash":"/delete","replaceRename":"/rename"}.items()}
                assert mutations["moveAction"] == 1 and mutations["trashAction"] == 2
                assert mutations["createPath"] == "" and mutations["createLock"] is False
            if manifest["schemaVersion"] >= 13:
                upload = manifest["upload"]
                assert upload["version"] == 1 and upload["query"] == "pr=ucpro&fr=pc"
                assert upload["steps"] == ["prepare", "probe", "parts", "assemble", "confirm"]
                assert upload["skipIf"] == {"parts": "instant", "assemble": "instant"}
                assert {k: v["endpoint"] for k, v in upload["requests"].items()} == {
                    k: "https://drive-pc.quark.cn/1/clouddrive/file/" + path for k, path in {
                        "prepare": "upload/pre", "probe": "update/hash",
                        "sign": "upload/auth", "confirm": "upload/finish"}.items()}
                assert upload["storage"]["signed"] == ["callback", "date", "agent"]
            if manifest["schemaVersion"] >= 14:
                web = manifest["webSession"]
                assert web["version"] == 1 and web["loginUrl"] == manifest["baseUrl"] == "https://pan.quark.cn/"
                assert web["cookieOrigin"] == "https://drive-pc.quark.cn/"
                assert web["loginHttp"] == [401,403] and web["probeFolder"] == "0" and web["probePage"] == 1
                assert web["shareLink"] == dict(prefix="/s/",passcodeKey="pwd",minLength=4,maxLength=8)
                assert set(web["polling"]) == {"transfer","move","moveProbe","cleanup","replacement"}
            fingerprint = None
            host_api = {"min": 1, "max": 1}
            capabilities = [{"id": capability, "apiVersion": 1} for capability in
                            drive_capabilities.values()]
            declared_permissions = {}
        else:
            assert manifest["schemaVersion"] in range(1, 8)
            fingerprint = None
            host_api = {"min": 1, "max": 1}
            capabilities = [{"id": SITE_CAPABILITIES[c], "apiVersion": 1}
                            for c in manifest["capabilities"]]
            declared_permissions = {}
        assert isinstance(host_api["min"], int) and isinstance(host_api["max"], int)
        assert host_api["min"] <= 1 <= host_api["max"]
        assert capabilities and len(capabilities) <= 24
        entries.append({
            "id": plugin_id,
            "name": manifest["name"],
            "version": version,
            "family": family,
            "category": category,
            "path": relative,
            "sha256": hashlib.sha256(payload).hexdigest(),
            "size": len(payload),
            "publisherFingerprint": fingerprint,
            "hostApi": host_api,
            "capabilities": sorted(capabilities, key=lambda c: (c["id"], c["apiVersion"])),
            "declaredPermissions": declared_permissions,
        })
    return (json.dumps({
        "schemaVersion": 1,
        "origin": "FYL04232019/RexMee",
        "entries": entries,
    }, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n").encode()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    result = build()
    if args.verify:
        assert REPO_INDEX.read_bytes() == result, "Repo catalog must match exact plugin bytes"
        assert APP_INDEX.read_bytes() == result, "APK-pinned catalog must equal repo snapshot"
        assert TEST_INDEX.read_bytes() == result, "JVM fixture must equal app/repo catalog"
        print("PASS U4a: pinned plugin archives, hash, identity and app/repo catalog parity")
    else:
        print("U4A_CATALOG_BEGIN")
        print(result.decode(), end="")
        print("U4A_CATALOG_END")


if __name__ == "__main__":
    main()
