package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.CastCrewProfileUiModel
import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.PersonAgeCalculator
import com.example.data.repository.PersonFilmographyCredit
import com.example.data.repository.WatchProgressSummary
import com.example.ember.ContinueWatchingSorter
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.CastCrewProfileOverlay
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.GlobalClockHeaderClearanceEnd
import com.example.ember.ui.GlobalWatchlistQuickActionDialog
import com.example.ember.ui.PersonalRatingChip
import com.example.ember.ui.ShowOverviewOverlay
import com.example.ember.ui.YouTubeEmbedConfig
import com.example.ember.ui.YouTubeEmbedOrigin
import com.example.ember.ui.YouTubeError153RecoveryState
import com.example.ui.BrandEmblemRole
import com.example.ui.ResolvedBrandEmblem
import com.example.ui.StyleKitIcons
import com.example.ui.components.safeRequestFocus
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class ConsolidatedTvUxAndPaginationRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeTopBarRemovesManageListsUsesIconsForMediaToggleAndEnforcesClockClearance() {
        assertTrue(
            "GlobalClockHeaderClearanceEnd should reserve >= 200dp for top-right clock pill",
            GlobalClockHeaderClearanceEnd >= 200.dp
        )
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolvedEmblem = StyleKitIcons.resolveEmblem(context, BrandEmblemRole.SLATE_SILVER)
        assertEquals(
            "Brand sidebar emblem must resolve to img_emblem_slate_silver",
            ResolvedBrandEmblem.Drawable(R.drawable.img_emblem_slate_silver),
            resolvedEmblem
        )

        var lastSelectedType: String? = "show"
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = EmberUiState(
                        homeRailConfigs = listOf(
                            HomeRailConfigItem(
                                railId = HomeRailConfigItem.BUILTIN_FULL_CATALOG,
                                name = "Full Catalog",
                                source = "curated",
                                sourceLabel = "Curated",
                                itemCount = 40,
                                isEnabled = true,
                                sortOrder = 0,
                                isBuiltinCurated = true
                            )
                        )
                    ),
                    onQueryChange = {},
                    onUpdateFilters = { transform ->
                        lastSelectedType = transform(com.example.ember.EmberFilters()).type
                    },
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Shows").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Movies").assertIsDisplayed()
        // Icon-only pills must not render "Shows" / "Movies" text labels inside the top bar
        assertEquals(0, composeRule.onAllNodesWithText("Shows").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Movies").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("filter_pill_movies").performClick()
        assertEquals("movie", lastSelectedType)
    }

    @Test
    fun ratingChipShowsRateOrStarScoreOnlyAndNeverDisplaysAdjacentHelpNote() {
        var score by mutableStateOf<Int?>(null)
        composeRule.setContent {
            VSeeTrakrTheme {
                PersonalRatingChip(
                    currentScore = score,
                    title = "Severance",
                    onSelectRating = { score = it },
                    compact = true,
                    testTag = "test_rating_chip"
                )
            }
        }

        // Unrated shows "Rate" and zero adjacent help note on focus
        composeRule.onNodeWithTag("test_rating_chip")
            .assertIsDisplayed()
            .assertTextContains("Rate")
            .requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_rating_chip_help_note").assertDoesNotExist()

        // Clicking opens picker dialog where full rating descriptions live
        composeRule.onNodeWithTag("test_rating_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_rating_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_rating_option_3").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Rated chip shows ONLY "3/4 ★" — no "Liked it", "Loved it", "Hated it", or adjacent help note
        composeRule.onNodeWithTag("test_rating_chip")
            .assertIsDisplayed()
            .assertTextContains("3/4 ★")
        composeRule.onNodeWithTag("test_rating_chip_help_note").assertDoesNotExist()
        assertEquals(0, composeRule.onAllNodesWithText("Liked it", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Loved it", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Hated it", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun episodeHeroRemovesWatchNextHeatUltraAndAlignsApprovedControlsLeftOfProgress() {
        val showCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            trailerKey = "xEQP4VVuyrY"
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            trailer = "xEQP4VVuyrY"
        )
        val season1 = EmberSeason(
            number = 1,
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Good News About Hell", heatId = "h1"),
                EmberEpisode(episode = 2, title = "Half Loop", heatId = "h2")
            )
        )
        val uiState = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = listOf(season1),
            selectedSeasonNumber = 1,
            activeWatchSummary = WatchProgressSummary(
                mediaKey = "show/95396",
                isShow = true,
                percentComplete = 50,
                progressFraction = 0.5f,
                watchedCount = 1,
                totalAiredCount = 2,
                unwatchedAiredCount = 1,
                currentEpisode = "S01E02",
                currentSeasonNumber = 1,
                currentEpisodeNumber = 2,
                originalAirDate = "Feb 18, 2022",
                isCaughtUp = false
            ),
            isHeatVodInstalled = true,
            isVodUltraInstalled = true
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = uiState,
                    onClose = {},
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onSearchHeatVod = {},
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleSeasonWatched = { _, _ -> },
                    onToggleAllSeasonsWatched = {}
                )
            }
        }

        // Watch Next on Heat / Ultra MUST NOT exist in the Episode hero bar
        composeRule.onNodeWithTag("watch_heat_vod_button").assertDoesNotExist()
        composeRule.onNodeWithTag("watch_vod_ultra_button").assertDoesNotExist()
        assertEquals(0, composeRule.onAllNodesWithText("Watch Next on Heat").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Watch Next on Ultra").fetchSemanticsNodes().size)

        // All approved controls exist in the unified hero row alongside the watch progress bar
        composeRule.onNodeWithTag("show_overview_info_button").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_trailer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("show_detail_personal_rating_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("season_dropdown_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_season_batch_button")
            .assertIsDisplayed()
            .assertTextContains("Mark Season As")
        composeRule.onNodeWithTag("show_hero_watch_progress_container").assertIsDisplayed()
    }

    @Test
    fun showOverviewOverlayPreservesSeriesLevelHeatAndUltraLaunchPaths() {
        var heatLaunched = false
        var ultraLaunched = false
        val showCard = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022)

        composeRule.setContent {
            VSeeTrakrTheme {
                ShowOverviewOverlay(
                    card = showCard,
                    detail = null,
                    state = EmberUiState(),
                    orderedMainCast = emptyList(),
                    onOpenPersonProfile = { _, _, _ -> },
                    onClose = {},
                    onWatchNextHeat = { heatLaunched = true },
                    onWatchNextUltra = { ultraLaunched = true }
                )
            }
        }

        composeRule.onNodeWithTag("show_overview_watch_heat_vod_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("show_overview_watch_vod_ultra_button").assertIsDisplayed().performClick()
        assertTrue(heatLaunched)
        assertTrue(ultraLaunched)
    }

    @Test
    fun youtubeError153RecoveryRetriesOnceWithValidOriginThenFallsBackToExternalYouTube() {
        val cleanId = YouTubeEmbedConfig.sanitizeVideoId("https://www.youtube.com/watch?v=xEQP4VVuyrY")
        assertEquals("xEQP4VVuyrY", cleanId)

        val html = YouTubeEmbedConfig.buildEmbedHtml(cleanId, YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE)
        assertTrue(html.contains("strict-origin-when-cross-origin"))
        assertTrue(html.contains("enablejsapi: 1"))
        assertTrue(html.contains("origin: 'https://www.youtube-nocookie.com'"))
        assertTrue(html.contains("VSeeTrakrYouTubeBridge.onPlayerError"))

        val initial = YouTubeError153RecoveryState()
        assertEquals(0, initial.attempt)
        assertEquals(YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE, initial.origin)
        assertFalse(initial.shouldFallbackToExternal)

        // First Error 153 retries ONCE using youtube.com origin
        val afterFirstError = initial.onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
        assertEquals(1, afterFirstError.attempt)
        assertEquals(YouTubeEmbedOrigin.YOUTUBE_STANDARD, afterFirstError.origin)
        assertFalse(afterFirstError.shouldFallbackToExternal)

        // Second Error 153 cleanly falls back to external YouTube intent
        val afterSecondError = afterFirstError.onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
        assertTrue(afterSecondError.shouldFallbackToExternal)
        assertEquals(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153, afterSecondError.lastErrorCode)
    }

    @Test
    fun actorDetailDrillDownComputesAgeAndDisplaysOptionalImdbExternalLink() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(70, PersonAgeCalculator.computeAge("1956-07-09", null, today))
        assertEquals(63, PersonAgeCalculator.computeAge("1951-07-21", "2014-08-11", today))
        assertEquals(null, PersonAgeCalculator.computeAge("", null, today))

        val profile = CastCrewProfileUiModel(
            personId = 31,
            imdbId = "nm0000158",
            name = "Tom Hanks",
            knownForDepartment = "Acting",
            biography = "American actor and filmmaker.",
            birthday = "Jul 9, 1956",
            age = 70,
            isDeceased = false,
            placeOfBirth = "Concord, California, USA",
            filmography = listOf(
                PersonFilmographyCredit(
                    tmdbId = 13,
                    mediaType = "movie",
                    title = "Forrest Gump",
                    year = 1994,
                    roleOrJob = "Forrest Gump"
                )
            )
        )
        assertEquals("https://www.imdb.com/name/nm0000158/", profile.imdbProfileUrl)

        composeRule.setContent {
            VSeeTrakrTheme {
                CastCrewProfileOverlay(
                    profile = profile,
                    state = EmberUiState(),
                    onClose = {},
                    onOpenTitle = {},
                    onToggleWatchlist = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("person_profile_age_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Age: 70").assertIsDisplayed()
        composeRule.onNodeWithTag("person_profile_imdb_link_button")
            .assertIsDisplayed()
            .assertTextContains("IMDb nm0000158")
        composeRule.onNodeWithText("American actor and filmmaker.").assertIsDisplayed()
    }

    @Test
    fun continueWatchingEnforces20PercentThresholdAndOffersManualResumeAndMarkWatchedOverrides() {
        assertEquals(0.20f, ContinueWatchingSorter.MIN_PARTIAL_PROGRESS_FRACTION, 0.0001f)
        assertEquals(0.20f, WatchSessionTracker.MIN_PAUSE_SCROBBLE_FRACTION, 0.0001f)

        // Movies: 19% excluded, 20% included, 96% excluded
        assertFalse(ContinueWatchingSorter.isMovieEligible(progress = 0.19f, isWatched = false))
        assertTrue(ContinueWatchingSorter.isMovieEligible(progress = 0.20f, isWatched = false))
        assertFalse(ContinueWatchingSorter.isMovieEligible(progress = 0.96f, isWatched = false))

        // Episodes: 19% not partially watched, 20% partially watched
        assertFalse(ContinueWatchingSorter.isShowPartiallyWatched(progress = 0.19f, watchedThreshold = 0.85f))
        assertTrue(ContinueWatchingSorter.isShowPartiallyWatched(progress = 0.20f, watchedThreshold = 0.85f))

        var resumeClicked = false
        var markWatchedClicked = false
        composeRule.setContent {
            VSeeTrakrTheme {
                GlobalWatchlistQuickActionDialog(
                    card = EmberCard(key = "movie/101", type = "movie", title = "Dune: Part Two", year = 2024),
                    isWatched = false,
                    isInWatchlist = false,
                    isInContinueWatching = true,
                    onToggleDefaultWatchlist = {},
                    onMarkWatched = { markWatchedClicked = true },
                    onResumeContinueWatching = { resumeClicked = true },
                    onOpenDetails = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("quick_action_resume_continue_watching").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("quick_action_mark_watched").assertIsDisplayed().performClick()
        assertTrue(resumeClicked)
        assertTrue(markWatchedClicked)
    }

    @Test
    fun catalogPaginationLoads40ItemChunksWithSwrCachingInFlightDedupAndRoomMigration8To9() = runBlocking {
        var nowMs = 10_000L
        val apiCalls = AtomicInteger(0)
        val manager = CatalogPaginationManager(
            chunkSize = 40,
            maxCacheEntries = 2,
            freshTtlMs = 5_000L,
            staleTtlMs = 20_000L,
            clockMs = { nowMs }
        )

        suspend fun fakePage(page: Int, prefix: String = "show"): EmberSearchResponse {
            apiCalls.incrementAndGet()
            delay(25)
            val start = (page - 1) * 20 + 1
            val cards = (start until start + 20).map { idx ->
                EmberCard(
                    key = "$prefix/$idx",
                    type = if (prefix == "movie") "movie" else "show",
                    title = "Title $idx",
                    year = 2025
                )
            }
            return EmberSearchResponse(total = 120, page = page, per = 20, results = cards)
        }

        // 1. Concurrent initial requests deduplicate and fetch ONLY 2 pages (40 items), not all 6 pages
        val (firstA, firstB) = listOf(
            async { manager.loadInitialChunk("show", hideCam = true) { fakePage(it) } },
            async { manager.loadInitialChunk("show", hideCam = true) { fakePage(it) } }
        ).awaitAll()
        assertEquals(40, firstA.cards.size)
        assertEquals(40, firstB.cards.size)
        assertTrue(firstA.hasMore)
        assertEquals("Concurrent requests must deduplicate to 2 page calls for 40 items", 2, apiCalls.get())

        // 2. Fresh cache hit returns immediately with 0 additional network calls
        nowMs += 1_000L
        val cachedHit = manager.loadInitialChunk("show", hideCam = true) { fakePage(it) }
        assertTrue(cachedHit.servedFromCache)
        assertFalse(cachedHit.isStaleRevalidating)
        assertEquals(2, apiCalls.get())

        // 3. Appending next chunk fetches ONLY 2 more pages and returns 80 items total
        val secondChunk = manager.loadNextChunk("show", hideCam = true) { fakePage(it) }
        assertEquals(80, secondChunk.cards.size)
        assertTrue(secondChunk.hasMore)
        assertEquals(4, apiCalls.get())

        // 4. Stale-while-revalidate serves stale data immediately and flags background revalidation
        nowMs += 10_000L
        val staleHit = manager.loadInitialChunk("show", hideCam = true) { fakePage(it) }
        assertTrue(staleHit.servedFromCache)
        assertTrue(staleHit.isStaleRevalidating)

        // 5. Bounded LRU cache evicts oldest entries beyond maxCacheEntries = 2
        manager.loadInitialChunk("movie", hideCam = true) { fakePage(it, "movie") }
        manager.loadInitialChunk("movie", hideCam = false) { fakePage(it, "movie") }
        assertEquals(2, manager.cacheSize())

        // 6. Verify Room DB v9 & MIGRATION_8_9 construct cleanly with new composite indexes
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val openHelper = db.openHelper.writableDatabase
            VSeeTrakrDatabase.MIGRATION_8_9.migrate(openHelper)
            assertNotNull(db.watchProgressDao())
            assertNotNull(db.syncedWatchlistDao())
        } finally {
            db.close()
        }
    }

    @Test
    fun tvBackButtonProvidesOuterPaddingClearanceAndCompactProgressCardRendersMetadataAndTimestamps() {
        val showCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            runtime = 55,
            trailerKey = "xEQP4VVuyrY"
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            trailer = "xEQP4VVuyrY"
        )
        val season1 = EmberSeason(
            number = 1,
            sources = listOf("heat", "vod_ultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Good News About Hell", heatId = "h1"),
                EmberEpisode(episode = 2, title = "Half Loop", heatId = "h2")
            )
        )
        val uiState = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = listOf(season1),
            selectedSeasonNumber = 1,
            activeWatchSummary = WatchProgressSummary(
                mediaKey = "show/95396",
                isShow = true,
                percentComplete = 50,
                progressFraction = 0.5f,
                watchedCount = 1,
                totalAiredCount = 2,
                unwatchedAiredCount = 1,
                currentEpisode = "S01E02",
                currentSeasonNumber = 1,
                currentEpisodeNumber = 2,
                originalAirDate = "Feb 18, 2022",
                lastWatchedDate = "Today",
                isCaughtUp = false
            ),
            isHeatVodInstalled = true,
            isVodUltraInstalled = true
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = uiState,
                    onClose = {},
                    onRetry = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onSearchHeatVod = {},
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleSeasonWatched = { _, _ -> },
                    onToggleAllSeasonsWatched = {}
                )
            }
        }

        // Back button renders inside padded outer container for unbroken circular focus ring clearance
        composeRule.onNodeWithTag("title_back_button_container").assertIsDisplayed()
        composeRule.onNodeWithTag("title_back_button").assertIsDisplayed()

        // Standardized compact progress card renders top metadata row + right show cluster + timestamps
        composeRule.onNodeWithTag("show_hero_watch_progress_container").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_progress_original_air").assertTextContains("Feb 18, 2022", substring = true)
        composeRule.onNodeWithTag("watch_progress_last_watched").assertTextContains("Today", substring = true)
        composeRule.onNodeWithTag("watch_progress_next_ep").assertTextContains("Next Ep: S01 : E02", substring = true)
        composeRule.onNodeWithTag("watch_progress_unwatched_pill").assertTextContains("1 unwatched", substring = true)
        composeRule.onNodeWithTag("movie_watch_elapsed_time").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_watch_total_time").assertIsDisplayed()

        // Compact episode rows render compact Heat and Ultra chips
        composeRule.onNodeWithTag("episode_row_1_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ep_heat_vod_1_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ep_vod_ultra_1_1").assertIsDisplayed()
    }

    @Test
    fun trailerEmbedHtmlUsesFullViewportOpaqueBlackAndSafeFocusGuardsNeverThrow() {
        val html = YouTubeEmbedConfig.buildEmbedHtml("xEQP4VVuyrY", YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE)
        assertTrue("Trailer HTML must force 100% width for Android 14 TV WebView", html.contains("width: '100%'"))
        assertTrue("Trailer HTML must force 100% height for Android 14 TV WebView", html.contains("height: '100%'"))
        assertTrue("Trailer HTML must grant encrypted-media/autoplay permissions", html.contains("autoplay; encrypted-media; fullscreen"))
        assertTrue("Trailer HTML must include opaque black background", html.contains("#000000"))

        // Detached / uninitialized FocusRequesters must never throw IllegalStateException
        val detachedRequester = androidx.compose.ui.focus.FocusRequester()
        assertFalse(
            "safeRequestFocus must safely return false on an unattached FocusRequester",
            detachedRequester.safeRequestFocus()
        )
        val attachedHolder = com.example.ui.components.AttachedFocusRequester()
        assertEquals(
            "Detached AttachedFocusRequester must resolve to FocusRequester.Default",
            androidx.compose.ui.focus.FocusRequester.Default,
            attachedHolder.safeTargetOrDefault()
        )
        assertFalse(attachedHolder.safeRequestFocus())
    }
}

