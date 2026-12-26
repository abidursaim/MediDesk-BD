package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicineDao {

    // ---------- Scalable Auto-Synced Medicine Catalog (`medicines`) ----------

    @Query("SELECT COUNT(*) FROM medicines")
    fun observeCatalogMedicineCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM medicines")
    suspend fun getCatalogMedicineCount(): Int

    @Query("SELECT * FROM medicines WHERE id = :id LIMIT 1")
    suspend fun getCatalogMedicineById(id: String): MedicineEntity?

    @Query("SELECT * FROM medicines WHERE id IN (:ids)")
    suspend fun getCatalogMedicinesByIds(ids: List<String>): List<MedicineEntity>

    @Query(
        """
        SELECT * FROM medicines
        WHERE brandName LIKE :pattern ESCAPE '\' COLLATE NOCASE
           OR genericName LIKE :pattern ESCAPE '\' COLLATE NOCASE
        ORDER BY
            CASE WHEN LOWER(brandName) = LOWER(:exactQuery) THEN 0
                 WHEN LOWER(brandName) LIKE LOWER(:prefixPattern) ESCAPE '\' THEN 1
                 ELSE 2 END,
            brandName ASC,
            strength ASC
        LIMIT :limit
        """,
    )
    suspend fun searchCatalogByBrand(
        exactQuery: String,
        prefixPattern: String,
        pattern: String,
        limit: Int = 80,
    ): List<MedicineEntity>

    @Query(
        """
        SELECT * FROM medicines
        WHERE genericName LIKE :pattern ESCAPE '\' COLLATE NOCASE
        ORDER BY
            CASE WHEN LOWER(genericName) = LOWER(:exactQuery) THEN 0
                 WHEN LOWER(genericName) LIKE LOWER(:prefixPattern) ESCAPE '\' THEN 1
                 ELSE 2 END,
            genericName ASC,
            brandName ASC
        LIMIT :limit
        """,
    )
    suspend fun searchCatalogByGeneric(
        exactQuery: String,
        prefixPattern: String,
        pattern: String,
        limit: Int = 100,
    ): List<MedicineEntity>

    @Query(
        """
        SELECT * FROM medicines
        WHERE LOWER(genericName) = LOWER(:genericName)
        ORDER BY
            CASE WHEN :preferredStrength != '' AND LOWER(REPLACE(strength, ' ', '')) = LOWER(REPLACE(:preferredStrength, ' ', '')) THEN 0 ELSE 1 END,
            brandName ASC
        LIMIT :limit
        """,
    )
    suspend fun findAlternativesByGeneric(
        genericName: String,
        preferredStrength: String = "",
        limit: Int = 150,
    ): List<MedicineEntity>

    @Query(
        """
        SELECT * FROM medicines
        WHERE LOWER(brandName) = LOWER(:brandName)
          AND LOWER(REPLACE(strength, ' ', '')) = LOWER(REPLACE(:strength, ' ', ''))
          AND (:dosageForm = '' OR LOWER(dosageForm) = LOWER(:dosageForm))
        ORDER BY lastUpdated DESC
        LIMIT 1
        """,
    )
    suspend fun findCatalogByExactVariant(
        brandName: String,
        strength: String,
        dosageForm: String,
    ): MedicineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogMedicine(entity: MedicineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogMedicines(entities: List<MedicineEntity>)

    @Query(
        """
        UPDATE medicines
        SET indication = :indication,
            adultDose = :adultDose,
            childDose = :childDose,
            counselingNote = :counselingNote,
            lastUpdated = :updatedAt
        WHERE LOWER(genericName) = LOWER(:genericName)
        """,
    )
    suspend fun updateClinicalGuideForGeneric(
        genericName: String,
        indication: String?,
        adultDose: String?,
        childDose: String?,
        counselingNote: String?,
        updatedAt: Long,
    )

    @Query("SELECT * FROM medicines WHERE LOWER(genericName) = LOWER(:genericName) AND indication IS NOT NULL AND indication != '' LIMIT 1")
    suspend fun getCachedGuideForGeneric(genericName: String): MedicineEntity?

    @Query("SELECT COUNT(DISTINCT genericName) FROM medicines WHERE TRIM(genericName) != ''")
    suspend fun getCatalogGenericCount(): Int

    @Query("SELECT COUNT(DISTINCT manufacturer) FROM medicines WHERE TRIM(manufacturer) != ''")
    suspend fun getCatalogCompanyCount(): Int

    @Query("SELECT COUNT(*) FROM medicines WHERE unitPriceBdt > 0")
    suspend fun getCatalogPricedCount(): Int

    @Query("SELECT COUNT(*) FROM medicines WHERE packInfo IS NOT NULL AND TRIM(packInfo) != ''")
    suspend fun getCatalogPackInfoCount(): Int

    @Query("SELECT COUNT(*) FROM medicines WHERE indication IS NOT NULL AND TRIM(indication) != ''")
    suspend fun getCatalogWithIndicationCount(): Int

    @Query("SELECT COUNT(*) FROM medicines WHERE adultDose IS NOT NULL AND TRIM(adultDose) != ''")
    suspend fun getCatalogWithDosageCount(): Int

    @Query(
        """
        SELECT COUNT(*) FROM medicines
        WHERE source LIKE '%MedEx%' OR source LIKE '%Live%' OR source LIKE '%Arogga%' OR source LIKE '%MedEasy%' OR source LIKE '%Manual%'
        """,
    )
    suspend fun getCatalogLiveCount(): Int

    @Query("SELECT COALESCE(MAX(lastUpdated), 0) FROM medicines")
    suspend fun getCatalogMaxLastUpdated(): Long

    @Query(
        """
        SELECT manufacturer AS name, COUNT(*) AS brandCount, COUNT(DISTINCT genericName) AS genericCount
        FROM medicines
        WHERE TRIM(manufacturer) != ''
        GROUP BY manufacturer
        ORDER BY brandCount DESC, manufacturer ASC
        """,
    )
    suspend fun getCatalogCompanyRows(): List<RoomCompanyRow>

    @Query(
        """
        SELECT DISTINCT dosageForm FROM medicines
        WHERE manufacturer = :manufacturer AND TRIM(dosageForm) != ''
        ORDER BY dosageForm ASC
        LIMIT 16
        """,
    )
    suspend fun getCatalogDosageFormsForCompany(manufacturer: String): List<String>

    @Query(
        """
        SELECT * FROM medicines
        WHERE manufacturer = :manufacturer
          AND (:dosageForm IS NULL OR :dosageForm = '' OR dosageForm = :dosageForm)
          AND (:filterPattern = '' OR brandName LIKE :filterPattern ESCAPE '\' COLLATE NOCASE OR genericName LIKE :filterPattern ESCAPE '\' COLLATE NOCASE OR strength LIKE :filterPattern ESCAPE '\' COLLATE NOCASE)
        ORDER BY
            CASE WHEN :sortByGeneric = 1 THEN genericName ELSE brandName END ASC,
            brandName ASC,
            strength ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun browseCatalogByCompany(
        manufacturer: String,
        dosageForm: String?,
        filterPattern: String,
        sortByGeneric: Int,
        limit: Int,
        offset: Int,
    ): List<MedicineEntity>

    @Query(
        """
        SELECT COUNT(*) FROM medicines
        WHERE manufacturer = :manufacturer
          AND (:dosageForm IS NULL OR :dosageForm = '' OR dosageForm = :dosageForm)
          AND (:filterPattern = '' OR brandName LIKE :filterPattern ESCAPE '\' COLLATE NOCASE OR genericName LIKE :filterPattern ESCAPE '\' COLLATE NOCASE OR strength LIKE :filterPattern ESCAPE '\' COLLATE NOCASE)
        """,
    )
    suspend fun countCatalogByCompany(
        manufacturer: String,
        dosageForm: String?,
        filterPattern: String,
    ): Int

    // ---------- Cached / Bookmarked Details (`cached_medicines`) ----------

    @Query("SELECT * FROM cached_medicines ORDER BY lastAccessedAt DESC LIMIT 30")
    fun observeRecentMedicines(): Flow<List<CachedMedicineEntity>>

    @Query("SELECT * FROM cached_medicines ORDER BY brandName ASC")
    fun observeAllMedicines(): Flow<List<CachedMedicineEntity>>

    @Query("SELECT * FROM cached_medicines WHERE isBookmarked = 1 ORDER BY lastAccessedAt DESC")
    fun observeBookmarkedMedicines(): Flow<List<CachedMedicineEntity>>

    @Query("SELECT COUNT(*) FROM cached_medicines")
    fun observeCachedMedicineCount(): Flow<Int>

    @Query("SELECT * FROM cached_medicines ORDER BY lastAccessedAt DESC")
    suspend fun getAllMedicines(): List<CachedMedicineEntity>

    @Query("SELECT * FROM cached_medicines WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getMedicineByKey(cacheKey: String): CachedMedicineEntity?

    @Query(
        """
        SELECT * FROM cached_medicines
        WHERE LOWER(brandName) LIKE :pattern ESCAPE '\'
           OR LOWER(genericName) LIKE :pattern ESCAPE '\'
           OR LOWER(therapeuticClass) LIKE :pattern ESCAPE '\'
        ORDER BY lastAccessedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun searchLocalMedicines(pattern: String, limit: Int = 50): List<CachedMedicineEntity>

    @Query(
        """
        SELECT * FROM cached_medicines
        WHERE LOWER(brandName) = LOWER(:brandName)
          AND LOWER(strength) = LOWER(:strength)
          AND LOWER(dosageForm) = LOWER(:dosageForm)
        LIMIT 1
        """,
    )
    suspend fun findMedicineByExactVariant(
        brandName: String,
        strength: String,
        dosageForm: String,
    ): CachedMedicineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedicine(entity: CachedMedicineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedicines(entities: List<CachedMedicineEntity>)

    @Query("UPDATE cached_medicines SET isBookmarked = :bookmarked WHERE cacheKey = :cacheKey")
    suspend fun setBookmark(cacheKey: String, bookmarked: Boolean)

    @Query("UPDATE cached_medicines SET lastAccessedAt = :timestamp WHERE cacheKey = :cacheKey")
    suspend fun touchLastAccessed(cacheKey: String, timestamp: Long)

    @Query("DELETE FROM cached_medicines WHERE cacheKey = :cacheKey")
    suspend fun deleteMedicine(cacheKey: String)

    @Query("DELETE FROM cached_medicines")
    suspend fun clearAllMedicines()

    @Query("SELECT * FROM cached_variant_queries WHERE normalizedQuery = :query LIMIT 1")
    suspend fun getVariantQuery(query: String): CachedVariantQueryEntity?

    @Query("SELECT * FROM cached_variant_queries ORDER BY updatedAt DESC")
    suspend fun getAllVariantQueries(): List<CachedVariantQueryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariantQuery(entity: CachedVariantQueryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVariantQueries(entities: List<CachedVariantQueryEntity>)

    @Query("DELETE FROM cached_variant_queries")
    suspend fun clearAllVariantQueries()
}
