package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrganizePreviewRulesTest {
    private fun signedRecipe(): Pair<String,String> {
        val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
        val inspected = ExtensionPackageInspector.inspect(bytes.inputStream())
        assertTrue(inspected.publisherSignatureVerified)
        assertEquals(MediaOrganizerRules.OFFICIAL_PUBLISHER,inspected.publisherFingerprint)
        assertEquals("1.18.0",inspected.manifest.version)
        return ExtensionPackageInspector.capabilityRuleJson(bytes,inspected,
            MediaOrganizerRules.CAPABILITY,MediaOrganizerRules.ENTRY,OrganizePreviewRules.OPERATION) to
            inspected.packageSha256
    }

    private val folder = ScannedCloudItem("Media","folder","root","/Media/Selected","Selected",true,null)
    private fun file(id: String, name: String, parent: ScannedCloudItem? = folder) =
        ScannedCloudItem("Media",id,parent?.fid ?: "root",
            (parent?.path ?: "/Media") + "/" + name,name,false,100L)
    private val tagged = file("tagged","Arrival (2016) {tmdb-329865}.mkv")
    private val untagged = file("untagged","Dune.2021.mp4")
    private val nonVideo = file("txt","readme.txt")
    private val episode = file("episode","Show.S01E02.mkv")
    private val outside = file("outside","Outside.mkv",null)
    private val invalid = file("invalid","Bad {tmdb-3} {tmdb-4}.mkv")
    private val area = ScannedArea("Media","root",listOf(folder,tagged,untagged,nonVideo,episode,outside,invalid),
        true,"fixture",false,setOf("/Media","/Media/Selected"))
    private fun title(id: Int, year: String, type: String = "movie") =
        DiscoveryTitle(id,"Dune","Dune","",year,null,null,type)
    private val exact = title(438631,"2021")
    private val older = title(841,"1984")

    private fun analyze(name: String) = FilenameAnalysis("org.rexmee.media-intelligence","fixture",
        ExtensionMediaEngine.PARSE,name,"Dune",2021,"mp4","",emptyList(),emptyList())

    @Test fun signedPreviewRetainsScopeAndAmbiguity() {
        val (json,hash) = signedRecipe()
        val rules = OrganizePreviewRules.parse(json,hash,officialBusiness(hash).ownership)
        val queries = mutableListOf<MovieIdentity>()
        val identified = mutableListOf<Int>()
        val result = rules.preview(area,listOf(folder,tagged,nonVideo),{},
            { name -> assertTrue(name in setOf(untagged.name,tagged.name)); analyze(name) },
            { file,id -> identified.add(id); MediaAutoItem(file,"Arrival",2016,id,null,"Arrival") },
            { query -> queries.add(query); listOf(older,exact,exact,title(5,"2021","tv"),title(-1,"2021")) },
            {false},{})
        assertEquals(listOf(329865),identified)
        assertEquals(listOf(MovieIdentity("Dune",2021)),queries)
        assertEquals(listOf(tagged),result.items.map { it.source })
        assertEquals(untagged,result.reviews.single().source)
        val review = result.reviews.single()
        assertEquals(listOf(exact,older),review.candidates)
        assertNull(requireNotNull(review.candidatePolicy).initial(review.candidates,review.hints))
        assertEquals(4,result.inspected)
        assertEquals(3,result.skipped.size)
        assertTrue(result.skipped.any { "源文件与作品夹身份不一致" in it })
        assertTrue(result.skipped.any { episode.path in it })
        assertTrue(result.skipped.any { nonVideo.path in it })
        assertEquals(hash,result.organizePreviewHash)
        assertTrue(result.items.none { it.source == outside })
    }

    @Test fun verifiedScopeCannotExpandOrUseIncompleteDescendants() {
        val (json,hash) = signedRecipe()
        val rules = OrganizePreviewRules.parse(json,hash,officialBusiness(hash).ownership)
        for (snapshot in listOf(area.copy(complete=false),area.copy(listedPaths=setOf("/Media")),
            area.copy(entries=area.entries+tagged))) {
            assertThrows(IllegalArgumentException::class.java) {
                rules.preview(snapshot,listOf(folder),{}, { error("No lookup") },
                    {_,_->error("No detail")}, {error("No search")},{false},{})
            }
        }
    }

    @Test fun interpreterUsesDeclaredExtensionsAndNotHardcodedVideoSet() {
        val (json,hash) = signedRecipe()
        // Deliberately altered recipe only for the interpreter unit test. Production loads signed bytes.
        val edited = JSONObject(json).put("extensions",org.json.JSONArray(listOf("mkv"))).toString()
        val rules = OrganizePreviewRules.parse(edited,hash,officialBusiness(hash).ownership)
        val result = rules.preview(area,listOf(untagged),{}, { error("Not selected") },
            {_,_->error("Not selected")},{error("Not selected")},{false},{})
        assertEquals(0,result.inspected)
        assertTrue(result.items.isEmpty() && result.reviews.isEmpty())
    }
}
