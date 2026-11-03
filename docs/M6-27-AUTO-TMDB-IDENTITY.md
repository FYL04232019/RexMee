# RexMee M6-27 — Automatic TMDB movie candidate discovery

Version v0.6.53; versionCode 90; stable package com.rexmee.app and original fixed-signing identity.

## Interaction

After the user scans Media and selects one video, RexMee parses the movie title and release year from the filename without asking the user to type. For bilingual filenames, it tries a short list of plausible localized and English aliases.

Example:
- Original video: 哪吒之魔童降世.Ne.Zha.2019.2160p.WEB-DL.H265.60FPS.DDP5.1-OurTV.mp4
- Search year: 2019.
- Search aliases: 哪吒之魔童降世, Ne Zha; a combined title is an additional fallback.
- Parent name Ne.Zha is a search hint only, NOT an instruction to retain the current directory tree.

If TMDB is configured, a bounded series of GET-only searches produces candidates. Duplicates are removed by TMDB ID and matching years are ranked first. The candidate list shows poster (when available), localized title, original title, year and TMDB ID. **The user must select a result AND confirm the ID**; no automatic binding.

Manual keyword/year editing is available by choice and opens automatically when filename extraction or the TMDB lookup fails. Changing the source file, rescanning or leaving the screen invalidates in-flight results.

## Unchanged cloud organization boundaries

- Fixed target remains /Media/Movies/Title (Year) {tmdb-ID}/.
- Actual Movie Move moves the ONE cloud video file, not the entire original directory.
- No Copy, no Delete, no automatic Create Folder/Move/Rename as part of the search.
- Each real cloud write retains fresh full scan, durable pending ticket, GET verification and separate explicit user confirmation.
- External subtitles, audio and NFO groups still block isolated single-file Move/Rename.
- No PT features, series Move, NFO/poster export or automatic batch organization.

## Acceptance on an Android device

1. Install v0.6.53 over v0.6.52.
2. In Organize, scan Media and select a Ne Zha (2019) video. Automatic search should start without entering keywords.
3. Inspect the poster/name/original title/year/TMDB ID result list. Cancel should not save a binding or modify cloud content.
4. Select the correct movie and press Confirm Binding. Only now should the standard directory/name proposal become available.
5. Select a file with no reliable year; the manual search fields should appear instead of guessed matching.
6. While search is in flight, switch files. The old results must not be able to bind to the new resource.
7. Do not perform a cloud file Move for this stage's initial acceptance.

GitHub Actions verifies Android Release and permanent signing; it does not authenticate against the user's Quark account or prove real-device results.
