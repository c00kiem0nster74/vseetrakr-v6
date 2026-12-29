package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.OmdbCacheEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbExternalIdsDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class Pass2PerformanceAndEfficiencyRobolectricTest {

    private lateinit var db: VSeeTrakrDatabase

    private val noOpOmdb = object : OmdbRetrofitService {
        override suspend fun getByImdbId(imdbId: String, apiKey: String, plot: String) =
            OmdbResponseDto(response = "False")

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
    fun `omdbMemoryCache automatically evicts expired entries and trims oldest entries when over max size`() {
        val clockMs = AtomicLong(1_000_000L)
        val repo = MetadataRepository(
            tmdbService = StubTmdbV3Service(),
            omdbService = noOpOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "" },
            omdbApiKeyProvider = { "" },
            nowProvider = { clockMs.get() }
        )

        // Populate 4 entries with ascending cachedAtMs timestamps and cap = 3
        for (i in 1..4) {
            val ts = clockMs.addAndGet(1_000L)
            repo.putOmdbMemoryCache(
                key = "tt000000$i",
                entity = OmdbCacheEntity(imdbId = "tt000000$i", imdbRating = "8.$i", cachedAtMs = ts),
                maxEntries = 3
            )
        }
        assertEquals(3, repo.omdbMemoryCacheSize())
        assertNull("Oldest entry should be trimmed when exceeding maxEntries", repo.getMemoryCachedOmdb("tt0000001"))
        assertNotNull(repo.getMemoryCachedOmdb("tt0000002"))
        assertNotNull(repo.getMemoryCachedOmdb("tt0000004"))

        // Advance past 7-day TTL + eviction interval and insert 1 fresh entry -> stale entries auto-evicted
        val expiredNow = clockMs.addAndGet(MetadataRepository.OMDB_TTL_MS + MetadataRepository.OMDB_MEMORY_EVICTION_INTERVAL_MS)
        repo.putOmdbMemoryCache(
            key = "tt9999999",
            entity = OmdbCacheEntity(imdbId = "tt9999999", imdbRating = "9.1", cachedAtMs = expiredNow),
            maxEntries = 10
        )
        assertEquals(1, repo.omdbMemoryCacheSize())
        assertNotNull(repo.getMemoryCachedOmdb("tt9999999"))
    }

    @Test
    fun `fetchEpisodeDetail preserves existing watch progress and milestone flags with single Room episode lookup`() = runBlocking {
        val showKey = "show/95396"
        val watchedAt = 1_735_000_000_000L
        db.watchProgressDao().upsertEpisode(
            EpisodeWatchProgressEntity(
                episodeKey = EpisodeWatchProgressEntity.buildKey(showKey, 1, 9),
                showMediaKey = showKey,
                showTmdbId = 95396,
                showImdbId = "tt11280740",
                seasonNumber = 1,
                episodeNumber = 9,
                title = "Old Title",
                overview = "Old overview",
                airDate = "2022-04-08",
                isAvailable = true,
                runtimeMinutes = 40,
                progress = 1.0f,
                isWatched = true,
                lastWatchedAtMs = watchedAt,
                updatedAtMs = watchedAt,
                isSeasonFinale = true
            )
        )

        val stubTmdb = object : StubTmdbV3Service() {
            override suspend fun getEpisodeDetails(
                tvId: Int,
                seasonNumber: Int,
                episodeNumber: Int,
                appendToResponse: String
            ): TmdbEpisodeDto = TmdbEpisodeDto(
                id = 345678,
                name = "The We We Are",
                overview = "The team executes the overtime contingency.",
                airDate = "2022-04-08",
                episodeNumber = episodeNumber,
                seasonNumber = seasonNumber,
                runtime = 40,
                voteAverage = 9.4,
                externalIds = TmdbExternalIdsDto(imdbId = "tt15400104")
            )
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val watchProgressRepo = WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = UserPreferencesDataStore(context)
        )
        val metadataRepo = MetadataRepository(
            tmdbService = stubTmdb,
            omdbService = noOpOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_valid_tmdb_key_12345" },
            omdbApiKeyProvider = { "" }
        )

        val detail = metadataRepo.fetchEpisodeDetail(
            showMediaKey = showKey,
            showTmdbId = 95396,
            showTitle = "Severance",
            showImdbId = "tt11280740",
            seasonNumber = 1,
            episodeNumber = 9,
            watchProgressRepo = watchProgressRepo
        )

        assertEquals("The We We Are", detail.title)
        assertTrue(detail.isWatched)
        assertEquals(100, detail.percentComplete)
        assertTrue(detail.isSeasonFinale)
        assertTrue(detail.lastWatchedDate.isNotBlank())

        // Verify Room entity persisted refreshed title while retaining watched state & season finale tag
        val stored = watchProgressRepo.getEpisode(showKey, 1, 9)
        assertNotNull(stored)
        assertEquals("The We We Are", stored!!.title)
        assertTrue(stored.isWatched)
        assertTrue(stored.isSeasonFinale)
    }

    @Test
    fun `fetchComingSoon and fetchInTheatresNow parallelize enrichment with bounded concurrency and preserve order`() = runBlocking {
        val activeCalls = AtomicInteger(0)
        val peakConcurrency = AtomicInteger(0)

        fun recordConcurrency(block: () -> Unit) {
            val current = activeCalls.incrementAndGet()
            peakConcurrency.updateAndGet { prev -> maxOf(prev, current) }
            block()
        }

        val movieDtos = (1..10).map { idx ->
            TmdbSearchItemDto(
                id = 700 + idx,
                title = "Feature $idx",
                releaseDate = "2027-02-${(10 + idx).toString().padStart(2, '0')}",
                voteAverage = 7.5,
                voteCount = 120
            )
        }

        val stubTmdb = object : StubTmdbV3Service() {
            override suspend fun getUpcomingMovies(region: String, page: Int): TmdbSearchResponseDto =
                TmdbSearchResponseDto(results = movieDtos)

            override suspend fun getNowPlayingMovies(region: String, page: Int): TmdbSearchResponseDto =
                TmdbSearchResponseDto(results = movieDtos)

            override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto {
                recordConcurrency {}
                try {
                    delay(40L)
                    return TmdbMovieDetailDto(
                        id = movieId,
                        title = "Feature ${movieId - 700}",
                        releaseDate = "2027-02-${(10 + (movieId - 700)).toString().padStart(2, '0')}",
                        runtime = 115,
                        externalIds = TmdbExternalIdsDto(imdbId = "tt000$movieId")
                    )
                } finally {
                    activeCalls.decrementAndGet()
                }
            }

            override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
                TmdbTvDetailDto(id = tvId, name = "Show $tvId")
        }

        val repo = MetadataRepository(
            tmdbService = stubTmdb,
            omdbService = noOpOmdb,
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao(),
            tmdbApiKeyProvider = { "test_valid_tmdb_key_12345" },
            omdbApiKeyProvider = { "" }
        )

        val comingSoon = repo.fetchComingSoon(
            mediaType = "movie",
            todayIso = "2026-12-29",
            limit = 10
        )
        assertEquals(10, comingSoon.size)
        assertEquals("Feature 1", comingSoon.first().card.title)
        assertEquals("Feature 10", comingSoon.last().card.title)
        assertTrue(
            "Expected parallel enrichment (>1 concurrent), observed peak=${peakConcurrency.get()}",
            peakConcurrency.get() > 1
        )
        assertTrue(
            "Expected bounded concurrency <= ${MetadataRepository.DISCOVER_ENRICHMENT_CONCURRENCY}, observed peak=${peakConcurrency.get()}",
            peakConcurrency.get() <= MetadataRepository.DISCOVER_ENRICHMENT_CONCURRENCY
        )

        peakConcurrency.set(0)
        val inTheatres = repo.fetchInTheatresNow(
            todayIso = "2026-12-29",
            limit = 8
        )
        assertEquals(8, inTheatres.size)
        assertEquals("Feature 1", inTheatres.first().card.title)
        assertEquals("Feature 8", inTheatres.last().card.title)
        assertTrue(
            "Expected parallel In Theatres enrichment (>1 concurrent), observed peak=${peakConcurrency.get()}",
            peakConcurrency.get() > 1
        )
        assertTrue(
            "Expected bounded concurrency <= ${MetadataRepository.DISCOVER_ENRICHMENT_CONCURRENCY}, observed peak=${peakConcurrency.get()}",
            peakConcurrency.get() <= MetadataRepository.DISCOVER_ENRICHMENT_CONCURRENCY
        )
    }
}
