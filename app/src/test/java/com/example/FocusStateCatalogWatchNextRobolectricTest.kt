package com.example

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.CachedMediaEntity
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.FullCatalogStreamingNowController
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberWatchApp
import com.example.ember.ui.CalendarWeekEngine
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.model.VodAvailabilityHelper
import com.example.model.VodTitle
import com.example.ui.components.drawSafeFocusOutline
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvFocusYellow
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.EmeraldWatched
import com.example.ui.theme.FocusBrightGreen
import com.example.ui.theme.FocusGoldDark
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-tvdpi")
class FocusStateCatalogWatchNextRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    // =========================================================================
    // 1. Focus Outline Shape, Bounds Safety & Distinct Color from Watched Green
    // =========================================================================

    @Test
    fun focusOutlineColorIsDistinctFromEmeraldWatchedAndHandlesCollapsingBoundsSafely() {
        var resolvedDarkFocus: Color? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                resolvedDarkFocus = tvFocusYellow()
                // Zero-sized, 1dp collapsing, pill, circle, and card outlines must never throw
                Box(
                    modifier = Modifier
                        .size(0.dp)
                        .tvFocusBorderOverlay(focused = true, shape = CircleShape, focusedStrokeWidth = 3.dp)
                )
                Box(
                    modifier = Modifier
                        .size(width = 0.dp, height = 24.dp)
                        .tvSelectionOutline(selected = true, shape = RoundedCornerShape(50))
                )
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .tvFocusBorderOverlay(focused = true, shape = RoundedCornerShape(14.dp), focusedStrokeWidth = 4.dp)
                )
                Canvas(modifier = Modifier.size(0.dp)) {
                    drawSafeFocusOutline(shape = CircleShape, color = FocusGoldDark, strokeWidth = 3.dp)
                }
                Canvas(modifier = Modifier.size(2.dp)) {
                    drawSafeFocusOutline(shape = RoundedCornerShape(50), color = FocusGoldDark, strokeWidth = 6.dp)
                }
                Box(
                    modifier = Modifier
                        .size(width = 80.dp, height = 36.dp)
                        .tvFocusBorderOverlay(focused = true, shape = RoundedCornerShape(50))
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(FocusBrightGreen, resolvedDarkFocus)
        assertNotEquals(EmeraldWatched, resolvedDarkFocus)
    }

    // =========================================================================
    // 2. Startup Defaults & One-Shot Exit Reset Flag
    // =========================================================================

    @Test
    fun exitResetPersistsOneShotFlagAndResetsToHomeShowsContinueWatching() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)

        // Simulate user configuring a custom default watchlist and browsing Movies
        prefs.setDefaultStartupWatchlistId("custom_sci_fi")
        prefs.setActiveMediaType(MediaType.MOVIE)

        // Normal cold start has no pending exit reset flag -> preserves configured default watchlist
        assertFalse(prefs.consumePendingCleanStartupReset())
        assertEquals("custom_sci_fi", prefs.defaultStartupWatchlistIdFlow.first())

        // Exit-dialog confirmation persists one-shot clean reset flag and resets active media type + last viewed rail
        prefs.persistCleanStartupResetForExit()
        assertEquals(MediaType.SHOW, prefs.activeMediaTypeFlow.first())
        assertEquals("continue_watching", prefs.lastViewedHomeRailIdFlow.first())

        // First cold start after Exit consumes the one-shot flag -> true
        assertTrue(prefs.consumePendingCleanStartupReset())
        // Subsequent cold start sees false (one-shot only)
        assertFalse(prefs.consumePendingCleanStartupReset())
    }

    // =========================================================================
    // 3. Full Catalog & Streaming Now (Alias Normalization, Composite Key, Budget)
    // =========================================================================

    @Test
    fun packageAliasesNormalizeAcrossHelperRoomEntityAndCompositeAvailabilityJoin() {
        // Alias normalization in VodAvailabilityHelper
        assertEquals(
            "com.google.heatvod",
            VodAvailabilityHelper.normalizePackageName("com.heat.vod")
        )
        assertEquals(
            "com.google.heatvodultra",
            VodAvailabilityHelper.normalizePackageName("com.vod.ultra")
        )

        // CachedMediaEntity normalizes legacy aliases before persisting and when reading back
        val legacyTitle = VodTitle(
            mediaKey = "tv_1399",
            title = "Game of Thrones",
            mediaType = MediaType.SHOW,
            tmdbId = 1399,
            vodApps = listOf("com.heat.vod", "com.vod.ultra")
        )
        val cachedEntity = CachedMediaEntity.fromVodTitle(legacyTitle)
        assertTrue(cachedEntity.vodAppsCsv.contains("com.google.heatvod"))
        assertTrue(cachedEntity.vodAppsCsv.contains("com.google.heatvodultra"))
        assertFalse(cachedEntity.vodAppsCsv.contains("com.heat.vod,"))

        // Composite (tmdbId, isTvShow) key prevents Movie vs Show TMDB ID collisions
        val roomRows = listOf(
            CachedMediaEntity.fromVodTitle(
                VodTitle(
                    mediaKey = "tv_500",
                    title = "Show 500",
                    mediaType = MediaType.SHOW,
                    tmdbId = 500,
                    vodApps = listOf("com.heat.vod")
                )
            )
        )
        val index = VSeeBoxCatalogCrossReferencer.buildRoomAvailabilityIndex(roomRows)
        assertTrue(index.containsKey(500 to true))
        assertFalse(index.containsKey(500 to false))
        assertTrue(index[500 to true]?.normalizedPackages?.contains("com.google.heatvod") == true)

        val pagedTmdbCards = listOf(
            EmberCard(key = "show/500", type = "show", title = "Show 500", availableOnVseeBox = false),
            EmberCard(key = "movie/500", type = "movie", title = "Movie 500", availableOnVseeBox = false),
            EmberCard(key = "show/999", type = "show", title = "Unmatched Show", availableOnVseeBox = false)
        )

        val joined = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(pagedTmdbCards, index)
        // Must NEVER drop non-streaming items from the paged list
        assertEquals(3, joined.size)
        assertTrue(joined.first { it.key == "show/500" }.availableOnVseeBox)
        assertFalse(joined.first { it.key == "movie/500" }.availableOnVseeBox)
        assertFalse(joined.first { it.key == "show/999" }.availableOnVseeBox)
    }

    @Test
    fun streamingNowAutoFillStopsOnZeroMatchPageAndCapsSessionBudget() = runBlocking {
        // Case A: Stops immediately on first zero-match page
        val zeroMatchController = FullCatalogStreamingNowController(
            maxAutoPagesPerSession = 5,
            sparseResultsThreshold = 8
        )
        val fetchCountA = AtomicInteger(0)
        val outcomeA = zeroMatchController.runBoundedAutoFill(
            initialMatchingCount = 2,
            hasMoreProvider = { true },
            fetchNextPageAndCountNewMatches = {
                val n = fetchCountA.incrementAndGet()
                if (n == 1) 1 to true else 0 to true
            }
        )
        assertEquals(2, outcomeA.pagesFetched)
        assertTrue(outcomeA.stoppedOnZeroMatchPage)
        assertFalse(outcomeA.stoppedOnSessionBudget)

        // Case B: Caps at per-session page budget (5) even if every page yields 1 match
        val budgetController = FullCatalogStreamingNowController(
            maxAutoPagesPerSession = 5,
            sparseResultsThreshold = 8
        )
        val fetchCountB = AtomicInteger(0)
        val outcomeB = budgetController.runBoundedAutoFill(
            initialMatchingCount = 0,
            hasMoreProvider = { true },
            fetchNextPageAndCountNewMatches = {
                fetchCountB.incrementAndGet()
                1 to true
            }
        )
        assertEquals(5, outcomeB.pagesFetched)
        assertEquals(5, outcomeB.totalSessionPagesUsed)
        assertTrue(outcomeB.stoppedOnSessionBudget)
        assertTrue(budgetController.isBudgetExhausted)

        // Case C: Manual recovery actions appear when results are sparse or auto-fill stopped
        assertTrue(
            FullCatalogStreamingNowController.shouldShowManualRecoveryActions(
                streamingNowOnly = true,
                visibleMatchCount = 3,
                autoStopped = true,
                hasMore = true
            )
        )
        assertFalse(
            FullCatalogStreamingNowController.shouldShowManualRecoveryActions(
                streamingNowOnly = false,
                visibleMatchCount = 3,
                autoStopped = false,
                hasMore = true
            )
        )

        // Case D: Single-flight cancellation cancels prior in-flight job
        val singleFlight = FullCatalogStreamingNowController()
        val firstJob = singleFlight.launchSingleFlightFill(
            scope = this,
            initialMatchingCount = 0,
            hasMoreProvider = { true },
            fetchNextPageAndCountNewMatches = {
                delay(500L)
                0 to true
            },
            onCompleted = {}
        )
        val secondJob = singleFlight.launchSingleFlightFill(
            scope = this,
            initialMatchingCount = 10,
            hasMoreProvider = { false },
            fetchNextPageAndCountNewMatches = { 0 to false },
            onCompleted = {}
        )
        secondJob.join()
        assertTrue(firstJob.isCancelled)
    }

    // =========================================================================
    // 4. Calendar CAM Exclusion & Watch Next Strict Forward Progression
    // =========================================================================

    @Test
    fun calendarUnconditionallyExcludesCamAndTogglesWatchlistFilter() {
        val monday = LocalDate.of(2026, 4, 20)
        val camEntry = CalendarEntry(
            id = "movie_cam",
            mediaKey = "movie/101",
            title = "New Blockbuster (HDTS CAM)",
            mediaType = MediaType.MOVIE,
            tmdbId = 101,
            airDate = "2026-04-21",
            isTracked = true,
            isCam = true
        )
        val cleanWatchlistEntry = CalendarEntry(
            id = "show_wl",
            mediaKey = "show/202",
            title = "Severance",
            mediaType = MediaType.SHOW,
            tmdbId = 202,
            seasonNumber = 2,
            episodeNumber = 5,
            airDate = "2026-04-21",
            isTracked = true,
            isCam = false
        )
        val cleanAllEntry = CalendarEntry(
            id = "show_other",
            mediaKey = "show/303",
            title = "The Bear",
            mediaType = MediaType.SHOW,
            tmdbId = 303,
            seasonNumber = 4,
            episodeNumber = 1,
            airDate = "2026-04-22",
            isTracked = false,
            isCam = false
        )

        val camShowEntry = CalendarEntry(
            id = "show_cam",
            mediaKey = "show/101",
            title = "New Series (HDTS CAM)",
            mediaType = MediaType.SHOW,
            tmdbId = 101,
            seasonNumber = 1,
            episodeNumber = 1,
            airDate = "2026-04-21",
            isTracked = true,
            isCam = true
        )

        // Even if hideCam = false is passed, CAM items are unconditionally excluded
        val allFiltered = CalendarWeekEngine.filterForWeek(
            entries = listOf(camEntry, camShowEntry, cleanWatchlistEntry, cleanAllEntry),
            weekMonday = monday,
            mediaTypeFilter = "show",
            watchlistFilterEnabled = false,
            premieresFinalesOnly = false,
            hideCam = false,
            watchlistMediaKeys = setOf("show/202", "show/101")
        )
        assertEquals(listOf("show_wl", "show_other"), allFiltered.map { it.id })

        // Watchlist toggle switches cleanly between any watchlist and all items
        val watchlistFiltered = CalendarWeekEngine.filterForWeek(
            entries = listOf(camEntry, camShowEntry, cleanWatchlistEntry, cleanAllEntry),
            weekMonday = monday,
            mediaTypeFilter = "show",
            watchlistFilterEnabled = true,
            premieresFinalesOnly = false,
            hideCam = false,
            watchlistMediaKeys = setOf("show/202", "show/101")
        )
        assertEquals(listOf("show_wl"), watchlistFiltered.map { it.id })
    }

    @Test
    fun watchNextSortsDeterministicallyAdvancesStrictlyAfterAnchorAndNeverWrapsBackward() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = WatchProgressRepository(db.watchProgressDao(), UserPreferencesDataStore(context))

            // Unsorted input episodes where S01E01 was skipped, S01E02 & S02E01 are watched,
            // and S02E02 is the last available episode.
            val unsortedEpisodes = listOf(
                EpisodeWatchProgressEntity(
                    episodeKey = "show/77_s2_e2",
                    showMediaKey = "show/77",
                    showTmdbId = 77,
                    seasonNumber = 2,
                    episodeNumber = 2,
                    title = "S2 Finale",
                    airDate = "2025-01-15",
                    isWatched = false
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/77_s1_e1",
                    showMediaKey = "show/77",
                    showTmdbId = 77,
                    seasonNumber = 1,
                    episodeNumber = 1,
                    title = "Skipped Pilot",
                    airDate = "2024-01-01",
                    isWatched = false
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/77_s2_e1",
                    showMediaKey = "show/77",
                    showTmdbId = 77,
                    seasonNumber = 2,
                    episodeNumber = 1,
                    title = "S2 Premiere",
                    airDate = "2025-01-08",
                    isWatched = true,
                    lastWatchedAtMs = 5_000L
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/77_s1_e2",
                    showMediaKey = "show/77",
                    showTmdbId = 77,
                    seasonNumber = 1,
                    episodeNumber = 2,
                    title = "Episode 2",
                    airDate = "2024-01-08",
                    isWatched = true,
                    lastWatchedAtMs = 1_000L
                )
            )

            // Strictly after S02E01 -> resolves S02E02 (NOT S01E01!)
            val nextAfterS2E1 = repo.resolveNextEpisode(unsortedEpisodes, todayIso = "2026-04-21")
            assertNotNull(nextAfterS2E1)
            assertEquals(2, nextAfterS2E1?.seasonNumber)
            assertEquals(2, nextAfterS2E1?.episodeNumber)

            // Once S02E02 is also watched (even though S01E01 is still unwatched),
            // Watch Next MUST return null and NEVER wrap back to earlier S01E01!
            val caughtUpEpisodes = unsortedEpisodes.map { ep ->
                if (ep.seasonNumber == 2 && ep.episodeNumber == 2) {
                    ep.copy(isWatched = true, lastWatchedAtMs = 9_000L)
                } else {
                    ep
                }
            }
            val nextAfterFinale = repo.resolveNextEpisode(caughtUpEpisodes, todayIso = "2026-04-21")
            assertNull(nextAfterFinale)

            // EmberAvailability.resolveNextAvailableUnwatchedEpisode after Autopilot launch of S01E02
            val seasons = listOf(
                EmberSeason(
                    number = 2,
                    sources = listOf("heat_vod"),
                    episodes = listOf(
                        EmberEpisode(episode = 1, title = "S2E1", airDate = "2025-01-01", heatId = "h_s2e1")
                    )
                ),
                EmberSeason(
                    number = 1,
                    sources = listOf("heat_vod"),
                    episodes = listOf(
                        EmberEpisode(episode = 3, title = "S1E3", airDate = "2024-01-15", heatId = "h_s1e3"),
                        EmberEpisode(episode = 1, title = "S1E1", airDate = "2024-01-01", heatId = "h_s1e1"),
                        EmberEpisode(episode = 2, title = "S1E2", airDate = "2024-01-08", heatId = "h_s1e2")
                    )
                )
            )
            val detail = EmberTitleDetail(
                card = EmberCard(key = "show/77", type = "show", title = "Test Show"),
                apps = listOf(EmberAppAvailability(key = "heat_vod", name = "Heat VOD", quality = "HD"))
            )

            // After completing S01E02 via Autopilot, must pick S01E03 (never S01E01 or stale S01E02)
            val resolvedNext = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = seasons,
                watchedEpisodes = setOf(1 to 2),
                targetApp = EmberWatchApp.HeatVod,
                todayIso = "2026-04-21",
                afterEpisode = 1 to 2
            )
            assertNotNull(resolvedNext)
            assertEquals(1, resolvedNext?.first?.number)
            assertEquals(3, resolvedNext?.second?.episode)

            // After completing S02E01 (the final available episode), must return null (no wrap-back to S01E01)
            val resolvedCaughtUp = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = seasons,
                watchedEpisodes = setOf(1 to 2, 1 to 3, 2 to 1),
                targetApp = EmberWatchApp.HeatVod,
                todayIso = "2026-04-21",
                afterEpisode = 2 to 1
            )
            assertNull(resolvedCaughtUp)

            // WatchSessionTracker remembers last completed episode per show key
            WatchSessionTracker.recordCompletedEpisode("show/77", 1, 2)
            assertEquals(1 to 2, WatchSessionTracker.getLastCompletedEpisode("show/77"))
        } finally {
            db.close()
        }
    }
}
