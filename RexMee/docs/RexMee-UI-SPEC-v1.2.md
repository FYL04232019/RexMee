> **历史记录（已归并，非现行规范）**：2026-12-22 起，[《RexMee UI 设计规范》](../../docs/UI-DESIGN-SPEC.md) 统一承接现行全局 UI 规则。本文完整保留早期设计及验收历史；不得据此恢复旧导航、默认配置、业务流程或 UI 样式。

# RexMee UI v1.2 — Global Design & Navigation Specification

**Status:** UI-01 implementation baseline (design-approved direction; subsequent phases remain pending implementation and device acceptance)  
**Date:** 2026-10-28  
**App identity:** RexMee · `com.rexmee.app` · permanent Release signing identity unchanged  
**Reference build:** `0.3.6-m3-04` (pre-UI source)  
**Scope:** UI system and interaction; no enlargement or misrepresentation of business capabilities.

## 1. Product principles

1. **Content before controls.** Search and resources first; no large debug paragraphs or decorative whitespace.
2. **Honest status.** Search results, extracted share URLs, extracted App share commands, verified access and completed transfers are distinct states. Display no claim of a transfer without confirmation from a real drive provider.
3. **No invented posters, metadata, connections or links.** Site data must be sourced and attributable. Missing posters use compact text/icon placeholders.
4. **Stable user-controlled navigation.** No automatic reorder by usage. Any hidden feature remains accessible from **All features**.
5. **Consistent light/dark interaction.** Both themes use identical hierarchy, touch sizes, focus and action placement; only color tokens differ.
6. **Preserve existing workflows.** Site WebView cookies, forum posts, human CAPTCHA, AI credentials and account records are not wiped or migrated as a side effect of UI changes.

## 2. UI tokens

| Token | Light | Dark | Purpose |
|---|---|---|---|
| Background | `#F6F7F9` | `#091323` | Window and scroll surface |
| Surface | `#FFFFFF` | `#111F31` | Cards, bottom navigation |
| Subtle | `#EFF4FA` | `#192B40` | Secondary buttons |
| Primary text | `#162234` | `#F4F8FF` | Titles and body |
| Secondary text | `#677586` | `#AABBcf` | Descriptions and metadata |
| Brand action | `#1669F2` | `#3E9CFF` | Selection and primary action |
| Border | `#E1E9F1` | `#2F4256` | Surfaces and separators |
| Selected nav surface | `#E4F0FF` | `#174271` | Active destination |

- **Spacing:** 4dp base; standard increments 8, 12, 16, 20 and 24dp.
- **Touch targets:** at least 48 x 48dp; bottom bar 70dp total including internal padding.
- **Corner radii:** controls 12dp; cards 14dp; sheet / large container 16dp.
- **Typography:** Android system sans; app title ~24sp bold; page heading 19sp; body 15sp; secondary 13sp; nav caption 11sp.
- **Icons:** one unified native vector stroke style at 24dp, consistent width and state tint. No emoji or decorative images masquerading as source data.
- **OS chrome:** system bars use selected theme; respect window insets and cutouts; do not overlay system gesture navigation.
- **Accessibility:** readable contrast, semantic labels, state not only by color, appropriate font scaling, touch target and focusable nav items.

## 3. Global navigation: configurable five destinations

### Defaults

| Order | Stable ID | Destination | Responsibility |
|---|---:|---|---|
| 1 | 2 | 搜索 (Search) | Search, result list and share extraction |
| 2 | 0 | 资源站 (Sites) | Source sites and login |
| 3 | 1 | 网盘 (Drives) | Drive connections and genuine capabilities |
| 4 | 3 | 整理 (Organize) | Naming preview, library tools and future STRM |
| 5 | 4 | AI | Model profiles and conversations |

**Startup default:** Search (ID 2). IDs are existing feature identifiers; never renumber or repurpose them during UI work.

### User controls

- Show/hide any destination while retaining **at least 3** of the 5 visible.
- Move visible destinations up/down; hidden destination configuration remains intact.
- Choose startup destination from currently visible destinations only.
- Reset to original five, original order, startup Search; preserve current visual theme when resetting navigation.
- Preview/edit operations happen as a draft. **Save** commits; Cancel discards changes.
- Hidden modules accessible through header **全部功能 (All features)** and Settings → All features.
- Configurations persist locally between restarts and updates using separate SharedPreferences; malformed or stale values recover to safe defaults.
- An inaccessible startup choice is automatically changed to the first visible destination.
- A destination opened through All features may be temporarily active without becoming pinned.
- Keep navigation stable. Do not reorder by recency or frequency.

## 4. Themes

