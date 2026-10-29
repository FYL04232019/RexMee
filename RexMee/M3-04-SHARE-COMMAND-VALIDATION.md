# M3-04 — Share command extraction fix

- Real evidence: user-uploaded unlocked thread `https://www.hmxz.org/thread-26737.htm` on 2026-10-27.
- HTML: `.message[isfirst="1"] .alert.alert-success` contains a Quark App share command, not an HTTPS share URL.
- `EXTRACT_THREAD_JS` now returns `links` (direct URL) and `shareTexts` (App command) independently.
- App commands are copied exactly from the currently visible original post. No conversion to a fictional URL and no automatic transfer.
- The UI updates reply-monitor completion when either type becomes available, and can copy both kinds from the search card.
- Scope: HMXZ first-post resource extraction only. No CAPTCHA or reply logic changed.
- Offline validation: Kotlin core smoke + provided MHTML parse. Android Release build and actual phone verification must still run.
