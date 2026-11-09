package com.rexmee.app.core

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class OrganizeTestEnvironment(
    val folder: QuarkDriveEntry,
    val items: List<QuarkDriveEntry>
)
data class OrganizeTestOutcome(val verified: Boolean, val message: String)

/**
 * M6-22 isolated Quark PC Create Folder / Rename proof.
 * Not a production organizer. Only writes under /Library/RexMee-Organize-Test.
 * All POSTs are single-shot; a pending record is committed before network I/O.
 */
object QuarkOrganizeProbe {
    const val TEST_PARENT = "RexMee-Organize-Test"
    const val TEST_CHILD = "RexMee-Organize-Probe"
    const val ORIGINAL = "RexMee-organize-test-original.txt"
    const val RENAMED = "RexMee-organize-test-renamed.txt"
    private const val HOST = "drive-pc.quark.cn"
    private const val FOLDER_URL = "https://drive-pc.quark.cn/1/clouddrive/file?pr=ucpro&fr=pc"
    private const val RENAME_URL = "https://drive-pc.quark.cn/1/clouddrive/file/rename?pr=ucpro&fr=pc"
    private const val PREF = "rexmee_quark_organize_probe_v1"
    private const val PENDING = "pending"
    private const val MAX_PAGE = 20
    private const val MAX_BODY = 64 * 1024
    private const val MAX_SIZE = 1_048_576L
    @Volatile private var active = false

