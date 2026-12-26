package com.example.data.repository

import com.example.data.local.CachedMedicineEntity
import com.example.data.local.CachedVariantQueryEntity
import com.example.data.local.MedicineDao
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import com.example.data.local.SyncMetadata
import com.example.data.model.AiChatMessage
import com.example.data.model.AiGuidedResponse
import com.example.data.model.AiProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.BackupMedicineEntry
import com.example.data.model.BackupVariantEntry
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CachedVariantQueryResult
import com.example.data.model.LookupError
import com.example.data.model.MediDeskBackup
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.ModelPreset
import com.example.data.model.ThemeMode
import com.example.data.model.VariantSearchPayload
import com.example.data.model.VariantSuggestion
import com.example.data.remote.ApiResult
import com.example.data.remote.AppUpdateCheckResult
import com.example.data.remote.AppUpdaterClient
import com.example.data.remote.LiveFetchResult
import com.example.data.remote.LiveMedicineCatalogClient
import com.example.data.remote.OpenRouterClient
import com.example.data.remote.RemoteCatalogManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val MAX_BACKUP_JSON_CHARS = 10 * 1024 * 1024

data class LiveCatalogSyncSummary(
    val updatedGenerics: Int = 0,
    val updatedBrands: Int = 0,
    val failedCount: Int = 0,
)

sealed class RepoResult<out T> {
    data class Success<T>(val data: T) : RepoResult<T>()
    data class Error(val error: LookupError) : RepoResult<Nothing>()
}

