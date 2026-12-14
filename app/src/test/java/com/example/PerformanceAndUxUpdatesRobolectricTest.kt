package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.EpisodeMilestoneTagger
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.GenresFilterSectionCard
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.ember.ui.PosterQuickActionsDialog
import com.example.ember.ui.StreamingServicesFilterSectionCard
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class PerformanceAndUxUpdatesRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun posterUrlResolution_neverRequestsOriginalWidth() {
        val originalUrl = "https://image.tmdb.org/t/p/original/samplePoster.jpg"
        val resolved342 = EmberCard.resolvePosterUrl(originalUrl, width = 342)
        val resolved500 = EmberCard.resolvePosterUrl(originalUrl, width = 500)

        assertEquals("https://image.tmdb.org/t/p/w342/samplePoster.jpg", resolved342)
        assertEquals("https://image.tmdb.org/t/p/w500/samplePoster.jpg", resolved500)
        assertFalse(resolved342!!.contains("/original/"))
        assertFalse(resolved500!!.contains("/original/"))
    }

    @Test
    fun streamingServicesAndGenres_defaultCollapsed_expandOnHeaderClick_andKeepMultiSelectOpen() {
        var selectedServices = emptyList<String>()
        var selectedGenres = emptyList<String>()

        composeRule.setContent {
            var services by remember { mutableStateOf(emptyList<String>()) }
            var genres by remember { mutableStateOf(emptyList<String>()) }
            var matchAll by remember { mutableStateOf(false) }

            VSeeTrakrTheme {
                Column {
                    StreamingServicesFilterSectionCard(
                        selectedServices = services,
                        onToggleService = { svc ->
                            services = if (svc in services) services - svc else services + svc
                            selectedServices = services
                        },
                        onClear = {
                            services = emptyList()
                            selectedServices = emptyList()
                        }
                    )
                    GenresFilterSectionCard(
                        selectedGenres = genres,
                        matchAll = matchAll,
                        onToggleGenre = { genre ->
                            genres = if (genre in genres) genres - genre else genres + genre
                            selectedGenres = genres
                        },
                        onMatchAllChange = { matchAll = it },
                        onClear = {
                            genres = emptyList()
                            selectedGenres = emptyList()
                        }
                    )
                }
            }
        }

        // Both default to collapsed: chips are hidden, headers show "All Services" / "All Genres"
        composeRule.onNodeWithTag("streaming_services_section_header").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_services_status_badge", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("All Services")))
        composeRule.onAllNodesWithTag("trakt_filter_service_netflix").assertCountEquals(0)

        composeRule.onNodeWithTag("genres_section_header").assertIsDisplayed()
        composeRule.onNodeWithTag("genres_status_badge", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("All Genres")))
        composeRule.onAllNodesWithTag("genre_grid_btn_action_adventure").assertCountEquals(0)

        // Expand Streaming Services, select 2 chips without collapsing
        composeRule.onNodeWithTag("streaming_services_section_header").performClick()
        composeRule.onNodeWithTag("trakt_filter_service_netflix").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("trakt_filter_service_hulu").assertIsDisplayed().performClick()
        assertEquals(listOf("Netflix", "Hulu"), selectedServices)
        composeRule.onNodeWithTag("streaming_services_status_badge", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2 Selected")))
        composeRule.onNodeWithTag("trakt_filter_services_clear_button").assertIsDisplayed().performClick()
        assertTrue(selectedServices.isEmpty())
        // Collapse Streaming Services before expanding Genres
        composeRule.onNodeWithTag("streaming_services_section_header").performClick()
        composeRule.onAllNodesWithTag("trakt_filter_service_netflix").assertCountEquals(0)

        // Expand Genres, select 2 chips without collapsing
        composeRule.onNodeWithTag("genres_section_header").performClick()
        composeRule.onNodeWithTag("genre_grid_btn_action_adventure").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("genre_grid_btn_comedy").assertIsDisplayed().performClick()
        assertEquals(listOf("Action / Adventure", "Comedy"), selectedGenres)
        composeRule.onNodeWithTag("genres_status_badge", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2 Selected")))
        composeRule.onNodeWithTag("trakt_filter_genres_clear_button").assertIsDisplayed().performClick()
        assertTrue(selectedGenres.isEmpty())
    }

    @Test
    fun discoverScreen_defaultsToRecommended_andUsesDropdownOnly() {
        val defaultState = EmberUiState()
        assertEquals(DiscoverCategory.RECOMMENDED_FOR_YOU, defaultState.discoverCategory)

        val item = CuratedDiscoverItem(
            card = EmberCard(
                key = "show/555",
                title = "Severance",
                type = "show",
                year = 2022,
                imdb = 8.7
            ),
            overview = "Mark leads a team of office workers."
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
                        discoverItems = listOf(item)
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
                    onLongPressCard = {}
                )
            }
        }

        composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertIsDisplayed()
        composeRule.onAllNodesWithTag("discover_category_chips_row").assertCountEquals(0)
    }

    @Test
    fun settingsScreen_placesSingleCheckForUpdatesButtonAtTop() {
        var checkUpdatesClicked = false

        composeRule.setContent {
            VSeeTrakrTheme {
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
                    onCheckForUpdates = { checkUpdatesClicked = true }
                )
            }
        }

        // Single Check for Updates button immediately visible at top of Settings
        composeRule.onAllNodesWithTag("settings_check_updates_button").assertCountEquals(1)
        composeRule.onNodeWithTag("settings_check_updates_button").assertIsDisplayed().performClick()
        assertTrue(checkUpdatesClicked)
    }

    @Test
    fun calendarScreen_resetsDayColumnsOnFilterToggle_andShowsCleanHeroWithEndedCanceledBadge() {
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val mondayIso = monday.toString()

        // Create 12 Monday entries so the column is scrollable; mark entry 1 watched so toggling
        // Hide Watched changes the filter state and triggers the column scroll-to-top reset.
        val entries = (1..12).map { idx ->
            val padded = idx.toString().padStart(2, '0')
            CalendarEntry(
                id = "ep_$idx",
                mediaKey = "tv_${1000 + idx}",
                title = "Show $padded",
                mediaType = MediaType.SHOW,
                tmdbId = 1000 + idx,
                seasonNumber = 1,
                episodeNumber = idx,
                episodeTitle = "Episode $padded",
                airDate = mondayIso,
                airTimeLabel = "8:00 PM",
                network = "HBO",
                showStatus = if (idx == 1) "Ended" else "Returning Series"
            )
        }
        var openedTitleId: String? = null

        composeRule.setContent {
            var watchedFilter by remember { mutableStateOf(WatchedFilterMode.SHOW_WATCHED) }
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        traktCalendar = entries,
                        calendarWeekStartIso = mondayIso,
                        calendarWatchedFilter = watchedFilter,
                        watchedEpisodeKeys = setOf("tv_1001_s1_e1"),
                        previewCastCache = mapOf(
                            "tv_1001" to PreviewMetadataSnapshot(
                                overview = "Final season overview.",
                                originatingService = "Max",
                                showStatus = "Ended"
                            )
                        )
                    ),
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onRefreshTrakt = {},
                    onOpenSettings = {},
                    onOpenCalendarEntry = { openedTitleId = it.id },
                    onCycleWatchedFilter = {
                        watchedFilter = if (watchedFilter == WatchedFilterMode.SHOW_WATCHED) {
                            WatchedFilterMode.HIDE_WATCHED
                        } else {
                            WatchedFilterMode.SHOW_WATCHED
                        }
                    }
                )
            }
        }

        // Hero keeps Watch on Heat, Watch on Ultra, Open Title (no redundant Mark Watched) and shows ENDED badge
        composeRule.onNodeWithTag("calendar_preview_watch_heat_vod").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_watch_vod_ultra").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_open_title").assertIsDisplayed().performClick()
        assertEquals("ep_1", openedTitleId)
        composeRule.onAllNodesWithTag("calendar_preview_mark_watched").assertCountEquals(0)
        composeRule.onNodeWithTag("calendar_preview_show_status_badge", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("ENDED")))

        // Scroll Monday column down to item 10, then toggle watched filter and verify column resets to top (ep_2 now first!)
        composeRule.onNodeWithTag("calendar_day_list_monday").performScrollToIndex(10)
        composeRule.onNodeWithTag("trakt_calendar_ep_11").assertIsDisplayed()

        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_2").assertIsDisplayed()
    }

    @Test
    fun heroBanner_displaysEndedAndCanceledBadges_andOmitsForReturningShows() {
        assertEquals("ENDED", EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge("Ended"))
        assertEquals("CANCELED", EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge("Canceled"))
        assertEquals("CANCELED", EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge("Cancelled"))
        assertNull(EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge("Returning Series"))
        assertNull(EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge(""))

        composeRule.setContent {
            var status by remember { mutableStateOf("Canceled") }
            VSeeTrakrTheme {
                Column {
                    NaboFocusedHeroBanner(
                        hero = FocusedMediaHeroUiModel(
                            cardKey = "show/99",
                            title = "Firefly",
                            isShow = true,
                            yearDisplay = "2002",
                            showStatus = status
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                    )
                    Button(
                        onClick = { status = "Returning Series" },
                        modifier = Modifier.testTag("switch_status_btn")
                    ) {
                        Text("Switch")
                    }
                }
            }
        }

        composeRule.onNodeWithTag("hero_show_status_badge", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("CANCELED")))

        composeRule.onNodeWithTag("switch_status_btn").performClick()
        composeRule.onAllNodesWithTag("hero_show_status_badge").assertCountEquals(0)
    }

    @Test
    fun posterLongPressMenu_showsSmartMarkAsWatchedOrUnwatchedBasedOnIsWatched() {
        val sampleCard = EmberCard(
            key = "movie/42",
            title = "Inception",
            type = "movie",
            year = 2010
        )

        composeRule.setContent {
            var watched by remember { mutableStateOf(false) }
            VSeeTrakrTheme {
                GlobalWatchlistQuickActionDialog(
                    card = sampleCard,
                    isWatched = watched,
                    isInWatchlist = false,
                    unifiedWatchlists = emptyList(),
                    onToggleDefaultWatchlist = {},
                    onToggleSpecificWatchlist = {},
                    onMarkWatched = { watched = !watched },
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }

        // Unwatched item shows "Mark as Watched"; clicking toggles to watched -> "Mark as Unwatched"
        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertTextContains("Mark as Watched")
            .performClick()

        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertTextContains("Mark as Unwatched")
            .performClick()

        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertTextContains("Mark as Watched")
    }

    @Test
    fun homePosterQuickActionsDialog_showsSmartMarkAsWatchedOrUnwatched() {
        val sampleCard = EmberCard(
            key = "show/77",
            title = "Dark",
            type = "show",
            year = 2017
        )

        composeRule.setContent {
            var watched by remember { mutableStateOf(true) }
            VSeeTrakrTheme {
                PosterQuickActionsDialog(
                    card = sampleCard,
                    isWatched = watched,
                    isInWatchlist = true,
                    onMarkWatched = { watched = !watched },
                    onToggleWatchlist = {},
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertTextContains("Mark as Unwatched")
            .performClick()

        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertTextContains("Mark as Watched")
    }
}
