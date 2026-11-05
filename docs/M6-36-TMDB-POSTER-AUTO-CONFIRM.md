# RexMee M6-36 — TMDB poster confirmation for automatic organizing

Release candidate: `0.6.62-m6-36-poster-auto-confirm` / versionCode 99.
Fixed application ID and signing flow remain unchanged.

## Why

M6-35 automatically extracted an exact film match and showed only a text
list (file path, normalized title, year, TMDB ID) before the batch approval.
The manual one-movie flow showed a TMDB poster, localized and original titles,
year, and ID in the "自动识别候选 · 请人工确认" dialog. Users must see that visual
identity evidence before allowing automated cloud writes.

## Implementation

- Shared `MovieCandidatePosterRows` UI is now used by the existing manual
  TMDB candidate picker and the new automatic batch confirmation dialog.
- Auto preview displays one 62×92dp poster + title/original title/year/TMDB
  identity and original file path for every eligible candidate, followed by
  reasons for skipped resources and a write-verification warning.
- Existing human-confirmed FID bindings display the confirmed ID and fetch
  only the poster path using a read-only HTTPS TMDB ID lookup when the token
  is available; image metadata never changes the confirmed ID.
- The user approves the **entire visualized batch once** via "确认自动执行".
  There are no additional manual steps for creating folders, moving, or
  renaming files.
- The M6-34 strict TMDB matching rules and user-selected M6-35 scope are
  unchanged. If no image is available, show the placeholder with the full
  identity metadata. Image failures never trigger a cloud write.
- Original cloud writer, pending locks, FID/size GET verification, step caps,
  and stop-on-uncertain-result behavior are unchanged.

## Acceptance

On the Android device, pick one or several Media files and run
"自动整理所选". Confirm that the native poster dialog appears with correct
poster, movie title, original title, release year, TMDB ID and source path.
The single-item manual TMDB candidate dialog must still work. Also validate
existing confirmed bindings, missing poster/network failure, cancellation
(no write), and the one-time batch confirmation. A GitHub build alone
does not establish cloud-write or touch acceptance.
