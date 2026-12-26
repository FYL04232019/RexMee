package com.rexmee.app.core

import com.rexmee.app.core.plugins.HostDispatchException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class QuarkShareRef(val shareId: String, val passcode: String)
data class QuarkShareEntry(val fid: String, val name: String, val directory: Boolean, val token: String)
data class QuarkSharePage(val entries: List<QuarkShareEntry>, val more: Boolean)
enum class QuarkTransferState { PENDING, RUNNING, DONE, FAILED, UNKNOWN }
data class QuarkTransferTask(val state: QuarkTransferState, val savedIds: List<String>)
class QuarkTransferError(val reason: Reason) : Exception() {
    enum class Reason { LINK, SESSION, LOGIN, PASSWORD, EXPIRED, REJECTED, NETWORK, FORMAT, PLUGIN_UNAVAILABLE }
}

/** Host-side public share link safety and destination evidence. */
object QuarkShareTransfer {
    const val PLUGIN_REQUIRED = "请从官方目录安装、更新并启用夸克网盘 1.11.0 或更新版本"
    private val ID = Regex("[A-Za-z0-9_-]{1,128}")
    internal fun currentSpec(): DrivePluginSpec? = QuarkDriveBrowser.currentSpec()?.takeIf {
        DrivePluginCapability.SHARE_TRANSFER in it.capabilities && it.shareTransfer != null
    }
    internal fun requireTaskProtocol(): DrivePluginSpec =
        currentSpec() ?: throw IllegalStateException(PLUGIN_REQUIRED)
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

    /** Common async status for existing authorized mutations. Never retries a write. */
    fun task(taskId: String, cookie: String?, ua: String?): QuarkTransferTask {
        val spec = currentSpec() ?: throw QuarkTransferError(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE)
        return DriveTransferSession(spec).task(taskId, cookie, ua)
    }

    /** Confirm all returned new top-level IDs in destination, not filename matches. */
    fun verifyBatch(target: String, expectedCount: Int, fids: List<String>,
                    cookie: String?, ua: String?, current: () -> Unit = {}): Boolean {
        if (!QuarkDriveBrowser.validFolderId(target) || target == "0" ||
            expectedCount !in 1..200 || fids.size != expectedCount ||
            fids.any { !ID.matches(it) } || fids.distinct().size != expectedCount) return false
        val wanted = fids.toSet()
        val found = HashSet<String>()
        for (page in 1..1000) {
            current()
            val result = QuarkDriveBrowser.listFolder(target, page, cookie, ua)
            current()
            if (result.status != QuarkWebReadStatus.VERIFIED_READ) return false
            result.entries.forEach { if (it.fid in wanted) found.add(it.fid) }
            if (found.size == wanted.size) return true
            if (!result.hasMore) break
        }
        return false
    }

    /** Never accept a filename-only match: it could have existed before the transfer. */
    fun verify(target: String, expectedName: String, fids: List<String>, cookie: String?, ua: String?, current: () -> Unit = {}): Boolean {
        val ids = fids.filter(ID::matches).toSet()
        if (ids.isEmpty()) return false
        for (page in 1..10) {
            current()
            val result = QuarkDriveBrowser.listFolder(target, page, cookie, ua)
            current()
            if (result.status != QuarkWebReadStatus.VERIFIED_READ) return false
            if (result.entries.any { it.fid in ids && it.name == expectedName }) return true
            if (!result.hasMore) return false
        }
        return false
    }
}

/** Shared bounded transport and typed operation execution, pinned to one
 * verified installed descriptor. The confirmed save callback runs just before
 * any request bytes are emitted; no automatic retries or redirects. */
