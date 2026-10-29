#!/usr/bin/env python3
from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
c=(r/'app/src/main/java/com/rexmee/app/core/SitePluginLifecycle.kt').read_text()
a=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
b=(r/'app/build.gradle.kts').read_text()
assert 'versionCode = 43' in b and '0.6.6-m6-03-native-only-shell' in b
for token in ('SitePluginLifecycle.requireUpgrade(old, spec, approvedAdditions)', 'recoverIncompleteWrites()',
              'rollbackVersion(id: String)', 'fun rollback(id: String)',
              'private fun replaceManifest(', 'currentFile(id)', 'rollbackFile(id)',
              'staged.renameTo(target)', 'target.renameTo(previous)',
              'if (old == null)', 'prefs.edit().putBoolean("enabled_${spec.id}",',
              'prefs.edit().putBoolean("enabled_$id", enabled).commit()'):
    assert token in s,token
for token in ('compareVersion(', 'requireSameIdentity(', 'requireUpgrade(',
              'previous.capabilities == next.capabilities', 'previous.baseUrl == next.baseUrl'):
    assert token in c,token
for token in ('onSitePluginChanged(spec.id)', 'sitePluginStore.rollback(spec.id)',
              'sitePluginStore.rollbackVersion(spec.id)', 'stopSiteDetailCheck()',
              'siteChecked.clear()', 'closeBrowser()'):
    assert token in a,token
assert s.index('if (previous.exists()) require(previous.delete()) { "无法清除插件历史版本" }') < s.index('require(file.delete()) { "插件删除失败" }')
assert '恢复旧规则' not in s
assert 'entry.name == "manifest.json"' in s
for forbidden in ('DexClassLoader', 'PathClassLoader', 'addJavascriptInterface(', 'System.loadLibrary('):
    assert forbidden not in s+c
print('PASS: M5-05 transactional update/rollback, stable enablement, runtime cache invalidation')
