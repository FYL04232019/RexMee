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
class DriveMutationProtocolTest {
    private fun archive()=File("../../plugins/drives/Quark.rxp")
    private fun spec():DrivePluginSpec {
        val b=archive().readBytes()
        return DrivePluginStore(RuntimeEnvironment.getApplication()).preview(
            b.inputStream(),ExtensionPackageInspector.sha256(b)).first
    }
    private fun descriptor():JSONObject=ZipFile(archive()).use {
        JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText()).getJSONObject("mutations")
    }
    private class Response(url:URL,val response:String,val http:Int=200,val onRead:()->Unit={}):HttpsURLConnection(url) {
        val body=ByteArrayOutputStream()
        var posts=0;var closed=false
        override fun getResponseCode()=http
        override fun getInputStream():ByteArrayInputStream {
            onRead();return response.byteInputStream()
        }
        override fun getOutputStream():ByteArrayOutputStream {posts++;return body}
        override fun connect()=Unit
        override fun disconnect(){closed=true}
        override fun usingProxy()=false
        override fun getCipherSuite()="mock"
        override fun getLocalCertificates():Array<Certificate>?=null
        override fun getServerCertificates():Array<Certificate> = emptyArray()
    }
    private val cookie="cookie"
    private val ua=DESKTOP_AGENT
    private val success="""{"code":0,"data":{"task_id":"task1"}}"""
    @Test fun actualPackageOwnsAllRequestsAndOneShotTransport() {
        val spec=spec()
        val requests=ArrayList<Response>()
        val session=DriveMutationSession(spec,current={spec},open={Response(it,success).also {r->requests.add(r)}})
        assertEquals("task1",session.create("parent","片名",cookie,ua))
        assertEquals("task1",session.move("item","destination",cookie,ua))
        assertEquals("task1",session.rename("item","new.mkv",cookie,ua))
        assertEquals("task1",session.trash("old",cookie,ua))
        assertEquals("task1",session.rename("staged","poster.jpg",cookie,ua,sidecar=true))
        assertEquals(listOf("/1/clouddrive/file","/1/clouddrive/file/move","/1/clouddrive/file/rename",
            "/1/clouddrive/file/delete","/1/clouddrive/file/rename"),requests.map {it.getURL().path})
        assertEquals(listOf("pr=ucpro&fr=pc","pr=ucpro&fr=pc","pr=ucpro&fr=pc",
            "pr=ucpro&fr=pc&uc_param_str=","pr=ucpro&fr=pc&uc_param_str="),requests.map {it.getURL().query})
        assertTrue(requests.all {it.requestMethod=="POST" && it.posts==1 && !it.instanceFollowRedirects && it.closed})
        val bodies=requests.map {JSONObject(it.body.toString("UTF-8"))}
        assertEquals(setOf("pdir_fid","file_name","dir_path","dir_init_lock"),bodies[0].keys().asSequence().toSet())
        assertEquals("parent",bodies[0].getString("pdir_fid"))
        assertEquals("片名",bodies[0].getString("file_name"))
        assertEquals("",bodies[0].getString("dir_path"));assertFalse(bodies[0].getBoolean("dir_init_lock"))
        assertEquals(1,bodies[1].getInt("action_type"));assertEquals("destination",bodies[1].getString("to_pdir_fid"))
        assertEquals("""["item"]""",bodies[1].getJSONArray("filelist").toString());assertEquals(0,bodies[1].getJSONArray("exclude_fids").length())
        assertEquals(setOf("fid","file_name"),bodies[2].keys().asSequence().toSet())
        assertEquals("item",bodies[2].getString("fid"));assertEquals("new.mkv",bodies[2].getString("file_name"))
        assertEquals(2,bodies[3].getInt("action_type"));assertEquals("""["old"]""",bodies[3].getJSONArray("filelist").toString())
        assertFalse(bodies[3].has("to_pdir_fid"));assertEquals(0,bodies[3].getJSONArray("exclude_fids").length())
        assertEquals("staged",bodies[4].getString("fid"));assertEquals("poster.jpg",bodies[4].getString("file_name"))
    }
    @Test fun absentRevokedInvalidOrUncertainNeverRetries() {
        val spec=spec()
        var active:DrivePluginSpec?=null
        var opens=0
        val blocked=DriveMutationSession(spec,current={active},open={opens++;error("unexpected network")})
        assertThrows(IllegalStateException::class.java){blocked.move("a","b",cookie,ua)}
        active=spec
        assertThrows(IllegalArgumentException::class.java){blocked.trash("0",cookie,ua)}
        assertThrows(IllegalArgumentException::class.java){blocked.move("a","0",cookie,ua)}
        assertThrows(IllegalArgumentException::class.java){blocked.rename("a","../bad",cookie,ua)}
        assertEquals(0,opens)
        assertThrows(IllegalStateException::class.java){DriveMutationSession(spec.copy(mutations=null,upload=null,webSession=null),current={spec})}
        lateinit var denied:Response
        var permitted=true
        val revoked=DriveMutationSession(spec,current={active},guard={permitted},open={
            Response(it,success).also {r->denied=r;permitted=false}
        })
        assertThrows(IllegalStateException::class.java){revoked.trash("a",cookie,ua)}
        assertEquals(0,denied.posts);assertTrue(denied.closed)
        lateinit var redirect:Response
        val failed=DriveMutationSession(spec,current={spec},open={Response(it,"",302).also {r->redirect=r}})
        assertThrows(IllegalStateException::class.java){failed.rename("a","b",cookie,ua)}
        assertEquals(1,redirect.posts);assertFalse(redirect.instanceFollowRedirects)
        lateinit var stale:Response
        val changed=DriveMutationSession(spec,current={active},open={Response(it,success,onRead={active=null}).also {r->stale=r}})
        assertThrows(IllegalStateException::class.java){changed.move("a","b",cookie,ua)}
        assertEquals(1,stale.posts)
        val invalid=descriptor()
        invalid.getJSONObject("endpoints").put("trash","https://evil.example/delete")
        assertThrows(IllegalArgumentException::class.java){DriveMutationProtocol.parse(invalid)}
        assertThrows(IllegalArgumentException::class.java){DriveMutationProtocol.parse(descriptor().put("trashAction",3))}
        val modified=descriptor()
        modified.getJSONObject("responseFields").put("taskId","asyncId")
        val altered=spec.copy(mutations=DriveMutationProtocol.parse(modified))
        val mapped=DriveMutationSession(altered,current={altered},open={Response(it,"""{"code":0,"data":{"asyncId":"abc"}}""")})
        assertEquals("abc",mapped.move("a","b",cookie,ua))
    }
    @Test fun priorOfficialPackageRetainsTransferMetadataButCannotStartSession() {
        val context=RuntimeEnvironment.getApplication()
        QuarkDriveBrowser.initialize(context)
        val store=DrivePluginStore(context)
        if(store.find("quark")!=null)store.uninstall("quark")
        fun install(file:File):DrivePluginSpec {
            val bytes=file.readBytes();val sha=ExtensionPackageInspector.sha256(bytes)
            val s=store.preview(bytes.inputStream(),sha).first
            store.install(s,bytes,sha);return s
        }
        val old=install(File("../tests/fixtures/plugins/Quark/1.11.0/Quark.rxp"))
        assertNotNull(old.shareTransfer);assertNull(old.mutations)
        store.setStage("quark",DriveSessionStage.WEB_REPORTED);store.setAdded("quark",true)
        assertNull(QuarkShareTransfer.currentSpec());assertNull(DriveMutationHost.currentSpec())
        assertEquals(DriveMutationHost.PLUGIN_REQUIRED,
            assertThrows(IllegalStateException::class.java){DriveMutationHost.session()}.message)
        val updated=install(archive())
        assertEquals("1.14.0",updated.version);assertEquals(old.capabilities,updated.capabilities)
        assertEquals(updated,DriveMutationHost.currentSpec())
        assertEquals(DriveSessionStage.WEB_REPORTED,store.stage("quark"));assertTrue("quark" in store.addedIds())
        store.setEnabled("quark",false);assertNull(DriveMutationHost.currentSpec());store.uninstall("quark")
    }
}