internal class DriveTransferSession(
    private val spec: DrivePluginSpec,
    private val current: () -> DrivePluginSpec? = QuarkShareTransfer::currentSpec,
    private val open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    private val protocol = spec.shareTransfer ?: throw QuarkTransferError(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE)
    private val metadata = spec.folderListing ?: throw QuarkTransferError(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE)
    private val ID = Regex("[A-Za-z0-9_-]{1,128}")
    private val TOKEN = Regex("[A-Za-z0-9._~+/=-]{1,2048}")
    private fun need(condition: Boolean) {
        if (!condition) throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
    }
    private fun checkCurrent() {
        if (current() != spec) throw QuarkTransferError(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE)
    }
    private fun request(operation: String, url: URL, cookie: String?, ua: String?, payload: JSONObject? = null,
                        beforeSubmit: (() -> Unit)? = null): JSONObject {
        checkCurrent()
        if (cookie.isNullOrBlank() || cookie.length > 16384 || cookie.any { it == '\r' || it == '\n' } ||
            ua.isNullOrBlank() || !ua.contains("X11; Linux x86_64"))
            throw QuarkTransferError(QuarkTransferError.Reason.SESSION)
        val endpoint = URI(protocol.endpoints.getValue(operation))
        if (url.protocol != "https" || url.host != "drive-pc.quark.cn" || url.port != -1 ||
            url.userInfo != null || url.ref != null || url.path != endpoint.path ||
            (payload != null) != (operation in setOf("token","save")) ||
            (operation=="save" && beforeSubmit==null))
            throw QuarkTransferError(QuarkTransferError.Reason.REJECTED)
        val body = payload?.toString()?.toByteArray(Charsets.UTF_8)
        need(body == null || body.size <= 512 * 1024)
        var conn: HttpsURLConnection? = null
        try {
            conn = open(url).apply {
                instanceFollowRedirects = false
                requestMethod = if (payload == null) "GET" else "POST"
                connectTimeout = 12000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Origin", metadata.origin)
                setRequestProperty("Referer", metadata.referer)
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setFixedLengthStreamingMode(body.size)
                }
            }
            checkCurrent()
            if (body != null) {
                beforeSubmit?.invoke()
                checkCurrent()
                conn.outputStream.use { it.write(body) }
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
            checkCurrent()
            val code = response.opt(protocol.field("code"))?.toString()
            if (code != metadata.successCode) throw QuarkTransferError(when (code) {
                in protocol.passwordCodes -> QuarkTransferError.Reason.PASSWORD
                in protocol.expiredCodes -> QuarkTransferError.Reason.EXPIRED
                in metadata.loginCodes -> QuarkTransferError.Reason.LOGIN
                else -> QuarkTransferError.Reason.REJECTED
            })
            return response
        } catch (e: HostDispatchException) { throw e }
        catch (e: QuarkTransferError) { throw e }
        catch (_: Exception) { throw QuarkTransferError(QuarkTransferError.Reason.NETWORK) }
        finally { conn?.disconnect() }
    }
    fun token(ref: QuarkShareRef, cookie: String?, ua: String?): String {
        need(ID.matches(ref.shareId) && (ref.passcode.isEmpty() || ref.passcode.matches(Regex("[A-Za-z0-9]{4,8}"))))
        val response = request("token",protocol.url("token"),cookie,ua,protocol.tokenBody(ref))
        val t = protocol.data(response).optString(protocol.field("shareToken"))
        need(TOKEN.matches(t))
        checkCurrent()
        return t
    }
    fun list(ref: QuarkShareRef, stoken: String, parent: String, page: Int,
             cookie: String?, ua: String?): QuarkSharePage {
        need(ID.matches(ref.shareId) && TOKEN.matches(stoken) &&
            QuarkDriveBrowser.validFolderId(parent) && page in 1..protocol.maxPage)
        val url = protocol.url("detail",mapOf("{share}" to ref.shareId,"{token}" to stoken,
            "{parent}" to parent,"{page}" to page.toString(),"{size}" to protocol.pageSize.toString()))
        val data=protocol.data(request("detail",url,cookie,ua))
        val arr=data.optJSONArray(protocol.field("rows")) ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
        val items=ArrayList<QuarkShareEntry>()
        for (i in 0 until arr.length()) {
            val row=arr.optJSONObject(i) ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
            val fid=row.optString(protocol.field("id"));val name=row.optString(protocol.field("name"))
            val token=row.optString(protocol.field("itemToken"))
            need(ID.matches(fid) && name.isNotBlank() && name.length<=1024 && TOKEN.matches(token))
            val dir=row.opt(protocol.field("directory"))?.toString()?.lowercase() in metadata.directoryTrue
            items.add(QuarkShareEntry(fid,name,dir,token))
        }
        val total=data.optJSONObject(protocol.field("metadata"))?.optInt(protocol.field("total"),-1)
            ?: data.optInt(protocol.field("total"),-1)
        val more=if(items.isEmpty()) false else if(total>=0) page*protocol.pageSize<total else items.size==protocol.pageSize
        checkCurrent()
        return QuarkSharePage(items,more && page<protocol.maxPage)
    }
    /** Exact selected item(s), one POST only. Batch never writes to root. */
    fun save(ref: QuarkShareRef, stoken: String, sourceParent: String, items: List<QuarkShareEntry>,
             target: String, cookie: String?, ua: String?, batch: Boolean, beforeSubmit: () -> Unit): String {
        need(ID.matches(ref.shareId) && TOKEN.matches(stoken) &&
            QuarkDriveBrowser.validFolderId(sourceParent) && QuarkDriveBrowser.validFolderId(target) &&
            (!batch || target != "0") && items.isNotEmpty() && items.size<=protocol.maxBatch &&
            (batch || items.size==1) && items.map { it.fid }.distinct().size==items.size &&
            items.all { ID.matches(it.fid) && TOKEN.matches(it.token) })
        val response=request("save",protocol.url("save"),cookie,ua,
            protocol.saveBody(ref,stoken,sourceParent,items,target),beforeSubmit)
        val task=protocol.data(response).optString(protocol.field("taskId"))
        need(ID.matches(task))
        checkCurrent()
        return task
    }
    fun task(taskId: String, cookie: String?, ua: String?): QuarkTransferTask {
        need(ID.matches(taskId))
        val data=protocol.data(request("task",protocol.url("task",mapOf("{task}" to taskId)),cookie,ua))
        val state=data.opt(protocol.field("taskState"))?.toString()?.let { protocol.taskStates[it] } ?: QuarkTransferState.UNKNOWN
        val saved=data.optJSONObject(protocol.field("saveResult"))?.optJSONArray(protocol.field("savedIds"))
        val ids=ArrayList<String>()
        if(saved!=null) for(i in 0 until saved.length()) {
            val fid=saved.optString(i)
            if(ID.matches(fid)) ids.add(fid)
        }
        checkCurrent()
        return QuarkTransferTask(state,ids)
    }
}
