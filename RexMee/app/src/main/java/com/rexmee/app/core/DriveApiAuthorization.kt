package com.rexmee.app.core

/** M6-12: website sessions and file-API authorization are separate trust domains. */
enum class DriveApiPermission { LIST_FILES, IMPORT_SHARE }

enum class DriveApiAuthState {
    ADAPTER_UNAVAILABLE, AUTH_REQUIRED, TOKEN_EXPIRED, VERIFICATION_REQUIRED, VERIFIED
}

/** Evidence from a successful, authenticated *provider API* read, never from WebView or cookies. */
data class DriveApiReadProof(
    val providerId: String,
    val accountId: String,
    val checkedAtMillis: Long,
    val tokenExpiresAtMillis: Long,
    val permissions: Set<DriveApiPermission>
)

object DriveApiAuthorizationGate {
    const val MAX_PROOF_AGE_MILLIS = 5 * 60 * 1000L

    fun state(
        providerId: String,
        adapterAvailable: Boolean,
        tokenPresent: Boolean,
        tokenExpiresAtMillis: Long?,
        proof: DriveApiReadProof?,
        nowMillis: Long
    ): DriveApiAuthState {
        // A website login, a retained Cookie, or a bundled WEB_LOGIN plugin is not an API adapter.
        if (!adapterAvailable) return DriveApiAuthState.ADAPTER_UNAVAILABLE
        if (!tokenPresent) return DriveApiAuthState.AUTH_REQUIRED
        if (tokenExpiresAtMillis == null || tokenExpiresAtMillis <= nowMillis)
            return DriveApiAuthState.TOKEN_EXPIRED
        if (proof == null || proof.providerId != providerId || proof.accountId.isBlank() ||
            proof.checkedAtMillis <= 0L || proof.checkedAtMillis > nowMillis ||
            nowMillis - proof.checkedAtMillis > MAX_PROOF_AGE_MILLIS ||
            proof.tokenExpiresAtMillis != tokenExpiresAtMillis ||
            DriveApiPermission.LIST_FILES !in proof.permissions)
            return DriveApiAuthState.VERIFICATION_REQUIRED
        return DriveApiAuthState.VERIFIED
    }

    /** IMPORT_SHARE is never inferred from a successful LIST_FILES probe. */
    fun canImportShare(state: DriveApiAuthState, proof: DriveApiReadProof?): Boolean =
        state == DriveApiAuthState.VERIFIED && proof != null &&
            DriveApiPermission.IMPORT_SHARE in proof.permissions
}
