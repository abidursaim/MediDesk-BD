package com.example.data.remote

import com.example.data.model.AlternativeBrand
import com.example.data.model.DosageSection
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.VariantSuggestion
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class MedEasyListingItem(
    val slug: String,
    val url: String,
    val brandName: String,
    val genericName: String,
    val strength: String,
    val dosageForm: String,
    val manufacturer: String,
    val unitPriceDisplay: String,
    val packInfo: String?,
)

object MedEasyJsonParser {

    private val nextDataRegex = Regex(
        """<script\s+id="__NEXT_DATA__"\s+type="application/json"[^>]*>(.*?)</script>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )

    fun extractNextDataJson(html: String): JSONObject? {
        val raw = nextDataRegex.find(html)?.groupValues?.get(1)?.trim() ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun parseMedicineDetailPage(
        html: String,
        sourceUrl: String,
        requested: VariantSuggestion? = null,
    ): LiveMedicineFetchBundle? {
        val root = extractNextDataJson(html) ?: return null
        val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return null
        val info = pageProps.optJSONObject("productInfo") ?: return null
        val detailsObj = pageProps.optJSONObject("productDetails")
        val medDetails = detailsObj?.optJSONObject("medicine_details")

        val brandName = info.optString("medicine_name").ifBlank { info.optString("name") }.trim()
        if (brandName.isBlank()) return null

        val strength = info.optString("strength").trim()
        val form = info.optString("category_name").ifBlank {
            info.optString("dosage_form").ifBlank { requested?.dosageForm.orEmpty() }
        }.trim()
        val genericName = info.optString("generic_name").ifBlank { requested?.genericName.orEmpty() }.trim()
        val manufacturer = info.optString("manufacturer_name").trim()

        if (requested != null && !LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = requested,
                candidateBrand = brandName,
                candidateStrength = strength,
                candidateForm = form,
            )
        ) {
            return null
        }

        val (unitPriceStr, packInfoStr) = extractMedEasyPricing(info)

        val indicationsHtml = medDetails?.optString("indication").orEmpty()
        val dosageHtml = medDetails?.optString("adult_dose").orEmpty()
            .ifBlank { medDetails?.optString("dosage").orEmpty() }
        val childDoseHtml = medDetails?.optString("child_dose").orEmpty()
        val renalDoseHtml = medDetails?.optString("renal_dose").orEmpty()
        val modeOfAction = cleanSection(medDetails?.optString("pharmacology").orEmpty())
        val interaction = cleanSection(medDetails?.optString("interaction").orEmpty())
        val contraindications = cleanSection(medDetails?.optString("contraindications").orEmpty())
        val precautions = cleanSection(medDetails?.optString("precautions").orEmpty())
        val sideEffects = cleanSection(medDetails?.optString("side_effects").orEmpty())
        val pregnancy = cleanSection(medDetails?.optString("pregnancy_and_lactation").orEmpty())
        val overdose = cleanSection(medDetails?.optString("overdose_effects").orEmpty())
        val storage = cleanSection(medDetails?.optString("storage_conditions").orEmpty())
        val drugClass = cleanSection(medDetails?.optString("therapeutic_class").orEmpty())

        val indText = cleanSection(indicationsHtml).orEmpty()
        val uses = indText.split(Regex("""\n+|•"""))
            .map { it.trim().trimEnd('.', ',') }
            .filter { it.length >= 4 }
            .take(8)

        val adultCombined = buildString {
            cleanSection(dosageHtml)?.let { append(it) }
            cleanSection(renalDoseHtml)?.let {
                if (isNotEmpty()) append("\n\n")
                append("Renal dose: $it")
            }
        }
        val childClean = cleanSection(childDoseHtml)
        val rawDoseText = buildString {
            if (adultCombined.isNotBlank()) append(adultCombined)
            if (!childClean.isNullOrBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("Child dose: $childClean")
            }
        }

        val now = System.currentTimeMillis()
        val altRows = unitPriceStr?.let {
            listOf(
                LiveAlternateBrandRow(
                    url = sourceUrl,
                    brandName = brandName,
                    dosageForm = form,
                    strength = strength,
                    company = manufacturer,
                    unitPriceDisplay = it,
                    packInfo = packInfoStr,
                ),
            )
        }.orEmpty()

        val detail = MedicineDetailPayload(
            searchedBrand = brandName,
            genericName = genericName,
            strength = strength,
            dosageForm = form,
            therapeuticClass = drugClass.orEmpty(),
            alternatives = altRows.map { row ->
                AlternativeBrand(
                    brandName = row.brandName,
                    strengthAndForm = listOf(row.strength, row.dosageForm).filter { it.isNotBlank() }.joinToString(" "),
                    company = row.company,
                    approxMrpBdt = row.unitPriceDisplay,
                    packInfo = row.packInfo,
                    priceUncertain = false,
                    dar = requested?.dar,
                )
            },
            uses = uses,
            adultDose = DosageSection(
                isAvailable = adultCombined.isNotBlank(),
                summary = adultCombined.ifBlank { "Verify adult dosage with prescribing physician." },
            ),
            childDose = DosageSection(
                isAvailable = !childClean.isNullOrBlank(),
                summary = childClean ?: "Not recommended / Consult a physician for pediatric dosing.",
            ),
            dataNote = "Live online data (MedEasy BD)",
            dar = requested?.dar,
            pregnancyCategory = pregnancy,
            sideEffects = sideEffects,
            contraindications = contraindications,
            approxMrpBdt = unitPriceStr,
            packInfo = packInfoStr,
            manufacturer = manufacturer.takeIf { it.isNotBlank() },
            interaction = interaction,
            modeOfAction = modeOfAction,
            precautions = precautions,
            overdoseEffects = overdose,
            storageConditions = storage,
            lastOnlineUpdatedAt = now,
            liveSourceUrl = sourceUrl,
        )

        return LiveMedicineFetchBundle(
            detail = detail,
            rawIndicationText = indText,
            rawDoseText = rawDoseText,
            syncedBrands = altRows,
        )
    }

    fun parseListingPage(html: String): List<MedEasyListingItem> {
        val root = extractNextDataJson(html) ?: return emptyList()
        val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return emptyList()
        val products = pageProps.optJSONArray("medicines")
            ?: pageProps.optJSONArray("products")
            ?: pageProps.optJSONObject("data")?.optJSONArray("medicines")
            ?: pageProps.optJSONObject("data")?.optJSONArray("products")
            ?: return emptyList()

        val out = ArrayList<MedEasyListingItem>(products.length())
        for (i in 0 until products.length()) {
            val obj = products.optJSONObject(i) ?: continue
            val slug = obj.optString("slug").trim()
            val name = obj.optString("medicine_name").ifBlank { obj.optString("name") }.trim()
            if (name.isBlank() || slug.isBlank()) continue
            val (priceStr, packStr) = extractMedEasyPricing(obj)
            out.add(
                MedEasyListingItem(
                    slug = slug,
                    url = "${LiveMedicineCatalogClient.MEDEASY_BASE}/medicines/$slug",
                    brandName = name,
                    genericName = obj.optString("generic_name").trim(),
                    strength = obj.optString("strength").trim(),
                    dosageForm = obj.optString("category_name")
                        .ifBlank { obj.optString("dosage_form") }.trim(),
                    manufacturer = obj.optString("manufacturer_name").trim(),
                    unitPriceDisplay = priceStr.orEmpty(),
                    packInfo = packStr,
                ),
            )
        }
        return out
    }

    internal fun extractMedEasyPricing(obj: JSONObject): Pair<String?, String?> {
        val unitPrices = obj.optJSONArray("unit_prices")
        var unitPriceVal: Double? = null
        var packInfo: String? = null
        if (unitPrices != null && unitPrices.length() > 0) {
            // Prefer smallest unit entry (e.g., 1 piece / strip)
            var bestQty = Int.MAX_VALUE
            for (i in 0 until unitPrices.length()) {
                val up = unitPrices.optJSONObject(i) ?: continue
                val price = up.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: continue
                val unit = up.optString("unit").trim()
                val size = up.optInt("unit_size", 0).takeIf { it > 0 }
                    ?: Regex("""(\d+)""").find(unit)?.groupValues?.get(1)?.toIntOrNull()
                    ?: 1
                if (size < bestQty) {
                    bestQty = size
                    unitPriceVal = price / size
                }
                if (packInfo == null && unit.isNotBlank()) {
                    packInfo = String.format(Locale.US, "%s: ৳ %.2f", unit, price)
                }
            }
        }
        if (unitPriceVal == null) {
            val single = obj.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                ?: obj.optDouble("mrp", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            if (single != null) unitPriceVal = single
        }
        val formatted = unitPriceVal?.let {
            String.format(Locale.US, "৳%.2f/pc", it)
        }
        return formatted to packInfo
    }

    private fun cleanSection(raw: String): String? {
        if (raw.isBlank()) return null
        val text = MedExHtmlParser.htmlBodyToStructuredText(raw).trim()
        return text.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }
}

object AroggaJsonLdParser {

    private val ldJsonRegex = Regex(
        """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )

