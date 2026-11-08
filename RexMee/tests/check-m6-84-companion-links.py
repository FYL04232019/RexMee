#!/usr/bin/env python3
"""M6-84: companion relationships are preview-only and preserve all prior write gates."""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
core = (src / "core/MediaCompanionInspector.kt").read_text()
ui = (src / "ui/OrganizeWorkbenchPanel.kt").read_text()
auto = (src / "core/MediaAutoOrganize.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for needle in (
    "MediaCompanionKind", "MediaCompanionState", "MediaCompanionLink",
    "SUBTITLE", "AUDIO", "ARTWORK", "SCREENSHOT", "METADATA",
    "EXTRA", "FOLDER", "DISC", "MATCHED", "AMBIGUOUS", "UNASSIGNED",
    "fun inspect(media: ScannedArea, file: ScannedCloudItem)",
    "fun summarize(media: ScannedArea, maxExamples: Int = 50)",
    'media.name == "Media" && media.complete',
    "media.entries.count { it == file } != 1",
    "val possible = links.filter",
    "val variants = videos.filter", "isExtraVideo(file)",
    "multiVersionGroups", "blockers.joinToString",
    "val safeForSingleVideoWrite: Boolean get() = reason == null",
):
    assert needle in core, needle
for forbidden in ('requestMethod = "POST"', 'requestMethod = "DELETE"',
                  "/file/move", "/file/rename", "/file/delete",
                  "CookieManager", "SharedPreferences"):
    assert forbidden not in core, forbidden
assert "MediaCompanionInspector.inspect(media, file)" in auto
assert "if (!companions.safeForSingleVideoWrite)" in auto
assert 'option("核对伴随文件（只读）")' in ui
assert "showCompanionAssociations(file)" in ui
assert "MediaCompanionInspector.summarize(area, 35)" in ui
assert re.search(r'versionCode\s*=\s*147\b', build)
assert 'versionName = "0.7.10-m6-84-companion-links"' in build
assert 'applicationId = "com.rexmee.app"' in build
assert "beforeVariants(selector().withBuildType(\"debug\"))" in build
assert "python3 tests/check-m6-84-companion-links.py" in workflow
assert (root / "app/src/test/java/com/rexmee/app/core/MediaCompanionInspectorTest.kt").is_file()
print("PASS M6-84: read-only association, safety gates and version contract")
