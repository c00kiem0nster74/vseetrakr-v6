package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonDetailDto
import com.example.data.remote.TmdbPersonSearchResponseDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.MetadataRepository
import com.example.data.repository.SeasonalHoliday
import com.example.data.repository.SeasonalWatchlistMerger
import com.example.data.repository.SeasonalWatchlistSyncRepository
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.local.KidsContentFilter
import com.example.ember.EmberCard
import com.example.ember.HomeRailConfigItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class SeasonalPicksDiscoveryAndMergeRobolectricTest {

    private lateinit var db: VSeeTrakrDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            VSeeTrakrDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun fetchSeasonalPicks_broadensAcrossPagesKeywordsGenresAndSearchWhenNarrowReturnsSingleTitle() = runBlocking {
        val fakeTmdb = MultiPageSeasonalTmdbService(
            narrowTvPage1 = listOf(
                TmdbSearchItemDto(
                    id = 88329,
                    name = "Hawkeye",
                    firstAirDate = "2021-11-24",
                    posterPath = "/hawkeye.jpg",
                    voteAverage = 7.9,
                    popularity = 120.0,
                    genreIds = listOf(10759, 18)
                )
            ),
            broadMoviesPage1 = (101..104).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    title = "Broad Christmas Movie P1 $id",
                    releaseDate = "2023-12-01",
                    posterPath = "/bm1_$id.jpg",
                    voteAverage = 7.4,
                    popularity = 90.0 - id * 0.1,
                    genreIds = listOf(10751, 35)
                )
            },
            broadMoviesPage2 = (105..107).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    title = "Broad Christmas Movie P2 $id",
                    releaseDate = "2024-11-20",
                    posterPath = null, // Verify backdrop fallback normalization to w342
                    backdropPath = "/bm2_backdrop_$id.jpg",
                    voteAverage = 7.2,
                    popularity = 80.0 - id * 0.1,
                    genreIds = listOf(10749, 35)
                )
            },
            broadTvPage1 = (201..203).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    name = "Broad Holiday Series P1 $id",
                    firstAirDate = "2022-12-05",
                    posterPath = "/btv1_$id.jpg",
                    voteAverage = 7.5,
                    popularity = 85.0 - id * 0.1,
                    genreIds = listOf(10751, 35)
                )
            },
            broadTvPage2 = (204..206).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    name = "Broad Holiday Series P2 $id",
                    firstAirDate = "2024-12-10",
                    posterPath = "/btv2_$id.jpg",
                    voteAverage = 7.6,
                    popularity = 75.0 - id * 0.1,
                    genreIds = listOf(16, 10751)
                )
            },
            genreMoviesPage1 = (301..304).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    title = "Genre Family Comedy Movie $id",
                    releaseDate = "2021-12-12",
                    posterPath = "/gm_$id.jpg",
                    voteAverage = 7.1,
                    popularity = 65.0,
                    genreIds = listOf(10751, 35)
                )
            },
            genreTvPage1 = (401..404).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    name = "Genre Family TV Show $id",
                    firstAirDate = "2020-11-18",
                    posterPath = "/gtv_$id.jpg",
                    voteAverage = 7.3,
                    popularity = 62.0,
                    genreIds = listOf(10751, 35)
                )
            },
            searchMovies = listOf(
                TmdbSearchItemDto(
                    id = 501,
                    title = "Christmas Classic Search Hit",
                    releaseDate = "1994-11-11",
                    posterPath = "/sm_501.jpg",
                    voteAverage = 7.0,
                    popularity = 55.0,
                    genreIds = listOf(10751)
                ),
                // Duplicate ID across movie & TV should NOT collide
                TmdbSearchItemDto(
                    id = 88329,
                    title = "Christmas Movie Same ID",
                    releaseDate = "2021-12-01",
                    posterPath = "/sm_88329.jpg",
                    voteAverage = 6.9,
                    popularity = 52.0,
                    genreIds = listOf(35)
                )
            ),
            searchTv = listOf(
                TmdbSearchItemDto(
                    id = 601,
                    name = "Holiday Baking Special",
                    firstAirDate = "2023-11-15",
                    posterPath = "/stv_601.jpg",
                    voteAverage = 7.2,
                    popularity = 54.0,
                    genreIds = listOf(10751)
                )
            )
        )

        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "valid_key" },
            omdbApiKeyProvider = { "" }
        )

        val results = repo.fetchSeasonalPicks(
            todayIso = "2026-12-14",
            limit = 26,
            allowNearestHolidayFallback = true
        )

        // Never collapses to a single title like Hawkeye; populates rich balanced movies + TV shows
        assertEquals(25, results.size)
        val movieCount = results.count { !it.card.isShow }
        val tvCount = results.count { it.card.isShow }
        assertTrue("Expected >= 10 seasonal movies, got $movieCount", movieCount >= 10)
        assertTrue("Expected >= 10 seasonal TV shows, got $tvCount", tvCount >= 10)

        // Multi-page queries (page 1 & page 2) with US watch_region and popularity.desc
        assertTrue(fakeTmdb.movieCalls.any { it.page == 1 && it.withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords })
        assertTrue(fakeTmdb.movieCalls.any { it.page == 2 && it.withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords })
        assertTrue(fakeTmdb.tvCalls.any { it.page == 1 && it.withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords })
        assertTrue(fakeTmdb.tvCalls.any { it.page == 2 && it.withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords })
        assertTrue(fakeTmdb.movieCalls.all { it.watchRegion == "US" && it.sortBy == "popularity.desc" })
        assertTrue(fakeTmdb.tvCalls.all { it.watchRegion == "US" && it.sortBy == "popularity.desc" })

        // Movie and TV genre fallbacks use pipe-OR and TV-safe genres
        assertTrue(fakeTmdb.movieCalls.any { it.withGenres == SeasonalHoliday.CHRISTMAS.tmdbGenres && it.withGenres.contains("|") })
        assertTrue(fakeTmdb.tvCalls.any { it.withGenres == SeasonalHoliday.CHRISTMAS.tvTmdbGenres && it.withGenres.contains("|") })
        assertTrue(fakeTmdb.searchMovieQueries.isNotEmpty())
        assertTrue(fakeTmdb.searchTvQueries.isNotEmpty())

        // Strict deduplication by (mediaType, tmdbId): both show/88329 and movie/88329 kept distinct
        assertEquals(results.size, results.map { it.card.key }.distinct().size)
        assertTrue(results.any { it.card.key == "show/88329" })
        assertTrue(results.any { it.card.key == "movie/88329" })

        // Poster normalization (w342 + backdrop fallback), genres, dates, and ratings present
        val backdropFallbackMovie = results.first { it.card.key == "movie/105" }
        assertEquals("https://image.tmdb.org/t/p/w342/bm2_backdrop_105.jpg", backdropFallbackMovie.card.poster)
        assertEquals("2024-11-20", backdropFallbackMovie.card.releaseDate)
        assertTrue(backdropFallbackMovie.card.genres.contains("Comedy"))
        assertEquals(7.2, backdropFallbackMovie.card.imdb ?: 0.0, 0.01)
    }

    @Test
    fun seasonalPicks_crossReferenceAttachesVodBadgesWithoutDroppingUnmatchedTitles() {
        val localVodIndex = VSeeBoxCatalogCrossReferencer.buildIndex(
            listOf(
                EmberCard(
                    key = "show/88329",
                    type = "show",
                    title = "Hawkeye",
                    year = 2021,
                    quality = "4K",
                    availableOnVseeBox = true,
                    catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW
                )
            )
        )

        val seasonalCards = listOf(
            EmberCard(key = "show/88329", type = "show", title = "Hawkeye", year = 2021, genres = listOf("Action", "Adventure")),
            EmberCard(key = "movie/771", type = "movie", title = "Home Alone", year = 1990, genres = listOf("Comedy", "Family")),
            EmberCard(key = "movie/10719", type = "movie", title = "Elf", year = 2003, genres = listOf("Comedy", "Family")),
            EmberCard(key = "movie/99901", type = "movie", title = "Holiday Movie HDCAM", year = 2025, genres = listOf("Comedy"), isCam = true),
            EmberCard(key = "movie/99902", type = "movie", title = "Silent Night Horror", year = 2024, genres = listOf("Horror")),
            EmberCard(key = "show/99903", type = "show", title = "Dash & Lily", year = 2020, genres = listOf("Comedy", "Family"))
        )

        val crossReferenced = VSeeBoxCatalogCrossReferencer.crossReferenceRail(
            cards = seasonalCards,
            index = localVodIndex,
            railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
            todayIso = "2026-12-14"
        )

        // All 6 seasonal cards are preserved (unmatched VOD items are NEVER dropped)
        assertEquals(6, crossReferenced.size)
        val hawkeye = crossReferenced.first { it.key == "show/88329" }
        assertTrue(hawkeye.availableOnVseeBox)
        assertEquals("4K", hawkeye.quality)

        val homeAlone = crossReferenced.first { it.key == "movie/771" }
        assertFalse(homeAlone.availableOnVseeBox)

        // Explicit hideCam and KidsContentFilter apply only when enabled
        val hideCamOnly = crossReferenced.filter { CamVideoDetector.shouldInclude(it.isCamRelease, hideCamVideos = true) }
        assertEquals(5, hideCamOnly.size)
        assertTrue(hideCamOnly.none { it.key == "movie/99901" })

        val kidsFiltered = hideCamOnly.filter { KidsContentFilter.isAllowedForKids(certification = null, genres = it.genres) }
        assertTrue(kidsFiltered.none { it.key == "movie/99902" })
        assertTrue(kidsFiltered.any { it.key == "movie/771" })
    }

    @Test
    fun seasonalWatchlistMerger_preservesManualItemsAndRetainsSameSeasonCacheOnSparseRefresh() {
        val watchlistId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS
        val manual = SyncedWatchlistItemEntity(
            entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, "movie_562"),
            watchlistId = watchlistId,
            mediaKey = "movie_562",
            mediaType = "movie",
            title = "Die Hard",
            year = 1988,
            tmdbId = 562,
            isAutoGenerated = false
        )
        val cachedChristmasAuto = (1..8).map { idx ->
            SyncedWatchlistItemEntity(
                entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, "movie_${7000 + idx}"),
                watchlistId = watchlistId,
                mediaKey = "movie_${7000 + idx}",
                mediaType = "movie",
                title = "Cached Christmas Pick $idx",
                year = 2020 + (idx % 5),
                tmdbId = 7000 + idx,
                isAutoGenerated = true,
                seasonKey = "christmas_2026",
                genresCsv = "Family,Comedy",
                releaseDate = "2023-12-0$idx"
            )
        }
        val existing = listOf(manual) + cachedChristmasAuto

        // Sparse refresh returning ONLY Hawkeye (1 item) for the SAME season must retain cached auto items
        val sparseFresh = listOf(
            CuratedDiscoverItem(
                card = EmberCard(
                    key = "show/88329",
                    type = "show",
                    title = "Hawkeye",
                    year = 2021,
                    genres = listOf("Action", "Adventure"),
                    imdb = 7.9
                ),
                holidayTag = SeasonalHoliday.CHRISTMAS
            )
        )
        val sparseMerged = SeasonalWatchlistMerger.mergeSeasonRefresh(
            watchlistId = watchlistId,
            existingItems = existing,
            freshAutoItems = sparseFresh,
            activeSeasonKey = "christmas_2026"
        )
        assertEquals(10, sparseMerged.size) // 1 manual + Hawkeye + 8 cached same-season auto items
        assertFalse(sparseMerged.first { it.mediaKey == "movie_562" }.isAutoGenerated)
        assertTrue(sparseMerged.any { it.mediaKey == "tv_88329" })
        assertTrue(sparseMerged.any { it.mediaKey == "movie_7001" })

        // Empty refresh (offline) also retains manual + cached auto items
        val emptyMerged = SeasonalWatchlistMerger.mergeSeasonRefresh(
            watchlistId = watchlistId,
            existingItems = existing,
            freshAutoItems = emptyList(),
            activeSeasonKey = "christmas_2026"
        )
        assertEquals(9, emptyMerged.size)
        assertFalse(emptyMerged.first { it.mediaKey == "movie_562" }.isAutoGenerated)

        // Season transition to Easter with fresh Easter items replaces stale Christmas auto items while keeping manual item
        val easterFresh = (8001..8007).map { id ->
            CuratedDiscoverItem(
                card = EmberCard(
                    key = "movie/$id",
                    type = "movie",
                    title = "Easter Pick $id",
                    year = 2024,
                    genres = listOf("Family", "Animation"),
                    imdb = 7.4
                ),
                holidayTag = SeasonalHoliday.EASTER
            )
        }
        val seasonChangeMerged = SeasonalWatchlistMerger.mergeSeasonRefresh(
            watchlistId = watchlistId,
            existingItems = existing,
            freshAutoItems = easterFresh,
            activeSeasonKey = "easter_2027"
        )
        assertEquals(8, seasonChangeMerged.size) // 1 manual + 7 fresh Easter items
        assertFalse(seasonChangeMerged.first { it.mediaKey == "movie_562" }.isAutoGenerated)
        assertTrue(seasonChangeMerged.none { it.seasonKey == "christmas_2026" })
        assertEquals(7, seasonChangeMerged.count { it.isAutoGenerated && it.seasonKey == "easter_2027" })
    }

    @Test
    fun refreshSeasonalWatchlist_outsideActiveWindowUsesNearestHolidayFallbackAndPopulatesList() = runBlocking {
        val dao = db.syncedWatchlistDao()
        val metadataRepo = MetadataRepository(
            tmdbService = MultiPageSeasonalTmdbService(),
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "" }, // Exercise nearest-holiday + resilient fallback outside active window
            omdbApiKeyProvider = { "" }
        )
        val syncRepo = SeasonalWatchlistSyncRepository(watchlistDao = dao, metadataRepo = metadataRepo)

        // Aug 10 is outside active holiday windows -> resolves nearest upcoming (HALLOWEEN_HORROR)
        val result = syncRepo.refreshSeasonalWatchlist(todayIso = "2026-08-10")
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, result.holiday)
        assertEquals("halloween_horror_2026", result.seasonKey)
        assertTrue("Expected populated seasonal picks outside active window, got ${result.totalItems}", result.totalItems >= 4)
        assertTrue(result.cards.any { !it.isShow })
        assertTrue(result.cards.any { it.isShow })
    }

    private data class RecordedDiscoverCall(
        val withKeywords: String?,
        val withGenres: String?,
        val watchRegion: String?,
        val sortBy: String,
        val page: Int
    )

    private class MultiPageSeasonalTmdbService(
        private val narrowMoviesPage1: List<TmdbSearchItemDto> = emptyList(),
        private val narrowTvPage1: List<TmdbSearchItemDto> = emptyList(),
        private val broadMoviesPage1: List<TmdbSearchItemDto> = emptyList(),
        private val broadMoviesPage2: List<TmdbSearchItemDto> = emptyList(),
        private val broadTvPage1: List<TmdbSearchItemDto> = emptyList(),
        private val broadTvPage2: List<TmdbSearchItemDto> = emptyList(),
        private val genreMoviesPage1: List<TmdbSearchItemDto> = emptyList(),
        private val genreTvPage1: List<TmdbSearchItemDto> = emptyList(),
        private val searchMovies: List<TmdbSearchItemDto> = emptyList(),
        private val searchTv: List<TmdbSearchItemDto> = emptyList()
    ) : StubTmdbV3Service() {
        val movieCalls = mutableListOf<RecordedDiscoverCall>()
        val tvCalls = mutableListOf<RecordedDiscoverCall>()
        val searchMovieQueries = mutableListOf<String>()
        val searchTvQueries = mutableListOf<String>()

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(id = movieId)

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(id = tvId)

        override suspend fun getPersonDetails(personId: Int, appendToResponse: String): TmdbPersonDetailDto =
            TmdbPersonDetailDto(id = personId)

        override suspend fun searchPerson(query: String, includeAdult: Boolean): TmdbPersonSearchResponseDto =
            TmdbPersonSearchResponseDto()

        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto =
            TmdbSeasonDetailDto(seasonNumber = seasonNumber)

        override suspend fun getEpisodeDetails(
            tvId: Int,
            seasonNumber: Int,
            episodeNumber: Int,
            appendToResponse: String
        ): TmdbEpisodeDto = TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

        override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto =
            TmdbReviewsResponseDto()

        override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto =
            TmdbReviewsResponseDto()

        override suspend fun findByExternalId(
            externalId: String,
            externalSource: String
        ): TmdbFindResponseDto = TmdbFindResponseDto()

        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto {
            searchMovieQueries += query
            return TmdbSearchResponseDto(results = if (query == SeasonalHoliday.CHRISTMAS.searchQueries.first()) searchMovies else emptyList())
        }

        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto {
            searchTvQueries += query
            return TmdbSearchResponseDto(results = if (query == SeasonalHoliday.CHRISTMAS.searchQueries.first()) searchTv else emptyList())
        }

        override suspend fun discoverMoviesFiltered(
            withGenres: String?,
            withKeywords: String?,
            withWatchProviders: String?,
            watchRegion: String?,
            certificationCountry: String?,
            certification: String?,
            primaryReleaseDateGte: String?,
            primaryReleaseDateLte: String?,
            voteAverageGte: Double?,
            sortBy: String,
            withOriginalLanguage: String?,
            includeAdult: Boolean,
            page: Int
        ): TmdbSearchResponseDto {
            movieCalls += RecordedDiscoverCall(withKeywords, withGenres, watchRegion, sortBy, page)
            val list = when {
                withKeywords == SeasonalHoliday.CHRISTMAS.tmdbKeywords && page == 1 -> narrowMoviesPage1
                withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords && page == 1 -> broadMoviesPage1
                withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords && page == 2 -> broadMoviesPage2
                withGenres == SeasonalHoliday.CHRISTMAS.tmdbGenres && page == 1 -> genreMoviesPage1
                else -> emptyList()
            }
            return TmdbSearchResponseDto(results = list)
        }

        override suspend fun discoverTvFiltered(
            withGenres: String?,
            withKeywords: String?,
            withNetworks: String?,
            withWatchProviders: String?,
            watchRegion: String?,
            certificationCountry: String?,
            certification: String?,
            firstAirDateGte: String?,
            firstAirDateLte: String?,
            voteAverageGte: Double?,
            sortBy: String,
            withOriginalLanguage: String?,
            includeAdult: Boolean,
            page: Int
        ): TmdbSearchResponseDto {
            tvCalls += RecordedDiscoverCall(withKeywords, withGenres, watchRegion, sortBy, page)
            val list = when {
                withKeywords == SeasonalHoliday.CHRISTMAS.tmdbKeywords && page == 1 -> narrowTvPage1
                withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords && page == 1 -> broadTvPage1
                withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords && page == 2 -> broadTvPage2
                withGenres == SeasonalHoliday.CHRISTMAS.tvTmdbGenres && page == 1 -> genreTvPage1
                else -> emptyList()
            }
            return TmdbSearchResponseDto(results = list)
        }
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
}
