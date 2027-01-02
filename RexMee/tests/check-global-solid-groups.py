#!/usr/bin/env python3
"""0.7.139: governance for semantic group surfaces and actual list/menu routes."""
from pathlib import Path
from retired_source import historical
import re

root = Path(__file__).resolve().parents[1]
ui = root / 'app/src/main/java/com/rexmee/app/ui'
all_ui = {f.name: f.read_text() for f in ui.glob('*.kt')}
source = '\n'.join(all_ui.values())
tokens = all_ui['RexMeeUi.kt']
flow = all_ui['FlowViews.kt']
widgets = all_ui['HubWidgets.kt']
dialogs = all_ui['RexMeeDialogs.kt']
assert 'GroupRole.NEUTRAL' not in source
assert not re.search(r'colors\.copy\s*\(\s*(?:subtle|selected)\s*=', source)
pool = all_ui['GroupColorPool.kt']
coordinator = all_ui['GroupedRowColors.kt']
assert not re.search(r'GroupRole\.\w+ -> 0xFF', tokens)
for theme in ('light', 'dark'):
    block = pool.split(f'private val {theme} = intArrayOf(', 1)[1].split('\n    )',1)[0]
    values = re.findall(r'0xff([0-9a-f]{6})\.toInt', block)
    assert len(set(values)) >= 24, theme
status = dict(re.findall(r'FlowTone\.(\w+) -> 0xFF([0-9A-F]{6})\.toInt\(\)', tokens))
assert status == dict(PREVIEW='00776C', ACTIVE='1669F2', DONE='18753B', WARNING='9D5104', ERROR='B72B43')
def luminance(rgb):
    xs = [int(rgb[i:i+2],16)/255 for i in (0,2,4)]
    return sum(w*(v/12.92 if v<=0.04045 else ((v+0.055)/1.055)**2.4)
               for w,v in zip((.2126,.7152,.0722), xs))
for role, rgb in status.items():
    assert 1.05 / (luminance(rgb) + .05) >= 4.5, role
assert 'GroupedRowColors.bind(row, palette, role' in flow
assert all(x in coordinator for x in ('palette.groupFill(index)', 'palette.groupSelectedFill(index)', 'palette.groupDisabledFill(index)', 'paintGroupForeground', 'GroupColorPool.assign', 'onPreDraw', 'collect(root)'))
assert 'MIN_DISTANCE = 22.0' in pool and 'compatible(before, c,darkTheme)' in pool and '!used[c]' in pool
assert 'row.colorKey("cloud:" + entry.fid)' in all_ui['QuarkNativeBrowserPanel.kt']
assert 'panel.colorKey(item.pluginId' in all_ui['MainActivity.kt']
assert 'card.colorKey("plugin:extension:" + manifest.id)' in all_ui['ExtensionPluginManagementPanel.kt']
assert 'keys?.get(i)' in dialogs
assert 'palette.selected' not in flow.split('internal fun HubWidgets.groupRow',1)[1].split('internal fun styleFlowButtons',1)[0]
assert all(x in flow for x in ('ctx.rexDp(20f)', 'ctx.rexDp(4f)', 'ctx.rexDp(2f)', 'ctx.rexDp(48f)', 'row.removeSurfaceShadow()'))
assert 'groupRow(last, index - 1, index + 1, last.isSelected, role)' in widgets
assert 'groupRow(row, index, index + 1, selected, role)' in widgets
assert widgets.count('SectionSpacing.add(host,section)') == 2
geometry = all_ui['RexMeeSheetGeometry.kt']
assert 'child.visibility != View.GONE' in geometry and 'if (previous) SheetGeometry.px(host.context,SheetGeometry.SECTION_DP) else 0' in geometry
assert 'SectionSpacing.normalize(this)' in geometry
assert 'body.visibility = if (expanded) View.VISIBLE else View.GONE' in widgets
assert 'val role = if (selectedIndex == null) GroupRole.ACTION else GroupRole.CHOICE' in dialogs
assert 'size, selectedIndex == i, role)' in dialogs
assert 'choice.key == selectedKey, GroupRole.CHOICE' in dialogs
assert 'flowBlock(tone, colors)' in dialogs
# Complete state cards keep the fixed token but use the global diffusion;
# result subtitles, true update status, and small badges remain distinct.
status_card = flow.split('internal fun View.flowBlock(',1)[1].split('internal fun HubWidgets.groupRow',1)[0]
assert 'palette.flowField(tone)' in status_card
assert 'Diffusion.semantic(flowFill(tone),darkTheme,Color.WHITE)' in tokens
assert 'if(dark) single(base,ink=legacyInk)' in all_ui['Diffusion.kt']
assert 'PAGE_ALPHA = 80' in all_ui['RenderedColorPolicy.kt']
assert 'PAGE_MAX_DISTANCE = 50.0' in all_ui['RenderedColorPolicy.kt']
assert 'SEMANTIC_MAX_DISTANCE = 15.0' in all_ui['RenderedColorPolicy.kt']
assert 'semanticStatus = true' in status_card
assert 'roundedFill(' not in status_card
assert 'GroupedRowColors.release(this)' in status_card
assert 'SurfaceInk.releaseOrdinary(this)' in status_card
assert 'RexMeeDialogs.updateStatus(host, "已是最新版", FlowTone.DONE)' in all_ui['AppUpdates.kt']
assert 'RexMeeDialogs.updateStatus(this, "已是最新版", FlowTone.DONE)' in all_ui['MainActivity.kt']
assert 'subheading(message).apply {\n                flowBlock(tone, colors)' in dialogs
assert 'setTitle("检查更新").setView(body)' in dialogs

