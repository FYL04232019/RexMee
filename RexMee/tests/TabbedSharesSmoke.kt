import com.rexmee.app.core.*
import java.io.File
import java.util.Base64

fun main(args: Array<String>) {
    val base="https://filmy-hub.com"
    val read=SiteReadRules("/search", "main", "a.media-card", "", "a.media-card",
        ".media-card__meta", ".media-card__title", "/detail/{id}", "main", "[data-notice]",
        "a[href]", "[data-app-command]", "回复后", "登录后")
    val tabs=SiteTabbedShares("button.detail-page__pan-tab", ".detail-page__pan-tab--active",
        ".detail-page__share-links", "a.detail-page__share-link",
        ".detail-page__share-link-name", ".detail-page__share-link-time",
        ".detail-page__no-links-text", "/api/share/go/", "base64url-https")
    val options=setOf(SitePluginCapability.OPEN,SitePluginCapability.SEARCH_NAVIGATION,
        SitePluginCapability.SEARCH_RESULTS,SitePluginCapability.THREAD_INSPECT,
        SitePluginCapability.SHARE_EXTRACT)
    val spec=SitePluginSpec("filmy-hub","Filmy-Hub","0.3.0",base,null,options,
        readRules=read, searchFormRules=SiteSearchFormRules("/search",
            ".search-page__input", ".search-page__submit", "搜索"), tabbedShares=tabs)
    check(spec.tabbedShares != null)
    fun encoded(u:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(u.toByteArray())
    val q="https://pan.quark.cn/s/153ee2a183ae"
    val r=SiteShareUrlDecoder.decode(base,tabs.encodedPathPrefix,base+tabs.encodedPathPrefix+encoded(q))
    check(r.provider=="夸克网盘" && r.url==q && r.passcode==null)
    val cd="https://115cdn.com/s/swfej923h88?password=LGNB"
    val rr=SiteShareUrlDecoder.decode(base,tabs.encodedPathPrefix,base+tabs.encodedPathPrefix+encoded(cd))
    check(rr.provider=="115网盘" && rr.passcode=="LGNB")
    val relay = base + tabs.encodedPathPrefix + encoded(cd)
    val typed = spec.copy(readRules = read.copy(threadQueryVariants = setOf("type=movie", "type=tv")))
    val detail = "$base/detail/32020?type=tv"
    check(SiteShareUrlDecoder.resolveFromDetail(typed, detail, relay) == rr)
    check(SiteShareUrlDecoder.resolveFromDetail(typed, "$base/search", relay) == null)
    check(SiteShareUrlDecoder.resolveFromDetail(typed, "$detail&next=outside", relay) == null)
    check(SiteShareUrlDecoder.resolveFromDetail(typed, detail, cd) == null)
    check(SiteShareUrlDecoder.resolveFromDetail(typed, detail, relay.replace(base, "https://other.test")) == null)
    fun reject(value:String){try{SiteShareUrlDecoder.decode(base,tabs.encodedPathPrefix,value)}
        catch(_:IllegalArgumentException){return}; error("rejected? $value")}
    reject("https://filmy-hub.com.evil.test/api/share/go/"+encoded(q))
    reject(base+tabs.encodedPathPrefix+encoded("https://evil.com/s/hack"))
    reject(base+tabs.encodedPathPrefix+encoded("http://pan.quark.cn/s/abc"))
    reject(base+tabs.encodedPathPrefix+encoded("https://pan.quark.cn/s/abc?token=private"))
    reject(base+tabs.encodedPathPrefix+encoded("https://pan.quark.cn.evil.test/s/abc"))
    reject(base+tabs.encodedPathPrefix+encoded("https://115cdn.com/s/abc?password=ABCD&redirect=bad"))
    check(tabs.snapshotJs(base,read,"351694").contains(".detail-page__share-links"))
    check("document.cookie" !in tabs.snapshotJs(base,read,"351694"))
    if(args.isNotEmpty()) {
        File(args[0],"tab-snapshot.js").writeText(tabs.snapshotJs(base,read,"351694"))
        File(args[0],"tab-click.js").writeText(tabs.activateJs(base,read,"351694",1))
    }
    println("PASS: all-platform tab scan selectors and strict same-origin base64url cloud URL validation")
}
