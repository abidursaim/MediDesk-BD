package com.example.data.remote

import com.example.data.local.MedicineDao
import com.example.data.local.MedicineEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.round
import kotlin.random.Random

/**
 * Snapshot representing the current progress of an on-device medicine catalog crawl.
 */
data class CatalogBuildProgress(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val savedCount: Int = 0,
    val skippedManualCount: Int = 0,
    val pagesScanned: Int = 0,
    val currentLetter: String = "",
    val currentPage: Int = 0,
    val selectedLetters: List<String> = ALL_LETTERS,
    val completedLetters: Set<String> = emptySet(),
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val finished: Boolean = false,
) {
    val totalLetters: Int get() = selectedLetters.size.coerceAtLeast(1)

    val fraction: Float
        get() = (completedLetters.size.toFloat() / totalLetters.toFloat()).coerceIn(0f, 1f)

    val counterLabel: String
        get() = buildString {
            append("Saved ")
            append(String.format(Locale.US, "%,d", savedCount))
            append(" medicines")
            if (currentLetter.isNotBlank() && isRunning) {
                append(" • Currently scanning: ")
                append(currentLetter.uppercase(Locale.ROOT))
                if (currentPage > 0) append(" (p.$currentPage)")
            }
        }

    companion object {
        val ALL_LETTERS: List<String> = ('a'..'z').map { it.toString() }
    }
}

/**
 * Saved checkpoint so a paused or cancelled crawl can resume cleanly without
 * losing progress or re-scanning already completed letters.
 */
data class CatalogBuildCheckpoint(
    val selectedLetters: List<String>,
    val completedLetters: Set<String>,
    val nextLetter: String,
    val nextPage: Int,
    val savedCount: Int,
    val pagesScanned: Int,
)

/**
 * 100% self-contained, user-triggered on-device Bangladeshi medicine catalog crawler.
 *
 * Uses OkHttp + Jsoup on [Dispatchers.IO] with polite 350ms–500ms delays, HTTP 429/5xx
 * retry backoff, and a standard mobile browser User-Agent. Parses public MedEx brand
 * index pages (`https://medex.com.bd/brands?alpha=<a..z>&page=<n>`) and batch-upserts
 * records incrementally into Room so low-RAM phones stay fast and progress is never lost.
 */
