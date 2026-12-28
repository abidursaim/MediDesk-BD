package com.example.data.remote

import com.example.data.model.AlternativeBrand
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.VariantSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class LiveSearchBrandHit(
    val url: String,
    val brandName: String,
    val strength: String,
    val dosageForm: String,
    val genericName: String,
    val manufacturer: String,
)

data class LiveSearchResultSet(
    val brands: List<LiveSearchBrandHit>,
    val genericUrls: List<Pair<String, String>>, // url to genericName
)

data class LiveAlternateBrandRow(
    val url: String,
    val brandName: String,
    val dosageForm: String,
    val strength: String,
    val company: String,
    val unitPriceDisplay: String,
    val packInfo: String?,
)

data class LiveParsedBrandPage(
    val sourceUrl: String,
    val brandName: String,
    val dosageForm: String,
    val strength: String,
    val genericName: String,
    val genericUrl: String,
    val alternateBrandsUrl: String,
    val manufacturer: String,
    val unitPriceDisplay: String?,
    val packInfo: String?,
    val dar: String?,
    val therapeuticClass: String,
    val indications: List<String>,
    val adultDose: DosageSection,
    val childDose: DosageSection,
    val rawDoseText: String,
    val modeOfAction: String?,
    val interaction: String?,
    val contraindications: String?,
    val precautions: String?,
    val sideEffects: String?,
    val pregnancyCategory: String?,
    val overdoseEffects: String?,
    val storageConditions: String?,
)

data class LiveGenericSyncPackage(
    val genericName: String,
    val genericUrl: String,
    val therapeuticClass: String,
    val indicationText: String,
    val rawDoseText: String,
    val modeOfAction: String? = null,
    val interaction: String? = null,
    val contraindications: String? = null,
    val precautions: String? = null,
    val sideEffects: String? = null,
    val pregnancyCategory: String? = null,
    val overdoseEffects: String? = null,
    val storageConditions: String? = null,
    val brands: List<LiveAlternateBrandRow>,
)

data class LiveMedicineFetchBundle(
    val detail: MedicineDetailPayload,
    val rawIndicationText: String,
    val rawDoseText: String,
    val syncedBrands: List<LiveAlternateBrandRow>,
)

sealed interface LiveFetchResult<out T> {
    data class Success<T>(val data: T) : LiveFetchResult<T>
    data class Failure(val reason: String) : LiveFetchResult<Nothing>
}

class LiveMedicineCatalogClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {

    suspend fun searchLiveBrands(rawQuery: String): LiveFetchResult<List<VariantSuggestion>> =
        withContext(Dispatchers.IO) {
            val q = rawQuery.trim()
            if (q.length < 2) return@withContext LiveFetchResult.Success(emptyList())
            val searchHtml = fetchHtml("$MEDEX_BASE/search?search=${encodeQuery(q)}")
            val medExVariants = searchHtml?.let { MedExHtmlParser.parseSearchResults(it) }?.brands?.map { hit ->
                VariantSuggestion(
                    brandName = hit.brandName,
                    genericName = hit.genericName,
                    strength = hit.strength,
                    dosageForm = hit.dosageForm,
                    manufacturer = hit.manufacturer,
                    sourceUrl = hit.url,
                )
            }.orEmpty()
            if (medExVariants.isNotEmpty()) {
                return@withContext LiveFetchResult.Success(medExVariants)
            }
            val aroggaJson = fetchAroggaSearchJson(q, page = 1, perPage = 40)
            val aroggaVariants = aroggaJson?.let(AroggaV3ApiParser::parseSearchResponse)?.map { item ->
                VariantSuggestion(
                    brandName = item.name,
                    genericName = item.genericName,
                    strength = item.strength,
                    dosageForm = item.form,
                    manufacturer = item.manufacturer,
                    approxMrpBdt = item.unitPriceDisplay,
                    packInfo = item.packInfo,
                    sourceUrl = item.sourceUrl,
                )
            }.orEmpty()
            if (aroggaVariants.isNotEmpty()) {
                return@withContext LiveFetchResult.Success(aroggaVariants)
            }
            if (searchHtml == null && aroggaJson == null) {
                LiveFetchResult.Failure("Unable to reach online medicine index.")
            } else {
                LiveFetchResult.Success(emptyList())
            }
        }

    suspend fun fetchLiveMedicineDetail(
        variant: VariantSuggestion,
    ): LiveFetchResult<LiveMedicineFetchBundle> = withContext(Dispatchers.IO) {
        val directUrl = variant.sourceUrl?.trim()?.let(::normalizeHttpsUrl)?.takeIf { it.startsWith("https://") }

        // Fast path 1: direct pre-linked Arogga v3 JSON API product URL (~120ms structured JSON!)
        if (directUrl != null && directUrl.contains("api.arogga.com/general/v3/search/", ignoreCase = true) &&
            directUrl.contains("_product_id=", ignoreCase = true)
        ) {
            fetchAroggaBundleByProductUrl(directUrl, variant)?.let { return@withContext LiveFetchResult.Success(it) }
        }

        // Fast path 2: direct pre-linked MedEasy URL
        if (directUrl != null && directUrl.contains("medeasy.health/medicines/", ignoreCase = true)) {
            fetchMedEasyBundleByUrl(directUrl, variant)?.let { bundle ->
                val enriched = enrichPriceWithAroggaIfMissing(bundle, variant, "MedEasy BD")
                return@withContext LiveFetchResult.Success(enriched)
            }
        }

        // Fast path 3: direct pre-linked MedEx URL (skips search completely for 38k+ brands!)
        if (directUrl != null && directUrl.contains("medex.com.bd/brands/", ignoreCase = true)) {
            val brandHtml = fetchHtml(directUrl)
            val brandPage = brandHtml?.let { MedExHtmlParser.parseBrandDetailPage(it, directUrl) }
            if (brandPage != null && isSameMedicineMatch(
                    requested = variant,
                    candidateBrand = brandPage.brandName,
                    candidateStrength = brandPage.strength,
                    candidateForm = brandPage.dosageForm,
                    candidateGeneric = brandPage.genericName,
                )
            ) {
                val bundle = enrichPriceWithAroggaIfMissing(buildMedExBundle(brandPage, variant), variant, "MedEx BD")
                return@withContext LiveFetchResult.Success(bundle)
            }
        }

        // Smart MedEx search cascade (tries full, brand+strength, base-brand+strength, base-brand, brand-only)
        val baseBrandQuery = baseBrandSearchQuery(variant.brandName)
        val searchQueries = listOfNotNull(
            listOf(variant.brandName, variant.strength, variant.dosageForm)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
                .takeIf { it.length >= 2 },
            listOf(variant.brandName, variant.strength)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
                .takeIf { it.length >= 2 },
            listOf(baseBrandQuery, variant.strength)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
                .takeIf { it.length >= 2 },
            baseBrandQuery.takeIf { it.length >= 2 },
            variant.brandName.trim().takeIf { it.length >= 2 },
        ).distinct()

        var bestBrandUrl: String? = null
        var fallbackGenericUrl: String? = null
        for (q in searchQueries) {
            val searchHtml = fetchHtml("$MEDEX_BASE/search?search=${encodeQuery(q)}") ?: continue
            val results = MedExHtmlParser.parseSearchResults(searchHtml)
            val matched = selectBestSearchHit(results.brands, variant)
            if (matched != null) {
                bestBrandUrl = matched.url
                break
            }
            if (fallbackGenericUrl == null && variant.genericName.isNotBlank()) {
                val reqGenToks = genericCoreTokens(variant.genericName)
                fallbackGenericUrl = results.genericUrls.firstOrNull { (_, gName) ->
                    normalizeBrandToken(gName) == normalizeBrandToken(variant.genericName) ||
                        gName.contains(variant.genericName, ignoreCase = true) ||
                        genericOverlapOk(reqGenToks, genericCoreTokens(gName))
                }?.first
            }
        }

        if (bestBrandUrl == null && fallbackGenericUrl != null) {
            val altHtml = fetchHtml("${fallbackGenericUrl.trimEnd('/')}/brand-names")
            if (altHtml != null) {
                val altRows = MedExHtmlParser.parseAlternateBrandsPage(altHtml)
                bestBrandUrl = selectBestAlternateHit(altRows, variant)?.url
            }
        }

        if (bestBrandUrl != null) {
            val brandHtml = fetchHtml(bestBrandUrl)
            val brandPage = brandHtml?.let { MedExHtmlParser.parseBrandDetailPage(it, bestBrandUrl) }
            if (brandPage != null && isSameMedicineMatch(
                    requested = variant,
                    candidateBrand = brandPage.brandName,
                    candidateStrength = brandPage.strength,
                    candidateForm = brandPage.dosageForm,
                    candidateGeneric = brandPage.genericName,
                )
            ) {
                val bundle = enrichPriceWithAroggaIfMissing(buildMedExBundle(brandPage, variant), variant, "MedEx BD")
                return@withContext LiveFetchResult.Success(bundle)
            }
        }

        // Secondary Source: Arogga BD v3 Public JSON API (59k+ medicines, structured MRP + pack info!)
        fetchAroggaBundleByQuery(variant)?.let { return@withContext LiveFetchResult.Success(it) }

        // Tertiary Source: MedEasy BD (direct slug probe including base-brand slug)
        val medEasySlugs = buildMedEasySlugCandidates(variant)
        for (slug in medEasySlugs) {
            val url = "$MEDEASY_BASE/medicines/$slug"
            if (url == directUrl) continue
            fetchMedEasyBundleByUrl(url, variant)?.let { return@withContext LiveFetchResult.Success(it) }
        }

        // Quaternary Source: Arogga BD HTML JSON-LD retail price fallback
        fetchAroggaBundleFallback(variant)?.let { return@withContext LiveFetchResult.Success(it) }

        return@withContext LiveFetchResult.Failure(
            "No exact live listing matched ${variant.brandName} ${variant.strength} on MedEx, Arogga, or MedEasy.",
        )
    }

