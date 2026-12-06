package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.data.local.UserProfileEntity
import com.example.data.remote.GoogleDeviceCode
import com.example.data.remote.GoogleUserSummary
import com.example.data.remote.QrCodeGenerator
import com.example.data.remote.TraktDeviceCode
import com.example.data.repository.DiscoverCategory
import com.example.ember.EmberAvailability
import com.example.ember.EmberPairing
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.EmberViewModel
import com.example.ember.SmartFilterList
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.screens.LiveTvScreen
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EmberAppRoot(
    viewModel: EmberViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val homeGridState = rememberLazyGridState()
    var isSidebarExpanded by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.syncAllSyncedDataOnAppOpen()
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResumedFromExternalPlayer()
                Lifecycle.Event.ON_STOP -> viewModel.syncAllSyncedDataBeforeClose()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    BackHandler(
        enabled = !state.showTraktFiltersDrawer &&
            !state.showManageListsOverlay &&
            !state.showImportOverlay &&
            state.selectedPersonProfile == null &&
            state.selectedEpisodeDetail == null &&
            state.activeCard == null &&
            state.currentScreen != EmberScreen.Home
    ) {
        viewModel.navigateTo(EmberScreen.Home)
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, state.fontScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * state.fontScale
        )
    }

    CompositionLocalProvider(
        LocalPosterScale provides state.posterScale,
        LocalAppFontScale provides state.fontScale,
        LocalDensity provides scaledDensity
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("ember_app_root")
    ) {
        if (state.showManageListsOverlay) {
            ManageListsOverlay(
                state = state,
                onClose = viewModel::closeManageLists,
                onCreateList = viewModel::createUnifiedWatchlist,
                onExportWatchlist = { id, fmt -> viewModel.exportWatchlist(id, fmt, saveToDevice = true) },
                onDeleteWatchlist = viewModel::deleteWatchlist,
                onPreviewTrakt = viewModel::previewImportFromTrakt,
                onPreviewVseeBox = viewModel::previewImportFromVseeBox,
                onPreviewRawText = viewModel::previewImportFromRawText,
                onCommitImport = viewModel::commitWatchlistImport,
                onClearImportPreview = viewModel::clearImportPreview
            )
        } else if (state.showImportOverlay) {
            WatchlistImportOverlay(
                state = state,
                onClose = viewModel::closeImportOverlay,
                onPreviewTrakt = viewModel::previewImportFromTrakt,
                onPreviewVseeBox = viewModel::previewImportFromVseeBox,
                onPreviewRawText = viewModel::previewImportFromRawText,
                onCommitImport = viewModel::commitWatchlistImport,
                onClearPreview = viewModel::clearImportPreview
            )
        } else if (state.selectedPersonProfile != null) {
            CastCrewProfileOverlay(
                profile = state.selectedPersonProfile!!,
                state = state,
                onClose = viewModel::closePersonProfile,
                onOpenTitle = viewModel::openTitleFromFilmography,
                onToggleWatchlist = viewModel::toggleCardInUnifiedWatchlist
            )
        } else if (state.selectedEpisodeDetail != null && state.activeCard != null) {
            val epDetail = state.selectedEpisodeDetail!!
            val card = state.activeCard!!
            val titleDetail = state.activeDetail
            val matchedSeason = state.activeSeasons.firstOrNull { it.number == epDetail.seasonNumber }
            val matchedEpisode = matchedSeason?.episodes?.firstOrNull { it.episode == epDetail.episodeNumber }
            val boxHasAnyVodApp = state.isHeatVodInstalled || state.isVodUltraInstalled
            val canShowHeat = !state.isDetailLoading &&
                EmberAvailability.hasHeatVod(titleDetail) &&
                (!boxHasAnyVodApp || state.isHeatVodInstalled) &&
                (matchedEpisode == null || EmberAvailability.episodeAvailableOnHeatVod(titleDetail, matchedEpisode))
            val canShowUltra = !state.isDetailLoading &&
                EmberAvailability.hasVodUltra(titleDetail) &&
                (!boxHasAnyVodApp || state.isVodUltraInstalled) &&
                (matchedSeason == null || EmberAvailability.episodeAvailableOnVodUltra(titleDetail, matchedSeason))

            EpisodeDetailOverlay(
                detail = epDetail,
                canLaunchHeatVod = canShowHeat,
                canLaunchVodUltra = canShowUltra,
                onClose = viewModel::closeEpisodeDetail,
                onLaunchHeatVod = { viewModel.launchOnHeatVod(card, matchedSeason, matchedEpisode) },
                onLaunchVodUltra = { viewModel.requestLaunchOnVodUltra(card, matchedSeason, matchedEpisode) },
                onToggleWatched = {
                    viewModel.toggleEpisodeWatchedOnTrakt(card, epDetail.seasonNumber, epDetail.episodeNumber)
                },
                onOpenPersonProfile = { person ->
                    viewModel.openPersonProfile(person.id, person.name, person.profileUrl)
                },
                onPreviousEpisode = viewModel::navigateToPreviousEpisode,
                onNextEpisode = viewModel::navigateToNextEpisode,
                onPlayTrailer = viewModel::playTrailer
            )
        } else if (state.activeCard != null) {
            // Render full-screen Title Page exclusively so background Home/Sidebar cards
            // can never trap Android TV D-pad focus underneath.
            EmberTitleOverlay(
                state = state,
                onClose = viewModel::closeTitle,
                onRetry = viewModel::retryActiveTitle,
                onSelectSeason = viewModel::selectSeason,
                onLaunchHeatVod = viewModel::launchOnHeatVod,
                onSearchHeatVod = viewModel::searchTitleInHeatVod,
                onLaunchVodUltra = viewModel::requestLaunchOnVodUltra,
                onPlayTrailer = viewModel::playTrailer,
                onToggleMovieWatched = viewModel::toggleMovieWatchedOnTrakt,
                onToggleEpisodeWatched = viewModel::toggleEpisodeWatchedOnTrakt,
                onToggleTraktWatchlist = viewModel::toggleTraktWatchlist,
                onToggleVseeList = viewModel::toggleCardInVseeList,
                onToggleSeasonWatched = viewModel::toggleSeasonWatched,
                onToggleAllSeasonsWatched = viewModel::toggleAllSeasonsWatched,
                onOpenEpisodeDetail = viewModel::openEpisodeDetail,
                onToggleSyncedWatchlist = viewModel::toggleCardInSyncedWatchlist,
                onToggleUnifiedWatchlist = viewModel::toggleCardInUnifiedWatchlist,
                onOpenPersonProfile = viewModel::openPersonProfile
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 720.dp
                // Main sidebar navigation: Home, Lists (Watchlists / Calendar / Home Rails / optional Trakt.tv Hub),
                // Discover (top-level main section directly below Lists -> TV Shows / Movies), optional Live TV.
                // Settings is accessed via the bottom-left user chip.
                val sidebarScreens = remember(state.isLiveTvEnabled) {
                    buildList {
                        add(EmberScreen.Home)
                        add(EmberScreen.Lists)
                        add(EmberScreen.Discover)
                        if (state.isLiveTvEnabled) add(EmberScreen.Live)
                    }
                }

                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = sidebarScreens,
                            current = state.currentScreen,
                            isExpanded = isSidebarExpanded,
                            onToggleExpanded = { isSidebarExpanded = !isSidebarExpanded },
                            onAutoExpand = { isSidebarExpanded = true },
                            onAutoCollapse = { isSidebarExpanded = false },
                            googleUser = state.googleUser,
                            traktUsername = state.traktUsername,
                            vseeEmail = state.vseeEmail,
                            onSelect = viewModel::navigateTo,
                            onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
                            selectedListsSection = state.selectedListsSection,
                            discoverMediaType = state.discoverMediaType,
                            discoverCategory = state.discoverCategory,
                            showTraktHub = state.showTraktHub,
                            smartLists = state.smartLists,
                            selectedSmartListId = state.selectedSmartListId,
                            onSelectListsSection = viewModel::selectListsSection,
                            onSelectSmartList = viewModel::openSmartList,
                            onSelectDiscover = viewModel::openDiscover,
                            activeProfile = state.activeProfile,
                            onOpenProfilePicker = viewModel::openProfilePicker
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .onFocusChanged { focusState ->
                                    if (focusState.hasFocus && isSidebarExpanded) {
                                        isSidebarExpanded = false
                                    }
                                }
                                .focusGroup()
                                .testTag("ember_main_content_pane")
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                EmberScreenHost(
                                    state = state,
                                    viewModel = viewModel,
                                    homeGridState = homeGridState
                                )
                            }
                            EmberHintBar(current = state.currentScreen)
                        }
                    }
                } else {
                    val compactScreens = remember(sidebarScreens) {
                        sidebarScreens + EmberScreen.Settings
                    }
                    Scaffold(
                        containerColor = Color.Transparent,
                        bottomBar = {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                compactScreens.forEach { screen ->
                                    val isSelected = when (screen) {
                                        EmberScreen.Lists -> state.currentScreen == EmberScreen.Lists ||
                                            state.currentScreen == EmberScreen.Trakt ||
                                            state.currentScreen == EmberScreen.Watchlists
                                        else -> state.currentScreen == screen
                                    }
                                    NavigationBarItem(
                                        selected = isSelected,
                                        onClick = { viewModel.navigateTo(screen) },
                                        icon = {
                                            Icon(
                                                imageVector = if (screen == EmberScreen.Settings) {
                                                    Icons.Default.AccountCircle
                                                } else {
                                                    screenIcon(screen)
                                                },
                                                contentDescription = screen.label,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        label = { Text(screen.label, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            EmberScreenHost(
                                state = state,
                                viewModel = viewModel,
                                homeGridState = homeGridState
                            )
                        }
                    }
                }
            }
        }

        // Persistent upper-right Date • Time widget ONLY (no app name rendered here; aligned with 36.dp top bar)
        NaboClockDateOverlay(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 16.dp)
        )

        // Right-hand Trakt Filters slide-over drawer (accessible from Home, Search, Discover, and Lists)
        TraktFiltersDrawerOverlay(
            visible = state.showTraktFiltersDrawer,
            filters = state.activeDrawerFilters(),
            mode = state.traktFiltersDrawerMode,
            hasDefaultFilterSaved = state.defaultFilters != null,
            onModeChange = viewModel::setTraktFiltersDrawerMode,
            onUpdateFilters = viewModel::updateActiveDrawerFilters,
            onClearAll = viewModel::clearAllTraktFilters,
            onSaveAsSmartList = viewModel::saveCurrentFiltersAsSmartList,
            onSaveAsDefaultFilter = viewModel::saveCurrentFiltersAsDefault,
            onClose = viewModel::closeTraktFiltersDrawer
        )

        // Snackbar overlay
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp)
        )
    }

    // Trakt Device Code + QR Pairing Dialog (suppressed when inline Trakt QR is visible in Lists -> Trakt or Lists -> Calendar)
    val isInlineTraktVisible = (state.currentScreen == EmberScreen.Lists &&
        (state.selectedListsSection == "trakt" || state.selectedListsSection == "calendar")) ||
        state.currentScreen == EmberScreen.Trakt
    if (
        !isInlineTraktVisible &&
        (state.isTraktPairingLoading || state.traktDeviceCode != null || state.traktPairingError != null)
    ) {
        TraktPairingDialog(
            isLoading = state.isTraktPairingLoading,
            deviceCode = state.traktDeviceCode,
            error = state.traktPairingError,
            onRetry = viewModel::startTraktPairing,
            onDismiss = viewModel::cancelTraktPairing
        )
    }

    // Optional Google TV Device Code + QR Sign-In Dialog
    if (state.showGoogleSignInDialog) {
        GoogleDeviceQrDialog(
            isLoading = state.isGoogleSigningIn && state.googleDeviceCode == null,
            deviceCode = state.googleDeviceCode,
            error = state.googleSignInError,
            onRetry = viewModel::startGoogleDeviceQrSignIn,
            onDismiss = viewModel::cancelGoogleSignIn
        )
    }

    // Optional Watch on vSeeBox Sign-In Dialog
    if (state.showVseeSignInDialog) {
        VSeeAccountSignInDialog(
            pairing = state.vseePairing,
            error = state.vseeSignInError,
            isLoading = state.isVseeSigningIn,
            onEmailSignIn = viewModel::signInVseeEmail,
            onDismiss = viewModel::closeVseeSignInDialog
        )
    }

    // VOD Ultra Accessibility Autopilot Prompt
    state.pendingVodUltraLaunch?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAutopilotPrompt,
            title = { Text("Enable Autopilot for VOD Ultra?") },
            text = {
                Text(
                    "Turning on the vSeeTrakr Autopilot accessibility service lets the app automatically search for \"${pending.card.title}\" and start playback inside VOD Ultra. Press Back at any time to cancel."
                )
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::launchPendingVodUltraWithoutAutopilot,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Open VOD Ultra Anyway")
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::openAccessibilitySettingsForAutopilot,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                ) {
                    Text("Open Accessibility Settings")
                }
            }
        )
    }

    // Household Profiles: "Who's Watching?" Full-Screen Overlay & 4-Digit PIN Prompt
    if (state.showProfilePickerOverlay) {
        WhosWatchingOverlay(
            profiles = state.profiles,
            activeProfileId = state.activeProfileId,
            profileTraktConnectedMap = state.profileTraktConnectedMap,
            pendingPinProfile = state.pendingPinProfile,
            pinErrorMessage = state.pinErrorMessage,
            onSelectProfile = viewModel::requestSelectProfile,
            onSubmitPin = viewModel::submitProfilePin,
            onDismissPin = viewModel::dismissProfilePinPrompt,
            onSaveProfile = viewModel::createOrUpdateProfile,
            onDeleteProfile = viewModel::deleteProfile,
            onOpenProfileSettings = { viewModel.navigateTo(EmberScreen.Settings) },
            onDismiss = viewModel::closeProfilePicker
        )
    } else {
        state.pendingPinProfile?.let { pendingProfile ->
            ProfilePinPromptDialog(
                profile = pendingProfile,
                errorMessage = state.pinErrorMessage,
                onSubmitPin = viewModel::submitProfilePin,
                onDismiss = viewModel::dismissProfilePinPrompt
            )
        }
    }

    // GitHub Releases Startup Auto-Updater Splash Dialog
    if (state.showAppUpdateDialog) {
        state.availableAppUpdate?.let { release ->
            AppUpdateSplashDialog(
                release = release,
                isDownloading = state.isDownloadingAppUpdate,
                downloadProgress = state.appUpdateDownloadProgress,
                downloadedBytes = state.appUpdateDownloadedBytes,
                totalBytes = state.appUpdateTotalBytes,
                downloadedApkPath = state.downloadedApkPath,
                errorMessage = state.appUpdateError,
                onConfirmUpdate = viewModel::confirmAppUpdateDownload,
                onRetryInstall = viewModel::retryInstallDownloadedApk,
                onDismiss = viewModel::dismissAppUpdateDialog,
                onCleanReinstall = viewModel::launchCleanReinstallAppUpdate
            )
        }
    }
    }
}

