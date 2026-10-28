# RexMee M4-02 — Display actual share URL or App command in results

**Version:** `0.4.7-m4-02`, versionCode `20`; baseline: M4-01 `0.4.6-m4-01`.

## Problem
The M4-01 scanner already collected observed share URLs and Quark App commands, but results rendered only `已提取分享链接 · 未验证有效性`; the real data was hidden behind Copy and in a selector dialog.

## Solution
- The Search result card displays each real, validated share URL and each Quark App command in **full**, before its Copy button. Long text wraps, remains selectable, and is not ellipsized.
- The Resource Detail displays the exact same values in full, with existing Copy/Open controls.
- Multiple values are each labeled, while the existing Copy button opens the explicit single-item chooser. No invented link or automatic App-command-to-URL conversion.
- Unrecognized/locked threads continue to use the actual original post states: Reply, Login, Retry, Open.
- Share text is sourced only from `HmxzThreadState.links` / `shareTexts`, not from the search title or cached assumptions.
- Site auto-inspection, human CAPTCHA, reply permission, navigation, UI-05 surface styles, package identity, fixed signing, and CI unchanged.

## Checks
- `tests/check-visible-shares-source.py`
- `tests/check-auto-thread-source.py`
- `tests/check-flat-button-source.py`
- `tests/check-flat-surface-source.py`
- `tests/check-nav-icon-source.py`
- `tests/run-core-smoke.sh`

All source and Kotlin core checks pass. **Android Release build and device-site visual verification remain independent pending checks.** No claim of link validity or cloud transfer.
