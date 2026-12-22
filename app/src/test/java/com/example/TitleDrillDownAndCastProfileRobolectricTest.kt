package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.requestFocus
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonCombinedCreditsDto
import com.example.data.remote.TmdbPersonCreditWorkDto
import com.example.data.remote.TmdbPersonDetailDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TraktDeviceCode
import com.example.data.repository.CastCrewProfileUiModel
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.PersonFilmographyCredit
import com.example.data.repository.UserReviewItem
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchProgressSummary
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchApp
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.CastCrewProfileOverlay
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeDetailOverlay
import com.example.ember.ui.GlobalClockHeaderClearanceEnd
import com.example.ember.ui.GlobalClockOverlayEndPadding
import com.example.ember.ui.GlobalClockOverlayTopPadding
import com.example.ember.ui.GlobalClockPillHeight
import com.example.ember.ui.TvContentDescriptor
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class TitleDrillDownAndCastProfileRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var prefs: UserPreferencesDataStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = UserPreferencesDataStore(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `EmberTitleOverlay deduplicates IMDb header, shows inert red CAM badge between description and Watch Next chips`() {
        val camMovie = EmberCard(
            key = "movie/55500",
            type = "movie",
            title = "Midnight Premiere",
            year = 2026,
            imdb = 7.4,
            quality = "CAM",
            isCam = true
        )
        val detail = EmberTitleDetail(
            card = camMovie,
            overview = "A thrilling heist set across neon-lit rooftops.",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "CAM"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "CAM")
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = camMovie,
                        activeDetail = detail,
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            imdbId = "tt5550000",
                            imdbRating = "7.4",
                            imdbVotes = "12K",
                            rottenTomatoes = "82%",
                            year = "2026",
                            contentRating = "PG-13",
                            runtime = "118 min"
                        ),
                        isDetailLoading = false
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
        composeRule.waitForIdle()

        // Duplicate top IMDb bar is removed; single consolidated IMDb row is displayed
        composeRule.onNodeWithTag("nabo_imdb_header_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("title_imdb_info_row").assertIsDisplayed()
        composeRule.onNodeWithText("IMDb 7.4 (12K)").assertIsDisplayed()

        // Inert CAM badge is visible, non-clickable, positioned below description and above Watch Next chips
        val overviewBounds = composeRule.onNodeWithTag("title_overview_text").getBoundsInRoot()
        val camBadgeNode = composeRule.onNodeWithTag("title_cam_badge")
        camBadgeNode.assertIsDisplayed()
        camBadgeNode.assertHasNoClickAction()
        val camBounds = camBadgeNode.getBoundsInRoot()
        val watchNextBounds = composeRule.onNodeWithTag("watch_heat_vod_button").getBoundsInRoot()

        assertTrue("CAM badge should appear below overview", camBounds.top >= overviewBounds.bottom)
        assertTrue("CAM badge should appear above Watch Next chips", camBounds.bottom <= watchNextBounds.top)

        // Movie Watch chips follow naming convention ("Watch on..."); Search Heat removed
        composeRule.onNodeWithText("Watch on Heat").assertIsDisplayed()
        composeRule.onNodeWithText("Watch on Ultra").assertIsDisplayed()
        composeRule.onNodeWithTag("search_heat_vod_button").assertDoesNotExist()
    }

    @Test
    fun `Consolidated watchlist chip opens modal without item counts and toggles green checkmark immediately`() {
        val card = EmberCard(key = "movie/101", type = "movie", title = "Arrival", year = 2016)
        val watchlists = listOf(
            UnifiedWatchlistSummary(id = "wl_scifi", cleanName = "Sci-Fi Favorites", rawName = "Sci-Fi Favorites", itemCount = 14, source = "local"),
            UnifiedWatchlistSummary(id = "wl_weekend", cleanName = "Weekend Queue", rawName = "Weekend Queue", itemCount = 9, source = "trakt")
        )
        var membership by mutableStateOf(mapOf("movie_101" to setOf("wl_scifi")))

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = card,
                        activeDetail = EmberTitleDetail(card = card),
                        unifiedWatchlists = watchlists,
                        watchlistMembershipByKey = membership,
                        isTraktConnected = true
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleUnifiedWatchlist = { wlId, _ ->
                        val current = membership["movie_101"].orEmpty().toMutableSet()
                        if (!current.add(wlId)) current.remove(wlId)
                        membership = mapOf("movie_101" to current)
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Old separate watchlist buttons are completely removed
        composeRule.onNodeWithTag("trakt_watchlist_toggle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("synced_list_picker_button").assertDoesNotExist()
        composeRule.onNodeWithTag("vsee_list_picker_button").assertDoesNotExist()

        // Single consolidated circular Bookmark icon button shows "In Watchlist (1)" contentDescription
        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("In Watchlist (1)").assertIsDisplayed()

        // Click to open Watchlists Selector Modal
        composeRule.onNodeWithTag("consolidated_watchlist_chip").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("watchlists_selector_modal").assertIsDisplayed()
        // Clean names without item counts (no "(14)" or "(9)")
        composeRule.onNodeWithText("Sci-Fi Favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Weekend Queue").assertIsDisplayed()
        composeRule.onNodeWithText("Sci-Fi Favorites (14)").assertDoesNotExist()
        composeRule.onNodeWithText("Weekend Queue (9)").assertDoesNotExist()

        // Green checkmark present on wl_scifi, absent on wl_weekend
        composeRule.onNodeWithTag("watchlist_modal_check_wl_scifi", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("watchlist_modal_check_wl_weekend", useUnmergedTree = true).assertDoesNotExist()

        // Click Weekend Queue -> immediately adds green checkmark and updates chip count to (2)
        composeRule.onNodeWithTag("watchlist_modal_item_wl_weekend").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watchlist_modal_check_wl_weekend", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("watchlists_selector_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("In Watchlist (2)").assertIsDisplayed()
    }

    @Test
    fun `Watch Next chips auto-resolve next unwatched available episode and disable when 0 remain`() {
        val card = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022)
        val detail = EmberTitleDetail(
            card = card,
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "1080p")
            )
        )
        val season1 = EmberSeason(
            number = 1,
            sources = listOf("heatvod", "heatvod_ultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Good News About Hell", airDate = "2022-02-18", heatId = "ep_1"),
                EmberEpisode(episode = 2, title = "Half Loop", airDate = "2022-02-18", heatId = "ep_2"),
                EmberEpisode(episode = 3, title = "Future Finale", airDate = "2099-01-01", heatId = "ep_3")
            )
        )

        // With E1 watched, next unwatched available episode is S1E2 (not future E3)
        val nextHeat = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = listOf(season1),
            watchedEpisodes = setOf(1 to 1),
            targetApp = EmberWatchApp.HeatVod,
            todayIso = "2026-12-02"
        )
        assertNotNull(nextHeat)
        assertEquals(2, nextHeat!!.second.episode)

        // When both aired episodes (E1, E2) are watched, 0 unwatched available episodes remain -> null
        val noneLeft = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = listOf(season1),
            watchedEpisodes = setOf(1 to 1, 1 to 2),
            targetApp = EmberWatchApp.HeatVod,
            todayIso = "2026-12-02"
        )
        assertNull(noneLeft)

        var watchedSet by mutableStateOf(setOf(1 to 1))
        var launchedPair: Pair<Int, Int>? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = card,
                        activeDetail = detail,
                        activeSeasons = listOf(season1),
                        selectedSeasonNumber = 1,
                        watchedEpisodes = watchedSet,
                        isDetailLoading = false
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, s, e ->
                        if (s != null && e != null) launchedPair = s.number to e.episode
                    },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Enabled while S1E2 is unwatched -> clicking launches directly to S1E2
        composeRule.onNodeWithTag("watch_heat_vod_button").assertIsEnabled().performClick()
        assertEquals(1 to 2, launchedPair)

        // Mark S1E2 watched too -> 0 available unwatched episodes remain -> both Watch Next chips disabled
        watchedSet = setOf(1 to 1, 1 to 2)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watch_heat_vod_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("watch_vod_ultra_button").assertIsNotEnabled()
    }

    @Test
    fun `TvShowReferenceDetailLayout displays metadata header, Trailer modal, Mark Season batch dialog with Continue Watching removal, Watch Progress, and 4 ordered episode controls`() {
        val card = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Breaking Bad",
            year = 2008,
            imdb = 9.5,
            rt = 96.0,
            quality = "1080p",
            genres = listOf("Crime", "Drama")
        )
        val detail = EmberTitleDetail(
            card = card,
            overview = "A high school chemistry teacher turns to manufacturing methamphetamine.",
            trailer = "HhesaQXLuRY",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "1080p"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "1080p")
            )
        )
        val season1 = EmberSeason(
            number = 1,
            sources = listOf("heatvod", "heatvod_ultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Pilot", airDate = "2008-01-20", heatId = "ep_1"),
                EmberEpisode(episode = 2, title = "Cat's in the Bag...", airDate = "2008-01-27", heatId = "")
            )
        )
        val epMap = mapOf(
            (1 to 1) to EpisodeWatchProgressEntity(
                episodeKey = "tv_1399_s1_e1",
                showMediaKey = "tv_1399",
                seasonNumber = 1,
                episodeNumber = 1,
                title = "Pilot",
                overview = "Walter White receives a life-changing diagnosis.",
                airDate = "2008-01-20",
                runtimeMinutes = 58,
                isWatched = true
            ),
            (1 to 2) to EpisodeWatchProgressEntity(
                episodeKey = "tv_1399_s1_e2",
                showMediaKey = "tv_1399",
                seasonNumber = 1,
                episodeNumber = 2,
                title = "Cat's in the Bag...",
                overview = "Walt and Jesse attempt to clean up after their first cook.",
                airDate = "2008-01-27",
                runtimeMinutes = 48,
                voteAverage = 8.7,
                isWatched = false
            )
        )

        var toggledEp: Pair<Int, Int>? = null
        var openedDetailEp: Int? = null
        var allSeasonsMarked: Boolean? = null
        var removedFromContinueWatching = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = card,
                        activeDetail = detail,
                        activeSeasons = listOf(season1),
                        selectedSeasonNumber = 1,
                        watchedEpisodes = setOf(1 to 1),
                        activeEpisodeProgressMap = epMap,
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            imdbId = "tt0903747",
                            imdbRating = "9.5",
                            imdbVotes = "2.7M",
                            rottenTomatoes = "96%",
                            year = "2008",
                            contentRating = "TV-MA",
                            tvContentDescriptors = listOf("L", "V", "AS"),
                            mainCast = listOf(
                                EpisodeCastMember(17419, "Bryan Cranston", "Walter White", null, order = 0),
                                EpisodeCastMember(84497, "Aaron Paul", "Jesse Pinkman", null, order = 1)
                            )
                        ),
                        activeWatchSummary = WatchProgressSummary(
                            mediaKey = "tv_1399",
                            isShow = true,
                            percentComplete = 50,
                            progressFraction = 0.5f,
                            watchedCount = 1,
                            totalAiredCount = 2,
                            unwatchedAiredCount = 1,
                            currentEpisode = "S01E02",
                            originalAirDate = "Jan 20, 2008",
                            lastWatchedDate = "Dec 8, 2026"
                        ),
                        isDetailLoading = false
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, s, e -> toggledEp = s to e },
                    onToggleAllSeasonsWatched = { watched -> allSeasonsMarked = watched },
                    onOpenEpisodeDetail = { _, _, ep -> openedDetailEp = ep.episode },
                    isInContinueWatching = true,
                    onRemoveFromContinueWatching = { removedFromContinueWatching = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Top Header Bar metadata pills + inline TV rating descriptors (TV-MA | L V AS)
        composeRule.onNodeWithTag("show_detail_header_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_year").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_mpaa").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_parental_descriptors_row").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_descriptor_badge_L").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_descriptor_badge_V").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_descriptor_badge_AS").assertIsDisplayed()
        val mpaaBounds = composeRule.onNodeWithTag("header_meta_mpaa").getBoundsInRoot()
        val descriptorsBounds = composeRule.onNodeWithTag("tv_parental_descriptors_row").getBoundsInRoot()
        assertTrue("TV descriptors must appear immediately after TV-MA", descriptorsBounds.left >= mpaaBounds.right)
        composeRule.onNodeWithTag("header_meta_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("header_rating_imdb").assertIsDisplayed()
        composeRule.onNodeWithTag("header_rating_rt").assertIsDisplayed()

        // 2. Left 2:3 poster + Right genres, overview, Main Cast, Action Controls + Watch Progress
        val posterBounds = composeRule.onNodeWithTag("show_detail_poster").assertIsDisplayed().getBoundsInRoot()
        val trailerBounds = composeRule.onNodeWithTag("watch_trailer_button").assertIsDisplayed().getBoundsInRoot()
        assertTrue("Trailer pill must sit directly below poster", trailerBounds.top >= posterBounds.bottom)

        composeRule.onNodeWithTag("show_detail_genres").assertIsDisplayed()
        composeRule.onNodeWithTag("title_overview_text").assertIsDisplayed()
        composeRule.onNodeWithTag("title_main_cast_section").assertDoesNotExist()
        composeRule.onNodeWithTag("nabo_watch_info_panel").assertIsDisplayed()
        composeRule.onNodeWithText("1 unwatched").assertIsDisplayed()

        // 3. Vertical hierarchy: Action Row -> Season Tabs Row -> First Episode
        val actionRowBounds = composeRule.onNodeWithTag("title_detail_action_row").getBoundsInRoot()
        val seasonTabsBounds = composeRule.onNodeWithTag("season_tabs_row").getBoundsInRoot()
        val firstEpisodeBounds = composeRule.onNodeWithTag("episode_row_1_1").getBoundsInRoot()
        assertTrue("Season tabs must be below action controls", seasonTabsBounds.top >= actionRowBounds.bottom)
        assertTrue("First episode must be below season tabs", firstEpisodeBounds.top >= seasonTabsBounds.bottom)

        // 4. Mark Season ... opens Season Batch Dialog with Mark All Seasons Watched & Remove from Continue Watching
        composeRule.onNodeWithTag("mark_season_batch_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("season_batch_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("mark_all_seasons_watched_button").performClick()
        composeRule.waitForIdle()
        assertEquals(true, allSeasonsMarked)

        composeRule.onNodeWithTag("mark_season_batch_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("title_remove_continue_watching_button").performClick()
        composeRule.waitForIdle()
        assertTrue(removedFromContinueWatching)

        // 5. Trailer pill opens internal TrailerPlayer modal overlay
        composeRule.onNodeWithTag("watch_trailer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_trailer_player_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_trailer_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_trailer_player_overlay").assertDoesNotExist()

        // 6. Verify Show Info chip above Trailer opens the full Show Overview overlay
        val showInfoBounds = composeRule.onNodeWithTag("show_overview_info_button").getBoundsInRoot()
        val showTrailerBounds = composeRule.onNodeWithTag("watch_trailer_button").getBoundsInRoot()
        assertTrue(showInfoBounds.bottom <= showTrailerBounds.top + 4.dp)
        composeRule.onNodeWithTag("show_overview_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("show_overview_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_overview_overlay").assertDoesNotExist()

        // 7. Verify Episode 1 right-side controls in exact horizontal order:
        // 1. Heat -> 2. Ultra -> 3. Watched Checkmark (and NO episode info button)
        val ep1HeatBounds = composeRule.onNodeWithTag("ep_heat_vod_1_1").getBoundsInRoot()
        val ep1UltraBounds = composeRule.onNodeWithTag("ep_vod_ultra_1_1").getBoundsInRoot()
        val ep1WatchedBounds = composeRule.onNodeWithTag("ep_watched_toggle_1_1").getBoundsInRoot()
        assertTrue(ep1HeatBounds.left < ep1UltraBounds.left)
        assertTrue(ep1UltraBounds.left < ep1WatchedBounds.left)
        composeRule.onNodeWithTag("ep_details_1_1").assertDoesNotExist()
        composeRule.onNodeWithTag("ep_details_1_2").assertDoesNotExist()

        // Episode 2 has empty heatId -> Heat disabled, Ultra enabled
        composeRule.onNodeWithTag("ep_heat_vod_1_2").assertIsNotEnabled()
        composeRule.onNodeWithTag("ep_vod_ultra_1_2").assertIsEnabled()

        // 8. Focusing an episode pill dynamically updates top ratings bar & description section
        composeRule.onNodeWithTag("ep_vod_ultra_1_2").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("focused_episode_header_code")
            .assertIsDisplayed()
            .assertTextEquals("S01 : E02")
        composeRule.onNodeWithTag("header_meta_runtime").assertIsDisplayed()
        composeRule.onNodeWithText("48 min").assertIsDisplayed()
        composeRule.onNodeWithTag("focused_episode_rating_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Ep 8.7").assertIsDisplayed()
        composeRule.onNodeWithTag("focused_episode_header_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Walt and Jesse attempt to clean up after their first cook.").assertIsDisplayed()

        // Returning focus to show header control restores show-level ratings & synopsis
        composeRule.onNodeWithTag("title_back_button").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("focused_episode_header_code").assertDoesNotExist()
        composeRule.onNodeWithTag("focused_episode_header_panel").assertDoesNotExist()
        composeRule.onNodeWithText("A high school chemistry teacher turns to manufacturing methamphetamine.").assertIsDisplayed()

        // Clicking Watched checkmark triggers callback
        composeRule.onNodeWithTag("ep_watched_toggle_1_2").performClick()
        assertEquals(1 to 2, toggledEp)
    }

    @Test
    fun `MovieReferenceDetailLayout matches Detail-Movies design with inline rating reason, watch progress, portrait cast, and TMDB reviews dialog`() {
        val movieCard = EmberCard(
            key = "movie/1022789",
            type = "movie",
            title = "Inside Out 2",
            year = 2024,
            imdb = 7.5,
            rt = 91.0,
            mc = 73.0,
            quality = "HD",
            genres = listOf("Adventure", "Animation", "Comedy", "Drama", "Family")
        )
        val movieDetail = EmberTitleDetail(
            card = movieCard,
            overview = "Teenager Riley's mind headquarters is undergoing a sudden demolition to make room for something entirely unexpected: new Emotions.",
            trailer = "LEjhY15eCx0",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "HD"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "HD")
            )
        )
        var openedPersonName: String? = null
        var toggledWatched = false
        var removedContinueWatching = false
        var launchedHeat = false
        var launchedUltra = false

        val castWithCrew = listOf(
            EpisodeCastMember(id = 1002, name = "Maya Hawke", character = "Anxiety (voice)", profileUrl = null, order = 1),
            EpisodeCastMember(id = 1001, name = "Amy Poehler", character = "Joy (voice)", profileUrl = null, order = 0),
            EpisodeCastMember(id = 9999, name = "Kelsey Mann", character = "", profileUrl = null, job = "Director", department = "Directing", isCrew = true, order = 0)
        )
        val reviews = listOf(
            UserReviewItem(
                id = "rev_1",
                author = "JC",
                rating = "5/10",
                content = "It's fine. It's Pixar. You can't deny the craftsmanship.",
                createdAt = "Jun 28, 2024",
                fiveStarScore = "2.5 ★",
                fullContent = "It's fine. It's Pixar. You can't deny the craftsmanship. Here is the extended full review paragraph."
            ),
            UserReviewItem(
                id = "rev_2",
                author = "Troy Falls",
                rating = "10/10",
                content = "This movie left a huge impression on me.",
                createdAt = "Jul 1, 2024",
                fiveStarScore = "5 ★",
                fullContent = "This movie left a huge impression on me. I was very pleased to discover that this movie was even more enjoyable."
            )
        )

        var activeReviews by mutableStateOf(reviews)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = movieCard,
                        activeDetail = movieDetail,
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            imdbId = "tt22022452",
                            imdbRating = "7.5",
                            imdbVotes = "264.7K",
                            rottenTomatoes = "91%",
                            metascore = "73",
                            year = "2024",
                            contentRating = "PG",
                            mpaaReason = "Rated PG for some thematic elements",
                            runtime = "97 min",
                            runtimeMinutes = 97,
                            releaseDateFormatted = "Jan 1, 2024",
                            mainCast = castWithCrew,
                            reviews = activeReviews
                        ),
                        isDetailLoading = false
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> launchedHeat = true },
                    onLaunchVodUltra = { _, _, _ -> launchedUltra = true },
                    onPlayTrailer = {},
                    onToggleMovieWatched = { toggledWatched = true },
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onOpenPersonProfile = { _, name, _ -> openedPersonName = name },
                    isInContinueWatching = true,
                    onRemoveFromContinueWatching = { removedContinueWatching = true }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Top Header Bar metadata pills including inline rating reason right after MPAA rating
        composeRule.onNodeWithTag("header_meta_year").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_mpaa").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_rating_reason").assertIsDisplayed()
        val mpaaBounds = composeRule.onNodeWithTag("header_meta_mpaa").getBoundsInRoot()
        val reasonBounds = composeRule.onNodeWithTag("header_meta_rating_reason").getBoundsInRoot()
        assertTrue("Movie rating reason must appear right after MPAA badge", reasonBounds.left >= mpaaBounds.right)
        composeRule.onNodeWithTag("header_meta_runtime").assertIsDisplayed()
        composeRule.onNodeWithTag("header_meta_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("header_rating_imdb").assertIsDisplayed()
        composeRule.onNodeWithTag("header_rating_rt").assertIsDisplayed()
        composeRule.onNodeWithTag("header_rating_metascore").assertIsDisplayed()

        // 2. Left 2:3 Poster + Watch Progress Card (00:00 / 01:37)
        composeRule.onNodeWithTag("movie_detail_poster").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_detail_genres").assertIsDisplayed()
        composeRule.onNodeWithTag("nabo_watch_info_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Watch Progress • 0%").assertIsDisplayed()
        composeRule.onNodeWithText("00:00").assertIsDisplayed()
        composeRule.onNodeWithText("01:37").assertIsDisplayed()

        // 3. Action Pills Row: Trailer, Bookmark, Watch on Heat VOD, Watch on VOD Ultra, Mark Watched, Remove
        composeRule.onNodeWithTag("watch_trailer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_trailer_player_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_trailer_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("show_trailer_player_overlay").assertDoesNotExist()

        composeRule.onNodeWithTag("watch_heat_vod_button").performClick()
        composeRule.onNodeWithTag("watch_vod_ultra_button").performClick()
        composeRule.onNodeWithTag("movie_watched_toggle_button").performClick()
        composeRule.onNodeWithTag("title_remove_continue_watching_button").performClick()
        assertTrue(launchedHeat)
        assertTrue(launchedUltra)
        assertTrue(toggledWatched)
        assertTrue(removedContinueWatching)

        // 4. Portrait Cast Row: Main Cast sorted by billing order (Amy Poehler before Maya Hawke), Crew excluded
        composeRule.onNodeWithTag("movie_cast_portrait_row").assertIsDisplayed()
        val amyBounds = composeRule.onNodeWithTag("movie_cast_card_amy_poehler").assertIsDisplayed().getBoundsInRoot()
        val mayaBounds = composeRule.onNodeWithTag("movie_cast_card_maya_hawke").assertIsDisplayed().getBoundsInRoot()
        assertTrue("Cast must be sorted by TMDB billing order ascending", amyBounds.left < mayaBounds.left)
        composeRule.onNodeWithTag("movie_cast_card_kelsey_mann").assertDoesNotExist()

        composeRule.onNodeWithTag("movie_cast_card_amy_poehler").performClick()
        assertEquals("Amy Poehler", openedPersonName)

        // 5. Reviews Strip: shows real TMDB 5-star badge, opens Review Reader Dialog, hides cleanly when empty
        composeRule.onNodeWithTag("movie_reviews_row").assertIsDisplayed()
        composeRule.onNodeWithText("2.5 ★").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_review_card_rev_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movie_review_reader_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("It's fine. It's Pixar. You can't deny the craftsmanship. Here is the extended full review paragraph.").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_review_reader_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movie_review_reader_dialog").assertDoesNotExist()

        // When reviews are empty, reviews strip hides cleanly
        activeReviews = emptyList()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("movie_reviews_row").assertDoesNotExist()
    }

    @Test
    fun `Global clock padding constants and TvContentDescriptor parser support TV-MA L V AS`() {
        assertEquals(12.dp, GlobalClockOverlayTopPadding)
        assertEquals(20.dp, GlobalClockOverlayEndPadding)
        assertEquals(38.dp, GlobalClockPillHeight)
        assertEquals(196.dp, GlobalClockHeaderClearanceEnd)

        val parsed = TvContentDescriptor.parseDescriptors(
            rawCodes = emptyList(),
            advisoryText = "",
            ratingString = "TV-MA (L, V, AS)"
        )
        assertEquals(listOf("L", "V", "AS"), parsed.map { it.code })
    }

    @Test
    fun `EpisodeDetailOverlay renders all sections and opens Cast & Crew Profile on chip click`() {
        val epModel = EpisodeDetailUiModel(
            showMediaKey = "tv_1399",
            showTmdbId = 1399,
            showTitle = "Breaking Bad",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeCode = "S01E01",
            title = "Pilot",
            overview = "Walter White begins a secret double life in Albuquerque.",
            stillUrl = null,
            originalAirDate = "Jan 20, 2008",
            rawAirDate = "2008-01-20",
            runtimeMinutes = 58,
            tmdbRating = "8.9",
            imdbRating = "9.1",
            imdbVotes = "45,000",
            metascore = "85",
            rottenTomatoes = "96%",
            rottenTomatoesConsensus = "A razor-sharp premiere powered by Bryan Cranston.",
            director = "Vince Gilligan",
            writer = "Vince Gilligan",
            episodeImdbId = "tt0959621",
            cast = listOf(EpisodeCastMember(17419, "Bryan Cranston", "Walter White", null)),
            guestStars = emptyList(),
            crew = listOf(EpisodeCastMember(66633, "Vince Gilligan", "", null, job = "Director", department = "Directing")),
            reviews = listOf(UserReviewItem("r1", "TVFan", "10", "Unforgettable series premiere.", "2024-01-01")),
            lastWatchedDate = "May 15, 2026",
            percentComplete = 100,
            progressFraction = 1.0f,
            isWatched = true
        )

        var clickedPerson: EpisodeCastMember? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EpisodeDetailOverlay(
                    detail = epModel,
                    canLaunchHeatVod = true,
                    canLaunchVodUltra = true,
                    onClose = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onToggleWatched = {},
                    onOpenPersonProfile = { clickedPerson = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("episode_section_overview").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_section_ratings").assertIsDisplayed()
        composeRule.onNodeWithText("IMDb 9.1 (45,000)").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_detail_rating_rt").assertIsDisplayed().assertTextContains("96%", substring = true)
        composeRule.onNodeWithText("A razor-sharp premiere powered by Bryan Cranston.").assertIsDisplayed()

        // Scroll to Cast & Crew section and click Cast chip -> triggers Cast & Crew Profile navigation
        composeRule.onNodeWithTag("episode_detail_lazy_list")
            .performScrollToNode(hasTestTag("episode_section_cast_crew"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("episode_person_chip_17419_bryan_cranston").performClick()
        assertEquals("Bryan Cranston", clickedPerson?.name)
    }

    @Test
    fun `CastCrewProfileOverlay shows IMDb bio, filmography, and opens title or watchlist selector`() {
        val profile = CastCrewProfileUiModel(
            personId = 17419,
            name = "Bryan Cranston",
            knownForDepartment = "Acting",
            biography = "Emmy and Tony Award-winning American actor best known for Breaking Bad.",
            birthday = "1956-03-07",
            placeOfBirth = "Hollywood, California, USA",
            imdbId = "nm0186505",
            filmography = listOf(
                PersonFilmographyCredit(
                    tmdbId = 1399,
                    mediaType = "show",
                    title = "Breaking Bad",
                    year = 2008,
                    roleOrJob = "Walter White",
                    rating = 8.9
                ),
                PersonFilmographyCredit(
                    tmdbId = 68734,
                    mediaType = "movie",
                    title = "Argo",
                    year = 2012,
                    roleOrJob = "Jack O'Donnell",
                    rating = 7.7
                )
            )
        )
        val watchlists = listOf(
            UnifiedWatchlistSummary(id = "wl_drama", cleanName = "Top Dramas", rawName = "Top Dramas", itemCount = 5, source = "local")
        )
        var openedCard: EmberCard? = null
        var toggledWatchlistId: String? = null

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                CastCrewProfileOverlay(
                    profile = profile,
                    state = EmberUiState(unifiedWatchlists = watchlists),
                    onClose = {},
                    onOpenTitle = { openedCard = it },
                    onToggleWatchlist = { wlId, _ -> toggledWatchlistId = wlId }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("cast_crew_profile_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("person_profile_bio_section").assertIsDisplayed()
        composeRule.onNodeWithText("IMDb: nm0186505").assertIsDisplayed()
        composeRule.onNodeWithText("Breaking Bad").assertIsDisplayed()

        // Clicking Open on a filmography credit invokes onOpenTitle
        composeRule.onNodeWithTag("filmography_open_show_1399").performClick()
        assertEquals("Breaking Bad", openedCard?.title)

        // Clicking Watchlist on a filmography credit opens WatchlistsSelectorModal & toggles immediately
        composeRule.onNodeWithTag("filmography_watchlist_movie_68734").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watchlist_modal_item_wl_drama").performClick()
        assertEquals("wl_drama", toggledWatchlistId)
    }

    @Test
    fun `MetadataRepository fetchPersonProfile parses TMDB bio and sorted filmography`() = runBlocking {
        val fakeTmdb = object : StubTmdbV3Service() {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto()
            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto()
            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()
            override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String) = TmdbEpisodeDto()
            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun getPersonDetails(
                personId: Int,
                appendToResponse: String
            ): TmdbPersonDetailDto = TmdbPersonDetailDto(
                id = personId,
                name = "Bryan Cranston",
                biography = "Acclaimed actor.",
                birthday = "1956-03-07",
                placeOfBirth = "Los Angeles, CA",
                knownForDepartment = "Acting",
                imdbId = "nm0186505",
                externalIds = TmdbExternalIdsDto(imdbId = "nm0186505"),
                combinedCredits = TmdbPersonCombinedCreditsDto(
                    cast = listOf(
                        TmdbPersonCreditWorkDto(
                            id = 1399,
                            mediaType = "tv",
                            name = "Breaking Bad",
                            firstAirDate = "2008-01-20",
                            character = "Walter White",
                            posterPath = "/ggFHVNu6YYI5L9pCfOacjizRGt.jpg",
                            voteAverage = 8.9,
                            popularity = 95.0
                        )
                    )
                )
            )
        }
        val fakeOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto()
            override suspend fun getEpisodeBySeriesImdbId(seriesImdbId: String, season: Int, episode: Int, apiKey: String, plot: String) = OmdbResponseDto()
        }
        val repo = MetadataRepository(
            omdbCacheDao = db.omdbCacheDao(),
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            tmdbApiKeyProvider = { "test_tmdb_key" }
        )

        val profile = repo.fetchPersonProfile(personId = 17419, personName = "Bryan Cranston")
        assertEquals("nm0186505", profile.imdbId)
        assertEquals("Acclaimed actor.", profile.biography)
        assertEquals(1, profile.filmography.size)
        assertEquals("Breaking Bad", profile.filmography.first().title)
        assertEquals("show", profile.filmography.first().mediaType)
        assertTrue(profile.filmography.first().posterUrl!!.startsWith("https://image.tmdb.org/t/p/w342/"))
    }

    @Test
    fun `WatchProgressRepository setAllSeasonsWatched marks all episodes across seasons and resets unwatched count`() = runBlocking {
        val repo = WatchProgressRepository(dao = db.watchProgressDao(), prefs = prefs)
        val episodes = listOf(
            EpisodeWatchProgressEntity(
                episodeKey = "tv_99_s1_e1", showMediaKey = "tv_99", seasonNumber = 1, episodeNumber = 1,
                title = "S1E1", airDate = "2024-01-01", isAvailable = true, isWatched = false
            ),
            EpisodeWatchProgressEntity(
                episodeKey = "tv_99_s2_e1", showMediaKey = "tv_99", seasonNumber = 2, episodeNumber = 1,
                title = "S2E1", airDate = "2025-01-01", isAvailable = true, isWatched = false
            )
        )
        db.watchProgressDao().upsertEpisodes(episodes)

        repo.setAllSeasonsWatched(
            showMediaKey = "tv_99",
            seasonNumbers = listOf(1, 2),
            watched = true
        )
        assertEquals(0, db.watchProgressDao().getUnwatchedAiredCount("tv_99", "2026-12-02"))

        repo.setAllSeasonsWatched(
            showMediaKey = "tv_99",
            seasonNumbers = listOf(1, 2),
            watched = false
        )
        assertEquals(2, db.watchProgressDao().getUnwatchedAiredCount("tv_99", "2026-12-02"))
    }

    @Test
    fun `TraktDeviceCode activationQrUrl uses Trakt path-segment auto-fill format`() {
        val code = TraktDeviceCode(
            deviceCode = "dev_1",
            userCode = "ZX99-88AB",
            verificationUrl = "https://trakt.tv/activate/",
            expiresInSec = 600,
            intervalSec = 5
        )
        assertEquals("https://trakt.tv/activate/ZX99-88AB", code.activationQrUrl)
    }

    @Test
    fun `EmberTitleOverlay keeps SeasonBatch buttons non-collapsed and all episodes visible and scrollable when all watched on compact 540dp TV viewport`() {
        val showCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Breaking Bad",
            year = 2008,
            imdb = 9.5,
            genres = listOf("Drama", "Crime", "Thriller")
        )
        val season1Episodes = (1..8).map { epNum ->
            EmberEpisode(
                episode = epNum,
                title = "Episode $epNum Title",
                airDate = "2008-01-${(10 + epNum).toString().padStart(2, '0')}",
                heatId = "ep_s1_$epNum"
            )
        }
        val season2Episodes = (1..4).map { epNum ->
            EmberEpisode(
                episode = epNum,
                title = "Season 2 Episode $epNum",
                airDate = "2009-03-${(10 + epNum).toString().padStart(2, '0')}",
                heatId = "ep_s2_$epNum"
            )
        }
        val seasons = listOf(
            EmberSeason(number = 1, sources = listOf("heatvod", "heatvod_ultra"), episodes = season1Episodes),
            EmberSeason(number = 2, sources = listOf("heatvod", "heatvod_ultra"), episodes = season2Episodes)
        )
        val allWatchedPairs = (season1Episodes.map { 1 to it.episode } + season2Episodes.map { 2 to it.episode }).toSet()
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "A high school chemistry teacher diagnosed with inoperable lung cancer turns to manufacturing and selling methamphetamine with a former student in order to secure his family's future.",
            cast = listOf("Bryan Cranston", "Aaron Paul", "Anna Gunn", "Dean Norris", "Bob Odenkirk"),
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "4K")
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                // Simulate a compact 540dp Android TV viewport (e.g., 1080p @ 320dpi on vSeeBox V6 Plus)
                Box(modifier = Modifier.size(960.dp, 540.dp)) {
                    EmberTitleOverlay(
                        state = EmberUiState(
                            activeCard = showCard,
                            activeDetail = detail,
                            activeSeasons = seasons,
                            selectedSeasonNumber = 1,
                            watchedEpisodes = allWatchedPairs,
                            filters = EmberFilters(watchedFilter = WatchedFilterMode.HIDE_WATCHED),
                            activeImdbHeaderBar = ImdbHeaderBarUiModel(
                                imdbId = "tt0903747",
                                imdbRating = "9.5",
                                imdbVotes = "2.2M",
                                rottenTomatoes = "96%",
                                year = "2008",
                                contentRating = "TV-MA",
                                runtime = "49 min",
                                mpaaReason = "Rated TV-MA for intense violence, strong language, and mature thematic elements.",
                                mainCast = listOf(
                                    EpisodeCastMember(id = 17419, name = "Bryan Cranston", character = "Walter White", profileUrl = null, order = 0),
                                    EpisodeCastMember(id = 84497, name = "Aaron Paul", character = "Jesse Pinkman", profileUrl = null, order = 1),
                                    EpisodeCastMember(id = 134531, name = "Anna Gunn", character = "Skyler White", profileUrl = null, order = 2)
                                ),
                                guestStars = listOf(
                                    EpisodeCastMember(id = 59410, name = "Giancarlo Esposito", character = "Gus Fring", profileUrl = null, isGuestStar = true, order = 0),
                                    EpisodeCastMember(id = 783, name = "Jonathan Banks", character = "Mike Ehrmantraut", profileUrl = null, isGuestStar = true, order = 1)
                                )
                            ),
                            activeWatchSummary = WatchProgressSummary(
                                mediaKey = showCard.key,
                                isShow = true,
                                percentComplete = 100,
                                progressFraction = 1f,
                                totalAiredCount = allWatchedPairs.size,
                                watchedCount = allWatchedPairs.size,
                                unwatchedAiredCount = 0
                            ),
                            isDetailLoading = false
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
        }
        composeRule.waitForIdle()

        // Watch Progress panel renders Caught Up cleanly without starving the episodes pane
        composeRule.onNodeWithTag("nabo_watch_info_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Caught Up").assertIsDisplayed()

        // Mark Season ... pill maintains non-collapsed height (>= 40.dp) and opens full Season Batch Dialog
        val markSeasonBounds = composeRule.onNodeWithTag("mark_season_batch_button")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(
            "Expected mark_season_batch_button height >= 40.dp, was ${markSeasonBounds.bottom - markSeasonBounds.top}",
            (markSeasonBounds.bottom - markSeasonBounds.top) >= 40.dp
        )

        // Individual episodes remain rendered, non-collapsed (>= 52.dp), and scrollable even when all watched + Hide Watched active
        val ep1Bounds = composeRule.onNodeWithTag("episode_row_1_1")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(
            "Expected episode_row_1_1 height >= 52.dp, was ${ep1Bounds.bottom - ep1Bounds.top}",
            (ep1Bounds.bottom - ep1Bounds.top) >= 52.dp
        )

        composeRule.onNodeWithTag("episodes_lazy_list")
            .performScrollToNode(hasTestTag("episode_row_1_8"))
        composeRule.waitForIdle()

        val ep8Bounds = composeRule.onNodeWithTag("episode_row_1_8")
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertTrue(
            "Expected episode_row_1_8 height >= 52.dp after scrolling, was ${ep8Bounds.bottom - ep8Bounds.top}",
            (ep8Bounds.bottom - ep8Bounds.top) >= 52.dp
        )
    }
}
