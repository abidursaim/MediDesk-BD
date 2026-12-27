package com.example.ui.viewmodel

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.local.CatalogStats
import com.example.data.local.DatabaseVerificationReport
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import com.example.data.local.SyncMetadata
import com.example.data.model.AiChatMessage
import com.example.data.model.AiClinicalGuidePayload
import com.example.data.model.AiGuidedMedicineItem
import com.example.data.model.AiGuidedResponse
import com.example.data.model.AiProvider
import com.example.data.model.AlternativeBrand
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CachedVariantQueryResult
import com.example.data.model.CompanySummary
import com.example.data.model.LookupError
import com.example.data.model.ModelPreset
import com.example.data.model.OpenRouterPresets
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.SearchMode
import com.example.data.model.ThemeMode
import com.example.data.model.VariantSuggestion
import com.example.data.remote.ApiResult
import com.example.data.remote.ApkDownloadResult
import com.example.data.remote.ApkUpdateManager
import com.example.data.remote.AppUpdateCheckResult
import com.example.data.remote.CatalogSyncProgress
import com.example.data.remote.LiveFetchResult
import com.example.data.remote.LiveMedicineCatalogClient
import com.example.data.repository.MediDeskRepository
import com.example.data.repository.RepoResult
import com.example.data.worker.CatalogSyncWorker
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.MediDeskStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface VariantSearchUiState {
    data object Idle : VariantSearchUiState
    data class Loading(val query: String) : VariantSearchUiState
    data class Success(val result: CachedVariantQueryResult) : VariantSearchUiState
    data class Error(val error: LookupError, val query: String) : VariantSearchUiState
}

sealed interface AiSearchUiState {
    data object Idle : AiSearchUiState
    data class Loading(val query: String) : AiSearchUiState
    data class Success(
        val query: String,
        val response: AiGuidedResponse,
        val modelUsed: String,
        val webGrounded: Boolean,
    ) : AiSearchUiState
    data class Error(val error: LookupError, val query: String) : AiSearchUiState
}

sealed interface DetailUiState {
    data object None : DetailUiState
    data class Loading(val variant: VariantSuggestion) : DetailUiState
    data class Success(
        val record: CachedMedicineRecord,
        val fromGenericSearch: Boolean = false,
    ) : DetailUiState
    data class Error(val error: LookupError, val variant: VariantSuggestion) : DetailUiState
}

data class MediDeskUiState(
    val searchQuery: String = "",
    val searchMode: SearchMode = SearchMode.BRAND,
    val isSearchModeActive: Boolean = false,
    val searchFocusSignal: Int = 0,
    val variantState: VariantSearchUiState = VariantSearchUiState.Idle,
    val aiSearchState: AiSearchUiState = AiSearchUiState.Idle,
    val detailState: DetailUiState = DetailUiState.None,
    val isChatbotOpen: Boolean = false,
    val chatMessages: List<AiChatMessage> = emptyList(),
    val isChatSending: Boolean = false,
    val chatError: LookupError? = null,
    val catalogStats: CatalogStats = CatalogStats(),
    val recentMedicines: List<CachedMedicineRecord> = emptyList(),
    val bookmarkedMedicines: List<CachedMedicineRecord> = emptyList(),
    val cachedCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val modelPresets: List<ModelPreset> = OpenRouterPresets.presets,
    val modelPresetsByProvider: Map<AiProvider, List<ModelPreset>> = AiProvider.entries.associateWith { OpenRouterPresets.presetsFor(it) },
    val syncMetadata: SyncMetadata = SyncMetadata(),
    val appUpdateInfo: AppUpdateInfo? = null,
    val appUpdateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val isCheckingAppUpdate: Boolean = false,
    val isSyncingDb: Boolean = false,
    val isUpdatingAi: Boolean = false,
    val settingsDialogVisible: Boolean = false,
    val isRefreshingDetail: Boolean = false,
    val isRefreshingDetailOnline: Boolean = false,
    val alternativeFilter: String = "",
    val disclaimerDismissed: Boolean? = null,
    val companyBrowse: CompanyBrowseUiState = CompanyBrowseUiState(),
    val verificationReport: DatabaseVerificationReport? = null,
    val isVerifyingDatabases: Boolean = false,
    val roomCatalogCount: Int = 0,
    val isDownloadingInitialCatalog: Boolean = false,
    val catalogSyncProgress: CatalogSyncProgress? = null,
    val isLoadingClinicalGuide: Boolean = false,
    val clinicalGuide: AiClinicalGuidePayload? = null,
)

data class CompanyBrowseUiState(
    val isLoadingCompanies: Boolean = false,
    val companies: List<CompanySummary> = emptyList(),
    val visibleCompanyLimit: Int = 40,
    val selectedCompany: CompanySummary? = null,
    val medicineFilter: String = "",
    val dosageForms: List<String> = emptyList(),
    val selectedDosageForm: String? = null,
    val sortByGeneric: Boolean = false,
    val isLoadingMedicines: Boolean = false,
    val isLoadingMoreMedicines: Boolean = false,
    val totalMedicines: Int = 0,
    val medicines: List<VariantSuggestion> = emptyList(),
)

class MediDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val catalogDb = OfflineCatalogDatabase(application)
    private val settingsStore = SettingsStore(application)
    private val repository = MediDeskRepository(
        dao = database.medicineDao(),
        settingsStore = settingsStore,
        catalogDb = catalogDb,
    )

    private val _searchQuery = MutableStateFlow("")
    private val _searchMode = MutableStateFlow(SearchMode.BRAND)
    private val _isSearchModeActive = MutableStateFlow(false)
    private val _searchFocusSignal = MutableStateFlow(0)
    private val _variantState = MutableStateFlow<VariantSearchUiState>(VariantSearchUiState.Idle)
    private val _aiSearchState = MutableStateFlow<AiSearchUiState>(AiSearchUiState.Idle)
    private val _detailState = MutableStateFlow<DetailUiState>(DetailUiState.None)
    private val _isChatbotOpen = MutableStateFlow(false)
    private val _chatMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    private val _isChatSending = MutableStateFlow(false)
    private val _chatError = MutableStateFlow<LookupError?>(null)
    private val _catalogStats = MutableStateFlow(CatalogStats())
    private val _appUpdateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    private val _appUpdateDownloadState = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    private val _isCheckingAppUpdate = MutableStateFlow(false)
    private val _isSyncingDb = MutableStateFlow(false)
    private val _isUpdatingAi = MutableStateFlow(false)
    private val _settingsDialogVisible = MutableStateFlow(false)
    private val _isRefreshingDetail = MutableStateFlow(false)
    private val _isRefreshingDetailOnline = MutableStateFlow(false)
    private val _alternativeFilter = MutableStateFlow("")
    private val _companyBrowse = MutableStateFlow(CompanyBrowseUiState())
    private val _verificationReport = MutableStateFlow<DatabaseVerificationReport?>(null)
    private val _isVerifyingDatabases = MutableStateFlow(false)
    private val _isDownloadingInitialCatalog = MutableStateFlow(false)
    private val _catalogSyncProgress = MutableStateFlow<CatalogSyncProgress?>(null)
    private val _isLoadingClinicalGuide = MutableStateFlow(false)
    private val _clinicalGuide = MutableStateFlow<AiClinicalGuidePayload?>(null)
    private val _selectedCatalogSources = MutableStateFlow(
        setOf(
            com.example.data.remote.CatalogDataSource.MEDEX_ALLOPATHIC,
            com.example.data.remote.CatalogDataSource.MEDEX_HERBAL,
            com.example.data.remote.CatalogDataSource.AROGGA_BD,
            com.example.data.remote.CatalogDataSource.MEDEASY_OTC_RX,
            com.example.data.remote.CatalogDataSource.REMOTE_JSON,
        ),
    )
    val selectedCatalogSources: StateFlow<Set<com.example.data.remote.CatalogDataSource>> =
        _selectedCatalogSources
    private val _multiSourceSyncProgress = MutableStateFlow<com.example.data.remote.MultiSourceSyncProgress?>(null)
    val multiSourceSyncProgress: StateFlow<com.example.data.remote.MultiSourceSyncProgress?> =
        _multiSourceSyncProgress
    private var multiSourceSyncJob: kotlinx.coroutines.Job? = null

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val disclaimerDismissedState: StateFlow<Boolean?> =
        repository.disclaimerDismissedFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val settingsState: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings(),
    )

    private val modelPresetsMapState: StateFlow<Map<AiProvider, List<ModelPreset>>> =
        repository.modelPresetsMapFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = AiProvider.entries.associateWith { OpenRouterPresets.presetsFor(it) },
        )

    private val syncMetadataState: StateFlow<SyncMetadata> = repository.syncMetadataFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SyncMetadata(),
    )

    private val recentState: StateFlow<List<CachedMedicineRecord>> =
        repository.recentMedicinesFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val bookmarksState: StateFlow<List<CachedMedicineRecord>> =
        repository.bookmarkedMedicinesFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val cachedCountState: StateFlow<Int> = repository.cachedCountFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0,
    )

    private val roomCatalogCountState: StateFlow<Int> = repository.catalogMedicineCountFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0,
    )

    private val searchSliceFlow = combine(
        _searchQuery,
        _searchMode,
        _isSearchModeActive,
        _searchFocusSignal,
        _variantState,
    ) { q, mode, active, focus, variants ->
        SearchSlice(q, mode, active, focus, variants)
    }

    private val aiSliceFlow = combine(
        _aiSearchState,
        _isChatbotOpen,
        _chatMessages,
        _isChatSending,
        _chatError,
    ) { aiSearch, chatOpen, msgs, sending, err ->
        AiSlice(aiSearch, chatOpen, msgs, sending, err)
    }

    private val updateSliceFlow = combine(
        _catalogStats,
        _appUpdateInfo,
        _isCheckingAppUpdate,
        _isSyncingDb,
        _isUpdatingAi,
    ) { stats, updateInfo, checkingApp, syncingDb, updatingAi ->
        UpdateSlice(stats, updateInfo, checkingApp, syncingDb, updatingAi)
    }

    private val cacheSliceFlow = combine(
        recentState,
        bookmarksState,
        cachedCountState,
        _detailState,
        _alternativeFilter,
    ) { recent, bookmarks, count, detail, altFilter ->
        CacheSlice(recent, bookmarks, count, detail, altFilter)
    }

    private val metaSliceFlow = combine(
        settingsState,
        modelPresetsMapState,
        syncMetadataState,
        _settingsDialogVisible,
        _isRefreshingDetail,
    ) { settings, modelsMap, syncMeta, dlg, refreshing ->
        MetaSlice(settings, modelsMap, syncMeta, dlg, refreshing)
    }

    private val uiWithExtraMeta = combine(
        metaSliceFlow,
        disclaimerDismissedState,
        _companyBrowse,
        _appUpdateDownloadState,
        combine(_isRefreshingDetailOnline, _verificationReport, _isVerifyingDatabases) { refreshingOnline, report, verifying ->
            DbVerificationSlice(refreshingOnline, report, verifying)
        },
    ) { meta, dismissed, companyBrowse, downloadState, verificationSlice ->
        ExtraMetaSlice(
            meta = meta,
            disclaimerDismissed = dismissed,
            companyBrowse = companyBrowse,
            updateDownloadState = downloadState,
            refreshingDetailOnline = verificationSlice.refreshingDetailOnline,
            verificationReport = verificationSlice.report,
            isVerifyingDatabases = verificationSlice.isVerifying,
        )
    }

    private val catalogSyncUiFlow = combine(
        roomCatalogCountState,
        _isDownloadingInitialCatalog,
        _catalogSyncProgress,
        _isLoadingClinicalGuide,
        _clinicalGuide,
    ) { roomCount, initialDl, syncProg, guideLoading, guide ->
        CatalogSyncSlice(roomCount, initialDl, syncProg, guideLoading, guide)
    }

    val uiState: StateFlow<MediDeskUiState> = combine(
        searchSliceFlow,
        aiSliceFlow,
        updateSliceFlow,
        cacheSliceFlow,
        combine(uiWithExtraMeta, catalogSyncUiFlow) { extra, syncSlice -> extra to syncSlice },
    ) { search, ai, update, cache, (extra, syncSlice) ->
        val meta = extra.meta
        val activePresets = meta.modelsMap[meta.settings.aiProvider]
            ?: OpenRouterPresets.presetsFor(meta.settings.aiProvider)
        MediDeskUiState(
            searchQuery = search.query,
            searchMode = search.mode,
            isSearchModeActive = search.active,
            searchFocusSignal = search.focusSignal,
            variantState = search.variantState,
            aiSearchState = ai.aiSearchState,
            detailState = cache.detailState,
            isChatbotOpen = ai.isChatbotOpen,
            chatMessages = ai.chatMessages,
            isChatSending = ai.isChatSending,
            chatError = ai.chatError,
            catalogStats = update.stats,
            recentMedicines = cache.recent,
            bookmarkedMedicines = cache.bookmarks,
            cachedCount = cache.count,
            settings = meta.settings,
            modelPresets = activePresets,
            modelPresetsByProvider = meta.modelsMap,
            syncMetadata = meta.syncMeta,
            appUpdateInfo = update.appUpdateInfo,
            appUpdateDownloadState = extra.updateDownloadState,
            isCheckingAppUpdate = update.checkingApp,
            isSyncingDb = update.syncingDb,
            isUpdatingAi = update.updatingAi,
            settingsDialogVisible = meta.settingsVisible,
            isRefreshingDetail = meta.refreshingDetail,
            isRefreshingDetailOnline = extra.refreshingDetailOnline,
            alternativeFilter = cache.altFilter,
            disclaimerDismissed = extra.disclaimerDismissed,
            companyBrowse = extra.companyBrowse,
            verificationReport = extra.verificationReport,
            isVerifyingDatabases = extra.isVerifyingDatabases,
            roomCatalogCount = syncSlice.roomCatalogCount,
            isDownloadingInitialCatalog = syncSlice.isDownloadingInitialCatalog,
            catalogSyncProgress = syncSlice.progress,
            isLoadingClinicalGuide = syncSlice.isLoadingClinicalGuide,
            clinicalGuide = syncSlice.clinicalGuide,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MediDeskUiState(),
    )

    private var debounceJob: Job? = null
    private var searchJob: Job? = null
    private var companySearchJob: Job? = null
    private var companyMedicineJob: Job? = null
    private var detailJob: Job? = null
    private var chatJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastSelectedVariant: VariantSuggestion? = null
    private var lastSelectedCacheKey: String? = null
    private var lastOpenedFromGeneric: Boolean = false
    private val detailBackStack = ArrayList<Pair<CachedMedicineRecord, Boolean>>()

    init {
        viewModelScope.launch {
            _catalogStats.value = catalogDb.getStats()
            runFullDatabaseVerification(silent = true)
            if (!disableBackgroundNetworkSyncForTests) {
                val settings = repository.settingsFlow.first()
                val customRemoteUrl = settings.remoteCatalogUrl.trim()
                if (customRemoteUrl.startsWith("https://", ignoreCase = true) &&
                    !customRemoteUrl.endsWith("/data/medicines.json", ignoreCase = true)
                ) {
                    CatalogSyncWorker.schedulePeriodicSync(getApplication())
                    val roomCount = repository.getCatalogMedicineCount()
                    if (roomCount == 0) {
                        _isDownloadingInitialCatalog.value = true
                        _catalogSyncProgress.value = CatalogSyncProgress(0, 0)
                        repository.syncFullRemoteCatalog(
                            remoteUrl = customRemoteUrl,
                            onProgress = { progress -> _catalogSyncProgress.value = progress },
                        )
                        _isDownloadingInitialCatalog.value = false
                        _catalogSyncProgress.value = null
                        runFullDatabaseVerification(silent = true)
                    }
                }
            }
            runStartupAutoChecks()
        }
    }

    private fun runStartupAutoChecks() {
        if (disableBackgroundNetworkSyncForTests) return
        viewModelScope.launch {
            val settings = repository.settingsFlow.first()
            val meta = repository.getSyncMetadata()
            val now = System.currentTimeMillis()
            val oneDayMs = 24 * 60 * 60 * 1000L

            if (settings.autoCheckAppUpdates && now - meta.lastAppUpdateCheckAt > oneDayMs) {
                val isDebug = ApkUpdateManager.isInstalledDebuggable(getApplication())
                when (val res = repository.checkAppUpdate(settings.githubRepo, isInstalledDebuggable = isDebug)) {
                    is AppUpdateCheckResult.Success -> {
                        if (res.info.hasUpdate) _appUpdateInfo.value = res.info
                    }
                    is AppUpdateCheckResult.Error -> Unit // Silent in background startup
                }
            }

            if (settings.autoUpdateDatabase && now - meta.lastDbUpdateCheckAt > oneDayMs) {
                syncDatabaseInternal(githubRepo = settings.githubRepo, silent = true)
            }

            if (settings.autoUpdateAiModels && now - meta.lastAiModelUpdateAt > oneDayMs &&
                (settings.aiProvider == AiProvider.OPENROUTER || settings.hasApiKey)
            ) {
                repository.syncAiModels(settings.aiProvider, settings.activeApiKey)
            }
        }
    }

    private fun activeStrings(): MediDeskStrings =
        if (settingsState.value.language == AppLanguage.BN) BengaliStrings else EnglishStrings

    fun selectDashboardAction(mode: SearchMode) {
        if (mode == SearchMode.AI_SEARCH && !settingsState.value.hasApiKey) {
            _settingsDialogVisible.value = true
            _toastEvents.tryEmit(activeStrings().toastUnlockAiSearch)
            return
        }
        debounceJob?.cancel()
        searchJob?.cancel()
        companySearchJob?.cancel()
        companyMedicineJob?.cancel()
        _isChatbotOpen.value = false
        detailBackStack.clear()
        _detailState.value = DetailUiState.None
        val previousMode = _searchMode.value
        _searchMode.value = mode
        _isSearchModeActive.value = true
        _variantState.value = VariantSearchUiState.Idle
        _aiSearchState.value = AiSearchUiState.Idle

        if (mode == SearchMode.COMPANY) {
            if (previousMode != SearchMode.COMPANY) {
                _searchQuery.value = ""
            }
            _companyBrowse.value = CompanyBrowseUiState(isLoadingCompanies = true)
            loadCompaniesInternal(_searchQuery.value)
            _searchFocusSignal.update { it + 1 }
            return
        }

        if (previousMode == SearchMode.COMPANY) {
            _searchQuery.value = ""
            _companyBrowse.value = CompanyBrowseUiState()
        }
        _searchFocusSignal.update { it + 1 }

        val existing = _searchQuery.value.trim()
        if (existing.length >= 2 && mode != SearchMode.AI_SEARCH) {
            submitSearch(existing, forceRefresh = false)
        }
    }

    fun openChatbot() {
        if (!settingsState.value.hasApiKey) {
            _settingsDialogVisible.value = true
            _toastEvents.tryEmit(activeStrings().toastUnlockAiChatbot)
            return
        }
        _detailState.value = DetailUiState.None
        _isChatbotOpen.value = true
    }

    fun closeChatbot() {
        val wasSending = _isChatSending.value
        chatJob?.cancel()
        chatJob = null
        _isChatSending.value = false
        _isChatbotOpen.value = false
        if (wasSending && _chatMessages.value.lastOrNull()?.isUser == true) {
            _chatError.value = LookupError.Network(activeStrings().chatbotCancelledError)
        }
    }

    fun clearChatHistory() {
        chatJob?.cancel()
        chatJob = null
        _isChatSending.value = false
        _chatError.value = null
        _chatMessages.value = emptyList()
    }

    fun retryLastMessage() {
        val lastUser = _chatMessages.value.lastOrNull { it.isUser } ?: return
        sendChatMessage(lastUser.text, appendUserMessage = false)
    }

    fun sendChatMessage(rawPrompt: String, appendUserMessage: Boolean = true) {
        val text = rawPrompt.trim()
        if (text.isEmpty() || _isChatSending.value) return
        val settings = settingsState.value
        if (!settings.hasApiKey) {
            _chatError.value = LookupError.MissingApiKey
            return
        }

        val currentMessages = _chatMessages.value
        val historySnapshot = if (appendUserMessage) {
            val userMsg = AiChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = true,
                text = text,
            )
            _chatMessages.value = currentMessages + userMsg
            currentMessages
        } else {
            val lastUserIdx = currentMessages.indexOfLast { it.isUser }
            if (lastUserIdx >= 0) currentMessages.subList(0, lastUserIdx) else currentMessages
        }
        _chatError.value = null
        _isChatSending.value = true

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            try {
                when (val res = repository.sendChatMessage(historySnapshot, text, settings)) {
                    is ApiResult.Success -> {
                        val botMsg = AiChatMessage(
                            id = UUID.randomUUID().toString(),
                            isUser = false,
                            text = res.data.summary,
                            structured = res.data,
                            modelUsed = res.modelUsed,
                            webGrounded = res.webGrounded,
                        )
                        _chatMessages.update { it + botMsg }
                    }
                    is ApiResult.Failure -> {
                        _chatError.value = res.error
                    }
                }
            } finally {
                _isChatSending.value = false
            }
        }
    }

    fun openGuidedMedicineDetail(item: AiGuidedMedicineItem) {
        if (item.brandName.isBlank() && item.genericName.isBlank()) return
        val variant = VariantSuggestion(
            brandName = item.brandName.ifBlank { item.genericName },
            genericName = item.genericName,
            strength = item.strength,
            dosageForm = item.dosageForm,
            manufacturer = item.company,
            approxMrpBdt = item.approxMrpBdt,
        )
        _isChatbotOpen.value = false
        selectVariant(variant, forceRefresh = false, fromGeneric = false)
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        debounceJob?.cancel()
        searchJob?.cancel()

        val trimmed = newQuery.trim()
        val isDedicatedPage = _isSearchModeActive.value

        if (isDedicatedPage && _searchMode.value == SearchMode.COMPANY) {
            debounceJob = viewModelScope.launch {
                delay(120L)
                loadCompaniesInternal(trimmed)
            }
            return
        }

        if (trimmed.isEmpty()) {
            _variantState.value = VariantSearchUiState.Idle
            _aiSearchState.value = AiSearchUiState.Idle
            return
        }

        if (isDedicatedPage && _searchMode.value == SearchMode.AI_SEARCH) {
            // Wait for explicit submit in AI search so we don't fire API calls mid-word
            return
        }
        if (trimmed.length < 2) return

        debounceJob = viewModelScope.launch {
            delay(160L)
            val mergedHits = if (!isDedicatedPage) {
                // Main screen General Search: search across brands, generics, and therapeutic classes
                val roomBrandHits = repository.searchRoomCatalog(trimmed, byGeneric = false, limit = 60)
                val roomGenHits = repository.searchRoomCatalog(trimmed, byGeneric = true, limit = 40)
                val catalogHits = catalogDb.searchVariants(trimmed, limit = 100)
                (roomBrandHits + roomGenHits + catalogHits)
                    .distinctBy { "${it.brandName.lowercase()}|${it.strength.lowercase()}|${it.dosageForm.lowercase()}" }
                    .take(100)
            } else {
                val byGeneric = _searchMode.value == SearchMode.GENERIC
                val roomCatalogHits = repository.searchRoomCatalog(trimmed, byGeneric = byGeneric, limit = 80)
                val catalogHits = when (_searchMode.value) {
                    SearchMode.BRAND -> catalogDb.searchByBrand(trimmed, limit = 80)
                    SearchMode.GENERIC -> catalogDb.searchByGeneric(trimmed, limit = 100)
                    SearchMode.COMPANY, SearchMode.AI_SEARCH -> emptyList()
                }
                (roomCatalogHits + catalogHits)
                    .distinctBy { "${it.brandName.lowercase()}|${it.strength.lowercase()}|${it.dosageForm.lowercase()}" }
                    .take(100)
            }
            if (mergedHits.isNotEmpty()) {
                _variantState.value = VariantSearchUiState.Success(
                    CachedVariantQueryResult(
                        query = trimmed,
                        variants = mergedHits,
                        note = null,
                        updatedAt = System.currentTimeMillis(),
                        sourceModel = OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL,
                        webGrounded = false,
                        loadedFromCache = true,
                    ),
                )
                return@launch
            }

            val roomHits = repository.getLocalMatchingVariants(trimmed)
            if (roomHits.isNotEmpty()) {
                _variantState.value = VariantSearchUiState.Success(
                    CachedVariantQueryResult(
                        query = trimmed,
                        variants = roomHits,
                        note = null,
                        updatedAt = System.currentTimeMillis(),
                        sourceModel = "Local Cache",
                        webGrounded = false,
                        loadedFromCache = true,
                    ),
                )
            } else {
                _variantState.value = VariantSearchUiState.Idle
            }
        }
    }

    fun submitSearch(queryOverride: String? = null, forceRefresh: Boolean = false) {
        debounceJob?.cancel()
        searchJob?.cancel()
        val query = (queryOverride ?: _searchQuery.value).trim()
        if (queryOverride != null) {
            _searchQuery.value = query
        }

        val isDedicatedPage = _isSearchModeActive.value

        if (isDedicatedPage && _searchMode.value == SearchMode.COMPANY) {
            detailBackStack.clear()
            _detailState.value = DetailUiState.None
            _companyBrowse.update {
                it.copy(
                    selectedCompany = null,
                    companies = emptyList(),
                    isLoadingCompanies = true,
                    visibleCompanyLimit = 40,
                )
            }
            loadCompaniesInternal(query)
            return
        }

        if (query.isEmpty()) return

        detailBackStack.clear()
        _detailState.value = DetailUiState.None
        _alternativeFilter.value = ""

        if (isDedicatedPage && _searchMode.value == SearchMode.AI_SEARCH) {
            runAiSearch(query)
            return
        }

        searchJob = viewModelScope.launch {
            if (!forceRefresh) {
                val mergedHits = if (!isDedicatedPage) {
                    val roomBrandHits = repository.searchRoomCatalog(query, byGeneric = false, limit = 60)
                    val roomGenHits = repository.searchRoomCatalog(query, byGeneric = true, limit = 40)
                    val catalogHits = catalogDb.searchVariants(query, limit = 100)
                    (roomBrandHits + roomGenHits + catalogHits)
                        .distinctBy { "${it.brandName.lowercase()}|${it.strength.lowercase()}|${it.dosageForm.lowercase()}" }
                        .take(100)
                } else {
                    val byGeneric = _searchMode.value == SearchMode.GENERIC
                    val roomCatalogHits = repository.searchRoomCatalog(query, byGeneric = byGeneric, limit = 80)
                    val catalogHits = when (_searchMode.value) {
                        SearchMode.BRAND -> catalogDb.searchByBrand(query, limit = 80)
                        SearchMode.GENERIC -> catalogDb.searchByGeneric(query, limit = 100)
                        SearchMode.COMPANY, SearchMode.AI_SEARCH -> emptyList()
                    }
                    (roomCatalogHits + catalogHits)
                        .distinctBy { "${it.brandName.lowercase()}|${it.strength.lowercase()}|${it.dosageForm.lowercase()}" }
                        .take(100)
                }
                if (mergedHits.isNotEmpty()) {
                    _variantState.value = VariantSearchUiState.Success(
                        CachedVariantQueryResult(
                            query = query,
                            variants = mergedHits,
                            note = null,
                            updatedAt = System.currentTimeMillis(),
                            sourceModel = OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL,
                            webGrounded = false,
                            loadedFromCache = true,
                        ),
                    )
                    return@launch
                }

                val roomHits = repository.getLocalMatchingVariants(query)
                if (roomHits.isNotEmpty()) {
                    _variantState.value = VariantSearchUiState.Success(
                        CachedVariantQueryResult(
                            query = query,
                            variants = roomHits,
                            note = null,
                            updatedAt = System.currentTimeMillis(),
                            sourceModel = "Local Cache",
                            webGrounded = false,
                            loadedFromCache = true,
                        ),
                    )
                    return@launch
                }
            }

            // Live internet auto-learn: MedEx BD / Arogga v3 API first, then OpenRouter :online web search fallback
            _variantState.value = VariantSearchUiState.Loading(query)
            when (val online = repository.searchLiveOnlineBrands(query)) {
                is LiveFetchResult.Success -> {
                    if (online.data.isNotEmpty()) {
                        _variantState.value = VariantSearchUiState.Success(
                            CachedVariantQueryResult(
                                query = query,
                                variants = online.data,
                                note = "Live Market Price • Updated Just Now",
                                updatedAt = System.currentTimeMillis(),
                                sourceModel = "Live Web",
                                webGrounded = true,
                                loadedFromCache = false,
                            ),
                        )
                        _toastEvents.tryEmit(activeStrings().toastLiveSearchFallback(online.data.size))
                        return@launch
                    }
                }
                is LiveFetchResult.Failure -> Unit
            }

            val settings = settingsState.value
            if (settings.apiKeyFor(AiProvider.OPENROUTER).isNotBlank()) {
                when (val webRes = repository.searchLiveMarketViaOpenRouterFallback(query, settings)) {
                    is ApiResult.Success -> {
                        if (webRes.data.isNotEmpty()) {
                            _variantState.value = VariantSearchUiState.Success(
                                CachedVariantQueryResult(
                                    query = query,
                                    variants = webRes.data,
                                    note = "Live Market Price • Updated Just Now",
                                    updatedAt = System.currentTimeMillis(),
                                    sourceModel = "Live Web",
                                    webGrounded = true,
                                    loadedFromCache = false,
                                ),
                            )
                            _toastEvents.tryEmit(activeStrings().toastLiveSearchFallback(webRes.data.size))
                            return@launch
                        }
                    }
                    is ApiResult.Failure -> Unit
                }
            }

            if (settings.hasApiKey) {
                _variantState.value = VariantSearchUiState.Loading(query)
                when (val res = repository.searchVariants(query, settings, forceRefresh)) {
                    is RepoResult.Success -> _variantState.value = VariantSearchUiState.Success(res.data)
                    is RepoResult.Error -> _variantState.value = VariantSearchUiState.Error(res.error, query)
                }
            } else {
                _variantState.value = VariantSearchUiState.Success(
                    CachedVariantQueryResult(
                        query = query,
                        variants = emptyList(),
                        note = null,
                        updatedAt = System.currentTimeMillis(),
                        sourceModel = OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL,
                        webGrounded = false,
                        loadedFromCache = true,
                    ),
                )
            }
        }
    }

    fun searchLiveMarketPrice(queryOverride: String? = null) {
        val target = (queryOverride ?: _searchQuery.value).trim()
        if (target.isEmpty()) return
        submitSearch(target, forceRefresh = true)
    }

    fun showAlternativeBrandsForGeneric(genericName: String, preferredStrength: String = "") {
        val clean = genericName.trim()
        if (clean.isEmpty()) return
        detailBackStack.clear()
        _detailState.value = DetailUiState.None
        _searchMode.value = SearchMode.GENERIC
        _searchQuery.value = clean
        _isSearchModeActive.value = true
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val roomAlts = repository.findAlternativeBrandsInRoom(clean, preferredStrength)
            val catalogAlts = catalogDb.searchByGeneric(clean, limit = 120)
            val merged = (roomAlts + catalogAlts)
                .distinctBy { "${it.brandName.lowercase()}|${it.strength.lowercase()}|${it.dosageForm.lowercase()}" }
            _variantState.value = VariantSearchUiState.Success(
                CachedVariantQueryResult(
                    query = clean,
                    variants = merged,
                    note = null,
                    updatedAt = System.currentTimeMillis(),
                    sourceModel = if (roomAlts.isNotEmpty()) "Auto-Sync DB" else OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL,
                    webGrounded = false,
                    loadedFromCache = true,
                ),
            )
        }
    }

    fun requestClinicalDosageGuide(forceRefresh: Boolean = false) {
        val current = (_detailState.value as? DetailUiState.Success) ?: return
        val detail = current.record.detail
        val generic = detail.genericName.ifBlank { detail.searchedBrand }
        if (generic.isBlank()) return
        val settings = settingsState.value
        if (!settings.hasApiKey) {
            _settingsDialogVisible.value = true
            _toastEvents.tryEmit(activeStrings().toastUnlockAiSearch)
            return
        }
        _isLoadingClinicalGuide.value = true
        viewModelScope.launch {
            when (val res = repository.getOrFetchClinicalDosageGuide(
                genericName = generic,
                strength = detail.strength,
                dosageForm = detail.dosageForm,
                settings = settings,
                forceRefresh = forceRefresh,
            )) {
                is ApiResult.Success -> {
                    _clinicalGuide.value = res.data
                }
                is ApiResult.Failure -> {
                    _toastEvents.tryEmit("${res.error.title}: ${res.error.message}")
                }
            }
            _isLoadingClinicalGuide.value = false
        }
    }

    private fun runAiSearch(query: String) {
        val settings = settingsState.value
        if (!settings.hasApiKey) {
            _aiSearchState.value = AiSearchUiState.Error(LookupError.MissingApiKey, query)
            return
        }
        _aiSearchState.value = AiSearchUiState.Loading(query)
        searchJob = viewModelScope.launch {
            when (val res = repository.searchWithAi(query, settings)) {
                is ApiResult.Success -> {
                    _aiSearchState.value = AiSearchUiState.Success(
                        query = query,
                        response = res.data,
                        modelUsed = res.modelUsed,
                        webGrounded = res.webGrounded,
                    )
                }
                is ApiResult.Failure -> {
                    _aiSearchState.value = AiSearchUiState.Error(res.error, query)
                }
            }
        }
    }

    fun clearSearch() {
        debounceJob?.cancel()
        searchJob?.cancel()
        _searchQuery.value = ""
        _variantState.value = VariantSearchUiState.Idle
        _aiSearchState.value = AiSearchUiState.Idle
        if (_searchMode.value == SearchMode.COMPANY && _companyBrowse.value.selectedCompany == null) {
            loadCompaniesInternal("")
        }
    }

    fun returnToDashboardHome() {
        debounceJob?.cancel()
        searchJob?.cancel()
        companySearchJob?.cancel()
        companyMedicineJob?.cancel()
        _searchQuery.value = ""
        _variantState.value = VariantSearchUiState.Idle
        _aiSearchState.value = AiSearchUiState.Idle
        _companyBrowse.value = CompanyBrowseUiState()
        if (_searchMode.value == SearchMode.COMPANY) {
            _searchMode.value = SearchMode.BRAND
        }
        _isSearchModeActive.value = false
    }

    private fun loadCompaniesInternal(query: String) {
        companySearchJob?.cancel()
        companySearchJob = viewModelScope.launch {
            _companyBrowse.update { it.copy(isLoadingCompanies = true) }
            val results = catalogDb.searchCompanies(rawQuery = query, limit = 550)
            _companyBrowse.update {
                it.copy(
                    isLoadingCompanies = false,
                    companies = results,
                    visibleCompanyLimit = 40,
                )
            }
        }
    }

    fun showMoreCompanies() {
        _companyBrowse.update { state ->
            state.copy(visibleCompanyLimit = (state.visibleCompanyLimit + 40).coerceAtMost(state.companies.size))
        }
    }

    fun showAllCompanies() {
        _companyBrowse.update { state ->
            state.copy(visibleCompanyLimit = state.companies.size)
        }
    }

    fun selectCompany(company: CompanySummary) {
        companyMedicineJob?.cancel()
        debounceJob?.cancel()
        _companyBrowse.update { state ->
            state.copy(
                selectedCompany = company,
                medicineFilter = "",
                dosageForms = emptyList(),
                selectedDosageForm = null,
                sortByGeneric = false,
                isLoadingMedicines = true,
                isLoadingMoreMedicines = false,
                totalMedicines = company.brandCount,
                medicines = emptyList(),
            )
        }
        companyMedicineJob = viewModelScope.launch {
            val forms = catalogDb.getCompanyDosageForms(company.companyId)
            val (total, items) = catalogDb.browseCompanyMedicines(
                companyId = company.companyId,
                rawFilter = "",
                dosageForm = null,
                sortByGeneric = false,
                limit = COMPANY_MEDICINES_PAGE_SIZE,
                offset = 0,
            )
            _companyBrowse.update { state ->
                if (state.selectedCompany?.companyId != company.companyId) {
                    state
                } else {
                    state.copy(
                        dosageForms = forms,
                        isLoadingMedicines = false,
                        totalMedicines = total,
                        medicines = items,
                    )
                }
            }
        }
    }

    fun clearSelectedCompany() {
        companyMedicineJob?.cancel()
        debounceJob?.cancel()
        _companyBrowse.update {
            it.copy(
                selectedCompany = null,
                medicineFilter = "",
                dosageForms = emptyList(),
                selectedDosageForm = null,
                sortByGeneric = false,
                isLoadingMedicines = false,
                isLoadingMoreMedicines = false,
                totalMedicines = 0,
                medicines = emptyList(),
            )
        }
        if (_companyBrowse.value.companies.isEmpty()) {
            loadCompaniesInternal(_searchQuery.value)
        }
    }

    fun onCompanyMedicineFilterChanged(filter: String) {
        val company = _companyBrowse.value.selectedCompany ?: return
        _companyBrowse.update { it.copy(medicineFilter = filter) }
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(150L)
            reloadCompanyMedicines(company.companyId)
        }
    }

    fun selectCompanyDosageForm(form: String?) {
        val company = _companyBrowse.value.selectedCompany ?: return
        val nextForm = if (_companyBrowse.value.selectedDosageForm == form) null else form
        _companyBrowse.update { it.copy(selectedDosageForm = nextForm) }
        reloadCompanyMedicines(company.companyId)
    }

    fun toggleCompanySortByGeneric() {
        val company = _companyBrowse.value.selectedCompany ?: return
        _companyBrowse.update { it.copy(sortByGeneric = !it.sortByGeneric) }
        reloadCompanyMedicines(company.companyId)
    }

    private fun reloadCompanyMedicines(companyId: Int) {
        companyMedicineJob?.cancel()
        val snapshot = _companyBrowse.value
        _companyBrowse.update { it.copy(isLoadingMedicines = true, isLoadingMoreMedicines = false) }
        companyMedicineJob = viewModelScope.launch {
            val (total, items) = catalogDb.browseCompanyMedicines(
                companyId = companyId,
                rawFilter = snapshot.medicineFilter,
                dosageForm = snapshot.selectedDosageForm,
                sortByGeneric = snapshot.sortByGeneric,
                limit = COMPANY_MEDICINES_PAGE_SIZE,
                offset = 0,
            )
            _companyBrowse.update { state ->
                if (state.selectedCompany?.companyId != companyId) {
                    state
                } else {
                    state.copy(
                        isLoadingMedicines = false,
                        totalMedicines = total,
                        medicines = items,
                    )
                }
            }
        }
    }

    fun loadMoreCompanyMedicines() {
        val snapshot = _companyBrowse.value
        val company = snapshot.selectedCompany ?: return
        if (snapshot.isLoadingMedicines || snapshot.isLoadingMoreMedicines) return
        if (snapshot.medicines.size >= snapshot.totalMedicines) return

        _companyBrowse.update { it.copy(isLoadingMoreMedicines = true) }
        companyMedicineJob?.cancel()
        companyMedicineJob = viewModelScope.launch {
            val (total, moreItems) = catalogDb.browseCompanyMedicines(
                companyId = company.companyId,
                rawFilter = snapshot.medicineFilter,
                dosageForm = snapshot.selectedDosageForm,
                sortByGeneric = snapshot.sortByGeneric,
                limit = COMPANY_MEDICINES_PAGE_SIZE,
                offset = snapshot.medicines.size,
            )
            _companyBrowse.update { state ->
                if (state.selectedCompany?.companyId != company.companyId) {
                    state
                } else {
                    state.copy(
                        isLoadingMoreMedicines = false,
                        totalMedicines = total,
                        medicines = state.medicines + moreItems,
                    )
                }
            }
        }
    }

    fun openAlternativeBrand(alternative: AlternativeBrand) {
        val currentSuccess = _detailState.value as? DetailUiState.Success
        val currentDetail = currentSuccess?.record?.detail
        if (currentSuccess != null) {
            if (currentDetail?.searchedBrand.equals(alternative.brandName, ignoreCase = true) &&
                (alternative.strengthAndForm.isBlank() ||
                    alternative.strengthAndForm.contains(currentDetail?.strength.orEmpty(), ignoreCase = true))
            ) {
                return
            }
            if (detailBackStack.size >= 8) {
                detailBackStack.removeAt(0)
            }
            detailBackStack.add(currentSuccess.record to currentSuccess.fromGenericSearch)
        }
        val variant = VariantSuggestion(
            brandName = alternative.brandName,
            genericName = currentDetail?.genericName.orEmpty(),
            strength = currentDetail?.strength.orEmpty(),
            dosageForm = currentDetail?.dosageForm.orEmpty(),
            manufacturer = alternative.company,
            approxMrpBdt = alternative.approxMrpBdt.takeUnless {
                it.equals("Price unavailable", ignoreCase = true)
            },
            packInfo = alternative.packInfo,
            dar = alternative.dar,
        )
        selectVariantInternal(
            variant = variant,
            forceRefresh = false,
            fromGeneric = false,
            preserveBackStack = true,
        )
    }

    fun selectVariant(
        variant: VariantSuggestion,
        forceRefresh: Boolean = false,
        fromGeneric: Boolean = (_searchMode.value == SearchMode.GENERIC),
    ) {
        selectVariantInternal(
            variant = variant,
            forceRefresh = forceRefresh,
            fromGeneric = fromGeneric,
            preserveBackStack = false,
        )
    }

    private fun selectVariantInternal(
        variant: VariantSuggestion,
        forceRefresh: Boolean,
        fromGeneric: Boolean,
        preserveBackStack: Boolean,
    ) {
        detailJob?.cancel()
        if (!preserveBackStack && !forceRefresh) {
            detailBackStack.clear()
        }
        lastSelectedVariant = variant
        lastSelectedCacheKey = variant.cacheKey
        lastOpenedFromGeneric = fromGeneric
        _alternativeFilter.value = ""

        if (!forceRefresh) {
            _detailState.value = DetailUiState.Loading(variant)
        } else {
            _isRefreshingDetail.value = true
        }

        detailJob = viewModelScope.launch {
            _clinicalGuide.value = null
            if (!forceRefresh) {
                val roomRecord = repository.getLocalRecordByVariant(variant)
                val roomCatalogRecord = repository.getRoomCatalogDetail(variant)
                val catalogRecord = catalogDb.loadMedicineDetail(variant)

                // Prefer newest live/auto-synced entry while preserving bookmarks & notes.
                val candidates = listOfNotNull(roomRecord, roomCatalogRecord, catalogRecord)
                val best = candidates.maxByOrNull { rec ->
                    val sourceBoost = when {
                        rec.priceSource.equals("Manual Verified", true) -> 2
                        rec.priceSource.equals("Live Web", true) || rec.detail.lastOnlineUpdatedAt != null -> 1
                        else -> 0
                    }
                    sourceBoost * 1_000_000_000_000L + rec.lastUpdated
                }
                val resolvedRecord = best?.copy(
                    cacheKey = roomRecord?.cacheKey ?: best.cacheKey,
                    isBookmarked = roomRecord?.isBookmarked ?: best.isBookmarked,
                    customNote = roomRecord?.customNote ?: best.customNote,
                    loadedFromCache = true,
                )

                if (resolvedRecord != null) {
                    lastSelectedCacheKey = resolvedRecord.cacheKey
                    _detailState.value = DetailUiState.Success(
                        record = resolvedRecord,
                        fromGenericSearch = fromGeneric,
                    )
                    if (settingsState.value.saveHistory && roomRecord == null) {
                        repository.recordCatalogVisitIfMissing(resolvedRecord)
                    }
                    return@launch
                }
            }

            if (!settingsState.value.hasApiKey) {
                _isRefreshingDetail.value = false
                _detailState.value = DetailUiState.Error(LookupError.MissingApiKey, variant)
                return@launch
            }

            val res = repository.loadMedicineDetail(
                variant = variant,
                settings = settingsState.value,
                forceRefresh = forceRefresh,
            )
            _isRefreshingDetail.value = false
            when (res) {
                is RepoResult.Success -> {
                    _detailState.value = DetailUiState.Success(
                        record = res.data,
                        fromGenericSearch = fromGeneric,
                    )
                    if (forceRefresh) {
                        _toastEvents.tryEmit(activeStrings().toastUpdatedFromAi)
                    }
                }
                is RepoResult.Error -> {
                    if (forceRefresh && _detailState.value is DetailUiState.Success) {
                        _toastEvents.tryEmit("${res.error.title}: ${res.error.message}")
                    } else {
                        _detailState.value = DetailUiState.Error(res.error, variant)
                    }
                }
            }
        }
    }

    fun openCachedRecord(record: CachedMedicineRecord) {
        detailJob?.cancel()
        detailBackStack.clear()
        _isChatbotOpen.value = false
        val variant = VariantSuggestion(
            brandName = record.detail.searchedBrand,
            genericName = record.detail.genericName,
            strength = record.detail.strength,
            dosageForm = record.detail.dosageForm,
        )
        lastSelectedVariant = variant
        lastSelectedCacheKey = record.cacheKey
        lastOpenedFromGeneric = false
        _alternativeFilter.value = ""
        _detailState.value = DetailUiState.Success(
            record = record.copy(loadedFromCache = true),
            fromGenericSearch = false,
        )
        if (settingsState.value.saveHistory) {
            viewModelScope.launch {
                repository.touchLastAccessed(record.cacheKey)
            }
        }
    }

    fun refreshCurrentDetail() {
        if (!settingsState.value.hasApiKey) return
        val current = _detailState.value
        val variant = when (current) {
            is DetailUiState.Success -> VariantSuggestion(
                brandName = current.record.detail.searchedBrand,
                genericName = current.record.detail.genericName,
                strength = current.record.detail.strength,
                dosageForm = current.record.detail.dosageForm,
            )
            is DetailUiState.Error -> current.variant
            else -> lastSelectedVariant
        } ?: return

        val key = (current as? DetailUiState.Success)?.record?.cacheKey ?: lastSelectedCacheKey
        detailJob?.cancel()
        _isRefreshingDetail.value = true

        detailJob = viewModelScope.launch {
            val res = repository.loadMedicineDetail(
                variant = variant,
                settings = settingsState.value,
                forceRefresh = true,
                explicitCacheKey = key,
            )
            _isRefreshingDetail.value = false
            when (res) {
                is RepoResult.Success -> {
                    _detailState.value = DetailUiState.Success(
                        record = res.data,
                        fromGenericSearch = lastOpenedFromGeneric,
                    )
                    _toastEvents.tryEmit(activeStrings().toastRefreshedFromAi)
                }
                is RepoResult.Error -> {
                    if (current is DetailUiState.Success) {
                        _toastEvents.tryEmit("${res.error.title}: ${res.error.message}")
                    } else {
                        _detailState.value = DetailUiState.Error(res.error, variant)
                    }
                }
            }
        }
    }

    /**
     * Refreshes the currently opened medicine directly from MedEx BD live online pages.
     * Requires NO AI API key and persists updated prices + full monograph into the writable catalog DB & Room cache.
     */
    fun refreshCurrentDetailOnline() {
        if (_isRefreshingDetailOnline.value) return
        val current = _detailState.value
        val existingRecord = (current as? DetailUiState.Success)?.record
        val variant = when (current) {
            is DetailUiState.Success -> VariantSuggestion(
                brandName = current.record.detail.searchedBrand,
                genericName = current.record.detail.genericName,
                strength = current.record.detail.strength,
                dosageForm = current.record.detail.dosageForm,
                manufacturer = current.record.detail.manufacturer.orEmpty(),
                dar = current.record.detail.dar,
            )
            is DetailUiState.Error -> current.variant
            else -> lastSelectedVariant
        } ?: return

        val requestedCacheKey = existingRecord?.cacheKey
        detailJob?.cancel()
        _isRefreshingDetailOnline.value = true
        detailJob = viewModelScope.launch {
            try {
                when (val res = repository.refreshLiveMedicineOnline(variant, existingRecord, settingsState.value)) {
                    is LiveFetchResult.Success -> {
                        _catalogStats.value = catalogDb.getStats()
                        val stillViewingSame = when (val active = _detailState.value) {
                            is DetailUiState.Success -> {
                                if (requestedCacheKey != null) {
                                    active.record.cacheKey == requestedCacheKey
                                } else {
                                    LiveMedicineCatalogClient.isSameMedicineMatch(
                                        requested = variant,
                                        candidateBrand = active.record.detail.searchedBrand,
                                        candidateStrength = active.record.detail.strength,
                                        candidateForm = active.record.detail.dosageForm,
                                    )
                                }
                            }
                            is DetailUiState.Error -> LiveMedicineCatalogClient.isSameMedicineMatch(
                                requested = variant,
                                candidateBrand = active.variant.brandName,
                                candidateStrength = active.variant.strength,
                                candidateForm = active.variant.dosageForm,
                            )
                            else -> false
                        }
                        if (stillViewingSame) {
                            val resultMatchesRequested = LiveMedicineCatalogClient.isSameMedicineMatch(
                                requested = variant,
                                candidateBrand = res.data.detail.searchedBrand,
                                candidateStrength = res.data.detail.strength,
                                candidateForm = res.data.detail.dosageForm,
                            )
                            if (resultMatchesRequested) {
                                lastSelectedCacheKey = res.data.cacheKey
                                _detailState.value = DetailUiState.Success(
                                    record = res.data,
                                    fromGenericSearch = lastOpenedFromGeneric,
                                )
                            }
                        }
                        val msg = if (res.data.isOfflineFallback) {
                            activeStrings().dbVerify.offlineCachedPrice
                        } else {
                            activeStrings().toastUpdatedFromOnline
                        }
                        _toastEvents.tryEmit(msg)
                    }
                    is LiveFetchResult.Failure -> {
                        _toastEvents.tryEmit(activeStrings().toastOnlineRefreshFailed(res.reason))
                    }
                }
            } finally {
                _isRefreshingDetailOnline.value = false
            }
        }
    }

    fun updateCurrentMedicinePrice(
        unitPriceBdt: Double,
        stripPriceBdt: Double?,
        packInfo: String?,
    ) {
        if (unitPriceBdt <= 0.0) {
            _toastEvents.tryEmit("Please enter a valid unit price greater than 0.")
            return
        }
        val current = _detailState.value as? DetailUiState.Success ?: return
        val requestedRecord = current.record
        val requestedCacheKey = requestedRecord.cacheKey
        viewModelScope.launch {
            try {
                val updated = repository.saveManualPriceUpdate(
                    record = requestedRecord,
                    unitPriceBdt = unitPriceBdt,
                    stripPriceBdt = stripPriceBdt,
                    packInfo = packInfo,
                )
                _catalogStats.value = catalogDb.getStats()
                val active = _detailState.value
                if (active is DetailUiState.Success && active.record.cacheKey == requestedCacheKey) {
                    lastSelectedCacheKey = updated.cacheKey
                    _detailState.value = active.copy(record = updated)
                }
                _toastEvents.tryEmit(
                    String.format(Locale.US, "Price updated to ৳%.2f / pc.", unitPriceBdt),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toastEvents.tryEmit("Unable to save price: ${e.message ?: "Storage error"}")
            }
        }
    }

    fun navigateBackFromDetail() {
        detailJob?.cancel()
        _isRefreshingDetail.value = false
        _alternativeFilter.value = ""
        if (detailBackStack.isNotEmpty()) {
            val (previousRecord, previousFromGeneric) = detailBackStack.removeAt(detailBackStack.lastIndex)
            lastSelectedVariant = VariantSuggestion(
                brandName = previousRecord.detail.searchedBrand,
                genericName = previousRecord.detail.genericName,
                strength = previousRecord.detail.strength,
                dosageForm = previousRecord.detail.dosageForm,
            )
            lastSelectedCacheKey = previousRecord.cacheKey
            lastOpenedFromGeneric = previousFromGeneric
            _detailState.value = DetailUiState.Success(
                record = previousRecord,
                fromGenericSearch = previousFromGeneric,
            )
            return
        }
        _detailState.value = DetailUiState.None
    }

    fun toggleBookmark(record: CachedMedicineRecord) {
        val previousValue = record.isBookmarked
        val newValue = !previousValue
        _detailState.update { state ->
            if (state is DetailUiState.Success && state.record.cacheKey == record.cacheKey) {
                state.copy(record = state.record.copy(isBookmarked = newValue))
            } else {
                state
            }
        }
        viewModelScope.launch {
            try {
                repository.setOrSaveBookmark(record, newValue)
                _toastEvents.tryEmit(
                    if (newValue) activeStrings().toastBookmarkSaved else activeStrings().toastBookmarkRemoved,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _detailState.update { state ->
                    if (state is DetailUiState.Success && state.record.cacheKey == record.cacheKey) {
                        state.copy(record = state.record.copy(isBookmarked = previousValue))
                    } else {
                        state
                    }
                }
                _toastEvents.tryEmit(activeStrings().toastBookmarkFailed)
            }
        }
    }

    fun removeCachedMedicine(cacheKey: String) {
        viewModelScope.launch {
            repository.deleteCachedMedicine(cacheKey)
            val current = _detailState.value
            if (current is DetailUiState.Success && current.record.cacheKey == cacheKey) {
                _detailState.value = DetailUiState.None
            }
            _toastEvents.tryEmit(activeStrings().toastRemovedFromSaved)
        }
    }

    fun verifyOfflineDatabase() {
        if (_isVerifyingDatabases.value) return
        viewModelScope.launch {
            runFullDatabaseVerification(silent = false)
        }
    }

    private suspend fun runFullDatabaseVerification(
        silent: Boolean,
        remoteManifestVerified: Boolean? = null,
        remoteManifestSha256: String? = null,
    ): DatabaseVerificationReport {
        _isVerifyingDatabases.value = true
        return try {
            val catalogReport = catalogDb.verifyDatabaseIntegrity()
            val roomInfo = inspectRoomDatabase()
            val prev = _verificationReport.value
            val fullReport = catalogReport.copy(
                roomIntegrityOk = roomInfo.integrityOk,
                roomSavedMedicinesCount = roomInfo.savedMedicines,
                roomBookmarkedCount = roomInfo.bookmarkedMedicines,
                roomVariantQueriesCount = roomInfo.variantQueries,
                roomDbSizeBytes = roomInfo.fileSizeBytes,
                remoteManifestVerified = remoteManifestVerified ?: prev?.remoteManifestVerified ?: false,
                remoteManifestSha256 = remoteManifestSha256 ?: prev?.remoteManifestSha256,
            )
            _verificationReport.value = fullReport
            _catalogStats.value = CatalogStats(
                brandCount = fullReport.brandCount,
                genericCount = fullReport.genericCount,
                companyCount = fullReport.companyCount,
                liveUpdatedCount = fullReport.liveUpdatedBrandsCount,
            )
            if (!silent) {
                val msg = if (fullReport.allDatabasesHealthy) {
                    activeStrings().dbVerify.toastAllDbsVerified(
                        fullReport.brandCount,
                        fullReport.genericCount,
                        fullReport.roomSavedMedicinesCount,
                    )
                } else {
                    activeStrings().dbVerify.toastDbVerificationFailed
                }
                _toastEvents.tryEmit(msg)
            }
            fullReport
        } finally {
            _isVerifyingDatabases.value = false
        }
    }

    private suspend fun inspectRoomDatabase(): RoomHealthSnapshot = withContext(Dispatchers.IO) {
        val dbFile = getApplication<Application>().getDatabasePath("medidesk_bd.db")
        runCatching {
            val sqlDb = database.openHelper.readableDatabase
            val quickOk = sqlDb.query("PRAGMA quick_check").use { cur ->
                cur.moveToFirst() && cur.getString(0).equals("ok", ignoreCase = true)
            }
            val saved = sqlDb.query("SELECT COUNT(*) FROM cached_medicines").use { cur ->
                if (cur.moveToFirst()) cur.getInt(0) else 0
            }
            val bookmarked = sqlDb.query("SELECT COUNT(*) FROM cached_medicines WHERE isBookmarked = 1").use { cur ->
                if (cur.moveToFirst()) cur.getInt(0) else 0
            }
            val queries = sqlDb.query("SELECT COUNT(*) FROM cached_variant_queries").use { cur ->
                if (cur.moveToFirst()) cur.getInt(0) else 0
            }
            RoomHealthSnapshot(
                integrityOk = quickOk,
                savedMedicines = saved,
                bookmarkedMedicines = bookmarked,
                variantQueries = queries,
                fileSizeBytes = if (dbFile.exists()) dbFile.length() else 0L,
            )
        }.getOrDefault(
            RoomHealthSnapshot(
                integrityOk = false,
                fileSizeBytes = if (dbFile.exists()) dbFile.length() else 0L,
            ),
        )
    }

    fun checkAppUpdatesNow(repoOverride: String? = null) {
        if (_isCheckingAppUpdate.value) return
        val repo = (repoOverride ?: settingsState.value.githubRepo).trim()
        val isDebug = ApkUpdateManager.isInstalledDebuggable(getApplication())
        viewModelScope.launch {
            _isCheckingAppUpdate.value = true
            when (val res = repository.checkAppUpdate(repo, isInstalledDebuggable = isDebug)) {
                is AppUpdateCheckResult.Success -> {
                    _appUpdateInfo.value = res.info
                    if (res.info.hasUpdate) {
                        _toastEvents.tryEmit(activeStrings().toastAppUpdateAvailable(res.info.latestTag))
                    } else {
                        _toastEvents.tryEmit(activeStrings().toastAppUpToDate(BuildConfig.VERSION_NAME))
                    }
                }
                is AppUpdateCheckResult.Error -> {
                    _toastEvents.tryEmit(activeStrings().toastUpdateCheckFailed(res.message))
                }
            }
            _isCheckingAppUpdate.value = false
        }
    }

    fun startInAppUpdateDownload(assetOverride: ReleaseApkAsset? = null) {
        val info = _appUpdateInfo.value ?: return
        val targetAsset = assetOverride ?: info.apkAssets.firstOrNull {
            it.name == info.selectedAssetName
        } ?: info.apkAssets.firstOrNull()
        val downloadUrl = targetAsset?.downloadUrl ?: info.downloadUrl
        val assetName = targetAsset?.name
            ?: info.selectedAssetName
            ?: "MediDesk-${info.latestTag}.apk"
        val safeFileName = ApkUpdateManager.sanitizeFileName(assetName)
        val sizeHint = targetAsset?.sizeBytes ?: info.selectedAssetSizeBytes

        if (downloadUrl.isBlank()) {
            _appUpdateDownloadState.value = AppUpdateDownloadState.Error(
                message = "No APK download link found in this release.",
                releaseUrl = info.htmlUrl,
            )
            return
        }

        updateDownloadJob?.cancel()
        val appContext = getApplication<Application>()
        val cacheDir = ApkUpdateManager.getUpdatesCacheDir(appContext)
        val destFile = File(cacheDir, safeFileName)

        _appUpdateDownloadState.value = AppUpdateDownloadState.Downloading(
            assetName = assetName,
            progress = if (sizeHint > 0L) 0f else null,
            bytesDownloaded = 0L,
            totalBytes = sizeHint,
        )

        updateDownloadJob = viewModelScope.launch {
            val shaMap = if (!info.sha256SumsUrl.isNullOrBlank()) {
                repository.fetchUpdateSha256Sums(info.sha256SumsUrl)
            } else {
                emptyMap()
            }

            when (val result = repository.downloadUpdateApk(
                url = downloadUrl,
                destFile = destFile,
                expectedSizeHint = sizeHint,
                onProgress = { bytesRead, total ->
                    val frac = if (total > 0L) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    _appUpdateDownloadState.value = AppUpdateDownloadState.Downloading(
                        assetName = assetName,
                        progress = frac,
                        bytesDownloaded = bytesRead,
                        totalBytes = total,
                    )
                },
            )) {
                is ApkDownloadResult.Error -> {
                    _appUpdateDownloadState.value = AppUpdateDownloadState.Error(
                        message = result.message,
                        releaseUrl = info.htmlUrl,
                    )
                }
                is ApkDownloadResult.Success -> {
                    _appUpdateDownloadState.value = AppUpdateDownloadState.Verifying(assetName)
                    ApkUpdateManager.cleanupOldApks(appContext, keepFile = result.file)

                    val expectedHash = shaMap[assetName]
                        ?: shaMap.entries.firstOrNull { it.key.equals(assetName, ignoreCase = true) }?.value
                    val actualHash = ApkUpdateManager.computeFileSha256(result.file)
                    val installedSummary = ApkUpdateManager.getInstalledPackageSummary(appContext)
                    val incomingSummary = ApkUpdateManager.inspectDownloadedApk(appContext, result.file)
                    val alternateAsset = info.apkAssets.firstOrNull { !it.name.equals(assetName, ignoreCase = true) }

                    val verifiedState = ApkUpdateManager.verifyCompatibility(
                        installed = installedSummary,
                        incoming = incomingSummary,
                        apkFilePath = result.file.absolutePath,
                        assetName = assetName,
                        expectedSha256 = expectedHash,
                        actualSha256 = actualHash,
                        alternateAsset = alternateAsset,
                        releaseUrl = info.htmlUrl,
                    )

                    if (verifiedState is AppUpdateDownloadState.ReadyToInstall &&
                        !ApkUpdateManager.canRequestPackageInstalls(appContext)
                    ) {
                        _appUpdateDownloadState.value = AppUpdateDownloadState.PermissionRequired(
                            apkFilePath = verifiedState.apkFilePath,
                            assetName = verifiedState.assetName,
                            versionName = verifiedState.versionName,
                            versionCode = verifiedState.versionCode,
                            sha256Verified = verifiedState.sha256Verified,
                        )
                    } else {
                        _appUpdateDownloadState.value = verifiedState
                    }
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _appUpdateDownloadState.value = AppUpdateDownloadState.Idle
    }

    fun resetUpdateDownloadState() {
        _appUpdateDownloadState.value = AppUpdateDownloadState.Idle
    }

    fun refreshInstallPermissionState() {
        val current = _appUpdateDownloadState.value
        if (current is AppUpdateDownloadState.PermissionRequired &&
            ApkUpdateManager.canRequestPackageInstalls(getApplication())
        ) {
            _appUpdateDownloadState.value = AppUpdateDownloadState.ReadyToInstall(
                apkFilePath = current.apkFilePath,
                assetName = current.assetName,
                versionName = current.versionName,
                versionCode = current.versionCode,
                sha256Verified = current.sha256Verified,
            )
        }
    }

    fun dismissAppUpdateBanner() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _appUpdateDownloadState.value = AppUpdateDownloadState.Idle
        _appUpdateInfo.value = null
    }

    fun syncDatabaseNow(repoOverride: String? = null) {
        if (_isSyncingDb.value) return
        val repo = (repoOverride ?: settingsState.value.githubRepo).trim()
        viewModelScope.launch {
            syncDatabaseInternal(githubRepo = repo, silent = false)
        }
    }

    private suspend fun syncDatabaseInternal(githubRepo: String, silent: Boolean) {
        _isSyncingDb.value = true
        var installedRemotePackage = false
        var installedVersion = ""
        var verifiedManifestSha: String? = null
        var manifestVerified = false

        val manifest = repository.checkCatalogManifest(githubRepo)
        if (manifest != null) {
            val currentMeta = repository.getSyncMetadata()
            if (manifest.version != currentMeta.remoteDbVersion) {
                val tempFile = File(getApplication<Application>().cacheDir, "catalog_update_tmp.db")
                val downloaded = repository.downloadCatalogTemp(manifest.dbUrl, tempFile)
                val installed = if (downloaded) {
                    catalogDb.installValidatedDatabase(tempFile, expectedSha256 = manifest.sha256)
                } else false
                tempFile.delete()
                if (installed) {
                    installedRemotePackage = true
                    installedVersion = manifest.version
                    verifiedManifestSha = manifest.sha256
                    manifestVerified = true
                }
            }
        }

        // Optional custom HTTPS remote catalog JSON feed (only runs when explicitly configured in Settings)
        val remoteUrl = settingsState.value.remoteCatalogUrl
            .trim()
            .takeIf { it.startsWith("https://", ignoreCase = true) && !it.endsWith("/data/medicines.json", ignoreCase = true) }
            .orEmpty()
        val remoteRoomSynced = if (!disableBackgroundNetworkSyncForTests && remoteUrl.isNotEmpty()) {
            _catalogSyncProgress.value = CatalogSyncProgress(0, 0)
            val syncOutcome = repository.syncFullRemoteCatalog(
                remoteUrl = remoteUrl,
                onProgress = { progress -> _catalogSyncProgress.value = progress },
            )
            _catalogSyncProgress.value = null
            syncOutcome.getOrNull()?.syncedCount ?: 0
        } else {
            0
        }

        // Pull real live prices & full clinical monographs from MedEx BD for saved/recent + priority generics.
        val priorityGenerics = buildList {
            ( _detailState.value as? DetailUiState.Success )?.record?.detail?.genericName
                ?.takeIf { it.isNotBlank() }?.let(::add)
            recentState.value.take(6).map { it.detail.genericName }.filter { it.isNotBlank() }.forEach(::add)
            bookmarksState.value.take(6).map { it.detail.genericName }.filter { it.isNotBlank() }.forEach(::add)
        }
        val liveSummary = if (!disableBackgroundNetworkSyncForTests) {
            repository.syncLiveCatalogOnline(priorityGenerics = priorityGenerics)
        } else {
            com.example.data.repository.LiveCatalogSyncSummary()
        }

        val verified = runFullDatabaseVerification(
            silent = true,
            remoteManifestVerified = if (manifestVerified) true else null,
            remoteManifestSha256 = verifiedManifestSha,
        )
        val stats = CatalogStats(
            brandCount = verified.brandCount,
            genericCount = verified.genericCount,
            companyCount = verified.companyCount,
            liveUpdatedCount = verified.liveUpdatedBrandsCount,
            sourceUrlCount = verified.sourceUrlLinkedCount,
            herbalBrandCount = verified.herbalBrandsCount,
        )
        _catalogStats.value = stats

        val dateLabel = SimpleDateFormat("dd MMM", Locale.US).format(Date())
        val versionLabel = when {
            installedRemotePackage && liveSummary.updatedBrands > 0 ->
                "$installedVersion + Live $dateLabel"
            installedRemotePackage -> installedVersion
            remoteRoomSynced > 0 && liveSummary.updatedBrands > 0 ->
                "Synced $dateLabel (${remoteRoomSynced + liveSummary.updatedBrands} items)"
            remoteRoomSynced > 0 ->
                "Auto-Sync $dateLabel ($remoteRoomSynced items)"
            liveSummary.updatedBrands > 0 ->
                "Live $dateLabel (${stats.liveUpdatedCount} updated)"
            else -> "v${BuildConfig.VERSION_NAME} (${stats.brandCount} brands)"
        }
        repository.markDbChecked(versionLabel)

        // Only refresh the currently open medicine detail if it strictly matches the exact same medicine,
        // is genuinely newer, and was not manually verified by the pharmacist.
        val openDetail = _detailState.value as? DetailUiState.Success
        if (openDetail != null &&
            liveSummary.updatedBrands > 0 &&
            !openDetail.record.priceSource.equals("Manual Verified", ignoreCase = true)
        ) {
            val openVariant = VariantSuggestion(
                brandName = openDetail.record.detail.searchedBrand,
                genericName = openDetail.record.detail.genericName,
                strength = openDetail.record.detail.strength,
                dosageForm = openDetail.record.detail.dosageForm,
            )
            val fresh = catalogDb.loadMedicineDetail(openVariant)
            val activeNow = _detailState.value as? DetailUiState.Success
            if (fresh != null &&
                activeNow != null &&
                activeNow.record.cacheKey == openDetail.record.cacheKey &&
                fresh.lastUpdated > activeNow.record.lastUpdated &&
                LiveMedicineCatalogClient.isSameMedicineMatch(
                    requested = openVariant,
                    candidateBrand = fresh.detail.searchedBrand,
                    candidateStrength = fresh.detail.strength,
                    candidateForm = fresh.detail.dosageForm,
                )
            ) {
                _detailState.value = activeNow.copy(
                    record = fresh.copy(
                        cacheKey = activeNow.record.cacheKey,
                        isBookmarked = activeNow.record.isBookmarked,
                        customNote = activeNow.record.customNote,
                    ),
                )
            }
        }

        if (!silent) {
            val msg = when {
                remoteRoomSynced > 0 && liveSummary.updatedBrands > 0 ->
                    "Synced $remoteRoomSynced catalog & ${liveSummary.updatedBrands} live prices."
                liveSummary.updatedBrands > 0 ->
                    activeStrings().toastLiveDbSynced(liveSummary.updatedBrands, liveSummary.updatedGenerics)
                remoteRoomSynced > 0 ->
                    "Synced $remoteRoomSynced medicines into offline database."
                installedRemotePackage ->
                    activeStrings().toastDatabaseUpdated(installedVersion, stats.brandCount)
                else ->
                    activeStrings().toastCatalogUpToDate(stats.brandCount)
            }
            _toastEvents.tryEmit(msg)
        }
        _isSyncingDb.value = false
    }

    fun toggleCatalogSource(source: com.example.data.remote.CatalogDataSource) {
        val current = _selectedCatalogSources.value
        val next = if (source in current && current.size > 1) {
            current - source
        } else {
            current + source
        }
        _selectedCatalogSources.value = next
    }

    fun startFullMultiSourceSync(repoOverride: String? = null) {
        if (_isSyncingDb.value) return
        val sources = _selectedCatalogSources.value
        if (sources.isEmpty()) return
        val remoteUrl = settingsState.value.remoteCatalogUrl
            .trim()
            .takeIf { it.startsWith("https://", ignoreCase = true) && !it.endsWith("/data/medicines.json", ignoreCase = true) }
            .orEmpty()
        _isSyncingDb.value = true
        multiSourceSyncJob = viewModelScope.launch {
            try {
                val finalProgress = repository.runMultiSourceCatalogSync(
                    sources = sources,
                    remoteUrl = remoteUrl,
                    onProgress = { progress -> _multiSourceSyncProgress.value = progress },
                )
                _multiSourceSyncProgress.value = finalProgress
                val verified = runFullDatabaseVerification(silent = true)
                _catalogStats.value = CatalogStats(
                    brandCount = verified.brandCount,
                    genericCount = verified.genericCount,
                    companyCount = verified.companyCount,
                    liveUpdatedCount = verified.liveUpdatedBrandsCount,
                    sourceUrlCount = verified.sourceUrlLinkedCount,
                    herbalBrandCount = verified.herbalBrandsCount,
                )
                _toastEvents.tryEmit(finalProgress.statusMessage)
            } finally {
                _isSyncingDb.value = false
                multiSourceSyncJob = null
            }
        }
    }

    fun pauseOrResumeMultiSourceSync() {
        val current = _multiSourceSyncProgress.value ?: return
        if (current.isPaused) {
            repository.resumeMultiSourceSync()
            _multiSourceSyncProgress.value = current.copy(isPaused = false)
        } else {
            repository.pauseMultiSourceSync()
            _multiSourceSyncProgress.value = current.copy(isPaused = true)
        }
    }

    fun cancelMultiSourceSync() {
        repository.cancelMultiSourceSync()
        multiSourceSyncJob?.cancel()
        multiSourceSyncJob = null
        _isSyncingDb.value = false
        _multiSourceSyncProgress.value = _multiSourceSyncProgress.value?.copy(
            isCancelled = true,
            isPaused = false,
            statusMessage = "Database update cancelled.",
        )
    }

    fun updateAiModelsNow(
        providerOverride: AiProvider? = null,
        apiKeyOverride: String? = null,
    ) {
        if (_isUpdatingAi.value) return
        val provider = providerOverride ?: settingsState.value.aiProvider
        val key = (apiKeyOverride ?: settingsState.value.apiKeyFor(provider)).trim()
        viewModelScope.launch {
            _isUpdatingAi.value = true
            repository.syncAiModels(provider = provider, apiKey = key)
                .onSuccess { list ->
                    _toastEvents.tryEmit(activeStrings().toastAiModelsUpdated(list.size))
                }
                .onFailure { err ->
                    _toastEvents.tryEmit(activeStrings().toastAiUpdateFailed(err.message ?: "Network error"))
                }
            _isUpdatingAi.value = false
        }
    }

    fun updateAlternativeFilter(query: String) {
        _alternativeFilter.value = query
    }

    fun openSettings() {
        _settingsDialogVisible.value = true
        if (_verificationReport.value == null && !_isVerifyingDatabases.value) {
            viewModelScope.launch { runFullDatabaseVerification(silent = true) }
        }
    }

    fun closeSettings() {
        _settingsDialogVisible.value = false
    }

    fun saveSettings(updated: AppSettings) {
        val hadApiKey = settingsState.value.hasApiKey
        viewModelScope.launch {
            repository.saveSettings(updated)
            if (!updated.hasApiKey) {
                if (_searchMode.value == SearchMode.AI_SEARCH) {
                    _searchMode.value = SearchMode.BRAND
                    _aiSearchState.value = AiSearchUiState.Idle
                }
                if (_isChatbotOpen.value) {
                    closeChatbot()
                }
            } else if (!disableBackgroundNetworkSyncForTests && updated.autoUpdateAiModels && !hadApiKey && updated.hasApiKey) {
                updateAiModelsNow()
            }
            _settingsDialogVisible.value = false
            val targetStrings = if (updated.language == AppLanguage.BN) BengaliStrings else EnglishStrings
            _toastEvents.tryEmit(targetStrings.toastSettingsSaved)
        }
    }

    fun toggleQuickDarkMode(currentlyDark: Boolean) {
        val next = if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK
        viewModelScope.launch {
            repository.updateThemeMode(next)
        }
    }

    fun toggleQuickLanguage(current: AppLanguage) {
        val next = if (current == AppLanguage.EN) AppLanguage.BN else AppLanguage.EN
        viewModelScope.launch {
            repository.updateLanguage(next)
        }
    }

    fun clearAllCache() {
        viewModelScope.launch {
            repository.clearAllCache()
            _variantState.value = VariantSearchUiState.Idle
            _detailState.value = DetailUiState.None
            runFullDatabaseVerification(silent = true)
            _toastEvents.tryEmit(activeStrings().toastCacheCleared(_catalogStats.value.brandCount))
        }
    }

    suspend fun generateExportJson(): String = repository.exportBackupJson()

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            repository.importBackupJson(json)
                .onSuccess { count ->
                    runFullDatabaseVerification(silent = true)
                    _toastEvents.tryEmit(activeStrings().toastImportSuccess(count))
                }
                .onFailure { err -> _toastEvents.tryEmit(activeStrings().toastImportFailed(err.message ?: "Invalid JSON")) }
        }
    }

    fun dismissDisclaimer() {
        viewModelScope.launch {
            repository.dismissDisclaimer()
        }
    }

    fun notifyMessage(message: String) {
        _toastEvents.tryEmit(message)
    }

    companion object {
        private const val COMPANY_MEDICINES_PAGE_SIZE = 40

        @VisibleForTesting
        @Volatile
        internal var disableBackgroundNetworkSyncForTests: Boolean = false
    }
}

private data class SearchSlice(
    val query: String,
    val mode: SearchMode,
    val active: Boolean,
    val focusSignal: Int,
    val variantState: VariantSearchUiState,
)

private data class AiSlice(
    val aiSearchState: AiSearchUiState,
    val isChatbotOpen: Boolean,
    val chatMessages: List<AiChatMessage>,
    val isChatSending: Boolean,
    val chatError: LookupError?,
)

private data class UpdateSlice(
    val stats: CatalogStats,
    val appUpdateInfo: AppUpdateInfo?,
    val checkingApp: Boolean,
    val syncingDb: Boolean,
    val updatingAi: Boolean,
)

private data class CacheSlice(
    val recent: List<CachedMedicineRecord>,
    val bookmarks: List<CachedMedicineRecord>,
    val count: Int,
    val detailState: DetailUiState,
    val altFilter: String,
)

private data class MetaSlice(
    val settings: AppSettings,
    val modelsMap: Map<AiProvider, List<ModelPreset>>,
    val syncMeta: SyncMetadata,
    val settingsVisible: Boolean,
    val refreshingDetail: Boolean,
)

private data class DbVerificationSlice(
    val refreshingDetailOnline: Boolean,
    val report: DatabaseVerificationReport?,
    val isVerifying: Boolean,
)

private data class RoomHealthSnapshot(
    val integrityOk: Boolean = false,
    val savedMedicines: Int = 0,
    val bookmarkedMedicines: Int = 0,
    val variantQueries: Int = 0,
    val fileSizeBytes: Long = 0L,
)

private data class ExtraMetaSlice(
    val meta: MetaSlice,
    val disclaimerDismissed: Boolean?,
    val companyBrowse: CompanyBrowseUiState,
    val updateDownloadState: AppUpdateDownloadState,
    val refreshingDetailOnline: Boolean,
    val verificationReport: DatabaseVerificationReport?,
    val isVerifyingDatabases: Boolean,
)

private data class CatalogSyncSlice(
    val roomCatalogCount: Int,
    val isDownloadingInitialCatalog: Boolean,
    val progress: CatalogSyncProgress?,
    val isLoadingClinicalGuide: Boolean,
    val clinicalGuide: AiClinicalGuidePayload?,
)
