package com.example

import android.view.accessibility.AccessibilityEvent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.auth.EntitlementEvaluator
import com.example.auth.EntitlementManager
import com.example.auth.GlobalAppConfig
import com.example.auth.UserEntitlements
import com.example.autopilot.ActiveWatchSession
import com.example.autopilot.AutopilotController
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.VSeeAutopilotService
import com.example.autopilot.WatchExitAction
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.NewlyAvailableValidator
import com.example.data.repository.WatchProgressRepository
import com.example.ember.CamFilterMode
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.WatchedFilterMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackendUpgradeAndEntitlementsRobolectricTest {

    private lateinit var appContext: android.content.Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        WatchSessionTracker.clearSession()
    }

    @After
    fun tearDown() {
        WatchSessionTracker.clearSession()
    }

    @Test
    fun watchSessionTracker_defaultsPercentFormulaAndPauseStopPersistence() = runBlocking {
        // Default runtimes: 45 min TV episode, 100 min movie
        assertEquals(45, WatchSessionTracker.resolveRuntimeMinutes(null, isShow = true))
        assertEquals(45, WatchSessionTracker.resolveRuntimeMinutes(0, isShow = true))
        assertEquals(100, WatchSessionTracker.resolveRuntimeMinutes(null, isShow = false))
        assertEquals(100, WatchSessionTracker.resolveRuntimeMinutes(-5, isShow = false))
        assertEquals(128, WatchSessionTracker.resolveRuntimeMinutes(128, isShow = false))

        // Exact percentage math: 27 minutes of 100-minute movie = 27.0%
        val pct27 = WatchSessionTracker.computePercentWatchedDouble(
            activeForegroundMs = 27L * 60_000L,
            runtimeMinutes = 100
        )
        assertEquals(27.0, pct27, 0.001)

        val db = Room.inMemoryDatabaseBuilder(appContext, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesDataStore(appContext)
            val repo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs, appContext = null)

            // Movie with default 100m runtime exiting at 40% (< 85%) -> PAUSE_SCROBBLE
            val partialMovieSession = ActiveWatchSession(
                mediaKey = "movie_101",
                cardKey = "movie/101",
                title = "Dune: Part Two",
                isShow = false,
                tmdbId = 101,
                traktId = 201,
                imdbId = "tt15239678",
                runtimeMinutes = WatchSessionTracker.resolveRuntimeMinutes(null, isShow = false),
                targetPackage = HeatVodLauncher.HEAT_VOD,
                watchedThreshold = 0.85f,
                shouldScrobbleTrakt = false,
                accumulatedForegroundMs = 40L * 60_000L,
                hasEnteredTargetApp = true
            )
            val pausedOutcome = WatchSessionTracker.finalizeSession(
                session = partialMovieSession,
                reason = "unit_test_partial",
                progressRepoOverride = repo,
                traktHubOverride = null
            )
            assertEquals(WatchExitAction.PAUSE_SCROBBLE, pausedOutcome)

            val storedMovie = db.watchProgressDao().getMovieProgress("movie_101")
            assertNotNull(storedMovie)
            assertEquals(0.40f, storedMovie!!.progress, 0.01f)
            assertFalse(storedMovie.isWatched)

            // TV episode with default 45m runtime reaching ~91.1% (>= 85%) -> STOP_AND_MARK_WATCHED
            val completedEpSession = ActiveWatchSession(
                mediaKey = "tv_94997",
                cardKey = "show/94997",
                title = "House of the Dragon",
                isShow = true,
                tmdbId = 94997,
                traktId = 158947,
                seasonNumber = 2,
                episodeNumber = 4,
                episodeTitle = "The Red Dragon and the Gold",
                runtimeMinutes = WatchSessionTracker.resolveRuntimeMinutes(null, isShow = true),
                targetPackage = HeatVodLauncher.VOD_ULTRA,
                watchedThreshold = 0.85f,
                shouldScrobbleTrakt = false,
                accumulatedForegroundMs = 41L * 60_000L,
                hasEnteredTargetApp = true
            )
            val stopOutcome = WatchSessionTracker.finalizeSession(
                session = completedEpSession,
                reason = "unit_test_complete",
                progressRepoOverride = repo,
                traktHubOverride = null
            )
            assertEquals(WatchExitAction.STOP_AND_MARK_WATCHED, stopOutcome)

            val storedEp = db.watchProgressDao().getEpisode(
                com.example.data.local.EpisodeWatchProgressEntity.buildKey("tv_94997", 2, 4)
            )
            assertNotNull(storedEp)
            assertTrue(storedEp!!.isWatched)
        } finally {
            db.close()
        }
    }

    @Test
    fun continueWatchingSorter_enforcesFiveToNinetyFivePointNinePartialFirstThenShows() {
        val partialMovie = ContinueWatchingRailItem(
            card = EmberCard(key = "movie/1", type = "movie", title = "Inception"),
            badgeText = "42%",
            subtitle = "Resume movie",
            progressFraction = 0.42f,
            lastActivityMs = 1_000L
        )
        val tinyProgressMovie = ContinueWatchingRailItem(
            card = EmberCard(key = "movie/2", type = "movie", title = "Just Started"),
            badgeText = "3%",
            subtitle = "Resume movie",
            progressFraction = 0.03f, // < 5% should NOT qualify as partial movie
            lastActivityMs = 5_000L
        )
        val partialEpisode = ContinueWatchingRailItem(
            card = EmberCard(key = "show/10", type = "show", title = "Severance"),
            badgeText = "S02E03",
            subtitle = "55% watched",
            progressFraction = 0.55f,
            lastActivityMs = 2_000L,
            seasonNumber = 2,
            episodeNumber = 3
        )
        val nextUpShowRecent = ContinueWatchingRailItem(
            card = EmberCard(key = "show/20", type = "show", title = "The Bear"),
            badgeText = "S03E02",
            subtitle = "4 left",
            progressFraction = 0f,
            unwatchedCount = 4,
            lastActivityMs = 9_000L,
            seasonNumber = 3,
            episodeNumber = 2
        )
        val nextUpShowOlder = ContinueWatchingRailItem(
            card = EmberCard(key = "show/30", type = "show", title = "Andor"),
            badgeText = "S02E01",
            subtitle = "8 left",
            progressFraction = 0f,
            unwatchedCount = 8,
            lastActivityMs = 3_000L,
            seasonNumber = 2,
            episodeNumber = 1
        )

        val sorted = ContinueWatchingSorter.filterAndSort(
            items = listOf(nextUpShowOlder, tinyProgressMovie, nextUpShowRecent, partialMovie, partialEpisode),
            watchedThreshold = 0.85f
        )

        // Bucket 1: partial episode (newer) & partial movie first; next-up shows by lastActivityMs desc
        assertEquals(
            listOf("show/10", "movie/1", "show/20", "show/30"),
            sorted.map { it.card.key }
        )
        assertFalse(ContinueWatchingSorter.isPartiallyWatched(tinyProgressMovie, watchedThreshold = 0.85f))
    }

    @Test
    fun camFilterMode_availabilityAndNewlyAvailableStrictWindow() {
        val camCard = EmberCard(
            key = "movie/501",
            type = "movie",
            title = "Blockbuster (HDCAM)",
            quality = "CAM",
            isCam = true,
            availableOnVseeBox = true,
            catalogStatus = "Streaming Now"
        )
        val hdCard = EmberCard(
            key = "movie/502",
            type = "movie",
            title = "Clean 4K Movie",
            quality = "4K",
            isCam = false,
            availableOnVseeBox = true,
            catalogStatus = "Streaming Now"
        )
        val comingSoonCard = EmberCard(
            key = "movie/503",
            type = "movie",
            title = "Upcoming Sci-Fi",
            isCam = false,
            availableOnVseeBox = false,
            catalogStatus = "Coming Soon"
        )

        val allCards = listOf(camCard, hdCard, comingSoonCard)

        // CAM 3-way filter
        assertEquals(
            3,
            EmberCardFilterEngine.filterAndSort(
                allCards,
                filters = EmberFilters(type = null).withCamFilter(CamFilterMode.SHOW_ALL)
            ).size
        )
        assertEquals(
            listOf("movie/502", "movie/503"),
            EmberCardFilterEngine.filterAndSort(
                allCards,
                filters = EmberFilters(type = null).withCamFilter(CamFilterMode.HIDE_CAM)
            ).map { it.key }
        )
        assertEquals(
            listOf("movie/501"),
            EmberCardFilterEngine.filterAndSort(
                allCards,
                filters = EmberFilters(type = null).withCamFilter(CamFilterMode.CAM_ONLY)
            ).map { it.key }
        )

        // Discover pipeline also honors CAM_ONLY and HIDE_CAM
        val discoverItems = allCards.map { CuratedDiscoverItem(card = it, isCam = it.isCam) }
        assertEquals(
            1,
            EmberCardFilterEngine.filterDiscoverItems(
                discoverItems,
                filters = EmberFilters(type = null).withCamFilter(CamFilterMode.CAM_ONLY)
            ).size
        )

        // Watched 3-way filter
        val watchedKeys = setOf("movie_502")
        assertEquals(
            listOf("movie/502"),
            EmberCardFilterEngine.filterAndSort(
                allCards,
                filters = EmberFilters(type = null).withWatchedFilter(WatchedFilterMode.SHOW_ONLY_WATCHED),
                watchedKeys = watchedKeys
            ).map { it.key }
        )

        // Newly Available strict 14-day added & 30-day release window
        val todayIso = "2026-12-05"
        assertTrue(
            NewlyAvailableValidator.isCardEligibleForNewlyAvailable(
                card = EmberCard(
                    key = "movie/601",
                    type = "movie",
                    title = "Fresh Release",
                    releaseDate = "2026-11-25",
                    addedAt = "2026-12-01"
                ),
                todayIso = todayIso
            )
        )
        assertFalse(
            NewlyAvailableValidator.isCardEligibleForNewlyAvailable(
                card = EmberCard(
                    key = "movie/602",
                    type = "movie",
                    title = "Old Release Readded",
                    releaseDate = "2026-10-15", // > 30 days ago
                    addedAt = "2026-12-01"
                ),
                todayIso = todayIso
            )
        )
        assertFalse(
            NewlyAvailableValidator.isCardEligibleForNewlyAvailable(
                card = EmberCard(
                    key = "movie/603",
                    type = "movie",
                    title = "Stale Catalog Add",
                    releaseDate = "2026-11-25",
                    addedAt = "2026-11-10" // > 14 days ago
                ),
                todayIso = todayIso
            )
        )
    }

    @Test
    fun autopilotService_throttlesNoisyPlaybackEventsTo500msAndIsStandalone() {
        // During active VOD playback with no autopilot job/tune, noisy events <500ms are throttled
        assertTrue(
            VSeeAutopilotService.shouldThrottlePlaybackEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isPlaybackActive = true,
                hasActiveAutopilotJob = false,
                hasActiveLiveTune = false,
                nowElapsedMs = 1_250L,
                lastPlaybackEventMs = 1_000L
            )
        )
        // Once >= 500ms elapsed, event passes
        assertFalse(
            VSeeAutopilotService.shouldThrottlePlaybackEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isPlaybackActive = true,
                hasActiveAutopilotJob = false,
                hasActiveLiveTune = false,
                nowElapsedMs = 1_500L,
                lastPlaybackEventMs = 1_000L
            )
        )
        // Window state changes are never throttled so foreground exit is detected immediately
        assertFalse(
            VSeeAutopilotService.shouldThrottlePlaybackEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                isPlaybackActive = true,
                hasActiveAutopilotJob = false,
                hasActiveLiveTune = false,
                nowElapsedMs = 1_050L,
                lastPlaybackEventMs = 1_000L
            )
        )
        // Active autopilot navigation jobs are never throttled
        assertFalse(
            VSeeAutopilotService.shouldThrottlePlaybackEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                isPlaybackActive = true,
                hasActiveAutopilotJob = true,
                hasActiveLiveTune = false,
                nowElapsedMs = 1_050L,
                lastPlaybackEventMs = 1_000L
            )
        )
        // Standalone check for optional app.ember.tv returns false silently when absent
        assertFalse(AutopilotController.isWatchOnVseeBoxInstalled(appContext))
    }

    @Test
    fun entitlementManager_zeroPaywallDefaultsAndTierRulesAndDataStoreCache() = runBlocking {
        // Default entitlements unlock everything with zero paywalls
        val defaults = UserEntitlements()
        assertEquals("founder", defaults.tier)
        assertEquals("active", defaults.status)
        assertTrue(defaults.betaAccess)
        assertFalse(defaults.enforceTiers)
        assertFalse(defaults.inviteOnly)
        assertEquals(1, defaults.minVersionCode)
        assertNull(defaults.bannerMessage)
        assertTrue(defaults.allFeaturesUnlocked)
        assertTrue(defaults.isFeatureUnlocked("any_feature"))

        // When enforceTiers == false, even free tier unlocks everything
        assertTrue(
            EntitlementEvaluator.areAllFeaturesUnlocked(
                tier = "free",
                status = "active",
                enforceTiers = false
            )
        )

        // When enforceTiers == true, founder/pro/vip unlock everything while free is gated
        assertTrue(EntitlementEvaluator.areAllFeaturesUnlocked(tier = "founder", status = "active", enforceTiers = true))
        assertTrue(EntitlementEvaluator.areAllFeaturesUnlocked(tier = "pro", status = "active", enforceTiers = true))
        assertTrue(EntitlementEvaluator.areAllFeaturesUnlocked(tier = "vip", status = "active", enforceTiers = true))
        assertFalse(EntitlementEvaluator.areAllFeaturesUnlocked(tier = "free", status = "active", enforceTiers = true))
        assertFalse(EntitlementEvaluator.areAllFeaturesUnlocked(tier = "founder", status = "suspended", enforceTiers = true))

        // DataStore caching of GlobalAppConfig round-trips cleanly
        val prefs = UserPreferencesDataStore(appContext)
        val manager = EntitlementManager(context = appContext, prefs = prefs, repoProvider = { null })
        val sampleConfig = GlobalAppConfig(
            inviteOnly = false,
            minVersionCode = 12,
            bannerMessage = "Maintenance Sunday",
            enforceTiers = false
        )
        manager.applyGlobalAppConfig(sampleConfig)
        val reloaded = prefs.getGlobalAppConfig()
        assertEquals(sampleConfig, reloaded)
        assertEquals(12, manager.entitlements.value.minVersionCode)
        assertEquals("Maintenance Sunday", manager.entitlements.value.bannerMessage)
        assertTrue(manager.entitlements.value.allFeaturesUnlocked)
    }
}
