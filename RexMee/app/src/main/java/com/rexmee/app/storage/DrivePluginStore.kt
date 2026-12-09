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
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.rexmee.app.storage.PluginVersionPolicy
import java.util.zip.ZipInputStream

/** Data-only .rxp drive manifests; separate namespace from resource-site plugins. */
class DrivePluginStore(private val context: Context) {
    private val root = context.getDir("drive_plugins", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("rexmee_drive_plugins_v1", Context.MODE_PRIVATE)
    private val idPattern = Regex("[a-z][a-z0-9-]{2,47}")
    private fun activeFile(id: String): File { require(idPattern.matches(id)); return File(root, id + ".rxp") }
    private fun backupFile(id: String) = File(root, id + ".rollback")
    private fun pendingFile(id: String) = File(root, id + ".pending")
    private fun backupPending(id: String) = File(root, id + ".rollback.pending")
    private fun switchPending(id: String) = File(root, id + ".rollback.switch")

    private fun parseManifest(bytes: ByteArray): DrivePluginSpec {
        require(bytes.size <= 16384) { "网盘插件清单过大" }
        val j = JSONObject(bytes.toString(Charsets.UTF_8))
        val schema = j.getInt("schemaVersion")
        require(schema in 1..3 && j.getString("kind") == "drive") { "网盘插件协议不兼容" }
        val keys = setOf("schemaVersion", "kind", "id", "name", "version", "baseUrl", "capabilities")
        val expectedKeys = when (schema) {
            3 -> keys + setOf("folderPageSize", "searchPageSize")
            2 -> keys + "folderPageSize"
            else -> keys
        }
        require(j.keys().asSequence().toSet() == expectedKeys) {
            "网盘插件存在未知字段"
        }
        val array = j.getJSONArray("capabilities")
        val names = (0 until array.length()).map { array.getString(it) }
        val expectedCapabilities = when (schema) {
            3 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH")
            2 -> listOf("WEB_LOGIN", "FOLDER_LIST")
            else -> listOf("WEB_LOGIN")
        }
        require(names == expectedCapabilities) {
            "网盘插件能力不受支持"
        }
        val pageSize = if (schema >= 2) j.get("folderPageSize") as? Int
            ?: throw IllegalArgumentException("无效的目录分页配置") else null
        val searchPageSize = if (schema == 3) j.get("searchPageSize") as? Int
            ?: throw IllegalArgumentException("无效的搜索分页配置") else null
        return DrivePluginSpec(j.getString("id"), j.getString("name"),
            j.getString("version"), j.getString("baseUrl"),
            names.map(DrivePluginCapability::valueOf).toSet(), pageSize, searchPageSize)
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
            val spec = parseManifest(manifest.toByteArray())
            if (spec.folderPageSize != null) {
                require(bytes.contentEquals(builtinArchive)) { "目录读取只允许使用 APK 内置的夸克插件" }
            }
            return spec to bytes
        }
    }

