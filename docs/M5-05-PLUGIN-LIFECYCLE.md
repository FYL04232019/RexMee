# M5-05 — Plugin update, rollback, and runtime lifecycle

**Candidate:** `0.5.5-m5-05-plugin-lifecycle`, versionCode 31.
**Baseline:** `0.5.4-m5-04-host-decoupling`, commit `95daa385aa958cd7144fdbb3441d9aada034c97c`.

## Changes
- Install a newer external `.rexplugin` over an installed version without uninstalling and without changing its enabled/disabled state; a brand-new plugin still starts disabled.
- Reject plugin updates that modify plugin ID, HTTPS origin, search URL template, permissions, or the presence of read/reply rules. Strictly require numeric version increase; same-version duplicate is idempotent only when identical.
- Before activating a new manifest, write and validate a staged copy, preserve one previous manifest as `.rollback`, and restore that manifest if activation fails. A restart can recover an interrupted update if active manifest is missing.
- Expose an explicit confirmation-based previous-version action in plugin management; restoring prior rules does not clear user cookies, sign-in sessions, or account data. Uninstall/reset removes rollback before removing active manifest, so crash recovery cannot inadvertently undo user removal.
- Updating, enabling/disabling, uninstalling, resetting or rolling back the current plugin cancels the detail read, closes the site browser and clears in-memory search and checked-thread data.
- Bundled Hmxz v1.2.0 manifest and existing v1/v2/v3 plugin ABI remain unchanged. Third-party JS, native code loading, automated CAPTCHA/POST and drive transfer are not enabled.

## Checks and limits
- 13 source regression checks: PASS (including new lifecycle guard).
- Full combined Kotlin core tests, generated search/thread JS mock, reply/CAPTCHA confirmation mock: PASS.
- ZIP integrity and bounded diff: PASS; source blob `a9d1a44d96c21c03aeb77a81d43c1bc1273151dc`.
- Android Release Gradle build, fixed certificate signing for this version, device upgrade/rollback and real site testing: **pending**. No device acceptance is implied.
- Invariants: app ID `com.rexmee.app`, original fixed signing workflow, no Debug APK, accepted icons/navigation/UI/cookie store unchanged.
