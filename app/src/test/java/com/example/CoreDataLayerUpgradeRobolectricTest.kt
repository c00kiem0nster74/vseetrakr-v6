package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedEpisodeEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbApi
import com.example.data.remote.OmdbRatingItemDto
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbApi
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbReleaseDateCountryDto
import com.example.data.remote.TmdbReleaseDateEntryDto
import com.example.data.remote.TmdbReleaseDatesWrapperDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonBriefDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktMediaItem
import com.example.data.remote.WatchOnVseeBoxApi
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.EpisodeMetadataSeed
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.MediaHubRepository
import com.example.data.repository.MetadataRepository
import com.example.data.repository.SeasonalHoliday
import com.example.data.repository.TraktListSyncRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.model.MediaType
import com.example.model.SearchFilter
import com.example.model.VodTitle
import kotlinx.coroutines.flow.first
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
import java.time.LocalDate
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch"
)
class CoreDataLayerUpgradeRobolectricTest {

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
        runBlocking { prefs.clearAll() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun preferencesDefaults_watchedThresholdIs85PercentAndHideCamVideosIsTrue(): Unit = runBlocking {
        assertEquals(0.85f, UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD, 0.0001f)
        assertEquals(0.85f, prefs.getWatchedThreshold(), 0.0001f)
        assertEquals(0.85f, prefs.watchedThresholdFlow.first(), 0.0001f)

        assertTrue(UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS)
        assertTrue(prefs.getHideCamVideos())
        assertTrue(prefs.hideCamVideos.first())
        assertTrue(prefs.getHideCam())

        prefs.setWatchedThreshold(0.90f)
        assertEquals(0.90f, prefs.watchedThresholdFlow.first(), 0.0001f)

        prefs.setHideCamVideos(false)
        assertFalse(prefs.hideCamVideos.first())
        assertFalse(prefs.getHideCam())
    }

    @Test
    fun playbackThresholdMath_marksWatchedOnlyWhenPositionOverDurationMeetsThreshold(): Unit = runBlocking {
        val syncEvents = mutableListOf<Triple<String, Boolean, Float>>()
        val repo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            appContext = context,
            nowProvider = { 1_750_000_000_000L },
            todayIsoProvider = { "2026-06-15" },
            onEnqueueSync = { key, _, _, _, watched, progress, _, _, _, _ ->
                syncEvents.add(Triple(key, watched, progress))
            }
        )

        // Zero duration must never divide by zero or mark watched
        assertEquals(0f, WatchProgressRepository.computePlaybackRatio(500_000L, 0L), 0.0001f)
        assertFalse(WatchProgressRepository.hasReachedWatchedThreshold(500_000L, 0L, 0.85f))

        // Movie at 84.9% (below 0.85 default threshold) -> NOT watched
        val movie849 = repo.recordMoviePlaybackPosition(
            mediaKey = "movie_101",
            tmdbId = 101,
            imdbId = "tt0101010",
            title = "Threshold Test Movie",
            playbackPositionMs = 849_000L,
            durationMs = 1_000_000L
        )
        assertFalse("84.9% must NOT mark movie watched at 85% threshold", movie849.isWatched)
        assertEquals(0.849f, movie849.progress, 0.001f)
        assertNull(movie849.lastWatchedAtMs)

        // Movie at exactly 85.0% -> marked watched
        val movie850 = repo.recordMoviePlaybackPosition(
            mediaKey = "movie_101",
            tmdbId = 101,
            imdbId = "tt0101010",
            title = "Threshold Test Movie",
            playbackPositionMs = 850_000L,
            durationMs = 1_000_000L
        )
        assertTrue("85.0% MUST mark movie watched at 85% threshold", movie850.isWatched)
        assertEquals(1.0f, movie850.progress, 0.0001f)
        assertEquals(1_750_000_000_000L, movie850.lastWatchedAtMs)

        // Episode at 84% -> NOT watched; at 92% -> watched
        val ep84 = repo.recordEpisodePlaybackPosition(
            showMediaKey = "tv_202",
            showTmdbId = 202,
            showImdbId = "tt0202020",
            seasonNumber = 1,
            episodeNumber = 1,
            playbackPositionMs = 2_520_000L,
            durationMs = 3_000_000L,
            title = "Pilot",
            airDate = "2025-05-01"
        )
        assertFalse(ep84.isWatched)
        assertEquals(0.84f, ep84.progress, 0.001f)

        val ep92 = repo.recordEpisodePlaybackPosition(
            showMediaKey = "tv_202",
            showTmdbId = 202,
            showImdbId = "tt0202020",
            seasonNumber = 1,
            episodeNumber = 1,
            playbackPositionMs = 2_760_000L,
            durationMs = 3_000_000L,
            title = "Pilot",
            airDate = "2025-05-01"
        )
        assertTrue(ep92.isWatched)
        assertEquals(1.0f, ep92.progress, 0.0001f)

        // Custom user threshold (80%) should trigger watched at 81%
        prefs.setWatchedThreshold(0.80f)
        val movie81 = repo.recordMoviePlaybackPosition(
            mediaKey = "movie_102",
            tmdbId = 102,
            imdbId = "tt0102010",
            title = "Custom Threshold Movie",
            playbackPositionMs = 810_000L,
            durationMs = 1_000_000L
        )
        assertTrue(movie81.isWatched)
        assertTrue(syncEvents.any { it.first == "movie_101" && it.second })
        assertTrue(syncEvents.any { it.first == "tv_202" && it.second })
    }

