#!/usr/bin/env python3
"""Live signed name policy and confirmation boundaries."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/LibraryResourcePolicy.kt').read_text()
panel=(r/'app/src/main/java/com/rexmee/app/ui/LibraryCarePanel.kt').read_text()
pub=(r/'app/src/main/java/com/rexmee/app/core/QuarkLibraryPublisher.kt').read_text()
pubui=(r/'app/src/main/java/com/rexmee/app/ui/LibraryPublishPanel.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
spec=(r.parent/'docs/architecture/LIBRARY_MEDIA_LIFECYCLE.md').read_text()
rules=(r/'app/src/main/java/com/rexmee/app/core/extensions/MediaOrganizerRules.kt').read_text()
store=(r/'app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt').read_text()
assert 'getSharedPreferences' not in core and 'getSharedPreferences' not in panel
assert 'verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID' in store
assert 'pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER' in store
for token in ['fun effective(', 'prefix.key.ordinal >= result.state.ordinal', 'fun markedName(',
              'guardPath(draft.source.path)', 'guardPath(draft.target.path)', 'if (arrived(rows))',
              'rows.none { it.name.equals(name, true) }', 'if (arrived(observed))']:
    assert token in rules, token
assert rules.index('if (!confirmed) return MarkResult(summary)') < rules.index('QuarkMovieOrganizer.renameOne(')
assert rules.count('QuarkMovieOrganizer.renameOne(') == 1
assert 'control("确认")' in panel and 'control("取消")' in panel
assert panel.count("organizer.mark(") == 1 and "确认改名" not in panel
assert panel.index("confirm.setOnClickListener") < panel.index("if (next == own)") < panel.index("organizer.mark(")
assert 'requestMethod' not in panel and 'requestMethod' not in rules
assert 'LibraryResourcePolicy.canPublish(' in pubui
assert 'checkPublication()' in pub and 'putString(PENDING' not in pub
assert 'check-library-policy.py' in workflow
