#!/usr/bin/env python3
"""M6-94 cloud metadata protections remain, but unauthorized business blockers were rolled back."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
core=r/"app/src/main/java/com/rexmee/app/core"
ui=r/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt"
up=(core/"QuarkScrapeAssetUploader.kt").read_text()
ex=historical("core/MediaScrapeExecution.kt")
rec=(core/"MediaScrapeRecovery.kt").read_text()
panel=ui.read_text()
gradle=(r/"app/build.gradle.kts").read_text()
assert "validSidecarPayload(" not in up
assert "existingArtwork.size > 1" not in ex and "existingNfo.size > 1" not in ex
assert "posterFiles.size <= 1" not in rec
assert 'it.name.equals(name, ignoreCase = true)' in up
assert 'if (hasPending(ctx) || QuarkMediaMaintainer.hasPending(ctx) ||' not in up
assert '(!staged && QuarkSidecarReplacement.hasPending(ctx)))' not in up
assert 'QuarkSidecarReplacement.matchesStagedIntent(' in up
assert 'if (fresh.rootFid != area.rootFid || fresh.listedFolder(folder.path) != folder ||' in up
assert '"补全完成 · 部分待补全"' in panel
assert "MediaResultFormatter.compact(" in panel
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'variant.enable = false' in gradle
print("PASS: M6-94 metadata protections preserved, unapproved business gates rolled back")
