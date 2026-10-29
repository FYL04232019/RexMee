# M5-06 — Shared site plugin runtime / capability and fault isolation

**Source candidate:** `0.5.7-m5-06-plugin-runtime`, versionCode 33.
**Parent:** M5-05 + passcode follow-up (`0.5.6-m5-05-passcode`).

## Scope and behavior

- Adds Android-independent `SitePluginRuntime` to gate **OPEN / SEARCH / RESULTS / THREAD / REPLY** operations against the **current enabled plugin manifest** and the actual availability of read/reply rules. The manager UI lists only the declared, implemented actions. No third-party arbitrary JS, DEX/JAR, or Android permission access is added.
- Operations receive a `(plugin ID, version, operation, epoch)` ticket. Changes to an installed plugin, reset, rollback, disable or uninstall call `invalidate(id)`; asynchronous WebView parsing callbacks from an earlier version/epoch are ignored. The host's existing browser request IDs and detail-generation tokens remain in place.
- Scoped runtime errors: **network / TLS / timeout / wrong page / parse**. Failure counters are isolated by `(plugin ID, operation)` and displayed as a nonblocking status in plugin management; a successful operation resets that operation's counter. A failing plugin does not disable or mutate another plugin. A user may retry, and no automatic reply or CAPTCHA solve is introduced.
- Existing detail-only 12-second read timeout is retained; browser HTTP transport failures and TLS failures are routed into the same per-plugin error classifications. Search result parsing and the manual reply selection are gated. The exact share link/Quark passcode and tap-to-copy flow remains unchanged.
- Per-site health is **in-memory diagnostic state**, not a durable crash report. Isolation here is capability/callback/error-state isolation in the host, **not a separate Android process**, not a guarantee that Chromium/WebView crashes are contained, and not a claim of third-party arbitrary script sandboxing.

## Tests and acceptance

- `tests/check-plugin-runtime-source.py` and the other 14 existing source checks: **PASS**.
- `tests/run-core-smoke.sh`: **PASS** (Kotlin module tests including `PluginRuntimeSmoke.kt`, generated search/thread JS and mock-DOM tests, and explicit-submit-only reply/captcha JS tests).
- ZIP integrity, input/output source comparison, declared app identity and unchanged signing workflow: checked during packaging.
- **Pending:** full Android Gradle Release tests, lint, fixed-signature APK build and signed APK verification; real-device plugin upgrade/rollback, error recovery and two-real-site integration. These are not implied by source tests.

## Next boundary

M5-07 must demonstrate a second genuine site's independent `.rexplugin` search and detail flow without changing the host APK; M5-08 integration acceptance then validates independent updates, errors and legacy Hmxz behavior before entering M6 drives.
