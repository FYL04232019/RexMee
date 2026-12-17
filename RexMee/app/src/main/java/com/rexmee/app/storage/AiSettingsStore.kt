package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.ai.AiModels
import com.rexmee.app.core.AiApiProtocol
import com.rexmee.app.core.AiPolicy
import com.rexmee.app.core.AiProfile
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Profile metadata + per-profile Android Keystore encrypted keys. Not backed up. */
class AiSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee.ai02", Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("rexmee.ai01", Context.MODE_PRIVATE)
    private val vault = CredentialVault()

    init { migrateAi01() }

    @Synchronized private fun migrateAi01() {
        if (prefs.contains("profiles")) return
        if (!legacy.contains("model") && !legacy.contains("key_encrypted")) {
            check(prefs.edit().putString("profiles", "[]").commit())
            return
        }
        val model = try { AiPolicy.model(legacy.getString("model", AiPolicy.DEFAULT_MODEL) ?: AiPolicy.DEFAULT_MODEL) }
            catch (_: Exception) { AiPolicy.DEFAULT_MODEL }
        val id = UUID.randomUUID().toString()
        val profile = AiPolicy.profile(id, "DeepSeek", AiApiProtocol.OPENAI_CHAT, AiPolicy.DEFAULT_BASE_URL, model)
        val editor = prefs.edit().putString("profiles", JSONArray().put(toJson(profile)).toString()).putString("active", id)
        val encrypted = legacy.getString("key_encrypted", null)
        if (!encrypted.isNullOrBlank()) editor.putString("key.$id", encrypted)
        check(editor.commit()) { "AI 设置初始化失败" }
        // Retain AI-01 preferences for rollback; encryption alias stays identical.
    }

    private fun toJson(p: AiProfile): JSONObject = JSONObject().put("id", p.id).put("name", p.name)
        .put("protocol", p.protocol.name).put("baseUrl", p.baseUrl).put("model", p.model)

    @Synchronized fun profiles(): List<AiProfile> {
        val array = JSONArray(prefs.getString("profiles", "[]") ?: "[]")
        return (0 until array.length()).map { i ->
            val j = array.getJSONObject(i)
            AiPolicy.profile(j.getString("id"), j.getString("name"), AiApiProtocol.valueOf(j.getString("protocol")),
                j.getString("baseUrl"), j.getString("model"))
        }
    }

    @Synchronized fun active(): AiProfile {
        val items = profiles()
        return items.find { it.id == prefs.getString("active", "") }
            ?: throw IllegalStateException("请先添加 AI API 配置")
    }

    @Synchronized fun selected(profile: AiProfile): List<String> {
        val raw = prefs.getString("models.${profile.id}", null) ?: return listOf(profile.model)
        val data = JSONArray(raw)
        return (0 until data.length()).map { data.getString(it) }
    }

    @Synchronized fun hasKey(profile: AiProfile): Boolean = !prefs.getString("key.${profile.id}", "").isNullOrBlank()

    @Synchronized fun key(profile: AiProfile): String {
        require(profiles().any { it.id == profile.id }) { "AI 配置不存在" }
        val encrypted = prefs.getString("key.${profile.id}", "") ?: ""
        require(encrypted.isNotBlank()) { "请先为 ${profile.name} 设置 API Key" }
        return try { AiPolicy.apiKey(vault.decrypt(encrypted)) }
        catch (_: Exception) { throw IllegalStateException("无法读取加密密钥，请重新保存") }
    }

    /** newKey blank: preserve existing key on edit; leave a new profile without one. */
    @Synchronized fun save(id: String?, name: String, protocol: AiApiProtocol, baseUrl: String, model: String, newKey: String,
                           models: List<String>? = null): AiProfile {
        val items = profiles()
        val actualId = id ?: UUID.randomUUID().toString()
        require(id == null || items.any { it.id == id }) { "要编辑的配置已不存在" }
        require(id != null || items.size < 20) { "最多保存 20 个 AI 配置" }
        val profile = AiPolicy.profile(actualId, name, protocol, baseUrl, model)
        val previous = items.find { it.id == actualId }
        if (previous != null && newKey.isBlank() && hasKey(previous)) {
            require(AiModels.origin(previous.baseUrl) == AiModels.origin(profile.baseUrl)) {
                "更换域名或端口后请重新输入 API Key"
            }
        }
        val choices = (models ?: (listOf(profile.model) + previous?.let { selected(it) }.orEmpty()))
            .map { AiPolicy.model(it) }.distinct()
        require(profile.model in choices) { "请先选择模型" }
        val encrypted = if (newKey.isBlank()) null else vault.encrypt(AiPolicy.apiKey(newKey))
        val updated = if (id == null) items + profile else items.map { if (it.id == id) profile else it }
        val array = JSONArray().apply { updated.forEach { put(toJson(it)) } }
        val editor = prefs.edit().putString("profiles", array.toString())
        editor.putString("models.$actualId", JSONArray(choices).toString())
        if (encrypted != null) editor.putString("key.$actualId", encrypted)
        if (id == null && updated.size == 1) editor.putString("active", actualId)
        check(editor.commit()) { "AI 配置保存失败" }
        return profile
    }

    @Synchronized fun select(id: String, model: String? = null) {
        val items = profiles()
        val item = items.first { it.id == id }
        val choice = model ?: item.model
        require(choice in selected(item))
        val active = AiPolicy.profile(id, item.name, item.protocol, item.baseUrl, choice)
        val array = JSONArray().apply { items.forEach { put(toJson(if (it.id == id) active else it)) } }
        check(prefs.edit().putString("profiles", array.toString()).putString("active", id).commit()) { "切换失败" }
    }

    @Synchronized fun removeKey(id: String) {
        require(profiles().any { it.id == id }) { "AI 配置不存在" }
        check(prefs.edit().remove("key.$id").commit()) { "密钥删除失败" }
    }

    @Synchronized fun remove(id: String) {
        val before = profiles()
        require(before.any { it.id == id }) { "AI 配置不存在" }
        val remain = before.filterNot { it.id == id }
        val editor = prefs.edit().putString("profiles", JSONArray().apply { remain.forEach { put(toJson(it)) } }.toString())
            .remove("models.$id").remove("key.$id")
        if (prefs.getString("active", "") == id) editor.putString("active", "")
        check(editor.commit()) { "删除配置失败" }
    }
}