    private class Blocked(val reason: String) : Exception()
    private fun need(ok: Boolean, message: String) {
        if (!ok) throw Blocked(message)
    }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context) = !prefs(ctx).getString(PENDING, null).isNullOrBlank()

    private fun list(fid: String, cookie: String?, ua: String?): List<QuarkDriveEntry> {
        need(QuarkDriveBrowser.validFolderId(fid), "无效文件夹 ID")
        val rows = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        for (page in 1..MAX_PAGE) {
            val p = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            need(p.status == QuarkWebReadStatus.VERIFIED_READ,
                "列表无法可靠读取：" + p.status.name)
            for (item in p.entries) {
                need(seen.add(item.fid), "分页 ID 重复")
                rows.add(item)
            }
            if (!p.hasMore) {
                need(p.total == null || rows.size == p.total, "分页总数不完整")
                return rows
            }
        }
        throw Blocked("目录分页超过安全上限")
    }

    private fun folder(rows: List<QuarkDriveEntry>, name: String): QuarkDriveEntry {
        val found = rows.filter { it.isDirectory && it.name == name }
        need(found.size == 1, "必须存在唯一目录：" + name)
        return found.single()
    }

    /** GET only. Test parent must be created manually in Library first. */
    fun inspect(cookie: String?, ua: String?): OrganizeTestEnvironment {
        val root = list("0", cookie, ua)
        val library = folder(root, "Library")
        val parent = folder(list(library.fid, cookie, ua), TEST_PARENT)
        need(parent.fid != "0" && parent.fid != library.fid, "测试目录 ID 异常")
        return OrganizeTestEnvironment(parent, list(parent.fid, cookie, ua))
    }

    fun eligible(file: QuarkDriveEntry): Boolean =
        !file.isDirectory && file.name in setOf(ORIGINAL, RENAMED) &&
        file.sizeBytes != null && file.sizeBytes in 0..MAX_SIZE &&
        QuarkDriveBrowser.validFolderId(file.fid)

    private fun noOtherWrites(ctx: Context) = !QuarkSidecarReplacement.hasPending(ctx) &&
        !hasPending(ctx) &&
        !QuarkMoveProbe.hasPending(ctx) &&
        !QuarkLibraryPublisher.hasPending(ctx) &&
        !QuarkMediaReturner.hasPending(ctx) &&
        !QuarkMovieOrganizer.hasPending(ctx) &&
        !QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx)

    private fun session(cookie: String?, ua: String?) {
        need(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !ua.isNullOrBlank() && ua.contains("X11; Linux x86_64"),
            "电脑版登录会话无效")
    }

    private fun sendOnce(urlValue: String, body: JSONObject,
                         cookie: String?, ua: String?) {
        session(cookie, ua)
        val url = URL(urlValue)
        need(url.protocol == "https" && url.host == HOST && url.port == -1,
            "写入接口主机异常")
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        need(bytes.size <= 4096, "写入参数超过上限")
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 12_000
                useCaches = false
                doOutput = true
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Cache-Control", "no-store")
            }
            conn.outputStream.use { it.write(bytes) }
            need(conn.responseCode == 200, "写入请求 HTTP 状态未知，必须只读核实")
            val raw = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    need(out.size() + count <= MAX_BODY, "接口响应超出安全上限")
                    out.write(buffer, 0, count)
                }
                out.toString("UTF-8")
            }
            val json = try { JSONObject(raw) } catch (_: Exception) {
                throw Blocked("写入响应无法解析，仍需只读核实")
            }
            need(json.opt("code")?.toString() == "0",
                "服务器未确认写入成功，仍需只读核实")
        } finally {
            conn?.disconnect()
        }
    }

    private fun created(env: OrganizeTestEnvironment, record: JSONObject): Boolean {
        need(env.folder.fid == record.optString("parent"), "测试目录已更换")
        val match = env.items.filter { it.name == TEST_CHILD }
        return match.size == 1 && match.single().isDirectory &&
            QuarkDriveBrowser.validFolderId(match.single().fid) &&
            match.single().fid != env.folder.fid
    }

    private fun renamed(env: OrganizeTestEnvironment, record: JSONObject): Boolean {
        need(env.folder.fid == record.optString("parent"), "测试目录已更换")
        val fid = record.optString("fileId")
        val old = record.optString("oldName")
        val target = record.optString("newName")
        val size = record.optLong("size", -1L)
        need(QuarkDriveBrowser.validFolderId(fid) &&
            old in setOf(ORIGINAL, RENAMED) && target in setOf(ORIGINAL, RENAMED) &&
            old != target && size in 0..MAX_SIZE, "待核实记录不符合白名单")
        return env.items.none { it.name == old } &&
            env.items.count {
                it.fid == fid && it.name == target && !it.isDirectory && it.sizeBytes == size
            } == 1 && env.items.count { it.name == target } == 1
    }

    private fun verify(ctx: Context, raw: String, cookie: String?, ua: String?): OrganizeTestOutcome {
        return try {
            val record = JSONObject(raw)
            val op = record.optString("type")
            need(op in setOf("mkdir", "rename"), "待核实动作无效")
            val env = inspect(cookie, ua)
            val proved = if (op == "mkdir") created(env, record) else renamed(env, record)
            if (!proved) OrganizeTestOutcome(false, "云端尚未满足预期状态；保留防重记录，不自动重试")
            else if (!prefs(ctx).edit().remove(PENDING).commit())
                OrganizeTestOutcome(false, "云端结果已核实但本机解除防重记录失败；保留锁定")
            else OrganizeTestOutcome(true,
                if (op == "mkdir") "已核实测试子文件夹真实创建，名称与唯一 FID 正确"
                else "已核实测试文件真实重命名，同一 FID、相同大小，旧名称已消失")
        } catch (e: Exception) {
            OrganizeTestOutcome(false, "只读核验未通过：" +
                ((e as? Blocked)?.reason ?: "网盘响应异常") + "；保留防重记录")
        }
    }

    private fun execute(ctx: Context, type: String, fileId: String?,
                        cookie: String?, ua: String?): OrganizeTestOutcome {
        if (!noOtherWrites(ctx)) return OrganizeTestOutcome(false,
            "存在未核实操作；请先使用各自核实入口，不能重复提交")
        val env: OrganizeTestEnvironment
        val record: JSONObject
        val body: JSONObject
        val url: String
        try {
            session(cookie, ua)
            env = inspect(cookie, ua)
            need(!env.items.any { it.name == TEST_CHILD && !it.isDirectory },
                "测试子文件夹名称已被普通文件占用")
            if (type == "mkdir") {
                need(env.items.none { it.name == TEST_CHILD },
                    "测试子文件夹已存在；不会再创建同名副本")
                record = JSONObject().put("type", "mkdir")
                    .put("parent", env.folder.fid)
                body = JSONObject().put("pdir_fid", env.folder.fid)
                    .put("file_name", TEST_CHILD)
                    .put("dir_path", "").put("dir_init_lock", false)
                url = FOLDER_URL
            } else {
                need(type == "rename", "不允许的写操作")
                val matches = env.items.filter { it.fid == fileId }
                need(matches.size == 1 && eligible(matches.single()), "仅允许白名单内的测试 txt 文件")
                val file = matches.single()
                val newName = if (file.name == ORIGINAL) RENAMED else ORIGINAL
                need(env.items.none { it.name == newName },
                    "目标同名文件已存在；禁止覆盖或推测")
                record = JSONObject().put("type", "rename")
                    .put("parent", env.folder.fid).put("fileId", file.fid)
                    .put("oldName", file.name).put("newName", newName)
                    .put("size", file.sizeBytes)
                body = JSONObject().put("fid", file.fid).put("file_name", newName)
                url = RENAME_URL
            }
            record.put("startedAt", System.currentTimeMillis())
        } catch (e: Exception) {
            return OrganizeTestOutcome(false,
                "提交前只读检查失败：" + ((e as? Blocked)?.reason ?: "登录或目录异常"))
        }
        val json = record.toString()
        synchronized(QuarkMoveGate.monitor) {
            if (active || QuarkMoveGate.active || !noOtherWrites(ctx))
                return OrganizeTestOutcome(false, "正在执行其他文件操作，拒绝并发提交")
            active = true
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, json).commit()) {
                active = false
                QuarkMoveGate.active = false
                return OrganizeTestOutcome(false, "防重复记录无法保存，未发送写入请求")
            }
        }
        var issue = ""
        try {
            try { sendOnce(url, body, cookie, ua) }
            catch (e: Exception) {
                issue = (e as? Blocked)?.reason ?: "网络或响应状态不确定"
            }
            val outcome = verify(ctx, json, cookie, ua)
            return if (outcome.verified || issue.isBlank()) outcome
                else outcome.copy(message = issue + "；" + outcome.message)
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                active = false
                QuarkMoveGate.active = false
            }
        }
    }

    fun createTestFolder(ctx: Context, cookie: String?, ua: String?) =
        execute(ctx, "mkdir", null, cookie, ua)

    fun renameTestFile(ctx: Context, fileId: String, cookie: String?, ua: String?) =
        execute(ctx, "rename", fileId, cookie, ua)

    /** GET-only, never repeats POST. */
    fun reconcile(ctx: Context, cookie: String?, ua: String?): OrganizeTestOutcome {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return OrganizeTestOutcome(false, "没有等待核验的整理测试请求")
        return verify(ctx, raw, cookie, ua)
    }
}
