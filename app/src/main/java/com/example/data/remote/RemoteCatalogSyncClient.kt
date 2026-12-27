package com.example.data.remote

import android.util.JsonReader
import android.util.JsonToken
import com.example.data.local.MedicineDao
import com.example.data.local.MedicineEntity
import com.example.data.model.DEFAULT_REMOTE_CATALOG_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CatalogSyncProgress(
    val syncedCount: Int,
    val expectedTotal: Int,
)

data class RemoteCatalogSyncResult(
    val syncedCount: Int,
    val skippedOlderCount: Int,
    val totalInRoom: Int,
    val remoteUrl: String,
    val generatedAt: String?,
)

/**
 * Memory-safe streaming JSON downloader & batch upserter for optional custom
 * HTTPS medicine catalog JSON feeds.
 *
 * Uses [JsonReader] streaming so low-RAM Android devices can ingest tens of thousands
 * of medicines in small batches without allocating the full JSON array in memory.
 */
class RemoteCatalogSyncClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {

    suspend fun downloadAndSyncCatalog(
        dao: MedicineDao,
        remoteUrl: String = DEFAULT_REMOTE_CATALOG_URL,
        onProgress: (CatalogSyncProgress) -> Unit = {},
    ): Result<RemoteCatalogSyncResult> = withContext(Dispatchers.IO) {
        val targetUrl = remoteUrl.trim()
        if (targetUrl.isBlank() || targetUrl.endsWith("/data/medicines.json", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException("No custom remote catalog URL configured."),
            )
        }
        if (!targetUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException("Remote catalog URL must use HTTPS."),
            )
        }

