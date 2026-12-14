package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.FullCatalogPaginationEngine
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberTitleOverlay
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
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
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class FocusIconsAndFullCatalogPolishRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun SemanticsNodeInteraction.assertHeightAtMost(maxHeight: Dp): SemanticsNodeInteraction {
        val bounds = getBoundsInRoot()
        val actualHeight = bounds.bottom - bounds.top
        assertTrue(
            "Expected node height <= $maxHeight, but was $actualHeight",
            actualHeight <= maxHeight
        )
        return this
    }

    @Test
    fun styleKitIconTokens_resolveBundledDrawablesAndRenderCleanly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val expectedTokens = listOf(
            "@trailer",
            "@info",
            "@watchlist",
            "@watchlist_filled",
            "@filter",
            "@sync",
            "@watched",
            "@unwatched",
            "@play",
            "@refresh",
            "@manage_lists"
        )

        expectedTokens.forEach { rawToken ->
            val token = TrakrIconToken.fromToken(rawToken)
            assertNotNull("Missing TrakrIconToken for $rawToken", token)
            val resId = token!!.drawableRes
            assertNotNull("Missing drawableRes for $rawToken", resId)
            assertEquals(
                "Expected drawable resource type for $rawToken",
                "drawable",
                context.resources.getResourceTypeName(resId!!)
            )
        }

        var clicked = false
        composeRule.setContent {
            VSeeTrakrTheme {
                TrakrIconOnlyChip(
                    iconToken = TrakrIconToken.TRAILER,
                    contentDescription = "Play Trailer",
                    onClick = { clicked = true },
                    size = 36.dp,
                    testTag = "test_trailer_icon_chip"
                )
            }
        }

        // Exact 36dp circle without Material 3 48dp phantom touch-target expansion
        composeRule.onNodeWithTag("test_trailer_icon_chip")
            .assertIsDisplayed()
            .assertHeightAtMost(38.dp)
            .performClick()
        assertTrue(clicked)
    }

    @Test
    fun showDetailOverlay_exactFocusBounds_noSeasonBatchTruncation_andEpisodesVisibleWhenAllWatched() {
        val showCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Severance",
            year = 2022,
            genres = listOf("Sci-Fi", "Drama"),
            availableOnVseeBox = true,
            trailerKey = "xEQP4VVuyrY"
        )
        val season1 = EmberSeason(
            number = 1,
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Good News About Hell", airDate = "2022-02-18", heatId = "heat-s1e1"),
                EmberEpisode(episode = 2, title = "Half Loop", airDate = "2022-02-18", heatId = "heat-s1e2")
            )
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "1080p")
            ),
            trailer = "xEQP4VVuyrY"
        )
        // Mark ALL episodes watched to verify episodes & SeasonBatch controls remain fully visible
        val uiState = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = listOf(season1),
            watchedEpisodes = setOf(1 to 1, 1 to 2),
            isDetailLoading = false
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = uiState,
                    onClose = {},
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

        // All episodes remain visible and interactive even when 100% watched
        composeRule.onNodeWithTag("episodes_lazy_list").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_row_1_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ep_heat_vod_1_1").assertIsDisplayed().assertHeightAtMost(42.dp)
        composeRule.onNodeWithTag("ep_vod_ultra_1_1").assertIsDisplayed().assertHeightAtMost(42.dp)
        composeRule.onNodeWithTag("ep_watched_toggle_1_1").assertIsDisplayed().assertHeightAtMost(46.dp)

        // Exact tight heights (no 48dp phantom padding bleed) on Season dropdown, Rating chip, and circular icon chips
        composeRule.onNodeWithTag("season_dropdown_trigger").assertIsDisplayed().assertHeightAtMost(40.dp)
        composeRule.onNodeWithTag("show_detail_personal_rating_chip").assertIsDisplayed().assertHeightAtMost(42.dp)
        composeRule.onNodeWithTag("show_overview_info_button").assertIsDisplayed().assertHeightAtMost(38.dp)
        composeRule.onNodeWithTag("watch_trailer_button").assertIsDisplayed().assertHeightAtMost(38.dp)
        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed().assertHeightAtMost(42.dp)

        // Open SeasonBatchDialog and verify full batch action labels display without truncation
        composeRule.onNodeWithTag("mark_season_batch_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("season_batch_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Mark Season 1 Watched").assertIsDisplayed()
        composeRule.onNodeWithText("Mark Season 1 Unwatched").assertIsDisplayed()
        composeRule.onNodeWithText("Mark All Seasons Watched").assertIsDisplayed()
        composeRule.onNodeWithText("Mark All Seasons Unwatched").assertIsDisplayed()
    }

    @Test
    fun focusBorderOverlay_supportsUniformFocusScaleWithoutError() {
        composeRule.setContent {
            VSeeTrakrTheme {
                Box(
                    modifier = Modifier
                        .size(width = 120.dp, height = 38.dp)
                        .tvFocusBorderOverlay(
                            focused = true,
                            shape = TrakrStyle.PillShape,
                            focusScale = 1.04f
                        )
                        .testTag("scaled_focus_box")
                ) {
                    TrakrStyleIcon(
                        token = TrakrIconToken.INFO,
                        contentDescription = "Info"
                    )
                }
            }
        }
        composeRule.onNodeWithTag("scaled_focus_box").assertIsDisplayed()
    }

    @Test
    fun discoverTopBar_hasCategoryDropdown_omitsManageLists_andSyncsSelection() {
        val sampleItem = CuratedDiscoverItem(
            card = EmberCard(
                key = "movie/693134",
                type = "movie",
                title = "Dune: Part Two",
                year = 2024,
                genres = listOf("Sci-Fi"),
                availableOnVseeBox = true,
                trailerKey = "Way9Dexny3w"
            ),
            youtubeTrailerKey = "Way9Dexny3w"
        )
        var selectedPair: Pair<String, DiscoverCategory>? = null
        val state = EmberUiState(
            discoverMediaType = "all",
            discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
            discoverItems = listOf(sampleItem),
            discoverFilters = EmberFilters(type = null, services = listOf("Netflix"))
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = state,
                    onSelectCategory = { media, cat -> selectedPair = media to cat },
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

        composeRule.onNodeWithTag("discover_top_bar").assertIsDisplayed()
        // Manage Lists must be omitted on Discover to avoid crowding
        assertEquals(0, composeRule.onAllNodesWithTag("home_manage_lists_button").fetchSemanticsNodes().size)
        // Dropdown selector present in Discover top bar
        composeRule.onNodeWithTag("discover_category_dropdown_trigger")
            .assertIsDisplayed()
            .assertHeightAtMost(36.dp)
            .performClick()
        composeRule.onNodeWithTag("discover_category_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_FULL_CATALOG").performClick()

        assertEquals("all" to DiscoverCategory.FULL_CATALOG, selectedPair)
    }

    @Test
    fun fullCatalogPaginationEngine_paginatesBeyondPage3_deduplicates_andRespectsFilters() = runBlocking {
        // 6 pages x 20 items = 120 items total (strictly beyond previous page 3 cap!)
        val pagesRequested = mutableListOf<Int>()
        val cachedCards = listOf(
            // Duplicate of page 1 item 1
            EmberCard(key = "movie/1", type = "movie", title = "Duplicate Movie 1", availableOnVseeBox = true),
            // Unique cached VOD Ultra show
            EmberCard(key = "show/999", type = "show", title = "Cached Ultra Show", availableOnVseeBox = true),
            // CAM release that must be hidden when hideCam = true
            EmberCard(key = "movie/888", type = "movie", title = "Leaked Movie HDCAM", isCam = true, availableOnVseeBox = true)
        )

        val resultAll = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = null,
            hideCam = true,
            cachedCatalogCards = cachedCards,
            maxPages = 25
        ) { page ->
            pagesRequested += page
            if (page > 6) {
                EmberSearchResponse(total = 120, page = page, per = 20, results = emptyList())
            } else {
                val startId = (page - 1) * 20 + 1
                val items = (startId until startId + 20).map { id ->
                    val isShow = id % 2 == 0
                    EmberCard(
                        key = if (isShow) "show/$id" else "movie/$id",
                        type = if (isShow) "show" else "movie",
                        title = "Catalog Title #$id",
                        availableOnVseeBox = true
                    )
                }
                EmberSearchResponse(total = 120, page = page, per = 20, results = items)
            }
        }

        // Fetched all 6 pages (beyond 3!)
        assertEquals(6, resultAll.pagesFetched)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), pagesRequested)
        assertEquals(120, resultAll.fetchedCards.size)
        // 120 fetched + 1 unique cached show = 121 (duplicate movie/1 deduped; CAM movie/888 hidden)
        assertEquals(121, resultAll.mergedCards.size)
        assertTrue(resultAll.mergedCards.any { it.key == "show/999" })
        assertTrue(resultAll.mergedCards.any { it.key == "show/120" })
        assertFalse(resultAll.mergedCards.any { it.key == "movie/888" })

        // Verify mediaType = "show" filters strictly to shows while keeping cached shows
        val showsOnly = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = "show",
            hideCam = true,
            cachedCatalogCards = cachedCards,
            maxPages = 25
        ) { page ->
            if (page > 4) null else EmberSearchResponse(
                total = 80,
                page = page,
                per = 20,
                results = (1..20).map { offset ->
                    val id = (page - 1) * 20 + offset
                    EmberCard(key = "show/$id", type = "show", title = "Show $id", availableOnVseeBox = true)
                }
            )
        }
        assertEquals(4, showsOnly.pagesFetched)
        assertTrue(showsOnly.mergedCards.all { it.isShow })
        assertEquals(81, showsOnly.mergedCards.size) // 80 fetched + cached show/999

        // Verify duplicate-page guard stops immediately if backend repeats page 1
        var dupPageCalls = 0
        val dupResult = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = null,
            hideCam = true,
            cachedCatalogCards = emptyList(),
            maxPages = 25
        ) { page ->
            dupPageCalls++
            EmberSearchResponse(
                total = 500,
                page = page,
                per = 2,
                results = listOf(
                    EmberCard(key = "movie/10", type = "movie", title = "Repeat A"),
                    EmberCard(key = "movie/11", type = "movie", title = "Repeat B")
                )
            )
        }
        assertEquals(2, dupPageCalls)
        assertEquals(2, dupResult.mergedCards.size)
    }

    @Test
    fun focusOutline_guardsZeroTinyAndCollapsingDimensionsWithoutCrashing() {
        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Column {
                    // Zero-size box (width = 0, height = 0) with thick stroke
                    Box(
                        modifier = Modifier
                            .size(0.dp)
                            .tvFocusBorderOverlay(
                                focused = true,
                                shape = TrakrStyle.PillShape,
                                focusedStrokeWidth = 6.dp
                            )
                            .testTag("zero_size_focus_box")
                    )
                    // Sub-stroke tiny box (1dp x 1dp) with 5dp stroke
                    Box(
                        modifier = Modifier
                            .size(1.dp)
                            .tvFocusBorderOverlay(
                                focused = true,
                                shape = androidx.compose.foundation.shape.CircleShape,
                                focusedStrokeWidth = 5.dp
                            )
                            .testTag("tiny_1dp_focus_box")
                    )
                    // Narrow strip (2dp x 40dp) with 4dp stroke
                    Box(
                        modifier = Modifier
                            .size(width = 2.dp, height = 40.dp)
                            .tvFocusBorderOverlay(
                                focused = true,
                                shape = TrakrStyle.CardShape,
                                focusedStrokeWidth = 4.dp
                            )
                            .testTag("narrow_focus_box")
                    )
                    // Normal stadium pill (120dp x 36dp)
                    Box(
                        modifier = Modifier
                            .size(width = 120.dp, height = 36.dp)
                            .tvFocusBorderOverlay(
                                focused = true,
                                shape = TrakrStyle.PillShape,
                                focusedStrokeWidth = 2.5.dp
                            )
                            .testTag("normal_focus_pill")
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("normal_focus_pill").assertIsDisplayed()
    }

    @Test
    fun streamingNowBadges_removedFromPosterCardsAndTheatreHelpersWhilePreservingFlags() {
        // Underlying enum & streamable flags preserved, user-facing badgeLabel omits "Streaming Now"
        assertTrue(com.example.data.repository.TheatreAvailabilityStatus.STREAMING_HD.isStreamable)
        assertTrue(com.example.data.repository.TheatreAvailabilityStatus.STREAMING_CAM.isStreamable)
        assertFalse(
            com.example.data.repository.TheatreAvailabilityStatus.STREAMING_HD.badgeLabel
                .contains("Streaming Now", ignoreCase = true)
        )
        assertFalse(
            com.example.data.repository.TheatreAvailabilityStatus.STREAMING_CAM.badgeLabel
                .contains("Streaming Now", ignoreCase = true)
        )
        assertEquals(
            "In Theaters Only",
            com.example.data.repository.TheatreAvailabilityStatus.IN_THEATERS_ONLY.badgeLabel
        )

        val streamingCard = EmberCard(
            key = "movie/7001",
            type = "movie",
            title = "Available Movie",
            year = 2025,
            availableOnVseeBox = true,
            catalogStatus = "Streaming Now"
        )
        val comingSoonCard = EmberCard(
            key = "movie/7002",
            type = "movie",
            title = "Upcoming Movie",
            year = 2027,
            availableOnVseeBox = false,
            catalogStatus = "Coming Soon"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Row {
                    com.example.ember.ui.EmberPosterCard(
                        card = streamingCard,
                        onClick = {},
                        onFocused = {},
                        modifier = Modifier.size(width = 180.dp, height = 280.dp)
                    )
                    com.example.ember.ui.EmberPosterCard(
                        card = comingSoonCard,
                        onClick = {},
                        onFocused = {},
                        modifier = Modifier.size(width = 180.dp, height = 280.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // "Streaming Now" badge is NEVER displayed
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("status_badge_${streamingCard.key}", useUnmergedTree = true)
                .fetchSemanticsNodes().size
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("status_badge_${streamingCard.key}").fetchSemanticsNodes().size
        )
        composeRule.onNodeWithText("Streaming Now", useUnmergedTree = true).assertDoesNotExist()
        // "Coming Soon" badge still renders cleanly
        composeRule.onNodeWithTag("status_badge_${comingSoonCard.key}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Coming Soon", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun recommendedForYou_expandsPoolTo48AndExcludesWatchedItems() = runBlocking {
        assertTrue(
            "RECOMMENDED_DISCOVER_LIMIT should be in 40..50",
            com.example.data.repository.MetadataRepository.RECOMMENDED_DISCOVER_LIMIT in 40..50
        )

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = com.example.data.local.VSeeTrakrDatabase.getInstance(context)
        val repo = com.example.data.repository.MetadataRepository(
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "" }
        )

        // Build 60 catalog cards (mix of movies & shows) + 1 CAM + 2 watched seeds
        val catalogCards = (1..60).map { i ->
            val isShow = i % 2 == 0
            EmberCard(
                key = if (isShow) "show/${1000 + i}" else "movie/${1000 + i}",
                type = if (isShow) "show" else "movie",
                title = if (i == 5) "Bootleg Movie HDCAM" else "Candidate Title #$i",
                year = 2024,
                imdb = 8.0,
                isCam = (i == 5),
                availableOnVseeBox = true
            )
        }
        val watchedSeeds = listOf(
            com.example.data.repository.WatchHistorySeed(
                tmdbId = 1001,
                isShow = false,
                title = "Candidate Title #1",
                lastWatchedAtMs = 1500L
            ),
            com.example.data.repository.WatchHistorySeed(
                tmdbId = 1002,
                isShow = true,
                title = "Candidate Title #2",
                lastWatchedAtMs = 3000L
            )
        )
        val excludedWatched = setOf("movie/1001", "tv_1002", "movie_1003")

        val results = repo.fetchRecommendedForYou(
            watchHistory = watchedSeeds,
            mediaType = null,
            hideCam = true,
            catalogFallbackCards = catalogCards,
            limit = com.example.data.repository.MetadataRepository.RECOMMENDED_DISCOVER_LIMIT,
            excludedWatchedKeys = excludedWatched
        )

        // Pool expands cleanly past the legacy 20-item cap up to 48
        assertEquals(48, results.size)
        // Watched items (both canonical & alias forms) and CAM item are strictly excluded
        assertFalse(results.any { it.card.key == "movie/1001" })
        assertFalse(results.any { it.card.key == "show/1002" })
        assertFalse(results.any { it.card.key == "movie/1003" })
        assertFalse(results.any { it.card.key == "movie/1005" })
    }
}
