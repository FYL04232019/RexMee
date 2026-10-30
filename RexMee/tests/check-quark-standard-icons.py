#!/usr/bin/env python3
"""M6-13A: validate bundled licensed standard Lucide file type vectors."""
from pathlib import Path
import xml.etree.ElementTree as ET
root = Path(__file__).resolve().parents[1]
ui = (root/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
names = ("file_play", "file_image", "file_archive", "file_code", "file_music",
         "file_text", "file_spreadsheet", "file", "package", "app_window")
for name in names:
    f = root/'app/src/main/res/drawable'/('lucide_'+name+'.xml')
    data = f.read_text()
    tree = ET.fromstring(data)
    assert tree.tag == 'vector'
    assert len(tree) >= 1 and '24dp' in data and 'strokeWidth="2"' in data
    assert 'com.rexmee.app.R.drawable.lucide_'+name in ui
license_text = (root/'licenses/LUCIDE-LICENSE.txt').read_text()
assert 'ISC License' in license_text
assert 'QuarkFileGlyph(activity, true, colors.accent)' in ui
assert 'val icon: View = if (entry.isDirectory)' in ui
assert 'ImageView(activity).apply' in ui
assert 'QuarkFileTypeIcons.resourceFor(entry.name)' in ui
assert 'setColorFilter(colors.secondaryText)' in ui
assert '"mkv", "mp4"' in ui and '"jpg", "jpeg"' in ui
assert '"zip", "rar"' in ui and '"apk", "aab"' in ui and '"exe", "msi"' in ui
assert '"mp3", "flac"' in ui and '"txt", "md", "pdf"' in ui
assert 'android.R.drawable.ic_menu_save' not in ui
print("PASS M6-13A standard icons and file extension mapping")
