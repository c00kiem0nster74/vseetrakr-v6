package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.resolvePostLongPressFocusIndex
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberHomeRailsManagerSection
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.orderHomeRailKeysForMediaType
import com.example.ember.ui.resolveInitialHomeRailKey
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class StartupFocusSettingsCalendarRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun startupDefaultsAndExitDialogResetPreserveCustomDefaultWhileBootingContinueWatching() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        // Default startup watchlist falls back to Continue Watching when unset
        assertEquals("", prefs.getDefaultStartupWatchlistId())
        val railKeys = listOf(
            "continue_watching",
            HomeRailConfigItem.BUILTIN_TOP_RATED_TV,
            "trakt_watchlist"
        )
        assertEquals(
            "continue_watching",
            resolveInitialHomeRailKey(
                railTabKeys = railKeys,
                lastViewedRailId = "",
                isMoviesMode = false,
                defaultStartupWatchlistId = "",
                forceContinueWatching = false
            )
        )

        // Configuring a custom default startup watchlist opens that watchlist on normal cold start
        prefs.setDefaultStartupWatchlistId("trakt_watchlist")
        assertEquals("trakt_watchlist", prefs.getDefaultStartupWatchlistId())
        assertEquals(
            "trakt_watchlist",
            resolveInitialHomeRailKey(
                railTabKeys = railKeys,
                lastViewedRailId = "",
                isMoviesMode = false,
                defaultStartupWatchlistId = prefs.getDefaultStartupWatchlistId(),
                forceContinueWatching = false
            )
        )

        // Exit dialog reset persists Shows + default filters + Continue Watching without erasing saved default preference
        prefs.saveDefaultFilter(EmberFilters(type = "show", services = listOf("Netflix"), hideCam = true))
        prefs.setActiveMediaType(MediaType.MOVIE)
        prefs.setGlobalStreamingServices(listOf("Max"))
        prefs.persistCleanStartupResetForExit()

        assertEquals(MediaType.SHOW, prefs.getActiveMediaType())
        assertEquals("continue_watching", prefs.getLastViewedHomeRailId())
        assertEquals(listOf("Netflix"), prefs.getGlobalStreamingServices())
        assertTrue(prefs.hasPendingCleanStartupReset())
        assertEquals("trakt_watchlist", prefs.getDefaultStartupWatchlistId())
        assertEquals(
            "continue_watching",
            resolveInitialHomeRailKey(
                railTabKeys = railKeys,
                lastViewedRailId = "continue_watching",
                isMoviesMode = false,
                defaultStartupWatchlistId = prefs.getDefaultStartupWatchlistId(),
                forceContinueWatching = true
            )
        )
    }

    @Test
    fun postLongPressFocusResolutionRetainsExactMovesNextOrPrecedingAndFallsBackWhenEmpty() {
        val visible = listOf("item_a", "item_b", "item_c")

        // Exact match when item remains visible
        assertEquals(1, resolvePostLongPressFocusIndex(visible, "item_b", previousIndex = 1))

        // Next visible item when middle item is hidden/removed
        val afterMiddleRemoved = listOf("item_a", "item_c")
        assertEquals(1, resolvePostLongPressFocusIndex(afterMiddleRemoved, "item_b", previousIndex = 1))

        // Nearest preceding item when last item is hidden/removed
        val afterLastRemoved = listOf("item_a", "item_b")
        assertEquals(1, resolvePostLongPressFocusIndex(afterLastRemoved, "item_c", previousIndex = 2))

        // Fallback (-1) when list becomes empty
        assertEquals(-1, resolvePostLongPressFocusIndex(emptyList(), "item_a", previousIndex = 0))
    }

    @Test
    fun homeRailsExcludeRecommendedRetainFocusOnMoveAndAllowDefaultWatchlistSelection() {
        assertFalse(HomeRailConfigItem.isHomeEligibleRailId(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU))
        assertFalse(HomeRailConfigItem.CURATED_11_SPECS.any { it.railId == HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU })
        assertFalse(
            orderHomeRailKeysForMediaType(
                listOf("continue_watching", HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU, HomeRailConfigItem.BUILTIN_TOP_RATED_TV),
                mediaType = "movie"
            ).contains(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU)
        )

        var configs by mutableStateOf(
            listOf(
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                    name = "Recommended",
                    source = "builtin",
                    sourceLabel = "CURATED",
                    itemCount = 12,
                    isEnabled = true,
                    sortOrder = 0,
                    isBuiltinCurated = true
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_TOP_RATED_TV,
                    name = "Top Rated TV",
                    source = "builtin",
                    sourceLabel = "CURATED",
                    itemCount = 12,
                    isEnabled = true,
                    sortOrder = 1,
                    isBuiltinCurated = true
                ),
                HomeRailConfigItem(
                    railId = "trakt_watchlist",
                    name = "My Trakt Watchlist",
                    source = "trakt",
                    sourceLabel = "TRAKT",
                    itemCount = 8,
                    isEnabled = true,
                    sortOrder = 2,
                    isBuiltinCurated = false
                )
            )
        )
        var defaultWatchlistId by mutableStateOf("")

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeRailsManagerSection(
                    state = EmberUiState(
                        homeRailConfigs = configs,
                        defaultStartupWatchlistId = defaultWatchlistId
                    ),
                    onToggleWatchlistOnHome = { _, _ -> },
                    onMoveHomeWatchlistRail = { railId, moveUp ->
                        val eligible = configs.filter { HomeRailConfigItem.isHomeEligibleRailId(it.railId) }.toMutableList()
                        val idx = eligible.indexOfFirst { it.railId == railId }
                        val target = if (moveUp) idx - 1 else idx + 1
                        if (idx >= 0 && target in eligible.indices) {
                            val moved = eligible.removeAt(idx)
                            eligible.add(target, moved)
                            configs = eligible.mapIndexed { i, item -> item.copy(sortOrder = i) }
                        }
                    },
                    onOpenManageLists = {},
                    onOpenBuiltinRail = {},
                    embeddedInSettings = true,
                    defaultStartupWatchlistId = defaultWatchlistId,
                    onSetDefaultStartupWatchlist = { chosen -> defaultWatchlistId = chosen.orEmpty() }
                )
            }
        }

        // Recommended is excluded from Home Screen Watchlists
        composeRule.onNodeWithTag("home_rail_row_${HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU}")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("home_rail_row_${HomeRailConfigItem.BUILTIN_TOP_RATED_TV}")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("home_rail_row_trakt_watchlist")
            .assertIsDisplayed()

        // Continue Watching is default initially; switching default updates badge cleanly
        composeRule.onNodeWithTag("rail_default_badge_continue_watching").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_set_default_trakt_watchlist").performClick()
        composeRule.waitForIdle()
        assertEquals("trakt_watchlist", defaultWatchlistId)
        composeRule.onNodeWithTag("rail_default_badge_trakt_watchlist").assertIsDisplayed()

        // Moving a watchlist Up in embedded Settings view keeps D-pad focus on that moved watchlist's Move Up button
        composeRule.onNodeWithTag("rail_move_up_trakt_watchlist").requestFocus()
        composeRule.onNodeWithTag("rail_move_up_trakt_watchlist").performClick()
        composeRule.waitForIdle()
        assertEquals("trakt_watchlist", configs.first().railId)
        composeRule.onNodeWithTag("rail_move_up_trakt_watchlist").assertIsFocused()
    }

    @Test
    fun quickWatchlistDialogRemovesHeatUltraAndBottomSectionShowsCountAndOpensPicker() {
        val sampleCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            genres = listOf("Drama")
        )
        var watchlistClicks = 0
        var countState by mutableStateOf(0)

        composeRule.setContent {
            VSeeTrakrTheme {
                GlobalWatchlistQuickActionDialog(
                    card = sampleCard,
                    isInWatchlist = countState > 0,
                    watchlistCount = countState,
                    isWatched = false,
                    unifiedWatchlists = listOf(
                        UnifiedWatchlistSummary(id = "wl1", cleanName = "Favorites", rawName = "Favorites", itemCount = 3, source = "local"),
                        UnifiedWatchlistSummary(id = "wl2", cleanName = "Sci-Fi", rawName = "Sci-Fi", itemCount = 5, source = "local")
                    ),
                    onToggleDefaultWatchlist = { watchlistClicks++ },
                    onToggleSpecificWatchlist = {},
                    onMarkWatched = {},
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }

        // Watch on Heat / Ultra and bottom specific-watchlist section are removed
        composeRule.onNodeWithTag("quick_action_watch_heat").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_watch_ultra").assertDoesNotExist()
        composeRule.onNodeWithText("ADD / TOGGLE IN SPECIFIC WATCHLIST").assertDoesNotExist()
        composeRule.onNodeWithTag("quick_action_specific_wl_wl1").assertDoesNotExist()

        // Shows plain "Watchlist" when on 0 watchlists and clicking invokes picker callback
        composeRule.onNodeWithTag("quick_action_primary_watchlist")
            .assertIsDisplayed()
            .assertTextContains("Watchlist")
            .performClick()
        assertEquals(1, watchlistClicks)

        // Shows "Watchlist (2)" when on 2 watchlists
        countState = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_action_primary_watchlist")
            .assertTextContains("Watchlist (2)")
    }

    @Test
    fun settingsAccountSyncGroupsTopicsAsMinimizedChipsThatExpandAndCollapseCleanly() {
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(isTraktConfigured = true),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {}
                )
            }
        }

        // All 5 account/sync topics appear as compact side-by-side minimized chips by default
        composeRule.onNodeWithTag("settings_account_sync_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_sync_chip_trakt").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_sync_chip_google").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_sync_chip_vsee").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_sync_chip_profiles").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_sync_chip_importer").assertIsDisplayed()

        // Panels are collapsed by default
        composeRule.onNodeWithTag("settings_account_sync_panel_trakt").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_account_sync_panel_google").assertDoesNotExist()

        // Clicking a chip expands its controls
        composeRule.onNodeWithTag("settings_account_sync_chip_trakt").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_account_sync_panel_trakt").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_trakt_connect_button").assertIsDisplayed()

        // Clicking another chip switches cleanly to that topic
        composeRule.onNodeWithTag("settings_account_sync_chip_vsee").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_account_sync_panel_trakt").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_account_sync_panel_vsee").assertIsDisplayed()

        // Clicking Collapse collapses back to minimized chips cleanly
        composeRule.onNodeWithTag("settings_account_sync_collapse_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_account_sync_panel_vsee").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_account_sync_chip_vsee").assertIsFocused()
    }

    @Test
    fun calendarToolbarHasCircularTodayFirstIconOnlyShowsMoviesAndExactSingleRowOrder() {
        val sampleEntry = CalendarEntry(
            id = "ep_1",
            mediaKey = "show/95396",
            title = "Severance",
            episodeTitle = "Hello, Ms. Cobel",
            airDate = "2026-05-05T02:00:00Z",
            airTimeLabel = "9:00 PM",
            mediaType = MediaType.SHOW,
            tmdbId = 95396,
            seasonNumber = 2,
            episodeNumber = 1,
            network = "Apple TV+"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        calendarWeekStartIso = "2026-05-04",
                        calendarViewMode = "grid",
                        calendarMediaType = "shows",
                        traktCalendar = listOf(sampleEntry)
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    todayOverride = LocalDate.of(2026, 5, 5)
                )
            }
        }

        // Circular icon-only Today button (no "Today" text, accessible contentDescription)
        composeRule.onNodeWithTag("calendar_today")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Today")
        composeRule.onNodeWithText("Today").assertDoesNotExist()

        // Icon-only Shows / Movies segmented toggle (no text labels, accessible contentDescriptions)
        composeRule.onNodeWithTag("calendar_media_shows")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Shows")
        composeRule.onNodeWithTag("calendar_media_movies")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Movies")
        composeRule.onNodeWithText("Shows").assertDoesNotExist()
        composeRule.onNodeWithText("Movies").assertDoesNotExist()

        // Verify strict left-to-right ordering on one row fitting within 1080p TV (1280dp)
        val orderedTags = listOf(
            "calendar_today",
            "calendar_prev_week",
            "calendar_active_range",
            "calendar_next_week",
            "calendar_media_shows",
            "calendar_media_movies",
            "calendar_view_dropdown_trigger",
            "calendar_toggle_watchlist",
            "calendar_toggle_watched",
            "calendar_toggle_premieres_finales",
            "calendar_sync_button"
        )
        val boundsList = orderedTags.map { tag ->
            tag to composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        }

        val todayBounds = boundsList.first().second
        assertEquals(32.dp.value, (todayBounds.right - todayBounds.left).value, 1.5f)
        assertEquals(32.dp.value, (todayBounds.bottom - todayBounds.top).value, 1.5f)

        for (i in 0 until boundsList.lastIndex) {
            val (leftTag, leftBounds) = boundsList[i]
            val (rightTag, rightBounds) = boundsList[i + 1]
            assertTrue(
                "Expected $leftTag (left=${leftBounds.left}) to be left of $rightTag (left=${rightBounds.left})",
                leftBounds.left < rightBounds.left
            )
            // Single row: vertical centers should align closely
            val leftCenterY = (leftBounds.top + leftBounds.bottom) / 2f
            val rightCenterY = (rightBounds.top + rightBounds.bottom) / 2f
            assertTrue(
                "Expected $leftTag and $rightTag on the same row (y diff=${kotlin.math.abs((leftCenterY - rightCenterY).value)})",
                kotlin.math.abs((leftCenterY - rightCenterY).value) < 6f
            )
        }

        // Everything fits cleanly on 1280dp TV width without horizontal overflow
        val syncRight = boundsList.last().second.right
        assertTrue("Expected entire Calendar toolbar to fit within 1280dp, got $syncRight", syncRight <= 1280.dp)
    }
}
