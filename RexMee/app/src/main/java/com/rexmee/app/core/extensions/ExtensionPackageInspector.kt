package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Inspects bounded signed declarative/Wasm .rxp files. It NEVER executes plugin content.
 *
 * Signature v1: SHA256withECDSA (P-256) over the exact checksums.json bytes.
 * checksums.json covers all non-signature payload files including manifest.json.
 * The supplied SPKI public key is untrusted until its fingerprint is explicitly
 * approved on first import. Upgrades are bound to that original fingerprint.
 */
data class InspectedExtensionPackage(
    val manifest: ExtensionManifest,
    val packageSha256: String,
    val entryNames: Set<String>,
    val publisherSignatureVerified: Boolean = false,
    val publisherFingerprint: String? = null,
    val publisherRotation: VerifiedPublisherRotation? = null
)

object ExtensionPackageInspector {
    const val MAX_PACKAGE_BYTES = 1024 * 1024
    private const val MAX_UNCOMPRESSED_BYTES = 2 * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 512 * 1024
    private const val MAX_ENTRIES = 32
    private const val SIGNATURE_PATH = "signatures/package.ecdsa"
    private const val KEY_PATH = "signatures/publisher.spki"
    private val allowedPath = Regex(
        "manifest\\.json|checksums\\.json|" +
            "signatures/(?:package\\.ecdsa|publisher\\.spki|rotation\\.json|rotation\\.ecdsa|previous\\.spki)|" +
            "rules/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.json|modules/main\\.wasm"
    )
    private val shaPattern = Regex("[a-f0-9]{64}")

