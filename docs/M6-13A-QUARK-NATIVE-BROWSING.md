# M6-13A — Native Quark file browsing

- Version 0.6.17-m6-13a-native-browse, versionCode 54, same com.rexmee.app package, pinned permanent signing certificate and Release-only workflow.
- Quark drive detail now automatically loads a native Android file browser from the existing logged-in website session. The desktop-only website WebView remains available strictly for login/manual website usage.
- Native Android views list file names, file/folder icon, size, update date, directory path; tapping folders loads their items, Android back and the 上一级 button navigate the folder stack. Refresh and explicit 加载更多 support pagination at 50 items per request. Empty and error states are visible.
- Networking uses the proven GET-only https://drive-pc.quark.cn/1/clouddrive/file/sort with a validated directory fid and bounded page numbers; exact API-domain cookies are read only on the UI thread, sent only to the same HTTPS API hostname. Redirects disabled, response size and time limited.
- No backend server or new Android permissions. File names and cookies are kept in memory only, not persisted or logged. Stale responses cannot overwrite a changed directory screen.
- No file modifications, share transfer, download, mkdir, rename, or deletion in this milestone. Website session access is distinct from provider-approved third-party OAuth.
- The original Quark desktop-only login + mobile blacklist, two resource site plugins, search, reply, captcha, link extraction and signing workflow remain unchanged.
- GitHub CI build/lint/signature checks are separate from real-device acceptance: verify root list (previously 25 items), opening folders, returning to parent, loading more in a folder with over 50 entries, refresh, no session, and returning to other app tabs.
- Private website interfaces are not stable provider APIs. Pagination metadata and other shapes may change.
