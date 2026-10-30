package com.rexmee.app.storage

import android.content.Context
import org.json.JSONObject

/** Credentials from a future provider-approved OAuth exchange; never accepts website cookies. */
data class QuarkOAuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long
)

/** Keystore-encrypted at rest; no Android backup and no plaintext token logs. */
class QuarkOAuthCredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee_quark_api_oauth_v1", Context.MODE_PRIVATE)
    private val vault = CredentialVault()
    private val key = "oauth_blob"

    /** Call only after a real, approved Quark OAuth code/token exchange has succeeded. */
    fun saveFromProviderExchange(tokens: QuarkOAuthTokens) {
        require(tokens.accessToken.isNotBlank() && tokens.accessToken.length <= 8192)
        require(tokens.refreshToken == null || tokens.refreshToken.length <= 8192)
        require(tokens.expiresAtMillis > System.currentTimeMillis())
        val json = JSONObject()
            .put("v", 1)
            .put("accessToken", tokens.accessToken)
            .put("refreshToken", tokens.refreshToken)
            .put("expiresAtMillis", tokens.expiresAtMillis)
        val encrypted = vault.encrypt(json.toString())
        check(prefs.edit().putString(key, encrypted).commit()) { "无法保存授权凭证" }
    }

    /** An encrypted token being present is NOT proof of a live, authorized file API. */
    fun loadForProviderVerification(): QuarkOAuthTokens? {
        val encrypted = prefs.getString(key, null) ?: return null
        return try {
            val json = JSONObject(vault.decrypt(encrypted))
            require(json.getInt("v") == 1)
            val token = json.getString("accessToken")
            require(token.isNotBlank() && token.length <= 8192)
            val refresh = json.optString("refreshToken").takeIf { it.isNotBlank() && it != "null" }
            require(refresh == null || refresh.length <= 8192)
            QuarkOAuthTokens(token, refresh, json.getLong("expiresAtMillis"))
        } catch (_: Exception) {
            // Unreadable or tampered credentials are not authorization evidence.
            clearLocal()
            null
        }
    }

    /** Local removal only; upstream OAuth revocation requires a supported provider API. */
    fun clearLocal() {
        check(prefs.edit().remove(key).commit()) { "无法清除本地授权凭证" }
    }
}
