package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** M6-101A: read-only description of a candidate plugin. Not an execution grant. */
data class ExtensionCapability(val id: String, val version: Int, val entry: String)

data class ExtensionPermissions(
    val networkDomains: List<String>,
    val mediaBytes: Boolean,
    val cloudWrite: Boolean
)

data class ExtensionManifest(
    val id: String,
    val name: String,
    val version: String,
    val publisherKeyId: String,
    val hostApiMin: Int,
    val hostApiMax: Int,
    val rulesPath: String,
    val capabilities: List<ExtensionCapability>,
    val permissions: ExtensionPermissions
) {
    fun supportsHost(api: Int): Boolean = api in hostApiMin..hostApiMax

    companion object {
        const val CURRENT_HOST_API = 1
    }
}

/**
 * Data-only manifest decoder. APK DEX/JAR/native modules, wasm, and privileged
 * extension execution are intentionally NOT supported by M6-101A.
 * Parsing a manifest does not authenticate its claimed publisherKeyId.
 */
object ExtensionManifestParser {
    private val pluginId = Regex("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,7}")
    private val capabilityId = Regex("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){2,7}")
    private val semver = Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")
    private val token = Regex("[A-Za-z][A-Za-z0-9_]{0,63}")
    private val publisherId = Regex("[A-Za-z0-9._-]{3,96}")
    private val rulePath = Regex("rules/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.json")

    fun parse(bytes: ByteArray): ExtensionManifest {
        require(bytes.isNotEmpty() && bytes.size <= 16 * 1024) { "扩展清单大小无效" }
        val jsonText = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
        val root = JSONObject(jsonText)
        root.exactKeys(setOf("packageType", "formatVersion", "id", "name",
            "version", "hostApi", "publisherKeyId", "runtime", "capabilities",
            "permissions"))
        require(root.strictString("packageType") == "rexmee.extension") { "非统一扩展包协议" }
        require(root.strictInt("formatVersion") == 1) { "扩展包协议版本不支持" }

        val id = root.strictString("id")
        require(pluginId.matches(id) && id.length <= 96) { "扩展 ID 无效" }
        val name = root.strictString("name")
        require(name.isNotBlank() && name.length <= 60 && name.none { it.isISOControl() }) {
            "扩展名称无效"
        }
        val version = root.strictString("version")
        require(semver.matches(version)) { "扩展版本无效" }
        val publisher = root.strictString("publisherKeyId")
        require(publisherId.matches(publisher)) { "发行者密钥标识无效" }

        val host = root.getJSONObject("hostApi")
        host.exactKeys(setOf("min", "max"))
        val min = host.strictInt("min")
        val max = host.strictInt("max")
        require(min in 1..10000 && max in min..10000) { "Host API 范围无效" }

        val runtime = root.getJSONObject("runtime")
        // A read-only evaluator is the only declared runtime in 101A.
        runtime.exactKeys(setOf("type", "rulesPath"))
        require(runtime.strictString("type") == "declarative") { "尚未支持执行型插件" }
        val rulesPath = runtime.strictString("rulesPath")
        require(rulePath.matches(rulesPath)) { "规则路径无效" }

        val caps = root.getJSONArray("capabilities")
        require(caps.length() in 1..32) { "扩展能力数量无效" }
        val capabilities = (0 until caps.length()).map { index ->
            val item = caps.getJSONObject(index)
            item.exactKeys(setOf("id", "version", "entry"))
            val capId = item.strictString("id")
            val entry = item.strictString("entry")
            val capVersion = item.strictInt("version")
            require(capabilityId.matches(capId) && capId.length <= 96) { "能力 ID 无效" }
            require(capVersion in 1..1000 && token.matches(entry)) { "能力接口无效" }
            ExtensionCapability(capId, capVersion, entry)
        }
        require(capabilities.map { it.id }.distinct().size == capabilities.size) {
            "同一插件不能重复声明能力"
        }

        val permissions = root.getJSONObject("permissions")
        permissions.exactKeys(setOf("networkDomains", "mediaBytes", "cloudWrite"))
        val domains = permissions.getJSONArray("networkDomains")
        require(domains.length() <= 16) { "网络域名声明过多" }
        val networkDomains = (0 until domains.length()).map { index ->
            domains.get(index) as? String ?: throw IllegalArgumentException("网络域名类型无效")
        }
        val mediaBytes = permissions.strictBoolean("mediaBytes")
        val cloudWrite = permissions.strictBoolean("cloudWrite")
        // The first delivery supports only read-only declarative content.
        // This does not affect existing RexMee cloud file operations.
        require(networkDomains.isEmpty() && !mediaBytes && !cloudWrite) {
            "声明式扩展协议暂不支持外部权限"
        }
        return ExtensionManifest(id, name, version, publisher, min, max,
            rulesPath, capabilities, ExtensionPermissions(networkDomains, mediaBytes, cloudWrite))
    }

    private fun JSONObject.exactKeys(expected: Set<String>) {
        require(keys().asSequence().toSet() == expected) { "扩展协议字段不符合要求" }
    }

    private fun JSONObject.strictString(key: String): String =
        get(key) as? String ?: throw IllegalArgumentException("字符串字段无效：" + key)

    private fun JSONObject.strictBoolean(key: String): Boolean =
        get(key) as? Boolean ?: throw IllegalArgumentException("布尔字段无效：" + key)

    private fun JSONObject.strictInt(key: String): Int {
        val n = get(key) as? Number ?: throw IllegalArgumentException("整数字段无效：" + key)
        val raw = n.toString()
        require(raw.matches(Regex("[0-9]{1,8}"))) { "整数值无效：" + key }
        return raw.toInt()
    }
}
