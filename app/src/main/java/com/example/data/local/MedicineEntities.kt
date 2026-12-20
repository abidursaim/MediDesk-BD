package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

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
