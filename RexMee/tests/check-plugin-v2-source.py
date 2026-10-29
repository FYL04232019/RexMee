#!/usr/bin/env python3
"""External v2 site manifests are data-only and Hmxz parsing is an updateable bundle."""
from pathlib import Path
import zipfile,json
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
old=(r/'app/src/main/java/com/rexmee/app/core/SharePayloadValidator.kt').read_text()
store=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
activity=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
for path in (r/'app/src/main/assets/plugins/hmxz.rexplugin',r/'examples/hmxz-v2.rexplugin'):
    with zipfile.ZipFile(path) as z:
        assert z.namelist()==['manifest.json']
        manifest=json.loads(z.read('manifest.json'))
        assert manifest['schemaVersion']==(3 if path.name == 'hmxz.rexplugin' else 2) and manifest['id']=='hmxz'
        assert manifest['baseUrl']=='https://www.hmxz.org'
        rules=manifest['readRules']
        assert rules['firstPostSelector']=='.message[isfirst="1"]'
        assert rules['rowSelector']=='li.thread[data-tid]'
        assert rules['authorSelector'].startswith('.thread-author')
        assert rules['threadPathTemplate']=='/thread-{id}.htm'
        assert rules['commandSelector'].find('blockquote')>=0
assert 'EXTRACT_THREAD_JS' not in old and 'EXTRACT_SEARCH_RESULTS_JS' not in old
assert 'fun searchScript(base: String)' in core and 'fun threadScript(base: String)' in core
for forbidden in ('fetch(', 'XMLHttpRequest', 'requestSubmit(', 'document.cookie', 'addJavascriptInterface('):
    assert forbidden not in core
assert 'SiteReadRules(' in store and 'version in 1..6' in store
assert 'context.assets.open("plugins/hmxz.rexplugin")' in store
assert 'SitePluginLifecycle.requireUpgrade(old, spec, approvedAdditions)' in store
assert 'sitePluginStore.readRules(id)' in activity
assert 'rules.searchScript(plugin.baseUrl)' in activity
assert 'rules.threadScript(plugin.baseUrl)' in activity
assert 'rules.validatedThreadUrl(plugin.baseUrl, id, url)' in activity
assert 'scanner.loadUrl(target)' in activity
assert 'if (plugin.id == HmxzSiteAdapter.spec.id)' not in activity[activity.index('private fun showSearch()'):activity.index('private fun showOrganize()')]
assert 'hxmzSearch' not in activity
assert 'versionCode = 43' in (r/'app/build.gradle.kts').read_text()
print('PASS: M5-02 external v2 declarative read rules, independently importable Hmxz bundle, no embedded DOM parsing, bounded thread-only inspection')
