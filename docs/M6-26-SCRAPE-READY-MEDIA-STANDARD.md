# RexMee M6-26 — Media standard before cloud reorganization

Version 0.6.52 / versionCode 89. Existing RexMee Android package and fixed-signing certificate remain unchanged. This changes the ORGANIZATION CONTRACT; no files are changed automatically by the build.

## Fixed media destination (not inferred from the current Quark tree)

    Media/
      Movies/
        Avatar (2009) {tmdb-19995}/
          Avatar (2009) {tmdb-19995} - 2160p.BluRay.REMUX.mkv
          Avatar (2009) {tmdb-19995} - 2160p.BluRay.REMUX.zh.srt
          movie.nfo       (optional, NOT yet generated)
          poster.jpg      (optional, NOT yet generated)
      TV Shows/
        Breaking Bad (2008) {tmdb-1396}/
          tvshow.nfo      (optional, NOT yet generated)
          Season 01/
            Breaking Bad S01E01.mkv
            Breaking Bad S01E01.zh.srt

Existing alternative locations such as /Media/Videos/Movies are sources, not alternate target standards. Movies and TV series remain separate. Movie folders and filenames share exactly the same Title (Year) {tmdb-N} prefix, with an optional " - Version" suffix. This improves interoperability with Plex, Jellyfin and Emby. The actual series migration and TMDB series binding have NOT been implemented.

## Identity, provenance and versioning

1. A human explicitly selects a TMDB movie result. The authoritative movie identity is its TMDB ID, with confirmed display/original title and release year. In Quark, the resource identity is the unchanged FID and size, not the mutable path.
2. Library and Media both use the same pure naming generator. Before Media writes, the binding must still match the actual scanned FID, parent, path and byte size. A manually typed title/year alone is NOT write authorization. When a verified Library -> Media Move publishes that same FID, its confirmed TMDB identity transfers to Media. After a verified Media Move/Rename, the local binding is idempotently updated.
3. Prefer the TMDB original title for a physical folder (fallback to localized title). Unicode is supported; forbidden path punctuation is deterministically replaced, and no unknown technical suffix is silently dropped.
4. Preserve a bounded raw release/version suffix behind " - ". Multiple versions (1080p, 2160p, different encodes) of ONE movie have the same folder/prefix but distinct suffixes. Original filename remains in the naming proposal for review; actual stream metadata is NOT invented from filename tokens.
5. A genuine alternate cut is an Edition, not automatically another quality/version; detected Director's Cut, Final Cut and similar labels block automatic filename normalization pending an edition-aware design. Multipart discs, extras, trailers and samples also block a standalone video operation.

## Companion and metadata files

Subtitles should share the full video/version filename prefix with language/forced/default/SDH suffixes, e.g. "Avatar (2009) {tmdb-19995} - 2160p.zh.srt". Standalone audio, NFO, poster and other art must remain associated with their work, not be left behind because only a video was moved. MediaCompanionInspector reads a complete Media snapshot and reports likely related files before writes. If sidecars might be orphaned, this release BLOCKS isolated Move/Rename; the multi-file orchestrator has not yet been implemented. A trailer, BDMV/VIDEO_TS disc and split movie are not permitted as ordinary single-file movies.

Jellyfin understands movie.nfo, TV show tvshow.nfo, season.nfo and episode NFO names; in this version these are RECOMMENDED future outputs, not files actually written to Quark. Similarly automatic poster downloads and scraper metadata exports are not implemented. RexMee can still do server-side identification using TMDB ID in the names.

## Cloud operation boundaries

Only individually user-confirmed Create Folder, Move and Rename operations are available, each with a fresh complete scan before its sole POST, a durable pending record, conflict protection and independent GET verification. An unresolved POST may only be GET-reconciled; never retried blindly. Neither Media nor Library are permitted to silently duplicate physical cloud files. Media has no delete authority. Old folders are NOT automatically cleared.

PT torrent/seeding rules are outside scope. Technical release attributes are preserved solely to distinguish versions, provenance and possible later MediaInfo verification, not to implement a PT feature.

## Official naming references

- Plex movie folders and {tmdb-ID}: https://support.plex.tv/articles/naming-and-organizing-your-movie-media-files/
- Plex multi-version versus edition: https://support.plex.tv/articles/200381043-multi-version-movies/ and https://support.plex.tv/articles/multiple-editions/
- Jellyfin movies and provider IDs: https://jellyfin.org/docs/general/server/media/movies/ and https://jellyfin.org/docs/general/server/metadata/identifiers/
- Emby movie versions: https://emby.media/support/articles/Movie-Naming.html
- Jellyfin metadata/NFO: https://jellyfin.org/docs/general/server/metadata/nfo/
- Jellyfin series and seasons: https://jellyfin.org/docs/general/server/media/shows/

## Acceptance (before organizing irreplaceable cloud files)

1. Upgrade in-place; existing package name and signing cert must match.
2. Open Organize and scan the Media inventory. Select a disposable movie file, input a TMDB search query/year, search and explicitly confirm the right TMDB ID. Confirm the suggested folder and file share that ID and preserve the release suffix.
3. Without any binding the actual single-file write button must be disabled. Verify changed/uncertain source file identity and ambiguous multi-part/edition labels also refuse writing.
4. Test a film with external subtitles: related paths must appear and a single video Move/Rename must be blocked.
5. If a cloud write is tested later, use an expendable video only and re-scan between each user-approved step. On unknown outcome use read-only pending recovery, not repeated POST.
6. Confirm that already-confirmed Library TMDB identity carries to Media after verified publication; the user should not have to confirm the same film again.

This build does not access the user's Quark Drive on GitHub Actions. CI PASS means code/tests/signature checks succeeded, NOT that all on-device flows have passed.
