package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLanguage
import com.example.data.model.CompanySummary
import com.example.data.model.VariantSuggestion
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.LocalMediDeskColors
import com.example.ui.viewmodel.CompanyBrowseUiState
import java.text.NumberFormat
import java.util.Locale

@Composable
fun CompanySearchAndBrowseView(
    state: CompanyBrowseUiState,
    showPrices: Boolean,
    onSelectCompany: (CompanySummary) -> Unit,
    onClearSelectedCompany: () -> Unit,
    onMedicineFilterChange: (String) -> Unit,
    onSelectDosageForm: (String?) -> Unit,
    onToggleSortByGeneric: () -> Unit,
    onShowMoreCompanies: () -> Unit,
    onShowAllCompanies: () -> Unit,
    onLoadMoreMedicines: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val numFmt = remember(strings.language) {
        val locale = if (strings.language == AppLanguage.BN) {
            Locale.forLanguageTag("bn-BD")
        } else {
            Locale.US
        }
        NumberFormat.getIntegerInstance(locale)
    }

    val selectedCompany = state.selectedCompany
    if (selectedCompany == null) {
        CompanyDirectorySection(
            state = state,
            numFmt = numFmt,
            onSelectCompany = onSelectCompany,
            onShowMoreCompanies = onShowMoreCompanies,
            onShowAllCompanies = onShowAllCompanies,
            modifier = modifier,
        )
    } else {
        SelectedCompanyMedicinesSection(
            company = selectedCompany,
            state = state,
            showPrices = showPrices,
            numFmt = numFmt,
            onClearSelectedCompany = onClearSelectedCompany,
            onMedicineFilterChange = onMedicineFilterChange,
            onSelectDosageForm = onSelectDosageForm,
            onToggleSortByGeneric = onToggleSortByGeneric,
            onLoadMoreMedicines = onLoadMoreMedicines,
            onSelectVariant = onSelectVariant,
            modifier = modifier,
        )
    }
}