    @Test
    fun availableOnlyEpisodeMath_excludesUnairedFromTotalsAndSeasonToggle(): Unit = runBlocking {
        val today = LocalDate.of(2026, 6, 15)
        assertTrue(WatchProgressRepository.isAired(LocalDate.of(2026, 6, 15), today))
        assertTrue(WatchProgressRepository.isAired(LocalDate.of(2025, 1, 1), today))
        assertFalse(WatchProgressRepository.isAired(LocalDate.of(2026, 6, 16), today))
        assertFalse(WatchProgressRepository.isAired(null, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("2026-02-30", true, "2026-06-15"))

        val syncCalls = mutableListOf<Pair<Int, Boolean>>()
        val fixedNowMs = 1_781_500_000_000L // Jun 2026
        val repo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            appContext = context,
            nowProvider = { fixedNowMs },
            todayIsoProvider = { "2026-06-15" },
            onEnqueueSync = { _, _, season, _, watched, _, _, _, _, _ ->
                syncCalls.add(season to watched)
            }
        )

        repo.syncShowEpisodesMetadata(
            showMediaKey = "tv_900",
            showTmdbId = 900,
            showImdbId = "tt0900900",
            episodes = listOf(
                EpisodeMetadataSeed(1, 1, "Pilot", airDate = "2025-01-10", isAvailable = true, runtimeMinutes = 48, isSeasonPremiere = true, isSeriesPremiere = true),
                EpisodeMetadataSeed(1, 2, "Second", airDate = "2025-01-17", isAvailable = true, runtimeMinutes = 45),
                EpisodeMetadataSeed(1, 3, "Future S1", airDate = "2026-06-16", isAvailable = true, runtimeMinutes = 52),
                EpisodeMetadataSeed(2, 1, "S2 Opener", airDate = "2026-06-15", isAvailable = true, runtimeMinutes = 50, isSeasonPremiere = true),
                EpisodeMetadataSeed(2, 2, "S2 Unaired", airDate = "2026-12-01", isAvailable = true, runtimeMinutes = 50),
                EpisodeMetadataSeed(2, 3, "S2 Null Date", airDate = null, isAvailable = true, runtimeMinutes = 50)
            ),
            preWatchedKeys = setOf(1 to 1)
        )

        // Total aired = 3 (S1E1, S1E2, S2E1); 1 watched -> 33%, currentEpisode = S01E02
        val initialShow = repo.getShowWatchSummary("tv_900")
        assertEquals(3, initialShow.totalAiredCount)
        assertEquals(1, initialShow.watchedCount)
        assertEquals(2, initialShow.unwatchedAiredCount)
        assertEquals(33, initialShow.percentComplete)
        assertEquals("S01E02", initialShow.currentEpisode)
        assertEquals("Jan 10, 2025", initialShow.originalAirDate)
        assertTrue(initialShow.lastWatchedDate.isNotBlank())

        // Season 1 summary: 2 aired (S1E3 is tomorrow), 1 watched -> 50%
        val s1Initial = repo.getSeasonWatchSummary("tv_900", 1)
        assertEquals(2, s1Initial.totalAiredCount)
        assertEquals(1, s1Initial.watchedCount)
        assertEquals(50, s1Initial.percentComplete)
        assertEquals("S01E02", s1Initial.currentEpisode)

        // Marking Season 1 watched must mark ONLY aired S1E1 & S1E2, NOT future S1E3
        repo.setSeasonWatched("tv_900", seasonNumber = 1, watched = true, showTmdbId = 900, traktId = 9000, showTitle = "Test Show")
        val s1Rows = db.watchProgressDao().getSeasonEpisodes("tv_900", 1)
        assertTrue(s1Rows.first { it.episodeNumber == 1 }.isWatched)
        assertTrue(s1Rows.first { it.episodeNumber == 2 }.isWatched)
        assertFalse("Future episode S1E3 must remain unwatched after season mark-watched", s1Rows.first { it.episodeNumber == 3 }.isWatched)

        val s1After = repo.getSeasonWatchSummary("tv_900", 1)
        assertEquals(100, s1After.percentComplete)
        assertTrue(s1After.isCaughtUp)

        // Marking all seasons watched must mark all 3 aired episodes and leave all future/null episodes unwatched
        repo.setAllSeasonsWatched("tv_900", seasonNumbers = listOf(1, 2), watched = true, showTmdbId = 900, traktId = 9000, showTitle = "Test Show")
        val allRows = db.watchProgressDao().getShowEpisodes("tv_900")
        assertEquals(3, allRows.count { it.isWatched })
        assertFalse(allRows.first { it.seasonNumber == 2 && it.episodeNumber == 2 }.isWatched)
        assertFalse(allRows.first { it.seasonNumber == 2 && it.episodeNumber == 3 }.isWatched)

        val finalShow = repo.getShowWatchSummary("tv_900")
        assertEquals(100, finalShow.percentComplete)
        assertTrue(finalShow.isCaughtUp)
        assertEquals("S02E01", finalShow.currentEpisode)
        assertTrue(syncCalls.isNotEmpty())
    }

