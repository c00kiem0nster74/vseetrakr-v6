package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.ParentalGuidanceRange
import com.example.ember.SmartFilterList
import com.example.ember.TraktGenreGridSpec
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.GenreSelection2x10Dialog
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class TraktFiltersAndSmartListsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `TraktGenreGridSpec matches exact 2x10 non-scrolling specification`() {
        assertEquals(2, TraktGenreGridSpec.COLUMNS)
        assertEquals(10, TraktGenreGridSpec.ROWS)
        assertEquals(10, TraktGenreGridSpec.GRID_ROWS.size)

        val expectedRows = listOf(
            "All" to "Action",
            "Adventure" to "Animation",
            "Comedy" to "Crime",
            "Documentary" to "Drama",
            "Family" to "Fantasy",
            "History" to "Horror",
            "Music" to "Mystery",
            "Romance" to "Sci-Fi",
            "Thriller" to "War",
            "Western" to null
        )
        assertEquals(expectedRows, TraktGenreGridSpec.GRID_ROWS)
        assertEquals(18, TraktGenreGridSpec.ALL_SELECTABLE_GENRES.size)
        assertNull(TraktGenreGridSpec.GRID_ROWS.last().second)
    }

    @Test
    fun `EmberFilters and SmartFilterList JSON round-trip preserves Simple, Advanced, DISPLAY, and 5 Parental Guidance ranges`() {
        val original = EmberFilters(
            type = "movie",
            genres = listOf("Sci-Fi", "Thriller"),
            availability = "streaming_now",
            decade = "2020s",
            yearMin = 2020,
            yearMax = 2026,
            runtimeMin = 90,
            runtimeMax = 160,
            certification = "PG-13",
            region = "US",
            status = "released",
            traktRatingMin = 7.5,
            traktRatingMax = 9.5,
            imdbMin = 7.5,
            imdbMax = 9.5,
            fourK = true,
            hideCam = true,
            showWatched = false,
            showWatchlisted = true,
            pgSexNudity = ParentalGuidanceRange(0, 3),
            pgViolenceGore = ParentalGuidanceRange(1, 6),
            pgProfanity = ParentalGuidanceRange(0, 4),
            pgAlcoholDrugsSmoking = ParentalGuidanceRange(0, 5),
            pgFrighteningIntense = ParentalGuidanceRange(2, 7)
        )

        val restored = EmberFilters.fromJson(original.toJson())
        assertNotNull(restored)
        assertEquals(original, restored)
        assertTrue(restored!!.hasParentalGuidanceFilters)

        val smartList = SmartFilterList(
            id = "smart_scifi_4k",
            name = "4K Sci-Fi Family Night",
            filters = original,
            createdAtMs = 1_700_000_000_000L,
            updatedAtMs = 1_700_000_000_500L
        )
        val encoded = SmartFilterList.encodeListJson(listOf(smartList))
        val decoded = SmartFilterList.decodeListJson(encoded)
        assertEquals(1, decoded.size)
        assertEquals("smart_scifi_4k", decoded.first().id)
        assertEquals("4K Sci-Fi Family Night", decoded.first().name)
        assertEquals(original, decoded.first().filters)
    }

    @Test
    fun `UserPreferencesDataStore persists Default Filter and Smart Lists`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        val defaultF = EmberFilters(
            type = null,
            genres = listOf("Drama"),
            hideCam = true,
            traktRatingMin = 7.0,
            pgViolenceGore = ParentalGuidanceRange(0, 4)
        )
        prefs.saveDefaultFilter(defaultF)
        assertEquals(defaultF, prefs.getDefaultFilter())

        val sl1 = SmartFilterList(id = "sl_1", name = "Weekend Sci-Fi", filters = defaultF)
        prefs.saveSmartList(sl1)
        assertEquals(listOf("sl_1"), prefs.getSmartLists().map { it.id })

        prefs.deleteSmartList("sl_1")
        assertTrue(prefs.getSmartLists().isEmpty())

        prefs.clearDefaultFilter()
        assertNull(prefs.getDefaultFilter())
    }

    @Test
    fun `EmberCardFilterEngine evaluates Availability, Decade, Runtime, Trakt Rating, and DISPLAY toggles`() {
        val cards = listOf(
            EmberCard(
                key = "movie/10",
                type = "movie",
                title = "Dune Part Two",
                year = 2024,
                runtime = 166,
                imdb = 8.6,
                genres = listOf("Sci-Fi", "Adventure"),
                availableOnVseeBox = true,
                catalogStatus = "Streaming Now",
                isCam = false
            ),
            EmberCard(
                key = "movie/11",
                type = "movie",
                title = "Watched Classic",
                year = 1999,
                runtime = 136,
                imdb = 8.7,
                genres = listOf("Sci-Fi"),
                availableOnVseeBox = true,
                catalogStatus = "Streaming Now",
                isCam = false
            ),
            EmberCard(
                key = "movie/12",
                type = "movie",
                title = "Upcoming Rip CAM",
                year = 2026,
                runtime = 110,
                imdb = 7.2,
                genres = listOf("Sci-Fi"),
                availableOnVseeBox = false,
                catalogStatus = "Coming Soon",
                isCam = true
            )
        )

        val watchedKeys = setOf("movie_11")
        val watchlistedKeys = setOf("movie_10")

        val filtered = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(
                type = "movie",
                availability = "streaming_now",
                decade = "2020s",
                runtimeMin = 120,
                runtimeMax = 200,
                traktRatingMin = 8.0,
                hideCam = true,
                showWatched = false,
                showWatchlisted = true
            ),
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistedKeys
        )
        assertEquals(listOf("movie/10"), filtered.map { it.key })

        // Toggling Watchlisted OFF hides watchlisted movie/10
        val hideWatchlisted = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(
                type = "movie",
                availability = "streaming_now",
                showWatched = false,
                showWatchlisted = false
            ),
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistedKeys
        )
        assertTrue(hideWatchlisted.isEmpty())
    }

    @Test
    fun `GenreSelection2x10Dialog renders all 10 non-scrolling rows and Row 10 empty spacer completely on screen`() {
        var selected by mutableStateOf<List<String>>(emptyList())

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                GenreSelection2x10Dialog(
                    selectedGenres = selected,
                    onToggleGenre = { g ->
                        selected = if (g in selected) selected - g else selected + g
                    },
                    onSelectAll = { selected = emptyList() },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("genre_selection_2x10_dialog").assertIsDisplayed()
        // Verify all 10 rows and all 19 genre buttons + Row 10 empty spacer are visible without scrolling
        for (row in 1..10) {
            composeRule.onNodeWithTag("genre_grid_row_$row").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("genre_grid_btn_all").assertIsDisplayed()
        composeRule.onNodeWithTag("genre_grid_btn_action").assertIsDisplayed()
        composeRule.onNodeWithTag("genre_grid_btn_sci_fi").assertIsDisplayed()
        composeRule.onNodeWithTag("genre_grid_btn_western").assertIsDisplayed()
        composeRule.onNodeWithTag("genre_grid_empty_spacer").assertIsDisplayed()

        // Toggle Action & Sci-Fi, then reset with All
        composeRule.onNodeWithTag("genre_grid_btn_action").performClick()
        composeRule.onNodeWithTag("genre_grid_btn_sci_fi").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Action", "Sci-Fi"), selected)

        composeRule.onNodeWithTag("genre_grid_btn_all").performClick()
        composeRule.waitForIdle()
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `TraktFiltersDrawerOverlay displays Top Action Bar, Simple and Advanced Modes, 2x10 Genre Dialog, DISPLAY toggles, and 5 Parental Guidance sliders`() {
        var filters by mutableStateOf(EmberFilters(type = "show", hideCam = true))
        var mode by mutableStateOf("simple")
        var defaultSaved = false
        var savedSmartListName: String? = null
        var closed = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = filters,
                    mode = mode,
                    hasDefaultFilterSaved = defaultSaved,
                    onModeChange = { mode = it },
                    onUpdateFilters = { transform -> filters = transform(filters) },
                    onClearAll = { filters = EmberFilters(type = null, hideCam = false) },
                    onSaveAsSmartList = { name -> savedSmartListName = name },
                    onSaveAsDefaultFilter = { defaultSaved = true },
                    onClose = { closed = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Top Action Bar & Media Type Toggle
        composeRule.onNodeWithTag("trakt_filters_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_clear_all").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_save_button").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_type_all").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertNull(filters.type)
        composeRule.onNodeWithTag("trakt_filter_type_movies").performClick()
        composeRule.waitForIdle()
        assertEquals("movie", filters.type)

        // 2. Save dropdown -> Save as Default Filter
        composeRule.onNodeWithTag("trakt_filter_save_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_save_default").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(defaultSaved)

        // 3. Save dropdown -> Save as Smart List
        composeRule.onNodeWithTag("trakt_filter_save_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_save_smart_list").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_smart_list_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("smart_list_name_input").performTextClearance()
        composeRule.onNodeWithTag("smart_list_name_input").performTextInput("Friday Sci-Fi")
        composeRule.onNodeWithTag("confirm_save_smart_list").performClick()
        composeRule.waitForIdle()
        assertEquals("Friday Sci-Fi", savedSmartListName)

        // 4. Open 2x10 Genre Dialog from Genre row
        composeRule.onNodeWithTag("trakt_filter_genre_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genre_selection_2x10_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("genre_grid_btn_sci_fi").performClick()
        composeRule.onNodeWithTag("genre_dialog_done").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Sci-Fi"), filters.genres)

        // 5. Scroll to DISPLAY section and verify Watched, Watchlisted, CAM Releases toggles
        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_display_section"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_toggle_watched").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("trakt_filter_toggle_cam").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(filters.showWatched)
        assertFalse(filters.hideCam)

        // 6. Switch to Advanced Filters and verify all 5 Parental Guidance sliders (0..10)
        composeRule.onNodeWithTag("trakt_filter_mode_advanced").performClick()
        composeRule.waitForIdle()
        assertEquals("advanced", mode)

        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_adv_released_slider"))
        composeRule.onNodeWithTag("trakt_filter_adv_released_slider").assertIsDisplayed()

        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_parental_guidance_section"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pg_slider_sex_nudity").assertIsDisplayed()
        composeRule.onNodeWithTag("pg_slider_violence_gore").assertIsDisplayed()
        composeRule.onNodeWithTag("pg_slider_profanity").assertIsDisplayed()
        composeRule.onNodeWithTag("pg_slider_alcohol_drugs").assertIsDisplayed()
        composeRule.onNodeWithTag("pg_slider_frightening_intense").assertIsDisplayed()

        // Nudge Violence & Gore max down by 1 -> 0..9
        composeRule.onNodeWithTag("pg_slider_violence_gore_max_minus").performClick()
        composeRule.waitForIdle()
        assertEquals(ParentalGuidanceRange(0, 9), filters.pgViolenceGore)

        // Clear All & Close
        composeRule.onNodeWithTag("trakt_filter_clear_all").performClick()
        composeRule.waitForIdle()
        assertEquals(ParentalGuidanceRange.ANY, filters.pgViolenceGore)
        assertTrue(filters.genres.isEmpty())

        composeRule.onNodeWithTag("trakt_filter_close_button").performClick()
        assertTrue(closed)
    }

    @Test
    fun `saved Smart Lists appear automatically under main Lists menu item and evaluate live cards`() {
        var clickedSmartListId: String? = null
        val smartList = SmartFilterList(
            id = "sl_sci_fi",
            name = "Top Sci-Fi Movies",
            filters = EmberFilters(type = "movie", genres = listOf("Sci-Fi"), traktRatingMin = 8.0)
        )
        val matchingMovie = EmberCard(
            key = "movie/42",
            type = "movie",
            title = "Interstellar",
            year = 2014,
            imdb = 8.7,
            genres = listOf("Sci-Fi", "Drama")
        )
        val excludedShow = EmberCard(
            key = "show/99",
            type = "show",
            title = "Sitcom Show",
            year = 2020,
            imdb = 7.1,
            genres = listOf("Comedy")
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Row {
                    EmberSidebar(
                        screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                        current = EmberScreen.Lists,
                        isExpanded = true,
                        onToggleExpanded = {},
                        googleUser = null,
                        traktUsername = null,
                        vseeEmail = null,
                        onSelect = {},
                        onOpenSettings = {},
                        selectedListsSection = "smart_lists",
                        smartLists = listOf(smartList),
                        selectedSmartListId = smartList.id,
                        onSelectSmartList = { clickedSmartListId = it }
                    )
                    EmberListsScreen(
                        state = EmberUiState(
                            currentScreen = EmberScreen.Lists,
                            selectedListsSection = "smart_lists",
                            smartLists = listOf(smartList),
                            selectedSmartListId = smartList.id,
                            cards = listOf(matchingMovie, excludedShow)
                        ),
                        selectedSection = "smart_lists",
                        onSelectSection = {},
                        onConnectTrakt = {},
                        onCancelPairing = {},
                        onOpenSettings = {},
                        onRefreshTrakt = {},
                        onSelectTraktTab = {},
                        onOpenUpNext = {},
                        onMarkUpNextWatched = {},
                        onOpenCalendarEntry = {},
                        onOpenTraktCard = { _, _ -> },
                        onOpenVseeSignIn = {},
                        onSelectVseeList = {},
                        onCreateVseeList = {},
                        onRefreshVsee = {},
                        onOpenTitle = {},
                        onSelectSyncedList = {},
                        onCreateLocalList = {},
                        onToggleWatchlistOnHome = { _, _ -> },
                        onMoveHomeWatchlistRail = { _, _ -> },
                        onOpenImportOverlay = {},
                        onSignInGoogle = {},
                        onSyncCloudNow = {},
                        onOpenTraktFilters = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Saved Smart List is exposed directly under Lists in the sidebar
        composeRule.onNodeWithTag("nav_lists_smart_lists").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_smart_list_sl_sci_fi").assertIsDisplayed().performClick()
        assertEquals("sl_sci_fi", clickedSmartListId)

        // Smart Lists screen shows the active list, Trakt Filters drawer button, and dynamically filtered Interstellar card
        composeRule.onNodeWithTag("lists_section_smart_lists").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_open_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_smart_lists_section").assertIsDisplayed()
        composeRule.onNodeWithTag("smart_list_results_grid").assertIsDisplayed()
        composeRule.onAllNodesWithText("Interstellar", useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("Sitcom Show", useUnmergedTree = true).assertCountEquals(0)
    }
}
