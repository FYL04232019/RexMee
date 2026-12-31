#!/usr/bin/env python3
"""M6-46 global UI: explanation-free pages, responsive modal geometry, safe controls."""
from pathlib import Path
import re
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
builder=(ui/"RexMeeAlertBuilder.kt").read_text()
dialog=(ui/"RexMeeDialogs.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
auth=(ui/"SourceAuthDialog.kt").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
# All app-owned centered alerts share one builder without overriding caller's
# OnShowListener (credential validation) or explicit confirmation callbacks.
assert "class RexMeeAlertBuilder" in builder
assert "override fun setView(view: View)" in builder
assert "view is ScrollView" in builder
assert "addView(view)" in builder
assert "override fun create(): AlertDialog" in builder
assert "RexMeeDialogs.installAlertSheet(host, dialog, actions)" in builder
assert "fun installAlertSheet(activity: Activity, dialog: android.app.AlertDialog, actions: AlertActions)" in dialog
assert "decor.viewTreeObserver.addOnPreDrawListener" in dialog
assert "decor.viewTreeObserver.removeOnPreDrawListener(this)" in dialog
assert "dialog.isShowing" in dialog
assert "addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))" in dialog
assert "setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)" in dialog
assert "contentBottom + if (keyboard) 0 else bars.bottom" in dialog
files=list(ui.glob("*.kt"))
assert len(files) >= 25
for p in files:
    if p.name == "RexMeeAlertBuilder.kt": continue
    content=p.read_text()
    assert "AlertDialog.Builder(" not in content,p.name
    assert "android.app.AlertDialog.Builder(" not in content,p.name
assert sum(p.read_text().count("RexMeeAlertBuilder(") for p in files
           if p.name != "RexMeeAlertBuilder.kt") >= 57
# UI copy is functional data, controls, outcomes, validation and errors only.
# No tutorial paragraphs or detached guidance cards may re-enter app pages.
ui_source="\n".join(p.read_text() for p in files)
for forbidden in (
    "点击右上角＋添加 HTTPS 来源或导入插件",
    "点击右上角＋添加网盘",
    "仅保留本机旧记录供手动清理",
    "本机读取夸克网盘文件。点击文件夹",
    "登录或验证网页会话：右上角",
    "通过官网网页登录或操作",
    "系统浏览器与 RexMee 的网页会话通常不共享",
    "支持同站点插件覆盖升级",
    "每次只转存一个明确选择的项目",
    "只读扫描真实英文目录",
    "单库扫描供浏览与 TMDB 识别",
    "从 Library 资源列表点选视频；上架前需点击",
    "从 Media 资源列表选择已由 RexMee 上架",
    "先审计 Media 现有目录，再制定整理计划",
    "必须先在夸克网盘手工建立以下两个目录",
    "正式目标：Movies/Title (Year)",
    "后续自动创建目录、移动和重命名",
    "请人工确认",
    "点击复制",
    "使用 ${profile.name} 帮你理解资源信息",
    "聊天会发送到所选服务商，切换 API",
    "多个服务商独立保存 Key",
):
    assert forbidden not in ui_source,forbidden
assert 'flowHeading(activity,summary)' in wb
assert 'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步")' in wb
assert "showScrapeReview(preview.copy(items = approvedItems), token," in wb
assert "hasPending()" not in wb
assert "candidatePosterRows.addRow(parent,entry,item.year,active," in wb
assert "controls = controls" in wb
# The official website WebView must keep its high, keyboard-adaptive dialog.
assert "RexMeeDialogs.showBottomForm(activity, dialog, content)" in auth
assert "SOFT_INPUT_ADJUST_RESIZE" in auth
assert "setAcceptThirdPartyCookies(site, false)" in auth
assert "handler.cancel()" in auth
assert "site.loadUrl(target)" in auth
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-46-global-silent-ui.py" in workflow
print("PASS M6-46: global copy ban, responsive bottom sheets and unchanged security flows")
