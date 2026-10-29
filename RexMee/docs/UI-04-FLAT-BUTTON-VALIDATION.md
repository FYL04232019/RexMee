# UI-04 — Global flat-button source candidate

- **Candidate:** `0.4.4-ui04`, versionCode `17`; source: GitHub `main` archive blob `823b7010669b6a7c67c6793f0e4c0e293033431f` (`0.4.3-ui03`).
- **Cause (source-verified):** all three native `Button` constructors used Android Material themes with `stateListAnimator` still in place even though `elevation` was zero. `MainActivity.button()` also supplied an explicit 1dp outline. Panel and input strokes are separate styling, not the button shadow.
- **Fix:** app-owned actions use one `flatActionButton()` factory in `RexMeeUi.kt`: null animator and tint, zero elevation and translationZ, single borderless rounded background, bounded press ripple. `MainActivity`, `HubWidgets`, and `SearchWidgets` all delegate to it.
- **Browser toolbar:** five actions have equal widths, 2dp side gutters and no decorative border. Actions and WebView logic unchanged.
- **System dialogs:** `AlertDialog` action buttons remain platform-owned and are not transformed by the app factory.
- **Excluded:** account and AI secrets, cookies, network behavior, scraping/reply/CAPTCHA/share extraction, navigation icons, app identity, signing and GitHub Actions.
- **Static gates:** `tests/check-flat-button-source.py`, `tests/check-nav-icon-source.py` and `tests/run-core-smoke.sh`.
- **Not claimed:** Android Release build, on-device pixel or runtime test, signed APK, or user acceptance. These must be separately verified using the existing fixed-signing GitHub Actions release workflow.
