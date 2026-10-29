# M4-03 — Search is a card-only overview; full shares belong to Resource Detail

- Version: `0.4.8-m4-03` (`versionCode` 21); predecessor: M4-02 (`0.4.7-m4-02`).
- Search: compact cards with title, site/post ID, tags, automatic real-thread status, and **查看详情**. The entire card navigates to Resource Detail. No raw URL, App command, or copy/reply controls on the search list.
- Detail: unchanged original full validated links and App share commands, selection/clipboard copy, open-URL actions, and optional human-assisted reply/CAPTCHA workflow when the observed original thread requires a reply.
- The read-only, same-session per-thread background scanner continues to run and update card status. No synthetic data or implied validity/transfer, no automatic replies.
- Explicit separation prevents long share text from crowding result cards or exposing it accidentally in a scrollable result overview; cards and details derive from the same `hmxzChecked` result.
- Validation: `tests/check-visible-shares-source.py`, `tests/check-auto-thread-source.py`, UI regressions, `tests/run-core-smoke.sh`. Signed Release and device review are separate gates.
- Signing config, app identity `com.rexmee.app`, icons, accepted UI-05, and workflow are unchanged.
