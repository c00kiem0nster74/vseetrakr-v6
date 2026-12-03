package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbRatingItemDto
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeCreditsDto
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonCreditDto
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
import com.example.data.remote.TmdbVideoDto
import com.example.data.remote.TmdbVideosResponseDto
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.data.repository.TheatreAvailabilityStatus
import com.example.data.repository.TheatreCatalogCrossReferencer
import com.example.data.repository.TheatreReleaseReminder
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSidebar
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class TheatreGuideRobolectricTest {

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
    fun `fetchTheatreGuideMovies fetches pages 1 and 2, enforces minimum vote count 30, and enriches Nabo metadata`() = runBlocking {
        val fakeTmdb = FakeTheatreTmdbService()
        val fakeOmdb = FakeTheatreOmdbService()
        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "tmdb_key" },
            omdbApiKeyProvider = { "omdb_key" }
        )

        val movies = repo.fetchTheatreGuideMovies(region = "US", pages = 1..2, minVoteCount = 30)

        // Verified both page 1 and page 2 requested with region=US
        assertEquals(listOf("US" to 1, "US" to 2), fakeTmdb.nowPlayingCalls)

        // Low vote_count (12 and 29) must be excluded; duplicate ID across pages deduplicated
        assertEquals(listOf(9101, 9102, 9103), movies.map { it.card.tmdbId })

        val dune = movies.first { it.card.tmdbId == 9101 }
        assertEquals("2026-05-22", dune.releaseDate)
        assertEquals("May 22, 2026", dune.expectedReleaseLabel)
        assertEquals("PG-13", dune.mpaaRating)
        assertEquals(148, dune.runtimeMinutes)
        assertEquals("8.5", dune.imdbRating)
        assertEquals("198,400", dune.imdbVotes)
        assertEquals("94%", dune.rottenTomatoes)
        assertEquals("84", dune.metascore)
        assertEquals("Denis Villeneuve", dune.director)
        assertEquals(listOf("Timothée Chalamet", "Zendaya", "Florence Pugh"), dune.topCast)
        assertEquals("ytKeyDune99", dune.youtubeTrailerKey)
        assertTrue(dune.overview.contains("Arrakis"))
    }

    @Test
    fun `TheatreCatalogCrossReferencer classifies In Theaters Only, Streaming Now CAM, and Streaming Now HD`() {
        val theatricalOnly = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9101", type = "movie", title = "Dune Messiah", year = 2026, imdbId = "tt9101")
        )
        val camOnVod = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9102", type = "movie", title = "Starfall", year = 2026, imdbId = "tt9102")
        )
        val hdOnVod = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9103", type = "movie", title = "Neon Runner", year = 2026, imdbId = "tt9103")
        )

        val localCatalog = listOf(
            EmberCard(
                key = "movie/9102",
                type = "movie",
                title = "Starfall",
                year = 2026,
                quality = "HDCAM",
                isCam = true,
                availableOnVseeBox = true
            ),
            EmberCard(
                key = "movie/9103",
                type = "movie",
                title = "Neon Runner",
                year = 2026,
                quality = "4K",
                isCam = false,
                availableOnVseeBox = true
            )
        )

        val results = TheatreCatalogCrossReferencer.crossReferenceAll(
            items = listOf(theatricalOnly, camOnVod, hdOnVod),
            catalogCards = localCatalog
        )

        val r1 = results[0]
        assertEquals(TheatreAvailabilityStatus.IN_THEATERS_ONLY, r1.theatreAvailability)
        assertFalse(r1.isStreamingNow)
        assertFalse(r1.isCam)

        val r2 = results[1]
        assertEquals(TheatreAvailabilityStatus.STREAMING_CAM, r2.theatreAvailability)
        assertTrue(r2.isStreamingNow)
        assertTrue(r2.isCam)

        val r3 = results[2]
        assertEquals(TheatreAvailabilityStatus.STREAMING_HD, r3.theatreAvailability)
        assertTrue(r3.isStreamingNow)
        assertFalse(r3.isCam)

        // Cloud detail cross-reference with VOD Ultra HD source upgrades In Theaters Only -> Streaming Now HD
        val cloudDetail = EmberTitleDetail(
            card = EmberCard(key = "movie/9101", type = "movie", title = "Dune Messiah", quality = "1080p", availableOnVseeBox = true),
            apps = listOf(EmberAppAvailability(key = "vod_ultra", name = "VOD Ultra", quality = "1080p"))
        )
        val cloudMerged = TheatreCatalogCrossReferencer.applyCatalogMatch(r1, matchedCard = null, resolvedDetail = cloudDetail)
        assertEquals(TheatreAvailabilityStatus.STREAMING_HD, cloudMerged.theatreAvailability)
        assertTrue(cloudMerged.hasVodUltra)
        assertFalse(cloudMerged.isCam)
    }

    @Test
    fun `UserPreferencesDataStore persists theatrical release reminders toggle`() = runTest {
        val prefs = UserPreferencesDataStore(context)
        val reminder = TheatreReleaseReminder(
            tmdbId = 9101,
            title = "Dune Messiah",
            releaseDate = "May 22, 2026"
        )
        val added = prefs.toggleTheatreReminder(reminder)
        assertTrue(added)
        assertTrue(prefs.theatreRemindersFlow.first().any { it.tmdbId == 9101 })

        val removed = prefs.toggleTheatreReminder(reminder)
        assertFalse(removed)
        assertTrue(prefs.theatreRemindersFlow.first().none { it.tmdbId == 9101 })
    }

    @Test
    fun `EmberTheatreGuideScreen renders Nabo metadata, filter pills, CAM badges, inline trailer, watchlist, and reminder actions`() {
        val inTheatersMovie = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9101", type = "movie", title = "Dune Messiah", year = 2026, imdb = 8.5, runtime = 148),
            overview = "Paul Atreides confronts the consequences of his holy war across the imperium.",
            releaseDate = "2026-05-22",
            expectedReleaseLabel = "May 22, 2026",
            imdbId = "tt9101",
            imdbRating = "8.5",
            imdbVotes = "198,400",
            rottenTomatoes = "94%",
            metascore = "84",
            mpaaRating = "PG-13",
            runtimeMinutes = 148,
            director = "Denis Villeneuve",
            topCast = listOf("Timothée Chalamet", "Zendaya", "Florence Pugh"),
            youtubeTrailerKey = "ytKeyDune99",
            isCam = false,
            theatreAvailability = TheatreAvailabilityStatus.IN_THEATERS_ONLY
        )
        val camStreamingMovie = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9102", type = "movie", title = "Starfall", year = 2026, imdb = 7.2, isCam = true, quality = "CAM"),
            overview = "A rogue pilot navigates an orbital collapse.",
            releaseDate = "2026-05-15",
            expectedReleaseLabel = "May 15, 2026",
            imdbRating = "7.2",
            mpaaRating = "PG-13",
            runtimeMinutes = 119,
            isCam = true,
            theatreAvailability = TheatreAvailabilityStatus.STREAMING_CAM,
            hasHeatVod = true,
            vodQuality = "CAM"
        )
        val hdStreamingMovie = CuratedDiscoverItem(
            card = EmberCard(key = "movie/9103", type = "movie", title = "Neon Runner", year = 2026, imdb = 8.0, quality = "4K"),
            overview = "Cyberpunk courier thriller.",
            releaseDate = "2026-05-01",
            expectedReleaseLabel = "May 1, 2026",
            imdbRating = "8.0",
            mpaaRating = "R",
            runtimeMinutes = 126,
            isCam = false,
            theatreAvailability = TheatreAvailabilityStatus.STREAMING_HD,
            hasVodUltra = true,
            vodQuality = "4K"
        )

        var uiState by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                discoverMediaType = "movie",
                discoverCategory = DiscoverCategory.IN_THEATRES_NOW,
                discoverFilters = EmberFilters(type = "movie", hideCam = false),
                discoverItems = listOf(inTheatersMovie, camStreamingMovie, hdStreamingMovie),
                focusedDiscoverItem = inTheatersMovie,
                theatreGuideFilter = "all"
            )
        )
        var openedTraktFilters = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = uiState,
                    onSelectCategory = { _, _ -> },
                    onQueryChange = { q -> uiState = uiState.copy(discoverQuery = q) },
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = { item -> uiState = uiState.copy(focusedDiscoverItem = item) },
                    onQuickToggleWatchlist = { card ->
                        val key = card.toProgressMediaKey()
                        val next = if (key in uiState.watchlistMediaKeys) uiState.watchlistMediaKeys - key else uiState.watchlistMediaKeys + key
                        uiState = uiState.copy(watchlistMediaKeys = next)
                    },
                    onPlayTrailer = {},
                    onShowMessage = {},
                    onOpenTraktFilters = { openedTraktFilters = true },
                    onSelectTheatreFilter = { filter -> uiState = uiState.copy(theatreGuideFilter = filter) },
                    onToggleReleaseReminder = { item ->
                        val id = item.card.tmdbId
                        val next = if (id in uiState.theatreReminderTmdbIds) uiState.theatreReminderTmdbIds - id else uiState.theatreReminderTmdbIds + id
                        uiState = uiState.copy(theatreReminderTmdbIds = next)
                    },
                    onOpenInlineTrailer = { item -> uiState = uiState.copy(inlineTrailerItem = item) },
                    onCloseInlineTrailer = { uiState = uiState.copy(inlineTrailerItem = null) }
                )
            }
        }

        // 1. Verify Theatre Guide screen, top bar segmented pills, and quick actions
        composeRule.onNodeWithTag("ember_theatre_guide_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_filter_in_theaters_only").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_filter_streaming_now").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_trakt_filters_button").assertIsDisplayed()

        // 2. Verify full Nabo theatrical metadata on focused "In Theaters Only" hero
        composeRule.onNodeWithTag("theatre_hero_availability_badge").assertTextContains("In Theaters Only", substring = true)
        composeRule.onNodeWithTag("discover_release_date_pill").assertTextContains("May 22, 2026", substring = true)
        composeRule.onNodeWithTag("theatre_hero_mpaa_badge").assertTextContains("PG-13")
        composeRule.onNodeWithTag("theatre_hero_runtime_badge").assertTextContains("2h 28m", substring = true)
        composeRule.onNodeWithTag("discover_imdb_info_pill").assertTextContains("8.5", substring = true)
        composeRule.onNodeWithTag("discover_imdb_info_pill").assertTextContains("198,400", substring = true)
        composeRule.onNodeWithTag("theatre_hero_rt_pill").assertTextContains("94%", substring = true)
        composeRule.onNodeWithTag("theatre_hero_metascore_pill").assertTextContains("84", substring = true)
        composeRule.onNodeWithTag("theatre_hero_director").assertTextContains("Denis Villeneuve", substring = true)
        composeRule.onNodeWithTag("theatre_hero_cast").assertTextContains("Timothée Chalamet", substring = true)
        composeRule.onNodeWithTag("theatre_hero_synopsis").assertTextContains("Paul Atreides", substring = true)

        // 3. Verify CAM badge rendered on CAM-streaming poster card
        composeRule.onNodeWithTag("theatre_card_cam_movie/9102", useUnmergedTree = true).assertIsDisplayed()

        // 4. Full actions on "In Theaters Only" movie: Watchlist, Release Reminder, Inline YouTube Trailer
        composeRule.onNodeWithTag("discover_quick_watchlist_button").performClick()
        composeRule.waitForIdle()
        assertTrue("movie_9101" in uiState.watchlistMediaKeys)

        composeRule.onNodeWithTag("theatre_reminder_button").performClick()
        composeRule.waitForIdle()
        assertTrue(9101 in uiState.theatreReminderTmdbIds)
        composeRule.onNodeWithTag("theatre_reminder_button").assertTextContains("Reminder Set", substring = true)

        composeRule.onNodeWithTag("discover_play_trailer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theatre_inline_trailer_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("theatre_inline_trailer_title").assertTextContains("Dune Messiah", substring = true)
        composeRule.onNodeWithTag("theatre_inline_trailer_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theatre_inline_trailer_modal").assertDoesNotExist()

        // 5. Top bar segmented filters & quick actions work
        composeRule.onNodeWithTag("theatre_filter_in_theaters_only").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/9101").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/9102").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_movie/9103").assertDoesNotExist()

        composeRule.onNodeWithTag("theatre_filter_streaming_now").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/9101").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_movie/9102").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/9103").assertIsDisplayed()

        // Search quick action filters movies
        composeRule.onNodeWithTag("theatre_search_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("theatre_search_input").performTextInput("Neon")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/9103").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/9102").assertDoesNotExist()

        // Trakt Filters quick action invokes drawer callback
        composeRule.onNodeWithTag("theatre_trakt_filters_button").performClick()
        composeRule.waitForIdle()
        assertTrue(openedTraktFilters)
    }

    @Test
    fun `Discover sidebar exposes Theatre Guide under Movies In Theatres Now`() {
        var selectedDiscover: Pair<String, DiscoverCategory>? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                    current = EmberScreen.Home,
                    isExpanded = true,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = {},
                    onOpenSettings = {},
                    selectedListsSection = "calendar",
                    discoverMediaType = "movie",
                    discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                    showTraktHub = false,
                    onSelectListsSection = {},
                    onSelectDiscover = { type, cat -> selectedDiscover = type to cat }
                )
            }
        }

        composeRule.onNodeWithTag("nav_discover").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover_movies").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover_movie_in_theatres").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("In Theatres Now (Theatre Guide)", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover_movie_in_theatres").performClick()
        composeRule.waitForIdle()
        assertEquals("movie" to DiscoverCategory.IN_THEATRES_NOW, selectedDiscover)
    }

    private class FakeTheatreTmdbService : TmdbV3Service {
        val nowPlayingCalls = mutableListOf<Pair<String, Int>>()

        override suspend fun getNowPlayingMovies(region: String, page: Int): TmdbSearchResponseDto {
            nowPlayingCalls += region to page
            return when (page) {
                1 -> TmdbSearchResponseDto(
                    results = listOf(
                        TmdbSearchItemDto(id = 9101, title = "Dune Messiah", releaseDate = "2026-05-22", posterPath = "/dune.jpg", backdropPath = "/dune_bg.jpg", voteAverage = 8.4, voteCount = 1200),
                        TmdbSearchItemDto(id = 9199, title = "Obscure Short", releaseDate = "2026-05-20", posterPath = "/short.jpg", voteAverage = 6.0, voteCount = 12),
                        TmdbSearchItemDto(id = 9102, title = "Starfall", releaseDate = "2026-05-15", posterPath = "/starfall.jpg", backdropPath = "/starfall_bg.jpg", voteAverage = 7.2, voteCount = 85)
                    )
                )
                2 -> TmdbSearchResponseDto(
                    results = listOf(
                        // Duplicate from page 1
                        TmdbSearchItemDto(id = 9102, title = "Starfall", releaseDate = "2026-05-15", posterPath = "/starfall.jpg", voteAverage = 7.2, voteCount = 85),
                        // Below threshold (29 < 30)
                        TmdbSearchItemDto(id = 9198, title = "Borderline Indie", releaseDate = "2026-05-10", posterPath = "/indie.jpg", voteAverage = 7.0, voteCount = 29),
                        // Exactly at threshold (30 >= 30)
                        TmdbSearchItemDto(id = 9103, title = "Neon Runner", releaseDate = "2026-05-01", posterPath = "/neon.jpg", backdropPath = "/neon_bg.jpg", voteAverage = 8.0, voteCount = 30)
                    )
                )
                else -> TmdbSearchResponseDto()
            }
        }

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto = when (movieId) {
            9101 -> TmdbMovieDetailDto(
                id = 9101,
                title = "Dune Messiah",
                overview = "Paul Atreides leads Arrakis into an uncertain destiny.",
                releaseDate = "2026-05-20",
                runtime = 148,
                voteAverage = 8.4,
                voteCount = 1200,
                imdbId = "tt9101",
                posterPath = "/dune.jpg",
                backdropPath = "/dune_bg.jpg",
                externalIds = TmdbExternalIdsDto(imdbId = "tt9101"),
                releaseDates = TmdbReleaseDatesWrapperDto(
                    results = listOf(
                        TmdbReleaseDateCountryDto(
                            iso31661 = "US",
                            releaseDates = listOf(
                                TmdbReleaseDateEntryDto(certification = "PG-13", type = 3, releaseDate = "2026-05-22T00:00:00.000Z")
                            )
                        )
                    )
                ),
                videos = TmdbVideosResponseDto(
                    results = listOf(
                        TmdbVideoDto(key = "ytKeyDune99", site = "YouTube", type = "Trailer", official = true)
                    )
                ),
                credits = TmdbEpisodeCreditsDto(
                    cast = listOf(
                        TmdbPersonCreditDto(id = 1, name = "Timothée Chalamet", character = "Paul Atreides"),
                        TmdbPersonCreditDto(id = 2, name = "Zendaya", character = "Chani"),
                        TmdbPersonCreditDto(id = 3, name = "Florence Pugh", character = "Princess Irulan")
                    ),
                    crew = listOf(
                        TmdbPersonCreditDto(id = 10, name = "Denis Villeneuve", job = "Director", department = "Directing")
                    )
                )
            )
            else -> TmdbMovieDetailDto(
                id = movieId,
                title = "Movie $movieId",
                releaseDate = "2026-05-01",
                runtime = 120,
                voteAverage = 7.5,
                voteCount = 50,
                imdbId = "tt$movieId",
                externalIds = TmdbExternalIdsDto(imdbId = "tt$movieId")
            )
        }

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(id = tvId, seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 1)))
        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto = TmdbSeasonDetailDto()
        override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String): TmdbEpisodeDto = TmdbEpisodeDto()
        override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto = TmdbReviewsResponseDto()
        override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto = TmdbFindResponseDto()
        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun discoverMovies(
            withGenres: String?, withKeywords: String?, withCompanies: String?,
            primaryReleaseDateGte: String?, primaryReleaseDateLte: String?,
            voteAverageGte: Double?, voteCountGte: Int?, sortBy: String,
            region: String?, includeAdult: Boolean, page: Int
        ): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun discoverTv(
            withGenres: String?, withKeywords: String?, withNetworks: String?,
            firstAirDateGte: String?, firstAirDateLte: String?, airDateGte: String?, airDateLte: String?,
            voteAverageGte: Double?, voteCountGte: Int?, sortBy: String,
            includeAdult: Boolean, page: Int
        ): TmdbSearchResponseDto = TmdbSearchResponseDto()
        override suspend fun getTvRecommendations(tvId: Int, page: Int): TmdbSearchResponseDto = TmdbSearchResponseDto()
    }

    private class FakeTheatreOmdbService : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String): OmdbResponseDto =
            OmdbResponseDto(
                response = "True",
                imdbId = imdbId,
                imdbRating = "8.5",
                imdbVotes = "198,400",
                metascore = "84",
                rated = "PG-13",
                runtime = "148 min",
                year = "2026",
                ratings = listOf(OmdbRatingItemDto(source = "Rotten Tomatoes", value = "94%"))
            )

        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ): OmdbResponseDto = OmdbResponseDto(response = "False")
    }
}
