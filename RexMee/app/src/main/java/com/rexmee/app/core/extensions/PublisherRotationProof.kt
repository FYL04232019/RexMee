package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec

/** The previous publisher's cryptographic consent, not a new publisher's self-claim. */
data class VerifiedPublisherRotation(
    val pluginId: String,
    val targetVersion: String,
    val previousPublisherFingerprint: String,
    val nextPublisherFingerprint: String,
    val manifestSha256: String
)

/**
 * The prior signing key signs the exact domain-separated statement bytes.
 * The new publisher's package signature also binds all three proof files via
 * checksums.json. A previous SPKI is only authenticated against an already
 * installed, verified fingerprint by ExtensionPackageStore, never by its mere
 * presence in an imported ZIP or remote catalog.
 */
object PublisherRotationProof {
    const val STATEMENT_PATH = "signatures/rotation.json"
    const val SIGNATURE_PATH = "signatures/rotation.ecdsa"
    const val PREVIOUS_KEY_PATH = "signatures/previous.spki"
    const val PROTOCOL = "rexmee.publisher-rotation.v1"
    val ENTRIES = setOf(STATEMENT_PATH, SIGNATURE_PATH, PREVIOUS_KEY_PATH)
    private val hex = Regex("[a-f0-9]{64}")

    /** Reject arbitrary 256-bit EC curves: both signers must use NIST P-256. */
    fun isP256(key: PublicKey): Boolean {
        if (key !is ECPublicKey) return false
        val nist = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }.getParameterSpec(ECParameterSpec::class.java)
        val actual = key.params
        return actual.curve == nist.curve && actual.generator == nist.generator &&
            actual.order == nist.order && actual.cofactor == nist.cofactor
    }

    fun verify(
        statement: ByteArray,
        signature: ByteArray,
        previousSpki: ByteArray,
        manifestBytes: ByteArray,
        manifest: ExtensionManifest,
        nextPublisherFingerprint: String
    ): VerifiedPublisherRotation {
        require(statement.size in 80..2048 &&
            signature.size in 32..256 && previousSpki.size in 32..512) {
            "发布者轮换证明大小无效"
        }
        val oldKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(previousSpki))
        require(isP256(oldKey)) { "旧发布者不是 NIST P-256 密钥" }
        val oldFingerprint = ExtensionPackageInspector.sha256(previousSpki)
        require(hex.matches(oldFingerprint) && hex.matches(nextPublisherFingerprint) &&
            oldFingerprint != nextPublisherFingerprint) { "轮换发布者身份无效" }
        val decoded = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(statement)).toString()
        val root = JSONObject(decoded)
        require(root.keys().asSequence().toSet() == setOf(
            "protocol", "pluginId", "targetVersion", "previousPublisherFingerprint",
            "nextPublisherFingerprint", "manifestSha256"
        )) { "发布者轮换声明字段无效" }
        val manifestDigest = ExtensionPackageInspector.sha256(manifestBytes)
        require(root.get("protocol") == PROTOCOL &&
            root.get("pluginId") == manifest.id &&
            root.get("targetVersion") == manifest.version &&
            root.get("previousPublisherFingerprint") == oldFingerprint &&
            root.get("nextPublisherFingerprint") == nextPublisherFingerprint &&
            root.get("manifestSha256") == manifestDigest) {
            "发布者轮换声明不匹配插件身份、版本或内容"
        }
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(oldKey)
        verifier.update(statement)
        require(verifier.verify(signature)) { "旧发布者未签署有效轮换授权" }
        return VerifiedPublisherRotation(manifest.id, manifest.version, oldFingerprint,
            nextPublisherFingerprint, manifestDigest)
    }
}
