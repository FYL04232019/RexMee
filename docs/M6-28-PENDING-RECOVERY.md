# RexMee M6-28 / v0.6.54 — Visible Media pending-write recovery

## Observed issue

After a user successfully created \`/Media/Movies\` on Quark Drive via the \`mkdir_root\` operation, the next \`mkdir_work\` proposal was displayed, but tapping the blue "确认单部电影下一步整理" did nothing.

Code review found a reproducible interface defect: \`MediaMaintenancePanel.refresh()\` sets \`execute.isEnabled = false\` while a persisted \`QuarkMediaMaintainer.hasPending()\` ticket is present, but \`flatActionButton\` retained an unchanged blue visual regardless of enabled state. The preview always computes a possible next \`mkdir_work\` even when the previous action still needs GET reconciliation. Hence a button may appear actionable and be silent. The screenshot alone does not establish whether the persisted ticket is present on that device; this release also adds clear feedback for other disabled/busy states.

## Change

- Display the pending operation type and exact cloud target immediately next to the Media action, not just in a distant status line.
- A pending ticket changes the primary action to **"上一步未决 · 点此只读核实"**; clicking it opens an explanation and enables a **GET-only verification** call. It does not submit another POST.
- Controls with no permissible action are visibly dimmed (alpha 0.42) instead of remaining bright blue.
- After an actual operation, display a local progress indicator and an explicit result modal (success, prior-action not verified, or no request submitted). Each confirmed operation remains **one** cloud mutation.
- Create Folder operations allow two short GET-only verification retries after the single POST to tolerate a directory-list freshness lag. A failed verification retains the durable anti-repeat pending ticket.
- Label planned operations individually: create Movies root, create movie folder, move video file, rename video file. The confirmation description says exactly which file and directory are and are not changed.

## Boundary

The intended standard remains \`/Media/Movies/Movie (Year) {tmdb-ID}\` and the existing TMDB confirmation, sidecar block and real Move-by-FID semantics remain in place. No files are automatically moved, renamed or deleted; no folder moves or cloud copies. The user can still choose the old "只读核实未决 Media 整理" option as an independent recovery action.

## Real-device acceptance

1. Install signed v0.6.54 in place without clearing app data. Open Organize.
2. If the previous \`mkdir_root\` result still has a pending ticket, the primary button must explicitly say pending and provide a GET-only action. The older blue but disabled silent button must not persist.
3. Use the GET-only action **once**. If it proves the existing \`/Media/Movies\` directory, the pending ticket clears. If it cannot prove the operation, the ticket remains and further writes must stay blocked. Never repeat POST.
4. Re-scan Media and select Ne Zha again. Confirm the current step is \`mkdir_work\`, targeting the expected \`/Media/Movies/哪吒之魔童降世 (2019) {tmdb-615453}\` directory.
5. Tap "确认创建电影作品目录", read the operation-specific confirmation and approve only if no pending ticket remains. A visible result dialog must appear with a GET verification result.
6. Only after verified mkdir_work and a fresh scan is the subsequent one-file Move available.

The build and CI do not have access to the user's Quark account and cannot establish actual on-device verification. Use an expendable movie for later real Move testing.
