package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.example.data.local.UserProfileEntity
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ember.ui.DISCOVER_CUSTOM_WATCHLIST_PREFIX
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.NaboClockDateOverlay
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.theme.VSeeTrakrTheme
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class DiscoverAndCalendarAlignmentRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleShowItem(
        id: Int,
        title: String,
        year: Int = 2022,
        seasons: Int = 3,
        catalogStatus: String = "Returning Series",
        lastAirDate: String? = null,
        hasHeatVod: Boolean = true,
        hasVodUltra: Boolean = false
    ): CuratedDiscoverItem = CuratedDiscoverItem(
        card = EmberCard(
            key = "show/$id",
            type = "show",
            title = title,
            year = year,
            runtime = 50,
            imdb = 8.7,
            rt = 94.0,
            mc = 81.0,
            genres = listOf("Sci-Fi", "Drama"),
            services = listOf("Apple TV+"),
            seasons = seasons,
            catalogStatus = catalogStatus,
            lastAirDate = lastAirDate,
            availableOnVseeBox = hasHeatVod
        ),
        overview = "$title overview synopsis for Discover 50/50 split parity testing.",
        mpaaRating = "TV-MA",
        rottenTomatoes = "94%",
        metascore = "81",
        runtimeMinutes = 50,
        hasHeatVod = hasHeatVod,
        hasVodUltra = hasVodUltra
    )

    @Test
    fun `Discover 50-50 split mirrors Home alignment, Search-to-Settings bottom alignment, 2-row controls, and Discover Feed dropdown`() {
        val curatedShow = sampleShowItem(
            id = 95396,
            title = "Severance",
            year = 2022,
            seasons = 2,
            catalogStatus = "Returning Series"
        )
        val endedShow = sampleShowItem(
            id = 66732,
            title = "Dark",
            year = 2017,
            seasons = 3,
            catalogStatus = "Ended",
            lastAirDate = "2020-06-27"
        )
        val customWatchlistShow = EmberCard(
            key = "show/100088",
            type = "show",
            title = "The Last of Us",
            year = 2023,
            runtime = 55,
            imdb = 8.8,
            seasons = 2,
            catalogStatus = "Returning Series",
            availableOnVseeBox = true
        )
        val customWatchlistMovie = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024,
            releaseDate = "2024-03-01",
            runtime = 166,
            imdb = 8.6,
            availableOnVseeBox = true
        )

        var selectedCategoryPair: Pair<String, DiscoverCategory>? = null
        var uiState by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                activeMediaType = MediaType.SHOW,
                discoverMediaType = "show",
                discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                discoverItems = listOf(curatedShow, endedShow),
                unwatchedEpisodeCounts = mapOf("tv_95396" to 6),
                homeWatchlistRails = listOf(
                    EmberHomeWatchlistRail(
                        watchlistId = "wl_scifi_faves",
                        name = "[Trakt] Sci-Fi Favorites",
                        source = "local",
                        items = listOf(customWatchlistShow, customWatchlistMovie),
                        isBuiltinCurated = false
                    ),
                    EmberHomeWatchlistRail(
                        watchlistId = "builtin_seasonal_picks",
                        name = "Seasonal Picks",
                        source = "builtin",
                        items = emptyList(),
                        isBuiltinCurated = true
                    )
                ),
                previewCastCache = mapOf(
                    "show/66732" to PreviewMetadataSnapshot(
                        showStatus = "Ended",
                        firstAirYear = 2017,
                        lastAirYear = 2020,
                        airedSeasonsCount = 3
                    )
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                val mainPaneEntry = rememberAttachedFocusRequester()
                CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntry) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            EmberSidebar(
                                screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Calendar, EmberScreen.Discover),
                                current = EmberScreen.Discover,
                                isExpanded = false,
                                onToggleExpanded = {},
                                googleUser = null,
                                traktUsername = null,
                                vseeEmail = null,
                                onSelect = {},
                                onOpenSettings = {},
                                activeProfile = UserProfileEntity.defaultPrimaryProfile().copy(avatarInitials = "P"),
                                mainPaneEntryRequester = mainPaneEntry
                            )
                            EmberDiscoverScreen(
                                state = uiState,
                                onSelectCategory = { media, cat ->
                                    selectedCategoryPair = media to cat
                                    uiState = uiState.copy(
                                        activeMediaType = if (media == "movie") MediaType.MOVIE else MediaType.SHOW,
                                        discoverMediaType = media,
                                        discoverCategory = cat,
                                        discoverFilters = uiState.discoverFilters.copy(type = media)
                                    )
                                },
                                onQueryChange = { q -> uiState = uiState.copy(discoverQuery = q) },
                                onUpdateFilters = { upd -> uiState = uiState.copy(discoverFilters = upd(uiState.discoverFilters)) },
                                onResetFilters = { uiState = uiState.copy(discoverFilters = EmberFilters()) },
                                onRefresh = {},
                                onOpenTitle = {},
                                onItemFocused = { item -> uiState = uiState.copy(focusedDiscoverItem = item) },
                                onQuickToggleWatchlist = {},
                                onPlayTrailer = {},
                                onShowMessage = {},
                                onOpenTraktFilters = {},
                                modifier = Modifier.weight(1f)
                            )
                        }
                        NaboClockDateOverlay(modifier = Modifier)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Equal 50/50 split columns & generous gap below top focused title bar
        val leftBounds = composeRule.onNodeWithTag("discover_left_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("discover_right_column").assertIsDisplayed().getUnclippedBoundsInRoot()
        val leftWidth = leftBounds.right.value - leftBounds.left.value
        val rightWidth = rightBounds.right.value - rightBounds.left.value
        val leftRatio = leftWidth / (leftWidth + rightWidth)
        assertTrue("Discover left column ratio should be equal 50/50 (~0.50), got $leftRatio", leftRatio in 0.48f..0.52f)

        val topHeaderBounds = composeRule.onNodeWithTag("unified_top_header_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        val splitBodyBounds = composeRule.onNodeWithTag("discover_split_body_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Expected >= 14dp gap between Discover title bar and split body",
            (splitBodyBounds.top.value - topHeaderBounds.bottom.value) >= 14f
        )

        // Exact horizontal top-baseline alignment between Left Metadata Row 1 and Right 2-column poster list
        val metaRow1Bounds = composeRule.onNodeWithTag("hero_metadata_row_1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val metaRow2Bounds = composeRule.onNodeWithTag("hero_metadata_row_2").assertIsDisplayed().getUnclippedBoundsInRoot()
        val card0Bounds = composeRule.onNodeWithTag("poster_card_show/95396").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Discover Metadata Row 1 top (${metaRow1Bounds.top.value}) should align with poster list top (${card0Bounds.top.value})",
            abs(metaRow1Bounds.top.value - card0Bounds.top.value) <= 2.5f
        )

        // Progress bar sits strictly between Metadata Row 2 and Synopsis
        val progressBounds = composeRule.onNodeWithTag("hero_progress_card").assertIsDisplayed().getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithTag("hero_description").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(progressBounds.top.value >= metaRow2Bounds.bottom.value)
        assertTrue(descBounds.top.value >= progressBounds.bottom.value)

        // Search bar bottom aligned with sidebar Profile/Settings button top
        val searchBounds = composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed().getUnclippedBoundsInRoot()
        val sidebarSettingsBounds = composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Discover Search bar bottom (${searchBounds.bottom.value}) should align with sidebar Settings/Profile top (${sidebarSettingsBounds.top.value})",
            abs(searchBounds.bottom.value - sidebarSettingsBounds.top.value) <= 2.5f
        )

        // 2-row controls parity: strictly [Shows | Movies] (no All), no Manage Lists, Sort, Filter, Refresh, Search + Mic
        composeRule.onNodeWithTag("discover_controls_row_1").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_controls_row_2").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_all").assertDoesNotExist()
        composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()
        composeRule.onNodeWithTag("discover_sort_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nabo_clock_date_overlay").assertIsDisplayed()

        // No top-left count badges on Discover 2-column poster cards
        composeRule.onAllNodesWithTag("unwatched_badge_show/95396", useUnmergedTree = true).assertCountEquals(0)

        // Hero defaults to first title (no Breaking Bad fallback) with TV year span (2022 - ?) and seasons pill
        composeRule.onNodeWithTag("hero_title").assertTextContains("Severance")
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertTextContains("2 SEASONS")
        assertEquals(0, composeRule.onAllNodesWithText("Breaking Bad", substring = true).fetchSemanticsNodes().size)

        // Discover Feed dropdown lists all 7 curated feeds + custom watchlist
        composeRule.onNodeWithTag("discover_category_dropdown_trigger")
            .assertIsDisplayed()
            .assertTextContains("Recommended")
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_category_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_FULL_CATALOG").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_RECOMMENDED_FOR_YOU").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_NEWLY_AVAILABLE").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_POPULAR").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_COMING_SOON").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_SEASONAL_PICKS").assertExists()
        composeRule.onNodeWithTag("discover_category_dropdown_option_HALLMARK").assertExists()

        // Select custom watchlist inside Discover Feed dropdown
        composeRule.onNodeWithTag("discover_category_dropdown_option_${DISCOVER_CUSTOM_WATCHLIST_PREFIX}wl_scifi_faves")
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertTextContains("Sci-Fi Favorites")
        composeRule.onNodeWithTag("hero_title").assertTextContains("The Last of Us")
        composeRule.onNodeWithTag("poster_card_show/100088").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/693134").assertDoesNotExist()

        // Toggle to Movies: custom watchlist re-scopes strictly to Movies (only Dune: Part Two, zero seasons/episode artifacts)
        composeRule.onNodeWithTag("filter_pill_movies").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("poster_card_movie/693134").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_show/100088").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_title").assertTextContains("Dune: Part Two")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("watch_progress_next_ep").assertDoesNotExist()
        composeRule.onNodeWithTag("home_card_year_movie/693134", useUnmergedTree = true).assertTextContains("Mar 1, 2024")

        // Switch back from custom watchlist to Full Catalog via Discover Feed dropdown
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_category_dropdown_option_FULL_CATALOG").performClick()
        composeRule.waitForIdle()
        assertEquals("movie" to DiscoverCategory.FULL_CATALOG, selectedCategoryPair)
    }

    @Test
    fun `Discover TV ended show formats startYear-endYear and Play actions route through single VodPlayActionButton`() {
        val endedShow = sampleShowItem(
            id = 66732,
            title = "Dark",
            year = 2017,
            seasons = 3,
            catalogStatus = "Ended",
            lastAirDate = "2020-06-27",
            hasHeatVod = false,
            hasVodUltra = true
        )
        var heatClicks = 0
        var ultraClicks = 0
        var playDialogMode by mutableStateOf(0)

        composeRule.setContent {
            VSeeTrakrTheme {
                if (playDialogMode == -1) {
                    EmberDiscoverScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Discover,
                            activeMediaType = MediaType.SHOW,
                            discoverMediaType = "show",
                            discoverCategory = DiscoverCategory.POPULAR,
                            discoverItems = listOf(endedShow)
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
                } else {
                    GlobalWatchlistQuickActionDialog(
                        card = endedShow.card,
                        isWatched = false,
                        isInWatchlist = false,
                        showPlayAction = true,
                        hasHeatVod = playDialogMode == 0,
                        hasVodUltra = playDialogMode == 1,
                        onToggleDefaultWatchlist = {},
                        onMarkWatched = {},
                        onWatchHeatVod = { heatClicks++ },
                        onWatchVodUltra = { ultraClicks++ },
                        onOpenDetails = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_watch_heat").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_watch_ultra").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, heatClicks)
        assertEquals(0, ultraClicks)

        playDialogMode = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().performClick()
        assertEquals(1, heatClicks)
        assertEquals(1, ultraClicks)

        playDialogMode = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_play").assertIsDisplayed().assertTextContains("UNAVAILABLE")

        playDialogMode = -1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_meta_year").assertTextContains("2017 - 2020")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertTextContains("3 SEASONS")
        assertEquals(PlayTarget.VOD_ULTRA, VodAvailability.resolvePlayTarget(hasHeatVod = false, hasVodUltra = true))
    }

    @Test
    fun `Discover 2D D-pad traversal moves cleanly across sidebar, 2-row controls, search, 2-column grid, and Back focus return`() {
        val items = (1..12).map { idx ->
            sampleShowItem(id = 2000 + idx, title = "Show $idx", year = 2020 + (idx % 4), seasons = 1)
        }
        var activeScreen by mutableStateOf(EmberScreen.Discover)
        var pendingReturn by mutableStateOf<DrillDownReturnTarget?>(null)
        var consumedReturn = false

        composeRule.setContent {
            VSeeTrakrTheme {
                val inputModeManager = LocalInputModeManager.current
                LaunchedEffect(Unit) {
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                }
                val gridState = rememberLazyGridState()
                val mainPaneEntry = rememberAttachedFocusRequester()
                CompositionLocalProvider(LocalMainPaneEntryRequester provides mainPaneEntry) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = listOf(EmberScreen.Home, EmberScreen.Discover, EmberScreen.Calendar),
                            current = activeScreen,
                            isExpanded = false,
                            onToggleExpanded = {},
                            googleUser = null,
                            traktUsername = null,
                            vseeEmail = null,
                            onSelect = { activeScreen = it },
                            onOpenSettings = {},
                            mainPaneEntryRequester = mainPaneEntry
                        )
                        EmberDiscoverScreen(
                            state = EmberUiState(
                                currentScreen = EmberScreen.Discover,
                                activeMediaType = MediaType.SHOW,
                                discoverMediaType = "show",
                                discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                                discoverItems = items,
                                pendingDrillDownReturn = pendingReturn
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
                            onOpenTraktFilters = {},
                            pendingReturnTarget = pendingReturn,
                            onConsumeReturnTarget = {
                                consumedReturn = true
                                pendingReturn = null
                            },
                            gridState = gridState,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Focus sidebar Home -> Down to Discover -> Right enters Row 1 controls cleanly
        composeRule.onNodeWithTag("nav_home").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsFocused()

        composeRule.onNodeWithTag("nav_home").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_discover").assertIsFocused()

        composeRule.onNodeWithTag("nav_discover").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()

        // 2. Row 1 Right -> Movies -> Discover Feed dropdown -> Right enters 2-column poster grid
        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsFocused()

        composeRule.onNodeWithTag("filter_pill_movies").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertIsFocused()

        // Down from Row 1 moves to Row 2 Sort -> Down to Search bar
        composeRule.onNodeWithTag("discover_category_dropdown_trigger").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_sort_picker_button").assertIsFocused()

        composeRule.onNodeWithTag("discover_sort_picker_button").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_search_input").assertIsFocused()

        // Right from Mic button enters Right 2-column poster grid cleanly
        composeRule.onNodeWithTag("discover_voice_search_button").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_voice_search_button").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2001").assertIsFocused()

        // 3. Grid Right moves across posters, Left from Col 0 returns to Left Panel, and Back restoration restores exact poster card
        composeRule.onNodeWithTag("poster_card_show/2001").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2002").assertIsFocused()

        composeRule.onNodeWithTag("poster_card_show/2002").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2001").assertIsFocused()

        composeRule.onNodeWithTag("poster_card_show/2001").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_search_input").assertIsFocused()

        pendingReturn = DrillDownReturnTarget(
            screen = EmberScreen.Discover,
            cardKey = "show/2004",
            itemIndex = 3,
            token = 99L
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_show/2004").assertIsFocused()
        assertTrue(consumedReturn)
        assertFalse(pendingReturn != null)
    }

    @Test
    fun `Calendar toolbar fits strictly in viewport on one row with narrowed count-free date range, seamless week stepper, and larger hero title`() {
        val weekMonday = LocalDate.of(2026, 5, 11)
        val entries = listOf(
            CalendarEntry(
                id = "cal_ep_1",
                mediaKey = "tv_95396",
                tmdbId = 95396,
                mediaType = MediaType.SHOW,
                title = "Severance",
                episodeTitle = "Hello, Ms. Cobel",
                seasonNumber = 2,
                episodeNumber = 1,
                airDate = "2026-05-11",
                overview = "Mark returns to Lumon Industries.",
                hasHeatVod = true
            ),
            CalendarEntry(
                id = "cal_ep_2",
                mediaKey = "tv_83867",
                tmdbId = 83867,
                mediaType = MediaType.SHOW,
                title = "Andor",
                episodeTitle = "One Way Out",
                seasonNumber = 2,
                episodeNumber = 4,
                airDate = "2026-05-13",
                overview = "Cassian plans his next move.",
                hasHeatVod = true
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        EmberSidebar(
                            screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Calendar, EmberScreen.Discover),
                            current = EmberScreen.Calendar,
                            isExpanded = false,
                            onToggleExpanded = {},
                            googleUser = null,
                            traktUsername = null,
                            vseeEmail = null,
                            onSelect = {},
                            onOpenSettings = {},
                            activeProfile = UserProfileEntity.defaultPrimaryProfile().copy(avatarInitials = "P")
                        )
                        EmberCalendarSection(
                            state = EmberUiState(
                                currentScreen = EmberScreen.Calendar,
                                traktCalendar = entries,
                                calendarWeekStartIso = weekMonday.toString(),
                                calendarMediaType = "shows"
                            ),
                            onConnectTrakt = {},
                            onRefreshTrakt = {},
                            onOpenCalendarEntry = {},
                            todayOverride = LocalDate.of(2026, 5, 13),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    NaboClockDateOverlay(modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd))
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Single-row viewport bounds check: no spill past toolbar right edge (even with sidebar present in 1280dp)
        val toolbarBounds = composeRule.onNodeWithTag("calendar_control_top_bar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val syncBounds = composeRule.onNodeWithTag("calendar_sync_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        val todayBounds = composeRule.onNodeWithTag("calendar_today").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Rightmost Calendar toolbar button (${syncBounds.right.value}) must stay strictly inside toolbar bounds (${toolbarBounds.right.value})",
            syncBounds.right.value <= toolbarBounds.right.value + 1f
        )
        assertTrue("Calendar toolbar must fit within 1280dp viewport", syncBounds.right.value <= 1280f)
        assertTrue(
            "Today and Refresh buttons must share the exact same single row",
            abs(((todayBounds.top + todayBounds.bottom) / 2f).value - ((syncBounds.top + syncBounds.bottom) / 2f).value) <= 4f
        )

        // 2. Narrowed count-free date range chip + seamless week stepper joins
        composeRule.onNodeWithTag("calendar_week_stepper").assertIsDisplayed()
        val prevBounds = composeRule.onNodeWithTag("calendar_prev_week").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rangeBounds = composeRule.onNodeWithTag("calendar_active_range").assertIsDisplayed().getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag("calendar_next_week").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rangeWidth = (rangeBounds.right - rangeBounds.left).value
        assertTrue("Date range chip should be narrowed (<= 180dp), got $rangeWidth", rangeWidth in 130f..180f)
        assertTrue(
            "Previous arrow < should be seamlessly joined to date range (<= 3dp gap), got ${(rangeBounds.left - prevBounds.right).value}",
            (rangeBounds.left - prevBounds.right).value <= 3f
        )
        assertTrue(
            "Next arrow > should be seamlessly joined to date range (<= 3dp gap), got ${(nextBounds.left - rangeBounds.right).value}",
            (nextBounds.left - rangeBounds.right).value <= 3f
        )
        // Must NOT display title count like "(2)" inside calendar_active_range
        composeRule.onAllNodesWithText("(2)", substring = true).assertCountEquals(0)

        // 3. Calendar hero show/movie title enlarged by 2 typography steps (28sp Bold) with clock clearance
        val heroTitleNode = composeRule.onNodeWithTag("calendar_preview_parent_title")
            .assertIsDisplayed()
            .assertTextContains("Andor", ignoreCase = true)
        val heroTitleBounds = heroTitleNode.getUnclippedBoundsInRoot()
        val heroTitleHeight = (heroTitleBounds.bottom - heroTitleBounds.top).value
        assertTrue("Enlarged 28sp Calendar hero title should have height >= 25dp, got $heroTitleHeight", heroTitleHeight >= 25f)
        val layoutResults = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        heroTitleNode.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layoutResults)
        assertTrue(
            "Expected Calendar hero title fontSize >= 28.sp, got ${layoutResults.firstOrNull()?.layoutInput?.style?.fontSize}",
            (layoutResults.firstOrNull()?.layoutInput?.style?.fontSize?.value ?: 0f) >= 28f
        )
        val clockBounds = composeRule.onNodeWithTag("nabo_clock_date_overlay").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Enlarged Calendar hero title (${heroTitleBounds.right.value}) must clear top-right clock (${clockBounds.left.value})",
            heroTitleBounds.right.value <= clockBounds.left.value + 4f
        )
    }
}
