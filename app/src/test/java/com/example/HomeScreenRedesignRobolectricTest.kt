package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.data.local.UserProfileEntity
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.resolvePosterLine2Subtitle
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class HomeScreenRedesignRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `EmberSidebar remains strictly icon-only with V emblem, Home-Discover-Calendar-Lists order, and bottom P profile plus Settings gear`() {
        var selectedScreen: EmberScreen? = null
        var openedProfilePicker = false
        var openedSettings = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = listOf(
                        EmberScreen.Home,
                        EmberScreen.Discover,
                        EmberScreen.Calendar,
                        EmberScreen.Lists
                    ),
                    current = EmberScreen.Home,
                    isExpanded = true, // Even if true is passed, sidebar must remain icon-only
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = { selectedScreen = it },
                    onOpenSettings = { openedSettings = true },
                    activeProfile = UserProfileEntity.defaultPrimaryProfile().copy(
                        avatarInitials = "P",
                        avatarColorHex = "#8B5CF6"
                    ),
                    onOpenProfilePicker = { openedProfilePicker = true }
                )
            }
        }
        composeRule.waitForIdle()

        val sidebarBounds = composeRule.onNodeWithTag("ember_collapsible_sidebar")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(
            "Sidebar must remain compact icon-only (<= 64.dp), was ${sidebarBounds.right - sidebarBounds.left}",
            (sidebarBounds.right - sidebarBounds.left) <= 64.dp
        )

        // No expand toggle button or sidebar text labels
        composeRule.onNodeWithTag("sidebar_toggle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_brand_title").assertDoesNotExist()
        composeRule.onNodeWithText("Home").assertDoesNotExist()
        composeRule.onNodeWithText("Discover").assertDoesNotExist()

        // Vertical ordering: Emblem -> Home -> Discover -> Calendar -> Lists -> Profile("P") -> Settings
        val emblemBounds = composeRule.onNodeWithTag("sidebar_brand_emblem").assertIsDisplayed().getBoundsInRoot()
        val homeBounds = composeRule.onNodeWithTag("nav_home").assertIsDisplayed().getBoundsInRoot()
        val discoverBounds = composeRule.onNodeWithTag("nav_discover").assertIsDisplayed().getBoundsInRoot()
        val calendarBounds = composeRule.onNodeWithTag("nav_calendar").assertIsDisplayed().getBoundsInRoot()
        val listsBounds = composeRule.onNodeWithTag("nav_lists").assertIsDisplayed().getBoundsInRoot()
        val profileBounds = composeRule.onNodeWithTag("sidebar_active_profile_pill").assertIsDisplayed().getBoundsInRoot()
        val settingsBounds = composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed().getBoundsInRoot()

        assertTrue(emblemBounds.bottom <= homeBounds.top)
        assertTrue(homeBounds.bottom <= discoverBounds.top)
        assertTrue(discoverBounds.bottom <= calendarBounds.top)
        assertTrue(calendarBounds.bottom <= listsBounds.top)
        assertTrue(listsBounds.bottom <= profileBounds.top)
        assertTrue(profileBounds.bottom <= settingsBounds.top)

        composeRule.onNodeWithText("P").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_discover").performClick()
        assertEquals(EmberScreen.Discover, selectedScreen)

        composeRule.onNodeWithTag("nav_lists").performClick()
        assertEquals(EmberScreen.Lists, selectedScreen)

        composeRule.onNodeWithTag("sidebar_active_profile_pill").performClick()
        assertTrue(openedProfilePicker)

        composeRule.onNodeWithTag("sidebar_user_settings_chip").performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun `EmberHomeScreen renders top action bar, horizontal rail selector strip, ambient hero below strip, and filtered 10-column 2x3 poster grid`() {
        val bluey = EmberCard(key = "show/1", type = "show", title = "Bluey", year = 2018, genres = listOf("Animation"))
        val tedLasso = EmberCard(key = "show/2", type = "show", title = "Ted Lasso", year = 2020, genres = listOf("Comedy"))
        val blacklist = EmberCard(key = "show/3", type = "show", title = "The Blacklist", year = 2013, genres = listOf("Crime"))
        val dune = EmberCard(key = "movie/10", type = "movie", title = "Dune: Part Two", year = 2024, genres = listOf("Sci-Fi"))
        val inception = EmberCard(key = "movie/11", type = "movie", title = "Inception", year = 2010)

        val cwItems = listOf(
            ContinueWatchingRailItem(
                card = bluey,
                episodeTitle = "The Magic Xylophone",
                unwatchedCount = 140
            ),
            ContinueWatchingRailItem(
                card = tedLasso,
                episodeTitle = "Goodbye Earl",
                unwatchedCount = 34
            ),
            ContinueWatchingRailItem(
                card = blacklist,
                episodeTitle = "",
                subtitle = null,
                unwatchedCount = 120
            )
        )
        val recRail = EmberHomeWatchlistRail(
            watchlistId = "builtin_recommended",
            name = "Recommended for You",
            source = "builtin",
            isBuiltinCurated = true,
            items = listOf(dune, inception)
        )
        val heroModel = FocusedMediaHeroUiModel(
            cardKey = bluey.key,
            title = "Breaking Bad",
            isShow = true,
            yearDisplay = "2008–2013",
            contentRating = "TV-MA",
            imdbRating = "9.0",
            description = "Walter White, a New Mexico chemistry teacher, is diagnosed with Stage III cancer.",
            originalAirDate = "Jan 20, 2008",
            lastWatchedDate = "",
            watchedEpisodes = 0,
            totalAiredEpisodes = 62,
            progressPercent = 0,
            progressFraction = 0f,
            focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW
        )

        var manageListsClicked = false
        var syncNowClicked = false
        var filtersClicked = false
        var clearedQuery = false
        var refreshed = false
        var openedTitle: EmberCard? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(
                        query = "",
                        filters = EmberFilters(type = null, hideCam = true),
                        continueWatchingItems = cwItems,
                        homeWatchlistRails = listOf(recRail),
                        unwatchedEpisodeCounts = mapOf(
                            bluey.toProgressMediaKey() to 140,
                            tedLasso.toProgressMediaKey() to 34,
                            blacklist.toProgressMediaKey() to 120
                        ),
                        focusedHomeHero = heroModel,
                        focusedHomeCard = bluey
                    ),
                    onQueryChange = { if (it.isEmpty()) clearedQuery = true },
                    onUpdateFilters = {},
                    onResetFilters = { clearedQuery = true },
                    onRefresh = { refreshed = true },
                    onLoadMore = {},
                    onOpenTitle = { openedTitle = it },
                    onShowMessage = {},
                    onOpenTraktFilters = { filtersClicked = true },
                    onOpenManageLists = { manageListsClicked = true },
                    onSyncNow = { syncNowClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Top bar elements
        val topBarBounds = composeRule.onNodeWithTag("ember_home_top_bar").assertIsDisplayed().getBoundsInRoot()
        composeRule.onNodeWithTag("filter_pill_all").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("home_manage_lists_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_sync_now_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_clear_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed().performClick()

        assertTrue(manageListsClicked)
        assertTrue(syncNowClicked)
        assertTrue(filtersClicked)
        assertTrue(clearedQuery)
        assertTrue(refreshed)

        // 2. Layout vertical hierarchy: Top Bar -> Rail Selector Strip -> Hero Info Zone -> Poster Grid
        val railStripBounds = composeRule.onNodeWithTag("home_rail_selector_strip").assertIsDisplayed().getBoundsInRoot()
        val heroBounds = composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed().getBoundsInRoot()
        val gridBounds = composeRule.onNodeWithTag("home_poster_grid").assertIsDisplayed().getBoundsInRoot()

        assertTrue(topBarBounds.bottom <= railStripBounds.top)
        assertTrue(railStripBounds.bottom <= heroBounds.top)
        assertTrue(heroBounds.bottom <= gridBounds.top)

        // 3. Hero zone displays metadata & pressing OK opens EmberTitleOverlay
        composeRule.onNodeWithText("Breaking Bad").assertIsDisplayed()
        composeRule.onNodeWithText("2008–2013").assertIsDisplayed()
        composeRule.onNodeWithText("TV-MA").assertIsDisplayed()
        composeRule.onNodeWithText("9.0").assertIsDisplayed()
        composeRule.onNodeWithText("Aired: Jan 20, 2008").assertIsDisplayed()
        composeRule.onNodeWithText("Last Watched: Not yet").assertIsDisplayed()
        composeRule.onNodeWithText("0 / 62 episodes • 0%").assertIsDisplayed()

        composeRule.onNodeWithTag("home_focused_hero_banner").performClick()
        assertEquals(bluey.key, openedTitle?.key)

        // 4. Continue Watching rail shows 2:3 portrait posters, amber unwatched count pills, and dynamic Line 2
        composeRule.onNodeWithText("Continue Watching (3)").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_show/1").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_portrait_show/1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("99+").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("34").assertIsDisplayed()
        composeRule.onNodeWithText("The Magic Xylophone").assertIsDisplayed()
        composeRule.onNodeWithText("Goodbye Earl").assertIsDisplayed()

        // 5. Selecting a rail pill switches the multi-row poster grid to that rail
        composeRule.onNodeWithTag("home_rail_pill_builtin_recommended").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poster_card_movie/10").assertIsDisplayed()
        composeRule.onAllNodesWithText("Dune: Part Two").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Sci-Fi").assertIsDisplayed()
        composeRule.onAllNodesWithText("Inception").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("2010").assertIsDisplayed()

        // Clicking a poster opens EmberTitleOverlay
        composeRule.onNodeWithTag("poster_card_movie/10").performClick()
        assertEquals(dune.key, openedTitle?.key)
    }

    @Test
    fun `resolvePosterLine2Subtitle prefers queued next episode title then falls back to category or release year`() {
        val show = EmberCard(key = "show/99", type = "show", title = "Bluey", year = 2018, genres = listOf("Animation"))
        val queued = ContinueWatchingRailItem(card = show, episodeTitle = "The Magic Xylophone")
        assertEquals("The Magic Xylophone", resolvePosterLine2Subtitle(show, queued, "Continue Watching"))

        val unstartedMovieWithGenre = EmberCard(key = "movie/1", type = "movie", title = "Dune", year = 2024, genres = listOf("Sci-Fi"))
        assertEquals("Sci-Fi", resolvePosterLine2Subtitle(unstartedMovieWithGenre, null, "Popular Movies"))

        val unstartedMovieYearOnly = EmberCard(key = "movie/2", type = "movie", title = "Inception", year = 2010)
        assertEquals("2010", resolvePosterLine2Subtitle(unstartedMovieYearOnly, null, "Popular Movies"))
    }
}
