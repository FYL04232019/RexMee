# M6-13A — Standard file type icons

Version 0.6.19-m6-13a-standard-icons, versionCode 56. Package com.rexmee.app and fixed signing are unchanged.

- Preserves the user-accepted folder outline.
- Replaces custom generic file graphics with real upstream Lucide icon artwork, converted into local Android VectorDrawable resources (24dp, 2-unit stroke).
- Types: file-play (video MKV/MP4/etc.), file-image (JPG/PNG/etc.), file-archive (ZIP/RAR/etc.), package (APK/AAB), app-window (EXE/MSI), file-music (audio), file-spreadsheet, file-code, file-text, and file as fallback.
- Filename extension handling ignores case. Video transport stream extensions m2ts/mts and TypeScript ts are explicitly disambiguated.
- No new Gradle dependencies or networking. Native directory browsing, read-only semantics, session handling, and overflow login/verification remain unchanged.
- Lucide icon source: https://github.com/lucide-icons/lucide/tree/main/icons ; the upstream ISC/MIT license is bundled unchanged at RexMee/licenses/LUCIDE-LICENSE.txt.
- CI validates resource presence and packaging, static source constraints, Android Release build, lint and the original signing certificate. Real-device visual review remains a separate acceptance step.
