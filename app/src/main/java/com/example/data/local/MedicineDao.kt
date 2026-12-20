package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicineDao {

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
