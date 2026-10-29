# RexMee M3-03 — Verified-link-first (v0.3.5-m3-03)

## Goal

Search -> choose a website-provided quick reply -> manually enter the original site's CAPTCHA in a RexMee dialog -> explicitly confirm a single form submission -> GET the original thread again -> display/copy the actual visible `pan.quark.cn/s/...` link. **No link, no transfer**.

## Implementation scope

- Native CAPTCHA dialog snapshots the image already displayed in the logged-in original WebView. Refresh uses the site's own CAPTCHA image endpoint; the user must read and type the code.
- Reply submission uses the original `#quick_reply_form` method/action and rechecks reply option text. Requires user's explicit `提交回复` click; no auto-replies or CAPTCHA solving.
- The website handles CAPTCHA and posting; clicking submit is not considered successful posting. It refreshes the original thread and extracts only currently visible links, never a fabricated address.
- Verified visible URLs are shown in the search cards and in the copy dialog. No cloud drive save/transfer attempted; Quark Drive authorization/API remains an independent prerequisite.
- Keep original package, launcher resources, signing workflow, AI settings and database unchanged.

## Tests performed

- Core Kotlin smoke: PASS.
- Offline Chromium with supplied HTML post: CAPTCHA image snapshot PASS (synthetic picture), form prefill PASS, user-tap triggered normal form submit called exactly once PASS. No live website post sent.
- Archive integrity and expected changes: PASS.

## Explicitly NOT verified

- Android assembleRelease/lint/testReleaseUnitTest in GitHub Actions.
- Live site CAPTCHA acceptance, successful reply and unlocked share URL on an authenticated account.
- Actual Quark Drive authorization/save-as or media library transfer.

## Security notes

- The answer is not persisted, and existing website sessions remain in WebView. No CAPTCHA solving or bypass, no password scraping, no auto-reply until explicit confirmation.
- If the site's form or path changes, fail closed and prompt the user to use the original website.
