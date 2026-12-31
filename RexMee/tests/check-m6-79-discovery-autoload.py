#!/usr/bin/env python3
"""M6-79: discover automatically paginates the existing poster wall near scroll end."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
panel = (root/'app/src/main/java/com/rexmee/app/ui/DiscoveryPanel.kt').read_text()
main = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
gradle = (root/'app/build.gradle.kts').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()
def check(label, condition):
    assert condition, label

check('uses shared real scroll',
      'private val viewport: ScrollView' in panel and
      'onBusyChanged = loadingSink(), viewport = homeScroll' in main)
check('registers scroll listener',
      'viewport.viewTreeObserver.addOnScrollChangedListener(scrollListener)' in panel)
check('removes listener on dispose',
      'observer.removeOnScrollChangedListener(scrollListener)' in panel and
      'if (scrollListenerAttached)' in panel)
check('scroll threshold',
      'val remaining = body.height - viewport.scrollY - viewport.height' in panel and
      'val reachedEnd = remaining <= dp(320)' in panel)
check('requires scrolling or short page',
      'if (reachedEnd && (userScrolled || listTooShort)) fetch()' in panel)
check('no auto retry on error',
      'if (disposed || loading || autoLoadPaused || page < 2 ||' in panel and
      'autoLoadPaused = true' in panel)
check('prevents duplicate and oversized requests',
      'if (disposed || loading || page > maxPage || page > 20) return' in panel)
check('stale response gate', 'if (!valid(id)) return@runOnUiThread' in panel)
check('category resets request and scroll',
      'ticket++' in panel and 'autoLoadPaused = false' in panel and 'resetResults()' in panel and
      'viewport.scrollTo(0, 0)' in panel)
check('same page append', 'append(uniqueTitles)' in panel)
check('queues after layout',
      'viewport.post { if (valid(id)) maybeLoadNextPage() }' in panel)
check('no success button', 
      'more.visibility = if (autoLoadPaused) View.VISIBLE else View.GONE' in panel and
      'more = ui.action("重试加载", ActionRole.ORDINARY)' in panel and
      'ui.action("加载更多"' not in panel)
check('provider empty page prevents loop',
      'autoLoadPaused = uniqueTitles.isEmpty() && page <= maxPage' in panel)
check('search and floating chrome intact',
      'launchDiscoveryResourceSearch(title)' in main and
      'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in main)
check('stable release and fixed signing',
      int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173 and
      __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle) and
      'applicationId = "com.rexmee.app"' in gradle and
      'beforeVariants(selector().withBuildType("debug"))' in gradle and
      'REXMEE_CERT_SHA256' in workflow and
      'python3 tests/check-m6-79-discovery-autoload.py' in workflow)
print('PASS M6-79: discover scroll auto-pagination, retry fallback and category isolation')
