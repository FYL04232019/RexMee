#!/usr/bin/env python3
"""M6-106B U3b provider choice is explicit, identity-pinned, durable and bounded."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
app = root / "app/src/main/java/com/rexmee/app"
pref = (app / "core/plugins/HostProviderPreferences.kt").read_text()
dispatch = (app / "core/plugins/HostCapabilityDispatcher.kt").read_text()
main = (app / "ui/MainActivity.kt").read_text()
unit = (root / "app/src/test/java/com/rexmee/app/core/plugins/HostProviderPreferencesU3bTest.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for token in (
    "HostProviderPreferenceBackend",
    "HostProviderSelectionStatus",
    "REVIEW_REQUIRED",
    "entry.publisherFingerprint",
    "verifiedEvidence(entry)",
    "HostCapabilityPolicy.permission(entry.family, cap)",
    "require(entry.enabled)",
    "backend.write(key(cap), snapshot(entry))",
    "backend.read(key(cap))",
    "expected == stored",
    "backend.remove(key(cap))",
):
    assert token in pref, token
for token in ("PROVIDER_REVIEW_REQUIRED", "selectedProvider(request.capability)",
              "request.providerKey ?: saved.registryKey", "chosen != null"):
    assert token in dispatch, token
for token in (
    "getSharedPreferences(\"rexmee_host_provider_choices_v1\", MODE_PRIVATE)",
    "override fun read(key: String)",
    "override fun write(key: String, value: String)",
    "choicePrefs.edit().putString(key, value).commit()",
    "HostProviderPreferences(",
    "selectedProvider = { capability -> providerPreferences.resolve(capability) }",
    "private fun chooseSearchProvider(",
    "siteSelectionNeedsReview",
    "HostProviderSelectionStatus.REVIEW_REQUIRED",
    "providerPreferences.select(capability, \"extensions:\" + installed.manifest.id)",
    "providerPreferences.select(UnifiedPluginCapability(\"site.search.navigate\"), \"sites:\" + id)",
):
    assert token in main, token
assert main.count("chooseSearchProvider(") >= 4
assert "cloud.file.write" not in pref
for token in (
    "chosenSiteSurvivesRestartButNotVersionChangeOrDisable",
    "signedSelectionRequiresSameSignerExactPackageAndSupportedCapability",
    "selectingAnUnsupportedDisabledOrUnverifiedProviderIsRejected",
    "dispatcherRejectsInvalidSavedChoiceRatherThanSilentlySwitchingProvider",
    "malformedChoiceCannotBecomeAnExecutableOrUnverifiedIdentity"
):
    assert token in unit, token
assert int(next(line.split("=",1)[1].strip() for line in gradle.splitlines() if line.strip().startswith("versionCode ="))) >= 181
assert "0.7.44-m6-106b-u3b-provider-preferences" in gradle
assert "python3 tests/check-m6-106b-u3b-provider-preferences.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS U3b: durable identity-pinned provider selection, no fallback, real host routing, release gate")
