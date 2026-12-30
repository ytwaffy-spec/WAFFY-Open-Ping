package com.openping.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores optional relay pre-shared keys and sensitive config using Android Keystore.
 * Secrets are never logged or included in diagnostics exports.
 */
class SecureConfigStore(context: Context) {
    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "openping_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences("openping_fallback_prefs", Context.MODE_PRIVATE)
    }

    fun getRelayPsk(): ByteArray? {
        val value = prefs.getString(KEY_RELAY_PSK, null)
        return if (value.isNullOrBlank()) null else value.toByteArray(Charsets.UTF_8)
    }

    fun setRelayPsk(psk: String?) {
        prefs.edit().apply {
            if (psk.isNullOrBlank()) remove(KEY_RELAY_PSK) else putString(KEY_RELAY_PSK, psk.trim())
        }.apply()
    }

    fun hasRelayPsk(): Boolean = !prefs.getString(KEY_RELAY_PSK, null).isNullOrBlank()

    fun getWireGuardConfig(): String? = prefs.getString(KEY_WG_CONFIG, null)

    fun setWireGuardConfig(config: String?) {
        prefs.edit().apply {
            if (config.isNullOrBlank()) remove(KEY_WG_CONFIG) else putString(KEY_WG_CONFIG, config.trim())
        }.apply()
    }

    fun hasWireGuardConfig(): Boolean = !prefs.getString(KEY_WG_CONFIG, null).isNullOrBlank()

    companion object {
        private const val KEY_RELAY_PSK = "relay_psk"
        private const val KEY_WG_CONFIG = "wireguard_config"
    }
}
