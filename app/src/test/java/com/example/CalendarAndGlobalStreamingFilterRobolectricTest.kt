package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.StreamingServiceCatalog
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeDetailOverlay
import com.example.ember.ui.TraktFiltersDrawerOverlay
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
class CalendarAndGlobalStreamingFilterRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `StreamingServiceCatalog canonicalizes aliases and filters Home Discover and Calendar with OR semantics`() {
        assertEquals("Prime", StreamingServiceCatalog.canonicalize("Amazon Prime Video"))
        assertEquals("Max", StreamingServiceCatalog.canonicalize("HBO Max"))
        assertEquals("Apple", StreamingServiceCatalog.canonicalize("Apple TV"))
        assertEquals("USA Network", StreamingServiceCatalog.canonicalize("USA Netw"))

        val options = StreamingServiceCatalog.buildAvailableOptions(listOf("CBS", "USA Netw", "Netflix"))
        assertTrue(options.take(StreamingServiceCatalog.MAINSTREAM_SERVICES.size) == StreamingServiceCatalog.MAINSTREAM_SERVICES)
        assertTrue("CBS" in options)
        assertTrue("USA Network" in options)

        // Home card matching (OR across multiple selected services)
        val cbsCard = EmberCard(key = "show/1", type = "show", title = "Tracker", networks = listOf("CBS"))
        val primeCard = EmberCard(key = "movie/2", type = "movie", title = "Road House", services = listOf("Amazon Prime Video"))
        val huluCard = EmberCard(key = "show/3", type = "show", title = "The Bear", networks = listOf("Hulu"))
        val multiFilter = EmberFilters(type = null, services = listOf("Prime", "CBS"))

        assertTrue(EmberCardFilterEngine.matches(cbsCard, filters = multiFilter))
        assertTrue(EmberCardFilterEngine.matches(primeCard, filters = multiFilter))
        assertFalse(EmberCardFilterEngine.matches(huluCard, filters = multiFilter))

        // Discover item matching
        val discoverFiltered = EmberCardFilterEngine.filterDiscoverItems(
            items = listOf(
                CuratedDiscoverItem(card = cbsCard, networks = listOf("CBS")),
                CuratedDiscoverItem(card = huluCard, networks = listOf("Hulu"))
            ),
            filters = multiFilter
        )
        assertEquals(listOf("Tracker"), discoverFiltered.map { it.card.title })

