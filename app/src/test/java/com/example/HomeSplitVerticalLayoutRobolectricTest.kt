package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.example.data.repository.CuratedDiscoverItem
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.ui.EmberHomeScreen
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class HomeSplitVerticalLayoutRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleShowCards(): List<EmberCard> = listOf(
        EmberCard(
            key = "show/1001",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7,
            genres = listOf("Drama", "Sci-Fi", "Thriller"),
            services = listOf("Apple TV+"),
            seasons = 2,
            rated = "TV-MA"
        ),
        EmberCard(
            key = "show/1002",
            type = "show",
            title = "Dark",
            year = 2017,
            imdb = 8.8,
            genres = listOf("Sci-Fi", "Mystery"),
            services = listOf("Netflix"),
            seasons = 3,
            rated = "TV-MA"
        ),
        EmberCard(
            key = "show/1003",
            type = "show",
            title = "Andor",
            year = 2022,
            imdb = 8.4,
            genres = listOf("Sci-Fi", "Action"),
            services = listOf("Disney+"),
            seasons = 2,
            rated = "TV-14"
        ),
        EmberCard(
            key = "show/1004",
            type = "show",
            title = "Silo",
            year = 2023,
            imdb = 8.1,
            genres = listOf("Sci-Fi", "Drama"),
            services = listOf("Apple TV+"),
            seasons = 2,
            rated = "TV-MA"
        )
    )

    @Test
    fun `Split vertical Home renders 60-40 columns, show hero metadata, stacked controls, 2-col poster cards without top-left count, bookmark, and Key Episode badge`() {
        val cards = sampleShowCards()
        val calendarEntries = listOf(
            CalendarEntry(
                id = "cal_1001",
                mediaKey = "tv_1001",
                tmdbId = 1001,
                mediaType = MediaType.SHOW,
                title = "Severance",
                episodeTitle = "Hello, Ms. Cobel",
                seasonNumber = 2,
                episodeNumber = 1,
                airDate = "2026-01-17",
                episodeType = "season_premiere",
                isPremiere = true
            )
        )
        val discoverItems = listOf(
            CuratedDiscoverItem(
                card = cards[1],
                isSeriesFinale = true,
                isSeasonFinale = true
            )
        )
        val state = EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show"),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_favorites",
                    name = "My Watchlist",
                    source = "local",
                    items = cards
                )
            ),
            lastViewedHomeRailId = "wl_favorites",
            watchlistMediaKeys = setOf("tv_1001", "tv_1003"),
            unwatchedEpisodeCounts = mapOf("tv_1001" to 5, "tv_1002" to 12, "tv_1003" to 3),
            traktCalendar = calendarEntries,
            discoverItems = discoverItems,
            focusedHomeCard = cards[0],
            focusedHomeHero = FocusedMediaHeroUiModel(
                cardKey = "show/1001",
                title = "Severance",
                isShow = true,
                yearDisplay = "2022",
                contentRating = "TV-MA",
                imdbRating = "8.7",
                description = "Mark leads a team of office workers whose memories have been surgically divided between work and personal lives.",
                runtimeDisplay = "49m",
                originalAirDate = "Feb 18, 2022",
                lastWatchedDate = "May 10, 2026",
                watchedEpisodes = 11,
                totalAiredEpisodes = 19,
                progressPercent = 58,
                progressFraction = 0.58f,
                focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
                originatingService = "Apple TV+",
                showStatus = "Returning Series",
                genres = listOf("Drama", "Sci-Fi", "Thriller"),
                airedSeasonsCount = 2,
                nextEpisodeCode = "S2 E3",
                unwatchedAvailableCount = 8,
                runtimeMinutes = 49
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = state,
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenTraktFilters = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Verify 2-column split geometry (~60% left / ~40% right) + clock top clearance on right column
        val leftBounds = composeRule.onNodeWithTag("home_left_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("home_right_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val leftWidth = leftBounds.right.value - leftBounds.left.value
        val rightWidth = rightBounds.right.value - rightBounds.left.value
        assertTrue("Left column should sit strictly left of right column", leftBounds.right.value <= rightBounds.left.value)
        val leftRatio = leftWidth / (leftWidth + rightWidth)
        assertTrue("Left column ratio should be ~58-62%, got $leftRatio", leftRatio in 0.55f..0.64f)

        // 2. Verify Left Column Hero Metadata + Progress Card + Stacked Controls + Full-Width Search
        composeRule.onNodeWithTag("hero_title").assertIsDisplayed().assertTextContains("Severance")
        composeRule.onNodeWithTag("hero_genres").assertIsDisplayed().assertTextContains("Drama • Sci-Fi • Thriller")
        composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertIsDisplayed().assertTextContains("2 SEASONS")
        composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().assertTextContains("TV-MA")
        composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed().assertTextContains("8.7")
        composeRule.onNodeWithTag("hero_show_status_badge").assertIsDisplayed().assertTextContains("RETURNING")
        composeRule.onNodeWithTag("hero_description").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_progress_label").assertTextContains("58%", substring = true)
        composeRule.onNodeWithTag("watch_progress_next_ep").assertTextContains("Next Ep: S2 E3")
        composeRule.onNodeWithTag("watch_progress_original_air").assertTextContains("Original Air: Feb 18, 2022")
        composeRule.onNodeWithTag("watch_progress_last_watched").assertTextContains("Last Watched: May 10, 2026")
        composeRule.onNodeWithTag("watch_progress_unwatched_pill").assertTextContains("8 unwatched")

        // Stacked controls row + full-width search bar strictly below hero
        composeRule.onNodeWithTag("home_rail_selector_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("home_watchlist_dropdown_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("home_sort_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onAllNodesWithTag("filter_pill_all").assertCountEquals(0)
        val searchBounds = composeRule.onNodeWithTag("home_search_icon_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Inline search bar should span full width of left column (${searchBounds.right.value - searchBounds.left.value} vs $leftWidth)",
            (searchBounds.right.value - searchBounds.left.value) >= leftWidth * 0.90f
        )

        // 3. Verify Right Column 2-column vertical poster list geometry (2 cells across per row)
        val card0Bounds = composeRule.onNodeWithTag("poster_card_show/1001").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card1Bounds = composeRule.onNodeWithTag("poster_card_show/1002").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card2Bounds = composeRule.onNodeWithTag("poster_card_show/1003").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Top cards should sit below top-right clock clearance", card0Bounds.top.value >= 38f)
        assertTrue("Card 0 and Card 1 should share Row 0", kotlin.math.abs(card0Bounds.top.value - card1Bounds.top.value) < 4f)
        assertTrue("Card 0 should sit left of Card 1", card0Bounds.right.value <= card1Bounds.left.value)
        assertTrue("Card 2 should sit in Row 1 below Card 0", card2Bounds.top.value >= card0Bounds.bottom.value)

        // Inside cell: portrait thumbnail on left, title & year on right
        val thumbBounds = composeRule.onNodeWithTag("poster_card_portrait_show/1001", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithTag("home_card_title_show/1001", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Portrait thumbnail should sit left of text stack", thumbBounds.right.value <= titleBounds.left.value)

        // NO top-left count badges on any Home card (even though unwatchedEpisodeCounts has entries!)
        composeRule.onAllNodesWithTag("unwatched_badge_show/1001", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("unwatched_badge_show/1002", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("unwatched_badge_show/1003", useUnmergedTree = true).assertCountEquals(0)

        // Top-right bookmark badge ONLY on watchlisted items
        composeRule.onNodeWithTag("watchlist_badge_show/1001", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("watchlist_badge_show/1002", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("watchlist_badge_show/1003", useUnmergedTree = true).assertIsDisplayed()

        // Key Episode badges visible on qualifying premiere/finale shows, absent on non-milestone shows
        composeRule.onNodeWithTag("home_key_episode_badge_show/1001", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(androidx.compose.ui.test.hasContentDescription("Key Episode: SEASON PREMIERE"))
        composeRule.onNodeWithTag("home_key_episode_badge_show/1002", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(androidx.compose.ui.test.hasContentDescription("Key Episode: SERIES FINALE"))
        composeRule.onAllNodesWithTag("home_key_episode_badge_show/1003", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `Movies mode displays movie-only progress card with single year and zero episode or season strings`() {
        val movieCard = EmberCard(
            key = "movie/550",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            runtime = 166,
            imdb = 8.6,
            genres = listOf("Sci-Fi", "Adventure"),
            services = listOf("Max"),
            rated = "PG-13"
        )
        val state = EmberUiState(
            activeMediaType = MediaType.MOVIE,
            filters = EmberFilters(type = "movie"),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_movies",
                    name = "Movie Night",
                    source = "local",
                    items = listOf(movieCard)
                )
            ),
            lastViewedHomeRailId = "wl_movies",
            watchlistMediaKeys = setOf("movie_550"),
            movieProgressMap = mapOf("movie_550" to 0.45f),
            focusedHomeCard = movieCard,
            focusedHomeHero = FocusedMediaHeroUiModel(
                cardKey = "movie/550",
                title = "Dune: Part Two",
                isShow = false,
                yearDisplay = "2024",
                contentRating = "PG-13",
                imdbRating = "8.6",
                description = "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators.",
                runtimeDisplay = "2h 46m",
                originalAirDate = "Mar 1, 2024",
                lastWatchedDate = "May 12, 2026",
                progressPercent = 45,
                progressFraction = 0.45f,
                focusMode = FocusedMediaFocusMode.MOVIE,
                originatingService = "Max",
                genres = listOf("Sci-Fi", "Adventure"),
                movieStatus = "RELEASED",
                runtimeMinutes = 166
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = state,
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hero_title").assertIsDisplayed().assertTextContains("Dune: Part Two")
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2024")
        composeRule.onNodeWithTag("hero_movie_runtime").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_movie_status_badge").assertIsDisplayed().assertTextContains("RELEASED")
        composeRule.onAllNodesWithTag("hero_aired_seasons_badge").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_show_cluster").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_next_ep").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_unwatched_pill").assertCountEquals(0)
        composeRule.onAllNodesWithText("Next Ep", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Season", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Episode", substring = true).assertCountEquals(0)
    }

    @Test
    fun `2D D-pad navigation, dynamic hero focus sync, search OK-Back retention, and Back restoration work seamlessly`() {
        val cards = sampleShowCards()
        var query by mutableStateOf("")
        var focusedCard by mutableStateOf<EmberCard?>(null)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var consumedCount = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                val inputModeManager = LocalInputModeManager.current
                LaunchedEffect(Unit) {
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                }
                EmberHomeScreen(
                    state = EmberUiState(
                        activeMediaType = MediaType.SHOW,
                        filters = EmberFilters(type = "show"),
                        query = query,
                        homeWatchlistRails = listOf(
                            EmberHomeWatchlistRail(
                                watchlistId = "wl_main",
                                name = "My Shows",
                                source = "local",
                                items = cards
                            )
                        ),
                        lastViewedHomeRailId = "wl_main",
                        focusedHomeCard = focusedCard
                    ),
                    onQueryChange = { query = it },
                    onSubmitSearch = { query = it },
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onCardFocused = { focusedCard = it },
                    pendingReturnTarget = pendingReturn,
                    onConsumeReturnTarget = {
                        consumedCount++
                        pendingReturn = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()

        // Default hero uses first item in active watchlist (never hardcoded Breaking Bad)
        composeRule.onNodeWithTag("hero_title").assertTextContains("Severance")
        composeRule.onAllNodesWithText("Breaking Bad", substring = true).assertCountEquals(0)

        // 1. Search bar OK -> edit -> Back keeps focus pinned to ember_search_input (never jumps to Shows)
        composeRule.onNodeWithTag("ember_search_input").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsFocused()
        composeRule.onNodeWithTag("ember_search_input").performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assert(hasSetTextAction()).assertIsFocused()
        composeRule.onNodeWithTag("ember_search_input").performTextInput("dar")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").performImeAction()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsNotFocused()

        // Clear query so rail returns to My Shows
        query = ""
        composeRule.waitForIdle()

        // 2. D-pad Right from Mic button enters Right Column 2-column poster list directly on active hero card ("Dark" / show/1002)
        composeRule.onNodeWithTag("ember_voice_search_button").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsFocused()
        composeRule.onNodeWithTag("ember_voice_search_button").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1002").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Dark")

        // 3. 2D traversal inside Right Column 2-column grid (Left -> Col 0, Right -> Col 1, Down -> Row 1, Left -> Col 0)
        composeRule.onNodeWithTag("poster_card_show/1002").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1001").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Severance")

        composeRule.onNodeWithTag("poster_card_show/1001").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1002").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Dark")

        composeRule.onNodeWithTag("poster_card_show/1002").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1004").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Silo")

        composeRule.onNodeWithTag("poster_card_show/1004").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1003").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Andor")

        // D-pad Left from Col 0 returns cleanly to Left Column controls (Search bar)
        composeRule.onNodeWithTag("poster_card_show/1003").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsFocused()

        // 4. Back focus restoration from EmberTitleOverlay restores exact selected item
        pendingReturn = DrillDownReturnTarget(
            screen = EmberScreen.Home,
            cardKey = "show/1002",
            listKey = "wl_main",
            itemIndex = 1,
            token = 42L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1002").assertIsFocused()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Dark")
        assertEquals(1, consumedCount)

        // 5. Back focus restoration falls back cleanly to previous item when opened card is removed
        pendingReturn = DrillDownReturnTarget(
            screen = EmberScreen.Home,
            cardKey = "show/removed_item",
            listKey = "wl_main",
            itemIndex = 2,
            token = 43L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1002").assertIsFocused()
        assertEquals(2, consumedCount)
    }
}
