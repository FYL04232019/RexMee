package com.rexmee.app.core

/** Schema v4: explicit user-initiated site search, no user-supplied JavaScript. */
data class SiteSearchFormRules(
    val pagePath: String,
    val inputSelector: String,
    val buttonSelector: String,
    val buttonText: String
) {
    init {
        require(pagePath.matches(Regex("/[a-zA-Z0-9/_-]{1,100}(?:\\.[a-zA-Z0-9]{1,8})?"))) { "搜索页路径无效" }
        listOf(inputSelector, buttonSelector).forEach { selector ->
            require(selector.length in 1..160 && selector.none { it.isISOControl() || it == '`' || it == '\\' } &&
                !Regex("(?i)\\b(script|iframe|style|object|embed|textarea|password)\\b").containsMatchIn(selector)) {
                "搜索表单选择器无效"
            }
        }
        require(buttonText.length in 1..20 && buttonText.none(Char::isISOControl)) { "搜索按钮文字无效" }
    }
    private fun js(value: String): String = buildString {
        append('"')
        value.forEach { c -> when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '<' -> append("\\u003c")
            '>' -> append("\\u003e")
            '&' -> append("\\u0026")
            else -> if (c.code < 32 || c == '\u2028' || c == '\u2029')
                append("\\u%04x".format(c.code)) else append(c)
        } }
        append('"')
    }
    fun searchScript(base: String, keyword: String, readRules: SiteReadRules? = null): String {
        val url = SitePluginSpec.validHttps(base)
        val clean = keyword.trim()
        require(clean.isNotEmpty() && clean.length <= 80 && clean.none(Char::isISOControl)) { "搜索词无效" }
        return """
        (function(){
          'use strict';
          if(location.origin !== ${js(url.toString().trimEnd('/'))} || location.pathname !== ${js(pagePath)})
            return JSON.stringify({state:'WRONG_PAGE'});
          try {
            const input = document.querySelector(${js(inputSelector)});
            const visible = function(el) {return el && el.isConnected && !el.disabled &&
              el.getClientRects().length > 0 && !el.closest('[hidden],[aria-hidden="true"]');};
            const buttons = Array.from(document.querySelectorAll(${js(buttonSelector)}))
              .filter(el => el.tagName === 'BUTTON' && visible(el) && (el.textContent||'').trim() === ${js(buttonText)});
            if(!visible(input) || buttons.length !== 1 || input.tagName !== 'INPUT' ||
               !['text','search',''].includes(input.type))
              return JSON.stringify({state:'FORM_NOT_FOUND'});
            const initial = ${readRules?.searchScript(base) ?: "null"};
            const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;
            setter.call(input, ${js(clean)});
            input.dispatchEvent(new Event('input',{bubbles:true}));
            input.dispatchEvent(new Event('change',{bubbles:true}));
            buttons[0].click(); // only after RexMee's user explicitly pressed Search
            return JSON.stringify({state:'SEARCH_REQUESTED',initial:initial});
          } catch(_) {return JSON.stringify({state:'FORM_NOT_FOUND'});}
        })();
        """.trimIndent()
    }
}
