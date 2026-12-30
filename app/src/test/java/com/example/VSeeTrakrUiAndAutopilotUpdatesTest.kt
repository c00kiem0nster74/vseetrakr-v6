package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.example.autopilot.WatchSessionTracker
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchApp
import com.example.ember.StreamingServiceCatalog
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.resolveReturnFocusIndex
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.HomeDoubleBackExitTracker
import com.example.ember.ui.HomeExitConfirmationDialog
import com.example.ember.ui.StreamingServicesPopupDialog
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.tvFocusYellow
import com.example.ui.theme.EmeraldWatched
import com.example.ui.theme.FocusBrightGreen
import com.example.ui.theme.FocusGoldDark
import com.example.ui.theme.MetallicSilverAccent
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-tvdpi")
class VSeeTrakrUiAndAutopilotUpdatesTest {

    @get:Rule
    val composeRule = createComposeRule()

    // =========================================================================
    // 1. Bright Green Focus Color, Style Kit Palette & Preceding-Item Return
    // =========================================================================

    @Test
    fun focusOutlineUsesHighContrastBrightGreenAndStyleKitIcons() {
        var resolvedDarkFocus: Color? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                resolvedDarkFocus = tvFocusYellow()
            }
        }
        composeRule.waitForIdle()
        assertEquals(FocusGoldDark, resolvedDarkFocus)
        assertTrue(resolvedDarkFocus != EmeraldWatched)
        assertEquals(Color(0xFF00E676), FocusBrightGreen)
        assertEquals(Color(0xFF5EEAD4), MetallicSilverAccent)
        assertNotNull(TrakrIcons.Watchlist)
        assertNotNull(TrakrIcons.Watched)
        assertNotNull(TrakrIcons.Exit)
        assertNotNull(TrakrIcons.Filter)
    }

    @Test
    fun resolveReturnFocusIndexFocusesSelectedOrPrecedingItemSafely() {
        val fullKeys = listOf("movie/1", "movie/2", "movie/3", "movie/4")

        // Item still exists -> restores exact item
        assertEquals(2, resolveReturnFocusIndex(fullKeys, targetCardKey = "movie/3", previousIndex = 2))

        // Middle item removed (was index 2) -> focuses immediately preceding item (index 1)
        val afterRemovingMiddle = listOf("movie/1", "movie/2", "movie/4")
        assertEquals(1, resolveReturnFocusIndex(afterRemovingMiddle, targetCardKey = "movie/3", previousIndex = 2))

        // First item removed (was index 0) -> safely clamps to index 0
        val afterRemovingFirst = listOf("movie/2", "movie/3", "movie/4")
        assertEquals(0, resolveReturnFocusIndex(afterRemovingFirst, targetCardKey = "movie/1", previousIndex = 0))

        // Last item removed (was index 3) -> focuses new last item (index 2, preceding item)
        val afterRemovingLast = listOf("movie/1", "movie/2", "movie/3")
        assertEquals(2, resolveReturnFocusIndex(afterRemovingLast, targetCardKey = "movie/4", previousIndex = 3))

        // Empty list -> safely returns -1 without crashing
        assertEquals(-1, resolveReturnFocusIndex(emptyList(), targetCardKey = "movie/1", previousIndex = 0))
    }

    // =========================================================================
    // 2. Double-Back Exit Prompt on Home Screen ("Exit: Yes / No", "No" default)
    // =========================================================================

    @Test
    fun homeDoubleBackExitTrackerRequiresTwoPressesWithinWindow() {
        val tracker = HomeDoubleBackExitTracker(windowMs = 2_000L)

        // Single back press does NOT open exit dialog
        assertFalse(tracker.onBackPressed(nowMs = 1_000L))
        // Second press within window opens exit dialog
        assertTrue(tracker.onBackPressed(nowMs = 2_200L))
        // Resets after triggering
        assertFalse(tracker.onBackPressed(nowMs = 2_500L))
        // Expired second press does not trigger
        assertFalse(tracker.onBackPressed(nowMs = 5_000L))
        // Immediate follow-up after expired press DOES trigger
        assertTrue(tracker.onBackPressed(nowMs = 5_900L))
    }

    @Test
    fun homeExitConfirmationDialogFocusesNoByDefaultAndHandlesYesNo() {
        var confirmedExit = false
        var dismissed = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                HomeExitConfirmationDialog(
                    onConfirmExit = { confirmedExit = true },
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_exit_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Exit: Yes / No").assertIsDisplayed()
        composeRule.onNodeWithTag("home_exit_no_button").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithTag("home_exit_yes_button").assertIsDisplayed().assertIsNotFocused()

        // Clicking No dismisses without exiting
        composeRule.onNodeWithTag("home_exit_no_button").performClick()
        assertTrue(dismissed)
        assertFalse(confirmedExit)

        // Clicking Yes confirms exit
        composeRule.onNodeWithTag("home_exit_yes_button").performClick()
        assertTrue(confirmedExit)
    }

    // =========================================================================
    // 3. Long-Press Menu: No Pre-Selected Option, Ordered Watchlist -> Watched
    // =========================================================================

    @Test
    fun longPressMenuStartsWithNeutralFocusAndOrdersWatchlistBeforeWatched() {
        val card = EmberCard(
            key = "movie/500",
            type = "movie",
            title = "Starlight Horizon",
            year = 2025
        )
        var watchlistToggled = false
        var watchedToggled = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                GlobalWatchlistQuickActionDialog(
                    card = card,
                    isWatched = false,
                    isInWatchlist = false,
                    unifiedWatchlists = listOf(
                        UnifiedWatchlistSummary(
                            id = "wl_main",
                            cleanName = "Main Watchlist",
                            rawName = "Main Watchlist",
                            itemCount = 3,
                            source = "local"
                        )
                    ),
                    onToggleDefaultWatchlist = { watchlistToggled = true },
                    onToggleSpecificWatchlist = {},
                    onMarkWatched = { watchedToggled = true },
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()

        // Neutral focus anchor holds initial focus -> NO menu option is pre-selected/focused
        composeRule.onNodeWithTag("quick_action_neutral_focus_anchor").assertIsFocused()
        composeRule.onNodeWithTag("quick_action_toggle_watchlist").assertIsNotFocused()
        composeRule.onNodeWithTag("quick_action_mark_watched").assertIsNotFocused()

        // Exact labels and vertical order: 1st = Add to Watchlist, 2nd = Mark as watched
        val watchlistBounds = composeRule.onNodeWithTag("quick_action_toggle_watchlist").getUnclippedBoundsInRoot()
        val watchedBounds = composeRule.onNodeWithTag("quick_action_mark_watched").getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("Add to Watchlist").assertIsDisplayed()
        composeRule.onNodeWithText("Mark as watched").assertIsDisplayed()
        assertTrue(
            "Expected Add to Watchlist (${watchlistBounds.top}) above Mark as watched (${watchedBounds.top})",
            watchlistBounds.top < watchedBounds.top
        )

        // Pressing D-pad Down moves focus from neutral anchor to 1st option (Add to Watchlist)
        composeRule.onNodeWithTag("quick_action_neutral_focus_anchor").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_toggle_watchlist").assertIsFocused()

        // Clicking actions invokes callbacks
        composeRule.onNodeWithTag("quick_action_toggle_watchlist").performClick()
        assertTrue(watchlistToggled)
        composeRule.onNodeWithTag("quick_action_mark_watched").performClick()
        assertTrue(watchedToggled)
    }

    // =========================================================================
    // 4. Watch Next Auto-Play Forward Progression After Autopilot
    // =========================================================================

    @Test
    fun heatVodEpisodePayloadForcesAscendingOrderSoPlayNextAdvancesForward() {
        // Simulate source API returning episodes in DESCENDING order (S01E03..S01E01) and S02 reversed too
        val seasons = listOf(
            EmberSeason(
                number = 2,
                episodes = listOf(
                    EmberEpisode(episode = 2, title = "S2E2", airDate = "2024-02-08", heatId = "id_s2e2"),
                    EmberEpisode(episode = 1, title = "S2E1", airDate = "2024-02-01", heatId = "id_s2e1")
                )
            ),
            EmberSeason(
                number = 1,
                episodes = listOf(
                    EmberEpisode(episode = 3, title = "S1E3", airDate = "2024-01-15", heatId = "id_s1e3"),
                    EmberEpisode(episode = 2, title = "S1E2", airDate = "2024-01-08", heatId = "id_s1e2"),
                    EmberEpisode(episode = 1, title = "S1E1", airDate = "2024-01-01", heatId = "id_s1e1")
                )
            )
        )

        // Heat VOD PlayActivity treats episodeList newest-first (descending):
        // Next / Right moves to ids[index - 1] (S01E03), Previous / Left moves to ids[index + 1] (S01E01).
        val midSeasonPayload = EmberAvailability.buildHeatVodEpisodePayload(
            seasons = seasons,
            targetSeasonNumber = 1,
            targetEpisodeNumber = 2,
            todayIso = "2026-01-01"
        )
        assertNotNull(midSeasonPayload)
        val payloadMid = midSeasonPayload!!
        assertEquals("id_s1e2", payloadMid.ids[payloadMid.index])
        assertEquals("id_s1e3", payloadMid.ids[payloadMid.index - 1])
        assertEquals("id_s1e1", payloadMid.ids[payloadMid.index + 1])

        // Launching S01E03 (season finale): Next / Right (ids[index - 1]) seamlessly advances forward to S02E01!
        val finalePayload = EmberAvailability.buildHeatVodEpisodePayload(
            seasons = seasons,
            targetSeasonNumber = 1,
            targetEpisodeNumber = 3,
            todayIso = "2026-01-01"
        )
        assertNotNull(finalePayload)
        val payloadFinale = finalePayload!!
        assertEquals("id_s1e3", payloadFinale.ids[payloadFinale.index])
        assertEquals("id_s2e1", payloadFinale.ids[payloadFinale.index - 1])
        assertEquals("id_s1e2", payloadFinale.ids[payloadFinale.index + 1])
    }

    @Test
    fun resolveNextAvailableUnwatchedEpisodeNeverRegressesToPreviousEpisode() {
        val seasons = listOf(
            EmberSeason(
                number = 1,
                sources = listOf("heat_vod"),
                episodes = listOf(
                    EmberEpisode(episode = 1, title = "Ep 1", airDate = "2024-01-01", heatId = "h1"),
                    EmberEpisode(episode = 2, title = "Ep 2", airDate = "2024-01-08", heatId = "h2"),
                    EmberEpisode(episode = 3, title = "Ep 3", airDate = "2024-01-15", heatId = "h3"),
                    EmberEpisode(episode = 4, title = "Ep 4", airDate = "2024-01-22", heatId = "h4")
                )
            )
        )

        val detail = EmberTitleDetail(
            card = EmberCard(key = "show/777", type = "show", title = "Test Show"),
            apps = listOf(EmberAppAvailability(key = "heat_vod", name = "Heat VOD", quality = "1080p"))
        )

        // Even if S01E01 wasn't marked watched yet, after watching S01E02, Watch Next MUST pick S01E03 (not S01E01!)
        val nextAfterEp2 = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = seasons,
            watchedEpisodes = setOf(1 to 2),
            targetApp = EmberWatchApp.HeatVod,
            todayIso = "2026-01-01",
            afterEpisode = 1 to 2
        )
        assertNotNull(nextAfterEp2)
        assertEquals(1, nextAfterEp2!!.first.number)
        assertEquals(3, nextAfterEp2.second.episode)

        // WatchSessionTracker remembers lastCompletedEpisode for immediate resume
        WatchSessionTracker.recordCompletedEpisode("show/777", 1, 3)
        assertEquals(1 to 3, WatchSessionTracker.getLastCompletedEpisode("show/777"))
    }

    // =========================================================================
    // 5. Calendar: Watchlist Toggle, Watchlist Badges, Unconditional CAM Filter
    // =========================================================================

    @Test
    fun calendarUnconditionallyExcludesCamShowsWatchlistBadgeAndTogglesWatchlistFilter() {
        val entries = listOf(
            CalendarEntry(
                id = "ep_wl",
                mediaKey = "tv_101",
                title = "Watchlisted Series",
                mediaType = MediaType.SHOW,
                tmdbId = 101,
                seasonNumber = 1,
                episodeNumber = 4,
                episodeTitle = "Turning Point",
                airDate = "2024-10-15",
                isTracked = true
            ),
            CalendarEntry(
                id = "mov_other",
                mediaKey = "movie_202",
                title = "Unlisted Premiere",
                mediaType = MediaType.MOVIE,
                tmdbId = 202,
                airDate = "2024-10-16",
                isTracked = true // tracked in feed, NOT on any watchlist
            ),
            CalendarEntry(
                id = "mov_cam_flag",
                mediaKey = "movie_303",
                title = "Cinema Preview",
                mediaType = MediaType.MOVIE,
                tmdbId = 303,
                airDate = "2024-10-17",
                isCam = true
            ),
            CalendarEntry(
                id = "mov_cam_title",
                mediaKey = "movie_304",
                title = "Blockbuster (HDCAM Rip)",
                mediaType = MediaType.MOVIE,
                tmdbId = 304,
                airDate = "2024-10-18",
                isCam = false
            )
        )

        // Engine check: even with hideCam = false passed, CAM entries are ALWAYS excluded
        val engineFiltered = CalendarWeekEngine.filterForWeek(
            entries = entries,
            weekMonday = LocalDate.of(2024, 10, 14),
            mediaTypeFilter = "all",
            hideCam = false
        )
        assertEquals(listOf("ep_wl", "mov_other"), engineFiltered.map { it.id })

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        calendarWeekStartIso = "2024-10-14",
                        filters = EmberFilters(hideCam = false),
                        watchlistMediaKeys = setOf("tv_101"),
                        traktCalendar = entries
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = LocalDate.of(2024, 10, 16)
                )
            }
        }
        composeRule.waitForIdle()

        // No CAM filter badge in Calendar options bar & both CAM items excluded
        composeRule.onNodeWithTag("calendar_cam_filtered_badge").assertDoesNotExist()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_cam_flag").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_cam_title").fetchSemanticsNodes().size)

        // Both non-CAM items shown initially; ONLY watchlisted item shows the watchlist badge
        composeRule.onNodeWithTag("trakt_calendar_ep_wl").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_mov_other").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_watchlist_badge_ep_wl", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("calendar_watchlist_badge_mov_other", useUnmergedTree = true).fetchSemanticsNodes().size
        )

        // Toggle Watchlist chip ON -> shows ONLY watchlisted item
        composeRule.onNodeWithTag("calendar_toggle_watchlist").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_wl").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_other").fetchSemanticsNodes().size)

        // Toggle Watchlist chip OFF -> shows everything again
        composeRule.onNodeWithTag("calendar_toggle_watchlist").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_wl").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_mov_other").assertIsDisplayed()
    }

    // =========================================================================
    // 6. Streaming Services 2-Column Grid Layout
    // =========================================================================

    @Test
    fun streamingServicesPopupRendersTwoColumnGridWithSearchAndToggle() {
        val favorites = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES
        val others = listOf("Acorn TV", "BritBox", "MGM+", "Shudder", "Tubi")
        val toggled = mutableListOf<String>()

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                StreamingServicesPopupDialog(
                    favoriteServicesAlphabetical = favorites,
                    otherServicesAlphabetical = others,
                    selectedServices = listOf("Netflix"),
                    onToggleService = { toggled.add(it) },
                    onAddFavoriteService = {},
                    onRemoveFavoriteService = {},
                    onClearAll = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("streaming_services_2col_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_services_favorites_header").assertIsDisplayed()

        // First 2 favorites share the exact same row (same vertical Y, right tile strictly to the right of left tile)
        val firstSlug = StreamingServiceCatalog.slugFor(favorites[0])
        val secondSlug = StreamingServiceCatalog.slugFor(favorites[1])
        val leftBounds = composeRule.onNodeWithTag("trakt_filter_service_$firstSlug").getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("trakt_filter_service_$secondSlug").getUnclippedBoundsInRoot()

        assertEquals(leftBounds.top.value, rightBounds.top.value, 2f)
        assertTrue(
            "Expected second service tile (${rightBounds.left}) to sit in column 2 right of column 1 (${leftBounds.right})",
            rightBounds.left >= leftBounds.right
        )

        // Clicking a tile toggles it
        composeRule.onNodeWithTag("trakt_filter_service_$firstSlug").performClick()
        assertEquals(listOf(favorites[0]), toggled)

        // Search input filters cleanly to Hallmark
        composeRule.onNodeWithTag("streaming_services_search_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_services_search_input").performTextInput("Hall")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_service_hallmark").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_service_netflix").assertDoesNotExist()
    }
}
