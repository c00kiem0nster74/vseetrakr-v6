package com.example

import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.local.OmdbCacheDao
import com.example.data.local.OmdbCacheEntity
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
import com.example.data.remote.TmdbVideoDto
import com.example.data.remote.TmdbVideosResponseDto
import com.example.data.repository.MetadataRepository
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchHistorySeed
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberPosterCard
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class CuratedHomeRailsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `all 11 Nabo-style curated rails are defined in exact order and default enabled`() {
        val specs = HomeRailConfigItem.CURATED_11_SPECS
        assertEquals(11, specs.size)
        val expectedIds = listOf(
            HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
            HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW,
            HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE,
            HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS,
            HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES,
            HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS,
            HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
            HomeRailConfigItem.BUILTIN_POPULAR_TV,
            HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES,
            HomeRailConfigItem.BUILTIN_TOP_RATED_TV
        )
        assertEquals(expectedIds, specs.map { it.railId })
        assertTrue(specs.all { it.isDefaultEnabled })
        assertEquals(11, HomeRailConfigItem.DEFAULT_ENABLED_CURATED_RAIL_IDS.size)
        assertTrue(HomeRailConfigItem.isBuiltinRailId(HomeRailConfigItem.BUILTIN_TOP_RATED_TV))
        assertTrue(HomeRailConfigItem.isBuiltinRailId(HomeRailConfigItem.BUILTIN_HALLMARK))
    }

    @Test
    fun `MetadataRepository fetches all 11 curated rails via unified dispatcher`(): Unit = runBlocking {
        val repo = MetadataRepository(
            tmdbService = FakeCuratedTmdbService(),
            omdbService = FakeOmdbService(),
            omdbCacheDao = InMemoryOmdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" }
        )

        val traktRec = EmberCard(
            key = "movie/9001",
            type = "movie",
            title = "Trakt Rec Odyssey",
            year = 2025,
            imdb = 8.4,
            imdbId = "tt9001001"
        )
        val traktPopMovie = EmberCard(
            key = "movie/9002",
            type = "movie",
            title = "Trakt Blockbuster",
            year = 2026,
            imdb = 8.1
        )
        val traktPopShow = EmberCard(
            key = "show/9003",
            type = "show",
            title = "Trakt Hit Series",
            year = 2026,
            imdb = 8.6
        )
        val watchHistory = listOf(
            WatchHistorySeed(tmdbId = 101, isShow = false, title = "Dune")
        )

        val resultsByRail = HomeRailConfigItem.CURATED_11_SPECS.associate { spec ->
            spec.railId to repo.fetchCuratedHomeRail(
                railId = spec.railId,
                hideCam = true,
                watchHistory = watchHistory,
                traktRecommendations = listOf(traktRec),
                traktPopularMovies = listOf(traktPopMovie),
                traktPopularShows = listOf(traktPopShow),
                todayIso = "2026-04-15",
                limit = 12
            )
        }

        // Every single one of the 11 curated rails must return non-empty results
        HomeRailConfigItem.CURATED_11_SPECS.forEach { spec ->
            val items = resultsByRail[spec.railId].orEmpty()
            assertTrue("Expected non-empty rail for ${spec.title} (${spec.railId})", items.isNotEmpty())
        }

        // Recommended for You prioritizes Trakt personal recommendations first
        val recRail = resultsByRail[HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU].orEmpty()
        assertEquals("movie/9001", recRail.first().card.key)

        // Upcoming Trailers attaches YouTube trailer key to cards
        val trailersRail = resultsByRail[HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS].orEmpty()
        assertTrue(trailersRail.any { !it.card.trailerKey.isNullOrBlank() })

        // Popular Movies merges Trakt + TMDB popular
        val popMovies = resultsByRail[HomeRailConfigItem.BUILTIN_POPULAR_MOVIES].orEmpty()
        assertTrue(popMovies.any { it.card.key == "movie/9002" })
        assertTrue(popMovies.any { it.card.key == "movie/701" })

        // Popular TV merges Trakt + TMDB popular
        val popTv = resultsByRail[HomeRailConfigItem.BUILTIN_POPULAR_TV].orEmpty()
        assertTrue(popTv.any { it.card.key == "show/9003" })
        assertTrue(popTv.any { it.card.key == "show/801" })

        // Top Rated Movies & TV map genre IDs onto EmberCard
        val topMovies = resultsByRail[HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES].orEmpty()
        assertTrue(topMovies.first().card.genres.contains("Sci-Fi"))
        val topTv = resultsByRail[HomeRailConfigItem.BUILTIN_TOP_RATED_TV].orEmpty()
        assertTrue(topTv.first().card.genres.contains("Drama"))
    }

    @Test
    fun `VSeeBoxCatalogCrossReferencer matches Heat VOD catalog, tags Streaming Now vs Coming Soon, and propagates CAM`() {
        val catalog = listOf(
            EmberCard(
                key = "movie/501",
                type = "movie",
                title = "Galactic Horizon",
                year = 2026,
                imdbId = "tt0501000",
                quality = "4K",
                genres = listOf("Sci-Fi", "Action"),
                isCam = false
            ),
            EmberCard(
                key = "movie/502",
                type = "movie",
                title = "Cinema Leak",
                year = 2026,
                quality = "HD-CAM",
                isCam = true
            )
        )
        val index = VSeeBoxCatalogCrossReferencer.buildIndex(catalog)

        // Match by IMDb ID -> Streaming Now + 4K quality hydrated
        val theaterMatch = VSeeBoxCatalogCrossReferencer.crossReferenceCard(
            card = EmberCard(
                key = "movie/99999",
                type = "movie",
                title = "Galactic Horizon",
                year = 2026,
                imdbId = "tt0501000",
                releaseDate = "2026-04-01"
            ),
            index = index,
            railId = HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW,
            todayIso = "2026-04-15"
        )
        assertTrue(theaterMatch.availableOnVseeBox)
        assertEquals(VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW, theaterMatch.catalogStatus)
        assertEquals("4K", theaterMatch.quality)
        assertFalse(theaterMatch.isCamRelease)

        // Match by normalized title + year with CAM release on vSeeBox -> CAM propagated + Streaming Now
        val camMatch = VSeeBoxCatalogCrossReferencer.crossReferenceCard(
            card = EmberCard(
                key = "movie/88888",
                type = "movie",
                title = "Cinema Leak",
                year = 2026,
                releaseDate = "2026-04-10"
            ),
            index = index,
            railId = HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW,
            todayIso = "2026-04-15"
        )
        assertTrue(camMatch.availableOnVseeBox)
        assertTrue(camMatch.isCamRelease)
        assertEquals(VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW, camMatch.catalogStatus)

        // Unreleased upcoming movie NOT in vSeeBox catalog -> Coming Soon
        val upcomingUnmatched = VSeeBoxCatalogCrossReferencer.crossReferenceCard(
            card = EmberCard(
                key = "movie/77777",
                type = "movie",
                title = "Future Blockbuster",
                year = 2026,
                releaseDate = "2026-09-18"
            ),
            index = index,
            railId = HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES,
            todayIso = "2026-04-15"
        )
        assertFalse(upcomingUnmatched.availableOnVseeBox)
        assertEquals(VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON, upcomingUnmatched.catalogStatus)
    }

    @Test
    fun `EmberCardFilterEngine enforces Search, type, Hide CAM, genres, year, IMDb, 4K, and sort`() {
        val cards = listOf(
            EmberCard(
                key = "movie/1",
                type = "movie",
                title = "Solaris Prime",
                year = 2025,
                imdb = 8.7,
                quality = "4K",
                genres = listOf("Sci-Fi", "Drama"),
                isCam = false
            ),
            EmberCard(
                key = "movie/2",
                type = "movie",
                title = "Solaris Bootleg",
                year = 2026,
                imdb = 7.9,
                quality = "CAM",
                genres = listOf("Sci-Fi"),
                isCam = true
            ),
            EmberCard(
                key = "show/3",
                type = "show",
                title = "Andor Chronicles",
                year = 2024,
                imdb = 9.1,
                quality = "1080p",
                genres = listOf("Sci-Fi", "Action"),
                isCam = false
            )
        )

        // Hide CAM filters out movie/2 (type = null matches both movies and shows)
        val hideCamFiltered = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(type = null, hideCam = true)
        )
        assertEquals(listOf("movie/1", "show/3"), hideCamFiltered.map { it.key })

        // Search query + Movies only + 4K + IMDb min + allGenres
        val advancedFiltered = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(
                type = "movie",
                hideCam = true,
                fourK = true,
                imdbMin = 8.0,
                genres = listOf("Sci-Fi", "Drama"),
                allGenres = true,
                yearMin = 2024,
                yearMax = 2026
            ),
            query = "solaris"
        )
        assertEquals(listOf("movie/1"), advancedFiltered.map { it.key })

        // Sort by IMDb descending puts show/3 (9.1) ahead of movie/1 (8.7)
        val sortedByImdb = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(type = null, hideCam = true, sort = "imdb")
        )
        assertEquals(listOf("show/3", "movie/1"), sortedByImdb.map { it.key })
    }

    @Test
    fun `EmberPosterCard renders red top-left CAM badge and Streaming Now or Coming Soon status badge`() {
        val camStreamingCard = EmberCard(
            key = "movie/cam1",
            type = "movie",
            title = "Theater Rip",
            year = 2026,
            isCam = true,
            catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW,
            availableOnVseeBox = true
        )
        val comingSoonCard = EmberCard(
            key = "movie/soon1",
            type = "movie",
            title = "Holiday Feature",
            year = 2026,
            isCam = false,
            catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Row {
                    EmberPosterCard(
                        card = camStreamingCard,
                        onClick = {},
                        modifier = androidx.compose.ui.Modifier.width(140.dp)
                    )
                    EmberPosterCard(
                        card = comingSoonCard,
                        onClick = {},
                        modifier = androidx.compose.ui.Modifier.width(140.dp)
                    )
                }
            }
        }

        composeRule.onNodeWithTag("cam_badge_movie/cam1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("status_badge_movie/cam1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Streaming Now", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("status_badge_movie/soon1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Coming Soon", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `EmberHomeScreen filters curated rails with Search and Hide CAM and opens Customize Rails overlay with all 11 rails`() {
        var resetClicked = false
        val configs = HomeRailConfigItem.CURATED_11_SPECS.mapIndexed { idx, spec ->
            HomeRailConfigItem(
                railId = spec.railId,
                name = spec.title,
                source = "curated",
                sourceLabel = spec.sourceLabel,
                itemCount = 2,
                isEnabled = true,
                sortOrder = idx,
                isBuiltinCurated = true
            )
        }
        val rails = listOf(
            EmberHomeWatchlistRail(
                watchlistId = HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW,
                name = "In Theaters Now",
                source = "curated",
                isBuiltinCurated = true,
                items = listOf(
                    EmberCard(
                        key = "movie/clean1",
                        type = "movie",
                        title = "Dune Messiah",
                        year = 2026,
                        imdb = 8.9,
                        catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW,
                        availableOnVseeBox = true,
                        isCam = false
                    ),
                    EmberCard(
                        key = "movie/cam2",
                        type = "movie",
                        title = "Dune Bootleg CAM",
                        year = 2026,
                        imdb = 6.5,
                        catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW,
                        availableOnVseeBox = true,
                        isCam = true
                    )
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        query = "Dune",
                        filters = EmberFilters(type = null, hideCam = true),
                        homeRailConfigs = configs,
                        homeWatchlistRails = rails,
                        cards = rails.first().items
                    ),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onCardFocused = {},
                    onContinueWatchingFocused = {},
                    onMoveHomeWatchlistRail = { _, _ -> },
                    onToggleWatchlistOnHome = { _, _ -> },
                    onResetHomeRails = { resetClicked = true }
                )
            }
        }

        // Clean matching card is shown in the curated rail while CAM card is filtered out
        composeRule.onNodeWithTag("home_rail_${HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW}")
            .assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("Dune Bootleg CAM", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Open Customize Home Rails overlay and verify Reset 11 Rails + always-enabled Up/Down controls
        composeRule.onNodeWithTag("customize_home_rails_button").performClick()
        composeRule.onNodeWithTag("customize_home_rails_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("dlg_reset_11_rails_button").assertIsDisplayed().performClick()
        assertTrue(resetClicked)
        // Top rail's Move Up button stays enabled so D-pad focus never ejects at boundary
        composeRule.onNodeWithTag("dlg_rail_up_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}")
            .assertIsEnabled()
    }

    @Test
    fun `EmberHomeRailsManagerSection renders all 11 curated rails and keeps boundary arrows enabled for focus lock`() {
        var movedRail: Pair<String, Boolean>? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(),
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
                    onToggleWatchlistOnHome = { _, _ -> },
                    onMoveHomeWatchlistRail = { id, up -> movedRail = id to up },
                    onOpenImportOverlay = {},
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }

        composeRule.onNodeWithTag("lists_home_rails_section").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rails_reset_defaults_button").assertIsDisplayed()
        // First enabled rail's Up button stays enabled (no Compose focus ejection at index 0)
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}")
            .assertIsEnabled()
        // Second enabled rail's Up button triggers reorder callback
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU}")
            .assertIsEnabled()
            .performClick()
        assertNotNull(movedRail)
        assertEquals(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU to true, movedRail)
    }

    private class InMemoryOmdbCacheDao : OmdbCacheDao {
        private val map = LinkedHashMap<String, OmdbCacheEntity>()
        override suspend fun getByImdbId(imdbId: String): OmdbCacheEntity? = map[imdbId]
        override suspend fun upsert(entity: OmdbCacheEntity) { map[entity.imdbId] = entity }
        override suspend fun pruneOlderThan(olderThanMs: Long) {}
    }

    private class FakeOmdbService : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ) = OmdbResponseDto()
    }

    private class FakeCuratedTmdbService : TmdbV3Service {
        private fun movie(id: Int, title: String, date: String, rating: Double = 8.2) = TmdbSearchItemDto(
            id = id,
            title = title,
            releaseDate = date,
            posterPath = "/poster_$id.jpg",
            voteAverage = rating,
            voteCount = 500,
            genreIds = listOf(878, 28)
        )

        private fun tv(id: Int, name: String, date: String, rating: Double = 8.5) = TmdbSearchItemDto(
            id = id,
            name = name,
            firstAirDate = date,
            posterPath = "/poster_tv_$id.jpg",
            voteAverage = rating,
            voteCount = 420,
            genreIds = listOf(18, 10765)
        )

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto(id = movieId)
        override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto(id = tvId)
        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()
        override suspend fun getEpisodeDetails(
            tvId: Int,
            seasonNumber: Int,
            episodeNumber: Int,
            appendToResponse: String
        ) = TmdbEpisodeDto()
        override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
        override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
        override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()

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
            includeAdult: Boolean,
            page: Int
        ) = TmdbSearchResponseDto(
            results = listOf(
                movie(101, "Spring Blockbuster", primaryReleaseDateGte ?: "2026-04-10"),
                movie(102, "Future Sci-Fi", "2026-06-20")
            )
        )

        override suspend fun discoverTv(
            withGenres: String?,
            withKeywords: String?,
            withNetworks: String?,
            firstAirDateGte: String?,
            firstAirDateLte: String?,
            airDateGte: String?,
            airDateLte: String?,
            voteAverageGte: Double?,
            voteCountGte: Int?,
            sortBy: String,
            includeAdult: Boolean,
            page: Int
        ) = TmdbSearchResponseDto(
            results = listOf(
                tv(201, "Upcoming Drama Series", firstAirDateGte ?: "2026-05-01"),
                tv(202, "Fresh Streaming Show", "2026-04-12")
            )
        )

        override suspend fun getNowPlayingMovies(region: String, page: Int) = TmdbSearchResponseDto(
            results = listOf(movie(301, "Now In Theaters", "2026-04-05"))
        )

        override suspend fun getUpcomingMovies(region: String, page: Int) = TmdbSearchResponseDto(
            results = listOf(movie(401, "Coming This Summer", "2026-07-04"))
        )

        override suspend fun getPopularMovies(region: String, page: Int) = TmdbSearchResponseDto(
            results = listOf(movie(701, "TMDB Popular Movie", "2026-03-15"))
        )

        override suspend fun getPopularTv(page: Int) = TmdbSearchResponseDto(
            results = listOf(tv(801, "TMDB Popular TV", "2026-03-20"))
        )

        override suspend fun getTopRatedMovies(region: String, page: Int) = TmdbSearchResponseDto(
            results = listOf(movie(711, "Critics Masterpiece", "2024-11-01", rating = 9.2))
        )

        override suspend fun getTopRatedTv(page: Int) = TmdbSearchResponseDto(
            results = listOf(tv(811, "Peak Television", "2024-09-12", rating = 9.4))
        )

        override suspend fun getOnTheAirTv(page: Int) = TmdbSearchResponseDto(
            results = listOf(tv(821, "On The Air Next Week", "2026-05-05"))
        )

        override suspend fun getMovieRecommendations(movieId: Int, page: Int) = TmdbSearchResponseDto(
            results = listOf(movie(601, "TMDB Recommended Movie", "2025-10-10"))
        )

        override suspend fun getMovieVideos(movieId: Int) = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(
                    key = "ytTrailer_$movieId",
                    site = "YouTube",
                    type = "Trailer",
                    official = true
                )
            )
        )

        override suspend fun getTvVideos(tvId: Int) = TmdbVideosResponseDto(
            results = listOf(
                TmdbVideoDto(
                    key = "ytTvTrailer_$tvId",
                    site = "YouTube",
                    type = "Trailer",
                    official = true
                )
            )
        )
    }
}
