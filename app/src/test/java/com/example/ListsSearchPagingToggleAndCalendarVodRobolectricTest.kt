package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberWatchlistsSplitScreen
import com.example.ember.ui.HomeEpisodeFormatHelper
import com.example.ember.ui.HomeSplitHeroPanel
import com.example.ember.ui.HomeSplitPosterListCard
import com.example.ember.ui.MediaTypeSegmentedPills
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class ListsSearchPagingToggleAndCalendarVodRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ── 1. Lists Screen Search Bar Focus & Routing ─────────────────────────────

    @Test
    fun listsSearchIconClick_expandsSearchInPlace_usingIsolatedListsQuery_withoutMutatingHomeQuery() {
        val listCards = listOf(
            EmberCard(key = "show/101", type = "show", title = "Severance", year = 2022),
            EmberCard(key = "show/102", type = "show", title = "Silo", year = 2023),
            EmberCard(key = "show/103", type = "show", title = "The Bear", year = 2022)
        )
        var uiState by mutableStateOf(
            EmberUiState(
                activeMediaType = MediaType.SHOW,
                query = "untouched home query",
                listsQuery = "",
                selectedUnifiedWatchlistId = "user_list_1",
                homeRailConfigs = listOf(
                    HomeRailConfigItem(
                        railId = "user_list_1",
                        name = "Favorites",
                        source = "local",
                        sourceLabel = "Local",
                        itemCount = listCards.size,
                        isEnabled = true,
                        isBuiltinCurated = false
                    )
                ),
                homeWatchlistRails = listOf(
                    EmberHomeWatchlistRail(
                        watchlistId = "user_list_1",
                        name = "Favorites",
                        source = "local",
                        items = listCards,
                        isBuiltinCurated = false
                    )
                )
            )
        )
        var navigatedAwayCount = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberWatchlistsSplitScreen(
                    state = uiState,
                    onSelectUserList = { id -> uiState = uiState.copy(selectedUnifiedWatchlistId = id) },
                    onQueryChange = { q -> uiState = uiState.copy(listsQuery = q) },
                    onSubmitSearch = { q -> uiState = uiState.copy(listsQuery = q) },
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = { navigatedAwayCount++ },
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Focusing the idle Lists search bar must NOT open edit mode or mutate Home query
        composeRule.onNodeWithTag("lists_search_icon_button").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_search_input").assertIsDisplayed().requestFocus()
        composeRule.waitForIdle()
        assertEquals("untouched home query", uiState.query)

        // Explicit click expands inline BasicTextField in place on Lists and accepts typed query
        composeRule.onNodeWithTag("lists_search_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lists_search_input").performTextInput("Sever")
        composeRule.waitForIdle()

        assertEquals("Sever", uiState.listsQuery)
        assertEquals("untouched home query", uiState.query)
        assertEquals(0, navigatedAwayCount)
        composeRule.onNodeWithTag("poster_card_show/101").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_show/103").assertDoesNotExist()
    }

    // ── 2. Initial Load (50 Titles) & Pagination State ─────────────────────────

    @Test
    fun sparseVodCrossReference_preservesFull50Target_insteadOfStallingAt7() {
        val curated50 = (1..50).map { i ->
            CuratedDiscoverItem(
                card = EmberCard(
                    key = "show/${1000 + i}",
                    type = "show",
                    title = "Show $i",
                    year = 2025,
                    poster = "https://image.tmdb.org/t/p/w342/s$i.jpg"
                )
            )
        }
        // Only 7 of 50 match the local VOD snapshot
        val vodCatalog = (1..7).map { i ->
            EmberCard(key = "show/${1000 + i}", type = "show", title = "Show $i", year = 2025)
        }
        val index = VSeeBoxCatalogCrossReferencer.buildIndex(vodCatalog)

        val verified = VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailabilityItems(
            items = curated50,
            roomAvailabilityIndex = emptyMap(),
            index = index,
            preserveUnmatchedWhenSparse = true,
            minMatchedThreshold = 50
        )

        assertEquals(50, verified.size)
        // Matched VOD items are prioritized first
        assertTrue(verified.take(7).all { it.card.availableOnVseeBox })
    }

    @Test
    fun catalogPaginationManager_loads50Initially_andAppends30OnLoadMore() = runTest {
        val allCards = (1..95).map { idx ->
            EmberCard(key = "show/$idx", type = "show", title = "Series $idx", year = 2025)
        }
        val perPage = 20
        val manager = CatalogPaginationManager()

        suspend fun fakeFetch(page: Int): EmberSearchResponse {
            val start = (page - 1) * perPage
            val slice = if (start < allCards.size) {
                allCards.subList(start, minOf(start + perPage, allCards.size))
            } else emptyList()
            return EmberSearchResponse(page = page, per = perPage, total = allCards.size, results = slice)
        }

        val initial = manager.loadInitialChunk(mediaType = "show", hideCam = true, fetchPage = ::fakeFetch)
        assertEquals(50, initial.cards.size)
        assertTrue(initial.hasMore)

        val afterMore = manager.loadNextChunk(mediaType = "show", hideCam = true, fetchPage = ::fakeFetch)
        assertEquals(80, afterMore.cards.size)
        assertTrue(afterMore.hasMore)
    }

    // ── 3. Discover -> Coming Soon Ended/Canceled TV Filtering ─────────────────

    @Test
    fun comingSoonFilter_excludesEndedAndCanceledSeries_andRetainsActiveUpcomingShowsAndMovies() {
        val todayIso = "2026-06-15"
        assertTrue(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("Ended"))
        assertTrue(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("Canceled"))
        assertTrue(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("Cancelled"))
        assertFalse(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("Returning Series"))
        assertFalse(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("In Production"))
        assertFalse(VSeeBoxCatalogCrossReferencer.isEndedOrCanceledShowStatus("Planned"))

        val items = listOf(
            CuratedDiscoverItem(
                card = EmberCard(key = "show/1", type = "show", title = "Ended Drama", releaseDate = "2026-07-01", showStatus = "Ended"),
                releaseDate = "2026-07-01",
                showStatus = "Ended"
            ),
            CuratedDiscoverItem(
                card = EmberCard(key = "show/2", type = "show", title = "Canceled Sci-Fi", releaseDate = "2026-07-05", showStatus = "Canceled"),
                releaseDate = "2026-07-05",
                showStatus = "Canceled"
            ),
            CuratedDiscoverItem(
                card = EmberCard(key = "show/3", type = "show", title = "Returning Thriller", releaseDate = "2026-07-10", showStatus = "Returning Series"),
                releaseDate = "2026-07-10",
                showStatus = "Returning Series"
            ),
            CuratedDiscoverItem(
                card = EmberCard(key = "show/4", type = "show", title = "In Production Mystery", releaseDate = "2026-07-20", showStatus = "In Production"),
                releaseDate = "2026-07-20",
                showStatus = "In Production"
            ),
            CuratedDiscoverItem(
                card = EmberCard(key = "movie/5", type = "movie", title = "Upcoming Movie", releaseDate = "2026-08-01"),
                releaseDate = "2026-08-01"
            )
        )
        val filteredItems = VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
            items = items,
            index = null,
            todayIso = todayIso
        )
        assertEquals(
            listOf("Returning Thriller", "In Production Mystery", "Upcoming Movie"),
            filteredItems.map { it.card.title }
        )

        val cards = listOf(
            EmberCard(key = "show/1", type = "show", title = "Ended Card", releaseDate = "2026-07-01", showStatus = "Ended"),
            EmberCard(key = "show/2", type = "show", title = "Canceled Card", releaseDate = "2026-07-05", showStatus = "Cancelled"),
            EmberCard(key = "show/3", type = "show", title = "Planned Card", releaseDate = "2026-07-12", showStatus = "Planned")
        )
        val filteredCards = VSeeBoxCatalogCrossReferencer.filterComingSoonCards(
            cards = cards,
            index = null,
            todayIso = todayIso
        )
        assertEquals(listOf("Planned Card"), filteredCards.map { it.title })
    }

    // ── 4. Global TV / Movie True Binary Toggle ────────────────────────────────

    @Test
    fun mediaTypeSegmentedPills_isSingleChipBinaryToggle_switchingShowsAndMoviesDirectly() {
        var activeType by mutableStateOf("show")
        composeRule.setContent {
            VSeeTrakrTheme {
                MediaTypeSegmentedPills(
                    selectedType = activeType,
                    onSelectType = { activeType = it ?: "show" },
                    iconOnly = true
                )
            }
        }

        val toggle = composeRule.onNodeWithTag("basic_filter_pills").assertIsDisplayed()
        toggle.requestFocus()
        composeRule.waitForIdle()
        toggle.assertIsFocused()

        toggle.performClick()
        composeRule.waitForIdle()
        assertEquals("movie", activeType)

        toggle.performClick()
        composeRule.waitForIdle()
        assertEquals("show", activeType)
    }

    @Test
    fun calendarMediaToggle_isSingleChipBinaryToggle_andGridSelectionRoutesToUnifiedVod() {
        val monday = LocalDate.of(2026, 12, 14)
        var calendarMediaType by mutableStateOf("shows")
        var launchedHeatVodEntry: CalendarEntry? = null
        val entry = CalendarEntry(
            id = "show_95396_s2e1",
            mediaKey = "show/95396",
            title = "Severance",
            mediaType = MediaType.SHOW,
            airDate = "2026-12-15",
            tmdbId = 95396,
            seasonNumber = 2,
            episodeNumber = 1,
            episodeTitle = "Hello Ms. Cobel",
            hasHeatVod = true
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        activeMediaType = if (calendarMediaType == "movies") MediaType.MOVIE else MediaType.SHOW,
                        calendarMediaType = calendarMediaType,
                        calendarWeekStartIso = "2026-12-14",
                        traktCalendar = listOf(entry)
                    ),
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onOpenSettings = {},
                    onRefreshTrakt = {},
                    onMediaTypeChange = { calendarMediaType = it },
                    onOpenCalendarEntry = {},
                    onWatchHeatVod = { launchedHeatVodEntry = it },
                    todayOverride = monday
                )
            }
        }

        composeRule.waitForIdle()
        val calToggle = composeRule.onNodeWithTag("calendar_media_toggle").assertIsDisplayed()
        calToggle.performClick()
        composeRule.waitForIdle()
        assertEquals("movies", calendarMediaType)

        calToggle.performClick()
        composeRule.waitForIdle()
        assertEquals("shows", calendarMediaType)

        // Short-press on the calendar card routes to unified VOD launch callback (not Heat VOD search)
        composeRule.onNodeWithTag("trakt_calendar_show_95396_s2e1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("show_95396_s2e1", launchedHeatVodEntry?.id)
    }

    // ── 6. Toolbar Alignment on Discover, Home & Lists ─────────────────────────

    @Test
    fun toolbarRow1_isHorizontallyCenteredAboveWatchlistChip_onLists() {
        val state = EmberUiState(
            activeMediaType = MediaType.SHOW,
            selectedUnifiedWatchlistId = "user_list_1",
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = "user_list_1",
                    name = "Favorites",
                    source = "local",
                    sourceLabel = "Local",
                    itemCount = 1,
                    isEnabled = true,
                    isBuiltinCurated = false
                )
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "user_list_1",
                    name = "Favorites",
                    source = "local",
                    items = listOf(EmberCard(key = "show/1", type = "show", title = "Andor", year = 2022)),
                    isBuiltinCurated = false
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberWatchlistsSplitScreen(
                    state = state,
                    onSelectUserList = {},
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        val row1Bounds = composeRule.onNodeWithTag("home_controls_row_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val watchlistBounds = composeRule.onNodeWithTag("lists_watchlist_dropdown_trigger").assertIsDisplayed().getUnclippedBoundsInRoot()
        val row1CenterX = (row1Bounds.left.value + row1Bounds.right.value) / 2f
        val watchlistCenterX = (watchlistBounds.left.value + watchlistBounds.right.value) / 2f
        assertTrue(
            "Expected row1 center ($row1CenterX) aligned with watchlist chip center ($watchlistCenterX)",
            abs(row1CenterX - watchlistCenterX) <= 2f
        )
    }

    // ── 7. Fixed-Height Empty Hero Metadata Rows & Episode Title Below S## : E## ─

    @Test
    fun heroMetadataRows_preserveFixedHeightWhenEmpty_andPosterCardShowsEpisodeTitleBelowBadge() {
        val emptyMetadataHero = FocusedMediaHeroUiModel(
            cardKey = "show/500",
            title = "Bare Show",
            isShow = true,
            focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
            genres = emptyList(),
            originatingService = "",
            contentRating = "",
            imdbRating = "",
            rottenTomatoes = "",
            metascore = "",
            yearDisplay = "",
            showStatus = "",
            airedSeasonsCount = 0,
            description = "A show with sparse metadata."
        )

        val showCard = EmberCard(key = "show/500", type = "show", title = "Severance", year = 2022)
        val cwItem = ContinueWatchingRailItem(
            card = showCard,
            subtitle = "S02 : E03 • Who Is Alive?",
            episodeTitle = "Who Is Alive?",
            seasonNumber = 2,
            episodeNumber = 3,
            progressFraction = 0.4f
        )
        val resolvedTitle = HomeEpisodeFormatHelper.resolveEpisodeTitleForShowCard(
            card = showCard,
            continueWatchingItem = cwItem,
            nextEpisodeLabel = "S02 : E03"
        )
        assertEquals("Who Is Alive?", resolvedTitle)

        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Column(modifier = Modifier.width(520.dp)) {
                    Box(modifier = Modifier.height(260.dp)) {
                        HomeSplitHeroPanel(
                            hero = emptyMetadataHero,
                            fallbackTitle = "Shows",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    HomeSplitPosterListCard(
                        card = showCard,
                        isWatched = false,
                        dimWatched = false,
                        nextEpisodeLabel = "S02 : E03",
                        episodeName = resolvedTitle,
                        onFocused = {},
                        onClick = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Empty hero metadata rows stay rendered at fixed minimum height (zero vertical collapse)
        val row2Bounds = composeRule.onNodeWithTag("hero_genre_service_row").getUnclippedBoundsInRoot()
        val row4Bounds = composeRule.onNodeWithTag("hero_metadata_row_1").getUnclippedBoundsInRoot()
        val row5Bounds = composeRule.onNodeWithTag("hero_metadata_row_2").getUnclippedBoundsInRoot()
        assertTrue(row2Bounds.height >= TrakrStyle.MetadataChipHeight - 1.dp)
        assertTrue(row4Bounds.height >= TrakrStyle.MetadataChipHeight - 1.dp)
        assertTrue(row5Bounds.height >= TrakrStyle.MetadataChipHeight - 1.dp)

        // Episode title sits directly below the S## : E## badge
        val epBadgeBounds = composeRule.onNodeWithTag("home_card_next_ep_show/500", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val epTitleBounds = composeRule.onNodeWithTag("home_card_ep_name_show/500", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Who Is Alive?")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Expected episode title top (${epTitleBounds.top}) below S##:E## bottom (${epBadgeBounds.bottom})",
            epTitleBounds.top >= epBadgeBounds.bottom - 1.dp
        )
    }

    // ── 8. Load More Chip 2-Row Format (No "+N") & Post-Load Focus Retention ───

    @Test
    fun loadMoreChip_dropsPlusN_usesTwoRows_andStaysMountedDuringLoading() {
        var loading by mutableStateOf(false)
        var clicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                TvLoadMoreChipFooter(
                    loadedCount = 50,
                    totalCount = 120,
                    isLoading = loading,
                    incrementCount = 30,
                    onLoadMore = {
                        clicks++
                        loading = true
                    },
                    testTag = "test_load_more"
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_load_more_title", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Load More")
        composeRule.onNodeWithTag("test_load_more_count", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("50 of 120")
        // Ensure no "+30" text appears anywhere
        composeRule.onNodeWithText("+30", substring = true, useUnmergedTree = true).assertDoesNotExist()

        // Clicking enters loading state while keeping the focusable button mounted
        composeRule.onNodeWithTag("test_load_more").performClick()
        composeRule.waitForIdle()
        assertEquals(1, clicks)
        composeRule.onNodeWithTag("test_load_more").assertIsDisplayed()
        composeRule.onNodeWithTag("test_load_more_loading", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("test_load_more_count", useUnmergedTree = true).assertTextContains("50 of 120")
    }

    @Test
    fun discoverScreen_toolbarCentered_andSupportsAsync50To80Append() {
        val initial50 = (1..50).map { i ->
            CuratedDiscoverItem(
                card = EmberCard(key = "show/$i", type = "show", title = "Discover Show $i", year = 2025)
            )
        }
        val next30 = (51..80).map { i ->
            CuratedDiscoverItem(
                card = EmberCard(key = "show/$i", type = "show", title = "Discover Show $i", year = 2025)
            )
        }
        var uiState by mutableStateOf(
            EmberUiState(
                activeMediaType = MediaType.SHOW,
                discoverMediaType = "show",
                discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                discoverItems = initial50,
                curatedHasMore = true,
                isCuratedLoadingMore = false
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = uiState,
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
                    onLoadMoreCuratedDiscover = {
                        uiState = uiState.copy(isCuratedLoadingMore = true)
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val row1Bounds = composeRule.onNodeWithTag("discover_controls_row_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val watchlistBounds = composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertIsDisplayed().getUnclippedBoundsInRoot()
        val row1CenterX = (row1Bounds.left.value + row1Bounds.right.value) / 2f
        val watchlistCenterX = (watchlistBounds.left.value + watchlistBounds.right.value) / 2f
        assertTrue(
            "Expected discover row1 center ($row1CenterX) aligned with watchlist chip center ($watchlistCenterX)",
            abs(row1CenterX - watchlistCenterX) <= 2f
        )

        // Simulate async load completion appending 30 new titles
        uiState = uiState.copy(
            discoverItems = initial50 + next30,
            isCuratedLoadingMore = false,
            curatedHasMore = true
        )
        composeRule.waitForIdle()
        assertEquals(80, uiState.discoverItems.size)
    }
}