    fun parseProductPage(
        html: String,
        sourceUrl: String,
        requested: VariantSuggestion? = null,
    ): LiveMedicineFetchBundle? {
        val product = findProductJson(html) ?: return null
        val name = product.optString("name").trim()
        if (name.isBlank()) return null

        val offersObj = product.optJSONObject("offers")
            ?: product.optJSONArray("offers")?.optJSONObject(0)
        val priceNum = offersObj?.let { o ->
            o.optDouble("price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                ?: o.optString("price").replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 }
        } ?: return null

        val brandObj = product.optJSONObject("brand")
        val brandOrMaker = brandObj?.optString("name")?.trim().orEmpty()
            .ifBlank { product.optString("brand").trim() }

        val targetBrand = requested?.brandName?.takeIf { it.isNotBlank() } ?: name
        if (requested != null) {
            val reqTok = LiveMedicineCatalogClient.normalizeBrandToken(requested.brandName)
            val nameTok = LiveMedicineCatalogClient.normalizeBrandToken(name)
            if (reqTok.isNotEmpty() && !nameTok.contains(reqTok)) {
                return null
            }
            val reqStr = LiveMedicineCatalogClient.normalizeStrengthToken(requested.strength)
            if (reqStr.isNotEmpty()) {
                val candStr = LiveMedicineCatalogClient.normalizeStrengthToken(name)
                if (!candStr.contains(reqStr)) return null
            }
        }

        val priceFormatted = String.format(Locale.US, "৳%.2f", priceNum)
        val now = System.currentTimeMillis()
        val strength = requested?.strength.orEmpty()
        val form = requested?.dosageForm.orEmpty()
        val generic = requested?.genericName.orEmpty()
        val maker = requested?.manufacturer?.ifBlank { brandOrMaker }.orEmpty()

        val row = LiveAlternateBrandRow(
            url = sourceUrl,
            brandName = targetBrand,
            dosageForm = form,
            strength = strength,
            company = maker,
            unitPriceDisplay = priceFormatted,
            packInfo = requested?.packInfo,
        )

        val detail = MedicineDetailPayload(
            searchedBrand = targetBrand,
            genericName = generic,
            strength = strength,
            dosageForm = form,
            alternatives = listOf(
                AlternativeBrand(
                    brandName = targetBrand,
                    strengthAndForm = listOf(strength, form).filter { it.isNotBlank() }.joinToString(" "),
                    company = maker,
                    approxMrpBdt = priceFormatted,
                    packInfo = requested?.packInfo,
                    priceUncertain = false,
                    dar = requested?.dar,
                ),
            ),
            uses = emptyList(),
            adultDose = DosageSection(isAvailable = false, summary = ""),
            childDose = DosageSection(isAvailable = false, summary = ""),
            dataNote = "Live retail price (Arogga BD)",
            dar = requested?.dar,
            approxMrpBdt = priceFormatted,
            packInfo = requested?.packInfo,
            manufacturer = maker.takeIf { it.isNotBlank() },
            lastOnlineUpdatedAt = now,
            liveSourceUrl = sourceUrl,
        )

        return LiveMedicineFetchBundle(
            detail = detail,
            rawIndicationText = "",
            rawDoseText = "",
            syncedBrands = listOf(row),
        )
    }

    private fun findProductJson(html: String): JSONObject? {
        for (match in ldJsonRegex.findAll(html)) {
            val raw = match.groupValues[1].trim()
            if (raw.startsWith("{")) {
                val obj = runCatching { JSONObject(raw) }.getOrNull() ?: continue
                if (obj.optString("@type").equals("Product", ignoreCase = true)) return obj
                val graph = obj.optJSONArray("@graph")
                if (graph != null) {
                    findProductInArray(graph)?.let { return it }
                }
            } else if (raw.startsWith("[")) {
                val arr = runCatching { JSONArray(raw) }.getOrNull() ?: continue
                findProductInArray(arr)?.let { return it }
            }
        }
        return null
    }

    private fun findProductInArray(arr: JSONArray): JSONObject? {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("@type").equals("Product", ignoreCase = true)) return obj
        }
        return null
    }
}

