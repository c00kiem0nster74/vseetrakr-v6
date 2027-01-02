package com.example

import android.content.Context
import android.provider.Settings
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.AutopilotController
import com.example.autopilot.AutopilotMatcher
import com.example.autopilot.AutopilotStage
import com.example.autopilot.HeatVodLauncher
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbNetworkDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonBriefDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TmdbVideoDto
import com.example.data.remote.TmdbVideosResponseDto
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.EpisodeMetadataSeed
import com.example.data.repository.EpisodeMilestoneTagger
import com.example.data.repository.GeminiRecommendationProvider
import com.example.data.repository.MetadataRepository
import com.example.data.repository.SeasonalHoliday
import com.example.data.repository.WatchHistorySeed
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.model.MediaType
import com.example.model.VodAppTarget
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

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch"
)
class BackendAutopilotDiscoverRobolectricTest {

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
        AutopilotController.setServiceConnected(false, null)
        AutopilotController.cancelJob("reset")
    }

    @After
    fun tearDown() {
        AutopilotController.cancelJob("cleanup")
        AutopilotController.setServiceConnected(false, null)
        db.close()
    }

    @Test
    fun camVideoDetectorAndGlobalHideCamFilter_detectsCamWithoutFalsePositives() = runBlocking {
        // Positive CAM detections
        assertTrue(CamVideoDetector.isCam(quality = "CAM"))
        assertTrue(CamVideoDetector.isCam(quality = "HD-CAM"))
        assertTrue(CamVideoDetector.isCam(quality = "CAMRip"))
        assertTrue(CamVideoDetector.isCam(quality = "TS"))
        assertTrue(CamVideoDetector.isCam(quality = "Telesync"))
        assertTrue(CamVideoDetector.isCam(quality = "DVDSCR"))
        assertTrue(CamVideoDetector.isCam(title = "Blockbuster Movie (CAM)"))
        assertTrue(CamVideoDetector.isCam(title = "Blockbuster Movie [HD-CAM]"))
        assertTrue(CamVideoDetector.isCam(explicitCamFlag = true))

        // No false positives on normal words/qualities
        assertFalse(CamVideoDetector.isCam(quality = "4K", title = "The Camera"))
        assertFalse(CamVideoDetector.isCam(quality = "1080p", title = "Camp Nowhere"))
        assertFalse(CamVideoDetector.isCam(quality = "HD", title = "Camille"))

        // EmberFilters Hide CAM policy & query serialization
        val camCard = EmberCard(key = "movie/1", type = "movie", title = "New Release", quality = "CAM")
        val cleanCard = EmberCard(key = "movie/2", type = "movie", title = "The Camera", quality = "4K")

        val showAll = EmberFilters(hideCam = false)
        assertTrue(showAll.matchesCamPolicy(camCard))
        assertTrue(showAll.matchesCamPolicy(cleanCard))
        assertEquals(0, showAll.advancedFilterCount)

        val hideCamFilters = EmberFilters.fromQuery("type=movie&hide_cam=1")
        assertTrue(hideCamFilters.hideCam)
        assertEquals(1, hideCamFilters.advancedFilterCount)
        assertFalse(hideCamFilters.matchesCamPolicy(camCard))
        assertTrue(hideCamFilters.matchesCamPolicy(cleanCard))

        // DataStore persistence (hideCamVideos defaults to true)
        assertTrue(prefs.getHideCam())
        assertTrue(prefs.getHideCamVideos())
        prefs.setHideCamVideos(false)
        assertFalse(prefs.getHideCam())
        assertFalse(prefs.hideCamVideos.first())
        prefs.setHideCam(true)
        assertTrue(prefs.getHideCam())
        assertTrue(prefs.hideCamFlow.first())
    }

    @Test
    fun roomMigration3To4_addsCamAndPremiereFinaleColumnsSafely() {
        val dbName = "migration_test_v3_v4_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS cached_media (
                                mediaKey TEXT NOT NULL PRIMARY KEY,
                                title TEXT NOT NULL,
                                mediaType TEXT NOT NULL,
                                releaseYear INTEGER NOT NULL,
                                posterUrl TEXT,
                                backdropUrl TEXT,
                                overview TEXT NOT NULL,
                                genresCsv TEXT NOT NULL,
                                tmdbRating REAL NOT NULL,
                                imdbRating REAL NOT NULL,
                                rottenTomatoesScore INTEGER NOT NULL,
                                tmdbId INTEGER NOT NULL,
                                imdbId TEXT NOT NULL,
                                traktId INTEGER NOT NULL,
                                is4K INTEGER NOT NULL,
                                qualityBadgesCsv TEXT NOT NULL,
                                vodAppsCsv TEXT NOT NULL,
                                sourcePlatform TEXT NOT NULL,
                                sectionTag TEXT NOT NULL,
                                updatedAtMs INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS synced_watchlist_items (
                                entryKey TEXT NOT NULL PRIMARY KEY,
                                watchlistId TEXT NOT NULL,
                                mediaKey TEXT NOT NULL,
                                mediaType TEXT NOT NULL,
                                tmdbId INTEGER NOT NULL,
                                imdbId TEXT NOT NULL,
                                traktId INTEGER NOT NULL,
                                title TEXT NOT NULL,
                                year INTEGER NOT NULL,
                                posterUrl TEXT,
                                rating REAL NOT NULL,
                                sortOrder INTEGER NOT NULL,
                                addedAtMs INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS episode_watch_progress (
                                episodeKey TEXT NOT NULL PRIMARY KEY,
                                showMediaKey TEXT NOT NULL,
                                showTmdbId INTEGER NOT NULL,
                                showImdbId TEXT NOT NULL,
                                seasonNumber INTEGER NOT NULL,
                                episodeNumber INTEGER NOT NULL,
                                title TEXT NOT NULL,
                                overview TEXT NOT NULL,
                                airDate TEXT,
                                isAvailable INTEGER NOT NULL,
                                runtimeMinutes INTEGER NOT NULL,
                                stillUrl TEXT,
                                voteAverage REAL NOT NULL,
                                progress REAL NOT NULL,
                                isWatched INTEGER NOT NULL,
                                lastWatchedAtMs INTEGER,
                                updatedAtMs INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val sqDb = helper.writableDatabase
        VSeeTrakrDatabase.MIGRATION_3_4.migrate(sqDb)

        fun tableHasColumn(table: String, column: String): Boolean {
            sqDb.query("PRAGMA table_info($table)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == column) return true
                }
            }
            return false
        }

        assertTrue(tableHasColumn("cached_media", "isCam"))
        assertTrue(tableHasColumn("synced_watchlist_items", "isCam"))
        assertTrue(tableHasColumn("episode_watch_progress", "isSeasonPremiere"))
        assertTrue(tableHasColumn("episode_watch_progress", "isSeriesPremiere"))
        assertTrue(tableHasColumn("episode_watch_progress", "isSeasonFinale"))
        assertTrue(tableHasColumn("episode_watch_progress", "isSeriesFinale"))

        sqDb.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun availableOnlyUnwatchedCount_neverCountsFutureMalformedOrUnavailableEpisodes() = runBlocking {
        val today = "2026-06-15"
        // Helper validation
        assertTrue(WatchProgressRepository.isAiredAndAvailable("2026-06-15", true, today))
        assertTrue(WatchProgressRepository.isAiredAndAvailable("2025-01-01", true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("2026-06-16", true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable(null, true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("", true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("TBA", true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("2025", true, today))
        assertFalse(WatchProgressRepository.isAiredAndAvailable("2025-01-01", false, today))

        val repo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs, appContext = context)
        repo.syncShowEpisodesMetadata(
            showMediaKey = "tv_700",
            showTmdbId = 700,
            showImdbId = "tt0700000",
            episodes = listOf(
                EpisodeMetadataSeed(1, 1, "Pilot", airDate = "2024-01-01", isAvailable = true),
                EpisodeMetadataSeed(1, 2, "Ep 2", airDate = "2024-01-08", isAvailable = true),
                EpisodeMetadataSeed(1, 3, "Ep 3", airDate = "2024-01-15", isAvailable = true),
                EpisodeMetadataSeed(1, 4, "Unavailable Ep", airDate = "2024-01-22", isAvailable = false),
                EpisodeMetadataSeed(1, 5, "Future Ep", airDate = "2099-12-31", isAvailable = true),
                EpisodeMetadataSeed(1, 6, "Null Date Ep", airDate = null, isAvailable = true),
                EpisodeMetadataSeed(1, 7, "Malformed Date Ep", airDate = "TBA", isAvailable = true)
            ),
            preWatchedKeys = setOf(1 to 1)
        )

        // Only S1E2 and S1E3 are aired, available, and unwatched (2 total).
        val unwatchedDaoCount = db.watchProgressDao().observeUnwatchedAiredCount("tv_700", today).first()
        assertEquals(2, unwatchedDaoCount)

        val summary = repo.observeShowWatchSummary("tv_700").first()
        assertEquals(1, summary.watchedCount)
        assertEquals(3, summary.totalAiredCount)
        assertEquals(2, summary.unwatchedAiredCount)
        assertEquals(33, summary.percentComplete)
    }

    @Test
    fun episodeMilestoneTaggerAndMetadataSync_tagsPremieresAndFinalesAccurately() = runBlocking {
        val s1e1 = EpisodeMilestoneTagger.computeFlags(1, 1, totalEpisodesInSeason = 6, showStatus = "Ended", lastMainSeasonNumber = 2)
        assertTrue(s1e1.isSeriesPremiere)
        assertTrue(s1e1.isSeasonPremiere)
        assertFalse(s1e1.isSeasonFinale)
        assertFalse(s1e1.isSeriesFinale)
        assertEquals("SERIES PREMIERE", s1e1.primaryLabel)

        val s2e1 = EpisodeMilestoneTagger.computeFlags(2, 1, totalEpisodesInSeason = 6, showStatus = "Ended", lastMainSeasonNumber = 2)
        assertFalse(s2e1.isSeriesPremiere)
        assertTrue(s2e1.isSeasonPremiere)
        assertEquals("SEASON PREMIERE", s2e1.primaryLabel)

        val s2e6Ended = EpisodeMilestoneTagger.computeFlags(2, 6, totalEpisodesInSeason = 6, showStatus = "Ended", lastMainSeasonNumber = 2)
        assertTrue(s2e6Ended.isSeasonFinale)
        assertTrue(s2e6Ended.isSeriesFinale)
        assertEquals("SERIES FINALE", s2e6Ended.primaryLabel)

        val s2e6Returning = EpisodeMilestoneTagger.computeFlags(2, 6, totalEpisodesInSeason = 6, showStatus = "Returning Series", lastMainSeasonNumber = 2)
        assertTrue(s2e6Returning.isSeasonFinale)
        assertFalse(s2e6Returning.isSeriesFinale)
        assertEquals("SEASON FINALE", s2e6Returning.primaryLabel)

        val special = EpisodeMilestoneTagger.computeFlags(0, 1, totalEpisodesInSeason = 1, showStatus = "Ended", lastMainSeasonNumber = 2)
        assertFalse(special.isSeasonPremiere)
        assertFalse(special.isSeriesPremiere)
        assertNull(special.primaryLabel)

        // End-to-end sync through MetadataRepository -> Room
        val fakeTmdb = FakeCuratedTmdbService()
        val metadataRepo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = FakeOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" }
        )
        val progressRepo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs, appContext = context)

        metadataRepo.syncAllShowSeasons(
            showMediaKey = "tv_555",
            tmdbId = 555,
            watchProgressRepo = progressRepo,
            todayIso = "2026-06-15"
        )
        val rows = db.watchProgressDao().getShowEpisodes("tv_555")
        assertEquals(3, rows.size)
        val ep1 = rows.first { it.seasonNumber == 1 && it.episodeNumber == 1 }
        val ep2 = rows.first { it.seasonNumber == 1 && it.episodeNumber == 2 }
        val ep3Future = rows.first { it.seasonNumber == 1 && it.episodeNumber == 3 }

        assertTrue(ep1.isSeriesPremiere && ep1.isSeasonPremiere && ep1.isAvailable)
        assertFalse(ep2.isSeasonPremiere || ep2.isSeasonFinale)
        assertTrue(ep3Future.isSeasonFinale && ep3Future.isSeriesFinale)
        assertFalse("Future unaired episode must not be marked available", ep3Future.isAvailable)
    }

    @Test
    fun autopilotMatcherAndController_supportsHeatVodAndVodUltraWithDisambiguation() {
        assertEquals("THE LAST OF US", AutopilotMatcher.sanitizeSearchQuery("The Last of Us! (4K)"))

        // Year disambiguation for remakes
        val candidates = listOf(
            AutopilotMatcher.ResultCandidate("Dune (1984)", year = 1984, isShowHint = false),
            AutopilotMatcher.ResultCandidate("Dune (2021)", year = 2021, isShowHint = false),
            AutopilotMatcher.ResultCandidate("Dune: Prophecy", year = 2024, isShowHint = true)
        )
        assertEquals(1, AutopilotMatcher.pickBestResultIndex(candidates, "Dune", wantedYear = 2021, wantedIsShow = false))
        assertEquals(0, AutopilotMatcher.pickBestResultIndex(candidates, "Dune", wantedYear = 1984, wantedIsShow = false))

        // Season & Episode parsing
        assertEquals(4, AutopilotMatcher.parseSeasonNumber("Season 4"))
        assertEquals(2, AutopilotMatcher.parseSeasonNumber("S02"))
        assertEquals(8, AutopilotMatcher.parseEpisodeNumber("8. The Finale"))
        assertEquals(12, AutopilotMatcher.parseEpisodeNumber("S02E12"))
        assertEquals(5, AutopilotMatcher.parseEpisodeNumber("Episode 5"))

        // Scroll direction math (VOD Ultra descending vs Heat VOD ascending)
        assertEquals(0, AutopilotMatcher.computeScrollDirection(listOf(5, 4, 3), target = 4, defaultDescending = true))
        assertEquals(+1, AutopilotMatcher.computeScrollDirection(listOf(5, 4, 3), target = 1, defaultDescending = true))
        assertEquals(-1, AutopilotMatcher.computeScrollDirection(listOf(5, 4, 3), target = 7, defaultDescending = true))
        assertEquals(+1, AutopilotMatcher.computeScrollDirection(listOf(1, 2, 3), target = 5, defaultDescending = false))
        assertEquals(Int.MIN_VALUE, AutopilotMatcher.computeScrollDirection(listOf(1, 3, 4), target = 2, defaultDescending = false))

        // Controller job lifecycle for BOTH Heat VOD and VOD Ultra
        val heatMovie = VodTitle(mediaKey = "movie_1", title = "Dune", mediaType = MediaType.MOVIE, releaseYear = 2021)
        val heatJob = AutopilotController.startMovieAutopilot(VodAppTarget.HEAT_VOD, heatMovie, autoPlay = true)
        assertEquals(HeatVodLauncher.HEAT_VOD, heatJob.targetPackage)
        assertTrue(heatJob.autoPlay)
        assertFalse(heatJob.isEpisodeLaunch)
        assertEquals(AutopilotStage.LAUNCHING_APP, AutopilotController.activeJob.value?.stage)

        val ultraShow = VodTitle(mediaKey = "tv_2", title = "Severance", mediaType = MediaType.SHOW, releaseYear = 2022)
        val ultraJob = AutopilotController.startShowEpisodeAutopilot(
            target = VodAppTarget.VOD_ULTRA,
            item = ultraShow,
            season = 2,
            episode = 4,
            autoPlay = true
        )
        assertEquals(HeatVodLauncher.VOD_ULTRA, ultraJob.targetPackage)
        assertTrue(ultraJob.isEpisodeLaunch)
        assertEquals(2, ultraJob.seasonNumber)
        assertEquals(4, ultraJob.episodeNumber)

        // Restricted settings intents & diagnostics
        val intents = AutopilotController.buildAccessibilitySettingsIntents(context)
        assertTrue(intents.any { it.action == Settings.ACTION_ACCESSIBILITY_SETTINGS })
        val appInfo = AutopilotController.buildAppInfoIntent(context)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appInfo.action)
        val diag = AutopilotController.diagnose(context)
        assertTrue(diag.supportsGlobalDpadActions)
        assertTrue(diag.adbUnlockCommand.contains("ACCESS_RESTRICTED_SETTINGS"))
    }

    @Test
    fun seasonalHolidayWindows_exactBoundariesAndYearRoundBrowsing() = runBlocking {
        // Easter: Mar 1 – May 1
        assertEquals(SeasonalHoliday.EASTER, SeasonalHoliday.activeForIsoDate("2026-03-01"))
        assertEquals(SeasonalHoliday.EASTER, SeasonalHoliday.activeForIsoDate("2026-05-01"))
        assertNull(SeasonalHoliday.activeForIsoDate("2026-05-02"))

        // USA Patriotic: May 30 – Jul 15
        assertNull(SeasonalHoliday.activeForIsoDate("2026-05-29"))
        assertEquals(SeasonalHoliday.USA_PATRIOTIC, SeasonalHoliday.activeForIsoDate("2026-05-30"))
        assertEquals(SeasonalHoliday.USA_PATRIOTIC, SeasonalHoliday.activeForIsoDate("2026-07-15"))
        assertNull(SeasonalHoliday.activeForIsoDate("2026-07-16"))

        // Halloween / Horror: Sep 15 – Nov 3
        assertNull(SeasonalHoliday.activeForIsoDate("2026-09-14"))
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, SeasonalHoliday.activeForIsoDate("2026-09-15"))
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, SeasonalHoliday.activeForIsoDate("2026-11-03"))
        assertNull(SeasonalHoliday.activeForIsoDate("2026-11-04"))

        // Christmas: Nov 5 – Jan 15 (spans year boundary)
        assertEquals(SeasonalHoliday.CHRISTMAS, SeasonalHoliday.activeForIsoDate("2026-11-05"))
        assertEquals(SeasonalHoliday.CHRISTMAS, SeasonalHoliday.activeForIsoDate("2026-12-31"))
        assertEquals(SeasonalHoliday.CHRISTMAS, SeasonalHoliday.activeForIsoDate("2027-01-15"))
        assertNull(SeasonalHoliday.activeForIsoDate("2027-01-16"))

        val fakeTmdb = FakeCuratedTmdbService()
        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = FakeOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" }
        )

        // Outside active window with holiday=null -> empty
        assertTrue(repo.fetchSeasonalPicks(holiday = null, todayIso = "2026-08-10").isEmpty())

        // Inside Halloween window -> active picks returned
        val halloween = repo.fetchSeasonalPicks(holiday = null, todayIso = "2026-10-20", hideCam = true)
        assertTrue(halloween.isNotEmpty())
        assertTrue(halloween.all { it.holidayTag == SeasonalHoliday.HALLOWEEN_HORROR })
        assertTrue(halloween.none { it.isCam })

        // Year-round browsing works even in August
        val christmasInJuly = repo.fetchSeasonalPicks(holiday = SeasonalHoliday.CHRISTMAS, todayIso = "2026-08-10")
        assertTrue(christmasInJuly.isNotEmpty())
        assertTrue(christmasInJuly.all { it.holidayTag == SeasonalHoliday.CHRISTMAS })
    }

    @Test
    fun hallmarkAndAllFiveDiscoverCategories_enforceRulesAndMetadataEnrichment() = runBlocking {
        val fakeTmdb = FakeCuratedTmdbService()
        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = FakeOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" }
        )
        val today = "2026-06-15"

        // 1. Hallmark queries TMDB network IDs 384|1685|2280
        val hallmark = repo.fetchHallmarkCatalog(mediaType = null, hideCam = true)
        assertTrue(hallmark.isNotEmpty())
        assertEquals(MetadataRepository.HALLMARK_NETWORK_IDS, fakeTmdb.lastDiscoverTvNetworks)
        assertEquals(MetadataRepository.HALLMARK_COMPANY_IDS, fakeTmdb.lastDiscoverMovieCompanies)

        // 2. Recommended For You: Gemini AI hook + TMDB fallback, excludes watched, capped at 20
        val history = listOf(WatchHistorySeed(tmdbId = 101, isShow = true, title = "Watched Show", lastWatchedAtMs = 1000L))
        val gemini = GeminiRecommendationProvider { _, _, _ ->
            listOf(Triple("AI Pick SciFi", 2025, true))
        }
        val recommended = repo.fetchDiscoverCategory(
            category = DiscoverCategory.RECOMMENDED_FOR_YOU,
            mediaType = "show",
            hideCam = true,
            watchHistory = history,
            geminiProvider = gemini,
            todayIso = today
        )
        assertTrue(recommended.isNotEmpty())
        assertTrue(recommended.size <= 20)
        assertTrue(recommended.any { it.sourceReason.contains("Gemini AI") })
        assertTrue(recommended.none { it.card.tmdbId == 101 })

        // Fallback without Gemini still returns TMDB recommendations
        val fallbackRecs = repo.fetchRecommendedForYou(watchHistory = history, mediaType = "show", geminiProvider = null)
        assertTrue(fallbackRecs.isNotEmpty())

        // 3. Newly Available: strictly within last 14 days (2026-06-01 .. 2026-06-15)
        val newlyAvailable = repo.fetchNewlyAvailable(mediaType = "movie", hideCam = true, todayIso = today)
        assertTrue(newlyAvailable.isNotEmpty())
        assertTrue(newlyAvailable.all { it.releaseDate in "2026-06-01".."2026-06-15" })

        // 4. Popular: last 3 months, rating >= 6.5 and >= 20 ratings, capped at 20
        val popular = repo.fetchPopularLast3Months(mediaType = "movie", hideCam = true, todayIso = today)
        assertTrue(popular.isNotEmpty())
        assertTrue(popular.size <= 20)
        assertTrue(popular.all { (it.card.imdb ?: 0.0) >= 6.5 && it.voteCount >= 20 })

        // 5. Coming Soon: next 3 months TV, next 6 months Movies + IMDb + expected release + YouTube trailer
        val comingSoonTv = repo.fetchComingSoon(mediaType = "show", todayIso = today)
        assertTrue(comingSoonTv.isNotEmpty())
        assertTrue(comingSoonTv.all { it.releaseDate in "2026-06-16".."2026-09-15" })
        assertEquals("tt9001001", comingSoonTv.first().imdbId)
        assertEquals("yt_tv_trailer_1", comingSoonTv.first().youtubeTrailerKey)
        assertTrue(comingSoonTv.first().expectedReleaseLabel.isNotBlank())

        val comingSoonMovies = repo.fetchComingSoon(mediaType = "movie", todayIso = today)
        assertTrue(comingSoonMovies.isNotEmpty())
        assertTrue(comingSoonMovies.all { it.releaseDate in "2026-06-16".."2026-12-15" })
        assertEquals("tt9002001", comingSoonMovies.first().imdbId)
        assertEquals("yt_movie_trailer_1", comingSoonMovies.first().youtubeTrailerKey)

        // 6. In Theatres Now: Movies with IMDb details, release date & YouTube trailer (respecting hideCam)
        val inTheatres = repo.fetchInTheatresNow(hideCam = true, todayIso = today)
        assertTrue(inTheatres.isNotEmpty())
        assertTrue(inTheatres.none { it.isCam })
        assertNotNull(inTheatres.first().youtubeTrailerKey)
        assertTrue(inTheatres.first().imdbId.startsWith("tt"))
        assertTrue(inTheatres.first().imdbRating.isNotBlank())
    }

    private class FakeOmdbService : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String): OmdbResponseDto =
            OmdbResponseDto(
                response = "True",
                imdbId = imdbId,
                imdbRating = "8.2",
                imdbVotes = "45,000",
                rated = "PG-13",
                runtime = "118 min",
                year = "2026"
            )

        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ): OmdbResponseDto = OmdbResponseDto(response = "False")
    }

    private class FakeCuratedTmdbService : StubTmdbV3Service() {
        var lastDiscoverTvNetworks: String? = null
        var lastDiscoverMovieCompanies: String? = null

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(
                id = movieId,
                imdbId = "tt9002001",
                title = "Upcoming Cinema $movieId",
                overview = "Exciting theatrical film.",
                releaseDate = "2026-10-15",
                runtime = 124,
                voteAverage = 7.9,
                voteCount = 150,
                posterPath = "/movie_$movieId.jpg",
                externalIds = TmdbExternalIdsDto(imdbId = "tt9002001"),
                videos = TmdbVideosResponseDto(
                    results = listOf(
                        TmdbVideoDto(key = "yt_movie_trailer_1", site = "YouTube", type = "Trailer", official = true)
                    )
                )
            )

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(
                id = tvId,
                name = "Test Series $tvId",
                overview = "Series overview",
                firstAirDate = "2026-08-01",
                status = "Ended",
                voteAverage = 8.1,
                voteCount = 80,
                posterPath = "/tv_$tvId.jpg",
                seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 1, episodeCount = 3, name = "Season 1")),
                externalIds = TmdbExternalIdsDto(imdbId = "tt9001001"),
                videos = TmdbVideosResponseDto(
                    results = listOf(
                        TmdbVideoDto(key = "yt_tv_trailer_1", site = "YouTube", type = "Trailer", official = true)
                    )
                ),
                networks = listOf(TmdbNetworkDto(id = 384, name = "Hallmark Channel"))
            )

        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto =
            TmdbSeasonDetailDto(
                seasonNumber = seasonNumber,
                episodes = listOf(
                    TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 1, name = "Pilot", overview = "First ep", airDate = "2025-01-01", runtime = 45),
                    TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 2, name = "Middle", overview = "Second ep", airDate = "2025-01-08", runtime = 45),
                    TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 3, name = "Future Finale", overview = "Final ep", airDate = "2027-01-01", runtime = 50)
                )
            )

        override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String): TmdbEpisodeDto =
            TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber, name = "Ep $episodeNumber", overview = "Desc", airDate = "2025-01-01", runtime = 45)

        override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()

        override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()

        override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto =
            TmdbFindResponseDto()

        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 4001, title = query, releaseDate = "2025-05-01", posterPath = "/ai_m.jpg", voteAverage = 7.8, voteCount = 120)
                )
            )

        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 5001, name = query, firstAirDate = "2025-05-01", posterPath = "/ai_tv.jpg", voteAverage = 8.4, voteCount = 220)
                )
            )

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
            if (withCompanies != null) lastDiscoverMovieCompanies = withCompanies
            val items = when {
                withCompanies != null -> listOf(
                    TmdbSearchItemDto(id = 810, title = "Hallmark Christmas Romance", releaseDate = "2025-12-01", posterPath = "/hm1.jpg", voteAverage = 7.2, voteCount = 45)
                )
                withKeywords != null -> listOf(
                    TmdbSearchItemDto(id = 820, title = "Spooky Night", releaseDate = "2025-10-15", posterPath = "/hal1.jpg", voteAverage = 7.4, voteCount = 90),
                    TmdbSearchItemDto(id = 821, title = "Spooky Leak (CAM)", releaseDate = "2025-10-20", posterPath = "/hal2.jpg", voteAverage = 6.0, voteCount = 30)
                )
                primaryReleaseDateGte == "2026-06-16" -> listOf(
                    TmdbSearchItemDto(id = 830, title = "Future Blockbuster", releaseDate = "2026-10-15", posterPath = "/cs1.jpg", voteAverage = 8.0, voteCount = 50),
                    TmdbSearchItemDto(id = 831, title = "Too Far Away", releaseDate = "2027-04-01", posterPath = "/cs2.jpg", voteAverage = 8.0, voteCount = 50)
                )
                primaryReleaseDateGte == "2026-06-01" || withWatchMonetizationTypes != null -> listOf(
                    TmdbSearchItemDto(id = 840, title = "Brand New Release", releaseDate = "2026-06-10", posterPath = "/new1.jpg", voteAverage = 7.5, voteCount = 60),
                    TmdbSearchItemDto(id = 841, title = "Stale Old Release", releaseDate = "2026-05-01", posterPath = "/old1.jpg", voteAverage = 7.5, voteCount = 60)
                )
                else -> (1..25).map { idx ->
                    TmdbSearchItemDto(
                        id = 900 + idx,
                        title = "Popular Movie $idx",
                        releaseDate = "2026-05-15",
                        posterPath = "/pop_$idx.jpg",
                        voteAverage = if (idx == 25) 5.2 else 7.8, // idx 25 below 6.5 threshold
                        voteCount = if (idx == 24) 10 else 150,     // idx 24 below 20 ratings threshold
                        popularity = 100.0 - idx
                    )
                }
            }
            return TmdbSearchResponseDto(results = items)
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
        ): TmdbSearchResponseDto {
            if (withNetworks != null) lastDiscoverTvNetworks = withNetworks
            val items = when {
                withNetworks != null || withCompanies != null -> listOf(
                    TmdbSearchItemDto(id = 710, name = "When Calls the Heart", firstAirDate = "2014-01-11", posterPath = "/hm_tv.jpg", voteAverage = 8.0, voteCount = 300)
                )
                firstAirDateGte == "2026-06-16" -> listOf(
                    TmdbSearchItemDto(id = 720, name = "Upcoming Drama", firstAirDate = "2026-08-01", posterPath = "/cs_tv.jpg", voteAverage = 8.1, voteCount = 40),
                    TmdbSearchItemDto(id = 721, name = "Next Year Show", firstAirDate = "2026-11-15", posterPath = "/cs_tv2.jpg", voteAverage = 8.1, voteCount = 40)
                )
                else -> listOf(
                    TmdbSearchItemDto(id = 730, name = "Seasonal Special", firstAirDate = "2025-10-10", posterPath = "/s_tv.jpg", voteAverage = 7.9, voteCount = 120)
                )
            }
            return TmdbSearchResponseDto(results = items)
        }

        override suspend fun getNowPlayingMovies(region: String, page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 880, title = "Theatre Hit", releaseDate = "2026-06-05", posterPath = "/th1.jpg", voteAverage = 8.3, voteCount = 540),
                    TmdbSearchItemDto(id = 881, title = "Theatre Leak (CAM)", releaseDate = "2026-06-05", posterPath = "/th2.jpg", voteAverage = 6.5, voteCount = 80)
                )
            )

        override suspend fun getTvRecommendations(tvId: Int, page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 101, name = "Watched Show", firstAirDate = "2024-01-01", posterPath = "/w.jpg", voteAverage = 8.5, voteCount = 100),
                    TmdbSearchItemDto(id = 5002, name = "Recommended Drama", firstAirDate = "2025-02-01", posterPath = "/rec1.jpg", voteAverage = 8.2, voteCount = 240)
                )
            )
    }
}
