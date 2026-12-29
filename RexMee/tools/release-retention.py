#!/usr/bin/env python3
"""Apply the canonical App Release retention policy after verified publication."""
import argparse
import json
import re
import subprocess
import time

REPO = "FYL04232019/RexMee"
KEEP = 5
TAG = re.compile(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\Z")


def version(tag):
    match = TAG.fullmatch(tag)
    if match is None:
        raise ValueError("Not an official numerical release tag: " + repr(tag))
    return tuple(map(int, match.groups()))


def inventory(rows):
    if not isinstance(rows, list):
        raise ValueError("Release inventory is not a list")
    known = {}
    ids = set()
    for row in rows:
        if not isinstance(row, dict):
            raise ValueError("Malformed release inventory row")
        identity, tag = row.get("id"), row.get("tag_name")
        if type(identity) is not int or identity <= 0 or identity in ids:
            raise ValueError("Missing or duplicate Release ID")
        ids.add(identity)
        if not isinstance(tag, str) or type(row.get("draft")) is not bool or type(row.get("prerelease")) is not bool:
            raise ValueError("Missing release type or tag")
        if row["draft"] or row["prerelease"] or not TAG.fullmatch(tag):
            continue  # Separate, explicitly authorized publication categories are outside this policy.
        if tag in known or not row.get("published_at") or type(row.get("immutable")) is not bool:
            raise ValueError("Duplicate, unpublished or incomplete official Release: " + tag)
        known[tag] = row
    return known


def has_assets(row):
    names = [a.get("name", "") for a in row.get("assets", []) if isinstance(a, dict)]
    expected = [n for n in names if n.startswith("RexMee-") and n.endswith(".apk")]
    if len(expected) != 1 or len(names) != 3:
        return False
    base = expected[0][:-4]
    return set(names) == {expected[0], base + "-SHA256SUMS.txt", base + "-SIGNATURE.txt"}


def plan(rows, new_tag, latest):
    version(new_tag)
    known = inventory(rows)
    order = sorted(known, key=version, reverse=True)
    if not order or order[0] != new_tag or latest.get("id") != known[new_tag]["id"] \
            or latest.get("tag_name") != new_tag:
        raise ValueError("Verified new release is no longer the unique newest official release")
    keep = order[:KEEP]
    remove = order[KEEP:]
    if not all(has_assets(known[tag]) for tag in keep):
        raise ValueError("Retained release assets are incomplete; do not delete any release")
    if any(known[tag]["immutable"] for tag in remove):
        raise ValueError("An expired release is immutable; retention needs explicit resolution")
    return [(tag, known[tag]["id"]) for tag in keep], [(tag, known[tag]["id"]) for tag in remove]


def api(*args):
    return subprocess.check_output(["gh", "api", *args], text=True)


def get_rows(repo):
    pages = json.loads(api("--paginate", "--slurp", f"repos/{repo}/releases?per_page=100"))
    if not isinstance(pages, list) or not pages or not all(isinstance(page, list) for page in pages):
        raise ValueError("Invalid paginated inventory")
    return [row for page in pages for row in page]


def apply(repo, new_tag, get_inventory, get_latest, delete_release, pause=time.sleep):
    if repo != REPO:
        raise ValueError("Retention is scoped only to the canonical RexMee App repository")
    keep, remove = plan(get_inventory(), new_tag, get_latest())
    print("Retain:", ", ".join(tag for tag, _ in keep))
    if not remove:
        print("No expired official releases")
        return
    print("Expire:", ", ".join(tag for tag, _ in remove))
    for index, (tag, identity) in enumerate(remove):
        # Re-check the entire plan and newest identity before each mutation.
        actual_keep, actual_remove = plan(get_inventory(), new_tag, get_latest())
        if actual_keep != keep or actual_remove != remove[index:]:
            raise ValueError("Release inventory changed; stop without further deletion")
        delete_release(identity)
        # The API acknowledges the delete, but its list may briefly lag. Never
        # repeat the DELETE; retry readback only, and verify retained identities.
        for attempt in range(5):
            actual_keep, actual_remove = plan(get_inventory(), new_tag, get_latest())
            if actual_keep == keep and actual_remove == remove[index+1:]:
                print(f"Deleted and verified Release {tag} ({identity}); Git tag untouched")
                break
            if actual_keep != keep or actual_remove != remove[index:]:
                raise ValueError("Unexpected release inventory after deletion")
            if attempt < 4:
                pause(2 ** attempt)
        else:
            raise ValueError("Release deletion readback pending; no further deletion")
    final_keep, final_remove = plan(get_inventory(), new_tag, get_latest())
    if final_keep != keep or final_remove:
        raise ValueError("Final retention verification failed")
    print(f"Verified {len(final_keep)} official Releases remain")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", required=True)
    parser.add_argument("--verified-tag", required=True)
    args = parser.parse_args()
    apply(args.repo, args.verified_tag,
          lambda: get_rows(args.repo),
          lambda: json.loads(api(f"repos/{args.repo}/releases/latest")),
          lambda identity: api("--method", "DELETE", f"repos/{args.repo}/releases/{identity}"))


if __name__ == "__main__":
    main()
