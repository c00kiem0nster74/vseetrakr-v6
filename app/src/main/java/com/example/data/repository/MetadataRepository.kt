package com.example.data.repository

import android.util.Log
import com.example.BuildConfig
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.OmdbCacheDao
import com.example.data.local.OmdbCacheEntity
import com.example.data.local.TmdbPosterCacheDao
import com.example.data.local.TmdbPosterCacheEntity
import com.example.data.remote.MetadataApiFactory
import com.example.data.remote.OmdbResponseDto
import com.example.data.remote.OmdbRetrofitService
import com.example.data.remote.TmdbDebugLogger
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonCreditDto
import com.example.data.remote.TmdbReviewItemDto
import com.example.data.remote.TmdbSearchItemDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TmdbVideosResponseDto
import com.example.ember.EmberCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Immutable UI model for the Nabo-style Top IMDb Header Bar on selection/title screens.
 */
data class ImdbHeaderBarUiModel(
    val imdbId: String = "",
    val imdbRating: String = "", // e.g., "8.7"
    val imdbVotes: String = "", // e.g., "1.4M" or "245,120"
    val metascore: String = "", // e.g., "84"
    val rottenTomatoes: String = "", // e.g., "94%"
    val tmdbRating: String = "", // e.g., "8.4"
    val year: String = "",
    val contentRating: String = "", // e.g., "TV-MA", "PG-13"
    val runtime: String = "", // e.g., "52 min"
    val fromCache: Boolean = false,
    val mpaaReason: String = "", // e.g., "Rated R for intense sequences of violence, pervasive language..."
    val tvContentDescriptors: List<String> = emptyList(), // e.g., ["AL", "GV", "SC"]
    val mainCast: List<EpisodeCastMember> = emptyList(),
    val guestStars: List<EpisodeCastMember> = emptyList(),
    val trailerKey: String = "",
    val reviews: List<UserReviewItem> = emptyList(),
    val releaseDateFormatted: String = "",
    val runtimeMinutes: Int = 0,
    val originatingService: String = "",
    val usStreamingServices: List<String> = emptyList(),
    val showStatus: String = "",
    val expectedReturnDateIso: String = ""
) {
    val hasAnyScore: Boolean
        get() = imdbRating.isNotBlank() || rottenTomatoes.isNotBlank() || metascore.isNotBlank() || tmdbRating.isNotBlank()
}

data class EpisodeCastMember(
    val id: Int,
    val name: String,
    val character: String,
    val profileUrl: String?,
    val isGuestStar: Boolean = false,
    val job: String = "",
    val department: String = "",
    val isCrew: Boolean = false,
    val order: Int = Int.MAX_VALUE
) {
    val roleLabel: String
        get() = when {
            character.isNotBlank() -> character
            job.isNotBlank() -> job
            department.isNotBlank() -> department
            isGuestStar -> "Guest Star"
            isCrew -> "Crew"
            else -> "Cast"
        }
}

data class UserReviewItem(
    val id: String,
    val author: String,
    val rating: String,
    val content: String,
    val createdAt: String,
    val avatarUrl: String? = null,
    val fiveStarScore: String = "",
    val fullContent: String = content
)

/**
 * Single filmography title credit displayed on the Cast / Crew IMDb Profile Screen.
 */
data class PersonFilmographyCredit(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "show"
    val title: String,
    val year: Int? = null,
    val roleOrJob: String = "",
    val department: String = "",
    val posterUrl: String? = null,
    val rating: Double = 0.0,
    val overview: String = "",
    val isCrew: Boolean = false
) {
    val isShow: Boolean get() = mediaType == "show" || mediaType == "tv"

    fun toEmberCard(): EmberCard {
        val kind = if (isShow) "show" else "movie"
        return EmberCard(
            key = "$kind/$tmdbId",
            type = kind,
            title = title,
            year = year,
            poster = posterUrl,
            imdb = rating.takeIf { it > 0.0 }
        )
    }
}

/**
 * Pure helper computing age from TMDB ISO `YYYY-MM-DD` birthday / deathday fields.
 */
object PersonAgeCalculator {
    fun computeAge(
        birthdayIso: String?,
        deathdayIso: String? = null,
        today: java.time.LocalDate = java.time.LocalDate.now()
    ): Int? {
        val birth = parseIsoDate(birthdayIso) ?: return null
        val end = parseIsoDate(deathdayIso) ?: today
        if (end.isBefore(birth)) return null
        val years = java.time.Period.between(birth, end).years
        return years.takeIf { it in 0..150 }
    }

    private fun parseIsoDate(raw: String?): java.time.LocalDate? {
        val clean = raw?.trim()?.take(10) ?: return null
        if (clean.length < 10) return null
        return runCatching { java.time.LocalDate.parse(clean) }.getOrNull()
    }
}

/**
 * Immutable UI model for the Cast / Crew TMDB Profile & Filmography Screen (with optional IMDb external link).
 */
data class CastCrewProfileUiModel(
    val personId: Int = 0,
    val imdbId: String = "",
    val name: String = "",
    val knownForDepartment: String = "",
    val profileUrl: String? = null,
    val biography: String = "",
    val birthday: String = "",
    val deathday: String = "",
    val age: Int? = null,
    val isDeceased: Boolean = false,
    val placeOfBirth: String = "",
    val filmography: List<PersonFilmographyCredit> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
) {
    val imdbProfileUrl: String?
        get() = imdbId.trim()
            .takeIf { it.startsWith("nm", ignoreCase = true) && it.length >= 4 }
            ?.let { "https://www.imdb.com/name/$it/" }

    val tmdbProfileUrl: String?
        get() = personId.takeIf { it > 0 }?.let { "https://www.themoviedb.org/person/$it" }
}

/**
 * Result of a paginated curated TMDB supplement pass, exposing exact [nextPage] and [hasMore]
 * so Load More hides cleanly once TMDB reaches `page >= total_pages` or yields an empty/duplicate page.
 */
data class CuratedTmdbPageResult(
    val items: List<CuratedDiscoverItem>,
    val nextPage: Int,
    val hasMore: Boolean
)

/**
 * Immutable UI model for the Individual Episode Detail Screen/Overlay.
 */
data class EpisodeDetailUiModel(
    val showMediaKey: String,
    val showTmdbId: Int,
    val showTitle: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeCode: String, // e.g. "S01E04"
    val title: String,
    val overview: String,
    val stillUrl: String?,
    val originalAirDate: String,
    val rawAirDate: String?,
    val runtimeMinutes: Int,
    val tmdbRating: String,
    val imdbRating: String,
    val imdbVotes: String,
    val metascore: String,
    val rottenTomatoes: String,
    val episodeImdbId: String,
    val cast: List<EpisodeCastMember>,
    val guestStars: List<EpisodeCastMember>,
    val reviews: List<UserReviewItem>,
    val lastWatchedDate: String,
    val percentComplete: Int,
    val progressFraction: Float,
    val isWatched: Boolean,
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false,
    val isLoading: Boolean = false,
    val crew: List<EpisodeCastMember> = emptyList(),
    val rottenTomatoesConsensus: String = "",
    val awards: String = "",
    val director: String = "",
    val writer: String = "",
    val contentRating: String = "",
    val tvContentDescriptors: List<String> = emptyList(),
    val trailerKey: String = "",
    val hasPreviousEpisode: Boolean = false,
    val hasNextEpisode: Boolean = false,
    val previousEpisodeCode: String = "",
    val nextEpisodeCode: String = ""
)

data class ResolvedTmdbMatch(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "show"
    val title: String,
    val year: Int,
    val posterUrl: String?,
    val backdropUrl: String?,
    val rating: Double,
    val imdbId: String = ""
)

/**
 * Enriched metadata for the permanent Top ~25% Nabo-style Home Hero Banner.
 */
data class HeroMetadataEnrichment(
    val yearDisplay: String = "",
    val contentRating: String = "",
    val imdbRating: String = "",
    val overview: String = "",
    val runtimeMinutes: Int = 0,
    val runtimeText: String = "",
    val originalAirDateIso: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val totalEpisodesHint: Int = 0,
    val episodeSeasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val episodeName: String = "",
    val episodeOverview: String = "",
    val episodeRuntimeMinutes: Int = 0,
    val episodeAirDateIso: String = "",
    val originatingService: String = "",
    val usStreamingServices: List<String> = emptyList(),
    val showStatus: String = "",
    val expectedReturnDateIso: String = "",
    val genres: List<String> = emptyList(),
    val airedSeasonsCount: Int = 0,
    val releaseStatus: String = "",
    val rottenTomatoes: String = "",
    val metascore: String = ""
)

data class TmdbCalendarWeekResult(
    val entries: List<com.example.model.CalendarEntry> = emptyList(),
    val serviceInfoByKey: Map<String, com.example.ember.CachedCardServiceInfo> = emptyMap()
)

data class ResolvedPosterResult(
    val posterUrl: String,
    val backdropUrl: String? = null,
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val imdbId: String = "",
    val fromCache: Boolean = false
)

/**
 * Lightweight cached snapshot for on-demand D-pad focus preview hydration on both
 * the Calendar screen and Detail-Shows episode rows (billing-ordered Main Cast, crew excluded).
 */
data class PreviewMetadataSnapshot(
    val mainCast: List<EpisodeCastMember> = emptyList(),
    val overview: String = "",
    val posterUrl: String? = null,
    val runtimeMinutes: Int = 0,
    val voteAverage: Double = 0.0,
    val originatingService: String = "",
    val usStreamingServices: List<String> = emptyList(),
    val showStatus: String = "",
    val firstAirYear: Int? = null,
    val lastAirYear: Int? = null,
    val airedSeasonsCount: Int = 0
)

