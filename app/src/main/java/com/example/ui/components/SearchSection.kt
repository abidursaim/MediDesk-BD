package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CatalogStats
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.VariantSuggestion
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.viewmodel.VariantSearchUiState
import java.text.NumberFormat
import java.util.Locale

private val QUICK_SEARCH_EXAMPLES = listOf(
    "Monas",
    "Napa",
    "Seclo",
    "Sergel",
    "Fexo",
    "Zimax",
    "Comet",
    "Maxpro",
)

private val OFFLINE_CATEGORIES = listOf(
    "All",
    "Gastric",
    "Pain",
    "Allergy",
    "Antibiotic",
    "Asthma",
    "BP & Heart",
    "Diabetes",
    "ORS / GI",
)

@Composable
fun SearchHeaderAndResults(
    query: String,
    variantState: VariantSearchUiState,
    catalogStats: CatalogStats,
    directoryItems: List<VariantSuggestion>,
    isLoadingDirectory: Boolean,
    hasMoreDirectoryItems: Boolean,
    recentMedicines: List<CachedMedicineRecord>,
    bookmarkedMedicines: List<CachedMedicineRecord>,
    selectedCategory: String,
    sortByGeneric: Boolean,
    settings: AppSettings,
    showQuickAccessStrip: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, Boolean) -> Unit,
    onClearSearch: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onToggleSortByGeneric: () -> Unit,
    onLoadMoreDirectory: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    onOpenCachedRecord: (CachedMedicineRecord) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val numFmt = NumberFormat.getIntegerInstance(Locale.US)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Direct clean search input
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = strings.searchPlaceholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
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
                            imageVector = Icons.Rounded.ChevronRight,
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
            shape = RoundedCornerShape(16.dp),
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
                .testTag("medicine_search_input"),
        )

        // Quick tap chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QUICK_SEARCH_EXAMPLES.forEach { sample ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier
                        .clickable { onSubmitSearch(sample, false) }
                        .testTag("quick_chip_${sample.lowercase()}"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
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

        // Compact calm stats banner showing massive offline database size
        AnimatedVisibility(visible = variantState is VariantSearchUiState.Idle && catalogStats.isReady) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.OfflinePin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                val statsLine = if (strings.language == AppLanguage.BN) {
                    "${numFmt.format(catalogStats.brandCount)} ব্র্যান্ড · ${numFmt.format(catalogStats.genericCount)} জেনেরিক · ${numFmt.format(catalogStats.companyCount)} কোম্পানি অফলাইন"
                } else {
                    "${numFmt.format(catalogStats.brandCount)} brands · ${numFmt.format(catalogStats.genericCount)} generics · ${numFmt.format(catalogStats.companyCount)} companies offline"
                }
                Text(
                    text = statsLine,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                if (!settings.hasApiKey) {
                    Text(
                        text = strings.actionSetupKey,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = onOpenSettings)
                            .testTag("banner_open_settings_button"),
                    )
                }
            }
        }

        // Step 1 Dynamic Content
        when (variantState) {
            is VariantSearchUiState.Idle -> {
                if (showQuickAccessStrip && bookmarkedMedicines.isNotEmpty()) {
                    QuickAccessSection(
                        title = strings.bookmarksTitle,
                        icon = Icons.Rounded.Bookmark,
                        iconTint = BookmarkGold,
                        items = bookmarkedMedicines,
                        onItemClick = onOpenCachedRecord,
                    )
                }

                if (isLoadingDirectory && directoryItems.isEmpty()) {
                    VariantSkeletonList()
                } else if (directoryItems.isNotEmpty()) {
                    OfflineCatalogDirectory(
                        items = directoryItems,
                        totalBrandCount = catalogStats.brandCount,
                        hasMore = hasMoreDirectoryItems,
                        isLoadingMore = isLoadingDirectory,
                        selectedCategory = selectedCategory,
                        sortByGeneric = sortByGeneric,
                        onSelectCategory = onSelectCategory,
                        onToggleSort = onToggleSortByGeneric,
                        onLoadMore = onLoadMoreDirectory,
                        onSelectVariant = onSelectVariant,
                    )
                } else {
                    EmptyCounterState(onOpenSettings = onOpenSettings, hasApiKey = settings.hasApiKey)
                }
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
                            if (result.loadedFromCache) {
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
                        ) {
                            Text(
                                text = strings.noVariantsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = strings.noVariantsHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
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
            }
        }
    }
}