    fun inspect(input: InputStream): InspectedExtensionPackage {
        val archive = readBounded(input, MAX_PACKAGE_BYTES)
        val files = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(files.size < MAX_ENTRIES && !entry.isDirectory) {
                    "扩展包条目数量或类型无效"
                }
                val name = entry.name
                require(allowedPath.matches(name) && name !in files &&
                    files.keys.none { it.equals(name, ignoreCase = true) }) {
                    "扩展包路径或重复条目无效"
                }
                val payload = readBounded(zip, MAX_ENTRY_BYTES)
                totalUncompressed += payload.size
                require(totalUncompressed <= MAX_UNCOMPRESSED_BYTES) {
                    "扩展包解压体积超限"
                }
                files[name] = payload
                zip.closeEntry()
            }
        }
        val manifest = ExtensionManifestParser.parse(
            files["manifest.json"] ?: throw IllegalArgumentException("缺少 manifest.json")
        )
        require(manifest.supportsHost(ExtensionManifest.CURRENT_HOST_API)) {
            "当前 RexMee Host API 不兼容"
        }
        if (manifest.runtimeType == "declarative") {
            require(files.containsKey(manifest.rulesPath)) { "缺少声明的规则文件" }
            require(files.keys.none { it.startsWith("modules/") }) { "声明式插件不允许携带代码" }
            files.filterKeys { it.startsWith("rules/") }.forEach { (_, bytes) ->
                require(bytes.size <= 512 * 1024 && bytes.isNotEmpty()) { "规则数据无效" }
                JSONObject(strictUtf8(bytes))
            }
        } else {
            require(files.keys.none { it.startsWith("rules/") }) { "Wasm 插件不能混入声明式规则" }
            val module = files[manifest.modulePath]
                ?: throw IllegalArgumentException("缺少 Wasm 模块")
            require(module.size in 8..8192 &&
                module.copyOfRange(0, 8).contentEquals(
                    byteArrayOf(0, 97, 115, 109, 1, 0, 0, 0))) {
                "Wasm 模块头部或长度无效"
            }
            val wasmEntries = setOf("manifest.json", manifest.modulePath, "checksums.json",
                SIGNATURE_PATH, KEY_PATH)
            require(files.keys == wasmEntries ||
                files.keys == wasmEntries + PublisherRotationProof.ENTRIES) {
                "Wasm 插件包含未经允许的归档条目"
            }
        }

        val checksumBytes = files["checksums.json"]
        if (checksumBytes != null) verifyChecksums(files, checksumBytes)

        val hasSignature = files.containsKey(SIGNATURE_PATH)
        val hasKey = files.containsKey(KEY_PATH)
        require(hasSignature == hasKey) { "插件签名与公钥必须同时提供" }
        var verified = false
        var fingerprint: String? = null
        if (hasSignature) {
            require(checksumBytes != null) { "签名插件缺少哈希清单" }
            val keyBytes = files.getValue(KEY_PATH)
            val signatureBytes = files.getValue(SIGNATURE_PATH)
            require(keyBytes.size in 32..512 && signatureBytes.size in 32..256) {
                "插件签名材料大小异常"
            }
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            require(PublisherRotationProof.isP256(key)) {
                "仅支持 P-256 签名公钥"
            }
            fingerprint = sha256(keyBytes)
            require(manifest.publisherKeyId == fingerprint) { "插件发布者指纹不匹配" }
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(key)
            verifier.update(checksumBytes)
            require(verifier.verify(signatureBytes)) { "插件签名校验失败" }
            verified = true
        }
        val presentedProofFiles = files.keys.intersect(PublisherRotationProof.ENTRIES)
        require(presentedProofFiles.isEmpty() ||
            presentedProofFiles == PublisherRotationProof.ENTRIES) {
            "发布者轮换证明文件不完整"
        }
        val rotation = if (presentedProofFiles.isNotEmpty()) {
            require(verified && fingerprint != null && checksumBytes != null) {
                "未签名插件不能提交发布者轮换证明"
            }
            PublisherRotationProof.verify(
                files.getValue(PublisherRotationProof.STATEMENT_PATH),
                files.getValue(PublisherRotationProof.SIGNATURE_PATH),
                files.getValue(PublisherRotationProof.PREVIOUS_KEY_PATH),
                files.getValue("manifest.json"), manifest, fingerprint
            )
        } else null
        return InspectedExtensionPackage(manifest, sha256(archive), files.keys.toSet(),
            verified, fingerprint, rotation)
    }

    /**
     * Read rules from the SAME immutable archive snapshot that the store has
     * already checked for SHA-256, publisher signature and active identity.
     * No path other than the manifest-declared rule may be requested.
     */
    fun ruleJson(verifiedArchive: ByteArray, inspected: InspectedExtensionPackage): String {
        require(inspected.publisherSignatureVerified &&
            inspected.packageSha256 == sha256(verifiedArchive)) { "插件未完成可信校验" }
        val rulePath = inspected.manifest.rulesPath
        require(rulePath in inspected.entryNames) { "扩展规则缺失" }
        ZipInputStream(ByteArrayInputStream(verifiedArchive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == rulePath) {
                    val rule = readBounded(zip, MAX_ENTRY_BYTES)
                    return strictUtf8(rule)
                }
                zip.closeEntry()
            }
        }
        throw IllegalArgumentException("扩展规则不存在")
    }

    /** A capability may declare a separately signed recipe via its entry name.
     * The path is derived from the verified manifest, never from user input. */
    internal fun capabilityRuleJson(archive: ByteArray, inspected: InspectedExtensionPackage,
                                    capability: String, entry: String, operation: String? = null): String {
        require(inspected.publisherSignatureVerified && inspected.packageSha256 == sha256(archive) &&
            inspected.manifest.runtimeType == "declarative" &&
            inspected.manifest.capabilities.any { it.id == capability && it.version == 1 && it.entry == entry })
        val path = if (operation == null) "rules/$entry.json" else {
            require(operation.matches(Regex("[A-Za-z0-9_-]+")))
            "rules/$entry/$operation.json"
        }
        require(path in inspected.entryNames) { "插件缺少能力规则，请更新 Media Organizer" }
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val row = zip.nextEntry ?: break
                if (row.name == path) return strictUtf8(readBounded(zip, MAX_ENTRY_BYTES))
                zip.closeEntry()
            }
        }
        error("插件能力规则不存在")
    }

    /** Extract ONLY the manifest-selected signed bytes from the verified immutable archive. */
    fun wasmBytes(verifiedArchive: ByteArray, inspected: InspectedExtensionPackage): ByteArray {
        require(inspected.publisherSignatureVerified &&
            inspected.packageSha256 == sha256(verifiedArchive) &&
            inspected.manifest.runtimeType == "wasm") { "Wasm 插件未完成可信校验" }
        val path = inspected.manifest.modulePath
        require(path in inspected.entryNames) { "Wasm 模块不存在" }
        ZipInputStream(ByteArrayInputStream(verifiedArchive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == path) {
                    val data = readBounded(zip, 8192)
                    require(data.size >= 8) { "Wasm 模块为空" }
                    return data
                }
                zip.closeEntry()
            }
        }
        throw IllegalArgumentException("Wasm 模块缺失")
    }

    private fun verifyChecksums(files: Map<String, ByteArray>, bytes: ByteArray) {
        require(bytes.isNotEmpty() && bytes.size <= 16 * 1024) { "哈希清单大小无效" }
        val checksumJson = JSONObject(strictUtf8(bytes))
        val expectedNames = files.keys.filter {
            it != "checksums.json" && it != SIGNATURE_PATH && it != KEY_PATH
        }.toSet()
        require(checksumJson.keys().asSequence().toSet() == expectedNames) {
            "哈希清单条目不一致"
        }
        for (name in expectedNames) {
            val expected = checksumJson.get(name) as? String
                ?: throw IllegalArgumentException("哈希值类型无效")
            require(shaPattern.matches(expected) && expected == sha256(files.getValue(name))) {
                "扩展包内容校验失败"
            }
        }
    }

    private fun strictUtf8(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            require(read <= limit - output.size()) { "扩展包数据超过限制" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(Locale.ROOT, it.toInt() and 0xff)
        }
}
