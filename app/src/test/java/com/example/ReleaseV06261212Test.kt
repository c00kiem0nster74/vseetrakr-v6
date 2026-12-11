package com.example

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSeason
import com.example.ember.EmberUiState
import com.example.ember.StreamingServiceCatalog
import com.example.ember.TraktGenreGridSpec
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.GENRE_CHIP_UNIFORM_HEIGHT
import com.example.ember.ui.GenreSelection2x10Dialog
import com.example.ember.ui.GlobalClockOverlayTopPadding
import com.example.ember.ui.GlobalClockPillHeight
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.ember.ui.resolveInitialDetailSeasonNumber
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.TrakrCollapsibleSearchControl
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi")
class ReleaseV06261212Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun trakrStyle_brandingTokensTopRowAlignmentAndRecommendedLabel() {
        assertEquals("vSeeTrakr", TrakrStyle.BRAND_NAME)
        assertEquals("v06.2612.12", TrakrStyle.RELEASE_TAG)
        assertEquals(GlobalClockOverlayTopPadding, TrakrStyle.TopBarTopPadding)
        assertEquals(GlobalClockPillHeight, TrakrStyle.TopBarHeight)
        assertEquals("Recommended", DiscoverCategory.RECOMMENDED_FOR_YOU.label)
    }

    @Test
    fun iconOnlyFilterChip_omitsLabelAndPreservesActiveFilterBadgeCount() {
        composeRule.setContent {
            VSeeTrakrTheme {
                TrakrIconOnlyChip(
                    icon = Icons.Default.Tune,
                    contentDescription = "Filters",
                    onClick = {},
                    testTag = "test_filter_chip",
                    badgeCount = 3,
                    badgeTestTag = "test_filter_badge"
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_filter_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("test_filter_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("Filter", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun collapsibleSearchControl_startsCollapsedWithoutClearOrMic_andExpandsOnlyOnClick() {
        var query by mutableStateOf("")
        composeRule.setContent {
            VSeeTrakrTheme {
                TrakrCollapsibleSearchControl(
                    query = query,
                    onQueryChange = { query = it },
                    onVoiceMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Collapsed state: circular search icon present; Clear (X), Mic, and input hidden from top bar
        composeRule.onNodeWithTag("trakr_search_icon_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_clear_button").assertDoesNotExist()
        composeRule.onNodeWithTag("ember_voice_search_button").assertDoesNotExist()
        composeRule.onNodeWithTag("ember_search_input").assertDoesNotExist()

        // Clicking search icon expands inline bar with input, Clear, and Mic
        composeRule.onNodeWithTag("trakr_search_icon_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed()
    }

    @Test
    fun dropdownSelector_doesNotMutateSelectionUntilExplicitlySelected() {
        var selectedId by mutableStateOf("list_a")
        var selectCalls = 0
        val options = listOf(
            TrakrDropdownOption(id = "list_a", label = "Recommended"),
            TrakrDropdownOption(id = "list_b", label = "My Watchlist")
        )
        composeRule.setContent {
            VSeeTrakrTheme {
                TrakrDropdownSelector(
                    dialogTitle = "Select List",
                    selectedLabel = options.first { it.id == selectedId }.label,
                    options = options,
                    selectedId = selectedId,
                    onSelect = {
                        selectCalls++
                        selectedId = it.id
                    },
                    triggerTestTag = "wl_dropdown_trigger",
                    dialogTestTag = "wl_dropdown_dialog",
                    optionTestTagPrefix = "wl_opt"
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wl_dropdown_trigger").performClick()
        composeRule.waitForIdle()

        // Opening and focusing an option inside the dialog must NOT trigger selection
        composeRule.onNodeWithTag("wl_dropdown_dialog").assertIsDisplayed()
        assertEquals(0, selectCalls)
        assertEquals("list_a", selectedId)

        // Clicking an option updates selection and closes dialog
        composeRule.onNodeWithTag("wl_opt_list_b").performClick()
        composeRule.waitForIdle()
        assertEquals(1, selectCalls)
        assertEquals("list_b", selectedId)
    }

    @Test
    fun resolveInitialDetailSeasonNumber_selectsEarliestUnwatchedOrFallsBackToSeasonOne() {
        val seasons = listOf(
            EmberSeason(
                number = 1,
                episodes = listOf(
                    EmberEpisode(episode = 1, title = "Pilot"),
                    EmberEpisode(episode = 2, title = "Ep 2")
                )
            ),
            EmberSeason(
                number = 2,
                episodes = listOf(
                    EmberEpisode(episode = 1, title = "S2E1"),
                    EmberEpisode(episode = 2, title = "S2E2")
                )
            )
        )
        // None watched -> Season 1
        assertEquals(1, resolveInitialDetailSeasonNumber(seasons, emptySet()))
        // Season 1 fully watched, Season 2 unwatched -> Season 2
        assertEquals(2, resolveInitialDetailSeasonNumber(seasons, setOf(1 to 1, 1 to 2)))
        // All watched -> Season 1
        assertEquals(
            1,
            resolveInitialDetailSeasonNumber(seasons, setOf(1 to 1, 1 to 2, 2 to 1, 2 to 2))
        )
    }

    @Test
    fun calendarScreen_enforcesDateNavFirst_noFilters_iconSync_noCast_originatingService_andTwoStateToggles() {
        val monday = LocalDate.of(2026, 12, 7)
        val watchedEntry = CalendarEntry(
            id = "ep_watched",
            mediaKey = "show/1001",
            tmdbId = 1001,
            mediaType = MediaType.SHOW,
            title = "Andor",
            episodeTitle = "Reckoning",
            seasonNumber = 2,
            episodeNumber = 1,
            airDate = "2026-12-07",
            network = "Disney+",
            overview = "Cassian returns to Ferrix."
        )
        val unwatchedEntry = CalendarEntry(
            id = "ep_unwatched",
            mediaKey = "show/2002",
            tmdbId = 2002,
            mediaType = MediaType.SHOW,
            title = "Tracker",
            episodeTitle = "Into the Wild",
            seasonNumber = 2,
            episodeNumber = 3,
            airDate = "2026-12-08",
            network = "CBS",
            overview = "Colter tracks a missing hiker across the Pacific Northwest."
        )

        val state = EmberUiState(
            isTraktConnected = true,
            calendarWeekStartIso = monday.toString(),
            calendarWatchedFilter = WatchedFilterMode.SHOW_WATCHED,
            traktCalendar = listOf(watchedEntry, unwatchedEntry),
            watchedEpisodeKeys = setOf("tv_1001_s2_e1"),
            watchlistMediaKeys = setOf("show/2002"),
            previewCastCache = mapOf(
                "tv_1001" to PreviewMetadataSnapshot(
                    overview = "Cassian returns to Ferrix.",
                    mainCast = listOf(
                        EpisodeCastMember(id = 1, name = "Diego Luna", character = "Cassian Andor", profileUrl = null)
                    ),
                    originatingService = "Disney+",
                    usStreamingServices = listOf("Disney+")
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    todayOverride = monday
                )
            }
        }
        composeRule.waitForIdle()

        // Fixed heights on hero & control bar
        val heroHeight = composeRule.onNodeWithTag("calendar_focused_preview_panel").getBoundsInRoot().run { bottom - top }
        val controlHeight = composeRule.onNodeWithTag("calendar_control_top_bar").getBoundsInRoot().run { bottom - top }
        assertTrue("Hero height should be locked to CalendarHeroFixedHeight", kotlin.math.abs((heroHeight - TrakrStyle.CalendarHeroFixedHeight).value) <= 2f)
        assertTrue("Control bar height should be locked", kotlin.math.abs((controlHeight - TrakrStyle.CalendarControlStripFixedHeight).value) <= 2f)

        // Date navigation controls come FIRST (left of media pills)
        val prevLeft = composeRule.onNodeWithTag("calendar_prev_week").getBoundsInRoot().left
        val rangeLeft = composeRule.onNodeWithTag("calendar_active_range").getBoundsInRoot().left
        val allMediaLeft = composeRule.onNodeWithTag("calendar_media_all").getBoundsInRoot().left
        assertTrue("Date nav '<' must precede range label", prevLeft < rangeLeft)
        assertTrue("Date nav must precede media type pills", rangeLeft < allMediaLeft)

        // Filters chip removed from Calendar; Sync is icon-only (no "Sync" text); Cast omitted from hero
        composeRule.onNodeWithTag("calendar_open_filters_button").assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_sync_button").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sync", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("calendar_preview_cast_row").assertDoesNotExist()

        // Originating service displayed in Calendar hero info pane
        composeRule.onNodeWithTag("calendar_preview_originating_service", useUnmergedTree = true)
            .assertIsDisplayed()

        // Grid/Agenda is a dropdown
        composeRule.onNodeWithTag("calendar_view_dropdown_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_view_dropdown_trigger").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_view_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_view_grid").performClick()
        composeRule.waitForIdle()

        // Default Watched toggle is "Show Watched" and shows "Watched" badge on watched grid card
        composeRule.onNodeWithTag("calendar_toggle_watched").assertTextContains("Show Watched")
        composeRule.onNodeWithTag("calendar_watched_badge_ep_watched", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_ep_watched").assertIsDisplayed()

        // Clicking Watched toggles cleanly to "Hide Watched" and hides the watched card
        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_toggle_watched").assertTextContains("Hide Watched")
        composeRule.onNodeWithTag("trakt_calendar_ep_watched").assertDoesNotExist()
        composeRule.onNodeWithTag("trakt_calendar_ep_unwatched").assertIsDisplayed()

        // Clicking Watched again toggles back to "Show Watched" (strict 2-state toggle)
        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_toggle_watched").assertTextContains("Show Watched")

        // Watchlist 2-state toggle: ON = only watchlisted items (ep_unwatched is on watchlist; ep_watched is not)
        composeRule.onNodeWithTag("calendar_toggle_watchlist").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_watched").assertDoesNotExist()
        composeRule.onNodeWithTag("trakt_calendar_ep_unwatched").assertIsDisplayed()

        // Watchlist OFF = all items
        composeRule.onNodeWithTag("calendar_toggle_watchlist").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_watched").assertIsDisplayed()
    }

    @Test
    fun streamingServiceCatalog_enforcesAlphabeticalFavorites_hallmarkAggregation_andEnglishPrimaryOnly() {
        // Alphabetical default favorites including Hallmark
        val defaults = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES
        assertEquals(defaults.sortedBy { it.lowercase() }, defaults)
        assertTrue("Hallmark must be a default Favorite", "Hallmark" in defaults)

        // Hallmark family aggregation
        assertEquals("Hallmark", StreamingServiceCatalog.canonicalize("Hallmark Channel"))
        assertEquals("Hallmark", StreamingServiceCatalog.canonicalize("Hallmark Mystery"))
        assertEquals("Hallmark", StreamingServiceCatalog.canonicalize("Hallmark Family"))
        assertEquals("Hallmark", StreamingServiceCatalog.canonicalize("Hallmark+"))

        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = listOf("Hallmark+"),
                itemNetworks = emptyList(),
                selectedServices = listOf("Hallmark")
            )
        )
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = emptyList(),
                itemNetworks = listOf("Hallmark Mystery"),
                selectedServices = listOf("Hallmark")
            )
        )

        // English-primary filtering excludes non-English networks/services
        assertFalse(StreamingServiceCatalog.isEnglishPrimaryService("Telemundo"))
        assertFalse(StreamingServiceCatalog.isEnglishPrimaryService("Univision"))
        assertFalse(StreamingServiceCatalog.isEnglishPrimaryService("ViX"))
        assertFalse(StreamingServiceCatalog.isEnglishPrimaryService("Canal+"))
        assertFalse(StreamingServiceCatalog.isEnglishPrimaryService("テレビ東京"))
        assertTrue(StreamingServiceCatalog.isEnglishPrimaryService("Disney+"))
        assertTrue(StreamingServiceCatalog.isEnglishPrimaryService("Hallmark Channel"))
        assertTrue(StreamingServiceCatalog.isEnglishPrimaryService("BritBox"))

        val (favs, others) = StreamingServiceCatalog.splitFavoritesAndOthers(
            dynamicNames = listOf("Telemundo", "Tubi", "Acorn TV", "ViX", "BritBox", "Hallmark Mystery"),
            favoriteServices = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES
        )
        assertEquals(favs.sortedBy { it.lowercase() }, favs)
        assertEquals(others.sortedBy { it.lowercase() }, others)
        assertEquals(listOf("Acorn TV", "BritBox", "Tubi"), others)
    }

    @Test
    fun streamingServicesPopup_showsFavoritesHeading_andFiltersViaInlineSearch() {
        composeRule.setContent {
            VSeeTrakrTheme {
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = EmberFilters(),
                    mode = "simple",
                    availableStreamingServices = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES + listOf("BritBox", "Tubi", "Telemundo"),
                    favoriteStreamingServices = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES,
                    onModeChange = {},
                    onUpdateFilters = {},
                    onClearAll = {},
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_services_dropdown_button").performClick()
        composeRule.waitForIdle()

        // Renamed from MAINSTREAM SERVICES -> FAVORITES
        composeRule.onNodeWithTag("streaming_services_favorites_header").assertTextContains("FAVORITES")
        composeRule.onAllNodesWithText("MAINSTREAM SERVICES", ignoreCase = true).assertCountEquals(0)

        // Inline search inside Streaming Services popup
        composeRule.onNodeWithTag("streaming_services_search_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_services_search_input").performTextInput("Hall")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_service_hallmark").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_service_netflix").assertDoesNotExist()
    }

    @Test
    fun genreFilterDialog_spansAllAcrossBothColumns_hasNineBalancedRows_andUniformCompactHeight() {
        assertEquals(9, TraktGenreGridSpec.BALANCED_GENRE_ROWS.size)
        assertEquals(18, TraktGenreGridSpec.ALL_SELECTABLE_GENRES.size)

        composeRule.setContent {
            VSeeTrakrTheme {
                GenreSelection2x10Dialog(
                    selectedGenres = emptyList(),
                    onToggleGenre = {},
                    onSelectAll = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Full-width "All" row at top, no empty spacer anywhere
        val allBounds = composeRule.onNodeWithTag("genre_grid_btn_all").getBoundsInRoot()
        val actionBounds = composeRule.onNodeWithTag("genre_grid_btn_action").getBoundsInRoot()
        val adventureBounds = composeRule.onNodeWithTag("genre_grid_btn_adventure").getBoundsInRoot()

        assertTrue(
            "All chip width (${allBounds.right - allBounds.left}) must span across both columns (${actionBounds.right - actionBounds.left})",
            (allBounds.right - allBounds.left) > (actionBounds.right - actionBounds.left) * 1.8f
        )
        assertEquals(allBounds.left.value, actionBounds.left.value, 2f)
        assertEquals(allBounds.right.value, adventureBounds.right.value, 2f)
        assertEquals(GENRE_CHIP_UNIFORM_HEIGHT.value, (allBounds.bottom - allBounds.top).value, 1.5f)
        assertEquals(GENRE_CHIP_UNIFORM_HEIGHT.value, (actionBounds.bottom - actionBounds.top).value, 1.5f)
        composeRule.onNodeWithTag("genre_grid_empty_spacer").assertDoesNotExist()
        composeRule.onNodeWithTag("genre_grid_row_9").assertIsDisplayed()
    }
}
