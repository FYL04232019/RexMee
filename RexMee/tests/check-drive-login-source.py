#!/usr/bin/env python3
"""M6-01 source and package guard; not a substitute for a real Android build."""
from pathlib import Path
import re, zipfile, json
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
store=(root/'app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt').read_text()
core=(root/'app/src/main/java/com/rexmee/app/core/DrivePlugins.kt').read_text()
zip_path=root/'app/src/main/assets/drive_plugins/quark.rxp'
with zipfile.ZipFile(zip_path) as z:
    assert z.namelist()==['manifest.json']
    j=json.loads(z.read('manifest.json'))
    assert j=={'schemaVersion':1,'kind':'drive','id':'quark','name':'夸克网盘','version':'1.0.0','baseUrl':'https://pan.quark.cn/','capabilities':['WEB_LOGIN']}
assert 'WEB_LOGIN' in core and 'enum class DriveSessionStage' in core
for required in ('drivePluginStore = DrivePluginStore(this)', 'private fun showDriveHome()',
'private fun showNativeAccountDialog(name: String, drive: Boolean)',
'private fun handleDrivePluginImport(data: Intent?)',
'private fun showDriveDetail(item: DriveHomeItem)',
'showNativeAccountDialog(item.name, true)',
'showDriveDetail(item: DriveHomeItem)'):
    assert required in ui, required
for removed in ('"手机、PC、电视均保持登录"', '"检测到顶号 / 登录冲突 → 暂停"',
'"手动重新评估"', 'DriveSessionStage.PAUSED', 'DriveSessionStage.DEVICES_CONFIRMED',
'登录冲突暂停', '顶号风险'):
    assert removed not in ui + store + core, removed
for required in ('require(zip.nextEntry == null)', 'first.name == "manifest.json"',
'"WEB_LOGIN"', '"kind") == "drive"', 'previous.sameIdentity(spec)',
'DriveLoginGuard.legacyStage(prefs.getString('):
    assert required in store, required
assert '"PAUSED" -> DriveSessionStage.NOT_STARTED' not in core  # fall-through is deliberate
assert '"DEVICES_CONFIRMED" -> DriveSessionStage.WEB_REPORTED' in core
assert not re.search(r'getCookie\s*\(|removeAllCookies\s*\(|removeSessionCookies\s*\(',store+core)
assert 'versionCode = 43' in (root/'app/build.gradle.kts').read_text()
assert 'openDriveLogin(' not in ui
assert 'applicationId = "com.rexmee.app"' in (root/'app/build.gradle.kts').read_text()
print('PASS M6-01 drive login source and ZIP safety')
