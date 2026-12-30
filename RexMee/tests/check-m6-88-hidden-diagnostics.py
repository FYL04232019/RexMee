#!/usr/bin/env python3
"""M6-88 static gates; Android compile & unit tests remain release CI authority."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
diagnostics = (src / "core/RexMeeDiagnostics.kt").read_text()
application = (src / "RexMeeApplication.kt").read_text()
main = (src / "ui/MainActivity.kt").read_text()
manifest = (root / "app/src/main/AndroidManifest.xml").read_text()
uploader = (src / "core/QuarkScrapeAssetUploader.kt").read_text()
scrape = (src / "core/MediaScrapeExecution.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
assert 'const val LOG_FILES = 5' in diagnostics
assert 'const val MAX_LOG_BYTES = 32L * 1024 * 1024' in diagnostics
assert 'private const val MAX_FILE_BYTES = MAX_LOG_BYTES / LOG_FILES' in diagnostics
assert 'const val MAX_CRASH_BYTES = 1L * 1024 * 1024' in diagnostics
assert 'const val MAX_CRASH_COUNT = 10' in diagnostics
assert 'const val UNLOCK_MILLIS = 24L * 60 * 60 * 1000' in diagnostics
assert 'if (target.length() + line.size > MAX_FILE_BYTES)' in diagnostics
assert 'active = (active + 1) % LOG_FILES' in diagnostics
assert 'FileOutputStream(target, false)' in diagnostics
assert 'if (!f.delete()) return' in diagnostics
assert 'private val secrets = Regex' in diagnostics and 'private val bearer = Regex' in diagnostics
assert 'private val urlSecrets = Regex' in diagnostics
assert 'FileOutputStream(crashes(), false)' in diagnostics
assert 'fun exportTo(out: OutputStream)' in diagnostics and 'fun recent(' in diagnostics
assert 'Thread.setDefaultUncaughtExceptionHandler' in application
assert 'RexMeeDiagnostics.saveCrash(thread, throwable)' in application
assert 'android:name=".RexMeeApplication"' in manifest
assert 'if (RexMeeDiagnostics.unlocked()) entries.add("调试信息")' in main
assert 'versionTapCount >= 5' in main
assert 'RexMeeDiagnostics.unlockForOneDay()' in main
assert 'if (RexMeeDiagnostics.unlocked() && RexMeeDiagnostics.hasUnseenCrash())' in main
assert 'Intent.ACTION_CREATE_DOCUMENT' in main
assert 'RexMeeDiagnostics.exportTo(it)' in main
assert 'if (resultCode == RESULT_OK && uri != null &&' in main
assert 'RexMeeDiagnostics.record("scrape-upload", "intent-persisted"' not in uploader
assert 'RexMeeDiagnostics.record("scrape-upload", "get-pending"' in uploader
assert 'RexMeeDiagnostics.record("scrape", "stopped"' in scrape
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'variant.enable = false' in gradle
assert 'QuarkScrapeAssetUploader.hasPending' not in diagnostics
assert 'remove(PENDING)' not in diagnostics
print("PASS M6-88: bounded hidden diagnostics, crash reporter, SAF export, cloud journaling independence")
