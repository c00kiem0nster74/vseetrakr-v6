package com.example

import android.content.Context
import android.os.Parcel
import android.view.accessibility.AccessibilityEvent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chuangkevideo.bean.Movie
import com.example.autopilot.AutopilotController
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.VSeeAutopilotService
import com.example.autopilot.VSeeBoxIntentDispatcher
import com.example.autopilot.VSeeBoxNativeApp
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonBriefDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.MetadataRepository
import com.example.data.repository.NewlyAvailableValidator
import com.example.data.repository.ResilientCuratedFallbackCatalog
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.HomeRailConfigItem
import com.example.model.UserAccount
import com.example.worker.WatchCompletionWorker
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutopilotContinueWatchingAndRailsRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var unconfiguredMetadataRepo: MetadataRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val emptyTmdb = object : StubTmdbV3Service() {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto(id = movieId)
            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto(id = tvId)
            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto(seasonNumber = seasonNumber)
            override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String) =
                TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)
            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        }
        val emptyOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
            override suspend fun getEpisodeBySeriesImdbId(seriesImdbId: String, season: Int, episode: Int, apiKey: String, plot: String) =
                OmdbResponseDto()
        }
        unconfiguredMetadataRepo = MetadataRepository(
            tmdbService = emptyTmdb,
            omdbService = emptyOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "" },
            omdbApiKeyProvider = { "" }
        )
    }

    @After
    fun tearDown() {
        AutopilotController.setServiceConnected(false, null)
        db.close()
    }

    @Test
    fun standaloneAutopilot_serviceSurvivesLifecycleAndMovieParcelableRoundTrips() {
        val controller = Robolectric.buildService(VSeeAutopilotService::class.java)
        val service = controller.create().get()

        // Must survive onAccessibilityEvent with null / arbitrary events without throwing or unbinding
        service.onAccessibilityEvent(null)
        val heatHomeEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = HeatVodLauncher.HEAT_VOD
            className = "com.chuangkevideo.MainActivity"
        }
        var homeCallbackFired = false
        AutopilotController.onHeatVodHome = { homeCallbackFired = true }
        service.onAccessibilityEvent(heatHomeEvent)
        heatHomeEvent.recycle()
        assertTrue("Heat VOD MainActivity transition must notify HeatVodLaunchActivity", homeCallbackFired)
        AutopilotController.onHeatVodHome = null

        // Verify defensive onInterrupt / onUnbind / onDestroy survive cleanly
        service.onInterrupt()
        service.onUnbind(null)
        controller.destroy()

        // Verify com.chuangkevideo.bean.Movie Parcelable exact wire round-trip
        val original = Movie().apply {
            contentId = "550"
            titleEn = "Fight Club"
            type = 0
            releaseYear = 1999
            seriesId = ""
            seasonIndex = 0
            episodeIndex = 0
        }
        val parcel = Parcel.obtain()
        original.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val restored = Movie.CREATOR.createFromParcel(parcel)
        parcel.recycle()
        assertEquals("550", restored.contentId)
        assertEquals("Fight Club", restored.titleEn)
        assertEquals(0, restored.type)
        assertEquals(1999, restored.releaseYear)

        // Verify direct standalone native launch intents for Heat VOD, VOD Ultra, Heat Live, Live Ultra
        val heatVodIntent = VSeeBoxIntentDispatcher.buildSplashIntent(VSeeBoxNativeApp.HEAT_VOD)
        val vodUltraIntent = VSeeBoxIntentDispatcher.buildVodUltraDeepIntent(context, "Severance", seasonNumber = 2, episodeNumber = 3)
        val heatLiveIntent = VSeeBoxIntentDispatcher.buildLiveChannelDeepIntent(context, VSeeBoxNativeApp.HEAT_LIVE, 206, "ESPN")
        val liveUltraIntent = VSeeBoxIntentDispatcher.buildLiveChannelDeepIntent(context, VSeeBoxNativeApp.LIVE_ULTRA, 42, "HBO")
        assertEquals(HeatVodLauncher.HEAT_VOD, heatVodIntent.component?.packageName)
        assertEquals(HeatVodLauncher.VOD_ULTRA, vodUltraIntent.component?.packageName)
        assertEquals("com.google.heatlive", heatLiveIntent.component?.packageName)
        assertEquals("com.google.liveultra", liveUltraIntent.component?.packageName)

        // UsageStats fallback degrades cleanly to null/false when no foreground events are present
        assertNull(AutopilotController.detectForegroundComponentViaUsageStats(context))
        assertFalse(AutopilotController.isHeatVodHomeVisibleViaUsageStats(context))
        assertNull(AutopilotController.heatVodInFront(context))
    }

    @Test
    fun watchedThreshold_defaultIs85PercentWithExactFourPresets() {
        assertEquals(0.85f, UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD, 0.0001f)
        assertEquals(0.85, WatchCompletionWorker.WATCHED_THRESHOLD_FRACTION, 0.0001)
        assertEquals(85.0, WatchCompletionWorker.WATCHED_THRESHOLD_PERCENT, 0.0001)
        assertEquals(0.85, UserAccount().watchedThreshold, 0.0001)

        val presets = UserPreferencesDataStore.WATCHED_THRESHOLD_PRESETS
        assertEquals(4, presets.size)
        assertEquals(
            listOf(
                0.80f to "80%",
                0.85f to "85% (Default)",
                0.90f to "90%",
                0.95f to "95%"
            ),
            presets
        )
    }

    @Test
    fun continueWatchingSorter_enforcesEligibilityPrioritySortingAndEmptyMessage() {
        assertEquals("Nothing Available to Continue Right Now.", ContinueWatchingSorter.EMPTY_STATE_MESSAGE)

        // Eligibility boundaries
        assertTrue(ContinueWatchingSorter.isMovieEligible(progress = 0.95f, isWatched = false))
        assertFalse("Movies at >= 96% must be excluded from Continue Watching", ContinueWatchingSorter.isMovieEligible(progress = 0.96f, isWatched = false))
        assertFalse("Watched movies must be excluded", ContinueWatchingSorter.isMovieEligible(progress = 0.50f, isWatched = true))
        assertTrue(ContinueWatchingSorter.isShowEligible(progress = 0.40f, unwatchedCount = 0, watchedThreshold = 0.85f))
        assertTrue(ContinueWatchingSorter.isShowEligible(progress = 0f, unwatchedCount = 3, watchedThreshold = 0.85f))
        assertFalse(ContinueWatchingSorter.isShowEligible(progress = 0f, unwatchedCount = 0, watchedThreshold = 0.85f))

        // Priority sorting: Group 1 (partially watched shows & movies) BEFORE Group 2 (unwatched shows),
        // then lastActivityMs descending, then unwatchedCount descending
        val items = listOf(
            // Group 2 (unwatched show, more recent timestamp than partial movie, 4 unwatched)
            ContinueWatchingRailItem(
                card = EmberCard(key = "show/1", type = "show", title = "Ready Show Recent"),
                progressFraction = 0f,
                unwatchedCount = 4,
                lastActivityMs = 5_000L
            ),
            // Group 2 (unwatched show, same timestamp, 9 unwatched -> should beat 4 unwatched!)
            ContinueWatchingRailItem(
                card = EmberCard(key = "show/2", type = "show", title = "Ready Show Many Eps"),
                progressFraction = 0f,
                unwatchedCount = 9,
                lastActivityMs = 5_000L
            ),
            // Group 1 (partially watched movie at 60%, older activity)
            ContinueWatchingRailItem(
                card = EmberCard(key = "movie/10", type = "movie", title = "Partial Movie Older"),
                progressFraction = 0.60f,
                unwatchedCount = 0,
                lastActivityMs = 2_000L
            ),
            // Group 1 (partially watched show at 40% < 85%, newer activity)
            ContinueWatchingRailItem(
                card = EmberCard(key = "show/3", type = "show", title = "Partial Show Newer"),
                progressFraction = 0.40f,
                unwatchedCount = 5,
                lastActivityMs = 3_000L
            ),
            // Ineligible movie at 97% (must be filtered out)
            ContinueWatchingRailItem(
                card = EmberCard(key = "movie/99", type = "movie", title = "Almost Done Movie"),
                progressFraction = 0.97f,
                unwatchedCount = 0,
                lastActivityMs = 9_000L
            ),
            // Ineligible show with 0 progress and 0 unwatched (must be filtered out)
            ContinueWatchingRailItem(
                card = EmberCard(key = "show/99", type = "show", title = "Caught Up Show"),
                progressFraction = 0f,
                unwatchedCount = 0,
                lastActivityMs = 9_000L
            )
        )

        val sorted = ContinueWatchingSorter.filterAndSort(items, watchedThreshold = 0.85f)
        assertEquals(
            listOf("show/3", "movie/10", "show/2", "show/1"),
            sorted.map { it.card.key }
        )
    }

    @Test
    fun curatedRailsAndTheatreGuide_neverRenderEmptyEvenWithoutTmdb() = runBlocking {
        val today = "2026-08-10" // deliberately outside all 4 holiday windows!

        // Every single one of the 11 Nabo-style curated rails must return non-empty results
        for (spec in HomeRailConfigItem.CURATED_11_SPECS) {
            val items = unconfiguredMetadataRepo.fetchCuratedHomeRail(
                railId = spec.railId,
                hideCam = true,
                todayIso = today,
                limit = 10
            )
            assertTrue("Curated rail '${spec.title}' (${spec.railId}) must never be empty", items.isNotEmpty())
        }

        // Theatre Guide must also return non-empty theatrical titles with full Nabo metadata
        val theatreItems = unconfiguredMetadataRepo.fetchTheatreGuideMovies(region = "US", pages = 1..2, minVoteCount = 30)
        assertTrue("Theatre Guide must never be empty", theatreItems.isNotEmpty())
        assertTrue(theatreItems.all { it.mpaaRating.isNotBlank() && it.director.isNotBlank() && it.topCast.isNotEmpty() })
    }

    @Test
    fun newlyAvailable_rejectsEndedOldShowsAndStaleSeasonFinaleMilestones() = runBlocking {
        val today = "2026-06-15"

        val endedOldShow = EmberCard(
            key = "show/1396",
            type = "show",
            title = "Breaking Bad",
            year = 2008,
            releaseDate = "2008-01-20",
            lastAirDate = "2013-09-29",
            addedAt = "2026-06-14" // even if re-indexed in VOD yesterday, it ended 13 years ago!
        )
        val staleAddedRecentShow = EmberCard(
            key = "show/200",
            type = "show",
            title = "Old Catalog Entry",
            year = 2026,
            releaseDate = "2026-06-01",
            lastAirDate = "2026-06-01",
            addedAt = "2026-05-01" // added > 14 days ago -> rejected
        )
        val genuinelyNewShow = EmberCard(
            key = "show/300",
            type = "show",
            title = "Fresh Premiere Show",
            year = 2026,
            releaseDate = "2026-06-05",
            lastAirDate = "2026-06-10",
            addedAt = "2026-06-12" // added within 14 days AND aired within 30 days -> accepted!
        )

        assertFalse(NewlyAvailableValidator.isCardEligibleForNewlyAvailable(endedOldShow, today))
        assertFalse(NewlyAvailableValidator.isCardEligibleForNewlyAvailable(staleAddedRecentShow, today))
        assertTrue(NewlyAvailableValidator.isCardEligibleForNewlyAvailable(genuinelyNewShow, today))

        val newlyAvailable = unconfiguredMetadataRepo.fetchNewlyAvailable(
            mediaType = null,
            hideCam = true,
            todayIso = today,
            catalogNewCards = listOf(endedOldShow, staleAddedRecentShow, genuinelyNewShow),
            limit = 10
        )
        assertTrue(newlyAvailable.any { it.card.key == "show/300" })
        assertFalse("Old ended show must never appear in Newly Available", newlyAvailable.any { it.card.key == "show/1396" })
        assertFalse("Item added >14 days ago must not appear in Newly Available", newlyAvailable.any { it.card.key == "show/200" })

        // TV milestone guard: ended show from 2013 must NEVER be tagged as a recent Season/Series Finale
        val oldShowDto = TmdbTvDetailDto(
            id = 1396,
            name = "Breaking Bad",
            status = "Ended",
            firstAirDate = "2008-01-20",
            seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 5, episodeCount = 16)),
            lastEpisodeToAir = TmdbEpisodeDto(seasonNumber = 5, episodeNumber = 16, airDate = "2013-09-29"),
            nextEpisodeToAir = null
        )
        val baseOldItem = CuratedDiscoverItem(card = endedOldShow)
        val taggedOld = unconfiguredMetadataRepo.applyTvMilestones(baseOldItem, oldShowDto, todayIso = today)
        assertNull("Ended show from 2013 must not get a recent finale badge", taggedOld.milestoneBadgeLabel)

        // Meanwhile, a finale that genuinely aired 5 days ago DOES receive its finale badge
        val recentFinaleDto = TmdbTvDetailDto(
            id = 300,
            name = "Fresh Finale Show",
            status = "Returning Series",
            firstAirDate = "2026-04-01",
            seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 1, episodeCount = 10)),
            lastEpisodeToAir = TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 10, airDate = "2026-06-10"),
            nextEpisodeToAir = null
        )
        val taggedRecent = unconfiguredMetadataRepo.applyTvMilestones(CuratedDiscoverItem(card = genuinelyNewShow), recentFinaleDto, todayIso = today)
        assertNotNull("Recent finale within 30 days must receive SEASON FINALE badge", taggedRecent.milestoneBadgeLabel)
        assertTrue(taggedRecent.isSeasonFinale)
    }

    @Test
    fun recommendedForYou_unifiedSearchAndFilterPipelineMatchesAccurately() {
        val recommendedItems = ResilientCuratedFallbackCatalog.recommendedForYou()
        assertTrue(recommendedItems.isNotEmpty())

        // 1. Query search across mixed Recommended for You items (Movies + TV Shows)
        val severanceHits = EmberCardFilterEngine.filterDiscoverItems(
            items = recommendedItems,
            query = "Severance",
            filters = EmberFilters(type = null, hideCam = true)
        )
        assertEquals(1, severanceHits.size)
        assertEquals("Severance", severanceHits.first().card.title)

        // 2. Genre + Media Type filter
        val sciFiMovies = EmberCardFilterEngine.filterDiscoverItems(
            items = recommendedItems,
            query = "",
            filters = EmberFilters(type = "movie", genres = listOf("Sci-Fi"), hideCam = true)
        )
        assertTrue(sciFiMovies.isNotEmpty())
        assertTrue(sciFiMovies.all { !it.card.isShow && it.card.genres.any { g -> g.equals("Sci-Fi", ignoreCase = true) } })

        // 3. Rating + Sort filter
        val highRated = EmberCardFilterEngine.filterDiscoverItems(
            items = recommendedItems,
            query = "",
            filters = EmberFilters(type = null, imdbMin = 8.5, sort = "imdb_desc", hideCam = true)
        )
        assertTrue(highRated.isNotEmpty())
        assertTrue(highRated.all { (it.card.imdb ?: 0.0) >= 8.5 })
    }
}
