package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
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
import com.example.data.remote.TmdbPersonCombinedCreditsDto
import com.example.data.remote.TmdbPersonCreditWorkDto
import com.example.data.remote.TmdbPersonDetailDto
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
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.ShowStatusFormatter
import com.example.data.repository.WatchProgressSummary
import com.example.ember.CachedCardServiceInfo
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.LocalBaseFontScale
import com.example.ember.ui.LocalPosterScale
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.ember.ui.UiScalingConfig
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.TvSelectableChip
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class ChangeList2ParityTmdbCalendarRobolectricTest {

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
    fun `item 1 and 3 - movie detail hero poster is exact 128x192, bottom aligned with chips, Info opens dialog, strict chip order`() {
        val movieCard = EmberCard(
            key = "movie/77100",
            type = "movie",
            title = "Orbit Horizon",
            year = 2026,
            poster = "https://image.tmdb.org/t/p/w500/orbit.jpg",
            imdb = 8.4,
            genres = listOf("Sci-Fi", "Thriller")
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
                trailerKey = "abc123XYZ"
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
                CompositionLocalProvider(
                    LocalPosterScale provides 1.4f,
                    LocalBaseFontScale provides 1.0f
                ) {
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
        }
        composeRule.waitForIdle()

        val posterBounds = composeRule.onNodeWithTag("movie_detail_poster").getBoundsInRoot()
        val posterWidthDp = posterBounds.right - posterBounds.left
        val posterHeightDp = posterBounds.bottom - posterBounds.top
        assertEquals(UiScalingConfig.HERO_POSTER_WIDTH_DP.value, posterWidthDp.value, 1.5f)
        assertEquals(UiScalingConfig.HERO_POSTER_HEIGHT_DP.value, posterHeightDp.value, 1.5f)

        val actionRowBounds = composeRule.onNodeWithTag("title_detail_action_row").getBoundsInRoot()
        assertTrue(
            "Action row bottom (${actionRowBounds.bottom}) should align with poster bottom (${posterBounds.bottom})",
            abs((actionRowBounds.bottom - posterBounds.bottom).value) <= 6f
        )

        // Verify exact chip order: Info, Trailer, Watchlist, Rate, Mark as Watched, Watch on Heat, Watch on Ultra
        val infoBounds = composeRule.onNodeWithTag("movie_overview_info_button").getBoundsInRoot()
        val trailerBounds = composeRule.onNodeWithTag("watch_trailer_button").getBoundsInRoot()
        val watchlistBounds = composeRule.onNodeWithTag("consolidated_watchlist_chip").getBoundsInRoot()
        val rateBounds = composeRule.onNodeWithTag("movie_personal_rating_chip").getBoundsInRoot()
        val watchedBounds = composeRule.onNodeWithTag("movie_watched_toggle_button").getBoundsInRoot()
        val heatBounds = composeRule.onNodeWithTag("watch_heat_vod_button").getBoundsInRoot()
        val ultraBounds = composeRule.onNodeWithTag("watch_vod_ultra_button").getBoundsInRoot()

        assertEquals(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP.value, (infoBounds.bottom - infoBounds.top).value, 2f)
        assertTrue(infoBounds.left < trailerBounds.left)
        assertTrue(trailerBounds.left < watchlistBounds.left)
        assertTrue(watchlistBounds.left < rateBounds.left)
        assertTrue(rateBounds.left < watchedBounds.left)
        assertTrue(watchedBounds.left < heatBounds.left)
        assertTrue(heatBounds.left < ultraBounds.left)

        // Clicking Info opens full Movie Overview Dialog
        composeRule.onNodeWithTag("movie_overview_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movie_overview_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_overview_synopsis")
            .assertTextContains("An astronaut discovers an impossible signal beyond Saturn.")
    }

    @Test
    fun `item 1 and 7 - show detail uses 128x192 poster and displays returning date`() {
        val showCard = EmberCard(
            key = "show/88100",
            type = "show",
            title = "Severed Horizon",
            year = 2024,
            poster = "https://image.tmdb.org/t/p/w500/show.jpg",
            imdb = 8.9
        )
        val showState = EmberUiState(
            activeCard = showCard,
            activeDetail = EmberTitleDetail(card = showCard, overview = "A sci-fi thriller series."),
            activeSeasons = listOf(
                EmberSeason(
                    number = 1,
                    episodes = listOf(EmberEpisode(episode = 1, title = "Pilot", airDate = "2024-02-01"))
                )
            ),
            activeImdbHeaderBar = ImdbHeaderBarUiModel(
                imdbRating = "8.9",
                year = "2024",
                contentRating = "TV-MA",
                showStatus = "Returning Series",
                expectedReturnDateIso = "2027-03-14"
            ),
            activeWatchSummary = WatchProgressSummary(
                mediaKey = "tv_88100",
                isShow = true,
                watchedCount = 1,
                totalAiredCount = 8,
                unwatchedAiredCount = 7,
                progressFraction = 0.125f,
                percentComplete = 13
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                CompositionLocalProvider(LocalPosterScale provides 1.4f) {
                    EmberTitleOverlay(
                        state = showState,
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
        }
        composeRule.waitForIdle()

        val showPoster = composeRule.onNodeWithTag("show_detail_poster").getBoundsInRoot()
        assertEquals(UiScalingConfig.HERO_POSTER_WIDTH_DP.value, (showPoster.right - showPoster.left).value, 1.5f)
        assertEquals(UiScalingConfig.HERO_POSTER_HEIGHT_DP.value, (showPoster.bottom - showPoster.top).value, 1.5f)
        composeRule.onNodeWithTag("show_returning_status_badge")
            .assertIsDisplayed()
            .assertTextContains("Returns Mar 14, 2027")
    }

    @Test
    fun `item 1 and 7 - Home hero banner maintains 128x192 poster and displays Returning when no date is announced`() {
        val heroReturningNoDate = FocusedMediaHeroUiModel(
            cardKey = "show/9001",
            title = "Nightfall Protocol",
            isShow = true,
            yearDisplay = "2025–Present",
            contentRating = "TV-14",
            imdbRating = "8.2",
            description = "Returning thriller with no announced next date yet.",
            showStatus = "Returning Series",
            expectedReturnDateIso = ""
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                CompositionLocalProvider(LocalPosterScale provides 1.4f) {
                    Column {
                        NaboFocusedHeroBanner(hero = heroReturningNoDate)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val homePoster = composeRule.onNodeWithTag("home_hero_poster").getBoundsInRoot()
        assertEquals(UiScalingConfig.HERO_POSTER_WIDTH_DP.value, (homePoster.right - homePoster.left).value, 1.5f)
        assertEquals(UiScalingConfig.HERO_POSTER_HEIGHT_DP.value, (homePoster.bottom - homePoster.top).value, 1.5f)
        composeRule.onNodeWithTag("hero_show_status_badge")
            .assertIsDisplayed()
            .assertTextContains("Returning")
    }

    @Test
    fun `item 2 - UnscaledChipScope protects chips from global fontScale while regular text scales`() {
        composeRule.setContent {
            VSeeTrakrTheme {
                val baseDensity = LocalDensity.current
                Column {
                    CompositionLocalProvider(
                        LocalBaseFontScale provides 1.0f,
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.0f)
                    ) {
                        TvSelectableChip(
                            label = "Action Chip",
                            selected = true,
                            onClick = {},
                            modifier = Modifier.testTag("chip_1x")
                        )
                        Text(text = "Scaled Body Sample", modifier = Modifier.testTag("body_1x"))
                    }
                    CompositionLocalProvider(
                        LocalBaseFontScale provides 1.0f,
                        LocalDensity provides Density(baseDensity.density, fontScale = 1.6f)
                    ) {
                        TvSelectableChip(
                            label = "Action Chip",
                            selected = true,
                            onClick = {},
                            modifier = Modifier.testTag("chip_16x")
                        )
                        Text(text = "Scaled Body Sample", modifier = Modifier.testTag("body_16x"))
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val c1 = composeRule.onNodeWithTag("chip_1x").getBoundsInRoot()
        val c16 = composeRule.onNodeWithTag("chip_16x").getBoundsInRoot()
        val b1 = composeRule.onNodeWithTag("body_1x").getBoundsInRoot()
        val b16 = composeRule.onNodeWithTag("body_16x").getBoundsInRoot()

        val chipHeightAt1x = (c1.bottom - c1.top).value
        val chipHeightAt16x = (c16.bottom - c16.top).value
        val bodyHeightAt1x = (b1.bottom - b1.top).value
        val bodyHeightAt16x = (b16.bottom - b16.top).value

        assertEquals(chipHeightAt1x, chipHeightAt16x, 1.5f)
        assertTrue("Regular body text should scale under fontScale=1.6f ($bodyHeightAt16x > $bodyHeightAt1x)", bodyHeightAt16x > bodyHeightAt1x + 4f)
    }

    @Test
    fun `item 4, 5, 6, 7 - TMDB Newly Available, Popular Now, Hallmark 53015, TMDB Calendar, Actor Profile cache, and ShowStatusFormatter`() = runBlocking {
        // Item 6: Popular Now labels
        assertEquals("Popular Now", DiscoverCategory.POPULAR.label)
        assertEquals("Popular Now", DiscoverCategory.POPULAR.displayLabel(isShow = true))
        assertEquals("Popular Now", DiscoverCategory.POPULAR.displayLabel(isShow = false))
        assertEquals("Popular Now", DiscoverCategory.POPULAR.displayLabelForMediaType("show"))
        assertEquals("Popular Now", DiscoverCategory.POPULAR.displayLabelForMediaType("movie"))

        // Item 7: ShowStatusFormatter + resolveExpectedReturnDateIso
        val returningTvWithDate = TmdbTvDetailDto(
            id = 500,
            name = "Returning Show",
            status = "Returning Series",
            nextEpisodeToAir = TmdbEpisodeDto(seasonNumber = 3, episodeNumber = 1, airDate = "2027-04-05")
        )
        val returnIso = MetadataRepository.resolveExpectedReturnDateIso(returningTvWithDate, todayIso = "2026-12-21")
        assertEquals("2027-04-05", returnIso)
        assertEquals("Returns Apr 5, 2027", ShowStatusFormatter.resolveReturningStatusLabel("Returning Series", returnIso, "2026-12-21"))
        assertEquals("Returning", ShowStatusFormatter.resolveReturningStatusLabel("Returning Series", "", "2026-12-21"))
        assertNull(ShowStatusFormatter.resolveReturningStatusLabel("Ended", "2027-04-05", "2026-12-21"))
        assertNull(ShowStatusFormatter.resolveReturningStatusLabel("Canceled", "2027-04-05", "2026-12-21"))

        val fakeTmdb = RecordingTmdbService()
        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "valid_test_tmdb_key_123456" },
            omdbApiKeyProvider = { "" }
        )

        // Item 4: Newly Available Movies & Shows query TMDB streaming preset & normalize US providers
        val newMovies = repo.fetchNewlyAvailable(mediaType = "movie", todayIso = "2026-12-21")
        assertTrue(newMovies.isNotEmpty())
        assertEquals("US", fakeTmdb.lastMovieWatchRegion)
        assertEquals("flatrate|free|ads", fakeTmdb.lastMovieMonetization)
        assertEquals("4|5|6", fakeTmdb.lastMovieReleaseType)
        assertTrue(newMovies.first().card.services.contains("Netflix"))

        val newShows = repo.fetchNewlyAvailable(mediaType = "show", todayIso = "2026-12-21")
        assertTrue(newShows.isNotEmpty())
        assertEquals("US", fakeTmdb.lastTvWatchRegion)
        assertEquals("flatrate|free|ads", fakeTmdb.lastTvMonetization)
        assertTrue(newShows.first().card.services.contains("Max"))

        // Item 6: Hallmark backed by TMDB company 53015-hallmark-media
        val hallmarkItems = repo.fetchHallmarkCatalog(mediaType = null)
        assertTrue(hallmarkItems.isNotEmpty())
        assertEquals("53015", fakeTmdb.lastHallmarkTvCompany)
        assertEquals("53015", fakeTmdb.lastHallmarkMovieCompany)

        // Item 6: Actor Profile via /person/{id} with caching & TMDB profile URL
        val p1 = repo.fetchPersonProfile(personId = 4242, personName = "Jane Actor")
        val p2 = repo.fetchPersonProfile(personId = 4242, personName = "Jane Actor")
        assertEquals(1, fakeTmdb.personDetailCalls)
        assertEquals("https://www.themoviedb.org/person/4242", p1.tmdbProfileUrl)
        assertEquals(p1.name, p2.name)
        assertTrue(p1.filmography.isNotEmpty())

        // Item 5: TMDB-backed Calendar week works without Trakt and hydrates US providers
        val calResult = repo.fetchTmdbCalendarWeek(
            weekStartIso = "2026-12-21",
            includeMovies = true,
            trackedShowTmdbIds = setOf(5101)
        )
        assertTrue(calResult.entries.any { it.mediaType == MediaType.SHOW && it.tmdbId == 5101 })
        assertTrue(calResult.entries.any { it.mediaType == MediaType.MOVIE && it.tmdbId == 6101 })
        assertTrue(calResult.serviceInfoByKey["show/5101"]?.usStreamingServices?.contains("Max") == true)
        assertTrue(calResult.serviceInfoByKey["movie/6101"]?.usStreamingServices?.contains("Netflix") == true)
    }

    @Test
    fun `item 5 - EmberCalendarSection renders TMDB calendar without Trakt login and filters by hydrated US service`() {
        val weekMonday = LocalDate.of(2026, 12, 21)
        val calEntries = listOf(
            CalendarEntry(
                id = "tmdb_tv_5101_s2_e1_2026-12-22",
                mediaKey = "show/5101",
                title = "Max Drama",
                mediaType = MediaType.SHOW,
                tmdbId = 5101,
                seasonNumber = 2,
                episodeNumber = 1,
                episodeTitle = "Return Home",
                airDate = "2026-12-22",
                network = "HBO",
                showStatus = "Returning Series"
            ),
            CalendarEntry(
                id = "tmdb_tv_5102_s1_e4_2026-12-23",
                mediaKey = "show/5102",
                title = "Hulu Comedy",
                mediaType = MediaType.SHOW,
                tmdbId = 5102,
                seasonNumber = 1,
                episodeNumber = 4,
                episodeTitle = "Office Chaos",
                airDate = "2026-12-23",
                network = "FX"
            )
        )
        var autoRefreshedWeek: String? = null
        val state = EmberUiState(
            isTraktConnected = false,
            traktCalendar = calEntries,
            calendarWeekStartIso = weekMonday.toString(),
            globalStreamingServices = listOf("Max"),
            serviceEnrichmentByKey = mapOf(
                "show/5101" to CachedCardServiceInfo(originatingService = "HBO", usStreamingServices = listOf("HBO", "Max")),
                "show/5102" to CachedCardServiceInfo(originatingService = "FX", usStreamingServices = listOf("FX", "Hulu"))
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onRefreshTrakt = {},
                    onAutoRefreshCalendar = { autoRefreshedWeek = it },
                    onOpenSettings = {},
                    onOpenCalendarEntry = {},
                    onLongPressCard = {}
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(weekMonday.toString(), autoRefreshedWeek)
        composeRule.onNodeWithTag("calendar_control_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_poster").assertIsDisplayed()
        val calPosterBounds = composeRule.onNodeWithTag("calendar_preview_poster").getBoundsInRoot()
        assertEquals(com.example.ember.ui.CalendarCompactHeroPosterWidth.value, (calPosterBounds.right - calPosterBounds.left).value, 1.5f)
        assertEquals(com.example.ember.ui.CalendarCompactHeroPosterHeight.value, (calPosterBounds.bottom - calPosterBounds.top).value, 1.5f)
        composeRule.onNodeWithTag("calendar_preview_parent_title").assertTextContains("MAX DRAMA")
    }

    private class RecordingTmdbService : StubTmdbV3Service() {
        var lastMovieWatchRegion: String? = null
        var lastMovieMonetization: String? = null
        var lastMovieReleaseType: String? = null
        var lastTvWatchRegion: String? = null
        var lastTvMonetization: String? = null
        var lastHallmarkTvCompany: String? = null
        var lastHallmarkMovieCompany: String? = null
        var personDetailCalls: Int = 0

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(
                id = movieId,
                title = if (movieId == 6101) "Holiday Release" else "Streaming Hit Movie",
                overview = "A fresh streaming movie.",
                releaseDate = "2026-12-22",
                runtime = 115,
                voteAverage = 7.9,
                posterPath = "/m_$movieId.jpg",
                externalIds = TmdbExternalIdsDto(imdbId = "tt1234567"),
                watchProviders = TmdbWatchProvidersWrapperDto(
                    results = mapOf(
                        "US" to TmdbWatchProviderRegionDto(
                            flatrate = listOf(TmdbWatchProviderItemDto(providerId = 8, providerName = "Netflix", displayPriority = 1))
                        )
                    )
                )
            )

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(
                id = tvId,
                name = if (tvId == 5101) "Tracked Calendar Show" else "Streaming Hit Show",
                overview = "A fresh streaming show.",
                firstAirDate = "2025-01-10",
                status = "Returning Series",
                voteAverage = 8.4,
                posterPath = "/tv_$tvId.jpg",
                networks = listOf(TmdbNetworkDto(id = 49, name = "HBO")),
                externalIds = TmdbExternalIdsDto(imdbId = "tt7654321"),
                nextEpisodeToAir = TmdbEpisodeDto(
                    seasonNumber = 2,
                    episodeNumber = 1,
                    name = "Season Premiere",
                    airDate = "2026-12-23",
                    runtime = 54,
                    voteAverage = 8.6
                ),
                seasons = listOf(TmdbSeasonBriefDto(seasonNumber = 2, episodeCount = 8, airDate = "2026-12-23")),
                watchProviders = TmdbWatchProvidersWrapperDto(
                    results = mapOf(
                        "US" to TmdbWatchProviderRegionDto(
                            flatrate = listOf(TmdbWatchProviderItemDto(providerId = 1899, providerName = "Max", displayPriority = 1))
                        )
                    )
                )
            )

        override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto = TmdbSeasonDetailDto()
        override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String): TmdbEpisodeDto = TmdbEpisodeDto()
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
            if (withWatchMonetizationTypes != null) {
                lastMovieWatchRegion = watchRegion
                lastMovieMonetization = withWatchMonetizationTypes
                if (withReleaseType != null) lastMovieReleaseType = withReleaseType
            }
            if (withCompanies == MetadataRepository.HALLMARK_MEDIA_COMPANY_ID) {
                lastHallmarkMovieCompany = withCompanies
            }
            return TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(
                        id = 6101,
                        title = "Holiday Release",
                        releaseDate = primaryReleaseDateGte?.takeIf { it >= "2026-12-21" } ?: "2026-12-18",
                        posterPath = "/m_6101.jpg",
                        voteAverage = 7.9,
                        voteCount = 120
                    )
                )
            )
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
            if (withWatchMonetizationTypes != null) {
                lastTvWatchRegion = watchRegion
                lastTvMonetization = withWatchMonetizationTypes
            }
            if (withCompanies == MetadataRepository.HALLMARK_MEDIA_COMPANY_ID) {
                lastHallmarkTvCompany = withCompanies
            }
            return TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(
                        id = 5101,
                        name = "Tracked Calendar Show",
                        firstAirDate = "2026-12-15",
                        posterPath = "/tv_5101.jpg",
                        voteAverage = 8.4,
                        voteCount = 240
                    )
                )
            )
        }

        override suspend fun getPersonDetails(personId: Int, appendToResponse: String): TmdbPersonDetailDto {
            personDetailCalls++
            return TmdbPersonDetailDto(
                id = personId,
                name = "Jane Actor",
                knownForDepartment = "Acting",
                biography = "Award-winning actor from TMDB.",
                birthday = "1988-05-12",
                profilePath = "/jane.jpg",
                externalIds = TmdbExternalIdsDto(imdbId = "nm1234567"),
                combinedCredits = TmdbPersonCombinedCreditsDto(
                    cast = listOf(
                        TmdbPersonCreditWorkDto(
                            id = 77100,
                            mediaType = "movie",
                            title = "Orbit Horizon",
                            character = "Commander Vega",
                            releaseDate = "2026-07-10",
                            posterPath = "/orbit.jpg",
                            voteAverage = 8.4,
                            popularity = 95.0
                        )
                    )
                )
            )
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
