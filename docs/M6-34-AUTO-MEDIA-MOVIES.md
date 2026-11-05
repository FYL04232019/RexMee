# RexMee M6-34 — Media movie automatic organization

Version: `0.6.60-m6-34-auto-media-movies`, versionCode 97.
Existing package `com.rexmee.app` and pinned signed Release only.

## Entry and consent

Organize > Media > upper-right ellipsis > 自动整理电影（先预览）.
Requires one complete Media scan. Preview is read-only and examines up to 24
videos. A full list of eligible source paths, normalized target titles, years
and TMDB IDs is shown before a **single explicit batch authorization**.

## Safe automatic execution

1. Reuse a previously human-confirmed exact-FID TMDB binding.
2. For otherwise unbound files, infer filename/year and GET TMDB queries.
   Accept only one unique candidate with an **exact normalized** title
   and identical release year. Ambiguous/no-year/no-token items are skipped.
   The user's explicit approval of the full preview authorizes saving these
   exact bindings; no identity is silently selected on fuzzy similarity.
3. Skip episodes, multi-part releases, test directories, companion sidecars
   and unsafe naming candidates. No TV Shows automation this version.
4. For each approved file, re-scan Media and require matching FID and size.
   Before saving a binding require exact identity with preview file state.
5. Use QuarkMediaMaintainer.prepare to calculate a single step:
   create /Media/Movies, create canonical movie directory, move the same file,
   rename it, or no-op if already canonical. Up to four writes per file.
6. Call only the existing QuarkMediaMaintainer.executeMovie API; it
   independently re-reads Media, applies pending locks, writes once, and
   GET-verifies before the batch orchestrator advances to another step.
7. Any unresolved POST, missing source, stale snapshot, ambiguous identity,
   unexpected result or user stop request halts the batch without retrying.
   Resume is a new explicit batch; pending operations require GET recovery.
8. The in-app workflow displays progress and a stop control; stopping waits
   for the current write+verification and prevents the next write.

## Deliberate exclusions

No general background daemon, no server dependency, no automatic publish from
Library, no episodic TV migration, no group move of subtitles/artwork/audio,
no duplicate overwrite, and no deletion. These require separate fully verified
workflows. Does not re-label a source preview or cached result as write consent.

## Android acceptance

Check signed install over previous version, menu discovery and preview, strict
TMDB matching, ambiguous skips, test-directory exclusions, cancellation,
and pending-op interruption. Confirm each actual cloud FID after write and
that the prior single-item manual organization still works.
