package com.rexmee.app.core.plugins

import org.json.JSONObject
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.util.Base64

/**
 * U4c: a publicly readable feed has no installation authority until its exact
 * bytes verify against the public half of the *already installed, pinned*
 * RexMee APK signer. Plugin publisher signatures remain independently bound
 * by ExtensionPackageStore. A JSON origin or a TLS connection is never proof.
 */
data class VerifiedOnlinePluginFeed(
    val catalog: TrustedPluginCatalog,
    val sequence: Long,
    val digest: String,
    val signedBytes: ByteArray,
    val signatureText: String
)

object TrustedOnlinePluginFeed {
    const val CHANNEL = "rexmee-plugin-feed-v1"
    const val ORIGIN = "FYL04232019/RexMee"
    // Dedicated public distribution repository; no token or external mirror.
    internal fun contentsUrl(path: String): String = OnlinePluginFeedHttpsTransport.contentsUrl(path)
    const val FEED_PATH = "feed/catalog-v1.json"
    const val SIGNATURE_PATH = "feed/catalog-v1.sig"
    const val SIGNER_CERT_SHA256 =
        "b1484335df902d83ab84f1879798e82f9fbe9b3fb7f75b0bb52dcc1f9208ae7b"
    private const val MAX_INDEX_BYTES = 96 * 1024
    private const val MAX_SIGNATURE_BYTES = 8 * 1024
    private val path = Regex("plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*\\.rxp")

    fun signatureAlgorithm(key: PublicKey): String = when (key.algorithm.uppercase()) {
        "RSA" -> "SHA256withRSA"
        "EC", "ECDSA" -> "SHA256withECDSA"
        else -> throw IllegalArgumentException("不支持的目录验证密钥算法")
    }

    private fun hash(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun verify(
        feedBytes: ByteArray, signatureText: String, apkSignerKey: PublicKey,
        minimumSequence: Long = 0L, knownDigest: String? = null
    ): VerifiedOnlinePluginFeed {
        require(feedBytes.size in 10..MAX_INDEX_BYTES) { "在线目录长度无效" }
        require(signatureText.length in 1..MAX_SIGNATURE_BYTES &&
            signatureText.all { it.code in 32..126 || it == '\n' || it == '\r' }) {
            "目录签名编码无效"
        }
        val rawSignature = try {
            Base64.getDecoder().decode(signatureText.trim())
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("在线目录签名格式无效")
        }
        require(rawSignature.size in 48..2048) { "目录签名长度无效" }
        val valid = Signature.getInstance(signatureAlgorithm(apkSignerKey)).apply {
            initVerify(apkSignerKey)
            update(feedBytes)
        }.verify(rawSignature)
        require(valid) { "在线目录签名不匹配" }

        val root = JSONObject(feedBytes.toString(Charsets.UTF_8))
        require(root.keys().asSequence().toSet() ==
            setOf("schemaVersion", "channel", "sequence", "catalog") &&
            root.getInt("schemaVersion") == 1 &&
            root.getString("channel") == CHANNEL) {
            "在线目录协议不兼容"
        }
        val sequence = root.getLong("sequence")
        require(sequence > 0 && minimumSequence >= 0) { "目录序列号无效" }
        val digest = hash(feedBytes)
        require(sequence >= minimumSequence) { "在线目录版本回退" }
        if (sequence == minimumSequence && minimumSequence > 0) {
            require(digest == knownDigest) { "同序列目录内容发生变化" }
        }
        val catalogBytes = root.getJSONObject("catalog").toString()
            .toByteArray(Charsets.UTF_8)
        val catalog = TrustedPluginCatalog.parse(catalogBytes)
        require(ORIGIN == TrustedPluginCatalog.ORIGIN) { "在线目录来源无效" }
        return VerifiedOnlinePluginFeed(catalog, sequence, digest,
            feedBytes.clone(), signatureText.trim())
    }

    fun packageUrl(feed: VerifiedOnlinePluginFeed, item: TrustedCatalogEntry): String {
        require(feed.catalog.find(item.family, item.id) == item && path.matches(item.path)) {
            "只能使用已验签在线目录的插件路径"
        }
        return contentsUrl(item.path)
    }

    fun fetchAndVerify(
        transport: CatalogPackageTransport, apkSignerKey: PublicKey,
        minimumSequence: Long = 0L, knownDigest: String? = null
    ): VerifiedOnlinePluginFeed {
        val body = transport.fetch(contentsUrl(FEED_PATH), MAX_INDEX_BYTES)
        val signature = transport.fetch(contentsUrl(SIGNATURE_PATH), MAX_SIGNATURE_BYTES)
            .toString(Charsets.US_ASCII)
        return verify(body, signature, apkSignerKey, minimumSequence, knownDigest)
    }
}

/** One exact public read-only origin. The shared client rejects unsafe URLs. */
object OnlinePluginFeedHttpsTransport : CatalogPackageTransport {
    private val contents = GithubCatalogContentsTransport(
        "FYL04232019/RexMee-Plugin-Feed", "main", allowFeed = true)

    internal fun contentsUrl(path: String): String = contents.url(path)

    override fun fetch(url: String, maxBytes: Int): ByteArray = contents.fetch(url, maxBytes)
}

/** Fail closed for new remote versions, never downgrade to an older APK package. */
class VerifiedOnlineCatalogInstaller(
    private val feed: VerifiedOnlinePluginFeed,
    private val transport: CatalogPackageTransport = OnlinePluginFeedHttpsTransport
) {
    fun downloadAndPreview(
        item: TrustedCatalogEntry,
        previewer: (java.io.InputStream) -> com.rexmee.app.storage.UnifiedInstallPreview
    ): TrustedCatalogProposal {
        val bytes = transport.fetch(TrustedOnlinePluginFeed.packageUrl(feed, item), item.size)
        return TrustedCatalogInstaller(feed.catalog).verifyAndPreview(item, bytes, previewer)
    }
}
