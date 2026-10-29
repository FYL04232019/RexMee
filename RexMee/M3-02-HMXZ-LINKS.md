# RexMee M3-02 — Hmxz visible links and user-confirmed quick replies

## Evidence

Two supplied MHTML snapshots from `hmxz.org` were inspected. The public search
results include IDs 26737, 23749, 22880. On thread 26737 the first-post
`.message[isfirst="1"]` contains a visible `alert-warning` saying reply is
required. The live-website snapshot does **not** contain a usable Quark share URL.
The captured `#quick_reply_form` posts to
`https://www.hmxz.org/post-create-26737-1.htm`, has a
`select[name=quick_reply_message]` with nine numeric choices, a
`textarea[name=message]`, a `vcode` CAPTCHA input and site-owned submit control.

## Supported workflow

1. Search on the website via RexMee's existing logged-in WebView session.
2. Each native result card exposes `快捷回复 · 选择网站提供的回复内容` when no link has
   been extracted. The picker shows **the nine actual choices** recorded in the
   provided forum snapshot.
3. After a user chooses a phrase, RexMee opens the target thread and checks its
   *live* form host, POST action, numeric choice and exact choice text. Only if
   these match is the phrase prefilled in the real site form.
4. The user sees the website, enters its CAPTCHA as needed and clicks its native
   `回帖` button. RexMee never auto-submits the POST, never solves CAPTCHA and
   never copies passwords, cookies or hidden resources.
5. While the selected thread is open, RexMee checks the currently visible
   first-post content after page loads and periodically during the reply flow.
   If a valid Quark share URL becomes visible, the native card is updated and
   RexMee returns to results. An explicit `已回帖 → 刷新帖子并提取链接` control
   remains available if the site requires a manual reload or a delayed reply.
6. The user can choose/copy a visible link; *no import/transfer is claimed*.

## Security / limits

- Only the exact `https://www.hmxz.org/thread-ID.htm` page and an exact
  same-origin `/post-create-ID-1.htm` form are accepted for prefill.
- Reply selection is user-driven. If the site changes the menu, the form isn't
  recognized, a CAPTCHA fails or a reply is not accepted, the app reports the
  limitation and the user can use the original site UI directly.
- No synthetic review, repeated posting or site access-control bypass.
- Validated share URLs only (`https://pan.quark.cn/s/...`); obtained from visibly
  accessible first-post content only. The checked results are held in memory.
- This is only the first source adapter. Drive login and transfer are not built.

## Local checks

- Pure Kotlin core smoke tests: PASS.
- Chromium on user-provided MHT fixtures: PASS for search result extraction,
  `REPLY_REQUIRED`, nine quick-reply choices, form prefill and CAPTCHA untouched.
- Android Release CI build and real logged-in human reply: **NOT YET VERIFIED**.
- Existing package ID, icon and fixed-signature GitHub workflow are unchanged.
