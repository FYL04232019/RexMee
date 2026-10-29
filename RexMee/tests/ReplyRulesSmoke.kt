import com.rexmee.app.core.*

fun main() {
    fun rejected(call: () -> Unit) { try { call() } catch (_: IllegalArgumentException) { return }; error("Invalid action was accepted") }
    val read=SiteReadRules("/search.htm", "ul.threadlist", "li.thread[data-tid]", "data-tid",
        ".subject a", ".subject a.badge", ".thread-author", "/thread-{id}.htm",
        ".message[isfirst=\"1\"]", ".alert-warning", "a[href]", "blockquote",
        "回复后", "登录后")
    val reply=SiteReplyRules("form#quick_reply_form", "select[name=\"quick_reply_message\"]",
        "textarea[name=\"message\"]", "input[name=\"vcode\"]", "img[src*=\"vcode.php\"]",
        "button[type=\"submit\"]", "/post-create-{id}-1.htm", "/plugin/GG_vcode/model/vcode.php",
        listOf("感谢分享！", "感谢楼主分享"))
    val url="https://www.hmxz.org"
    check(reply.postPath("26737")=="/post-create-26737-1.htm")
    check(reply.prefillJs(url,read,"26737",1).contains("OPTION_CHANGED"))
    check(reply.captchaSnapshotJs(url,read,"26737").contains("canvas.toDataURL"))
    check(reply.captchaRefreshJs(url,read,"26737").contains("INVALID_IMAGE_URL"))
    check(reply.scrollToFormJs(url,read,"26737").contains("form.scrollIntoView"))
    val js=reply.submitJs(url,read,"26737",1,"A9b3")
    check(js.contains("SUBMIT_REQUESTED") && js.contains("requestSubmit(button)"))
    check(js.contains("action.origin !== location.origin") && js.contains("form.method.toLowerCase()"))
    rejected {reply.submitJs(url,read,"26737",1,"")}
    rejected {reply.submitJs(url,read,"26737",1,"bad\ncode")}
    rejected {reply.prefillJs(url,read,"26737",3)}
    rejected {reply.prefillJs(url,read,"26737;evil",1)}
    rejected {reply.prefillJs("http://example.org",read,"26737",1)}
    rejected {reply.postPath("../../evil")}
    rejected { reply.copy(postPathTemplate="/post-{id}/../../escape") }
    rejected { reply.copy(quickReplies=listOf("")) }
    rejected { reply.copy(formSelector="script") }
    rejected { reply.copy(captchaImagePath="/../secret") }
    val capabilities=setOf(SitePluginCapability.OPEN, SitePluginCapability.SEARCH_NAVIGATION,
        SitePluginCapability.SEARCH_RESULTS, SitePluginCapability.THREAD_INSPECT,
        SitePluginCapability.SHARE_EXTRACT, SitePluginCapability.QUICK_REPLY)
    val spec=SitePluginSpec("test-site","Test","1.2.0", "https://www.hmxz.org",
        "https://www.hmxz.org/search.htm?q={query}", capabilities, readRules=read, replyRules=reply)
    check(spec.replyRules?.quickReplies?.size==2)
    rejected {spec.copy(replyRules=null)}
    rejected {spec.copy(capabilities=capabilities-SitePluginCapability.QUICK_REPLY)}
    rejected {spec.copy(readRules=null)}
    println("PASS: M5-03 site reply protocol, form/captcha validations and explicit-submit guards")
}
