package com.example.data.remote

import com.example.data.model.AiChatMessage
import com.example.data.model.AiClinicalGuidePayload
import com.example.data.model.AiGuidedResponse
import com.example.data.model.AiProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.LiveWebMarketMedicineResult
import com.example.data.model.LookupError
import com.example.data.model.MedicineDetailPayload
import com.example.data.model.ModelPreset
import com.example.data.model.OpenRouterPresets
import com.example.data.model.VariantSearchPayload
import com.example.data.model.VariantSuggestion
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class ApiResult<out T> {
    data class Success<T>(val data: T, val modelUsed: String, val webGrounded: Boolean) : ApiResult<T>()
    data class Failure(val error: LookupError) : ApiResult<Nothing>()
}

class OpenRouterClient(
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build(),
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val variantAdapter = moshi.adapter(VariantSearchPayload::class.java)
    private val detailAdapter = moshi.adapter(MedicineDetailPayload::class.java)
    private val guidedAdapter = moshi.adapter(AiGuidedResponse::class.java)
    private val liveMarketAdapter = moshi.adapter(LiveWebMarketMedicineResult::class.java)
    private val clinicalGuideAdapter = moshi.adapter(AiClinicalGuidePayload::class.java)

    suspend fun findVariants(
        query: String,
        settings: AppSettings,
    ): ApiResult<VariantSearchPayload> {
        val systemPrompt = """
            You are MediDesk, a strict clinical pharmacy reference assistant focused exclusively on the Bangladeshi pharmaceutical market (DGDA-registered brands and generics).
            Rules:
            - Never invent fake brand names or fake strengths.
            - List real, widely marketed strengths and dosage forms available in Bangladesh for the queried brand OR generic name.
            - If the user enters a generic name (e.g., Montelukast, Paracetamol, Esomeprazole), list prominent Bangladeshi representative brands across each available strength and dosage form.
            - Include manufacturer name when known (e.g., Square, Beximco, Incepta, Renata, ACME, Opsonin, Healthcare, Aristopharma, Drug International, SK+F).
            - Include approximate unit price in BDT only if reasonably known (format like "৳16.00/pc" or null if uncertain).
            - Return ONLY valid JSON with this exact schema:
            {
              "query": "string",
              "variants": [
                {
                  "brandName": "string",
                  "genericName": "string",
                  "strength": "string (e.g., 10 mg, 500 mg, 20 mg/5 ml)",
                  "dosageForm": "string (e.g., Tablet, Chewable Tablet, Capsule, Syrup, Pediatric Granules)",
                  "manufacturer": "string",
                  "approxMrpBdt": "string or null"
                }
              ],
              "note": "optional short string if query is ambiguous or not found in BD"
            }
            Limit to at most 12 accurate variants ordered by most commonly dispensed first.
        """.trimIndent()

        val userPrompt = "List all available strengths and dosage forms in Bangladesh for: \"${query.trim()}\""

        return when (val raw = executeChatCompletion(
            messages = listOf("system" to systemPrompt, "user" to userPrompt),
            settings = settings,
        )) {
            is ApiResult.Failure -> raw
            is ApiResult.Success -> {
                try {
                    val cleaned = stripCodeFences(raw.data)
                    val parsed = variantAdapter.fromJson(cleaned)
                        ?: return ApiResult.Failure(LookupError.Parse("Empty JSON returned for variant lookup."))
                    val sanitized = parsed.copy(
                        query = parsed.query.ifBlank { query.trim() },
                        variants = parsed.variants.filter {
                            it.brandName.isNotBlank() || it.genericName.isNotBlank()
                        },
                    )
                    ApiResult.Success(sanitized, raw.modelUsed, raw.webGrounded)
                } catch (e: Exception) {
                    ApiResult.Failure(
                        LookupError.Parse("Could not parse variants: ${e.message ?: "malformed JSON"}"),
                    )
                }
            }
        }
    }

    /**
     * Brand / Generic detailed lookup via OpenRouter.
     * Enforces structured output order: 1. Medicine List (`alternatives`), 2. Medicine Reasons Brief (`uses`), 3. Dosage (`adultDose`, `childDose`).
     */
    suspend fun getMedicineDetail(
        variant: VariantSuggestion,
        settings: AppSettings,
    ): ApiResult<MedicineDetailPayload> {
        val systemPrompt = """
            You are MediDesk, a strict clinical pharmacy counter reference (DGDA-registered Bangladeshi pharmaceutical brands, inspired by DIMS).
            Output must strictly follow this structure & priority order in JSON:
            1. Medicine List ("alternatives"): Real Bangladeshi pharmaceutical brands with the EXACT SAME active generic ingredient, strength, and dosage form (with company & approx BDT MRP).
            2. Medicine Reasons Brief ("uses"): 2 to 4 concise, plain-language clinical reasons/indications.
            3. Dosage ("adultDose" & "childDose"): Standard adult dosage, frequency, timing; and pediatric dosage ONLY if safe & standard (otherwise isAvailable: false and "Not recommended / Consult a physician for pediatric dosing.").

            Rules:
            - NEVER invent fake brand names or manufacturers.
            - Clearly mark uncertain unit prices with "priceUncertain": true and "approxMrpBdt": "Est. ~৳X.XX/pc" or "Price unavailable".
            - Language rule: ${if (settings.language == AppLanguage.BN) "Write 'uses', 'adultDose', 'childDose', and 'dataNote' in clear, natural Bengali (বাংলা), while keeping brand names, generic names, strengths, and company names in English for accurate pharmacy dispensing." else "Write all text in clear, plain English."}
            - Return ONLY valid JSON with this exact schema:
            {
              "searchedBrand": "string",
              "genericName": "string",
              "strength": "string",
              "dosageForm": "string",
              "therapeuticClass": "string",
              "alternatives": [
                {
                  "brandName": "string",
                  "strengthAndForm": "string",
                  "company": "string",
                  "approxMrpBdt": "string",
                  "priceUncertain": true
                }
              ],
              "uses": ["bullet 1", "bullet 2", "bullet 3"],
              "adultDose": {
                "isAvailable": true,
                "summary": "string",
                "timing": "string or null",
                "note": "string or null"
              },
              "childDose": {
                "isAvailable": true,
                "summary": "string",
                "timing": "string or null",
                "note": "string or null"
              },
              "dataNote": "optional brief verification note"
            }
            Return 6 to 12 real Bangladeshi alternative brands if that many exist; otherwise return all verified ones you know without fabricating extras.
        """.trimIndent()

        val userPrompt = buildString {
            append("Provide the complete MediDesk structured pharmacy sheet (1. Medicine list, 2. Reasons brief, 3. Dosage) for:\n")
            append("Brand: ${variant.brandName}\n")
            if (variant.genericName.isNotBlank()) append("Generic: ${variant.genericName}\n")
            if (variant.strength.isNotBlank()) append("Strength: ${variant.strength}\n")
            if (variant.dosageForm.isNotBlank()) append("Dosage Form: ${variant.dosageForm}\n")
            if (variant.manufacturer.isNotBlank()) append("Manufacturer: ${variant.manufacturer}\n")
        }

        return when (val raw = executeChatCompletion(
            messages = listOf("system" to systemPrompt, "user" to userPrompt),
            settings = settings,
        )) {
            is ApiResult.Failure -> raw
            is ApiResult.Success -> {
                try {
                    val cleaned = stripCodeFences(raw.data)
                    val parsed = detailAdapter.fromJson(cleaned)
                        ?: return ApiResult.Failure(LookupError.Parse("Empty JSON returned for medicine details."))
                    val sanitized = parsed.copy(
                        searchedBrand = parsed.searchedBrand.ifBlank { variant.brandName },
                        genericName = parsed.genericName.ifBlank { variant.genericName },
                        strength = parsed.strength.ifBlank { variant.strength },
                        dosageForm = parsed.dosageForm.ifBlank { variant.dosageForm },
                        uses = parsed.uses.map { it.trim() }.filter { it.isNotEmpty() }.take(5),
                        alternatives = parsed.alternatives.filter { it.brandName.isNotBlank() },
                    )
                    ApiResult.Success(sanitized, raw.modelUsed, raw.webGrounded)
                } catch (e: Exception) {
                    ApiResult.Failure(
                        LookupError.Parse("Could not parse medicine details: ${e.message ?: "malformed JSON"}"),
                    )
                }
            }
        }
    }

    /**
     * Automatically guides OpenRouter for "Search via AI" (disease OR brand/generic):
     *  - For a specific disease/condition: First Medicine List -> Second Dosage.
     *  - For a brand/generic medicine: First Medicine List -> Second Reasons Brief -> Third Dosage.
     */
    suspend fun searchWithAi(
        query: String,
        settings: AppSettings,
    ): ApiResult<AiGuidedResponse> {
        val systemPrompt = buildGuidedSystemPrompt(settings.language)
        val userPrompt = "User pharmacy query: \"${query.trim()}\". Classify automatically whether this is a 'disease' or a 'medicine' (brand/generic) and respond with the exact structured JSON order."
        return executeGuidedQuery(
            messages = listOf("system" to systemPrompt, "user" to userPrompt),
            fallbackTitle = query.trim(),
            settings = settings,
        )
    }

    /**
     * Queries OpenRouter with web search (`:online` suffix or `perplexity/sonar`) to verify
     * live Bangladesh retail MRP from MedEx.com.bd, Arogga, and BD pharmacy listings.
     */
    suspend fun fetchLiveMarketPriceViaOpenRouter(
        query: String,
        manufacturer: String? = null,
        settings: AppSettings,
    ): ApiResult<LiveWebMarketMedicineResult> {
        val openRouterKey = settings.apiKeyFor(AiProvider.OPENROUTER)
        if (openRouterKey.isBlank()) {
            return ApiResult.Failure(LookupError.MissingApiKey)
        }
        val baseModel = settings.modelPresetFor(AiProvider.OPENROUTER)
            .takeUnless { settings.useCustomModelFor(AiProvider.OPENROUTER) && settings.customModelIdFor(AiProvider.OPENROUTER).isNotBlank() }
            ?: settings.customModelIdFor(AiProvider.OPENROUTER)
        val onlineModel = resolveOpenRouterOnlineModel(baseModel)
        val onlineSettings = settings.copy(
            aiProvider = AiProvider.OPENROUTER,
            apiKey = openRouterKey,
            selectedModelPreset = onlineModel,
            useCustomModel = false,
            customModelId = "",
            webSearchEnabled = true,
            providerApiKeys = settings.providerApiKeys + (AiProvider.OPENROUTER to openRouterKey),
            providerModelPresets = settings.providerModelPresets + (AiProvider.OPENROUTER to onlineModel),
            providerUseCustomModel = settings.providerUseCustomModel + (AiProvider.OPENROUTER to false),
        )

        val systemPrompt = """
            You are MediDesk BD live price verification assistant.
            Search the web strictly for CURRENT Bangladesh retail MRP (from MedEx.com.bd, Arogga, or verified Bangladeshi pharmacy listings).
            Do NOT guess or invent old prices. Verify unit price (per tablet/capsule/piece) and strip/sheet price in BDT (৳).
            Return ONLY valid JSON with this exact schema:
            {
              "brandName": "string",
              "genericName": "string",
              "strength": "string",
              "dosageForm": "string",
              "manufacturer": "string",
              "unitPriceBdt": 0.0,
              "stripPriceBdt": 0.0,
              "packInfo": "string or null",
              "indication": "brief indication string",
              "adultDose": "brief adult dose string",
              "childDose": "brief child dose string",
              "counselingNote": "short pharmacy counseling note",
              "alternatives": ["Brand 1", "Brand 2"]
            }
        """.trimIndent()

        val userPrompt = buildString {
            append("Verify the current Bangladesh retail MRP (unit price BDT and strip price BDT) and details for: \"${query.trim()}\"")
            if (!manufacturer.isNullOrBlank()) {
                append(" by $manufacturer")
            }
        }

        return when (val raw = executeChatCompletion(
            messages = listOf("system" to systemPrompt, "user" to userPrompt),
            settings = onlineSettings,
        )) {
            is ApiResult.Failure -> raw
            is ApiResult.Success -> {
                try {
                    val cleaned = stripCodeFences(raw.data)
                    val parsed = liveMarketAdapter.fromJson(cleaned)
                        ?: return ApiResult.Failure(LookupError.Parse("Empty JSON returned from live web price search."))
                    if (parsed.brandName.isBlank() && parsed.genericName.isBlank()) {
                        return ApiResult.Failure(LookupError.Parse("Live web search did not return a medicine name."))
                    }
                    ApiResult.Success(parsed, raw.modelUsed, true)
                } catch (e: Exception) {
                    ApiResult.Failure(
                        LookupError.Parse("Could not parse live web price JSON: ${e.message ?: "malformed JSON"}"),
                    )
                }
            }
        }
    }

    /**
     * On-demand concise clinical & dosage guide for a generic, cached locally in Room.
     */
    suspend fun fetchClinicalDosageGuide(
        genericName: String,
        strength: String,
        dosageForm: String,
        settings: AppSettings,
    ): ApiResult<AiClinicalGuidePayload> {
        val langNote = if (settings.language == AppLanguage.BN) {
            "Write values in clear, natural Bengali (বাংলা), keeping drug names and units in English."
        } else {
            "Write concise, plain English suitable for a pharmacy counter."
        }
        val systemPrompt = """
            You are MediDesk, a clinical pharmacy reference assistant for Bangladesh.
            Return ONLY valid JSON with concise clinical & dosage notes for the requested generic:
            {
              "indication": "1-2 short sentences of main uses",
              "adultDose": "brief standard adult dosing & timing",
              "childDose": "brief pediatric dosing or caution if not recommended",
              "counselingNote": "1-2 short dispensing counseling tips (food, side effects, warnings)"
            }
            $langNote
        """.trimIndent()
        val userPrompt = "Generic: ${genericName.trim()} | Strength: ${strength.trim()} | Form: ${dosageForm.trim()}"

        return when (val raw = executeChatCompletion(
            messages = listOf("system" to systemPrompt, "user" to userPrompt),
            settings = settings,
        )) {
            is ApiResult.Failure -> raw
            is ApiResult.Success -> {
                try {
                    val parsed = clinicalGuideAdapter.fromJson(stripCodeFences(raw.data))
                        ?: return ApiResult.Failure(LookupError.Parse("Empty JSON returned for clinical guide."))
                    ApiResult.Success(parsed, raw.modelUsed, raw.webGrounded)
                } catch (e: Exception) {
                    ApiResult.Failure(
                        LookupError.Parse("Could not parse clinical guide: ${e.message ?: "malformed JSON"}"),
                    )
                }
            }
        }
    }

    internal fun resolveOpenRouterOnlineModel(configuredModel: String): String {
        val clean = configuredModel.trim()
        return when {
            clean.isBlank() || clean.equals("openrouter/auto", ignoreCase = true) -> "perplexity/sonar"
            clean.endsWith(":online", ignoreCase = true) -> clean
            clean.contains("perplexity/sonar", ignoreCase = true) -> clean
            else -> "$clean:online"
        }
    }

    /**
     * Multi-turn guided AI Chatbot using OpenRouter with strict structured JSON responses.
     */
    suspend fun sendChatMessage(
        history: List<AiChatMessage>,
        userMessage: String,
        settings: AppSettings,
    ): ApiResult<AiGuidedResponse> {
        val systemPrompt = buildGuidedSystemPrompt(settings.language)
        val messages = ArrayList<Pair<String, String>>()
        messages.add("system" to systemPrompt)

        // Include recent conversation turns cleanly for context without bloating prompt tokens
        history.takeLast(8).forEach { msg ->
            if (msg.isUser) {
                messages.add("user" to msg.text)
            } else {
                val assistantContext = if (msg.structured != null) {
                    buildString {
                        append(msg.structured.title)
                        if (msg.structured.summary.isNotBlank()) append(": ${msg.structured.summary}")
                        if (msg.structured.resolvedNormalMedicines.isNotEmpty()) {
                            append(" | Normal: ")
                            append(msg.structured.resolvedNormalMedicines.joinToString(", ") { "${it.brandName} (${it.genericName} ${it.strength})" })
                        }
                        if (msg.structured.resolvedIntenseMedicines.isNotEmpty()) {
                            append(" | Intense: ")
                            append(msg.structured.resolvedIntenseMedicines.joinToString(", ") { "${it.brandName} (${it.genericName} ${it.strength})" })
                        }
                    }
                } else {
                    msg.text
                }
                messages.add("assistant" to assistantContext)
            }
        }
        messages.add("user" to userMessage.trim())

        return executeGuidedQuery(
            messages = messages,
            fallbackTitle = userMessage.trim().take(60),
            settings = settings,
        )
    }

    private fun buildGuidedSystemPrompt(language: AppLanguage): String {
        val langInstruction = if (language == AppLanguage.BN) {
            "Write 'title', 'summary', 'reasonsBrief', 'roleNote', 'adultDose', 'childDose', and 'cautionNote' in clear, natural Bengali (বাংলা), while keeping medicine brand names, generic names, strengths, and pharmaceutical company names in English for accurate pharmacy counter dispensing."
        } else {
            "Write all descriptive text in clear, concise, plain English."
        }

        return """
            You are MediDesk, an expert clinical pharmacy AI assistant focused on DGDA-registered medicines and common Bangladeshi brands.
            You MUST automatically detect the user's question type and ALWAYS obey these exact structured response rules:

            MODE A — Specific Disease / Symptom / Condition ("queryType": "disease"):
            Explain the treatment in this EXACT 3-step order:
            1. First ("normalMedicines"): Normal / standard first-line medicine usage with common everyday Bangladeshi brands (3 to 5 options: Brand Name, Generic Name, Strength, Dosage Form, Company, Approx MRP in ৳, and brief roleNote explaining normal usage).
            2. Second ("intenseMedicines"): Intense / second-line / stronger medicines for severe, persistent, or complicated cases with common Bangladeshi brands (2 to 4 options: Brand Name, Generic Name, Strength, Dosage Form, Company, Approx MRP in ৳, and brief roleNote explaining when stronger therapy is needed).
            3. Third ("adultDose" & "childDose"): Brief, clear standard Dosage (concise adult regimen + pediatric guidance or explicit caution if not recommended for children).
            - Leave "reasonsBrief" empty `[]` for disease queries.

            MODE B — Brand or Generic Medicine Query ("queryType": "medicine"):
            1. First ("normalMedicines"): Common Bangladeshi brands for that medicine/strength (plus any high-strength or intensive combination options in "intenseMedicines" if relevant, otherwise `[]`).
            2. Second ("reasonsBrief"): 2 to 4 short bullets explaining medicine reasons brief.
            3. Third ("adultDose" & "childDose"): Brief standard Adult & Pediatric dosage.

            MODE C — General Pharmacy Question ("queryType": "general"):
            Follow the same order when recommending medicines: concise "summary", then "normalMedicines" (normal usage with common brands), then "intenseMedicines" (stronger options if applicable), then brief "adultDose"/"childDose".

            Safety & Accuracy Rules:
            - NEVER invent fake brand names or fake companies. Only list real marketed brands (Square, Beximco, Incepta, Renata, ACME, Opsonin, Healthcare, Aristopharma, SK+F, Drug International, Radiant, Popular).
            - Prescription antibiotics, steroids, and controlled drugs must include a clear Rx caution in "cautionNote".
            - $langInstruction
            - Return ONLY valid JSON with this exact schema:
            {
              "queryType": "disease | medicine | general",
              "title": "short heading",
              "summary": "1-2 sentence clinical overview",
              "normalMedicines": [
                {
                  "brandName": "string",
                  "genericName": "string",
                  "strength": "string",
                  "dosageForm": "string",
                  "company": "string",
                  "approxMrpBdt": "string or null",
                  "roleNote": "short 1-line normal usage note"
                }
              ],
              "intenseMedicines": [
                {
                  "brandName": "string",
                  "genericName": "string",
                  "strength": "string",
                  "dosageForm": "string",
                  "company": "string",
                  "approxMrpBdt": "string or null",
                  "roleNote": "short 1-line intense/severe usage note"
                }
              ],
              "reasonsBrief": ["bullet 1", "bullet 2"],
              "adultDose": {
                "isAvailable": true,
                "summary": "brief adult dosage",
                "timing": "string or null",
                "note": "string or null"
              },
              "childDose": {
                "isAvailable": true,
                "summary": "brief pediatric dosage",
                "timing": "string or null",
                "note": "string or null"
              },
              "cautionNote": "clinical & Rx safety warning"
            }
        """.trimIndent()
    }

    private suspend fun executeGuidedQuery(
        messages: List<Pair<String, String>>,
        fallbackTitle: String,
        settings: AppSettings,
    ): ApiResult<AiGuidedResponse> {
        return when (val raw = executeChatCompletion(messages, settings)) {
            is ApiResult.Failure -> raw
            is ApiResult.Success -> {
                try {
                    val cleaned = stripCodeFences(raw.data)
                    val parsed = guidedAdapter.fromJson(cleaned)
                        ?: return ApiResult.Failure(LookupError.Parse("Empty JSON returned by AI."))
                    val normFiltered = parsed.normalMedicines.filter {
                        it.brandName.isNotBlank() || it.genericName.isNotBlank()
                    }
                    val intenseFiltered = parsed.intenseMedicines.filter {
                        it.brandName.isNotBlank() || it.genericName.isNotBlank()
                    }
                    val legacyFiltered = parsed.medicines.filter {
                        it.brandName.isNotBlank() || it.genericName.isNotBlank()
                    }
                    val sanitized = parsed.copy(
                        queryType = parsed.queryType.lowercase().trim().ifBlank { "general" },
                        title = parsed.title.ifBlank { fallbackTitle },
                        normalMedicines = normFiltered.ifEmpty { legacyFiltered },
                        intenseMedicines = intenseFiltered,
                        medicines = legacyFiltered,
                        reasonsBrief = parsed.reasonsBrief.map { it.trim() }.filter { it.isNotEmpty() },
                    )
                    ApiResult.Success(sanitized, raw.modelUsed, raw.webGrounded)
                } catch (e: Exception) {
                    ApiResult.Failure(
                        LookupError.Parse("Could not parse AI response: ${e.message ?: "malformed JSON"}"),
                    )
                }
            }
        }
    }

    /**
     * Queries the active AI provider's models endpoint to refresh available presets.
     * Preserves curated clinical picks at the top followed by live models from the provider.
     */
    suspend fun fetchAvailableModels(
        provider: AiProvider = AiProvider.OPENROUTER,
        apiKey: String = "",
    ): Result<List<ModelPreset>> = withContext(Dispatchers.IO) {
        when (provider) {
            AiProvider.OPENROUTER -> fetchOpenRouterModels()
            AiProvider.GEMINI -> fetchGeminiModels(apiKey.trim())
            AiProvider.OPENAI -> fetchOpenAiModels(apiKey.trim())
            AiProvider.CLAUDE -> fetchClaudeModels(apiKey.trim())
        }
    }

    private fun fetchOpenRouterModels(): Result<List<ModelPreset>> {
        val request = Request.Builder()
            .url(OPENROUTER_MODELS_ENDPOINT)
            .addHeader("HTTP-Referer", "https://medidesk.app")
            .addHeader("X-Title", "MediDesk")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("OpenRouter models API returned HTTP ${response.code}")
                }
                val root = JSONObject(response.body?.string().orEmpty())
                val arr = root.optJSONArray("data") ?: JSONArray()

                data class RemoteModelMeta(
                    val id: String,
                    val name: String,
                    val contextLength: Int,
                    val isFree: Boolean,
                )

                val availableMap = LinkedHashMap<String, RemoteModelMeta>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim()
                    if (id.isBlank()) continue
                    val name = item.optString("name").trim().ifBlank { id }
                    val ctx = item.optInt("context_length", 0)
                    val pricing = item.optJSONObject("pricing")
                    val promptPrice = pricing?.optString("prompt")?.toDoubleOrNull() ?: -1.0
                    val completionPrice = pricing?.optString("completion")?.toDoubleOrNull() ?: -1.0
                    val isFree = id.endsWith(":free", ignoreCase = true) ||
                        (promptPrice == 0.0 && completionPrice == 0.0)
                    availableMap[id] = RemoteModelMeta(id, name, ctx, isFree)
                }

                val curated = listOf(
                    "openrouter/auto" to "Default — auto-select best speed & accuracy",
                    "google/gemini-2.5-flash" to "Recommended • Fast & low-cost clinical JSON",
                    "google/gemini-2.5-pro" to "Recommended • Deep clinical reasoning",
                    "deepseek/deepseek-chat" to "Recommended • Strong pharmacology recall",
                    "deepseek/deepseek-r1" to "Recommended • Step-by-step reasoning",
                    "openai/gpt-4o-mini" to "Recommended • Reliable structured formatting",
                    "openai/gpt-4.1-mini" to "Recommended • Crisp clinical summaries",
                    "anthropic/claude-3.5-haiku" to "Recommended • High-precision concise guidance",
                    "anthropic/claude-3.7-sonnet" to "Recommended • Nuanced clinical analysis",
                )

                val seenIds = HashSet<String>()
                val result = ArrayList<ModelPreset>(300)

                curated.forEach { (id, desc) ->
                    if (id == OpenRouterPresets.DEFAULT_MODEL || availableMap.containsKey(id)) {
                        seenIds.add(id)
                        result.add(ModelPreset(id = id, label = id, subtitle = desc))
                    }
                }

                val extras = availableMap.values
                    .asSequence()
                    .filter { it.id !in seenIds }
                    .sortedWith(
                        compareByDescending<RemoteModelMeta> { it.isFree }
                            .thenBy { it.id.lowercase() },
                    )
                    .take(280)

                extras.forEach { meta ->
                    val ctxLabel = when {
                        meta.contextLength >= 1_000_000 -> "${meta.contextLength / 1_000_000}M ctx"
                        meta.contextLength >= 1_000 -> "${meta.contextLength / 1_000}k ctx"
                        else -> ""
                    }
                    val subtitleParts = listOfNotNull(
                        meta.name.takeIf { !it.equals(meta.id, ignoreCase = true) },
                        if (meta.isFree) "Free tier" else null,
                        ctxLabel.takeIf { it.isNotBlank() },
                    )
                    result.add(
                        ModelPreset(
                            id = meta.id,
                            label = meta.id,
                            subtitle = subtitleParts.joinToString(" • ").ifBlank { "OpenRouter model" },
                        ),
                    )
                }

                if (result.size <= 1) OpenRouterPresets.presets else result
            }
        }
    }

    private fun fetchGeminiModels(apiKey: String): Result<List<ModelPreset>> {
        if (apiKey.isBlank()) return Result.success(OpenRouterPresets.geminiPresets)
        val request = Request.Builder()
            .url(GEMINI_MODELS_ENDPOINT)
            .addHeader("x-goog-api-key", apiKey)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Gemini models API returned HTTP ${response.code}: ${extractProviderError(response.body?.string().orEmpty())}")
                }
                val root = JSONObject(response.body?.string().orEmpty())
                val arr = root.optJSONArray("models") ?: JSONArray()
                val curatedOrder = OpenRouterPresets.geminiPresets.associateBy { it.id }
                val live = LinkedHashMap<String, ModelPreset>()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    val supportsGenerate = if (methods != null) {
                        (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                    } else {
                        false
                    }
                    if (!supportsGenerate) continue
                    val rawName = obj.optString("name").trim()
                    val id = rawName.removePrefix("models/")
                    if (id.isBlank() || id.contains("embedding", true) || id.contains("imagen", true) || id.contains("veo", true) || id.contains("tts", true)) {
                        continue
                    }
                    val displayName = obj.optString("displayName").trim().ifBlank { id }
                    val tokenLimit = obj.optInt("inputTokenLimit", 0)
                    val ctxLabel = when {
                        tokenLimit >= 1_000_000 -> "${tokenLimit / 1_000_000}M ctx"
                        tokenLimit >= 1_000 -> "${tokenLimit / 1_000}k ctx"
                        else -> ""
                    }
                    val curated = curatedOrder[id]
                    live[id] = curated ?: ModelPreset(
                        id = id,
                        label = id,
                        subtitle = listOf(displayName, ctxLabel).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Google Gemini model" },
                    )
                }

                val ordered = ArrayList<ModelPreset>(live.size + 4)
                OpenRouterPresets.geminiPresets.forEach { preset ->
                    live.remove(preset.id)?.let { ordered.add(it) }
                }
                ordered.addAll(live.values.sortedByDescending { it.id })
                if (ordered.isEmpty()) OpenRouterPresets.geminiPresets else ordered
            }
        }
    }

    private fun fetchOpenAiModels(apiKey: String): Result<List<ModelPreset>> {
        if (apiKey.isBlank()) return Result.success(OpenRouterPresets.openAiPresets)
        val request = Request.Builder()
            .url(OPENAI_MODELS_ENDPOINT)
            .addHeader("Authorization", "Bearer $apiKey")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("OpenAI models API returned HTTP ${response.code}: ${extractProviderError(response.body?.string().orEmpty())}")
                }
                val root = JSONObject(response.body?.string().orEmpty())
                val arr = root.optJSONArray("data") ?: JSONArray()
                val curatedOrder = OpenRouterPresets.openAiPresets.associateBy { it.id }
                val live = LinkedHashMap<String, ModelPreset>()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isBlank()) continue
                    val isChatCandidate = id.startsWith("gpt-", true) ||
                        id.startsWith("o1", true) ||
                        id.startsWith("o3", true) ||
                        id.startsWith("o4", true) ||
                        id.startsWith("chatgpt-", true)
                    val isNonChat = id.contains("audio", true) ||
                        id.contains("realtime", true) ||
                        id.contains("transcribe", true) ||
                        id.contains("tts", true) ||
                        id.contains("image", true) ||
                        id.contains("embedding", true) ||
                        id.contains("search-preview", true)
                    if (!isChatCandidate || isNonChat) continue
                    live[id] = curatedOrder[id] ?: ModelPreset(
                        id = id,
                        label = id,
                        subtitle = if (isOpenAiReasoningModel(id)) "OpenAI reasoning model" else "OpenAI chat model",
                    )
                }

                val ordered = ArrayList<ModelPreset>(live.size + 4)
                OpenRouterPresets.openAiPresets.forEach { preset ->
                    live.remove(preset.id)?.let { ordered.add(it) }
                }
                ordered.addAll(live.values.sortedBy { it.id.lowercase() })
                if (ordered.isEmpty()) OpenRouterPresets.openAiPresets else ordered
            }
        }
    }

    private fun fetchClaudeModels(apiKey: String): Result<List<ModelPreset>> {
        if (apiKey.isBlank()) return Result.success(OpenRouterPresets.claudePresets)
        val request = Request.Builder()
            .url(CLAUDE_MODELS_ENDPOINT)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Claude models API returned HTTP ${response.code}: ${extractProviderError(response.body?.string().orEmpty())}")
                }
                val root = JSONObject(response.body?.string().orEmpty())
                val arr = root.optJSONArray("data") ?: JSONArray()
                val curatedOrder = OpenRouterPresets.claudePresets.associateBy { it.id }
                val live = LinkedHashMap<String, ModelPreset>()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isBlank()) continue
                    val displayName = obj.optString("display_name").trim().ifBlank { "Anthropic Claude model" }
                    live[id] = curatedOrder[id] ?: ModelPreset(
                        id = id,
                        label = id,
                        subtitle = displayName,
                    )
                }

                val ordered = ArrayList<ModelPreset>(live.size + 4)
                OpenRouterPresets.claudePresets.forEach { preset ->
                    live.remove(preset.id)?.let { ordered.add(it) }
                }
                ordered.addAll(live.values.sortedByDescending { it.id })
                if (ordered.isEmpty()) OpenRouterPresets.claudePresets else ordered
            }
        }
    }

    private suspend fun executeChatCompletion(
        messages: List<Pair<String, String>>,
        settings: AppSettings,
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val provider = settings.aiProvider
        val apiKey = settings.activeApiKey
        if (apiKey.isEmpty()) {
            return@withContext ApiResult.Failure(LookupError.MissingApiKey)
        }

        val modelId = settings.effectiveModelId.trim().ifBlank { provider.defaultModelId }
        val useWebGrounding = settings.webSearchEnabled && provider.supportsWebGrounding

        val request = when (provider) {
            AiProvider.OPENROUTER -> {
                val payload = buildOpenRouterRequestBody(messages, modelId, useWebGrounding)
                Request.Builder()
                    .url(OPENROUTER_ENDPOINT)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("HTTP-Referer", "https://medidesk.app")
                    .addHeader("X-Title", "MediDesk")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            AiProvider.GEMINI -> {
                val payload = buildGeminiRequestBody(messages, useWebGrounding)
                val cleanModel = modelId.removePrefix("models/").ifBlank { AiProvider.GEMINI.defaultModelId }
                val encodedModel = java.net.URLEncoder.encode(cleanModel, Charsets.UTF_8.name())
                Request.Builder()
                    .url("$GEMINI_BASE_URL/models/$encodedModel:generateContent")
                    .addHeader("x-goog-api-key", apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            AiProvider.OPENAI -> {
                val payload = buildOpenAiRequestBody(messages, modelId)
                Request.Builder()
                    .url(OPENAI_ENDPOINT)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            AiProvider.CLAUDE -> {
                val payload = buildClaudeRequestBody(messages, modelId)
                Request.Builder()
                    .url(CLAUDE_ENDPOINT)
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", ANTHROPIC_VERSION)
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = extractProviderError(bodyString)
                    val mapped = when (response.code) {
                        401, 403 -> LookupError.Unauthorized(errorMsg)
                        402 -> LookupError.OutOfCredits(errorMsg)
                        429 -> LookupError.RateLimited(errorMsg)
                        else -> LookupError.Server(response.code, errorMsg)
                    }
                    return@withContext ApiResult.Failure(mapped)
                }

                val (content, returnedModel) = when (provider) {
                    AiProvider.OPENROUTER, AiProvider.OPENAI -> extractOpenAiStyleText(bodyString, modelId)
                    AiProvider.GEMINI -> extractGeminiText(bodyString, modelId)
                    AiProvider.CLAUDE -> extractClaudeText(bodyString, modelId)
                }

                if (content.isBlank()) {
                    return@withContext ApiResult.Failure(
                        LookupError.Parse("${provider.displayName} returned an empty message body."),
                    )
                }
                val modelLabel = "${provider.displayName} • $returnedModel"
                ApiResult.Success(content, modelLabel, useWebGrounding)
            }
        } catch (e: IOException) {
            ApiResult.Failure(LookupError.Network(e.message.orEmpty()))
        } catch (e: Exception) {
            ApiResult.Failure(LookupError.Parse(e.message.orEmpty()))
        }
    }

    internal fun buildOpenRouterRequestBody(
        messages: List<Pair<String, String>>,
        modelId: String,
        webSearchEnabled: Boolean,
    ): JSONObject {
        val msgArray = JSONArray().apply {
            messages.forEach { (role, content) ->
                put(JSONObject().put("role", role).put("content", content))
            }
        }
        return JSONObject().apply {
            put("model", modelId)
            put("temperature", 0.15)
            put("response_format", JSONObject().put("type", "json_object"))
            if (webSearchEnabled) {
                put("plugins", JSONArray().put(JSONObject().put("id", "web")))
            }
            put("messages", msgArray)
        }
    }

    internal fun buildGeminiRequestBody(
        messages: List<Pair<String, String>>,
        webSearchEnabled: Boolean,
    ): JSONObject {
        val systemTexts = messages.filter { it.first == "system" }.map { it.second }.filter { it.isNotBlank() }
        val nonSystem = messages.filter { it.first != "system" }
        val contents = JSONArray().apply {
            nonSystem.forEach { (role, content) ->
                val geminiRole = if (role == "assistant") "model" else "user"
                put(
                    JSONObject()
                        .put("role", geminiRole)
                        .put("parts", JSONArray().put(JSONObject().put("text", content))),
                )
            }
        }
        return JSONObject().apply {
            if (systemTexts.isNotEmpty()) {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemTexts.joinToString("\n\n")))),
                )
            }
            put("contents", contents)
            val genConfig = JSONObject().apply {
                put("temperature", 0.15)
                // Omit responseMimeType when Google Search grounding is enabled to avoid HTTP 400 on some Gemini endpoints.
                if (!webSearchEnabled) {
                    put("responseMimeType", "application/json")
                }
            }
            put("generationConfig", genConfig)
            if (webSearchEnabled) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
        }
    }

    internal fun buildOpenAiRequestBody(
        messages: List<Pair<String, String>>,
        modelId: String,
    ): JSONObject {
        val msgArray = JSONArray().apply {
            messages.forEach { (role, content) ->
                put(JSONObject().put("role", role).put("content", content))
            }
        }
        return JSONObject().apply {
            put("model", modelId)
            if (!isOpenAiReasoningModel(modelId)) {
                put("temperature", 0.15)
            }
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", msgArray)
        }
    }

    internal fun buildClaudeRequestBody(
        messages: List<Pair<String, String>>,
        modelId: String,
    ): JSONObject {
        val systemTexts = messages.filter { it.first == "system" }.map { it.second }.filter { it.isNotBlank() }
        // Anthropic requires strictly alternating user/assistant messages starting with user.
        val normalized = ArrayList<Pair<String, String>>()
        messages.filter { it.first != "system" }.forEach { (role, text) ->
            val mappedRole = if (role == "assistant") "assistant" else "user"
            if (normalized.isEmpty() && mappedRole == "assistant") {
                return@forEach
            }
            if (normalized.isNotEmpty() && normalized.last().first == mappedRole) {
                val prev = normalized.removeAt(normalized.lastIndex)
                normalized.add(mappedRole to "${prev.second}\n\n$text")
            } else {
                normalized.add(mappedRole to text)
            }
        }
        val msgArray = JSONArray().apply {
            normalized.forEach { (role, content) ->
                put(JSONObject().put("role", role).put("content", content))
            }
        }
        return JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 4096)
            put("temperature", 0.15)
            if (systemTexts.isNotEmpty()) {
                put("system", systemTexts.joinToString("\n\n"))
            }
            put("messages", msgArray)
        }
    }

    internal fun extractOpenAiStyleText(bodyString: String, fallbackModel: String): Pair<String, String> {
        val root = JSONObject(bodyString)
        val returnedModel = root.optString("model").ifBlank { fallbackModel }
        val choices = root.optJSONArray("choices")
        val content = choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
        return content to returnedModel
    }

    internal fun extractGeminiText(bodyString: String, fallbackModel: String): Pair<String, String> {
        val root = JSONObject(bodyString)
        val returnedModel = root.optString("modelVersion").ifBlank { fallbackModel }
        val candidates = root.optJSONArray("candidates")
        val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (partText.isNotBlank()) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(partText)
                }
            }
        }
        return sb.toString() to returnedModel
    }

    internal fun extractClaudeText(bodyString: String, fallbackModel: String): Pair<String, String> {
        val root = JSONObject(bodyString)
        val returnedModel = root.optString("model").ifBlank { fallbackModel }
        val blocks = root.optJSONArray("content")
        val sb = StringBuilder()
        if (blocks != null) {
            for (i in 0 until blocks.length()) {
                val block = blocks.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") {
                    val t = block.optString("text")
                    if (t.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(t)
                    }
                }
            }
        }
        return sb.toString() to returnedModel
    }

    internal fun isOpenAiReasoningModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        return lower.startsWith("o1") || lower.startsWith("o3") || lower.startsWith("o4")
    }

    internal fun extractProviderError(body: String): String {
        return try {
            val json = JSONObject(body)
            val errObj = json.optJSONObject("error")
            errObj?.optString("message").orEmpty()
                .ifBlank { json.optString("message") }
                .ifBlank { body.take(180) }
        } catch (_: Exception) {
            body.take(180)
        }
    }

    internal fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        val unfenced = if (trimmed.startsWith("```")) {
            val withoutOpening = trimmed.substringAfter("\n", trimmed)
            val closingIdx = withoutOpening.indexOf("```")
            if (closingIdx >= 0) withoutOpening.substring(0, closingIdx).trim() else withoutOpening.trim()
        } else {
            trimmed
        }
        val start = unfenced.indexOf('{')
        val end = unfenced.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            unfenced.substring(start, end + 1)
        } else {
            unfenced
        }
    }

    companion object {
        private const val OPENROUTER_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
        private const val OPENROUTER_MODELS_ENDPOINT = "https://openrouter.ai/api/v1/models"
        private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val GEMINI_MODELS_ENDPOINT = "$GEMINI_BASE_URL/models"
        private const val OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions"
        private const val OPENAI_MODELS_ENDPOINT = "https://api.openai.com/v1/models"
        private const val CLAUDE_ENDPOINT = "https://api.anthropic.com/v1/messages"
        private const val CLAUDE_MODELS_ENDPOINT = "https://api.anthropic.com/v1/models"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
