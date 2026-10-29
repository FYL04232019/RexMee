package com.rexmee.app.core

import java.net.URI

/** Only user/assistant text is supported; source and drive operations remain unavailable. */
data class AiMessage(val role: String, val content: String) {
    init {
        require(role == "user" || role == "assistant")
        require(content.isNotBlank())
    }
}

enum class AiApiProtocol { OPENAI_CHAT, ANTHROPIC_MESSAGES }

/** Non-secret configuration; profile credentials live in Android Keystore-encrypted preferences. */
data class AiProfile(val id: String, val name: String, val protocol: AiApiProtocol, val baseUrl: String, val model: String)

object AiPolicy {
    const val DEFAULT_MODEL = "deepseek-chat"
    const val DEFAULT_BASE_URL = "https://api.deepseek.com"
    fun model(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.matches(Regex("[a-zA-Z0-9._:/+\\-]{1,128}"))) { "模型 ID 格式不正确" }
        return trimmed
    }
    fun apiKey(raw: String): String {
        val value = raw.trim()
        require(value.length in 8..512 && !value.any { it.isWhitespace() || it.isISOControl() }) { "请输入有效的 API Key" }
        return value
    }
    fun prompt(raw: String): String {
        val value = raw.trim()
        require(value.isNotEmpty()) { "请输入消息" }
        require(value.length <= 3000) { "单条消息不能超过 3000 字" }
        return value
    }
    fun context(history: List<AiMessage>): List<AiMessage> = history.takeLast(16)

    fun name(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.length in 1..40 && trimmed.none { it.isISOControl() }) { "配置名称须为 1–40 字" }
        return trimmed
    }

    /** Accept base URLs or full API paths. Do not silently send a key to an HTTP or embedded-userinfo URL. */
    fun baseUrl(raw: String): String {
        val value = raw.trim().removeSuffix("/")
        require(value.length in 12..500) { "请填写 HTTPS API 地址" }
        val uri = try { URI(value) } catch (_: Exception) { throw IllegalArgumentException("API 地址无效") }
        val host = uri.host?.lowercase() ?: throw IllegalArgumentException("API 地址缺少有效域名")
        require(uri.scheme.equals("https", true) && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "仅支持不含账号、查询参数和片段的 HTTPS 地址"
        }
        require(host.contains('.') && !host.matches(Regex("[0-9.]+")) && host != "localhost" &&
            host.split('.').all { it.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) }) {
            "请填写 HTTPS 域名，不支持本地地址或 IP"
        }
        require(uri.port == -1 || uri.port in 1..65535) { "API 端口不正确" }
        require(!value.any { it.isWhitespace() || it.isISOControl() }) { "API 地址不能包含空格" }
        require(uri.rawPath.orEmpty().split('/').none { it == ".." || it == "." }) { "API 路径不正确" }
        return value
    }

    fun endpoint(base: String, protocol: AiApiProtocol): String {
        val normalized = baseUrl(base)
        val path = URI(normalized).path.orEmpty()
        val suffix = when (protocol) {
            AiApiProtocol.OPENAI_CHAT -> "/chat/completions"
            AiApiProtocol.ANTHROPIC_MESSAGES -> "/v1/messages"
        }
        if (path.endsWith(suffix)) return normalized
        if (protocol == AiApiProtocol.ANTHROPIC_MESSAGES && path.endsWith("/v1")) return normalized + "/messages"
        return normalized + suffix
    }

    fun profile(id: String, rawName: String, protocol: AiApiProtocol, rawBaseUrl: String, rawModel: String): AiProfile {
        require(id.matches(Regex("[a-f0-9-]{36}"))) { "配置 ID 不正确" }
        return AiProfile(id, name(rawName), protocol, baseUrl(rawBaseUrl), model(rawModel))
    }
}

/** SSE parser supports data lines, optional event names, CRLF, and blank-line delimiters. */
data class AiSseEvent(val type: String, val data: String)

class AiSseEventParser {
    private val data = mutableListOf<String>()
    private var eventType = "message"
    fun line(raw: String): AiSseEvent? {
        val value = raw.removeSuffix("\r")
        if (value.isEmpty()) return flush()
        if (value.startsWith("data:")) data.add(value.substring(5).removePrefix(" "))
        if (value.startsWith("event:")) eventType = value.substring(6).trim()
        return null
    }
    fun flush(): AiSseEvent? {
        if (data.isEmpty()) { eventType = "message"; return null }
        val event = AiSseEvent(eventType, data.joinToString("\n"))
        data.clear()
        eventType = "message"
        return event
    }
}

/** Compatibility parser retained for existing AI-01 smoke tests. */
class AiSseParser {
    private val parser = AiSseEventParser()
    fun line(raw: String): String? = parser.line(raw)?.data
    fun flush(): String? = parser.flush()?.data
}
