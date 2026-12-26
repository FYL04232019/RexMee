package com.rexmee.app.storage

import com.rexmee.app.core.extensions.MetadataPluginPolicy
import com.rexmee.app.core.extensions.MetadataPluginRules

import com.rexmee.app.core.extensions.ExtensionCapabilityIndex
import com.rexmee.app.core.extensions.ExtensionManifest
import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.core.extensions.InspectedExtensionPackage
import com.rexmee.app.core.extensions.ExtensionMediaEngine
import com.rexmee.app.core.extensions.MovieNamingRuleEngine
import com.rexmee.app.core.ScrapeReadyMovieName
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.extensions.MediaOrganizerRules
import com.rexmee.app.core.extensions.OrganizeConflictRules
import com.rexmee.app.core.extensions.OrganizeConflictStatus
import com.rexmee.app.core.extensions.OrganizeConflictTarget
import com.rexmee.app.core.plugins.HostCapabilityPolicy.retiredDemoIds
import com.rexmee.app.core.plugins.HostCapabilityPolicy.RETIRED_STREAM_EXTENSION_ID
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.core.extensions.MediaStreamFacts
import com.rexmee.app.core.extensions.MediaStreamComparisonEngine
import com.rexmee.app.core.extensions.MediaStreamReport
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Immutable package storage. No plugin code execution, cloud data access or legacy mutation. */
data class ExtensionInstallPreview(
    val archiveBytes: ByteArray,
    val inspected: InspectedExtensionPackage,
    val previousVersion: String?,
    val newCapabilities: Set<String>,
    val publisherChange: ExtensionPublisherChange? = null,
    val installOrigin: ExtensionInstallOrigin = ExtensionInstallOrigin.LOCAL_IMPORT,
    val sourceChange: ExtensionSourceChange? = null
)

/** Visible, independently authenticated publisher transition; never a normal upgrade. */
data class ExtensionPublisherChange(
    val oldFingerprint: String,
    val newFingerprint: String
)

/** U5c provenance, not a claim that a locally selected file has an official publisher. */
enum class ExtensionInstallOrigin(val displayName: String) {
    LEGACY_UNKNOWN("历史来源未记录"),
    LOCAL_IMPORT("本地导入（发布者现实身份未核实）"),
    OFFICIAL_CATALOG("RexMee 已验证官方目录"),
    BUNDLED_APK("RexMee APK 内置")
}

data class ExtensionSourceChange(
    val oldOrigin: ExtensionInstallOrigin,
    val newOrigin: ExtensionInstallOrigin
)

data class InstalledExtension(
    val manifest: ExtensionManifest,
    val enabled: Boolean,
    val publisherFingerprint: String,
    val packageHash: String,
    val publisherTrusted: Boolean = true,
    val installOrigin: ExtensionInstallOrigin = ExtensionInstallOrigin.LEGACY_UNKNOWN
)

data class VerifiedWasmSnapshot(
    val pluginId: String,
    val pluginVersion: String,
    val packageHash: String,
    val module: ByteArray
)

internal data class MetadataPluginSnapshot(
    val pluginId: String,
    val pluginVersion: String,
    val packageHash: String,
    val capabilities: Set<String>,
    val rules: MetadataPluginRules
)

