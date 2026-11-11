# TMDB extension

- **TMDB.rxp**: signed TMDB metadata extension, version 1.1.0.
- **ID:** `org.rexmee.tmdb`; **publisher SPKI SHA-256:** `ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d`.
- RexMee 0.7.36 bundles signed **v1.0.0** and installs/enables it only on first launch. This file is a **same-publisher v1.1.0 upgrade** via 插件管理 → 导入 .rxp.
- Disable/uninstall stops all TMDB metadata capability calls. Re-enable resumes; rollback returns to 1.0.0. No loss of TMDB movie matches, cloud state or locally stored TMDB token.
- This is a data-only, host-delegated plugin: no arbitrary network, credentials, media bytes or cloud writes are granted to the .rxp. API execution is restricted to RexMee's existing TMDB implementation.
- Publisher signing *private key is intentionally absent from Git*; keep the encrypted key in a separate secure backup for future releases. Do not regenerate a different key under the same plugin ID.
