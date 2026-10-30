package com.rexmee.app.core

import java.net.URI

/** M5-02: restricted, read-only DOM description. Plugin packages never supply executable JS. */
data class SiteReadRules(
    val searchPath: String,
    val listSelector: String,
    val rowSelector: String,
    val idAttribute: String,
    val titleLinkSelector: String,
    val tagSelector: String,
    val authorSelector: String,
    val threadPathTemplate: String,
    val firstPostSelector: String,
    val warningSelector: String,
    val linkSelector: String,
    val commandSelector: String,
    val replyWarning: String,
    val loginWarning: String,
    val titleTextSelector: String? = null
) {
    init {
        require(searchPath.matches(Regex("/[a-zA-Z0-9/_-]{1,100}(?:\\.[a-zA-Z0-9]{1,8})?"))) { "无效搜索路径" }
        // Validate literal {id} by splitting into a path prefix and file extension.
        // Do not compile a regexp containing escaped braces: Android's ICU regex
        // engine rejects the older pattern, even though desktop Java accepts it.
        val parts = threadPathTemplate.split("{id}")
        require(parts.size == 2 &&
            parts[0].matches(Regex("/[a-zA-Z0-9/_-]*")) &&
            (parts[1].isEmpty() || parts[1].matches(Regex("\\.[a-zA-Z0-9]{1,8}")))) { "无效帖子路径模板" }
        require(idAttribute.isEmpty() || idAttribute.matches(Regex("data-[a-z][a-z0-9-]{0,35}"))) { "帖子编号属性无效" }
        listOf(listSelector, rowSelector, titleLinkSelector, tagSelector, authorSelector,
            firstPostSelector, warningSelector, linkSelector, commandSelector).forEach { selector ->
            require(selector.length in 1..220 && selector.none { it.isISOControl() || it == '`' || it == '\\' } &&
                !Regex("(?i)\\b(script|input|textarea|iframe|form|select|style|object|embed)\\b").containsMatchIn(selector)) {
                "解析选择器无效或涉及表单/脚本"
            }
        }
        titleTextSelector?.let { selector ->
            require(selector.length in 1..150 && selector.none { it.isISOControl() || it == '`' || it == '\\' } &&
                !Regex("(?i)\\b(script|iframe|form|input|textarea)\\b").containsMatchIn(selector)) {
                "结果标题选择器无效"
            }
        }
        listOf(replyWarning, loginWarning).forEach {
            require(it.length in 2..70 && it.none(Char::isISOControl)) { "提示词无效" }
        }
    }

    fun threadUrl(base: String, id: String): String {
        require(id.matches(Regex("[1-9][0-9]{0,11}"))) { "帖子编号无效" }
        return base.trimEnd('/') + threadPathTemplate.replace("{id}", id)
    }
    fun threadId(base: String, raw: String?): String? {
        val uri = try { URI(raw ?: return null) } catch (_: Exception) { return null }
        val origin = SitePluginSpec.validHttps(base)
        if (!uri.scheme.equals("https", true) || !uri.host.equals(origin.host, true) ||
            uri.port != -1 || uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        val pieces = threadPathTemplate.split("{id}")
        val path = uri.path ?: return null
        if (!path.startsWith(pieces[0]) || !path.endsWith(pieces[1])) return null
        val id = path.removePrefix(pieces[0]).removeSuffix(pieces[1])
        return id.takeIf { it.matches(Regex("[1-9][0-9]{0,11}")) && threadUrl(base, it) == raw }
    }
    fun validatedThreadUrl(base: String, id: String, raw: String): String {
        val expected = threadUrl(base, id)
        require(raw == expected) { "插件结果中的帖子地址与编号不一致" }
        return expected
    }
    fun isSearchPage(base: String, raw: String?): Boolean {
        val uri = try { URI(raw ?: return false) } catch (_: Exception) { return false }
        val origin = SitePluginSpec.validHttps(base)
        return uri.scheme.equals("https", true) && uri.host.equals(origin.host, true) &&
            uri.port == -1 && uri.userInfo == null && uri.path == searchPath
    }

    /** All interpolated strings become JSON-style JavaScript string constants, never source code. */
    private fun js(value: String): String = buildString {
        append('"')
        value.forEach { c -> when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '<' -> append("\\u003c")
            '>' -> append("\\u003e")
            '&' -> append("\\u0026")
            else -> if (c.code < 0x20 || c == '\u2028' || c == '\u2029')
                append("\\u%04x".format(c.code)) else append(c)
        } }
        append('"')
    }

    fun searchScript(base: String): String {
        val origin = base.trimEnd('/')
        return """
        (function() {
          'use strict';
          if (location.origin !== ${js(origin)} || location.pathname !== ${js(searchPath)})
            return JSON.stringify({state:'UNRECOGNIZED',items:[]});
          try {
            const list = document.querySelector(${js(listSelector)});
            if (!list) return JSON.stringify({state:'UNRECOGNIZED',items:[]});
            const items = Array.from(list.querySelectorAll(${js(rowSelector)})).slice(0,50).map(function(row){
              const link = ((typeof row.matches === 'function' && row.matches(${js(titleLinkSelector)})) ? row :
                row.querySelector(${js(titleLinkSelector)}));
              if (!link) return null;
              const href = link.href || '';
              const prefix = ${js(threadPathTemplate.substringBefore("{id}"))};
              const suffix = ${js(threadPathTemplate.substringAfter("{id}"))};
              let parsed;
              try { parsed = new URL(href); } catch(_) { return null; }
              if (parsed.origin !== ${js(origin)} || parsed.search || parsed.hash ||
                  !parsed.pathname.startsWith(prefix) || !parsed.pathname.endsWith(suffix)) return null;
              const fromPath = parsed.pathname.slice(prefix.length,
                parsed.pathname.length - suffix.length);
              const id = ${js(idAttribute)} ? (row.getAttribute(${js(idAttribute)}) || '') : fromPath;
              if (!/^[1-9][0-9]{0,11}${'$'}/.test(id) || id !== fromPath) return null;
              const titleNode = ${js(titleTextSelector ?: titleLinkSelector)} === ${js(titleLinkSelector)} ? link : row.querySelector(${js(titleTextSelector ?: titleLinkSelector)});
              const title = ((titleNode && titleNode.textContent) || link.textContent || '').trim();
              const tags = Array.from(row.querySelectorAll(${js(tagSelector)})).map(function(a){
                return (a.textContent || '').trim();
              }).filter(Boolean).slice(0,12);
              const author = row.querySelector(${js(authorSelector)});
              return {id:id,title:title,url:href,tags:tags,
                author:((author && author.textContent) || '').trim().replace(/\s+/g,' ').slice(0,40)};
            }).filter(Boolean);
            return JSON.stringify({state:'RESULTS',items:items});
          } catch(e) { return JSON.stringify({state:'UNRECOGNIZED',items:[]}); }
        })();
        """.trimIndent()
    }

    /** Check the first post for reply restrictions before extracting anything. */
    fun replyGateScript(base: String): String {
        val origin = base.trimEnd('/')
        val prefix = threadPathTemplate.substringBefore("{id}")
        val suffix = threadPathTemplate.substringAfter("{id}")
        return """
        (function() {
          'use strict';
          const path = location.pathname;
          if (location.origin !== ${js(origin)} || location.search || location.hash ||
              !path.startsWith(${js(prefix)}) || !path.endsWith(${js(suffix)}))
            return JSON.stringify({state:'UNRECOGNIZED'});
          const id = path.slice(${prefix.length}, path.length-${suffix.length});
          if (!/^[1-9][0-9]{0,11}${'
        val origin = base.trimEnd('/')
        val prefix = threadPathTemplate.substringBefore("{id}")
        val suffix = threadPathTemplate.substringAfter("{id}")
        return """
        (function() {
          'use strict';
          const path = location.pathname;
          if (location.origin !== ${js(origin)} || !path.startsWith(${js(prefix)}) ||
              !path.endsWith(${js(suffix)}))
            return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
          const id = path.slice(${prefix.length}, path.length-${suffix.length});
          if (!/^[1-9][0-9]{0,11}${'$'}/.test(id))
            return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
          try {
            const body = document.querySelector(${js(firstPostSelector)});
            if (!body) return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
            const visible = function(el) {
              if (!el || !el.isConnected || el.closest('[hidden],[aria-hidden="true"]')) return false;
              const css = window.getComputedStyle(el);
              return css.display !== 'none' && css.visibility !== 'hidden' && el.getClientRects().length > 0;
            };
            const warning = Array.from(body.querySelectorAll(${js(warningSelector)}))
              .filter(visible).map(function(el){return el.innerText || '';}).join(' ');
            const anchors = Array.from(body.querySelectorAll(${js(linkSelector)}))
              .filter(visible).map(function(el){return el.href || '';});
            const text = body.innerText || '';
            const plain = text.match(/https:\/\/pan\.quark\.cn\/s\/[A-Za-z0-9]+(?:\?pwd=[A-Za-z0-9]+)?/g) || [];
            const links = Array.from(new Set(anchors.concat(plain)))
              .filter(function(s){return /^https:\/\/pan\.quark\.cn\/s\/[A-Za-z0-9]+(?:[?#]|${'$'})/.test(s);}).slice(0,5);
            // A labelled access code belongs to this share only when both are unique.
            // Do not guess pairings for multi-link posts; never read other posts.
            const codes = Array.from(new Set(Array.from(text.matchAll(
              /(?:提取码|访问码)\s*[:：]?\s*([A-Za-z0-9]{4,8})(?![A-Za-z0-9])/g
            )).map(function(match){return match[1];})));
            const passcode = links.length === 1 && codes.length === 1 ? codes[0] : '';
            const commands = Array.from(new Set(Array.from(body.querySelectorAll(${js(commandSelector)}))
              .filter(visible).map(function(el){return (el.innerText||'').trim().replace(/\s+/g,' ');})
              .filter(function(s){return s.length>=20 && s.length<=500 && /夸克/.test(s) &&
                /\/~[A-Za-z0-9]{6,64}~:\//.test(s) && /(复制|口令|打开)/.test(s);}))).slice(0,5);
            const state = (links.length || commands.length) ? 'LINK_AVAILABLE' :
              warning.includes(${js(replyWarning)}) ? 'REPLY_REQUIRED' :
              warning.includes(${js(loginWarning)}) ? 'LOGIN_REQUIRED' : 'NO_LINK_VISIBLE';
            return JSON.stringify({state:state,links:links,shareTexts:commands,passcode:passcode});
          } catch(e){return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});}
        })();
        """.trimIndent()
    }
}
}/.test(id))
            return JSON.stringify({state:'UNRECOGNIZED'});
          try {
            const body = document.querySelector(${js(firstPostSelector)});
            if (!body) return JSON.stringify({state:'UNRECOGNIZED'});
            const visible = function(el) {
              if (!el || !el.isConnected || el.closest('[hidden],[aria-hidden="true"]')) return false;
              const css = window.getComputedStyle(el);
              return css.display !== 'none' && css.visibility !== 'hidden' && el.getClientRects().length > 0;
            };
            const warning = Array.from(body.querySelectorAll(${js(warningSelector)}))
              .filter(visible).map(el => el.innerText || '').join(' ');
            if (warning.includes(${js(replyWarning)}))
              return JSON.stringify({state:'REPLY_REQUIRED'});
            if (warning.includes(${js(loginWarning)}))
              return JSON.stringify({state:'LOGIN_REQUIRED'});
            return JSON.stringify({state:'CLEAR'});
          } catch(_) { return JSON.stringify({state:'UNRECOGNIZED'}); }
        })();
        """.trimIndent()
    }

    fun threadScript(base: String): String {
        val origin = base.trimEnd('/')
        val prefix = threadPathTemplate.substringBefore("{id}")
        val suffix = threadPathTemplate.substringAfter("{id}")
        return """
        (function() {
          'use strict';
          const path = location.pathname;
          if (location.origin !== ${js(origin)} || !path.startsWith(${js(prefix)}) ||
              !path.endsWith(${js(suffix)}))
            return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
          const id = path.slice(${prefix.length}, path.length-${suffix.length});
          if (!/^[1-9][0-9]{0,11}${'$'}/.test(id))
            return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
          try {
            const body = document.querySelector(${js(firstPostSelector)});
            if (!body) return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});
            const visible = function(el) {
              if (!el || !el.isConnected || el.closest('[hidden],[aria-hidden="true"]')) return false;
              const css = window.getComputedStyle(el);
              return css.display !== 'none' && css.visibility !== 'hidden' && el.getClientRects().length > 0;
            };
            const warning = Array.from(body.querySelectorAll(${js(warningSelector)}))
              .filter(visible).map(function(el){return el.innerText || '';}).join(' ');
            // Fail closed if a restriction appears between gate and extraction.
            if (warning.includes(${js(replyWarning)}))
              return JSON.stringify({state:'REPLY_REQUIRED',links:[],shareTexts:[]});
            if (warning.includes(${js(loginWarning)}))
              return JSON.stringify({state:'LOGIN_REQUIRED',links:[],shareTexts:[]});
            const anchors = Array.from(body.querySelectorAll(${js(linkSelector)}))
              .filter(visible).map(function(el){return el.href || '';});
            const text = body.innerText || '';
            const plain = text.match(/https:\/\/pan\.quark\.cn\/s\/[A-Za-z0-9]+(?:\?pwd=[A-Za-z0-9]+)?/g) || [];
            const links = Array.from(new Set(anchors.concat(plain)))
              .filter(function(s){return /^https:\/\/pan\.quark\.cn\/s\/[A-Za-z0-9]+(?:[?#]|${'$'})/.test(s);}).slice(0,5);
            // A labelled access code belongs to this share only when both are unique.
            // Do not guess pairings for multi-link posts; never read other posts.
            const codes = Array.from(new Set(Array.from(text.matchAll(
              /(?:提取码|访问码)\s*[:：]?\s*([A-Za-z0-9]{4,8})(?![A-Za-z0-9])/g
            )).map(function(match){return match[1];})));
            const passcode = links.length === 1 && codes.length === 1 ? codes[0] : '';
            const commands = Array.from(new Set(Array.from(body.querySelectorAll(${js(commandSelector)}))
              .filter(visible).map(function(el){return (el.innerText||'').trim().replace(/\s+/g,' ');})
              .filter(function(s){return s.length>=20 && s.length<=500 && /夸克/.test(s) &&
                /\/~[A-Za-z0-9]{6,64}~:\//.test(s) && /(复制|口令|打开)/.test(s);}))).slice(0,5);
            const state = (links.length || commands.length) ? 'LINK_AVAILABLE' : 'NO_LINK_VISIBLE';
            return JSON.stringify({state:state,links:links,shareTexts:commands,passcode:passcode});
          } catch(e){return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});}
        })();
        """.trimIndent()
    }
}
