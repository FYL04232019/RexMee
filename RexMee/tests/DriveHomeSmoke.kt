import com.rexmee.app.core.*

fun main() {
    val quark = DrivePluginSpec("quark", "夸克网盘", "1.0.0", "https://pan.quark.cn/", setOf(DrivePluginCapability.WEB_LOGIN))
    val cloud = DrivePluginSpec("cloud-other", "其他网盘", "1.0.0", "https://drive.example.com/", setOf(DrivePluginCapability.WEB_LOGIN))
    val legacy = DriveBookmark("old-1", "原有夸克", "https://pan.quark.cn/list#/list/all")
    val all = listOf(quark, cloud)
    check(DriveHomeIndex.build(all, emptySet(), emptyList()).isEmpty())
    val migrated = DriveHomeIndex.build(all, emptySet(), listOf(legacy))
    check(migrated.size == 1 && migrated[0].recordId == "old-1" && migrated[0].pluginId == "quark")
    check(migrated[0].name == "夸克网盘")
    val added = DriveHomeIndex.build(all, setOf("quark", "cloud-other"), listOf(legacy))
    check(added.size == 2 && added.map { it.pluginId } == listOf("quark", "cloud-other"))
    val custom = DriveBookmark("custom", "我的云盘", "https://a.example.com/")
    val entries = DriveHomeIndex.build(all, setOf("quark"), listOf(custom, legacy))
    check(entries.size == 2 && entries[0].pluginId == null && entries[0].name == "我的云盘")
    check(entries[1].recordId == "old-1")
    check(DriveHomeIndex.build(all, setOf("quark"), emptyList()).single().recordId == null)
    check(DriveHomeIndex.build(all, emptySet(), emptyList()).isEmpty())
    val lookalike = DrivePluginSpec("another-quark", "仿冒命名", "1.0.0", "https://pan.quark.cn/", setOf(DrivePluginCapability.WEB_LOGIN))
    val ambiguous = DriveHomeIndex.build(listOf(quark, lookalike), emptySet(), listOf(legacy))
    check(ambiguous.single().pluginId == null) // Never choose an ambiguous website plugin.
    println("PASS DriveHomeSmoke")
}
