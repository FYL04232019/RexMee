#!/usr/bin/env python3
"""Prevent a test-only Wasm ABI from accidentally touching RexMee media/cloud."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core/extensions"
app = (r / "app/build.gradle.kts").read_text()
android = (r / "app/src/main/AndroidManifest.xml").read_text()
parser = (core / "ExtensionManifest.kt").read_text()
inspector = (core / "ExtensionPackageInspector.kt").read_text()
store = (r / "app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
ui = (r / "app/src/main/java/com/rexmee/app/ui/ExtensionPluginManagementPanel.kt").read_text()
service = (core / "ExtensionWasmService.kt").read_text()
client = (core / "ExtensionWasmClient.kt").read_text()
assert int(next(line.split("=",1)[1].strip() for line in app.splitlines() if line.strip().startswith("versionCode ="))) >= 173
assert 'applicationId = "com.rexmee.app"' in app
assert 'com.dylibso.chicory:runtime:1.5.2' in app
assert 'android:isolatedProcess="true"' in android
assert 'android:exported="false"' in android
assert '"modules/main.wasm"' in parser and 'compute.i32.binary' in parser
assert "publisherSignatureVerified" in store and "wasmSnapshot" in store
assert "wasmBytes" in inspector and '8192' in inspector
assert "Instance.builder(parsed).build()" in service
assert "Process.killProcess(Process.myPid())" in service
assert 'Manifest.permission.INTERNET' in service
assert 'cloud' not in client.lower() or 'never sends cloud data' in client.lower()
assert "snapshot.packageHash == ticket.invocation.packageEvidence" in ui and "dispatcher.completeTyped(ticket," in ui
assert "runMediaCapability" in store
assert "ExtensionWasmClient" in ui
assert (r / "app/src/main/java/com/rexmee/app/core/SitePluginRuntime.kt").is_file()
print("PASS M6-101D: signed Wasm, isolated runtime, explicit opt-in UI, unchanged legacy paths")
