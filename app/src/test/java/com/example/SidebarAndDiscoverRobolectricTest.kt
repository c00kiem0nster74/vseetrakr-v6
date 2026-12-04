package com.example

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSidebar
import com.example.model.CalendarEntry
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class SidebarAndDiscoverRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `UserPreferencesDataStore showTraktHubFlow defaults to false and persists toggle`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = UserPreferencesDataStore(context)

        assertFalse(prefs.showTraktHubFlow.first())
        assertFalse(prefs.getShowTraktHub())

        prefs.setShowTraktHub(true)
        assertTrue(prefs.showTraktHubFlow.first())
        assertTrue(prefs.getShowTraktHub())

        prefs.setShowTraktHub(false)
        assertFalse(prefs.showTraktHubFlow.first())
    }

    @Test
    fun `EmberSidebar puts Discover as a top-level main section directly below Lists and expands Lists and Discover trees`() {
        var expanded by mutableStateOf(true)
        var showTraktHub by mutableStateOf(false)
        var selectedListsSection by mutableStateOf("watchlists")
        var selectedDiscover: Pair<String, DiscoverCategory>? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                    current = EmberScreen.Lists,
                    isExpanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    googleUser = null,
                    traktUsername = "tvfan",
                    vseeEmail = null,
                    onSelect = {},
                    onOpenSettings = {},
                    selectedListsSection = selectedListsSection,
                    showTraktHub = showTraktHub,
                    onSelectListsSection = { selectedListsSection = it },
                    onSelectDiscover = { type, cat -> selectedDiscover = type to cat }
                )
            }
        }

        // Top-level main sections: Home, Lists, Discover
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover").assertIsDisplayed()

        // Direct children under Lists (Discover is no longer nested inside Lists)
        composeRule.onNodeWithTag("nav_lists_watchlists").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists_home_rails").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists_discover").assertDoesNotExist()
        // Optional Trakt.tv Hub is hidden by default
        composeRule.onNodeWithTag("nav_lists_trakt_hub").assertDoesNotExist()

        // Selecting Calendar works directly under Lists
        composeRule.onNodeWithTag("nav_lists_calendar").performClick()
        composeRule.waitForIdle()
        assertEquals("calendar", selectedListsSection)

        // Expand top-level Discover -> Level 1: TV Shows & Movies
        composeRule.onNodeWithTag("nav_discover").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover_tv").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movies").performScrollTo().assertIsDisplayed()

        // Expand TV Shows -> 4 categories
        composeRule.onNodeWithTag("nav_discover_tv").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover_tv_recommended").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_tv_newly_available").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_tv_popular").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_tv_coming_soon").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("nav_discover_tv_popular").performClick()
        composeRule.waitForIdle()
        assertEquals("show" to DiscoverCategory.POPULAR, selectedDiscover)

        // Expand Movies -> 5 categories
        composeRule.onNodeWithTag("nav_discover_movies").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover_movie_recommended").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movie_newly_available").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movie_popular").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movie_coming_soon").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movie_in_theatres").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("nav_discover_movie_in_theatres").performClick()
        composeRule.waitForIdle()
        assertEquals("movie" to DiscoverCategory.IN_THEATRES_NOW, selectedDiscover)

        // Turning on Optional Trakt.tv Hub reveals Trakt.tv Hub while keeping Calendar visible
        showTraktHub = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_lists_trakt_hub").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists_calendar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `EmberSidebar auto-collapses when D-pad focus moves from expanded sidebar into main screen content`() {
        var expanded by mutableStateOf(true)
        val mainContentFocusRequester = FocusRequester()

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                Row(modifier = Modifier.fillMaxSize()) {
                    EmberSidebar(
                        screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                        current = EmberScreen.Home,
                        isExpanded = expanded,
                        onToggleExpanded = { expanded = !expanded },
                        onAutoCollapse = { expanded = false },
                        googleUser = null,
                        traktUsername = null,
                        vseeEmail = null,
                        onSelect = {},
                        onOpenSettings = {}
                    )
                    Button(
                        onClick = {},
                        modifier = Modifier
                            .focusRequester(mainContentFocusRequester)
                            .testTag("main_content_target")
                    ) {
                        Text("Main Content")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Focus an item inside the expanded sidebar -> sidebar stays expanded
        composeRule.onNodeWithTag("nav_home").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsFocused()
        assertTrue("Sidebar should remain expanded while focus stays inside sidebar", expanded)

        // Move focus to another sidebar item -> still stays expanded
        composeRule.onNodeWithTag("nav_lists").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_lists").assertIsFocused()
        assertTrue("Sidebar should stay expanded when moving between sidebar items", expanded)

        // Move focus out of the sidebar into main screen content -> auto-collapses to compact width
        composeRule.runOnIdle { mainContentFocusRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_content_target").assertIsFocused()
        assertFalse("Sidebar must auto-collapse when focus moves into main content", expanded)
    }

    @Test
    fun `EmberListsScreen renders Calendar schedule under Lists even when Trakt Hub toggle is off, and shows Trakt tab when enabled`() {
        var section by mutableStateOf("calendar")
        var showTraktHub by mutableStateOf(false)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(
                        isTraktConnected = true,
                        showTraktHub = showTraktHub,
                        traktCalendar = listOf(
                            CalendarEntry(
                                id = "cal_1",
                                mediaKey = "tv_95396",
                                title = "Severance",
                                mediaType = com.example.model.MediaType.SHOW,
                                tmdbId = 95396,
                                traktId = 158947,
                                seasonNumber = 2,
                                episodeNumber = 7,
                                episodeTitle = "Chikhai Bardo",
                                airDate = "2026-03-01"
                            )
                        )
                    ),
                    selectedSection = section,
                    onSelectSection = { section = it },
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onOpenSettings = {},
                    onRefreshTrakt = {},
                    onSelectTraktTab = {},
                    onOpenUpNext = {},
                    onMarkUpNextWatched = {},
                    onOpenCalendarEntry = {},
                    onOpenTraktCard = { _, _ -> },
                    onOpenVseeSignIn = {},
                    onSelectVseeList = {},
                    onCreateVseeList = {},
                    onRefreshVsee = {},
                    onOpenTitle = {},
                    onSelectSyncedList = {},
                    onCreateLocalList = {},
                    onToggleWatchlistOnHome = { _, _ -> },
                    onMoveHomeWatchlistRail = { _, _ -> },
                    onOpenImportOverlay = {},
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }

        composeRule.onNodeWithTag("lists_section_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_calendar_section").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_cal_1").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_section_trakt").assertDoesNotExist()

        showTraktHub = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lists_section_trakt").assertIsDisplayed()
    }

    @Test
    fun `EmberSettingsScreen toggles Optional Trakt Hub switch`() {
        var showHub by mutableStateOf(false)
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSettingsScreen(
                    state = EmberUiState(showTraktHub = showHub),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onSetShowTraktHub = { showHub = it }
                )
            }
        }

        composeRule.onNodeWithTag("settings_show_trakt_hub_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_show_trakt_hub_switch").performClick()
        composeRule.waitForIdle()
        assertTrue(showHub)
    }

    @Test
    fun `EmberDiscoverScreen renders hero banner, Search, Hide CAM filter, Premiere-Finale badges, and quick Watchlist action`() {
        val premiereItem = CuratedDiscoverItem(
            card = EmberCard(key = "show/101", type = "show", title = "Starfall", year = 2026, imdb = 8.4),
            overview = "A brand-new sci-fi drama.",
            isSeriesPremiere = true,
            isSeasonPremiere = true
        )
        val finaleItem = CuratedDiscoverItem(
            card = EmberCard(key = "show/202", type = "show", title = "Last Horizon", year = 2023, imdb = 8.9),
            overview = "Final season climax.",
            isSeasonFinale = true,
            isSeriesFinale = true
        )
        val camItem = CuratedDiscoverItem(
            card = EmberCard(key = "show/303", type = "show", title = "Bootleg Show (CAM)", year = 2026, isCam = true),
            overview = "CAM recording.",
            isCam = true
        )

        var uiState by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                discoverMediaType = "show",
                discoverCategory = DiscoverCategory.NEWLY_AVAILABLE,
                discoverFilters = EmberFilters(type = "show", hideCam = false),
                discoverItems = listOf(premiereItem, finaleItem, camItem),
                focusedDiscoverItem = premiereItem,
                unwatchedEpisodeCounts = mapOf("tv_101" to 3)
            )
        )
        val toggledCards = mutableListOf<String>()

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = uiState,
                    onSelectCategory = { _, _ -> },
                    onQueryChange = { q -> uiState = uiState.copy(discoverQuery = q) },
                    onUpdateFilters = { t -> uiState = uiState.copy(discoverFilters = t(uiState.discoverFilters)) },
                    onResetFilters = { uiState = uiState.copy(discoverQuery = "", discoverFilters = EmberFilters(type = "show")) },
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = { item -> uiState = uiState.copy(focusedDiscoverItem = item) },
                    onQuickToggleWatchlist = { card ->
                        toggledCards += card.key
                        val mk = card.toProgressMediaKey()
                        val next = if (mk in uiState.watchlistMediaKeys) uiState.watchlistMediaKeys - mk else uiState.watchlistMediaKeys + mk
                        uiState = uiState.copy(watchlistMediaKeys = next)
                    },
                    onPlayTrailer = {},
                    onShowMessage = {}
                )
            }
        }

        // Core Discover UI elements
        composeRule.onNodeWithTag("ember_discover_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_quick_watchlist_button").assertIsDisplayed()

        // Premiere & Finale badges + Available-only unwatched episode badge
        composeRule.onNodeWithTag("milestone_badge_show/101", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("discover_focused_milestone_pill", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("SERIES PREMIERE", useUnmergedTree = true).assertCountEquals(2)
        composeRule.onNodeWithTag("milestone_badge_show/202", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("SERIES FINALE", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/101", useUnmergedTree = true).assertIsDisplayed()

        // Quick Add to Watchlist action toggles watchlist state
        composeRule.onNodeWithTag("discover_card_watchlist_show/101").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("show/101"), toggledCards)
        assertTrue("tv_101" in uiState.watchlistMediaKeys)

        // Expanding Advanced Filters reveals Hide CAM toggle and filters out CAM item
        composeRule.onNodeWithTag("poster_card_show/303").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_slider_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_hide_cam").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/303").assertDoesNotExist()
    }

    @Test
    fun `EmberDiscoverScreen Coming Soon and In Theatres Now show IMDb rating, expected release date, and Play Trailer button`() {
        val upcomingMovie = CuratedDiscoverItem(
            card = EmberCard(key = "movie/5500", type = "movie", title = "Dune Messiah", year = 2026, imdb = 8.6, imdbId = "tt9991111"),
            overview = "Epic conclusion.",
            releaseDate = "2026-12-18",
            expectedReleaseLabel = "Dec 18, 2026",
            imdbId = "tt9991111",
            imdbRating = "8.6",
            youtubeTrailerKey = "ytTrailerKey99"
        )
        var playedTrailerItem: CuratedDiscoverItem? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        currentScreen = EmberScreen.Discover,
                        discoverMediaType = "movie",
                        discoverCategory = DiscoverCategory.COMING_SOON,
                        discoverFilters = EmberFilters(type = "movie"),
                        discoverItems = listOf(upcomingMovie),
                        focusedDiscoverItem = upcomingMovie
                    ),
                    onSelectCategory = { _, _ -> },
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = { playedTrailerItem = it },
                    onShowMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("discover_imdb_info_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_release_date_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_play_trailer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_card_trailer_movie/5500").assertIsDisplayed()

        composeRule.onNodeWithTag("discover_play_trailer_button").performClick()
        composeRule.waitForIdle()
        assertEquals("ytTrailerKey99", playedTrailerItem?.youtubeTrailerKey)
    }
}
