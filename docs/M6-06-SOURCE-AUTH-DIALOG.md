# RexMee M6-06 0.6.9 - On-demand source authentication

- VersionCode 46, versionName 0.6.9-m6-06-source-auth-dialog.
- Source detail, plugin manager, saved website entry, and search show 登录 / 授权, opening a native Android AlertDialog containing a constrained website authentication step.
- Authentication is only requested by the user or an actual source search/thread operation that redirects to an explicit same-site login URL; no checks on entering tabs, opening details or starting the app.
- The site itself handles login forms, CSRF, CAPTCHA and any second factor inside the dialog; RexMee does not take passwords, read cookies, save credentials or claim success without evidence.
- Shared WebView cookie persistence is retained, HTTPS and same-origin checks are applied, and TLS errors are refused. External-origin SSO remains a known unsupported site-specific adaptation.
- The dialog's 完成并重试 button explicitly retries a previously interrupted search; that press is not a login-success assertion.
- Quark/drive API integrations are outside this change. No debug APK is generated.
- Pending acceptance: CI build+lint+fixed signing; actual HMXZ/FilmyHub site-specific login/captcha and retry need device tests.
