# RexMee M6-02A · Native Drive Home

Version `0.6.4-m6-02-native-drive-home`, versionCode 41. This is the native UI shell, **not** real Quark file API integration.

## Changes
- Drive homepage: exactly one `＋` add control and small native cards **only for added drives**.
- Existing `WEB_DRIVE` bookmark and a matching drive plugin are merged into one card. Ambiguous plugin claims for the same host are never automatically associated.
- The add menu offers available drive plugins, import `.rxp`, and HTTPS custom website entry.
- Card opens a native detail screen, with official website login and plugin on/off/remove tucked inside the detail.
- Persist explicit added-to-home flags while recognizing previously used M6-01 drive plugin preferences; a removed card remains removed.
- Never invent logged-in status, cloud quota, folder list, file metadata or transfer capability. File APIs and permissioned provider adapters still pending.
- Removed visible desktop WebView `缩小` and `放大` buttons; preserved pinch zoom and the existing login-mode choice.
- All five navigation destinations, `com.rexmee.app`, original fixed release signing process, resource-site plugins and bundled `Quark.rxp` are unchanged.

## Verification
- 22 Python source checks: PASS.
- Full Kotlin and generated DOM/JS smoke suite: PASS, including new drive-home migration/merge/collision tests.
- ZIP integrity and unchanged built-in Quark, HMXZ, and app artwork bytes: PASS.
- **Android Release Build / on-device UI: not yet verified for this commit.** Trigger a new main-branch GitHub Actions run.

Source ZIP Git blob SHA: `123b75c20c387b16b7f506a56bf7b679c46eb00b`.
