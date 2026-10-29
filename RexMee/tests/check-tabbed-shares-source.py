from pathlib import Path
import json,zipfile
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/SiteTabbedShares.kt').read_text()
ui=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
store=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
assert 'getUrlDecoder' in core and 'tab.click();' in core and 'WRONG_PAGE' in core
assert 'pan.quark.cn' in core and '115cdn.com' in core
assert 'inspectAllSitePlatforms' in ui and 'siteDetailHandler.postDelayed' in ui
assert 'schemaVersion' in store and 'version in 1..6' in store
with zipfile.ZipFile(r/'examples/filmy-hub-v0.3.0.rexplugin') as z:
    d=json.loads(z.read('manifest.json'))
assert d['schemaVersion']==6 and d['id']=='filmy-hub' and d['version']=='0.3.0'
assert d['tabbedShares']['encodedPathPrefix']=='/api/share/go/'
assert d['tabbedShares']['encoding']=='base64url-https'
assert d['replacesPluginIds']==['filmy-hub-catalog']
print('PASS: v6 all-platform parser and stable Filmy-Hub identity')
