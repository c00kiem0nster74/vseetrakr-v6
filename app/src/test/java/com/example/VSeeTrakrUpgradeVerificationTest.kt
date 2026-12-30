package com.example

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.VodBounceDecision
import com.example.autopilot.VodBounceRetryManager
import com.example.autopilot.VodBounceTarget
import com.example.data.repository.GeminiRecommendationEngine
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchHistorySeed
import com.example.diagnostics.DebugLogBuffer
import com.example.ember.EmberCard
import com.example.ember.ui.AuthDebugLogPanel
import com.example.ember.ui.CalendarItemActionMenuDialog
import com.example.ember.ui.CalendarWeekEngine
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import com.example.ui.theme.formatImdbRatingWithVotes
import com.example.ui.theme.isTheatricalOnlyMovie
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-land-tvdpi")
class VSeeTrakrUpgradeVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        VodBounceRetryManager.clear()
        DebugLogBuffer.clear()
    }

    @Test
    fun imdbRatingFormatterOmitsLiteralImdbAndIncludesCompactVotes() {
        val formatted = formatImdbRatingWithVotes("IMDb 8.7", "142,340")
        assertEquals("8.7 (142.3K)", formatted)
        assertFalse(formatted.contains("IMDb", ignoreCase = true))

        val millions = formatImdbRatingWithVotes("9.1", "2,450,000")
        assertEquals("9.1 (2.5M)", millions)
        assertFalse(millions.contains("IMDb", ignoreCase = true))

        val ratingOnly = formatImdbRatingWithVotes("7.8", "")
        assertEquals("7.8", ratingOnly)
    }

    @Test
    fun theatricalOnlyMovieRuleMatchesNonVodTheatricalMoviesOnly() {
        assertTrue(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = false,
                catalogStatus = "In Theaters"
            )
        )
        assertTrue(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = false,
                isTheatreCategory = true
            )
        )
        assertFalse(
            isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = true,
                catalogStatus = "In Theaters"
            )
        )
        assertFalse(
            isTheatricalOnlyMovie(
                isShow = true,
                availableOnVseeBox = false,
                isTheatreCategory = true
            )
        )
    }

    @Test
    fun geminiPromptCombinesRatedWatchlistAndWatchedAndParserFiltersCleanly() {
        val seeds = listOf(
            WatchHistorySeed(
                tmdbId = 101,
                isShow = true,
                title = "Severance",
                genres = listOf("Sci-Fi", "Thriller"),
                sourceCategory = "rated",
                personalRating = 4
            ),
            WatchHistorySeed(
                tmdbId = 102,
                isShow = true,
                title = "Silo",
                genres = listOf("Sci-Fi"),
                sourceCategory = "watchlist",
                personalRating = null
            ),
            WatchHistorySeed(
                tmdbId = 103,
                isShow = true,
                title = "Dark",
                genres = listOf("Mystery"),
                sourceCategory = "watched",
                personalRating = null
            )
        )

        val prompt = GeminiRecommendationEngine.buildRecommendationPrompt(
            history = seeds,
            mediaTypeFilter = "show",
            limit = 12
        )
        assertTrue(prompt.contains("HIGHLY RATED BY USER"))
        assertTrue(prompt.contains("Severance (TV Show) [Rated 4/4]"))
        assertTrue(prompt.contains("ON USER'S WATCHLIST"))
        assertTrue(prompt.contains("Silo (TV Show)"))
        assertTrue(prompt.contains("PREVIOUSLY WATCHED"))
        assertTrue(prompt.contains("Dark (TV Show)"))
        assertTrue(prompt.contains("Recommend ONLY TV shows"))

        val rawJson = """
            ```json
            {
              "recommendations": [
                {"title": "Severance", "year": 2022, "mediaType": "show"},
                {"title": "Devs", "year": 2020, "mediaType": "show"},
                {"title": "Ex Machina", "year": 2014, "mediaType": "movie"},
                {"title": "Counterpart", "year": 2017, "mediaType": "show"}
              ]
            }
            ```
        """.trimIndent()

        val parsed = GeminiRecommendationEngine.parseGeminiRecommendationsJson(
            rawJson = rawJson,
            mediaTypeFilter = "show",
            limit = 10,
            excludedTitlesLower = setOf("severance")
        )
        assertEquals(2, parsed.size)
        assertEquals("Devs", parsed[0].first)
        assertEquals(2020, parsed[0].second)
        assertTrue(parsed[0].third)
        assertEquals("Counterpart", parsed[1].first)
    }

    @Test
    fun catalogCrossReferencerMatchesCamelCaseAndPreservesSparseCuratedRails() {
        val catalogCard = EmberCard(
            key = "show/999",
            type = "show",
            title = "Binnel Anders",
            year = 2026,
            availableOnVseeBox = true
        )
        val index = VSeeBoxCatalogCrossReferencer.buildIndex(listOf(catalogCard))

        val matched = VSeeBoxCatalogCrossReferencer.findMatchByTitle(
            title = "BinnelAnders",
            isShow = true,
            year = 2026,
            index = index
        )
        assertNotNull(matched)
        assertEquals("show/999", matched?.key)

        val sparseCurated = listOf(
            EmberCard(key = "movie/1", type = "movie", title = "Hallmark Romance A", year = 2025, availableOnVseeBox = false),
            EmberCard(key = "movie/2", type = "movie", title = "Hallmark Romance B", year = 2025, availableOnVseeBox = false)
        )
        val strictFiltered = VSeeBoxCatalogCrossReferencer.applyBrowseVodAvailabilityGate(
            cards = sparseCurated,
            index = index,
            preserveUnmatchedWhenSparse = false
        )
        assertTrue(strictFiltered.isEmpty())

        val preservedSparse = VSeeBoxCatalogCrossReferencer.applyBrowseVodAvailabilityGate(
            cards = sparseCurated,
            index = index,
            preserveUnmatchedWhenSparse = true,
            minMatchedThreshold = 4
        )
        assertEquals(2, preservedSparse.size)
    }

    @Test
    fun calendarVodGateRejectsUnavailableFutureTvShowAndExemptsMovies() {
        val testToday = java.time.LocalDate.of(2026, 5, 1)
        val unavailableFutureShow = CalendarEntry(
            id = "tv_future_1",
            mediaKey = "tv_8888",
            title = "BinnelAnders",
            mediaType = MediaType.SHOW,
            airDate = "2026-05-10",
            seasonNumber = 1,
            episodeNumber = 1,
            vodApps = emptyList()
        )
        val futureMovie = CalendarEntry(
            id = "movie_future_1",
            mediaKey = "movie_9999",
            title = "Summer Blockbuster",
            mediaType = MediaType.MOVIE,
            airDate = "2026-05-12",
            vodApps = emptyList()
        )
        val watchlistShow = unavailableFutureShow.copy(
            id = "tv_watchlist_1",
            mediaKey = "tv_7777",
            title = "Watchlisted Future Show"
        )

        val emptyIndex = VSeeBoxCatalogCrossReferencer.buildIndex(emptyList())
        assertFalse(
            CalendarWeekEngine.passesVodAvailabilityGate(
                entry = unavailableFutureShow,
                today = testToday,
                roomVodAvailabilityKeys = setOf(1234 to true),
                vodCatalogIndex = emptyIndex,
                watchlistMediaKeys = setOf("tv_7777")
            )
        )
        assertTrue(
            CalendarWeekEngine.passesVodAvailabilityGate(
                entry = futureMovie,
                today = testToday,
                roomVodAvailabilityKeys = setOf(1234 to true),
                vodCatalogIndex = emptyIndex,
                watchlistMediaKeys = emptySet()
            )
        )
        assertTrue(
            CalendarWeekEngine.passesVodAvailabilityGate(
                entry = watchlistShow,
                today = testToday,
                roomVodAvailabilityKeys = setOf(1234 to true),
                vodCatalogIndex = emptyIndex,
                watchlistMediaKeys = setOf("tv_7777")
            )
        )

        // When the show IS present in VOD catalog under spaced alias, camelCase entry passes.
        val matchingIndex = VSeeBoxCatalogCrossReferencer.buildIndex(
            listOf(
                EmberCard(
                    key = "show/8888",
                    type = "show",
                    title = "Binnel Anders",
                    year = 2026,
                    availableOnVseeBox = true
                )
            )
        )
        assertTrue(
            CalendarWeekEngine.passesVodAvailabilityGate(
                entry = unavailableFutureShow,
                today = testToday,
                roomVodAvailabilityKeys = setOf(1234 to true),
                vodCatalogIndex = matchingIndex,
                watchlistMediaKeys = emptySet()
            )
        )
    }

    @Test
    fun vodBounceRetryManagerRetriesUpToThreeTimesThenReturnsToApp() {
        val ownPkg = "com.aistudio.vseetrakr.kxmpzq"
        val target = VodBounceTarget(
            targetPackage = HeatVodLauncher.HEAT_VOD,
            contentId = "heat_42",
            title = "Test Movie",
            isShow = false,
            year = 2025,
            autoPlay = true
        )
        var now = 10_000L
        VodBounceRetryManager.recordLaunch(target, nowMs = now)

        // Normal PlayActivity transition is ignored
        now += 500L
        assertEquals(
            VodBounceDecision.Ignore,
            VodBounceRetryManager.onWindowTransition(
                foregroundPackage = HeatVodLauncher.HEAT_VOD,
                className = "com.chuangkevideo.PlayActivity",
                ownPackage = ownPkg,
                nowMs = now
            )
        )

        // Bounce #1 -> Retry(1/3)
        now += 1_000L
        val d1 = VodBounceRetryManager.onWindowTransition(
            foregroundPackage = HeatVodLauncher.HEAT_VOD,
            className = "com.chuangkevideo.MainActivity",
            ownPackage = ownPkg,
            nowMs = now
        )
        assertTrue(d1 is VodBounceDecision.Retry)
        assertEquals(1, (d1 as VodBounceDecision.Retry).attempt)

        // Bounce #2 -> Retry(2/3)
        now += 1_000L
        val d2 = VodBounceRetryManager.onWindowTransition(
            foregroundPackage = HeatVodLauncher.HEAT_VOD,
            className = "com.chuangkevideo.MainActivity",
            ownPackage = ownPkg,
            nowMs = now
        )
        assertTrue(d2 is VodBounceDecision.Retry)
        assertEquals(2, (d2 as VodBounceDecision.Retry).attempt)

        // Bounce #3 -> Retry(3/3)
        now += 1_000L
        val d3 = VodBounceRetryManager.onWindowTransition(
            foregroundPackage = "com.google.android.tvlauncher",
            className = "com.google.android.tvlauncher.MainActivity",
            ownPackage = ownPkg,
            nowMs = now
        )
        assertTrue(d3 is VodBounceDecision.Retry)
        assertEquals(3, (d3 as VodBounceDecision.Retry).attempt)

        // Bounce #4 -> ReturnToApp after exhausting 3 retries
        now += 1_000L
        val d4 = VodBounceRetryManager.onWindowTransition(
            foregroundPackage = HeatVodLauncher.HEAT_VOD,
            className = "com.chuangkevideo.MainActivity",
            ownPackage = ownPkg,
            nowMs = now
        )
        assertTrue(d4 is VodBounceDecision.ReturnToApp)
        assertEquals(3, (d4 as VodBounceDecision.ReturnToApp).totalAttempts)
        assertEquals(null, VodBounceRetryManager.activeTarget())
    }

    @Test
    fun calendarActionMenuOpensWithNeutralFocusAndNoPreselectedOption() {
        val sampleEntry = CalendarEntry(
            id = "cal_1",
            mediaKey = "tv_100",
            title = "Severance",
            mediaType = MediaType.SHOW,
            airDate = "2026-03-14",
            seasonNumber = 2,
            episodeNumber = 5,
            episodeTitle = "Trojan's Horse"
        )
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                CalendarItemActionMenuDialog(
                    entry = sampleEntry,
                    isInWatchlist = false,
                    isWatched = false,
                    onToggleWatchlist = {},
                    onToggleWatched = {},
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("calendar_menu_neutral_focus_sink").assertIsFocused()
        composeRule.onNodeWithTag("calendar_menu_watchlist").assertIsNotFocused()
        composeRule.onNodeWithTag("calendar_menu_toggle_watched").assertIsNotFocused()
        composeRule.onNodeWithTag("calendar_menu_open_details").assertIsNotFocused()

        // Pressing Down moves focus to the first menu action chip intentionally
        composeRule.onNodeWithTag("calendar_menu_neutral_focus_sink").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_menu_watchlist").assertIsFocused()
    }

    @Test
    fun authDebugLogPanelDisplaysLiveAuthEventsAndErrorBanner() {
        DebugLogBuffer.clear()
        DebugLogBuffer.add("AUTH_DEBUG", "Fallback (NoCredentialException): no Google account on box")

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                AuthDebugLogPanel(
                    errorSummary = "Google Play Services account picker unavailable",
                    testTag = "test_auth_debug_panel"
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("test_auth_debug_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("test_auth_debug_panel_error_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Google Play Services account picker unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Sign-In Debug Log (1)").assertIsDisplayed()
    }
}
