package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import com.example.data.model.AlternativeBrand
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CompanySummary
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.VariantSuggestion
import com.example.data.remote.LiveAlternateBrandRow
import com.example.data.remote.LiveGenericSyncPackage
import com.example.data.remote.LiveMedicineFetchBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream

data class CatalogStats(
    val brandCount: Int = 0,
    val genericCount: Int = 0,
    val companyCount: Int = 0,
    val liveUpdatedCount: Int = 0,
    val sourceUrlCount: Int = 0,
    val herbalBrandCount: Int = 0,
) {
    val isReady: Boolean get() = brandCount > 0
}

data class DatabaseVerificationReport(
    val integrityOk: Boolean = false,
    val schemaVersion: Int = 0,
    val dbFileSizeBytes: Long = 0L,
    val isWritable: Boolean = false,
    val brandCount: Int = 0,
    val genericCount: Int = 0,
    val companyCount: Int = 0,
    val pricedBrandsCount: Int = 0,
    val packInfoBrandsCount: Int = 0,
    val darBrandsCount: Int = 0,
    val liveUpdatedBrandsCount: Int = 0,
    val liveUpdatedGenericsCount: Int = 0,
    val genericsWithIndications: Int = 0,
    val genericsWithDosage: Int = 0,
    val genericsWithModeOfAction: Int = 0,
    val genericsWithInteractions: Int = 0,
    val genericsWithPrecautions: Int = 0,
    val genericsWithContraindications: Int = 0,
    val genericsWithSideEffects: Int = 0,
    val genericsWithPregnancyInfo: Int = 0,
    val genericsWithOverdose: Int = 0,
    val genericsWithStorage: Int = 0,
    val lastOnlineSyncAt: Long = 0L,
    val verifiedAt: Long = 0L,
    val roomIntegrityOk: Boolean = false,
    val roomSavedMedicinesCount: Int = 0,
    val roomBookmarkedCount: Int = 0,
    val roomVariantQueriesCount: Int = 0,
    val roomDbSizeBytes: Long = 0L,
    val remoteManifestVerified: Boolean = false,
    val remoteManifestSha256: String? = null,
    val sourceUrlLinkedCount: Int = 0,
    val herbalBrandsCount: Int = 0,
) {
    val allDatabasesHealthy: Boolean get() = integrityOk && brandCount > 0 && roomIntegrityOk
}

/**
 * Fast read-only SQLite engine backed by pre-built assets/medidesk_catalog.db
 * Merged from public Bangladeshi medicine datasets:
 *  - MedEx CSV (Mahadih534/all-Bangladeshi-medicines)
 *  - DGDA Allopathic JSON (sabsar42/Bangladesh-Medicine-Data-Analysis)
 *  - WSAyan/medicinedb clinical generic monographs (MIT License)
 */
class OfflineCatalogDatabase(private val context: Context) {

    private val mutex: Mutex
        get() = sharedMutex

    @Volatile
    private var database: SQLiteDatabase? = null

    @Volatile
    private var cachedCompanies: List<CompanySummary>? = null

    suspend fun ensureReady(): SQLiteDatabase? = withContext(Dispatchers.IO) {
        database?.takeIf { it.isOpen }?.let { return@withContext it }
        mutex.withLock {
            database?.takeIf { it.isOpen }?.let { return@withLock it }
            val dbFile = context.getDatabasePath(DB_NAME)
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val installedVersion = prefs.getInt(KEY_VERSION, 0)

            val needsCopy = !dbFile.exists() ||
                dbFile.length() < 1_000_000L ||
                installedVersion < CATALOG_VERSION

            if (needsCopy) {
                val copied = copyAssetToDatabase(dbFile)
                if (!copied) return@withLock null
            }

            val opened = openWritableWithFallback(dbFile) ?: run {
                // Retry once by re-copying in case the local copy was corrupted
                if (!needsCopy && copyAssetToDatabase(dbFile)) {
                    openWritableWithFallback(dbFile)
                } else {
                    null
                }
            }

            if (opened != null) {
                if (!opened.isReadOnly) {
                    ensureLiveSyncColumns(opened)
                }
                prefs.edit { putInt(KEY_VERSION, CATALOG_VERSION) }
                database = opened
            }
            opened
        }
    }

