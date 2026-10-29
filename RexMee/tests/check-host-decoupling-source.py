#!/usr/bin/env python3
"""M5-04 host decoupling: no Hmxz-specific Kotlin implementation in shipping sources."""
from pathlib import Path
from zipfile import ZipFile
import json
root=Path(__file__).resolve().parents[1]
source=root/'app/src/main/java/com/rexmee/app'
core=(source/'core/SitePlugins.kt').read_text()
store=(source/'storage/SitePluginStore.kt').read_text()
ui=(source/'ui/MainActivity.kt').read_text()
validators=(source/'core/SharePayloadValidator.kt').read_text()
assert not (source/'core/HmxzSource.kt').exists(), 'legacy site-specific code still ships'
assert 'HmxzSource' not in '\n'.join(x.read_text() for x in source.rglob('*.kt'))
assert 'HmxzSiteAdapter' not in core
assert 'val builtins: List<SitePluginSpec> = emptyList()' in core
assert 'return requireNotNull(find(id)).searchUrl(keyword)' in core
assert 'context.assets.open("plugins/hmxz.rexplugin")' in store
assert 'parseManifest(extractManifest(it)).copy(builtin = true)' in store
assert 'val effectiveBuiltins = builtins.map' in store
assert 'overrideSpec(it.id)?.copy(builtin = true)' in store
assert 'sitePluginStore.defaultPluginId()' in ui
assert 'private fun checkedKey(id: String, siteId: String = activeSearchPluginId)' in ui
assert 'siteChecked[checkedKey(threadId)] = checked' in ui
assert 'checkedKey(item.hit.id, item.hit.sourceId)' in ui
assert 'currentThreadId(view.url) == requestedThreadId' in ui
assert 'SharePayloadValidator.quarkShareUrl' in ui
assert 'SharePayloadValidator.quarkAppShareText' in ui
assert 'https://www.hmxz.org' not in ui
assert 'fun resetBuiltinRules(id: String)' in store
assert 'SitePluginLifecycle.requireSameIdentity(base, spec)' in store
assert 'SitePluginLifecycle.requireUpgrade(old, spec, approvedAdditions)' in store
assert 'context.assets.open("plugins/hmxz.rexplugin")' in store
assert 'fun quarkShareUrl(raw: String)' in validators
with ZipFile(root/'app/src/main/assets/plugins/hmxz.rexplugin') as z:
    assert z.namelist() == ['manifest.json']
    m=json.loads(z.read('manifest.json'))
assert m['schemaVersion']==3
assert 'QUICK_REPLY' in m['capabilities']
assert 'replyRules' in m and 'readRules' in m
assert 'versionCode = 43' in (root/'app/build.gradle.kts').read_text()
print('PASS: no site-specific Kotlin host adapter; bundled v3 rules; isolated state and bounded overrides')