    private fun buildMedExBundle(
        brandPage: LiveParsedBrandPage,
        variant: VariantSuggestion,
    ): LiveMedicineFetchBundle {

        val altUrl = brandPage.alternateBrandsUrl.ifBlank {
            brandPage.genericUrl.takeIf { it.isNotBlank() }?.let { "${it.trimEnd('/')}/brand-names" }.orEmpty()
        }
        val allAltRows = if (altUrl.startsWith("https://")) {
            fetchHtml(altUrl)?.let(MedExHtmlParser::parseAlternateBrandsPage).orEmpty()
        } else {
            emptyList()
        }

        val sameStrengthAlts = filterSameStrengthBrands(
            allBrands = allAltRows,
            targetBrand = brandPage.brandName,
            targetStrength = brandPage.strength,
            targetForm = brandPage.dosageForm,
            fallbackManufacturer = brandPage.manufacturer.ifBlank { variant.manufacturer },
        )

        val currentInAlts = sameStrengthAlts.firstOrNull {
            it.brandName.equals(brandPage.brandName, ignoreCase = true)
        }
        val effectivePrice = brandPage.unitPriceDisplay
            ?.takeIf { it.isNotBlank() }
            ?: currentInAlts?.approxMrpBdt?.takeIf { it.isNotBlank() && !it.equals("Price unavailable", true) }
        val effectivePack = brandPage.packInfo
            ?.takeIf { it.isNotBlank() }
            ?: currentInAlts?.packInfo
        val resolvedManufacturer = brandPage.manufacturer.ifBlank { variant.manufacturer }

        val now = System.currentTimeMillis()
        val detail = MedicineDetailPayload(
            searchedBrand = brandPage.brandName,
            genericName = brandPage.genericName.ifBlank { variant.genericName },
            strength = brandPage.strength.ifBlank { variant.strength },
            dosageForm = brandPage.dosageForm.ifBlank { variant.dosageForm },
            therapeuticClass = brandPage.therapeuticClass,
            alternatives = sameStrengthAlts.ifEmpty {
                listOfNotNull(
                    effectivePrice?.let { price ->
                        AlternativeBrand(
                            brandName = brandPage.brandName,
                            strengthAndForm = listOf(brandPage.strength, brandPage.dosageForm)
                                .filter { it.isNotBlank() }
                                .joinToString(" "),
                            company = resolvedManufacturer,
                            approxMrpBdt = price,
                            packInfo = effectivePack,
                            priceUncertain = false,
                            dar = brandPage.dar ?: variant.dar,
                        )
                    },
                )
            },
            uses = brandPage.indications,
            adultDose = brandPage.adultDose,
            childDose = brandPage.childDose,
            dataNote = buildString {
                append("Live online data (MedEx BD)")
                val resolvedDar = brandPage.dar ?: variant.dar
                if (!resolvedDar.isNullOrBlank()) append(" • DAR: $resolvedDar")
            },
            dar = brandPage.dar ?: variant.dar,
            pregnancyCategory = brandPage.pregnancyCategory,
            sideEffects = brandPage.sideEffects,
            contraindications = brandPage.contraindications,
            approxMrpBdt = effectivePrice,
            packInfo = effectivePack,
            manufacturer = brandPage.manufacturer.takeIf { it.isNotBlank() },
            interaction = brandPage.interaction,
            modeOfAction = brandPage.modeOfAction,
            precautions = brandPage.precautions,
            overdoseEffects = brandPage.overdoseEffects,
            storageConditions = brandPage.storageConditions,
            lastOnlineUpdatedAt = now,
            liveSourceUrl = brandPage.sourceUrl,
        )

        return LiveMedicineFetchBundle(
            detail = detail,
            rawIndicationText = brandPage.indications.joinToString("\n"),
            rawDoseText = brandPage.rawDoseText,
            syncedBrands = allAltRows,
        )
    }

    private fun fetchMedEasyBundleByUrl(url: String, variant: VariantSuggestion): LiveMedicineFetchBundle? {
        val html = fetchAnyHttpsHtml(url) ?: return null
        return MedEasyJsonParser.parseMedicineDetailPage(html, url, variant)
    }

    internal fun fetchAroggaSearchJson(query: String, page: Int = 1, perPage: Int = 30): String? {
        val q = query.trim()
        if (q.length < 2) return null
        val url = "$AROGGA_API_SEARCH?_type=medicine&_search=${encodeQuery(q)}&_page=$page&_perPage=$perPage"
        return fetchJsonUrl(url)
    }

    private fun fetchAroggaBundleByProductUrl(url: String, variant: VariantSuggestion): LiveMedicineFetchBundle? {
        val json = fetchJsonUrl(url) ?: return null
        return AroggaV3ApiParser.parseSingleProduct(json, url, variant)
    }

    internal fun fetchAroggaBundleByQuery(variant: VariantSuggestion): LiveMedicineFetchBundle? {
        val baseBrand = baseBrandSearchQuery(variant.brandName)
        val queries = listOfNotNull(
            listOf(baseBrand, variant.strength).filter { it.isNotBlank() }.joinToString(" ").trim().takeIf { it.length >= 2 },
            listOf(variant.brandName, variant.strength).filter { it.isNotBlank() }.joinToString(" ").trim().takeIf { it.length >= 2 },
            baseBrand.takeIf { it.length >= 2 },
            variant.brandName.trim().takeIf { it.length >= 2 },
        ).distinct()
        for (q in queries) {
            val json = fetchAroggaSearchJson(q, page = 1, perPage = 40) ?: continue
            val items = AroggaV3ApiParser.parseSearchResponse(json)
            val best = AroggaV3ApiParser.selectBestProduct(items, variant) ?: continue
            return AroggaV3ApiParser.buildBundle(best, variant)
        }
        return null
    }

    private fun enrichPriceWithAroggaIfMissing(
        bundle: LiveMedicineFetchBundle,
        variant: VariantSuggestion,
        primaryLabel: String,
    ): LiveMedicineFetchBundle {
        val existingPrice = bundle.detail.approxMrpBdt?.trim().orEmpty()
        if (existingPrice.isNotBlank() && !existingPrice.equals("Price unavailable", ignoreCase = true)) {
            return bundle
        }
        val aroggaBundle = fetchAroggaBundleByQuery(variant) ?: return bundle
        val aroggaPrice = aroggaBundle.detail.approxMrpBdt?.takeIf { it.isNotBlank() } ?: return bundle
        val aroggaPack = aroggaBundle.detail.packInfo?.takeIf { it.isNotBlank() } ?: bundle.detail.packInfo
        val mergedManufacturer = bundle.detail.manufacturer?.takeIf { it.isNotBlank() }
            ?: aroggaBundle.detail.manufacturer?.takeIf { it.isNotBlank() }
        val mergedNote = bundle.detail.dataNote.orEmpty().replace(primaryLabel, "$primaryLabel + Arogga BD")
            .let { if (it.contains("Arogga")) it else "$it • Price: Arogga BD" }
        val mergedDetail = bundle.detail.copy(
            approxMrpBdt = aroggaPrice,
            packInfo = aroggaPack,
            manufacturer = mergedManufacturer,
            dataNote = mergedNote,
            alternatives = bundle.detail.alternatives.map { alt ->
                if (alt.brandName.equals(bundle.detail.searchedBrand, ignoreCase = true) && alt.priceUncertain) {
                    alt.copy(
                        company = alt.company.ifBlank { mergedManufacturer.orEmpty() },
                        approxMrpBdt = aroggaPrice,
                        packInfo = aroggaPack,
                        priceUncertain = false,
                    )
                } else {
                    alt
                }
            },
        )
        return bundle.copy(detail = mergedDetail)
    }

