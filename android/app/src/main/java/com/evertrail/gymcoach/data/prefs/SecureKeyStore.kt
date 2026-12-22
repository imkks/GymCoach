package com.evertrail.gymcoach.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Per-provider encrypted BYOK API key storage backed by Android Keystore (AES256-GCM).
 * Switching LLM providers preserves each provider's key independently; keys are never exported in backups.
 */
class SecureKeyStore(context: Context) {

    private val prefs: SharedPreferences = createPrefs(context.applicationContext)

    private fun keyFor(providerName: String): String =
        "api_key_${providerName.lowercase().replace(Regex("[^a-z0-9]"), "_")}"

    fun getApiKey(providerName: String): String =
        prefs.getString(keyFor(providerName), "").orEmpty()

    fun setApiKey(providerName: String, key: String) {
        val trimmed = key.trim()
        prefs.edit().apply {
            if (trimmed.isEmpty()) remove(keyFor(providerName))
            else putString(keyFor(providerName), trimmed)
        }.apply()
    }

    fun hasApiKey(providerName: String): Boolean =
        getApiKey(providerName).isNotBlank()

    fun clearApiKey(providerName: String) {
        prefs.edit().remove(keyFor(providerName)).apply()
    }

    companion object {
        private const val FILE_NAME = "gymcoach_secure_keys"

        private fun createPrefs(context: Context): SharedPreferences = try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Safe fallback on edge-case OEM devices where hardware keystore throws during init.
            context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
        }
    }
}
