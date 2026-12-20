package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class VariantSuggestion(
    @Json(name = "brandName") val brandName: String = "",
    @Json(name = "genericName") val genericName: String = "",
    @Json(name = "strength") val strength: String = "",
    @Json(name = "dosageForm") val dosageForm: String = "",
    @Json(name = "manufacturer") val manufacturer: String = "",
    @Json(name = "approxMrpBdt") val approxMrpBdt: String? = null,
    @Json(name = "dar") val dar: String? = null,
    @Json(name = "catalogGenericId") val catalogGenericId: Int? = null,
    @Json(name = "catalogBrandId") val catalogBrandId: Int? = null,
) {
    val displayTitle: String
        get() = listOf(brandName, strength, dosageForm)
            .filter { it.isNotBlank() }
            .joinToString(" ")

    val cacheKey: String
        get() = listOf(brandName, genericName, strength, dosageForm)
            .joinToString("|")
            .lowercase()
            .trim()
            .replace(Regex("\\s+"), " ")
}

@JsonClass(generateAdapter = true)
data class VariantSearchPayload(
    @Json(name = "query") val query: String = "",
    @Json(name = "variants") val variants: List<VariantSuggestion> = emptyList(),
    @Json(name = "note") val note: String? = null,
)

@JsonClass(generateAdapter = true)
data class AlternativeBrand(
    @Json(name = "brandName") val brandName: String = "",
    @Json(name = "strengthAndForm") val strengthAndForm: String = "",
    @Json(name = "company") val company: String = "",
    @Json(name = "approxMrpBdt") val approxMrpBdt: String = "Price unavailable",
    @Json(name = "priceUncertain") val priceUncertain: Boolean = false,
    @Json(name = "dar") val dar: String? = null,
)

@JsonClass(generateAdapter = true)
data class DosageSection(
    @Json(name = "isAvailable") val isAvailable: Boolean = true,
    @Json(name = "summary") val summary: String = "",
    @Json(name = "timing") val timing: String? = null,
    @Json(name = "note") val note: String? = null,
)

@JsonClass(generateAdapter = true)
data class MedicineDetailPayload(
    @Json(name = "searchedBrand") val searchedBrand: String = "",
    @Json(name = "genericName") val genericName: String = "",
    @Json(name = "strength") val strength: String = "",
    @Json(name = "dosageForm") val dosageForm: String = "",
    @Json(name = "therapeuticClass") val therapeuticClass: String = "",
    @Json(name = "alternatives") val alternatives: List<AlternativeBrand> = emptyList(),
    @Json(name = "uses") val uses: List<String> = emptyList(),
    @Json(name = "adultDose") val adultDose: DosageSection = DosageSection(),
    @Json(name = "childDose") val childDose: DosageSection = DosageSection(
        isAvailable = false,
        summary = "Not recommended / Consult a physician for pediatric dosing.",
    ),
    @Json(name = "dataNote") val dataNote: String? = null,
    @Json(name = "dar") val dar: String? = null,
    @Json(name = "pregnancyCategory") val pregnancyCategory: String? = null,
    @Json(name = "sideEffects") val sideEffects: String? = null,
    @Json(name = "contraindications") val contraindications: String? = null,
)

data class CachedMedicineRecord(
    val cacheKey: String,
    val detail: MedicineDetailPayload,
    val isBookmarked: Boolean,
    val lastAccessedAt: Long,
    val updatedAt: Long,
    val sourceModel: String,
    val webGrounded: Boolean,
    val loadedFromCache: Boolean,
)

