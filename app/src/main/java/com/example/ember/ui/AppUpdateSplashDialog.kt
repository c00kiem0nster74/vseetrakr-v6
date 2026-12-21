package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.remote.GitHubReleaseInfo
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Splash dialog displayed on startup when a newer GitHub Release is available for `c00kiem0nster74/vseetrakr`.
 *
 * - Prompt copy: `"Update Available: vX.Y. Download now?"`
 * - Primary actions: `"Yes, Update Now"` and `"No"`
 * - Live download progress bar (`LinearProgressIndicator`) while streaming APK to `cacheDir/updates/app-vseetrakr.apk`
 * - Launches Android `FileProvider` / `PackageInstaller` upon completion, with retry action if permissions needed
 */
@Composable
fun AppUpdateSplashDialog(
    release: GitHubReleaseInfo,
    isDownloading: Boolean,
    downloadProgress: Float,
    downloadedBytes: Long,
    totalBytes: Long,
    downloadedApkPath: String?,
    errorMessage: String?,
    onConfirmUpdate: () -> Unit,
    onRetryInstall: () -> Unit,
    onDismiss: () -> Unit,
    isInstallConflict: Boolean = false,
    backupExportedPath: String? = null,
    onCleanReinstall: (() -> Unit)? = null,
    isInstalling: Boolean = false,
    statusMessage: String? = null
) {
    val promptTitle = "Update Available: ${release.displayVersion}. Download now?"
    val primaryActionFocusRequester = remember { FocusRequester() }
    val isBusy = isDownloading || isInstalling

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = "App update available",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = promptTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("app_update_title")
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_update_dialog")
            ) {
                Text(
                    text = "A new version of vSeeTrakr is available. Would you like to update now?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("app_update_prompt_message")
                )
                Text(
                    text = "Installed: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})  →  New: ${release.displayVersion} (build ${release.remoteVersionCode})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (release.releaseNotes.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = release.releaseNotes.take(280),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (isDownloading) {
                    val pct = (downloadProgress * 100f).roundToInt().coerceIn(0, 100)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading ${release.apkAssetName.ifBlank { "app-vseetrakr.apk" }}…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = formatProgressLabel(downloadedBytes, totalBytes, pct),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("app_update_progress_label")
                            )
                        }
                        if (totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .testTag("app_update_progress_bar")
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .testTag("app_update_progress_bar")
                            )
                        }
                    }
                } else if (isInstalling) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = statusMessage?.takeIf { it.isNotBlank() } ?: "Verifying update package…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("app_update_installing_status")
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .testTag("app_update_installing_progress")
                        )
                    }
                } else if (!downloadedApkPath.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val backupNote = if (!backupExportedPath.isNullOrBlank()) {
                            " Settings, profiles, watchlists, and Trakt tokens are backed up to Downloads/vSeeTrakr_Backup."
                        } else ""
                        val readyText = statusMessage?.takeIf { it.isNotBlank() }
                            ?: "APK ready to install. If Android reports a package conflict, select \"Conflict / Clean Reinstall\" below.$backupNote"
                        Text(
                            text = readyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("app_update_error_text")
                    )
                }

                if (onCleanReinstall != null && (!downloadedApkPath.isNullOrBlank() || isInstallConflict) && !isBusy) {
                    OutlinedButton(
                        onClick = onCleanReinstall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("app_update_clean_reinstall_button")
                    ) {
                        Text(
                            text = if (isInstallConflict) "Conflict / Clean Reinstall (Uninstall Old & Restore Settings)" else "Conflict / Clean Reinstall",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            LaunchedEffect(isBusy, downloadedApkPath) {
                if (!isBusy) {
                    primaryActionFocusRequester.safeRequestFocusAfterFrame()
                }
            }
            if (!downloadedApkPath.isNullOrBlank() && !isDownloading) {
                Button(
                    onClick = onRetryInstall,
                    enabled = !isInstalling,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .focusRequester(primaryActionFocusRequester)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("app_update_install_button")
                ) {
                    Text(if (isInstalling) "Launching Installer…" else "Install Update")
                }
            } else {
                Button(
                    onClick = onConfirmUpdate,
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .focusRequester(primaryActionFocusRequester)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("app_update_confirm_button")
                ) {
                    Text(
                        when {
                            isDownloading -> "Downloading…"
                            isInstalling -> "Launching Installer…"
                            else -> "Yes, Update Now"
                        }
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("app_update_dismiss_button")
            ) {
                Text(if (isBusy) "Cancel" else "No")
            }
        }
    )
}

private fun formatProgressLabel(downloadedBytes: Long, totalBytes: Long, pct: Int): String {
    val mbDown = downloadedBytes / (1024.0 * 1024.0)
    return if (totalBytes > 0L) {
        val mbTotal = totalBytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%d%% (%.1f / %.1f MB)", pct, mbDown, mbTotal)
    } else {
        String.format(Locale.US, "%.1f MB", mbDown)
    }
}
