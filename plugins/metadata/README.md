# TMDB extension

- **TMDB.rxp**: signed TMDB metadata extension, version 1.2.0.
- **ID:** `org.rexmee.tmdb`. **Publisher SPKI SHA-256:** `7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61`.
- RexMee 0.7.58 recognizes this exact package as the recovery target for the historical publisher of TMDB 1.0.0 and 1.1.0. In the plugin manager, check for updates and confirm the publisher migration. The existing enabled state, metadata settings, and rollback package are preserved.
- This is a data-only, host-delegated plugin. It uses the existing TMDB implementation and requests no network, media-byte, or cloud-write permissions in the package.

# Media Intelligence

- **MediaIntelligence.rxp** v1.5.0 supplies filename analysis, search titles, naming suggestions and confirmed movie naming, using recognized technical parameters, editions, and part markers for the formal filename. It uses the same official publisher as TMDB. RexMee verifies the exact approved update package before asking to migrate the previous publisher. The preceding signed package remains available to the installer for rollback.
