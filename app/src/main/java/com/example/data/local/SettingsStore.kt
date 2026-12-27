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
import com.example.data.model.AiProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.DEFAULT_REMOTE_CATALOG_URL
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
    val remoteDbVersion: String = "Bundled 77k+ DB",
    val lastFullCatalogSyncAt: Long = 0L,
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

        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
        val CLAUDE_API_KEY = stringPreferencesKey("claude_api_key")

        val GEMINI_MODEL_PRESET = stringPreferencesKey("gemini_model_preset")
        val OPENAI_MODEL_PRESET = stringPreferencesKey("openai_model_preset")
        val CLAUDE_MODEL_PRESET = stringPreferencesKey("claude_model_preset")

        val GEMINI_USE_CUSTOM = booleanPreferencesKey("gemini_use_custom_model")
        val OPENAI_USE_CUSTOM = booleanPreferencesKey("openai_use_custom_model")
        val CLAUDE_USE_CUSTOM = booleanPreferencesKey("claude_use_custom_model")

        val GEMINI_CUSTOM_MODEL = stringPreferencesKey("gemini_custom_model_id")
        val OPENAI_CUSTOM_MODEL = stringPreferencesKey("openai_custom_model_id")
        val CLAUDE_CUSTOM_MODEL = stringPreferencesKey("claude_custom_model_id")

        val AUTO_CHECK_APP_UPDATES = booleanPreferencesKey("auto_check_app_updates")
        val AUTO_UPDATE_DATABASE = booleanPreferencesKey("auto_update_database")
        val AUTO_UPDATE_AI_MODELS = booleanPreferencesKey("auto_update_ai_models")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val REMOTE_CATALOG_URL = stringPreferencesKey("remote_catalog_url")
        val SHOW_PRICES = booleanPreferencesKey("show_prices")
        val SHOW_SAFETY_NOTES = booleanPreferencesKey("show_safety_notes")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val FONT_SCALE = stringPreferencesKey("font_scale")

        val CACHED_MODELS_JSON = stringPreferencesKey("cached_openrouter_models_json")
        val CACHED_GEMINI_MODELS_JSON = stringPreferencesKey("cached_gemini_models_json")
        val CACHED_OPENAI_MODELS_JSON = stringPreferencesKey("cached_openai_models_json")
        val CACHED_CLAUDE_MODELS_JSON = stringPreferencesKey("cached_claude_models_json")

        val LAST_APP_CHECK_AT = longPreferencesKey("last_app_check_at")
        val LAST_DB_CHECK_AT = longPreferencesKey("last_db_check_at")
        val LAST_AI_UPDATE_AT = longPreferencesKey("last_ai_update_at")
        val LAST_FULL_CATALOG_SYNC_AT = longPreferencesKey("last_full_catalog_sync_at")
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
        val providerStr = prefs[Keys.AI_PROVIDER] ?: AiProvider.OPENROUTER.name
        val aiProvider = runCatching { AiProvider.valueOf(providerStr) }.getOrDefault(AiProvider.OPENROUTER)

        val openRouterKey = prefs[Keys.API_KEY].orEmpty()
        val geminiKey = prefs[Keys.GEMINI_API_KEY].orEmpty()
        val openAiKey = prefs[Keys.OPENAI_API_KEY].orEmpty()
        val claudeKey = prefs[Keys.CLAUDE_API_KEY].orEmpty()

        val providerKeys = mapOf(
            AiProvider.OPENROUTER to openRouterKey,
            AiProvider.GEMINI to geminiKey,
            AiProvider.OPENAI to openAiKey,
            AiProvider.CLAUDE to claudeKey,
        )

        val openRouterModel = prefs[Keys.MODEL_PRESET] ?: AiProvider.OPENROUTER.defaultModelId
        val geminiModel = prefs[Keys.GEMINI_MODEL_PRESET] ?: AiProvider.GEMINI.defaultModelId
        val openAiModel = prefs[Keys.OPENAI_MODEL_PRESET] ?: AiProvider.OPENAI.defaultModelId
        val claudeModel = prefs[Keys.CLAUDE_MODEL_PRESET] ?: AiProvider.CLAUDE.defaultModelId

        val providerModels = mapOf(
            AiProvider.OPENROUTER to openRouterModel,
            AiProvider.GEMINI to geminiModel,
            AiProvider.OPENAI to openAiModel,
            AiProvider.CLAUDE to claudeModel,
        )

        val providerUseCustom = mapOf(
            AiProvider.OPENROUTER to (prefs[Keys.USE_CUSTOM_MODEL] ?: false),
            AiProvider.GEMINI to (prefs[Keys.GEMINI_USE_CUSTOM] ?: false),
            AiProvider.OPENAI to (prefs[Keys.OPENAI_USE_CUSTOM] ?: false),
            AiProvider.CLAUDE to (prefs[Keys.CLAUDE_USE_CUSTOM] ?: false),
        )

        val providerCustomModels = mapOf(
            AiProvider.OPENROUTER to prefs[Keys.CUSTOM_MODEL_ID].orEmpty(),
            AiProvider.GEMINI to prefs[Keys.GEMINI_CUSTOM_MODEL].orEmpty(),
            AiProvider.OPENAI to prefs[Keys.OPENAI_CUSTOM_MODEL].orEmpty(),
            AiProvider.CLAUDE to prefs[Keys.CLAUDE_CUSTOM_MODEL].orEmpty(),
        )

        AppSettings(
            apiKey = providerKeys[aiProvider].orEmpty(),
            selectedModelPreset = providerModels[aiProvider] ?: aiProvider.defaultModelId,
            useCustomModel = providerUseCustom[aiProvider] ?: false,
            customModelId = providerCustomModels[aiProvider].orEmpty(),
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: false,
            themeMode = themeMode,
            language = language,
            autoCheckAppUpdates = prefs[Keys.AUTO_CHECK_APP_UPDATES] ?: true,
            autoUpdateDatabase = prefs[Keys.AUTO_UPDATE_DATABASE] ?: true,
            autoUpdateAiModels = prefs[Keys.AUTO_UPDATE_AI_MODELS] ?: true,
            githubRepo = prefs[Keys.GITHUB_REPO]?.takeIf { it.isNotBlank() } ?: "abidursaim/MediDesk-BD",
            remoteCatalogUrl = prefs[Keys.REMOTE_CATALOG_URL]
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.endsWith("/data/medicines.json", ignoreCase = true) }
                ?: DEFAULT_REMOTE_CATALOG_URL,
            showPrices = prefs[Keys.SHOW_PRICES] ?: true,
            showSafetyNotes = prefs[Keys.SHOW_SAFETY_NOTES] ?: true,
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            fontScale = fontScale,
            aiProvider = aiProvider,
            providerApiKeys = providerKeys,
            providerModelPresets = providerModels,
            providerUseCustomModel = providerUseCustom,
            providerCustomModels = providerCustomModels,
        )
    }

    val modelPresetsMapFlow: Flow<Map<AiProvider, List<ModelPreset>>> = dataStore.data.map { prefs ->
        AiProvider.entries.associateWith { provider ->
            val raw = prefs[cachedModelsKeyFor(provider)]
            val cached = if (!raw.isNullOrBlank()) {
                runCatching { modelListAdapter.fromJson(raw)?.models }.getOrNull()
            } else {
                null
            }
            if (cached.isNullOrEmpty()) OpenRouterPresets.presetsFor(provider) else cached
        }
    }

    val modelPresetsFlow: Flow<List<ModelPreset>> = dataStore.data.map { prefs ->
        val providerStr = prefs[Keys.AI_PROVIDER] ?: AiProvider.OPENROUTER.name
        val provider = runCatching { AiProvider.valueOf(providerStr) }.getOrDefault(AiProvider.OPENROUTER)
        val raw = prefs[cachedModelsKeyFor(provider)]
        val cached = if (!raw.isNullOrBlank()) {
            runCatching { modelListAdapter.fromJson(raw)?.models }.getOrNull()
        } else {
            null
        }
        if (cached.isNullOrEmpty()) OpenRouterPresets.presetsFor(provider) else cached
    }

    val syncMetadataFlow: Flow<SyncMetadata> = dataStore.data.map { prefs ->
        SyncMetadata(
            lastAppUpdateCheckAt = prefs[Keys.LAST_APP_CHECK_AT] ?: 0L,
            lastDbUpdateCheckAt = prefs[Keys.LAST_DB_CHECK_AT] ?: 0L,
            lastAiModelUpdateAt = prefs[Keys.LAST_AI_UPDATE_AT] ?: 0L,
            remoteDbVersion = prefs[Keys.REMOTE_DB_VERSION] ?: "Bundled 77k+ DB",
            lastFullCatalogSyncAt = prefs[Keys.LAST_FULL_CATALOG_SYNC_AT] ?: 0L,
        )
    }

    val disclaimerDismissedFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.DISCLAIMER_DISMISSED] ?: false
    }

    suspend fun getSyncMetadata(): SyncMetadata = syncMetadataFlow.first()

    suspend fun updateSettings(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.AI_PROVIDER] = settings.aiProvider.name

            val orKey = settings.apiKeyFor(AiProvider.OPENROUTER)
            val gemKey = settings.apiKeyFor(AiProvider.GEMINI)
            val oaKey = settings.apiKeyFor(AiProvider.OPENAI)
            val clKey = settings.apiKeyFor(AiProvider.CLAUDE)
            prefs[Keys.API_KEY] = orKey
            prefs[Keys.GEMINI_API_KEY] = gemKey
            prefs[Keys.OPENAI_API_KEY] = oaKey
            prefs[Keys.CLAUDE_API_KEY] = clKey

            prefs[Keys.MODEL_PRESET] = settings.modelPresetFor(AiProvider.OPENROUTER)
            prefs[Keys.GEMINI_MODEL_PRESET] = settings.modelPresetFor(AiProvider.GEMINI)
            prefs[Keys.OPENAI_MODEL_PRESET] = settings.modelPresetFor(AiProvider.OPENAI)
            prefs[Keys.CLAUDE_MODEL_PRESET] = settings.modelPresetFor(AiProvider.CLAUDE)

            prefs[Keys.USE_CUSTOM_MODEL] = settings.useCustomModelFor(AiProvider.OPENROUTER)
            prefs[Keys.GEMINI_USE_CUSTOM] = settings.useCustomModelFor(AiProvider.GEMINI)
            prefs[Keys.OPENAI_USE_CUSTOM] = settings.useCustomModelFor(AiProvider.OPENAI)
            prefs[Keys.CLAUDE_USE_CUSTOM] = settings.useCustomModelFor(AiProvider.CLAUDE)

            prefs[Keys.CUSTOM_MODEL_ID] = settings.customModelIdFor(AiProvider.OPENROUTER)
            prefs[Keys.GEMINI_CUSTOM_MODEL] = settings.customModelIdFor(AiProvider.GEMINI)
            prefs[Keys.OPENAI_CUSTOM_MODEL] = settings.customModelIdFor(AiProvider.OPENAI)
            prefs[Keys.CLAUDE_CUSTOM_MODEL] = settings.customModelIdFor(AiProvider.CLAUDE)

            prefs[Keys.WEB_SEARCH_ENABLED] = settings.webSearchEnabled
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.APP_LANGUAGE] = settings.language.name
            prefs[Keys.AUTO_CHECK_APP_UPDATES] = settings.autoCheckAppUpdates
            prefs[Keys.AUTO_UPDATE_DATABASE] = settings.autoUpdateDatabase
            prefs[Keys.AUTO_UPDATE_AI_MODELS] = settings.autoUpdateAiModels
            prefs[Keys.GITHUB_REPO] = settings.githubRepo.trim().ifBlank { "abidursaim/MediDesk-BD" }
            prefs[Keys.REMOTE_CATALOG_URL] = settings.remoteCatalogUrl
                .trim()
                .takeIf { it.isNotBlank() && !it.endsWith("/data/medicines.json", ignoreCase = true) }
                ?: DEFAULT_REMOTE_CATALOG_URL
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

    suspend fun saveRemoteModels(
        models: List<ModelPreset>,
        provider: AiProvider = AiProvider.OPENROUTER,
        checkedAt: Long = System.currentTimeMillis(),
    ) {
        dataStore.edit { prefs ->
            prefs[cachedModelsKeyFor(provider)] = modelListAdapter.toJson(ModelListCache(models))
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

    suspend fun markFullCatalogSynced(totalInRoom: Int, checkedAt: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_FULL_CATALOG_SYNC_AT] = checkedAt
            prefs[Keys.LAST_DB_CHECK_AT] = checkedAt
            prefs[Keys.REMOTE_DB_VERSION] = "Room Sync ($totalInRoom items)"
        }
    }

    suspend fun clearApiKey(provider: AiProvider = AiProvider.OPENROUTER) {
        dataStore.edit { prefs ->
            when (provider) {
                AiProvider.OPENROUTER -> prefs.remove(Keys.API_KEY)
                AiProvider.GEMINI -> prefs.remove(Keys.GEMINI_API_KEY)
                AiProvider.OPENAI -> prefs.remove(Keys.OPENAI_API_KEY)
                AiProvider.CLAUDE -> prefs.remove(Keys.CLAUDE_API_KEY)
            }
        }
    }

    suspend fun dismissDisclaimer() {
        dataStore.edit { prefs ->
            prefs[Keys.DISCLAIMER_DISMISSED] = true
        }
    }

    private fun cachedModelsKeyFor(provider: AiProvider) = when (provider) {
        AiProvider.OPENROUTER -> Keys.CACHED_MODELS_JSON
        AiProvider.GEMINI -> Keys.CACHED_GEMINI_MODELS_JSON
        AiProvider.OPENAI -> Keys.CACHED_OPENAI_MODELS_JSON
        AiProvider.CLAUDE -> Keys.CACHED_CLAUDE_MODELS_JSON
    }
}
