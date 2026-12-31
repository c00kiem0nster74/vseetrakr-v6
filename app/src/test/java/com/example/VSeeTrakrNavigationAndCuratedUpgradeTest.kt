package com.example

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedMediaEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.CuratedDateWindowPolicy
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.TmdbLanguageFilter
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.diagnostics.ErrorLogStore
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.ui.CONTINUE_WATCHING_HELPER_TEXT
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.EmberWatchlistsSplitScreen
import com.example.ember.ui.SHOW_SMART_LISTS_IN_SIDEBAR
import com.example.ember.ui.SettingsErrorLogSubPage
import com.example.ember.ui.buildSidebarScreens
import com.example.ember.ui.resolveEnabledCuratedDiscoverCategories
import com.example.ember.ui.resolveEnabledUserWatchlists
import com.example.ember.ui.screenSidebarLabel
import com.example.model.MediaType
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class VSeeTrakrNavigationAndCuratedUpgradeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        ErrorLogStore.clear()
        ErrorLogStore.setLastViewedAtMillis(0L)
    }

    @After
    fun tearDown() {
        ErrorLogStore.clear()
        ErrorLogStore.setLastViewedAtMillis(0L)
    }

    // 1. Bounded Error Log & 7-day auto-clear & Copy/Clear UI
    @Test
    fun errorLogStore_enforces500EntryAnd256KbCaps_andAutoClearsAfter7DaysUnviewed() = runBlocking {
        val baseTime = 1_700_000_000_000L
        ErrorLogStore.setLastViewedAtMillis(baseTime)

        // Write 550 concise entries -> bounded at 500, oldest pruned first
        for (i in 1..550) {
            ErrorLogStore.recordError(
                category = "TMDB",
                message = "Error entry #$i",
                context = "page=$i",
                nowMs = baseTime + i * 1000L
            )
        }
        assertEquals(ErrorLogStore.MAX_ENTRIES, ErrorLogStore.entryCount())
        val text = ErrorLogStore.buildPlainTextLog()
        assertFalse("Oldest entry #1 must be pruned", text.contains("Error entry #1 "))
        assertTrue("Newest entry #550 must be retained", text.contains("Error entry #550"))

        // Write large ~900B entries -> byte budget (256 KB) must hold
        val largePayload = "X".repeat(900)
        for (i in 1..400) {
            ErrorLogStore.recordError(
                category = "SYNC",
                message = "$largePayload #$i",
                nowMs = baseTime + 600_000L + i * 1000L
            )
        }
        assertTrue("Total bytes must stay <= 256 KB", ErrorLogStore.approxByteSize() <= ErrorLogStore.MAX_BYTES)

        // 7-day unviewed auto-clear check
        val eightDaysLater = baseTime + ErrorLogStore.AUTO_CLEAR_UNVIEWED_MS + 60_000L
        val autoCleared = ErrorLogStore.onViewerOpened(context = null, nowMs = eightDaysLater)
        assertTrue("Stale log unviewed >= 7 days must auto-clear", autoCleared)
        assertEquals(0, ErrorLogStore.entryCount())
        assertEquals(eightDaysLater, ErrorLogStore.getLastViewedAtMillis())
    }

    @Test
    fun advancedSettingsErrorLogUI_copyAndClearButtonsWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ErrorLogStore.initialize(context)
        ErrorLogStore.recordError(
            category = "API",
            message = "Timeout fetching curated popular movies",
            context = "discover/movie"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                SettingsErrorLogSubPage(onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_subpage_error_log").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runCatching {
                composeRule.onNodeWithTag("settings_error_log_text")
                    .assertTextContains("Timeout fetching curated popular movies", substring = true)
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings_error_log_copy_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        composeRule.waitUntil(timeoutMillis = 3_000) {
            clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                .contains("Timeout fetching curated popular movies")
        }
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue("Copied log should contain recorded API error", copied.contains("Timeout fetching curated popular movies"))

        composeRule.onNodeWithTag("settings_error_log_clear_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(0, ErrorLogStore.entryCount())
    }

    @Test
    fun settingsHub_togglingAdvancedSettingsOn_doesNotCrashAndOpensErrorLog() {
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
                    onSignOutVsee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Toggle Show advanced settings ON -> must NOT throw NoSuchElementException for ERROR_LOG
        composeRule.onNodeWithTag("settings_advanced_toggle_row").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_error_log"))
        composeRule.onNodeWithTag("settings_cat_error_log").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_subpage_error_log").assertIsDisplayed()
    }

    @Test
    fun googleSignIn_resolvesDefaultWebClientId_andSupportsSafeFallbackWhenCredentialProviderUnavailable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clientId = com.example.auth.resolveDefaultWebClientId(context)
        assertNotNull("default_web_client_id from google-services.json should resolve", clientId)
        assertTrue(clientId!!.contains(".apps.googleusercontent.com"))

        // When Credential Manager hits Play Services developer/config error (28444), GoogleAuthManager
        // safely falls back to alternative browser/TV auth instead of getting stuck.
        val manager = com.example.data.remote.GoogleAuthManager(
            auth = null,
            tvClientIdProvider = { "" },
            webClientIdProvider = { clientId },
            credentialFetcher = { _, _ ->
                throw androidx.credentials.exceptions.GetCredentialUnknownException("28444: DEVELOPER_ERROR")
            }
        )
        val result = manager.signInWithCredentialManager(composeRule.activity)
        assertTrue(result is com.example.data.remote.GoogleSignInResult.FallbackToAlternativeAuth)
    }

    // 2. TMDB v3 Curated Windows, Language Filter, VOD Union (Heat OR Ultra), Bypass & Room Local Index
    @Test
    fun curatedDateWindows_andLanguageFilter_matchExactSpec() {
        val today = "2026-06-15"
        assertEquals(
            CuratedDateWindowPolicy.IsoDateWindow("2026-04-16", "2026-06-15"),
            CuratedDateWindowPolicy.newlyAvailableWindow(today)
        )
        assertEquals(
            CuratedDateWindowPolicy.IsoDateWindow("2026-06-15", "2026-08-14"),
            CuratedDateWindowPolicy.comingSoonWindow(today)
        )
        assertEquals(
            CuratedDateWindowPolicy.IsoDateWindow("2026-05-16", "2026-06-22"),
            CuratedDateWindowPolicy.inTheatresNowWindow(today)
        )

        assertEquals("en", TmdbLanguageFilter.withOriginalLanguageParam(TmdbLanguageFilter.Mode.ORIGINAL_ENGLISH))
        assertEquals(null, TmdbLanguageFilter.withOriginalLanguageParam(TmdbLanguageFilter.Mode.ENGLISH_OR_DUBBED))
        assertTrue(TmdbLanguageFilter.matchesOriginalLanguage("en", mode = TmdbLanguageFilter.Mode.ORIGINAL_ENGLISH))
        assertFalse(TmdbLanguageFilter.matchesOriginalLanguage("ja", mode = TmdbLanguageFilter.Mode.ORIGINAL_ENGLISH))
        // Future dubbed seam exists and accepts non-English originals with English dub
        assertTrue(
            TmdbLanguageFilter.matchesOriginalLanguage(
                "ja",
                hasEnglishDubAudio = true,
                mode = TmdbLanguageFilter.Mode.ENGLISH_OR_DUBBED
            )
        )

        // Single list name pairing maps legacy movie/tv rail IDs to one canonical DiscoverCategory
        assertEquals(DiscoverCategory.POPULAR, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_POPULAR_NOW))
        assertEquals(DiscoverCategory.POPULAR, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_POPULAR_MOVIES))
        assertEquals(DiscoverCategory.POPULAR, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_POPULAR_TV))
        assertEquals(DiscoverCategory.TOP_RATED, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_TOP_RATED))
        assertEquals(DiscoverCategory.TOP_RATED, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES))
        assertEquals(DiscoverCategory.TOP_RATED, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_TOP_RATED_TV))
        assertEquals(DiscoverCategory.COMING_SOON, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_COMING_SOON))
        assertEquals(DiscoverCategory.COMING_SOON, DiscoverCategory.fromBuiltinRailId(HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS))
    }

    @Test
    fun vodAvailabilityUnion_acceptsHeatOrUltra_andBypassesComingSoonAndInTheatres() {
        val heatOnlyCard = EmberCard(key = "movie/101", type = "movie", title = "Heat Only Film", year = 2026)
        val ultraOnlyCard = EmberCard(key = "movie/102", type = "movie", title = "Ultra Only Film", year = 2026)
        val neitherCard = EmberCard(key = "movie/103", type = "movie", title = "Unavailable Film", year = 2026)
        val items = listOf(heatOnlyCard, ultraOnlyCard, neitherCard).map { CuratedDiscoverItem(card = it) }

        val roomIndex = mapOf(
            (101 to false) to VSeeBoxCatalogCrossReferencer.RoomVodAvailability(
                tmdbId = 101,
                isTvShow = false,
                normalizedPackages = setOf(VSeeBoxCatalogCrossReferencer.HEAT_VOD_PACKAGE),
                hasHeatVod = true,
                hasVodUltra = false
            ),
            (102 to false) to VSeeBoxCatalogCrossReferencer.RoomVodAvailability(
                tmdbId = 102,
                isTvShow = false,
                normalizedPackages = setOf(VSeeBoxCatalogCrossReferencer.VOD_ULTRA_PACKAGE),
                hasHeatVod = false,
                hasVodUltra = true
            )
        )

        val verifiedPopular = VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailabilityItems(
            items = items,
            roomAvailabilityIndex = roomIndex,
            category = DiscoverCategory.POPULAR,
            preserveUnmatchedWhenSparse = false
        )
        assertEquals(listOf("movie/101", "movie/102"), verifiedPopular.map { it.card.key })

        // Coming Soon & In Theatres Now MUST bypass VOD checks so titles are never zeroed out
        val comingSoon = VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailabilityItems(
            items = listOf(CuratedDiscoverItem(card = neitherCard)),
            roomAvailabilityIndex = emptyMap(),
            category = DiscoverCategory.COMING_SOON,
            preserveUnmatchedWhenSparse = false
        )
        assertEquals(1, comingSoon.size)

        val inTheatres = VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailabilityItems(
            items = listOf(CuratedDiscoverItem(card = neitherCard)),
            roomAvailabilityIndex = emptyMap(),
            category = DiscoverCategory.IN_THEATRES_NOW,
            preserveUnmatchedWhenSparse = false
        )
        assertEquals(1, inTheatres.size)
    }

    @Test
    fun roomFullCatalogLocalSearchIndex_supportsFastNormalizedQueries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val showCard = EmberCard(key = "show/501", type = "show", title = "The Last of Us", year = 2023, imdb = 8.8)
            val movieCard = EmberCard(key = "movie/502", type = "movie", title = "Dune: Part Two", year = 2024, imdb = 8.6)
            db.dao().upsertMedia(
                listOf(
                    CachedMediaEntity.fromEmberCard(showCard, listOf(VSeeBoxCatalogCrossReferencer.HEAT_VOD_PACKAGE)),
                    CachedMediaEntity.fromEmberCard(movieCard, listOf(VSeeBoxCatalogCrossReferencer.VOD_ULTRA_PACKAGE))
                )
            )
            assertEquals(2, db.dao().countFullCatalogMedia())

            val movieHits = db.dao().searchFullCatalogLocal(
                normalizedQuery = CachedMediaEntity.normalizeSearchTitle("Dune Part"),
                rawQuery = "Dune Part",
                mediaType = "movie"
            )
            assertEquals(1, movieHits.size)
            assertEquals("Dune: Part Two", movieHits.first().title)
            assertTrue(movieHits.first().toEmberCard().availableOnVseeBox)

            val showHits = db.dao().searchFullCatalogLocal(
                normalizedQuery = CachedMediaEntity.normalizeSearchTitle("last of us"),
                rawQuery = "last of us",
                mediaType = "show"
            )
            assertEquals(1, showHits.size)
            assertEquals("The Last of Us", showHits.first().title)
        } finally {
            db.close()
        }
    }

    // 3. Sidebar Navigation Updates
    @Test
    fun sidebarNavigation_usesContinueWatchingAndListsBetweenHomeAndDiscover() {
        assertEquals(StyleKitIconToken.CONTINUE_WATCHING, StyleKitIcons.screenIconToken(EmberScreen.Home))
        assertEquals(StyleKitIconToken.NAV_LISTS, StyleKitIcons.screenIconToken(EmberScreen.Watchlists))
        assertEquals(R.drawable.ic_nav_lists, StyleKitIconToken.NAV_LISTS.drawableRes)
        assertEquals("Continue Watching", screenSidebarLabel(EmberScreen.Home))
        assertEquals("Lists", screenSidebarLabel(EmberScreen.Watchlists))
        assertEquals("Smart Lists", screenSidebarLabel(EmberScreen.Lists))

        assertFalse("Smart Lists should be hidden in sidebar by default flag", SHOW_SMART_LISTS_IN_SIDEBAR)
        val defaultSidebarScreens = buildSidebarScreens(isLiveTvEnabled = false)
        assertEquals(
            listOf(EmberScreen.Home, EmberScreen.Watchlists, EmberScreen.Discover, EmberScreen.Calendar),
            defaultSidebarScreens
        )
        assertTrue(
            "Smart Lists remains intact when visibility flag is enabled",
            EmberScreen.Lists in buildSidebarScreens(isLiveTvEnabled = false, showSmartLists = true)
        )

        var selectedScreen: EmberScreen? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSidebar(
                    screens = defaultSidebarScreens,
                    current = EmberScreen.Home,
                    isExpanded = false,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = { selectedScreen = it },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_watchlists").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(EmberScreen.Watchlists, selectedScreen)
        composeRule.onNodeWithTag("nav_discover").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_calendar").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("nav_lists").fetchSemanticsNodes().size)
    }

    // 4. Home / Continue Watching Screen
    @Test
    fun homeContinueWatching_hidesHelperTextBelowChip_andDisplaysItInsidePopupWithoutRedundantChip() {
        val cwShow = ContinueWatchingRailItem(
            card = EmberCard(key = "show/1", type = "show", title = "Severance", year = 2022, imdb = 8.7),
            badgeText = "S02 E03",
            subtitle = "Who Is Alive?",
            progressFraction = 0.45f,
            unwatchedCount = 4,
            seasonNumber = 2,
            episodeNumber = 3
        )
        val cwMovie = ContinueWatchingRailItem(
            card = EmberCard(key = "movie/2", type = "movie", title = "Dune: Part Two", year = 2024, imdb = 8.6),
            badgeText = "55%",
            subtitle = "Resume Movie",
            progressFraction = 0.55f,
            unwatchedCount = 0
        )
        val state = EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show"),
            continueWatchingItems = listOf(cwShow, cwMovie),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_personal",
                    name = "My Favorites",
                    source = "local",
                    items = listOf(EmberCard(key = "show/99", type = "show", title = "Other Show"))
                )
            )
        )

        var configureOpened = false
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = state,
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenConfigureHomeWatchlists = { configureOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Shared toolbar cleanup: Watchlist and Rate chips are removed on Home
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_watchlist_chip").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_rate_chip").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()

        // Helper text is NOT rendered underneath the Watchlist chip on screen
        assertEquals(0, composeRule.onAllNodesWithTag("home_continue_watching_helper_text").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText(CONTINUE_WATCHING_HELPER_TEXT).fetchSemanticsNodes().size)

        // Clicking Watchlist chip displays helper text inside popup WITHOUT redundant selection chip,
        // and includes the MANAGE chip wired to Configure Lists.
        composeRule.onNodeWithTag("home_watchlist_dropdown_trigger").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_watchlist_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("home_continue_watching_helper_text").assertIsDisplayed()
        composeRule.onNodeWithText(CONTINUE_WATCHING_HELPER_TEXT).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("home_rail_pill_continue_watching").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("My Favorites").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("select_list_manage_chip").assertIsDisplayed().performClick()
        assertTrue(configureOpened)
    }

    // 5. Lists Screen (User Lists ONLY + Manage Chip)
    @Test
    fun listsSplitScreen_showsOnlyEnabledUserListsAndManageChip_excludesCurated() {
        val state = EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show"),
            homeRailConfigs = listOf(
                HomeRailConfigItem(
                    railId = HomeRailConfigItem.BUILTIN_POPULAR_NOW,
                    name = "Popular Now",
                    source = "curated",
                    sourceLabel = "Curated",
                    itemCount = 20,
                    isEnabled = true,
                    sortOrder = 0,
                    isBuiltinCurated = true
                ),
                HomeRailConfigItem(
                    railId = "wl_enabled",
                    name = "Weekend Binge",
                    source = "local",
                    sourceLabel = "Local",
                    itemCount = 1,
                    isEnabled = true,
                    sortOrder = 1,
                    isBuiltinCurated = false
                ),
                HomeRailConfigItem(
                    railId = "wl_disabled",
                    name = "Archived Picks",
                    source = "local",
                    sourceLabel = "Local",
                    itemCount = 1,
                    isEnabled = false,
                    sortOrder = 2,
                    isBuiltinCurated = false
                )
            ),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = "wl_enabled",
                    name = "Weekend Binge",
                    source = "local",
                    items = listOf(EmberCard(key = "show/10", type = "show", title = "Silo", year = 2023))
                ),
                EmberHomeWatchlistRail(
                    watchlistId = "wl_disabled",
                    name = "Archived Picks",
                    source = "local",
                    items = listOf(EmberCard(key = "show/11", type = "show", title = "Dark", year = 2017))
                )
            ),
            unifiedWatchlists = listOf(
                UnifiedWatchlistSummary(id = "wl_enabled", cleanName = "Weekend Binge", rawName = "Weekend Binge", itemCount = 1, source = "local"),
                UnifiedWatchlistSummary(id = "wl_disabled", cleanName = "Archived Picks", rawName = "Archived Picks", itemCount = 1, source = "local")
            )
        )

        val resolved = resolveEnabledUserWatchlists(state)
        assertEquals(listOf("wl_enabled"), resolved.map { it.id })

        var manageOpened = false
        val selectedListIds = mutableListOf<String>()
        var activeType = "show"
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberWatchlistsSplitScreen(
                    state = state,
                    onSelectUserList = { selectedListIds.add(it) },
                    onQueryChange = {},
                    onUpdateFilters = { transform -> activeType = transform(state.filters).type ?: "show" },
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenManageLists = { manageOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 50/50 split layout parity + toolbar cleanup + entry fallback to first enabled user list
        composeRule.onNodeWithTag("ember_watchlists_split_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_split_body_row").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_left_column").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_right_column").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_poster_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_watchlist_chip").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_rate_chip").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("home_continue_watching_helper_text").fetchSemanticsNodes().size)
        assertTrue("Lists should auto-select the first enabled user list on entry", "wl_enabled" in selectedListIds)

        // Strict [Shows | Movies] toggle sync (no All mode)
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("movie", activeType)
        assertEquals(0, composeRule.onAllNodesWithTag("filter_pill_all").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("lists_watchlist_dropdown_trigger").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lists_watchlist_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("lists_watchlist_option_wl_enabled").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Popular Now").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Archived Picks").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("lists_select_list_manage_chip").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue("Manage chip should open Manage Lists", manageOpened)
    }

    // 6. Discover Screen (Curated Lists ONLY + Manage Chip)
    @Test
    fun discoverScreen_showsOnlyEnabledCuratedListsAndManageChip_excludesUserLists() {
        val configs = listOf(
            HomeRailConfigItem(
                railId = HomeRailConfigItem.BUILTIN_POPULAR_NOW,
                name = "Popular Now",
                source = "curated",
                sourceLabel = "Curated",
                itemCount = 20,
                isEnabled = true,
                sortOrder = 0,
                isBuiltinCurated = true
            ),
            HomeRailConfigItem(
                railId = HomeRailConfigItem.BUILTIN_COMING_SOON,
                name = "Coming Soon",
                source = "curated",
                sourceLabel = "Curated",
                itemCount = 20,
                isEnabled = true,
                sortOrder = 1,
                isBuiltinCurated = true
            ),
            HomeRailConfigItem(
                railId = HomeRailConfigItem.BUILTIN_HALLMARK,
                name = "Hallmark",
                source = "curated",
                sourceLabel = "Curated",
                itemCount = 20,
                isEnabled = false,
                sortOrder = 2,
                isBuiltinCurated = true
            ),
            HomeRailConfigItem(
                railId = "wl_personal",
                name = "Personal Watchlist",
                source = "local",
                sourceLabel = "Local",
                itemCount = 5,
                isEnabled = true,
                sortOrder = 3,
                isBuiltinCurated = false
            )
        )

        val enabledCurated = resolveEnabledCuratedDiscoverCategories(configs, activeMediaType = "show")
        assertEquals(
            listOf(DiscoverCategory.RECOMMENDED_FOR_YOU, DiscoverCategory.POPULAR, DiscoverCategory.COMING_SOON),
            enabledCurated
        )
        // Explicitly disabling Recommended in Manage Lists config removes it when requested
        val explicitDisabledRecommended = resolveEnabledCuratedDiscoverCategories(
            configs + HomeRailConfigItem(
                railId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                name = "Recommended",
                source = "curated",
                sourceLabel = "Curated",
                itemCount = 20,
                isEnabled = false,
                sortOrder = 0,
                isBuiltinCurated = true
            ),
            activeMediaType = "show"
        )
        assertEquals(listOf(DiscoverCategory.POPULAR, DiscoverCategory.COMING_SOON), explicitDisabledRecommended)

        val state = EmberUiState(
            activeMediaType = MediaType.SHOW,
            discoverMediaType = "show",
            discoverCategory = DiscoverCategory.POPULAR,
            homeRailConfigs = configs,
            discoverItems = listOf(
                CuratedDiscoverItem(card = EmberCard(key = "show/20", type = "show", title = "Andor", year = 2022))
            )
        )

        var manageOpened = false
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberDiscoverScreen(
                    state = state,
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
                    onOpenManageLists = { manageOpened = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Shared toolbar cleanup: Watchlist and Rate chips are removed on Discover
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_watchlist_chip").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("toolbar_rate_chip").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("discover_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_poster_grid").assertIsDisplayed()

        composeRule.onNodeWithTag("discover_category_dropdown_trigger").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discover_category_dropdown_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_RECOMMENDED_FOR_YOU").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_POPULAR").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_dropdown_option_COMING_SOON").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Personal Watchlist").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Hallmark").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("discover_select_list_manage_chip").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue("Discover Manage chip should open Manage Lists", manageOpened)
    }
}
