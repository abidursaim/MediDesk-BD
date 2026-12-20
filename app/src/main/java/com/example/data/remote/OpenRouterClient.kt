package com.example.data.remote

import com.example.data.model.AppSettings
import com.example.data.model.LookupError
import com.example.data.model.MedicineDetailPayload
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

    suspend fun findVariants(
        query: String,
        settings: AppSettings,
    ): ApiResult<VariantSearchPayload> {
        val systemPrompt = """
            You are MediDesk BD, a strict clinical pharmacy reference assistant focused exclusively on the Bangladeshi pharmaceutical market (DGDA-registered brands and generics).
            Rules:
            - Never invent fake brand names or fake strengths.
            - List real, widely marketed strengths and dosage forms available in Bangladesh for the queried brand OR generic name.
            - If the user enters a generic name (e.g., Montelukast, Paracetamol, Esomeprazole), list the most prominent Bangladeshi representative brand or the generic itself across each available strength and dosage form.
            - Include manufacturer name when known (e.g., Square, Beximco, Incepta, Renata, ACME, Opsonin, Healthcare, Aristopharma, Drug International, SK+F).
            - Include approximate unit price in BDT only if reasonably known (format like "৳16.00/pc" or omit/null if uncertain).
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

        return when (val raw = executeChatCompletion(systemPrompt, userPrompt, settings)) {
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

    suspend fun getMedicineDetail(
        variant: VariantSuggestion,
        settings: AppSettings,
    ): ApiResult<MedicineDetailPayload> {
        val systemPrompt = """
            You are MediDesk BD, a strict clinical pharmacy counter reference for Bangladesh (DGDA / Bangladeshi pharmaceutical brands, inspired by DIMS).
            Rules:
            - Focus strictly on the Bangladeshi pharmaceutical market.
            - NEVER invent fake brand names. Only list real Bangladeshi pharmaceutical brands with the EXACT SAME active generic ingredient, strength, and dosage form.
            - Include accurate pharmaceutical company names (e.g., Square Pharmaceuticals, Beximco Pharma, Incepta, Renata, ACME, Opsonin, Healthcare Pharmaceuticals, Aristopharma, SK+F, Drug International, Radiant, Popular).
            - Clearly mark uncertain unit prices by setting "priceUncertain": true and using "approxMrpBdt": "Est. ~৳X.XX/pc" or "Price unavailable".
            - Keep "uses" concise: 2 to 4 plain-language bullets suitable for quick counter reference.
            - For "adultDose": provide standard daily dosage, frequency, and timing.
            - For "childDose": provide age-based pediatric dosing ONLY if standard and safe for this generic & strength. Otherwise set "isAvailable": false and "summary": "Not recommended / Consult a physician for pediatric dosing."
            - Language rule: ${if (settings.language == com.example.data.model.AppLanguage.BN) "Write 'uses', 'adultDose', 'childDose', and 'dataNote' in clear, natural Bengali (বাংলা), while keeping brand names, generic names, strengths, and company names in English for accurate pharmacy dispensing." else "Write all text in clear, plain English."}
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
                  "approxMrpBdt": "string (e.g., ৳16.00/pc or Price unavailable)",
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
            append("Provide the complete MediDesk BD pharmacy sheet for:\n")
            append("Brand: ${variant.brandName}\n")
            if (variant.genericName.isNotBlank()) append("Generic: ${variant.genericName}\n")
            if (variant.strength.isNotBlank()) append("Strength: ${variant.strength}\n")
            if (variant.dosageForm.isNotBlank()) append("Dosage Form: ${variant.dosageForm}\n")
            if (variant.manufacturer.isNotBlank()) append("Manufacturer: ${variant.manufacturer}\n")
        }

        return when (val raw = executeChatCompletion(systemPrompt, userPrompt, settings)) {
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

    private suspend fun executeChatCompletion(
        systemPrompt: String,
        userPrompt: String,
        settings: AppSettings,
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext ApiResult.Failure(LookupError.MissingApiKey)
        }

        val modelId = settings.effectiveModelId
        val payload = JSONObject().apply {
            put("model", modelId)
            put("temperature", 0.1)
            put(
                "response_format",
                JSONObject().put("type", "json_object"),
            )
            if (settings.webSearchEnabled) {
                put(
                    "plugins",
                    JSONArray().put(JSONObject().put("id", "web")),
                )
            }
            put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", systemPrompt),
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", userPrompt),
                    ),
            )
        }

        val requestBody = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url(OPENROUTER_ENDPOINT)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("HTTP-Referer", "https://medideskbd.app")
            .addHeader("X-Title", "MediDesk BD")
            .post(requestBody)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = extractOpenRouterError(bodyString)
                    val mapped = when (response.code) {
                        401, 403 -> LookupError.Unauthorized(errorMsg)
                        402 -> LookupError.OutOfCredits(errorMsg)
                        429 -> LookupError.RateLimited(errorMsg)
                        else -> LookupError.Server(response.code, errorMsg)
                    }
                    return@withContext ApiResult.Failure(mapped)
                }

                val root = JSONObject(bodyString)
                val returnedModel = root.optString("model").ifBlank { modelId }
                val choices = root.optJSONArray("choices")
                val firstChoice = choices?.optJSONObject(0)
                val message = firstChoice?.optJSONObject("message")
                val content = message?.optString("content").orEmpty()

                if (content.isBlank()) {
                    return@withContext ApiResult.Failure(
                        LookupError.Parse("OpenRouter returned an empty message body."),
                    )
                }
                ApiResult.Success(content, returnedModel, settings.webSearchEnabled)
            }
        } catch (e: IOException) {
            ApiResult.Failure(LookupError.Network(e.message.orEmpty()))
        } catch (e: Exception) {
            ApiResult.Failure(LookupError.Parse(e.message.orEmpty()))
        }
    }

    private fun extractOpenRouterError(body: String): String {
        return try {
            val json = JSONObject(body)
            val errObj = json.optJSONObject("error")
            errObj?.optString("message").orEmpty().ifBlank { json.optString("message") }
        } catch (_: Exception) {
            body.take(180)
        }
    }

    private fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            val withoutOpening = trimmed.substringAfter("\n", trimmed)
            return withoutOpening.removeSuffix("```").trim()
        }
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            trimmed.substring(start, end + 1)
        } else {
            trimmed
        }
    }

    companion object {
        private const val OPENROUTER_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
