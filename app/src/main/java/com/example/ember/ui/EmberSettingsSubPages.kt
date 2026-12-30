package com.example.ember.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.StartupCrashStore
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.diagnostics.DebugLogBuffer
import com.example.ember.CombinedWatchlistEngine
import com.example.ember.EmberUiState
import com.example.ember.VoiceSearchHelper
import com.example.ui.BrandEmblemRole
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.TvClickOnlyOutlinedTextField
import com.example.ui.components.TvSelectableChip
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal enum class SettingsSubPage(
    val title: String,
    val subtitle: String,
    val testTag: String
) {
    HUB(
        title = "Settings",
        subtitle = "Account, sync & device.",
        testTag = "settings_hub_root"
    ),
    MODULES_AND_SYNC(
        title = "Modules & Sync",
        subtitle = "Trakt.tv, Google Cloud Sync, Watch on vSeeBox, Home Watchlists, Live TV & Voice Search",
        testTag = "settings_subpage_modules_sync"
    ),
    ACCOUNT_AND_PROFILES(
        title = "Account & Profiles",
        subtitle = "Household profiles, Who's Watching?, PINs, avatars, backup & sign-out",
        testTag = "settings_subpage_account_profiles"
    ),
    PLAYBACK_AND_AUTOPILOT(
        title = "Playback & Autopilot",
        subtitle = "Watched threshold, Auto-Play, Heat VOD / VOD Ultra & Accessibility Autopilot",
        testTag = "settings_subpage_playback_autopilot"
    ),
    DISPLAY_AND_SCALING(
        title = "Display & Scaling",
        subtitle = "Global poster size, font scale, live preview & reset",
        testTag = "settings_subpage_display_scaling"
    ),
    ABOUT(
        title = "About",
        subtitle = "Account, version, device, server status, updates & legal",
        testTag = "settings_subpage_about"
    ),
    ERROR_LOG(
        title = "Error Log",
        subtitle = "Plain-text runtime, API, sync & parsing error log with 1-click copy",
        testTag = "settings_subpage_error_log"
    )
}

