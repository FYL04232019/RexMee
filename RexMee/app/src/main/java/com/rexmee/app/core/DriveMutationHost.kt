package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** One service-protocol interpreter and bounded one-shot writer. The callers
 * retain their already-approved business plans, consent, conflict checks, gate
 * and FID readback. No public arbitrary operation/payload surface. */
internal object DriveMutationHost {
    const val PLUGIN_REQUIRED = "请从官方目录安装、更新并启用夸克网盘 1.14.0 或更新版本"
    internal fun currentSpec(): DrivePluginSpec? = QuarkShareTransfer.currentSpec()?.takeIf { it.mutations != null }
    internal fun session(guard: () -> Boolean = { true }): DriveMutationSession =
        DriveMutationSession(currentSpec() ?: throw IllegalStateException(PLUGIN_REQUIRED),guard=guard)
}

internal class DriveMutationSession(
    private val spec: DrivePluginSpec,
    private val current: () -> DrivePluginSpec? = DriveMutationHost::currentSpec,
    private val guard: () -> Boolean = { true },
    private val open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
) {
    private val protocol=spec.mutations ?: throw IllegalStateException(DriveMutationHost.PLUGIN_REQUIRED)
    private val metadata=spec.folderListing ?: throw IllegalStateException(DriveMutationHost.PLUGIN_REQUIRED)
    private fun checkCurrent() {
        check(current()==spec && guard()) { "网盘插件已变化或授权已失效，停止写入" }
    }
    /** Observe using the exact descriptor and authorization that submitted the write.
     * Uncertain replies still require the caller's independent directory evidence. */
    fun observe(purpose: DrivePollPurpose, taskId: String?, cookie: String?, ua: String?) {
        if (taskId == null) return
        checkCurrent()
        try {
            DriveTransferSession(spec, current = { current()?.takeIf { guard() } }, open = open)
                .awaitTask(purpose, taskId, cookie, ua, cancelled = { !guard() })
        } catch (e: QuarkTransferError) {
            if (e.reason == QuarkTransferError.Reason.PLUGIN_UNAVAILABLE) throw e
        }
    }

    private fun post(operation:String, payload:JSONObject, cookie:String?, ua:String?):String? {
        checkCurrent()
        check(!cookie.isNullOrBlank() && cookie.length<=16_384 &&
            cookie.none { it=='\r' || it=='\n' } && !ua.isNullOrBlank() && spec.webSession?.accepts(ua) == true) {
            "夸克电脑版登录会话无效"
        }
        val url=protocol.url(operation)
        val endpoint=URI(protocol.endpoints.getValue(operation))
        check(url.protocol=="https" && url.host=="drive-pc.quark.cn" && url.port==-1 &&
            url.userInfo==null && url.ref==null && url.path==endpoint.path) { "网盘写入接口主机不可信" }
        val bytes=payload.toString().toByteArray(Charsets.UTF_8)
        check(bytes.size in 2..4096) { "写入参数超过上限" }
        var conn:HttpsURLConnection?=null
        try {
            conn=open(url).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                connectTimeout=12_000
                readTimeout=12_000
                useCaches=false
                doOutput=true
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Cookie",cookie)
                setRequestProperty("User-Agent",ua)
                setRequestProperty("Origin",metadata.origin)
                setRequestProperty("Referer",metadata.referer)
                setRequestProperty("Accept","application/json")
                setRequestProperty("Content-Type","application/json; charset=utf-8")
                setRequestProperty("Cache-Control","no-store")
            }
            checkCurrent()
            conn.outputStream.use { it.write(bytes) }
            val status = conn.responseCode
            check(spec.webSession?.requiresLogin(status) == false) { "登录会话已失效，请核实现状，不重复提交" }
            check(status==200) { "网盘写入 HTTP 响应不明确，请核实现状，不重复提交" }
            val raw=conn.inputStream.use { input ->
                val result=ByteArrayOutputStream()
                val buffer=ByteArray(4096)
                while(true) {
                    val count=input.read(buffer)
                    if(count<0)break
                    check(result.size()+count<=65_536) { "写入响应超限" }
                    result.write(buffer,0,count)
                }
                result.toString("UTF-8")
            }
            val result=protocol.parseTask(JSONObject(raw),metadata.successCode)
            checkCurrent()
            return result
        } finally { conn?.disconnect() }
    }
    fun create(parent:String,name:String,cookie:String?,ua:String?) =
        post("create",protocol.create(parent,name),cookie,ua)
    fun rename(fid:String,name:String,cookie:String?,ua:String?,sidecar:Boolean=false) =
        post(if(sidecar) "replaceRename" else "rename",protocol.rename(fid,name),cookie,ua)
    fun move(fid:String,target:String,cookie:String?,ua:String?) =
        post("move",protocol.move(fid,target),cookie,ua)
    fun trash(fid:String,cookie:String?,ua:String?) =
        post("trash",protocol.trash(fid),cookie,ua)
}
