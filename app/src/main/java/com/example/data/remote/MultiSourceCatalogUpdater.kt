package com.example.data.remote

import com.example.data.local.OfflineCatalogDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

enum class CatalogDataSource(val id: String, val labelEn: String, val labelBn: String) {
    MEDEX_ALLOPATHIC("medex_allopathic", "MedEx Allopathic", "মেডএক্স অ্যালোপ্যাথিক"),
    MEDEX_HERBAL("medex_herbal", "MedEx Herbal", "মেডএক্স হার্বাল"),
    AROGGA_BD("arogga_bd", "Arogga BD API", "আরোগ্য BD API"),
    MEDEASY_OTC_RX("medeasy_otc_rx", "MedEasy OTC/Rx", "মেডইজি OTC/Rx"),
    REMOTE_JSON("remote_json", "Remote JSON", "রিমোট JSON"),
}

data class MultiSourceSyncProgress(
    val activeSourceLabel: String = "",
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    val brandsAdded: Int = 0,
    val pricesUpdated: Int = 0,
    val isPaused: Boolean = false,
    val isCompleted: Boolean = false,
    val isCancelled: Boolean = false,
    val statusMessage: String = "",
) {
    val fraction: Float
        get() = if (totalSteps > 0) (completedSteps.toFloat() / totalSteps).coerceIn(0f, 1f) else 0f
}

