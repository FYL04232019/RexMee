# M6-13B — Quark native share preview and confirmed save (unofficial PC web session)

Version: 0.6.22-m6-13b-share-transfer / versionCode 59, package com.rexmee.app, permanent Release signature.

## Features
- Source detail: each genuine \`https://pan.quark.cn/s/...\` link offers "预览分享并转存至夸克"; App share commands are not treated as URLs. Existing copy/share/reply/CAPTCHA flow stays unchanged.
- Quark drive overflow: "转存夸克分享链接" opens native URL input, with optional passcode.
- User-driven preview: retrieve share stoken and directory listing with native file-type Material Symbols; browse share folders and load further pages (50/page); explicitly select one item.
- Target picker: browse and select an existing **readable** Quark destination folder (including root), using the established read-only file/sort interface. No folder creation.
- Only after item selection, target selection and explicit Android confirmation does RexMee submit **one** save POST. No background transfer, no implicit selection, no automatic POST retry.
- Poll task status up to 18 times (800ms between pending results); status 2 is not alone treated as a confirmed end-to-end save. The app re-reads destination directory and requires a match to an ID returned by the completed provider task. Missing IDs, huge directories beyond bounded scan, unconfirmed responses or network failures return "未核实", **not success**.
- Explicitly no delete/move/rename/download, no server, no uploading credentials to third parties, no new Android permissions.
- Only \`drive-pc.quark.cn\` is accepted as an API request hostname, with \`HttpsURLConnection\` redirects disabled, cookies obtained from WebView CookieManager only for that same host, bounded response size and timeouts. The desktop-only website login blacklist remains in place.
- This uses **unofficial Quark website endpoints**. Availability and stability are not guaranteed. The app intentionally does not present them as provider-approved third-party OAuth authorization.
- Verification by GitHub Release compile/lint/sign is independent of real-device testing. Test a real share link (including protected shares), root and subfolder picker, transfer confirmation, task completion, and destination re-read on the signed APK. Do not supply account cookies/logs to development.

## External protocol references (community-maintained, not official contracts)
- https://github.com/zhaocongqi/clouddrive-auto-save/blob/main/docs/quark_apis.md
- https://github.com/zsshq/quark-auto-save

Known boundary: source share tokens and task response structures can change. A task ID alone is not proof that content was saved. Large folders, duplicate names, absent provider saved IDs and provider rejection are treated as unverified.