# Same-state summary has one painted surface. Distinct warnings are kept.
assert 'class FlowStatusCard(' in flow
assert 'flowBlock(tone, palette)' in flow.split('class FlowStatusCard(', 1)[1]
assert 'fun updateSummary(' in flow and 'applyCardGeometry()' in flow
assert 'FlowStatusCard(activity,colors,title,tone,count)' in all_ui['OrganizeResultSheet.kt']
assert 'FlowStatusCard(host, colors, title, FlowTone.ACTIVE,' in all_ui['ExecutionProgress.kt']
assert 'flowHeading(activity,"作品目录审核",FlowTone.PREVIEW,' in all_ui['OrganizeWorkbenchPanel.kt']
assert 'reviewHeading.updateSummary(' in all_ui['OrganizeWorkbenchPanel.kt']
assert 'flowHeading(activity,"预览审核",FlowTone.PREVIEW,summary)' in historical("ui/LibraryMovieMatchPanel.kt")
assert 'InformationColumns(context,labelView,value)' in widgets
assert 'InformationColumns(ctx,label,' in all_ui['BusinessInformationRows.kt']
assert 'val labelWidth = (inner * .30f).toInt()' in all_ui['InformationColumns.kt']
assert 'companionReviewLabel(candidate)' in all_ui['OrganizeWorkbenchPanel.kt']

# Explicit same-class action text keeps its blue role on all actual surfaces.
ink = all_ui['SurfaceInk.kt']
assert 'fun applyBlueAction(' in ink and 'range.contrast(candidate) >= 4.5' in ink
assert 'applyBlueAction(v,colors,field)' in ink
assert 'applyBlueAction(this,actionColors,actionField)' in flow
assert 'actionField = shape.active' in coordinator
for file in ('DiscoveryPanel.kt','MovieCandidatePosterRows.kt','LibraryMovieMatchPanel.kt',
             'MainActivity.kt','RexMeePathBar.kt','ProviderPage.kt','OrganizeWorkbenchPanel.kt'):
    assert 'PageTextRoles.markBareBlueAction(this)' in historical("ui/"+file) if file == "LibraryMovieMatchPanel.kt" else all_ui[file], file
assert 'titleLink.setTextColor(dialog.getButton' not in all_ui['DiscoveryPanel.kt']
assert 'view !is Button && view !is EditText' in all_ui['PageBackdrop.kt']

# Audit actual routes rather than accepting a file merely containing groupRow.
def region(file, start, end):
    return historical("ui/"+file) if file == "LibraryMovieMatchPanel.kt" else all_ui[file].split(start,1)[1].split(end,1)[0]
def check(file,start,end,required,forbidden=()):
    body = region(file,start,end)
    for item in required:
        assert item in body, (file,start,item)
    for item in forbidden:
        assert item not in body, (file,start,item)
check('MainActivity.kt','siteItems.forEachIndexed','// Search the already-selected source',
      ['listRow()', 'groupRow(panel, index, siteItems.size)', 'showResourceDetail(item)', 'ui.chips(item.tags)'],
      ['ui.panel()', 'bottomMargin = dp(10) })\n        }'])
check('MainActivity.kt','legacy.forEachIndexed','/** U1 catalog',
      ['groupRow(panel, index, legacy.size)', 'confirmDelete(record)'])
check('MainActivity.kt','private fun showTrustedPluginCatalog()', 'private fun showTrustedCatalogEntry(',
      ['ui.groupRow(card, position, items.size)', 'refreshRow(available)', 'showTrustedCatalogEntry(catalog, item', 'catalogRowRefresh.add(::refreshRow)'])
check('MainActivity.kt','internal fun showCatalogSummary','private fun showTrustedPluginCatalog',
      ['FlowTone.DONE', 'FlowTone.ACTIVE', '身份待核对'])
check('MainActivity.kt','private fun showAbout()', 'private fun showPreviousCrash',
      ['ui.collapsible("版本详情"', '检查更新'], ['ms_chevron_right','ui.divider()'])
