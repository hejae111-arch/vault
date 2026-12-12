package com.example.util

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "mike_vault_prefs")

enum class ThemeMode(val key: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class TextSizePreset(val label: String, val scale: Float) {
    SMALL("Small", 0.90f),
    NORMAL("Normal", 1.00f),
    LARGE("Large", 1.15f),
    EXTRA_LARGE("XL", 1.30f);

    companion object {
        fun fromScale(value: Float): TextSizePreset =
            entries.minByOrNull { kotlin.math.abs(it.scale - value) } ?: NORMAL
    }
}

class PreferencesManager(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val languageKey = stringPreferencesKey("language_code")
    private val consentKey = booleanPreferencesKey("local_consent_accepted")
    private val tourCompletedKey = booleanPreferencesKey("first_launch_tour_completed")
    private val textScaleKey = floatPreferencesKey("ui_text_scale")
    private val recentSearchesKey = stringPreferencesKey("recent_searches_delimited")
    private val notifiedPendingKey = stringPreferencesKey("notified_pending_keys")
    private val lastConnectedAccountKey = stringPreferencesKey("last_connected_account_id")

    private val separator = "\u001F"

    val themeMode: Flow<ThemeMode> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> ThemeMode.fromKey(prefs[themeKey]) }

    val languageCode: Flow<String> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[languageKey] ?: "auto" }

    val localConsentAccepted: Flow<Boolean> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[consentKey] ?: false }

    val tourCompleted: Flow<Boolean> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[tourCompletedKey] ?: false }

    val textScale: Flow<Float> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[textScaleKey] ?: 1.0f }

    val recentSearches: Flow<List<String>> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            prefs[recentSearchesKey]
                ?.split(separator)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        try {
            context.vaultDataStore.edit { it[themeKey] = mode.key }
        } catch (_: Exception) {}
    }

    suspend fun setLanguageCode(code: String) {
        try {
            context.vaultDataStore.edit { it[languageKey] = code }
        } catch (_: Exception) {}
    }

    suspend fun setLocalConsentAccepted(accepted: Boolean) {
        try {
            context.vaultDataStore.edit { it[consentKey] = accepted }
        } catch (_: Exception) {}
    }

    suspend fun setTourCompleted(completed: Boolean) {
        try {
            context.vaultDataStore.edit { it[tourCompletedKey] = completed }
        } catch (_: Exception) {}
    }

    suspend fun setTextScale(scale: Float) {
        try {
            context.vaultDataStore.edit { it[textScaleKey] = scale.coerceIn(0.85f, 1.4f) }
        } catch (_: Exception) {}
    }

    suspend fun addRecentSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return
        try {
            context.vaultDataStore.edit { prefs ->
                val current = prefs[recentSearchesKey]
                    ?.split(separator)
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() && !it.equals(cleaned, ignoreCase = true) }
                    .orEmpty()
                val updated = (listOf(cleaned) + current).take(8)
                prefs[recentSearchesKey] = updated.joinToString(separator)
            }
        } catch (_: Exception) {}
    }

    val notifiedPendingKeys: Flow<Set<String>> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            prefs[notifiedPendingKey]
                ?.split(separator)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
        }

    suspend fun clearRecentSearches() {
        try {
            context.vaultDataStore.edit { it.remove(recentSearchesKey) }
        } catch (_: Exception) {}
    }

    val lastConnectedAccountId: Flow<String> = context.vaultDataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[lastConnectedAccountKey] ?: "" }

    suspend fun setLastConnectedAccountId(accountId: String) {
        try {
            context.vaultDataStore.edit { it[lastConnectedAccountKey] = accountId.trim() }
        } catch (_: Exception) {}
    }

    suspend fun markPendingNotified(key: String) {
        val cleaned = key.trim()
        if (cleaned.isBlank()) return
        try {
            context.vaultDataStore.edit { prefs ->
                val current = prefs[notifiedPendingKey]
                    ?.split(separator)
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.toMutableList()
                    ?: mutableListOf()
                if (cleaned !in current) {
                    current.add(0, cleaned)
                    prefs[notifiedPendingKey] = current.take(100).joinToString(separator)
                }
            }
        } catch (_: Exception) {}
    }
}
