# RexMee M4-03 — Search is a card-only overview; full shares belong to Resource Detail

- Version: `0.4.8-m4-03` (`versionCode` 21); predecessor: M4-02 (`0.4.7-m4-02`).
- Search: compact cards with title, site/post ID, tags, automatic real-thread status, and **查看详情**. The entire card navigates to Resource Detail. No raw URL, App command, or copy/reply controls on the search list.
- Detail: unchanged original full validated links and App share commands, selection/clipboard copy, open-URL actions, and optional human-assisted reply/CAPTCHA workflow when the observed original thread requires a reply.
- Failed/unrecognized inspection can be retried from Resource Detail.
- Read-only, same-session per-thread background scanner remains and updates card status. No synthetic data, implied validity/transfer, or automatic replies.
- Cards and details derive from the same `hmxzChecked` result.
- Source checks: `tests/check-visible-shares-source.py`, `tests/check-auto-thread-source.py`, `tests/check-flat-button-source.py`, `tests/check-flat-surface-source.py`, `tests/check-nav-icon-source.py`, `tests/run-core-smoke.sh` PASS.
- Signed Release build and device review are separate gates, not claimed passed.
- Signing configuration, app identity `com.rexmee.app`, icons, accepted UI-05 and workflow untouched.
