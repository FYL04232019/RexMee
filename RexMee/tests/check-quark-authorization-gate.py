#!/usr/bin/env python3
"""M6-12: do not convert Quark website login into fabricated API authorization."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
core = (root/'app/src/main/java/com/rexmee/app/core/DriveApiAuthorization.kt').read_text()
store = (root/'app/src/main/java/com/rexmee/app/storage/QuarkOAuthCredentialStore.kt').read_text()
ui = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
web = (root/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
manifest = (root/'app/src/main/AndroidManifest.xml').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()
assert 'ADAPTER_UNAVAILABLE' in core and 'VERIFICATION_REQUIRED' in core
assert 'if (!adapterAvailable)' in core and 'if (!tokenPresent)' in core
assert 'DriveApiPermission.LIST_FILES !in proof.permissions' in core
assert 'DriveApiPermission.IMPORT_SHARE in proof.permissions' in core
assert 'MAX_PROOF_AGE_MILLIS' in core
assert 'CredentialVault()' in store and 'vault.encrypt(' in store and 'vault.decrypt(' in store
assert 'saveFromProviderExchange' in store and 'loadForProviderVerification' in store
assert 'document.cookie' not in store and 'CookieManager' not in store
assert 'android:allowBackup="false"' in manifest
# Capability disclosure was removed from the UI with all explanatory copy.
# Authorization remains checked by the core permission gate, not by a label.
assert 'DriveApiAuthorizationGate.state(' not in ui
assert 'directQuarkShareTransfer(' in ui
assert 'quarkDesktopOnly = quarkDesktopOnly' in ui and 'isBlockedQuarkMobileUrl' in web
assert 'python3 tests/check-quark-authorization-gate.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print('PASS M6-12 local OAuth vault, explicit API proof gate, no fake Quark authorization')
