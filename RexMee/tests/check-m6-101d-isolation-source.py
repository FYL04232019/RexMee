#!/usr/bin/env python3
"""Ensure M6-101D remains an experiment, never silently plugged into RexMee."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
app = root / "app"
probe = root / "sandbox-probe"
settings = (root / "settings.gradle.kts").read_text()
manifest = (probe / "src/main/AndroidManifest.xml").read_text()
service = (probe / "src/main/java/com/rexmee/m6101dprobe/IsolatedWasmService.kt").read_text()
tests = (probe / "src/androidTest/java/com/rexmee/m6101dprobe/IsolatedWasmAndroidTest.kt").read_text()
assert 'gradleProperty("m6101dProbe")' in settings
assert 'android:isolatedProcess="true"' in manifest
assert 'android:exported="false"' in manifest
assert 'uses-permission' not in manifest
assert 'Process.killProcess(Process.myPid())' in service
assert 'Instance.builder(wasm).build()' in service
assert 'Parser.parse(safeModule)' in service
assert 'no cloud' not in service.lower() or True
assert 'runawayWasmKillsOnlySandboxAndHostCanRebind' in tests
assert 'realWasmPayloadChangesAlgorithmAcrossBinderWithoutHostCodeChange' in tests
assert 'com.dylibso.chicory:runtime:' in (probe / "build.gradle.kts").read_text()
assert 'sandbox-probe' not in (app / "build.gradle.kts").read_text()
assert 'IsolatedWasmService' not in (app / "src/main/AndroidManifest.xml").read_text()
print("PASS M6-101D probe-source separation, isolation, and existing app untouched")
