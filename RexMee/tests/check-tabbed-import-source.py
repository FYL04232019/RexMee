#!/usr/bin/env python3
"""Guard Android SitePluginStore compilation path for v6 tabbedShares."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
model = root / 'app/src/main/java/com/rexmee/app/core/SiteTabbedShares.kt'
store = root / 'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt'
assert model.exists(), 'Missing shared SiteTabbedShares implementation'
source = store.read_text(encoding='utf-8')
assert 'import com.rexmee.app.core.SiteTabbedShares\n' in source, 'Missing Android SitePluginStore import'
assert 'SiteTabbedShares(v.getString("tabSelector")' in source, 'Tabbed manifest parser call missing'
assert 'tabbedShares = tabs' in source, 'Parsed tab rules not passed to spec'
print('PASS: SitePluginStore imports v6 SiteTabbedShares for Android Kotlin compilation')
