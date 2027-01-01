package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.plugins.MediaOrganizerProvider
import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DirectoryPolicyTest {
    @Test fun subtitleTypeAndInclusionUseOnlyTheSignedFinalExtensionAndParent() {
        val policy = officialBusiness()
        fun file(name:String) = ScannedCloudItem("Media",name,"work","/Media/raw/$name",name,false,7)
        val movie = file("SawX.蓝光1080P.中英特效字幕.亿万同人字幕组.mp4")
        val subtitles = listOf("Saw.x.2023.1080p.chseng.sup","乱码�.SrT","{}.ASS",
            "S99E20 {tmdb-123}.SsA",".VtT").map(::file)
        val other = listOf("other.sup.jpg","sub","file.","srt","other.nfo","audio.mka").map(::file)
        val folder = file("directory.sup").copy(folder=true,size=null)
        val remote = file("outside.sup").copy(parentFid="other",path="/Media/else/outside.sup")
        val area = ScannedArea("Media","m",subtitles + movie + other + folder + remote,true,"")
        val snapshot = DualScanResult(ScannedArea("Library","l",emptyList(),true,""),area,true)
        val states = MediaOrganizerProvider.DirectoryPresentation.from(snapshot,policy.directory).states
        assertTrue((subtitles + remote).all { states[it.fid] == "字幕文件" })
        assertTrue(other.all { states[it.fid] == "其他文件" })
        assertFalse(folder.fid in states)
        val choices = policy.companions.candidates(area,movie)
        assertEquals(subtitles.toSet(),choices.filter { it.suggested && it.selectable }.map { it.source }.toSet())
        assertTrue(choices.none { it.source == remote || it.source == folder })
        val sup = choices.single { it.source == subtitles.first() }
        assertEquals("Saw X.und.sup",policy.companions.targetName("Saw X.mp4",sup))
        val version = file(movie.name.substringBeforeLast('.') + ".mkv")
        val shared = policy.companions.candidates(area.copy(entries=area.entries+version),movie)
        assertEquals(subtitles.size,shared.count { it.kind == MediaSidecarKind.SUBTITLE && it.selectable && !it.suggested })
        val library = area.copy(name="Library",entries=(subtitles + movie).map { it.copy(area="Library") })
        assertEquals(subtitles.size,policy.companions.candidates(library,library.entries.last()).count { it.suggested })
        assertTrue(policy.companions.candidates(area.copy(complete=false),movie).isEmpty())
    }

    @Test fun changedSignedRulesChangeClassificationAuditAndWriteEligibility() {
        val (json,hash) = signedBusinessRuleJson(WorkBusinessPolicy.OPERATION)
        val original = officialBusiness(hash).directory
        val changed = JSONObject(json)
        val changedDirectory = JSONObject(signedBusinessRuleJson(DirectoryPolicy.OPERATION).first)
        changedDirectory.put("movieFolderPattern","^Film New$")
            .put("replacementKinds",org.json.JSONArray(listOf("fanart")))
            .put("assetWriteNames",org.json.JSONArray(listOf("movie.nfo","fanart.jpg")))
        changed.getJSONObject("ownership").put("videoExtensions",org.json.JSONArray(listOf("mkv")))
        val revised=WorkBusinessPolicy.parse(changed.toString(),"edited",officialWorkPolicy("edited"),changedDirectory.toString()).directory
        assertEquals("Interstellar (2014)",original.auditMovieFolder("Interstellar.2014.2160p.WEB-DL.mkv"))
        assertEquals("Film (2020)",original.auditMovieFolder("Film (2020).mkv"))
        assertEquals(1 to 2,original.episode("Series.S01E02.mkv"))
        assertTrue(original.filenameEpisode("Series.S01E02.mkv"))
        assertTrue(original.movieFolderName("Film (2020)"))
        assertFalse(revised.movieFolderName("Film (2020)"))
        assertTrue(revised.movieFolderName("Film New"))
        assertTrue(original.video("Film.mp4"))
        assertFalse(revised.video("Film.mp4"))
        assertTrue(original.canWriteName("poster.jpg"))
        assertFalse(revised.canWriteName("poster.jpg"))
        assertFalse(revised.replacementName("poster.jpg"))
        assertTrue(revised.replacementName("fanart.jpg"))
        val movies=ScannedCloudItem("Media","c","m","/Media/Movies","Movies",true,null)
        val folder=ScannedCloudItem("Media","w","c","/Media/Movies/Film (2020)","Film (2020)",true,null)
        val video=ScannedCloudItem("Media","v","w","/Media/Movies/Film (2020)/Film (2020).mp4","Film (2020).mp4",false,42)
        val area=ScannedArea("Media","m",listOf(movies,folder,video),true,"")
        val snapshot=DualScanResult(ScannedArea("Library","l",emptyList(),true,""),area,true)
        val a=MediaOrganizerProvider.DirectoryPresentation.from(snapshot,original)
        val b=MediaOrganizerProvider.DirectoryPresentation.from(snapshot,revised)
        assertTrue("v" in a.videos)
        assertFalse("v" in b.videos)
        assertEquals("目录规范",a.states["v"])
        assertEquals("其他文件",b.states["v"])
        assertTrue(b.audit!!.findings.any { it.code == "MOVIE_FOLDER" })
    }

    @Test fun olderBusinessPackageCannotSupplyDirectoryRules() {
        val root=Files.createTempDirectory("organizer-directory").toFile()
        try {
            val store=ExtensionPackageStore(root)
            val old=File("../tests/fixtures/plugins/MediaOrganizer/1.10.0/MediaOrganizer.rxp").inputStream().use {
                store.install(store.preview(it),approvePublisher=true)
            }
            store.setEnabled(old.manifest.id,true)
            assertThrows(IllegalArgumentException::class.java) { store.workBusinessRules(old.packageHash) }
            assertThrows(IllegalArgumentException::class.java) { VerifiedDirectoryScope.current() }
            val current=officialBusiness().directory
            VerifiedDirectoryScope.run(current) { assertSame(current,VerifiedDirectoryScope.current()) }
            assertThrows(IllegalArgumentException::class.java) { VerifiedDirectoryScope.current() }
        } finally { root.deleteRecursively() }
    }
}
