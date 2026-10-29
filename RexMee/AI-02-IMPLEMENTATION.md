# RexMee AI-02 — Multi-provider BYOK (0.3.2-ai02, versionCode 8)

## Status
Source hotfix addresses Kotlin syntax compile failure in v0.3.1-ai02 (`MainActivity.kt` AI profile summary). Release build and real-device API acceptance for v0.3.2-ai02 **not yet run**.

## AI-02 behavior
- Store up to 20 independent AI profiles: display name, protocol, editable HTTPS Base URL, model ID and separately encrypted API Key.
- OpenAI-compatible **Chat Completions** protocol (e.g., DeepSeek, OpenAI and compatible gateways) and native **Anthropic Messages** protocol. APIs outside these protocols are not claimed supported.
- Presets prefill editable settings; they do not restrict users to built-in providers. API model names are user-configured, not hardcoded to a changing provider catalog.
- Automatic append of `/chat/completions` or `/v1/messages` as appropriate; complete paths accepted. No URI userinfo, insecure HTTP, query strings, local IP endpoints or redirects. API Key and prompts go directly to the saved destination, not the developer.
- Non-streaming **real request** for Test Connection; text SSE streaming and cancellation for messages. Provider-appropriate headers and response parsing; explicit network / HTTP errors and incomplete stream status.
- Android Keystore AES-GCM for each secret (existing CredentialVault); private preferences with app backups disabled. No keys in ZIP, GitHub or APK.
- Migrates AI-01 model and encrypted key to a DeepSeek profile on first use; AI-01 preferences retained for rollback. A profile key is never copied into another profile.
- Switching/deleting a profile or editing configuration clears current chat context, preventing accidental cross-provider history transmission.
- Existing M2 bookmarks, browser logins, icon and original signing workflow remain unchanged. Application ID `com.rexmee.app`; name `RexMee`.

## Limitations
- OpenAI *Responses API*, Gemini native generateContent, and other proprietary protocols are **not** implemented. For those, a dedicated adapter is needed. A compatible relay can use OpenAI Chat Completions only if its endpoint actually supports that protocol.
- This is a personal BYOK direct-client solution. Avoid distributing a shared/developer API Key. Providers may have service-side restrictions on direct Android access.
- No tool invocation, search or drive-transfer capabilities have been implemented. AI chat does not pretend to perform resource transfer.
- M2 / AI-01 acceptance is unchanged; AI-02 still requires successful GitHub CI and real device tests.

## Release acceptance checklist
1. Trigger existing Build RexMee workflow on `main`. It must pass `testReleaseUnitTest`, `lintRelease`, `assembleRelease`, zipalign and fixed-key apksigner verification; release APK only.
2. In-place upgrade from 0.3.0-ai01; verify original certificate, package, icon, WebView sessions, existing sites and AI-01 encrypted key migration.
3. Save at least two profiles with different URLs, models and keys. Switch between them, close/reopen app, verify selection and metadata persist; keys are not displayed.
4. Test genuine DeepSeek API and, if available, a second compatible provider. Verify streaming, stop, follow-up and 401/402/404/429 handling.
5. If using Anthropic Messages, test a real Anthropic-compatible endpoint; validate non-streaming connection and streamed `content_block_delta` / `message_stop`.
6. Check bad addresses, HTTP, localhost, embedded credentials and server redirects are rejected. Ensure Keys are not sent to any redirect target.
7. Verify switching/editing/deleting provider never leaks old conversation to newly selected provider; deleting one key doesn't affect other profile keys.
