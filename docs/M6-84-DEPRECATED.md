# M6-84 deprecated

M6-84 / 0.7.10 (versionCode 147) is deprecated due to a user-reported regression: the new companion-file check skipped movies before the existing TMDB matching flow.

The current source is restored from M6-82 (commit 65f0062557a803de5f0e83e51f1dd4fdadc45257), with the earlier companion-based pre-match and Move/Rename vetoes also removed, because those were not part of the requested workflow. TMDB search, candidate selection, reviewed naming, verified cloud operations and no-overwrite protections remain intact.

VersionCode 148 enables an in-place update from 147. The package name and permanent release signature stay unchanged. Existing companion-file handling is an informational inventory; comprehensive sidecar moves and metadata generation are NOT claimed to be implemented.

Git history is retained for audit. This code rollback does not modify cloud files.
