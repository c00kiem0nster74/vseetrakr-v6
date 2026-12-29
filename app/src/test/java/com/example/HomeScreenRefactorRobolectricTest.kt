package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.HomeHeroMetadataFormatter
import com.example.ember.ui.NaboClockDateOverlay
import com.example.ember.ui.PosterQuickActionsDialog
import com.example.ember.ui.resolvePosterLine2Subtitle
import com.example.model.MediaType
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class HomeScreenRefactorRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun heroMetadataFormatterProducesExactYearSpansAndSingleMovieYears() {
        // Ended & Canceled TV shows -> "startYear - endYear"
        assertEquals(
            "2014 - 2021",
            HomeHeroMetadataFormatter.formatShowYearSpan("2014–2021", "Ended")
        )
        assertEquals(
            "2020 - 2023",
            HomeHeroMetadataFormatter.formatShowYearSpan("2020 - 2023", "Canceled")
        )
        assertEquals(
            "2022 - 2022",
            HomeHeroMetadataFormatter.formatShowYearSpan("2022", "Ended")
        )

        // Returning / Airing / Unknown status -> "startYear - ?"
        assertEquals(
            "2024 - ?",
            HomeHeroMetadataFormatter.formatShowYearSpan("2024–Present", "Returning Series")
        )
        assertEquals(
            "2022 - ?",
            HomeHeroMetadataFormatter.formatShowYearSpan("2022–2025", "Returning Series")
        )
        assertEquals(
            "2024 - ?",
            HomeHeroMetadataFormatter.formatShowYearSpan("2024", "")
        )

        // Movies -> strictly single 4-digit release year
        assertEquals("2024", HomeHeroMetadataFormatter.formatMovieYear("2024"))
        assertEquals("2024", HomeHeroMetadataFormatter.formatMovieYear("2024-03-01"))
        assertEquals("2010", HomeHeroMetadataFormatter.formatMovieYear("", fallbackYear = 2010))
    }

    @Test
    fun tvHeroPlacesSeasonsImmediatelyAfterYearSpanAndMoviesRemovesEpisodeMetadata() {
        val endedShow = EmberCard(
            key = "show/1402",
            type = "show",
            title = "Silicon Valley",
            year = 2014,
            imdb = 8.5,
            genres = listOf("Comedy")
        )
        val returningShow = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7,
            genres = listOf("Comedy")
        )
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            imdb = 8.6,
            runtime = 166,
            genres = listOf("Sci-Fi")
        )

        var activeHero by mutableStateOf(
            FocusedMediaHeroUiModel(
                cardKey = endedShow.key,
                title = endedShow.title,
                isShow = true,
                focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
                yearDisplay = "2014–2019",
                contentRating = "TV-MA",
                imdbRating = "8.5",
                originatingService = "HBO",
                showStatus = "Ended",
                airedSeasonsCount = 6,
                description = "A Silicon Valley startup comedy."
            )
        )
        var isMovieMode by mutableStateOf(false)

        composeRule.setContent {
            val state = if (!isMovieMode) {
                EmberUiState(
                    activeMediaType = MediaType.SHOW,
                    filters = EmberFilters(type = "show", genres = listOf("Comedy")),
                    homeWatchlistRails = listOf(
                        EmberHomeWatchlistRail(
                            watchlistId = "wl_shows",
                            name = "My Shows",
                            source = "local",
                            items = listOf(endedShow, returningShow)
                        )
                    ),
                    lastViewedHomeRailId = "wl_shows",
                    focusedHomeHero = activeHero,
                    focusedHomeCard = if (activeHero.cardKey == endedShow.key) endedShow else returningShow
                )
            } else {
                EmberUiState(
                    activeMediaType = MediaType.MOVIE,
                    filters = EmberFilters(
                        type = "movie",
                        watchedFilter = com.example.ember.WatchedFilterMode.SHOW_WATCHED
                    ),
                    homeWatchlistRails = listOf(
                        EmberHomeWatchlistRail(
                            watchlistId = "wl_movies",
                            name = "My Movies",
                            source = "local",
                            items = listOf(movieCard)
                        )
                    ),
                    lastViewedHomeRailId = "wl_movies",
                    watchlistMediaKeys = setOf("movie_693134"),
                    movieWatchedMap = mapOf("movie_693134" to true),
                    focusedHomeHero = FocusedMediaHeroUiModel(
                        cardKey = movieCard.key,
                        title = movieCard.title,
                        isShow = false,
                        focusMode = FocusedMediaFocusMode.MOVIE,
                        yearDisplay = "2024",
                        contentRating = "PG-13",
                        imdbRating = "8.6",
                        originatingService = "Max",
                        runtimeMinutes = 166,
                        runtimeDisplay = "2 hr 46 min",
                        airedSeasonsCount = 3, // Must NEVER render in Movies mode
                        description = "Paul Atreides unites with the Fremen."
                    ),
                    focusedHomeCard = movieCard
                )
            }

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
                    onOpenTraktFilters = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Ended show: year-span "2014 - 2019" immediately followed by "6 SEASONS" pill
        val yearBounds = composeRule.onNodeWithTag("hero_meta_year")
            .assertIsDisplayed()
            .assertTextContains("2014 - 2019")
            .getUnclippedBoundsInRoot()
        val seasonsBounds = composeRule.onNodeWithTag("hero_aired_seasons_badge")
            .assertIsDisplayed()
            .assertTextContains("6 SEASONS")
            .getUnclippedBoundsInRoot()
        val ratingBounds = composeRule.onNodeWithTag("hero_content_rating")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("Seasons pill must sit immediately after Year-Span pill", yearBounds.right <= seasonsBounds.left + 1.dp)
        assertTrue("Content Rating must follow Seasons pill", seasonsBounds.right <= ratingBounds.left + 1.dp)

        // Top bar active filter count badge & no "All" pill
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_all").assertDoesNotExist()
        composeRule.onNodeWithTag("home_filter_count_badge", useUnmergedTree = true).assertIsDisplayed()

        // 2. Returning show: year-span "2022 - ?" & zero aired seasons omits seasons pill cleanly
        activeHero = activeHero.copy(
            cardKey = returningShow.key,
            title = returningShow.title,
            yearDisplay = "2022–2025",
            showStatus = "Returning Series",
            airedSeasonsCount = 0
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()

        // 3. Movies mode: single year "2024", NO Seasons pill, NO season/episode/unwatched strings, dual Watchlist + Watched badges on movie poster
        isMovieMode = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2024")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_unwatched_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_next_episode").assertDoesNotExist()
        composeRule.onNodeWithTag("watchlist_badge_movie/693134", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("watched_badge_movie/693134", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun unfocusedHomeDefaultsHeroToFirstWatchlistItemWithoutBreakingBadFallbackAndRoutesQuickPlayViaVodPlayActionButton() {
        val firstShow = EmberCard(
            key = "show/501",
            type = "show",
            title = "Andor",
            year = 2022,
            imdb = 8.4,
            genres = listOf("Sci-Fi")
        )
        val cwItem = ContinueWatchingRailItem(
            card = firstShow,
            episodeTitle = "Kassa",
            unwatchedCount = 5
        )
        assertEquals("Kassa", resolvePosterLine2Subtitle(firstShow, cwItem, "Continue Watching"))
        assertEquals("Sci-Fi", resolvePosterLine2Subtitle(firstShow, null, "My Shows"))

        var heatClicks = 0
        var ultraClicks = 0
        var hasHeat by mutableStateOf(true)
        var hasUltra by mutableStateOf(false)
        var showQuickDialog by mutableStateOf(false)

        composeRule.setContent {
            val state = EmberUiState(
                activeMediaType = MediaType.SHOW,
                filters = EmberFilters(type = "show"),
                continueWatchingItems = listOf(cwItem),
                focusedHomeHero = null,
                focusedHomeCard = null
            )
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = state,
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
                if (showQuickDialog) {
                    PosterQuickActionsDialog(
                        card = firstShow,
                        isWatched = false,
                        isInWatchlist = false,
                        hasHeatVod = hasHeat,
                        hasVodUltra = hasUltra,
                        onMarkWatched = {},
                        onToggleWatchlist = {},
                        onWatchHeatVod = { heatClicks++ },
                        onWatchVodUltra = { ultraClicks++ },
                        onDismiss = { showQuickDialog = false }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Defaults hero to first active watchlist item ("Andor"), zero "Breaking Bad" fallback, Line 2 shows "Kassa"
        composeRule.onNodeWithTag("hero_title").assertTextContains("Andor")
        assertEquals(0, composeRule.onAllNodesWithText("Breaking Bad", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Kassa", useUnmergedTree = true).assertIsDisplayed()

        // VodPlayActionButton routes HEAT_VOD -> VOD_ULTRA -> UNAVAILABLE cleanly
        showQuickDialog = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, heatClicks)

        hasHeat = false
        hasUltra = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, ultraClicks)

        hasHeat = false
        hasUltra = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().assertTextContains("UNAVAILABLE")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun dpad2dTraversalFlowsAcrossSidebarTopBarGridAndBackFromTitleOverlayWithZeroFocusTraps() {
        val show1 = EmberCard(key = "show/101", type = "show", title = "Silo", year = 2023, genres = listOf("Sci-Fi"))
        val show2 = EmberCard(key = "show/102", type = "show", title = "Shogun", year = 2024, genres = listOf("Drama"))
        var openedCardKey by mutableStateOf<String?>(null)
        var returnTarget by mutableStateOf<DrillDownReturnTarget?>(null)

        composeRule.setContent {
            val homeNavRequester = remember { AttachedFocusRequester() }
            val mainPaneEntryRequester = remember { AttachedFocusRequester() }
            val state = EmberUiState(
                activeMediaType = MediaType.SHOW,
                filters = EmberFilters(type = "show"),
                homeWatchlistRails = listOf(
                    EmberHomeWatchlistRail(
                        watchlistId = "wl_primary",
                        name = "My Watchlist",
                        source = "local",
                        items = listOf(show1, show2)
                    )
                ),
                lastViewedHomeRailId = "wl_primary",
                pendingDrillDownReturn = returnTarget
            )

            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = listOf(EmberScreen.Home, EmberScreen.Discover, EmberScreen.Calendar),
                            current = EmberScreen.Home,
                            isExpanded = false,
                            onToggleExpanded = {},
                            onAutoExpand = {},
                            onAutoCollapse = {},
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
                        ) {
                            CompositionLocalProvider(
                                LocalMainPaneEntryRequester provides mainPaneEntryRequester
                            ) {
                                EmberHomeScreen(
                                    state = state,
                                    onQueryChange = {},
                                    onUpdateFilters = {},
                                    onResetFilters = {},
                                    onRefresh = {},
                                    onLoadMore = {},
                                    onOpenTitle = { openedCardKey = it.key },
                                    onShowMessage = {},
                                    onOpenTraktFilters = {},
                                    pendingReturnTarget = returnTarget,
                                    onConsumeReturnTarget = { returnTarget = null }
                                )
                            }
                        }
                    }
                    NaboClockDateOverlay(modifier = Modifier.align(Alignment.TopEnd))
                }
            }
        }
        composeRule.waitForIdle()

        // Clock overlay renders Date • Time with no "vSeeTrakr" text above it
        composeRule.onNodeWithTag("nabo_clock_date_overlay").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("vSeeTrakr", substring = true, ignoreCase = true).fetchSemanticsNodes().size)

        // Sidebar Home -> Right -> Top bar Shows pill -> Down -> Poster Grid card 1 -> Right -> Card 2
        composeRule.onNodeWithTag("nav_home").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsFocused()

        composeRule.onNodeWithTag("nav_home").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()

        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/101").assertIsFocused()

        composeRule.onNodeWithTag("poster_card_show/101").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/102").assertIsFocused()

        // Open card 2 into EmberTitleOverlay and simulate Back returning focus to card 2
        composeRule.onNodeWithTag("poster_card_show/102").performClick()
        assertEquals("show/102", openedCardKey)

        // Move focus away then trigger return target to verify exact focus restoration
        composeRule.onNodeWithTag("filter_pill_shows").requestFocus()
        composeRule.waitForIdle()
        returnTarget = DrillDownReturnTarget(
            screen = EmberScreen.Home,
            listKey = "wl_primary",
            cardKey = "show/102",
            itemIndex = 1,
            token = 99L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/102").assertIsFocused()
        assertFalse(returnTarget != null)
    }
}