@Composable
private fun EmberScreenHost(
    state: EmberUiState,
    viewModel: EmberViewModel,
    homeGridState: LazyGridState
) {
    when (state.currentScreen) {
        EmberScreen.Home -> EmberHomeScreen(
            state = state,
            onQueryChange = viewModel::updateQuery,
            onUpdateFilters = viewModel::updateFilters,
            onResetFilters = viewModel::resetFilters,
            onRefresh = { viewModel.loadCatalog(reset = true) },
            onLoadMore = { viewModel.loadCatalog(reset = false) },
            onOpenTitle = { card -> viewModel.openTitle(card) },
            onShowMessage = viewModel::showMessage,
            gridState = homeGridState,
            onCardFocused = viewModel::onHomeCardFocused,
            onContinueWatchingFocused = viewModel::onHomeContinueWatchingFocused,
            onToggleWatchlistOnHome = viewModel::toggleWatchlistOnHome,
            onMoveHomeWatchlistRail = viewModel::moveHomeWatchlistRail,
            onOpenBuiltinRail = viewModel::openBuiltinRail,
            onResetHomeRails = viewModel::resetHomeRailsToDefaults,
            onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("home") },
            onQuickMarkWatched = viewModel::toggleCardWatchedFromQuickMenu,
            onQuickToggleWatchlist = viewModel::toggleCardWatchlistFromQuickMenu,
            onQuickWatchHeatVod = viewModel::quickLaunchOnHeatVod,
            onQuickWatchVodUltra = viewModel::quickLaunchOnVodUltra
        )
        EmberScreen.Lists, EmberScreen.Trakt, EmberScreen.Watchlists -> EmberListsScreen(
            state = state,
            selectedSection = when (state.currentScreen) {
                EmberScreen.Trakt -> if (state.showTraktHub) "trakt" else "calendar"
                EmberScreen.Watchlists -> "watchlists"
                else -> state.selectedListsSection
            },
            onSelectSection = viewModel::selectListsSection,
            onConnectTrakt = viewModel::startTraktPairing,
            onCancelPairing = viewModel::cancelTraktPairing,
            onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
            onRefreshTrakt = viewModel::refreshTraktAll,
            onSelectTraktTab = viewModel::selectTraktTab,
            onOpenUpNext = viewModel::openUpNextShow,
            onMarkUpNextWatched = viewModel::markUpNextWatched,
            onOpenCalendarEntry = viewModel::openCalendarEntry,
            onOpenTraktCard = { card, traktId -> viewModel.openTitle(card, knownTraktId = traktId) },
            onOpenVseeSignIn = viewModel::openVseeSignInDialog,
            onSelectVseeList = viewModel::selectVseeList,
            onCreateVseeList = viewModel::createVseeList,
            onRefreshVsee = viewModel::refreshVseeAccountAndLists,
            onOpenTitle = { card -> viewModel.openTitle(card) },
            onSelectSyncedList = viewModel::selectUnifiedWatchlist,
            onCreateLocalList = viewModel::createUnifiedWatchlist,
            onToggleWatchlistOnHome = viewModel::toggleWatchlistOnHome,
            onMoveHomeWatchlistRail = viewModel::moveHomeWatchlistRail,
            onOpenImportOverlay = { viewModel.openManageLists(initialTab = "import") },
            onOpenManageLists = { viewModel.openManageLists(initialTab = "manage") },
            onOpenBuiltinRail = viewModel::openBuiltinRail,
            onResetHomeRails = viewModel::resetHomeRailsToDefaults,
            onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("lists") },
            onSelectSmartList = viewModel::selectSmartList,
            onApplySmartListToHome = viewModel::applySmartListToHome,
            onEditSmartList = viewModel::editSmartListInDrawer,
            onDeleteSmartList = viewModel::deleteSmartList,
            onPreviousCalendarWeek = viewModel::previousCalendarWeek,
            onTodayCalendarWeek = viewModel::jumpCalendarToToday,
            onNextCalendarWeek = viewModel::nextCalendarWeek,
            onRefreshCalendarWeek = viewModel::refreshCalendarWeek,
            onCalendarViewModeChange = viewModel::setCalendarViewMode,
            onCalendarMediaTypeChange = viewModel::setCalendarMediaType,
            onCalendarShowWatchedChange = viewModel::setCalendarShowWatched,
            onCalendarPremieresFinalesChange = viewModel::setCalendarPremieresFinalesOnly,
            onSignInGoogle = viewModel::signInWithGoogle,
            onSyncCloudNow = viewModel::syncAllCloudAndTraktNow,
            onOpenDiscover = {
                viewModel.openDiscover(state.discoverMediaType, state.discoverCategory)
            }
        )
        EmberScreen.Discover -> EmberDiscoverScreen(
            state = state,
            onSelectCategory = viewModel::openDiscover,
            onQueryChange = viewModel::updateDiscoverQuery,
            onUpdateFilters = viewModel::updateDiscoverFilters,
            onResetFilters = viewModel::resetDiscoverFilters,
            onRefresh = viewModel::refreshDiscover,
            onOpenTitle = { card -> viewModel.openTitle(card) },
            onItemFocused = viewModel::onDiscoverItemFocused,
            onQuickToggleWatchlist = viewModel::quickToggleWatchlist,
            onPlayTrailer = viewModel::playDiscoverTrailer,
            onShowMessage = viewModel::showMessage,
            onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("discover") },
            onSelectTheatreFilter = viewModel::setTheatreGuideFilter,
            onToggleReleaseReminder = viewModel::toggleTheatreReleaseReminder,
            onOpenInlineTrailer = viewModel::openInlineTrailer,
            onCloseInlineTrailer = viewModel::closeInlineTrailer
        )
        EmberScreen.Live -> if (state.isLiveTvEnabled) {
            LiveTvScreen(
                slots = state.liveSlots,
                isLoading = state.isLiveLoading,
                errorMessage = state.liveError,
                selectedCategory = state.liveCategory,
                searchQuery = state.liveQuery,
                starredSlugs = state.starredLiveSlugs,
                isAutopilotEnabled = state.isAutopilotEnabled,
                onSelectCategory = viewModel::selectLiveCategory,
                onQueryChange = viewModel::updateLiveQuery,
                onRefresh = viewModel::loadLiveTv,
                onToggleStar = viewModel::toggleStarChannel,
                onTuneChannel = viewModel::tuneLiveChannel,
                onShowMessage = viewModel::showMessage
            )
        } else {
            EmberHomeScreen(
                state = state,
                onQueryChange = viewModel::updateQuery,
                onUpdateFilters = viewModel::updateFilters,
                onResetFilters = viewModel::resetFilters,
                onRefresh = { viewModel.loadCatalog(reset = true) },
                onLoadMore = { viewModel.loadCatalog(reset = false) },
                onOpenTitle = { card -> viewModel.openTitle(card) },
                onShowMessage = viewModel::showMessage,
                gridState = homeGridState,
                onCardFocused = viewModel::onHomeCardFocused,
                onContinueWatchingFocused = viewModel::onHomeContinueWatchingFocused,
                onToggleWatchlistOnHome = viewModel::toggleWatchlistOnHome,
                onMoveHomeWatchlistRail = viewModel::moveHomeWatchlistRail,
                onOpenBuiltinRail = viewModel::openBuiltinRail,
                onResetHomeRails = viewModel::resetHomeRailsToDefaults,
                onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("home") },
                onQuickMarkWatched = viewModel::toggleCardWatchedFromQuickMenu,
                onQuickToggleWatchlist = viewModel::toggleCardWatchlistFromQuickMenu,
                onQuickWatchHeatVod = viewModel::quickLaunchOnHeatVod,
                onQuickWatchVodUltra = viewModel::quickLaunchOnVodUltra
            )
        }
        EmberScreen.Settings -> EmberSettingsScreen(
            state = state,
            onRefreshStatus = viewModel::refreshBoxStatus,
            onConnectTrakt = viewModel::startTraktPairing,
            onDisconnectTrakt = viewModel::disconnectTrakt,
            onRefreshTrakt = viewModel::refreshTraktAll,
            onSetAutoScrobbleTrakt = viewModel::setAutoScrobbleTrakt,
            onSetAutoPlayOnLaunch = viewModel::setAutoPlayOnLaunch,
            onSetLiveTvEnabled = viewModel::setLiveTvEnabled,
            onOpenAccessibilitySettings = viewModel::openAccessibilitySettingsForAutopilot,
            onOpenAppInfo = viewModel::openAppInfoForAutopilot,
            onOpenVseeSignIn = viewModel::openVseeSignInDialog,
            onSignOutVsee = viewModel::signOutVsee,
            onSetWatchedThreshold = viewModel::setWatchedThreshold,
            onSignInGoogle = viewModel::signInWithGoogle,
            onStartGoogleDeviceQr = viewModel::startGoogleDeviceQrSignIn,
            onSignOutGoogle = viewModel::signOutGoogle,
            onSyncCloudNow = viewModel::syncAllCloudAndTraktNow,
            onOpenImportOverlay = viewModel::openImportOverlay,
            onSetShowTraktHub = viewModel::setShowTraktHub,
            onOpenProfilePicker = viewModel::openProfilePicker,
            onSelectProfile = viewModel::requestSelectProfile,
            onSaveProfile = viewModel::createOrUpdateProfile,
            onDeleteProfile = viewModel::deleteProfile,
            onSetShowProfilePickerOnLaunch = viewModel::setShowProfilePickerOnLaunch,
            onSetProfileKidsMode = viewModel::setProfileKidsMode,
            onSetPosterScale = viewModel::setPosterScale,
            onSetFontScale = viewModel::setFontScale,
            onResetDisplayScaling = viewModel::resetDisplayScaling,
            onCheckForUpdates = { viewModel.checkForAppUpdate(silent = false) }
        )
    }
}

