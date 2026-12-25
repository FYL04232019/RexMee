package com.rexmee.app.core.extensions

import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FolderPublicationRulesTest {
    private val wrapper = ScannedCloudItem("Library","us","root","/Library/US","US",true,null)
    private val movie = ScannedCloudItem("Library","work","us","/Library/US/Arrival","Arrival",true,null)
    private val film = ScannedCloudItem("Library","film","work","/Library/US/Arrival/Arrival.2016 {tmdb-329865}.mkv",
        "Arrival.2016 {tmdb-329865}.mkv",false,123L)
    private val sibling = ScannedCloudItem("Library","outside","root","/Library/outside","outside",true,null)
    private val other = ScannedCloudItem("Library","other","us","/Library/US/Other","Other",true,null)
    private val otherFilm = film.copy(fid="otherFilm",parentFid="other",path=other.path+"/Other {tmdb-12}.mkv",name="Other {tmdb-12}.mkv")
    private val version = film.copy(fid="version",path=movie.path+"/Arrival.2160p {tmdb-329865}.mkv",name="Arrival.2160p {tmdb-329865}.mkv")

    private fun recipes(): Pair<FolderPublicationRules,TransferMovieRecognitionRules> {
        val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
        val pkg = ExtensionPackageInspector.inspect(bytes.inputStream())
        assertTrue(pkg.publisherSignatureVerified)
        assertEquals(MediaOrganizerRules.OFFICIAL_PUBLISHER,pkg.publisherFingerprint)
        assertEquals("1.11.0",pkg.manifest.version)
        fun rule(operation: String) = ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,
            MediaOrganizerRules.CAPABILITY,MediaOrganizerRules.ENTRY,operation)
        return FolderPublicationRules.parse(rule(FolderPublicationRules.OPERATION),pkg.packageSha256) to
            TransferMovieRecognitionRules.parse(rule(TransferMovieRecognitionRules.OPERATION),pkg.packageSha256,officialBusiness(pkg.packageSha256).ownership)
    }

    private fun area(rows: List<ScannedCloudItem>, paths: Set<String>) =
        ScannedArea("Library","root",rows,true,"fixture",false,paths)
    private val initial = area(listOf(wrapper,movie,other,sibling),setOf("/Library",wrapper.path))
    private val expanded = area(initial.entries + listOf(film,version,otherFilm),initial.listedPaths + setOf(movie.path,other.path))

    @Test fun recursiveDiscoveryReturnsActualParentAndGroupsVersions() {
        val (rule,recognition) = recipes()
        val calls = mutableListOf<Boolean>()
        val scopes = rule.discover(wrapper,recognition,{descend -> calls.add(descend); if(descend) expanded else initial},
            {false},{null})
        assertEquals(listOf(false,true),calls)
        assertEquals(listOf(movie,other),scopes.map { it.folder })
        assertEquals(setOf(film,version),scopes.first().versions.toSet())
        assertEquals(setOf(film,version),scopes.first().rows)
        assertEquals(setOf(otherFilm),scopes.last().rows)
        scopes.first().verify(expanded)
        assertThrows(IllegalArgumentException::class.java) {
            scopes.first().verify(expanded.copy(entries=expanded.entries-version))
        }
    }

    @Test fun nestedDepthDoesNotBecomeExecutionScope() {
        val (rule,recognition) = recipes()
        val container = movie.copy(fid="collection",path=wrapper.path+"/Collection",name="Collection")
        val actual = movie.copy(parentFid=container.fid,path=container.path+"/Arrival")
        val nestedFilm = film.copy(path=actual.path+"/"+film.name)
        val outsideFilm = otherFilm.copy(parentFid=sibling.fid,path=sibling.path+"/"+otherFilm.name)
        val start = area(listOf(wrapper,container,sibling),setOf("/Library",wrapper.path))
        val tree = area(start.entries + listOf(actual,nestedFilm,outsideFilm),
            start.listedPaths + setOf(container.path,actual.path))
        val scope = rule.discover(wrapper,recognition,{if(it) tree else start},{false},{null}).single()
        assertEquals(actual,scope.folder)
        assertEquals(setOf(nestedFilm),scope.rows)
    }

    @Test fun directVideoDoesNotOpenDescendantsEvenWhenPresent() {
        val (rule,recognition) = recipes()
        val directFilm = film.copy(parentFid=wrapper.fid,path=wrapper.path+"/"+film.name)
        val direct = initial.copy(entries=initial.entries+directFilm)
        val scopes = rule.discover(wrapper,recognition,{descend -> assertFalse(descend); direct},{false},{null})
        assertEquals(wrapper,scopes.single().folder)
        assertEquals(listOf(directFilm),scopes.single().versions)
    }

    @Test fun incompleteChangedOrCancelledDiscoveryReturnsNoPlan() {
        val (rule,recognition) = recipes()
        for (invalid in listOf(expanded.copy(complete=false),
            expanded.copy(entries=expanded.entries-other), expanded.copy(listedPaths=expanded.listedPaths-other.path))) {
            assertThrows(Exception::class.java) {
                rule.discover(wrapper,recognition,{if(it) invalid else initial},{false},{null})
            }
        }
        var cancelled = false
        assertThrows(IllegalStateException::class.java) {
            rule.discover(wrapper,recognition,{if(it) { cancelled=true; expanded } else initial},{cancelled},{null})
        }
    }

    @Test fun schemaRefusesBroaderExecutionAndContentReads() {
        val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
        val pkg = ExtensionPackageInspector.inspect(bytes.inputStream())
        val json = ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,MediaOrganizerRules.CAPABILITY,
            MediaOrganizerRules.ENTRY,FolderPublicationRules.OPERATION)
        for ((key,value) in listOf("contentRead" to true,"multiple" to "all","candidate" to "selectedWrapper")) {
            assertThrows(IllegalArgumentException::class.java) {
                FolderPublicationRules.parse(JSONObject(json).put(key,value).toString(),pkg.packageSha256)
            }
        }
    }
}
