# M5-02 Android Plugin Import Fix

**Version:** 0.5.2-m5-02-importfix (versionCode 28). **Hmxz plugin:** v1.1.1.

## Failure
On Android, importing the M5-02 schema-v2 `.rexplugin` failed with "Syntax error in regexp pattern near index 21". The bug is in the RexMee host, not in the plugin. `SiteReadRules.init` compiled a regular expression with a literal `{id}` token and did not escape both braces in a manner portable across Android ICU regex and desktop Java.

## Fix
Use a literal `threadPathTemplate.split("{id}")` and validate path prefix and extension separately, without compiling any regex containing braces. Original same-origin, exact URL and numeric thread ID checks remain intact. Repackage both embedded and independently installable Hmxz read rules as plugin v1.1.1.

## Verification
Local Kotlin core/plugin/read-rules tests PASS; Node-generated DOM extraction tests PASS; ten Python source and regression checks PASS, including a new Android regex portability guard; ZIP archive and plugin manifests integrity verified. These checks **do not** confirm phone import or Android Release build.

## Installation requirement
This is a **host APK defect**. Reimporting the plugin into v0.5.1-m5-02 cannot succeed. Build the new signed Release using the existing GitHub Actions workflow, install it as an in-place update with fixed signature, then import v1.1.1 Hmxz `.rexplugin` if using an override. The APK already contains an independent embedded Hmxz v1.1.1 rules package as fallback.

Package name `com.rexmee.app`, signing key, UI, search/detail interaction, manual reply/CAPTCHA behavior and build workflow unchanged.
