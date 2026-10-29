# RexMee AI-01 — DeepSeek Direct API

Status: **source implementation completed; GitHub Release build and real-device acceptance pending**.

## Preserved M2 baseline
- App name `RexMee`; applicationId `com.rexmee.app`; existing `rexmee.db` schema unchanged.
- Fixed original Release signing certificate remains in the GitHub Actions workflow. No new signing key, no debug APK.
- M2 website bookmarks, browser sessions, search-site entry and naming preview left intact.
- Existing approved `0.2.3-m2` ZIP/commit are retained in GitHub history.

## New in `0.3.0-ai01` / versionCode 6
- Fifth `AI` tab, DeepSeek personal API key input, editable model name, protected key replacement/removal.
- Direct HTTPS `POST https://api.deepseek.com/chat/completions` with streaming SSE text and cancellation.
- Model default `deepseek-flash`; `deepseek-v4-pro` can be chosen in settings. Non-thinking chat mode to guarantee readable output within the token cap.
- CredentialVault (Android Keystore AES-GCM) encrypts the API key. Stored separately in private SharedPreferences; backup disabled by existing manifest.
- Test connection makes a **real billable API call**, reports only actual server success. Handles 400/401/402/403/422/429/5xx, timeout, TLS and incomplete streams without exposing API secrets.
- Session chat only; no chat persistence; no source-search or drive tools claimed or invoked.
- Only original official DeepSeek HTTPS endpoint is allowed in AI-01; third-party providers/Base URL are future work.

## Manual acceptance tests
1. Build via existing GitHub Actions `Build RexMee` manual workflow and confirm signed **Release** APK with pinned SHA-256 signing cert.
2. Upgrade in place from installed `0.2.3-m2`, verify bookmarks, logins, icon, app label, package, and signing identity unchanged.
3. On AI tab, enter **your own** DeepSeek API key in the app itself; never send it to collaborators or GitHub.
4. Save and restart App; ensure AI settings still show `Key saved`. Run real connection test.
5. Send a conversation with follow-up; confirm streaming and stop button. Verify model selection via valid names.
6. Reject invalid model and invalid key; verify 401, 402, 429, airplane-mode, TLS failures and premature stream closure produce non-success results.
7. Replace and remove API key. Ensure no secret in logs, UI echo, ZIP or GitHub commits.
8. Verify AI does **not** pretend to search resource sites or transfer Quark cloud files.

## Explicit limitations
- Build/test status not proven until GitHub Actions finishes; genuine API calls require the owner's key on a real device.
- Personal BYOK use; not a pre-shared developer API key for publicly distributed APKs.
- No cross-provider adapter or AI-to-business-tool routing yet.
