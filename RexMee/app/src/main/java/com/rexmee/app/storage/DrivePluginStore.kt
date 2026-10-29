package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.DriveLoginGuard
import com.rexmee.app.core.DrivePluginCapability
import com.rexmee.app.core.DrivePluginSpec
import com.rexmee.app.core.DriveSessionStage
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Data-only .rxp drive manifests; separate namespace from resource-site plugins. */
class DrivePluginStore(private val context: Context) {
    private val root = context.getDir("drive_plugins", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("rexmee_drive_plugins_v1", Context.MODE_PRIVATE)

    private fun parseManifest(bytes: ByteArray): DrivePluginSpec {
        require(bytes.size <= 16384) { "网盘插件清单过大" }
        val j = JSONObject(bytes.toString(Charsets.UTF_8))
        require(j.getInt("schemaVersion") == 1 && j.getString("kind") == "drive") { "网盘插件协议不兼容" }
        val keys = j.keys().asSequence().toSet()
        require(keys == setOf("schemaVersion", "kind", "id", "name", "version", "baseUrl", "capabilities")) { "网盘插件存在未知字段" }
        val array = j.getJSONArray("capabilities")
        require(array.length() == 1 && array.getString(0) == "WEB_LOGIN") { "网盘插件能力不受支持" }
        return DrivePluginSpec(j.getString("id"), j.getString("name"),
            j.getString("version"), j.getString("baseUrl"), setOf(DrivePluginCapability.WEB_LOGIN))
    }

    private fun extract(input: InputStream): Pair<DrivePluginSpec, ByteArray> {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            require(total <= 65536) { "网盘插件包大小超限" }
            data.write(buffer, 0, read)
        }
        val bytes = data.toByteArray()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val first = zip.nextEntry ?: throw IllegalArgumentException("网盘插件包为空")
            require(first.name == "manifest.json" && !first.isDirectory) { "仅允许根目录 manifest.json" }
            val manifest = ByteArrayOutputStream()
            while (true) {
                val count = zip.read(buffer)
                if (count == -1) break
                require(manifest.size() + count <= 16384) { "插件清单超过限制" }
                manifest.write(buffer, 0, count)
            }
            require(zip.nextEntry == null) { "插件包不允许附带其他文件或脚本" }
            return parseManifest(manifest.toByteArray()) to bytes
        }
    }

    private fun bundled(): DrivePluginSpec = context.assets.open("drive_plugins/quark.rxp").use { extract(it).first }
    private fun override(id: String): DrivePluginSpec? = try {
        val file = java.io.File(root, "$id.rxp")
        if (!file.isFile) null else file.inputStream().use { extract(it).first }
    } catch (_: Exception) { null }

    fun all(): List<DrivePluginSpec> {
        val builtin = bundled()
        val listed = mutableListOf(override(builtin.id) ?: builtin)
        root.listFiles()?.filter { it.name.endsWith(".rxp") && it.name != "${builtin.id}.rxp" }
            ?.forEach { file -> try { file.inputStream().use { extract(it).first }.let { listed.add(it) } }
                catch (_: Exception) { /* invalid plugins never run */ } }
        return listed.sortedBy { it.name }
    }

    fun isEnabled(id: String): Boolean = prefs.getBoolean("enabled:$id", id == bundled().id)
    fun setEnabled(id: String, enabled: Boolean) {
        require(all().any { it.id == id }) { "网盘插件不存在" }
        prefs.edit().putBoolean("enabled:$id", enabled).apply()
        // Login state is advisory only; enabling a plugin does not authenticate the site.
    }
    /** Explicit home pin; installed plugins are not automatically presented as connected accounts. */
    fun addedIds(): Set<String> = all().filter { prefs.getBoolean("added:${it.id}",
        prefs.contains("stage:${it.id}") || prefs.contains("enabled:${it.id}")) }.map { it.id }.toSet()
    fun setAdded(id: String, added: Boolean) {
        require(find(id) != null) { "网盘插件不存在" }
        prefs.edit().putBoolean("added:$id", added).apply()
    }

    fun find(id: String) = all().find { it.id == id }

    fun stage(id: String): DriveSessionStage =
        DriveLoginGuard.legacyStage(prefs.getString("stage:$id", "NOT_STARTED"))

    fun setStage(id: String, next: DriveSessionStage) {
        require(find(id) != null && isEnabled(id)) { "网盘插件未启用" }
        val prior = stage(id)
        val checked = when (next) {
            DriveSessionStage.WEB_REPORTED -> DriveLoginGuard.webReported(prior)
            DriveSessionStage.NOT_STARTED -> DriveLoginGuard.restart(prior)
        }
        prefs.edit().putString("stage:$id", checked.name).apply()
    }

    fun preview(input: InputStream): Pair<DrivePluginSpec, ByteArray> = extract(input)

    /** Install only when no identity or capability changes, explicitly selected by user. */
    fun install(spec: DrivePluginSpec, bytes: ByteArray) {
        val checked = ByteArrayInputStream(bytes).use { extract(it).first }
        require(checked == spec) { "插件内容变化，请重新导入" }
        val previous = find(spec.id)
        if (previous != null) {
            require(previous.sameIdentity(spec)) { "网盘站点或权限改变，拒绝静默升级" }
            val p = previous.versionNumbers(); val n = spec.versionNumbers()
            require(n == p || (0..2).firstOrNull { n[it] != p[it] }?.let { n[it] > p[it] } == true) { "拒绝降低网盘插件版本" }
            if (n == p) {
                // Duplicate import cannot silently replace the canonical manifest with arbitrary same-version bytes.
                require(previous == spec) { "相同版本内容不一致" }
                return
            }
        }
        val dest = java.io.File(root, "${spec.id}.rxp")
        val temp = java.io.File(root, "${spec.id}.pending")
        temp.writeBytes(bytes)
        try {
            require(temp.inputStream().use { extract(it).first } == spec) { "写入后插件校验失败" }
            require(temp.renameTo(dest)) { "插件保存失败" }
            val editor = prefs.edit().putBoolean("enabled:${spec.id}", previous?.let { isEnabled(spec.id) } ?: false)
            // This state is merely a UI hint; plugin updates may reset the hint.
            editor.remove("stage:${spec.id}")
            editor.apply()
        } finally { temp.delete() }
    }
}
