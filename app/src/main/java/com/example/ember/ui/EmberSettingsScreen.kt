package com.example.ember.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.UserProfileEntity
import com.example.ember.EmberUiState
import com.example.ui.BrandEmblemRole
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.TvClickOnlyOutlinedTextField
import com.example.ui.components.attachMainPaneEntryFocus
import com.example.ui.components.safeRequestFocusAfterFrame

private data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val targetSubPage: SettingsSubPage,
    val iconToken: StyleKitIconToken,
    val expandedTopic: String? = null,
    val expandHomeWatchlists: Boolean = false
)

private val SETTINGS_SEARCH_INDEX = listOf(
    SettingsSearchEntry(
        id = "trakt",
        title = "Trakt.tv Sync (Optional)",
        subtitle = "Modules & Sync • Enable Trakt, connect, switch account, auto-scrobble & Trakt Hub",
        keywords = "trakt sync scrobble hub connect disconnect optional vip",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.LINK,
        expandedTopic = "trakt"
    ),
    SettingsSearchEntry(
        id = "google_cloud",
        title = "Google Account & Cloud Sync",
        subtitle = "Modules & Sync • Firestore sync, linked second email & QR sign-in",
        keywords = "google cloud firestore email linked second account qr sync",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.CLOUD_DONE,
        expandedTopic = "google"
    ),
    SettingsSearchEntry(
        id = "vseebox",
        title = "Watch on vSeeBox",
        subtitle = "Modules & Sync • Pair or sign out of watchonvseebox.com",
        keywords = "vseebox watchonvseebox website pair sign in",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.TV_SHOW,
        expandedTopic = "vsee"
    ),
    SettingsSearchEntry(
        id = "home_watchlists",
        title = "Configure Home Screen Watchlists",
        subtitle = "Modules & Sync • Order Home rails, default startup watchlist & Continue Watching",
        keywords = "home watchlists rails order startup default continue watching",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.WATCHLISTS,
        expandHomeWatchlists = true
    ),
    SettingsSearchEntry(
        id = "live_tv",
        title = "Live TV Guide",
        subtitle = "Modules & Sync • Show Live TV tab and channel tuner",
        keywords = "live tv guide tuner heat live ultra channel",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.LIVE_TV
    ),
    SettingsSearchEntry(
        id = "voice_search",
        title = "Voice Search App",
        subtitle = "Modules & Sync • Choose preferred voice recognizer or reset to System Default",
        keywords = "voice search mic microphone speech recognizer app reset",
        targetSubPage = SettingsSubPage.MODULES_AND_SYNC,
        iconToken = StyleKitIconToken.MIC
    ),
    SettingsSearchEntry(
        id = "error_log",
        title = "Error Log",
        subtitle = "Advanced Settings • Plain-text runtime, API, sync & parsing errors with 1-click copy",
        keywords = "error log debug crash copy clear diagnostics advanced",
        targetSubPage = SettingsSubPage.ERROR_LOG,
        iconToken = StyleKitIconToken.WARNING
    ),
    SettingsSearchEntry(
        id = "profiles",
        title = "Household Profiles & Who's Watching?",
        subtitle = "Account & Profiles • Create/edit profiles, PINs, Kids PG mode & custom avatars",
        keywords = "profiles household who watching kids pg pin avatar photo ask launch",
        targetSubPage = SettingsSubPage.ACCOUNT_AND_PROFILES,
        iconToken = StyleKitIconToken.PROFILE
    ),
    SettingsSearchEntry(
        id = "importer_backup",
        title = "Watchlist Importer & Google Drive Backup",
        subtitle = "Account & Profiles • Google Drive import/export & local QR CSV/JSON transfer",
        keywords = "import export backup google drive qr csv json watchlist",
        targetSubPage = SettingsSubPage.ACCOUNT_AND_PROFILES,
        iconToken = StyleKitIconToken.UPLOAD_FILE
    ),
    SettingsSearchEntry(
        id = "watched_threshold",
        title = "Mark as Watched Threshold",
        subtitle = "Playback & Autopilot • 80%, 85%, 90%, 95% auto-watched runtime threshold",
        keywords = "watched threshold percentage 80 85 90 95 completion playback",
        targetSubPage = SettingsSubPage.PLAYBACK_AND_AUTOPILOT,
        iconToken = StyleKitIconToken.WATCHED
    ),
    SettingsSearchEntry(
        id = "autoplay_autopilot",
        title = "Auto-Play & Accessibility Autopilot",
        subtitle = "Playback & Autopilot • Heat VOD / VOD Ultra status, restricted settings & ADB helper",
        keywords = "autoplay autopilot accessibility restricted settings app info adb heat vod ultra",
        targetSubPage = SettingsSubPage.PLAYBACK_AND_AUTOPILOT,
        iconToken = StyleKitIconToken.ACCESSIBILITY
    ),
    SettingsSearchEntry(
        id = "display_scaling",
        title = "Display Scaling (Poster & Font Size)",
        subtitle = "Display & Scaling • Poster scale slider, font scale slider, live preview & reset",
        keywords = "display scaling poster font size slider preview reset zoom",
        targetSubPage = SettingsSubPage.DISPLAY_AND_SCALING,
        iconToken = StyleKitIconToken.GRID_VIEW
    ),
    SettingsSearchEntry(
        id = "about_updates",
        title = "About, Updates, Privacy & Attributions",
        subtitle = "About • Version, device info, server status, Privacy Policy, Terms & TMDB",
        keywords = "about version build date device server status updates reinstall privacy policy terms attributions tmdb diagnostics logs",
        targetSubPage = SettingsSubPage.ABOUT,
        iconToken = StyleKitIconToken.INFO
    )
)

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
    onSelectProfile: (UserProfileEntity) -> Unit = {},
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
    onImportAvatarFromGoogleDrive: (String) -> Unit = {},
    onCleanReinstallUpdate: () -> Unit = {}
) {
    val hubListState = rememberLazyListState()
    val checkUpdatesFocusRequester = remember { FocusRequester() }
    val categoryFocusRequesters = remember {
        mapOf(
            SettingsSubPage.MODULES_AND_SYNC to FocusRequester(),
            SettingsSubPage.ACCOUNT_AND_PROFILES to FocusRequester(),
            SettingsSubPage.PLAYBACK_AND_AUTOPILOT to FocusRequester(),
            SettingsSubPage.DISPLAY_AND_SCALING to FocusRequester(),
            SettingsSubPage.ABOUT to FocusRequester()
        )
    }

    var activeSubPage by remember {
        mutableStateOf(
            if (state.expandHomeWatchlistsOnSettingsOpen) SettingsSubPage.MODULES_AND_SYNC
            else SettingsSubPage.HUB
        )
    }
    var lastOpenedCategory by remember { mutableStateOf<SettingsSubPage?>(null) }
    var modulesInitialTopic by remember { mutableStateOf<String?>(null) }
    var modulesInitialHomeWatchlistsExpanded by remember {
        mutableStateOf(state.expandHomeWatchlistsOnSettingsOpen)
    }
    var searchQuery by remember { mutableStateOf("") }
    var showAdvancedSettings by remember { mutableStateOf(false) }
    var showCreateProfileDialog by remember { mutableStateOf(false) }
    var editingSettingsProfile by remember { mutableStateOf<UserProfileEntity?>(null) }

    val enabledHomeWatchlistsCount = remember(state.homeRailConfigs, state.homeWatchlistRails, state.smartLists) {
        val baseCount = if (state.homeRailConfigs.isNotEmpty()) state.homeRailConfigs.count { it.isEnabled }
        else state.homeWatchlistRails.size
        baseCount + state.smartLists.count { it.showOnHome }
    }
    val posterPct = kotlin.math.round(state.posterScale * 100f).toInt()
    val fontPct = kotlin.math.round(state.fontScale * 100f).toInt()

    LaunchedEffect(Unit) {
        onRefreshStatus()
        if (!state.expandHomeWatchlistsOnSettingsOpen) {
            checkUpdatesFocusRequester.safeRequestFocusAfterFrame()
        }
    }

    LaunchedEffect(state.expandHomeWatchlistsOnSettingsOpen) {
        if (state.expandHomeWatchlistsOnSettingsOpen) {
            modulesInitialHomeWatchlistsExpanded = true
            modulesInitialTopic = null
            lastOpenedCategory = SettingsSubPage.MODULES_AND_SYNC
            activeSubPage = SettingsSubPage.MODULES_AND_SYNC
            onConsumeExpandHomeWatchlists()
        }
    }

    var pendingRestoreToHub by remember { mutableStateOf(false) }

    LaunchedEffect(activeSubPage, pendingRestoreToHub) {
        if (activeSubPage == SettingsSubPage.HUB && pendingRestoreToHub) {
            pendingRestoreToHub = false
            val targetRestore = lastOpenedCategory
            if (targetRestore != null) {
                categoryFocusRequesters[targetRestore].safeRequestFocusAfterFrame()
            } else {
                checkUpdatesFocusRequester.safeRequestFocusAfterFrame()
            }
        }
    }

    val returnToHub: () -> Unit = {
        activeSubPage = SettingsSubPage.HUB
        modulesInitialTopic = null
        modulesInitialHomeWatchlistsExpanded = false
        pendingRestoreToHub = true
    }

    BackHandler(enabled = activeSubPage != SettingsSubPage.HUB && !showCreateProfileDialog && editingSettingsProfile == null) {
        returnToHub()
    }

    when (activeSubPage) {
        SettingsSubPage.HUB -> {
            val trimmedQuery = searchQuery.trim()
            val searchMatches = remember(trimmedQuery) {
                if (trimmedQuery.isEmpty()) emptyList()
                else {
                    val tokens = trimmedQuery.lowercase().split(" ").filter { it.isNotBlank() }
                    SETTINGS_SEARCH_INDEX.filter { entry ->
                        val haystack = "${entry.title} ${entry.subtitle} ${entry.keywords}".lowercase()
                        tokens.all { haystack.contains(it) }
                    }
                }
            }

            LazyColumn(
                state = hubListState,
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("ember_settings_screen"),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "settings_hub_header") {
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
                                text = "Account, sync & device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Top Row 1: Check for updates (first focusable item on Settings entry)
                item(key = "settings_top_check_updates") {
                    val updateStatusLabel = when {
                        state.isCheckingAppUpdate -> "Checking…"
                        state.availableAppUpdate != null -> "Update ${state.availableAppUpdate.displayVersion}"
                        else -> "v${BuildConfig.VERSION_NAME}"
                    }
                    SettingsHubRow(
                        title = "Check for updates",
                        subtitle = state.appUpdateStatusMessage?.takeIf { it.isNotBlank() }
                            ?: "Installed v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        iconToken = StyleKitIconToken.SYSTEM_UPDATE,
                        trailingStatus = updateStatusLabel,
                        trailingStatusActive = state.availableAppUpdate != null,
                        showChevron = false,
                        enabled = !state.isCheckingAppUpdate,
                        onClick = onCheckForUpdates,
                        modifier = Modifier
                            .attachMainPaneEntryFocus()
                            .focusRequester(checkUpdatesFocusRequester)
                            .testTag("settings_check_updates_button")
                    )
                }

                // Top Row 2: Search settings (click/OK only to open soft keyboard)
                item(key = "settings_top_search") {
                    TvClickOnlyOutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        leadingIcon = {
                            StyleKitIcon(
                                token = StyleKitIconToken.SEARCH,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        placeholder = { Text("Search settings") },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("settings_search_clear_button")
                                ) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.CLEAR,
                                        contentDescription = "Clear settings search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("settings_search_input")
                    )
                }

                // Live filtered search jump rows when query is entered
                if (trimmedQuery.isNotEmpty()) {
                    if (searchMatches.isEmpty()) {
                        item(key = "settings_search_empty") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_search_empty_state")
                            ) {
                                Text(
                                    text = "No settings match \"$trimmedQuery\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(
                            count = searchMatches.size,
                            key = { idx -> "search_hit_${searchMatches[idx].id}" }
                        ) { idx ->
                            val hit = searchMatches[idx]
                            SettingsHubRow(
                                title = hit.title,
                                subtitle = hit.subtitle,
                                iconToken = hit.iconToken,
                                onClick = {
                                    modulesInitialTopic = hit.expandedTopic
                                    modulesInitialHomeWatchlistsExpanded = hit.expandHomeWatchlists
                                    lastOpenedCategory = hit.targetSubPage
                                    activeSubPage = hit.targetSubPage
                                },
                                modifier = Modifier.testTag("settings_search_result_${hit.id}")
                            )
                        }
                    }
                }

                // Top Row 3: Show advanced settings toggle
                item(key = "settings_top_advanced") {
                    SettingsHubRow(
                        title = "Show advanced settings",
                        subtitle = if (showAdvancedSettings) {
                            "Developer diagnostics, API key statuses & ADB unlock helper are visible"
                        } else {
                            "Reveal developer diagnostics, API key statuses & ADB unlock helper"
                        },
                        iconToken = StyleKitIconToken.FILTER,
                        showChevron = false,
                        onClick = { showAdvancedSettings = !showAdvancedSettings },
                        trailingContent = {
                            SettingsFocusSwitch(
                                checked = showAdvancedSettings,
                                onCheckedChange = { showAdvancedSettings = it },
                                testTag = "settings_advanced_toggle_switch"
                            )
                        },
                        modifier = Modifier.testTag("settings_advanced_toggle_row")
                    )
                }

                // Category 1: Modules & Sync
                item(key = "settings_cat_modules_sync") {
                    val syncBadge = when {
                        state.googleUser != null && state.isTraktActive -> "Cloud + Trakt"
                        state.googleUser != null -> "Cloud Synced"
                        state.isTraktActive -> "Trakt Active"
                        else -> "$enabledHomeWatchlistsCount Rails"
                    }
                    SettingsHubRow(
                        title = SettingsSubPage.MODULES_AND_SYNC.title,
                        subtitle = SettingsSubPage.MODULES_AND_SYNC.subtitle,
                        iconToken = StyleKitIconToken.SYNC,
                        trailingStatus = syncBadge,
                        trailingStatusActive = state.googleUser != null || state.isTraktActive,
                        onClick = {
                            modulesInitialTopic = null
                            modulesInitialHomeWatchlistsExpanded = false
                            lastOpenedCategory = SettingsSubPage.MODULES_AND_SYNC
                            activeSubPage = SettingsSubPage.MODULES_AND_SYNC
                        },
                        modifier = Modifier
                            .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.MODULES_AND_SYNC))
                            .testTag("settings_cat_modules_sync")
                    )
                }

                // Category 2: Account & Profiles
                item(key = "settings_cat_account_profiles") {
                    SettingsHubRow(
                        title = SettingsSubPage.ACCOUNT_AND_PROFILES.title,
                        subtitle = SettingsSubPage.ACCOUNT_AND_PROFILES.subtitle,
                        iconToken = StyleKitIconToken.PROFILE,
                        trailingStatus = "${state.activeProfile.name} (${state.profiles.size})",
                        trailingStatusActive = state.profiles.size > 1 || state.showProfilePickerOnLaunch,
                        onClick = {
                            lastOpenedCategory = SettingsSubPage.ACCOUNT_AND_PROFILES
                            activeSubPage = SettingsSubPage.ACCOUNT_AND_PROFILES
                        },
                        modifier = Modifier
                            .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.ACCOUNT_AND_PROFILES))
                            .testTag("settings_cat_account_profiles")
                    )
                }

                // Category 3: Playback & Autopilot
                item(key = "settings_cat_playback_autopilot") {
                    SettingsHubRow(
                        title = SettingsSubPage.PLAYBACK_AND_AUTOPILOT.title,
                        subtitle = SettingsSubPage.PLAYBACK_AND_AUTOPILOT.subtitle,
                        iconToken = StyleKitIconToken.ACCESSIBILITY,
                        trailingStatus = if (state.isAutopilotEnabled) "Autopilot On" else "Autopilot Off",
                        trailingStatusActive = state.isAutopilotEnabled,
                        onClick = {
                            lastOpenedCategory = SettingsSubPage.PLAYBACK_AND_AUTOPILOT
                            activeSubPage = SettingsSubPage.PLAYBACK_AND_AUTOPILOT
                        },
                        modifier = Modifier
                            .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.PLAYBACK_AND_AUTOPILOT))
                            .testTag("settings_cat_playback_autopilot")
                    )
                }

                // Category 4: Display & Scaling
                item(key = "settings_cat_display_scaling") {
                    SettingsHubRow(
                        title = SettingsSubPage.DISPLAY_AND_SCALING.title,
                        subtitle = SettingsSubPage.DISPLAY_AND_SCALING.subtitle,
                        iconToken = StyleKitIconToken.GRID_VIEW,
                        trailingStatus = "$posterPct% / $fontPct%",
                        trailingStatusActive = false,
                        onClick = {
                            lastOpenedCategory = SettingsSubPage.DISPLAY_AND_SCALING
                            activeSubPage = SettingsSubPage.DISPLAY_AND_SCALING
                        },
                        modifier = Modifier
                            .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.DISPLAY_AND_SCALING))
                            .testTag("settings_cat_display_scaling")
                    )
                }

                // Category 5: About
                item(key = "settings_cat_about") {
                    SettingsHubRow(
                        title = SettingsSubPage.ABOUT.title,
                        subtitle = SettingsSubPage.ABOUT.subtitle,
                        iconToken = StyleKitIconToken.INFO,
                        trailingStatus = "v${BuildConfig.VERSION_NAME}",
                        trailingStatusActive = false,
                        onClick = {
                            lastOpenedCategory = SettingsSubPage.ABOUT
                            activeSubPage = SettingsSubPage.ABOUT
                        },
                        modifier = Modifier
                            .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.ABOUT))
                            .testTag("settings_cat_about")
                    )
                }

                // Optional Advanced Diagnostics & Error Log shortcuts when Show advanced settings is ON
                if (showAdvancedSettings) {
                    item(key = "settings_cat_error_log") {
                        SettingsHubRow(
                            title = SettingsSubPage.ERROR_LOG.title,
                            subtitle = SettingsSubPage.ERROR_LOG.subtitle,
                            iconToken = StyleKitIconToken.ERROR_OUTLINE,
                            trailingStatus = "${com.example.diagnostics.ErrorLogStore.entryCount()} logged",
                            trailingStatusActive = com.example.diagnostics.ErrorLogStore.entryCount() > 0,
                            onClick = {
                                lastOpenedCategory = SettingsSubPage.ERROR_LOG
                                activeSubPage = SettingsSubPage.ERROR_LOG
                            },
                            modifier = Modifier
                                .focusRequester(categoryFocusRequesters.getValue(SettingsSubPage.ERROR_LOG))
                                .testTag("settings_cat_error_log")
                        )
                    }
                    item(key = "settings_cat_advanced_diagnostics") {
                        SettingsHubRow(
                            title = "Developer & Diagnostics",
                            subtitle = "Secret key statuses, crash store & recent debug logs (inside About)",
                            iconToken = StyleKitIconToken.WARNING,
                            trailingStatus = "Advanced",
                            trailingStatusActive = true,
                            onClick = {
                                lastOpenedCategory = SettingsSubPage.ABOUT
                                activeSubPage = SettingsSubPage.ABOUT
                            },
                            modifier = Modifier.testTag("settings_cat_advanced_diagnostics")
                        )
                    }
                }
            }
        }

        SettingsSubPage.MODULES_AND_SYNC -> {
            SettingsModulesAndSyncSubPage(
                state = state,
                showAdvancedSettings = showAdvancedSettings,
                initialExpandedTopic = modulesInitialTopic,
                initialHomeWatchlistsExpanded = modulesInitialHomeWatchlistsExpanded,
                onBack = returnToHub,
                onConnectTrakt = onConnectTrakt,
                onDisconnectTrakt = onDisconnectTrakt,
                onRefreshTrakt = onRefreshTrakt,
                onSetAutoScrobbleTrakt = onSetAutoScrobbleTrakt,
                onSetShowTraktHub = onSetShowTraktHub,
                onSetTraktSyncEnabled = onSetTraktSyncEnabled,
                onSwitchTraktAccount = onSwitchTraktAccount,
                onSignInGoogle = onSignInGoogle,
                onOpenGoogleSignInFallback = onOpenGoogleSignInFallback,
                onStartGoogleDeviceQr = onStartGoogleDeviceQr,
                onSignOutGoogle = onSignOutGoogle,
                onSyncCloudNow = onSyncCloudNow,
                onSwitchGoogleAccount = onSwitchGoogleAccount,
                onAddLinkedEmail = onAddLinkedEmail,
                onSwitchActiveEmail = onSwitchActiveEmail,
                onUnlinkEmail = onUnlinkEmail,
                onOpenVseeSignIn = onOpenVseeSignIn,
                onSignOutVsee = onSignOutVsee,
                onOpenImportOverlay = onOpenImportOverlay,
                onImportFromGoogleDrive = onImportFromGoogleDrive,
                onExportToGoogleDrive = onExportToGoogleDrive,
                onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                onToggleSmartListOnHome = onToggleSmartListOnHome,
                onMoveHomeWatchlistRail = onMoveHomeWatchlistRail,
                onResetHomeRails = onResetHomeRails,
                onOpenBuiltinRail = onOpenBuiltinRail,
                onOpenManageLists = onOpenManageLists,
                onRestoreDismissedContinueWatching = onRestoreDismissedContinueWatching,
                onSetDefaultStartupWatchlist = onSetDefaultStartupWatchlist,
                onSetLiveTvEnabled = onSetLiveTvEnabled,
                onSetPreferredVoiceApp = onSetPreferredVoiceApp,
                onResetPreferredVoiceApp = onResetPreferredVoiceApp
            )
        }

        SettingsSubPage.ACCOUNT_AND_PROFILES -> {
            SettingsAccountAndProfilesSubPage(
                state = state,
                onBack = returnToHub,
                onConnectTrakt = onConnectTrakt,
                onDisconnectTrakt = onDisconnectTrakt,
                onSignInGoogle = onSignInGoogle,
                onSignOutGoogle = onSignOutGoogle,
                onOpenVseeSignIn = onOpenVseeSignIn,
                onSignOutVsee = onSignOutVsee,
                onOpenProfilePicker = onOpenProfilePicker,
                onSelectProfile = onSelectProfile,
                onRequestCreateProfile = { showCreateProfileDialog = true },
                onRequestEditProfile = { editingSettingsProfile = it },
                onDeleteProfile = onDeleteProfile,
                onSetShowProfilePickerOnLaunch = onSetShowProfilePickerOnLaunch,
                onSetProfileKidsMode = onSetProfileKidsMode,
                onOpenImportOverlay = onOpenImportOverlay,
                onImportFromGoogleDrive = onImportFromGoogleDrive,
                onExportToGoogleDrive = onExportToGoogleDrive,
                onResetHomeRails = onResetHomeRails,
                onRestoreDismissedContinueWatching = onRestoreDismissedContinueWatching,
                onOpenGoogleCloudSync = {
                    modulesInitialTopic = "google"
                    modulesInitialHomeWatchlistsExpanded = false
                    lastOpenedCategory = SettingsSubPage.MODULES_AND_SYNC
                    activeSubPage = SettingsSubPage.MODULES_AND_SYNC
                }
            )
        }

        SettingsSubPage.PLAYBACK_AND_AUTOPILOT -> {
            SettingsPlaybackAndAutopilotSubPage(
                state = state,
                showAdvancedSettings = showAdvancedSettings,
                onBack = returnToHub,
                onSetWatchedThreshold = onSetWatchedThreshold,
                onSetAutoPlayOnLaunch = onSetAutoPlayOnLaunch,
                onSetAutoScrobbleTrakt = onSetAutoScrobbleTrakt,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenAppInfo = onOpenAppInfo
            )
        }

        SettingsSubPage.DISPLAY_AND_SCALING -> {
            SettingsDisplayAndScalingSubPage(
                state = state,
                onBack = returnToHub,
                onSetPosterScale = onSetPosterScale,
                onSetFontScale = onSetFontScale,
                onResetDisplayScaling = onResetDisplayScaling
            )
        }

        SettingsSubPage.ABOUT -> {
            SettingsAboutSubPage(
                state = state,
                showAdvancedSettings = showAdvancedSettings,
                onBack = returnToHub,
                onCheckForUpdates = onCheckForUpdates,
                onCleanReinstallUpdate = onCleanReinstallUpdate
            )
        }

        SettingsSubPage.ERROR_LOG -> {
            SettingsErrorLogSubPage(
                onBack = returnToHub
            )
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
