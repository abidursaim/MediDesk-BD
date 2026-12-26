package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Scalable self-building Bangladeshi medicine catalog table.
 * Starts empty (0 bundled records) and is populated on explicit user action
 * via [com.example.data.remote.OnDeviceCatalogBuilder] and live multi-source
 * lookups ([com.example.data.remote.MultiSourceMedicineFetcher]).
 */
@Entity(
    tableName = "medicines",
    indices = [
        Index(value = ["brandName"]),
        Index(value = ["genericName"]),
        Index(value = ["manufacturer"]),
        Index(value = ["lastUpdated"]),
    ],
)
data class MedicineEntity(
    @PrimaryKey val id: String,
    val brandName: String,
    val strength: String,
    val dosageForm: String,
    val genericName: String,
    val manufacturer: String,
    val unitPriceBdt: Double = 0.0,
    val stripPriceBdt: Double? = null,
    val packInfo: String? = null,
    val indication: String? = null,
    val adultDose: String? = null,
    val childDose: String? = null,
    val counselingNote: String? = null,
    val sourceUrl: String? = null,
    val lastUpdated: Long = System.currentTimeMillis(),
    val source: String = "Auto-Sync DB",
)

@Entity(
    tableName = "cached_medicines",
    indices = [
        Index(value = ["brandName"]),
        Index(value = ["genericName"]),
        Index(value = ["isBookmarked"]),
        Index(value = ["lastAccessedAt"]),
    ],
)
data class CachedMedicineEntity(
    @PrimaryKey val cacheKey: String,
    val brandName: String,
    val genericName: String,
    val strength: String,
    val dosageForm: String,
    val therapeuticClass: String,
    val detailJson: String,
    val isBookmarked: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sourceModel: String = "",
    val webGrounded: Boolean = false,
    val unitPriceBdt: Double = 0.0,
    val stripPriceBdt: Double? = null,
    val packSize: String? = null,
    val lastUpdated: Long = System.currentTimeMillis(),
    val priceSource: String = "Local Cache",
    val customNote: String? = null,
)

@Entity(tableName = "cached_variant_queries")
data class CachedVariantQueryEntity(
    @PrimaryKey val normalizedQuery: String,
    val displayQuery: String,
    val payloadJson: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val sourceModel: String = "",
    val webGrounded: Boolean = false,
)

data class RoomCompanyRow(
    val name: String,
    val brandCount: Int,
    val genericCount: Int,
)

