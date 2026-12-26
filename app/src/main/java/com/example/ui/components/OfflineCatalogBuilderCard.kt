package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLanguage
import com.example.data.remote.CatalogBuildProgress
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OfflineCatalogBuilderCard(
    language: AppLanguage,
    roomCatalogCount: Int,
    progress: CatalogBuildProgress,
    crawlAllLetters: Boolean,
    selectedLetters: Set<String>,
    hasPausedBuild: Boolean,
    onSetCrawlAllLetters: (Boolean) -> Unit,
    onToggleLetter: (String) -> Unit,
    onSelectAllLetters: () -> Unit,
    onClearLetters: () -> Unit,
    onStartBuild: () -> Unit,
    onPauseBuild: () -> Unit,
    onResumeBuild: () -> Unit,
    onCancelBuild: () -> Unit,
    modifier: Modifier = Modifier,
    primaryButtonTag: String = "build_catalog_start_button",
) {
    val isBn = language == AppLanguage.BN
    val isPaused = progress.isPaused || (!progress.isRunning && hasPausedBuild)
    val canEditScope = !progress.isRunning

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (roomCatalogCount > 0 && !progress.isRunning) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.Build
                    },
                    contentDescription = if (isBn) "অফলাইন ডেটাবেস বিল্ডার" else "Offline database builder",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) {
                            "অফলাইন ওষুধ ডেটাবেস তৈরি / আপডেট"
                        } else {
                            "Build / Update Offline Database"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isBn) {
                            "ফোন থেকেই সরাসরি পাবলিক সোর্স (MedEx BD) স্ক্যান করে সংরক্ষণ করুন • বর্তমান: ${String.format(Locale.US, "%,d", roomCatalogCount)}টি"
                        } else {
                            "Scan public BD medicine sources directly on-device • Cached: ${String.format(Locale.US, "%,d", roomCatalogCount)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Letter scope picker: All Letters (A-Z) vs Selected Letters
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth(),
            ) {
                SegmentedButton(
                    selected = crawlAllLetters,
                    onClick = { if (canEditScope) onSetCrawlAllLetters(true) },
                    enabled = canEditScope,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("builder_scope_all"),
                ) {
                    Text(
                        text = if (isBn) "সব অক্ষর (A–Z)" else "All Letters (A–Z)",
                        maxLines = 1,
                    )
                }
                SegmentedButton(
                    selected = !crawlAllLetters,
                    onClick = { if (canEditScope) onSetCrawlAllLetters(false) },
                    enabled = canEditScope,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("builder_scope_selected"),
                ) {
                    Text(
                        text = if (isBn) "নির্বাচিত অক্ষর" else "Selected Letters",
                        maxLines = 1,
                    )
                }
            }

            if (!crawlAllLetters) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isBn) {
                                "অক্ষর বেছে নিন (${selectedLetters.size}টি):"
                            } else {
                                "Pick letters (${selectedLetters.size} selected):"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = onSelectAllLetters,
                                enabled = canEditScope,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("builder_letters_select_all"),
                            ) {
                                Text(if (isBn) "সব" else "All")
                            }
                            TextButton(
                                onClick = onClearLetters,
                                enabled = canEditScope && selectedLetters.isNotEmpty(),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("builder_letters_clear"),
                            ) {
                                Text(if (isBn) "মুছুন" else "Clear")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CatalogBuildProgress.ALL_LETTERS.forEach { letter ->
                            val isSelected = selectedLetters.contains(letter)
                            val isCompleted = progress.completedLetters.contains(letter)
                            FilterChip(
                                selected = isSelected,
                                onClick = { if (canEditScope) onToggleLetter(letter) },
                                enabled = canEditScope,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("builder_letter_$letter"),
                                label = {
                                    Text(
                                        text = if (isCompleted) {
                                            "${letter.uppercase(Locale.ROOT)} ✓"
                                        } else {
                                            letter.uppercase(Locale.ROOT)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Live progress indicator & counter
            if (progress.isRunning || isPaused || progress.finished || progress.savedCount > 0 || !progress.errorMessage.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (progress.isRunning && progress.pagesScanned == 0 && progress.savedCount == 0) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("builder_progress_bar"),
                        )
                    } else if (progress.isRunning || isPaused || progress.finished) {
                        LinearProgressIndicator(
                            progress = { if (progress.finished) 1f else progress.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("builder_progress_bar"),
                        )
                    }

                    Text(
                        text = progress.counterLabel,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("builder_live_counter"),
                    )

                    if (progress.statusMessage.isNotBlank()) {
                        Text(
                            text = progress.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    progress.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            // Action controls
            when {
                progress.isRunning -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onPauseBuild,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("build_catalog_pause_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "বিরতি" else "Pause")
                        }
                        TextButton(
                            onClick = onCancelBuild,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("build_catalog_cancel_button"),
                        ) {
                            Text(
                                text = if (isBn) "বাতিল" else "Cancel",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                isPaused -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onResumeBuild,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("build_catalog_resume_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "পুনরায় শুরু" else "Resume")
                        }
                        TextButton(
                            onClick = onCancelBuild,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("build_catalog_cancel_button"),
                        ) {
                            Text(
                                text = if (isBn) "বাতিল" else "Cancel",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                else -> {
                    Button(
                        onClick = onStartBuild,
                        enabled = crawlAllLetters || selectedLetters.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(primaryButtonTag),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) {
                                "অফলাইন ডেটাবেস তৈরি / আপডেট করুন"
                            } else {
                                "Build / Update Offline Database"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
