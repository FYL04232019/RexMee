# M6-13A APK icon correction

- Version: 0.6.21-m6-13a-apk-document; versionCode 58; fixed package and certificate remain unchanged.
- Quark file browser classifies APK/AAB/APKS/XAPK as official Google Material Symbols Outlined `apk_document` (file type), NOT `apk_install` (install action).
- Source: https://github.com/google/material-design-icons/blob/master/symbols/web/apk_document/materialsymbolsoutlined/apk_document_24px.svg
- Original upstream SVG path geometry preserved, packaged in a 24dp Android VectorDrawable. No recreation, overlay, font glyph, or third-party icon.
- Existing standard Material Symbols mappings for other file types, folder, navigation, desktop-only Quark login, read-only file access, and fixed signing are unchanged.
- Actual Android visual appearance remains subject to on-device verification.