data class CachedVariantQueryResult(
    val query: String,
    val variants: List<VariantSuggestion>,
    val note: String?,
    val updatedAt: Long,
    val sourceModel: String,
    val webGrounded: Boolean,
    val loadedFromCache: Boolean,
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class AppLanguage(val code: String, val nativeName: String) {
    EN("en", "English"),
    BN("bn", "বাংলা"),
}

data class ModelPreset(
    val id: String,
    val label: String,
    val subtitle: String,
)

object OpenRouterPresets {
    val DEFAULT_MODEL = "openrouter/auto"

    val presets = listOf(
        ModelPreset(
            id = "openrouter/auto",
            label = "openrouter/auto",
            subtitle = "Default — balanced speed & accuracy",
        ),
        ModelPreset(
            id = "google/gemini-2.5-flash",
            label = "google/gemini-2.5-flash",
            subtitle = "Fast & low-cost",
        ),
        ModelPreset(
            id = "deepseek/deepseek-chat",
            label = "deepseek/deepseek-chat",
            subtitle = "Strong pharmacology recall",
        ),
    )
}

data class AppSettings(
    val apiKey: String = "",
    val selectedModelPreset: String = OpenRouterPresets.DEFAULT_MODEL,
    val useCustomModel: Boolean = false,
    val customModelId: String = "",
    val webSearchEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.EN,
) {
    val effectiveModelId: String
        get() = if (useCustomModel && customModelId.isNotBlank()) {
            customModelId.trim()
        } else {
            selectedModelPreset.ifBlank { OpenRouterPresets.DEFAULT_MODEL }
        }

    val hasApiKey: Boolean
        get() = apiKey.trim().isNotEmpty()
}

sealed class LookupError(val title: String, val message: String) {
    data object MissingApiKey : LookupError(
        title = "OpenRouter API Key Needed",
        message = "Add your OpenRouter API key in Settings to search live Bangladeshi medicines. Cached items still open instantly offline.",
    )

    data class Unauthorized(val detail: String) : LookupError(
        title = "Invalid API Key",
        message = detail.ifBlank { "OpenRouter rejected your API key (401/403). Please verify it in Settings." },
    )

    data class OutOfCredits(val detail: String) : LookupError(
        title = "Out of OpenRouter Credits",
        message = detail.ifBlank { "Your OpenRouter account returned 402 (insufficient credits). Top up credits or switch to another key." },
    )

    data class RateLimited(val detail: String) : LookupError(
        title = "Rate Limited (429)",
        message = detail.ifBlank { "Too many requests were sent to OpenRouter. Please wait a few seconds and retry." },
    )

    data class Network(val detail: String) : LookupError(
        title = "Connection Issue",
        message = detail.ifBlank { "Could not reach OpenRouter. Check your internet connection." },
    )

    data class Server(val code: Int, val detail: String) : LookupError(
        title = "OpenRouter Error ($code)",
        message = detail.ifBlank { "OpenRouter returned HTTP $code. Try again or pick another model in Settings." },
    )

    data class Parse(val detail: String) : LookupError(
        title = "Unexpected AI Response",
        message = detail.ifBlank { "Could not read structured medicine data from the AI response. Try Refresh or another model." },
    )
}

@JsonClass(generateAdapter = true)
data class MediDeskBackup(
    @Json(name = "schemaVersion") val schemaVersion: Int = 1,
    @Json(name = "exportedAt") val exportedAt: Long = System.currentTimeMillis(),
    @Json(name = "medicines") val medicines: List<BackupMedicineEntry> = emptyList(),
    @Json(name = "variantQueries") val variantQueries: List<BackupVariantEntry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class BackupMedicineEntry(
    @Json(name = "cacheKey") val cacheKey: String,
    @Json(name = "detail") val detail: MedicineDetailPayload,
    @Json(name = "isBookmarked") val isBookmarked: Boolean = false,
    @Json(name = "lastAccessedAt") val lastAccessedAt: Long = System.currentTimeMillis(),
    @Json(name = "updatedAt") val updatedAt: Long = System.currentTimeMillis(),
    @Json(name = "sourceModel") val sourceModel: String = "",
    @Json(name = "webGrounded") val webGrounded: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class BackupVariantEntry(
    @Json(name = "normalizedQuery") val normalizedQuery: String,
    @Json(name = "displayQuery") val displayQuery: String,
    @Json(name = "payload") val payload: VariantSearchPayload,
    @Json(name = "updatedAt") val updatedAt: Long = System.currentTimeMillis(),
    @Json(name = "sourceModel") val sourceModel: String = "",
    @Json(name = "webGrounded") val webGrounded: Boolean = false,
)
