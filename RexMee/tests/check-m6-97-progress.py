#!/usr/bin/env python3
"""M6-97: real auto-organize stages, no premature global completion or new cloud veto."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
scrape = historical("core/MediaScrapeExecution.kt")
gradle = (r / "app/build.gradle.kts").read_text()
workflow = (r.parent / ".github/workflows/build.yml").read_text()
execution_ui = ui.split("private fun startAutoMovies(", 1)[1].split("private fun showResourceInfo(", 1)[0]
object_ui = ui.split("private fun ExecutionProgress.updateObjectProgress(", 1)[1].split("private fun hideBatchProgress()", 1)[0]
surface = (core.parent / "ui/ExecutionProgress.kt").read_text()
assert 'fun stage(message: String) = update(ExecutionStage(message, state.position))' in surface
assert 'bar.isIndeterminate = value == null' in surface
assert "{ message -> activity.runOnUiThread { task.stage(message) } })" in execution_ui
assert "{ _ -> }, token)" not in execution_ui
assert '正片已核验，继续处理配套及刮削资料' in object_ui
assert 'setProgress(1000' not in ui + surface
assert 'OrganizeResultSheet.show(activity, outcome, preview.items.size)' in execution_ui
assert 'outcome.uncertain || outcome.stopped' in (core.parent / "ui/OrganizeResultSheet.kt").read_text()
assert 'percent == 100' in (core.parent / "ui/AppUpdates.kt").read_text()
session = (core / "extensions/WorkSession.kt").read_text()
batch = (core / "extensions/WorkBatchTransfer.kt").read_text()
assert 'progress(MediaAutoObjectProgress(' in session
assert 'Kind.SUPPLY -> "supply"' in session
assert 'if (verified) counts[index]++' in session
assert 'if (result.issue != null || result.uncertain)' in batch
assert 'completed++' in batch and 'fun run(' not in auto
for stage in ("读取 TMDB 作品资料：", "核验云端目录：",
              "核验 \" + base + \" 图片：", "同名洗版 \" + base + \"：",
              "下载 \" + target + \"：", "补全 \" + target + \"：",
              "图片已核验：", "核验 movie.nfo：", "生成 movie.nfo：",
              "movie.nfo 已核验：", "刮削流程核验结束："):
    assert stage in scrape, stage
assert "QuarkSidecarReplacement.replace(" in scrape
assert "QuarkScrapeAssetUploader.upload(" in scrape
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-97-progress.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS M6-97: full progress stages, final-only 100%, unchanged cloud write path")
