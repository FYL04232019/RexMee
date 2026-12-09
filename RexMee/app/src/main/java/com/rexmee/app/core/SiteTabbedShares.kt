package com.rexmee.app.core

import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Base64

/** Declarative read-only multi-provider tabs, no external plugin JavaScript. */
data class SiteTabbedShares(
    val tabSelector: String,
    val activeTabSelector: String,
    val listSelector: String,
    val itemSelector: String,
    val nameSelector: String,
    val dateSelector: String,
    val emptySelector: String,
    val encodedPathPrefix: String,
    val encoding: String
) {
    init {
        listOf(tabSelector, activeTabSelector, listSelector, itemSelector,
            nameSelector, dateSelector, emptySelector).forEach { s ->
            require(s.length in 1..150 && s.none { it.isISOControl() || it == '`' || it == '\\' } &&
                !Regex("(?i)\\b(script|iframe|form|input|textarea|object|embed|style)\\b").containsMatchIn(s)) {
                "网盘标签解析选择器无效"
            }
        }
        require(encodedPathPrefix.matches(Regex("/[a-zA-Z0-9/_-]{2,80}/"))) { "编码跳转前缀无效" }
        require(encoding == "base64url-https") { "未知网盘分享地址编码" }
    }

    private fun js(value: String): String = buildString {
        append('"')
        value.forEach { c -> when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '<' -> append("\\u003c")
            '>' -> append("\\u003e")
            '&' -> append("\\u0026")
            else -> if (c.code < 0x20 || c == '\u2028' || c == '\u2029') append("\\u%04x".format(c.code)) else append(c)
        } }
        append('"')
    }

    /** Snapshot never clicks links. A page must have exactly the declared same-origin detail path. */
    fun snapshotJs(base: String, read: SiteReadRules, id: String): String = """
        (function(){
          'use strict';
          if(location.origin !== ${js(base.trimEnd('/'))} || location.pathname + (location.search || '') !== ${js(read.threadUrl(base,id).removePrefix(base.trimEnd('/')))} || location.hash)
            return JSON.stringify({state:'WRONG_PAGE'});
          try {
            const tabs = Array.from(document.querySelectorAll(${js(tabSelector)})).slice(0,9);
            if (!tabs.length || tabs.length > 8 || tabs.some(t => t.tagName !== 'BUTTON'))
              return JSON.stringify({state:'UNRECOGNIZED'});
            const active = tabs.findIndex(t => t.matches(${js(activeTabSelector)}));
            if(active < 0) return JSON.stringify({state:'PENDING',tabs:tabs.map(t=>(t.textContent||'').trim().slice(0,48))});
            const names = tabs.map(t=>(t.textContent||'').trim().replace(/\s+/g,' ').slice(0,48));
            const list = document.querySelector(${js(listSelector)});
            const items = list ? Array.from(list.querySelectorAll(${js(itemSelector)})).slice(0,25).map(function(a){
              let url;
              try { url = new URL(a.href); } catch(_) { return null; }
              if (url.origin !== ${js(base.trimEnd('/'))} || !url.pathname.startsWith(${js(encodedPathPrefix)}) ||
                  url.search || url.hash || !/^[A-Za-z0-9_-]{12,1200}$/.test(url.pathname.slice(${encodedPathPrefix.length}))) return null;
              const name = a.querySelector(${js(nameSelector)});
              const date = a.querySelector(${js(dateSelector)});
              return {href:url.href,name:((name&&name.textContent)||'').trim().slice(0,180),
                date:((date&&date.textContent)||'').trim().slice(0,40)};
            }).filter(Boolean) : [];
            const empty = document.querySelector(${js(emptySelector)});
            const state = items.length ? 'FOUND' : empty ? 'EMPTY' : 'PENDING';
            return JSON.stringify({state:state,tabs:names,active:active,items:items});
          } catch(_){return JSON.stringify({state:'UNRECOGNIZED'});}
        })();
    """.trimIndent()

    /** Only clicks an actual button from the declared tab set on the current detail page. */
    fun activateJs(base: String, read: SiteReadRules, id: String, index: Int): String {
        require(index in 0..7) { "平台序号超出范围" }
        return """
        (function(){
          'use strict';
          if(location.origin !== ${js(base.trimEnd('/'))} || location.pathname + (location.search || '') !== ${js(read.threadUrl(base,id).removePrefix(base.trimEnd('/')))} || location.hash)
            return JSON.stringify({state:'WRONG_PAGE'});
          try {
            const tabs=Array.from(document.querySelectorAll(${js(tabSelector)}));
            if(tabs.length<1 || tabs.length>8) return JSON.stringify({state:'UNRECOGNIZED'});
            const tab=tabs[$index];
            if(!tab || tab.tagName!=='BUTTON' || tab.disabled) return JSON.stringify({state:'UNRECOGNIZED'});
            if(tab.matches(${js(activeTabSelector)})) return JSON.stringify({state:'ALREADY_ACTIVE'});
            tab.click();
            return JSON.stringify({state:'CLICK_REQUESTED'});
          } catch(_){return JSON.stringify({state:'UNRECOGNIZED'});}
        })();
        """.trimIndent()
    }
}

