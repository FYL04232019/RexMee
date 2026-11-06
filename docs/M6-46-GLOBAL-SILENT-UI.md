# M6-46 — Global UI explanation ban + responsive dialogs

Release version: `0.6.72-m6-46-global-silent-ui`, versionCode 109.

## Permanent UI rule

No explanatory prose in normal RexMee interfaces. All five tabs, subpages,
action menus and modal body copy default to no guidance paragraphs. Delete the
accompanying containers and whitespace rather than hiding visible text.

Retain *functional values* (movie/file titles, paths, IDs, counts, labels),
*state and failure outputs*, permissions/irreversible consequences when needed
for a meaningful confirmation, and legal third-party attribution. This is not
a license to suppress actual errors or bypass explicit confirmation.

## Native dialog system

- `RexMeeAlertBuilder` is the only builder for Android AlertDialogs.
- Every app-owned native centered alert has 24dp side margins, a 560dp max
  width, 75% max display height, and automatic scroll for custom views.
- The Android alert's own title and positive/negative buttons are fixed
  outside the scrolling custom content, including poster lists and input forms.
- Bottom action sheets remain separate; they use 24dp side margins with no
  redundant Cancel card.
- The official website login `Dialog` is a specialized WebView window and
  preserves its 90%-height touch/IME focus and HTTPS restrictions.

## Non-changes

Preserve all cloud write, auto-organize, per-file TMDB identity, captcha,
site authorization, plugin permissions, FID, and pending-read verification
flows. Keep the original package and permanent Release-only signer.

## Device acceptance

Check light/dark and phone rotation where applicable, the TMDB batch approval,
TMDB token/AI editor input and keyboard, plugin permissions, source/drive
dialogs, deletion safeguards, official web login and Cancel/Back behavior.
