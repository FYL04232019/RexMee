# M4-02 — Show extracted link or App command in search cards

**Version:** `0.4.7-m4-02` · versionCode `20`  
**Baseline:** M4-01 automatic real-thread read-only inspection; UI-05 accepted.

## Issue

M4-01 persisted each observed share URL and Quark App command in `HmxzThreadState`, but search result cards only showed a status like “已提取分享链接 · 未验证有效性”. Users had to tap Copy or Detail to see the actual content. That conceals the most important information.

## Change

- Search results display every retrieved, validated `links` URL and `shareTexts` App command **in full** in the card, with type labels and no text truncation, ellipsis or fabricated link.
- Strings are selectable by long press; the existing one-tap Copy remains, with selection among multiple values.
- Resource Detail now displays the same real values in full before the Copy and Open actions.
- While checking or when no extracted content exists, keep the existing evidence-based state and actions (Reply/Login/Retry/Open). Do not automatically reply or assert validity.
- Keep same-session read-only automatic inspection, human CAPTCHA confirmation, stable navigation and previously accepted flat UI surfaces.

## Checks

- `tests/check-visible-shares-source.py`: source checks for both card and detail, full text, and copy actions.
- `tests/check-auto-thread-source.py`, `tests/check-flat-button-source.py`, `tests/check-flat-surface-source.py`, `tests/check-nav-icon-source.py`.
- `tests/run-core-smoke.sh`: pure Kotlin behavior including all links, full App share text, no fabrication, and empty behavior.

Android Release build and actual logged-in site visual verification remain separate checks. Package ID `com.rexmee.app`, signing materials, icons, and GitHub workflow are unchanged. Do not present extracted links as verified or transferred.
