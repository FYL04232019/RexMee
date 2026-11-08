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

    private fun digest(algorithm: String, bytes: ByteArray): ByteArray =
        MessageDigest.getInstance(algorithm).digest(bytes)
    private fun hex(bytes: ByteArray): String = bytes.joinToString("") {
        "%02x".format(it.toInt() and 0xff)
    }
    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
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
            Regex("^[a-z0-9-]+\\.oss-[a-z0-9-]+\\.aliyuncs\\.com$").matches(url.host))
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
            check(response in 200..299) { "OSS 未确认文件分片，保留核验锁" }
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
    private fun verify(ctx: Context, record: JSONObject,
                       cookie: String?, agent: String?): ScrapeUploadResult {
        return try {
            val media = snapshot(cookie, agent)
            check(media.rootFid == record.getString("root"))
            val matches = media.entries.filter { it.parentFid == record.getString("parent") &&
                it.path == record.getString("path") &&
                it.name == record.getString("name") && !it.folder &&
                it.size == record.getLong("size") &&
                (record.optString("fid").isBlank() ||
                    it.fid == record.optString("fid")) }
            check(matches.size == 1) { "尚未在网盘 GET 中核实唯一同名同大小文件" }
            check(prefs(ctx).edit().remove(PENDING).commit())
            ScrapeUploadResult(true, "云端已核实：" + record.getString("name"))
        } catch (e: Exception) {
            ScrapeUploadResult(false, (e.message ?: "未完成核验") +
                "；保留上传记录，不重复创建；在整理恢复中只读核对")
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
        if (data.isEmpty() || data.size > 15 * 1024 * 1024 ||
            name !in setOf("movie.nfo", "poster.jpg", "poster.png",
                "poster.webp", "fanart.jpg", "fanart.png", "fanart.webp") ||
            mime !in setOf("application/xml", "image/jpeg", "image/png", "image/webp"))
            return ScrapeUploadResult(false, "刮削文件不符合限定格式")
        if (!area.complete || area.name != "Media" || !folder.folder ||
            area.entries.count { it == folder } != 1 ||
            !folder.path.startsWith(MediaDirectoryRules.MOVIES + "/") ||
            area.entries.any { it.parentFid == folder.fid &&
                it.name.equals(name, ignoreCase = true) })
            return ScrapeUploadResult(false, "目标作品目录不存在或已有同名资料")
        val fresh = try { snapshot(cookie, agent) } catch (e: Exception) {
            return ScrapeUploadResult(false, "Media 无法完整核对：" + e.message)
        }
        if (fresh.rootFid != area.rootFid || fresh.entries != area.entries)
            return ScrapeUploadResult(false, "网盘状态已变化，请重新扫描")
        val record = JSONObject().put("root", area.rootFid)
            .put("parent", folder.fid).put("name", name)
            .put("path", folder.path + "/" + name)
            .put("size", data.size).put("startedAt", System.currentTimeMillis())
        synchronized(QuarkMoveGate.monitor) {
            if (QuarkMoveGate.active || hasPending(ctx) ||
                QuarkMediaMaintainer.hasPending(ctx))
                return ScrapeUploadResult(false, "有另一项网盘写入正在执行")
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, record.toString()).commit()) {
                QuarkMoveGate.active = false
                return ScrapeUploadResult(false, "无法持久化防重记录")
            }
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
            val ossUrl = URL("https://$bucket.$region.aliyuncs.com/$objectKey")
            val fileId = info.optString("fid")
            if (QuarkDriveBrowser.validFolderId(fileId))
                record.put("fid", fileId)
            record.put("task_id", task)
            check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            val fast = quark("update/hash", JSONObject().put("task_id", task)
                .put("md5", hex(digest("MD5", data)))
                .put("sha1", hex(digest("SHA-1", data))), cookie, agent)
                .optJSONObject("data")?.optBoolean("finish") == true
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
            }
            val finish = quark("upload/finish", JSONObject()
                .put("task_id", task).put("obj_key", objectKey), cookie, agent)
                .optJSONObject("data") ?: throw IllegalStateException("完成上传没有返回状态")
            check(finish.optBoolean("finish")) { "夸克尚未确认上传完成" }
            val finalId = finish.optString("fid")
            if (QuarkDriveBrowser.validFolderId(finalId)) {
                record.put("fid", finalId)
                check(prefs(ctx).edit().putString(PENDING, record.toString()).commit())
            }
            for (attempt in 0..2) {
                val verified = verify(ctx, record, cookie, agent)
                if (verified.verified) return verified
                if (attempt < 2) Thread.sleep(800)
            }
            return ScrapeUploadResult(false, "上传返回成功，但尚未在云端读取到文件；保留核验记录")
        } catch (e: Exception) {
            return ScrapeUploadResult(false, "上传未能核实：" +
                (e.message ?: "网络或接口响应不确定") + "；保留防重锁，不重复 POST")
        } finally {
            synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }
}