    private val builtinArchive by lazy { context.assets.open("drive_plugins/quark.rxp").use { it.readBytes() } }
    private val legacyQuarkArchive by lazy { context.assets.open("drives/Quark.rxp").use { it.readBytes() } }
    private val bundledSpec by lazy { builtinArchive.inputStream().use { extract(it).first } }
    private fun bundledBytes(): ByteArray = builtinArchive
    private fun bundled(): DrivePluginSpec = bundledSpec
    private fun verified(file: File, id: String): Pair<DrivePluginSpec, ByteArray> {
        require(file.isFile && file.length() in 1..65536) { "网盘插件文件缺失" }
        val result = file.inputStream().use { extract(it) }
        require(result.first.id == id) { "网盘插件文件身份不匹配" }
        return result
    }
    private fun writePending(file: File, id: String, bytes: ByteArray) {
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        verified(file, id)
    }
    private fun commitFile(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Finish only snapshots whose active swap already committed. Pending packages never run. */
    private fun recoverInterruptedWrites() {
        root.listFiles().orEmpty().filter { it.name.endsWith(".rollback.pending") }.forEach { file ->
            val id = file.name.removeSuffix(".rollback.pending")
            if (!idPattern.matches(id)) return@forEach
            try {
                val prior = verified(file, id).first
                val active = verified(activeFile(id), id).first
                if (active.sameIdentity(prior) &&
                    PluginVersionPolicy.compare(active.version, prior.version) > 0) {
                    commitFile(file, backupFile(id))
                }
            } catch (_: Exception) { /* fail closed */ }
            file.delete()
        }
        root.listFiles().orEmpty().filter { it.name.endsWith(".rollback.switch") }.forEach { file ->
            val id = file.name.removeSuffix(".rollback.switch")
            if (!idPattern.matches(id)) return@forEach
            try {
                val oldActive = verified(file, id).first
                val active = verified(activeFile(id), id).first
                val backup = verified(backupFile(id), id).first
                if (active.sameIdentity(oldActive) && active.version == backup.version &&
                    active.version != oldActive.version) commitFile(file, backupFile(id))
            } catch (_: Exception) { /* fail closed */ }
            file.delete()
        }
        // A staged active file is never installed during recovery.
        root.listFiles().orEmpty().filter { it.name.endsWith(".pending") &&
            !it.name.endsWith(".rollback.pending") }.forEach { it.delete() }
    }

    private fun override(id: String): DrivePluginSpec? = try {
        val file = activeFile(id)
        if (!file.isFile) null else {
            val (spec, bytes) = verified(file, id)
            // The previous official v1 archive has the same identity and session. The
            // APK upgrade supplies its new built-in capability without rewriting preferences.
            spec.takeUnless { isBuiltin(id) && bytes.contentEquals(legacyQuarkArchive) }
        }
    } catch (_: Exception) { null }

    @Synchronized fun all(): List<DrivePluginSpec> {
        recoverInterruptedWrites()
        val builtin = bundled()
        val listed = mutableListOf(override(builtin.id) ?: builtin)
        root.listFiles()?.filter { it.name.endsWith(".rxp") && it.name != "${builtin.id}.rxp" }
            ?.forEach { file -> try { file.inputStream().use { extract(it).first }.let { listed.add(it) } }
                catch (_: Exception) { /* invalid plugins never run */ } }
        return listed.sortedBy { it.name }
    }

    fun isBuiltin(id: String): Boolean = id == bundled().id
    fun hasBuiltinOverride(id: String): Boolean = isBuiltin(id) && activeFile(id).isFile
    fun isEnabled(id: String): Boolean = prefs.getBoolean("enabled:$id", isBuiltin(id))
    @Synchronized fun setEnabled(id: String, enabled: Boolean) {
        require(all().any { it.id == id }) { "网盘插件不存在" }
        require(prefs.edit().putBoolean("enabled:$id", enabled).commit()) { "网盘插件状态保存失败" }
    }
    /** Explicit home pin; installed plugins are not automatically presented as connected accounts. */
    fun addedIds(): Set<String> = all().filter { prefs.getBoolean("added:${it.id}",
        prefs.contains("stage:${it.id}") || prefs.contains("enabled:${it.id}")) }.map { it.id }.toSet()
    @Synchronized fun setAdded(id: String, added: Boolean) {
        require(find(id) != null) { "网盘插件不存在" }
        require(prefs.edit().putBoolean("added:$id", added).commit()) { "网盘首页状态保存失败" }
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

    /** Fully verified staging, then one atomic swap of the active version. */
    @Synchronized fun install(spec: DrivePluginSpec, bytes: ByteArray) {
        val checked = ByteArrayInputStream(bytes).use { extract(it).first }
        require(checked == spec) { "插件内容变化，请重新导入" }
        val previous = find(spec.id)
        if (previous != null) {
            require(previous.sameIdentity(spec)) { "网盘站点或权限改变，拒绝静默升级" }
            val newer = PluginVersionPolicy.compare(spec.version, previous.version)
            require(newer >= 0) { "拒绝降低网盘插件版本" }
            if (newer == 0) {
                require(previous == spec) { "相同版本内容不一致" }
                return
            }
        }
        val target = activeFile(spec.id)
        val staged = pendingFile(spec.id)
        val backStaged = backupPending(spec.id)
        staged.delete()
        backStaged.delete()
        try {
            writePending(staged, spec.id, bytes)
            val previousBytes = when {
                target.isFile -> verified(target, spec.id).second
                isBuiltin(spec.id) -> bundledBytes()
                else -> null
            }
            if (previousBytes != null) writePending(backStaged, spec.id, previousBytes)
            // Committing staged -> target never removes the old active on failure.
            commitFile(staged, target)
            if (previousBytes != null) commitFile(backStaged, backupFile(spec.id))
            if (previous == null) require(prefs.edit()
                .putBoolean("enabled:" + spec.id, false).commit()) { "初次导入状态保存失败" }
            // Do NOT reset stage, added-home state or WebView cookies on upgrade.
        } finally {
            staged.delete()
            // If the active swap succeeded, preserve the prior snapshot for the
            // recovery routine to commit on the next read.
            val committed = try { verified(target, spec.id).first.version == spec.version }
                catch (_: Exception) { false }
            if (!committed) backStaged.delete()
        }
    }

    @Synchronized fun rollbackVersion(id: String): String? {
        val active = find(id) ?: return null
        return try {
            val previous = verified(backupFile(id), id).first
            require(previous.sameIdentity(active) && previous.version != active.version)
            previous.version
        } catch (_: Exception) { null }
    }

    /** Swaps two complete verified versions while keeping session/home preference state. */
    @Synchronized fun rollback(id: String): DrivePluginSpec {
        val active = find(id) ?: throw IllegalArgumentException("网盘插件不存在")
        val prior = verified(backupFile(id), id)
        require(active.sameIdentity(prior.first) && active.version != prior.first.version) {
            "没有可回退的网盘插件版本"
        }
        val currentBytes = if (activeFile(id).isFile) verified(activeFile(id), id).second
            else bundledBytes()
        val staged = pendingFile(id)
        val switch = switchPending(id)
        staged.delete()
        switch.delete()
        try {
            writePending(staged, id, prior.second)
            writePending(switch, id, currentBytes)
            commitFile(staged, activeFile(id))
            commitFile(switch, backupFile(id))
        } finally {
            staged.delete()
            // If active was replaced, recovery will finalize the prior version;
            // otherwise the old active+rollback remain untouched.
            val committed = try { verified(activeFile(id), id).first.version == prior.first.version }
                catch (_: Exception) { false }
            if (!committed) switch.delete()
        }
        return requireNotNull(find(id))
    }

    /** No cloud, account, Cookie or other plugin data is deleted. */
    @Synchronized fun uninstall(id: String) {
        require(!isBuiltin(id)) { "内置网盘插件不可卸载" }
        require(find(id) != null) { "网盘插件不存在" }
        require(activeFile(id).delete()) { "网盘插件删除失败" }
        backupFile(id).delete()
        pendingFile(id).delete()
        backupPending(id).delete()
        switchPending(id).delete()
        require(prefs.edit().remove("enabled:" + id).remove("added:" + id)
            .remove("stage:" + id).commit()) { "插件卸载状态保存失败" }
    }

    @Synchronized fun resetBuiltin(id: String) {
        require(isBuiltin(id)) { "不是内置网盘插件" }
        val current = activeFile(id)
        require(!current.exists() || current.delete()) { "无法恢复内置插件" }
        backupFile(id).delete()
        pendingFile(id).delete()
        backupPending(id).delete()
        switchPending(id).delete()
    }
}
