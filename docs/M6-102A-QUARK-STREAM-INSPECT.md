# M6-102A — User-selected Quark cloud media track inspection

## Scope

- Keep local Android document selection unchanged.
- In Quark native browser, tap a video file and choose **识别真实媒体参数**.
- Select a currently enabled signed `media.stream.inspect@1` plugin if more
  than one is installed. Stream Intelligence provides that capability.
- RexMee HOST requests a temporary download URL for the selected Quark FID via
  the existing desktop website login session. Host makes a one-byte HTTP Range
  probe and only proceeds when the remote server confirms partial content.
- Android MediaExtractor attempts to read track headers directly from the
  seekable HTTPS media URL. No video is saved as a file, and no cloud transfer,
  rename, move, overwrite or upload action is called.
- Only a bounded `MediaStreamFacts` summary and selected filename are passed
  to the currently enabled, signature-verified plugin rules. The plugin never
  receives cookies, private HTTP headers, signed download URLs, FIDs or media
  bytes. Existing source and cloud operations remain unchanged.

## Accuracy and known limitations

- This is track-container inspection, **not frame-by-frame verification**.
- The signed private PC website API is not the supported public Quark open API;
  behavior may change. The link might be unavailable for some file sizes,
  content types, account states, tiers, or provider policies. No workaround for
  provider restrictions is attempted.
- Reject untrusted/non-Quark URLs, HTTP redirects, and responses that ignore
  the one-byte Range probe (HTTP 200 instead of 206). This is a technical
  prerequisite for seekable on-demand parsing, not an added cloud business gate.
- A Range probe does not guarantee the extractor's exact total byte usage; it
  may read multiple segments. It never writes a complete file to local storage.
- Never send the Quark website Cookie to a CDN download URL or extension. Only
  the authenticated initial API request uses it.
- After successful URL resolution Android may still reject an unsupported
  container, expired token, redirect, authentication challenge, or network
  failure. Report failure rather than inventing real codec evidence.
- No interactive Quark account is available in automated CI; remote-URL
  validity and actual provider Range behavior require owner device validation.
  CI verifies URL constraints, response bounds, source integration, plugin
  signature boundary, compilation, and legacy business regressions.

## Owner phone check

1. Install original-signature RexMee 0.7.32.
2. Install/enable `plugins/samples/StreamIntelligence.rxp` if not already enabled.
3. Visit the native Quark browser, open a video file, and tap
   **识别真实媒体参数** (without saving the file locally).
4. Verify real MIME, dimensions and audio tracks if Quark makes a range-capable
   stream available, and distinguish them from filename claims.
5. Cancel, retry with another video, and confirm no cloud files are changed.

No new cloud write authorization or media organization condition is added.
