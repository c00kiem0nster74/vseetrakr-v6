package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.FullCatalogPaginationEngine
import com.example.ember.HomeRailConfigItem
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.MediaTypeSegmentedPills
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.flow.first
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
class GlobalMediaTypeAndWatchedRulesRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun defaultStartupMediaTypeIsShowsAndPersistsInDataStore() = runBlocking {
        val defaultState = EmberUiState()
        assertEquals(MediaType.SHOW, defaultState.activeMediaType)
        assertEquals("show", defaultState.activeMediaTypeKey)
        assertEquals("show", defaultState.filters.type)
        assertEquals("show", defaultState.discoverMediaType)
        assertEquals("show", defaultState.discoverFilters.type)
        assertEquals("shows", defaultState.calendarMediaType)

        val prefs = UserPreferencesDataStore(ApplicationProvider.getApplicationContext())
        assertEquals(MediaType.SHOW, prefs.activeMediaTypeFlow.first())

        prefs.setActiveMediaType(MediaType.MOVIE)
        assertEquals(MediaType.MOVIE, prefs.getActiveMediaType())

        prefs.setActiveMediaType(MediaType.SHOW)
        assertEquals(MediaType.SHOW, prefs.getActiveMediaType())
    }

    @Test
    fun mediaTypeTogglesOmitAllOptionAndSwitchStrictlyBetweenShowsAndMovies() {
        var selectedPill: String? = "show"
        composeRule.setContent {
            VSeeTrakrTheme {
                MediaTypeSegmentedPills(
                    selectedType = selectedPill,
                    onSelectType = { selectedPill = it }
                )
            }
        }

        composeRule.onNodeWithTag("basic_filter_pills").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_shows", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_all", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag("basic_filter_pills").performClick()
        assertEquals("movie", selectedPill)
        composeRule.onNodeWithTag("basic_filter_pills").performClick()
        assertEquals("show", selectedPill)
    }

    @Test
    fun calendarOmitsAllModeAndNeverMixesShowsAndMovies() {
        val monday = LocalDate.of(2026, 12, 14)
        val entries = listOf(
            CalendarEntry(
                id = "show_1",
                mediaKey = "show/95396",
                title = "Severance",
                mediaType = MediaType.SHOW,
                airDate = "2026-12-15",
                tmdbId = 95396,
                seasonNumber = 2,
                episodeNumber = 1,
                episodeTitle = "Hello Ms. Cobel"
            ),
            CalendarEntry(
                id = "movie_1",
                mediaKey = "movie/12345",
                title = "Dune: Messiah",
                mediaType = MediaType.MOVIE,
                airDate = "2026-12-15",
                tmdbId = 12345
            )
        )

        // Default / "shows" / legacy "all" -> strictly TV Shows only (no combined calendar)
        val showsFiltered = CalendarWeekEngine.filterForWeek(
            entries = entries,
            weekMonday = monday,
            mediaTypeFilter = "shows"
        )
        assertEquals(listOf("show_1"), showsFiltered.map { it.id })

        val legacyAllFiltered = CalendarWeekEngine.filterForWeek(
            entries = entries,
            weekMonday = monday,
            mediaTypeFilter = "all"
        )
        assertEquals(listOf("show_1"), legacyAllFiltered.map { it.id })

        val moviesFiltered = CalendarWeekEngine.filterForWeek(
            entries = entries,
            weekMonday = monday,
            mediaTypeFilter = "movies"
        )
        assertEquals(listOf("movie_1"), moviesFiltered.map { it.id })

        // UI verification: Calendar header has Shows & Movies only (no All chip)
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        activeMediaType = MediaType.SHOW,
                        calendarMediaType = "shows",
                        calendarWeekStartIso = "2026-12-14",
                        traktCalendar = entries
                    ),
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onOpenSettings = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = monday
                )
            }
        }
        composeRule.onNodeWithTag("calendar_media_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_media_shows", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_media_movies", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_media_all", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun traktFiltersDrawerOmitsAllMediaTypeOption() {
        var latestFilters = EmberFilters(type = "show")
        composeRule.setContent {
            VSeeTrakrTheme {
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = latestFilters,
                    mode = "simple",
                    onModeChange = {},
                    onUpdateFilters = { transform -> latestFilters = transform(latestFilters) },
                    onClearAll = {},
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = {}
                )
            }
        }
        composeRule.onNodeWithTag("trakt_filter_type_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_type_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_filter_type_all").assertDoesNotExist()
    }

    @Test
    fun fullCatalogPaginationAndBuiltInRailsScopeStrictlyToActiveMediaType() = runBlocking {
        // Built-in rail compatibility: movie rails hidden in Shows mode, TV rails hidden in Movies mode
        assertTrue(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_POPULAR_TV, "show"))
        assertFalse(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_POPULAR_MOVIES, "show"))
        assertTrue(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_POPULAR_MOVIES, "movie"))
        assertFalse(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_POPULAR_TV, "movie"))
        assertTrue(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS, "show"))
        assertTrue(HomeRailConfigItem.isRailCompatibleWithMediaType(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS, "movie"))

        // Discover top bar omits In Theatres Now for Shows, includes for Movies
        assertFalse(DiscoverCategory.IN_THEATRES_NOW in DiscoverCategory.topBarCategories("show"))
        assertTrue(DiscoverCategory.IN_THEATRES_NOW in DiscoverCategory.topBarCategories("movie"))

        val mixedPages = mapOf(
            1 to EmberSearchResponse(
                page = 1,
                per = 2,
                total = 4,
                results = listOf(
                    EmberCard(key = "tv_1", type = "show", title = "Show One"),
                    EmberCard(key = "movie_1", type = "movie", title = "Movie One")
                )
            ),
            2 to EmberSearchResponse(
                page = 2,
                per = 2,
                total = 4,
                results = listOf(
                    EmberCard(key = "tv_2", type = "show", title = "Show Two"),
                    EmberCard(key = "movie_2", type = "movie", title = "Movie Two")
                )
            )
        )
        val cachedMixed = listOf(
            EmberCard(key = "tv_3", type = "show", title = "Cached Show"),
            EmberCard(key = "movie_3", type = "movie", title = "Cached Movie")
        )

        val showResult = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = "show",
            hideCam = true,
            cachedCatalogCards = cachedMixed,
            maxPages = 5,
            fetchPage = { page -> mixedPages[page] }
        )
        assertEquals(2, showResult.pagesFetched)
        assertTrue(showResult.mergedCards.isNotEmpty())
        assertTrue(showResult.mergedCards.all { it.isShow })
        assertEquals(setOf("tv_1", "tv_2", "tv_3"), showResult.mergedCards.map { it.key }.toSet())

        val movieResult = FullCatalogPaginationEngine.fetchAndMergeFullCatalog(
            mediaType = "movie",
            hideCam = true,
            cachedCatalogCards = cachedMixed,
            maxPages = 5,
            fetchPage = { page -> mixedPages[page] }
        )
        assertTrue(movieResult.mergedCards.all { !it.isShow })
        assertEquals(setOf("movie_1", "movie_2", "movie_3"), movieResult.mergedCards.map { it.key }.toSet())
    }

    @Test
    fun tvShowWatchedEvaluationRequiresAllAiredEpisodesAndNeverHidesDrillDownEpisodes() {
        val today = LocalDate.of(2026, 12, 14)
        val showKey = "show/500"

        // Case 1: 1 of 2 aired episodes watched -> NOT fully watched
        val partialEpisodes = listOf(
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 1),
                showMediaKey = showKey,
                seasonNumber = 1,
                episodeNumber = 1,
                airDate = "2026-12-01",
                isAvailable = true,
                isWatched = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 2),
                showMediaKey = showKey,
                seasonNumber = 1,
                episodeNumber = 2,
                airDate = "2026-12-08",
                isAvailable = true,
                isWatched = false
            )
        )
        assertFalse(WatchProgressRepository.isShowFullyWatched(partialEpisodes, today = today))

        // Case 2: All aired episodes watched, future unaired episode unwatched -> FULLY WATCHED
        val completedAiredWithFuture = listOf(
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 1),
                showMediaKey = showKey,
                seasonNumber = 1,
                episodeNumber = 1,
                airDate = "2026-12-01",
                isAvailable = true,
                isWatched = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 2),
                showMediaKey = showKey,
                seasonNumber = 1,
                episodeNumber = 2,
                airDate = "2026-12-08",
                isAvailable = true,
                isWatched = true
            ),
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 3),
                showMediaKey = showKey,
                seasonNumber = 1,
                episodeNumber = 3,
                airDate = "2026-12-25",
                isAvailable = true,
                isWatched = false
            )
        )
        assertTrue(WatchProgressRepository.isShowFullyWatched(completedAiredWithFuture, today = today))

        // Case 3: Stale traktWatchedShowKeys must NOT override Room showWatchedMap[showKey] == false
        val uiStateWithUnwatched = EmberUiState(
            showWatchedMap = mapOf(showKey to false),
            traktWatchedShowKeys = setOf(showKey, "tv_500")
        )
        assertFalse(showKey in uiStateWithUnwatched.watchedMediaKeys())
        assertFalse("tv_500" in uiStateWithUnwatched.watchedMediaKeys())

        // Case 4: EmberTitleOverlay renders ALL episodes in a season even when HIDE_WATCHED is active
        val showCard = EmberCard(
            key = "tv_500",
            type = "show",
            title = "The Bear",
            year = 2022
        )
        val season1 = EmberSeason(
            number = 1,
            episodes = listOf(
                EmberEpisode(episode = 1, title = "System", airDate = "2026-12-01"),
                EmberEpisode(episode = 2, title = "Hands", airDate = "2026-12-08")
            )
        )
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = EmberUiState(
                        filters = EmberFilters(type = "show", watchedFilter = WatchedFilterMode.HIDE_WATCHED),
                        activeCard = showCard,
                        activeDetail = EmberTitleDetail(card = showCard),
                        activeSeasons = listOf(season1),
                        selectedSeasonNumber = 1,
                        watchedEpisodes = setOf(1 to 1)
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }
        // Both watched Episode 1 ("System") and unwatched Episode 2 ("Hands") remain visible in drill-down!
        composeRule.onNodeWithText("System", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Hands", substring = true).assertIsDisplayed()
    }
}
