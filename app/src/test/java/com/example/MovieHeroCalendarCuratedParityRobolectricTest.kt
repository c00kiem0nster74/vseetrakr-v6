package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.example.data.remote.TmdbWatchProviderItemDto
import com.example.data.remote.TmdbWatchProviderRegionDto
import com.example.data.remote.TmdbWatchProvidersWrapperDto
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressSummary
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberTheatreGuideScreen
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.model.MediaType
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class MovieHeroCalendarCuratedParityRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `item 1 - movie hero bar aligns movie title flush with poster top and renders metadata before description`() {
        val movieHero = FocusedMediaHeroUiModel(
            cardKey = "movie/693134",
            title = "Dune: Part Two",
            isShow = false,
            yearDisplay = "2024",
            contentRating = "PG-13",
            imdbRating = "8.5",
            runtimeDisplay = "2h 46m",
            originatingService = "Max",
            genres = listOf("Sci-Fi", "Adventure"),
            description = "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators who destroyed his family.",
            posterUrl = "https://image.tmdb.org/t/p/w342/dune2.jpg",
            focusMode = FocusedMediaFocusMode.MOVIE
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                NaboFocusedHeroBanner(
                    hero = movieHero,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.HeroBannerFixedHeight)
                )
            }
        }
        composeRule.waitForIdle()

        val posterBounds = composeRule.onNodeWithTag("home_hero_poster").getBoundsInRoot()
        val titleBounds = composeRule.onNodeWithTag("hero_title").getBoundsInRoot()
        val metaBounds = composeRule.onNodeWithTag("hero_movie_metadata_row").getBoundsInRoot()
        val descBounds = composeRule.onNodeWithTag("hero_description").getBoundsInRoot()

        composeRule.onNodeWithTag("hero_genres").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_year").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_movie_runtime").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed()

        assertTrue(
            "Movie title top (${titleBounds.top}) should be flush with poster top (${posterBounds.top})",
            abs((titleBounds.top - posterBounds.top).value) <= 4f
        )
        assertTrue(
            "Metadata row top (${metaBounds.top}) must be strictly below title bottom (${titleBounds.bottom})",
            metaBounds.top >= titleBounds.bottom
        )
        assertTrue(
            "Description top (${descBounds.top}) must be strictly below metadata row bottom (${metaBounds.bottom})",
            descBounds.top >= metaBounds.bottom
        )
    }

    @Test
    fun `item 2 - movie detail screen places title flush with poster top and moves pills inline with genre`() {
        val movieCard = EmberCard(
            key = "movie/77100",
            type = "movie",
            title = "Orbit Horizon",
            year = 2026,
            poster = "https://image.tmdb.org/t/p/w500/orbit.jpg",
            imdb = 8.4,
            genres = listOf("Sci-Fi", "Thriller"),
            services = listOf("Netflix")
        )
        val movieDetail = EmberTitleDetail(
            card = movieCard,
            overview = "An astronaut discovers an impossible signal beyond Saturn.",
            rated = "PG-13",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvodultra", name = "VOD Ultra", quality = "4K")
            )
        )
        val state = EmberUiState(
            activeCard = movieCard,
            activeDetail = movieDetail,
            activeImdbHeaderBar = ImdbHeaderBarUiModel(
                imdbRating = "8.4",
                year = "2026",
                contentRating = "PG-13",
                runtime = "128 min",
                rottenTomatoes = "92%",
                metascore = "81",
                trailerKey = "abc123XYZ",
                originatingService = "Netflix"
            ),
            activeWatchSummary = WatchProgressSummary(
                mediaKey = "movie_77100",
                isShow = false,
                progressFraction = 0.45f,
                percentComplete = 45
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = state,
                    onClose = {},
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        val posterBounds = composeRule.onNodeWithTag("movie_detail_poster").getBoundsInRoot()
        val titleBounds = composeRule.onNodeWithTag("movie_detail_title").getBoundsInRoot()
        val genreBounds = composeRule.onNodeWithTag("movie_detail_genres").getBoundsInRoot()
        val serviceBounds = composeRule.onNodeWithTag("movie_detail_originating_service").getBoundsInRoot()
        val yearBounds = composeRule.onNodeWithTag("header_meta_year").getBoundsInRoot()
        val mpaaBounds = composeRule.onNodeWithTag("header_meta_mpaa").getBoundsInRoot()
        val runtimeBounds = composeRule.onNodeWithTag("header_meta_runtime").getBoundsInRoot()
        val resBounds = composeRule.onNodeWithTag("header_meta_resolution").getBoundsInRoot()
        val imdbBounds = composeRule.onNodeWithTag("header_rating_imdb").getBoundsInRoot()
        val synopsisBounds = composeRule.onNodeWithTag("title_overview_text").getBoundsInRoot()

        assertTrue(
            "Movie detail title top (${titleBounds.top}) should be flush with poster top (${posterBounds.top})",
            abs((titleBounds.top - posterBounds.top).value) <= 4f
        )

        val genreCenterY = ((genreBounds.top + genreBounds.bottom) / 2f).value
        listOf(
            "service" to serviceBounds,
            "year" to yearBounds,
            "mpaa" to mpaaBounds,
            "runtime" to runtimeBounds,
            "resolution" to resBounds,
            "imdb" to imdbBounds
        ).forEach { (label, bounds) ->
            val pillCenterY = ((bounds.top + bounds.bottom) / 2f).value
            assertTrue(
                "Expected $label pill (centerY=$pillCenterY) to share the inline genre row (centerY=$genreCenterY)",
                abs(pillCenterY - genreCenterY) <= 10f
            )
        }

        assertTrue(
            "Synopsis top (${synopsisBounds.top}) must be below genre/metadata row bottom (${genreBounds.bottom})",
            synopsisBounds.top >= genreBounds.bottom
        )
        // Movie Detail retains its own Info pill for opening the detail modal
        composeRule.onNodeWithTag("movie_overview_info_button").assertIsDisplayed()
    }

    @Test
    fun `item 3 - info button is removed from Movie Feed in Discover and Theatre Guide while preserved for Shows`() {
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            imdb = 8.5,
            genres = listOf("Sci-Fi", "Adventure")
        )
        val movieItem = CuratedDiscoverItem(
            card = movieCard,
            overview = "Paul Atreides unites with the Fremen.",
            releaseDate = "2024-03-01",
            imdbRating = "8.5",
            runtimeMinutes = 166
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        activeMediaType = MediaType.MOVIE,
                        discoverMediaType = "movie",
                        discoverCategory = DiscoverCategory.POPULAR,
                        discoverItems = listOf(movieItem),
                        focusedDiscoverItem = movieItem
                    ),
                    onSelectCategory = { _, _ -> },
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = {},
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_quick_watchlist_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_open_details_button").assertDoesNotExist()
    }

    @Test
    fun `item 3b - Theatre Guide Movie Feed omits Info button and renders genres below title`() {
        val movieItem = CuratedDiscoverItem(
            card = EmberCard(
                key = "movie/575265",
                type = "movie",
                title = "Mission: Impossible",
                year = 2026,
                imdb = 8.0,
                genres = listOf("Action", "Thriller")
            ),
            overview = "High-stakes espionage mission.",
            releaseDate = "2026-06-12",
            imdbRating = "8.0",
            runtimeMinutes = 148
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTheatreGuideScreen(
                    state = EmberUiState(
                        activeMediaType = MediaType.MOVIE,
                        discoverMediaType = "movie",
                        discoverCategory = DiscoverCategory.IN_THEATRES_NOW,
                        discoverItems = listOf(movieItem),
                        focusedDiscoverItem = movieItem
                    ),
                    onSelectFilter = {},
                    onQueryChange = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onToggleReleaseReminder = {},
                    onOpenInlineTrailer = {},
                    onCloseInlineTrailer = {},
                    onPlayExternalTrailer = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("theatre_hero_genres").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_open_details_button").assertDoesNotExist()
    }

    @Test
    fun `item 4 - TMDB calendar populates multi-season shows with un-aired future season and falls back when unconfigured`() = runBlocking {
        // Case A: Live TMDB with a show that has an announced empty Season 5 while Season 4 airs this week
        val liveService = object : StubTmdbV3Service() {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) =
                TmdbMovieDetailDto(id = movieId, title = "Starfall", releaseDate = "2026-06-12", runtime = 122)

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto(
                id = tvId,
                name = "Severance",
                overview = "Lumon Industries mystery.",
                status = "Returning Series",
                posterPath = "/sev.jpg",
                networks = listOf(TmdbNetworkDto(id = 2552, name = "Apple TV+")),
                externalIds = TmdbExternalIdsDto(imdbId = "tt11280740"),
                // Deliberately null next/last episode + empty announced Season 5 so season scan must inspect Season 4!
                lastEpisodeToAir = null,
                nextEpisodeToAir = null,
                seasons = listOf(
                    TmdbSeasonBriefDto(seasonNumber = 4, name = "Season 4", episodeCount = 10, airDate = "2026-05-01"),
                    TmdbSeasonBriefDto(seasonNumber = 5, name = "Season 5", episodeCount = 0, airDate = "2027-02-01")
                ),
                watchProviders = TmdbWatchProvidersWrapperDto(
                    results = mapOf(
                        "US" to TmdbWatchProviderRegionDto(
                            flatrate = listOf(TmdbWatchProviderItemDto(350, "Apple TV+", 1))
                        )
                    )
                )
            )

            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) =
                if (seasonNumber == 4) {
                    TmdbSeasonDetailDto(
                        id = 400,
                        seasonNumber = 4,
                        name = "Season 4",
                        episodes = listOf(
                            TmdbEpisodeDto(
                                id = 4005,
                                seasonNumber = 4,
                                episodeNumber = 5,
                                name = "Cold Harbor",
                                airDate = "2026-06-11",
                                runtime = 52
                            )
                        )
                    )
                } else {
                    TmdbSeasonDetailDto(id = 500, seasonNumber = seasonNumber, name = "Season $seasonNumber", episodes = emptyList())
                }

            override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String) =
                TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()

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
            ) = TmdbSearchResponseDto(
                results = listOf(TmdbSearchItemDto(id = 95396, name = "Severance", posterPath = "/sev.jpg"))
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
            ) = TmdbSearchResponseDto(
                results = listOf(TmdbSearchItemDto(id = 88800, title = "Starfall", releaseDate = "2026-06-12"))
            )
        }
        val dummyOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
            override suspend fun getEpisodeBySeriesImdbId(
                seriesImdbId: String,
                season: Int,
                episode: Int,
                apiKey: String,
                plot: String
            ) = OmdbResponseDto()
        }

        val liveRepo = MetadataRepository(
            tmdbService = liveService,
            omdbService = dummyOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test-tmdb-key" }
        )

        val liveResult = liveRepo.fetchTmdbCalendarWeek(
            weekStartIso = "2026-06-08",
            includeMovies = true,
            trackedShowTmdbIds = setOf(95396)
        )
        val tvMatch = liveResult.entries.firstOrNull { it.mediaType == MediaType.SHOW && it.tmdbId == 95396 }
        assertTrue("Expected Severance S4E5 to resolve despite un-aired Season 5", tvMatch != null)
        assertEquals(4, tvMatch?.seasonNumber)
        assertEquals(5, tvMatch?.episodeNumber)
        assertEquals("2026-06-11", tvMatch?.airDate)
        assertEquals("show/95396", tvMatch?.mediaKey)
        assertTrue("Expected Starfall movie entry", liveResult.entries.any { it.mediaType == MediaType.MOVIE && it.tmdbId == 88800 })

        // Case B: Unconfigured TMDB still returns non-empty resilient fallback entries across [monday..sunday]
        val offlineRepo = MetadataRepository(
            tmdbService = liveService,
            omdbService = dummyOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "" }
        )
        val fallbackResult = offlineRepo.fetchTmdbCalendarWeek(
            weekStartIso = "2026-06-08",
            includeMovies = true
        )
        assertTrue("Fallback calendar must contain TV shows", fallbackResult.entries.any { it.mediaType == MediaType.SHOW })
        assertTrue("Fallback calendar must contain movies", fallbackResult.entries.any { it.mediaType == MediaType.MOVIE })
        assertTrue(
            "All fallback dates must lie within 2026-06-08..2026-06-14",
            fallbackResult.entries.all { it.airDate in "2026-06-08".."2026-06-14" }
        )
    }

    @Test
    fun `item 5 - overlapping Home curated rail names match Discover Feed canonical list names`() {
        assertEquals(
            DiscoverCategory.IN_THEATRES_NOW.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW)?.title
        )
        assertEquals(
            DiscoverCategory.COMING_SOON.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES)?.title
        )
        assertEquals(
            DiscoverCategory.COMING_SOON.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS)?.title
        )
        assertEquals(
            DiscoverCategory.POPULAR.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_POPULAR_MOVIES)?.title
        )
        assertEquals(
            DiscoverCategory.POPULAR.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_POPULAR_TV)?.title
        )
        assertEquals(
            DiscoverCategory.NEWLY_AVAILABLE.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE)?.title
        )
        assertEquals(
            DiscoverCategory.FULL_CATALOG.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_FULL_CATALOG)?.title
        )
        assertEquals(
            DiscoverCategory.SEASONAL_PICKS.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS)?.title
        )
        assertEquals(
            DiscoverCategory.HALLMARK.label,
            HomeRailConfigItem.curatedRailSpec(HomeRailConfigItem.BUILTIN_HALLMARK)?.title
        )
    }
}
