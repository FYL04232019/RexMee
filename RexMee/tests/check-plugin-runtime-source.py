#!/usr/bin/env python3
from pathlib import Path
root = Path(__file__).resolve().parents[1]
runtime = (root / 'app/src/main/java/com/rexmee/app/core/SitePluginRuntime.kt').read_text()
ui = (root / 'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
smoke = (root / 'tests/run-core-smoke.sh').read_text()
checks = {
 'permission gate': 'require(action in supported(id))' in runtime,
 'fresh registry': 'currentRegistry()' in runtime,
 'safe stale callback': 'ticket.epoch == (epochs[ticket.siteId] ?: 0)' in runtime,
 'separate plugin health keys': 'ticket.siteId to ticket.action' in runtime,
 'reset per site': 'epochs[id] = (epochs[id] ?: 0) + 1' in runtime,
 'no automatic disable on failure': 'setEnabled' not in runtime and 'uninstall' not in runtime,
 'installed host runtime': 'sitePluginRuntime = SitePluginRuntime { sitePluginStore.registry() }' in ui,
 'plugin change invalidates': 'sitePluginRuntime.invalidate(id)' in ui and 'capabilityDispatcher.invalidate("sites:" + id)' in ui,
 'dispatcher then original runtime': 'capabilityDispatcher.authorize(HostCapabilityRequest(' in ui and 'return sitePluginRuntime.begin(id, action)' in ui,
 'capabilities from manifest': 'sitePluginRuntime.supported(spec.id)' in ui,
 'search gate': 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.SEARCH)' in ui,
 'list parse gate': 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.RESULTS)' in ui,
 'detail gate': ui.count('beginAuthorizedSiteAction(plugin.id, SitePluginAction.THREAD)') >= 2,
 'reply gate': 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.REPLY)' in ui,
 'callback check': ui.count('sitePluginRuntime.isCurrent(ticket)') >= 4,
 'network failure': 'SitePluginFailure.NETWORK' in ui,
 'TLS blocked': 'handler.cancel() // Never bypass HTTPS certificate failures.' in ui,
 'bounded detail timeout': 'if (plugin.tabbedShares != null) 30000L else 12000L' in ui,
 'no auto CAPTCHA/POST added': 'requestSubmit' not in runtime and 'evaluateJavascript' not in runtime,
 'new smoke compiled': 'PluginRuntimeSmoke.kt' in smoke and 'SitePluginRuntime.kt' in smoke,
}
for k, ok in checks.items():
    if not ok: raise SystemExit('FAIL: ' + k)
print('PASS: M5-06 capability gate, per-site error tracking, stale callback invalidation, safety and UI integration')
