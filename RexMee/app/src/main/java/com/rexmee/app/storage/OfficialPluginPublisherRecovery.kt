package com.rexmee.app.storage

import com.rexmee.app.core.extensions.InspectedExtensionPackage

/**
 * One pre-existing signed archive can authorize ONE explicit recovery target.
 * Both the plugin identity and original publisher signature are verified by
 * ExtensionPackageInspector; neither a filename nor a remote index is authority.
 */
data class TrustedPublisherRecoveryAnchor(
    val id: String,
    val version: String,
    val publisherFingerprint: String,
    val packageSha256: String,
    val previousPublisherFingerprint: String? = null
) {
    fun matches(inspected: InspectedExtensionPackage): Boolean =
        inspected.publisherSignatureVerified &&
            inspected.manifest.id == id &&
            inspected.manifest.version == version &&
            inspected.publisherFingerprint == publisherFingerprint &&
            inspected.packageSha256 == packageSha256
}

/**
 * Exact packages reviewed and pinned in the APK. A lost-key recovery can
 * also restrict which installed publisher may transition to the new signer.
 * Recovery still requires independent approval, verified signed bytes,
 * and preserves the previous publisher/bytes for rollback.
 */
internal object OfficialPluginPublisherRecovery {
    val anchors: Set<TrustedPublisherRecoveryAnchor> = setOf(
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.1.0",
            "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d",
            "ccb03c68020f95a1de11b0ecc69383ead18e000697d82f6188b7287ed251c233"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.2.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "3a5224c53c1837ab21471efd47b0d7057058949e8f80523fda2c75a8bafc55fa",
            previousPublisherFingerprint =
                "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.1.0",
            "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b",
            "a9208c7b1802080895a331e99a283289ba7f34df1a1c67861d4c6ef8e579772d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.2.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "a14e1076ed2bad065761a83b5f7c30913fd2dd93fea704c5824d7758d7474a0d",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.3.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "f3a72143a1173355db3baf0e801cb77762424cd805fe1453f4ca400c06a4b26e",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.4.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "cf6b8e7e5e577fb90fa1d602887213050f0d9339cae5f9d630c401cb2a2a2a21",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.5.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "95fceb7eb8098b29fb5ebc349bdc3e51f5dc55dabfa7a28569cd1f9f75dd3f83",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.demo-media", "1.1.0",
            "4a4014b29de28548256d2c7310fb2a52f9524168b8e6e62accff44ea141a59b1",
            "45c65bdc1f649c0ce7bdbbb414f1170ee7d79e92a6c0ee2709a8ae1d839ead39"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.stream-intelligence", "1.0.0",
            "6b55ef528dd2d36709f964d9cc2d5c953b769dddc45f8f0ff4b0ca54711c0285",
            "579fe1d04c13987e38a5fc4a2fb6304e601293e914a427f3ae8b6d1bd346bf01"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.wasm-demo", "1.1.0",
            "e290cf815646cd9931705b3d6a980fe39ea8aa77c0e868c12f0a0af3a3aeb3c8",
            "c66d674e518dfbf7b9678cd24efebb79bb4612013176e5b46b4b40d9f753e044"
        )
    )

    fun isPinnedVerifiedPackage(inspected: InspectedExtensionPackage): Boolean =
        anchors.any { it.matches(inspected) }
}
