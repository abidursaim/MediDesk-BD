package com.example.ui.util

import com.example.data.model.AppLanguage
import com.example.ui.i18n.MedicineBnLocalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Structured pricing breakdown for Bangladeshi medicines, supporting:
 *  - Unit price (e.g. ৳16.00/pc)
 *  - Per sheet / pata (strip) price for tablets & capsules (10 pcs standard, or exact small pack count 2..15)
 *  - Pack summary (e.g. 30's pack: ৳480)
 *
 * Defensively guards against known dataset quirks where DGDA rows store a pack total
 * in the `price` column without a `/pc` suffix (e.g. `৳300` with `100's pack`).
 */
data class MedicinePriceBreakdown(
    val primaryDisplay: String,
    val unitPriceBdt: Double?,
    val sheetPriceBdt: Double?,
    val sheetUnitCount: Int?,
    val packTotalBdt: Double?,
    val packUnitCount: Int?,
    val isEstimatedPackPrice: Boolean = false,
    val isUnitPriceUncertain: Boolean = false,
) {
    val hasAnyPrice: Boolean
        get() = primaryDisplay.isNotBlank()

    fun formatCompactSheetLabel(language: AppLanguage): String? {
        val sheet = sheetPriceBdt ?: return null
        val count = sheetUnitCount ?: return null
        val amt = MedicinePriceFormatter.formatTaka(sheet)
        return if (language == AppLanguage.BN) {
            when {
                count == 10 -> "$amt/পাতা"
                count in 2..15 && packUnitCount == count -> "$amt/${count}টির প্যাক"
                else -> "$amt/${count}টি"
            }
        } else {
            when {
                count == 10 -> "$amt/sheet"
                count in 2..15 && packUnitCount == count -> "$amt/${count}'s pack"
                else -> "$amt/$count pcs"
            }
        }
    }

    fun formatDetailedSheetLabel(language: AppLanguage): String? {
        val sheet = sheetPriceBdt ?: return null
        val count = sheetUnitCount ?: return null
        val amt = MedicinePriceFormatter.formatTaka(sheet)
        return if (language == AppLanguage.BN) {
            when {
                count == 10 -> "$amt / পাতা (১০টি)"
                count in 2..15 && packUnitCount == count -> "$amt / প্যাক (${count}টি)"
                else -> "$amt / ${count}টি"
            }
        } else {
            when {
                count == 10 -> "$amt / sheet (10 pcs)"
                count in 2..15 && packUnitCount == count -> "$amt / pack ($count pcs)"
                else -> "$amt / $count pcs"
            }
        }
    }

    fun formatPackSummary(language: AppLanguage): String? {
        val total = packTotalBdt ?: return null
        val count = packUnitCount
        val amt = MedicinePriceFormatter.formatTaka(total)
        return if (language == AppLanguage.BN) {
            if (count != null && count > 0) "${count}টির প্যাক: $amt" else "প্যাক: $amt"
        } else {
            if (count != null && count > 0) "${count}'s pack: $amt" else "Pack: $amt"
        }
    }
}

object MedicinePriceFormatter {

    private const val STANDARD_SHEET_COUNT = 10
    private const val MAX_TRUSTED_UNIT_PRICE = 5_000.0
    private const val MAX_TRUSTED_PACK_PRICE = 100_000.0
    private const val PACK_TOTAL_HEURISTIC_THRESHOLD = 25.0

    private val numberRegex = Regex("""(\d+(?:,\d{3})*(?:\.\d+)?)""")
    private val packWithPriceRegex = Regex(
        """(\d+)\s*'?\s*s?\s*pack\s*:\s*৳?\s*(\d+(?:,\d{3})*(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val multiPackWithPriceRegex = Regex(
        """(\d+)\s*[x×]\s*(\d+)\s*(?:'s\s*pack)?\s*:\s*৳?\s*(\d+(?:,\d{3})*(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val packCountOnlyRegex = Regex(
        """(\d+)\s*'?\s*s?\s*pack""",
        RegexOption.IGNORE_CASE,
    )
    private val multiPackCountOnlyRegex = Regex(
        """(\d+)\s*[x×]\s*(\d+)""",
        RegexOption.IGNORE_CASE,
    )
    private val unitPriceInfoRegex = Regex(
        """unit\s*price\s*:\s*৳?\s*(\d+(?:,\d{3})*(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val explicitUnitSuffixRegex = Regex(
        """/\s*(pc|pcs|piece|tab|tablet|cap|capsule|unit)s?\b""",
        RegexOption.IGNORE_CASE,
    )

    private val nonSolidFormTokens = listOf(
        "syrup", "suspension", "solution", "drops", "drop", "injection", "infusion",
        "cream", "ointment", "gel", "inhaler", "sachet", "spray", "lotion", "shampoo",
        "suppository", "pessary", "powder for suspension", "emulsion", "elixir",
        "mouthwash", "gargle", "eye", "ear", "nasal", "iv ", "im ", "vial", "ampoule",
        "bottle", "nebulizer", "respule", "rotacap",
    )

    private val solidFormTokens = listOf(
        "tablet", "capsule", "caplet", "lozenge", "pill", "troche", "bolus",
    )

    fun isSolidStripEligible(dosageForm: String?): Boolean {
        val f = dosageForm?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (f.isEmpty()) return false
        if (nonSolidFormTokens.any { f.contains(it) }) return false
        return solidFormTokens.any { f.contains(it) }
    }

    fun parse(
        rawPrice: String?,
        rawPackInfo: String?,
        dosageForm: String?,
        language: AppLanguage = AppLanguage.EN,
    ): MedicinePriceBreakdown? {
        val priceStr = rawPrice?.trim().orEmpty()
            .takeUnless { it.equals("Price unavailable", ignoreCase = true) }
            .orEmpty()
        val packStr = rawPackInfo?.trim().orEmpty()

        val localizedPrimary = if (priceStr.isNotEmpty()) {
            MedicineBnLocalizer.localizePrice(priceStr, language)
        } else {
            ""
        }

        // Parse pack_info if present (supports both "30's pack: ৳ 480.00" and MedEx "3 x 10: ৳ 576.00")
        val packPriceMatch = packWithPriceRegex.find(packStr)
        val multiPackPriceMatch = if (packPriceMatch == null) multiPackWithPriceRegex.find(packStr) else null
        val packCountOnlyMatch = packCountOnlyRegex.find(packStr)
        val multiPackCountMatch = if (packCountOnlyMatch == null) multiPackCountOnlyRegex.find(packStr) else null
        val unitInfoMatch = unitPriceInfoRegex.find(packStr)

        val packCountFromInfo = packPriceMatch?.groupValues?.get(1)?.toIntOrNull()
            ?: multiPackPriceMatch?.let { m ->
                val a = m.groupValues[1].toIntOrNull()
                val b = m.groupValues[2].toIntOrNull()
                if (a != null && b != null) a * b else null
            }
            ?: packCountOnlyMatch?.groupValues?.get(1)?.toIntOrNull()
            ?: multiPackCountMatch?.let { m ->
                val a = m.groupValues[1].toIntOrNull()
                val b = m.groupValues[2].toIntOrNull()
                if (a != null && b != null) a * b else null
            }
        val packTotalFromInfo = (packPriceMatch?.groupValues?.get(2)
            ?: multiPackPriceMatch?.groupValues?.get(3))
            ?.let(::parseDoubleClean)
            ?.takeIf { it > 0.0 && it <= MAX_TRUSTED_PACK_PRICE }
        val unitPriceFromInfo = unitInfoMatch?.groupValues?.get(1)
            ?.let(::parseDoubleClean)
            ?.takeIf { it > 0.0 && it <= MAX_TRUSTED_UNIT_PRICE }

        val rawPriceNumber = parseFirstAmount(priceStr)
        val hasExplicitUnitSuffix = explicitUnitSuffixRegex.containsMatchIn(priceStr)
        val solidEligible = isSolidStripEligible(dosageForm)

        // Guard against corrupt giant numbers like `৳102574.00`
        if (rawPriceNumber != null && rawPriceNumber > MAX_TRUSTED_PACK_PRICE) {
            return null
        }

        if (!solidEligible) {
            if (localizedPrimary.isBlank() && packTotalFromInfo == null) return null
            val fallbackDisplay = localizedPrimary.ifBlank {
                packTotalFromInfo?.let { formatTaka(it) }.orEmpty()
            }
            return MedicinePriceBreakdown(
                primaryDisplay = fallbackDisplay,
                unitPriceBdt = null,
                sheetPriceBdt = null,
                sheetUnitCount = null,
                packTotalBdt = packTotalFromInfo,
                packUnitCount = packCountFromInfo,
            )
        }

        // Determine trustworthy unit price vs likely pack total for tablets/capsules
        var unitPrice: Double? = null
        var packTotal: Double? = packTotalFromInfo
        val packCount: Int? = packCountFromInfo?.takeIf { it in 1..2000 }
        var isPackTotalInPriceField = false

        when {
            hasExplicitUnitSuffix && rawPriceNumber != null && rawPriceNumber in 0.01..MAX_TRUSTED_UNIT_PRICE -> {
                unitPrice = rawPriceNumber
                if (packTotal == null && packCount != null && packCount >= 2) {
                    packTotal = rawPriceNumber * packCount
                }
            }
            unitPriceFromInfo != null -> {
                unitPrice = unitPriceFromInfo
            }
            packTotalFromInfo != null && packCount != null && packCount >= 1 -> {
                val derivedUnit = packTotalFromInfo / packCount
                if (derivedUnit in 0.01..MAX_TRUSTED_UNIT_PRICE) {
                    unitPrice = derivedUnit
                }
            }
            rawPriceNumber != null && rawPriceNumber > 0.0 -> {
                // DGDA quirk: no `/pc` suffix; large price with >= 20 pack count is almost certainly pack total
                if (packCount != null && packCount >= 20 && rawPriceNumber >= PACK_TOTAL_HEURISTIC_THRESHOLD) {
                    isPackTotalInPriceField = true
                    packTotal = rawPriceNumber
                } else if (rawPriceNumber <= MAX_TRUSTED_UNIT_PRICE) {
                    unitPrice = rawPriceNumber
                    if (packTotal == null && packCount != null && packCount >= 2) {
                        packTotal = rawPriceNumber * packCount
                    }
                }
            }
        }

        // Compute sheet/pata price for solid dosage forms when unit price is trustworthy
        val sheetCount: Int?
        val sheetPrice: Double?
        if (unitPrice != null) {
            when {
                // Small blister/strip packs (e.g. 4's, 6's, 7's, 10's, 12's, 14's, 15's)
                packCount != null && packCount in 2..15 -> {
                    sheetCount = packCount
                    sheetPrice = packTotal ?: (unitPrice * packCount)
                }
                else -> {
                    sheetCount = STANDARD_SHEET_COUNT
                    sheetPrice = unitPrice * STANDARD_SHEET_COUNT
                }
            }
        } else {
            sheetCount = null
            sheetPrice = null
        }

        val resolvedPrimary = when {
            isPackTotalInPriceField && packCount != null -> {
                val amt = formatTaka(rawPriceNumber ?: 0.0)
                if (language == AppLanguage.BN) "$amt (${packCount}টির প্যাক)" else "$amt (${packCount}'s pack)"
            }
            localizedPrimary.isNotBlank() && !hasExplicitUnitSuffix && unitPrice != null -> {
                val amt = formatTaka(unitPrice)
                if (language == AppLanguage.BN) "$amt/পিস" else "$amt/pc"
            }
            localizedPrimary.isNotBlank() -> localizedPrimary
            unitPrice != null -> {
                val amt = formatTaka(unitPrice)
                if (language == AppLanguage.BN) "$amt/পিস" else "$amt/pc"
            }
            packTotal != null -> formatTaka(packTotal)
            else -> ""
        }

        if (resolvedPrimary.isBlank()) return null

        return MedicinePriceBreakdown(
            primaryDisplay = resolvedPrimary,
            unitPriceBdt = unitPrice,
            sheetPriceBdt = sheetPrice,
            sheetUnitCount = sheetCount,
            packTotalBdt = packTotal,
            packUnitCount = packCount,
            isEstimatedPackPrice = isPackTotalInPriceField,
            isUnitPriceUncertain = isPackTotalInPriceField,
        )
    }

    fun formatTaka(amount: Double): String {
        val rounded = kotlin.math.round(amount * 100.0) / 100.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.005) {
            "৳${rounded.toLong()}"
        } else {
            String.format(Locale.US, "৳%.2f", rounded)
        }
    }

    private fun parseFirstAmount(text: String): Double? {
        if (text.isBlank()) return null
        val match = numberRegex.find(text) ?: return null
        return parseDoubleClean(match.groupValues[1])
    }

    private fun parseDoubleClean(raw: String): Double? =
        raw.replace(",", "").toDoubleOrNull()
}
