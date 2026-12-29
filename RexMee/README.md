# RexMee Android

## 当前架构与业务契约

整理、独立刮削、上架和下架共用作品队列。单项按一部执行，批量一次确认全部计划，依次完成每部的操作和核验。修改入口、插件调用或进度时，请一并核对以下现行规范。

- [职责与授权](../docs/architecture/REXMEE_ARCHITECTURE_SPEC.md)
- [作品计划与整夹归属](../docs/MEDIA-ORGANIZER-DESIGN.md)
- [全局进度与结果](../docs/UI-DESIGN-SPEC.md)

以下保留早期阶段记录。当前版本以 app/build.gradle.kts 为准。

# RexMee — M2 website shell + AI-01 DeepSeek client

- App label: RexMee; application ID `com.rexmee.app`; Release signing identity retained.
- Version `0.3.0-ai01` / versionCode `6`. Approved predecessor: `0.2.3-m2`.
- Four M2 screens unchanged: source-site and cloud-drive WebView bookmarks, site-search entry, and media naming preview.
- Fifth screen: **AI**, using a user-supplied DeepSeek API key encrypted through Android Keystore, with native streaming chat, cancellation and connection test.
- DeepSeek API call is a direct official HTTPS Chat Completions call; no VPS needed, no API key bundled or stored in source.
- Chat history lives in memory until app process termination; no real source search, drive transfer or STRM/NFO integration is claimed.
- Official base URL is fixed in AI-01. Other model providers require protocol/auth adapter review later.
- GitHub Actions builds Release-only, with the same fixed signing key and pinned fingerprint verification. No debug variant.
- See `AI-01-IMPLEMENTATION.md` for acceptance checklist and limitations.


## AI-02 (0.3.1-ai02)

Multiple editable, independent BYOK API profiles; OpenAI-compatible Chat Completions and Anthropic Messages protocols; encrypted per-profile credentials and migrated DeepSeek AI-01 key. See `AI-02-IMPLEMENTATION.md` for scope, limitations and acceptance plan. No site search or drive transfer AI tools yet.

## AI-02 syntax hotfix (0.3.2-ai02, versionCode 8)
- Correct Kotlin single-line string literal in AI profile summary; replace embedded source newlines with escaped `\n`.
- No behavioral, package, signing, or launcher icon changes. GitHub Release build and Android install not yet verified.


M3-02 adds user-selected Hmxz quick replies in search result cards; the site itself owns CAPTCHA and final reply submission. See M3-02-HMXZ-LINKS.md.