    private fun openWritableWithFallback(dbFile: File): SQLiteDatabase? =
        runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
        }.getOrNull() ?: runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
        }.getOrNull()

    private fun ensureLiveSyncColumns(db: SQLiteDatabase) {
        val brandCols = tableColumns(db, "brands")
        val genericCols = tableColumns(db, "generics")
        runCatching {
            if ("last_online_updated_at" !in brandCols) {
                db.execSQL("ALTER TABLE brands ADD COLUMN last_online_updated_at INTEGER NOT NULL DEFAULT 0")
            }
            if ("source_url" !in brandCols) {
                db.execSQL("ALTER TABLE brands ADD COLUMN source_url TEXT NOT NULL DEFAULT ''")
            }
            if ("overdose_effects" !in genericCols) {
                db.execSQL("ALTER TABLE generics ADD COLUMN overdose_effects TEXT NOT NULL DEFAULT ''")
            }
            if ("storage_conditions" !in genericCols) {
                db.execSQL("ALTER TABLE generics ADD COLUMN storage_conditions TEXT NOT NULL DEFAULT ''")
            }
            if ("last_online_updated_at" !in genericCols) {
                db.execSQL("ALTER TABLE generics ADD COLUMN last_online_updated_at INTEGER NOT NULL DEFAULT 0")
            }
            if ("source_url" !in genericCols) {
                db.execSQL("ALTER TABLE generics ADD COLUMN source_url TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    private fun tableColumns(db: SQLiteDatabase, tableName: String): Set<String> {
        val cols = HashSet<String>()
        runCatching {
            db.rawQuery("PRAGMA table_info($tableName)", null).use { cur ->
                while (cur.moveToNext()) {
                    cols.add(cur.getString(1).orEmpty().lowercase(Locale.ROOT))
                }
            }
        }
        return cols
    }

    private fun copyAssetToDatabase(target: File): Boolean = runCatching {
        target.parentFile?.mkdirs()
        val tempFile = File(target.parentFile, "$DB_NAME.${System.nanoTime()}.tmp")
        if (tempFile.exists()) tempFile.delete()
        val gzStream = runCatching { context.assets.open(ASSET_GZ_NAME) }.getOrNull()
        val rawStream = gzStream?.let { GZIPInputStream(it, 64 * 1024) } ?: context.assets.open(ASSET_NAME)
        rawStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        File(target.parentFile, "$DB_NAME-wal").delete()
        File(target.parentFile, "$DB_NAME-shm").delete()
        File(target.parentFile, "$DB_NAME-journal").delete()
        if (target.exists() && !target.delete()) {
            tempFile.copyTo(target, overwrite = true)
            tempFile.delete()
            return@runCatching target.exists() && target.length() >= 1_000_000L
        }
        val renamed = tempFile.renameTo(target)
        if (!renamed || !target.exists() || target.length() < 1_000_000L) {
            val copied = runCatching { tempFile.copyTo(target, overwrite = true); true }.getOrDefault(false)
            tempFile.delete()
            return@runCatching copied && target.exists() && target.length() >= 1_000_000L
        }
        true
    }.getOrDefault(false)

    suspend fun getStats(): CatalogStats = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext CatalogStats()
        val bCols = tableColumns(db, "brands")
        val brands = scalarInt(db, "SELECT COUNT(*) FROM brands")
        val generics = scalarInt(db, "SELECT COUNT(*) FROM generics")
        val companies = scalarInt(db, "SELECT COUNT(*) FROM companies")
        val liveUpdated = if ("last_online_updated_at" in bCols) {
            scalarInt(db, "SELECT COUNT(*) FROM brands WHERE last_online_updated_at > 0")
        } else 0
        val sourceUrls = if ("source_url" in bCols) {
            scalarInt(db, "SELECT COUNT(*) FROM brands WHERE TRIM(source_url) != ''")
        } else 0
        val herbal = if ("med_type" in bCols) {
            scalarInt(db, "SELECT COUNT(*) FROM brands WHERE med_type = 'herbal'")
        } else 0
        CatalogStats(brands, generics, companies, liveUpdated, sourceUrls, herbal)
    }

    suspend fun verifyDatabaseIntegrity(): DatabaseVerificationReport = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext DatabaseVerificationReport(
            integrityOk = false,
            verifiedAt = System.currentTimeMillis(),
        )
        val dbFile = context.getDatabasePath(DB_NAME)
        val quickOk = runCatching {
            db.rawQuery("PRAGMA quick_check", null).use { cur ->
                cur.moveToFirst() && cur.getString(0).equals("ok", ignoreCase = true)
            }
        }.getOrDefault(false)

        val brandCols = tableColumns(db, "brands")
        val genCols = tableColumns(db, "generics")
        val hasBrandLive = "last_online_updated_at" in brandCols
        val hasGenLive = "last_online_updated_at" in genCols
        val hasOverdose = "overdose_effects" in genCols
        val hasStorage = "storage_conditions" in genCols

        val brandCount = scalarInt(db, "SELECT COUNT(*) FROM brands")
        val genericCount = scalarInt(db, "SELECT COUNT(*) FROM generics")
        val companyCount = scalarInt(db, "SELECT COUNT(*) FROM companies")

        val pricedCount = scalarInt(db, "SELECT COUNT(*) FROM brands WHERE TRIM(price) != ''")
        val packCount = if ("pack_info" in brandCols) {
            scalarInt(db, "SELECT COUNT(*) FROM brands WHERE TRIM(pack_info) != ''")
        } else 0
        val darCount = scalarInt(db, "SELECT COUNT(*) FROM brands WHERE TRIM(dar) != ''")
        val liveBrands = if (hasBrandLive) {
            scalarInt(db, "SELECT COUNT(*) FROM brands WHERE last_online_updated_at > 0")
        } else 0
        val liveGenerics = if (hasGenLive) {
            scalarInt(db, "SELECT COUNT(*) FROM generics WHERE last_online_updated_at > 0")
        } else 0

        val maxBrandSync = if (hasBrandLive) scalarLong(db, "SELECT MAX(last_online_updated_at) FROM brands") else 0L
        val maxGenSync = if (hasGenLive) scalarLong(db, "SELECT MAX(last_online_updated_at) FROM generics") else 0L

        DatabaseVerificationReport(
            integrityOk = quickOk && brandCount > 0 && genericCount > 0,
            schemaVersion = CATALOG_VERSION,
            dbFileSizeBytes = if (dbFile.exists()) dbFile.length() else 0L,
            isWritable = !db.isReadOnly,
            brandCount = brandCount,
            genericCount = genericCount,
            companyCount = companyCount,
            pricedBrandsCount = pricedCount,
            packInfoBrandsCount = packCount,
            darBrandsCount = darCount,
            liveUpdatedBrandsCount = liveBrands,
            liveUpdatedGenericsCount = liveGenerics,
            genericsWithIndications = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(indication) != ''"),
            genericsWithDosage = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(dose) != ''"),
            genericsWithModeOfAction = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(mode_of_action) != ''"),
            genericsWithInteractions = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(interaction) != ''"),
            genericsWithPrecautions = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(precaution) != ''"),
            genericsWithContraindications = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(contra_indication) != ''"),
            genericsWithSideEffects = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(side_effect) != ''"),
            genericsWithPregnancyInfo = scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(pregnancy_category) != ''"),
            genericsWithOverdose = if (hasOverdose) {
                scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(overdose_effects) != ''")
            } else 0,
            genericsWithStorage = if (hasStorage) {
                scalarInt(db, "SELECT COUNT(*) FROM generics WHERE TRIM(storage_conditions) != ''")
            } else 0,
            lastOnlineSyncAt = maxOf(maxBrandSync, maxGenSync),
            verifiedAt = System.currentTimeMillis(),
            sourceUrlLinkedCount = if ("source_url" in brandCols) {
                scalarInt(db, "SELECT COUNT(*) FROM brands WHERE TRIM(source_url) != ''")
            } else 0,
            herbalBrandsCount = if ("med_type" in brandCols) {
                scalarInt(db, "SELECT COUNT(*) FROM brands WHERE med_type = 'herbal'")
            } else 0,
        )
    }

    suspend fun searchByBrand(rawQuery: String, limit: Int = 80): List<VariantSuggestion> =
        withContext(Dispatchers.IO) {
            val db = ensureReady() ?: return@withContext emptyList()
            val q = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
            if (q.length < 2) return@withContext emptyList()

            val escapedQ = escapeLike(q)
            val prefixArg = "$escapedQ%"
            val containsArg = "%$escapedQ%"

            val hasSourceUrl = "source_url" in tableColumns(db, "brands")
            val urlCol = if (hasSourceUrl) ", b.source_url" else ", ''"
            val sql = """
                SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info$urlCol
                FROM brands b
                JOIN generics g ON b.generic_id = g.id
                JOIN companies c ON b.company_id = c.id
                WHERE b.brand_name_norm LIKE ? ESCAPE '\'
                   OR b.brand_name_norm LIKE ? ESCAPE '\'
                ORDER BY
                    CASE
                        WHEN b.brand_name_norm = ? THEN 0
                        WHEN b.brand_name_norm LIKE ? ESCAPE '\' THEN 1
                        ELSE 2
                    END,
                    CASE WHEN b.price != '' THEN 0 ELSE 1 END,
                    length(b.brand_name_norm),
                    b.brand_name_norm,
                    b.strength_norm
                LIMIT ?
            """.trimIndent()

            executeVariantQuery(
                db = db,
                sql = sql,
                args = arrayOf(prefixArg, containsArg, q, prefixArg, limit.toString()),
            )
        }

    suspend fun searchByGeneric(rawQuery: String, limit: Int = 100): List<VariantSuggestion> =
        withContext(Dispatchers.IO) {
            val db = ensureReady() ?: return@withContext emptyList()
            val q = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
            if (q.length < 2) return@withContext emptyList()

            val escapedQ = escapeLike(q)
            val prefixArg = "$escapedQ%"
            val containsArg = "%$escapedQ%"

            val hasSourceUrl = "source_url" in tableColumns(db, "brands")
            val urlCol = if (hasSourceUrl) ", b.source_url" else ", ''"
            val sql = """
                SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info$urlCol
                FROM brands b
                JOIN generics g ON b.generic_id = g.id
                JOIN companies c ON b.company_id = c.id
                WHERE g.name_norm LIKE ? ESCAPE '\'
                   OR g.name_norm LIKE ? ESCAPE '\'
                   OR g.therapeutic_class LIKE ? ESCAPE '\'
                ORDER BY
                    CASE
                        WHEN g.name_norm = ? THEN 0
                        WHEN g.name_norm LIKE ? ESCAPE '\' THEN 1
                        ELSE 2
                    END,
                    CASE WHEN b.price != '' THEN 0 ELSE 1 END,
                    g.name_norm,
                    b.strength_norm,
                    b.brand_name_norm
                LIMIT ?
            """.trimIndent()

            executeVariantQuery(
                db = db,
                sql = sql,
                args = arrayOf(prefixArg, containsArg, containsArg, q, prefixArg, limit.toString()),
            )
        }

    suspend fun searchCompanies(
        rawQuery: String = "",
        limit: Int = 80,
    ): List<CompanySummary> = withContext(Dispatchers.IO) {
        val directory = getCompanyDirectory()
        val q = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
        if (q.isEmpty()) {
            return@withContext directory.take(limit)
        }
        directory
            .asSequence()
            .filter { it.name.lowercase().contains(q) }
            .sortedWith(
                compareBy<CompanySummary>(
                    {
                        val lower = it.name.lowercase()
                        when {
                            lower == q -> 0
                            lower.startsWith(q) -> 1
                            else -> 2
                        }
                    },
                    { -it.brandCount },
                    { it.name.lowercase() },
                ),
            )
            .take(limit)
            .toList()
    }

    suspend fun getCompanyDirectory(): List<CompanySummary> = withContext(Dispatchers.IO) {
        cachedCompanies?.let { return@withContext it }
        val db = ensureReady() ?: return@withContext emptyList()
        val sql = """
            SELECT c.id, c.name, COUNT(b.id) AS brand_cnt, COUNT(DISTINCT b.generic_id) AS gen_cnt
            FROM companies c
            LEFT JOIN brands b ON b.company_id = c.id
            GROUP BY c.id
            HAVING brand_cnt > 0
            ORDER BY brand_cnt DESC, c.name ASC
        """.trimIndent()
        val out = ArrayList<CompanySummary>()
        db.rawQuery(sql, null).use { cur ->
            while (cur.moveToNext()) {
                out.add(
                    CompanySummary(
                        companyId = cur.getInt(0),
                        name = cur.getString(1).orEmpty(),
                        brandCount = cur.getInt(2),
                        genericCount = cur.getInt(3),
                    ),
                )
            }
        }
        cachedCompanies = out
        out
    }

    suspend fun getCompanyDosageForms(companyId: Int): List<String> = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext emptyList()
        val out = ArrayList<String>()
        db.rawQuery(
            """
            SELECT b.form, COUNT(*) AS cnt
            FROM brands b
            WHERE b.company_id = ? AND b.form != ''
            GROUP BY b.form
            ORDER BY cnt DESC, b.form ASC
            LIMIT 16
            """.trimIndent(),
            arrayOf(companyId.toString()),
        ).use { cur ->
            while (cur.moveToNext()) {
                val form = cur.getString(0).orEmpty().trim()
                if (form.isNotEmpty()) out.add(form)
            }
        }
        out
    }

    suspend fun browseCompanyMedicines(
        companyId: Int,
        rawFilter: String = "",
        dosageForm: String? = null,
        sortByGeneric: Boolean = false,
        limit: Int = 40,
        offset: Int = 0,
    ): Pair<Int, List<VariantSuggestion>> = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext (0 to emptyList())
        val whereClauses = ArrayList<String>()
        val args = ArrayList<String>()

        whereClauses.add("b.company_id = ?")
        args.add(companyId.toString())

        val form = dosageForm?.trim().orEmpty()
        if (form.isNotEmpty()) {
            whereClauses.add("b.form = ?")
            args.add(form)
        }

        val q = rawFilter.trim().lowercase().replace(Regex("\\s+"), " ")
        if (q.isNotEmpty()) {
            val escapedQ = escapeLike(q)
            val containsArg = "%$escapedQ%"
            val strengthContainsArg = "%${escapeLike(q.replace(" ", ""))}%"
            whereClauses.add(
                "(b.brand_name_norm LIKE ? ESCAPE '\\' OR g.name_norm LIKE ? ESCAPE '\\' OR b.strength_norm LIKE ? ESCAPE '\\')",
            )
            args.add(containsArg)
            args.add(containsArg)
            args.add(strengthContainsArg)
        }

        val whereSql = whereClauses.joinToString(" AND ")
        val totalCount = db.rawQuery(
            """
            SELECT COUNT(*)
            FROM brands b
            JOIN generics g ON b.generic_id = g.id
            WHERE $whereSql
            """.trimIndent(),
            args.toTypedArray(),
        ).use { cur ->
            if (cur.moveToFirst()) cur.getInt(0) else 0
        }

        val orderBySql = if (sortByGeneric) {
            "g.name_norm, b.brand_name_norm, b.strength_norm"
        } else {
            "CASE WHEN b.price != '' THEN 0 ELSE 1 END, b.brand_name_norm, b.strength_norm"
        }

        val queryArgs = ArrayList<String>(args)
        queryArgs.add(limit.toString())
        queryArgs.add(offset.toString())

        val hasSourceUrl = "source_url" in tableColumns(db, "brands")
        val urlCol = if (hasSourceUrl) ", b.source_url" else ", ''"
        val sql = """
            SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info$urlCol
            FROM brands b
            JOIN generics g ON b.generic_id = g.id
            JOIN companies c ON b.company_id = c.id
            WHERE $whereSql
            ORDER BY $orderBySql
            LIMIT ? OFFSET ?
        """.trimIndent()

        val items = executeVariantQuery(
            db = db,
            sql = sql,
            args = queryArgs.toTypedArray(),
        )
        totalCount to items
    }

    suspend fun installValidatedDatabase(
        downloadedTempFile: File,
        expectedSha256: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!downloadedTempFile.exists() || downloadedTempFile.length() < 1_000_000L) return@withContext false

        // Optional SHA-256 verification when remote catalog manifest supplies a checksum
        if (!expectedSha256.isNullOrBlank()) {
            val actualSha = computeFileSha256(downloadedTempFile)
            if (actualSha == null || !actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                return@withContext false
            }
        }

        // Verify SQLite magic header ("SQLite format 3") before attempting to open
        val headerOk = runCatching {
            downloadedTempFile.inputStream().use { input ->
                val header = ByteArray(15)
                val n = input.read(header)
                n == 15 && String(header, Charsets.US_ASCII) == "SQLite format 3"
            }
        }.getOrDefault(false)
        if (!headerOk) return@withContext false

        // Open and verify schema + quick_check integrity
        val verified = runCatching {
            SQLiteDatabase.openDatabase(
                downloadedTempFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ).use { testDb ->
                val quickOk = testDb.rawQuery("PRAGMA quick_check", null).use { cur ->
                    cur.moveToFirst() && cur.getString(0).equals("ok", ignoreCase = true)
                }
                val count = scalarInt(testDb, "SELECT COUNT(*) FROM brands")
                quickOk && count > 1000
            }
        }.getOrDefault(false)
        if (!verified) return@withContext false

        mutex.withLock {
            database?.close()
            database = null
            cachedCompanies = null
            val target = context.getDatabasePath(DB_NAME)
            target.parentFile?.mkdirs()
            val stagedFile = File(target.parentFile, "$DB_NAME.new")
            val copiedOk = downloadedTempFile.renameTo(stagedFile) || runCatching {
                downloadedTempFile.copyTo(stagedFile, overwrite = true)
                true
            }.getOrDefault(false)
            if (!copiedOk) {
                stagedFile.delete()
                copyAssetToDatabase(target)
                return@withLock false
            }
            if (target.exists() && !target.delete()) {
                stagedFile.delete()
                copyAssetToDatabase(target)
                return@withLock false
            }
            val swapped = stagedFile.renameTo(target)
            if (!swapped) {
                stagedFile.delete()
                copyAssetToDatabase(target)
                return@withLock false
            }
            val reopened = openWritableWithFallback(target)
            if (reopened != null && !reopened.isReadOnly) {
                ensureLiveSyncColumns(reopened)
            }
            database = reopened
            database != null
        }
    }

    suspend fun applyLiveMedicineBundle(bundle: LiveMedicineFetchBundle): Int =
        withContext(Dispatchers.IO) {
            val db = ensureReady() ?: return@withContext 0
            if (db.isReadOnly) return@withContext 0
            val detail = bundle.detail
            val now = detail.lastOnlineUpdatedAt ?: System.currentTimeMillis()
            val pkg = LiveGenericSyncPackage(
                genericName = detail.genericName,
                genericUrl = detail.liveSourceUrl.orEmpty(),
                therapeuticClass = detail.therapeuticClass,
                indicationText = bundle.rawIndicationText.ifBlank { detail.uses.joinToString("\n") },
                rawDoseText = bundle.rawDoseText.ifBlank {
                    listOfNotNull(
                        detail.adultDose.summary.takeIf { it.isNotBlank() },
                        detail.childDose.summary.takeIf { detail.childDose.isAvailable && it.isNotBlank() },
                    ).joinToString("\n")
                },
                modeOfAction = detail.modeOfAction,
                interaction = detail.interaction,
                contraindications = detail.contraindications,
                precautions = detail.precautions,
                sideEffects = detail.sideEffects,
                pregnancyCategory = detail.pregnancyCategory,
                overdoseEffects = detail.overdoseEffects,
                storageConditions = detail.storageConditions,
                brands = buildList {
                    addAll(bundle.syncedBrands)
                    if (bundle.syncedBrands.none {
                            it.brandName.equals(detail.searchedBrand, ignoreCase = true) &&
                                normalizeStrength(it.strength) == normalizeStrength(detail.strength)
                        }
                    ) {
                        add(
                            LiveAlternateBrandRow(
                                url = detail.liveSourceUrl.orEmpty(),
                                brandName = detail.searchedBrand,
                                dosageForm = detail.dosageForm,
                                strength = detail.strength,
                                company = detail.manufacturer.orEmpty(),
                                unitPriceDisplay = detail.approxMrpBdt.orEmpty(),
                                packInfo = detail.packInfo,
                            ),
                        )
                    }
                },
            )
            applyLiveGenericPackageInternal(db, pkg, now, explicitBrandDar = detail.searchedBrand to detail.dar)
        }

    suspend fun applyLiveGenericPackage(pkg: LiveGenericSyncPackage): Int =
        withContext(Dispatchers.IO) {
            val db = ensureReady() ?: return@withContext 0
            if (db.isReadOnly) return@withContext 0
            applyLiveGenericPackageInternal(db, pkg, System.currentTimeMillis(), explicitBrandDar = null)
        }

    suspend fun upsertMultiSourcePackages(
        packages: List<LiveGenericSyncPackage>,
        manualPreserveKeys: Set<String> = emptySet(),
        medType: String = "allopathic",
        preferLivePrice: Boolean = true,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (packages.isEmpty()) return@withContext 0 to 0
        val db = ensureReady() ?: return@withContext 0 to 0
        if (db.isReadOnly) return@withContext 0 to 0
        val now = System.currentTimeMillis()
        var added = 0
        var updatedPrices = 0
        var companyAdded = false
        mutex.withLock {
            val companyCache = HashMap<String, Int>()
            db.beginTransaction()
            try {
                for (pkg in packages) {
                    if (pkg.genericName.isBlank()) continue
                    val genericId = findOrCreateGeneric(db, pkg, now)
                    for (row in pkg.brands) {
                        val brandName = row.brandName.trim()
                        if (brandName.isEmpty()) continue
                        val bNorm = normalizeText(brandName)
                        val sNorm = normalizeStrength(row.strength)
                        val fNorm = normalizeText(row.dosageForm)
                        if ("$bNorm|$sNorm|$fNorm" in manualPreserveKeys || "$bNorm|$sNorm|" in manualPreserveKeys) {
                            continue
                        }
                        val companyName = row.company.trim().ifBlank { "Unknown" }
                        val (companyId, createdCo) = companyCache[companyName.lowercase(Locale.ROOT)]?.let {
                            it to false
                        } ?: findOrCreateCompany(db, companyName).also {
                            companyCache[companyName.lowercase(Locale.ROOT)] = it.first
                        }
                        if (createdCo) companyAdded = true

                        val existingIds = findMatchingBrandIds(db, bNorm, genericId, sNorm, fNorm)
                        if (existingIds.isNotEmpty()) {
                            for (id in existingIds) {
                                val cv = ContentValues().apply {
                                    if (row.unitPriceDisplay.isNotBlank() && preferLivePrice) {
                                        put("price", row.unitPriceDisplay.trim())
                                    }
                                    if (!row.packInfo.isNullOrBlank() && preferLivePrice) {
                                        put("pack_info", row.packInfo.trim())
                                    }
                                    if (row.url.isNotBlank()) put("source_url", row.url.trim())
                                    put("last_online_updated_at", now)
                                    if (medType == "herbal") put("med_type", "herbal")
                                }
                                if (preferLivePrice) {
                                    val changed = db.update("brands", cv, "id = ?", arrayOf(id.toString()))
                                    if (changed > 0 && row.unitPriceDisplay.isNotBlank()) updatedPrices++
                                } else {
                                    // Fill price/pack/url only where currently blank so primary MedEx links stay intact
                                    if (row.unitPriceDisplay.isNotBlank()) {
                                        val changed = db.update(
                                            "brands",
                                            ContentValues().apply {
                                                put("price", row.unitPriceDisplay.trim())
                                                if (!row.packInfo.isNullOrBlank()) put("pack_info", row.packInfo.trim())
                                                put("last_online_updated_at", now)
                                            },
                                            "id = ? AND (price IS NULL OR TRIM(price) = '')",
                                            arrayOf(id.toString()),
                                        )
                                        if (changed > 0) updatedPrices++
                                    }
                                    if (row.url.isNotBlank()) {
                                        db.update(
                                            "brands",
                                            ContentValues().apply { put("source_url", row.url.trim()) },
                                            "id = ? AND (source_url IS NULL OR TRIM(source_url) = '')",
                                            arrayOf(id.toString()),
                                        )
                                    }
                                }
                            }
                        } else {
                            val cv = ContentValues().apply {
                                put("brand_name", brandName)
                                put("brand_name_norm", bNorm)
                                put("generic_id", genericId)
                                put("company_id", companyId)
                                put("strength", row.strength.trim())
                                put("strength_norm", sNorm)
                                put("form", row.dosageForm.trim())
                                put("form_norm", fNorm)
                                put("price", row.unitPriceDisplay.trim())
                                put("pack_info", row.packInfo?.trim().orEmpty())
                                put("dar", "")
                                put("med_type", medType)
                                put("last_online_updated_at", now)
                                put("source_url", row.url.trim())
                            }
                            if (db.insert("brands", null, cv) > 0L) {
                                added++
                                if (row.unitPriceDisplay.isNotBlank()) updatedPrices++
                            }
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            if (companyAdded || added > 0) cachedCompanies = null
        }
        added to updatedPrices
    }

    suspend fun getBrandSourceUrl(variant: VariantSuggestion): String? = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext null
        findBrandRow(db, variant)?.sourceUrl?.takeIf { it.startsWith("https://") }
    }

    suspend fun updateManualBrandPrice(
        variant: VariantSuggestion,
        unitPriceBdt: Double,
        stripPriceBdt: Double?,
        packInfo: String?,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext 0
        if (db.isReadOnly || unitPriceBdt <= 0.0) return@withContext 0
        mutex.withLock {
            val existingRow = findBrandRow(db, variant) ?: return@withLock 0
            val unitText = String.format(Locale.US, "৳%.2f/pc", unitPriceBdt)
            val resolvedPack = packInfo?.trim()?.takeIf { it.isNotBlank() }
                ?: if (stripPriceBdt != null && stripPriceBdt > 0.0) {
                    String.format(Locale.US, "10's strip: ৳ %.2f", stripPriceBdt)
                } else {
                    existingRow.packInfo
                }
            val cv = ContentValues().apply {
                put("price", unitText)
                if (resolvedPack.isNotBlank()) put("pack_info", resolvedPack)
                put("last_online_updated_at", updatedAt)
            }
            db.update("brands", cv, "id = ?", arrayOf(existingRow.id.toString()))
        }
    }

    private suspend fun applyLiveGenericPackageInternal(
        db: SQLiteDatabase,
        pkg: LiveGenericSyncPackage,
        updatedAt: Long,
        explicitBrandDar: Pair<String, String?>?,
    ): Int = mutex.withLock {
        if (pkg.genericName.isBlank()) return@withLock 0
        var updatedCount = 0
        var companyAdded = false
        db.beginTransaction()
        try {
            val genericId = findOrCreateGeneric(db, pkg, updatedAt)
            val companyCache = HashMap<String, Int>()
            for (row in pkg.brands) {
                val brandName = row.brandName.trim()
                if (brandName.isEmpty()) continue
                val companyName = row.company.trim().ifBlank { "Unknown" }
                val (companyId, createdNewCompany) = companyCache[companyName.lowercase(Locale.ROOT)]?.let {
                    it to false
                } ?: run {
                    val found = findOrCreateCompany(db, companyName)
                    companyCache[companyName.lowercase(Locale.ROOT)] = found.first
                    found
                }
                if (createdNewCompany) companyAdded = true

                val bNorm = normalizeText(brandName)
                val sNorm = normalizeStrength(row.strength)
                val fNorm = normalizeText(row.dosageForm)
                val darOverride = if (explicitBrandDar != null &&
                    explicitBrandDar.first.equals(brandName, ignoreCase = true)
                ) {
                    explicitBrandDar.second?.takeIf { it.isNotBlank() }
                } else {
                    null
                }

                val existingIds = findMatchingBrandIds(db, bNorm, genericId, sNorm, fNorm)
                if (existingIds.isNotEmpty()) {
                    for (id in existingIds) {
                        val cv = ContentValues().apply {
                            if (row.unitPriceDisplay.isNotBlank()) put("price", row.unitPriceDisplay.trim())
                            if (!row.packInfo.isNullOrBlank()) put("pack_info", row.packInfo.trim())
                            if (row.company.isNotBlank()) put("company_id", companyId)
                            if (row.dosageForm.isNotBlank()) {
                                put("form", row.dosageForm.trim())
                                put("form_norm", fNorm)
                            }
                            if (row.strength.isNotBlank()) {
                                put("strength", row.strength.trim())
                                put("strength_norm", sNorm)
                            }
                            if (!darOverride.isNullOrBlank()) put("dar", darOverride)
                            put("last_online_updated_at", updatedAt)
                            if (row.url.isNotBlank()) put("source_url", row.url.trim())
                        }
                        if (cv.size() > 0) {
                            updatedCount += db.update("brands", cv, "id = ?", arrayOf(id.toString()))
                        }
                    }
                } else {
                    val cv = ContentValues().apply {
                        put("brand_name", brandName)
                        put("brand_name_norm", bNorm)
                        put("generic_id", genericId)
                        put("company_id", companyId)
                        put("strength", row.strength.trim())
                        put("strength_norm", sNorm)
                        put("form", row.dosageForm.trim())
                        put("form_norm", fNorm)
                        put("price", row.unitPriceDisplay.trim())
                        put("pack_info", row.packInfo?.trim().orEmpty())
                        put("dar", darOverride.orEmpty())
                        put("med_type", "allopathic")
                        put("last_online_updated_at", updatedAt)
                        put("source_url", row.url.trim())
                    }
                    if (db.insert("brands", null, cv) > 0L) {
                        updatedCount++
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (companyAdded || updatedCount > 0) {
            cachedCompanies = null
        }
        updatedCount
    }

    private fun findOrCreateGeneric(
        db: SQLiteDatabase,
        pkg: LiveGenericSyncPackage,
        updatedAt: Long,
    ): Int {
        val gNorm = normalizeText(pkg.genericName)
        val baseNorm = stripSaltSuffix(gNorm)
        val existingId: Int? = db.rawQuery(
            """
            SELECT id FROM generics
            WHERE name_norm = ? OR base_norm = ? OR name_norm = ? OR base_norm = ?
            ORDER BY
                CASE
                    WHEN name_norm = ? THEN 0
                    WHEN name_norm = ? THEN 1
                    WHEN base_norm = ? THEN 2
                    ELSE 3
                END
            LIMIT 1
            """.trimIndent(),
            arrayOf(gNorm, gNorm, baseNorm, baseNorm, gNorm, baseNorm, baseNorm),
        ).use { cur -> if (cur.moveToFirst()) cur.getInt(0) else null }

        val values = ContentValues().apply {
            if (pkg.therapeuticClass.isNotBlank()) put("therapeutic_class", pkg.therapeuticClass.trim())
            if (pkg.indicationText.isNotBlank()) put("indication", pkg.indicationText.trim())
            if (pkg.rawDoseText.isNotBlank()) put("dose", pkg.rawDoseText.trim())
            if (!pkg.precautions.isNullOrBlank()) put("precaution", pkg.precautions.trim())
            if (!pkg.contraindications.isNullOrBlank()) put("contra_indication", pkg.contraindications.trim())
            if (!pkg.sideEffects.isNullOrBlank()) put("side_effect", pkg.sideEffects.trim())
            if (!pkg.interaction.isNullOrBlank()) put("interaction", pkg.interaction.trim())
            if (!pkg.modeOfAction.isNullOrBlank()) put("mode_of_action", pkg.modeOfAction.trim())
            if (!pkg.pregnancyCategory.isNullOrBlank()) put("pregnancy_category", pkg.pregnancyCategory.trim())
            if (!pkg.overdoseEffects.isNullOrBlank()) put("overdose_effects", pkg.overdoseEffects.trim())
            if (!pkg.storageConditions.isNullOrBlank()) put("storage_conditions", pkg.storageConditions.trim())
            put("last_online_updated_at", updatedAt)
            if (pkg.genericUrl.isNotBlank()) put("source_url", pkg.genericUrl.trim())
        }

        if (existingId != null) {
            db.update("generics", values, "id = ?", arrayOf(existingId.toString()))
            return existingId
        }

        val nextId = scalarInt(db, "SELECT COALESCE(MAX(id), 0) + 1 FROM generics")
        values.put("id", nextId)
        values.put("name", pkg.genericName.trim())
        values.put("name_norm", gNorm)
        values.put("base_norm", baseNorm)
        db.insert("generics", null, values)
        return nextId
    }

    private fun findOrCreateCompany(db: SQLiteDatabase, companyName: String): Pair<Int, Boolean> {
        val trimmed = companyName.trim()
        val found = db.rawQuery(
            "SELECT id FROM companies WHERE LOWER(TRIM(name)) = LOWER(?) LIMIT 1",
            arrayOf(trimmed),
        ).use { cur -> if (cur.moveToFirst()) cur.getInt(0) else null }
        if (found != null) return found to false

        val nextId = scalarInt(db, "SELECT COALESCE(MAX(id), 0) + 1 FROM companies")
        val cv = ContentValues().apply {
            put("id", nextId)
            put("name", trimmed)
        }
        db.insert("companies", null, cv)
        return nextId to true
    }

    private fun findMatchingBrandIds(
        db: SQLiteDatabase,
        bNorm: String,
        genericId: Int,
        sNorm: String,
        fNorm: String,
    ): List<Int> {
        val ids = ArrayList<Int>()
        if (sNorm.isNotEmpty() && fNorm.isNotEmpty()) {
            db.rawQuery(
                "SELECT id FROM brands WHERE brand_name_norm = ? AND generic_id = ? AND strength_norm = ? AND form_norm = ?",
                arrayOf(bNorm, genericId.toString(), sNorm, fNorm),
            ).use { cur ->
                while (cur.moveToNext()) ids.add(cur.getInt(0))
            }
            if (ids.isNotEmpty()) return ids
        }
        if (sNorm.isNotEmpty()) {
            db.rawQuery(
                "SELECT id FROM brands WHERE brand_name_norm = ? AND generic_id = ? AND strength_norm = ?",
                arrayOf(bNorm, genericId.toString(), sNorm),
            ).use { cur ->
                while (cur.moveToNext()) ids.add(cur.getInt(0))
            }
            if (ids.isNotEmpty()) return ids
        }
        return ids
    }

    private fun normalizeText(input: String): String =
        input.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun normalizeStrength(input: String): String =
        input.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "")

    private fun stripSaltSuffix(genericNorm: String): String {
        val suffixes = listOf(
            " sodium", " potassium", " calcium", " hydrochloride", " hcl",
            " sulfate", " sulphate", " trihydrate", " monohydrate", " dihydrate",
            " maleate", " fumarate", " tartrate", " succinate", " besylate",
            " mesylate", " magnesium", " zinc", " nitrate", " phosphate",
            " acetate", " citrate", " oxalate",
        )
        var cleaned = genericNorm
        for (suffix in suffixes) {
            if (cleaned.endsWith(suffix) && cleaned.length > suffix.length + 2) {
                cleaned = cleaned.removeSuffix(suffix).trim()
                break
            }
        }
        return cleaned
    }

    private fun executeVariantQuery(
        db: SQLiteDatabase,
        sql: String,
        args: Array<String>,
    ): List<VariantSuggestion> {
        val out = ArrayList<VariantSuggestion>()
        db.rawQuery(sql, args).use { cur ->
            while (cur.moveToNext()) {
                out.add(
                    VariantSuggestion(
                        catalogBrandId = cur.getInt(0),
                        brandName = cur.getString(1).orEmpty(),
                        genericName = cur.getString(2).orEmpty(),
                        strength = cur.getString(3).orEmpty(),
                        dosageForm = cur.getString(4).orEmpty(),
                        manufacturer = cur.getString(5).orEmpty(),
                        approxMrpBdt = cur.getString(6)?.takeIf { it.isNotBlank() },
                        dar = cur.getString(7)?.takeIf { it.isNotBlank() },
                        catalogGenericId = cur.getInt(8),
                        packInfo = if (cur.columnCount > 9) cur.getString(9)?.takeIf { it.isNotBlank() } else null,
                        sourceUrl = if (cur.columnCount > 10) cur.getString(10)?.takeIf { it.isNotBlank() } else null,
                    ),
                )
            }
        }
        return out
    }

    suspend fun countByCategory(category: String): Int = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext 0
        if (category == "All") return@withContext scalarInt(db, "SELECT COUNT(*) FROM brands")
        val whereClause = categorySqlClause(category)
        scalarInt(
            db,
            "SELECT COUNT(*) FROM brands b JOIN generics g ON b.generic_id = g.id WHERE $whereClause",
        )
    }

    suspend fun searchVariants(
        rawQuery: String,
        limit: Int = 80,
    ): List<VariantSuggestion> = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext emptyList()
        val q = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
        if (q.length < 2) return@withContext emptyList()

        val escapedQ = escapeLike(q)
        val prefixArg = "$escapedQ%"
        val containsArg = "%$escapedQ%"

        val hasSourceUrl = "source_url" in tableColumns(db, "brands")
        val urlCol = if (hasSourceUrl) ", b.source_url" else ", ''"
        val sql = """
            SELECT
                b.id,
                b.brand_name,
                g.name,
                b.strength,
                b.form,
                c.name,
                b.price,
                b.dar,
                b.generic_id,
                b.pack_info$urlCol
            FROM brands b
            JOIN generics g ON b.generic_id = g.id
            JOIN companies c ON b.company_id = c.id
            WHERE b.brand_name_norm LIKE ? ESCAPE '\'
               OR g.name_norm LIKE ? ESCAPE '\'
               OR g.therapeutic_class LIKE ? ESCAPE '\'
               OR b.brand_name_norm LIKE ? ESCAPE '\'
            ORDER BY
                CASE
                    WHEN b.brand_name_norm = ? THEN 0
                    WHEN b.brand_name_norm LIKE ? ESCAPE '\' THEN 1
                    WHEN g.name_norm = ? THEN 2
                    WHEN g.name_norm LIKE ? ESCAPE '\' THEN 3
                    WHEN b.price != '' THEN 4
                    ELSE 5
                END,
                CASE WHEN b.price != '' THEN 0 ELSE 1 END,
                length(b.brand_name_norm),
                b.brand_name_norm,
                b.strength_norm
            LIMIT ?
        """.trimIndent()

        val out = ArrayList<VariantSuggestion>()
        db.rawQuery(
            sql,
            arrayOf(
                prefixArg,
                prefixArg,
                containsArg,
                containsArg,
                q,
                prefixArg,
                q,
                prefixArg,
                limit.toString(),
            ),
        ).use { cur ->
            while (cur.moveToNext()) {
                out.add(
                    VariantSuggestion(
                        catalogBrandId = cur.getInt(0),
                        brandName = cur.getString(1).orEmpty(),
                        genericName = cur.getString(2).orEmpty(),
                        strength = cur.getString(3).orEmpty(),
                        dosageForm = cur.getString(4).orEmpty(),
                        manufacturer = cur.getString(5).orEmpty(),
                        approxMrpBdt = cur.getString(6)?.takeIf { it.isNotBlank() },
                        dar = cur.getString(7)?.takeIf { it.isNotBlank() },
                        catalogGenericId = cur.getInt(8),
                        packInfo = cur.getString(9)?.takeIf { it.isNotBlank() },
                        sourceUrl = if (cur.columnCount > 10) cur.getString(10)?.takeIf { it.isNotBlank() } else null,
                    ),
                )
            }
        }
        out
    }

    suspend fun browseCatalog(
        category: String,
        sortByGeneric: Boolean,
        limit: Int = 80,
        offset: Int = 0,
    ): List<VariantSuggestion> = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext emptyList()
        val whereClause = categorySqlClause(category)

        // When viewing "All" with no offset, surface well-known BD brands first for fast counter UX
        val orderBy = if (category == "All" && !sortByGeneric && offset == 0) {
            """
            CASE
                WHEN b.brand_name_norm IN ('monas','napa','napa extend','napa extra','seclo','sergel','pantonix','maxpro','nexum','fexo','alatrol','zimax','cef-3','ciprocin','amodis','moxacil','motigut','angilock','camlodin','comet','lipicon','flexi','napro','sultolin','losectil','azmasol','orsaline-n','telfast','ace','fast') THEN 0
                WHEN b.price != '' AND g.indication != '' THEN 1
                WHEN b.price != '' THEN 2
                ELSE 3
            END,
            b.brand_name_norm,
            b.strength_norm
            """.trimIndent()
        } else if (sortByGeneric) {
            """
            CASE WHEN g.indication != '' THEN 0 ELSE 1 END,
            g.name_norm,
            b.brand_name_norm,
            b.strength_norm
            """.trimIndent()
        } else {
            """
            CASE WHEN b.price != '' AND g.indication != '' THEN 0 WHEN b.price != '' THEN 1 ELSE 2 END,
            b.brand_name_norm,
            b.strength_norm
            """.trimIndent()
        }

        val hasSourceUrl = "source_url" in tableColumns(db, "brands")
        val urlCol = if (hasSourceUrl) ", b.source_url" else ", ''"
        val sql = """
            SELECT
                b.id,
                b.brand_name,
                g.name,
                b.strength,
                b.form,
                c.name,
                b.price,
                b.dar,
                b.generic_id,
                b.pack_info$urlCol
            FROM brands b
            JOIN generics g ON b.generic_id = g.id
            JOIN companies c ON b.company_id = c.id
            WHERE $whereClause
            ORDER BY $orderBy
            LIMIT ? OFFSET ?
        """.trimIndent()

        val out = ArrayList<VariantSuggestion>()
        db.rawQuery(sql, arrayOf(limit.toString(), offset.toString())).use { cur ->
            while (cur.moveToNext()) {
                out.add(
                    VariantSuggestion(
                        catalogBrandId = cur.getInt(0),
                        brandName = cur.getString(1).orEmpty(),
                        genericName = cur.getString(2).orEmpty(),
                        strength = cur.getString(3).orEmpty(),
                        dosageForm = cur.getString(4).orEmpty(),
                        manufacturer = cur.getString(5).orEmpty(),
                        approxMrpBdt = cur.getString(6)?.takeIf { it.isNotBlank() },
                        dar = cur.getString(7)?.takeIf { it.isNotBlank() },
                        catalogGenericId = cur.getInt(8),
                        packInfo = cur.getString(9)?.takeIf { it.isNotBlank() },
                        sourceUrl = if (cur.columnCount > 10) cur.getString(10)?.takeIf { it.isNotBlank() } else null,
                    ),
                )
            }
        }
        out
    }

    suspend fun loadMedicineDetail(
        variant: VariantSuggestion,
    ): CachedMedicineRecord? = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext null

        val brandRow = findBrandRow(db, variant) ?: return@withContext null
        val genericId = brandRow.genericId
        val strengthNorm = brandRow.strengthNorm

        // Fetch full generic clinical monograph (including online-synced fields if present)
        var genericName = brandRow.genericName
        var therapeuticClass = ""
        var indication = ""
        var doseText = ""
        var precaution = ""
        var contraIndication = ""
        var sideEffect = ""
        var interaction = ""
        var modeOfAction = ""
        var pregnancyCategory = ""
        var overdoseEffects = ""
        var storageConditions = ""
        var genericUpdatedAt = 0L
        var genericSourceUrl = ""

        val genCols = tableColumns(db, "generics")
        val hasExtendedGenCols = "overdose_effects" in genCols && "storage_conditions" in genCols &&
            "last_online_updated_at" in genCols && "source_url" in genCols

        val genSql = if (hasExtendedGenCols) {
            """
            SELECT name, therapeutic_class, indication, dose, precaution, contra_indication,
                   side_effect, interaction, mode_of_action, pregnancy_category,
                   overdose_effects, storage_conditions, last_online_updated_at, source_url
            FROM generics
            WHERE id = ?
            LIMIT 1
            """.trimIndent()
        } else {
            """
            SELECT name, therapeutic_class, indication, dose, precaution, contra_indication,
                   side_effect, interaction, mode_of_action, pregnancy_category
            FROM generics
            WHERE id = ?
            LIMIT 1
            """.trimIndent()
        }

        db.rawQuery(genSql, arrayOf(genericId.toString())).use { cur ->
            if (cur.moveToFirst()) {
                genericName = cur.getString(0).orEmpty()
                therapeuticClass = cur.getString(1).orEmpty()
                indication = cur.getString(2).orEmpty()
                doseText = cur.getString(3).orEmpty()
                precaution = cur.getString(4).orEmpty()
                contraIndication = cur.getString(5).orEmpty()
                sideEffect = cur.getString(6).orEmpty()
                interaction = cur.getString(7).orEmpty()
                modeOfAction = cur.getString(8).orEmpty()
                pregnancyCategory = cur.getString(9).orEmpty()
                if (hasExtendedGenCols) {
                    overdoseEffects = cur.getString(10).orEmpty()
                    storageConditions = cur.getString(11).orEmpty()
                    genericUpdatedAt = cur.getLong(12)
                    genericSourceUrl = cur.getString(13).orEmpty()
                }
            }
        }

        // Fetch equivalent Bangladeshi alternative brands for the SAME generic + strength
        // (and matching dosage form when strength is empty so unrelated forms don't mix).
        val alternatives = ArrayList<AlternativeBrand>()
        val altFilterClause = if (strengthNorm.isNotBlank()) {
            "b.generic_id = ? AND b.strength_norm = ?"
        } else {
            "b.generic_id = ? AND b.strength_norm = '' AND b.form_norm = ?"
        }
        val altFilterArg = if (strengthNorm.isNotBlank()) strengthNorm else brandRow.formNorm
        db.rawQuery(
            """
            SELECT b.brand_name, b.strength, b.form, c.name, b.price, b.dar, b.pack_info
            FROM brands b
            JOIN companies c ON b.company_id = c.id
            WHERE $altFilterClause
            ORDER BY
                CASE WHEN b.brand_name = ? THEN 0 ELSE 1 END,
                CASE WHEN b.price != '' THEN 0 ELSE 1 END,
                CASE
                    WHEN c.name LIKE 'Square%' OR c.name LIKE 'Beximco%' OR c.name LIKE 'Incepta%'
                      OR c.name LIKE 'Renata%' OR c.name LIKE 'ACME%' OR c.name LIKE 'The ACME%'
                      OR c.name LIKE 'Opsonin%' OR c.name LIKE 'Healthcare%' OR c.name LIKE 'Eskayef%'
                      OR c.name LIKE 'SK+F%' OR c.name LIKE 'Aristopharma%' OR c.name LIKE 'Drug International%'
                      OR c.name LIKE 'ACI%' OR c.name LIKE 'Popular%' OR c.name LIKE 'Radiant%'
                    THEN 0 ELSE 1
                END,
                b.brand_name_norm
            LIMIT 120
            """.trimIndent(),
            arrayOf(genericId.toString(), altFilterArg, brandRow.brandName),
        ).use { cur ->
            while (cur.moveToNext()) {
                val bName = cur.getString(0).orEmpty()
                val str = cur.getString(1).orEmpty()
                val form = cur.getString(2).orEmpty()
                val company = cur.getString(3).orEmpty()
                val price = cur.getString(4).orEmpty()
                val dar = cur.getString(5).orEmpty()
                val packInfo = cur.getString(6).orEmpty()
                alternatives.add(
                    AlternativeBrand(
                        brandName = bName,
                        strengthAndForm = listOf(str, form).filter { it.isNotBlank() }.joinToString(" "),
                        company = company,
                        approxMrpBdt = if (price.isNotBlank()) price else "Price unavailable",
                        packInfo = packInfo.takeIf { it.isNotBlank() },
                        priceUncertain = price.isBlank(),
                        dar = dar.takeIf { it.isNotBlank() },
                    ),
                )
            }
        }

        val uses = splitUses(indication)
        val (adultDose, childDose) = splitDosage(doseText)
        val effectiveOnlineTs = maxOf(brandRow.lastOnlineUpdatedAt, genericUpdatedAt).takeIf { it > 0L }
        val effectiveSourceUrl = brandRow.sourceUrl.ifBlank { genericSourceUrl }.takeIf { it.isNotBlank() }

        val detail = MedicineDetailPayload(
            searchedBrand = brandRow.brandName,
            genericName = genericName,
            strength = brandRow.strength,
            dosageForm = brandRow.form,
            therapeuticClass = therapeuticClass,
            alternatives = alternatives,
            uses = uses,
            adultDose = adultDose,
            childDose = childDose,
            dataNote = buildString {
                if (effectiveOnlineTs != null) {
                    val srcName = when {
                        effectiveSourceUrl?.contains("medeasy.health", ignoreCase = true) == true -> "MedEasy BD"
                        effectiveSourceUrl?.contains("arogga.com", ignoreCase = true) == true -> "Arogga BD"
                        else -> "MedEx BD"
                    }
                    append("Offline DB (Live-updated from $srcName)")
                } else {
                    append("Offline Medicine Database (MedEx + DGDA + MedEasy)")
                }
                if (brandRow.dar.isNotBlank()) append(" • DAR: ${brandRow.dar}")
            },
            dar = brandRow.dar.takeIf { it.isNotBlank() },
            pregnancyCategory = pregnancyCategory.takeIf { it.isNotBlank() },
            sideEffects = sideEffect.takeIf { it.isNotBlank() },
            contraindications = contraIndication.takeIf { it.isNotBlank() },
            approxMrpBdt = brandRow.price.takeIf { it.isNotBlank() },
            packInfo = brandRow.packInfo.takeIf { it.isNotBlank() },
            manufacturer = brandRow.companyName.takeIf { it.isNotBlank() },
            interaction = interaction.takeIf { it.isNotBlank() },
            modeOfAction = modeOfAction.takeIf { it.isNotBlank() },
            precautions = precaution.takeIf { it.isNotBlank() },
            overdoseEffects = overdoseEffects.takeIf { it.isNotBlank() },
            storageConditions = storageConditions.takeIf { it.isNotBlank() },
            lastOnlineUpdatedAt = effectiveOnlineTs,
            liveSourceUrl = effectiveSourceUrl,
        )

        val now = System.currentTimeMillis()
        val parsedUnit = Regex("""(\d+(?:,\d{3})*(?:\.\d+)?)""")
            .find(brandRow.price)
            ?.groupValues?.get(1)
            ?.replace(",", "")
            ?.toDoubleOrNull()
            ?.takeIf { it > 0.0 }
            ?: 0.0
        val lowerForm = brandRow.form.lowercase(Locale.ROOT)
        val parsedStrip = if (parsedUnit > 0.0 && (lowerForm.contains("tablet") || lowerForm.contains("capsule") || lowerForm.contains("caplet"))) {
            kotlin.math.round(parsedUnit * 10.0 * 100.0) / 100.0
        } else {
            null
        }
        CachedMedicineRecord(
            cacheKey = listOf(brandRow.brandName, genericName, brandRow.strength, brandRow.form)
                .joinToString("|") { it.lowercase().trim().replace(Regex("\\s+"), " ") }
                .ifBlank { variant.cacheKey },
            detail = detail,
            isBookmarked = false,
            lastAccessedAt = now,
            updatedAt = effectiveOnlineTs ?: 0L,
            sourceModel = if (effectiveOnlineTs != null) LIVE_SYNCED_CATALOG_LABEL else OFFLINE_CATALOG_LABEL,
            webGrounded = effectiveOnlineTs != null,
            loadedFromCache = effectiveOnlineTs == null,
            unitPriceBdt = parsedUnit,
            stripPriceBdt = parsedStrip,
            packSize = brandRow.packInfo.takeIf { it.isNotBlank() },
            lastUpdated = effectiveOnlineTs ?: 0L,
            priceSource = if (effectiveOnlineTs != null) "Live Web" else "Local Cache",
        )
    }

    private fun findBrandRow(db: SQLiteDatabase, variant: VariantSuggestion): BrandRow? {
        val brandCols = tableColumns(db, "brands")
        val hasBrandLiveCols = "last_online_updated_at" in brandCols && "source_url" in brandCols
        val liveSelectCols = if (hasBrandLiveCols) ", b.last_online_updated_at, b.source_url" else ", 0, ''"
        val baseSelect = """
            SELECT b.id, b.brand_name, b.generic_id, g.name, b.strength, b.strength_norm, b.form, b.form_norm,
                   b.dar, b.price, b.pack_info, c.name$liveSelectCols
            FROM brands b
            JOIN generics g ON b.generic_id = g.id
            JOIN companies c ON b.company_id = c.id
        """.trimIndent()
        if (variant.catalogBrandId != null && variant.catalogBrandId > 0) {
            db.rawQuery(
                "$baseSelect WHERE b.id = ? LIMIT 1",
                arrayOf(variant.catalogBrandId.toString()),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }

        val bNorm = variant.brandName.trim().lowercase(Locale.ROOT)
        val sNorm = variant.strength.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "")
        val fNorm = variant.dosageForm.trim().lowercase(Locale.ROOT)
        if (bNorm.isNotEmpty() && sNorm.isNotEmpty() && fNorm.isNotEmpty()) {
            db.rawQuery(
                "$baseSelect WHERE b.brand_name_norm = ? AND b.strength_norm = ? AND b.form_norm = ? LIMIT 1",
                arrayOf(bNorm, sNorm, fNorm),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }
        if (bNorm.isNotEmpty() && sNorm.isNotEmpty()) {
            db.rawQuery(
                "$baseSelect WHERE b.brand_name_norm = ? AND b.strength_norm = ? LIMIT 1",
                arrayOf(bNorm, sNorm),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }

        // Exact brand name match only (never LIKE prefix or generic fallback that silently jumps to another brand)
        if (bNorm.isNotEmpty() && sNorm.isEmpty()) {
            db.rawQuery(
                "$baseSelect WHERE b.brand_name_norm = ? LIMIT 1",
                arrayOf(bNorm),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }
        return null
    }

    private fun android.database.Cursor.toBrandRow(): BrandRow = BrandRow(
        id = getInt(0),
        brandName = getString(1).orEmpty(),
        genericId = getInt(2),
        genericName = getString(3).orEmpty(),
        strength = getString(4).orEmpty(),
        strengthNorm = getString(5).orEmpty(),
        form = getString(6).orEmpty(),
        formNorm = getString(7).orEmpty(),
        dar = getString(8).orEmpty(),
        price = getString(9).orEmpty(),
        packInfo = getString(10).orEmpty(),
        companyName = if (columnCount > 11) getString(11).orEmpty() else "",
        lastOnlineUpdatedAt = if (columnCount > 12) getLong(12) else 0L,
        sourceUrl = if (columnCount > 13) getString(13).orEmpty() else "",
    )

    private fun splitUses(indication: String): List<String> {
        val cleaned = indication.trim()
        if (cleaned.isEmpty()) return emptyList()
        val parts = cleaned
            .split(Regex("\\n+|;|\\. (?=[A-Z])|, (?=[A-Z][a-z]+ )"))
            .map { it.trim().trimEnd('.', ',') }
            .filter { it.length >= 4 }
        return if (parts.size >= 2) {
            parts.take(5)
        } else {
            listOf(cleaned.take(320))
        }
    }

    private fun splitDosage(doseText: String): Pair<DosageSection, DosageSection> {
        val cleaned = doseText.trim()
        if (cleaned.isEmpty()) {
            return DosageSection(
                isAvailable = true,
                summary = "Dosage details are not bundled for this entry. Verify with package insert or tap AI Refresh.",
            ) to DosageSection(
                isAvailable = false,
                summary = "Not recommended / Consult a physician for pediatric dosing.",
            )
        }

        val lines = cleaned.split(Regex("\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val childRegex = Regex("\\b(child|children|pediatric|paediatric|infant|neonat|baby|months? of age|under \\d+ years?)\\b", RegexOption.IGNORE_CASE)
        val adultLines = ArrayList<String>()
        val childLines = ArrayList<String>()

        for (line in lines) {
            if (childRegex.containsMatchIn(line)) {
                childLines.add(line)
            } else {
                adultLines.add(line)
            }
        }

        val adultSummary = adultLines.joinToString("\n").ifBlank { cleaned }.take(550)
        val childSection = if (childLines.isNotEmpty()) {
            DosageSection(
                isAvailable = true,
                summary = childLines.joinToString("\n").take(500),
                note = "Always verify weight-based pediatric dosing with a physician.",
            )
        } else {
            DosageSection(
                isAvailable = false,
                summary = "Not recommended / Consult a physician for pediatric dosing.",
            )
        }

        return DosageSection(isAvailable = true, summary = adultSummary) to childSection
    }

    private fun categorySqlClause(category: String): String {
        return when (category) {
            "Gastric" -> "(lower(g.therapeutic_class) LIKE '%proton pump%' OR lower(g.therapeutic_class) LIKE '%antacid%' OR lower(g.therapeutic_class) LIKE '%h2%' OR lower(g.therapeutic_class) LIKE '%prokinetic%' OR lower(g.therapeutic_class) LIKE '%anti-emetic%' OR lower(g.therapeutic_class) LIKE '%antiemetic%' OR lower(g.therapeutic_class) LIKE '%ulcer%')"
            "Pain" -> "(lower(g.therapeutic_class) LIKE '%analgesic%' OR lower(g.therapeutic_class) LIKE '%nsaid%' OR lower(g.therapeutic_class) LIKE '%antipyretic%' OR lower(g.therapeutic_class) LIKE '%muscle relax%')"
            "Allergy" -> "(lower(g.therapeutic_class) LIKE '%histamine%' OR lower(g.therapeutic_class) LIKE '%allergy%')"
            "Antibiotic" -> "(lower(g.therapeutic_class) LIKE '%antibiotic%' OR lower(g.therapeutic_class) LIKE '%macrolide%' OR lower(g.therapeutic_class) LIKE '%cephalosporin%' OR lower(g.therapeutic_class) LIKE '%penicillin%' OR lower(g.therapeutic_class) LIKE '%quinolone%' OR lower(g.therapeutic_class) LIKE '%nitroimidazole%' OR lower(g.therapeutic_class) LIKE '%anti-bacterial%' OR lower(g.therapeutic_class) LIKE '%antibacterial%')"
            "Asthma" -> "(lower(g.therapeutic_class) LIKE '%leukotriene%' OR lower(g.therapeutic_class) LIKE '%bronchodilator%' OR lower(g.therapeutic_class) LIKE '%asthma%' OR lower(g.therapeutic_class) LIKE '%inhal%')"
            "BP & Heart" -> "(lower(g.therapeutic_class) LIKE '%hypertens%' OR lower(g.therapeutic_class) LIKE '%arb%' OR lower(g.therapeutic_class) LIKE '%ace inhibitor%' OR lower(g.therapeutic_class) LIKE '%calcium channel%' OR lower(g.therapeutic_class) LIKE '%beta blocker%' OR lower(g.therapeutic_class) LIKE '%statin%' OR lower(g.therapeutic_class) LIKE '%lipid%' OR lower(g.therapeutic_class) LIKE '%anti-anginal%')"
            "Diabetes" -> "(lower(g.therapeutic_class) LIKE '%diabet%' OR lower(g.therapeutic_class) LIKE '%insulin%' OR lower(g.therapeutic_class) LIKE '%biguanide%' OR lower(g.therapeutic_class) LIKE '%sulfonylurea%' OR lower(g.therapeutic_class) LIKE '%dpp%')"
            "ORS / GI" -> "(lower(g.therapeutic_class) LIKE '%electrolyte%' OR lower(g.therapeutic_class) LIKE '%diarrh%' OR lower(g.therapeutic_class) LIKE '%laxative%' OR lower(g.therapeutic_class) LIKE '%antispasmodic%' OR lower(g.therapeutic_class) LIKE '%prokinetic%')"
            else -> "1=1"
        }
    }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun scalarInt(db: SQLiteDatabase, sql: String): Int {
        return db.rawQuery(sql, null).use { cur ->
            if (cur.moveToFirst()) cur.getInt(0) else 0
        }
    }

    private fun scalarLong(db: SQLiteDatabase, sql: String): Long {
        return db.rawQuery(sql, null).use { cur ->
            if (cur.moveToFirst()) cur.getLong(0) else 0L
        }
    }

    private fun computeFileSha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private data class BrandRow(
        val id: Int,
        val brandName: String,
        val genericId: Int,
        val genericName: String,
        val strength: String,
        val strengthNorm: String,
        val form: String,
        val formNorm: String,
        val dar: String,
        val price: String = "",
        val packInfo: String = "",
        val companyName: String = "",
        val lastOnlineUpdatedAt: Long = 0L,
        val sourceUrl: String = "",
    )

    companion object {
        private val sharedMutex = Mutex()
        private const val ASSET_GZ_NAME = "medidesk_catalog.dbz"
        private const val ASSET_NAME = "medidesk_catalog.db"
        private const val DB_NAME = "medidesk_catalog.db"
        private const val PREFS_NAME = "medidesk_catalog_prefs"
        private const val KEY_VERSION = "catalog_db_version"
        private const val CATALOG_VERSION = 5
        const val OFFLINE_CATALOG_LABEL = "Offline DB (DGDA + MedEx + Arogga + MedEasy)"
        const val LIVE_SYNCED_CATALOG_LABEL = "Live Multi-Source"
    }
}
