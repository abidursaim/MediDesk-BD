package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CatalogStats
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.model.AiGuidedMedicineItem
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CompanySummary
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.SearchMode
import com.example.data.model.VariantSuggestion
import com.example.data.remote.CatalogBuildProgress
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.util.MedicinePriceFormatter
import com.example.ui.viewmodel.AiSearchUiState
import com.example.ui.viewmodel.CompanyBrowseUiState
import com.example.ui.viewmodel.VariantSearchUiState
import java.text.NumberFormat
import java.util.Locale

private val QUICK_BRAND_EXAMPLES = listOf(
    "Monas",
    "Napa",
    "Seclo",
    "Sergel",
    "Fexo",
    "Zimax",
    "Maxpro",
)

private val QUICK_GENERIC_EXAMPLES = listOf(
    "Montelukast",
    "Paracetamol",
    "Omeprazole",
    "Esomeprazole",
    "Azithromycin",
    "Cefixime",
    "Metformin",
)

private val QUICK_COMPANY_EXAMPLES = listOf(
    "Square",
    "Beximco",
    "Incepta",
    "Renata",
    "ACME",
    "Opsonin",
    "Aristopharma",
    "Eskayef",
)

private val QUICK_AI_EXAMPLES_EN = listOf(
    "Fever & headache",
    "Acidity / GERD",
    "Monas 10 mg",
    "Dry cough",
)