    @Test
    fun camFlaggingAndUnifiedFiltering_coversEntitiesTraktTmdbReleaseTypesAndRepos(): Unit = runBlocking {
        // 1. TMDB release type detection: theatrical-only (1..3) -> CAM; has home release (4..6) -> NOT CAM
        assertTrue(CamVideoDetector.isCamTmdbRelease(listOf(2, 3), emptyList()))
        assertFalse(CamVideoDetector.isCamTmdbRelease(listOf(3, 4), emptyList()))
        assertFalse(CamVideoDetector.isCamTmdbRelease(listOf(3, 5), emptyList()))
        assertTrue(CamVideoDetector.isCamTmdbRelease(listOf(4), listOf("HDCAM Leak")))
        assertTrue(
            CamVideoDetector.isCam(
                title = "Summer Blockbuster",
                tmdbReleaseTypes = listOf(3)
            )
        )
        assertFalse(
            CamVideoDetector.isCam(
                title = "Summer Blockbuster",
                tmdbReleaseTypes = listOf(3, 4)
            )
        )

        // 2. MediaItemEntity (CachedMediaEntity) & Room filtered query
        val dao = db.dao()
        val camEntity = MediaItemEntity(
            mediaKey = "movie_cam_1",
            title = "Leaked Film (HD-CAM)",
            mediaType = MediaType.MOVIE.apiValue,
            tmdbId = 1001,
            traktId = 1001,
            imdbId = "tt1001001",
            slug = "leaked-film",
            overview = "CAM recording",
            posterUrl = "https://image.tmdb.org/t/p/w342/cam.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/cam_bg.jpg",
            releaseYear = 2026,
            releaseDate = "2026-06-05",
            genresCsv = "Action",
            contentRating = "PG-13",
            tmdbRating = 6.5,
            imdbRating = 6.4,
            rtScore = 60,
            runtimeMinutes = 115,
            totalSeasons = 0,
            totalEpisodes = 0,
            vodAppsCsv = "Heat VOD",
            qualityBadgesCsv = "CAM",
            networksCsv = "",
            deepLinkUrl = null,
            nextAirDate = null,
            nextEpisodeLabel = null,
            cachedAtMs = 1000L,
            isCam = true
        )
        val cleanEntity = camEntity.copy(
            mediaKey = "movie_clean_1",
            title = "Clean 4K Release",
            tmdbId = 1002,
            qualityBadgesCsv = "4K",
            isCam = false
        )
        dao.upsertMedia(listOf(camEntity, cleanEntity))

        val hidden = dao.observeCachedMediaFiltered(hideCam = true).first()
        assertEquals(1, hidden.size)
        assertEquals("movie_clean_1", hidden.first().mediaKey)

        val shown = dao.observeCachedMediaFiltered(hideCam = false).first()
        assertEquals(2, shown.size)

        // 3. TraktMediaItem.isCam & TraktListSyncRepository.filterWatchlistItems
        val traktCam = TraktMediaItem(
            title = "Leaked Film [TS]",
            year = 2026,
            isShow = false,
            traktId = 501,
            tmdbId = 1001,
            imdbId = "tt1001001",
            isCam = true
        )
        val traktClean = TraktMediaItem(
            title = "Clean Film",
            year = 2026,
            isShow = false,
            traktId = 502,
            tmdbId = 1002,
            imdbId = "tt1002002",
            isCam = false
        )
        assertTrue(traktCam.isCam)
        assertFalse(traktClean.isCam)

        val wlCam = SyncedWatchlistItemEntity(
            entryKey = "wl_1_movie_1001",
            watchlistId = "wl_1",
            mediaKey = "movie_1001",
            mediaType = "movie",
            title = traktCam.title,
            year = 2026,
            tmdbId = 1001,
            traktId = 501,
            imdbId = "tt1001001",
            isCam = traktCam.isCam
        )
        val wlClean = wlCam.copy(
            entryKey = "wl_1_movie_1002",
            mediaKey = "movie_1002",
            title = traktClean.title,
            tmdbId = 1002,
            traktId = 502,
            imdbId = "tt1002002",
            isCam = traktClean.isCam
        )
        assertEquals(1, TraktListSyncRepository.filterWatchlistItems(listOf(wlCam, wlClean), hideCamVideos = true).size)
        assertEquals(2, TraktListSyncRepository.filterWatchlistItems(listOf(wlCam, wlClean), hideCamVideos = false).size)

        // 4. MediaHubRepository.applyFiltersAndSort unified CAM filtering
        val mediaHubRepo = MediaHubRepository(
            context = context,
            vseeBoxApi = WatchOnVseeBoxApi(),
            tmdbApi = TmdbApi(),
            traktHub = TraktHubManager(TraktAuthManager(prefs)),
            firestoreRepo = FirestoreSyncRepository(context),
            dao = dao
        )
        val camVod = VodTitle(mediaKey = "m1", title = "Cam Flick (CAM)", mediaType = MediaType.MOVIE, releaseYear = 2026, isCam = true)
        val cleanVod = VodTitle(mediaKey = "m2", title = "Crisp Flick", mediaType = MediaType.MOVIE, releaseYear = 2026, isCam = false)
        val filteredVod = mediaHubRepo.applyFiltersAndSort(
            listOf(camVod, cleanVod),
            SearchFilter(hideCam = true)
        )
        assertEquals(1, filteredVod.size)
        assertEquals("m2", filteredVod.first().mediaKey)

        // 5. MetadataRepository.filterCuratedItems unified CAM filtering
        val curated = listOf(
            CuratedDiscoverItem(card = EmberCard(key = "movie/1", type = "movie", title = "Cam", isCam = true), isCam = true),
            CuratedDiscoverItem(card = EmberCard(key = "movie/2", type = "movie", title = "Clean", isCam = false), isCam = false)
        )
        assertEquals(1, MetadataRepository.filterCuratedItems(curated, hideCamVideos = true).size)
        assertEquals(2, MetadataRepository.filterCuratedItems(curated, hideCamVideos = false).size)
    }

