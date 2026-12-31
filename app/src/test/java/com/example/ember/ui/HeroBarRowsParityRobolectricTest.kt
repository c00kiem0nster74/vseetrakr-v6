package com.example.ember.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ui.theme.VSeeTrakrTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class HeroBarRowsParityRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tvShowHero_rendersRows1To6WithGenreAndServiceSameRowAnd10dpSpacers() {
        val showHero = FocusedMediaHeroUiModel(
            cardKey = "show/1001",
            isShow = true,
            focusMode = FocusedMediaFocusMode.SPECIFIC_EPISODE,
            title = "Severance",
            episodeCode = "S02E04",
            episodeName = "Woe's Hollow",
            nextEpisodeCode = "S02E04",
            genres = listOf("Drama", "Sci-Fi", "Thriller"),
            originatingService = "Apple TV+",
            contentRating = "TV-MA",
            airedSeasonsCount = 2,
            yearDisplay = "2022",
            showStatus = "Returning Series",
            expectedReturnDateIso = "2027-04-05",
            imdbRating = "8.7",
            imdbVotes = "320K",
            rottenTomatoes = "97%",
            metascore = "83",
            personalRating = 4,
            progressPercent = 60,
            progressFraction = 0.60f,
            runtimeMinutes = 52,
            runtimeDisplay = "52m",
            watchedEpisodes = 12,
            totalAiredEpisodes = 20,
            unwatchedAvailableCount = 8,
            description = "Mark leads a team of office workers whose memories have been surgically divided."
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    SplitFocusedTitleBar(
                        title = showHero.title,
                        fallbackTitle = "Shows"
                    )
                    HomeSplitHeroPanel(
                        hero = showHero,
                        fallbackTitle = "Shows",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Row 1: Title only (no inline episode code or episode title)
        composeRule.onNodeWithTag("hero_title")
            .assertIsDisplayed()
            .assertTextEquals("Severance")

        // Row 2: Genre on left + SERVICE pill on the same row
        val row2Bounds = composeRule.onNodeWithTag("hero_genre_service_row").getUnclippedBoundsInRoot()
        val genreBounds = composeRule.onNodeWithTag("hero_genres").getUnclippedBoundsInRoot()
        val serviceBounds = composeRule.onNodeWithTag("hero_originating_service_badge").getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag("hero_genres").assertTextEquals("Drama • Sci-Fi • Thriller")
        composeRule.onNodeWithTag("hero_originating_service_badge").assertIsDisplayed()
        assertTrue(
            "Service pill should sit to the right of genres on Row 2 (genre.right=${genreBounds.right}, service.left=${serviceBounds.left})",
            serviceBounds.left >= genreBounds.right + 8.dp
        )
        assertTrue(
            "Genres and Service pill should align on the same horizontal row",
            abs(((genreBounds.top + genreBounds.bottom) / 2f - (serviceBounds.top + serviceBounds.bottom) / 2f).value) <= 6f
        )

        // Row 3: Fixed 10.dp vertical spacer between Row 2 and Row 4
        val topSpacerBounds = composeRule.onNodeWithTag("hero_top_spacer").getUnclippedBoundsInRoot()
        val row4Bounds = composeRule.onNodeWithTag("hero_metadata_row_1").getUnclippedBoundsInRoot()
        assertTrue(
            "Row 3 spacer should be 10.dp tall (actual=${topSpacerBounds.bottom - topSpacerBounds.top})",
            abs((topSpacerBounds.bottom - topSpacerBounds.top).value - 10f) <= 1.5f
        )
        assertTrue(
            "Row 4 should sit ~10.dp below Row 2 (gap=${row4Bounds.top - row2Bounds.bottom})",
            abs((row4Bounds.top - row2Bounds.bottom).value - 10f) <= 2f
        )

        // Row 4: MPAA, Season Count, release range, Status (with return date)
        composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().assertTextContains("TV-MA")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertIsDisplayed().assertTextContains("2 SEASONS")
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("hero_show_status_badge").assertIsDisplayed().assertTextContains("RETURNS APR 5, 2027")
        composeRule.onNodeWithTag("hero_theatrical_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_movie_runtime").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_movie_watched_badge").assertDoesNotExist()

        // Row 5: IMDb, RT, Meta Score, My Rating tightly stacked below Row 4
        val row5Bounds = composeRule.onNodeWithTag("hero_metadata_row_2").getUnclippedBoundsInRoot()
        assertTrue(
            "Row 5 should stack directly below Row 4 with tight ~5.dp spacing (gap=${row5Bounds.top - row4Bounds.bottom})",
            abs((row5Bounds.top - row4Bounds.bottom).value - 5f) <= 2f
        )
        composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_rt_rating").assertIsDisplayed().assertTextContains("RT 97%")
        composeRule.onNodeWithTag("hero_metascore_rating").assertIsDisplayed().assertTextContains("MC 83")
        composeRule.onNodeWithTag("hero_personal_rating").assertIsDisplayed().assertTextContains("My 4/4", substring = true)

        // Row 6: Fixed 10.dp vertical spacer before untouched progress bar
        val bottomSpacerBounds = composeRule.onNodeWithTag("hero_bottom_spacer").getUnclippedBoundsInRoot()
        val progressBounds = composeRule.onNodeWithTag("hero_progress_card").getUnclippedBoundsInRoot()
        val synopsisBounds = composeRule.onNodeWithTag("hero_description").getUnclippedBoundsInRoot()
        assertTrue(
            "Row 6 spacer should be 10.dp tall (actual=${bottomSpacerBounds.bottom - bottomSpacerBounds.top})",
            abs((bottomSpacerBounds.bottom - bottomSpacerBounds.top).value - 10f) <= 1.5f
        )
        assertTrue(
            "Progress bar should sit ~10.dp below Row 5 (gap=${progressBounds.top - row5Bounds.bottom})",
            abs((progressBounds.top - row5Bounds.bottom).value - 10f) <= 2f
        )
        assertTrue(
            "Synopsis should remain beneath progress card",
            synopsisBounds.top >= progressBounds.bottom
        )
    }

    @Test
    fun tvShowEndedHero_formatsClosedReleaseRangeAndEndedStatus() {
        val endedShowHero = FocusedMediaHeroUiModel(
            cardKey = "show/1002",
            isShow = true,
            focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
            title = "Dark",
            genres = listOf("Sci-Fi", "Mystery"),
            originatingService = "Netflix",
            contentRating = "TV-MA",
            airedSeasonsCount = 3,
            yearDisplay = "2017 - 2020",
            showStatus = "Ended",
            imdbRating = "8.8"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                HomeSplitHeroPanel(
                    hero = endedShowHero,
                    fallbackTitle = "Shows",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertIsDisplayed().assertTextContains("3 SEASONS")
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2017 - 2020")
        composeRule.onNodeWithTag("hero_show_status_badge").assertIsDisplayed().assertTextContains("ENDED")
    }

    @Test
    fun movieHero_rendersRows1To6WithGenreAndInTheatresSameRowAndMovieChips() {
        val movieHero = FocusedMediaHeroUiModel(
            cardKey = "movie/2001",
            isShow = false,
            focusMode = FocusedMediaFocusMode.MOVIE,
            title = "Dune: Part Two",
            genres = listOf("Sci-Fi", "Adventure"),
            originatingService = "Max",
            isTheatricalRelease = true,
            contentRating = "PG-13",
            yearDisplay = "2024",
            runtimeMinutes = 166,
            runtimeDisplay = "2h 46m",
            isWatched = true,
            progressPercent = 100,
            progressFraction = 1.0f,
            imdbRating = "8.6",
            imdbVotes = "510K",
            rottenTomatoes = "92%",
            metascore = "79",
            personalRating = 4,
            description = "Paul Atreides unites with Chani and the Fremen."
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    SplitFocusedTitleBar(
                        title = movieHero.title,
                        fallbackTitle = "Movies"
                    )
                    HomeSplitHeroPanel(
                        hero = movieHero,
                        fallbackTitle = "Movies",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Row 1: Movie title
        composeRule.onNodeWithTag("hero_title")
            .assertIsDisplayed()
            .assertTextEquals("Dune: Part Two")

        // Row 2: Genre on left + IN THEATRES badge on same row (no TV service pill)
        val row2Bounds = composeRule.onNodeWithTag("hero_genre_service_row").getUnclippedBoundsInRoot()
        val genreBounds = composeRule.onNodeWithTag("hero_genres").getUnclippedBoundsInRoot()
        val theatricalBounds = composeRule.onNodeWithTag("hero_theatrical_badge").getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag("hero_originating_service_badge").assertDoesNotExist()
        assertTrue(
            "IN THEATRES badge should sit to the right of genres on Row 2",
            theatricalBounds.left >= genreBounds.right + 8.dp
        )
        assertTrue(
            "Genres and IN THEATRES badge should align on the same horizontal row",
            abs(((genreBounds.top + genreBounds.bottom) / 2f - (theatricalBounds.top + theatricalBounds.bottom) / 2f).value) <= 6f
        )

        // Row 3: Fixed 10.dp spacer
        val row4Bounds = composeRule.onNodeWithTag("hero_metadata_row_1").getUnclippedBoundsInRoot()
        assertTrue(
            "Row 4 should sit ~10.dp below Row 2 (gap=${row4Bounds.top - row2Bounds.bottom})",
            abs((row4Bounds.top - row2Bounds.bottom).value - 10f) <= 2f
        )

        // Row 4: MPAA, Release Year, Run Time, Watched badge
        composeRule.onNodeWithTag("hero_content_rating").assertIsDisplayed().assertTextContains("PG-13")
        composeRule.onNodeWithTag("hero_meta_year").assertIsDisplayed().assertTextContains("2024")
        composeRule.onNodeWithTag("hero_movie_runtime").assertIsDisplayed().assertTextContains("2h 46m")
        composeRule.onNodeWithTag("hero_movie_watched_badge").assertIsDisplayed().assertTextContains("WATCHED")
        composeRule.onNodeWithTag("hero_aired_seasons_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_show_status_badge").assertDoesNotExist()

        // Row 5: IMDb, RT, Meta Score, My Rating
        val row5Bounds = composeRule.onNodeWithTag("hero_metadata_row_2").getUnclippedBoundsInRoot()
        assertTrue(
            "Row 5 should stack directly below Row 4 with tight ~5.dp spacing (gap=${row5Bounds.top - row4Bounds.bottom})",
            abs((row5Bounds.top - row4Bounds.bottom).value - 5f) <= 2f
        )
        composeRule.onNodeWithTag("hero_imdb_rating").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_rt_rating").assertIsDisplayed().assertTextContains("RT 92%")
        composeRule.onNodeWithTag("hero_metascore_rating").assertIsDisplayed().assertTextContains("MC 79")
        composeRule.onNodeWithTag("hero_personal_rating").assertIsDisplayed().assertTextContains("My 4/4", substring = true)

        // Row 6: Fixed 10.dp spacer before untouched progress bar
        val progressBounds = composeRule.onNodeWithTag("hero_progress_card").getUnclippedBoundsInRoot()
        assertTrue(
            "Progress bar should sit ~10.dp below Row 5 (gap=${progressBounds.top - row5Bounds.bottom})",
            abs((progressBounds.top - row5Bounds.bottom).value - 10f) <= 2f
        )
    }

    @Test
    fun missingOrNAValues_omitPlaceholderChipsCleanly() {
        val sparseMovieHero = FocusedMediaHeroUiModel(
            cardKey = "movie/2002",
            isShow = false,
            focusMode = FocusedMediaFocusMode.MOVIE,
            title = "Untitled Indie",
            genres = listOf("Drama"),
            isTheatricalRelease = false,
            contentRating = "N/A",
            yearDisplay = "",
            runtimeMinutes = 0,
            runtimeDisplay = "N/A",
            isWatched = false,
            progressPercent = 0,
            progressFraction = 0f,
            imdbRating = "N/A",
            rottenTomatoes = "N/A",
            metascore = "N/A",
            personalRating = null,
            description = "Minimal metadata movie."
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                HomeSplitHeroPanel(
                    hero = sparseMovieHero,
                    fallbackTitle = "Movies",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hero_genres").assertIsDisplayed().assertTextEquals("Drama")
        composeRule.onNodeWithTag("hero_theatrical_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_originating_service_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_metadata_row_1").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_content_rating").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_meta_year").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_movie_runtime").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_movie_watched_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_metadata_row_2").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_imdb_rating").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_rt_rating").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_metascore_rating").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_personal_rating").assertDoesNotExist()
        composeRule.onNodeWithTag("hero_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_description").assertIsDisplayed()
    }
}
