package com.rexmee.app.core

import android.content.Context
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M6-88. Private, bounded application diagnostics.
 * Five files jointly capped at 32 MiB (not 32 MiB per file).
 * Crash history is independent: 10 records / 1 MiB.
 * Operation-recovery journals are NEVER written or deleted by this class.
 */
internal object RexMeeDiagnostics {
    const val LOG_FILES = 5
    const val MAX_LOG_BYTES = 32L * 1024 * 1024
    const val MAX_CRASH_BYTES = 1L * 1024 * 1024
    const val MAX_CRASH_COUNT = 10
    const val UNLOCK_MILLIS = 24L * 60 * 60 * 1000
    private const val MAX_FILE_BYTES = MAX_LOG_BYTES / LOG_FILES
    private const val PREF = "rexmee.diagnostics.v1"
    private const val LOG_PREFIX = "run-"
    private val lock = Any()
    private lateinit var app: Context
    private lateinit var folder: File
    @Volatile private var initialized = false
    private var active = 0
    private val secrets = Regex(
        "(?i)(\\b(?:authorization|cookie|password|passwd|token|secret|api[_-]?key|access[_-]?token|refresh[_-]?token|session[_-]?id|auth)\\b[\"'\\s]*[:=][\"'\\s]*)([^\\s&,;\"'}]+)"
    )
    private val bearer = Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]+")
    private val urlSecrets = Regex(
        "(?i)([?&](?:token|key|password|access_token|refresh_token|authorization|code)=)[^&#\\s]+"
    )

    private fun prefs() = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun logFile(index: Int) = File(folder, LOG_PREFIX + index + ".log")
    private fun crashes() = File(folder, "crashes.jsonl")

    fun install(context: Context) {
        synchronized(lock) {
            if (initialized) return
            try {
                app = context.applicationContext
                folder = File(app.filesDir, "rexmee-diagnostics")
                if (!folder.exists() && !folder.mkdirs()) return
                active = prefs().getInt("active", 0).coerceIn(0, LOG_FILES - 1)
                // Fail closed if an earlier interrupted write left an oversized file.
                for (i in 0 until LOG_FILES) {
                    val f = logFile(i)
                    if (f.exists() && f.length() > MAX_FILE_BYTES) {
                        // Refuse logging rather than exceed the hard cap if deletion fails.
                        if (!f.delete()) return
                    }
                }
                trimCrashes()
                initialized = true
            } catch (_: Exception) {
                return // Logging must never prevent app launch.
            }
        }
        record("app", "process-start", "android=" + Build.VERSION.SDK_INT)
    }

    private fun scrub(raw: String): String {
        var safe = secrets.replace(raw, "$1[REDACTED]")
        safe = bearer.replace(safe, "Bearer [REDACTED]")
        safe = urlSecrets.replace(safe, "$1[REDACTED]")
        return safe
    }

    fun record(area: String, event: String, details: String = "") {
        if (!initialized) return
        try {
            synchronized(lock) {
                val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ",
                    Locale.US).format(Date())
                val cleanArea = area.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32)
                val cleanEvent = event.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(64)
                val content = scrub(details).replace('\n', ' ').replace('\r', ' ')
                    .take(1600)
                var line = (time + " area=" + cleanArea + " event=" + cleanEvent +
                    (if (content.isBlank()) "" else " " + content) + "\n")
                    .toByteArray(Charsets.UTF_8)
                if (line.size > 8192)
                    line = ("event=truncated\n").toByteArray(Charsets.UTF_8)
                var target = logFile(active)
                if (target.length() + line.size > MAX_FILE_BYTES) {
                    active = (active + 1) % LOG_FILES
                    target = logFile(active)
                    FileOutputStream(target, false).use { it.flush() }
                    prefs().edit().putInt("active", active).commit()
                }
                // Invariant: at most five bounded segments; total <= 32 MiB.
                FileOutputStream(target, true).use { it.write(line) }
            }
        } catch (_: Exception) {
            // No logger failure may affect a cloud write or main UI.
        }
    }

    fun error(area: String, event: String, throwable: Throwable) {
        record(area, event, "exception=" + throwable.javaClass.name +
            " reason=" + throwable.message.orEmpty())
        Log.e("RexMeeDiagnostics", area + "/" + event + " " +
            scrub(throwable.message.orEmpty()).take(300))
        val stack = StringWriter().also {
            throwable.printStackTrace(PrintWriter(it))
        }.toString()
        record(area, event + "-stack", stack.take(1500))
    }

    private fun trimCrashes() {
        val f = crashes()
        if (!f.exists()) return
        val lines = try { f.readLines().filter { it.isNotBlank() }.takeLast(MAX_CRASH_COUNT) }
            catch (_: Exception) { emptyList() }
        val retained = lines.toMutableList()
        while (retained.size > 1 &&
            (retained.joinToString("\n").toByteArray(Charsets.UTF_8).size + 1) >
                MAX_CRASH_BYTES) retained.removeAt(0)
        val final = retained.joinToString("\n").toByteArray(Charsets.UTF_8)
        if (final.size > MAX_CRASH_BYTES) f.delete()
        else f.writeBytes(final + (if (final.isNotEmpty()) byteArrayOf(10) else byteArrayOf()))
    }

    fun saveCrash(thread: Thread, throwable: Throwable) {
        if (!initialized) return
        try {
            synchronized(lock) {
                val writer = StringWriter()
                throwable.printStackTrace(PrintWriter(writer))
                val item = JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("thread", thread.name.take(100))
                    .put("exception", throwable.javaClass.name)
                    .put("androidApi", Build.VERSION.SDK_INT)
                    .put("stack", scrub(writer.toString()).take(64_000))
                    .toString()
                val old = try { crashes().readLines().filter { it.isNotBlank() } }
                    catch (_: Exception) { emptyList() }
                val retained = (old + item).takeLast(MAX_CRASH_COUNT).toMutableList()
                while (retained.size > 1 &&
                    (retained.joinToString("\n").toByteArray(Charsets.UTF_8).size + 1) >
                        MAX_CRASH_BYTES) retained.removeAt(0)
                val bytes = (retained.joinToString("\n") + "\n")
                    .toByteArray(Charsets.UTF_8)
                if (bytes.size <= MAX_CRASH_BYTES) {
                    FileOutputStream(crashes(), false).use {
                        it.write(bytes)
                        it.fd.sync()
                    }
                    prefs().edit().putBoolean("unseen", true).commit()
                }
            }
        } catch (_: Throwable) {
            // The original Android crash handler must always receive the exception.
        }
    }

    fun unlocked(): Boolean = initialized &&
        prefs().getLong("until", 0) > System.currentTimeMillis()

    fun unlockForOneDay() {
        if (initialized) prefs().edit().putLong("until",
            System.currentTimeMillis() + UNLOCK_MILLIS).apply()
    }

    fun hasUnseenCrash(): Boolean = initialized && prefs().getBoolean("unseen", false)
    fun markCrashSeen() {
        if (initialized) prefs().edit().putBoolean("unseen", false).apply()
    }

    fun crashSummary(): String = if (!initialized) "诊断服务不可用" else try {
        val last = synchronized(lock) { crashes().readLines().lastOrNull() }
        if (last.isNullOrBlank()) "暂无崩溃报告"
        else {
            val obj = JSONObject(last)
            "时间：" + Date(obj.optLong("at")) + "\n线程：" +
                obj.optString("thread") + "\n异常：" + obj.optString("exception") +
                "\n\n" + obj.optString("stack")
        }
    } catch (_: Exception) { "崩溃记录读取失败，未清除原记录" }

    /**
     * M6-91: user-approved clearing of app-private diagnostic history only.
     * Does not touch pending cloud operations, manual-release audit, TMDB
     * bindings, app settings, or the 24-hour diagnostics unlock timestamp.
     *
     * Run files and crash history are independent; caller chooses the scope.
     * The same lock prevents a concurrent log write/crash capture from racing
     * with truncation. No diagnostic 'cleared' event is written afterward.
     */
    fun clearHistory(clearRunLogs: Boolean, clearCrashReports: Boolean): Boolean {
        if (!initialized || !unlocked() || (!clearRunLogs && !clearCrashReports)) return false
        return synchronized(lock) {
            try {
                if (clearRunLogs) {
                    for (i in 0 until LOG_FILES) {
                        FileOutputStream(logFile(i), false).use { stream ->
                            stream.fd.sync()
                        }
                    }
                }
                if (clearCrashReports) {
                    FileOutputStream(crashes(), false).use { stream ->
                        stream.fd.sync()
                    }
                }
                val changes = prefs().edit()
                if (clearRunLogs) changes.putInt("active", 0)
                if (clearCrashReports) changes.putBoolean("unseen", false)
                check(changes.commit()) { "诊断状态保存失败" }
                if (clearRunLogs) active = 0
                true
            } catch (_: Exception) {
                // Do not report success for an incomplete clearing operation.
                false
            }
        }
    }

    fun status(): String {
        if (!initialized) return "日志服务未启动"
        return synchronized(lock) {
            val sizes = (0 until LOG_FILES).map { logFile(it).length() }
            val total = sizes.sum()
            "运行日志：" + (if (total < 1024) total.toString() + " B"
                else ((total + 1023) / 1024).toString() + " KiB") +
                " / 32768 KiB" +
                "\n滚动文件：" + LOG_FILES + " 个" +
                "\n崩溃记录：" + (try {
                    crashes().readLines().count { it.isNotBlank() }
                } catch (_: Exception) { 0 }) + " / " + MAX_CRASH_COUNT +
                "（独立上限 1 MiB）"
        }
    }

    /** Read only the tail of each segment; never load the entire 32-MiB journal into UI. */
    fun recent(maxLines: Int = 240): String {
        if (!initialized) return "日志服务未启动"
        return synchronized(lock) {
            val chunks = (0 until LOG_FILES).map { logFile(it) }
                .filter { it.exists() && it.length() > 0 }
                .sortedBy { it.lastModified() }
                .flatMap { f ->
                    try {
                        RandomAccessFile(f, "r").use { reader ->
                            val count = minOf(reader.length(), 64L * 1024).toInt()
                            reader.seek(reader.length() - count)
                            val bytes = ByteArray(count)
                            reader.readFully(bytes)
                            String(bytes, Charsets.UTF_8).lines().takeLast(maxLines)
                        }
                    } catch (_: Exception) { emptyList() }
                }
            chunks.takeLast(maxLines).joinToString("\n").ifBlank { "暂无运行日志" }
        }
    }

    /** Exports a bounded snapshot through Android SAF; no hidden external files. */
    fun exportTo(out: OutputStream) {
        synchronized(lock) {
            fun write(text: String) = out.write(text.toByteArray(Charsets.UTF_8))
            write("RexMee diagnostics\n" + status() + "\n\n[RUN LOGS]\n")
            (0 until LOG_FILES).map { logFile(it) }
                .filter { it.exists() }.sortedBy { it.lastModified() }
                .forEach { f -> f.inputStream().use { it.copyTo(out, 8192) } }
            write("\n[CRASH REPORTS]\n")
            if (crashes().exists()) crashes().inputStream().use { it.copyTo(out, 8192) }
            out.flush()
        }
    }
}
