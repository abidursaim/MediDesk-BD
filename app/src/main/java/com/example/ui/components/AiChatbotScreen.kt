package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartToy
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AiChatMessage
import com.example.data.model.AiGuidedMedicineItem
import com.example.data.model.AiGuidedResponse
import com.example.data.model.AppLanguage
import com.example.data.model.DosageSection
import com.example.data.model.LookupError
import com.example.ui.i18n.LocalStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors

private val CHAT_STARTERS_EN = listOf(
    "Medicine & dose for Dengue fever",
    "Medicines for GERD & acidity",
    "Monas 10 mg alternatives & dose",
    "Acute tonsillitis treatment",
)

private val CHAT_STARTERS_BN = listOf(
    "ডেঙ্গু জ্বরের ওষুধ ও ডোজ",
    "গ্যাস্ট্রিক ও অ্যাসিডিটির ওষুধ",
    "Monas 10 mg এর বিবরণ ও ডোজ",
    "সর্দি-কাশি ও জ্বরের চিকিৎসা",
)

@Composable
fun AiChatbotScreen(
    messages: List<AiChatMessage>,
    isSending: Boolean,
    error: LookupError?,
    activeModelId: String,
    activeProviderName: String = "",
    showPrices: Boolean,
    onSendMessage: (String) -> Unit,
    onRetryLastMessage: () -> Unit,
    onClearChat: () -> Unit,
    onOpenMedicine: (AiGuidedMedicineItem) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    var previousMessageCount by remember { mutableIntStateOf(messages.size) }
    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total == 0 || lastVisible >= total - 2
        }
    }

    LaunchedEffect(messages.size, isSending, error != null) {
        val lastIsNewUserMessage = messages.size > previousMessageCount &&
            messages.lastOrNull()?.isUser == true
        val hasItems = listState.layoutInfo.totalItemsCount > 0
        if (hasItems && (lastIsNewUserMessage || isNearBottom)) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
        previousMessageCount = messages.size
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("ai_chatbot_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Chatbot Subheader
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, semantic.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.chatbotTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val modelSubtitle = listOfNotNull(
                        activeProviderName.takeIf { it.isNotBlank() },
                        activeModelId.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    Text(
                        text = if (modelSubtitle.isNotBlank()) "${strings.chatbotSubtitle} · $modelSubtitle" else strings.chatbotSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (messages.isNotEmpty()) {
                    TextButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("chatbot_new_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.chatbotNewChat)
                    }
                }
            }
        }

        // Conversation History Area
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (messages.isEmpty()) {
                item(key = "welcome_card") {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = strings.chatbotWelcomeTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = strings.chatbotWelcomeBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item(key = "chat_starters") {
                    val starters = if (strings.language == AppLanguage.BN) CHAT_STARTERS_BN else CHAT_STARTERS_EN
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        starters.forEachIndexed { idx, prompt ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, semantic.cardBorder),
                                modifier = Modifier
                                    .clickable { onSendMessage(prompt) }
                                    .testTag("chat_starter_$idx"),
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = messages,
                    key = { it.id },
                ) { msg ->
                    if (msg.isUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                            ) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    } else if (msg.structured != null) {
                        GuidedAiResultCard(
                            response = msg.structured,
                            modelUsed = msg.modelUsed,
                            webGrounded = msg.webGrounded,
                            showPrices = showPrices,
                            onOpenMedicine = onOpenMedicine,
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }

            if (isSending) {
                item(key = "sending_indicator") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = strings.chatbotPreparingResponse,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (error != null) {
                item(key = "error_banner") {
                    ErrorBanner(
                        error = error,
                        onOpenSettings = onOpenSettings,
                        onRetry = onRetryLastMessage,
                    )
                }
            }
        }

        // Composer Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = {
                    Text(
                        text = strings.chatbotInputHint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = semantic.cardBorder,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (draft.isNotBlank() && !isSending) {
                            val toSend = draft.trim()
                            draft = ""
                            onSendMessage(toSend)
                        }
                    },
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chatbot_input"),
            )

            Surface(
                color = if (draft.isNotBlank() && !isSending) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = CircleShape,
            ) {
                IconButton(
                    onClick = {
                        if (draft.isNotBlank() && !isSending) {
                            val toSend = draft.trim()
                            draft = ""
                            onSendMessage(toSend)
                        }
                    },
                    enabled = draft.isNotBlank() && !isSending,
                    modifier = Modifier.testTag("chatbot_send_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = strings.chatbotSend,
                        tint = if (draft.isNotBlank() && !isSending) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

/**
 * Shared structured result renderer used by BOTH "Search via AI" and "AI Chatbot":
 *  - Disease query: 1. Medicine List -> 2. Dosage
 *  - Medicine (brand/generic) query: 1. Medicine List -> 2. Medicine Reasons Brief -> 3. Dosage
 */
@Composable
fun GuidedAiResultCard(
    response: AiGuidedResponse,
    modelUsed: String,
    webGrounded: Boolean,
    showPrices: Boolean,
    onOpenMedicine: (AiGuidedMedicineItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current
    val isMedicineQuery = response.queryType.equals("medicine", ignoreCase = true)

    val normalMeds = response.resolvedNormalMedicines
    val intenseMeds = response.resolvedIntenseMedicines

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("guided_ai_result_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header & Summary
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill(
                        label = strings.badgeLiveAi,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = Icons.Rounded.AutoAwesome,
                    )
                    if (webGrounded) {
                        StatusPill(
                            label = strings.badgeWebVerified,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            icon = Icons.Rounded.Public,
                        )
                    }
                }
                if (response.title.isNotBlank()) {
                    Text(
                        text = response.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (response.summary.isNotBlank()) {
                    Text(
                        text = response.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            var nextStep = 1
            val normalHeading = if (normalMeds.isNotEmpty()) {
                formatSectionHeading(nextStep++, strings.aiNormalMedicineHeading, strings.language)
            } else {
                ""
            }
            val intenseHeading = if (intenseMeds.isNotEmpty()) {
                formatSectionHeading(nextStep++, strings.aiIntenseMedicineHeading, strings.language)
            } else {
                ""
            }
            val reasonsTitle = if (isMedicineQuery && response.reasonsBrief.isNotEmpty()) {
                formatSectionHeading(nextStep++, strings.aiReasonsHeading, strings.language)
            } else {
                ""
            }
            val hasAdultDose = response.adultDose.summary.isNotBlank()
            val hasChildDose = response.childDose.summary.isNotBlank()
            val dosageHeading = if (hasAdultDose || hasChildDose) {
                formatSectionHeading(nextStep++, strings.aiDosageHeading, strings.language)
            } else {
                ""
            }

            // SECTION 1: Normal Medicine Usage (Common Brands)
            if (normalMeds.isNotEmpty()) {
                HorizontalDivider(color = semantic.subtleDivider)
                GuidedMedicineListSection(
                    heading = normalHeading,
                    items = normalMeds,
                    showPrices = showPrices,
                    isIntense = false,
                    onOpenMedicine = onOpenMedicine,
                )
            }

            // SECTION 2: Intense / Strong Medicines (Disease & severe escalation)
            if (intenseMeds.isNotEmpty()) {
                HorizontalDivider(color = semantic.subtleDivider)
                GuidedMedicineListSection(
                    heading = intenseHeading,
                    items = intenseMeds,
                    showPrices = showPrices,
                    isIntense = true,
                    onOpenMedicine = onOpenMedicine,
                )
            }

            // Optional Reasons Brief (when asking about a specific Brand/Generic medicine)
            if (isMedicineQuery && response.reasonsBrief.isNotEmpty()) {
                HorizontalDivider(color = semantic.subtleDivider)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = reasonsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    response.reasonsBrief.forEach { bullet ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Brief Dosage Guide (Last section)
            if (hasAdultDose || hasChildDose) {
                HorizontalDivider(color = semantic.subtleDivider)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = dosageHeading,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val sideBySide = maxWidth >= 500.dp
                        if (sideBySide) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MiniDoseBlock(
                                    title = strings.adultDoseTitle,
                                    dose = response.adultDose,
                                    isPediatric = false,
                                    modifier = Modifier.weight(1f),
                                )
                                MiniDoseBlock(
                                    title = strings.childDoseTitle,
                                    dose = response.childDose,
                                    isPediatric = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MiniDoseBlock(
                                    title = strings.adultDoseTitle,
                                    dose = response.adultDose,
                                    isPediatric = false,
                                )
                                MiniDoseBlock(
                                    title = strings.childDoseTitle,
                                    dose = response.childDose,
                                    isPediatric = true,
                                )
                            }
                        }
                    }
                }
            }

            if (!response.cautionNote.isNullOrBlank()) {
                Surface(
                    color = semantic.cautionBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, semantic.cautionText.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = semantic.cautionText,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = response.cautionNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.cautionText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (modelUsed.isNotBlank()) {
                Text(
                    text = "${strings.modelLabelPrefix}$modelUsed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MiniDoseBlock(
    title: String,
    dose: DosageSection,
    isPediatric: Boolean,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val isCaution = isPediatric && !dose.isAvailable
    Surface(
        color = if (isCaution) semantic.cautionBg else MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (isCaution) semantic.cautionText.copy(alpha = 0.3f) else semantic.cardBorder,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = when {
                        isCaution -> Icons.Rounded.WarningAmber
                        isPediatric -> Icons.Rounded.ChildCare
                        else -> Icons.Rounded.Person
                    },
                    contentDescription = null,
                    tint = if (isCaution) semantic.cautionText else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isCaution) semantic.cautionText else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = dose.summary.ifBlank {
                    if (isPediatric) strings.defaultChildFallback else strings.defaultAdultFallback
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isCaution) semantic.cautionText else MaterialTheme.colorScheme.onSurface,
            )
            if (!dose.timing.isNullOrBlank()) {
                Text(
                    text = "${strings.timingPrefix}${dose.timing}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuidedMedicineListSection(
    heading: String,
    items: List<AiGuidedMedicineItem>,
    showPrices: Boolean,
    isIntense: Boolean,
    onOpenMedicine: (AiGuidedMedicineItem) -> Unit,
) {
    val semantic = LocalMediDeskColors.current
    val strings = LocalStrings.current
    val headingColor = if (isIntense) semantic.cautionText else MaterialTheme.colorScheme.onSurface
    val cardBg = if (isIntense) semantic.cautionBg.copy(alpha = 0.45f) else MaterialTheme.colorScheme.background
    val cardBorder = if (isIntense) semantic.cautionText.copy(alpha = 0.25f) else semantic.cardBorder
    val badgeBg = if (isIntense) semantic.cautionBg else MaterialTheme.colorScheme.primaryContainer
    val badgeIconTint = if (isIntense) semantic.cautionText else MaterialTheme.colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isIntense) Icons.Rounded.WarningAmber else Icons.Rounded.Medication,
                contentDescription = null,
                tint = badgeIconTint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = headingColor,
            )
        }
        items.forEachIndexed { index, item ->
            val displayForm = MedicineBnLocalizer.localizeDosageForm(item.dosageForm, strings.language)
            val displayPrice = item.approxMrpBdt?.let { MedicineBnLocalizer.localizePrice(it, strings.language) }
            val titleText = listOf(item.brandName, item.strength, displayForm)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            val metaText = listOf(item.genericName, item.company)
                .filter { it.isNotBlank() }
                .joinToString(" · ")

            Surface(
                color = cardBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (isIntense) "guided_intense_medicine_$index" else "guided_medicine_$index")
                    .clickable { onOpenMedicine(item) },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isIntense) Icons.Rounded.WarningAmber else Icons.Rounded.Medication,
                                    contentDescription = null,
                                    tint = badgeIconTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (metaText.isNotBlank()) {
                                Text(
                                    text = metaText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(18.dp),
                        )
                    }

                    val validPrice = displayPrice?.takeIf { showPrices && it.isNotBlank() }
                    val validRoleNote = item.roleNote?.takeIf { it.isNotBlank() }
                    if (validPrice != null || validRoleNote != null) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (validPrice != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = validPrice,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = if (strings.language == AppLanguage.EN) {
                                            JetBrainsMonoFamily
                                        } else {
                                            MaterialTheme.typography.labelMedium.fontFamily
                                        },
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            if (validRoleNote != null) {
                                Text(
                                    text = validRoleNote,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isIntense) semantic.cautionText else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val LEADING_STEP_REGEX = Regex("^[0-9০-৯]+\\.\\s*")

private fun formatSectionHeading(step: Int, rawHeading: String, language: AppLanguage): String {
    val cleanTitle = rawHeading.replaceFirst(LEADING_STEP_REGEX, "")
    val formattedStep = if (language == AppLanguage.BN) {
        step.toString().map { ch ->
            if (ch in '0'..'9') ('০' + (ch - '0')) else ch
        }.joinToString("")
    } else {
        step.toString()
    }
    return "$formattedStep. $cleanTitle"
}

