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
import com.rexmee.app.core.extensions.ExtensionPackageInspector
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
        require(schema in 1..8 && j.getString("kind") == "drive") { "网盘插件协议不兼容" }
        val keys = setOf("schemaVersion", "kind", "id", "name", "version", "baseUrl", "capabilities")
        val expectedKeys = when (schema) {
            3, 4, 5, 6, 7, 8 -> keys + setOf("folderPageSize", "searchPageSize")
            2 -> keys + "folderPageSize"
            else -> keys
        }
        require(j.keys().asSequence().toSet() == expectedKeys) {
            "网盘插件存在未知字段"
        }
        val array = j.getJSONArray("capabilities")
        val names = (0 until array.length()).map { array.getString(it) }
        val expectedCapabilities = when (schema) {
            8 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE", "FILE_RENAME", "FOLDER_TRASH", "FOLDER_MOVE", "FOLDER_RENAME", "FOLDER_CREATE", "SIDECAR_WRITE")
            7 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE", "FILE_RENAME", "FOLDER_TRASH")
            6 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE", "FILE_RENAME")
            5 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER", "FILE_MOVE")
            4 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH", "SHARE_TRANSFER")
            3 -> listOf("WEB_LOGIN", "FOLDER_LIST", "CLOUD_SEARCH")
            2 -> listOf("WEB_LOGIN", "FOLDER_LIST")
            else -> listOf("WEB_LOGIN")
        }
        require(names == expectedCapabilities) {
            "网盘插件能力不受支持"
        }
        val pageSize = if (schema >= 2) j.get("folderPageSize") as? Int
            ?: throw IllegalArgumentException("无效的目录分页配置") else null
        val searchPageSize = if (schema >= 3) j.get("searchPageSize") as? Int
            ?: throw IllegalArgumentException("无效的搜索分页配置") else null
        return DrivePluginSpec(j.getString("id"), j.getString("name"),
            j.getString("version"), j.getString("baseUrl"),
            names.map(DrivePluginCapability::valueOf).toSet(), pageSize, searchPageSize)
    }

    private fun extract(input: InputStream, catalogSha256: String? = null, installed: Boolean = false): Pair<DrivePluginSpec, ByteArray> {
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
            // Only the previously trusted official 1.7.0 archive gets a reduced manifest.
            val legacy = installed && ExtensionPackageInspector.sha256(bytes) ==
                "7e572d93047e3bde4daddf37078878f876bd8ee88b68e6abcda9d6591efad68b"
            val spec = parseManifest(if (legacy) {
                val data = JSONObject(manifest.toString("UTF-8"))
                data.getJSONArray("capabilities").remove(10)
                data.toString().toByteArray()
            } else manifest.toByteArray())
            if (spec.id == "quark") {
                val hash = ExtensionPackageInspector.sha256(bytes)
                val trusted = catalogSha256 == hash ||
                    (installed && prefs.getBoolean("official-quark:$hash", false))
                require(trusted && spec.searchPageSize != null) { "请从官方插件目录安装夸克网盘" }
            }
            return spec to bytes
        }
    }

    private fun verified(file: File, id: String): Pair<DrivePluginSpec, ByteArray> {
        require(file.isFile && file.length() in 1..65536) { "网盘插件文件缺失" }
        val result = file.inputStream().use { extract(it, installed = true) }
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
                if (active.canReplace(prior) &&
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
                if (active.canReplace(oldActive) && active.version == backup.version &&
                    active.version != oldActive.version) commitFile(file, backupFile(id))
            } catch (_: Exception) { /* fail closed */ }
            file.delete()
        }
        // A staged active file is never installed during recovery.
        root.listFiles().orEmpty().filter { it.name.endsWith(".pending") &&
            !it.name.endsWith(".rollback.pending") }.forEach { it.delete() }
    }

    @Synchronized fun all(): List<DrivePluginSpec> {
        recoverInterruptedWrites()
        return root.listFiles().orEmpty().filter { it.name.endsWith(".rxp") }
            .mapNotNull { file ->
                val id = file.name.removeSuffix(".rxp")
                if (!idPattern.matches(id)) return@mapNotNull null
                runCatching { verified(file, id).first }.getOrNull()
            }.sortedBy { it.name }
    }

    fun isEnabled(id: String): Boolean = prefs.getBoolean("enabled:$id", id == "quark")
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

    internal fun preview(input: InputStream, catalogSha256: String? = null):
        Pair<DrivePluginSpec, ByteArray> = extract(input, catalogSha256)

    @Synchronized internal fun addAfterFirstInstall(id: String) {
        if (!prefs.contains("added:$id")) setAdded(id, true)
    }

    /** Fully verified staging, then one atomic swap of the active version. */
    @Synchronized internal fun install(spec: DrivePluginSpec, bytes: ByteArray,
                                       catalogSha256: String? = null) {
        val checked = ByteArrayInputStream(bytes).use { extract(it, catalogSha256).first }
        require(checked == spec) { "插件内容变化，请重新导入" }
        val previous = find(spec.id)
        if (previous != null) {
            require(previous.canReplace(spec)) { "网盘站点或权限改变，拒绝静默升级" }
            val newer = PluginVersionPolicy.compare(spec.version, previous.version)
            require(newer >= 0) { "拒绝降低网盘插件版本" }
            if (newer == 0) {
                require(previous == spec &&
                    (spec.id != "quark" || verified(activeFile(spec.id), spec.id).second.contentEquals(bytes))) {
                    "相同版本内容不一致"
                }
                return
            }
        }
        if (spec.id == "quark") {
            require(prefs.edit().putBoolean("official-quark:" + requireNotNull(catalogSha256), true)
                .commit()) { "官方目录校验记录保存失败" }
        }
        val target = activeFile(spec.id)
        val staged = pendingFile(spec.id)
        val backStaged = backupPending(spec.id)
        staged.delete()
        backStaged.delete()
        try {
            writePending(staged, spec.id, bytes)
            val previousBytes = if (previous != null) verified(target, spec.id).second else null
            if (previousBytes != null) writePending(backStaged, spec.id, previousBytes)
            // Committing staged -> target never removes the old active on failure.
            commitFile(staged, target)
            if (previousBytes != null) commitFile(backStaged, backupFile(spec.id))
            if (previous == null && spec.id != "quark") require(prefs.edit()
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
            require(previous.canReplace(active) && previous.version != active.version)
            previous.version
        } catch (_: Exception) { null }
    }

    /** Swaps two complete verified versions while keeping session/home preference state. */
    @Synchronized fun rollback(id: String): DrivePluginSpec {
        val active = find(id) ?: throw IllegalArgumentException("网盘插件不存在")
        val prior = verified(backupFile(id), id)
        require(active.canReplace(prior.first) && active.version != prior.first.version) {
            "没有可回退的网盘插件版本"
        }
        val currentBytes = verified(activeFile(id), id).second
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
        require(find(id) != null) { "网盘插件不存在" }
        require(activeFile(id).delete()) { "网盘插件删除失败" }
        backupFile(id).delete()
        pendingFile(id).delete()
        backupPending(id).delete()
        switchPending(id).delete()
        require(prefs.edit().remove("enabled:" + id).remove("added:" + id)
            .remove("stage:" + id).commit()) { "插件卸载状态保存失败" }
    }

}
