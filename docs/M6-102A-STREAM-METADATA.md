# RexMee M6-102A — media track metadata inspection

Status: development delivery for owner acceptance, not yet device-accepted.
Target: RexMee 0.7.31, versionCode 168; original signing certificate and package remain fixed.

## Implemented behavior

1. In **扩展插件**, install the signed **Stream Intelligence** `.rxp` from
   the **same Release** as the APK, explicitly approve its publisher fingerprint,
   and enable it.
2. Tap **识别真实媒体参数** and manually choose a video via Android Documents.
   Files are not searched or scanned automatically. No persistent URI permission
   is acquired; the selected file is used for that one inspection only.
3. Android's `MediaExtractor` reads supported container track metadata:
   raw audio/video/subtitle MIME, coded width/height, declared frame rate,
   audio channels/sample rate, track language, bitrate when provided.
4. The **signed plugin's** `streamMappings` translate track MIME into user
   labels and the existing signed filename rules infer filename claims. The
   comparison states match, conflict, no claim, no track evidence or unknown
   mapping; raw MIME and all reported tracks remain visible.
5. On confidently recognized conflicts, a **read-only** proposed filename
   changes only matching tokens, preserving unknown suffixes. The host never
   renames, moves, overwrites, uploads or deletes files.
6. Disabling/upgrading/rolling back the plugin invalidates in-flight results;
   the output is shown only if the same active package hash remains enabled.

## Important boundary

- These are **container-reported track headers**, not a complete independent
  frame-level codec verification. Some codecs, language tags, color, Dolby
  Vision/HDR and subtitles may be absent or unsupported by Android's extractor.
  Unavailable data is **unknown**, never invented.
- A plugin does not receive file bytes, a URI, file descriptor, cookies,
  accounts, passwords, cloud permissions or network access. Host receives an
  explicit SAF URI and passes only the bounded track summary and filename.
- Some Android document providers can back a selected file with remote
  storage; selecting such a file is an **explicit user action**, not automatic
  RexMee cloud account access.
- Only the **first video/audio** track is used for filename comparison, but
  all reported tracks are displayed. A second audio language or video track
  is not silently treated as the file's primary track.
- Codec labels come from **signed plugin mappings**; always display raw MIME
  evidence so inaccurate mappings cannot be mistaken for independent proof.
- The sample plugin's P-256 publisher key is generated per release. It is for
  manual demonstration, not stable third-party plugin distribution.
- Existing source search, site login, Quark behavior, cloud writes, media
  organization, signing identity and earlier plugin installs remain unchanged.
- M6-102B, if authorized, can address external metadata and cross-plugin
  coordination. It does not change cloud writes by default.

## Minimum test

With a local video whose filename claims `2160p H265` but actual track
reports `1920×1080 video/avc`, Stream Intelligence should report conflicting
resolution and video codec, show the actual MIME and give a **read-only**
`1080p H.264` suggestion without touching the file. An unknown MIME must be
reported as unmapped, not as a mismatch. All regression tests, APK signing,
SHA-256 and release publishing must pass before user phone acceptance.
