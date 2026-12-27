package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.SearchMode
import com.example.data.model.ThemeMode
import com.example.data.remote.ApkUpdateManager
import com.example.ui.components.AboutDeveloperDialog
import com.example.ui.components.AiChatbotScreen
import com.example.ui.components.AppUpdateConflictDialog
import com.example.ui.components.DedicatedAiSearchPage
import com.example.ui.components.DedicatedBrandSearchPage
import com.example.ui.components.DedicatedCompanySearchPage
import com.example.ui.components.DedicatedDashboardHome
import com.example.ui.components.DedicatedGenericSearchPage
import com.example.ui.components.DisclaimerFooter
import com.example.ui.components.MediDeskTopBar
import com.example.ui.components.MedicineDetailView
import com.example.ui.components.SettingsDialog
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.theme.MediDeskTheme
import com.example.ui.viewmodel.DetailUiState
import com.example.ui.viewmodel.MediDeskViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ActiveDestination {
    DASHBOARD,
    BRAND_SEARCH,
    GENERIC_SEARCH,
    COMPANY_SEARCH,
    AI_SEARCH,
    CHATBOT,
    DETAIL,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediDeskApp(
    viewModel: MediDeskViewModel = viewModel(
        factory = (LocalContext.current.applicationContext as? Application)
            ?.let { ViewModelProvider.AndroidViewModelFactory(it) },
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isDark = when (uiState.settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var aboutDialogVisible by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshInstallPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val openReleasePage: (String) -> Unit = { url ->
        if (url.isNotBlank()) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            }.onFailure {
                viewModel.notifyMessage("Unable to open release link.")
            }
        }
    }

    val openInstallPermissionSettings: () -> Unit = {
        runCatching {
            context.startActivity(ApkUpdateManager.createUnknownAppSourcesIntent(context))
        }.onFailure {
            viewModel.notifyMessage("Unable to open install permission settings.")
        }
    }

    val installDownloadedApk: (String) -> Unit = { apkPath ->
        val apkFile = File(apkPath)
        when {
            !apkFile.exists() -> {
                viewModel.notifyMessage("Downloaded APK file was removed. Please download again.")
                viewModel.resetUpdateDownloadState()
            }
            !ApkUpdateManager.canRequestPackageInstalls(context) -> {
                openInstallPermissionSettings()
            }
            else -> {
                runCatching {
                    context.startActivity(ApkUpdateManager.createInstallIntent(context, apkFile))
                }.onFailure { err ->
                    viewModel.notifyMessage("Unable to launch installer: ${err.message ?: "Unknown error"}")
                }
            }
        }
    }

    val uninstallCurrentApp: () -> Unit = {
        runCatching {
            context.startActivity(ApkUpdateManager.createUninstallCurrentIntent(context))
        }.onFailure {
            viewModel.notifyMessage("Unable to open uninstall screen.")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = viewModel.generateExportJson()
                    withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: throw IOException("Unable to open destination file.")
                        stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }
                    viewModel.notifyMessage("Backup exported successfully.")
                } catch (e: Exception) {
                    viewModel.notifyMessage("Export failed: ${e.message ?: "Unable to write file"}")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        }.orEmpty()
                    }
                    if (content.isNotBlank()) {
                        viewModel.importBackupJson(content)
                    } else {
                        viewModel.notifyMessage("Selected file is empty.")
                    }
                } catch (e: Exception) {
                    viewModel.notifyMessage("Import failed: ${e.message ?: "Unable to read file"}")
                }
            }
        }
    }

    val isViewingDetail = uiState.detailState !is DetailUiState.None
    val destination = when {
        isViewingDetail -> ActiveDestination.DETAIL
        uiState.isChatbotOpen -> ActiveDestination.CHATBOT
        uiState.isSearchModeActive -> when (uiState.searchMode) {
            SearchMode.BRAND -> ActiveDestination.BRAND_SEARCH
            SearchMode.GENERIC -> ActiveDestination.GENERIC_SEARCH
            SearchMode.COMPANY -> ActiveDestination.COMPANY_SEARCH
            SearchMode.AI_SEARCH -> ActiveDestination.AI_SEARCH
        }
        else -> ActiveDestination.DASHBOARD
    }
    val hasSelectedCompany = destination == ActiveDestination.COMPANY_SEARCH &&
        uiState.companyBrowse.selectedCompany != null
    val hasGeneralSearchHome = destination == ActiveDestination.DASHBOARD &&
        (uiState.searchQuery.isNotBlank() || uiState.variantState !is com.example.ui.viewmodel.VariantSearchUiState.Idle)

    BackHandler(enabled = destination != ActiveDestination.DASHBOARD || hasGeneralSearchHome) {
        when {
            destination == ActiveDestination.DETAIL -> viewModel.navigateBackFromDetail()
            destination == ActiveDestination.CHATBOT -> viewModel.closeChatbot()
            hasSelectedCompany -> viewModel.clearSelectedCompany()
            hasGeneralSearchHome -> viewModel.clearSearch()
            else -> viewModel.returnToDashboardHome()
        }
    }

    MediDeskTheme(
        darkTheme = isDark,
        language = uiState.settings.language,
        fontScaleMode = uiState.settings.fontScale,
    ) {
        val semantic = LocalMediDeskColors.current
        val isImeVisible = WindowInsets.isImeVisible
        val showDisclaimerBar = uiState.disclaimerDismissed == false && !isImeVisible

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.navigationBars.union(WindowInsets.ime)
                                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        ),
                    )
                },
                topBar = {
                    val strings = LocalStrings.current
                    val topBarTitle = when (destination) {
                        ActiveDestination.DASHBOARD -> null
                        ActiveDestination.BRAND_SEARCH -> strings.actionBrandSearchTitle
                        ActiveDestination.GENERIC_SEARCH -> strings.actionGenericSearchTitle
                        ActiveDestination.COMPANY_SEARCH -> uiState.companyBrowse.selectedCompany?.name ?: strings.actionCompanySearchTitle
                        ActiveDestination.AI_SEARCH -> strings.actionAiSearchTitle
                        ActiveDestination.CHATBOT -> strings.chatbotTitle
                        ActiveDestination.DETAIL -> (uiState.detailState as? DetailUiState.Success)?.record?.detail?.searchedBrand ?: strings.appName
                    }
                    val topBarSubtitle = when (destination) {
                        ActiveDestination.BRAND_SEARCH -> if (uiState.catalogStats.brandCount > 0) "${uiState.catalogStats.brandCount} brands" else null
                        ActiveDestination.GENERIC_SEARCH -> if (uiState.catalogStats.genericCount > 0) "${uiState.catalogStats.genericCount} generics" else null
                        ActiveDestination.COMPANY_SEARCH -> uiState.companyBrowse.selectedCompany?.let { "${it.brandCount} products" }
                            ?: if (uiState.catalogStats.companyCount > 0) "${uiState.catalogStats.companyCount} companies" else null
                        ActiveDestination.AI_SEARCH -> if (uiState.settings.hasApiKey) uiState.settings.aiProvider.displayName else null
                        ActiveDestination.DETAIL -> (uiState.detailState as? DetailUiState.Success)?.record?.detail?.genericName?.takeIf { it.isNotBlank() }
                        else -> null
                    }
                    MediDeskTopBar(
                        showBackButton = destination != ActiveDestination.DASHBOARD,
                        onBackClick = {
                            when {
                                destination == ActiveDestination.DETAIL -> viewModel.navigateBackFromDetail()
                                destination == ActiveDestination.CHATBOT -> viewModel.closeChatbot()
                                hasSelectedCompany -> viewModel.clearSelectedCompany()
                                else -> viewModel.returnToDashboardHome()
                            }
                        },
                        hasApiKey = uiState.settings.hasApiKey,
                        isDarkTheme = isDark,
                        onToggleTheme = { viewModel.toggleQuickDarkMode(isDark) },
                        onToggleLanguage = { viewModel.toggleQuickLanguage(uiState.settings.language) },
                        onOpenSettings = { viewModel.openSettings() },
                        title = topBarTitle,
                        subtitle = topBarSubtitle,
                    )
                },
                bottomBar = {
                    AnimatedVisibility(
                        visible = showDisclaimerBar,
                        exit = if (isImeVisible) ExitTransition.None else fadeOut() + shrinkVertically(),
                    ) {
                        DisclaimerFooter(
                            onDismiss = { viewModel.dismissDisclaimer() },
                        )
                    }
                },
            ) { innerPadding ->
                val contentBottomModifier = if (showDisclaimerBar) {
                    Modifier.imePadding()
                } else {
                    Modifier.windowInsetsPadding(
                        WindowInsets.navigationBars.union(WindowInsets.ime)
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    )
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .then(contentBottomModifier),
                ) {
                    val isWideScreen = maxWidth >= 840.dp
                    val activeDetailKey = (uiState.detailState as? DetailUiState.Success)?.record?.cacheKey

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isWideScreen) {
                            HistorySidebar(
                                bookmarks = uiState.bookmarkedMedicines,
                                recent = uiState.recentMedicines,
                                activeCacheKey = activeDetailKey,
                                onSelectRecord = { viewModel.openCachedRecord(it) },
                                onDeleteRecord = { viewModel.removeCachedMedicine(it) },
                                modifier = Modifier
                                    .width(272.dp)
                                    .fillMaxHeight(),
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(semantic.subtleDivider),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            AnimatedContent(
                                targetState = destination,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "destination_transition",
                                modifier = Modifier.fillMaxSize(),
                            ) { dest ->
                                when (dest) {
                                    ActiveDestination.CHATBOT -> {
                                        AiChatbotScreen(
                                            messages = uiState.chatMessages,
                                            isSending = uiState.isChatSending,
                                            error = uiState.chatError,
                                            activeModelId = uiState.settings.effectiveModelId,
                                            activeProviderName = uiState.settings.aiProvider.displayName,
                                            showPrices = uiState.settings.showPrices,
                                            onSendMessage = { viewModel.sendChatMessage(it) },
                                            onRetryLastMessage = { viewModel.retryLastMessage() },
                                            onClearChat = { viewModel.clearChatHistory() },
                                            onOpenMedicine = { viewModel.openGuidedMedicineDetail(it) },
                                            onOpenSettings = { viewModel.openSettings() },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 820.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                        )
                                    }

                                    ActiveDestination.DETAIL -> {
                                        MedicineDetailView(
                                            detailState = uiState.detailState,
                                            isRefreshing = uiState.isRefreshingDetail,
                                            isRefreshingOnline = uiState.isRefreshingDetailOnline,
                                            isLoadingClinicalGuide = uiState.isLoadingClinicalGuide,
                                            clinicalGuide = uiState.clinicalGuide,
                                            hasApiKey = uiState.settings.hasApiKey,
                                            showPrices = uiState.settings.showPrices,
                                            showSafetyNotes = uiState.settings.showSafetyNotes,
                                            alternativeFilter = uiState.alternativeFilter,
                                            onAlternativeFilterChange = { viewModel.updateAlternativeFilter(it) },
                                            onSelectAlternative = { viewModel.openAlternativeBrand(it) },
                                            onShowAlternativeBrands = { generic, strength ->
                                                viewModel.showAlternativeBrandsForGeneric(generic, strength)
                                            },
                                            onRequestClinicalGuide = { forceRefresh ->
                                                viewModel.requestClinicalDosageGuide(forceRefresh)
                                            },
                                            onToggleBookmark = { viewModel.toggleBookmark(it) },
                                            onRefreshFromAi = { viewModel.refreshCurrentDetail() },
                                            onRefreshLiveOnline = { viewModel.refreshCurrentDetailOnline() },
                                            onUpdatePrice = { unit, strip, pack ->
                                                viewModel.updateCurrentMedicinePrice(unit, strip, pack)
                                            },
                                            onOpenSourceUrl = openReleasePage,
                                            onOpenSettings = { viewModel.openSettings() },
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 880.dp),
                                        )
                                    }

                                    ActiveDestination.DASHBOARD -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 920.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            DedicatedDashboardHome(
                                                query = uiState.searchQuery,
                                                variantState = uiState.variantState,
                                                settings = uiState.settings,
                                                catalogStats = uiState.catalogStats,
                                                recentMedicines = uiState.recentMedicines,
                                                bookmarkedMedicines = uiState.bookmarkedMedicines,
                                                hasApiKey = uiState.settings.hasApiKey,
                                                appUpdateInfo = uiState.appUpdateInfo,
                                                appUpdateDownloadState = uiState.appUpdateDownloadState,
                                                isSyncingDb = uiState.isSyncingDb,
                                                isDownloadingInitialCatalog = uiState.isDownloadingInitialCatalog,
                                                catalogSyncProgress = uiState.catalogSyncProgress,
                                                showQuickAccessStrip = !isWideScreen,
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onSearchLiveMarketPrice = { q -> viewModel.searchLiveMarketPrice(q) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onSelectVariant = { viewModel.selectVariant(it) },
                                                onSelectDashboardAction = { viewModel.selectDashboardAction(it) },
                                                onOpenChatbot = { viewModel.openChatbot() },
                                                onOpenCachedRecord = { viewModel.openCachedRecord(it) },
                                                onOpenSettings = { viewModel.openSettings() },
                                                onSyncDbNow = { viewModel.syncDatabaseNow() },
                                                onOpenAbout = { aboutDialogVisible = true },
                                                onStartInAppUpdate = { asset -> viewModel.startInAppUpdateDownload(asset) },
                                                onCancelInAppUpdate = { viewModel.cancelUpdateDownload() },
                                                onInstallDownloadedApk = installDownloadedApk,
                                                onOpenInstallPermissionSettings = openInstallPermissionSettings,
                                                onOpenReleasePage = openReleasePage,
                                                onDismissUpdateBanner = { viewModel.dismissAppUpdateBanner() },
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }

                                    ActiveDestination.BRAND_SEARCH -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 920.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            DedicatedBrandSearchPage(
                                                query = uiState.searchQuery,
                                                searchFocusSignal = uiState.searchFocusSignal,
                                                variantState = uiState.variantState,
                                                settings = uiState.settings,
                                                brandCount = uiState.catalogStats.brandCount,
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onSearchLiveMarketPrice = { q -> viewModel.searchLiveMarketPrice(q) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onSelectVariant = { viewModel.selectVariant(it) },
                                                onOpenSettings = { viewModel.openSettings() },
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }

                                    ActiveDestination.GENERIC_SEARCH -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 920.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            DedicatedGenericSearchPage(
                                                query = uiState.searchQuery,
                                                searchFocusSignal = uiState.searchFocusSignal,
                                                variantState = uiState.variantState,
                                                settings = uiState.settings,
                                                genericCount = uiState.catalogStats.genericCount,
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onSearchLiveMarketPrice = { q -> viewModel.searchLiveMarketPrice(q) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onSelectVariant = { viewModel.selectVariant(it) },
                                                onOpenSettings = { viewModel.openSettings() },
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }

                                    ActiveDestination.COMPANY_SEARCH -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 920.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            DedicatedCompanySearchPage(
                                                query = uiState.searchQuery,
                                                searchFocusSignal = uiState.searchFocusSignal,
                                                companyBrowseState = uiState.companyBrowse,
                                                companyCount = uiState.catalogStats.companyCount,
                                                showPrices = uiState.settings.showPrices,
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onSelectCompany = { viewModel.selectCompany(it) },
                                                onClearSelectedCompany = { viewModel.clearSelectedCompany() },
                                                onCompanyMedicineFilterChange = { viewModel.onCompanyMedicineFilterChanged(it) },
                                                onSelectCompanyDosageForm = { viewModel.selectCompanyDosageForm(it) },
                                                onToggleCompanySortByGeneric = { viewModel.toggleCompanySortByGeneric() },
                                                onShowMoreCompanies = { viewModel.showMoreCompanies() },
                                                onShowAllCompanies = { viewModel.showAllCompanies() },
                                                onLoadMoreCompanyMedicines = { viewModel.loadMoreCompanyMedicines() },
                                                onSelectVariant = { viewModel.selectVariant(it) },
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }

                                    ActiveDestination.AI_SEARCH -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 880.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            DedicatedAiSearchPage(
                                                query = uiState.searchQuery,
                                                searchFocusSignal = uiState.searchFocusSignal,
                                                aiSearchState = uiState.aiSearchState,
                                                settings = uiState.settings,
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onOpenGuidedMedicine = { viewModel.openGuidedMedicineDetail(it) },
                                                onOpenSettings = { viewModel.openSettings() },
                                            )
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.settingsDialogVisible) {
                val selectedCatalogSources by viewModel.selectedCatalogSources.collectAsStateWithLifecycle()
                val multiSourceSyncProgress by viewModel.multiSourceSyncProgress.collectAsStateWithLifecycle()
                SettingsDialog(
                    initialSettings = uiState.settings,
                    modelPresets = uiState.modelPresets,
                    modelPresetsByProvider = uiState.modelPresetsByProvider,
                    catalogStats = uiState.catalogStats,
                    syncMetadata = uiState.syncMetadata,
                    verificationReport = uiState.verificationReport,
                    isVerifyingDatabases = uiState.isVerifyingDatabases,
                    roomCatalogCount = uiState.roomCatalogCount,
                    catalogSyncProgress = uiState.catalogSyncProgress,
                    cachedCount = uiState.cachedCount,
                    isCheckingAppUpdate = uiState.isCheckingAppUpdate,
                    isSyncingDb = uiState.isSyncingDb,
                    isUpdatingAi = uiState.isUpdatingAi,
                    appUpdateInfo = uiState.appUpdateInfo,
                    appUpdateDownloadState = uiState.appUpdateDownloadState,
                    onDismiss = { viewModel.closeSettings() },
                    onSave = { viewModel.saveSettings(it) },
                    onCheckAppUpdateNow = { repo -> viewModel.checkAppUpdatesNow(repo) },
                    onStartInAppUpdate = { asset -> viewModel.startInAppUpdateDownload(asset) },
                    onCancelInAppUpdate = { viewModel.cancelUpdateDownload() },
                    onInstallDownloadedApk = installDownloadedApk,
                    onOpenInstallPermissionSettings = openInstallPermissionSettings,
                    onOpenReleasePage = openReleasePage,
                    onDismissUpdateBanner = { viewModel.dismissAppUpdateBanner() },
                    onSyncDbNow = { repo -> viewModel.syncDatabaseNow(repo) },
                    onUpdateAiNow = { provider, key -> viewModel.updateAiModelsNow(provider, key) },
                    onExportJson = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportLauncher.launch("medidesk_backup_$stamp.json")
                    },
                    onImportJson = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onVerifyOfflineDb = { viewModel.verifyOfflineDatabase() },
                    onClearCache = { viewModel.clearAllCache() },
                    selectedCatalogSources = selectedCatalogSources,
                    multiSourceSyncProgress = multiSourceSyncProgress,
                    onToggleCatalogSource = { viewModel.toggleCatalogSource(it) },
                    onStartFullMultiSourceSync = { repo -> viewModel.startFullMultiSourceSync(repo) },
                    onPauseOrResumeFullSync = { viewModel.pauseOrResumeMultiSourceSync() },
                    onCancelFullSync = { viewModel.cancelMultiSourceSync() },
                )
            }

            val conflictState = uiState.appUpdateDownloadState as? AppUpdateDownloadState.ConflictDetected
            if (conflictState != null) {
                AppUpdateConflictDialog(
                    conflict = conflictState,
                    onTryAlternateAsset = { alt -> viewModel.startInAppUpdateDownload(alt) },
                    onUninstallCurrent = uninstallCurrentApp,
                    onOpenReleasePage = openReleasePage,
                    onDismiss = { viewModel.resetUpdateDownloadState() },
                )
            }

            if (aboutDialogVisible) {
                AboutDeveloperDialog(
                    githubRepo = uiState.settings.githubRepo,
                    brandCount = uiState.catalogStats.brandCount,
                    onDismiss = { aboutDialogVisible = false },
                )
            }
        }
    }
}

@Composable
private fun HistorySidebar(
    bookmarks: List<CachedMedicineRecord>,
    recent: List<CachedMedicineRecord>,
    activeCacheKey: String?,
    onSelectRecord: (CachedMedicineRecord) -> Unit,
    onDeleteRecord: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.testTag("history_sidebar"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (bookmarks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = BookmarkGold,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = strings.bookmarksTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    bookmarks.forEach { record ->
                        SidebarRecordRow(
                            record = record,
                            isActive = record.cacheKey == activeCacheKey,
                            onClick = { onSelectRecord(record) },
                            onDelete = { onDeleteRecord(record.cacheKey) },
                        )
                    }
                }
                HorizontalDivider(color = LocalMediDeskColors.current.subtleDivider)
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = strings.recentLookupsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (recent.isEmpty()) {
                    Text(
                        text = strings.sidebarEmptyHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    recent.forEach { record ->
                        SidebarRecordRow(
                            record = record,
                            isActive = record.cacheKey == activeCacheKey,
                            onClick = { onSelectRecord(record) },
                            onDelete = { onDeleteRecord(record.cacheKey) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarRecordRow(
    record: CachedMedicineRecord,
    isActive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else semantic.cardBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = listOf(record.detail.searchedBrand, record.detail.strength)
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = record.detail.genericName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("sidebar_delete_record"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete cached record",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
