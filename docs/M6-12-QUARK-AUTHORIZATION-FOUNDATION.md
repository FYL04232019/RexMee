# M6-12 — Quark file-API authorization foundation (not yet an authorized API integration)

## Verified platform facts (2026-10-30)
- Quark publishes an official Agent Skill using browser OAuth 2.0 and a provider-side CLI. The Skill documents account info and file operations (including share import).
- Official end-user information: https://www.quark.cn/documents/help/quark-drive-skill
- Official Skill repository: https://github.com/quark-clouddrive/quarkclouddrive_offical
- Neither reference establishes approval for RexMee (an independent native Android app) to use the Skill's agent identity, embedded signing keys, or OAuth application credentials. Do **not** copy another client's signing secret or masquerade as its application.

## M6-12 implemented now
- Pure Kotlin permission/auth state gate: an available authorized adapter, an unexpired OAuth token, and recent successful read-only provider API evidence tied to the same account/token expiry are required before a VERIFIED state can exist.
- A file-list read proof does **not** grant transfer/share import permissions. The transfer grant requires separate verified capability evidence.
- Local encrypted OAuth token vault using existing Android Keystore CredentialVault, with no WebView Cookie extraction or plain token logging. Tokens enter this vault only through a future provider-approved token exchange; there is deliberately no manual token-paste UI.
- The existing Quark desktop-only website login, source workflows, plugin identity constraints, package name and pinned signing remain unchanged.
- The drive detail makes the absence of an approved, configured file-API adapter explicit. A successful website login never marks VERIFIED.

## Remaining hard blocker / acceptance requirements
1. Acquire documented Quark authorization **for RexMee itself**, with a native-app-safe grant flow; do not ship shared client_secret/sign_key in the APK.
2. Add the real provider adapter/token exchange and provider-native revocation/refresh handling, without interfering with the desktop-only website login.
3. Verify using a live read-only account/drive-root request. Verify negative cases: missing consent, expired token, provider rejection, revoked account, changing account, network failure.
4. Only after (3) is verified, expose LIST_FILES; share transfer needs separately tested permission and operation confirmation.
5. Real-device login and permission testing remains outstanding. Source checks and a signed CI build are not provider authorization evidence.

## Version scope
0.6.15-m6-12-auth-foundation / versionCode 52, package com.rexmee.app, fixed signing workflow, no debug distribution.