class MetadataRepository(
    private val tmdbService: TmdbV3Service = MetadataApiFactory.createTmdbService(),
    private val omdbService: OmdbRetrofitService = MetadataApiFactory.createOmdbService(),
    private val omdbCacheDao: OmdbCacheDao,
    private val posterCacheDao: TmdbPosterCacheDao? = null,
    private val tmdbApiKeyProvider: () -> String = { BuildConfig.TMDB_API_KEY },
    private val omdbApiKeyProvider: () -> String = { BuildConfig.OMDB_API_KEY },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val TAG = "MetadataRepository"
        val OMDB_TTL_MS: Long = TimeUnit.DAYS.toMillis(7)
        const val OMDB_MEMORY_CACHE_MAX_SIZE = 500
        val OMDB_MEMORY_EVICTION_INTERVAL_MS: Long = TimeUnit.MINUTES.toMillis(10)
        val DISCOVER_CACHE_TTL_MS: Long = TimeUnit.MINUTES.toMillis(10)
        val PERSON_PROFILE_CACHE_TTL_MS: Long = TimeUnit.MINUTES.toMillis(30)
        val CALENDAR_WEEK_CACHE_TTL_MS: Long = TimeUnit.MINUTES.toMillis(10)
        val ENGLISH_AUDIO_CACHE_TTL_MS: Long = TimeUnit.HOURS.toMillis(6)
        const val ENGLISH_AUDIO_CONCURRENCY = 5
        const val DISCOVER_ENRICHMENT_CONCURRENCY = 6

        fun hasEnglishSpokenLanguage(movie: TmdbMovieDetailDto): Boolean =
            movie.spokenLanguages.any { it.iso6391.equals("en", ignoreCase = true) }

        fun hasEnglishTvLanguage(tv: TmdbTvDetailDto): Boolean =
            tv.languages.any { it.equals("en", ignoreCase = true) }
        const val HALLMARK_MEDIA_COMPANY_ID = "53015"
        const val HALLMARK_NETWORK_IDS = "384|1685|2280"
        const val HALLMARK_COMPANY_IDS = "53015|4056|6438|3958|150621"
        const val POPULAR_MIN_RATING = 6.5
        const val POPULAR_MIN_VOTE_COUNT = 20
        const val NEWLY_AVAILABLE_WINDOW_DAYS = 14
        const val POPULAR_WINDOW_MONTHS = 3
        const val COMING_SOON_TV_MONTHS = 3
        const val COMING_SOON_MOVIE_MONTHS = 6
        const val DEFAULT_DISCOVER_LIMIT = 50
        const val DEFAULT_SEASONAL_LIMIT = 50
        const val RECOMMENDED_DISCOVER_LIMIT = 50
        const val MAX_RECOMMENDED_LIMIT = 50
        const val CURATED_LOAD_MORE_CHUNK = 30
        const val INITIAL_ACTIVE_SEASON_HYDRATION_LIMIT = 6

        /**
         * Orders TV season numbers so the currently active/visible season, the adjacent next season,
         * and the latest regular season are hydrated first within [maxSeasons].
         */
        fun orderSeasonsForBoundedHydration(
            seasonNumbers: List<Int>,
            prioritySeasonNumber: Int? = null,
            latestMainSeasonNumber: Int? = null,
            maxSeasons: Int = INITIAL_ACTIVE_SEASON_HYDRATION_LIMIT
        ): List<Int> {
            val distinct = seasonNumbers.distinct()
            if (distinct.isEmpty() || maxSeasons <= 0) return emptyList()
            val ordered = LinkedHashSet<Int>()
            val availableSet = distinct.toSet()
            if (prioritySeasonNumber != null && prioritySeasonNumber in availableSet) {
                ordered.add(prioritySeasonNumber)
                if ((prioritySeasonNumber + 1) in availableSet) {
                    ordered.add(prioritySeasonNumber + 1)
                }
                if (prioritySeasonNumber > 1 && (prioritySeasonNumber - 1) in availableSet) {
                    ordered.add(prioritySeasonNumber - 1)
                }
            }
            val latest = latestMainSeasonNumber
                ?: distinct.filter { it > 0 }.maxOrNull()
            if (latest != null && latest in availableSet) {
                ordered.add(latest)
            }
            // Add remaining regular seasons in ascending order, then specials (season 0) last
            distinct.filter { it > 0 }.sorted().forEach { ordered.add(it) }
            distinct.filter { it <= 0 }.sorted().forEach { ordered.add(it) }
            return ordered.take(maxSeasons)
        }

        fun resolveExpectedReturnDateIso(
            tv: TmdbTvDetailDto,
            todayIso: String = WatchProgressRepository.todayIsoDate()
        ): String {
            if (ShowStatusFormatter.isEndedOrCanceled(tv.status)) return ""
            val cleanToday = todayIso.trim().take(10)
            val nextEpDate = WatchProgressRepository.normalizeValidIsoDate(tv.nextEpisodeToAir?.airDate)
            if (nextEpDate != null && nextEpDate >= cleanToday) {
                return nextEpDate
            }
            val nextSeasonDate = tv.seasons
                .filter { it.seasonNumber > 0 }
                .mapNotNull { WatchProgressRepository.normalizeValidIsoDate(it.airDate) }
                .filter { it >= cleanToday }
                .minOrNull()
            return nextSeasonDate.orEmpty()
        }

        fun addDaysIso(baseIso: String, days: Int): String {
            val cal = parseIsoToCalendar(baseIso) ?: Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, days)
            return formatCalendarIso(cal)
        }

        fun addMonthsIso(baseIso: String, months: Int): String {
            val cal = parseIsoToCalendar(baseIso) ?: Calendar.getInstance()
            cal.add(Calendar.MONTH, months)
            return formatCalendarIso(cal)
        }

        private fun parseIsoToCalendar(iso: String): Calendar? {
            val clean = iso.trim().take(10)
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            val date = runCatching { sdf.parse(clean) }.getOrNull() ?: return null
            return Calendar.getInstance().apply { time = date }
        }

        private fun formatCalendarIso(cal: Calendar): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

        fun extractYoutubeTrailerKey(videos: TmdbVideosResponseDto?): String? {
            val results = videos?.results.orEmpty()
                .filter { it.site.equals("YouTube", ignoreCase = true) && it.key.isNotBlank() }
            if (results.isEmpty()) return null
            return results.firstOrNull { it.type.equals("Trailer", true) && it.official }?.key
                ?: results.firstOrNull { it.type.equals("Trailer", true) }?.key
                ?: results.firstOrNull { it.type.equals("Teaser", true) && it.official }?.key
                ?: results.firstOrNull { it.type.equals("Teaser", true) }?.key
                ?: results.first().key
        }

        /**
         * Evaluates whether a TV show is fully watched (`isFullyWatched = true`) from persisted
         * episode rows and/or season watched markers. Delegates to the canonical available/aired
         * episode rule (`airDate != null && !airDate.isAfter(today)`).
         */
        fun isShowFullyWatched(
            episodes: List<EpisodeWatchProgressEntity>,
            watchedSeasonNumbers: Set<Int> = emptySet(),
            availableSeasonNumbers: Set<Int> = emptySet(),
            today: java.time.LocalDate = java.time.LocalDate.now()
        ): Boolean = WatchProgressRepository.isShowFullyWatched(
            episodes = episodes,
            watchedSeasonNumbers = watchedSeasonNumbers,
            availableSeasonNumbers = availableSeasonNumbers,
            today = today
        )

        /**
         * Evaluates whether a TV show is fully watched from TMDB metadata seeds + watched episode
         * `(season, episode)` pairs or watched season numbers, counting only currently aired and
         * available episodes (`airDate != null && !airDate.isAfter(today)`).
         */
        fun isShowFullyWatchedFromMetadata(
            episodeSeeds: List<EpisodeMetadataSeed>,
            watchedEpisodePairs: Set<Pair<Int, Int>>,
            watchedSeasonNumbers: Set<Int> = emptySet(),
            availableSeasonNumbers: Set<Int> = emptySet(),
            today: java.time.LocalDate = java.time.LocalDate.now()
        ): Boolean {
            val todayIso = today.toString()
            val airedSeeds = episodeSeeds.filter {
                WatchProgressRepository.isAiredAndAvailable(it.airDate, it.isAvailable, todayIso)
            }
            val mainSeeds = airedSeeds.filter { it.seasonNumber >= 1 }
            val effectiveSeeds = mainSeeds.ifEmpty { airedSeeds }

            if (effectiveSeeds.isNotEmpty()) {
                if (effectiveSeeds.all { (it.seasonNumber to it.episodeNumber) in watchedEpisodePairs }) {
                    return true
                }
                val bySeason = effectiveSeeds.groupBy { it.seasonNumber }
                if (bySeason.isNotEmpty() && bySeason.all { (seasonNum, eps) ->
                        seasonNum in watchedSeasonNumbers ||
                            eps.all { (it.seasonNumber to it.episodeNumber) in watchedEpisodePairs }
                    }
                ) {
                    return true
                }
            }

            val mainTargetSeasons = availableSeasonNumbers.filter { it >= 1 }.toSet()
            val targetSeasons = mainTargetSeasons.ifEmpty { availableSeasonNumbers }
            return targetSeasons.isNotEmpty() && targetSeasons.all { it in watchedSeasonNumbers }
        }

        fun cleanOmdbField(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return if (trimmed.isBlank() || trimmed.equals("N/A", ignoreCase = true)) "" else trimmed
        }

        fun extractRottenTomatoes(dto: OmdbResponseDto): String {
            val entry = dto.ratings.firstOrNull {
                it.source.contains("Rotten Tomatoes", ignoreCase = true)
            }
            return cleanOmdbField(entry?.value)
        }

        fun formatRatingOneDecimal(value: Double?): String {
            if (value == null || value <= 0.0 || value.isNaN()) return ""
            return String.format(Locale.US, "%.1f", value)
        }

        /**
         * Parses a runtime string in any common format (`"1 hr 42 min"`, `"1h 42m"`, `"102 min"`,
         * `"01:42"`, `"95"`) into total minutes, returning `0` when missing or invalid.
         */
        fun parseRuntimeMinutes(raw: String?): Int {
            val cleaned = cleanOmdbField(raw)
            if (cleaned.isBlank()) return 0
            val hrMinMatch = Regex("(\\d+)\\s*(?:hr|hrs|h)\\s*(\\d+)\\s*(?:min|mins|m)?", RegexOption.IGNORE_CASE)
                .find(cleaned)
            if (hrMinMatch != null) {
                val h = hrMinMatch.groupValues[1].toIntOrNull() ?: 0
                val m = hrMinMatch.groupValues[2].toIntOrNull() ?: 0
                return (h * 60 + m).coerceAtLeast(0)
            }
            val hrOnlyMatch = Regex("^(\\d+)\\s*(?:hr|hrs|h)$", RegexOption.IGNORE_CASE).find(cleaned)
            if (hrOnlyMatch != null) {
                val h = hrOnlyMatch.groupValues[1].toIntOrNull() ?: 0
                return (h * 60).coerceAtLeast(0)
            }
            val colonMatch = Regex("^(\\d+):(\\d{2})$").find(cleaned)
            if (colonMatch != null) {
                val h = colonMatch.groupValues[1].toIntOrNull() ?: 0
                val m = colonMatch.groupValues[2].toIntOrNull() ?: 0
                return (h * 60 + m).coerceAtLeast(0)
            }
            return Regex("(\\d+)").find(cleaned)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        }

        /**
         * Formats runtime consistently as `# hr ## min` (e.g. `1 hr 42 min`, `0 hr 59 min`,
         * `2 hr 05 min`), returning `"N/A"` when missing or `<= 0` (or `"0 hr 00 min"` when
         * [allowZero] is true for elapsed playback positions).
         */
        fun formatRuntimeHrMin(
            minutes: Int,
            fallbackRaw: String = "",
            allowZero: Boolean = false
        ): String {
            val resolvedMinutes = when {
                minutes > 0 -> minutes
                minutes == 0 && allowZero && fallbackRaw.isBlank() -> 0
                else -> parseRuntimeMinutes(fallbackRaw)
            }
            if (resolvedMinutes <= 0) {
                return if (allowZero) "0 hr 00 min" else "N/A"
            }
            val h = resolvedMinutes / 60
            val m = resolvedMinutes % 60
            return String.format(Locale.US, "%d hr %02d min", h, m)
        }

        fun formatRuntimeCompact(minutes: Int, fallbackRaw: String = ""): String {
            val resolvedMinutes = if (minutes > 0) minutes else parseRuntimeMinutes(fallbackRaw)
            if (resolvedMinutes <= 0) return ""
            val h = resolvedMinutes / 60
            val m = resolvedMinutes % 60
            return String.format(Locale.US, "%d hr %02d min", h, m)
        }

        /**
         * Formats movie/show runtime strictly as `# hr ## min` with a guaranteed `"N/A"` fallback
         * whenever runtime is missing or `<= 0` in both TMDB and Trakt/OMDb.
         */
        fun formatMovieRuntimeStrict(minutes: Int, fallbackRaw: String = ""): String =
            formatRuntimeHrMin(minutes = minutes, fallbackRaw = fallbackRaw, allowZero = false)

        fun formatTvYearRange(firstAirDate: String?, lastAirDate: String?, status: String?): String {
            val start = firstAirDate?.trim()?.take(4)?.takeIf { it.length == 4 }.orEmpty()
            if (start.isBlank()) return ""
            val end = lastAirDate?.trim()?.take(4)?.takeIf { it.length == 4 }.orEmpty()
            val ended = status.equals("Ended", ignoreCase = true) || status.equals("Canceled", ignoreCase = true)
            return when {
                end.isNotBlank() && end != start -> "$start–$end"
                !ended && !status.isNullOrBlank() -> "$start–Present"
                else -> start
            }
        }
        /**
         * Resolves a standard TMDB poster URL at `w342`, automatically falling back to
         * [fallbackBackdropPath] (sized `w342`) when [posterPath] is missing or null.
         */
        fun resolvePosterWithFallback(posterPath: String?, fallbackBackdropPath: String? = null): String? =
            EmberCard.resolvePosterUrl(posterPath, width = 342)
                ?: EmberCard.resolvePosterUrl(fallbackBackdropPath, width = 342)

        /**
         * Resolves a TMDB backdrop / still URL at `w780`, automatically falling back to
         * [fallbackPosterPath] (sized `w780`) when [backdropPath] is missing or null.
         */
        fun resolveBackdropWithFallback(backdropPath: String?, fallbackPosterPath: String? = null): String? =
            EmberCard.resolvePosterUrl(backdropPath, width = 780)
                ?: EmberCard.resolvePosterUrl(fallbackPosterPath, width = 780)

        /**
         * Unified repository CAM filter for curated Discover / Seasonal / Hallmark items.
         */
        fun filterCuratedItems(
            items: List<CuratedDiscoverItem>,
            hideCamVideos: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
        ): List<CuratedDiscoverItem> = CamVideoDetector.filterItems(items, hideCamVideos) { it.isCam }
    }

    /**
     * Thread-safe 7-day L1 in-memory cache for OMDb responses (Rotten Tomatoes %, Metascore, IMDb
     * votes/rating), sitting in front of Room's 7-day `omdb_cache` table to prevent rate-limit throttling.
     */
    private data class TimedCacheEntry<T>(
        val value: T,
        val cachedAtMs: Long
    )

    private val omdbMemoryCache = ConcurrentHashMap<String, OmdbCacheEntity>()
    private val lastOmdbEvictionMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val newlyAvailableCache = ConcurrentHashMap<String, TimedCacheEntry<List<CuratedDiscoverItem>>>()
    private val personProfileCache = ConcurrentHashMap<Int, TimedCacheEntry<CastCrewProfileUiModel>>()
    private val tmdbCalendarWeekCache = ConcurrentHashMap<String, TimedCacheEntry<TmdbCalendarWeekResult>>()
    private val englishAudioCache = ConcurrentHashMap<String, TimedCacheEntry<Boolean>>()
    private val englishAudioSemaphore = Semaphore(ENGLISH_AUDIO_CONCURRENCY)

    private fun isTmdbConfigured(): Boolean = MetadataApiFactory.isKeyConfigured(tmdbApiKeyProvider())
    private fun isOmdbConfigured(): Boolean = MetadataApiFactory.isKeyConfigured(omdbApiKeyProvider())

    private fun englishAudioCacheKey(isShow: Boolean, tmdbId: Int): String =
        "${if (isShow) "tv" else "movie"}:$tmdbId"

    internal fun seedEnglishAudioCache(isShow: Boolean, tmdbId: Int, hasEnglish: Boolean) {
        if (tmdbId <= 0) return
        englishAudioCache[englishAudioCacheKey(isShow, tmdbId)] = TimedCacheEntry(hasEnglish, nowProvider())
    }

    fun clearEnglishAudioCache() {
        englishAudioCache.clear()
    }

    private fun isCancellationOrCanceledIo(throwable: Throwable, stillActive: Boolean): Boolean {
        if (!stillActive || throwable is CancellationException) return true
        var current: Throwable? = throwable
        while (current != null) {
            if (current is CancellationException) return true
            if (current is IOException) {
                val msg = current.message.orEmpty()
                if (msg.contains("Canceled", ignoreCase = true) || msg.contains("Cancelled", ignoreCase = true)) {
                    return true
                }
            }
            current = current.cause
        }
        return false
    }

    /**
     * Hardcoded, non-configurable global English audio check backed by TMDB detail metadata:
     * - Movies require `"en"` in `spoken_languages` (`iso_639_1`).
     * - TV shows require `"en"` in `languages`.
     *
     * Uses a TTL in-memory cache and bounded concurrency ([Semaphore]), while never caching
     * [CancellationException], `IOException: Canceled`, or transient network errors.
     */
    suspend fun hasEnglishAudio(isShow: Boolean, tmdbId: Int): Boolean {
        if (tmdbId <= 0 || !isTmdbConfigured()) return true
        val cacheKey = englishAudioCacheKey(isShow, tmdbId)
        val now = nowProvider()
        englishAudioCache[cacheKey]?.let { entry ->
            if ((now - entry.cachedAtMs) < ENGLISH_AUDIO_CACHE_TTL_MS) {
                return entry.value
            }
            englishAudioCache.remove(cacheKey, entry)
        }

        return withContext(Dispatchers.IO) {
            englishAudioSemaphore.withPermit {
                val innerNow = nowProvider()
                englishAudioCache[cacheKey]?.let { entry ->
                    if ((innerNow - entry.cachedAtMs) < ENGLISH_AUDIO_CACHE_TTL_MS) {
                        return@withPermit entry.value
                    }
                    englishAudioCache.remove(cacheKey, entry)
                }

                try {
                    val hasEnglish = if (isShow) {
                        val tv = tmdbService.getTvDetails(tvId = tmdbId, appendToResponse = "")
                        hasEnglishTvLanguage(tv)
                    } else {
                        val movie = tmdbService.getMovieDetails(movieId = tmdbId, appendToResponse = "")
                        hasEnglishSpokenLanguage(movie)
                    }
                    englishAudioCache[cacheKey] = TimedCacheEntry(hasEnglish, nowProvider())
                    hasEnglish
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    if (isCancellationOrCanceledIo(t, isActive)) {
                        TmdbDebugLogger.logDebug(
                            "EnglishAudio[$cacheKey] canceled (${t.javaClass.simpleName}: ${t.message}); not cached"
                        )
                        true
                    } else {
                        TmdbDebugLogger.logWarn(
                            "EnglishAudio[$cacheKey] detail lookup failed (${t.javaClass.simpleName}: ${t.message}); failing open without caching"
                        )
                        true
                    }
                }
            }
        }
    }

    /**
     * Enforces the global English audio filter across any batch of items while logging
     * `TMDB_DEBUG` kept/dropped counts and preserving fallback retention when filtering would
     * otherwise empty a non-empty list.
     */
    suspend fun <T> filterEnglishAudio(
        items: List<T>,
        caller: String,
        isShowSelector: (T) -> Boolean,
        tmdbIdSelector: (T) -> Int
    ): List<T> {
        if (items.isEmpty()) return items
        if (!isTmdbConfigured()) return items

        val uniqueTargets = items
            .map { isShowSelector(it) to tmdbIdSelector(it) }
            .filter { it.second > 0 }
            .distinct()

        if (uniqueTargets.isEmpty()) return items

        val evaluationMap = coroutineScope {
            uniqueTargets.map { target ->
                async {
                    target to hasEnglishAudio(isShow = target.first, tmdbId = target.second)
                }
            }.awaitAll().toMap()
        }

        val filtered = items.filter { item ->
            val tmdbId = tmdbIdSelector(item)
            if (tmdbId <= 0) true
            else evaluationMap[isShowSelector(item) to tmdbId] != false
        }
        val keptCount = filtered.size
        val droppedCount = items.size - keptCount
        val retainedFallback = items.isNotEmpty() && filtered.isEmpty()

        TmdbDebugLogger.logEnglishAudioFilter(
            caller = caller,
            totalCount = items.size,
            keptCount = keptCount,
            droppedCount = droppedCount,
            retainedFallback = retainedFallback
        )
        return if (retainedFallback) items else filtered
    }

    suspend fun filterEnglishAudioItems(
        items: List<CuratedDiscoverItem>,
        caller: String
    ): List<CuratedDiscoverItem> = filterEnglishAudio(
        items = items,
        caller = caller,
        isShowSelector = { it.card.isShow },
        tmdbIdSelector = { it.card.tmdbId }
    )

    suspend fun filterEnglishAudioCards(
        cards: List<EmberCard>,
        caller: String
    ): List<EmberCard> = filterEnglishAudio(
        items = cards,
        caller = caller,
        isShowSelector = { it.isShow },
        tmdbIdSelector = { it.tmdbId }
    )

    suspend fun filterEnglishAudioCalendarEntries(
        entries: List<com.example.model.CalendarEntry>,
        caller: String
    ): List<com.example.model.CalendarEntry> = filterEnglishAudio(
        items = entries,
        caller = caller,
        isShowSelector = { it.mediaType == com.example.model.MediaType.SHOW },
        tmdbIdSelector = { it.tmdbId }
    )

    fun getMemoryCachedOmdb(imdbId: String): OmdbCacheEntity? {
        val cleanKey = imdbId.trim()
        if (cleanKey.isBlank()) return null
        val entry = omdbMemoryCache[cleanKey] ?: return null
        if ((nowProvider() - entry.cachedAtMs) < OMDB_TTL_MS) {
            return entry
        }
        omdbMemoryCache.remove(cleanKey, entry)
        return null
    }

    fun evictExpiredOmdbMemoryCache() {
        val now = nowProvider()
        omdbMemoryCache.entries.removeIf { (_, entry) -> (now - entry.cachedAtMs) >= OMDB_TTL_MS }
    }

    internal fun trimOmdbMemoryCache(maxEntries: Int = OMDB_MEMORY_CACHE_MAX_SIZE) {
        val cap = maxEntries.coerceAtLeast(1)
        evictExpiredOmdbMemoryCache()
        val excess = omdbMemoryCache.size - cap
        if (excess > 0) {
            omdbMemoryCache.entries
                .sortedBy { it.value.cachedAtMs }
                .take(excess)
                .forEach { (key, value) -> omdbMemoryCache.remove(key, value) }
        }
    }

    internal fun putOmdbMemoryCache(
        key: String,
        entity: OmdbCacheEntity,
        maxEntries: Int = OMDB_MEMORY_CACHE_MAX_SIZE
    ) {
        omdbMemoryCache[key] = entity
        val now = nowProvider()
        val lastEviction = lastOmdbEvictionMs.get()
        if (omdbMemoryCache.size > maxEntries) {
            lastOmdbEvictionMs.set(now)
            trimOmdbMemoryCache(maxEntries)
        } else if ((now - lastEviction) >= OMDB_MEMORY_EVICTION_INTERVAL_MS &&
            lastOmdbEvictionMs.compareAndSet(lastEviction, now)
        ) {
            evictExpiredOmdbMemoryCache()
        }
    }

    internal fun omdbMemoryCacheSize(): Int = omdbMemoryCache.size

    fun clearOmdbMemoryCache() {
        omdbMemoryCache.clear()
        lastOmdbEvictionMs.set(0L)
    }

    /**
     * Fetches OMDb data by IMDb ID (or series IMDb ID + season/episode), backed by a 7-day
     * L1 in-memory cache and 7-day L2 Room cache to protect against OMDb rate-limit throttling.
     */
    suspend fun getOrFetchOmdb(
        cacheKeyImdbId: String,
        seriesImdbIdForEpisode: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null
    ): Pair<OmdbCacheEntity?, Boolean> = withContext(Dispatchers.IO) {
        val cleanKey = cacheKeyImdbId.trim()
        if (cleanKey.isBlank()) return@withContext null to false

        val now = nowProvider()
        // 1. Fast L1 7-day in-memory cache check
        getMemoryCachedOmdb(cleanKey)?.let { memCached ->
            return@withContext memCached to true
        }

        // 2. Durable L2 7-day Room cache check
        val cached = runCatching { omdbCacheDao.getByImdbId(cleanKey) }.getOrNull()
        if (cached != null && (now - cached.cachedAtMs) < OMDB_TTL_MS) {
            putOmdbMemoryCache(cleanKey, cached)
            return@withContext cached to true
        }

        val apiKey = omdbApiKeyProvider().trim()
        if (!isOmdbConfigured()) {
            return@withContext cached to (cached != null)
        }

        val response = runCatching {
            if (!seriesImdbIdForEpisode.isNullOrBlank() && seasonNumber != null && episodeNumber != null && !cleanKey.startsWith("tt", true)) {
                omdbService.getEpisodeBySeriesImdbId(
                    seriesImdbId = seriesImdbIdForEpisode.trim(),
                    season = seasonNumber,
                    episode = episodeNumber,
                    apiKey = apiKey
                )
            } else {
                omdbService.getByImdbId(imdbId = cleanKey, apiKey = apiKey)
            }
        }.getOrNull()

        if (response != null && response.response.equals("True", ignoreCase = true)) {
            val entity = OmdbCacheEntity(
                imdbId = cleanKey,
                imdbRating = cleanOmdbField(response.imdbRating),
                imdbVotes = cleanOmdbField(response.imdbVotes),
                metascore = cleanOmdbField(response.metascore),
                rottenTomatoes = extractRottenTomatoes(response),
                rated = cleanOmdbField(response.rated),
                runtime = cleanOmdbField(response.runtime),
                year = cleanOmdbField(response.year),
                plot = cleanOmdbField(response.plot),
                cachedAtMs = now
            )
            putOmdbMemoryCache(cleanKey, entity)
            runCatching { omdbCacheDao.upsert(entity) }
            // Also cache under actual episode imdbID if returned
            val returnedImdbId = cleanOmdbField(response.imdbId)
            if (returnedImdbId.startsWith("tt", true) && returnedImdbId != cleanKey) {
                val aliasEntity = entity.copy(imdbId = returnedImdbId)
                putOmdbMemoryCache(returnedImdbId, aliasEntity)
                runCatching { omdbCacheDao.upsert(aliasEntity) }
            }
            return@withContext entity to false
        }
        cached to (cached != null)
    }

    private fun extractUsStreamingProviders(
        wrapper: com.example.data.remote.TmdbWatchProvidersWrapperDto?
    ): List<String> {
        val us = wrapper?.results?.get("US") ?: wrapper?.results?.get("us") ?: return emptyList()
        val ordered = (us.flatrate + us.free + us.ads)
            .sortedBy { it.displayPriority }
            .map { it.providerName.trim() }
            .filter { com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
            .flatMap { raw ->
                val lower = raw.lowercase(Locale.US)
                val primary = com.example.ember.StreamingServiceCatalog.canonicalize(raw)
                buildList {
                    if (primary.isNotBlank()) add(primary)
                    if (lower.contains("paramount") && lower.contains("showtime")) {
                        add("Paramount+")
                        add("Showtime")
                    }
                    if (lower.contains("fx on hulu")) {
                        add("FX")
                        add("Hulu")
                    }
                }
            }
            .filter { it.isNotBlank() && com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
            .distinctBy { it.lowercase(Locale.US) }
        return ordered
    }

    private fun resolveServiceAndProviderInfo(
        networkNames: List<String>,
        watchProviders: com.example.data.remote.TmdbWatchProvidersWrapperDto?
    ): Pair<String, List<String>> {
        val usProviders = extractUsStreamingProviders(watchProviders)
        val cleanNetworks = networkNames
            .map { it.trim() }
            .filter { it.isNotBlank() && com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
        val originating = com.example.ember.StreamingServiceCatalog.resolveOriginatingService(
            services = usProviders,
            networks = cleanNetworks
        )
        val combinedUs = (cleanNetworks + usProviders)
            .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
            .filter { it.isNotBlank() && com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
            .distinctBy { it.lowercase(Locale.US) }
        return originating to combinedUs
    }

    /**
     * Lightweight on-demand TMDB hydration for Calendar preview panel: fetches billing-ordered
     * Main Cast (excluding crew), synopsis, originating streaming service, and US availability.
     */
    suspend fun fetchPreviewCastAndSynopsis(
        tmdbId: Int,
        isShow: Boolean
    ): PreviewMetadataSnapshot? = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || tmdbId <= 0) return@withContext null
        if (isShow) {
            val dto = runCatching {
                tmdbService.getTvDetails(tvId = tmdbId, appendToResponse = "credits,watch/providers")
            }.getOrNull() ?: return@withContext null
            val cast = extractOrderedMainCast(dto.credits?.cast.orEmpty(), limit = 12)
            val networkNames = dto.networks.map { it.name }.filter { it.isNotBlank() }
            val (originating, combinedUs) = resolveServiceAndProviderInfo(
                networkNames = networkNames,
                watchProviders = dto.watchProviders
            )
            val airedSeasons = ShowStatusFormatter.countAiredSeasons(dto.seasons)
                .takeIf { it > 0 }
                ?: dto.seasons.count { it.seasonNumber > 0 && it.episodeCount > 0 }
            PreviewMetadataSnapshot(
                mainCast = cast,
                overview = dto.overview.trim(),
                posterUrl = EmberCard.resolvePosterUrl(dto.posterPath, width = 342),
                runtimeMinutes = dto.episodeRunTime.firstOrNull { it > 0 } ?: 0,
                voteAverage = dto.voteAverage ?: 0.0,
                originatingService = originating,
                usStreamingServices = combinedUs,
                showStatus = dto.status?.trim().orEmpty(),
                firstAirYear = dto.firstAirDate?.take(4)?.toIntOrNull(),
                lastAirYear = dto.lastAirDate?.take(4)?.toIntOrNull(),
                airedSeasonsCount = airedSeasons
            )
        } else {
            val dto = runCatching {
                tmdbService.getMovieDetails(movieId = tmdbId, appendToResponse = "credits,watch/providers")
            }.getOrNull() ?: return@withContext null
            val cast = extractOrderedMainCast(dto.credits?.cast.orEmpty(), limit = 12)
            val (originating, usServices) = resolveServiceAndProviderInfo(
                networkNames = emptyList(),
                watchProviders = dto.watchProviders
            )
            PreviewMetadataSnapshot(
                mainCast = cast,
                overview = dto.overview.trim(),
                posterUrl = EmberCard.resolvePosterUrl(dto.posterPath, width = 342),
                runtimeMinutes = dto.runtime ?: 0,
                voteAverage = dto.voteAverage ?: 0.0,
                originatingService = originating,
                usStreamingServices = usServices,
                firstAirYear = dto.releaseDate?.take(4)?.toIntOrNull()
            )
        }
    }

    /**
     * Lightweight on-demand TMDB episode hydration for Detail-Shows & Calendar episode focus:
     * fetches episode synopsis, rating, runtime, and billing-ordered episode cast (crew excluded).
     */
    suspend fun fetchEpisodePreviewSnapshot(
        showTmdbId: Int,
        seasonNumber: Int,
        episodeNumber: Int
    ): PreviewMetadataSnapshot? = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || showTmdbId <= 0 || seasonNumber < 0 || episodeNumber <= 0) {
            return@withContext null
        }
        val dto = runCatching {
            tmdbService.getEpisodeDetails(
                tvId = showTmdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                appendToResponse = "credits"
            )
        }.getOrNull() ?: return@withContext null

        val epMainCast = extractOrderedMainCast(dto.credits?.cast.orEmpty(), limit = 10)
        val guestCast = if (epMainCast.isEmpty()) {
            extractOrderedGuestStars(
                dto.credits?.guestStars?.takeIf { it.isNotEmpty() } ?: dto.guestStars.orEmpty(),
                limit = 8
            )
        } else {
            emptyList()
        }
        PreviewMetadataSnapshot(
            mainCast = (epMainCast + guestCast).distinctBy { "${it.id}_${it.name}" },
            overview = dto.overview.trim(),
            posterUrl = EmberCard.resolvePosterUrl(dto.stillPath, width = 500),
            runtimeMinutes = dto.runtime ?: 0,
            voteAverage = dto.voteAverage ?: 0.0
        )
    }

    /**
     * Builds the Nabo-style Top IMDb Header Bar UI model for a movie or show.
     */
    suspend fun fetchImdbHeaderBar(
        tmdbId: Int,
        isShow: Boolean,
        fallbackImdbId: String = "",
        fallbackYear: String = "",
        fallbackContentRating: String = "",
        fallbackRuntimeMinutes: Int = 0,
        fallbackTmdbRating: Double = 0.0
    ): ImdbHeaderBarUiModel = withContext(Dispatchers.IO) {
        var resolvedImdbId = fallbackImdbId.trim()
        var resolvedYear = fallbackYear.trim()
        var resolvedContentRating = fallbackContentRating.trim()
        var resolvedRuntime = if (fallbackRuntimeMinutes > 0) formatRuntimeHrMin(fallbackRuntimeMinutes) else ""
        var resolvedRuntimeMinutes = fallbackRuntimeMinutes.coerceAtLeast(0)
        var resolvedTmdbRating = formatRatingOneDecimal(fallbackTmdbRating)
        var resolvedMpaaReason = ""
        var resolvedTvDescriptors = emptyList<String>()
        var resolvedMainCast = emptyList<EpisodeCastMember>()
        var resolvedGuestStars = emptyList<EpisodeCastMember>()
        var resolvedTrailerKey = ""
        var resolvedReviews = emptyList<UserReviewItem>()
        var resolvedReleaseDate = ""
        var resolvedOriginatingService = ""
        var resolvedUsServices = emptyList<String>()
        var resolvedShowStatus = ""
        var resolvedExpectedReturnDateIso = ""

        if (isTmdbConfigured() && tmdbId > 0) {
            if (isShow) {
                runCatching { tmdbService.getTvDetails(tmdbId) }.getOrNull()?.let { tv ->
                    resolvedImdbId = tv.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) } ?: resolvedImdbId
                    if (resolvedYear.isBlank()) resolvedYear = tv.firstAirDate?.take(4).orEmpty()
                    resolvedReleaseDate = WatchProgressRepository.formatIsoAirDate(tv.firstAirDate)
                    resolvedShowStatus = tv.status?.trim().orEmpty()
                    resolvedExpectedReturnDateIso = resolveExpectedReturnDateIso(tv)
                    val usEntry = tv.contentRatings?.results
                        ?.firstOrNull { it.iso31661.equals("US", true) }
                    val usRating = usEntry?.rating?.trim().orEmpty()
                    if (usRating.isNotBlank()) resolvedContentRating = usRating
                    resolvedTvDescriptors = com.example.ember.ui.TvContentDescriptor.parseDescriptors(
                        rawCodes = usEntry?.descriptors.orEmpty(),
                        ratingString = usRating
                    ).map { it.code }
                    val rtMin = tv.episodeRunTime.firstOrNull { it > 0 } ?: 0
                    if (rtMin > 0) {
                        resolvedRuntimeMinutes = rtMin
                        if (resolvedRuntime.isBlank()) resolvedRuntime = formatRuntimeHrMin(rtMin)
                    }
                    if ((tv.voteAverage ?: 0.0) > 0.0) resolvedTmdbRating = formatRatingOneDecimal(tv.voteAverage)
                    resolvedMainCast = extractOrderedMainCast(tv.credits?.cast.orEmpty())
                    resolvedGuestStars = extractOrderedGuestStars(tv.credits?.guestStars.orEmpty())
                    resolvedTrailerKey = extractYoutubeTrailerKey(tv.videos).orEmpty()
                    resolvedReviews = tv.reviews?.results.orEmpty()
                        .filter { it.content.isNotBlank() }
                        .take(12)
                        .map { mapReview(it) }
                    val networkNames = tv.networks.map { it.name }.filter { it.isNotBlank() }
                    val (originating, combinedUs) = resolveServiceAndProviderInfo(
                        networkNames = networkNames,
                        watchProviders = tv.watchProviders
                    )
                    resolvedOriginatingService = originating
                    resolvedUsServices = combinedUs
                }
            } else {
                runCatching { tmdbService.getMovieDetails(tmdbId) }.getOrNull()?.let { movie ->
                    resolvedImdbId = movie.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                        ?: movie.imdbId?.takeIf { it.startsWith("tt", true) }
                        ?: resolvedImdbId
                    if (resolvedYear.isBlank()) resolvedYear = movie.releaseDate?.take(4).orEmpty()
                    resolvedReleaseDate = WatchProgressRepository.formatIsoAirDate(movie.releaseDate)
                    val usEntries = movie.releaseDates?.results
                        ?.firstOrNull { it.iso31661.equals("US", true) }
                        ?.releaseDates.orEmpty()
                    val usCertEntry = usEntries.firstOrNull { !it.certification.isNullOrBlank() }
                    val usCert = usCertEntry?.certification?.trim().orEmpty()
                    if (usCert.isNotBlank()) resolvedContentRating = usCert
                    val advisoryNote = usEntries
                        .mapNotNull { it.note?.takeIf { n -> n.isNotBlank() } }
                        .firstNotNullOfOrNull { note ->
                            com.example.ember.ui.MpaaAdvisoryFormatter.formatReason(usCert, note).takeIf { it.isNotBlank() }
                        }.orEmpty()
                    if (advisoryNote.isNotBlank()) resolvedMpaaReason = advisoryNote
                    val rtMin = movie.runtime ?: 0
                    if (rtMin > 0) {
                        resolvedRuntimeMinutes = rtMin
                        resolvedRuntime = formatRuntimeHrMin(rtMin)
                    }
                    if ((movie.voteAverage ?: 0.0) > 0.0) resolvedTmdbRating = formatRatingOneDecimal(movie.voteAverage)
                    resolvedMainCast = extractOrderedMainCast(movie.credits?.cast.orEmpty())
                    resolvedGuestStars = extractOrderedGuestStars(movie.credits?.guestStars.orEmpty())
                    resolvedTrailerKey = extractYoutubeTrailerKey(movie.videos).orEmpty()
                    resolvedReviews = movie.reviews?.results.orEmpty()
                        .filter { it.content.isNotBlank() }
                        .take(12)
                        .map { mapReview(it) }
                    val (originating, usProviders) = resolveServiceAndProviderInfo(
                        networkNames = emptyList(),
                        watchProviders = movie.watchProviders
                    )
                    resolvedOriginatingService = originating
                    resolvedUsServices = usProviders
                }
            }
        }

        val (omdb, fromCache) = if (resolvedImdbId.startsWith("tt", true)) {
            getOrFetchOmdb(cacheKeyImdbId = resolvedImdbId)
        } else {
            null to false
        }

        val finalContentRating = omdb?.rated?.ifBlank { resolvedContentRating } ?: resolvedContentRating
        val finalDescriptors = if (isShow) {
            if (resolvedTvDescriptors.isNotEmpty()) resolvedTvDescriptors
            else com.example.ember.ui.TvContentDescriptor.parseDescriptors(
                advisoryText = resolvedMpaaReason,
                ratingString = finalContentRating
            ).map { it.code }
        } else {
            emptyList()
        }
        val finalRuntimeText = omdb?.runtime?.ifBlank { resolvedRuntime } ?: resolvedRuntime
        val parsedOmdbRuntimeMin = Regex("(\\d+)").find(finalRuntimeText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val finalRuntimeMinutes = if (resolvedRuntimeMinutes > 0) resolvedRuntimeMinutes else parsedOmdbRuntimeMin

        ImdbHeaderBarUiModel(
            imdbId = resolvedImdbId,
            imdbRating = omdb?.imdbRating.orEmpty(),
            imdbVotes = omdb?.imdbVotes.orEmpty(),
            metascore = omdb?.metascore.orEmpty(),
            rottenTomatoes = omdb?.rottenTomatoes.orEmpty(),
            tmdbRating = resolvedTmdbRating,
            year = omdb?.year?.ifBlank { resolvedYear } ?: resolvedYear,
            contentRating = finalContentRating,
            runtime = finalRuntimeText,
            fromCache = fromCache,
            mpaaReason = resolvedMpaaReason,
            tvContentDescriptors = finalDescriptors,
            mainCast = resolvedMainCast,
            guestStars = resolvedGuestStars,
            trailerKey = resolvedTrailerKey,
            reviews = resolvedReviews,
            releaseDateFormatted = resolvedReleaseDate,
            runtimeMinutes = finalRuntimeMinutes,
            originatingService = resolvedOriginatingService,
            usStreamingServices = resolvedUsServices,
            showStatus = resolvedShowStatus,
            expectedReturnDateIso = resolvedExpectedReturnDateIso
        )
    }

    /**
     * Fetches a season's episode list from TMDB (including Season 0 specials) and persists
     * air_date & availability into Room via WatchProgressRepository.
     */
    suspend fun fetchAndSyncSeasonEpisodes(
        showMediaKey: String,
        tmdbId: Int,
        seasonNumber: Int,
        showImdbId: String = "",
        watchProgressRepo: WatchProgressRepository,
        preWatchedKeys: Set<Pair<Int, Int>> = emptySet(),
        showStatus: String? = null,
        lastMainSeasonNumber: Int = 0,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<EpisodeMetadataSeed> = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || tmdbId <= 0 || seasonNumber < 0) return@withContext emptyList()
        val dto = runCatching { tmdbService.getSeasonDetails(tmdbId, seasonNumber) }
            .onFailure { Log.w(TAG, "Season fetch failed for $tmdbId S$seasonNumber: ${it.message}") }
            .getOrNull() ?: return@withContext emptyList()

        val totalEpisodesInSeason = dto.episodes.maxOfOrNull { it.episodeNumber } ?: dto.episodes.size
        val seeds = dto.episodes.map { ep ->
            val cleanAirDate = ep.airDate?.takeIf { it.isNotBlank() && !it.equals("null", true) }
            val milestones = EpisodeMilestoneTagger.computeFlags(
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                totalEpisodesInSeason = totalEpisodesInSeason,
                showStatus = showStatus,
                lastMainSeasonNumber = lastMainSeasonNumber
            )
            EpisodeMetadataSeed(
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                title = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                overview = ep.overview,
                airDate = cleanAirDate,
                isAvailable = WatchProgressRepository.isAiredAndAvailable(
                    airDate = cleanAirDate,
                    isAvailable = true,
                    todayIso = todayIso
                ),
                runtimeMinutes = ep.runtime ?: 0,
                stillUrl = resolveBackdropWithFallback(ep.stillPath),
                voteAverage = ep.voteAverage ?: 0.0,
                isSeasonPremiere = milestones.isSeasonPremiere,
                isSeriesPremiere = milestones.isSeriesPremiere,
                isSeasonFinale = milestones.isSeasonFinale,
                isSeriesFinale = milestones.isSeriesFinale
            )
        }
        watchProgressRepo.syncShowEpisodesMetadata(
            showMediaKey = showMediaKey,
            showTmdbId = tmdbId,
            showImdbId = showImdbId,
            episodes = seeds,
            preWatchedKeys = preWatchedKeys
        )
        seeds
    }

    /**
     * Fetches all seasons (including Season 0 specials) for a TV show so unwatched aired episode
     * counts, premiere/finale flags, and show progress percentages are accurate across the entire series.
     */
    suspend fun syncAllShowSeasons(
        showMediaKey: String,
        tmdbId: Int,
        watchProgressRepo: WatchProgressRepository,
        preWatchedKeys: Set<Pair<Int, Int>> = emptySet(),
        maxSeasonsToFetch: Int = 25,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        prioritySeasonNumber: Int? = null
    ): String = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || tmdbId <= 0) return@withContext ""
        val tv = runCatching { tmdbService.getTvDetails(tmdbId) }.getOrNull() ?: return@withContext ""
        val imdbId = tv.externalIds?.imdbId.orEmpty()
        val eligibleSeasons = tv.seasons
            .filter { it.episodeCount > 0 }
        val lastMainSeasonNumber = eligibleSeasons
            .filter { it.seasonNumber > 0 }
            .maxOfOrNull { it.seasonNumber } ?: 0
        val prioritizedOrder = orderSeasonsForBoundedHydration(
            seasonNumbers = eligibleSeasons.map { it.seasonNumber },
            prioritySeasonNumber = prioritySeasonNumber,
            latestMainSeasonNumber = lastMainSeasonNumber,
            maxSeasons = maxSeasonsToFetch
        )
        val seasonsByNumber = eligibleSeasons.associateBy { it.seasonNumber }
        val seasonsToSync = prioritizedOrder.mapNotNull { seasonsByNumber[it] }

        val seasonSyncSemaphore = Semaphore(3)
        coroutineScope {
            seasonsToSync.map { season ->
                async {
                    if (!isActive) return@async
                    seasonSyncSemaphore.withPermit {
                        if (!isActive) return@withPermit
                        fetchAndSyncSeasonEpisodes(
                            showMediaKey = showMediaKey,
                            tmdbId = tmdbId,
                            seasonNumber = season.seasonNumber,
                            showImdbId = imdbId,
                            watchProgressRepo = watchProgressRepo,
                            preWatchedKeys = preWatchedKeys,
                            showStatus = tv.status,
                            lastMainSeasonNumber = lastMainSeasonNumber,
                            todayIso = todayIso
                        )
                    }
                }
            }.awaitAll()
        }
        imdbId
    }

    /**
     * Hydrates a single selected/visible season on demand when the user navigates to a season
     * outside the initial bounded hydration wave.
     */
    suspend fun syncSingleShowSeason(
        showMediaKey: String,
        tmdbId: Int,
        seasonNumber: Int,
        watchProgressRepo: WatchProgressRepository,
        preWatchedKeys: Set<Pair<Int, Int>> = emptySet(),
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ) = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || tmdbId <= 0 || seasonNumber < 0) return@withContext
        val tv = runCatching { tmdbService.getTvDetails(tmdbId) }.getOrNull()
        val imdbId = tv?.externalIds?.imdbId.orEmpty()
        val lastMainSeasonNumber = tv?.seasons
            ?.filter { it.seasonNumber > 0 && it.episodeCount > 0 }
            ?.maxOfOrNull { it.seasonNumber } ?: seasonNumber
        fetchAndSyncSeasonEpisodes(
            showMediaKey = showMediaKey,
            tmdbId = tmdbId,
            seasonNumber = seasonNumber,
            showImdbId = imdbId,
            watchProgressRepo = watchProgressRepo,
            preWatchedKeys = preWatchedKeys,
            showStatus = tv?.status,
            lastMainSeasonNumber = lastMainSeasonNumber,
            todayIso = todayIso
        )
    }

    /**
     * Fetches full Individual Episode Details on demand:
     * - TMDB episode description, air_date, runtime, still_path, vote_average, cast & guest_stars, external_ids
     * - TMDB show reviews (where available)
     * - On-demand OMDb IMDb rating cached 7 days in Room (protecting daily OMDb quota)
     * - Combined with Room watch state (lastWatchedDate, completion %, watched/unwatched)
     */
    suspend fun fetchEpisodeDetail(
        showMediaKey: String,
        showTmdbId: Int,
        showTitle: String,
        showImdbId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        watchProgressRepo: WatchProgressRepository,
        fallbackTitle: String = "",
        fallbackOverview: String = "",
        fallbackAirDate: String? = null,
        fallbackStillUrl: String? = null,
        fallbackRuntime: Int = 0
    ): EpisodeDetailUiModel = withContext(Dispatchers.IO) {
        val epDto = if (isTmdbConfigured() && showTmdbId > 0) {
            runCatching {
                tmdbService.getEpisodeDetails(showTmdbId, seasonNumber, episodeNumber)
            }.onFailure {
                Log.w(TAG, "Episode detail failed for $showTmdbId S${seasonNumber}E${episodeNumber}: ${it.message}")
            }.getOrNull()
        } else {
            null
        }

        val reviewsDto = if (isTmdbConfigured() && showTmdbId > 0) {
            runCatching { tmdbService.getTvReviews(showTmdbId, page = 1) }.getOrNull()
        } else {
            null
        }

        val epImdbId = epDto?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }.orEmpty()
        val omdbCacheKey = when {
            epImdbId.isNotBlank() -> epImdbId
            showImdbId.startsWith("tt", true) -> "${showImdbId}_s${seasonNumber}_e${episodeNumber}"
            else -> ""
        }
        val (omdbEntity, _) = if (omdbCacheKey.isNotBlank()) {
            getOrFetchOmdb(
                cacheKeyImdbId = omdbCacheKey,
                seriesImdbIdForEpisode = showImdbId.takeIf { it.startsWith("tt", true) },
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber
            )
        } else {
            null to false
        }

        val castList = extractOrderedMainCast(epDto?.credits?.cast.orEmpty(), limit = 16)
        val guestList = extractOrderedGuestStars(
            epDto?.credits?.guestStars?.takeIf { it.isNotEmpty() } ?: epDto?.guestStars.orEmpty(),
            limit = 16
        )
        val crewPriority = listOf("Director", "Writer", "Teleplay", "Story", "Creator", "Executive Producer", "Showrunner", "Producer")
        val crewList = epDto?.credits?.crew.orEmpty()
            .filter { it.name.isNotBlank() }
            .sortedBy { c ->
                val idx = crewPriority.indexOfFirst { it.equals(c.job, ignoreCase = true) }
                if (idx >= 0) idx else 100
            }
            .distinctBy { "${it.id}_${it.name}_${it.job}" }
            .take(12)
            .map { mapCredit(it, isGuest = false, isCrew = true) }

        val showOmdbFallback = if (omdbEntity?.rottenTomatoes.isNullOrBlank() && showImdbId.startsWith("tt", true)) {
            runCatching { omdbCacheDao.getByImdbId(showImdbId.trim()) }.getOrNull()
        } else null
        val resolvedRt = omdbEntity?.rottenTomatoes?.ifBlank { showOmdbFallback?.rottenTomatoes.orEmpty() }
            ?: showOmdbFallback?.rottenTomatoes.orEmpty()
        val resolvedDirector = crewList.filter { it.job.equals("Director", ignoreCase = true) }
            .joinToString(", ") { it.name }
        val resolvedWriter = crewList.filter {
            it.job.equals("Writer", ignoreCase = true) ||
                it.job.equals("Teleplay", ignoreCase = true) ||
                it.job.equals("Story", ignoreCase = true)
        }.joinToString(", ") { it.name }

        val reviews = reviewsDto?.results.orEmpty()
            .filter { it.content.isNotBlank() }
            .take(8)
            .map { mapReview(it) }

        val rawAir = epDto?.airDate?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: fallbackAirDate
        val still = epDto?.stillPath?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { "${MetadataApiFactory.TMDB_IMG_W780}$it" }
            ?: fallbackStillUrl
        val epTitle = epDto?.name?.takeIf { it.isNotBlank() }
            ?: fallbackTitle.ifBlank { "Episode $episodeNumber" }
        val epOverview = epDto?.overview?.takeIf { it.isNotBlank() }
            ?: omdbEntity?.plot?.takeIf { it.isNotBlank() }
            ?: fallbackOverview
        val runtimeMin = epDto?.runtime?.takeIf { it > 0 } ?: fallbackRuntime

        val existingEpEntity = runCatching {
            watchProgressRepo.getEpisode(showMediaKey, seasonNumber, episodeNumber)
        }.getOrNull()
        val baseMilestones = EpisodeMilestoneTagger.computeFlags(
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            totalEpisodesInSeason = 0
        )

        // Persist refreshed episode metadata to Room (preserving watch state & premiere/finale tags)
        watchProgressRepo.syncShowEpisodesMetadata(
            showMediaKey = showMediaKey,
            showTmdbId = showTmdbId,
            showImdbId = showImdbId,
            episodes = listOf(
                EpisodeMetadataSeed(
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    title = epTitle,
                    overview = epOverview,
                    airDate = rawAir,
                    isAvailable = WatchProgressRepository.isAiredAndAvailable(rawAir, isAvailable = true),
                    runtimeMinutes = runtimeMin,
                    stillUrl = still,
                    voteAverage = epDto?.voteAverage ?: 0.0,
                    isSeasonPremiere = existingEpEntity?.isSeasonPremiere == true || baseMilestones.isSeasonPremiere,
                    isSeriesPremiere = existingEpEntity?.isSeriesPremiere == true || baseMilestones.isSeriesPremiere,
                    isSeasonFinale = existingEpEntity?.isSeasonFinale == true,
                    isSeriesFinale = existingEpEntity?.isSeriesFinale == true
                )
            )
        )

        // Reuse the pre-read row directly: syncShowEpisodesMetadata with default preWatchedKeys
        // strictly preserves isWatched, progress, lastWatchedAtMs, and milestone flags.
        val epProgressEntity = existingEpEntity

        val progressFraction = when {
            epProgressEntity == null -> 0f
            epProgressEntity.isWatched -> 1f
            else -> epProgressEntity.progress.coerceIn(0f, 1f)
        }
        val pct = (progressFraction * 100f).roundToInt().coerceIn(0, 100)
        val isWatched = epProgressEntity?.isWatched == true

        EpisodeDetailUiModel(
            showMediaKey = showMediaKey,
            showTmdbId = showTmdbId,
            showTitle = showTitle,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeCode = WatchProgressRepository.formatEpisodeCode(seasonNumber, episodeNumber),
            title = epTitle,
            overview = epOverview,
            stillUrl = still,
            originalAirDate = WatchProgressRepository.formatIsoAirDate(rawAir),
            rawAirDate = rawAir,
            runtimeMinutes = runtimeMin,
            tmdbRating = formatRatingOneDecimal(epDto?.voteAverage),
            imdbRating = omdbEntity?.imdbRating?.ifBlank { showOmdbFallback?.imdbRating.orEmpty() }.orEmpty(),
            imdbVotes = omdbEntity?.imdbVotes?.ifBlank { showOmdbFallback?.imdbVotes.orEmpty() }.orEmpty(),
            metascore = omdbEntity?.metascore?.ifBlank { showOmdbFallback?.metascore.orEmpty() }.orEmpty(),
            rottenTomatoes = resolvedRt,
            episodeImdbId = epImdbId,
            cast = castList,
            guestStars = guestList,
            reviews = reviews,
            lastWatchedDate = WatchProgressRepository.formatEpochDate(epProgressEntity?.lastWatchedAtMs),
            percentComplete = pct,
            progressFraction = progressFraction,
            isWatched = isWatched,
            isSeasonPremiere = epProgressEntity?.isSeasonPremiere == true || baseMilestones.isSeasonPremiere,
            isSeriesPremiere = epProgressEntity?.isSeriesPremiere == true || baseMilestones.isSeriesPremiere,
            isSeasonFinale = epProgressEntity?.isSeasonFinale == true,
            isSeriesFinale = epProgressEntity?.isSeriesFinale == true,
            isLoading = false,
            crew = crewList,
            rottenTomatoesConsensus = when {
                resolvedRt.isNotBlank() -> {
                    val pctNum = resolvedRt.filter { it.isDigit() }.toIntOrNull() ?: 0
                    if (pctNum >= 60) "Certified Fresh / Positive critic reception ($resolvedRt Tomatometer)"
                    else if (pctNum > 0) "Mixed critic reception ($resolvedRt Tomatometer)"
                    else ""
                }
                else -> ""
            },
            director = resolvedDirector,
            writer = resolvedWriter
        )
    }

    suspend fun getCachedPosterUrl(
        tmdbId: Int,
        mediaType: String,
        imdbId: String = ""
    ): String? = withContext(Dispatchers.IO) {
        val dao = posterCacheDao ?: return@withContext null
        val normalizedType = TmdbPosterCacheEntity.normalizeMediaType(mediaType)
        val byTmdb = if (tmdbId > 0) {
            runCatching { dao.getByTmdbIdAndType(tmdbId, normalizedType) }.getOrNull()
        } else null
        val hit = byTmdb ?: imdbId.trim().takeIf { it.startsWith("tt", true) }?.let { cleanImdb ->
            runCatching { dao.getByImdbId(cleanImdb) }.getOrNull()
        }
        EmberCard.resolvePosterUrl(hit?.posterUrl, width = 342)
    }

    suspend fun cachePoster(
        tmdbId: Int,
        mediaType: String,
        imdbId: String = "",
        posterUrl: String?,
        backdropUrl: String? = null
    ) = withContext(Dispatchers.IO) {
        val dao = posterCacheDao ?: return@withContext
        if (tmdbId <= 0) return@withContext
        val fullPoster = EmberCard.resolvePosterUrl(posterUrl, width = 342) ?: return@withContext
        val normalizedType = TmdbPosterCacheEntity.normalizeMediaType(mediaType)
        val fullBackdrop = EmberCard.resolvePosterUrl(backdropUrl, width = 780)
        runCatching {
            dao.upsert(
                TmdbPosterCacheEntity(
                    cacheKey = TmdbPosterCacheEntity.buildKey(tmdbId, normalizedType),
                    tmdbId = tmdbId,
                    mediaType = normalizedType,
                    imdbId = imdbId.trim(),
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    updatedAtMs = nowProvider()
                )
            )
        }
    }

    /**
     * Resolves a full `https://image.tmdb.org/t/p/w342/...` poster URL for any watchlist/rail item:
     * 1. Room `tmdb_poster_cache` lookup by `(tmdbId, mediaType)` or `imdbId`
     * 2. TMDB `/tv/{tmdbId}` or `/movie/{tmdbId}` lookup when `tmdbId > 0`
     * 3. TMDB `/find/{imdb_id}?external_source=imdb_id` lookup when `imdbId` starts with `tt`
     * 4. TMDB `title + year` search fallback
     * Successful resolutions are cached in Room by `(tmdbId, mediaType)`.
     */
    suspend fun resolveAndCachePoster(
        tmdbId: Int,
        isShow: Boolean,
        imdbId: String = "",
        title: String = "",
        year: Int? = null
    ): ResolvedPosterResult? = withContext(Dispatchers.IO) {
        val normalizedType = if (isShow) "show" else "movie"
        val cleanImdb = imdbId.trim()

        // 1. Room cache hit by (tmdbId, mediaType) or imdbId
        posterCacheDao?.let { dao ->
            val cached = when {
                tmdbId > 0 -> runCatching { dao.getByTmdbIdAndType(tmdbId, normalizedType) }.getOrNull()
                else -> null
            } ?: cleanImdb.takeIf { it.startsWith("tt", true) }?.let {
                runCatching { dao.getByImdbId(it) }.getOrNull()
            }
            val cachedUrl = EmberCard.resolvePosterUrl(cached?.posterUrl, width = 342)
            if (cached != null && !cachedUrl.isNullOrBlank()) {
                return@withContext ResolvedPosterResult(
                    posterUrl = cachedUrl,
                    backdropUrl = cached.backdropUrl,
                    tmdbId = cached.tmdbId,
                    mediaType = cached.mediaType,
                    imdbId = cached.imdbId.ifBlank { cleanImdb },
                    fromCache = true
                )
            }
        }

        if (!isTmdbConfigured()) return@withContext null

        // 2. Direct TMDB lookup by tmdbId (w342 posters with automatic backdrop fallback; w780 backdrops)
        if (tmdbId > 0) {
            if (isShow) {
                val tv = runCatching { tmdbService.getTvDetails(tmdbId, appendToResponse = "external_ids") }.getOrNull()
                val fullPoster = resolvePosterWithFallback(tv?.posterPath, tv?.backdropPath)
                if (!fullPoster.isNullOrBlank()) {
                    val resolvedImdb = tv?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) } ?: cleanImdb
                    val fullBackdrop = resolveBackdropWithFallback(tv?.backdropPath, tv?.posterPath)
                    cachePoster(tmdbId, "show", resolvedImdb, fullPoster, fullBackdrop)
                    return@withContext ResolvedPosterResult(
                        posterUrl = fullPoster,
                        backdropUrl = fullBackdrop,
                        tmdbId = tmdbId,
                        mediaType = "show",
                        imdbId = resolvedImdb,
                        fromCache = false
                    )
                }
            } else {
                val movie = runCatching { tmdbService.getMovieDetails(tmdbId, appendToResponse = "external_ids") }.getOrNull()
                val fullPoster = resolvePosterWithFallback(movie?.posterPath, movie?.backdropPath)
                if (!fullPoster.isNullOrBlank()) {
                    val resolvedImdb = movie?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                        ?: movie?.imdbId?.takeIf { it.startsWith("tt", true) }
                        ?: cleanImdb
                    val fullBackdrop = resolveBackdropWithFallback(movie?.backdropPath, movie?.posterPath)
                    cachePoster(tmdbId, "movie", resolvedImdb, fullPoster, fullBackdrop)
                    return@withContext ResolvedPosterResult(
                        posterUrl = fullPoster,
                        backdropUrl = fullBackdrop,
                        tmdbId = tmdbId,
                        mediaType = "movie",
                        imdbId = resolvedImdb,
                        fromCache = false
                    )
                }
            }
        }

        // 3. TMDB /find/{imdb_id}?external_source=imdb_id fallback
        if (cleanImdb.startsWith("tt", ignoreCase = true)) {
            val found = findByImdbId(cleanImdb)
            val fullPoster = EmberCard.resolvePosterUrl(found?.posterUrl, width = 342)
            if (found != null && !fullPoster.isNullOrBlank()) {
                val resolvedType = TmdbPosterCacheEntity.normalizeMediaType(found.mediaType)
                val fullBackdrop = EmberCard.resolvePosterUrl(found.backdropUrl, width = 780)
                if (found.tmdbId > 0) {
                    cachePoster(found.tmdbId, resolvedType, cleanImdb, fullPoster, fullBackdrop)
                }
                return@withContext ResolvedPosterResult(
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    tmdbId = found.tmdbId,
                    mediaType = resolvedType,
                    imdbId = cleanImdb,
                    fromCache = false
                )
            }
        }

        // 4. TMDB title + year search fallback
        if (title.isNotBlank()) {
            val searched = searchTmdbByTitleAndYear(
                title = title,
                year = year?.takeIf { it > 1900 },
                preferredMediaType = normalizedType
            )
            val fullPoster = EmberCard.resolvePosterUrl(searched?.posterUrl, width = 342)
            if (searched != null && !fullPoster.isNullOrBlank()) {
                val resolvedType = TmdbPosterCacheEntity.normalizeMediaType(searched.mediaType)
                val fullBackdrop = EmberCard.resolvePosterUrl(searched.backdropUrl, width = 780)
                if (searched.tmdbId > 0) {
                    cachePoster(searched.tmdbId, resolvedType, cleanImdb, fullPoster, fullBackdrop)
                }
                return@withContext ResolvedPosterResult(
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    tmdbId = searched.tmdbId,
                    mediaType = resolvedType,
                    imdbId = cleanImdb,
                    fromCache = false
                )
            }
        }

        null
    }

    suspend fun findByImdbId(imdbId: String): ResolvedTmdbMatch? = withContext(Dispatchers.IO) {
        val clean = imdbId.trim()
        if (!isTmdbConfigured() || !clean.startsWith("tt", ignoreCase = true)) return@withContext null
        val resp = runCatching { tmdbService.findByExternalId(clean) }.getOrNull() ?: return@withContext null
        val movie = resp.movieResults.firstOrNull()
        if (movie != null && movie.id > 0) {
            val fullPoster = resolvePosterWithFallback(movie.posterPath, movie.backdropPath)
            val fullBackdrop = resolveBackdropWithFallback(movie.backdropPath, movie.posterPath)
            if (!fullPoster.isNullOrBlank()) {
                cachePoster(movie.id, "movie", clean, fullPoster, fullBackdrop)
            }
            return@withContext ResolvedTmdbMatch(
                tmdbId = movie.id,
                mediaType = "movie",
                title = movie.title.orEmpty(),
                year = movie.releaseDate?.take(4)?.toIntOrNull() ?: 0,
                posterUrl = fullPoster,
                backdropUrl = fullBackdrop,
                rating = movie.voteAverage ?: 0.0,
                imdbId = clean
            )
        }
        val tv = resp.tvResults.firstOrNull()
        if (tv != null && tv.id > 0) {
            val fullPoster = resolvePosterWithFallback(tv.posterPath, tv.backdropPath)
            val fullBackdrop = resolveBackdropWithFallback(tv.backdropPath, tv.posterPath)
            if (!fullPoster.isNullOrBlank()) {
                cachePoster(tv.id, "show", clean, fullPoster, fullBackdrop)
            }
            return@withContext ResolvedTmdbMatch(
                tmdbId = tv.id,
                mediaType = "show",
                title = tv.name.orEmpty(),
                year = tv.firstAirDate?.take(4)?.toIntOrNull() ?: 0,
                posterUrl = fullPoster,
                backdropUrl = fullBackdrop,
                rating = tv.voteAverage ?: 0.0,
                imdbId = clean
            )
        }
        null
    }

    suspend fun searchTmdbByTitleAndYear(
        title: String,
        year: Int? = null,
        preferredMediaType: String? = null // "movie" | "show" | null
    ): ResolvedTmdbMatch? = withContext(Dispatchers.IO) {
        val cleaned = title.trim()
        if (!isTmdbConfigured() || cleaned.isBlank()) return@withContext null

        val tryTvFirst = preferredMediaType.equals("show", true) || preferredMediaType.equals("tv", true)
        val tryMovieFirst = preferredMediaType.equals("movie", true) || !tryTvFirst

        if (tryMovieFirst) {
            val movieHit = runCatching { tmdbService.searchMovie(cleaned, year = year?.takeIf { it > 1900 }) }
                .getOrNull()?.results?.firstOrNull()
                ?: if (year != null) {
                    runCatching { tmdbService.searchMovie(cleaned, year = null) }.getOrNull()?.results?.firstOrNull()
                } else null
            if (movieHit != null && movieHit.id > 0) {
                val fullPoster = resolvePosterWithFallback(movieHit.posterPath, movieHit.backdropPath)
                val fullBackdrop = resolveBackdropWithFallback(movieHit.backdropPath, movieHit.posterPath)
                if (!fullPoster.isNullOrBlank()) {
                    cachePoster(movieHit.id, "movie", "", fullPoster, fullBackdrop)
                }
                return@withContext ResolvedTmdbMatch(
                    tmdbId = movieHit.id,
                    mediaType = "movie",
                    title = movieHit.title?.ifBlank { cleaned } ?: cleaned,
                    year = movieHit.releaseDate?.take(4)?.toIntOrNull() ?: (year ?: 0),
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    rating = movieHit.voteAverage ?: 0.0
                )
            }
        }

        val tvHit = runCatching { tmdbService.searchTv(cleaned, firstAirDateYear = year?.takeIf { it > 1900 }) }
            .getOrNull()?.results?.firstOrNull()
            ?: if (year != null) {
                runCatching { tmdbService.searchTv(cleaned, firstAirDateYear = null) }.getOrNull()?.results?.firstOrNull()
            } else null
        if (tvHit != null && tvHit.id > 0) {
            val fullPoster = resolvePosterWithFallback(tvHit.posterPath, tvHit.backdropPath)
            val fullBackdrop = resolveBackdropWithFallback(tvHit.backdropPath, tvHit.posterPath)
            if (!fullPoster.isNullOrBlank()) {
                cachePoster(tvHit.id, "show", "", fullPoster, fullBackdrop)
            }
            return@withContext ResolvedTmdbMatch(
                tmdbId = tvHit.id,
                mediaType = "show",
                title = tvHit.name?.ifBlank { cleaned } ?: cleaned,
                year = tvHit.firstAirDate?.take(4)?.toIntOrNull() ?: (year ?: 0),
                posterUrl = fullPoster,
                backdropUrl = fullBackdrop,
                rating = tvHit.voteAverage ?: 0.0
            )
        }

        if (!tryMovieFirst) {
            val movieHit = runCatching { tmdbService.searchMovie(cleaned, year = year?.takeIf { it > 1900 }) }
                .getOrNull()?.results?.firstOrNull()
            if (movieHit != null && movieHit.id > 0) {
                val fullPoster = resolvePosterWithFallback(movieHit.posterPath, movieHit.backdropPath)
                val fullBackdrop = resolveBackdropWithFallback(movieHit.backdropPath, movieHit.posterPath)
                if (!fullPoster.isNullOrBlank()) {
                    cachePoster(movieHit.id, "movie", "", fullPoster, fullBackdrop)
                }
                return@withContext ResolvedTmdbMatch(
                    tmdbId = movieHit.id,
                    mediaType = "movie",
                    title = movieHit.title?.ifBlank { cleaned } ?: cleaned,
                    year = movieHit.releaseDate?.take(4)?.toIntOrNull() ?: (year ?: 0),
                    posterUrl = fullPoster,
                    backdropUrl = fullBackdrop,
                    rating = movieHit.voteAverage ?: 0.0
                )
            }
        }
        null
    }

    /**
     * Fetches TMDB + cached OMDb metadata for the focused Home hero banner (TV show or Movie),
     * including optional target episode details (episode name, description, runtime, original air date).
     */
    suspend fun fetchHeroMetadataEnrichment(
        tmdbId: Int,
        isShow: Boolean,
        fallbackImdbId: String = "",
        targetSeasonNumber: Int = 0,
        targetEpisodeNumber: Int = 0
    ): HeroMetadataEnrichment? = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || tmdbId <= 0) {
            val cleanImdb = fallbackImdbId.trim()
            if (cleanImdb.startsWith("tt", true)) {
                val cachedOmdb = getMemoryCachedOmdb(cleanImdb)
                    ?: runCatching { omdbCacheDao.getByImdbId(cleanImdb) }.getOrNull()
                if (cachedOmdb != null) {
                    return@withContext HeroMetadataEnrichment(
                        yearDisplay = cachedOmdb.year,
                        contentRating = cachedOmdb.rated,
                        imdbRating = cachedOmdb.imdbRating,
                        overview = cachedOmdb.plot,
                        runtimeText = formatRuntimeCompact(0, cachedOmdb.runtime),
                        rottenTomatoes = cachedOmdb.rottenTomatoes,
                        metascore = cachedOmdb.metascore
                    )
                }
            }
            return@withContext null
        }

        if (isShow) {
            val tv = runCatching { tmdbService.getTvDetails(tmdbId) }.getOrNull() ?: return@withContext null
            val resolvedImdbId = tv.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: fallbackImdbId.trim()
            val cachedOmdb = if (resolvedImdbId.startsWith("tt", true)) {
                getMemoryCachedOmdb(resolvedImdbId)
                    ?: runCatching { omdbCacheDao.getByImdbId(resolvedImdbId) }.getOrNull()
            } else null

            val usRating = tv.contentRatings?.results
                ?.firstOrNull { it.iso31661.equals("US", true) }
                ?.rating?.trim().orEmpty()
                .ifBlank { cachedOmdb?.rated.orEmpty() }

            val showRunMin = tv.episodeRunTime.firstOrNull { it > 0 } ?: 0
            val yearRange = formatTvYearRange(tv.firstAirDate, tv.lastAirDate, tv.status)
                .ifBlank { cachedOmdb?.year.orEmpty() }
            val showOverview = tv.overview.trim().ifBlank { cachedOmdb?.plot.orEmpty() }
            val showFirstAirDate = tv.firstAirDate?.takeIf { it.isNotBlank() && !it.equals("null", true) }.orEmpty()

            // Only fetch specific episode details when a specific episode (e.g. Continue Watching / Up Next) is focused
            val isSpecificEpisode = targetSeasonNumber >= 0 && targetEpisodeNumber > 0
            val epDto = if (isSpecificEpisode) {
                runCatching {
                    tmdbService.getEpisodeDetails(tmdbId, targetSeasonNumber, targetEpisodeNumber, appendToResponse = "")
                }.getOrNull()
            } else {
                null
            }

            val fullPoster = resolvePosterWithFallback(tv.posterPath, tv.backdropPath)
            val fullBackdrop = resolveBackdropWithFallback(tv.backdropPath, tv.posterPath)
            if (!fullPoster.isNullOrBlank()) {
                cachePoster(tmdbId, "show", resolvedImdbId, fullPoster, fullBackdrop)
            }

            val networkNames = tv.networks.map { it.name }.filter { it.isNotBlank() }
            val (originating, combinedUs) = resolveServiceAndProviderInfo(
                networkNames = networkNames,
                watchProviders = tv.watchProviders
            )

            val airedSeasonsCount = ShowStatusFormatter.countAiredSeasons(tv.seasons)

            HeroMetadataEnrichment(
                yearDisplay = yearRange,
                contentRating = usRating,
                imdbRating = cachedOmdb?.imdbRating?.takeIf { it.isNotBlank() }
                    ?: formatRatingOneDecimal(tv.voteAverage),
                overview = showOverview,
                runtimeMinutes = showRunMin,
                runtimeText = formatRuntimeCompact(showRunMin, cachedOmdb?.runtime.orEmpty()),
                originalAirDateIso = showFirstAirDate,
                posterUrl = fullPoster,
                backdropUrl = fullBackdrop,
                totalEpisodesHint = tv.numberOfEpisodes ?: 0,
                episodeSeasonNumber = if (isSpecificEpisode) (epDto?.seasonNumber ?: targetSeasonNumber) else 0,
                episodeNumber = if (isSpecificEpisode) (epDto?.episodeNumber ?: targetEpisodeNumber) else 0,
                episodeName = epDto?.name.orEmpty(),
                episodeOverview = epDto?.overview.orEmpty(),
                episodeRuntimeMinutes = epDto?.runtime ?: 0,
                episodeAirDateIso = epDto?.airDate?.takeIf { it.isNotBlank() && !it.equals("null", true) }.orEmpty(),
                originatingService = originating,
                usStreamingServices = combinedUs,
                showStatus = tv.status?.trim().orEmpty(),
                expectedReturnDateIso = resolveExpectedReturnDateIso(tv),
                genres = tv.genres.map { it.name.trim() }.filter { it.isNotBlank() },
                airedSeasonsCount = airedSeasonsCount,
                rottenTomatoes = cachedOmdb?.rottenTomatoes.orEmpty(),
                metascore = cachedOmdb?.metascore.orEmpty()
            )
        } else {
            val movie = runCatching { tmdbService.getMovieDetails(tmdbId) }.getOrNull() ?: return@withContext null
            val resolvedImdbId = movie.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: movie.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: fallbackImdbId.trim()
            val cachedOmdb = if (resolvedImdbId.startsWith("tt", true)) {
                getMemoryCachedOmdb(resolvedImdbId)
                    ?: runCatching { omdbCacheDao.getByImdbId(resolvedImdbId) }.getOrNull()
            } else null

            val usCert = movie.releaseDates?.results
                ?.firstOrNull { it.iso31661.equals("US", true) }
                ?.releaseDates
                ?.firstOrNull { !it.certification.isNullOrBlank() }
                ?.certification?.trim().orEmpty()
                .ifBlank { cachedOmdb?.rated.orEmpty() }

            val runMin = movie.runtime ?: 0
            val fullPoster = resolvePosterWithFallback(movie.posterPath, movie.backdropPath)
            val fullBackdrop = resolveBackdropWithFallback(movie.backdropPath, movie.posterPath)
            if (!fullPoster.isNullOrBlank()) {
                cachePoster(tmdbId, "movie", resolvedImdbId, fullPoster, fullBackdrop)
            }
            val (originatingRaw, usProviders) = resolveServiceAndProviderInfo(
                networkNames = emptyList(),
                watchProviders = movie.watchProviders
            )
            val originating = originatingRaw.ifBlank {
                movie.productionCompanies.firstOrNull { it.name.isNotBlank() }?.name?.trim().orEmpty()
            }
            HeroMetadataEnrichment(
                yearDisplay = movie.releaseDate?.take(4).orEmpty().ifBlank { cachedOmdb?.year.orEmpty() },
                contentRating = usCert,
                imdbRating = cachedOmdb?.imdbRating?.takeIf { it.isNotBlank() }
                    ?: formatRatingOneDecimal(movie.voteAverage),
                overview = movie.overview.trim().ifBlank { cachedOmdb?.plot.orEmpty() },
                runtimeMinutes = runMin,
                runtimeText = formatMovieRuntimeStrict(runMin, cachedOmdb?.runtime.orEmpty()),
                originalAirDateIso = movie.releaseDate.orEmpty(),
                posterUrl = fullPoster,
                backdropUrl = fullBackdrop,
                originatingService = originating,
                usStreamingServices = usProviders,
                genres = movie.genres.map { it.name.trim() }.filter { it.isNotBlank() },
                releaseStatus = movie.status?.trim().orEmpty(),
                rottenTomatoes = cachedOmdb?.rottenTomatoes.orEmpty(),
                metascore = cachedOmdb?.metascore.orEmpty()
            )
        }
    }

    // ---- Curated Seasonal Picks, Hallmark & Discover Queries ----

    /**
     * Fetches date-aware Seasonal Picks for the active holiday window (or a specific [holiday]
     * for year-round holiday browsing).
     * Active windows:
     * - Easter: Mar 1 – May 1
     * - USA Patriotic: May 30 – Jul 15
     * - Halloween / Horror: Sep 15 – Nov 3
     * - Christmas: Nov 5 – Jan 15
     */
    suspend fun fetchSeasonalPicks(
        holiday: SeasonalHoliday? = null,
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_SEASONAL_LIMIT,
        allowNearestHolidayFallback: Boolean = false,
        cachedFallbackItems: List<CuratedDiscoverItem> = emptyList()
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val targetHoliday = holiday
            ?: SeasonalHoliday.activeForIsoDate(todayIso)
            ?: if (allowNearestHolidayFallback) SeasonalHoliday.nearestForIsoDate(todayIso) else return@withContext emptyList()

        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        val targetLimit = limit.coerceAtLeast(1)
        val perMediaTarget = if (includeMovies && includeTv) {
            (targetLimit / 2).coerceAtLeast(1)
        } else {
            targetLimit
        }
        val minHealthyPool = minOf(6, targetLimit)

        data class RankedSeasonalEntry(
            val item: CuratedDiscoverItem,
            val popularity: Double,
            val tier: Int // 0 = narrow keyword, 1 = broad keyword, 2 = genre, 3 = search, 4 = cached, 5 = static fallback
        )

        val collected = LinkedHashMap<String, RankedSeasonalEntry>()
        var rawMovieHits = 0
        var rawTvHits = 0

        fun movieCount(): Int = collected.values.count { !it.item.card.isShow }
        fun tvCount(): Int = collected.values.count { it.item.card.isShow }
        fun needsMoreMovies(): Boolean = includeMovies && (collected.size < targetLimit || (includeTv && movieCount() < perMediaTarget))
        fun needsMoreTv(): Boolean = includeTv && (collected.size < targetLimit || (includeMovies && tvCount() < perMediaTarget))

        fun dedupKeyFor(isShow: Boolean, id: Int, fallbackKey: String): String {
            val kind = if (isShow) "show" else "movie"
            return if (id > 0) "$kind/$id" else "$kind/${fallbackKey.lowercase(Locale.US)}"
        }

        fun ingestDtos(dtos: List<TmdbSearchItemDto>, isShow: Boolean, tier: Int, reasonSuffix: String = "") {
            if (isShow) rawTvHits += dtos.size else rawMovieHits += dtos.size
            val reason = if (reasonSuffix.isBlank()) targetHoliday.windowLabel else "${targetHoliday.windowLabel} • $reasonSuffix"
            dtos.forEach { dto ->
                val item = mapTmdbSearchItemToCurated(
                    dto = dto,
                    isShow = isShow,
                    categoryTag = targetHoliday.displayName,
                    holidayTag = targetHoliday,
                    sourceReason = reason
                )
                if (!hideCam || !item.isCam) {
                    val key = dedupKeyFor(isShow = isShow, id = dto.id, fallbackKey = item.card.key)
                    collected.putIfAbsent(
                        key,
                        RankedSeasonalEntry(
                            item = item,
                            popularity = dto.popularity ?: (dto.voteAverage ?: 0.0),
                            tier = tier
                        )
                    )
                }
            }
        }

        suspend fun querySeasonalMovies(
            withKeywords: String? = null,
            withGenres: String? = null,
            pages: IntRange = 1..2
        ): List<TmdbSearchItemDto> {
            val out = mutableListOf<TmdbSearchItemDto>()
            val seenPageIds = HashSet<Int>()
            for (page in pages) {
                val filtered = runCatching {
                    tmdbService.discoverMoviesFiltered(
                        withGenres = withGenres,
                        withKeywords = withKeywords,
                        watchRegion = "US",
                        sortBy = "popularity.desc",
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = page
                    ).results
                }.getOrDefault(emptyList())
                val pageResults = if (filtered.isNotEmpty()) {
                    filtered
                } else if (page == 1) {
                    runCatching {
                        tmdbService.discoverMovies(
                            withGenres = withGenres,
                            withKeywords = withKeywords,
                            sortBy = "popularity.desc",
                            region = "US",
                            withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                            page = page
                        ).results
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (pageResults.isEmpty()) break
                val addedNew = pageResults.count { it.id <= 0 || seenPageIds.add(it.id) }
                out.addAll(pageResults)
                if (addedNew == 0) break
            }
            return out
        }

        suspend fun querySeasonalTv(
            withKeywords: String? = null,
            withGenres: String? = null,
            pages: IntRange = 1..2
        ): List<TmdbSearchItemDto> {
            val out = mutableListOf<TmdbSearchItemDto>()
            val seenPageIds = HashSet<Int>()
            for (page in pages) {
                val filtered = runCatching {
                    tmdbService.discoverTvFiltered(
                        withGenres = withGenres,
                        withKeywords = withKeywords,
                        watchRegion = "US",
                        sortBy = "popularity.desc",
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = page
                    ).results
                }.getOrDefault(emptyList())
                val pageResults = if (filtered.isNotEmpty()) {
                    filtered
                } else if (page == 1) {
                    runCatching {
                        tmdbService.discoverTv(
                            withGenres = withGenres,
                            withKeywords = withKeywords,
                            sortBy = "popularity.desc",
                            page = page
                        ).results
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (pageResults.isEmpty()) break
                val addedNew = pageResults.count { it.id <= 0 || seenPageIds.add(it.id) }
                out.addAll(pageResults)
                if (addedNew == 0) break
            }
            return out
        }

        if (isTmdbConfigured()) {
            // Tier 0: Focused / narrow date-resolved seasonal keywords across pages 1-2 for both movies and TV
            if (includeMovies) {
                ingestDtos(
                    dtos = querySeasonalMovies(withKeywords = targetHoliday.tmdbKeywords, pages = 1..2),
                    isShow = false,
                    tier = 0
                )
            }
            if (includeTv) {
                ingestDtos(
                    dtos = querySeasonalTv(withKeywords = targetHoliday.tmdbKeywords, pages = 1..2),
                    isShow = true,
                    tier = 0
                )
            }

            // Tier 1: Broaden to broader seasonal keyword set across pages 1-2 whenever combined or per-type pool is below target
            if (targetHoliday.broadTmdbKeywords.isNotBlank() &&
                targetHoliday.broadTmdbKeywords != targetHoliday.tmdbKeywords
            ) {
                if (needsMoreMovies()) {
                    ingestDtos(
                        dtos = querySeasonalMovies(withKeywords = targetHoliday.broadTmdbKeywords, pages = 1..2),
                        isShow = false,
                        tier = 1,
                        reasonSuffix = "Seasonal"
                    )
                }
                if (needsMoreTv()) {
                    ingestDtos(
                        dtos = querySeasonalTv(withKeywords = targetHoliday.broadTmdbKeywords, pages = 1..2),
                        isShow = true,
                        tier = 1,
                        reasonSuffix = "Seasonal"
                    )
                }
            }

            // Tier 2: Broaden to seasonal OR-genres (movie genres for movies, TV-safe genres for TV) across pages 1-2
            if (needsMoreMovies() && targetHoliday.tmdbGenres.isNotBlank()) {
                ingestDtos(
                    dtos = querySeasonalMovies(withGenres = targetHoliday.tmdbGenres, pages = 1..2),
                    isShow = false,
                    tier = 2,
                    reasonSuffix = "Featured"
                )
            }
            if (needsMoreTv() && targetHoliday.tvTmdbGenres.isNotBlank()) {
                ingestDtos(
                    dtos = querySeasonalTv(withGenres = targetHoliday.tvTmdbGenres, pages = 1..2),
                    isShow = true,
                    tier = 2,
                    reasonSuffix = "Featured"
                )
            }

            // Tier 3: Popular seasonal TMDB search fallback whenever movies or TV remain below target
            if (targetHoliday.searchQueries.isNotEmpty() && (needsMoreMovies() || needsMoreTv())) {
                for (query in targetHoliday.searchQueries) {
                    if (!needsMoreMovies() && !needsMoreTv()) break
                    if (needsMoreMovies()) {
                        val searchMovies = runCatching {
                            tmdbService.searchMovie(query = query, includeAdult = false).results
                        }.getOrDefault(emptyList())
                        ingestDtos(
                            dtos = searchMovies,
                            isShow = false,
                            tier = 3,
                            reasonSuffix = "Seasonal Search"
                        )
                    }
                    if (needsMoreTv()) {
                        val searchTv = runCatching {
                            tmdbService.searchTv(query = query, includeAdult = false).results
                        }.getOrDefault(emptyList())
                        ingestDtos(
                            dtos = searchTv,
                            isShow = true,
                            tier = 3,
                            reasonSuffix = "Seasonal Search"
                        )
                    }
                }
            }
        }

        // Tier 4: Cached seasonal results fallback whenever live TMDB returned fewer than targetLimit
        if ((collected.size < targetLimit || (includeMovies && movieCount() == 0) || (includeTv && tvCount() == 0)) &&
            cachedFallbackItems.isNotEmpty()
        ) {
            cachedFallbackItems
                .filter { cached ->
                    val typeOk = (cached.card.isShow && includeTv) || (!cached.card.isShow && includeMovies)
                    typeOk && (!hideCam || !cached.isCam)
                }
                .forEach { cached ->
                    val key = dedupKeyFor(
                        isShow = cached.card.isShow,
                        id = cached.card.tmdbId,
                        fallbackKey = cached.card.key
                    )
                    val normalizedCard = cached.card.copy(
                        poster = EmberCard.resolvePosterUrl(cached.card.poster, width = 342)
                    )
                    collected.putIfAbsent(
                        key,
                        RankedSeasonalEntry(
                            item = cached.copy(
                                card = normalizedCard,
                                holidayTag = cached.holidayTag ?: targetHoliday
                            ),
                            popularity = cached.card.imdb ?: 0.0,
                            tier = 4
                        )
                    )
                }
        }

        // Tier 5: Last-resort curated fallback catalog if still empty or missing a requested media type after offline/sparse failure
        val missingMovies = includeMovies && movieCount() == 0
        val missingTv = includeTv && tvCount() == 0
        val needsStaticFallback = collected.size < minHealthyPool || missingMovies || missingTv
        if (needsStaticFallback) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                mediaType = mediaType,
                hideCam = hideCam,
                todayIso = todayIso,
                holiday = targetHoliday,
                limit = targetLimit
            ).forEach { fallback ->
                val isShow = fallback.card.isShow
                val shouldAdd = collected.size < minHealthyPool ||
                    (isShow && missingTv) ||
                    (!isShow && missingMovies)
                if (shouldAdd) {
                    val key = dedupKeyFor(
                        isShow = isShow,
                        id = fallback.card.tmdbId,
                        fallbackKey = fallback.card.key
                    )
                    collected.putIfAbsent(
                        key,
                        RankedSeasonalEntry(
                            item = fallback,
                            popularity = fallback.card.imdb ?: 0.0,
                            tier = 5
                        )
                    )
                }
            }
        }

        val rankComparator = compareBy<RankedSeasonalEntry> { it.tier }
            .thenByDescending { it.popularity }
            .thenByDescending { it.item.card.imdb ?: 0.0 }

        val finalEntries: List<RankedSeasonalEntry> = if (includeMovies && includeTv) {
            val sortedMovies = collected.values.filter { !it.item.card.isShow }.sortedWith(rankComparator)
            val sortedTv = collected.values.filter { it.item.card.isShow }.sortedWith(rankComparator)
            if (sortedMovies.isEmpty() || sortedTv.isEmpty()) {
                (sortedMovies + sortedTv).sortedWith(rankComparator).take(targetLimit)
            } else {
                // Interleave movies and TV shows cleanly so neither medium starves out the other
                val balanced = ArrayList<RankedSeasonalEntry>(targetLimit)
                var mi = 0
                var ti = 0
                var pickMovieNext = sortedMovies.first().let { m ->
                    val t = sortedTv.first()
                    m.tier < t.tier || (m.tier == t.tier && m.popularity >= t.popularity)
                }
                while (balanced.size < targetLimit && (mi < sortedMovies.size || ti < sortedTv.size)) {
                    when {
                        mi >= sortedMovies.size -> balanced.add(sortedTv[ti++])
                        ti >= sortedTv.size -> balanced.add(sortedMovies[mi++])
                        pickMovieNext -> {
                            balanced.add(sortedMovies[mi++])
                            pickMovieNext = false
                        }
                        else -> {
                            balanced.add(sortedTv[ti++])
                            pickMovieNext = true
                        }
                    }
                }
                balanced
            }
        } else {
            collected.values.sortedWith(rankComparator).take(targetLimit)
        }

        val finalItems = finalEntries.map { it.item }
        runCatching {
            Log.d(
                TAG,
                "SeasonalPicks[${targetHoliday.key}] rawMovies=$rawMovieHits rawTv=$rawTvHits " +
                    "deduped=${collected.size} returned=${finalItems.size} " +
                    "(movies=${finalItems.count { !it.card.isShow }}, tv=${finalItems.count { it.card.isShow }}) " +
                    "hideCam=$hideCam mediaType=${mediaType ?: "all"}"
            )
        }
        finalItems
    }

    /**
     * Enables year-round browsing across all SeasonalHoliday catalogs regardless of today's date.
     */
    suspend fun fetchAllYearRoundHolidayPicks(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        limitPerHoliday: Int = 12
    ): Map<SeasonalHoliday, List<CuratedDiscoverItem>> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<SeasonalHoliday, List<CuratedDiscoverItem>>()
        SeasonalHoliday.entries.forEach { holiday ->
            out[holiday] = fetchSeasonalPicks(
                holiday = holiday,
                mediaType = mediaType,
                hideCam = hideCam,
                limit = limitPerHoliday
            )
        }
        out
    }

    /**
     * Fetches Hallmark Media shows and movies via TMDB company ID `53015` (Hallmark Media —
     * matching `https://www.themoviedb.org/company/53015-hallmark-media`), with safe fallback to
     * legacy Hallmark network/company IDs and resilient curated catalog if unavailable.
     */
    suspend fun fetchHallmarkCatalog(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        limit: Int = 24
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            if (includeTv) {
                val primaryTv = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "popularity.desc",
                        withCompanies = HALLMARK_MEDIA_COMPANY_ID,
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty()
                val networkTv = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "popularity.desc",
                        withNetworks = HALLMARK_NETWORK_IDS,
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty()
                (primaryTv + networkTv).distinctBy { it.id }.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = true,
                        categoryTag = "Hallmark",
                        networks = listOf("Hallmark Channel"),
                        sourceReason = "Hallmark Media (TMDB #$HALLMARK_MEDIA_COMPANY_ID)"
                    )
                    if (!hideCam || !item.isCam) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            }
            if (includeMovies) {
                val primaryMovies = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        withCompanies = HALLMARK_MEDIA_COMPANY_ID,
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty()
                val legacyMovies = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        withCompanies = HALLMARK_COMPANY_IDS,
                        withOriginalLanguage = TmdbLanguageFilter.withOriginalLanguageParam(),
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty()
                (primaryMovies + legacyMovies).distinctBy { it.id }.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = false,
                        categoryTag = "Hallmark",
                        networks = listOf("Hallmark Movies"),
                        sourceReason = "Hallmark Media (TMDB #$HALLMARK_MEDIA_COMPANY_ID)"
                    )
                    if (!hideCam || !item.isCam) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            }
        }

        if (collected.size < 6) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_HALLMARK,
                mediaType = mediaType,
                hideCam = hideCam,
                limit = limit
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        com.example.diagnostics.DebugLogBuffer.add(
            "CURATED_AUDIT",
            "fetchHallmarkCatalog(media=${mediaType ?: "all"}): collected=${collected.size}, tmdbConfigured=${isTmdbConfigured()}"
        )

        collected.values.take(limit.coerceAtLeast(1))
    }

    /**
     * Unified router for all 5 Discover categories (TV & Movies).
     */
    suspend fun fetchDiscoverCategory(
        category: DiscoverCategory,
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        watchHistory: List<WatchHistorySeed> = emptyList(),
        geminiProvider: GeminiRecommendationProvider? = null,
        catalogNewCards: List<EmberCard> = emptyList(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT,
        excludedCatalogIndex: VSeeBoxCatalogCrossReferencer.CatalogIndex? = null,
        excludedWatchedKeys: Set<String> = emptySet()
    ): List<CuratedDiscoverItem> {
        val rawItems = when (category) {
        DiscoverCategory.FULL_CATALOG -> {
            val baseCards = (catalogFallbackCards + catalogNewCards)
                .distinctBy { it.key }
                .filter { card ->
                    val matchesType = when (mediaType?.lowercase(Locale.US)) {
                        "show" -> card.isShow
                        "movie" -> !card.isShow
                        else -> true
                    }
                    matchesType && (!hideCam || !card.isCamRelease)
                }
            if (baseCards.isNotEmpty()) {
                baseCards.map { card ->
                    CuratedDiscoverItem(
                        card = card,
                        releaseDate = card.releaseDate.orEmpty(),
                        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                        imdbId = card.imdbId.orEmpty(),
                        imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                        youtubeTrailerKey = card.trailerKey,
                        categoryTag = DiscoverCategory.FULL_CATALOG.label,
                        isCam = card.isCamRelease,
                        sourceReason = "Full Catalog",
                        runtimeMinutes = card.runtime ?: 0
                    )
                }
            } else {
                ResilientCuratedFallbackCatalog.forDiscoverCategory(
                    category = DiscoverCategory.FULL_CATALOG,
                    mediaType = mediaType,
                    hideCam = hideCam,
                    todayIso = todayIso,
                    limit = limit.coerceAtLeast(40)
                )
            }
        }
        DiscoverCategory.RECOMMENDED_FOR_YOU -> fetchRecommendedForYou(
            watchHistory = watchHistory,
            mediaType = mediaType,
            hideCam = hideCam,
            geminiProvider = geminiProvider,
            catalogFallbackCards = catalogFallbackCards,
            limit = if (limit == DEFAULT_DISCOVER_LIMIT) RECOMMENDED_DISCOVER_LIMIT else limit,
            excludedWatchedKeys = excludedWatchedKeys
        )
        DiscoverCategory.NEWLY_AVAILABLE -> fetchNewlyAvailable(
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            catalogNewCards = catalogNewCards,
            limit = limit
        )
        DiscoverCategory.POPULAR -> fetchPopularGlobal(
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        DiscoverCategory.TOP_RATED -> when {
            mediaType.equals("movie", ignoreCase = true) -> fetchTopRatedMovies(
                hideCam = hideCam,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            mediaType.equals("show", ignoreCase = true) || mediaType.equals("tv", ignoreCase = true) -> fetchTopRatedTvShows(
                hideCam = hideCam,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            else -> (
                fetchTopRatedTvShows(hideCam = hideCam, catalogFallbackCards = catalogFallbackCards, limit = (limit / 2).coerceAtLeast(6)) +
                    fetchTopRatedMovies(hideCam = hideCam, catalogFallbackCards = catalogFallbackCards, limit = (limit / 2).coerceAtLeast(6))
                ).distinctBy { it.card.key }.take(limit)
        }
        DiscoverCategory.COMING_SOON -> fetchComingSoon(
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            limit = limit,
            excludedCatalogIndex = excludedCatalogIndex
        )
        DiscoverCategory.IN_THEATRES_NOW -> fetchInTheatresNow(
            hideCam = hideCam,
            todayIso = todayIso,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        DiscoverCategory.SEASONAL_PICKS -> fetchSeasonalPicks(
            holiday = null,
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            limit = if (limit == DEFAULT_DISCOVER_LIMIT) DEFAULT_SEASONAL_LIMIT else limit,
            allowNearestHolidayFallback = true
        )
        DiscoverCategory.HALLMARK -> fetchHallmarkCatalog(
            mediaType = mediaType,
            hideCam = hideCam,
            limit = limit
        )
        }
        return filterEnglishAudioItems(
            items = rawItems,
            caller = "fetchDiscoverCategory(${category.name},media=${mediaType ?: "all"})"
        )
    }

    /**
     * Supplements curated Discover lists from TMDB after local/cached catalog filtering.
     * Supports both text search (`/search/movie` or `/search/tv`) and filtered/paginated curated
     * discovery (`/discover/movie` or `/discover/tv`) for Load More (+30 titles at a time).
     * For TV release-date filtering, uses `air_date.gte` / `air_date.lte` so episode air dates match.
     */
    suspend fun fetchCuratedTmdbSupplement(
        category: DiscoverCategory,
        mediaType: String,
        query: String = "",
        filters: com.example.ember.EmberFilters = com.example.ember.EmberFilters(),
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        startPage: Int = 1,
        limit: Int = CURATED_LOAD_MORE_CHUNK,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): Pair<List<CuratedDiscoverItem>, Boolean> {
        val paged = fetchCuratedTmdbSupplementPaged(
            category = category,
            mediaType = mediaType,
            query = query,
            filters = filters,
            hideCam = hideCam,
            startPage = startPage,
            limit = limit,
            todayIso = todayIso
        )
        return paged.items to paged.hasMore
    }

    /**
     * Paginated curated TMDB supplement returning exact [CuratedTmdbPageResult.nextPage] and
     * [CuratedTmdbPageResult.hasMore]. Honors Coming Soon date bounds, deduplicates across
     * [existingKeys], and stops cleanly when TMDB reaches `page >= total_pages` or returns an
     * empty / duplicate-only page.
     */
    suspend fun fetchCuratedTmdbSupplementPaged(
        category: DiscoverCategory,
        mediaType: String,
        query: String = "",
        filters: com.example.ember.EmberFilters = com.example.ember.EmberFilters(),
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        startPage: Int = 1,
        limit: Int = CURATED_LOAD_MORE_CHUNK,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        existingKeys: Set<String> = emptySet()
    ): CuratedTmdbPageResult = withContext(Dispatchers.IO) {
        val safeStartPage = startPage.coerceAtLeast(1)
        if (!isTmdbConfigured() || limit <= 0) {
            return@withContext CuratedTmdbPageResult(
                items = emptyList(),
                nextPage = safeStartPage,
                hasMore = false
            )
        }
        val isShow = !mediaType.equals("movie", ignoreCase = true) && !mediaType.equals("movies", ignoreCase = true)
        val trimmedQuery = query.trim()
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()
        val maxPagesPerPass = ((limit + 19) / 20 + 4).coerceIn(4, 10)
        var reachedEnd = false
        var currentPage = safeStartPage

        val genreIdsCsv = filters.genres.mapNotNull { g ->
            tmdbGenreIdForName(g, isShow = isShow)?.toString()
        }.distinct().joinToString(",").takeIf { it.isNotBlank() }

        val comingSoonWindow = if (category == DiscoverCategory.COMING_SOON) {
            CuratedDateWindowPolicy.comingSoonWindow(todayIso)
        } else {
            null
        }
        val filterDateStartIso = when {
            filters.decade.equals("recent", ignoreCase = true) -> {
                val cal = Calendar.getInstance()
                cal.add(Calendar.MONTH, -24)
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
            }
            filters.yearMin != null -> "${filters.yearMin}-01-01"
            else -> null
        }
        val filterDateEndIso = when {
            filters.decade.equals("recent", ignoreCase = true) -> todayIso
            filters.yearMax != null -> "${filters.yearMax}-12-31"
            else -> null
        }
        val dateStartIso = comingSoonWindow?.startIso ?: filterDateStartIso
        val dateEndIso = comingSoonWindow?.endIso ?: filterDateEndIso
        val minVote = filters.effectiveTmdbRatingMin?.takeIf { it > 0.0 }
        val sortParam = when (category) {
            DiscoverCategory.TOP_RATED -> "vote_average.desc"
            DiscoverCategory.COMING_SOON -> if (isShow) "first_air_date.asc" else "primary_release_date.asc"
            DiscoverCategory.NEWLY_AVAILABLE -> if (isShow) "first_air_date.desc" else "primary_release_date.desc"
            else -> "popularity.desc"
        }

        var pagesScanned = 0
        while (pagesScanned < maxPagesPerPass && collected.size < limit && !reachedEnd) {
            val page = currentPage
            val response = runCatching {
                if (trimmedQuery.isNotBlank()) {
                    if (page <= 1) {
                        if (isShow) {
                            tmdbService.searchTv(query = trimmedQuery)
                        } else {
                            tmdbService.searchMovie(query = trimmedQuery)
                        }
                    } else {
                        val pagedService = MetadataApiFactory.createTmdbPagedSearchService(
                            apiKeyProvider = tmdbApiKeyProvider
                        )
                        if (isShow) {
                            pagedService.searchTvPaged(query = trimmedQuery, page = page)
                        } else {
                            pagedService.searchMoviePaged(query = trimmedQuery, page = page)
                        }
                    }
                } else {
                    if (isShow) {
                        if (category == DiscoverCategory.COMING_SOON) {
                            tmdbService.discoverTv(
                                withGenres = genreIdsCsv,
                                firstAirDateGte = dateStartIso,
                                firstAirDateLte = dateEndIso,
                                voteAverageGte = minVote,
                                sortBy = sortParam,
                                withOriginalLanguage = origLang,
                                withStatus = VSeeBoxCatalogCrossReferencer.TMDB_COMING_SOON_ACTIVE_TV_STATUS,
                                page = page
                            )
                        } else {
                            tmdbService.discoverTv(
                                withGenres = genreIdsCsv,
                                airDateGte = dateStartIso,
                                airDateLte = dateEndIso,
                                voteAverageGte = minVote,
                                sortBy = sortParam,
                                withOriginalLanguage = origLang,
                                page = page
                            )
                        }
                    } else {
                        tmdbService.discoverMoviesFiltered(
                            withGenres = genreIdsCsv,
                            primaryReleaseDateGte = dateStartIso,
                            primaryReleaseDateLte = dateEndIso,
                            voteAverageGte = minVote,
                            sortBy = sortParam,
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }
                }
            }.getOrNull()

            val dtos = response?.results.orEmpty()
            if (dtos.isEmpty()) {
                reachedEnd = true
                break
            }
            val totalPages = response?.totalPages ?: 1
            if (totalPages > 0 && page >= totalPages) {
                reachedEnd = true
            }
            val beforeSize = collected.size
            var sawAnyUnseenRawKey = false
            dtos.filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                .forEach { dto ->
                    val rawKey = "${if (isShow) "show" else "movie"}/${dto.id}"
                    if (rawKey !in existingKeys && rawKey !in collected) {
                        sawAnyUnseenRawKey = true
                    }
                    if (collected.size >= limit) return@forEach
                    val rawItem = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = isShow,
                        categoryTag = category.label,
                        sourceReason = if (trimmedQuery.isNotBlank()) "TMDB Search" else "${category.label} on TMDB"
                    )
                    val item = if (category == DiscoverCategory.COMING_SOON) {
                        val releaseIso = WatchProgressRepository.normalizeValidIsoDate(rawItem.releaseDate).orEmpty()
                        if (comingSoonWindow != null && !comingSoonWindow.contains(releaseIso)) {
                            return@forEach
                        }
                        rawItem.copy(
                            card = rawItem.card.copy(
                                releaseDate = releaseIso.takeIf { it.isNotBlank() } ?: rawItem.card.releaseDate,
                                availableOnVseeBox = false,
                                catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON
                            )
                        )
                    } else {
                        rawItem
                    }
                    if (item.card.key !in existingKeys && CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            pagesScanned += 1
            currentPage = page + 1
            // Duplicate-only page guard: stop when a page yields zero unseen items
            if (collected.size == beforeSize && !sawAnyUnseenRawKey) {
                reachedEnd = true
            }
        }
        val englishFiltered = filterEnglishAudioItems(
            items = collected.values.toList(),
            caller = "fetchCuratedTmdbSupplement(${category.name},media=$mediaType,page=$safeStartPage)"
        )
        val statusFiltered = if (category == DiscoverCategory.COMING_SOON && isShow) {
            VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
                items = englishFiltered,
                index = null,
                todayIso = todayIso
            )
        } else {
            englishFiltered
        }.take(limit)
        CuratedTmdbPageResult(
            items = statusFiltered,
            nextPage = currentPage,
            hasMore = !reachedEnd && (statusFiltered.isNotEmpty() || collected.isNotEmpty())
        )
    }

    private fun tmdbGenreIdForName(name: String, isShow: Boolean): Int? {
        return when (name.trim().lowercase(Locale.US)) {
            "action" -> if (isShow) 10759 else 28
            "adventure" -> if (isShow) 10759 else 12
            "action & adventure" -> if (isShow) 10759 else 28
            "animation" -> 16
            "comedy" -> 35
            "crime" -> 80
            "documentary" -> 99
            "drama" -> 18
            "family" -> 10751
            "fantasy" -> if (isShow) 10765 else 14
            "history" -> 36
            "horror" -> 27
            "kids" -> if (isShow) 10762 else 10751
            "music" -> 10402
            "mystery" -> 9648
            "news" -> 10763
            "reality" -> 10764
            "romance" -> 10749
            "sci-fi", "science fiction", "sci-fi & fantasy" -> if (isShow) 10765 else 878
            "soap" -> 10766
            "talk" -> 10767
            "thriller" -> 53
            "war", "war & politics" -> if (isShow) 10768 else 10752
            "western" -> 37
            else -> null
        }
    }

    /**
     * Expanded Recommended titles (default 48, up to 50) curated from watched titles,
     * watchlists, and items with personal rating >= 3 (passed via [watchHistory] seeds)
     * plus optional Gemini AI provider and multi-page popular/top-rated TMDB discovery fills,
     * while strictly excluding items already marked as watched ([excludedWatchedKeys]) and seed keys.
     */
    suspend fun fetchRecommendedForYou(
        watchHistory: List<WatchHistorySeed>,
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        geminiProvider: GeminiRecommendationProvider? = null,
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = RECOMMENDED_DISCOVER_LIMIT,
        excludedWatchedKeys: Set<String> = emptySet()
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val cappedLimit = limit.coerceIn(1, MAX_RECOMMENDED_LIMIT)
        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        val seedKeys = watchHistory.flatMap { seed ->
            val cardKey = "${if (seed.isShow) "show" else "movie"}/${seed.tmdbId}"
            WatchProgressRepository.expandWatchedMediaKeyAliases(cardKey)
        }.toSet()
        val expandedExcludedKeys = buildSet {
            addAll(seedKeys)
            excludedWatchedKeys.forEach { k ->
                addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(k))
            }
        }
        val seedTitles = watchHistory.map { it.title.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet()

        fun isExcluded(cardKey: String, title: String): Boolean {
            val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(cardKey)
            if (aliases.any { it in expandedExcludedKeys }) return true
            val lowTitle = title.trim().lowercase(Locale.US)
            return lowTitle.isNotBlank() && lowTitle in seedTitles
        }

        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        fun addCandidate(item: CuratedDiscoverItem) {
            if (collected.size >= cappedLimit) return
            if (!isExcluded(item.card.key, item.card.title) && (!hideCam || !item.isCam)) {
                collected.putIfAbsent(item.card.key, item)
            }
        }

        if (isTmdbConfigured()) {
            // 1. Optional Gemini AI curation (resolved against TMDB for verified posters/IDs)
            if (geminiProvider != null && watchHistory.isNotEmpty()) {
                val aiSuggestions = runCatching {
                    geminiProvider.suggestTitles(watchHistory, mediaType, cappedLimit)
                }.getOrDefault(emptyList())
                for ((title, year, isShow) in aiSuggestions) {
                    if (collected.size >= cappedLimit) break
                    if (isShow && !includeTv) continue
                    if (!isShow && !includeMovies) continue
                    val resolved = searchTmdbByTitleAndYear(
                        title = title,
                        year = year,
                        preferredMediaType = if (isShow) "show" else "movie"
                    ) ?: continue
                    val resolvedIsShow = resolved.mediaType.equals("show", true)
                    val key = "${if (resolvedIsShow) "show" else "movie"}/${resolved.tmdbId}"
                    val isCam = CamVideoDetector.isCam(title = resolved.title)
                    addCandidate(
                        CuratedDiscoverItem(
                            card = EmberCard(
                                key = key,
                                type = if (resolvedIsShow) "show" else "movie",
                                title = resolved.title,
                                year = resolved.year.takeIf { it > 1900 },
                                poster = resolved.posterUrl,
                                imdb = resolved.rating.takeIf { it > 0.0 },
                                imdbId = resolved.imdbId.takeIf { it.isNotBlank() },
                                isCam = isCam
                            ),
                            imdbId = resolved.imdbId,
                            imdbRating = formatRatingOneDecimal(resolved.rating),
                            categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                            isCam = isCam,
                            sourceReason = "Recommended for you"
                        )
                    )
                }
            }

            // 2. Multi-page TMDB recommendations seeded from personal rating >= 3, watchlists, and watched items
            val activeSeeds = watchHistory
                .filter { it.tmdbId > 0 }
                .sortedByDescending { it.lastWatchedAtMs }
                .take(10)
            for (seed in activeSeeds) {
                if (collected.size >= cappedLimit) break
                val seedPages = if (activeSeeds.size <= 4) 1..2 else 1..1
                for (page in seedPages) {
                    if (collected.size >= cappedLimit) break
                    if (seed.isShow && includeTv) {
                        val recs = runCatching { tmdbService.getTvRecommendations(seed.tmdbId, page = page) }.getOrNull()
                        val results = recs?.results.orEmpty()
                        results.forEach { dto ->
                            addCandidate(
                                mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = true,
                                    categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                    sourceReason = "Because you liked ${seed.title}"
                                )
                            )
                        }
                        if (results.isEmpty()) break
                    } else if (!seed.isShow && includeMovies) {
                        val recs = runCatching { tmdbService.getMovieRecommendations(seed.tmdbId, page = page) }.getOrNull()
                        val results = recs?.results.orEmpty()
                        results.forEach { dto ->
                            addCandidate(
                                mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = false,
                                    categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                    sourceReason = "Because you liked ${seed.title}"
                                )
                            )
                        }
                        if (results.isEmpty()) break
                    }
                }
            }

            // 3. Multi-page popular & top-rated TMDB movie & TV discovery fills (strictly excluding watched)
            val fillSpecs = listOf(
                Triple("popularity.desc", POPULAR_MIN_RATING, POPULAR_MIN_VOTE_COUNT),
                Triple("vote_average.desc", 7.4, 350)
            )
            for ((sortBy, minRating, minVotes) in fillSpecs) {
                if (collected.size >= cappedLimit) break
                for (page in 1..4) {
                    if (collected.size >= cappedLimit) break
                    val tvItems = if (includeTv) {
                        runCatching {
                            tmdbService.discoverTv(
                                sortBy = sortBy,
                                voteAverageGte = minRating,
                                voteCountGte = minVotes,
                                page = page
                            )
                        }.getOrNull()?.results.orEmpty().map { dto ->
                            mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = true,
                                categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                sourceReason = if (sortBy == "vote_average.desc") "Top Rated on TMDB" else "Top Picks on TMDB"
                            )
                        }
                    } else emptyList()

                    val movieItems = if (includeMovies) {
                        runCatching {
                            tmdbService.discoverMovies(
                                sortBy = sortBy,
                                voteAverageGte = minRating,
                                voteCountGte = minVotes,
                                page = page
                            )
                        }.getOrNull()?.results.orEmpty().map { dto ->
                            mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = false,
                                categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                sourceReason = if (sortBy == "vote_average.desc") "Top Rated on TMDB" else "Top Picks on TMDB"
                            )
                        }
                    } else emptyList()

                    // Interleave TV & Movies so All mode stays balanced across both media types
                    val maxLen = maxOf(tvItems.size, movieItems.size)
                    for (idx in 0 until maxLen) {
                        if (collected.size >= cappedLimit) break
                        if (idx < tvItems.size) addCandidate(tvItems[idx])
                        if (idx < movieItems.size) addCandidate(movieItems[idx])
                    }
                    if (tvItems.isEmpty() && movieItems.isEmpty()) break
                }
            }
        }

        // 4. Live vSeeBox catalog fill (excludes already watched)
        if (collected.size < cappedLimit && catalogFallbackCards.isNotEmpty()) {
            ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards.filterNot { isExcluded(it.key, it.title) },
                mediaType = mediaType,
                hideCam = hideCam,
                categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                sourceReason = "Recommended on vSeeBox",
                limit = cappedLimit
            ).forEach(::addCandidate)
        }

        // 5. Resilient curated fallback so Recommended is never sparse or empty (excludes already watched)
        if (collected.isEmpty()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU,
                mediaType = mediaType,
                hideCam = hideCam,
                limit = cappedLimit
            ).forEach(::addCandidate)
        }

        collected.values.take(cappedLimit)
    }

    /**
     * Newly Available: driven directly by TMDB's "New on Streaming" discovery presets
     * (`/discover/movie` and `/discover/tv` with `watch_region=US` and
     * `with_watch_monetization_types=flatrate|free|ads`), normalized with US streaming provider
     * metadata, cached per media type/day, and merged with validated local newly added catalog items.
     */
    suspend fun fetchNewlyAvailable(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        catalogNewCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val normalizedMedia = mediaType?.trim()?.lowercase(Locale.US).orEmpty().ifBlank { "all" }
        val cacheKey = "$normalizedMedia|$hideCam|$todayIso|${catalogNewCards.size}|$limit"
        val now = nowProvider()
        newlyAvailableCache[cacheKey]?.let { cached ->
            if ((now - cached.cachedAtMs) < DISCOVER_CACHE_TTL_MS && cached.value.isNotEmpty()) {
                return@withContext cached.value
            }
        }

        val window = CuratedDateWindowPolicy.newlyAvailableWindow(todayIso)
        val cutoff60Iso = window.startIso
        val windowEndIso = window.endIso
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val includeTv = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("movie", true)
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        // 1. Primary TMDB v3 "Newly Available" discovery (strictly today - 60 days .. today, with_original_language=en)
        if (isTmdbConfigured()) {
            val targetLimit = limit.coerceAtLeast(1)
            val maxPages = ((targetLimit + 19) / 20 + 2).coerceIn(3, 6)
            val perKindTarget = if (includeMovies && includeTv) ((targetLimit + 1) / 2).coerceAtLeast(30) else targetLimit

            if (includeTv) {
                var tvCount = 0
                var page = 1
                var consecutiveEmpty = 0
                while (page <= maxPages && tvCount < perKindTarget) {
                    val recentResp = runCatching {
                        tmdbService.discoverTv(
                            sortBy = "popularity.desc",
                            airDateGte = cutoff60Iso,
                            airDateLte = windowEndIso,
                            watchRegion = "US",
                            withWatchMonetizationTypes = "flatrate|free|ads",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.getOrNull()
                    val premieredResp = runCatching {
                        tmdbService.discoverTv(
                            sortBy = "first_air_date.desc",
                            firstAirDateGte = cutoff60Iso,
                            firstAirDateLte = windowEndIso,
                            watchRegion = "US",
                            withWatchMonetizationTypes = "flatrate|free|ads",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.getOrNull()
                    val streamingRecentAired = recentResp?.results.orEmpty()
                    val streamingPremiered = premieredResp?.results.orEmpty()
                    if (streamingRecentAired.isEmpty() && streamingPremiered.isEmpty()) break

                    val beforeTv = tvCount
                    (streamingPremiered + streamingRecentAired)
                        .distinctBy { it.id }
                        .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val firstAir = NewlyAvailableValidator.normalizeIsoDate(dto.firstAirDate)
                            val recentDate = firstAir?.takeIf { window.contains(it) } ?: windowEndIso
                            if (window.contains(recentDate)) {
                                val item = mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = true,
                                    categoryTag = DiscoverCategory.NEWLY_AVAILABLE.label,
                                    sourceReason = "New on Streaming • ${WatchProgressRepository.formatIsoAirDate(recentDate)}"
                                ).let { base ->
                                    base.copy(
                                        card = base.card.copy(lastAirDate = recentDate, addedAt = windowEndIso),
                                        releaseDate = recentDate,
                                        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(recentDate)
                                    )
                                }
                                if (!hideCam || !item.isCam) {
                                    if (collected.putIfAbsent(item.card.key, item) == null) {
                                        tvCount += 1
                                    }
                                }
                            }
                        }
                    val maxTotalPages = maxOf(recentResp?.totalPages ?: 0, premieredResp?.totalPages ?: 0)
                    if (tvCount == beforeTv) consecutiveEmpty += 1 else consecutiveEmpty = 0
                    if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                    page += 1
                }
            }

            if (includeMovies) {
                var movieCount = 0
                var page = 1
                var consecutiveEmpty = 0
                while (page <= maxPages && movieCount < perKindTarget) {
                    val primaryResp = runCatching {
                        tmdbService.discoverMovies(
                            sortBy = "primary_release_date.desc",
                            primaryReleaseDateGte = cutoff60Iso,
                            primaryReleaseDateLte = windowEndIso,
                            region = "US",
                            watchRegion = "US",
                            withWatchMonetizationTypes = "flatrate|free|ads",
                            withReleaseType = "4|5|6",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.getOrNull()
                    val primaryStreamingMovies = primaryResp?.results.orEmpty()
                    val broadenedResp = if (primaryStreamingMovies.size < 12) {
                        runCatching {
                            tmdbService.discoverMovies(
                                sortBy = "popularity.desc",
                                primaryReleaseDateGte = cutoff60Iso,
                                primaryReleaseDateLte = windowEndIso,
                                region = "US",
                                watchRegion = "US",
                                withWatchMonetizationTypes = "flatrate|free|ads",
                                withOriginalLanguage = origLang,
                                page = page
                            )
                        }.getOrNull()
                    } else null
                    val broadenedStreamingMovies = broadenedResp?.results.orEmpty()
                    if (primaryStreamingMovies.isEmpty() && broadenedStreamingMovies.isEmpty()) break

                    val beforeMovie = movieCount
                    (primaryStreamingMovies + broadenedStreamingMovies)
                        .distinctBy { it.id }
                        .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val releaseIso = NewlyAvailableValidator.normalizeIsoDate(dto.releaseDate) ?: windowEndIso
                            if (window.contains(releaseIso)) {
                                val item = mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = false,
                                    categoryTag = DiscoverCategory.NEWLY_AVAILABLE.label,
                                    sourceReason = "New on Streaming • ${WatchProgressRepository.formatIsoAirDate(releaseIso)}"
                                ).let { base ->
                                    base.copy(
                                        card = base.card.copy(releaseDate = releaseIso, addedAt = windowEndIso),
                                        releaseDate = releaseIso,
                                        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseIso)
                                    )
                                }
                                if (!hideCam || !item.isCam) {
                                    if (collected.putIfAbsent(item.card.key, item) == null) {
                                        movieCount += 1
                                    }
                                }
                            }
                        }
                    val maxTotalPages = maxOf(primaryResp?.totalPages ?: 0, broadenedResp?.totalPages ?: 0)
                    if (movieCount == beforeMovie) consecutiveEmpty += 1 else consecutiveEmpty = 0
                    if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                    page += 1
                }
            }

            // Enrich top TMDB streaming results with US watch providers & originating networks
            if (collected.isNotEmpty()) {
                val providerSem = Semaphore(4)
                val toEnrich = collected.values.take(12)
                val enrichedList = coroutineScope {
                    toEnrich.map { item ->
                        async {
                            if (item.card.tmdbId <= 0) return@async item
                            providerSem.withPermit {
                                if (item.card.isShow) {
                                    val tv = runCatching {
                                        tmdbService.getTvDetails(item.card.tmdbId, appendToResponse = "watch/providers")
                                    }.getOrNull() ?: return@withPermit item
                                    val netNames = tv.networks.map { it.name }.filter { it.isNotBlank() }
                                    val (_, combinedUs) = resolveServiceAndProviderInfo(netNames, tv.watchProviders)
                                    if (combinedUs.isEmpty() && netNames.isEmpty()) item
                                    else item.copy(
                                        card = item.card.copy(
                                            services = (item.card.services + combinedUs).distinct(),
                                            networks = (item.card.networks + netNames).distinct()
                                        ),
                                        networks = (item.networks + netNames).distinct()
                                    )
                                } else {
                                    val mv = runCatching {
                                        tmdbService.getMovieDetails(item.card.tmdbId, appendToResponse = "watch/providers")
                                    }.getOrNull() ?: return@withPermit item
                                    val (_, combinedUs) = resolveServiceAndProviderInfo(emptyList(), mv.watchProviders)
                                    if (combinedUs.isEmpty()) item
                                    else item.copy(
                                        card = item.card.copy(
                                            services = (item.card.services + combinedUs).distinct()
                                        )
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                enrichedList.forEach { enriched ->
                    collected[enriched.card.key] = enriched
                }
            }
        }

        // 2. Merge strictly validated vSeeBox catalog-reported newly added cards (14-day added + 30-day air recency)
        for (card in catalogNewCards) {
            if (collected.size >= limit.coerceAtLeast(1) * 2) break
            if (card.isShow && !includeTv) continue
            if (!card.isShow && !includeMovies) continue
            val isCam = card.isCamRelease
            if (hideCam && isCam) continue

            var verifiedAirDate = NewlyAvailableValidator.normalizeIsoDate(card.lastAirDate)
                ?: NewlyAvailableValidator.normalizeIsoDate(card.releaseDate)
            if (card.isShow && verifiedAirDate == null && isTmdbConfigured() && card.tmdbId > 0) {
                val tvDetails = runCatching { tmdbService.getTvDetails(card.tmdbId, appendToResponse = "") }.getOrNull()
                verifiedAirDate = NewlyAvailableValidator.normalizeIsoDate(tvDetails?.lastEpisodeToAir?.airDate)
                    ?: NewlyAvailableValidator.normalizeIsoDate(tvDetails?.firstAirDate)
            }

            if (!NewlyAvailableValidator.isCardEligibleForNewlyAvailable(card, todayIso, verifiedAirDate)) {
                continue
            }

            val resolvedRelease = verifiedAirDate ?: card.releaseDate.orEmpty()
            collected.putIfAbsent(
                card.key,
                CuratedDiscoverItem(
                    card = card.copy(
                        releaseDate = resolvedRelease.takeIf { it.isNotBlank() } ?: card.releaseDate,
                        lastAirDate = if (card.isShow) resolvedRelease.takeIf { it.isNotBlank() } ?: card.lastAirDate else card.lastAirDate
                    ),
                    releaseDate = resolvedRelease,
                    expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(resolvedRelease),
                    imdbId = card.imdbId.orEmpty(),
                    imdbRating = formatRatingOneDecimal(card.imdb),
                    categoryTag = DiscoverCategory.NEWLY_AVAILABLE.label,
                    isCam = isCam,
                    sourceReason = "Added in last ${NewlyAvailableValidator.CATALOG_ADDED_WINDOW_DAYS} days"
                )
            )
        }

        // 3. Resilient curated fallback (anchored dynamically within last 14 days so all dates are fresh)
        if (collected.isEmpty()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE,
                mediaType = mediaType,
                hideCam = hideCam,
                todayIso = todayIso,
                limit = limit
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        val finalItems = collected.values
            .sortedByDescending { it.releaseDate }
            .take(limit.coerceAtLeast(1))
        if (finalItems.isNotEmpty()) {
            newlyAvailableCache[cacheKey] = TimedCacheEntry(finalItems, now)
        }
        finalItems
    }

    /**
     * Global Popular Items via TMDB (`/movie/popular` & `/tv/popular`, falling back to
     * `/discover/movie?sort_by=popularity.desc` & `/discover/tv?sort_by=popularity.desc`).
     * Supports `mediaType = null/"all"`, `"movie"`, or `"show"` and preserves full TMDB
     * metadata so active UI filters (genre, rating, year, watched, streaming service, CAM)
     * work seamlessly on every screen where Popular appears.
     */
    suspend fun fetchPopularGlobal(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val cappedLimit = limit.coerceAtLeast(1)
        val includeTv = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("movie", true)

        val candidatesByKey = LinkedHashMap<String, Pair<Double, CuratedDiscoverItem>>()
        val maxPages = ((cappedLimit + 19) / 20 + 2).coerceIn(3, 6)
        val perKindTarget = if (includeMovies && includeTv) ((cappedLimit + 1) / 2).coerceAtLeast(30) else cappedLimit

        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        if (isTmdbConfigured()) {
            if (includeMovies) {
                var movieCount = 0
                var page = 1
                while (page <= maxPages && movieCount < perKindTarget) {
                    val discoverResp = runCatching {
                        tmdbService.discoverMovies(
                            sortBy = "popularity.desc",
                            region = "US",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.getOrNull()
                    val fallbackResp = if (discoverResp?.results.isNullOrEmpty()) {
                        runCatching { tmdbService.getPopularMovies(region = "US", page = page) }.getOrNull()
                    } else null
                    val resp = fallbackResp ?: discoverResp
                    val rawDtos = resp?.results.orEmpty()
                    if (rawDtos.isEmpty()) break
                    val beforeCount = movieCount
                    rawDtos.filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val item = mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = false,
                                categoryTag = DiscoverCategory.POPULAR.label,
                                sourceReason = "Popular on TMDB"
                            )
                            if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                                if (candidatesByKey.putIfAbsent(
                                        item.card.key,
                                        (dto.popularity ?: dto.voteAverage ?: 0.0) to item
                                    ) == null
                                ) {
                                    movieCount += 1
                                }
                            }
                        }
                    val totalPages = resp?.totalPages ?: 1
                    if ((totalPages > 0 && page >= totalPages) || movieCount == beforeCount) break
                    page += 1
                }
            }
            if (includeTv) {
                var tvCount = 0
                var page = 1
                while (page <= maxPages && tvCount < perKindTarget) {
                    val discoverResp = runCatching {
                        tmdbService.discoverTv(
                            sortBy = "popularity.desc",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.getOrNull()
                    val fallbackResp = if (discoverResp?.results.isNullOrEmpty()) {
                        runCatching { tmdbService.getPopularTv(page = page) }.getOrNull()
                    } else null
                    val resp = fallbackResp ?: discoverResp
                    val rawDtos = resp?.results.orEmpty()
                    if (rawDtos.isEmpty()) break
                    val beforeCount = tvCount
                    rawDtos.filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val item = mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = true,
                                categoryTag = DiscoverCategory.POPULAR.label,
                                sourceReason = "Popular on TMDB"
                            )
                            if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                                if (candidatesByKey.putIfAbsent(
                                        item.card.key,
                                        (dto.popularity ?: dto.voteAverage ?: 0.0) to item
                                    ) == null
                                ) {
                                    tvCount += 1
                                }
                            }
                        }
                    val totalPages = resp?.totalPages ?: 1
                    if ((totalPages > 0 && page >= totalPages) || tvCount == beforeCount) break
                    page += 1
                }
            }
        }

        val resolved = candidatesByKey.values
            .sortedByDescending { it.first }
            .map { it.second }
            .take(cappedLimit)

        if (resolved.isNotEmpty()) return@withContext resolved

        if (catalogFallbackCards.isNotEmpty()) {
            val fromCatalog = ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards,
                mediaType = mediaType,
                hideCam = hideCam,
                categoryTag = DiscoverCategory.POPULAR.label,
                sourceReason = "Popular on TMDB",
                limit = cappedLimit
            )
            if (fromCatalog.isNotEmpty()) return@withContext fromCatalog
        }

        ResilientCuratedFallbackCatalog.forDiscoverCategory(
            category = DiscoverCategory.POPULAR,
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            limit = cappedLimit
        )
    }

    /**
     * Primary TMDB paged catalog fetcher for Full Catalog (Home & Discover).
     * Strictly paging-safe: returns unfiltered TMDB catalog items for [page] without dropping
     * items by Room/Streaming Now availability inside page loading. Availability is joined
     * reactively downstream by composite `(tmdbId, isTvShow)` key.
     */
    suspend fun fetchTmdbCatalogPage(
        mediaType: String,
        page: Int,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
    ): com.example.ember.EmberSearchResponse = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val isShow = mediaType.equals("show", ignoreCase = true) || mediaType.equals("tv", ignoreCase = true)
        if (!isTmdbConfigured()) {
            return@withContext com.example.ember.EmberSearchResponse(
                total = 0,
                page = safePage,
                per = 20,
                results = emptyList()
            )
        }

        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val response = if (isShow) {
            runCatching {
                tmdbService.discoverTv(
                    sortBy = "popularity.desc",
                    voteCountGte = 25,
                    withOriginalLanguage = origLang,
                    page = safePage
                )
            }.onFailure {
                com.example.data.remote.TmdbDebugLogger.logError("fetchTmdbCatalogPage[tv,p=$safePage] failed", it)
            }.getOrNull()
        } else {
            runCatching {
                tmdbService.discoverMovies(
                    sortBy = "popularity.desc",
                    voteCountGte = 25,
                    withOriginalLanguage = origLang,
                    page = safePage
                )
            }.onFailure {
                com.example.data.remote.TmdbDebugLogger.logError("fetchTmdbCatalogPage[movie,p=$safePage] failed", it)
            }.getOrNull()
        }

        val dtos = response?.results.orEmpty()
        val cards = dtos.mapNotNull { dto ->
            val id = dto.id
            if (id <= 0) return@mapNotNull null
            val item = mapTmdbSearchItemToCurated(
                dto = dto,
                isShow = isShow,
                categoryTag = DiscoverCategory.FULL_CATALOG.label,
                sourceReason = "TMDB Full Catalog"
            )
            if (!CamVideoDetector.shouldInclude(item.isCam, hideCam)) return@mapNotNull null
            item.card.copy(
                availableOnVseeBox = false,
                catalogStatus = if (VSeeBoxCatalogCrossReferencer.isReleasedOrAvailable(item.card)) {
                    VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW
                } else {
                    VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON
                }
            )
        }.distinctBy { it.key }

        val totalResults = (response?.totalResults ?: cards.size).coerceAtLeast(cards.size)
        val perPage = dtos.size.coerceAtLeast(20)
        com.example.ember.EmberSearchResponse(
            total = totalResults,
            page = safePage,
            per = perPage,
            results = cards
        )
    }

    /**
     * Popular: top 20 watched over the last 3 months with rating >= 6.5/10 and >= 20 ratings,
     * with resilient fallbacks when TMDB returns empty or is unconfigured.
     */
    suspend fun fetchPopularLast3Months(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val cappedLimit = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val threeMonthsAgoIso = addMonthsIso(todayIso, -POPULAR_WINDOW_MONTHS)
        val includeTv = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)

        val candidates = mutableListOf<Pair<Double, CuratedDiscoverItem>>()

        if (isTmdbConfigured()) {
            if (includeTv) {
                runCatching {
                    tmdbService.discoverTv(
                        sortBy = "popularity.desc",
                        firstAirDateGte = threeMonthsAgoIso,
                        firstAirDateLte = todayIso,
                        voteAverageGte = POPULAR_MIN_RATING,
                        voteCountGte = POPULAR_MIN_VOTE_COUNT,
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty().forEach { dto ->
                    val rating = dto.voteAverage ?: 0.0
                    val votes = dto.voteCount ?: 0
                    val releaseIso = dto.firstAirDate?.trim()?.take(10).orEmpty()
                    val inWindow = releaseIso.isBlank() || (releaseIso.length == 10 && releaseIso in threeMonthsAgoIso..todayIso)
                    if (rating >= POPULAR_MIN_RATING && votes >= POPULAR_MIN_VOTE_COUNT && inWindow) {
                        val item = mapTmdbSearchItemToCurated(
                            dto = dto,
                            isShow = true,
                            categoryTag = DiscoverCategory.POPULAR.label,
                            sourceReason = "Popular • ${formatRatingOneDecimal(rating)}/10 ($votes ratings)"
                        )
                        if (!hideCam || !item.isCam) {
                            candidates += (dto.popularity ?: rating) to item
                        }
                    }
                }
            }
            if (includeMovies) {
                runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        primaryReleaseDateGte = threeMonthsAgoIso,
                        primaryReleaseDateLte = todayIso,
                        voteAverageGte = POPULAR_MIN_RATING,
                        voteCountGte = POPULAR_MIN_VOTE_COUNT,
                        page = 1
                    )
                }.getOrNull()?.results.orEmpty().forEach { dto ->
                    val rating = dto.voteAverage ?: 0.0
                    val votes = dto.voteCount ?: 0
                    val releaseIso = dto.releaseDate?.trim()?.take(10).orEmpty()
                    val inWindow = releaseIso.isBlank() || (releaseIso.length == 10 && releaseIso in threeMonthsAgoIso..todayIso)
                    if (rating >= POPULAR_MIN_RATING && votes >= POPULAR_MIN_VOTE_COUNT && inWindow) {
                        val item = mapTmdbSearchItemToCurated(
                            dto = dto,
                            isShow = false,
                            categoryTag = DiscoverCategory.POPULAR.label,
                            sourceReason = "Popular • ${formatRatingOneDecimal(rating)}/10 ($votes ratings)"
                        )
                        if (!hideCam || !item.isCam) {
                            candidates += (dto.popularity ?: rating) to item
                        }
                    }
                }
            }
        }

        val resolved = candidates
            .sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.card.key }
            .take(cappedLimit)

        if (resolved.isNotEmpty()) return@withContext resolved

        if (catalogFallbackCards.isNotEmpty()) {
            val fromCatalog = ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards,
                mediaType = mediaType,
                hideCam = hideCam,
                categoryTag = DiscoverCategory.POPULAR.label,
                sourceReason = "Popular on vSeeBox",
                limit = cappedLimit
            )
            if (fromCatalog.isNotEmpty()) return@withContext fromCatalog
        }

        ResilientCuratedFallbackCatalog.forDiscoverCategory(
            category = DiscoverCategory.POPULAR,
            mediaType = mediaType,
            hideCam = hideCam,
            todayIso = todayIso,
            limit = cappedLimit
        )
    }

    /**
     * Coming Soon: strictly unreleased future Movies (next 6 months) and TV Shows (next 3 months)
     * populated via TMDB, strictly excluding any item already released/available (`releaseDate <= today`)
     * or already present in the local Heat VOD (`com.google.heatvod`) or VOD Ultra
     * (`com.google.heatvodultra`) catalog index.
     */
    suspend fun fetchComingSoon(
        mediaType: String? = null,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT,
        excludedCatalogIndex: VSeeBoxCatalogCrossReferencer.CatalogIndex? = null
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val window = CuratedDateWindowPolicy.comingSoonWindow(todayIso)
        val windowStartIso = window.startIso
        val windowEndIso = window.endIso
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val includeTv = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("show", true) || mediaType.equals("tv", true)
        val includeMovies = mediaType == null || mediaType.equals("all", true) ||
            mediaType.equals("movie", true)

        val collected = LinkedHashMap<String, CuratedDiscoverItem>()
        val unfilteredTmdb = LinkedHashMap<String, CuratedDiscoverItem>()
        val eligibleBases = LinkedHashMap<String, CuratedDiscoverItem>()

        val targetLimit = limit.coerceAtLeast(1)
        val maxPages = ((targetLimit + 19) / 20 + 3).coerceIn(4, 8)
        val perKindTarget = if (includeMovies && includeTv) ((targetLimit + 1) / 2).coerceAtLeast(30) else targetLimit

        if (isTmdbConfigured()) {
            if (includeTv) {
                var tvCount = 0
                var page = 1
                var consecutiveEmpty = 0
                while (page <= maxPages && tvCount < perKindTarget) {
                    val tvDiscoverResp = runCatching {
                        tmdbService.discoverTv(
                            sortBy = "first_air_date.asc",
                            firstAirDateGte = windowStartIso,
                            firstAirDateLte = windowEndIso,
                            withOriginalLanguage = origLang,
                            withStatus = VSeeBoxCatalogCrossReferencer.TMDB_COMING_SOON_ACTIVE_TV_STATUS,
                            page = page
                        )
                    }.onFailure {
                        TmdbDebugLogger.logError("fetchComingSoon.discoverTv(firstAirDate,p=$page) failed", it)
                    }.getOrNull()
                    val tvCalendarResp = runCatching {
                        tmdbService.discoverTv(
                            sortBy = "popularity.desc",
                            airDateGte = windowStartIso,
                            airDateLte = windowEndIso,
                            withOriginalLanguage = origLang,
                            withStatus = VSeeBoxCatalogCrossReferencer.TMDB_COMING_SOON_ACTIVE_TV_STATUS,
                            page = page
                        )
                    }.onFailure {
                        TmdbDebugLogger.logError("fetchComingSoon.discoverTv(airDate,p=$page) failed", it)
                    }.getOrNull()

                    val tvDiscoverDtos = tvDiscoverResp?.results.orEmpty()
                    val tvCalendarUpcomingDtos = tvCalendarResp?.results.orEmpty()
                    if (tvDiscoverDtos.isEmpty() && tvCalendarUpcomingDtos.isEmpty()) break

                    val beforeCount = tvCount
                    (tvDiscoverDtos + tvCalendarUpcomingDtos)
                        .distinctBy { it.id }
                        .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val releaseIso = WatchProgressRepository.normalizeValidIsoDate(dto.firstAirDate).orEmpty()
                            if (window.contains(releaseIso)) {
                                val base = mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = true,
                                    categoryTag = DiscoverCategory.COMING_SOON.label,
                                    sourceReason = "Premieres ${WatchProgressRepository.formatIsoAirDate(releaseIso)}"
                                ).let { item ->
                                    item.copy(
                                        card = item.card.copy(
                                            releaseDate = releaseIso,
                                            availableOnVseeBox = false,
                                            catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON
                                        )
                                    )
                                }
                                if (!hideCam || !base.isCam) {
                                    unfilteredTmdb.putIfAbsent(base.card.key, base)
                                    if (eligibleBases.putIfAbsent(base.card.key, base) == null) {
                                        tvCount += 1
                                    }
                                }
                            }
                        }
                    val maxTotalPages = maxOf(tvDiscoverResp?.totalPages ?: 0, tvCalendarResp?.totalPages ?: 0)
                    if (tvCount == beforeCount) consecutiveEmpty += 1 else consecutiveEmpty = 0
                    if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                    page += 1
                }
            }

            if (includeMovies) {
                var movieCount = 0
                var page = 1
                var consecutiveEmpty = 0
                while (page <= maxPages && movieCount < perKindTarget) {
                    val discoverMovieResp = runCatching {
                        tmdbService.discoverMovies(
                            sortBy = "primary_release_date.asc",
                            primaryReleaseDateGte = windowStartIso,
                            primaryReleaseDateLte = windowEndIso,
                            region = "US",
                            withOriginalLanguage = origLang,
                            page = page
                        )
                    }.onFailure {
                        TmdbDebugLogger.logError("fetchComingSoon.discoverMovies(p=$page) failed", it)
                    }.getOrNull()
                    val upcomingMovieResp = runCatching {
                        tmdbService.getUpcomingMovies(region = "US", page = page)
                    }.onFailure {
                        TmdbDebugLogger.logError("fetchComingSoon.getUpcomingMovies(p=$page) failed", it)
                    }.getOrNull()

                    val discoverMovieDtos = discoverMovieResp?.results.orEmpty()
                    val upcomingMovieDtos = upcomingMovieResp?.results.orEmpty()
                    if (discoverMovieDtos.isEmpty() && upcomingMovieDtos.isEmpty()) break

                    val beforeCount = movieCount
                    (discoverMovieDtos + upcomingMovieDtos)
                        .distinctBy { it.id }
                        .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                        .forEach { dto ->
                            val releaseIso = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate).orEmpty()
                            if (window.contains(releaseIso)) {
                                val base = mapTmdbSearchItemToCurated(
                                    dto = dto,
                                    isShow = false,
                                    categoryTag = DiscoverCategory.COMING_SOON.label,
                                    sourceReason = "Releases ${WatchProgressRepository.formatIsoAirDate(releaseIso)}"
                                ).let { item ->
                                    item.copy(
                                        card = item.card.copy(
                                            releaseDate = releaseIso,
                                            availableOnVseeBox = false,
                                            catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_COMING_SOON
                                        )
                                    )
                                }
                                if (!hideCam || !base.isCam) {
                                    unfilteredTmdb.putIfAbsent(base.card.key, base)
                                    if (eligibleBases.putIfAbsent(base.card.key, base) == null) {
                                        movieCount += 1
                                    }
                                }
                            }
                        }
                    val maxTotalPages = maxOf(discoverMovieResp?.totalPages ?: 0, upcomingMovieResp?.totalPages ?: 0)
                    if (movieCount == beforeCount) consecutiveEmpty += 1 else consecutiveEmpty = 0
                    if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                    page += 1
                }
            }

            if (eligibleBases.isNotEmpty()) {
                val sem = Semaphore(DISCOVER_ENRICHMENT_CONCURRENCY)
                val enrichedItems = coroutineScope {
                    eligibleBases.values.map { base ->
                        async {
                            sem.withPermit {
                                enrichDiscoverItemWithImdbAndTrailer(base)
                            }
                        }
                    }.awaitAll()
                }
                enrichedItems.forEach { enriched ->
                    collected.putIfAbsent(enriched.card.key, enriched)
                }
            }
        } else {
            TmdbDebugLogger.logWarn("fetchComingSoon(${mediaType ?: "all"}): TMDB API key not configured")
        }

        if (collected.isEmpty() && !isTmdbConfigured()) {
            ResilientCuratedFallbackCatalog.forDiscoverCategory(
                category = DiscoverCategory.COMING_SOON,
                mediaType = mediaType,
                hideCam = hideCam,
                todayIso = todayIso,
                limit = limit,
                fallbackReason = "tmdb_api_key_unconfigured"
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        val rawList = collected.values.toList()
        val filteredList = VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
            items = rawList,
            index = null, // Bypass VOD availability exclusion for Coming Soon
            todayIso = todayIso
        )
        TmdbDebugLogger.logComingSoonFilter(
            caller = "MetadataRepository.fetchComingSoon(${mediaType ?: "all"})",
            rawCount = maxOf(rawList.size, unfilteredTmdb.size),
            filteredCount = filteredList.size,
            keptUnfiltered = false
        )
        filteredList
            .sortedBy { it.releaseDate }
            .take(limit.coerceAtLeast(1))
    }

    /**
     * In Theatres Now: current theatrical movies strictly within `today - 30 days .. today + 7 days`
     * via TMDB v3 `/discover/movie` (`with_release_type=2|3`, `with_original_language=en`) merged with
     * `/movie/now_playing`, enriched with IMDb details and YouTube trailer key. Bypasses VOD gate.
     */
    suspend fun fetchInTheatresNow(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val targetLimit = limit.coerceAtLeast(1)
        val window = CuratedDateWindowPolicy.inTheatresNowWindow(todayIso)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val results = mutableListOf<CuratedDiscoverItem>()
        if (isTmdbConfigured()) {
            val baseCandidatesByKey = LinkedHashMap<String, CuratedDiscoverItem>()
            val maxPages = ((targetLimit + 19) / 20 + 2).coerceIn(3, 6)
            var page = 1
            var consecutiveEmpty = 0
            while (page <= maxPages && baseCandidatesByKey.size < targetLimit) {
                val discoverResp = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        primaryReleaseDateGte = window.startIso,
                        primaryReleaseDateLte = window.endIso,
                        region = "US",
                        withReleaseType = "2|3",
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.getOrNull()
                val nowPlayingResp = runCatching {
                    tmdbService.getNowPlayingMovies(page = page, region = "US")
                }.getOrNull()
                val discoverTheatrical = discoverResp?.results.orEmpty()
                val nowPlaying = nowPlayingResp?.results.orEmpty()
                if (discoverTheatrical.isEmpty() && nowPlaying.isEmpty()) break

                val beforeSize = baseCandidatesByKey.size
                (discoverTheatrical + nowPlaying)
                    .distinctBy { it.id }
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                    .forEach { dto ->
                        val releaseIso = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate)
                        if (releaseIso != null && !window.contains(releaseIso)) return@forEach
                        val base = mapTmdbSearchItemToCurated(
                            dto = dto,
                            isShow = false,
                            categoryTag = DiscoverCategory.IN_THEATRES_NOW.label,
                            sourceReason = "In Theatres Now"
                        )
                        if (CamVideoDetector.shouldInclude(base.isCam, hideCam)) {
                            baseCandidatesByKey.putIfAbsent(base.card.key, base)
                        }
                    }
                val maxTotalPages = maxOf(discoverResp?.totalPages ?: 0, nowPlayingResp?.totalPages ?: 0)
                if (baseCandidatesByKey.size == beforeSize) consecutiveEmpty += 1 else consecutiveEmpty = 0
                if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                page += 1
            }
            val baseCandidates = baseCandidatesByKey.values.toList()

            if (baseCandidates.isNotEmpty()) {
                val sem = Semaphore(DISCOVER_ENRICHMENT_CONCURRENCY)
                val enrichedCandidates = coroutineScope {
                    baseCandidates.map { base ->
                        async {
                            sem.withPermit {
                                enrichDiscoverItemWithImdbAndTrailer(base)
                            }
                        }
                    }.awaitAll()
                }
                for (enriched in enrichedCandidates) {
                    if (results.size >= targetLimit) break
                    if (!CamVideoDetector.shouldInclude(enriched.isCam, hideCam)) continue
                    results += enriched
                }
            }
        }
        if (results.isNotEmpty()) return@withContext results

        if (catalogFallbackCards.isNotEmpty()) {
            val fromCatalog = ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards,
                mediaType = "movie",
                hideCam = hideCam,
                categoryTag = DiscoverCategory.IN_THEATRES_NOW.label,
                sourceReason = "In Theatres Now",
                limit = limit
            )
            if (fromCatalog.isNotEmpty()) return@withContext fromCatalog
        }

        ResilientCuratedFallbackCatalog.forRail(
            railId = com.example.ember.HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW,
            mediaType = "movie",
            hideCam = hideCam,
            todayIso = todayIso,
            limit = limit
        )
    }

    /**
     * Theatre Guide: fetches active US theatrical releases from TMDB `/movie/now_playing?region=US`
     * across Pages 1 & 2, filtering strictly for `vote_count >= minVoteCount` (default 30), and
     * enriches each title with full Nabo theatrical metadata (specific US theatrical release date,
     * MPAA certification, runtime, IMDb rating & votes, Rotten Tomatoes %, Metascore, Director,
     * Top Cast, Synopsis, backdrop fanart, and YouTube trailer key).
     *
     * Falls back cleanly to broadened TMDB results or [ResilientCuratedFallbackCatalog.theatreGuide]
     * if TMDB is unconfigured or unreachable so Theatre Guide never renders empty.
     */
    suspend fun fetchTheatreGuideMovies(
        region: String = "US",
        pages: IntRange = 1..2,
        minVoteCount: Int = 30,
        limit: Int = 40
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val seenIds = LinkedHashSet<Int>()
        val candidates = mutableListOf<TmdbSearchItemDto>()
        val relaxedCandidates = mutableListOf<TmdbSearchItemDto>()
        if (isTmdbConfigured()) {
            for (page in pages) {
                val pageResults = runCatching {
                    tmdbService.getNowPlayingMovies(page = page, region = region)
                }.getOrNull()?.results.orEmpty()
                for (dto in pageResults) {
                    if (dto.id <= 0) continue
                    if (relaxedCandidates.none { it.id == dto.id }) {
                        relaxedCandidates += dto
                    }
                    if ((dto.voteCount ?: 0) < minVoteCount) continue
                    if (seenIds.add(dto.id)) {
                        candidates += dto
                    }
                }
            }
        }

        val chosen = if (candidates.isNotEmpty()) candidates else relaxedCandidates
        val capped = chosen.take(limit.coerceAtLeast(1))
        val results = mutableListOf<CuratedDiscoverItem>()
        for (dto in capped) {
            val base = mapTmdbSearchItemToCurated(
                dto = dto,
                isShow = false,
                categoryTag = "Theatre Guide",
                sourceReason = "In Theaters Only"
            ).copy(
                backdropUrl = EmberCard.resolvePosterUrl(dto.backdropPath, width = 780).orEmpty(),
                isCam = false,
                theatreAvailability = TheatreAvailabilityStatus.IN_THEATERS_ONLY
            )
            results += enrichTheatreGuideMovie(base)
        }
        if (results.isNotEmpty()) {
            results
        } else {
            ResilientCuratedFallbackCatalog.theatreGuide().take(limit.coerceAtLeast(1))
        }
    }

    /**
     * Enriches a single Theatre Guide movie with TMDB details (US theatrical release date,
     * MPAA rating, runtime, director, top cast, backdrop, YouTube trailer) + OMDb ratings
     * (IMDb rating, IMDb vote count, Rotten Tomatoes %, Metascore).
     */
    suspend fun enrichTheatreGuideMovie(base: CuratedDiscoverItem): CuratedDiscoverItem = withContext(Dispatchers.IO) {
        val tmdbId = base.card.tmdbId
        if (!isTmdbConfigured() || tmdbId <= 0) return@withContext base

        val movie = runCatching {
            tmdbService.getMovieDetails(
                movieId = tmdbId,
                appendToResponse = "external_ids,release_dates,videos,credits"
            )
        }.getOrNull()

        val imdbId = movie?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
            ?: movie?.imdbId?.takeIf { it.startsWith("tt", true) }
            ?: base.imdbId

        val omdbCached = if (imdbId.startsWith("tt", true)) {
            getOrFetchOmdb(imdbId).first
        } else null

        val usReleaseBlock = movie?.releaseDates?.results.orEmpty()
            .firstOrNull { it.iso31661.equals("US", ignoreCase = true) }
        val usEntries = usReleaseBlock?.releaseDates.orEmpty()

        // Prefer US theatrical (type 3) -> limited theatrical (type 2) -> premiere (type 1) -> TMDB release_date
        val specificTheatricalIso = (
            usEntries.firstOrNull { it.type == 3 && !it.releaseDate.isNullOrBlank() }?.releaseDate
                ?: usEntries.firstOrNull { it.type == 2 && !it.releaseDate.isNullOrBlank() }?.releaseDate
                ?: usEntries.firstOrNull { !it.releaseDate.isNullOrBlank() }?.releaseDate
                ?: movie?.releaseDate
                ?: base.releaseDate
            ).take(10)

        val mpaaRating = usEntries.firstOrNull { !it.certification.isNullOrBlank() }?.certification?.trim()
            ?: omdbCached?.rated?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: base.mpaaRating

        val runtimeMinutes = movie?.runtime?.takeIf { it > 0 }
            ?: omdbCached?.runtime?.filter { it.isDigit() }?.toIntOrNull()
            ?: base.runtimeMinutes

        val resolvedRating = omdbCached?.imdbRating?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: formatRatingOneDecimal(movie?.voteAverage).ifBlank { base.imdbRating }

        val formattedVotes = omdbCached?.imdbVotes?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: (movie?.voteCount ?: base.voteCount).takeIf { it > 0 }?.let { formatVoteCountDisplay(it) }
            ?: base.imdbVotes

        val rottenTomatoes = omdbCached?.rottenTomatoes?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: base.rottenTomatoes

        val metascore = omdbCached?.metascore?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: base.metascore

        val crew = movie?.credits?.crew.orEmpty()
        val directors = crew
            .filter { it.job.equals("Director", ignoreCase = true) && it.name.isNotBlank() }
            .map { it.name.trim() }
            .distinct()
        val director = directors.joinToString(", ").ifBlank { base.director }

        val topCast = movie?.credits?.cast.orEmpty()
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
            .ifEmpty { base.topCast }

        val trailerKey = extractYoutubeTrailerKey(movie?.videos)
            ?: runCatching { extractYoutubeTrailerKey(tmdbService.getMovieVideos(tmdbId)) }.getOrNull()
            ?: base.youtubeTrailerKey

        val backdropUrl = EmberCard.resolvePosterUrl(movie?.backdropPath, width = 780)
            ?: EmberCard.resolvePosterUrl(base.backdropUrl, width = 780)
            ?: ""

        val overview = movie?.overview?.takeIf { it.isNotBlank() }
            ?: omdbCached?.plot?.takeIf { it.isNotBlank() && !it.equals("N/A", true) }
            ?: base.overview

        val rtNumber = rottenTomatoes.filter { it.isDigit() }.toDoubleOrNull()
        val mcNumber = metascore.filter { it.isDigit() }.toDoubleOrNull()

        base.copy(
            card = base.card.copy(
                imdbId = imdbId.takeIf { it.isNotBlank() } ?: base.card.imdbId,
                imdb = resolvedRating.toDoubleOrNull() ?: base.card.imdb,
                votes = movie?.voteCount ?: base.card.votes,
                rt = rtNumber ?: base.card.rt,
                mc = mcNumber ?: base.card.mc,
                runtime = runtimeMinutes.takeIf { it > 0 } ?: base.card.runtime,
                releaseDate = specificTheatricalIso.takeIf { it.isNotBlank() } ?: base.card.releaseDate,
                trailerKey = trailerKey ?: base.card.trailerKey
            ),
            overview = overview,
            releaseDate = specificTheatricalIso,
            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(specificTheatricalIso),
            imdbId = imdbId,
            imdbRating = resolvedRating,
            voteCount = movie?.voteCount ?: base.voteCount,
            youtubeTrailerKey = trailerKey,
            mpaaRating = mpaaRating,
            runtimeMinutes = runtimeMinutes,
            imdbVotes = formattedVotes,
            rottenTomatoes = rottenTomatoes,
            metascore = metascore,
            director = director,
            topCast = topCast,
            backdropUrl = backdropUrl
        )
    }

    private fun formatVoteCountDisplay(count: Int): String = when {
        count >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format(java.util.Locale.US, "%,d", count)
        else -> count.toString()
    }

    /**
     * Upcoming Trailers: upcoming & theatrical movies and shows enriched with fresh YouTube trailers.
     */
    suspend fun fetchUpcomingTrailers(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val candidates = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            val upcomingMovies = runCatching { tmdbService.getUpcomingMovies(region = "US", page = 1) }
                .getOrNull()?.results.orEmpty()
            upcomingMovies.take(12).forEach { dto ->
                val item = mapTmdbSearchItemToCurated(
                    dto = dto,
                    isShow = false,
                    categoryTag = "Upcoming Trailers",
                    sourceReason = "Fresh Trailer"
                )
                if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                    candidates.putIfAbsent(item.card.key, item)
                }
            }

            val upcomingTv = runCatching {
                tmdbService.discoverTv(
                    sortBy = "popularity.desc",
                    firstAirDateGte = todayIso,
                    firstAirDateLte = addMonthsIso(todayIso, COMING_SOON_TV_MONTHS),
                    page = 1
                )
            }.getOrNull()?.results.orEmpty()
            upcomingTv.take(10).forEach { dto ->
                val item = mapTmdbSearchItemToCurated(
                    dto = dto,
                    isShow = true,
                    categoryTag = "Upcoming Trailers",
                    sourceReason = "Fresh Trailer"
                )
                if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                    candidates.putIfAbsent(item.card.key, item)
                }
            }
        }

        val withTrailers = mutableListOf<CuratedDiscoverItem>()
        val withoutTrailers = mutableListOf<CuratedDiscoverItem>()
        for (item in candidates.values) {
            if (withTrailers.size >= capped) break
            val videos = runCatching {
                if (item.card.isShow) tmdbService.getTvVideos(item.card.tmdbId)
                else tmdbService.getMovieVideos(item.card.tmdbId)
            }.getOrNull()
            val key = extractYoutubeTrailerKey(videos)
            val updated = if (!key.isNullOrBlank()) {
                item.copy(
                    card = item.card.copy(trailerKey = key),
                    youtubeTrailerKey = key,
                    sourceReason = "Official Trailer"
                )
            } else {
                item
            }
            if (!key.isNullOrBlank()) {
                withTrailers += updated
            } else {
                withoutTrailers += updated
            }
        }
        val combined = (withTrailers + withoutTrailers).take(capped)
        if (combined.isNotEmpty()) {
            combined
        } else {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS,
                hideCam = hideCam,
                todayIso = todayIso,
                limit = capped
            )
        }
    }

    /**
     * Upcoming Movies: strictly unreleased future theatrical & digital movies from TMDB
     * `/movie/upcoming` + `/discover/movie`, excluding already-released items and items
     * already present in the local Heat VOD / VOD Ultra catalog index.
     */
    suspend fun fetchUpcomingMovies(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT,
        excludedCatalogIndex: VSeeBoxCatalogCrossReferencer.CatalogIndex? = null
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val window = CuratedDateWindowPolicy.comingSoonWindow(todayIso)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            val maxPages = ((capped + 19) / 20 + 2).coerceIn(3, 6)
            var page = 1
            var consecutiveEmpty = 0
            while (page <= maxPages && collected.size < capped) {
                val discoverResp = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "primary_release_date.asc",
                        primaryReleaseDateGte = window.startIso,
                        primaryReleaseDateLte = window.endIso,
                        region = "US",
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.onFailure {
                    TmdbDebugLogger.logError("fetchUpcomingMovies.discoverMovies(p=$page) failed", it)
                }.getOrNull()

                val upcomingResp = runCatching { tmdbService.getUpcomingMovies(region = "US", page = page) }
                    .onFailure { TmdbDebugLogger.logError("fetchUpcomingMovies.getUpcomingMovies(p=$page) failed", it) }
                    .getOrNull()

                val discoverDtos = discoverResp?.results.orEmpty()
                val upcomingDtos = upcomingResp?.results.orEmpty()
                if (discoverDtos.isEmpty() && upcomingDtos.isEmpty()) break

                val beforeSize = collected.size
                (discoverDtos + upcomingDtos)
                    .distinctBy { it.id }
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                    .forEach { dto ->
                        val releaseIso = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate).orEmpty()
                        if (window.contains(releaseIso)) {
                            val item = mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = false,
                                categoryTag = DiscoverCategory.COMING_SOON.label,
                                sourceReason = "Releases ${WatchProgressRepository.formatIsoAirDate(releaseIso)}"
                            )
                            if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                                collected.putIfAbsent(item.card.key, item)
                            }
                        }
                    }
                val maxTotalPages = maxOf(discoverResp?.totalPages ?: 0, upcomingResp?.totalPages ?: 0)
                if (collected.size == beforeSize) consecutiveEmpty += 1 else consecutiveEmpty = 0
                if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                page += 1
            }
        } else {
            TmdbDebugLogger.logWarn("fetchUpcomingMovies: TMDB API key not configured")
        }

        if (collected.isEmpty() && !isTmdbConfigured()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES,
                mediaType = "movie",
                hideCam = hideCam,
                todayIso = todayIso,
                limit = capped,
                fallbackReason = "tmdb_api_key_unconfigured"
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        val rawMovies = collected.values.toList()
        val filteredMovies = VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
            items = rawMovies,
            index = null,
            todayIso = todayIso
        )
        TmdbDebugLogger.logComingSoonFilter(
            caller = "MetadataRepository.fetchUpcomingMovies",
            rawCount = rawMovies.size,
            filteredCount = filteredMovies.size,
            keptUnfiltered = false
        )
        filteredMovies
            .sortedBy { it.releaseDate }
            .take(capped)
    }

    /**
     * Upcoming TV Shows: TV series airing/premiering within `today .. today + 60 days` via TMDB v3
     * `/discover/tv` (`first_air_date.gte`/`air_date.gte`, `with_original_language=en`) — never calls
     * non-existent `/3/tv/upcoming` and bypasses VOD exclusion so upcoming titles are never zeroed out.
     */
    suspend fun fetchUpcomingTvShows(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT,
        excludedCatalogIndex: VSeeBoxCatalogCrossReferencer.CatalogIndex? = null
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val window = CuratedDateWindowPolicy.comingSoonWindow(todayIso)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            val maxPages = ((capped + 19) / 20 + 2).coerceIn(3, 6)
            var page = 1
            var consecutiveEmpty = 0
            while (page <= maxPages && collected.size < capped) {
                val firstAirResp = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "first_air_date.asc",
                        firstAirDateGte = window.startIso,
                        firstAirDateLte = window.endIso,
                        withOriginalLanguage = origLang,
                        withStatus = VSeeBoxCatalogCrossReferencer.TMDB_COMING_SOON_ACTIVE_TV_STATUS,
                        page = page
                    )
                }.onFailure {
                    TmdbDebugLogger.logError("fetchUpcomingTvShows.discoverTv(firstAirDate,p=$page) failed", it)
                }.getOrNull()

                val airDateResp = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "popularity.desc",
                        airDateGte = window.startIso,
                        airDateLte = window.endIso,
                        withOriginalLanguage = origLang,
                        withStatus = VSeeBoxCatalogCrossReferencer.TMDB_COMING_SOON_ACTIVE_TV_STATUS,
                        page = page
                    )
                }.onFailure {
                    TmdbDebugLogger.logError("fetchUpcomingTvShows.discoverTv(airDate,p=$page) failed", it)
                }.getOrNull()

                val firstAirDtos = firstAirResp?.results.orEmpty()
                val airDateDtos = airDateResp?.results.orEmpty()
                if (firstAirDtos.isEmpty() && airDateDtos.isEmpty()) break

                val beforeSize = collected.size
                (firstAirDtos + airDateDtos)
                    .distinctBy { it.id }
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                    .forEach { dto ->
                        val releaseIso = WatchProgressRepository.normalizeValidIsoDate(dto.firstAirDate).orEmpty()
                        if (window.contains(releaseIso)) {
                            val item = mapTmdbSearchItemToCurated(
                                dto = dto,
                                isShow = true,
                                categoryTag = DiscoverCategory.COMING_SOON.label,
                                sourceReason = "Premieres ${WatchProgressRepository.formatIsoAirDate(releaseIso)}"
                            )
                            if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                                collected.putIfAbsent(item.card.key, item)
                            }
                        }
                    }
                val maxTotalPages = maxOf(firstAirResp?.totalPages ?: 0, airDateResp?.totalPages ?: 0)
                if (collected.size == beforeSize) consecutiveEmpty += 1 else consecutiveEmpty = 0
                if ((maxTotalPages > 0 && page >= maxTotalPages) || consecutiveEmpty >= 2) break
                page += 1
            }
            if (collected.isNotEmpty()) {
                val sem = Semaphore(DISCOVER_ENRICHMENT_CONCURRENCY)
                val enriched = coroutineScope {
                    collected.values.map { base ->
                        async {
                            sem.withPermit {
                                enrichDiscoverItemWithImdbAndTrailer(base)
                            }
                        }
                    }.awaitAll()
                }
                collected.clear()
                enriched.forEach { item -> collected.putIfAbsent(item.card.key, item) }
            }
        } else {
            TmdbDebugLogger.logWarn("fetchUpcomingTvShows: TMDB API key not configured")
        }

        if (collected.isEmpty() && !isTmdbConfigured()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS,
                mediaType = "show",
                hideCam = hideCam,
                todayIso = todayIso,
                limit = capped,
                fallbackReason = "tmdb_api_key_unconfigured"
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        val rawShows = collected.values.toList()
        val filteredShows = VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
            items = rawShows,
            index = null,
            todayIso = todayIso
        )
        TmdbDebugLogger.logComingSoonFilter(
            caller = "MetadataRepository.fetchUpcomingTvShows",
            rawCount = rawShows.size,
            filteredCount = filteredShows.size,
            keptUnfiltered = false
        )
        filteredShows
            .sortedBy { it.releaseDate }
            .take(capped)
    }

    /**
     * Popular Movies: TMDB v3 `/discover/movie?sort_by=popularity.desc&with_original_language=en`
     * (dropping any legacy release_date ceiling), falling back to `/movie/popular`, Trakt, and catalog.
     */
    suspend fun fetchPopularMovies(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        traktPopularMovies: List<EmberCard> = emptyList(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceAtLeast(1)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            val pagesToFetch = ((capped + 19) / 20 + 2).coerceIn(3, 8)
            for (page in 1..pagesToFetch) {
                if (collected.size >= capped) break
                val discoverResp = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        region = "US",
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.getOrNull()
                val fallbackResp = if (discoverResp?.results.isNullOrEmpty()) {
                    runCatching { tmdbService.getPopularMovies(region = "US", page = page) }.getOrNull()
                } else null
                val resp = fallbackResp ?: discoverResp
                val popular = resp?.results.orEmpty()
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                if (popular.isEmpty()) break
                val beforeSize = collected.size
                popular.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = false,
                        categoryTag = DiscoverCategory.POPULAR.label,
                        sourceReason = "Popular on TMDB"
                    )
                    if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
                val totalPages = resp?.totalPages ?: 1
                if ((totalPages > 0 && page >= totalPages) || collected.size == beforeSize) break
            }
        }

        traktPopularMovies.forEach { card ->
            if (!card.isShow && CamVideoDetector.shouldInclude(card.isCamRelease, hideCam)) {
                collected.putIfAbsent(
                    card.key,
                    CuratedDiscoverItem(
                        card = card,
                        imdbId = card.imdbId.orEmpty(),
                        imdbRating = formatRatingOneDecimal(card.imdb),
                        categoryTag = DiscoverCategory.POPULAR.label,
                        isCam = card.isCamRelease,
                        sourceReason = "Popular on Trakt"
                    )
                )
            }
        }

        if (collected.isEmpty() && catalogFallbackCards.isNotEmpty()) {
            ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards,
                mediaType = "movie",
                hideCam = hideCam,
                categoryTag = DiscoverCategory.POPULAR.label,
                sourceReason = "Popular on vSeeBox",
                limit = capped
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        if (collected.isEmpty()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_MOVIES,
                mediaType = "movie",
                hideCam = hideCam,
                limit = capped
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        collected.values.take(capped)
    }

    /**
     * Popular TV: TMDB v3 `/discover/tv?sort_by=popularity.desc&with_original_language=en`
     * (dropping any legacy release_date ceiling), falling back to `/tv/popular`, Trakt, and catalog.
     */
    suspend fun fetchPopularTvShows(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        traktPopularShows: List<EmberCard> = emptyList(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceAtLeast(1)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        val collected = LinkedHashMap<String, CuratedDiscoverItem>()

        if (isTmdbConfigured()) {
            val pagesToFetch = ((capped + 19) / 20 + 2).coerceIn(3, 8)
            for (page in 1..pagesToFetch) {
                if (collected.size >= capped) break
                val discoverResp = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "popularity.desc",
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.getOrNull()
                val fallbackResp = if (discoverResp?.results.isNullOrEmpty()) {
                    runCatching { tmdbService.getPopularTv(page = page) }.getOrNull()
                } else null
                val resp = fallbackResp ?: discoverResp
                val popular = resp?.results.orEmpty()
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                if (popular.isEmpty()) break
                val beforeSize = collected.size
                popular.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = true,
                        categoryTag = DiscoverCategory.POPULAR.label,
                        sourceReason = "Popular on TMDB"
                    )
                    if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
                val totalPages = resp?.totalPages ?: 1
                if ((totalPages > 0 && page >= totalPages) || collected.size == beforeSize) break
            }
        }

        traktPopularShows.forEach { card ->
            if (card.isShow && CamVideoDetector.shouldInclude(card.isCamRelease, hideCam)) {
                collected.putIfAbsent(
                    card.key,
                    CuratedDiscoverItem(
                        card = card,
                        imdbId = card.imdbId.orEmpty(),
                        imdbRating = formatRatingOneDecimal(card.imdb),
                        categoryTag = DiscoverCategory.POPULAR.label,
                        isCam = card.isCamRelease,
                        sourceReason = "Popular on Trakt"
                    )
                )
            }
        }

        if (collected.isEmpty() && catalogFallbackCards.isNotEmpty()) {
            ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards,
                mediaType = "show",
                hideCam = hideCam,
                categoryTag = DiscoverCategory.POPULAR.label,
                sourceReason = "Popular on vSeeBox",
                limit = capped
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        if (collected.isEmpty()) {
            ResilientCuratedFallbackCatalog.forRail(
                railId = com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_TV,
                mediaType = "show",
                hideCam = hideCam,
                limit = capped
            ).forEach { collected.putIfAbsent(it.card.key, it) }
        }

        collected.values.take(capped)
    }

    /**
     * Top Rated Movies: TMDB v3 `/discover/movie?sort_by=vote_average.desc&with_original_language=en`
     * with `/movie/top_rated`, catalog, and resilient curated fallbacks. Unified under "Top Rated".
     */
    suspend fun fetchTopRatedMovies(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        if (isTmdbConfigured()) {
            val collected = LinkedHashMap<String, CuratedDiscoverItem>()
            val pagesToFetch = ((capped + 19) / 20).coerceIn(1, 3)
            for (page in 1..pagesToFetch) {
                if (collected.size >= capped) break
                val topRated = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "vote_average.desc",
                        voteCountGte = 250,
                        region = "US",
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.getOrNull()?.results.orEmpty()
                    .ifEmpty {
                        runCatching { tmdbService.getTopRatedMovies(region = "US", page = page) }
                            .getOrNull()?.results.orEmpty()
                    }
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                if (topRated.isEmpty()) break
                topRated.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = false,
                        categoryTag = DiscoverCategory.TOP_RATED.label,
                        sourceReason = "Top Rated • ${formatRatingOneDecimal(dto.voteAverage)}/10"
                    )
                    if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            }
            val mapped = collected.values.take(capped)
            if (mapped.isNotEmpty()) return@withContext mapped
        }

        if (catalogFallbackCards.isNotEmpty()) {
            val fromCatalog = ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards.sortedByDescending { it.imdb ?: 0.0 },
                mediaType = "movie",
                hideCam = hideCam,
                categoryTag = DiscoverCategory.TOP_RATED.label,
                sourceReason = "Top Rated on vSeeBox",
                limit = capped
            )
            if (fromCatalog.isNotEmpty()) return@withContext fromCatalog
        }

        ResilientCuratedFallbackCatalog.forRail(
            railId = com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES,
            mediaType = "movie",
            hideCam = hideCam,
            limit = capped
        )
    }

    /**
     * Top Rated TV: TMDB v3 `/discover/tv?sort_by=vote_average.desc&with_original_language=en`
     * with `/tv/top_rated`, catalog, and resilient curated fallbacks. Unified under "Top Rated".
     */
    suspend fun fetchTopRatedTvShows(
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        catalogFallbackCards: List<EmberCard> = emptyList(),
        limit: Int = DEFAULT_DISCOVER_LIMIT
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, DEFAULT_DISCOVER_LIMIT)
        val origLang = TmdbLanguageFilter.withOriginalLanguageParam()
        if (isTmdbConfigured()) {
            val collected = LinkedHashMap<String, CuratedDiscoverItem>()
            val pagesToFetch = ((capped + 19) / 20).coerceIn(1, 3)
            for (page in 1..pagesToFetch) {
                if (collected.size >= capped) break
                val topRated = runCatching {
                    tmdbService.discoverTv(
                        sortBy = "vote_average.desc",
                        voteCountGte = 150,
                        withOriginalLanguage = origLang,
                        page = page
                    )
                }.getOrNull()?.results.orEmpty()
                    .ifEmpty {
                        runCatching { tmdbService.getTopRatedTv(page = page) }
                            .getOrNull()?.results.orEmpty()
                    }
                    .filter { TmdbLanguageFilter.matchesOriginalLanguage(it.originalLanguage) }
                if (topRated.isEmpty()) break
                topRated.forEach { dto ->
                    val item = mapTmdbSearchItemToCurated(
                        dto = dto,
                        isShow = true,
                        categoryTag = DiscoverCategory.TOP_RATED.label,
                        sourceReason = "Top Rated • ${formatRatingOneDecimal(dto.voteAverage)}/10"
                    )
                    if (CamVideoDetector.shouldInclude(item.isCam, hideCam)) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            }
            val mapped = collected.values.take(capped)
            if (mapped.isNotEmpty()) return@withContext mapped
        }

        if (catalogFallbackCards.isNotEmpty()) {
            val fromCatalog = ResilientCuratedFallbackCatalog.fromCatalogCards(
                catalogCards = catalogFallbackCards.sortedByDescending { it.imdb ?: 0.0 },
                mediaType = "show",
                hideCam = hideCam,
                categoryTag = DiscoverCategory.TOP_RATED.label,
                sourceReason = "Top Rated on vSeeBox",
                limit = capped
            )
            if (fromCatalog.isNotEmpty()) return@withContext fromCatalog
        }

        ResilientCuratedFallbackCatalog.forRail(
            railId = com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED_TV,
            mediaType = "show",
            hideCam = hideCam,
            limit = capped
        )
    }

    /**
     * Unified dispatcher fetching any of the 11 Nabo-style curated Home screen rails (plus Hallmark),
     * backed by multi-tier TMDB -> Trakt -> vSeeBox Catalog -> Resilient Fallback resolution.
     */
    suspend fun fetchCuratedHomeRail(
        railId: String,
        hideCam: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS,
        watchHistory: List<WatchHistorySeed> = emptyList(),
        geminiProvider: GeminiRecommendationProvider? = null,
        traktRecommendations: List<EmberCard> = emptyList(),
        traktPopularMovies: List<EmberCard> = emptyList(),
        traktPopularShows: List<EmberCard> = emptyList(),
        catalogNewCards: List<EmberCard> = emptyList(),
        catalogFallbackCards: List<EmberCard> = emptyList(),
        todayIso: String = WatchProgressRepository.todayIsoDate(),
        limit: Int = DEFAULT_DISCOVER_LIMIT,
        excludedCatalogIndex: VSeeBoxCatalogCrossReferencer.CatalogIndex? = null,
        excludedWatchedKeys: Set<String> = emptySet()
    ): List<CuratedDiscoverItem> {
        val rawItems = when (railId) {
        com.example.ember.HomeRailConfigItem.BUILTIN_SEASONAL_PICKS -> fetchSeasonalPicks(
            holiday = null,
            mediaType = null,
            hideCam = hideCam,
            todayIso = todayIso,
            limit = if (limit == DEFAULT_DISCOVER_LIMIT) DEFAULT_SEASONAL_LIMIT else limit,
            allowNearestHolidayFallback = true
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_FULL_CATALOG -> {
            val shows = fetchPopularTvShows(
                hideCam = hideCam,
                traktPopularShows = traktPopularShows,
                catalogFallbackCards = catalogFallbackCards,
                limit = (limit / 2).coerceAtLeast(6)
            )
            val movies = fetchPopularMovies(
                hideCam = hideCam,
                traktPopularMovies = traktPopularMovies,
                catalogFallbackCards = catalogFallbackCards,
                limit = (limit / 2).coerceAtLeast(6)
            )
            val merged = LinkedHashMap<String, CuratedDiscoverItem>()
            (shows + movies).forEach { item ->
                merged.putIfAbsent(item.card.key, item.copy(categoryTag = "Full Catalog"))
            }
            merged.values.take(limit)
        }
        com.example.ember.HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU -> {
            val recommendedLimit = if (limit == DEFAULT_DISCOVER_LIMIT) RECOMMENDED_DISCOVER_LIMIT else limit.coerceIn(1, MAX_RECOMMENDED_LIMIT)
            val expandedWatched = buildSet {
                excludedWatchedKeys.forEach { addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(it)) }
            }
            val collected = LinkedHashMap<String, CuratedDiscoverItem>()
            traktRecommendations.forEach { card ->
                val isWatched = card.toProgressMediaKey() in expandedWatched || card.key in expandedWatched
                if (!isWatched && CamVideoDetector.shouldInclude(card.isCamRelease, hideCam)) {
                    collected.putIfAbsent(
                        card.key,
                        CuratedDiscoverItem(
                            card = card,
                            imdbId = card.imdbId.orEmpty(),
                            imdbRating = formatRatingOneDecimal(card.imdb),
                            categoryTag = "Recommended",
                            isCam = card.isCamRelease,
                            sourceReason = "Trakt Personal Recommendation"
                        )
                    )
                }
            }
            if (collected.size < recommendedLimit) {
                fetchRecommendedForYou(
                    watchHistory = watchHistory,
                    mediaType = null,
                    hideCam = hideCam,
                    geminiProvider = geminiProvider,
                    catalogFallbackCards = catalogFallbackCards,
                    limit = recommendedLimit,
                    excludedWatchedKeys = excludedWatchedKeys
                ).forEach { item ->
                    if (collected.size < recommendedLimit) {
                        collected.putIfAbsent(item.card.key, item)
                    }
                }
            }
            collected.values.take(recommendedLimit)
        }
        com.example.ember.HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW -> fetchInTheatresNow(
            hideCam = hideCam,
            todayIso = todayIso,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE -> fetchNewlyAvailable(
            mediaType = null,
            hideCam = hideCam,
            todayIso = todayIso,
            catalogNewCards = catalogNewCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS -> fetchUpcomingTrailers(
            hideCam = hideCam,
            todayIso = todayIso,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_COMING_SOON -> {
            val movies = fetchUpcomingMovies(
                hideCam = hideCam,
                todayIso = todayIso,
                limit = limit,
                excludedCatalogIndex = excludedCatalogIndex
            )
            val shows = fetchUpcomingTvShows(
                hideCam = hideCam,
                todayIso = todayIso,
                limit = limit,
                excludedCatalogIndex = excludedCatalogIndex
            )
            (shows + movies).distinctBy { it.card.key }
        }
        com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_NOW -> {
            val movies = fetchPopularMovies(
                hideCam = hideCam,
                traktPopularMovies = traktPopularMovies,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            val shows = fetchPopularTvShows(
                hideCam = hideCam,
                traktPopularShows = traktPopularShows,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            (shows + movies).distinctBy { it.card.key }
        }
        com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED -> {
            val movies = fetchTopRatedMovies(
                hideCam = hideCam,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            val shows = fetchTopRatedTvShows(
                hideCam = hideCam,
                catalogFallbackCards = catalogFallbackCards,
                limit = limit
            )
            (shows + movies).distinctBy { it.card.key }
        }
        com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES -> fetchUpcomingMovies(
            hideCam = hideCam,
            todayIso = todayIso,
            limit = limit,
            excludedCatalogIndex = excludedCatalogIndex
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS -> fetchUpcomingTvShows(
            hideCam = hideCam,
            todayIso = todayIso,
            limit = limit,
            excludedCatalogIndex = excludedCatalogIndex
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_MOVIES -> fetchPopularMovies(
            hideCam = hideCam,
            traktPopularMovies = traktPopularMovies,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_TV -> fetchPopularTvShows(
            hideCam = hideCam,
            traktPopularShows = traktPopularShows,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES -> fetchTopRatedMovies(
            hideCam = hideCam,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED_TV -> fetchTopRatedTvShows(
            hideCam = hideCam,
            catalogFallbackCards = catalogFallbackCards,
            limit = limit
        )
        com.example.ember.HomeRailConfigItem.BUILTIN_HALLMARK -> fetchHallmarkCatalog(
            mediaType = null,
            hideCam = hideCam,
            limit = limit
        )
        else -> emptyList()
        }
        return filterEnglishAudioItems(
            items = rawItems,
            caller = "fetchCuratedHomeRail($railId)"
        )
    }

    /**
     * Enriches TV show Discover items with premiere/finale milestone flags (`SERIES PREMIERE`,
     * `SEASON PREMIERE`, `SEASON FINALE`, `SERIES FINALE`) from TMDB show details.
     */
    suspend fun enrichTvDiscoverMilestones(
        items: List<CuratedDiscoverItem>,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<CuratedDiscoverItem> = withContext(Dispatchers.IO) {
        if (!isTmdbConfigured() || items.isEmpty()) return@withContext items
        items.map { item ->
            if (!item.card.isShow || item.milestoneBadgeLabel != null || item.card.tmdbId <= 0) {
                item
            } else {
                val tv = runCatching {
                    tmdbService.getTvDetails(item.card.tmdbId, appendToResponse = "")
                }.getOrNull()
                if (tv == null) item
                else applyTvMilestones(item, tv, todayIso)
            }
        }
    }

    internal fun applyTvMilestones(
        item: CuratedDiscoverItem,
        tv: TmdbTvDetailDto,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): CuratedDiscoverItem {
        val mainSeasons = tv.seasons.filter { it.seasonNumber > 0 }
        val lastMainSeason = mainSeasons.maxOfOrNull { it.seasonNumber } ?: 0
        // Guard against mislabeling shows that ended years ago as a recent Season/Series Finale:
        // Only inspect lastEpisodeToAir if its air_date is within the last 30 days (or upcoming).
        val recentLastEp = tv.lastEpisodeToAir?.takeIf { ep ->
            NewlyAvailableValidator.isRecentOrUpcomingMilestoneDate(ep.airDate, todayIso)
        }
        val candidateEp = tv.nextEpisodeToAir ?: recentLastEp
        var flags = if (candidateEp != null && candidateEp.seasonNumber > 0 && candidateEp.episodeNumber > 0) {
            val totalInSeason = mainSeasons
                .firstOrNull { it.seasonNumber == candidateEp.seasonNumber }
                ?.episodeCount ?: 0
            EpisodeMilestoneTagger.computeFlags(
                seasonNumber = candidateEp.seasonNumber,
                episodeNumber = candidateEp.episodeNumber,
                totalEpisodesInSeason = totalInSeason,
                showStatus = tv.status,
                lastMainSeasonNumber = lastMainSeason
            )
        } else {
            EpisodeMilestoneFlags()
        }

        // For brand-new upcoming series where TMDB has not yet populated next_episode_to_air
        val firstAir = tv.firstAirDate?.trim()?.take(10).orEmpty()
        if (flags.primaryLabel == null && firstAir.length == 10 && firstAir >= todayIso && lastMainSeason <= 1) {
            flags = EpisodeMilestoneFlags(
                isSeriesPremiere = true,
                isSeasonPremiere = true
            )
        }

        return item.copy(
            isSeasonPremiere = flags.isSeasonPremiere,
            isSeriesPremiere = flags.isSeriesPremiere,
            isSeasonFinale = flags.isSeasonFinale,
            isSeriesFinale = flags.isSeriesFinale
        )
    }

    private suspend fun enrichDiscoverItemWithImdbAndTrailer(base: CuratedDiscoverItem): CuratedDiscoverItem {
        val tmdbId = base.card.tmdbId
        if (!isTmdbConfigured() || tmdbId <= 0) return base
        return if (base.card.isShow) {
            val tv = runCatching {
                tmdbService.getTvDetails(tmdbId, appendToResponse = "external_ids,content_ratings,videos")
            }.getOrNull()
            val imdbId = tv?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) } ?: base.imdbId
            val omdb = if (imdbId.startsWith("tt", true)) {
                getOrFetchOmdb(imdbId).first
            } else null
            val trailerKey = extractYoutubeTrailerKey(tv?.videos)
                ?: runCatching { extractYoutubeTrailerKey(tmdbService.getTvVideos(tmdbId)) }.getOrNull()
            val networks = tv?.networks.orEmpty().map { it.name }.filter { it.isNotBlank() }
            val resolvedRating = omdb?.imdbRating?.takeIf { it.isNotBlank() }
                ?: formatRatingOneDecimal(tv?.voteAverage).ifBlank { base.imdbRating }
            val releaseIso = tv?.firstAirDate?.takeIf { it.isNotBlank() } ?: base.releaseDate
            val resolvedPoster = base.card.poster?.takeIf { EmberCard.resolvePosterUrl(it) != null }
                ?: resolvePosterWithFallback(tv?.posterPath, tv?.backdropPath)
            val resolvedTitle = EmberCard.preferResolvedTitle(
                primary = base.card.title,
                secondary = EmberCard.resolveTvShowTitle(
                    name = tv?.name,
                    originalName = tv?.originalName,
                    fallback = base.card.title
                ),
                isShow = true
            )
            val resolvedStatus = tv?.status?.trim().orEmpty().ifBlank { base.showStatus }
            val enriched = base.copy(
                card = base.card.copy(
                    title = resolvedTitle,
                    poster = resolvedPoster,
                    imdbId = imdbId.takeIf { it.isNotBlank() } ?: base.card.imdbId,
                    imdb = resolvedRating.toDoubleOrNull() ?: base.card.imdb,
                    showStatus = resolvedStatus.takeIf { it.isNotBlank() } ?: base.card.showStatus
                ),
                overview = tv?.overview?.takeIf { it.isNotBlank() } ?: base.overview,
                releaseDate = releaseIso,
                expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseIso),
                imdbId = imdbId,
                imdbRating = resolvedRating,
                youtubeTrailerKey = trailerKey,
                networks = networks.ifEmpty { base.networks },
                showStatus = resolvedStatus
            )
            if (tv != null) applyTvMilestones(enriched, tv) else enriched
        } else {
            val movie = runCatching {
                tmdbService.getMovieDetails(tmdbId, appendToResponse = "external_ids,release_dates,videos")
            }.getOrNull()
            val imdbId = movie?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: movie?.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: base.imdbId
            val omdb = if (imdbId.startsWith("tt", true)) {
                getOrFetchOmdb(imdbId).first
            } else null
            val trailerKey = extractYoutubeTrailerKey(movie?.videos)
                ?: runCatching { extractYoutubeTrailerKey(tmdbService.getMovieVideos(tmdbId)) }.getOrNull()
            val resolvedRating = omdb?.imdbRating?.takeIf { it.isNotBlank() }
                ?: formatRatingOneDecimal(movie?.voteAverage).ifBlank { base.imdbRating }
            val releaseIso = movie?.releaseDate?.takeIf { it.isNotBlank() } ?: base.releaseDate
            val releaseEntries = movie?.releaseDates?.results.orEmpty().flatMap { it.releaseDates }
            val releaseTypes = releaseEntries.map { it.type }.filter { it > 0 }
            val releaseNotes = releaseEntries.mapNotNull { it.note?.takeIf { n -> n.isNotBlank() } }
            val resolvedPoster = base.card.poster?.takeIf { EmberCard.resolvePosterUrl(it) != null }
                ?: resolvePosterWithFallback(movie?.posterPath, movie?.backdropPath)
            val resolvedTitle = EmberCard.preferResolvedTitle(
                primary = base.card.title,
                secondary = EmberCard.resolveMovieTitle(
                    title = movie?.title,
                    originalTitle = movie?.originalTitle,
                    fallback = base.card.title
                ),
                isShow = false
            )
            val isCamMovie = CamVideoDetector.isCam(
                title = resolvedTitle,
                explicitCamFlag = base.isCam,
                tmdbReleaseTypes = releaseTypes,
                tmdbReleaseNotes = releaseNotes
            )
            base.copy(
                card = base.card.copy(
                    title = resolvedTitle,
                    poster = resolvedPoster,
                    imdbId = imdbId.takeIf { it.isNotBlank() } ?: base.card.imdbId,
                    imdb = resolvedRating.toDoubleOrNull() ?: base.card.imdb,
                    runtime = movie?.runtime?.takeIf { it > 0 } ?: base.card.runtime,
                    isCam = isCamMovie
                ),
                overview = movie?.overview?.takeIf { it.isNotBlank() } ?: base.overview,
                releaseDate = releaseIso,
                expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseIso),
                imdbId = imdbId,
                imdbRating = resolvedRating,
                youtubeTrailerKey = trailerKey,
                isCam = isCamMovie
            )
        }
    }

    private fun mapTmdbSearchItemToCurated(
        dto: TmdbSearchItemDto,
        isShow: Boolean,
        categoryTag: String,
        holidayTag: SeasonalHoliday? = null,
        networks: List<String> = emptyList(),
        sourceReason: String = ""
    ): CuratedDiscoverItem {
        val title = if (isShow) {
            EmberCard.resolveTvShowTitle(
                name = dto.name,
                title = dto.title,
                originalName = dto.originalName,
                fallback = "TV Show"
            )
        } else {
            EmberCard.resolveMovieTitle(
                title = dto.title,
                originalTitle = dto.originalTitle,
                name = dto.name,
                fallback = "Movie"
            )
        }
        val releaseIso = (if (isShow) dto.firstAirDate else dto.releaseDate)?.trim()?.take(10).orEmpty()
        val year = releaseIso.take(4).toIntOrNull()
        val fullPoster = resolvePosterWithFallback(dto.posterPath, dto.backdropPath)
        val isCam = CamVideoDetector.isCam(title = title)
        val kind = if (isShow) "show" else "movie"
        val card = EmberCard(
            key = "$kind/${dto.id}",
            type = kind,
            title = title,
            year = year,
            poster = fullPoster,
            imdb = dto.voteAverage?.takeIf { it > 0.0 },
            tmdbRating = dto.voteAverage?.takeIf { it > 0.0 },
            votes = dto.voteCount?.takeIf { it > 0 },
            genres = TmdbGenreCatalog.mapIds(dto.genreIds),
            isCam = isCam,
            releaseDate = releaseIso.takeIf { it.isNotBlank() }
        )
        return CuratedDiscoverItem(
            card = card,
            overview = dto.overview.orEmpty().trim(),
            releaseDate = releaseIso,
            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseIso),
            imdbRating = formatRatingOneDecimal(dto.voteAverage),
            voteCount = dto.voteCount ?: 0,
            networks = networks,
            categoryTag = categoryTag,
            holidayTag = holidayTag,
            isCam = isCam,
            sourceReason = sourceReason
        )
    }

    /**
     * TMDB-backed Release Calendar for a 7-day Monday–Sunday week (`weekStartIso` .. `+6 days`).
     * Works with zero Trakt credentials required, populating both airing TV episodes (including
     * locally tracked watchlist/progress shows) and US movie releases, and returning hydrated US
     * watch-provider / network metadata (`serviceInfoByKey`) so streaming-service filters work immediately.
     */
    suspend fun fetchTmdbCalendarWeek(
        weekStartIso: String,
        includeMovies: Boolean = true,
        trackedShowTmdbIds: Set<Int> = emptySet(),
        limit: Int = 48
    ): TmdbCalendarWeekResult = withContext(Dispatchers.IO) {
        val mondayIso = WatchProgressRepository.normalizeValidIsoDate(weekStartIso)
            ?: WatchProgressRepository.todayIsoDate()
        val sundayIso = addDaysIso(mondayIso, 6)
        val todayIso = WatchProgressRepository.todayIsoDate()
        if (!isTmdbConfigured()) {
            return@withContext TmdbCalendarWeekResult(
                entries = ResilientCuratedFallbackCatalog.calendarWeekFallback(
                    weekStartIso = mondayIso,
                    includeMovies = includeMovies,
                    todayIso = todayIso,
                    fallbackReason = "tmdb_api_key_unconfigured"
                )
            )
        }
        val trackedKey = trackedShowTmdbIds.sorted().take(12).joinToString(",")
        val cacheKey = "$mondayIso|$includeMovies|$trackedKey|$limit"
        val now = nowProvider()
        tmdbCalendarWeekCache[cacheKey]?.let { cached ->
            if ((now - cached.cachedAtMs) < CALENDAR_WEEK_CACHE_TTL_MS && cached.value.entries.isNotEmpty()) {
                return@withContext cached.value
            }
        }

        val entriesById = LinkedHashMap<String, com.example.model.CalendarEntry>()
        val serviceInfoMap = ConcurrentHashMap<String, com.example.ember.CachedCardServiceInfo>()
        val sem = Semaphore(6)

        // 1. TV Episodes airing in [mondayIso..sundayIso]
        val discoveredTv = runCatching {
            tmdbService.discoverTv(
                sortBy = "popularity.desc",
                airDateGte = mondayIso,
                airDateLte = sundayIso,
                page = 1
            )
        }.onFailure {
            TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].discoverTv failed", it)
        }.getOrNull()?.results.orEmpty()

        val onTheAirTv = runCatching {
            tmdbService.getOnTheAirTv(page = 1)
        }.onFailure {
            TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].getOnTheAirTv failed", it)
        }.getOrNull()?.results.orEmpty()

        val discoveredTvById = discoveredTv.filter { it.id > 0 }.associateBy { it.id }
        val candidateTvIds = LinkedHashSet<Int>().apply {
            trackedShowTmdbIds.filter { it > 0 }.take(12).forEach { add(it) }
            discoveredTv.mapNotNull { it.id.takeIf { id -> id > 0 } }.take(24).forEach { add(it) }
            onTheAirTv.mapNotNull { it.id.takeIf { id -> id > 0 } }.take(16).forEach { add(it) }
        }

        val tvEntries = coroutineScope {
            candidateTvIds.map { tvId ->
                async {
                    sem.withPermit {
                        val tv = runCatching {
                            tmdbService.getTvDetails(
                                tvId = tvId,
                                appendToResponse = "external_ids,watch/providers"
                            )
                        }.getOrNull()

                        if (tv == null) {
                            val fallbackDto = discoveredTvById[tvId] ?: return@withPermit emptyList<com.example.model.CalendarEntry>()
                            val fallbackTitle = fallbackDto.name?.ifBlank { null } ?: fallbackDto.title?.ifBlank { null }
                                ?: return@withPermit emptyList()
                            val airIso = WatchProgressRepository.normalizeValidIsoDate(fallbackDto.firstAirDate)
                                ?.takeIf { it in mondayIso..sundayIso } ?: mondayIso
                            return@withPermit listOf(
                                com.example.model.CalendarEntry(
                                    id = "tmdb_tv_${tvId}_schedule_$airIso",
                                    mediaKey = "show/$tvId",
                                    title = fallbackTitle,
                                    mediaType = com.example.model.MediaType.SHOW,
                                    tmdbId = tvId,
                                    traktId = 0,
                                    overview = fallbackDto.overview.orEmpty(),
                                    airDate = airIso,
                                    firstAiredIso = "${airIso}T00:00:00Z",
                                    posterUrl = resolvePosterWithFallback(fallbackDto.posterPath, fallbackDto.backdropPath),
                                    backdropUrl = resolveBackdropWithFallback(fallbackDto.backdropPath, fallbackDto.posterPath),
                                    tmdbRating = fallbackDto.voteAverage ?: 0.0,
                                    isReleased = airIso <= todayIso,
                                    isTracked = tvId in trackedShowTmdbIds,
                                    isWatched = false
                                )
                            )
                        }

                        seedEnglishAudioCache(
                            isShow = true,
                            tmdbId = tvId,
                            hasEnglish = hasEnglishTvLanguage(tv)
                        )
                        val showTitle = tv.name.ifBlank { return@withPermit emptyList() }
                        val imdbId = tv.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }.orEmpty()
                        val networkNames = tv.networks.map { it.name }.filter { it.isNotBlank() }
                        val (originating, combinedUs) = resolveServiceAndProviderInfo(
                            networkNames = networkNames,
                            watchProviders = tv.watchProviders
                        )
                        if (originating.isNotBlank() || combinedUs.isNotEmpty()) {
                            val svcInfo = com.example.ember.CachedCardServiceInfo(
                                originatingService = originating,
                                usStreamingServices = combinedUs
                            )
                            serviceInfoMap["show/$tvId"] = svcInfo
                            serviceInfoMap["tv_$tvId"] = svcInfo
                            serviceInfoMap["show_$tvId"] = svcInfo
                        }
                        val primaryNetwork = originating.ifBlank { networkNames.firstOrNull().orEmpty() }
                        val posterUrl = resolvePosterWithFallback(tv.posterPath, tv.backdropPath)
                        val backdropUrl = resolveBackdropWithFallback(tv.backdropPath, tv.posterPath)
                        val mainSeasons = tv.seasons.filter { it.seasonNumber > 0 }
                        val lastMainSeason = mainSeasons.maxOfOrNull { it.seasonNumber } ?: 0
                        val seasonEpCounts = tv.seasons.associate { it.seasonNumber to it.episodeCount }

                        val matchedEpisodes = mutableListOf<com.example.data.remote.TmdbEpisodeDto>()
                        listOfNotNull(tv.nextEpisodeToAir, tv.lastEpisodeToAir).forEach { ep ->
                            val epAir = WatchProgressRepository.normalizeValidIsoDate(ep.airDate)
                            if (epAir != null && epAir in mondayIso..sundayIso && ep.seasonNumber > 0 && ep.episodeNumber > 0) {
                                if (matchedEpisodes.none { it.seasonNumber == ep.seasonNumber && it.episodeNumber == ep.episodeNumber }) {
                                    matchedEpisodes += ep
                                }
                            }
                        }

                        // Prioritized multi-season scan so shows with an announced future season (e.g., S5 with 0 eps)
                        // still resolve episodes from the currently airing active season (e.g., S4).
                        if (matchedEpisodes.isEmpty()) {
                            val candidateSeasons = LinkedHashSet<Int>().apply {
                                tv.nextEpisodeToAir?.seasonNumber?.takeIf { it > 0 }?.let { add(it) }
                                tv.lastEpisodeToAir?.seasonNumber?.takeIf { it > 0 }?.let { add(it) }
                                mainSeasons
                                    .filter { season ->
                                        val sAir = WatchProgressRepository.normalizeValidIsoDate(season.airDate)
                                        (sAir == null || sAir <= sundayIso) && season.episodeCount > 0
                                    }
                                    .sortedByDescending { it.seasonNumber }
                                    .forEach { add(it.seasonNumber) }
                                if (lastMainSeason > 0) add(lastMainSeason)
                            }.take(2)

                            for (seasonNum in candidateSeasons) {
                                val seasonDto = runCatching {
                                    tmdbService.getSeasonDetails(tvId, seasonNum)
                                }.getOrNull()
                                seasonDto?.episodes.orEmpty().forEach { ep ->
                                    val epAir = WatchProgressRepository.normalizeValidIsoDate(ep.airDate)
                                    if (epAir != null && epAir in mondayIso..sundayIso && ep.episodeNumber > 0) {
                                        if (matchedEpisodes.none { it.seasonNumber == ep.seasonNumber && it.episodeNumber == ep.episodeNumber }) {
                                            matchedEpisodes += ep
                                        }
                                    }
                                }
                                if (matchedEpisodes.isNotEmpty()) break
                            }
                        }

                        val isTracked = tvId in trackedShowTmdbIds
                        val built = matchedEpisodes.map { ep ->
                            val epAir = WatchProgressRepository.normalizeValidIsoDate(ep.airDate) ?: mondayIso
                            val totalInSeason = seasonEpCounts[ep.seasonNumber] ?: 0
                            val flags = EpisodeMilestoneTagger.computeFlags(
                                seasonNumber = ep.seasonNumber,
                                episodeNumber = ep.episodeNumber,
                                totalEpisodesInSeason = totalInSeason,
                                showStatus = tv.status,
                                lastMainSeasonNumber = lastMainSeason
                            )
                            val epType = when {
                                flags.isSeriesPremiere -> "series_premiere"
                                flags.isSeasonPremiere -> "season_premiere"
                                flags.isSeriesFinale -> "series_finale"
                                flags.isSeasonFinale -> "season_finale"
                                else -> "standard"
                            }
                            com.example.model.CalendarEntry(
                                id = "tmdb_tv_${tvId}_s${ep.seasonNumber}_e${ep.episodeNumber}_$epAir",
                                mediaKey = "show/$tvId",
                                title = showTitle,
                                mediaType = com.example.model.MediaType.SHOW,
                                tmdbId = tvId,
                                traktId = 0,
                                imdbId = imdbId,
                                seasonNumber = ep.seasonNumber,
                                episodeNumber = ep.episodeNumber,
                                episodeTitle = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                overview = ep.overview.ifBlank { tv.overview },
                                airDate = epAir,
                                firstAiredIso = "${epAir}T00:00:00Z",
                                airTimeLabel = "",
                                network = primaryNetwork,
                                posterUrl = posterUrl,
                                backdropUrl = backdropUrl,
                                stillUrl = resolveBackdropWithFallback(ep.stillPath, tv.backdropPath),
                                runtimeMinutes = ep.runtime ?: tv.episodeRunTime.firstOrNull { it > 0 } ?: 0,
                                tmdbRating = ep.voteAverage?.takeIf { it > 0.0 } ?: (tv.voteAverage ?: 0.0),
                                imdbRating = 0.0,
                                isReleased = epAir <= todayIso,
                                isTracked = isTracked,
                                isWatched = false,
                                episodeType = epType,
                                isPremiere = flags.isSeasonPremiere || flags.isSeriesPremiere,
                                isFinale = flags.isSeasonFinale || flags.isSeriesFinale,
                                showStatus = tv.status?.trim().orEmpty()
                            )
                        }

                        if (built.isNotEmpty()) {
                            built
                        } else if (tvId in discoveredTvById) {
                            // TMDB discover/tv explicitly matched this show for [mondayIso..sundayIso]
                            val hintEp = tv.nextEpisodeToAir ?: tv.lastEpisodeToAir
                            val fallbackAir = WatchProgressRepository.normalizeValidIsoDate(tv.firstAirDate)
                                ?.takeIf { it in mondayIso..sundayIso }
                                ?: mondayIso
                            listOf(
                                com.example.model.CalendarEntry(
                                    id = "tmdb_tv_${tvId}_discover_$fallbackAir",
                                    mediaKey = "show/$tvId",
                                    title = showTitle,
                                    mediaType = com.example.model.MediaType.SHOW,
                                    tmdbId = tvId,
                                    traktId = 0,
                                    imdbId = imdbId,
                                    seasonNumber = hintEp?.seasonNumber?.takeIf { it > 0 },
                                    episodeNumber = hintEp?.episodeNumber?.takeIf { it > 0 },
                                    episodeTitle = hintEp?.name.orEmpty(),
                                    overview = tv.overview,
                                    airDate = fallbackAir,
                                    firstAiredIso = "${fallbackAir}T00:00:00Z",
                                    network = primaryNetwork,
                                    posterUrl = posterUrl,
                                    backdropUrl = backdropUrl,
                                    runtimeMinutes = tv.episodeRunTime.firstOrNull { it > 0 } ?: 0,
                                    tmdbRating = tv.voteAverage ?: 0.0,
                                    isReleased = fallbackAir <= todayIso,
                                    isTracked = isTracked,
                                    isWatched = false,
                                    showStatus = tv.status?.trim().orEmpty()
                                )
                            )
                        } else {
                            emptyList()
                        }
                    }
                }
            }.awaitAll().flatten()
        }
        val filteredTvEntries = filterEnglishAudioCalendarEntries(
            entries = tvEntries,
            caller = "fetchTmdbCalendarWeek[$mondayIso].tv"
        )
        filteredTvEntries.forEach { entriesById.putIfAbsent(it.id, it) }

        // 2. Movie releases in [mondayIso..sundayIso]
        if (includeMovies) {
            val discoverMoviesUs = runCatching {
                tmdbService.discoverMovies(
                    sortBy = "popularity.desc",
                    primaryReleaseDateGte = mondayIso,
                    primaryReleaseDateLte = sundayIso,
                    region = "US",
                    page = 1
                )
            }.onFailure {
                TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].discoverMovies(US) failed", it)
            }.getOrNull()?.results.orEmpty()
            val upcomingMovies = runCatching {
                tmdbService.getUpcomingMovies(region = "US", page = 1)
            }.onFailure {
                TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].getUpcomingMovies failed", it)
            }.getOrNull()?.results.orEmpty().filter { dto ->
                val rel = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate)
                rel != null && rel in mondayIso..sundayIso
            }
            val nowPlayingMovies = runCatching {
                tmdbService.getNowPlayingMovies(region = "US", page = 1)
            }.onFailure {
                TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].getNowPlayingMovies failed", it)
            }.getOrNull()?.results.orEmpty().filter { dto ->
                val rel = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate)
                rel != null && rel in mondayIso..sundayIso
            }

            var movieDtos = (discoverMoviesUs + upcomingMovies + nowPlayingMovies)
                .filter { it.id > 0 }
                .distinctBy { it.id }
                .take(18)

            // Secondary global pass if US regional release window returned no movies
            if (movieDtos.isEmpty()) {
                movieDtos = runCatching {
                    tmdbService.discoverMovies(
                        sortBy = "popularity.desc",
                        primaryReleaseDateGte = mondayIso,
                        primaryReleaseDateLte = sundayIso,
                        region = null,
                        page = 1
                    )
                }.onFailure {
                    TmdbDebugLogger.logError("fetchTmdbCalendarWeek[$mondayIso].discoverMovies(global) failed", it)
                }.getOrNull()?.results.orEmpty()
                    .filter { it.id > 0 }
                    .distinctBy { it.id }
                    .take(18)
            }

            val movieEntries = coroutineScope {
                movieDtos.map { dto ->
                    async {
                        sem.withPermit {
                            val relIso = WatchProgressRepository.normalizeValidIsoDate(dto.releaseDate)
                                ?: return@withPermit null
                            if (relIso !in mondayIso..sundayIso) return@withPermit null
                            val mv = runCatching {
                                tmdbService.getMovieDetails(
                                    movieId = dto.id,
                                    appendToResponse = "external_ids,watch/providers"
                                )
                            }.getOrNull()
                            if (mv != null) {
                                seedEnglishAudioCache(
                                    isShow = false,
                                    tmdbId = dto.id,
                                    hasEnglish = hasEnglishSpokenLanguage(mv)
                                )
                            }
                            val imdbId = mv?.externalIds?.imdbId?.takeIf { it.startsWith("tt", true) }
                                ?: mv?.imdbId?.takeIf { it.startsWith("tt", true) }
                                ?: ""
                            val (originating, combinedUs) = resolveServiceAndProviderInfo(
                                networkNames = emptyList(),
                                watchProviders = mv?.watchProviders
                            )
                            if (originating.isNotBlank() || combinedUs.isNotEmpty()) {
                                val svcInfo = com.example.ember.CachedCardServiceInfo(
                                    originatingService = originating,
                                    usStreamingServices = combinedUs
                                )
                                serviceInfoMap["movie/${dto.id}"] = svcInfo
                                serviceInfoMap["movie_${dto.id}"] = svcInfo
                            }
                            val title = mv?.title?.ifBlank { null }
                                ?: dto.title?.ifBlank { null }
                                ?: dto.name?.ifBlank { null }
                                ?: return@withPermit null
                            com.example.model.CalendarEntry(
                                id = "tmdb_movie_${dto.id}_$relIso",
                                mediaKey = "movie/${dto.id}",
                                title = title,
                                mediaType = com.example.model.MediaType.MOVIE,
                                tmdbId = dto.id,
                                traktId = 0,
                                imdbId = imdbId,
                                overview = mv?.overview?.ifBlank { null } ?: dto.overview.orEmpty(),
                                airDate = relIso,
                                firstAiredIso = "${relIso}T00:00:00Z",
                                airTimeLabel = "",
                                network = originating,
                                posterUrl = resolvePosterWithFallback(mv?.posterPath ?: dto.posterPath, mv?.backdropPath ?: dto.backdropPath),
                                backdropUrl = resolveBackdropWithFallback(mv?.backdropPath ?: dto.backdropPath, mv?.posterPath ?: dto.posterPath),
                                runtimeMinutes = mv?.runtime ?: 0,
                                tmdbRating = mv?.voteAverage ?: dto.voteAverage ?: 0.0,
                                isReleased = relIso <= todayIso,
                                isTracked = false,
                                isWatched = false
                            )
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val filteredMovieEntries = filterEnglishAudioCalendarEntries(
                entries = movieEntries,
                caller = "fetchTmdbCalendarWeek[$mondayIso].movies"
            )
            filteredMovieEntries.forEach { entriesById.putIfAbsent(it.id, it) }
        }

        // 3. Resilient fallback safety net: guarantee neither Shows nor Movies calendar renders completely blank
        val hasTv = entriesById.values.any { it.mediaType == com.example.model.MediaType.SHOW }
        val hasMovies = entriesById.values.any { it.mediaType == com.example.model.MediaType.MOVIE }
        if (!hasTv || (includeMovies && !hasMovies)) {
            val fallbackEntries = ResilientCuratedFallbackCatalog.calendarWeekFallback(
                weekStartIso = mondayIso,
                includeMovies = includeMovies,
                todayIso = todayIso,
                fallbackReason = "tmdb_calendar_empty_bucket(hasTv=$hasTv,hasMovies=$hasMovies)"
            )
            fallbackEntries.forEach { entry ->
                val needEntry = (entry.mediaType == com.example.model.MediaType.SHOW && !hasTv) ||
                    (entry.mediaType == com.example.model.MediaType.MOVIE && includeMovies && !hasMovies)
                if (needEntry) {
                    entriesById.putIfAbsent(entry.id, entry)
                }
            }
        }

        val sortedEntries = entriesById.values
            .sortedWith(compareBy<com.example.model.CalendarEntry> { it.airDate }.thenByDescending { it.tmdbRating })
            .take(limit.coerceAtLeast(1))
        TmdbDebugLogger.logDebug(
            "fetchTmdbCalendarWeek[$mondayIso..$sundayIso]: discoveredTv=${discoveredTv.size}, " +
                "onTheAirTv=${onTheAirTv.size}, tvEntries=${tvEntries.size}, totalEntries=${sortedEntries.size}"
        )
        val result = TmdbCalendarWeekResult(
            entries = sortedEntries,
            serviceInfoByKey = serviceInfoMap.toMap()
        )
        if (sortedEntries.isNotEmpty()) {
            tmdbCalendarWeekCache[cacheKey] = TimedCacheEntry(result, now)
        }
        result
    }

    /**
     * Fetches Cast or Crew TMDB Profile details (`/person/{person_id}?append_to_response=combined_credits,external_ids`)
     * with biography, birth info, IMDb ID, deduplicated popularity-ranked Filmography, and 30-min in-memory cache.
     */
    suspend fun fetchPersonProfile(
        personId: Int,
        personName: String,
        fallbackProfileUrl: String? = null
    ): CastCrewProfileUiModel = withContext(Dispatchers.IO) {
        val cleanName = personName.trim()
        val tmdbFallbackProfileUrl = EmberCard.resolvePosterUrl(fallbackProfileUrl, width = 342)
        if (!isTmdbConfigured()) {
            return@withContext CastCrewProfileUiModel(
                personId = personId,
                name = cleanName.ifBlank { "Cast / Crew Member" },
                profileUrl = tmdbFallbackProfileUrl,
                biography = "Configure TMDB_API_KEY in Secrets to load full IMDb/TMDB biography and filmography.",
                isLoading = false
            )
        }

        var resolvedId = personId
        var resolvedProfileFallback = tmdbFallbackProfileUrl
        if (resolvedId <= 0 && cleanName.isNotBlank()) {
            val match = runCatching { tmdbService.searchPerson(cleanName) }
                .onFailure { Log.w(TAG, "Person search failed for $cleanName: ${it.message}") }
                .getOrNull()
                ?.results
                ?.firstOrNull { it.id > 0 }
            if (match != null) {
                resolvedId = match.id
                if (resolvedProfileFallback.isNullOrBlank()) {
                    resolvedProfileFallback = EmberCard.resolvePosterUrl(match.profilePath, width = 342)
                }
            }
        }

        if (resolvedId <= 0) {
            return@withContext CastCrewProfileUiModel(
                personId = 0,
                name = cleanName.ifBlank { "Cast / Crew Member" },
                profileUrl = resolvedProfileFallback,
                biography = "No matching TMDB/IMDb profile was found for $cleanName.",
                isLoading = false,
                error = "Profile not found"
            )
        }

        val now = nowProvider()
        personProfileCache[resolvedId]?.let { cached ->
            if ((now - cached.cachedAtMs) < PERSON_PROFILE_CACHE_TTL_MS && cached.value.error == null) {
                return@withContext cached.value
            }
        }

        val detail = runCatching { tmdbService.getPersonDetails(resolvedId) }
            .onFailure { Log.w(TAG, "Person detail failed for id=$resolvedId: ${it.message}") }
            .getOrNull()
            ?: return@withContext CastCrewProfileUiModel(
                personId = resolvedId,
                name = cleanName.ifBlank { "Cast / Crew Member" },
                profileUrl = resolvedProfileFallback,
                biography = "Unable to load profile details right now.",
                isLoading = false,
                error = "Could not load person profile"
            )

        val imdbId = detail.externalIds?.imdbId?.takeIf { it.startsWith("nm", true) }
            ?: detail.imdbId?.takeIf { it.startsWith("nm", true) }
            ?: ""
        val profileUrl = EmberCard.resolvePosterUrl(detail.profilePath, width = 342) ?: resolvedProfileFallback

        val rawCastCredits = detail.combinedCredits?.cast.orEmpty().mapNotNull { w ->
            val mt = when (w.mediaType?.lowercase(Locale.US)) {
                "tv", "show" -> "show"
                "movie" -> "movie"
                else -> if (!w.firstAirDate.isNullOrBlank() && w.releaseDate.isNullOrBlank()) "show" else "movie"
            }
            val title = (if (mt == "show") w.name else w.title)?.ifBlank { null }
                ?: w.title?.ifBlank { null }
                ?: w.name?.ifBlank { null }
                ?: return@mapNotNull null
            if (w.id <= 0) return@mapNotNull null
            val year = (if (mt == "show") w.firstAirDate else w.releaseDate)
                ?.trim()?.take(4)?.toIntOrNull()
            PersonFilmographyCredit(
                tmdbId = w.id,
                mediaType = mt,
                title = title,
                year = year,
                roleOrJob = w.character.orEmpty().trim(),
                department = "Acting",
                posterUrl = EmberCard.resolvePosterUrl(w.posterPath, width = 342),
                rating = w.voteAverage ?: 0.0,
                overview = w.overview.orEmpty().trim(),
                isCrew = false
            ) to ((w.popularity ?: 0.0) + (w.voteCount ?: 0) * 0.02)
        }

        val rawCrewCredits = detail.combinedCredits?.crew.orEmpty().mapNotNull { w ->
            val mt = when (w.mediaType?.lowercase(Locale.US)) {
                "tv", "show" -> "show"
                "movie" -> "movie"
                else -> if (!w.firstAirDate.isNullOrBlank() && w.releaseDate.isNullOrBlank()) "show" else "movie"
            }
            val title = (if (mt == "show") w.name else w.title)?.ifBlank { null }
                ?: w.title?.ifBlank { null }
                ?: w.name?.ifBlank { null }
                ?: return@mapNotNull null
            if (w.id <= 0) return@mapNotNull null
            val year = (if (mt == "show") w.firstAirDate else w.releaseDate)
                ?.trim()?.take(4)?.toIntOrNull()
            PersonFilmographyCredit(
                tmdbId = w.id,
                mediaType = mt,
                title = title,
                year = year,
                roleOrJob = w.job.orEmpty().trim().ifBlank { w.department.orEmpty().trim() },
                department = w.department.orEmpty().trim(),
                posterUrl = EmberCard.resolvePosterUrl(w.posterPath, width = 342),
                rating = w.voteAverage ?: 0.0,
                overview = w.overview.orEmpty().trim(),
                isCrew = true
            ) to ((w.popularity ?: 0.0) + (w.voteCount ?: 0) * 0.015)
        }

        val mergedFilmography = (rawCastCredits + rawCrewCredits)
            .sortedWith(
                compareByDescending<Pair<PersonFilmographyCredit, Double>> { it.first.posterUrl != null }
                    .thenByDescending { it.second }
                    .thenByDescending { it.first.year ?: 0 }
            )
            .distinctBy { "${it.first.mediaType}_${it.first.tmdbId}" }
            .take(60)
            .map { it.first }

        val computedAge = PersonAgeCalculator.computeAge(
            birthdayIso = detail.birthday,
            deathdayIso = detail.deathday
        )
        val profile = CastCrewProfileUiModel(
            personId = detail.id.takeIf { it > 0 } ?: resolvedId,
            imdbId = imdbId,
            name = detail.name.ifBlank { cleanName },
            knownForDepartment = detail.knownForDepartment.orEmpty().trim(),
            profileUrl = profileUrl,
            biography = detail.biography.orEmpty().trim(),
            birthday = WatchProgressRepository.formatIsoAirDate(detail.birthday),
            deathday = WatchProgressRepository.formatIsoAirDate(detail.deathday),
            age = computedAge,
            isDeceased = !detail.deathday.isNullOrBlank(),
            placeOfBirth = detail.placeOfBirth.orEmpty().trim(),
            filmography = mergedFilmography,
            isLoading = false,
            error = null
        )
        personProfileCache[profile.personId] = TimedCacheEntry(profile, now)
        profile
    }

    /**
     * Sorts TMDB cast credits strictly by billing `order` ascending (0..N) and completely
     * excludes crew entries.
     */
    private fun extractOrderedMainCast(
        rawCast: List<TmdbPersonCreditDto>,
        limit: Int = 16
    ): List<EpisodeCastMember> = rawCast
        .filter { it.name.isNotBlank() && it.job.isNullOrBlank() }
        .sortedWith(compareBy<TmdbPersonCreditDto> { it.order ?: Int.MAX_VALUE }.thenBy { it.id })
        .distinctBy { "${it.id}_${it.name.lowercase(Locale.US)}" }
        .take(limit)
        .map { mapCredit(it, isGuest = false, isCrew = false) }

    private fun extractOrderedGuestStars(
        rawGuests: List<TmdbPersonCreditDto>,
        limit: Int = 16
    ): List<EpisodeCastMember> = rawGuests
        .filter { it.name.isNotBlank() && it.job.isNullOrBlank() }
        .sortedWith(compareBy<TmdbPersonCreditDto> { it.order ?: Int.MAX_VALUE }.thenBy { it.id })
        .distinctBy { "${it.id}_${it.name.lowercase(Locale.US)}" }
        .take(limit)
        .map { mapCredit(it, isGuest = true, isCrew = false) }

    private fun mapCredit(dto: TmdbPersonCreditDto, isGuest: Boolean, isCrew: Boolean = false): EpisodeCastMember =
        EpisodeCastMember(
            id = dto.id,
            name = dto.name,
            character = dto.character.orEmpty(),
            profileUrl = dto.profilePath?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { "${MetadataApiFactory.TMDB_IMG_W342}$it" },
            isGuestStar = isGuest,
            job = dto.job.orEmpty(),
            department = dto.department.orEmpty(),
            isCrew = isCrew,
            order = dto.order ?: Int.MAX_VALUE
        )

    private fun mapReview(dto: TmdbReviewItemDto): UserReviewItem {
        val rawAvatar = dto.authorDetails?.avatarPath?.trim().orEmpty()
        // Strictly enforce TMDB-only artwork: ignore Gravatar/external avatar paths (e.g. "/https://...")
        val tmdbAvatarUrl = if (rawAvatar.startsWith("/") && !rawAvatar.startsWith("/http", ignoreCase = true)) {
            EmberCard.resolvePosterUrl(rawAvatar, width = 185)
        } else {
            EmberCard.resolvePosterUrl(rawAvatar, width = 185)
        }
        val tenScaleRating = dto.authorDetails?.rating?.takeIf { it > 0.0 }
        val fiveStar = tenScaleRating?.let { score10 ->
            val half = (score10 / 2.0).coerceIn(0.5, 5.0)
            val roundedHalf = kotlin.math.round(half * 2.0) / 2.0
            if (roundedHalf % 1.0 == 0.0) "${roundedHalf.toInt()} ★"
            else String.format(Locale.US, "%.1f ★", roundedHalf)
        }.orEmpty()
        val fullText = dto.content.trim()
        val displayAuthor = dto.author.ifBlank { dto.authorDetails?.username.orEmpty() }
            .ifBlank { dto.authorDetails?.name.orEmpty() }
            .ifBlank { "Viewer" }
        return UserReviewItem(
            id = dto.id.ifBlank { "${displayAuthor}_${dto.createdAt.orEmpty()}" },
            author = displayAuthor,
            rating = tenScaleRating?.let { String.format(Locale.US, "%.1f/10", it) }.orEmpty(),
            content = fullText.take(900),
            createdAt = WatchProgressRepository.formatIsoAirDate(dto.createdAt?.take(10)),
            avatarUrl = tmdbAvatarUrl,
            fiveStarScore = fiveStar,
            fullContent = fullText
        )
    }
}
