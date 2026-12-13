package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.data.remote.TmdbApi
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.MaturityRatingTier
import com.example.ember.StreamingServiceCatalog
import com.example.ember.TraktGenreGridSpec
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class FiltersStreamingGenresMaturityRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    // ── 1. Streaming Services: Data Model, Alias Normalization, Local Filtering & TMDB Mapping ──

    @Test
    fun streamingServices_gridHasExact14MajorServicesIn7x2Layout() {
        val expected = listOf(
            "Netflix", "Max / HBO",
            "Hulu", "Disney+",
            "Prime Video", "Paramount+",
            "Peacock", "Apple TV+",
            "AMC / AMC+", "FX",
            "Showtime", "Starz",
            "Hallmark", "Broadcast TV"
        )
        assertEquals(expected, StreamingServiceCatalog.MAJOR_DRAWER_SERVICES)
        assertEquals(7, StreamingServiceCatalog.MAJOR_DRAWER_SERVICE_ROWS.size)
        assertEquals("Netflix" to "Max / HBO", StreamingServiceCatalog.MAJOR_DRAWER_SERVICE_ROWS[0])
        assertEquals("Hallmark" to "Broadcast TV", StreamingServiceCatalog.MAJOR_DRAWER_SERVICE_ROWS[6])
    }

    @Test
    fun streamingServices_normalizesAliasesPunctuationOriginatingAndWatchProvidersWithOrLogic() {
        val hboShow = EmberCard(
            key = "show/101",
            type = "show",
            title = "The Last of Us",
            networks = listOf("HBO"),
            services = listOf("Max")
        )
        val paramountShow = EmberCard(
            key = "show/102",
            type = "show",
            title = "Yellowjackets",
            networks = listOf("Paramount Plus with Showtime")
        )
        val hallmarkMovie = EmberCard(
            key = "movie/103",
            type = "movie",
            title = "Autumn Mystery",
            networks = listOf("Hallmark Mystery")
        )
        val broadcastShow = EmberCard(
            key = "show/104",
            type = "show",
            title = "Abbott Elementary",
            networks = listOf("ABC")
        )
        val movieOnPrimeProvider = EmberCard(
            key = "movie/105",
            type = "movie",
            title = "Road House",
            networks = emptyList(),
            services = listOf("Amazon Prime Video")
        )
        val catalog = listOf(hboShow, paramountShow, hallmarkMovie, broadcastShow, movieOnPrimeProvider)

        // Zero selected -> "All Services" (all pass)
        val allFilters = EmberFilters(type = null, services = emptyList()).withWatchedFilter(WatchedFilterMode.SHOW_WATCHED)
        assertEquals(5, EmberCardFilterEngine.filterAndSort(catalog, filters = allFilters).size)

        // Brand alias + punctuation-safe matching
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = hboShow.services,
                itemNetworks = hboShow.networks,
                selectedServices = listOf("Max / HBO"),
                originatingService = hboShow.originatingService()
            )
        )
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = emptyList(),
                itemNetworks = paramountShow.networks,
                selectedServices = listOf("Paramount+")
            )
        )
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = emptyList(),
                itemNetworks = hallmarkMovie.networks,
                selectedServices = listOf("Hallmark")
            )
        )
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = emptyList(),
                itemNetworks = broadcastShow.networks,
                selectedServices = listOf("Broadcast TV")
            )
        )
        // Movie without originating network falls back to US watch providers ("Amazon Prime Video")
        assertTrue(
            StreamingServiceCatalog.matchesAny(
                itemServices = movieOnPrimeProvider.services,
                itemNetworks = emptyList(),
                selectedServices = listOf("Prime Video")
            )
        )

        // Multi-select OR logic (Max / HBO OR Hallmark OR Broadcast TV -> 3 matches)
        val multiFilters = EmberFilters(
            type = null,
            services = listOf("Max / HBO", "Hallmark", "Broadcast TV")
        ).withWatchedFilter(WatchedFilterMode.SHOW_WATCHED)
        val matched = EmberCardFilterEngine.filterAndSort(catalog, filters = multiFilters)
        assertEquals(
            setOf("show/101", "movie/103", "show/104"),
            matched.map { it.key }.toSet()
        )
    }

    @Test
    fun streamingServices_mapsToTmdbWithNetworksForTvAndWithWatchProvidersForMovies() {
        val filters = EmberFilters(
            type = null,
            services = listOf("Netflix", "Max / HBO")
        )
        val tvParams = filters.toTmdbDiscoverQueryParams(isShow = true)
        assertTrue("TV must emit with_networks", tvParams["with_networks"]?.contains("213") == true)
        assertTrue("TV must include HBO network ID 49", tvParams["with_networks"]?.contains("49") == true)
        assertNull("TV should not emit movie watch_region by default", tvParams["watch_region"])

        val movieParams = filters.toTmdbDiscoverQueryParams(isShow = false)
        assertEquals("US", movieParams["watch_region"])
        assertTrue("Movie must include Netflix provider ID 8", movieParams["with_watch_providers"]?.contains("8") == true)
        assertTrue("Movie must include Max provider ID 1899", movieParams["with_watch_providers"]?.contains("1899") == true)

        val tmdbApi = TmdbApi()
        val movieUrl = tmdbApi.buildDiscoverFilterUrl(filters = filters, isShow = false)
        assertEquals("US", movieUrl.queryParameter("watch_region"))
        assertTrue(movieUrl.queryParameter("with_watch_providers")!!.contains("8"))

        val tvUrl = tmdbApi.buildDiscoverFilterUrl(filters = filters, isShow = true)
        assertTrue(tvUrl.queryParameter("with_networks")!!.contains("213"))
    }

    // ── 2. Genres: Unified 9x2 Labels, Match Any/All, Normalization & API Query Params ──

    @Test
    fun genres_hasExact9Rows18UnifiedLabels() {
        val expectedRows = listOf(
            "Action / Adventure" to "Animation",
            "Comedy" to "Crime",
            "Documentary" to "Drama",
            "Family / Kids" to "Fantasy",
            "History" to "Horror",
            "Music / Musical" to "Mystery",
            "Reality" to "Romance",
            "Sci-Fi" to "Thriller",
            "War" to "Western"
        )
        assertEquals(expectedRows, TraktGenreGridSpec.BALANCED_GENRE_ROWS)
        assertEquals(18, TraktGenreGridSpec.DEFINITIONS.size)
    }

    @Test
    fun genres_normalizesMovieAndTvLabelsAndHonorsMatchAnyVsMatchAll() {
        val sciFiMovie = EmberCard(
            key = "movie/201",
            type = "movie",
            title = "Dune",
            genres = listOf("Science Fiction", "Adventure")
        )
        val sciFiTv = EmberCard(
            key = "show/202",
            type = "show",
            title = "Stranger Things",
            genres = listOf("Sci-Fi & Fantasy", "Mystery")
        )
        val actionTv = EmberCard(
            key = "show/203",
            type = "show",
            title = "Reacher",
            genres = listOf("Action & Adventure", "Crime")
        )
        val kidsShow = EmberCard(
            key = "show/204",
            type = "show",
            title = "Bluey",
            genres = listOf("Kids", "Animation")
        )
        val catalog = listOf(sciFiMovie, sciFiTv, actionTv, kidsShow)

        // Normalization checks
        assertTrue(TraktGenreGridSpec.matchesSingleGenre(sciFiMovie.genres, "Sci-Fi"))
        assertTrue(TraktGenreGridSpec.matchesSingleGenre(sciFiTv.genres, "Sci-Fi"))
        assertTrue(TraktGenreGridSpec.matchesSingleGenre(sciFiMovie.genres, "Action / Adventure"))
        assertTrue(TraktGenreGridSpec.matchesSingleGenre(actionTv.genres, "Action / Adventure"))
        assertTrue(TraktGenreGridSpec.matchesSingleGenre(kidsShow.genres, "Family / Kids"))

        // Match Any (OR, default): Sci-Fi OR Action / Adventure -> Dune, Stranger Things, Reacher
        val orFilters = EmberFilters(
            type = null,
            genres = listOf("Sci-Fi", "Action / Adventure"),
            allGenres = false
        ).withWatchedFilter(WatchedFilterMode.SHOW_WATCHED)
        assertEquals(
            setOf("movie/201", "show/202", "show/203"),
            EmberCardFilterEngine.filterAndSort(catalog, filters = orFilters).map { it.key }.toSet()
        )

        // Match All (AND): Sci-Fi AND Action / Adventure -> ONLY Dune (Science Fiction + Adventure)
        val andFilters = orFilters.copy(allGenres = true)
        assertEquals(
            listOf("movie/201"),
            EmberCardFilterEngine.filterAndSort(catalog, filters = andFilters).map { it.key }
        )

        // Trakt comma-separated lowercase slugs & TMDB pipe-separated IDs
        assertEquals(
            "action,adventure,science-fiction",
            TraktGenreGridSpec.toTraktGenreSlugsParam(listOf("Action / Adventure", "Sci-Fi"))
        )
        assertEquals(
            "28|12|878",
            TraktGenreGridSpec.toTmdbGenreIdsParam(listOf("Action / Adventure", "Sci-Fi"), isShow = false)
        )
        assertEquals(
            "10759|10765",
            TraktGenreGridSpec.toTmdbGenreIdsParam(listOf("Action / Adventure", "Sci-Fi"), isShow = true)
        )
    }

    // ── 3. Maturity Rating: 6-Step Ceiling, Kids G Fallback, Unrated Isolation & API Mapping ──

    @Test
    fun maturityRating_enforces6StepCeilingKidsMovieFallbackAndUnratedIsolation() {
        val gMovie = EmberCard(key = "movie/301", type = "movie", title = "Toy Story", rated = "G")
        val pgMovie = EmberCard(key = "movie/302", type = "movie", title = "Frozen", rated = "PG")
        val pg13Movie = EmberCard(key = "movie/303", type = "movie", title = "Inception", rated = "PG-13")
        val rMovie = EmberCard(key = "movie/304", type = "movie", title = "Oppenheimer", rated = "R")
        val nc17Movie = EmberCard(key = "movie/305", type = "movie", title = "Blonde", rated = "NC-17")
        val unratedMovie = EmberCard(key = "movie/306", type = "movie", title = "Indie Short", rated = "NR")
        val tvy7Show = EmberCard(key = "show/307", type = "show", title = "Avatar", rated = "TV-Y7")
        val tvgShow = EmberCard(key = "show/308", type = "show", title = "Planet Earth", rated = "TV-G")
        val tv14Show = EmberCard(key = "show/309", type = "show", title = "Severance Light", rated = "TV-14")
        val tvMaShow = EmberCard(key = "show/310", type = "show", title = "The Wire", rated = "TV-MA")
        val unratedShow = EmberCard(key = "show/311", type = "show", title = "Festival Pilot", rated = null)

        val mixedCatalog = listOf(
            gMovie, pgMovie, pg13Movie, rMovie, nc17Movie, unratedMovie,
            tvy7Show, tvgShow, tv14Show, tvMaShow, unratedShow
        )

        // Default Step 6 + Include Unrated ON -> All 11 titles pass
        val defaultFilters = EmberFilters(type = null).withWatchedFilter(WatchedFilterMode.SHOW_WATCHED)
        assertEquals(6, defaultFilters.maturityMaxStep)
        assertTrue(defaultFilters.includeUnrated)
        assertEquals("All Ratings", defaultFilters.effectiveMaturityTier.statusBadge(defaultFilters.includeUnrated))
        assertEquals(11, EmberCardFilterEngine.filterAndSort(mixedCatalog, filters = defaultFilters).size)

        // Lowering to Step 4 (PG-13 / TV-14) auto-switches Include Unrated OFF and enforces ceiling across both media types
        val step4Filters = defaultFilters.withMaturityStep(4)
        assertFalse("Lowering to Step 4 must automatically turn OFF includeUnrated", step4Filters.includeUnrated)
        assertEquals("Up to PG-13 / TV-14", step4Filters.effectiveMaturityTier.statusBadge(step4Filters.includeUnrated))
        val step4Matched = EmberCardFilterEngine.filterAndSort(mixedCatalog, filters = step4Filters).map { it.key }.toSet()
        assertEquals(
            setOf("movie/301", "movie/302", "movie/303", "show/307", "show/308", "show/309"),
            step4Matched
        )
        assertFalse("Unrated movie must remain strictly excluded when toggle is OFF", "movie/306" in step4Matched)
        assertFalse("Unrated show must remain strictly excluded when toggle is OFF", "show/311" in step4Matched)

        // Explicitly enabling Include Unrated at Step 4 brings in ONLY the Unrated/NR titles (not R/TV-MA/NC-17)
        val step4WithUnrated = step4Filters.withIncludeUnrated(true)
        val step4WithUnratedMatched = EmberCardFilterEngine.filterAndSort(mixedCatalog, filters = step4WithUnrated).map { it.key }.toSet()
        assertEquals(
            setOf("movie/301", "movie/302", "movie/303", "movie/306", "show/307", "show/308", "show/309", "show/311"),
            step4WithUnratedMatched
        )

        // Step 1 (Kids): Movies automatically fall back to "G"; TV allows TV-Y / TV-Y7 only (excludes TV-G & PG)
        val step1Filters = defaultFilters.withMaturityStep(1)
        assertFalse(step1Filters.includeUnrated)
        val step1Matched = EmberCardFilterEngine.filterAndSort(mixedCatalog, filters = step1Filters).map { it.key }.toSet()
        assertEquals(setOf("movie/301", "show/307"), step1Matched)

        // Reset snaps back to Step 6 and restores Include Unrated ON
        val resetFilters = step1Filters.resetMaturityRating()
        assertEquals(6, resetFilters.maturityMaxStep)
        assertTrue(resetFilters.includeUnrated)
        assertFalse(resetFilters.isMaturityFilterActive)

        // Trakt & TMDB API query parameter serialization
        val traktMovieStep4 = step4Filters.copy(type = "movie").toTraktQueryParams()
        assertEquals("g,pg,pg-13", traktMovieStep4["certifications"])

        val traktTvStep1 = step1Filters.copy(type = "show").toTraktQueryParams()
        assertEquals("tv-y,tv-y7", traktTvStep1["certifications"])

        val tmdbMovieStep4 = step4Filters.toTmdbDiscoverQueryParams(isShow = false)
        assertEquals("US", tmdbMovieStep4["certification_country"])
        assertEquals("G|PG|PG-13", tmdbMovieStep4["certification"])

        val tmdbMovieStep1 = step1Filters.toTmdbDiscoverQueryParams(isShow = false)
        assertEquals("US", tmdbMovieStep1["certification_country"])
        assertEquals("G", tmdbMovieStep1["certification"])

        val tmdbTvStep4WithUnrated = step4WithUnrated.toTmdbDiscoverQueryParams(isShow = true)
        assertEquals("US", tmdbTvStep4WithUnrated["certification_country"])
        assertEquals("TV-Y|TV-Y7|TV-G|TV-PG|TV-14|NR", tmdbTvStep4WithUnrated["certification"])
    }

    // ── 4. Compose UI Verification in TraktFiltersDrawerOverlay ──

    @Test
    fun drawerUi_streamingServicesGenresAndMaturityRatingWorkEndToEnd() {
        var latestFilters = EmberFilters(type = null)

        composeRule.setContent {
            VSeeTrakrTheme {
                var filters by remember { mutableStateOf(EmberFilters(type = null)) }
                latestFilters = filters
                TraktFiltersDrawerOverlay(
                    visible = true,
                    filters = filters,
                    mode = "simple",
                    onModeChange = {},
                    onUpdateFilters = { transform -> filters = transform(filters) },
                    onClearAll = { filters = EmberFilters(type = null) },
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = {}
                )
            }
        }

        // Verify "My Subscriptions" is completely omitted
        assertEquals(0, composeRule.onAllNodesWithText("My Subscriptions", substring = true, ignoreCase = true).fetchSemanticsNodes().size)

        // 1) Streaming Services inline 2-column grid
        composeRule.onNodeWithTag("trakt_filters_rows_list").performScrollToKey("row_streaming_services")
        composeRule.onNodeWithTag("streaming_services_status_badge").assertTextContains("All Services")
        composeRule.onNodeWithTag("trakt_filter_service_netflix").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("trakt_filter_service_max_hbo").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("trakt_filter_service_broadcast_tv").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_services_status_badge").assertTextContains("2 Selected")
        assertEquals(listOf("Netflix", "Max / HBO"), latestFilters.services)

        composeRule.onNodeWithTag("trakt_filter_services_clear_button").performClick()
        composeRule.onNodeWithTag("streaming_services_status_badge").assertTextContains("All Services")
        assertTrue(latestFilters.services.isEmpty())

        // 2) Genres inline 9x2 grid + Match Any / Match All segmented toggle
        composeRule.onNodeWithTag("trakt_filters_rows_list").performScrollToKey("row_genre")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genres_status_badge").assertTextContains("All Genres")
        composeRule.onNodeWithTag("genre_grid_btn_action_adventure").performClick()
        composeRule.onNodeWithTag("genre_grid_btn_sci_fi").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genres_status_badge").assertTextContains("2 Selected")
        assertFalse(latestFilters.allGenres)

        composeRule.onNodeWithTag("trakt_filters_rows_list").performTouchInput {
            swipeUp(startY = bottom * 0.75f, endY = bottom * 0.35f)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_genre_match_all").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(latestFilters.allGenres)
        composeRule.onNodeWithTag("trakt_filter_genre_match_any").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(latestFilters.allGenres)

        composeRule.onNodeWithTag("trakt_filters_rows_list").performScrollToKey("row_genre")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_filter_genres_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genres_status_badge").assertTextContains("All Genres")
        assertTrue(latestFilters.genres.isEmpty())

        // 3) Maturity Rating 6-step discrete slider + clickable step ticks + Include Unrated/NR switch + Clear / Reset
        composeRule.onNodeWithTag("trakt_filters_rows_list").performScrollToKey("row_certification")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maturity_rating_status_badge").assertTextContains("All Ratings")
        composeRule.onNodeWithTag("maturity_rating_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("maturity_tier_step_4").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maturity_rating_status_badge").assertTextContains("Up to PG-13 / TV-14")
        assertEquals(4, latestFilters.maturityMaxStep)
        assertFalse(latestFilters.includeUnrated)

        // Toggle Include Unrated / NR back ON independently
        composeRule.onNodeWithTag("maturity_include_unrated_toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(latestFilters.includeUnrated)

        // Jump to Step 1 (Kids) -> auto-turns Unrated OFF again and displays movie G fallback hint
        composeRule.onNodeWithTag("maturity_tier_step_1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, latestFilters.maturityMaxStep)
        assertFalse(latestFilters.includeUnrated)
        composeRule.onNodeWithTag("maturity_rating_kids_fallback_hint").assertIsDisplayed()

        // Clear / Reset snaps back to Step 6 and restores Unrated ON
        composeRule.onNodeWithTag("maturity_rating_reset_button").performClick()
        composeRule.waitForIdle()
        assertEquals(6, latestFilters.maturityMaxStep)
        assertTrue(latestFilters.includeUnrated)
        composeRule.onNodeWithTag("maturity_rating_status_badge").assertTextContains("All Ratings")
    }
}