private val QUICK_AI_EXAMPLES_BN = listOf(
    "জ্বর ও মাথাব্যথা",
    "গ্যাস্ট্রিক ও অ্যাসিডিটি",
    "Monas 10 mg",
    "শুকনো কাশি",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchHeaderAndResults(
    query: String,
    searchMode: SearchMode,
    searchFocusSignal: Int,
    variantState: VariantSearchUiState,
    aiSearchState: AiSearchUiState,
    companyBrowseState: CompanyBrowseUiState,
    catalogStats: CatalogStats,
    recentMedicines: List<CachedMedicineRecord>,
    bookmarkedMedicines: List<CachedMedicineRecord>,
    settings: AppSettings,
    appUpdateInfo: AppUpdateInfo?,
    appUpdateDownloadState: AppUpdateDownloadState,
    isSyncingDb: Boolean,
    roomCatalogCount: Int = 0,
    catalogBuildProgress: CatalogBuildProgress = CatalogBuildProgress(),
    showQuickAccessStrip: Boolean,
    onSelectDashboardAction: (SearchMode) -> Unit,
    onOpenChatbot: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onSearchLiveMarketPrice: (String) -> Unit = {},
    onOpenCatalogBuilder: () -> Unit = {},
    onPauseBuildCatalog: () -> Unit = {},
    onResumeBuildCatalog: () -> Unit = {},
    onClearSearch: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onSelectCompany: (CompanySummary) -> Unit,
    onClearSelectedCompany: () -> Unit,
    onCompanyMedicineFilterChange: (String) -> Unit,
    onSelectCompanyDosageForm: (String?) -> Unit,
    onToggleCompanySortByGeneric: () -> Unit,
    onShowMoreCompanies: () -> Unit,
    onShowAllCompanies: () -> Unit,
    onLoadMoreCompanyMedicines: () -> Unit,
    onOpenGuidedMedicine: (AiGuidedMedicineItem) -> Unit,
    onOpenCachedRecord: (CachedMedicineRecord) -> Unit,
    onOpenSettings: () -> Unit,
    onSyncDbNow: () -> Unit,
    onOpenAbout: () -> Unit,
    onStartInAppUpdate: (ReleaseApkAsset?) -> Unit,
    onCancelInAppUpdate: () -> Unit,
    onInstallDownloadedApk: (String) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onDismissUpdateBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val numFmt = remember(strings.language) {
        val locale = if (strings.language == AppLanguage.BN) {
            Locale.forLanguageTag("bn-BD")
        } else {
            Locale.US
        }
        NumberFormat.getIntegerInstance(locale)
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(searchFocusSignal) {
        if (searchFocusSignal > 0) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val isSearching = searchMode == SearchMode.COMPANY ||
        variantState !is VariantSearchUiState.Idle ||
        aiSearchState !is AiSearchUiState.Idle ||
        query.isNotBlank()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // In-App GitHub APK Update Banner with download progress, verification & conflict handling
        if (appUpdateInfo?.hasUpdate == true) {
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

        if (catalogBuildProgress.isRunning || catalogBuildProgress.isPaused) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                onClick = onOpenCatalogBuilder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_catalog_build_banner"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = catalogBuildProgress.counterLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        if (catalogBuildProgress.isRunning) {
                            IconButton(
                                onClick = onPauseBuildCatalog,
                                modifier = Modifier.testTag("banner_pause_build_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Pause catalog build",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else if (catalogBuildProgress.isPaused) {
                            IconButton(
                                onClick = onResumeBuildCatalog,
                                modifier = Modifier.testTag("banner_resume_build_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Resume catalog build",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    if (catalogBuildProgress.isRunning &&
                        catalogBuildProgress.pagesScanned == 0 &&
                        catalogBuildProgress.savedCount == 0
                    ) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { catalogBuildProgress.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Dashboard Header & Offline DB Status + Dashboard Update Button
        val glowPrimary = MaterialTheme.colorScheme.primary.copy(alpha = if (semantic.isDark) 0.14f else 0.09f)
        val glowSecondary = MaterialTheme.colorScheme.secondary.copy(alpha = if (semantic.isDark) 0.12f else 0.09f)
        val glowTertiary = MaterialTheme.colorScheme.tertiary.copy(alpha = if (semantic.isDark) 0.10f else 0.08f)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, semantic.subtleDivider),
            tonalElevation = if (semantic.isDark) 1.dp else 0.dp,
            shadowElevation = if (semantic.isDark) 0.dp else 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowPrimary, Color.Transparent),
                                center = Offset(size.width * 0.92f, size.height * 0.15f),
                                radius = size.maxDimension * 0.55f,
                            ),
                            radius = size.maxDimension * 0.55f,
                            center = Offset(size.width * 0.92f, size.height * 0.15f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowSecondary, Color.Transparent),
                                center = Offset(size.width * 0.08f, size.height * 0.95f),
                                radius = size.maxDimension * 0.44f,
                            ),
                            radius = size.maxDimension * 0.44f,
                            center = Offset(size.width * 0.08f, size.height * 0.95f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowTertiary, Color.Transparent),
                                center = Offset(size.width * 0.58f, size.height * 0.92f),
                                radius = size.maxDimension * 0.34f,
                            ),
                            radius = size.maxDimension * 0.34f,
                            center = Offset(size.width * 0.58f, size.height * 0.92f),
                        )
                    }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.dashboardHeading,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = strings.dashboardSubheading,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (catalogStats.isReady) {
                    StatusPill(
                        label = if (strings.language == AppLanguage.BN) {
                            "${numFmt.format(catalogStats.brandCount)} ব্র্যান্ড"
                        } else {
                            "${numFmt.format(catalogStats.brandCount)} offline"
                        },
                        containerColor = semantic.cachedBg,
                        contentColor = semantic.cachedText,
                        icon = Icons.Rounded.OfflinePin,
                    )
                    if (catalogStats.liveUpdatedCount > 0) {
                        StatusPill(
                            label = strings.badgeLiveUpdatedCount(catalogStats.liveUpdatedCount),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            icon = Icons.Rounded.Public,
                        )
                    }
                }
                Surface(
                    onClick = onSyncDbNow,
                    enabled = !isSyncingDb,
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_update_db_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (isSyncingDb) strings.actionDashboardSyncingDb else strings.actionDashboardUpdateDb,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Surface(
                    onClick = onOpenAbout,
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_about_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = strings.aboutButtonLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            }
        }

        // Clean Active Search Bar
        val activePlaceholder = when (searchMode) {
            SearchMode.BRAND -> strings.searchPlaceholderBrand
            SearchMode.GENERIC -> strings.searchPlaceholderGeneric
            SearchMode.COMPANY -> strings.searchPlaceholderCompany
            SearchMode.AI_SEARCH -> strings.searchPlaceholderAi
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Mode pills above search bar (AI pill stays visible but disabled until OpenRouter API key is added)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ModeChip(
                    label = strings.actionBrandSearchTitle,
                    selected = searchMode == SearchMode.BRAND,
                    onClick = { onSelectDashboardAction(SearchMode.BRAND) },
                    testTag = "mode_chip_brand",
                )
                ModeChip(
                    label = strings.actionGenericSearchTitle,
                    selected = searchMode == SearchMode.GENERIC,
                    onClick = { onSelectDashboardAction(SearchMode.GENERIC) },
                    testTag = "mode_chip_generic",
                )
                ModeChip(
                    label = strings.actionCompanySearchTitle,
                    selected = searchMode == SearchMode.COMPANY,
                    onClick = { onSelectDashboardAction(SearchMode.COMPANY) },
                    testTag = "mode_chip_company",
                )
                ModeChip(
                    label = strings.actionAiSearchTitle,
                    selected = searchMode == SearchMode.AI_SEARCH,
                    enabled = settings.hasApiKey,
                    locked = !settings.hasApiKey,
                    onClick = { onSelectDashboardAction(SearchMode.AI_SEARCH) },
                    testTag = "mode_chip_ai",
                )
            }

            if (!(searchMode == SearchMode.COMPANY && companyBrowseState.selectedCompany != null)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = activePlaceholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = when (searchMode) {
                                SearchMode.BRAND -> Icons.Rounded.Medication
                                SearchMode.GENERIC -> Icons.Rounded.Science
                                SearchMode.COMPANY -> Icons.Rounded.Business
                                SearchMode.AI_SEARCH -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = onClearSearch,
                                    modifier = Modifier.testTag("search_clear_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = strings.actionClear,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onSubmitSearch(null, false) },
                                enabled = query.trim().isNotEmpty(),
                                modifier = Modifier.testTag("medicine_search_submit_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = strings.actionSearch,
                                    tint = if (query.trim().isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    },
                                )
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = semantic.cardBorder,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(null, false) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("medicine_search_input"),
                )

                // Mode-specific quick example chips
                val examples = when (searchMode) {
                    SearchMode.BRAND -> QUICK_BRAND_EXAMPLES
                    SearchMode.GENERIC -> QUICK_GENERIC_EXAMPLES
                    SearchMode.COMPANY -> QUICK_COMPANY_EXAMPLES
                    SearchMode.AI_SEARCH -> if (strings.language == AppLanguage.BN) QUICK_AI_EXAMPLES_BN else QUICK_AI_EXAMPLES_EN
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    examples.forEach { sample ->
                        val sanitizedTag = remember(sample) {
                            sample.lowercase(Locale.ROOT)
                                .replace(Regex("[^a-z0-9]+"), "_")
                                .trim('_')
                                .ifEmpty { sample.hashCode().toUInt().toString(16) }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier
                                .clickable { onSubmitSearch(sample, false) }
                                .testTag("quick_chip_$sanitizedTag"),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = sample,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Dashboard Home (Big Action Buttons, NO medicine index directory!)
        if (!isSearching) {
            if (!catalogStats.isReady && roomCatalogCount == 0 && !catalogBuildProgress.isRunning) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_db_onboarding_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = if (strings.language == AppLanguage.BN) {
                                    "এখনও কোনো অফলাইন ডেটাবেস ডাউনলোড করা হয়নি"
                                } else {
                                    "No Local Medicine Database Yet"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = if (strings.language == AppLanguage.BN) {
                                "MediDesk কোনো পুরোনো ডেটা নিয়ে আসে না। সরাসরি আপনার ফোন থেকে অফলাইন ডেটাবেস তৈরি করুন অথবা এখনই অনলাইনে লাইভ খুঁজুন।"
                            } else {
                                "MediDesk ships with 0 bundled records so prices never go stale. Build your offline database directly on your phone or search live right now."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onOpenCatalogBuilder,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("empty_db_build_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (strings.language == AppLanguage.BN) {
                                    "অফলাইন ডেটাবেস তৈরি / আপডেট করুন"
                                } else {
                                    "Build / Update Offline Database"
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        OutlinedButton(
                            onClick = { onSelectDashboardAction(SearchMode.BRAND) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("empty_db_live_search_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (strings.language == AppLanguage.BN) {
                                    "এখনই অনলাইনে লাইভ খুঁজুন"
                                } else {
                                    "Search Online Live Right Now"
                                },
                            )
                        }
                    }
                }
            }

            DashboardBigActionGrid(
                companyCount = catalogStats.companyCount,
                hasAiEnabled = settings.hasApiKey,
                onBrandSearch = { onSelectDashboardAction(SearchMode.BRAND) },
                onGenericSearch = { onSelectDashboardAction(SearchMode.GENERIC) },
                onCompanySearch = { onSelectDashboardAction(SearchMode.COMPANY) },
                onAiSearch = { onSelectDashboardAction(SearchMode.AI_SEARCH) },
                onOpenChatbot = onOpenChatbot,
                onOpenSettings = onOpenSettings,
            )

            if (showQuickAccessStrip && bookmarkedMedicines.isNotEmpty()) {
                QuickAccessSection(
                    title = strings.bookmarksTitle,
                    icon = Icons.Rounded.Bookmark,
                    iconTint = BookmarkGold,
                    items = bookmarkedMedicines,
                    onItemClick = onOpenCachedRecord,
                )
            }
            if (showQuickAccessStrip && recentMedicines.isNotEmpty()) {
                QuickAccessSection(
                    title = strings.recentLookupsTitle,
                    icon = Icons.Rounded.History,
                    iconTint = MaterialTheme.colorScheme.primary,
                    items = recentMedicines.take(6),
                    onItemClick = onOpenCachedRecord,
                )
            }
        } else if (searchMode == SearchMode.COMPANY) {
            CompanySearchAndBrowseView(
                state = companyBrowseState,
                showPrices = settings.showPrices,
                onSelectCompany = onSelectCompany,
                onClearSelectedCompany = onClearSelectedCompany,
                onMedicineFilterChange = onCompanyMedicineFilterChange,
                onSelectDosageForm = onSelectCompanyDosageForm,
                onToggleSortByGeneric = onToggleCompanySortByGeneric,
                onShowMoreCompanies = onShowMoreCompanies,
                onShowAllCompanies = onShowAllCompanies,
                onLoadMoreMedicines = onLoadMoreCompanyMedicines,
                onSelectVariant = onSelectVariant,
            )
        } else if (searchMode == SearchMode.AI_SEARCH) {
            // AI Search Results (Disease: 1. Medicine List -> 2. Dosage; Brand/Generic: 1. Medicine List -> 2. Reasons -> 3. Dosage)
            when (aiSearchState) {
                is AiSearchUiState.Idle -> Unit
                is AiSearchUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = strings.searchingVariantsFormat(aiSearchState.query),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DetailSkeletonDashboard()
                }
                is AiSearchUiState.Error -> {
                    ErrorBanner(
                        error = aiSearchState.error,
                        onOpenSettings = onOpenSettings,
                        onRetry = { onSubmitSearch(aiSearchState.query, true) },
                    )
                }
                is AiSearchUiState.Success -> {
                    GuidedAiResultCard(
                        response = aiSearchState.response,
                        modelUsed = aiSearchState.modelUsed,
                        webGrounded = aiSearchState.webGrounded,
                        showPrices = settings.showPrices,
                        onOpenMedicine = onOpenGuidedMedicine,
                    )
                }
            }
        } else {
            // Brand or Generic Offline/Hybrid Results
            when (variantState) {
                is VariantSearchUiState.Idle -> Unit
                is VariantSearchUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = strings.searchingVariantsFormat(variantState.query),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    VariantSkeletonList()
                }
                is VariantSearchUiState.Error -> {
                    ErrorBanner(
                        error = variantState.error,
                        onOpenSettings = onOpenSettings,
                        onRetry = { onSubmitSearch(variantState.query, false) },
                    )
                }
                is VariantSearchUiState.Success -> {
                    val result = variantState.result
                    val isCatalog = result.sourceModel == OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.variantsTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = strings.matchesForFormat(result.variants.size, result.query),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (result.note == "Live Market Price • Updated Just Now") {
                                    StatusPill(
                                        label = result.note,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        icon = Icons.Rounded.Public,
                                    )
                                } else if (result.loadedFromCache) {
                                    StatusPill(
                                        label = if (isCatalog) strings.badgeOfflineIndex else strings.badgeCachedLocally,
                                        containerColor = semantic.cachedBg,
                                        contentColor = semantic.cachedText,
                                        icon = if (isCatalog) Icons.Rounded.OfflinePin else Icons.Rounded.CloudDone,
                                    )
                                } else if (result.webGrounded) {
                                    StatusPill(
                                        label = strings.badgeWebVerified,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        icon = Icons.Rounded.Public,
                                    )
                                }
                            }
                        }

                        // AI Refresh visible cleanly, enabled only after OpenRouter API key is added
                        TextButton(
                            onClick = { onSubmitSearch(result.query, true) },
                            enabled = settings.hasApiKey,
                            modifier = Modifier.testTag("refresh_variants_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.actionAiRefreshShort)
                        }
                    }

                    if (result.variants.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = strings.noVariantsTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = strings.noVariantsHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = { onSearchLiveMarketPrice(result.query) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("search_live_market_price_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (strings.language == AppLanguage.BN) {
                                            "অনলাইনে লাইভ খুঁজুন (BD মার্কেট)"
                                        } else {
                                            "Search Online (Live BD Market)"
                                        },
                                    )
                                }
                            }
                        }
                    } else if (searchMode == SearchMode.GENERIC) {
                        // Generic Search: Generic Name shown LARGE, followed ONLY by the medicine list
                        val grouped = result.variants.groupBy {
                            it.genericName.ifBlank { result.query }
                        }
                        var cardCounter = 0
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            grouped.forEach { (genericTitle, items) ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, semantic.cardBorder),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                        ) {
                                            Text(
                                                text = genericTitle,
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.testTag("generic_group_header"),
                                            )
                                            Text(
                                                text = "${strings.genericListHeading} (${items.size})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        HorizontalDivider(color = semantic.subtleDivider)
                                        items.forEachIndexed { idx, variant ->
                                            VariantRow(
                                                variant = variant,
                                                sortByGeneric = true,
                                                showPrices = settings.showPrices,
                                                onClick = { onSelectVariant(variant) },
                                                index = cardCounter++,
                                            )
                                            if (idx < items.lastIndex) {
                                                HorizontalDivider(
                                                    color = semantic.subtleDivider,
                                                    modifier = Modifier.padding(horizontal = 16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { onSearchLiveMarketPrice(result.query) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("search_online_live_bd_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (strings.language == AppLanguage.BN) {
                                        "অনলাইনে লাইভ খুঁজুন (BD মার্কেট)"
                                    } else {
                                        "Search Online (Live BD Market)"
                                    },
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, semantic.cardBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column {
                                    result.variants.forEachIndexed { index, variant ->
                                        VariantRow(
                                            variant = variant,
                                            sortByGeneric = false,
                                            showPrices = settings.showPrices,
                                            onClick = { onSelectVariant(variant) },
                                            index = index,
                                        )
                                        if (index < result.variants.lastIndex) {
                                            HorizontalDivider(
                                                color = semantic.subtleDivider,
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { onSearchLiveMarketPrice(result.query) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("search_online_live_bd_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (strings.language == AppLanguage.BN) {
                                        "অনলাইনে লাইভ খুঁজুন (BD মার্কেট)"
                                    } else {
                                        "Search Online (Live BD Market)"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardBigActionGrid(
    companyCount: Int,
    hasAiEnabled: Boolean,
    onBrandSearch: () -> Unit,
    onGenericSearch: () -> Unit,
    onCompanySearch: () -> Unit,
    onAiSearch: () -> Unit,
    onOpenChatbot: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 340.dp
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (twoColumns) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BigDashboardButton(
                        title = strings.actionBrandSearchTitle,
                        subtitle = strings.actionBrandSearchDesc,
                        icon = Icons.Rounded.LocalPharmacy,
                        accentBg = MaterialTheme.colorScheme.primaryContainer,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onBrandSearch,
                        testTag = "big_btn_brand_search",
                        modifier = Modifier.weight(1f),
                    )
                    BigDashboardButton(
                        title = strings.actionGenericSearchTitle,
                        subtitle = strings.actionGenericSearchDesc,
                        icon = Icons.Rounded.Science,
                        accentBg = MaterialTheme.colorScheme.secondaryContainer,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onGenericSearch,
                        testTag = "big_btn_generic_search",
                        modifier = Modifier.weight(1f),
                    )
                }

                // Wide Company Search & Catalog Browser Card
                CompanyDashboardButton(
                    title = strings.actionCompanySearchTitle,
                    subtitle = strings.actionCompanySearchDesc(companyCount),
                    onClick = onCompanySearch,
                    testTag = "big_btn_company_search",
                )

                // AI options remain visible cleanly, disabled until OpenRouter API key is added
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BigDashboardButton(
                        title = strings.actionAiSearchTitle,
                        subtitle = if (hasAiEnabled) strings.actionAiSearchDesc else strings.aiLockedNote,
                        icon = Icons.Rounded.AutoAwesome,
                        accentBg = MaterialTheme.colorScheme.primaryContainer,
                        accentColor = MaterialTheme.colorScheme.primary,
                        enabled = hasAiEnabled,
                        onClick = onAiSearch,
                        testTag = "big_btn_ai_search",
                        modifier = Modifier.weight(1f),
                    )
                    BigDashboardButton(
                        title = strings.actionAiChatbotTitle,
                        subtitle = if (hasAiEnabled) strings.actionAiChatbotDesc else strings.aiLockedNote,
                        icon = Icons.Rounded.SmartToy,
                        accentBg = MaterialTheme.colorScheme.secondaryContainer,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        enabled = hasAiEnabled,
                        onClick = onOpenChatbot,
                        testTag = "big_btn_ai_chatbot",
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                BigDashboardButton(
                    title = strings.actionBrandSearchTitle,
                    subtitle = strings.actionBrandSearchDesc,
                    icon = Icons.Rounded.LocalPharmacy,
                    accentBg = MaterialTheme.colorScheme.primaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                    onClick = onBrandSearch,
                    testTag = "big_btn_brand_search",
                )
                BigDashboardButton(
                    title = strings.actionGenericSearchTitle,
                    subtitle = strings.actionGenericSearchDesc,
                    icon = Icons.Rounded.Science,
                    accentBg = MaterialTheme.colorScheme.secondaryContainer,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    onClick = onGenericSearch,
                    testTag = "big_btn_generic_search",
                )
                CompanyDashboardButton(
                    title = strings.actionCompanySearchTitle,
                    subtitle = strings.actionCompanySearchDesc(companyCount),
                    onClick = onCompanySearch,
                    testTag = "big_btn_company_search",
                )
                BigDashboardButton(
                    title = strings.actionAiSearchTitle,
                    subtitle = if (hasAiEnabled) strings.actionAiSearchDesc else strings.aiLockedNote,
                    icon = Icons.Rounded.AutoAwesome,
                    accentBg = MaterialTheme.colorScheme.primaryContainer,
                    accentColor = MaterialTheme.colorScheme.primary,
                    enabled = hasAiEnabled,
                    onClick = onAiSearch,
                    testTag = "big_btn_ai_search",
                )
                BigDashboardButton(
                    title = strings.actionAiChatbotTitle,
                    subtitle = if (hasAiEnabled) strings.actionAiChatbotDesc else strings.aiLockedNote,
                    icon = Icons.Rounded.SmartToy,
                    accentBg = MaterialTheme.colorScheme.secondaryContainer,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    enabled = hasAiEnabled,
                    onClick = onOpenChatbot,
                    testTag = "big_btn_ai_chatbot",
                )
            }

            if (!hasAiEnabled) {
                Surface(
                    onClick = onOpenSettings,
                    color = semantic.cautionBg,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, semantic.cautionText.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_unlock_ai_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = semantic.cautionText,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = strings.aiLockedNote,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.cautionText,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = strings.actionSetupKey,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BigDashboardButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentBg: Color,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val semantic = LocalMediDeskColors.current
    val resolvedSurface = if (enabled) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
    }
    val resolvedAccentBg = if (enabled) accentBg else MaterialTheme.colorScheme.surfaceVariant
    val resolvedAccentColor = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val titleColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
    val subtitleColor = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

    Surface(
        onClick = onClick,
        enabled = enabled,
        color = resolvedSurface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) semantic.cardBorder else semantic.subtleDivider,
        ),
        tonalElevation = if (enabled && semantic.isDark) 1.dp else 0.dp,
        shadowElevation = if (enabled && !semantic.isDark) 2.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (enabled) {
                                Brush.linearGradient(
                                    colors = listOf(
                                        resolvedAccentBg,
                                        resolvedAccentColor.copy(alpha = 0.16f),
                                    ),
                                )
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(resolvedAccentBg, resolvedAccentBg),
                                )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = resolvedAccentColor,
                        modifier = Modifier.size(26.dp),
                    )
                }
                if (!enabled) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    locked: Boolean = false,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        leadingIcon = if (locked) {
            {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else {
            null
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
            disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
        ),
        border = null,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics { role = Role.RadioButton }
            .testTag(testTag),
    )
}

@Composable
private fun CompanyDashboardButton(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, semantic.cardBorder),
        tonalElevation = if (semantic.isDark) 1.dp else 0.dp,
        shadowElevation = if (semantic.isDark) 0.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.tertiaryContainer,
                                MaterialTheme.colorScheme.primaryContainer,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Business,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun VariantRow(
    variant: VariantSuggestion,
    sortByGeneric: Boolean,
    showPrices: Boolean,
    onClick: () -> Unit,
    index: Int,
    testTagPrefix: String = "variant_card",
) {
    val strings = LocalStrings.current
    val localizedForm = MedicineBnLocalizer.localizeDosageForm(variant.dosageForm, strings.language)
    val priceBreakdown = remember(variant.approxMrpBdt, variant.packInfo, variant.dosageForm, strings.language) {
        MedicinePriceFormatter.parse(
            rawPrice = variant.approxMrpBdt,
            rawPackInfo = variant.packInfo,
            dosageForm = variant.dosageForm,
            language = strings.language,
        )
    }
    val sheetLabel = remember(priceBreakdown, strings.language) {
        priceBreakdown?.formatCompactSheetLabel(strings.language)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("${testTagPrefix}_$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val title = listOf(variant.brandName, variant.strength, localizedForm)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            val subtitle = if (sortByGeneric) {
                variant.manufacturer
            } else {
                listOf(variant.genericName, variant.manufacturer)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            Text(
                text = title,
                style = if (sortByGeneric) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))
        if (showPrices && priceBreakdown != null && priceBreakdown.hasAnyPrice) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(9.dp),
                ) {
                    Text(
                        text = priceBreakdown.primaryDisplay,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = if (strings.language == AppLanguage.EN) {
                                JetBrainsMonoFamily
                            } else {
                                MaterialTheme.typography.labelMedium.fontFamily
                            },
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (!sheetLabel.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(7.dp),
                    ) {
                        Text(
                            text = sheetLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = if (strings.language == AppLanguage.EN) {
                                    JetBrainsMonoFamily
                                } else {
                                    MaterialTheme.typography.labelSmall.fontFamily
                                },
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                .testTag("${testTagPrefix}_sheet_price_$index"),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Open ${variant.displayTitle}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickAccessSection(
    title: String,
    icon: ImageVector,
    iconTint: Color,
    items: List<CachedMedicineRecord>,
    onItemClick: (CachedMedicineRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.forEachIndexed { idx, record ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier
                        .clickable { onItemClick(record) }
                        .testTag("quick_record_$idx"),
                ) {
                    Text(
                        text = listOf(record.detail.searchedBrand, record.detail.strength)
                            .filter { it.isNotBlank() }
                            .joinToString(" "),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
