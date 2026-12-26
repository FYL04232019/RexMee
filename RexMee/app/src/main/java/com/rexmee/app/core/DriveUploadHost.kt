package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HttpsURLConnection

internal object DriveUploadHost {
    const val PLUGIN_REQUIRED = "请从官方目录安装、更新并启用支持上传的夸克网盘 1.14.0 或更新版本"
    fun currentSpec() = DriveMutationHost.currentSpec()?.takeIf {
        it.upload != null && DrivePluginCapability.SIDECAR_WRITE in it.capabilities
    }
    fun requireSpec() = currentSpec() ?: error(PLUGIN_REQUIRED)
}

internal class OssRejected(val httpStatus: Int, val ossCode: String) :
    IllegalStateException("OSS HTTP $httpStatus ($ossCode)；不重复上传")

/** One authorized in-memory payload. Both transports are non-redirecting,
 * fixed-length and single-shot. No credentials belong to the recipe bindings. */
internal class DriveUploadSession(
    private val spec: DrivePluginSpec,
    private val guard: () -> Boolean,
    private val current: () -> DrivePluginSpec? = DriveUploadHost::currentSpec,
    private val open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    private val protocol = spec.upload ?: error(DriveUploadHost.PLUGIN_REQUIRED)
    private val storage = protocol.storage
    private val metadata = requireNotNull(spec.folderListing)
    private fun checkCurrent() {
        check(guard() && current() == spec) { "网盘插件或授权已变化，停止上传" }
    }
    private fun digest(algorithm: String, data: ByteArray) = MessageDigest.getInstance(algorithm).digest(data)
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun base64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun date() = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("GMT")
    }.format(Date())

    private fun <T> send(url: URL, method: String, headers: Map<String,String>, bytes: ByteArray,
                         timeout: Int, read: (HttpsURLConnection) -> T): T {
        checkCurrent()
        require(url.protocol == "https" && url.port == -1 && url.userInfo == null && url.ref == null)
        require(headers.values.all { it.none(Char::isISOControl) })
        val conn = open(url)
        try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = method
            conn.useCaches = false
            conn.doOutput = true
            conn.connectTimeout = 12_000
            conn.readTimeout = timeout
            conn.setFixedLengthStreamingMode(bytes.size)
            headers.forEach { (key, value) -> conn.setRequestProperty(key, value) }
            checkCurrent()
            conn.outputStream.use { it.write(bytes) }
            val result = read(conn)
            checkCurrent()
            return result
        } finally { conn.disconnect() }
    }

    private fun service(operation: String, values: Map<String,Any>, cookie: String, agent: String): Map<String,Any> {
        val request = protocol.requests.getValue(operation)
        val url = URL(request.url)
        require(url.host == "drive-pc.quark.cn")
        val bytes = request.payload(values).toString().toByteArray()
        require(bytes.size in 2..8192)
        val headers = mapOf("Cookie" to cookie, "User-Agent" to agent, "Origin" to metadata.origin,
            "Referer" to metadata.referer, "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json")
        return send(url, "POST", headers, bytes, 25_000) { conn ->
            val status = conn.responseCode
            check(spec.webSession?.requiresLogin(status) == false) { "登录会话已失效，请核实上传结果" }
            check(status == 200) { "上传接口响应不明确" }
            val raw = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    check(raw.size() + n <= 256 * 1024) { "上传接口响应超过上限" }
                    raw.write(chunk, 0, n)
                }
            }
            val json = JSONObject(raw.toString("UTF-8"))
            check(json.opt(protocol.status)?.toString() == protocol.success) { "上传接口未确认" }
            request.extract(json)
        }
    }

    private fun trustedOssHost(host: String, bucket: String): Boolean =
        Regex("^[a-z0-9-]{2,80}$").matches(bucket) &&
            (Regex("^" + Regex.escape(bucket) +
                "\\.oss-[a-z0-9-]+\\.aliyuncs\\.com$").matches(host) ||
             Regex("^" + Regex.escape(bucket) +
                "\\.(?:[a-z0-9-]+\\.)?pds\\.quark\\.cn$").matches(host))

    private fun storageHost(values: Map<String,Any>, bucket: String): String {
        val supplied = (values["host"] ?: "") as String
        val region = (values["region"] ?: storage.region) as String
        require(region.matches(Regex("oss-[a-z0-9-]{2,80}")))
        val host = if (supplied.isNotEmpty()) {
            // A returned origin is only a host hint. Always rebuild as HTTPS.
            val uri = URI(if ("://" in supplied) supplied else "https://$supplied")
            require(uri.scheme in setOf("https","http") && uri.host != null && uri.rawAuthority == uri.host &&
                uri.rawPath in setOf("", "/") && uri.rawQuery == null && uri.rawFragment == null)
            val candidate = uri.host.lowercase(Locale.ROOT)
            if (candidate.startsWith("$bucket.")) candidate else "$bucket.$candidate"
        } else DriveUploadProtocol.render(storage.fallback, mapOf("bucket" to bucket, "region" to region))
        require(trustedOssHost(host, bucket)) { "上传地址不可信" }
        val family = when {
            host.endsWith(".pds.quark.cn") -> "quark-pds"
            supplied.isNotEmpty() -> "supplied-aliyun"
            else -> "fallback-region"
        }
        RexMeeDiagnostics.record("scrape-upload", "oss-endpoint", "family=$family")
        return host
    }

    private fun store(operation: String, bytes: ByteArray, mime: String, index: Int?,
                      values: Map<String,Any>, cookie: String, agent: String): String? {
        val write = storage.writes.getValue(operation)
        val bucket = values.getValue("bucket") as String
        val key = values.getValue("key") as String
        val host = values.getValue("destination") as String
        require(trustedOssHost(host, bucket))
        val query = DriveUploadProtocol.render(write.query,
            mapOf("upload" to values.getValue("upload") as String, "index" to index.toString()))
        val url = URL("https://$host/$key?$query")
        require(url.host == host && url.path == "/$key" && url.query == query)
        val fields = mutableMapOf("method" to write.method, "bucket" to bucket, "key" to key, "query" to query,
            "mime" to DriveUploadProtocol.render(write.mime, mapOf("mime" to mime)),
            "digest" to base64(digest("MD5", bytes)), "date" to date(), "agent" to storage.agent)
        if (index == null) values["callback"]?.let {
            fields["callback"] = base64((it as JSONObject).toString().toByteArray())
        }
        fields["headers"] = storage.signed.filter { it in fields }.joinToString("") {
            storage.headers.getValue(it) + ":" + fields.getValue(it) + "\n"
        }
        val signature = DriveUploadProtocol.render(storage.signature, fields)
        val authorization = service(write.authorize, values + ("signature" to signature), cookie, agent)
            .getValue("authorization") as String
        require(authorization.isNotBlank() && authorization.length <= 4096)
        fields["authorization"] = authorization
        val headers = storage.headers.filterKeys { it in fields }.entries.associate { it.value to fields.getValue(it.key) }
        return send(url, write.method, headers, bytes, 60_000) { conn ->
            val response = conn.responseCode
            if (response !in 200..299) {
                val code = try {
                    val text = conn.errorStream?.use { stream ->
                        val raw = ByteArray(4096)
                        val count = stream.read(raw)
                        if (count > 0) String(raw, 0, count, Charsets.UTF_8) else ""
                    }.orEmpty()
                    QuarkScrapeAssetUploader.safeOssErrorCode(text)
                } catch (_: Exception) { "unreported" }
                throw OssRejected(response, code)
            }
            if (index != null) conn.getHeaderField(storage.tag) else null
        }
    }

    fun execute(parent: String, name: String, data: ByteArray, mime: String, cookie: String?, agent: String?,
                record: JSONObject) {
        checkCurrent()
        require(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            !agent.isNullOrBlank() && spec.webSession?.accepts(agent) == true)
        require(data.size in 1..15 * 1024 * 1024 && QuarkDriveBrowser.validFolderId(parent) && parent != "0" &&
            name.isNotBlank() && name.length <= 255 && name.none { it == '/' || it == '\\' || it.isISOControl() })
        val values = mutableMapOf<String,Any>("parent" to parent, "name" to name, "size" to data.size,
            "mime" to mime, "now" to System.currentTimeMillis(), "md5Hex" to hex(digest("MD5",data)),
            "sha1Hex" to hex(digest("SHA-1",data)))
        val rows = StringBuilder()
        for (op in protocol.steps) {
            checkCurrent()
            val condition = protocol.skipIf[op]
            if (condition != null && values.getValue(condition) == true) continue
            if (op in protocol.requests) values.putAll(service(op, values, cookie, agent))
            when (op) {
                "prepare" -> {
                    val task = values.getValue("task") as String
                    val key = values.getValue("key") as String
                    require(task.isNotBlank() && task.length <= 500 && task.none(Char::isISOControl))
                    require(key.matches(Regex("[a-zA-Z0-9_./-]{2,512}")) &&
                        key.split('/').none { it in setOf("", ".", "..") })
                    require((values.getValue("upload") as String).matches(Regex("[a-zA-Z0-9_.~+/=-]{1,500}")))
                    values["destination"] = storageHost(values, values.getValue("bucket") as String)
                    val fileId = values["provisional"] as? String
                    if (fileId != null && QuarkDriveBrowser.validFolderId(fileId)) record.put("pre_fid", fileId)
                    record.put("stage", "pre_accepted")
                }
                "probe" -> {
                    check(values["instant"] is Boolean) { "哈希响应不明确" }
                    if (values["instant"] == true) record.put("stage", "hash_accepted")
                }
                "parts" -> {
                    val chunk = (values["chunk"] ?: storage.chunk).toString().toInt().coerceIn(65536, 8388608)
                    for ((i, offset) in (data.indices step chunk).withIndex()) {
                        val part = data.copyOfRange(offset, minOf(offset + chunk, data.size))
                        val tag = requireNotNull(store(op, part, mime, i + 1, values, cookie, agent))
                        require(tag.matches(Regex("\"[a-fA-F0-9-]{8,100}\"|[a-fA-F0-9-]{8,100}")))
                        rows.append(DriveUploadProtocol.render(storage.row, mapOf(
                            "index" to (i + 1).toString(), "tag" to tag.trim('"'))))
                    }
                }
                "assemble" -> {
                    val xml = DriveUploadProtocol.render(storage.envelope, mapOf("rows" to rows.toString()))
                    store(op, xml.toByteArray(), mime, null, values, cookie, agent)
                    record.put("stage", "oss_accepted")
                }
                "confirm" -> {
                    val finalId = values["identity"]
                    if (finalId != null) {
                        if (finalId !is String || finalId == "0" || !QuarkDriveBrowser.validFolderId(finalId)) {
                            record.put("invalidIdentity", true)
                            error("完成响应中的文件身份无效")
                        }
                        record.put("fid", finalId)
                    }
                    check(values["accepted"] == true) { "网盘尚未确认完成" }
                    record.put("stage", "finish_accepted")
                }
            }
        }
    }
}
