#!/usr/bin/env python3
"""Regression: don't misdiagnose Quark HTTP failures or merge care policy with media reads."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
resolver = (src / "core/QuarkMediaStreamLink.kt").read_text()
browser = (src / "ui/LibraryMediaScanPanel.kt").read_text()
workbench = (src / "ui/OrganizeWorkbenchPanel.kt").read_text()
main = (src / "ui/MainActivity.kt").read_text()
signing = (root / "app/build.gradle.kts").read_text()
tests = (root / "app/src/test/java/com/rexmee/app/core/QuarkMediaStreamLinkTest.kt").read_text()

assert 'versionCode = 172' in signing
assert 'versionName = "0.7.35-m6-103a-metadata-capability-host"' in signing
assert 'applicationId = "com.rexmee.app"' in signing
assert '网盘不允许读取此文件' not in resolver
assert 'httpFailureMessage(status, errorBody)' in resolver
assert 'val errorBody = readErrorCodeBody(conn.errorStream)' in resolver
assert '业务码' in resolver
assert 'HTTP $status' in resolver
assert '网盘返回了非预期的媒体字节范围信息' in resolver
assert 'providerErrorCode' in resolver
assert 'onInspectMedia(item)' in workbench
assert 'onInspectMedia(file)' in workbench
assert 'onMediaInspect = { entry -> chooseCloudMediaInspector(entry) }' in main
assert 'QuarkMediaStreamLink.resolve(entry.fid, cookie, userAgent)' in main
assert 'extensionPackageStore.runStreamCapability(pluginId, facts)' in main
assert 'LibraryCareBlocked' in browser
assert '上架状态待核对' in browser
assert '不影响只读媒体分析' in browser
assert 'LibraryResourcePolicy.inspect(activity.applicationContext, item)' in browser
assert 'httpFailuresExposeSafeStatusWithoutClaimingTheFileIsBlocked' in tests
assert 'providerBusinessCodeIsReportedWithoutDisplayingOpaqueServerText' in tests
print("PASS M6-102C: informative stream diagnostics; no added media or publication blocker")
