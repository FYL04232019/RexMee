import com.rexmee.app.core.DriveApiAuthorizationGate
import com.rexmee.app.core.DriveApiAuthState
import com.rexmee.app.core.DriveApiPermission
import com.rexmee.app.core.DriveApiReadProof

fun main() {
    val now = 1_800_000_000_000L
    val expires = now + 3_600_000L
    val proof = DriveApiReadProof("quark", "account-123", now - 1_000L, expires,
        setOf(DriveApiPermission.LIST_FILES))
    fun status(adapter: Boolean, token: Boolean, end: Long? = expires,
               evidence: DriveApiReadProof? = proof, whenChecked: Long = now) =
        DriveApiAuthorizationGate.state("quark", adapter, token, end, evidence, whenChecked)
    check(status(false, true) == DriveApiAuthState.ADAPTER_UNAVAILABLE)
    check(status(false, false) == DriveApiAuthState.ADAPTER_UNAVAILABLE)
    check(status(true, false) == DriveApiAuthState.AUTH_REQUIRED)
    check(status(true, true, now - 1) == DriveApiAuthState.TOKEN_EXPIRED)
    check(status(true, true, null) == DriveApiAuthState.TOKEN_EXPIRED)
    check(status(true, true, evidence = null) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(providerId = "other")) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(accountId = "")) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(tokenExpiresAtMillis = expires + 1)) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(checkedAtMillis = now + 1)) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(checkedAtMillis = now - 300_001L)) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true, evidence = proof.copy(permissions = emptySet())) == DriveApiAuthState.VERIFICATION_REQUIRED)
    check(status(true, true) == DriveApiAuthState.VERIFIED)
    check(!DriveApiAuthorizationGate.canImportShare(status(true, true), proof))
    check(DriveApiAuthorizationGate.canImportShare(status(true, true),
        proof.copy(permissions = setOf(DriveApiPermission.LIST_FILES, DriveApiPermission.IMPORT_SHARE))))
    println("PASS DriveApiAuthorizationSmoke")
}
