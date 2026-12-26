package com.rexmee.app.core

import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.core.plugins.PluginFamily
import com.rexmee.app.core.plugins.PluginPackageFamily
import com.rexmee.app.core.plugins.PluginPackageFormat
import com.rexmee.app.core.plugins.TrustedCatalogInstaller
import com.rexmee.app.core.plugins.TrustedPluginCatalog
import com.rexmee.app.storage.DrivePluginStore
import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.storage.SitePluginStore
import com.rexmee.app.storage.UnifiedInstallPreview
import com.rexmee.app.storage.UnifiedPluginManager
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.Base64
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

/** The real archive, parser, execution loop, HTTP writer and metadata verifier.
 * Only the remote connection is replaced. No test account or cloud files. */
@RunWith(RobolectricTestRunner::class)
class DriveUploadProtocolTest {
    private val archive = File("../../plugins/drives/Quark.rxp")
    private val agent = DESKTOP_AGENT
    private val cookie = "session=private"
    private fun descriptor() = ZipFile(archive).use {
        JSONObject(it.getInputStream(it.getEntry("manifest.json")).bufferedReader().readText()).getJSONObject("upload")
    }
    private fun spec(): DrivePluginSpec {
        val bytes = archive.readBytes()
        return DrivePluginStore(RuntimeEnvironment.getApplication()).preview(
            bytes.inputStream(), ExtensionPackageInspector.sha256(bytes)).first
    }
    private class Reply(url: URL, val reply: String, val status: Int = 200, val tag: String? = null) :
        HttpsURLConnection(url) {
        val body = ByteArrayOutputStream()
        var sends = 0
        var closed = false
        override fun getOutputStream() = body.also { sends++ }
        override fun getInputStream() = reply.byteInputStream()
        override fun getResponseCode() = status
        override fun getHeaderField(name: String) = if (name == "ETag") tag else null
        override fun connect() = Unit
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate> = emptyArray()
        fun json() = JSONObject(body.toString("UTF-8"))
    }
    private val pre = """{"code":0,"metadata":{"part_size":65536},"data":{"task_id":"T","upload_id":"U",
        "obj_key":"safe/key","bucket":"box","upload_url":"https://pds.quark.cn","fid":"provisional",
        "auth_info":{"ticket":7},"callback":{"flag":1}}}"""
    private val instant = """{"code":0,"data":{"finish":true}}"""
    private val missing = """{"code":0,"data":{"finish":false}}"""
    private val signed = """{"code":0,"data":{"auth_key":"OSS authorized"}}"""
    private val finish = """{"code":0,"data":{"finish":true,"fid":"final"}}"""
    private fun execute(spec: DrivePluginSpec, data: ByteArray, responses: List<String>, calls: MutableList<Reply>,
                        record: JSONObject = JSONObject(), guard: () -> Boolean = { true },
                        current: () -> DrivePluginSpec? = { spec }, http: Int = 200) {
        DriveUploadSession(spec, guard, current) { url ->
            assertTrue("Unexpected request: $url", calls.size < responses.size)
            Reply(url, responses[calls.size], http, "\"abcdef12\"").also { calls.add(it) }
        }.execute("parent","poster.jpg",data,"image/jpeg",cookie,agent,record)
    }
    private fun common(calls: List<Reply>, data: ByteArray) {
        assertTrue(calls.all { it.closed && it.sends == 1 && !it.instanceFollowRedirects &&
            it.url.protocol == "https" && it.url.port == -1 && it.connectTimeout == 12000 })
        val service = calls.filter { it.url.host == "drive-pc.quark.cn" }
        assertTrue(service.all { it.requestMethod == "POST" && it.url.query == "pr=ucpro&fr=pc" &&
            it.getRequestProperty("Cookie") == cookie && it.getRequestProperty("Authorization") == null &&
            it.getRequestProperty("User-Agent") == agent && it.readTimeout == 25000 })
        val body = calls.first().json()
        assertEquals(9,body.length())
        assertEquals("parent",body.getString("pdir_fid"))
        assertEquals("poster.jpg",body.getString("file_name"))
        assertEquals("image/jpeg",body.getString("format_type"))
        assertTrue(body.getBoolean("ccp_hash_update") && body.getBoolean("parallel_upload"))
        assertEquals("",body.getString("dir_name"))
        assertEquals(data.size,body.getInt("size"))
        assertEquals(body.getLong("l_created_at"),body.getLong("l_updated_at"))
        val hash = calls[1].json()
        assertEquals(3,hash.length())
        assertEquals("T",hash.getString("task_id"))
        for ((key,algorithm) in mapOf("md5" to "MD5","sha1" to "SHA-1")) {
            val hex = MessageDigest.getInstance(algorithm).digest(data).joinToString("") { "%02x".format(it) }
            assertEquals(hex,hash.getString(key))
        }
        assertEquals(2,calls.last().json().length())
        assertEquals("T",calls.last().json().getString("task_id"))
        assertEquals("safe/key",calls.last().json().getString("obj_key"))
    }

