package com.example.data.local

import android.content.Context

/**
 * Legacy helper replaced by OfflineCatalogDatabase (51,145+ pre-built SQLite catalog).
 * Kept for shared label constants so existing references compile cleanly.
 */
object BundledDimsSeeder {
    const val OFFLINE_SOURCE_LABEL = OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL

    @Suppress("UNUSED_PARAMETER")
    suspend fun seedIfNeeded(
        context: Context,
        dao: MedicineDao,
        forceReseed: Boolean = false,
    ): Int = 0
}