    @Test
    fun tmdbImageSizingAndRoomMigration4To5_useW342W780WithFallbacksAndStoreMilestones(): Unit = runBlocking {
        // w342 poster & w780 backdrop with automatic fallback handling
        assertEquals(
            "https://image.tmdb.org/t/p/w342/poster.jpg",
            TmdbApi.resolvePosterUrl("/poster.jpg", "/backdrop.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/backdrop.jpg",
            TmdbApi.resolvePosterUrl(null, "/backdrop.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w780/backdrop.jpg",
            TmdbApi.resolveBackdropUrl("/backdrop.jpg", "/poster.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w780/poster.jpg",
            TmdbApi.resolveBackdropUrl("", "/poster.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/poster.jpg",
            MetadataRepository.resolvePosterWithFallback("/poster.jpg", "/bg.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w780/bg.jpg",
            MetadataRepository.resolveBackdropWithFallback("/bg.jpg", "/poster.jpg")
        )

        // CachedEpisodeEntity stores exact airDate, runtimeMinutes, and premiere/finale flags
        val ep = CachedEpisodeEntity(
            id = "tv_77_s1_e1",
            showMediaKey = "tv_77",
            seasonNumber = 1,
            episodeNumber = 1,
            title = "Series Pilot",
            overview = "The beginning",
            airDate = "2026-01-15",
            runtimeMinutes = 54,
            stillUrl = "https://image.tmdb.org/t/p/w780/still.jpg",
            voteAverage = 8.3,
            isSeasonPremiere = true,
            isSeriesPremiere = true,
            isSeasonFinale = false,
            isSeriesFinale = false
        )
        db.dao().upsertEpisodes(listOf(ep))
        val stored = db.dao().getCachedEpisodes("tv_77").single()
        assertEquals("2026-01-15", stored.airDate)
        assertEquals(54, stored.runtimeMinutes)
        assertTrue(stored.isSeasonPremiere)
        assertTrue(stored.isSeriesPremiere)
        assertFalse(stored.isSeasonFinale)
        assertFalse(stored.isSeriesFinale)

        // Verify Room MIGRATION_4_5 upgrades cached_episodes safely
        val dbName = "migration_test_v4_v5_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS cached_episodes (
                                id TEXT NOT NULL PRIMARY KEY,
                                showMediaKey TEXT NOT NULL,
                                seasonNumber INTEGER NOT NULL,
                                episodeNumber INTEGER NOT NULL,
                                title TEXT NOT NULL,
                                overview TEXT NOT NULL,
                                airDate TEXT NOT NULL,
                                runtimeMinutes INTEGER NOT NULL,
                                stillUrl TEXT,
                                voteAverage REAL NOT NULL,
                                cachedAtMs INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val sqDb = helper.writableDatabase
        VSeeTrakrDatabase.MIGRATION_4_5.migrate(sqDb)

        fun hasCol(column: String): Boolean {
            sqDb.query("PRAGMA table_info(cached_episodes)").use { c ->
                val idx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (c.getString(idx) == column) return true
                }
            }
            return false
        }
        assertTrue(hasCol("isSeasonPremiere"))
        assertTrue(hasCol("isSeriesPremiere"))
        assertTrue(hasCol("isSeasonFinale"))
        assertTrue(hasCol("isSeriesFinale"))

        sqDb.close()
        helper.close()
        assertTrue(context.deleteDatabase(dbName))
    }

    @Test
    fun omdbSevenDayInMemoryCacheAndCuratedRepos_preventThrottlingAndDefaultHideCam(): Unit = runBlocking {
        // 1. OmdbApi response parser extracts RT %, Metascore, IMDb rating & votes
        val parsed = OmdbApi.parseOmdbResponse(
            """
            {
              "Response": "True",
              "imdbID": "tt1234567",
              "imdbRating": "8.4",
              "imdbVotes": "245,120",
              "Metascore": "81",
              "Ratings": [
                {"Source": "Internet Movie Database", "Value": "8.4/10"},
                {"Source": "Rotten Tomatoes", "Value": "93%"}
              ]
            }
            """.trimIndent()
        )
        assertNotNull(parsed)
        assertEquals(8.4, parsed!!.imdbRating, 0.001)
        assertEquals(93, parsed.rtScore)
        assertEquals("81", parsed.metascore)
        assertEquals("245,120", parsed.imdbVotes)

        // 2. MetadataRepository 7-day L1 in-memory OMDb cache prevents repeated API calls
        var nowMs = 1_750_000_000_000L
        val countingOmdb = CountingOmdbService()
        val fakeTmdb = FakeTmdbForHydration()
        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = countingOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" },
            nowProvider = { nowMs }
        )

        val (first, firstFromCache) = repo.getOrFetchOmdb("tt1234567")
        assertNotNull(first)
        assertFalse(firstFromCache)
        assertEquals("93%", first!!.rottenTomatoes)
        assertEquals("81", first.metascore)
        assertEquals("245,120", first.imdbVotes)
        assertEquals(1, countingOmdb.calls)

        // 6 days later: served straight from 7-day in-memory cache (0 additional network calls)
        nowMs += TimeUnit.DAYS.toMillis(6)
        val (cachedHit, hitFromCache) = repo.getOrFetchOmdb("tt1234567")
        assertNotNull(cachedHit)
        assertTrue(hitFromCache)
        assertEquals("93%", cachedHit!!.rottenTomatoes)
        assertEquals(1, countingOmdb.calls)

        // 8 days later (> 7-day TTL): cache expires and refreshes once from OMDb
        nowMs += TimeUnit.DAYS.toMillis(2)
        val (refreshed, refreshedFromCache) = repo.getOrFetchOmdb("tt1234567")
        assertNotNull(refreshed)
        assertFalse(refreshedFromCache)
        assertEquals(2, countingOmdb.calls)

        // 3. Seasonal Picks, Hallmark & Discover default to hideCam=true and return w342/w780 artwork
        val seasonal = repo.fetchSeasonalPicks(holiday = SeasonalHoliday.CHRISTMAS, todayIso = "2026-12-10")
        assertEquals(1, seasonal.size)
        assertFalse(seasonal.first().isCam)
        assertEquals("https://image.tmdb.org/t/p/w342/xmas_clean.jpg", seasonal.first().card.poster)
        val heroEnrichment = repo.fetchHeroMetadataEnrichment(tmdbId = 8802, isShow = false)
        assertEquals("https://image.tmdb.org/t/p/w342/m_8802.jpg", heroEnrichment?.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/bg_8802.jpg", heroEnrichment?.backdropUrl)

        val hallmark = repo.fetchHallmarkCatalog()
        assertTrue(hallmark.isNotEmpty())
        assertTrue(hallmark.none { it.isCam })
        assertTrue(hallmark.all { it.card.poster?.contains("/w342/") == true })

        // In Theatres Now: theatrical-only TMDB release type (type=3) gets flagged CAM & filtered by default
        val inTheatresHidden = repo.fetchInTheatresNow(todayIso = "2026-06-15")
        assertTrue(inTheatresHidden.none { it.card.tmdbId == 8801 })
        assertTrue(inTheatresHidden.any { it.card.tmdbId == 8802 })

        val inTheatresAll = repo.fetchInTheatresNow(hideCam = false, todayIso = "2026-06-15")
        assertTrue(inTheatresAll.first { it.card.tmdbId == 8801 }.isCam)
        assertFalse(inTheatresAll.first { it.card.tmdbId == 8802 }.isCam)
    }

    private class CountingOmdbService : OmdbRetrofitService {
        var calls: Int = 0
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String): OmdbResponseDto {
            calls += 1
            return OmdbResponseDto(
                response = "True",
                imdbId = imdbId,
                imdbRating = "8.4",
                imdbVotes = "245,120",
                metascore = "81",
                rated = "PG-13",
                runtime = "122 min",
                year = "2026",
                ratings = listOf(OmdbRatingItemDto(source = "Rotten Tomatoes", value = "93%"))
            )
        }

        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ): OmdbResponseDto = OmdbResponseDto(response = "False")
    }

    private class FakeTmdbForHydration : StubTmdbV3Service() {
        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto {
            val isTheatricalOnly = movieId == 8801
            val entries = if (isTheatricalOnly) {
                listOf(TmdbReleaseDateEntryDto(certification = "PG-13", type = 3, releaseDate = "2026-06-05T00:00:00.000Z"))
            } else {
                listOf(
                    TmdbReleaseDateEntryDto(certification = "PG-13", type = 3, releaseDate = "2026-05-01T00:00:00.000Z"),
                    TmdbReleaseDateEntryDto(certification = "PG-13", type = 4, releaseDate = "2026-06-05T00:00:00.000Z")
                )
            }
            return TmdbMovieDetailDto(
                id = movieId,
                imdbId = "tt$movieId",
                title = "Movie $movieId",
                releaseDate = "2026-06-05",
                posterPath = "/m_$movieId.jpg",
                backdropPath = "/bg_$movieId.jpg",
                voteAverage = 7.8,
                voteCount = 200,
                externalIds = TmdbExternalIdsDto(imdbId = "tt$movieId"),
                releaseDates = TmdbReleaseDatesWrapperDto(
                    results = listOf(TmdbReleaseDateCountryDto(iso31661 = "US", releaseDates = entries))
                )
            )
        }

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(
                id = tvId,
                name = "Show $tvId",
                seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 1, name = "S1", episodeCount = 2))
            )

        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto =
            TmdbSeasonDetailDto(seasonNumber = seasonNumber, episodes = emptyList())

        override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String): TmdbEpisodeDto =
            TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

