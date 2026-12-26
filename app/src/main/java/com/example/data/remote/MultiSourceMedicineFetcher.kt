package com.example.data.remote

import com.example.data.model.AlternativeBrand
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.VariantSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class VerifiedMedicineResult(
    val brandName: String,
    val dosageForm: String,
    val strength: String,
    val genericName: String,
    val manufacturer: String,
    val unitPriceBdt: Double,
    val stripPriceBdt: Double?,
    val packInfo: String?,
    val indication: String?,
    val adultDose: String?,
    val childDose: String?,
    val sourceUrl: String?,
    val verifiedSource: String,
    val alternatives: List<AlternativeBrand> = emptyList(),
    val lastUpdated: Long = System.currentTimeMillis(),
) {
    val freshnessLabel: String
        get() = if (unitPriceBdt > 0.0) {
            String.format(Locale.US, "Verified via %s • ৳%.2f/pc", verifiedSource, unitPriceBdt)
        } else {
            "Verified via $verifiedSource"
        }

    fun toVariantSuggestion(): VariantSuggestion = VariantSuggestion(
        brandName = brandName,
        genericName = genericName,
        strength = strength,
        dosageForm = dosageForm,
        manufacturer = manufacturer,
        approxMrpBdt = if (unitPriceBdt > 0.0) String.format(Locale.US, "৳%.2f/pc", unitPriceBdt) else null,
        packInfo = packInfo,
    )

    fun toMedicineDetailPayload(
        existing: MedicineDetailPayload? = null,
    ): MedicineDetailPayload {
        val sortedAlts = MultiSourceMedicineFetcher.sortAlternativesByLowestPrice(alternatives)
        return MedicineDetailPayload(
            searchedBrand = brandName.ifBlank { existing?.searchedBrand.orEmpty() },
            genericName = genericName.ifBlank { existing?.genericName.orEmpty() },
            strength = strength.ifBlank { existing?.strength.orEmpty() },
            dosageForm = dosageForm.ifBlank { existing?.dosageForm.orEmpty() },
            therapeuticClass = existing?.therapeuticClass.orEmpty(),
            alternatives = sortedAlts.ifEmpty { existing?.alternatives.orEmpty() },
            uses = indication?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() } ?: existing?.uses.orEmpty(),
            adultDose = if (!adultDose.isNullOrBlank()) {
                DosageSection(isAvailable = true, summary = adultDose)
            } else {
                existing?.adultDose ?: DosageSection()
            },
            childDose = if (!childDose.isNullOrBlank()) {
                DosageSection(isAvailable = true, summary = childDose)
            } else {
                existing?.childDose ?: DosageSection(
                    isAvailable = false,
                    summary = "Consult a physician for pediatric dosing.",
                )
            },
            dataNote = freshnessLabel,
            approxMrpBdt = if (unitPriceBdt > 0.0) {
                String.format(Locale.US, "৳%.2f/pc", unitPriceBdt)
            } else {
                existing?.approxMrpBdt
            },
            packInfo = packInfo ?: existing?.packInfo,
            manufacturer = manufacturer.ifBlank { existing?.manufacturer.orEmpty() }.takeIf { it.isNotBlank() },
            dar = existing?.dar,
            precautions = existing?.precautions,
            modeOfAction = existing?.modeOfAction,
            interaction = existing?.interaction,
            contraindications = existing?.contraindications,
            sideEffects = existing?.sideEffects,
            pregnancyCategory = existing?.pregnancyCategory,
            overdoseEffects = existing?.overdoseEffects,
            storageConditions = existing?.storageConditions,
            lastOnlineUpdatedAt = lastUpdated,
            liveSourceUrl = sourceUrl ?: existing?.liveSourceUrl,
        )
    }
}

/**
 * Free, direct, user-triggered multi-source Bangladeshi medicine lookup engine
 * using OkHttp + Jsoup (10s timeout, standard browser User-Agent, Dispatchers.IO).
 *
 * Primary: MedEx (https://medex.com.bd)
 * Secondary cross-checks: Arogga (https://www.arogga.com) & MedEasy (https://medeasy.health)
 */
