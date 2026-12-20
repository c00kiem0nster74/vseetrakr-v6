package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.EmberCalendarSection
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class TraktCalendarWeeklyAgendaRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `TraktHubManager fetchCalendarWeek queries 7-day shows and movies extended=full endpoints and parses rich metadata`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()
        prefs.saveTraktTokens(
            accessToken = "test_access_token",
            refreshToken = "test_refresh_token",
            expiresAtSec = (System.currentTimeMillis() / 1000L) + 3600L
        )
        prefs.setTraktSyncEnabled(true)
        val requestedUrls = mutableListOf<String>()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requestedUrls.add(url)
                val bodyJson = when {
                    url.contains("/calendars/my/shows/2026-10-12/7?extended=full") -> """
                        [
                          {
                            "first_aired": "2026-10-14T01:00:00.000Z",
                            "episode": {
                              "season": 2,
                              "number": 1,
                              "title": "Hello, Ms. Cobel",
                              "episode_type": "season_premiere",
                              "overview": "Mark returns to Lumon under startling new terms.",
                              "runtime": 54,
                              "rating": 8.9
                            },
                            "show": {
                              "title": "Severance",
                              "network": "Apple TV+",
                              "ids": { "trakt": 158947, "tmdb": 95396, "imdb": "tt11280740", "slug": "severance" }
                            }
                          },
                          {
                            "first_aired": "2026-10-18T02:00:00.000Z",
                            "episode": {
                              "season": 1,
                              "number": 8,
                              "title": "The Final Hour",
                              "episode_type": "season_finale",
                              "overview": "Everything converges in the season finale.",
                              "runtime": 62,
                              "rating": 9.2
                            },
                            "show": {
                              "title": "The Penguin",
                              "network": "HBO",
                              "ids": { "trakt": 200100, "tmdb": 194764, "imdb": "tt15435876", "slug": "the-penguin" }
                            }
                          }
                        ]
                    """.trimIndent()
                    url.contains("/calendars/my/movies/2026-10-12/7?extended=full") -> """
                        [
                          {
                            "released": "2026-10-16",
                            "movie": {
                              "title": "Dune Messiah",
                              "tagline": "The desert remembers.",
                              "overview": "Paul Atreides confronts the consequences of his jihad.",
                              "runtime": 155,
                              "certification": "PG-13",
                              "rating": 8.7,
                              "ids": { "trakt": 500111, "tmdb": 999888, "imdb": "tt999888", "slug": "dune-messiah" }
                            }
                          }
                        ]
                    """.trimIndent()
                    else -> "[]"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val auth = TraktAuthManager(
            prefs = prefs,
            client = mockClient,
            apiBaseUrl = "https://api.trakt.test",
            clientIdProvider = { "test_client_id" },
            clientSecretProvider = { "test_client_secret" }
        )
        val hub = TraktHubManager(authManager = auth, client = mockClient, apiBaseUrl = "https://api.trakt.test")

        val entries = hub.fetchCalendarWeek(
            weekStartIso = "2026-10-12",
            includeMovies = true,
            todayDate = LocalDate.of(2026, 10, 15)
        )

        assertTrue(requestedUrls.any { it.endsWith("/calendars/my/shows/2026-10-12/7?extended=full") })
        assertTrue(requestedUrls.any { it.endsWith("/calendars/my/movies/2026-10-12/7?extended=full") })
        assertEquals(3, entries.size)

        val severance = entries.first { it.title == "Severance" }
        assertEquals("Apple TV+", severance.network)
        assertEquals("S02E01", severance.codeLabel)
        assertTrue(severance.isPremiere)
        assertFalse(severance.isFinale)
        assertEquals("SEASON PREMIERE", severance.premiereOrFinaleLabel)
        assertTrue(severance.airTimeLabel.isNotBlank())

        val penguin = entries.first { it.title == "The Penguin" }
        assertEquals("HBO", penguin.network)
        assertTrue(penguin.isFinale)
        assertEquals("SEASON FINALE", penguin.premiereOrFinaleLabel)

        val dune = entries.first { it.title == "Dune Messiah" }
        assertEquals(MediaType.MOVIE, dune.mediaType)
        assertEquals("Release", dune.airTimeLabel)
        assertTrue(dune.network.contains("PG-13"))

        assertEquals("1:00 AM", TraktHubManager.formatTraktAirTime("2026-10-14T01:00:00.000Z", ZoneOffset.UTC))
    }

    @Test
    fun `CalendarWeekEngine formats active range and applies Media Type, Watched, Premieres-Finales, and global CAM filters`() {
        val weekMonday = LocalDate.of(2024, 10, 14) // Mon, Oct 14 - Sun, Oct 20
        assertEquals("Mon, Oct 14 - Sun, Oct 20", CalendarWeekEngine.formatActiveWeekRange(weekMonday))
        assertEquals(7, CalendarWeekEngine.weekDates(weekMonday).size)

        val sample = listOf(
            CalendarEntry(
                id = "ep_premiere",
                mediaKey = "tv_100",
                title = "Severance",
                mediaType = MediaType.SHOW,
                tmdbId = 100,
                seasonNumber = 2,
                episodeNumber = 1,
                episodeTitle = "Premiere Ep",
                airDate = "2024-10-14",
                airTimeLabel = "9:00 PM",
                network = "Apple TV+",
                isPremiere = true,
                episodeType = "season_premiere",
                isWatched = true
            ),
            CalendarEntry(
                id = "ep_regular",
                mediaKey = "tv_200",
                title = "Slow Horses",
                mediaType = MediaType.SHOW,
                tmdbId = 200,
                seasonNumber = 4,
                episodeNumber = 3,
                episodeTitle = "Mid Episode",
                airDate = "2024-10-16",
                airTimeLabel = "8:00 PM",
                network = "Apple TV+"
            ),
            CalendarEntry(
                id = "mov_clean",
                mediaKey = "movie_300",
                title = "Anora",
                mediaType = MediaType.MOVIE,
                tmdbId = 300,
                airDate = "2024-10-18",
                airTimeLabel = "Release",
                network = "Theatrical",
                hasVodUltra = true
            ),
            CalendarEntry(
                id = "mov_cam",
                mediaKey = "movie_400",
                title = "Leaked Blockbuster [HDCAM]",
                mediaType = MediaType.MOVIE,
                tmdbId = 400,
                airDate = "2024-10-19",
                isCam = true
            )
        )

        // Global CAM filter ON automatically excludes CAM movie
        val noCam = CalendarWeekEngine.filterForWeek(
            entries = sample,
            weekMonday = weekMonday,
            mediaTypeFilter = "all",
            showWatched = true,
            premieresFinalesOnly = false,
            hideCam = true
        )
        assertEquals(listOf("ep_premiere", "ep_regular", "mov_clean"), noCam.map { it.id })

        // Hide Watched removes ep_premiere
        val hideWatched = CalendarWeekEngine.filterForWeek(
            entries = sample,
            weekMonday = weekMonday,
            mediaTypeFilter = "all",
            showWatched = false,
            premieresFinalesOnly = false,
            hideCam = true
        )
        assertEquals(listOf("ep_regular", "mov_clean"), hideWatched.map { it.id })

        // Premieres/Finales Only keeps only ep_premiere
        val premieresOnly = CalendarWeekEngine.filterForWeek(
            entries = sample,
            weekMonday = weekMonday,
            mediaTypeFilter = "all",
            showWatched = true,
            premieresFinalesOnly = true,
            hideCam = true
        )
        assertEquals(listOf("ep_premiere"), premieresOnly.map { it.id })

        // Movies only keeps only mov_clean (since CAM is filtered)
        val moviesOnly = CalendarWeekEngine.filterForWeek(
            entries = sample,
            weekMonday = weekMonday,
            mediaTypeFilter = "movies",
            showWatched = true,
            premieresFinalesOnly = false,
            hideCam = true
        )
        assertEquals(listOf("mov_clean"), moviesOnly.map { it.id })
    }

    @Test
    fun `EmberCalendarSection renders 7-Column Weekly Grid, Day-Grouped Agenda, filters, Heat-Ultra badges, and live D-pad preview`() {
        val entries = listOf(
            CalendarEntry(
                id = "ep_mon",
                mediaKey = "tv_95396",
                title = "Severance",
                mediaType = MediaType.SHOW,
                tmdbId = 95396,
                traktId = 158947,
                seasonNumber = 2,
                episodeNumber = 1,
                episodeTitle = "Hello, Ms. Cobel",
                overview = "Mark discovers Lumon's new floor.",
                airDate = "2024-10-14",
                airTimeLabel = "9:00 PM",
                network = "Apple TV+",
                backdropUrl = "https://image.tmdb.org/t/p/w780/sev_backdrop.jpg",
                isPremiere = true,
                episodeType = "season_premiere",
                isWatched = true,
                hasHeatVod = true,
                hasVodUltra = true
            ),
            CalendarEntry(
                id = "mov_fri",
                mediaKey = "movie_888",
                title = "Smile 2",
                mediaType = MediaType.MOVIE,
                tmdbId = 888,
                traktId = 777,
                overview = "A pop star faces a terrifying curse.",
                airDate = "2024-10-18",
                airTimeLabel = "Release",
                network = "Theatrical • R",
                backdropUrl = "https://image.tmdb.org/t/p/w780/smile_backdrop.jpg",
                hasVodUltra = true
            ),
            CalendarEntry(
                id = "mov_cam_sat",
                mediaKey = "movie_999",
                title = "Early Rip (CAM)",
                mediaType = MediaType.MOVIE,
                tmdbId = 999,
                airDate = "2024-10-19",
                isCam = true
            )
        )
        var openedEntry: CalendarEntry? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberCalendarSection(
                    state = EmberUiState(
                        isTraktConnected = true,
                        calendarWeekStartIso = "2024-10-14",
                        filters = EmberFilters(hideCam = true),
                        traktCalendar = entries
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = { openedEntry = it },
                    todayOverride = LocalDate.of(2024, 10, 16)
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Control Top Bar & Active Range ("Mon, Oct 14 - Sun, Oct 20") + CAM filtered indicator
        composeRule.onNodeWithTag("calendar_control_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_prev_week").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_today").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_next_week").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_active_range").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_cam_filtered_badge").assertDoesNotExist()

        // 2. 7-Column Weekly Grid (Mon..Sun) with watched checkmark, Heat VOD / VOD Ultra badges, and CAM excluded
        composeRule.onNodeWithTag("calendar_weekly_grid").assertIsDisplayed()
        listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun").forEach { day ->
            composeRule.onNodeWithTag("calendar_grid_col_$day").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_watched_badge_ep_mon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_heat_vod_ep_mon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_vod_ultra_ep_mon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_flag_ep_mon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_mov_fri").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_cam_sat").fetchSemanticsNodes().size)

        // 3. No preview banner/images; grid extends cleanly to bottom and clicking opens EmberTitleOverlay
        composeRule.onNodeWithTag("calendar_live_preview_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("trakt_calendar_mov_fri").performClick()
        composeRule.waitForIdle()
        assertEquals("mov_fri", openedEntry?.id)

        // 4. Cycle 3-way Watched filter: Show Watched -> Hide Watched -> Show Only Watched -> Show Watched
        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_ep_mon").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("trakt_calendar_mov_fri").assertIsDisplayed()

        // 2nd click -> Show Only Watched (shows ep_mon, hides unwatched mov_fri)
        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_fri").fetchSemanticsNodes().size)

        // 3rd click -> back to Show Watched (both ep_mon and mov_fri visible)
        composeRule.onNodeWithTag("calendar_toggle_watched").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_mov_fri").assertIsDisplayed()

        // 5. Switch to Day-Grouped Agenda -> text-only cards without backdrop images appear
        composeRule.onNodeWithTag("calendar_view_agenda").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_agenda_list").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_agenda_header_2024-10-14").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_agenda_backdrop_ep_mon", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("calendar_agenda_list")
            .performScrollToNode(hasTestTag("trakt_calendar_mov_fri"))
        composeRule.onNodeWithTag("calendar_agenda_header_2024-10-18").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_mov_fri").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_agenda_backdrop_mov_fri", useUnmergedTree = true).assertDoesNotExist()

        // 6. Toggle Premieres/Finales Only -> keeps Severance premiere, hides regular movie
        composeRule.onNodeWithTag("calendar_toggle_premieres_finales").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("trakt_calendar_mov_fri").fetchSemanticsNodes().size)
    }
}
