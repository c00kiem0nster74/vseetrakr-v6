package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.repository.CloudProgressDoc
import com.example.data.repository.CloudWatchlistDoc
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.StructuredProgressDoc
import com.example.data.repository.StructuredWatchlistDoc
import com.example.data.repository.TraktListSyncRepository
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchlistItemSyncRecord
import com.example.diagnostics.DebugLogBuffer
import com.example.model.OperationType
import com.example.model.handleFirestoreError
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch"
)
class FirestoreSyncStaleRefreshAndScopeRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var prefs: UserPreferencesDataStore
    private lateinit var watchProgressRepo: WatchProgressRepository

    @Before
    fun setUp() {
        DebugLogBuffer.clear()
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = UserPreferencesDataStore(context)
        watchProgressRepo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs)
    }

    @After
    fun tearDown() {
        db.close()
        DebugLogBuffer.clear()
    }

    @Test
    fun timestampFallbackResolvesServerTimestampWhenUpdatedAtMsIsMissingOrZero() {
        val serverUpdatedAt = 1_770_000_123_456L
        val serverCreatedAt = 1_760_000_000_000L

        assertEquals(
            1_770_555_000_000L,
            FirestoreSyncRepository.resolveTimestampMs(
                explicitUpdatedAtMs = 1_770_555_000_000L,
                serverUpdatedAtMs = serverUpdatedAt,
                fallbackCreatedAtMs = serverCreatedAt
            )
        )
        assertEquals(
            serverUpdatedAt,
            FirestoreSyncRepository.resolveTimestampMs(
                explicitUpdatedAtMs = 0L,
                serverUpdatedAtMs = serverUpdatedAt,
                fallbackCreatedAtMs = serverCreatedAt
            )
        )
        assertEquals(
            serverUpdatedAt,
            FirestoreSyncRepository.resolveTimestampMs(
                explicitUpdatedAtMs = null,
                serverUpdatedAtMs = serverUpdatedAt,
                fallbackCreatedAtMs = serverCreatedAt
            )
        )
        assertEquals(
            serverCreatedAt,
            FirestoreSyncRepository.resolveTimestampMs(
                explicitUpdatedAtMs = null,
                serverUpdatedAtMs = null,
                fallbackCreatedAtMs = serverCreatedAt
            )
        )
        assertEquals(
            0L,
            FirestoreSyncRepository.resolveTimestampMs(
                explicitUpdatedAtMs = null,
                serverUpdatedAtMs = null,
                fallbackCreatedAtMs = null
            )
        )
    }

    @Test
    fun handleFirestoreErrorRecordsPermissionAndPreconditionCodesInDebugLogBuffer() {
        val permEx = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val unavailEx = FirebaseFirestoreException(
            "Backend unavailable",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val precondEx = FirebaseFirestoreException(
            "Index required",
            FirebaseFirestoreException.Code.FAILED_PRECONDITION
        )

        handleFirestoreError(permEx, OperationType.LIST, "users/uid_1/watchlists")
        handleFirestoreError(unavailEx, OperationType.GET, "users/uid_1/profiles/prof_main/progress")
        handleFirestoreError(precondEx, OperationType.WRITE, "users/uid_1/personal_ratings")

        val entries = DebugLogBuffer.snapshotEntries("FIRESTORE_ERROR").map { it.message }
        assertTrue(entries.any { it.contains("PERMISSION_DENIED") && it.contains("users/uid_1/watchlists") })
        assertTrue(entries.any { it.contains("UNAVAILABLE") && it.contains("users/uid_1/profiles/prof_main/progress") })
        assertTrue(entries.any { it.contains("FAILED_PRECONDITION") && it.contains("users/uid_1/personal_ratings") })
    }

    @Test
    fun observeFlowsEmitDiagnosticsInsteadOfSilentlyStrandingWhenAuthOrDbUnavailable() = runBlocking {
        val repo = FirestoreSyncRepository(context)
        assertTrue(repo.observeCloudWatchlists("uid_test").first().isEmpty())
        assertTrue(repo.observeCloudProgress("uid_test").first().isEmpty())
        assertTrue(repo.observePersonalRatings("uid_test").first().isEmpty())
        assertTrue(repo.observeProfileWatchlists("uid_test", "prof_2").first().isEmpty())
        assertTrue(repo.observeProfileProgress("uid_test", "prof_2").first().isEmpty())
        assertTrue(repo.observeProfileRatings("uid_test", "prof_2").first().isEmpty())

        val syncLogs = DebugLogBuffer.snapshotEntries("FIRESTORE_SYNC").map { it.message }
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/watchlists") })
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/progress") })
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/personal_ratings") })
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/profiles/prof_2/watchlists") })
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/profiles/prof_2/progress") })
        assertTrue(syncLogs.any { it.contains("listener_gated") && it.contains("uid_test") && it.contains("users/uid_test/profiles/prof_2/ratings") })
    }

    @Test
    fun pullTraktListsPopulatesProfileIdAndOwnerEmailSoScopedRoomQuerySurfacesThem() = runBlocking {
        val jsonMedia = "application/json".toMediaType()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = when {
                    url.contains("/users/settings") ->
                        """{"user":{"username":"demo","name":"Demo","vip":false}}"""
                    url.contains("/sync/watchlist") ->
                        """[{"type":"movie","movie":{"title":"Inception","year":2010,"ids":{"trakt":16662,"tmdb":27205,"imdb":"tt1375666"}}}]"""
                    url.contains("/users/me/lists/") && url.contains("/items") ->
                        """[{"type":"show","show":{"title":"Severance","year":2022,"ids":{"trakt":180998,"tmdb":95396,"imdb":"tt11280740"}}}]"""
                    url.contains("/users/me/lists") ->
                        """[{"name":"Sci-Fi Picks","ids":{"trakt":901,"slug":"sci-fi-picks"}}]"""
                    else -> "[]"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody(jsonMedia))
                    .build()
            })
            .build()

        prefs.saveTraktTokens(
            accessToken = "tok_active",
            refreshToken = "ref_active",
            expiresAtSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        prefs.setTraktSyncEnabled(true)
        val traktAuth = TraktAuthManager(
            prefs = prefs,
            client = fakeClient,
            clientIdProvider = { "test_trakt_client_id" },
            clientSecretProvider = { "test_trakt_client_secret" }
        )
        val traktHub = TraktHubManager(authManager = traktAuth, client = fakeClient, requestPacingMs = 0L)
        val syncRepo = TraktListSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchProgressRepo,
            traktHub = traktHub,
            firestoreRepo = null,
            nowProvider = { 1_770_000_000_000L }
        )

        val summary = syncRepo.pullTraktListsIntoLocalAndCloud(
            force = true,
            profileId = "prof_livingroom",
            ownerEmail = "  Alex@Example.COM "
        )
        assertEquals(2, summary.listsSynced)
        assertEquals(2, summary.itemsSynced)

        val visibleForProfile = db.syncedWatchlistDao()
            .observeWatchlistsForProfileAndEmail("prof_livingroom", "alex@example.com")
            .first()
        assertEquals(2, visibleForProfile.size)
        assertTrue(visibleForProfile.all { it.profileId == "prof_livingroom" })
        assertTrue(visibleForProfile.all { it.ownerEmail == "alex@example.com" })
    }

    @Test
    fun reconcileCloudWatchlistHonorsLwwEmptyClearAndTombstonesWithoutTrakt() = runBlocking {
        // Trakt intentionally disabled to verify Firestore reconciliation works standalone
        val traktHub = TraktHubManager(TraktAuthManager(prefs))
        val syncRepo = TraktListSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchProgressRepo,
            traktHub = traktHub,
            firestoreRepo = null
        )

        val initialItemsJson = TraktListSyncRepository.serializeItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey("wl_custom", "movie_27205"),
                    watchlistId = "wl_custom",
                    mediaKey = "movie_27205",
                    mediaType = "movie",
                    title = "Inception",
                    year = 2010,
                    tmdbId = 27205
                )
            )
        )

        // 1. Remote create with profileId + ownerEmail
        val appliedInitial = syncRepo.reconcileCloudWatchlist(
            doc = CloudWatchlistDoc(
                watchlistId = "wl_custom",
                name = "Weekend Movies",
                source = SyncedWatchlistEntity.SOURCE_LOCAL,
                showOnHome = true,
                itemCount = 1,
                itemsJson = initialItemsJson,
                updatedAtMs = 2_000L,
                profileId = "prof_guest",
                ownerEmail = "Guest@Example.com",
                isDeleted = false
            )
        )
        assertTrue(appliedInitial)
        val afterCreate = db.syncedWatchlistDao()
            .observeWatchlistsForProfileAndEmail("prof_guest", "guest@example.com")
            .first()
        assertEquals(1, afterCreate.size)
        assertEquals("Weekend Movies", afterCreate.first().name)
        assertEquals(1, db.syncedWatchlistDao().getWatchlistItems("wl_custom").size)

        // 2. Stale remote update (older timestamp) must NOT overwrite newer local state
        val staleApplied = syncRepo.reconcileCloudWatchlist(
            doc = CloudWatchlistDoc(
                watchlistId = "wl_custom",
                name = "Stale Title",
                source = SyncedWatchlistEntity.SOURCE_LOCAL,
                showOnHome = true,
                itemCount = 0,
                itemsJson = "[]",
                updatedAtMs = 1_500L,
                profileId = "prof_guest",
                ownerEmail = "guest@example.com",
                isDeleted = false
            )
        )
        assertFalse(staleApplied)
        assertEquals("Weekend Movies", db.syncedWatchlistDao().getWatchlist("wl_custom")?.name)

        // 3. Newer remote update that empties items must clear Room items
        val clearedApplied = syncRepo.reconcileCloudWatchlist(
            doc = CloudWatchlistDoc(
                watchlistId = "wl_custom",
                name = "Weekend Movies (Empty)",
                source = SyncedWatchlistEntity.SOURCE_LOCAL,
                showOnHome = true,
                itemCount = 0,
                itemsJson = "[]",
                updatedAtMs = 3_000L,
                profileId = "prof_guest",
                ownerEmail = "guest@example.com",
                isDeleted = false
            )
        )
        assertTrue(clearedApplied)
        assertEquals(0, db.syncedWatchlistDao().getWatchlistItems("wl_custom").size)

        // 4. Soft-delete tombstone on equal timestamp wins conservatively and hides list from Room observer
        val tombstoneApplied = syncRepo.reconcileCloudWatchlist(
            doc = CloudWatchlistDoc(
                watchlistId = "wl_custom",
                name = "Weekend Movies (Empty)",
                source = SyncedWatchlistEntity.SOURCE_LOCAL,
                showOnHome = false,
                itemCount = 0,
                itemsJson = "[]",
                updatedAtMs = 3_000L,
                profileId = "prof_guest",
                ownerEmail = "guest@example.com",
                isDeleted = true
            )
        )
        assertTrue(tombstoneApplied)
        val raw = db.syncedWatchlistDao().getWatchlist("wl_custom")
        assertNotNull(raw)
        assertTrue(raw!!.isDeleted)
        assertTrue(
            db.syncedWatchlistDao()
                .observeWatchlistsForProfileAndEmail("prof_guest", "guest@example.com")
                .first()
                .isEmpty()
        )
    }

    @Test
    fun reconcileCloudAndStructuredProgressAlignsScopedMediaKeysWithoutTrakt() = runBlocking {
        val traktHub = TraktHubManager(TraktAuthManager(prefs))
        val syncRepo = TraktListSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchProgressRepo,
            traktHub = traktHub,
            firestoreRepo = null
        )

        val secondaryProfile = "prof_bedroom"

        // 1. Root CloudProgressDoc (unscoped mediaKey "movie/27205" + profileId) -> must scope to "prof_bedroom::movie_27205"
        val movieApplied = syncRepo.reconcileCloudProgress(
            doc = CloudProgressDoc(
                mediaKey = "movie/27205",
                mediaType = "MOVIE",
                tmdbId = 27205,
                title = "Inception",
                progress = 1.0f,
                percentComplete = 100,
                isWatched = true,
                lastWatchedAtMs = 5_000L,
                updatedAtMs = 5_000L,
                profileId = secondaryProfile
            )
        )
        assertTrue(movieApplied)

        val moviesForProfile = db.watchProgressDao()
            .observeAllMovieProgressForProfile(secondaryProfile)
            .first()
        assertEquals(1, moviesForProfile.size)
        assertEquals(
            UserProfileEntity.scopeKey(secondaryProfile, "movie_27205"),
            moviesForProfile.first().mediaKey
        )
        assertEquals(secondaryProfile, moviesForProfile.first().profileId)
        assertTrue(moviesForProfile.first().isWatched)

        // 2. Profile-scoped StructuredProgressDoc for a TV episode -> must scope showMediaKey & profileId
        val epApplied = syncRepo.reconcileStructuredProgress(
            doc = StructuredProgressDoc(
                canonicalKey = "tv_95396_s1_e2",
                tmdbId = 95396,
                mediaType = "show",
                season = 1,
                episode = 2,
                progressPct = 100.0,
                isWatched = true,
                lastWatchedAtMs = 6_000L,
                updatedAtMs = 6_000L
            ),
            profileId = secondaryProfile
        )
        assertTrue(epApplied)

        val scopedShowKey = UserProfileEntity.scopeKey(secondaryProfile, "tv_95396")
        val episodes = db.watchProgressDao().getShowEpisodes(scopedShowKey)
        assertEquals(1, episodes.size)
        assertEquals(secondaryProfile, episodes.first().profileId)
        assertEquals(1, episodes.first().seasonNumber)
        assertEquals(2, episodes.first().episodeNumber)
        assertTrue(episodes.first().isWatched)

        // 3. Profile-scoped StructuredWatchlistDoc + items subcollection reconciles cleanly into Room
        val wlApplied = syncRepo.reconcileStructuredWatchlist(
            doc = StructuredWatchlistDoc(
                listId = "wl_profile_scoped",
                name = "Bedroom Queue",
                type = SyncedWatchlistEntity.SOURCE_LOCAL,
                ownerEmail = "user@example.com",
                isRailEnabled = true,
                isDeleted = false,
                updatedAtMs = 7_000L
            ),
            items = listOf(
                WatchlistItemSyncRecord(
                    itemKey = "tv_95396",
                    canonicalKey = "tv_95396",
                    tmdbId = 95396,
                    mediaType = "show",
                    title = "Severance",
                    year = 2022,
                    addedAtMs = 7_000L,
                    updatedAtMs = 7_000L,
                    isRemoved = false
                )
            ),
            profileId = secondaryProfile,
            defaultOwnerEmail = "user@example.com"
        )
        assertTrue(wlApplied)
        val scopedLists = db.syncedWatchlistDao()
            .observeWatchlistsForProfileAndEmail(secondaryProfile, "user@example.com")
            .first()
        assertEquals(1, scopedLists.size)
        assertEquals("Bedroom Queue", scopedLists.first().name)
        assertEquals(1, db.syncedWatchlistDao().getWatchlistItems("wl_profile_scoped").size)
    }
}
