package com.rexmee.app.storage

import android.content.Context

/** Optional TMDB Read Access Token; encrypted with existing Android Keystore vault. */
class DiscoverySettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee.discovery.v1", Context.MODE_PRIVATE)
    private val vault = CredentialVault()

    fun configured(): Boolean = !prefs.getString("tmdb_token_encrypted", "").isNullOrBlank()

    fun token(): String {
        val encrypted = prefs.getString("tmdb_token_encrypted", "") ?: ""
        if (encrypted.isBlank()) throw IllegalStateException("尚未设置 TMDB 读取令牌")
        return try { vault.decrypt(encrypted) }
        catch (_: Exception) { throw IllegalStateException("无法读取 TMDB 令牌，请重新配置") }
    }

    fun save(token: String) {
        val value = token.trim()
        require(value.isNotBlank() && value.length <= 4096 &&
            value.none { it == '\r' || it == '\n' }) { "读取令牌格式无效" }
        check(prefs.edit().putString("tmdb_token_encrypted", vault.encrypt(value)).commit()) {
            "TMDB 配置保存失败"
        }
    }

    fun clear() {
        check(prefs.edit().remove("tmdb_token_encrypted").commit()) { "清除失败" }
    }
}