@Composable
private fun OfflineCatalogDirectory(
    items: List<VariantSuggestion>,
    totalBrandCount: Int,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    selectedCategory: String,
    sortByGeneric: Boolean,
    onSelectCategory: (String) -> Unit,
    onToggleSort: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.directoryTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (selectedCategory == "All" && totalBrandCount > 0) {
                        strings.directorySubtitle(totalBrandCount)
                    } else {
                        strings.directorySubtitle(items.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = onToggleSort,
                modifier = Modifier.testTag("directory_sort_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (sortByGeneric) strings.sortByGeneric else strings.sortByBrand)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OFFLINE_CATEGORIES.forEach { category ->
                val isSelected = selectedCategory == category
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .clickable { onSelectCategory(category) }
                        .testTag("category_chip_${category.lowercase().replace(" ", "_")}"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = strings.categoryLabel(category),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, semantic.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                items.forEachIndexed { index, variant ->
                    VariantRow(
                        variant = variant,
                        sortByGeneric = sortByGeneric,
                        onClick = { onSelectVariant(variant) },
                        index = index,
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            color = semantic.subtleDivider,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }

        if (hasMore) {
            OutlinedButton(
                onClick = onLoadMore,
                enabled = !isLoadingMore,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("directory_load_more_button"),
            ) {
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    if (strings.language == AppLanguage.BN) {
                        "আরও দেখুন"
                    } else {
                        "Load more medicines"
                    },
                )
            }
        }
    }
}

@Composable
private fun VariantRow(
    variant: VariantSuggestion,
    sortByGeneric: Boolean,
    onClick: () -> Unit,
    index: Int,
) {
    val strings = LocalStrings.current
    val localizedForm = MedicineBnLocalizer.localizeDosageForm(variant.dosageForm, strings.language)
    val localizedPrice = variant.approxMrpBdt?.let {
        MedicineBnLocalizer.localizePrice(it, strings.language)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("variant_card_$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val title = if (sortByGeneric) {
                listOf(variant.genericName, variant.strength)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            } else {
                listOf(variant.brandName, variant.strength, localizedForm)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }
            val subtitle = if (sortByGeneric) {
                buildList {
                    if (variant.brandName.isNotBlank()) add(variant.brandName)
                    if (localizedForm.isNotBlank()) add(localizedForm)
                    if (variant.manufacturer.isNotBlank()) add(variant.manufacturer)
                }.joinToString(" · ")
            } else {
                buildList {
                    if (variant.genericName.isNotBlank()) add(variant.genericName)
                    if (variant.manufacturer.isNotBlank()) add(variant.manufacturer)
                }.joinToString(" · ")
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))
        if (!localizedPrice.isNullOrBlank()) {
            Text(
                text = localizedPrice,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = if (strings.language == AppLanguage.EN) {
                        JetBrainsMonoFamily
                    } else {
                        MaterialTheme.typography.labelMedium.fontFamily
                    },
                ),
                color = MaterialTheme.colorScheme.primary,
            )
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

@Composable
private fun EmptyCounterState(
    hasApiKey: Boolean,
    onOpenSettings: () -> Unit,
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalPharmacy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = strings.emptySearchTitle,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = strings.emptySearchHint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasApiKey) {
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = onOpenSettings) {
                Text(strings.actionOpenSettings)
            }
        }
    }
}
