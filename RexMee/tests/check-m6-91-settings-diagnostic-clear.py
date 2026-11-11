#!/usr/bin/env python3
"""M6-91: sidebar-only duplicates, independently clearable hidden diagnostics."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
src=p/"app/src/main/java/com/rexmee/app"
main=(src/"ui/MainActivity.kt").read_text()
diag=(src/"core/RexMeeDiagnostics.kt").read_text()
gradle=(p/"app/build.gradle.kts").read_text()
assert 'entry("全部功能") { showAllFeatures() }' in main
assert 'entry("插件管理") { showSourcePluginManagement() }' in main
assert 'entry("设置") { showSettings() }' in main
assert 'entry("关于") { showAbout() }' in main
settings=main.split("private fun showSettings()",1)[1].split("private fun showTmdbSettings()",1)[0]
assert 'val entries = mutableListOf("导航布局与默认启动页", "外观主题",\n            "TMDB 数据源")' in settings
assert '3 -> if (RexMeeDiagnostics.unlocked()) showDiagnostics()' in settings
assert 'showAllFeatures()' not in settings
assert 'showAbout()' not in settings
assert 'if (RexMeeDiagnostics.unlocked()) entries.add("调试信息")' in settings
screen=main.split("private fun showDiagnostics()",1)[1].split("private fun requestDiagnosticsExport()",1)[0]
assert 'text = "清空诊断记录"' in screen
for term in ['仅清空运行日志', '仅清空崩溃报告', '全部清空',
             '确认清空', 'RexMeeDiagnostics.clearHistory(runs, crashes)',
             'showDiagnostics()', 'requestDiagnosticsExport()',
             'RexMeeDiagnostics.crashSummary()']:
    assert term in screen, term
assert 'fun clearHistory(clearRunLogs: Boolean, clearCrashReports: Boolean): Boolean' in diag
scope=diag.split("fun clearHistory(",1)[1].split("fun status()",1)[0]
for term in ['synchronized(lock)', 'if (!initialized || !unlocked()', 
             'if (clearRunLogs)', 'if (clearCrashReports)',
             'FileOutputStream(logFile(i), false)',
             'FileOutputStream(crashes(), false)',
             'changes.putInt("active", 0)',
             'changes.putBoolean("unseen", false)',
             'changes.commit()', 'active = 0']:
    assert term in scope, term
for forbidden in ['QuarkMediaMaintainer', 'QuarkScrapeAssetUploader',
                  'QuarkMediaEmptyFolderCleaner', 'QuarkLibraryPublisher',
                  'getSharedPreferences("rexmee.scrape.upload.v1"',
                  'remove(PENDING)']:
    assert forbidden not in scope, forbidden
assert 'const val LOG_FILES = 5' in diag
assert 'const val MAX_LOG_BYTES = 32L * 1024 * 1024' in diag
assert 'const val MAX_CRASH_COUNT = 10' in diag
assert 'const val UNLOCK_MILLIS = 24L * 60 * 60 * 1000' in diag
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'variant.enable = false' in gradle
print("PASS M6-91: no duplicate settings navigation; independently cleared, locked diagnostics only")
