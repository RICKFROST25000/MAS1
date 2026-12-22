package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appDataStore by preferencesDataStore(name = "masterdns_prefs")

data class AppPreferences(
    val selectedProfileId: Int = 1,
    val darkTheme: Boolean = true,
    val autoReconnectOnNetworkChange: Boolean = true,
    val verboseDiagnostics: Boolean = false
)

class PrefsStore(private val context: Context) {

    private object Keys {
        val SELECTED_PROFILE_ID = intPreferencesKey("selected_profile_id")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_network")
        val VERBOSE_DIAGNOSTICS = booleanPreferencesKey("verbose_diagnostics")
    }

    val preferences: Flow<AppPreferences> = context.appDataStore.data.map { prefs ->
        AppPreferences(
            selectedProfileId = (prefs[Keys.SELECTED_PROFILE_ID] ?: 1).coerceIn(1, 3),
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoReconnectOnNetworkChange = prefs[Keys.AUTO_RECONNECT] ?: true,
            verboseDiagnostics = prefs[Keys.VERBOSE_DIAGNOSTICS] ?: false
        )
    }

    suspend fun getSelectedProfileId(): Int = preferences.first().selectedProfileId

    suspend fun setSelectedProfileId(profileId: Int) {
        val safeId = profileId.coerceIn(1, 3)
        context.appDataStore.edit { it[Keys.SELECTED_PROFILE_ID] = safeId }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setVerboseDiagnostics(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.VERBOSE_DIAGNOSTICS] = enabled }
    }
}
