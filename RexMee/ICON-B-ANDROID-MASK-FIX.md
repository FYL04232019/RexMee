# RexMee 0.2.3-m2 - Android adaptive icon safe-zone correction

## Root cause
The previous 108dp source image was stretched edge-to-edge. Android masks a centered ~72dp
viewport, so the R/play glyph became oversized and the square logo edges disappeared.
Earlier preview incorrectly clipped the whole 108dp image instead of the actual 72dp viewport.

## Correction
- Derived directly from the existing RexMee B artwork, no alternate hand-drawn R/play paths.
- Reduced the complete artwork to a central 242px zone of a 432px 108dp canvas.
- Extended its existing purple/blue gradient smoothly into the outer bleed zone.
- Both Android adaptive icons reference the same corrected bitmap foreground.
- Verified in software by cropping the central 288px (72dp) area and applying circular and
  rounded-square launcher masks; the icons in the screenshot were cut off by this area.
- Kept original artwork file unchanged; kept com.rexmee.app and app display name RexMee.
- Version code 5 and name 0.2.3-m2. Same signing config and workflow.

## Verification limitations
ZIP, resource references, PNG/WebP decode and source identity checks pass. Actual launcher
behavior must still be verified by installing the APK on a device. No APK built here.
