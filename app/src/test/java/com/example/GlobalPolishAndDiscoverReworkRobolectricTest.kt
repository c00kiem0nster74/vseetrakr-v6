package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberHomeWatchlistRail
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeCodeFormatter
import com.example.ember.ui.MetacriticBadge
import com.example.ember.ui.MpaaAdvisoryFormatter
import com.example.ember.ui.RottenTomatoesBadge
import com.example.ember.ui.TomatometerTier
import com.example.ember.ui.resolveInitialDetailSeasonNumber
import com.example.ember.ui.resolveInitialHomeRailKey
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi")
class GlobalPolishAndDiscoverReworkRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `MPAA formatter strips geographic locations and festivals while preserving content advisories`() {
        assertEquals("", MpaaAdvisoryFormatter.formatReason("R", "Los Angeles, California"))
        assertEquals("", MpaaAdvisoryFormatter.formatReason("PG-13", "New York City, New York"))
        assertEquals("", MpaaAdvisoryFormatter.formatReason("R", "Toronto International Film Festival"))
        assertEquals("", MpaaAdvisoryFormatter.formatReason("R", "Sundance Film Festival (premiere)"))
        assertEquals("", MpaaAdvisoryFormatter.formatReason("PG-13", "IMAX Limited"))
        assertEquals("", MpaaAdvisoryFormatter.formatReason("R", "United States"))

