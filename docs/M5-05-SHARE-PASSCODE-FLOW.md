# M5-05 follow-up: Share URL + extraction code

Version 0.5.6-m5-05-passcode; versionCode 32. Prior commit 1faf9bee66fffe29f9c72cc9f58539b299d3fa4d.

- Read-only thread inspection can extract one explicitly labelled 4–8 alphanumeric 提取码 / 访问码 from the first post's visible text.
- Only pair when exactly one share URL and exactly one unique candidate code exist; ambiguous multi-share or multi-code cases remain unchanged.
- Quark URL host/path are validated by the existing SharePayloadValidator. Existing pwd query is kept; otherwise construct a URL with ?pwd=... or &pwd=.... Do not change App-share commands.
- Resource Detail displays the combined access URL and a separate copyable code; opening the link also copies the code as a browser fallback. Search remains card-only and performs no thread reads.
- Source guards and complete Kotlin/JS core smoke tests PASS (including a labelled-code page fixture). Android signed Release and live Chrome auto-fill not yet tested.
- App package, signing configuration and existing plugin manifests are unchanged.
