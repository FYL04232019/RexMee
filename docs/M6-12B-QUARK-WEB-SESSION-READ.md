# M6-12B — Quark PC web-session read-only verification

## Scope
- Version 0.6.16-m6-12b-web-read / versionCode 53; fixed package com.rexmee.app, permanent signing certificate, Release-only CI.
- User opens 网盘 → 夸克网盘 → 打开夸克电脑版 / 登录 and signs in on the real website.
- User taps **验证网页版文件读取（只读）**. Only then does RexMee read Android CookieManager cookies **for https://drive-pc.quark.cn/** on-device and send one read-only GET to **https://drive-pc.quark.cn/1/clouddrive/file/sort**.
- The request runs on a background thread using a Chromium desktop user-agent, explicit HTTPS host allowlist, GET-only, no redirects, bounded response bytes and timeouts.
- A valid business code 0 and JSON data.list are required for a read success. The first five filenames and current page count are shown *on the device* only, not stored or logged. Empty root list is a valid successful read if Quark provides a correct success response.
- Report missing domain Cookie, login expiry, rejection, network errors or unexpected response distinctly. No automatic retries, background polling or false success flags.
- The existing official OAuth authorization gate stays explicitly ADAPTER_UNAVAILABLE. Web cookie read success is **not** an official third-party API grant, **not** transfer authorization and **not** proof of refreshable session.
- Website UI remains desktop-only. Mobile Quark website URLs remain blocked in both foreground and background. Existing source read/reply/captcha/link extraction stays unchanged.
- No new permissions, dependencies or server. Never send cookies to third-party services, GitHub, analytics or a user-configured host.

## Known limitation
- This is an **unofficial/private** website API. Its contract or anti-automation policy may change without notice. CookieManager returns only cookies applicable to the exact API host. A website login does not guarantee that these cookies are available, even when the site itself works.
- In particular, previously blocked third-party cookies, session partitioning or Quark backend changes can make the probe fail. We intentionally do not transplant host-only cookies from pan.quark.cn to drive-pc.quark.cn.
- Source references (community maintained, not provider guarantees):
  - https://github.com/zhaocongqi/clouddrive-auto-save/blob/main/docs/quark_apis.md
  - https://github.com/zsshq/quark-auto-save

## Acceptance
- GitHub CI static regressions, Android Release compile/lint and original fixed-signature verification.
- On an actual signed-in Android device: verify (a) success with code 0 + data.list, (b) logged-out/missing-cookie behavior, (c) denied/expired session, (d) rotation/navigation and unrelated source plugins.
- CI cannot supply the user's login state; a successful CI build must **not** be described as a verified live Quark web session.
- No write, folder creation, share save, move, rename or upload in this version.
