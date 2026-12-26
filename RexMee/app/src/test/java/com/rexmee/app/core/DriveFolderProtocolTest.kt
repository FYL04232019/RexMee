package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.core.plugins.PluginPackageFamily
import com.rexmee.app.core.plugins.PluginPackageFormat
import com.rexmee.app.storage.DrivePluginStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URL
import java.security.cert.Certificate
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
class DriveFolderProtocolTest {
    private fun official() = File("../../plugins/drives/Quark.rxp")
    private fun manifest() = ZipFile(official()).use {
        JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText())
    }
    private fun install(store: DrivePluginStore, source: File): DrivePluginSpec {
        val bytes = source.readBytes()
        val sha = ExtensionPackageInspector.sha256(bytes)
        val spec = store.preview(bytes.inputStream(), sha).first
        store.install(spec, bytes, sha)
        return spec
    }

    private val reply = """{"code":0,"data":{"list":[
        {"fid":"a","file_name":"Movie","dir":true,"pdir_fid":"0","size":12,"updated_at":1700000000,"file_path":"/Movie"},
        {"fid":"b","file_name":"video.mkv","dir":"0","pdir_fid":"0","size":"44","updated_at":1700000000000}
        ]},"metadata":{"_total":101}}"""
    private class Response(url: URL, body: String, private val status: Int = 200,
                           private val onRead: () -> Unit = {}) : HttpsURLConnection(url) {
        var read = false
        var closed = false
        private val bytes = body.toByteArray()
        override fun getResponseCode() = status
        override fun getInputStream(): ByteArrayInputStream {
            read = true
            onRead()
            return bytes.inputStream()
        }
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "mock"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
    }

    @Test fun actualArchiveInstallsOnlyFromOfficialCatalogAndPreservesLoginState() {
        val context = RuntimeEnvironment.getApplication() as Context
        QuarkDriveBrowser.initialize(context)
        val store = DrivePluginStore(context)
        if (store.find("quark") != null) store.uninstall("quark")
        assertNull(QuarkDriveBrowser.currentSpec())
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkDriveBrowser.listFolder("0",1,null,null).status)
        val old = install(store, File("../tests/fixtures/plugins/Quark/1.8.0/Quark.rxp"))
        assertNull(old.folderListing)
        store.setStage("quark", DriveSessionStage.WEB_REPORTED)
        store.setAdded("quark", true)
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkDriveBrowser.listFolder("0",1,null,null).status)
        val previous = install(store, File("../tests/fixtures/plugins/Quark/1.9.0/Quark.rxp"))
        assertNotNull(previous.folderListing)
        assertNull(previous.cloudSearch)
        assertEquals(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE, QuarkDriveBrowser.listFolder("0",1,null,null).status)
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkCloudSearch.search("Movie",1,null,null,50).status)
        assertNull(QuarkCloudSearch.folderPath("a",null,null))
        val bytes = official().readBytes()
        assertEquals(PluginPackageFamily.LEGACY_DRIVE, PluginPackageFormat.detect(bytes.inputStream()))
        assertThrows(IllegalArgumentException::class.java) { store.preview(bytes.inputStream()) }
        val updated = install(store, official())
        assertEquals("1.13.0", updated.version)
        assertEquals(old.capabilities, updated.capabilities)
        assertNotNull(updated.folderListing)
        assertNotNull(updated.cloudSearch)
        assertEquals(DriveSessionStage.WEB_REPORTED, store.stage("quark"))
        assertTrue("quark" in store.addedIds())
        assertEquals(updated, QuarkDriveBrowser.currentSpec())
        assertEquals(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE, QuarkDriveBrowser.listFolder("0",1,null,null).status)
        store.setEnabled("quark", false)
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkDriveBrowser.listFolder("0",1,null,null).status)
        store.setEnabled("quark", true)
        assertEquals(updated, QuarkDriveBrowser.currentSpec())
        store.uninstall("quark")
        assertNull(QuarkDriveBrowser.currentSpec())
    }

    @Test fun directoryAndPagingUseRealPackageMappingAndBoundedGet() {
        val context = RuntimeEnvironment.getApplication() as Context
        val store = DrivePluginStore(context)
        val bytes = official().readBytes()
        val spec = store.preview(bytes.inputStream(), ExtensionPackageInspector.sha256(bytes)).first
        val protocol = requireNotNull(spec.folderListing)
        val path = protocol.requestUrl("abc",2,50)
        val q = path.query.split("&").toSet()
        assertEquals(setOf("pr=ucpro","fr=pc","pdir_fid=abc","_page=2","_size=50",
            "_fetch_total=1","_fetch_sub_dirs=0","_sort=file_name%3Aasc"),q)
        val probe = protocol.requestUrl("0",1,protocol.probePageSize)
        assertTrue(probe.query.contains("_size=20"))
        assertTrue(protocol.requestUrl("abc",1,1,true).query.contains("_fetch_full_path=1"))
        lateinit var connection: Response
        val page = QuarkDriveBrowser.executePage(spec,"abc",2,"test-cookie","X11; Linux x86_64",
            current={spec},open={ url -> assertEquals(path.toExternalForm(),url.toExternalForm()); Response(url,reply).also { connection=it } })
        assertEquals(QuarkWebReadStatus.VERIFIED_READ,page.status)
        assertEquals(101,page.total)
        assertTrue(page.hasMore)
        assertTrue(page.reliableForCleanup)
        assertEquals("a",page.entries[0].fid)
        assertTrue(page.entries[0].isDirectory)
        assertEquals(1700000000000L,page.entries[0].updatedAtMillis)
        assertEquals("/Movie",page.entries[0].filePath)
        assertFalse(page.entries[1].isDirectory)
        assertEquals(44L,page.entries[1].sizeBytes)
        assertFalse(protocol.parsePage(reply,3,50).hasMore)
        assertEquals("GET",connection.requestMethod)
        assertFalse(connection.instanceFollowRedirects)
        assertTrue(connection.closed)
        assertEquals("test-cookie",connection.getRequestProperty("Cookie"))
        val chain = """{"code":0,"data":{"full_path":[{"fid":"0","file_name":"root"},{"fid":"abc","file_name":"Movies"}]}}"""
        assertEquals("Movies",protocol.parsePath(chain,"abc")?.single()?.name)
    }

    @Test fun fieldMappingIsInterpretedNotHardcodedAndBadProtocolsRejected() {
        val j = manifest().getJSONObject("folderListing")
        val fields = j.getJSONObject("fields")
        fields.put("rows","items").put("id","itemId").put("name","label")
        val protocol = DriveFolderProtocol.parse(j)
        val translated = reply.replace("\"list\"","\"items\"")
            .replace("\"fid\"","\"itemId\"").replace("\"file_name\"","\"label\"")
        assertEquals(QuarkWebReadStatus.VERIFIED_READ,protocol.parsePage(translated,1,50).status)
        assertEquals(QuarkWebReadStatus.UNEXPECTED_RESPONSE,protocol.parsePage(reply,1,50).status)
        val bad = manifest().getJSONObject("folderListing").put("endpoint","https://evil.example/1/clouddrive/file/sort")
        assertThrows(IllegalArgumentException::class.java) { DriveFolderProtocol.parse(bad) }
        val write = manifest().getJSONObject("folderListing").put("endpoint","https://drive-pc.quark.cn/1/clouddrive/file/delete")
        assertThrows(IllegalArgumentException::class.java) { DriveFolderProtocol.parse(write) }
        val extra = manifest().getJSONObject("folderListing")
        extra.getJSONObject("query").put("fetch_content","1")
        assertThrows(IllegalArgumentException::class.java) { DriveFolderProtocol.parse(extra) }
    }

    @Test fun staleDisabledOrInvalidResponsesDoNotBecomeDirectoryEvidence() {
        val store = DrivePluginStore(RuntimeEnvironment.getApplication())
        val bytes = official().readBytes()
        val spec = store.preview(bytes.inputStream(),ExtensionPackageInspector.sha256(bytes)).first
        val protocol = requireNotNull(spec.folderListing)
        var requests = 0
        val blocked = QuarkDriveBrowser.executePage(spec,"0",1,"cookie","X11; Linux x86_64",
            current={null},open={requests++; error("unexpected network")})
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE,blocked.status)
        assertEquals(0,requests)
        var active: DrivePluginSpec? = spec
        val stale = QuarkDriveBrowser.executePage(spec,"0",1,"cookie","X11; Linux x86_64",
            current={active},open={Response(it,reply,onRead={active=null})})
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE,stale.status)
        assertTrue(stale.entries.isEmpty())
        val denied = QuarkDriveBrowser.executePage(spec,"0",1,"cookie","X11; Linux x86_64",
            current={spec},open={Response(it,reply,302)})
        assertEquals(QuarkWebReadStatus.LOGIN_REQUIRED,denied.status)
        val damaged = reply.replace("\"fid\":\"b\"","\"fid\":\"a\"")
        assertEquals(QuarkWebReadStatus.UNEXPECTED_RESPONSE,protocol.parsePage(damaged,1,50).status)
        val withoutParent = reply.replace(",\"pdir_fid\":\"0\"","")
        assertFalse(protocol.parsePage(withoutParent,1,50).reliableForCleanup)
    }

    @Test fun searchProtocolUsesOfficialArchiveAndSharedBoundedTransport() {
        val store = DrivePluginStore(RuntimeEnvironment.getApplication())
        val bytes = official().readBytes()
        val spec = store.preview(bytes.inputStream(), ExtensionPackageInspector.sha256(bytes)).first
        val protocol = requireNotNull(spec.cloudSearch)
        val url = protocol.searchUrl("  星 & A  ",2,50)
        assertEquals(setOf("pr=ucpro","fr=pc","q=%E6%98%9F+%26+A","_page=2","_size=50",
            "_fetch_total=1","_sort=file_name%3Aasc","_is_hl=1"),url.query.split("&").toSet())
        lateinit var connection: Response
        val page = QuarkCloudSearch.executeSearch(spec,"  星 & A  ",2,"cookie","X11; Linux x86_64",50,
            current={spec},open={ request ->
                assertEquals(url.toExternalForm(),request.toExternalForm())
                Response(request,reply).also { connection=it }
            })
        assertEquals(QuarkWebReadStatus.VERIFIED_READ,page.status)
        assertEquals(101,page.total)
        assertTrue(page.hasMore)
        assertFalse(page.reliableForCleanup)
        assertEquals("a",page.entries[0].fid)
        assertEquals("GET",connection.requestMethod)
        assertFalse(connection.instanceFollowRedirects)
        assertTrue(connection.closed)
        var requests = 0
        val noNetwork: (URL) -> HttpsURLConnection = { requests++; error("network must not run") }
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkCloudSearch.executeSearch(
            spec.copy(cloudSearch=null,shareTransfer=null,mutations=null,upload=null),"Movie",1,"cookie","X11; Linux x86_64",50,current={spec},open=noNetwork).status)
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkCloudSearch.executeSearch(
            spec,"Movie",1,"cookie","X11; Linux x86_64",50,current={null},open=noNetwork).status)
        assertEquals(QuarkWebReadStatus.UNEXPECTED_RESPONSE, QuarkCloudSearch.executeSearch(
            spec,"x".repeat(121),1,"cookie","X11; Linux x86_64",50,current={spec},open=noNetwork).status)
        assertEquals(QuarkWebReadStatus.UNEXPECTED_RESPONSE, QuarkCloudSearch.executeSearch(
            spec,"Movie",1001,"cookie","X11; Linux x86_64",50,current={spec},open=noNetwork).status)
        assertEquals(0,requests)
        var active: DrivePluginSpec? = spec
        val stale = QuarkCloudSearch.executeSearch(spec,"Movie",1,"cookie","X11; Linux x86_64",50,
            current={active},open={Response(it,reply,onRead={active=null})})
        assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE,stale.status)
        assertTrue(stale.entries.isEmpty())
        assertEquals(QuarkWebReadStatus.LOGIN_REQUIRED,QuarkCloudSearch.executeSearch(
            spec,"Movie",1,"cookie","X11; Linux x86_64",50,current={spec},open={Response(it,reply,302)}).status)
        val narrowed = DriveSearchProtocol.parse(manifest().getJSONObject("cloudSearch").put("maxPage",2))
        val narrowSpec = spec.copy(cloudSearch=narrowed)
        assertFalse(QuarkCloudSearch.executeSearch(narrowSpec,"Movie",2,"cookie","X11; Linux x86_64",50,
            current={narrowSpec},open={Response(it,reply)}).hasMore)
    }

    @Test fun verifiedAncestorResolutionDoesNotInventNamesOrUseOldRequest() {
        val store = DrivePluginStore(RuntimeEnvironment.getApplication())
        val bytes = official().readBytes()
        val spec = store.preview(bytes.inputStream(), ExtensionPackageInspector.sha256(bytes)).first
        val protocol = requireNotNull(spec.cloudSearch)
        assertEquals(setOf("pr=ucpro","fr=pc","fids=child"),protocol.infoUrl("child").query.split("&").toSet())
        fun info(id: String, parent: String, dir: Boolean = true) =
            """{"code":0,"data":{"list":[{"fid":"$id","file_name":"$id","dir":$dir,"pdir_fid":"$parent"}]}}"""
        val noPath = """{"code":0,"data":{"list":[]}}"""
        val requests = arrayListOf<String>()
        val chain = QuarkCloudSearch.executePath(spec,"child","cookie","X11; Linux x86_64",
            current={spec},open={ url ->
                requests.add(url.toExternalForm())
                Response(url,when {
                    url.path.endsWith("/sort") -> noPath
                    url.toExternalForm() == protocol.infoUrl("child").toExternalForm() -> info("child","parent")
                    url.toExternalForm() == protocol.infoUrl("parent").toExternalForm() -> info("parent","0")
                    else -> error("unexpected request")
                })
            })
        assertEquals(listOf("parent","child"),chain?.map { it.fid })
        assertEquals(3,requests.size)
        assertTrue(requests.first().contains("_fetch_full_path=1"))
        val direct = """{"code":0,"data":{"full_path":[{"fid":"parent","file_name":"P"},{"fid":"child","file_name":"C"}]}}"""
        val directChain = QuarkCloudSearch.executePath(spec,"child","cookie","X11; Linux x86_64",
            current={spec},open={ url -> assertTrue(url.path.endsWith("/sort")); Response(url,direct) })
        assertEquals(listOf("P","C"),directChain?.map { it.name })
        assertNull(QuarkCloudSearch.executePath(spec,"child","cookie","X11; Linux x86_64",
            current={spec},open={Response(it,if(it.path.endsWith("/sort")) noPath else info("child","child"))}))
        assertNull(QuarkCloudSearch.executePath(spec,"child","cookie","X11; Linux x86_64",
            current={spec},open={Response(it,if(it.path.endsWith("/sort")) noPath else info("child","0",false))}))
        var active: DrivePluginSpec? = spec
        assertNull(QuarkCloudSearch.executePath(spec,"child","cookie","X11; Linux x86_64",
            current={active},open={Response(it,direct,onRead={active=null})}))
        val mapping = manifest().getJSONObject("folderListing")
        mapping.getJSONObject("fields").put("parent","parentId").put("directory","isFolder")
        val metadata = DriveFolderProtocol.parse(mapping)
        assertEquals("parent",protocol.parseInfo(info("child","parent")
            .replace("pdir_fid","parentId").replace("dir","isFolder"),"child",metadata)?.parentFid)
        for (key in listOf("endpoint","infoEndpoint")) {
            assertThrows(IllegalArgumentException::class.java) {
                DriveSearchProtocol.parse(manifest().getJSONObject("cloudSearch").put(key,"https://evil.example/path"))
            }
        }
        val extra = manifest().getJSONObject("cloudSearch")
        extra.getJSONObject("infoQuery").put("fetch_content","1")
        assertThrows(IllegalArgumentException::class.java) { DriveSearchProtocol.parse(extra) }
    }
}
