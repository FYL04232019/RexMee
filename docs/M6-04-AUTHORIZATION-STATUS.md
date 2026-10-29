# RexMee 0.6.7 — Authorization State (M6-04)

Source: M6-03 0.6.6. Build: `com.rexmee.app` versionCode 44.

- Source and drive card statuses: **验证中**, **已授权**, **登录 / 授权**, **授权失效**, or **验证授权** when ambiguous.
- Plugin enablement no longer masquerades as account authorization. Home badges are checked sequentially; details and plugin-management controls use the same state.
- A host-locked, 12-second offscreen WebView probes existing website-session DOM only. Visible sign-out controls suggest a valid website login; visible sign-in/form evidence suggests unauthorized. Other outcomes remain unknown.
- Saved cookies alone do not imply authorization. Never read or submit credentials, never display a fake login form. Cancellation happens on navigation and teardown.
- Website-session evidence does not grant Quark file API rights. Provider-specific login/CAPTCHA, file browsing and transfers are still unimplemented.
- Build and pinned-signature verification are performed by GitHub Actions. Real-device provider probes require manual testing.
