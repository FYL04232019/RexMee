#!/usr/bin/env python3
"""Read-only, low-cost fan-out alert inside the existing PR runner.

No polling, schedules, releases, tokens in logs or additional Actions jobs.
The API data is run counts, not exact billable runner minutes.
"""
from __future__ import annotations

import json
import os
import re
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

CANONICAL = "RexMee Unified PR Validation"
LIGHTWEIGHT_FEED = "M6-107D U4d Dedicated Public Plugin Feed"
ALLOWED_PR = frozenset((CANONICAL, LIGHTWEIGHT_FEED))
DAILY_RUN_WARNING = 60


def review_fanout(runs: list[dict]) -> tuple[list[str], list[str]]:
    failures: list[str] = []
    warnings: list[str] = []
    pr_runs = [x for x in runs if x.get("event") == "pull_request"]
    unexpected = sorted({str(x.get("name")) for x in pr_runs if x.get("name") not in ALLOWED_PR})
    if unexpected:
        failures.append("Unexpected PR workflow fan-out: " + ", ".join(unexpected))
    if sum(x.get("name") == CANONICAL and x.get("conclusion") != "skipped" for x in pr_runs) > 1:
        warnings.append("The same commit launched multiple canonical PR runs; check retries or duplicate events")
    if len(pr_runs) > 3:
        warnings.append(f"{len(pr_runs)} PR workflow runs on one commit (expected <=2 normally)")
    return failures, warnings


def fetch_runs(repo: str, token: str, **query: str) -> dict:
    url = f"https://api.github.com/repos/{repo}/actions/runs?" + urlencode({**query, "per_page": 100})
    request = Request(url, headers={
        "Accept": "application/vnd.github+json",
        "Authorization": f"Bearer {token}",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "RexMee-CI-Fanout-Audit",
    })
    with urlopen(request, timeout=12) as response:
        return json.load(response)


def branch_history(repo: str, token: str, branch: str, created: str) -> tuple[list[dict], bool]:
    """Read PR runs across revisions of a dedicated version branch, not only its head."""
    by_id: dict[int, dict] = {}
    for page in range(1, 11):
        result = fetch_runs(repo, token, branch=branch, event="pull_request",
                            created=f">={created}", page=str(page))
        rows = result.get("workflow_runs", [])
        for row in rows:
            by_id[row["id"]] = row
        if len(rows) < 100 or len(by_id) >= int(result.get("total_count", 0)):
            return list(by_id.values()), len(by_id) >= int(result.get("total_count", 0))
    return list(by_id.values()), False


def history_summary(runs: list[dict], complete: bool) -> str:
    canonical = [r for r in runs if r.get("name") == CANONICAL]
    statuses = {k: sum(r.get("conclusion") == k for r in canonical)
                for k in ("success", "failure", "cancelled", "skipped")}
    other = len(canonical) - sum(statuses.values())
    attempts = sum(int(r.get("run_attempt", 1)) for r in canonical)
    return (
        f"- PR branch history: {len(runs)} workflow records"
        f" ({'complete API result' if complete else 'partial API result'})\n"
        f"- Canonical PR records: {len(canonical)}; attempts: {attempts}; "
        f"success: {statuses['success']}; failure: {statuses['failure']}; "
        f"cancelled: {statuses['cancelled']}; skipped: {statuses['skipped']}; "
        f"other/in-progress: {other}\n"
        "- Workflow records and attempts are not runner jobs or billed minutes; "
        "the current run and future main release are not yet final.\n"
    )


def main() -> int:
    repo = os.environ.get("GITHUB_REPOSITORY", "")
    token = os.environ.get("ACTIONS_READ_TOKEN", "")
    sha = os.environ.get("SOURCE_SHA", "")
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repo) or not re.fullmatch(r"[a-f0-9]{40}", sha) or not token:
        print("::warning::CI fan-out telemetry unavailable (repository, head SHA or read-only token missing)")
        return 0

    try:
        recent_for_commit = fetch_runs(repo, token, head_sha=sha)
        since = (datetime.now(timezone.utc) - timedelta(hours=24)).strftime("%Y-%m-%dT%H:%M:%SZ")
        daily = fetch_runs(repo, token, created=f">={since}")
    except (HTTPError, URLError, TimeoutError, ValueError, OSError) as exc:
        # Telemetry availability must not bypass the static governance gate nor
        # fail the release tests; no auth headers or secret values are printed.
        print(f"::warning::Read-only CI usage telemetry unavailable ({type(exc).__name__})")
        return 0

    runs = recent_for_commit.get("workflow_runs", [])
    failures, warnings = review_fanout(runs)
    daily_count = int(daily.get("total_count", 0))
    if daily_count > DAILY_RUN_WARNING:
        warnings.append(f"Actions volume alert: {daily_count} runs in the last 24h; inspect Billing/Actions")
    summary = (
        "### RexMee Actions CI governance\n\n"
        f"- Runs for this PR head SHA: {int(recent_for_commit.get('total_count', len(runs)))}\n"
        f"- Repo runs in last 24 hours: {daily_count} (counts, not billable minutes)\n"
        f"- Unexpected PR workflow names: {len(failures)}\n"
        "- Billing safety: keep the $0 overage budget and stop-usage setting enabled\n"
    )
    branch = os.environ.get("SOURCE_BRANCH", "")
    created = os.environ.get("PR_CREATED_AT", "")
    if branch and re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z", created):
        try:
            history, complete = branch_history(repo, token, branch, created)
            summary += history_summary(history, complete)
            if not complete:
                warnings.append("PR branch history is incomplete; inspect full Actions history before release")
            active_records = [r for r in history if r.get("name") == CANONICAL
                              and r.get("conclusion") != "skipped"]
            if len(active_records) > 1:
                warnings.append("Multiple canonical PR records in this version branch; inspect jobs, retries and cost")
        except (HTTPError, URLError, TimeoutError, ValueError, OSError, KeyError, TypeError) as exc:
            warnings.append(f"Version branch telemetry unavailable ({type(exc).__name__})")
            summary += "- PR branch history unavailable; inspect Actions before release.\n"
    else:
        summary += "- PR branch history unavailable (missing branch or creation time).\n"
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        Path(path).open("a", encoding="utf-8").write(summary)
    for warning in warnings:
        print("::warning::" + warning)
    for failure in failures:
        print("::error::" + failure)
    if not failures:
        print("PASS: read-only Actions fan-out audit")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
