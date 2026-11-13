package com.rexmee.app.storage

import com.rexmee.app.core.extensions.MetadataPluginPolicy
import com.rexmee.app.core.extensions.MetadataPluginRules

import com.rexmee.app.core.extensions.ExtensionCapabilityIndex
import com.rexmee.app.core.extensions.ExtensionManifest
import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.core.extensions.InspectedExtensionPackage
import com.rexmee.app.core.extensions.ExtensionMediaEngine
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
    val publisherChange: ExtensionPublisherChange? = null
)

/** Visible, independently authenticated publisher transition; never a normal upgrade. */
data class ExtensionPublisherChange(
    val oldFingerprint: String,
    val newFingerprint: String
)

data class InstalledExtension(
    val manifest: ExtensionManifest,
    val enabled: Boolean,
    val publisherFingerprint: String,
    val rollbackVersion: String?,
    val packageHash: String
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

    private data class State(
        val active: String,
        val previous: String?,
        val fingerprint: String,
        val enabled: Boolean,
        val previousFingerprint: String? = null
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
        val file = stateFile(id)
        if (!file.isFile) return null
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        val fields = obj.keys().asSequence().toSet()
        val legacyFields = setOf("active", "previous", "fingerprint", "enabled")
        require(fields == legacyFields || fields == legacyFields + "previousFingerprint") {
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
        return State(active, previous, fingerprint, obj.getBoolean("enabled"), previousFingerprint)
    }

    private fun writeState(id: String, value: State) {
        val obj = JSONObject().put("active", value.active)
            .put("previous", value.previous ?: JSONObject.NULL)
            .put("fingerprint", value.fingerprint).put("enabled", value.enabled)
        if (value.previousFingerprint != null) {
            obj.put("previousFingerprint", value.previousFingerprint)
        }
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
        val previousVersion = state.previous?.let {
            try { verified(id, it, state.previousFingerprint ?: state.fingerprint).manifest.version }
            catch (_: Exception) { null }
        }
        return InstalledExtension(current.manifest, state.enabled, state.fingerprint,
            previousVersion, state.active)
    }

    @Synchronized fun all(): List<InstalledExtension> =
        root.listFiles().orEmpty().filter { it.isDirectory && it.name.matches(idPattern) }
            .mapNotNull { folder ->
                try { readState(folder.name)?.let { installed(folder.name, it) } }
                catch (_: Exception) { null }
            }.sortedWith(compareBy<InstalledExtension> { it.manifest.name }.thenBy { it.manifest.id })

    @Synchronized fun find(id: String): InstalledExtension? =
        readState(id)?.let { installed(id, it) }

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
        return crossSigned || trustedRecoveryAnchors.any { it.matches(inspected) }
    }

    /** Explicitly called from SAF. No storage mutations during preview. */
    @Synchronized fun preview(input: InputStream): ExtensionInstallPreview {
        val data = readBounded(input)
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(data))
        require(inspected.publisherSignatureVerified) {
            "插件包没有可验证的发布者签名"
        }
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
                publisherChange != null && trustedRecoveryAnchors.any { it.matches(inspected) }
            require(versionCompare > 0 || samePackage || sameVersionPublisherRecovery) {
                "版本必须递增；旧版本请使用回退"
            }
        }
        val oldCapabilities = old?.manifest?.capabilities?.map { it.id }?.toSet().orEmpty()
        return ExtensionInstallPreview(data, inspected, old?.manifest?.version,
            inspected.manifest.capabilities.map { it.id }.toSet() - oldCapabilities,
            publisherChange)
    }

    @Synchronized fun install(
        preview: ExtensionInstallPreview,
        approvePublisher: Boolean,
        approvePublisherChange: Boolean = false
    ): InstalledExtension {
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(preview.archiveBytes))
        require(inspected == preview.inspected && inspected.publisherSignatureVerified) {
            "插件包内容已变化"
        }
        val id = inspected.manifest.id
        val priorState = readState(id)
        val old = priorState?.let { installed(id, it) }
        require(old?.manifest?.version == preview.previousVersion) { "插件状态已变化，请重新预览" }
        val signer = requireNotNull(inspected.publisherFingerprint)
        if (old == null) {
            require(approvePublisher && preview.publisherChange == null) {
                "首次安装必须确认发布者指纹"
            }
        } else {
            val change = if (old.publisherFingerprint != signer)
                ExtensionPublisherChange(old.publisherFingerprint, signer) else null
            require(preview.publisherChange == change) { "发布者迁移状态已变化，请重新预览" }
            if (change != null) {
                require(approvePublisherChange && authorizedPublisherTransition(inspected, old.publisherFingerprint)) {
                    "发布者迁移需要交叉签名或官方恢复证明及独立确认"
                }
            }
            val compare = compareVersion(inspected.manifest.version, old.manifest.version)
            val samePackage = compare == 0 && inspected.packageSha256 == old.packageHash
            val sameVersionPublisherRecovery = compare == 0 && change != null &&
                approvePublisherChange && trustedRecoveryAnchors.any { it.matches(inspected) }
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
        val next = State(inspected.packageSha256, priorState?.active, signer,
            priorState?.enabled ?: false,
            if (preview.publisherChange != null) old?.publisherFingerprint else null)
        writeState(id, next)
        pruneUnreferenced(id, next)
        return requireNotNull(find(id))
    }

    /** Best-effort housekeeping after durable commit; never affects business operations. */
    private fun pruneUnreferenced(id: String, state: State) {
        val keep = setOfNotNull(state.active, state.previous)
        val objects = File(directory(id), "objects")
        objects.listFiles().orEmpty().filter { file ->
            file.isFile && file.name.endsWith(".rxp") &&
                hashPattern.matches(file.name.removeSuffix(".rxp")) &&
                file.name.removeSuffix(".rxp") !in keep
        }.forEach { it.delete() }
    }

    @Synchronized fun setEnabled(id: String, enabled: Boolean): InstalledExtension {
        val state = readState(id) ?: throw IllegalArgumentException("插件不存在")
        installed(id, state) // verify before changing state
        writeState(id, state.copy(enabled = enabled))
        return requireNotNull(find(id))
    }

    @Synchronized fun rollback(id: String): InstalledExtension {
        val state = readState(id) ?: throw IllegalArgumentException("插件不存在")
        val previous = state.previous ?: throw IllegalArgumentException("没有可回退的插件版本")
        verified(id, state.active, state.fingerprint)
        val priorFingerprint = state.previousFingerprint ?: state.fingerprint
        verified(id, previous, priorFingerprint)
        writeState(id, state.copy(active = previous, previous = state.active,
            fingerprint = priorFingerprint,
            previousFingerprint = state.fingerprint.takeIf { it != priorFingerprint }))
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
     * a result after a possibly concurrent rollback, upgrade or disable.
     */
    @Synchronized fun wasmSnapshot(id: String): VerifiedWasmSnapshot {
        val state = readState(id) ?: throw IllegalArgumentException("Wasm 插件不存在")
        require(state.enabled) { "请先启用 Wasm 插件" }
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
        val state = readState(id) ?: throw IllegalArgumentException("扩展插件不存在")
        require(state.enabled) { "请先启用扩展插件" }
        require(capability == ExtensionMediaEngine.PARSE ||
            capability == ExtensionMediaEngine.SUGGEST) { "扩展能力不支持执行" }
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
        require(entry.entry == if (capability == ExtensionMediaEngine.PARSE)
            "parseFilename" else "suggestName") { "不支持的能力实现入口" }
        val rules = ExtensionPackageInspector.ruleJson(snapshot, inspected)
        return ExtensionMediaEngine.run(filename, rules, id, manifest.version, capability)
    }

    /**
     * Run a signed, explicitly enabled declarative capability against ONLY
     * the host-extracted track-header summary. No URI, descriptor, cookies,
     * frame data or cloud credentials are ever given to the extension.
     */
    @Synchronized fun runStreamCapability(id: String, facts: MediaStreamFacts): MediaStreamReport {
        val state = readState(id) ?: throw IllegalArgumentException("媒体扩展插件不存在")
        require(state.enabled) { "请先启用媒体扩展插件" }
        val file = objectFile(id, state.active)
        require(file.isFile && file.length() in 1..ExtensionPackageInspector.MAX_PACKAGE_BYTES.toLong()) {
            "媒体扩展插件文件缺失"
        }
        val archive = file.readBytes()
        require(ExtensionPackageInspector.sha256(archive) == state.active) { "媒体插件文件已变化" }
        val inspected = ExtensionPackageInspector.inspect(ByteArrayInputStream(archive))
        val manifest = inspected.manifest
        require(inspected.publisherSignatureVerified &&
            inspected.publisherFingerprint == state.fingerprint &&
            manifest.id == id && manifest.runtimeType == "declarative") {
            "媒体插件签名或执行方式不符合要求"
        }
        val entry = manifest.capabilities.singleOrNull {
            it.id == MediaStreamComparisonEngine.INSPECT &&
                it.version == 1 && it.entry == "inspectStream"
        } ?: throw IllegalArgumentException("插件未提供 media.stream.inspect@1")
        require(!manifest.permissions.mediaBytes &&
            !manifest.permissions.cloudWrite &&
            manifest.permissions.networkDomains.isEmpty()) { "插件不得接收媒体字节或云权限" }
        val rules = ExtensionPackageInspector.ruleJson(archive, inspected)
        return MediaStreamComparisonEngine.inspect(
            facts, rules, id, manifest.version, state.active)
    }

    /**
     * Active signed provider snapshot. Each entry point resolves the CURRENT
     * installation state; a disabled or uninstalled TMDB plugin is never bypassed.
     * A matching signature, publisher fingerprint, and signed rule set are required.
     */
    @Synchronized internal fun metadataSnapshot(): MetadataPluginSnapshot {
        val id = MetadataPluginPolicy.PLUGIN_ID
        val state = readState(id) ?: throw IllegalStateException("请先安装 TMDB 插件")
        require(state.enabled) { "TMDB 插件已停用，请在插件管理中启用" }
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
