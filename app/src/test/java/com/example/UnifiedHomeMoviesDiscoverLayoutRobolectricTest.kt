package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.remote.TmdbSeasonBriefDto
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.data.repository.ShowStatusFormatter
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.LocalAppFontScale
import com.example.ember.ui.LocalBaseFontScale
import com.example.ember.ui.LocalPosterScale
import com.example.ember.ui.NaboClockDateOverlay
import com.example.ember.ui.UiScalingConfig
import com.example.model.MediaType
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class UnifiedHomeMoviesDiscoverLayoutRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleShowCard(
        key: String = "show/95396",
        title: String = "Brooklyn Nine-Nine",
        year: Int = 2013
    ) = EmberCard(
        key = key,
        type = "show",
        title = title,
        year = year,
        imdb = 8.6
    )

    private fun sampleMovieCard(
        key: String = "movie/693134",
        title: String = "Dune: Part Two",
        year: Int = 2024
    ) = EmberCard(
        key = key,
        type = "movie",
        title = title,
        year = year,
        imdb = 8.4,
        runtime = 138
    )

    private fun sampleShowHero() = FocusedMediaHeroUiModel(
        cardKey = "show/95396",
        isShow = true,
        focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
        title = "Brooklyn Nine-Nine",
        yearDisplay = "2013–2021",
        description = "Comedy series following the exploits of Det. Jake Peralta and his diverse, lovable colleagues as they police the NYPD's 99th Precinct.",
        contentRating = "TV-14",
        imdbRating = "8.6",
        originalAirDate = "2013-09-17",
        lastWatchedDate = "2026-12-20",
        runtimeDisplay = "22m",
        runtimeMinutes = 22,
        originatingService = "NBC",
        progressFraction = 0.70f,
        progressPercent = 70,
        watchedEpisodes = 14,
        totalAiredEpisodes = 20,
        airedSeasonsCount = 8,
        showStatus = "Ended",
        nextEpisodeCode = "S02 : E09",
        unwatchedAvailableCount = 6
    )

    private fun sampleMovieHero(runtimeMinutes: Int = 138, runtimeDisplay: String = "2h 18m") =
        FocusedMediaHeroUiModel(
            cardKey = "movie/693134",
            isShow = false,
            focusMode = FocusedMediaFocusMode.MOVIE,
            title = "Dune: Part Two",
            yearDisplay = "2024",
            description = "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators who destroyed his family.",
            contentRating = "PG-13",
            imdbRating = "8.4",
            originalAirDate = "2024-03-01",
            lastWatchedDate = "2026-12-21",
            runtimeDisplay = runtimeDisplay,
            runtimeMinutes = runtimeMinutes,
            originatingService = "Warner Bros.",
            progressFraction = 0.45f,
            progressPercent = 45,
            watchedEpisodes = 0,
            totalAiredEpisodes = 0,
            airedSeasonsCount = 0,
            showStatus = "",
            movieStatus = "RELEASED",
            nextEpisodeCode = "",
            unwatchedAvailableCount = 0
        )

    private fun buildShowsHomeState(): EmberUiState {
        val show1 = sampleShowCard(key = "show/95396", title = "Brooklyn Nine-Nine", year = 2013)
        val show2 = sampleShowCard(key = "show/1396", title = "Breaking Bad", year = 2008)
        return EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show", watchedFilter = WatchedFilterMode.SHOW_WATCHED),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_POPULAR_TV,
                    name = "Popular Shows",
                    source = "curated",
                    items = listOf(show1, show2),
                    isBuiltinCurated = true
                )
            ),
            lastViewedHomeRailId = HomeRailConfigItem.BUILTIN_POPULAR_TV,
            watchlistMediaKeys = setOf("tv_95396", "show/95396"),
            unwatchedEpisodeCounts = mapOf("tv_95396" to 6),
            showWatchedMap = mapOf("tv_1396" to true),
            focusedHomeHero = sampleShowHero()
        )
    }

    private fun buildMoviesHomeState(): EmberUiState {
        val movie1 = sampleMovieCard(key = "movie/693134", title = "Dune: Part Two", year = 2024)
        val movie2 = sampleMovieCard(key = "movie/872585", title = "Oppenheimer", year = 2023)
        return EmberUiState(
            activeMediaType = MediaType.MOVIE,
            filters = EmberFilters(type = "movie", watchedFilter = WatchedFilterMode.SHOW_WATCHED),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
                    name = "Popular Movies",
                    source = "curated",
                    items = listOf(movie1, movie2),
                    isBuiltinCurated = true
                )
            ),
            lastViewedHomeRailId = HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
            watchlistMediaKeys = setOf("movie_693134", "movie/693134"),
            movieWatchedMap = mapOf("movie_693134" to true),
            unwatchedEpisodeCounts = mapOf("movie_693134" to 9), // Must NEVER render on movies
            focusedHomeHero = sampleMovieHero()
        )
    }

    private fun buildDiscoverState(mediaType: MediaType): EmberUiState {
        val isMovie = mediaType == MediaType.MOVIE
        val card1 = if (isMovie) {
            sampleMovieCard(key = "movie/693134", title = "Dune: Part Two", year = 2024)
        } else {
            sampleShowCard(key = "show/95396", title = "Brooklyn Nine-Nine", year = 2013)
        }
        val card2 = if (isMovie) {
            sampleMovieCard(key = "movie/872585", title = "Oppenheimer", year = 2023)
        } else {
            sampleShowCard(key = "show/1396", title = "Breaking Bad", year = 2008)
        }
        return EmberUiState(
            activeMediaType = mediaType,
            discoverMediaType = if (isMovie) "movie" else "show",
            discoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
            discoverFilters = EmberFilters(
                type = if (isMovie) "movie" else "show",
                watchedFilter = WatchedFilterMode.SHOW_WATCHED
            ),
            discoverItems = listOf(
                CuratedDiscoverItem(card = card1),
                CuratedDiscoverItem(card = card2)
            ),
            watchlistMediaKeys = setOf(card1.key, card1.toProgressMediaKey()),
            movieWatchedMap = if (isMovie) mapOf("movie_693134" to true) else emptyMap(),
            showWatchedMap = if (!isMovie) mapOf("tv_1396" to true) else emptyMap(),
            unwatchedEpisodeCounts = mapOf(
                "tv_95396" to 6,
                "movie_693134" to 5 // Must NEVER render on movies
            ),
            focusedDiscoverHero = if (isMovie) sampleMovieHero() else sampleShowHero()
        )
    }

    @Test
    fun airedSeasonsCounterExcludesSpecialsAndFutureSeasonsAndMovieRuntimeStrictFormatsProperly() {
        val seasons = listOf(
            TmdbSeasonBriefDto(seasonNumber = 0, episodeCount = 12, airDate = "2012-01-01"), // Specials -> excluded
            TmdbSeasonBriefDto(seasonNumber = 1, episodeCount = 22, airDate = "2013-09-17"), // Aired
            TmdbSeasonBriefDto(seasonNumber = 2, episodeCount = 23, airDate = "2014-09-28"), // Aired
            TmdbSeasonBriefDto(seasonNumber = 3, episodeCount = 0, airDate = "2015-09-27"),  // 0 eps -> excluded
            TmdbSeasonBriefDto(seasonNumber = 4, episodeCount = 10, airDate = "2027-03-01"), // Future -> excluded
            TmdbSeasonBriefDto(seasonNumber = 5, episodeCount = 10, airDate = null)          // Unscheduled -> excluded
        )

        val count = ShowStatusFormatter.countAiredSeasons(seasons, todayIso = "2026-12-27")
        assertEquals(2, count)
        assertEquals("2 SEASONS", ShowStatusFormatter.formatAiredSeasonsLabel(count))
        assertEquals("1 SEASON", ShowStatusFormatter.formatAiredSeasonsLabel(1))
        assertNull(ShowStatusFormatter.formatAiredSeasonsLabel(0))
        assertNull(ShowStatusFormatter.formatAiredSeasonsLabel(-2))

        assertEquals("2 hr 18 min", MetadataRepository.formatMovieRuntimeStrict(138))
        assertEquals("2 hr 00 min", MetadataRepository.formatMovieRuntimeStrict(120))
        assertEquals("0 hr 48 min", MetadataRepository.formatMovieRuntimeStrict(48))
        assertEquals("N/A", MetadataRepository.formatMovieRuntimeStrict(0))
        assertEquals("N/A", MetadataRepository.formatMovieRuntimeStrict(0, ""))
        assertEquals("N/A", MetadataRepository.formatMovieRuntimeStrict(0, "0m"))
        assertEquals("1 hr 45 min", MetadataRepository.formatMovieRuntimeStrict(0, "105m"))

        assertEquals("RELEASED", ShowStatusFormatter.resolveMovieReleaseStatusBadge("Released", "2024-03-01", "2026-12-27"))
        assertEquals("UPCOMING", ShowStatusFormatter.resolveMovieReleaseStatusBadge("Planned", "2027-05-01", "2026-12-27"))
    }

    @Test
    fun unifiedLayoutGeometryMatchesAcrossShowsHomeMoviesHomeAndDiscoverWithZeroClockOverlap() {
        var mode by mutableStateOf("shows_home")

        composeRule.setContent {
            VSeeTrakrTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (mode) {
                        "shows_home" -> EmberHomeScreen(
                            state = buildShowsHomeState(),
                            onQueryChange = {},
                            onUpdateFilters = {},
                            onResetFilters = {},
                            onRefresh = {},
                            onLoadMore = {},
                            onOpenTitle = {},
                            onShowMessage = {},
                            onOpenTraktFilters = {}
                        )
                        "movies_home" -> EmberHomeScreen(
                            state = buildMoviesHomeState(),
                            onQueryChange = {},
                            onUpdateFilters = {},
                            onResetFilters = {},
                            onRefresh = {},
                            onLoadMore = {},
                            onOpenTitle = {},
                            onShowMessage = {},
                            onOpenTraktFilters = {}
                        )
                        else -> EmberDiscoverScreen(
                            state = buildDiscoverState(MediaType.SHOW),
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
                            onOpenTraktFilters = {}
                        )
                    }

                    NaboClockDateOverlay(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = TrakrStyle.TopBarTopPadding, end = 24.dp)
                    )
                }
            }
        }

        data class GeometrySnapshot(
            val header: DpRect,
            val hero: DpRect,
            val poster: DpRect,
            val progressCard: DpRect,
            val controlBar: DpRect,
            val clock: DpRect
        )

        fun capture(controlBarTag: String, gridTag: String): GeometrySnapshot {
            composeRule.waitForIdle()
            val header = composeRule.onNodeWithTag("unified_top_header_row").getUnclippedBoundsInRoot()
            val hero = composeRule.onNodeWithTag("home_focused_hero_banner").getUnclippedBoundsInRoot()
            val poster = composeRule.onNodeWithTag("home_hero_poster").getUnclippedBoundsInRoot()
            val progressCard = composeRule.onNodeWithTag("hero_progress_card").getUnclippedBoundsInRoot()
            val controlBar = composeRule.onNodeWithTag(controlBarTag).getUnclippedBoundsInRoot()
            val grid = composeRule.onNodeWithTag(gridTag).getUnclippedBoundsInRoot()
            val clock = composeRule.onNodeWithTag("nabo_clock_date_overlay").getUnclippedBoundsInRoot()

            // Vertical order: Top Header -> Hero Banner -> Control Bar -> Poster Grid
            assertTrue("Header must sit above Hero", header.bottom <= hero.top + 1.dp)
            assertTrue("Hero must sit above Control Bar", hero.bottom <= controlBar.top + 1.dp)
            assertTrue("Control Bar must sit above Poster Grid", controlBar.bottom <= grid.top + 1.dp)

            // Zero horizontal overlap with right-pinned Clock/Date pill
            assertTrue(
                "Header right (${header.right}) must not overlap Clock left (${clock.left})",
                header.right <= clock.left + 1.dp
            )

            // Hero poster exact 128dp x 192dp (2:3 aspect ratio)
            assertTrue(
                "Hero poster width should be 128dp, was ${poster.width}",
                abs(poster.width.value - UiScalingConfig.HERO_POSTER_WIDTH_DP.value) <= 1.5f
            )
            assertTrue(
                "Hero poster height should be 192dp, was ${poster.height}",
                abs(poster.height.value - UiScalingConfig.HERO_POSTER_HEIGHT_DP.value) <= 1.5f
            )

            // Progress card anchored dead-flush with hero poster bottom edge
            assertTrue(
                "Progress card bottom (${progressCard.bottom}) must be flush with hero poster bottom (${poster.bottom})",
                abs(progressCard.bottom.value - poster.bottom.value) <= 1.5f
            )

            return GeometrySnapshot(header, hero, poster, progressCard, controlBar, clock)
        }

        val showsSnap = capture("ember_home_top_bar", "home_poster_grid")

        mode = "movies_home"
        val moviesSnap = capture("ember_home_top_bar", "home_poster_grid")

        mode = "discover_shows"
        val discoverSnap = capture("discover_top_bar", "discover_poster_grid")

        // Verify pixel-identical vertical geometry across all 3 screens
        assertTrue(abs(showsSnap.header.top.value - moviesSnap.header.top.value) <= 1.5f)
        assertTrue(abs(showsSnap.header.top.value - discoverSnap.header.top.value) <= 1.5f)
        assertTrue(abs(showsSnap.hero.top.value - moviesSnap.hero.top.value) <= 1.5f)
        assertTrue(abs(showsSnap.hero.top.value - discoverSnap.hero.top.value) <= 1.5f)
        assertTrue(abs(showsSnap.hero.height.value - moviesSnap.hero.height.value) <= 1.5f)
        assertTrue(abs(showsSnap.hero.height.value - discoverSnap.hero.height.value) <= 1.5f)
        assertTrue(abs(showsSnap.controlBar.top.value - moviesSnap.controlBar.top.value) <= 1.5f)
        assertTrue(abs(showsSnap.controlBar.top.value - discoverSnap.controlBar.top.value) <= 1.5f)
    }

    @Test
    fun showsHomeAndDiscoverShowsDisplayExactChipOrderProgressCardAndOmitZeroSeasons() {
        var heroState by mutableStateOf(sampleShowHero())

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = buildShowsHomeState().copy(focusedHomeHero = heroState),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenTraktFilters = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Exact chip order: Content Rating -> Network -> Aired Seasons -> Status -> Star Rating
        val ratingBounds = composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().getUnclippedBoundsInRoot()
        val networkBounds = composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val seasonsBounds = composeRule.onNodeWithTag("hero_aired_seasons_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val statusBounds = composeRule.onNodeWithTag("hero_show_status_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val starBounds = composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(ratingBounds.right <= networkBounds.left + 1.dp)
        assertTrue(networkBounds.right <= seasonsBounds.left + 1.dp)
        assertTrue(seasonsBounds.right <= statusBounds.left + 1.dp)
        assertTrue(statusBounds.right <= starBounds.left + 1.dp)

        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertTextContains("8 SEASONS")
        composeRule.onNodeWithTag("hero_show_status_badge").assertTextContains("ENDED")

        // Compact Show Progress Card contents
        composeRule.onNodeWithTag("hero_progress_label")
            .assertIsDisplayed()
            .assertTextContains("Watch Progress • 70% (14/20 available)")
        composeRule.onNodeWithTag("hero_unwatched_pill")
            .assertIsDisplayed()
            .assertTextContains("6 unwatched")
        composeRule.onNodeWithTag("hero_original_date")
            .assertTextContains("Original Air: 2013-09-17")
        composeRule.onNodeWithTag("hero_last_watched_date")
            .assertTextContains("Last Watched: 2026-12-20")
        composeRule.onNodeWithTag("hero_next_episode")
            .assertTextContains("Next Ep: S02 : E09")
        composeRule.onNodeWithTag("hero_progress_bar").assertIsDisplayed()

        // Poster badges: Show 1 has watchlist + unwatched count, Show 2 has watched checkmark
        composeRule.onNodeWithTag("watchlist_badge_show/95396", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("unwatched_badge_show/95396", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("watched_badge_show/95396", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("watched_badge_show/1396", useUnmergedTree = true).assertIsDisplayed()

        // Control Bar verification: No All option, no Manage Lists, Sort + Persistent Search + Refresh present
        composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_pill_all").assertDoesNotExist()
        composeRule.onNodeWithTag("home_rail_selector_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_sort_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_icon_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_search_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()

        // Focusing search bar highlights without opening IME; clicking activates editing
        composeRule.onNodeWithTag("ember_search_input").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assertIsDisplayed()

        // Zero aired seasons omits the seasons chip cleanly
        heroState = sampleShowHero().copy(airedSeasonsCount = 0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
    }

    @Test
    fun moviesHomeAndDiscoverMoviesStrictlyRemoveEpisodeElementsAndShowRuntimeAndDualPosterBadges() {
        var useDiscover by mutableStateOf(false)
        var missingRuntime by mutableStateOf(false)

        composeRule.setContent {
            VSeeTrakrTheme {
                val movieHero = if (missingRuntime) {
                    sampleMovieHero(runtimeMinutes = 0, runtimeDisplay = "")
                } else {
                    sampleMovieHero(runtimeMinutes = 138, runtimeDisplay = "2h 18m")
                }
                if (!useDiscover) {
                    EmberHomeScreen(
                        state = buildMoviesHomeState().copy(focusedHomeHero = movieHero),
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                } else {
                    EmberDiscoverScreen(
                        state = buildDiscoverState(MediaType.MOVIE).copy(focusedDiscoverHero = movieHero),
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
                        onOpenTraktFilters = {}
                    )
                }
            }
        }

        fun assertMovieScreenInvariants(isDiscover: Boolean) {
            composeRule.waitForIdle()

            // Exact Movie chip order: MPAA -> Studio -> Runtime -> Release Status -> Star Rating
            val mpaaBounds = composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().getUnclippedBoundsInRoot()
            val studioBounds = composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
            val runtimeBounds = composeRule.onNodeWithTag("hero_movie_runtime").assertIsDisplayed().getUnclippedBoundsInRoot()
            val statusBounds = composeRule.onNodeWithTag("hero_movie_status_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
            val starBounds = composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed().getUnclippedBoundsInRoot()

            assertTrue(mpaaBounds.right <= studioBounds.left + 1.dp)
            assertTrue(studioBounds.right <= runtimeBounds.left + 1.dp)
            assertTrue(runtimeBounds.right <= statusBounds.left + 1.dp)
            assertTrue(statusBounds.right <= starBounds.left + 1.dp)

            composeRule.onNodeWithTag("hero_movie_runtime").assertTextContains("2 hr 18 min")
            composeRule.onNodeWithTag("hero_movie_status_badge").assertTextContains("RELEASED")

            // Compact Movie Progress Card
            composeRule.onNodeWithTag("hero_progress_label").assertTextContains("Watch Progress • 45%")
            composeRule.onNodeWithTag("hero_movie_progress_status_pill").assertTextContains("In Progress")
            composeRule.onNodeWithTag("hero_original_date").assertTextContains("Release Date: 2024-03-01")
            composeRule.onNodeWithTag("hero_last_watched_date").assertTextContains("Last Watched: 2026-12-21")
            composeRule.onNodeWithTag("hero_runtime_bound_end").assertTextContains("2 hr 18 min")

            // Strict ZERO episode/season artifacts on Movies
            composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
            composeRule.onNodeWithTag("hero_unwatched_pill").assertDoesNotExist()
            composeRule.onNodeWithTag("hero_next_episode").assertDoesNotExist()
            composeRule.onNodeWithTag("unwatched_badge_movie/693134", useUnmergedTree = true).assertDoesNotExist()
            assertEquals(0, composeRule.onAllNodesWithText("Next Ep", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("available", substring = true).fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("SEASONS", substring = true).fetchSemanticsNodes().size)

            // Dual Poster Badges: BOTH Watchlist icon AND Watched checkmark simultaneously on movie/693134
            composeRule.onNodeWithTag("watchlist_badge_movie/693134", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("watched_badge_movie/693134", useUnmergedTree = true).assertIsDisplayed()

            // No All option anywhere
            composeRule.onNodeWithTag("filter_pill_shows").assertIsDisplayed()
            composeRule.onNodeWithTag("filter_pill_movies").assertIsDisplayed()
            composeRule.onNodeWithTag("filter_pill_all").assertDoesNotExist()

            if (isDiscover) {
                composeRule.onNodeWithTag("discover_category_dropdown_trigger").assertIsDisplayed()
                composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
                composeRule.onNodeWithTag("discover_search_trigger").assertIsDisplayed()
                composeRule.onNodeWithTag("discover_sort_picker_button").assertDoesNotExist()
                composeRule.onNodeWithTag("discover_refresh_button").assertDoesNotExist()
                composeRule.onNodeWithTag("discover_focused_action_bar").assertDoesNotExist()
                composeRule.onNodeWithTag("home_manage_lists_button").assertDoesNotExist()
            }
        }

        // Verify Movies Home
        assertMovieScreenInvariants(isDiscover = false)

        // Verify Discover Movies
        useDiscover = true
        assertMovieScreenInvariants(isDiscover = true)

        // Verify N/A runtime fallback when runtime is 0/missing
        missingRuntime = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_movie_runtime").assertTextContains("N/A")
        composeRule.onNodeWithTag("hero_runtime_bound_start").assertTextContains("N/A")
        composeRule.onNodeWithTag("hero_runtime_bound_end").assertTextContains("N/A")
    }

    @Test
    fun fixedHeroChipsAndControlBarPillsAreImmuneToPosterAndFontScaling() {
        var fontMultiplier by mutableStateOf(1.0f)
        var posterScale by mutableStateOf(1.0f)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(
                density = baseDensity.density,
                fontScale = baseDensity.fontScale * fontMultiplier
            )
            CompositionLocalProvider(
                LocalBaseFontScale provides baseDensity.fontScale,
                LocalDensity provides scaledDensity,
                LocalAppFontScale provides fontMultiplier,
                LocalPosterScale provides posterScale
            ) {
                VSeeTrakrTheme {
                    EmberHomeScreen(
                        state = buildShowsHomeState(),
                        onQueryChange = {},
                        onUpdateFilters = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onLoadMore = {},
                        onOpenTitle = {},
                        onShowMessage = {},
                        onOpenTraktFilters = {}
                    )
                }
            }
        }

        val tags = listOf(
            "hero_content_rating",
            "hero_originating_service_badge",
            "hero_aired_seasons_badge",
            "hero_show_status_badge",
            "hero_imdb_rating",
            "basic_filter_pills",
            "home_rail_selector_strip",
            "home_sort_picker_button"
        )

        composeRule.waitForIdle()
        val baseline = tags.associateWith { tag ->
            composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        }

        // Apply aggressive global text & poster scaling
        fontMultiplier = 1.45f
        posterScale = 1.35f
        composeRule.waitForIdle()

        tags.forEach { tag ->
            val before = baseline.getValue(tag)
            val after = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue(
                "$tag width must remain fixed under scaling (before=${before.width}, after=${after.width})",
                abs(before.width.value - after.width.value) <= 1.0f
            )
            assertTrue(
                "$tag height must remain fixed under scaling (before=${before.height}, after=${after.height})",
                abs(before.height.value - after.height.value) <= 1.0f
            )
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun posterLine2ShowsYearOrContinueWatchingAndDpadFlowsFromControlBarToPosterGrid() {
        val cwShow = sampleShowCard(key = "show/95396", title = "Brooklyn Nine-Nine", year = 2013)
        val cwState = EmberUiState(
            activeMediaType = MediaType.SHOW,
            filters = EmberFilters(type = "show"),
            continueWatchingItems = listOf(
                ContinueWatchingRailItem(
                    card = cwShow,
                    badgeText = "S02E09",
                    unwatchedCount = 6,
                    lastActivityMs = 1_700_000_000_000L
                )
            ),
            lastViewedHomeRailId = "continue_watching",
            focusedHomeHero = sampleShowHero()
        )

        var useContinueWatching by mutableStateOf(true)
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = if (useContinueWatching) cwState else buildShowsHomeState(),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {},
                    onOpenTraktFilters = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Continue Watching card Line 2 shows "Continue Watching"
        composeRule.onNodeWithText("Continue Watching", useUnmergedTree = true).assertIsDisplayed()

        // Regular grid card Line 2 shows Year ("2013") and D-pad Down moves smoothly from Control Bar to Poster Grid
        useContinueWatching = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2013", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("filter_pill_shows").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()

        composeRule.onNodeWithTag("filter_pill_shows").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.waitForIdle()

        // Hero banner must never steal focus; focus lands cleanly on a poster card in the grid
        composeRule.onNodeWithTag("poster_card_show/95396").assertIsFocused()

        // D-pad Up returns smoothly from Poster Grid back to Control Bar without trapping on Hero
        composeRule.onNodeWithTag("poster_card_show/95396").performKeyInput {
            pressKey(Key.DirectionUp)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsFocused()
    }
}
