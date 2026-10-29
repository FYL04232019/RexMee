#!/usr/bin/env python3
"""M5-07 canonical identity, opt-in privilege upgrade and legacy duplicate guards."""
from pathlib import Path
import zipfile,json
r=Path(__file__).resolve().parents[1]
st=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
ui=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
life=(r/'app/src/main/java/com/rexmee/app/core/SitePluginLifecycle.kt').read_text()
spec=(r/'app/src/main/java/com/rexmee/app/core/SitePlugins.kt').read_text()
assert 'version in 1..6' in st and 'replacesPluginIds' in st
assert 'readBounded(stream, 128 * 1024)' in st
assert 'preview(stream: InputStream)' in st
assert 'approvedAdditions' in st and 'approvedReplacements' in st
assert 'replacedIds == approvedReplacements' in st
assert 'legacy.baseUrl == spec.baseUrl' in st
assert 'compareVersion(spec.version, legacy.version) > 0' in st
assert st.index('replaceManifest(spec.id, manifest)') < st.index('legacyInstalled.forEach { legacy -> uninstall(legacy.id) }')
assert 'newCapabilities' in st and 'replacesInstalledIds' in st
assert 'preview.needsConfirmation' in ui
assert 'setNegativeButton("取消"' in ui and 'setPositiveButton("确认升级")' in ui
assert 'preview.packageBytes' in ui and 'ByteArrayInputStream' in ui
assert 'approvedAdditions' in life and '新增能力必须先经用户明确授权' in life
assert 'next.capabilities.containsAll(previous.capabilities)' in life
assert 'requireSameOrigin(now, spec)' in st
assert 'replacesPluginIds: Set<String> = emptySet()' in spec
plugin = r/'examples/filmy-hub-v0.2.1.rexplugin'
with zipfile.ZipFile(plugin) as z:
    assert z.namelist() == ['manifest.json']
    data = json.loads(z.read('manifest.json'))
    assert data['schemaVersion'] == 5 and data['id'] == 'filmy-hub'
    assert data['version'] == '0.2.1' and data['replacesPluginIds'] == ['filmy-hub-catalog']
    assert data['baseUrl'] == 'https://filmy-hub.com'
assert 'versionCode = 43'  in (r/'app/build.gradle.kts').read_text()
print('PASS: M5-07 stable identity, permission opt-in, bounded manifest preview, same-origin legacy cleanup')
