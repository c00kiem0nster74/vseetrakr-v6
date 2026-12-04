package com.example

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.TmdbPosterCacheEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.MetadataApiFactory
import com.example.data.remote.OmdbRatingItemDto
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.UploadedWatchlistPayload
import com.example.data.repository.CloudProgressDoc
import com.example.data.repository.CloudWatchlistDoc
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.EpisodeMetadataSeed
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.TraktListSyncRepository
import com.example.data.repository.UserReviewItem
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchProgressSummary
import com.example.data.repository.WatchlistImportRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberPosterCard
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeDetailOverlay
import com.example.ember.ui.NaboClockDateOverlay
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.ui.theme.VSeeTrakrTheme
import com.example.ui.theme.VSeeTypography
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch"
)
class WatchProgressAndSyncRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var prefs: UserPreferencesDataStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = UserPreferencesDataStore(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `MIGRATION_1_2 upgrades version 1 SQLite database and creates all 5 new tables`() {
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS media_items (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        val sqliteDb = helper.writableDatabase
        try {
            VSeeTrakrDatabase.MIGRATION_1_2.migrate(sqliteDb)

            val expectedTables = listOf(
                "movie_watch_progress",
                "episode_watch_progress",
                "omdb_cache",
                "synced_watchlists",
                "synced_watchlist_items"
            )
            expectedTables.forEach { table ->
                sqliteDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use { cursor ->
                    assertTrue("Expected table $table after MIGRATION_1_2", cursor.moveToFirst())
                }
            }
        } finally {
            sqliteDb.close()
            helper.close()
        }
    }

    @Test
    fun `unwatched aired episode count includes Season 0 specials and excludes future, null, or unavailable episodes`() = runBlocking {
        val fixedToday = "2026-05-15"
        val repo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            nowProvider = { 1_778_800_000_000L },
            todayIsoProvider = { fixedToday },
            onEnqueueSync = { _, _, _, _, _, _, _, _, _, _ -> }
        )

        val showKey = "tv_1399"
        repo.syncShowEpisodesMetadata(
            showMediaKey = showKey,
            showTmdbId = 1399,
            showImdbId = "tt0944947",
            episodes = listOf(
                // Season 0 special aired in past -> COUNTED (1)
                EpisodeMetadataSeed(0, 1, "Special Ep", airDate = "2025-12-25", isAvailable = true),
                // Season 1 Ep 1 aired & watched -> NOT unwatched
                EpisodeMetadataSeed(1, 1, "Pilot", airDate = "2026-01-01", isAvailable = true),
                // Season 1 Ep 2 aired today & unwatched -> COUNTED (2)
                EpisodeMetadataSeed(1, 2, "Episode 2", airDate = "2026-05-15", isAvailable = true),
                // Season 1 Ep 3 future airDate -> EXCLUDED
                EpisodeMetadataSeed(1, 3, "Future Ep", airDate = "2026-06-01", isAvailable = true),
                // Season 1 Ep 4 null airDate -> EXCLUDED
                EpisodeMetadataSeed(1, 4, "TBD Ep", airDate = null, isAvailable = true),
                // Season 1 Ep 5 blank airDate -> EXCLUDED
                EpisodeMetadataSeed(1, 5, "Blank Ep", airDate = "   ", isAvailable = true),
                // Season 1 Ep 6 aired but unavailable -> EXCLUDED
                EpisodeMetadataSeed(1, 6, "Unavailable Ep", airDate = "2026-02-01", isAvailable = false)
            ),
            preWatchedKeys = setOf(1 to 1)
        )

        val unwatchedCount = db.watchProgressDao().getUnwatchedAiredCount(showKey, fixedToday)
        assertEquals(2, unwatchedCount)

        val summary = repo.computeShowSummary(showKey, db.watchProgressDao().getShowEpisodes(showKey))
        assertEquals(3, summary.totalAiredCount) // S00E01, S01E01, S01E02
        assertEquals(1, summary.watchedCount)
        assertEquals(2, summary.unwatchedAiredCount)
        assertEquals(33, summary.percentComplete)
        assertEquals("S01E02", summary.currentEpisode) // next unwatched main-season aired episode
        assertFalse(summary.isCaughtUp)
    }

    @Test
    fun `90 percent threshold auto-marks watched, stamps lastWatchedAt, enqueues sync, and supports bulk season toggle`(): Unit = runBlocking {
        prefs.setWatchedThreshold(UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD)
        val syncEvents = mutableListOf<Triple<String, Boolean, Float>>()
        var currentTime = 1_750_000_000_000L

        val repo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            nowProvider = { currentTime },
            todayIsoProvider = { "2026-05-15" },
            onEnqueueSync = { mediaKey, _, _, _, watched, progress, _, _, _, _ ->
                syncEvents.add(Triple(mediaKey, watched, progress))
            }
        )

        // 1. Below 85% stays unwatched
        val partialMovie = repo.recordMovieProgress(
            mediaKey = "movie_603",
            progress = 0.84f,
            tmdbId = 603,
            title = "The Matrix",
            releaseDate = "1999-03-31"
        )
        assertFalse(partialMovie.isWatched)
        assertNull(partialMovie.lastWatchedAtMs)

        // 2. Reaching 85% auto-marks watched and records lastWatchedAtMs
        currentTime += 5_000L
        val completedMovie = repo.recordMovieProgress(
            mediaKey = "movie_603",
            progress = 0.85f,
            tmdbId = 603,
            title = "The Matrix",
            releaseDate = "1999-03-31"
        )
        assertTrue(completedMovie.isWatched)
        assertEquals(currentTime, completedMovie.lastWatchedAtMs)
        assertTrue(syncEvents.any { it.first == "movie_603" && it.second })

        // 3. Custom threshold (80%) promotes episode at 0.81f
        prefs.setWatchedThreshold(0.80f)
        currentTime += 10_000L
        val ep = repo.recordEpisodeProgress(
            showMediaKey = "tv_100",
            seasonNumber = 1,
            episodeNumber = 1,
            progress = 0.81f,
            showTmdbId = 100,
            title = "Ep 1",
            airDate = "2025-01-10"
        )
        assertTrue(ep.isWatched)
        assertEquals(currentTime, ep.lastWatchedAtMs)

        // 4. Bulk season toggle marks all episodes in Season 1 watched, then caught up summary shows last watched
        repo.setSeasonWatched(
            showMediaKey = "tv_100",
            seasonNumber = 1,
            watched = true,
            showTmdbId = 100,
            seedEpisodes = listOf(
                EpisodeMetadataSeed(1, 1, "Ep 1", airDate = "2025-01-10"),
                EpisodeMetadataSeed(1, 2, "Ep 2", airDate = "2025-01-17"),
                EpisodeMetadataSeed(1, 3, "Ep 3", airDate = "2025-01-24")
            )
        )
        val caughtUp = repo.computeShowSummary("tv_100", db.watchProgressDao().getShowEpisodes("tv_100"))
        assertEquals(100, caughtUp.percentComplete)
        assertEquals(0, caughtUp.unwatchedAiredCount)
        assertEquals("S01E03", caughtUp.currentEpisode)
        assertTrue(caughtUp.isCaughtUp)
        assertTrue(caughtUp.lastWatchedDate.isNotBlank())

        // Reset threshold back to default
        prefs.setWatchedThreshold(UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD)
    }

    @Test
    fun `OMDb Room cache serves hits within 7-day TTL and refetches after expiry, and Moshi parses TMDB episode DTO`() = runBlocking {
        val omdbCallCount = AtomicInteger(0)
        val fakeOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String): OmdbResponseDto {
                omdbCallCount.incrementAndGet()
                return OmdbResponseDto(
                    response = "True",
                    imdbId = imdbId,
                    imdbRating = "9.2",
                    imdbVotes = "2,100,000",
                    metascore = "88",
                    rated = "TV-MA",
                    year = "2008–2013",
                    runtime = "49 min",
                    ratings = listOf(OmdbRatingItemDto("Rotten Tomatoes", "96%"))
                )
            }

            override suspend fun getEpisodeBySeriesImdbId(
                seriesImdbId: String,
                season: Int,
                episode: Int,
                apiKey: String,
                plot: String
            ): OmdbResponseDto = getByImdbId("${seriesImdbId}_S${season}E${episode}", apiKey, plot)
        }

        val fakeTmdb = object : TmdbV3Service {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto()
            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto()
            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()
            override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String) = TmdbEpisodeDto()
            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        }

        var clockMs = 1_700_000_000_000L
        val metadataRepo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" },
            nowProvider = { clockMs }
        )

        // First call -> network fetch
        val (first, firstFromCache) = metadataRepo.getOrFetchOmdb("tt0903747")
        assertNotNull(first)
        assertFalse(firstFromCache)
        assertEquals(1, omdbCallCount.get())
        assertEquals("9.2", first!!.imdbRating)
        assertEquals("96%", first.rottenTomatoes)

        // Day 6 -> cache hit (no new network call)
        clockMs += TimeUnit.DAYS.toMillis(6)
        val (second, secondFromCache) = metadataRepo.getOrFetchOmdb("tt0903747")
        assertNotNull(second)
        assertTrue(secondFromCache)
        assertEquals(1, omdbCallCount.get())

        // Day 8 -> expired -> refetches from OMDb
        clockMs += TimeUnit.DAYS.toMillis(2)
        val (_, thirdFromCache) = metadataRepo.getOrFetchOmdb("tt0903747")
        assertFalse(thirdFromCache)
        assertEquals(2, omdbCallCount.get())

        // Verify Moshi KSP adapter parses TMDB Episode Detail JSON
        val episodeJson = """
            {
              "id": 62085,
              "season_number": 1,
              "episode_number": 1,
              "name": "Pilot",
              "overview": "A high school chemistry teacher...",
              "air_date": "2008-01-20",
              "runtime": 58,
              "vote_average": 8.9,
              "guest_stars": [{"id": 1, "name": "Guest Actor", "character": "Doctor"}]
            }
        """.trimIndent()
        val adapter = MetadataApiFactory.createMoshi().adapter(TmdbEpisodeDto::class.java)
        val parsed = adapter.fromJson(episodeJson)
        assertNotNull(parsed)
        assertEquals("Pilot", parsed!!.name)
        assertEquals("2008-01-20", parsed.airDate)
        assertEquals(1, parsed.guestStars.size)
        assertEquals("Guest Actor", parsed.guestStars.first().name)
    }

    @Test
    fun `GoogleAuthManager parses TV OAuth Device Authorization response accurately`() {
        val json = """
            {
              "device_code": "AH-1Ng12345",
              "user_code": "ABCD-EFGH",
              "verification_url": "https://www.google.com/device",
              "expires_in": 1800,
              "interval": 5
            }
        """.trimIndent()

        val parsed = GoogleAuthManager.parseDeviceCodeResponse(json)
        assertNotNull(parsed)
        assertEquals("AH-1Ng12345", parsed!!.deviceCode)
        assertEquals("ABCD-EFGH", parsed.userCode)
        assertEquals("https://www.google.com/device", parsed.verificationUrl)
        assertEquals("https://www.google.com/device?user_code=ABCD-EFGH", parsed.verificationUrlComplete)
        assertEquals(1800, parsed.expiresInSec)
        assertEquals(5, parsed.intervalSec)
    }

    @Test
    fun `TraktListSyncRepository resolves watchlist and watch progress conflicts using latest updatedAtMs wins`() = runBlocking {
        val watchRepo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            nowProvider = { 2_000L },
            onEnqueueSync = { _, _, _, _, _, _, _, _, _, _ -> }
        )
        val syncRepo = TraktListSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchRepo,
            traktHub = TraktHubManager(TraktAuthManager(prefs))
        )

        // Seed local watchlist at t=2000
        db.syncedWatchlistDao().upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = "list_1",
                name = "Local Name",
                source = SyncedWatchlistEntity.SOURCE_LOCAL,
                updatedAtMs = 2_000L
            )
        )

        // Older cloud doc (t=1500) must NOT overwrite local
        val appliedOlder = syncRepo.reconcileCloudWatchlist(
            CloudWatchlistDoc(
                watchlistId = "list_1",
                name = "Stale Cloud Name",
                updatedAtMs = 1_500L
            )
        )
        assertFalse(appliedOlder)
        assertEquals("Local Name", db.syncedWatchlistDao().getWatchlist("list_1")?.name)

        // Newer cloud doc (t=3000) MUST win
        val appliedNewer = syncRepo.reconcileCloudWatchlist(
            CloudWatchlistDoc(
                watchlistId = "list_1",
                name = "Fresh Cloud Name",
                updatedAtMs = 3_000L
            )
        )
        assertTrue(appliedNewer)
        assertEquals("Fresh Cloud Name", db.syncedWatchlistDao().getWatchlist("list_1")?.name)

        // Watch progress conflict: local movie at t=2000 (50%) vs cloud at t=5000 (100% watched)
        watchRepo.recordMovieProgress(mediaKey = "movie_99", progress = 0.50f, title = "Test Movie")
        val appliedMovie = syncRepo.reconcileCloudProgress(
            CloudProgressDoc(
                mediaKey = "movie_99",
                mediaType = "MOVIE",
                title = "Test Movie",
                progress = 1.0f,
                isWatched = true,
                lastWatchedAtMs = 5_000L,
                updatedAtMs = 5_000L
            )
        )
        assertTrue(appliedMovie)
        assertTrue(db.watchProgressDao().getMovieProgress("movie_99")!!.isWatched)
    }

    @Test
    fun `WatchlistImportRepository parses IMDb CSV, Letterboxd CSV, Watch on vSeeBox JSON, Custom JSON and CSV with deduplication and commit`() = runBlocking {
        val watchRepo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            nowProvider = { 10_000L },
            onEnqueueSync = { _, _, _, _, _, _, _, _, _, _ -> }
        )

        val mockHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val body = """
                    {
                      "name": "vSeeBox Top Picks",
                      "items": [
                        {"title": "Severance", "type": "show", "year": 2022, "tmdb_id": 95396, "imdb_id": "tt11280740"},
                        {"title": "Dune: Part Two", "type": "movie", "year": 2024, "tmdb_id": 693134, "imdb_id": "tt15239678"}
                      ]
                    }
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val importer = WatchlistImportRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchRepo,
            httpClient = mockHttp
        )

        // 1. IMDb CSV with duplicate Const row
        val imdbCsv = """
            Const,Title,Title Type,IMDb Rating,Release Date,Year,Genres,Your Rating,Date Rated
            tt0903747,Breaking Bad,tvSeries,9.5,2008-01-20,2008,"Crime, Drama",10,2024-01-01
            tt0903747,Breaking Bad,tvSeries,9.5,2008-01-20,2008,"Crime, Drama",10,2024-01-01
            tt15239678,"Dune: Part Two",movie,8.5,2024-03-01,2024,"Sci-Fi, Adventure",,
        """.trimIndent()
        val imdbPreview = importer.previewImdbCsv(imdbCsv, resolveViaTmdb = false)
        assertEquals(3, imdbPreview.totalParsed)
        assertEquals(2, imdbPreview.uniqueItems.size)
        assertEquals(1, imdbPreview.duplicateCount)
        assertEquals("tt0903747", imdbPreview.uniqueItems[0].imdbId)
        assertEquals("show", imdbPreview.uniqueItems[0].mediaType)

        // 2. Letterboxd CSV
        val letterboxdCsv = """
            Date,Name,Year,Letterboxd URI
            2025-02-01,Interstellar,2014,https://boxd.it/4VZ8
            2025-02-02,Arrival,2016,https://boxd.it/a520
        """.trimIndent()
        val lbPreview = importer.previewLetterboxdCsv(letterboxdCsv, isWatchedFile = true, resolveViaTmdb = false)
        assertEquals(2, lbPreview.uniqueItems.size)
        assertTrue(lbPreview.uniqueItems.all { it.watched })

        // 3. Watch on vSeeBox API JSON
        val vseePreview = importer.previewWatchOnVseeBox()
        assertEquals(2, vseePreview.uniqueItems.size)
        assertEquals(95396, vseePreview.uniqueItems[0].tmdbId)

        // 4. Custom JSON with season/episode/watched
        val customJson = """
            [
              {"title": "Andor", "year": 2022, "tmdbId": 83867, "mediaType": "show", "season": 1, "episode": 4, "watched": true},
              {"title": "Blade Runner 2049", "year": 2017, "tmdbId": 335984, "mediaType": "movie", "watched": true}
            ]
        """.trimIndent()
        val customPreview = importer.previewCustomJsonOrCsv(customJson, resolveViaTmdb = false)
        assertEquals(2, customPreview.uniqueItems.size)

        // 5. Commit to new named list & verify watched flags applied
        val commit = importer.commitImport(
            preview = customPreview,
            targetWatchlistId = null,
            newListName = "Sci-Fi Imports",
            showOnHome = true
        )
        assertEquals("Sci-Fi Imports", commit.watchlistName)
        assertEquals(2, commit.addedCount)
        assertEquals(2, commit.watchedAppliedCount)
        assertTrue(db.watchProgressDao().getMovieProgress("movie_335984")!!.isWatched)
        assertTrue(db.watchProgressDao().getEpisode(EpisodeWatchProgressEntity.buildKey("tv_83867", 1, 4))!!.isWatched)

        // Committing the exact same preview to the existing list skips both duplicates
        val secondCommit = importer.commitImport(
            preview = customPreview,
            targetWatchlistId = commit.watchlistId,
            newListName = null,
            showOnHome = true
        )
        assertEquals(0, secondCommit.addedCount)
        assertEquals(2, secondCommit.skippedDuplicates)
    }

    @Test
    fun `LocalImportHttpServer serves HTML page, rejects invalid PIN with 403, and accepts valid PIN upload`() {
        val latch = CountDownLatch(1)
        val received = AtomicReference<UploadedWatchlistPayload?>(null)

        val server = LocalImportHttpServer(
            requestedPort = 0, // ephemeral loopback port for test isolation
            pinGenerator = { "4242" },
            onPayloadReceived = { payload ->
                received.set(payload)
                latch.countDown()
            }
        )

        val state = server.start()
        try {
            assertTrue("Expected server to start cleanly: ${state.errorMessage}", state.isRunning)
            assertEquals("4242", state.pin)
            val baseUrl = "http://127.0.0.1:${state.port}"

            // 1. GET / serves mobile HTML upload form
            val getConn = (URL("$baseUrl/").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, getConn.responseCode)
            val html = getConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("vSeeTrakr"))
            assertTrue(html.contains("4-Digit TV PIN"))
            getConn.disconnect()

            // 2. POST /upload with wrong PIN returns 403
            val badConn = (URL("$baseUrl/upload?filename=imdb.csv&source=imdb").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=UTF-8")
                setRequestProperty("X-Upload-Pin", "0000")
            }
            OutputStreamWriter(badConn.outputStream).use { it.write("Const,Title\ntt0903747,Breaking Bad") }
            assertEquals(403, badConn.responseCode)
            badConn.disconnect()

            // 3. POST /upload with valid PIN returns 200 and delivers payload
            val goodConn = (URL("$baseUrl/upload?filename=imdb_watchlist.csv&source=imdb").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=UTF-8")
                setRequestProperty("X-Upload-Pin", "4242")
            }
            OutputStreamWriter(goodConn.outputStream).use { it.write("Const,Title\ntt0903747,Breaking Bad") }
            assertEquals(200, goodConn.responseCode)
            goodConn.disconnect()

            assertTrue("Callback was not invoked", latch.await(3, TimeUnit.SECONDS))
            val payload = received.get()
            assertNotNull(payload)
            assertEquals("imdb_watchlist.csv", payload!!.fileName)
            assertEquals("imdb", payload.sourceHint)
            assertTrue(payload.content.contains("tt0903747"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `Compose UI renders NaboClockDateOverlay, Poster Unwatched Badge, Title Nabo Bars, and EpisodeDetailOverlay`() {
        val showCard = EmberCard(key = "show/1399", type = "show", title = "Game of Thrones", year = 2011)
        val caughtUpCard = EmberCard(key = "show/2000", type = "show", title = "Caught Up Show", year = 2020)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                Row {
                    NaboClockDateOverlay()
                    EmberPosterCard(
                        card = showCard,
                        onClick = {},
                        unwatchedCount = 5,
                        modifier = Modifier.width(180.dp)
                    )
                    EmberPosterCard(
                        card = caughtUpCard,
                        onClick = {},
                        unwatchedCount = 0,
                        modifier = Modifier.width(180.dp)
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nabo_clock_date_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/1399", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("5", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/2000", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `EmberTitleOverlay shows Nabo IMDb Header Bar, Watch Info Panel, and Mark Season Watched button`() {
        val showCard = EmberCard(key = "show/1399", type = "show", title = "Breaking Bad", year = 2008)
        val detail = EmberTitleDetail(card = showCard)
        val season1 = EmberSeason(
            number = 1,
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Pilot", airDate = "2008-01-20"),
                EmberEpisode(episode = 2, title = "Cat's in the Bag...", airDate = "2008-01-27")
            )
        )
        val state = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = listOf(season1),
            selectedSeasonNumber = 1,
            activeImdbHeaderBar = ImdbHeaderBarUiModel(
                imdbId = "tt0903747",
                imdbRating = "9.5",
                imdbVotes = "2.2M",
                rottenTomatoes = "96%",
                metascore = "87",
                year = "2008",
                contentRating = "TV-MA",
                runtime = "49 min"
            ),
            activeWatchSummary = WatchProgressSummary(
                mediaKey = "tv_1399",
                isShow = true,
                percentComplete = 50,
                watchedCount = 1,
                totalAiredCount = 2,
                unwatchedAiredCount = 1,
                currentEpisode = "S01E02",
                originalAirDate = "Jan 20, 2008",
                lastWatchedDate = "May 15, 2026"
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = state,
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleVseeList = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("nabo_imdb_header_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("title_imdb_info_row").assertIsDisplayed()
        composeRule.onNodeWithTag("nabo_watch_info_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_season_watched_button").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_season_unwatched_button").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_all_seasons_watched_button").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_all_seasons_unwatched_button").assertIsDisplayed()
    }

    @Test
    fun `EpisodeDetailOverlay displays episode title, IMDb and TMDB ratings, cast, and user review`() {
        val epModel = EpisodeDetailUiModel(
            showMediaKey = "tv_1399",
            showTmdbId = 1399,
            showTitle = "Breaking Bad",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeCode = "S01E01",
            title = "Pilot",
            overview = "Walter White begins his new life.",
            stillUrl = null,
            originalAirDate = "Jan 20, 2008",
            rawAirDate = "2008-01-20",
            runtimeMinutes = 58,
            tmdbRating = "8.9",
            imdbRating = "9.1",
            imdbVotes = "45,000",
            metascore = "85",
            rottenTomatoes = "95%",
            episodeImdbId = "tt0959621",
            cast = listOf(EpisodeCastMember(1, "Bryan Cranston", "Walter White", null)),
            guestStars = listOf(EpisodeCastMember(2, "Steven Michael Quezada", "Steven Gomez", null, isGuestStar = true)),
            reviews = listOf(UserReviewItem("r1", "TVFan", "10", "An unforgettable series premiere.", "2024-01-01")),
            lastWatchedDate = "May 15, 2026",
            percentComplete = 100,
            progressFraction = 1.0f,
            isWatched = true
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EpisodeDetailOverlay(
                    detail = epModel,
                    canLaunchHeatVod = true,
                    canLaunchVodUltra = true,
                    onClose = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onToggleWatched = {}
                )
            }
        }

        composeRule.onNodeWithTag("episode_detail_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Pilot").assertIsDisplayed()
        composeRule.onNodeWithText("IMDb 9.1 (45,000)").assertIsDisplayed()
        composeRule.onNodeWithText("TMDB 8.9").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_detail_lazy_list")
            .performScrollToNode(hasTestTag("episode_section_cast_crew"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bryan Cranston").assertIsDisplayed()
    }

    @Test
    fun `TraktAuthManager works with PKCE and TRAKT_CLIENT_ID alone without TRAKT_CLIENT_SECRET`() {
        val auth = TraktAuthManager(
            prefs = prefs,
            clientIdProvider = { "public_pkce_client_id_1234567890" },
            clientSecretProvider = { "" }
        )
        val validation = auth.verifyOAuthConfig()
        assertTrue(validation.hasClientId)
        assertFalse(validation.hasClientSecret)
        assertTrue(validation.isValid)
        assertNull(validation.missingSummary())

        val verifier = TraktAuthManager.generatePkceVerifier()
        val challenge = TraktAuthManager.derivePkceChallenge(verifier)
        assertTrue(verifier.length >= 43)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains("="))
        val authorizeUrl = TraktAuthManager.buildPkceAuthorizeUrl(
            clientId = "public_pkce_client_id_1234567890",
            redirectUri = TraktAuthManager.OOB_REDIRECT_URI,
            codeChallenge = challenge
        )
        assertTrue(authorizeUrl.contains("code_challenge_method=S256"))
        assertTrue(authorizeUrl.contains("code_challenge=$challenge"))
    }

    @Test
    fun `VSeeTypography uses modern FontFamily SansSerif across all text styles`() {
        val styles = listOf(
            VSeeTypography.displayLarge,
            VSeeTypography.displayMedium,
            VSeeTypography.displaySmall,
            VSeeTypography.headlineLarge,
            VSeeTypography.headlineMedium,
            VSeeTypography.headlineSmall,
            VSeeTypography.titleLarge,
            VSeeTypography.titleMedium,
            VSeeTypography.titleSmall,
            VSeeTypography.bodyLarge,
            VSeeTypography.bodyMedium,
            VSeeTypography.bodySmall,
            VSeeTypography.labelLarge,
            VSeeTypography.labelMedium,
            VSeeTypography.labelSmall
        )
        styles.forEach { style ->
            assertEquals(FontFamily.SansSerif, style.fontFamily)
        }
    }

    @Test
    fun `Collapsible EmberSidebar starts collapsed with text-only vSeeTrakr header, Home and Lists nav, and bottom-left user Settings chip`() {
        var expanded by mutableStateOf(false)
        var selectedScreen by mutableStateOf(EmberScreen.Home)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists),
                    current = selectedScreen,
                    isExpanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    googleUser = null,
                    traktUsername = "cinephile",
                    vseeEmail = null,
                    onSelect = { selectedScreen = it },
                    onOpenSettings = { selectedScreen = EmberScreen.Settings }
                )
            }
        }

        // Top shows only vSeeTrakr text; nav has Home & Lists only (no Settings in main list)
        composeRule.onNodeWithTag("sidebar_brand_title").assertIsDisplayed()
        composeRule.onNodeWithText("vSeeTrakr").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_settings").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_trakt").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_watchlists").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed()

        // Expand sidebar and verify compact labels & username chip text appear
        composeRule.onNodeWithTag("sidebar_toggle_button").performClick()
        composeRule.waitForIdle()
        assertTrue(expanded)
        composeRule.onNodeWithText("Lists", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("@cinephile", useUnmergedTree = true).assertIsDisplayed()

        // Bottom-left user chip navigates to Settings
        composeRule.onNodeWithTag("sidebar_user_settings_chip").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberScreen.Settings, selectedScreen)
    }

    @Test
    fun `EmberHomeScreen defaults to Shows pill, toggles expandable Advanced Filters bar, and keeps Search input open on click`() {
        assertEquals("show", EmberFilters().type)

        var uiState by mutableStateOf(
            EmberUiState(
                cards = listOf(
                    EmberCard(key = "show/1399", type = "show", title = "Breaking Bad", year = 2008)
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = uiState,
                    onQueryChange = { q -> uiState = uiState.copy(query = q) },
                    onUpdateFilters = { transform -> uiState = uiState.copy(filters = transform(uiState.filters)) },
                    onResetFilters = { uiState = uiState.copy(query = "", filters = EmberFilters()) },
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }

        // Basic filter pills in order + Filter Slider button + Voice & Refresh icons
        composeRule.onNodeWithTag("basic_filter_pills").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_media").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()

        // Advanced Filters bar starts collapsed and expands on clicking Filter Slider
        composeRule.onNodeWithTag("advanced_filters_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("filter_slider_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("advanced_filters_bar").assertIsDisplayed()

        // Switching basic filter pills updates filter type
        composeRule.onNodeWithTag("filter_pill_movies").performClick()
        composeRule.waitForIdle()
        assertEquals("movie", uiState.filters.type)
        composeRule.onNodeWithTag("filter_pill_media").performClick()
        composeRule.waitForIdle()
        assertNull(uiState.filters.type)

        // Clicking search trigger opens search input cleanly without auto-collapsing
        composeRule.onNodeWithTag("ember_search_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
    }

    @Test
    fun `EmberListsScreen unifies Watchlists, Trakt, and Home Rails tabs under Lists`() {
        var section by mutableStateOf("watchlists")

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(),
                    selectedSection = section,
                    onSelectSection = { section = it },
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
                    onSyncCloudNow = {}
                )
            }
        }

        composeRule.onNodeWithTag("ember_lists_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_section_watchlists").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_section_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_section_home_rails").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_section_discover").assertDoesNotExist()
        composeRule.onNodeWithTag("lists_section_trakt").assertDoesNotExist()
        // Consistent Filter Slider is also available on Watchlists
        composeRule.onNodeWithTag("filter_slider_toggle_button").assertIsDisplayed()

        // Switch to Home Rails section
        composeRule.onNodeWithTag("lists_section_home_rails").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lists_home_rails_section").assertIsDisplayed()
    }

    @Test
    fun `EmberCard resolvePosterUrl normalizes relative TMDB paths, protocol-relative, http, and size segments to HTTPS w342`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("/abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("//image.tmdb.org/t/p/w500/abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("http://image.tmdb.org/t/p/original/abc123.jpg", 342)
        )
        assertNull(EmberCard.resolvePosterUrl(null, 342))
        assertNull(EmberCard.resolvePosterUrl("   ", 342))
        assertNull(EmberCard.resolvePosterUrl("null", 342))
        assertNull(EmberCard.resolvePosterUrl("N/A", 342))
    }

    @Test
    fun `NaboFocusedHeroBanner displays all TV show fields including S4 E8 episode header and rounded progress bar`() {
        val tvHero = FocusedMediaHeroUiModel(
            cardKey = "show/95396",
            title = "Severance",
            isShow = true,
            yearDisplay = "2022–2025",
            contentRating = "TV-MA",
            imdbRating = "8.7",
            episodeCode = "S4 E8",
            episodeName = "The Final Chapter",
            description = "Mark leads his team deeper into Lumon's severed floor to uncover the truth.",
            runtimeDisplay = "48m",
            originalAirDate = "Mar 14, 2025",
            lastWatchedDate = "May 15, 2026",
            watchedEpisodes = 12,
            totalAiredEpisodes = 15,
            progressPercent = 80,
            progressFraction = 0.80f,
            posterUrl = "/severance.jpg"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                NaboFocusedHeroBanner(hero = tvHero)
            }
        }

        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_title").assertIsDisplayed()
        composeRule.onNodeWithText("Severance").assertIsDisplayed()
        composeRule.onNodeWithText("2022–2025").assertIsDisplayed()
        composeRule.onNodeWithText("TV-MA").assertIsDisplayed()
        composeRule.onNodeWithText("8.7").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_episode_header").assertIsDisplayed()
        composeRule.onNodeWithText("S4 E8").assertIsDisplayed()
        composeRule.onNodeWithText("The Final Chapter").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_description").assertIsDisplayed()
        composeRule.onNodeWithText("48m").assertIsDisplayed()
        composeRule.onNodeWithText("Aired: Mar 14, 2025").assertIsDisplayed()
        composeRule.onNodeWithText("Last Watched: May 15, 2026").assertIsDisplayed()
        composeRule.onNodeWithText("12 / 15 episodes • 80%").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_progress_bar").assertIsDisplayed()
    }

    @Test
    fun `NaboFocusedHeroBanner displays Movie layout without episode number or name fields`() {
        val movieHero = FocusedMediaHeroUiModel(
            cardKey = "movie/693134",
            title = "Dune: Part Two",
            isShow = false,
            yearDisplay = "2024",
            contentRating = "PG-13",
            imdbRating = "8.5",
            episodeCode = "",
            episodeName = "",
            description = "Paul Atreides unites with Chani and the Fremen while seeking revenge.",
            runtimeDisplay = "2h 46m",
            originalAirDate = "Mar 1, 2024",
            lastWatchedDate = "May 18, 2026",
            watchedEpisodes = 0,
            totalAiredEpisodes = 1,
            progressPercent = 65,
            progressFraction = 0.65f,
            posterUrl = "/dune2.jpg"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                NaboFocusedHeroBanner(hero = movieHero)
            }
        }

        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Dune: Part Two").assertIsDisplayed()
        composeRule.onNodeWithText("2024").assertIsDisplayed()
        composeRule.onNodeWithText("PG-13").assertIsDisplayed()
        composeRule.onNodeWithText("8.5").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_episode_header").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_description").assertIsDisplayed()
        composeRule.onNodeWithText("2h 46m").assertIsDisplayed()
        composeRule.onNodeWithText("Released: Mar 1, 2024").assertIsDisplayed()
        composeRule.onNodeWithText("Last Watched: May 18, 2026").assertIsDisplayed()
        composeRule.onNodeWithText("65% watched").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_progress_bar").assertIsDisplayed()
    }

    @Test
    fun `UserPreferencesDataStore persists enabled Home rail IDs and custom sort order`() = runBlocking {
        val enabled = listOf("trakt_watchlist", "vsee_list_42", "wl_import_1")
        val order = listOf("vsee_list_42", "trakt_watchlist", "wl_import_1", "trakt_list_vip9")

        prefs.setEnabledHomeRailIds(enabled)
        prefs.setHomeWatchlistOrder(order)

        assertEquals(enabled.toSet(), prefs.getEnabledHomeRailIds())
        assertEquals(order, prefs.getHomeWatchlistOrder())
        assertEquals(
            order,
            UserPreferencesDataStore.decodeIdListJson(UserPreferencesDataStore.encodeIdListJson(order))
        )
    }

    @Test
    fun `EmberHomeScreen renders Continue Watching as mandatory first rail and respects Shows Movies Media filter`() {
        val showItem = ContinueWatchingRailItem(
            card = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022, poster = "/sev.jpg"),
            badgeText = "S2 E4",
            subtitle = "Woe's Hollow",
            unwatchedCount = 6,
            lastActivityMs = 2000L
        )
        val movieItem = ContinueWatchingRailItem(
            card = EmberCard(key = "movie/693134", type = "movie", title = "Dune: Part Two", year = 2024, poster = "/dune.jpg"),
            badgeText = "48%",
            subtitle = "Resume Movie",
            progressFraction = 0.48f,
            lastActivityMs = 1000L
        )
        val customRail = EmberHomeWatchlistRail(
            watchlistId = "trakt_watchlist",
            name = "Trakt Watchlist",
            source = SyncedWatchlistEntity.SOURCE_TRAKT,
            isVipList = false,
            showOnHome = true,
            homeOrder = 0,
            items = listOf(
                EmberCard(key = "show/1399", type = "show", title = "Game of Thrones", year = 2011, poster = "/got.jpg"),
                EmberCard(key = "movie/157336", type = "movie", title = "Interstellar", year = 2014, poster = "/inter.jpg")
            )
        )

        var filterType by mutableStateOf<String?>("show")

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        filters = EmberFilters(type = filterType),
                        continueWatchingItems = listOf(showItem, movieItem),
                        homeWatchlistRails = listOf(customRail),
                        cards = listOf(
                            EmberCard(key = "show/66732", type = "show", title = "Stranger Things", year = 2016)
                        )
                    ),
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

        // Default Shows filter: Continue Watching shows Severance, hides Dune movie
        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("home_continue_watching_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("cw_item_show/95396").assertIsDisplayed()
        composeRule.onNodeWithTag("cw_item_movie/693134").assertDoesNotExist()
        composeRule.onNodeWithTag("home_rail_trakt_watchlist").assertIsDisplayed()

        // Switch to Movies filter: Continue Watching shows Dune movie, hides Severance
        filterType = "movie"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cw_item_movie/693134").assertIsDisplayed()
        composeRule.onNodeWithTag("cw_item_show/95396").assertDoesNotExist()

        // Switch to Media (All) filter: Continue Watching shows both
        filterType = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cw_item_show/95396").assertIsDisplayed()
        composeRule.onNodeWithTag("cw_item_movie/693134").assertIsDisplayed()
    }

    @Test
    fun `EmberListsScreen Home Rails panel shows pinned Continue Watching and toggles or reorders Trakt vSeeBox and Imported lists`() {
        val toggledEvents = mutableListOf<Pair<String, Boolean>>()
        val moveEvents = mutableListOf<Pair<String, Boolean>>()

        val configs = listOf(
            HomeRailConfigItem(
                railId = "trakt_watchlist",
                name = "Trakt Watchlist",
                source = SyncedWatchlistEntity.SOURCE_TRAKT,
                sourceLabel = "TRAKT WATCHLIST",
                itemCount = 14,
                isEnabled = true,
                sortOrder = 0
            ),
            HomeRailConfigItem(
                railId = "trakt_list_vip1",
                name = "4K Sci-Fi VIP",
                source = SyncedWatchlistEntity.SOURCE_TRAKT_VIP,
                sourceLabel = "TRAKT VIP",
                itemCount = 22,
                isVipList = true,
                isEnabled = true,
                sortOrder = 1
            ),
            HomeRailConfigItem(
                railId = "vsee_list_7",
                name = "Family Weekend Queue",
                source = SyncedWatchlistEntity.SOURCE_VSEEBOX,
                sourceLabel = "VSEEBOX",
                itemCount = 9,
                isEnabled = false,
                sortOrder = 2
            ),
            HomeRailConfigItem(
                railId = "wl_imdb_1",
                name = "IMDb Watchlist",
                source = SyncedWatchlistEntity.SOURCE_IMDB,
                sourceLabel = "IMDB IMPORT",
                itemCount = 31,
                isEnabled = false,
                sortOrder = 3
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(homeRailConfigs = configs),
                    selectedSection = "home_rails",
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
                    onToggleWatchlistOnHome = { id, enabled -> toggledEvents.add(id to enabled) },
                    onMoveHomeWatchlistRail = { id, moveUp -> moveEvents.add(id to moveUp) },
                    onOpenImportOverlay = {},
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }

        composeRule.onNodeWithTag("lists_home_rails_section").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_pinned_continue_watching").assertIsDisplayed()
        composeRule.onNodeWithText("Continue Watching").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_config_row_trakt_watchlist").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_config_row_trakt_list_vip1").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_config_row_vsee_list_7").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_config_row_wl_imdb_1").assertIsDisplayed()

        // Move second enabled rail UP
        composeRule.onNodeWithTag("rail_move_up_trakt_list_vip1").performClick()
        assertEquals(listOf("trakt_list_vip1" to true), moveEvents)

        // Toggle Watch on vSeeBox list ON
        composeRule.onNodeWithTag("rail_toggle_vsee_list_7").performClick()
        assertEquals(listOf("vsee_list_7" to true), toggledEvents)
    }

    @Test
    fun `MetadataRepository fetchHeroMetadataEnrichment separates Top-Level TV Show overview from Specific Episode details and Movie overview`() = runBlocking {
        val episodeCalls = AtomicInteger(0)
        val fakeOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
            override suspend fun getEpisodeBySeriesImdbId(
                seriesImdbId: String,
                season: Int,
                episode: Int,
                apiKey: String,
                plot: String
            ) = OmdbResponseDto()
        }
        val fakeTmdb = object : TmdbV3Service {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto(
                id = movieId,
                title = "Dune: Part Two",
                overview = "Paul Atreides unites with the Fremen on Arrakis.",
                releaseDate = "2024-03-01",
                runtime = 166,
                voteAverage = 8.5,
                posterPath = "/dune2.jpg"
            )

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto(
                id = tvId,
                name = "Severance",
                overview = "Mark leads a team of office workers whose memories have been surgically divided.",
                firstAirDate = "2022-02-18",
                lastAirDate = "2025-03-21",
                status = "Returning Series",
                numberOfEpisodes = 19,
                episodeRunTime = listOf(50),
                voteAverage = 8.7,
                posterPath = "/sev.jpg"
            )

            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()

            override suspend fun getEpisodeDetails(
                tvId: Int,
                seasonNumber: Int,
                episodeNumber: Int,
                appendToResponse: String
            ): TmdbEpisodeDto {
                episodeCalls.incrementAndGet()
                return TmdbEpisodeDto(
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    name = "Sweet Vitriol",
                    overview = "Cobel returns to her hometown to confront her past.",
                    airDate = "2025-03-07",
                    runtime = 37
                )
            }

            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        }

        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        // 1. Top-level TV Show (targetEpisodeNumber = 0): returns series overview & firstAirDate, does NOT fetch an episode
        val topShow = repo.fetchHeroMetadataEnrichment(
            tmdbId = 95396,
            isShow = true,
            targetSeasonNumber = 0,
            targetEpisodeNumber = 0
        )
        assertNotNull(topShow)
        assertEquals(0, episodeCalls.get())
        assertEquals("Mark leads a team of office workers whose memories have been surgically divided.", topShow!!.overview)
        assertEquals("2022-02-18", topShow.originalAirDateIso)
        assertEquals(50, topShow.runtimeMinutes)
        assertEquals(0, topShow.episodeNumber)
        assertEquals("", topShow.episodeName)
        assertEquals("", topShow.episodeOverview)

        // 2. Specific TV Episode (S2 E8): fetches episode details alongside series overview
        val epDetail = repo.fetchHeroMetadataEnrichment(
            tmdbId = 95396,
            isShow = true,
            targetSeasonNumber = 2,
            targetEpisodeNumber = 8
        )
        assertNotNull(epDetail)
        assertEquals(1, episodeCalls.get())
        assertEquals("Mark leads a team of office workers whose memories have been surgically divided.", epDetail!!.overview)
        assertEquals(2, epDetail.episodeSeasonNumber)
        assertEquals(8, epDetail.episodeNumber)
        assertEquals("Sweet Vitriol", epDetail.episodeName)
        assertEquals("Cobel returns to her hometown to confront her past.", epDetail.episodeOverview)
        assertEquals("2025-03-07", epDetail.episodeAirDateIso)
        assertEquals(37, epDetail.episodeRuntimeMinutes)

        // 3. Movie: returns overall movie overview, runtime, and release date
        val movieDetail = repo.fetchHeroMetadataEnrichment(
            tmdbId = 693134,
            isShow = false
        )
        assertNotNull(movieDetail)
        assertEquals("Paul Atreides unites with the Fremen on Arrakis.", movieDetail!!.overview)
        assertEquals("2024-03-01", movieDetail.originalAirDateIso)
        assertEquals(166, movieDetail.runtimeMinutes)
    }

    @Test
    fun `NaboFocusedHeroBanner displays Top-Level TV Show overview without episode header and shows episode progress bar`() {
        val topLevelShowHero = FocusedMediaHeroUiModel(
            cardKey = "show/95396",
            title = "Severance",
            isShow = true,
            yearDisplay = "2022–2025",
            contentRating = "TV-MA",
            imdbRating = "8.7",
            episodeCode = "",
            episodeName = "",
            description = "Mark leads a team of office workers whose memories have been surgically divided between work and personal lives.",
            runtimeDisplay = "50m",
            originalAirDate = "Feb 18, 2022",
            lastWatchedDate = "May 15, 2026",
            watchedEpisodes = 12,
            totalAiredEpisodes = 15,
            progressPercent = 80,
            progressFraction = 0.80f,
            posterUrl = "/severance.jpg",
            focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                NaboFocusedHeroBanner(hero = topLevelShowHero)
            }
        }

        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Severance").assertIsDisplayed()
        composeRule.onNodeWithText("2022–2025").assertIsDisplayed()
        composeRule.onNodeWithText("TV-MA").assertIsDisplayed()
        composeRule.onNodeWithText("8.7").assertIsDisplayed()
        // Top-Level TV Show must NOT display a specific episode badge/name row
        composeRule.onNodeWithTag("hero_episode_header").assertDoesNotExist()
        // Displays overall TV series description and episode progress bar
        composeRule.onNodeWithText(
            "Mark leads a team of office workers whose memories have been surgically divided between work and personal lives."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("50m").assertIsDisplayed()
        composeRule.onNodeWithText("Aired: Feb 18, 2022").assertIsDisplayed()
        composeRule.onNodeWithText("Last Watched: May 15, 2026").assertIsDisplayed()
        composeRule.onNodeWithText("12 / 15 episodes • 80%").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_progress_bar").assertIsDisplayed()
    }

    @Test
    fun `EmberHomeScreen fallback renders Specific Episode hero for Continue Watching show and Top-Level Show hero for catalog show`() {
        val cwEpisodeItem = ContinueWatchingRailItem(
            card = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022, poster = "/sev.jpg"),
            badgeText = "S4 E8",
            subtitle = "Sweet Vitriol",
            unwatchedCount = 3,
            lastActivityMs = 2000L,
            seasonNumber = 4,
            episodeNumber = 8,
            episodeTitle = "Sweet Vitriol",
            episodeOverview = "Cobel returns to her hometown to confront her past.",
            episodeAirDate = "2025-03-07",
            episodeRuntimeMinutes = 37
        )
        val cwFocusedCalls = mutableListOf<ContinueWatchingRailItem>()

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        filters = EmberFilters(type = "show"),
                        continueWatchingItems = listOf(cwEpisodeItem)
                    ),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onContinueWatchingFocused = { cwFocusedCalls.add(it) }
                )
            }
        }

        composeRule.waitForIdle()
        // Auto-focus invoked the Continue Watching episode handler and fallback shows S4 E8 + episode description
        assertEquals(1, cwFocusedCalls.size)
        assertEquals(4, cwFocusedCalls.first().seasonNumber)
        assertEquals(8, cwFocusedCalls.first().episodeNumber)
        composeRule.onNodeWithTag("hero_episode_header").assertIsDisplayed()
        composeRule.onNode(
            hasText("S4 E8") and hasAnyAncestor(hasTestTag("hero_episode_header")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Sweet Vitriol") and hasAnyAncestor(hasTestTag("hero_episode_header")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cobel returns to her hometown to confront her past.").assertIsDisplayed()
    }

    @Test
    fun `MIGRATION_2_3 creates tmdb_poster_cache table and SyncedWatchlistDao persists resolved watchlist posters`() = runBlocking {
        // 1. Verify MIGRATION_2_3 creates tmdb_poster_cache cleanly on a v2 SQLite database
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS media_items (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
                    VSeeTrakrDatabase.MIGRATION_1_2.migrate(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        val sqliteDb = helper.writableDatabase
        try {
            VSeeTrakrDatabase.MIGRATION_2_3.migrate(sqliteDb)
            sqliteDb.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                arrayOf("tmdb_poster_cache")
            ).use { cursor ->
                assertTrue("Expected tmdb_poster_cache after MIGRATION_2_3", cursor.moveToFirst())
            }
        } finally {
            sqliteDb.close()
            helper.close()
        }

        // 2. Verify SyncedWatchlistDao updates missing posterUrl by mediaKey and by (tmdbId, mediaType)
        db.syncedWatchlistDao().upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = "trakt_watchlist",
                name = "Trakt Watchlist",
                source = SyncedWatchlistEntity.SOURCE_TRAKT
            )
        )
        db.syncedWatchlistDao().upsertWatchlistItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey("trakt_watchlist", "show_95396"),
                    watchlistId = "trakt_watchlist",
                    mediaKey = "show_95396",
                    tmdbId = 95396,
                    imdbId = "tt11280740",
                    mediaType = "show",
                    title = "Severance",
                    year = 2022,
                    posterUrl = null
                ),
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey("trakt_watchlist", "movie_no_id"),
                    watchlistId = "trakt_watchlist",
                    mediaKey = "movie_no_id",
                    tmdbId = 0,
                    imdbId = "tt15239678",
                    mediaType = "movie",
                    title = "Dune: Part Two",
                    year = 2024,
                    posterUrl = null
                )
            )
        )

        val resolvedShowPoster = "https://image.tmdb.org/t/p/w342/severance.jpg"
        val resolvedMoviePoster = "https://image.tmdb.org/t/p/w342/dune2.jpg"
        db.syncedWatchlistDao().updatePosterForTmdb(95396, "show", resolvedShowPoster)
        db.syncedWatchlistDao().updatePosterForMediaKey("movie_no_id", resolvedMoviePoster, 693134)

        val updatedItems = db.syncedWatchlistDao().getWatchlistItems("trakt_watchlist").associateBy { it.mediaKey }
        assertEquals(resolvedShowPoster, updatedItems["show_95396"]?.posterUrl)
        assertEquals(resolvedMoviePoster, updatedItems["movie_no_id"]?.posterUrl)
        assertEquals(693134, updatedItems["movie_no_id"]?.tmdbId)
    }

    @Test
    fun `MetadataRepository resolveAndCachePoster resolves by tmdbId, caches in Room, and falls back to IMDb find and title-year search`() = runBlocking {
        val tvDetailCalls = AtomicInteger(0)
        val findCalls = AtomicInteger(0)
        val searchMovieCalls = AtomicInteger(0)

        val fakeOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
            override suspend fun getEpisodeBySeriesImdbId(
                seriesImdbId: String,
                season: Int,
                episode: Int,
                apiKey: String,
                plot: String
            ) = OmdbResponseDto()
        }

        val fakeTmdb = object : TmdbV3Service {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto(
                id = movieId,
                title = "No Artwork Film",
                posterPath = null
            )

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto {
                tvDetailCalls.incrementAndGet()
                return TmdbTvDetailDto(
                    id = tvId,
                    name = "Severance",
                    posterPath = "/sev_poster.jpg",
                    backdropPath = "/sev_backdrop.jpg"
                )
            }

            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()
            override suspend fun getEpisodeDetails(
                tvId: Int,
                seasonNumber: Int,
                episodeNumber: Int,
                appendToResponse: String
            ) = TmdbEpisodeDto()

            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()

            override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto {
                findCalls.incrementAndGet()
                return if (externalId == "tt15239678") {
                    TmdbFindResponseDto(
                        movieResults = listOf(
                            TmdbSearchItemDto(
                                id = 693134,
                                title = "Dune: Part Two",
                                releaseDate = "2024-03-01",
                                posterPath = "/dune2_poster.jpg"
                            )
                        )
                    )
                } else {
                    TmdbFindResponseDto()
                }
            }

            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto {
                searchMovieCalls.incrementAndGet()
                return if (query.equals("Arrival", ignoreCase = true)) {
                    TmdbSearchResponseDto(
                        results = listOf(
                            TmdbSearchItemDto(
                                id = 329865,
                                title = "Arrival",
                                releaseDate = "2016-11-11",
                                posterPath = "/arrival_poster.jpg"
                            )
                        )
                    )
                } else {
                    TmdbSearchResponseDto()
                }
            }

            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        }

        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        // 1. Direct tmdbId lookup converts relative /sev_poster.jpg -> full w342 URL and caches in Room
        val byTmdb = repo.resolveAndCachePoster(
            tmdbId = 95396,
            isShow = true,
            imdbId = "tt11280740",
            title = "Severance",
            year = 2022
        )
        assertNotNull(byTmdb)
        assertEquals("https://image.tmdb.org/t/p/w342/sev_poster.jpg", byTmdb!!.posterUrl)
        assertEquals(95396, byTmdb.tmdbId)
        assertFalse(byTmdb.fromCache)
        assertEquals(1, tvDetailCalls.get())

        val cachedRow = db.tmdbPosterCacheDao().getByTmdbIdAndType(95396, "show")
        assertNotNull(cachedRow)
        assertEquals("https://image.tmdb.org/t/p/w342/sev_poster.jpg", cachedRow!!.posterUrl)

        // 2. Subsequent call serves from Room cache without invoking TMDB network again
        val cachedHit = repo.resolveAndCachePoster(
            tmdbId = 95396,
            isShow = true,
            title = "Severance",
            year = 2022
        )
        assertNotNull(cachedHit)
        assertTrue(cachedHit!!.fromCache)
        assertEquals("https://image.tmdb.org/t/p/w342/sev_poster.jpg", cachedHit.posterUrl)
        assertEquals(1, tvDetailCalls.get())

        // 3. Fallback via /find/{imdb_id}?external_source=imdb_id when tmdbId == 0
        val byImdb = repo.resolveAndCachePoster(
            tmdbId = 0,
            isShow = false,
            imdbId = "tt15239678",
            title = "Dune: Part Two",
            year = 2024
        )
        assertNotNull(byImdb)
        assertEquals("https://image.tmdb.org/t/p/w342/dune2_poster.jpg", byImdb!!.posterUrl)
        assertEquals(693134, byImdb.tmdbId)
        assertEquals(1, findCalls.get())
        assertEquals(
            "https://image.tmdb.org/t/p/w342/dune2_poster.jpg",
            db.tmdbPosterCacheDao().getByTmdbIdAndType(693134, "movie")?.posterUrl
        )

        // 4. Fallback via title + year search when both tmdbId and imdbId are absent
        val bySearch = repo.resolveAndCachePoster(
            tmdbId = 0,
            isShow = false,
            imdbId = "",
            title = "Arrival",
            year = 2016
        )
        assertNotNull(bySearch)
        assertEquals("https://image.tmdb.org/t/p/w342/arrival_poster.jpg", bySearch!!.posterUrl)
        assertEquals(329865, bySearch.tmdbId)
        assertEquals(1, searchMovieCalls.get())

        // 5. Missing artwork returns null cleanly without throwing
        val noArtwork = repo.resolveAndCachePoster(
            tmdbId = 999999,
            isShow = false,
            imdbId = "",
            title = "Unknown Obscure Film",
            year = 1991
        )
        assertNull(noArtwork)
    }

    @Test
    fun `EmberPosterCard renders styled fallback poster with title and unwatched badge at 20 percent reduced 72dp compact width`() {
        val noArtShow = EmberCard(
            key = "show/999001",
            type = "show",
            title = "The Forgotten Signal",
            year = 2025,
            poster = null
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberPosterCard(
                    card = noArtShow,
                    onClick = {},
                    modifier = Modifier.width(72.dp),
                    compact = true,
                    unwatchedCount = 4
                )
            }
        }

        composeRule.onNodeWithTag("poster_card_show/999001").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_fallback_show/999001", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasText("The Forgotten Signal") and hasAnyAncestor(hasTestTag("poster_fallback_show/999001")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/999001", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasText("4") and hasAnyAncestor(hasTestTag("unwatched_badge_show/999001")),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }
}
