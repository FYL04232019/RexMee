package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

internal fun officialWorkPlanJson(): Pair<String,String> {
    val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
    val pkg = ExtensionPackageInspector.inspect(bytes.inputStream())
    check(pkg.publisherSignatureVerified && pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER)
    return ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,MediaOrganizerRules.CAPABILITY,
        MediaOrganizerRules.ENTRY,WorkPlanPolicy.OPERATION) to pkg.packageSha256
}

internal fun officialWorkPolicy(hash: String? = null): WorkPlanPolicy =
    officialWorkPlanJson().let { WorkPlanPolicy.parse(it.first,hash ?: it.second) }

class WorkPlanPolicyTest {
    @Test fun organizer119EnablesOnlyReviewedOrganizeAndPublishTargetCreation() {
        val policy = officialWorkPolicy()
        for (action in WorkTransfer.Action.entries) {
            val expected = action in setOf(WorkTransfer.Action.ORGANIZE,WorkTransfer.Action.PUBLISH)
            assertEquals(expected,policy.route(action).createTarget)
            if (expected) {
                assertEquals("/Media/Movies",policy.destinationPath(action))
                assertEquals("/Media/TV Shows",policy.destinationPath(action,series=true))
            }
        }
        val oldBytes = File("../tests/fixtures/plugins/MediaOrganizer/1.18.0/MediaOrganizer.rxp").readBytes()
        val pkg = ExtensionPackageInspector.inspect(oldBytes.inputStream())
        assertTrue(pkg.publisherSignatureVerified)
        val old = WorkPlanPolicy.parse(ExtensionPackageInspector.capabilityRuleJson(oldBytes,pkg,
            MediaOrganizerRules.CAPABILITY,MediaOrganizerRules.ENTRY,WorkPlanPolicy.OPERATION),pkg.packageSha256)
        assertTrue(old.route(WorkTransfer.Action.ORGANIZE).createTarget)
        assertFalse(old.route(WorkTransfer.Action.PUBLISH).createTarget)
    }

    @Test fun officialRuleControlsActualTargetPlacementAndOrderedSteps() {
        val (json,hash) = officialWorkPlanJson()
        val original = WorkPlanPolicy.parse(json,hash)
        val changed = JSONObject(json)
        changed.getJSONObject("actions").getJSONObject("PUBLISH").put("movieTarget","/Media/Films")
        changed.put("phases",org.json.JSONArray(listOf("folder","supply","members","transfer")))
        changed.put("supplyLastExtension","jpg")
        val alternative = WorkPlanPolicy.parse(changed.toString(),"alternate")
        val library = ScannedArea("Library","l",listOf(
            ScannedCloudItem("Library","w","l","/Library/Film","Film",true,null),
            ScannedCloudItem("Library","v","w","/Library/Film/Film.mkv","Film.mkv",false,1L),
            ScannedCloudItem("Library","x","w","/Library/Film/other.txt","other.txt",false,1L)),true,"ok")
        val media = ScannedArea("Media","m",listOf(
            ScannedCloudItem("Media","c","m","/Media/Movies","Movies",true,null),
            ScannedCloudItem("Media","f","m","/Media/Films","Films",true,null)),true,"ok")
        val scan = DualScanResult(library,media,jointlyScanned=true)
        val base = WorkTransfer.Review(WorkTransfer.Action.PUBLISH,"v","Film Renamed",
            mapOf("v" to "New.mkv"),setOf("poster.jpg","movie.nfo"),null,true)
        fun plan(policy: WorkPlanPolicy) = WorkTransfer.preview(scan.workInventory(policy),
            base.copy(destination=policy.destination(scan,base.action)),policy) {}
        val a = plan(original)
        val b = plan(alternative)
        assertEquals("/Media/Movies/Film Renamed",a.finalPath)
        assertEquals("/Media/Films/Film Renamed",b.finalPath)
        assertEquals(listOf("poster.jpg","movie.nfo"),a.steps.filter { it.kind == WorkTransfer.Kind.SUPPLY }.map { it.name })
        assertEquals(listOf("movie.nfo","poster.jpg"),b.steps.filter { it.kind == WorkTransfer.Kind.SUPPLY }.map { it.name })
        assertEquals(WorkTransfer.Kind.MOVE,a.steps[1].kind)
        assertEquals(WorkTransfer.Kind.SUPPLY,b.steps[1].kind)
        assertEquals(setOf("x"),b.retained.map { it.id }.toSet())
        assertEquals("f",b.steps.last().parent)
        assertEquals(WorkTransfer.Kind.TRANSFER,b.steps.last().kind)
    }

    @Test fun aDifferentRecipeCanSelectNewFolderInsteadOfReusingDedicatedFolder() {
        val (json,hash) = officialWorkPlanJson()
        val original = WorkPlanPolicy.parse(json,hash)
        val edited = JSONObject(json)
        edited.getJSONArray("reuse").getJSONObject(0).put("result","new")
        val different = WorkPlanPolicy.parse(edited.toString(),"different")
        val rows = setOf(WorkTransfer.Entry("l","","Library",true),
            WorkTransfer.Entry("m","","Media",true), WorkTransfer.Entry("c","m","Movies",true),
            WorkTransfer.Entry("folder","l","Raw",true), WorkTransfer.Entry("v","folder","Raw.mkv"))
        val inventory = WorkTransfer.Inventory(rows,true,setOf("l","m","c"))
        val review = WorkTransfer.Review(WorkTransfer.Action.PUBLISH,"v","Canonical",
            mapOf("v" to "Canonical.mkv"),emptySet(),"c",true)
        val a = WorkTransfer.preview(inventory,review,original) {}
        val b = WorkTransfer.preview(inventory,review,different) {}
        assertEquals(a.finalPath,b.finalPath)
        assertEquals(WorkTransfer.Kind.RENAME,a.steps.first().kind)
        assertEquals(WorkTransfer.Kind.CREATE,b.steps.first().kind)
        assertEquals("folder",a.steps.last().id)
        assertNotEquals("folder",b.steps.last().id)
    }

    @Test fun absenceDisabledStaleAndUnsupportedRulesNeverFallBack() {
        val root = Files.createTempDirectory("rexmee-work-plan").toFile()
        try {
            val store = ExtensionPackageStore(root)
            fun install(file: File) = file.inputStream().use { store.install(store.preview(it),approvePublisher=true) }
            val old = install(File("../tests/fixtures/plugins/MediaOrganizer/1.8.0/MediaOrganizer.rxp"))
            store.setEnabled(old.manifest.id,true)
            assertThrows(IllegalArgumentException::class.java) { store.workPlanRules(old.packageHash) }
            val current = install(File("../../plugins/metadata/MediaOrganizer.rxp"))
            assertEquals("1.19.0",current.manifest.version)
            assertEquals(current.packageHash,store.workPlanRules(current.packageHash).packageHash)
            assertThrows(IllegalArgumentException::class.java) { store.workPlanRules(old.packageHash) }
            store.setEnabled(current.manifest.id,false)
            assertThrows(IllegalArgumentException::class.java) { store.workPlanRules(current.packageHash) }
            val (json,hash) = officialWorkPlanJson()
            assertThrows(IllegalArgumentException::class.java) {
                WorkPlanPolicy.parse(JSONObject(json).put("overwrite",true).toString(),hash)
            }
            assertThrows(IllegalArgumentException::class.java) {
                WorkPlanPolicy.parse(JSONObject(json).put("phases",org.json.JSONArray(listOf("transfer","folder","members","supply"))).toString(),hash)
            }
        } finally { root.deleteRecursively() }
    }
}
