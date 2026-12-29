package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.example.data.local.UserProfileEntity
import com.example.data.repository.CuratedDiscoverItem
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
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.theme.VSeeTrakrTheme
import kotlin.math.abs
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
            rt = 97.0,
            mc = 83.0,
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
            rt = 95.0,
            mc = 78.0,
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
            rt = 96.0,
            mc = 74.0,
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
            rt = 88.0,
            mc = 75.0,
            genres = listOf("Sci-Fi", "Drama"),
            services = listOf("Apple TV+"),
            seasons = 2,
            rated = "TV-MA"
        )
    )

    @Test
    fun `Sidebar consolidates Profile into bottom Settings button and falls back to gear when profile has no avatar or initials`() {
        var activeProfile by mutableStateOf(
            UserProfileEntity.defaultPrimaryProfile().copy(
                avatarInitials = "JS",
                avatarColorHex = "#8B5CF6"
            )
        )
        var settingsClicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Calendar, EmberScreen.Discover),
                    current = EmberScreen.Home,
                    isExpanded = false,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = {},
                    onOpenSettings = { settingsClicks++ },
                    activeProfile = activeProfile
                )
            }
        }
        composeRule.waitForIdle()

        // Separate profile pill must not exist; bottom Settings button renders profile initials and routes to Settings
        composeRule.onNodeWithTag("sidebar_active_profile_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_profile_settings_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("JS").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_settings_gear_fallback", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag("sidebar_user_settings_chip").performClick()
        assertEquals(1, settingsClicks)

        // When active profile has neither avatar URL nor initials, fall back cleanly to Settings gear icon
        activeProfile = UserProfileEntity.defaultPrimaryProfile().copy(avatarInitials = "")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sidebar_active_profile_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_profile_settings_avatar", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_settings_gear_fallback", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("sidebar_user_settings_chip").performClick()
        assertEquals(2, settingsClicks)
    }

    @Test
    fun `Split vertical Home renders equal 50-50 columns, top baseline and Search-to-Settings alignment, 2-row metadata, progress above synopsis, 2-row controls, and poster badges`() {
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
            filters = EmberFilters(
                type = "show",
                watchedFilter = com.example.ember.WatchedFilterMode.SHOW_WATCHED
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_favorites",
                    name = "My Watchlist",
                    source = "local",
                    items = cards
                )
            ),
            continueWatchingItems = listOf(
                ContinueWatchingRailItem(
                    card = cards[0],
                    seasonNumber = 2,
                    episodeNumber = 3,
                    episodeTitle = "Who Is Alive?",
                    unwatchedCount = 5,
                    progressFraction = 0.58f
                )
            ),
            lastViewedHomeRailId = "wl_favorites",
            watchlistMediaKeys = setOf("tv_1001", "tv_1003"),
            showWatchedMap = mapOf("tv_1002" to true),
            unwatchedEpisodeCounts = mapOf("tv_1001" to 5, "tv_1002" to 0, "tv_1003" to 3),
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
                rottenTomatoes = "97%",
                metascore = "83",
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
                val mainPaneEntry = rememberAttachedFocusRequester()
                CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntry) {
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
                            activeProfile = UserProfileEntity.defaultPrimaryProfile().copy(avatarInitials = "P"),
                            mainPaneEntryRequester = mainPaneEntry
                        )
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
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Verify equal 50/50 split geometry
        val leftBounds = composeRule.onNodeWithTag("home_left_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("home_right_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val leftWidth = leftBounds.right.value - leftBounds.left.value
        val rightWidth = rightBounds.right.value - rightBounds.left.value
        assertTrue("Left column should sit strictly left of right column", leftBounds.right.value <= rightBounds.left.value)
        val leftRatio = leftWidth / (leftWidth + rightWidth)
        assertTrue("Left column ratio should be equal 50/50 (~0.50), got $leftRatio", leftRatio in 0.48f..0.52f)

        // 2. Verify generous vertical padding below focused top title bar + exact horizontal top-baseline alignment
        val topHeaderBounds = composeRule.onNodeWithTag("unified_top_header_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        val splitBodyBounds = composeRule.onNodeWithTag("home_split_body_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Expected generous vertical gap (>= 14dp) between top title bar and split body, got ${splitBodyBounds.top.value - topHeaderBounds.bottom.value}",
            (splitBodyBounds.top.value - topHeaderBounds.bottom.value) >= 14f
        )

        val metaRow1Bounds = composeRule.onNodeWithTag("hero_metadata_row_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val metaRow2Bounds = composeRule.onNodeWithTag("hero_metadata_row_2").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card0Bounds = composeRule.onNodeWithTag("poster_card_show/1001").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Left Metadata Row 1 top (${metaRow1Bounds.top.value}) should align with Right poster list top (${card0Bounds.top.value})",
            abs(metaRow1Bounds.top.value - card0Bounds.top.value) <= 2.5f
        )

        // 3. Verify standardized metadata chip height (~24dp), 2-row metadata, and Progress strictly BETWEEN Row 2 and Synopsis
        val serviceBadgeBounds = composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val yearBadgeBounds = composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().getUnclippedBoundsInRoot()
        val serviceHeight = serviceBadgeBounds.bottom.value - serviceBadgeBounds.top.value
        val yearHeight = yearBadgeBounds.bottom.value - yearBadgeBounds.top.value
        assertTrue(
            "Streaming service chip height ($serviceHeight) should match metadata chip height ($yearHeight)",
            abs(serviceHeight - yearHeight) <= 1.5f
        )
        assertTrue("Standardized metadata chip height should be ~24dp, got $yearHeight", yearHeight in 22f..26f)

        composeRule.onNodeWithTag("hero_title").assertIsDisplayed().assertTextContains("Severance")
        composeRule.onNodeWithTag("hero_genres").assertIsDisplayed().assertTextContains("Drama • Sci-Fi", substring = true)
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertIsDisplayed().assertTextContains("2 SEASONS")
        composeRule.onNodeWithTag("hero_show_status_badge").assertIsDisplayed().assertTextContains("RETURNING")
        composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().assertTextContains("TV-MA")
        composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed().assertTextContains("8.7", substring = true)
        composeRule.onNodeWithTag("hero_rt_rating").assertIsDisplayed().assertTextContains("97%", substring = true)
        composeRule.onNodeWithTag("hero_metascore_rating").assertIsDisplayed().assertTextContains("83", substring = true)

        val progressBounds = composeRule.onNodeWithTag("hero_progress_card").assertIsDisplayed().getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithTag("hero_description").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Metadata Row 2 should sit strictly below Row 1", metaRow2Bounds.top.value >= metaRow1Bounds.bottom.value)
        assertTrue("Progress bar should sit strictly below Metadata Row 2", progressBounds.top.value >= metaRow2Bounds.bottom.value)
        assertTrue("Synopsis should sit strictly below Progress bar", descBounds.top.value >= progressBounds.bottom.value)
        composeRule.onNodeWithTag("hero_progress_label").assertTextContains("58%", substring = true)
        composeRule.onNodeWithTag("watch_progress_next_ep").assertTextContains("Next Ep: S02 : E03")

        // 4. Verify 2-row controls + Search bar constrained to Left Panel width & bottom-aligned with sidebar Settings/Profile top
        val row1ControlsBounds = composeRule.onNodeWithTag("home_controls_row_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val row2ControlsBounds = composeRule.onNodeWithTag("home_controls_row_2").assertIsDisplayed().getUnclippedBoundsInRoot()
        val searchBounds = composeRule.onNodeWithTag("home_search_icon_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        val sidebarSettingsBounds = composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Controls Row 2 should sit below Controls Row 1", row2ControlsBounds.top.value >= row1ControlsBounds.bottom.value)
        assertTrue("Search bar should sit below Controls Row 2", searchBounds.top.value >= row2ControlsBounds.bottom.value)
        assertTrue(
            "Inline search bar should span full width of left 50% column",
            (searchBounds.right.value - searchBounds.left.value) >= leftWidth * 0.90f
        )
        assertTrue(
            "Search bar bottom (${searchBounds.bottom.value}) should align with top of sidebar Settings/Profile button (${sidebarSettingsBounds.top.value})",
            abs(searchBounds.bottom.value - sidebarSettingsBounds.top.value) <= 2.5f
        )

        composeRule.onNodeWithTag("home_watchlist_dropdown_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("home_sort_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onAllNodesWithTag("filter_pill_all").assertCountEquals(0)

        // 5. Verify Right Column 2-column vertical poster list geometry & card badges
        val card1Bounds = composeRule.onNodeWithTag("poster_card_show/1002").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card2Bounds = composeRule.onNodeWithTag("poster_card_show/1003").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Card 0 and Card 1 should share Row 0", abs(card0Bounds.top.value - card1Bounds.top.value) < 4f)
        assertTrue("Card 0 should sit left of Card 1", card0Bounds.right.value <= card1Bounds.left.value)
        assertTrue("Card 2 should sit in Row 1 below Card 0", card2Bounds.top.value >= card0Bounds.bottom.value)

        // Inside cell: portrait thumbnail on left, title & episode/status on right
        val thumbBounds = composeRule.onNodeWithTag("poster_card_portrait_show/1001", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithTag("home_card_title_show/1001", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Portrait thumbnail should sit left of text stack", thumbBounds.right.value <= titleBounds.left.value)

        // NO top-left count badges on any Home card
        composeRule.onAllNodesWithTag("unwatched_badge_show/1001", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("unwatched_badge_show/1002", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("unwatched_badge_show/1003", useUnmergedTree = true).assertCountEquals(0)

        // Shows display S## : E## next unwatched episode or Caught Up badge
        composeRule.onNodeWithTag("home_card_next_ep_show/1001", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("S02 : E03")
        composeRule.onNodeWithTag("home_card_caught_up_show/1002", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(androidx.compose.ui.test.hasAnyChild(androidx.compose.ui.test.hasText("Caught Up")))

        // Top-right bookmark & watched badges
        composeRule.onNodeWithTag("watchlist_badge_show/1001", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("watchlist_badge_show/1002", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("watched_badge_show/1002", useUnmergedTree = true).assertIsDisplayed()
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
    fun `Movies mode displays movie-only progress card, release date on poster card, and zero episode or season strings`() {
        val movieCard = EmberCard(
            key = "movie/550",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            releaseDate = "2024-03-01",
            runtime = 166,
            imdb = 8.6,
            rt = 92.0,
            mc = 79.0,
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
                rottenTomatoes = "92%",
                metascore = "79",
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
        composeRule.onNodeWithTag("home_card_year_movie/550", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Mar 1, 2024")
        composeRule.onAllNodesWithTag("hero_aired_seasons_badge").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_show_cluster").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_next_ep").assertCountEquals(0)
        composeRule.onAllNodesWithTag("watch_progress_unwatched_pill").assertCountEquals(0)
        composeRule.onAllNodesWithTag("home_card_next_ep_movie/550", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("home_card_caught_up_movie/550", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Next Ep", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Season", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Episode", substring = true).assertCountEquals(0)
    }

    @Test
    fun `2D D-pad navigation across 2-row controls, search OK-Back retention, 2-column grid, and Back restoration work seamlessly`() {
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

        // 0. Vertical traversal across Row 1 -> Row 2 -> Search bar
        composeRule.onNodeWithTag("filter_pill_shows").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_sort_picker_button").assertIsFocused()
        composeRule.onNodeWithTag("home_sort_picker_button").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsFocused()

        // 1. Search bar OK -> edit -> IME Done keeps focus pinned to ember_search_input (never jumps to Shows)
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
