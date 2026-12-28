package com.example.ember.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ember.EmberUiState
import com.example.ember.VoiceSearchHelper
import com.example.ui.BrandEmblemRole
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.TvSelectableChip
import com.example.ui.components.attachMainPaneEntryFocus
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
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
    onOpenGoogleSignInFallback: () -> Unit = {},
    onStartGoogleDeviceQr: () -> Unit = {},
    onSignOutGoogle: (Context) -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onOpenImportOverlay: () -> Unit = {},
    onSetShowTraktHub: (Boolean) -> Unit = {},
    onOpenProfilePicker: () -> Unit = {},
    onSelectProfile: (com.example.data.local.UserProfileEntity) -> Unit = {},
    onSaveProfile: (
        existingId: String?,
        name: String,
        avatarColorHex: String,
        avatarInitials: String,
        pinCode: String?,
        isKidsProfile: Boolean,
        askOnStartup: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onDeleteProfile: (String) -> Unit = {},
    onSetShowProfilePickerOnLaunch: (Boolean) -> Unit = {},
    onSetProfileKidsMode: (String, Boolean) -> Unit = { _, _ -> },
    onSetPosterScale: (Float) -> Unit = {},
    onSetFontScale: (Float) -> Unit = {},
    onResetDisplayScaling: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onToggleWatchlistOnHome: (String, Boolean) -> Unit = { _, _ -> },
    onToggleSmartListOnHome: (String, Boolean) -> Unit = { _, _ -> },
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit = { _, _ -> },
    onResetHomeRails: () -> Unit = {},
    onOpenBuiltinRail: (String) -> Unit = {},
    onOpenManageLists: () -> Unit = onOpenImportOverlay,
    onConsumeExpandHomeWatchlists: () -> Unit = {},
    onRestoreDismissedContinueWatching: () -> Unit = {},
    onSetDefaultStartupWatchlist: (String?) -> Unit = {},
    onSetTraktSyncEnabled: (Boolean) -> Unit = {},
    onSwitchTraktAccount: () -> Unit = onConnectTrakt,
    onSwitchGoogleAccount: (Context) -> Unit = onSignInGoogle,
    onAddLinkedEmail: (String) -> Unit = {},
    onSwitchActiveEmail: (String) -> Unit = {},
    onUnlinkEmail: (String) -> Unit = {},
    onSetPreferredVoiceApp: (String?) -> Unit = {},
    onResetPreferredVoiceApp: () -> Unit = {},
    onImportFromGoogleDrive: () -> Unit = {},
    onExportToGoogleDrive: (String, String) -> Unit = { _, _ -> },
    onSetProfileAvatar: (String, String?) -> Unit = { _, _ -> },
    onStartAvatarQrServer: (String) -> Unit = {},
    onImportAvatarFromGoogleDrive: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val settingsListState = rememberLazyListState()
    val checkUpdatesFocusRequester = remember { FocusRequester() }
    var showCreateProfileDialog by remember { mutableStateOf(false) }
    var editingSettingsProfile by remember { mutableStateOf<com.example.data.local.UserProfileEntity?>(null) }
    var isHomeWatchlistsExpanded by remember { mutableStateOf(state.expandHomeWatchlistsOnSettingsOpen) }
    var expandedAccountSyncTopic by remember { mutableStateOf<String?>(null) }
    val accountSyncChipFocusRequesters = remember {
        mapOf(
            "trakt" to FocusRequester(),
            "google" to FocusRequester(),
            "vsee" to FocusRequester(),
            "profiles" to FocusRequester(),
            "importer" to FocusRequester()
        )
    }
    val enabledHomeWatchlistsCount = remember(state.homeRailConfigs, state.homeWatchlistRails, state.smartLists) {
        val baseCount = if (state.homeRailConfigs.isNotEmpty()) state.homeRailConfigs.count { it.isEnabled }
        else state.homeWatchlistRails.size
        baseCount + state.smartLists.count { it.showOnHome }
    }
    LaunchedEffect(Unit) {
        onRefreshStatus()
        if (!state.expandHomeWatchlistsOnSettingsOpen) {
            checkUpdatesFocusRequester.safeRequestFocusAfterFrame()
        }
    }
    LaunchedEffect(state.expandHomeWatchlistsOnSettingsOpen) {
        if (state.expandHomeWatchlistsOnSettingsOpen) {
            isHomeWatchlistsExpanded = true
            runCatching { settingsListState.animateScrollToItem(1) }
            onConsumeExpandHomeWatchlists()
        }
    }

    LazyColumn(
        state = settingsListState,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("ember_settings_screen"),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "settings_header_and_updates") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvTopBarClockSafeArea(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        StyleKitEmblem(
                            role = BrandEmblemRole.SLATE_SILVER,
                            contentDescription = "vSeeTrakr emblem",
                            shape = RoundedCornerShape(12.dp),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "vSeeTrakr v${BuildConfig.VERSION_NAME} • Home Watchlists, Cloud Sync, Trakt.tv, Importer & Autopilot",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Top-of-Settings Check for Updates row (first focusable item when opening Settings)
                val checkUpdateBtnShape = RoundedCornerShape(12.dp)
                Button(
                    onClick = onCheckForUpdates,
                    enabled = !state.isCheckingAppUpdate,
                    shape = checkUpdateBtnShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .attachMainPaneEntryFocus()
                        .focusRequester(checkUpdatesFocusRequester)
                        .tvSelectionOutline(shape = checkUpdateBtnShape, focusScale = 1.0f)
                        .testTag("settings_check_updates_button")
                ) {
                    StyleKitIcon(StyleKitIconToken.SYSTEM_UPDATE, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.isCheckingAppUpdate) "Checking GitHub Releases…"
                        else "Check for Updates (v${BuildConfig.VERSION_NAME})",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Home Screen Watchlists Configuration (strictly managed in Settings)
        item {
            SettingsCard(
                title = "Home Screen Watchlists",
                modifier = Modifier.testTag("settings_home_watchlists_card")
            ) {
                Text(
                    text = "Continue Watching is always shown first, followed by $enabledHomeWatchlistsCount enabled curated and personal watchlists.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    Button(
                        onClick = { isHomeWatchlistsExpanded = !isHomeWatchlistsExpanded },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("settings_configure_home_watchlists_button")
                    ) {
                        Text(
                            if (isHomeWatchlistsExpanded) "Hide Home Watchlist Order"
                            else "Configure Home Screen Watchlists ($enabledHomeWatchlistsCount)"
                        )
                    }
                    OutlinedButton(
                        onClick = onResetHomeRails,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("settings_reset_home_watchlists_button")
                    ) {
                        Text("Reset Defaults")
                    }
                    if (state.dismissedContinueWatchingCount > 0) {
                        OutlinedButton(
                            onClick = onRestoreDismissedContinueWatching,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("settings_restore_continue_watching_button")
                        ) {
                            Text("Restore Hidden Continue Watching (${state.dismissedContinueWatchingCount})")
                        }
                    }
                }
                if (isHomeWatchlistsExpanded) {
                    EmberHomeRailsManagerSection(
                        state = state,
                        onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                        onMoveHomeWatchlistRail = onMoveHomeWatchlistRail,
                        onOpenManageLists = onOpenManageLists,
                        onOpenBuiltinRail = onOpenBuiltinRail,
                        onResetHomeRails = onResetHomeRails,
                        embeddedInSettings = true,
                        onToggleSmartListOnHome = onToggleSmartListOnHome,
                        defaultStartupWatchlistId = state.defaultStartupWatchlistId,
                        onSetDefaultStartupWatchlist = onSetDefaultStartupWatchlist
                    )
                }
            }
        }

        // Account Sync: Side-by-side minimized topic chips that expand on click
        item(key = "settings_account_sync") {
            SettingsCard(
                title = "Account Sync",
                modifier = Modifier.testTag("settings_account_sync_card")
            ) {
                Text(
                    text = "Select any account or sync service below to expand its controls.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("settings_account_sync_chips_row")
                ) {
                    AccountSyncTopicChip(
                        title = "Trakt.tv (Optional)",
                        statusText = when {
                            !state.traktSyncEnabled -> "Off"
                            state.isTraktActive -> "Connected"
                            else -> "Not Connected"
                        },
                        isActive = state.isTraktActive,
                        expanded = expandedAccountSyncTopic == "trakt",
                        iconToken = StyleKitIconToken.LINK,
                        focusRequester = accountSyncChipFocusRequesters.getValue("trakt"),
                        testTag = "settings_account_sync_chip_trakt",
                        onClick = {
                            expandedAccountSyncTopic = if (expandedAccountSyncTopic == "trakt") null else "trakt"
                        }
                    )
                    AccountSyncTopicChip(
                        title = "Google / Cloud Sync",
                        statusText = if (state.googleUser != null) "Synced" else "Off",
                        isActive = state.googleUser != null,
                        expanded = expandedAccountSyncTopic == "google",
                        iconToken = if (state.googleUser != null) StyleKitIconToken.CLOUD_DONE else StyleKitIconToken.CLOUD_QUEUE,
                        focusRequester = accountSyncChipFocusRequesters.getValue("google"),
                        testTag = "settings_account_sync_chip_google",
                        onClick = {
                            expandedAccountSyncTopic = if (expandedAccountSyncTopic == "google") null else "google"
                        }
                    )
                    AccountSyncTopicChip(
                        title = "Watch on vSeeBox",
                        statusText = if (state.vseeEmail != null) "Linked" else "Optional",
                        isActive = state.vseeEmail != null,
                        expanded = expandedAccountSyncTopic == "vsee",
                        iconToken = StyleKitIconToken.TV_SHOW,
                        focusRequester = accountSyncChipFocusRequesters.getValue("vsee"),
                        testTag = "settings_account_sync_chip_vsee",
                        onClick = {
                            expandedAccountSyncTopic = if (expandedAccountSyncTopic == "vsee") null else "vsee"
                        }
                    )
                    AccountSyncTopicChip(
                        title = "Household Profiles",
                        statusText = "${state.profiles.size}",
                        isActive = state.profiles.size > 1 || state.showProfilePickerOnLaunch,
                        expanded = expandedAccountSyncTopic == "profiles",
                        iconToken = StyleKitIconToken.PROFILE,
                        focusRequester = accountSyncChipFocusRequesters.getValue("profiles"),
                        testTag = "settings_account_sync_chip_profiles",
                        onClick = {
                            expandedAccountSyncTopic = if (expandedAccountSyncTopic == "profiles") null else "profiles"
                        }
                    )
                    AccountSyncTopicChip(
                        title = "Watchlist Importer",
                        statusText = "QR / CSV",
                        isActive = false,
                        expanded = expandedAccountSyncTopic == "importer",
                        iconToken = StyleKitIconToken.UPLOAD_FILE,
                        focusRequester = accountSyncChipFocusRequesters.getValue("importer"),
                        testTag = "settings_account_sync_chip_importer",
                        onClick = {
                            expandedAccountSyncTopic = if (expandedAccountSyncTopic == "importer") null else "importer"
                        }
                    )
                }

                val activeTopic = expandedAccountSyncTopic
                if (activeTopic != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_account_sync_panel_$activeTopic")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val panelTitle = when (activeTopic) {
                                    "trakt" -> "Trakt.tv — Optional Cloud Sync"
                                    "google" -> "Google Account & Cloud Sync"
                                    "vsee" -> "Watch on vSeeBox Account"
                                    "profiles" -> "Household Profiles (Who's Watching?)"
                                    else -> "Watchlist Importer & Phone QR Transfer"
                                }
                                Text(
                                    text = panelTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                OutlinedButton(
                                    onClick = {
                                        val previousTopic = activeTopic
                                        expandedAccountSyncTopic = null
                                        accountSyncChipFocusRequesters[previousTopic].safeRequestFocus()
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                        .testTag("settings_account_sync_collapse_button")
                                ) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.EXPAND_LESS,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Collapse", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            when (activeTopic) {
                                "trakt" -> {
                                    Text(
                                        text = when {
                                            !state.traktSyncEnabled -> "Optional Cloud Sync: OFF — Local Room + Cloud Firestore is your primary sync store (no Trakt sign-in required)."
                                            state.isTraktActive -> "Optional Cloud Sync: ACTIVE${state.traktUsername?.let { " as @$it" }.orEmpty()}${if (state.traktIsVip) " (VIP)" else ""} (secondary adapter)"
                                            else -> "Optional Cloud Sync: ENABLED • Not Connected — tap Connect Trakt.tv below when ready."
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (state.isTraktActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusGroup(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Enable Trakt Sync (Optional)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Off by default. When off, vSeeTrakr skips all Trakt API calls and syncs watchlists, progress, ratings, and Continue Watching via Room + Cloud Firestore.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        SettingsFocusSwitch(
                                            checked = state.traktSyncEnabled,
                                            onCheckedChange = onSetTraktSyncEnabled,
                                            testTag = "settings_trakt_sync_enabled_switch"
                                        )
                                    }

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
                                                text = "Auto-scrobble on Heat / Ultra launch",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Sends Trakt scrobble start on launch and marks watched automatically once ${(state.watchedThreshold * 100).toInt()}% of runtime has elapsed",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        SettingsFocusSwitch(
                                            checked = state.autoScrobbleTrakt,
                                            onCheckedChange = onSetAutoScrobbleTrakt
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
                                                text = "Optional — Calendar is always available in the main sidebar even when this is off",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        SettingsFocusSwitch(
                                            checked = state.showTraktHub,
                                            onCheckedChange = onSetShowTraktHub,
                                            testTag = "settings_show_trakt_hub_switch"
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Mark as Watched Threshold (Default 85%)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.focusGroup()
                                        ) {
                                            com.example.data.local.UserPreferencesDataStore.WATCHED_THRESHOLD_PRESETS.forEach { (value, label) ->
                                                val selected = abs(state.watchedThreshold - value) < 0.01f
                                                TvSelectableChip(
                                                    label = label,
                                                    selected = selected,
                                                    onClick = { onSetWatchedThreshold(value) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    minHeight = 36.dp,
                                                    modifier = Modifier.testTag("threshold_chip_${(value * 100).toInt()}")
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
                                                enabled = state.traktSyncEnabled,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_trakt_sync_button")
                                            ) {
                                                StyleKitIcon(StyleKitIconToken.SYNC, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Sync Trakt Now")
                                            }
                                            OutlinedButton(
                                                onClick = onSwitchTraktAccount,
                                                enabled = state.isTraktConfigured,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_trakt_switch_button")
                                            ) {
                                                StyleKitIcon(StyleKitIconToken.LINK, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Switch Trakt Account")
                                            }
                                            OutlinedButton(
                                                onClick = onDisconnectTrakt,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_trakt_disconnect_button")
                                            ) {
                                                StyleKitIcon(StyleKitIconToken.LINK_OFF, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                                StyleKitIcon(StyleKitIconToken.LINK, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Connect Trakt.tv")
                                            }
                                        }
                                    }
                                }

                                "google" -> {
                                    val gUser = state.googleUser
                                    var secondEmailDraft by remember { mutableStateOf("") }
                                    Text(
                                        text = if (gUser != null) {
                                            "Signed in as ${gUser.displayName} (${gUser.email}) — completely separate from Trakt.tv"
                                        } else {
                                            "Browse offline first, or sign in with your Google account (completely separate from Trakt.tv) to sync watchlists, ratings, and watch progress across devices via Cloud Firestore."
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
                                                StyleKitIcon(StyleKitIconToken.CLOUD_QUEUE, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (state.isGoogleSigningIn) "Signing in…" else "Sign in with Google")
                                            }
                                            OutlinedButton(
                                                onClick = onOpenGoogleSignInFallback,
                                                enabled = !state.isGoogleSigningIn,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_google_fallback_signin_button")
                                            ) {
                                                Text("Manual / Browser Sign-In")
                                            }
                                            if (state.isGoogleTvOAuthConfigured) {
                                                OutlinedButton(
                                                    onClick = onStartGoogleDeviceQr,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                        .testTag("settings_google_qr_signin_button")
                                                ) {
                                                    StyleKitIcon(StyleKitIconToken.QR_CODE, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                                StyleKitIcon(StyleKitIconToken.CLOUD_DONE, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    if (state.isCloudSyncing) "Syncing…"
                                                    else if (state.traktSyncEnabled) "Sync Cloud & Trakt Now"
                                                    else "Sync Cloud Now"
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { onSwitchGoogleAccount(context) },
                                                enabled = !state.isGoogleSigningIn,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_google_switch_button")
                                            ) {
                                                Text("Switch Google Account")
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

                                    // Linked Emails / Second Email Support (Watchlists scoped by activeAccountEmail)
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_linked_emails_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Linked Account Emails (Second Email)",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Add a second email to separate custom watchlists cleanly without disconnecting your primary Google sign-in or Trakt.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            val activeEmail = state.activeAccountEmail.ifBlank { gUser?.email.orEmpty() }
                                            if (activeEmail.isNotBlank()) {
                                                Text(
                                                    text = "Active Watchlist Email: $activeEmail",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.testTag("settings_active_email_label")
                                                )
                                            }
                                            val displayEmails = remember(state.linkedEmails, gUser?.email) {
                                                buildList {
                                                    val primary = gUser?.email?.trim()?.lowercase().orEmpty()
                                                    if (primary.isNotBlank()) add(primary)
                                                    state.linkedEmails.forEach { e ->
                                                        val clean = e.trim().lowercase()
                                                        if (clean.isNotBlank() && clean !in this) add(clean)
                                                    }
                                                }
                                            }
                                            displayEmails.forEach { email ->
                                                val isActive = email.equals(activeEmail, ignoreCase = true)
                                                val isPrimary = email.equals(gUser?.email, ignoreCase = true)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .focusGroup(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = buildString {
                                                            append(email)
                                                            if (isPrimary) append(" • Primary")
                                                            if (isActive) append(" • Active")
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        if (!isActive) {
                                                            OutlinedButton(
                                                                onClick = { onSwitchActiveEmail(email) },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier
                                                                    .heightIn(min = 40.dp)
                                                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                                                    .testTag("settings_switch_email_$email")
                                                            ) {
                                                                Text("Switch", style = MaterialTheme.typography.labelMedium)
                                                            }
                                                        }
                                                        if (!isPrimary) {
                                                            OutlinedButton(
                                                                onClick = { onUnlinkEmail(email) },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier
                                                                    .heightIn(min = 40.dp)
                                                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                                                    .testTag("settings_unlink_email_$email")
                                                            ) {
                                                                Text("Unlink", style = MaterialTheme.typography.labelMedium)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusGroup(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedTextField(
                                                    value = secondEmailDraft,
                                                    onValueChange = { secondEmailDraft = it },
                                                    singleLine = true,
                                                    placeholder = { Text("Add second email (e.g. family@gmail.com)") },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("settings_second_email_input")
                                                )
                                                Button(
                                                    onClick = {
                                                        val trimmed = secondEmailDraft.trim()
                                                        if (trimmed.contains("@") && trimmed.contains(".")) {
                                                            onAddLinkedEmail(trimmed)
                                                            secondEmailDraft = ""
                                                        }
                                                    },
                                                    enabled = secondEmailDraft.trim().contains("@") && secondEmailDraft.trim().contains("."),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                        .testTag("settings_add_second_email_button")
                                                ) {
                                                    Text("Add Email")
                                                }
                                            }
                                        }
                                    }
                                }

                                "vsee" -> {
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
                                                .testTag("settings_vsee_signout_button")
                                        ) {
                                            Text("Sign Out of Watch on vSeeBox")
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = onOpenVseeSignIn,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("settings_vsee_signin_button")
                                        ) {
                                            Text("Pair / Sign In to Watch on vSeeBox")
                                        }
                                    }
                                }

                                "profiles" -> {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.testTag("settings_profiles_section")
                                    ) {
                                        val activeProfile = state.activeProfile

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Ask \"Who's Watching?\" on Launch",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Show the household profile picker whenever vSeeTrakr opens",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            SettingsFocusSwitch(
                                                checked = state.showProfilePickerOnLaunch,
                                                onCheckedChange = onSetShowProfilePickerOnLaunch,
                                                testTag = "settings_ask_on_launch_switch"
                                            )
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                ProfileAvatarBadge(
                                                    initials = activeProfile.avatarInitials,
                                                    colorHex = activeProfile.avatarColorHex,
                                                    size = 44.dp,
                                                    isKidsProfile = activeProfile.isKidsProfile,
                                                    isPinProtected = activeProfile.isPinProtected
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Active Profile: ${activeProfile.name}",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = buildString {
                                                            append(
                                                                if (activeProfile.isKidsProfile) {
                                                                    "Kids Mode • PG / TV-PG ceiling (Local-only)"
                                                                } else {
                                                                    "Cloud Sync: users/{uid}/profiles/${activeProfile.id}"
                                                                }
                                                            )
                                                            append(" • ")
                                                            append(
                                                                if (state.isTraktConnected) {
                                                                    "Trakt Connected (${state.traktUsername ?: "Active"})"
                                                                } else {
                                                                    "Trakt Not Connected"
                                                                }
                                                            )
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        if (state.isTraktConnected) onDisconnectTrakt() else onConnectTrakt()
                                                    },
                                                    modifier = Modifier
                                                        .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                                        .testTag("settings_profile_trakt_button")
                                                ) {
                                                    Text(
                                                        text = if (state.isTraktConnected) {
                                                            "Disconnect Trakt (${activeProfile.name})"
                                                        } else {
                                                            "Connect Trakt (${activeProfile.name})"
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            state.profiles.forEach { profile ->
                                                val isActive = profile.id == state.activeProfileId
                                                val hasTrakt = state.profileTraktConnectedMap[profile.id] == true
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isActive) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("settings_profile_row_${profile.id}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        ProfileAvatarBadge(
                                                            initials = profile.avatarInitials,
                                                            colorHex = profile.avatarColorHex,
                                                            size = 38.dp,
                                                            isKidsProfile = profile.isKidsProfile,
                                                            isPinProtected = profile.isPinProtected,
                                                            avatarUrl = state.profileAvatarUrls[profile.id]
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = buildString {
                                                                    append(profile.name)
                                                                    if (profile.isPrimary) append(" (Primary)")
                                                                    if (isActive) append(" • Active")
                                                                },
                                                                style = MaterialTheme.typography.titleSmall,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = buildList {
                                                                    if (profile.isKidsProfile) add("Kids PG / TV-PG")
                                                                    if (profile.isPinProtected) add("4-Digit PIN")
                                                                    if (hasTrakt) add("Trakt Linked")
                                                                    if (isEmpty()) add("Standard Profile")
                                                                }.joinToString(" • "),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        if (!isActive) {
                                                            OutlinedButton(
                                                                onClick = { onSelectProfile(profile) },
                                                                shape = RoundedCornerShape(10.dp),
                                                                modifier = Modifier
                                                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                                    .testTag("settings_profile_switch_${profile.id}")
                                                            ) {
                                                                Text("Switch")
                                                            }
                                                        }
                                                        if (!profile.isPrimary) {
                                                            OutlinedButton(
                                                                onClick = { onSetProfileKidsMode(profile.id, !profile.isKidsProfile) },
                                                                shape = RoundedCornerShape(10.dp),
                                                                modifier = Modifier
                                                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                                    .testTag("settings_profile_kids_toggle_${profile.id}")
                                                            ) {
                                                                Text(if (profile.isKidsProfile) "Kids PG: ON" else "Kids PG: OFF")
                                                            }
                                                        }
                                                        OutlinedButton(
                                                            onClick = { editingSettingsProfile = profile },
                                                            shape = RoundedCornerShape(10.dp),
                                                            modifier = Modifier
                                                                .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                                .testTag("settings_profile_edit_${profile.id}")
                                                        ) {
                                                            Text("Edit")
                                                        }
                                                        if (!profile.isPrimary) {
                                                            OutlinedButton(
                                                                onClick = { onDeleteProfile(profile.id) },
                                                                shape = RoundedCornerShape(10.dp),
                                                                modifier = Modifier
                                                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                                    .testTag("settings_profile_delete_${profile.id}")
                                                            ) {
                                                                Text("Delete")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { showCreateProfileDialog = true },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                                    .testTag("settings_create_profile_button")
                                            ) {
                                                Text("+ Create Profile")
                                            }
                                            OutlinedButton(
                                                onClick = onOpenProfilePicker,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                                    .testTag("settings_open_whos_watching_button")
                                            ) {
                                                Text("Open \"Who's Watching?\"")
                                            }
                                        }
                                    }
                                }

                                "importer" -> {
                                    Text(
                                        text = "Import or export watchlists using Google Drive (when signed in) or the local PIN-protected port 8080 QR companion upload server for IMDb CSV, Letterboxd CSV, Trakt.tv, Watch on vSeeBox, or Custom JSON/CSV.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val defaultExportList = state.unifiedWatchlists.firstOrNull {
                                        !com.example.ember.CombinedWatchlistEngine.isGuardedReadOnlySource(
                                            watchlistId = it.id,
                                            summary = it,
                                            isTraktActive = state.isTraktConnected
                                        )
                                    } ?: state.unifiedWatchlists.firstOrNull()
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = onOpenImportOverlay,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("settings_open_import_button")
                                        ) {
                                            StyleKitIcon(StyleKitIconToken.UPLOAD_FILE, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Open Watchlist Importer")
                                        }
                                        OutlinedButton(
                                            onClick = onImportFromGoogleDrive,
                                            enabled = !state.isGoogleDriveBusy,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("settings_google_drive_import_button")
                                        ) {
                                            Text(if (state.isGoogleDriveBusy) "Working…" else "Import from Google Drive")
                                        }
                                        if (defaultExportList != null) {
                                            OutlinedButton(
                                                onClick = { onExportToGoogleDrive(defaultExportList.id, "json") },
                                                enabled = !state.isGoogleDriveBusy,
                                                shape = RoundedCornerShape(24.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                    .testTag("settings_google_drive_export_button")
                                            ) {
                                                Text("Export \"${defaultExportList.cleanName}\" to Drive")
                                            }
                                        }
                                    }
                                    if (!state.googleDriveStatusMessage.isNullOrBlank()) {
                                        Text(
                                            text = state.googleDriveStatusMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.testTag("settings_google_drive_status")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1B. Voice Search App Selector (with automatic fallback to System Default)
        item(key = "settings_voice_search_app") {
            val installedVoiceApps = remember(context) {
                VoiceSearchHelper.getInstalledVoiceApps(context)
            }
            val selectedVoicePkg = state.preferredVoiceAppPackage?.trim().takeIf { !it.isNullOrBlank() }
            val chipShape = RoundedCornerShape(10.dp)
            SettingsCard(
                title = "Voice Search App",
                modifier = Modifier.testTag("settings_voice_app_card")
            ) {
                Text(
                    text = "Choose which installed speech recognizer app handles the search bar microphone. If unavailable on your box, vSeeTrakr automatically falls back to the system voice recognizer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvSelectableChip(
                        label = "System Default",
                        selected = selectedVoicePkg == null,
                        onClick = onResetPreferredVoiceApp,
                        shape = chipShape,
                        minHeight = 36.dp,
                        modifier = Modifier.testTag("settings_voice_app_system_default")
                    )
                    installedVoiceApps.forEach { app ->
                        val isSelected = selectedVoicePkg == app.packageName
                        TvSelectableChip(
                            label = app.label,
                            selected = isSelected,
                            onClick = { onSetPreferredVoiceApp(app.packageName) },
                            shape = chipShape,
                            minHeight = 36.dp,
                            modifier = Modifier.testTag("settings_voice_app_${app.packageName}")
                        )
                    }
                }
                if (installedVoiceApps.isEmpty()) {
                    Text(
                        text = "No dedicated third-party voice apps detected — System Default recognizer will be used.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedVoicePkg != null) {
                    OutlinedButton(
                        onClick = onResetPreferredVoiceApp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                            .testTag("settings_voice_app_reset")
                    ) {
                        Text("Reset to System Default")
                    }
                }
            }
        }

        // 1C. Display Scaling (Global Poster & Font Scale) + GitHub Auto-Updater
        item {
            SettingsCard(title = "Display Scaling & App Updates") {
                val posterPct = kotlin.math.round(state.posterScale * 100f).toInt()
                val fontPct = kotlin.math.round(state.fontScale * 100f).toInt()
                val previewPosterWidth = UiScalingConfig.scaledPosterWidth(
                    legacyBaseDp = UiScalingConfig.LEGACY_POSTER_BASE_DP,
                    posterScale = state.posterScale
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.testTag("settings_display_scaling_section")
                ) {
                    // Poster Size Scale Slider (0.75x - 1.40x, step 0.05x)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Global Poster Size: $posterPct%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("settings_poster_scale_label")
                                )
                                Text(
                                    text = "Base poster width: ${previewPosterWidth.value.toInt()}dp (+40% boosted default • max ${UiScalingConfig.MAX_GRID_COLUMNS} columns)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val stepBtnShape = RoundedCornerShape(12.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onSetPosterScale(state.posterScale - UiScalingConfig.POSTER_SCALE_STEP) },
                                    enabled = state.posterScale > UiScalingConfig.POSTER_SCALE_MIN + 0.001f,
                                    shape = stepBtnShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = stepBtnShape, focusScale = 1.0f)
                                        .testTag("settings_poster_scale_dec")
                                ) {
                                    Text("-5%")
                                }
                                OutlinedButton(
                                    onClick = { onSetPosterScale(state.posterScale + UiScalingConfig.POSTER_SCALE_STEP) },
                                    enabled = state.posterScale < UiScalingConfig.POSTER_SCALE_MAX - 0.001f,
                                    shape = stepBtnShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = stepBtnShape, focusScale = 1.0f)
                                        .testTag("settings_poster_scale_inc")
                                ) {
                                    Text("+5%")
                                }
                            }
                        }
                        Slider(
                            value = state.posterScale,
                            onValueChange = { onSetPosterScale(UiScalingConfig.snapPosterScale(it)) },
                            valueRange = UiScalingConfig.POSTER_SCALE_MIN..UiScalingConfig.POSTER_SCALE_MAX,
                            steps = UiScalingConfig.POSTER_SLIDER_STEPS,
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                                .testTag("settings_poster_scale_slider")
                        )
                    }

                    // Global Font Scale Slider (0.80x - 1.50x, step 0.05x)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Global Font Size: $fontPct%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("settings_font_scale_label")
                                )
                                Text(
                                    text = "Scales typography across Home, Discover, Calendar, Overlays, and Sidebar (0.80x – 1.50x)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val fontStepBtnShape = RoundedCornerShape(12.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onSetFontScale(state.fontScale - UiScalingConfig.FONT_SCALE_STEP) },
                                    enabled = state.fontScale > UiScalingConfig.FONT_SCALE_MIN + 0.001f,
                                    shape = fontStepBtnShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = fontStepBtnShape, focusScale = 1.0f)
                                        .testTag("settings_font_scale_dec")
                                ) {
                                    Text("-5%")
                                }
                                OutlinedButton(
                                    onClick = { onSetFontScale(state.fontScale + UiScalingConfig.FONT_SCALE_STEP) },
                                    enabled = state.fontScale < UiScalingConfig.FONT_SCALE_MAX - 0.001f,
                                    shape = fontStepBtnShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = fontStepBtnShape, focusScale = 1.0f)
                                        .testTag("settings_font_scale_inc")
                                ) {
                                    Text("+5%")
                                }
                            }
                        }
                        Slider(
                            value = state.fontScale,
                            onValueChange = { onSetFontScale(UiScalingConfig.snapFontScale(it)) },
                            valueRange = UiScalingConfig.FONT_SCALE_MIN..UiScalingConfig.FONT_SCALE_MAX,
                            steps = UiScalingConfig.FONT_SLIDER_STEPS,
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                                .testTag("settings_font_scale_slider")
                        )
                    }

                    // Visual Live-Preview Surface
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_scaling_live_preview")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .width(previewPosterWidth)
                                    .aspectRatio(2f / 3f)
                                    .testTag("settings_scaling_preview_poster")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "POSTER",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "${previewPosterWidth.value.toInt()}dp",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Live Display Preview",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Dune: Part Two (2024)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Sci-Fi • 2h 46m • ★ 8.5",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Poster $posterPct% • Font $fontPct% • Sidebar ${UiScalingConfig.SIDEBAR_EXPANDED_WIDTH_DP.value.toInt()}dp (+60% nav text)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }

                    // Actions: Reset Scaling
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        val settingsBtnShape = RoundedCornerShape(12.dp)
                        OutlinedButton(
                            onClick = onResetDisplayScaling,
                            shape = settingsBtnShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = settingsBtnShape, focusScale = 1.0f)
                                .testTag("settings_scaling_reset_button")
                        ) {
                            Text("Reset Scaling (100%)", maxLines = 1, softWrap = false)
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
                                "One unified Autopilot (identical to Watch on vSeeBox) for Heat splash handoff, Ultra title/episode selection, and Live TV channel tuning."
                            } else {
                                "One unified Autopilot (identical to Watch on vSeeBox) for both Heat splash handoff and Ultra title/episode selection."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    val accBtnShape = RoundedCornerShape(24.dp)
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        shape = accBtnShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = accBtnShape, focusScale = 1.0f)
                            .testTag("settings_accessibility_button")
                    ) {
                        StyleKitIcon(StyleKitIconToken.ACCESSIBILITY, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                StyleKitIcon(
                                    token = StyleKitIconToken.WARNING,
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
                            val appInfoBtnShape = RoundedCornerShape(24.dp)
                            OutlinedButton(
                                onClick = onOpenAppInfo,
                                shape = appInfoBtnShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = appInfoBtnShape, focusScale = 1.0f)
                                    .testTag("settings_app_info_button")
                            ) {
                                StyleKitIcon(StyleKitIconToken.INFO, contentDescription = null, modifier = Modifier.size(18.dp))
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
                    SettingsFocusSwitch(
                        checked = state.autoPlayOnLaunch,
                        onCheckedChange = onSetAutoPlayOnLaunch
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
                    SettingsFocusSwitch(
                        checked = state.isLiveTvEnabled,
                        onCheckedChange = onSetLiveTvEnabled,
                        testTag = "settings_live_tv_switch"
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
                    SecretStatusChip("Heat", state.isHeatVodInstalled)
                    SecretStatusChip("Ultra", state.isVodUltraInstalled)
                    if (state.isLiveTvEnabled) {
                        SecretStatusChip("Heat Live", state.isHeatLiveInstalled)
                        SecretStatusChip("Live Ultra", state.isLiveUltraInstalled, optional = true)
                    }
                }
            }
        }

        // 4. About & Credits (Official TMDB Logo & Attribution Notice)
        item {
            SettingsCard(
                title = "About & Credits",
                modifier = Modifier.testTag("settings_about_credits_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.size(48.dp)
                    ) {
                        StyleKitEmblem(
                            role = BrandEmblemRole.SLATE_SILVER,
                            contentDescription = "vSeeTrakr logo",
                            shape = RoundedCornerShape(12.dp),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "vSeeTrakr v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "All movie & TV posters, backdrops, episode stills, and cast photography are sourced from TMDB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        StyleKitEmblem(
                            role = BrandEmblemRole.TMDB_LOGO,
                            contentDescription = "TMDB Logo",
                            shape = RoundedCornerShape(0.dp),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .width(154.dp)
                                .height(28.dp)
                                .testTag("settings_tmdb_logo")
                        )
                        Text(
                            text = "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_tmdb_attribution_text")
                        )
                    }
                }
            }
        }
    }

    if (showCreateProfileDialog || editingSettingsProfile != null) {
        val target = editingSettingsProfile
        ProfileEditorDialog(
            existingProfile = target,
            currentAvatarUrl = target?.let { state.profileAvatarUrls[it.id] },
            googleAccountPhotoUrl = state.googleUser?.photoUrl,
            importServerState = state.importServerState,
            googleDriveStatusMessage = state.googleDriveStatusMessage,
            isGoogleDriveBusy = state.isGoogleDriveBusy,
            onSetProfileAvatar = { urlOrPath ->
                val targetId = target?.id ?: state.activeProfileId
                onSetProfileAvatar(targetId, urlOrPath)
            },
            onStartAvatarQrServer = {
                val targetId = target?.id ?: state.activeProfileId
                onStartAvatarQrServer(targetId)
            },
            onImportAvatarFromGoogleDrive = {
                val targetId = target?.id ?: state.activeProfileId
                onImportAvatarFromGoogleDrive(targetId)
            },
            onSave = { name, colorHex, initials, pin, isKids, askOnStartup ->
                onSaveProfile(target?.id, name, colorHex, initials, pin, isKids, askOnStartup)
                showCreateProfileDialog = false
                editingSettingsProfile = null
            },
            onDelete = if (target != null && !target.isPrimary) {
                {
                    onDeleteProfile(target.id)
                    editingSettingsProfile = null
                }
            } else null,
            onDismiss = {
                showCreateProfileDialog = false
                editingSettingsProfile = null
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = modifier.fillMaxWidth()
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
            StyleKitIcon(
                token = if (active) StyleKitIconToken.CHECK_CIRCLE else StyleKitIconToken.ERROR_OUTLINE,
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

@Composable
private fun AccountSyncTopicChip(
    title: String,
    statusText: String,
    isActive: Boolean,
    expanded: Boolean,
    iconToken: StyleKitIconToken,
    focusRequester: FocusRequester,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val chipShape = RoundedCornerShape(14.dp)
    val containerColor = when {
        expanded -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
    }
    val borderColor = when {
        focused -> Color.Transparent
        expanded -> MaterialTheme.colorScheme.primary
        isActive -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
    }
    val statusBg = if (isActive) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    }
    val statusFg = if (isActive) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = chipShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 44.dp)
            .focusRequester(focusRequester)
            .tvFocusBorderOverlay(
                focused = focused,
                shape = chipShape,
                focusScale = 1.0f
            )
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StyleKitIcon(
                token = iconToken,
                contentDescription = null,
                tint = if (expanded || isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Surface(
                color = statusBg,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = statusFg,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            StyleKitIcon(
                token = if (expanded) StyleKitIconToken.EXPAND_LESS else StyleKitIconToken.EXPAND_MORE,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * TV-friendly Material 3 Switch wrapper whose green focus outline hugs the exact
 * pill track bounds (`CircleShape`) without extra invisible 48.dp touch-padding gap.
 */
@Composable
private fun SettingsFocusSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        val baseModifier = Modifier
            .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
            .let { if (testTag != null) it.testTag(testTag) else it }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = baseModifier
        )
    }
}


