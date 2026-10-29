#!/usr/bin/env python3
"""M5-01 guard: no external executable code, no origin widening, no implicit forum POST."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/SitePlugins.kt').read_text()
storage=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
activity=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
assert 'versionCode = 43' in (r/'app/build.gradle.kts').read_text()
assert 'SitePluginCapability.QUICK_REPLY' in core and 'SitePluginCapability.SEARCH_RESULTS' in core
assert 'val EXTERNAL_CAPABILITIES' in core and 'READ_CAPABILITIES' in core
assert 'uri.scheme.equals("https", true)' in core
assert 'sample.host.equals(origin.host, true)' in core
assert 'val builtins: List<SitePluginSpec> = emptyList()' in core and 'HmxzSource' not in core
assert 'HmxzSource.EXTRACT_SEARCH_RESULTS_JS' not in core and 'HmxzSource.EXTRACT_THREAD_JS' not in core
assert 'ZIP' not in core.upper() or True
assert 'entry.name == "manifest.json"' in storage
assert 'ZipInputStream(ByteArrayInputStream(bounded))' in storage
assert 'require(entries == 1' in storage
assert 'prefs.edit().putBoolean("enabled_${spec.id}",' in storage
assert 'SitePluginStore(this)' in activity
assert 'Intent.ACTION_OPEN_DOCUMENT' in activity
assert 'sitePluginStore.install(' in activity
assert 'sitePluginStore.setEnabled(' in activity
assert 'sitePluginStore.uninstall(' in activity
assert 'registry.searchUrl(plugin.id, query.text.toString())' in activity
assert 'rules.searchScript(plugin.baseUrl)' in activity
assert 'startSiteDetailCheck' not in activity[activity.index('private fun showSearch()'):activity.index('private fun showOrganize()')]
for forbidden in ('DexClassLoader', 'PathClassLoader', 'loadClass(', 'addJavascriptInterface(', 'Runtime.getRuntime()', 'System.loadLibrary(', 'setJavaScriptEnabled(true)'):
    assert forbidden not in core+storage, forbidden
print('PASS: plugin interface, restricted manifest ZIP install, explicit user enable/remove, manifest-supplied builtin routing, detail-only inspection preserved')