class OnDeviceCatalogBuilder(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    private val minDelayMs: Long = 350L,
    private val maxDelayMs: Long = 500L,
    private val maxPagesPerLetter: Int = 25,
    private val batchSize: Int = 50,
) {

    @Volatile
    private var pauseRequested: Boolean = false

    @Volatile
    var lastCheckpoint: CatalogBuildCheckpoint? = null
        private set

    fun requestPause() {
        pauseRequested = true
    }

    fun clearCheckpoint() {
        pauseRequested = false
        lastCheckpoint = null
    }

    suspend fun buildOrUpdateCatalog(
        dao: MedicineDao,
        letters: List<String>,
        resumeFrom: CatalogBuildCheckpoint? = null,
        onProgress: (CatalogBuildProgress) -> Unit,
    ): CatalogBuildProgress = withContext(Dispatchers.IO) {
        pauseRequested = false
        val normalizedLetters = letters
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length == 1 && it[0] in 'a'..'z' }
            .distinct()
            .ifEmpty { CatalogBuildProgress.ALL_LETTERS }

        val completed = resumeFrom?.completedLetters?.toMutableSet() ?: mutableSetOf()
        var savedTotal = resumeFrom?.savedCount ?: 0
        var skippedManual = 0
        var pagesScanned = resumeFrom?.pagesScanned ?: 0
        val buffer = ArrayList<MedicineEntity>(batchSize)

        val startIndex = if (resumeFrom != null) {
            normalizedLetters.indexOf(resumeFrom.nextLetter.lowercase(Locale.ROOT)).takeIf { it >= 0 } ?: 0
        } else {
            0
        }

        for (letterIdx in startIndex until normalizedLetters.size) {
            val letter = normalizedLetters[letterIdx]
            if (letter in completed) continue

            val startPage = if (resumeFrom != null && letter.equals(resumeFrom.nextLetter, ignoreCase = true)) {
                resumeFrom.nextPage.coerceAtLeast(1)
            } else {
                1
            }

            var consecutiveEmptyPages = 0
            for (page in startPage..maxPagesPerLetter) {
                currentCoroutineContext().ensureActive()

                if (pauseRequested) {
                    if (buffer.isNotEmpty()) {
                        val (upserted, skipped) = flushBatchPreservingManual(dao, buffer)
                        savedTotal += upserted
                        skippedManual += skipped
                        buffer.clear()
                    }
                    lastCheckpoint = CatalogBuildCheckpoint(
                        selectedLetters = normalizedLetters,
                        completedLetters = completed.toSet(),
                        nextLetter = letter,
                        nextPage = page,
                        savedCount = savedTotal,
                        pagesScanned = pagesScanned,
                    )
                    val pausedState = CatalogBuildProgress(
                        isRunning = false,
                        isPaused = true,
                        savedCount = savedTotal,
                        skippedManualCount = skippedManual,
                        pagesScanned = pagesScanned,
                        currentLetter = letter.uppercase(Locale.ROOT),
                        currentPage = page,
                        selectedLetters = normalizedLetters,
                        completedLetters = completed.toSet(),
                        statusMessage = "Paused at ${letter.uppercase(Locale.ROOT)} (page $page). Progress saved locally.",
                    )
                    onProgress(pausedState)
                    return@withContext pausedState
                }

                onProgress(
                    CatalogBuildProgress(
                        isRunning = true,
                        isPaused = false,
                        savedCount = savedTotal + buffer.size,
                        skippedManualCount = skippedManual,
                        pagesScanned = pagesScanned,
                        currentLetter = letter.uppercase(Locale.ROOT),
                        currentPage = page,
                        selectedLetters = normalizedLetters,
                        completedLetters = completed.toSet(),
                        statusMessage = "Scanning ${letter.uppercase(Locale.ROOT)} • page $page",
                    ),
                )

                val pageUrl = "$MEDEX_BASE/brands?alpha=$letter&page=$page"
                val doc = try {
                    fetchDocumentWithRetry(pageUrl)
                } catch (e: CancellationException) {
                    if (buffer.isNotEmpty()) {
                        val (upserted, skipped) = flushBatchPreservingManual(dao, buffer)
                        savedTotal += upserted
                        skippedManual += skipped
                        buffer.clear()
                    }
                    lastCheckpoint = CatalogBuildCheckpoint(
                        selectedLetters = normalizedLetters,
                        completedLetters = completed.toSet(),
                        nextLetter = letter,
                        nextPage = page,
                        savedCount = savedTotal,
                        pagesScanned = pagesScanned,
                    )
                    throw e
                }

                if (doc == null) {
                    consecutiveEmptyPages++
                    if (consecutiveEmptyPages >= 2) break
                    politeDelay()
                    continue
                }

                pagesScanned++
                val pageEntities = parseMedExBrandIndexDocument(doc, sourceLabel = VERIFIED_SOURCE_LABEL)
                if (pageEntities.isEmpty()) {
                    consecutiveEmptyPages++
                    break
                }
                consecutiveEmptyPages = 0

                buffer.addAll(pageEntities)
                if (buffer.size >= batchSize) {
                    val (upserted, skipped) = flushBatchPreservingManual(dao, buffer)
                    savedTotal += upserted
                    skippedManual += skipped
                    buffer.clear()
                    onProgress(
                        CatalogBuildProgress(
                            isRunning = true,
                            isPaused = false,
                            savedCount = savedTotal,
                            skippedManualCount = skippedManual,
                            pagesScanned = pagesScanned,
                            currentLetter = letter.uppercase(Locale.ROOT),
                            currentPage = page,
                            selectedLetters = normalizedLetters,
                            completedLetters = completed.toSet(),
                            statusMessage = "Saved batch from ${letter.uppercase(Locale.ROOT)} (page $page)",
                        ),
                    )
                }

                // Stop paging this letter if there is no link to the next page
                if (!hasNextPageLink(doc, page)) {
                    break
                }

                politeDelay()
            }

            // Flush end-of-letter batch
            if (buffer.isNotEmpty()) {
                val (upserted, skipped) = flushBatchPreservingManual(dao, buffer)
                savedTotal += upserted
                skippedManual += skipped
                buffer.clear()
            }
            completed.add(letter)
            lastCheckpoint = if (letterIdx + 1 < normalizedLetters.size) {
                CatalogBuildCheckpoint(
                    selectedLetters = normalizedLetters,
                    completedLetters = completed.toSet(),
                    nextLetter = normalizedLetters[letterIdx + 1],
                    nextPage = 1,
                    savedCount = savedTotal,
                    pagesScanned = pagesScanned,
                )
            } else {
                null
            }
        }

        val doneState = CatalogBuildProgress(
            isRunning = false,
            isPaused = false,
            savedCount = savedTotal,
            skippedManualCount = skippedManual,
            pagesScanned = pagesScanned,
            currentLetter = "",
            currentPage = 0,
            selectedLetters = normalizedLetters,
            completedLetters = completed.toSet(),
            statusMessage = if (savedTotal > 0) {
                "Offline database updated with ${String.format(Locale.US, "%,d", savedTotal)} medicines."
            } else {
                "No medicines found. Check your internet connection and try again."
            },
            errorMessage = if (savedTotal == 0 && pagesScanned == 0) {
                "Could not reach public medicine listings. Check your connection and retry."
            } else {
                null
            },
            finished = true,
        )
        onProgress(doneState)
        doneState
    }

    private suspend fun fetchDocumentWithRetry(url: String, maxAttempts: Int = 3): Document? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        var attempt = 0
        var backoffMs = 900L
        while (attempt < maxAttempts) {
            currentCoroutineContext().ensureActive()
            attempt++
            val outcome = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    when {
                        resp.code == 429 || resp.code in 500..599 -> RetrySignal.Retry
                        !resp.isSuccessful -> RetrySignal.Stop
                        else -> {
                            val body = resp.body?.string().orEmpty()
                            if (body.length < 100) RetrySignal.Stop
                            else RetrySignal.Success(Jsoup.parse(body, url))
                        }
                    }
                }
            }.getOrElse { ex ->
                if (ex is CancellationException) throw ex
                if (ex is IOException && attempt < maxAttempts) RetrySignal.Retry else RetrySignal.Stop
            }

            when (outcome) {
                is RetrySignal.Success -> return outcome.document
                RetrySignal.Stop -> return null
                RetrySignal.Retry -> {
                    if (attempt < maxAttempts) {
                        delay(backoffMs)
                        backoffMs *= 2L
                    }
                }
            }
        }
        return null
    }

    private sealed interface RetrySignal {
        data class Success(val document: Document) : RetrySignal
        data object Retry : RetrySignal
        data object Stop : RetrySignal
    }

    private suspend fun politeDelay() {
        val lo = minDelayMs.coerceAtLeast(0L)
        val hi = maxDelayMs.coerceAtLeast(lo)
        val ms = if (hi > lo) Random.nextLong(lo, hi + 1) else lo
        if (ms > 0L) delay(ms)
    }

    /**
     * Batch-upserts crawled entries while preserving pharmacist-entered "Manual Verified"
     * prices and any cached clinical/dosage guide fields (`indication`, `adultDose`, etc.).
     */
    internal suspend fun flushBatchPreservingManual(
        dao: MedicineDao,
        incoming: List<MedicineEntity>,
    ): Pair<Int, Int> {
        val uniqueIncoming = incoming.associateBy { it.id }
        val existingById = dao.getCatalogMedicinesByIds(uniqueIncoming.keys.toList()).associateBy { it.id }
        val toUpsert = ArrayList<MedicineEntity>(uniqueIncoming.size)
        var skipped = 0

        for ((id, candidate) in uniqueIncoming) {
            val existing = existingById[id]
            when {
                existing == null -> toUpsert.add(candidate)
                existing.source.equals("Manual Verified", ignoreCase = true) -> {
                    skipped++
                }
                else -> {
                    toUpsert.add(
                        candidate.copy(
                            unitPriceBdt = if (candidate.unitPriceBdt > 0.0) candidate.unitPriceBdt else existing.unitPriceBdt,
                            stripPriceBdt = candidate.stripPriceBdt ?: existing.stripPriceBdt,
                            packInfo = candidate.packInfo?.takeIf { it.isNotBlank() } ?: existing.packInfo,
                            indication = candidate.indication?.takeIf { it.isNotBlank() } ?: existing.indication,
                            adultDose = candidate.adultDose?.takeIf { it.isNotBlank() } ?: existing.adultDose,
                            childDose = candidate.childDose?.takeIf { it.isNotBlank() } ?: existing.childDose,
                            counselingNote = candidate.counselingNote?.takeIf { it.isNotBlank() } ?: existing.counselingNote,
                            sourceUrl = candidate.sourceUrl?.takeIf { it.isNotBlank() } ?: existing.sourceUrl,
                        ),
                    )
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            dao.upsertCatalogMedicines(toUpsert)
        }
        return toUpsert.size to skipped
    }

    companion object {
        const val MEDEX_BASE = "https://medex.com.bd"
        const val VERIFIED_SOURCE_LABEL = "MedEx BD"
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        fun buildMedicineId(
            brandName: String,
            strength: String,
            dosageForm: String,
            manufacturer: String = "",
            sourceUrl: String? = null,
        ): String {
            val medexId = sourceUrl?.let {
                Regex("""/brands/(\d+)""").find(it)?.groupValues?.getOrNull(1)
            }
            if (!medexId.isNullOrBlank()) {
                return "medex_$medexId"
            }
            val raw = listOf(brandName, strength, dosageForm, manufacturer)
                .map { it.lowercase(Locale.ROOT).trim().replace(Regex("[^a-z0-9]+"), "_").trim('_') }
                .filter { it.isNotEmpty() }
                .joinToString("_")
            return if (raw.isNotEmpty()) "bd_$raw" else "bd_${System.nanoTime()}"
        }

        fun computeDefaultStripPrice(unitPriceBdt: Double, dosageForm: String): Double? {
            if (unitPriceBdt <= 0.0) return null
            val lower = dosageForm.lowercase(Locale.ROOT)
            val isSolid = lower.contains("tablet") || lower.contains("capsule") || lower.contains("caplet")
            return if (isSolid) round(unitPriceBdt * 10.0 * 100.0) / 100.0 else null
        }

        /**
         * Parses a MedEx `/brands?alpha=<x>&page=<n>` HTML document into Room entities.
         */
        internal fun parseMedExBrandIndexDocument(
            doc: Document,
            sourceLabel: String = VERIFIED_SOURCE_LABEL,
            nowMillis: Long = System.currentTimeMillis(),
        ): List<MedicineEntity> {
            val entities = ArrayList<MedicineEntity>()
            val links = doc.select("a.hoverable-block[href*='/brands/'], a[href*='/brands/']")

            val seenUrls = HashSet<String>()
            for (link in links) {
                val href = link.attr("abs:href").trim()
                if (href.isBlank() || !href.startsWith("https://", ignoreCase = true)) continue
                if (!Regex("""/brands/\d+""").containsMatchIn(href)) continue
                if (!seenUrls.add(href)) continue

                val brandCol = link.selectFirst(".data-row-top")
                val dosageFormSpan = link.selectFirst(".inline-dosage-form")?.text()?.trim().orEmpty()
                val rawBrandLine = brandCol?.ownText()?.trim().orEmpty()
                    .ifBlank { brandCol?.text()?.trim().orEmpty() }
                    .ifBlank { link.selectFirst("h4, h5, strong, span")?.text()?.trim().orEmpty() }
                if (rawBrandLine.isBlank()) continue

                // Extract clean dosage form from explicit span or inline text
                val dosageForm = dosageFormSpan.ifBlank {
                    link.selectFirst(".data-row-top .grey-ligten, .data-row-top small")?.text()?.trim().orEmpty()
                }
                val brandName = rawBrandLine
                    .replace(dosageForm, "", ignoreCase = true)
                    .trim()
                    .replace(Regex("""\s+"""), " ")
                if (brandName.length < 2) continue

                val strength = link.selectFirst(".data-row-strength .grey-ligten, .data-row-strength, span.grey-ligten")
                    ?.text()?.trim().orEmpty()

                val rows = link.select("div.col-xs-12")
                val genericName = rows.getOrNull(2)?.text()?.trim().orEmpty()
                    .ifBlank {
                        link.select("div[title='Generic'], .data-row-generic").text().trim()
                    }
                val manufacturer = link.selectFirst(".data-row-company")?.text()?.trim().orEmpty()
                    .ifBlank { rows.getOrNull(3)?.text()?.trim().orEmpty() }

                val rawText = link.text()
                val unitPrice = extractPriceBdt(rawText)
                val stripPrice = extractStripPriceBdt(rawText)
                    ?: computeDefaultStripPrice(unitPrice, dosageForm)
                val packInfo = extractPackInfo(rawText)

                val id = buildMedicineId(
                    brandName = brandName,
                    strength = strength,
                    dosageForm = dosageForm,
                    manufacturer = manufacturer,
                    sourceUrl = href,
                )

                entities.add(
                    MedicineEntity(
                        id = id,
                        brandName = brandName,
                        strength = strength,
                        dosageForm = dosageForm,
                        genericName = genericName,
                        manufacturer = manufacturer,
                        unitPriceBdt = unitPrice,
                        stripPriceBdt = stripPrice,
                        packInfo = packInfo,
                        sourceUrl = href,
                        lastUpdated = nowMillis,
                        source = sourceLabel,
                    ),
                )
            }
            return entities
        }

        internal fun hasNextPageLink(doc: Document, currentPage: Int): Boolean {
            val nextRel = doc.selectFirst("a[rel='next'], li.page-item:not(.disabled) a[aria-label*='Next']")
            if (nextRel != null) return true
            val nextPageStr = (currentPage + 1).toString()
            return doc.select("ul.pagination a[href*='page=']").any { a ->
                a.text().trim() == nextPageStr || a.attr("href").contains("page=$nextPageStr")
            }
        }

        internal fun extractPriceBdt(raw: String): Double {
            val unitMatch = Regex("""Unit\s*Price\s*[:\-]?\s*৳?\s*(\d+(?:,\d{3})*(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                .find(raw)
                ?: Regex("""৳\s*(\d+(?:,\d{3})*(?:\.\d+)?)""")
                    .find(raw)
            return unitMatch?.groupValues?.getOrNull(1)
                ?.replace(",", "")
                ?.toDoubleOrNull()
                ?.takeIf { it > 0.0 }
                ?: 0.0
        }

        internal fun extractStripPriceBdt(raw: String): Double? {
            val m = Regex("""(?:Strip|Pack)\s*(?:Price)?\s*[:\-]?\s*৳?\s*(\d+(?:,\d{3})*(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                .find(raw)
            return m?.groupValues?.getOrNull(1)
                ?.replace(",", "")
                ?.toDoubleOrNull()
                ?.takeIf { it > 0.0 }
        }

        internal fun extractPackInfo(raw: String): String? {
            val m = Regex("""(\d+'?s\s*(?:strip|pack|box|vial|ampoule|bottle)(?:\s*:\s*৳\s*[\d,]+(?:\.\d+)?)?)""", RegexOption.IGNORE_CASE)
                .find(raw)
            return m?.groupValues?.getOrNull(1)?.trim()
        }
    }
}
