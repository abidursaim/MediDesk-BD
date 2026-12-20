package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.ThemeMode
import com.example.ui.components.DisclaimerFooter
import com.example.ui.components.MediDeskTopBar
import com.example.ui.components.MedicineDetailView
import com.example.ui.components.SearchHeaderAndResults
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MediDeskApp(
    viewModel: MediDeskViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isDark = when (uiState.settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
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
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(json.toByteArray(Charsets.UTF_8))
                        }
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
    BackHandler(enabled = isViewingDetail) {
        viewModel.navigateBackFromDetail()
    }

    MediDeskTheme(
        darkTheme = isDark,
        language = uiState.settings.language,
    ) {
        val semantic = LocalMediDeskColors.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    MediDeskTopBar(
                        showBackButton = isViewingDetail,
                        onBackClick = { viewModel.navigateBackFromDetail() },
                        hasApiKey = uiState.settings.hasApiKey,
                        isDarkTheme = isDark,
                        onToggleTheme = { viewModel.toggleQuickDarkMode(isDark) },
                        onToggleLanguage = { viewModel.toggleQuickLanguage(uiState.settings.language) },
                        onOpenSettings = { viewModel.openSettings() },
                    )
                },
                bottomBar = {
                    DisclaimerFooter()
                },
            ) { innerPadding ->
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding(),
                ) {
                    val isWideScreen = maxWidth >= 840.dp

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isWideScreen) {
                            HistorySidebar(
                                bookmarks = uiState.bookmarkedMedicines,
                                recent = uiState.recentMedicines,
                                activeCacheKey = (uiState.detailState as? DetailUiState.Success)?.record?.cacheKey,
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
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 820.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AnimatedContent(
                                    targetState = isViewingDetail,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "step_transition",
                                ) { showDetail ->
                                    if (showDetail) {
                                        MedicineDetailView(
                                            detailState = uiState.detailState,
                                            isRefreshing = uiState.isRefreshingDetail,
                                            alternativeFilter = uiState.alternativeFilter,
                                            onAlternativeFilterChange = { viewModel.updateAlternativeFilter(it) },
                                            onToggleBookmark = { viewModel.toggleBookmark(it) },
                                            onRefreshFromAi = { viewModel.refreshCurrentDetail() },
                                            onOpenSettings = { viewModel.openSettings() },
                                        )
                                    } else {
                                        SearchHeaderAndResults(
                                            query = uiState.searchQuery,
                                            variantState = uiState.variantState,
                                            catalogStats = uiState.catalogStats,
                                            directoryItems = uiState.directoryItems,
                                            isLoadingDirectory = uiState.isLoadingDirectory,
                                            hasMoreDirectoryItems = uiState.hasMoreDirectoryItems,
                                            recentMedicines = uiState.recentMedicines,
                                            bookmarkedMedicines = uiState.bookmarkedMedicines,
                                            selectedCategory = uiState.selectedCategory,
                                            sortByGeneric = uiState.sortByGeneric,
                                            settings = uiState.settings,
                                            showQuickAccessStrip = !isWideScreen,
                                            onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                            onSubmitSearch = { q, refresh -> viewModel.submitSearch(q, refresh) },
                                            onClearSearch = { viewModel.clearSearch() },
                                            onSelectCategory = { viewModel.selectCategory(it) },
                                            onToggleSortByGeneric = { viewModel.toggleSortByGeneric() },
                                            onLoadMoreDirectory = { viewModel.loadMoreDirectory() },
                                            onSelectVariant = { viewModel.selectVariant(it) },
                                            onOpenCachedRecord = { viewModel.openCachedRecord(it) },
                                            onOpenSettings = { viewModel.openSettings() },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }

            if (uiState.settingsDialogVisible) {
                SettingsDialog(
                    initialSettings = uiState.settings,
                    cachedCount = uiState.cachedCount,
                    onDismiss = { viewModel.closeSettings() },
                    onSave = { viewModel.saveSettings(it) },
                    onExportJson = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportLauncher.launch("medidesk_bd_backup_$stamp.json")
                    },
                    onImportJson = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onRestoreOfflineIndex = { viewModel.restoreOfflineIndex() },
                    onClearCache = { viewModel.clearAllCache() },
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
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else semantic.cardBorder,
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