        override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto = TmdbFindResponseDto()
        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()

        override suspend fun discoverMovies(
            withGenres: String?,
            withKeywords: String?,
            withCompanies: String?,
            primaryReleaseDateGte: String?,
            primaryReleaseDateLte: String?,
            voteAverageGte: Double?,
            voteCountGte: Int?,
            sortBy: String,
            region: String?,
            watchRegion: String?,
            withWatchMonetizationTypes: String?,
            withReleaseType: String?,
            withOriginalLanguage: String?,
            includeAdult: Boolean,
            page: Int
        ): TmdbSearchResponseDto {
            val results = if (withCompanies != null) {
                listOf(
                    TmdbSearchItemDto(id = 601, title = "Hallmark Winter", releaseDate = "2025-12-01", posterPath = "/hm_m.jpg", backdropPath = "/hm_bg.jpg", voteAverage = 7.4, voteCount = 60),
                    TmdbSearchItemDto(id = 602, title = "Hallmark Leak (CAM)", releaseDate = "2025-12-02", posterPath = "/hm_cam.jpg", voteAverage = 5.0, voteCount = 20)
                )
            } else {
                listOf(
                    TmdbSearchItemDto(id = 701, title = "Holiday Cheer", releaseDate = "2025-12-01", posterPath = "/xmas_clean.jpg", backdropPath = "/xmas_bg.jpg", voteAverage = 7.6, voteCount = 95),
                    TmdbSearchItemDto(id = 702, title = "Holiday Leak [HDCAM]", releaseDate = "2025-12-01", posterPath = "/xmas_cam.jpg", voteAverage = 6.0, voteCount = 40)
                )
            }
            return TmdbSearchResponseDto(results = results)
        }

