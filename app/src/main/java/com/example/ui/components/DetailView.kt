package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.model.AppLanguage
import com.example.data.model.CachedMedicineRecord
import com.example.data.model.DosageSection
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.viewmodel.DetailUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicineDetailView(
    detailState: DetailUiState,
    isRefreshing: Boolean,
    hasApiKey: Boolean,
    showPrices: Boolean,
    showSafetyNotes: Boolean,
    alternativeFilter: String,
    onAlternativeFilterChange: (String) -> Unit,
    onToggleBookmark: (CachedMedicineRecord) -> Unit,
    onRefreshFromAi: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    when (detailState) {
        is DetailUiState.None -> Unit

        is DetailUiState.Loading -> {
            Column(
                modifier = modifier.fillMaxWidth(),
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
                modifier = modifier,
            )
        }

        is DetailUiState.Success -> {
            val record = detailState.record
            val isGenericOnlyMode = detailState.fromGenericSearch
            val detail = record.detail
            val semantic = LocalMediDeskColors.current
            val isOfflineCatalog = record.sourceModel == OfflineCatalogDatabase.OFFLINE_CATALOG_LABEL

            val localizedForm = MedicineBnLocalizer.localizeDosageForm(detail.dosageForm, strings.language)
            val localizedClass = MedicineBnLocalizer.localizeTherapeuticClass(detail.therapeuticClass, strings.language)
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

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("medicine_detail_dashboard"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Minimal Forest Emerald Hero Header (Generic + Strength)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(semantic.heroStart, semantic.heroEnd),
                            ),
                        )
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
                                        isOfflineCatalog -> strings.badgeOfflineIndex
                                        record.loadedFromCache -> strings.badgeCachedLocally
                                        else -> strings.badgeLiveAi
                                    },
                                    containerColor = Color.White.copy(alpha = 0.18f),
                                    contentColor = Color.White,
                                    icon = when {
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
                                if (record.webGrounded) {
                                    StatusPill(
                                        label = strings.badgeWebVerified,
                                        containerColor = Color.White.copy(alpha = 0.16f),
                                        contentColor = Color.White,
                                        icon = Icons.Rounded.Public,
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (hasApiKey) {
                                    IconButton(
                                        onClick = onRefreshFromAi,
                                        enabled = !isRefreshing,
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
                                                tint = Color.White,
                                            )
                                        }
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
                                        tint = if (record.isBookmarked) Color(0xFFFCD34D) else Color.White,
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
                            // Brand Search: Brand Name shown LARGE FIRST, then Generic Name directly underneath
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
                            val subLine = listOf(localizedForm, localizedClass)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (subLine.isNotBlank()) {
                                Text(
                                    text = subLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.84f),
                                )
                            }
                        }
                    }
                }

                // 2. Alternative Brands in Bangladesh (clean single table card with dividers)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = strings.alternativesTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.alternativesSubtitle(detail.alternatives.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (detail.alternatives.size > 4) {
                            OutlinedTextField(
                                value = alternativeFilter,
                                onValueChange = onAlternativeFilterChange,
                                placeholder = { Text(strings.actionFilterBrands) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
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
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("alternative_filter_input"),
                            )
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        HorizontalDivider(color = semantic.subtleDivider)

                        if (filteredAlternatives.isEmpty()) {
                            Text(
                                text = strings.noMatchingAlts,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            filteredAlternatives.forEachIndexed { idx, alt ->
                                val localizedPrice = MedicineBnLocalizer.localizePrice(
                                    alt.approxMrpBdt.ifBlank { "Price unavailable" },
                                    strings.language,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = alt.brandName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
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
                                    if (showPrices) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(horizontalAlignment = Alignment.End) {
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
                                            )
                                            Text(
                                                text = strings.labelApproxMrp,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (idx < filteredAlternatives.lastIndex) {
                                    HorizontalDivider(
                                        color = semantic.subtleDivider,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. What It Is Needed For + Dosage + Safety Notes (shown for Brand Search; omitted in Generic-only list mode)
                if (!isGenericOnlyMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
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

                // 4. Brief Dosage Guide (Adult & Child)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.dosageGuideTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 2.dp),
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

                if (showSafetyNotes && (!detail.pregnancyCategory.isNullOrBlank() || !detail.sideEffects.isNullOrBlank() || !detail.contraindications.isNullOrBlank())) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val isBn = strings.language == AppLanguage.BN
                            Text(
                                text = if (isBn) "নিরাপত্তা ও সতর্কতা" else "Safety Notes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!detail.pregnancyCategory.isNullOrBlank()) {
                                Text(
                                    text = "${if (isBn) "গর্ভাবস্থায়" else "Pregnancy"}: ${detail.pregnancyCategory}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!detail.contraindications.isNullOrBlank()) {
                                Text(
                                    text = "${if (isBn) "সতর্কতা / নিষেধাজ্ঞা" else "Precautions / Contraindications"}: ${detail.contraindications}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!detail.sideEffects.isNullOrBlank()) {
                                Text(
                                    text = "${if (isBn) "পার্শ্বপ্রতিক্রিয়া" else "Side effects"}: ${detail.sideEffects}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                }

                if (record.sourceModel.isNotBlank()) {
                    Text(
                        text = "${strings.modelLabelPrefix}${record.sourceModel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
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