@Composable
internal fun SettingsHubRow(
    title: String,
    subtitle: String,
    iconToken: StyleKitIconToken,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingStatus: String? = null,
    trailingStatusActive: Boolean = false,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val rowShape = RoundedCornerShape(14.dp)
    val containerColor = if (focused) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val borderColor = if (focused) {
        Color.Transparent
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = rowShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .tvFocusBorderOverlay(focused = focused, shape = rowShape, focusScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    StyleKitIcon(
                        token = iconToken,
                        contentDescription = null,
                        tint = if (focused || trailingStatusActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (trailingStatus != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (trailingStatusActive) {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f)
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (trailingStatusActive) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                        }
                    )
                ) {
                    Text(
                        text = trailingStatus,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (trailingStatusActive) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (trailingContent != null) {
                trailingContent()
            }

            if (showChevron) {
                StyleKitIcon(
                    token = StyleKitIconToken.CHEVRON_RIGHT,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun SettingsSubPageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    backFocusRequester: FocusRequester
) {
    val backInteraction = remember { MutableInteractionSource() }
    val backFocused by backInteraction.collectIsFocusedAsState()
    val backShape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvTopBarClockSafeArea(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onBack,
            interactionSource = backInteraction,
            shape = backShape,
            color = if (backFocused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
            },
            border = BorderStroke(
                1.dp,
                if (backFocused) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            ),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .focusRequester(backFocusRequester)
                .tvFocusBorderOverlay(focused = backFocused, shape = backShape, focusScale = 1.0f)
                .testTag("settings_subpage_back_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.BACK,
                    contentDescription = "Back to Settings",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Back",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsModulesAndSyncSubPage(
    state: EmberUiState,
    showAdvancedSettings: Boolean,
    initialExpandedTopic: String?,
    initialHomeWatchlistsExpanded: Boolean,
    onBack: () -> Unit,
    onConnectTrakt: () -> Unit,
    onDisconnectTrakt: () -> Unit,
    onRefreshTrakt: () -> Unit,
    onSetAutoScrobbleTrakt: (Boolean) -> Unit,
    onSetShowTraktHub: (Boolean) -> Unit,
    onSetTraktSyncEnabled: (Boolean) -> Unit,
    onSwitchTraktAccount: () -> Unit,
    onSignInGoogle: (Context) -> Unit,
    onOpenGoogleSignInFallback: () -> Unit,
    onStartGoogleDeviceQr: () -> Unit,
    onSignOutGoogle: (Context) -> Unit,
    onSyncCloudNow: () -> Unit,
    onSwitchGoogleAccount: (Context) -> Unit,
    onAddLinkedEmail: (String) -> Unit,
    onSwitchActiveEmail: (String) -> Unit,
    onUnlinkEmail: (String) -> Unit,
    onOpenVseeSignIn: () -> Unit,
    onSignOutVsee: () -> Unit,
    onOpenImportOverlay: () -> Unit,
    onImportFromGoogleDrive: () -> Unit,
    onExportToGoogleDrive: (String, String) -> Unit,
    onToggleWatchlistOnHome: (String, Boolean) -> Unit,
    onToggleSmartListOnHome: (String, Boolean) -> Unit,
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit,
    onResetHomeRails: () -> Unit,
    onOpenBuiltinRail: (String) -> Unit,
    onOpenManageLists: () -> Unit,
    onRestoreDismissedContinueWatching: () -> Unit,
    onSetDefaultStartupWatchlist: (String?) -> Unit,
    onSetLiveTvEnabled: (Boolean) -> Unit,
    onSetPreferredVoiceApp: (String?) -> Unit,
    onResetPreferredVoiceApp: () -> Unit
) {
    val context = LocalContext.current
    val backFocusRequester = remember { FocusRequester() }
    var expandedTopic by remember(initialExpandedTopic) { mutableStateOf(initialExpandedTopic) }
    var isHomeWatchlistsExpanded by remember(initialHomeWatchlistsExpanded) {
        mutableStateOf(initialHomeWatchlistsExpanded)
    }
    val chipFocusRequesters = remember {
        mapOf(
            "trakt" to FocusRequester(),
            "google" to FocusRequester(),
            "vsee" to FocusRequester(),
            "importer" to FocusRequester()
        )
    }
    val enabledHomeWatchlistsCount = remember(state.homeRailConfigs, state.homeWatchlistRails, state.smartLists) {
        val baseCount = if (state.homeRailConfigs.isNotEmpty()) state.homeRailConfigs.count { it.isEnabled }
        else state.homeWatchlistRails.size
        baseCount + state.smartLists.count { it.showOnHome }
    }

    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(SettingsSubPage.MODULES_AND_SYNC.testTag),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "modules_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.MODULES_AND_SYNC.title,
                subtitle = SettingsSubPage.MODULES_AND_SYNC.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }

        item(key = "settings_account_sync") {
            SettingsCard(
                title = "Connected Sync Services",
                modifier = Modifier.testTag("settings_account_sync_card")
            ) {
                Text(
                    text = "Select any sync module below to expand its account and sync controls.",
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
                        expanded = expandedTopic == "trakt",
                        iconToken = StyleKitIconToken.LINK,
                        focusRequester = chipFocusRequesters["trakt"] ?: FocusRequester.Default,
                        testTag = "settings_account_sync_chip_trakt",
                        onClick = { expandedTopic = if (expandedTopic == "trakt") null else "trakt" }
                    )
                    AccountSyncTopicChip(
                        title = "Google / Cloud Sync",
                        statusText = if (state.googleUser != null) "Synced" else "Off",
                        isActive = state.googleUser != null,
                        expanded = expandedTopic == "google",
                        iconToken = if (state.googleUser != null) StyleKitIconToken.CLOUD_DONE else StyleKitIconToken.CLOUD_QUEUE,
                        focusRequester = chipFocusRequesters["google"] ?: FocusRequester.Default,
                        testTag = "settings_account_sync_chip_google",
                        onClick = { expandedTopic = if (expandedTopic == "google") null else "google" }
                    )
                    AccountSyncTopicChip(
                        title = "Watch on vSeeBox",
                        statusText = if (state.vseeEmail != null) "Linked" else "Optional",
                        isActive = state.vseeEmail != null,
                        expanded = expandedTopic == "vsee",
                        iconToken = StyleKitIconToken.TV_SHOW,
                        focusRequester = chipFocusRequesters["vsee"] ?: FocusRequester.Default,
                        testTag = "settings_account_sync_chip_vsee",
                        onClick = { expandedTopic = if (expandedTopic == "vsee") null else "vsee" }
                    )
                    AccountSyncTopicChip(
                        title = "Watchlist Importer",
                        statusText = "Drive / QR",
                        isActive = false,
                        expanded = expandedTopic == "importer",
                        iconToken = StyleKitIconToken.UPLOAD_FILE,
                        focusRequester = chipFocusRequesters["importer"] ?: FocusRequester.Default,
                        testTag = "settings_account_sync_chip_importer",
                        onClick = { expandedTopic = if (expandedTopic == "importer") null else "importer" }
                    )
                }

                val activeTopic = expandedTopic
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
                                    else -> "Watchlist Importer & Google Drive / QR Transfer"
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
                                        expandedTopic = null
                                        chipFocusRequesters[previousTopic].safeRequestFocus()
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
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
                                            state.isTraktActive -> "Optional Cloud Sync: ACTIVE${state.traktUsername?.let { " as @$it" }.orEmpty()}${if (state.traktIsVip) " (VIP)" else ""}"
                                            else -> "Optional Cloud Sync: ENABLED • Not Connected — select Connect Trakt.tv below when ready."
                                        },
                                        style = MaterialTheme.typography.titleSmall,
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

                                    if (showAdvancedSettings) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            SecretStatusChip("TRAKT_CLIENT_ID", state.isTraktConfigured)
                                            SecretStatusChip("PKCE (No Secret Needed)", true)
                                            SecretStatusChip("TMDB_API_KEY", state.isTmdbConfigured, optional = true)
                                            SecretStatusChip("OMDB_API_KEY", state.isOmdbConfigured, optional = true)
                                        }
                                    }

                                    if (!state.isTraktConfigured) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Add TRAKT_CLIENT_ID in the Secrets panel (Trakt PKCE apps do not need a client secret), then rebuild and reinstall.",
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
                                            "Browse offline first, or sign in with your Google account to sync watchlists, ratings, and watch progress across devices via Cloud Firestore."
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

                                    AuthDebugLogPanel(
                                        errorSummary = state.googleSignInError ?: state.googleFallbackReason,
                                        modifier = Modifier.fillMaxWidth(),
                                        testTag = "settings_auth_debug_panel"
                                    )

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
                                                                    .heightIn(min = 48.dp)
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
                                                                    .heightIn(min = 48.dp)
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
                                                TvClickOnlyOutlinedTextField(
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

                                else -> {
                                    WatchlistImporterButtonsBlock(
                                        state = state,
                                        onOpenImportOverlay = onOpenImportOverlay,
                                        onImportFromGoogleDrive = onImportFromGoogleDrive,
                                        onExportToGoogleDrive = onExportToGoogleDrive
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "settings_home_watchlists") {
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

        item(key = "settings_live_tv_module") {
            SettingsCard(
                title = "Live TV Guide Module",
                modifier = Modifier.testTag("settings_live_tv_card")
            ) {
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
            }
        }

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
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                            .testTag("settings_voice_app_reset")
                    ) {
                        Text("Reset to System Default")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAccountAndProfilesSubPage(
    state: EmberUiState,
    onBack: () -> Unit,
    onConnectTrakt: () -> Unit,
    onDisconnectTrakt: () -> Unit,
    onSignInGoogle: (Context) -> Unit,
    onSignOutGoogle: (Context) -> Unit,
    onOpenVseeSignIn: () -> Unit,
    onSignOutVsee: () -> Unit,
    onOpenProfilePicker: () -> Unit,
    onSelectProfile: (UserProfileEntity) -> Unit,
    onRequestCreateProfile: () -> Unit,
    onRequestEditProfile: (UserProfileEntity) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onSetShowProfilePickerOnLaunch: (Boolean) -> Unit,
    onSetProfileKidsMode: (String, Boolean) -> Unit,
    onOpenImportOverlay: () -> Unit,
    onImportFromGoogleDrive: () -> Unit,
    onExportToGoogleDrive: (String, String) -> Unit,
    onResetHomeRails: () -> Unit,
    onRestoreDismissedContinueWatching: () -> Unit,
    onOpenGoogleCloudSync: () -> Unit = {}
) {
    val context = LocalContext.current
    val backFocusRequester = remember { FocusRequester() }
    val activeProfile = state.activeProfile

    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(SettingsSubPage.ACCOUNT_AND_PROFILES.testTag),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "account_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.ACCOUNT_AND_PROFILES.title,
                subtitle = SettingsSubPage.ACCOUNT_AND_PROFILES.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }

        item(key = "profiles_card") {
            SettingsCard(
                title = "Household Profiles",
                modifier = Modifier.testTag("settings_profiles_section")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Always ask which profile",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Show \"Who's Watching?\" whenever vSeeTrakr opens",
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
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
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
                            isPinProtected = activeProfile.isPinProtected,
                            avatarUrl = state.profileAvatarUrls[activeProfile.id]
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("settings_profile_trakt_button")
                        ) {
                            Text(
                                text = if (state.isTraktConnected) {
                                    "Disconnect Trakt"
                                } else {
                                    "Connect Trakt"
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
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.50f)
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
                                            .heightIn(min = 48.dp)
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
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                            .testTag("settings_profile_kids_toggle_${profile.id}")
                                    ) {
                                        Text(if (profile.isKidsProfile) "Kids PG: ON" else "Kids PG: OFF")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onRequestEditProfile(profile) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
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
                                            .heightIn(min = 48.dp)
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
                        onClick = onRequestCreateProfile,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                            .testTag("settings_create_profile_button")
                    ) {
                        Text("+ Create Profile")
                    }
                    OutlinedButton(
                        onClick = onOpenProfilePicker,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                            .testTag("settings_open_whos_watching_button")
                    ) {
                        Text("Open \"Who's Watching?\"")
                    }
                }
            }
        }

        item(key = "backup_export_card") {
            SettingsCard(
                title = "Export, Backup & Reset",
                modifier = Modifier.testTag("settings_backup_export_card")
            ) {
                WatchlistImporterButtonsBlock(
                    state = state,
                    onOpenImportOverlay = onOpenImportOverlay,
                    onImportFromGoogleDrive = onImportFromGoogleDrive,
                    onExportToGoogleDrive = onExportToGoogleDrive
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onResetHomeRails,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                    ) {
                        Text("Reset Home Rails to Defaults")
                    }
                    if (state.dismissedContinueWatchingCount > 0) {
                        OutlinedButton(
                            onClick = onRestoreDismissedContinueWatching,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        ) {
                            Text("Restore Hidden Continue Watching (${state.dismissedContinueWatchingCount})")
                        }
                    }
                }
            }
        }

        item(key = "account_signout_card") {
            SettingsCard(
                title = "Account Sessions",
                modifier = Modifier.testTag("settings_account_sessions_card")
            ) {
                val gUser = state.googleUser
                Text(
                    text = buildString {
                        append("Google: ")
                        append(gUser?.email ?: "Not signed in")
                        append(" • Trakt: ")
                        append(if (state.isTraktConnected) "@${state.traktUsername ?: "Connected"}" else "Not connected")
                        append(" • vSeeBox: ")
                        append(state.vseeEmail ?: "Not linked")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenGoogleCloudSync,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                            .testTag("settings_account_open_google_sync")
                    ) {
                        Text(
                            if (gUser != null) "Manage Google & Cloud Sync"
                            else "Open Google & Cloud Sync"
                        )
                    }
                    if (state.isTraktConnected) {
                        OutlinedButton(
                            onClick = onDisconnectTrakt,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        ) {
                            Text("Disconnect Trakt")
                        }
                    }
                    if (state.vseeEmail != null) {
                        OutlinedButton(
                            onClick = onSignOutVsee,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        ) {
                            Text("Sign Out of Watch on vSeeBox")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenVseeSignIn,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        ) {
                            Text("Sign In to Watch on vSeeBox")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsPlaybackAndAutopilotSubPage(
    state: EmberUiState,
    showAdvancedSettings: Boolean,
    onBack: () -> Unit,
    onSetWatchedThreshold: (Float) -> Unit,
    onSetAutoPlayOnLaunch: (Boolean) -> Unit,
    onSetAutoScrobbleTrakt: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val backFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(SettingsSubPage.PLAYBACK_AND_AUTOPILOT.testTag),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "playback_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.PLAYBACK_AND_AUTOPILOT.title,
                subtitle = SettingsSubPage.PLAYBACK_AND_AUTOPILOT.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }

        item(key = "playback_preferences_card") {
            SettingsCard(
                title = "Playback & Watch Completion",
                modifier = Modifier.testTag("settings_playback_preferences_card")
            ) {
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
                        UserPreferencesDataStore.WATCHED_THRESHOLD_PRESETS.forEach { (value, label) ->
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
                        onCheckedChange = onSetAutoPlayOnLaunch,
                        testTag = "settings_auto_play_switch"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            text = "Tracks watch progress automatically and marks watched once ${(state.watchedThreshold * 100).toInt()}% of runtime has elapsed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SettingsFocusSwitch(
                        checked = state.autoScrobbleTrakt,
                        onCheckedChange = onSetAutoScrobbleTrakt,
                        testTag = "settings_auto_scrobble_switch"
                    )
                }
            }
        }

        item(key = "autopilot_card") {
            SettingsCard(
                title = "vSeeBox Autopilot & Accessibility",
                modifier = Modifier.testTag("settings_autopilot_card")
            ) {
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
                                "One unified Autopilot for Heat VOD splash handoff, VOD Ultra title/episode selection, and Live TV channel tuning."
                            } else {
                                "One unified Autopilot for Heat VOD splash handoff and VOD Ultra title/episode selection."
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
                                text = "Because this APK was sideloaded on Android 13+, Android TV snaps the Accessibility switch back OFF until restricted settings are allowed. Open App Info → Allow restricted settings (if shown), or unlock once over ADB:",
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
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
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
                } else if (showAdvancedSettings && state.autopilotAdbCommand.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_adb_helper_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ADB Restricted-Settings Unlock Helper",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = state.autopilotAdbCommand,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsDisplayAndScalingSubPage(
    state: EmberUiState,
    onBack: () -> Unit,
    onSetPosterScale: (Float) -> Unit,
    onSetFontScale: (Float) -> Unit,
    onResetDisplayScaling: () -> Unit
) {
    val backFocusRequester = remember { FocusRequester() }
    val posterPct = kotlin.math.round(state.posterScale * 100f).toInt()
    val fontPct = kotlin.math.round(state.fontScale * 100f).toInt()
    val previewPosterWidth = UiScalingConfig.scaledPosterWidth(
        legacyBaseDp = UiScalingConfig.LEGACY_POSTER_BASE_DP,
        posterScale = state.posterScale
    )

    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(SettingsSubPage.DISPLAY_AND_SCALING.testTag),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "display_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.DISPLAY_AND_SCALING.title,
                subtitle = SettingsSubPage.DISPLAY_AND_SCALING.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }

        item(key = "display_scaling_card") {
            SettingsCard(
                title = "Display Scaling",
                modifier = Modifier.testTag("settings_display_scaling_section")
            ) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAboutSubPage(
    state: EmberUiState,
    showAdvancedSettings: Boolean,
    onBack: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onCleanReinstallUpdate: () -> Unit
) {
    val context = LocalContext.current
    val backFocusRequester = remember { FocusRequester() }
    var activeLegalDialog by remember { mutableStateOf<String?>(null) }

    val buildDateText = remember(context) {
        runCatching {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val ts = pkgInfo.lastUpdateTime.takeIf { it > 0L } ?: pkgInfo.firstInstallTime
            if (ts > 0L) SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(ts))
            else "Current release"
        }.getOrDefault("Current release")
    }
    val deviceSummary = remember {
        val mfr = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val label = if (model.startsWith(mfr, ignoreCase = true)) model else "$mfr $model".trim()
        "${label.ifBlank { "Android TV" }} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }
    val accountSummary = remember(state.googleUser, state.activeAccountEmail, state.activeProfile, state.traktUsername) {
        buildList {
            state.googleUser?.email?.takeIf { it.isNotBlank() }?.let { add(it) }
                ?: state.activeAccountEmail.takeIf { it.isNotBlank() }?.let { add(it) }
            add("Profile: ${state.activeProfile.name}")
            if (state.isTraktConnected) add("Trakt: @${state.traktUsername ?: "active"}")
        }.joinToString(" • ")
    }

    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(SettingsSubPage.ABOUT.testTag),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "about_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.ABOUT.title,
                subtitle = SettingsSubPage.ABOUT.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }

        item(key = "about_info_card") {
            SettingsCard(
                title = "vSeeTrakr Overview",
                modifier = Modifier.testTag("settings_about_info_card")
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
                            text = "Personal TV & Movie Watchlist Tracker for Android TV",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                AboutKeyValueRow("Account", accountSummary)
                AboutKeyValueRow("Version", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                AboutKeyValueRow("Build Date", buildDateText)
                AboutKeyValueRow("Device", deviceSummary)

                Text(
                    text = "Server & API Status",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecretStatusChip("TMDB API", state.isTmdbConfigured, optional = true)
                    SecretStatusChip("OMDb API", state.isOmdbConfigured, optional = true)
                    SecretStatusChip("Cloud Sync", state.googleUser != null, optional = true)
                    SecretStatusChip("Trakt.tv", state.isTraktActive, optional = true)
                    SecretStatusChip("Watch on vSeeBox", state.vseeEmail != null, optional = true)
                }
            }
        }

        item(key = "about_updates_card") {
            SettingsCard(
                title = "App Updates",
                modifier = Modifier.testTag("settings_about_updates_card")
            ) {
                Text(
                    text = state.appUpdateError?.takeIf { it.isNotBlank() }
                        ?: state.appUpdateStatusMessage?.takeIf { it.isNotBlank() }
                        ?: "Check GitHub Releases for newer builds and automatic conflict-safe reinstall support.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!state.appUpdateError.isNullOrBlank()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    val checkBtnShape = RoundedCornerShape(12.dp)
                    Button(
                        onClick = onCheckForUpdates,
                        enabled = !state.isCheckingAppUpdate,
                        shape = checkBtnShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = checkBtnShape, focusScale = 1.0f)
                            .testTag("settings_about_check_updates_button")
                    ) {
                        StyleKitIcon(StyleKitIconToken.SYSTEM_UPDATE, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isCheckingAppUpdate) "Checking…" else "Check for Updates")
                    }
                    if (state.availableAppUpdate != null || !state.appUpdateError.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onCleanReinstallUpdate,
                            shape = checkBtnShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = checkBtnShape, focusScale = 1.0f)
                                .testTag("settings_about_clean_reinstall_button")
                        ) {
                            Text("Conflict Reinstall Backup & Update")
                        }
                    }
                }
            }
        }

        item(key = "about_legal_rows") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsHubRow(
                    title = "Privacy Policy",
                    subtitle = "How vSeeTrakr handles local Room storage, Cloud Firestore sync, and optional Trakt",
                    iconToken = StyleKitIconToken.SHIELD,
                    onClick = { activeLegalDialog = "privacy" },
                    modifier = Modifier.testTag("settings_about_privacy_row")
                )
                SettingsHubRow(
                    title = "Terms of Service",
                    subtitle = "Usage terms for personal tracking and external VOD app handoff",
                    iconToken = StyleKitIconToken.INFO,
                    onClick = { activeLegalDialog = "terms" },
                    modifier = Modifier.testTag("settings_about_terms_row")
                )
                SettingsHubRow(
                    title = "Attributions & Licenses",
                    subtitle = "TMDB API notice, OMDb ratings & open-source libraries",
                    iconToken = StyleKitIconToken.LAYERS,
                    onClick = { activeLegalDialog = "attributions" },
                    modifier = Modifier.testTag("settings_about_attributions_row")
                )
            }
        }

        item(key = "about_tmdb_credits") {
            SettingsCard(
                title = "TMDB Attribution",
                modifier = Modifier.testTag("settings_about_credits_card")
            ) {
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

        if (showAdvancedSettings) {
            item(key = "about_advanced_error_log") {
                AdvancedErrorLogCard(
                    modifier = Modifier.testTag("settings_about_error_log_card")
                )
            }
            item(key = "about_advanced_diagnostics") {
                val recentLogs = remember { DebugLogBuffer.snapshot().takeLast(6) }
                val lastCrash = remember(context) { StartupCrashStore.readLastCrash(context) }
                SettingsCard(
                    title = "Developer & Diagnostics",
                    modifier = Modifier.testTag("settings_about_advanced_diagnostics")
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SecretStatusChip("TRAKT_CLIENT_ID", state.isTraktConfigured)
                        SecretStatusChip("PKCE (No Secret Needed)", true)
                        SecretStatusChip("TMDB_API_KEY", state.isTmdbConfigured, optional = true)
                        SecretStatusChip("OMDB_API_KEY", state.isOmdbConfigured, optional = true)
                    }
                    AboutKeyValueRow(
                        "Crash Store",
                        if (lastCrash.isNullOrBlank()) "Clean (no startup crash recorded)" else "Last crash logged (${lastCrash.length} chars)"
                    )
                    AboutKeyValueRow("Debug Buffer", "${DebugLogBuffer.snapshot().size} recent entries")
                    if (recentLogs.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                recentLogs.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (activeLegalDialog != null) {
        val (dialogTitle, dialogBody) = when (activeLegalDialog) {
            "privacy" -> "Privacy Policy" to
                "vSeeTrakr stores your watchlists, watch history, ratings, and profile preferences locally on your device in an encrypted Room database and DataStore. If you sign in with Google, your non-Kids profile data syncs privately to your Cloud Firestore account. Optional Trakt.tv and Watch on vSeeBox integrations are disabled unless you explicitly enable and connect them. No advertising SDKs or third-party tracking beacons are included."
            "terms" -> "Terms of Service" to
                "vSeeTrakr is a personal media tracking companion for Android TV. It organizes watchlists, release calendars, and progress metadata and hands off playback to installed VOD apps on your device. vSeeTrakr does not host, stream, or distribute copyrighted video content."
            else -> "Attributions & Licenses" to
                "• This product uses the TMDB API but is not endorsed or certified by TMDB.\n" +
                    "• Ratings enrichment powered by OMDb when configured.\n" +
                    "• Optional watch-history sync powered by Trakt.tv API.\n" +
                    "• Built with Kotlin, Jetpack Compose, Material Design 3, Room, DataStore, Retrofit, OkHttp, Moshi, and Coil."
        }
        AlertDialog(
            onDismissRequest = { activeLegalDialog = null },
            title = { Text(dialogTitle) },
            text = {
                Text(
                    text = dialogBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { activeLegalDialog = null },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        .testTag("settings_legal_dialog_close")
                ) {
                    Text("Close")
                }
            },
            modifier = Modifier.testTag("settings_legal_dialog")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchlistImporterButtonsBlock(
    state: EmberUiState,
    onOpenImportOverlay: () -> Unit,
    onImportFromGoogleDrive: () -> Unit,
    onExportToGoogleDrive: (String, String) -> Unit
) {
    Text(
        text = "Import or export watchlists using Google Drive (when signed in) or the local PIN-protected port 8080 QR companion upload server for CSV, Trakt.tv, Watch on vSeeBox, or Custom JSON/CSV.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val defaultExportList = state.unifiedWatchlists.firstOrNull {
        !CombinedWatchlistEngine.isGuardedReadOnlySource(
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

@Composable
private fun AboutKeyValueRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun SettingsCard(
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
internal fun SecretStatusChip(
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
internal fun AccountSyncTopicChip(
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
            .heightIn(min = 48.dp)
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
internal fun SettingsFocusSwitch(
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
