package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.MetadataApiFactory
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSpokenLanguageDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.diagnostics.DebugLogBuffer
import com.example.ember.EmberFilters
import com.example.ember.HomeRailConfigItem
import com.example.ember.ui.TraktFiltersDrawerOverlay
import com.example.ui.theme.VSeeTrakrTheme
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishAudioFilterAndDrawerFocusRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: VSeeTrakrDatabase
    private val noOpOmdb = object : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) = OmdbResponseDto(response = "False")
        override suspend fun getEpisodeBySeriesImdbId(
            seriesImdbId: String,
            season: Int,
            episode: Int,
            apiKey: String,
            plot: String
        ) = OmdbResponseDto(response = "False")
    }

    @Before
    fun setUp() {
        DebugLogBuffer.clear()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun moshi_parsesNullableNumberOfEpisodesAndAudioLanguageFields() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

        val tvJson = """
            {
              "id": 9001,
              "name": "Upcoming Pilot",
              "number_of_episodes": null,
              "languages": ["en", "fr"]
            }
        """.trimIndent()
        val tv = moshi.adapter(TmdbTvDetailDto::class.java).fromJson(tvJson)!!
        assertEquals(9001, tv.id)
        assertNull(tv.numberOfEpisodes)
        assertEquals(listOf("en", "fr"), tv.languages)
        assertTrue(MetadataRepository.hasEnglishTvLanguage(tv))

        val movieJson = """
            {
              "id": 8001,
              "title": "English Feature",
              "spoken_languages": [{"iso_639_1": "es"}, {"iso_639_1": "EN"}]
            }
        """.trimIndent()
        val movie = moshi.adapter(TmdbMovieDetailDto::class.java).fromJson(movieJson)!!
        assertEquals(8001, movie.id)
        assertEquals(2, movie.spokenLanguages.size)
        assertTrue(MetadataRepository.hasEnglishSpokenLanguage(movie))
    }

    @Test
    fun hasEnglishAudio_cachesResultAndNeverCachesCanceledIoOrCancellationException() = runBlocking {
        val movieCalls = AtomicInteger(0)
        val tvCalls = AtomicInteger(0)
        val canceledMovieCalls = AtomicInteger(0)

        val stubService = object : StubTmdbV3Service() {
            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto {
                return when (movieId) {
                    101 -> {
                        movieCalls.incrementAndGet()
                        TmdbMovieDetailDto(
                            id = 101,
                            title = "English Movie",
                            spokenLanguages = listOf(TmdbSpokenLanguageDto("en"))
                        )
                    }
                    102 -> {
                        val attempt = canceledMovieCalls.incrementAndGet()
                        if (attempt == 1) throw IOException("Canceled")
                        TmdbMovieDetailDto(
                            id = 102,
                            title = "Japanese Movie",
                            spokenLanguages = listOf(TmdbSpokenLanguageDto("ja"))
                        )
                    }
                    103 -> throw CancellationException("caller canceled")
                    else -> TmdbMovieDetailDto(id = movieId)
                }
            }

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto {
                tvCalls.incrementAndGet()
                return when (tvId) {
                    201 -> TmdbTvDetailDto(id = 201, name = "English Show", languages = listOf("en"))
                    202 -> TmdbTvDetailDto(id = 202, name = "Korean Show", languages = listOf("ko"))
                    else -> TmdbTvDetailDto(id = tvId)
                }
            }
        }

        val repo = MetadataRepository(
            tmdbService = stubService,
            omdbService = noOpOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_valid_tmdb_key_12345" },
            omdbApiKeyProvider = { "" }
        )

        // Cached hit check
        assertTrue(repo.hasEnglishAudio(isShow = false, tmdbId = 101))
        assertTrue(repo.hasEnglishAudio(isShow = false, tmdbId = 101))
        assertEquals(1, movieCalls.get())

        assertTrue(repo.hasEnglishAudio(isShow = true, tmdbId = 201))
        assertFalse(repo.hasEnglishAudio(isShow = true, tmdbId = 202))
        assertEquals(2, tvCalls.get())

        // IOException("Canceled") must NOT be cached; second attempt must hit TMDB and evaluate false
        assertTrue(repo.hasEnglishAudio(isShow = false, tmdbId = 102))
        assertFalse(repo.hasEnglishAudio(isShow = false, tmdbId = 102))
        assertEquals(2, canceledMovieCalls.get())

        // CancellationException must be rethrown and never cached
        var caughtCancel = false
        try {
            repo.hasEnglishAudio(isShow = false, tmdbId = 103)
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
    }

    @Test
    fun discoverHomeAndCalendar_dropNonEnglishItemsAndPreserveFallbackWhenAllNonEnglish() = runBlocking {
        val stubService = object : StubTmdbV3Service() {
            override suspend fun getPopularMovies(region: String, page: Int): TmdbSearchResponseDto =
                TmdbSearchResponseDto(
                    results = listOf(
                        TmdbSearchItemDto(id = 301, title = "English Hit", releaseDate = "2026-01-10", voteAverage = 8.0, voteCount = 500),
                        TmdbSearchItemDto(id = 302, title = "Foreign Hit", releaseDate = "2026-01-11", voteAverage = 8.2, voteCount = 500)
                    )
                )

            override suspend fun discoverMovies(
                withGenres: String?,
                withKeywords: String?,
                withCompanies: String?,
                primaryReleaseDateGte: String?,
                primaryReleaseDateLte: String?,
                voteAverageGte: Double?,
                voteCountGte: Int?,
                sortBy: String,
                region: String?,
                watchRegion: String?,
                withWatchMonetizationTypes: String?,
                withReleaseType: String?,
                withOriginalLanguage: String?,
                includeAdult: Boolean,
                page: Int
            ): TmdbSearchResponseDto = TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 301, title = "English Hit", releaseDate = primaryReleaseDateGte ?: "2026-12-22", voteAverage = 8.0, voteCount = 500),
                    TmdbSearchItemDto(id = 302, title = "Foreign Hit", releaseDate = primaryReleaseDateGte ?: "2026-12-22", voteAverage = 8.2, voteCount = 500)
                )
            )

            override suspend fun discoverTv(
                withGenres: String?,
                withKeywords: String?,
                withNetworks: String?,
                withCompanies: String?,
                firstAirDateGte: String?,
                firstAirDateLte: String?,
                airDateGte: String?,
                airDateLte: String?,
                voteAverageGte: Double?,
                voteCountGte: Int?,
                sortBy: String,
                watchRegion: String?,
                withWatchMonetizationTypes: String?,
                withOriginalLanguage: String?,
                withStatus: String?,
                includeAdult: Boolean,
                page: Int
            ): TmdbSearchResponseDto = TmdbSearchResponseDto(
                results = listOf(
                    TmdbSearchItemDto(id = 401, name = "English Series", firstAirDate = airDateGte ?: "2026-12-22", voteAverage = 8.1, voteCount = 200),
                    TmdbSearchItemDto(id = 402, name = "Foreign Series", firstAirDate = airDateGte ?: "2026-12-22", voteAverage = 8.4, voteCount = 200)
                )
            )

            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
                when (movieId) {
                    301 -> TmdbMovieDetailDto(
                        id = 301,
                        title = "English Hit",
                        releaseDate = "2026-12-22",
                        spokenLanguages = listOf(TmdbSpokenLanguageDto("en"))
                    )
                    302 -> TmdbMovieDetailDto(
                        id = 302,
                        title = "Foreign Hit",
                        releaseDate = "2026-12-22",
                        spokenLanguages = listOf(TmdbSpokenLanguageDto("ja"))
                    )
                    else -> TmdbMovieDetailDto(
                        id = movieId,
                        title = "Only Foreign",
                        spokenLanguages = listOf(TmdbSpokenLanguageDto("ko"))
                    )
                }

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
                when (tvId) {
                    401 -> TmdbTvDetailDto(
                        id = 401,
                        name = "English Series",
                        numberOfEpisodes = null,
                        languages = listOf("en"),
                        nextEpisodeToAir = TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 2, name = "Ep 2", airDate = "2026-12-22")
                    )
                    402 -> TmdbTvDetailDto(
                        id = 402,
                        name = "Foreign Series",
                        numberOfEpisodes = 12,
                        languages = listOf("es"),
                        nextEpisodeToAir = TmdbEpisodeDto(seasonNumber = 1, episodeNumber = 3, name = "Ep 3", airDate = "2026-12-22")
                    )
                    else -> TmdbTvDetailDto(id = tvId, name = "Show $tvId", languages = listOf("ja"))
                }
        }

        val repo = MetadataRepository(
            tmdbService = stubService,
            omdbService = noOpOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_valid_tmdb_key_12345" },
            omdbApiKeyProvider = { "" }
        )

        // Home rail Popular Movies should keep 301 and drop 302
        val homeMovies = repo.fetchCuratedHomeRail(
            railId = HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
            todayIso = "2026-12-22"
        )
        assertTrue(homeMovies.any { it.card.tmdbId == 301 })
        assertFalse(homeMovies.any { it.card.tmdbId == 302 })

        // Discover Popular (movies) should keep 301 and drop 302
        val discoverMovies = repo.fetchDiscoverCategory(
            category = DiscoverCategory.POPULAR,
            mediaType = "movie",
            todayIso = "2026-12-22"
        )
        assertTrue(discoverMovies.any { it.card.tmdbId == 301 })
        assertFalse(discoverMovies.any { it.card.tmdbId == 302 })

        // Calendar week should keep English show 401 & English movie 301 and drop 402 & 302
        val calendar = repo.fetchTmdbCalendarWeek(
            weekStartIso = "2026-12-21",
            includeMovies = true
        )
        assertTrue(calendar.entries.any { it.tmdbId == 401 })
        assertFalse(calendar.entries.any { it.tmdbId == 402 })
        assertTrue(calendar.entries.any { it.tmdbId == 301 })
        assertFalse(calendar.entries.any { it.tmdbId == 302 })

        // Fallback retention: if ALL items are non-English, keep non-empty list and log TMDB_DEBUG warning
        val allForeign = repo.filterEnglishAudio(
            items = listOf(302),
            caller = "test_all_foreign_fallback",
            isShowSelector = { false },
            tmdbIdSelector = { it }
        )
        assertEquals(listOf(302), allForeign)
        val logs = DebugLogBuffer.snapshot().joinToString("\n")
        assertTrue(logs.contains("EnglishAudioFilter"))
        assertTrue(logs.contains("dropped=1"))
    }

    @Test
    fun traktFiltersDrawer_requestsInitialFocusOnFirstRowAndResetsOnClose() {
        val visibleState = mutableStateOf(false)
        composeRule.setContent {
            VSeeTrakrTheme {
                TraktFiltersDrawerOverlay(
                    visible = visibleState.value,
                    filters = EmberFilters(),
                    mode = "simple",
                    onModeChange = {},
                    onUpdateFilters = {},
                    onClearAll = {},
                    onSaveAsSmartList = {},
                    onSaveAsDefaultFilter = {},
                    onClose = { visibleState.value = false }
                )
            }
        }

        // Open drawer
        composeRule.runOnIdle { visibleState.value = true }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("trakt_filter_watched_dropdown_button").assertIsFocused()

        // Close and reopen to verify clean focus reset
        composeRule.runOnIdle { visibleState.value = false }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        composeRule.runOnIdle { visibleState.value = true }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("trakt_filter_watched_dropdown_button").assertIsFocused()
    }
}
