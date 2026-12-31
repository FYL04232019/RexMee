#!/usr/bin/env python3
"""M6-13B UI r1: global native action rows enforce a gap without altering touch targets."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
spacing=(r/'app/src/main/java/com/rexmee/app/ui/RexMeeActionRow.kt').read_text()
hub=(r/'app/src/main/java/com/rexmee/app/ui/HubWidgets.kt').read_text()
search=(r/'app/src/main/java/com/rexmee/app/ui/SearchWidgets.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
auth=(r/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
drive=(r/'app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt').read_text()
transfer=(r/'app/src/main/java/com/rexmee/app/ui/QuarkTransferDialog.kt').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
assert 'class RexMeeActionRow(context: Context) : LinearLayout(context)' in spacing
assert 'context.rexDp(8f)' in spacing
assert 'override fun onViewAdded(child: View)' in spacing
assert 'if (index < 1 || !child.isClickable)' in spacing
assert 'if (!previous.isClickable)' in spacing
assert 'before.rightMargin + after.leftMargin' in spacing
assert 'after.leftMargin += minActionGap - currentGap' in spacing
assert 'if (currentGap < minActionGap)' in spacing
assert 'child.layoutParams = after' in spacing
assert 'fun row(): LinearLayout = RexMeeActionRow(context)' in hub
assert 'fun row(): LinearLayout = RexMeeActionRow(context)' in search
assert 'val tools = RexMeeActionRow(activity)' in auth
assert 'val footer = flowActions(colors, retry to ActionRole.PRIMARY)' in auth
assert 'row.addView(check, LinearLayout.LayoutParams(check.selectionSlotWidth(), check.selectionSlotHeight()))' in main
assert 'val reorder = column()' in main
# These are the screenshot-proven sites; each inherits the shared policy.
assert 'val header = RexMeeShadowHost(this, equalChromeHeight = true).apply' in main
assert 'toolbarActions = ChromeActionStrip(this).apply' in main
assert 'header.addView(toolbarActions' in main
# Quark's redundant in-page toolbar was retired; native file rows still use
# the shared RexMeeActionRow spacing policy.
assert 'val row = ui.row().apply {' in drive
assert 'val toolbar = ui.row()' not in drive
assert 'ui.action("‹ 上一级")' not in drive
assert 'ui.action("刷新")' not in drive
assert 'val row = ui.row()' in transfer
assert 'addView(details, LinearLayout.LayoutParams(0, -2, 1f))' in transfer
assert 'addView(check, LinearLayout.LayoutParams(check.selectionSlotWidth(), check.selectionSlotHeight()))' in transfer
assert 'python3 tests/check-global-action-spacing.py' in workflow
# No change to transfer interface, provider host, signing identity or APK type.
assert 'provider.save(ref, t, parent, entry, target.id, c, agent)' in transfer
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print("PASS shared minimum 8dp spacing for adjacent native action controls")
