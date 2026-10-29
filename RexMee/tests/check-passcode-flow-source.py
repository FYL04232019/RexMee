from pathlib import Path
p=Path(__file__).resolve().parents[1]
r=(p/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
m=(p/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
v=(p/'app/src/main/java/com/rexmee/app/core/SharePayloadValidator.kt').read_text()
assert 'links.length === 1 && codes.length === 1' in r
assert 'passcode:passcode' in r
assert 'withQuarkPasscode(state.links.first(), code)' in m
assert 'setPrimaryClip(ClipData.newPlainText("Quark access code", code))' in m
assert 'withQuarkPasscode(entry.raw, state.passcode)' in m or 'withQuarkPasscode(entry.raw, state.passcode)' in m
assert 'val passcode: String? = null' in m
assert 'if (hasPwd) return url' in v
print('PASS: detail-only passcode pairing, safe URL and clipboard fallback')