    @Test fun instantStillFinishesAndRequiresUniqueDirectoryEvidence() {
        val calls = mutableListOf<Reply>()
        val data = byteArrayOf(1,2,3)
        val record = JSONObject().put("parent","parent").put("root","root").put("size",3)
            .put("name","poster.jpg").put("path","/Media/A/poster.jpg")
        execute(spec(),data,listOf(pre,instant,finish),calls,record)
        assertEquals(listOf("upload/pre","update/hash","upload/finish"),
            calls.map { it.url.path.removePrefix("/1/clouddrive/file/") })
        common(calls,data)
        assertEquals("provisional",record.getString("pre_fid"))
        assertEquals("final",record.getString("fid"))
        val folder = ScannedCloudItem("Media","parent","root","/Media/A","A",true,null)
        val new = ScannedCloudItem("Media","final","parent","/Media/A/poster.jpg","poster.jpg",false,3L)
        fun verify(vararg items: ScannedCloudItem) = QuarkScrapeAssetUploader.verifiedIdentity(
            ScannedArea("Media","root",listOf(folder) + items,true,"ok"),record)
        assertThrows(IllegalStateException::class.java) { verify() }
        assertThrows(IllegalStateException::class.java) { verify(new,new.copy(fid="extra")) }
        for (wrong in listOf(new.copy(fid="provisional"),new.copy(size=2L),new.copy(parentFid="other"),
            new.copy(path="/Media/B/poster.jpg"),new.copy(name="Poster.jpg"),new.copy(folder=true))) {
            assertThrows(IllegalStateException::class.java) { verify(wrong) }
        }
        assertEquals("final",verify(new))
    }

