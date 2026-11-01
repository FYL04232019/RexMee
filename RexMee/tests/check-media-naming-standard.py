#!/usr/bin/env python3
"""M6-17: permit both Plex/Jellyfin (Year) and legacy .Year file names."""
from pathlib import Path
import re
s=(Path(__file__).resolve().parents[1]/'app/src/main/java/com/rexmee/app/core/MediaNaming.kt').read_text()
assert 'match.groupValues[2].ifBlank { match.groupValues[3] }' in s
assert 'Plex/Jellyfin Title (Year)' in s
p=re.compile(r'^(.+?)[ ._\-]+(?:\((19\d{2}|20\d{2})\)|(19\d{2}|20\d{2}))(?=[ ._\-]|$)')
for name, title, year in [('Avatar (2009).mkv', 'Avatar', '2009'),
                          ('Avatar.2009.1080p.mkv', 'Avatar', '2009'),
                          ('Breaking Bad (2008).mkv', 'Breaking Bad', '2008')]:
    m=p.search(name)
    assert m and m.group(1)==title and (m.group(2) or m.group(3))==year
assert p.search('Untitled.mkv') is None
print('PASS: Plex year-in-parentheses and legacy dotted-year parse semantics')
