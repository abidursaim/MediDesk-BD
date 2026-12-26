package com.example.ui.util

import com.example.data.model.AppLanguage
import com.example.ui.i18n.DbVerificationStrings
import java.util.concurrent.TimeUnit

object PriceFreshnessFormatter {

    const val OUTDATED_AFTER_DAYS = 14L

    fun formatBadge(
        lastUpdatedMillis: Long,
        priceSource: String,
        isOfflineFallback: Boolean,
        dbVerify: DbVerificationStrings,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isOfflineFallback) {
            return dbVerify.offlineCachedPrice
        }
        if (lastUpdatedMillis <= 0L) {
            return dbVerify.outdatedTapToRefresh
        }
        val ageMs = (nowMillis - lastUpdatedMillis).coerceAtLeast(0L)
        val ageDays = TimeUnit.MILLISECONDS.toDays(ageMs)
        val ageMinutes = TimeUnit.MILLISECONDS.toMinutes(ageMs)
        val localizedSource = when {
            priceSource.equals("Manual Verified", ignoreCase = true) -> "Manual Verified"
            priceSource.contains("MedEx", ignoreCase = true) ||
                priceSource.contains("Arogga", ignoreCase = true) ||
                priceSource.contains("MedEasy", ignoreCase = true) -> "Verified via $priceSource"
            priceSource.equals("Live Web", ignoreCase = true) ||
                priceSource.contains("Live", ignoreCase = true) -> dbVerify.priceSourceLiveWeb
            priceSource.equals("Auto-Sync DB", ignoreCase = true) ||
                priceSource.equals("Remote Sync", ignoreCase = true) -> dbVerify.priceSourceRemoteSync
            else -> dbVerify.priceSourceLocalCache
        }
        val isMultiSourceFresh = ageMinutes < 10 && (
            priceSource.equals("Live Web", ignoreCase = true) ||
                priceSource.contains("MedEx", ignoreCase = true) ||
                priceSource.contains("Arogga", ignoreCase = true) ||
                priceSource.contains("MedEasy", ignoreCase = true)
            )
        return when {
            isMultiSourceFresh && (priceSource.contains("MedEx", true) || priceSource.contains("Arogga", true) || priceSource.contains("MedEasy", true)) ->
                "$localizedSource • Updated Just Now"
            isMultiSourceFresh ->
                "Live Market Price • Updated Just Now"
            ageDays >= OUTDATED_AFTER_DAYS ->
                dbVerify.outdatedTapToRefresh
            ageDays == 0L ->
                "${dbVerify.verifiedToday} • $localizedSource"
            else ->
                "${dbVerify.verifiedDaysAgo(ageDays)} • $localizedSource"
        }
    }

    fun formatUnitPriceWithFreshness(
        unitPriceBdt: Double,
        lastUpdatedMillis: Long,
        priceSource: String,
        isOfflineFallback: Boolean,
        dbVerify: DbVerificationStrings,
        language: AppLanguage = AppLanguage.EN,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val status = formatBadge(
            lastUpdatedMillis = lastUpdatedMillis,
            priceSource = priceSource,
            isOfflineFallback = isOfflineFallback,
            dbVerify = dbVerify,
            nowMillis = nowMillis,
        )
        if (unitPriceBdt <= 0.0) return status
        val priceLabel = if (language == AppLanguage.BN) {
            "${MedicinePriceFormatter.formatTaka(unitPriceBdt)} / পিস"
        } else {
            "${MedicinePriceFormatter.formatTaka(unitPriceBdt)} / pc"
        }
        return "$priceLabel • $status"
    }

    fun isOutdated(
        lastUpdatedMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (lastUpdatedMillis <= 0L) return true
        val ageMs = (nowMillis - lastUpdatedMillis).coerceAtLeast(0L)
        return TimeUnit.MILLISECONDS.toDays(ageMs) >= OUTDATED_AFTER_DAYS
    }
}
