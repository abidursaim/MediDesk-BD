package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.CatalogStats
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.CachedVariantQueryResult
import com.example.data.model.LookupError
import com.example.data.model.ThemeMode
import com.example.data.model.VariantSuggestion
import com.example.data.repository.MediDeskRepository
import com.example.data.repository.RepoResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface VariantSearchUiState {
    data object Idle : VariantSearchUiState
    data class Loading(val query: String) : VariantSearchUiState
    data class Success(val result: CachedVariantQueryResult) : VariantSearchUiState
    data class Error(val error: LookupError, val query: String) : VariantSearchUiState
}

sealed interface DetailUiState {
    data object None : DetailUiState
    data class Loading(val variant: VariantSuggestion) : DetailUiState
    data class Success(val record: CachedMedicineRecord) : DetailUiState
    data class Error(val error: LookupError, val variant: VariantSuggestion) : DetailUiState
}

data class MediDeskUiState(
    val searchQuery: String = "",
    val variantState: VariantSearchUiState = VariantSearchUiState.Idle,
    val detailState: DetailUiState = DetailUiState.None,
    val catalogStats: CatalogStats = CatalogStats(),
    val directoryItems: List<VariantSuggestion> = emptyList(),
    val isLoadingDirectory: Boolean = false,
    val hasMoreDirectoryItems: Boolean = false,
    val recentMedicines: List<CachedMedicineRecord> = emptyList(),
    val bookmarkedMedicines: List<CachedMedicineRecord> = emptyList(),
    val cachedCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val settingsDialogVisible: Boolean = false,
    val isRefreshingDetail: Boolean = false,
    val alternativeFilter: String = "",
    val selectedCategory: String = "All",
    val sortByGeneric: Boolean = false,
)

class MediDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val catalogDb = OfflineCatalogDatabase(application)
    private val settingsStore = SettingsStore(application)
    private val repository = MediDeskRepository(
        dao = database.medicineDao(),
        settingsStore = settingsStore,
    )

    private val _searchQuery = MutableStateFlow("")
    private val _variantState = MutableStateFlow<VariantSearchUiState>(VariantSearchUiState.Idle)
    private val _detailState = MutableStateFlow<DetailUiState>(DetailUiState.None)
    private val _catalogStats = MutableStateFlow(CatalogStats())
    private val _directoryItems = MutableStateFlow<List<VariantSuggestion>>(emptyList())
    private val _isLoadingDirectory = MutableStateFlow(true)
    private val _hasMoreDirectoryItems = MutableStateFlow(false)
    private val _settingsDialogVisible = MutableStateFlow(false)
    private val _isRefreshingDetail = MutableStateFlow(false)
    private val _alternativeFilter = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow("All")
    private val _sortByGeneric = MutableStateFlow(false)

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val settingsState: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings(),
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

    val uiState: StateFlow<MediDeskUiState> = combine(
        combine(_searchQuery, _variantState, _detailState) { q, v, d -> Triple(q, v, d) },
        combine(_catalogStats, _directoryItems, _isLoadingDirectory, _hasMoreDirectoryItems) { st, dir, load, more ->
            CatalogSlice(st, dir, load, more)
        },
        combine(recentState, bookmarksState, cachedCountState) { r, b, c -> Triple(r, b, c) },
        combine(_settingsDialogVisible, _isRefreshingDetail, _alternativeFilter, _selectedCategory, _sortByGeneric) { dlg, ref, flt, cat, sort ->
            UiPrefsSlice(dlg, ref, flt, cat, sort)
        },
        settingsState,
    ) { (q, v, d), catalog, (recent, bookmarks, count), prefs, settings ->
        MediDeskUiState(
            searchQuery = q,
            variantState = v,
            detailState = d,
            catalogStats = catalog.stats,
            directoryItems = catalog.items,
            isLoadingDirectory = catalog.loading,
            hasMoreDirectoryItems = catalog.hasMore,
            recentMedicines = recent,
            bookmarkedMedicines = bookmarks,
            cachedCount = count,
            settings = settings,
            settingsDialogVisible = prefs.settingsVisible,
            isRefreshingDetail = prefs.refreshing,
            alternativeFilter = prefs.altFilter,
            selectedCategory = prefs.category,
            sortByGeneric = prefs.sortByGeneric,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MediDeskUiState(),
    )

    private var debounceJob: Job? = null
    private var directoryJob: Job? = null
    private var directoryOffset = 0
    private var lastSelectedVariant: VariantSuggestion? = null
    private var lastSelectedCacheKey: String? = null

    init {
        viewModelScope.launch {
            _isLoadingDirectory.value = true
            val stats = catalogDb.getStats()
            _catalogStats.value = stats
            loadDirectoryPage(reset = true)
        }
    }

    private fun loadDirectoryPage(reset: Boolean) {
        directoryJob?.cancel()
        directoryJob = viewModelScope.launch {
            if (reset) {
                directoryOffset = 0
                _isLoadingDirectory.value = true
            }
            val page = catalogDb.browseCatalog(
                category = _selectedCategory.value,
                sortByGeneric = _sortByGeneric.value,
                limit = DIRECTORY_PAGE_SIZE,
                offset = directoryOffset,
            )
            directoryOffset += page.size
            _directoryItems.value = if (reset) page else _directoryItems.value + page
            _hasMoreDirectoryItems.value = page.size >= DIRECTORY_PAGE_SIZE
            _isLoadingDirectory.value = false
        }
    }

    fun loadMoreDirectory() {
        if (_isLoadingDirectory.value || !_hasMoreDirectoryItems.value) return
        loadDirectoryPage(reset = false)
    }

    fun selectCategory(category: String) {
        if (_selectedCategory.value == category) return
        _selectedCategory.value = category
        loadDirectoryPage(reset = true)
    }

    fun toggleSortByGeneric() {
        _sortByGeneric.update { !it }
        loadDirectoryPage(reset = true)
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        debounceJob?.cancel()

        val trimmed = newQuery.trim()
        if (trimmed.isEmpty()) {
            _variantState.value = VariantSearchUiState.Idle
            return
        }
        if (trimmed.length < 2) return

        debounceJob = viewModelScope.launch {
            delay(180L)
            // Instant <10ms search across all 51,145+ offline Bangladeshi medicines!
            val catalogHits = catalogDb.searchVariants(trimmed, limit = 80)
            if (catalogHits.isNotEmpty()) {
                _variantState.value = VariantSearchUiState.Success(
                    CachedVariantQueryResult(
                        query = trimmed,
                        variants = catalogHits,
                        note = null,
                        updatedAt = System.currentTimeMillis(),
                        sourceModel = OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL,
                        webGrounded = false,
                        loadedFromCache = true,
                    ),
                )
                return@launch
            }

            // Fallback to Room saved matches or live OpenRouter AI
            val localMatches = repository.getLocalMatchingVariants(trimmed)
            if (localMatches.isNotEmpty()) {
                _variantState.value = VariantSearchUiState.Success(
                    CachedVariantQueryResult(
                        query = trimmed,
                        variants = localMatches,
                        note = null,
                        updatedAt = System.currentTimeMillis(),
                        sourceModel = "Local Cache",
                        webGrounded = false,
                        loadedFromCache = true,
                    ),
                )
                return@launch
            }

            if (settingsState.value.hasApiKey) {
                delay(320L)
                when (val res = repository.searchVariants(trimmed, settingsState.value, forceRefresh = false)) {
                    is RepoResult.Success -> _variantState.value = VariantSearchUiState.Success(res.data)
                    is RepoResult.Error -> _variantState.value = VariantSearchUiState.Error(res.error, trimmed)
                }
            }
        }
    }

    fun submitSearch(queryOverride: String? = null, forceRefresh: Boolean = false) {
        debounceJob?.cancel()
        val query = (queryOverride ?: _searchQuery.value).trim()
        if (queryOverride != null) {
            _searchQuery.value = query
        }
        if (query.isEmpty()) return

        _detailState.value = DetailUiState.None
        _alternativeFilter.value = ""

        viewModelScope.launch {
            if (!forceRefresh) {
                val catalogHits = catalogDb.searchVariants(query, limit = 80)
                if (catalogHits.isNotEmpty()) {
                    _variantState.value = VariantSearchUiState.Success(
                        CachedVariantQueryResult(
                            query = query,
                            variants = catalogHits,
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

            _variantState.value = VariantSearchUiState.Loading(query)
            when (val res = repository.searchVariants(query, settingsState.value, forceRefresh)) {
                is RepoResult.Success -> _variantState.value = VariantSearchUiState.Success(res.data)
                is RepoResult.Error -> _variantState.value = VariantSearchUiState.Error(res.error, query)
            }
        }
    }

    fun clearSearch() {
        debounceJob?.cancel()
        _searchQuery.value = ""
        _variantState.value = VariantSearchUiState.Idle
    }

    fun selectVariant(variant: VariantSuggestion, forceRefresh: Boolean = false) {
        lastSelectedVariant = variant
        lastSelectedCacheKey = variant.cacheKey
        _alternativeFilter.value = ""

        if (!forceRefresh) {
            _detailState.value = DetailUiState.Loading(variant)
        } else {
            _isRefreshingDetail.value = true
        }

        viewModelScope.launch {
            if (!forceRefresh) {
                // Check Room first so user's bookmarked / AI-refreshed copy takes priority
                val roomRecord = repository.getLocalRecordByVariant(variant)
                if (roomRecord != null) {
                    lastSelectedCacheKey = roomRecord.cacheKey
                    _detailState.value = DetailUiState.Success(roomRecord.copy(loadedFromCache = true))
                    return@launch
                }

                // Instant lookup from 51,145-entry offline SQLite catalog!
                val catalogRecord = catalogDb.loadMedicineDetail(variant)
                if (catalogRecord != null) {
                    lastSelectedCacheKey = catalogRecord.cacheKey
                    _detailState.value = DetailUiState.Success(catalogRecord)
                    return@launch
                }
            }

            val res = repository.loadMedicineDetail(
                variant = variant,
                settings = settingsState.value,
                forceRefresh = forceRefresh,
            )
            _isRefreshingDetail.value = false
            when (res) {
                is RepoResult.Success -> {
                    _detailState.value = DetailUiState.Success(res.data)
                    if (forceRefresh) {
                        _toastEvents.tryEmit("Updated from AI and saved locally.")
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
        val variant = VariantSuggestion(
            brandName = record.detail.searchedBrand,
            genericName = record.detail.genericName,
            strength = record.detail.strength,
            dosageForm = record.detail.dosageForm,
        )
        lastSelectedVariant = variant
        lastSelectedCacheKey = record.cacheKey
        _alternativeFilter.value = ""
        _detailState.value = DetailUiState.Success(record.copy(loadedFromCache = true))
    }

    fun refreshCurrentDetail() {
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
        _isRefreshingDetail.value = true

        viewModelScope.launch {
            val res = repository.loadMedicineDetail(
                variant = variant,
                settings = settingsState.value,
                forceRefresh = true,
                explicitCacheKey = key,
            )
            _isRefreshingDetail.value = false
            when (res) {
                is RepoResult.Success -> {
                    _detailState.value = DetailUiState.Success(res.data)
                    _toastEvents.tryEmit("Refreshed from OpenRouter AI.")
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

    fun navigateBackFromDetail() {
        _detailState.value = DetailUiState.None
        _alternativeFilter.value = ""
        _isRefreshingDetail.value = false
    }

    fun toggleBookmark(record: CachedMedicineRecord) {
        val newValue = !record.isBookmarked
        viewModelScope.launch {
            // Persist bookmark into Room (saving catalog record if not in Room yet!)
            val variant = VariantSuggestion(
                brandName = record.detail.searchedBrand,
                genericName = record.detail.genericName,
                strength = record.detail.strength,
                dosageForm = record.detail.dosageForm,
            )
            if (repository.getLocalRecordByVariant(variant) == null) {
                // Save full record to Room via backup import helper (no network call)
                val backupJson = com.squareup.moshi.Moshi.Builder()
                    .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
                    .build()
                    .adapter(com.example.data.model.MediDeskBackup::class.java)
                    .toJson(
                        com.example.data.model.MediDeskBackup(
                            medicines = listOf(
                                com.example.data.model.BackupMedicineEntry(
                                    cacheKey = record.cacheKey,
                                    detail = record.detail,
                                    isBookmarked = newValue,
                                    lastAccessedAt = System.currentTimeMillis(),
                                    updatedAt = record.updatedAt,
                                    sourceModel = record.sourceModel,
                                    webGrounded = record.webGrounded,
                                ),
                            ),
                        ),
                    )
                repository.importBackupJson(backupJson)
            } else {
                repository.toggleBookmark(record.cacheKey, newValue)
            }

            _detailState.update { state ->
                if (state is DetailUiState.Success && state.record.cacheKey == record.cacheKey) {
                    DetailUiState.Success(state.record.copy(isBookmarked = newValue))
                } else {
                    state
                }
            }
            _toastEvents.tryEmit(if (newValue) "Saved to bookmarks" else "Removed from bookmarks")
        }
    }

    fun removeCachedMedicine(cacheKey: String) {
        viewModelScope.launch {
            repository.deleteCachedMedicine(cacheKey)
            val current = _detailState.value
            if (current is DetailUiState.Success && current.record.cacheKey == cacheKey) {
                _detailState.value = DetailUiState.None
            }
            _toastEvents.tryEmit("Removed from saved list.")
        }
    }

    fun restoreOfflineIndex() {
        viewModelScope.launch {
            val stats = catalogDb.getStats()
            _catalogStats.value = stats
            loadDirectoryPage(reset = true)
            _toastEvents.tryEmit("Offline BD database ready: ${stats.brandCount} brands.")
        }
    }

    fun updateAlternativeFilter(query: String) {
        _alternativeFilter.value = query
    }

    fun openSettings() {
        _settingsDialogVisible.value = true
    }

    fun closeSettings() {
        _settingsDialogVisible.value = false
    }

    fun saveSettings(updated: AppSettings) {
        viewModelScope.launch {
            repository.saveSettings(updated)
            _settingsDialogVisible.value = false
            _toastEvents.tryEmit("Settings saved.")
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
            _toastEvents.tryEmit("Saved cache cleared (built-in 51k catalog remains intact).")
        }
    }

    suspend fun generateExportJson(): String = repository.exportBackupJson()

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            repository.importBackupJson(json)
                .onSuccess { count -> _toastEvents.tryEmit("Imported $count records.") }
                .onFailure { err -> _toastEvents.tryEmit("Import failed: ${err.message ?: "Invalid JSON"}") }
        }
    }

    fun notifyMessage(message: String) {
        _toastEvents.tryEmit(message)
    }

    companion object {
        private const val DIRECTORY_PAGE_SIZE = 60
    }
}

private data class CatalogSlice(
    val stats: CatalogStats,
    val items: List<VariantSuggestion>,
    val loading: Boolean,
    val hasMore: Boolean,
)

private data class UiPrefsSlice(
    val settingsVisible: Boolean,
    val refreshing: Boolean,
    val altFilter: String,
    val category: String,
    val sortByGeneric: Boolean,
)