class MultiSourceMedicineFetcher(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {

    suspend fun searchMedicinesOnline(rawQuery: String): LiveFetchResult<List<VerifiedMedicineResult>> =
        withContext(Dispatchers.IO) {
            val cleaned = rawQuery.trim()
            if (cleaned.length < 2) return@withContext LiveFetchResult.Success(emptyList())

            val candidateQueries = expandPhoneticAliases(cleaned)
            val primaryHits = ArrayList<VerifiedMedicineResult>()
            var reachedAnySource = false

            // 1. Primary Source: MedEx
            for (query in candidateQueries) {
                val doc = fetchDocument("$MEDEX_BASE/search?search=${encodeQuery(query)}") ?: continue
                reachedAnySource = true
                val hits = parseMedExSearchDocument(doc)
                if (hits.isNotEmpty()) {
                    primaryHits.addAll(hits)
                    break
                }
            }

            // 2. Secondary Source Cross-Check: Arogga & MedEasy
            val secondaryHits = ArrayList<VerifiedMedicineResult>()
            val aroggaDoc = fetchDocument("$AROGGAS_BASE_URL/search?q=${encodeQuery(candidateQueries.first())}")
            if (aroggaDoc != null) {
                reachedAnySource = true
                secondaryHits.addAll(parsePharmacySearchDocument(aroggaDoc, "Arogga", AROGGAS_BASE_URL))
            }
            if (primaryHits.isEmpty()) {
                val medEasyDoc = fetchDocument("$MEDEASY_BASE/search?query=${encodeQuery(candidateQueries.first())}")
                if (medEasyDoc != null) {
                    reachedAnySource = true
                    secondaryHits.addAll(parsePharmacySearchDocument(medEasyDoc, "MedEasy", MEDEASY_BASE))
                }
            }

            val merged = mergeAndCrossVerify(primaryHits, secondaryHits)
            if (merged.isEmpty() && !reachedAnySource) {
                return@withContext LiveFetchResult.Failure("Unable to reach MedEx or Bangladeshi pharmacy sources.")
            }
            LiveFetchResult.Success(merged)
        }

    suspend fun fetchVerifiedMedicineDetail(
        variant: VariantSuggestion,
    ): LiveFetchResult<VerifiedMedicineResult> = withContext(Dispatchers.IO) {
        val brandQueries = expandPhoneticAliases(variant.brandName)
        val searchQueries = buildList {
            for (b in brandQueries) {
                val withStrAndForm = listOf(b, variant.strength, variant.dosageForm)
                    .filter { it.isNotBlank() }.joinToString(" ").trim()
                if (withStrAndForm.length >= 2) add(withStrAndForm)
                val withStr = listOf(b, variant.strength)
                    .filter { it.isNotBlank() }.joinToString(" ").trim()
                if (withStr.length >= 2) add(withStr)
                if (b.length >= 2) add(b)
            }
        }.distinct()

        var matchedUrl: String? = null
        var resolvedBrandAliasUsed = false
        for (q in searchQueries) {
            val doc = fetchDocument("$MEDEX_BASE/search?search=${encodeQuery(q)}") ?: continue
            val candidates = parseMedExSearchDocument(doc)
            val exact = candidates.firstOrNull { hit ->
                LiveMedicineCatalogClient.isSameMedicineMatch(
                    requested = variant,
                    candidateBrand = hit.brandName,
                    candidateStrength = hit.strength,
                    candidateForm = hit.dosageForm,
                )
            }
            if (exact != null && !exact.sourceUrl.isNullOrBlank()) {
                matchedUrl = exact.sourceUrl
                break
            }
            val aliasHit = candidates.firstOrNull { hit ->
                isPhoneticEquivalentBrand(variant.brandName, hit.brandName) &&
                    strengthMatchesIfPresent(variant.strength, hit.strength) &&
                    formMatchesIfPresent(variant.dosageForm, hit.dosageForm)
            }
            if (aliasHit != null && !aliasHit.sourceUrl.isNullOrBlank()) {
                matchedUrl = aliasHit.sourceUrl
                resolvedBrandAliasUsed = true
                break
            }
        }

        val detailDoc = matchedUrl?.let { fetchDocument(it) }
        val primaryResult = if (matchedUrl != null && detailDoc != null) {
            parseMedExBrandDetailDocument(detailDoc, matchedUrl)
        } else {
            null
        }

        if (primaryResult != null) {
            val allowedMatch = LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = variant,
                candidateBrand = primaryResult.brandName,
                candidateStrength = primaryResult.strength,
                candidateForm = primaryResult.dosageForm,
            ) || (resolvedBrandAliasUsed &&
                isPhoneticEquivalentBrand(variant.brandName, primaryResult.brandName) &&
                strengthMatchesIfPresent(variant.strength, primaryResult.strength))
            if (!allowedMatch) {
                return@withContext LiveFetchResult.Failure(
                    "Online listing did not match ${variant.brandName} ${variant.strength}.",
                )
            }

            // Secondary price cross-check from Arogga (best effort)
            val aroggaPrice = crossCheckAroggaUnitPrice(primaryResult.brandName, primaryResult.strength)
            val verifiedSource = if (aroggaPrice != null && aroggaPrice > 0.0) {
                "MedEx + Arogga"
            } else {
                "MedEx"
            }
            val finalUnit = if (primaryResult.unitPriceBdt > 0.0) {
                primaryResult.unitPriceBdt
            } else {
                aroggaPrice ?: 0.0
            }
            val finalStrip = primaryResult.stripPriceBdt
                ?: OnDeviceCatalogBuilder.computeDefaultStripPrice(finalUnit, primaryResult.dosageForm)

            // Same-generic alternatives extracted from the already-fetched detail page link
            val genericLink = detailDoc?.selectFirst("div[title='Generic Name'] a[href*='/generics/']")
                ?.attr("abs:href")
            val altBrands = if (!genericLink.isNullOrBlank()) {
                val altDoc = fetchDocument("${genericLink.trimEnd('/')}/brand-names")
                if (altDoc != null) parseMedExAlternateBrandsDocument(altDoc, primaryResult.strength) else emptyList()
            } else {
                emptyList()
            }

            return@withContext LiveFetchResult.Success(
                primaryResult.copy(
                    unitPriceBdt = finalUnit,
                    stripPriceBdt = finalStrip,
                    verifiedSource = verifiedSource,
                    alternatives = sortAlternativesByLowestPrice(altBrands),
                    lastUpdated = System.currentTimeMillis(),
                ),
            )
        }

        // Fallback to secondary pharmacy search if MedEx is unavailable
        val fallbackQuery = listOf(brandQueries.first(), variant.strength).filter { it.isNotBlank() }.joinToString(" ")
        val aroggaDoc = fetchDocument("$AROGGAS_BASE_URL/search?q=${encodeQuery(fallbackQuery)}")
        if (aroggaDoc != null) {
            val hits = parsePharmacySearchDocument(aroggaDoc, "Arogga", AROGGAS_BASE_URL)
            val match = hits.firstOrNull {
                LiveMedicineCatalogClient.isSameMedicineMatch(variant, it.brandName, it.strength, it.dosageForm) ||
                    (isPhoneticEquivalentBrand(variant.brandName, it.brandName) &&
                        strengthMatchesIfPresent(variant.strength, it.strength))
            }
            if (match != null) return@withContext LiveFetchResult.Success(match)
        }

        val medEasyDoc = fetchDocument("$MEDEASY_BASE/search?query=${encodeQuery(fallbackQuery)}")
        if (medEasyDoc != null) {
            val hits = parsePharmacySearchDocument(medEasyDoc, "MedEasy", MEDEASY_BASE)
            val match = hits.firstOrNull {
                LiveMedicineCatalogClient.isSameMedicineMatch(variant, it.brandName, it.strength, it.dosageForm) ||
                    (isPhoneticEquivalentBrand(variant.brandName, it.brandName) &&
                        strengthMatchesIfPresent(variant.strength, it.strength))
            }
            if (match != null) return@withContext LiveFetchResult.Success(match)
        }

        LiveFetchResult.Failure("No verified online match found for ${variant.brandName} ${variant.strength}.")
    }

    suspend fun fetchEquivalentBrandsOnline(
        genericName: String,
        strength: String,
    ): LiveFetchResult<List<VerifiedMedicineResult>> = withContext(Dispatchers.IO) {
        val cleanGeneric = genericName.trim()
        if (cleanGeneric.length < 2) {
            return@withContext LiveFetchResult.Success(emptyList())
        }

        val searchDoc = fetchDocument("$MEDEX_BASE/search?search=${encodeQuery(cleanGeneric)}")
            ?: return@withContext LiveFetchResult.Failure("Unable to reach MedEx for alternatives.")

        val genericHref = searchDoc.select("a[href*='/generics/']")
            .firstOrNull { a ->
                val text = a.text().trim()
                val href = a.attr("abs:href")
                !href.contains("/brand-names") &&
                    (text.equals(cleanGeneric, ignoreCase = true) ||
                        text.contains(cleanGeneric, ignoreCase = true))
            }?.attr("abs:href")
            ?: return@withContext LiveFetchResult.Failure("No MedEx generic page found for $cleanGeneric.")

        val altDoc = fetchDocument("${genericHref.trimEnd('/')}/brand-names")
            ?: return@withContext LiveFetchResult.Failure("Unable to load alternative brands from MedEx.")

        val rows = parseMedExAlternateBrandEntities(altDoc, cleanGeneric, strength)
        val sorted = rows.sortedWith(
            compareBy<VerifiedMedicineResult>(
                { if (it.unitPriceBdt > 0.0) 0 else 1 },
                { if (it.unitPriceBdt > 0.0) it.unitPriceBdt else Double.MAX_VALUE },
                { it.brandName.lowercase(Locale.ROOT) },
            ),
        )
        LiveFetchResult.Success(sorted)
    }

    private fun crossCheckAroggaUnitPrice(brandName: String, strength: String): Double? {
        val query = listOf(brandName, strength).filter { it.isNotBlank() }.joinToString(" ")
        val doc = fetchDocument("$AROGGAS_BASE_URL/search?q=${encodeQuery(query)}") ?: return null
        val hits = parsePharmacySearchDocument(doc, "Arogga", AROGGAS_BASE_URL)
        return hits.firstOrNull {
            LiveMedicineCatalogClient.normalizeBrandToken(it.brandName) ==
                LiveMedicineCatalogClient.normalizeBrandToken(brandName) &&
                strengthMatchesIfPresent(strength, it.strength) &&
                it.unitPriceBdt > 0.0
        }?.unitPriceBdt
    }

    private fun fetchDocument(url: String): Document? = runCatching {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.length < 100) return null
            Jsoup.parse(body, url)
        }
    }.getOrNull()

    companion object {
        private const val MEDEX_BASE = "https://medex.com.bd"
        private const val AROGGAS_BASE_URL = "https://www.arogga.com"
        private const val MEDEASY_BASE = "https://medeasy.health"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val PHONETIC_ALIAS_MAP: Map<String, List<String>> = mapOf(
            "ziflo" to listOf("Xyflo"),
            "xyflo" to listOf("Ziflo"),
            "seclo" to listOf("Seklo"),
            "seklo" to listOf("Seclo"),
            "sergel" to listOf("Surgel"),
            "surgel" to listOf("Sergel"),
            "zimax" to listOf("Zymax"),
            "zymax" to listOf("Zimax"),
            "azithro" to listOf("Azithromycin"),
            "paracitamol" to listOf("Paracetamol"),
            "esomiprazol" to listOf("Esomeprazole"),
            "omeprazol" to listOf("Omeprazole"),
            "montilukast" to listOf("Montelukast"),
            "fexofenadin" to listOf("Fexofenadine"),
        )

        fun expandPhoneticAliases(rawBrandOrQuery: String): List<String> {
            val cleaned = rawBrandOrQuery.trim()
            if (cleaned.isEmpty()) return emptyList()
            val out = LinkedHashSet<String>()
            out.add(cleaned)
            val firstToken = cleaned.split(Regex("""\s+""")).firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
            val rest = cleaned.removePrefix(cleaned.split(Regex("""\s+""")).firstOrNull().orEmpty()).trim()
            PHONETIC_ALIAS_MAP[firstToken]?.forEach { alias ->
                out.add(if (rest.isNotEmpty()) "$alias $rest" else alias)
            }
            // Generic phonetic substitution (`z` <-> `xy`/`x` or `ph` <-> `f`)
            if (firstToken.startsWith("z") && firstToken.length >= 4) {
                val alt = "xy${firstToken.drop(1)}"
                out.add(if (rest.isNotEmpty()) "$alt $rest" else alt)
            } else if (firstToken.startsWith("xy") && firstToken.length >= 5) {
                val alt = "z${firstToken.drop(2)}"
                out.add(if (rest.isNotEmpty()) "$alt $rest" else alt)
            }
            return out.toList()
        }

        fun isPhoneticEquivalentBrand(requestedBrand: String, candidateBrand: String): Boolean {
            val r = LiveMedicineCatalogClient.normalizeBrandToken(requestedBrand)
            val c = LiveMedicineCatalogClient.normalizeBrandToken(candidateBrand)
            if (r.isEmpty() || c.isEmpty()) return false
            if (r == c) return true
            val mapped = PHONETIC_ALIAS_MAP[r].orEmpty().map { LiveMedicineCatalogClient.normalizeBrandToken(it) }
            if (c in mapped) return true
            return phoneticKey(r) == phoneticKey(c)
        }

        private fun phoneticKey(token: String): String = token
            .replace("xy", "z")
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("ee", "i")
            .replace("y", "i")
            .replace("x", "z")

        fun sortAlternativesByLowestPrice(alternatives: List<AlternativeBrand>): List<AlternativeBrand> =
            alternatives.sortedWith(
                compareBy<AlternativeBrand>(
                    { val p = parseUnitPrice(it.approxMrpBdt); if (!it.priceUncertain && p > 0.0) 0 else 1 },
                    { val p = parseUnitPrice(it.approxMrpBdt); if (!it.priceUncertain && p > 0.0) p else Double.MAX_VALUE },
                    { it.brandName.lowercase(Locale.ROOT) },
                ),
            )

        internal fun parseMedExSearchDocument(doc: Document): List<VerifiedMedicineResult> {
            val parsed = MedExHtmlParser.parseSearchResults(doc.outerHtml())
            val now = System.currentTimeMillis()
            return parsed.brands.map { hit ->
                VerifiedMedicineResult(
                    brandName = hit.brandName,
                    dosageForm = hit.dosageForm,
                    strength = hit.strength,
                    genericName = hit.genericName,
                    manufacturer = hit.manufacturer,
                    unitPriceBdt = 0.0,
                    stripPriceBdt = null,
                    packInfo = null,
                    indication = null,
                    adultDose = null,
                    childDose = null,
                    sourceUrl = hit.url.takeIf { it.startsWith("https://") },
                    verifiedSource = "MedEx",
                    lastUpdated = now,
                )
            }
        }

        internal fun parseMedExBrandDetailDocument(
            doc: Document,
            sourceUrl: String,
        ): VerifiedMedicineResult? {
            val parsed = MedExHtmlParser.parseBrandDetailPage(doc.outerHtml(), sourceUrl) ?: return null
            val unit = parseUnitPrice(parsed.unitPriceDisplay)
            val resolvedStrip = OnDeviceCatalogBuilder.extractStripPriceBdt(doc.text())
                ?: OnDeviceCatalogBuilder.computeDefaultStripPrice(unit, parsed.dosageForm)
            return VerifiedMedicineResult(
                brandName = parsed.brandName,
                dosageForm = parsed.dosageForm,
                strength = parsed.strength,
                genericName = parsed.genericName,
                manufacturer = parsed.manufacturer,
                unitPriceBdt = unit,
                stripPriceBdt = resolvedStrip,
                packInfo = parsed.packInfo,
                indication = parsed.indications.joinToString("\n").takeIf { it.isNotBlank() },
                adultDose = parsed.adultDose.summary.takeIf { it.isNotBlank() },
                childDose = parsed.childDose.summary.takeIf { parsed.childDose.isAvailable && it.isNotBlank() },
                sourceUrl = sourceUrl,
                verifiedSource = "MedEx",
                lastUpdated = System.currentTimeMillis(),
            )
        }

        internal fun parseMedExAlternateBrandsDocument(
            doc: Document,
            preferredStrength: String,
        ): List<AlternativeBrand> {
            val rows = MedExHtmlParser.parseAlternateBrandsPage(doc.outerHtml())
            val reqStrength = LiveMedicineCatalogClient.normalizeStrengthToken(preferredStrength)
            val filtered = if (reqStrength.isNotEmpty()) {
                val exact = rows.filter {
                    LiveMedicineCatalogClient.normalizeStrengthToken(it.strength) == reqStrength
                }
                exact.ifEmpty { rows }
            } else {
                rows
            }
            return sortAlternativesByLowestPrice(
                filtered.map { row ->
                    val unit = parseUnitPrice(row.unitPriceDisplay)
                    AlternativeBrand(
                        brandName = row.brandName,
                        strengthAndForm = listOf(row.strength, row.dosageForm)
                            .filter { it.isNotBlank() }
                            .joinToString(" "),
                        company = row.company,
                        approxMrpBdt = if (unit > 0.0) {
                            String.format(Locale.US, "৳%.2f/pc", unit)
                        } else {
                            "Price unavailable"
                        },
                        packInfo = row.packInfo,
                        priceUncertain = unit <= 0.0,
                    )
                },
            )
        }

        internal fun parseMedExAlternateBrandEntities(
            doc: Document,
            genericName: String,
            preferredStrength: String,
        ): List<VerifiedMedicineResult> {
            val rows = MedExHtmlParser.parseAlternateBrandsPage(doc.outerHtml())
            val reqStrength = LiveMedicineCatalogClient.normalizeStrengthToken(preferredStrength)
            val filtered = if (reqStrength.isNotEmpty()) {
                val exact = rows.filter {
                    LiveMedicineCatalogClient.normalizeStrengthToken(it.strength) == reqStrength
                }
                exact.ifEmpty { rows }
            } else {
                rows
            }
            val now = System.currentTimeMillis()
            return filtered.map { row ->
                val unit = parseUnitPrice(row.unitPriceDisplay)
                VerifiedMedicineResult(
                    brandName = row.brandName,
                    dosageForm = row.dosageForm,
                    strength = row.strength,
                    genericName = genericName,
                    manufacturer = row.company,
                    unitPriceBdt = unit,
                    stripPriceBdt = OnDeviceCatalogBuilder.computeDefaultStripPrice(unit, row.dosageForm),
                    packInfo = row.packInfo,
                    indication = null,
                    adultDose = null,
                    childDose = null,
                    sourceUrl = row.url.takeIf { it.startsWith("https://") },
                    verifiedSource = "MedEx",
                    lastUpdated = now,
                )
            }
        }

        internal fun parsePharmacySearchDocument(
            doc: Document,
            sourceName: String,
            baseUrl: String,
        ): List<VerifiedMedicineResult> {
            val results = ArrayList<VerifiedMedicineResult>()
            val now = System.currentTimeMillis()

            // Strategy 1: JSON-LD Product entries
            doc.select("script[type='application/ld+json']").forEach { script ->
                val text = script.data()
                val nameMatches = Regex(""""name"\s*:\s*"([^"]{2,90})"""").findAll(text).toList()
                val priceMatches = Regex(""""price"\s*:\s*"?(\d+(?:\.\d{1,2})?)"?""").findAll(text).toList()
                nameMatches.zip(priceMatches).forEach { (nm, pm) ->
                    val rawTitle = nm.groupValues[1].trim()
                    val priceVal = pm.groupValues[1].toDoubleOrNull() ?: 0.0
                    if (priceVal > 0.0 && rawTitle.length >= 2) {
                        val (bName, bStrength, bForm) = splitBrandStrengthForm(rawTitle)
                        if (bName.isNotBlank()) {
                            results.add(
                                VerifiedMedicineResult(
                                    brandName = bName,
                                    dosageForm = bForm,
                                    strength = bStrength,
                                    genericName = "",
                                    manufacturer = "",
                                    unitPriceBdt = priceVal,
                                    stripPriceBdt = OnDeviceCatalogBuilder.computeDefaultStripPrice(priceVal, bForm),
                                    packInfo = null,
                                    indication = null,
                                    adultDose = null,
                                    childDose = null,
                                    sourceUrl = baseUrl,
                                    verifiedSource = sourceName,
                                    lastUpdated = now,
                                ),
                            )
                        }
                    }
                }
            }

            // Strategy 2: Product anchor cards containing BDT price (`৳`)
            if (results.isEmpty()) {
                doc.select("a[href*='/medicine/'], a[href*='/product/']").forEach { link ->
                    val cardText = link.text().trim()
                    val priceVal = parseUnitPrice(cardText)
                    if (priceVal > 0.0) {
                        val cleanTitle = cardText.replace(Regex("""৳.*"""), "").trim()
                        val (bName, bStrength, bForm) = splitBrandStrengthForm(cleanTitle)
                        if (bName.isNotBlank()) {
                            results.add(
                                VerifiedMedicineResult(
                                    brandName = bName,
                                    dosageForm = bForm,
                                    strength = bStrength,
                                    genericName = "",
                                    manufacturer = "",
                                    unitPriceBdt = priceVal,
                                    stripPriceBdt = OnDeviceCatalogBuilder.computeDefaultStripPrice(priceVal, bForm),
                                    packInfo = null,
                                    indication = null,
                                    adultDose = null,
                                    childDose = null,
                                    sourceUrl = link.attr("abs:href").ifBlank { baseUrl },
                                    verifiedSource = sourceName,
                                    lastUpdated = now,
                                ),
                            )
                        }
                    }
                }
            }
            return results.distinctBy {
                "${LiveMedicineCatalogClient.normalizeBrandToken(it.brandName)}|${LiveMedicineCatalogClient.normalizeStrengthToken(it.strength)}"
            }
        }

        private fun mergeAndCrossVerify(
            primary: List<VerifiedMedicineResult>,
            secondary: List<VerifiedMedicineResult>,
        ): List<VerifiedMedicineResult> {
            if (primary.isEmpty()) return secondary
            if (secondary.isEmpty()) return primary
            return primary.map { hit ->
                val cross = secondary.firstOrNull { sec ->
                    LiveMedicineCatalogClient.normalizeBrandToken(sec.brandName) ==
                        LiveMedicineCatalogClient.normalizeBrandToken(hit.brandName) &&
                        strengthMatchesIfPresent(hit.strength, sec.strength)
                }
                if (cross != null) {
                    hit.copy(
                        unitPriceBdt = if (hit.unitPriceBdt > 0.0) hit.unitPriceBdt else cross.unitPriceBdt,
                        stripPriceBdt = hit.stripPriceBdt ?: cross.stripPriceBdt,
                        verifiedSource = "${hit.verifiedSource} + ${cross.verifiedSource}",
                    )
                } else {
                    hit
                }
            }
        }

        private fun splitBrandStrengthForm(raw: String): Triple<String, String, String> {
            val cleaned = raw.trim().replace(Regex("""\s+"""), " ")
            val strMatch = Regex(
                """(\d+(?:\.\d+)?(?:\s*\+\s*\d+(?:\.\d+)?)*\s*(?:mg/ml|mg/5\s*ml|mcg|mg|gm|g|ml|%|IU))""",
                RegexOption.IGNORE_CASE,
            ).find(cleaned)
            val strength = strMatch?.groupValues?.get(1)?.trim().orEmpty()
            val formMatch = Regex(
                """\b(Tablet|Capsule|Syrup|Suspension|Injection|Drops|Cream|Ointment|Gel|Inhaler|Suppository|Powder|Solution|Spray|Lotion|Sachet|MUPS|XR|ER|SR)\b""",
                RegexOption.IGNORE_CASE,
            ).find(cleaned)
            val form = formMatch?.groupValues?.get(1)?.trim().orEmpty()
            val brand = if (strMatch != null) {
                cleaned.substring(0, strMatch.range.first).trim()
            } else if (formMatch != null) {
                cleaned.substring(0, formMatch.range.first).trim()
            } else {
                cleaned
            }
            return Triple(brand, strength, form)
        }

        private fun strengthMatchesIfPresent(req: String, cand: String): Boolean {
            val r = LiveMedicineCatalogClient.normalizeStrengthToken(req)
            val c = LiveMedicineCatalogClient.normalizeStrengthToken(cand)
            return r.isEmpty() || c.isEmpty() || r == c
        }

        private fun formMatchesIfPresent(req: String, cand: String): Boolean {
            val r = LiveMedicineCatalogClient.normalizeFormToken(req)
            val c = LiveMedicineCatalogClient.normalizeFormToken(cand)
            return r.isEmpty() || c.isEmpty() || r == c || c.contains(r) || r.contains(c)
        }

        internal fun parseUnitPrice(raw: String?): Double {
            if (raw.isNullOrBlank()) return 0.0
            val m = Regex("""(\d+(?:,\d{3})*(?:\.\d+)?)""").find(raw) ?: return 0.0
            return m.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0
        }

        private fun encodeQuery(value: String): String =
            runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value.replace(" ", "+"))
    }
}
