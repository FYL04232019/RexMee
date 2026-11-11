# RexMee M6-101D — Independent Wasm execution feasibility

**Status: EXPERIMENT; NOT ACCEPTED, NOT MERGED, NOT RELEASED.**

Accepted base: `main` at `5b768ea76149cb131a00dbef80e4e2714ce978bc`,
RexMee `0.7.29` (M6-101C). PR #21 is closed and not a dependency.

## Purpose and strict separation

The probe is a **separate Android test application** named `sandbox-probe`,
with a separate package `com.rexmee.m6101dprobe`. It is included only with
Gradle property `-Pm6101dProbe`. It **does not change** the production APK's
applicationId, signature, version, plugins, sources, cloud/filesystem operations,
media logic or UI. No new business interception is introduced.

The experiment uses the open-source [Chicory](https://chicory.dev/docs/) WebAssembly
**interpreter** (not JVM runtime compilation), without JNI or WASI.
The caller sends small *raw Wasm bytes* with two integers over Android
`Messenger` (Binder) to an explicit, non-exported
`Service` with `android:isolatedProcess="true"`.
The service instantiates an import-free module and calls its exported
`add(i32,i32)->i32` function. Substituting the module's i32.add instruction
with i32.sub should yield a different result without changing host code.

This is a proof that independently supplied algorithm bytes can execute
in an isolated Android process, **not** a signed extension installer or
safe production plugin manager. No unverified module is accepted by RexMee.

## Boundaries to measure

| Requirement | Probe test | Evidence required |
| --- | --- | --- |
| Real Wasm execution | i32.add and i32.sub Wasm bytes supplied by caller | Android instrumentation PASS |
| Independent process | PID and isolated UID differ from host | Android instrumentation PASS |
| No inherited permission | INTERNET unavailable in service | Android instrumentation PASS |
| Input and Host API | request ID, ABI, capability, 8 KiB module bound | Unit and device PASS |
| Runaway guest | time-limited interpreter execution kills isolated PID | Android instrumentation PASS |
| Crash recovery | host process remains alive and can rebind | Android instrumentation PASS |
| Android 8 compatibility | API 26 emulator | CI evidence |
| Android 16 compatibility | API 36 emulator | CI evidence |

**Unresolved:** Actual heap/memory and fuel metering, per-plugin scheduling,
signed `.rxp` integration and publisher verification, structured results,
long-running task interruption, multi-capability APIs, strict import validation
beyond absence of providers, process lifecycle race tests, testing on real devices,
and complete policy/legal review. An isolated UID alone is not a comprehensive
sandbox. The watchdog kills the isolated service, not the host, if a guest loops.

## Google Play policy — not a blanket exemption

Google Play's Device and Network Abuse policy restricts downloading executable
DEX/JAR/native libraries outside Play; it describes an exception for code
under a VM/interpreter, **but interpreted code must not facilitate violations**.
The Deceptive Behavior policy also addresses undeclared/dormant remote functionality.
Therefore the experiment does **not** establish app-store acceptance for arbitrary
third-party Wasm plugins or update sources.

Official:
- https://support.google.com/googleplay/android-developer/answer/16559646
- https://support.google.com/googleplay/android-developer/answer/17006354
- https://developer.android.com/guide/topics/manifest/service-element

## How to reproduce

Within `RexMee/`:

```sh
gradle -Pm6101dProbe :sandbox-probe:testDebugUnitTest :sandbox-probe:assembleDebugAndroidTest
gradle -Pm6101dProbe :sandbox-probe:connectedDebugAndroidTest
```

Instrumented tests must run on a booted emulator or device. The GitHub CI
workflow tests API 26 and API 36. The probe APK is temporary and must **never**
be uploaded to the production RexMee release. Only after the experiment's
unresolved security/policy items are closed should RexMee's extension format
consider enabling executable modules (separate approval).
