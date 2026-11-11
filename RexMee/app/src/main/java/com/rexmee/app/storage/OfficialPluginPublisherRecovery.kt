package com.rexmee.app.storage

import com.rexmee.app.core.extensions.InspectedExtensionPackage

/**
 * App-pinned, exact-byte recovery anchors for packages already published in
 * the repository's plugins/ directory. These hashes are NOT supplied by the
 * imported package or a mutable remote URL. Only a verified signature AND a
 * matching immutable archive hash can authorize a publisher rebind preview.
 *
 * This is a narrowly-scoped historical recovery path, not generalized key
 * rotation or a replacement for the future signed distribution index.
 */
internal object OfficialPluginPublisherRecovery {
    val packageSha256: Set<String> = setOf(
        // plugins/metadata/TMDB.rxp 1.1.0
        "ccb03c68020f95a1de11b0ecc69383ead18e000697d82f6188b7287ed251c233",
        // plugins/samples/MediaIntelligence.rxp 1.1.0
        "a9208c7b1802080895a331e99a283289ba7f34df1a1c67861d4c6ef8e579772d",
        // plugins/samples/MediaIntelligenceDemo.rxp 1.1.0
        "45c65bdc1f649c0ce7bdbbb414f1170ee7d79e92a6c0ee2709a8ae1d839ead39",
        // plugins/samples/StreamIntelligence.rxp 1.0.0
        "579fe1d04c13987e38a5fc4a2fb6304e601293e914a427f3ae8b6d1bd346bf01",
        // plugins/samples/WasmDemo.rxp 1.1.0
        "c66d674e518dfbf7b9678cd24efebb79bb4612013176e5b46b4b40d9f753e044"
    )

    fun isPinnedVerifiedPackage(inspected: InspectedExtensionPackage): Boolean =
        inspected.publisherSignatureVerified && inspected.publisherFingerprint != null &&
            inspected.packageSha256 in packageSha256
}
