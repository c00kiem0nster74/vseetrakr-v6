package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.AuthScreen
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbApi
import com.example.data.remote.TmdbApi
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.WatchOnVseeBoxApi
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.MediaHubRepository
import com.example.model.UiState
import com.example.model.VodTitle
import com.example.ui.MainViewModel
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.LiveTvScreen
import com.example.ui.screens.MediaDetailScreen
import com.example.ui.screens.ProfilesSettingsScreen
import com.example.ui.screens.UpNextHistoryScreen
import com.example.ui.screens.WatchlistsScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    LIVE_TV(R.string.nav_live_tv, Icons.Filled.LiveTv, Icons.Outlined.LiveTv, "nav_live_tv"),
    CALENDAR(R.string.nav_calendar, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_calendar"),
    WATCHLISTS(R.string.nav_watchlists, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "nav_watchlists"),
    UP_NEXT(R.string.nav_up_next, Icons.Filled.PlayCircle, Icons.Outlined.PlayCircle, "nav_up_next"),
    PROFILES(R.string.nav_profiles, Icons.Filled.Person, Icons.Outlined.Person, "nav_profiles")
}

@Composable
fun VSeeTrakrRoot(
    onDarkModeChanged: (Boolean) -> Unit
) {
    var initAttempt by remember { mutableStateOf(0) }
    val firebaseAuth = remember(initAttempt) {
        runCatching { Firebase.auth }.getOrNull()
    }

    if (firebaseAuth == null) {
        LaunchedEffect(Unit) { onDarkModeChanged(true) }
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Cloud services are still initializing on this TV. Select Retry to continue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { initAttempt++ },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("firebase_retry_button")
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
        return
    }

    var currentUser by remember(firebaseAuth) { mutableStateOf(firebaseAuth.currentUser) }
    DisposableEffect(firebaseAuth) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        firebaseAuth.addAuthStateListener(listener)
        onDispose { firebaseAuth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        LaunchedEffect(Unit) { onDarkModeChanged(true) }
        AuthScreen(onAuthSuccess = { currentUser = firebaseAuth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedAppShell(
                currentUserId = user.uid,
                displayName = user.displayName ?: user.email ?: "vSeeBox Viewer",
                userEmail = user.email,
                onDarkModeChanged = onDarkModeChanged
            )
        }
    }
}

@Composable
internal fun AuthenticatedAppShell(
    currentUserId: String,
    displayName: String,
    userEmail: String?,
    onDarkModeChanged: (Boolean) -> Unit
) {
    val vm: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val prefs = UserPreferencesDataStore(app)
                val dao = VSeeTrakrDatabase.getInstance(app).dao()
                val tmdb = TmdbApi()
                val omdb = OmdbApi()
                val vsee = WatchOnVseeBoxApi()
                val traktAuth = TraktAuthManager(prefs)
                val traktHub = TraktHubManager(traktAuth)
                val firestoreRepo = FirestoreSyncRepository(app)
                val mediaRepo = MediaHubRepository(app, vsee, tmdb, traktHub, firestoreRepo, dao, omdb)
                MainViewModel(
                    appContext = app,
                    currentUserId = currentUserId,
                    displayName = displayName,
                    firestoreRepo = firestoreRepo,
                    mediaRepo = mediaRepo,
                    tmdbApi = tmdb,
                    traktAuth = traktAuth,
                    traktHub = traktHub,
                    prefs = prefs,
                    omdbApi = omdb
                )
            }
        }
    )

    val darkMode by vm.darkModeEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(darkMode) { onDarkModeChanged(darkMode) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshUpNextOnAppOpen()
                vm.refreshAutopilotServiceStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    // Ember-style full-screen Title Overlay so closing details returns cleanly to the exact scroll & focus position
    var overlayTitle by remember { mutableStateOf<VodTitle?>(null) }

    val openTitleDetailOverlay: (VodTitle) -> Unit = { title ->
        vm.openMediaDetail(title)
        overlayTitle = title
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }
    LaunchedEffect(Unit) {
        vm.beamedNavigationEvents.collect { beamedTitle ->
            openTitleDetailOverlay(beamedTitle)
        }
    }

    // Back from overlay closes overlay; Back from any non-Home tab returns to Home
    BackHandler(enabled = overlayTitle != null) {
        overlayTitle = null
    }
    BackHandler(enabled = overlayTitle == null && currentTab != AppTab.HOME) {
        currentTab = AppTab.HOME
    }

    val accountState by vm.accountState.collectAsStateWithLifecycle()
    val profilesState by vm.profilesState.collectAsStateWithLifecycle()
    val watchlistsState by vm.watchlistsState.collectAsStateWithLifecycle()
    val watchlistItemsState by vm.watchlistItemsState.collectAsStateWithLifecycle()
    val watchedHistoryState by vm.watchedHistoryState.collectAsStateWithLifecycle()
    val episodeProgressState by vm.episodeProgressState.collectAsStateWithLifecycle()

    val account = (accountState as? UiState.Success)?.data
    val profiles = (profilesState as? UiState.Success)?.data.orEmpty()
    val watchlists = (watchlistsState as? UiState.Success)?.data.orEmpty()
    val watchlistItems = (watchlistItemsState as? UiState.Success)?.data.orEmpty()
    val watchedHistory = (watchedHistoryState as? UiState.Success)?.data.orEmpty()
    val episodeProgress = (episodeProgressState as? UiState.Success)?.data.orEmpty()

    val activeProfileId by vm.activeProfileId.collectAsStateWithLifecycle()
    val activeProfileName = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId }?.name
    }
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val pendingSyncCount by vm.pendingSyncCount.collectAsStateWithLifecycle()
    val pinnedOfflineTitles by vm.pinnedOfflineTitles.collectAsStateWithLifecycle()
    val isTraktConnected by vm.isTraktConnected.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val catalogResults by vm.catalogResults.collectAsStateWithLifecycle()
    val isCatalogLoading by vm.isCatalogLoading.collectAsStateWithLifecycle()
    val catalogWarning by vm.catalogWarning.collectAsStateWithLifecycle()
    val availableGenres by vm.availableGenres.collectAsStateWithLifecycle()
    val recommendations by vm.recommendations.collectAsStateWithLifecycle()
    val affinityProfile by vm.affinityProfile.collectAsStateWithLifecycle()
    val enrichedUpNext by vm.enrichedUpNext.collectAsStateWithLifecycle()
    val upNextViewMode by vm.upNextViewMode.collectAsStateWithLifecycle()
    val calendarEntries by vm.calendarEntries.collectAsStateWithLifecycle()
    val isCalendarLoading by vm.isCalendarLoading.collectAsStateWithLifecycle()
    val detailState by vm.detailState.collectAsStateWithLifecycle()
    val traktPairing by vm.traktPairing.collectAsStateWithLifecycle()
    val activeSession by vm.activeSession.collectAsStateWithLifecycle()
    val updateFeedUrl by vm.updateFeedUrl.collectAsStateWithLifecycle()
    val lastUpdateCheckMs by vm.lastUpdateCheckMs.collectAsStateWithLifecycle()
    val updateCheckState by vm.updateCheckState.collectAsStateWithLifecycle()
    val importState by vm.importState.collectAsStateWithLifecycle()
    val tvPreviewLandscape by vm.tvPreviewLandscape.collectAsStateWithLifecycle()
    val vodLaunchMode by vm.vodLaunchMode.collectAsStateWithLifecycle()
    val autoPlayOnLaunch by vm.autoPlayOnLaunch.collectAsStateWithLifecycle()
    val tvReceiverEnabled by vm.tvReceiverEnabled.collectAsStateWithLifecycle()
    val incomingTvCommand by vm.incomingTvCommand.collectAsStateWithLifecycle()
    val homeWatchlistIds by vm.homeWatchlistIds.collectAsStateWithLifecycle()
    val isAutopilotServiceEnabled by vm.isAutopilotServiceEnabled.collectAsStateWithLifecycle()
    val activeAutopilotJob by vm.activeAutopilotJob.collectAsStateWithLifecycle()
    val autopilotSetupPrompt by vm.autopilotSetupPrompt.collectAsStateWithLifecycle()

    // Live TV state
    val liveSlots by vm.liveSlots.collectAsStateWithLifecycle()
    val isLiveLoading by vm.isLiveLoading.collectAsStateWithLifecycle()
    val liveError by vm.liveError.collectAsStateWithLifecycle()
    val liveCategory by vm.liveCategory.collectAsStateWithLifecycle()
    val liveSearchQuery by vm.liveSearchQuery.collectAsStateWithLifecycle()
    val starredLiveSlugs by vm.starredLiveSlugs.collectAsStateWithLifecycle()

    // Autopilot Setup Prompt (triggered for VOD Ultra when Accessibility service is off)
    autopilotSetupPrompt?.let { prompt ->
        val epLabel = if (prompt.season != null && prompt.episode != null) {
            " • S%02dE%02d".format(prompt.season, prompt.episode)
        } else ""
        AlertDialog(
            onDismissRequest = vm::dismissAutopilotSetupPrompt,
            modifier = Modifier.testTag("autopilot_setup_dialog"),
            title = {
                Text(
                    text = "Enable VOD Ultra Autopilot",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Turn on vSeeTrakr Autopilot in Android Accessibility Settings to automatically search and open '${prompt.item.title}'$epLabel directly inside ${prompt.target.displayName} (and auto-tune Live TV).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Quick Setup on vSeeBox / Android TV:",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("1. Select Open Accessibility Settings below.", style = MaterialTheme.typography.bodySmall)
                            Text("2. Open Services / Downloaded apps → vSeeTrakr Autopilot.", style = MaterialTheme.typography.bodySmall)
                            Text("3. Toggle it ON, then press Back to return.", style = MaterialTheme.typography.bodySmall)
                            if (vm.isRestrictedAccessibility) {
                                Text(
                                    text = "Android 13+ note: If the switch is greyed out on a sideloaded APK, allow restricted settings in App Info or install via an app installer.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = vm::launchManuallyFromPrompt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("autopilot_manual_fallback_button")
                    ) {
                        Text("Open ${prompt.target.displayName} Manually")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = vm::openAccessibilityFromPrompt,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("autopilot_open_settings_button")
                ) {
                    Text(stringResource(R.string.open_accessibility_settings))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = vm::dismissAutopilotSetupPrompt,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val remoteHints = remember(currentTab, overlayTitle) {
        when {
            overlayTitle != null -> listOf(
                "◀▶▲▼" to "Navigate",
                "OK" to "Watch / Toggle",
                "BACK" to "Close Title"
            )
            currentTab == AppTab.LIVE_TV -> listOf(
                "◀▶▲▼" to "Browse",
                "OK" to "Tune Channel",
                "HOLD OK" to "Star Channel",
                "BACK" to "Home"
            )
            currentTab == AppTab.HOME -> listOf(
                "◀▶▲▼" to "Browse",
                "OK" to "Details / Play",
                "HOLD OK" to "Quick Actions"
            )
            else -> listOf(
                "◀▶▲▼" to "Browse",
                "OK" to "Select",
                "BACK" to "Home"
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useTvShell = maxWidth >= 600.dp || tvPreviewLandscape

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useTvShell && overlayTitle == null) {
                    NavigationBar(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .tvSelectionOutline(selected = selected, shape = RoundedCornerShape(14.dp))
                                    .testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                // Main persistent shell (remains mounted underneath Title Overlay so scroll & state are preserved)
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useTvShell) {
                        EmberTvSidebar(
                            current = currentTab,
                            accountLabel = activeProfileName ?: displayName,
                            accountSubLabel = userEmail ?: "Synced",
                            onPreview = { tab ->
                                if (overlayTitle == null) currentTab = tab
                            },
                            onNavigate = { tab ->
                                overlayTitle = null
                                currentTab = tab
                            },
                            onAccountClick = {
                                overlayTitle = null
                                currentTab = AppTab.PROFILES
                            }
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        // Incoming Play-on-TV banner
                        AnimatedVisibility(
                            visible = incomingTvCommand != null,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            incomingTvCommand?.let { cmd ->
                                val epLabel = if (cmd.seasonNumber > 0L && cmd.episodeNumber > 0L) {
                                    " • S%02dE%02d".format(cmd.seasonNumber, cmd.episodeNumber)
                                } else ""
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    tonalElevation = 4.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("incoming_play_on_tv_banner")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cast,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Beamed from ${cmd.sourceDeviceName}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                            )
                                            Text(
                                                text = "${cmd.title}$epLabel",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Button(
                                            onClick = vm::acceptIncomingTvCommand,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("accept_incoming_tv_button")
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Open Now")
                                        }
                                        IconButton(
                                            onClick = vm::dismissIncomingTvCommand,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("dismiss_incoming_tv_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Dismiss beamed request",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (currentTab) {
                                AppTab.HOME -> {
                                    DiscoverScreen(
                                        activeProfileId = activeProfileId,
                                        filter = filter,
                                        catalogResults = catalogResults,
                                        isCatalogLoading = isCatalogLoading,
                                        catalogWarning = catalogWarning,
                                        availableGenres = availableGenres,
                                        recommendations = recommendations,
                                        affinityProfile = affinityProfile,
                                        upNextItems = enrichedUpNext,
                                        watchlists = watchlists,
                                        watchlistEntries = watchlistItems,
                                        homeWatchlistIds = homeWatchlistIds,
                                        watchedRecords = watchedHistory.filter { it.profileId == activeProfileId },
                                        isOnline = isOnline,
                                        pendingSyncCount = pendingSyncCount,
                                        isTmdbConfigured = vm.isTmdbConfigured,
                                        activeSession = activeSession,
                                        onQueryChange = vm::updateSearchQuery,
                                        onUpdateFilter = vm::updateFilter,
                                        onResetFilters = vm::resetFilters,
                                        onRefresh = vm::refreshDiscoverAndUpNext,
                                        onOpenDetail = openTitleDetailOverlay,
                                        onAddToWatchlist = vm::addToWatchlist,
                                        onCreateWatchlistAndAdd = vm::createWatchlistAndAdd,
                                        onNavigateToWatchlists = { currentTab = AppTab.WATCHLISTS },
                                        onLaunchAutoVod = { title, season, episode ->
                                            vm.launchAutoVod(title, season, episode)
                                        },
                                        onLaunchVod = { target, title, season, episode ->
                                            vm.launchOnVodApp(target, title, season, episode)
                                        },
                                        onPlayOnTv = { title, season, episode, epTitle ->
                                            vm.beamPlayOnTv(title, season = season, episode = episode, episodeTitle = epTitle)
                                        },
                                        onToggleEpisodeWatched = vm::toggleEpisodeWatched,
                                        onDismissUpNext = vm::dismissUpNextShow,
                                        onDismissRecommended = vm::dismissRecommendedItem,
                                        onShowMessage = vm::emitSnackbarMessage,
                                        onStopActiveSession = vm::stopActiveWatchSession
                                    )
                                }

                                AppTab.LIVE_TV -> {
                                    LiveTvScreen(
                                        slots = liveSlots,
                                        isLoading = isLiveLoading,
                                        errorMessage = liveError,
                                        selectedCategory = liveCategory,
                                        searchQuery = liveSearchQuery,
                                        starredSlugs = starredLiveSlugs,
                                        isAutopilotEnabled = isAutopilotServiceEnabled,
                                        onSelectCategory = vm::selectLiveCategory,
                                        onQueryChange = vm::updateLiveSearchQuery,
                                        onRefresh = { vm.refreshLiveTvNow(showToast = true) },
                                        onToggleStar = vm::toggleStarLiveChannel,
                                        onTuneChannel = vm::tuneLiveChannel,
                                        onShowMessage = vm::emitSnackbarMessage
                                    )
                                }

                                AppTab.CALENDAR -> {
                                    CalendarScreen(
                                        entries = calendarEntries,
                                        isLoading = isCalendarLoading,
                                        onRefresh = vm::refreshCalendarNow,
                                        onOpenDetail = openTitleDetailOverlay,
                                        onLaunchAutoVod = { title, season, episode ->
                                            vm.launchAutoVod(title, season, episode)
                                        },
                                        onLaunchVod = { target, title, season, episode ->
                                            vm.launchOnVodApp(target, title, season, episode)
                                        },
                                        onPlayOnTv = { title, season, episode, epTitle ->
                                            vm.beamPlayOnTv(title, season = season, episode = episode, episodeTitle = epTitle)
                                        },
                                        onToggleEpisodeWatched = vm::toggleEpisodeWatched
                                    )
                                }

                                AppTab.WATCHLISTS -> {
                                    WatchlistsScreen(
                                        activeProfileId = activeProfileId,
                                        watchlists = watchlists,
                                        watchlistEntries = watchlistItems,
                                        homeWatchlistIds = homeWatchlistIds,
                                        onRefresh = vm::refreshWatchlistsNow,
                                        onToggleShowOnHome = vm::toggleWatchlistOnHome,
                                        onCreateWatchlist = vm::createWatchlist,
                                        onDeleteWatchlist = vm::deleteWatchlist,
                                        onRemoveEntry = vm::removeFromWatchlist,
                                        onCacheWatchlistOffline = vm::cacheWatchlistForTravel,
                                        onOpenDetail = openTitleDetailOverlay,
                                        onLaunchAutoVod = { title, season, episode ->
                                            vm.launchAutoVod(title, season, episode)
                                        }
                                    )
                                }

                                AppTab.UP_NEXT -> {
                                    UpNextHistoryScreen(
                                        activeProfileId = activeProfileId,
                                        traktUpNext = enrichedUpNext,
                                        watchedHistory = watchedHistory,
                                        pinnedOfflineTitles = pinnedOfflineTitles,
                                        isTraktConnected = isTraktConnected,
                                        viewMode = upNextViewMode,
                                        onChangeViewMode = vm::setUpNextViewMode,
                                        onRefreshUpNext = { vm.refreshUpNextNow(showToast = true) },
                                        onDismissUpNext = vm::dismissUpNextShow,
                                        onOpenDetail = openTitleDetailOverlay,
                                        onLaunchAutoVod = { title, season, episode ->
                                            vm.launchAutoVod(title, season, episode)
                                        },
                                        onLaunchVod = { target, title, season, episode ->
                                            vm.launchOnVodApp(target, title, season, episode)
                                        },
                                        onPlayOnTv = { title, season, episode, epTitle ->
                                            vm.beamPlayOnTv(title, season = season, episode = episode, episodeTitle = epTitle)
                                        },
                                        onToggleEpisodeWatched = vm::toggleEpisodeWatched
                                    )
                                }

                                AppTab.PROFILES -> {
                                    ProfilesSettingsScreen(
                                        userAccount = account,
                                        profiles = profiles,
                                        activeProfileId = activeProfileId,
                                        watchlists = watchlists,
                                        isTraktConnected = isTraktConnected,
                                        traktPairing = traktPairing,
                                        darkModeEnabled = darkMode,
                                        tvPreviewLandscape = tvPreviewLandscape,
                                        vodLaunchMode = vodLaunchMode,
                                        autoPlayOnLaunch = autoPlayOnLaunch,
                                        tvReceiverEnabled = tvReceiverEnabled,
                                        isAutopilotServiceEnabled = isAutopilotServiceEnabled,
                                        activeAutopilotJob = activeAutopilotJob,
                                        pendingSyncCount = pendingSyncCount,
                                        isTmdbConfigured = vm.isTmdbConfigured,
                                        isTraktConfigured = vm.isTraktConfigured,
                                        isOmdbConfigured = vm.isOmdbConfigured,
                                        updateFeedUrl = updateFeedUrl,
                                        lastUpdateCheckMs = lastUpdateCheckMs,
                                        updateCheckState = updateCheckState,
                                        importState = importState,
                                        onSwitchProfile = vm::switchHouseholdProfile,
                                        onCreateProfile = vm::createHouseholdProfile,
                                        onStartTraktPairing = vm::startTraktDevicePairing,
                                        onCancelTraktPairing = vm::cancelTraktPairing,
                                        onDisconnectTrakt = vm::disconnectTrakt,
                                        onStartTraktWatchlistImport = vm::startTraktWatchlistImport,
                                        onStartFileWatchlistImport = vm::startFileWatchlistImport,
                                        onConfirmWatchlistImport = vm::confirmWatchlistImport,
                                        onDismissWatchlistImport = vm::dismissWatchlistImport,
                                        onToggleDarkMode = vm::toggleDarkMode,
                                        onToggleTvPreviewLandscape = vm::toggleTvPreviewLandscape,
                                        onToggleNotifications = vm::toggleNotifications,
                                        onSelectPreferredVodApp = vm::updatePreferredVodApp,
                                        onSelectVodLaunchMode = vm::updateVodLaunchMode,
                                        onToggleAutoPlayOnLaunch = vm::toggleAutoPlayOnLaunch,
                                        onToggleTvReceiverMode = vm::toggleTvReceiverMode,
                                        onOpenAccessibilitySettings = vm::openAccessibilitySettings,
                                        onCancelAutopilot = vm::cancelRunningAutopilot,
                                        onCheckNewEpisodesNow = vm::checkNewEpisodesNow,
                                        onSaveUpdateFeedUrl = vm::setUpdateFeedUrl,
                                        onCheckForUpdates = vm::checkForAppUpdates,
                                        onConfirmOpenUpdate = vm::confirmAndOpenUpdate,
                                        onDismissUpdateDialog = vm::dismissUpdateResult,
                                        onSyncNow = vm::syncAllDevicesNow
                                    )
                                }
                            }
                        }

                        if (useTvShell) {
                            EmberRemoteHintBar(hints = remoteHints)
                        }
                    }
                }

                // Full-screen Title Overlay (Ember pattern: preserves scroll & tab state underneath)
                overlayTitle?.let { activeTitle ->
                    val watchedRecord = watchedHistory.firstOrNull {
                        it.profileId == activeProfileId && it.mediaKey == activeTitle.mediaKey
                    }
                    val profileEpisodes = episodeProgress.filter { it.profileId == activeProfileId }
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("title_detail_overlay")
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                MediaDetailScreen(
                                    detailState = detailState,
                                    watchlists = watchlists.filter { it.profileId == activeProfileId }.ifEmpty { watchlists },
                                    watchedRecord = watchedRecord,
                                    episodeProgress = profileEpisodes,
                                    onBack = { overlayTitle = null },
                                    onRefresh = vm::refreshCurrentMediaDetail,
                                    onLaunchAutoVod = { title, season, episode ->
                                        vm.launchAutoVod(title, season, episode)
                                    },
                                    onLaunchVod = { target, title, season, episode ->
                                        vm.launchOnVodApp(target, title, season, episode)
                                    },
                                    onPlayOnTv = { title, season, episode, epTitle ->
                                        vm.beamPlayOnTv(title, season = season, episode = episode, episodeTitle = epTitle)
                                    },
                                    onToggleWatched = vm::markTitleWatched,
                                    onRateTitle = vm::rateTitle,
                                    onAddToWatchlist = vm::addToWatchlist,
                                    onCreateWatchlist = { newName ->
                                        val currentTitle = detailState.title ?: activeTitle
                                        vm.createWatchlistAndAdd(newName, currentTitle)
                                    },
                                    onToggleOfflinePin = vm::toggleOfflinePin,
                                    onSelectSeason = vm::selectSeason,
                                    onToggleEpisodeWatched = vm::toggleEpisodeWatched,
                                    onMarkSeasonWatched = vm::markSeasonWatched,
                                    onMarkSeasonUnwatched = vm::markSeasonUnwatched
                                )
                            }
                            if (useTvShell) {
                                EmberRemoteHintBar(hints = remoteHints)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmberTvSidebar(
    current: AppTab,
    accountLabel: String,
    accountSubLabel: String,
    onPreview: (AppTab) -> Unit,
    onNavigate: (AppTab) -> Unit,
    onAccountClick: () -> Unit
) {
    var highlighted by remember { mutableStateOf<AppTab?>(null) }
    LaunchedEffect(highlighted) {
        val tab = highlighted ?: return@LaunchedEffect
        if (tab != current) onPreview(tab)
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(208.dp)
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 18.dp, end = 12.dp, top = 22.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // Ember-inspired TV Brand header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "VSEEBOX TV HUB",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Nav rail list with live preview; D-pad Right moves naturally into the content pane
            Column(
                modifier = Modifier.focusGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == current
                    val interaction = remember { MutableInteractionSource() }
                    val isFocused by interaction.collectIsFocusedAsState()
                    Surface(
                        onClick = { onNavigate(tab) },
                        interactionSource = interaction,
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvFocusBorderOverlay(focused = isFocused, shape = RoundedCornerShape(12.dp))
                            .onFocusChanged { f ->
                                if (f.isFocused) highlighted = tab
                                else if (highlighted == tab) highlighted = null
                            }
                            .testTag(tab.testTag)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Bottom account corner
        val accountInteraction = remember { MutableInteractionSource() }
        val accountFocused by accountInteraction.collectIsFocusedAsState()
        Surface(
            onClick = onAccountClick,
            interactionSource = accountInteraction,
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .tvFocusBorderOverlay(focused = accountFocused, shape = RoundedCornerShape(12.dp))
                .testTag("sidebar_account_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = accountLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = accountSubLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EmberRemoteHintBar(hints: List<Pair<String, String>>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        hints.forEach { (keyLabel, action) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = keyLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = action,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}
