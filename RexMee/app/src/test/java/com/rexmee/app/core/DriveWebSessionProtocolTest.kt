package com.rexmee.app.core

import com.rexmee.app.ui.DriveWebCredentials
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.security.cert.Certificate
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

internal const val DESKTOP_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.7339.0 Safari/537.36"

class DriveWebSessionProtocolTest {
    private val manifest = ZipFile(File("../../plugins/drives/Quark.rxp")).use {
        JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText())
    }
    private fun web() = JSONObject(manifest.getJSONObject("webSession").toString())
    private fun spec(json: JSONObject = web()) = DrivePluginSpec("quark",manifest.getString("name"),
        manifest.getString("version"),manifest.getString("baseUrl"), DrivePluginCapability.entries.toSet(),
        manifest.getInt("folderPageSize"), manifest.getInt("searchPageSize"),
        DriveFolderProtocol.parse(manifest.getJSONObject("folderListing")),
        DriveSearchProtocol.parse(manifest.getJSONObject("cloudSearch")),
        DriveTransferProtocol.parse(manifest.getJSONObject("shareTransfer")),
        DriveMutationProtocol.parse(manifest.getJSONObject("mutations")),
        DriveUploadProtocol.parse(manifest.getJSONObject("upload")), DriveWebSessionProtocol.parse(json))

    private class Reply(url: URL, val body: String, val http: Int = 200,
                        val read: () -> Unit = {}) : HttpsURLConnection(url) {
        var closed = false
        val output = ByteArrayOutputStream()
        override fun getResponseCode() = http
        override fun getInputStream() = body.byteInputStream().also { read() }
        override fun getOutputStream() = output
        override fun usingProxy() = false
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun getCipherSuite() = "fake"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }

    @Test fun onlyVerifiedDesktopOriginCanAcquireTheApiCookie() {
        val installed = spec()
        var active: DrivePluginSpec? = installed
        val web = requireNotNull(installed.webSession)
        val mobile = "Mozilla/5.0 (Android) Chrome/140.0.7339.0 Mobile"
        val calls = mutableListOf<String>()
        fun capture(ua: String, change: Boolean = false) =
            DriveWebCredentials.resolve(installed, { active }, { ua }) {
                calls.add(it)
                if (change) active = null
                "synthetic"
            }
        assertEquals(DESKTOP_AGENT, web.desktopBrowserUserAgent(mobile))
        assertFalse(web.accepts(mobile))
        assertFalse(web.accepts("$DESKTOP_AGENT\r\nInjected: x"))
        assertNull(capture("unknown").cookie)
        assertTrue(calls.isEmpty())
        assertEquals("synthetic",capture(mobile).cookie)
        assertNull(capture(mobile,true).cookie)
        assertNull(capture(mobile).cookie)
        assertEquals(List(2) { "https://drive-pc.quark.cn/" }, calls)
        assertTrue(web.permits(web.loginUrl))
        assertTrue(web.permits("https://pan.quark.cn/list#/list/all"))
        assertTrue(web.permits("https://www.pan.quark.cn/"))
        for (url in listOf("http://pan.quark.cn/", "https://pan.quark.cn:443/", "https://a@pan.quark.cn/",
            "https://pan.quark.cn.evil.test/", "https://drive-pc.quark.cn/", "javascript:void(0)",
            "https://pan.quark.cn/#/m/list", "https://pan.quark.cn/%6dobile/", "https://pan.quark.cn/?device=mobile",
            "https://www.pan.quark.cn/#h5/", "https://pan.quark.cn/?from=h5")) assertFalse(url,web.permits(url))
        assertTrue(web.isBlockedMobileUrl("https://h5.sm.cn/blm/mobile-entry-97/"))
        assertTrue(web.isBlockedMobileUrl("https://m.pan.quark.cn/"))
        assertEquals(QuarkShareRef("example","Ab12"),web.parseLink("https://pan.quark.cn/s/example?PWD=Ab%31%32"))
        assertEquals(QuarkShareRef("example",""),web.parseLink("https://pan.quark.cn/s/example"))
        for (bad in listOf("https://evil.test/s/example","https://pan.quark.cn/s/example?pwd=x",
            "https://pan.quark.cn/s/example?pwd=a%0A12","https://user@pan.quark.cn/s/example"))
            assertThrows(QuarkTransferError::class.java) { web.parseLink(bad) }
    }

    @Test fun noUnboundedOrExecutableSessionAndNoHostOverride() {
        fun reject(change: (JSONObject) -> Unit) {
            assertThrows(IllegalArgumentException::class.java) { spec(web().also(change)) }
        }
        reject { it.put("loginUrl","https://evil.test/") }
        reject { it.put("cookieOrigin","https://pan.quark.cn/") }
        reject { it.put("desktopAgent","Mobile {version}") }
        reject { it.put("script","test") }
        reject { it.put("version",2) }
        reject { it.put("probeFolder","x") }
        reject { it.getJSONObject("polling").getJSONObject("move").put("delayMs",0) }
        reject { it.getJSONObject("polling").getJSONObject("transfer").put("attempts",19) }
        reject { it.getJSONObject("polling").remove("cleanup") }
        reject { it.getJSONObject("shareLink").put("minLength",1) }
    }

    @Test fun probeUsesOneDeclaredListingAndCannotTurnRedirectOrStaleResultIntoSuccess() {
        val installed = spec(web().apply { getJSONArray("loginHttp").put(419) })
        var active: DrivePluginSpec? = installed
        val calls = mutableListOf<Reply>()
        val ok = """{"code":0,"data":{"list":[]}}"""
        fun probe(body: String = ok, http: Int = 200, ua: String = DESKTOP_AGENT, read: () -> Unit = {}) =
            QuarkDriveBrowser.probe("synthetic",ua,installed,{ active }) { url ->
                Reply(url,body,http,read).also { calls.add(it) }
            }.status
        assertEquals(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE,probe(ua="Mobile"))
        assertTrue(calls.isEmpty())
        assertEquals(QuarkWebReadStatus.VERIFIED_READ,probe())
        val request = calls.single()
        assertEquals("GET",request.requestMethod)
        assertEquals("synthetic",request.getRequestProperty("Cookie"))
        assertEquals("drive-pc.quark.cn",request.getURL().host)
        assertEquals("/1/clouddrive/file/sort",request.getURL().path)
        assertTrue(request.getURL().query.contains("pdir_fid=0"))
        assertTrue(request.getURL().query.contains("_size=20"))
        for (http in listOf(302,401,403,419)) assertEquals(QuarkWebReadStatus.LOGIN_REQUIRED,probe(http=http))
        assertEquals(QuarkWebReadStatus.LOGIN_REQUIRED,probe("""{"code":401}"""))
        assertEquals(QuarkWebReadStatus.UNEXPECTED_RESPONSE,probe("""{"code":0}"""))
        assertEquals(QuarkWebReadStatus.HTTP_FAILURE,probe(http=500))
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE,probe { active = installed.copy(version="1.15.0") })
        val count = calls.size
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE,probe())
        assertEquals(count,calls.size)
        assertTrue(calls.all { !it.instanceFollowRedirects && it.closed })
    }

    @Test fun pollingHonorsRecipeTerminalStatesRevocationAndCancellation() {
        val installed = spec(web().apply {
            getJSONObject("polling").getJSONObject("transfer").put("attempts",3).put("delayMs",380)
        })
        var active: DrivePluginSpec? = installed
        val calls = mutableListOf<Reply>()
        val states = ArrayDeque<Int>()
        val waits = mutableListOf<Long>()
        val session = DriveTransferSession(installed, { active }) { url ->
            assertEquals("/1/clouddrive/task",url.path)
            val state = states.removeFirst()
            Reply(url,"""{"code":0,"data":{"status":$state,"save_as":{"save_as_select_top_fids":["id"]}}}""")
                .also { calls.add(it) }
        }
        fun run(vararg values: Int, purpose: DrivePollPurpose = DrivePollPurpose.TRANSFER,
                cancelled: () -> Boolean = { false }, pause: (Long) -> Unit = { waits.add(it) }): QuarkTransferTask {
            states.clear()
            states.addAll(values.toList())
            calls.clear()
            waits.clear()
            return session.awaitTask(purpose,"task","synthetic",DESKTOP_AGENT,cancelled,pause)
        }
        assertEquals(QuarkTransferTask(QuarkTransferState.DONE,listOf("id")),run(0,1,2))
        assertEquals(listOf(380L,380L),waits)
        assertTrue(calls.all { it.requestMethod == "GET" && it.closed && !it.instanceFollowRedirects })
        assertEquals(QuarkTransferState.PENDING,run(0,0,0,2).state)
        assertEquals(3,calls.size)
        assertEquals(2,waits.size)
        assertEquals(QuarkTransferState.FAILED,run(3,2).state)
        assertEquals(1,calls.size)
        assertEquals(QuarkTransferState.UNKNOWN,run(98,2).state)
        assertEquals(1,calls.size)
        assertEquals(QuarkTransferState.DONE,run(98,2,purpose=DrivePollPurpose.CLEANUP).state)
        assertEquals(listOf(1000L),waits)
        var stop = false
        assertEquals(QuarkTransferState.UNKNOWN,run(1,2,cancelled={stop},pause={stop=true}).state)
        assertEquals(1,calls.size)
        assertEquals(QuarkTransferState.UNKNOWN,run(0,cancelled={true}).state)
        assertTrue(calls.isEmpty())
        try {
            assertEquals(QuarkTransferState.UNKNOWN,run(1,2,pause={throw InterruptedException()}).state)
            assertTrue(Thread.interrupted())
        } finally { Thread.interrupted() }
        assertEquals(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE,
            assertThrows(QuarkTransferError::class.java) { run(1,2,pause={active=null}) }.reason)
        assertEquals(1,calls.size)
    }

    @Test fun acceptedMutationIsNeverResubmittedWhenTaskRepliesFail() {
        val installed = spec()
        val calls = mutableListOf<Reply>()
        val writer = DriveMutationSession(installed,current={installed},open={ url ->
            val body = if (calls.isEmpty()) """{"code":0,"data":{"task_id":"queued"}}""" else """{"code":403}"""
            Reply(url,body).also { calls.add(it) }
        })
        val task = writer.trash("folder","synthetic",DESKTOP_AGENT)
        writer.observe(DrivePollPurpose.CLEANUP,task,"synthetic",DESKTOP_AGENT)
        assertEquals(listOf("POST","GET"),calls.map { it.requestMethod })
        assertTrue(calls.last().getURL().query.contains("task_id=queued"))
        assertEquals(0,calls.last().output.size())
    }
}
