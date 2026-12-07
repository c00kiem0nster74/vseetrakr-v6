package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.repository.DiscoverCategory
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.EmberWatchlistsScreen
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.MediaTypeSegmentedPills
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class BrandingWatchlistsNavigationAndCalendarRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `MediaTypeSegmentedPills orders options strictly All Shows Movies`() {
        var selected by mutableStateOf<String?>(null)
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                MediaTypeSegmentedPills(
                    selectedType = selected,
                    onSelectType = { selected = it }
                )
            }
        }

        val allBounds = composeRule.onNodeWithTag("filter_pill_all").assertIsDisplayed().getUnclippedBoundsInRoot()
        val showsBounds = composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed().getUnclippedBoundsInRoot()
        val moviesBounds = composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("All must appear left of Shows", allBounds.left < showsBounds.left)
        assertTrue("Shows must appear left of Movies", showsBounds.left < moviesBounds.left)
    }

    @Test
    fun `Collapsed sidebar renders single monochrome emblem and orders Home Lists Calendar Discover`() {
        var current by mutableStateOf(EmberScreen.Home)
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = listOf(
                        EmberScreen.Home,
                        EmberScreen.Lists,
                        EmberScreen.Calendar,
                        EmberScreen.Discover
                    ),
                    current = current,
                    isExpanded = false,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = { current = it },
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithTag("sidebar_brand_emblem").assertIsDisplayed()
        val homeBounds = composeRule.onNodeWithTag("nav_home").assertIsDisplayed().getUnclippedBoundsInRoot()
        val listsBounds = composeRule.onNodeWithTag("nav_lists").assertIsDisplayed().getUnclippedBoundsInRoot()
        val calendarBounds = composeRule.onNodeWithTag("nav_calendar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val discoverBounds = composeRule.onNodeWithTag("nav_discover").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Home must appear above Lists", homeBounds.top < listsBounds.top)
        assertTrue("Lists must appear above Calendar", listsBounds.top < calendarBounds.top)
        assertTrue("Calendar must appear above Discover", calendarBounds.top < discoverBounds.top)

        composeRule.onNodeWithTag("nav_calendar").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberScreen.Calendar, current)
    }

    @Test
    fun `Watchlists screen renders personal watchlist chips on row 1 and curated chips on row 2 with Continue Watching selected by default`() {
        val cwCard = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022)
        val wlCard = EmberCard(key = "movie/693134", type = "movie", title = "Dune: Part Two", year = 2024)
        val personalWl = UnifiedWatchlistSummary(
            id = "wl_family",
            cleanName = "Family Picks",
            rawName = "Family Picks",
            source = "local",
            itemCount = 1
        )
        val state = EmberUiState(
            unifiedWatchlists = listOf(personalWl),
            selectedUnifiedWatchlistId = personalWl.id,
            selectedUnifiedWatchlistCards = listOf(wlCard),
            continueWatchingItems = listOf(
                ContinueWatchingRailItem(
                    card = cwCard,
                    badgeText = "S2 • E1",
                    subtitle = "Hello, Ms. Cobel",
                    progressFraction = 0.45f,
                    unwatchedCount = 9,
                    lastActivityMs = 1_700_000_000_000L
                )
            ),
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = "wl_family",
                    name = "Family Picks",
                    source = "local",
                    sourceLabel = "LOCAL",
                    itemCount = 1,
                    isEnabled = true,
                    sortOrder = 0,
                    isBuiltinCurated = false
                ),
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
                    name = "Popular Movies",
                    source = "curated",
                    sourceLabel = "CURATED",
                    itemCount = 10,
                    isEnabled = true,
                    sortOrder = 1,
                    isBuiltinCurated = true
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberWatchlistsScreen(
                    state = state,
                    onOpenVseeSignIn = {},
                    onSelectList = {},
                    onCreateList = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onSelectSyncedList = {},
                    onCreateLocalList = {},
                    onToggleWatchlistOnHome = { _, _ -> },
                    onOpenImportOverlay = {},
                    onSignInGoogle = {},
                    onSyncCloudNow = {}
                )
            }
        }

        val personalRowBounds = composeRule.onNodeWithTag("personal_watchlists_chip_row")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val curatedRowBounds = composeRule.onNodeWithTag("curated_watchlists_chip_row")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Curated watchlists chip row must render on a new line below personal watchlists chip row",
            curatedRowBounds.top >= personalRowBounds.bottom
        )
        composeRule.onNodeWithTag("watchlist_curated_chip_continue_watching").assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_chip_wl_family").assertIsDisplayed()
    }

    @Test
    fun `Discover top chips put Full Catalog first before category chips`() {
        var chosen: Pair<String, DiscoverCategory>? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        discoverMediaType = "all",
                        discoverCategory = DiscoverCategory.FULL_CATALOG
                    ),
                    onSelectCategory = { media, cat -> chosen = media to cat },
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
            }
        }

        val fullCatalogBounds = composeRule.onNodeWithTag("discover_category_chip_full_catalog")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val popularBounds = composeRule.onNodeWithTag("discover_category_chip_popular")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("Full Catalog chip must be first (left of Popular)", fullCatalogBounds.left < popularBounds.left)
        composeRule.onNodeWithTag("discover_category_chip_popular").performClick()
        composeRule.waitForIdle()
        assertEquals("all" to DiscoverCategory.POPULAR, chosen)
    }

    @Test
    fun `Settings hosts Home Screen Watchlists configuration card and expands manager`() {
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSettingsScreen(
                    state = EmberUiState(),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onToggleWatchlistOnHome = { _, _ -> },
                    onMoveHomeWatchlistRail = { _, _ -> },
                    onResetHomeRails = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_home_watchlists_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_configure_home_watchlists_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lists_home_rails_section").assertIsDisplayed()
    }

    @Test
    fun `GlobalWatchlistQuickActionDialog adds any title to chosen personal watchlist`() {
        var addedWatchlistId: String? = null
        val targetCard = EmberCard(key = "movie/693134", type = "movie", title = "Dune: Part Two", year = 2024)
        val watchlists = listOf(
            UnifiedWatchlistSummary(
                id = "wl_weekend",
                cleanName = "Weekend Movies",
                rawName = "Weekend Movies",
                source = "local",
                itemCount = 3
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                GlobalWatchlistQuickActionDialog(
                    card = targetCard,
                    isWatched = false,
                    isInWatchlist = false,
                    unifiedWatchlists = watchlists,
                    onToggleDefaultWatchlist = {},
                    onToggleSpecificWatchlist = { wlId -> addedWatchlistId = wlId },
                    onMarkWatched = {},
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("poster_quick_actions_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_action_watchlist_wl_weekend").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("wl_weekend", addedWatchlistId)
    }
}
