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
    val titleTextSelector: String? = null,
    val threadQueryVariants: Set<String> = emptySet(),
    val searchLoginSelector: String? = null,
    val searchLoginPath: String? = null,
    val searchEmptyText: String? = null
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
        require(threadQueryVariants.size <= 8 &&
            threadQueryVariants.all { it.matches(Regex("[a-z][a-z0-9_]{0,23}=[a-zA-Z0-9_-]{1,32}")) }) {
            "详情查询参数无效"
        }
        require((searchLoginSelector == null) == (searchLoginPath == null) &&
            (searchLoginPath == null || searchLoginPath.matches(Regex("/[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+)*")))) {
            "搜索登录路径无效"
        }
        require(searchEmptyText == null || searchEmptyText.length in 2..70 &&
            searchEmptyText.none(Char::isISOControl)) { "搜索空结果提示无效" }
        listOf(listSelector, rowSelector, titleLinkSelector, tagSelector, authorSelector,
            firstPostSelector, warningSelector, linkSelector, commandSelector,
            searchLoginSelector).filterNotNull().forEach { selector ->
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
        val number = id.substringBefore('~')
        val query = id.substringAfter('~', "")
        require(number.matches(Regex("[1-9][0-9]{0,11}")) &&
            (id == number || query in threadQueryVariants)) { "帖子编号无效" }
        val path = base.trimEnd('/') + threadPathTemplate.replace("{id}", number)
        return if (query.isEmpty()) path else "$path?$query"
    }
    fun threadId(base: String, raw: String?): String? {
        val uri = try { URI(raw ?: return null) } catch (_: Exception) { return null }
        val origin = SitePluginSpec.validHttps(base)
        if (!uri.scheme.equals("https", true) || !uri.host.equals(origin.host, true) ||
            uri.port != -1 || uri.userInfo != null || uri.rawFragment != null) return null
        val pieces = threadPathTemplate.split("{id}")
        val path = uri.path ?: return null
        if (!path.startsWith(pieces[0]) || !path.endsWith(pieces[1])) return null
        val number = path.removePrefix(pieces[0]).removeSuffix(pieces[1])
        if (!number.matches(Regex("[1-9][0-9]{0,11}"))) return null
        val query = uri.rawQuery
        if (query != null && query !in threadQueryVariants) return null
        val id = if (query == null) number else "$number~$query"
        return id.takeIf { threadUrl(base, it) == raw }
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

    private fun threadQueriesJs(): String =
        (listOf("") + threadQueryVariants.map { "?$it" })
            .joinToString(prefix = "[", postfix = "]", transform = ::js)

    fun searchScript(base: String): String {
        val origin = base.trimEnd('/')
        return """
        (function() {
          'use strict';
          if (location.origin !== ${js(origin)} || location.pathname !== ${js(searchPath)})
            return JSON.stringify({state:'UNRECOGNIZED',items:[]});
          try {
            const loginSelector = ${js(searchLoginSelector.orEmpty())};
            if (loginSelector && Array.from(document.querySelectorAll(loginSelector)).some(el => {
              const css = window.getComputedStyle(el);
              return el.getClientRects().length > 0 && css.display !== 'none' &&
                css.visibility !== 'hidden' && (el.innerText || '').includes(${js(loginWarning)});
            })) return JSON.stringify({state:'LOGIN_REQUIRED',items:[]});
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
              if (parsed.origin !== ${js(origin)} || !${threadQueriesJs()}.includes(parsed.search) || parsed.hash ||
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
              return {id:parsed.search ? id+'~'+parsed.search.slice(1) : id,title:title,url:href,tags:tags,
                author:((author && author.textContent) || '').trim().replace(/\s+/g,' ').slice(0,40)};
            }).filter(Boolean);
            const emptyText = ${js(searchEmptyText.orEmpty())};
            const empty = items.length === 0 && emptyText && (list.innerText || '').includes(emptyText);
            return JSON.stringify({state:empty ? 'EMPTY' : 'RESULTS',items:items});
          } catch(e) { return JSON.stringify({state:'UNRECOGNIZED',items:[]}); }
        })();
        """.trimIndent()
    }

    /** Read-only gate; never expose link, code or tab data before verifying unlock. */
    fun replyGateScript(base: String): String {
        val origin = base.trimEnd('/')
        val prefix = threadPathTemplate.substringBefore("{id}")
        val suffix = threadPathTemplate.substringAfter("{id}")
        return """
        (function() {
          'use strict';
          const path = location.pathname;
          if (location.origin !== ${js(origin)} || !${threadQueriesJs()}.includes(location.search || '') || location.hash ||
              !path.startsWith(${js(prefix)}) || !path.endsWith(${js(suffix)}))
            return JSON.stringify({state:'UNRECOGNIZED'});
          const id = path.slice(${prefix.length}, path.length-${suffix.length});
          if (!/^[1-9][0-9]{0,11}${'$'}/.test(id))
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
          if (location.origin !== ${js(origin)} || !${threadQueriesJs()}.includes(location.search || '') ||
              location.hash || !path.startsWith(${js(prefix)}) ||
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
            // Defensive recheck: never parse shares from a newly locked DOM.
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
            // Extract structured records in DOM order. A title, share and access
            // code belong to their local group, never to a different resource.
            const allowedLinks = new Set(links);
            const allowedCommands = new Set(commands);
            const entries = [];
            const seen = new Set();
            let title = '';
            let pendingLink = null;
            const titleLike = function(value) {
              return value.length >= 8 && value.length <= 240 &&
                !/^(?:链接|提取码|访问码|复制整段|您好|◎|IMDb|简介|剧情)/.test(value) &&
                !/https?:\/\//.test(value) &&
                /(?:19|20)[0-9]{2}|(?:720|1080|2160)p|BluRay|Remux|WEB[- .]?DL|x26[45]|4K|HDR|S[0-9]{2}E[0-9]{2}/i.test(value);
            };
            const blocks = Array.from(body.querySelectorAll('p,h2,h3,h4,h5,blockquote,.alert'));
            blocks.filter(function(block) {
              // A blockquote/alert can wrap a paragraph carrying the same
              // URL. Consume only the outermost matching block to prevent
              // the inner paragraph from clearing the pending access code.
              return visible(block) &&
                !(block.parentElement && block.parentElement.closest('blockquote,.alert'));
            }).forEach(function(block) {
              const visibleText = (block.innerText || '').trim();
              if (/^(?:P|H[2-5])$/.test(block.tagName) &&
                  !block.querySelector('a[href]') && titleLike(visibleText)) {
                title = visibleText.replace(/\s+/g, ' ');
                pendingLink = null;
                return;
              }
              const childAnchors = Array.from(block.querySelectorAll(${js(linkSelector)}))
                .filter(visible).map(function(el){return el.href || '';});
              const inlineUrls = visibleText.match(/https:\/\/pan\.quark\.cn\/s\/[A-Za-z0-9]+(?:\?pwd=[A-Za-z0-9]+)?/g) || [];
              const found = Array.from(new Set(childAnchors.concat(inlineUrls)))
                .filter(function(url){return allowedLinks.has(url);});
              const added = [];
              found.forEach(function(url) {
                const key = 'url\u0000' + title + '\u0000' + url;
                if (seen.has(key)) return;
                seen.add(key);
                const entry = {kind:'url',title:title,raw:url,passcode:''};
                entries.push(entry);
                added.push(entry);
              });
              if (added.length === 1) pendingLink = added[0];
              else if (found.length > 0) pendingLink = null;
              const localCodes = Array.from(new Set(Array.from(visibleText.matchAll(
                /(?:提取码|访问码)\s*[:：]?\s*([A-Za-z0-9]{4,8})(?![A-Za-z0-9])/g
              )).map(function(match){return match[1];})));
              // A code after a single share, before the next resource title,
              // belongs to that share. No cross-resource or multi-link guessing.
              if (localCodes.length === 1 && pendingLink && !pendingLink.passcode) {
                pendingLink.passcode = localCodes[0];
                pendingLink = null;
              }
              const command = visibleText.replace(/\s+/g, ' ');
              if (block.matches(${js(commandSelector)}) && allowedCommands.has(command)) {
                const key = 'app\u0000' + title + '\u0000' + command;
                if (!seen.has(key)) {
                  entries.push({kind:'app',title:title,raw:command,passcode:''});
                  seen.add(key);
                }
                pendingLink = null;
              }
            });
            // Retain all vetted values if a site uses unusual markup. Such items
            // have no invented title or password.
            links.forEach(function(url) {
              if (!entries.some(function(e){return e.kind === 'url' && e.raw === url;}))
                entries.push({kind:'url',title:'',raw:url,passcode:''});
            });
            commands.forEach(function(command) {
              if (!entries.some(function(e){return e.kind === 'app' && e.raw === command;}))
                entries.push({kind:'app',title:'',raw:command,passcode:''});
            });
            const state = (links.length || commands.length) ? 'LINK_AVAILABLE' : 'NO_LINK_VISIBLE';
            return JSON.stringify({state:state,links:links,shareTexts:commands,passcode:passcode,
              entries:entries.slice(0,10)});
          } catch(e){return JSON.stringify({state:'UNRECOGNIZED',links:[],shareTexts:[]});}
        })();
        """.trimIndent()
    }
}
