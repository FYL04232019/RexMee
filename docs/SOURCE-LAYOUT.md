# RexMee repository layout (source migration)

The Android Gradle project is tracked as ordinary files under `RexMee/`:
- `RexMee/app/src/main/java/`: Kotlin source, one Git-managed file per class
- `RexMee/app/src/main/res/`: Android resources, launch icon and styles
- `RexMee/app/src/main/assets/`: packed site and drive plugins (binary, byte-for-byte retained)
- `RexMee/app/build.gradle.kts`, `RexMee/settings.gradle.kts`: Android build identity and Gradle configuration
- `RexMee/tests/`, `RexMee/docs/`: bundled tests and original project notes

The legacy `RexMee-source.zip` is no longer the build input and is deleted from the current branch after an exact 137-file, CRC-checked migration. Historical releases and the original archive remain available via Git history (last archive-bearing commit `369c836a14107f9622d93a53b47f5c39355b5ab3`).

The GitHub Actions workflow runs directly in `PROJECT_DIR=RexMee`, preserves package `com.rexmee.app`, application name `RexMee`, fixed release signing identity, SHA-256 certificate pin, tests, lint and APK signing checks. Pushes to `main` still automatically build and publish the signed prerelease. A separate temporary migration-branch build validated the exact tracked source (run `40923430138`) before main advancement; its dev-latest publishing step was gated off.

Do not reintroduce archive extraction in CI. Edit individual files under `RexMee/` for future 0.6.9+ development; never store signing keys or developer debug signing in source.
