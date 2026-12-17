package com.rexmee.app.ai

import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiPolicy
import java.net.URI
import java.net.HttpURLConnection
import org.json.JSONObject

internal object AiModels {
    fun origin(base: String): String {
        val uri = URI(base.trim())
        require(uri.scheme.equals("https", true) && uri.host != null && uri.userInfo == null &&
            uri.fragment == null && uri.query == null) { "请检查 HTTPS 地址" }
        return uri.host.lowercase() + ":" + (if (uri.port == -1) 443 else uri.port)
    }

    fun endpoint(base: String, protocol: AiApiProtocol): String {
        val host = origin(base)
        val root = base.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/messages")
        val prefix = if (URI(root).path.isEmpty() &&
            (protocol == AiApiProtocol.ANTHROPIC_MESSAGES || host == "api.openai.com:443")) "/v1" else ""
        return "$root$prefix/models".also { require(origin(it) == host) }
    }

    fun fetch(base: String, protocol: AiApiProtocol, key: String,
              open: (String) -> HttpURLConnection = { URI(it).toURL().openConnection() as HttpURLConnection }): List<String> {
        val secret = AiPolicy.apiKey(key)
        val conn = open(endpoint(base, protocol))
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 10000
            conn.readTimeout = 12000
            conn.requestMethod = "GET"
            if (protocol == AiApiProtocol.ANTHROPIC_MESSAGES) {
                conn.setRequestProperty("x-api-key", secret)
                conn.setRequestProperty("anthropic-version", "2023-06-01")
            } else conn.setRequestProperty("Authorization", "Bearer $secret")
            check(conn.responseCode in 200..299)
            val raw = conn.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        check(length + count <= 2097152)
                        append(buffer, 0, count)
                    }
                }
            }
            val data = JSONObject(raw).getJSONArray("data")
            return (0 until data.length()).mapNotNull { i ->
                val id = data.optJSONObject(i)?.opt("id") as? String ?: return@mapNotNull null
                runCatching { AiPolicy.model(id) }.getOrNull()
            }.distinct().also { check(it.isNotEmpty()) }
        } finally { conn.disconnect() }
    }
}
