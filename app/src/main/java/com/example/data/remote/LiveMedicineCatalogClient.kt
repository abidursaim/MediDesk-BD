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
    val modeOfAction: String?,
    val interaction: String?,
    val contraindications: String?,
    val precautions: String?,
    val sideEffects: String?,
    val pregnancyCategory: String?,
    val overdoseEffects: String?,
    val storageConditions: String?,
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
                ?: return@withContext LiveFetchResult.Failure("Unable to reach online medicine index.")
            val parsed = MedExHtmlParser.parseSearchResults(searchHtml)
            val variants = parsed.brands.map { hit ->
                VariantSuggestion(
                    brandName = hit.brandName,
                    genericName = hit.genericName,
                    strength = hit.strength,
                    dosageForm = hit.dosageForm,
                    manufacturer = hit.manufacturer,
                )
            }
            LiveFetchResult.Success(variants)
        }

    suspend fun fetchLiveMedicineDetail(
        variant: VariantSuggestion,
    ): LiveFetchResult<LiveMedicineFetchBundle> = withContext(Dispatchers.IO) {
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
                fallbackGenericUrl = results.genericUrls.firstOrNull { (_, gName) ->
                    normalizeBrandToken(gName) == normalizeBrandToken(variant.genericName) ||
                        gName.contains(variant.genericName, ignoreCase = true)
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

        val targetUrl = bestBrandUrl
            ?: return@withContext LiveFetchResult.Failure(
                "No exact live listing matched ${variant.brandName} ${variant.strength}.",
            )

        val brandHtml = fetchHtml(targetUrl)
            ?: return@withContext LiveFetchResult.Failure("Failed to download live brand details.")
        val brandPage = MedExHtmlParser.parseBrandDetailPage(brandHtml, targetUrl)
            ?: return@withContext LiveFetchResult.Failure("Could not parse live medicine page.")

        // Guard: never replace the currently viewed medicine with a different brand/strength/form page.
        if (!isSameMedicineMatch(
                requested = variant,
                candidateBrand = brandPage.brandName,
                candidateStrength = brandPage.strength,
                candidateForm = brandPage.dosageForm,
            )
        ) {
            return@withContext LiveFetchResult.Failure(
                "Live page (${brandPage.brandName} ${brandPage.strength}) did not match ${variant.brandName} ${variant.strength}.",
            )
        }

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
                            company = brandPage.manufacturer,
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

        LiveFetchResult.Success(
            LiveMedicineFetchBundle(
                detail = detail,
                rawIndicationText = brandPage.indications.joinToString("\n"),
                rawDoseText = brandPage.rawDoseText,
                syncedBrands = allAltRows,
            ),
        )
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

    private fun fetchHtml(url: String): String? {
        if (!url.startsWith("https://medex.com.bd/")) return null
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", USER_AGENT)
            .addHeader("Accept", "text/html,application/xhtml+xml")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                res.body?.string()
            }
        }.getOrNull()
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
    ): List<AlternativeBrand> {
        val targetStrNorm = targetStrength.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "")
        val targetFormNorm = targetForm.trim().lowercase(Locale.ROOT)

        val matched = allBrands.filter { row ->
            val rowStrNorm = row.strength.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "")
            val rowFormNorm = row.dosageForm.trim().lowercase(Locale.ROOT)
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
            AlternativeBrand(
                brandName = row.brandName,
                strengthAndForm = listOf(row.strength, row.dosageForm)
                    .filter { it.isNotBlank() }
                    .joinToString(" "),
                company = row.company,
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
        private const val MEDEX_BASE = "https://medex.com.bd"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        internal fun normalizeBrandToken(raw: String): String =
            raw.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9+]+"""), " ")
                .trim()

        internal fun normalizeStrengthToken(raw: String): String =
            raw.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("""\s+"""), "")
                .replace("gm", "g")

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
        ): Boolean {
            val reqBrand = normalizeBrandToken(requested.brandName)
            val candBrand = normalizeBrandToken(candidateBrand)
            if (reqBrand.isEmpty() || candBrand.isEmpty()) return false
            if (reqBrand != candBrand) return false

            val reqStr = normalizeStrengthToken(requested.strength)
            val candStr = normalizeStrengthToken(candidateStrength)
            if (reqStr.isNotEmpty() && candStr.isNotEmpty() && reqStr != candStr) {
                return false
            }

            val reqForm = normalizeFormToken(requested.dosageForm)
            val candForm = normalizeFormToken(candidateForm)
            if (reqForm.isNotEmpty() && candForm.isNotEmpty() &&
                reqForm != candForm &&
                !candForm.contains(reqForm) &&
                !reqForm.contains(candForm)
            ) {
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
        brandRowRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]

            val brandUrl = extractAttr(attrs, "data-href").trim()
            val brandNameAttr = decodeHtmlEntities(extractAttr(attrs, "data-name")).trim()
            val strengthAttr = decodeHtmlEntities(extractAttr(attrs, "data-strength")).trim()
            val cells = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .findAll(body)
                .map { it.groupValues[1] }
                .toList()

            val brandName = brandNameAttr.ifBlank { cells.getOrNull(0)?.let(::stripTags).orEmpty() }
            val form = cells.getOrNull(1)?.let(::stripTags).orEmpty()
            val strength = strengthAttr.ifBlank { cells.getOrNull(2)?.let(::stripTags).orEmpty() }
            val company = cells.getOrNull(3)?.let(::stripTags).orEmpty()
            val priceCellHtml = cells.getOrNull(4).orEmpty()
            val (unitPrice, packInfo) = parsePricingBlock(priceCellHtml)

            if (brandName.isNotBlank()) {
                out.add(
                    LiveAlternateBrandRow(
                        url = brandUrl,
                        brandName = brandName,
                        dosageForm = form,
                        strength = strength,
                        company = company,
                        unitPriceDisplay = unitPrice.orEmpty(),
                        packInfo = packInfo,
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
