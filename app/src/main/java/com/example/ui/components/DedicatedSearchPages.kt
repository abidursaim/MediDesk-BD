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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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
import com.example.data.remote.CatalogSyncProgress
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.viewmodel.AiSearchUiState
import com.example.ui.viewmodel.CompanyBrowseUiState
import com.example.ui.viewmodel.VariantSearchUiState
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DedicatedDashboardHome(
    query: String,
    variantState: VariantSearchUiState,
    settings: AppSettings,
    catalogStats: CatalogStats,
    recentMedicines: List<CachedMedicineRecord>,
    bookmarkedMedicines: List<CachedMedicineRecord>,
    hasApiKey: Boolean,
    appUpdateInfo: AppUpdateInfo?,
    appUpdateDownloadState: AppUpdateDownloadState,
    isSyncingDb: Boolean,
    isDownloadingInitialCatalog: Boolean,
    catalogSyncProgress: CatalogSyncProgress?,
    showQuickAccessStrip: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onSearchLiveMarketPrice: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onSelectDashboardAction: (SearchMode) -> Unit,
    onOpenChatbot: () -> Unit,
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
        val locale = if (strings.language == AppLanguage.BN) Locale.forLanguageTag("bn-BD") else Locale.US
        NumberFormat.getIntegerInstance(locale)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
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

        if (isDownloadingInitialCatalog) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("initial_catalog_download_banner"),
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
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (strings.language == AppLanguage.BN) {
                                "সর্বশেষ বাংলাদেশ মেডিসিন ক্যাটালগ ডাউনলোড হচ্ছে..."
                            } else {
                                "Downloading latest Bangladesh medicine catalog..."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    val progress = catalogSyncProgress
                    if (progress != null && progress.expectedTotal > 0) {
                        LinearProgressIndicator(
                            progress = { (progress.syncedCount.toFloat() / progress.expectedTotal.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "${numFmt.format(progress.syncedCount)} / ${numFmt.format(progress.expectedTotal)} medicines",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Calm, spacious Hero Card
        val glowPrimary = MaterialTheme.colorScheme.primary.copy(alpha = if (semantic.isDark) 0.14f else 0.09f)
        val glowSecondary = MaterialTheme.colorScheme.secondary.copy(alpha = if (semantic.isDark) 0.12f else 0.09f)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(0.8.dp, semantic.subtleDivider),
            tonalElevation = if (semantic.isDark) 1.dp else 0.dp,
            shadowElevation = if (semantic.isDark) 0.dp else 1.dp,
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
                                radius = size.maxDimension * 0.45f,
                            ),
                            radius = size.maxDimension * 0.45f,
                            center = Offset(size.width * 0.08f, size.height * 0.95f),
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
                        if (catalogStats.sourceUrlCount > 0) {
                            StatusPill(
                                label = if (strings.language == AppLanguage.BN) {
                                    "${numFmt.format(catalogStats.sourceUrlCount)} লাইভ লিংক"
                                } else {
                                    "${numFmt.format(catalogStats.sourceUrlCount)} live links"
                                },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                icon = Icons.Rounded.Public,
                            )
                        }
                        if (catalogStats.herbalBrandCount > 0) {
                            StatusPill(
                                label = if (strings.language == AppLanguage.BN) {
                                    "${numFmt.format(catalogStats.herbalBrandCount)} হার্বাল"
                                } else {
                                    "${numFmt.format(catalogStats.herbalBrandCount)} herbal"
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                icon = Icons.Rounded.Eco,
                            )
                        }
                    }
                    Surface(
                        onClick = onSyncDbNow,
                        enabled = !isSyncingDb,
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(0.8.dp, semantic.cardBorder),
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
                        border = BorderStroke(0.8.dp, semantic.cardBorder),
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

        // General Search bar right on the main screen (searches brands, generics, and classes)
        val isBn = strings.language == AppLanguage.BN
        FocusedSearchInputBar(
            query = query,
            placeholder = if (isBn) {
                "যেকোনো ব্র্যান্ড, জেনেরিক বা ওষুধ খুঁজুন..."
            } else {
                "Search any brand, generic, or medicine..."
            },
            leadingIcon = Icons.Rounded.Search,
            searchFocusSignal = 0,
            examples = emptyList(),
            onQueryChange = onQueryChange,
            onSubmitSearch = { onSubmitSearch(null, false) },
            onSelectExample = { onSubmitSearch(it, false) },
            onClearSearch = onClearSearch,
        )

        val hasActiveGeneralResults = variantState !is VariantSearchUiState.Idle
        if (hasActiveGeneralResults) {
            VariantResultsBody(
                variantState = variantState,
                settings = settings,
                groupByGeneric = false,
                onSubmitSearch = onSubmitSearch,
                onSearchLiveMarketPrice = onSearchLiveMarketPrice,
                onSelectVariant = onSelectVariant,
                onOpenSettings = onOpenSettings,
                idleIcon = Icons.Rounded.Search,
                idleTitle = "",
                idleHint = "",
            )
        }

        // Dedicated entry-point cards for every search page
        DashboardBigActionGrid(
            companyCount = catalogStats.companyCount,
            hasAiEnabled = hasApiKey,
            onBrandSearch = { onSelectDashboardAction(SearchMode.BRAND) },
            onGenericSearch = { onSelectDashboardAction(SearchMode.GENERIC) },
            onCompanySearch = { onSelectDashboardAction(SearchMode.COMPANY) },
            onAiSearch = { onSelectDashboardAction(SearchMode.AI_SEARCH) },
            onOpenChatbot = onOpenChatbot,
            onOpenSettings = onOpenSettings,
        )

        if (!hasActiveGeneralResults && showQuickAccessStrip && bookmarkedMedicines.isNotEmpty()) {
            QuickAccessSection(
                title = strings.bookmarksTitle,
                icon = Icons.Rounded.Bookmark,
                iconTint = BookmarkGold,
                items = bookmarkedMedicines,
                onItemClick = onOpenCachedRecord,
            )
        }
        if (!hasActiveGeneralResults && showQuickAccessStrip && recentMedicines.isNotEmpty()) {
            QuickAccessSection(
                title = strings.recentLookupsTitle,
                icon = Icons.Rounded.History,
                iconTint = MaterialTheme.colorScheme.primary,
                items = recentMedicines.take(6),
                onItemClick = onOpenCachedRecord,
            )
        }
    }
}

@Composable
fun DedicatedBrandSearchPage(
    query: String,
    searchFocusSignal: Int,
    variantState: VariantSearchUiState,
    settings: AppSettings,
    brandCount: Int,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onSearchLiveMarketPrice: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val isBn = strings.language == AppLanguage.BN
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("page_brand_search"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DedicatedPageHeroBanner(
            icon = Icons.Rounded.LocalPharmacy,
            description = if (isBn) {
                "ব্র্যান্ড নাম দিয়ে খুঁজুন ও লাইভ মূল্য দেখুন"
            } else {
                "Search by brand name with live price checks"
            },
            badgeText = if (brandCount > 0) {
                if (isBn) "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("bn-BD")).format(brandCount)} ব্র্যান্ড"
                else "${NumberFormat.getIntegerInstance(Locale.US).format(brandCount)} brands"
            } else null,
            accentColor = MaterialTheme.colorScheme.primary,
            accentBg = MaterialTheme.colorScheme.primaryContainer,
        )

        FocusedSearchInputBar(
            query = query,
            placeholder = strings.searchPlaceholderBrand,
            leadingIcon = Icons.Rounded.Medication,
            searchFocusSignal = searchFocusSignal,
            examples = QUICK_BRAND_EXAMPLES,
            onQueryChange = onQueryChange,
            onSubmitSearch = { onSubmitSearch(null, false) },
            onSelectExample = { onSubmitSearch(it, false) },
            onClearSearch = onClearSearch,
        )

        VariantResultsBody(
            variantState = variantState,
            settings = settings,
            groupByGeneric = false,
            onSubmitSearch = onSubmitSearch,
            onSearchLiveMarketPrice = onSearchLiveMarketPrice,
            onSelectVariant = onSelectVariant,
            onOpenSettings = onOpenSettings,
            idleIcon = Icons.Rounded.LocalPharmacy,
            idleTitle = if (isBn) "যেকোনো ব্র্যান্ডের নাম লিখুন" else "Type any medicine brand name",
            idleHint = if (isBn) {
                "দ্রুত খুঁজতে উপরের চিপগুলোতে ট্যাপ করুন (যেমন: Napa, Monas, Seclo)"
            } else {
                "Tap a quick chip above or type at least 2 letters to search all brands offline and online."
            },
        )
    }
}

@Composable
fun DedicatedGenericSearchPage(
    query: String,
    searchFocusSignal: Int,
    variantState: VariantSearchUiState,
    settings: AppSettings,
    genericCount: Int,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onSearchLiveMarketPrice: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val isBn = strings.language == AppLanguage.BN
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("page_generic_search"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DedicatedPageHeroBanner(
            icon = Icons.Rounded.Science,
            description = if (isBn) {
                "জেনেরিক অনুযায়ী সব বিকল্প ব্র্যান্ড তুলনা করুন"
            } else {
                "Compare equivalent brands by generic molecule"
            },
            badgeText = if (genericCount > 0) {
                if (isBn) "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("bn-BD")).format(genericCount)} জেনেরিক"
                else "${NumberFormat.getIntegerInstance(Locale.US).format(genericCount)} generics"
            } else null,
            accentColor = MaterialTheme.colorScheme.secondary,
            accentBg = MaterialTheme.colorScheme.secondaryContainer,
        )

        FocusedSearchInputBar(
            query = query,
            placeholder = strings.searchPlaceholderGeneric,
            leadingIcon = Icons.Rounded.Science,
            searchFocusSignal = searchFocusSignal,
            examples = QUICK_GENERIC_EXAMPLES,
            onQueryChange = onQueryChange,
            onSubmitSearch = { onSubmitSearch(null, false) },
            onSelectExample = { onSubmitSearch(it, false) },
            onClearSearch = onClearSearch,
        )

        VariantResultsBody(
            variantState = variantState,
            settings = settings,
            groupByGeneric = true,
            onSubmitSearch = onSubmitSearch,
            onSearchLiveMarketPrice = onSearchLiveMarketPrice,
            onSelectVariant = onSelectVariant,
            onOpenSettings = onOpenSettings,
            idleIcon = Icons.Rounded.Science,
            idleTitle = if (isBn) "যেকোনো জেনেরিক নাম লিখুন" else "Search by generic molecule",
            idleHint = if (isBn) {
                "একই জেনেরিকের সকল কোম্পানির ব্র্যান্ড ও দাম পাশাপাশি দেখুন।"
            } else {
                "Compare brands and prices across manufacturers for Paracetamol, Montelukast, Omeprazole and more."
            },
        )
    }
}

@Composable
fun DedicatedCompanySearchPage(
    query: String,
    searchFocusSignal: Int,
    companyBrowseState: CompanyBrowseUiState,
    companyCount: Int,
    showPrices: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onClearSearch: () -> Unit,
    onSelectCompany: (CompanySummary) -> Unit,
    onClearSelectedCompany: () -> Unit,
    onCompanyMedicineFilterChange: (String) -> Unit,
    onSelectCompanyDosageForm: (String?) -> Unit,
    onToggleCompanySortByGeneric: () -> Unit,
    onShowMoreCompanies: () -> Unit,
    onShowAllCompanies: () -> Unit,
    onLoadMoreCompanyMedicines: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val isBn = strings.language == AppLanguage.BN
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("page_company_search"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (companyBrowseState.selectedCompany == null) {
            DedicatedPageHeroBanner(
                icon = Icons.Rounded.Business,
                description = if (isBn) {
                    "কোম্পানি অনুযায়ী সম্পূর্ণ ওষুধ তালিকা ব্রাউজ করুন"
                } else {
                    "Browse manufacturers & filter by dosage form"
                },
                badgeText = if (companyCount > 0) {
                    if (isBn) "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("bn-BD")).format(companyCount)} কোম্পানি"
                    else "${NumberFormat.getIntegerInstance(Locale.US).format(companyCount)} companies"
                } else null,
                accentColor = MaterialTheme.colorScheme.tertiary,
                accentBg = MaterialTheme.colorScheme.tertiaryContainer,
            )

            FocusedSearchInputBar(
                query = query,
                placeholder = strings.searchPlaceholderCompany,
                leadingIcon = Icons.Rounded.Business,
                searchFocusSignal = searchFocusSignal,
                examples = QUICK_COMPANY_EXAMPLES,
                onQueryChange = onQueryChange,
                onSubmitSearch = { onSubmitSearch(null, false) },
                onSelectExample = { onSubmitSearch(it, false) },
                onClearSearch = onClearSearch,
            )
        }

        CompanySearchAndBrowseView(
            state = companyBrowseState,
            showPrices = showPrices,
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
    }
}

@Composable
fun DedicatedAiSearchPage(
    query: String,
    searchFocusSignal: Int,
    aiSearchState: AiSearchUiState,
    settings: AppSettings,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onClearSearch: () -> Unit,
    onOpenGuidedMedicine: (AiGuidedMedicineItem) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current
    val isBn = strings.language == AppLanguage.BN
    val examples = if (isBn) QUICK_AI_EXAMPLES_BN else QUICK_AI_EXAMPLES_EN

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("page_ai_search"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DedicatedPageHeroBanner(
            icon = Icons.Rounded.AutoAwesome,
            description = if (isBn) {
                "লক্ষণ বা ওষুধ লিখে AI নির্দেশনা পান"
            } else {
                "Describe symptoms or a medicine for guidance"
            },
            badgeText = if (settings.hasApiKey) {
                settings.effectiveModelId.substringAfterLast('/')
            } else {
                if (isBn) "API কী প্রয়োজন" else "API key"
            },
            accentColor = MaterialTheme.colorScheme.primary,
            accentBg = MaterialTheme.colorScheme.primaryContainer,
        )

        if (!settings.hasApiKey) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(0.8.dp, semantic.subtleDivider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Text(
                        text = if (isBn) "AI সার্চ আনলক করুন" else "Unlock AI Search",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = strings.aiLockedNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_search_unlock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.actionSettings)
                    }
                }
            }
            return@Column
        }

        FocusedSearchInputBar(
            query = query,
            placeholder = strings.searchPlaceholderAi,
            leadingIcon = Icons.Rounded.AutoAwesome,
            searchFocusSignal = searchFocusSignal,
            examples = examples,
            onQueryChange = onQueryChange,
            onSubmitSearch = { onSubmitSearch(null, false) },
            onSelectExample = { onSubmitSearch(it, false) },
            onClearSearch = onClearSearch,
        )

        when (aiSearchState) {
            is AiSearchUiState.Idle -> {
                DedicatedEmptyPromptCard(
                    icon = Icons.Rounded.AutoAwesome,
                    title = if (isBn) "কী জানতে চান লিখুন" else "Ask about symptoms or medicines",
                    hint = if (isBn) {
                        "যেমন: \"জ্বর ও মাথাব্যথা\", \"গ্যাস্ট্রিক ও অ্যাসিডিটি\", অথবা \"Monas 10 mg\"।"
                    } else {
                        "Try \"Fever & headache\", \"Acidity / GERD\", or \"Monas 10 mg\" for structured suggestions."
                    },
                )
            }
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
    }
}

@Composable
private fun DedicatedPageHeroBanner(
    icon: ImageVector,
    description: String,
    badgeText: String?,
    accentColor: Color,
    accentBg: Color,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        color = accentBg.copy(alpha = if (semantic.isDark) 0.42f else 0.56f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.8.dp, accentColor.copy(alpha = if (semantic.isDark) 0.24f else 0.14f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = if (semantic.isDark) 0.5f else 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (semantic.isDark) 0.62f else 0.88f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(0.6.dp, accentColor.copy(alpha = 0.16f)),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusedSearchInputBar(
    query: String,
    placeholder: String,
    leadingIcon: ImageVector,
    searchFocusSignal: Int,
    examples: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectExample: (String) -> Unit,
    onClearSearch: () -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(searchFocusSignal) {
        if (searchFocusSignal > 0) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = leadingIcon,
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
                        onClick = onSubmitSearch,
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
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = semantic.cardBorder,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .testTag("medicine_search_input"),
        )

        if (examples.isNotEmpty()) {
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
                        border = BorderStroke(0.8.dp, semantic.cardBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onSelectExample(sample) }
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariantResultsBody(
    variantState: VariantSearchUiState,
    settings: AppSettings,
    groupByGeneric: Boolean,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onSearchLiveMarketPrice: (String) -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onOpenSettings: () -> Unit,
    idleIcon: ImageVector,
    idleTitle: String,
    idleHint: String,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current

    when (variantState) {
        is VariantSearchUiState.Idle -> {
            DedicatedEmptyPromptCard(icon = idleIcon, title = idleTitle, hint = idleHint)
        }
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = strings.variantsTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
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
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(0.8.dp, semantic.subtleDivider),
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
                            textAlign = TextAlign.Center,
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
                            Text("Search Live Market Price")
                        }
                    }
                }
            } else if (groupByGeneric) {
                val grouped = result.variants.groupBy { it.genericName.ifBlank { result.query } }
                var cardCounter = 0
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    grouped.forEach { (genericTitle, items) ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(0.8.dp, semantic.cardBorder.copy(alpha = 0.85f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        text = genericTitle,
                                        style = MaterialTheme.typography.titleLarge,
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
                                ResponsiveVariantGrid(
                                    variants = items,
                                    sortByGeneric = true,
                                    showPrices = settings.showPrices,
                                    startIndex = cardCounter,
                                    onSelectVariant = onSelectVariant,
                                )
                                cardCounter += items.size
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(0.8.dp, semantic.cardBorder.copy(alpha = 0.85f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ResponsiveVariantGrid(
                        variants = result.variants,
                        sortByGeneric = false,
                        showPrices = settings.showPrices,
                        startIndex = 0,
                        onSelectVariant = onSelectVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResponsiveVariantGrid(
    variants: List<VariantSuggestion>,
    sortByGeneric: Boolean,
    showPrices: Boolean,
    startIndex: Int,
    onSelectVariant: (VariantSuggestion) -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val useTwoCols = maxWidth >= 600.dp
        if (useTwoCols) {
            val rows = variants.chunked(2)
            Column {
                rows.forEachIndexed { rowIdx, pair ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f)) {
                            VariantRow(
                                variant = pair[0],
                                sortByGeneric = sortByGeneric,
                                showPrices = showPrices,
                                onClick = { onSelectVariant(pair[0]) },
                                index = startIndex + rowIdx * 2,
                            )
                        }
                        if (pair.size > 1) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .heightIn(min = 68.dp)
                                    .background(semantic.subtleDivider),
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                VariantRow(
                                    variant = pair[1],
                                    sortByGeneric = sortByGeneric,
                                    showPrices = showPrices,
                                    onClick = { onSelectVariant(pair[1]) },
                                    index = startIndex + rowIdx * 2 + 1,
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                    if (rowIdx < rows.lastIndex) {
                        HorizontalDivider(color = semantic.subtleDivider)
                    }
                }
            }
        } else {
            Column {
                variants.forEachIndexed { index, variant ->
                    VariantRow(
                        variant = variant,
                        sortByGeneric = sortByGeneric,
                        showPrices = showPrices,
                        onClick = { onSelectVariant(variant) },
                        index = startIndex + index,
                    )
                    if (index < variants.lastIndex) {
                        HorizontalDivider(
                            color = semantic.subtleDivider,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DedicatedEmptyPromptCard(
    icon: ImageVector,
    title: String,
    hint: String,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.8.dp, semantic.subtleDivider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
