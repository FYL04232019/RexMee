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
            "org.rexmee.tmdb", "1.3.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "5f04d0a028d66c7b5e8d5e1952102e4989a8558e7caa816675eca5fc9593bffb",
            previousPublisherFingerprint =
                "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.4.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "876adb6abb98992cd9eb29eb98a59ef57218c6fb7baf1a0cfc6f3cf6db77adb8",
            previousPublisherFingerprint =
                "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.5.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "a78a4206f8b67fcdd03e27ca9f14ca49a841a4b36c7840691283108dad760f36",
            previousPublisherFingerprint =
                "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.6.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "5b1fc987eb22386cb1ce5779ee65d4fdb4bbf35c65a38328361c5db0c4617164",
            previousPublisherFingerprint =
                "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.tmdb", "1.7.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "db11a082d82cab57012aba8f304aee5feb7439d7a1c750e81d1af3c5f771685c",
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
            "org.rexmee.media-intelligence", "1.6.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "8184670c84665dec362c0f7c5e9cbcaffacfe7fdd257164a461d70757c829509",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.7.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "b5a73f5844a03970310e065b397404551405f2ff406cd6b16ca6f018cb2b4af3",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.8.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "b1c91f9dfeafa9ddb9bab310ae5e913ac845c7dc8119cd2101dc31b73912a828",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.9.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "702593a7a2a2cbd8279a2c4dc73cc58d1bfc862dfd4819eee3869ab28f6f6a08",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.10.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "4409f195c316606098395bbe1e10de600c2cf13f927ab5ebdc242afea00aec94",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.11.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "ff046ac7d056171aca7fa305e755d9b4451b2c0d0049fcf3e2450130cb27f2b6",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.12.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "75c3641f69bd0d9e9a8eed953cb60d837fe58c3ae47efbf17a6af55f105c3ca4",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.13.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "8314209e9ac060d95c420f9f77dac4e79814a275a8ab907639acbc61ab7d734b",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.14.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "08c151eea8f196fa130cf4a04cbff5d6e5ddd057008d247d5838aec0fce459db",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.15.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "74026d92822690bfd60b55acc404c03bbd18d70a800fde4da596c4bd33a91e77",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        ),
        TrustedPublisherRecoveryAnchor(
            "org.rexmee.media-intelligence", "1.16.0",
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61",
            "54699caa94caf8906f40c218af2278aeab2dc7a6a7bda7ff7306e066f229d512",
            previousPublisherFingerprint =
                "c763243a7925b86813ec997362e730504c2f1281516c623d2a14b999e366718b"
        )
    )

    fun isPinnedVerifiedPackage(inspected: InspectedExtensionPackage): Boolean =
        anchors.any { it.matches(inspected) }
}