    internal fun fetchJsonUrl(rawUrl: String, maxAttempts: Int = 2): String? {
        val url = normalizeHttpsUrl(rawUrl)
        if (!url.startsWith("https://")) return null
        var attempt = 0
        while (attempt < maxAttempts) {
            attempt++
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", USER_AGENT)
                .addHeader("Accept", "application/json")
                .build()
            val retryable = try {
                httpClient.newCall(req).execute().use { res ->
                    when {
                        res.isSuccessful -> return res.body?.string()
                        res.code == 429 || res.code in 500..599 -> true
                        else -> return null
                    }
                }
            } catch (_: java.io.IOException) {
                true
            }
            if (!retryable || attempt >= maxAttempts) return null
            runCatching { Thread.sleep(300L * attempt) }
        }
        return null
    }

    private fun fetchAroggaBundleFallback(variant: VariantSuggestion): LiveMedicineFetchBundle? {
        val q = listOf(baseBrandSearchQuery(variant.brandName), variant.strength)
            .filter { it.isNotBlank() }.joinToString(" ").trim()
        if (q.length < 2) return null
        val searchUrl = "$AROGGA_BASE/search?q=${encodeQuery(q)}"
        val html = fetchAnyHttpsHtml(searchUrl) ?: return null
        val token = normalizeBrandToken(baseBrandSearchQuery(variant.brandName)).replace(" ", "-")
        val prodUrl = Regex("""href="(https://www\.arogga\.com/product/\d+/[^"]+|/product/\d+/[^"]+)"""")
            .findAll(html)
            .map { m ->
                val raw = m.groupValues[1]
                if (raw.startsWith("/")) "$AROGGA_BASE$raw" else raw
            }
            .firstOrNull { cand ->
                token.length >= 2 && cand.lowercase(Locale.ROOT).contains(token)
            } ?: return null

        val prodHtml = fetchAnyHttpsHtml(prodUrl) ?: return null
        return AroggaJsonLdParser.parseProductPage(prodHtml, prodUrl, variant)
    }

    private fun buildMedEasySlugCandidates(variant: VariantSuggestion): List<String> {
        fun slugify(s: String): String = s.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')
        val b = slugify(variant.brandName)
        val baseB = slugify(baseBrandSearchQuery(variant.brandName))
        if (b.isBlank() && baseB.isBlank()) return emptyList()
        val s = slugify(variant.strength)
        val f = slugify(normalizeFormToken(variant.dosageForm))
        return listOfNotNull(
            listOf(b, s, f).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() },
            listOf(baseB, s, f).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() },
            listOf(b, s).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() },
            listOf(baseB, s).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() },
            listOf(b, f).filter { it.isNotBlank() }.joinToString("-").takeIf { it.isNotBlank() },
        ).distinct()
    }

    suspend fun fetchLiveGenericPackage(genericQuery: String): LiveGenericSyncPackage? =
        withContext(Dispatchers.IO) {
            val q = genericQuery.trim()
            if (q.length < 2) return@withContext null
            val searchHtml = fetchHtml("$MEDEX_BASE/search?search=${encodeQuery(q)}") ?: return@withContext null
            val searchResults = MedExHtmlParser.parseSearchResults(searchHtml)

            var genericUrl = searchResults.genericUrls.firstOrNull { (_, gName) ->
                gName.equals(q, ignoreCase = true) ||
                    gName.lowercase(Locale.ROOT).startsWith(q.lowercase(Locale.ROOT))
            }?.first ?: searchResults.genericUrls.firstOrNull()?.first

            var sampleBrandPage: LiveParsedBrandPage? = null
            if (genericUrl == null && searchResults.brands.isNotEmpty()) {
                val firstBrandHtml = fetchHtml(searchResults.brands.first().url)
                if (firstBrandHtml != null) {
                    sampleBrandPage = MedExHtmlParser.parseBrandDetailPage(
                        firstBrandHtml,
                        searchResults.brands.first().url,
                    )
                    genericUrl = sampleBrandPage?.genericUrl?.takeIf { it.isNotBlank() }
                }
            }

            val resolvedGenericUrl = genericUrl ?: return@withContext null
            val monographHtml = if (sampleBrandPage != null) null else fetchHtml(resolvedGenericUrl)
            val parsedMonograph = sampleBrandPage
                ?: monographHtml?.let { MedExHtmlParser.parseGenericPage(it, resolvedGenericUrl) }
                ?: return@withContext null

            val altUrl = parsedMonograph.alternateBrandsUrl.ifBlank {
                "${resolvedGenericUrl.trimEnd('/')}/brand-names"
            }
            val brandsHtml = fetchHtml(altUrl)
            val brands = brandsHtml?.let(MedExHtmlParser::parseAlternateBrandsPage).orEmpty()
            if (brands.isEmpty() && parsedMonograph.brandName.isBlank()) return@withContext null

            LiveGenericSyncPackage(
                genericName = parsedMonograph.genericName.ifBlank { q },
                genericUrl = resolvedGenericUrl,
                therapeuticClass = parsedMonograph.therapeuticClass,
                indicationText = parsedMonograph.indications.joinToString("\n"),
                rawDoseText = parsedMonograph.rawDoseText,
                modeOfAction = parsedMonograph.modeOfAction,
                interaction = parsedMonograph.interaction,
                contraindications = parsedMonograph.contraindications,
                precautions = parsedMonograph.precautions,
                sideEffects = parsedMonograph.sideEffects,
                pregnancyCategory = parsedMonograph.pregnancyCategory,
                overdoseEffects = parsedMonograph.overdoseEffects,
                storageConditions = parsedMonograph.storageConditions,
                brands = brands,
            )
        }

    internal fun fetchHtml(rawUrl: String): String? {
        val url = normalizeHttpsUrl(rawUrl)
        if (!url.startsWith("https://medex.com.bd/")) return null
        return fetchAnyHttpsHtml(url)
    }

    internal fun fetchAnyHttpsHtml(rawUrl: String, maxAttempts: Int = 2): String? {
        val url = normalizeHttpsUrl(rawUrl)
        if (!url.startsWith("https://")) return null
        var attempt = 0
        while (attempt < maxAttempts) {
            attempt++
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", USER_AGENT)
                .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .addHeader("Accept-Language", "en-US,en;q=0.9")
                .build()
            val retryable = try {
                httpClient.newCall(req).execute().use { res ->
                    when {
                        res.isSuccessful -> return res.body?.string()
                        res.code == 429 || res.code in 500..599 -> true
                        else -> return null
                    }
                }
            } catch (_: java.io.IOException) {
                true
            }
            if (!retryable || attempt >= maxAttempts) return null
            runCatching { Thread.sleep(350L * attempt) }
        }
        return null
    }

    private fun normalizeHttpsUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("http://medex.com.bd", ignoreCase = true) ->
                "https://" + trimmed.substring(7)
            trimmed.startsWith("http://medeasy.health", ignoreCase = true) ->
                "https://" + trimmed.substring(7)
            trimmed.startsWith("http://www.arogga.com", ignoreCase = true) ->
                "https://" + trimmed.substring(7)
            trimmed.startsWith("/") -> "$MEDEX_BASE$trimmed"
            else -> trimmed
        }
    }

    private fun encodeQuery(q: String): String =
        URLEncoder.encode(q, Charsets.UTF_8.name())

    internal fun selectBestSearchHit(
        hits: List<LiveSearchBrandHit>,
        variant: VariantSuggestion,
    ): LiveSearchBrandHit? {
        if (hits.isEmpty()) return null
        val exactCandidates = hits.filter { hit ->
            isSameMedicineMatch(
                requested = variant,
                candidateBrand = hit.brandName,
                candidateStrength = hit.strength,
                candidateForm = hit.dosageForm,
            )
        }
        if (exactCandidates.isEmpty()) return null

        val sTarget = normalizeStrengthToken(variant.strength)
        val fTarget = normalizeFormToken(variant.dosageForm)
        val mTarget = variant.manufacturer.trim().lowercase(Locale.ROOT)

        return exactCandidates.maxByOrNull { hit ->
            var score = 100
            val hs = normalizeStrengthToken(hit.strength)
            val hf = normalizeFormToken(hit.dosageForm)
            val hm = hit.manufacturer.trim().lowercase(Locale.ROOT)

            if (sTarget.isNotEmpty() && hs == sTarget) score += 60
            if (fTarget.isNotEmpty() && hf == fTarget) score += 35
            if (mTarget.isNotEmpty() && hm.isNotEmpty()) {
                val mPrefix = mTarget.split(" ").firstOrNull().orEmpty()
                if (hm == mTarget) score += 30
                else if (mPrefix.length >= 4 && hm.contains(mPrefix)) score += 18
            }
            score
        }
    }

    internal fun selectBestAlternateHit(
        rows: List<LiveAlternateBrandRow>,
        variant: VariantSuggestion,
    ): LiveAlternateBrandRow? {
        return rows.firstOrNull { row ->
            isSameMedicineMatch(
                requested = variant,
                candidateBrand = row.brandName,
                candidateStrength = row.strength,
                candidateForm = row.dosageForm,
            )
        }
    }

    private fun filterSameStrengthBrands(
        allBrands: List<LiveAlternateBrandRow>,
        targetBrand: String,
        targetStrength: String,
        targetForm: String,
        fallbackManufacturer: String = "",
    ): List<AlternativeBrand> {
        val targetStrNorm = normalizeStrengthToken(targetStrength)
        val targetFormNorm = normalizeFormToken(targetForm)

        val matched = allBrands.filter { row ->
            val rowStrNorm = normalizeStrengthToken(row.strength)
            val rowFormNorm = normalizeFormToken(row.dosageForm)
            when {
                targetStrNorm.isNotEmpty() && rowStrNorm.isNotEmpty() -> rowStrNorm == targetStrNorm
                targetFormNorm.isNotEmpty() && rowFormNorm.isNotEmpty() -> rowFormNorm == targetFormNorm
                else -> true
            }
        }

        val sorted = matched.sortedWith(
            compareBy<LiveAlternateBrandRow>(
                { if (it.brandName.equals(targetBrand, ignoreCase = true)) 0 else 1 },
                { if (it.unitPriceDisplay.isNotBlank()) 0 else 1 },
                { if (isTopCompany(it.company)) 0 else 1 },
                { it.brandName.lowercase(Locale.ROOT) },
            ),
        )

        return sorted.map { row ->
            val resolvedCompany = if (row.company.isNotBlank()) {
                row.company
            } else if (row.brandName.equals(targetBrand, ignoreCase = true)) {
                fallbackManufacturer
            } else {
                ""
            }
            AlternativeBrand(
                brandName = row.brandName,
                strengthAndForm = listOf(row.strength, row.dosageForm)
                    .filter { it.isNotBlank() }
                    .joinToString(" "),
                company = resolvedCompany,
                approxMrpBdt = row.unitPriceDisplay.ifBlank { "Price unavailable" },
                packInfo = row.packInfo,
                priceUncertain = row.unitPriceDisplay.isBlank(),
            )
        }
    }

    private fun isTopCompany(company: String): Boolean {
        val prefixes = listOf(
            "Square", "Beximco", "Incepta", "Renata", "ACME", "The ACME",
            "Opsonin", "Healthcare", "Eskayef", "SK+F", "Aristopharma",
            "Drug International", "ACI", "Popular", "Radiant",
        )
        return prefixes.any { company.startsWith(it, ignoreCase = true) }
    }

    companion object {
        const val MEDEX_BASE = "https://medex.com.bd"
        const val MEDEASY_BASE = "https://medeasy.health"
        const val AROGGA_BASE = "https://www.arogga.com"
        const val AROGGA_API_SEARCH = "https://api.arogga.com/general/v3/search/"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val STOP_FORM_WORDS = setOf(
            "tablet", "tablets", "tab", "tabs", "tb", "caplet", "caplets",
            "capsule", "capsules", "cap", "caps", "cp",
            "syrup", "syr", "suspension", "susp",
            "injection", "injectable", "inj", "iv", "im", "vial", "ampoule", "amp", "infusion",
            "drops", "drop", "eye", "ear", "nasal", "ophthalmic", "otic", "oral",
            "cream", "ointment", "oint", "gel", "lotion", "spray", "inhaler", "solution", "soln", "sol",
            "powder", "sachet", "suppository", "supp", "granules", "elixir", "emulsion", "soap", "shampoo",
            "liquid", "mouthwash", "gargle", "nebuliser", "nebulizer", "respule", "prefilled", "syringe",
            "film", "coated", "enteric", "chewable", "dispersible", "effervescent",
        )
        private val GENERIC_IGNORE_WORDS = setOf(
            "hcl", "hydrochloride", "sodium", "potassium", "calcium", "maleate", "tartrate",
            "succinate", "fumarate", "sulfate", "sulphate", "acetate", "citrate", "phosphate",
            "mesylate", "besylate", "bp", "usp", "inn", "and", "with", "base", "acid", "hydrate",
            "monohydrate", "dihydrate", "trihydrate", "anhydrous", "micronized",
        )
        private val UNIT_STRIP_REGEX = Regex(
            """\b\d+(?:\.\d+)?\s*(?:mg|mcg|ug|gm|g|kg|ml|l|iu|u|%|meq|mmol)(?:/\d*(?:\.\d+)?\s*(?:mg|mcg|gm|g|ml|l))?\b""",
            RegexOption.IGNORE_CASE,
        )
        private val PAREN_REGEX = Regex("""\([^)]*\)""")
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
        private val STRENGTH_COMPONENT_REGEX = Regex(
            """(\d+(?:\.\d+)?|\.\d+)\s*(mcg|ug|mg|gm|gms|gram|grams|g|kg|ml|l|iu|kiu|miu|units?|u|meq|mmol|%)(?:\s*/\s*(\d+(?:\.\d+)?)?\s*(ml|l|g|gm|mg|dose|actuation|puff|drop|drops|cap|tab|vial|amp|5ml))?""",
            RegexOption.IGNORE_CASE,
        )

        internal fun normalizeBrandToken(raw: String): String =
            raw.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9+]+"""), " ")
                .trim()

        internal fun baseBrandSearchQuery(raw: String): String {
            val cleaned = raw
                .replace(PAREN_REGEX, " ")
                .replace("I.V.", " ", ignoreCase = true)
                .replace("I.M.", " ", ignoreCase = true)
                .replace(UNIT_STRIP_REGEX, " ")
                .replace(Regex("""[-_/.,:;+]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val tokens = cleaned.split(" ").filter { it.isNotBlank() }.toMutableList()
            while (tokens.size > 1 && (
                    tokens.last().lowercase(Locale.ROOT) in STOP_FORM_WORDS ||
                        tokens.last().matches(Regex("""\d+(?:\.\d+)?"""))
                    )
            ) {
                tokens.removeAt(tokens.lastIndex)
            }
            val result = tokens.joinToString(" ").trim()
            return if (result.length >= 2) result else raw.trim()
        }

        internal fun stripBrandBaseKey(raw: String): String {
            val stripped = NON_ALNUM_REGEX.replace(baseBrandSearchQuery(raw).lowercase(Locale.ROOT), "")
            return stripped.ifBlank { NON_ALNUM_REGEX.replace(raw.lowercase(Locale.ROOT), "") }
        }

        internal fun normalizeStrengthToken(raw: String): String =
            raw.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("""\s+"""), "")
                .replace("gm", "g")

        internal fun strengthMatchKeys(strength: String): Set<String> {
            val s = strength.trim().lowercase(Locale.ROOT).replace(",", "").replace("×", "x")
            if (s.isEmpty()) return emptySet()
            val matches = STRENGTH_COMPONENT_REGEX.findAll(s).toList()
            if (matches.isEmpty()) {
                val raw = NON_ALNUM_REGEX.replace(s, "")
                return if (raw.isNotEmpty()) setOf(raw) else emptySet()
            }
            val exact = ArrayList<String>(matches.size)
            val alt = ArrayList<String>(matches.size)
            val base = ArrayList<String>(matches.size)
            for (m in matches) {
                val canon = canonicalStrengthComponent(
                    m.groupValues[1],
                    m.groupValues[2],
                    m.groupValues[3].takeIf { it.isNotBlank() },
                    m.groupValues[4].takeIf { it.isNotBlank() },
                )
                exact.add(canon)
                when {
                    canon.endsWith("%") -> {
                        val v = canon.dropLast(1).toDoubleOrNull()
                        alt.add(if (v != null) "${formatCompactNum(v * 10.0)}mg/ml" else canon)
                    }
                    canon.endsWith("mg/ml") -> {
                        val v = canon.dropLast(5).toDoubleOrNull()
                        alt.add(if (v != null) "${formatCompactNum(v / 10.0)}%" else canon)
                    }
                    else -> alt.add(canon)
                }
                base.add(canonicalStrengthComponent(m.groupValues[1], m.groupValues[2], null, null))
            }
            return setOf(
                exact.sorted().joinToString("+"),
                alt.sorted().joinToString("+"),
                "BASE:" + base.sorted().joinToString("+"),
            )
        }

        private fun canonicalStrengthComponent(
            numStr: String,
            unitStr: String,
            denNumStr: String?,
            denUnitStr: String?,
        ): String {
            var num = numStr.toDoubleOrNull() ?: return NON_ALNUM_REGEX.replace("$numStr$unitStr", "")
            var u = when (unitStr.lowercase(Locale.ROOT)) {
                "gm", "gms", "gram", "grams" -> "g"
                "ug" -> "mcg"
                "unit", "units" -> "u"
                else -> unitStr.lowercase(Locale.ROOT)
            }
            if (u == "g" && num < 1.0) {
                num *= 1000.0; u = "mg"
            } else if (u == "mg" && num >= 1000.0 && num % 1000.0 == 0.0) {
                num /= 1000.0; u = "g"
            } else if (u == "mcg" && num >= 1000.0 && num % 1000.0 == 0.0) {
                num /= 1000.0; u = "mg"
            }
            if (denUnitStr != null) {
                var du = denUnitStr.lowercase(Locale.ROOT).let { if (it == "gm") "g" else it }
                val den = if (du == "5ml") {
                    du = "ml"; 5.0
                } else {
                    denNumStr?.toDoubleOrNull() ?: 1.0
                }
                if (u == "g" && du == "ml" && den == 100.0) return "${formatCompactNum(num)}%"
                if (u == "mg" && du == "ml" && den == 100.0) return "${formatCompactNum(num / 1000.0)}%"
                return if (den == 1.0) "${formatCompactNum(num)}$u/$du"
                else "${formatCompactNum(num)}$u/${formatCompactNum(den)}$du"
            }
            return "${formatCompactNum(num)}$u"
        }

        private fun formatCompactNum(v: Double): String {
            val rounded = kotlin.math.round(v)
            return if (kotlin.math.abs(v - rounded) < 1e-6) {
                rounded.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
            }
        }

        internal fun formFamily(raw: String): String {
            val f = raw.lowercase(Locale.ROOT)
            return when {
                f.isBlank() -> "other"
                "tab" in f || "caplet" in f -> "tab"
                "cap" in f -> "cap"
                "susp" in f -> "susp"
                "syr" in f || "elixir" in f -> "syr"
                "inj" in f || "infus" in f || "vial" in f || "amp" in f -> "inj"
                "drop" in f || "ophthalmic" in f || "otic" in f -> "drop"
                "cream" in f -> "cream"
                "oint" in f -> "oint"
                "gel" in f -> "gel"
                "spray" in f || "nasal" in f -> "spray"
                "inhal" in f || "nebul" in f || "respul" in f -> "inh"
                "supp" in f -> "supp"
                "powd" in f || "sachet" in f || "granul" in f -> "pow"
                "sol" in f || "liquid" in f || "mouth" in f || "gargle" in f || "lotion" in f -> "sol"
                else -> "other"
            }
        }

        internal fun genericCoreTokens(name: String): Set<String> =
            PAREN_REGEX.replace(name.lowercase(Locale.ROOT), " ")
                .replace(NON_ALNUM_REGEX, " ")
                .split(" ")
                .filter { it.length >= 3 && it !in GENERIC_IGNORE_WORDS }
                .toSet()

        internal fun genericOverlapOk(g1: Set<String>, g2: Set<String>): Boolean {
            if (g1.isEmpty() || g2.isEmpty()) return false
            val inter = g1.intersect(g2)
            if (inter.isEmpty()) return false
            val smaller = minOf(g1.size, g2.size)
            return if (smaller == 1) true else inter.size.toDouble() / smaller >= 0.5
        }

        internal fun normalizeFormToken(raw: String): String {
            val clean = raw.trim().lowercase(Locale.ROOT)
            return when {
                clean.contains("tablet") || clean == "tab" -> "tablet"
                clean.contains("capsule") || clean == "cap" -> "capsule"
                clean.contains("syrup") || clean == "syp" -> "syrup"
                clean.contains("suspension") || clean == "susp" -> "suspension"
                clean.contains("injection") || clean == "inj" -> "injection"
                clean.contains("drop") -> "drops"
                clean.contains("cream") -> "cream"
                clean.contains("ointment") || clean == "oint" -> "ointment"
                clean.contains("gel") -> "gel"
                clean.contains("inhaler") -> "inhaler"
                clean.contains("suppository") -> "suppository"
                else -> clean
            }
        }

        internal fun isSameMedicineMatch(
            requested: VariantSuggestion,
            candidateBrand: String,
            candidateStrength: String,
            candidateForm: String,
            candidateGeneric: String = "",
        ): Boolean {
            val reqBrand = normalizeBrandToken(requested.brandName)
            val candBrand = normalizeBrandToken(candidateBrand)
            if (reqBrand.isEmpty() || candBrand.isEmpty()) return false

            val reqBase = stripBrandBaseKey(requested.brandName)
            val candBase = stripBrandBaseKey(candidateBrand)
            val brandOk = reqBrand == candBrand || (reqBase.isNotEmpty() && reqBase == candBase)
            if (!brandOk) return false

            val reqGen = genericCoreTokens(requested.genericName)
            val candGen = genericCoreTokens(candidateGeneric)
            if (reqGen.isNotEmpty() && candGen.isNotEmpty() && !genericOverlapOk(reqGen, candGen)) {
                return false
            }

            val reqKeys = strengthMatchKeys(requested.strength)
            val candKeys = strengthMatchKeys(candidateStrength)
            val reqExact = reqKeys.filterNot { it.startsWith("BASE:") }.toSet()
            val candExact = candKeys.filterNot { it.startsWith("BASE:") }.toSet()
            if (reqExact.isNotEmpty() && candExact.isNotEmpty()) {
                val exactMatch = reqExact.any { it in candExact }
                val baseMatch = reqKeys.filter { it.startsWith("BASE:") }.any { it in candKeys }
                if (!exactMatch && !baseMatch) return false
            }

            val reqFam = formFamily(requested.dosageForm)
            val candFam = formFamily(candidateForm)
            if (reqFam != "other" && candFam != "other" && reqFam != candFam) {
                return false
            }
            return true
        }

        val PRIORITY_COUNTER_GENERICS = listOf(
            "Montelukast",
            "Paracetamol",
            "Esomeprazole",
            "Omeprazole",
            "Pantoprazole",
            "Rabeprazole",
            "Fexofenadine",
            "Cetirizine",
            "Azithromycin",
            "Cefixime",
            "Ciprofloxacin",
            "Metronidazole",
            "Amoxicillin",
            "Metformin",
            "Losartan",
            "Amlodipine",
            "Atorvastatin",
            "Salbutamol",
            "Naproxen",
            "Aceclofenac",
            "Domperidone",
            "Ondansetron",
            "Levofloxacin",
            "Dexlansoprazole",
        )
    }
}

