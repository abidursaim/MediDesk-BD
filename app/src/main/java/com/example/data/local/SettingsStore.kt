package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.FontScaleMode
import com.example.data.model.ModelListCache
import com.example.data.model.ModelPreset
import com.example.data.model.OpenRouterPresets
import com.example.data.model.ThemeMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val dataStoreRegistry = mutableMapOf<String, DataStore<Preferences>>()

private fun resolveSettingsFile(context: Context): File {
    val appContext = context.applicationContext ?: context
    val rawFile = appContext.preferencesDataStoreFile("medidesk_settings")
    rawFile.parentFile?.mkdirs()
    return runCatching { rawFile.canonicalFile }.getOrDefault(rawFile.absoluteFile)
}

private fun getSettingsDataStore(context: Context): DataStore<Preferences> {
    val file = resolveSettingsFile(context)
    val key = file.path
    return synchronized(dataStoreRegistry) {
        dataStoreRegistry.getOrPut(key) {
            PreferenceDataStoreFactory.create(produceFile = { file })
        }
    }
}

data class SyncMetadata(
    val lastAppUpdateCheckAt: Long = 0L,
    val lastDbUpdateCheckAt: Long = 0L,
    val lastAiModelUpdateAt: Long = 0L,
    val remoteDbVersion: String = "Bundled 51k DB",
)

class SettingsStore(context: Context) {

    private val dataStore: DataStore<Preferences> = getSettingsDataStore(context)
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val modelListAdapter = moshi.adapter(ModelListCache::class.java)

    private object Keys {
        val API_KEY = stringPreferencesKey("openrouter_api_key")
        val MODEL_PRESET = stringPreferencesKey("openrouter_model_preset")
        val USE_CUSTOM_MODEL = booleanPreferencesKey("openrouter_use_custom_model")
        val CUSTOM_MODEL_ID = stringPreferencesKey("openrouter_custom_model_id")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("openrouter_web_search_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")

        val AUTO_CHECK_APP_UPDATES = booleanPreferencesKey("auto_check_app_updates")
        val AUTO_UPDATE_DATABASE = booleanPreferencesKey("auto_update_database")
        val AUTO_UPDATE_AI_MODELS = booleanPreferencesKey("auto_update_ai_models")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val SHOW_PRICES = booleanPreferencesKey("show_prices")
        val SHOW_SAFETY_NOTES = booleanPreferencesKey("show_safety_notes")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val FONT_SCALE = stringPreferencesKey("font_scale")

        val CACHED_MODELS_JSON = stringPreferencesKey("cached_openrouter_models_json")
        val LAST_APP_CHECK_AT = longPreferencesKey("last_app_check_at")
        val LAST_DB_CHECK_AT = longPreferencesKey("last_db_check_at")
        val LAST_AI_UPDATE_AT = longPreferencesKey("last_ai_update_at")
        val REMOTE_DB_VERSION = stringPreferencesKey("remote_db_version")
        val DISCLAIMER_DISMISSED = booleanPreferencesKey("disclaimer_dismissed")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val langStr = prefs[Keys.APP_LANGUAGE] ?: AppLanguage.EN.name
        val language = runCatching { AppLanguage.valueOf(langStr) }.getOrDefault(AppLanguage.EN)
        val fontStr = prefs[Keys.FONT_SCALE] ?: FontScaleMode.STANDARD.name
        val fontScale = runCatching { FontScaleMode.valueOf(fontStr) }.getOrDefault(FontScaleMode.STANDARD)

        AppSettings(
            apiKey = prefs[Keys.API_KEY].orEmpty(),
            selectedModelPreset = prefs[Keys.MODEL_PRESET] ?: OpenRouterPresets.DEFAULT_MODEL,
            useCustomModel = prefs[Keys.USE_CUSTOM_MODEL] ?: false,
            customModelId = prefs[Keys.CUSTOM_MODEL_ID].orEmpty(),
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: false,
            themeMode = themeMode,
            language = language,
            autoCheckAppUpdates = prefs[Keys.AUTO_CHECK_APP_UPDATES] ?: true,
            autoUpdateDatabase = prefs[Keys.AUTO_UPDATE_DATABASE] ?: true,
            autoUpdateAiModels = prefs[Keys.AUTO_UPDATE_AI_MODELS] ?: true,
            githubRepo = prefs[Keys.GITHUB_REPO]?.takeIf { it.isNotBlank() } ?: "abidursaim/MediDesk-BD",
            showPrices = prefs[Keys.SHOW_PRICES] ?: true,
            showSafetyNotes = prefs[Keys.SHOW_SAFETY_NOTES] ?: true,
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            fontScale = fontScale,
        )
    }