class ExtensionPackageStore(
    private val root: File,
    private val trustedRecoveryAnchors: Set<TrustedPublisherRecoveryAnchor> = OfficialPluginPublisherRecovery.anchors
) {
    private val idPattern = Regex("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,7}")
    private val hashPattern = Regex("[a-f0-9]{64}")

    init {
        for (id in retiredDemoIds) {
            if (!directory(id).deleteRecursively()) {
                com.rexmee.app.core.RexMeeDiagnostics.record("plugins", "retired-demo-cleanup-incomplete")
            }
        }
        if (!directory(RETIRED_STREAM_EXTENSION_ID).deleteRecursively()) {
            com.rexmee.app.core.RexMeeDiagnostics.record("plugins", "retired-stream-cleanup-incomplete")
        }
    }

    private data class State(
        val active: String,
        val previous: String?,
        val fingerprint: String,
        val enabled: Boolean,
        val previousFingerprint: String? = null,
        val origin: ExtensionInstallOrigin = ExtensionInstallOrigin.LEGACY_UNKNOWN,
        val publisherTrusted: Boolean = true,
        val previousOrigin: ExtensionInstallOrigin? = null,
        // Set on explicit reauthorization; prevents silently re-trusting an older signer.
        val trustPin: String? = null
    )

    private fun directory(id: String): File {
        require(id.length <= 96 && idPattern.matches(id)) { "插件 ID 无效" }
        return File(root, id)
    }
    private fun objectFile(id: String, sha: String): File {
        require(hashPattern.matches(sha)) { "插件文件哈希无效" }
        return File(directory(id), "objects/$sha.rxp")
    }

    private fun stateFile(id: String): File = File(directory(id), "state.json")

    private fun readState(id: String): State? {
        // Keep the retired ID unavailable even if a cleanup was interrupted.
        if (id in retiredDemoIds || id == RETIRED_STREAM_EXTENSION_ID) return null
        val file = stateFile(id)
        if (!file.isFile) return null
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        val fields = obj.keys().asSequence().toSet()
        val legacyFields = setOf("active", "previous", "fingerprint", "enabled")
        val oldFields = legacyFields + "previousFingerprint"
        val currentFields = oldFields + setOf("origin", "publisherTrusted", "previousOrigin",
            "trustPin")
        require(fields == legacyFields || fields == oldFields || fields == currentFields) {
            "插件状态文件损坏"
        }
        val active = obj.getString("active")
        val previous = if (obj.isNull("previous")) null else obj.getString("previous")
        val fingerprint = obj.getString("fingerprint")
        val previousFingerprint = if (!obj.has("previousFingerprint") ||
            obj.isNull("previousFingerprint")) null else obj.getString("previousFingerprint")
        require(hashPattern.matches(active) && (previous == null || hashPattern.matches(previous)) &&
            hashPattern.matches(fingerprint) && (previousFingerprint == null ||
            (previous != null && hashPattern.matches(previousFingerprint)))) { "插件状态校验失败" }
        val origin = if (fields == currentFields)
            ExtensionInstallOrigin.valueOf(obj.getString("origin"))
        else ExtensionInstallOrigin.LEGACY_UNKNOWN
        val trusted = if (fields == currentFields) obj.getBoolean("publisherTrusted") else true
        val previousOrigin = if (fields == currentFields && !obj.isNull("previousOrigin"))
            ExtensionInstallOrigin.valueOf(obj.getString("previousOrigin"))
        else if (fields != currentFields && previous != null) ExtensionInstallOrigin.LEGACY_UNKNOWN
        else null
        val trustPin = if (fields == currentFields && !obj.isNull("trustPin"))
            obj.getString("trustPin") else null
        require((trusted || !obj.getBoolean("enabled")) &&
            (trustPin == null || (hashPattern.matches(trustPin) &&
                (!trusted || trustPin == fingerprint))) &&
            (previous != null || previousOrigin == null) &&
            (fields != currentFields || (previous == null) == (previousOrigin == null))) {
            "插件信任状态校验失败"
        }
        return State(active, previous, fingerprint, obj.getBoolean("enabled"),
            previousFingerprint, origin, trusted, previousOrigin, trustPin)
    }

    private fun writeState(id: String, value: State) {
        // When an old U5b state has rollback bytes but no provenance, retain UNKNOWN
        // rather than writing a new-format state with a missing previous origin.
        val priorOrigin = value.previousOrigin ?: value.previous?.let {
            ExtensionInstallOrigin.LEGACY_UNKNOWN
        }
        val obj = JSONObject().put("active", value.active)
            .put("previous", value.previous ?: JSONObject.NULL)
            .put("fingerprint", value.fingerprint).put("enabled", value.enabled)
        obj.put("previousFingerprint", value.previousFingerprint ?: JSONObject.NULL)
            .put("origin", value.origin.name)
            .put("publisherTrusted", value.publisherTrusted)
            .put("previousOrigin", priorOrigin?.name ?: JSONObject.NULL)
            .put("trustPin", value.trustPin ?: JSONObject.NULL)
        val file = stateFile(id)
        require(directory(id).isDirectory || directory(id).mkdirs()) {
            "无法建立扩展插件目录"
        }
        val temp = File(directory(id), "state.pending")
        try {
            FileOutputStream(temp).use { output ->
                output.write(obj.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            // Android API 26+ and Linux provide atomic same-filesystem rename.
            // The old active state remains intact if the swap is interrupted.
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    private fun verified(id: String, sha: String, fingerprint: String): InspectedExtensionPackage {
        val file = objectFile(id, sha)
        require(file.isFile && file.length() in 1..ExtensionPackageInspector.MAX_PACKAGE_BYTES.toLong()) {
            "插件包缺失或已损坏"
        }
        val actual = file.readBytes()
        require(ExtensionPackageInspector.sha256(actual) == sha) { "插件包哈希变化" }
        val result = ExtensionPackageInspector.inspect(ByteArrayInputStream(actual))
        require(result.publisherSignatureVerified && result.publisherFingerprint == fingerprint &&
            result.manifest.id == id) { "插件签名与已信任发布者不匹配" }
        return result
    }

    private fun installed(id: String, state: State): InstalledExtension {
        val current = verified(id, state.active, state.fingerprint)
        return InstalledExtension(current.manifest, state.enabled && state.publisherTrusted &&
            !current.manifest.capabilities.all { it.id == MediaStreamComparisonEngine.INSPECT },
            state.fingerprint, state.active, state.publisherTrusted, state.origin)
    }

    // Only retire an old pointer after validating the current object. Never prune unrelated data.
    private fun activeState(id: String): State? {
        val state = readState(id) ?: return null
        val prior = state.previous ?: return state
        verified(id, state.active, state.fingerprint)
        val clean = state.copy(previous = null, previousFingerprint = null, previousOrigin = null)
        return runCatching {
            writeState(id, clean)
            if (prior != state.active) objectFile(id, prior).delete()
            clean
        }.getOrDefault(state)
    }

    @Synchronized fun all(): List<InstalledExtension> =
        root.listFiles().orEmpty().filter { it.isDirectory && it.name.matches(idPattern) }
            .mapNotNull { folder ->
                try { activeState(folder.name)?.let { installed(folder.name, it) } }
                catch (_: Exception) { null }
            }.sortedWith(compareBy<InstalledExtension> { it.manifest.name }.thenBy { it.manifest.id })

    @Synchronized fun find(id: String): InstalledExtension? =
        activeState(id)?.let { installed(id, it) }

    /**
     * Normal transition: old installed publisher cryptographically signs the
     * incoming key. Historical exact-archive recovery remains a separate U5a
     * exception for private keys that no longer exist.
     */
    private fun authorizedPublisherTransition(
        inspected: InspectedExtensionPackage,
        installedFingerprint: String
    ): Boolean {
        val proof = inspected.publisherRotation
        val crossSigned = proof != null &&
            proof.previousPublisherFingerprint == installedFingerprint &&
            proof.nextPublisherFingerprint == inspected.publisherFingerprint &&
            proof.pluginId == inspected.manifest.id &&
            proof.targetVersion == inspected.manifest.version
        return crossSigned || trustedRecoveryAnchors.any {
            it.matches(inspected) && (it.previousPublisherFingerprint == null ||
                it.previousPublisherFingerprint == installedFingerprint)
        }
    }

    /** Explicitly called from SAF. No storage mutations during preview. */
    @Synchronized fun preview(
        input: InputStream,
        origin: ExtensionInstallOrigin = ExtensionInstallOrigin.LOCAL_IMPORT
    ): ExtensionInstallPreview {
        val data = readBounded(input)
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(data))
        require(inspected.publisherSignatureVerified) {
            "插件包没有可验证的发布者签名"
        }
        require(inspected.manifest.id !in retiredDemoIds) { "示例插件已退役" }
        require(inspected.manifest.id != RETIRED_STREAM_EXTENSION_ID) { "媒体流分析插件已永久停用" }
        val old = find(inspected.manifest.id)
        var publisherChange: ExtensionPublisherChange? = null
        if (old != null) {
            val nextFingerprint = requireNotNull(inspected.publisherFingerprint)
            if (old.publisherFingerprint != nextFingerprint) {
                require(authorizedPublisherTransition(inspected, old.publisherFingerprint)) {
                    "发布者变更缺少旧发布者签名授权或可信官方恢复证明"
                }
                publisherChange = ExtensionPublisherChange(old.publisherFingerprint, nextFingerprint)
            }
            val versionCompare = compareVersion(inspected.manifest.version, old.manifest.version)
            // Only an exact app-pinned, ID/version/signer/hash-matched archive may recover an
            // existing different publisher at the *same* manifest version.
            // Same-publisher same-version changes remain rejected.
            val samePackage = versionCompare == 0 &&
                inspected.packageSha256 == old.packageHash
            val sameVersionPublisherRecovery = versionCompare == 0 &&
                publisherChange != null && trustedRecoveryAnchors.any {
                    it.previousPublisherFingerprint == null && it.matches(inspected)
                }
            require(versionCompare > 0 || samePackage || sameVersionPublisherRecovery) {
                "版本必须递增，禁止降级"
            }
        }
        val oldCapabilities = old?.manifest?.capabilities?.map { it.id }?.toSet().orEmpty()
        val sourceChange = old?.installOrigin?.takeIf {
            it != origin && old.packageHash != inspected.packageSha256
        }?.let {
            ExtensionSourceChange(it, origin)
        }
        return ExtensionInstallPreview(data, inspected, old?.manifest?.version,
            inspected.manifest.capabilities.map { it.id }.toSet() - oldCapabilities,
            publisherChange, origin, sourceChange)
    }

    @Synchronized fun install(
        preview: ExtensionInstallPreview,
        approvePublisher: Boolean,
        approvePublisherChange: Boolean = false,
        approveSourceChange: Boolean = false
    ): InstalledExtension {
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(preview.archiveBytes))
        require(inspected == preview.inspected && inspected.publisherSignatureVerified) {
            "插件包内容已变化"
        }
        val id = inspected.manifest.id
        require(id !in retiredDemoIds) { "示例插件已退役" }
        require(id != RETIRED_STREAM_EXTENSION_ID) { "媒体流分析插件已永久停用" }
        val priorState = activeState(id)
        val old = priorState?.let { installed(id, it) }
        require(old?.manifest?.version == preview.previousVersion) { "插件状态已变化，请重新预览" }
        val signer = requireNotNull(inspected.publisherFingerprint)
        if (old == null) {
            require(approvePublisher && preview.publisherChange == null &&
                preview.sourceChange == null) {
                "首次安装必须确认发布者指纹"
            }
        } else {
            val change = if (old.publisherFingerprint != signer)
                ExtensionPublisherChange(old.publisherFingerprint, signer) else null
            require(preview.publisherChange == change) { "发布者迁移状态已变化，请重新预览" }
            val sourceChange = old.installOrigin.takeIf {
                it != preview.installOrigin && old.packageHash != inspected.packageSha256
            }?.let {
                ExtensionSourceChange(it, preview.installOrigin)
            }
            require(preview.sourceChange == sourceChange) { "安装来源已变化，请重新预览" }
            require(sourceChange == null || approveSourceChange) {
                "安装来源变更必须独立确认"
            }
            if (change != null) {
                require(approvePublisherChange && authorizedPublisherTransition(inspected, old.publisherFingerprint)) {
                    "发布者迁移需要交叉签名或官方恢复证明及独立确认"
                }
            }
            val compare = compareVersion(inspected.manifest.version, old.manifest.version)
            val samePackage = compare == 0 && inspected.packageSha256 == old.packageHash
            val sameVersionPublisherRecovery = compare == 0 && change != null &&
                approvePublisherChange && trustedRecoveryAnchors.any {
                    it.previousPublisherFingerprint == null && it.matches(inspected)
                }
            require(compare > 0 || samePackage || sameVersionPublisherRecovery) {
                "插件版本不允许倒退或无授权同版本替换"
            }
            if (samePackage) return old
        }
        val dest = objectFile(id, inspected.packageSha256)
        require(dest.parentFile?.mkdirs() == true || dest.parentFile?.isDirectory == true) {
            "无法建立插件私有目录"
        }
        if (!dest.exists()) {
            val temporary = File(dest.parentFile, inspected.packageSha256 + ".pending")
            try {
                FileOutputStream(temporary).use { output ->
                    output.write(preview.archiveBytes)
                    output.fd.sync()
                }
                require(temporary.readBytes().let { ExtensionPackageInspector.sha256(it) } ==
                    inspected.packageSha256) { "暂存文件校验失败" }
                require(temporary.renameTo(dest)) { "插件存储提交失败" }
            } finally { temporary.delete() }
        }
        verified(id, inspected.packageSha256, signer)
        val next = State(inspected.packageSha256, null, signer,
            (priorState?.enabled ?: false) && (priorState?.publisherTrusted ?: true),
            null,
            preview.installOrigin, priorState?.publisherTrusted ?: true,
            null,
            if (priorState?.publisherTrusted == true &&
                preview.publisherChange != null && priorState.trustPin != null) signer
            else priorState?.trustPin)
        writeState(id, next)
        priorState?.active?.takeIf { it != next.active }?.let { oldHash ->
            runCatching { objectFile(id, oldHash).delete() }
        }
        return requireNotNull(find(id))
    }

    @Synchronized fun setEnabled(id: String, enabled: Boolean): InstalledExtension {
        val state = activeState(id) ?: throw IllegalArgumentException("插件不存在")
        val current = installed(id, state) // verify before changing state
        require(!enabled || !current.manifest.capabilities.all { it.id == MediaStreamComparisonEngine.INSPECT }) {
            "Media stream inspection permanently retired"
        }
        require(!enabled || state.publisherTrusted) { "发布者信任已撤销，请先重新授权" }
        writeState(id, state.copy(enabled = enabled))
        return requireNotNull(find(id))
    }


    /** Revocation is scoped to one plugin, retains the active archive and all host data. */
    @Synchronized fun revokePublisherTrust(
        id: String, expectedFingerprint: String, expectedPackageHash: String
    ): InstalledExtension {
        val state = activeState(id) ?: throw IllegalArgumentException("插件不存在")
        require(state.fingerprint == expectedFingerprint && state.active == expectedPackageHash) {
            "插件发布者或版本已变化，请重新确认"
        }
        installed(id, state) // Signature and immutable archive must remain valid.
        writeState(id, state.copy(enabled = false, publisherTrusted = false))
        return requireNotNull(find(id))
    }

    /** Reauthorize ONLY the current verified package/signer after explicit consent. */
    @Synchronized fun reauthorizePublisher(
        id: String, expectedFingerprint: String, expectedPackageHash: String,
        approved: Boolean
    ): InstalledExtension {
        require(approved) { "重新信任发布者必须明确确认" }
        val state = activeState(id) ?: throw IllegalArgumentException("插件不存在")
        require(state.fingerprint == expectedFingerprint && state.active == expectedPackageHash) {
            "插件发布者或版本已变化，请重新确认"
        }
        installed(id, state)
        writeState(id, state.copy(enabled = false, publisherTrusted = true,
            trustPin = state.fingerprint))
        return requireNotNull(find(id))
    }

    @Synchronized fun uninstall(id: String) {
        require(readState(id) != null) { "插件不存在" }
        val folder = directory(id)
        val removed = File(root, ".removed-" + id + "-" + System.nanoTime())
        require(folder.renameTo(removed)) { "无法移除插件存储入口" }
        // No reference to other plugin states or host cloud/account data.
        removed.deleteRecursively()
    }

    /**
     * Snapshot a signed, currently enabled, bound-publisher executable module.
     * The caller must verify packageHash + enabled status again before showing
     * a result after a possibly concurrent upgrade or disable.
     */
    @Synchronized fun wasmSnapshot(id: String): VerifiedWasmSnapshot {
        val state = activeState(id) ?: throw IllegalArgumentException("Wasm 插件不存在")
        require(state.enabled && state.publisherTrusted) { "请先启用已授权的 Wasm 插件" }
        val file = objectFile(id, state.active)
        require(file.isFile && file.length() in 1..ExtensionPackageInspector.MAX_PACKAGE_BYTES.toLong()) {
            "Wasm 插件文件缺失"
        }
        val bytes = file.readBytes()
        require(ExtensionPackageInspector.sha256(bytes) == state.active) { "Wasm 插件内容变化" }
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(bytes))
        require(inspected.publisherSignatureVerified &&
            inspected.publisherFingerprint == state.fingerprint &&
            inspected.manifest.id == id &&
            inspected.manifest.runtimeType == "wasm" &&
            inspected.manifest.capabilities.singleOrNull()?.id == "compute.i32.binary") {
            "Wasm 插件身份、签名或能力验证失败"
        }
        return VerifiedWasmSnapshot(id, inspected.manifest.version, state.active,
            ExtensionPackageInspector.wasmBytes(bytes, inspected))
    }

    /**
     * Execute only one supported declarative capability from the currently
     * enabled, signature-verified plugin version. No filesystem/cloud side effects.
     * The immutable file bytes used for validation are reused to read the rules.
     */
    @Synchronized fun runMediaCapability(
        id: String, capability: String, filename: String
    ): FilenameAnalysis {
        val entry = when (capability) {
            ExtensionMediaEngine.PARSE -> "parseFilename"
            else -> throw IllegalArgumentException("扩展能力不支持执行")
        }
        val (inspected, rules) = verifiedDeclarativeRules(id, capability, entry)
        return ExtensionMediaEngine.run(filename, rules, id, inspected.manifest.version, capability)
    }

    @Synchronized internal fun operationData(id: String, capability: String, entry: String, hash: String,
        operation: String?): String {
        val (pkg, data) = verifiedDeclarativeRules(id,capability,entry,operation != null,operation)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER && pkg.packageSha256 == hash) { "能力规则已变更" }
        return data
    }

    @Synchronized internal fun runMovieNaming(
        id: String, filename: String, title: String, year: Int, tmdbId: Int
    ): ScrapeReadyMovieName {
        val (inspected, rules) = verifiedDeclarativeRules(id, MovieNamingRuleEngine.PLAN, "planMovieName")
        return MovieNamingRuleEngine.plan(rules, filename, title, year, tmdbId)
            .copy(packageHash = inspected.packageSha256)
    }

    @Synchronized internal fun runOrganizeConflictCheck(
        targets: List<OrganizeConflictTarget>, inventory: ScannedArea, packageHash: String
    ): List<OrganizeConflictStatus> {
        val (inspected, rules) = verifiedDeclarativeRules(OrganizeConflictRules.PLUGIN_ID,
            OrganizeConflictRules.CAPABILITY, OrganizeConflictRules.ENTRY)
        require(inspected.packageSha256 == packageHash) { "插件内容发生变化" }
        return OrganizeConflictRules.evaluate(rules, targets, inventory)
    }

    @Synchronized internal fun cleanupRules(hash: String): com.rexmee.app.core.extensions.MediaCleanupRules {
        val (pkg, json) = verifiedDeclarativeRules("org.rexmee.media-cleanup",
            "media.folder.cleanup", "cleanFolders")
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash)
        return com.rexmee.app.core.extensions.MediaCleanupRules.parse(json)
    }

    private var verifiedMarks: MediaOrganizerRules? = null
    @Synchronized internal fun markRules(): MediaOrganizerRules {
        val id = MediaOrganizerRules.PLUGIN_ID
        val state = requireNotNull(readState(id))
        require(state.enabled && state.publisherTrusted && state.fingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER)
        verifiedMarks?.takeIf { it.packageHash == state.active }?.let { rules ->
            val file = objectFile(id, state.active)
            require(file.isFile && file.length() in 1..ExtensionPackageInspector.MAX_PACKAGE_BYTES.toLong())
            require(ExtensionPackageInspector.sha256(file.readBytes()) == state.active)
            return rules
        }
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            "organize.name.mark", "markCloudName")
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER)
        return MediaOrganizerRules.parse(json, pkg.packageSha256).also { verifiedMarks = it }
    }

    @Synchronized internal fun publicationRules(packageHash: String): MediaOrganizerRules {
        val (inspected, rules) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY)
        require(inspected.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            inspected.packageSha256 == packageHash) { "Media Organizer 插件身份或内容发生变化" }
        return MediaOrganizerRules.parse(rules, packageHash)
    }

    @Synchronized internal fun scrapeRules(hash: String): com.rexmee.app.core.extensions.ScrapePlanRules {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            com.rexmee.app.core.extensions.ScrapePlanRules.CAPABILITY,
            com.rexmee.app.core.extensions.ScrapePlanRules.ENTRY, separate = true)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.ScrapePlanRules.parse(json, hash, workBusinessRules(hash))
    }

    @Synchronized internal fun categoryRules(hash: String): com.rexmee.app.core.extensions.CategoryCreateRules {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.CategoryCreateRules.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.CategoryCreateRules.parse(json, hash)
    }

    @Synchronized internal fun organizePreviewRules(hash: String): com.rexmee.app.core.extensions.OrganizePreviewRules {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.OrganizePreviewRules.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.OrganizePreviewRules.parse(json, hash, workBusinessRules(hash).ownership)
    }

    @Synchronized internal fun transferRecognitionRules(hash: String): com.rexmee.app.core.extensions.TransferMovieRecognitionRules {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.TransferMovieRecognitionRules.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.TransferMovieRecognitionRules.parse(json, hash, workBusinessRules(hash).ownership)
    }

    @Synchronized internal fun workPlanRules(hash: String): com.rexmee.app.core.extensions.WorkPlanPolicy {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.WorkPlanPolicy.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.WorkPlanPolicy.parse(json, hash)
    }

    @Synchronized internal fun workBusinessRules(hash: String): com.rexmee.app.core.extensions.WorkBusinessPolicy {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.WorkBusinessPolicy.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        val (directoryPackage, directoryJson) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.DirectoryPolicy.OPERATION)
        require(directoryPackage.publisherFingerprint == pkg.publisherFingerprint &&
            directoryPackage.packageSha256 == hash) { "Media Organizer 目录规则身份或内容发生变化" }
        return com.rexmee.app.core.extensions.WorkBusinessPolicy.parse(json, hash, workPlanRules(hash),directoryJson)
    }

    @Synchronized internal fun folderPublicationRules(hash: String): com.rexmee.app.core.extensions.FolderPublicationRules {
        val (pkg, json) = verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID,
            MediaOrganizerRules.CAPABILITY, MediaOrganizerRules.ENTRY, separate = true,
            operation = com.rexmee.app.core.extensions.FolderPublicationRules.OPERATION)
        require(pkg.publisherFingerprint == MediaOrganizerRules.OFFICIAL_PUBLISHER &&
            pkg.packageSha256 == hash) { "Media Organizer 插件身份或内容发生变化" }
        return com.rexmee.app.core.extensions.FolderPublicationRules.parse(json, hash)
    }

    private fun verifiedDeclarativeRules(id: String, capability: String, implementation: String, separate: Boolean = false, operation: String? = null):
        Pair<InspectedExtensionPackage, String> {
        val state = activeState(id) ?: throw IllegalArgumentException("扩展插件不存在")
        require(state.enabled && state.publisherTrusted) { "请先启用已授权的扩展插件" }
        val path = objectFile(id, state.active)
        require(path.isFile && path.length() in 1..ExtensionPackageInspector.MAX_PACKAGE_BYTES.toLong()) {
            "扩展插件文件缺失"
        }
        val snapshot = path.readBytes()
        require(ExtensionPackageInspector.sha256(snapshot) == state.active) { "插件内容发生变化" }
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(snapshot))
        val manifest = inspected.manifest
        require(inspected.publisherSignatureVerified &&
            inspected.publisherFingerprint == state.fingerprint &&
            manifest.id == id) { "插件身份校验失败" }
        val entry = manifest.capabilities.singleOrNull { it.id == capability && it.version == 1 }
            ?: throw IllegalArgumentException("插件没有声明该能力")
        require(entry.entry == implementation) { "不支持的能力实现入口" }
        return inspected to if (separate) ExtensionPackageInspector.capabilityRuleJson(snapshot, inspected, capability, implementation, operation)
            else ExtensionPackageInspector.ruleJson(snapshot, inspected)
    }

    /** Retired host route: even an enabled, correctly signed old package cannot execute it. */
    @Suppress("UNUSED_PARAMETER")
    @Synchronized fun runStreamCapability(id: String, facts: MediaStreamFacts): MediaStreamReport =
        throw IllegalArgumentException("Media stream inspection permanently retired")

    /**
     * Active signed provider snapshot. Each entry point resolves the CURRENT
     * installation state; a disabled or uninstalled TMDB plugin is never bypassed.
     * A matching signature, publisher fingerprint, and signed rule set are required.
     */
    @Synchronized internal fun metadataSnapshot(): MetadataPluginSnapshot {
        val id = MetadataPluginPolicy.PLUGIN_ID
        val state = activeState(id) ?: throw IllegalStateException("请先安装 TMDB 插件")
        require(state.enabled && state.publisherTrusted) {
                "TMDB 插件已停用或发布者信任已撤销"
            }
        // Verify size, signature, publisher and hash before reading rule bytes.
        val inspected = verified(id, state.active, state.fingerprint)
        val archive = objectFile(id, state.active).readBytes()
        require(ExtensionPackageInspector.sha256(archive) == state.active) {
            "TMDB 插件包内容变化"
        }
        val rules = MetadataPluginPolicy.parse(inspected.manifest,
            ExtensionPackageInspector.ruleJson(archive, inspected))
        return MetadataPluginSnapshot(id, inspected.manifest.version, state.active,
            inspected.manifest.capabilities.map { it.id }.toSet(), rules)
    }

    @Synchronized fun capabilityIndex(): ExtensionCapabilityIndex =
        ExtensionCapabilityIndex(all().filter { it.enabled }.map { it.manifest })

    private fun readBounded(input: InputStream): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count <= ExtensionPackageInspector.MAX_PACKAGE_BYTES - out.size()) {
                "插件包超过 1 MiB"
            }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun compareVersion(a: String, b: String): Int {
        val left = a.split('.').map(String::toInt)
        val right = b.split('.').map(String::toInt)
        for (i in 0..2) if (left[i] != right[i]) return left[i].compareTo(right[i])
        return 0
    }
}
