# M6-14J — Reply-gate before source extraction

Release: 0.6.35-m6-14j-reply-first (versionCode 72), stable application ID com.rexmee.app and original pinned Release signing. No debug release.

## User-approved workflow (HMXZ pilot, generic source implementation)
1. Open exactly the selected site's first post under its allowed origin and thread ID.
2. Run a **read-only reply gate** against the configured first-post and visible warning selectors. Do not scan links, access codes, App share commands, or cloud tabs at this stage.
3. If the post contains any still-visible reply warning, return REPLY_REQUIRED with no extracted resources, **even when the first post contains public links**. Offer the site-owned quick reply and manual CAPTCHA workflow.
4. Once the user explicitly submits their reply, await the site's response and reopen the original thread with an independent **GET**, never replay a POST. Run the gate again.
5. Only when the gate returns CLEAR, execute the existing complete resource extractor once and show the real links/commands. If still locked, report the restriction instead; if the gate is unrecognized or login is required, fail closed.
6. A previously replied/unlocked post goes directly from CLEAR to the extractor, without posting a duplicate reply.
7. Check the gate ahead of both ordinary first-post parsing and multi-platform tab iteration. Keep the existing exact-host/path checks and callbacks.

## Regression input
`RexMee/tests/fixtures/hmxz-mixed-reply.html` mirrors the supplied MHT first-post structure: one visible Quark share and two visible `alert-warning` nodes with the site wording. This verifies the gate wins over any public share. The source regression also checks the two reader routes and the original-thread GET after submission.

## Scope
This stage addresses execution **order** only. It deliberately preserves the existing link validator, optional single-link access-code parser, provider decoding, explicit user CAPTCHA/POST, and transfer authorization rules. It does not yet claim general multi-link code pairing, logged-in real-site approval, or successfully saving a cloud share.

## Verification
CI: regression script, release tests, release lint, unsigned release assemble, fixed-cert sign and verify, publish signed prerelease. On-device: public+locked mixed post, previously unlocked post, failed CAPTCHA, manual reply, and site redirect to POST route.
