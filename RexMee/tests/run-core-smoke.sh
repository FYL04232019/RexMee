#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TEMP="$(mktemp -d)"
trap 'rm -rf "$TEMP"' EXIT
# Compile once: separate invocations previously exhausted slower CI/local environments.
kotlinc \
  "$ROOT/app/src/main/java/com/rexmee/app/core/Contracts.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/MediaNaming.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SharePayloadValidator.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SiteReadRules.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SiteSearchFormRules.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SiteTabbedShares.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SiteReplyRules.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SitePlugins.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SitePluginLifecycle.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SitePluginRuntime.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/DrivePlugins.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/DriveHome.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SourceHome.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/DriveWebLoginPolicy.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/DriveApiAuthorization.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/AiProtocol.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/NavigationConfig.kt" \
  "$ROOT/app/src/main/java/com/rexmee/app/core/SearchPresentation.kt" \
  "$ROOT/tests/Smoke.kt" "$ROOT/tests/PluginSmoke.kt" "$ROOT/tests/DriveLoginSmoke.kt" "$ROOT/tests/DriveHomeSmoke.kt" "$ROOT/tests/SourceHomeSmoke.kt" "$ROOT/tests/DriveWebLoginPolicySmoke.kt" \
  "$ROOT/tests/DriveApiAuthorizationSmoke.kt" \
  "$ROOT/tests/ReadRulesSmoke.kt" "$ROOT/tests/ReplyRulesSmoke.kt" \
  "$ROOT/tests/ReplyJsFixtures.kt" "$ROOT/tests/PluginLifecycleSmoke.kt" \
  "$ROOT/tests/SharePasscodeSmoke.kt" "$ROOT/tests/PluginRuntimeSmoke.kt" \
  "$ROOT/tests/CatalogRulesSmoke.kt" "$ROOT/tests/TabbedSharesSmoke.kt" \
  -include-runtime -d "$TEMP/core-tests.jar"
for class in DriveApiAuthorizationSmokeKt DriveWebLoginPolicySmokeKt DriveLoginSmokeKt DriveHomeSmokeKt SourceHomeSmokeKt SmokeKt PluginSmokeKt ReadRulesSmokeKt ReplyRulesSmokeKt ReplyJsFixturesKt PluginLifecycleSmokeKt SharePasscodeSmokeKt PluginRuntimeSmokeKt CatalogRulesSmokeKt TabbedSharesSmokeKt; do
  java -cp "$TEMP/core-tests.jar" "$class" "$TEMP"
done
node --check "$TEMP/search.js"
node --check "$TEMP/thread.js"
node "$ROOT/tests/check-generated-dom.js" "$TEMP/search.js" "$TEMP/thread.js"
for script in "$TEMP"/{prefill,captcha,refresh,submit}.js; do node --check "$script"; done
node "$ROOT/tests/check-reply-generated-dom.js" "$TEMP"

for script in "$TEMP"/catalog-{search,thread,form}.js; do node --check "$script"; done
node "$ROOT/tests/check-catalog-generated-dom.js" "$TEMP"

node --check "$TEMP/tab-snapshot.js"
node --check "$TEMP/tab-click.js"
node "$ROOT/tests/check-tabbed-share-dom.js" "$TEMP"
