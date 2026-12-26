package com.example

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isNotFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.UserReviewItem
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberSeason
import com.example.ember.EmberSortDirection
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.resolveReturnFocusIndex
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberPosterCard
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.EmberTitleOverlay
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.drawSafeFocusOutline
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvFocusGreen
import com.example.ui.components.tvFocusYellow
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.EmeraldWatched
import com.example.ui.theme.FocusBrightGreen
import com.example.ui.theme.FocusYellowDark
import com.example.ui.theme.FocusYellowLight
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-tvdpi")
class TvDpadFocusAndGreenHighlightRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun focusHighlightUsesBrightGreenAndClampsCollapsingBoundsSafely() {
        var darkGreen = Color.Unspecified
        var lightGreen = Color.Unspecified
        var legacyAlias = Color.Unspecified

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                darkGreen = tvFocusGreen()
                legacyAlias = tvFocusYellow()
                Box(
                    modifier = Modifier
                        .size(0.dp)
                        .tvSelectionOutline(selected = true, shape = RoundedCornerShape(50))
                )
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .tvFocusBorderOverlay(focused = true, shape = RoundedCornerShape(14.dp), focusedStrokeWidth = 4.dp)
                )
                Canvas(modifier = Modifier.size(0.dp)) {
                    drawSafeFocusOutline(shape = CircleShape, color = FocusBrightGreen, strokeWidth = 3.dp)
                }
                Canvas(modifier = Modifier.size(2.dp)) {
                    drawSafeFocusOutline(shape = RoundedCornerShape(50), color = FocusBrightGreen, strokeWidth = 6.dp)
                }
            }
            VSeeTrakrTheme(darkTheme = false) {
                lightGreen = tvFocusGreen()
            }
        }
        composeRule.waitForIdle()

        assertEquals(Color(0xFF00E676), darkGreen)
        assertEquals(Color(0xFF00E676), lightGreen)
        assertEquals(Color(0xFF00E676), legacyAlias)
        assertEquals(Color(0xFF00E676), FocusYellowDark)
        assertEquals(Color(0xFF00E676), FocusYellowLight)
        assertNotEquals(EmeraldWatched, darkGreen)
    }

    @OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
    @Test
    fun coldStartFocusesHomeAndDpadMovesBetweenSidebarAndTopLeftPillWithoutExtraOk() {
        val sampleCards = listOf(
            EmberCard(key = "show/101", type = "show", title = "Alpha Show"),
            EmberCard(key = "show/102", type = "show", title = "Beta Show"),
            EmberCard(key = "show/103", type = "show", title = "Gamma Show")
        )
        val homeState = EmberUiState(
            currentScreen = EmberScreen.Home,
            filters = EmberFilters(type = "show"),
            lastViewedHomeRailId = "wl_main",
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_main",
                    name = "My Shows",
                    source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                    items = sampleCards
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                val homeNavRequester = remember { AttachedFocusRequester() }
                val mainPaneEntryRequester = remember { AttachedFocusRequester() }
                var currentScreen by remember { mutableStateOf(EmberScreen.Home) }

                LaunchedEffect(Unit) {
                    homeNavRequester.safeRequestFocusAfterFrame(retryNextFrame = true)
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    EmberSidebar(
                        screens = listOf(
                            EmberScreen.Home,
                            EmberScreen.Lists,
                            EmberScreen.Calendar,
                            EmberScreen.Discover
                        ),
                        current = currentScreen,
                        isExpanded = false,
                        onToggleExpanded = {},
                        googleUser = null,
                        traktUsername = null,
                        vseeEmail = null,
                        onSelect = { currentScreen = it },
                        onOpenSettings = { currentScreen = EmberScreen.Settings },
                        homeNavRequester = homeNavRequester,
                        mainPaneEntryRequester = mainPaneEntryRequester
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusProperties {
                                enter = {
                                    if (mainPaneEntryRequester.isAttached) {
                                        mainPaneEntryRequester.requester
                                    } else {
                                        FocusRequester.Default
                                    }
                                }
                            }
                            .focusGroup()
                            .testTag("ember_main_content_pane")
                    ) {
                        CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntryRequester) {
                            EmberHomeScreen(
                                state = homeState.copy(currentScreen = currentScreen),
                                onQueryChange = {},
                                onUpdateFilters = {},
                                onResetFilters = {},
                                onRefresh = {},
                                onLoadMore = {},
                                onOpenTitle = {},
                                onShowMessage = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Cold start lands deterministically on HOME (nav_home)
        composeRule.onNodeWithTag("nav_home").assertIsFocused()

        // 2. Single D-pad Right leaves sidebar directly onto the top/left-most live pill (filter_pill_shows)
        composeRule.onNodeWithTag("nav_home").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()
        composeRule.onNodeWithTag("ember_main_content_pane").assert(isNotFocusable())

        // 3. Single D-pad Down from top bar lands directly on a live poster card without an extra OK press
        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/101").assertIsFocused()

        // 4. Single D-pad Up returns to top bar live leaf pill, and single D-pad Left returns to HOME (nav_home)
        composeRule.onNodeWithTag("poster_card_show/101").performKeyInput {
            pressKey(Key.DirectionUp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()

        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsFocused()
    }

    @OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
    @Test
    fun enteringSidebarFromNonHomeScreenStillDefaultsToHome() {
        val sampleCards = listOf(
            EmberCard(key = "show/201", type = "show", title = "Delta Show")
        )
        val stateOnDiscover = EmberUiState(
            currentScreen = EmberScreen.Discover,
            filters = EmberFilters(type = "show"),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_1",
                    name = "My Shows",
                    source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                    items = sampleCards
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                val homeNavRequester = remember { AttachedFocusRequester() }
                val mainPaneEntryRequester = remember { AttachedFocusRequester() }

                LaunchedEffect(Unit) {
                    mainPaneEntryRequester.safeRequestFocusAfterFrame(retryNextFrame = true)
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    EmberSidebar(
                        screens = listOf(
                            EmberScreen.Home,
                            EmberScreen.Lists,
                            EmberScreen.Calendar,
                            EmberScreen.Discover
                        ),
                        current = EmberScreen.Discover,
                        isExpanded = false,
                        onToggleExpanded = {},
                        googleUser = null,
                        traktUsername = null,
                        vseeEmail = null,
                        onSelect = {},
                        onOpenSettings = {},
                        homeNavRequester = homeNavRequester,
                        mainPaneEntryRequester = mainPaneEntryRequester
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusGroup()
                            .testTag("ember_main_content_pane")
                    ) {
                        CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntryRequester) {
                            EmberHomeScreen(
                                state = stateOnDiscover,
                                onQueryChange = {},
                                onUpdateFilters = {},
                                onResetFilters = {},
                                onRefresh = {},
                                onLoadMore = {},
                                onOpenTitle = {},
                                onShowMessage = {}
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        // Even while current == Discover, entering sidebar defaults to HOME
        composeRule.onNodeWithTag("nav_home").assertIsFocused()
    }

    @Test
    fun postDetailCloseRestoresExactPosterOrLeftNeighborWhenRemoved() {
        val allCards = listOf(
            EmberCard(key = "show/1", type = "show", title = "Show One"),
            EmberCard(key = "show/2", type = "show", title = "Show Two"),
            EmberCard(key = "show/3", type = "show", title = "Show Three"),
            EmberCard(key = "show/4", type = "show", title = "Show Four")
        )

        // Verify left-neighbor resolution helper directly
        assertEquals(
            2,
            resolveReturnFocusIndex(
                cardKeys = listOf("show/1", "show/2", "show/3", "show/4"),
                targetCardKey = "show/3",
                previousIndex = 2,
                preferNextOnRemoval = false
            )
        )
        assertEquals(
            1, // Removed show/3 (index 2) -> moves to left neighbor show/2 (index 1)
            resolveReturnFocusIndex(
                cardKeys = listOf("show/1", "show/2", "show/4"),
                targetCardKey = "show/3",
                previousIndex = 2,
                preferNextOnRemoval = false
            )
        )
        assertEquals(
            0, // Removed show/1 (index 0) -> clamped to 0 (show/2)
            resolveReturnFocusIndex(
                cardKeys = listOf("show/2", "show/3", "show/4"),
                targetCardKey = "show/1",
                previousIndex = 0,
                preferNextOnRemoval = false
            )
        )

        // End-to-end Compose test: click poster at index 2 ("show/3"), open detail overlay (unmounting Home),
        // remove "show/3" while in detail, then close detail -> Home re-mounts and restores focus to left neighbor "show/2"!
        var openedRail by mutableStateOf<String?>(null)
        var openedIndex by mutableStateOf(-1)
        var openedKey by mutableStateOf<String?>(null)
        var showDetailOverlay by mutableStateOf(false)
        var currentCards by mutableStateOf(allCards)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                if (showDetailOverlay) {
                    Box(modifier = Modifier.fillMaxSize().testTag("mock_detail_overlay"))
                } else {
                    EmberHomeScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Home,
                            filters = EmberFilters(type = "show"),
                            lastViewedHomeRailId = "wl_shows",
                            homeWatchlistRails = listOf(
                                EmberHomeWatchlistRail(
                                    watchlistId = "wl_shows",
                                    name = "Shows",
                                    source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                                    items = currentCards
                                )
                            ),
                            pendingDrillDownReturn = pendingReturn
                        ),
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onOpenTitleFromRailWithIndex = { railKey, itemIdx, card ->
                            openedRail = railKey
                            openedIndex = itemIdx
                            openedKey = card.key
                            showDetailOverlay = true
                        },
                        pendingReturnTarget = pendingReturn,
                        onConsumeReturnTarget = { pendingReturn = null },
                        onShowMessage = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Click poster #3 (index 2)
        composeRule.onNodeWithTag("poster_card_show/3").performClick()
        composeRule.waitForIdle()
        assertEquals("wl_shows", openedRail)
        assertEquals(2, openedIndex)
        assertEquals("show/3", openedKey)

        // Case A: Close detail while show/3 is still present -> restores focus directly onto show/3
        composeRule.runOnIdle {
            pendingReturn = DrillDownReturnTarget(
                screen = EmberScreen.Home,
                listKey = openedRail,
                cardKey = openedKey!!,
                itemIndex = openedIndex,
                preferNextOnRemoval = false
            )
            showDetailOverlay = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/3").assertIsFocused()

        // Case B: Open show/3 again, remove show/3 while in detail, close detail -> restores focus to LEFT neighbor (show/2)!
        composeRule.onNodeWithTag("poster_card_show/3").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            currentCards = allCards.filterNot { it.key == "show/3" }
            pendingReturn = DrillDownReturnTarget(
                screen = EmberScreen.Home,
                listKey = openedRail,
                cardKey = openedKey!!,
                itemIndex = openedIndex,
                preferNextOnRemoval = false
            )
            showDetailOverlay = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2").assertIsFocused()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun singleBackPressClosesEmberTitleOverlayAndSubDialogsAndRestoresHomePosterWithoutStealingToShowToggle() {
        val allCards = listOf(
            EmberCard(key = "show/1", type = "show", title = "Show One"),
            EmberCard(key = "show/2", type = "show", title = "Show Two"),
            EmberCard(key = "show/3", type = "show", title = "Show Three"),
            EmberCard(key = "show/4", type = "show", title = "Show Four")
        )
        val sampleSeasons = listOf(
            EmberSeason(
                number = 1,
                episodes = listOf(EmberEpisode(episode = 1, title = "Pilot", airDate = "2024-01-01"))
            )
        )
        val sampleReview = UserReviewItem(
            id = "rev_1",
            author = "Critic One",
            rating = "9/10",
            content = "Great pilot episode.",
            createdAt = "2024-01-02"
        )

        var activeCard by mutableStateOf<EmberCard?>(null)
        var originTarget by mutableStateOf<DrillDownReturnTarget?>(null)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var currentCards by mutableStateOf(allCards)
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VSeeTrakrTheme(darkTheme = true) {
                val homeNavRequester = remember { AttachedFocusRequester() }
                val mainPaneEntryRequester = remember { AttachedFocusRequester() }
                val uiState = EmberUiState(
                    currentScreen = EmberScreen.Home,
                    filters = EmberFilters(type = "show"),
                    lastViewedHomeRailId = "wl_shows",
                    homeWatchlistRails = listOf(
                        EmberHomeWatchlistRail(
                            watchlistId = "wl_shows",
                            name = "Shows",
                            source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                            items = currentCards
                        )
                    ),
                    activeCard = activeCard,
                    activeSeasons = if (activeCard != null) sampleSeasons else emptyList(),
                    selectedSeasonNumber = if (activeCard != null) 1 else null,
                    activeImdbHeaderBar = if (activeCard != null) {
                        ImdbHeaderBarUiModel(reviews = listOf(sampleReview))
                    } else null,
                    pendingDrillDownReturn = pendingReturn
                )

                if (uiState.activeCard != null) {
                    EmberTitleOverlay(
                        state = uiState,
                        onClose = {
                            val returnTarget = originTarget?.copy(token = System.nanoTime())
                            originTarget = null
                            activeCard = null
                            pendingReturn = returnTarget
                        },
                        onRetry = {},
                        onSelectSeason = {},
                        onLaunchHeatVod = { _, _, _ -> },
                        onSearchHeatVod = {},
                        onLaunchVodUltra = { _, _, _ -> },
                        onPlayTrailer = {},
                        onToggleMovieWatched = {},
                        onToggleEpisodeWatched = { _, _, _ -> },
                        onToggleTraktWatchlist = {},
                        onToggleVseeList = { _, _ -> }
                    )
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Calendar, EmberScreen.Discover),
                            current = EmberScreen.Home,
                            isExpanded = false,
                            onToggleExpanded = {},
                            googleUser = null,
                            traktUsername = null,
                            vseeEmail = null,
                            onSelect = {},
                            onOpenSettings = {},
                            homeNavRequester = homeNavRequester,
                            mainPaneEntryRequester = mainPaneEntryRequester
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .focusProperties {
                                    enter = {
                                        when {
                                            uiState.pendingDrillDownReturn != null -> FocusRequester.Default
                                            mainPaneEntryRequester.isAttached -> mainPaneEntryRequester.requester
                                            else -> FocusRequester.Default
                                        }
                                    }
                                }
                                .focusGroup()
                                .testTag("ember_main_content_pane")
                        ) {
                            CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntryRequester) {
                                EmberHomeScreen(
                                    state = uiState,
                                    onQueryChange = {},
                                    onUpdateFilters = {},
                                    onResetFilters = {},
                                    onRefresh = {},
                                    onLoadMore = {},
                                    onOpenTitle = {},
                                    onOpenTitleFromRailWithIndex = { railKey, itemIdx, card ->
                                        originTarget = DrillDownReturnTarget(
                                            screen = EmberScreen.Home,
                                            listKey = railKey,
                                            cardKey = card.key,
                                            itemIndex = itemIdx,
                                            preferNextOnRemoval = false
                                        )
                                        pendingReturn = null
                                        activeCard = card
                                    },
                                    pendingReturnTarget = uiState.pendingDrillDownReturn,
                                    onConsumeReturnTarget = { pendingReturn = null },
                                    onShowMessage = {}
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertNotNull(backDispatcher)

        // 1. Open Show Three (index 2) -> EmberTitleOverlay mounts
        composeRule.onNodeWithTag("poster_card_show/3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_title_overlay").assertExists()

        // 2. Single Back press immediately dismisses EmberTitleOverlay and restores focus to Show Three (NOT SHOW toggle)
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_title_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_show/3").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()
        assertNull(pendingReturn)

        // 3. Re-open Show Three, open Show Overview sub-overlay -> 1 Back closes Show Overview, next 1 Back dismisses TitleOverlay
        composeRule.onNodeWithTag("poster_card_show/3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertExists()

        // First Back closes sub-overlay only
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("ember_title_overlay").assertExists()

        // Remove Show Three while in detail, then single Back immediately dismisses TitleOverlay -> focus lands on left neighbor Show Two
        composeRule.runOnIdle {
            currentCards = allCards.filterNot { it.key == "show/3" }
            backDispatcher!!.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_title_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_show/2").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()
        assertNull(pendingReturn)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun discoverReturnRestoresExactPosterOrLeftNeighborWithoutStealingToShowToggle() {
        val allItems = listOf(
            CuratedDiscoverItem(card = EmberCard(key = "show/301", type = "show", title = "Discover One")),
            CuratedDiscoverItem(card = EmberCard(key = "show/302", type = "show", title = "Discover Two")),
            CuratedDiscoverItem(card = EmberCard(key = "show/303", type = "show", title = "Discover Three")),
            CuratedDiscoverItem(card = EmberCard(key = "show/304", type = "show", title = "Discover Four"))
        )
        var activeCard by mutableStateOf<EmberCard?>(null)
        var originTarget by mutableStateOf<DrillDownReturnTarget?>(null)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var currentItems by mutableStateOf(allItems)
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VSeeTrakrTheme(darkTheme = true) {
                val mainPaneEntryRequester = remember { AttachedFocusRequester() }
                val uiState = EmberUiState(
                    currentScreen = EmberScreen.Discover,
                    discoverMediaType = "show",
                    discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                    discoverFilters = EmberFilters(type = "show"),
                    discoverItems = currentItems,
                    activeCard = activeCard,
                    pendingDrillDownReturn = pendingReturn
                )

                if (uiState.activeCard != null) {
                    EmberTitleOverlay(
                        state = uiState,
                        onClose = {
                            val returnTarget = originTarget?.copy(token = System.nanoTime())
                            originTarget = null
                            activeCard = null
                            pendingReturn = returnTarget
                        },
                        onRetry = {},
                        onSelectSeason = {},
                        onLaunchHeatVod = { _, _, _ -> },
                        onSearchHeatVod = {},
                        onLaunchVodUltra = { _, _, _ -> },
                        onPlayTrailer = {},
                        onToggleMovieWatched = {},
                        onToggleEpisodeWatched = { _, _, _ -> },
                        onToggleTraktWatchlist = {},
                        onToggleVseeList = { _, _ -> }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties {
                                enter = {
                                    when {
                                        uiState.pendingDrillDownReturn != null -> FocusRequester.Default
                                        mainPaneEntryRequester.isAttached -> mainPaneEntryRequester.requester
                                        else -> FocusRequester.Default
                                    }
                                }
                            }
                            .focusGroup()
                            .testTag("ember_main_content_pane")
                    ) {
                        CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntryRequester) {
                            EmberDiscoverScreen(
                                state = uiState,
                                onSelectCategory = { _, _ -> },
                                onQueryChange = {},
                                onUpdateFilters = {},
                                onResetFilters = {},
                                onRefresh = {},
                                onOpenTitle = {},
                                onOpenTitleFromCategoryWithIndex = { catKey, itemIdx, card ->
                                    originTarget = DrillDownReturnTarget(
                                        screen = EmberScreen.Discover,
                                        listKey = catKey,
                                        cardKey = card.key,
                                        itemIndex = itemIdx,
                                        preferNextOnRemoval = false
                                    )
                                    pendingReturn = null
                                    activeCard = card
                                },
                                onItemFocused = {},
                                onQuickToggleWatchlist = {},
                                onPlayTrailer = {},
                                onShowMessage = {},
                                pendingReturnTarget = uiState.pendingDrillDownReturn,
                                onConsumeReturnTarget = { pendingReturn = null }
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Open Discover Three (index 2) and press Back once -> focus returns to exact poster (NOT SHOW toggle)
        composeRule.onNodeWithTag("poster_card_show/303").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_title_overlay").assertExists()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_title_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_show/303").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()

        // 2. Open Discover Three again, remove it, press Back once -> focus lands on left neighbor Discover Two
        composeRule.onNodeWithTag("poster_card_show/303").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            currentItems = allItems.filterNot { it.card.key == "show/303" }
            backDispatcher!!.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/302").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()
    }

    @Test
    fun homeDoesNotConsumePendingReturnTargetWhileCatalogIsStillLoading() {
        val loadedCards = listOf(
            EmberCard(key = "show/501", type = "show", title = "Loaded One"),
            EmberCard(key = "show/502", type = "show", title = "Loaded Two")
        )
        var isLoading by mutableStateOf(true)
        var currentCards by mutableStateOf<List<EmberCard>>(emptyList())
        var consumeCalls = 0
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(
            DrillDownReturnTarget(
                screen = EmberScreen.Home,
                listKey = "wl_shows",
                cardKey = "show/502",
                itemIndex = 1,
                preferNextOnRemoval = false
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        currentScreen = EmberScreen.Home,
                        filters = EmberFilters(type = "show"),
                        lastViewedHomeRailId = "wl_shows",
                        isCatalogLoading = isLoading,
                        homeWatchlistRails = listOf(
                            EmberHomeWatchlistRail(
                                watchlistId = "wl_shows",
                                name = "Shows",
                                source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                                items = currentCards
                            )
                        ),
                        pendingDrillDownReturn = pendingReturn
                    ),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    pendingReturnTarget = pendingReturn,
                    onConsumeReturnTarget = {
                        consumeCalls += 1
                        pendingReturn = null
                    },
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        // While loading with empty list, return target MUST NOT be consumed prematurely
        assertEquals(0, consumeCalls)
        assertNotNull(pendingReturn)

        // Once cards arrive, exact poster receives focus and return target is consumed
        composeRule.runOnIdle {
            currentCards = loadedCards
            isLoading = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/502").assertIsFocused()
        assertEquals(1, consumeCalls)
        assertNull(pendingReturn)
    }

    @Test
    fun tvShowDetailOpensDirectlyInShowLayoutWithInPaneLoaderAndNoLayoutSwapFlash() {
        val showCard = EmberCard(key = "show/777", type = "show", title = "Andor", year = 2022)
        val loadedSeasons = listOf(
            EmberSeason(
                number = 1,
                episodes = listOf(
                    EmberEpisode(episode = 1, title = "Kassa", airDate = "2022-09-21")
                )
            )
        )
        var isLoading by mutableStateOf(true)
        var seasons by mutableStateOf<List<EmberSeason>>(emptyList())
        var selectedSeason by mutableStateOf<Int?>(null)
        var closedCount = 0
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = showCard,
                        activeDetail = EmberTitleDetail(card = showCard, overview = "Rebellion rises."),
                        activeSeasons = seasons,
                        selectedSeasonNumber = selectedSeason,
                        isDetailLoading = isLoading
                    ),
                    onClose = { closedCount += 1 },
                    onRetry = {},
                    onSelectSeason = { selectedSeason = it },
                    onLaunchHeatVod = { _, _, _ -> },
                    onSearchHeatVod = {},
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleVseeList = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Immediately renders TvShowReferenceDetailLayout with in-pane episode loader (no legacy layout swap)
        composeRule.onNodeWithTag("show_overview_info_button").assertExists()
        composeRule.onNodeWithTag("show_episodes_loading_indicator").assertExists()
        composeRule.onNodeWithTag("episodes_lazy_list").assertDoesNotExist()

        // Once seasons arrive, episode list appears in-place inside the exact same layout
        composeRule.runOnIdle {
            seasons = loadedSeasons
            selectedSeason = 1
            isLoading = false
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_episodes_loading_indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("episodes_lazy_list").assertExists()
        composeRule.onNodeWithTag("season_tabs_row").assertExists()

        // Single Back press closes overlay cleanly
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, closedCount)
    }

    @Test
    fun filterEnginePrecomputedSortingAndPosterClickFocusDeduplicationWorkCleanly() {
        val cards = listOf(
            EmberCard(key = "movie/1", type = "movie", title = "The Matrix", year = 1999, imdb = 8.7, genres = listOf("Sci-Fi")),
            EmberCard(key = "movie/2", type = "movie", title = "Alpha Protocol", year = 2020, imdb = 6.2, genres = listOf("Action")),
            EmberCard(key = "movie/3", type = "movie", title = "Interstellar", year = 2014, imdb = 8.9, genres = listOf("Sci-Fi"))
        )
        val filtered = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(
                type = "movie",
                genres = listOf("Sci-Fi"),
                sort = "imdb",
                sortDirection = EmberSortDirection.DESC
            ),
            todayIso = "2026-01-01"
        )
        assertEquals(listOf("movie/3", "movie/1"), filtered.map { it.key })

        // EmberPosterCard should not redundantly re-invoke onFocused on click when already focused
        var focusCallbacks = 0
        var clickCallbacks = 0
        val card = cards.first()
        val requester = FocusRequester()
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberPosterCard(
                    card = card,
                    onClick = { clickCallbacks += 1 },
                    onFocused = { focusCallbacks += 1 },
                    modifier = Modifier.focusRequester(requester)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { requester.requestFocus() }
        composeRule.waitForIdle()
        val focusCountBeforeClick = focusCallbacks
        assertTrue("Expected focus callback when card gained focus", focusCountBeforeClick >= 1)

        composeRule.onNodeWithTag("poster_card_movie/1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, clickCallbacks)
        assertEquals(focusCountBeforeClick, focusCallbacks)
    }

    @Test
    fun consolidatedTitleOverlayBackHandlingClosesTopSubDialogOrExitsInOnePress() {
        val showCard = EmberCard(key = "show/888", type = "show", title = "Severance", year = 2022)
        val seasons = listOf(
            EmberSeason(
                number = 1,
                episodes = listOf(EmberEpisode(episode = 1, title = "Good News About Hell", airDate = "2022-02-18"))
            )
        )
        var backHandlingEnabled by mutableStateOf(true)
        var rootBackHandledCount = 0
        var closeTitleCount = 0
        var backDispatcher: OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            VSeeTrakrTheme(darkTheme = true) {
                androidx.activity.compose.BackHandler(enabled = !backHandlingEnabled) {
                    rootBackHandledCount += 1
                }
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = showCard,
                        activeDetail = EmberTitleDetail(card = showCard, overview = "Lumon Industries."),
                        activeSeasons = seasons,
                        selectedSeasonNumber = 1,
                        isDetailLoading = false
                    ),
                    onClose = { closeTitleCount += 1 },
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onSearchHeatVod = {},
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleVseeList = { _, _ -> },
                    backHandlingEnabled = backHandlingEnabled
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Open Season Batch dialog -> 1 Back closes dialog only (overlay stays open)
        composeRule.onNodeWithTag("mark_season_batch_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("season_batch_close_button").assertExists()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("season_batch_close_button").assertDoesNotExist()
        assertEquals(0, closeTitleCount)

        // 2. Open ShowOverviewOverlay (delegating Back to EmberTitleOverlay) -> 1 Back closes overview only
        composeRule.onNodeWithTag("show_overview_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertExists()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertDoesNotExist()
        assertEquals(0, closeTitleCount)

        // 3. When a higher-priority root overlay is open (backHandlingEnabled = false), Back routes to root, not closeTitle
        composeRule.runOnIdle { backHandlingEnabled = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, rootBackHandledCount)
        assertEquals(0, closeTitleCount)

        // 4. Back on main detail view (backHandlingEnabled = true) -> 1 Back immediately invokes closeTitle()
        composeRule.runOnIdle { backHandlingEnabled = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, closeTitleCount)
    }
}


