package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

internal fun signedBusinessRuleJson(operation: String): Pair<String,String> {
    val bytes = File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
    val pkg = ExtensionPackageInspector.inspect(bytes.inputStream())
    require(pkg.publisherSignatureVerified && pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER)
    return ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,MediaOrganizerRules.CAPABILITY,
        MediaOrganizerRules.ENTRY,operation) to pkg.packageSha256
}

internal fun officialBusiness(hash: String? = null): WorkBusinessPolicy {
    val (json,actual) = signedBusinessRuleJson(WorkBusinessPolicy.OPERATION)
    val key = hash ?: actual
    return WorkBusinessPolicy.parse(json,key,officialWorkPolicy(key),signedBusinessRuleJson(DirectoryPolicy.OPERATION).first)
}
internal fun officialAssets(hash: String? = null): ScrapePlanRules {
    val bytes=File("../../plugins/metadata/MediaOrganizer.rxp").readBytes()
    val pkg=ExtensionPackageInspector.inspect(bytes.inputStream())
    val json=ExtensionPackageInspector.capabilityRuleJson(bytes,pkg,ScrapePlanRules.CAPABILITY,ScrapePlanRules.ENTRY)
    val key=hash ?: pkg.packageSha256
    return ScrapePlanRules.parse(json,key,officialBusiness(key))
}
internal fun officialPreview(hash: String? = null): OrganizePreviewRules {
    val (json,actual)=signedBusinessRuleJson(OrganizePreviewRules.OPERATION)
    val key=hash ?: actual
    return OrganizePreviewRules.parse(json,key,officialBusiness(key).ownership)
}

class WorkBusinessPolicyTest {
    @Test fun changedRecipeChangesActualOwnershipAndCompanionNaming() {
        val (json,hash) = signedBusinessRuleJson(WorkBusinessPolicy.OPERATION)
        val directoryJson=signedBusinessRuleJson(DirectoryPolicy.OPERATION).first
        val original=WorkBusinessPolicy.parse(json,hash,officialWorkPolicy(hash),directoryJson)
        val changed=JSONObject(json)
        changed.getJSONObject("ownership").put("subtitle","\\.(srt)")
        changed.getJSONObject("companions").put("defaultLanguage","mul")
        val edited=WorkBusinessPolicy.parse(changed.toString(),"edited",officialWorkPolicy("edited"),directoryJson)
        fun row(name:String) = ScannedCloudItem("Media",name,"w","/Media/Film/$name",name,false,42)
        val video=row("Film.mkv")
        val subtitle=row("Film.srt")
        val chinese=row("乱码.无关.zh.SuP")
        val rows=listOf(video,subtitle,chinese)
        val area=ScannedArea("Media","m",rows,true,"")
        val canonical="New (2016) {tmdb-1}.mkv"
        val first=original.ownership.classify(video,rows,canonical,1,"Film",false)
        val second=edited.ownership.classify(video,rows,canonical,1,"Film",false)
        assertTrue(chinese.fid in first.names)
        assertFalse(chinese.fid in second.names)
        assertTrue(chinese in second.retained)
        val a=original.companions.candidates(area,video).single { it.source==subtitle }
        val b=edited.companions.candidates(area,video).single { it.source==subtitle }
        assertTrue(a.selectable && b.selectable)
        assertEquals(canonical.removeSuffix(".mkv")+".und.srt",original.companions.targetName(canonical,a))
        assertEquals(canonical.removeSuffix(".mkv")+".mul.srt",edited.companions.targetName(canonical,b))
        assertThrows(IllegalArgumentException::class.java) { edited.companions.targetName(canonical,a) }
    }

    @Test fun oldPackageCannotProvideCurrentBusinessRules() {
        val root=Files.createTempDirectory("organizer-business").toFile()
        try {
            val store=ExtensionPackageStore(root)
            val old=File("../tests/fixtures/plugins/MediaOrganizer/1.9.0/MediaOrganizer.rxp").inputStream().use {
                store.install(store.preview(it),approvePublisher=true)
            }
            store.setEnabled(old.manifest.id,true)
            assertThrows(IllegalArgumentException::class.java) { store.workBusinessRules(old.packageHash) }
            val current=File("../../plugins/metadata/MediaOrganizer.rxp").inputStream().use {
                store.install(store.preview(it),approvePublisher=true)
            }
            assertEquals("1.18.0",current.manifest.version)
            assertEquals(current.packageHash,store.workBusinessRules(current.packageHash).packageHash)
            assertThrows(IllegalArgumentException::class.java) { store.workBusinessRules(old.packageHash) }
            store.setEnabled(current.manifest.id,false)
            assertThrows(IllegalArgumentException::class.java) { store.workBusinessRules(current.packageHash) }
        } finally { root.deleteRecursively() }
    }
}