        val request = Request.Builder()
            .url(targetUrl)
            .addHeader("Accept", "application/json")
            .addHeader("User-Agent", "MediDesk-Android")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Remote catalog returned HTTP ${response.code}")
                }
                val body = response.body
                    ?: throw IOException("Remote catalog response body was empty.")
                body.byteStream().use { stream ->
                    parseAndUpsertStream(
                        inputStream = stream,
                        dao = dao,
                        remoteUrl = targetUrl,
                        onProgress = onProgress,
                    )
                }
            }
        }
    }

    internal suspend fun parseAndUpsertStream(
        inputStream: InputStream,
        dao: MedicineDao,
        remoteUrl: String,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onProgress: (CatalogSyncProgress) -> Unit = {},
    ): RemoteCatalogSyncResult {
        var expectedTotal = 0
        var generatedAt: String? = null
        var syncedCount = 0
        var skippedOlderCount = 0
        val batch = ArrayList<MedicineEntity>(batchSize)

        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "totalCount" -> expectedTotal = readIntSafe(reader)
                            "generatedAt" -> generatedAt = readStringNullable(reader)
                            "medicines" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val entity = readMedicineObject(reader)
                                    if (entity != null) {
                                        batch.add(entity)
                                        if (batch.size >= batchSize) {
                                            val (upserted, skipped) = flushBatchPreservingNewer(dao, batch)
                                            syncedCount += upserted
                                            skippedOlderCount += skipped
                                            batch.clear()
                                            onProgress(CatalogSyncProgress(syncedCount + skippedOlderCount, expectedTotal))
                                        }
                                    }
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                JsonToken.BEGIN_ARRAY -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        val entity = readMedicineObject(reader)
                        if (entity != null) {
                            batch.add(entity)
                            if (batch.size >= batchSize) {
                                val (upserted, skipped) = flushBatchPreservingNewer(dao, batch)
                                syncedCount += upserted
                                skippedOlderCount += skipped
                                batch.clear()
                                onProgress(CatalogSyncProgress(syncedCount + skippedOlderCount, expectedTotal))
                            }
                        }
                    }
                    reader.endArray()
                }
                else -> throw IOException("Unexpected JSON format in remote medicine catalog.")
            }
        }

        if (batch.isNotEmpty()) {
            val (upserted, skipped) = flushBatchPreservingNewer(dao, batch)
            syncedCount += upserted
            skippedOlderCount += skipped
            batch.clear()
            onProgress(CatalogSyncProgress(syncedCount + skippedOlderCount, expectedTotal.coerceAtLeast(syncedCount + skippedOlderCount)))
        }

        val totalInRoom = dao.getCatalogMedicineCount()
        return RemoteCatalogSyncResult(
            syncedCount = syncedCount,
            skippedOlderCount = skippedOlderCount,
            totalInRoom = totalInRoom,
            remoteUrl = remoteUrl,
            generatedAt = generatedAt,
        )
    }

    private suspend fun flushBatchPreservingNewer(
        dao: MedicineDao,
        incoming: List<MedicineEntity>,
    ): Pair<Int, Int> {
        val uniqueIncoming = incoming.associateBy { it.id }
        val existingById = dao.getCatalogMedicinesByIds(uniqueIncoming.keys.toList()).associateBy { it.id }
        val toUpsert = ArrayList<MedicineEntity>(uniqueIncoming.size)
        var skipped = 0

        for ((id, candidate) in uniqueIncoming) {
            val existing = existingById[id]
            if (existing == null) {
                toUpsert.add(candidate)
            } else if (candidate.lastUpdated >= existing.lastUpdated) {
                // Preserve any cached AI clinical & dosage guide fields if the remote row lacks them.
                toUpsert.add(
                    candidate.copy(
                        indication = candidate.indication?.takeIf { it.isNotBlank() } ?: existing.indication,
                        adultDose = candidate.adultDose?.takeIf { it.isNotBlank() } ?: existing.adultDose,
                        childDose = candidate.childDose?.takeIf { it.isNotBlank() } ?: existing.childDose,
                        counselingNote = candidate.counselingNote?.takeIf { it.isNotBlank() } ?: existing.counselingNote,
                        sourceUrl = candidate.sourceUrl?.takeIf { it.isNotBlank() } ?: existing.sourceUrl,
                    ),
                )
            } else {
                skipped++
            }
        }

        if (toUpsert.isNotEmpty()) {
            dao.upsertCatalogMedicines(toUpsert)
        }
        return toUpsert.size to skipped
    }

    private fun readMedicineObject(reader: JsonReader): MedicineEntity? {
        var id = ""
        var brandName = ""
        var strength = ""
        var dosageForm = ""
        var genericName = ""
        var manufacturer = ""
        var unitPriceBdt = 0.0
        var stripPriceBdt: Double? = null
        var packInfo: String? = null
        var indication: String? = null
        var adultDose: String? = null
        var childDose: String? = null
        var counselingNote: String? = null
        var sourceUrl: String? = null
        var lastUpdated = System.currentTimeMillis()
        var source = "Auto-Sync DB"

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = readStringNullable(reader).orEmpty().trim()
                "brandName" -> brandName = readStringNullable(reader).orEmpty().trim()
                "strength" -> strength = readStringNullable(reader).orEmpty().trim()
                "dosageForm" -> dosageForm = readStringNullable(reader).orEmpty().trim()
                "genericName" -> genericName = readStringNullable(reader).orEmpty().trim()
                "manufacturer" -> manufacturer = readStringNullable(reader).orEmpty().trim()
                "unitPriceBdt" -> unitPriceBdt = readDoubleNullable(reader) ?: 0.0
                "stripPriceBdt" -> stripPriceBdt = readDoubleNullable(reader)
                "packInfo", "packSize" -> packInfo = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "indication" -> indication = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "adultDose" -> adultDose = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "childDose" -> childDose = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "counselingNote" -> counselingNote = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "sourceUrl" -> sourceUrl = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() }
                "lastUpdated" -> lastUpdated = readLongSafe(reader, fallback = System.currentTimeMillis())
                "source", "priceSource" -> source = readStringNullable(reader)?.trim()?.takeIf { it.isNotEmpty() } ?: "Auto-Sync DB"
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (brandName.isBlank() && genericName.isBlank()) return null
        val resolvedId = id.ifBlank { buildMedicineId(brandName, strength, dosageForm, manufacturer) }
        val resolvedStrip = stripPriceBdt ?: computeDefaultStripPrice(unitPriceBdt, dosageForm)

        return MedicineEntity(
            id = resolvedId,
            brandName = brandName.ifBlank { genericName },
            strength = strength,
            dosageForm = dosageForm,
            genericName = genericName,
            manufacturer = manufacturer,
            unitPriceBdt = unitPriceBdt.coerceAtLeast(0.0),
            stripPriceBdt = resolvedStrip,
            packInfo = packInfo,
            indication = indication,
            adultDose = adultDose,
            childDose = childDose,
            counselingNote = counselingNote,
            sourceUrl = sourceUrl,
            lastUpdated = lastUpdated,
            source = source,
        )
    }

    private fun readStringNullable(reader: JsonReader): String? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readDoubleNullable(reader: JsonReader): Double? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.NUMBER -> runCatching { reader.nextDouble() }.getOrNull()
            JsonToken.STRING -> reader.nextString().replace("৳", "").replace(",", "").trim().toDoubleOrNull()
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readIntSafe(reader: JsonReader): Int = when (reader.peek()) {
        JsonToken.NUMBER -> runCatching { reader.nextInt() }.getOrDefault(0)
        JsonToken.STRING -> reader.nextString().trim().toIntOrNull() ?: 0
        JsonToken.NULL -> {
            reader.nextNull()
            0
        }
        else -> {
            reader.skipValue()
            0
        }
    }

    private fun readLongSafe(reader: JsonReader, fallback: Long): Long = when (reader.peek()) {
        JsonToken.NUMBER -> runCatching { reader.nextLong() }.getOrDefault(fallback)
        JsonToken.STRING -> reader.nextString().trim().toLongOrNull() ?: fallback
        JsonToken.NULL -> {
            reader.nextNull()
            fallback
        }
        else -> {
            reader.skipValue()
            fallback
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 200

        fun buildMedicineId(
            brandName: String,
            strength: String,
            dosageForm: String,
            manufacturer: String = "",
        ): String {
            val raw = listOf(brandName, strength, dosageForm, manufacturer)
                .map { it.lowercase(Locale.ROOT).trim().replace(Regex("[^a-z0-9]+"), "_").trim('_') }
                .filter { it.isNotEmpty() }
                .joinToString("_")
            return if (raw.isNotEmpty()) "auto_$raw" else "auto_${System.nanoTime()}"
        }

        fun computeDefaultStripPrice(unitPriceBdt: Double, dosageForm: String): Double? {
            if (unitPriceBdt <= 0.0) return null
            val lower = dosageForm.lowercase(Locale.ROOT)
            val isSolid = lower.contains("tablet") || lower.contains("capsule") || lower.contains("caplet")
            return if (isSolid) kotlin.math.round(unitPriceBdt * 10.0 * 100.0) / 100.0 else null
        }
    }
}
