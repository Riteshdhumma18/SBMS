package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vyaparDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vyapar_os_preferences"
)

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppPreferences(
    val demoModeEnabled: Boolean = false,
    val selectedBusinessId: String = "",
    val themePreference: ThemePreference = ThemePreference.SYSTEM
)

class AppPreferencesRepository(private val context: Context) {
    private val dataStore = context.applicationContext.vyaparDataStore

    val preferences: Flow<AppPreferences> = dataStore.data.map { prefs ->
        val rawTheme = prefs[KEY_THEME] ?: ThemePreference.SYSTEM.name
        val theme = ThemePreference.entries.firstOrNull { it.name == rawTheme }
            ?: ThemePreference.SYSTEM
        AppPreferences(
            demoModeEnabled = prefs[KEY_DEMO_MODE] ?: false,
            selectedBusinessId = prefs[KEY_ACTIVE_BUSINESS_ID] ?: "",
            themePreference = theme
        )
    }

    suspend fun setDemoModeEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEMO_MODE] = enabled
        }
    }

    suspend fun setSelectedBusinessId(businessId: String) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_BUSINESS_ID] = businessId
        }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME] = theme.name
        }
    }

    private companion object {
        val KEY_DEMO_MODE = booleanPreferencesKey("demo_mode_enabled")
        val KEY_ACTIVE_BUSINESS_ID = stringPreferencesKey("selected_business_id")
        val KEY_THEME = stringPreferencesKey("theme_preference")
    }
}
