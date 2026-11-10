package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Bounded, READ-ONLY inspection of a .rxp candidate.
 * It does not install, enable, execute or authenticate plugin code.
 */
data class InspectedExtensionPackage(
    val manifest: ExtensionManifest,
    val packageSha256: String,
    val entryNames: Set<String>,
    val publisherSignatureVerified: Boolean = false
)

object ExtensionPackageInspector {
    private const val MAX_PACKAGE_BYTES = 1024 * 1024
    private const val MAX_UNCOMPRESSED_BYTES = 2 * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 512 * 1024
    private const val MAX_ENTRIES = 32
    private val allowedPath = Regex(
        "manifest\\.json|checksums\\.json|signatures/package\\.ed25519|" +
            "rules/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.json"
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
        require(files.containsKey(manifest.rulesPath)) { "缺少声明的规则文件" }

        if (files.containsKey("checksums.json")) verifyChecksums(files)

        // Publisher name or signature bytes alone do not prove authenticity.
        // Installation requires a later stage's trusted signature verification.
        return InspectedExtensionPackage(manifest, sha256(archive), files.keys.toSet())
    }

    private fun verifyChecksums(files: Map<String, ByteArray>) {
        val bytes = files.getValue("checksums.json")
        require(bytes.size <= 16 * 1024) { "哈希清单过大" }
        val checksumJson = JSONObject(bytes.toString(Charsets.UTF_8))
        val expectedNames = files.keys.filter {
            it != "checksums.json" && it != "signatures/package.ed25519"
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

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(Locale.ROOT, it.toInt() and 0xff)
        }
}