Options: System (default), Light, Dark. Theme selection persists locally. System follows the actual Android day/night mode. Status bar, navigation bar, dialogs, main surfaces, cards, buttons and navigation have coherent light/dark variants. Switching theme may recreate the Activity, but must not delete site cookies, SQLite, AI profiles or signing identity. Do not switch during an active AI request without first stopping the request.

## 5. Screen layout specifications (full program roadmap)

### Search — UI-02

- Search field on top; site filters below; result count based on data.
- Results are source posts, not automatically transfer-ready drives.
- Compact no-poster card first-class. Display source, title, quality and extracted resource state.
- Primary action determined by state: Open/Inspect, Reply, Copy URL, Copy App command.
- Do not show full raw command in every result card by default; show brief summary and full-copy action.

### Resource details — UI-02

- Title and verified tags, provenance (source and original post URL), share type and status.
- For a valid URL: copy, open provider. For App command: copy **complete original command text**, open official App where supported; do not fabricate a URL.
- Separate labels: `未检查`, `需要回复`, `需要验证码`, `已提取链接`, `已提取口令`, `需验证`, `提取失败`, `已转存` (only with verified evidence).

### Sites — UI-03

- Domain, authentication state derived from site observations, connection actions, and per-site supported capabilities.
- WebView login is not evidence of native search capability; only expose tested operations.

### Drives — UI-03

- Provider entries and explicit states; keep unsupported providers visibly **未接入**, not **已连接**.
- Do not claim Quark native transfer. An extracted Quark App command may be copied/opened externally.

### Organize — UI-03

- Naming preview and supported library operations; STRM, NFO and transfer are not marked available until implemented and verified.

### AI — UI-03

- Multi-profile API selection, provider isolation, plaintext never in logs, stream output, error states and stop action.
- Model tools not allowed to invent provider capabilities or bypass user transfer confirmation.

### Quick reply / CAPTCHA / extraction — UI-04

- Show forum's actual reply choices, user manually selects and confirms.
- Display actual site CAPTCHA in accessible dialog; user enters it; never bypass or auto-solve.
- Submit once through site's legitimate form; on success re-fetch actual post with logged-in session.
- Extract both actual standard URLs and non-URL App share commands (e.g. Quark command) without inventing URL equivalents.
- If unsuccessful or still locked, show precise retry state rather than success.

## 6. Implementation plan and acceptance gates

| Phase | Implementation | Acceptance |
|---|---|---|
| **UI-01** | Tokens, lightweight native primitives, dynamic bottom nav, settings, theme preference and persistence | Pure navigation tests; signed Release build; launch/restart/upgrade and theme QA on device |
| UI-02 | Search, result cards, resource detail | Real site results and share extraction remain functional; no synthetic cover images |
| UI-03 | Sites, drives, organize, AI layouts | Account data and AI profile settings preserved |
| UI-04 | Reply/CAPTCHA/dialog/loading/error components | Human verification and post refresh preserved; no duplicate post |
| UI-05 | Contrast, responsive screens, full Regression | Light/dark UI, 3–5 tabs, configuration restoration, real workflows pass on phone |

**Hard guardrails:** No debug APK. Never change package name `com.rexmee.app`, app label `RexMee`, accepted launcher icon, fixed signing key, CI signing workflow, or account / AI data as part of UI refactor. No automatic transfer claims or invented external API rights.

## 7. UI-01 implementation notes

- `core/NavigationConfig.kt`: destination IDs, defaults and pure validation / order / visibility / startup policy.
- `storage/NavigationPreferences.kt`: dedicated local navigation and theme persistence.
- `ui/RexMeeUi.kt`: matching color tokens, rounded surface helper and consistent 24dp native icons.
- `ui/MainActivity.kt`: bottom navigation, settings menu, All features route, draft/save editor, theme choice, shared colors/buttons/cards.
- Android light and dark Activity themes configured for native dialog consistency.
- Existing WebView post, share link extraction and AI message handlers are not replaced in UI-01.

## 8. What is **not** accepted by UI-01 tests alone

A Kotlin smoke test or ZIP integrity check is not an Android Release build. A successful CI build is not automatically a successful device UX test. UI-01 must remain **implementation candidate** until GitHub Actions Release and real-device light/dark, navigation, login and AI smoke verification pass.

## 9. UI-02 acceptance and UI-03 implementation (2026-10-28)

**UI-02 accepted:** GitHub Actions signed Release build `40623974011` succeeded for `0.4.2-ui02` (commit `ab55df73b41413ab540f8baffdfa4b1183f54dae`), and the user confirmed successful on-device UI-02 testing. Search and Resource Details are an accepted baseline for UI-03.

**UI-03 candidate:** theme-consistent Sources, Drives, Organize and AI screens. See `UI-03-IMPLEMENTATION-VALIDATION.md`. Neither UI-03 Release nor device acceptance has been established. No drive transfer or STRM capability is implied.
