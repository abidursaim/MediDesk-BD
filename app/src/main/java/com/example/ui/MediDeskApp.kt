package com.example.ui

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
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppLanguage
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.SearchMode
import com.example.data.model.ThemeMode
import com.example.data.remote.ApkUpdateManager
import com.example.ui.components.AboutDeveloperDialog
import com.example.ui.components.AiChatbotScreen
import com.example.ui.components.AppUpdateConflictDialog
import com.example.ui.components.DisclaimerFooter
import com.example.ui.components.MediDeskTopBar
import com.example.ui.components.MedicineDetailView
import com.example.ui.components.OfflineCatalogBuilderCard
import com.example.ui.components.SearchHeaderAndResults
import com.example.ui.components.SettingsDialog
import com.example.ui.components.WelcomeScreen
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.theme.MediDeskTheme
import com.example.ui.viewmodel.AiSearchUiState
import com.example.ui.viewmodel.DetailUiState
import com.example.ui.viewmodel.MediDeskViewModel
import com.example.ui.viewmodel.VariantSearchUiState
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
    CHATBOT,
    DETAIL,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediDeskApp(
    viewModel: MediDeskViewModel = run {
        val app = LocalContext.current.applicationContext as android.app.Application
        viewModel(
            factory = remember(app) {
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                        MediDeskViewModel(app) as T
                }
            },
        )
    },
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
        else -> ActiveDestination.DASHBOARD
    }
    val hasSelectedCompany = destination == ActiveDestination.DASHBOARD &&
        uiState.searchMode == SearchMode.COMPANY &&
        uiState.companyBrowse.selectedCompany != null
    val hasActiveSubSearch = destination == ActiveDestination.DASHBOARD && (
        uiState.searchMode == SearchMode.COMPANY ||
            uiState.searchQuery.isNotBlank() ||
            uiState.variantState !is VariantSearchUiState.Idle ||
            uiState.aiSearchState !is AiSearchUiState.Idle
        )

    BackHandler(enabled = uiState.welcomeCompleted == true && (destination != ActiveDestination.DASHBOARD || hasActiveSubSearch)) {
        when {
            destination == ActiveDestination.DETAIL -> viewModel.navigateBackFromDetail()
            destination == ActiveDestination.CHATBOT -> viewModel.closeChatbot()
            hasSelectedCompany -> viewModel.clearSelectedCompany()
            hasActiveSubSearch -> viewModel.returnToDashboardHome()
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

        when (uiState.welcomeCompleted) {
            null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(semantic.heroStart, semantic.heroEnd),
                            ),
                        ),
                )
            }

            false -> {
                WelcomeScreen(
                    language = uiState.settings.language,
                    roomCatalogCount = uiState.roomCatalogCount,
                    catalogBuildProgress = uiState.catalogBuildProgress,
                    crawlAllLetters = uiState.crawlAllLetters,
                    selectedCrawlLetters = uiState.selectedCrawlLetters,
                    hasPausedCatalogBuild = uiState.hasPausedCatalogBuild,
                    onToggleLanguage = { viewModel.toggleQuickLanguage(uiState.settings.language) },
                    onSetCrawlAllLetters = { viewModel.setCrawlAllLetters(it) },
                    onToggleCrawlLetter = { viewModel.toggleCrawlLetter(it) },
                    onSelectAllCrawlLetters = { viewModel.selectAllCrawlLetters() },
                    onClearCrawlLetters = { viewModel.clearCrawlLetters() },
                    onStartBuildCatalog = { viewModel.startOrUpdateOfflineCatalog(resume = false) },
                    onPauseBuildCatalog = { viewModel.pauseOfflineCatalogBuild() },
                    onResumeBuildCatalog = { viewModel.startOrUpdateOfflineCatalog(resume = true) },
                    onCancelBuildCatalog = { viewModel.cancelOfflineCatalogBuild() },
                    onContinueToApp = { viewModel.completeWelcomeAndEnterApp() },
                )
            }

            true -> Box(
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
                    MediDeskTopBar(
                        showBackButton = destination != ActiveDestination.DASHBOARD || hasActiveSubSearch,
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
                    val searchScrollState = rememberScrollState()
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
                                            isFetchingOnlineAlternatives = uiState.isFetchingOnlineAlternatives,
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
                                            onFetchAllOnlineAlternatives = { viewModel.fetchAllOnlineAlternatives() },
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
                                                .widthIn(max = 820.dp),
                                        )
                                    }

                                    ActiveDestination.DASHBOARD -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .widthIn(max = 820.dp)
                                                .verticalScroll(searchScrollState)
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            SearchHeaderAndResults(
                                                query = uiState.searchQuery,
                                                searchMode = uiState.searchMode,
                                                searchFocusSignal = uiState.searchFocusSignal,
                                                variantState = uiState.variantState,
                                                aiSearchState = uiState.aiSearchState,
                                                companyBrowseState = uiState.companyBrowse,
                                                catalogStats = uiState.catalogStats,
                                                recentMedicines = uiState.recentMedicines,
                                                bookmarkedMedicines = uiState.bookmarkedMedicines,
                                                settings = uiState.settings,
                                                appUpdateInfo = uiState.appUpdateInfo,
                                                appUpdateDownloadState = uiState.appUpdateDownloadState,
                                                isSyncingDb = uiState.isSyncingDb,
                                                roomCatalogCount = uiState.roomCatalogCount,
                                                catalogBuildProgress = uiState.catalogBuildProgress,
                                                showQuickAccessStrip = !isWideScreen,
                                                onSelectDashboardAction = { viewModel.selectDashboardAction(it) },
                                                onOpenChatbot = { viewModel.openChatbot() },
                                                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                                onSearchLiveMarketPrice = { q -> viewModel.searchLiveMarketPrice(q) },
                                                onOpenCatalogBuilder = { viewModel.openCatalogBuilderDialog() },
                                                onPauseBuildCatalog = { viewModel.pauseOfflineCatalogBuild() },
                                                onResumeBuildCatalog = { viewModel.startOrUpdateOfflineCatalog(resume = true) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onSelectVariant = { viewModel.selectVariant(it) },
                                                onSelectCompany = { viewModel.selectCompany(it) },
                                                onClearSelectedCompany = { viewModel.clearSelectedCompany() },
                                                onCompanyMedicineFilterChange = { viewModel.onCompanyMedicineFilterChanged(it) },
                                                onSelectCompanyDosageForm = { viewModel.selectCompanyDosageForm(it) },
                                                onToggleCompanySortByGeneric = { viewModel.toggleCompanySortByGeneric() },
                                                onShowMoreCompanies = { viewModel.showMoreCompanies() },
                                                onShowAllCompanies = { viewModel.showAllCompanies() },
                                                onLoadMoreCompanyMedicines = { viewModel.loadMoreCompanyMedicines() },
                                                onOpenGuidedMedicine = { viewModel.openGuidedMedicineDetail(it) },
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
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.settingsDialogVisible) {
                SettingsDialog(
                    initialSettings = uiState.settings,
                    modelPresets = uiState.modelPresets,
                    modelPresetsByProvider = uiState.modelPresetsByProvider,
                    catalogStats = uiState.catalogStats,
                    syncMetadata = uiState.syncMetadata,
                    verificationReport = uiState.verificationReport,
                    isVerifyingDatabases = uiState.isVerifyingDatabases,
                    roomCatalogCount = uiState.roomCatalogCount,
                    catalogBuildProgress = uiState.catalogBuildProgress,
                    crawlAllLetters = uiState.crawlAllLetters,
                    selectedCrawlLetters = uiState.selectedCrawlLetters,
                    hasPausedCatalogBuild = uiState.hasPausedCatalogBuild,
                    cachedCount = uiState.cachedCount,
                    isCheckingAppUpdate = uiState.isCheckingAppUpdate,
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
                    onSetCrawlAllLetters = { viewModel.setCrawlAllLetters(it) },
                    onToggleCrawlLetter = { viewModel.toggleCrawlLetter(it) },
                    onSelectAllCrawlLetters = { viewModel.selectAllCrawlLetters() },
                    onClearCrawlLetters = { viewModel.clearCrawlLetters() },
                    onStartBuildCatalog = { viewModel.startOrUpdateOfflineCatalog(resume = false) },
                    onPauseBuildCatalog = { viewModel.pauseOfflineCatalogBuild() },
                    onResumeBuildCatalog = { viewModel.startOrUpdateOfflineCatalog(resume = true) },
                    onCancelBuildCatalog = { viewModel.cancelOfflineCatalogBuild() },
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
                )
            }

            if (uiState.catalogBuilderDialogVisible) {
                Dialog(
                    onDismissRequest = { viewModel.closeCatalogBuilderDialog() },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .padding(horizontal = 16.dp, vertical = 24.dp)
                            .testTag("catalog_builder_dialog"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (uiState.settings.language == AppLanguage.BN) {
                                        "অফলাইন ডেটাবেস বিল্ডার"
                                    } else {
                                        "Offline Catalog Builder"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                IconButton(
                                    onClick = { viewModel.closeCatalogBuilderDialog() },
                                    modifier = Modifier.testTag("catalog_builder_close_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close catalog builder",
                                    )
                                }
                            }
                            OfflineCatalogBuilderCard(
                                language = uiState.settings.language,
                                roomCatalogCount = uiState.roomCatalogCount,
                                progress = uiState.catalogBuildProgress,
                                crawlAllLetters = uiState.crawlAllLetters,
                                selectedLetters = uiState.selectedCrawlLetters,
                                hasPausedBuild = uiState.hasPausedCatalogBuild,
                                onSetCrawlAllLetters = { viewModel.setCrawlAllLetters(it) },
                                onToggleLetter = { viewModel.toggleCrawlLetter(it) },
                                onSelectAllLetters = { viewModel.selectAllCrawlLetters() },
                                onClearLetters = { viewModel.clearCrawlLetters() },
                                onStartBuild = { viewModel.startOrUpdateOfflineCatalog(resume = false) },
                                onPauseBuild = { viewModel.pauseOfflineCatalogBuild() },
                                onResumeBuild = { viewModel.startOrUpdateOfflineCatalog(resume = true) },
                                onCancelBuild = { viewModel.cancelOfflineCatalogBuild() },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = { viewModel.closeCatalogBuilderDialog() },
                                ) {
                                    Text(if (uiState.settings.language == AppLanguage.BN) "বন্ধ করুন" else "Done")
                                }
                            }
                        }
                    }
                }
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