@Composable
private fun CompanyDirectorySection(
    state: CompanyBrowseUiState,
    numFmt: NumberFormat,
    onSelectCompany: (CompanySummary) -> Unit,
    onShowMoreCompanies: () -> Unit,
    onShowAllCompanies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val displayedCompanies = remember(state.companies, state.visibleCompanyLimit) {
        state.companies.take(state.visibleCompanyLimit)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.companyDirectoryTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = strings.companyDirectorySubtitle(displayedCompanies.size, state.companies.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(
                label = strings.badgeOfflineIndex,
                containerColor = semantic.cachedBg,
                contentColor = semantic.cachedText,
                icon = Icons.Rounded.OfflinePin,
            )
        }

        if (state.isLoadingCompanies && state.companies.isEmpty()) {
            VariantSkeletonList()
        } else if (state.companies.isEmpty()) {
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
                        text = strings.companyNoResultsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.companyNoResultsHint,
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
                    displayedCompanies.forEachIndexed { index, company ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCompany(company) }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("company_card_$index"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val avatarPalette = when (company.companyId % 3) {
                                0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                1 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                            }
                            val monogram = remember(company.name) {
                                company.name
                                    .split(Regex("""\s+"""))
                                    .filter { it.isNotBlank() && it.first().isLetterOrDigit() }
                                    .take(2)
                                    .map { it.first().uppercaseChar() }
                                    .joinToString("")
                                    .ifEmpty { "MD" }
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(avatarPalette.first),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = monogram,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = avatarPalette.second,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = company.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = strings.companyStatsFormat(
                                        company.brandCount,
                                        company.genericCount,
                                    ).let {
                                        if (strings.language == AppLanguage.BN) {
                                            "${numFmt.format(company.brandCount)} টি ওষুধ • ${numFmt.format(company.genericCount)} টি জেনেরিক"
                                        } else {
                                            "${numFmt.format(company.brandCount)} medicines • ${numFmt.format(company.genericCount)} generics"
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = company.name,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (index < displayedCompanies.lastIndex) {
                            HorizontalDivider(
                                color = semantic.subtleDivider,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }

            if (displayedCompanies.size < state.companies.size) {
                val remaining = state.companies.size - displayedCompanies.size
                val nextBatch = minOf(40, remaining)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onShowMoreCompanies,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("show_more_companies_button"),
                    ) {
                        Text(strings.showMoreAlternatives(nextBatch))
                    }
                    if (remaining > 40) {
                        Button(
                            onClick = onShowAllCompanies,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.testTag("show_all_companies_button"),
                        ) {
                            Text(strings.showAllAlternatives(state.companies.size))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedCompanyMedicinesSection(
    company: CompanySummary,
    state: CompanyBrowseUiState,
    showPrices: Boolean,
    numFmt: NumberFormat,
    onClearSelectedCompany: () -> Unit,
    onMedicineFilterChange: (String) -> Unit,
    onSelectDosageForm: (String?) -> Unit,
    onToggleSortByGeneric: () -> Unit,
    onLoadMoreMedicines: () -> Unit,
    onSelectVariant: (VariantSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Selected Company Hero Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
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
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Business,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = strings.badgeOfflineIndex,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onClearSelectedCompany,
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("company_change_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = strings.companyChangeAction,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Text(
                    text = company.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.testTag("selected_company_heading"),
                )

                Text(
                    text = if (strings.language == AppLanguage.BN) {
                        "${numFmt.format(company.brandCount)} টি ওষুধ • ${numFmt.format(company.genericCount)} টি জেনেরিক"
                    } else {
                        "${numFmt.format(company.brandCount)} medicines • ${numFmt.format(company.genericCount)} generics"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        }

        // Inner Filter Search Input
        OutlinedTextField(
            value = state.medicineFilter,
            onValueChange = onMedicineFilterChange,
            placeholder = {
                Text(
                    text = strings.companyFilterMedicinesPlaceholder,
                    style = MaterialTheme.typography.bodyMedium,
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
                if (state.medicineFilter.isNotEmpty()) {
                    IconButton(
                        onClick = { onMedicineFilterChange("") },
                        modifier = Modifier.testTag("company_medicine_filter_clear"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = strings.actionClear,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = semantic.cardBorder,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onMedicineFilterChange(state.medicineFilter) }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("company_medicine_filter_input"),
        )

        // Sort + Dosage Form Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = state.sortByGeneric,
                onClick = onToggleSortByGeneric,
                shape = RoundedCornerShape(999.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = if (state.sortByGeneric) strings.companySortByGeneric else strings.companySortByBrand,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondary,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = state.sortByGeneric,
                    borderColor = semantic.cardBorder,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("company_sort_toggle"),
            )

            FilterChip(
                selected = state.selectedDosageForm == null,
                onClick = { onSelectDosageForm(null) },
                shape = RoundedCornerShape(999.dp),
                label = {
                    Text(
                        text = strings.companyFilterFormAll,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = state.selectedDosageForm == null,
                    borderColor = semantic.cardBorder,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("company_form_chip_all"),
            )

            state.dosageForms.forEach { form ->
                val selected = state.selectedDosageForm == form
                val localizedForm = MedicineBnLocalizer.localizeDosageForm(form, strings.language)
                val sanitized = remember(form) {
                    form.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectDosageForm(form) },
                    shape = RoundedCornerShape(999.dp),
                    label = {
                        Text(
                            text = localizedForm,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = semantic.cardBorder,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("company_form_chip_$sanitized"),
                )
            }
        }

        // Count Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = strings.companyShowingCountFormat(state.medicines.size, state.totalMedicines),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Medicine Results List
        if (state.isLoadingMedicines) {
            VariantSkeletonList()
        } else if (state.medicines.isEmpty()) {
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
                        text = strings.companyNoMedicinesTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = strings.companyNoMedicinesHint,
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
                    state.medicines.forEachIndexed { index, variant ->
                        VariantRow(
                            variant = variant,
                            sortByGeneric = false,
                            showPrices = showPrices,
                            onClick = { onSelectVariant(variant) },
                            index = index,
                            testTagPrefix = "company_medicine_card",
                        )
                        if (index < state.medicines.lastIndex) {
                            HorizontalDivider(
                                color = semantic.subtleDivider,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }

            if (state.medicines.size < state.totalMedicines) {
                val nextCount = minOf(40, state.totalMedicines - state.medicines.size)
                OutlinedButton(
                    onClick = onLoadMoreMedicines,
                    enabled = !state.isLoadingMoreMedicines,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_load_more_button"),
                ) {
                    if (state.isLoadingMoreMedicines) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = strings.companyLoadMoreFormat(nextCount),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
