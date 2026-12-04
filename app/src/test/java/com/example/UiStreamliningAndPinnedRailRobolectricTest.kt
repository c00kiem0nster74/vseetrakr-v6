package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.WatchProgressSummary
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberTitleOverlay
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class UiStreamliningAndPinnedRailRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homePinsActiveRailNameAbovePostersAndUpdatesOnFocusWithoutDuplicateFilters() {
        val cwCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7
        )
        val recCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Game of Thrones",
            year = 2011,
            imdb = 9.2
        )
        var filtersOpened = 0

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        filters = EmberFilters(type = "show"),
                        continueWatchingItems = listOf(
                            ContinueWatchingRailItem(
                                card = cwCard,
                                badgeText = "S2E1",
                                subtitle = "Hello, Ms. Cobel",
                                seasonNumber = 2,
                                episodeNumber = 1
                            )
                        ),
                        homeWatchlistRails = listOf(
                            EmberHomeWatchlistRail(
                                watchlistId = "builtin_recommended",
                                name = "Recommended For You",
                                source = "curated",
                                items = listOf(recCard),
                                isBuiltinCurated = true
                            )
                        ),
                        cards = listOf(cwCard, recCard)
                    ),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenTraktFilters = { filtersOpened++ }
                )
            }
        }

        // Single unified Filters entry point (no duplicate filter_slider_toggle_button)
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed().performClick()
        assertEquals(1, filtersOpened)
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertDoesNotExist()

        // Active rail header is pinned above posters showing Continue Watching ONCE
        composeRule.onNodeWithTag("home_pinned_active_rail_header").assertIsDisplayed()
        composeRule.onNodeWithTag("home_pinned_active_rail_title").assertTextEquals("Continue Watching")
        assertEquals(1, composeRule.onAllNodesWithText("Continue Watching").fetchSemanticsNodes().size)

        // Focus a card in the second rail -> pinned header updates immediately to "Recommended For You"
        composeRule.onNodeWithTag("poster_card_show/1399").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_pinned_active_rail_title").assertTextEquals("Recommended For You")
    }

    @Test
    fun discoverUsesUnifiedTopBarFiltersAndHidesRedundantMediaPills() {
        val showCard = EmberCard(
            key = "show/101",
            type = "show",
            title = "Andor",
            year = 2022,
            imdb = 8.4,
            trailerKey = "cKOegEuCcfw"
        )
        var filtersOpened = 0

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        discoverMediaType = "show",
                        discoverCategory = DiscoverCategory.POPULAR,
                        discoverItems = listOf(CuratedDiscoverItem(card = showCard)),
                        discoverFilters = EmberFilters(type = "show")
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
                    onOpenTraktFilters = { filtersOpened++ }
                )
            }
        }

        composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed().performClick()
        assertEquals(1, filtersOpened)
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("basic_filter_pills").assertDoesNotExist()
        composeRule.onNodeWithTag("discover_quick_watchlist_button").assertIsDisplayed()
    }

    @Test
    fun listsAndCalendarConsolidateFiltersWithoutDuplicateBars() {
        var calendarFiltersOpened = 0
        var selectedSection = "watchlists"
        val sampleEntry = CalendarEntry(
            id = "ep_1",
            mediaKey = "show/95396",
            tmdbId = 95396,
            title = "Severance",
            episodeTitle = "Hello, Ms. Cobel",
            seasonNumber = 2,
            episodeNumber = 1,
            mediaType = MediaType.SHOW,
            airDate = "2026-12-07"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(
                        selectedListsSection = selectedSection,
                        unifiedWatchlists = listOf(
                            UnifiedWatchlistSummary(
                                id = "wl_1",
                                cleanName = "Favorites",
                                rawName = "Favorites",
                                itemCount = 3,
                                source = "local"
                            )
                        ),
                        traktCalendar = listOf(sampleEntry),
                        calendarWeekStartIso = "2026-12-07",
                        isTraktConnected = true
                    ),
                    selectedSection = selectedSection,
                    onSelectSection = { selectedSection = it },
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
                    onSyncCloudNow = {},
                    onOpenTraktFilters = { calendarFiltersOpened++ }
                )
            }
        }

        // Watchlists tab: single Filters button in Lists header + Manage Lists & Sync Now; no duplicate filter slider
        composeRule.onNodeWithTag("lists_open_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlists_manage_lists_button").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlists_sync_now_button").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertDoesNotExist()
    }

    @Test
    fun calendarTabShowsSingleCompactBarWithUnifiedFiltersAndNoParentFilterDuplicate() {
        var calendarFiltersOpened = 0
        val sampleEntry = CalendarEntry(
            id = "ep_1",
            mediaKey = "show/95396",
            tmdbId = 95396,
            title = "Severance",
            episodeTitle = "Hello, Ms. Cobel",
            seasonNumber = 2,
            episodeNumber = 1,
            mediaType = MediaType.SHOW,
            airDate = "2026-12-07"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(
                        selectedListsSection = "calendar",
                        traktCalendar = listOf(sampleEntry),
                        calendarWeekStartIso = "2026-12-07",
                        isTraktConnected = true
                    ),
                    selectedSection = "calendar",
                    onSelectSection = {},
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
                    onSyncCloudNow = {},
                    onOpenTraktFilters = { calendarFiltersOpened++ }
                )
            }
        }

        // Parent Lists header does NOT duplicate Filters when Calendar is active
        composeRule.onNodeWithTag("lists_open_filters_button").assertDoesNotExist()
        // Calendar's compact bar exposes unified Filters button alongside Week Nav & View Toggle
        composeRule.onNodeWithTag("calendar_control_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_open_filters_button").assertIsDisplayed().performClick()
        assertEquals(1, calendarFiltersOpened)
    }

    @Test
    fun titleOverlayDeduplicatesCaughtUpAndActionRowControls() {
        val showCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7,
            quality = "4K",
            trailerKey = "xEQP4VVuyrY"
        )
        val ep = EmberEpisode(episode = 1, title = "Good News About Hell", heatId = "h_1", airDate = "2022-02-18")
        val season = EmberSeason(number = 1, episodes = listOf(ep))
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            rated = "TV-MA",
            apps = listOf(EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K")),
            trailer = "xEQP4VVuyrY"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = showCard,
                        activeDetail = detail,
                        activeSeasons = listOf(season),
                        selectedSeasonNumber = 1,
                        watchedEpisodes = setOf(1 to 1),
                        activeWatchSummary = WatchProgressSummary(
                            mediaKey = "show/95396",
                            isShow = true,
                            watchedCount = 1,
                            totalAiredCount = 1,
                            unwatchedAiredCount = 0,
                            percentComplete = 100,
                            progressFraction = 1f,
                            isCaughtUp = true
                        ),
                        isDetailLoading = false
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("show_all_caught_up_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Caught Up").assertDoesNotExist()
        composeRule.onNodeWithTag("detail_info_action_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_heat_vod_button").assertIsDisplayed()
        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_trailer_button").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Heat VOD • 4K").fetchSemanticsNodes().isEmpty())
    }
}
