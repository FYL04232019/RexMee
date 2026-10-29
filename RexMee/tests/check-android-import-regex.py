#!/usr/bin/env python3
"""Android ICU regex compatibility for site rule imports."""
from pathlib import Path
import zipfile, json
r = Path(__file__).resolve().parents[1]
s = (r/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
assert 'threadPathTemplate.split("{id}")' in s
assert 'parts.size == 2' in s
assert 'threadPathTemplate.matches(Regex(' not in s
assert 'parts[0].matches(Regex(' in s and 'parts[1].matches(Regex(' in s
for p in [r/'app/src/main/assets/plugins/hmxz.rexplugin', r/'examples/hmxz-v2.rexplugin']:
    with zipfile.ZipFile(p) as z:
        assert z.namelist() == ['manifest.json']
        m = json.loads(z.read('manifest.json'))
        assert m['id'] == 'hmxz' and m['version'] == ('1.2.0' if p.name == 'hmxz.rexplugin' else '1.1.1')
        assert m['readRules']['threadPathTemplate'] == '/thread-{id}.htm'
print('PASS: no Android ICU escaped-curly-placeholder regexp; both .rexplugin manifests valid')