data class AroggaV3Product(
    val productId: Int,
    val sourceUrl: String,
    val name: String,
    val nameBn: String,
    val strength: String,
    val form: String,
    val genericName: String,
    val manufacturer: String,
    val shortDescription: String,
    val unitPriceDisplay: String?,
    val packInfo: String?,
    val rxRequired: Boolean,
    val coldChain: Boolean,
    val inStock: Boolean,
)

object AroggaV3ApiParser {

    fun parseSearchResponse(rawJson: String): List<AroggaV3Product> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<AroggaV3Product>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseProductObject(obj)?.let(out::add)
        }
        return out
    }

    fun parseSingleProduct(
        rawJson: String,
        sourceUrl: String,
        requested: VariantSuggestion? = null,
    ): LiveMedicineFetchBundle? {
        val candidates = parseSearchResponse(rawJson)
        if (candidates.isEmpty()) return null
        val matched = if (requested != null) {
            selectBestProduct(candidates, requested)
        } else {
            candidates.first()
        } ?: return null
        return buildBundle(matched.copy(sourceUrl = sourceUrl.ifBlank { matched.sourceUrl }), requested)
    }

    fun selectBestProduct(
        candidates: List<AroggaV3Product>,
        requested: VariantSuggestion,
    ): AroggaV3Product? {
        if (candidates.isEmpty()) return null
        var best: AroggaV3Product? = null
        var bestScore = -1
        val reqBrandKey = LiveMedicineCatalogClient.stripBrandBaseKey(requested.brandName)
        val reqStrKeys = LiveMedicineCatalogClient.strengthMatchKeys(requested.strength)
        val reqExactStr = reqStrKeys.filterNot { it.startsWith("BASE:") }.toSet()
        val reqBaseStr = reqStrKeys.filter { it.startsWith("BASE:") }.toSet()
        val reqFormFam = LiveMedicineCatalogClient.formFamily(requested.dosageForm)
        val reqGenToks = LiveMedicineCatalogClient.genericCoreTokens(requested.genericName)

        for (cand in candidates) {
            val candBrandKey = LiveMedicineCatalogClient.stripBrandBaseKey(cand.name)
            val brandMatches = reqBrandKey.isNotEmpty() && candBrandKey.isNotEmpty() && (
                candBrandKey == reqBrandKey ||
                    LiveMedicineCatalogClient.isSameMedicineMatch(
                        requested = requested,
                        candidateBrand = cand.name,
                        candidateStrength = cand.strength,
                        candidateForm = cand.form,
                        candidateGeneric = cand.genericName,
                    )
                )
            if (!brandMatches) continue

            val candGenToks = LiveMedicineCatalogClient.genericCoreTokens(cand.genericName)
            if (reqGenToks.isNotEmpty() && candGenToks.isNotEmpty() &&
                !LiveMedicineCatalogClient.genericOverlapOk(reqGenToks, candGenToks)
            ) {
                continue
            }

            val candStrKeys = LiveMedicineCatalogClient.strengthMatchKeys(cand.strength)
            val candExactStr = candStrKeys.filterNot { it.startsWith("BASE:") }.toSet()
            val candBaseStr = candStrKeys.filter { it.startsWith("BASE:") }.toSet()
            val candFormFam = LiveMedicineCatalogClient.formFamily(cand.form)

            var score = if (candBrandKey == reqBrandKey) 45 else 30
            if (reqGenToks.isNotEmpty() && candGenToks.isNotEmpty()) score += 25
            when {
                reqExactStr.isNotEmpty() && reqExactStr.any { it in candExactStr } -> score += 45
                reqBaseStr.isNotEmpty() && reqBaseStr.any { it in candBaseStr } -> score += 26
                reqExactStr.isEmpty() && candExactStr.isEmpty() -> score += 18
                candidates.size == 1 && (reqFormFam == candFormFam || reqFormFam == "other" || candFormFam == "other") -> score += 12
                else -> continue
            }
            if (reqFormFam == candFormFam && reqFormFam != "other") score += 15
            else if (reqFormFam == "other" || candFormFam == "other") score += 5
            if (!cand.unitPriceDisplay.isNullOrBlank()) score += 8
            if (cand.shortDescription.isNotBlank()) score += 4

            if (score > bestScore) {
                bestScore = score
                best = cand
            }
        }
        return if (bestScore >= 60) best else null
    }

    fun buildBundle(
        product: AroggaV3Product,
        requested: VariantSuggestion? = null,
    ): LiveMedicineFetchBundle {
        val now = System.currentTimeMillis()
        val displayBrand = product.name.ifBlank { requested?.brandName.orEmpty() }
        val displayStrength = product.strength.ifBlank { requested?.strength.orEmpty() }
        val displayForm = product.form.ifBlank { requested?.dosageForm.orEmpty() }
        val displayGeneric = product.genericName.ifBlank { requested?.genericName.orEmpty() }
        val displayMaker = product.manufacturer.ifBlank { requested?.manufacturer.orEmpty() }
        val noteParts = buildList {
            add("Live verified price (Arogga BD)")
            if (product.nameBn.isNotBlank()) add(product.nameBn)
            val dar = requested?.dar
            if (!dar.isNullOrBlank()) add("DAR: $dar")
            if (product.rxRequired) add("Rx")
            if (product.coldChain) add("Cold Chain")
        }

        val altRows = product.unitPriceDisplay?.let { price ->
            listOf(
                LiveAlternateBrandRow(
                    url = product.sourceUrl,
                    brandName = displayBrand,
                    dosageForm = displayForm,
                    strength = displayStrength,
                    company = displayMaker,
                    unitPriceDisplay = price,
                    packInfo = product.packInfo,
                ),
            )
        }.orEmpty()

        val summaryLines = product.shortDescription
            .split(Regex("""(?<=[.!?])\s+|\n+"""))
            .map { it.trim() }
            .filter { it.length >= 12 }

        val detail = MedicineDetailPayload(
            searchedBrand = displayBrand,
            genericName = displayGeneric,
            strength = displayStrength,
            dosageForm = displayForm,
            therapeuticClass = "",
            alternatives = altRows.map { row ->
                AlternativeBrand(
                    brandName = row.brandName,
                    strengthAndForm = listOf(row.strength, row.dosageForm).filter { it.isNotBlank() }.joinToString(" "),
                    company = row.company,
                    approxMrpBdt = row.unitPriceDisplay,
                    packInfo = row.packInfo,
                    priceUncertain = false,
                    dar = requested?.dar,
                )
            },
            uses = summaryLines.take(5),
            adultDose = DosageSection(
                isAvailable = false,
                summary = "Verify exact dosage with prescribing physician or package insert.",
            ),
            childDose = DosageSection(
                isAvailable = false,
                summary = "Consult a physician for pediatric dosing.",
            ),
            dataNote = noteParts.joinToString(" • "),
            dar = requested?.dar,
            approxMrpBdt = product.unitPriceDisplay,
            packInfo = product.packInfo,
            manufacturer = displayMaker.takeIf { it.isNotBlank() },
            lastOnlineUpdatedAt = now,
            liveSourceUrl = product.sourceUrl,
        )

        return LiveMedicineFetchBundle(
            detail = detail,
            rawIndicationText = product.shortDescription,
            rawDoseText = "",
            syncedBrands = altRows,
        )
    }

    internal fun parseProductObject(obj: JSONObject): AroggaV3Product? {
        val pid = obj.optInt("p_id", 0)
        val name = obj.optString("p_name").trim()
        if (pid <= 0 || name.isBlank()) return null

        val pv = obj.optJSONArray("pv")?.optJSONObject(0)
        val (unitPrice, packInfo) = extractPricing(pv)
        val inStock = (pv?.optInt("pv_stock_status", obj.optInt("p_stock_status", 0)) ?: 0) == 1

        return AroggaV3Product(
            productId = pid,
            sourceUrl = "${LiveMedicineCatalogClient.AROGGA_API_SEARCH}?_product_id=$pid",
            name = name,
            nameBn = obj.optString("p_name_bn").trim(),
            strength = obj.optString("p_strength").trim(),
            form = obj.optString("p_form").trim(),
            genericName = obj.optString("p_generic_name").trim(),
            manufacturer = obj.optString("p_brand").ifBlank { obj.optString("p_manufacturer") }.trim(),
            shortDescription = obj.optString("p_short_description").trim(),
            unitPriceDisplay = unitPrice,
            packInfo = packInfo,
            rxRequired = obj.optInt("p_rx_req", 0) == 1,
            coldChain = obj.optInt("p_cold", 0) == 1,
            inStock = inStock,
        )
    }

    internal fun extractPricing(pv: JSONObject?): Pair<String?, String?> {
        if (pv == null) return null to null
        val mrp = pv.optDouble("pv_mrp", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        val b2cMrp = pv.optDouble("pv_b2c_mrp", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        val baseUnit = pv.optString("pu_base_unit_label").trim().ifBlank { "unit" }
        val salesUnit = pv.optString("pu_b2c_sales_unit_label").trim()
        val mult = pv.optInt("pu_b2c_base_unit_multiplier", 0)

        val unitDisplay = mrp?.let { String.format(Locale.US, "Unit Price: ৳ %.2f", it) }
            ?: b2cMrp?.let { String.format(Locale.US, "%s: ৳ %.2f", salesUnit.ifBlank { baseUnit }, it) }

        val packInfo = b2cMrp?.let { bv ->
            when {
                mult > 1 && salesUnit.isNotBlank() -> String.format(Locale.US, "(%d's %s: ৳ %.2f)", mult, salesUnit, bv)
                salesUnit.isNotBlank() -> String.format(Locale.US, "(%s: ৳ %.2f)", salesUnit, bv)
                else -> null
            }
        }
        return unitDisplay to packInfo
    }
}

