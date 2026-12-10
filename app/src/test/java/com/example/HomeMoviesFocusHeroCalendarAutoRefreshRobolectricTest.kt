package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ember.AutoRefreshThrottle
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.orderHomeRailKeysForMediaType
import com.example.ember.ui.resolveInitialHomeRailKey
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi")
class HomeMoviesFocusHeroCalendarAutoRefreshRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val movieCardA = EmberCard(
        key = "movie/101",
        type = "movie",
        title = "Interstellar",
        year = 2014,
        imdb = 8.7
    )
    private val movieCardB = EmberCard(
        key = "movie/102",
        type = "movie",
        title = "Inception",
        year = 2010,
        imdb = 8.8
    )
    private val watchlistMovieCard = EmberCard(
        key = "movie/201",
        type = "movie",
        title = "Arrival",
        year = 2016,
        imdb = 7.9
    )

    @Test
    fun homeMovies_placesRecommendedFirst_andSetsInitialFocusOnRecommended() {
        val rawKeys = listOf(
            "wl_favorites",
            HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
        )
        val orderedForMovies = orderHomeRailKeysForMediaType(rawKeys, "movie")
        assertEquals(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU, orderedForMovies.first())
        assertEquals(
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
            resolveInitialHomeRailKey(orderedForMovies, lastViewedRailId = "wl_favorites", isMoviesMode = true)
        )

        val state = EmberUiState(
            filters = EmberFilters(type = "movie"),
            lastViewedHomeRailId = "wl_favorites",
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_favorites",
                    name = "Favorites",
                    source = "local",
                    items = listOf(watchlistMovieCard)
                ),
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                    name = "Recommended",
                    source = "builtin",
                    isBuiltinCurated = true,
                    items = listOf(movieCardA, movieCardB)
                )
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
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        val recBounds = composeRule
            .onNodeWithTag("home_rail_pill_${HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU}")
            .assertIsDisplayed()
            .assertIsFocused()
            .getBoundsInRoot()
        val favBounds = composeRule
            .onNodeWithTag("home_rail_pill_wl_favorites")
            .assertIsDisplayed()
            .getBoundsInRoot()

        assertTrue(
            "Expected Recommended pill (${recBounds.left}) to appear before Favorites (${favBounds.left}) on Home – Movies",
            recBounds.left < favBounds.left
        )
    }

    @Test
    fun homeMovies_drillDownAndReturn_restoresBothPreviousWatchlistAndCardFocus() {
        var activeOverlayCard by mutableStateOf<EmberCard?>(null)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var capturedReturnRail: String? = null
        var capturedReturnCard: String? = null

        val baseState = EmberUiState(
            filters = EmberFilters(type = "movie"),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                    name = "Recommended",
                    source = "builtin",
                    isBuiltinCurated = true,
                    items = listOf(movieCardA)
                ),
                EmberHomeWatchlistRail(
                    watchlistId = "wl_favorites",
                    name = "Favorites",
                    source = "local",
                    items = listOf(watchlistMovieCard, movieCardB)
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (activeOverlayCard != null) {
                        // Simulates EmberTitleOverlay replacing EmberHomeScreen (same as EmberAppRoot)
                        Box(modifier = Modifier.fillMaxSize())
                    } else {
                        EmberHomeScreen(
                            state = baseState.copy(pendingDrillDownReturn = pendingReturn),
                            onQueryChange = {},
                            onUpdateFilters = {},
                            onResetFilters = {},
                            onRefresh = {},
                            onLoadMore = {},
                            onOpenTitle = {},
                            onShowMessage = {},
                            onOpenTitleFromRail = { railKey, card ->
                                capturedReturnRail = railKey
                                capturedReturnCard = card.key
                                activeOverlayCard = card
                            },
                            onConsumeReturnTarget = { pendingReturn = null }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Switch from Recommended to Favorites watchlist
        composeRule.onNodeWithTag("home_rail_pill_wl_favorites").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_${movieCardB.key}").assertIsDisplayed()

        // 2. Drill into Inception inside Favorites
        composeRule.onNodeWithTag("poster_card_${movieCardB.key}").performClick()
        composeRule.waitForIdle()
        assertEquals("wl_favorites", capturedReturnRail)
        assertEquals(movieCardB.key, capturedReturnCard)

        // 3. Return from title overlay -> restore both Favorites list AND focus on Inception card
        composeRule.runOnIdle {
            pendingReturn = DrillDownReturnTarget(
                screen = EmberScreen.Home,
                listKey = capturedReturnRail,
                cardKey = capturedReturnCard!!,
                mediaType = "movie"
            )
            activeOverlayCard = null
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("poster_card_${movieCardB.key}")
            .assertIsDisplayed()
            .assertIsFocused()
        composeRule.onNodeWithTag("home_rail_pill_${HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU}")
            .assertIsNotFocused()
    }

    @Test
    fun heroBar_isNonSelectableWhileActionableChipsRemainFocusable() {
        val discoverItem = CuratedDiscoverItem(
            card = movieCardA,
            overview = "A team of explorers travel through a wormhole in space."
        )
        val state = EmberUiState(
            currentScreen = EmberScreen.Discover,
            discoverMediaType = "movie",
            discoverCategory = DiscoverCategory.FULL_CATALOG,
            discoverItems = listOf(discoverItem),
            focusedDiscoverItem = discoverItem,
            focusedHomeHero = FocusedMediaHeroUiModel(
                cardKey = movieCardA.key,
                title = movieCardA.title,
                description = discoverItem.overview
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = state,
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
            }
        }
        composeRule.waitForIdle()

        // Hero display banner itself must NOT have a click action
        composeRule.onNodeWithTag("home_focused_hero_banner")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))

        // Actionable chips directly beneath hero remain clickable/focusable
        composeRule.onNodeWithTag("discover_quick_watchlist_button")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
        composeRule.onNodeWithTag("discover_open_details_button")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
    }

    @Test
    fun calendarGrid_hasAdequatePaddingBetweenDateHeaderAndFirstCard_andAutoRefreshesOnAppear() {
        val monday = LocalDate.of(2026, 12, 7)
        val entry = CalendarEntry(
            id = "cal_ep_1",
            mediaKey = "tv_95396",
            title = "Severance",
            episodeTitle = "Hello, Ms. Cobel",
            seasonNumber = 2,
            episodeNumber = 1,
            airDate = "2026-12-07T20:00:00Z",
            airTimeLabel = "8:00 PM",
            mediaType = MediaType.SHOW,
            tmdbId = 95396,
            network = "Apple"
        )
        var autoRefreshWeeks = mutableListOf<String>()

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        calendarWeekStartIso = monday.toString(),
                        calendarViewMode = "grid",
                        traktCalendar = listOf(entry)
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onAutoRefreshCalendar = { weekIso -> autoRefreshWeeks.add(weekIso) },
                    todayOverride = monday
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(listOf("2026-12-07"), autoRefreshWeeks)

        val headerBounds = composeRule
            .onNodeWithTag("calendar_day_header_2026-12-07")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val firstCardBounds = composeRule
            .onNodeWithTag("trakt_calendar_cal_ep_1")
            .assertIsDisplayed()
            .getBoundsInRoot()

        val gapDp = firstCardBounds.top - headerBounds.bottom
        assertTrue(
            "Expected >= 12.dp vertical gap between date header and first calendar card so focus outline is never clipped, got $gapDp",
            gapDp >= 12.dp
        )
    }

    @Test
    fun autoRefreshThrottle_respectsCacheTtlAndInFlightDeduplication() {
        var nowMs = 1_000L
        val throttle = AutoRefreshThrottle(defaultTtlMs = 90_000L, clockMs = { nowMs })

        // First appearance refreshes
        assertTrue(throttle.tryBegin("lists_home"))
        // While in flight, duplicate trigger is skipped
        assertFalse(throttle.tryBegin("lists_home"))
        throttle.markCompleted("lists_home", success = true)

        // Within cache TTL, re-appear skips redundant fetch
        nowMs += 30_000L
        assertFalse(throttle.tryBegin("lists_home"))

        // Different surface/week key refreshes independently
        assertTrue(throttle.tryBegin("calendar_2026-12-07"))
        throttle.markCompleted("calendar_2026-12-07", success = true)

        // After TTL expires, refreshes again automatically
        nowMs += 65_000L
        assertTrue(throttle.tryBegin("lists_home"))
    }
}