class MultiSourceCatalogUpdater(
    private val liveClient: LiveMedicineCatalogClient = LiveMedicineCatalogClient(),
) {
    @Volatile
    private var paused: Boolean = false

    @Volatile
    private var cancelled: Boolean = false

    fun pause() {
        paused = true
    }

    fun resume() {
        paused = false
    }

    fun cancel() {
        cancelled = true
        paused = false
    }

    fun resetFlags() {
        paused = false
        cancelled = false
    }

    private suspend fun awaitIfPausedOrCancelled(): Boolean {
        while (paused && !cancelled) {
            currentCoroutineContext().ensureActive()
            delay(250L)
        }
        return cancelled
    }

    suspend fun syncSelectedSources(
        catalogDb: OfflineCatalogDatabase,
        sources: Set<CatalogDataSource>,
        manualPreserveKeys: Set<String> = emptySet(),
        remoteJsonSync: (suspend () -> Int)? = null,
        onProgress: (MultiSourceSyncProgress) -> Unit = {},
    ): MultiSourceSyncProgress = withContext(Dispatchers.IO) {
        resetFlags()
        var totalAdded = 0
        var totalPrices = 0
        var completed = 0
        var estimatedTotal = 0
        if (CatalogDataSource.MEDEX_ALLOPATHIC in sources) estimatedTotal += 84
        if (CatalogDataSource.MEDEX_HERBAL in sources) estimatedTotal += 18
        if (CatalogDataSource.AROGGA_BD in sources) estimatedTotal += LiveMedicineCatalogClient.PRIORITY_COUNTER_GENERICS.size
        if (CatalogDataSource.MEDEASY_OTC_RX in sources) estimatedTotal += 60
        if (CatalogDataSource.REMOTE_JSON in sources) estimatedTotal += 1
        if (estimatedTotal == 0) estimatedTotal = 1

        try {
            if (CatalogDataSource.REMOTE_JSON in sources && remoteJsonSync != null) {
                if (awaitIfPausedOrCancelled()) {
                    return@withContext cancelledSnapshot(completed, estimatedTotal, totalAdded, totalPrices)
                }
                onProgress(
                    MultiSourceSyncProgress(
                        activeSourceLabel = CatalogDataSource.REMOTE_JSON.labelEn,
                        completedSteps = completed,
                        totalSteps = estimatedTotal,
                        brandsAdded = totalAdded,
                        pricesUpdated = totalPrices,
                        statusMessage = "Syncing Remote JSON catalog…",
                    ),
                )
                val synced = runCatching { remoteJsonSync() }.getOrDefault(0)
                totalPrices += synced
                completed++
            }

            if (CatalogDataSource.MEDEX_ALLOPATHIC in sources) {
                val (added, prices, doneSteps) = syncMedExSection(
                    catalogDb = catalogDb,
                    herbal = false,
                    label = CatalogDataSource.MEDEX_ALLOPATHIC.labelEn,
                    maxIndexPages = 84,
                    manualPreserveKeys = manualPreserveKeys,
                    baseCompleted = completed,
                    estimatedTotal = estimatedTotal,
                    baseAdded = totalAdded,
                    basePrices = totalPrices,
                    onProgress = onProgress,
                )
                totalAdded += added
                totalPrices += prices
                completed = doneSteps
                if (cancelled) return@withContext cancelledSnapshot(completed, estimatedTotal, totalAdded, totalPrices)
            }

            if (CatalogDataSource.MEDEX_HERBAL in sources) {
                val (added, prices, doneSteps) = syncMedExSection(
                    catalogDb = catalogDb,
                    herbal = true,
                    label = CatalogDataSource.MEDEX_HERBAL.labelEn,
                    maxIndexPages = 18,
                    manualPreserveKeys = manualPreserveKeys,
                    baseCompleted = completed,
                    estimatedTotal = estimatedTotal,
                    baseAdded = totalAdded,
                    basePrices = totalPrices,
                    onProgress = onProgress,
                )
                totalAdded += added
                totalPrices += prices
                completed = doneSteps
                if (cancelled) return@withContext cancelledSnapshot(completed, estimatedTotal, totalAdded, totalPrices)
            }

            if (CatalogDataSource.AROGGA_BD in sources) {
                val (added, prices, doneSteps) = syncAroggaPriorityCatalog(
                    catalogDb = catalogDb,
                    label = CatalogDataSource.AROGGA_BD.labelEn,
                    manualPreserveKeys = manualPreserveKeys,
                    baseCompleted = completed,
                    estimatedTotal = estimatedTotal,
                    baseAdded = totalAdded,
                    basePrices = totalPrices,
                    onProgress = onProgress,
                )
                totalAdded += added
                totalPrices += prices
                completed = doneSteps
                if (cancelled) return@withContext cancelledSnapshot(completed, estimatedTotal, totalAdded, totalPrices)
            }

            if (CatalogDataSource.MEDEASY_OTC_RX in sources) {
                val (added, prices, doneSteps) = syncMedEasyCatalog(
                    catalogDb = catalogDb,
                    label = CatalogDataSource.MEDEASY_OTC_RX.labelEn,
                    manualPreserveKeys = manualPreserveKeys,
                    baseCompleted = completed,
                    estimatedTotal = estimatedTotal,
                    baseAdded = totalAdded,
                    basePrices = totalPrices,
                    onProgress = onProgress,
                )
                totalAdded += added
                totalPrices += prices
                completed = doneSteps
                if (cancelled) return@withContext cancelledSnapshot(completed, estimatedTotal, totalAdded, totalPrices)
            }

            val finalState = MultiSourceSyncProgress(
                activeSourceLabel = "",
                completedSteps = estimatedTotal,
                totalSteps = estimatedTotal,
                brandsAdded = totalAdded,
                pricesUpdated = totalPrices,
                isCompleted = true,
                statusMessage = "Updated +$totalAdded brands, $totalPrices prices refreshed.",
            )
            onProgress(finalState)
            finalState
        } catch (ce: CancellationException) {
            throw ce
        }
    }

    private suspend fun syncMedExSection(
        catalogDb: OfflineCatalogDatabase,
        herbal: Boolean,
        label: String,
        maxIndexPages: Int,
        manualPreserveKeys: Set<String>,
        baseCompleted: Int,
        estimatedTotal: Int,
        baseAdded: Int,
        basePrices: Int,
        onProgress: (MultiSourceSyncProgress) -> Unit,
    ): Triple<Int, Int, Int> {
        var addedTotal = 0
        var pricesTotal = 0
        var completed = baseCompleted
        val batch = ArrayList<LiveGenericSyncPackage>(10)
        val medType = if (herbal) "herbal" else "allopathic"

        for (page in 1..maxIndexPages) {
            if (awaitIfPausedOrCancelled()) break
            val url = if (herbal) {
                "${LiveMedicineCatalogClient.MEDEX_BASE}/generics?herbal=1&page=$page"
            } else {
                "${LiveMedicineCatalogClient.MEDEX_BASE}/generics?page=$page"
            }
            val indexHtml = liveClient.fetchHtml(url)
            if (indexHtml.isNullOrBlank()) {
                completed++
                continue
            }
            val generics = MedExHtmlParser.parseGenericIndexHtml(indexHtml)
            if (generics.isEmpty() && page > 2) break

            for ((genUrl, genName) in generics) {
                if (awaitIfPausedOrCancelled()) break
                val brandsHtml = liveClient.fetchHtml("${genUrl.trimEnd('/')}/brand-names") ?: continue
                val brands = MedExHtmlParser.parseAlternateBrandsPage(brandsHtml)
                if (brands.isEmpty()) continue
                batch.add(
                    LiveGenericSyncPackage(
                        genericName = genName,
                        genericUrl = genUrl,
                        therapeuticClass = "",
                        indicationText = "",
                        rawDoseText = "",
                        brands = brands,
                    ),
                )
                if (batch.size >= 8) {
                    val (a, p) = catalogDb.upsertMultiSourcePackages(
                        packages = batch.toList(),
                        manualPreserveKeys = manualPreserveKeys,
                        medType = medType,
                        preferLivePrice = true,
                    )
                    addedTotal += a
                    pricesTotal += p
                    batch.clear()
                }
            }
            completed++
            onProgress(
                MultiSourceSyncProgress(
                    activeSourceLabel = label,
                    completedSteps = completed.coerceAtMost(estimatedTotal),
                    totalSteps = estimatedTotal,
                    brandsAdded = baseAdded + addedTotal,
                    pricesUpdated = basePrices + pricesTotal,
                    isPaused = paused,
                    statusMessage = "$label: page $page/$maxIndexPages (+${baseAdded + addedTotal} new, ${basePrices + pricesTotal} priced)",
                ),
            )
            delay(80L)
        }

        if (batch.isNotEmpty()) {
            val (a, p) = catalogDb.upsertMultiSourcePackages(
                packages = batch,
                manualPreserveKeys = manualPreserveKeys,
                medType = medType,
                preferLivePrice = true,
            )
            addedTotal += a
            pricesTotal += p
        }
        return Triple(addedTotal, pricesTotal, completed)
    }

    private suspend fun syncMedEasyCatalog(
        catalogDb: OfflineCatalogDatabase,
        label: String,
        manualPreserveKeys: Set<String>,
        baseCompleted: Int,
        estimatedTotal: Int,
        baseAdded: Int,
        basePrices: Int,
        onProgress: (MultiSourceSyncProgress) -> Unit,
    ): Triple<Int, Int, Int> {
        var addedTotal = 0
        var pricesTotal = 0
        var completed = baseCompleted
        val endpoints = listOf(
            "${LiveMedicineCatalogClient.MEDEASY_BASE}/otc-medicine" to 30,
            "${LiveMedicineCatalogClient.MEDEASY_BASE}/prescription-medicine" to 30,
        )
        for ((baseEndpoint, maxPages) in endpoints) {
            for (page in 1..maxPages) {
                if (awaitIfPausedOrCancelled()) break
                val html = liveClient.fetchAnyHttpsHtml("$baseEndpoint?page=$page")
                val items = html?.let(MedEasyJsonParser::parseListingPage).orEmpty()
                if (items.isNotEmpty()) {
                    val grouped = items.groupBy { it.genericName.lowercase(Locale.ROOT).ifBlank { it.brandName.lowercase(Locale.ROOT) } }
                    val packages = grouped.values.map { list ->
                        val gName = list.first().genericName.ifBlank { list.first().brandName }
                        LiveGenericSyncPackage(
                            genericName = gName,
                            genericUrl = "",
                            therapeuticClass = "",
                            indicationText = "",
                            rawDoseText = "",
                            brands = list.map { item ->
                                LiveAlternateBrandRow(
                                    url = item.url,
                                    brandName = item.brandName,
                                    dosageForm = item.dosageForm,
                                    strength = item.strength,
                                    company = item.manufacturer,
                                    unitPriceDisplay = item.unitPriceDisplay,
                                    packInfo = item.packInfo,
                                )
                            },
                        )
                    }
                    val (a, p) = catalogDb.upsertMultiSourcePackages(
                        packages = packages,
                        manualPreserveKeys = manualPreserveKeys,
                        medType = "allopathic",
                        preferLivePrice = false,
                    )
                    addedTotal += a
                    pricesTotal += p
                }
                completed++
                onProgress(
                    MultiSourceSyncProgress(
                        activeSourceLabel = label,
                        completedSteps = completed.coerceAtMost(estimatedTotal),
                        totalSteps = estimatedTotal,
                        brandsAdded = baseAdded + addedTotal,
                        pricesUpdated = basePrices + pricesTotal,
                        isPaused = paused,
                        statusMessage = "$label: page $page/$maxPages (+${baseAdded + addedTotal} new, ${basePrices + pricesTotal} priced)",
                    ),
                )
                delay(60L)
                if (items.isEmpty() && page > 2) break
            }
        }
        return Triple(addedTotal, pricesTotal, completed)
    }

    private suspend fun syncAroggaPriorityCatalog(
        catalogDb: OfflineCatalogDatabase,
        label: String,
        manualPreserveKeys: Set<String>,
        baseCompleted: Int,
        estimatedTotal: Int,
        baseAdded: Int,
        basePrices: Int,
        onProgress: (MultiSourceSyncProgress) -> Unit,
    ): Triple<Int, Int, Int> {
        var addedTotal = 0
        var pricesTotal = 0
        var completed = baseCompleted
        val terms = LiveMedicineCatalogClient.PRIORITY_COUNTER_GENERICS
        for ((idx, term) in terms.withIndex()) {
            if (awaitIfPausedOrCancelled()) break
            val json = liveClient.fetchAroggaSearchJson(term, page = 1, perPage = 100)
            val products = json?.let(AroggaV3ApiParser::parseSearchResponse).orEmpty()
            if (products.isNotEmpty()) {
                val grouped = products.groupBy {
                    it.genericName.lowercase(Locale.ROOT).ifBlank { term.lowercase(Locale.ROOT) }
                }
                val packages = grouped.values.map { list ->
                    LiveGenericSyncPackage(
                        genericName = list.first().genericName.ifBlank { term },
                        genericUrl = "",
                        therapeuticClass = "",
                        indicationText = "",
                        rawDoseText = "",
                        brands = list.map { item ->
                            LiveAlternateBrandRow(
                                url = item.sourceUrl,
                                brandName = item.name,
                                dosageForm = item.form,
                                strength = item.strength,
                                company = item.manufacturer,
                                unitPriceDisplay = item.unitPriceDisplay.orEmpty(),
                                packInfo = item.packInfo,
                            )
                        },
                    )
                }
                val (a, p) = catalogDb.upsertMultiSourcePackages(
                    packages = packages,
                    manualPreserveKeys = manualPreserveKeys,
                    medType = "allopathic",
                    preferLivePrice = false,
                )
                addedTotal += a
                pricesTotal += p
            }
            completed++
            onProgress(
                MultiSourceSyncProgress(
                    activeSourceLabel = label,
                    completedSteps = completed.coerceAtMost(estimatedTotal),
                    totalSteps = estimatedTotal,
                    brandsAdded = baseAdded + addedTotal,
                    pricesUpdated = basePrices + pricesTotal,
                    isPaused = paused,
                    statusMessage = "$label: $term (${idx + 1}/${terms.size}) • +${baseAdded + addedTotal} new, ${basePrices + pricesTotal} priced",
                ),
            )
            delay(50L)
        }
        return Triple(addedTotal, pricesTotal, completed)
    }

    private fun cancelledSnapshot(
        completed: Int,
        estimatedTotal: Int,
        added: Int,
        prices: Int,
    ) = MultiSourceSyncProgress(
        activeSourceLabel = "",
        completedSteps = completed,
        totalSteps = estimatedTotal,
        brandsAdded = added,
        pricesUpdated = prices,
        isCancelled = true,
        statusMessage = "Update cancelled (+$added added, $prices updated so far).",
    )
}
