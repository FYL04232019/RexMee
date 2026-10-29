# M5-05 follow-up — Quark share link and extraction code pairing

**Version:** `0.5.6-m5-05-passcode`, `versionCode=32` (supersedes source candidate 0.5.5).

## Problem reproduced from user screenshots

The original thread visibly shows a Quark share URL and a separate 4-character extraction code, but Quark Chrome page still requests the code after tapping the link. Previous RexMee plugin inspection returned URL and App-share text, not a separately labelled access code.

## Scope of change

- The existing read-only original-post script extracts explicit `提取码`/`访问码` labels with 4–8 alphanumeric characters from the first post's visible text. It returns a `passcode` only when **exactly one** Quark share URL and **exactly one unique** code are present. No extra thread requests, no reading other posts, no code guessing.
- Host validates the observed code, associates it only with one already-validated `https://pan.quark.cn/s/...` URL, preserves any existing `pwd` query and adds `?pwd=` (or `&pwd=` for other existing query parameters) when absent.
- Resource Detail displays an `访问链接（已附提取码）` tile and a separate `提取码：... · 点击复制` control. Tapping the link tile copies the password-bearing URL; tapping `打开分享链接` opens it and copies the standalone code to the clipboard as a fallback when the external browser ignores URL parameters.
- Existing App-share commands stay untouched. Multiple links or ambiguous passcodes remain unpaired. This is **not** online link-validity verification or cloud-file transfer.

## Tests

- All prior static source guards and plugin/import/lifecycle/UI regression checks: PASS.
- Full combined Kotlin core tests, including new `SharePasscodeSmoke`: PASS.
- Generated search/thread DOM fixtures (including visible code on separate line and two different code labels) and manual reply/CAPTCHA fixtures: PASS.
- Android Release, fixed-signed APK and live Quark Chrome auto-fill behavior: **not yet tested**. Chrome may ignore `?pwd=`; app provides a clipboard fallback.

App identity `com.rexmee.app`, signing workflow, plugin format/versions, user cookies, and existing search UI unchanged.
