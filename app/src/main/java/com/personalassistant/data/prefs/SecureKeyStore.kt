package com.personalassistant.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Stores API keys ONLY inside EncryptedSharedPreferences
 * (AES-256-GCM, key held in the Android Keystore). Keys are:
 *  - never stored in plain text,
 *  - never logged,
 *  - excluded from cloud backup (see res/xml/backup_rules.xml),
 *  - only attached to outgoing requests at runtime.
 * Multiple keys per provider are supported (key rotation / load balancing).
 */
class SecureKeyStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "secure_keys",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val gson = Gson()
    private val listType = object : TypeToken<List<String>>() {}.type

    /** All saved keys for a provider (empty list if none). */
    fun getKeys(providerId: String): List<String> {
        val raw = prefs.getString(KEY_PREFIX + providerId, null) ?: return emptyList()
        return try {
            gson.fromJson(raw, listType) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Adds a key (no duplicates). */
    fun addKey(providerId: String, apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) return
        val current = getKeys(providerId).toMutableList()
        if (!current.contains(trimmed)) {
            current.add(trimmed)
            save(providerId, current)
        }
    }

    fun removeKey(providerId: String, apiKey: String) {
        val current = getKeys(providerId).toMutableList()
        current.remove(apiKey)
        save(providerId, current)
    }

    fun moveKey(providerId: String, from: Int, to: Int) {
        val keys = getKeys(providerId).toMutableList()
        if (from !in keys.indices || to !in keys.indices || from == to) return
        val item = keys.removeAt(from)
        keys.add(to, item)
        save(providerId, keys)
    }

    fun clearProvider(providerId: String) {
        prefs.edit().remove(KEY_PREFIX + providerId).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    fun getBraveSearchKey(): String = prefs.getString("brave_search_api_key", "").orEmpty()

    fun setBraveSearchKey(key: String) { prefs.edit().putString("brave_search_api_key", key.trim()).apply() }

    fun removeBraveSearchKey() { prefs.edit().remove("brave_search_api_key").apply() }

    /** Provider ids that have at least one saved key. */
    fun configuredProviderIds(): Set<String> =
        prefs.all.keys
            .filter { it.startsWith(KEY_PREFIX) }
            .map { it.removePrefix(KEY_PREFIX) }
            .filter { getKeys(it).isNotEmpty() }
            .toSet()

    private fun save(providerId: String, keys: List<String>) {
        prefs.edit().putString(KEY_PREFIX + providerId, gson.toJson(keys)).apply()
    }

    companion object {
        private const val KEY_PREFIX = "keys_"
    }
}
