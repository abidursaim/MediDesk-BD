package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.data.local.CatalogStats
import com.example.data.local.DatabaseVerificationReport
import com.example.data.local.SyncMetadata
import com.example.data.model.AiProvider
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.DEFAULT_REMOTE_CATALOG_URL
import com.example.data.model.FontScaleMode
import com.example.data.model.ModelPreset
import com.example.data.model.OpenRouterPresets
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.ThemeMode
import com.example.data.remote.AppUpdaterClient
import com.example.data.remote.CatalogDataSource
import com.example.data.remote.CatalogSyncProgress
import com.example.data.remote.MultiSourceSyncProgress
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GITHUB_REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

@Composable
fun SettingsDialog(
    initialSettings: AppSettings,
    modelPresets: List<ModelPreset>,
    modelPresetsByProvider: Map<AiProvider, List<ModelPreset>> = emptyMap(),
    catalogStats: CatalogStats,
    syncMetadata: SyncMetadata,
    verificationReport: DatabaseVerificationReport? = null,
    isVerifyingDatabases: Boolean = false,
    roomCatalogCount: Int = 0,
    catalogSyncProgress: CatalogSyncProgress? = null,
    cachedCount: Int,
    isCheckingAppUpdate: Boolean,
    isSyncingDb: Boolean,
    isUpdatingAi: Boolean,
    appUpdateInfo: AppUpdateInfo? = null,
    appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onCheckAppUpdateNow: (String) -> Unit,
    onStartInAppUpdate: (ReleaseApkAsset?) -> Unit = {},
    onCancelInAppUpdate: () -> Unit = {},
    onInstallDownloadedApk: (String) -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    onOpenReleasePage: (String) -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    onSyncDbNow: (String) -> Unit,
    onUpdateAiNow: (AiProvider, String) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onVerifyOfflineDb: () -> Unit,
    onClearCache: () -> Unit,
    selectedCatalogSources: Set<CatalogDataSource> = CatalogDataSource.entries.toSet(),
    multiSourceSyncProgress: MultiSourceSyncProgress? = null,
    onToggleCatalogSource: (CatalogDataSource) -> Unit = {},
    onStartFullMultiSourceSync: (String) -> Unit = {},
    onPauseOrResumeFullSync: () -> Unit = {},
    onCancelFullSync: () -> Unit = {},
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current

    var selectedProvider by remember { mutableStateOf(initialSettings.aiProvider) }
    var providerKeys by remember {
        mutableStateOf(
            AiProvider.entries.associateWith { initialSettings.apiKeyFor(it) },
        )
    }
    var providerPresets by remember {
        mutableStateOf(
            AiProvider.entries.associateWith { initialSettings.modelPresetFor(it) },
        )
    }
    var providerUseCustom by remember {
        mutableStateOf(
            AiProvider.entries.associateWith { initialSettings.useCustomModelFor(it) },
        )
    }
    var providerCustomIds by remember {
        mutableStateOf(
            AiProvider.entries.associateWith { initialSettings.customModelIdFor(it) },
        )
    }

    val apiKey = providerKeys[selectedProvider].orEmpty()
    val selectedPreset = providerPresets[selectedProvider] ?: selectedProvider.defaultModelId
    val useCustomModel = providerUseCustom[selectedProvider] ?: false
    val customModelId = providerCustomIds[selectedProvider].orEmpty()
    val activeProviderPresets = modelPresetsByProvider[selectedProvider]?.takeIf { it.isNotEmpty() }
        ?: if (selectedProvider == initialSettings.aiProvider && modelPresets.isNotEmpty()) {
            modelPresets
        } else {
            OpenRouterPresets.presetsFor(selectedProvider)
        }

    var showApiKey by remember { mutableStateOf(false) }
    var customModelError by remember { mutableStateOf<String?>(null) }
    var modelSearchQuery by remember { mutableStateOf("") }
    var modelFilterTab by remember { mutableStateOf("all") } // "all" | "recommended" | "free"
    var webSearchEnabled by remember { mutableStateOf(initialSettings.webSearchEnabled) }
    var themeMode by remember { mutableStateOf(initialSettings.themeMode) }
    var language by remember { mutableStateOf(initialSettings.language) }
    var fontScale by remember { mutableStateOf(initialSettings.fontScale) }

    var autoCheckAppUpdates by remember { mutableStateOf(initialSettings.autoCheckAppUpdates) }
    var autoUpdateDatabase by remember { mutableStateOf(initialSettings.autoUpdateDatabase) }
    var autoUpdateAiModels by remember { mutableStateOf(initialSettings.autoUpdateAiModels) }
    var githubRepo by remember { mutableStateOf(initialSettings.githubRepo) }
    var githubRepoError by remember { mutableStateOf<String?>(null) }
    var remoteCatalogUrl by remember { mutableStateOf(initialSettings.remoteCatalogUrl) }
    var remoteCatalogUrlError by remember { mutableStateOf<String?>(null) }

    var showPrices by remember { mutableStateOf(initialSettings.showPrices) }
    var showSafetyNotes by remember { mutableStateOf(initialSettings.showSafetyNotes) }
    var saveHistory by remember { mutableStateOf(initialSettings.saveHistory) }

    var confirmClearCache by remember { mutableStateOf(false) }

    val hasEnteredKey = apiKey.trim().isNotEmpty()
    val supportsWebGrounding = selectedProvider.supportsWebGrounding

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, semantic.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("settings_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            color = semantic.logoBackdrop,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (semantic.isDark) 0.3f else 0.14f)),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.app_logo),
                                contentDescription = strings.appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        Column {
                            Text(
                                text = strings.settingsTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "MediDesk v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("settings_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.settingsClose,
                        )
                    }
                }
                HorizontalDivider(color = semantic.subtleDivider)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // 1. Language, Theme & Counter Text Size
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.settingsLanguageLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppLanguage.entries.forEachIndexed { index, lang ->
                                SegmentedButton(
                                    selected = language == lang,
                                    onClick = { language = lang },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = AppLanguage.entries.size,
                                    ),
                                    modifier = Modifier.testTag("settings_lang_${lang.code}"),
                                ) {
                                    Text(lang.nativeName)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.settingsAppearanceLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                val label = when (mode) {
                                    ThemeMode.SYSTEM -> strings.settingsThemeSystem
                                    ThemeMode.LIGHT -> strings.settingsThemeLight
                                    ThemeMode.DARK -> strings.settingsThemeDark
                                }
                                SegmentedButton(
                                    selected = themeMode == mode,
                                    onClick = { themeMode = mode },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ThemeMode.entries.size,
                                    ),
                                    modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}"),
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.settingsFontScaleLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            FontScaleMode.entries.forEachIndexed { index, scale ->
                                val label = when (scale) {
                                    FontScaleMode.COMPACT -> strings.settingsFontCompact
                                    FontScaleMode.STANDARD -> strings.settingsFontStandard
                                    FontScaleMode.LARGE -> strings.settingsFontLarge
                                }
                                SegmentedButton(
                                    selected = fontScale == scale,
                                    onClick = { fontScale = scale },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = FontScaleMode.entries.size,
                                    ),
                                    modifier = Modifier.testTag("font_scale_${scale.name.lowercase()}"),
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 2. Multi-Provider AI Config (OpenRouter, Gemini, OpenAI, Claude)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.settingsAiProviderLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AiProvider.entries.forEachIndexed { index, provider ->
                                val hasSavedKeyForTab = providerKeys[provider]?.trim().orEmpty().isNotEmpty()
                                SegmentedButton(
                                    selected = selectedProvider == provider,
                                    onClick = {
                                        selectedProvider = provider
                                        showApiKey = false
                                        modelSearchQuery = ""
                                        if (provider != AiProvider.OPENROUTER && modelFilterTab == "free") {
                                            modelFilterTab = "all"
                                        }
                                        customModelError = null
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = AiProvider.entries.size,
                                    ),
                                    modifier = Modifier.testTag("settings_ai_provider_${provider.id}"),
                                ) {
                                    Text(
                                        text = if (hasSavedKeyForTab) "${provider.displayName} •" else provider.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "${selectedProvider.displayName} ${strings.settingsApiKeyLabel}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { updatedKey ->
                                providerKeys = providerKeys.toMutableMap().apply {
                                    put(selectedProvider, updatedKey)
                                }
                            },
                            placeholder = { Text(selectedProvider.keyPlaceholder) },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                            ),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showApiKey = !showApiKey },
                                    modifier = Modifier.testTag("settings_toggle_key_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showApiKey) strings.settingsHideKey else strings.settingsShowKey,
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_api_key_input"),
                        )
                        Text(
                            text = strings.settingsApiKeyNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Refined Searchable AI Model Selector (visible always; disabled until API key is entered)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (hasEnteredKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "${strings.settingsModelLabel} (${activeProviderPresets.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasEnteredKey) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                )
                            }
                            TextButton(
                                onClick = { onUpdateAiNow(selectedProvider, apiKey.trim()) },
                                enabled = (hasEnteredKey || selectedProvider == AiProvider.OPENROUTER) && !isUpdatingAi,
                                modifier = Modifier.testTag("settings_update_ai_now_button"),
                            ) {
                                if (isUpdatingAi) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(strings.settingsUpdateAiNow)
                            }
                        }

                        if (!hasEnteredKey) {
                            Surface(
                                color = semantic.cautionBg.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, semantic.cautionText.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_ai_locked_hint"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = semantic.cautionText,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = strings.settingsAiLockedHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.cautionText,
                                    )
                                }
                            }
                        }

                        val activeModelLabel = if (useCustomModel && customModelId.isNotBlank()) {
                            customModelId.trim()
                        } else {
                            selectedPreset
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (hasEnteredKey) 0.55f else 0.28f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (hasEnteredKey) 0.35f else 0.16f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (hasEnteredKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = activeModelLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasEnteredKey) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = modelSearchQuery,
                            onValueChange = { modelSearchQuery = it },
                            enabled = hasEnteredKey,
                            placeholder = {
                                Text(
                                    text = strings.settingsModelSearchPlaceholder,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (modelSearchQuery.isNotEmpty() && hasEnteredKey) {
                                    IconButton(
                                        onClick = { modelSearchQuery = "" },
                                        modifier = Modifier.testTag("settings_model_search_clear_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = strings.actionClear,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_model_search_input"),
                        )

                        // Quick Filter Tabs: All / Recommended / Free (OpenRouter)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val tabs = buildList {
                                add("all" to strings.settingsModelsAll)
                                add("recommended" to strings.settingsModelsRecommended)
                                if (selectedProvider == AiProvider.OPENROUTER) {
                                    add("free" to strings.settingsModelsFree)
                                }
                            }
                            tabs.forEach { (tabId, tabLabel) ->
                                val isTabSelected = modelFilterTab == tabId
                                Surface(
                                    onClick = { modelFilterTab = tabId },
                                    enabled = hasEnteredKey,
                                    color = when {
                                        !hasEnteredKey -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        isTabSelected -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("model_filter_tab_$tabId"),
                                ) {
                                    Text(
                                        text = tabLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            !hasEnteredKey -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            isTabSelected -> MaterialTheme.colorScheme.onPrimary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        val qModel = modelSearchQuery.trim().lowercase()
                        val filteredPresets = remember(activeProviderPresets, modelFilterTab, qModel) {
                            activeProviderPresets.filter { preset ->
                                val matchesTab = when (modelFilterTab) {
                                    "recommended" -> preset.id == "openrouter/auto" ||
                                        preset.subtitle.contains("Recommended", ignoreCase = true) ||
                                        preset.subtitle.contains("Default", ignoreCase = true)
                                    "free" -> preset.id.contains(":free", ignoreCase = true) ||
                                        preset.subtitle.contains("free", ignoreCase = true)
                                    else -> true
                                }
                                val matchesQuery = qModel.isEmpty() ||
                                    preset.id.lowercase().contains(qModel) ||
                                    preset.label.lowercase().contains(qModel) ||
                                    preset.subtitle.lowercase().contains(qModel)
                                matchesTab && matchesQuery
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (filteredPresets.isEmpty()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = strings.settingsModelsNoMatch,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (qModel.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                providerUseCustom = providerUseCustom.toMutableMap().apply { put(selectedProvider, true) }
                                                providerCustomIds = providerCustomIds.toMutableMap().apply { put(selectedProvider, modelSearchQuery.trim()) }
                                                customModelError = null
                                            },
                                            enabled = hasEnteredKey,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("model_use_typed_custom_button"),
                                        ) {
                                            Text(strings.settingsUseCustomTyped(modelSearchQuery.trim()))
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 80.dp, max = 210.dp)
                                        .testTag("settings_model_list"),
                                ) {
                                    items(
                                        items = filteredPresets,
                                        key = { it.id },
                                    ) { preset ->
                                        val isSelected = !useCustomModel && selectedPreset == preset.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = hasEnteredKey) {
                                                    providerUseCustom = providerUseCustom.toMutableMap().apply { put(selectedProvider, false) }
                                                    providerPresets = providerPresets.toMutableMap().apply { put(selectedProvider, preset.id) }
                                                    customModelError = null
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                                .testTag("model_preset_${preset.id.replace('/', '_').replace(':', '_')}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                enabled = hasEnteredKey,
                                                onClick = {
                                                    providerUseCustom = providerUseCustom.toMutableMap().apply { put(selectedProvider, false) }
                                                    providerPresets = providerPresets.toMutableMap().apply { put(selectedProvider, preset.id) }
                                                    customModelError = null
                                                },
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = preset.label,
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontFamily = JetBrainsMonoFamily,
                                                    ),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasEnteredKey) {
                                                        MaterialTheme.colorScheme.onSurface
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = preset.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (hasEnteredKey) {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = semantic.subtleDivider)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = hasEnteredKey) {
                                    providerUseCustom = providerUseCustom.toMutableMap().apply {
                                        put(selectedProvider, !useCustomModel)
                                    }
                                    customModelError = null
                                }
                                .padding(vertical = 2.dp)
                                .testTag("model_preset_custom"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = useCustomModel,
                                enabled = hasEnteredKey,
                                onClick = {
                                    providerUseCustom = providerUseCustom.toMutableMap().apply {
                                        put(selectedProvider, true)
                                    }
                                    customModelError = null
                                },
                            )
                            Text(
                                text = strings.settingsCustomModelLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasEnteredKey) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                },
                            )
                        }
                        if (useCustomModel) {
                            OutlinedTextField(
                                value = customModelId,
                                onValueChange = { nextId ->
                                    providerCustomIds = providerCustomIds.toMutableMap().apply {
                                        put(selectedProvider, nextId)
                                    }
                                    customModelError = null
                                },
                                enabled = hasEnteredKey,
                                isError = customModelError != null,
                                supportingText = customModelError?.let { err -> { Text(err) } },
                                placeholder = { Text(selectedProvider.defaultModelId) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_custom_model_input"),
                            )
                        }

                        val groundingEnabled = hasEnteredKey && supportsWebGrounding
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (groundingEnabled) 0.7f else 0.4f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = webSearchEnabled && supportsWebGrounding,
                                        enabled = groundingEnabled,
                                        role = Role.Switch,
                                        onValueChange = { webSearchEnabled = it },
                                    )
                                    .padding(14.dp)
                                    .testTag("settings_web_grounding_switch"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = if (groundingEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.settingsWebGrounding,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (groundingEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    )
                                    Text(
                                        text = if (supportsWebGrounding) {
                                            strings.settingsWebGroundingDesc
                                        } else {
                                            strings.settingsWebGroundingUnsupported(selectedProvider.displayName)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (groundingEnabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    )
                                }
                                Switch(
                                    checked = webSearchEnabled && supportsWebGrounding,
                                    enabled = groundingEnabled,
                                    onCheckedChange = null,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 3. App, Database & AI Updates
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = strings.settingsUpdatesTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("settings_installed_version_badge"),
                            ) {
                                val variant = if (BuildConfig.DEBUG) "Debug" else "Release"
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} · $variant",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }

                        if (appUpdateInfo != null && appUpdateInfo.hasUpdate) {
                            InAppUpdateBanner(
                                updateInfo = appUpdateInfo,
                                downloadState = appUpdateDownloadState,
                                onStartDownload = onStartInAppUpdate,
                                onCancelDownload = onCancelInAppUpdate,
                                onInstallApk = onInstallDownloadedApk,
                                onOpenInstallPermissionSettings = onOpenInstallPermissionSettings,
                                onOpenReleasePage = onOpenReleasePage,
                                onDismiss = onDismissUpdateBanner,
                            )
                        }

                        SettingSwitchRow(
                            title = strings.settingsAutoAppUpdate,
                            subtitle = strings.settingsAutoAppUpdateDesc,
                            checked = autoCheckAppUpdates,
                            onCheckedChange = { autoCheckAppUpdates = it },
                            testTag = "settings_auto_app_update_switch",
                        )

                        SettingSwitchRow(
                            title = strings.settingsAutoDbUpdate,
                            subtitle = "${strings.settingsAutoDbUpdateDesc} (${syncMetadata.remoteDbVersion})",
                            checked = autoUpdateDatabase,
                            onCheckedChange = { autoUpdateDatabase = it },
                            testTag = "settings_auto_db_update_switch",
                        )

                        VerifiedDatabaseInfoCard(
                            report = verificationReport,
                            catalogStats = catalogStats,
                            cachedCount = cachedCount,
                            savedKeysCount = providerKeys.count { it.value.trim().isNotEmpty() },
                            totalModelPresets = AiProvider.entries.sumOf { provider ->
                                modelPresetsByProvider[provider]?.size ?: OpenRouterPresets.presetsFor(provider).size
                            },
                            activeProviderName = selectedProvider.displayName,
                            isVerifying = isVerifyingDatabases,
                            onVerifyAll = onVerifyOfflineDb,
                        )

                        SettingSwitchRow(
                            title = strings.settingsAutoAiUpdate,
                            subtitle = strings.settingsAutoAiUpdateDesc,
                            checked = autoUpdateAiModels,
                            enabled = hasEnteredKey,
                            onCheckedChange = { autoUpdateAiModels = it },
                            testTag = "settings_auto_ai_update_switch",
                        )

                        OutlinedTextField(
                            value = githubRepo,
                            onValueChange = {
                                githubRepo = it
                                githubRepoError = null
                            },
                            label = { Text(strings.settingsGithubRepoLabel) },
                            isError = githubRepoError != null,
                            supportingText = githubRepoError?.let { err -> { Text(err) } },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_github_repo_input"),
                        )

                        OutlinedTextField(
                            value = remoteCatalogUrl,
                            onValueChange = {
                                remoteCatalogUrl = it
                                remoteCatalogUrlError = null
                            },
                            label = { Text("Custom Remote Catalog JSON URL (Optional)") },
                            placeholder = { Text("https://example.com/custom-medicines.json") },
                            isError = remoteCatalogUrlError != null,
                            supportingText = {
                                val err = remoteCatalogUrlError
                                if (err != null) {
                                    Text(err)
                                } else {
                                    val syncTs = maxOf(syncMetadata.lastFullCatalogSyncAt, syncMetadata.lastDbUpdateCheckAt)
                                    val syncLabel = if (syncTs > 0L) {
                                        val formatted = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(syncTs))
                                        "${strings.dbVerify.lastSyncedPrefix} $formatted"
                                    } else {
                                        "${strings.dbVerify.lastSyncedPrefix} ${strings.dbVerify.notSyncedYet}"
                                    }
                                    Text("$roomCatalogCount synced medicines • $syncLabel")
                                }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_remote_catalog_url_input"),
                        )

                        if (catalogSyncProgress != null && isSyncingDb) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_catalog_sync_progress"),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (catalogSyncProgress.expectedTotal > 0) {
                                    val fraction = (catalogSyncProgress.syncedCount.toFloat() / catalogSyncProgress.expectedTotal.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        text = "Syncing catalog… ${catalogSyncProgress.syncedCount} / ${catalogSyncProgress.expectedTotal}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        text = if (catalogSyncProgress.syncedCount > 0) {
                                            "Syncing catalog… ${catalogSyncProgress.syncedCount} medicines"
                                        } else {
                                            "Downloading latest Bangladesh medicine catalog..."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val trimmedRepo = githubRepo.trim()
                                    if (!GITHUB_REPO_REGEX.matches(trimmedRepo)) {
                                        githubRepoError = strings.settingsGithubRepoError
                                    } else {
                                        githubRepoError = null
                                        onCheckAppUpdateNow(trimmedRepo)
                                    }
                                },
                                enabled = !isCheckingAppUpdate,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_check_app_update_button"),
                            ) {
                                if (isCheckingAppUpdate) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdate,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = strings.settingsCheckAppUpdateNow,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val trimmedRepo = githubRepo.trim()
                                    val trimmedUrl = remoteCatalogUrl.trim()
                                    val repoInvalid = !GITHUB_REPO_REGEX.matches(trimmedRepo)
                                    val urlInvalid = trimmedUrl.isNotEmpty() && !trimmedUrl.startsWith("https://", ignoreCase = true)
                                    if (repoInvalid) {
                                        githubRepoError = strings.settingsGithubRepoError
                                    }
                                    if (urlInvalid) {
                                        remoteCatalogUrlError = "URL must start with https://"
                                    }
                                    if (!repoInvalid && !urlInvalid) {
                                        githubRepoError = null
                                        remoteCatalogUrlError = null
                                        onSyncDbNow(trimmedRepo)
                                    }
                                },
                                enabled = !isSyncingDb,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_sync_db_button"),
                            ) {
                                if (isSyncingDb) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Storage,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = strings.dbVerify.syncDbNowButton,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        MultiSourceCatalogSyncCard(
                            isBangla = language == AppLanguage.BN,
                            selectedSources = selectedCatalogSources,
                            progress = multiSourceSyncProgress,
                            isSyncing = isSyncingDb,
                            onToggleSource = onToggleCatalogSource,
                            onStartFullSync = {
                                val trimmedRepo = githubRepo.trim()
                                if (trimmedRepo.isNotEmpty() && !GITHUB_REPO_REGEX.matches(trimmedRepo)) {
                                    githubRepoError = strings.settingsGithubRepoError
                                } else {
                                    githubRepoError = null
                                    onStartFullMultiSourceSync(trimmedRepo)
                                }
                            },
                            onPauseOrResume = onPauseOrResumeFullSync,
                            onCancel = onCancelFullSync,
                        )
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 4. Counter Preferences
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.settingsCounterPrefsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        SettingSwitchRow(
                            title = strings.settingsShowPrices,
                            subtitle = null,
                            checked = showPrices,
                            onCheckedChange = { showPrices = it },
                            testTag = "settings_show_prices_switch",
                        )

                        SettingSwitchRow(
                            title = strings.settingsShowSafetyNotes,
                            subtitle = null,
                            checked = showSafetyNotes,
                            onCheckedChange = { showSafetyNotes = it },
                            testTag = "settings_show_safety_switch",
                        )

                        SettingSwitchRow(
                            title = strings.settingsSaveHistory,
                            subtitle = null,
                            checked = saveHistory,
                            onCheckedChange = { saveHistory = it },
                            testTag = "settings_save_history_switch",
                        )
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 5. Offline Data & Backup
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.settingsBackupLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${strings.settingsCachedCount(cachedCount)} · ${catalogStats.brandCount} DB",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onExportJson,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_export_json_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.settingsExportJson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onImportJson,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_import_json_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.settingsImportJson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = onVerifyOfflineDb,
                                modifier = Modifier.testTag("settings_restore_offline_button"),
                            ) {
                                Text(strings.settingsRestoreOffline)
                            }
                            if (cachedCount > 0) {
                                TextButton(
                                    onClick = { confirmClearCache = true },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                    modifier = Modifier.testTag("settings_clear_cache_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.settingsClearCache)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 6. About & Developer
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("settings_about_developer_section"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.aboutDeveloperTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        AboutDeveloperCard(
                            githubRepo = githubRepo,
                            brandCount = catalogStats.brandCount,
                        )
                    }
                }

                HorizontalDivider(color = semantic.subtleDivider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.settingsClose)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val trimmedCustomModel = customModelId.trim()
                            val trimmedRepo = githubRepo.trim()
                            val hasCustomError = useCustomModel && hasEnteredKey && trimmedCustomModel.isBlank()
                            val hasRepoError = trimmedRepo.isNotBlank() && !GITHUB_REPO_REGEX.matches(trimmedRepo)
                            if (hasCustomError) {
                                customModelError = strings.settingsCustomModelError
                            }
                            if (hasRepoError) {
                                githubRepoError = strings.settingsGithubRepoError
                            }
                            if (hasCustomError || hasRepoError) {
                                return@Button
                            }
                            val trimmedUrl = remoteCatalogUrl.trim()
                            val hasUrlError = trimmedUrl.isNotEmpty() && !trimmedUrl.startsWith("https://", ignoreCase = true)
                            if (hasUrlError) {
                                remoteCatalogUrlError = "URL must start with https://"
                                return@Button
                            }
                            val trimmedKeys = providerKeys.mapValues { it.value.trim() }
                            val trimmedCustomIds = providerCustomIds.mapValues { it.value.trim() }
                            onSave(
                                AppSettings(
                                    apiKey = trimmedKeys[selectedProvider].orEmpty(),
                                    selectedModelPreset = providerPresets[selectedProvider] ?: selectedProvider.defaultModelId,
                                    useCustomModel = providerUseCustom[selectedProvider] ?: false,
                                    customModelId = trimmedCustomIds[selectedProvider].orEmpty(),
                                    webSearchEnabled = webSearchEnabled,
                                    themeMode = themeMode,
                                    language = language,
                                    autoCheckAppUpdates = autoCheckAppUpdates,
                                    autoUpdateDatabase = autoUpdateDatabase,
                                    autoUpdateAiModels = autoUpdateAiModels,
                                    githubRepo = trimmedRepo.ifBlank { "abidursaim/MediDesk-BD" },
                                    remoteCatalogUrl = trimmedUrl.ifBlank { DEFAULT_REMOTE_CATALOG_URL },
                                    showPrices = showPrices,
                                    showSafetyNotes = showSafetyNotes,
                                    saveHistory = saveHistory,
                                    fontScale = fontScale,
                                    aiProvider = selectedProvider,
                                    providerApiKeys = trimmedKeys,
                                    providerModelPresets = providerPresets,
                                    providerUseCustomModel = providerUseCustom,
                                    providerCustomModels = trimmedCustomIds,
                                ),
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("settings_save_button"),
                    ) {
                        Text(strings.settingsSave)
                    }
                }
            }
        }
    }

    if (confirmClearCache) {
        AlertDialog(
            onDismissRequest = { confirmClearCache = false },
            title = { Text(strings.clearCacheDialogTitle) },
            text = { Text(strings.clearCacheDialogBody(cachedCount)) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearCache = false
                        onClearCache()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(strings.clearCacheConfirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearCache = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun VerifiedDatabaseInfoCard(
    report: DatabaseVerificationReport?,
    catalogStats: CatalogStats,
    cachedCount: Int,
    savedKeysCount: Int,
    totalModelPresets: Int,
    activeProviderName: String,
    isVerifying: Boolean,
    onVerifyAll: () -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val isHealthy = report?.allDatabasesHealthy == true
    val badgeBg = if (isHealthy) semantic.cachedBg else semantic.cautionBg
    val badgeFg = if (isHealthy) semantic.cachedText else semantic.cautionText
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_verified_db_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = strings.dbVerify.sectionTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("settings_db_integrity_badge"),
                ) {
                    Text(
                        text = if (isHealthy) strings.dbVerify.statusVerifiedBadge else strings.dbVerify.statusCheckNeededBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            // 1. Primary Medicine Catalog DB
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.dbVerify.catalogLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                val brands = report?.brandCount ?: catalogStats.brandCount
                val generics = report?.genericCount ?: catalogStats.genericCount
                val companies = report?.companyCount ?: catalogStats.companyCount
                val catalogMetaLine = buildString {
                    append("$brands brands · $generics generics · $companies companies")
                    if (report != null && report.dbFileSizeBytes > 0L) {
                        append(" · ${AppUpdaterClient.formatBytes(report.dbFileSizeBytes)}")
                    }
                    if (report != null) {
                        append(if (report.isWritable) " · R/W" else " · R/O")
                    }
                }
                Text(
                    text = catalogMetaLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (report != null) {
                    Text(
                        text = if (report.integrityOk) strings.dbVerify.integrityPassed else strings.dbVerify.integrityFailed,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (report.integrityOk) semantic.cachedText else MaterialTheme.colorScheme.error,
                    )
                    // Per-medicine & monograph coverage grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DbCoveragePill(
                            label = strings.dbVerify.coveragePricedLabel,
                            value = "${report.pricedBrandsCount}",
                            modifier = Modifier.weight(1f),
                        )
                        DbCoveragePill(
                            label = strings.dbVerify.coveragePackLabel,
                            value = "${report.packInfoBrandsCount}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DbCoveragePill(
                            label = strings.dbVerify.coverageDarLabel,
                            value = "${report.darBrandsCount}",
                            modifier = Modifier.weight(1f),
                        )
                        DbCoveragePill(
                            label = strings.dbVerify.coverageLiveLabel,
                            value = "${report.liveUpdatedBrandsCount}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DbCoveragePill(
                            label = strings.dbVerify.coverageIndicationsLabel,
                            value = "${report.genericsWithIndications}",
                            modifier = Modifier.weight(1f),
                        )
                        DbCoveragePill(
                            label = strings.dbVerify.coverageDosageLabel,
                            value = "${report.genericsWithDosage}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DbCoveragePill(
                            label = strings.dbVerify.coverageInteractionsLabel,
                            value = "${report.genericsWithInteractions}",
                            modifier = Modifier.weight(1f),
                        )
                        DbCoveragePill(
                            label = strings.dbVerify.coverageSafetyLabel,
                            value = "${report.genericsWithModeOfAction}/${report.genericsWithSideEffects}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DbCoveragePill(
                            label = if (strings.dbVerify.coverageLiveLabel.contains("লাইভ")) "সরাসরি লিংক" else "Live Links",
                            value = "${report.sourceUrlLinkedCount}",
                            modifier = Modifier.weight(1f),
                        )
                        DbCoveragePill(
                            label = if (strings.dbVerify.coverageLiveLabel.contains("লাইভ")) "হার্বাল ব্র্যান্ড" else "Herbal",
                            value = "${report.herbalBrandsCount}",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text = buildString {
                            append(strings.dbVerify.lastLiveSyncLabel)
                            append(" ")
                            if (report.lastOnlineSyncAt > 0L) {
                                append(dateFormatter.format(Date(report.lastOnlineSyncAt)))
                            } else {
                                append(strings.dbVerify.notSyncedYet)
                            }
                            if (report.remoteManifestVerified && !report.remoteManifestSha256.isNullOrBlank()) {
                                append(" · SHA-256 OK")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = semantic.subtleDivider)

            // 2. Room Cache DB
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = strings.dbVerify.roomCacheLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                val savedCount = report?.roomSavedMedicinesCount ?: cachedCount
                val bookmarksCount = report?.roomBookmarkedCount ?: 0
                val queriesCount = report?.roomVariantQueriesCount ?: 0
                val roomSize = if (report != null && report.roomDbSizeBytes > 0L) {
                    " · ${AppUpdaterClient.formatBytes(report.roomDbSizeBytes)}"
                } else ""
                Text(
                    text = "$savedCount saved · $bookmarksCount bookmarks · $queriesCount cached searches$roomSize",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (report != null) {
                    Text(
                        text = if (report.roomIntegrityOk) strings.dbVerify.integrityPassed else strings.dbVerify.integrityFailed,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (report.roomIntegrityOk) semantic.cachedText else MaterialTheme.colorScheme.error,
                    )
                }
            }

            HorizontalDivider(color = semantic.subtleDivider)

            // 3. Settings & AI Store (DataStore)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = strings.dbVerify.settingsStoreLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "$activeProviderName · $savedKeysCount/${AiProvider.entries.size} keys · $totalModelPresets models",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onVerifyAll,
                    enabled = !isVerifying,
                    modifier = Modifier.testTag("settings_verify_all_dbs_button"),
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.dbVerify.verifyingAction)
                    } else {
                        Text(strings.dbVerify.verifyAllAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun DbCoveragePill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, semantic.subtleDivider),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MultiSourceCatalogSyncCard(
    isBangla: Boolean,
    selectedSources: Set<CatalogDataSource>,
    progress: MultiSourceSyncProgress?,
    isSyncing: Boolean,
    onToggleSource: (CatalogDataSource) -> Unit,
    onStartFullSync: () -> Unit,
    onPauseOrResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val isActiveRun = isSyncing && progress != null && !progress.isCompleted && !progress.isCancelled

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_multi_source_sync_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (isBangla) "মাল্টি-সোর্স পূর্ণ ডেটাবেস আপডেট" else "Full Multi-Source Database Update",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = if (isBangla) {
                    "যে উৎসগুলো থেকে সর্বশেষ দাম ও ওষুধ সিঙ্ক করতে চান সেগুলো নির্বাচন করুন। ম্যানুয়ালি যাচাইকৃত দাম সংরক্ষিত থাকে।"
                } else {
                    "Select sources to refresh prices & add new medicines across the full offline catalog. Manually verified prices are preserved."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CatalogDataSource.entries.forEach { source ->
                    val selected = source in selectedSources
                    Surface(
                        onClick = { if (!isSyncing) onToggleSource(source) },
                        enabled = !isSyncing,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else semantic.cardBorder,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("source_chip_${source.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = if (isBangla) source.labelBn else source.labelEn,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (progress != null && (isActiveRun || progress.isCompleted || progress.isCancelled)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isActiveRun) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        text = progress.statusMessage.ifBlank { progress.activeSourceLabel },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = if (progress.isCompleted) semantic.cachedText else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isActiveRun) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onPauseOrResume,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_full_sync_pause_button"),
                    ) {
                        Text(
                            text = when {
                                progress.isPaused && isBangla -> "চালিয়ে যান"
                                progress.isPaused -> "Resume"
                                isBangla -> "বিরতি"
                                else -> "Pause"
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_full_sync_cancel_button"),
                    ) {
                        Text(if (isBangla) "বাতিল" else "Cancel")
                    }
                }
            } else {
                Button(
                    onClick = onStartFullSync,
                    enabled = !isSyncing && selectedSources.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_full_multi_source_sync_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBangla) {
                            "পূর্ণ ডেটাবেস আপডেট করুন (${selectedSources.size})"
                        } else {
                            "Update Full Database (${selectedSources.size} sources)"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