class MediDeskRepository(
    private val dao: MedicineDao,
    private val settingsStore: SettingsStore,
    private val openRouterClient: OpenRouterClient = OpenRouterClient(),
    private val appUpdaterClient: AppUpdaterClient = AppUpdaterClient(),
    private val liveCatalogClient: LiveMedicineCatalogClient = LiveMedicineCatalogClient(),
    private val catalogDb: OfflineCatalogDatabase? = null,
) {
    private val moshi = openRouterClient.moshi
    private val variantAdapter = moshi.adapter(VariantSearchPayload::class.java)
    private val detailAdapter = moshi.adapter(MedicineDetailPayload::class.java)
    private val backupAdapter = moshi.adapter(MediDeskBackup::class.java)

    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow
    val modelPresetsFlow: Flow<List<ModelPreset>> = settingsStore.modelPresetsFlow
    val modelPresetsMapFlow: Flow<Map<AiProvider, List<ModelPreset>>> = settingsStore.modelPresetsMapFlow
    val syncMetadataFlow: Flow<SyncMetadata> = settingsStore.syncMetadataFlow
    val disclaimerDismissedFlow: Flow<Boolean> = settingsStore.disclaimerDismissedFlow

    val recentMedicinesFlow: Flow<List<CachedMedicineRecord>> =
        dao.observeRecentMedicines()
            .map { list -> list.mapNotNull { it.toRecord() } }
            .flowOn(Dispatchers.IO)

    val allMedicinesFlow: Flow<List<CachedMedicineRecord>> =
        dao.observeAllMedicines()
            .map { list -> list.mapNotNull { it.toRecord() } }
            .flowOn(Dispatchers.IO)

    val bookmarkedMedicinesFlow: Flow<List<CachedMedicineRecord>> =
        dao.observeBookmarkedMedicines()
            .map { list -> list.mapNotNull { it.toRecord() } }
            .flowOn(Dispatchers.IO)

    val cachedCountFlow: Flow<Int> = dao.observeCachedMedicineCount()

    suspend fun getSyncMetadata(): SyncMetadata = settingsStore.getSyncMetadata()

    suspend fun saveSettings(settings: AppSettings) = settingsStore.updateSettings(settings)

    suspend fun updateThemeMode(mode: ThemeMode) = settingsStore.updateThemeMode(mode)

    suspend fun updateLanguage(language: AppLanguage) = settingsStore.updateLanguage(language)

    suspend fun dismissDisclaimer() = settingsStore.dismissDisclaimer()

    suspend fun searchWithAi(
        query: String,
        settings: AppSettings,
    ): ApiResult<AiGuidedResponse> = openRouterClient.searchWithAi(query, settings)

    suspend fun sendChatMessage(
        history: List<AiChatMessage>,
        userMessage: String,
        settings: AppSettings,
    ): ApiResult<AiGuidedResponse> = openRouterClient.sendChatMessage(history, userMessage, settings)

    suspend fun syncAiModels(
        provider: AiProvider = AiProvider.OPENROUTER,
        apiKey: String = "",
    ): Result<List<ModelPreset>> {
        val res = openRouterClient.fetchAvailableModels(provider = provider, apiKey = apiKey)
        res.onSuccess { models ->
            settingsStore.saveRemoteModels(models = models, provider = provider)
        }
        return res
    }

    suspend fun searchLiveOnlineBrands(rawQuery: String): LiveFetchResult<List<VariantSuggestion>> =
        liveCatalogClient.searchLiveBrands(rawQuery)

    suspend fun refreshLiveMedicineOnline(
        variant: VariantSuggestion,
        existingRecord: CachedMedicineRecord? = null,
    ): LiveFetchResult<CachedMedicineRecord> = withContext(Dispatchers.IO) {
        when (val live = liveCatalogClient.fetchLiveMedicineDetail(variant)) {
            is LiveFetchResult.Failure -> live
            is LiveFetchResult.Success -> {
                val bundle = live.data
                catalogDb?.applyLiveMedicineBundle(bundle)

                val key = existingRecord?.cacheKey
                    ?: listOf(
                        bundle.detail.searchedBrand,
                        bundle.detail.genericName,
                        bundle.detail.strength,
                        bundle.detail.dosageForm,
                    ).joinToString("|") { normalizeKey(it) }.ifBlank { variant.cacheKey }

                val existingDb = dao.getMedicineByKey(key)
                    ?: dao.findMedicineByExactVariant(
                        brandName = bundle.detail.searchedBrand.trim(),
                        strength = bundle.detail.strength.trim(),
                        dosageForm = bundle.detail.dosageForm.trim(),
                    )
                val targetKey = existingDb?.cacheKey ?: key
                val preservedBookmark = existingRecord?.isBookmarked ?: existingDb?.isBookmarked ?: false
                val now = bundle.detail.lastOnlineUpdatedAt ?: System.currentTimeMillis()

                dao.upsertMedicine(
                    CachedMedicineEntity(
                        cacheKey = targetKey,
                        brandName = bundle.detail.searchedBrand.ifBlank { variant.brandName },
                        genericName = bundle.detail.genericName.ifBlank { variant.genericName },
                        strength = bundle.detail.strength.ifBlank { variant.strength },
                        dosageForm = bundle.detail.dosageForm.ifBlank { variant.dosageForm },
                        therapeuticClass = bundle.detail.therapeuticClass,
                        detailJson = detailAdapter.toJson(bundle.detail),
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = OfflineCatalogDatabase.LIVE_SYNCED_CATALOG_LABEL,
                        webGrounded = true,
                    ),
                )

                LiveFetchResult.Success(
                    CachedMedicineRecord(
                        cacheKey = targetKey,
                        detail = bundle.detail,
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = OfflineCatalogDatabase.LIVE_SYNCED_CATALOG_LABEL,
                        webGrounded = true,
                        loadedFromCache = false,
                    ),
                )
            }
        }
    }

    suspend fun syncLiveCatalogOnline(
        priorityGenerics: List<String>,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): LiveCatalogSyncSummary = withContext(Dispatchers.IO) {
        val db = catalogDb ?: return@withContext LiveCatalogSyncSummary()
        val cachedGenerics = dao.getAllMedicines()
            .asSequence()
            .sortedByDescending { it.isBookmarked }
            .map { it.genericName.trim() }
            .filter { it.length >= 3 }
            .toList()

        val targetGenerics = (cachedGenerics + priorityGenerics + LiveMedicineCatalogClient.PRIORITY_COUNTER_GENERICS)
            .map { it.trim() }
            .filter { it.length >= 3 }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(28)

        var updatedGenerics = 0
        var updatedBrands = 0
        var failedCount = 0

        targetGenerics.forEachIndexed { idx, genericName ->
            val pkg = liveCatalogClient.fetchLiveGenericPackage(genericName)
            if (pkg != null) {
                val touched = db.applyLiveGenericPackage(pkg)
                if (touched > 0) {
                    updatedGenerics++
                    updatedBrands += touched
                }
            } else {
                failedCount++
            }
            onProgress(idx + 1, targetGenerics.size)
        }

        // Refresh matching Room cache entries so saved/recent items immediately reflect live prices & full details.
        if (updatedBrands > 0) {
            val existingSaved = dao.getAllMedicines()
            for (entity in existingSaved) {
                val fresh = db.loadMedicineDetail(
                    VariantSuggestion(
                        brandName = entity.brandName,
                        genericName = entity.genericName,
                        strength = entity.strength,
                        dosageForm = entity.dosageForm,
                    ),
                ) ?: continue
                if (fresh.detail.lastOnlineUpdatedAt != null && fresh.updatedAt >= entity.updatedAt) {
                    dao.upsertMedicine(
                        entity.copy(
                            therapeuticClass = fresh.detail.therapeuticClass.ifBlank { entity.therapeuticClass },
                            detailJson = detailAdapter.toJson(fresh.detail),
                            updatedAt = fresh.updatedAt,
                            sourceModel = fresh.sourceModel,
                            webGrounded = true,
                        ),
                    )
                }
            }
        }

        LiveCatalogSyncSummary(
            updatedGenerics = updatedGenerics,
            updatedBrands = updatedBrands,
            failedCount = failedCount,
        )
    }

    suspend fun checkAppUpdate(
        githubRepo: String,
        isInstalledDebuggable: Boolean = false,
    ): AppUpdateCheckResult {
        val res = appUpdaterClient.checkLatestRelease(githubRepo, isInstalledDebuggable)
        if (res is AppUpdateCheckResult.Success) {
            settingsStore.markAppUpdateChecked()
        }
        return res
    }

    suspend fun fetchUpdateSha256Sums(url: String): Map<String, String> =
        appUpdaterClient.fetchSha256Sums(url)

    suspend fun downloadUpdateApk(
        url: String,
        destFile: File,
        expectedSizeHint: Long = 0L,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): com.example.data.remote.ApkDownloadResult =
        appUpdaterClient.downloadApkWithProgress(url, destFile, expectedSizeHint, onProgress)

    suspend fun checkCatalogManifest(githubRepo: String): RemoteCatalogManifest? {
        val manifest = appUpdaterClient.checkCatalogManifest(githubRepo)
        settingsStore.markDbChecked(manifest?.version)
        return manifest
    }

    suspend fun downloadCatalogTemp(url: String, destFile: File): Boolean =
        appUpdaterClient.downloadCatalogToTempFile(url, destFile)

    suspend fun markDbChecked(versionLabel: String? = null) = settingsStore.markDbChecked(versionLabel)

    suspend fun searchVariants(
        rawQuery: String,
        settings: AppSettings,
        forceRefresh: Boolean = false,
    ): RepoResult<CachedVariantQueryResult> = withContext(Dispatchers.IO) {
        val displayQuery = rawQuery.trim()
        val normalized = normalizeKey(displayQuery)
        if (normalized.isEmpty()) {
            return@withContext RepoResult.Success(
                CachedVariantQueryResult(
                    query = "",
                    variants = emptyList(),
                    note = null,
                    updatedAt = 0L,
                    sourceModel = "",
                    webGrounded = false,
                    loadedFromCache = true,
                ),
            )
        }

        if (!forceRefresh) {
            val cached = dao.getVariantQuery(normalized)
            if (cached != null) {
                val payload = runCatching { variantAdapter.fromJson(cached.payloadJson) }.getOrNull()
                if (payload != null) {
                    return@withContext RepoResult.Success(
                        CachedVariantQueryResult(
                            query = cached.displayQuery,
                            variants = payload.variants,
                            note = payload.note,
                            updatedAt = cached.updatedAt,
                            sourceModel = cached.sourceModel,
                            webGrounded = cached.webGrounded,
                            loadedFromCache = true,
                        ),
                    )
                }
            }
        }

        when (val api = openRouterClient.findVariants(displayQuery, settings)) {
            is ApiResult.Failure -> RepoResult.Error(api.error)
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                val entity = CachedVariantQueryEntity(
                    normalizedQuery = normalized,
                    displayQuery = displayQuery,
                    payloadJson = variantAdapter.toJson(api.data),
                    updatedAt = now,
                    sourceModel = api.modelUsed,
                    webGrounded = api.webGrounded,
                )
                dao.upsertVariantQuery(entity)
                RepoResult.Success(
                    CachedVariantQueryResult(
                        query = displayQuery,
                        variants = api.data.variants,
                        note = api.data.note,
                        updatedAt = now,
                        sourceModel = api.modelUsed,
                        webGrounded = api.webGrounded,
                        loadedFromCache = false,
                    ),
                )
            }
        }
    }

    suspend fun getLocalMatchingVariants(rawQuery: String): List<VariantSuggestion> =
        withContext(Dispatchers.IO) {
            val normalized = normalizeKey(rawQuery)
            if (normalized.length < 2) return@withContext emptyList()
            val escaped = normalized
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            val matches = dao.searchLocalMedicines(pattern = "%$escaped%", limit = 50)
            matches.map { entity ->
                val detail = runCatching { detailAdapter.fromJson(entity.detailJson) }.getOrNull()
                val matchedBrand = detail?.alternatives?.firstOrNull {
                    it.brandName.equals(entity.brandName, ignoreCase = true)
                } ?: detail?.alternatives?.firstOrNull()

                VariantSuggestion(
                    brandName = entity.brandName,
                    genericName = entity.genericName,
                    strength = entity.strength,
                    dosageForm = entity.dosageForm,
                    manufacturer = matchedBrand?.company.orEmpty(),
                    approxMrpBdt = matchedBrand?.approxMrpBdt,
                )
            }
        }

    suspend fun getLocalRecordByVariant(variant: VariantSuggestion): CachedMedicineRecord? =
        withContext(Dispatchers.IO) {
            val exact = dao.getMedicineByKey(variant.cacheKey)
            if (exact != null) return@withContext exact.toRecord()
            dao.findMedicineByExactVariant(
                brandName = variant.brandName.trim(),
                strength = variant.strength.trim(),
                dosageForm = variant.dosageForm.trim(),
            )?.toRecord()
        }

    suspend fun loadMedicineDetail(
        variant: VariantSuggestion,
        settings: AppSettings,
        forceRefresh: Boolean = false,
        explicitCacheKey: String? = null,
    ): RepoResult<CachedMedicineRecord> = withContext(Dispatchers.IO) {
        val key = explicitCacheKey ?: variant.cacheKey
        val existing = dao.getMedicineByKey(key)

        if (!forceRefresh && existing != null) {
            val detail = runCatching { detailAdapter.fromJson(existing.detailJson) }.getOrNull()
            if (detail != null) {
                val now = System.currentTimeMillis()
                dao.touchLastAccessed(key, now)
                return@withContext RepoResult.Success(
                    CachedMedicineRecord(
                        cacheKey = existing.cacheKey,
                        detail = detail,
                        isBookmarked = existing.isBookmarked,
                        lastAccessedAt = now,
                        updatedAt = existing.updatedAt,
                        sourceModel = existing.sourceModel,
                        webGrounded = existing.webGrounded,
                        loadedFromCache = true,
                    ),
                )
            }
        }

        when (val api = openRouterClient.getMedicineDetail(variant, settings)) {
            is ApiResult.Failure -> RepoResult.Error(api.error)
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                val preservedBookmark = existing?.isBookmarked ?: false
                if (settings.saveHistory || existing != null) {
                    val entity = CachedMedicineEntity(
                        cacheKey = key,
                        brandName = api.data.searchedBrand.ifBlank { variant.brandName },
                        genericName = api.data.genericName.ifBlank { variant.genericName },
                        strength = api.data.strength.ifBlank { variant.strength },
                        dosageForm = api.data.dosageForm.ifBlank { variant.dosageForm },
                        therapeuticClass = api.data.therapeuticClass,
                        detailJson = detailAdapter.toJson(api.data),
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = api.modelUsed,
                        webGrounded = api.webGrounded,
                    )
                    dao.upsertMedicine(entity)
                }
                RepoResult.Success(
                    CachedMedicineRecord(
                        cacheKey = key,
                        detail = api.data,
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = api.modelUsed,
                        webGrounded = api.webGrounded,
                        loadedFromCache = false,
                    ),
                )
            }
        }
    }

    suspend fun setOrSaveBookmark(record: CachedMedicineRecord, newValue: Boolean) =
        withContext(Dispatchers.IO) {
            val existing = dao.getMedicineByKey(record.cacheKey)
            if (existing != null) {
                dao.setBookmark(record.cacheKey, newValue)
            } else {
                val now = System.currentTimeMillis()
                dao.upsertMedicine(
                    CachedMedicineEntity(
                        cacheKey = record.cacheKey,
                        brandName = record.detail.searchedBrand,
                        genericName = record.detail.genericName,
                        strength = record.detail.strength,
                        dosageForm = record.detail.dosageForm,
                        therapeuticClass = record.detail.therapeuticClass,
                        detailJson = detailAdapter.toJson(record.detail),
                        isBookmarked = newValue,
                        lastAccessedAt = now,
                        updatedAt = record.updatedAt,
                        sourceModel = record.sourceModel,
                        webGrounded = record.webGrounded,
                    ),
                )
            }
        }

    suspend fun recordCatalogVisitIfMissing(record: CachedMedicineRecord) =
        withContext(Dispatchers.IO) {
            val existing = dao.getMedicineByKey(record.cacheKey)
            val now = System.currentTimeMillis()
            if (existing != null) {
                dao.touchLastAccessed(record.cacheKey, now)
            } else {
                dao.upsertMedicine(
                    CachedMedicineEntity(
                        cacheKey = record.cacheKey,
                        brandName = record.detail.searchedBrand,
                        genericName = record.detail.genericName,
                        strength = record.detail.strength,
                        dosageForm = record.detail.dosageForm,
                        therapeuticClass = record.detail.therapeuticClass,
                        detailJson = detailAdapter.toJson(record.detail),
                        isBookmarked = false,
                        lastAccessedAt = now,
                        updatedAt = record.updatedAt,
                        sourceModel = record.sourceModel,
                        webGrounded = record.webGrounded,
                    ),
                )
            }
        }

    suspend fun touchLastAccessed(cacheKey: String) = withContext(Dispatchers.IO) {
        dao.touchLastAccessed(cacheKey, System.currentTimeMillis())
    }

    suspend fun deleteCachedMedicine(cacheKey: String) = withContext(Dispatchers.IO) {
        dao.deleteMedicine(cacheKey)
    }

    suspend fun clearAllCache() = withContext(Dispatchers.IO) {
        dao.clearAllMedicines()
        dao.clearAllVariantQueries()
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val medicines = dao.getAllMedicines().mapNotNull { entity ->
            val detail = runCatching { detailAdapter.fromJson(entity.detailJson) }.getOrNull()
                ?: return@mapNotNull null
            BackupMedicineEntry(
                cacheKey = entity.cacheKey,
                detail = detail,
                isBookmarked = entity.isBookmarked,
                lastAccessedAt = entity.lastAccessedAt,
                updatedAt = entity.updatedAt,
                sourceModel = entity.sourceModel,
                webGrounded = entity.webGrounded,
            )
        }
        val queries = dao.getAllVariantQueries().mapNotNull { entity ->
            val payload = runCatching { variantAdapter.fromJson(entity.payloadJson) }.getOrNull()
                ?: return@mapNotNull null
            BackupVariantEntry(
                normalizedQuery = entity.normalizedQuery,
                displayQuery = entity.displayQuery,
                payload = payload,
                updatedAt = entity.updatedAt,
                sourceModel = entity.sourceModel,
                webGrounded = entity.webGrounded,
            )
        }
        val backup = MediDeskBackup(
            schemaVersion = 1,
            exportedAt = System.currentTimeMillis(),
            medicines = medicines,
            variantQueries = queries,
        )
        backupAdapter.indent("  ").toJson(backup)
    }

    suspend fun importBackupJson(json: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (json.length > MAX_BACKUP_JSON_CHARS) {
                throw IllegalArgumentException("Backup file is too large (max 10 MB).")
            }
            val backup = backupAdapter.fromJson(json)
                ?: throw IllegalArgumentException("File does not contain valid MediDesk backup data.")
            if (backup.schemaVersion != 1) {
                throw IllegalArgumentException("Unsupported backup schema version: ${backup.schemaVersion}.")
            }
            val medicineEntities = backup.medicines
                .filter { it.cacheKey.isNotBlank() && (it.detail.searchedBrand.isNotBlank() || it.detail.genericName.isNotBlank()) }
                .sortedByDescending { it.updatedAt }
                .map { entry ->
                    CachedMedicineEntity(
                        cacheKey = normalizeKey(entry.cacheKey),
                        brandName = entry.detail.searchedBrand,
                        genericName = entry.detail.genericName,
                        strength = entry.detail.strength,
                        dosageForm = entry.detail.dosageForm,
                        therapeuticClass = entry.detail.therapeuticClass,
                        detailJson = detailAdapter.toJson(entry.detail),
                        isBookmarked = entry.isBookmarked,
                        lastAccessedAt = entry.lastAccessedAt,
                        updatedAt = entry.updatedAt,
                        sourceModel = entry.sourceModel,
                        webGrounded = entry.webGrounded,
                    )
                }
                .distinctBy { it.cacheKey }
            val queryEntities = backup.variantQueries
                .filter { it.normalizedQuery.isNotBlank() }
                .sortedByDescending { it.updatedAt }
                .map { entry ->
                    CachedVariantQueryEntity(
                        normalizedQuery = normalizeKey(entry.normalizedQuery),
                        displayQuery = entry.displayQuery,
                        payloadJson = variantAdapter.toJson(entry.payload),
                        updatedAt = entry.updatedAt,
                        sourceModel = entry.sourceModel,
                        webGrounded = entry.webGrounded,
                    )
                }
                .distinctBy { it.normalizedQuery }
            if (medicineEntities.isNotEmpty()) dao.upsertMedicines(medicineEntities)
            if (queryEntities.isNotEmpty()) dao.upsertVariantQueries(queryEntities)
            medicineEntities.size + queryEntities.size
        }
    }

    private fun CachedMedicineEntity.toRecord(): CachedMedicineRecord? {
        val detail = runCatching { detailAdapter.fromJson(detailJson) }.getOrNull() ?: return null
        return CachedMedicineRecord(
            cacheKey = cacheKey,
            detail = detail,
            isBookmarked = isBookmarked,
            lastAccessedAt = lastAccessedAt,
            updatedAt = updatedAt,
            sourceModel = sourceModel,
            webGrounded = webGrounded,
            loadedFromCache = true,
        )
    }

    private fun normalizeKey(input: String): String =
        input.lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")
}
