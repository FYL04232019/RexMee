# M6-01: simplify Quark web login UI

Based on version 0.6.1. New source candidate 0.6.2-m6-01-simple-login / versionCode 39.

- Remove the two user-requested device-conflict buttons and the obsolete manual-reset control, including their prompts.
- Eliminate artificial login blocking based on prior manual device conflict reports (including bookmarked official drive page).
- Migrate legacy user-attested state: DEVICES_CONFIRMED => WEB_REPORTED; PAUSED => NOT_STARTED. No authentication, cookies or site plugin data are deleted.
- Retain manual 'web page usable' hint; it is not proof of server authentication.
- Keep HTTPS-only official Quark URL, mobile-to-download-page interception, explicit desktop mode selection, login persistence, no auto-login, no Cookie reads, no file listing and no transfer. Android fixed signing pipeline remains unchanged.
- Important: unrelated genuine server session expiration is handled normally by the site; this change makes no claim that device limits are nonexistent.
- Kotlin core smoke and Python tests are source-level verification only until new fixed-key Release build and on-device review.
