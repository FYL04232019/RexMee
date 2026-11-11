# M6-103A — TMDB capability host (first integration)

## Goal
Reuse the existing TMDB implementations from multiple RexMee entry points through one named, versioned capability routing boundary. Preserve the current user experience and authorization model.

## Implemented in this stage
- A trusted, built-in provider `builtin.tmdb` implements six capabilities: catalog discovery, movie search, movie detail, title translations, artwork candidates, and image fetch.
- Existing Discovery, Library, Media, Organize and Scrape callers route via `MetadataCapabilityHost`.
- All original TMDB REST endpoints, request parsing, token storage, filename/title reviews, artwork ranking, image use and cloud writes remain in their previous components.
- No remote video stream read or codec extraction changes.
- No imported extension receives the TMDB token. A second provider is never silently chosen by install order.

## Explicitly not implemented yet
This is NOT a distributable signed TMDB.rxp plug-in. Today's imported `.rxp` runtime still forbids network/credential permissions and has no general host-API call ABI. Neither installer, manifests nor permission parser were changed to pretend otherwise.

The next stage must define a reviewed host-mediated capability request/response protocol before an installable provider can invoke TMDB. Broker authorization must keep TMDB tokens private and maintain explicit opt-in for any cross-plugin call. Preserve publisher signature and upgrade/rollback rules.

## Acceptance
M6-103A source regression, JVM test, release Kotlin compile and lint, then unchanged pinned-signing main Release. A green CI is not a phone acceptance.
