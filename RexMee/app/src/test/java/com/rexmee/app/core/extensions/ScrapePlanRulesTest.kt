package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ScrapePlanRulesTest {
    private val title = "Arrival (2016) {tmdb-329865}"
    private val folder = ScannedCloudItem("Media","folder","movies","/Media/Movies/$title",title,true,null)
    private val movie = ScannedCloudItem("Media","film","folder",folder.path+"/$title.mkv","$title.mkv",false,123L)
    private val nfo = ScannedCloudItem("Media","nfo","folder",folder.path+"/$title.nfo","$title.nfo",false,12L)
    private fun area(items: List<ScannedCloudItem>) = ScannedArea("Media","root",listOf(folder,movie)+items,true,"ok")
    private fun recipe() = ZipFile("../publisher-inputs/MediaOrganizer/1.4.0/unsigned.zip").use {
        it.getInputStream(it.getEntry("rules/planScrape.json")).bufferedReader().readText()
    }
    private val details = TmdbMovieMetadata(329865,"Arrival","Arrival","plot",2016,"",8.0,116,"",
        emptyList(),emptyList(),emptyList(),null,"https://image.tmdb.org/t/p/original/a-poster.jpg",
        "https://image.tmdb.org/t/p/original/a-fanart.jpg")
    private val item = MediaAutoItem(movie,"Arrival",2016,329865,null,"Arrival",scrape=details)
    @Test fun signedRecipeActuallyChangesPlanWithoutChangingHost() {
        val original = ScrapePlanRules.parse(recipe(),"hash",officialBusiness("hash"))
        val subject = original.identify(area(listOf(nfo)),movie)
        val plan = original.plan(subject,item,null,null)
        assertEquals(listOf(ScrapeAction.DOWNLOAD,ScrapeAction.DOWNLOAD,ScrapeAction.RETAIN),
            plan.steps.map { it.action })
        assertEquals(nfo.name,plan.steps.last().name)
        val changed = JSONObject(recipe())
        changed.getJSONObject("actions").put("missingAvailable","UNAVAILABLE")
        val newPlan = ScrapePlanRules.parse(changed.toString(),"new",officialBusiness("new")).plan(subject,item,null,null)
        assertEquals(listOf(ScrapeAction.UNAVAILABLE,ScrapeAction.UNAVAILABLE,ScrapeAction.RETAIN),
            newPlan.steps.map { it.action })
        assertThrows(IllegalArgumentException::class.java) {
            original.plan(subject,item,"https://image.tmdb.org/t/p/original/unreviewed.jpg",null)
        }
    }

    @Test fun sameSignedAssetTableControlsIntegratedPreviewAndStandaloneScrape() {
        val original=ScrapePlanRules.parse(recipe(),"hash",officialBusiness("hash"))
        for (action in listOf(WorkTransfer.Action.ORGANIZE,WorkTransfer.Action.PUBLISH,WorkTransfer.Action.RETURN)) {
            val instruction=original.missingWorkStep("poster",item,action)
            assertEquals(ScrapeAction.DOWNLOAD,instruction.action)
            assertEquals("poster.jpg",instruction.name)
            assertEquals(details.posterUrl,instruction.url)
        }
        val changed=JSONObject(recipe()).apply { getJSONObject("actions").put("missingAvailable","UNAVAILABLE") }
        val edit=ScrapePlanRules.parse(changed.toString(),"new",officialBusiness("new"))
        assertEquals(ScrapeAction.UNAVAILABLE,edit.missingWorkStep("poster",item,WorkTransfer.Action.ORGANIZE).action)
        assertThrows(IllegalStateException::class.java) {
            edit.missingWorkStep("poster",item,WorkTransfer.Action.PUBLISH)
        }
        val unavailable=edit.plan(edit.identify(area(listOf(nfo)),movie),item,null,null)
        assertEquals(ScrapeAction.UNAVAILABLE,unavailable.steps.first().action)
        val chosen=TmdbArtworkChoice("/approved.jpg","en",500,750,1,8.0)
        val selected=item.copy(gallery=TmdbArtworkGallery(listOf(chosen),emptyList()),selectedPosterUrl=chosen.originalUrl)
        val names=mapOf("posterFid" to "poster.png")
        assertEquals(chosen.originalUrl,original.approvedReplacements(WorkTransfer.Action.ORGANIZE,selected,names).single().url)
        assertThrows(IllegalStateException::class.java) {
            original.approvedReplacements(WorkTransfer.Action.PUBLISH,selected,names)
        }
        assertTrue(original.approvedReplacements(WorkTransfer.Action.RETURN,selected,names).isEmpty())
    }

    @Test fun sharedDirectoryAndChangedIdentityRejectedBeforePlan() {
        val rules = ScrapePlanRules.parse(recipe(),"hash",officialBusiness("hash"))
        assertThrows(IllegalArgumentException::class.java) {
            rules.identify(area(listOf(movie.copy(fid="other",name="other.mkv",path=folder.path+"/other.mkv"))),movie)
        }
        assertThrows(IllegalStateException::class.java) {
            rules.identify(area(emptyList()),movie.copy(size=456L))
        }
    }

    @Test fun cancelAfterFirstVerifiedWriteReportsPartialWithoutReplanning() {
        val rules = ScrapePlanRules.parse(recipe(),"hash",officialBusiness("hash"))
        var inventory = emptyList<ScannedCloudItem>()
        val approved = ApprovedScrape(rules.plan(rules.identify(area(inventory),movie),item,null,null),emptyList())
        var stopped = false
        val writes = mutableListOf<String>()
        val outcome = MediaScrapeRecovery.execute(approved,{area(inventory)},{byteArrayOf(1,2,3)},
            { _, _, name, data, _ ->
                writes.add(name)
                inventory = listOf(ScannedCloudItem("Media","new","folder",folder.path+"/"+name,name,false,data.size.toLong()))
                stopped = true
                ScrapeUploadResult(true,"verified","new",data.size.toLong())
            },{_,_,_,_->error("No replacement authorized")},{stopped},{})
        assertEquals(listOf("poster.jpg"),writes)
        assertEquals(1,outcome.verifiedWrites)
        assertNotNull(outcome.stoppedReason)
        assertEquals(1,outcome.assetResults.size)
    }

    @Test fun unexpectedDeltaStopsBeforeOtherWrites() {
        val rules = ScrapePlanRules.parse(recipe(),"hash",officialBusiness("hash"))
        var inventory = emptyList<ScannedCloudItem>()
        val approved = ApprovedScrape(rules.plan(rules.identify(area(inventory),movie),item,null,null),emptyList())
        var calls = 0
        val outcome = MediaScrapeRecovery.execute(approved,{area(inventory)},{byteArrayOf(1,2,3)},
            { _, _, name, data, _ ->
                calls++
                inventory = listOf(ScannedCloudItem("Media","new","folder",folder.path+"/"+name,name,false,data.size.toLong()),nfo)
                ScrapeUploadResult(true,"verified","new",data.size.toLong())
            },{_,_,_,_->error("No replacement authorized")},{false},{})
        assertEquals(1,calls)
        assertEquals(1,outcome.verifiedWrites)
        assertNotNull(outcome.stoppedReason)
    }
}
