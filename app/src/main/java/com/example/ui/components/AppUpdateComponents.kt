package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateInfo
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.UpdateConflictReason
import com.example.data.remote.AppUpdaterClient
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalMediDeskColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InAppUpdateBanner(
    updateInfo: AppUpdateInfo,
    downloadState: AppUpdateDownloadState,
    onStartDownload: (ReleaseApkAsset?) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (String) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current

    val isConflict = downloadState is AppUpdateDownloadState.ConflictDetected
    val isError = downloadState is AppUpdateDownloadState.Error
    val containerColor = when {
        isConflict -> semantic.cautionBg
        isError -> semantic.errorBg
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        isConflict -> semantic.cautionText.copy(alpha = 0.35f)
        isError -> semantic.errorBorder
        else -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp,
        shadowElevation = if (semantic.isDark) 0.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_update_banner"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val badgeBrush = when {
                    isConflict -> Brush.linearGradient(
                        listOf(semantic.cautionText.copy(alpha = 0.2f), semantic.cautionText.copy(alpha = 0.12f)),
                    )
                    isError -> Brush.linearGradient(
                        listOf(semantic.errorText.copy(alpha = 0.2f), semantic.errorText.copy(alpha = 0.12f)),
                    )
                    else -> Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary),
                    )
                }
                val iconTint = when {
                    isConflict -> semantic.cautionText
                    isError -> semantic.errorText
                    else -> Color.White
                }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(badgeBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (downloadState) {
                            is AppUpdateDownloadState.ConflictDetected -> Icons.Rounded.WarningAmber
                            is AppUpdateDownloadState.Error -> Icons.Rounded.ErrorOutline
                            is AppUpdateDownloadState.ReadyToInstall -> Icons.Rounded.InstallMobile
                            is AppUpdateDownloadState.PermissionRequired -> Icons.Rounded.Security
                            is AppUpdateDownloadState.Verifying -> Icons.Rounded.VerifiedUser
                            else -> Icons.Rounded.SystemUpdate
                        },
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (downloadState) {
                            is AppUpdateDownloadState.ReadyToInstall -> strings.updateReadyTitle
                            is AppUpdateDownloadState.PermissionRequired -> strings.updatePermissionTitle
                            is AppUpdateDownloadState.ConflictDetected -> strings.updateConflictTitle
                            is AppUpdateDownloadState.Verifying -> strings.updateVerifying
                            is AppUpdateDownloadState.Downloading -> {
                                val pct = downloadState.progress?.let { (it * 100).toInt() }
                                if (pct != null) strings.updateDownloading(pct) else strings.updateDownloadingIndeterminate
                            }
                            else -> strings.updateAvailableTitle(updateInfo.latestTag)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isConflict -> semantic.cautionText
                            isError -> semantic.errorText
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    val subtitle = when (downloadState) {
                        is AppUpdateDownloadState.Downloading -> {
                            val read = AppUpdaterClient.formatBytes(downloadState.bytesDownloaded)
                            if (downloadState.totalBytes > 0L) {
                                "$read / ${AppUpdaterClient.formatBytes(downloadState.totalBytes)}"
                            } else {
                                read
                            }
                        }
                        is AppUpdateDownloadState.ReadyToInstall -> buildString {
                            append("v${updateInfo.currentVersion} → v${downloadState.versionName}")
                            if (downloadState.sha256Verified == true) {
                                append(" · ${strings.updateVerifiedSha256}")
                            }
                        }
                        is AppUpdateDownloadState.Error -> downloadState.message
                        else -> buildString {
                            append("v${updateInfo.currentVersion} → ${updateInfo.latestTag}")
                            if (updateInfo.selectedAssetSizeBytes > 0L) {
                                append(" · ${AppUpdaterClient.formatBytes(updateInfo.selectedAssetSizeBytes)}")
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = if (downloadState is AppUpdateDownloadState.Downloading) onCancelDownload else onDismiss,
                    modifier = Modifier.testTag("update_banner_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = strings.settingsClose,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = downloadState is AppUpdateDownloadState.Downloading ||
                    downloadState is AppUpdateDownloadState.Verifying,
            ) {
                when (downloadState) {
                    is AppUpdateDownloadState.Downloading -> {
                        if (downloadState.progress != null) {
                            LinearProgressIndicator(
                                progress = { downloadState.progress },
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                color = MaterialTheme.colorScheme.secondary,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("update_download_progress"),
                            )
                        } else {
                            LinearProgressIndicator(
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                color = MaterialTheme.colorScheme.secondary,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("update_download_progress"),
                            )
                        }
                    }
                    is AppUpdateDownloadState.Verifying -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = strings.updateVerifying,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    else -> Unit
                }
            }

            if (downloadState !is AppUpdateDownloadState.Downloading &&
                downloadState !is AppUpdateDownloadState.Verifying
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    when (downloadState) {
                        is AppUpdateDownloadState.Idle -> {
                            Button(
                                onClick = {
                                    if (updateInfo.isDirectApk) {
                                        onStartDownload(null)
                                    } else {
                                        onOpenReleasePage(updateInfo.htmlUrl.ifBlank { updateInfo.downloadUrl })
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                                modifier = Modifier.testTag("update_download_install_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.updateDownloadInstall)
                            }
                            if (updateInfo.htmlUrl.isNotBlank()) {
                                TextButton(
                                    onClick = { onOpenReleasePage(updateInfo.htmlUrl) },
                                    modifier = Modifier.testTag("update_open_release_button"),
                                ) {
                                    Text(strings.updateOpenReleasePage)
                                }
                            }
                        }

                        is AppUpdateDownloadState.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallApk(downloadState.apkFilePath) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier.testTag("update_install_now_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.InstallMobile,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.updateInstallNow)
                            }
                        }

                        is AppUpdateDownloadState.PermissionRequired -> {
                            Button(
                                onClick = onOpenInstallPermissionSettings,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("update_grant_permission_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.updateOpenSettings)
                            }
                        }

                        is AppUpdateDownloadState.Error -> {
                            Button(
                                onClick = { onStartDownload(null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("update_retry_download_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.updateRetryDownload)
                            }
                            if (downloadState.releaseUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onOpenReleasePage(downloadState.releaseUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(strings.updateOpenReleasePage)
                                }
                            }
                        }

                        is AppUpdateDownloadState.ConflictDetected -> {
                            if (downloadState.alternateAsset != null) {
                                Button(
                                    onClick = { onStartDownload(downloadState.alternateAsset) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("update_try_alternate_button"),
                                ) {
                                    Text(strings.updateTryOtherApk(downloadState.alternateAsset.name))
                                }
                            }
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
fun AppUpdateConflictDialog(
    conflict: AppUpdateDownloadState.ConflictDetected,
    onTryAlternateAsset: (ReleaseApkAsset) -> Unit,
    onUninstallCurrent: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val semantic = LocalMediDeskColors.current

    val message = when (conflict.reason) {
        UpdateConflictReason.SIGNATURE_MISMATCH ->
            strings.updateConflictSignatureBody(conflict.installedSigShort, conflict.incomingSigShort)
        UpdateConflictReason.PACKAGE_NAME_MISMATCH ->
            strings.updateConflictPackageBody(conflict.installedVersion, conflict.incomingVersion)
        UpdateConflictReason.VERSION_DOWNGRADE ->
            strings.updateConflictDowngradeBody(conflict.installedVersion, conflict.incomingVersion)
        UpdateConflictReason.INVALID_APK -> strings.updateConflictInvalidApkBody
        UpdateConflictReason.CHECKSUM_MISMATCH -> strings.updateConflictChecksumBody
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, semantic.cautionText.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(horizontal = 20.dp)
                .testTag("update_conflict_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(semantic.cautionBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = semantic.cautionText,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.updateConflictTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = conflict.assetName,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, semantic.subtleDivider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Installed: ${conflict.installedSigShort}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Incoming:  ${conflict.incomingSigShort}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = semantic.cautionText,
                        )
                    }
                }

                if (conflict.reason == UpdateConflictReason.SIGNATURE_MISMATCH) {
                    Text(
                        text = strings.updateConflictBackupTip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(color = semantic.subtleDivider)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (conflict.alternateAsset != null) {
                        Button(
                            onClick = { onTryAlternateAsset(conflict.alternateAsset) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("conflict_try_alternate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.updateTryOtherApk(conflict.alternateAsset.name))
                        }
                    }

                    if (conflict.reason == UpdateConflictReason.SIGNATURE_MISMATCH ||
                        conflict.reason == UpdateConflictReason.PACKAGE_NAME_MISMATCH
                    ) {
                        OutlinedButton(
                            onClick = onUninstallCurrent,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, semantic.errorBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.errorText),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("conflict_uninstall_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.updateUninstallCurrent)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (conflict.releaseUrl.isNotBlank()) {
                            TextButton(
                                onClick = { onOpenReleasePage(conflict.releaseUrl) },
                                modifier = Modifier.testTag("conflict_release_page_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.updateOpenReleasePage)
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("conflict_close_button"),
                        ) {
                            Text(strings.settingsClose)
                        }
                    }
                }
            }
        }
    }
}
