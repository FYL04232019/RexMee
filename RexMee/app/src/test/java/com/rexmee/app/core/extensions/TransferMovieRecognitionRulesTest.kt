package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TransferMovieRecognitionRulesTest {
    private fun signedRecipe(): Pair<String,String> {
        val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
        val pkg = ExtensionPackageInspector.inspect(bytes.inputStream())
        assertTrue(pkg.publisherSignatureVerified)
        assertEquals(MediaOrganizerRules.OFFICIAL_PUBLISHER,pkg.publisherFingerprint)
        assertEquals("1.18.0",pkg.manifest.version)
        return ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,MediaOrganizerRules.CAPABILITY,
            MediaOrganizerRules.ENTRY,TransferMovieRecognitionRules.OPERATION) to pkg.packageSha256
    }
    private fun source(area: String, name: String, parent: ScannedCloudItem? = null) =
        ScannedCloudItem(area,"selected",parent?.fid ?: "root",
            (parent?.path ?: "/$area") + "/$name",name,false,1234L)
    private fun scope(file: ScannedCloudItem, extras: List<ScannedCloudItem> = emptyList()) =
        ScannedArea(file.area,"root",extras+file,true,"fixture",false,
            setOf("/${file.area}", MediaDirectoryRules.parentPath(file.path)))
    private fun analyzed(name: String, title: String, year: Int? = 2016) =
        FilenameAnalysis("org.rexmee.media-intelligence","fixture",ExtensionMediaEngine.PARSE,
            name,title,year,"mkv","",emptyList(),emptyList())
    private val exact = DiscoveryTitle(329865,"Arrival","Arrival","","2016",null,null,"movie")
    private val other = exact.copy(id=12,year="1999")

    @Test fun singleFileTransfersUseSignedTermsAndRetainAmbiguity() {
        val (json,hash) = signedRecipe()
        val rules = TransferMovieRecognitionRules.parse(json,hash,officialBusiness(hash).ownership)
        for ((area,action) in listOf("Library" to WorkTransfer.Action.PUBLISH,"Media" to WorkTransfer.Action.RETURN)) {
            val file = source(area,"Arrival.2016.mkv")
            val ignored = file.copy(fid="ignored",path="/$area/Other.mkv",name="Other.mkv")
            val calls = mutableListOf<MovieIdentity>()
            val result = rules.preview(scope(file,listOf(ignored)),file,action,{assertEquals("Library",area)},
                {assertEquals("Media",area)}, { assertEquals(file.name,it); analyzed(it,"Arrival") },
                { calls.add(it); listOf(other,exact,exact,exact.copy(id=-1),exact.copy(mediaType="tv",id=5)) },
                {false},{})
            val review = result.reviews.single()
            assertEquals(listOf(MovieIdentity("Arrival",2016)),calls)
            assertEquals(file,review.source)
            assertEquals(listOf(exact,other),review.candidates)
            assertEquals(exact,review.candidatePolicy.initial(review.candidates,review.hints))
            val manual = requireNotNull(review.manualPolicy)
            assertEquals(MovieIdentity("New title",0),manual.query(" New title "))
            assertEquals(MovieIdentity("碟中谍",0),manual.query("碟中谍"))
            assertEquals(MovieIdentity("碟中谍",1996),manual.query("碟中谍 (1996)"))
            assertEquals(MovieIdentity("碟中谍",1996),manual.query("碟中谍 1996"))
            assertEquals(MovieIdentity("2012",0),manual.query("2012"))
            assertNull(manual.query("x"))
            assertTrue(result.items.isEmpty())
            assertEquals(hash,result.transferRecognitionHash)
        }
    }

    @Test fun dedicatedDirectoryFallbackDoesNotExpandSelectedScope() {
        val (json,hash) = signedRecipe()
        val rules = TransferMovieRecognitionRules.parse(json,hash,officialBusiness(hash).ownership)
        val parent = ScannedCloudItem("Library","folder","root","/Library/Arrival","Arrival",true,null)
        val file = source("Library","[Arrival][encode].mkv",parent)
        val analyzedNames = mutableListOf<String>()
        val queries = mutableListOf<MovieIdentity>()
        val result = rules.preview(scope(file,listOf(parent)),file,WorkTransfer.Action.PUBLISH,{}, {},
            { name ->
                analyzedNames.add(name)
                if (name == file.name) analyzed(name,"[Arrival][encode]",null) else analyzed(name,"Arrival")
            },{ identity -> queries.add(identity); emptyList() },{false},{})
        assertEquals(listOf(file.name,"Arrival.mkv"),analyzedNames)
        assertEquals(listOf(MovieIdentity("[Arrival][encode]",0),MovieIdentity("Arrival",2016)),queries)
        assertTrue(result.reviews.single().candidates.isEmpty())
        assertNull(result.reviews.single().candidatePolicy.initial(emptyList(),result.reviews.single().hints))
        assertTrue(result.items.isEmpty())
    }

    @Test fun eligibilityAndManualLimitsFollowRecipeNotHostDefaults() {
        val (json,hash) = signedRecipe()
        val altered = JSONObject(json).put("extensions",org.json.JSONArray(listOf("mkv")))
        altered.getJSONObject("manual").put("minLength",5)
        val rules = TransferMovieRecognitionRules.parse(altered.toString(),hash,officialBusiness(hash).ownership)
        val unsupported = source("Media","Arrival.mp4")
        val skipped = rules.preview(scope(unsupported),unsupported,WorkTransfer.Action.RETURN,
            {},{},{error("Not eligible")},{error("Not eligible")},{false},{})
        assertEquals(0,skipped.inspected)
        assertTrue(skipped.reviews.isEmpty())
        val file = source("Media","Arrival.mkv")
        val review = rules.preview(scope(file),file,WorkTransfer.Action.RETURN,{}, {},
            { analyzed(it,"Arrival") },{ listOf(exact) },{false},{}).reviews.single()
        val manual = requireNotNull(review.manualPolicy)
        assertNull(manual.query("abc"))
        assertEquals(MovieIdentity("abcdef",0),manual.query("abcdef"))
    }

    @Test fun officialCatalogUpdates160InPlaceAndEnablesSignedRecipe() {
        val dir = java.nio.file.Files.createTempDirectory("transfer-recognition-update").toFile()
        try {
            val store = com.rexmee.app.storage.ExtensionPackageStore(dir)
            val origin = com.rexmee.app.storage.ExtensionInstallOrigin.OFFICIAL_CATALOG
            val old = File("../tests/fixtures/plugins/MediaOrganizer/1.6.0/MediaOrganizer.rxp")
                .inputStream().use { store.install(store.preview(it,origin),approvePublisher=true) }
            store.setEnabled(old.manifest.id,true)
            assertThrows(IllegalArgumentException::class.java) {
                store.transferRecognitionRules(old.packageHash)
            }
            val catalog = com.rexmee.app.core.plugins.TrustedPluginCatalog.parse(
                File("../../plugins/catalog-v1.json").readBytes())
            val entry = requireNotNull(catalog.find(com.rexmee.app.core.plugins.PluginFamily.EXTENSION,
                old.manifest.id))
            val proposal = com.rexmee.app.core.plugins.TrustedCatalogInstaller(catalog).verifyAndPreview(
                entry,File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()) {
                com.rexmee.app.storage.UnifiedInstallPreview.Extension(store.preview(it,origin))
            }
            val installed = store.install(
                (proposal.preview as com.rexmee.app.storage.UnifiedInstallPreview.Extension).preview,
                approvePublisher=false)
            assertEquals(old.manifest.id,installed.manifest.id)
            assertEquals(old.publisherFingerprint,installed.publisherFingerprint)
            assertEquals("1.18.0",installed.manifest.version)
            assertTrue(installed.enabled)
            assertEquals(installed.packageHash,store.transferRecognitionRules(installed.packageHash).packageHash)
            assertThrows(IllegalArgumentException::class.java) {
                store.transferRecognitionRules(old.packageHash)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun incompleteWrongAreaOrRemovedFileIsRejectedBeforeLookup() {
        val (json,hash) = signedRecipe()
        val rules = TransferMovieRecognitionRules.parse(json,hash,officialBusiness(hash).ownership)
        val file = source("Library","Arrival.mkv")
        for (area in listOf(scope(file).copy(complete=false),scope(file).copy(name="Media"),
            scope(file).copy(entries=emptyList()),scope(file).copy(listedPaths=emptySet()))) {
            assertThrows(IllegalArgumentException::class.java) {
                rules.preview(area,file,WorkTransfer.Action.PUBLISH,
                    {},{},{error("No analysis")},{error("No search")},{false},{})
            }
        }
    }
}
