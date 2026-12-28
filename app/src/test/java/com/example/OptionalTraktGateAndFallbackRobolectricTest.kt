package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.WatchExitAction
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.CachedMediaEntity
import com.example.data.local.PendingScrobbleEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktWriteStatus
import com.example.data.repository.FullCatalogStreamingNowController
import com.example.data.repository.TraktListSyncRepository
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberTraktScreen
import com.example.autopilot.HeatVodLauncher
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.model.VodAvailabilityHelper
import com.example.model.VodTitle
import com.example.ui.theme.VSeeTrakrTheme
import com.example.data.repository.MetadataRepository
import com.example.ember.AutoRefreshThrottle
import com.example.ember.ContinueWatchingRailItem
import com.example.worker.OfflineSyncWorker
import com.example.worker.WatchCompletionWorker
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class OptionalTraktGateAndFallbackRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createInMemoryDb(context: Context): VSeeTrakrDatabase =
        Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    private fun jsonResponse(request: okhttp3.Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun coldStartDefaultsAndOneShotExitResetGuardrails(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        // Zero-lock default: traktSyncEnabled == false and isTraktActive == false
        assertFalse(prefs.isTraktSyncEnabled())
        assertFalse(prefs.isTraktActive())
        assertFalse(EmberUiState().isTraktActive)
        assertFalse(UserPreferencesDataStore.isTraktActive(syncEnabled = false, accessToken = "tok"))
        assertFalse(UserPreferencesDataStore.isTraktActive(syncEnabled = true, accessToken = ""))
        assertFalse(UserPreferencesDataStore.isTraktActive(syncEnabled = true, accessToken = null))
        assertTrue(UserPreferencesDataStore.isTraktActive(syncEnabled = true, accessToken = "tok_live"))

        // Normal cold start preserves default startup watchlist / Shows behavior (no one-shot reset pending)
        prefs.setDefaultStartupWatchlistId("custom_list_1")
        assertFalse(prefs.consumePendingCleanStartupReset())
        assertEquals("custom_list_1", prefs.defaultStartupWatchlistIdFlow.first())

        // Exit dialog persists a one-shot clean startup reset consumed once on next cold start
        prefs.persistCleanStartupResetForExit()
        assertEquals(MediaType.SHOW, prefs.activeMediaTypeFlow.first())
        assertTrue(prefs.consumePendingCleanStartupReset())
        assertFalse(prefs.consumePendingCleanStartupReset())
    }

    @Test
    fun traktOffBlocksAllOAuthAndApiCallsAndSkipsTraktOutboxRows(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        val db = createInMemoryDb(context)

        try {
            // Case A: Saved tokens with traktSyncEnabled == false -> ZERO HTTP calls
            prefs.saveTraktTokens("expired_tok", "refresh_tok_1", expiresAtSec = 1L)
            prefs.setTraktSyncEnabled(false)

            val httpCount = AtomicInteger(0)
            val countingClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    httpCount.incrementAndGet()
                    jsonResponse(chain.request(), 200, "[]")
                })
                .build()

            val auth = TraktAuthManager(
                prefs = prefs,
                client = countingClient,
                clientIdProvider = { "test_client_id" }
            )
            val hub = TraktHubManager(
                authManager = auth,
                client = countingClient,
                requestPacingMs = 0L
            )
            val watchRepo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs)
            val listSyncRepo = TraktListSyncRepository(
                watchlistDao = db.syncedWatchlistDao(),
                watchProgressRepo = watchRepo,
                traktHub = hub
            )

            assertFalse(auth.isTraktActive())
            assertNull(auth.getValidAccessToken(forceRefresh = true))
            assertEquals(TraktWriteStatus.SKIPPED_INACTIVE, hub.sendScrobbleDetailed("start", true, 10, 20, 1, 1, 5.0))
            assertEquals(TraktWriteStatus.SKIPPED_INACTIVE, hub.markAsWatchedDetailed(false, 10, 20))
            assertFalse(hub.removeFromHistory(false, 10, 20))
            assertFalse(hub.addToWatchlist(false, 10, 20))
            assertTrue(hub.fetchPlaybackProgress().isEmpty())
            assertTrue(hub.fetchCalendarWeek("2026-06-15").isEmpty())
            assertTrue(hub.fetchWatchlistMedia().isEmpty())
            assertTrue(hub.fetchCustomListsWithItems().isEmpty())
            assertTrue(hub.fetchPopularMovies().isEmpty())
            assertEquals(0, hub.resolveTraktIdFromTmdb(true, 1399))
            assertEquals(0, listSyncRepo.pullTraktListsIntoLocalAndCloud().listsSynced)
            assertEquals("Expected zero Trakt HTTP calls while traktSyncEnabled == false", 0, httpCount.get())

            // Case B: traktSyncEnabled == true BUT accessToken is blank (only refreshToken present) -> STILL inactive, ZERO refresh HTTP calls
            prefs.setTraktSyncEnabled(true)
            prefs.saveTraktTokens(accessToken = "", refreshToken = "refresh_only_token", expiresAtSec = 1L)
            assertFalse(prefs.isTraktActive())
            assertNull(auth.getValidAccessToken(forceRefresh = true))
            assertEquals(TraktWriteStatus.SKIPPED_INACTIVE, hub.sendScrobbleDetailed("stop", false, 10, 20, null, null, 95.0))
            assertEquals("Expected zero Trakt HTTP calls when accessToken is blank", 0, httpCount.get())

            // Outbox hygiene when !isTraktActive: skip TARGET_TRAKT, downgrade TARGET_BOTH -> TARGET_FIRESTORE
            val skippedId = db.pendingScrobbleDao().enqueueIfEligible(
                op = PendingScrobbleEntity(
                    target = PendingScrobbleEntity.TARGET_TRAKT,
                    opType = PendingScrobbleEntity.OP_SCROBBLE,
                    canonicalKey = "tv_1399_s1_e1",
                    payloadJson = """{"action":"stop"}"""
                ),
                isTraktActive = false
            )
            assertEquals(-1L, skippedId)

            db.pendingScrobbleDao().enqueueIfEligible(
                op = PendingScrobbleEntity(
                    target = PendingScrobbleEntity.TARGET_BOTH,
                    opType = PendingScrobbleEntity.OP_PROGRESS,
                    canonicalKey = "movie_550",
                    payloadJson = """{"progressPct":50}"""
                ),
                isTraktActive = false
            )
            val pending = db.pendingScrobbleDao().getPendingOps()
            assertEquals(1, pending.size)
            assertEquals(PendingScrobbleEntity.TARGET_FIRESTORE, pending.first().target)
        } finally {
            db.close()
        }
    }

    @Test
    fun traktOffLocalWatchlistsMarkWatchedStreamingNowAndCompletionTimerWork(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        val db = createInMemoryDb(context)

        try {
            val watchRepo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs)

            // 1. Local Room watchlist persistence without Trakt
            db.syncedWatchlistDao().upsertWatchlist(
                SyncedWatchlistEntity(
                    watchlistId = "local_favorites",
                    name = "My Favorites",
                    source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                    showOnHome = true,
                    itemCount = 1
                )
            )
            db.syncedWatchlistDao().upsertWatchlistItems(
                listOf(
                    SyncedWatchlistItemEntity(
                        entryKey = SyncedWatchlistItemEntity.buildKey("local_favorites", "tv_1399"),
                        watchlistId = "local_favorites",
                        mediaKey = "tv_1399",
                        mediaType = "show",
                        title = "Game of Thrones",
                        tmdbId = 1399
                    )
                )
            )
            assertEquals(1, db.syncedWatchlistDao().getWatchlistItems("local_favorites").size)

            // 2. Mark as Watched & Up Next locally in Room without Trakt
            watchRepo.toggleEpisodeWatched(
                showMediaKey = "tv_1399",
                seasonNumber = 1,
                episodeNumber = 1,
                watched = true,
                showTmdbId = 1399,
                title = "Winter Is Coming",
                airDate = "2011-04-17",
                enqueueSync = false
            )
            watchRepo.setMovieWatched(
                mediaKey = "movie_550",
                watched = true,
                tmdbId = 550,
                title = "Fight Club"
            )
            assertTrue(db.watchProgressDao().getShowEpisodes("tv_1399").first().isWatched)
            assertTrue(db.watchProgressDao().getMovieProgress("movie_550")?.isWatched == true)

            // 3. Streaming Now composite (tmdbId, isTvShow) join & package alias normalization
            assertEquals(HeatVodLauncher.HEAT_VOD, VodAvailabilityHelper.normalizePackageName("com.heat.vod"))
            assertEquals(HeatVodLauncher.VOD_ULTRA, VodAvailabilityHelper.normalizePackageName("com.vod.ultra"))
            val showCard = EmberCard(key = "show/100", type = "show", title = "Collision Show", availableOnVseeBox = false)
            val movieCard = EmberCard(key = "movie/100", type = "movie", title = "Collision Movie", availableOnVseeBox = false)
            val cachedShow = CachedMediaEntity.fromVodTitle(
                VodTitle(
                    mediaKey = "tv_100",
                    title = "Collision Show",
                    mediaType = MediaType.SHOW,
                    tmdbId = 100,
                    vodApps = listOf("com.heat.vod")
                )
            )
            val index = VSeeBoxCatalogCrossReferencer.buildRoomAvailabilityIndex(listOf(cachedShow))
            val joined = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(
                cards = listOf(showCard, movieCard),
                availabilityIndex = index
            )
            val streamingOnly = joined.filter { it.availableOnVseeBox }
            assertEquals(1, streamingOnly.size)
            assertEquals("show/100", streamingOnly.first().key)
            assertTrue(streamingOnly.first().availableOnVseeBox)

            // 4. Elapsed-time completion timer & WatchSessionTracker finalize to Room with Trakt OFF
            assertEquals(
                (60 * 60 * 1000L * 0.85).toLong(),
                WatchCompletionWorker.calculateAutoWatchDelayMs(runtimeMinutes = 60, thresholdFraction = 0.85)
            )
            val session = com.example.autopilot.ActiveWatchSession(
                mediaKey = "movie_777",
                cardKey = "movie/777",
                title = "Offline Movie",
                isShow = false,
                tmdbId = 777,
                traktId = 0,
                runtimeMinutes = 100,
                targetPackage = HeatVodLauncher.HEAT_VOD,
                watchedThreshold = 0.85f,
                shouldScrobbleTrakt = false,
                startedAtMs = 0L,
                accumulatedForegroundMs = 90L * 60_000L,
                lastTickAtMs = 90L * 60_000L,
                lastPersistAtMs = 0L,
                hasEnteredTargetApp = true
            )
            val exitAction = WatchSessionTracker.finalizeSession(
                session = session,
                reason = "test_offline_completion",
                progressRepoOverride = watchRepo,
                traktHubOverride = null,
                contextOverride = context
            )
            assertEquals(WatchExitAction.STOP_AND_MARK_WATCHED, exitAction)
            assertTrue(db.watchProgressDao().getMovieProgress("movie_777")?.isWatched == true)
        } finally {
            db.close()
        }
    }

    @Test
    fun traktOnHandles200_201_204_409_RetryBackoff_VipPacing_DeduplicationAndNonDestructivePull(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        val db = createInMemoryDb(context)

        try {
            prefs.saveTraktTokens(
                accessToken = "live_access_token",
                refreshToken = "live_refresh_token",
                expiresAtSec = (System.currentTimeMillis() / 1000L) + 7200L
            )
            prefs.setTraktSyncEnabled(true)
            assertTrue(prefs.isTraktActive())

            // 1. Outbox deduplication by canonicalKey when isTraktActive == true
            db.pendingScrobbleDao().enqueueIfEligible(
                op = PendingScrobbleEntity(
                    target = PendingScrobbleEntity.TARGET_TRAKT,
                    opType = PendingScrobbleEntity.OP_SCROBBLE,
                    canonicalKey = "tv_1399_s1_e2",
                    payloadJson = """{"action":"pause","progress":35}"""
                ),
                isTraktActive = true
            )
            db.pendingScrobbleDao().enqueueIfEligible(
                op = PendingScrobbleEntity(
                    target = PendingScrobbleEntity.TARGET_TRAKT,
                    opType = PendingScrobbleEntity.OP_SCROBBLE,
                    canonicalKey = "tv_1399_s1_e2",
                    payloadJson = """{"action":"stop","progress":95}"""
                ),
                isTraktActive = true
            )
            val deduped = db.pendingScrobbleDao().getPendingOps()
            assertEquals(1, deduped.size)
            assertTrue(deduped.first().payloadJson.contains("95"))

            // 2. HTTP 200 / 201 / 204 / 409 complete; 429 & 5xx & IOException retry with backoff
            val scriptedResults = ArrayDeque<Any>(
                listOf(
                    200,
                    201,
                    204,
                    409,
                    429,
                    503,
                    201,
                    IOException("transient timeout"),
                    500,
                    502
                )
            )
            val attemptCounter = AtomicInteger(0)
            val mockClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    attemptCounter.incrementAndGet()
                    when (val next = scriptedResults.removeFirst()) {
                        is IOException -> throw next
                        is Int -> jsonResponse(chain.request(), next, "{}")
                        else -> jsonResponse(chain.request(), 200, "{}")
                    }
                })
                .build()

            val auth = TraktAuthManager(prefs = prefs, client = mockClient, clientIdProvider = { "cid" })
            val hub = TraktHubManager(
                authManager = auth,
                client = mockClient,
                requestPacingMs = 0L,
                initialRetryBackoffMs = 5L,
                maxWriteRetries = 3
            )

            assertEquals(TraktWriteStatus.COMPLETE, hub.sendScrobbleDetailed("start", false, 1, 10, null, null, 5.0))
            assertEquals(TraktWriteStatus.COMPLETE, hub.sendScrobbleDetailed("pause", false, 1, 10, null, null, 40.0))
            assertEquals(TraktWriteStatus.COMPLETE, hub.sendScrobbleDetailed("stop", false, 1, 10, null, null, 90.0))
            assertEquals(TraktWriteStatus.COMPLETE, hub.sendScrobbleDetailed("stop", false, 1, 10, null, null, 95.0))
            // 429 -> 503 -> 201 succeeds on 3rd attempt
            assertEquals(TraktWriteStatus.COMPLETE, hub.markAsWatchedDetailed(false, 1, 10))
            // IOException -> 500 -> 502 exhausts 3 attempts -> RETRYABLE_FAILURE
            assertEquals(TraktWriteStatus.RETRYABLE_FAILURE, hub.markAsWatchedDetailed(false, 1, 10))
            assertEquals(10, attemptCounter.get())

            // 3. Pacing respected when non-VIP and bypassed when VIP is explicitly active
            val pacingClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain -> jsonResponse(chain.request(), 201, "{}") })
                .build()
            val pacedHub = TraktHubManager(
                authManager = TraktAuthManager(prefs = prefs, client = pacingClient, clientIdProvider = { "cid" }),
                client = pacingClient,
                requestPacingMs = 120L,
                initialRetryBackoffMs = 5L
            )
            val nonVipStart = System.currentTimeMillis()
            pacedHub.sendScrobbleDetailed("pause", false, 1, 10, null, null, 20.0)
            pacedHub.sendScrobbleDetailed("pause", false, 1, 10, null, null, 40.0)
            val nonVipElapsed = System.currentTimeMillis() - nonVipStart
            assertTrue("Expected non-VIP POST pacing >= 90ms, got ${nonVipElapsed}ms", nonVipElapsed >= 90L)

            pacedHub.setVipActive(true)
            val vipStart = System.currentTimeMillis()
            pacedHub.sendScrobbleDetailed("pause", false, 1, 10, null, null, 60.0)
            pacedHub.sendScrobbleDetailed("pause", false, 1, 10, null, null, 80.0)
            val vipElapsed = System.currentTimeMillis() - vipStart
            assertTrue("Expected VIP POST pacing bypass (< 100ms), got ${vipElapsed}ms", vipElapsed < 100L)

            // 4. Empty/failed Trakt list pull NEVER wipes existing local Room watchlist items
            db.syncedWatchlistDao().upsertWatchlist(
                SyncedWatchlistEntity(
                    watchlistId = "trakt_list_weekend",
                    name = "Weekend Queue",
                    source = SyncedWatchlistEntity.SOURCE_TRAKT,
                    traktListId = "99",
                    traktSlug = "weekend",
                    itemCount = 1
                )
            )
            db.syncedWatchlistDao().upsertWatchlistItems(
                listOf(
                    SyncedWatchlistItemEntity(
                        entryKey = SyncedWatchlistItemEntity.buildKey("trakt_list_weekend", "movie_550"),
                        watchlistId = "trakt_list_weekend",
                        mediaKey = "movie_550",
                        mediaType = "movie",
                        title = "Fight Club",
                        tmdbId = 550
                    )
                )
            )
            val emptyPullClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val path = chain.request().url.encodedPath
                    when {
                        path.endsWith("/users/settings") ->
                            jsonResponse(chain.request(), 200, """{"user":{"username":"demo","vip":false}}""")
                        path.endsWith("/users/me/lists") ->
                            jsonResponse(chain.request(), 200, """[{"name":"Weekend Queue","ids":{"trakt":99,"slug":"weekend"}}]""")
                        else -> jsonResponse(chain.request(), 200, "[]")
                    }
                })
                .build()
            val emptyHub = TraktHubManager(
                authManager = TraktAuthManager(prefs = prefs, client = emptyPullClient, clientIdProvider = { "cid" }),
                client = emptyPullClient,
                requestPacingMs = 0L
            )
            val listSyncRepo = TraktListSyncRepository(
                watchlistDao = db.syncedWatchlistDao(),
                watchProgressRepo = WatchProgressRepository(db.watchProgressDao(), prefs),
                traktHub = emptyHub
            )
            listSyncRepo.pullTraktListsIntoLocalAndCloud()
            val remaining = db.syncedWatchlistDao().getWatchlistItems("trakt_list_weekend")
            assertEquals("Empty Trakt pull must not wipe existing local items", 1, remaining.size)
        } finally {
            db.close()
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h1600dp-tvdpi")
    fun settingsShowsOptionalCloudSyncOffWithoutStartupPrompts(): Unit {
        var autoConnectCalled = false
        val offState = EmberUiState(
            isTraktConfigured = true,
            traktSyncEnabled = false,
            isTraktConnected = false
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSettingsScreen(
                    state = offState,
                    onRefreshStatus = {},
                    onConnectTrakt = { autoConnectCalled = true },
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetTraktSyncEnabled = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {}
                )
            }
        }
        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_account_sync_card"))
        composeRule.onNodeWithTag("settings_account_sync_chip_trakt").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Trakt.tv — Optional Cloud Sync").assertIsDisplayed()
        assertFalse("Settings must never auto-prompt Trakt pairing on load", autoConnectCalled)
    }

    @Test
    fun traktScreenNeverAutoPairsOnAppearWhenTraktOff(): Unit {
        val offState = EmberUiState(
            isTraktConfigured = true,
            traktSyncEnabled = false,
            isTraktConnected = false
        )
        var connectCalls = 0
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTraktScreen(
                    state = offState,
                    onConnectTrakt = { connectCalls++ },
                    onCancelPairing = {},
                    onRefreshTrakt = {},
                    onSelectTab = {},
                    onOpenUpNext = {},
                    onMarkUpNextWatched = {},
                    onOpenCalendarEntry = {},
                    onOpenCard = { _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("EmberTraktScreen must never auto-trigger Trakt pairing on appear", 0, connectCalls)
    }

    @Test
    fun calendarSectionRendersTmdbFallbackWhenTraktOff(): Unit {
        val sampleEntry = CalendarEntry(
            id = "tmdb_tv_200_s1_e1",
            mediaKey = "tv_200",
            title = "Local Calendar Show",
            mediaType = MediaType.SHOW,
            tmdbId = 200,
            seasonNumber = 1,
            episodeNumber = 1,
            episodeTitle = "Premiere",
            airDate = "2026-06-15",
            isWatched = true
        )
        val state = EmberUiState(
            traktSyncEnabled = false,
            isTraktConnected = false,
            calendarWeekStartIso = "2026-06-15",
            calendarViewMode = "agenda",
            traktCalendar = listOf(sampleEntry),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "local_favorites",
                    name = "Local Favorites",
                    source = SyncedWatchlistEntity.SOURCE_CUSTOM,
                    items = listOf(EmberCard(key = "show/200", type = "show", title = "Local Calendar Show"))
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    onPreviousWeek = {},
                    onToday = {},
                    onNextWeek = {},
                    onViewModeChange = {},
                    onMediaTypeChange = {},
                    onShowWatchedChange = {},
                    onCycleWatchedFilter = {},
                    onToggleWatchlistFilter = {},
                    onApplyWatchlistSelection = {},
                    onPremieresFinalesOnlyChange = {},
                    onOpenTraktFilters = {},
                    onFocusCalendarEntry = {},
                    onToggleEntryWatched = {},
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onOpenPersonProfile = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Local Calendar Show", substring = true).assertIsDisplayed()
    }

    @Test
    fun offlineSyncWorkerReplayPacesTraktPostsAt1100MsWhenOnAndSkipsWhenOff(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        val db = createInMemoryDb(context)

        try {
            val httpPosts = AtomicInteger(0)
            val mockClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    httpPosts.incrementAndGet()
                    jsonResponse(chain.request(), 201, "{}")
                })
                .build()

            // A. Trakt OFF: purges stale Trakt-only pending rows with ZERO HTTP POSTs and ZERO pacing delays
            prefs.setTraktSyncEnabled(false)
            db.pendingScrobbleDao().enqueue(
                PendingScrobbleEntity(
                    target = PendingScrobbleEntity.TARGET_TRAKT,
                    opType = PendingScrobbleEntity.OP_SCROBBLE,
                    canonicalKey = "tv_101_s1_e1",
                    payloadJson = """{"action":"pause","isTvShow":true,"tmdbId":101,"season":1,"episode":1,"progress":40}"""
                )
            )
            val offDelays = mutableListOf<Long>()
            val auth = TraktAuthManager(prefs = prefs, client = mockClient, clientIdProvider = { "cid" })
            val hub = TraktHubManager(authManager = auth, client = mockClient, requestPacingMs = 0L)
            val offOutcome = OfflineSyncWorker.replayPendingOps(
                pendingDao = db.pendingScrobbleDao(),
                traktActive = false,
                uid = null,
                firestoreRepo = null,
                traktHub = hub,
                paceDelay = { offDelays += it }
            )
            assertEquals(0, offOutcome.traktPostsSent)
            assertEquals(0, httpPosts.get())
            assertTrue(offDelays.isEmpty())
            assertTrue(db.pendingScrobbleDao().getPendingOps().isEmpty())

            // B. Trakt ON: 3 queued scrobbles dispatch with explicit 1,100 ms pacing between consecutive POSTs
            prefs.saveTraktTokens(
                accessToken = "live_token",
                refreshToken = "live_refresh",
                expiresAtSec = (System.currentTimeMillis() / 1000L) + 7200L
            )
            prefs.setTraktSyncEnabled(true)
            for (ep in 1..3) {
                db.pendingScrobbleDao().enqueueIfEligible(
                    op = PendingScrobbleEntity(
                        target = PendingScrobbleEntity.TARGET_TRAKT,
                        opType = PendingScrobbleEntity.OP_SCROBBLE,
                        canonicalKey = "tv_202_s1_e$ep",
                        payloadJson = """{"action":"stop","isTvShow":true,"tmdbId":202,"season":1,"episode":$ep,"progress":95}"""
                    ),
                    isTraktActive = true
                )
            }
            val onDelays = mutableListOf<Long>()
            val onOutcome = OfflineSyncWorker.replayPendingOps(
                pendingDao = db.pendingScrobbleDao(),
                traktActive = true,
                uid = null,
                firestoreRepo = null,
                traktHub = hub,
                paceDelay = { onDelays += it }
            )
            assertEquals(3, onOutcome.traktPostsSent)
            assertEquals(3, httpPosts.get())
            assertEquals(
                listOf(OfflineSyncWorker.TRAKT_POST_PACING_MS, OfflineSyncWorker.TRAKT_POST_PACING_MS),
                onDelays
            )
            assertFalse(onOutcome.hasRetryableFailure)
            assertTrue(db.pendingScrobbleDao().getPendingOps().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun singleFlightTraktListPullDeduplicatesConcurrentAndWithinTtlCalls(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        val db = createInMemoryDb(context)

        try {
            prefs.saveTraktTokens(
                accessToken = "live_tok",
                refreshToken = "live_ref",
                expiresAtSec = (System.currentTimeMillis() / 1000L) + 7200L
            )
            prefs.setTraktSyncEnabled(true)

            val settingsHits = AtomicInteger(0)
            val mockClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val path = chain.request().url.encodedPath
                    if (path.endsWith("/users/settings")) {
                        settingsHits.incrementAndGet()
                        Thread.sleep(60L)
                        jsonResponse(chain.request(), 200, """{"user":{"username":"vsee","vip":false}}""")
                    } else {
                        jsonResponse(chain.request(), 200, "[]")
                    }
                })
                .build()

            var nowMs = 1_000_000L
            val auth = TraktAuthManager(prefs = prefs, client = mockClient, clientIdProvider = { "cid" })
            val hub = TraktHubManager(authManager = auth, client = mockClient, requestPacingMs = 0L)
            val repo = TraktListSyncRepository(
                watchlistDao = db.syncedWatchlistDao(),
                watchProgressRepo = WatchProgressRepository(db.watchProgressDao(), prefs),
                traktHub = hub,
                nowProvider = { nowMs }
            )

            // 4 concurrent callers collapse into a single network pull
            val summaries = (1..4).map {
                async { repo.pullTraktListsIntoLocalAndCloud() }
            }.awaitAll()
            assertEquals(4, summaries.size)
            assertEquals("Concurrent pullTraktListsIntoLocalAndCloud calls must single-flight to 1 pull", 1, settingsHits.get())

            // Another call within TTL reuses cached summary with 0 extra HTTP requests
            nowMs += 10_000L
            repo.pullTraktListsIntoLocalAndCloud()
            assertEquals("Within-TTL pull must not re-fetch", 1, settingsHits.get())

            // After TTL expires, pull executes again
            nowMs += TraktListSyncRepository.DEFAULT_PULL_TTL_MS + 1_000L
            repo.pullTraktListsIntoLocalAndCloud()
            assertEquals("Expired-TTL pull should refresh once", 2, settingsHits.get())
        } finally {
            db.close()
        }
    }

    @Test
    fun autoRefreshThrottleSingleFlightAndPerSurfaceTtls(): Unit {
        var clock = 10_000L
        val throttle = AutoRefreshThrottle(clockMs = { clock })

        assertEquals(AutoRefreshThrottle.HOME_TTL_MS, throttle.ttlForSurface("lists_home"))
        assertEquals(AutoRefreshThrottle.DISCOVER_TTL_MS, throttle.ttlForSurface("lists_discover"))
        assertEquals(AutoRefreshThrottle.CALENDAR_TTL_MS, throttle.ttlForSurface("calendar_2026-06-15"))
        assertEquals(AutoRefreshThrottle.TRAKT_ALL_TTL_MS, throttle.ttlForSurface("trakt_all"))
        assertEquals(AutoRefreshThrottle.APP_OPEN_TTL_MS, throttle.ttlForSurface("app_open_sync"))

        // Single-flight: concurrent tryBegin returns false while in-flight, even with force = true
        assertTrue(throttle.tryBegin("trakt_all"))
        assertTrue(throttle.isInFlight("trakt_all"))
        assertFalse(throttle.tryBegin("trakt_all"))
        assertFalse(throttle.tryBegin("trakt_all", force = true))

        throttle.markCompleted("trakt_all", success = true)
        assertFalse(throttle.isInFlight("trakt_all"))

        // Respects TTL after completion
        clock += 30_000L
        assertFalse(throttle.shouldRefresh("trakt_all"))
        assertTrue(throttle.shouldRefresh("trakt_all", force = true))

        clock += AutoRefreshThrottle.TRAKT_ALL_TTL_MS
        assertTrue(throttle.shouldRefresh("trakt_all"))
    }

    @Test
    fun boundedSeasonHydrationPrioritizesActiveSeasonFirst(): Unit {
        val seasons = (0..15).toList()
        val ordered = MetadataRepository.orderSeasonsForBoundedHydration(
            seasonNumbers = seasons,
            prioritySeasonNumber = 8,
            latestMainSeasonNumber = 15,
            maxSeasons = MetadataRepository.INITIAL_ACTIVE_SEASON_HYDRATION_LIMIT
        )
        assertEquals(listOf(8, 9, 7, 15, 1, 2), ordered)
    }

    @Test
    fun traktScreenShowsLocalRoomDataInsteadOfBlankWhenTraktOff(): Unit {
        val localCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Local Room Show"
        )
        val offStateWithLocalData = EmberUiState(
            isTraktConfigured = true,
            traktSyncEnabled = false,
            isTraktConnected = false,
            selectedTraktTab = "up_next",
            continueWatchingItems = listOf(
                ContinueWatchingRailItem(
                    card = localCard,
                    badgeText = "S1E2",
                    progressFraction = 0.45f
                )
            ),
            selectedUnifiedWatchlistCards = listOf(localCard)
        )
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTraktScreen(
                    state = offStateWithLocalData,
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onRefreshTrakt = {},
                    onSelectTab = {},
                    onOpenUpNext = {},
                    onMarkUpNextWatched = {},
                    onOpenCalendarEntry = {},
                    onOpenCard = { _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_optional_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_tab_up_next").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_tab_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_tab_watchlist").assertIsDisplayed()
        composeRule.onNodeWithText("Local Room Show", substring = true).assertIsDisplayed()
    }
}
