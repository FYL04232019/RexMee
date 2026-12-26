// Run with app_process in a disposable API 35 emulator, using D8 classes compiled
// from the app and a writable directory containing the actual signed archives.
package com.rexmee.app.core.extensions

import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.storage.ExtensionInstallOrigin
import com.rexmee.app.storage.ExtensionPackageStore
import java.io.File

fun main(args: Array<String>) {
    val dir = File(args.single())
    val store = ExtensionPackageStore(File(dir,"store").also { check(it.mkdir()) })
    println("Android SDK ${android.os.Build.VERSION.SDK_INT}, ICU ${android.icu.util.VersionInfo.ICU_VERSION}")
    val rules = mutableMapOf<String,String>()
    for ((name,entry) in listOf("MediaOrganizer" to "publishLibraryFile",
        "MediaIntelligence" to "planMovieName","TMDB" to "discover")) {
        fun install(prefix: String) = store.install(File(dir,"$prefix$name.rxp").inputStream().use {
            store.preview(it,ExtensionInstallOrigin.OFFICIAL_CATALOG)
        },approvePublisher=true)
        val old = install("old")
        val id = old.manifest.id
        store.setEnabled(id,true)
        val now = install("")
        check(now.enabled && old.publisherFingerprint == now.publisherFingerprint)
        val cap = now.manifest.capabilities.single { it.entry == entry }.id
        rules[name] = store.operationData(id,cap,entry,now.packageHash,"hierarchy")
        if (name == "MediaIntelligence") rules["profile"] = store.operationData(id,cap,entry,now.packageHash,null)
        println("$id ${old.manifest.version} -> ${now.manifest.version} ${now.packageHash}")
    }
    val mi = HierarchyIndex(rules.getValue("MediaIntelligence"), rules.getValue("profile"))
    val policy = store.workBusinessRules(requireNotNull(store.find(MediaOrganizerRules.PLUGIN_ID)).packageHash)
    val catalog = HierarchyCatalog(rules.getValue("TMDB"),"zh-CN") { error("network disabled") }
    HierarchyRecipe(rules.getValue("MediaOrganizer"),policy,mi,catalog) {}
    val file = "Stranger.Things.S01E01.HD2160P.BluRay.AAC5.1.H264.CHS-ENG.星球放映室4K小组@一番.mp4"
    val src = mi.parse(ScannedCloudItem("Media","video","folder","/Media/$file",file,false,10L),
        emptyList(),policy.ownershipRules.identity)
    check(src.query == "Stranger Things" && src.branch == 1 && src.numbers == 1..1)
    val name = mi.name(src,"怪奇物语",2016,66732)
    check(name.index == "S01E01")
    println("PASS ${name.filename}")
}
