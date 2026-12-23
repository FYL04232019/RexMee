#!/usr/bin/env python3
"""Official Google Material Symbols Outlined resources are bundled; no redraws."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
names=("search","explore","language","cloud","folder","auto_awesome","menu","close","arrow_back",
       "arrow_forward","refresh","open_in_new","add","chevron_right","more_horiz",
       "video_file","image","folder_zip","graphic_eq","description","apk_document",
       "terminal","table_chart","code","draft")
for name in names:
    file=root/'app/src/main/res/drawable'/('ms_'+name+'.xml')
    xml=file.read_text()
    tree=ET.fromstring(xml)
    assert tree.tag == 'vector', name
    assert 'viewportWidth' in xml and '24dp' in xml, name
    assert '<group' in xml and 'pathData' in xml, name
    assert 'Official Google Material Symbols Outlined' in xml, name
ui=(root/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
assert 'R.drawable.ms_folder' in ui
assert 'R.drawable.ms_apk_document' in ui and 'R.drawable.ms_apk_install' not in ui
assert '"apk", "aab", "apks", "xapk"' in ui
for name in ('video_file','image','folder_zip','graphic_eq','description',
             'apk_document','terminal','table_chart','code','draft'):
    assert 'R.drawable.ms_'+name in ui
assert 'QuarkFileGlyph' not in ui and 'lucide_' not in ui
assert 'QuarkFileTypeIcons.resourceFor(entry.name)' in ui
assert 'ui.objectIcon(if (entry.isDirectory)' in ui
assert 'row.addView(icon, ui.objectIconParams())' in ui
shared=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text().split('internal class ObjectCardIcon',1)[1]
assert 'materialSymbolView(context, resource' in shared
assert 'symbol.setColorFilter(pairing.symbol)' in shared and 'ObjectIconPool.pair' in shared
assert '"mkv", "mp4"' in ui and '"jpg", "jpeg"' in ui
assert '"zip", "rar"' in ui and '"apk", "aab"' in ui
license_text=(root/'licenses/MATERIAL-SYMBOLS-APACHE-2.0.txt').read_text()
assert 'Apache License' in license_text and 'Version 2.0' in license_text
print('PASS official Material Symbols Outlined: 24 packaged resources and license')
