#!/usr/bin/env python3
"""Prevent PR fan-out to many full Android jobs while retaining every official regression."""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
flows = root / ".github/workflows"
single = flows / "pr-full-validation.yml"
official = flows / "build.yml"
text = single.read_text()
release = official.read_text()

legacy = (
    "m6-104c-validate.yml",
    "m6-105a-u2-validate.yml",
    "m6-106a-u3-validate.yml",
    "m6-106b-u3b-validate.yml",
    "m6-106c-u3c-validate.yml",
    "m6-106d-u3d-validate.yml",
    "m6-107a-u4a-validate.yml",
    "m6-107b-u4b-validate.yml",
    "m6-107c-u4c-validate.yml",
    "u1-unified-plugin-validate.yml",
)
assert "  pull_request:" in text
assert "    branches: [main]" in text
assert "    paths:" in text
assert "  cancel-in-progress: true" in text
assert "  contents: read" in text
assert "PROJECT_DIR: RexMee" in text
assert "tests/check-ci-single-pr-runner.py" in text
assert "RexMeePluginFeedSigner.java" in text
assert "PUBLISHED-ORIGINAL-SHA256SUMS.txt" in text
assert "build-u4c-online-feed.py" in text
assert "awk '" in text and ".github/workflows/build.yml" in text
assert "bash -n" in text
assert "  push:" not in text
assert "REXMEE_KEYSTORE_BASE64" not in text and "GH_TOKEN" not in text

for name in legacy:
    doc = (flows / name).read_text()
    assert "  pull_request:" not in doc, f"Duplicate PR trigger: {name}"
    assert "  push:" in doc, f"Historical branch validation lost: {name}"
    assert ":app:testReleaseUnitTest :app:lintRelease :app:assembleRelease" in doc, name

full_pr = []
for file in flows.glob("*.yml"):
    content = file.read_text()
    if file.name != single.name and "  pull_request:" in content and all(x in content for x in
        (":app:testReleaseUnitTest", ":app:lintRelease", ":app:assembleRelease")):
        full_pr.append(file.name)
# The canonical runner invokes Gradle via the canonical Release step, not by
# duplicating a brittle version of its 100+ checks.
assert not full_pr, f"Second direct full-Gradle PR job: {full_pr}"
assert "  pull_request:" in text and "github.event.pull_request.number" in text
assert "Test release, lint release, build unsigned release" in release
assert "gradle --no-daemon --console=plain clean :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease" in release
assert "python3 -B tests/check-m6-107a-u4a-apk-assets.py" in release
assert release.index("gradle --no-daemon --console=plain clean :app:testReleaseUnitTest") < release.index("python3 -B tests/check-m6-107a-u4a-apk-assets.py")
assert "  push:" in release and "branches: [main]" in release
assert "REXMEE_CERT_SHA256" in release and "apksigner" in release
assert "Enforce APK-only Release inventory" in release
assert "Publish dev-latest private prerelease" in release
print("PASS: one canonical PR Android runner, 10 historical PR triggers removed, unchanged signed main Release")
