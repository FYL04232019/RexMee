package com.rexmee.app.core

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HttpsURLConnection

internal data class ScrapeUploadResult(val verified: Boolean, val message: String)

/**
 * Small TMDB artwork / NFO upload to Quark's PC service.
 * All uploads need an explicit reviewed batch, one persistent pending journal,
 * and a fresh complete GET proving the new file. Unknown responses NEVER retry POST.
 */
internal object QuarkScrapeAssetUploader {
    private const val PREF = "rexmee.scrape.upload.v1"
    private const val PENDING = "pending"
    private const val OSS_USER_AGENT = "aliyun-sdk-js/6.18.0 Chrome/134.0.0.0 on Windows 10 64-bit"
    private const val QUARK = "https://drive-pc.quark.cn/1/clouddrive/file/"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context) = !prefs(ctx).getString(PENDING, null).isNullOrBlank()
    fun hasManuallyReviewable(ctx: Context): Boolean {
        val raw = prefs(ctx).getString(PENDING, null) ?: return false
        return try { manuallyReviewable(JSONObject(raw)) }
            catch (_: Exception) { false }
    }

    fun hasLegacyStageUnknown(ctx: Context): Boolean {
        val raw = prefs(ctx).getString(PENDING, null) ?: return false
        return try { legacySafe(JSONObject(raw)) } catch (_: Exception) { false }
    }

    /** One logical artwork slot per folder; an existing .png/.jpeg/.webp blocks .jpg. */
    internal fun sidecarKind(name: String): String? = when {
        name.equals("movie.nfo", true) -> "nfo"
        Regex("^poster\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE).matches(name) -> "poster"
        Regex("^fanart\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE).matches(name) -> "fanart"
        else -> null
    }

    /** Validate local payload before recording any cloud-write intent. */
    internal fun validSidecarPayload(name: String, data: ByteArray, mime: String): Boolean {
        if (data.isEmpty() || data.size > 15 * 1024 * 1024 ||
            sidecarKind(name) == null) return false
        val ext = name.substringAfterLast('.').lowercase(Locale.ROOT)
        return when (ext) {
            "nfo" -> mime == "application/xml" &&
                String(data, Charsets.UTF_8).let { xml ->
                    xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<movie>\n") &&
                        xml.contains("<uniqueid type=\"tmdb\" default=\"true\">") &&
                        xml.endsWith("</movie>\n") && '\u0000' !in xml
                }
            "jpg" -> mime == "image/jpeg" && data.size >= 3 &&
                data[0] == 0xff.toByte() && data[1] == 0xd8.toByte() &&
                data[2] == 0xff.toByte()
            "png" -> mime == "image/png" && data.size >= 8 &&
                data.copyOfRange(0, 8).contentEquals(
                    byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))
            "webp" -> mime == "image/webp" && data.size >= 12 &&
                String(data, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(data, 8, 4, Charsets.US_ASCII) == "WEBP"
            else -> false
        }
    }

    private fun digest(algorithm: String, bytes: ByteArray): ByteArray =
        MessageDigest.getInstance(algorithm).digest(bytes)
    private fun hex(bytes: ByteArray): String = bytes.joinToString("") {
        "%02x".format(it.toInt() and 0xff)
    }
    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    /** Only an allowlisted OSS XML code is retained, never a raw error body. */
    internal fun safeOssErrorCode(raw: String): String =
        Regex("<Code>\\s*([A-Za-z][A-Za-z0-9_]{0,63})\\s*</Code>")
            .find(raw.take(4096))?.groupValues?.get(1) ?: "unreported"

    private class OssRejected(val httpStatus: Int, val ossCode: String) :
        IllegalStateException("OSS HTTP " + httpStatus + " (" + ossCode +
            ")；保留核验锁，不重复上传")

    private fun trustedOssHost(host: String, bucket: String): Boolean =
        Regex("^[a-z0-9-]{2,80}$").matches(bucket) &&
            (Regex("^" + Regex.escape(bucket) +
                "\\.oss-[a-z0-9-]+\\.aliyuncs\\.com$").matches(host) ||
             Regex("^" + Regex.escape(bucket) +
                "\\.(?:[a-z0-9-]+\\.)?pds\\.quark\\.cn$").matches(host))

    /** Prefer a server-supplied upload endpoint over a guessed region host. */
    private fun ossEndpoint(info: JSONObject, bucket: String, region: String,
                            objectKey: String): Pair<URL, String> {
        val supplied = info.optString("upload_url").trim()
        val host = if (supplied.isNotEmpty()) {
            val original = URL(if (supplied.contains("://")) supplied
                else "https://" + supplied)
            check(original.protocol in setOf("https", "http") &&
                original.port == -1 &&
                (original.path.isEmpty() || original.path == "/") &&
                original.query == null && original.ref == null &&
                original.userInfo == null) { "夸克预上传返回了不可信的上传地址" }
            val candidate = original.host.lowercase(Locale.ROOT)
            if (candidate.startsWith(bucket + ".")) candidate
            else bucket + "." + candidate
        } else bucket + "." + region + ".aliyuncs.com"
        check(trustedOssHost(host, bucket)) {
            "夸克预上传返回了不支持的 OSS 域名，未发起写入"
        }
        val family = when {
            host.endsWith(".pds.quark.cn") -> "quark-pds"
            supplied.isNotEmpty() -> "supplied-aliyun"
            else -> "fallback-region"
        }
        return URL("https://" + host + "/" + objectKey) to family
    }

    private fun date(): String = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'",
        Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }.format(Date())

    private fun capped(conn: HttpsURLConnection, limit: Int = 256 * 1024): ByteArray {
        check(conn.responseCode == 200) { "接口未确认成功，保留待核验记录" }
        val result = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val chunk = ByteArray(8192)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                check(result.size() + n <= limit) { "上传接口响应超过上限" }
                result.write(chunk, 0, n)
            }
        }
        return result.toByteArray()
    }

    private fun quark(endpoint: String, data: JSONObject,
                      cookie: String?, agent: String?): JSONObject {
        require(endpoint in setOf("upload/pre", "update/hash", "upload/auth", "upload/finish"))
        require(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\n' || it == '\r' } &&
            !agent.isNullOrBlank() && agent.contains("X11; Linux x86_64"))
        val url = URL(QUARK + endpoint + "?pr=ucpro&fr=pc")
        check(url.protocol == "https" && url.host == "drive-pc.quark.cn")
        val connection = (url.openConnection() as HttpsURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 12000
            readTimeout = 25000
            setRequestProperty("User-Agent", agent)
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Origin", "https://pan.quark.cn")
            setRequestProperty("Referer", "https://pan.quark.cn/")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use {
                val bytes = data.toString().toByteArray(Charsets.UTF_8)
                check(bytes.size in 2..8192)
                it.write(bytes)
            }
            val json = JSONObject(String(capped(connection), Charsets.UTF_8))
            check(json.opt("code")?.toString() == "0") { "夸克上传接口未确认" }
            return json
        } finally { connection.disconnect() }
    }

    private fun oss(url: URL, method: String, bytes: ByteArray,
                    mime: String, auth: String, time: String,
                    md5: String?, callback: String?): Pair<Int, String?> {
        check(url.protocol == "https" && url.port == -1 &&
            (Regex("^[a-z0-9-]+\\.oss-[a-z0-9-]+\\.aliyuncs\\.com$").matches(url.host) ||
             Regex("^[a-z0-9-]+\\.(?:[a-z0-9-]+\\.)?pds\\.quark\\.cn$")
                 .matches(url.host)))
        val conn = (url.openConnection() as HttpsURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            doOutput = true
            connectTimeout = 12000
            readTimeout = 60000
            setFixedLengthStreamingMode(bytes.size)
            setRequestProperty("Authorization", auth)
            setRequestProperty("Content-Type", mime)
            setRequestProperty("x-oss-date", time)
            setRequestProperty("x-oss-user-agent", OSS_USER_AGENT)
            if (md5 != null) setRequestProperty("Content-MD5", md5)
            if (callback != null) setRequestProperty("x-oss-callback", callback)
        }
        return try {
            conn.outputStream.use { it.write(bytes) }
            val response = conn.responseCode
            if (response !in 200..299) {
                val code = try {
                    val text = conn.errorStream?.use { stream ->
                        val raw = ByteArray(4096)
                        val count = stream.read(raw)
                        if (count > 0) String(raw, 0, count, Charsets.UTF_8) else ""
                    }.orEmpty()
                    safeOssErrorCode(text)
                } catch (_: Exception) { "unreported" }
                // Do not persist the error XML: it can contain signature material.
                throw OssRejected(response, code)
            }
            response to conn.getHeaderField("ETag")
        } finally { conn.disconnect() }
    }

    private data class OssSignature(val key: String, val time: String)
    private fun authorize(task: String, info: Any?, bucket: String, key: String,
                          uploadId: String, part: Int?, method: String,
                          mime: String, md5: String?, callback: String?,
                          cookie: String?, agent: String?): OssSignature {
        val now = date()
        val query = if (part == null) "?uploadId=" + uploadId
            else "?partNumber=" + part + "&uploadId=" + uploadId
        val resource = "/" + bucket + "/" + key + query
        val headers = buildString {
            if (callback != null) append("x-oss-callback:").append(callback).append('\n')
            append("x-oss-date:").append(now).append('\n')
            append("x-oss-user-agent:").append(OSS_USER_AGENT).append('\n')
        }
        val meta = method + "\n" + (md5 ?: "") + "\n" + mime + "\n" + now +
            "\n" + headers + resource
        val body = JSONObject().put("task_id", task).put("auth_meta", meta)
        if (info != null && info != JSONObject.NULL) body.put("auth_info", info)
        val result = quark("upload/auth", body, cookie, agent)
        val auth = result.optJSONObject("data")?.optString("auth_key").orEmpty()
        check(auth.isNotBlank() && auth.length <= 4096) { "OSS 授权无效" }
        return OssSignature(auth, now)
    }

    private fun snapshot(cookie: String?, agent: String?): ScannedArea {
        val media = QuarkDualLibraryScanner.scanSelected(ScanScope.MEDIA,
            cookie, agent, { false }, {}).media
        check(media.complete && !media.rootFid.isNullOrBlank()) { "Media GET 不完整" }
        return media
    }
    /** GET-only pending upload reconciliation; no repeat POST or blind unlock. */
    private fun verify(ctx: Context, record: JSONObject,
                       cookie: String?, agent: String?): ScrapeUploadResult {
        val stage = record.optString("stage").ifBlank { "旧版记录（阶段未知）" }
        val path = record.optString("path")
        return try {
            val media = snapshot(cookie, agent)
            check(media.rootFid == record.getString("root")) {
                "Media 根目录身份发生变化"
            }
            val parent = record.getString("parent")
            val name = record.getString("name")
            val bytes = record.getLong("size")
            val folder = media.entries.singleOrNull {
                it.folder && it.fid == parent
            } ?: throw IllegalStateException("未找到上传时记录的目标目录 FID")
            check(path == folder.path + "/" + name) {
                "记录的目标路径与当前目标目录不一致"
            }
            val kind = sidecarKind(name)
                ?: throw IllegalStateException("未决资料类型无效，禁止自动解除")
            val siblings = media.entries.filter {
                !it.folder && it.parentFid == parent &&
                    sidecarKind(it.name) == kind
            }
            check(siblings.size <= 1) { "同一作品目录存在多个同类资料，禁止自动核验" }
            val exact = siblings.filter {
                it.name == name && it.path == path && it.size == bytes
            }
            check(exact.size == 1) {
                when {
                    siblings.isEmpty() -> "目标目录 GET 未发现同名文件（并不证明上传请求未发生）"
                    siblings.any { it.size != bytes } ->
                        "GET 发现同名文件，但大小与上传记录不一致"
                    siblings.any { it.name != name } ->
                        "GET 发现名称大小写不同的文件，需人工核对"
                    else -> "GET 未能确认唯一的同名同大小文件"
                }
            }
            val expectedFid = record.optString("fid")
            check(expectedFid.isBlank() || exact.single().fid == expectedFid) {
                "GET 发现同名同大小文件，但 FID 与上传完成记录不同"
            }
            check(prefs(ctx).edit().remove(PENDING).commit()) {
                "云端文件已找到，但清除本地未决记录失败"
            }
            RexMeeDiagnostics.record("scrape-upload", "get-verified", "asset=" + name)
            ScrapeUploadResult(true,
                "云端 GET 已核对目录、文件名、FID 和大小：" + name + "（未逐字节回读）")
        } catch (e: Exception) {
            RexMeeDiagnostics.record("scrape-upload", "get-pending",
                "stage=" + stage + " cause=" + e.javaClass.simpleName)
            ScrapeUploadResult(false,
                "未决文件：" + path.take(350) + "\n上传阶段：" + stage +
                    "\n核实结果：" + (e.message ?: "云端读取或本地状态异常") +
                    "\n保留记录，仅允许再次只读核实；不自动重传、清锁或覆盖")
        }
    }


    /**
     * M6-89: only legacy stage-less records may be considered for manual release.
     * This is NOT proof that a historical upload request was never accepted.
     * All paths, root and parent FIDs are grounded by independent complete GETs.
     */
    internal data class LegacyReleaseReview(
        val eligible: Boolean,
        val fingerprint: String,
        val message: String
    )

    private fun pendingFingerprint(raw: String): String =
        hex(digest("SHA-256", raw.toByteArray(Charsets.UTF_8)))

    private fun legacySafe(record: JSONObject): Boolean {
        val stage = record.optString("stage")
        val name = record.optString("name")
        val path = record.optString("path")
        return stage.isBlank() &&
            name in setOf("poster.jpg", "poster.png", "poster.webp",
                "fanart.jpg", "fanart.png", "fanart.webp", "movie.nfo") &&
            path.startsWith(MediaDirectoryRules.MOVIES + "/") &&
            path.endsWith("/" + name) &&
            record.optString("root").isNotBlank() &&
            record.optString("parent").isNotBlank() &&
            record.optLong("size", -1L) > 0
    }

    /**
     * A pre_accepted record can survive a failed/unknown first OSS PUT even
     * though no finish was sent. It is reviewable only after a cooling period.
     * A read-only GET is not proof that no upload request was ever accepted.
     */
    private fun manuallyReviewable(record: JSONObject): Boolean {
        if (legacySafe(record)) return true
        val stage = record.optString("stage")
        val startedAt = record.optLong("startedAt", 0L)
        val elapsed = System.currentTimeMillis() - startedAt
        if (stage != "pre_accepted" || startedAt <= 0 ||
            elapsed < 10L * 60 * 1000 || record.optString("task_id").isBlank())
            return false
        val clone = JSONObject(record.toString()).put("stage", "")
        return legacySafe(clone)
    }

    private fun legacyMissingInCompleteGet(record: JSONObject,
                                           cookie: String?, agent: String?): String {
        val media = snapshot(cookie, agent) // requires complete, authoritative full GET
        check(media.rootFid == record.getString("root")) {
            "Media 根目录已变化，不允许解除旧记录"
        }
        val folderId = record.getString("parent")
        val folder = media.entries.singleOrNull {
            it.folder && it.fid == folderId
        } ?: throw IllegalStateException("旧版上传目录 FID 不存在")
        val targetName = record.getString("name")
        check(record.getString("path") == folder.path + "/" + targetName) {
            "旧版目标路径与云端目录不一致"
        }
        check(MediaDirectoryRules.movieWorkFolder(folder.path)) {
            "目标不是规范电影作品目录"
        }
        // Same-name with changed casing or size is an ambiguity, not absence.
        val names = media.entries.filter { !it.folder && it.parentFid == folderId &&
            it.name.equals(targetName, ignoreCase = true) }
        check(names.isEmpty()) {
            "发现同名或大小写不同文件；必须保留旧记录并人工核实"
        }
        return folder.path
    }

    /**
     * GET-only, bounded preflight for a stage-less legacy pending upload.
     * A new-stage record is never released through this legacy escape route.
     */
    fun inspectLegacyRelease(ctx: Context, cookie: String?, agent: String?): LegacyReleaseReview {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return LegacyReleaseReview(false, "", "没有旧版未决上传记录")
        val record = try { JSONObject(raw) } catch (_: Exception) {
            return LegacyReleaseReview(false, "", "旧记录损坏，必须保留待核验")
        }
        if (!manuallyReviewable(record)) return LegacyReleaseReview(false, "",
            "仅阶段未知的旧记录或至少 10 分钟前的 pre_accepted 上传可进入人工审核；"
                + "其余上传阶段继续保持核验锁")
        if (QuarkMoveGate.active || QuarkMediaMaintainer.hasPending(ctx))
            return LegacyReleaseReview(false, "", "存在其他正在执行或未决的云端操作")
        return try {
            val first = legacyMissingInCompleteGet(record, cookie, agent)
            Thread.sleep(1000)
            val second = legacyMissingInCompleteGet(record, cookie, agent)
            check(first == second) { "两次完整 GET 的目标路径不一致" }
            check(prefs(ctx).getString(PENDING, null) == raw) {
                "审核时未决记录已变化，请重新核对"
            }
            RexMeeDiagnostics.record("scrape-upload", "legacy-release-review-ready",
                "asset=" + record.optString("name"))
            LegacyReleaseReview(true, pendingFingerprint(raw),
                "上传阶段：" + record.optString("stage").ifBlank { "旧版记录（未知）" } +
                "\n未决文件：" + record.optString("path") +
                "\n两次完整 Media GET 均未在原目标目录发现同名文件。" +
                "\n这不证明旧上传从未发生。确认后仅放弃本机旧未决记录，" +
                "不会删除云端文件，也不会立即上传；后续补全必须重新扫描、重新审核。" +
                "\n若云端仍有上传操作进行中，请取消。")
        } catch (e: Exception) {
            RexMeeDiagnostics.record("scrape-upload", "legacy-release-review-blocked",
                "reason=" + e.javaClass.simpleName)
            LegacyReleaseReview(false, "",
                "无法安全解除旧上传记录：" + (e.message ?: "云端状态未知"))
        }
    }

    /**
     * Explicit human approval only. Revalidates fresh complete GETs after the
     * approval, then atomically archives the old record and removes its lock.
     * Never calls upload/pre, upload/finish or OSS writes.
     */
    fun abandonLegacyAfterReview(ctx: Context, fingerprint: String,
                                 cookie: String?, agent: String?): ScrapeUploadResult {
        if (!Regex("^[0-9a-f]{64}$").matches(fingerprint))
            return ScrapeUploadResult(false, "审核票据无效，禁止解除")
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return ScrapeUploadResult(false, "未决记录已变化，请重新扫描")
        val record = try { JSONObject(raw) } catch (_: Exception) {
            return ScrapeUploadResult(false, "旧记录损坏，禁止解除")
        }
        if (!manuallyReviewable(record) || pendingFingerprint(raw) != fingerprint)
            return ScrapeUploadResult(false, "审核对象已变化，必须重新核实")
        synchronized(QuarkMoveGate.monitor) {
            if (QuarkMoveGate.active || QuarkMediaMaintainer.hasPending(ctx))
                return ScrapeUploadResult(false, "其他云端操作仍未结束")
            // Reserve the cloud write gate until the audit transaction is committed.
            QuarkMoveGate.active = true
        }
        return try {
            val first = legacyMissingInCompleteGet(record, cookie, agent)
            Thread.sleep(1000)
            val second = legacyMissingInCompleteGet(record, cookie, agent)
            check(first == second) { "复核过程中目标目录发生变化" }
            check(prefs(ctx).getString(PENDING, null) == raw) {
                "未决记录已变化，禁止解除"
            }
            val audit = JSONObject()
                .put("kind", "user-abandoned-legacy-upload")
                .put("at", System.currentTimeMillis())
                .put("original", record)
                .put("fingerprint", fingerprint)
                .put("reason", "owner approval after two additional complete GETs")
            val auditKey = "manual-review:" + System.currentTimeMillis() +
                ":" + fingerprint.take(12)
            // Same SharedPreferences transaction: keep the old record if audit fails.
            check(prefs(ctx).edit().putString(auditKey, audit.toString())
                .remove(PENDING).commit()) {
                "恢复审计保存失败，原记录不应解除"
            }
            RexMeeDiagnostics.record("scrape-upload", "legacy-record-abandoned",
                "asset=" + record.optString("name"))
            ScrapeUploadResult(true,
                "已保存人工审核记录并解除旧版上传锁。" +
                "\n没有删除或上传任何云端文件。请重新扫描作品目录并审核缺失资料补全。")
        } catch (e: Exception) {
            RexMeeDiagnostics.record("scrape-upload", "legacy-release-rejected",
                "reason=" + e.javaClass.simpleName)
            ScrapeUploadResult(false,
                "未解除旧记录：" + (e.message ?: "云端无法确认"))
        } finally {
            synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }

    fun reconcile(ctx: Context, cookie: String?, agent: String?): ScrapeUploadResult {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return ScrapeUploadResult(false, "没有未决刮削文件")
        val record = try { JSONObject(raw) } catch (_: Exception) {
            return ScrapeUploadResult(false, "上传记录损坏，禁止再次创建")
        }
        return verify(ctx, record, cookie, agent)
    }

    fun upload(ctx: Context, area: ScannedArea, folder: ScannedCloudItem,
               name: String, data: ByteArray, mime: String,
               cookie: String?, agent: String?): ScrapeUploadResult {
        if (hasPending(ctx) || QuarkMediaMaintainer.hasPending(ctx))
            return ScrapeUploadResult(false, "存在未决网盘操作，请先核对")
        if (name !in setOf("movie.nfo", "poster.jpg", "poster.png",
                "poster.webp", "fanart.jpg", "fanart.png", "fanart.webp") ||
            !validSidecarPayload(name, data, mime))
            return ScrapeUploadResult(false, "刮削文件内容签名或格式无效，未发起云端写入")
        if (!area.complete || area.name != "Media" || !folder.folder ||
            area.entries.count { it == folder } != 1 ||
            !folder.path.startsWith(MediaDirectoryRules.MOVIES + "/") ||
            area.entries.any { !it.folder && it.parentFid == folder.fid &&
                sidecarKind(it.name) == sidecarKind(name) })
            return ScrapeUploadResult(false, "目标目录无效或已有同类资料（不同图片扩展名也不覆盖）")
        val fresh = try { snapshot(cookie, agent) } catch (e: Exception) {
            return ScrapeUploadResult(false, "Media 无法完整核对：" + e.message)
        }
        if (fresh.rootFid != area.rootFid || fresh.entries != area.entries)
            return ScrapeUploadResult(false, "网盘状态已变化，请重新扫描")
        val record = JSONObject().put("root", area.rootFid)
            .put("parent", folder.fid).put("name", name)
            .put("path", folder.path + "/" + name)
            .put("size", data.size).put("startedAt", System.currentTimeMillis())
            .put("stage", "upload_intent")
        synchronized(QuarkMoveGate.monitor) {
            if (QuarkMoveGate.active || hasPending(ctx) ||
                QuarkMediaMaintainer.hasPending(ctx))
                return ScrapeUploadResult(false, "有另一项网盘写入正在执行")
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, record.toString()).commit()) {
                QuarkMoveGate.active = false
                return ScrapeUploadResult(false, "无法持久化防重记录")
            }
            RexMeeDiagnostics.record("scrape-upload", "intent-persisted",
                "asset=" + name + " size=" + data.size)
        }
        try {
            val now = System.currentTimeMillis()
            val pre = quark("upload/pre", JSONObject()
                .put("ccp_hash_update", true).put("parallel_upload", true)
                .put("pdir_fid", folder.fid).put("dir_name", "")
                .put("file_name", name).put("format_type", mime)
                .put("l_created_at", now).put("l_updated_at", now)
                .put("size", data.size), cookie, agent)
            val info = pre.getJSONObject("data")
            val task = info.getString("task_id")
            val uploadId = info.getString("upload_id")
            val objectKey = info.getString("obj_key")
            val bucket = info.getString("bucket")
            val region = info.optString("region", "oss-cn-zhangjiakou")
            check(Regex("^[a-z0-9-]{2,80}$").matches(bucket) &&
                Regex("^oss-[a-z0-9-]{2,80}$").matches(region) &&
                Regex("^[a-zA-Z0-9_./-]{2,512}$").matches(objectKey) &&
                uploadId.length in 1..500 && !uploadId.contains('&') &&
                task.length in 1..500)
            val (ossUrl, ossFamily) = ossEndpoint(info, bucket, region, objectKey)
            RexMeeDiagnostics.record("scrape-upload", "oss-endpoint",
                "family=" + ossFamily)
            val fileId = info.optString("fid")
            // upload/pre may return a provisional FID, not final cloud proof.
            if (QuarkDriveBrowser.validFolderId(fileId))
                record.put("pre_fid", fileId)
            record.put("task_id", task).put("stage", "pre_accepted")
            check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            val fast = quark("update/hash", JSONObject().put("task_id", task)
                .put("md5", hex(digest("MD5", data)))
                .put("sha1", hex(digest("SHA-1", data))), cookie, agent)
                .optJSONObject("data")?.optBoolean("finish") == true
            if (fast) {
                record.put("stage", "hash_accepted")
                check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            }
            if (!fast) {
                val partSize = pre.optJSONObject("metadata")?.optInt("part_size", 4194304)
                    ?.coerceIn(64 * 1024, 8 * 1024 * 1024) ?: 4194304
                val parts = mutableListOf<String>()
                var offset = 0
                var part = 1
                while (offset < data.size) {
                    val end = minOf(offset + partSize, data.size)
                    val chunk = data.copyOfRange(offset, end)
                    val md5 = b64(digest("MD5", chunk))
                    val signature = authorize(task, info.opt("auth_info"), bucket,
                        objectKey, uploadId, part, "PUT", mime, md5, null, cookie, agent)
                    val address = URL(ossUrl.toString() + "?partNumber=$part&uploadId=$uploadId")
                    val (_, etag) = oss(address, "PUT", chunk, mime, signature.key,
                        signature.time, md5, null)
                    check(!etag.isNullOrBlank() &&
                        Regex("\"?[a-fA-F0-9-]{8,100}\"?").matches(etag)) {
                        "分片 ETag 无法核实"
                    }
                    parts.add(etag.trim('"'))
                    offset = end
                    part++
                }
                val xml = buildString {
                    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                    append("<CompleteMultipartUpload>\n")
                    parts.forEachIndexed { index, etag ->
                        append("<Part><PartNumber>").append(index + 1)
                            .append("</PartNumber><ETag>\"").append(etag)
                            .append("\"</ETag></Part>\n")
                    }
                    append("</CompleteMultipartUpload>")
                }.toByteArray(Charsets.UTF_8)
                val callback = info.optJSONObject("callback")?.let {
                    b64(it.toString().toByteArray(Charsets.UTF_8))
                }
                val xmlMd5 = b64(digest("MD5", xml))
                val signature = authorize(task, info.opt("auth_info"), bucket,
                    objectKey, uploadId, null, "POST", "application/xml",
                    xmlMd5, callback, cookie, agent)
                oss(URL(ossUrl.toString() + "?uploadId=" + uploadId),
                    "POST", xml, "application/xml", signature.key, signature.time,
                    xmlMd5, callback)
                record.put("stage", "oss_accepted")
                check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            }
            val finish = quark("upload/finish", JSONObject()
                .put("task_id", task).put("obj_key", objectKey), cookie, agent)
                .optJSONObject("data") ?: throw IllegalStateException("完成上传没有返回状态")
            check(finish.optBoolean("finish")) { "夸克尚未确认上传完成" }
            val finalId = finish.optString("fid")
            if (QuarkDriveBrowser.validFolderId(finalId))
                record.put("fid", finalId)
            record.put("stage", "finish_accepted")
            check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            RexMeeDiagnostics.record("scrape-upload", "finish-accepted", "asset=" + name)
            for (attempt in 0..2) {
                val verified = verify(ctx, record, cookie, agent)
                if (verified.verified) return verified
                if (attempt < 2) Thread.sleep(800)
            }
            RexMeeDiagnostics.record("scrape-upload", "get-not-verified", "asset=" + name)
            return ScrapeUploadResult(false, "上传返回成功，但尚未在云端读取到文件；保留核验记录")
        } catch (e: Exception) {
            if (e is OssRejected) {
                // Persist an evidence-only server rejection; do not retry this task.
                record.put("lastFailureKind", "oss_http_rejected")
                    .put("lastHttpStatus", e.httpStatus)
                    .put("lastOssCode", e.ossCode)
                prefs(ctx).edit().putString(PENDING, record.toString()).commit()
                RexMeeDiagnostics.record("scrape-upload", "oss-http-rejected",
                    "status=" + e.httpStatus + " code=" + e.ossCode +
                    " stage=" + record.optString("stage"))
            }
            RexMeeDiagnostics.error("scrape-upload", "upload-exception", e)
            return ScrapeUploadResult(false, "上传未能核实：" +
                (e.message ?: "网络或接口响应不确定") + "；保留防重锁，不重复 POST")
        } finally {
            synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }
}
