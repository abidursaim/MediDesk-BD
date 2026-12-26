package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.model.AiClinicalGuidePayload
import com.example.data.model.AlternativeBrand
import com.example.data.model.AppLanguage
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.DosageSection
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.BookmarkGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.util.MedicinePriceFormatter
import com.example.ui.util.PriceFreshnessFormatter
import com.example.ui.viewmodel.DetailUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val INITIAL_ALT_BATCH = 10
private const val ALT_PAGE_STEP = 15

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MedicineDetailView(
    detailState: DetailUiState,
    isRefreshing: Boolean,
    isRefreshingOnline: Boolean = false,
    isFetchingOnlineAlternatives: Boolean = false,
    isLoadingClinicalGuide: Boolean = false,
    clinicalGuide: AiClinicalGuidePayload? = null,
    hasApiKey: Boolean,
    showPrices: Boolean,
    showSafetyNotes: Boolean,
    alternativeFilter: String,
    onAlternativeFilterChange: (String) -> Unit,
    onSelectAlternative: (AlternativeBrand) -> Unit,
    onShowAlternativeBrands: (String, String) -> Unit = { _, _ -> },
    onFetchAllOnlineAlternatives: () -> Unit = {},
    onRequestClinicalGuide: (Boolean) -> Unit = {},
    onToggleBookmark: (CachedMedicineRecord) -> Unit,
    onRefreshFromAi: () -> Unit,
    onRefreshLiveOnline: () -> Unit = {},
    onUpdatePrice: (Double, Double?, String?) -> Unit = { _, _, _ -> },
    onOpenSourceUrl: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    when (detailState) {
        is DetailUiState.None -> Unit

        is DetailUiState.Loading -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = strings.loadingDetailFormat(detailState.variant.displayTitle),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DetailSkeletonDashboard()
            }
        }

        is DetailUiState.Error -> {
            ErrorBanner(
                error = detailState.error,
                onOpenSettings = onOpenSettings,
                onRetry = onRefreshFromAi,
                modifier = modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }

        is DetailUiState.Success -> {
            val record = detailState.record
            val isGenericOnlyMode = detailState.fromGenericSearch
            val detail = record.detail
            val semantic = LocalMediDeskColors.current
            val isLiveOnline = detail.lastOnlineUpdatedAt != null ||
                record.sourceModel == OfflineCatalogDatabase.LIVE_SYNCED_CATALOG_LABEL
            val isOfflineCatalog = !isLiveOnline &&
                record.sourceModel == OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL

            val localizedForm = remember(detail.dosageForm, strings.language) {
                MedicineBnLocalizer.localizeDosageForm(detail.dosageForm, strings.language)
            }
            val localizedClass = remember(detail.therapeuticClass, strings.language) {
                MedicineBnLocalizer.localizeTherapeuticClass(detail.therapeuticClass, strings.language)
            }
            val localizedUses = remember(detail, strings.language) {
                MedicineBnLocalizer.localizeUses(detail, strings.language)
            }
            val localizedAdultDose = remember(detail, strings.language) {
                MedicineBnLocalizer.localizeAdultDose(detail, strings.language)
            }
            val localizedChildDose = remember(detail, strings.language) {
                MedicineBnLocalizer.localizeChildDose(detail, strings.language)
            }

            val filteredAlternatives = remember(detail.alternatives, alternativeFilter) {
                val q = alternativeFilter.trim().lowercase()
                if (q.isEmpty()) {
                    detail.alternatives
                } else {
                    detail.alternatives.filter {
                        it.brandName.lowercase().contains(q) ||
                            it.company.lowercase().contains(q)
                    }
                }
            }

            val listState = rememberLazyListState()
            var visibleAltLimit by remember(record.cacheKey, isGenericOnlyMode) {
                mutableIntStateOf(INITIAL_ALT_BATCH)
            }
            var showEditPriceDialog by remember(record.cacheKey) {
                mutableStateOf(false)
            }

            LaunchedEffect(record.cacheKey, isGenericOnlyMode) {
                listState.scrollToItem(0)
            }

            val effectiveLimit = if (alternativeFilter.isNotBlank()) {
                maxOf(visibleAltLimit, 20)
            } else {
                visibleAltLimit
            }
            val displayedAlternatives = remember(filteredAlternatives, effectiveLimit) {
                filteredAlternatives.take(effectiveLimit)
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = modifier
                    .fillMaxSize()
                    .testTag("medicine_detail_dashboard"),
            ) {
                // 1. Logo Blue-Teal Hero Header (Brand/Generic + Strength)
                item(key = "detail_hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(semantic.heroStart, semantic.heroEnd),
                                ),
                            )
                            .drawBehind {
                                drawCircle(
                                    color = semantic.heroAccent.copy(alpha = 0.14f),
                                    radius = size.maxDimension * 0.40f,
                                    center = Offset(size.width * 0.94f, size.height * 0.08f),
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.06f),
                                    radius = size.maxDimension * 0.28f,
                                    center = Offset(size.width * 0.06f, size.height * 0.96f),
                                )
                            }
                            .padding(20.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    StatusPill(
                                        label = when {
                                            isLiveOnline -> strings.badgeLiveOnline
                                            isOfflineCatalog -> strings.badgeOfflineIndex
                                            record.loadedFromCache -> strings.badgeCachedLocally
                                            else -> strings.badgeLiveAi
                                        },
                                        containerColor = if (isLiveOnline) {
                                            Color.White.copy(alpha = 0.24f)
                                        } else {
                                            Color.White.copy(alpha = 0.18f)
                                        },
                                        contentColor = Color.White,
                                        icon = when {
                                            isLiveOnline -> Icons.Rounded.Public
                                            isOfflineCatalog -> Icons.Rounded.OfflinePin
                                            record.loadedFromCache -> Icons.Rounded.CloudDone
                                            else -> Icons.Rounded.AutoAwesome
                                        },
                                    )
                                    if (!detail.dar.isNullOrBlank() && !isGenericOnlyMode) {
                                        StatusPill(
                                            label = "DAR ${detail.dar}",
                                            containerColor = Color.White.copy(alpha = 0.14f),
                                            contentColor = Color.White,
                                        )
                                    }
                                    if (record.webGrounded && !isLiveOnline) {
                                        StatusPill(
                                            label = strings.badgeWebVerified,
                                            containerColor = Color.White.copy(alpha = 0.16f),
                                            contentColor = Color.White,
                                            icon = Icons.Rounded.Public,
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Always-enabled real online sync (fetches latest price & full details directly, no AI key needed)
                                    IconButton(
                                        onClick = onRefreshLiveOnline,
                                        enabled = !isRefreshingOnline,
                                        modifier = Modifier.testTag("refresh_live_online_button"),
                                    ) {
                                        if (isRefreshingOnline) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Sync,
                                                contentDescription = strings.actionRefreshOnline,
                                                tint = Color.White,
                                            )
                                        }
                                    }
                                    // AI Refresh stays visible even before API key is added, disabled until configured
                                    IconButton(
                                        onClick = onRefreshFromAi,
                                        enabled = hasApiKey && !isRefreshing,
                                        modifier = Modifier.testTag("refresh_from_ai_button"),
                                    ) {
                                        if (isRefreshing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = strings.actionRefreshAi,
                                                tint = Color.White.copy(alpha = if (hasApiKey) 1f else 0.36f),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onToggleBookmark(record) },
                                        modifier = Modifier.testTag("detail_bookmark_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (record.isBookmarked) {
                                                Icons.Rounded.Bookmark
                                            } else {
                                                Icons.Rounded.BookmarkBorder
                                            },
                                            contentDescription = if (record.isBookmarked) {
                                                strings.actionRemoveBookmark
                                            } else {
                                                strings.actionBookmark
                                            },
                                            tint = if (record.isBookmarked) BookmarkGold else Color.White,
                                        )
                                    }
                                }
                            }

                            if (isGenericOnlyMode) {
                                val genericHeroHeading = buildString {
                                    append(detail.genericName.ifBlank { detail.searchedBrand })
                                    if (detail.strength.isNotBlank()) {
                                        append(" — ")
                                        append(detail.strength)
                                    }
                                }
                                Text(
                                    text = genericHeroHeading,
                                    style = MaterialTheme.typography.displaySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.testTag("detail_hero_generic_heading"),
                                )
                                val subLine = listOf(localizedForm, localizedClass)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                if (subLine.isNotBlank()) {
                                    Text(
                                        text = subLine,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.88f),
                                    )
                                }
                            } else {
                                val brandHeroHeading = buildString {
                                    append(detail.searchedBrand.ifBlank { detail.genericName })
                                    if (detail.strength.isNotBlank()) {
                                        append(" — ")
                                        append(detail.strength)
                                    }
                                }
                                Text(
                                    text = brandHeroHeading,
                                    style = MaterialTheme.typography.displaySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.testTag("detail_hero_brand_heading"),
                                )
                                if (detail.genericName.isNotBlank()) {
                                    Text(
                                        text = "${strings.genericLabelPrefix}${detail.genericName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.96f),
                                        modifier = Modifier.testTag("detail_hero_generic_sub"),
                                    )
                                }
                                val subLine = listOfNotNull(
                                    localizedForm.takeIf { it.isNotBlank() },
                                    localizedClass.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (subLine.isNotBlank()) {
                                    Text(
                                        text = subLine,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.84f),
                                    )
                                }
                                if (!detail.manufacturer.isNullOrBlank()) {
                                    Text(
                                        text = "${strings.manufacturerLabel}: ${detail.manufacturer}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.82f),
                                        modifier = Modifier.testTag("detail_hero_manufacturer"),
                                    )
                                }
                                if (showPrices) {
                                    val heroAlt = detail.alternatives.firstOrNull {
                                        it.brandName.equals(detail.searchedBrand, ignoreCase = true)
                                    }
                                    val heroPrice = remember(detail.approxMrpBdt, detail.packInfo, heroAlt, detail.dosageForm, strings.language) {
                                        MedicinePriceFormatter.parse(
                                            rawPrice = detail.approxMrpBdt ?: heroAlt?.approxMrpBdt,
                                            rawPackInfo = detail.packInfo ?: heroAlt?.packInfo,
                                            dosageForm = detail.dosageForm,
                                            language = strings.language,
                                        )
                                    }
                                    val detailedSheet = heroPrice?.formatDetailedSheetLabel(strings.language)
                                    val packSummary = heroPrice?.formatPackSummary(strings.language)
                                    Surface(
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp)
                                            .testTag("detail_hero_price_card"),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                if (heroPrice != null && heroPrice.hasAnyPrice) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) {
                                                        Column {
                                                            Text(
                                                                text = if (heroPrice.isEstimatedPackPrice) strings.labelPerPack else strings.labelPerPiece,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = Color.White.copy(alpha = 0.78f),
                                                            )
                                                            Text(
                                                                text = heroPrice.primaryDisplay,
                                                                style = MaterialTheme.typography.titleMedium.copy(
                                                                    fontFamily = if (strings.language == AppLanguage.EN) JetBrainsMonoFamily else MaterialTheme.typography.titleMedium.fontFamily,
                                                                    fontWeight = FontWeight.Bold,
                                                                ),
                                                                color = Color.White,
                                                            )
                                                        }
                                                        if (!detailedSheet.isNullOrBlank()) {
                                                            Column {
                                                                Text(
                                                                    text = strings.labelPerSheet,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = semantic.heroAccent,
                                                                )
                                                                Text(
                                                                    text = detailedSheet,
                                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                                        fontFamily = if (strings.language == AppLanguage.EN) JetBrainsMonoFamily else MaterialTheme.typography.titleMedium.fontFamily,
                                                                        fontWeight = FontWeight.Bold,
                                                                    ),
                                                                    color = Color.White,
                                                                    modifier = Modifier.testTag("detail_hero_sheet_price"),
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = strings.labelPerPiece,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.78f),
                                                        )
                                                        Text(
                                                            text = if (strings.language == AppLanguage.BN) "মূল্য পাওয়া যায়নি" else "Price unavailable",
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color.White.copy(alpha = 0.92f),
                                                        )
                                                    }
                                                }

                                                IconButton(
                                                    onClick = { showEditPriceDialog = true },
                                                    modifier = Modifier.testTag("edit_price_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Edit,
                                                        contentDescription = if (strings.language == AppLanguage.BN) "মূল্য সম্পাদনা করুন" else "Edit Price",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                            if (!packSummary.isNullOrBlank()) {
                                                Text(
                                                    text = packSummary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.85f),
                                                )
                                            }
                                            val freshnessText = remember(
                                                record.unitPriceBdt,
                                                record.lastUpdated,
                                                record.priceSource,
                                                record.isOfflineFallback,
                                                strings.dbVerify,
                                                strings.language,
                                            ) {
                                                PriceFreshnessFormatter.formatUnitPriceWithFreshness(
                                                    unitPriceBdt = record.unitPriceBdt,
                                                    lastUpdatedMillis = record.lastUpdated,
                                                    priceSource = record.priceSource,
                                                    isOfflineFallback = record.isOfflineFallback,
                                                    dbVerify = strings.dbVerify,
                                                    language = strings.language,
                                                )
                                            }
                                            Text(
                                                text = freshnessText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (record.isOfflineFallback) {
                                                    Color(0xFFFFE082)
                                                } else {
                                                    Color.White.copy(alpha = 0.90f)
                                                },
                                                modifier = Modifier.testTag("detail_price_freshness_badge"),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "detail_quick_actions") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRefreshLiveOnline,
                            enabled = !isRefreshingOnline,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("refresh_latest_bdt_price_button"),
                        ) {
                            if (isRefreshingOnline) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.dbVerify.refreshLatestPriceButton)
                        }

                        if (detail.genericName.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onShowAlternativeBrands(detail.genericName, detail.strength) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("show_alternative_brands_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Show Alternative Brands (Same Generic)")
                            }
                        }

                        OutlinedButton(
                            onClick = { onRequestClinicalGuide(clinicalGuide != null) },
                            enabled = !isLoadingClinicalGuide,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ai_clinical_guide_button"),
                        ) {
                            if (isLoadingClinicalGuide) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (clinicalGuide == null) {
                                    "AI Clinical & Dosage Guide"
                                } else {
                                    "Refresh AI Clinical & Dosage Guide"
                                },
                            )
                        }

                        if (clinicalGuide != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_clinical_guide_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "AI Clinical & Dosage Guide",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    if (clinicalGuide.indication.isNotBlank()) {
                                        LabeledMonographText(
                                            label = "Indication",
                                            content = clinicalGuide.indication,
                                        )
                                    }
                                    if (clinicalGuide.adultDose.isNotBlank()) {
                                        LabeledMonographText(
                                            label = strings.adultDoseTitle,
                                            content = clinicalGuide.adultDose,
                                        )
                                    }
                                    if (clinicalGuide.childDose.isNotBlank()) {
                                        LabeledMonographText(
                                            label = strings.childDoseTitle,
                                            content = clinicalGuide.childDose,
                                        )
                                    }
                                    if (clinicalGuide.counselingNote.isNotBlank()) {
                                        LabeledMonographText(
                                            label = "Counseling Note",
                                            content = clinicalGuide.counselingNote,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Sticky Medicine List Header + Search/Filter Brand or Company Bar
                stickyHeader(key = "alternatives_sticky_header") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(vertical = 2.dp)
                            .testTag("alternatives_sticky_header"),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.alternativesTitle,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.semantics { heading() },
                                        )
                                        Text(
                                            text = strings.alternativesSubtitle(detail.alternatives.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (filteredAlternatives.isNotEmpty() && displayedAlternatives.size < filteredAlternatives.size) {
                                        StatusPill(
                                            label = "${displayedAlternatives.size}/${filteredAlternatives.size}",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }

                                if (detail.alternatives.size > 3) {
                                    OutlinedTextField(
                                        value = alternativeFilter,
                                        onValueChange = onAlternativeFilterChange,
                                        placeholder = {
                                            Text(
                                                text = strings.actionFilterBrands,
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
                                            if (alternativeFilter.isNotEmpty()) {
                                                IconButton(
                                                    onClick = { onAlternativeFilterChange("") },
                                                    modifier = Modifier.testTag("alternative_filter_clear_button"),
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
                                        shape = RoundedCornerShape(12.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = semantic.cardBorder,
                                            focusedContainerColor = MaterialTheme.colorScheme.background,
                                            unfocusedContainerColor = MaterialTheme.colorScheme.background,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("alternative_filter_input"),
                                    )
                                }

                                if (detail.genericName.isNotBlank()) {
                                    FilledTonalButton(
                                        onClick = onFetchAllOnlineAlternatives,
                                        enabled = !isFetchingOnlineAlternatives,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("fetch_all_online_alternatives_button"),
                                    ) {
                                        if (isFetchingOnlineAlternatives) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Public,
                                                contentDescription = null,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (strings.language == AppLanguage.BN) {
                                                "অনলাইন থেকে সব বিকল্প ব্র্যান্ড আনুন"
                                            } else {
                                                "Fetch All Online Alternatives"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Clickable Alternative Medicines List + "Show More" Pagination
                if (filteredAlternatives.isEmpty()) {
                    item(key = "alternatives_empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = strings.noMatchingAlts,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = displayedAlternatives,
                        key = { idx, alt -> "${idx}_${alt.brandName}_${alt.company}_${alt.strengthAndForm}" },
                    ) { idx, alt ->
                        val altPriceBreakdown = remember(alt.approxMrpBdt, alt.packInfo, alt.strengthAndForm, detail.dosageForm, strings.language) {
                            MedicinePriceFormatter.parse(
                                rawPrice = alt.approxMrpBdt,
                                rawPackInfo = alt.packInfo,
                                dosageForm = detail.dosageForm.ifBlank { alt.strengthAndForm },
                                language = strings.language,
                            )
                        }
                        val altSheetLabel = remember(altPriceBreakdown, strings.language) {
                            altPriceBreakdown?.formatCompactSheetLabel(strings.language)
                        }
                        val localizedPrice = altPriceBreakdown?.primaryDisplay ?: MedicineBnLocalizer.localizePrice(
                            alt.approxMrpBdt.ifBlank { strings.priceUnavailable },
                            strings.language,
                        )
                        val isCurrentBrand = alt.brandName.equals(detail.searchedBrand, ignoreCase = true)

                        Surface(
                            onClick = { onSelectAlternative(alt) },
                            color = if (isCurrentBrand) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isCurrentBrand) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
                                } else {
                                    semantic.cardBorder
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("alternative_item_$idx"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = alt.brandName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isCurrentBrand) {
                                            StatusPill(
                                                label = strings.badgeCurrentBrand,
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            )
                                        }
                                    }
                                    Text(
                                        text = listOf(alt.company, alt.strengthAndForm)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (showPrices) {
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = localizedPrice,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontFamily = if (strings.language == AppLanguage.EN) {
                                                        JetBrainsMonoFamily
                                                    } else {
                                                        MaterialTheme.typography.labelLarge.fontFamily
                                                    },
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = if (alt.priceUncertain) {
                                                    semantic.cautionText
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                maxLines = 1,
                                            )
                                            if (!altSheetLabel.isNullOrBlank()) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                                    shape = RoundedCornerShape(6.dp),
                                                ) {
                                                    Text(
                                                        text = altSheetLabel,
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
                                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                                            .testTag("alternative_sheet_price_$idx"),
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = strings.labelApproxMrp,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Open ${alt.brandName}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    val remaining = filteredAlternatives.size - displayedAlternatives.size
                    if (remaining > 0 || (effectiveLimit > INITIAL_ALT_BATCH && filteredAlternatives.size > INITIAL_ALT_BATCH)) {
                        item(key = "alternatives_pagination") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (remaining > 0) {
                                    val nextStep = minOf(ALT_PAGE_STEP, remaining)
                                    OutlinedButton(
                                        onClick = { visibleAltLimit = effectiveLimit + ALT_PAGE_STEP },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("show_more_alternatives_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.showMoreAlternatives(nextStep))
                                    }
                                    TextButton(
                                        onClick = { visibleAltLimit = filteredAlternatives.size },
                                        modifier = Modifier.testTag("show_all_alternatives_button"),
                                    ) {
                                        Text(strings.showAllAlternatives(filteredAlternatives.size))
                                    }
                                } else {
                                    TextButton(
                                        onClick = { visibleAltLimit = INITIAL_ALT_BATCH },
                                        modifier = Modifier.testTag("show_less_alternatives_button"),
                                    ) {
                                        Text(strings.showLessAlternatives)
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. What It Is Needed For + Dosage + Safety Notes (shown for Brand Search; omitted in Generic-only list mode)
                if (!isGenericOnlyMode) {
                    item(key = "reasons_brief") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = strings.usesTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.semantics { heading() },
                                )
                                if (localizedUses.isEmpty()) {
                                    Text(
                                        text = strings.usesFallback,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        localizedUses.forEach { bullet ->
                                            Row(
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 9.dp)
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                )
                                                Text(
                                                    text = bullet,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "dosage_guide") {
                        Column(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.dosageGuideTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .semantics { heading() },
                            )

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val sideBySide = maxWidth >= 520.dp
                                if (sideBySide) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        DosageCard(
                                            title = strings.adultDoseTitle,
                                            dose = localizedAdultDose,
                                            isPediatric = false,
                                            modifier = Modifier.weight(1f),
                                        )
                                        DosageCard(
                                            title = strings.childDoseTitle,
                                            dose = localizedChildDose,
                                            isPediatric = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        DosageCard(
                                            title = strings.adultDoseTitle,
                                            dose = localizedAdultDose,
                                            isPediatric = false,
                                        )
                                        DosageCard(
                                            title = strings.childDoseTitle,
                                            dose = localizedChildDose,
                                            isPediatric = true,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!detail.modeOfAction.isNullOrBlank()) {
                        item(key = "mode_of_action") {
                            ClinicalInfoSectionCard(
                                title = strings.modeOfActionTitle,
                                body = detail.modeOfAction,
                                testTag = "detail_mode_of_action_card",
                            )
                        }
                    }

                    if (!detail.interaction.isNullOrBlank()) {
                        item(key = "drug_interactions") {
                            ClinicalInfoSectionCard(
                                title = strings.interactionsTitle,
                                body = detail.interaction,
                                testTag = "detail_interactions_card",
                            )
                        }
                    }

                    if (showSafetyNotes && (
                            !detail.pregnancyCategory.isNullOrBlank() ||
                                !detail.precautions.isNullOrBlank() ||
                                !detail.contraindications.isNullOrBlank() ||
                                !detail.sideEffects.isNullOrBlank() ||
                                !detail.overdoseEffects.isNullOrBlank() ||
                                !detail.storageConditions.isNullOrBlank()
                            )
                    ) {
                        item(key = "safety_notes") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, semantic.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .testTag("detail_safety_notes_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = strings.safetyNotesTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                    if (!detail.pregnancyCategory.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.safetyPregnancyLabel,
                                            content = detail.pregnancyCategory,
                                        )
                                    }
                                    if (!detail.precautions.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.precautionsTitle,
                                            content = detail.precautions,
                                        )
                                    }
                                    if (!detail.contraindications.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.safetyContraindicationsLabel,
                                            content = detail.contraindications,
                                        )
                                    }
                                    if (!detail.sideEffects.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.safetySideEffectsLabel,
                                            content = detail.sideEffects,
                                        )
                                    }
                                    if (!detail.overdoseEffects.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.overdoseTitle,
                                            content = detail.overdoseEffects,
                                        )
                                    }
                                    if (!detail.storageConditions.isNullOrBlank()) {
                                        LabeledMonographText(
                                            label = strings.storageTitle,
                                            content = detail.storageConditions,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (record.sourceModel.isNotBlank() || detail.lastOnlineUpdatedAt != null || !detail.liveSourceUrl.isNullOrBlank()) {
                    item(key = "source_model") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (record.sourceModel.isNotBlank()) {
                                Text(
                                    text = "${strings.modelLabelPrefix}${record.sourceModel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (detail.lastOnlineUpdatedAt != null) {
                                val formattedDate = remember(detail.lastOnlineUpdatedAt) {
                                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
                                        .format(Date(detail.lastOnlineUpdatedAt))
                                }
                                Text(
                                    text = "${strings.lastUpdatedOnlineLabel} $formattedDate",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("detail_last_updated_online"),
                                )
                            }
                            val sourceUrl = detail.liveSourceUrl
                            if (!sourceUrl.isNullOrBlank() && sourceUrl.startsWith("https://")) {
                                TextButton(
                                    onClick = { onOpenSourceUrl(sourceUrl) },
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("detail_open_source_url_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = strings.sourceViewOnline,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showEditPriceDialog) {
                var unitInput by remember(record.cacheKey, showEditPriceDialog) {
                    mutableStateOf(
                        if (record.unitPriceBdt > 0.0) {
                            String.format(Locale.US, "%.2f", record.unitPriceBdt)
                        } else {
                            ""
                        },
                    )
                }
                var stripInput by remember(record.cacheKey, showEditPriceDialog) {
                    mutableStateOf(
                        record.stripPriceBdt?.takeIf { it > 0.0 }?.let {
                            String.format(Locale.US, "%.2f", it)
                        }.orEmpty(),
                    )
                }
                var packInput by remember(record.cacheKey, showEditPriceDialog) {
                    mutableStateOf(record.packSize ?: detail.packInfo.orEmpty())
                }
                var validationError by remember(showEditPriceDialog) {
                    mutableStateOf<String?>(null)
                }
                val parsedUnitPreview = unitInput.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
                val isSolidForm = detail.dosageForm.contains("tab", ignoreCase = true) ||
                    detail.dosageForm.contains("cap", ignoreCase = true)
                val autoStripHint = if (parsedUnitPreview != null && isSolidForm) {
                    String.format(Locale.US, "%.2f", parsedUnitPreview * 10.0)
                } else {
                    ""
                }

                AlertDialog(
                    onDismissRequest = { showEditPriceDialog = false },
                    title = {
                        Text(
                            text = if (strings.language == AppLanguage.BN) {
                                "মূল্য আপডেট করুন"
                            } else {
                                "Update Price"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = listOf(detail.searchedBrand, detail.strength, detail.dosageForm)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" "),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = unitInput,
                                onValueChange = {
                                    unitInput = it
                                    validationError = null
                                },
                                label = { Text("Unit Price (৳ / pc)") },
                                placeholder = { Text("e.g., 19.20") },
                                singleLine = true,
                                isError = validationError != null,
                                supportingText = validationError?.let { msg -> { Text(msg) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("edit_price_unit_input"),
                            )
                            OutlinedTextField(
                                value = stripInput,
                                onValueChange = { stripInput = it },
                                label = { Text("Strip / Pack Price (৳, optional)") },
                                placeholder = {
                                    Text(if (autoStripHint.isNotBlank()) autoStripHint else "e.g., 192.00")
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("edit_price_strip_input"),
                            )
                            OutlinedTextField(
                                value = packInput,
                                onValueChange = { packInput = it },
                                label = { Text("Pack Info (optional)") },
                                placeholder = { Text("e.g., 10's strip") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("edit_price_pack_input"),
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val parsedUnit = unitInput.trim().toDoubleOrNull()
                                if (parsedUnit == null || parsedUnit <= 0.0) {
                                    validationError = "Enter a valid price greater than 0."
                                    return@Button
                                }
                                val parsedStrip = stripInput.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
                                onUpdatePrice(parsedUnit, parsedStrip, packInput.trim().takeIf { it.isNotBlank() })
                                showEditPriceDialog = false
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("edit_price_save_button"),
                        ) {
                            Text(if (strings.language == AppLanguage.BN) "সংরক্ষণ করুন" else "Save Price")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { showEditPriceDialog = false },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (strings.language == AppLanguage.BN) "বাতিল" else "Cancel")
                        }
                    },
                    modifier = Modifier.testTag("edit_price_dialog"),
                )
            }
        }
    }
}

@Composable
private fun DosageCard(
    title: String,
    dose: DosageSection,
    isPediatric: Boolean,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val isCaution = isPediatric && !dose.isAvailable

    val containerColor = if (isCaution) semantic.cautionBg else MaterialTheme.colorScheme.surface
    val accentBg = when {
        isCaution -> semantic.cautionText.copy(alpha = 0.14f)
        isPediatric -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val accentTint = when {
        isCaution -> semantic.cautionText
        isPediatric -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    val borderColor = if (isCaution) semantic.cautionText.copy(alpha = 0.3f) else semantic.cardBorder

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isCaution -> Icons.Rounded.WarningAmber
                            isPediatric -> Icons.Rounded.ChildCare
                            else -> Icons.Rounded.Person
                        },
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isCaution) semantic.cautionText else MaterialTheme.colorScheme.onSurface,
                )
            }

            Text(
                text = dose.summary.ifBlank {
                    if (isPediatric) strings.defaultChildFallback else strings.defaultAdultFallback
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCaution) semantic.cautionText else MaterialTheme.colorScheme.onSurface,
            )

            if (!dose.timing.isNullOrBlank()) {
                Text(
                    text = "${strings.timingPrefix}${dose.timing}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!dose.note.isNullOrBlank()) {
                Text(
                    text = dose.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCaution) {
                        semantic.cautionText.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun ClinicalInfoSectionCard(
    title: String,
    body: String,
    testTag: String,
) {
    val semantic = LocalMediDeskColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LabeledMonographText(
    label: String,
    content: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = content,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
