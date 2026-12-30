#!/usr/bin/env python3
"""Offline coverage of retention, including failure and stale-inventory paths."""
import importlib.util
from pathlib import Path

spec = importlib.util.spec_from_file_location("retention", Path(__file__).resolve().parents[1] / "tools/release-retention.py")
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)


def release(n, **kwargs):
    tag = f"v0.7.{n}"
    base = f"RexMee-0.7.{n}"
    return dict(id=n, tag_name=tag, draft=False, prerelease=False,
                published_at="2026-12-29", immutable=False,
                assets=[dict(name=base+s) for s in (".apk", "-SHA256SUMS.txt", "-SIGNATURE.txt")]) | kwargs


def rejects(fn):
    try:
        fn()
    except ValueError:
        return
    raise AssertionError("Expected fail-closed rejection")


rows = [release(n) for n in (100, 98, 101, 99, 102, 103, 104)]
extra = [release(500, draft=True), release(600, prerelease=True), release(700, tag_name="dev-latest")]
latest = release(104)
keep, prune = m.plan(rows+extra, "v0.7.104", latest)
assert [x[1] for x in keep] == [104,103,102,101,100]
assert [x[1] for x in prune] == [99,98]
transition = release(333, tag_name="v0.8.0", assets=[dict(name="RexMee-0.8.0"+suffix) for suffix in (".apk","-SHA256SUMS.txt","-SIGNATURE.txt")])
new_keep,new_prune = m.plan(rows+[transition]+extra,"v0.8.0",transition)
assert [x[1] for x in new_keep] == [333,104,103,102,101]
assert [x[1] for x in new_prune] == [100,99,98]
assert m.plan(rows[2:]+extra, "v0.7.104", latest)[1] == []
rejects(lambda: m.plan(rows+extra, "v0.7.103", latest))
rejects(lambda: m.plan(rows+extra, "v0.7.104", release(103)))
rejects(lambda: m.plan(rows+[release(104)], "v0.7.104", latest))
rejects(lambda: m.plan([r if r["id"]!=104 else release(104, assets=[]) for r in rows], "v0.7.104", latest))
rejects(lambda: m.plan([r if r["id"]!=98 else release(98, immutable=True) for r in rows], "v0.7.104", latest))

live = list(rows+extra)
deleted = []
def delete(identity):
    deleted.append(identity)
    live[:] = [r for r in live if r["id"] != identity]

m.apply(m.REPO, "v0.7.104", lambda: live[:], lambda: latest, delete, pause=lambda _: None)
assert deleted == [99,98]
assert {r["id"] for r in live} == {104,103,102,101,100,500,600,700}
rejects(lambda: m.apply("evil/fork", "v0.7.104", lambda: live[:], lambda: latest, delete))
assert deleted == [99,98]
# A stale readback cannot trigger repeated deletion or move on to the next victim.
calls = []
rejects(lambda: m.apply(m.REPO, "v0.7.104", lambda: rows[:], lambda: latest, calls.append, pause=lambda _: None))
assert calls == [99]
# An inventory change after planning prevents any destructive action.
count = 0
def race():
    global count
    count += 1
    return rows[:] if count == 1 else rows+[release(105)]
calls.clear()
rejects(lambda: m.apply(m.REPO, "v0.7.104", race, lambda: latest, calls.append))
assert calls == []

workflow = (Path(__file__).resolve().parents[2]/".github/workflows/build.yml").read_text()
marker = 'python3 RexMee/tools/release-retention.py --repo "$GITHUB_REPOSITORY" --verified-tag "$tag"'
assert workflow.count(marker) == 1
assert workflow.index('gh release edit "$tag" --notes-file') < workflow.index(marker)
assert workflow.index('cmp "dist/$apk"') < workflow.index(marker)
assert workflow.index('public-verification.txt') < workflow.index(marker)
print("PASS: five newest official releases, identity checks, retained APK assets, safe readback and no tag mutation")
