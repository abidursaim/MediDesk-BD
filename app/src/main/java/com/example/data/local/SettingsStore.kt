package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.OpenRouterPresets
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "medidesk_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("openrouter_api_key")
        val MODEL_PRESET = stringPreferencesKey("openrouter_model_preset")
        val USE_CUSTOM_MODEL = booleanPreferencesKey("openrouter_use_custom_model")
        val CUSTOM_MODEL_ID = stringPreferencesKey("openrouter_custom_model_id")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("openrouter_web_search_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val langStr = prefs[Keys.APP_LANGUAGE] ?: AppLanguage.EN.name
        val language = runCatching { AppLanguage.valueOf(langStr) }.getOrDefault(AppLanguage.EN)
        AppSettings(
            apiKey = prefs[Keys.API_KEY].orEmpty(),
            selectedModelPreset = prefs[Keys.MODEL_PRESET] ?: OpenRouterPresets.DEFAULT_MODEL,
            useCustomModel = prefs[Keys.USE_CUSTOM_MODEL] ?: false,
            customModelId = prefs[Keys.CUSTOM_MODEL_ID].orEmpty(),
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: false,
            themeMode = themeMode,
            language = language,
        )
    }

    suspend fun updateSettings(settings: AppSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.API_KEY] = settings.apiKey.trim()
            prefs[Keys.MODEL_PRESET] = settings.selectedModelPreset.ifBlank { OpenRouterPresets.DEFAULT_MODEL }
            prefs[Keys.USE_CUSTOM_MODEL] = settings.useCustomModel
            prefs[Keys.CUSTOM_MODEL_ID] = settings.customModelId.trim()
            prefs[Keys.WEB_SEARCH_ENABLED] = settings.webSearchEnabled
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.APP_LANGUAGE] = settings.language.name
        }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.name
        }
    }

    suspend fun clearApiKey() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.API_KEY)
        }
    }
}