    val modelPresetsFlow: Flow<List<ModelPreset>> = dataStore.data.map { prefs ->
        val raw = prefs[Keys.CACHED_MODELS_JSON]
        val cached = if (!raw.isNullOrBlank()) {
            runCatching { modelListAdapter.fromJson(raw)?.models }.getOrNull()
        } else {
            null
        }
        if (cached.isNullOrEmpty()) OpenRouterPresets.presets else cached
    }

    val syncMetadataFlow: Flow<SyncMetadata> = dataStore.data.map { prefs ->
        SyncMetadata(
            lastAppUpdateCheckAt = prefs[Keys.LAST_APP_CHECK_AT] ?: 0L,
            lastDbUpdateCheckAt = prefs[Keys.LAST_DB_CHECK_AT] ?: 0L,
            lastAiModelUpdateAt = prefs[Keys.LAST_AI_UPDATE_AT] ?: 0L,
            remoteDbVersion = prefs[Keys.REMOTE_DB_VERSION] ?: "Bundled 51k DB",
        )
    }

    val disclaimerDismissedFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.DISCLAIMER_DISMISSED] ?: false
    }

    suspend fun getSyncMetadata(): SyncMetadata = syncMetadataFlow.first()

    suspend fun updateSettings(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.API_KEY] = settings.apiKey.trim()
            prefs[Keys.MODEL_PRESET] = settings.selectedModelPreset.ifBlank { OpenRouterPresets.DEFAULT_MODEL }
            prefs[Keys.USE_CUSTOM_MODEL] = settings.useCustomModel
            prefs[Keys.CUSTOM_MODEL_ID] = settings.customModelId.trim()
            prefs[Keys.WEB_SEARCH_ENABLED] = settings.webSearchEnabled
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.APP_LANGUAGE] = settings.language.name
            prefs[Keys.AUTO_CHECK_APP_UPDATES] = settings.autoCheckAppUpdates
            prefs[Keys.AUTO_UPDATE_DATABASE] = settings.autoUpdateDatabase
            prefs[Keys.AUTO_UPDATE_AI_MODELS] = settings.autoUpdateAiModels
            prefs[Keys.GITHUB_REPO] = settings.githubRepo.trim().ifBlank { "abidursaim/MediDesk-BD" }
            prefs[Keys.SHOW_PRICES] = settings.showPrices
            prefs[Keys.SHOW_SAFETY_NOTES] = settings.showSafetyNotes
            prefs[Keys.SAVE_HISTORY] = settings.saveHistory
            prefs[Keys.FONT_SCALE] = settings.fontScale.name
        }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        dataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.name
        }
    }

    suspend fun saveRemoteModels(models: List<ModelPreset>, checkedAt: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_MODELS_JSON] = modelListAdapter.toJson(ModelListCache(models))
            prefs[Keys.LAST_AI_UPDATE_AT] = checkedAt
        }
    }

    suspend fun markAppUpdateChecked(checkedAt: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_APP_CHECK_AT] = checkedAt
        }
    }

    suspend fun markDbChecked(versionLabel: String? = null, checkedAt: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_DB_CHECK_AT] = checkedAt
            if (!versionLabel.isNullOrBlank()) {
                prefs[Keys.REMOTE_DB_VERSION] = versionLabel
            }
        }
    }

    suspend fun clearApiKey() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.API_KEY)
        }
    }

    suspend fun dismissDisclaimer() {
        dataStore.edit { prefs ->
            prefs[Keys.DISCLAIMER_DISMISSED] = true
        }
    }
}
