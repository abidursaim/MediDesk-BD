package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppLanguage
import com.example.data.remote.CatalogBuildProgress
import com.example.ui.theme.LocalMediDeskColors

@Composable
fun WelcomeScreen(
    language: AppLanguage,
    roomCatalogCount: Int,
    catalogBuildProgress: CatalogBuildProgress,
    crawlAllLetters: Boolean,
    selectedCrawlLetters: Set<String>,
    hasPausedCatalogBuild: Boolean,
    onToggleLanguage: () -> Unit,
    onSetCrawlAllLetters: (Boolean) -> Unit,
    onToggleCrawlLetter: (String) -> Unit,
    onSelectAllCrawlLetters: () -> Unit,
    onClearCrawlLetters: () -> Unit,
    onStartBuildCatalog: () -> Unit,
    onPauseBuildCatalog: () -> Unit,
    onResumeBuildCatalog: () -> Unit,
    onCancelBuildCatalog: () -> Unit,
    onContinueToApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val isBn = language == AppLanguage.BN
    val hasCatalogData = roomCatalogCount > 0 || catalogBuildProgress.finished || catalogBuildProgress.savedCount > 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(semantic.heroStart, semantic.heroEnd),
                ),
            )
            .drawBehind {
                drawCircle(
                    color = semantic.heroAccent.copy(alpha = 0.16f),
                    radius = size.maxDimension * 0.42f,
                    center = Offset(size.width * 0.90f, size.height * 0.08f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = size.maxDimension * 0.36f,
                    center = Offset(size.width * 0.08f, size.height * 0.86f),
                )
            }
            .testTag("welcome_screen"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar with language switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onToggleLanguage,
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("welcome_language_toggle"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    ) {
                        Text(
                            text = if (isBn) "English" else "বাংলা",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Brand emblem
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color.White,
                    shadowElevation = 10.dp,
                    modifier = Modifier.size(86.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "MediDesk logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(26.dp)),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isBn) "MediDesk-এ স্বাগতম" else "Welcome to MediDesk",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("welcome_title"),
                    )
                    Text(
                        text = if (isBn) {
                            "কোনো পুরোনো বিল্ট-ইন ডেটা নেই। সরাসরি আপনার ফোন থেকেই সর্বশেষ বাংলাদেশি ওষুধের ডেটাবেস তৈরি করুন বা লাইভ সার্চ করুন।"
                        } else {
                            "100% self-contained. Build your own offline Bangladeshi medicine database directly from live public sources—or search live right away."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                // Highlights strip
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.Verified,
                            accent = semantic.heroAccent,
                            title = if (isBn) "সরাসরি লাইভ মূল্য" else "Always Up-to-Date Prices",
                            subtitle = if (isBn) {
                                "MedEx BD ও অন্যান্য পাবলিক সোর্স থেকে সরাসরি সর্বশেষ BDT মূল্য আনে।"
                            } else {
                                "Pulls live BDT retail prices directly from public Bangladeshi pharmacy sources."
                            },
                        )
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.OfflinePin,
                            accent = semantic.heroAccent,
                            title = if (isBn) "অফলাইনে দ্রুত সার্চ" else "Fast Offline Lookup",
                            subtitle = if (isBn) {
                                "একবার সংরক্ষিত হলে ইন্টারনেট ছাড়াই কাউন্টারে দ্রুত (<50ms) খুঁজুন।"
                            } else {
                                "Instant counter search (<50ms) once cached—zero background polling."
                            },
                        )
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.SwapHoriz,
                            accent = semantic.heroAccent,
                            title = if (isBn) "বিকল্প ব্র্যান্ড তুলনা" else "Alternative Brands",
                            subtitle = if (isBn) {
                                "একই জেনেরিকের বিকল্প ব্র্যান্ড ও সর্বনিম্ন মূল্য সহজেই তুলনা করুন।"
                            } else {
                                "Compare same-generic brands sorted by lowest unit price and pull full lists online."
                            },
                        )
                    }
                }

                // Elevated Setup Action Card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("welcome_setup_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OfflineCatalogBuilderCard(
                            language = language,
                            roomCatalogCount = roomCatalogCount,
                            progress = catalogBuildProgress,
                            crawlAllLetters = crawlAllLetters,
                            selectedLetters = selectedCrawlLetters,
                            hasPausedBuild = hasPausedCatalogBuild,
                            onSetCrawlAllLetters = onSetCrawlAllLetters,
                            onToggleLetter = onToggleCrawlLetter,
                            onSelectAllLetters = onSelectAllCrawlLetters,
                            onClearLetters = onClearCrawlLetters,
                            onStartBuild = onStartBuildCatalog,
                            onPauseBuild = onPauseBuildCatalog,
                            onResumeBuild = onResumeBuildCatalog,
                            onCancelBuild = onCancelBuildCatalog,
                            primaryButtonTag = "welcome_download_button",
                        )

                        if (hasCatalogData) {
                            Button(
                                onClick = onContinueToApp,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("welcome_start_button"),
                            ) {
                                Text(
                                    text = if (isBn) "MediDesk শুরু করুন" else "Start Using MediDesk",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            TextButton(
                                onClick = onContinueToApp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("welcome_skip_button"),
                            ) {
                                Text(
                                    text = if (isBn) "এখন বাদ দিন (লাইভ সার্চ ব্যবহার করুন)" else "Skip for now (use live search)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isBn) {
                        "শুধুমাত্র ফার্মেসি রেফারেন্সের জন্য। রোগীর চিকিৎসার ক্ষেত্রে চিকিৎসকের পরামর্শ নিন।"
                    } else {
                        "For pharmacy reference only. Always verify clinical decisions with a physician."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun WelcomeFeatureRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.80f),
            )
        }
    }
}
