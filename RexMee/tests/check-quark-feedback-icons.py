#!/usr/bin/env python3
"""RexMee transfer outcome icon overlay, three-state mapping, non-modal timing."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
overlay=(root/'app/src/main/java/com/rexmee/app/ui/TransferResultOverlay.kt').read_text()
direct=(root/'app/src/main/java/com/rexmee/app/ui/QuarkDirectTransfer.kt').read_text()
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
for name in ("check_circle", "highlight_off", "error_outline"):
    file=root/'app/src/main/res/drawable'/('ms_'+name+'.xml')
    assert ET.parse(file).getroot().tag == "vector"
    assert 'Official Google Material Icons Outlined' in file.read_text()
    assert 'R.drawable.ms_'+name in overlay
assert 'TransferFeedbackState.SUCCESS' in overlay
assert 'TransferFeedbackState.FAILURE' in overlay
assert 'TransferFeedbackState.UNCERTAIN' in overlay
assert 'duration = 1200L' in overlay and 'duration = 1900L' in overlay
assert 'root.addView(card, FrameLayout.LayoutParams(' in overlay
assert 'Handler(Looper.getMainLooper()).postDelayed(' in overlay
assert 'card.animate().alpha(0f)' in overlay
assert 'Toast.makeText' not in overlay and 'AlertDialog' not in overlay
assert 'Toast.makeText' not in direct and 'AlertDialog' not in direct
assert 'saveAttempted = true' in direct
assert 'feedback = if (verified) TransferFeedbackState.SUCCESS' in direct
assert 'TransferResultOverlay.show(activity, colors, feedback, outcome)' in direct
assert 'QuarkDirectTransfer(this, palette, provider).start(raw)' in main
assert 'spinner.visibility = View.VISIBLE' in main
assert 'spinner.visibility = View.GONE' in main
assert 'python3 tests/check-quark-feedback-icons.py' in workflow
print("PASS: icon result feedback with safe success/failure/uncertain states")
