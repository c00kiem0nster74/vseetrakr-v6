package com.example

import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.MetadataRepository
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.EpisodeRowFocusGoldOverlay
import com.example.ember.ui.MAX_WATCHLIST_NAME_LENGTH
import com.example.ember.ui.groupManageListsByOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VSeeTrakrParityFiltersPagingTest {

    @Test
    fun curatedPaging_uses50InitialAnd30LoadMoreChunk() {
        assertEquals(50, CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
        assertEquals(30, CatalogPaginationManager.DEFAULT_CHUNK_SIZE)
        assertEquals(50, MetadataRepository.DEFAULT_DISCOVER_LIMIT)
        assertEquals(30, MetadataRepository.CURATED_LOAD_MORE_CHUNK)
        assertEquals(80, CatalogPaginationManager.computeNextRowAlignedCount(currentCount = 50, columns = 2))
        assertEquals(30, CatalogPaginationManager.computeLoadMoreIncrement(currentCount = 50, columns = 2))
    }

    @Test
    fun watchedFilterMode_dimWatchedIsFirstAndDefault() {
        assertEquals(WatchedFilterMode.DIM_WATCHED, WatchedFilterMode.entries.first())
        val defaults = EmberFilters(type = "show")
        assertEquals(WatchedFilterMode.DIM_WATCHED, defaults.watchedFilter)
        assertEquals(WatchedFilterMode.DIM_WATCHED, defaults.effectiveWatchedFilter)
        assertEquals(0, defaults.advancedFilterCount)

        val roundTripped = EmberFilters.fromJson(defaults.toJson())
        assertEquals(WatchedFilterMode.DIM_WATCHED, roundTripped?.effectiveWatchedFilter)
    }

    @Test
    fun filterEngine_supportsGenreAndServiceExclusion() {
        val horrorNetflix = EmberCard(
            key = "show/1",
            type = "show",
            title = "Haunted",
            year = 2024,
            genres = listOf("Horror", "Drama"),
            services = listOf("Netflix")
        )
        val sciFiApple = EmberCard(
            key = "show/2",
            type = "show",
            title = "Starlight",
            year = 2024,
            genres = listOf("Sci-Fi", "Drama"),
            services = listOf("Apple TV+")
        )
        val dramaHulu = EmberCard(
            key = "show/3",
            type = "show",
            title = "Quiet Harbor",
            year = 2024,
            genres = listOf("Drama"),
            services = listOf("Hulu")
        )

        val filters = EmberFilters(
            type = "show",
            excludedGenres = listOf("Horror"),
            excludedServices = listOf("Apple TV+")
        )
        assertTrue(filters.activeFilterCount >= 2)
        val filtered = EmberCardFilterEngine.filterAndSort(
            cards = listOf(horrorNetflix, sciFiApple, dramaHulu),
            filters = filters
        )
        assertEquals(listOf("Quiet Harbor"), filtered.map { it.title })

        val roundTripped = EmberFilters.fromJson(filters.toJson())
        assertEquals(listOf("Horror"), roundTripped?.excludedGenres)
        assertEquals(listOf("Apple TV+"), roundTripped?.excludedServices)
    }

    @Test
    fun filterEngine_matchesTvReleaseDatesAgainstEpisodeAirDates() {
        val longRunningShow = EmberCard(
            key = "show/100",
            type = "show",
            title = "Long Running Drama",
            year = 2019,
            genres = listOf("Drama")
        )
        val oldEndedShow = EmberCard(
            key = "show/101",
            type = "show",
            title = "Ended Drama",
            year = 2019,
            genres = listOf("Drama")
        )
        val episodeAirDates = mapOf(
            "show_100" to listOf("2019-04-10", "2026-03-15"),
            "show_101" to listOf("2019-05-01", "2020-06-12")
        )

        val filters = EmberFilters(
            type = "show",
            yearMin = 2026,
            yearMax = 2026
        )
        val matches = EmberCardFilterEngine.filterAndSort(
            cards = listOf(longRunningShow, oldEndedShow),
            filters = filters,
            episodeAirDatesByShowKey = episodeAirDates
        )
        assertEquals(listOf("Long Running Drama"), matches.map { it.title })
    }

    @Test
    fun manageLists_groupsByOriginWithLocalFirst_andEnforces25CharLimit() {
        assertEquals(25, MAX_WATCHLIST_NAME_LENGTH)
        val lists = listOf(
            UnifiedWatchlistSummary(id = "trakt_1", source = "trakt", rawName = "Trakt Favorites", cleanName = "Trakt Favorites", itemCount = 5),
            UnifiedWatchlistSummary(id = "imdb_1", source = "imdb", rawName = "IMDb Watchlist", cleanName = "IMDb Watchlist", itemCount = 5),
            UnifiedWatchlistSummary(id = "local_1", source = "local", rawName = "My Local Picks", cleanName = "My Local Picks", itemCount = 5),
            UnifiedWatchlistSummary(id = "vsee_list_1", source = "vseebox", rawName = "Box List", cleanName = "Box List", itemCount = 5, isVseeBoxList = true),
            UnifiedWatchlistSummary(id = "combined_1", source = "combined", rawName = "Weekend Mix", cleanName = "Weekend Mix", itemCount = 5, isCombined = true)
        )

        val grouped = groupManageListsByOrigin(lists)
        assertFalse(grouped.isEmpty())
        assertEquals("local", grouped.first().key)
        assertEquals(listOf("local_1"), grouped.first().lists.map { it.id })
        assertEquals(
            listOf("local", "combined", "trakt", "vseebox", "imdb"),
            grouped.map { it.key }
        )
    }

    @Test
    fun episodeDetailFocusShading_is30PercentAlpha() {
        assertEquals(0.30f, EpisodeRowFocusGoldOverlay.alpha, 0.005f)
    }
}