        // Calendar filtering by global streaming service
        val weekMonday = LocalDate.of(2026, 12, 7)
        val calEntries = listOf(
            CalendarEntry(
                id = "ep_tulsa",
                mediaKey = "tv_153312",
                title = "Tulsa King",
                mediaType = MediaType.SHOW,
                tmdbId = 153312,
                seasonNumber = 1,
                episodeNumber = 9,
                episodeTitle = "Happy Trails",
                airDate = "2026-12-08",
                network = "Paramount+"
            ),
            CalendarEntry(
                id = "ep_usa",
                mediaKey = "tv_99999",
                title = "Suits LA",
                mediaType = MediaType.SHOW,
                tmdbId = 99999,
                seasonNumber = 1,
                episodeNumber = 2,
                episodeTitle = "Pilot Part 2",
                airDate = "2026-12-09",
                network = "USA Netw"
            )
        )
        val filteredCal = CalendarWeekEngine.filterForWeek(
            entries = calEntries,
            weekMonday = weekMonday,
            mediaTypeFilter = "all",
            selectedStreamingServices = listOf("USA Network")
        )
        assertEquals(listOf("ep_usa"), filteredCal.map { it.id })
    }

    @Test
    fun `UserPreferencesDataStore persists global streaming services until cleared`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = UserPreferencesDataStore(context)

        prefs.setGlobalStreamingServices(listOf("Netflix", "Amazon Prime Video", "CBS"))
        assertEquals(listOf("Netflix", "Prime", "CBS"), prefs.getGlobalStreamingServices())

        prefs.setGlobalStreamingServices(emptyList())
        assertEquals(emptyList<String>(), prefs.getGlobalStreamingServices())
    }

    @Test
    fun `CalendarWeekEngine collapses same-show daily episodes into one group with count badge and filters watchlists`() {
        val ep1 = CalendarEntry(
            id = "ep_1",
            mediaKey = "tv_153312",
            title = "Tulsa King",
            mediaType = MediaType.SHOW,
            tmdbId = 153312,
            seasonNumber = 1,
            episodeNumber = 8,
            episodeTitle = "Adobe Walls",
            airDate = "2026-12-08",
            firstAiredIso = "2026-12-08T03:00:00Z",
            isWatched = true
        )
        val ep2 = CalendarEntry(
            id = "ep_2",
            mediaKey = "tv_153312",
            title = "Tulsa King",
            mediaType = MediaType.SHOW,
            tmdbId = 153312,
            seasonNumber = 1,
            episodeNumber = 9,
            episodeTitle = "Happy Trails",
            airDate = "2026-12-08",
            firstAiredIso = "2026-12-08T04:00:00Z",
            isWatched = false
        )
        val ep3 = CalendarEntry(
            id = "ep_3",
            mediaKey = "tv_153312",
            title = "Tulsa King",
            mediaType = MediaType.SHOW,
            tmdbId = 153312,
            seasonNumber = 1,
            episodeNumber = 10,
            episodeTitle = "Finale",
            airDate = "2026-12-08",
            firstAiredIso = "2026-12-08T05:00:00Z",
            isWatched = false
        )
        val otherShow = CalendarEntry(
            id = "ep_cbs",
            mediaKey = "tv_55555",
            title = "NCIS",
            mediaType = MediaType.SHOW,
            tmdbId = 55555,
            seasonNumber = 22,
            episodeNumber = 5,
            episodeTitle = "Perdition",
            airDate = "2026-12-08",
            firstAiredIso = "2026-12-08T20:00:00Z",
            network = "CBS"
        )

        val groups = CalendarWeekEngine.groupDayEntriesByShow(listOf(ep1, ep2, ep3, otherShow))
        assertEquals(2, groups.size)
        val tulsaGroup = groups.first { it.primaryEntry.tmdbId == 153312 }
        assertEquals(3, tulsaGroup.count)
        assertTrue(tulsaGroup.hasOverflow)
        // Picks first unwatched episode as primary lead
        assertEquals("ep_2", tulsaGroup.primaryEntry.id)

        // Watchlist filter using selected Home-rail watchlist ID
        val filteredWatchlist = CalendarWeekEngine.filterForWeek(
            entries = listOf(ep2, otherShow),
            weekMonday = LocalDate.of(2026, 12, 7),
            mediaTypeFilter = "all",
            watchlistFilterEnabled = true,
            selectedWatchlistIds = setOf("wl_home_1"),
            watchlistMembershipByKey = mapOf("tv_153312" to setOf("wl_home_1"))
        )
        assertEquals(listOf("ep_2"), filteredWatchlist.map { it.id })
    }

    @Test
    fun `EmberCalendarSection renders top preview panel with poster, Main Cast, quick actions, and grouped count badge`() {
        val tulsaEp8 = CalendarEntry(
            id = "tulsa_s1e8",
            mediaKey = "tv_153312",
            title = "Tulsa King",
            mediaType = MediaType.SHOW,
            tmdbId = 153312,
            seasonNumber = 1,
            episodeNumber = 8,
            episodeTitle = "Adobe Walls",
            overview = "Dwight prepares for trouble.",
            airDate = "2026-12-08",
            airTimeLabel = "3:00 AM",
            network = "Paramount+"
        )
        val tulsaEp9 = CalendarEntry(
            id = "tulsa_s1e9",
            mediaKey = "tv_153312",
            title = "Tulsa King",
            mediaType = MediaType.SHOW,
            tmdbId = 153312,
            seasonNumber = 1,
            episodeNumber = 9,
            episodeTitle = "Happy Trails",
            overview = "A flashback explains why Dwight went to prison and how he ended up in Tulsa.",
            airDate = "2026-12-08",
            airTimeLabel = "3:00 AM",
            network = "Paramount+",
            isFinale = true,
            episodeType = "season_finale"
        )

        var heatLaunchedId: String? = null
        var ultraLaunchedId: String? = null
        var watchedToggledId: String? = null
        var openedPersonId: Int? = null
        var syncedCount = 0

        val castSnapshot = PreviewMetadataSnapshot(
            mainCast = listOf(
                EpisodeCastMember(id = 16483, name = "Sylvester Stallone", character = "Dwight Manfredi", profileUrl = null, order = 0),
                EpisodeCastMember(id = 41091, name = "Martin Starr", character = "Bodhi", profileUrl = null, order = 1)
            ),
            overview = "Show overview"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        calendarWeekStartIso = "2026-12-07",
                        traktCalendar = listOf(tulsaEp8, tulsaEp9),
                        watchedEpisodeKeys = setOf("tv_153312_s1_e8"),
                        previewCastCache = mapOf("tv_153312" to castSnapshot),
                        unifiedWatchlists = listOf(
                            UnifiedWatchlistSummary(
                                id = "wl_1",
                                cleanName = "Favorites",
                                rawName = "Favorites",
                                itemCount = 5,
                                source = "local"
                            )
                        )
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = { syncedCount++ },
                    onWatchHeatVod = { heatLaunchedId = it.id },
                    onWatchVodUltra = { ultraLaunchedId = it.id },
                    onToggleEntryWatched = { watchedToggledId = it.id },
                    onOpenPersonProfile = { id, _, _ -> openedPersonId = id },
                    todayOverride = LocalDate.of(2026, 12, 8)
                )
            }
        }
        composeRule.waitForIdle()

        // Top focused preview panel defaults to Today's lead unwatched episode (S01E09 Happy Trails)
        composeRule.onNodeWithTag("calendar_focused_preview_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_poster").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_preview_parent_title").assertTextContains("TULSA KING")
        composeRule.onNodeWithTag("calendar_preview_headline").assertTextContains("S01 : E09 Happy Trails")
        composeRule.onNodeWithTag("calendar_preview_cast_row").assertIsDisplayed()

        // Clicking a Main Cast chip opens Cast/Crew profile
        composeRule.onNodeWithTag("calendar_preview_cast_chip_16483").performClick()
        assertEquals(16483, openedPersonId)

        // Quick-action buttons trigger Heat VOD, VOD Ultra, and Mark Watched
        composeRule.onNodeWithTag("calendar_preview_watch_heat_vod").performClick()
        composeRule.onNodeWithTag("calendar_preview_watch_vod_ultra").performClick()
        composeRule.onNodeWithTag("calendar_preview_mark_watched").performClick()
        assertEquals("tulsa_s1e9", heatLaunchedId)
        assertEquals("tulsa_s1e9", ultraLaunchedId)
        assertEquals("tulsa_s1e9", watchedToggledId)

        // Control strip exposes Sync, Watchlist, Key Episodes, and 3-way Watched full label
        composeRule.onNodeWithTag("calendar_toggle_watched").assertTextContains("Show Watched")
        composeRule.onNodeWithTag("calendar_toggle_premieres_finales").assertTextContains("Key Episodes")
        composeRule.onNodeWithTag("calendar_sync_button").performClick()
        assertEquals(1, syncedCount)

        // Grouped same-show card shows numeric overflow badge ("2")
        composeRule.onNodeWithTag("calendar_group_count_tulsa_s1e9", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `TraktFiltersDrawerOverlay renders All label and multi-select Streaming Services section`() {
        var currentFilters by mutableStateOf(EmberFilters())

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = currentFilters,
                    mode = "simple",
                    hasDefaultFilterSaved = false,
                    availableStreamingServices = StreamingServiceCatalog.buildAvailableOptions(listOf("CBS")),
                    onModeChange = {},
                    onUpdateFilters = { transform -> currentFilters = transform(currentFilters) },
                    onClearAll = { currentFilters = EmberFilters() },
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Standardized "All" label (not "All Media")
        composeRule.onNodeWithTag("trakt_filter_type_all").assertTextContains("All")
        composeRule.onNodeWithTag("trakt_filter_row_streaming_services").assertIsDisplayed()

        // Open Streaming Services dropdown popup and multi-select Netflix + CBS
        composeRule.onNodeWithTag("trakt_filter_services_dropdown_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_services_popup_list").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_service_netflix").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_services_popup_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("trakt_filter_service_cbs"))
        composeRule.onNodeWithTag("trakt_filter_service_cbs").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Netflix", "CBS"), currentFilters.services)

        // Clear button resets Streaming Services
        composeRule.onNodeWithTag("trakt_filter_services_clear_button").performClick()
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), currentFilters.services)
    }

    @Test
    fun `EpisodeDetailOverlay uses coordinated Mark Watched and Watched labels`() {
        val detail = EpisodeDetailUiModel(
            showMediaKey = "tv_153312",
            showTmdbId = 153312,
            showTitle = "Tulsa King",
            seasonNumber = 1,
            episodeNumber = 9,
            episodeCode = "S01E09",
            title = "Happy Trails",
            overview = "Dwight faces his past.",
            stillUrl = null,
            originalAirDate = "Jan 8, 2023",
            rawAirDate = "2023-01-08",
            runtimeMinutes = 42,
            tmdbRating = "8.4",
            imdbRating = "8.5",
            imdbVotes = "3.2K",
            metascore = "",
            rottenTomatoes = "",
            episodeImdbId = "",
            cast = emptyList(),
            guestStars = emptyList(),
            reviews = emptyList(),
            isWatched = true,
            lastWatchedDate = "2026-12-08",
            percentComplete = 100,
            progressFraction = 1f
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EpisodeDetailOverlay(
                    detail = detail,
                    canLaunchHeatVod = true,
                    canLaunchVodUltra = true,
                    onClose = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onToggleWatched = {},
                    onPreviousEpisode = {},
                    onNextEpisode = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Coordinated naming: watched state shows "Watched" instead of "Mark Unwatched"
        composeRule.onNodeWithTag("episode_detail_toggle_watched").assertTextContains("Watched")
        assertEquals(0, composeRule.onAllNodesWithTag("Mark Unwatched").fetchSemanticsNodes().size)
    }
}
