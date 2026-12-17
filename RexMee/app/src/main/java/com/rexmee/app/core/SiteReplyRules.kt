package com.rexmee.app.core

/** M5-03: bounded user-confirmed form protocol. No untrusted plugin JavaScript. */
data class SiteReplyRules(
    val formSelector: String,
    val optionSelector: String,
    val messageSelector: String,
    val captchaInputSelector: String,
    val captchaImageSelector: String,
    val submitButtonSelector: String,
    val postPathTemplate: String,
    val captchaImagePath: String,
    val quickReplies: List<String>
) {
    init {
        listOf(formSelector, optionSelector, messageSelector, captchaInputSelector,
            captchaImageSelector, submitButtonSelector).forEach { selector ->
            require(selector.length in 2..180 && selector.none { it.isISOControl() || it == '`' || it == '\\' } &&
                !Regex("(?i)\\b(script|iframe|object|embed|style)\\b").containsMatchIn(selector)) {
                "回复表单选择器无效"
            }
        }
        val parts = postPathTemplate.split("{id}")
        require(parts.size == 2 && parts[0].matches(Regex("/[a-zA-Z0-9/_-]{1,80}")) &&
            parts[1].matches(Regex("[a-zA-Z0-9._-]{1,24}"))) { "无效回帖地址模板" }
        require(captchaImagePath.matches(Regex("/[a-zA-Z0-9/_./-]{1,150}")) &&
            !captchaImagePath.contains("..")) { "验证码图片路径无效" }
        require(quickReplies.size in 1..20 && quickReplies.distinct().size == quickReplies.size &&
            quickReplies.all { it.length in 1..120 && it.none(Char::isISOControl) }) { "网站快捷回复选项无效" }
    }

    /** URI and path validation is always performed by the host before running these scripts. */
    fun postPath(threadId: String): String {
        require(threadId.matches(Regex("[1-9][0-9]{0,11}"))) { "帖子编号无效" }
        return postPathTemplate.replace("{id}", threadId)
    }

    private fun literal(value: String): String = "'" + value.map {
        "\\u%04x".format(it.code)
    }.joinToString("") + "'"

    private fun guard(base: String, read: SiteReadRules, threadId: String): String {
        val origin = SitePluginSpec.validHttps(base)
        val expected = read.threadUrl(base, threadId)
        require(read.threadId(base, expected) == threadId) { "非法帖子 URL" }
        return "location.origin === ${literal(origin.toString().trimEnd('/'))} && location.pathname === ${literal(read.threadPathTemplate.replace("{id}", threadId))}"
    }

    private fun formCheck(threadId: String): String = """
        const form=document.querySelector(${literal(formSelector)});
        const select=form && form.querySelector(${literal(optionSelector)});
        const message=form && form.querySelector(${literal(messageSelector)});
        const code=form && form.querySelector(${literal(captchaInputSelector)});
        const button=form && form.querySelector(${literal(submitButtonSelector)});
        if (document.readyState !== 'complete') return JSON.stringify({state:'LOADING'});
        if (document.querySelector('input[type=password]')) return JSON.stringify({state:'LOGIN'});
        if (!form || !select || !message || !button || !form.isConnected ||
            !select.options || !select.options.length || select.disabled || message.disabled ||
            (!code && form.querySelector(${literal(captchaImageSelector)}))) return JSON.stringify({state:'FORM_MISSING'});
        const action=new URL(form.action,location.href);
        if (form.method.toLowerCase() !== 'post' || action.origin !== location.origin ||
            action.pathname !== ${literal(postPath(threadId))} || action.search || action.hash)
          return JSON.stringify({state:'FORM_CHANGED'});
    """.trimIndent()

    /** No option mutation, focus, event or submit during discovery. */
    fun inspectFormJs(base: String, read: SiteReadRules, threadId: String): String = """
        (function(){'use strict';
          if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
          ${formCheck(threadId)}
          return JSON.stringify({state:code?'CAPTCHA':'PLAIN'});
        })();
    """.trimIndent()

    fun prefillJs(base: String, read: SiteReadRules, threadId: String, optionIndex: Int): String {
        require(optionIndex in 1..quickReplies.size) { "快捷回复选项无效" }
        return """
          (function(){'use strict';
            if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
            ${formCheck(threadId)}
            const option=Array.from(select.options).find(o => o.value === ${literal(optionIndex.toString())});
            if (!option || option.textContent.trim() !== ${literal(quickReplies[optionIndex-1])})
              return JSON.stringify({state:'OPTION_CHANGED'});
            if (option.disabled) return JSON.stringify({state:'OPTION_CHANGED'});
            // This IS the user's choice. Never call it to discover site behavior.
            // Let the website handle both AJAX and native form submissions.
            let submitted=false;
            form.addEventListener('submit',()=>{submitted=true;},{capture:true,once:true});
            select.value=option.value;
            select.dispatchEvent(new Event('change',{bubbles:true}));
            form.scrollIntoView({block:'center',behavior:'auto'});
            return JSON.stringify({state:submitted?'SITE':message.value.trim()?'FILLED':'PENDING'});
          })();
        """.trimIndent()
    }

    fun scrollToFormJs(base: String, read: SiteReadRules, threadId: String): String = """
        (function(){'use strict';
          if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
          const form=document.querySelector(${literal(formSelector)});
          if (form) form.scrollIntoView({block:'center',behavior:'auto'});
          return JSON.stringify({state:form?'READY':'FORM_MISSING'});
        })();
    """.trimIndent()

    fun captchaSnapshotJs(base: String, read: SiteReadRules, threadId: String): String = """
        (function(){'use strict';
          if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
          const form=document.querySelector(${literal(formSelector)});
          const img=form && form.querySelector(${literal(captchaImageSelector)});
          if (!img || !img.complete || !img.naturalWidth) return JSON.stringify({state:'IMAGE_NOT_READY'});
          const url=new URL(img.src,location.href);
          if (url.origin !== location.origin || url.pathname !== ${literal(captchaImagePath)})
            return JSON.stringify({state:'INVALID_IMAGE_URL'});
          try {
            const canvas=document.createElement('canvas');
            canvas.width=img.naturalWidth; canvas.height=img.naturalHeight;
            if (!canvas.width || !canvas.height || canvas.width>1000 || canvas.height>400)
              return JSON.stringify({state:'BAD_IMAGE'});
            canvas.getContext('2d').drawImage(img,0,0);
            return JSON.stringify({state:'READY',png:canvas.toDataURL('image/png')});
          } catch(e) {return JSON.stringify({state:'IMAGE_UNAVAILABLE'});}
        })();
    """.trimIndent()

    fun captchaRefreshJs(base: String, read: SiteReadRules, threadId: String): String = """
        (function(){'use strict';
          if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
          const form=document.querySelector(${literal(formSelector)});
          const img=form && form.querySelector(${literal(captchaImageSelector)});
          if (!img) return JSON.stringify({state:'IMAGE_MISSING'});
          const url=new URL(img.src,location.href);
          if (url.origin !== location.origin || url.pathname !== ${literal(captchaImagePath)})
            return JSON.stringify({state:'INVALID_IMAGE_URL'});
          url.searchParams.set('rexmee_refresh',Date.now().toString());
          img.src=url.href;
          return JSON.stringify({state:'REFRESHING'});
        })();
    """.trimIndent()

    /** Calling this JS is only permitted from the user's native submit tap. */
    fun submitJs(base: String, read: SiteReadRules, threadId: String,
                 optionIndex: Int, captchaAnswer: String): String {
        require(optionIndex in 1..quickReplies.size) { "快捷回复选项无效" }
        require(captchaAnswer.isNotBlank() && captchaAnswer.length <= 20 &&
            captchaAnswer.none(Char::isISOControl)) { "验证码格式无效" }
        return """
          (function(){'use strict';
            if (!(${guard(base,read,threadId)})) return JSON.stringify({state:'INVALID_PAGE'});
            ${formCheck(threadId)}
            const option=Array.from(select.options).find(o => o.value === ${literal(optionIndex.toString())});
            if (!option || option.textContent.trim() !== ${literal(quickReplies[optionIndex-1])})
              return JSON.stringify({state:'OPTION_CHANGED'});
            if (select.value !== option.value || !message.value.trim())
              return JSON.stringify({state:'REPLY_NOT_READY'});
            if (!code) return JSON.stringify({state:'FORM_CHANGED'});
            code.value=${literal(captchaAnswer)};
            code.dispatchEvent(new Event('input',{bubbles:true}));
            setTimeout(function(){
              if (!form.isConnected) return;
              if (typeof form.requestSubmit === 'function') form.requestSubmit(button);
              else button.click();
            },30);
            return JSON.stringify({state:'SUBMIT_REQUESTED'});
          })();
        """.trimIndent()
    }
}
