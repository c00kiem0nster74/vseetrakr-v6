package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.R
import com.example.auth.signOutUser
import com.example.autopilot.AutopilotJob
import com.example.data.remote.AppUpdateInfo
import com.example.model.HouseholdProfile
import com.example.model.UserAccount
import com.example.model.UserWatchlist
import com.example.model.VodAppTarget
import com.example.model.VodLaunchMode
import com.example.ui.TraktPairingUi
import com.example.ui.UpdateCheckUiState
import com.example.ui.WatchlistImportUiState
import com.example.ui.components.TraktPairingDialog
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import android.provider.OpenableColumns
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilesSettingsScreen(
    userAccount: UserAccount?,
    profiles: List<HouseholdProfile>,
    activeProfileId: String,
    watchlists: List<UserWatchlist>,
    isTraktConnected: Boolean,
    traktPairing: TraktPairingUi,
    darkModeEnabled: Boolean,
    tvPreviewLandscape: Boolean,
    vodLaunchMode: VodLaunchMode,
    autoPlayOnLaunch: Boolean,
    tvReceiverEnabled: Boolean,
    isAutopilotServiceEnabled: Boolean,
    activeAutopilotJob: AutopilotJob?,
    pendingSyncCount: Int,
    isTmdbConfigured: Boolean,
    isTraktConfigured: Boolean,
    isOmdbConfigured: Boolean,
    updateFeedUrl: String,
    lastUpdateCheckMs: Long,
    updateCheckState: UpdateCheckUiState,
    importState: WatchlistImportUiState,
    onSwitchProfile: (String) -> Unit,
    onCreateProfile: (name: String, colorHex: String, kidFriendly: Boolean, genres: List<String>) -> Unit,
    onStartTraktPairing: () -> Unit,
    onCancelTraktPairing: () -> Unit,
    onDisconnectTrakt: () -> Unit,
    onStartTraktWatchlistImport: () -> Unit,
    onStartFileWatchlistImport: (sourceLabel: String, fileName: String, rawText: String) -> Unit,
    onConfirmWatchlistImport: (targetWatchlistId: String?) -> Unit,
    onDismissWatchlistImport: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleTvPreviewLandscape: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSelectPreferredVodApp: (VodAppTarget) -> Unit,
    onSelectVodLaunchMode: (VodLaunchMode) -> Unit,
    onToggleAutoPlayOnLaunch: (Boolean) -> Unit,
    onToggleTvReceiverMode: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCancelAutopilot: () -> Unit,
    onCheckNewEpisodesNow: () -> Unit,
    onSaveUpdateFeedUrl: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onConfirmOpenUpdate: (String) -> Unit,
    onDismissUpdateDialog: () -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var showCreateProfile by remember { mutableStateOf(false) }
    var showConfigureUpdateSource by remember { mutableStateOf(false) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var pendingFileSource by remember { mutableStateOf("CSV") }

    val profileWatchlists = remember(watchlists, activeProfileId) {
        watchlists.filter { it.profileId == activeProfileId }.ifEmpty { watchlists }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "import.csv"
            val rawText = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.getOrDefault("")
            onStartFileWatchlistImport(pendingFileSource, fileName, rawText)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    TraktPairingDialog(pairing = traktPairing, onCancel = onCancelTraktPairing)

    WatchlistImportDialog(
        state = importState,
        watchlists = profileWatchlists,
        onConfirmImport = onConfirmWatchlistImport,
        onDismiss = onDismissWatchlistImport
    )

    if (showCreateProfile) {
        CreateProfileDialog(
            onCreate = { name, kid, genres ->
                onCreateProfile(name, "#00E5FF", kid, genres)
                showCreateProfile = false
            },
            onDismiss = { showCreateProfile = false }
        )
    }

    if (showConfigureUpdateSource) {
        ConfigureUpdateSourceDialog(
            currentUrl = updateFeedUrl,
            onSave = { updated ->
                onSaveUpdateFeedUrl(updated)
                showConfigureUpdateSource = false
            },
            onDismiss = { showConfigureUpdateSource = false }
        )
    }

    (updateCheckState as? UpdateCheckUiState.UpdateAvailable)?.let { available ->
        UpdatePermissionDialog(
            info = available.info,
            onConfirmAllow = { onConfirmOpenUpdate(available.info.downloadUrl) },
            onDecline = onDismissUpdateDialog
        )
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text(stringResource(R.string.disconnect_google_account)) },
            text = {
                Text(
                    text = "You will remain signed in automatically unless you disconnect. Disconnecting signs this device out of Google sync, while your profiles, watchlists, Home lists, ratings, and watch history stay safely stored in your Google account for all linked devices.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        signOutUser(credentialManager, scope)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("confirm_disconnect_google_button")
                ) {
                    Text("Disconnect")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisconnectConfirm = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Stay Signed In")
                }
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Household Profiles & Sync", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Signed in as ${userAccount?.displayName ?: "Viewer"} • Stays signed in & syncs across all linked devices",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Household Multi-Profile Switcher
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Active Household Profile", style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(
                            onClick = { showCreateProfile = true },
                            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Profile")
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        profiles.forEach { prof ->
                            val selected = prof.id == activeProfileId
                            val profInteraction = remember { MutableInteractionSource() }
                            val isProfFocused by profInteraction.collectIsFocusedAsState()
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = MaterialTheme.shapes.medium
                                    )
                                    .tvFocusBorderOverlay(
                                        focused = isProfFocused,
                                        selected = selected,
                                        shape = MaterialTheme.shapes.medium
                                    )
                                    .clickable(
                                        interactionSource = profInteraction,
                                        indication = LocalIndication.current
                                    ) { onSwitchProfile(prof.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = prof.name.take(1).uppercase(),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    Column {
                                        Text(prof.name, style = MaterialTheme.typography.titleMedium)
                                        if (prof.kidFriendly) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.ChildCare, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("Kids Safe", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Trakt VIP Integration
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Trakt VIP & 90% Auto-Scrobble", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = if (isTraktConnected) {
                            "Connected ✓ — Shows & movies automatically scrobble to Trakt at 90% runtime."
                        } else if (!isTraktConfigured) {
                            "Add TRAKT_CLIENT_ID in the AI Studio Secrets panel (no Trakt client secret needed) to enable QR pairing."
                        } else {
                            "Pair with QR code to sync Up Next, watch history, and 90% scrobbling."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isTraktConnected) {
                            OutlinedButton(
                                onClick = onDisconnectTrakt,
                                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            ) { Text("Disconnect Trakt") }
                        } else {
                            Button(
                                onClick = onStartTraktPairing,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            ) {
                                Text("Connect Trakt via QR")
                            }
                        }
                    }
                }
            }
        }

        // Import Watchlists (Trakt, Nabo, CSV)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.import_watchlists), style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = "Import your movie & TV watchlists directly from Trakt, from a Nabo export (JSON/CSV), or from any standard CSV file. Choose an existing list or auto-create named watchlists.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onStartTraktWatchlistImport,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("import_trakt_watchlists_button")
                        ) {
                            Text("Import from Trakt")
                        }
                        OutlinedButton(
                            onClick = {
                                pendingFileSource = "Nabo"
                                documentPickerLauncher.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("import_nabo_watchlists_button")
                        ) {
                            Text("Import Nabo Export")
                        }
                        OutlinedButton(
                            onClick = {
                                pendingFileSource = "CSV"
                                documentPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("import_csv_watchlists_button")
                        ) {
                            Text("Import CSV File")
                        }
                    }
                }
            }
        }

        // Default vSeeBox Launcher & Notifications & Appearance
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Default vSeeBox VOD App", style = MaterialTheme.typography.titleLarge)
                    }
                    val currentTarget = VodAppTarget.fromKey(userAccount?.preferredVodApp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VodAppTarget.entries.forEach { target ->
                            val isTargetSel = currentTarget == target
                            FilterChip(
                                selected = isTargetSel,
                                onClick = { onSelectPreferredVodApp(target) },
                                label = { Text(target.displayName) },
                                modifier = Modifier.tvSelectionOutline(selected = isTargetSel, shape = RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    Text("Deep Link Handoff Mode", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VodLaunchMode.entries.forEach { mode ->
                            val isModeSel = vodLaunchMode == mode
                            FilterChip(
                                selected = isModeSel,
                                onClick = { onSelectVodLaunchMode(mode) },
                                label = { Text(mode.displayName) },
                                modifier = Modifier
                                    .tvSelectionOutline(selected = isModeSel, shape = RoundedCornerShape(8.dp))
                                    .testTag("launch_mode_${mode.key.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = when (vodLaunchMode) {
                            VodLaunchMode.BUILT_IN_AUTOPILOT ->
                                "Launches Heat VOD or VOD Ultra directly and automatically searches, picks the exact movie or episode, and plays when Auto-Play is on—never opening Watch on vSeeBox."
                            VodLaunchMode.DIRECT_VOD ->
                                "Launches Heat VOD or VOD Ultra directly using Android TV intents and copies the title to your clipboard without Accessibility automation."
                            VodLaunchMode.WATCH_ON_VSEEBOX ->
                                "Opens Watch on vSeeBox's web/companion link with your selected app, season, episode, and auto-play parameters."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("vSeeTrakr Autopilot Service", style = MaterialTheme.typography.titleSmall)
                                Surface(
                                    color = if (isAutopilotServiceEnabled) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = if (isAutopilotServiceEnabled) "Active ✓" else "Needs Setup",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isAutopilotServiceEnabled) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (isAutopilotServiceEnabled) {
                                    "Scoped strictly to Heat VOD and VOD Ultra. Press Back on your remote anytime to cancel an active navigation."
                                } else {
                                    "Enable vSeeTrakr Autopilot in Android Accessibility Settings to navigate Heat VOD and VOD Ultra automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (activeAutopilotJob != null) {
                                Text(
                                    text = "Running: ${activeAutopilotJob.stage.label} (${activeAutopilotJob.targetDisplayName})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenAccessibilitySettings,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("open_accessibility_settings_button")
                                ) {
                                    Text(stringResource(R.string.open_accessibility_settings))
                                }
                                if (activeAutopilotJob != null) {
                                    OutlinedButton(
                                        onClick = onCancelAutopilot,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                            .testTag("cancel_autopilot_button")
                                    ) {
                                        Text("Cancel Autopilot", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(stringResource(R.string.auto_play_on_launch), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Start playback immediately when found; turn off to open the detail screen first",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = autoPlayOnLaunch,
                            onCheckedChange = onToggleAutoPlayOnLaunch,
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                .testTag("auto_play_on_launch_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Cast, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(stringResource(R.string.tv_receiver_mode), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Listen for Play on TV launches beamed from phones signed into this account",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = tvReceiverEnabled,
                            onCheckedChange = onToggleTvReceiverMode,
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                .testTag("tv_receiver_mode_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DarkMode, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Dark Cinema Mode", style = MaterialTheme.typography.titleMedium)
                        }
                        Switch(
                            checked = darkModeEnabled,
                            onCheckedChange = onToggleDarkMode,
                            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Tv, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("TV Landscape Preview", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Locks landscape & side Navigation Rail",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = tvPreviewLandscape,
                            onCheckedChange = onToggleTvPreviewLandscape,
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                .testTag("tv_landscape_preview_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("New Episode Alerts", style = MaterialTheme.typography.titleMedium)
                                Text("Notify when tracked shows air", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(
                            checked = userAccount?.notificationsEnabled ?: true,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onToggleNotifications(wantEnable)
                                }
                            },
                            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        )
                    }

                    OutlinedButton(
                        onClick = onCheckNewEpisodesNow,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Check Tracked Shows for New Episodes Now")
                    }
                }
            }
        }

        // App Updates (User Permission Required)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("App Updates", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = if (updateFeedUrl.isNotBlank()) {
                            "Feed: $updateFeedUrl"
                        } else {
                            "Configure a GitHub repo (owner/repo) or HTTPS JSON release URL to check for updates."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (lastUpdateCheckMs > 0L) {
                        val formattedTime = remember(lastUpdateCheckMs) {
                            SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(lastUpdateCheckMs))
                        }
                        Text(
                            text = "Last checked: $formattedTime",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    when (updateCheckState) {
                        is UpdateCheckUiState.UpToDate -> {
                            Text(
                                text = "You are on the latest version (v${updateCheckState.versionName}).",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        is UpdateCheckUiState.Error -> {
                            Text(
                                text = updateCheckState.message,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        else -> Unit
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onCheckForUpdates,
                            enabled = updateCheckState !is UpdateCheckUiState.Checking,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("check_updates_button")
                        ) {
                            if (updateCheckState is UpdateCheckUiState.Checking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking…")
                            } else {
                                Text(stringResource(R.string.check_for_updates))
                            }
                        }

                        OutlinedButton(
                            onClick = { showConfigureUpdateSource = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("configure_update_source_button")
                        ) {
                            Text(stringResource(R.string.configure_update_source))
                        }
                    }
                }
            }
        }

        // Cloud & API Diagnostics + Sign Out
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sync & Integration Status", style = MaterialTheme.typography.titleLarge)
                    Text("WatchOnVseeBox API v1: Connected", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (isTmdbConfigured) "TMDB Metadata & Artwork: Active ✓" else "TMDB Metadata: Add your TMDB Token or API Key as TMDB_API_KEY in the Secrets panel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isTmdbConfigured) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = if (isOmdbConfigured) {
                            "IMDb & Rotten Tomatoes Enrichment (OMDb): Active ✓"
                        } else {
                            "IMDb & Rotten Tomatoes: WatchOnVseeBox + direct links active (optional OMDB_API_KEY in Secrets for extra scores)"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isOmdbConfigured) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Pending Offline Sync Queue: $pendingSyncCount item(s)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Cross-Device Transfer: Active ✓ — Profiles, watchlists, Home pinned lists, watch history, episode progress, ratings, and preferences automatically sync to every TV, tablet, and phone linked to this Google account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Google Session: Stays logged in across restarts unless you disconnect or Google requires re-authentication.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = onSyncNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("sync_all_devices_button")
                    ) {
                        Icon(Icons.Default.CloudSync, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sync_all_devices_now))
                    }

                    OutlinedButton(
                        onClick = { showDisconnectConfirm = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.disconnect_google_account))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateProfileDialog(
    onCreate: (String, Boolean, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var kidFriendly by remember { mutableStateOf(false) }
    val sampleGenres = listOf("Action", "Sci-Fi", "Comedy", "Drama", "Animation", "Thriller", "Family")
    var selectedGenres by remember { mutableStateOf(setOf("Sci-Fi", "Action")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Household Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name (e.g., Kids, Guest)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = kidFriendly, onCheckedChange = { kidFriendly = it })
                    Text("Kids Friendly Ratings Only")
                }
                Text("Favorite Genres", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sampleGenres.forEach { g ->
                        val sel = g in selectedGenres
                        FilterChip(
                            selected = sel,
                            onClick = {
                                selectedGenres = if (sel) selectedGenres - g else selectedGenres + g
                            },
                            label = { Text(g) },
                            modifier = Modifier.tvSelectionOutline(selected = sel, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onCreate(name.trim(), kidFriendly, selectedGenres.toList()) },
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Cancel") }
        }
    )
}

@Composable
private fun ConfigureUpdateSourceDialog(
    currentUrl: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(currentUrl) { mutableStateOf(currentUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Update Source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter a GitHub repository (owner/repo), a GitHub repository URL, or an HTTPS JSON manifest URL.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("GitHub repo or HTTPS JSON URL") },
                    placeholder = { Text("e.g. owner/vseetrakr or https://.../version.json") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_source_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("save_update_source_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun UpdatePermissionDialog(
    info: AppUpdateInfo,
    onConfirmAllow: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        title = {
            Text("Update Available: ${info.latestVersionName}")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Installed: v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) → New: ${info.latestVersionName}" +
                            if (info.latestVersionCode > 0) " (#${info.latestVersionCode})" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = "Source: ${info.sourceHost}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = info.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "User permission is required to install. Allowing opens the verified HTTPS download link in your browser so you can review and install it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmAllow,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_update_install_button")
            ) {
                Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Allow & Open Download")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDecline,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("decline_update_install_button")
            ) {
                Text("Not Now")
            }
        }
    )
}

@Composable
private fun WatchlistImportDialog(
    state: WatchlistImportUiState,
    watchlists: List<UserWatchlist>,
    onConfirmImport: (targetWatchlistId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    if (state is WatchlistImportUiState.Idle) return

    var selectedTargetId by remember(state) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            if (state !is WatchlistImportUiState.Importing && state !is WatchlistImportUiState.Loading) {
                onDismiss()
            }
        },
        title = {
            Text(
                when (state) {
                    is WatchlistImportUiState.Loading -> "Reading ${state.sourceLabel}…"
                    is WatchlistImportUiState.ReadyToConfirm -> "Import from ${state.sourceLabel}"
                    is WatchlistImportUiState.Importing -> "Importing Watchlists…"
                    is WatchlistImportUiState.Completed -> "Import Complete"
                    is WatchlistImportUiState.Error -> "Import Notice"
                    WatchlistImportUiState.Idle -> ""
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state) {
                    is WatchlistImportUiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Text("Fetching and parsing watchlist entries…")
                        }
                    }
                    is WatchlistImportUiState.ReadyToConfirm -> {
                        Text(
                            text = "Found ${state.totalItems} title(s) across ${state.batches.size} list(s):",
                            style = MaterialTheme.typography.titleMedium
                        )
                        state.batches.forEach { batch ->
                            Text(
                                text = "• ${batch.listName} (${batch.items.size} items)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Where should these titles be saved?", style = MaterialTheme.typography.titleMedium)

                        FilterChip(
                            selected = selectedTargetId == null,
                            onClick = { selectedTargetId = null },
                            label = {
                                Text("Auto-create / match named list(s) (${state.batches.size})")
                            },
                            modifier = Modifier
                                .tvSelectionOutline(selected = selectedTargetId == null, shape = RoundedCornerShape(8.dp))
                                .testTag("import_dest_auto_create")
                        )
                        watchlists.forEach { wl ->
                            val isWlSel = selectedTargetId == wl.id
                            FilterChip(
                                selected = isWlSel,
                                onClick = { selectedTargetId = wl.id },
                                label = { Text("Add all into '${wl.name}'") },
                                modifier = Modifier
                                    .tvSelectionOutline(selected = isWlSel, shape = RoundedCornerShape(8.dp))
                                    .testTag("import_dest_${wl.id}")
                            )
                        }
                    }
                    is WatchlistImportUiState.Importing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Text(state.progressText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    is WatchlistImportUiState.Completed -> {
                        Text(state.summary, style = MaterialTheme.typography.bodyLarge)
                    }
                    is WatchlistImportUiState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    WatchlistImportUiState.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (state) {
                is WatchlistImportUiState.ReadyToConfirm -> {
                    Button(
                        onClick = { onConfirmImport(selectedTargetId) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("confirm_watchlist_import_button")
                    ) {
                        Text("Import ${state.totalItems} Title(s)")
                    }
                }
                is WatchlistImportUiState.Completed, is WatchlistImportUiState.Error -> {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) { Text("Done") }
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (state is WatchlistImportUiState.ReadyToConfirm) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) { Text("Cancel") }
            }
        }
    )
}
