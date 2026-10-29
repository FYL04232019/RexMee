import com.rexmee.app.core.*
import java.io.File
fun main(args:Array<String>) {
    val read=SiteReadRules("/search.htm", "ul.threadlist", "li.thread[data-tid]", "data-tid",
      ".subject a", ".subject a.badge", ".thread-author", "/thread-{id}.htm", ".message[isfirst=\"1\"]",
      ".alert-warning", "a[href]", "blockquote", "回复后", "登录后")
    val reply=SiteReplyRules("form#quick_reply_form", "select[name=\"quick_reply_message\"]", "textarea[name=\"message\"]",
      "input[name=\"vcode\"]", "img[src*=\"/GG_vcode/model/vcode.php\"]", "button[type=\"submit\"]",
      "/post-create-{id}-1.htm", "/plugin/GG_vcode/model/vcode.php", listOf("感谢分享！"))
    val dir=File(args[0]);dir.mkdirs()
    val base="https://www.hmxz.org";val id="26737"
    dir.resolve("prefill.js").writeText(reply.prefillJs(base,read,id,1))
    dir.resolve("captcha.js").writeText(reply.captchaSnapshotJs(base,read,id))
    dir.resolve("refresh.js").writeText(reply.captchaRefreshJs(base,read,id))
    dir.resolve("submit.js").writeText(reply.submitJs(base,read,id,1,"A45B"))
}
