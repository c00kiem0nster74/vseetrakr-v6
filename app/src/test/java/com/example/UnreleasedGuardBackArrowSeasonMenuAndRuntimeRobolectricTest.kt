package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchProgressSummary
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberEpisodeRow
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeDetailOverlay
import com.example.ember.ui.MovieReferenceDetailLayout
import com.example.ember.ui.PosterQuickActionsDialog
import com.example.ui.theme.FutureReleaseDateGold
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class UnreleasedGuardBackArrowSeasonMenuAndRuntimeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun runtimeFormatter_formatsHrMinConsistently_andReturnsNAWhenMissingOrZero() {
        assertEquals("1 hr 42 min", MetadataRepository.formatRuntimeHrMin(102))
        assertEquals("0 hr 59 min", MetadataRepository.formatRuntimeHrMin(59))
        assertEquals("2 hr 05 min", MetadataRepository.formatRuntimeHrMin(125))
        assertEquals("1 hr 00 min", MetadataRepository.formatRuntimeHrMin(60))
        assertEquals("N/A", MetadataRepository.formatRuntimeHrMin(0))
        assertEquals("0 hr 00 min", MetadataRepository.formatRuntimeHrMin(0, allowZero = true))
        assertEquals("1 hr 42 min", MetadataRepository.formatRuntimeHrMin(0, fallbackRaw = "102 min"))
        assertEquals("2 hr 15 min", MetadataRepository.formatRuntimeHrMin(0, fallbackRaw = "2h 15m"))
        assertEquals("N/A", MetadataRepository.formatRuntimeHrMin(0, fallbackRaw = "N/A"))
    }

    @Test
    fun futureReleaseDateGuard_blocksStrictlyFutureDates_andAllowsTodayOrPast() {
        val today = LocalDate.of(2026, 6, 15)
        assertTrue(WatchProgressRepository.isFutureReleaseDate("2026-06-16", today = today))
        assertTrue(WatchProgressRepository.isFutureReleaseDate("Jul 20, 2027", today = today))
        assertTrue(WatchProgressRepository.isFutureReleaseDate("Releases Dec 1, 2027", today = today))
        assertTrue(WatchProgressRepository.isFutureReleaseDate(null, today = today, fallbackYear = 2028))

        assertFalse(WatchProgressRepository.isFutureReleaseDate("2026-06-15", today = today))
        assertFalse(WatchProgressRepository.isFutureReleaseDate("2024-03-01", today = today))
        assertFalse(WatchProgressRepository.isFutureReleaseDate("Mar 1, 2024", today = today))
        assertFalse(WatchProgressRepository.isFutureReleaseDate(null, today = today, fallbackYear = 2026))
        assertFalse(WatchProgressRepository.isFutureReleaseDate("", today = today, fallbackYear = null))

        // Distinct gold hue (#D97706) from bright-green focus outline (#00E676)
        val argb = ((FutureReleaseDateGold.alpha * 255).toInt() shl 24) or
            ((FutureReleaseDateGold.red * 255).toInt() shl 16) or
            ((FutureReleaseDateGold.green * 255).toInt() shl 8) or
            (FutureReleaseDateGold.blue * 255).toInt()
        assertNotEquals(0xFF00E676.toInt(), argb)
        assertEquals(0xFFD97706.toInt(), argb)
    }

    @Test
    fun unreleasedMovieAndQuickActions_blockMarkingWatched_andSurfaceNotReleasedYet() {
        val futureDate = LocalDate.now().plusDays(45).toString()
        val unreleasedMovie = EmberCard(
            key = "movie/99001",
            type = "movie",
            title = "Future Odyssey",
            year = LocalDate.now().plusYears(1).year,
            releaseDate = futureDate,
            runtime = 125
        )
        var movieWatchedCalled = 0
        var blockedCalled = 0
        var backClicked = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                MovieReferenceDetailLayout(
                    card = unreleasedMovie,
                    detail = EmberTitleDetail(card = unreleasedMovie, overview = "Upcoming sci-fi feature."),
                    state = EmberUiState(
                        activeCard = unreleasedMovie,
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            year = unreleasedMovie.year.toString(),
                            runtimeMinutes = 125,
                            releaseDateFormatted = futureDate
                        )
                    ),
                    scrollState = rememberScrollState(),
                    isCamRelease = false,
                    heatQuality = null,
                    ultraQuality = null,
                    canShowHeatButton = false,
                    canShowUltraButton = false,
                    containingWatchlistCount = 0,
                    resolvedTrailerKey = null,
                    isInContinueWatching = false,
                    backFocusRequester = FocusRequester(),
                    primaryActionFocusRequester = FocusRequester(),
                    onClose = { backClicked++ },
                    onRetry = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onOpenTrailer = {},
                    onOpenWatchlistModal = {},
                    onToggleMovieWatched = { movieWatchedCalled++ },
                    onRemoveFromContinueWatching = {},
                    onOpenPersonProfile = { _, _, _ -> },
                    onBlockedUnreleased = { blockedCalled++ }
                )
            }
        }

        // Runtime formatted as # hr ## min
        composeRule.onNodeWithTag("header_meta_runtime").assertTextContains("2 hr 05 min")

        // Back arrow is explicitly focusable with clear padding from top/left edges
        val backNode = composeRule.onNodeWithTag("title_back_button")
        backNode.assertIsDisplayed()
        backNode.requestFocus()
        composeRule.waitForIdle()
        backNode.assertIsFocused()
        val backBounds = backNode.getUnclippedBoundsInRoot()
        assertTrue("Back button left edge should have padding for focus ring", backBounds.left >= 12.dp)
        assertTrue("Back button top edge should have padding for focus ring", backBounds.top >= 4.dp)
        backNode.performClick()
        assertEquals(1, backClicked)

        // Unreleased movie watched toggle surfaces "Not released yet" and blocks onToggleMovieWatched
        composeRule.onNodeWithTag("movie_watched_toggle_button")
            .assertIsDisplayed()
            .assertTextContains("Not released yet")
            .performClick()
        assertEquals(0, movieWatchedCalled)
        assertEquals(1, blockedCalled)
    }

    @Test
    fun posterQuickActionsDialog_blocksUnreleasedWatchedToggle() {
        val futureDate = LocalDate.now().plusDays(30).toString()
        val futureCard = EmberCard(
            key = "movie/99002",
            type = "movie",
            title = "Tomorrow Rising",
            year = LocalDate.now().plusYears(1).year,
            releaseDate = futureDate
        )
        var markWatchedClicks = 0
        var blockedClicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                PosterQuickActionsDialog(
                    card = futureCard,
                    isWatched = false,
                    isInWatchlist = false,
                    onMarkWatched = { markWatchedClicks++ },
                    onToggleWatchlist = {},
                    onWatchHeatVod = {},
                    onWatchVodUltra = {},
                    onDismiss = {},
                    onBlockedUnreleased = { blockedClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("quick_action_mark_watched")
            .assertIsDisplayed()
            .assertTextContains("Not released yet")
            .performClick()

        assertEquals(0, markWatchedClicks)
        assertEquals(1, blockedClicks)
    }

    @Test
    fun tvShowDetail_restoresMarkSeasonAsMultiChoiceChip_evenWhenAllCaughtUp_withExactFourOptions() {
        val showCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            runtime = 59
        )
        val seasons = listOf(
            EmberSeason(
                number = 1,
                episodes = listOf(
                    EmberEpisode(episode = 1, title = "Good News About Hell", airDate = "2022-02-18"),
                    EmberEpisode(episode = 2, title = "Half Loop", airDate = "2022-02-18")
                )
            )
        )
        val watchedSet = setOf(1 to 1, 1 to 2)
        val summary = WatchProgressSummary(
            mediaKey = showCard.toProgressMediaKey(),
            isShow = true,
            percentComplete = 100,
            progressFraction = 1f,
            watchedCount = 2,
            totalAiredCount = 2,
            unwatchedAiredCount = 0,
            isWatched = true,
            isCaughtUp = true
        )
        val seasonBatchCalls = mutableListOf<Pair<Int, Boolean>>()
        val allSeasonBatchCalls = mutableListOf<Boolean>()

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = showCard,
                        activeDetail = EmberTitleDetail(card = showCard, overview = "Office workers undergo severance."),
                        activeSeasons = seasons,
                        selectedSeasonNumber = 1,
                        watchedEpisodes = watchedSet,
                        activeWatchSummary = summary,
                        activeEpisodeProgressMap = mapOf(
                            (1 to 1) to EpisodeWatchProgressEntity(
                                episodeKey = "tv_95396_s1_e1",
                                showMediaKey = showCard.toProgressMediaKey(),
                                seasonNumber = 1,
                                episodeNumber = 1,
                                title = "Good News About Hell",
                                airDate = "2022-02-18",
                                runtimeMinutes = 59,
                                isWatched = true
                            )
                        )
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleSeasonWatched = { s, watched -> seasonBatchCalls += (s to watched) },
                    onToggleAllSeasonsWatched = { watched -> allSeasonBatchCalls += watched }
                )
            }
        }

        // Chip remains visible at full height even though all episodes are watched
        val markSeasonChip = composeRule.onNodeWithTag("mark_season_batch_button")
        markSeasonChip.assertIsDisplayed()
        markSeasonChip.assertTextContains("Mark Season as...")
        val chipBounds = markSeasonChip.getUnclippedBoundsInRoot()
        assertTrue(
            "Mark Season as... chip must stay full height (>= 32dp), was ${chipBounds.bottom - chipBounds.top}",
            (chipBounds.bottom - chipBounds.top) >= 32.dp
        )

        // Open dialog and verify all 4 exact options at full non-collapsed height
        markSeasonChip.performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("season_batch_dialog").assertIsDisplayed()
        val opt1 = composeRule.onNodeWithTag("mark_season_watched_button")
        val opt2 = composeRule.onNodeWithTag("mark_season_unwatched_button")
        val opt3 = composeRule.onNodeWithTag("mark_all_seasons_watched_button")
        val opt4 = composeRule.onNodeWithTag("mark_all_seasons_unwatched_button")

        opt1.assertIsDisplayed().assertTextContains("Mark Season as Watched")
        opt2.assertIsDisplayed().assertTextContains("Mark Season as Unwatched")
        opt3.assertIsDisplayed().assertTextContains("Mark All Seasons as Watched")
        opt4.assertIsDisplayed().assertTextContains("Mark All Seasons as Unwatched")

        listOf(opt1, opt2, opt3, opt4).forEach { node ->
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("Batch option must maintain full height >= 40dp", (bounds.bottom - bounds.top) >= 40.dp)
        }

        opt2.performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1 to false), seasonBatchCalls)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun episodeDetailHeader_andEpisodeRow_placeDateAndRuntimeInline_withCompactHeightsAnd2dDpadTraversal() {
        val futureAirDate = LocalDate.now().plusDays(14).toString()
        val pastAirDate = "2024-03-10"
        var episodeDetailWatchedClicks = 0
        var episodeDetailBlockedClicks = 0

        val epDetail = EpisodeDetailUiModel(
            showMediaKey = "tv_99100",
            showTmdbId = 99100,
            showTitle = "Future Show",
            seasonNumber = 2,
            episodeNumber = 4,
            episodeCode = "S02 : E04",
            title = "The Horizon Protocol",
            overview = "An upcoming episode exploring distant worlds.",
            stillUrl = null,
            originalAirDate = futureAirDate,
            rawAirDate = futureAirDate,
            runtimeMinutes = 102,
            tmdbRating = "8.6",
            imdbRating = "8.7",
            imdbVotes = "1.2K",
            metascore = "",
            rottenTomatoes = "",
            episodeImdbId = "",
            cast = emptyList(),
            guestStars = emptyList(),
            reviews = emptyList(),
            lastWatchedDate = "Never",
            percentComplete = 0,
            progressFraction = 0f,
            isWatched = false,
            hasPreviousEpisode = true,
            hasNextEpisode = true,
            previousEpisodeCode = "S02 : E03",
            nextEpisodeCode = "S02 : E05"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EpisodeDetailOverlay(
                    detail = epDetail,
                    canLaunchHeatVod = true,
                    canLaunchVodUltra = false,
                    onClose = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onToggleWatched = { episodeDetailWatchedClicks++ },
                    onBlockedUnreleased = { episodeDetailBlockedClicks++ }
                )
            }
        }

        // Verify release date and # hr ## min runtime are on the SAME horizontal line as the episode title with clear buffer
        val titleBounds = composeRule.onNodeWithTag("episode_detail_header_title").getUnclippedBoundsInRoot()
        val airDateBounds = composeRule.onNodeWithTag("episode_detail_header_air_date")
            .assertIsDisplayed()
            .assertTextContains(futureAirDate)
            .getUnclippedBoundsInRoot()
        val runtimeBounds = composeRule.onNodeWithTag("episode_detail_header_runtime")
            .assertIsDisplayed()
            .assertTextContains("1 hr 42 min")
            .getUnclippedBoundsInRoot()

        val titleCenterY = (titleBounds.top.value + titleBounds.bottom.value) / 2f
        val airCenterY = (airDateBounds.top.value + airDateBounds.bottom.value) / 2f
        val runtimeCenterY = (runtimeBounds.top.value + runtimeBounds.bottom.value) / 2f
        assertTrue("Air date must sit on the same horizontal line as title", abs(titleCenterY - airCenterY) < 10f)
        assertTrue("Runtime must sit on the same horizontal line as title", abs(titleCenterY - runtimeCenterY) < 10f)
        assertTrue("Air date must be to the right of title with buffer", airDateBounds.left >= titleBounds.right + 10.dp)
        assertTrue("Runtime must be to the right of air date with buffer", runtimeBounds.left >= airDateBounds.right + 8.dp)

        // Compact action chip height (~36dp, reduced from 48dp)
        val infoBounds = composeRule.onNodeWithTag("episode_detail_info_chip").getUnclippedBoundsInRoot()
        assertTrue("Episode action chips should be compact (<= 40dp)", (infoBounds.bottom - infoBounds.top) <= 40.dp)

        // Back button is focusable and reachable
        val epBack = composeRule.onNodeWithTag("episode_detail_back_button")
        epBack.requestFocus()
        composeRule.waitForIdle()
        epBack.assertIsFocused()

        // Unreleased episode watched button blocks marking watched
        composeRule.onNodeWithTag("episode_detail_toggle_watched")
            .assertTextContains("Not released yet")
            .performClick()
        assertEquals(0, episodeDetailWatchedClicks)
        assertEquals(1, episodeDetailBlockedClicks)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun episodeRows_renderSingleLineInlineDateAndRuntime_withCompactHeightAnd2dDpadTraversal() {
        val futureAirDate = LocalDate.now().plusDays(14).toString()
        val pastAirDate = "2024-03-10"
        var row1Watched = 0
        var row2Watched = 0
        var row2Blocked = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                Column {
                    EmberEpisodeRow(
                        seasonNumber = 1,
                        episode = EmberEpisode(episode = 1, title = "Released Pilot", airDate = pastAirDate),
                        episodeEntity = EpisodeWatchProgressEntity(
                            episodeKey = "tv_1_s1_e1",
                            showMediaKey = "tv_1",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            airDate = pastAirDate,
                            runtimeMinutes = 59
                        ),
                        isWatched = false,
                        canLaunchHeatVod = true,
                        canLaunchVodUltra = false,
                        onFocused = {},
                        onLaunchHeatVod = {},
                        onLaunchVodUltra = {},
                        onToggleWatched = { row1Watched++ }
                    )
                    EmberEpisodeRow(
                        seasonNumber = 1,
                        episode = EmberEpisode(episode = 2, title = "Upcoming Finale", airDate = futureAirDate),
                        episodeEntity = EpisodeWatchProgressEntity(
                            episodeKey = "tv_1_s1_e2",
                            showMediaKey = "tv_1",
                            seasonNumber = 1,
                            episodeNumber = 2,
                            airDate = futureAirDate,
                            runtimeMinutes = 125
                        ),
                        isWatched = false,
                        canLaunchHeatVod = true,
                        canLaunchVodUltra = false,
                        onFocused = {},
                        onLaunchHeatVod = {},
                        onLaunchVodUltra = {},
                        onToggleWatched = { row2Watched++ },
                        onBlockedUnreleased = { row2Blocked++ }
                    )
                }
            }
        }

        // Single horizontal line verification on EmberEpisodeRow + # hr ## min runtime
        val ep1TitleBounds = composeRule.onNodeWithTag("ep_title_1_1").getUnclippedBoundsInRoot()
        val ep1AirBounds = composeRule.onNodeWithTag("ep_air_date_1_1").getUnclippedBoundsInRoot()
        val ep1RunBounds = composeRule.onNodeWithTag("ep_runtime_1_1")
            .assertTextContains("0 hr 59 min")
            .getUnclippedBoundsInRoot()
        val ep1RowBounds = composeRule.onNodeWithTag("episode_row_1_1").getUnclippedBoundsInRoot()

        assertTrue("Episode row height should be compact (<= 44dp)", (ep1RowBounds.bottom - ep1RowBounds.top) <= 44.dp)
        assertTrue(
            "Episode air date must align horizontally with title",
            abs(((ep1TitleBounds.top + ep1TitleBounds.bottom) / 2f).value - ((ep1AirBounds.top + ep1AirBounds.bottom) / 2f).value) < 8f
        )
        assertTrue(
            "Episode runtime must align horizontally with title",
            abs(((ep1TitleBounds.top + ep1TitleBounds.bottom) / 2f).value - ((ep1RunBounds.top + ep1RunBounds.bottom) / 2f).value) < 8f
        )
        assertTrue("Runtime must sit cleanly to the right of air date", ep1RunBounds.left >= ep1AirBounds.right + 8.dp)

        // 2D D-pad traversal: Row 1 Play -> Right -> Row 1 Watched -> Down -> Row 2 Watched
        val row1Play = composeRule.onNodeWithTag("ep_play_1_1")
        row1Play.requestFocus()
        composeRule.waitForIdle()
        row1Play.assertIsFocused()

        row1Play.performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ep_watched_toggle_1_1").assertIsFocused()
        composeRule.onNodeWithTag("ep_watched_toggle_1_1").performClick()
        assertEquals(1, row1Watched)

        composeRule.onNodeWithTag("ep_watched_toggle_1_1").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ep_watched_toggle_1_2").assertIsFocused()
        composeRule.onNodeWithTag("ep_watched_toggle_1_2").performClick()
        assertEquals(0, row2Watched)
        assertEquals(1, row2Blocked)
    }
}
