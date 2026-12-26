package com.rexmee.app.core

import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.storage.DrivePluginStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.security.cert.Certificate
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
class DriveTransferProtocolTest {
    private fun archive() = File("../../plugins/drives/Quark.rxp")
    private fun spec(): DrivePluginSpec {
        val bytes=archive().readBytes()
        return DrivePluginStore(RuntimeEnvironment.getApplication()).preview(
            bytes.inputStream(),ExtensionPackageInspector.sha256(bytes)).first
    }
    private fun descriptor(): JSONObject = ZipFile(archive()).use {
        JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText()).getJSONObject("shareTransfer")
    }
    private class Response(url: URL, val response: String, val http: Int = 200,
                           val onRead: () -> Unit = {}) : HttpsURLConnection(url) {
        val body=ByteArrayOutputStream()
        var outputRequests=0
        var closed=false
        override fun getResponseCode()=http
        override fun getInputStream(): ByteArrayInputStream {
            onRead()
            return response.byteInputStream()
        }
        override fun getOutputStream(): ByteArrayOutputStream { outputRequests++; return body }
        override fun connect()=Unit
        override fun disconnect(){closed=true}
        override fun usingProxy()=false
        override fun getCipherSuite()="mock"
        override fun getLocalCertificates(): Array<Certificate>?=null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }
    private val ref=QuarkShareRef("share","abcd")
    private val items=listOf(QuarkShareEntry("a","movie.mkv",false,"tok1"),QuarkShareEntry("b","folder",true,"tok2"))
    private val cookie="cookie"
    private val ua=DESKTOP_AGENT

    @Test fun realArchiveDefinesTokenListingSaveAndTaskRequests() {
        val spec=spec()
        val protocol=requireNotNull(spec.shareTransfer)
        val requests=arrayListOf<Response>()
        val session=DriveTransferSession(spec,current={spec},open={ url ->
            val output=when(url.path) {
                "/1/clouddrive/share/sharepage/token" -> """{"code":0,"data":{"stoken":"share+token="}}"""
                "/1/clouddrive/share/sharepage/detail" -> """{"code":0,"data":{"list":[{"fid":"a","file_name":"movie.mkv","dir":false,"share_fid_token":"tok1"},{"fid":"b","file_name":"folder","dir":true,"share_fid_token":"tok2"}],"metadata":{"_total":101}}}"""
                "/1/clouddrive/share/sharepage/save" -> """{"code":0,"data":{"task_id":"task1"}}"""
                "/1/clouddrive/task" -> """{"code":0,"data":{"status":2,"save_as":{"save_as_select_top_fids":["saved1","saved2"]}}}"""
                else -> error("unexpected URL")
            }
            Response(url,output).also { requests.add(it) }
        })
        val token=session.token(ref,cookie,ua)
        assertEquals("share+token=",token)
        val page=session.list(ref,token,"0",2,cookie,ua)
        assertEquals(items,page.entries)
        assertTrue(page.more)
        assertEquals(setOf("pr=ucpro","fr=pc","pwd_id=share","stoken=share%2Btoken%3D","pdir_fid=0",
            "_page=2","_size=50","_fetch_total=1","force=0","ver=2"),requests.last().getURL().query.split("&").toSet())
        var before=0
        assertEquals("task1",session.save(ref,token,"0",items,"target",cookie,ua,true) {
            assertEquals(0,requests.last().outputRequests);before++
        })
        assertEquals(1,before)
        assertEquals(1,requests.last().outputRequests)
        val payload=JSONObject(requests.last().body.toString("UTF-8"))
        assertEquals("target",payload.getString("to_pdir_fid"))
        assertEquals("0",payload.getString("pdir_fid"))
        assertFalse(payload.getBoolean("pdir_save_all"))
        assertEquals("link",payload.getString("scene"))
        assertEquals(0,payload.getJSONArray("exclude_fids").length())
        assertEquals("""["a","b"]""",payload.getJSONArray("fid_list").toString())
        assertEquals("""["tok1","tok2"]""",payload.getJSONArray("fid_token_list").toString())
        assertEquals(QuarkTransferTask(QuarkTransferState.DONE,listOf("saved1","saved2")),session.task("task1",cookie,ua))
        assertEquals(setOf("pr=ucpro","fr=pc","task_id=task1","retry_index=0"),requests.last().getURL().query.split("&").toSet())
        assertEquals(listOf("POST","GET","POST","GET"),requests.map { it.requestMethod })
        assertTrue(requests.all { !it.instanceFollowRedirects && it.closed })
        val tokenJson=JSONObject(requests.first().body.toString("UTF-8"))
        assertEquals("share",tokenJson.getString("pwd_id")); assertEquals("abcd",tokenJson.getString("passcode"))
        assertTrue(tokenJson.getBoolean("support_visit_limit_private_share"))
        assertEquals(50,protocol.pageSize)
        // Existing single save may select root; batch must never target root.
        session.save(ref,token,"source",items.take(1),"0",cookie,ua,false) {}
        val single=JSONObject(requests.last().body.toString("UTF-8"))
        assertEquals("""["a"]""",single.getJSONArray("fid_list").toString())
        assertEquals("source",single.getString("pdir_fid"))
    }

    @Test fun staleOrUnsafeRequestsNeverWriteAndErrorsAreMappedFromPackage() {
        val spec=spec()
        var opens=0
        var active:DrivePluginSpec?=null
        val stale=DriveTransferSession(spec,current={active},open={opens++; error("network must not run")})
        assertEquals(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE,
            assertThrows(QuarkTransferError::class.java){stale.token(ref,cookie,ua)}.reason)
        active=spec
        assertThrows(QuarkTransferError::class.java){stale.save(ref,"token","0",items,"0",cookie,ua,true){}}
        assertThrows(QuarkTransferError::class.java){stale.save(ref,"token","0",listOf(items[0],items[0]),"target",cookie,ua,true){}}
        assertThrows(QuarkTransferError::class.java){stale.list(ref,"token","0",1001,cookie,ua)}
        assertEquals(0,opens)
        lateinit var connection:Response
        val revoked=DriveTransferSession(spec,current={active},open={ Response(it,"""{"code":0,"data":{"task_id":"t"}}""").also {connection=it} })
        assertEquals(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE,
            assertThrows(QuarkTransferError::class.java){revoked.save(ref,"token","0",items,"target",cookie,ua,true){active=null}}.reason)
        assertEquals(0,connection.outputRequests)
        active=spec
        val invalidResponse=DriveTransferSession(spec,current={active},open={Response(it,"""{"code":0,"data":{"status":2}}""",onRead={active=null})})
        assertEquals(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE,
            assertThrows(QuarkTransferError::class.java){invalidResponse.task("t",cookie,ua)}.reason)
        val password=DriveTransferSession(spec,current={spec},open={Response(it,"""{"code":41008}""")})
        assertEquals(QuarkTransferError.Reason.PASSWORD,
            assertThrows(QuarkTransferError::class.java){password.token(ref,cookie,ua)}.reason)
        val redirect=DriveTransferSession(spec,current={spec},open={Response(it,"",302)})
        assertEquals(QuarkTransferError.Reason.LOGIN,
            assertThrows(QuarkTransferError::class.java){redirect.task("t",cookie,ua)}.reason)
        val arbitrary=descriptor()
        arbitrary.getJSONObject("endpoints").put("save","https://evil.example/save")
        assertThrows(IllegalArgumentException::class.java){DriveTransferProtocol.parse(arbitrary)}
        assertThrows(IllegalArgumentException::class.java){DriveTransferProtocol.parse(descriptor().put("saveAll",true))}
        val fields=descriptor()
        fields.getJSONObject("fields").put("taskState","result").put("savedIds","newIds")
        val changed=spec.copy(shareTransfer=DriveTransferProtocol.parse(fields))
        val response=DriveTransferSession(changed,current={changed},open={Response(it,"""{"code":0,"data":{"result":2,"save_as":{"newIds":["new"]}}}""")})
        assertEquals(QuarkTransferTask(QuarkTransferState.DONE,listOf("new")),response.task("t",cookie,ua))
    }
    @Test fun previousOfficialArchiveUpgradesWithoutLoginOrPermissionChanges() {
        val context=RuntimeEnvironment.getApplication()
        QuarkDriveBrowser.initialize(context)
        val store=DrivePluginStore(context)
        if(store.find("quark")!=null)store.uninstall("quark")
        fun install(file:File):DrivePluginSpec {
            val bytes=file.readBytes();val sha=ExtensionPackageInspector.sha256(bytes)
            val s=store.preview(bytes.inputStream(),sha).first
            store.install(s,bytes,sha)
            return s
        }
        val old=install(File("../tests/fixtures/plugins/Quark/1.10.0/Quark.rxp"))
        assertNotNull(old.cloudSearch);assertNull(old.shareTransfer)
        store.setStage("quark",DriveSessionStage.WEB_REPORTED);store.setAdded("quark",true)
        assertNull(QuarkShareTransfer.currentSpec())
        assertEquals(QuarkTransferError.Reason.PLUGIN_UNAVAILABLE,
            assertThrows(QuarkTransferError::class.java){DriveTransferSession(old).task("t",null,null)}.reason)
        val upgraded=install(archive())
        assertEquals("1.14.0",upgraded.version);assertEquals(old.capabilities,upgraded.capabilities)
        assertEquals(upgraded,QuarkShareTransfer.currentSpec())
        assertEquals(DriveSessionStage.WEB_REPORTED,store.stage("quark"))
        assertTrue("quark" in store.addedIds())
        store.setEnabled("quark",false);assertNull(QuarkShareTransfer.currentSpec())
        store.uninstall("quark")
    }
}
