# M6-25 · RexMee 0.6.51 — Actual Media organization to industry conventions

Canonical destination tree:

    /Media/
      Movies/
        Movie Name (2009)/
          Movie Name (2009).mkv
          Movie Name (2009).en.srt
      TV Shows/
        Show Name (2020)/
          Season 01/
            Show Name S01E01.mkv

/MEDIA is the app's chosen root convention; the category separation, Title (Year), Season and Episode markers follow Plex/Jellyfin naming guidance. Existing /Media/Videos/Movies is a migration SOURCE, not another target standard.

Primary standards:
- https://support.plex.tv/articles/naming-and-organizing-your-movie-media-files/
- https://support.plex.tv/articles/200288586-installation/
- https://jellyfin.org/docs/general/server/media/movies/
- https://jellyfin.org/docs/general/server/media/shows/

## Implemented real steps

1. Scan Media, identify files in old folder trees.
2. Explicitly create standard /Media/Movies or /Media/TV Shows category roots, if missing.
3. Select one Media movie VIDEO file, then explicitly confirm its English movie title and release year.
4. Review the proposed FROM/TO and confirm only the next single step: category root creation, movie work folder creation, same-FID Move, or same-FID Rename. Re-scan between every confirmed write.
5. Every POST requires complete live Media GET, source and destination identity checks, conflict exclusion, persistent pending record BEFORE POST and global interlock. The post-operation GET re-scans Media and checks the correct unique folder or same file FID/size. Pending locks survive restart and can be GET-only reconciled.
6. When a RexMee-tracked published file moves/renames, update local published name/location after cloud verification, idempotently; retain original Library return metadata.

No copy, delete, overwrite, folder Move, unattended batch, or duplicate storage. External player caches may require refresh. Files with matching external subtitle or audio sidecars cannot be moved alone, to avoid orphaning them.

TV Shows standard root creation is implemented, but season-aware episode migration is a separate future task. Do not call this release complete automated library migration. First real-device acceptance must use an expendable movie file. CI signs code; it cannot access the logged-in Quark account or independently prove real cloud effects.

## On-device acceptance

Install signed v0.6.51 as an update and open Organize. Scan Media. Confirm that /Media/Movies and /Media/TV Shows are displayed as FIXED targets. Create any missing category root with the explicit button, then re-scan. Select a replaceable movie video, enter/confirm English title and year, inspect the FROM/TO, confirm the next one write, then re-scan. Repeat through movie-folder creation, Move and Rename. Verify the FID and byte length remain the same, that no duplicate was created, and a tracked published record still lists correct location/name. If a request is uncertain, use GET-only recovery and never click the POST a second time.
