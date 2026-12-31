package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberSortDirection
import com.example.ember.EmberSortOption
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.resolveReturnFocusIndex
import com.example.ember.ui.EmberWatchlistsSplitScreen
import com.example.ember.ui.HomeSplitPosterListCard
import com.example.ui.theme.VSeeTrakrTheme
import com.example.ui.theme.isTheatricalOnlyMovie
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class PosterChipsPagingAndFocusRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tvShowTitleResolution_prefersNameThenTitleThenOriginalNameAndBlocksPlaceholderOverwrite() {
        assertEquals(
            "Severance",
            EmberCard.resolveTvShowTitle(name = "Severance", title = "Alt", originalName = "Orig")
        )
        assertEquals(
            "Fallback Title",
            EmberCard.resolveTvShowTitle(name = "", title = "Fallback Title", originalName = "Orig")
        )
        assertEquals(
            "Shōgun",
            EmberCard.resolveTvShowTitle(name = "TV Show", title = " ", originalName = "Shōgun")
        )
        assertEquals(
            "TV Show",
            EmberCard.resolveTvShowTitle(name = "", title = "Untitled", originalName = "null")
        )

        val tmdbCard = EmberCard(key = "show/999", type = "show", title = "The Bear", year = 2022)
        val staleVodEntry = EmberCard(key = "show/999", type = "show", title = "TV Show", year = 2022, quality = "1080p")
        val index = VSeeBoxCatalogCrossReferencer.buildIndex(listOf(staleVodEntry))
        val merged = VSeeBoxCatalogCrossReferencer.crossReferenceCard(tmdbCard, index)
        assertEquals("The Bear", merged.title)
        assertTrue(merged.availableOnVseeBox)
    }

    @Test
    fun theatricalBadge_onlyAppliesToNonVodTheatricalMoviesNeverVodOrShows() {
        assertTrue(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = false,
                catalogStatus = "In Theatres Now"
            )
        )
        assertTrue(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = false,
                catalogStatus = null,
                isTheatreCategory = true
            )
        )
        // VOD / Streaming Now items must NEVER get the theatrical mask badge
        assertFalse(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = true,
                catalogStatus = "In Theatres Now",
                isTheatreCategory = true
            )
        )
        assertFalse(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = false,
                catalogStatus = "Streaming Now",
                isTheatreCategory = true
            )
        )
        // TV shows must NEVER get the theatrical mask badge
        assertFalse(
            isTheatricalOnlyMovie(
                isShow = true,
                availableOnVseeBox = false,
                catalogStatus = "In Theatres Now",
                isTheatreCategory = true
            )
        )
    }

    @Test
    fun posterReleaseDateFormatting_andUnreleasedGuard_matchExactRules() {
        val today = LocalDate.of(2026, 6, 15)

        // Upcoming / Coming Soon -> MMM dd, yyyy
        assertEquals(
            "May 05, 2027",
            WatchProgressRepository.formatPosterReleaseDate(
                isShow = false,
                releaseDate = "2027-05-05",
                year = 2027,
                isUpcomingOrComingSoon = true,
                today = today
            )
        )
        // >1 year old -> YYYY only
        assertEquals(
            "2019",
            WatchProgressRepository.formatPosterReleaseDate(
                isShow = true,
                releaseDate = "2019-11-12",
                year = 2019,
                isUpcomingOrComingSoon = false,
                today = today
            )
        )
        // TV show with null/TBA date -> omitted completely (null)
        assertNull(
            WatchProgressRepository.formatPosterReleaseDate(
                isShow = true,
                releaseDate = null,
                year = null,
                isUpcomingOrComingSoon = false,
                today = today
            )
        )
        assertNull(
            WatchProgressRepository.formatPosterReleaseDate(
                isShow = true,
                releaseDate = "TBA",
                year = null,
                isUpcomingOrComingSoon = true,
                today = today
            )
        )
        // Movie with unknown release date -> TBA
        assertEquals(
            "TBA",
            WatchProgressRepository.formatPosterReleaseDate(
                isShow = false,
                releaseDate = null,
                year = null,
                isUpcomingOrComingSoon = false,
                today = today
            )
        )

        // Unreleased guard: blocks explicitly future date, NEVER locks TV show with null date
        assertTrue(WatchProgressRepository.isFutureReleaseDate("2027-05-05", today = today))
        assertFalse(WatchProgressRepository.isFutureReleaseDate(null, today = today, fallbackYear = null))
        assertFalse(WatchProgressRepository.isFutureReleaseDate("", today = today, fallbackYear = null))
    }

    @Test
    fun posterUrlNormalization_handlesComingSoonRelativeAndFallbackPathsSafely() {
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("/abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("image.tmdb.org/t/p/w500/abc123.jpg", 342)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            EmberCard.resolvePosterUrl("https://www.themoviedb.org/t/p/original/abc123.jpg", 342)
        )
        assertNull(EmberCard.resolvePosterUrl(null))
        assertNull(EmberCard.resolvePosterUrl("null"))
        assertNull(EmberCard.resolvePosterUrl("/"))
        assertNull(EmberCard.resolvePosterUrl("https://example.com/non-tmdb.jpg"))
    }

    @Test
    fun posterCard_rendersDimmedContentWithFullContrastOuterFocus_andWrappedEpisodeName_andOmitsNullTvDate() {
        val showCard = EmberCard(
            key = "show/777",
            type = "show",
            title = "Andor",
            year = null,
            releaseDate = null,
            catalogStatus = "Streaming Now",
            availableOnVseeBox = true
        )
        val nullDateShowCard = EmberCard(
            key = "show/778",
            type = "show",
            title = "Mystery Series",
            year = null,
            releaseDate = null
        )
        val theatricalMovie = EmberCard(
            key = "movie/888",
            type = "movie",
            title = "Dune: Messiah",
            year = 2027,
            releaseDate = "2027-05-05",
            catalogStatus = "In Theatres Now",
            availableOnVseeBox = false
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Column(modifier = Modifier.width(340.dp)) {
                    HomeSplitPosterListCard(
                        card = showCard,
                        isWatched = true,
                        isInWatchlist = true,
                        dimWatched = true,
                        nextEpisodeLabel = "S02 : E04",
                        episodeName = "Ever Been to Ghorman? A Very Long Episode Title That Wraps",
                        onClick = {}
                    )
                    HomeSplitPosterListCard(
                        card = nullDateShowCard,
                        onClick = {}
                    )
                    HomeSplitPosterListCard(
                        card = theatricalMovie,
                        isUpcomingContext = true,
                        isTheatreCategory = true,
                        onClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Outer focus node and inner dimmed content node both exist cleanly
        composeRule.onNodeWithTag("poster_card_show/777").assertIsDisplayed().requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/777").assertIsFocused()
        composeRule.onNodeWithTag("poster_card_content_show/777", useUnmergedTree = true).assertIsDisplayed()
        // Wrapped episode name renders under S:E
        composeRule.onNodeWithTag("home_card_ep_name_show/777", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Ever Been to Ghorman?", substring = true)
        // Null TV date is completely omitted (no "TBA" or fallback date label rendered)
        assertTrue(composeRule.onAllNodesWithTag("home_card_year_show/778", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // Verify theatrical movie renders both date ("May 05, 2027") and theatrical mask badge (never on TV shows)
        assertTrue(composeRule.onAllNodesWithTag("home_card_theatrical_badge_show/777", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("home_card_theatrical_badge_show/778", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("home_card_year_movie/888", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("May 05, 2027")
        composeRule.onNodeWithTag("home_card_theatrical_badge_movie/888", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun catalogPaginationManager_uses50InitialAnd30LoadMoreForMoviesWithNoFirmCapAndStopsWhenExhausted() = runTest {
        val manager = CatalogPaginationManager()
        val totalRemote = 110
        val perPage = 20

        suspend fun fakeFetch(page: Int): EmberSearchResponse {
            val start = (page - 1) * perPage
            if (start >= totalRemote) {
                return EmberSearchResponse(page = page, per = perPage, total = totalRemote, results = emptyList())
            }
            val end = (start + perPage).coerceAtMost(totalRemote)
            val items = (start until end).map { idx ->
                EmberCard(key = "movie/${idx + 1}", type = "movie", title = "Movie ${idx + 1}", year = 2024)
            }
            return EmberSearchResponse(page = page, per = perPage, total = totalRemote, results = items)
        }

        val initial = manager.loadInitialChunk(mediaType = "movie", hideCam = true, fetchPage = ::fakeFetch)
        assertEquals(50, initial.cards.size)
        assertTrue(initial.hasMore)

        val second = manager.loadNextChunk(mediaType = "movie", hideCam = true, fetchPage = ::fakeFetch)
        assertEquals(80, second.cards.size)
        assertTrue(second.hasMore)

        val third = manager.loadNextChunk(mediaType = "movie", hideCam = true, fetchPage = ::fakeFetch)
        assertEquals(110, third.cards.size)
        assertFalse("LOAD MORE must hide once TMDB pages are exhausted", third.hasMore)

        // Confirm no firm 1200-card or 50-page cap exists
        assertEquals(Int.MAX_VALUE, CatalogPaginationManager.DEFAULT_MAX_PAGES)
        assertEquals(Int.MAX_VALUE, CatalogPaginationManager.DEFAULT_MAX_CARDS_PER_FEED)
    }

    @Test
    fun mergeAppendedOrder_keepsPinnedItemsAndAppendsNewItemsAtBottomIgnoringSort() {
        val initialSorted = listOf("movie/1", "movie/2", "movie/3")
        val allUnsorted = listOf(
            EmberCard(key = "movie/4", type = "movie", title = "Aardvark"),
            EmberCard(key = "movie/1", type = "movie", title = "Bravo"),
            EmberCard(key = "movie/2", type = "movie", title = "Charlie"),
            EmberCard(key = "movie/3", type = "movie", title = "Delta"),
            EmberCard(key = "movie/5", type = "movie", title = "Alpha")
        )
        val merged = EmberCardFilterEngine.mergeAppendedOrder(
            pinnedKeys = initialSorted,
            filteredUnsorted = allUnsorted,
            keySelector = { it.key }
        )
        assertEquals(
            listOf("movie/1", "movie/2", "movie/3", "movie/4", "movie/5"),
            merged.map { it.key }
        )
    }

    @Test
    fun listsScreen_50Initial30LoadMore_appendsAtBottom_movesFocusToFirstNewItem_andResortsOnlyOnRefresh() {
        // Build 70 movies where items 51..70 have titles starting with "AA_" so alphabetical sort
        // would jump them to the top if re-sorted prematurely on LOAD MORE.
        val cards = (1..50).map { i ->
            EmberCard(
                key = "movie/$i",
                type = "movie",
                title = "MM_%03d".format(i),
                year = 2024
            )
        } + (51..70).map { i ->
            EmberCard(
                key = "movie/$i",
                type = "movie",
                title = "AA_%03d".format(i),
                year = 2024
            )
        }

        val userListId = "user_watchlist_1"
        val uiState = EmberUiState(
            filters = EmberFilters(
                type = "movie",
                sort = EmberSortOption.ALPHABETICAL.key,
                sortDirection = EmberSortDirection.ASC
            ),
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = userListId,
                    name = "My Movies",
                    source = "vsee_list",
                    sourceLabel = "vSeeBox List",
                    itemCount = cards.size,
                    isEnabled = true,
                    sortOrder = 0
                )
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = userListId,
                    name = "My Movies",
                    source = "vsee_list",
                    items = cards
                )
            ),
            selectedUnifiedWatchlistId = userListId
        )

        var lastFocusedKey by mutableStateOf("")
        var remoteRefreshCalls = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    EmberWatchlistsSplitScreen(
                        state = uiState,
                        onSelectUserList = {},
                        onOpenTitle = {},
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = { remoteRefreshCalls += 1 },
                        onShowMessage = {},
                        onCardFocused = { lastFocusedKey = it.key }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Initially 50 movies are loaded (AA_051..AA_070 sorted first -> 20 items, plus MM_001..MM_030 -> 50 items)
        // Scroll to LOAD MORE footer and click it
        composeRule.onNodeWithTag("lists_poster_grid")
            .performScrollToNode(hasTestTag("lists_load_more"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lists_load_more").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Unsorted refresh indicator MUST appear after LOAD MORE
        composeRule.onNodeWithTag("unsorted_refresh_indicator", useUnmergedTree = true).assertIsDisplayed()
        // Focus must move to the 51st item (first newly loaded poster chip), NEVER [Shows | Movies]
        assertTrue(
            "Focus should move to first newly loaded poster chip (movie/31), was '$lastFocusedKey'",
            lastFocusedKey == "movie/31"
        )
        composeRule.onNodeWithTag("poster_card_movie/31").assertIsFocused()
        // LOAD MORE must now be hidden since all 70 items are shown
        assertTrue(composeRule.onAllNodesWithTag("lists_load_more").fetchSemanticsNodes().isEmpty())

        // Clicking Refresh clears unsorted indicator and re-applies sort in place (without remote call)
        composeRule.onNodeWithTag("ember_refresh_button").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("unsorted_refresh_indicator", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertEquals(0, remoteRefreshCalls)
    }

    @Test
    fun markAsWatchedFocusRetention_keepsFocusWhenVisibleAdvancesWhenHiddenAndClampsAtEnd() {
        val keys = listOf("movie/1", "movie/2", "movie/3")
        // Still visible -> retain focus on same title
        assertEquals(
            1,
            resolveReturnFocusIndex(keys, targetCardKey = "movie/2", previousIndex = 1, preferNextOnRemoval = true)
        )
        // Removed/hidden at index 1 -> advance to next visible title (now occupying index 1)
        val afterMidRemoved = listOf("movie/1", "movie/3")
        assertEquals(
            1,
            resolveReturnFocusIndex(afterMidRemoved, targetCardKey = "movie/2", previousIndex = 1, preferNextOnRemoval = true)
        )
        // Removed/hidden at end (index 2) -> clamp safely to nearest preceding visible item (index 1)
        val afterEndRemoved = listOf("movie/1", "movie/2")
        assertEquals(
            1,
            resolveReturnFocusIndex(afterEndRemoved, targetCardKey = "movie/3", previousIndex = 2, preferNextOnRemoval = true)
        )
        // Empty list -> -1 (triggers non-trapped toolbar fallback)
        assertEquals(
            -1,
            resolveReturnFocusIndex(emptyList(), targetCardKey = "movie/1", previousIndex = 0, preferNextOnRemoval = true)
        )
    }
}
