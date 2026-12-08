package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.SitePluginCapability
import com.rexmee.app.core.SitePluginRegistry
import com.rexmee.app.core.SitePluginLifecycle
import com.rexmee.app.core.SitePluginSpec
import com.rexmee.app.core.SiteSearchFormRules
import com.rexmee.app.core.SiteTabbedShares
import com.rexmee.app.core.SiteReadRules
import com.rexmee.app.core.SiteReplyRules
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/** Preview never persists imported bytes or grants permissions. */
data class SitePluginImportPreview(
    val packageBytes: ByteArray,
    val plugin: SitePluginSpec,
    val previousVersion: String?,
    val newCapabilities: Set<SitePluginCapability>,
    val replacesInstalledIds: Set<String>
) {
    val needsConfirmation: Boolean get() = newCapabilities.isNotEmpty() || replacesInstalledIds.isNotEmpty()
}

/** Untrusted external .rexplugin is ONLY a bounded, declarative JSON manifest. */
class SitePluginStore(private val context: Context) {
    private val root = context.getDir("site_plugins", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("rexmee_site_plugins_v1", Context.MODE_PRIVATE)

    // The default site is defined by its bundled .rexplugin, not by a Kotlin adapter.
    // A malformed or absent asset cannot grant permissions to external plugins.
    private val builtins: List<SitePluginSpec> by lazy {
        try { listOf(context.assets.open("plugins/hmxz.rexplugin").use {
            parseManifest(extractManifest(it)).copy(builtin = true)
        }) } catch (_: Exception) { emptyList() }
    }
    private fun builtin(id: String): SitePluginSpec? = builtins.find { it.id == id }

    // Crash recovery: after moving the old manifest aside, a process kill must
    // never make an installed site vanish. Staged, uncommitted files are ignored.
    private fun recoverIncompleteWrites() {
        root.listFiles()?.filter { it.isFile && it.name.endsWith(".rollback") }?.forEach { backup ->
            val id = backup.name.removeSuffix(".rollback")
            if (!id.matches(Regex("[a-z][a-z0-9-]{2,47}"))) return@forEach
            val target = java.io.File(root, "$id.json")
            if (!target.exists()) {
                try { backup.renameTo(target) } catch (_: Exception) { /* never promote staging data */ }
            }
        }
    }
    private fun currentFile(id: String) = java.io.File(root, "$id.json")
    private fun rollbackFile(id: String) = java.io.File(root, "$id.rollback")

    private fun overrideSpec(id: String): SitePluginSpec? {
        val base = builtin(id) ?: return null
        recoverIncompleteWrites()
        val file = currentFile(id)
        if (!file.isFile) return null
        return try { parseManifest(file.readText(Charsets.UTF_8)).takeIf { candidate ->
            candidate.id == base.id && candidate.baseUrl == base.baseUrl &&
                candidate.searchUrlTemplate == base.searchUrlTemplate &&
                candidate.searchFormRules == base.searchFormRules &&
                candidate.readRules != null &&
                candidate.capabilities.all { it in base.capabilities } &&
                (candidate.replyRules == null) == (base.replyRules == null)
        } } catch (_: Exception) { null }
    }
    private fun effective(id: String): SitePluginSpec? {
        val base = builtin(id)
        if (base != null) return overrideSpec(id) ?: base
        return registry().find(id)?.takeIf { registry().isEnabled(id) }
    }
    fun readRules(id: String): SiteReadRules? = effective(id)?.readRules
    fun replyRules(id: String): SiteReplyRules? = effective(id)?.replyRules
    @Synchronized fun resetBuiltinRules(id: String) {
        recoverIncompleteWrites()
        require(builtin(id) != null) { "不是内置站点插件" }
        val previous = rollbackFile(id)
        // Remove recovery material first: a crash after deleting the active file
        // must not silently reinstall a plugin the user explicitly reset.
        if (previous.exists()) require(previous.delete()) { "无法清除内置插件历史版本" }
        val file = currentFile(id)
        if (file.exists()) require(file.delete()) { "重置内置插件规则失败" }
    }
    fun defaultPluginId(): String = registry().enabled().firstOrNull()?.id.orEmpty()
    fun isBuiltin(id: String): Boolean = builtin(id) != null

    @Synchronized fun installed(): List<SitePluginSpec> {
        recoverIncompleteWrites()
        return (root.listFiles() ?: emptyArray())
        .filter { it.isFile && it.name.endsWith(".json") }
        .mapNotNull { file -> try { parseManifest(file.readText(Charsets.UTF_8))
            .takeUnless { isBuiltin(it.id) } } catch (_: Exception) { null } }
        .sortedBy { it.name }
    }

    fun isEnabled(id: String): Boolean = prefs.getBoolean("enabled_$id", false)
    @Synchronized fun setEnabled(id: String, enabled: Boolean) {
        require(installed().any { it.id == id }) { "插件不存在" }
        require(prefs.edit().putBoolean("enabled_$id", enabled).commit()) { "插件状态保存失败" }
    }
    fun registry(): SitePluginRegistry {
        val list = installed()
        val effectiveBuiltins = builtins.map { overrideSpec(it.id)?.copy(builtin = true) ?: it }
        return SitePluginRegistry(list, list.filter { isEnabled(it.id) }.map { it.id }.toSet(), effectiveBuiltins)
    }

    /** Read-only recovery metadata, never promotes an untrusted backup without validation. */
    @Synchronized fun rollbackVersion(id: String): String? {
        require(id.matches(Regex("[a-z][a-z0-9-]{2,47}"))) { "无效插件 ID" }
        recoverIncompleteWrites()
        val previous = rollbackFile(id)
        val current = currentFile(id)
        if (!previous.isFile || !current.isFile) return null
        return try {
            val spec = parseManifest(previous.readText(Charsets.UTF_8))
            val now = parseManifest(current.readText(Charsets.UTF_8))
            SitePluginLifecycle.requireSameOrigin(now, spec)
            if (builtin(id) != null) SitePluginLifecycle.requireSameIdentity(builtin(id)!!, spec)
            spec.version
        } catch (_: Exception) { null }
    }

    /** Exactly one prior version remains available for explicit user-initiated rollback. */
    @Synchronized fun rollback(id: String): SitePluginSpec {
        val version = rollbackVersion(id) ?: throw IllegalArgumentException("没有可回退的历史版本")
        val previousText = rollbackFile(id).readText(Charsets.UTF_8)
        val spec = parseManifest(previousText)
        require(spec.version == version) { "回退记录已变化" }
        replaceManifest(spec.id, previousText)
        return spec
    }

    /** Inspect the exact bounded package bytes that will later be installed. */
    @Synchronized fun preview(stream: InputStream): SitePluginImportPreview {
        val bytes = readBounded(stream, 128 * 1024)
        val manifest = extractManifest(ByteArrayInputStream(bytes))
        val spec = parseManifest(manifest)
        val old = currentFile(spec.id).takeIf { it.isFile }?.let {
            parseManifest(it.readText(Charsets.UTF_8))
        } ?: builtin(spec.id)
        val additions = if (old != null) SitePluginLifecycle.addedCapabilities(old, spec)
            else emptySet()
        if (old != null && old.version != spec.version)
            SitePluginLifecycle.requireUpgrade(old, spec, additions)
        val duplicates = spec.replacesPluginIds.filter { legacyId ->
            val legacy = installed().find { it.id == legacyId } ?: return@filter false
            require(legacy.baseUrl == spec.baseUrl) { "不能跨站点合并已有插件" }
            require(SitePluginLifecycle.compareVersion(spec.version, legacy.version) > 0) {
                "目标版本必须高于被合并的旧插件"
            }
            true
        }.toSet()
        return SitePluginImportPreview(bytes, spec, old?.version, additions, duplicates)
    }

    /** No state changes before all capability and explicit migration approvals are verified. */
    @Synchronized fun install(stream: InputStream,
        approvedAdditions: Set<SitePluginCapability> = emptySet(),
        approvedReplacements: Set<String> = emptySet()): SitePluginSpec {
        recoverIncompleteWrites()
        val manifest = extractManifest(stream)
        val spec = parseManifest(manifest)
        val base = builtin(spec.id)
        // A malicious manifest cannot impersonate or erase a different-origin plugin.
        val legacyInstalled = spec.replacesPluginIds.mapNotNull { legacyId ->
            installed().find { it.id == legacyId }
        }
        legacyInstalled.forEach { legacy ->
            require(legacy.baseUrl == spec.baseUrl) { "不能跨站点合并已有插件" }
            require(SitePluginLifecycle.compareVersion(spec.version, legacy.version) > 0) {
                "目标版本必须高于被合并的旧插件"
            }
        }
        val replacedIds = legacyInstalled.map { it.id }.toSet()
        require(replacedIds == approvedReplacements) { "旧插件合并必须经用户明确确认" }
        if (base != null) {
            // A built-in override cannot change site identity or gain new capabilities.
            SitePluginLifecycle.requireSameIdentity(base, spec)
        }
        val file = currentFile(spec.id)
        val existingText = if (file.isFile) file.readText(Charsets.UTF_8) else null
        val old = existingText?.let { parseManifest(it) } ?: base
        if (old != null) {
            // External upgrades may add capabilities only after the UI approval.
            // The stricter built-in identity guard above still forbids escalation.
            if (old.version == spec.version && (existingText == manifest ||
                    (existingText == null && base != null && sameBundledManifest(spec.id, manifest)))) {
                if (legacyInstalled.isEmpty()) return spec // idempotent reimport
                // Continue to migrate explicitly approved legacy duplicates. Preserve rollback.
            }
            if (old.version != spec.version || existingText != manifest)
                SitePluginLifecycle.requireUpgrade(old, spec, approvedAdditions)
        }
        require(old != null || approvedAdditions.isEmpty()) { "意外的新增权限授权" }
        // Preserve the current plugin's enabled state; only transfer the legacy state
        // when the canonical ID has never been installed.
        val migratedEnabled = legacyInstalled.any { isEnabled(it.id) }
        if (existingText != manifest) replaceManifest(spec.id, manifest)
        if (old == null) require(prefs.edit().putBoolean("enabled_${spec.id}",
            if (legacyInstalled.isNotEmpty()) migratedEnabled else false).commit()) {
            "新插件默认停用状态保存失败"
        }
        // Retired entries are removed only AFTER a valid canonical manifest exists.
        // Failure here leaves an explicit, recoverable duplicate, not a lost plugin.
        legacyInstalled.forEach { legacy -> uninstall(legacy.id) }
        return spec
    }

    private fun sameBundledManifest(id: String, text: String): Boolean = try {
        id == builtin(id)?.id && context.assets.open("plugins/hmxz.rexplugin").use {
            extractManifest(it) == text
        }
    } catch (_: Exception) { false }

    /** Replacement transaction: either new manifest is active, or the prior one is restored. */
    private fun replaceManifest(id: String, manifest: String) {
        val target = currentFile(id)
        val previous = rollbackFile(id)
        val staged = java.io.File(root, "$id.tmp")
        require(!staged.exists() || staged.delete()) { "旧临时文件无法清除" }
        try {
            staged.writeText(manifest, Charsets.UTF_8)
            // Reparse what was actually persisted before touching the active version.
            require(parseManifest(staged.readText(Charsets.UTF_8)).id == id) { "临时清单校验失败" }
            if (target.exists()) {
                require(!previous.exists() || previous.delete()) { "旧回退文件无法替换" }
                require(target.renameTo(previous)) { "无法保存原有插件版本" }
            }
            if (!staged.renameTo(target)) {
                if (!target.exists() && previous.exists()) previous.renameTo(target)
                throw IllegalArgumentException("插件写入失败，原版本已恢复")
            }
        } finally { staged.delete() }
    }

    @Synchronized fun uninstall(id: String) {
        require(!isBuiltin(id) && id.matches(Regex("[a-z][a-z0-9-]{2,47}"))) { "无效插件" }
        val file = currentFile(id)
        require(file.isFile) { "插件不存在" }
        val previous = rollbackFile(id)
        // Clear rollback first; otherwise crash recovery could undo uninstall.
        if (previous.exists()) require(previous.delete()) { "无法清除插件历史版本" }
        require(file.delete()) { "插件删除失败" }
        java.io.File(root, "$id.tmp").delete()
        require(prefs.edit().remove("enabled_$id").commit()) { "卸载状态保存失败" }
    }

    private fun extractManifest(stream: InputStream): String {
        val bounded = readBounded(stream, 128 * 1024)
        var manifest: String? = null
        ZipInputStream(ByteArrayInputStream(bounded)).use { zip ->
            var entries = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries == 1 && entry.name == "manifest.json" && !entry.isDirectory) {
                    "插件包只允许一个 manifest.json 清单" }
                val bytes = readBounded(zip, 16 * 1024)
                manifest = String(bytes, StandardCharsets.UTF_8)
                zip.closeEntry()
            }
        }
        return requireNotNull(manifest) { "无有效 manifest.json" }
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var zeroReads = 0
        while (true) {
            val count = input.read(buf)
            if (count < 0) break
            if (count == 0) {
                require(++zeroReads <= 5) { "插件数据读取失败" }
                continue
            }
            zeroReads = 0
            require(out.size() + count <= limit) { "插件包或清单超过大小限制" }
            out.write(buf, 0, count)
        }
        return out.toByteArray()
    }

    private fun parseManifest(text: String): SitePluginSpec {
        val obj = JSONObject(text)
        val version = obj.getInt("schemaVersion")
        require(version in 1..7) { "不支持此插件协议版本" }
        // Explicit allowlist. Extra fields cannot silently become executable privileges.
        val allowed = setOf("schemaVersion", "id", "name", "version", "baseUrl", "searchUrlTemplate", "capabilities") +
            (if (version >= 2) setOf("readRules") else emptySet()) +
            (if (version >= 3) setOf("replyRules") else emptySet()) +
            (if (version >= 4) setOf("searchFormRules") else emptySet()) +
            (if (version >= 5) setOf("replacesPluginIds") else emptySet()) +
            (if (version >= 6) setOf("tabbedShares") else emptySet())
        val keys = obj.keys()
        while (keys.hasNext()) require(keys.next() in allowed) { "插件清单包含不支持的字段" }
        val a = obj.getJSONArray("capabilities")
        require(a.length() in 1..6) { "插件权限数量无效" }
        val caps = (0 until a.length()).map { SitePluginCapability.valueOf(a.getString(it)) }.toSet()
        require(caps.size == a.length() && caps.all { it in SitePluginSpec.EXTERNAL_CAPABILITIES }) {
            "插件申请了禁止的能力" }
        val rules = if (version >= 2 && obj.has("readRules")) {
            val v = obj.getJSONObject("readRules")
            val required = setOf("searchPath", "listSelector", "rowSelector", "idAttribute",
                "titleLinkSelector", "tagSelector", "authorSelector", "threadPathTemplate",
                "firstPostSelector", "warningSelector", "linkSelector", "commandSelector",
                "replyWarning", "loginWarning")
            val expected = required +
                (if (version >= 6) setOf("titleTextSelector") else emptySet()) +
                (if (version >= 7) setOf("threadQueryVariants", "searchLoginSelector",
                    "searchLoginPath", "searchEmptyText") else emptySet())
            val keys = v.keys()
            while (keys.hasNext()) require(keys.next() in expected) { "解析规则包含未授权字段" }
            require(required.all(v::has)) { "解析规则字段不完整" }
            val queries = if (v.has("threadQueryVariants")) v.getJSONArray("threadQueryVariants") else null
            require(queries == null || queries.length() <= 8) { "详情查询参数过多" }
            SiteReadRules(v.getString("searchPath"), v.getString("listSelector"),
                v.getString("rowSelector"), v.getString("idAttribute"),
                v.getString("titleLinkSelector"), v.getString("tagSelector"),
                v.getString("authorSelector"), v.getString("threadPathTemplate"),
                v.getString("firstPostSelector"), v.getString("warningSelector"),
                v.getString("linkSelector"), v.getString("commandSelector"),
                v.getString("replyWarning"), v.getString("loginWarning"),
                v.optString("titleTextSelector").takeIf { it.isNotBlank() },
                if (queries == null) emptySet() else (0 until queries.length()).map(queries::getString).toSet(),
                v.optString("searchLoginSelector").takeIf { it.isNotBlank() },
                v.optString("searchLoginPath").takeIf { it.isNotBlank() },
                v.optString("searchEmptyText").takeIf { it.isNotBlank() })
        } else null
        val reply = if (version >= 3 && obj.has("replyRules")) {
            val v = obj.getJSONObject("replyRules")
            val fields = setOf("formSelector", "optionSelector", "messageSelector", "captchaInputSelector",
                "captchaImageSelector", "submitButtonSelector", "postPathTemplate",
                "captchaImagePath", "quickReplies")
            require(v.length() == fields.size) { "回帖规则字段不完整" }
            val keys = v.keys()
            while (keys.hasNext()) require(keys.next() in fields) { "回帖规则包含未授权字段" }
            val options = v.getJSONArray("quickReplies")
            require(options.length() in 1..20) { "回复选项数量无效" }
            SiteReplyRules(v.getString("formSelector"), v.getString("optionSelector"),
                v.getString("messageSelector"), v.getString("captchaInputSelector"),
                v.getString("captchaImageSelector"), v.getString("submitButtonSelector"),
                v.getString("postPathTemplate"), v.getString("captchaImagePath"),
                (0 until options.length()).map { options.getString(it) })
        } else null
        val form = if (version >= 4 && obj.has("searchFormRules")) {
            val v = obj.getJSONObject("searchFormRules")
            val fields = setOf("pagePath", "inputSelector", "buttonSelector", "buttonText")
            require(v.length() == fields.size) { "搜索表单字段不完整" }
            val keys = v.keys()
            while (keys.hasNext()) require(keys.next() in fields) { "搜索表单含未授权字段" }
            SiteSearchFormRules(v.getString("pagePath"), v.getString("inputSelector"),
                v.getString("buttonSelector"), v.getString("buttonText"))
        } else null
        val tabs = if (version >= 6 && obj.has("tabbedShares")) {
            val v = obj.getJSONObject("tabbedShares")
            val fields = setOf("tabSelector", "activeTabSelector", "listSelector", "itemSelector",
                "nameSelector", "dateSelector", "emptySelector", "encodedPathPrefix", "encoding")
            require(v.length() == fields.size) { "网盘标签规则字段不完整" }
            val keys = v.keys()
            while (keys.hasNext()) require(keys.next() in fields) { "网盘标签规则包含非法字段" }
            SiteTabbedShares(v.getString("tabSelector"), v.getString("activeTabSelector"),
                v.getString("listSelector"), v.getString("itemSelector"),
                v.getString("nameSelector"), v.getString("dateSelector"),
                v.getString("emptySelector"), v.getString("encodedPathPrefix"), v.getString("encoding"))
        } else null
        val replaces = if (version >= 5 && obj.has("replacesPluginIds")) {
            val arr = obj.getJSONArray("replacesPluginIds")
            require(arr.length() in 0..3) { "被替换插件数量无效" }
            (0 until arr.length()).map { arr.getString(it) }.toSet().also {
                require(it.size == arr.length()) { "被替换插件 ID 重复" }
            }
        } else emptySet()
        return SitePluginSpec(
            id = obj.getString("id"), name = obj.getString("name"),
            version = obj.getString("version"), baseUrl = obj.getString("baseUrl"),
            searchUrlTemplate = if (obj.has("searchUrlTemplate") && !obj.isNull("searchUrlTemplate"))
                obj.getString("searchUrlTemplate") else null,
            capabilities = caps, builtin = false, readRules = rules, replyRules = reply,
            searchFormRules = form, replacesPluginIds = replaces, tabbedShares = tabs
        )
    }
}
