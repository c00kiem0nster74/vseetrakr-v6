package com.example

import com.example.ember.CamFilterMode
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberSortDirection
import com.example.ember.EmberSortOption
import com.example.ember.PersonalRatingLevel
import com.example.ember.StreamingServiceCatalog
import com.example.ember.TraktFilterOptions
import com.example.ember.WatchedFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SortFilterRatingReviewsTest {

    private fun card(
        id: String,
        title: String,
        year: Int? = 2024,
        releaseDate: String? = null,
        imdb: Double? = null,
        rt: Double? = null,
        meta: Double? = null,
        tmdb: Double? = null,
        trakt: Double? = null,
        quality: String? = "HD",
        services: List<String> = emptyList()
    ): EmberCard = EmberCard(
        key = "movie/$id",
        type = "movie",
        title = title,
        year = year,
        releaseDate = releaseDate,
        imdb = imdb,
        rt = rt,
        mc = meta,
        tmdbRating = tmdb,
        traktRating = trakt,
        quality = quality,
        services = services
    )

    @Test
    fun sortOptionDefaults_andToggleDirectionReversal() {
        assertEquals(
            listOf(
                EmberSortOption.RELEASE_DATE,
                EmberSortOption.ALPHABETICAL,
                EmberSortOption.IMDB_RATING,
                EmberSortOption.ROTTEN_TOMATOES,
                EmberSortOption.META_RATING
            ),
            EmberSortOption.ORDERED
        )
        assertEquals(EmberSortDirection.ASC, EmberSortOption.ALPHABETICAL.defaultDirection)
        assertEquals(EmberSortDirection.DESC, EmberSortOption.RELEASE_DATE.defaultDirection)
        assertEquals(EmberSortDirection.DESC, EmberSortOption.IMDB_RATING.defaultDirection)
        assertEquals(EmberSortDirection.DESC, EmberSortOption.ROTTEN_TOMATOES.defaultDirection)
        assertEquals(EmberSortDirection.DESC, EmberSortOption.META_RATING.defaultDirection)

        val f1 = EmberFilters(type = null).toggleSort(EmberSortOption.ALPHABETICAL)
        assertEquals(EmberSortOption.ALPHABETICAL, f1.activeSortOption)
        assertEquals(EmberSortDirection.ASC, f1.sortDirection)

        val f2 = f1.toggleSort(EmberSortOption.ALPHABETICAL)
        assertEquals(EmberSortOption.ALPHABETICAL, f2.activeSortOption)
        assertEquals(EmberSortDirection.DESC, f2.sortDirection)

        val f3 = f2.toggleSort(EmberSortOption.IMDB_RATING)
        assertEquals(EmberSortOption.IMDB_RATING, f3.activeSortOption)
        assertEquals(EmberSortDirection.DESC, f3.sortDirection)

        val f4 = f3.toggleSort(EmberSortOption.IMDB_RATING)
        assertEquals(EmberSortDirection.ASC, f4.sortDirection)
    }

    @Test
    fun ratingSort_fallsBackToTrakt_andPushesMissingToBottomInBothDirections() {
        val highImdb = card("1", "High IMDb", imdb = 9.0, trakt = 7.0)
        val traktFallback = card("2", "Trakt Only", imdb = null, trakt = 8.2)
        val lowImdb = card("3", "Low IMDb", imdb = 6.5, trakt = 9.5)
        val missingAll = card("4", "No Scores", imdb = null, trakt = null)

        val baseFilters = EmberFilters(
            type = null,
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            camFilter = CamFilterMode.SHOW_ALL
        )

        val desc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(missingAll, lowImdb, traktFallback, highImdb),
            filters = baseFilters.toggleSort(EmberSortOption.IMDB_RATING)
        )
        assertEquals(listOf("High IMDb", "Trakt Only", "Low IMDb", "No Scores"), desc.map { it.title })

        val asc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(missingAll, highImdb, traktFallback, lowImdb),
            filters = baseFilters.toggleSort(EmberSortOption.IMDB_RATING).toggleSort(EmberSortOption.IMDB_RATING)
        )
        assertEquals(listOf("Low IMDb", "Trakt Only", "High IMDb", "No Scores"), asc.map { it.title })
    }

    @Test
    fun rtAndMetaSort_scaleTraktFallbackTo100_andPushMissingToBottom() {
        val highRt = card("1", "High RT", rt = 94.0, meta = 88.0)
        val traktFallback = card("2", "Trakt 8.5", rt = null, meta = null, trakt = 8.5)
        val lowRt = card("3", "Low RT", rt = 70.0, meta = 60.0)
        val missing = card("4", "Missing", rt = null, meta = null, trakt = null)

        val baseFilters = EmberFilters(
            type = null,
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            camFilter = CamFilterMode.SHOW_ALL
        )

        val rtDesc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(missing, lowRt, traktFallback, highRt),
            filters = baseFilters.toggleSort(EmberSortOption.ROTTEN_TOMATOES)
        )
        assertEquals(listOf("High RT", "Trakt 8.5", "Low RT", "Missing"), rtDesc.map { it.title })

        val metaDesc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(missing, lowRt, traktFallback, highRt),
            filters = baseFilters.toggleSort(EmberSortOption.META_RATING)
        )
        assertEquals(listOf("High RT", "Trakt 8.5", "Low RT", "Missing"), metaDesc.map { it.title })
    }

    @Test
    fun releaseDateAndAlphabeticalSort_respectDirection() {
        val c1 = card("1", "Bravo", year = 2020, releaseDate = "2020-05-01")
        val c2 = card("2", "Alpha", year = 2025, releaseDate = "2025-02-15")
        val c3 = card("3", "Charlie", year = 2023, releaseDate = "2023-11-10")
        val base = EmberFilters(
            type = null,
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            camFilter = CamFilterMode.SHOW_ALL
        )

        val relDesc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(c1, c2, c3),
            filters = base.toggleSort(EmberSortOption.RELEASE_DATE)
        )
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), relDesc.map { it.title })

        val relAsc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(c1, c2, c3),
            filters = base.toggleSort(EmberSortOption.RELEASE_DATE).toggleSort(EmberSortOption.RELEASE_DATE)
        )
        assertEquals(listOf("Bravo", "Charlie", "Alpha"), relAsc.map { it.title })

        val alphaAsc = EmberCardFilterEngine.filterAndSort(
            cards = listOf(c3, c1, c2),
            filters = base.toggleSort(EmberSortOption.ALPHABETICAL)
        )
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), alphaAsc.map { it.title })
    }

    @Test
    fun defaultFilters_dimWatchedAndHideCam_withZeroBadgeCount() {
        val defaults = EmberFilters(type = null)
        assertEquals(WatchedFilterMode.DIM_WATCHED, defaults.watchedFilter)
        assertEquals(CamFilterMode.HIDE_CAM, defaults.camFilter)
        assertTrue(defaults.hideCam)
        assertEquals(0, defaults.advancedFilterCount)

        val watchedCard = card("10", "Watched Movie", quality = "HD")
        val camCard = card("11", "CAM Movie", quality = "CAM")
        val normalCard = card("12", "Normal Movie", quality = "4K")

        val filteredDefault = EmberCardFilterEngine.filterAndSort(
            cards = listOf(watchedCard, camCard, normalCard),
            filters = defaults,
            watchedKeys = setOf("movie_10")
        )
        assertEquals(listOf("Watched Movie", "Normal Movie"), filteredDefault.map { it.title })

        val filteredHideWatched = EmberCardFilterEngine.filterAndSort(
            cards = listOf(watchedCard, camCard, normalCard),
            filters = defaults.withWatchedFilter(WatchedFilterMode.HIDE_WATCHED),
            watchedKeys = setOf("movie_10")
        )
        assertEquals(listOf("Normal Movie"), filteredHideWatched.map { it.title })
    }

    @Test
    fun streamingServices_mainstreamFirstExactOrder_andRemainingAlphabetical() {
        assertEquals(
            listOf(
                "Netflix", "Disney+", "Prime", "Crunchyroll", "Paramount+",
                "Apple", "Peacock", "Hulu", "Showtime", "Starz", "Angel",
                "CBS", "NBC", "ABC", "ESPN", "PBS", "CW", "Fox"
            ),
            StreamingServiceCatalog.MAINSTREAM_SERVICES
        )
        assertEquals("Prime", StreamingServiceCatalog.canonicalize("Amazon Prime Video"))
        assertEquals("Apple", StreamingServiceCatalog.canonicalize("Apple TV+"))

        val (mainstream, other) = StreamingServiceCatalog.splitAvailableOptions(
            listOf("Shudder", "Netflix", "AMC+", "BritBox", "Apple TV+", "MUBI")
        )
        assertEquals(StreamingServiceCatalog.MAINSTREAM_SERVICES, mainstream)
        assertEquals(other.sortedBy { it.lowercase() }, other)
        assertTrue(other.containsAll(listOf("AMC+", "BritBox", "MUBI", "Shudder")))
        assertFalse(other.contains("Netflix"))
        assertFalse(other.contains("Apple"))
    }

    @Test
    fun releaseDateRecentFilter_matchesPast24Months_andTmdbRatingUses0To10Scale() {
        assertEquals(
            listOf(null, "recent", "2020s", "2010s", "2000s", "1990s", "1980s", "classic"),
            TraktFilterOptions.RELEASE_DATES.map { it.first }
        )
        assertEquals("Recent", TraktFilterOptions.RELEASE_DATES[1].second)
        assertEquals("<1980", TraktFilterOptions.RELEASE_DATES.last().second)

        val today = LocalDate.now()
        val recentDate = today.minusMonths(6).toString()
        val oldDate = today.minusMonths(36).toString()

        val recentMovie = card("1", "Recent Hit", year = today.year, releaseDate = recentDate, tmdb = 8.4)
        val oldMovie = card("2", "Old Movie", year = today.year - 3, releaseDate = oldDate, tmdb = 8.9)
        val lowTmdb = card("3", "Low TMDB", year = today.year, releaseDate = recentDate, tmdb = 5.2)

        val filters = EmberFilters(
            type = null,
            watchedFilter = WatchedFilterMode.SHOW_WATCHED,
            camFilter = CamFilterMode.SHOW_ALL,
            decade = "recent",
            tmdbRatingMin = 7.0,
            tmdbRatingMax = 10.0
        )

        val result = EmberCardFilterEngine.filterAndSort(
            cards = listOf(recentMovie, oldMovie, lowTmdb),
            filters = filters,
            todayIso = today.toString()
        )
        assertEquals(listOf("Recent Hit"), result.map { it.title })
    }

    @Test
    fun personalRatingScale_exactLabelsAndParentheticalHelpNotes() {
        assertEquals(5, PersonalRatingLevel.ORDERED.size)
        assertEquals(0, PersonalRatingLevel.HATED_IT.score)
        assertEquals("Hated it", PersonalRatingLevel.HATED_IT.label)
        assertEquals("Painful to sit through", PersonalRatingLevel.HATED_IT.helpNote)

        assertEquals(1, PersonalRatingLevel.DISLIKED_IT.score)
        assertEquals("Disliked it", PersonalRatingLevel.DISLIKED_IT.label)
        assertEquals("Flawed or boring; wouldn't watch again", PersonalRatingLevel.DISLIKED_IT.helpNote)

        assertEquals(2, PersonalRatingLevel.IT_WAS_OKAY.score)
        assertEquals("It was okay", PersonalRatingLevel.IT_WAS_OKAY.label)
        assertEquals("Passable, forgettable, or just average", PersonalRatingLevel.IT_WAS_OKAY.helpNote)

        assertEquals(3, PersonalRatingLevel.LIKED_IT.score)
        assertEquals("Liked it", PersonalRatingLevel.LIKED_IT.label)
        assertEquals("Solid entertainment; glad I watched it", PersonalRatingLevel.LIKED_IT.helpNote)

        assertEquals(4, PersonalRatingLevel.LOVED_IT.score)
        assertEquals("Loved it", PersonalRatingLevel.LOVED_IT.label)
        assertEquals("Absolute favorite; instant rewatch", PersonalRatingLevel.LOVED_IT.helpNote)

        assertNull(PersonalRatingLevel.fromScore(-1))
        assertNull(PersonalRatingLevel.fromScore(5))
        assertEquals(PersonalRatingLevel.LOVED_IT, PersonalRatingLevel.fromScore(4))
    }
}
