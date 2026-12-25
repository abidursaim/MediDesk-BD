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
    @Json(name = "packInfo") val packInfo: String? = null,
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
            .joinToString("|") { it.lowercase().trim().replace(Regex("\\s+"), " ") }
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
    @Json(name = "packInfo") val packInfo: String? = null,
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
    @Json(name = "approxMrpBdt") val approxMrpBdt: String? = null,
    @Json(name = "packInfo") val packInfo: String? = null,
)

/**
 * Structured OpenRouter response for both "Search via AI" and "AI Chatbot".
 * Enforces:
 *  - Disease query:
 *      1. Normal medicine usage with common brands (`normalMedicines`)
 *      2. Intense / strong medicines (`intenseMedicines`)
 *      3. Brief dosage (`adultDose` / `childDose`)
 *  - Brand/Generic query:
 *      1. Common brands (`normalMedicines`, plus `intenseMedicines` if stronger options exist)
 *      2. Medicine reasons brief (`reasonsBrief`)
 *      3. Brief dosage (`adultDose` / `childDose`)
 */
@JsonClass(generateAdapter = true)
data class AiGuidedMedicineItem(
    @Json(name = "brandName") val brandName: String = "",
    @Json(name = "genericName") val genericName: String = "",
    @Json(name = "strength") val strength: String = "",
    @Json(name = "dosageForm") val dosageForm: String = "",
    @Json(name = "company") val company: String = "",
    @Json(name = "approxMrpBdt") val approxMrpBdt: String? = null,
    @Json(name = "roleNote") val roleNote: String? = null,
)

@JsonClass(generateAdapter = true)
data class AiGuidedResponse(
    @Json(name = "queryType") val queryType: String = "disease", // "disease" | "medicine" | "general"
    @Json(name = "title") val title: String = "",
    @Json(name = "summary") val summary: String = "",
    @Json(name = "normalMedicines") val normalMedicines: List<AiGuidedMedicineItem> = emptyList(),
    @Json(name = "intenseMedicines") val intenseMedicines: List<AiGuidedMedicineItem> = emptyList(),
    @Json(name = "medicines") val medicines: List<AiGuidedMedicineItem> = emptyList(),
    @Json(name = "reasonsBrief") val reasonsBrief: List<String> = emptyList(),
    @Json(name = "adultDose") val adultDose: DosageSection = DosageSection(),
    @Json(name = "childDose") val childDose: DosageSection = DosageSection(
        isAvailable = false,
        summary = "Not recommended / Consult a physician for pediatric dosing.",
    ),
    @Json(name = "cautionNote") val cautionNote: String? = null,
) {
    val resolvedNormalMedicines: List<AiGuidedMedicineItem>
        get() = normalMedicines.ifEmpty { medicines }

    val resolvedIntenseMedicines: List<AiGuidedMedicineItem>
        get() = intenseMedicines
}

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val structured: AiGuidedResponse? = null,
    val modelUsed: String = "",
    val webGrounded: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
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

data class CompanySummary(
    val companyId: Int,
    val name: String,
    val brandCount: Int,
    val genericCount: Int,
)

enum class SearchMode {
    BRAND,
    GENERIC,
    COMPANY,
    AI_SEARCH,
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class FontScaleMode(val scaleFactor: Float) {
    COMPACT(0.92f),
    STANDARD(1.0f),
    LARGE(1.12f),
}

enum class AppLanguage(val code: String, val nativeName: String) {
    EN("en", "English"),
    BN("bn", "বাংলা"),
}

@JsonClass(generateAdapter = true)
data class ModelPreset(
    @Json(name = "id") val id: String,
    @Json(name = "label") val label: String,
    @Json(name = "subtitle") val subtitle: String,
)

object OpenRouterPresets {
    const val DEFAULT_MODEL = "openrouter/auto"