        override suspend fun discoverTv(
            withGenres: String?,
            withKeywords: String?,
            withNetworks: String?,
            withCompanies: String?,
            firstAirDateGte: String?,
            firstAirDateLte: String?,
            airDateGte: String?,
            airDateLte: String?,
            voteAverageGte: Double?,
            voteCountGte: Int?,
            sortBy: String,
            watchRegion: String?,
            withWatchMonetizationTypes: String?,
            withOriginalLanguage: String?,
            withStatus: String?,
            includeAdult: Boolean,
            page: Int
        ): TmdbSearchResponseDto = TmdbSearchResponseDto(
            results = if (withNetworks != null || withCompanies != null) {
                listOf(
                    TmdbSearchItemDto(id = 610, name = "Hallmark Series", firstAirDate = "2024-11-01", posterPath = "/hm_tv.jpg", backdropPath = "/hm_tv_bg.jpg", voteAverage = 7.9, voteCount = 110)
                )
            } else {
                emptyList()
            }
        )

        override suspend fun getNowPlayingMovies(region: String, page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 8801, title = "Theatrical Only Film", releaseDate = "2026-06-05", posterPath = "/m_8801.jpg", backdropPath = "/bg_8801.jpg", voteAverage = 7.8, voteCount = 200),
                    TmdbSearchItemDto(id = 8802, title = "Digital And Theatre Film", releaseDate = "2026-06-05", posterPath = "/m_8802.jpg", backdropPath = "/bg_8802.jpg", voteAverage = 8.1, voteCount = 300)
                )
            )

        override suspend fun getTvRecommendations(tvId: Int, page: Int): TmdbSearchResponseDto = TmdbSearchResponseDto()
    }
}
