package com.rexmee.app.core

import com.rexmee.app.core.plugins.HostDispatchException
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

data class QuarkShareRef(val shareId: String, val passcode: String)
data class QuarkShareEntry(val fid: String, val name: String, val directory: Boolean, val token: String)
data class QuarkSharePage(val entries: List<QuarkShareEntry>, val more: Boolean)
enum class QuarkTransferState { PENDING, RUNNING, DONE, FAILED, UNKNOWN }
data class QuarkTransferTask(val state: QuarkTransferState, val savedIds: List<String>)
class QuarkTransferError(val reason: Reason) : Exception() {
    enum class Reason { LINK, SESSION, LOGIN, PASSWORD, EXPIRED, REJECTED, NETWORK, FORMAT }
}

/** Single-origin PC website integration. No mobile API, redirected cookies or automatic POST retry. */
object QuarkShareTransfer {
    private const val HOST = "drive-pc.quark.cn"
    private const val BASE = "https://drive-pc.quark.cn/1/clouddrive/"
    private val ID = Regex("[A-Za-z0-9_-]{1,128}")
    private val TOKEN = Regex("[A-Za-z0-9._~+/=-]{1,2048}")
    const val PAGE_SIZE = 50
    fun parseLink(raw: String): QuarkShareRef {
        val canonical = try { SharePayloadValidator.quarkShareUrl(raw.trim()) }
            catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.LINK) }
        val uri = URI(canonical)
        val id = uri.path.removePrefix("/s/")
        val rawCode = uri.rawQuery.orEmpty().split("&").firstOrNull {
            it.substringBefore("=").equals("pwd", ignoreCase = true)
        }?.substringAfter("=", "").orEmpty()
        val code = try { java.net.URLDecoder.decode(rawCode, "UTF-8") }
            catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.LINK) }
        if (!ID.matches(id) || (code.isNotEmpty() && !code.matches(Regex("[A-Za-z0-9]{4,8}"))))
            throw QuarkTransferError(QuarkTransferError.Reason.LINK)
        return QuarkShareRef(id, code)
    }
    private fun esc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun endpoint(path: String, q: String = ""): URL {
        require(path in setOf("share/sharepage/token", "share/sharepage/detail",
            "share/sharepage/save", "task"))
        return URL(BASE + path + "?pr=ucpro&fr=pc" + if (q.isBlank()) "" else "&$q")
    }
    private fun request(url: URL, cookie: String?, ua: String?, payload: JSONObject? = null,
                        beforeSubmit: (() -> Unit)? = null): JSONObject {
        if (cookie.isNullOrBlank() || cookie.length > 16384 || cookie.any { it == '\r' || it == '\n' } ||
            ua.isNullOrBlank() || !ua.contains("X11; Linux x86_64"))
            throw QuarkTransferError(QuarkTransferError.Reason.SESSION)
        if (url.protocol != "https" || url.host != HOST || url.port != -1)
            throw QuarkTransferError(QuarkTransferError.Reason.REJECTED)
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = if (payload == null) "GET" else "POST"
                connectTimeout = 12000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (payload != null) {
                beforeSubmit?.invoke()
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = conn.responseCode
            if (status == 401 || status == 403 || status in 300..399)
                throw QuarkTransferError(QuarkTransferError.Reason.LOGIN)
            if (status != 200) throw QuarkTransferError(QuarkTransferError.Reason.REJECTED)
            val response = conn.inputStream.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    if (out.size() + n > 512 * 1024)
                        throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
                    out.write(buf, 0, n)
                }
                try { JSONObject(out.toString("UTF-8")) }
                catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.FORMAT) }
            }
            val code = response.opt("code")?.toString()
            if (code != "0") throw QuarkTransferError(when(code) {
                "41008", "41007" -> QuarkTransferError.Reason.PASSWORD
                "41010", "41012" -> QuarkTransferError.Reason.EXPIRED
                "401", "403" -> QuarkTransferError.Reason.LOGIN
                else -> QuarkTransferError.Reason.REJECTED
            })
            return response
        } catch (e: HostDispatchException) { throw e }
        catch (e: QuarkTransferError) { throw e }
        catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.NETWORK) }
        finally { conn?.disconnect() }
    }

    fun token(ref: QuarkShareRef, cookie: String?, ua: String?): String {
        require(ID.matches(ref.shareId))
        val json = JSONObject().put("pwd_id", ref.shareId).put("passcode", ref.passcode)
            .put("support_visit_limit_private_share", true)
        val t = request(endpoint("share/sharepage/token"), cookie, ua, json)
            .optJSONObject("data")?.optString("stoken").orEmpty()
        if (!TOKEN.matches(t)) throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        return t
    }

    fun list(ref: QuarkShareRef, stoken: String, parent: String, page: Int,
             cookie: String?, ua: String?): QuarkSharePage {
        if (!ID.matches(ref.shareId) || !TOKEN.matches(stoken) ||
            !QuarkDriveBrowser.validFolderId(parent) || page !in 1..1000)
            throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val query = "pwd_id=${esc(ref.shareId)}&stoken=${esc(stoken)}" +
            "&pdir_fid=${esc(parent)}&_page=$page&_size=$PAGE_SIZE&_fetch_total=1&force=0&ver=2"
        val data = request(endpoint("share/sharepage/detail", query), cookie, ua)
            .optJSONObject("data") ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val arr = data.optJSONArray("list") ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val items = ArrayList<QuarkShareEntry>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
            val fid = row.optString("fid")
            val name = row.optString("file_name")
            val token = row.optString("share_fid_token")
            if (!ID.matches(fid) || name.isBlank() || name.length > 1024 || !TOKEN.matches(token))
                throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
            val dir = when(val v = row.opt("dir")) {
                is Boolean -> v
                is Number -> v.toInt() == 1
                is String -> v == "1" || v.equals("true", true)
                else -> false
            }
            items.add(QuarkShareEntry(fid, name, dir, token))
        }
        val total = data.optJSONObject("metadata")?.optInt("_total", -1)
            ?: data.optInt("_total", -1)
        val more = if (items.isEmpty()) false else if (total >= 0) page * PAGE_SIZE < total
            else items.size == PAGE_SIZE
        return QuarkSharePage(items, more && page < 1000)
    }

    /** One selected item; call once only after explicit UI confirmation. */
    fun save(ref: QuarkShareRef, stoken: String, sourceParent: String,
             item: QuarkShareEntry, target: String, cookie: String?, ua: String?,
             beforeSubmit: () -> Unit): String {
        if (!ID.matches(ref.shareId) || !TOKEN.matches(stoken) ||
            !QuarkDriveBrowser.validFolderId(sourceParent) || !QuarkDriveBrowser.validFolderId(target) ||
            !ID.matches(item.fid) || !TOKEN.matches(item.token))
            throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val json = JSONObject()
            .put("fid_list", JSONArray().put(item.fid))
            .put("fid_token_list", JSONArray().put(item.token))
            .put("pwd_id", ref.shareId).put("stoken", stoken)
            .put("pdir_fid", sourceParent).put("to_pdir_fid", target)
            .put("pdir_save_all", false).put("exclude_fids", JSONArray()).put("scene", "link")
        val task = request(endpoint("share/sharepage/save"), cookie, ua, json, beforeSubmit)
            .optJSONObject("data")?.optString("task_id").orEmpty()
        if (!ID.matches(task)) throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        return task
    }


    /** One explicit tap saves all observed top-level entries in one POST, never to root. */
    fun saveBatch(ref: QuarkShareRef, stoken: String, sourceParent: String,
                  items: List<QuarkShareEntry>, target: String, cookie: String?, ua: String?,
                  beforeSubmit: () -> Unit): String {
        if (!ID.matches(ref.shareId) || !TOKEN.matches(stoken) ||
            !QuarkDriveBrowser.validFolderId(sourceParent) ||
            !QuarkDriveBrowser.validFolderId(target) || target == "0" ||
            items.isEmpty() || items.size > 200 ||
            items.map { it.fid }.distinct().size != items.size ||
            items.any { !ID.matches(it.fid) || !TOKEN.matches(it.token) })
            throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val ids = JSONArray()
        val tokens = JSONArray()
        items.forEach { ids.put(it.fid); tokens.put(it.token) }
        val json = JSONObject()
            .put("fid_list", ids).put("fid_token_list", tokens)
            .put("pwd_id", ref.shareId).put("stoken", stoken)
            .put("pdir_fid", sourceParent).put("to_pdir_fid", target)
            .put("pdir_save_all", false).put("exclude_fids", JSONArray())
            .put("scene", "link")
        val task = request(endpoint("share/sharepage/save"), cookie, ua, json, beforeSubmit)
            .optJSONObject("data")?.optString("task_id").orEmpty()
        if (!ID.matches(task)) throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        return task
    }

    /** Confirm all returned new top-level IDs in destination, not filename matches. */
    fun verifyBatch(target: String, expectedCount: Int, fids: List<String>,
                    cookie: String?, ua: String?): Boolean {
        if (!QuarkDriveBrowser.validFolderId(target) || target == "0" ||
            expectedCount !in 1..200 || fids.size != expectedCount ||
            fids.any { !ID.matches(it) } || fids.distinct().size != expectedCount) return false
        val wanted = fids.toSet()
        val found = HashSet<String>()
        for (page in 1..1000) {
            val result = QuarkDriveBrowser.listFolder(target, page, cookie, ua)
            if (result.status != QuarkWebReadStatus.VERIFIED_READ) return false
            result.entries.forEach { if (it.fid in wanted) found.add(it.fid) }
            if (found.size == wanted.size) return true
            if (!result.hasMore) break
        }
        return false
    }

    fun task(taskId: String, cookie: String?, ua: String?): QuarkTransferTask {
        if (!ID.matches(taskId)) throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val data = request(endpoint("task", "task_id=${esc(taskId)}&retry_index=0"), cookie, ua)
            .optJSONObject("data") ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val state = when(data.optInt("status", -1)) {
            0 -> QuarkTransferState.PENDING
            1 -> QuarkTransferState.RUNNING
            2 -> QuarkTransferState.DONE
            3 -> QuarkTransferState.FAILED
            else -> QuarkTransferState.UNKNOWN
        }
        val saved = data.optJSONObject("save_as")?.optJSONArray("save_as_select_top_fids")
        val ids = ArrayList<String>()
        if (saved != null) for (i in 0 until saved.length()) {
            val fid = saved.optString(i)
            if (ID.matches(fid)) ids.add(fid)
        }
        return QuarkTransferTask(state, ids)
    }

    /** Never accept a filename-only match: it could have existed before the transfer. */
    fun verify(target: String, expectedName: String, fids: List<String>, cookie: String?, ua: String?): Boolean {
        val ids = fids.filter(ID::matches).toSet()
        if (ids.isEmpty()) return false
        for (page in 1..10) {
            val result = QuarkDriveBrowser.listFolder(target, page, cookie, ua)
            if (result.status != QuarkWebReadStatus.VERIFIED_READ) return false
            if (result.entries.any { it.fid in ids && it.name == expectedName }) return true
            if (!result.hasMore) return false
        }
        return false
    }
}