        val valid = MpaaAdvisoryFormatter.formatReason(
            "R",
            "Rated R for strong bloody violence, language throughout, and some sexual content"
        )
        assertTrue(valid.contains("violence", ignoreCase = true))
        assertTrue(valid.contains("language", ignoreCase = true))
    }

    @Test
    fun `EpisodeCodeFormatter and CalendarEntry standardize season and episode to S01 colon E04`() {
        assertEquals("S01 : E04", EpisodeCodeFormatter.format(1, 4))
        assertEquals("S12 : E09", EpisodeCodeFormatter.format(12, 9))

        val entry = CalendarEntry(
            id = "ep_1",
            mediaKey = "tv_95396",
            title = "Severance",
            mediaType = MediaType.SHOW,
            airDate = "2026-04-08",
            seasonNumber = 1,
            episodeNumber = 4
        )
        assertEquals("S01 : E04", entry.codeLabel)
    }

    @Test
    fun `RottenTomatoesBadge and MetacriticBadge render visual icons without RT or Meta text`() {
        assertEquals(TomatometerTier.CERTIFIED_FRESH, TomatometerTier.fromPercent(91))
        assertEquals(TomatometerTier.FRESH, TomatometerTier.fromPercent(68))
        assertEquals(TomatometerTier.ROTTEN, TomatometerTier.fromPercent(42))

        composeRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Row {
                    RottenTomatoesBadge(scoreText = "91%", testTag = "rt_cf")
                    RottenTomatoesBadge(scoreText = "68%", testTag = "rt_fresh")
                    RottenTomatoesBadge(scoreText = "42%", testTag = "rt_rotten")
                    MetacriticBadge(scoreText = "84", testTag = "meta_badge")
                }
            }
        }

        composeRule.onNodeWithTag("rt_cf").assertIsDisplayed().assertTextContains("91%", substring = true)
        composeRule.onNodeWithTag("rt_cf_icon_certified_fresh", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("rt_fresh").assertIsDisplayed().assertTextContains("68%", substring = true)
        composeRule.onNodeWithTag("rt_fresh_icon_fresh", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("rt_rotten").assertIsDisplayed().assertTextContains("42%", substring = true)
        composeRule.onNodeWithTag("rt_rotten_icon_rotten", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("meta_badge").assertIsDisplayed().assertTextContains("84", substring = true)
        composeRule.onNodeWithTag("meta_badge_logo", useUnmergedTree = true).assertIsDisplayed()

        assertEquals(0, composeRule.onAllNodesWithText("RT", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Meta", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `Calendar grid hides Heat and Ultra chips while keeping preview quick actions renamed to Heat and Ultra`() {
        val entry = CalendarEntry(
            id = "cal_1",
            mediaKey = "tv_83867",
            title = "Andor",
            mediaType = MediaType.SHOW,
            airDate = "2026-04-08",
            seasonNumber = 2,
            episodeNumber = 4,
            episodeTitle = "Ever Been to Ghorman?",
            vodApps = listOf("Heat", "Ultra")
        )
        val state = EmberUiState(
            isTraktConnected = true,
            calendarWeekStartIso = "2026-04-06",
            calendarViewMode = "grid",
            traktCalendar = listOf(entry)
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onOpenSettings = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    onWatchHeatVod = {},
                    onWatchVodUltra = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Grid cell card must NOT render availability chips
        composeRule.onNodeWithTag("calendar_grid_cell_avail_${entry.id}", useUnmergedTree = true).assertDoesNotExist()
        // Preview quick actions use "Watch on Heat" / "Watch on Ultra" (never "Heat VOD" / "VOD Ultra")
        composeRule.onNodeWithTag("calendar_preview_watch_heat_vod").assertTextContains("Watch on Heat", substring = true)
        composeRule.onNodeWithTag("calendar_preview_watch_vod_ultra").assertTextContains("Watch on Ultra", substring = true)
        assertEquals(0, composeRule.onAllNodesWithText("Heat VOD", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("VOD Ultra", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `resolveInitialDetailSeasonNumber focuses first season with unwatched episode or Season 1 when all or none watched`() {
        val s1 = EmberSeason(number = 1, episodes = listOf(EmberEpisode(1, "Ep1"), EmberEpisode(2, "Ep2")))
        val s2 = EmberSeason(number = 2, episodes = listOf(EmberEpisode(1, "Ep1"), EmberEpisode(2, "Ep2")))
        val s3 = EmberSeason(number = 3, episodes = listOf(EmberEpisode(1, "Ep1")))
        val seasons = listOf(s1, s2, s3)

        // None watched -> Season 1
        assertEquals(1, resolveInitialDetailSeasonNumber(seasons, emptySet()))

        // Season 1 fully watched, Season 2 unwatched -> Season 2
        assertEquals(2, resolveInitialDetailSeasonNumber(seasons, setOf(1 to 1, 1 to 2)))

        // Season 1 partially watched -> Season 1
        assertEquals(1, resolveInitialDetailSeasonNumber(seasons, setOf(1 to 1)))

        // All episodes watched -> Season 1
        assertEquals(
            1,
            resolveInitialDetailSeasonNumber(seasons, setOf(1 to 1, 1 to 2, 2 to 1, 2 to 2, 3 to 1))
        )
    }

    @Test
    fun `Detail-Shows removes cast from hero, moves cast to Show Overview via Info chip above Trailer, and removes episode info buttons`() {
        val showCard = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022, imdb = 8.7, rt = 97.0, mc = 83.0)
        val seasons = listOf(
            EmberSeason(number = 1, episodes = listOf(EmberEpisode(1, "Good News About Hell", heatId = "h1"))),
            EmberSeason(number = 2, episodes = listOf(EmberEpisode(1, "Hello, Ms. Cobel", heatId = "h2")))
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "Ultra", quality = "4K")
            )
        )
        val header = ImdbHeaderBarUiModel(
            imdbRating = "8.7",
            rottenTomatoes = "97%",
            metascore = "83",
            contentRating = "TV-MA",
            mainCast = listOf(
                EpisodeCastMember(id = 101, name = "Adam Scott", character = "Mark Scout", profileUrl = null, order = 0)
            )
        )
        var selectedSeason = 1
        val state = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = seasons,
            selectedSeasonNumber = 1,
            watchedEpisodes = setOf(1 to 1),
            activeImdbHeaderBar = header
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberTitleOverlay(
                    state = state,
                    onClose = {},
                    onSelectSeason = { selectedSeason = it },
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()

        // Cast must NOT appear in Detail-Shows hero
        composeRule.onNodeWithTag("show_hero_cast_row").assertDoesNotExist()
        assertEquals(0, composeRule.onAllNodesWithText("Adam Scott", substring = true).fetchSemanticsNodes().size)

        // Episode info button must NOT appear on rows
        composeRule.onNodeWithTag("ep_details_1_1").assertDoesNotExist()
        composeRule.onNodeWithTag("ep_details_2_1").assertDoesNotExist()

        // Season 2 has the first unwatched episode (since S1E1 is watched) -> selected & focused
        assertEquals(2, selectedSeason)
        composeRule.onNodeWithTag("season_chip_2").assertIsFocused()

        // Info chip sits directly above Trailer chip and opens ShowOverviewOverlay containing clickable cast
        val infoBounds = composeRule.onNodeWithTag("show_overview_info_button").getBoundsInRoot()
        val trailerBounds = composeRule.onNodeWithTag("watch_trailer_button").getBoundsInRoot()
        assertTrue(infoBounds.bottom <= trailerBounds.top + 4.dp)

        composeRule.onNodeWithTag("show_overview_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("show_overview_cast_section").assertIsDisplayed()
        composeRule.onNodeWithText("Adam Scott", substring = true).assertIsDisplayed()
    }

    @Test
    fun `Home Movies removes Continue Watching, renames Sync and Recommended, and focuses last viewed or Recommended`() {
        val tabs = listOf(
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
            "builtin_trending",
            "wl_favorites"
        )
        assertEquals(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU, resolveInitialHomeRailKey(tabs, ""))
        assertEquals("wl_favorites", resolveInitialHomeRailKey(tabs, "wl_favorites"))
        assertEquals(HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU, resolveInitialHomeRailKey(tabs, "continue_watching"))

        val movie = EmberCard(key = "movie/10", type = "movie", title = "Interstellar", year = 2014, imdb = 8.7)
        val state = EmberUiState(
            filters = EmberFilters(type = "movie"),
            lastViewedHomeRailId = "",
            continueWatchingItems = listOf(ContinueWatchingRailItem(card = movie, progressFraction = 0.4f)),
            homeWatchlistRails = listOf(
                EmberHomeWatchlistRail(
                    watchlistId = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                    name = "Recommended",
                    source = "builtin",
                    items = listOf(movie),
                    isBuiltinCurated = true
                ),
                EmberHomeWatchlistRail(
                    watchlistId = "wl_favorites",
                    name = "Favorites",
                    source = "local",
                    items = listOf(movie),
                    isBuiltinCurated = false
                )
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberHomeScreen(
                    state = state,
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Continue Watching chip is removed on Movies
        composeRule.onNodeWithTag("home_rail_pill_continue_watching").assertDoesNotExist()
        // Sync button says "Sync" (not "Sync Now")
        composeRule.onNodeWithTag("home_sync_now_button").assertIsDisplayed().assertTextContains("Sync", substring = false)
        // Initial focus lands on Recommended when history is empty
        composeRule.onNodeWithTag("home_rail_pill_${HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU}")
            .assertIsDisplayed()
            .assertIsFocused()
            .assertTextContains("Recommended", substring = true)
        assertEquals(0, composeRule.onAllNodesWithText("Recommended for You", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `Discover screen mirrors Home layout with top bar, category pills, ambient hero, rating badges, and clean poster grid`() {
        val card = EmberCard(key = "movie/999", type = "movie", title = "Arrival", year = 2016, imdb = 7.9, rt = 94.0, mc = 81.0)
        val item = CuratedDiscoverItem(
            card = card,
            overview = "A linguist works with the military to communicate with alien lifeforms.",
            imdbRating = "7.9",
            rottenTomatoes = "94%",
            metascore = "81",
            mpaaRating = "PG-13",
            youtubeTrailerKey = "tFMo3UJ4B4g"
        )
        val state = EmberUiState(
            discoverMediaType = "all",
            discoverCategory = DiscoverCategory.FULL_CATALOG,
            discoverItems = listOf(item),
            focusedDiscoverItem = item
        )

        composeRule.setContent {
            VSeeTrakrTheme {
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
                    onOpenTraktFilters = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("basic_filter_pills").assertIsDisplayed()
        composeRule.onNodeWithTag("open_trakt_filters_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_search_clear_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_voice_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_chips_row").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_category_chip_recommended_for_you").assertTextContains("Recommended", substring = true)
        composeRule.onNodeWithTag("home_focused_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_poster_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("discover_play_trailer_button").assertTextContains("Trailer", substring = false)
        // Visual RT & Metacritic badges in focused action strip without "RT" or "Meta" text
        composeRule.onNodeWithTag("header_rating_rt").assertIsDisplayed().assertTextContains("94%", substring = true)
        composeRule.onNodeWithTag("header_rating_metascore").assertIsDisplayed().assertTextContains("81", substring = true)
        assertEquals(0, composeRule.onAllNodesWithText("RT", substring = true).fetchSemanticsNodes().size)
    }
}