    val presets = listOf(
        ModelPreset(
            id = "openrouter/auto",
            label = "openrouter/auto",
            subtitle = "Default — balanced speed & accuracy",
        ),
        ModelPreset(
            id = "google/gemini-2.5-flash",
            label = "google/gemini-2.5-flash",
            subtitle = "Google • Fast & low-cost clinical JSON",
        ),
        ModelPreset(
            id = "google/gemini-2.5-pro",
            label = "google/gemini-2.5-pro",
            subtitle = "Google • Deep clinical reasoning",
        ),
        ModelPreset(
            id = "deepseek/deepseek-chat",
            label = "deepseek/deepseek-chat",
            subtitle = "DeepSeek • Strong pharmacology recall",
        ),
        ModelPreset(
            id = "deepseek/deepseek-r1",
            label = "deepseek/deepseek-r1",
            subtitle = "DeepSeek • Step-by-step reasoning",
        ),
        ModelPreset(
            id = "openai/gpt-4o-mini",
            label = "openai/gpt-4o-mini",
            subtitle = "OpenAI • Reliable structured formatting",
        ),
        ModelPreset(
            id = "openai/gpt-4.1-mini",
            label = "openai/gpt-4.1-mini",
            subtitle = "OpenAI • Crisp fast clinical summaries",
        ),
        ModelPreset(
            id = "anthropic/claude-3.5-haiku",
            label = "anthropic/claude-3.5-haiku",
            subtitle = "Anthropic • High-precision concise guidance",
        ),
        ModelPreset(
            id = "anthropic/claude-3.7-sonnet",
            label = "anthropic/claude-3.7-sonnet",
            subtitle = "Anthropic • Nuanced clinical analysis",
        ),
        ModelPreset(
            id = "meta-llama/llama-3.3-70b-instruct",
            label = "meta-llama/llama-3.3-70b-instruct",
            subtitle = "Meta Llama 3.3 70B • Open weights",
        ),
        ModelPreset(
            id = "qwen/qwen-2.5-72b-instruct",
            label = "qwen/qwen-2.5-72b-instruct",
            subtitle = "Qwen 2.5 72B • Multilingual & accurate",
        ),
        ModelPreset(
            id = "mistralai/mistral-small-3.1-24b-instruct:free",
            label = "mistralai/mistral-small-3.1-24b-instruct:free",
            subtitle = "Mistral • Free tier",
        ),
    )
}

@JsonClass(generateAdapter = true)
data class ModelListCache(
    @Json(name = "models") val models: List<ModelPreset> = emptyList(),
)

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0L,
    val isReleaseBuild: Boolean = false,
)

data class AppUpdateInfo(
    val currentVersion: String,
    val latestTag: String,
    val releaseName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val htmlUrl: String,
    val hasUpdate: Boolean,
    val sha256SumsUrl: String? = null,
    val apkAssets: List<ReleaseApkAsset> = emptyList(),
    val selectedAssetName: String? = null,
    val selectedAssetSizeBytes: Long = 0L,
    val isDirectApk: Boolean = false,
    val isReleaseAsset: Boolean = false,
    val checkedAt: Long = System.currentTimeMillis(),
)

enum class UpdateConflictReason {
    SIGNATURE_MISMATCH,
    PACKAGE_NAME_MISMATCH,
    VERSION_DOWNGRADE,
    INVALID_APK,
    CHECKSUM_MISMATCH,
}

sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState
    data class Downloading(
        val assetName: String,
        val progress: Float?,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : AppUpdateDownloadState
    data class Verifying(val assetName: String) : AppUpdateDownloadState
    data class ReadyToInstall(
        val apkFilePath: String,
        val assetName: String,
        val versionName: String,
        val versionCode: Long,
        val sha256Verified: Boolean?,
    ) : AppUpdateDownloadState
    data class PermissionRequired(
        val apkFilePath: String,
        val assetName: String,
        val versionName: String,
        val versionCode: Long,
        val sha256Verified: Boolean?,
    ) : AppUpdateDownloadState
    data class ConflictDetected(
        val apkFilePath: String,
        val assetName: String,
        val reason: UpdateConflictReason,
        val installedVersion: String,
        val incomingVersion: String,
        val installedSigShort: String,
        val incomingSigShort: String,
        val releaseUrl: String,
        val alternateAsset: ReleaseApkAsset? = null,
    ) : AppUpdateDownloadState
    data class Error(
        val message: String,
        val releaseUrl: String,
    ) : AppUpdateDownloadState
}

data class AppSettings(
    val apiKey: String = "",
    val selectedModelPreset: String = OpenRouterPresets.DEFAULT_MODEL,
    val useCustomModel: Boolean = false,
    val customModelId: String = "",
    val webSearchEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.EN,
    val autoCheckAppUpdates: Boolean = true,
    val autoUpdateDatabase: Boolean = true,
    val autoUpdateAiModels: Boolean = true,
    val githubRepo: String = "abidursaim/MediDesk-BD",
    val showPrices: Boolean = true,
    val showSafetyNotes: Boolean = true,
    val saveHistory: Boolean = true,
    val fontScale: FontScaleMode = FontScaleMode.STANDARD,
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
        message = "Add your OpenRouter API key in Settings to unlock AI Search and AI Chatbot.",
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
