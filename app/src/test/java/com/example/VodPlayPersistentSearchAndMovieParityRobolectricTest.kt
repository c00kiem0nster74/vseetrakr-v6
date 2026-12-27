package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isNotFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.example.autopilot.HeatVodLauncher
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberEpisodeRow
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.MovieReferenceDetailLayout
import com.example.ember.ui.PosterQuickActionsDialog
import com.example.model.MediaType
import com.example.model.VodAppTarget
import com.example.ui.theme.TrakrPersistentSearchBar
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class VodPlayPersistentSearchAndMovieParityRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun vodAvailabilityResolvePlayTarget_enforcesHeatPriorityThenUltraThenUnavailable() {
        assertEquals(PlayTarget.HEAT_VOD, VodAvailability.resolvePlayTarget(hasHeatVod = true, hasVodUltra = true))
        assertEquals(HeatVodLauncher.HEAT_VOD, VodAvailability.resolvePlayTarget(true, true).packageName)

        assertEquals(PlayTarget.HEAT_VOD, VodAvailability.resolvePlayTarget(hasHeatVod = true, hasVodUltra = false))
        assertEquals(PlayTarget.VOD_ULTRA, VodAvailability.resolvePlayTarget(hasHeatVod = false, hasVodUltra = true))
        assertEquals(HeatVodLauncher.VOD_ULTRA, VodAvailability.resolvePlayTarget(false, true).packageName)

        assertEquals(PlayTarget.UNAVAILABLE, VodAvailability.resolvePlayTarget(hasHeatVod = false, hasVodUltra = false))
        assertNull(VodAvailability.resolvePlayTarget(false, false).packageName)

        assertEquals(
            PlayTarget.HEAT_VOD,
            VodAvailability.resolvePlayTarget(listOf(VodAppTarget.VOD_ULTRA, VodAppTarget.HEAT_VOD))
        )
        assertEquals(
            PlayTarget.VOD_ULTRA,
            VodAvailability.resolvePlayTarget(listOf(VodAppTarget.VOD_ULTRA))
        )
        assertEquals(
            PlayTarget.UNAVAILABLE,
            VodAvailability.resolvePlayTarget(emptyList())
        )
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun episodeRows_collapseHeatUltraIntoSinglePlayControl_andUnavailableIsNonFocusableAndSkippedByDpad() {
        var heatLaunches = 0
        var ultraLaunches = 0
        var watchedToggles = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                Column {
                    // Row 1: Both Heat & Ultra -> single Play icon launching Heat
                    EmberEpisodeRow(
                        seasonNumber = 1,
                        episode = EmberEpisode(episode = 1, title = "Pilot", airDate = "2024-01-01"),
                        episodeEntity = null,
                        isWatched = false,
                        canLaunchHeatVod = true,
                        canLaunchVodUltra = true,
                        onFocused = {},
                        onLaunchHeatVod = { heatLaunches++ },
                        onLaunchVodUltra = { ultraLaunches++ },
                        onToggleWatched = { watchedToggles++ }
                    )
                    // Row 2: Ultra-only -> single Play icon launching Ultra
                    EmberEpisodeRow(
                        seasonNumber = 1,
                        episode = EmberEpisode(episode = 2, title = "Second Episode", airDate = "2024-01-08"),
                        episodeEntity = null,
                        isWatched = false,
                        canLaunchHeatVod = false,
                        canLaunchVodUltra = true,
                        onFocused = {},
                        onLaunchHeatVod = { heatLaunches++ },
                        onLaunchVodUltra = { ultraLaunches++ },
                        onToggleWatched = { watchedToggles++ }
                    )
                    // Row 3: Neither -> strictly non-focusable UNAVAILABLE
                    EmberEpisodeRow(
                        seasonNumber = 1,
                        episode = EmberEpisode(episode = 3, title = "Upcoming Episode", airDate = "2027-01-15"),
                        episodeEntity = null,
                        isWatched = false,
                        canLaunchHeatVod = false,
                        canLaunchVodUltra = false,
                        onFocused = {},
                        onLaunchHeatVod = { heatLaunches++ },
                        onLaunchVodUltra = { ultraLaunches++ },
                        onToggleWatched = { watchedToggles++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Zero separate Heat or Ultra chips exist
        composeRule.onAllNodesWithText("Heat", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Ultra", substring = true).assertCountEquals(0)
        composeRule.onNodeWithTag("ep_heat_vod_1_1").assertDoesNotExist()
        composeRule.onNodeWithTag("ep_vod_ultra_1_1").assertDoesNotExist()

        // Row 1 click routes to Heat VOD
        composeRule.onNodeWithTag("ep_play_1_1").assertIsDisplayed().performClick()
        assertEquals(1, heatLaunches)
        assertEquals(0, ultraLaunches)

        // Row 2 click routes to VOD Ultra
        composeRule.onNodeWithTag("ep_play_1_2").assertIsDisplayed().performClick()
        assertEquals(1, heatLaunches)
        assertEquals(1, ultraLaunches)

        // Row 3 renders UNAVAILABLE and is strictly non-focusable
        composeRule.onNodeWithTag("ep_play_1_3")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assert(isNotFocusable())
            .assertTextContains("UNAVAILABLE")

        // D-pad Down from Row 2 Play skips Row 3 UNAVAILABLE directly to Row 3 Watched toggle
        composeRule.onNodeWithTag("ep_play_1_2").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ep_play_1_2").assertIsFocused()
        composeRule.onNodeWithTag("ep_play_1_2").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ep_play_1_3").assert(isNotFocusable())
        composeRule.onNodeWithTag("ep_watched_toggle_1_3").assertIsFocused()
    }

    @Test
    fun posterQuickActionsDialog_collapsesHeatAndUltraIntoSinglePlayAction() {
        var heatLaunches = 0
        var ultraLaunches = 0
        val card = EmberCard(key = "movie/693134", type = "movie", title = "Dune: Part Two", year = 2024)

        composeRule.setContent {
            VSeeTrakrTheme {
                PosterQuickActionsDialog(
                    card = card,
                    isWatched = false,
                    isInWatchlist = false,
                    hasHeatVod = false,
                    hasVodUltra = true,
                    onMarkWatched = {},
                    onToggleWatchlist = {},
                    onWatchHeatVod = { heatLaunches++ },
                    onWatchVodUltra = { ultraLaunches++ },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_action_watch_heat_vod").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_watch_vod_ultra").assertDoesNotExist()
        composeRule.onAllNodesWithText("Heat", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Ultra", substring = true).assertCountEquals(0)

        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(0, heatLaunches)
        assertEquals(1, ultraLaunches)
    }

    @Test
    fun homeHero_defaultsDynamicallyToFirstTitleOfSelectedWatchlist_andReactsToWatchlistSwitchesAndEmptyList() {
        val listACard1 = EmberCard(key = "show/100", type = "show", title = "Severance", year = 2022, imdb = 8.7)
        val listACard2 = EmberCard(key = "show/101", type = "show", title = "Silo", year = 2023, imdb = 8.1)
        val listBCard1 = EmberCard(key = "show/200", type = "show", title = "Andor", year = 2022, imdb = 8.4)

        val homeState = EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show", watchedFilter = WatchedFilterMode.SHOW_WATCHED),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_sci_fi",
                    name = "Sci-Fi Queue",
                    source = "local",
                    items = listOf(listACard1, listACard2)
                ),
                EmberHomeWatchlistRail(
                    watchlistId = "wl_space",
                    name = "Space Thrillers",
                    source = "local",
                    items = listOf(listBCard1)
                ),
                EmberHomeWatchlistRail(
                    watchlistId = "wl_empty",
                    name = "Empty List",
                    source = "local",
                    items = emptyList()
                )
            ),
            lastViewedHomeRailId = "wl_sci_fi",
            focusedHomeHero = null,
            focusedHomeCard = null
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = homeState,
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
        composeRule.waitForIdle()

        // Default Hero immediately shows the first title of the active watchlist (never hardcoded Breaking Bad)
        composeRule.onNodeWithTag("hero_title")
            .assertIsDisplayed()
            .assertTextContains("Severance")
        composeRule.onAllNodesWithText("Breaking Bad", substring = true).assertCountEquals(0)

        // Switch watchlist to "Space Thrillers" -> Hero immediately updates to its first title ("Andor")
        composeRule.onNodeWithTag("home_rail_selector_strip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_rail_pill_wl_space").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_title")
            .assertIsDisplayed()
            .assertTextContains("Andor")

        // Switch to empty watchlist -> clean empty state without stale hero or crash
        composeRule.onNodeWithTag("home_rail_selector_strip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_rail_pill_wl_empty").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Highlight any show or movie below").assertIsDisplayed()
    }

    @Test
    fun persistentSearchBar_neverCollapses_doesNotOpenEditingOnFocus_andEditsOnlyOnExplicitClick() {
        var query by mutableStateOf("")

        composeRule.setContent {
            VSeeTrakrTheme {
                TrakrPersistentSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    onVoiceMessage = {},
                    placeholder = "Search"
                )
            }
        }
        composeRule.waitForIdle()

        // Full inline bar + Clear + Mic are ALWAYS visible from initial render
        composeRule.onNodeWithTag("trakr_search_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed()

        // D-pad focus highlights without entering IME/text-editing mode
        composeRule.onNodeWithTag("ember_search_input").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input")
            .assertIsFocused()
            .assert(!hasSetTextAction())

        // Explicit click activates editing & accepts keyboard text input
        composeRule.onNodeWithTag("ember_search_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input")
            .assert(hasSetTextAction())
            .performTextInput("dune")
        composeRule.waitForIdle()
        assertEquals("dune", query)

        // Clear button resets query while keeping the full inline bar visible
        composeRule.onNodeWithTag("ember_search_clear_button").performClick()
        composeRule.waitForIdle()
        assertEquals("", query)
        composeRule.onNodeWithTag("trakr_search_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
    }

    @Test
    fun movieHome_omitsStreamingNowChip() {
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            runtime = 166,
            imdb = 8.5,
            rt = 92.0,
            mc = 79.0,
            genres = listOf("Sci-Fi", "Adventure"),
            services = listOf("Max"),
            rated = "PG-13"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = EmberUiState(
                        activeMediaType = MediaType.MOVIE,
                        filters = EmberFilters(type = "movie", watchedFilter = WatchedFilterMode.SHOW_WATCHED),
                        homeWatchlistRails = listOf(
                            EmberHomeWatchlistRail(
                                watchlistId = HomeRailConfigItem.BUILTIN_FULL_CATALOG,
                                name = "Full Catalog",
                                source = "catalog",
                                items = listOf(movieCard),
                                isBuiltinCurated = true
                            )
                        ),
                        lastViewedHomeRailId = HomeRailConfigItem.BUILTIN_FULL_CATALOG
                    ),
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_full_catalog_streaming_now_chip").assertDoesNotExist()
        composeRule.onAllNodesWithText("Streaming Now", substring = true, ignoreCase = true).assertCountEquals(0)
    }

    @Test
    fun movieDiscover_omitsStreamingNowChip() {
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            runtime = 166,
            imdb = 8.5,
            rt = 92.0,
            mc = 79.0,
            genres = listOf("Sci-Fi", "Adventure"),
            services = listOf("Max"),
            rated = "PG-13"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        activeMediaType = MediaType.MOVIE,
                        discoverMediaType = "movie",
                        discoverCategory = DiscoverCategory.FULL_CATALOG,
                        discoverFilters = EmberFilters(type = "movie", watchedFilter = WatchedFilterMode.SHOW_WATCHED),
                        discoverItems = listOf(CuratedDiscoverItem(card = movieCard))
                    ),
                    onSelectCategory = { _, _ -> },
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = {},
                    onShowMessage = {},
                    onOpenTraktFilters = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_full_catalog_streaming_now_chip").assertDoesNotExist()
        composeRule.onAllNodesWithText("Streaming Now", substring = true, ignoreCase = true).assertCountEquals(0)
    }

    @Test
    fun movieDetail_removesHeatUltraAndStreamingNow_andKeepsPersistentLine2MetadataMatchingShowDetailOrder() {
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            runtime = 166,
            imdb = 8.5,
            rt = 92.0,
            mc = 79.0,
            genres = listOf("Sci-Fi", "Adventure"),
            services = listOf("Max"),
            rated = "PG-13"
        )
        var isLoading by mutableStateOf(true)
        var headerBar by mutableStateOf<ImdbHeaderBarUiModel?>(null)

        composeRule.setContent {
            VSeeTrakrTheme {
                MovieReferenceDetailLayout(
                    card = movieCard,
                    detail = null,
                    state = EmberUiState(
                        isDetailLoading = isLoading,
                        activeImdbHeaderBar = headerBar
                    ),
                    scrollState = rememberScrollState(),
                    isCamRelease = false,
                    heatQuality = "4K",
                    ultraQuality = null,
                    canShowHeatButton = true,
                    canShowUltraButton = true,
                    containingWatchlistCount = 0,
                    resolvedTrailerKey = null,
                    isInContinueWatching = false,
                    backFocusRequester = FocusRequester(),
                    primaryActionFocusRequester = FocusRequester(),
                    onClose = {},
                    onRetry = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onOpenTrailer = {},
                    onOpenWatchlistModal = {},
                    onToggleMovieWatched = {},
                    onRemoveFromContinueWatching = {},
                    onOpenPersonProfile = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Zero Heat/Ultra or Streaming Now chips on Movie Detail
        composeRule.onAllNodesWithText("Heat", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Ultra", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Streaming Now", substring = true, ignoreCase = true).assertCountEquals(0)
        composeRule.onNodeWithTag("vod_play_action_button").assertIsDisplayed()

        // Line 2 metadata is present immediately while loading
        composeRule.onNodeWithTag("movie_detail_inline_metadata_row").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_detail_originating_service").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_year").assertIsDisplayed().assertTextContains("2024")
        composeRule.onNodeWithTag("header_meta_mpaa").assertIsDisplayed().assertTextContains("PG-13")
        composeRule.onNodeWithTag("header_meta_runtime").assertIsDisplayed()

        // Verify exact Show Detail ordering on Line 2: Originating Service -> Year -> MPAA -> Runtime
        val serviceBounds = composeRule.onNodeWithTag("movie_detail_originating_service").getUnclippedBoundsInRoot()
        val yearBounds = composeRule.onNodeWithTag("header_meta_year").getUnclippedBoundsInRoot()
        val mpaaBounds = composeRule.onNodeWithTag("header_meta_mpaa").getUnclippedBoundsInRoot()
        val runtimeBounds = composeRule.onNodeWithTag("header_meta_runtime").getUnclippedBoundsInRoot()
        val genresBounds = composeRule.onNodeWithTag("movie_detail_genres").getUnclippedBoundsInRoot()
        assertTrue(serviceBounds.left < yearBounds.left)
        assertTrue(yearBounds.left < mpaaBounds.left)
        assertTrue(mpaaBounds.left < runtimeBounds.left)
        // Genres sit below Line 2, not ahead of Originating Service
        assertTrue(genresBounds.top >= serviceBounds.bottom)

        // Transition from loading -> enriched header: Line 2 stays persistent with zero disappearance
        isLoading = false
        headerBar = ImdbHeaderBarUiModel(
            imdbId = "tt15239678",
            year = "2024",
            contentRating = "PG-13",
            runtime = "166 min",
            runtimeMinutes = 166,
            imdbRating = "8.5",
            originatingService = "Max"
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movie_detail_inline_metadata_row").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_year").assertIsDisplayed().assertTextContains("2024")
        composeRule.onNodeWithTag("header_meta_mpaa").assertIsDisplayed().assertTextContains("PG-13")
    }
}
