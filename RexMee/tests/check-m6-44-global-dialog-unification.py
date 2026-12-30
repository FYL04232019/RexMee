#!/usr/bin/env python3
"""M6-44: global styled dialogs + bottom option sheets without writer changes."""
from pathlib import Path
from retired_source import historical
import xml.etree.ElementTree as ET
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
res=r/"app/src/main/res"
helper=(ui/"RexMeeDialogs.kt").read_text()
styles=(res/"values/styles.xml").read_text()
theme=ET.fromstring(styles)
names={x.attrib["name"]:x for x in theme.findall("style")}
for n in ("RexMeeThemeLight","RexMeeThemeDark","RexMeeAlertLight","RexMeeAlertDark",
          "RexMeeDialogLight","RexMeeDialogDark"):
    assert n in names,n
for theme_name,expected in [
    ("RexMeeThemeLight","@style/RexMeeAlertLight"),
    ("RexMeeThemeDark","@style/RexMeeAlertDark"),
]:
    attrs={x.attrib["name"]:x.text for x in names[theme_name].findall("item")}
    assert attrs["android:alertDialogTheme"]==expected
    assert "android:dialogTheme" in attrs
for n,color in (("light","#FFFFFF"),("dark","#111F31")):
    d=ET.fromstring((res/f"drawable/rexmee_dialog_{n}.xml").read_text())
    assert "20dp" in ET.tostring(d, encoding="unicode")
    assert color in ET.tostring(d, encoding="unicode")
for n in ("RexMeeAlertLight","RexMeeAlertDark","RexMeeDialogLight","RexMeeDialogDark"):
    assert "@drawable/rexmee_dialog_" in styles

for literal in [
    "internal object RexMeeDialogs",
    "fun options(activity: Activity, title: String, choices: Array<String>,",
    "onSelected: (Int) -> Unit",
    "showBottomMenu(activity, dialog, colors, title, rows)",
    "showBottomMenu(activity, dialog, colors, title = null, rows = rows)",
    "cornerRadii = floatArrayOf(topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f)",
    "gravity = Gravity.CENTER_HORIZONTAL",
    "WindowInsets.Type.navigationBars()",
    "scroll.canScrollVertically(-1)",
    "if (distance >= dismissDistance) dismiss()",
    "Dialog(activity, com.rexmee.app.R.style.RexMeeBottomMenuWindow)",
    'setOnClickListener { dialog.cancel() }',
    'setFitInsetsTypes(0)',
    'R.anim.rexmee_bottom_menu_enter', 'R.anim.rexmee_bottom_menu_exit',
    "dialog.dismiss()",
    "onSelected(i)",
    "addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))",
    "setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)",
    "addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or",
    "row.addSelectionIndicator(colors, selectedIndex == i)",
    "row.addSelectionIndicator(colors, choice.key == selectedKey)",
    "selectedIndex != null",
]:
    assert literal in helper,literal

menu_window = {row.attrib["name"]: row.text for row in names["RexMeeBottomMenuWindow"].findall("item")}
assert menu_window["android:windowIsFloating"] == "false"
assert menu_window["android:windowBackground"] == "@android:color/transparent"
assert "contentBottom + if (keyboard) 0 else bars.bottom" in helper

alerts = helper.split("fun installAlertSheet(", 1)[1].split("data class Action", 1)[0]
assert alerts.index("configureBottomWindow(window)") < alerts.index("addOnPreDrawListener")
assert "removeOnPreDrawListener(this)" in alerts
assert "host.removeView(panel)" in alerts
assert "sheet.addView(panel, LinearLayout.LayoutParams(-1, -2))" in alerts
assert "host.addView(bottomOverlay(activity, dialog, sheet)" in alerts
assert "WindowInsets.Type.ime()" in helper
for name in ("RexMeeAlertLight", "RexMeeAlertDark"):
    attrs = {node.attrib["name"]: node.text for node in names[name].findall("item")}
    assert attrs["android:windowIsFloating"] == "false"

files=[p for p in ui.glob("*.kt") if p.name!="RexMeeDialogs.kt"]
for p in files:
    text=p.read_text()
    assert ".setItems(" not in text,p.name
    assert ".setSingleChoiceItems(" not in text,p.name
    assert "PopupWindow(" not in text,p.name
    assert "PopupMenu(" not in text,p.name

counts={
    "MainActivity.kt":12,
    "OrganizeWorkbenchPanel.kt":1,
    "LibraryMediaScanPanel.kt":1,

    "LibraryMovieMatchPanel.kt":1,
    "LibraryPublishPanel.kt":1,
}
assert "RexMeeDialogs.showBottomReview(" in (ui/"LibraryCarePanel.kt").read_text()
for name,count in counts.items():
    source = historical("ui/"+name) if name in ("LibraryPublishPanel.kt","LibraryMovieMatchPanel.kt") else (ui/name).read_text()
    assert source.count("RexMeeDialogs.options(") + source.count("RexMeeDialogs.actions(") >= count, name

main=(ui/"MainActivity.kt").read_text()
assert 'selectedIndex = current' in main
assert 'return@options' in main
assert 'sitePluginRuntime.isCurrent(replyTicket)' in main
assert 'openBrowser(item.hit.originalUrl, siteThread = true, quickReplyChoice = selected + 1)' in main
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
for item in ["RexMeeDialogs.actions(activity, \"更多操作\", actions, values)","fun selectedActions(): List<SelectionAction>",
             'option("批量整理") { previewAutoMovies() }',
             "dialog.setButton(AlertDialog.BUTTON_POSITIVE"]:
    assert item in wb,item
auth=(ui/"SourceAuthDialog.kt").read_text()
assert 'RexMeeDialogs.bottomDialog(activity)' in auth
assert 'RexMeeDialogs.showBottomForm(activity, dialog, content)' in auth
assert 'site.setDownloadListener' in auth
assert 'CookieManager.getInstance().setAcceptThirdPartyCookies(site, false)' in auth
retry_footer = auth.split('if (onContinue != null) {', 1)[1].split('fun updateControls()', 1)[0]
assert 'flatActionButton(activity, "完成并重试"' in retry_footer
assert 'onContinue()' in retry_footer
assert 'content.addView(footer' in retry_footer
assert auth.count('flatActionButton(') == 1
assert auth.index('tools.addView(address') < auth.index('tools.addView(button')
assert 'CookieManager.getInstance().flush()' in auth.split('dialog.setOnDismissListener {', 1)[1]
assert 'SOFT_INPUT_ADJUST_RESIZE' in auth
assert 'handler.cancel()' in auth
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-44-global-dialog-unification.py" in workflow
print("PASS M6-44: menus, native alerts and WebView login share a full-window bottom sheet")
