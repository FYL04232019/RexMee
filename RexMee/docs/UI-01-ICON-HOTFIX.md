# RexMee UI-01 Icon Hotfix — 0.4.1-ui01-iconfix

## Problem observed on real device
The five bottom navigation icons rendered as dense, nearly solid shapes, rather than the 24dp light outline icons approved in UI v1.2.

## Root cause
`RexMeeTabIcon` scaled the Canvas by Android density **and** initialized `Paint.strokeWidth` with an already density-scaled value. At 3× density, the 2dp intended stroke grew to roughly 6dp on screen. The original icon geometry (2×2 blocks, star badge) also lacked a coherent semantic style.

## Fix
- Normalized 24×24 unit coordinates, single density scale and uniform 1.8dp round-cap/round-join stroke.
- Five distinct outline icons: search / globe / cloud / folder / sparkles.
- Restrained selected-state 52×32dp icon pill, rather than whole-tab filled background.
- Retained full-height tab tap target, labels, semantic descriptions, dynamic ordering and saved preferences.
- No third-party icon dependency; no bitmap resources; consistent in light and dark mode.

## Preserved
App identity `RexMee`, package `com.rexmee.app`, existing signing identity, CI workflow, launcher artwork, API profiles, forum parsing, navigation settings and local data.

## Verification
- Static guard confirms Paint strokeWidth is expressed in 24-unit coordinates, not scaled twice.
- Navigation policy and existing smoke tests must pass.
- Android GitHub Actions release build and visual device QA still required to accept the fix.