    @Test fun twoPartsAndCompletionUseSeparateCredentialsAndExactSignedBytes() {
        val calls = mutableListOf<Reply>()
        val data = ByteArray(65539) { it.toByte() }
        execute(spec(),data,listOf(pre,missing,signed,"",signed,"",signed,"",finish),calls)
        assertEquals(listOf("upload/pre","update/hash","upload/auth","/safe/key","upload/auth","/safe/key",
            "upload/auth","/safe/key","upload/finish"),calls.map { it.url.path.removePrefix("/1/clouddrive/file/") })
        common(calls,data)
        assertArrayEquals(data.copyOfRange(0,65536),calls[3].body.toByteArray())
        assertArrayEquals(data.copyOfRange(65536,data.size),calls[5].body.toByteArray())
        assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<CompleteMultipartUpload>\n" +
            "<Part><PartNumber>1</PartNumber><ETag>\"abcdef12\"</ETag></Part>\n" +
            "<Part><PartNumber>2</PartNumber><ETag>\"abcdef12\"</ETag></Part>\n</CompleteMultipartUpload>",
            calls[7].body.toString("UTF-8"))
        for ((number,i) in listOf(3,5,7).withIndex()) {
            val part = calls[i]
            val auth = calls[i-1].json()
            val method = if (i == 7) "POST" else "PUT"
            val mime = if (i == 7) "application/xml" else "image/jpeg"
            val query = if (i == 7) "uploadId=U" else "partNumber=${number+1}&uploadId=U"
            assertEquals(method,part.requestMethod)
            assertEquals("https://box.pds.quark.cn/safe/key?$query",part.url.toString())
            assertNull(part.getRequestProperty("Cookie"))
            assertEquals("OSS authorized",part.getRequestProperty("Authorization"))
            assertEquals(60000,part.readTimeout)
            assertEquals(mime,part.getRequestProperty("Content-Type"))
            val date = requireNotNull(part.getRequestProperty("x-oss-date"))
            val sdk = "aliyun-sdk-js/6.18.0 Chrome/134.0.0.0 on Windows 10 64-bit"
            assertEquals(sdk,part.getRequestProperty("x-oss-user-agent"))
            val md5 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(part.body.toByteArray()))
            assertEquals(md5,part.getRequestProperty("Content-MD5"))
            val callback = if (i == 7) "eyJmbGFnIjoxfQ==" else null
            assertEquals(callback,part.getRequestProperty("x-oss-callback"))
            val prefix = if (i == 7) "x-oss-callback:$callback\n" else ""
            assertEquals("T",auth.getString("task_id"))
            assertEquals(7,auth.getJSONObject("auth_info").getInt("ticket"))
            assertEquals("$method\n$md5\n$mime\n$date\n${prefix}x-oss-date:$date\nx-oss-user-agent:$sdk\n/box/safe/key?$query",
                auth.getString("auth_meta"))
        }
    }

    @Test fun invalidRevokedOrAmbiguousRequestsStopWithoutRetry() {
        val s = spec()
        val calls = mutableListOf<Reply>()
        fun reject(vararg replies: String, count: Int = replies.size, http: Int = 200) {
            calls.clear()
            assertThrows(Exception::class.java) { execute(s,byteArrayOf(1),replies.toList(),calls,http=http) }
            assertEquals(count,calls.size)
            assertTrue(calls.all { it.closed && it.sends == 1 })
        }
        reject(pre,http=302)
        reject("x".repeat(262145))
        reject(pre,"""{"code":0,"data":{}}""")
        reject(pre,instant,"{}")
        reject(pre,missing,signed.replace("authorized","bad\\r\\nCookie: bad"))
        reject(pre,missing,signed,"",signed,"",missing)
        for (host in listOf("pds.quark.cn.evil.test","user@pds.quark.cn","pds.quark.cn:444","pds.quark.cn/a"))
            reject(pre.replace("pds.quark.cn",host))
        reject(pre.replace("safe/key","../x"))
        reject(pre.replace("\"U\"","\"U&inject=1\""))
        calls.clear()
        assertThrows(IllegalStateException::class.java) {
            execute(s,byteArrayOf(1),listOf(pre),calls,current={ if (calls.isEmpty()) s else null })
        }
        assertEquals(0,calls.single().sends)
        calls.clear()
        assertThrows(IllegalStateException::class.java) {
            execute(s,byteArrayOf(1),listOf(pre),calls,guard={ calls.none { it.sends != 0 } })
        }
        assertEquals(1,calls.single().sends)
    }

    @Test fun descriptorActuallyControlsWireAndRejectsUntrustedOperations() {
        val changed = descriptor()
        val probe = changed.getJSONObject("requests").getJSONObject("probe")
        probe.getJSONObject("body").apply { put("checksum",remove("md5")) }
        probe.getJSONObject("read").put("instant","data.hit")
        val calls = mutableListOf<Reply>()
        execute(spec().copy(upload=DriveUploadProtocol.parse(changed)),byteArrayOf(1),
            listOf(pre,instant.replace("finish","hit"),finish),calls)
        assertTrue(calls[1].json().has("checksum"))
        assertFalse(calls[1].json().has("md5"))
        fun reject(change: (JSONObject) -> Unit) {
            val j = descriptor().also(change)
            assertThrows(IllegalArgumentException::class.java) { DriveUploadProtocol.parse(j) }
        }
        for (query in listOf("uploadId={upload", "uploadId={upload}}", "uploadId={Upload}",
            "uploadId={upload}&other={upload}", "x1={upload}", "x".repeat(41) + "={upload}")) {
            reject { it.getJSONObject("storage").getJSONObject("assemble").put("query", query) }
        }
        reject { it.put("version",2) }
        reject { it.getJSONArray("steps").put(0,"confirm") }
        reject { it.getJSONObject("storage").getJSONObject("headers").put("authorization","Cookie") }
        reject { it.getJSONObject("storage").put("signature","{cookie}") }
        reject { it.getJSONObject("requests").getJSONObject("sign").put("endpoint","https://evil.test") }
        reject { it.getJSONObject("requests").getJSONObject("prepare")
            .put("endpoint","https://drive-pc.quark.cn/1/clouddrive/file/download") }
    }

    @Test fun officialCatalogPreviewAndUpgradeRequireMatchingBytesAndConsent() {
        val ctx: android.app.Application = RuntimeEnvironment.getApplication()
        val store = DrivePluginStore(ctx)
        val manager = UnifiedPluginManager(SitePluginStore(ctx), store,
            ExtensionPackageStore(File(ctx.filesDir, "extensions")))
        val catalog = TrustedPluginCatalog.parse(ctx.assets.open(TrustedPluginCatalog.ASSET_PATH).use { it.readBytes() })
        val item = requireNotNull(catalog.find(PluginFamily.DRIVE, "quark"))
        val bytes = archive.readBytes()
        assertEquals("1.14.0", item.version)
        assertEquals("7c2e82be4af10e2039647cd2546c93dacd9b1ff2f8117e6fccd3bf351ac44a73", item.sha256)
        assertEquals(PluginPackageFamily.LEGACY_DRIVE, PluginPackageFormat.detect(bytes.inputStream()))
        val installer = TrustedCatalogInstaller(catalog)
        fun preview(data: ByteArray) = installer.verifyAndPreview(item, data) {
            manager.previewOfficialDrive(it, item.sha256)
        }.preview as UnifiedInstallPreview.Drive

        if (store.find(item.id) != null) store.uninstall(item.id)
        try {
            assertThrows(IllegalArgumentException::class.java) {
                preview(bytes.clone().apply { this[0] = 0 })
            }
            assertThrows(IllegalArgumentException::class.java) {
                manager.previewOfficialDrive(bytes.inputStream(), "0".repeat(64))
            }
            val first = preview(bytes)
            assertNull(first.previousVersion)
            assertNotNull(first.spec.upload)
            assertArrayEquals(bytes, first.archive)
            assertNull(store.find(item.id))

            val old = File("../tests/fixtures/plugins/Quark/1.12.0/Quark.rxp").readBytes()
            val previous = manager.previewOfficialDrive(old.inputStream(),
                "98b58c86c951ce2ca0b71e7eb338e87155a7c5961eee92ad4c2c50d862ac8951")
            manager.install(previous, approved = true)
            store.setAdded(item.id, false)
            store.setStage(item.id, DriveSessionStage.WEB_REPORTED)
            val update = preview(bytes)
            assertEquals("1.12.0", update.previousVersion)
            assertTrue(update.addedCapabilities.isEmpty())
            assertThrows(IllegalArgumentException::class.java) { manager.install(update, approved = false) }
            assertEquals("1.12.0", store.find(item.id)?.version)
            val prior = File("../tests/fixtures/plugins/Quark/1.13.0/Quark.rxp").readBytes()
            val priorPreview = manager.previewOfficialDrive(prior.inputStream(),
                "f1e6209e8e42ad90499a299e3808aaf0ba2a98fb3ffc73ead9af12ae4755cc20")
            assertEquals("1.13.0", manager.install(priorPreview, approved = true).version)
            assertNotNull(store.find(item.id)?.upload)
            assertNull(store.find(item.id)?.webSession)
            QuarkDriveBrowser.initialize(ctx)
            assertNull(DriveUploadHost.currentSpec())
            assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkWebSessionReader.probe(cookie,agent).status)
            assertThrows(IllegalStateException::class.java) { DriveMutationHost.session() }
            val next = preview(bytes)
            assertEquals("1.13.0", next.previousVersion)
            assertTrue(next.addedCapabilities.isEmpty())
            assertThrows(IllegalArgumentException::class.java) { manager.install(next, approved = false) }
            assertEquals("1.13.0", store.find(item.id)?.version)
            assertEquals(item.version, manager.install(next, approved = true).version)
            assertEquals(first.spec, DrivePluginStore(ctx).find(item.id))
            assertEquals(first.spec, QuarkDriveBrowser.currentSpec())
            store.setEnabled(item.id,false)
            assertNull(QuarkDriveBrowser.currentSpec())
            assertEquals(QuarkWebReadStatus.PLUGIN_UNAVAILABLE, QuarkWebSessionReader.probe(cookie,agent).status)
            store.setEnabled(item.id,true)
            assertEquals(DriveSessionStage.WEB_REPORTED, store.stage(item.id))
            assertFalse(item.id in store.addedIds())
        } finally {
            if (store.find(item.id) != null) store.uninstall(item.id)
        }
    }

    @Test fun originalSidecarCapabilityCannotStartUploadOrReplacement() {
        val ctx: android.app.Application = RuntimeEnvironment.getApplication()
        QuarkDriveBrowser.initialize(ctx)
        val store = DrivePluginStore(ctx)
        if (store.find("quark") != null) store.uninstall("quark")
        fun install(file: File): DrivePluginSpec {
            val bytes = file.readBytes()
            val hash = ExtensionPackageInspector.sha256(bytes)
            val spec = store.preview(bytes.inputStream(),hash).first
            store.install(spec,bytes,hash)
            return spec
        }
        val old = install(File("../tests/fixtures/plugins/Quark/1.12.0/Quark.rxp"))
        assertTrue(DrivePluginCapability.SIDECAR_WRITE in old.capabilities)
        assertNotNull(old.mutations);assertNull(DriveMutationHost.currentSpec())
        assertNotNull(old.cloudSearch)
        assertNotNull(old.shareTransfer)
        assertNull(DriveUploadHost.currentSpec())
        val item = ScannedCloudItem("Media","id","p","/Media/A","A",true,null)
        val area = ScannedArea("Media","root",listOf(item),true,"ok")
        fun blocked() {
            assertEquals(DriveUploadHost.PLUGIN_REQUIRED,QuarkScrapeAssetUploader.uploadApproved(
                ctx,area,item,"poster.jpg",byteArrayOf(1),"image/jpeg",cookie,agent,{ false }).message)
            assertEquals(DriveUploadHost.PLUGIN_REQUIRED,QuarkSidecarReplacement.replaceApproved(
                ctx,area,item,item,"https://image.tmdb.org/t/p/original/new.jpg",cookie,agent,{ false }).message)
        }
        blocked()
        val current = install(archive)
        assertEquals(old.capabilities,current.capabilities)
        assertEquals(current,DriveUploadHost.requireSpec())
        store.setEnabled("quark",false)
        blocked()
        store.uninstall("quark")
    }
}
