import com.rexmee.app.core.*

fun main() {
    val builtin = SitePluginSpec("hmxz", "海绵小站", "1.2.0", "https://www.hmxz.org/", null,
        setOf(SitePluginCapability.OPEN), builtin = true)
    val filmy = SitePluginSpec("filmy-hub", "Filmy-Hub", "0.3.0", "https://filmy-hub.com/", null,
        setOf(SitePluginCapability.OPEN))
    val all = listOf(builtin, filmy)
    check(SourceHomeIndex.build(all, emptyList()).map { it.name } == listOf("海绵小站", "Filmy-Hub"))
    val old = SourceBookmark("saved-hmxz", "收藏的海绵小站", "https://www.hmxz.org/forum/")
    val merged = SourceHomeIndex.build(all, listOf(old))
    check(merged.size == 2)
    check(merged[0].recordId == "saved-hmxz" && merged[0].pluginId == "hmxz")
    check(merged[0].name == "海绵小站")
    check(merged[1].pluginId == "filmy-hub")
    val unknown = SourceBookmark("other", "私人资源站", "https://private.example.com/")
    val custom = SourceHomeIndex.build(all, listOf(unknown))
    check(custom.size == 3 && custom[0].pluginId == null && custom[0].name == "私人资源站")
    val collision = SitePluginSpec("another-hmxz", "仿冒来源", "1.0.0", "https://www.hmxz.org/", null,
        setOf(SitePluginCapability.OPEN))
    val ambiguous = SourceHomeIndex.build(all + collision, listOf(old))
    check(ambiguous.size == 4 && ambiguous.first().pluginId == null)
    check(SourceHomeIndex.build(emptyList(), emptyList()).isEmpty())
    check(SourceHomeIndex.build(emptyList(), listOf(old)).single().recordId == "saved-hmxz")
    println("PASS SourceHomeSmoke")
}
