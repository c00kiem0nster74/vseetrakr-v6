package com.example.ember.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ember.EmberUiState
import com.example.ui.components.tvSelectionOutline
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmberSettingsScreen(
    state: EmberUiState,
    onRefreshStatus: () -> Unit,
    onConnectTrakt: () -> Unit,
    onDisconnectTrakt: () -> Unit,
    onRefreshTrakt: () -> Unit,
    onSetAutoScrobbleTrakt: (Boolean) -> Unit,
    onSetAutoPlayOnLaunch: (Boolean) -> Unit,
    onSetLiveTvEnabled: (Boolean) -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onOpenVseeSignIn: () -> Unit,
    onSignOutVsee: () -> Unit,
    modifier: Modifier = Modifier,
    onSetWatchedThreshold: (Float) -> Unit = {},
    onSignInGoogle: (Context) -> Unit = {},
    onStartGoogleDeviceQr: () -> Unit = {},
    onSignOutGoogle: (Context) -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onOpenImportOverlay: () -> Unit = {},
    onSetShowTraktHub: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        onRefreshStatus()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("ember_settings_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 152.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "vSeeTrakr v${BuildConfig.VERSION_NAME} • Google Cloud Sync, Trakt.tv, Watch Threshold, Importer, and vSeeBox Autopilot",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 0. Google Account & Multi-Device Cloud Sync (Optional)
        item {
            SettingsCard(title = "Google Account & Cloud Sync (Optional)") {
                val gUser = state.googleUser
                Text(
                    text = if (gUser != null) {
                        "Signed in as ${gUser.displayName} (${gUser.email})"
                    } else {
                        "Browse offline first, or sign in with your Google account (uses built-in Firebase Sign-In — no Google Cloud OAuth setup needed) to sync watchlists, Home rails, and watch progress across devices."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (gUser != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    if (gUser == null) {
                        Button(
                            onClick = { onSignInGoogle(context) },
                            enabled = !state.isGoogleSigningIn,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_google_signin_button")
                        ) {
                            Icon(Icons.Default.CloudQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isGoogleSigningIn) "Signing in…" else "Sign in with Google")
                        }
                        if (state.isGoogleTvOAuthConfigured) {
                            OutlinedButton(
                                onClick = onStartGoogleDeviceQr,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("settings_google_qr_signin_button")
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("TV QR Sign-In")
                            }
                        }
                    } else {
                        Button(
                            onClick = onSyncCloudNow,
                            enabled = !state.isCloudSyncing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_cloud_sync_button")
                        ) {
                            Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isCloudSyncing) "Syncing…" else "Sync Cloud & Trakt Now")
                        }
                        OutlinedButton(
                            onClick = { onSignOutGoogle(context) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_google_signout_button")
                        ) {
                            Text("Sign Out of Google")
                        }
                    }
                }
            }
        }

        // Watchlist Importer Entry Card (Accessible from both Watchlists & Settings)
        item {
            SettingsCard(title = "Watchlist Importer & Phone QR Transfer") {
                Text(
                    text = "Import watchlists from Trakt.tv, IMDb CSV, Letterboxd CSV, Watch on vSeeBox, or Custom JSON/CSV using a local PIN-protected port 8080 phone upload server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onOpenImportOverlay,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("settings_open_import_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Watchlist Importer")
                }
            }
        }

        // 1. Trakt.tv Integration Card
        item {
            SettingsCard(title = "Trakt.tv Integration") {
                Text(
                    text = if (state.isTraktConnected) {
                        "Connected${state.traktUsername?.let { " as @$it" }.orEmpty()}${if (state.traktIsVip) " (VIP)" else ""}"
                    } else {
                        "Not connected to Trakt.tv"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state.isTraktConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecretStatusChip("TRAKT_CLIENT_ID", state.isTraktConfigured)
                    SecretStatusChip("PKCE (No Secret Needed)", true)
                    SecretStatusChip("TMDB_API_KEY", state.isTmdbConfigured, optional = true)
                    SecretStatusChip("OMDB_API_KEY", state.isOmdbConfigured, optional = true)
                }

                if (!state.isTraktConfigured) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Add TRAKT_CLIENT_ID in the AI Studio Secrets panel (Trakt PKCE apps do not need a client secret), then rebuild and reinstall.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-scrobble on Heat VOD / VOD Ultra launch",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Sends Trakt scrobble start on launch and marks watched automatically once ${(state.watchedThreshold * 100).toInt()}% of runtime has elapsed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoScrobbleTrakt,
                        onCheckedChange = onSetAutoScrobbleTrakt,
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show Full Trakt.tv Hub in Navigation",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Optional — Calendar is always available under Lists → Calendar even when this is off",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.showTraktHub,
                        onCheckedChange = onSetShowTraktHub,
                        modifier = Modifier
                            .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                            .testTag("settings_show_trakt_hub_switch")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Mark as Watched Threshold (Default 90%)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        listOf(0.80f to "80%", 0.85f to "85%", 0.90f to "90% (Default)", 0.95f to "95%").forEach { (value, label) ->
                            val selected = abs(state.watchedThreshold - value) < 0.01f
                            FilterChip(
                                selected = selected,
                                onClick = { onSetWatchedThreshold(value) },
                                label = { Text(label) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                    .testTag("threshold_chip_${(value * 100).toInt()}")
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    if (state.isTraktConnected) {
                        Button(
                            onClick = onRefreshTrakt,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_trakt_sync_button")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Trakt Now")
                        }
                        OutlinedButton(
                            onClick = onDisconnectTrakt,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_trakt_disconnect_button")
                        ) {
                            Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Disconnect Trakt")
                        }
                    } else {
                        Button(
                            onClick = onConnectTrakt,
                            enabled = state.isTraktConfigured,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_trakt_connect_button")
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Connect Trakt.tv")
                        }
                    }
                }
            }
        }

        // 2. VOD & Accessibility Autopilot Card
        item {
            SettingsCard(title = "vSeeBox Playback & Autopilot") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.isAutopilotEnabled) "vSeeTrakr Autopilot: Active" else "vSeeTrakr Autopilot: Off",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (state.isAutopilotEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = if (state.isLiveTvEnabled) {
                                "One unified Autopilot (identical to Watch on vSeeBox) for Heat VOD splash handoff, VOD Ultra title/episode selection, and Live TV channel tuning."
                            } else {
                                "One unified Autopilot (identical to Watch on vSeeBox) for both Heat VOD splash handoff and VOD Ultra title/episode selection."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("settings_accessibility_button")
                    ) {
                        Icon(Icons.Default.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Accessibility Settings")
                    }
                }

                if (state.isAutopilotRestricted && !state.isAutopilotEnabled) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_autopilot_restricted_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Android Restricted Settings Is Blocking Autopilot",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Text(
                                text = "Because this APK was sideloaded on Android 13+, Android TV immediately snaps the Accessibility switch back OFF until restricted settings are allowed. Open App Info → Allow restricted settings (if shown), or unlock once over ADB:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (state.autopilotAdbCommand.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = state.autopilotAdbCommand,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.SansSerif),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenAppInfo,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("settings_app_info_button")
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open App Info")
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Play on Launch",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Start playback automatically instead of stopping on the app's detail screen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoPlayOnLaunch,
                        onCheckedChange = onSetAutoPlayOnLaunch,
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Live TV Guide",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Show the Live TV navigation tab and channel tuner for Heat Live / Live Ultra",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.isLiveTvEnabled,
                        onCheckedChange = onSetLiveTvEnabled,
                        modifier = Modifier
                            .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                            .testTag("settings_live_tv_switch")
                    )
                }

                Text(
                    text = "Detected vSeeBox Apps on this Device",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecretStatusChip("Heat VOD", state.isHeatVodInstalled)
                    SecretStatusChip("VOD Ultra", state.isVodUltraInstalled)
                    if (state.isLiveTvEnabled) {
                        SecretStatusChip("Heat Live", state.isHeatLiveInstalled)
                        SecretStatusChip("Live Ultra", state.isLiveUltraInstalled, optional = true)
                    }
                }
            }
        }

        // 3. Optional Watch on vSeeBox Account Card
        item {
            SettingsCard(title = "Watch on vSeeBox Account (Optional)") {
                Text(
                    text = state.vseeEmail?.let { "Signed in as $it" }
                        ?: "Not signed in — only needed to sync watchonvseebox.com website watchlists.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.vseeEmail != null) {
                    OutlinedButton(
                        onClick = onSignOutVsee,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Sign Out of Watch on vSeeBox")
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenVseeSignIn,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Pair / Sign In to Watch on vSeeBox")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SecretStatusChip(
    label: String,
    active: Boolean,
    optional: Boolean = false
) {
    val bg = when {
        active -> MaterialTheme.colorScheme.primaryContainer
        optional -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val fg = when {
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        optional -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onErrorContainer
    }
    val resolvedStatus = if (active) "Ready" else if (optional) "Optional" else "Missing"
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (active) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "$label: $resolvedStatus",
                style = MaterialTheme.typography.labelSmall,
                color = fg
            )
        }
    }
}