object MedExHtmlParser {

    private val searchRowRegex = Regex(
        """<div class="search-result-row">(.*?)</div>\s*</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val brandLinkRegex = Regex(
        """<a[^>]+href="(https://medex\.com\.bd/brands/\d+/[^"]+)"[^>]*>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val genericLinkRegex = Regex(
        """<a[^>]+href="(https://medex\.com\.bd/generics/\d+/[^"/]+)"[^>]*>(.*?)</a>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val altBrandsLinkRegex = Regex(
        """href="(https://medex\.com\.bd/generics/\d+/[^"]+/brand-names)"""",
        RegexOption.IGNORE_CASE,
    )
    private val brandRowRegex = Regex(
        """<tr class="brand-row"([^>]*)>(.*?)</tr>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val sectionBlockRegex = Regex(
        """<div\s+id="([a-z0-9_]+)">\s*<h[1-6][^>]*class="[^"]*ac-header[^"]*"[^>]*>.*?</h[1-6]>\s*</div>\s*<div[^>]*class="[^"]*ac-body[^"]*"[^>]*>(.*?)</div>\s*</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val h1BrandRegex = Regex(
        """<h1[^>]*class="[^"]*page-heading-1-l[^"]*"[^>]*>(.*?)</h1>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val subtitleRegex = Regex(
        """<small[^>]*class="[^"]*h1-subtitle[^"]*"[^>]*>(.*?)</small>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val divTitleRegex = Regex(
        """<div[^>]*title="(Generic Name|Strength|Manufactured by)"[^>]*>(.*?)</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val packageBlockRegex = Regex(
        """<div class="package-container[^"]*"[^>]*>(.*?)</div>\s*</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val packSizeInfoRegex = Regex(
        """<span class="pack-size-info"[^>]*>(.*?)</span>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val darRegex = Regex(
        """(?:DAR(?:\s*No\.?)?|MA\s*No\.?)\s*[:\-]?\s*([0-9]{2,4}-[0-9]{2,5}-[0-9]{2,5})""",
        RegexOption.IGNORE_CASE,
    )

    fun parseSearchResults(html: String): LiveSearchResultSet {
        val brands = ArrayList<LiveSearchBrandHit>()
        val generics = LinkedHashMap<String, String>()

        val rowStartRegex = Regex("""<div[^>]*class="[^"]*search-result-row[^"]*"[^>]*>""", RegexOption.IGNORE_CASE)
        val rowStarts = rowStartRegex.findAll(html).map { it.range.first }.toList()
        val blocks = if (rowStarts.isNotEmpty()) {
            rowStarts.mapIndexed { idx, start ->
                val end = rowStarts.getOrElse(idx + 1) { html.length }
                html.substring(start, end)
            }
        } else {
            emptyList()
        }

        val scanBlocks = blocks.ifEmpty { emptyList() }
        for (block in scanBlocks) {
            val gMatch = genericLinkRegex.find(block)
            if (gMatch != null) {
                val gUrl = gMatch.groupValues[1].trim()
                val gName = stripTags(gMatch.groupValues[2])
                if (gUrl.isNotBlank() && gName.isNotBlank()) {
                    generics[gUrl] = gName
                }
            }

            brandLinkRegex.findAll(block).forEach { bMatch ->
                val bUrl = bMatch.groupValues[1].trim()
                val titleRaw = stripTags(bMatch.groupValues[2])
                val pText = Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                    .find(block)?.groupValues?.get(1)?.let(::stripTags).orEmpty()

                val (parsedName, parsedStrength, parsedForm) = parseBrandHeadline(titleRaw)
                val genericInItalics = Regex("""<i>\(([^)]+)\)</i>""", RegexOption.IGNORE_CASE)
                    .find(block)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
                val company = Regex("""manufactured by\s+(.+?)\.?$""", RegexOption.IGNORE_CASE)
                    .find(pText)?.groupValues?.get(1)?.trim().orEmpty()

                if (parsedName.isNotBlank()) {
                    brands.add(
                        LiveSearchBrandHit(
                            url = bUrl,
                            brandName = parsedName,
                            strength = parsedStrength,
                            dosageForm = parsedForm,
                            genericName = genericInItalics,
                            manufacturer = company,
                        ),
                    )
                }
            }
        }

        // Fallback if MedEx changed its wrapper class name: scan ALL brand links in the document, never just the first.
        if (brands.isEmpty()) {
            brandLinkRegex.findAll(html).forEach { bMatch ->
                val bUrl = bMatch.groupValues[1].trim()
                val titleRaw = stripTags(bMatch.groupValues[2])
                val (parsedName, parsedStrength, parsedForm) = parseBrandHeadline(titleRaw)
                if (parsedName.isNotBlank()) {
                    brands.add(
                        LiveSearchBrandHit(
                            url = bUrl,
                            brandName = parsedName,
                            strength = parsedStrength,
                            dosageForm = parsedForm,
                            genericName = "",
                            manufacturer = "",
                        ),
                    )
                }
            }
        }

        if (generics.isEmpty()) {
            genericLinkRegex.findAll(html).forEach { m ->
                val url = m.groupValues[1].trim()
                val name = stripTags(m.groupValues[2])
                if (name.isNotBlank()) generics.putIfAbsent(url, name)
            }
        }

        return LiveSearchResultSet(
            brands = brands.distinctBy { it.url },
            genericUrls = generics.entries.map { it.key to it.value },
        )
    }

    fun parseBrandDetailPage(html: String, sourceUrl: String): LiveParsedBrandPage? {
        val h1Raw = h1BrandRegex.find(html)?.groupValues?.get(1) ?: return null
        val dosageForm = subtitleRegex.find(h1Raw)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
        val brandName = stripTags(h1Raw.replace(subtitleRegex, ""))
        if (brandName.isBlank()) return null

        var genericName = ""
        var genericUrl = ""
        var strength = ""
        var manufacturer = ""

        divTitleRegex.findAll(html).forEach { match ->
            val attrTitle = match.groupValues[1]
            val innerHtml = match.groupValues[2]
            when {
                attrTitle.equals("Generic Name", ignoreCase = true) -> {
                    val gLink = genericLinkRegex.find(innerHtml)
                    if (gLink != null) {
                        val url = gLink.groupValues[1].trim()
                        val name = stripTags(gLink.groupValues[2])
                        if (url.isNotBlank()) genericUrl = url
                        if (name.isNotBlank()) genericName = name
                    } else {
                        val name = stripTags(innerHtml)
                        if (name.isNotBlank()) genericName = name
                    }
                }
                attrTitle.equals("Strength", ignoreCase = true) -> {
                    val parsedStr = stripTags(innerHtml)
                    if (parsedStr.isNotBlank()) strength = parsedStr
                }
                attrTitle.equals("Manufactured by", ignoreCase = true) -> {
                    val parsedCo = stripTags(innerHtml)
                    if (parsedCo.isNotBlank()) manufacturer = parsedCo
                }
            }
        }

        if (genericUrl.isBlank()) {
            val gFallback = genericLinkRegex.find(html)
            if (gFallback != null) {
                genericUrl = gFallback.groupValues[1].trim()
                if (genericName.isBlank()) genericName = stripTags(gFallback.groupValues[2])
            }
        }

        val altBrandsUrl = altBrandsLinkRegex.find(html)?.groupValues?.get(1)?.trim().orEmpty()
        val (unitPrice, packInfo) = parsePricingBlock(html)
        val dar = darRegex.find(html)?.groupValues?.get(1)?.trim()

        return buildMonographPage(
            html = html,
            sourceUrl = sourceUrl,
            brandName = brandName,
            dosageForm = dosageForm,
            strength = strength,
            genericName = genericName,
            genericUrl = genericUrl,
            altBrandsUrl = altBrandsUrl,
            manufacturer = manufacturer,
            unitPrice = unitPrice,
            packInfo = packInfo,
            dar = dar,
        )
    }

    fun parseGenericPage(html: String, genericUrl: String): LiveParsedBrandPage? {
        val h1Raw = h1BrandRegex.find(html)?.groupValues?.get(1) ?: return null
        val genericName = stripTags(h1Raw.replace(subtitleRegex, ""))
        if (genericName.isBlank()) return null
        val altBrandsUrl = altBrandsLinkRegex.find(html)?.groupValues?.get(1)?.trim()
            ?: "${genericUrl.trimEnd('/')}/brand-names"

        return buildMonographPage(
            html = html,
            sourceUrl = genericUrl,
            brandName = "",
            dosageForm = "",
            strength = "",
            genericName = genericName,
            genericUrl = genericUrl,
            altBrandsUrl = altBrandsUrl,
            manufacturer = "",
            unitPrice = null,
            packInfo = null,
            dar = null,
        )
    }

    fun parseAlternateBrandsPage(html: String): List<LiveAlternateBrandRow> {
        val out = ArrayList<LiveAlternateBrandRow>()
        val tdRegex = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val inlineFormSpanRegex = Regex(
            """<span[^>]*class="[^"]*inline-dosage-form[^"]*"[^>]*>.*?</span>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val inlineFormContentRegex = Regex(
            """<span[^>]*class="[^"]*inline-dosage-form[^"]*"[^>]*>(.*?)</span>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val topBlockRegex = Regex(
            """class="[^"]*data-row-top[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val strengthBlockRegex = Regex(
            """class="[^"]*data-row-strength[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val companySpanRegex = Regex(
            """<span[^>]*class="[^"]*data-row-company[^"]*"[^>]*>(.*?)</span>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val companyDivRegex = Regex(
            """class="[^"]*data-row-company[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val dosageImgAltRegex = Regex(
            """<img[^>]*class="[^"]*dosage-icon[^"]*"[^>]*\balt=['"]([^'"]+)['"]""",
            RegexOption.IGNORE_CASE,
        )

        brandRowRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]

            val rawUrl = extractAttr(attrs, "data-href").trim()
            val brandUrl = when {
                rawUrl.startsWith("http://medex.com.bd", ignoreCase = true) -> "https://" + rawUrl.substring(7)
                rawUrl.startsWith("/") -> "${LiveMedicineCatalogClient.MEDEX_BASE}$rawUrl"
                else -> rawUrl
            }
            val brandNameAttr = decodeHtmlEntities(extractAttr(attrs, "data-name")).trim()
            val strengthAttr = decodeHtmlEntities(extractAttr(attrs, "data-strength")).trim()
            val dataPriceRaw = decodeHtmlEntities(extractAttr(attrs, "data-price")).trim()
            val cells = tdRegex.findAll(body).map { it.groupValues[1] }.toList()

            val topHtml = topBlockRegex.find(body)?.groupValues?.get(1).orEmpty()
            val mobileForm = inlineFormContentRegex.find(topHtml.ifBlank { body })
                ?.groupValues?.get(1)?.let(::stripTags).orEmpty()
                .ifBlank {
                    dosageImgAltRegex.find(body)?.groupValues?.get(1)?.let(::decodeHtmlEntities)?.trim().orEmpty()
                }
            val mobileBrand = topHtml.takeIf { it.isNotBlank() }
                ?.replace(inlineFormSpanRegex, "")
                ?.let(::stripTags)
                .orEmpty()
            val mobileStrength = strengthBlockRegex.find(body)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
            val mobileCompany = companySpanRegex.find(body)?.groupValues?.get(1)?.let(::stripTags)
                ?: companyDivRegex.find(body)?.groupValues?.get(1)?.let(::stripTags)
                ?: ""

            val isDesktopTable = cells.size >= 4
            val brandName = brandNameAttr
                .ifBlank { if (isDesktopTable) cells[0].let(::stripTags) else mobileBrand }
                .ifBlank { cells.firstOrNull()?.let(::stripTags).orEmpty() }
            val form = (if (isDesktopTable) cells[1].let(::stripTags) else "").ifBlank { mobileForm }
            val strength = strengthAttr
                .ifBlank { if (isDesktopTable) cells[2].let(::stripTags) else mobileStrength }
                .ifBlank { mobileStrength }
            val company = (if (isDesktopTable) cells[3].let(::stripTags) else "").ifBlank { mobileCompany }
            val priceCellHtml = if (isDesktopTable) cells.getOrNull(4).orEmpty().ifBlank { body } else body

            val (parsedUnitPrice, packInfo) = parsePricingBlock(priceCellHtml)
            val fallbackPrice = parsedUnitPrice ?: dataPriceRaw
                .replace(",", "")
                .toDoubleOrNull()
                ?.takeIf { it > 0.0 }
                ?.let { String.format(Locale.US, "৳%.2f/pc", it) }

            if (brandName.isNotBlank()) {
                out.add(
                    LiveAlternateBrandRow(
                        url = brandUrl,
                        brandName = brandName,
                        dosageForm = form,
                        strength = strength,
                        company = company,
                        unitPriceDisplay = fallbackPrice.orEmpty(),
                        packInfo = packInfo,
                    ),
                )
            }
        }
        return out
    }

    fun parseGenericIndexHtml(html: String): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        val cardRegex = Regex(
            """<a[^>]+href="(https?://medex\.com\.bd/generics/\d+/[^"/]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        cardRegex.findAll(html).forEach { m ->
            val rawUrl = m.groupValues[1].trim()
            val url = if (rawUrl.startsWith("http://", ignoreCase = true)) "https://" + rawUrl.substring(7) else rawUrl
            val inner = m.groupValues[2]
            val titleMatch = Regex("""class="[^"]*data-row-top[^"]*"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(inner)?.groupValues?.get(1)
            val name = stripTags(titleMatch ?: inner)
            if (url.isNotBlank() && name.isNotBlank()) {
                out.putIfAbsent(url, name)
            }
        }
        return out.entries.map { it.key to it.value }
    }

    fun parseBrandCardsHtml(html: String): List<LiveSearchBrandHit> {
        val out = ArrayList<LiveSearchBrandHit>()
        val cardRegex = Regex(
            """<a[^>]+href="(https?://medex\.com\.bd/brands/\d+/[^"]+)"[^>]*class="[^"]*hoverable-block[^"]*"[^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        cardRegex.findAll(html).forEach { m ->
            val rawUrl = m.groupValues[1].trim()
            val url = if (rawUrl.startsWith("http://", ignoreCase = true)) "https://" + rawUrl.substring(7) else rawUrl
            val body = m.groupValues[2]
            val topRaw = Regex("""data-row-top[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(body)?.groupValues?.get(1) ?: return@forEach
            val form = Regex("""<span[^>]*class="[^"]*inline-dosage-form[^"]*"[^>]*>(.*?)</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(topRaw)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
            val brandName = stripTags(
                topRaw.replace(
                    Regex("""<span[^>]*class="[^"]*inline-dosage-form[^"]*"[^>]*>.*?</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)),
                    "",
                ),
            )
            val strength = Regex("""data-row-strength[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(body)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
            val generic = Regex("""data-row-generic[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(body)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
            val company = Regex("""data-row-company[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(body)?.groupValues?.get(1)?.let(::stripTags).orEmpty()
            if (brandName.isNotBlank()) {
                out.add(
                    LiveSearchBrandHit(
                        url = url,
                        brandName = brandName,
                        strength = strength,
                        dosageForm = form,
                        genericName = generic,
                        manufacturer = company,
                    ),
                )
            }
        }
        return out
    }

    private fun buildMonographPage(
        html: String,
        sourceUrl: String,
        brandName: String,
        dosageForm: String,
        strength: String,
        genericName: String,
        genericUrl: String,
        altBrandsUrl: String,
        manufacturer: String,
        unitPrice: String?,
        packInfo: String?,
        dar: String?,
    ): LiveParsedBrandPage {
        val sections = LinkedHashMap<String, String>()
        val rawSections = LinkedHashMap<String, String>()
        sectionBlockRegex.findAll(html).forEach { m ->
            val id = m.groupValues[1].lowercase(Locale.ROOT)
            val rawBody = m.groupValues[2]
            rawSections[id] = rawBody
            sections[id] = htmlBodyToStructuredText(rawBody)
        }

        val indicationText = sections["indications"].orEmpty()
        val uses = extractIndicationBullets(rawSections["indications"].orEmpty(), indicationText)
        val rawDose = sections["dosage"].orEmpty()
        val (adultDose, childDose) = splitLiveDosage(rawDose)

        return LiveParsedBrandPage(
            sourceUrl = sourceUrl,
            brandName = brandName,
            dosageForm = dosageForm,
            strength = strength,
            genericName = genericName,
            genericUrl = genericUrl,
            alternateBrandsUrl = altBrandsUrl,
            manufacturer = manufacturer,
            unitPriceDisplay = unitPrice,
            packInfo = packInfo,
            dar = dar,
            therapeuticClass = sections["drug_classes"].orEmpty(),
            indications = uses,
            adultDose = adultDose,
            childDose = childDose,
            rawDoseText = rawDose,
            modeOfAction = sections["mode_of_action"]?.takeIf { it.isNotBlank() },
            interaction = sections["interaction"]?.takeIf { it.isNotBlank() },
            contraindications = sections["contraindications"]?.takeIf { it.isNotBlank() },
            precautions = sections["precautions"]?.takeIf { it.isNotBlank() },
            sideEffects = sections["side_effects"]?.takeIf { it.isNotBlank() },
            pregnancyCategory = sections["pregnancy_cat"]?.takeIf { it.isNotBlank() },
            overdoseEffects = sections["overdose_effects"]?.takeIf { it.isNotBlank() },
            storageConditions = sections["storage_conditions"]?.takeIf { it.isNotBlank() },
        )
    }

    internal fun parsePricingBlock(htmlFragment: String): Pair<String?, String?> {
        val wrapperStart = htmlFragment.indexOf("packages-wrapper")
        val blockHtml = if (wrapperStart >= 0) {
            val endIdx = htmlFragment.indexOf("margin-tb-10", startIndex = wrapperStart)
                .takeIf { it > wrapperStart }
                ?: htmlFragment.indexOf("brand-extra", startIndex = wrapperStart)
                    .takeIf { it > wrapperStart }
                ?: (wrapperStart + 1200).coerceAtMost(htmlFragment.length)
            htmlFragment.substring(wrapperStart, endIdx)
        } else {
            val pkgStart = htmlFragment.indexOf("package-container")
            if (pkgStart >= 0) {
                htmlFragment.substring(pkgStart, (pkgStart + 800).coerceAtMost(htmlFragment.length))
            } else {
                htmlFragment
            }
        }

        val rawPackInfo = packSizeInfoRegex.find(blockHtml)?.groupValues?.get(1)
            ?.let(::stripTags)
            ?.takeIf { it.isNotBlank() }
        val normalizedPackInfo = normalizePackInfo(rawPackInfo)

        val cleanedBlock = blockHtml
            .replace(packSizeInfoRegex, " ")
            .replace(Regex("""<div>\s*<span[^>]*>\s*Strip\s*Price.*?</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        val text = stripTags(cleanedBlock)

        val unitMatch = Regex(
            """Unit\s*Price\s*:\s*৳\s*([0-9,]+(?:\.\d+)?)""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (unitMatch != null) {
            val amount = unitMatch.groupValues[1].replace(",", "").toDoubleOrNull()
            if (amount != null && amount > 0.0) {
                val formatted = String.format(Locale.US, "৳%.2f/pc", amount)
                return formatted to normalizedPackInfo
            }
        }

        val containerPriceMatch = Regex(
            """([^:\n]{2,36}?)\s*:\s*৳\s*([0-9,]+(?:\.\d+)?)""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (containerPriceMatch != null) {
            val label = containerPriceMatch.groupValues[1].trim()
            val amount = containerPriceMatch.groupValues[2].replace(",", "").toDoubleOrNull()
            if (amount != null && amount > 0.0) {
                val priceFormatted = String.format(Locale.US, "৳%.2f", amount)
                val extraPack = if (label.isNotBlank() && !label.contains("Price", ignoreCase = true)) {
                    "($label: $priceFormatted)"
                } else {
                    null
                }
                return priceFormatted to (normalizedPackInfo ?: extraPack)
            }
        }

        val takaMatch = Regex("""৳\s*([0-9,]+(?:\.\d+)?)""").find(text)
        if (takaMatch != null) {
            val amount = takaMatch.groupValues[1].replace(",", "").toDoubleOrNull()
            if (amount != null && amount > 0.0) {
                return String.format(Locale.US, "৳%.2f", amount) to normalizedPackInfo
            }
        }

        return null to normalizedPackInfo
    }

    private fun normalizePackInfo(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val multiMatch = Regex(
            """(\d+)\s*[x×]\s*(\d+)\s*:\s*৳?\s*([0-9,]+(?:\.\d+)?)""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (multiMatch != null) {
            val packs = multiMatch.groupValues[1].toIntOrNull()
            val perPack = multiMatch.groupValues[2].toIntOrNull()
            val price = multiMatch.groupValues[3]
            if (packs != null && perPack != null && packs > 0 && perPack > 0) {
                val totalUnits = packs * perPack
                return "(${totalUnits}'s pack: ৳ $price)"
            }
        }
        return text
    }

    private fun parseBrandHeadline(raw: String): Triple<String, String, String> {
        var text = raw.trim()
        var form = ""

        val trailingFormMatch = Regex("""\(([^)]+)\)\s*$""").find(text)
        if (trailingFormMatch != null) {
            form = trailingFormMatch.groupValues[1].trim()
            text = text.substring(0, trailingFormMatch.range.first).trim()
        } else {
            val inlineFormMatch = Regex("""\(([^)]+)\)""").find(text)
            if (inlineFormMatch != null) {
                form = inlineFormMatch.groupValues[1].trim()
                text = text.removeRange(inlineFormMatch.range).replace(Regex("""\s+"""), " ").trim()
            } else {
                val suffixFormMatch = Regex(
                    """\s+(Film\s*Coated\s*Tablet|Chewable\s*Tablet|Dispersible\s*Tablet|Effervescent\s*Tablet|Sustained\s*Release\s*Tablet|Extended\s*Release\s*Tablet|Modified\s*Release\s*Tablet|Enteric\s*Coated\s*Tablet|Delayed\s*Release\s*Tablet|Gastro\s*Resistant\s*Tablet|MUPS\s*Tablet|XR\s*Tablet|ER\s*Tablet|SR\s*Tablet|CR\s*Tablet|DR\s*Tablet|MR\s*Tablet|DT\s*Tablet|PR\s*Tablet|ODT|IV\s*Injection|IM\s*Injection|Oral\s*Suspension|Oral\s*Solution|Eye\s*Drops|Ear\s*Drops|Nasal\s*Drops|Nasal\s*Spray|Pediatric\s*Drops|Paediatric\s*Drops|Dry\s*Syrup|Tablet|Capsule|Syrup|Suspension|Injection|Drops|Cream|Ointment|Gel|Inhaler|Suppository|Powder|Solution|Spray|Lotion|Sachet)\s*$""",
                    RegexOption.IGNORE_CASE,
                ).find(text)
                if (suffixFormMatch != null) {
                    form = suffixFormMatch.groupValues[1].trim()
                    text = text.substring(0, suffixFormMatch.range.first).trim()
                }
            }
        }

        val strengthMatch = Regex(
            """\s+(\d+(?:\.\d+)?(?:\s*\+\s*\d+(?:\.\d+)?)*\s*(?:mg/ml|mg/5\s*ml|mcg/puff|mcg|mg|gm|g|ml|%|IU|iu)(?:/\d*\s*(?:ml|g|puff))?)\s*$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        val strength = strengthMatch?.groupValues?.get(1)?.trim().orEmpty()
        val name = if (strengthMatch != null) {
            text.substring(0, strengthMatch.range.first).trim()
        } else {
            text
        }
        return Triple(name, strength, form)
    }

    private fun extractIndicationBullets(rawHtml: String, fallbackText: String): List<String> {
        val liBullets = Regex("""<li[^>]*>(.*?)</li>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(rawHtml)
            .map { stripTags(it.groupValues[1]).trim() }
            .filter { it.length >= 4 }
            .toList()
        if (liBullets.isNotEmpty()) return liBullets.take(8)

        val parts = fallbackText
            .split(Regex("""\n+|;|•"""))
            .map { it.trim().trimEnd('.', ',') }
            .filter { it.length >= 4 }
        return if (parts.isNotEmpty()) parts.take(8) else listOfNotNull(fallbackText.takeIf { it.isNotBlank() })
    }

    private fun splitLiveDosage(doseText: String): Pair<DosageSection, DosageSection> {
        val cleaned = doseText.trim()
        if (cleaned.isEmpty()) {
            return DosageSection(
                isAvailable = true,
                summary = "Verify adult dosage with prescribing physician.",
            ) to DosageSection(
                isAvailable = false,
                summary = "Not recommended / Consult a physician for pediatric dosing.",
            )
        }
        val lines = cleaned.split(Regex("""\n+""")).map { it.trim() }.filter { it.isNotEmpty() }
        val childRegex = Regex(
            """\b(child|children|pediatric|paediatric|infant|neonat|baby|months? of age|years? of age|under \d+)\b""",
            RegexOption.IGNORE_CASE,
        )
        val adultLines = ArrayList<String>()
        val childLines = ArrayList<String>()
        for (line in lines) {
            if (childRegex.containsMatchIn(line)) {
                childLines.add(line)
            } else {
                adultLines.add(line)
            }
        }
        val adultSummary = adultLines.joinToString("\n").ifBlank { cleaned }
        val childSection = if (childLines.isNotEmpty()) {
            DosageSection(
                isAvailable = true,
                summary = childLines.joinToString("\n"),
                note = "Verify weight-based pediatric dosing with a physician.",
            )
        } else {
            DosageSection(
                isAvailable = false,
                summary = "Not recommended / Consult a physician for pediatric dosing.",
            )
        }
        return DosageSection(isAvailable = true, summary = adultSummary) to childSection
    }

    private fun extractAttr(attrs: String, attrName: String): String {
        val m = Regex("""$attrName="([^"]*)"""", RegexOption.IGNORE_CASE).find(attrs)
        return m?.groupValues?.get(1).orEmpty()
    }

    internal fun stripTags(html: String): String {
        val noTags = html
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<[^>]+>"""), " ")
        return decodeHtmlEntities(noTags).replace(Regex("""\s+"""), " ").trim()
    }

    internal fun htmlBodyToStructuredText(html: String): String {
        var working = html
            .replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</li>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE), "• ")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
        working = decodeHtmlEntities(working)
        return working
            .lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    internal fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&deg;", "°")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&ge;", "≥")
            .replace("&le;", "≤")
            .replace("&plusmn;", "±")
            .replace("&times;", "×")
            .replace("&#2547;", "৳")
            .replace(Regex("""&#(\d+);""")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
    }
}
