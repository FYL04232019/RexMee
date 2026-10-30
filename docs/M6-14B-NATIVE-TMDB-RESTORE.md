# M6-14B — Restore native TMDB Discover

Release: 0.6.27-m6-14b-native-tmdb, versionCode 64.
Package/signing: fixed com.rexmee.app / original pinned Release certificate. No debug builds.

## Scope

User chose to return from the Douban official website to native TMDB discovery.

- Restore the last built-and-published native TMDB implementations from commit 5de5d07343272fc2cbd4fac8de013bbb65f406b7.
- Discover becomes the original fully native poster grid, with trending, popular films, series and top-rated categories, Chinese labels, film detail, and title-driven jump to the existing resource search.
- Restore API v3 metadata client and encrypted TMDB API Read Access Token settings. No built-in/shared public credentials and no VPS.
- Remove the Douban WebView, its external browser fallback and the now obsolete one-time TMDB credential deletion migration.
- Retain navigation destination SEARCH=2 with visible title "发现", custom tab order, original Material Symbols icon.
- No changes to source search / captcha / reply / original thread checking / link extraction / Quark transfer / file browser.
- Keep accurate TMDB attribution and never label scores as Douban scores.

## Upgrade caution

M6-14A deleted the prior TMDB preference on first launch. Users who launched that version may need to re-enter their own Read Access Token. This migration is not reversible by simply restoring the old code. Do not recover or print prior credentials from history.

## Validation and limits

CI source checks, Android unit tests / lint / release build, pinned signing identity, and same-package upgrade.
Real-world token validity, network load, poster loading and touch behaviors require device verification. No fake film records if TMDB refuses a request.

Source baseline: commit 5de5d07343272fc2cbd4fac8de013bbb65f406b7.
