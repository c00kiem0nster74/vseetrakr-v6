package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.ActiveWatchSession
import com.example.autopilot.WatchExitAction
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.TraktHubManager
import com.example.data.repository.WatchProgressRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.UiScalingConfig
import com.example.ui.theme.CharcoalCanvas
import com.example.ui.theme.CharcoalElevatedSurface
import com.example.ui.theme.CharcoalInteractivePill
import com.example.ui.theme.CharcoalPillBorder
import com.example.ui.theme.TextPrimaryDark
import com.example.ui.theme.TextSecondaryDark
import com.example.ui.theme.TraktViolet
import com.example.ui.theme.VSeeDarkColorScheme
import com.example.ui.theme.VSeeTrakrTheme
import com.example.ui.theme.VSeeTypography
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class CharcoalThemeHeroAndWatchTrackerRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun charcoalPaletteAndTypographyMatchStrictThreeTierSpec() {
        assertEquals(Color(0xFF10131A), CharcoalCanvas)
        assertEquals(Color(0xFF1B202B), CharcoalElevatedSurface)
        assertEquals(Color(0xFF272E3B), CharcoalInteractivePill)
        assertEquals(Color(0x2ECBD5E1), CharcoalPillBorder)
        assertEquals(Color(0xFF8B5CF6), TraktViolet)
        assertEquals(Color(0xFFF4F6FA), TextPrimaryDark)
        assertEquals(Color(0xFFA8B3C4), TextSecondaryDark)

        assertEquals(CharcoalCanvas, VSeeDarkColorScheme.background)
        assertEquals(CharcoalElevatedSurface, VSeeDarkColorScheme.surface)
        assertEquals(CharcoalInteractivePill, VSeeDarkColorScheme.surfaceVariant)
        assertEquals(CharcoalPillBorder, VSeeDarkColorScheme.outline)
        assertEquals(TraktViolet, VSeeDarkColorScheme.primary)
        assertEquals(TextPrimaryDark, VSeeDarkColorScheme.onBackground)
        assertEquals(TextSecondaryDark, VSeeDarkColorScheme.onSurfaceVariant)

        assertEquals(24.sp, VSeeTypography.headlineLarge.fontSize)
        assertEquals(FontWeight.Bold, VSeeTypography.headlineLarge.fontWeight)
        assertEquals(16.sp, VSeeTypography.titleLarge.fontSize)
        assertEquals(FontWeight.SemiBold, VSeeTypography.titleLarge.fontWeight)
        assertEquals(15.sp, VSeeTypography.titleMedium.fontSize)
        assertEquals(FontWeight.SemiBold, VSeeTypography.titleMedium.fontWeight)
        assertEquals(12.sp, VSeeTypography.labelMedium.fontSize)
        assertEquals(FontWeight.Medium, VSeeTypography.labelMedium.fontWeight)

        assertEquals(56.dp, UiScalingConfig.SIDEBAR_COLLAPSED_WIDTH_DP)
        assertTrue(UiScalingConfig.scaledLandscapeWidth(posterScale = 1.0f) >= 186.dp)
    }

    @Test
    fun homeRendersSingleRowTopBarMixedCardRatiosAndLongPressQuickActionMenu() {
        val cwCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7
        )
        val recCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            imdb = 8.6
        )
        var watchedToggledCard: EmberCard? = null
        var watchlistToggledCard: EmberCard? = null
        var heatLaunchedCard: EmberCard? = null
        var ultraLaunchedCard: EmberCard? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        filters = EmberFilters(type = null),
                        continueWatchingItems = listOf(
                            ContinueWatchingRailItem(
                                card = cwCard,
                                badgeText = "S02E03",
                                subtitle = "42% watched",
                                progressFraction = 0.42f,
                                unwatchedCount = 4,
                                lastActivityMs = 50_000L,
                                seasonNumber = 2,
                                episodeNumber = 3
                            )
                        ),
                        homeWatchlistRails = listOf(
                            EmberHomeWatchlistRail(
                                watchlistId = "trakt_watchlist",
                                name = "My Watchlist",
                                source = "trakt",
                                items = listOf(recCard),
                                isBuiltinCurated = false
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
                    onOpenTraktFilters = {},
                    onQuickMarkWatched = { watchedToggledCard = it },
                    onQuickToggleWatchlist = { watchlistToggledCard = it },
                    onQuickWatchHeatVod = { heatLaunchedCard = it },
                    onQuickWatchVodUltra = { ultraLaunchedCard = it }
                )
            }
        }

        composeRule.onNodeWithTag("ember_home_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("basic_filter_pills").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("home_pinned_active_rail_header").assertIsDisplayed()

        // Continue Watching uses 16:9 landscape card, while other rails use 2:3 vertical posters
        composeRule.onNodeWithTag("poster_card_landscape_${cwCard.key}", useUnmergedTree = true).assertIsDisplayed()

        // Long-press on Continue Watching card opens the Quick Action Menu
        composeRule.onNodeWithTag("poster_card_${cwCard.key}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_quick_actions_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Add to Watchlist").assertIsDisplayed()
        composeRule.onNodeWithText("Mark as watched").assertIsDisplayed()
        composeRule.onNodeWithText("Watch on Heat VOD").assertIsDisplayed()
        composeRule.onNodeWithText("Watch on VOD Ultra").assertIsDisplayed()

        composeRule.onNodeWithTag("quick_action_mark_watched").performClick()
        assertEquals(cwCard.key, watchedToggledCard?.key)

        // Re-open and test Heat VOD + VOD Ultra + Watchlist actions
        composeRule.onNodeWithTag("poster_card_${cwCard.key}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_toggle_watchlist").performClick()
        assertEquals(cwCard.key, watchlistToggledCard?.key)

        composeRule.onNodeWithTag("poster_card_${cwCard.key}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_watch_heat_vod").performClick()
        assertEquals(cwCard.key, heatLaunchedCard?.key)

        composeRule.onNodeWithTag("poster_card_${cwCard.key}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_watch_vod_ultra").performClick()
        assertEquals(cwCard.key, ultraLaunchedCard?.key)
    }

    @Test
    fun watchSessionTrackerComputesPercentPersistsEvery15sAndEvaluatesExitThresholds() = runBlocking {
        // Pure deterministic math checks
        assertEquals(0f, WatchSessionTracker.computePercentWatched(0L, 60), 0.0001f)
        assertEquals(0.5f, WatchSessionTracker.computePercentWatched(30L * 60_000L, 60), 0.001f)
        assertEquals(1.0f, WatchSessionTracker.computePercentWatched(90L * 60_000L, 60), 0.001f)

        assertFalse(WatchSessionTracker.shouldPersistSnapshot(nowMs = 14_999L, lastPersistAtMs = 0L))
        assertTrue(WatchSessionTracker.shouldPersistSnapshot(nowMs = 15_000L, lastPersistAtMs = 0L))

        // Exit threshold evaluation: <5% NONE, 5%..<85% PAUSE_SCROBBLE, >=85% STOP_AND_MARK_WATCHED
        assertEquals(WatchExitAction.NONE, WatchSessionTracker.evaluateExitAction(0.03f, 0.85f))
        assertEquals(WatchExitAction.PAUSE_SCROBBLE, WatchSessionTracker.evaluateExitAction(0.42f, 0.85f))
        assertEquals(WatchExitAction.STOP_AND_MARK_WATCHED, WatchSessionTracker.evaluateExitAction(0.85f, 0.85f))
        assertEquals(WatchExitAction.STOP_AND_MARK_WATCHED, WatchSessionTracker.evaluateExitAction(0.95f, 0.85f))

        // Foreground accumulation only advances while target VOD package is in front
        val baseSession = ActiveWatchSession(
            mediaKey = "movie_693134",
            cardKey = "movie/693134",
            title = "Dune: Part Two",
            isShow = false,
            tmdbId = 693134,
            traktId = 12345,
            runtimeMinutes = 100,
            targetPackage = "com.google.heatvod",
            watchedThreshold = 0.85f,
            shouldScrobbleTrakt = false,
            startedAtMs = 1_000L,
            accumulatedForegroundMs = 0L,
            lastTickAtMs = 1_000L,
            lastPersistAtMs = 1_000L
        )
        val afterForeground = WatchSessionTracker.advanceSessionTick(baseSession, nowMs = 31_000L, targetIsForeground = true)
        assertEquals(30_000L, afterForeground.accumulatedForegroundMs)
        assertTrue(afterForeground.hasEnteredTargetApp)

        val afterBackground = WatchSessionTracker.advanceSessionTick(afterForeground, nowMs = 61_000L, targetIsForeground = false)
        assertEquals(30_000L, afterBackground.accumulatedForegroundMs)

        // End-to-end Room persistence for PAUSE_SCROBBLE (42%) vs STOP_AND_MARK_WATCHED (90%)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesDataStore(ctx)
            val repo = WatchProgressRepository(
                dao = db.watchProgressDao(),
                prefs = prefs,
                appContext = null
            )

            // 42 minutes out of 100 minutes => 42% => PAUSE_SCROBBLE (partial progress saved, NOT watched)
            val partialSession = baseSession.copy(
                accumulatedForegroundMs = 42L * 60_000L,
                hasEnteredTargetApp = true
            )
            val pauseAction = WatchSessionTracker.finalizeSession(
                session = partialSession,
                reason = "unit_test_partial",
                progressRepoOverride = repo,
                traktHubOverride = null
            )
            assertEquals(WatchExitAction.PAUSE_SCROBBLE, pauseAction)
            val savedPartial = db.watchProgressDao().getMovieProgress("movie_693134")
            assertNotNull(savedPartial)
            assertFalse(savedPartial!!.isWatched)
            assertEquals(0.42f, savedPartial.progress, 0.01f)

            // 90 minutes out of 100 minutes => 90% >= 85% => STOP_AND_MARK_WATCHED (marked watched in Room)
            val completedSession = baseSession.copy(
                mediaKey = "movie_157336",
                cardKey = "movie/157336",
                title = "Interstellar",
                tmdbId = 157336,
                accumulatedForegroundMs = 90L * 60_000L,
                hasEnteredTargetApp = true
            )
            val stopAction = WatchSessionTracker.finalizeSession(
                session = completedSession,
                reason = "unit_test_complete",
                progressRepoOverride = repo,
                traktHubOverride = null
            )
            assertEquals(WatchExitAction.STOP_AND_MARK_WATCHED, stopAction)
            val savedComplete = db.watchProgressDao().getMovieProgress("movie_157336")
            assertNotNull(savedComplete)
            assertTrue(savedComplete!!.isWatched)
        } finally {
            db.close()
            WatchSessionTracker.clearSession()
        }
    }

    @Test
    fun traktPlaybackProgressParserAndContinueWatchingSorterPrioritizePartialProgress() {
        val sampleJson = """
            [
              {
                "id": 101,
                "progress": 47.5,
                "paused_at": "2026-12-01T20:15:00.000Z",
                "type": "movie",
                "movie": {
                  "title": "Arrival",
                  "year": 2016,
                  "ids": { "trakt": 5001, "tmdb": 329865, "imdb": "tt2543164" }
                }
              },
              {
                "id": 102,
                "progress": 62.0,
                "paused_at": "2026-12-02T22:00:00.000Z",
                "type": "episode",
                "episode": { "season": 2, "number": 4, "title": "Woe's Hollow" },
                "show": {
                  "title": "Severance",
                  "year": 2022,
                  "ids": { "trakt": 6002, "tmdb": 95396, "imdb": "tt11280740" }
                }
              }
            ]
        """.trimIndent()

        val parsed = TraktHubManager.parsePlaybackProgressJson(sampleJson)
        assertEquals(2, parsed.size)

        val movieItem = parsed.first { !it.isShow }
        assertEquals("Arrival", movieItem.title)
        assertEquals(329865, movieItem.tmdbId)
        assertEquals(0.475f, movieItem.progress, 0.001f)

        val epItem = parsed.first { it.isShow }
        assertEquals("Severance", epItem.title)
        assertEquals(95396, epItem.tmdbId)
        assertEquals(2, epItem.seasonNumber)
        assertEquals(4, epItem.episodeNumber)
        assertEquals("Woe's Hollow", epItem.episodeTitle)
        assertEquals(0.62f, epItem.progress, 0.001f)

        // ContinueWatchingSorter: partially watched items appear ahead of unwatched shows,
        // and completed (>=96%) movies are excluded.
        val sorted = ContinueWatchingSorter.filterAndSort(
            items = listOf(
                ContinueWatchingRailItem(
                    card = EmberCard(key = "show/1399", type = "show", title = "Game of Thrones"),
                    progressFraction = 0f,
                    unwatchedCount = 12,
                    lastActivityMs = 999_999L
                ),
                ContinueWatchingRailItem(
                    card = EmberCard(key = "movie/329865", type = "movie", title = "Arrival"),
                    progressFraction = 0.475f,
                    lastActivityMs = 500_000L
                ),
                ContinueWatchingRailItem(
                    card = EmberCard(key = "movie/999", type = "movie", title = "Finished Movie"),
                    progressFraction = 0.98f,
                    lastActivityMs = 900_000L
                )
            ),
            watchedThreshold = 0.85f
        )

        assertEquals(listOf("movie/329865", "show/1399"), sorted.map { it.card.key })
        assertEquals("Nothing Available to Continue Right Now.", ContinueWatchingSorter.EMPTY_STATE_MESSAGE)
    }
}
