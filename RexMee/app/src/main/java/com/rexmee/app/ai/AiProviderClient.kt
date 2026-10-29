package com.rexmee.app.ai

import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiMessage
import com.rexmee.app.core.AiPolicy
import com.rexmee.app.core.AiProfile
import com.rexmee.app.core.AiSseEvent
import com.rexmee.app.core.AiSseEventParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** Direct BYOK HTTPS. No redirection or logging of secrets, prompts or responses. */
class AiProviderClient {
    interface Callback {
        fun onChunk(text: String)
        fun onSuccess(text: String)
        fun onError(message: String)
        fun onCancelled()
    }

    @Volatile private var stopped = false
    @Volatile private var current: HttpURLConnection? = null
    @Volatile private var worker: Thread? = null

    @Synchronized fun start(profile: AiProfile, key: String, messages: List<AiMessage>, test: Boolean, callback: Callback) {
        check(worker == null) { "AI 请求仍在运行" }
        val valid = AiPolicy.profile(profile.id, profile.name, profile.protocol, profile.baseUrl, profile.model)
        val secret = AiPolicy.apiKey(key)
        check(messages.isNotEmpty())
        stopped = false
        val thread = Thread {
            try {
                val response = request(valid, secret, messages, test, callback)
                if (stopped) callback.onCancelled() else callback.onSuccess(response)
            } catch (e: Exception) {
                if (stopped) callback.onCancelled() else callback.onError(errorLabel(e))
            } finally {
                current?.disconnect()
                current = null
                synchronized(this) { worker = null }
            }
        }.apply { name = "rexmee-ai-request"; isDaemon = true }
        worker = thread
        thread.start()
    }

    fun cancel() {
        stopped = true
        current?.disconnect()
        worker?.interrupt()
    }

    private fun request(p: AiProfile, key: String, messages: List<AiMessage>, test: Boolean, cb: Callback): String {
        val conn = URL(AiPolicy.endpoint(p.baseUrl, p.protocol)).openConnection() as HttpURLConnection
        current = conn
        conn.requestMethod = "POST"
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15000
        conn.readTimeout = 90000
        conn.doOutput = true
        conn.useCaches = false
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("Accept", if (test) "application/json" else "text/event-stream")
        when (p.protocol) {
            AiApiProtocol.OPENAI_CHAT -> conn.setRequestProperty("Authorization", "Bearer $key")
            AiApiProtocol.ANTHROPIC_MESSAGES -> {
                conn.setRequestProperty("x-api-key", key)
                conn.setRequestProperty("anthropic-version", "2023-06-01")
            }
        }
        val items = JSONArray()
        messages.forEach { items.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val body = JSONObject().put("model", p.model).put("stream", !test)
            .put("max_tokens", if (test) 48 else 1200).put("messages", items)
        if (stopped) throw IOException("cancelled")
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (stopped) throw IOException("cancelled")
        val code = conn.responseCode
        if (code !in 200..299) throw AiHttpException(code)
        if (test) {
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val response = JSONObject(raw)
            val answer = when (p.protocol) {
                AiApiProtocol.OPENAI_CHAT -> response.optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("message")?.optString("content", "") ?: ""
                AiApiProtocol.ANTHROPIC_MESSAGES -> {
                    val chunks = response.optJSONArray("content")
                    (0 until (chunks?.length() ?: 0)).joinToString("") { i ->
                        chunks?.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text", "") ?: ""
                    }
                }
            }
            if (answer.isBlank()) throw IOException("empty_answer")
            return answer
        }
        val output = StringBuilder()
        val parser = AiSseEventParser()
        var finished = false
        fun process(evt: AiSseEvent?) {
            if (evt == null) return
            if (evt.data == "[DONE]") { if (p.protocol == AiApiProtocol.OPENAI_CHAT) finished = true; return }
            val json = try { JSONObject(evt.data) } catch (_: Exception) { throw IOException("invalid_stream") }
            if (evt.type == "error" || json.has("error")) throw IOException("stream_error")
            val piece = when (p.protocol) {
                AiApiProtocol.OPENAI_CHAT -> json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.optString("content", "") ?: ""
                AiApiProtocol.ANTHROPIC_MESSAGES -> {
                    if (evt.type == "message_stop" || json.optString("type") == "message_stop") finished = true
                    val delta = json.optJSONObject("delta")
                    if ((evt.type == "content_block_delta" || json.optString("type") == "content_block_delta") &&
                        delta?.optString("type") == "text_delta") delta.optString("text", "") else ""
                }
            }
            if (piece.isNotEmpty() && piece != "null") {
                if (output.length + piece.length > 120000) throw IOException("response_too_long")
                output.append(piece)
                if (!stopped) cb.onChunk(piece)
            }
        }
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
            while (!stopped) {
                val line = input.readLine() ?: break
                process(parser.line(line))
                if (finished) break
            }
            if (!finished && !stopped) process(parser.flush())
        }
        if (stopped) throw IOException("cancelled")
        if (!finished) throw IOException("stream_incomplete")
        if (output.isBlank()) throw IOException("empty_answer")
        return output.toString()
    }

    private class AiHttpException(val status: Int) : IOException()
    private fun errorLabel(e: Exception): String = when (e) {
        is AiHttpException -> when (e.status) {
            400, 422 -> "请求格式或模型不受支持（HTTP ${e.status}）"
            401, 403 -> "API Key 无效或无访问权限（HTTP ${e.status}）"
            402 -> "API 余额不足（HTTP 402）"
            404 -> "API 路径或模型不存在（HTTP 404），请检查 Base URL 与协议"
            429 -> "请求频率或额度受限（HTTP 429）"
            500, 502, 503, 504 -> "模型服务暂时不可用（HTTP ${e.status}）"
            in 300..399 -> "服务器重定向已被拒绝，API Key 未发送至跳转目标（HTTP ${e.status}）"
            else -> "模型请求失败（HTTP ${e.status}）"
        }
        is SocketTimeoutException -> "连接或响应超时，请检查网络后重试"
        is java.net.UnknownHostException -> "无法解析 API 域名，请检查网络"
        is javax.net.ssl.SSLException -> "TLS 安全连接失败，已拒绝不安全连接"
        else -> when (e.message) {
            "empty_answer" -> "模型未返回可显示的文字"
            "stream_incomplete" -> "流式响应提前结束，本次回答不完整"
            "invalid_stream", "stream_error" -> "模型返回异常的流式数据"
            "response_too_long" -> "模型回复超过客户端长度限制"
            else -> "请求失败，请检查网络、协议、模型名称或稍后重试"
        }
    }
}
