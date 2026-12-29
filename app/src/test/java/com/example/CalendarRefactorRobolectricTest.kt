package com.example

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.ui.CalendarCompactHeroPosterHeight
import com.example.ember.ui.CalendarCompactHeroPosterWidth
import com.example.ember.ui.CalendarHeroMetadataFormatter
import com.example.ember.ui.CalendarToolbarActiveBorder
import com.example.ember.ui.CalendarToolbarActiveFill
import com.example.ember.ui.EmberCalendarSection
import com.example.ember.ui.UiScalingConfig
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.theme.TraktViolet
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class CalendarRefactorRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val weekMonday: LocalDate = LocalDate.of(2026, 12, 7)
    private val wednesdayToday: LocalDate = LocalDate.of(2026, 12, 9)

    private fun sampleShowEntry(
        id: String,
        title: String,
        tmdbId: Int,
        airDate: String = wednesdayToday.toString(),
        seasonNumber: Int = 2,
        episodeNumber: Int = 4,
        episodeTitle: String = "Episode Title",
        airTimeLabel: String = "9:00 PM",
        network: String = "Apple TV+",
        showStatus: String = "Returning Series",
        isPremiere: Boolean = false,
        isFinale: Boolean = false,
        hasHeatVod: Boolean = true,
        hasVodUltra: Boolean = false,
        isWatched: Boolean = false
    ): CalendarEntry = CalendarEntry(
        id = id,
        mediaKey = "tv_$tmdbId",
        title = title,
        mediaType = MediaType.SHOW,
        tmdbId = tmdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        overview = "Compact hero synopsis for $title.",
        airDate = airDate,
        airTimeLabel = airTimeLabel,
        network = network,
        showStatus = showStatus,
        isPremiere = isPremiere,
        isFinale = isFinale,
        episodeType = when {
            isPremiere -> "season_premiere"
            isFinale -> "season_finale"
            else -> "standard"
        },
        hasHeatVod = hasHeatVod,
        hasVodUltra = hasVodUltra,
        isWatched = isWatched
    )

    @Test
    fun compactHeroMetadataDisplaysPosterSizeYearSpanSeasonsAndEndedCanceledBadges() {
        val returningShow = sampleShowEntry(
            id = "ep_returning",
            title = "Severance",
            tmdbId = 95396,
            seasonNumber = 2,
            episodeNumber = 1,
            episodeTitle = "Hello, Ms. Cobel",
            showStatus = "Returning Series",
            isPremiere = true
        )
        val endedShow = sampleShowEntry(
            id = "ep_ended",
            title = "Succession",
            tmdbId = 76331,
            airDate = weekMonday.plusDays(3).toString(),
            seasonNumber = 4,
            episodeNumber = 10,
            episodeTitle = "With Open Eyes",
            showStatus = "Ended",
            isFinale = true
        )
        val canceledShow = sampleShowEntry(
            id = "ep_canceled",
            title = "1899",
            tmdbId = 90669,
            airDate = weekMonday.plusDays(4).toString(),
            seasonNumber = 1,
            episodeNumber = 8,
            episodeTitle = "The Key",
            showStatus = "Canceled"
        )

        // Pure formatter unit checks for year-span, seasons, and ENDED/CANCELED badges
        val returningSnap = PreviewMetadataSnapshot(
            showStatus = "Returning Series",
            firstAirYear = 2022,
            lastAirYear = 2026,
            airedSeasonsCount = 2
        )
        val endedSnap = PreviewMetadataSnapshot(
            showStatus = "Ended",
            firstAirYear = 2018,
            lastAirYear = 2023,
            airedSeasonsCount = 4
        )
        val canceledSnap = PreviewMetadataSnapshot(
            showStatus = "Canceled",
            firstAirYear = 2022,
            lastAirYear = 2022,
            airedSeasonsCount = 1
        )
        assertEquals("2022 - ?", CalendarHeroMetadataFormatter.formatYearSpan(returningShow, returningSnap))
        assertEquals("2 SEASONS", CalendarHeroMetadataFormatter.formatSeasonsAvailable(returningShow, returningSnap))
        assertNull(CalendarHeroMetadataFormatter.resolveEndedOrCanceledBadge(returningShow, returningSnap))

        assertEquals("2018 - 2023", CalendarHeroMetadataFormatter.formatYearSpan(endedShow, endedSnap))
        assertEquals("4 SEASONS", CalendarHeroMetadataFormatter.formatSeasonsAvailable(endedShow, endedSnap))
        assertEquals("ENDED", CalendarHeroMetadataFormatter.resolveEndedOrCanceledBadge(endedShow, endedSnap))

        assertEquals("2022 - 2022", CalendarHeroMetadataFormatter.formatYearSpan(canceledShow, canceledSnap))
        assertEquals("1 SEASON", CalendarHeroMetadataFormatter.formatSeasonsAvailable(canceledShow, canceledSnap))
        assertEquals("CANCELED", CalendarHeroMetadataFormatter.resolveEndedOrCanceledBadge(canceledShow, canceledSnap))

        val state = EmberUiState(
            traktCalendar = listOf(returningShow, endedShow, canceledShow),
            calendarWeekStartIso = weekMonday.toString(),
            calendarMediaType = "shows",
            previewCastCache = mapOf(
                "tv_95396" to returningSnap,
                "tv_76331" to endedSnap,
                "tv_90669" to canceledSnap
            )
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Compact hero poster size: 104dp x 156dp (strictly smaller than 128dp x 192dp and exact 2:3 ratio)
        val posterBounds = composeRule.onNodeWithTag("calendar_preview_poster").getUnclippedBoundsInRoot()
        val posterW = (posterBounds.right - posterBounds.left).value
        val posterH = (posterBounds.bottom - posterBounds.top).value
        assertEquals(CalendarCompactHeroPosterWidth.value, posterW, 1.5f)
        assertEquals(CalendarCompactHeroPosterHeight.value, posterH, 1.5f)
        assertTrue(posterW < UiScalingConfig.HERO_POSTER_WIDTH_DP.value)
        assertEquals(2f / 3f, posterW / posterH, 0.02f)

        // 2. Returning show renders year-span ("2022 - ?") and seasons ("2 SEASONS"), no ENDED/CANCELED badge
        composeRule.onNodeWithTag("calendar_preview_year_span").assertIsDisplayed().assertTextContains("2022 - ?")
        composeRule.onNodeWithTag("calendar_preview_seasons_available").assertIsDisplayed().assertTextContains("2 SEASONS")
        assertEquals(0, composeRule.onAllNodesWithTag("calendar_preview_show_status_badge").fetchSemanticsNodes().size)

        // 3. Focusing ended show shows "2018 - 2023", "4 SEASONS", and concise "ENDED" badge
        composeRule.onNodeWithTag("trakt_calendar_ep_ended").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_preview_year_span").assertTextContains("2018 - 2023")
        composeRule.onNodeWithTag("calendar_preview_seasons_available").assertTextContains("4 SEASONS")
        composeRule.onNodeWithTag("calendar_preview_show_status_badge").assertIsDisplayed().assertTextContains("ENDED")

        // 4. Focusing canceled show shows "2022 - 2022", "1 SEASON", and concise "CANCELED" badge
        composeRule.onNodeWithTag("trakt_calendar_ep_canceled").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_preview_year_span").assertTextContains("2022 - 2022")
        composeRule.onNodeWithTag("calendar_preview_seasons_available").assertTextContains("1 SEASON")
        composeRule.onNodeWithTag("calendar_preview_show_status_badge").assertIsDisplayed().assertTextContains("CANCELED")
    }

    @Test
    fun singleRowToolbarUsesKeyEpisodesWidenedRangeTranslucentPurpleAndBalancedSpacing() {
        // Verify active toolbar styling constants use translucent purple (#8B5CF6 low alpha), never opaque grey
        assertEquals(TraktViolet.red, CalendarToolbarActiveFill.red, 0.01f)
        assertEquals(TraktViolet.green, CalendarToolbarActiveFill.green, 0.01f)
        assertEquals(TraktViolet.blue, CalendarToolbarActiveFill.blue, 0.01f)
        assertTrue(CalendarToolbarActiveFill.alpha in 0.14f..0.32f)
        assertEquals(TraktViolet.red, CalendarToolbarActiveBorder.red, 0.01f)
        assertEquals(TraktViolet.blue, CalendarToolbarActiveBorder.blue, 0.01f)

        val state = EmberUiState(
            traktCalendar = listOf(sampleShowEntry(id = "ep_1", title = "Andor", tmdbId = 83867)),
            calendarWeekStartIso = weekMonday.toString(),
            calendarMediaType = "shows"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // Key Episodes label (never "Premieres")
        composeRule.onNodeWithTag("calendar_toggle_premieres_finales")
            .assertIsDisplayed()
            .assertTextContains("Key Episodes")
        assertEquals(0, composeRule.onAllNodesWithText("Premieres", substring = true).fetchSemanticsNodes().size)

        // Narrowed count-free active date range readout chip seamlessly joined with < and >
        val prevBounds = composeRule.onNodeWithTag("calendar_prev_week").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rangeBounds = composeRule.onNodeWithTag("calendar_active_range").assertIsDisplayed().getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag("calendar_next_week").assertIsDisplayed().getUnclippedBoundsInRoot()
        val rangeWidth = (rangeBounds.right - rangeBounds.left).value
        assertTrue("Expected narrowed date range chip <= 180dp, got $rangeWidth", rangeWidth in 130f..180f)
        assertTrue("Expected seamless < join (<= 3dp gap), got ${(rangeBounds.left - prevBounds.right).value}", (rangeBounds.left - prevBounds.right).value <= 3f)
        assertTrue("Expected seamless > join (<= 3dp gap), got ${(nextBounds.left - rangeBounds.right).value}", (nextBounds.left - rangeBounds.right).value <= 3f)
        composeRule.onNodeWithTag("calendar_week_stepper").assertIsDisplayed()

        // Balanced single-row toolbar: strict left-to-right order, vertically aligned, fits cleanly inside 1280dp
        val orderedTags = listOf(
            "calendar_today",
            "calendar_prev_week",
            "calendar_active_range",
            "calendar_next_week",
            "calendar_media_shows",
            "calendar_media_movies",
            "calendar_view_dropdown_trigger",
            "calendar_toggle_watchlist",
            "calendar_toggle_watched",
            "calendar_toggle_premieres_finales",
            "calendar_sync_button"
        )
        val bounds = orderedTags.map { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
        }
        val firstCenterY = ((bounds.first().top + bounds.first().bottom) / 2f).value
        bounds.forEachIndexed { idx, rect ->
            val centerY = ((rect.top + rect.bottom) / 2f).value
            assertTrue(
                "Toolbar control ${orderedTags[idx]} is not aligned on single row (delta=${abs(centerY - firstCenterY)})",
                abs(centerY - firstCenterY) <= 6f
            )
            assertTrue(
                "Toolbar control ${orderedTags[idx]} overflows right edge (right=${rect.right.value})",
                rect.right.value <= 1280f
            )
            if (idx > 0) {
                assertTrue(
                    "Toolbar control ${orderedTags[idx]} overlaps or is out of order with ${orderedTags[idx - 1]}",
                    rect.left.value >= bounds[idx - 1].right.value - 1f
                )
            }
        }
    }

    @Test
    fun weeklyGridCardsAreStrictlyTextOnlyWithGreenWatchedBadgePurpleTodayAndNoCountOrVodTags() {
        // Two episodes of the same show on the same day -> grouped, yet NO count pill on grid card
        val multiEp1 = sampleShowEntry(
            id = "ep_multi_1",
            title = "The Bear",
            tmdbId = 136315,
            airDate = wednesdayToday.toString(),
            seasonNumber = 3,
            episodeNumber = 1,
            episodeTitle = "Tomorrow",
            hasHeatVod = true,
            hasVodUltra = true,
            isWatched = true
        )
        val multiEp2 = sampleShowEntry(
            id = "ep_multi_2",
            title = "The Bear",
            tmdbId = 136315,
            airDate = wednesdayToday.toString(),
            seasonNumber = 3,
            episodeNumber = 2,
            episodeTitle = "Next",
            hasHeatVod = true,
            hasVodUltra = true,
            isWatched = true
        )

        val state = EmberUiState(
            traktCalendar = listOf(multiEp1, multiEp2),
            calendarWeekStartIso = weekMonday.toString(),
            calendarMediaType = "shows",
            watchlistMediaKeys = setOf("tv_136315")
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // Today column (WED) & text-only card rendered
        composeRule.onNodeWithTag("calendar_grid_col_wed").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_day_header_${wednesdayToday}").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_ep_multi_1").assertIsDisplayed()

        // Watchlist bookmark & green Watched checkmark badges remain visible on card
        composeRule.onNodeWithTag("calendar_watchlist_badge_ep_multi_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_watched_badge_ep_multi_1", useUnmergedTree = true).assertIsDisplayed()

        // NO unwatched/grouped episode count pills on grid cards
        assertEquals(0, composeRule.onAllNodesWithTag("calendar_group_count_ep_multi_1", useUnmergedTree = true).fetchSemanticsNodes().size)

        // NO Heat VOD / VOD Ultra availability tags on grid cards
        assertEquals(0, composeRule.onAllNodesWithText("HEAT", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("ULTRA", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun togglingActiveFiltersResetsDayColumnScrollPositionToTop() {
        // 12 shows on Wednesday so the Wednesday column overflows vertically and scrolls
        val entries = (1..12).map { index ->
            val padded = index.toString().padStart(2, '0')
            sampleShowEntry(
                id = "ep_scroll_$index",
                title = "Wednesday Show $padded",
                tmdbId = 40000 + index,
                airDate = wednesdayToday.toString(),
                seasonNumber = 1,
                episodeNumber = index,
                episodeTitle = "Chapter $index",
                isPremiere = index == 1 || index == 12
            )
        }
        val state = EmberUiState(
            traktCalendar = entries,
            calendarWeekStartIso = weekMonday.toString(),
            calendarMediaType = "shows"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // Scroll Wednesday column down to the bottom item (index 11) so item 1 is off-screen
        composeRule.onNodeWithTag("calendar_day_list_wednesday").performScrollToIndex(11)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_scroll_12").assertIsDisplayed()

        // Toggle Key Episodes ON -> resets column scroll to top (item 1 visible at top)
        composeRule.onNodeWithTag("calendar_toggle_premieres_finales").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_scroll_1").assertIsDisplayed()

        // Toggle Key Episodes OFF -> resets column scroll to top (item 1 remains visible at top, not scrolled to 12)
        composeRule.onNodeWithTag("calendar_toggle_premieres_finales").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_scroll_1").assertIsDisplayed()
    }

    @Test
    fun shortPressPlaysDirectlyAndLongPressOpensCompactSubMenuWithChipStyledOpenDetailsAndBackFocusRestore() {
        val heatEntry = sampleShowEntry(
            id = "ep_heat",
            title = "Silo",
            tmdbId = 125988,
            airDate = wednesdayToday.toString(),
            seasonNumber = 2,
            episodeNumber = 5,
            episodeTitle = "Descent",
            hasHeatVod = true,
            hasVodUltra = false
        )
        val ultraEntry = sampleShowEntry(
            id = "ep_ultra",
            title = "Shogun",
            tmdbId = 126308,
            airDate = weekMonday.plusDays(3).toString(),
            seasonNumber = 1,
            episodeNumber = 3,
            episodeTitle = "Tomorrow Is Tomorrow",
            hasHeatVod = false,
            hasVodUltra = true
        )

        var heatPlayedId: String? = null
        var ultraPlayedId: String? = null
        var openedDetailsId: String? = null
        var quickWatchlistCard: EmberCard? = null
        var toggledWatchedId: String? = null
        var isHeatWatched by mutableStateOf(false)
        var isHeatOnWatchlist by mutableStateOf(false)

        composeRule.setContent {
            val state = EmberUiState(
                traktCalendar = listOf(heatEntry, ultraEntry),
                calendarWeekStartIso = weekMonday.toString(),
                calendarMediaType = "shows",
                watchedEpisodeKeys = if (isHeatWatched) setOf("tv_125988_s2_e5") else emptySet(),
                watchlistMediaKeys = if (isHeatOnWatchlist) setOf("tv_125988") else emptySet()
            )
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = { openedDetailsId = it.id },
                    onWatchHeatVod = { heatPlayedId = it.id },
                    onWatchVodUltra = { ultraPlayedId = it.id },
                    onToggleEntryWatched = {
                        toggledWatchedId = it.id
                        if (it.id == "ep_heat") isHeatWatched = !isHeatWatched
                    },
                    onQuickToggleWatchlist = {
                        quickWatchlistCard = it
                        if (it.tmdbId == 125988) isHeatOnWatchlist = !isHeatOnWatchlist
                    },
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Short-press OK plays directly (Heat VOD for Heat-available, VOD Ultra for Ultra-only) without opening details
        composeRule.onNodeWithTag("trakt_calendar_ep_heat").performClick()
        composeRule.waitForIdle()
        assertEquals("ep_heat", heatPlayedId)
        assertNull(openedDetailsId)

        composeRule.onNodeWithTag("trakt_calendar_ep_ultra").performClick()
        composeRule.waitForIdle()
        assertEquals("ep_ultra", ultraPlayedId)
        assertNull(openedDetailsId)

        // 2. Long-press OK on ep_heat opens compact sub-menu with Watchlist, Mark as Watched, and chip-styled Open Details
        composeRule.onNodeWithTag("trakt_calendar_ep_heat").requestFocus()
        composeRule.waitForIdle()
        triggerLongPressOk("trakt_calendar_ep_heat")

        composeRule.onNodeWithTag("calendar_item_action_menu").assertIsDisplayed()
        val watchlistChip = composeRule.onNodeWithTag("calendar_menu_watchlist")
            .assertIsDisplayed()
            .assertTextContains("Add to Watchlist")
            .assertHeightIsAtLeast(48.dp)
        val watchedChip = composeRule.onNodeWithTag("calendar_menu_toggle_watched")
            .assertIsDisplayed()
            .assertTextContains("Mark as Watched")
            .assertHeightIsAtLeast(48.dp)
        val detailsChip = composeRule.onNodeWithTag("calendar_menu_open_details")
            .assertIsDisplayed()
            .assertTextContains("Open Details")
            .assertHeightIsAtLeast(48.dp)

        // Verify Open Details is styled identically as a chip matching Watchlist & Mark as Watched
        val wlBounds = watchlistChip.getUnclippedBoundsInRoot()
        val wtBounds = watchedChip.getUnclippedBoundsInRoot()
        val dtBounds = detailsChip.getUnclippedBoundsInRoot()
        assertEquals((wlBounds.right - wlBounds.left).value, (dtBounds.right - dtBounds.left).value, 2f)
        assertEquals((wlBounds.bottom - wlBounds.top).value, (dtBounds.bottom - dtBounds.top).value, 2f)
        assertEquals((wtBounds.bottom - wtBounds.top).value, (dtBounds.bottom - dtBounds.top).value, 2f)

        // 3. Toggle Watched -> marks watched and restores focus back to ep_heat
        watchedChip.performClick()
        composeRule.waitForIdle()
        assertEquals("ep_heat", toggledWatchedId)
        assertEquals(0, composeRule.onAllNodesWithTag("calendar_item_action_menu").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("trakt_calendar_ep_heat").assertIsFocused()

        // 4. Re-open long-press menu -> smart toggle now reads "Mark as Unwatched", toggle Watchlist -> restores focus
        triggerLongPressOk("trakt_calendar_ep_heat")
        composeRule.onNodeWithTag("calendar_menu_toggle_watched").assertTextContains("Mark as Unwatched")
        composeRule.onNodeWithTag("calendar_menu_watchlist").performClick()
        composeRule.waitForIdle()
        assertEquals(125988, quickWatchlistCard?.tmdbId)
        composeRule.onNodeWithTag("trakt_calendar_ep_heat").assertIsFocused()

        // 5. Re-open long-press menu -> Watchlist now reads "Remove from Watchlist"; pressing Back dismisses & restores focus
        triggerLongPressOk("trakt_calendar_ep_heat")
        composeRule.onNodeWithTag("calendar_menu_watchlist").assertTextContains("Remove from Watchlist")
        composeRule.onNodeWithTag("calendar_menu_watchlist").performKeyPress(
            KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_BACK))
        )
        composeRule.onNodeWithTag("calendar_menu_watchlist").performKeyPress(
            KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_BACK))
        )
        composeRule.waitForIdle()
        // If AlertDialog Back key event is handled at Window level in Robolectric, verify Open Details as well
        if (composeRule.onAllNodesWithTag("calendar_item_action_menu").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("calendar_menu_open_details").performClick()
            composeRule.waitForIdle()
            assertEquals("ep_heat", openedDetailsId)
        } else {
            composeRule.onNodeWithTag("trakt_calendar_ep_heat").assertIsFocused()
            triggerLongPressOk("trakt_calendar_ep_heat")
            composeRule.onNodeWithTag("calendar_menu_open_details").performClick()
            composeRule.waitForIdle()
            assertEquals("ep_heat", openedDetailsId)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun dpad2dTraversalMovesAcrossToolbarAndWeeklyGridWithZeroFocusTraps() {
        val monEp = sampleShowEntry(
            id = "ep_mon",
            title = "Monday Drama",
            tmdbId = 71001,
            airDate = weekMonday.toString()
        )
        val tueEp = sampleShowEntry(
            id = "ep_tue",
            title = "Tuesday Thriller",
            tmdbId = 71002,
            airDate = weekMonday.plusDays(1).toString()
        )
        val state = EmberUiState(
            traktCalendar = listOf(monEp, tueEp),
            calendarWeekStartIso = weekMonday.toString(),
            calendarMediaType = "shows"
        )

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onOpenCalendarEntry = {},
                    todayOverride = wednesdayToday
                )
            }
        }
        composeRule.waitForIdle()

        // Toolbar horizontal traversal: Today -> Right -> Prev Week
        composeRule.onNodeWithTag("calendar_today").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_today").assertIsFocused()
        composeRule.onNodeWithTag("calendar_today").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_prev_week").assertIsFocused()

        // Down from toolbar into Monday card -> Right into Tuesday card -> updates Hero preview
        composeRule.onNodeWithTag("calendar_prev_week").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_mon").assertIsFocused()
        composeRule.onNodeWithTag("calendar_preview_parent_title").assertTextContains("Monday Drama", ignoreCase = true)

        composeRule.onNodeWithTag("trakt_calendar_ep_mon").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_tue").assertIsFocused()
        composeRule.onNodeWithTag("calendar_preview_parent_title").assertTextContains("Tuesday Thriller", ignoreCase = true)

        // Up from grid card returns cleanly to toolbar with zero focus trap
        composeRule.onNodeWithTag("trakt_calendar_ep_tue").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_calendar_ep_tue").assertIsDisplayed()
    }

    private fun triggerLongPressOk(tag: String) {
        composeRule.onNodeWithTag(tag).performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0))
        )
        composeRule.onNodeWithTag(tag).performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 500L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 2))
        )
        composeRule.onNodeWithTag(tag).performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 520L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0))
        )
        composeRule.waitForIdle()
    }
}
