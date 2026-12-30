package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbNetworkDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TmdbWatchProviderItemDto
import com.example.data.remote.TmdbWatchProviderRegionDto
import com.example.data.remote.TmdbWatchProvidersWrapperDto
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.ember.CachedCardServiceInfo
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.StreamingServiceCatalog
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberWatchlistsScreen
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class StreamingServiceFilterResolutionRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    // ── 1. MetadataRepository Hero, Preview & Header Resolution ─────────────

    @Test
    fun metadataRepository_resolvesTvNetworksAndUsWatchProvidersAcrossAllThreeMethods() = runBlocking {
        val fakeTmdb = FakeProviderTmdbService(
            tvById = mapOf(
                101 to TmdbTvDetailDto(
                    id = 101,
                    name = "Succession Test",
                    overview = "Corporate family drama.",
                    networks = listOf(TmdbNetworkDto(id = 49, name = "HBO")),
                    watchProviders = TmdbWatchProvidersWrapperDto(
                        results = mapOf(
                            "US" to TmdbWatchProviderRegionDto(
                                flatrate = listOf(
                                    TmdbWatchProviderItemDto(1899, "Max", 1),
                                    TmdbWatchProviderItemDto(1825, "Max Amazon Channel", 2)
                                ),
                                ads = listOf(
                                    TmdbWatchProviderItemDto(386, "Peacock Premium", 5)
                                )
                            )
                        )
                    )
                ),
                102 to TmdbTvDetailDto(
                    id = 102,
                    name = "Yellowjackets Test",
                    networks = listOf(TmdbNetworkDto(id = 67, name = "Showtime")),
                    watchProviders = TmdbWatchProvidersWrapperDto(
                        results = mapOf(
                            "US" to TmdbWatchProviderRegionDto(
                                flatrate = listOf(
                                    TmdbWatchProviderItemDto(1770, "Paramount+ with Showtime", 1)
                                )
                            )
                        )
                    )
                )
            ),
            movieById = mapOf(
                201 to TmdbMovieDetailDto(
                    id = 201,
                    title = "Streaming Movie Test",
                    overview = "A movie streaming on US flatrate and free tiers.",
                    watchProviders = TmdbWatchProvidersWrapperDto(
                        results = mapOf(
                            "US" to TmdbWatchProviderRegionDto(
                                flatrate = listOf(
                                    TmdbWatchProviderItemDto(350, "Apple TV+", 1),
                                    TmdbWatchProviderItemDto(9, "Amazon Prime Video with Ads", 2)
                                ),
                                free = listOf(
                                    TmdbWatchProviderItemDto(386, "Peacock", 4)
                                )
                            )
                        )
                    )
                )
            )
        )

        val repo = MetadataRepository(
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbService = fakeTmdb,
            omdbService = DummyOmdbService(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "" }
        )

        // TV Show across fetchHeroMetadataEnrichment, fetchPreviewCastAndSynopsis, fetchImdbHeaderBar
        val tvHero = repo.fetchHeroMetadataEnrichment(tmdbId = 101, isShow = true)
        val tvPreview = repo.fetchPreviewCastAndSynopsis(tmdbId = 101, isShow = true)
        val tvHeader = repo.fetchImdbHeaderBar(tmdbId = 101, isShow = true)

        assertNotNull(tvHero)
        assertNotNull(tvPreview)
        assertEquals("HBO", tvHero!!.originatingService)
        assertEquals("HBO", tvPreview!!.originatingService)
        assertEquals("HBO", tvHeader.originatingService)
        assertTrue(tvHero.usStreamingServices.containsAll(listOf("HBO", "Max", "Peacock")))
        assertTrue(tvPreview.usStreamingServices.containsAll(listOf("HBO", "Max", "Peacock")))
        assertTrue(tvHeader.usStreamingServices.containsAll(listOf("HBO", "Max", "Peacock")))

        // Composite Paramount+ with Showtime preserves BOTH Paramount+ and Showtime
        val compositePreview = repo.fetchPreviewCastAndSynopsis(tmdbId = 102, isShow = true)
        assertNotNull(compositePreview)
        assertTrue(compositePreview!!.usStreamingServices.contains("Showtime"))
        assertTrue(compositePreview.usStreamingServices.contains("Paramount+"))

        // Movie without TV networks resolves US flatrate + free + ads watch providers
        val movieHero = repo.fetchHeroMetadataEnrichment(tmdbId = 201, isShow = false)
        val moviePreview = repo.fetchPreviewCastAndSynopsis(tmdbId = 201, isShow = false)
        val movieHeader = repo.fetchImdbHeaderBar(tmdbId = 201, isShow = false)

        assertNotNull(movieHero)
        assertNotNull(moviePreview)
        assertEquals("Apple", movieHero!!.originatingService)
        assertEquals("Apple", moviePreview!!.originatingService)
        assertEquals("Apple", movieHeader.originatingService)
        assertTrue(movieHero.usStreamingServices.containsAll(listOf("Apple", "Prime", "Peacock")))
        assertTrue(moviePreview.usStreamingServices.containsAll(listOf("Apple", "Prime", "Peacock")))
        assertTrue(movieHeader.usStreamingServices.containsAll(listOf("Apple", "Prime", "Peacock")))
    }

    // ── 2. Alias Normalization, Multi-Select OR & Channel Addon Guard ───────

    @Test
    fun streamingServiceCatalog_normalizesAllAliasesAppliesOrLogicAndPreventsAddonFalsePositives() {
        // Empty selection = "All Services" (matches even cards without metadata)
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = emptyList(),
                itemNetworks = emptyList(),
                selectedServices = emptyList()
            )
        )

        // Brand alias coverage across all 14 primary streaming families
        val aliasPairs = listOf(
            "Netflix" to "Netflix Standard with Ads",
            "Max / HBO" to "HBO",
            "Max / HBO" to "HBO Max",
            "Max / HBO" to "Max",
            "Hulu" to "Hulu",
            "Disney+" to "Disney Plus",
            "Prime Video" to "Amazon Prime Video",
            "Prime Video" to "Prime",
            "Paramount+" to "Paramount Plus",
            "Peacock" to "Peacock Premium",
            "Apple TV+" to "Apple TV Plus",
            "Apple TV+" to "Apple",
            "AMC / AMC+" to "AMC",
            "AMC / AMC+" to "AMC+",
            "FX" to "FXX",
            "Showtime" to "SHO",
            "Starz" to "STARZ",
            "Hallmark" to "Hallmark Channel",
            "Hallmark" to "Hallmark Mystery",
            "Hallmark" to "Hallmark Movies & Mysteries",
            "Hallmark" to "Hallmark Family",
            "Hallmark" to "Hallmark Drama",
            "Hallmark" to "Hallmark+",
            "Broadcast TV" to "ABC",
            "Broadcast TV" to "CBS",
            "Broadcast TV" to "NBC",
            "Broadcast TV" to "FOX"
        )
        aliasPairs.forEach { (filterPill, itemLabel) ->
            assertTrue(
                "Expected filter '$filterPill' to match item '$itemLabel'",
                StreamingServiceCatalog.matchesAny(
                    itemServices = listOf(itemLabel),
                    itemNetworks = emptyList(),
                    selectedServices = listOf(filterPill)
                )
            )
        }

        // Multi-select OR logic
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = listOf("Hulu"),
                itemNetworks = emptyList(),
                selectedServices = listOf("Netflix", "Hulu")
            )
        )
        assertFalse(
            StreamingServiceCatalog.matchesAny(
                itemServices = listOf("Peacock"),
                itemNetworks = emptyList(),
                selectedServices = listOf("Netflix", "Hulu")
            )
        )

        // Channel addon safety: "Max Amazon Channel" matches Max/HBO, NOT Prime Video
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = listOf("Max Amazon Channel"),
                itemNetworks = emptyList(),
                selectedServices = listOf("Max / HBO")
            )
        )
        assertFalse(
            StreamingServiceCatalog.matchesAny(
                itemServices = listOf("Max Amazon Channel"),
                itemNetworks = emptyList(),
                selectedServices = listOf("Prime Video")
            )
        )
    }

    // ── 3. FilterEngine & CalendarWeekEngine Use Cached Service Enrichment ──

    @Test
    fun filterEngineAndCalendarEngine_matchCardsWithEmptyServicesUsingCachedEnrichmentAndClearRestoresAll() {
        val hboShow = EmberCard(key = "show/101", type = "show", title = "HBO Drama")
        val appleMovie = EmberCard(key = "movie/201", type = "movie", title = "Apple Original")
        val netflixMovie = EmberCard(key = "movie/301", type = "movie", title = "Netflix Film")
        val cards = listOf(hboShow, appleMovie, netflixMovie)

        // Before enrichment, cards have empty services/networks -> selecting Max / HBO yields 0
        val maxFilter = EmberFilters(type = null, services = listOf("Max / HBO"))
        assertEquals(0, EmberCardFilterEngine.filterAndSort(cards = cards, filters = maxFilter).size)

        // Populate cached service enrichment keyed by card.key, progress mediaKey, and preview key
        val serviceCache = mapOf(
            "show/101" to CachedCardServiceInfo(originatingService = "HBO", usStreamingServices = listOf("HBO", "Max")),
            "movie/201" to CachedCardServiceInfo(originatingService = "Apple", usStreamingServices = listOf("Apple TV+")),
            "movie_301" to CachedCardServiceInfo(originatingService = "Netflix", usStreamingServices = listOf("Netflix"))
        )

        // Single service match
        val maxResults = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = maxFilter,
            serviceCacheByKey = serviceCache
        )
        assertEquals(listOf("HBO Drama"), maxResults.map { it.title })

        // Multi-select OR match across Apple TV+ and Netflix
        val multiResults = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(type = null, services = listOf("Apple TV+", "Netflix")),
            serviceCacheByKey = serviceCache
        )
        assertEquals(listOf("Apple Original", "Netflix Film"), multiResults.map { it.title })

        // Discover items with empty networks match via serviceCacheByKey
        val discoverItems = cards.map { CuratedDiscoverItem(card = it) }
        val filteredDiscover = EmberCardFilterEngine.filterDiscoverItems(
            items = discoverItems,
            filters = EmberFilters(type = null, services = listOf("Apple TV+")),
            serviceCacheByKey = serviceCache
        )
        assertEquals(listOf("Apple Original"), filteredDiscover.map { it.card.title })

        // Clearing services restores full list
        val cleared = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(type = null, services = emptyList()),
            serviceCacheByKey = serviceCache
        )
        assertEquals(3, cleared.size)

        // CalendarWeekEngine matches both entry.network and cached service info when entry.network is blank
        val monday = LocalDate.of(2026, 12, 14)
        val calEntries = listOf(
            CalendarEntry(
                id = "cal_1",
                mediaKey = "show/101",
                tmdbId = 101,
                title = "HBO Drama",
                mediaType = MediaType.SHOW,
                airDate = "2026-12-15",
                network = "" // blank network — resolved from serviceCacheByKey!
            ),
            CalendarEntry(
                id = "cal_2",
                mediaKey = "movie/201",
                tmdbId = 201,
                title = "Apple Original",
                mediaType = MediaType.MOVIE,
                airDate = "2026-12-16",
                network = "" // blank movie network — resolved from serviceCacheByKey!
            ),
            CalendarEntry(
                id = "cal_3",
                mediaKey = "show/401",
                tmdbId = 401,
                title = "CBS Procedural",
                mediaType = MediaType.SHOW,
                airDate = "2026-12-17",
                network = "CBS" // direct network match for Broadcast TV
            )
        )

        val calMaxOrBroadcast = CalendarWeekEngine.filterForWeek(
            entries = calEntries,
            weekMonday = monday,
            mediaTypeFilter = "all",
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            selectedStreamingServices = listOf("Max / HBO", "Broadcast TV"),
            serviceCacheByKey = mapOf(
                "show/101" to CachedCardServiceInfo(originatingService = "HBO", usStreamingServices = listOf("HBO", "Max")),
                "movie/201" to CachedCardServiceInfo(originatingService = "Apple", usStreamingServices = listOf("Apple TV+"))
            )
        )
        assertEquals(listOf("HBO Drama", "CBS Procedural"), calMaxOrBroadcast.map { it.title })

        val calCleared = CalendarWeekEngine.filterForWeek(
            entries = calEntries,
            weekMonday = monday,
            mediaTypeFilter = "all",
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            selectedStreamingServices = emptyList(),
            serviceCacheByKey = serviceCache
        )
        assertEquals(3, calCleared.size)
    }

    // ── 4. Compose UI End-to-End Across Home, Watchlists & Discover ─────────

    @Test
    fun homeWatchlistsAndDiscover_surfaceMatchingCardsFromServiceCacheAndRestoreAllWhenCleared() {
        val hboCard = EmberCard(key = "show/101", type = "show", title = "White Lotus Test")
        val netflixCard = EmberCard(key = "movie/301", type = "movie", title = "Glass Onion Test")
        val serviceCache = mapOf(
            "show/101" to CachedCardServiceInfo(originatingService = "HBO", usStreamingServices = listOf("HBO", "Max")),
            "movie/301" to CachedCardServiceInfo(originatingService = "Netflix", usStreamingServices = listOf("Netflix"))
        )

        var activeServices by mutableStateOf(listOf("Max / HBO"))
        var screenMode by mutableStateOf("home")

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                val baseState = EmberUiState(
                    filters = EmberFilters(type = null, services = activeServices),
                    discoverFilters = EmberFilters(type = null, services = activeServices),
                    globalStreamingServices = activeServices,
                    serviceEnrichmentByKey = serviceCache,
                    lastViewedHomeRailId = "wl_main",
                    cards = listOf(hboCard, netflixCard),
                    homeWatchlistRails = listOf(
                        EmberHomeWatchlistRail(
                            watchlistId = "wl_main",
                            name = "My Watchlist",
                            source = "local",
                            items = listOf(hboCard, netflixCard)
                        )
                    ),
                    unifiedWatchlists = listOf(
                        UnifiedWatchlistSummary(
                            id = "wl_main",
                            cleanName = "My Watchlist",
                            rawName = "My Watchlist",
                            source = "local",
                            itemCount = 2
                        )
                    ),
                    selectedUnifiedWatchlistId = "wl_main",
                    selectedUnifiedWatchlistCards = listOf(hboCard, netflixCard),
                    discoverCategory = DiscoverCategory.POPULAR,
                    discoverMediaType = "all",
                    discoverItems = listOf(
                        CuratedDiscoverItem(card = hboCard),
                        CuratedDiscoverItem(card = netflixCard)
                    )
                )

                when (screenMode) {
                    "home" -> EmberHomeScreen(
                        state = baseState.copy(currentScreen = EmberScreen.Home),
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                    "watchlists" -> EmberWatchlistsScreen(
                        state = baseState.copy(currentScreen = EmberScreen.Lists),
                        onOpenVseeSignIn = {},
                        onSelectList = {},
                        onCreateList = {},
                        onRefresh = {},
                        onOpenTitle = {},
                        onSelectSyncedList = {},
                        onOpenTraktFilters = {}
                    )
                    else -> EmberDiscoverScreen(
                        state = baseState.copy(currentScreen = EmberScreen.Discover),
                        onSelectCategory = { _, _ -> },
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onOpenTitle = {},
                        onItemFocused = {},
                        onQuickToggleWatchlist = {},
                        onPlayTrailer = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                }
            }
        }

        // Home: Max / HBO shows White Lotus Test (not 0 items) and hides Netflix card
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("White Lotus Test", substring = true).onFirst().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Glass Onion Test", substring = true).fetchSemanticsNodes().size)

        // Watchlists: Max / HBO shows White Lotus Test and hides Netflix card
        composeRule.runOnIdle { screenMode = "watchlists" }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("White Lotus Test", substring = true).onFirst().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Glass Onion Test", substring = true).fetchSemanticsNodes().size)

        // Discover: Max / HBO shows White Lotus Test and hides Netflix card
        composeRule.runOnIdle { screenMode = "discover" }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("White Lotus Test", substring = true).onFirst().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Glass Onion Test", substring = true).fetchSemanticsNodes().size)

        // Clearing service filter restores both titles
        composeRule.runOnIdle { activeServices = emptyList() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("White Lotus Test", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("Glass Onion Test", substring = true).onFirst().assertIsDisplayed()
    }

    // ── Test Doubles ────────────────────────────────────────────────────────

    private class FakeProviderTmdbService(
        private val tvById: Map<Int, TmdbTvDetailDto> = emptyMap(),
        private val movieById: Map<Int, TmdbMovieDetailDto> = emptyMap()
    ) : StubTmdbV3Service() {
        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            movieById[movieId] ?: TmdbMovieDetailDto(id = movieId)

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            tvById[tvId] ?: TmdbTvDetailDto(id = tvId)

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

        override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
            TmdbSearchResponseDto()

        override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
            TmdbSearchResponseDto()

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
        ): TmdbSearchResponseDto = TmdbSearchResponseDto()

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
        ): TmdbSearchResponseDto = TmdbSearchResponseDto()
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
