# RexMee M5-06 — Plugin runtime, capabilities and error isolation

**Candidate:** `0.5.7-m5-06-plugin-runtime`, versionCode 33. Baseline `d392f6386df1fb21398d214c03241dee90f479f2`.

## Implemented
- Add pure-Kotlin `SitePluginRuntime` with operation-level gates for OPEN, SEARCH, RESULTS, THREAD, and user-confirmed REPLY. Every operation re-checks the currently enabled manifest and required read/reply rules.
- Distinguish network, TLS, timeout, wrong-page and parse errors; track in-memory fault status per (site ID, operation) and surface the state in plugin management. Failing site A cannot disable or mutate site B.
- WebView inspection and search callbacks retain site ID, plugin version and invalidation epoch in a scoped ticket. Installation, update, rollback, disable, reset or removal invalidates previous callbacks. Browser request and detail generation guards remain in place.
- Plugin manager now lists actual capabilities, never promising reply for a read-only plugin. Existing 12-second single-detail timeout, TLS fail-closed handling, read-only extraction and manual CAPTCHA/reply confirmation are retained.
- Original fixed signing workflow and package `com.rexmee.app`, icons, UI, cookie storage, embedded Hmxz v1.2.0 and Quark passcode flow unchanged.
- **Isolation limits:** logical operation/callback/fault-state isolation within the same Android process; not a separate OS process nor a guarantee against a WebView renderer crash. No arbitrary external code execution is enabled.

## Evidence gates
- All 15 Python source regression checks PASS, including `check-plugin-runtime-source.py`.
- Complete `tests/run-core-smoke.sh` PASS (Kotlin core/runtime, generated search/thread JavaScript mock-DOM, reply/CAPTCHA user-submit safety).
- ZIP integrity and bounded source diff PASS.
- **Pending:** GitHub Actions Android Release test/lint/build, fixed certificate signing for this candidate, and logged-in real-device tests. Not yet product accepted.

## Next
M5-07: independently install a second real site's plugin and demonstrate search/details without host APK changes; M5-08: two-site integration acceptance and fault injection.
