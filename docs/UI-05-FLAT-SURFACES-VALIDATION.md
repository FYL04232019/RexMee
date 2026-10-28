# UI-05 — Flat cards and input surfaces

**Source candidate:** `0.4.5-ui05`, versionCode `18`; baseline: user-accepted UI-04 (`0.4.4-ui04`).

## Scope and change

- Remove 1dp strokes from all app-owned panel/card/bubble backgrounds (MainActivity, SearchWidgets, HubWidgets).
- Make `roundedFill` a borderless primitive so new app-owned surfaces cannot accidentally restore the double-outline treatment.
- Route all native `EditText` constructors through `flatTextInput` (shared `RexMeeUi.kt`), including dialog fields, captcha field, search and AI composer.
- Fields use a single rounded fill: subtle default, selected tint when focused. Preserve native text editing, password/URI input types and autofill restrictions.
- Preserve **intentional structural separators** (1dp navigation and section divider lines). Preserve UI-04 flat buttons, pressed ripple, user-defined five-entry navigation, all icons, network/protocol, and data behavior.
- No new API, resource link, transfer or sign-in capability is claimed.

## Validation

- `tests/check-flat-surface-source.py`: no roundedFill outline parameters, no direct EditText constructors outside shared factory, no `setStroke` or panel shadow, all previously established UI-04 button checks intact.
- `tests/check-flat-button-source.py`, `tests/check-nav-icon-source.py`, `tests/run-core-smoke.sh`.
- Android signed Release and on-device light/dark checks are separate gates; source checks alone are not device approval.
- **Signing:** original fixed signing key, certificate pin, application ID and GitHub Actions workflow untouched; debug remains disabled.
