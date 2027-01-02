package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedMediaEntity
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.VSeeTrakrDatabase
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
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.data.repository.SeasonalHoliday
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchList
import com.example.ember.HomeRailConfigItem
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberPosterCard
import com.example.ember.ui.EmberWatchlistsScreen
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi")
class BadgesRefreshAndCuratedFeedsRobolectricTest {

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
    fun posterCard_rendersCleanIconOnlyWatchlistBadgeAndWatchedBadge() {
        val showCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            poster = "/severance.jpg"
        )
        val unwatchedCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            poster = "/dune2.jpg"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Row {
                    EmberPosterCard(
                        card = showCard,
                        isWatched = true,
                        isInWatchlist = true,
                        unwatchedCount = 0,
                        onClick = {}
                    )
                    EmberPosterCard(
                        card = unwatchedCard,
                        isWatched = false,
                        isInWatchlist = true,
                        onClick = {}
                    )
                }
            }
        }

        // Clean icon-only Watchlist badge on both cards (no count text)
        composeRule.onNodeWithTag("watchlist_badge_${showCard.key}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_badge_${unwatchedCard.key}", useUnmergedTree = true).assertIsDisplayed()
        // Watched badge on watched card, none on unwatched card, and no unwatched count pill on watched show
        composeRule.onNodeWithTag("watched_badge_${showCard.key}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("watched_badge_${unwatchedCard.key}", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("unwatched_badge_${showCard.key}", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun uiState_allWatchlistMediaKeys_detectsLocalSyncedAndVseeWatchlists() {
        val localShow = EmberCard(key = "show/101", type = "show", title = "Local Show")
        val syncedMovie = EmberCard(key = "movie/202", type = "movie", title = "Synced Movie")
        val vseeShow = EmberCard(key = "show/303", type = "show", title = "vSee Show")
        val nonWatchlist = EmberCard(key = "movie/404", type = "movie", title = "Not Saved")

        val state = EmberUiState(
            watchlistMediaKeys = setOf("tv_101"),
            watchlistMembershipByKey = mapOf("movie_202" to setOf("trakt_watchlist")),
            vseeLists = listOf(EmberWatchList(id = 7, name = "Favorites", items = listOf("show/303")))
        )

        assertTrue(state.isCardInWatchlist(localShow))
        assertTrue(state.isCardInWatchlist(syncedMovie))
        assertTrue(state.isCardInWatchlist(vseeShow))
        assertFalse(state.isCardInWatchlist(nonWatchlist))
    }

    @Test
    fun tvShowWatchedEvaluation_countsOnlyReleasedEpisodesAndIgnoresUndatedOrFutureSeasons() {
        val today = java.time.LocalDate.of(2026, 12, 10)
        val episodes = listOf(
            // Released episodes (all watched)
            EpisodeWatchProgressEntity(
                episodeKey = "tv_95396_s1_e1",
                showMediaKey = "tv_95396",
                seasonNumber = 1,
                episodeNumber = 1,
                airDate = "2026-10-01",
                isWatched = true,
                isAvailable = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = "tv_95396_s1_e2",
                showMediaKey = "tv_95396",
                seasonNumber = 1,
                episodeNumber = 2,
                airDate = "2026-12-10", // Released today -> counts!
                isWatched = true,
                isAvailable = true
            ),
            // Future episode (airDate > today) -> ignored
            EpisodeWatchProgressEntity(
                episodeKey = "tv_95396_s1_e3",
                showMediaKey = "tv_95396",
                seasonNumber = 1,
                episodeNumber = 3,
                airDate = "2026-12-17",
                isWatched = false,
                isAvailable = false
            ),
            // Undated Season 2 TBA episode (airDate blank) -> ignored
            EpisodeWatchProgressEntity(
                episodeKey = "tv_95396_s2_e1",
                showMediaKey = "tv_95396",
                seasonNumber = 2,
                episodeNumber = 1,
                airDate = "",
                isWatched = false,
                isAvailable = false
            ),
            // Partially watched show: 1 watched + 1 released unwatched + 1 undated
            EpisodeWatchProgressEntity(
                episodeKey = "tv_55555_s1_e1",
                showMediaKey = "tv_55555",
                seasonNumber = 1,
                episodeNumber = 1,
                airDate = "2026-09-01",
                isWatched = true,
                isAvailable = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = "tv_55555_s1_e2",
                showMediaKey = "tv_55555",
                seasonNumber = 1,
                episodeNumber = 2,
                airDate = "2026-09-08",
                isWatched = false,
                isAvailable = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = "tv_55555_s2_e1",
                showMediaKey = "tv_55555",
                seasonNumber = 2,
                episodeNumber = 1,
                airDate = "",
                isWatched = false,
                isAvailable = false
            ),
            // Show with only undated episodes -> NOT marked watched
            EpisodeWatchProgressEntity(
                episodeKey = "tv_77777_s1_e1",
                showMediaKey = "tv_77777",
                seasonNumber = 1,
                episodeNumber = 1,
                airDate = "",
                isWatched = false,
                isAvailable = false
            )
        )

        val watchedMap = WatchProgressRepository.evaluateWatchedShowMap(episodes, today = today)
        val unwatchedCounts = WatchProgressRepository.evaluateUnwatchedAiredCounts(episodes, today = today)

        assertEquals(true, watchedMap["tv_95396"])
        assertEquals(0, unwatchedCounts["tv_95396"] ?: 0)

        assertEquals(false, watchedMap["tv_55555"])
        assertEquals(1, unwatchedCounts["tv_55555"])

        assertFalse(watchedMap.containsKey("tv_77777"))
        assertEquals(0, unwatchedCounts["tv_77777"] ?: 0)
    }

    @Test
    fun homeAndDiscoverGrids_immediatelyReRenderOnFilterAndListChangeWithWatchlistBadges() {
        val netflixShow = EmberCard(
            key = "show/1001",
            type = "show",
            title = "Stranger Things",
            year = 2022,
            genres = listOf("Sci-Fi"),
            services = listOf("Netflix"),
            poster = "/st.jpg"
        )
        val hboMovie = EmberCard(
            key = "movie/2002",
            type = "movie",
            title = "Dune",
            year = 2021,
            genres = listOf("Sci-Fi"),
            services = listOf("Max"),
            poster = "/dune.jpg"
        )
        val popularRail = EmberHomeWatchlistRail(
            watchlistId = HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
            name = "Popular Movies",
            source = "curated",
            items = listOf(hboMovie),
            isBuiltinCurated = true
        )
        val recommendedRail = EmberHomeWatchlistRail(
            watchlistId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
            name = "Recommended",
            source = "curated",
            items = listOf(netflixShow, hboMovie),
            isBuiltinCurated = true
        )

        var uiState by mutableStateOf(
            EmberUiState(
                homeWatchlistRails = listOf(recommendedRail, popularRail),
                watchlistMediaKeys = setOf("tv_1001", "movie_2002"),
                movieWatchedMap = mapOf("movie_2002" to true),
                filters = EmberFilters(type = null, watchedFilter = WatchedFilterMode.SHOW_WATCHED)
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = uiState,
                    onQueryChange = {},
                    onUpdateFilters = { transform -> uiState = uiState.copy(filters = transform(uiState.filters)) },
                    onResetFilters = { uiState = uiState.copy(filters = EmberFilters()) },
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }

        // Initially both cards render with clean Watchlist badges and Watched badge on Dune
        composeRule.onNodeWithTag("poster_card_show/1001").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/2002").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_badge_show/1001", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("watched_badge_movie/2002", useUnmergedTree = true).assertIsDisplayed()

        // Apply streaming service filter (Netflix) -> immediately re-filters grid without reload
        composeRule.runOnIdle {
            uiState = uiState.copy(filters = uiState.filters.copy(services = listOf("Netflix")))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/1001").assertIsDisplayed()
        composeRule.onAllNodesWithTag("poster_card_movie/2002").assertCountEquals(0)

        // Clear filter and switch rail to Popular Movies -> immediately renders Popular Movies list
        composeRule.runOnIdle {
            uiState = uiState.copy(filters = EmberFilters(type = null, watchedFilter = WatchedFilterMode.SHOW_WATCHED))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_rail_pill_${HomeRailConfigItem.BUILTIN_POPULAR_MOVIES}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/2002").assertIsDisplayed()
        composeRule.onAllNodesWithTag("poster_card_show/1001").assertCountEquals(0)
    }

    @Test
    fun comingSoon_populatesMoviesAndTvViaTmdbAndStrictlyExcludesReleasedAndHeatOrUltraCatalogItems(): Unit = runBlocking {
        val today = "2026-12-10"
        val repo = MetadataRepository(
            tmdbService = FakeCuratedFeedsTmdbService(),
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        // Build local catalog index containing one movie in Heat VOD (com.google.heatvod) and one TV show in VOD Ultra (com.google.heatvodultra)
        val cachedHeatMovie = CachedMediaEntity(
            mediaKey = "movie_9102",
            title = "Already In Heat VOD Movie",
            mediaType = "MOVIE",
            tmdbId = 9102,
            traktId = 0,
            imdbId = "",
            slug = "already-in-heat-vod-movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            releaseYear = 2027,
            releaseDate = "2027-02-20",
            genresCsv = "",
            contentRating = "",
            tmdbRating = 7.9,
            imdbRating = 0.0,
            rtScore = 0,
            runtimeMinutes = 120,
            totalSeasons = 0,
            totalEpisodes = 0,
            vodAppsCsv = VSeeBoxCatalogCrossReferencer.HEAT_VOD_PACKAGE,
            qualityBadgesCsv = "",
            networksCsv = "",
            deepLinkUrl = null,
            nextAirDate = null,
            nextEpisodeLabel = null
        )
        val cachedUltraShow = CachedMediaEntity(
            mediaKey = "tv_9202",
            title = "Already In VOD Ultra Show",
            mediaType = "SHOW",
            tmdbId = 9202,
            traktId = 0,
            imdbId = "",
            slug = "already-in-vod-ultra-show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            releaseYear = 2027,
            releaseDate = "2027-01-25",
            genresCsv = "",
            contentRating = "",
            tmdbRating = 8.0,
            imdbRating = 0.0,
            rtScore = 0,
            runtimeMinutes = 45,
            totalSeasons = 1,
            totalEpisodes = 8,
            vodAppsCsv = VSeeBoxCatalogCrossReferencer.VOD_ULTRA_PACKAGE,
            qualityBadgesCsv = "",
            networksCsv = "",
            deepLinkUrl = null,
            nextAirDate = null,
            nextEpisodeLabel = null
        )
        val localCatalogIndex = VSeeBoxCatalogCrossReferencer.buildLocalVodCatalogIndex(
            catalogCards = emptyList(),
            cachedMedia = listOf(cachedHeatMovie, cachedUltraShow)
        )

        val comingSoon = repo.fetchDiscoverCategory(
            category = DiscoverCategory.COMING_SOON,
            mediaType = null,
            hideCam = true,
            excludedCatalogIndex = localCatalogIndex,
            todayIso = today,
            limit = 20
        )

        val keys = comingSoon.map { it.card.key }
        // Future movie & future TV show NOT in local Heat/Ultra index ARE included
        assertTrue("Expected genuine future TMDB movie", "movie/9101" in keys)
        assertTrue("Expected genuine future TMDB TV show", "show/9201" in keys)
        // Strictly exclude items present in com.google.heatvod or com.google.heatvodultra
        assertFalse("Must exclude movie present in Heat VOD index", "movie/9102" in keys)
        assertFalse("Must exclude show present in VOD Ultra index", "show/9202" in keys)
        // Strictly exclude items already released/available (releaseDate <= today)
        assertFalse("Must exclude already-released movie", "movie/9103" in keys)
        assertFalse("Must exclude already-aired TV show", "show/9203" in keys)
    }

    @Test
    fun popularItems_populatedGloballyViaTmdbAndRespectActiveFilters(): Unit = runBlocking {
        val repo = MetadataRepository(
            tmdbService = FakeCuratedFeedsTmdbService(),
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        val globalPopular = repo.fetchDiscoverCategory(
            category = DiscoverCategory.POPULAR,
            mediaType = null,
            hideCam = true,
            todayIso = "2026-12-10",
            limit = 20
        )

        assertTrue(globalPopular.any { it.card.key == "movie/8101" })
        assertTrue(globalPopular.any { it.card.key == "show/8201" })
        assertTrue(globalPopular.all { it.categoryTag == DiscoverCategory.POPULAR.label })

        // Verify Popular items still respect active filters (media type + genre + watched)
        val sciFiMoviesOnly = EmberCardFilterEngine.filterDiscoverItems(
            items = globalPopular,
            query = "",
            filters = EmberFilters(
                type = "movie",
                genres = listOf("Sci-Fi"),
                watchedFilter = WatchedFilterMode.HIDE_WATCHED
            ),
            watchedKeys = setOf("movie_8102"),
            watchlistedKeys = emptySet()
        )
        assertEquals(listOf("movie/8101"), sciFiMoviesOnly.map { it.card.key })
    }

    @Test
    fun seasonalList_usesNaboHolidayWindowsAndAutoPicksCurrentSeasonForToday(): Unit = runBlocking {
        assertEquals(SeasonalHoliday.EASTER, SeasonalHoliday.currentForIsoDate("2026-04-01"))
        assertEquals(SeasonalHoliday.USA_PATRIOTIC, SeasonalHoliday.currentForIsoDate("2026-06-20"))
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, SeasonalHoliday.currentForIsoDate("2026-10-20"))
        assertEquals(SeasonalHoliday.CHRISTMAS, SeasonalHoliday.currentForIsoDate("2026-12-10"))
        // Between windows (Aug 10), currentForIsoDate automatically picks the upcoming Nabo window (Halloween)
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, SeasonalHoliday.currentForIsoDate("2026-08-10"))

        val repo = MetadataRepository(
            tmdbService = FakeCuratedFeedsTmdbService(),
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        val decemberPicks = repo.fetchDiscoverCategory(
            category = DiscoverCategory.SEASONAL_PICKS,
            mediaType = null,
            hideCam = true,
            todayIso = "2026-12-10",
            limit = 10
        )
        assertTrue(decemberPicks.isNotEmpty())
        assertTrue(decemberPicks.all { it.holidayTag == SeasonalHoliday.CHRISTMAS })

        // Render Discover Seasonal screen and verify active seasonal pill displays Christmas
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        discoverCategory = DiscoverCategory.SEASONAL_PICKS,
                        activeSeasonalHoliday = SeasonalHoliday.CHRISTMAS,
                        discoverItems = decemberPicks,
                        focusedDiscoverItem = decemberPicks.first(),
                        watchlistMediaKeys = setOf(decemberPicks.first().card.toProgressMediaKey())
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

        composeRule.onNodeWithTag("discover_active_seasonal_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_badge_${decemberPicks.first().card.key}", useUnmergedTree = true).assertIsDisplayed()
        Unit
    }

    @Test
    fun watchlistsScreen_appliesGlobalStreamingServiceFilterAndShowsWatchlistBadges() {
        val cardNetflix = EmberCard(key = "show/11", type = "show", title = "Netflix Original", services = listOf("Netflix"))
        val cardApple = EmberCard(key = "show/22", type = "show", title = "Apple Drama", services = listOf("Apple TV+"))

        val state = EmberUiState(
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_POPULAR_TV,
                    name = "Popular TV Shows",
                    source = "curated",
                    sourceLabel = "Curated",
                    itemCount = 2,
                    isEnabled = true,
                    isBuiltinCurated = true
                )
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_POPULAR_TV,
                    name = "Popular TV Shows",
                    source = "curated",
                    items = listOf(cardNetflix, cardApple),
                    isBuiltinCurated = true
                )
            ),
            watchlistMediaKeys = setOf("tv_11"),
            filters = EmberFilters(services = listOf("Netflix"))
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberWatchlistsScreen(
                    state = state,
                    onOpenVseeSignIn = {},
                    onSelectList = {},
                    onCreateList = {},
                    onRefresh = {},
                    onOpenTitle = {}
                )
            }
        }

        composeRule.onNodeWithTag("watchlist_curated_chip_${HomeRailConfigItem.BUILTIN_POPULAR_TV}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/11").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_badge_show/11", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("poster_card_show/22").assertCountEquals(0)
    }

    private class DummyOmdbService : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String): OmdbResponseDto =
            OmdbResponseDto(response = "False")

        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ): OmdbResponseDto = OmdbResponseDto(response = "False")
    }

    private class FakeCuratedFeedsTmdbService : StubTmdbV3Service() {
        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(id = movieId, title = "Movie $movieId")

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(id = tvId, name = "Show $tvId")

        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto =
            TmdbSeasonDetailDto(seasonNumber = seasonNumber)

        override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String): TmdbEpisodeDto =
            TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

        override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto = TmdbFindResponseDto()
        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()

        override suspend fun getPopularMovies(region: String, page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(
                        id = 8101,
                        title = "Popular Sci-Fi Movie",
                        releaseDate = "2026-11-15",
                        posterPath = "/pop_m1.jpg",
                        genreIds = listOf(878),
                        voteAverage = 8.4,
                        voteCount = 450,
                        popularity = 98.0
                    ),
                    TmdbSearchItemDto(
                        id = 8102,
                        title = "Watched Sci-Fi Movie",
                        releaseDate = "2026-10-10",
                        posterPath = "/pop_m2.jpg",
                        genreIds = listOf(878),
                        voteAverage = 8.0,
                        voteCount = 320,
                        popularity = 90.0
                    )
                )
            )

        override suspend fun getPopularTv(page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(
                        id = 8201,
                        name = "Popular Drama Series",
                        firstAirDate = "2026-09-20",
                        posterPath = "/pop_tv1.jpg",
                        genreIds = listOf(18),
                        voteAverage = 8.6,
                        voteCount = 610,
                        popularity = 95.0
                    )
                )
            )

        override suspend fun getUpcomingMovies(region: String, page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9101, title = "Genuine Upcoming Movie", releaseDate = "2027-02-14", posterPath = "/up_m1.jpg", voteAverage = 8.0, voteCount = 50),
                    TmdbSearchItemDto(id = 9102, title = "Already In Heat VOD Movie", releaseDate = "2027-02-20", posterPath = "/up_m2.jpg", voteAverage = 7.9, voteCount = 40),
                    TmdbSearchItemDto(id = 9103, title = "Already Released Movie", releaseDate = "2026-12-01", posterPath = "/up_m3.jpg", voteAverage = 7.5, voteCount = 100)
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
        ): TmdbSearchResponseDto = when {
            withKeywords != null -> TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9301, title = "Holiday Miracle", releaseDate = "2025-12-05", posterPath = "/xmas1.jpg", voteAverage = 7.9, voteCount = 210)
                )
            )
            primaryReleaseDateGte != null -> TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9101, title = "Genuine Upcoming Movie", releaseDate = "2027-02-14", posterPath = "/up_m1.jpg", voteAverage = 8.0, voteCount = 50),
                    TmdbSearchItemDto(id = 9102, title = "Already In Heat VOD Movie", releaseDate = "2027-02-20", posterPath = "/up_m2.jpg", voteAverage = 7.9, voteCount = 40)
                )
            )
            else -> getPopularMovies(region ?: "US", page)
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
        ): TmdbSearchResponseDto = when {
            withKeywords != null -> TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9401, name = "Christmas Special Series", firstAirDate = "2025-12-01", posterPath = "/xmas_tv1.jpg", voteAverage = 8.1, voteCount = 150)
                )
            )
            firstAirDateGte != null -> TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9201, name = "Genuine Upcoming TV Show", firstAirDate = "2027-01-20", posterPath = "/up_tv1.jpg", voteAverage = 8.2, voteCount = 60),
                    TmdbSearchItemDto(id = 9202, name = "Already In VOD Ultra Show", firstAirDate = "2027-01-25", posterPath = "/up_tv2.jpg", voteAverage = 8.0, voteCount = 55),
                    TmdbSearchItemDto(id = 9203, name = "Already Aired Show", firstAirDate = "2026-11-01", posterPath = "/up_tv3.jpg", voteAverage = 8.5, voteCount = 200)
                )
            )
            else -> getPopularTv(page)
        }

        override suspend fun getOnTheAirTv(page: Int): TmdbSearchResponseDto =
            TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 9203, name = "Already Aired Show", firstAirDate = "2026-11-01", posterPath = "/up_tv3.jpg", voteAverage = 8.5, voteCount = 200)
                )
            )
    }
}
