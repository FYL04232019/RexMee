package com.rexmee.app.core

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import org.json.JSONArray

/** Read only a selected small sidecar. Never forward the session to a download host. */
internal object QuarkNfoReader {
    fun read(file: ScannedCloudItem, cookie: String?, agent: String?): ByteArray {
        require(!file.folder && file.name.endsWith(".nfo",true) &&
            QuarkDriveBrowser.validFolderId(file.fid) && (file.size ?: 0L) in 1L..524288L)
        require(!cookie.isNullOrBlank() && !agent.isNullOrBlank())
        fun request(url: URL, body: ByteArray?): ByteArray {
            require(url.protocol == "https" && url.port == -1 && url.userInfo == null &&
                url.host.endsWith(".quark.cn"))
            val c = url.openConnection() as HttpsURLConnection
            try {
                c.instanceFollowRedirects = false
                c.useCaches = false
                c.connectTimeout = 12000
                c.readTimeout = 12000
                c.setRequestProperty("User-Agent",agent)
                c.setRequestProperty("Referer","https://pan.quark.cn/")
                if (body != null) {
                    require(url.host == "drive-pc.quark.cn")
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Cookie",cookie)
                    c.setRequestProperty("Content-Type","application/json")
                    c.outputStream.use { it.write(body) }
                }
                check(c.responseCode == 200)
                return c.inputStream.use { input ->
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        check(bytes.size() + n <= 524288)
                        bytes.write(buffer,0,n)
                    }
                    bytes.toByteArray()
                }
            } finally { c.disconnect() }
        }
        try {
            val response = JSONObject(request(
                URL("https://drive-pc.quark.cn/1/clouddrive/file/download?pr=ucpro&fr=pc"),
                JSONObject().put("fids",JSONArray().put(file.fid)).toString().toByteArray()
            ).toString(Charsets.UTF_8))
            check(response.getInt("code") == 0)
            val data = response.getJSONArray("data")
            check(data.length() == 1)
            val item = data.getJSONObject(0)
            check(item.getString("fid") == file.fid && item.getString("file_name") == file.name)
            return request(URL(item.getString("download_url")),null).also {
                check(it.size.toLong() == file.size)
            }
        } catch (_: Exception) {
            error("源 NFO 下载或身份核验失败，未据此识别作品")
        }
    }
}