@Composable
internal fun EmberSidebar(
    screens: List<EmberScreen>,
    current: EmberScreen,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    googleUser: GoogleUserSummary?,
    traktUsername: String?,
    vseeEmail: String?,
    onSelect: (EmberScreen) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    selectedListsSection: String = "watchlists",
    discoverMediaType: String = "show",
    discoverCategory: DiscoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
    showTraktHub: Boolean = false,
    smartLists: List<SmartFilterList> = emptyList(),
    selectedSmartListId: String? = null,
    onSelectListsSection: (String) -> Unit = {},
    onSelectSmartList: (String) -> Unit = {},
    onSelectDiscover: (String, DiscoverCategory) -> Unit = { _, _ -> },
    activeProfile: UserProfileEntity = UserProfileEntity.defaultPrimaryProfile(),
    onOpenProfilePicker: () -> Unit = {},
    onAutoExpand: () -> Unit = {},
    onAutoCollapse: () -> Unit = {}
) {
    val sidebarWidth by animateDpAsState(
        targetValue = if (isExpanded) {
            UiScalingConfig.SIDEBAR_EXPANDED_WIDTH_DP
        } else {
            UiScalingConfig.SIDEBAR_COLLAPSED_WIDTH_DP
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sidebar_width"
    )
    val horizontalPad = if (isExpanded) 6.dp else 4.dp

    var isListsTreeExpanded by rememberSaveable { mutableStateOf(true) }
    var isDiscoverTreeExpanded by rememberSaveable { mutableStateOf(false) }
    var isDiscoverTvExpanded by rememberSaveable { mutableStateOf(false) }
    var isDiscoverMoviesExpanded by rememberSaveable { mutableStateOf(false) }
    var hadFocusInSidebar by remember { mutableStateOf(false) }
    var suppressAutoExpandUntilBlur by remember { mutableStateOf(false) }

    LaunchedEffect(current) {
        if (current == EmberScreen.Lists) {
            isListsTreeExpanded = true
        }
        if (current == EmberScreen.Discover) {
            isDiscoverTreeExpanded = true
            if (discoverMediaType.equals("movie", true)) {
                isDiscoverMoviesExpanded = true
            } else if (discoverMediaType.equals("show", true)) {
                isDiscoverTvExpanded = true
            }
        }
    }

    val displayUsername = remember(googleUser, traktUsername, vseeEmail) {
        googleUser?.displayName?.takeIf { it.isNotBlank() }
            ?: traktUsername?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: vseeEmail?.takeIf { it.isNotBlank() }?.substringBefore("@")
            ?: "Settings"
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(sidebarWidth)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = horizontalPad, vertical = 10.dp)
            .onFocusChanged { focusState ->
                val focusedInside = focusState.hasFocus
                if (focusedInside) {
                    hadFocusInSidebar = true
                    if (!isExpanded && !suppressAutoExpandUntilBlur) {
                        onAutoExpand()
                    }
                } else if (hadFocusInSidebar) {
                    hadFocusInSidebar = false
                    suppressAutoExpandUntilBlur = false
                    if (isExpanded) {
                        onAutoCollapse()
                    }
                }
            }
            .focusGroup()
            .testTag("ember_collapsible_sidebar"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally
    ) {
        // Top Header: vSeeTrakr monogram / title strictly at top of sidebar (never above top-right clock)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isExpanded) Arrangement.spacedBy(6.dp) else Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isExpanded) 4.dp else 0.dp)
        ) {
            if (!isExpanded) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "vT",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }
                    Text(
                        text = "vSeeTrakr",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .testTag("sidebar_brand_title")
                    )
                }
            } else {
                Text(
                    text = "vSeeTrakr",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = UiScalingConfig.SIDEBAR_BRAND_EXPANDED_SP,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sidebar_brand_title")
                )
            }
        }

        // D-pad-focusable compact expand/collapse toggle button
        val toggleInteraction = remember { MutableInteractionSource() }
        val toggleFocused by toggleInteraction.collectIsFocusedAsState()
        val toggleShape = RoundedCornerShape(8.dp)
        Surface(
            onClick = {
                suppressAutoExpandUntilBlur = isExpanded
                onToggleExpanded()
            },
            interactionSource = toggleInteraction,
            shape = toggleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .tvFocusBorderOverlay(focused = toggleFocused, shape = toggleShape)
                .testTag("sidebar_toggle_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (isExpanded) 8.dp else 0.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isExpanded) Arrangement.spacedBy(7.dp) else Arrangement.Center
            ) {
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    },
                    contentDescription = if (isExpanded) "Collapse sidebar" else "Expand sidebar",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                if (isExpanded) {
                    Text(
                        text = "Collapse",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = UiScalingConfig.SIDEBAR_TOP_NAV_SP,
                            lineHeight = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Visible
                    )
                }
            }
        }

        // Scrollable Main Navigation Tree:
        // Home -> Lists (Watchlists, Calendar, Home Rails, optional Trakt.tv Hub) -> Discover (top-level main section: TV Shows, Movies) -> optional Live TV
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            screens.forEach { screen ->
                val isListsParent = screen == EmberScreen.Lists
                val isDiscoverParent = screen == EmberScreen.Discover
                val isExpandableParent = isListsParent || isDiscoverParent
                val selected = when (screen) {
                    EmberScreen.Lists -> current == EmberScreen.Lists ||
                        current == EmberScreen.Trakt ||
                        current == EmberScreen.Watchlists
                    EmberScreen.Discover -> current == EmberScreen.Discover
                    else -> screen == current
                }
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = RoundedCornerShape(8.dp)
                Surface(
                    onClick = {
                        when {
                            isListsParent -> {
                                if (!isExpanded) {
                                    onToggleExpanded()
                                    isListsTreeExpanded = true
                                    onSelect(EmberScreen.Lists)
                                } else {
                                    isListsTreeExpanded = !isListsTreeExpanded
                                    onSelect(EmberScreen.Lists)
                                }
                            }
                            isDiscoverParent -> {
                                if (!isExpanded) {
                                    onToggleExpanded()
                                    isDiscoverTreeExpanded = true
                                } else {
                                    isDiscoverTreeExpanded = !isDiscoverTreeExpanded
                                }
                            }
                            else -> onSelect(screen)
                        }
                    },
                    interactionSource = interaction,
                    shape = shape,
                    color = if (selected && !isExpandableParent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else if (selected && isExpandableParent && !isExpanded) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else if (selected && isExpandableParent) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .tvFocusBorderOverlay(focused = focused, shape = shape)
                        .testTag("nav_${screen.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (isExpanded) 6.dp else 0.dp,
                            vertical = 6.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isExpanded) Arrangement.spacedBy(6.dp) else Arrangement.Center
                    ) {
                        Icon(
                            imageVector = screenIcon(screen),
                            contentDescription = screen.label,
                            tint = if (selected || focused) Color.White else Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.size(20.dp)
                        )
                        if (isExpanded) {
                            Text(
                                text = screen.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = UiScalingConfig.SIDEBAR_TOP_NAV_SP,
                                    lineHeight = 20.sp
                                ),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                softWrap = true,
                                overflow = TextOverflow.Visible,
                                modifier = Modifier.weight(1f)
                            )
                            if (isListsParent) {
                                Icon(
                                    imageVector = if (isListsTreeExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isListsTreeExpanded) "Collapse Lists" else "Expand Lists",
                                    tint = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else if (isDiscoverParent) {
                                Icon(
                                    imageVector = if (isDiscoverTreeExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isDiscoverTreeExpanded) "Collapse Discover" else "Expand Discover",
                                    tint = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Lists expandable children: Watchlists, Calendar, Home Rails, optional Trakt.tv Hub
                if (isListsParent && isExpanded && isListsTreeExpanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp)
                            .testTag("sidebar_lists_children")
                    ) {
                        SidebarTreeChildItem(
                            label = "Watchlists",
                            icon = Icons.Default.Bookmarks,
                            selected = current == EmberScreen.Lists && selectedListsSection == "watchlists",
                            testTag = "nav_lists_watchlists",
                            onClick = { onSelectListsSection("watchlists") }
                        )
                        SidebarTreeChildItem(
                            label = "Calendar",
                            icon = Icons.Default.CalendarMonth,
                            selected = current == EmberScreen.Lists && selectedListsSection == "calendar",
                            testTag = "nav_lists_calendar",
                            onClick = { onSelectListsSection("calendar") }
                        )
                        SidebarTreeChildItem(
                            label = "Home Rails",
                            icon = Icons.Default.DashboardCustomize,
                            selected = current == EmberScreen.Lists && selectedListsSection == "home_rails",
                            testTag = "nav_lists_home_rails",
                            onClick = { onSelectListsSection("home_rails") }
                        )

                        // Smart Lists hub + automatically exposed saved Smart Lists directly under Lists
                        SidebarTreeChildItem(
                            label = if (smartLists.isNotEmpty()) "Smart Lists (${smartLists.size})" else "Smart Lists",
                            icon = Icons.Default.AutoAwesome,
                            selected = current == EmberScreen.Lists && selectedListsSection == "smart_lists",
                            testTag = "nav_lists_smart_lists",
                            onClick = { onSelectListsSection("smart_lists") }
                        )
                        smartLists.forEach { smartList ->
                            SidebarTreeChildItem(
                                label = smartList.name,
                                icon = Icons.Default.AutoAwesome,
                                selected = current == EmberScreen.Lists &&
                                    selectedListsSection == "smart_lists" &&
                                    selectedSmartListId == smartList.id,
                                testTag = "nav_smart_list_${smartList.id}",
                                onClick = { onSelectSmartList(smartList.id) }
                            )
                        }

                        // Optional full Trakt.tv Hub (off by default via showTraktHubFlow in Settings)
                        if (showTraktHub) {
                            SidebarTreeChildItem(
                                label = "Trakt.tv Hub",
                                icon = Icons.Default.Sync,
                                selected = (current == EmberScreen.Lists && selectedListsSection == "trakt") ||
                                    current == EmberScreen.Trakt,
                                testTag = "nav_lists_trakt_hub",
                                onClick = { onSelectListsSection("trakt") }
                            )
                        }
                    }
                }

                // Discover (top-level main section directly below Lists): TV Shows & Movies subsections
                if (isDiscoverParent && isExpanded && isDiscoverTreeExpanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp)
                            .testTag("sidebar_discover_children")
                    ) {
                        // TV Shows
                        SidebarTreeChildItem(
                            label = "TV Shows",
                            icon = Icons.Default.Tv,
                            selected = current == EmberScreen.Discover && discoverMediaType == "show",
                            expandable = true,
                            isExpanded = isDiscoverTvExpanded,
                            testTag = "nav_discover_tv",
                            onClick = { isDiscoverTvExpanded = !isDiscoverTvExpanded }
                        )
                        if (isDiscoverTvExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp)
                                    .testTag("sidebar_discover_tv_items")
                            ) {
                                val tvItems = listOf(
                                    Triple(DiscoverCategory.RECOMMENDED_FOR_YOU, "Recommended For You", "nav_discover_tv_recommended"),
                                    Triple(DiscoverCategory.NEWLY_AVAILABLE, "Newly Available", "nav_discover_tv_newly_available"),
                                    Triple(DiscoverCategory.POPULAR, "Popular TV Shows", "nav_discover_tv_popular"),
                                    Triple(DiscoverCategory.COMING_SOON, "Coming Soon", "nav_discover_tv_coming_soon")
                                )
                                tvItems.forEach { (cat, label, tag) ->
                                    SidebarTreeLeafItem(
                                        label = label,
                                        selected = current == EmberScreen.Discover &&
                                            discoverMediaType == "show" &&
                                            discoverCategory == cat,
                                        testTag = tag,
                                        onClick = { onSelectDiscover("show", cat) }
                                    )
                                }
                            }
                        }

                        // Movies
                        SidebarTreeChildItem(
                            label = "Movies",
                            icon = Icons.Default.Movie,
                            selected = current == EmberScreen.Discover && discoverMediaType == "movie",
                            expandable = true,
                            isExpanded = isDiscoverMoviesExpanded,
                            testTag = "nav_discover_movies",
                            onClick = { isDiscoverMoviesExpanded = !isDiscoverMoviesExpanded }
                        )
                        if (isDiscoverMoviesExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp)
                                    .testTag("sidebar_discover_movie_items")
                            ) {
                                val movieItems = listOf(
                                    Triple(DiscoverCategory.RECOMMENDED_FOR_YOU, "Recommended For You", "nav_discover_movie_recommended"),
                                    Triple(DiscoverCategory.NEWLY_AVAILABLE, "Newly Available", "nav_discover_movie_newly_available"),
                                    Triple(DiscoverCategory.POPULAR, "Popular Movies", "nav_discover_movie_popular"),
                                    Triple(DiscoverCategory.COMING_SOON, "Coming Soon", "nav_discover_movie_coming_soon"),
                                    Triple(DiscoverCategory.IN_THEATRES_NOW, "In Theatres Now (Theatre Guide)", "nav_discover_movie_in_theatres")
                                )
                                movieItems.forEach { (cat, label, tag) ->
                                    SidebarTreeLeafItem(
                                        label = label,
                                        selected = current == EmberScreen.Discover &&
                                            discoverMediaType == "movie" &&
                                            discoverCategory == cat,
                                        testTag = tag,
                                        onClick = { onSelectDiscover("movie", cat) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom-left Active Profile circular ring alongside Settings
        val profilePillInteraction = remember { MutableInteractionSource() }
        val profilePillFocused by profilePillInteraction.collectIsFocusedAsState()
        val profileAccent = parseProfileColor(activeProfile.avatarColorHex)
        val profileAnchorShape = if (isExpanded) RoundedCornerShape(24.dp) else CircleShape
        Surface(
            onClick = onOpenProfilePicker,
            interactionSource = profilePillInteraction,
            shape = profileAnchorShape,
            color = if (isExpanded) {
                if (profilePillFocused) profileAccent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant
            } else {
                Color.Transparent
            },
            border = if (isExpanded) {
                BorderStroke(
                    width = 1.dp,
                    color = profileAccent.copy(alpha = 0.55f)
                )
            } else {
                null
            },
            modifier = Modifier
                .then(
                    if (isExpanded) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                    } else {
                        Modifier.size(44.dp)
                    }
                )
                .tvFocusBorderOverlay(focused = profilePillFocused, shape = profileAnchorShape)
                .testTag("sidebar_active_profile_pill")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isExpanded) 8.dp else 0.dp, vertical = if (isExpanded) 5.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isExpanded) Arrangement.spacedBy(8.dp) else Arrangement.Center
            ) {
                ProfileAvatarBadge(
                    initials = activeProfile.avatarInitials,
                    colorHex = activeProfile.avatarColorHex,
                    size = if (isExpanded) 32.dp else 36.dp,
                    isKidsProfile = activeProfile.isKidsProfile,
                    isPinProtected = activeProfile.isPinProtected,
                    isFocused = profilePillFocused,
                    ringWidth = 2.2.dp
                )
                if (isExpanded) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (activeProfile.isKidsProfile) "Kids • PG" else "Who's Watching?",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Bottom-left Settings chip — clickable & D-pad-focusable to open Settings
        val settingsSelected = current == EmberScreen.Settings
        val userInteraction = remember { MutableInteractionSource() }
        val userFocused by userInteraction.collectIsFocusedAsState()
        val userShape = RoundedCornerShape(9.dp)
        Surface(
            onClick = onOpenSettings,
            interactionSource = userInteraction,
            shape = userShape,
            color = if (settingsSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (settingsSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .tvFocusBorderOverlay(focused = userFocused, shape = userShape)
                .testTag("sidebar_user_settings_chip")
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (isExpanded) 8.dp else 0.dp,
                    vertical = 6.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isExpanded) Arrangement.spacedBy(8.dp) else Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                if (isExpanded) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayUsername,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarTreeChildItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    expandable: Boolean = false,
    isExpanded: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(7.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = UiScalingConfig.SIDEBAR_CHILD_NAV_SP,
                    lineHeight = 19.sp
                ),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Visible,
                modifier = Modifier.weight(1f)
            )
            if (expandable) {
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse $label" else "Expand $label",
                    tint = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun SidebarTreeLeafItem(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = UiScalingConfig.SIDEBAR_LEAF_NAV_SP,
                lineHeight = 17.5.sp
            ),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else if (focused) Color.White
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Visible,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EmberHintBar(current: EmberScreen) {
    val hints = when (current) {
        EmberScreen.Home -> listOf("◀▶▲▼" to "Navigate", "OK" to "Open Title", "HOLD OK" to "Quick Actions")
        EmberScreen.Lists -> listOf("◀▶▲▼" to "Browse Lists & Calendar", "OK" to "Open / Toggle", "BACK" to "Home")
        EmberScreen.Discover -> listOf("◀▶▲▼" to "Browse Discover", "OK" to "Details / Watchlist / Trailer", "BACK" to "Home")
        EmberScreen.Trakt -> listOf("◀▶▲▼" to "Browse Trakt", "OK" to "Open / Mark Watched", "BACK" to "Home")
        EmberScreen.Watchlists -> listOf("◀▶▲▼" to "Navigate Lists", "OK" to "Open Title", "BACK" to "Home")
        EmberScreen.Live -> listOf("◀▶▲▼" to "Channels", "OK" to "Tune Channel", "HOLD OK" to "Star", "BACK" to "Home")
        EmberScreen.Settings -> listOf("▲▼" to "Navigate", "OK" to "Toggle / Configure", "BACK" to "Home")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        hints.forEach { (key, action) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(5.dp)
                ) {
                    Text(
                        text = key,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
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
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun TraktPairingDialog(
    isLoading: Boolean,
    deviceCode: TraktDeviceCode?,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val qrBitmap = remember(deviceCode?.activationQrUrl) {
        deviceCode?.activationQrUrl?.let { url ->
            QrCodeGenerator.generateQrBitmap(url, sizePx = 480)?.asImageBitmap()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect Trakt.tv") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator()
                        Text("Requesting activation code from Trakt.tv…")
                    }
                    error != null -> {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    deviceCode != null -> {
                        Text(
                            text = "Scan the QR code to auto-fill your code on Trakt.tv, or visit ${deviceCode.verificationUrl} and enter:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = deviceCode.userCode,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                            )
                        }
                        qrBitmap?.let { bmp ->
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Trakt activation QR code",
                                    modifier = Modifier
                                        .padding(14.dp)
                                        .size(200.dp)
                                )
                            }
                        }
                        Text(
                            text = "Waiting for approval on Trakt.tv…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Cancel") }
        },
        confirmButton = {
            if (error != null) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                ) { Text("Retry") }
            }
        }
    )
}

@Composable
private fun VSeeAccountSignInDialog(
    pairing: EmberPairing?,
    error: String?,
    isLoading: Boolean,
    onEmailSignIn: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showEmailForm by remember { mutableStateOf(false) }

    val qrBitmap = remember(pairing?.url) {
        pairing?.url?.let { QrCodeGenerator.generateQrBitmap(it, sizePx = 300)?.asImageBitmap() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign in to Watch on vSeeBox") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!showEmailForm) {
                    if (pairing != null) {
                        Text(
                            text = "Scan with your phone or enter code ${pairing.code} at watchonvseebox.com:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        qrBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp,
                                contentDescription = "Watch on vSeeBox QR pairing code",
                                modifier = Modifier
                                    .size(170.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    } else if (error == null) {
                        CircularProgressIndicator()
                        Text("Starting phone QR pairing…")
                    }
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    OutlinedButton(
                        onClick = { showEmailForm = true },
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Sign in with Email & Password Instead")
                    }
                } else {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Close") }
        },
        confirmButton = {
            if (showEmailForm) {
                Button(
                    onClick = { onEmailSignIn(email, password) },
                    enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                ) {
                    Text(if (isLoading) "Signing in…" else "Sign In")
                }
            }
        }
    )
}

@Composable
fun NaboClockDateOverlay(
    modifier: Modifier = Modifier
) {
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val millisIntoMinute = current % 60_000L
            val delayMs = (60_000L - millisIntoMinute).coerceAtLeast(1_000L)
            delay(delayMs)
        }
    }

    val date = remember(nowMs) { Date(nowMs) }
    val timeText = remember(date) { timeFormat.format(date) }
    val dateText = remember(date) { dateFormat.format(date) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .height(34.dp)
            .testTag("nabo_clock_date_overlay")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "•",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GoogleDeviceQrDialog(
    isLoading: Boolean,
    deviceCode: GoogleDeviceCode?,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val qrBitmap = remember(deviceCode?.verificationUrlComplete) {
        deviceCode?.verificationUrlComplete?.let { url ->
            QrCodeGenerator.generateQrBitmap(url, sizePx = 480)?.asImageBitmap()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("google_device_qr_dialog"),
        title = { Text("Sign in with Google (TV QR)") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator()
                        Text("Requesting Google TV activation code…")
                    }
                    error != null -> {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    deviceCode != null -> {
                        Text(
                            text = "Scan the QR code or visit ${deviceCode.verificationUrl} and enter:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = deviceCode.userCode,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                            )
                        }
                        qrBitmap?.let { bmp ->
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Google TV sign-in QR code",
                                    modifier = Modifier
                                        .padding(14.dp)
                                        .size(200.dp)
                                )
                            }
                        }
                        Text(
                            text = "Waiting for Google approval on your phone or computer…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Cancel") }
        },
        confirmButton = {
            if (error != null) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                ) { Text("Retry") }
            }
        }
    )
}

private fun screenIcon(screen: EmberScreen): ImageVector = when (screen) {
    EmberScreen.Home -> Icons.Default.Home
    EmberScreen.Lists -> Icons.Default.Bookmarks
    EmberScreen.Discover -> Icons.Default.Explore
    EmberScreen.Trakt -> Icons.Default.Sync
    EmberScreen.Watchlists -> Icons.Default.Bookmarks
    EmberScreen.Live -> Icons.Default.LiveTv
    EmberScreen.Settings -> Icons.Default.Settings
}

@Preview(
    name = "Android TV Widescreen 16:9",
    widthDp = 1280,
    heightDp = 720,
    showBackground = true
)
@Composable
private fun EmberAppRootWidescreenPreview() {
    VSeeTrakrTheme(darkTheme = true) {
        EmberAppRoot()
    }
}
