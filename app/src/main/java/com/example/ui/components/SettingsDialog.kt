package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.data.local.CatalogStats
import com.example.data.local.SyncMetadata
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.FontScaleMode
import com.example.data.model.ModelPreset
import com.example.data.model.ThemeMode
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors

@Composable
fun SettingsDialog(
    initialSettings: AppSettings,
    modelPresets: List<ModelPreset>,
    catalogStats: CatalogStats,
    syncMetadata: SyncMetadata,
    cachedCount: Int,
    isCheckingAppUpdate: Boolean,
    isSyncingDb: Boolean,
    isUpdatingAi: Boolean,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit,
    onCheckAppUpdateNow: (String) -> Unit,
    onSyncDbNow: (String) -> Unit,
    onUpdateAiNow: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onVerifyOfflineDb: () -> Unit,
    onClearCache: () -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current

    var apiKey by remember(initialSettings) { mutableStateOf(initialSettings.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var selectedPreset by remember(initialSettings) { mutableStateOf(initialSettings.selectedModelPreset) }
    var useCustomModel by remember(initialSettings) { mutableStateOf(initialSettings.useCustomModel) }
    var customModelId by remember(initialSettings) { mutableStateOf(initialSettings.customModelId) }
    var webSearchEnabled by remember(initialSettings) { mutableStateOf(initialSettings.webSearchEnabled) }
    var themeMode by remember(initialSettings) { mutableStateOf(initialSettings.themeMode) }
    var language by remember(initialSettings) { mutableStateOf(initialSettings.language) }
    var fontScale by remember(initialSettings) { mutableStateOf(initialSettings.fontScale) }

    var autoCheckAppUpdates by remember(initialSettings) { mutableStateOf(initialSettings.autoCheckAppUpdates) }
    var autoUpdateDatabase by remember(initialSettings) { mutableStateOf(initialSettings.autoUpdateDatabase) }
    var autoUpdateAiModels by remember(initialSettings) { mutableStateOf(initialSettings.autoUpdateAiModels) }
    var githubRepo by remember(initialSettings) { mutableStateOf(initialSettings.githubRepo) }

    var showPrices by remember(initialSettings) { mutableStateOf(initialSettings.showPrices) }
    var showSafetyNotes by remember(initialSettings) { mutableStateOf(initialSettings.showSafetyNotes) }
    var saveHistory by remember(initialSettings) { mutableStateOf(initialSettings.saveHistory) }

    var confirmClearCache by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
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

                    // 2. OpenRouter AI Config (Unlocks AI Search, AI Chatbot & AI Refresh)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                text = strings.settingsApiKeyLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            placeholder = { Text("sk-or-v1-…") },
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
                                        contentDescription = if (showApiKey) "Hide key" else "Show key",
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

                    if (apiKey.trim().isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.settingsModelLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                TextButton(
                                    onClick = onUpdateAiNow,
                                    enabled = !isUpdatingAi,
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

                            modelPresets.forEach { preset ->
                                val isSelected = !useCustomModel && selectedPreset == preset.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            useCustomModel = false
                                            selectedPreset = preset.id
                                        }
                                        .padding(vertical = 3.dp)
                                        .testTag("model_preset_${preset.id.replace('/', '_')}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = {
                                            useCustomModel = false
                                            selectedPreset = preset.id
                                        },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = JetBrainsMonoFamily,
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = preset.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { useCustomModel = true }
                                    .padding(vertical = 3.dp)
                                    .testTag("model_preset_custom"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = useCustomModel,
                                    onClick = { useCustomModel = true },
                                )
                                Text(
                                    text = strings.settingsCustomModelLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (useCustomModel) {
                                OutlinedTextField(
                                    value = customModelId,
                                    onValueChange = { customModelId = it },
                                    placeholder = { Text("anthropic/claude-3.5-haiku") },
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

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { webSearchEnabled = !webSearchEnabled }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.settingsWebGrounding,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = strings.settingsWebGroundingDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = webSearchEnabled,
                                        onCheckedChange = { webSearchEnabled = it },
                                        modifier = Modifier.testTag("settings_web_grounding_switch"),
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = semantic.subtleDivider)

                    // 3. App, Database & AI Updates
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

                        if (apiKey.trim().isNotEmpty()) {
                            SettingSwitchRow(
                                title = strings.settingsAutoAiUpdate,
                                subtitle = strings.settingsAutoAiUpdateDesc,
                                checked = autoUpdateAiModels,
                                onCheckedChange = { autoUpdateAiModels = it },
                                testTag = "settings_auto_ai_update_switch",
                            )
                        }

                        OutlinedTextField(
                            value = githubRepo,
                            onValueChange = { githubRepo = it },
                            label = { Text(strings.settingsGithubRepoLabel) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_github_repo_input"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onCheckAppUpdateNow(githubRepo) },
                                enabled = !isCheckingAppUpdate,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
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
                                onClick = { onSyncDbNow(githubRepo) },
                                enabled = !isSyncingDb,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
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
                                    text = strings.settingsSyncDbNow,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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
                                Text(strings.settingsExportJson)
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
                                Text(strings.settingsImportJson)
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
                            onSave(
                                AppSettings(
                                    apiKey = apiKey.trim(),
                                    selectedModelPreset = selectedPreset,
                                    useCustomModel = useCustomModel,
                                    customModelId = customModelId.trim(),
                                    webSearchEnabled = webSearchEnabled,
                                    themeMode = themeMode,
                                    language = language,
                                    autoCheckAppUpdates = autoCheckAppUpdates,
                                    autoUpdateDatabase = autoUpdateDatabase,
                                    autoUpdateAiModels = autoUpdateAiModels,
                                    githubRepo = githubRepo.trim().ifBlank { "abidursaim/MediDesk-BD" },
                                    showPrices = showPrices,
                                    showSafetyNotes = showSafetyNotes,
                                    saveHistory = saveHistory,
                                    fontScale = fontScale,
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
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
