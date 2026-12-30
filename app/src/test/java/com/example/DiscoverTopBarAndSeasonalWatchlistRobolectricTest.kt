package com.example

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import com.example.data.repository.SeasonalWatchlistMerger
import com.example.data.repository.SeasonalWatchlistSyncRepository
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberWatchlistsScreen
import com.example.ui.theme.TrakrStyle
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class DiscoverTopBarAndSeasonalWatchlistRobolectricTest {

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

    // ── 1. Discover Top Bar Alignment, Media Type Sync & Omission of Manage Lists ──

    @Test
    fun discoverAndHomeTopBars_shareExactHeightAndDiscoverOmitsManageLists() {
        var showDiscover by mutableStateOf(false)
        var selectedMediaType by mutableStateOf("all")

        val sampleCards = listOf(
            EmberCard(key = "movie/1", type = "movie", title = "Winter Classic", year = 2025, genres = listOf("Family")),
            EmberCard(key = "show/2", type = "show", title = "Holiday Series", year = 2024, genres = listOf("Comedy"))
        )
        val discoverItems = sampleCards.map { CuratedDiscoverItem(card = it) }

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                if (!showDiscover) {
                    EmberHomeScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Home,
                            cards = sampleCards,
                            filters = EmberFilters(type = null)
                        ),
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                } else {
                    EmberDiscoverScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Discover,
                            discoverMediaType = selectedMediaType,
                            discoverCategory = DiscoverCategory.POPULAR,
                            discoverItems = discoverItems,
                            discoverFilters = EmberFilters(
                                type = selectedMediaType.takeIf { it != "all" },
                                genres = listOf("Comedy")
                            )
                        ),
                        onSelectCategory = { type, _ -> selectedMediaType = type },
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

        val homeBounds = composeRule.onNodeWithTag("ember_home_top_bar").getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag("home_manage_lists_button").assertIsDisplayed()

        // Switch to Discover
        composeRule.runOnIdle { showDiscover = true }
        composeRule.waitForIdle()

        val discoverBounds = composeRule.onNodeWithTag("discover_top_bar").getUnclippedBoundsInRoot()
        val homeHeight = homeBounds.bottom - homeBounds.top
        val discoverHeight = discoverBounds.bottom - discoverBounds.top
        assertTrue(
            "Home ($homeHeight) and Discover ($discoverHeight) top bar heights should match",
            abs((homeHeight - discoverHeight).value) <= 1.0f
        )
        assertTrue(
            "Top bar height should match TrakrStyle.TopBarHeight (${TrakrStyle.TopBarHeight})",
            abs((discoverHeight - TrakrStyle.TopBarHeight).value) <= 1.0f
        )
        assertTrue(
            "Home top (${homeBounds.top}) and Discover top (${discoverBounds.top}) should align",
            abs((homeBounds.top - discoverBounds.top).value) <= 1.0f
        )

        // Discover omits "Manage Lists" to avoid crowding
        composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()
        // Discover keeps [All | Shows | Movies], @filter(N), Sort, Search, Refresh
        composeRule.onNodeWithTag("filter_pill_all").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_sort_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_refresh_button").assertIsDisplayed()

        // Clicking [Shows] syncs discoverMediaType
        composeRule.onNodeWithTag("filter_pill_shows").performClick()
        composeRule.waitForIdle()
        assertEquals("show", selectedMediaType)
    }

    @Test
    fun discoverScreen_preservesFiltersSelectionAndScrollPositionAcrossTopBarControls() {
        val items = (1..36).map { idx ->
            CuratedDiscoverItem(
                card = EmberCard(
                    key = "movie/$idx",
                    type = "movie",
                    title = "Discover Movie $idx",
                    year = 2025,
                    genres = listOf("Action"),
                    imdb = 7.5
                )
            )
        }
        val hoistedGridState = LazyGridState(firstVisibleItemIndex = 12)
        var state by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                discoverMediaType = "movie",
                discoverCategory = DiscoverCategory.POPULAR,
                discoverFilters = EmberFilters(type = "movie", genres = listOf("Action")),
                discoverItems = items,
                focusedDiscoverItem = items[12],
                showTraktFiltersDrawer = false
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = state,
                    onSelectCategory = { type, cat ->
                        state = state.copy(discoverMediaType = type, discoverCategory = cat)
                    },
                    onQueryChange = { q -> state = state.copy(discoverQuery = q) },
                    onUpdateFilters = { t -> state = state.copy(discoverFilters = t(state.discoverFilters)) },
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = { item -> state = state.copy(focusedDiscoverItem = item) },
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = {},
                    onShowMessage = {},
                    onOpenTraktFilters = { state = state.copy(showTraktFiltersDrawer = true) },
                    gridState = hoistedGridState
                )
            }
        }

        composeRule.waitForIdle()
        // Initial mount must NOT reset hoisted scroll position (row-snapped to >= 10, never 0)
        val preservedIndex = hoistedGridState.firstVisibleItemIndex
        assertTrue("Expected non-zero initial scroll index, got $preservedIndex", preservedIndex >= 10)

        // Open Filters Drawer from top bar and close it without changing filters
        composeRule.onNodeWithTag("open_trakt_filters_button").performClick()
        composeRule.waitForIdle()
        assertTrue(state.showTraktFiltersDrawer)

        composeRule.runOnIdle { state = state.copy(showTraktFiltersDrawer = false) }
        composeRule.waitForIdle()

        // Active filters, focused selection, and scroll position must all be preserved
        assertEquals(listOf("Action"), state.discoverFilters.genres)
        assertEquals("movie/13", state.focusedDiscoverItem?.card?.key)
        assertEquals(preservedIndex, hoistedGridState.firstVisibleItemIndex)

        // Changing a filter DOES reset scroll back to top
        composeRule.runOnIdle {
            state = state.copy(discoverFilters = state.discoverFilters.copy(genres = listOf("Action", "Drama")))
        }
        composeRule.waitForIdle()
        assertEquals(0, hoistedGridState.firstVisibleItemIndex)
    }

    @Test
    fun discoverTopBar_safeFallbackWhenLoadingOrEmptyMaintainsExactHeight() {
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        currentScreen = EmberScreen.Discover,
                        discoverMediaType = "all",
                        discoverCategory = DiscoverCategory.POPULAR,
                        discoverItems = emptyList(),
                        isDiscoverLoading = true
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
                    onShowMessage = {},
                    onOpenTraktFilters = {}
                )
            }
        }

        val bounds = composeRule.onNodeWithTag("discover_top_bar").getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue(abs((height - TrakrStyle.TopBarHeight).value) <= 1.0f)
    }

    // ── 2. Seasonal Keywords, Dual Movie+TV Discovery, Broadening & Cache Fallback ──

    @Test
    fun seasonalKeywordResolution_resolvesDynamicKeywordsByDate() {
        val dec = SeasonalHoliday.resolveKeywordsForIsoDate("2026-12-13")
        assertEquals(SeasonalHoliday.CHRISTMAS, dec.holiday)
        assertEquals("christmas_2026", dec.seasonKey)
        assertTrue(dec.narrowKeywords.contains("207317"))
        assertTrue(dec.narrowKeywords.contains("65"))
        assertTrue(dec.narrowKeywords.contains("189966"))

        val jan = SeasonalHoliday.resolveKeywordsForIsoDate("2027-01-10")
        assertEquals(SeasonalHoliday.CHRISTMAS, jan.holiday)
        assertEquals("christmas_2026", jan.seasonKey) // Same holiday season across Dec->Jan

        val oct = SeasonalHoliday.resolveKeywordsForIsoDate("2026-10-20")
        assertEquals(SeasonalHoliday.HALLOWEEN_HORROR, oct.holiday)
        assertTrue(oct.narrowKeywords.contains("3335"))

        val apr = SeasonalHoliday.resolveKeywordsForIsoDate("2026-04-12")
        assertEquals(SeasonalHoliday.EASTER, apr.holiday)
        assertFalse("Easter keywords must not include Christmas 207317", apr.narrowKeywords.contains("207317"))

        val jul = SeasonalHoliday.resolveKeywordsForIsoDate("2026-07-04")
        assertEquals(SeasonalHoliday.USA_PATRIOTIC, jul.holiday)
    }

    @Test
    fun fetchSeasonalPicks_queriesMoviesAndTvWithUsRegionPopularityDedupsAndBroadensWhenSparse() = runBlocking {
        val fakeTmdb = RecordingSeasonalTmdbService(
            narrowMovieResults = listOf(
                TmdbSearchItemDto(
                    id = 501,
                    title = "Elf",
                    releaseDate = "2003-11-07",
                    posterPath = "/elf.jpg",
                    voteAverage = 7.1,
                    popularity = 95.0,
                    genreIds = listOf(35, 10751)
                ),
                // Duplicate movie ID should be deduplicated cleanly
                TmdbSearchItemDto(
                    id = 501,
                    title = "Elf Duplicate",
                    releaseDate = "2003-11-07",
                    posterPath = "/elf.jpg",
                    voteAverage = 7.1,
                    popularity = 80.0,
                    genreIds = listOf(35)
                )
            ),
            narrowTvResults = listOf(
                // Same numeric ID 501 as movie, different mediaType -> must NOT collide!
                TmdbSearchItemDto(
                    id = 501,
                    name = "Dash & Lily",
                    firstAirDate = "2020-11-10",
                    posterPath = "/dash.jpg",
                    voteAverage = 7.6,
                    popularity = 88.0,
                    genreIds = listOf(35, 18)
                )
            ),
            broadMovieResults = (601..604).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    title = "Broad Holiday Movie $id",
                    releaseDate = "2022-12-01",
                    posterPath = "/m_$id.jpg",
                    voteAverage = 7.0,
                    popularity = 50.0 + id,
                    genreIds = listOf(10751)
                )
            },
            broadTvResults = listOf(
                TmdbSearchItemDto(
                    id = 701,
                    name = "Broad Holiday Show",
                    firstAirDate = "2023-12-05",
                    posterPath = "/tv_701.jpg",
                    voteAverage = 7.4,
                    popularity = 62.0,
                    genreIds = listOf(10751, 35)
                )
            )
        )

        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "valid_test_key" },
            omdbApiKeyProvider = { "" }
        )

        val results = repo.fetchSeasonalPicks(
            todayIso = "2026-12-13",
            limit = 20,
            allowNearestHolidayFallback = true
        )

        // Verify both movie & TV endpoints were called with US watch_region and popularity.desc
        assertTrue(fakeTmdb.movieCalls.isNotEmpty())
        assertTrue(fakeTmdb.tvCalls.isNotEmpty())
        assertTrue(fakeTmdb.movieCalls.all { it.watchRegion == "US" && it.sortBy == "popularity.desc" })
        assertTrue(fakeTmdb.tvCalls.all { it.watchRegion == "US" && it.sortBy == "popularity.desc" })

        // Verify narrow keywords were queried first, then broadened because narrow returned only 2 items (< 6)
        assertTrue(fakeTmdb.movieCalls.any { it.withKeywords == SeasonalHoliday.CHRISTMAS.tmdbKeywords })
        assertTrue(fakeTmdb.movieCalls.any { it.withKeywords == SeasonalHoliday.CHRISTMAS.broadTmdbKeywords })

        // Verify deduplication by (mediaType, id): movie/501 once AND show/501 kept distinct
        val keys = results.map { it.card.key }
        assertEquals(1, keys.count { it == "movie/501" })
        assertEquals(1, keys.count { it == "show/501" })
        assertTrue(results.size >= 6)

        // Verify normalization of genres, release/air dates, posters, and ratings
        val elf = results.first { it.card.key == "movie/501" }
        assertEquals("2003-11-07", elf.card.releaseDate)
        assertTrue(elf.card.genres.contains("Comedy"))
        assertTrue(elf.card.poster?.contains("image.tmdb.org") == true)
        assertEquals(7.1, elf.card.imdb ?: 0.0, 0.01)

        val dash = results.first { it.card.key == "show/501" }
        assertEquals("2020-11-10", dash.card.releaseDate)
        assertTrue(dash.card.isShow)
        assertTrue(dash.card.genres.contains("Drama"))
    }

    @Test
    fun fetchSeasonalPicks_fallsBackToCachedResultsWhenTmdbReturnsEmpty() = runBlocking {
        val emptyTmdb = RecordingSeasonalTmdbService()
        val repo = MetadataRepository(
            tmdbService = emptyTmdb,
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "valid_test_key" },
            omdbApiKeyProvider = { "" }
        )

        val cached = listOf(
            CuratedDiscoverItem(
                card = EmberCard(
                    key = "movie/999",
                    type = "movie",
                    title = "Cached Holiday Favorite",
                    year = 2021,
                    releaseDate = "2021-12-03",
                    genres = listOf("Family", "Comedy"),
                    imdb = 7.8
                ),
                releaseDate = "2021-12-03",
                holidayTag = SeasonalHoliday.CHRISTMAS,
                sourceReason = "Christmas & Holiday (Cached)"
            )
        )

        val results = repo.fetchSeasonalPicks(
            todayIso = "2026-12-13",
            limit = 10,
            cachedFallbackItems = cached
        )

        assertTrue(results.any { it.card.key == "movie/999" })
    }

    // ── 3. Auto-Refreshing Seasonal Picks Watchlist & Manual-Item Preservation ──

    @Test
    fun seasonalWatchlistSync_replacesOnlyAutoGeneratedItemsAndPreservesManualItemsAcrossSeasons() = runBlocking {
        val watchlistId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS
        val dao = db.syncedWatchlistDao()

        // Seed Seasonal Picks with 1 manually added item + 2 auto-generated Halloween items
        dao.upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = watchlistId,
                name = "Seasonal Picks",
                source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                showOnHome = true,
                homeOrder = 1,
                itemCount = 3
            )
        )
        dao.upsertWatchlistItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, "movie_9001"),
                    watchlistId = watchlistId,
                    mediaKey = "movie_9001",
                    mediaType = "movie",
                    title = "User Manual Holiday Pick",
                    year = 1990,
                    tmdbId = 9001,
                    posterUrl = "https://image.tmdb.org/t/p/w342/manual.jpg",
                    rating = 8.4,
                    isAutoGenerated = false,
                    genresCsv = "Family,Comedy",
                    releaseDate = "1990-11-16"
                ),
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, "movie_3001"),
                    watchlistId = watchlistId,
                    mediaKey = "movie_3001",
                    mediaType = "movie",
                    title = "Old Halloween Auto Item",
                    year = 2018,
                    tmdbId = 3001,
                    isAutoGenerated = true,
                    seasonKey = "halloween_horror_2026"
                ),
                SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, "show_3002"),
                    watchlistId = watchlistId,
                    mediaKey = "show_3002",
                    mediaType = "show",
                    title = "Old Spooky Series",
                    year = 2020,
                    tmdbId = 3002,
                    isAutoGenerated = true,
                    seasonKey = "halloween_horror_2026"
                )
            )
        )

        // Now refresh in December (Christmas season) where TMDB returns fresh Christmas items + overlaps manual movie 9001
        val fakeTmdb = RecordingSeasonalTmdbService(
            narrowMovieResults = listOf(
                TmdbSearchItemDto(
                    id = 9001, // overlaps manual item -> must remain manual and not duplicate
                    title = "User Manual Holiday Pick",
                    releaseDate = "1990-11-16",
                    posterPath = "/manual.jpg",
                    voteAverage = 8.4,
                    popularity = 100.0,
                    genreIds = listOf(10751, 35)
                ),
                TmdbSearchItemDto(
                    id = 4001,
                    title = "Fresh Christmas Movie",
                    releaseDate = "2024-12-01",
                    posterPath = "/xmas1.jpg",
                    voteAverage = 7.9,
                    popularity = 95.0,
                    genreIds = listOf(10751, 35)
                )
            ),
            narrowTvResults = listOf(
                TmdbSearchItemDto(
                    id = 4002,
                    name = "Fresh Holiday Special",
                    firstAirDate = "2025-12-02",
                    posterPath = "/xmas_tv.jpg",
                    voteAverage = 8.1,
                    popularity = 90.0,
                    genreIds = listOf(35)
                )
            ),
            broadMovieResults = (4003..4006).map { id ->
                TmdbSearchItemDto(
                    id = id,
                    title = "Winter Pick $id",
                    releaseDate = "2023-12-10",
                    posterPath = "/w_$id.jpg",
                    voteAverage = 7.2,
                    popularity = 60.0,
                    genreIds = listOf(10751)
                )
            }
        )
        val metadataRepo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = DummyOmdbService(),
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "valid_test_key" },
            omdbApiKeyProvider = { "" }
        )
        val syncRepo = SeasonalWatchlistSyncRepository(watchlistDao = dao, metadataRepo = metadataRepo)

        val result = syncRepo.refreshSeasonalWatchlist(todayIso = "2026-12-13")
        val persisted = dao.getWatchlistItems(watchlistId)

        assertEquals(SeasonalHoliday.CHRISTMAS, result.holiday)
        assertEquals(1, result.manualPreservedCount)
        assertTrue(result.autoRefreshedCount >= 5)

        // Manual item MUST be preserved with isAutoGenerated = false and no duplicates
        val manualMatches = persisted.filter { it.mediaKey == "movie_9001" }
        assertEquals(1, manualMatches.size)
        assertFalse(manualMatches.first().isAutoGenerated)
        assertEquals("1990-11-16", manualMatches.first().releaseDate)

        // Stale Halloween auto-generated items MUST be removed
        assertTrue(persisted.none { it.mediaKey == "movie_3001" })
        assertTrue(persisted.none { it.mediaKey == "show_3002" })

        // Fresh Christmas movie & TV show MUST be stored with normalized genres & release dates
        val freshMovie = persisted.first { it.mediaKey == "movie_4001" }
        assertTrue(freshMovie.isAutoGenerated)
        assertEquals("christmas_2026", freshMovie.seasonKey)
        assertEquals("2024-12-01", freshMovie.releaseDate)
        assertTrue(freshMovie.genresCsv.contains("Family"))

        val normalizedCard = SeasonalWatchlistMerger.toNormalizedEmberCard(freshMovie)
        assertEquals("2024-12-01", normalizedCard.releaseDate)
        assertTrue(normalizedCard.genres.contains("Comedy"))
        assertEquals(7.9, normalizedCard.imdb ?: 0.0, 0.01)
    }

    @Test
    fun seasonalPicks_surfacesInBothListsWatchlistsAndHomeRails() {
        val seasonalCards = listOf(
            EmberCard(
                key = "movie/4001",
                type = "movie",
                title = "Holiday Magic",
                year = 2024,
                releaseDate = "2024-12-01",
                genres = listOf("Family", "Comedy"),
                imdb = 7.9
            )
        )
        val sharedState = EmberUiState(
            unifiedWatchlists = listOf(
                UnifiedWatchlistSummary(
                    id = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                    cleanName = "Seasonal Picks",
                    rawName = "Seasonal Picks",
                    itemCount = seasonalCards.size,
                    source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                    isDeletable = false
                )
            ),
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                    name = "Seasonal Picks",
                    source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                    sourceLabel = "CURATED • SEASONAL",
                    itemCount = seasonalCards.size,
                    isEnabled = true,
                    sortOrder = 0,
                    isBuiltinCurated = true
                )
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                    name = "Seasonal Picks",
                    source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                    showOnHome = true,
                    homeOrder = 0,
                    items = seasonalCards,
                    isBuiltinCurated = true
                )
            )
        )

        var showHome by mutableStateOf(true)
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                if (showHome) {
                    EmberHomeScreen(
                        state = sharedState,
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onShowMessage = {}
                    )
                } else {
                    EmberWatchlistsScreen(
                        state = sharedState,
                        onOpenVseeSignIn = {},
                        onSelectList = {},
                        onCreateList = {},
                        onRefresh = {},
                        onOpenTitle = {}
                    )
                }
            }
        }

        // Home Rail dropdown surfaces Seasonal Picks
        composeRule.onNodeWithTag("home_rail_selector_strip").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Seasonal Picks", substring = true).onFirst().assertIsDisplayed()

        // Lists / Watchlists screen also surfaces Seasonal Picks
        composeRule.runOnIdle { showHome = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curated_watchlists_chip_row").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Seasonal Picks", substring = true).onFirst().assertIsDisplayed()
    }

    // ── Test Doubles ────────────────────────────────────────────────────────

    private data class DiscoverCall(
        val withKeywords: String?,
        val withGenres: String?,
        val watchRegion: String?,
        val sortBy: String
    )

    private class RecordingSeasonalTmdbService(
        private val narrowMovieResults: List<TmdbSearchItemDto> = emptyList(),
        private val narrowTvResults: List<TmdbSearchItemDto> = emptyList(),
        private val broadMovieResults: List<TmdbSearchItemDto> = emptyList(),
        private val broadTvResults: List<TmdbSearchItemDto> = emptyList()
    ) : StubTmdbV3Service() {
        val movieCalls = mutableListOf<DiscoverCall>()
        val tvCalls = mutableListOf<DiscoverCall>()

        override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
            TmdbMovieDetailDto(id = movieId)

        override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
            TmdbTvDetailDto(id = tvId)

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
        ): TmdbSearchResponseDto {
            movieCalls += DiscoverCall(withKeywords, withGenres, watchRegion, sortBy)
            val list = when (withKeywords) {
                SeasonalHoliday.CHRISTMAS.tmdbKeywords -> narrowMovieResults
                SeasonalHoliday.CHRISTMAS.broadTmdbKeywords -> broadMovieResults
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
            tvCalls += DiscoverCall(withKeywords, withGenres, watchRegion, sortBy)
            val list = when (withKeywords) {
                SeasonalHoliday.CHRISTMAS.tmdbKeywords -> narrowTvResults
                SeasonalHoliday.CHRISTMAS.broadTmdbKeywords -> broadTvResults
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