/** Decode only observed same-origin Base64URL links and strict known cloud share origins. */
object SiteShareUrlDecoder {
    data class Resolved(val provider: String, val url: String, val passcode: String?)

    fun resolveFromDetail(plugin: SitePluginSpec, pageUrl: String, linkUrl: String): Resolved? {
        val shares = plugin.tabbedShares ?: return null
        if (SitePluginCapability.SHARE_EXTRACT !in plugin.capabilities ||
            plugin.readRules?.threadId(plugin.baseUrl, pageUrl) == null) return null
        return try {
            decode(plugin.baseUrl, shares.encodedPathPrefix, linkUrl)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun decode(siteOrigin: String, prefix: String, raw: String): Resolved {
        val source = try { URI(raw) } catch (_: Exception) { throw IllegalArgumentException("无效站内跳转地址") }
        val origin = SitePluginSpec.validHttps(siteOrigin)
        require(source.scheme == "https" && source.host.equals(origin.host,true) && source.port == -1 &&
            source.userInfo == null && source.rawQuery == null && source.rawFragment == null &&
            (source.rawPath ?: "").startsWith(prefix)) { "站内跳转地址来源不匹配" }
        val token = source.rawPath.removePrefix(prefix)
        require(token.matches(Regex("[A-Za-z0-9_-]{12,1200}"))) { "编码链接内容无效" }
        val decoded = try {
            val bytes = Base64.getUrlDecoder().decode(token)
            require(bytes.size in 10..850 && bytes.none { it == 0.toByte() })
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) { throw IllegalArgumentException("分享链接解码失败") }
        val dest = try { URI(decoded) } catch (_: Exception) { throw IllegalArgumentException("解码后的地址无效") }
        require(dest.scheme.equals("https",true) && dest.userInfo == null && dest.port == -1 &&
            dest.rawFragment == null && (dest.rawPath ?: "").length <= 160 && (dest.rawQuery ?: "").length <= 100) {
            "分享链接不符合安全规则"
        }
        val host = dest.host.orEmpty().lowercase()
        val provider = when {
            host == "pan.quark.cn" && dest.path.matches(Regex("/s/[A-Za-z0-9]+")) -> "夸克网盘"
            host == "115cdn.com" && dest.path.matches(Regex("/s/[A-Za-z0-9]+")) -> "115网盘"
            else -> throw IllegalArgumentException("不支持的分享目标域名")
        }
        val query = dest.rawQuery.orEmpty().split('&').filter { it.isNotBlank() }
        require(query.all { it.substringBefore('=') in setOf("pwd", "password") &&
            it.substringAfter('=', "").matches(Regex("[A-Za-z0-9]{1,16}")) }) { "分享链接包含未知查询参数" }
        val code = query.firstOrNull { it.startsWith("pwd=") || it.startsWith("password=") }?.substringAfter('=')
        return Resolved(provider, dest.toASCIIString(), code)
    }
}
