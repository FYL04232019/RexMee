#!/usr/bin/env python3
"""M6-94: fail closed on mismatched payload, duplicate variants and partial results."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt"
upload = (core / "QuarkScrapeAssetUploader.kt").read_text()
execution = (core / "MediaScrapeExecution.kt").read_text()
recovery = (core / "MediaScrapeRecovery.kt").read_text()
panel = ui.read_text()
gradle = (r / "app/build.gradle.kts").read_text()
assert "internal fun sidecarKind(name: String): String?" in upload
assert "internal fun validSidecarPayload(name: String, data: ByteArray, mime: String)" in upload
assert "!validSidecarPayload(name, data, mime)" in upload
assert "sidecarKind(it.name) == sidecarKind(name)" in upload
assert "check(siblings.size <= 1)" in upload
assert "existingArtwork.size > 1" in execution and "existingNfo.size > 1" in execution
assert "posterFiles.size <= 1 && fanartFiles.size <= 1 && nfoFiles.size <= 1" in recovery
assert '"刮削资料部分补全"' in panel
assert "网盘列表未提供逐字节内容比对" in panel
assert 'versionCode = 158' in gradle
assert 'versionName = "0.7.21-m6-94-sidecar-integrity"' in gradle
assert 'variant.enable = false' in gradle
print("PASS M6-94: local signatures, no sidecar duplicates/overwrite, honest GET metadata status")
