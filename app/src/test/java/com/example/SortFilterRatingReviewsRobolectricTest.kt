package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberSortDirection
import com.example.ember.EmberSortOption
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.StreamingServiceCatalog
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.UserReviewItem
import com.example.ember.ui.EmberSortPickerButton
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.PersonalRatingChip
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class SortFilterRatingReviewsRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sortPickerButton_reversesDirectionArrowOnRepeatedClick() {
        var filters by mutableStateOf(EmberFilters(type = null))

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSortPickerButton(
                    filters = filters,
                    onToggleSort = { option -> filters = filters.toggleSort(option) },
                    onClearSort = { filters = filters.clearSort() },
                    testTag = "test_sort_picker_button"
                )
            }
        }

        // Open dialog and select Alphabetical -> defaults ASC
        composeRule.onNodeWithTag("test_sort_picker_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sort_picker_dialog_list").assertIsDisplayed()
        composeRule.onNodeWithTag("sort_dialog_option_title").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberSortOption.ALPHABETICAL, filters.activeSortOption)
        assertEquals(EmberSortDirection.ASC, filters.sortDirection)

        // Click Alphabetical again -> reverses to DESC
        composeRule.onNodeWithTag("sort_dialog_option_title").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberSortDirection.DESC, filters.sortDirection)

        // Click IMDb Rating -> defaults DESC
        composeRule.onNodeWithTag("sort_dialog_option_imdb").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberSortOption.IMDB_RATING, filters.activeSortOption)
        assertEquals(EmberSortDirection.DESC, filters.sortDirection)

        // Click IMDb Rating again -> reverses to ASC
        composeRule.onNodeWithTag("sort_dialog_option_imdb").performClick()
        composeRule.waitForIdle()
        assertEquals(EmberSortDirection.ASC, filters.sortDirection)

        composeRule.onNodeWithTag("sort_dialog_done").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_sort_picker_button_direction_asc", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun traktFiltersDrawer_enforcesReleaseDateStepping_mainstreamServicesSublist_tmdbRating_andAdvancedOnlyStatus() {
        var filters by mutableStateOf(EmberFilters(type = null))
        var mode by mutableStateOf("simple")

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = filters,
                    mode = mode,
                    hasDefaultFilterSaved = false,
                    availableStreamingServices = StreamingServiceCatalog.buildAvailableOptions(listOf("Shudder", "AMC+")),
                    onModeChange = { mode = it },
                    onUpdateFilters = { transform -> filters = transform(filters) },
                    onClearAll = { filters = EmberFilters(type = null) },
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Default Watched = Hide Watched; Default CAM = Hide CAM
        composeRule.onNodeWithTag("trakt_filter_watched_dropdown_button").assertTextContains("Hide Watched", substring = true)
        composeRule.onNodeWithTag("trakt_filter_cam_dropdown_button").assertTextContains("Hide CAM", substring = true)

        // Availability removed; Status hidden in Simple Filters; TMDB Reviews never a filter
        composeRule.onNodeWithTag("trakt_filter_row_availability").assertDoesNotExist()
        composeRule.onNodeWithTag("trakt_filter_row_status").assertDoesNotExist()
        composeRule.onAllNodesWithText("TMDB Reviews", useUnmergedTree = true).assertCountEquals(0)

        // Streaming Services popup shows Mainstream first and collapsible More Services (A-Z) sub-list
        composeRule.onNodeWithTag("trakt_filter_services_dropdown_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_service_netflix").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_services_popup_list")
            .performScrollToNode(hasTestTag("streaming_services_more_sublist_toggle"))
        composeRule.onNodeWithTag("streaming_services_more_sublist_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_services_popup_list")
            .performScrollToNode(hasTestTag("trakt_filter_service_shudder"))
        composeRule.onNodeWithTag("trakt_filter_service_shudder").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_services_popup_done").performClick()
        composeRule.waitForIdle()

        // Release Date +/- buttons step by 1: Any -> Recent -> 2020s -> Recent
        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_row_release_date"))
        composeRule.onNodeWithTag("trakt_release_date_plus").performClick()
        composeRule.waitForIdle()
        assertEquals("recent", filters.decade)
        composeRule.onNodeWithTag("trakt_release_date_plus").performClick()
        composeRule.waitForIdle()
        assertEquals("2020s", filters.decade)
        composeRule.onNodeWithTag("trakt_release_date_minus").performClick()
        composeRule.waitForIdle()
        assertEquals("recent", filters.decade)

        // TMDB Rating (0-10) slider visible
        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_row_tmdb_rating"))
        composeRule.onNodeWithTag("trakt_filter_row_tmdb_rating").assertIsDisplayed()

        // Status appears ONLY when switched to Advanced Filters
        composeRule.onNodeWithTag("trakt_filter_mode_advanced").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filters_rows_list")
            .performScrollToNode(hasTestTag("trakt_filter_row_status"))
        composeRule.onNodeWithTag("trakt_filter_row_status").assertIsDisplayed()
    }

    @Test
    fun personalRatingChip_displaysHelpNotes_updatesScoreAnytime_andClears() {
        var score by mutableStateOf<Int?>(null)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                PersonalRatingChip(
                    title = "Interstellar",
                    currentScore = score,
                    onSelectRating = { score = it },
                    testTag = "unit_personal_rating_chip"
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("unit_personal_rating_chip").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_rating_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_rating_dialog_help_banner").assertIsDisplayed()

        // Select 4: Loved it
        composeRule.onNodeWithTag("personal_rating_option_4").performClick()
        composeRule.waitForIdle()
        assertEquals(4, score)
        composeRule.onNodeWithTag("unit_personal_rating_chip").assertTextContains("4/4 • Loved it", substring = true)

        // Reopen picker: selected level 4 displays its parenthetical help note
        composeRule.onNodeWithTag("unit_personal_rating_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_rating_option_note_4", useUnmergedTree = true)
            .assertTextContains("Absolute favorite; instant rewatch", substring = true)

        // Update anytime to 1: Disliked it
        composeRule.onNodeWithTag("personal_rating_option_1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, score)

        // Clear rating
        composeRule.onNodeWithTag("unit_personal_rating_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_rating_clear_button").performClick()
        composeRule.waitForIdle()
        assertNull(score)
    }

    @Test
    fun movieDetailOverlay_displaysTmdbReviewsAndPersonalRatingChip() {
        val movieCard = EmberCard(key = "movie/157336", type = "movie", title = "Interstellar", year = 2014, imdb = 8.7)
        val review = UserReviewItem(
            id = "rev_1",
            author = "CinemaCritic",
            content = "A breathtaking science fiction masterpiece with emotional depth.",
            rating = "9/10",
            createdAt = "Jan 15, 2024"
        )
        var movieRating by mutableStateOf<Int?>(3)

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = movieCard,
                        activeDetail = EmberTitleDetail(
                            card = movieCard,
                            overview = "A team of explorers travel through a wormhole in space."
                        ),
                        activeImdbHeaderBar = ImdbHeaderBarUiModel(
                            imdbRating = "8.7",
                            year = "2014",
                            reviews = listOf(review)
                        ),
                        isDetailLoading = false,
                        personalRatings = movieRating?.let { mapOf(movieCard.toProgressMediaKey() to it) } ?: emptyMap()
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onSetPersonalRating = { _, newScore -> movieRating = newScore }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("movie_personal_rating_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("movie_tmdb_reviews_section").assertIsDisplayed()
    }
}
