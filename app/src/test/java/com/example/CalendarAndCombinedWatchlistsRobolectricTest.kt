package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.ember.CombinedWatchlistDefinition
import com.example.ember.CombinedWatchlistEngine
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.ManageListsOverlay
import com.example.ember.ui.QuickWatchlistAction
import com.example.ember.ui.resolveInitialHomeRailKey
import com.example.ember.ui.resolveQuickWatchlistAction
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class CalendarAndCombinedWatchlistsRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun calendarHeroBarRemovesActionChipsAndRendersMetadataWithCircularWeekArrows() {
        val todayIso = LocalDate.now().toString()
        val entry = CalendarEntry(
            id = "ep_sev_s2e1",
            mediaKey = "tv_95396",
            title = "Severance",
            mediaType = MediaType.SHOW,
            tmdbId = 95396,
            seasonNumber = 2,
            episodeNumber = 1,
            episodeTitle = "Hello, Ms. Cobel",
            overview = "Mark returns to Lumon under unfamiliar circumstances as the severed floor shifts.",
            airDate = todayIso,
            airTimeLabel = "9:00 PM",
            network = "Apple TV+",
            episodeType = "season_premiere",
            isPremiere = true,
            showStatus = "Returning Series"
        )
        val state = EmberUiState(
            isTraktConnected = true,
            traktCalendar = listOf(entry),
            calendarWeekStartIso = "",
            calendarMediaType = "shows"
        )

        var prevClicks = 0
        var nextClicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    onOpenSettings = {},
                    onAutoRefreshCalendar = {},
                    onPreviousWeek = { prevClicks++ },
                    onNextWeek = { nextClicks++ }
                )
            }
        }

        // Metadata hero bar must exist with poster, show title, air time, originating service, premiere tag, headline & synopsis
        composeRule.onNodeWithTag("calendar_focused_preview_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_poster").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_parent_title").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_air_time").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_originating_service").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_milestone_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_headline").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_synopsis").assertIsDisplayed()

        // Removed action buttons must NOT exist anywhere in the hero bar
        composeRule.onNodeWithTag("calendar_preview_watch_heat_vod").assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_preview_watch_vod_ultra").assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_preview_open_title").assertDoesNotExist()
        composeRule.onNodeWithText("Watch on Heat").assertDoesNotExist()
        composeRule.onNodeWithText("Watch on Ultra").assertDoesNotExist()
        composeRule.onNodeWithText("Open Title").assertDoesNotExist()

        // Circular 32dp x 32dp week arrows on control strip
        composeRule.onNodeWithTag("calendar_control_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_prev_week")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(32.dp)
            .assertHeightIsEqualTo(32.dp)
            .performClick()
        composeRule.onNodeWithTag("calendar_next_week")
            .assertIsDisplayed()
            .assertWidthIsEqualTo(32.dp)
            .assertHeightIsEqualTo(32.dp)
            .performClick()

        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
    }

    @Test
    fun combinedWatchlistEngineMergesDeduplicatesAndResolvesDefaultSourceCleanly() {
        val showByTmdb = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdbId = "tt11280740",
            services = listOf("Apple TV+")
        )
        val showDupByImdbOnly = EmberCard(
            key = "show/0",
            type = "show",
            title = "Severance",
            year = 2022,
            imdbId = "tt11280740",
            poster = "/sev.jpg",
            availableOnVseeBox = true
        )
        val movieByTitleYear = EmberCard(
            key = "movie/0",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024
        )
        val movieDupByNormalizedTitle = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune Part Two",
            year = 2024,
            services = listOf("Max")
        )
        // Same title+year across different media types must NOT collapse together
        val sameTitleMovie = EmberCard(
            key = "movie/50001",
            type = "movie",
            title = "Severance",
            year = 2022
        )

        val merged = CombinedWatchlistEngine.mergeAndDeduplicate(
            listOf(
                listOf(showByTmdb, movieByTitleYear),
                listOf(showDupByImdbOnly, movieDupByNormalizedTitle, sameTitleMovie)
            )
        )

        assertEquals(3, merged.size)
        val mergedShow = merged.first { it.isShow && it.title == "Severance" }
        assertEquals("/sev.jpg", mergedShow.poster)
        assertTrue(mergedShow.availableOnVseeBox)
        assertTrue(mergedShow.services.contains("Apple TV+"))

        val mergedMovie = merged.first { !it.isShow && it.title.contains("Dune") }
        assertTrue(mergedMovie.services.contains("Max"))

        // Validation enforces >= 2 lists, Save As name, valid default source, and forbids re-combining combined lists
        assertNotNull(CombinedWatchlistEngine.validate("My Mix", listOf("wl_1"), "wl_1"))
        assertNotNull(CombinedWatchlistEngine.validate("", listOf("wl_1", "wl_2"), "wl_1"))
        assertNotNull(CombinedWatchlistEngine.validate("My Mix", listOf("wl_1", "wl_2"), "wl_3"))
        assertNotNull(
            CombinedWatchlistEngine.validate(
                name = "Nested Mix",
                memberListIds = listOf("wl_1", "combined_99"),
                defaultSourceListId = "wl_1",
                combinedListIds = setOf("combined_99")
            )
        )
        assertNull(CombinedWatchlistEngine.validate("My Mix", listOf("wl_1", "wl_2"), "wl_2"))

        // Cloud metadata round-trip for Firestore sync
        val def = CombinedWatchlistDefinition(
            id = "combined_1234_weekend",
            name = "Weekend Queue",
            memberListIds = listOf("wl_1", "wl_2"),
            defaultSourceListId = "wl_2",
            showOnHome = true,
            createdAtMs = 1000L,
            updatedAtMs = 2000L
        )
        val metaJson = CombinedWatchlistEngine.encodeMetadataJson(def)
        val decoded = CombinedWatchlistEngine.decodeFromCloudMetadata(
            watchlistId = def.id,
            name = def.name,
            showOnHome = def.showOnHome,
            itemsJson = metaJson,
            updatedAtMs = def.updatedAtMs
        )
        assertEquals(def, decoded)
        assertEquals(
            "wl_2",
            CombinedWatchlistEngine.resolveTargetSourceListId(def, setOf("wl_1", "wl_2"))
        )
    }

    @Test
    fun userPreferencesDataStorePersistsEditsAndDeletesCombinedWatchlistsSafely() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        val initial = CombinedWatchlistDefinition(
            id = "combined_1_family",
            name = "Family Night",
            memberListIds = listOf("wl_a", "wl_b"),
            defaultSourceListId = "wl_a",
            showOnHome = true,
            createdAtMs = 100L,
            updatedAtMs = 100L
        )
        prefs.saveCombinedWatchlist(initial)
        assertEquals(listOf(initial), prefs.getCombinedWatchlists())

        // Remote newer update wins
        val remoteUpdated = initial.copy(
            name = "Family & Sci-Fi",
            memberListIds = listOf("wl_a", "wl_b", "wl_c"),
            defaultSourceListId = "wl_b",
            updatedAtMs = 500L
        )
        prefs.mergeRemoteCombinedWatchlist(remoteUpdated)
        assertEquals(listOf(remoteUpdated), prefs.getCombinedWatchlists())

        // Delete removes ONLY the combined definition
        prefs.deleteCombinedWatchlist(initial.id)
        assertTrue(prefs.getCombinedWatchlists().isEmpty())
    }

    @Test
    fun manageListsOverlayCombineDialogRequiresTwoListsShowsSourceBadgesHomeToggleAndExcludesCombined() {
        val list1 = UnifiedWatchlistSummary(
            id = "wl_trakt",
            cleanName = "Sci-Fi Queue",
            rawName = "Sci-Fi Queue",
            itemCount = 5,
            source = "trakt",
            isDeletable = true
        )
        val list2 = UnifiedWatchlistSummary(
            id = "vsee_list_42",
            cleanName = "Friday Movies",
            rawName = "Friday Movies",
            itemCount = 4,
            source = "vseebox",
            isVseeBoxList = true,
            isDeletable = true
        )
        val existingCombined = UnifiedWatchlistSummary(
            id = "combined_existing",
            cleanName = "All Favorites",
            rawName = "All Favorites",
            itemCount = 8,
            source = CombinedWatchlistDefinition.SOURCE_COMBINED,
            isDeletable = true,
            isCombined = true,
            memberListIds = listOf("wl_trakt", "vsee_list_42"),
            defaultSourceListId = "wl_trakt"
        )
        val state = EmberUiState(
            unifiedWatchlists = listOf(list1, list2, existingCombined),
            manageListsInitialTab = "manage"
        )

        var savedExistingId: String? = "unset"
        var savedName = ""
        var savedMembers = emptyList<String>()
        var savedDefault = ""
        var savedShowOnHome = true
        var deletedId = ""
        var deletedExportFirst = false

        composeRule.setContent {
            VSeeTrakrTheme {
                ManageListsOverlay(
                    state = state,
                    onClose = {},
                    onCreateList = {},
                    onExportWatchlist = { _, _ -> },
                    onDeleteWatchlist = { id, exportFirst, _ ->
                        deletedId = id
                        deletedExportFirst = exportFirst
                    },
                    onPreviewTrakt = {},
                    onPreviewVseeBox = {},
                    onPreviewRawText = { _, _, _ -> },
                    onCommitImport = { _, _, _ -> },
                    onClearImportPreview = {},
                    onSaveCombinedWatchlist = { existingId, name, members, defaultSource, showOnHome ->
                        savedExistingId = existingId
                        savedName = name
                        savedMembers = members
                        savedDefault = defaultSource
                        savedShowOnHome = showOnHome
                    }
                )
            }
        }

        // Open Combine Watchlists builder dialog
        composeRule.onNodeWithTag("manage_lists_combine_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("combine_watchlists_dialog").assertIsDisplayed()

        // Already-combined watchlist must NEVER be offered for re-combining
        composeRule.onNodeWithTag("combine_member_checkbox_combined_existing").assertDoesNotExist()

        // Source origin badges must appear on member rows
        composeRule.onNodeWithTag("combine_member_source_badge_wl_trakt", useUnmergedTree = true)
            .assertTextContains("Trakt")
        composeRule.onNodeWithTag("combine_member_source_badge_vsee_list_42", useUnmergedTree = true)
            .assertTextContains("vSeeBox")

        // Save must be disabled until 2+ lists are checked AND Save As name is entered
        composeRule.onNodeWithTag("combine_save_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("combine_member_checkbox_wl_trakt").performClick()
        composeRule.onNodeWithTag("combine_save_as_input").performTextInput("Weekend Mix")
        composeRule.onNodeWithTag("combine_save_button").assertIsNotEnabled()

        // Checking second list enables Save; Default Source rows display origin badges; toggle Add to Home Screen? off
        composeRule.onNodeWithTag("combine_member_checkbox_vsee_list_42").performScrollTo().performClick()
        composeRule.onNodeWithTag("combine_default_source_vsee_list_42").performScrollTo().performClick()
        composeRule.onNodeWithTag("combine_default_source_badge_vsee_list_42", useUnmergedTree = true)
            .assertTextContains("vSeeBox")
        composeRule.onNodeWithTag("combine_add_to_home_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("combine_save_button").assertIsEnabled().performClick()

        assertNull(savedExistingId)
        assertEquals("Weekend Mix", savedName)
        assertEquals(listOf("wl_trakt", "vsee_list_42"), savedMembers)
        assertEquals("vsee_list_42", savedDefault)
        assertFalse(savedShowOnHome)

        // Combined watchlist row shows badge, Edit button, and triggers safe-delete export prompt
        composeRule.onNodeWithTag("manage_list_combined_badge_combined_existing").assertIsDisplayed()
        composeRule.onNodeWithTag("manage_list_edit_combined_existing").assertIsDisplayed()
        composeRule.onNodeWithTag("manage_list_delete_combined_existing").performClick()

        composeRule.onNodeWithTag("delete_watchlist_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_prompt_text")
            .assertTextContains("Would you like to export this list first?")
        composeRule.onNodeWithTag("delete_combined_safe_note").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_export_and_delete").performClick()

        assertEquals("combined_existing", deletedId)
        assertTrue(deletedExportFirst)
    }

    @Test
    fun startupDefaultsToContinueWatchingAndExitResetPersistsShowsDefaultFiltersAndContinueWatching() = runBlocking {
        // Home initial rail defaults to Continue Watching in Shows mode when no override is set
        val showsRails = listOf(
            "continue_watching",
            HomeRailConfigItem.BUILTIN_TOP_RATED_TV,
            "trakt_watchlist"
        )
        assertEquals(
            "continue_watching",
            resolveInitialHomeRailKey(
                railTabKeys = showsRails,
                lastViewedRailId = "",
                isMoviesMode = false
            )
        )
        // Movies mode skips Continue Watching and selects the first eligible Home watchlist
        assertEquals(
            HomeRailConfigItem.BUILTIN_TOP_RATED_TV,
            resolveInitialHomeRailKey(
                railTabKeys = showsRails,
                lastViewedRailId = "continue_watching",
                isMoviesMode = true
            )
        )

        // Exit dialog clean startup reset persists Shows + saved default filter services + Continue Watching
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        prefs.saveDefaultFilter(
            EmberFilters(
                type = "show",
                services = listOf("Apple TV+", "Max"),
                hideCam = true
            )
        )
        // Simulate user switching to Movies, a different Home rail, and transient Netflix filter before exiting
        prefs.setActiveMediaType(MediaType.MOVIE)
        prefs.setLastViewedHomeRailId("trakt_watchlist")
        prefs.setGlobalStreamingServices(listOf("Netflix"))

        prefs.persistCleanStartupResetForExit()

        assertEquals(MediaType.SHOW, prefs.getActiveMediaType())
        assertEquals("continue_watching", prefs.getLastViewedHomeRailId())
        assertEquals(listOf("Apple", "Max"), prefs.getGlobalStreamingServices())
        assertTrue(prefs.hasPendingCleanStartupReset())
        assertTrue(prefs.consumePendingCleanStartupReset())
        assertFalse(prefs.consumePendingCleanStartupReset())
    }

    @Test
    fun quickWatchlistActionTogglesDirectlyWhenSingleListExistsAndOpensPickerWhenMultipleExist() {
        val seasonalBuiltIn = UnifiedWatchlistSummary(
            id = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
            cleanName = "Seasonal Picks",
            rawName = "Seasonal Picks",
            itemCount = 12,
            source = SyncedWatchlistEntity.SOURCE_SEASONAL
        )
        val singleUserList = UnifiedWatchlistSummary(
            id = "trakt_watchlist",
            cleanName = "Watchlist",
            rawName = "Watchlist",
            itemCount = 3,
            source = "trakt"
        )
        val secondUserList = UnifiedWatchlistSummary(
            id = "combined_weekend",
            cleanName = "Weekend Mix",
            rawName = "Weekend Mix",
            itemCount = 6,
            source = CombinedWatchlistDefinition.SOURCE_COMBINED,
            isCombined = true,
            memberListIds = listOf("trakt_watchlist", "local_1"),
            defaultSourceListId = "trakt_watchlist"
        )

        // Built-in Seasonal Picks does not count as a second user watchlist -> direct single-list toggle
        val singleAction = resolveQuickWatchlistAction(listOf(seasonalBuiltIn, singleUserList))
        assertTrue(singleAction is QuickWatchlistAction.ToggleSingle)
        assertEquals("trakt_watchlist", (singleAction as QuickWatchlistAction.ToggleSingle).watchlist.id)

        // 2+ user watchlists -> open multi-list picker
        val multiAction = resolveQuickWatchlistAction(listOf(singleUserList, secondUserList))
        assertTrue(multiAction is QuickWatchlistAction.OpenPicker)

        // Verify EmberTitleOverlay skips picker modal when only 1 user watchlist exists
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024
        )
        val toggledIds = mutableListOf<String>()
        val singleState = EmberUiState(
            unifiedWatchlists = listOf(seasonalBuiltIn, singleUserList),
            activeCard = movieCard
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = singleState,
                    onClose = {},
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onOpenEpisodeDetail = { _, _, _ -> },
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleUnifiedWatchlist = { wlId, _ -> toggledIds.add(wlId) }
                )
            }
        }

        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed().performClick()
        assertEquals(listOf("trakt_watchlist"), toggledIds)
        composeRule.onNodeWithTag("watchlists_selector_modal").assertDoesNotExist()
    }

    @Test
    fun titleOverlayOpensWatchlistPickerWithCombinedBadgeWhenMultipleWatchlistsExist() {
        val list1 = UnifiedWatchlistSummary(
            id = "trakt_watchlist",
            cleanName = "Watchlist",
            rawName = "Watchlist",
            itemCount = 3,
            source = "trakt"
        )
        val combinedList = UnifiedWatchlistSummary(
            id = "combined_weekend",
            cleanName = "Weekend Mix",
            rawName = "Weekend Mix",
            itemCount = 6,
            source = CombinedWatchlistDefinition.SOURCE_COMBINED,
            isCombined = true,
            memberListIds = listOf("trakt_watchlist", "local_1"),
            defaultSourceListId = "trakt_watchlist"
        )
        val movieCard = EmberCard(
            key = "movie/693134",
            type = "movie",
            title = "Dune: Part Two",
            year = 2024
        )
        val toggledIds = mutableListOf<String>()
        val multiState = EmberUiState(
            unifiedWatchlists = listOf(list1, combinedList),
            activeCard = movieCard
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = multiState,
                    onClose = {},
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onOpenEpisodeDetail = { _, _, _ -> },
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleUnifiedWatchlist = { wlId, _ -> toggledIds.add(wlId) }
                )
            }
        }

        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("watchlists_selector_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_modal_combined_badge_combined_weekend", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Combined")

        composeRule.onNodeWithTag("watchlist_modal_item_trakt_watchlist").performClick()
        composeRule.onNodeWithTag("watchlist_modal_item_combined_weekend").performClick()
        assertEquals(listOf("trakt_watchlist", "combined_weekend"), toggledIds)
    }

    @Test
    fun focusOutlineGuardsTinyAndZeroBoundsWithoutCrashing() {
        composeRule.setContent {
            VSeeTrakrTheme {
                Column {
                    Box(
                        modifier = Modifier
                            .size(0.dp)
                            .tvFocusBorderOverlay(focused = true, shape = CircleShape)
                            .testTag("zero_size_focus_box")
                    )
                    Box(
                        modifier = Modifier
                            .size(1.dp)
                            .tvFocusBorderOverlay(focused = true, shape = CircleShape)
                            .testTag("tiny_size_focus_box")
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
                            .testTag("normal_circle_focus_box")
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("normal_circle_focus_box").assertIsDisplayed()
    }
}
