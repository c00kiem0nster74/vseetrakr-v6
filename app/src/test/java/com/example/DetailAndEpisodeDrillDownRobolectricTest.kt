package com.example

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbRatingItemDto
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbContentRatingCountryDto
import com.example.data.remote.TmdbContentRatingsWrapperDto
import com.example.data.remote.TmdbEpisodeCreditsDto
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonCreditDto
import com.example.data.remote.TmdbReleaseDateCountryDto
import com.example.data.remote.TmdbReleaseDateEntryDto
import com.example.data.remote.TmdbReleaseDatesWrapperDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TmdbVideoDto
import com.example.data.remote.TmdbVideosResponseDto
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressSummary
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EpisodeDetailOverlay
import com.example.ember.ui.TvContentDescriptor
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi", application = Application::class)
class DetailAndEpisodeDrillDownRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `Movie Detail Header enforces 3 strict consecutive rows, MPAA advisory reason, Main-First Cast without crew, Guest Stars row, Info before Watch, and inline trailer`() {
        val movieCard = EmberCard(
            key = "movie/603",
            type = "movie",
            title = "Oppenheimer",
            year = 2023,
            runtime = 180,
            quality = "4K",
            imdb = 8.4,
            trailerKey = "uYPbbksJxIg"
        )
        val detail = EmberTitleDetail(
            card = movieCard,
            overview = "The story of American scientist J. Robert Oppenheimer and his role in developing the atomic bomb.",
            rated = "R",
            trailer = "uYPbbksJxIg",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "4K")
            )
        )
        val header = ImdbHeaderBarUiModel(
            imdbId = "tt15398776",
            imdbRating = "8.4",
            imdbVotes = "785K",
            rottenTomatoes = "93%",
            metascore = "90",
            year = "2023",
            contentRating = "R",
            runtime = "180 min",
            mpaaReason = "Rated R for some sexuality, nudity and language.",
            // Unsorted input orders + crew member that MUST be excluded
            mainCast = listOf(
                EpisodeCastMember(id = 3, name = "Robert Downey Jr.", character = "Lewis Strauss", profileUrl = null, order = 2),
                EpisodeCastMember(id = 1, name = "Cillian Murphy", character = "J. Robert Oppenheimer", profileUrl = null, order = 0),
                EpisodeCastMember(id = 2, name = "Emily Blunt", character = "Kitty Oppenheimer", profileUrl = null, order = 1),
                EpisodeCastMember(id = 99, name = "Christopher Nolan", character = "", profileUrl = null, job = "Director", isCrew = true, order = 0)
            ),
            guestStars = listOf(
                EpisodeCastMember(id = 50, name = "Gary Oldman", character = "Harry S. Truman", profileUrl = null, isGuestStar = true, order = 0)
            ),
            trailerKey = "uYPbbksJxIg"
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = movieCard,
                        activeDetail = detail,
                        activeImdbHeaderBar = header,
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

        // 1. Strict 3-row header vertical ordering
        val row1Bounds = composeRule.onNodeWithTag("header_row_1_meta").getBoundsInRoot()
        val row2Bounds = composeRule.onNodeWithTag("header_row_2_ratings").getBoundsInRoot()
        val row3Bounds = composeRule.onNodeWithTag("header_row_3_mpaa_reason").getBoundsInRoot()

        assertTrue("Row 1 (Year/MPAA/Runtime/Resolution) must sit above Row 2 (Ratings)", row1Bounds.bottom <= row2Bounds.top)
        assertTrue("Row 2 (Ratings) must sit above Row 3 (MPAA Reason)", row2Bounds.bottom <= row3Bounds.top)

        // Verify Row 1 contents: Year | MPAA | Runtime | Resolution
        composeRule.onNodeWithTag("header_meta_year").assertTextContains("2023", substring = true)
        composeRule.onNodeWithTag("header_meta_mpaa").assertTextContains("R", substring = true)
        composeRule.onNodeWithTag("header_meta_runtime").assertTextContains("180 min", substring = true)
        composeRule.onNodeWithTag("header_meta_resolution").assertTextContains("4K", substring = true)

        // Verify Row 2 contents: IMDb + Votes | RT % | Metascore
        composeRule.onNodeWithTag("header_rating_imdb").assertTextContains("IMDb 8.4 (785K)", substring = true)
        composeRule.onNodeWithTag("header_rating_rt").assertTextContains("RT 93%", substring = true)
        composeRule.onNodeWithTag("header_rating_metascore").assertTextContains("Metascore 90", substring = true)

        // Verify Row 3 content: full MPAA Content Advisory Reason string
        composeRule.onNodeWithTag("header_row_3_mpaa_reason")
            .assertTextContains("Rated R for some sexuality, nudity and language.", substring = true)

        // 2. Main-First Cast sorted ascending by order (Cillian Murphy -> Emily Blunt -> Robert Downey Jr.)
        val cillianBounds = composeRule.onNodeWithTag("title_cast_chip_cillian_murphy").getBoundsInRoot()
        val emilyBounds = composeRule.onNodeWithTag("title_cast_chip_emily_blunt").getBoundsInRoot()
        val rdjBounds = composeRule.onNodeWithTag("title_cast_chip_robert_downey_jr_").getBoundsInRoot()
        assertTrue("Order 0 must appear before Order 1", cillianBounds.left < emilyBounds.left)
        assertTrue("Order 1 must appear before Order 2", emilyBounds.left < rdjBounds.left)

        // Crew completely excluded from cast display
        composeRule.onNodeWithTag("title_cast_chip_christopher_nolan").assertDoesNotExist()

        // Separate Guest Stars row below Main Cast
        composeRule.onNodeWithTag("title_guest_stars_row").assertIsDisplayed()
        composeRule.onNodeWithTag("title_guest_chip_gary_oldman").assertIsDisplayed()

        // 3. [ Info ] chip placed BEFORE all Watch launcher chips + default D-pad focus anchor
        val infoChip = composeRule.onNodeWithTag("detail_info_action_chip")
        val heatButton = composeRule.onNodeWithTag("watch_heat_vod_button")
        val ultraButton = composeRule.onNodeWithTag("watch_vod_ultra_button")

        infoChip.assertIsDisplayed().assertIsFocused()
        assertTrue("[ Info ] must appear before Heat VOD chip", infoChip.getBoundsInRoot().left < heatButton.getBoundsInRoot().left)
        assertTrue("Heat VOD must appear before VOD Ultra chip", heatButton.getBoundsInRoot().left < ultraButton.getBoundsInRoot().left)

        // 4. Movie watch naming conventions: "Watch on Heat VOD" / "Watch on VOD Ultra"
        composeRule.onNodeWithText("Watch on Heat VOD").assertIsDisplayed()
        composeRule.onNodeWithText("Watch on VOD Ultra").assertIsDisplayed()

        // 5. Embedded Inline YouTube Trailer Player opens directly inside detail screen
        composeRule.onNodeWithTag("embedded_inline_trailer_player").assertDoesNotExist()
        composeRule.onNodeWithTag("watch_trailer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("embedded_inline_trailer_player").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_trailer_title").assertTextContains("Oppenheimer", substring = true)
        composeRule.onNodeWithTag("inline_trailer_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("embedded_inline_trailer_player").assertDoesNotExist()
    }

    @Test
    fun `TV Show displays Watch Next labels, TV parental descriptors, and All Caught Up splash banner when 0 unwatched episodes remain`() {
        val showCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "The Wire",
            year = 2002,
            quality = "1080p"
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "Baltimore drug scene seen through the eyes of dealers and law enforcement.",
            rated = "TV-MA",
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "1080p"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "1080p")
            )
        )
        val season1 = EmberSeason(
            number = 1,
            sources = listOf("heatvod", "heatvod_ultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "The Target", airDate = "2002-06-02", heatId = "ep_1"),
                EmberEpisode(episode = 2, title = "The Detail", airDate = "2002-06-09", heatId = "ep_2")
            )
        )

        var watchedSet by mutableStateOf(setOf(1 to 1))
        var unwatchedCount by mutableStateOf(1)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = showCard,
                        activeDetail = detail,
                        activeSeasons = listOf(season1),
                        selectedSeasonNumber = 1,
                        watchedEpisodes = watchedSet,
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            imdbRating = "9.3",
                            imdbVotes = "380K",
                            rottenTomatoes = "94%",
                            metascore = "91",
                            year = "2002",
                            contentRating = "TV-MA",
                            runtime = "59 min",
                            tvContentDescriptors = listOf("AL", "AS", "GL", "GV", "N", "SC")
                        ),
                        activeWatchSummary = WatchProgressSummary(
                            mediaKey = "tv_1399",
                            isShow = true,
                            percentComplete = if (unwatchedCount == 0) 100 else 50,
                            watchedCount = if (unwatchedCount == 0) 2 else 1,
                            totalAiredCount = 2,
                            unwatchedAiredCount = unwatchedCount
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

        // TV Shows use "Watch Next on..." naming convention
        composeRule.onNodeWithText("Watch Next on Heat VOD").assertIsDisplayed()
        composeRule.onNodeWithText("Watch Next on VOD Ultra").assertIsDisplayed()

        // TV Parental Content Descriptors rendered alongside TV-MA badge
        composeRule.onNodeWithTag("tv_parental_descriptors_row").assertIsDisplayed()
        listOf("AL", "AS", "GL", "GV", "N", "SC").forEach { code ->
            composeRule.onNodeWithTag("tv_descriptor_badge_$code").assertIsDisplayed()
        }

        // Not caught up yet -> banner hidden
        composeRule.onNodeWithTag("show_all_caught_up_banner").assertDoesNotExist()

        // Mark final episode watched -> 0 unwatched available episodes remain -> splash banner appears!
        watchedSet = setOf(1 to 1, 1 to 2)
        unwatchedCount = 0
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("show_all_caught_up_banner").assertIsDisplayed()
        composeRule.onNodeWithText("You are all caught up!").assertIsDisplayed()
    }

    @Test
    fun `EpisodeDetailOverlay anchors D-pad focus on Info across Previous and Next Episode navigation, excludes crew, separates Guest Stars, and shows all TV parental descriptors`() {
        val ep1 = EpisodeDetailUiModel(
            showMediaKey = "tv_1399",
            showTmdbId = 1399,
            showTitle = "Breaking Bad",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeCode = "S01E01",
            title = "Pilot",
            overview = "Walter White learns he has terminal cancer.",
            stillUrl = null,
            originalAirDate = "Jan 20, 2008",
            rawAirDate = "2008-01-20",
            runtimeMinutes = 58,
            tmdbRating = "8.9",
            imdbRating = "9.0",
            imdbVotes = "42K",
            metascore = "87",
            rottenTomatoes = "96%",
            episodeImdbId = "tt0959621",
            cast = listOf(
                EpisodeCastMember(id = 2, name = "Aaron Paul", character = "Jesse Pinkman", profileUrl = null, order = 1),
                EpisodeCastMember(id = 1, name = "Bryan Cranston", character = "Walter White", profileUrl = null, order = 0)
            ),
            guestStars = listOf(
                EpisodeCastMember(id = 30, name = "Raymond Cruz", character = "Tuco Salamanca", profileUrl = null, isGuestStar = true, order = 0)
            ),
            crew = listOf(
                EpisodeCastMember(id = 999, name = "Vince Gilligan", character = "", profileUrl = null, job = "Director", isCrew = true)
            ),
            reviews = emptyList(),
            lastWatchedDate = "May 18, 2026",
            percentComplete = 100,
            progressFraction = 1f,
            isWatched = true,
            contentRating = "TV-MA",
            tvContentDescriptors = listOf("AL", "AS", "BN", "GL", "GV", "MV", "N", "RP", "SC"),
            hasPreviousEpisode = false,
            hasNextEpisode = true,
            previousEpisodeCode = "",
            nextEpisodeCode = "S01E02"
        )
        val ep2 = ep1.copy(
            episodeNumber = 2,
            episodeCode = "S01E02",
            title = "Cat's in the Bag...",
            overview = "Walt and Jesse dispose of the aftermath.",
            hasPreviousEpisode = true,
            hasNextEpisode = false,
            previousEpisodeCode = "S01E01",
            nextEpisodeCode = ""
        )

        var activeEpisode by mutableStateOf(ep1)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EpisodeDetailOverlay(
                    detail = activeEpisode,
                    canLaunchHeatVod = true,
                    canLaunchVodUltra = true,
                    onClose = {},
                    onLaunchHeatVod = {},
                    onLaunchVodUltra = {},
                    onToggleWatched = {},
                    onPreviousEpisode = { activeEpisode = ep1 },
                    onNextEpisode = { activeEpisode = ep2 }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Default D-pad focus ALWAYS lands on [ Info ] chip, placed before Watch on... chips
        val infoChip = composeRule.onNodeWithTag("episode_detail_info_chip")
        val heatWatch = composeRule.onNodeWithTag("episode_detail_play_heat_vod")
        val ultraWatch = composeRule.onNodeWithTag("episode_detail_play_vod_ultra")
        infoChip.assertIsDisplayed().assertIsFocused()
        assertTrue(infoChip.getBoundsInRoot().left < heatWatch.getBoundsInRoot().left)
        assertTrue(heatWatch.getBoundsInRoot().left < ultraWatch.getBoundsInRoot().left)

        // 2. Episodes use "Watch on Heat VOD" / "Watch on VOD Ultra"
        composeRule.onNodeWithText("Watch on Heat VOD").assertIsDisplayed()
        composeRule.onNodeWithText("Watch on VOD Ultra").assertIsDisplayed()

        // 3. TV Age Rating + all 9 TV Parental Content Descriptors (AL, AS, BN, GL, GV, MV, N, RP, SC)
        composeRule.onNodeWithTag("episode_content_rating_badge").assertTextContains("TV-MA", substring = true)
        TvContentDescriptor.entries.forEach { desc ->
            composeRule.onNodeWithTag("tv_descriptor_badge_${desc.code}").assertIsDisplayed()
        }

        // 4. Ratings & Dates display
        composeRule.onNodeWithText("IMDb 9.0 (42K)").assertIsDisplayed()
        composeRule.onNodeWithText("RT 96%").assertIsDisplayed()
        composeRule.onNodeWithText("Metascore 87").assertIsDisplayed()
        composeRule.onNodeWithText("Original Air Date: Jan 20, 2008").assertIsDisplayed()
        composeRule.onNodeWithText("Last Watched: May 18, 2026").assertIsDisplayed()

        // 5. Previous disabled on S01E01, Next enabled -> clicking Next navigates to S01E02 and re-anchors focus on [ Info ]!
        composeRule.onNodeWithTag("episode_prev_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("episode_next_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("S01E02").assertIsDisplayed()
        composeRule.onNodeWithText("Cat's in the Bag...").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_detail_info_chip").assertIsFocused()
        composeRule.onNodeWithTag("episode_prev_button").assertIsEnabled()
        composeRule.onNodeWithTag("episode_next_button").assertIsNotEnabled()

        // 6. Cast section shows Main Cast sorted by order ascending, Guest Stars separately, and ZERO Crew!
        composeRule.onNodeWithTag("episode_detail_lazy_list")
            .performScrollToNode(hasTestTag("episode_section_cast_crew"))
        composeRule.waitForIdle()

        val cranstonBounds = composeRule.onNodeWithTag("episode_person_chip_1_bryan_cranston").getBoundsInRoot()
        val paulBounds = composeRule.onNodeWithTag("episode_person_chip_2_aaron_paul").getBoundsInRoot()
        assertTrue("Main Cast billing order 0 must precede order 1", cranstonBounds.left < paulBounds.left)

        composeRule.onNodeWithTag("episode_guest_stars_row").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_person_chip_30_raymond_cruz").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_person_chip_999_vince_gilligan").assertDoesNotExist()
        composeRule.onNodeWithText("Crew").assertDoesNotExist()
    }

    @Test
    fun `MetadataRepository parses MPAA content advisory reason, sorts TMDB main cast by billing order, excludes crew, and extracts TV descriptors`() = runBlocking {
        val fakeTmdb = object : StubTmdbV3Service() {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String) = TmdbMovieDetailDto(
                id = movieId,
                title = "Dune: Part Two",
                releaseDate = "2024-03-01",
                runtime = 166,
                voteAverage = 8.3,
                externalIds = TmdbExternalIdsDto(imdbId = "tt15239678"),
                releaseDates = TmdbReleaseDatesWrapperDto(
                    results = listOf(
                        TmdbReleaseDateCountryDto(
                            iso31661 = "US",
                            releaseDates = listOf(
                                TmdbReleaseDateEntryDto(
                                    certification = "PG-13",
                                    type = 3,
                                    note = "Rated PG-13 for sequences of strong violence, some suggestive material and brief strong language."
                                )
                            )
                        )
                    )
                ),
                credits = TmdbEpisodeCreditsDto(
                    cast = listOf(
                        TmdbPersonCreditDto(id = 3, name = "Rebecca Ferguson", character = "Lady Jessica", order = 2),
                        TmdbPersonCreditDto(id = 1, name = "Timothée Chalamet", character = "Paul Atreides", order = 0),
                        TmdbPersonCreditDto(id = 2, name = "Zendaya", character = "Chani", order = 1)
                    ),
                    guestStars = listOf(
                        TmdbPersonCreditDto(id = 40, name = "Anya Taylor-Joy", character = "Alia Atreides", order = 0)
                    ),
                    crew = listOf(
                        TmdbPersonCreditDto(id = 900, name = "Denis Villeneuve", job = "Director", department = "Directing")
                    )
                ),
                videos = TmdbVideosResponseDto(
                    results = listOf(
                        TmdbVideoDto(key = "Way9Dexny3w", site = "YouTube", type = "Trailer", official = true)
                    )
                )
            )

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String) = TmdbTvDetailDto(
                id = tvId,
                name = "House of the Dragon",
                firstAirDate = "2022-08-21",
                episodeRunTime = listOf(60),
                voteAverage = 8.4,
                externalIds = TmdbExternalIdsDto(imdbId = "tt11198330"),
                contentRatings = TmdbContentRatingsWrapperDto(
                    results = listOf(
                        TmdbContentRatingCountryDto(
                            iso31661 = "US",
                            rating = "TV-MA",
                            descriptors = listOf("AL", "GV", "N", "SC")
                        )
                    )
                )
            )

            override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int) = TmdbSeasonDetailDto()
            override suspend fun getEpisodeDetails(tvId: Int, seasonNumber: Int, episodeNumber: Int, appendToResponse: String) = TmdbEpisodeDto()
            override suspend fun getTvReviews(tvId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun getMovieReviews(movieId: Int, page: Int) = TmdbReviewsResponseDto()
            override suspend fun findByExternalId(externalId: String, externalSource: String) = TmdbFindResponseDto()
            override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
            override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean) = TmdbSearchResponseDto()
        }

        val fakeOmdb = object : OmdbRetrofitService {
            override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto(
                response = "True",
                imdbId = imdbId,
                imdbRating = "8.5",
                imdbVotes = "520K",
                metascore = "79",
                rated = "PG-13",
                runtime = "166 min",
                year = "2024",
                ratings = listOf(OmdbRatingItemDto(source = "Rotten Tomatoes", value = "92%"))
            )

            override suspend fun getEpisodeBySeriesImdbId(seriesImdbId: String, season: Int, episode: Int, apiKey: String, plot: String) =
                OmdbResponseDto(response = "False")
        }

        val repo = MetadataRepository(
            tmdbService = fakeTmdb,
            omdbService = fakeOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            tmdbApiKeyProvider = { "test_tmdb_key" },
            omdbApiKeyProvider = { "test_omdb_key" }
        )

        val movieHeader = repo.fetchImdbHeaderBar(tmdbId = 693134, isShow = false)
        assertEquals(
            "Rated PG-13 for sequences of strong violence, some suggestive material and brief strong language.",
            movieHeader.mpaaReason
        )
        assertEquals(listOf("Timothée Chalamet", "Zendaya", "Rebecca Ferguson"), movieHeader.mainCast.map { it.name })
        assertEquals(listOf("Anya Taylor-Joy"), movieHeader.guestStars.map { it.name })
        assertTrue("Crew must never appear in mainCast", movieHeader.mainCast.none { it.name == "Denis Villeneuve" })
        assertEquals("Way9Dexny3w", movieHeader.trailerKey)

        val tvHeader = repo.fetchImdbHeaderBar(tmdbId = 94997, isShow = true)
        assertEquals(listOf("AL", "GV", "N", "SC"), tvHeader.tvContentDescriptors)
    }
}
