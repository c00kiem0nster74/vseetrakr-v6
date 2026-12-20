package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.PendingScrobbleEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.GoogleUserSummary
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.repository.CanonicalSyncEngine
import com.example.data.repository.FirebaseRuntimeGuard
import com.example.data.repository.ProgressSyncState
import com.example.data.repository.VoiceSearchNormalizer
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchlistItemSyncRecord
import com.example.ember.EmberCard
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberUiState
import com.example.ember.FullCatalogPaginationEngine
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.PersonalRatingChip
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class PrimarySyncAuthAndCatalogRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun traktSyncDefaultsDisabledMakesZeroNetworkCallsUntilEnabledAndKeepsAuthDecoupled(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        // Trakt sync defaults to OFF
        assertFalse(prefs.isTraktSyncEnabled())

        // Even with saved tokens, TraktAuthManager and TraktHubManager must not make calls when disabled
        prefs.saveTraktTokens(
            accessToken = "tok_123",
            refreshToken = "ref_123",
            expiresAtSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        var httpCalls = 0
        val countingClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                httpCalls++
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("[]".toResponseBody())
                    .build()
            })
            .build()

        val authManager = TraktAuthManager(
            prefs = prefs,
            client = countingClient,
            clientIdProvider = { "client_id" },
            clientSecretProvider = { "client_secret" }
        )
        val hub = TraktHubManager(authManager = authManager, client = countingClient)

        assertNull(authManager.getValidAccessToken())
        assertTrue(hub.fetchCalendar21Days(todayIso = "2026-06-15").isEmpty())
        assertEquals(0, httpCalls)

        // Enabling optional Trakt sync restores token availability
        prefs.setTraktSyncEnabled(true)
        assertEquals("tok_123", authManager.getValidAccessToken())

        // Decoupled Gmail (Firebase) / linked emails vs Trakt auth
        prefs.addLinkedEmail("primary@gmail.com")
        prefs.addLinkedEmail("second@gmail.com")
        prefs.setActiveAccountEmail("second@gmail.com")
        assertEquals(listOf("primary@gmail.com", "second@gmail.com"), prefs.getLinkedEmails())
        assertEquals("second@gmail.com", prefs.getActiveAccountEmail())

        // Disconnecting Trakt must preserve linked Gmail accounts
        prefs.clearTraktTokens()
        assertEquals(listOf("primary@gmail.com", "second@gmail.com"), prefs.getLinkedEmails())
        assertEquals("second@gmail.com", prefs.getActiveAccountEmail())

        // Re-save Trakt tokens and unlink one email -> Trakt tokens remain intact
        prefs.saveTraktTokens("tok_456", "ref_456", (System.currentTimeMillis() / 1000L) + 3600L)
        prefs.setTraktSyncEnabled(true)
        prefs.unlinkEmail("second@gmail.com")
        assertEquals(listOf("primary@gmail.com"), prefs.getLinkedEmails())
        assertEquals("primary@gmail.com", prefs.getActiveAccountEmail())
        assertEquals("tok_456", authManager.getValidAccessToken())

        // FirebaseRuntimeGuard safely handles uninitialized Firebase without crashing
        FirebaseRuntimeGuard.safeFirebaseAuth(context)
        FirebaseRuntimeGuard.safeFirestore(context)
    }

    @Test
    fun roomWatchlistsAreEmailScopedAndPendingScrobbleOutboxRoundTrips(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val wlDao = db.syncedWatchlistDao()
            wlDao.upsertWatchlists(
                listOf(
                    SyncedWatchlistEntity(
                        watchlistId = "wl_alice",
                        name = "Alice Picks",
                        source = SyncedWatchlistEntity.SOURCE_LOCAL,
                        ownerEmail = "alice@gmail.com",
                        profileId = "default_profile"
                    ),
                    SyncedWatchlistEntity(
                        watchlistId = "wl_bob",
                        name = "Bob Picks",
                        source = SyncedWatchlistEntity.SOURCE_LOCAL,
                        ownerEmail = "bob@gmail.com",
                        profileId = "default_profile"
                    ),
                    SyncedWatchlistEntity(
                        watchlistId = "wl_shared_legacy",
                        name = "Legacy Local",
                        source = SyncedWatchlistEntity.SOURCE_LOCAL,
                        ownerEmail = "",
                        profileId = "default_profile"
                    ),
                    SyncedWatchlistEntity(
                        watchlistId = "wl_deleted",
                        name = "Deleted List",
                        source = SyncedWatchlistEntity.SOURCE_LOCAL,
                        ownerEmail = "alice@gmail.com",
                        isDeleted = true,
                        profileId = "default_profile"
                    )
                )
            )

            val aliceLists = wlDao.getWatchlistsForProfileAndEmail("default_profile", "alice@gmail.com")
            assertEquals(listOf("wl_alice", "wl_shared_legacy"), aliceLists.map { it.watchlistId }.sorted())

            val bobLists = wlDao.getWatchlistsForProfileAndEmail("default_profile", "bob@gmail.com")
            assertEquals(listOf("wl_bob", "wl_shared_legacy"), bobLists.map { it.watchlistId }.sorted())

            // Soft delete hides watchlist immediately from email-scoped flow
            wlDao.softDeleteWatchlist("wl_alice", System.currentTimeMillis())
            val aliceAfterDelete = wlDao.observeWatchlistsForProfileAndEmail("default_profile", "alice@gmail.com").first()
            assertEquals(listOf("wl_shared_legacy"), aliceAfterDelete.map { it.watchlistId })

            // PendingScrobbleEntity outbox round-trip
            val outboxDao = db.pendingScrobbleDao()
            val insertedId = outboxDao.enqueue(
                PendingScrobbleEntity(
                    profileId = "default_profile",
                    ownerEmail = "alice@gmail.com",
                    target = PendingScrobbleEntity.TARGET_FIRESTORE,
                    opType = PendingScrobbleEntity.OP_RATING,
                    canonicalKey = "movie_157336",
                    payloadJson = """{"rating":4}""",
                    createdAtMs = 1_750_000_000_000L
                )
            )
            val queued = outboxDao.getPendingOps()
            assertEquals(1, queued.size)
            assertEquals("movie_157336", queued.first().canonicalKey)
            outboxDao.deleteById(insertedId)
            assertTrue(outboxDao.getPendingOps().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun canonicalSyncEngineConflictResolutionAndVoiceSearchNormalizerWorkDeterministically() {
        // Canonical keys
        assertEquals("movie_157336", CanonicalSyncEngine.canonicalMovieKey(157336, "Interstellar", 2014))
        assertEquals("tv_95396_s2_e1", CanonicalSyncEngine.canonicalEpisodeKey(95396, 2, 1, "Severance", 2022))
        assertEquals("movie_my_indie_film_2025", CanonicalSyncEngine.canonicalMovieKey(0, "My Indie Film", 2025))

        // Progress conflict resolution: tie / within clock-skew tolerance prefers isWatched = true
        val localWatched = ProgressSyncState(
            canonicalKey = "movie_10",
            tmdbId = 10,
            mediaType = "MOVIE",
            isWatched = true,
            progressPct = 100,
            lastWatchedAtMs = 10_000L,
            updatedAtMs = 10_000L
        )
        val remotePartial = ProgressSyncState(
            canonicalKey = "movie_10",
            tmdbId = 10,
            mediaType = "MOVIE",
            isWatched = false,
            progressPct = 42,
            lastWatchedAtMs = 10_000L + 3_000L, // within 5s CLOCK_SKEW_TOLERANCE_MS
            updatedAtMs = 10_000L + 3_000L
        )
        assertTrue(CanonicalSyncEngine.resolveProgressConflict(localWatched, remotePartial).isWatched)

        // Newer explicit unwatchedAtMs tombstone overrides older watched state
        val remoteUnwatched = localWatched.copy(
            isWatched = false,
            progressPct = 0,
            unwatchedAtMs = 500_000L,
            updatedAtMs = 500_000L
        )
        val resolvedTombstone = CanonicalSyncEngine.resolveProgressConflict(localWatched, remoteUnwatched)
        assertFalse(resolvedTombstone.isWatched)
        assertEquals(500_000L, resolvedTombstone.unwatchedAtMs)

        // Same playback session (both unwatched, close timestamps) keeps higher progressPct
        val sessionA = ProgressSyncState("movie_20", 20, "MOVIE", isWatched = false, progressPct = 35, lastWatchedAtMs = 200_000L, updatedAtMs = 200_000L)
        val sessionB = ProgressSyncState("movie_20", 20, "MOVIE", isWatched = false, progressPct = 68, lastWatchedAtMs = 203_000L, updatedAtMs = 203_000L)
        assertEquals(68, CanonicalSyncEngine.resolveProgressConflict(sessionA, sessionB).progressPct)

        // Watchlist union merge with isRemoved tombstones
        val merged = CanonicalSyncEngine.mergeWatchlistItemsUnion(
            localItems = listOf(
                WatchlistItemSyncRecord(itemKey = "movie_1", canonicalKey = "movie_1", isRemoved = false, updatedAtMs = 1000L),
                WatchlistItemSyncRecord(itemKey = "movie_2", canonicalKey = "movie_2", isRemoved = false, updatedAtMs = 1000L)
            ),
            remoteItems = listOf(
                WatchlistItemSyncRecord(itemKey = "movie_2", canonicalKey = "movie_2", isRemoved = true, updatedAtMs = 2000L),
                WatchlistItemSyncRecord(itemKey = "tv_3", canonicalKey = "tv_3", isRemoved = false, updatedAtMs = 1500L)
            )
        )
        assertEquals(listOf("movie_1", "tv_3"), merged.filter { !it.isRemoved }.map { it.itemKey }.sorted())

        // VoiceSearchNormalizer strips OEM trailing punctuation and collapses whitespace
        assertEquals("Stranger Things", VoiceSearchNormalizer.normalize("  Stranger   Things.  "))
        assertEquals("Dune Part Two", VoiceSearchNormalizer.normalize("Dune Part Two?!"))
    }

    @Test
    fun resolveNextEpisodeAdvancesStrictlyForwardAndCrossesSeasonBoundaries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesDataStore(context)
            val repo = WatchProgressRepository(db.watchProgressDao(), prefs)

            // User skipped S01E01, watched S01E02 and S01E08 (season 1 finale).
            // Next episode MUST advance forward to S02E01 — NEVER regress to earlier S01E01!
            val episodes = listOf(
                EpisodeWatchProgressEntity(
                    episodeKey = "show/95396_s1_e1",
                    showMediaKey = "show/95396",
                    showTmdbId = 95396,
                    seasonNumber = 1,
                    episodeNumber = 1,
                    title = "Good News About Hell",
                    airDate = "2022-02-18",
                    isWatched = false
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/95396_s1_e2",
                    showMediaKey = "show/95396",
                    showTmdbId = 95396,
                    seasonNumber = 1,
                    episodeNumber = 2,
                    title = "Half Loop",
                    airDate = "2022-02-18",
                    isWatched = true,
                    lastWatchedAtMs = 1_000_000L
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/95396_s1_e8",
                    showMediaKey = "show/95396",
                    showTmdbId = 95396,
                    seasonNumber = 1,
                    episodeNumber = 8,
                    title = "What's for Dinner?",
                    airDate = "2022-04-01",
                    isWatched = true,
                    lastWatchedAtMs = 2_000_000L
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/95396_s2_e1",
                    showMediaKey = "show/95396",
                    showTmdbId = 95396,
                    seasonNumber = 2,
                    episodeNumber = 1,
                    title = "Hello, Ms. Cobel",
                    airDate = "2025-01-17",
                    isWatched = false
                ),
                EpisodeWatchProgressEntity(
                    episodeKey = "show/95396_s2_e2",
                    showMediaKey = "show/95396",
                    showTmdbId = 95396,
                    seasonNumber = 2,
                    episodeNumber = 2,
                    title = "Goodbye, Mrs. Selvig",
                    airDate = "2025-01-24",
                    isWatched = false
                )
            )

            val next = repo.resolveNextEpisode(
                episodes = episodes,
                todayIso = "2026-06-15"
            )
            assertNotNull(next)
            assertEquals(2, next?.seasonNumber)
            assertEquals(1, next?.episodeNumber)
        } finally {
            db.close()
        }
    }

    @Test
    fun personalRatingChipShowsFocusOutlineOnlyOnFocusAndDescriptionOnlyOnClick() {
        composeRule.setContent {
            VSeeTrakrTheme {
                PersonalRatingChip(
                    currentScore = 3,
                    title = "Severance",
                    onSelectRating = {},
                    testTag = "rating_chip_focus_test"
                )
            }
        }

        // Focusing via D-pad MUST NOT show the rating description help note
        composeRule.onNodeWithTag("rating_chip_focus_test").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rating_chip_focus_test_help_note").assertDoesNotExist()
        composeRule.onNodeWithTag("personal_rating_picker_dialog").assertDoesNotExist()

        // Clicking opens the description and picker dialog
        composeRule.onNodeWithTag("rating_chip_focus_test").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_rating_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_rating_dialog_help_banner").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h1600dp-tvdpi")
    fun settingsExposesDecoupledTraktToggleSwitchButtonsAndLinkedSecondEmailControls() {
        var toggledTrakt: Boolean? = null
        var switchedTrakt = false
        var switchedGoogle = false
        var addedEmail: String? = null
        var switchedEmail: String? = null
        var unlinkedEmail: String? = null

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(
                        isTraktConfigured = true,
                        isTraktConnected = true,
                        traktSyncEnabled = false,
                        traktUsername = "trakt_user",
                        googleUser = GoogleUserSummary(
                            uid = "uid_primary",
                            displayName = "Primary User",
                            email = "primary@gmail.com",
                            photoUrl = null
                        ),
                        linkedEmails = listOf("primary@gmail.com", "alt@gmail.com"),
                        activeAccountEmail = "primary@gmail.com"
                    ),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetTraktSyncEnabled = { toggledTrakt = it },
                    onSwitchTraktAccount = { switchedTrakt = true },
                    onSwitchGoogleAccount = { switchedGoogle = true },
                    onAddLinkedEmail = { addedEmail = it },
                    onSwitchActiveEmail = { switchedEmail = it },
                    onUnlinkEmail = { unlinkedEmail = it },
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {}
                )
            }
        }

        // Trakt topic shows optional Trakt Sync switch and Switch Trakt Account button
        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_account_sync_card"))
        composeRule.onNodeWithTag("settings_account_sync_chip_trakt").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_trakt_sync_enabled_switch").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_trakt_switch_button").assertIsDisplayed().performClick()
        assertEquals(true, toggledTrakt)
        assertTrue(switchedTrakt)

        // Google topic shows Switch Google Account and Linked Emails (Second Email) card
        composeRule.onNodeWithTag("settings_account_sync_chip_google").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_google_switch_button").assertIsDisplayed().performClick()
        assertTrue(switchedGoogle)
        composeRule.onNodeWithTag("settings_linked_emails_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_switch_email_alt@gmail.com").performClick()
        assertEquals("alt@gmail.com", switchedEmail)
        composeRule.onNodeWithTag("settings_unlink_email_alt@gmail.com").performClick()
        assertEquals("alt@gmail.com", unlinkedEmail)

        composeRule.onNodeWithTag("settings_second_email_input").performTextInput("third@gmail.com")
        composeRule.onNodeWithTag("settings_add_second_email_button").performClick()
        assertEquals("third@gmail.com", addedEmail)
    }

    @Test
    fun fullCatalogRegisteredOnHomeAndPaginatesBeyondThreePagesWithTypeAndHideCamFiltering(): Unit = runBlocking {
        assertTrue(HomeRailConfigItem.CURATED_11_SPECS.any { it.railId == HomeRailConfigItem.BUILTIN_FULL_CATALOG })
        assertTrue(HomeRailConfigItem.isHomeEligibleRailId(HomeRailConfigItem.BUILTIN_FULL_CATALOG))

        val result = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = "show",
            hideCam = true,
            cachedCatalogCards = listOf(
                EmberCard(key = "show/999", type = "show", title = "Cached Show", year = 2024),
                EmberCard(key = "movie/888", type = "movie", title = "Filtered Movie", year = 2024)
            ),
            maxPages = 6
        ) { page ->
            if (page > 5) {
                EmberSearchResponse(page = page, per = 2, total = 10, results = emptyList())
            } else {
                EmberSearchResponse(
                    page = page,
                    per = 2,
                    total = 10,
                    results = listOf(
                        EmberCard(key = "show/${page * 10 + 1}", type = "show", title = "Show $page A", year = 2025),
                        EmberCard(key = "show/${page * 10 + 2}", type = "show", title = "Show $page B", year = 2025, isCam = page == 3)
                    )
                )
            }
        }

        assertEquals(5, result.pagesFetched)
        // 5 pages * 2 = 10 fetched - 1 CAM excluded + 1 cached show = 10 merged shows, 0 movies
        assertEquals(10, result.mergedCards.size)
        assertTrue(result.mergedCards.all { it.isShow })
        assertTrue(result.mergedCards.none { it.isCam })
        assertTrue(result.mergedCards.any { it.key == "show/999" })
    }
}
