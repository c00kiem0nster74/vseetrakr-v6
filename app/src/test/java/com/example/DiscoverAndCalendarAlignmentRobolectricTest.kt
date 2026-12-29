package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ember.ui.DISCOVER_CUSTOM_WATCHLIST_PREFIX
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.NaboClockDateOverlay
import com.example.model.MediaType
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.theme.VSeeTrakrTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class DiscoverAndCalendarAlignmentRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleShowItem(
        id: Int,
        title: String,
        year: Int = 2022,
        seasons: Int = 3,
        catalogStatus: String = "Returning Series",
        lastAirDate: String? = null,
        hasHeatVod: Boolean = true,
        hasVodUltra: Boolean = false
    ): CuratedDiscoverItem = CuratedDiscoverItem(
        card = EmberCard(
            key = "show/$id",
            type = "show",
            title = title,
            year = year,
            runtime = 50,
            imdb = 8.7,
            genres = listOf("Sci-Fi"),
            seasons = seasons,
            catalogStatus = catalogStatus,
            lastAirDate = lastAirDate,
            availableOnVseeBox = hasHeatVod
        ),
        overview = "$title overview synopsis.",
        mpaaRating = "TV-MA",
        runtimeMinutes = 50,
        hasHeatVod = hasHeatVod,
        hasVodUltra = hasVodUltra
    )

    private fun sampleMovieItem(
        id: Int,
        title: String,
        year: Int = 2024,
        runtime: Int = 132
    ): CuratedDiscoverItem = CuratedDiscoverItem(
        card = EmberCard(
            key = "movie/$id",
            type = "movie",
            title = title,
            year = year,
            runtime = runtime,
            imdb = 8.2,
            genres = listOf("Action"),
            releaseDate = "$year-05-10",
            availableOnVseeBox = true
        ),
        overview = "$title theatrical overview.",
        releaseDate = "$year-05-10",
        mpaaRating = "PG-13",
        runtimeMinutes = runtime,
        hasHeatVod = true,
        hasVodUltra = false
    )

    @Test
    fun `Discover top bar matches Home chrome and Discover Feed dropdown exposes curated feeds plus custom watchlists`() {
        val curatedShow = sampleShowItem(
            id = 95396,
            title = "Severance",
            year = 2022,
            seasons = 2,
            catalogStatus = "Returning Series"
        )
        val endedShow = sampleShowItem(
            id = 66732,
            title = "Dark",
            year = 2017,
            seasons = 3,
            catalogStatus = "Ended",
            lastAirDate = "2020-06-27"
        )
        val customWatchlistShow = EmberCard(
            key = "show/100088",
            type = "show",
            title = "The Last of Us",
            year = 2023,
            runtime = 55,
            imdb = 8.8,
            seasons = 2,
            catalogStatus = "Returning Series",
            availableOnVseeBox = true
        )
        val customWatchlistMovie = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            runtime = 166,
            imdb = 8.6,
            releaseDate = "2024-03-01",
            availableOnVseeBox = true
        )

        var selectedCategoryPair: Pair<String, DiscoverCategory>? = null
        var uiState by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                activeMediaType = MediaType.SHOW,
                discoverMediaType = "show",
                discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                discoverItems = listOf(curatedShow, endedShow),
                homeWatchlistRails = listOf(
                    EmberHomeWatchlistRail(
                        watchlistId = "wl_scifi_faves",
                        name = "[Trakt] Sci-Fi Favorites",
                        source = "local",
                        items = listOf(customWatchlistShow, customWatchlistMovie),
                        isBuiltinCurated = false
                    ),
                    EmberHomeWatchlistRail(
                        watchlistId = "builtin_seasonal_picks",
                        name = "Seasonal Picks",
                        source = "builtin",
                        items = emptyList(),
                        isBuiltinCurated = true
                    )
                ),
                previewCastCache = mapOf(
                    "show/66732" to PreviewMetadataSnapshot(
                        showStatus = "Ended",
                        firstAirYear = 2017,
                        lastAirYear = 2020,
                        airedSeasonsCount = 3
                    )
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    EmberDiscoverScreen(
                        state = uiState,
                        onSelectCategory = { media, cat ->
                            selectedCategoryPair = media to cat
                            uiState = uiState.copy(
                                activeMediaType = if (media == "movie") MediaType.MOVIE else MediaType.SHOW,
                                discoverMediaType = media,
                                discoverCategory = cat,
                                discoverFilters = uiState.discoverFilters.copy(type = media)
                            )
                        },
                        onQueryChange = { q -> uiState = uiState.copy(discoverQuery = q) },
                        onUpdateFilters = { upd -> uiState = uiState.copy(discoverFilters = upd(uiState.discoverFilters)) },
                        onResetFilters = { uiState = uiState.copy(discoverFilters = EmberFilters()) },
                        onRefresh = {},
                        onOpenTitle = {},
                        onItemFocused = { item -> uiState = uiState.copy(focusedDiscoverItem = item) },
                        onQuickToggleWatchlist = {},
                        onPlayTrailer = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                    NaboClockDateOverlay(modifier = Modifier)
                }
            }
        }
        composeRule.waitForIdle()

        // Top bar parity: strictly [Shows | Movies] (no All), no Manage Lists, persistent Search + Mic + Refresh, right-aligned Date • Time
        composeRule.onNodeWithTag("discover_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_all").assertDoesNotExist()
        composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()
        composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nabo_clock_date_overlay").assertIsDisplayed()

        // Hero defaults to first title (no Breaking Bad fallback) with TV year span (2022 - ?) and seasons pill
        composeRule.onNodeWithTag("hero_title").assertTextContains("Severance")
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertTextContains("2 SEASONS")
        assertEquals(0, composeRule.onAllNodesWithText("Breaking Bad", substring = true).fetchSemanticsNodes().size)

        // Discover Feed dropdown is the sole selector and lists all 7 curated feeds + custom watchlist
        composeRule.onNodeWithTag("discover_category_dropdown_trigger")
            .assertIsDisplayed()
            .assertTextContains("Recommended")
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_category_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_FULL_CATALOG").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_RECOMMENDED_FOR_YOU").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_NEWLY_AVAILABLE").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_POPULAR").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_COMING_SOON").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_SEASONAL_PICKS").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_HALLMARK").assertExists()

        // Select custom watchlist inside Discover Feed dropdown
        composeRule.onNodeWithTag("discover_category_dropdown_option_${DISCOVER_CUSTOM_WATCHLIST_PREFIX}wl_scifi_faves")
            .performClick()
        composeRule.waitForIdle()

        // Dropdown reflects custom watchlist name and grid is strictly scoped to Shows (only The Last of Us, NOT Dune movie)
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertTextContains("Sci-Fi Favorites")
        composeRule.onNodeWithTag("hero_title").assertTextContains("The Last of Us")
        composeRule.onNodeWithTag("poster_card_show/100088").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/693134").assertDoesNotExist()

        // Toggle to Movies: custom watchlist re-scopes strictly to Movies (only Dune: Part Two, zero seasons/episode artifacts)
        composeRule.onNodeWithTag("filter_pill_movies").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("poster_card_movie/693134").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_show/100088").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Dune: Part Two")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_unwatched_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_next_episode").assertDoesNotExist()

        // Switch back from custom watchlist to Full Catalog via Discover Feed dropdown
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_category_dropdown_option_FULL_CATALOG").performClick()
        composeRule.waitForIdle()
        assertEquals("movie" to DiscoverCategory.FULL_CATALOG, selectedCategoryPair)
    }

    @Test
    fun `Discover TV ended show formats startYear-endYear and Play actions route through single VodPlayActionButton`() {
        val endedShow = sampleShowItem(
            id = 66732,
            title = "Dark",
            year = 2017,
            seasons = 3,
            catalogStatus = "Ended",
            lastAirDate = "2020-06-27",
            hasHeatVod = false,
            hasVodUltra = true
        )
        var heatClicks = 0
        var ultraClicks = 0
        var playDialogMode by mutableStateOf(0) // 0=Heat, 1=Ultra, 2=Unavailable

        composeRule.setContent {
            VSeeTrakrTheme {
                if (playDialogMode == -1) {
                    EmberDiscoverScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Discover,
                            activeMediaType = MediaType.SHOW,
                            discoverMediaType = "show",
                            discoverCategory = DiscoverCategory.POPULAR,
                            discoverItems = listOf(endedShow)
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
                        onShowMessage = {}
                    )
                } else {
                    GlobalWatchlistQuickActionDialog(
                        card = endedShow.card,
                        isWatched = false,
                        isInWatchlist = false,
                        showPlayAction = true,
                        hasHeatVod = playDialogMode == 0,
                        hasVodUltra = playDialogMode == 1,
                        onToggleDefaultWatchlist = {},
                        onMarkWatched = {},
                        onWatchHeatVod = { heatClicks++ },
                        onWatchVodUltra = { ultraClicks++ },
                        onOpenDetails = {},
                        onDismiss = {}
                    )
                }
            }
        }

        // Verify PlayTarget routing through VodPlayActionButton: Heat -> Ultra -> UNAVAILABLE (no dual Heat/Ultra chips)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_watch_heat").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_watch_ultra").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, heatClicks)
        assertEquals(0, ultraClicks)

        playDialogMode = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, heatClicks)
        assertEquals(1, ultraClicks)

        playDialogMode = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().assertTextContains("UNAVAILABLE")

        // Verify ended show hero year span (2017 - 2020) and seasons badge (3 SEASONS) on Discover
        playDialogMode = -1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2017 - 2020")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertTextContains("3 SEASONS")
        assertEquals(PlayTarget.VOD_ULTRA, VodAvailability.resolvePlayTarget(hasHeatVod = false, hasVodUltra = true))
    }

    @Test
    fun `Discover 2D D-pad traversal moves cleanly across sidebar, top bar, dropdown, grid, and Back focus return`() {
        val items = (1..12).map { idx ->
            sampleShowItem(id = 2000 + idx, title = "Show $idx", year = 2020 + (idx % 4), seasons = 1)
        }
        var activeScreen by mutableStateOf(EmberScreen.Discover)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var consumedReturn = false

        composeRule.setContent {
            VSeeTrakrTheme {
                val inputModeManager = LocalInputModeManager.current
                LaunchedEffect(Unit) {
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                }
                val gridState = rememberLazyGridState()
                val mainPaneEntry = rememberAttachedFocusRequester()
                CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntry) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = listOf(EmberScreen.Home, EmberScreen.Discover, EmberScreen.Calendar),
                            current = activeScreen,
                            isExpanded = false,
                            onToggleExpanded = {},
                            googleUser = null,
                            traktUsername = null,
                            vseeEmail = null,
                            onSelect = { activeScreen = it },
                            onOpenSettings = {},
                            mainPaneEntryRequester = mainPaneEntry
                        )
                        EmberDiscoverScreen(
                            state = EmberUiState(
                                currentScreen = EmberScreen.Discover,
                                activeMediaType = MediaType.SHOW,
                                discoverMediaType = "show",
                                discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                                discoverItems = items,
                                pendingDrillDownReturn = pendingReturn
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
                            onOpenTraktFilters = {},
                            pendingReturnTarget = pendingReturn,
                            onConsumeReturnTarget = {
                                consumedReturn = true
                                pendingReturn = null
                            },
                            gridState = gridState,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Focus sidebar Home -> Down to Discover -> Right enters top bar cleanly
        composeRule.onNodeWithTag("nav_home").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsFocused()

        composeRule.onNodeWithTag("nav_home").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover").assertIsFocused()

        composeRule.onNodeWithTag("nav_discover").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()

        // 2. Top bar Right -> Movies -> Discover Feed dropdown -> Down into poster grid
        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsFocused()

        composeRule.onNodeWithTag("filter_pill_movies").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertIsFocused()

        composeRule.onNodeWithTag("discover_category_dropdown_trigger").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2001").assertIsFocused()

        // 3. Grid Right moves across posters, and Back focus restoration restores exact poster card
        composeRule.onNodeWithTag("poster_card_show/2001").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2002").assertIsFocused()

        pendingReturn = DrillDownReturnTarget(
            screen = EmberScreen.Discover,
            cardKey = "show/2004",
            itemIndex = 3,
            token = 99L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2004").assertIsFocused()
        assertTrue(consumedReturn)
        assertFalse(pendingReturn != null)
    }
}
