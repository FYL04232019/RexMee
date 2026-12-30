#!/usr/bin/env python3
"""M6-87 regression: scrape journal, GET-only recovery and visible UI errors."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
app=r/"app/src/main/java/com/rexmee/app"
upload=(app/"core/QuarkScrapeAssetUploader.kt").read_text()
upload += (app/"core/DriveUploadHost.kt").read_text()
ui=(app/"ui/OrganizeWorkbenchPanel.kt").read_text()
execution=historical("core/MediaScrapeExecution.kt")
assert 'record.put("stage", "finish_accepted")' in upload
assert 'record.put("pre_fid", fileId)' in upload
assert 'record.put("fid", fileId)' not in upload
assert 'record.put("fid", finalId)' in upload
assert '"GET 发现同名文件，但大小与上传记录不一致"' in upload
assert 'folder.path + "/" + name' in upload
assert 'fun reconcile(' not in upload and 'verify(ctx, record, cookie, agent)' in upload
assert 'if (hasPending(ctx) || QuarkMediaMaintainer.hasPending(ctx) ||' not in upload
assert '(!staged && QuarkSidecarReplacement.hasPending(ctx)))' not in upload
assert 'QuarkSidecarReplacement.matchesStagedIntent(' in upload
assert 'staged && Regex(' in upload
assert '"M6-87 scrape review render failed"' in ui
assert '"M6-87 confirmed review action failed"' in ui
assert 'if (!result.verified) {\n                    dialog.setPositiveButton("再次只读核实") { _, _ -> recoverScrapeUpload() }' not in ui
assert 'if (!result.verified) return fail("图片 " + target' in execution
assert 'if (!result.verified) return fail("movie.nfo' in execution
gradle=(r/"app/build.gradle.kts").read_text()
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
print("PASS M6-87: no automatic re-POST, stage-aware GET diagnosis and UI guards")