check('ReviewedPlanRows.kt','val assets = mutableListOf<BusinessAssetRow>()','businessAssets(host,assets)',
    ['plan.review.names.filterKeys', 'entries[id]?.name', 'addAsset(', 'plan.steps.filter { it.kind == Kind.SUPPLY }'])
assert 'businessActionRow(businessAssetDisplayLabel(asset.label),value,asset.action,role,inlineValue = true,bindAction=asset.bindAction)' in all_ui['BusinessInformationRows.kt']
assert 'assets.sortedBy { businessAssetDisplayRank(it.label) }' in all_ui['BusinessInformationRows.kt']
panel = all_ui['OrganizeWorkbenchPanel.kt']
assert 'candidates.partition { it.kind.scraped }' in panel
assert 'assets.sortedBy { businessAssetDisplayRank(it.kind.label) }' in panel
assert 'shared.choices[candidate.source.fid] = CompanionReviewChoice' in panel and 'ui.finishReview(it)' in panel
rows = all_ui['ReviewedPlanRows.kt'].split('fun HubWidgets.finishReview',1)[1]
assert rows.index('shared.companions.values') < rows.index('shared.parameters.forEach') < rows.index('businessAssets(shared.materials,shared.assets)')
hierarchy = all_ui['HierarchyInformation.kt'].split('fun materialsFor(',1)[1]
assert hierarchy.index('ui.businessFile(parent,') < hierarchy.index('parameters()') < hierarchy.index('ui.businessAssets(parent,')
assert 'report?.memberVerified(m) == true' in hierarchy and 'originalFullPath=m.file.path' in hierarchy
assert 'heading.addIndependentChoice(it)' in all_ui['BusinessInformationRows.kt']
assert 'asset.control?.let { addIndependentChoice(it) }' in all_ui['BusinessInformationRows.kt']
assert 'choice.expandIndependentTouch(this)' in all_ui['RexMeeSelection.kt']
assert 'compactLabelledChoice()' in flow
assert 'SheetGeometry.alertBody(scroll)' in all_ui['RexMeeAlertBuilder.kt']
assert 'SheetGeometry.heading(this)' in flow
assert 'SheetGeometry.enclosedReview(heading,scroll,footer)' in dialogs
assert 'val rows = mutableListOf<android.view.View>(heading, clear)' in all_ui['TmdbArtworkPicker.kt']
assert 'ui.businessActionRow("${label}候选", null, action, GroupRole.CHOICE, heading = true)' in all_ui['TmdbArtworkPicker.kt']
assert 'ui.group(view, listOf(ui.field("图片语言", languageValue, GroupRole.LIST, short = true)' in all_ui['TmdbArtworkPicker.kt']
assert 'tag = "artwork_empty"' in all_ui['TmdbArtworkPicker.kt']
assert 'group(host,rows,role)' in all_ui['BusinessInformationRows.kt']
assert 'private val browserCard = ui.column()' in all_ui['OrganizeWorkbenchPanel.kt']
assert 'ui.appendGroupRow(host, row, checked)' in all_ui['LibraryMediaScanPanel.kt']
assert 'ui.appendGroupRow(items, row)' in all_ui['QuarkNativeBrowserPanel.kt']
assert 'ui.appendGroupRow(list, row, role = GroupRole.CHOICE)' in all_ui['QuarkTransferDialog.kt']
assert 'ui.appendGroupRow(pageList, itemRow, role = GroupRole.CHOICE)' in all_ui['QuarkTransferDialog.kt']
check('RexMeeFloatingSearch.kt','// The expanded choices','spec.scopeLabel?.let',
      ['ui.groupRow(row, index, rows.size, row.isSelected, GroupRole.CHOICE)', 'choice.select(value)', 'spec.choices[i].select(value)'], ['addPill('])
assert 'ReviewCardControls(null,onSelect=' in all_ui['TmdbCandidateReview.kt']
assert 'connection.addView(row, ui.groupRow(row, i, views.size, chosen,' in all_ui['ProviderPage.kt']
assert 'if (protocolExpanded) views.addAll(protocolOptions)' in all_ui['ProviderPage.kt']
assert 'ui.group(view, rows, GroupRole.CHOICE)' in all_ui['TmdbArtworkPicker.kt']
assert 'ui.groupRow(row, i, names.size, chosen, GroupRole.CHOICE)' in all_ui['ProviderPage.kt']
assert 'ui.businessAssets(group,assets.map' in all_ui['OrganizeResultSheet.kt']
assert 'ui.groupRow(card, position, plugins.size)' in all_ui['ExtensionPluginManagementPanel.kt']
assert 'showDivider' not in all_ui['MovieCandidatePosterRows.kt']
assert 'ui.divider()' not in all_ui['MovieCandidatePosterRows.kt']
print('PASS 0.7.140: opaque multicolor identity/fixed status tokens, contrast, shared selection/geometry and actual list/menu/fold routes')
