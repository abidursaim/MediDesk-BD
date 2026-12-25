package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import com.example.data.model.AlternativeBrand
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CompanySummary
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.VariantSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class CatalogStats(
    val brandCount: Int = 0,
    val genericCount: Int = 0,
    val companyCount: Int = 0,
) {
    val isReady: Boolean get() = brandCount > 0
}

/**
 * Fast read-only SQLite engine backed by pre-built assets/medidesk_catalog.db
 * Merged from public Bangladeshi medicine datasets:
 *  - MedEx CSV (Mahadih534/all-Bangladeshi-medicines)
 *  - DGDA Allopathic JSON (sabsar42/Bangladesh-Medicine-Data-Analysis)
 *  - WSAyan/medicinedb clinical generic monographs (MIT License)
 */
class OfflineCatalogDatabase(private val context: Context) {

    private val mutex = Mutex()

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

            val opened = runCatching {
                SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                )
            }.getOrNull() ?: run {
                // Retry once by re-copying in case the local copy was corrupted
                if (!needsCopy && copyAssetToDatabase(dbFile)) {
                    runCatching {
                        SQLiteDatabase.openDatabase(
                            dbFile.absolutePath,
                            null,
                            SQLiteDatabase.OPEN_READONLY,
                        )
                    }.getOrNull()
                } else {
                    null
                }
            }

            if (opened != null) {
                prefs.edit { putInt(KEY_VERSION, CATALOG_VERSION) }
                database = opened
            }
            opened
        }
    }

    private fun copyAssetToDatabase(target: File): Boolean = runCatching {
        target.parentFile?.mkdirs()
        val tempFile = File(target.parentFile, "$DB_NAME.tmp")
        if (tempFile.exists()) tempFile.delete()
        context.assets.open(ASSET_NAME).use { input ->
            FileOutputStream(tempFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        if (target.exists() && !target.delete()) {
            tempFile.delete()
            return@runCatching false
        }
        val renamed = tempFile.renameTo(target)
        if (!renamed || !target.exists() || target.length() < 1_000_000L) {
            tempFile.delete()
            return@runCatching false
        }
        true
    }.getOrDefault(false)

    suspend fun getStats(): CatalogStats = withContext(Dispatchers.IO) {
        val db = ensureReady() ?: return@withContext CatalogStats()
        val brands = scalarInt(db, "SELECT COUNT(*) FROM brands")
        val generics = scalarInt(db, "SELECT COUNT(*) FROM generics")
        val companies = scalarInt(db, "SELECT COUNT(*) FROM companies")
        CatalogStats(brands, generics, companies)
    }

    suspend fun searchByBrand(rawQuery: String, limit: Int = 80): List<VariantSuggestion> =
        withContext(Dispatchers.IO) {
            val db = ensureReady() ?: return@withContext emptyList()
            val q = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
            if (q.length < 2) return@withContext emptyList()

            val escapedQ = escapeLike(q)
            val prefixArg = "$escapedQ%"
            val containsArg = "%$escapedQ%"

            val sql = """
                SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info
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

            val sql = """
                SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info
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

        val sql = """
            SELECT b.id, b.brand_name, g.name, b.strength, b.form, c.name, b.price, b.dar, b.generic_id, b.pack_info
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

    suspend fun installValidatedDatabase(downloadedTempFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!downloadedTempFile.exists() || downloadedTempFile.length() < 1_000_000L) return@withContext false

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
                SQLiteDatabase.OPEN_READONLY,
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
            database = runCatching {
                SQLiteDatabase.openDatabase(target.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            }.getOrNull()
            database != null
        }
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
                b.pack_info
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
                b.pack_info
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

        // Fetch full generic clinical monograph
        var genericName = brandRow.genericName
        var therapeuticClass = ""
        var indication = ""
        var doseText = ""
        var precaution = ""
        var contraIndication = ""
        var sideEffect = ""
        var pregnancyCategory = ""

        db.rawQuery(
            """
            SELECT name, therapeutic_class, indication, dose, precaution, contra_indication, side_effect, pregnancy_category
            FROM generics
            WHERE id = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(genericId.toString()),
        ).use { cur ->
            if (cur.moveToFirst()) {
                genericName = cur.getString(0).orEmpty()
                therapeuticClass = cur.getString(1).orEmpty()
                indication = cur.getString(2).orEmpty()
                doseText = cur.getString(3).orEmpty()
                precaution = cur.getString(4).orEmpty()
                contraIndication = cur.getString(5).orEmpty()
                sideEffect = cur.getString(6).orEmpty()
                pregnancyCategory = cur.getString(7).orEmpty()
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
                append("Offline Medicine Database (MedEx + DGDA + medicinedb MIT)")
                if (brandRow.dar.isNotBlank()) append(" • DAR: ${brandRow.dar}")
            },
            dar = brandRow.dar.takeIf { it.isNotBlank() },
            pregnancyCategory = pregnancyCategory.takeIf { it.isNotBlank() },
            sideEffects = sideEffect.takeIf { it.isNotBlank() }?.take(420),
            contraindications = contraIndication.ifBlank { precaution }.takeIf { it.isNotBlank() }?.take(420),
            approxMrpBdt = brandRow.price.takeIf { it.isNotBlank() },
            packInfo = brandRow.packInfo.takeIf { it.isNotBlank() },
        )

        val now = System.currentTimeMillis()
        CachedMedicineRecord(
            cacheKey = listOf(brandRow.brandName, genericName, brandRow.strength, brandRow.form)
                .joinToString("|") { it.lowercase().trim().replace(Regex("\\s+"), " ") }
                .ifBlank { variant.cacheKey },
            detail = detail,
            isBookmarked = false,
            lastAccessedAt = now,
            updatedAt = now,
            sourceModel = OFFLINE_CATALOG_LABEL,
            webGrounded = false,
            loadedFromCache = true,
        )
    }

    private fun findBrandRow(db: SQLiteDatabase, variant: VariantSuggestion): BrandRow? {
        val baseSelect = """
            SELECT b.id, b.brand_name, b.generic_id, g.name, b.strength, b.strength_norm, b.form, b.form_norm, b.dar, b.price, b.pack_info
            FROM brands b JOIN generics g ON b.generic_id = g.id
        """.trimIndent()
        if (variant.catalogBrandId != null && variant.catalogBrandId > 0) {
            db.rawQuery(
                "$baseSelect WHERE b.id = ? LIMIT 1",
                arrayOf(variant.catalogBrandId.toString()),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }

        val bNorm = variant.brandName.trim().lowercase()
        val sNorm = variant.strength.trim().lowercase().replace(Regex("\\s+"), "")
        if (bNorm.isNotEmpty() && sNorm.isNotEmpty()) {
            db.rawQuery(
                "$baseSelect WHERE b.brand_name_norm = ? AND b.strength_norm = ? LIMIT 1",
                arrayOf(bNorm, sNorm),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }

        if (bNorm.isNotEmpty()) {
            val escapedB = escapeLike(bNorm)
            db.rawQuery(
                "$baseSelect WHERE b.brand_name_norm = ? OR b.brand_name_norm LIKE ? ESCAPE '\\' ORDER BY CASE WHEN b.brand_name_norm = ? THEN 0 ELSE 1 END LIMIT 1",
                arrayOf(bNorm, "$escapedB%", bNorm),
            ).use { cur ->
                if (cur.moveToFirst()) return cur.toBrandRow()
            }
        }

        val gNorm = variant.genericName.trim().lowercase()
        if (gNorm.isNotEmpty()) {
            val escapedG = escapeLike(gNorm)
            db.rawQuery(
                "$baseSelect WHERE g.name_norm LIKE ? ESCAPE '\\' LIMIT 1",
                arrayOf("$escapedG%"),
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
    )

    companion object {
        private const val ASSET_NAME = "medidesk_catalog.db"
        private const val DB_NAME = "medidesk_catalog.db"
        private const val PREFS_NAME = "medidesk_catalog_prefs"
        private const val KEY_VERSION = "catalog_db_version"
        private const val CATALOG_VERSION = 1
        const val OFFLINE_CATALOG_LABEL = "Offline DB (DGDA + MedEx)"
    }
}
