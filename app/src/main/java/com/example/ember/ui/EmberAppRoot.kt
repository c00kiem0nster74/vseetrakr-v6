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
import androidx.compose.foundation.layout.widthIn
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
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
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
import com.example.ember.LocalPreferredVoiceAppPackage
import com.example.ember.SmartFilterList
import com.example.ui.BrandEmblemRole
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.screens.LiveTvScreen
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * UI visibility flag controlling whether the Smart Lists destination icon appears in the sidebar.
 * All Smart Lists routes, screens, and ViewModel functionality remain intact when false.
 */
internal const val SHOW_SMART_LISTS_IN_SIDEBAR: Boolean = false

internal fun buildSidebarScreens(
    isLiveTvEnabled: Boolean,
    showSmartLists: Boolean = SHOW_SMART_LISTS_IN_SIDEBAR
): List<EmberScreen> = buildList {
    add(EmberScreen.Home)
    add(EmberScreen.Watchlists)
    add(EmberScreen.Discover)
    add(EmberScreen.Calendar)
    if (showSmartLists) add(EmberScreen.Lists)
    if (isLiveTvEnabled) add(EmberScreen.Live)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EmberAppRoot(
    viewModel: EmberViewModel = viewModel(),
    renderUpdateDialog: Boolean = true
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val homeGridState = rememberLazyGridState()
    val discoverGridState = rememberLazyGridState()
    var isSidebarExpanded by rememberSaveable { mutableStateOf(false) }
    val homeNavRequester = remember { AttachedFocusRequester() }
    var hasAppliedColdStartFocus by rememberSaveable { mutableStateOf(false) }
    val mainPaneEntryRequester = remember(state.currentScreen) { AttachedFocusRequester() }

    LaunchedEffect(state.showTraktFiltersDrawer) {
        if (state.showTraktFiltersDrawer) {
            focusManager.clearFocus(force = true)
        }
    }
    var globalQuickActionCard by remember { mutableStateOf<com.example.ember.EmberCard?>(null) }
    var globalWatchlistPickerCard by remember { mutableStateOf<com.example.ember.EmberCard?>(null) }
    var showHomeExitDialog by remember { mutableStateOf(false) }
    val homeDoubleBackTracker = remember { HomeDoubleBackExitTracker() }
    val openGlobalQuickAction: (
        card: com.example.ember.EmberCard,
        screen: EmberScreen,
        listKey: String?,
        selectionMode: String?,
        itemIndex: Int
    ) -> Unit = { card, screen, listKey, selectionMode, itemIndex ->
        viewModel.recordLongPressOrigin(
            card = card,
            screen = screen,
            listKey = listKey,
            selectionMode = selectionMode,
            itemIndex = itemIndex
        )
        globalQuickActionCard = card
    }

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

    val isInlineTraktVisible = state.currentScreen == EmberScreen.Calendar ||
        (state.currentScreen == EmberScreen.Lists && state.selectedListsSection == "trakt") ||
        state.currentScreen == EmberScreen.Trakt
    val showTraktPairingDialog = !isInlineTraktVisible &&
        (state.isTraktPairingLoading || state.traktDeviceCode != null || state.traktPairingError != null)

    val hasHigherPriorityRootOverlay = state.showTraktFiltersDrawer ||
        state.showProfilePickerOverlay ||
        state.pendingPinProfile != null ||
        globalQuickActionCard != null ||
        globalWatchlistPickerCard != null ||
        showHomeExitDialog ||
        state.showVseeSignInDialog ||
        state.showGoogleSignInDialog ||
        state.pendingVodUltraLaunch != null ||
        state.autopilotFallbackGuidance != null ||
        showTraktPairingDialog

    val noOverlayActive = !hasHigherPriorityRootOverlay &&
        !state.showManageListsOverlay &&
        !state.showImportOverlay &&
        state.selectedPersonProfile == null &&
        state.selectedEpisodeDetail == null &&
        state.activeCard == null

    LaunchedEffect(state.currentScreen, noOverlayActive) {
        if (state.currentScreen != EmberScreen.Home || !noOverlayActive) {
            homeDoubleBackTracker.reset()
        }
    }

    BackHandler(
        enabled = noOverlayActive && state.currentScreen != EmberScreen.Home
    ) {
        viewModel.navigateTo(EmberScreen.Home)
    }

    BackHandler(
        enabled = noOverlayActive && state.currentScreen == EmberScreen.Home
    ) {
        if (homeDoubleBackTracker.onBackPressed(android.os.SystemClock.elapsedRealtime())) {
            showHomeExitDialog = true
        } else {
            viewModel.showMessage("Press Back again to exit")
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, state.fontScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * state.fontScale
        )
    }

    CompositionLocalProvider(
        LocalBaseFontScale provides baseDensity.fontScale,
        LocalPosterScale provides state.posterScale,
        LocalAppFontScale provides state.fontScale,
        LocalDensity provides scaledDensity,
        LocalPreferredVoiceAppPackage provides state.preferredVoiceAppPackage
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
                onClearImportPreview = viewModel::clearImportPreview,
                onSaveCombinedWatchlist = { existingId, name, memberIds, defaultSourceId, showOnHome ->
                    viewModel.saveCombinedWatchlist(
                        existingId = existingId,
                        name = name,
                        memberListIds = memberIds,
                        defaultSourceListId = defaultSourceId,
                        showOnHome = showOnHome
                    )
                },
                onMoveAndDeleteWatchlist = viewModel::moveWatchlistItemsAndDelete,
                onExportToGoogleDrive = viewModel::exportWatchlistToGoogleDrive,
                onImportFromGoogleDrive = viewModel::importWatchlistFromGoogleDrive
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
                onToggleWatchlist = viewModel::toggleCardInUnifiedWatchlist,
                onLongPressCard = { openGlobalQuickAction(it, state.currentScreen, null, null, -1) }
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
                showGenres = card.genres,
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
                onPlayTrailer = viewModel::playTrailer,
                onBlockedUnreleased = {
                    viewModel.toggleEpisodeWatchedOnTrakt(card, epDetail.seasonNumber, epDetail.episodeNumber)
                }
            )
        } else if (state.activeCard != null) {
            val currentActiveCard = state.activeCard
            if (currentActiveCard != null) {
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
                    onOpenPersonProfile = viewModel::openPersonProfile,
                    onFocusEpisode = viewModel::hydrateDetailShowEpisodePreview,
                    isInContinueWatching = state.continueWatchingItems.any {
                        it.card.key == currentActiveCard.key ||
                            it.card.toProgressMediaKey() == currentActiveCard.toProgressMediaKey()
                    },
                    onRemoveFromContinueWatching = { viewModel.removeFromContinueWatching(currentActiveCard) },
                    onSetPersonalRating = viewModel::setPersonalRating,
                    backHandlingEnabled = !hasHigherPriorityRootOverlay
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 720.dp
                // Main icon-only sidebar navigation:
                // Continue Watching (Home) -> Lists (Watchlists) -> Discover -> Calendar (-> Smart Lists if enabled -> optional Live TV).
                // Profile-to-Settings button sits at the bottom of the rail.
                val sidebarScreens = remember(state.isLiveTvEnabled) {
                    buildSidebarScreens(
                        isLiveTvEnabled = state.isLiveTvEnabled,
                        showSmartLists = SHOW_SMART_LISTS_IN_SIDEBAR
                    )
                }

                val hasModalOverlayOpen = state.showTraktFiltersDrawer ||
                    state.showProfilePickerOverlay ||
                    state.pendingPinProfile != null ||
                    globalQuickActionCard != null ||
                    globalWatchlistPickerCard != null ||
                    showHomeExitDialog ||
                    state.showVseeSignInDialog ||
                    state.showGoogleSignInDialog ||
                    state.pendingVodUltraLaunch != null ||
                    state.showManageListsOverlay ||
                    state.showImportOverlay
                // Block background focus strictly while a modal overlay is open; when idle, leave
                // Modifier untouched so .focusGroup() keeps non-focusable container semantics and
                // D-pad movement lands directly on live leaf controls with zero extra OK press.
                val backgroundFocusBlockModifier = if (hasModalOverlayOpen) {
                    Modifier.focusProperties {
                        canFocus = false
                        enter = { FocusRequester.Cancel }
                    }
                } else {
                    Modifier
                }

                // Deterministic cold-start focus onto HOME (nav_home) once composed & attached.
                LaunchedEffect(
                    isWide,
                    noOverlayActive,
                    state.activeCard == null,
                    state.pendingDrillDownReturn,
                    hasAppliedColdStartFocus
                ) {
                    if (
                        isWide &&
                        !hasAppliedColdStartFocus &&
                        noOverlayActive &&
                        state.activeCard == null &&
                        state.pendingDrillDownReturn == null
                    ) {
                        var focused = false
                        repeat(8) {
                            if (!focused) {
                                focused = homeNavRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
                            }
                        }
                        if (focused) {
                            hasAppliedColdStartFocus = true
                        }
                    }
                }

                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = sidebarScreens,
                            current = state.currentScreen,
                            isExpanded = false,
                            onToggleExpanded = {},
                            onAutoExpand = {},
                            onAutoCollapse = {},
                            googleUser = state.googleUser,
                            traktUsername = state.traktUsername,
                            vseeEmail = state.vseeEmail,
                            onSelect = { screen ->
                                if (screen == EmberScreen.Lists) {
                                    viewModel.selectListsSection("smart_lists")
                                } else {
                                    viewModel.navigateTo(screen)
                                }
                            },
                            onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
                            modifier = backgroundFocusBlockModifier,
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
                            activeProfileAvatarUrl = state.profileAvatarUrls[state.activeProfileId],
                            onOpenProfilePicker = viewModel::openProfilePicker,
                            homeNavRequester = homeNavRequester,
                            mainPaneEntryRequester = mainPaneEntryRequester
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .onFocusChanged { focusState ->
                                    if (focusState.hasFocus && isSidebarExpanded) {
                                        isSidebarExpanded = false
                                    }
                                }
                                .then(backgroundFocusBlockModifier)
                                .focusProperties {
                                    enter = {
                                        when {
                                            hasModalOverlayOpen -> FocusRequester.Cancel
                                            state.pendingDrillDownReturn != null -> FocusRequester.Default
                                            mainPaneEntryRequester.isAttached -> mainPaneEntryRequester.requester
                                            else -> FocusRequester.Default
                                        }
                                    }
                                }
                                .focusGroup()
                                .testTag("ember_main_content_pane")
                        ) {
                            CompositionLocalProvider(
                                LocalMainPaneEntryRequester provides mainPaneEntryRequester
                            ) {
                                EmberScreenHost(
                                    state = state,
                                    viewModel = viewModel,
                                    homeGridState = homeGridState,
                                    discoverGridState = discoverGridState,
                                    onLongPressCard = { openGlobalQuickAction(it, state.currentScreen, null, null, -1) },
                                    onLongPressCardWithContext = openGlobalQuickAction
                                )
                            }
                        }
                    }
                } else {
                    val compactScreens = remember(sidebarScreens) {
                        sidebarScreens + EmberScreen.Settings
                    }
                    Scaffold(
                        modifier = Modifier
                            .then(backgroundFocusBlockModifier)
                            .focusGroup(),
                        containerColor = Color.Transparent,
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .then(backgroundFocusBlockModifier)
                                    .focusGroup()
                            ) {
                                compactScreens.forEach { screen ->
                                    val hasWatchlistsNav = EmberScreen.Watchlists in compactScreens
                                    val isSelected = when (screen) {
                                        EmberScreen.Watchlists -> state.currentScreen == EmberScreen.Watchlists ||
                                            (state.currentScreen == EmberScreen.Lists &&
                                                state.selectedListsSection != "smart_lists" &&
                                                state.selectedListsSection != "trakt")
                                        EmberScreen.Lists -> if (hasWatchlistsNav) {
                                            (state.currentScreen == EmberScreen.Lists &&
                                                (state.selectedListsSection == "smart_lists" ||
                                                    state.selectedListsSection == "trakt")) ||
                                                state.currentScreen == EmberScreen.Trakt
                                        } else {
                                            state.currentScreen == EmberScreen.Lists ||
                                                state.currentScreen == EmberScreen.Trakt
                                        }
                                        else -> state.currentScreen == screen
                                    }
                                    NavigationBarItem(
                                        selected = isSelected,
                                        onClick = {
                                            if (screen == EmberScreen.Lists) {
                                                viewModel.selectListsSection("smart_lists")
                                            } else {
                                                viewModel.navigateTo(screen)
                                            }
                                        },
                                        icon = {
                                            StyleKitIcon(
                                                token = if (screen == EmberScreen.Settings) {
                                                    StyleKitIconToken.PROFILE
                                                } else {
                                                    StyleKitIcons.screenIconToken(screen)
                                                },
                                                contentDescription = screenSidebarLabel(screen),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        label = { Text(screenSidebarLabel(screen), maxLines = 1) }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .then(backgroundFocusBlockModifier)
                                .focusGroup()
                        ) {
                            EmberScreenHost(
                                state = state,
                                viewModel = viewModel,
                                homeGridState = homeGridState,
                                discoverGridState = discoverGridState,
                                onLongPressCard = { openGlobalQuickAction(it, state.currentScreen, null, null, -1) },
                                onLongPressCardWithContext = openGlobalQuickAction
                            )
                        }
                    }
                }
            }
        }

        // Persistent upper-right Date • Time widget using standardized global clock padding
        NaboClockDateOverlay(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = GlobalClockOverlayTopPadding, end = GlobalClockOverlayEndPadding)
        )

        // Right-hand Trakt Filters slide-over drawer (accessible from Home, Search, Discover, Lists, and Calendar)
        TraktFiltersDrawerOverlay(
            visible = state.showTraktFiltersDrawer,
            filters = state.activeDrawerFilters(),
            mode = state.traktFiltersDrawerMode,
            hasDefaultFilterSaved = state.defaultFilters != null,
            availableStreamingServices = state.availableStreamingServices(),
            favoriteStreamingServices = state.favoriteStreamingServices,
            onAddFavoriteStreamingService = viewModel::addFavoriteStreamingService,
            onRemoveFavoriteStreamingService = viewModel::removeFavoriteStreamingService,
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

    // Trakt Device Code + QR Pairing Dialog (suppressed when inline Trakt QR is visible in Calendar or Lists -> Trakt)
    if (showTraktPairingDialog) {
        TraktPairingDialog(
            isLoading = state.isTraktPairingLoading,
            deviceCode = state.traktDeviceCode,
            error = state.traktPairingError,
            onRetry = viewModel::startTraktPairing,
            onDismiss = viewModel::cancelTraktPairing
        )
    }

    // Google Sign-In Fallback & TV Device Code + QR Dialog
    if (state.showGoogleSignInDialog) {
        GoogleDeviceQrDialog(
            isLoading = state.isGoogleSigningIn && state.googleDeviceCode == null,
            deviceCode = state.googleDeviceCode,
            error = state.googleSignInError,
            fallbackReason = state.googleFallbackReason,
            isTvOAuthConfigured = state.isGoogleTvOAuthConfigured,
            onWebOAuthSignIn = { emailHint -> viewModel.signInWithGoogleWebOAuth(context, emailHint) },
            onOpenAddAccount = { viewModel.openAddGoogleAccountSettings(context) },
            onRetrySystemSignIn = { viewModel.signInWithGoogle(context) },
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

    // Ultra Accessibility Autopilot Prompt (with Android 14 Restricted Settings + Remote Key-Press Guide)
    state.pendingVodUltraLaunch?.let { pending ->
        val dialogBtnShape = RoundedCornerShape(20.dp)
        val fallbackSteps = remember(pending) {
            com.example.autopilot.AutopilotController.buildKeyPressSteps(
                targetPackage = com.example.autopilot.HeatVodLauncher.VOD_ULTRA,
                title = pending.card.title,
                stage = com.example.autopilot.AutopilotStage.LAUNCHING_APP,
                seasonNumber = pending.season,
                episodeNumber = pending.episode
            )
        }
        val epLabel = if (pending.season != null && pending.episode != null) {
            " (${com.example.ember.ui.EpisodeCodeFormatter.format(pending.season, pending.episode)})"
        } else ""
        AlertDialog(
            onDismissRequest = viewModel::dismissAutopilotPrompt,
            modifier = Modifier.testTag("ultra_autopilot_prompt_dialog"),
            title = { Text("Enable Autopilot for Ultra?") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Turn on vSeeTrakr Autopilot Accessibility to open \"${pending.card.title}\"$epLabel automatically inside Ultra with zero extra remote input.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (state.isAutopilotRestricted) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Android 14 Restricted Settings detected: open App Info → Allow restricted settings first, then enable vSeeTrakr Autopilot in Accessibility.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Text(
                                text = "Manual Remote Key-Press Fallback:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            fallbackSteps.forEachIndexed { idx, step ->
                                Text(
                                    text = "${idx + 1}. $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = viewModel::launchPendingVodUltraWithoutAutopilot,
                        shape = dialogBtnShape,
                        modifier = Modifier
                            .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                            .testTag("ultra_autopilot_open_anyway_button")
                    ) {
                        Text("Open Ultra Anyway", maxLines = 1, softWrap = false)
                    }
                    if (state.isAutopilotRestricted) {
                        OutlinedButton(
                            onClick = viewModel::openAppInfoForAutopilot,
                            shape = dialogBtnShape,
                            modifier = Modifier
                                .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                                .testTag("ultra_autopilot_app_info_button")
                        ) {
                            Text("Open App Info", maxLines = 1, softWrap = false)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::openAccessibilitySettingsForAutopilot,
                    shape = dialogBtnShape,
                    modifier = Modifier
                        .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                        .testTag("ultra_autopilot_open_accessibility_button")
                ) {
                    Text("Accessibility Settings", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Android 14 Restricted-Key / Manual Remote Handoff Guidance Dialog
    state.autopilotFallbackGuidance?.let { guidance ->
        val dialogBtnShape = RoundedCornerShape(20.dp)
        AlertDialog(
            onDismissRequest = viewModel::dismissAutopilotFallbackGuidance,
            modifier = Modifier.testTag("autopilot_fallback_guidance_dialog"),
            title = { Text("Remote Handoff — ${guidance.targetAppName}") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = guidance.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (guidance.restrictedSettingsBlocked) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Android 14 restricted Accessibility actions. Open App Info → Allow restricted settings, then re-enable vSeeTrakr Autopilot.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    guidance.keyPressSteps.forEachIndexed { idx, step ->
                        Text(
                            text = "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (guidance.restrictedSettingsBlocked) {
                        OutlinedButton(
                            onClick = {
                                viewModel.dismissAutopilotFallbackGuidance()
                                viewModel.openAppInfoForAutopilot()
                            },
                            shape = dialogBtnShape,
                            modifier = Modifier
                                .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                                .testTag("autopilot_guidance_app_info_button")
                        ) {
                            Text("App Info", maxLines = 1, softWrap = false)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.dismissAutopilotFallbackGuidance()
                            viewModel.openAccessibilitySettingsForAutopilot()
                        },
                        shape = dialogBtnShape,
                        modifier = Modifier
                            .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                            .testTag("autopilot_guidance_accessibility_button")
                    ) {
                        Text("Accessibility", maxLines = 1, softWrap = false)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::dismissAutopilotFallbackGuidance,
                    shape = dialogBtnShape,
                    modifier = Modifier
                        .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                        .testTag("autopilot_guidance_dismiss_button")
                ) {
                    Text("Got It", maxLines = 1, softWrap = false)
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
            onDismiss = viewModel::closeProfilePicker,
            profileAvatarUrls = state.profileAvatarUrls,
            googleAccountPhotoUrl = state.googleUser?.photoUrl,
            importServerState = state.importServerState,
            googleDriveStatusMessage = state.googleDriveStatusMessage,
            isGoogleDriveBusy = state.isGoogleDriveBusy,
            onSetProfileAvatar = viewModel::setProfileAvatar,
            onStartAvatarQrServer = viewModel::startAvatarQrUploadServer,
            onImportAvatarFromGoogleDrive = viewModel::importProfileAvatarFromGoogleDrive
        )
    } else {
        state.pendingPinProfile?.let { pendingProfile ->
            ProfilePinPromptDialog(
                profile = pendingProfile,
                avatarUrl = state.profileAvatarUrls[pendingProfile.id],
                errorMessage = state.pinErrorMessage,
                onSubmitPin = viewModel::submitProfilePin,
                onDismiss = viewModel::dismissProfilePinPrompt
            )
        }
    }

    // Global Long-Press OK Watchlist & Quick Actions Dialog (accessible from any screen)
    val modalWatchlistsForGlobalPicker = remember(
        state.unifiedWatchlists,
        state.syncedWatchlists,
        state.vseeLists,
        state.combinedWatchlists,
        state.isTraktConnected
    ) {
        resolveUnifiedWatchlistsForModal(state)
    }
    globalQuickActionCard?.let { selectedCard ->
        val watchedKeys = state.watchedMediaKeys()
        val mediaKey = selectedCard.toProgressMediaKey()
        val isWatched = mediaKey in watchedKeys || selectedCard.key in watchedKeys
        val containingWatchlistIds = state.watchlistIdsContaining(selectedCard)
        val watchlistCount = containingWatchlistIds.size
        val isInWatchlist = watchlistCount > 0 ||
            mediaKey in state.watchlistMediaKeys ||
            selectedCard.key in state.watchlistMediaKeys
        val isInContinueWatching = state.continueWatchingItems.any {
            it.card.toProgressMediaKey() == mediaKey || it.card.key == selectedCard.key
        }
        val matchedDiscoverItem = state.discoverItems.firstOrNull { it.card.key == selectedCard.key }
        val roomHasCard = (selectedCard.tmdbId to selectedCard.isShow) in state.roomVodAvailabilityKeys
        val resolvedHasHeatVod = matchedDiscoverItem?.hasHeatVod
            ?: (selectedCard.availableOnVseeBox || roomHasCard)
        val resolvedHasVodUltra = matchedDiscoverItem?.hasVodUltra ?: false
        GlobalWatchlistQuickActionDialog(
            card = selectedCard,
            isWatched = isWatched,
            isInWatchlist = isInWatchlist,
            watchlistCount = if (watchlistCount > 0) watchlistCount else if (isInWatchlist) 1 else 0,
            isInContinueWatching = isInContinueWatching,
            unifiedWatchlists = modalWatchlistsForGlobalPicker,
            showPlayAction = true,
            hasHeatVod = resolvedHasHeatVod,
            hasVodUltra = resolvedHasVodUltra,
            onToggleDefaultWatchlist = {
                globalQuickActionCard = null
                globalWatchlistPickerCard = selectedCard
            },
            onMarkWatched = {
                globalQuickActionCard = null
                viewModel.toggleCardWatchedFromQuickMenu(selectedCard)
                viewModel.restoreFocusAfterLongPress()
            },
            onBlockedUnreleased = {
                viewModel.showMessage(com.example.data.repository.WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            },
            onWatchHeatVod = {
                globalQuickActionCard = null
                viewModel.quickLaunchOnHeatVod(selectedCard)
                viewModel.restoreFocusAfterLongPress()
            },
            onWatchVodUltra = {
                globalQuickActionCard = null
                viewModel.quickLaunchOnVodUltra(selectedCard)
                viewModel.restoreFocusAfterLongPress()
            },
            onResumeContinueWatching = if (isInContinueWatching) {
                {
                    globalQuickActionCard = null
                    viewModel.resumeContinueWatchingCard(selectedCard)
                    viewModel.restoreFocusAfterLongPress()
                }
            } else null,
            onRemoveFromContinueWatching = {
                globalQuickActionCard = null
                viewModel.removeFromContinueWatching(selectedCard)
                viewModel.restoreFocusAfterLongPress()
            },
            onOpenDetails = {
                globalQuickActionCard = null
                viewModel.restoreFocusAfterLongPress(clearOnly = true)
                viewModel.openTitle(selectedCard)
            },
            onDismiss = {
                globalQuickActionCard = null
                viewModel.restoreFocusAfterLongPress()
            }
        )
    }

    globalWatchlistPickerCard?.let { pickerCard ->
        WatchlistsSelectorModal(
            card = pickerCard,
            watchlists = modalWatchlistsForGlobalPicker,
            containingWatchlistIds = state.watchlistIdsContaining(pickerCard),
            onToggleWatchlist = { wlId -> viewModel.toggleCardInUnifiedWatchlist(wlId, pickerCard) },
            onDismiss = {
                globalWatchlistPickerCard = null
                viewModel.restoreFocusAfterLongPress()
            }
        )
    }

    // Double-Back Exit Confirmation Dialog on Home Screen ("Exit: Yes / No" with "No" focused by default)
    if (showHomeExitDialog) {
        HomeExitConfirmationDialog(
            onConfirmExit = {
                showHomeExitDialog = false
                viewModel.prepareCleanStartupResetForExit {
                    (context as? android.app.Activity)?.finish()
                }
            },
            onDismiss = {
                showHomeExitDialog = false
                homeDoubleBackTracker.reset()
            }
        )
    }

    // GitHub Releases Startup Auto-Updater Splash Dialog (gated so MainActivity never stacks a duplicate)
    if (renderUpdateDialog && state.showAppUpdateDialog) {
        state.availableAppUpdate?.let { release ->
            AppUpdateSplashDialog(
                release = release,
                isDownloading = state.isDownloadingAppUpdate,
                isInstalling = state.isInstallingAppUpdate,
                statusMessage = state.appUpdateStatusMessage,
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
    homeGridState: LazyGridState,
    discoverGridState: LazyGridState = rememberLazyGridState(),
    onLongPressCard: (com.example.ember.EmberCard) -> Unit,
    onLongPressCardWithContext: (
        card: com.example.ember.EmberCard,
        screen: EmberScreen,
        listKey: String?,
        selectionMode: String?,
        itemIndex: Int
    ) -> Unit = { card, _, _, _, _ -> onLongPressCard(card) }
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
            onOpenManageLists = viewModel::openConfigureHomeWatchlists,
            onSyncNow = {
                viewModel.syncAllCloudAndTraktNow()
                viewModel.loadCatalog(reset = true)
            },
            onQuickMarkWatched = viewModel::toggleCardWatchedFromQuickMenu,
            onQuickToggleWatchlist = viewModel::toggleCardWatchlistFromQuickMenu,
            onQuickWatchHeatVod = viewModel::quickLaunchOnHeatVod,
            onQuickWatchVodUltra = viewModel::quickLaunchOnVodUltra,
            onLongPressCard = onLongPressCard,
            onLongPressCardWithContext = { railKey, itemIdx, card ->
                onLongPressCardWithContext(card, EmberScreen.Home, railKey, null, itemIdx)
            },
            onSelectHomeRail = viewModel::recordLastViewedHomeRail,
            onOpenTitleFromRail = { railKey, card ->
                viewModel.openTitleFromList(card = card, listKey = railKey)
            },
            onOpenTitleFromRailWithIndex = { railKey, itemIdx, card ->
                viewModel.openTitleFromList(card = card, listKey = railKey, itemIndex = itemIdx)
            },
            onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
            onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("home") },
            onLoadMoreFullCatalog = viewModel::loadMoreFullCatalog,
            onLoadMoreFullCatalogWithCount = { count -> viewModel.loadMoreFullCatalog(count) },
            onSetFullCatalogStreamingNow = viewModel::setFullCatalogStreamingNowOnly
        )
        EmberScreen.Watchlists,
        EmberScreen.Lists -> if (
            state.currentScreen == EmberScreen.Watchlists ||
            (state.selectedListsSection != "smart_lists" &&
                !(state.selectedListsSection == "trakt" && state.showTraktHub))
        ) {
            EmberWatchlistsSplitScreen(
                state = state,
                onSelectUserList = viewModel::selectUnifiedWatchlist,
                onQueryChange = viewModel::updateListsQuery,
                onSubmitSearch = viewModel::submitListsSearch,
                onUpdateFilters = viewModel::updateFilters,
                onResetFilters = viewModel::resetFilters,
                onRefresh = {
                    viewModel.syncAllCloudAndTraktNow()
                    viewModel.loadCatalog(reset = true)
                },
                onOpenTitle = { card -> viewModel.openTitle(card) },
                onShowMessage = viewModel::showMessage,
                onCardFocused = viewModel::onHomeCardFocused,
                onContinueWatchingFocused = viewModel::onHomeContinueWatchingFocused,
                onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("home") },
                onOpenManageLists = viewModel::openConfigureHomeWatchlists,
                onLongPressCard = onLongPressCard,
                onLongPressCardWithContext = { listKey, itemIdx, card ->
                    onLongPressCardWithContext(card, state.currentScreen, listKey, "watchlists", itemIdx)
                },
                onOpenTitleFromList = { listKey, itemIdx, card ->
                    viewModel.openTitleFromList(
                        card = card,
                        listKey = listKey,
                        selectionMode = "watchlists",
                        itemIndex = itemIdx
                    )
                },
                onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
                onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("watchlists") },
                optionalSmartListsSeam = state.smartLists
            )
        } else {
            EmberListsScreen(
                state = state,
                selectedSection = state.selectedListsSection,
                onSelectSection = viewModel::selectListsSection,
                onConnectTrakt = viewModel::startTraktPairing,
                onCancelPairing = viewModel::cancelTraktPairing,
                onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
                onRefreshTrakt = { viewModel.refreshTraktAll(force = true) },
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
                onToggleSmartListOnHome = viewModel::toggleSmartListOnHome,
                onEditSmartList = viewModel::editSmartListInDrawer,
                onDeleteSmartList = viewModel::deleteSmartList,
                onPreviousCalendarWeek = viewModel::previousCalendarWeek,
                onTodayCalendarWeek = viewModel::jumpCalendarToToday,
                onNextCalendarWeek = viewModel::nextCalendarWeek,
                onRefreshCalendarWeek = viewModel::refreshCalendarWeek,
                onCalendarViewModeChange = viewModel::setCalendarViewMode,
                onCalendarMediaTypeChange = viewModel::setCalendarMediaType,
                onCalendarShowWatchedChange = viewModel::setCalendarShowWatched,
                onCalendarCycleWatchedFilter = viewModel::cycleCalendarWatchedFilter,
                onCalendarToggleWatchlistFilter = viewModel::toggleCalendarWatchlistFilter,
                onCalendarApplyWatchlistSelection = viewModel::applyCalendarWatchlistFilterSelection,
                onCalendarPremieresFinalesChange = viewModel::setCalendarPremieresFinalesOnly,
                onFocusCalendarEntry = viewModel::hydrateCalendarEntryPreview,
                onToggleCalendarEntryWatched = viewModel::toggleCalendarEntryWatched,
                onWatchCalendarHeatVod = viewModel::launchCalendarEntryOnHeatVod,
                onWatchCalendarVodUltra = viewModel::launchCalendarEntryOnVodUltra,
                onOpenPersonProfile = viewModel::openPersonProfile,
                onSignInGoogle = viewModel::signInWithGoogle,
                onSyncCloudNow = viewModel::syncAllCloudAndTraktNow,
                onOpenDiscover = {
                    viewModel.openDiscover(state.discoverMediaType, state.discoverCategory)
                },
                onLongPressCard = onLongPressCard,
                onLongPressCardWithContext = { screen, listKey, mode, itemIdx, card ->
                    onLongPressCardWithContext(card, screen, listKey, mode, itemIdx)
                },
                onOpenTitleFromWatchlist = { mode, listKey, card ->
                    viewModel.openTitleFromList(card = card, listKey = listKey, selectionMode = mode)
                },
                onOpenTitleFromWatchlistWithIndex = { mode, listKey, itemIdx, card ->
                    viewModel.openTitleFromList(card = card, listKey = listKey, selectionMode = mode, itemIndex = itemIdx)
                },
                onOpenTitleFromSmartListWithIndex = { smartListId, itemIdx, card ->
                    viewModel.openTitleFromList(
                        card = card,
                        listKey = smartListId,
                        selectionMode = "smart_lists",
                        itemIndex = itemIdx
                    )
                },
                onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
                onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("watchlists") },
                onSelectGlobalMediaType = viewModel::setGlobalMediaType
            )
        }
        EmberScreen.Trakt -> EmberListsScreen(
            state = state,
            selectedSection = if (state.showTraktHub) "trakt" else "smart_lists",
            onSelectSection = viewModel::selectListsSection,
            onConnectTrakt = viewModel::startTraktPairing,
            onCancelPairing = viewModel::cancelTraktPairing,
            onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
            onRefreshTrakt = { viewModel.refreshTraktAll(force = true) },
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
            onToggleSmartListOnHome = viewModel::toggleSmartListOnHome,
            onEditSmartList = viewModel::editSmartListInDrawer,
            onDeleteSmartList = viewModel::deleteSmartList,
            onPreviousCalendarWeek = viewModel::previousCalendarWeek,
            onTodayCalendarWeek = viewModel::jumpCalendarToToday,
            onNextCalendarWeek = viewModel::nextCalendarWeek,
            onRefreshCalendarWeek = viewModel::refreshCalendarWeek,
            onCalendarViewModeChange = viewModel::setCalendarViewMode,
            onCalendarMediaTypeChange = viewModel::setCalendarMediaType,
            onCalendarShowWatchedChange = viewModel::setCalendarShowWatched,
            onCalendarCycleWatchedFilter = viewModel::cycleCalendarWatchedFilter,
            onCalendarToggleWatchlistFilter = viewModel::toggleCalendarWatchlistFilter,
            onCalendarApplyWatchlistSelection = viewModel::applyCalendarWatchlistFilterSelection,
            onCalendarPremieresFinalesChange = viewModel::setCalendarPremieresFinalesOnly,
            onFocusCalendarEntry = viewModel::hydrateCalendarEntryPreview,
            onToggleCalendarEntryWatched = viewModel::toggleCalendarEntryWatched,
            onWatchCalendarHeatVod = viewModel::launchCalendarEntryOnHeatVod,
            onWatchCalendarVodUltra = viewModel::launchCalendarEntryOnVodUltra,
            onOpenPersonProfile = viewModel::openPersonProfile,
            onSignInGoogle = viewModel::signInWithGoogle,
            onSyncCloudNow = viewModel::syncAllCloudAndTraktNow,
            onOpenDiscover = {
                viewModel.openDiscover(state.discoverMediaType, state.discoverCategory)
            },
            onLongPressCard = onLongPressCard,
            onLongPressCardWithContext = { screen, listKey, mode, itemIdx, card ->
                onLongPressCardWithContext(card, screen, listKey, mode, itemIdx)
            },
            onOpenTitleFromWatchlist = { mode, listKey, card ->
                viewModel.openTitleFromList(card = card, listKey = listKey, selectionMode = mode)
            },
            onOpenTitleFromWatchlistWithIndex = { mode, listKey, itemIdx, card ->
                viewModel.openTitleFromList(card = card, listKey = listKey, selectionMode = mode, itemIndex = itemIdx)
            },
            onOpenTitleFromSmartListWithIndex = { smartListId, itemIdx, card ->
                viewModel.openTitleFromList(
                    card = card,
                    listKey = smartListId,
                    selectionMode = "smart_lists",
                    itemIndex = itemIdx
                )
            },
            onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
            onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("watchlists") },
            onSelectGlobalMediaType = viewModel::setGlobalMediaType
        )
        EmberScreen.Calendar -> EmberCalendarSection(
            state = state,
            onConnectTrakt = viewModel::startTraktPairing,
            onCancelPairing = viewModel::cancelTraktPairing,
            onOpenSettings = { viewModel.navigateTo(EmberScreen.Settings) },
            onRefreshTrakt = viewModel::refreshCalendarWeek,
            onOpenCalendarEntry = viewModel::openCalendarEntry,
            onOpenCalendarEntryWithIndex = { entry, itemIdx ->
                viewModel.openCalendarEntry(entry = entry, itemIndex = itemIdx)
            },
            onPreviousWeek = viewModel::previousCalendarWeek,
            onToday = viewModel::jumpCalendarToToday,
            onNextWeek = viewModel::nextCalendarWeek,
            onViewModeChange = viewModel::setCalendarViewMode,
            onMediaTypeChange = viewModel::setCalendarMediaType,
            onShowWatchedChange = viewModel::setCalendarShowWatched,
            onWatchedFilterChange = viewModel::setCalendarWatchedFilter,
            onCycleWatchedFilter = viewModel::cycleCalendarWatchedFilter,
            onToggleWatchlistFilter = viewModel::toggleCalendarWatchlistFilter,
            onApplyWatchlistSelection = viewModel::applyCalendarWatchlistFilterSelection,
            onPremieresFinalesOnlyChange = viewModel::setCalendarPremieresFinalesOnly,
            onOpenTraktFilters = { viewModel.openTraktFiltersDrawer("calendar") },
            onFocusCalendarEntry = viewModel::hydrateCalendarEntryPreview,
            onToggleEntryWatched = viewModel::toggleCalendarEntryWatched,
            onWatchHeatVod = viewModel::launchCalendarEntryOnHeatVod,
            onWatchVodUltra = viewModel::launchCalendarEntryOnVodUltra,
            onQuickToggleWatchlist = viewModel::quickToggleWatchlist,
            onOpenPersonProfile = viewModel::openPersonProfile,
            onLongPressCard = onLongPressCard,
            onLongPressEntryWithContext = { entryKey, itemIdx, card ->
                onLongPressCardWithContext(card, EmberScreen.Calendar, entryKey, null, itemIdx)
            },
            pendingReturnTarget = state.pendingDrillDownReturn,
            onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
            onAutoRefreshCalendar = { weekIso -> viewModel.autoRefreshCalendarOnAppear(weekIso) }
        )
        EmberScreen.Discover -> EmberDiscoverScreen(
            state = state,
            onSelectCategory = viewModel::openDiscover,
            onQueryChange = viewModel::updateDiscoverQuery,
            onSubmitSearch = viewModel::submitDiscoverSearch,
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
            onCloseInlineTrailer = viewModel::closeInlineTrailer,
            onLongPressCard = onLongPressCard,
            onLongPressCardWithContext = { catKey, itemIdx, card ->
                onLongPressCardWithContext(card, EmberScreen.Discover, catKey, null, itemIdx)
            },
            onOpenTitleFromCategory = { catKey, card ->
                viewModel.openTitleFromList(card = card, listKey = catKey)
            },
            onOpenTitleFromCategoryWithIndex = { catKey, itemIdx, card ->
                viewModel.openTitleFromList(card = card, listKey = catKey, itemIndex = itemIdx)
            },
            onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
            onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("discover") },
            onLoadMoreFullCatalog = viewModel::loadMoreFullCatalog,
            onLoadMoreFullCatalogWithCount = { count -> viewModel.loadMoreFullCatalog(count) },
            onSetFullCatalogStreamingNow = viewModel::setFullCatalogStreamingNowOnly,
            onOpenManageLists = viewModel::openConfigureHomeWatchlists,
            onLoadMoreCuratedDiscover = { count -> viewModel.loadMoreCuratedDiscover(count) },
            gridState = discoverGridState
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
                onSubmitSearch = viewModel::submitSearch,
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
                onOpenManageLists = viewModel::openConfigureHomeWatchlists,
                onSyncNow = {
                    viewModel.syncAllSyncedDataOnAppOpen(force = true)
                    viewModel.syncAllCloudAndTraktNow()
                    viewModel.loadCatalog(reset = true)
                },
                onQuickMarkWatched = viewModel::toggleCardWatchedFromQuickMenu,
                onQuickToggleWatchlist = viewModel::toggleCardWatchlistFromQuickMenu,
                onQuickWatchHeatVod = viewModel::quickLaunchOnHeatVod,
                onQuickWatchVodUltra = viewModel::quickLaunchOnVodUltra,
                onLongPressCard = onLongPressCard,
                onLongPressCardWithContext = { railKey, itemIdx, card ->
                    onLongPressCardWithContext(card, EmberScreen.Home, railKey, null, itemIdx)
                },
                onSelectHomeRail = viewModel::recordLastViewedHomeRail,
                onOpenTitleFromRail = { railKey, card ->
                    viewModel.openTitleFromList(card = card, listKey = railKey)
                },
                onOpenTitleFromRailWithIndex = { railKey, itemIdx, card ->
                    viewModel.openTitleFromList(card = card, listKey = railKey, itemIndex = itemIdx)
                },
                onConsumeReturnTarget = viewModel::consumeDrillDownReturn,
                onAutoRefreshLists = { viewModel.autoRefreshListsOnAppear("home") },
                onLoadMoreFullCatalog = viewModel::loadMoreFullCatalog,
                onLoadMoreFullCatalogWithCount = { count -> viewModel.loadMoreFullCatalog(count) },
                onSetFullCatalogStreamingNow = viewModel::setFullCatalogStreamingNowOnly
            )
        }
        EmberScreen.Settings -> EmberSettingsScreen(
            state = state,
            onRefreshStatus = viewModel::refreshBoxStatus,
            onConnectTrakt = viewModel::startTraktPairing,
            onDisconnectTrakt = viewModel::disconnectTrakt,
            onRefreshTrakt = { viewModel.refreshTraktAll(force = true) },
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
            onOpenGoogleSignInFallback = viewModel::openGoogleSignInFallback,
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
            onCheckForUpdates = { viewModel.checkForAppUpdate(silent = false) },
            onToggleWatchlistOnHome = viewModel::toggleWatchlistOnHome,
            onToggleSmartListOnHome = viewModel::toggleSmartListOnHome,
            onMoveHomeWatchlistRail = viewModel::moveHomeWatchlistRail,
            onResetHomeRails = viewModel::resetHomeRailsToDefaults,
            onOpenBuiltinRail = viewModel::openBuiltinRail,
            onOpenManageLists = { viewModel.openManageLists(initialTab = "manage") },
            onConsumeExpandHomeWatchlists = viewModel::consumeExpandHomeWatchlistsOnSettingsOpen,
            onRestoreDismissedContinueWatching = viewModel::restoreDismissedContinueWatching,
            onSetDefaultStartupWatchlist = viewModel::setDefaultStartupWatchlist,
            onSetTraktSyncEnabled = viewModel::setTraktSyncEnabled,
            onSwitchTraktAccount = viewModel::switchTraktAccount,
            onSwitchGoogleAccount = viewModel::switchGoogleAccount,
            onAddLinkedEmail = viewModel::addLinkedEmail,
            onSwitchActiveEmail = viewModel::switchActiveAccountEmail,
            onUnlinkEmail = viewModel::unlinkAccountEmail,
            onSetPreferredVoiceApp = viewModel::setPreferredVoiceApp,
            onResetPreferredVoiceApp = viewModel::resetPreferredVoiceApp,
            onImportFromGoogleDrive = viewModel::importWatchlistFromGoogleDrive,
            onExportToGoogleDrive = viewModel::exportWatchlistToGoogleDrive,
            onSetProfileAvatar = viewModel::setProfileAvatar,
            onStartAvatarQrServer = viewModel::startAvatarQrUploadServer,
            onImportAvatarFromGoogleDrive = viewModel::importProfileAvatarFromGoogleDrive,
            onCleanReinstallUpdate = viewModel::launchCleanReinstallAppUpdate
        )
    }
}

internal val SidebarVerticalPaddingDp = 10.dp
internal val SidebarBottomProfileButtonSizeDp = 42.dp
internal val SidebarBottomSettingsTopOffsetDp = SidebarVerticalPaddingDp + SidebarBottomProfileButtonSizeDp

@OptIn(ExperimentalComposeUiApi::class)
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
    activeProfileAvatarUrl: String? = null,
    onOpenProfilePicker: () -> Unit = {},
    onAutoExpand: () -> Unit = {},
    onAutoCollapse: () -> Unit = {},
    homeNavRequester: AttachedFocusRequester? = null,
    mainPaneEntryRequester: AttachedFocusRequester? = null
) {
    // Icon-only fixed-width left navigation rail:
    // Brand emblem at top -> main navigation icons -> single Profile-to-Settings button at bottom.
    val sidebarWidth = UiScalingConfig.SIDEBAR_COLLAPSED_WIDTH_DP
    val navLeafRequesters = remember { mutableMapOf<EmberScreen, AttachedFocusRequester>() }
    val settingsLeafRequester = remember { AttachedFocusRequester() }
    val activeSidebarScreen = when (current) {
        EmberScreen.Trakt -> EmberScreen.Lists
        else -> current
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(sidebarWidth)
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 6.dp, vertical = SidebarVerticalPaddingDp)
            .focusProperties {
                enter = {
                    val homeTarget = (homeNavRequester ?: navLeafRequesters[EmberScreen.Home])
                        ?.takeIf { it.isAttached }
                    val activeTarget = if (activeSidebarScreen == EmberScreen.Settings) {
                        settingsLeafRequester.takeIf { it.isAttached }
                    } else {
                        navLeafRequesters[activeSidebarScreen]?.takeIf { it.isAttached }
                    }
                    val firstAttached = screens.firstNotNullOfOrNull {
                        navLeafRequesters[it]?.takeIf { r -> r.isAttached }
                    } ?: settingsLeafRequester.takeIf { it.isAttached }
                    (homeTarget ?: activeTarget ?: firstAttached)?.requester ?: FocusRequester.Default
                }
                if (mainPaneEntryRequester != null) {
                    exit = { direction ->
                        if (direction == FocusDirection.Right && mainPaneEntryRequester.isAttached) {
                            mainPaneEntryRequester.requester
                        } else {
                            FocusRequester.Default
                        }
                    }
                }
            }
            .focusGroup()
            .testTag("ember_collapsible_sidebar"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Brand Mark: Slate & silver metallic tracker emblem across sidebar states
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .size(38.dp)
                .testTag("sidebar_brand_emblem")
        ) {
            StyleKitEmblem(
                role = BrandEmblemRole.SLATE_SILVER,
                contentDescription = "vSeeTrakr",
                shape = RoundedCornerShape(10.dp),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.weight(0.65f))

        // Main Icon-Only Navigation Stack:
        // House (Home) -> Stars (Smart Lists) -> Calendar -> Compass (Discover) (-> optional Live TV)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            val hasWatchlistsDestination = EmberScreen.Watchlists in screens
            screens.forEach { screen ->
                val selected = when (screen) {
                    EmberScreen.Watchlists -> current == EmberScreen.Watchlists ||
                        (current == EmberScreen.Lists &&
                            selectedListsSection != "smart_lists" &&
                            selectedListsSection != "trakt")
                    EmberScreen.Lists -> if (hasWatchlistsDestination) {
                        (current == EmberScreen.Lists &&
                            (selectedListsSection == "smart_lists" || selectedListsSection == "trakt")) ||
                            current == EmberScreen.Trakt
                    } else {
                        current == EmberScreen.Lists || current == EmberScreen.Trakt
                    }
                    EmberScreen.Calendar -> current == EmberScreen.Calendar
                    EmberScreen.Discover -> current == EmberScreen.Discover
                    else -> screen == current
                }
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = RoundedCornerShape(12.dp)
                val leafRequester = remember(screen, homeNavRequester) {
                    if (screen == EmberScreen.Home && homeNavRequester != null) {
                        navLeafRequesters[screen] = homeNavRequester
                        homeNavRequester
                    } else {
                        navLeafRequesters.getOrPut(screen) { AttachedFocusRequester() }
                    }
                }
                Surface(
                    onClick = { onSelect(screen) },
                    interactionSource = interaction,
                    shape = shape,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else if (focused) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        Color.Transparent
                    },
                    border = if (selected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    } else {
                        null
                    },
                    contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(42.dp)
                        .attachSafeFocusRequester(leafRequester)
                        .tvFocusBorderOverlay(focused = focused, shape = shape)
                        .testTag("nav_${screen.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        StyleKitIcon(
                            token = StyleKitIcons.screenIconToken(screen),
                            contentDescription = screenSidebarLabel(screen),
                            tint = if (selected || focused) Color.White else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Bottom-left Single Profile-to-Settings Button:
        // Displays active profile avatar image or initials badge and opens Settings directly.
        // Falls back to the Settings gear icon when neither an avatar image nor initials exist.
        val settingsSelected = current == EmberScreen.Settings
        val userInteraction = remember { MutableInteractionSource() }
        val userFocused by userInteraction.collectIsFocusedAsState()
        val normalizedAvatarUrl = activeProfileAvatarUrl?.trim()?.takeIf { it.isNotBlank() }
        val cleanInitials = activeProfile.avatarInitials.trim()
        val showProfileAvatar = normalizedAvatarUrl != null || cleanInitials.isNotBlank()
        val buttonShape = if (showProfileAvatar) CircleShape else RoundedCornerShape(10.dp)
        Surface(
            onClick = onOpenSettings,
            interactionSource = userInteraction,
            shape = buttonShape,
            color = when {
                showProfileAvatar && settingsSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                showProfileAvatar -> Color.Transparent
                settingsSelected -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
            border = if (showProfileAvatar) {
                if (settingsSelected && !userFocused) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                }
            } else {
                BorderStroke(
                    width = 1.dp,
                    color = if (settingsSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                )
            },
            modifier = Modifier
                .size(SidebarBottomProfileButtonSizeDp)
                .attachSafeFocusRequester(settingsLeafRequester)
                .tvFocusBorderOverlay(focused = userFocused, shape = buttonShape)
                .testTag("sidebar_user_settings_chip")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (showProfileAvatar) {
                    ProfileAvatarBadge(
                        initials = cleanInitials,
                        colorHex = activeProfile.avatarColorHex,
                        size = 36.dp,
                        isKidsProfile = activeProfile.isKidsProfile,
                        isPinProtected = activeProfile.isPinProtected,
                        isFocused = userFocused || settingsSelected,
                        ringWidth = 2.2.dp,
                        avatarUrl = normalizedAvatarUrl,
                        modifier = Modifier.testTag("sidebar_profile_settings_avatar")
                    )
                } else {
                    StyleKitIcon(
                        token = StyleKitIconToken.SETTINGS,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier
                            .size(20.dp)
                            .testTag("sidebar_settings_gear_fallback")
                    )
                }
            }
        }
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

/**
 * Global padding and clearance settings for the persistent upper-right Date • Time clock pill
 * applied consistently across every screen in vSeeTrakr (matching Detail-Movies.jpg).
 */
val GlobalClockOverlayTopPadding = 12.dp
val GlobalClockOverlayEndPadding = 20.dp
val GlobalClockPillHeight = 38.dp
val GlobalClockPillHorizontalPadding = 14.dp
val GlobalClockPillVerticalPadding = 7.dp
val GlobalClockHeaderClearanceEnd = 204.dp

/**
 * Global top-bar overflow guard enforcing reserved right-side clearance for the persistent
 * upper-right Date • Time clock pill while preserving outer padding for unclipped focus rings.
 */
fun Modifier.tvTopBarClockSafeArea(): Modifier =
    this
        .padding(end = GlobalClockHeaderClearanceEnd)
        .clipToBounds()
        .padding(start = 3.dp, top = 3.dp, bottom = 3.dp)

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
            .height(GlobalClockPillHeight)
            .testTag("nabo_clock_date_overlay")
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = GlobalClockPillHorizontalPadding,
                vertical = GlobalClockPillVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.testTag("nabo_header_date")
            )
            Text(
                text = "•",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.testTag("nabo_header_clock")
            )
        }
    }
}

@Composable
internal fun GoogleDeviceQrDialog(
    isLoading: Boolean,
    deviceCode: GoogleDeviceCode?,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    fallbackReason: String? = null,
    isTvOAuthConfigured: Boolean = false,
    onWebOAuthSignIn: (String?) -> Unit = {},
    onOpenAddAccount: () -> Unit = {},
    onRetrySystemSignIn: () -> Unit = {}
) {
    var manualEmail by rememberSaveable { mutableStateOf("") }
    var emailValidationError by remember { mutableStateOf<String?>(null) }
    val qrBitmap = remember(deviceCode?.verificationUrlComplete) {
        deviceCode?.verificationUrlComplete?.let { url ->
            QrCodeGenerator.generateQrBitmap(url, sizePx = 480)?.asImageBitmap()
        }
    }
    val btnShape = RoundedCornerShape(20.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val wideLayout = maxWidth >= 780.dp

            val authSheet: @Composable (Modifier) -> Unit = { sheetModifier ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = sheetModifier.testTag("google_device_qr_dialog")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (deviceCode != null) "Sign in with Google (TV QR)" else "Sign in with Google",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 430.dp)
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!fallbackReason.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = fallbackReason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            when {
                                isLoading -> {
                                    CircularProgressIndicator()
                                    Text("Connecting to Google Sign-In…")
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
                                                    .size(180.dp)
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

                            if (!error.isNullOrBlank()) {
                                Text(
                                    text = error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Manual Google Account Entry + Alternative Browser / TV Settings Sign-In
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = "Manual / Browser Google Sign-In",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "No Google account on this box or limited Play Services? Enter your Google email (optional) to pre-fill browser sign-in, or add your Google account in TV Settings.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    com.example.ui.components.TvClickOnlyOutlinedTextField(
                                        value = manualEmail,
                                        onValueChange = {
                                            manualEmail = it
                                            emailValidationError = null
                                        },
                                        label = { Text("Google Email (optional)") },
                                        placeholder = { Text("you@gmail.com") },
                                        singleLine = true,
                                        isError = emailValidationError != null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("google_fallback_email_input")
                                    )
                                    emailValidationError?.let { validationErr ->
                                        Text(
                                            text = validationErr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            val trimmed = manualEmail.trim()
                                            if (trimmed.isNotEmpty() && !com.example.data.remote.GoogleAuthManager.isValidEmailFormat(trimmed)) {
                                                emailValidationError = "Enter a valid Google email address or leave blank."
                                            } else {
                                                emailValidationError = null
                                                onWebOAuthSignIn(trimmed.takeIf { it.isNotEmpty() })
                                            }
                                        },
                                        enabled = !isLoading,
                                        shape = btnShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                                            .testTag("google_fallback_web_signin_button")
                                    ) {
                                        Text("Sign in via Google Browser", maxLines = 1, softWrap = false)
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = onOpenAddAccount,
                                            shape = btnShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                                                .testTag("google_fallback_add_account_button")
                                        ) {
                                            Text("Add TV Account", maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = onRetrySystemSignIn,
                                            enabled = !isLoading,
                                            shape = btnShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                                                .testTag("google_fallback_retry_system_button")
                                        ) {
                                            Text("Retry System", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                shape = btnShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                                    .testTag("google_fallback_cancel_button")
                            ) { Text("Close", maxLines = 1, softWrap = false) }
                            if (isTvOAuthConfigured && deviceCode == null && !isLoading) {
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = onRetry,
                                    shape = btnShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                                        .testTag("google_fallback_qr_button")
                                ) { Text("Use TV QR Code", maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
            }

            if (wideLayout) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.widthIn(max = 900.dp)
                ) {
                    authSheet(Modifier.widthIn(min = 380.dp, max = 520.dp))
                    AuthDebugLogPanel(
                        errorSummary = error ?: fallbackReason,
                        modifier = Modifier.width(340.dp),
                        testTag = "google_auth_debug_panel"
                    )
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    authSheet(Modifier.fillMaxWidth())
                    AuthDebugLogPanel(
                        errorSummary = error ?: fallbackReason,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "google_auth_debug_panel"
                    )
                }
            }
        }
    }
}

internal fun screenSidebarLabel(screen: EmberScreen): String = when (screen) {
    EmberScreen.Home -> "Continue Watching"
    EmberScreen.Watchlists -> "Lists"
    EmberScreen.Lists -> "Smart Lists"
    else -> screen.label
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

/**
 * Deterministic double-back detector for the Home screen.
 * Returns `true` only when a second Back press occurs within [windowMs] of the first press.
 */
class HomeDoubleBackExitTracker(
    private val windowMs: Long = DEFAULT_DOUBLE_BACK_WINDOW_MS
) {
    private var lastBackPressMs: Long = Long.MIN_VALUE

    fun onBackPressed(nowMs: Long): Boolean {
        val elapsed = nowMs - lastBackPressMs
        return if (lastBackPressMs != Long.MIN_VALUE && elapsed in 0L..windowMs) {
            lastBackPressMs = Long.MIN_VALUE
            true
        } else {
            lastBackPressMs = nowMs
            false
        }
    }

    fun reset() {
        lastBackPressMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_DOUBLE_BACK_WINDOW_MS = 2_000L
    }
}

/**
 * D-pad friendly exit confirmation prompt opened when double-clicking Back on the Home screen.
 * Focuses "No" by default so accidental OK presses never close vSeeTrakr unintentionally.
 */
@Composable
fun HomeExitConfirmationDialog(
    onConfirmExit: () -> Unit,
    onDismiss: () -> Unit
) {
    val noFocusRequester = remember { FocusRequester() }
    val btnShape = TrakrStyle.ChipShape

    LaunchedEffect(Unit) {
        noFocusRequester.safeRequestFocusAfterFrame()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = TrakrStyle.DialogShape,
        modifier = Modifier.testTag("home_exit_confirm_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.EXIT,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Exit ${TrakrStyle.BRAND_NAME}?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Text(
                text = "Exit: Yes / No",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home_exit_confirm_message")
            )
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onConfirmExit,
                    shape = btnShape,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                        .testTag("home_exit_yes_button")
                ) {
                    Text(
                        text = "Yes",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Button(
                    onClick = onDismiss,
                    shape = btnShape,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .focusRequester(noFocusRequester)
                        .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                        .testTag("home_exit_no_button")
                ) {
                    Text(
                        text = "No",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    )
}
