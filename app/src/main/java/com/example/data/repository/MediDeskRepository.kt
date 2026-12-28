package com.example.data.repository

import com.example.data.local.CachedMedicineEntity
import com.example.data.local.CachedVariantQueryEntity
import com.example.data.local.MedicineDao
import com.example.data.local.MedicineEntity
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import com.example.data.local.SyncMetadata
import com.example.data.model.AiChatMessage
import com.example.data.model.AiClinicalGuidePayload
import com.example.data.model.AiGuidedResponse
import com.example.data.model.AiProvider
import com.example.data.model.AlternativeBrand
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.BackupMedicineEntry
import com.example.data.model.BackupVariantEntry
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CachedVariantQueryResult
import com.example.data.model.DEFAULT_REMOTE_CATALOG_URL
import com.example.data.model.DosageSection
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
import com.example.data.remote.CatalogSyncProgress
import com.example.data.remote.LiveFetchResult
import com.example.data.remote.LiveMedicineCatalogClient
import com.example.data.remote.OpenRouterClient
import com.example.data.remote.RemoteCatalogManifest
import com.example.data.remote.RemoteCatalogSyncClient
import com.example.data.remote.RemoteCatalogSyncResult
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
    private val remoteCatalogSyncClient: RemoteCatalogSyncClient = RemoteCatalogSyncClient(),
    private val catalogDb: OfflineCatalogDatabase? = null,
    private val multiSourceUpdater: com.example.data.remote.MultiSourceCatalogUpdater =
        com.example.data.remote.MultiSourceCatalogUpdater(liveCatalogClient),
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

    val catalogMedicineCountFlow: Flow<Int> = dao.observeCatalogMedicineCount()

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

    suspend fun getCatalogMedicineCount(): Int = withContext(Dispatchers.IO) {
        dao.getCatalogMedicineCount()
    }

    suspend fun saveSettings(settings: AppSettings) = settingsStore.updateSettings(settings)

    suspend fun updateThemeMode(mode: ThemeMode) = settingsStore.updateThemeMode(mode)

    suspend fun updateLanguage(language: AppLanguage) = settingsStore.updateLanguage(language)

    suspend fun dismissDisclaimer() = settingsStore.dismissDisclaimer()

    suspend fun syncFullRemoteCatalog(
        remoteUrl: String,
        onProgress: (CatalogSyncProgress) -> Unit = {},
    ): Result<RemoteCatalogSyncResult> {
        val targetUrl = remoteUrl.trim()
        if (targetUrl.isBlank() || targetUrl.endsWith("/data/medicines.json", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("No custom remote catalog URL configured."))
        }
        val result = remoteCatalogSyncClient.downloadAndSyncCatalog(
            dao = dao,
            remoteUrl = targetUrl,
            onProgress = onProgress,
        )
        result.onSuccess { summary ->
            settingsStore.markFullCatalogSynced(totalInRoom = summary.totalInRoom)
        }
        return result
    }

    suspend fun searchRoomCatalog(
        rawQuery: String,
        byGeneric: Boolean,
        limit: Int = 80,
    ): List<VariantSuggestion> = withContext(Dispatchers.IO) {
        val q = rawQuery.trim()
        if (q.length < 2) return@withContext emptyList()
        val escaped = escapeLike(q)
        val entities = if (byGeneric) {
            dao.searchCatalogByGeneric(
                exactQuery = q,
                prefixPattern = "$escaped%",
                pattern = "%$escaped%",
                limit = limit,
            )
        } else {
            dao.searchCatalogByBrand(
                exactQuery = q,
                prefixPattern = "$escaped%",
                pattern = "%$escaped%",
                limit = limit,
            )
        }
        entities.map { it.toVariantSuggestion() }
    }

    suspend fun findAlternativeBrandsInRoom(
        genericName: String,
        preferredStrength: String = "",
    ): List<VariantSuggestion> = withContext(Dispatchers.IO) {
        if (genericName.isBlank()) return@withContext emptyList()
        dao.findAlternativesByGeneric(
            genericName = genericName.trim(),
            preferredStrength = preferredStrength.trim(),
            limit = 150,
        ).map { it.toVariantSuggestion() }
    }

    suspend fun getRoomCatalogDetail(variant: VariantSuggestion): CachedMedicineRecord? =
        withContext(Dispatchers.IO) {
            val entity = dao.findCatalogByExactVariant(
                brandName = variant.brandName.trim(),
                strength = variant.strength.trim(),
                dosageForm = variant.dosageForm.trim(),
            ) ?: return@withContext null

            val alternatives = if (entity.genericName.isNotBlank()) {
                dao.findAlternativesByGeneric(entity.genericName, entity.strength, 80)
                    .map { alt ->
                        AlternativeBrand(
                            brandName = alt.brandName,
                            strengthAndForm = listOf(alt.strength, alt.dosageForm)
                                .filter { it.isNotBlank() }
                                .joinToString(" "),
                            company = alt.manufacturer,
                            approxMrpBdt = if (alt.unitPriceBdt > 0.0) {
                                String.format(Locale.US, "৳%.2f/pc", alt.unitPriceBdt)
                            } else {
                                "Price unavailable"
                            },
                            packInfo = alt.packInfo,
                            priceUncertain = alt.unitPriceBdt <= 0.0,
                        )
                    }
            } else {
                emptyList()
            }

            val cachedMeta = dao.getMedicineByKey(variant.cacheKey)
                ?: dao.findMedicineByExactVariant(entity.brandName, entity.strength, entity.dosageForm)
            val detail = MedicineDetailPayload(
                searchedBrand = entity.brandName,
                genericName = entity.genericName,
                strength = entity.strength,
                dosageForm = entity.dosageForm,
                alternatives = alternatives,
                uses = entity.indication?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                adultDose = DosageSection(
                    isAvailable = !entity.adultDose.isNullOrBlank(),
                    summary = entity.adultDose.orEmpty(),
                ),
                childDose = DosageSection(
                    isAvailable = !entity.childDose.isNullOrBlank(),
                    summary = entity.childDose ?: "Not recommended / Consult a physician for pediatric dosing.",
                ),
                dataNote = entity.counselingNote,
                approxMrpBdt = if (entity.unitPriceBdt > 0.0) {
                    String.format(Locale.US, "৳%.2f/pc", entity.unitPriceBdt)
                } else {
                    null
                },
                packInfo = entity.packInfo,
                manufacturer = entity.manufacturer.takeIf { it.isNotBlank() },
                precautions = entity.counselingNote,
                lastOnlineUpdatedAt = entity.lastUpdated,
                liveSourceUrl = entity.sourceUrl,
            )

            CachedMedicineRecord(
                cacheKey = cachedMeta?.cacheKey ?: variant.cacheKey,
                detail = detail,
                isBookmarked = cachedMeta?.isBookmarked ?: false,
                lastAccessedAt = System.currentTimeMillis(),
                updatedAt = entity.lastUpdated,
                sourceModel = entity.source,
                webGrounded = entity.source.equals("Live Web", ignoreCase = true),
                loadedFromCache = true,
                unitPriceBdt = entity.unitPriceBdt,
                stripPriceBdt = entity.stripPriceBdt,
                packSize = entity.packInfo,
                lastUpdated = entity.lastUpdated,
                priceSource = entity.source,
                customNote = cachedMeta?.customNote,
            )
        }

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

    /**
     * Searches MedEx BD live and automatically learns/upserts hits into Room (`medicines`)
     * so future searches work offline immediately.
     */
    suspend fun searchLiveOnlineBrands(rawQuery: String): LiveFetchResult<List<VariantSuggestion>> =
        withContext(Dispatchers.IO) {
            when (val res = liveCatalogClient.searchLiveBrands(rawQuery)) {
                is LiveFetchResult.Failure -> res
                is LiveFetchResult.Success -> {
                    if (res.data.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        val entities = res.data.map { hit ->
                            val existing = dao.findCatalogByExactVariant(hit.brandName, hit.strength, hit.dosageForm)
                            val parsedUnit = parseUnitPrice(hit.approxMrpBdt)
                            val id = existing?.id ?: RemoteCatalogSyncClient.buildMedicineId(
                                hit.brandName,
                                hit.strength,
                                hit.dosageForm,
                                hit.manufacturer,
                            )
                            MedicineEntity(
                                id = id,
                                brandName = hit.brandName,
                                strength = hit.strength,
                                dosageForm = hit.dosageForm,
                                genericName = hit.genericName.ifBlank { existing?.genericName.orEmpty() },
                                manufacturer = hit.manufacturer.ifBlank { existing?.manufacturer.orEmpty() },
                                unitPriceBdt = if (parsedUnit > 0.0) parsedUnit else existing?.unitPriceBdt ?: 0.0,
                                stripPriceBdt = if (parsedUnit > 0.0) {
                                    RemoteCatalogSyncClient.computeDefaultStripPrice(parsedUnit, hit.dosageForm)
                                } else {
                                    existing?.stripPriceBdt
                                },
                                packInfo = hit.packInfo ?: existing?.packInfo,
                                indication = existing?.indication,
                                adultDose = existing?.adultDose,
                                childDose = existing?.childDose,
                                counselingNote = existing?.counselingNote,
                                sourceUrl = existing?.sourceUrl,
                                lastUpdated = now,
                                source = "Live Web",
                            )
                        }
                        dao.upsertCatalogMedicines(entities)
                    }
                    res
                }
            }
        }

    /**
     * Fetches the latest BDT price & full details using MedEx BD live HTML first,
     * falling back to OpenRouter `:online` / `perplexity/sonar` web search if configured.
     * Always auto-upserts into BOTH `medicines` and `cached_medicines`, preserving bookmarks & notes.
     * If offline/unreachable and an existing cached record is available, returns it marked offline fallback.
     */
    suspend fun refreshLiveMedicineOnline(
        variant: VariantSuggestion,
        existingRecord: CachedMedicineRecord? = null,
        settings: AppSettings? = null,
    ): LiveFetchResult<CachedMedicineRecord> = withContext(Dispatchers.IO) {
        var mismatchReason: String? = null
        val enrichedVariant = if (variant.sourceUrl.isNullOrBlank()) {
            val linked = existingRecord?.detail?.liveSourceUrl?.takeIf { it.startsWith("https://") }
                ?: catalogDb?.getBrandSourceUrl(variant)
            if (!linked.isNullOrBlank()) variant.copy(sourceUrl = linked) else variant
        } else {
            variant
        }
        val medExResult = liveCatalogClient.fetchLiveMedicineDetail(enrichedVariant)
        if (medExResult is LiveFetchResult.Success) {
            val bundle = medExResult.data
            val isExactMatch = LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = variant,
                candidateBrand = bundle.detail.searchedBrand,
                candidateStrength = bundle.detail.strength,
                candidateForm = bundle.detail.dosageForm,
            )
            if (!isExactMatch) {
                mismatchReason = "Online listing did not match ${variant.brandName} ${variant.strength}."
            } else {
                catalogDb?.applyLiveMedicineBundle(bundle)

                val catalogRefreshedAlts = catalogDb?.loadMedicineDetail(variant)?.detail?.alternatives.orEmpty()
                val existingAlts = existingRecord?.detail?.alternatives.orEmpty()
                val fallbackManufacturer = bundle.detail.manufacturer
                    ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                    ?: existingRecord?.detail?.manufacturer?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                    ?: variant.manufacturer.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }

                val now = bundle.detail.lastOnlineUpdatedAt ?: System.currentTimeMillis()
                val parsedUnit = parseUnitPrice(bundle.detail.approxMrpBdt)
                val existingUnit = existingRecord?.unitPriceBdt?.takeIf { it > 0.0 }
                    ?: parseUnitPrice(existingRecord?.detail?.approxMrpBdt)
                val effectiveUnitPrice = if (parsedUnit > 0.0) parsedUnit else existingUnit
                val effectiveStripPrice = if (parsedUnit > 0.0) {
                    RemoteCatalogSyncClient.computeDefaultStripPrice(parsedUnit, bundle.detail.dosageForm)
                } else {
                    existingRecord?.stripPriceBdt
                        ?: RemoteCatalogSyncClient.computeDefaultStripPrice(effectiveUnitPrice, bundle.detail.dosageForm)
                }
                val effectivePackInfo = if (parsedUnit > 0.0) {
                    bundle.detail.packInfo ?: existingRecord?.packSize
                } else {
                    existingRecord?.packSize ?: bundle.detail.packInfo
                }
                val mergedAlternatives = mergeAlternativesPreservingCompanies(
                    searchedBrand = bundle.detail.searchedBrand.ifBlank { variant.brandName },
                    searchedManufacturer = fallbackManufacturer.orEmpty(),
                    primary = bundle.detail.alternatives,
                    fallbacks = catalogRefreshedAlts + existingAlts,
                )
                val safeDetail = bundle.detail.copy(
                    manufacturer = fallbackManufacturer,
                    alternatives = mergedAlternatives,
                    approxMrpBdt = if (parsedUnit > 0.0) {
                        bundle.detail.approxMrpBdt
                    } else {
                        existingRecord?.detail?.approxMrpBdt ?: bundle.detail.approxMrpBdt
                    },
                    packInfo = effectivePackInfo,
                    lastOnlineUpdatedAt = now,
                )

                // Auto-learn brand + all same-strength alternates into Room `medicines` table
                val catalogEntities = ArrayList<MedicineEntity>()
                val primaryId = dao.findCatalogByExactVariant(
                    safeDetail.searchedBrand,
                    safeDetail.strength,
                    safeDetail.dosageForm,
                )?.id ?: RemoteCatalogSyncClient.buildMedicineId(
                    safeDetail.searchedBrand,
                    safeDetail.strength,
                    safeDetail.dosageForm,
                    safeDetail.manufacturer.orEmpty(),
                )
                catalogEntities.add(
                    MedicineEntity(
                        id = primaryId,
                        brandName = safeDetail.searchedBrand.ifBlank { variant.brandName },
                        strength = safeDetail.strength.ifBlank { variant.strength },
                        dosageForm = safeDetail.dosageForm.ifBlank { variant.dosageForm },
                        genericName = safeDetail.genericName.ifBlank { variant.genericName },
                        manufacturer = safeDetail.manufacturer.orEmpty().ifBlank { variant.manufacturer },
                        unitPriceBdt = effectiveUnitPrice,
                        stripPriceBdt = effectiveStripPrice,
                        packInfo = effectivePackInfo,
                        indication = safeDetail.uses.joinToString("\n").takeIf { it.isNotBlank() },
                        adultDose = safeDetail.adultDose.summary.takeIf { it.isNotBlank() },
                        childDose = safeDetail.childDose.summary.takeIf { it.isNotBlank() },
                        counselingNote = safeDetail.precautions,
                        sourceUrl = safeDetail.liveSourceUrl,
                        lastUpdated = now,
                        source = "Live Web",
                    ),
                )
                bundle.syncedBrands.take(120).forEach { row ->
                    val rowUnit = parseUnitPrice(row.unitPriceDisplay)
                    val rowId = RemoteCatalogSyncClient.buildMedicineId(
                        row.brandName,
                        row.strength,
                        row.dosageForm,
                        row.company,
                    )
                    catalogEntities.add(
                        MedicineEntity(
                            id = rowId,
                            brandName = row.brandName,
                            strength = row.strength,
                            dosageForm = row.dosageForm,
                            genericName = safeDetail.genericName.ifBlank { variant.genericName },
                            manufacturer = row.company,
                            unitPriceBdt = rowUnit,
                            stripPriceBdt = RemoteCatalogSyncClient.computeDefaultStripPrice(rowUnit, row.dosageForm),
                            packInfo = row.packInfo,
                            sourceUrl = row.url.takeIf { it.startsWith("https://") },
                            lastUpdated = now,
                            source = "Live Web",
                        ),
                    )
                }
                dao.upsertCatalogMedicines(catalogEntities.distinctBy { it.id })

                val saved = upsertCachedDetailRecord(
                    variant = variant,
                    detail = safeDetail,
                    existingRecord = existingRecord,
                    unitPrice = effectiveUnitPrice,
                    stripPrice = effectiveStripPrice,
                    packSize = effectivePackInfo,
                    sourceModel = OfflineCatalogDatabase.LIVE_SYNCED_CATALOG_LABEL,
                    priceSource = if (parsedUnit > 0.0) "Live Web" else (existingRecord?.priceSource ?: "Live Web"),
                    now = now,
                )
                return@withContext LiveFetchResult.Success(saved)
            }
        }

        // Secondary live lookup: OpenRouter :online / perplexity/sonar web search if API key is set
        val openRouterKey = settings?.apiKeyFor(AiProvider.OPENROUTER).orEmpty()
        if (settings != null && openRouterKey.isNotBlank()) {
            val queryLabel = listOf(variant.brandName, variant.strength, variant.dosageForm)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            when (val webRes = openRouterClient.fetchLiveMarketPriceViaOpenRouter(queryLabel, variant.manufacturer, settings)) {
                is ApiResult.Success -> {
                    val live = webRes.data
                    val isExactOpenRouterMatch = LiveMedicineCatalogClient.isSameMedicineMatch(
                        requested = variant,
                        candidateBrand = live.brandName.ifBlank { variant.brandName },
                        candidateStrength = live.strength.ifBlank { variant.strength },
                        candidateForm = live.dosageForm.ifBlank { variant.dosageForm },
                    )
                    if (!isExactOpenRouterMatch) {
                        mismatchReason = "Web search returned a different medicine (${live.brandName} ${live.strength})."
                    } else {
                        val now = System.currentTimeMillis()
                        val existingUnit = existingRecord?.unitPriceBdt?.takeIf { it > 0.0 }
                            ?: parseUnitPrice(existingRecord?.detail?.approxMrpBdt)
                        val effectiveUnitPrice = if (live.unitPriceBdt > 0.0) live.unitPriceBdt else existingUnit
                        val unitStr = if (live.unitPriceBdt > 0.0) {
                            String.format(Locale.US, "৳%.2f/pc", live.unitPriceBdt)
                        } else {
                            null
                        }
                        val stripVal = if (live.unitPriceBdt > 0.0) {
                            live.stripPriceBdt
                                ?: RemoteCatalogSyncClient.computeDefaultStripPrice(live.unitPriceBdt, live.dosageForm.ifBlank { variant.dosageForm })
                        } else {
                            existingRecord?.stripPriceBdt
                                ?: RemoteCatalogSyncClient.computeDefaultStripPrice(effectiveUnitPrice, live.dosageForm.ifBlank { variant.dosageForm })
                        }
                        val packText = live.packInfo?.takeIf { it.isNotBlank() }
                            ?: if (live.unitPriceBdt > 0.0 && stripVal != null && stripVal > 0.0) {
                                String.format(Locale.US, "10's strip: ৳ %.2f", stripVal)
                            } else {
                                existingRecord?.packSize ?: existingRecord?.detail?.packInfo
                            }

                        val existingAlts = existingRecord?.detail?.alternatives.orEmpty()
                        val catalogFallbackAlts = catalogDb?.loadMedicineDetail(variant)?.detail?.alternatives.orEmpty()
                        val combinedFallbackAlts = existingAlts + catalogFallbackAlts
                        val resolvedMaker = live.manufacturer.ifBlank {
                            existingRecord?.detail?.manufacturer.orEmpty().ifBlank { variant.manufacturer }
                        }
                        val targetBrandName = live.brandName.ifBlank { variant.brandName }
                        val livePrimaryAlts = buildList {
                            if (unitStr != null || resolvedMaker.isNotBlank()) {
                                add(
                                    AlternativeBrand(
                                        brandName = targetBrandName,
                                        strengthAndForm = listOf(
                                            variant.strength.ifBlank { live.strength },
                                            variant.dosageForm.ifBlank { live.dosageForm },
                                        ).filter { it.isNotBlank() }.joinToString(" "),
                                        company = resolvedMaker,
                                        approxMrpBdt = unitStr ?: existingRecord?.detail?.approxMrpBdt ?: "Price unavailable",
                                        packInfo = packText,
                                        priceUncertain = unitStr == null,
                                    ),
                                )
                            }
                            live.alternatives.filter { it.isNotBlank() }.forEach { altName ->
                                add(
                                    AlternativeBrand(
                                        brandName = altName.trim(),
                                        strengthAndForm = listOf(live.strength, live.dosageForm).filter { it.isNotBlank() }.joinToString(" "),
                                        company = "",
                                        approxMrpBdt = "Price unavailable",
                                    ),
                                )
                            }
                        }
                        val mergedAlts = mergeAlternativesPreservingCompanies(
                            searchedBrand = variant.brandName.ifBlank { live.brandName },
                            searchedManufacturer = resolvedMaker,
                            primary = livePrimaryAlts,
                            fallbacks = combinedFallbackAlts,
                        )

                        val detail = MedicineDetailPayload(
                            searchedBrand = variant.brandName.ifBlank { live.brandName },
                            genericName = live.genericName.ifBlank { variant.genericName },
                            strength = variant.strength.ifBlank { live.strength },
                            dosageForm = variant.dosageForm.ifBlank { live.dosageForm },
                            therapeuticClass = existingRecord?.detail?.therapeuticClass.orEmpty(),
                            alternatives = mergedAlts,
                            uses = live.indication.takeIf { it.isNotBlank() }?.let { listOf(it) }
                                ?: existingRecord?.detail?.uses.orEmpty(),
                            adultDose = if (live.adultDose.isNotBlank()) {
                                DosageSection(isAvailable = true, summary = live.adultDose)
                            } else {
                                existingRecord?.detail?.adultDose ?: DosageSection()
                            },
                            childDose = if (live.childDose.isNotBlank()) {
                                DosageSection(isAvailable = true, summary = live.childDose)
                            } else {
                                existingRecord?.detail?.childDose ?: DosageSection(isAvailable = false, summary = "Consult a physician for pediatric dosing.")
                            },
                            dataNote = "Verified via OpenRouter live web search (${webRes.modelUsed})",
                            approxMrpBdt = unitStr ?: existingRecord?.detail?.approxMrpBdt,
                            packInfo = packText ?: existingRecord?.detail?.packInfo,
                            manufacturer = live.manufacturer.ifBlank { variant.manufacturer }.takeIf { it.isNotBlank() },
                            precautions = live.counselingNote.takeIf { it.isNotBlank() } ?: existingRecord?.detail?.precautions,
                            lastOnlineUpdatedAt = now,
                        )

                        val catId = dao.findCatalogByExactVariant(
                            detail.searchedBrand,
                            detail.strength,
                            detail.dosageForm,
                        )?.id ?: RemoteCatalogSyncClient.buildMedicineId(
                            detail.searchedBrand,
                            detail.strength,
                            detail.dosageForm,
                            detail.manufacturer.orEmpty(),
                        )
                        dao.upsertCatalogMedicine(
                            MedicineEntity(
                                id = catId,
                                brandName = detail.searchedBrand,
                                strength = detail.strength,
                                dosageForm = detail.dosageForm,
                                genericName = detail.genericName,
                                manufacturer = detail.manufacturer.orEmpty(),
                                unitPriceBdt = effectiveUnitPrice,
                                stripPriceBdt = stripVal,
                                packInfo = packText,
                                indication = live.indication.takeIf { it.isNotBlank() },
                                adultDose = live.adultDose.takeIf { it.isNotBlank() },
                                childDose = live.childDose.takeIf { it.isNotBlank() },
                                counselingNote = live.counselingNote.takeIf { it.isNotBlank() },
                                lastUpdated = now,
                                source = "Live Web",
                            ),
                        )

                        val saved = upsertCachedDetailRecord(
                            variant = variant,
                            detail = detail,
                            existingRecord = existingRecord,
                            unitPrice = effectiveUnitPrice,
                            stripPrice = stripVal,
                            packSize = packText,
                            sourceModel = webRes.modelUsed,
                            priceSource = if (live.unitPriceBdt > 0.0) "Live Web" else (existingRecord?.priceSource ?: "Live Web"),
                            now = now,
                        )
                        return@withContext LiveFetchResult.Success(saved)
                    }
                }
                is ApiResult.Failure -> Unit
            }
        }

        // Safe offline fallback: never break or shift the screen when offline if we already have cached data.
        if (existingRecord != null) {
            return@withContext LiveFetchResult.Success(
                existingRecord.copy(isOfflineFallback = true),
            )
        }
        if (mismatchReason != null) {
            return@withContext LiveFetchResult.Failure(mismatchReason)
        }
        when (medExResult) {
            is LiveFetchResult.Failure -> medExResult
            is LiveFetchResult.Success -> LiveFetchResult.Failure("Live price unavailable.")
        }
    }

    /**
     * Persists a pharmacist-entered manual price update across Room `medicines`,
     * Room `cached_medicines`, and the writable offline catalog DB without altering
     * the medicine's identity, bookmarks, or custom notes.
     */
    suspend fun saveManualPriceUpdate(
        record: CachedMedicineRecord,
        unitPriceBdt: Double,
        stripPriceBdt: Double?,
        packInfo: String?,
    ): CachedMedicineRecord = withContext(Dispatchers.IO) {
        require(unitPriceBdt > 0.0) { "Unit price must be greater than zero." }
        val now = System.currentTimeMillis()
        val unitText = String.format(Locale.US, "৳%.2f/pc", unitPriceBdt)
        val resolvedStrip = stripPriceBdt?.takeIf { it > 0.0 }
            ?: RemoteCatalogSyncClient.computeDefaultStripPrice(unitPriceBdt, record.detail.dosageForm)
        val resolvedPack = packInfo?.trim()?.takeIf { it.isNotBlank() }
            ?: if (resolvedStrip != null && resolvedStrip > 0.0) {
                String.format(Locale.US, "10's strip: ৳ %.2f", resolvedStrip)
            } else {
                record.packSize ?: record.detail.packInfo
            }

        val updatedAlts = record.detail.alternatives.map { alt ->
            if (alt.brandName.equals(record.detail.searchedBrand, ignoreCase = true)) {
                alt.copy(
                    approxMrpBdt = unitText,
                    packInfo = resolvedPack ?: alt.packInfo,
                    priceUncertain = false,
                )
            } else {
                alt
            }
        }
        val updatedDetail = record.detail.copy(
            approxMrpBdt = unitText,
            packInfo = resolvedPack,
            alternatives = updatedAlts,
            lastOnlineUpdatedAt = now,
        )

        val variant = VariantSuggestion(
            brandName = record.detail.searchedBrand,
            genericName = record.detail.genericName,
            strength = record.detail.strength,
            dosageForm = record.detail.dosageForm,
            manufacturer = record.detail.manufacturer.orEmpty(),
            dar = record.detail.dar,
        )
        catalogDb?.updateManualBrandPrice(
            variant = variant,
            unitPriceBdt = unitPriceBdt,
            stripPriceBdt = resolvedStrip,
            packInfo = resolvedPack,
            updatedAt = now,
        )

        val catId = dao.findCatalogByExactVariant(
            updatedDetail.searchedBrand,
            updatedDetail.strength,
            updatedDetail.dosageForm,
        )?.id ?: RemoteCatalogSyncClient.buildMedicineId(
            updatedDetail.searchedBrand,
            updatedDetail.strength,
            updatedDetail.dosageForm,
            updatedDetail.manufacturer.orEmpty(),
        )
        dao.upsertCatalogMedicine(
            MedicineEntity(
                id = catId,
                brandName = updatedDetail.searchedBrand,
                strength = updatedDetail.strength,
                dosageForm = updatedDetail.dosageForm,
                genericName = updatedDetail.genericName,
                manufacturer = updatedDetail.manufacturer.orEmpty(),
                unitPriceBdt = unitPriceBdt,
                stripPriceBdt = resolvedStrip,
                packInfo = resolvedPack,
                indication = updatedDetail.uses.joinToString("\n").takeIf { it.isNotBlank() },
                adultDose = updatedDetail.adultDose.summary.takeIf { it.isNotBlank() },
                childDose = updatedDetail.childDose.summary.takeIf { it.isNotBlank() },
                counselingNote = updatedDetail.precautions,
                sourceUrl = updatedDetail.liveSourceUrl,
                lastUpdated = now,
                source = "Manual Verified",
            ),
        )

        upsertCachedDetailRecord(
            variant = variant,
            detail = updatedDetail,
            existingRecord = record,
            unitPrice = unitPriceBdt,
            stripPrice = resolvedStrip,
            packSize = resolvedPack,
            sourceModel = "Manual Verified",
            priceSource = "Manual Verified",
            now = now,
        ).copy(isOfflineFallback = false)
    }

    /**
     * Searches OpenRouter `:online` web search when offline catalog & MedEx search return 0 matches,
     * auto-saving the result directly into Room `medicines` so it works offline afterward.
     */
    suspend fun searchLiveMarketViaOpenRouterFallback(
        query: String,
        settings: AppSettings,
    ): ApiResult<List<VariantSuggestion>> = withContext(Dispatchers.IO) {
        when (val res = openRouterClient.fetchLiveMarketPriceViaOpenRouter(query, null, settings)) {
            is ApiResult.Failure -> res
            is ApiResult.Success -> {
                val live = res.data
                val now = System.currentTimeMillis()
                val stripVal = live.stripPriceBdt
                    ?: RemoteCatalogSyncClient.computeDefaultStripPrice(live.unitPriceBdt, live.dosageForm)
                val id = RemoteCatalogSyncClient.buildMedicineId(
                    live.brandName,
                    live.strength,
                    live.dosageForm,
                    live.manufacturer,
                )
                dao.upsertCatalogMedicine(
                    MedicineEntity(
                        id = id,
                        brandName = live.brandName,
                        strength = live.strength,
                        dosageForm = live.dosageForm,
                        genericName = live.genericName,
                        manufacturer = live.manufacturer,
                        unitPriceBdt = live.unitPriceBdt,
                        stripPriceBdt = stripVal,
                        packInfo = live.packInfo,
                        indication = live.indication.takeIf { it.isNotBlank() },
                        adultDose = live.adultDose.takeIf { it.isNotBlank() },
                        childDose = live.childDose.takeIf { it.isNotBlank() },
                        counselingNote = live.counselingNote.takeIf { it.isNotBlank() },
                        lastUpdated = now,
                        source = "Live Web",
                    ),
                )
                val suggestion = VariantSuggestion(
                    brandName = live.brandName,
                    genericName = live.genericName,
                    strength = live.strength,
                    dosageForm = live.dosageForm,
                    manufacturer = live.manufacturer,
                    approxMrpBdt = if (live.unitPriceBdt > 0.0) {
                        String.format(Locale.US, "৳%.2f/pc", live.unitPriceBdt)
                    } else null,
                    packInfo = live.packInfo,
                )
                ApiResult.Success(listOf(suggestion), res.modelUsed, true)
            }
        }
    }

    /**
     * Fetches or returns cached AI Clinical & Dosage Guide for a generic and stores it in Room.
     */
    suspend fun getOrFetchClinicalDosageGuide(
        genericName: String,
        strength: String,
        dosageForm: String,
        settings: AppSettings,
        forceRefresh: Boolean = false,
    ): ApiResult<AiClinicalGuidePayload> = withContext(Dispatchers.IO) {
        if (!forceRefresh && genericName.isNotBlank()) {
            val cached = dao.getCachedGuideForGeneric(genericName.trim())
            if (cached != null && !cached.indication.isNullOrBlank()) {
                return@withContext ApiResult.Success(
                    data = AiClinicalGuidePayload(
                        indication = cached.indication.orEmpty(),
                        adultDose = cached.adultDose.orEmpty(),
                        childDose = cached.childDose.orEmpty(),
                        counselingNote = cached.counselingNote.orEmpty(),
                    ),
                    modelUsed = "Local Cache",
                    webGrounded = false,
                )
            }
        }
        when (val api = openRouterClient.fetchClinicalDosageGuide(genericName, strength, dosageForm, settings)) {
            is ApiResult.Failure -> api
            is ApiResult.Success -> {
                if (genericName.isNotBlank()) {
                    dao.updateClinicalGuideForGeneric(
                        genericName = genericName.trim(),
                        indication = api.data.indication.takeIf { it.isNotBlank() },
                        adultDose = api.data.adultDose.takeIf { it.isNotBlank() },
                        childDose = api.data.childDose.takeIf { it.isNotBlank() },
                        counselingNote = api.data.counselingNote.takeIf { it.isNotBlank() },
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                api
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
                // Also mirror live MedEx brands into Room `medicines` table
                val now = System.currentTimeMillis()
                val roomEntities = pkg.brands.take(100).map { row ->
                    val unit = parseUnitPrice(row.unitPriceDisplay)
                    MedicineEntity(
                        id = RemoteCatalogSyncClient.buildMedicineId(row.brandName, row.strength, row.dosageForm, row.company),
                        brandName = row.brandName,
                        strength = row.strength,
                        dosageForm = row.dosageForm,
                        genericName = pkg.genericName,
                        manufacturer = row.company,
                        unitPriceBdt = unit,
                        stripPriceBdt = RemoteCatalogSyncClient.computeDefaultStripPrice(unit, row.dosageForm),
                        packInfo = row.packInfo,
                        indication = pkg.indicationText.takeIf { it.isNotBlank() },
                        sourceUrl = row.url.takeIf { it.startsWith("https://") },
                        lastUpdated = now,
                        source = "Live Web",
                    )
                }
                if (roomEntities.isNotEmpty()) {
                    dao.upsertCatalogMedicines(roomEntities.distinctBy { it.id })
                }
            } else {
                failedCount++
            }
            onProgress(idx + 1, targetGenerics.size)
        }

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
                    val freshUnit = parseUnitPrice(fresh.detail.approxMrpBdt)
                    dao.upsertMedicine(
                        entity.copy(
                            therapeuticClass = fresh.detail.therapeuticClass.ifBlank { entity.therapeuticClass },
                            detailJson = detailAdapter.toJson(fresh.detail),
                            updatedAt = fresh.updatedAt,
                            lastUpdated = fresh.updatedAt,
                            unitPriceBdt = if (freshUnit > 0.0) freshUnit else entity.unitPriceBdt,
                            stripPriceBdt = RemoteCatalogSyncClient.computeDefaultStripPrice(
                                if (freshUnit > 0.0) freshUnit else entity.unitPriceBdt,
                                entity.dosageForm,
                            ),
                            packSize = fresh.detail.packInfo ?: entity.packSize,
                            priceSource = "Live Web",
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

    suspend fun getManualPreserveKeys(): Set<String> = withContext(Dispatchers.IO) {
        val keys = HashSet<String>()
        fun norm(s: String): String = s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        fun normStr(s: String): String = s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "").replace("gm", "g")
        dao.getAllMedicines()
            .filter { it.priceSource.equals("Manual Verified", ignoreCase = true) }
            .forEach { m ->
                keys.add("${norm(m.brandName)}|${normStr(m.strength)}|${norm(m.dosageForm)}")
            }
        keys
    }

    suspend fun runMultiSourceCatalogSync(
        sources: Set<com.example.data.remote.CatalogDataSource>,
        remoteUrl: String,
        onProgress: (com.example.data.remote.MultiSourceSyncProgress) -> Unit = {},
    ): com.example.data.remote.MultiSourceSyncProgress = withContext(Dispatchers.IO) {
        val db = catalogDb ?: return@withContext com.example.data.remote.MultiSourceSyncProgress(
            isCompleted = true,
            statusMessage = "Offline catalog database is not ready.",
        )
        val preserveKeys = getManualPreserveKeys()
        val result = multiSourceUpdater.syncSelectedSources(
            catalogDb = db,
            sources = sources,
            manualPreserveKeys = preserveKeys,
            remoteJsonSync = {
                if (remoteUrl.isBlank()) {
                    0
                } else {
                    val res = syncFullRemoteCatalog(remoteUrl)
                    res.getOrNull()?.syncedCount ?: 0
                }
            },
            onProgress = onProgress,
        )
        if (!result.isCancelled) {
            settingsStore.markDbChecked("Multi-Source")
        }
        result
    }

    fun pauseMultiSourceSync() = multiSourceUpdater.pause()

    fun resumeMultiSourceSync() = multiSourceUpdater.resume()

    fun cancelMultiSourceSync() = multiSourceUpdater.cancel()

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
            val escaped = escapeLike(normalized)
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
                    approxMrpBdt = if (entity.unitPriceBdt > 0.0) {
                        String.format(Locale.US, "৳%.2f/pc", entity.unitPriceBdt)
                    } else {
                        matchedBrand?.approxMrpBdt
                    },
                    packInfo = entity.packSize ?: matchedBrand?.packInfo,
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
                val cachedRecord = existing.toRecord(overrideDetail = detail, overrideAccessed = now)
                if (cachedRecord != null) {
                    return@withContext RepoResult.Success(cachedRecord)
                }
            }
        }

        when (val api = openRouterClient.getMedicineDetail(variant, settings)) {
            is ApiResult.Failure -> RepoResult.Error(api.error)
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                val preservedBookmark = existing?.isBookmarked ?: false
                val existingDetail = existing?.let { runCatching { detailAdapter.fromJson(it.detailJson) }.getOrNull() }
                val catalogDetail = catalogDb?.loadMedicineDetail(variant)?.detail
                val resolvedManufacturer = api.data.manufacturer?.takeIf { it.isNotBlank() }
                    ?: existingDetail?.manufacturer?.takeIf { it.isNotBlank() }
                    ?: catalogDetail?.manufacturer?.takeIf { it.isNotBlank() }
                    ?: variant.manufacturer.takeIf { it.isNotBlank() }
                val mergedAlts = mergeAlternativesPreservingCompanies(
                    searchedBrand = api.data.searchedBrand.ifBlank { variant.brandName },
                    searchedManufacturer = resolvedManufacturer.orEmpty(),
                    primary = api.data.alternatives,
                    fallbacks = existingDetail?.alternatives.orEmpty() + catalogDetail?.alternatives.orEmpty(),
                )
                val resolvedDetail = api.data.copy(
                    manufacturer = resolvedManufacturer,
                    alternatives = mergedAlts,
                    approxMrpBdt = api.data.approxMrpBdt ?: existingDetail?.approxMrpBdt ?: catalogDetail?.approxMrpBdt,
                    packInfo = api.data.packInfo ?: existingDetail?.packInfo ?: catalogDetail?.packInfo,
                    dar = api.data.dar ?: existingDetail?.dar ?: catalogDetail?.dar ?: variant.dar,
                )
                val unitPrice = parseUnitPrice(resolvedDetail.approxMrpBdt ?: variant.approxMrpBdt)
                val stripPrice = RemoteCatalogSyncClient.computeDefaultStripPrice(unitPrice, resolvedDetail.dosageForm.ifBlank { variant.dosageForm })
                val priceSource = if (api.webGrounded) "Live Web" else "Local Cache"
                if (settings.saveHistory || existing != null) {
                    val entity = CachedMedicineEntity(
                        cacheKey = key,
                        brandName = resolvedDetail.searchedBrand.ifBlank { variant.brandName },
                        genericName = resolvedDetail.genericName.ifBlank { variant.genericName },
                        strength = resolvedDetail.strength.ifBlank { variant.strength },
                        dosageForm = resolvedDetail.dosageForm.ifBlank { variant.dosageForm },
                        therapeuticClass = resolvedDetail.therapeuticClass,
                        detailJson = detailAdapter.toJson(resolvedDetail),
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = api.modelUsed,
                        webGrounded = api.webGrounded,
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = stripPrice,
                        packSize = resolvedDetail.packInfo ?: variant.packInfo,
                        lastUpdated = now,
                        priceSource = priceSource,
                        customNote = existing?.customNote,
                    )
                    dao.upsertMedicine(entity)
                }
                RepoResult.Success(
                    CachedMedicineRecord(
                        cacheKey = key,
                        detail = resolvedDetail,
                        isBookmarked = preservedBookmark,
                        lastAccessedAt = now,
                        updatedAt = now,
                        sourceModel = api.modelUsed,
                        webGrounded = api.webGrounded,
                        loadedFromCache = false,
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = stripPrice,
                        packSize = resolvedDetail.packInfo ?: variant.packInfo,
                        lastUpdated = now,
                        priceSource = priceSource,
                        customNote = existing?.customNote,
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
                val unitPrice = if (record.unitPriceBdt > 0.0) record.unitPriceBdt else parseUnitPrice(record.detail.approxMrpBdt)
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
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = record.stripPriceBdt
                            ?: RemoteCatalogSyncClient.computeDefaultStripPrice(unitPrice, record.detail.dosageForm),
                        packSize = record.packSize ?: record.detail.packInfo,
                        lastUpdated = record.lastUpdated.takeIf { it > 0L } ?: record.updatedAt,
                        priceSource = record.priceSource,
                        customNote = record.customNote,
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
                val unitPrice = if (record.unitPriceBdt > 0.0) record.unitPriceBdt else parseUnitPrice(record.detail.approxMrpBdt)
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
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = record.stripPriceBdt
                            ?: RemoteCatalogSyncClient.computeDefaultStripPrice(unitPrice, record.detail.dosageForm),
                        packSize = record.packSize ?: record.detail.packInfo,
                        lastUpdated = record.lastUpdated.takeIf { it > 0L } ?: record.updatedAt,
                        priceSource = record.priceSource,
                        customNote = record.customNote,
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
                    val unitPrice = parseUnitPrice(entry.detail.approxMrpBdt)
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
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = RemoteCatalogSyncClient.computeDefaultStripPrice(unitPrice, entry.detail.dosageForm),
                        packSize = entry.detail.packInfo,
                        lastUpdated = entry.updatedAt,
                        priceSource = if (entry.webGrounded) "Live Web" else "Local Cache",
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

    private suspend fun upsertCachedDetailRecord(
        variant: VariantSuggestion,
        detail: MedicineDetailPayload,
        existingRecord: CachedMedicineRecord?,
        unitPrice: Double,
        stripPrice: Double?,
        packSize: String?,
        sourceModel: String,
        priceSource: String,
        now: Long,
    ): CachedMedicineRecord {
        val computedKey = listOf(
            detail.searchedBrand,
            detail.genericName,
            detail.strength,
            detail.dosageForm,
        ).joinToString("|") { normalizeKey(it) }.ifBlank { variant.cacheKey }

        val canReuseExistingKey = existingRecord != null &&
            LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion(
                    brandName = existingRecord.detail.searchedBrand,
                    genericName = existingRecord.detail.genericName,
                    strength = existingRecord.detail.strength,
                    dosageForm = existingRecord.detail.dosageForm,
                ),
                candidateBrand = detail.searchedBrand,
                candidateStrength = detail.strength,
                candidateForm = detail.dosageForm,
            )

        val key = if (canReuseExistingKey) existingRecord.cacheKey else computedKey

        val existingDb = dao.getMedicineByKey(key)
            ?: dao.findMedicineByExactVariant(
                brandName = detail.searchedBrand.trim(),
                strength = detail.strength.trim(),
                dosageForm = detail.dosageForm.trim(),
            )
        val targetKey = existingDb?.cacheKey ?: key
        val preservedBookmark = if (canReuseExistingKey) {
            existingRecord.isBookmarked
        } else {
            existingDb?.isBookmarked ?: false
        }
        val preservedNote = if (canReuseExistingKey) {
            existingRecord.customNote ?: existingDb?.customNote
        } else {
            existingDb?.customNote
        }

        dao.upsertMedicine(
            CachedMedicineEntity(
                cacheKey = targetKey,
                brandName = detail.searchedBrand.ifBlank { variant.brandName },
                genericName = detail.genericName.ifBlank { variant.genericName },
                strength = detail.strength.ifBlank { variant.strength },
                dosageForm = detail.dosageForm.ifBlank { variant.dosageForm },
                therapeuticClass = detail.therapeuticClass,
                detailJson = detailAdapter.toJson(detail),
                isBookmarked = preservedBookmark,
                lastAccessedAt = now,
                updatedAt = now,
                sourceModel = sourceModel,
                webGrounded = true,
                unitPriceBdt = unitPrice,
                stripPriceBdt = stripPrice,
                packSize = packSize,
                lastUpdated = now,
                priceSource = priceSource,
                customNote = preservedNote,
            ),
        )

        return CachedMedicineRecord(
            cacheKey = targetKey,
            detail = detail,
            isBookmarked = preservedBookmark,
            lastAccessedAt = now,
            updatedAt = now,
            sourceModel = sourceModel,
            webGrounded = true,
            loadedFromCache = false,
            unitPriceBdt = unitPrice,
            stripPriceBdt = stripPrice,
            packSize = packSize,
            lastUpdated = now,
            priceSource = priceSource,
            customNote = preservedNote,
        )
    }

    private fun MedicineEntity.toVariantSuggestion(): VariantSuggestion = VariantSuggestion(
        brandName = brandName,
        genericName = genericName,
        strength = strength,
        dosageForm = dosageForm,
        manufacturer = manufacturer,
        approxMrpBdt = if (unitPriceBdt > 0.0) {
            String.format(Locale.US, "৳%.2f/pc", unitPriceBdt)
        } else {
            null
        },
        packInfo = packInfo,
    )

    private fun CachedMedicineEntity.toRecord(
        overrideDetail: MedicineDetailPayload? = null,
        overrideAccessed: Long = lastAccessedAt,
    ): CachedMedicineRecord? {
        val detail = overrideDetail ?: runCatching { detailAdapter.fromJson(detailJson) }.getOrNull() ?: return null
        val resolvedUnit = if (unitPriceBdt > 0.0) unitPriceBdt else parseUnitPrice(detail.approxMrpBdt)
        return CachedMedicineRecord(
            cacheKey = cacheKey,
            detail = detail,
            isBookmarked = isBookmarked,
            lastAccessedAt = overrideAccessed,
            updatedAt = updatedAt,
            sourceModel = sourceModel,
            webGrounded = webGrounded,
            loadedFromCache = true,
            unitPriceBdt = resolvedUnit,
            stripPriceBdt = stripPriceBdt ?: RemoteCatalogSyncClient.computeDefaultStripPrice(resolvedUnit, dosageForm),
            packSize = packSize ?: detail.packInfo,
            lastUpdated = lastUpdated.takeIf { it > 0L } ?: updatedAt,
            priceSource = priceSource,
            customNote = customNote,
        )
    }

    private fun parseUnitPrice(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        val m = Regex("""(\d+(?:,\d{3})*(?:\.\d+)?)""").find(raw) ?: return 0.0
        return m.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0
    }

    private fun escapeLike(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

    private fun normalizeKey(input: String): String =
        input.lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")

    companion object {
        internal fun mergeAlternativesPreservingCompanies(
            searchedBrand: String,
            searchedManufacturer: String,
            primary: List<AlternativeBrand>,
            fallbacks: List<AlternativeBrand>,
        ): List<AlternativeBrand> {
            fun cleanCo(raw: String): String {
                val trimmed = raw.trim()
                return if (trimmed.equals("Unknown", ignoreCase = true)) "" else trimmed
            }

            fun normToken(raw: String): String =
                raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

            fun exactKey(alt: AlternativeBrand): String =
                "${normToken(alt.brandName)}|${normToken(alt.strengthAndForm)}"

            fun brandKey(alt: AlternativeBrand): String = normToken(alt.brandName)

            val fallbackByExact = LinkedHashMap<String, AlternativeBrand>()
            val fallbackByBrand = LinkedHashMap<String, AlternativeBrand>()
            for (fb in fallbacks) {
                if (fb.brandName.isBlank()) continue
                val cleanFb = fb.copy(company = cleanCo(fb.company))
                val ek = exactKey(cleanFb)
                val existingExact = fallbackByExact[ek]
                if (existingExact == null || (existingExact.company.isBlank() && cleanFb.company.isNotBlank())) {
                    fallbackByExact[ek] = cleanFb
                }
                val bk = brandKey(cleanFb)
                val existingBrand = fallbackByBrand[bk]
                if (existingBrand == null || (existingBrand.company.isBlank() && cleanFb.company.isNotBlank())) {
                    fallbackByBrand[bk] = cleanFb
                }
            }

            val merged = ArrayList<AlternativeBrand>(primary.size + fallbacks.size)
            val seenExact = HashSet<String>()
            val seenBrands = HashSet<String>()

            fun enrich(item: AlternativeBrand): AlternativeBrand {
                val ek = exactKey(item)
                val bk = brandKey(item)
                val fb = fallbackByExact[ek] ?: fallbackByBrand[bk]
                val cleanPrimaryCo = cleanCo(item.company)
                val resolvedCo = cleanPrimaryCo
                    .ifBlank { fb?.company?.let(::cleanCo).orEmpty() }
                    .ifBlank {
                        if (item.brandName.equals(searchedBrand, ignoreCase = true)) cleanCo(searchedManufacturer) else ""
                    }
                val hasValidPrimaryPrice = item.approxMrpBdt.isNotBlank() &&
                    !item.approxMrpBdt.equals("Price unavailable", ignoreCase = true)
                val resolvedPrice = if (hasValidPrimaryPrice) {
                    item.approxMrpBdt
                } else {
                    fb?.approxMrpBdt?.takeIf { it.isNotBlank() } ?: item.approxMrpBdt.ifBlank { "Price unavailable" }
                }
                return item.copy(
                    company = resolvedCo,
                    strengthAndForm = item.strengthAndForm.ifBlank { fb?.strengthAndForm.orEmpty() },
                    approxMrpBdt = resolvedPrice,
                    packInfo = item.packInfo?.takeIf { it.isNotBlank() } ?: fb?.packInfo,
                    priceUncertain = resolvedPrice.equals("Price unavailable", ignoreCase = true) ||
                        (item.priceUncertain && !hasValidPrimaryPrice && fb?.priceUncertain != false),
                    dar = item.dar?.takeIf { it.isNotBlank() } ?: fb?.dar,
                )
            }

            for (item in primary) {
                if (item.brandName.isBlank()) continue
                val enriched = enrich(item)
                val ek = exactKey(enriched)
                if (seenExact.add(ek)) {
                    seenBrands.add(brandKey(enriched))
                    merged.add(enriched)
                }
            }

            for (fb in fallbacks) {
                if (fb.brandName.isBlank()) continue
                val enriched = enrich(fb)
                val ek = exactKey(enriched)
                val bk = brandKey(enriched)
                // Skip if primary already covers this exact entry or same brand with blank strength/form
                val alreadyInPrimary = ek in seenExact || (bk in seenBrands && enriched.strengthAndForm.isBlank())
                if (!alreadyInPrimary && seenExact.add(ek)) {
                    seenBrands.add(bk)
                    merged.add(enriched)
                }
            }

            return merged
        }
    }
}
