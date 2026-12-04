package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.remote.ExportedWatchlistPayload
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.LocalImportServerState
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ImportedWatchlistCandidate
import com.example.data.repository.WatchlistImportPreview
import com.example.data.repository.WatchlistImportSource
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchList
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberListsScreen
import com.example.ember.ui.EmberWatchlistsScreen
import com.example.ember.ui.ManageListsOverlay
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class ManageListsAndHomeRailsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `WatchlistNameSanitizer strips source prefixes and VIP tags cleanly`() {
        assertEquals("Sci-Fi Favorites", WatchlistNameSanitizer.clean("Trakt: Sci-Fi Favorites ★VIP"))
        assertEquals("Weekend Picks", WatchlistNameSanitizer.clean("Watch on vSeeBox: Weekend Picks"))
        assertEquals("Top Thrillers", WatchlistNameSanitizer.clean("[IMDb] Top Thrillers (IMDb)"))
        assertEquals("Watchlist", WatchlistNameSanitizer.clean("Trakt Watchlist"))
        assertEquals("Family Night", WatchlistNameSanitizer.clean("vSeeBox - Family Night [VSEEBOX]"))
    }

    @Test
    fun `Unified Watchlists merges lists without source tabs or Pin to Home and shows Manage Lists and Sync Now side-by-side`() {
        var manageClicked = false
        var syncClicked = false
        val unified = listOf(
            UnifiedWatchlistSummary(
                id = "wl_trakt_1",
                cleanName = WatchlistNameSanitizer.clean("Trakt: Sci-Fi Favorites ★VIP"),
                rawName = "Trakt: Sci-Fi Favorites ★VIP",
                itemCount = 2,
                source = SyncedWatchlistEntity.SOURCE_TRAKT_VIP
            ),
            UnifiedWatchlistSummary(
                id = "vsee_list_42",
                cleanName = WatchlistNameSanitizer.clean("Watch on vSeeBox: Action Night"),
                rawName = "Watch on vSeeBox: Action Night",
                itemCount = 1,
                source = SyncedWatchlistEntity.SOURCE_VSEEBOX,
                isVseeBoxList = true,
                vseeListId = 42
            )
        )
        val cards = listOf(
            EmberCard(
                key = "show/1399",
                type = "show",
                title = "Andor",
                year = 2022,
                imdb = 8.4,
                poster = "/59SVNwLfoMnZPPB6ukW6dlPxAdI.jpg"
            ),
            EmberCard(
                key = "movie/999",
                type = "movie",
                title = "Bootleg Movie (CAM)",
                year = 2026,
                isCam = true
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberWatchlistsScreen(
                    state = EmberUiState(
                        unifiedWatchlists = unified,
                        selectedUnifiedWatchlistId = "wl_trakt_1",
                        selectedUnifiedWatchlistCards = cards,
                        vseeLists = listOf(EmberWatchList(id = 42, name = "Watch on vSeeBox: Action Night"))
                    ),
                    onOpenVseeSignIn = {},
                    onSelectList = {},
                    onCreateList = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onOpenManageLists = { manageClicked = true },
                    onSyncCloudNow = { syncClicked = true }
                )
            }
        }

        // Source switcher tabs and Pin to Home chip must NOT exist
        composeRule.onNodeWithTag("watchlists_tab_synced").assertDoesNotExist()
        composeRule.onNodeWithTag("watchlists_tab_vseebox").assertDoesNotExist()
        composeRule.onNodeWithTag("pin_watchlist_home_chip").assertDoesNotExist()

        // Side-by-side Manage Lists & Sync Now buttons exist and work
        composeRule.onNodeWithTag("watchlists_manage_lists_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("watchlists_sync_now_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(manageClicked)
        assertTrue(syncClicked)

        // Both merged lists appear with clean stripped names
        composeRule.onNodeWithText("Sci-Fi Favorites (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Action Night (1)").assertIsDisplayed()

        // Home-aligned compact filters (including Hide CAM) work on Unified Watchlists
        composeRule.onNodeWithTag("poster_card_movie/999").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_slider_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_hide_cam").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/999").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_show/1399").assertIsDisplayed()
    }

    @Test
    fun `ManageListsOverlay supports Add, Import to Existing or New, Export, and Delete confirmation prompt`() {
        var createdName: String? = null
        var exportedCall: Pair<String, String>? = null
        var deletedCall: Triple<String, Boolean, String>? = null
        var committedImport: Pair<String?, String?>? = null

        val sampleLists = listOf(
            UnifiedWatchlistSummary(
                id = "wl_local_1",
                cleanName = "Friday Thrillers",
                rawName = "Friday Thrillers",
                itemCount = 5,
                source = SyncedWatchlistEntity.SOURCE_LOCAL
            )
        )
        val samplePreview = WatchlistImportPreview(
            source = WatchlistImportSource.IMDB_CSV,
            suggestedListName = "IMDb Import",
            totalParsed = 1,
            uniqueItems = listOf(
                ImportedWatchlistCandidate(
                    mediaKey = "movie_603",
                    mediaType = "movie",
                    title = "The Matrix",
                    year = 1999,
                    tmdbId = 603,
                    imdbId = "tt0133093"
                )
            ),
            duplicateCount = 0,
            watchedCount = 0,
            resolvedCount = 1
        )

        var uiState by mutableStateOf(
            EmberUiState(
                showManageListsOverlay = true,
                manageListsInitialTab = "manage",
                unifiedWatchlists = sampleLists,
                importServerState = LocalImportServerState(
                    isRunning = true,
                    port = 8080,
                    url = "http://192.168.1.50:8080",
                    pin = "4321"
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                ManageListsOverlay(
                    state = uiState,
                    onClose = {},
                    onCreateList = { createdName = it },
                    onExportWatchlist = { id, fmt -> exportedCall = id to fmt },
                    onDeleteWatchlist = { id, exportFirst, fmt -> deletedCall = Triple(id, exportFirst, fmt) },
                    onPreviewTrakt = {},
                    onPreviewVseeBox = {},
                    onPreviewRawText = { _, _, _ -> uiState = uiState.copy(importPreview = samplePreview) },
                    onCommitImport = { targetId, newName, _ -> committedImport = targetId to newName },
                    onClearImportPreview = { uiState = uiState.copy(importPreview = null) }
                )
            }
        }

        // 1. Delete flow MUST show "Would you like to export this list first?" with 3 buttons
        composeRule.onNodeWithTag("manage_list_delete_wl_local_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Would you like to export this list first?").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_export_and_delete").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_without_export").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_cancel").assertIsDisplayed()

        // Cancel closes dialog without deleting
        composeRule.onNodeWithTag("delete_confirm_cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(null, deletedCall)

        // Export & Delete triggers delete with exportFirst = true
        composeRule.onNodeWithTag("manage_list_delete_wl_local_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_confirm_export_and_delete").performClick()
        composeRule.waitForIdle()
        assertEquals(Triple("wl_local_1", true, "json"), deletedCall)

        // 2. Add New List tab
        composeRule.onNodeWithTag("manage_lists_tab_add").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manage_lists_new_name_input").performTextInput("Cozy Mysteries")
        composeRule.onNodeWithTag("manage_lists_create_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Cozy Mysteries", createdName)

        // 3. Export tab
        composeRule.onNodeWithTag("manage_lists_tab_export").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_format_csv").performClick()
        composeRule.onNodeWithTag("manage_lists_export_trigger").performClick()
        composeRule.waitForIdle()
        assertEquals("wl_local_1" to "csv", exportedCall)

        // 4. Import tab: Add to existing watchlist option
        uiState = uiState.copy(importPreview = samplePreview)
        composeRule.onNodeWithTag("manage_lists_tab_import").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_dest_existing").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_confirm_commit_button").performClick()
        composeRule.waitForIdle()
        assertEquals("wl_local_1" to null, committedImport)
    }

    @Test
    fun `LocalImportHttpServer serves PIN-protected export download at GET export`() {
        val server = LocalImportHttpServer(
            requestedPort = 0,
            pinGenerator = { "7788" },
            onPayloadReceived = {}
        )
        val started = server.start()
        try {
            assertTrue(started.isRunning)
            val port = server.boundPort()
            server.setExportPayload(
                ExportedWatchlistPayload(
                    watchlistId = "wl_1",
                    watchlistName = "Sci-Fi",
                    fileName = "sci_fi.csv",
                    contentType = "text/csv; charset=utf-8",
                    content = "Title,Type,Year\nAndor,show,2022\n",
                    format = "csv"
                )
            )

            // Wrong PIN returns 403
            val badConn = (URL("http://127.0.0.1:$port/export?pin=0000").openConnection() as HttpURLConnection)
            assertEquals(403, badConn.responseCode)
            badConn.disconnect()

            // Correct PIN returns 200 with CSV attachment
            val goodConn = (URL("http://127.0.0.1:$port/export?pin=7788").openConnection() as HttpURLConnection)
            assertEquals(200, goodConn.responseCode)
            val body = goodConn.inputStream.bufferedReader().readText()
            assertTrue(body.contains("Andor,show,2022"))
            assertTrue(goodConn.getHeaderField("Content-Disposition").orEmpty().contains("sci_fi.csv"))
            goodConn.disconnect()
        } finally {
            server.stop()
        }
    }

    @Test
    fun `Home Rails shows Manage Lists, built-in Seasonal Picks & Hallmark rails, and supports repeated Up-Down reordering`() {
        var manageOpened = false
        var openedBuiltinId: String? = null
        var rails by mutableStateOf(
            listOf(
                HomeRailConfigItem(
                    railId = "wl_a",
                    name = "List A",
                    source = "local",
                    sourceLabel = "LOCAL LIST",
                    itemCount = 3,
                    isEnabled = true,
                    sortOrder = 0
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                    name = "Seasonal Picks",
                    source = "curated",
                    sourceLabel = "CURATED",
                    itemCount = 12,
                    isEnabled = true,
                    sortOrder = 1,
                    isBuiltinCurated = true
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_HALLMARK,
                    name = "Hallmark",
                    source = "curated",
                    sourceLabel = "CURATED",
                    itemCount = 15,
                    isEnabled = true,
                    sortOrder = 2,
                    isBuiltinCurated = true
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(homeRailConfigs = rails),
                    selectedSection = "home_rails",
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
                    onMoveHomeWatchlistRail = { id, moveUp ->
                        val mutable = rails.toMutableList()
                        val idx = mutable.indexOfFirst { it.railId == id }
                        val target = if (moveUp) idx - 1 else idx + 1
                        if (idx >= 0 && target in mutable.indices) {
                            val item = mutable.removeAt(idx)
                            mutable.add(target, item)
                            rails = mutable.mapIndexed { i, r -> r.copy(sortOrder = i) }
                        }
                    },
                    onOpenImportOverlay = {},
                    onOpenManageLists = { manageOpened = true },
                    onOpenBuiltinRail = { openedBuiltinId = it },
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }

        // "Manage Lists" replaces "Import Lists"
        composeRule.onNodeWithTag("home_rails_import_button").assertDoesNotExist()
        composeRule.onNodeWithTag("home_rails_manage_lists_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(manageOpened)

        // Built-in Seasonal Picks & Hallmark rails are visible and openable
        composeRule.onNodeWithTag("home_rail_config_row_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}").assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_config_row_${HomeRailConfigItem.BUILTIN_HALLMARK}").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_open_${HomeRailConfigItem.BUILTIN_HALLMARK}").performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_HALLMARK, openedBuiltinId)

        // Pressing Move Up twice on Hallmark moves it cleanly to index 0 (below Continue Watching)
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_HALLMARK}").performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_HALLMARK, rails[1].railId)

        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_HALLMARK}").performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_HALLMARK, rails[0].railId)
    }

    @Test
    fun `Home Rails disabling a rail moves it to bottom and moves D-pad focus to top enabled rail while Up-Down keeps focus`() {
        var rails by mutableStateOf(
            listOf(
                HomeRailConfigItem(
                    railId = "wl_top",
                    name = "Top Watchlist",
                    source = "local",
                    sourceLabel = "LOCAL LIST",
                    itemCount = 5,
                    isEnabled = true,
                    sortOrder = 0
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                    name = "Seasonal Picks",
                    source = "curated",
                    sourceLabel = "CURATED",
                    itemCount = 12,
                    isEnabled = true,
                    sortOrder = 1,
                    isBuiltinCurated = true
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_HALLMARK,
                    name = "Hallmark",
                    source = "curated",
                    sourceLabel = "CURATED",
                    itemCount = 15,
                    isEnabled = true,
                    sortOrder = 2,
                    isBuiltinCurated = true
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberListsScreen(
                    state = EmberUiState(homeRailConfigs = rails),
                    selectedSection = "home_rails",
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
                    onToggleWatchlistOnHome = { id, enabled ->
                        val updatedEnabled = rails.filter { it.isEnabled }.toMutableList()
                        val updatedDisabled = rails.filter { !it.isEnabled }.toMutableList()
                        if (!enabled) {
                            val removed = updatedEnabled.firstOrNull { it.railId == id }
                            if (removed != null) {
                                updatedEnabled.removeAll { it.railId == id }
                                updatedDisabled.add(removed.copy(isEnabled = false))
                            }
                        } else {
                            val removed = updatedDisabled.firstOrNull { it.railId == id }
                            if (removed != null) {
                                updatedDisabled.removeAll { it.railId == id }
                                updatedEnabled.add(removed.copy(isEnabled = true))
                            }
                        }
                        rails = (updatedEnabled + updatedDisabled).mapIndexed { i, r -> r.copy(sortOrder = i) }
                    },
                    onMoveHomeWatchlistRail = { id, moveUp ->
                        val enabledList = rails.filter { it.isEnabled }.toMutableList()
                        val disabledList = rails.filter { !it.isEnabled }
                        val idx = enabledList.indexOfFirst { it.railId == id }
                        val target = if (moveUp) idx - 1 else idx + 1
                        if (idx >= 0 && target in enabledList.indices) {
                            val item = enabledList.removeAt(idx)
                            enabledList.add(target, item)
                            rails = (enabledList + disabledList).mapIndexed { i, r -> r.copy(sortOrder = i) }
                        }
                    },
                    onOpenImportOverlay = {},
                    onOpenManageLists = {},
                    onOpenBuiltinRail = {},
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Focus Move Up on Seasonal Picks and move it to index 0 -> focus stays cleanly on that Move Up button
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}").performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS, rails.first().railId)
        composeRule.onNodeWithTag("rail_move_up_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}").assertIsFocused()

        // 2. Toggle Hallmark OFF -> moves to bottom disabled section AND automatically moves D-pad focus to the first (top) enabled rail
        composeRule.onNodeWithTag("rail_toggle_${HomeRailConfigItem.BUILTIN_HALLMARK}").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rail_toggle_${HomeRailConfigItem.BUILTIN_HALLMARK}").performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_HALLMARK, rails.last().railId)
        assertTrue("Disabled rail should be marked isEnabled=false", !rails.last().isEnabled)
        composeRule.onNodeWithTag("rail_toggle_${HomeRailConfigItem.BUILTIN_SEASONAL_PICKS}").assertIsFocused()
    }

    @Test
    fun `Home screen Seasonal Picks & Hallmark rails expose Search & Filter entry into full Discover filtering`() {
        var openedRailId: String? = null
        val hallmarkRail = EmberHomeWatchlistRail(
            watchlistId = HomeRailConfigItem.BUILTIN_HALLMARK,
            name = "Hallmark",
            source = "curated",
            isBuiltinCurated = true,
            items = listOf(
                EmberCard(key = "movie/701", type = "movie", title = "Autumn in Vermont", year = 2025, imdb = 7.2)
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(homeWatchlistRails = listOf(hallmarkRail)),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenBuiltinRail = { openedRailId = it }
                )
            }
        }

        composeRule.onNodeWithTag("home_rail_open_${HomeRailConfigItem.BUILTIN_HALLMARK}")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(HomeRailConfigItem.BUILTIN_HALLMARK, openedRailId)
    }

    @Test
    fun `EmberDiscoverScreen browses Seasonal Picks with full Search and Hide CAM filter`() {
        val goodHoliday = CuratedDiscoverItem(
            card = EmberCard(key = "movie/801", type = "movie", title = "Elf", year = 2003, imdb = 7.1),
            overview = "Holiday classic."
        )
        val camHoliday = CuratedDiscoverItem(
            card = EmberCard(key = "movie/802", type = "movie", title = "Holiday Heist (CAM)", year = 2026, isCam = true),
            overview = "Cam recording.",
            isCam = true
        )
        var state by mutableStateOf(
            EmberUiState(
                currentScreen = EmberScreen.Discover,
                discoverMediaType = "all",
                discoverCategory = DiscoverCategory.SEASONAL_PICKS,
                discoverFilters = EmberFilters(type = null, hideCam = false),
                discoverItems = listOf(goodHoliday, camHoliday)
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = state,
                    onSelectCategory = { _, _ -> },
                    onQueryChange = { q -> state = state.copy(discoverQuery = q) },
                    onUpdateFilters = { t -> state = state.copy(discoverFilters = t(state.discoverFilters)) },
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.onAllNodesWithText("Seasonal Picks").onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_movie/802").assertIsDisplayed()

        // Toggle Hide CAM in Advanced Filters
        composeRule.onNodeWithTag("filter_slider_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_hide_cam").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/802").assertDoesNotExist()
        composeRule.onNodeWithTag("poster_card_movie/801").assertIsDisplayed()
    }
}
