package com.rexmee.app.core.plugins

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.PublicKey
import java.security.cert.CertificateFactory
import java.util.Base64

/** The trust key comes ONLY from this APK's verified signing certificate. */
object InstalledRexMeeCatalogTrust {
    @Suppress("DEPRECATION")
    fun publicKey(context: Context): PublicKey {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            context.packageManager.getPackageInfo(
                context.packageName, PackageManager.GET_SIGNATURES)
        }
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else info.signatures
        require(signers != null && signers.size == 1) {
            "RexMee 官方 APK 证书数量无效"
        }
        val der = signers.single().toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(der)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        require(digest == TrustedOnlinePluginFeed.SIGNER_CERT_SHA256) {
            "RexMee APK 证书与受信目录身份不一致"
        }
        return CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)).publicKey
    }
}

/**
 * Cached envelope is always independently signature-verified before use.
 * Highest accepted sequence/digest survive app restart to stop replay of an
 * older validly signed catalog or changed data at the same sequence.
 */
class VerifiedOnlineCatalogCache(private val context: Context) {
    private val prefs = context.getSharedPreferences(
        "rexmee_official_online_catalog_v1", Context.MODE_PRIVATE)

    private fun key() = InstalledRexMeeCatalogTrust.publicKey(context)

    fun cached(): VerifiedOnlinePluginFeed? {
        return try {
            val encoded = prefs.getString("feed", null) ?: return null
            val sig = prefs.getString("signature", null) ?: return null
            val raw = Base64.getDecoder().decode(encoded)
            TrustedOnlinePluginFeed.verify(raw, sig, key(),
                prefs.getLong("sequence", 0L), prefs.getString("digest", null))
        } catch (_: Exception) {
            null
        }
    }

    fun refresh(): VerifiedOnlinePluginFeed {
        val verified = TrustedOnlinePluginFeed.fetchAndVerify(
            OnlinePluginFeedHttpsTransport, key(),
            prefs.getLong("sequence", 0L), prefs.getString("digest", null))
        require(prefs.edit()
            .putLong("sequence", verified.sequence)
            .putString("digest", verified.digest)
            .putString("feed", Base64.getEncoder()
                .encodeToString(verified.signedBytes))
            .putString("signature", verified.signatureText)
            .commit()) { "可信在线目录缓存写入失败" }
        return verified
    }
}
