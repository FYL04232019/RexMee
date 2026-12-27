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
        val sample = "[x265 高码]记忆中的玛妮.2014.BluRay.1080P.H265.10bit.mp4"
        if (name == "MediaIntelligence") {
            val failure = runCatching { store.runMovieNaming(id,sample,"记忆中的玛妮",2014,42) }.exceptionOrNull()
            check(failure?.message == FilenameParameters.UPDATE)
        }
        val now = install("")
        if (name == "MediaIntelligence") {
            val parsed = store.runMediaCapability(id,ExtensionMediaEngine.PARSE,sample)
            val planned = store.runMovieNaming(id,sample,"记忆中的玛妮",2014,42)
            check(parsed.fields() == planned.reviewParameters.associate { it.field to it.value })
            check(parsed.tags.filter { it.field == "videoCodec" }.map { it.original } == listOf("x265","H265"))
            check(planned.filename == "记忆中的玛妮 (2014) {tmdb-42} - BluRay.1080p.H265.10bit.mp4")
            check(planned.filename == store.runMovieNaming(id,planned.filename,"记忆中的玛妮",2014,42).filename)
            println(planned.filename)
        }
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
    val file = "Stranger.Things.S01E01.HD2160P.BluRay.AAC5.1.H264.x264.CHS-ENG.星球放映室4K小组@一番.mp4"
    val src = mi.parse(ScannedCloudItem("Media","video","folder","/Media/$file",file,false,10L),
        emptyList(),policy.ownershipRules.identity)
    check(src.query == "Stranger Things" && src.branch == 1 && src.numbers == 1..1)
    val name = mi.name(src,"怪奇物语",2016,66732)
    check(name.index == "S01E01")
    check(name.filename.endsWith("S01E01 - BluRay.2160p.H264.AAC5.1.mp4"))
    println("PASS ${name.filename}")
}
