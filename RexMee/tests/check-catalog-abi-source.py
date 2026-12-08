#!/usr/bin/env python3
"""M5-07 source guards. The remote site is intentionally not considered verified."""
from pathlib import Path
import zipfile, json
r=Path(__file__).resolve().parents[1]
source=(r/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
spec=(r/'app/src/main/java/com/rexmee/app/core/SitePlugins.kt').read_text()
form=(r/'app/src/main/java/com/rexmee/app/core/SiteSearchFormRules.kt').read_text()
store=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
ui=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
life=(r/'app/src/main/java/com/rexmee/app/core/SitePluginLifecycle.kt').read_text()
assert 'version in 1..7' in store and 'searchFormRules' in store
assert 'searchFormRules' in spec and 'searchUrlTemplate == null' in spec
assert 'searchFormRules == next.searchFormRules' in life
assert 'fromPath' in source and 'parsed.origin !==' in source
assert 'row.matches' in source and 'id !== fromPath' in source
assert 'location.pathname !==' in form and 'buttons[0].click()' in form
assert 'buttonText' in form and 'FORM_NOT_FOUND' in form
assert 'form.searchScript(spec.baseUrl, siteQuery, threadReadRules)' in ui and 'requireItems = true' in ui
assert 'sitePluginRuntime.isCurrent(searchTicket)' in ui
with zipfile.ZipFile(r/'examples/filmy-hub-catalog-v4.rexplugin') as z:
 assert z.namelist()==['manifest.json']
 d=json.loads(z.read('manifest.json'))
 assert d['schemaVersion']==4 and d['id']=='filmy-hub-catalog'
 assert d['searchUrlTemplate'] is None and d['readRules']['threadPathTemplate']=='/detail/{id}'
 assert d['searchFormRules']['pagePath']=='/search'
 assert 'QUICK_REPLY' not in d['capabilities']
with zipfile.ZipFile(r/'app/src/main/assets/plugins/hmxz.rexplugin') as z:
 b=json.loads(z.read('manifest.json'))
 assert b['schemaVersion']==3 and b['version']=='1.2.0'
assert 'applicationId = "com.rexmee.app"' in (r/'app/build.gradle.kts').read_text()
assert 'versionCode = 43' in (r/'app/build.gradle.kts').read_text()
print('PASS: v4 schema/form-source, strict site identity, catalog candidate and legacy HMXZ pinned')
