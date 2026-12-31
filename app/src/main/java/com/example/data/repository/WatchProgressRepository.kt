package com.example.data.repository

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.WatchProgressDao
import com.example.worker.WatchProgressSyncWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Immutable Nabo-style watch metrics computed for any movie or TV show.
 */
data class WatchProgressSummary(
    val mediaKey: String = "",
    val isShow: Boolean = false,
    val percentComplete: Int = 0, // 0..100
    val progressFraction: Float = 0f, // 0.0f..1.0f
    val watchedCount: Int = 0,
    val totalAiredCount: Int = 0,
    val unwatchedAiredCount: Int = 0,
    val currentEpisode: String = "", // e.g., "S01E04" (next unwatched aired, or last watched if caught up)
    val currentSeasonNumber: Int = 0,
    val currentEpisodeNumber: Int = 0,
    val originalAirDate: String = "",
    val lastWatchedDate: String = "",
    val lastWatchedAtMs: Long? = null,
    val isWatched: Boolean = false,
    val isCaughtUp: Boolean = false
)

/**
 * Immutable season-level watch metrics counting strictly aired & available episodes.
 */
data class SeasonWatchProgressSummary(
    val showMediaKey: String = "",
    val seasonNumber: Int = 0,
    val percentComplete: Int = 0,
    val progressFraction: Float = 0f,
    val watchedCount: Int = 0,
    val totalAiredCount: Int = 0,
    val unwatchedAiredCount: Int = 0,
    val currentEpisode: String = "",
    val originalAirDate: String = "",
    val lastWatchedDate: String = "",
    val isWatched: Boolean = false,
    val isCaughtUp: Boolean = false
)

/**
 * Lightweight descriptor used when syncing TMDB/Ember episode lists into Room so air_date
 * and availability are accurately stored without clobbering existing watch state.
 */
data class EpisodeMetadataSeed(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String = "",
    val overview: String = "",
    val airDate: String? = null,
    val isAvailable: Boolean = true,
    val runtimeMinutes: Int = 0,
    val stillUrl: String? = null,
    val voteAverage: Double = 0.0,
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false
)

class WatchProgressRepository(
    private val dao: WatchProgressDao,
    private val prefs: UserPreferencesDataStore,
    private val appContext: Context? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val todayIsoProvider: () -> String = { currentIsoDate() },
    private val onEnqueueSync: ((mediaKey: String, isShow: Boolean, season: Int, episode: Int, watched: Boolean, progress: Float, tmdbId: Int, traktId: Int, title: String, emberCardKey: String) -> Unit)? = null
) {
    companion object {
        const val DEFAULT_WATCHED_THRESHOLD = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD

        /**
         * Computes clamped playback fraction `playbackPosition / duration` in [0.0f, 1.0f].
         * Returns 0f whenever duration <= 0 or position <= 0.
         */
        fun computePlaybackRatio(playbackPositionMs: Long, durationMs: Long): Float {
            if (durationMs <= 0L || playbackPositionMs <= 0L) return 0f
            return (playbackPositionMs.toDouble() / durationMs.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }

        /**
         * Strict watch-completion predicate: true ONLY when `durationMs > 0` and
         * `playbackPositionMs / durationMs >= watchedThreshold` (default 0.90f).
         */
        fun hasReachedWatchedThreshold(
            playbackPositionMs: Long,
            durationMs: Long,
            watchedThreshold: Float = DEFAULT_WATCHED_THRESHOLD
        ): Boolean {
            if (durationMs <= 0L || playbackPositionMs <= 0L || !watchedThreshold.isFinite()) return false
            val clampedThreshold = watchedThreshold.coerceIn(
                UserPreferencesDataStore.MIN_WATCHED_THRESHOLD,
                UserPreferencesDataStore.MAX_WATCHED_THRESHOLD
            )
            val ratio = (playbackPositionMs.toDouble() / durationMs.toDouble()).toFloat()
            return ratio >= clampedThreshold
        }

        fun hasReachedWatchedThreshold(
            progress: Float,
            watchedThreshold: Float = DEFAULT_WATCHED_THRESHOLD
        ): Boolean {
            if (!progress.isFinite() || !watchedThreshold.isFinite()) return false
            val clampedThreshold = watchedThreshold.coerceIn(
                UserPreferencesDataStore.MIN_WATCHED_THRESHOLD,
                UserPreferencesDataStore.MAX_WATCHED_THRESHOLD
            )
            return progress.coerceIn(0f, 1f) >= clampedThreshold
        }

        fun currentIsoDate(epochMs: Long = System.currentTimeMillis()): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                return Instant.ofEpochMilli(epochMs)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            }
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getDefault()
            }
            return fmt.format(Date(epochMs))
        }

        fun formatEpisodeCode(seasonNumber: Int, episodeNumber: Int): String =
            "S%02d : E%02d".format(Locale.US, seasonNumber.coerceAtLeast(0), episodeNumber.coerceAtLeast(0))

        fun formatIsoAirDate(isoDate: String?): String {
            val cleaned = isoDate?.trim().orEmpty()
            if (cleaned.isBlank() || cleaned.equals("null", ignoreCase = true)) return ""
            return try {
                val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                val parsed = parser.parse(cleaned.take(10)) ?: return cleaned
                val out = SimpleDateFormat("MMM d, yyyy", Locale.US)
                out.format(parsed)
            } catch (_: Exception) {
                cleaned
            }
        }

        fun formatEpochDate(epochMs: Long?): String {
            if (epochMs == null || epochMs <= 0L) return ""
            return try {
                val out = SimpleDateFormat("MMM d, yyyy", Locale.US)
                out.format(Date(epochMs))
            } catch (_: Exception) {
                ""
            }
        }

        fun todayIsoDate(): String = currentIsoDate()

        private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

        const val UNRELEASED_WATCHED_MESSAGE = "Not released yet"

        private val HUMAN_DATE_FORMATTERS: List<DateTimeFormatter> by lazy {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                listOf(
                    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US),
                    DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US),
                    DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US),
                    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US),
                    DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.US)
                )
            } else {
                emptyList()
            }
        }

        /**
         * Parses an ISO (`yyyy-MM-dd` or ISO-8601 timestamp) or formatted release/air date
         * (`MMM d, yyyy`, `MMMM d, yyyy`, `dd MMM yyyy`) into a [LocalDate], or returns null
         * for blank/TBA/unknown values.
         */
        @RequiresApi(Build.VERSION_CODES.O)
        fun parseFlexibleLocalDate(raw: String?): LocalDate? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() ||
                trimmed.equals("null", ignoreCase = true) ||
                trimmed.equals("N/A", ignoreCase = true) ||
                trimmed.equals("TBA", ignoreCase = true) ||
                trimmed == "—" || trimmed == "-"
            ) {
                return null
            }
            parseIsoLocalDate(trimmed)?.let { return it }
            // Strip common prefixes like "Releases ", "Premieres ", "Original Air: ", "Airs "
            val cleaned = trimmed
                .replace(Regex("^(?:Releases|Premieres|Original Air:|Airs|Releasing)\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
            parseIsoLocalDate(cleaned)?.let { return it }
            for (fmt in HUMAN_DATE_FORMATTERS) {
                val parsed = runCatching { LocalDate.parse(cleaned, fmt) }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }

        /**
         * Returns true strictly when the parsed release/air date is AFTER [today] (unreleased),
         * or when no full date is parseable and [fallbackYear] is strictly after `today.year`.
         * Null, blank, or TBA dates NEVER return true.
         */
        fun isFutureReleaseDate(
            rawDate: String?,
            today: LocalDate = LocalDate.now(),
            fallbackYear: Int? = null
        ): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val parsed = parseFlexibleLocalDate(rawDate)
                if (parsed != null) return parsed.isAfter(today)
                if (fallbackYear != null && fallbackYear > today.year) return true
                return false
            }
            val clean = normalizeValidIsoDate(rawDate)
            if (clean != null) return clean > currentIsoDate()
            return fallbackYear != null && fallbackYear > today.year
        }

        private val POSTER_MMM_DD_YYYY_FORMATTER: DateTimeFormatter? by lazy {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.US)
            } else {
                null
            }
        }

        /**
         * Formats poster chip release/air dates strictly according to display rules:
         * - Upcoming / Coming Soon titles with a known full date: `MMM DD, YYYY` (e.g., `May 05, 2027`).
         * - Titles more than 1 year old (`date < today - 1 year`): year only (`YYYY`).
         * - Recently released titles (within the last year) with a known full date: `MMM DD, YYYY`.
         * - TV shows with NULL / TBA / unknown dates: returns `null` (omit label completely).
         * - Movies with unknown release dates: returns `"TBA"`.
         */
        fun formatPosterReleaseDate(
            isShow: Boolean,
            releaseDate: String?,
            year: Int? = null,
            isUpcomingOrComingSoon: Boolean = false,
            today: LocalDate = LocalDate.now()
        ): String? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val parsed = parseFlexibleLocalDate(releaseDate)
                if (parsed != null) {
                    val oneYearAgo = today.minusYears(1)
                    return when {
                        parsed.isAfter(today) || isUpcomingOrComingSoon ->
                            POSTER_MMM_DD_YYYY_FORMATTER?.format(parsed) ?: parsed.year.toString()
                        parsed.isBefore(oneYearAgo) ->
                            parsed.year.toString()
                        else ->
                            POSTER_MMM_DD_YYYY_FORMATTER?.format(parsed) ?: parsed.year.toString()
                    }
                }
            } else {
                val iso = normalizeValidIsoDate(releaseDate)
                if (iso != null) {
                    val parsedYear = iso.take(4).toIntOrNull()
                    val todayIso = currentIsoDate()
                    val todayYear = todayIso.take(4).toIntOrNull() ?: 2026
                    if (iso > todayIso || isUpcomingOrComingSoon) {
                        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                        val out = SimpleDateFormat("MMM dd, yyyy", Locale.US)
                        return runCatching { sdf.parse(iso)?.let { out.format(it) } }.getOrNull() ?: parsedYear?.toString()
                    }
                    if (parsedYear != null && parsedYear < todayYear - 1) {
                        return parsedYear.toString()
                    }
                }
            }
            val cleanYear = year?.takeIf { it in 1900..2100 }
                ?: releaseDate?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }
            if (cleanYear != null) {
                return cleanYear.toString()
            }
            return if (isShow) null else "TBA"
        }

        @RequiresApi(Build.VERSION_CODES.O)
        fun parseIsoLocalDate(raw: String?): LocalDate? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.length < 10 || trimmed.equals("null", ignoreCase = true)) return null
            val iso = trimmed.take(10)
            if (!ISO_DATE_REGEX.matches(iso)) return null
            return runCatching { LocalDate.parse(iso) }.getOrNull()
        }

        @RequiresApi(Build.VERSION_CODES.O)
        fun isAired(airDate: LocalDate?, today: LocalDate = LocalDate.now()): Boolean =
            airDate != null && !airDate.isAfter(today)

        fun normalizeValidIsoDate(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.length < 10 || trimmed.equals("null", ignoreCase = true)) return null
            val iso = trimmed.take(10)
            if (!ISO_DATE_REGEX.matches(iso)) return null
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { LocalDate.parse(iso).toString() }.getOrNull()
            } else {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                runCatching { sdf.parse(iso)?.let { iso } }.getOrNull()
            }
        }

        /**
         * Available-only episode eligibility rule:
         * Requires `isAvailable == true` AND a valid `airDate != null && !airDate.isAfter(today)`.
         * Unaired, future, null, blank, or malformed air dates NEVER count toward total episodes.
         */
        fun isAiredAndAvailable(
            airDate: String?,
            isAvailable: Boolean,
            todayIso: String = currentIsoDate()
        ): Boolean {
            if (!isAvailable) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val parsedAirDate = parseIsoLocalDate(airDate) ?: return false
                val referenceDate = parseIsoLocalDate(todayIso) ?: LocalDate.now()
                return !parsedAirDate.isAfter(referenceDate)
            }
            val cleanAir = normalizeValidIsoDate(airDate) ?: return false
            val cleanToday = normalizeValidIsoDate(todayIso) ?: currentIsoDate()
            return cleanAir <= cleanToday
        }

        /**
         * Canonical show-level watched evaluation:
         * A TV show is treated as fully watched (`isFullyWatched = true`) whenever:
         * 1. ALL currently available/aired episodes (`airDate != null && !airDate.isAfter(today)`
         *    and `isAvailable == true`) are marked as watched (evaluating main seasons `>= 1`
         *    when present so unwatched bonus Season 0 specials do not block series completion,
         *    or falling back to all available/aired episodes if only specials exist), OR
         * 2. ALL available seasons have been marked as watched (every available/aired episode in
         *    each season is watched or that season number is in [watchedSeasonNumbers]).
         */
        fun isShowFullyWatched(
            episodes: List<EpisodeWatchProgressEntity>,
            watchedSeasonNumbers: Set<Int> = emptySet(),
            availableSeasonNumbers: Set<Int> = emptySet(),
            today: LocalDate = LocalDate.now()
        ): Boolean {
            val todayIso = today.toString()
            val airedAvailable = episodes.filter { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
            val mainAired = airedAvailable.filter { it.seasonNumber >= 1 }
            val effectiveAired = mainAired.ifEmpty { airedAvailable }

            if (effectiveAired.isNotEmpty()) {
                if (effectiveAired.all { it.isWatched }) return true
                val episodesBySeason = effectiveAired.groupBy { it.seasonNumber }
                val allSeasonsWatched = episodesBySeason.isNotEmpty() &&
                    episodesBySeason.all { (seasonNum, seasonEps) ->
                        seasonNum in watchedSeasonNumbers || seasonEps.all { it.isWatched }
                    }
                if (allSeasonsWatched) return true
            }

            val mainTargetSeasons = availableSeasonNumbers.filter { it >= 1 }.toSet()
            val targetSeasons = mainTargetSeasons.ifEmpty { availableSeasonNumbers }
            if (targetSeasons.isNotEmpty() && targetSeasons.all { it in watchedSeasonNumbers }) {
                return true
            }
            return false
        }

        /**
         * Groups persisted Room episodes by `showMediaKey` and evaluates `isFullyWatched` for each show.
         */
        fun evaluateWatchedShowMap(
            allEpisodes: List<EpisodeWatchProgressEntity>,
            today: LocalDate = LocalDate.now()
        ): Map<String, Boolean> {
            if (allEpisodes.isEmpty()) return emptyMap()
            return allEpisodes
                .groupBy { it.showMediaKey }
                .mapValues { (_, eps) -> isShowFullyWatched(episodes = eps, today = today) }
        }

        /**
         * Evaluates unwatched released/available episode counts per show using the exact same
         * release-date rule (`airDate != null && airDate <= today && isAvailable == true`),
         * preferring main seasons (`>= 1`) when present so undated/future seasons or bonus
         * specials never mask a fully watched TV show.
         */
        fun evaluateUnwatchedAiredCounts(
            allEpisodes: List<EpisodeWatchProgressEntity>,
            today: LocalDate = LocalDate.now()
        ): Map<String, Int> {
            if (allEpisodes.isEmpty()) return emptyMap()
            val todayIso = today.toString()
            return allEpisodes
                .groupBy { it.showMediaKey }
                .mapValues { (_, eps) ->
                    val airedAvailable = eps.filter { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
                    val mainAired = airedAvailable.filter { it.seasonNumber >= 1 }
                    val effectiveAired = mainAired.ifEmpty { airedAvailable }
                    effectiveAired.count { !it.isWatched }
                }
        }

        /**
         * Expands any movie or TV show key into all canonical key aliases (`tv_123`, `show/123`,
         * `show_123`, `movie_123`, `movie/123`) so watched checks match across Home, Discover,
         * Lists, Search, Smart Lists, and catalog cards.
         */
        fun expandWatchedMediaKeyAliases(rawKey: String): List<String> {
            val clean = rawKey.trim()
            if (clean.isEmpty()) return emptyList()
            val out = LinkedHashSet<String>()
            out.add(clean)
            when {
                clean.startsWith("tv_") -> {
                    val id = clean.removePrefix("tv_")
                    if (id.isNotBlank()) {
                        out.add("show/$id")
                        out.add("show_$id")
                    }
                }
                clean.startsWith("show/") -> {
                    val id = clean.removePrefix("show/")
                    if (id.isNotBlank()) {
                        out.add("tv_$id")
                        out.add("show_$id")
                    }
                }
                clean.startsWith("show_") -> {
                    val id = clean.removePrefix("show_")
                    if (id.isNotBlank()) {
                        out.add("tv_$id")
                        out.add("show/$id")
                    }
                }
                clean.startsWith("movie_") -> {
                    val id = clean.removePrefix("movie_")
                    if (id.isNotBlank()) out.add("movie/$id")
                }
                clean.startsWith("movie/") -> {
                    val id = clean.removePrefix("movie/")
                    if (id.isNotBlank()) out.add("movie_$id")
                }
            }
            return out.toList()
        }
    }

    private fun triggerBackgroundSync(
        mediaKey: String,
        isShow: Boolean,
        season: Int,
        episode: Int,
        watched: Boolean,
        progress: Float,
        tmdbId: Int,
        traktId: Int,
        title: String,
        emberCardKey: String
    ) {
        if (onEnqueueSync != null) {
            onEnqueueSync.invoke(mediaKey, isShow, season, episode, watched, progress, tmdbId, traktId, title, emberCardKey)
            return
        }
        val ctx = appContext ?: return
        WatchProgressSyncWorker.enqueueSync(
            context = ctx,
            mediaKey = mediaKey,
            isShow = isShow,
            seasonNumber = season,
            episodeNumber = episode,
            watched = watched,
            progress = progress,
            tmdbId = tmdbId,
            traktId = traktId,
            title = title,
            emberCardKey = emberCardKey
        )
    }

    /**
     * Records movie playback using raw position & duration milliseconds, marking the movie
     * fully watched ONLY when `playbackPositionMs / durationMs >= watchedThreshold` (default 0.90f).
     */
    suspend fun recordMoviePlaybackPosition(
        mediaKey: String,
        playbackPositionMs: Long,
        durationMs: Long,
        tmdbId: Int = 0,
        traktId: Int = 0,
        imdbId: String = "",
        title: String = "",
        releaseDate: String? = null,
        runtimeMinutes: Int = 0,
        emberCardKey: String = ""
    ): MovieWatchProgressEntity {
        val threshold = prefs.getWatchedThreshold()
        val ratio = computePlaybackRatio(playbackPositionMs, durationMs)
        val reachedThreshold = hasReachedWatchedThreshold(playbackPositionMs, durationMs, threshold)
        return recordMovieProgressInternal(
            mediaKey = mediaKey,
            clampedProgress = ratio,
            reachedThreshold = reachedThreshold,
            tmdbId = tmdbId,
            traktId = traktId,
            imdbId = imdbId,
            title = title,
            releaseDate = releaseDate,
            runtimeMinutes = runtimeMinutes,
            emberCardKey = emberCardKey
        )
    }

    /**
     * Records movie playback progress (0.0f..1.0f). Automatically marks watched and schedules
     * Trakt + vSeeBox + Firestore sync once progress >= watchedThreshold (default 0.90f).
     */
    suspend fun recordMovieProgress(
        mediaKey: String,
        progress: Float,
        tmdbId: Int = 0,
        traktId: Int = 0,
        imdbId: String = "",
        title: String = "",
        releaseDate: String? = null,
        runtimeMinutes: Int = 0,
        emberCardKey: String = ""
    ): MovieWatchProgressEntity {
        val threshold = prefs.getWatchedThreshold()
        val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        val reachedThreshold = hasReachedWatchedThreshold(clamped, threshold)
        return recordMovieProgressInternal(
            mediaKey = mediaKey,
            clampedProgress = clamped,
            reachedThreshold = reachedThreshold,
            tmdbId = tmdbId,
            traktId = traktId,
            imdbId = imdbId,
            title = title,
            releaseDate = releaseDate,
            runtimeMinutes = runtimeMinutes,
            emberCardKey = emberCardKey
        )
    }

    private suspend fun recordMovieProgressInternal(
        mediaKey: String,
        clampedProgress: Float,
        reachedThreshold: Boolean,
        tmdbId: Int,
        traktId: Int,
        imdbId: String,
        title: String,
        releaseDate: String?,
        runtimeMinutes: Int,
        emberCardKey: String
    ): MovieWatchProgressEntity {
        val existing = dao.getMovieProgress(mediaKey)
        val now = nowProvider()
        val effectiveReleaseDate = releaseDate?.takeIf { it.isNotBlank() } ?: existing?.releaseDate
        val isUnreleased = isFutureReleaseDate(effectiveReleaseDate)
        val effectiveReached = reachedThreshold && !isUnreleased
        val newWatched = effectiveReached || (existing?.isWatched == true)
        val normalizedProgress = if (effectiveReached) maxOf(clampedProgress, 1f) else clampedProgress
        val newLastWatchedAt = if (effectiveReached) now else existing?.lastWatchedAtMs

        val entity = MovieWatchProgressEntity(
            mediaKey = mediaKey,
            tmdbId = if (tmdbId > 0) tmdbId else existing?.tmdbId ?: 0,
            traktId = if (traktId > 0) traktId else existing?.traktId ?: 0,
            imdbId = imdbId.ifBlank { existing?.imdbId.orEmpty() },
            title = title.ifBlank { existing?.title.orEmpty() },
            releaseDate = effectiveReleaseDate,
            runtimeMinutes = if (runtimeMinutes > 0) runtimeMinutes else existing?.runtimeMinutes ?: 0,
            progress = normalizedProgress,
            isWatched = newWatched,
            lastWatchedAtMs = newLastWatchedAt,
            updatedAtMs = now
        )
        dao.upsertMovieProgress(entity)

        if (reachedThreshold || normalizedProgress > 0f) {
            triggerBackgroundSync(
                mediaKey = mediaKey,
                isShow = false,
                season = 0,
                episode = 0,
                watched = newWatched,
                progress = normalizedProgress,
                tmdbId = entity.tmdbId,
                traktId = entity.traktId,
                title = entity.title,
                emberCardKey = emberCardKey
            )
        }
        return entity
    }

    /**
     * Records TV episode playback using raw position & duration milliseconds, marking the episode
     * fully watched ONLY when `playbackPositionMs / durationMs >= watchedThreshold` (default 0.90f).
     */
    suspend fun recordEpisodePlaybackPosition(
        showMediaKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        playbackPositionMs: Long,
        durationMs: Long,
        showTmdbId: Int = 0,
        showImdbId: String = "",
        title: String = "",
        overview: String = "",
        airDate: String? = null,
        isAvailable: Boolean = true,
        runtimeMinutes: Int = 0,
        stillUrl: String? = null,
        voteAverage: Double = 0.0,
        traktId: Int = 0,
        emberCardKey: String = ""
    ): EpisodeWatchProgressEntity {
        val threshold = prefs.getWatchedThreshold()
        val ratio = computePlaybackRatio(playbackPositionMs, durationMs)
        val reachedThreshold = hasReachedWatchedThreshold(playbackPositionMs, durationMs, threshold)
        return recordEpisodeProgressInternal(
            showMediaKey = showMediaKey,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            clampedProgress = ratio,
            reachedThreshold = reachedThreshold,
            showTmdbId = showTmdbId,
            showImdbId = showImdbId,
            title = title,
            overview = overview,
            airDate = airDate,
            isAvailable = isAvailable,
            runtimeMinutes = runtimeMinutes,
            stillUrl = stillUrl,
            voteAverage = voteAverage,
            traktId = traktId,
            emberCardKey = emberCardKey
        )
    }

    /**
     * Records TV episode playback progress (0.0f..1.0f). Automatically marks watched and schedules
     * Trakt + vSeeBox + Firestore sync once progress >= watchedThreshold (default 0.90f).
     */
    suspend fun recordEpisodeProgress(
        showMediaKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        progress: Float,
        showTmdbId: Int = 0,
        showImdbId: String = "",
        title: String = "",
        overview: String = "",
        airDate: String? = null,
        isAvailable: Boolean = true,
        runtimeMinutes: Int = 0,
        stillUrl: String? = null,
        voteAverage: Double = 0.0,
        traktId: Int = 0,
        emberCardKey: String = ""
    ): EpisodeWatchProgressEntity {
        val threshold = prefs.getWatchedThreshold()
        val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        val reachedThreshold = hasReachedWatchedThreshold(clamped, threshold)
        return recordEpisodeProgressInternal(
            showMediaKey = showMediaKey,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            clampedProgress = clamped,
            reachedThreshold = reachedThreshold,
            showTmdbId = showTmdbId,
            showImdbId = showImdbId,
            title = title,
            overview = overview,
            airDate = airDate,
            isAvailable = isAvailable,
            runtimeMinutes = runtimeMinutes,
            stillUrl = stillUrl,
            voteAverage = voteAverage,
            traktId = traktId,
            emberCardKey = emberCardKey
        )
    }

    private suspend fun recordEpisodeProgressInternal(
        showMediaKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        clampedProgress: Float,
        reachedThreshold: Boolean,
        showTmdbId: Int,
        showImdbId: String,
        title: String,
        overview: String,
        airDate: String?,
        isAvailable: Boolean,
        runtimeMinutes: Int,
        stillUrl: String?,
        voteAverage: Double,
        traktId: Int,
        emberCardKey: String
    ): EpisodeWatchProgressEntity {
        val key = EpisodeWatchProgressEntity.buildKey(showMediaKey, seasonNumber, episodeNumber)
        val existing = dao.getEpisode(key)
        val now = nowProvider()
        val effectiveAirDate = airDate?.takeIf { it.isNotBlank() } ?: existing?.airDate
        val isUnreleased = isFutureReleaseDate(effectiveAirDate)
        val effectiveReached = reachedThreshold && !isUnreleased
        val newWatched = effectiveReached || (existing?.isWatched == true)
        val normalizedProgress = if (effectiveReached) maxOf(clampedProgress, 1f) else clampedProgress
        val newLastWatchedAt = if (effectiveReached) now else existing?.lastWatchedAtMs

        val entity = EpisodeWatchProgressEntity(
            episodeKey = key,
            showMediaKey = showMediaKey,
            showTmdbId = if (showTmdbId > 0) showTmdbId else existing?.showTmdbId ?: 0,
            showImdbId = showImdbId.ifBlank { existing?.showImdbId.orEmpty() },
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            title = title.ifBlank { existing?.title.orEmpty() },
            overview = overview.ifBlank { existing?.overview.orEmpty() },
            airDate = effectiveAirDate,
            isAvailable = existing?.isAvailable ?: isAvailable,
            runtimeMinutes = if (runtimeMinutes > 0) runtimeMinutes else existing?.runtimeMinutes ?: 0,
            stillUrl = stillUrl ?: existing?.stillUrl,
            voteAverage = if (voteAverage > 0.0) voteAverage else existing?.voteAverage ?: 0.0,
            progress = normalizedProgress,
            isWatched = newWatched,
            lastWatchedAtMs = newLastWatchedAt,
            updatedAtMs = now,
            isSeasonPremiere = existing?.isSeasonPremiere == true,
            isSeriesPremiere = existing?.isSeriesPremiere == true,
            isSeasonFinale = existing?.isSeasonFinale == true,
            isSeriesFinale = existing?.isSeriesFinale == true
        )
        dao.upsertEpisode(entity)

        if (reachedThreshold || normalizedProgress > 0f) {
            triggerBackgroundSync(
                mediaKey = showMediaKey,
                isShow = true,
                season = seasonNumber,
                episode = episodeNumber,
                watched = newWatched,
                progress = normalizedProgress,
                tmdbId = entity.showTmdbId,
                traktId = traktId,
                title = entity.title,
                emberCardKey = emberCardKey
            )
        }
        return entity
    }

    /**
     * Explicit movie watched toggle.
     */
    suspend fun setMovieWatched(
        mediaKey: String,
        watched: Boolean,
        tmdbId: Int = 0,
        traktId: Int = 0,
        imdbId: String = "",
        title: String = "",
        releaseDate: String? = null,
        runtimeMinutes: Int = 0,
        emberCardKey: String = ""
    ): MovieWatchProgressEntity {
        val existing = dao.getMovieProgress(mediaKey)
        val now = nowProvider()
        val effectiveReleaseDate = releaseDate?.takeIf { it.isNotBlank() } ?: existing?.releaseDate
        if (watched && isFutureReleaseDate(effectiveReleaseDate)) {
            return existing ?: MovieWatchProgressEntity(
                mediaKey = mediaKey,
                tmdbId = tmdbId,
                traktId = traktId,
                imdbId = imdbId,
                title = title,
                releaseDate = effectiveReleaseDate,
                runtimeMinutes = runtimeMinutes,
                progress = 0f,
                isWatched = false,
                lastWatchedAtMs = null,
                updatedAtMs = now
            )
        }
        val entity = MovieWatchProgressEntity(
            mediaKey = mediaKey,
            tmdbId = if (tmdbId > 0) tmdbId else existing?.tmdbId ?: 0,
            traktId = if (traktId > 0) traktId else existing?.traktId ?: 0,
            imdbId = imdbId.ifBlank { existing?.imdbId.orEmpty() },
            title = title.ifBlank { existing?.title.orEmpty() },
            releaseDate = effectiveReleaseDate,
            runtimeMinutes = if (runtimeMinutes > 0) runtimeMinutes else existing?.runtimeMinutes ?: 0,
            progress = if (watched) 1.0f else 0.0f,
            isWatched = watched,
            lastWatchedAtMs = if (watched) now else null,
            updatedAtMs = now,
            unwatchedAtMs = if (watched) null else now
        )
        dao.upsertMovieProgress(entity)
        triggerBackgroundSync(
            mediaKey = mediaKey,
            isShow = false,
            season = 0,
            episode = 0,
            watched = watched,
            progress = entity.progress,
            tmdbId = entity.tmdbId,
            traktId = entity.traktId,
            title = entity.title,
            emberCardKey = emberCardKey
        )
        return entity
    }

    /**
     * Explicit single-episode watched toggle. Refuses to mark an unreleased episode (`airDate > today`)
     * as watched while still allowing unmarking if previously marked.
     */
    suspend fun toggleEpisodeWatched(
        showMediaKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        watched: Boolean,
        showTmdbId: Int = 0,
        showImdbId: String = "",
        title: String = "",
        airDate: String? = null,
        traktId: Int = 0,
        emberCardKey: String = "",
        enqueueSync: Boolean = true
    ): EpisodeWatchProgressEntity {
        val key = EpisodeWatchProgressEntity.buildKey(showMediaKey, seasonNumber, episodeNumber)
        val existing = dao.getEpisode(key)
        val now = nowProvider()
        val effectiveAirDate = airDate?.takeIf { it.isNotBlank() } ?: existing?.airDate
        if (watched && isFutureReleaseDate(effectiveAirDate)) {
            return existing ?: EpisodeWatchProgressEntity(
                episodeKey = key,
                showMediaKey = showMediaKey,
                showTmdbId = showTmdbId,
                showImdbId = showImdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                title = title.ifBlank { "Episode $episodeNumber" },
                airDate = effectiveAirDate,
                isAvailable = false,
                progress = 0f,
                isWatched = false,
                lastWatchedAtMs = null,
                updatedAtMs = now
            )
        }
        val entity = EpisodeWatchProgressEntity(
            episodeKey = key,
            showMediaKey = showMediaKey,
            showTmdbId = if (showTmdbId > 0) showTmdbId else existing?.showTmdbId ?: 0,
            showImdbId = showImdbId.ifBlank { existing?.showImdbId.orEmpty() },
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            title = title.ifBlank { existing?.title ?: "Episode $episodeNumber" },
            overview = existing?.overview.orEmpty(),
            airDate = effectiveAirDate,
            isAvailable = existing?.isAvailable ?: true,
            runtimeMinutes = existing?.runtimeMinutes ?: 0,
            stillUrl = existing?.stillUrl,
            voteAverage = existing?.voteAverage ?: 0.0,
            progress = if (watched) 1.0f else 0.0f,
            isWatched = watched,
            lastWatchedAtMs = if (watched) now else null,
            updatedAtMs = now,
            isSeasonPremiere = existing?.isSeasonPremiere == true,
            isSeriesPremiere = existing?.isSeriesPremiere == true,
            isSeasonFinale = existing?.isSeasonFinale == true,
            isSeriesFinale = existing?.isSeriesFinale == true,
            unwatchedAtMs = if (watched) null else now
        )
        dao.upsertEpisode(entity)
        if (enqueueSync) {
            triggerBackgroundSync(
                mediaKey = showMediaKey,
                isShow = true,
                season = seasonNumber,
                episode = episodeNumber,
                watched = watched,
                progress = entity.progress,
                tmdbId = entity.showTmdbId,
                traktId = traktId,
                title = entity.title,
                emberCardKey = emberCardKey
            )
        }
        return entity
    }

    /**
     * Marks an entire season watched or unwatched in Room (using known episodes, or seeding
     * episodes if the caller provides them) and enqueues a season-level sync worker.
     *
     * When [watched] is true, only aired & available episodes (`airDate != null && !airDate.isAfter(today)`)
     * are marked watched so unaired/future episodes are never falsely completed.
     */
    suspend fun setSeasonWatched(
        showMediaKey: String,
        seasonNumber: Int,
        watched: Boolean,
        showTmdbId: Int = 0,
        showImdbId: String = "",
        showTitle: String = "",
        traktId: Int = 0,
        emberCardKey: String = "",
        seedEpisodes: List<EpisodeMetadataSeed> = emptyList(),
        enqueueSync: Boolean = true
    ): List<EpisodeWatchProgressEntity> {
        val now = nowProvider()
        val todayIso = todayIsoProvider()
        if (seedEpisodes.isNotEmpty()) {
            syncShowEpisodesMetadata(
                showMediaKey = showMediaKey,
                showTmdbId = showTmdbId,
                showImdbId = showImdbId,
                episodes = seedEpisodes
            )
        }
        val seasonEps = dao.getSeasonEpisodes(showMediaKey, seasonNumber)
        val hasAiredInSeason = seasonEps.any { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
        if (seasonEps.isNotEmpty()) {
            if (watched) {
                if (!hasAiredInSeason) {
                    return seasonEps
                }
                dao.updateAiredSeasonWatchedState(
                    showMediaKey = showMediaKey,
                    seasonNumber = seasonNumber,
                    todayIso = todayIso,
                    watched = true,
                    progress = 1.0f,
                    lastWatchedAtMs = now,
                    updatedAtMs = now
                )
            } else {
                dao.updateSeasonWatchedState(
                    showMediaKey = showMediaKey,
                    seasonNumber = seasonNumber,
                    watched = false,
                    progress = 0.0f,
                    lastWatchedAtMs = null,
                    updatedAtMs = now
                )
            }
        }
        val updated = dao.getSeasonEpisodes(showMediaKey, seasonNumber)
        if (enqueueSync && (!watched || hasAiredInSeason)) {
            triggerBackgroundSync(
                mediaKey = showMediaKey,
                isShow = true,
                season = seasonNumber,
                episode = -1, // -1 signals whole-season toggle to WatchProgressSyncWorker
                watched = watched,
                progress = if (watched) 1.0f else 0.0f,
                tmdbId = showTmdbId,
                traktId = traktId,
                title = showTitle,
                emberCardKey = emberCardKey
            )
        }
        return updated
    }

    /**
     * Marks all seasons (all seeded/known episodes) of a show watched or unwatched in Room
     * and enqueues per-season sync jobs. When [watched] is true, unaired/future episodes remain unwatched.
     */
    suspend fun setAllSeasonsWatched(
        showMediaKey: String,
        seasonNumbers: List<Int>,
        watched: Boolean,
        showTmdbId: Int = 0,
        showImdbId: String = "",
        showTitle: String = "",
        traktId: Int = 0,
        emberCardKey: String = "",
        seedEpisodes: List<EpisodeMetadataSeed> = emptyList(),
        enqueueSync: Boolean = true
    ): List<EpisodeWatchProgressEntity> {
        val now = nowProvider()
        val todayIso = todayIsoProvider()
        if (seedEpisodes.isNotEmpty()) {
            syncShowEpisodesMetadata(
                showMediaKey = showMediaKey,
                showTmdbId = showTmdbId,
                showImdbId = showImdbId,
                episodes = seedEpisodes
            )
        }
        val allExisting = dao.getShowEpisodes(showMediaKey)
        val allSeasons = (seasonNumbers + allExisting.map { it.seasonNumber }).distinct().sorted()
        allSeasons.forEach { seasonNum ->
            val seasonEps = allExisting.filter { it.seasonNumber == seasonNum }
            val hasAiredInSeason = seasonEps.any { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
            if (watched) {
                if (!hasAiredInSeason) return@forEach
                dao.updateAiredSeasonWatchedState(
                    showMediaKey = showMediaKey,
                    seasonNumber = seasonNum,
                    todayIso = todayIso,
                    watched = true,
                    progress = 1.0f,
                    lastWatchedAtMs = now,
                    updatedAtMs = now
                )
            } else {
                dao.updateSeasonWatchedState(
                    showMediaKey = showMediaKey,
                    seasonNumber = seasonNum,
                    watched = false,
                    progress = 0.0f,
                    lastWatchedAtMs = null,
                    updatedAtMs = now
                )
            }
            if (enqueueSync) {
                triggerBackgroundSync(
                    mediaKey = showMediaKey,
                    isShow = true,
                    season = seasonNum,
                    episode = -1,
                    watched = watched,
                    progress = if (watched) 1.0f else 0.0f,
                    tmdbId = showTmdbId,
                    traktId = traktId,
                    title = showTitle,
                    emberCardKey = emberCardKey
                )
            }
        }
        return dao.getShowEpisodes(showMediaKey)
    }

    /**
     * Upserts TMDB / Ember episode metadata (including Season 0 specials) while preserving any
     * existing progress, isWatched, and lastWatchedAtMs timestamps.
     */
    suspend fun syncShowEpisodesMetadata(
        showMediaKey: String,
        showTmdbId: Int,
        showImdbId: String = "",
        episodes: List<EpisodeMetadataSeed>,
        preWatchedKeys: Set<Pair<Int, Int>> = emptySet()
    ) {
        if (episodes.isEmpty()) return
        val existingMap = dao.getShowEpisodes(showMediaKey).associateBy { it.episodeKey }
        val now = nowProvider()
        val merged = episodes.map { seed ->
            val key = EpisodeWatchProgressEntity.buildKey(showMediaKey, seed.seasonNumber, seed.episodeNumber)
            val prev = existingMap[key]
            val markedFromSeed = (seed.seasonNumber to seed.episodeNumber) in preWatchedKeys
            val watched = (prev?.isWatched == true) || markedFromSeed
            val progress = when {
                prev != null -> if (watched) maxOf(prev.progress, 1.0f) else prev.progress
                markedFromSeed -> 1.0f
                else -> 0f
            }
            EpisodeWatchProgressEntity(
                episodeKey = key,
                showMediaKey = showMediaKey,
                showTmdbId = if (showTmdbId > 0) showTmdbId else prev?.showTmdbId ?: 0,
                showImdbId = showImdbId.ifBlank { prev?.showImdbId.orEmpty() },
                seasonNumber = seed.seasonNumber,
                episodeNumber = seed.episodeNumber,
                title = seed.title.ifBlank { prev?.title ?: "Episode ${seed.episodeNumber}" },
                overview = seed.overview.ifBlank { prev?.overview.orEmpty() },
                airDate = seed.airDate?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: prev?.airDate,
                isAvailable = seed.isAvailable,
                runtimeMinutes = if (seed.runtimeMinutes > 0) seed.runtimeMinutes else prev?.runtimeMinutes ?: 0,
                stillUrl = seed.stillUrl ?: prev?.stillUrl,
                voteAverage = if (seed.voteAverage > 0.0) seed.voteAverage else prev?.voteAverage ?: 0.0,
                progress = progress,
                isWatched = watched,
                lastWatchedAtMs = prev?.lastWatchedAtMs ?: if (markedFromSeed) now else null,
                updatedAtMs = prev?.updatedAtMs ?: now,
                isSeasonPremiere = seed.isSeasonPremiere || (prev?.isSeasonPremiere == true),
                isSeriesPremiere = seed.isSeriesPremiere || (prev?.isSeriesPremiere == true),
                isSeasonFinale = seed.isSeasonFinale || (prev?.isSeasonFinale == true),
                isSeriesFinale = seed.isSeriesFinale || (prev?.isSeriesFinale == true)
            )
        }
        dao.upsertEpisodes(merged)
    }

    /**
     * Deterministic conflict resolution for remote movie progress:
     * compares lastWatchedAtMs first, prefers isWatched=true on ties/clock skew (unless an explicit
     * newer unwatchedAtMs tombstone exists), and retains higher progressPct within the same session.
     */
    suspend fun reconcileRemoteMovieProgress(remote: MovieWatchProgressEntity): Boolean {
        val local = dao.getMovieProgress(remote.mediaKey)
        if (local == null) {
            dao.upsertMovieProgress(remote)
            return true
        }
        val resolved = CanonicalSyncEngine.resolveProgressConflict(
            local = ProgressSyncState(
                canonicalKey = local.mediaKey,
                tmdbId = local.tmdbId,
                mediaType = "MOVIE",
                progressPct = kotlin.math.round(local.progress * 100f).toInt().coerceIn(0, 100),
                isWatched = local.isWatched,
                lastWatchedAtMs = local.lastWatchedAtMs,
                unwatchedAtMs = local.unwatchedAtMs,
                updatedAtMs = local.updatedAtMs
            ),
            remote = ProgressSyncState(
                canonicalKey = remote.mediaKey,
                tmdbId = remote.tmdbId,
                mediaType = "MOVIE",
                progressPct = kotlin.math.round(remote.progress * 100f).toInt().coerceIn(0, 100),
                isWatched = remote.isWatched,
                lastWatchedAtMs = remote.lastWatchedAtMs,
                unwatchedAtMs = remote.unwatchedAtMs,
                updatedAtMs = remote.updatedAtMs
            )
        )
        val merged = local.copy(
            tmdbId = if (remote.tmdbId > 0) remote.tmdbId else local.tmdbId,
            traktId = if (remote.traktId > 0) remote.traktId else local.traktId,
            imdbId = remote.imdbId.ifBlank { local.imdbId },
            title = remote.title.ifBlank { local.title },
            progress = (resolved.progressPct / 100.0).toFloat().coerceIn(0f, 1f),
            isWatched = resolved.isWatched,
            lastWatchedAtMs = resolved.lastWatchedAtMs,
            unwatchedAtMs = resolved.unwatchedAtMs,
            updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs, resolved.updatedAtMs)
        )
        val changed = merged.isWatched != local.isWatched ||
            kotlin.math.abs(merged.progress - local.progress) > 0.001f ||
            merged.lastWatchedAtMs != local.lastWatchedAtMs ||
            merged.unwatchedAtMs != local.unwatchedAtMs
        if (changed) {
            dao.upsertMovieProgress(merged)
        }
        return changed
    }

    /**
     * Deterministic conflict resolution for remote episode progress using
     * [CanonicalSyncEngine.resolveProgressConflict].
     */
    suspend fun reconcileRemoteEpisodeProgress(remote: EpisodeWatchProgressEntity): Boolean {
        val local = dao.getEpisode(remote.episodeKey)
        if (local == null) {
            dao.upsertEpisode(remote)
            return true
        }
        val resolved = CanonicalSyncEngine.resolveProgressConflict(
            local = ProgressSyncState(
                canonicalKey = local.episodeKey,
                tmdbId = local.showTmdbId,
                mediaType = "SHOW",
                season = local.seasonNumber,
                episode = local.episodeNumber,
                progressPct = kotlin.math.round(local.progress * 100f).toInt().coerceIn(0, 100),
                isWatched = local.isWatched,
                lastWatchedAtMs = local.lastWatchedAtMs,
                unwatchedAtMs = local.unwatchedAtMs,
                updatedAtMs = local.updatedAtMs
            ),
            remote = ProgressSyncState(
                canonicalKey = remote.episodeKey,
                tmdbId = remote.showTmdbId,
                mediaType = "SHOW",
                season = remote.seasonNumber,
                episode = remote.episodeNumber,
                progressPct = kotlin.math.round(remote.progress * 100f).toInt().coerceIn(0, 100),
                isWatched = remote.isWatched,
                lastWatchedAtMs = remote.lastWatchedAtMs,
                unwatchedAtMs = remote.unwatchedAtMs,
                updatedAtMs = remote.updatedAtMs
            )
        )
        val merged = local.copy(
            title = remote.title.ifBlank { local.title },
            overview = remote.overview.ifBlank { local.overview },
            airDate = remote.airDate ?: local.airDate,
            stillUrl = remote.stillUrl ?: local.stillUrl,
            runtimeMinutes = if (remote.runtimeMinutes > 0) remote.runtimeMinutes else local.runtimeMinutes,
            voteAverage = if (remote.voteAverage > 0.0) remote.voteAverage else local.voteAverage,
            progress = (resolved.progressPct / 100.0).toFloat().coerceIn(0f, 1f),
            isWatched = resolved.isWatched,
            lastWatchedAtMs = resolved.lastWatchedAtMs,
            unwatchedAtMs = resolved.unwatchedAtMs,
            updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs, resolved.updatedAtMs)
        )
        val changed = merged.isWatched != local.isWatched ||
            kotlin.math.abs(merged.progress - local.progress) > 0.001f ||
            merged.lastWatchedAtMs != local.lastWatchedAtMs ||
            merged.unwatchedAtMs != local.unwatchedAtMs
        if (changed) {
            dao.upsertEpisode(merged)
        }
        return changed
    }

    /**
     * Deterministically resolves the next unwatched available episode strictly AFTER
     * `(currentSeason, currentEpisode)` sorted by `(seasonNumber ASC, episodeNumber ASC)`.
     * Handles season boundaries cleanly (e.g. S01E08 -> S02E01) and never regresses to an
     * earlier episode or `history.first()`.
     */
    fun resolveNextEpisode(
        episodes: List<EpisodeWatchProgressEntity>,
        currentSeason: Int? = null,
        currentEpisode: Int? = null,
        todayIso: String = todayIsoProvider()
    ): EpisodeWatchProgressEntity? {
        val sorted = episodes
            .filter { it.seasonNumber > 0 && it.episodeNumber > 0 }
            .sortedWith(compareBy<EpisodeWatchProgressEntity> { it.seasonNumber }.thenBy { it.episodeNumber })
        if (sorted.isEmpty()) return null

        val availableUnwatched = sorted.filter { ep ->
            !ep.isWatched && isAiredAndAvailable(ep.airDate, ep.isAvailable, todayIso)
        }
        if (availableUnwatched.isEmpty()) return null

        val anchor: Pair<Int, Int>? = when {
            currentSeason != null && currentEpisode != null && currentSeason > 0 && currentEpisode > 0 ->
                currentSeason to currentEpisode
            else -> sorted
                .filter { it.isWatched }
                .maxWithOrNull(compareBy<EpisodeWatchProgressEntity> { it.seasonNumber }.thenBy { it.episodeNumber })
                ?.let { it.seasonNumber to it.episodeNumber }
        }

        if (anchor != null) {
            val (anchorS, anchorE) = anchor
            return availableUnwatched.firstOrNull { ep ->
                ep.seasonNumber > anchorS || (ep.seasonNumber == anchorS && ep.episodeNumber > anchorE)
            }
        }

        return availableUnwatched.firstOrNull()
    }

    fun observeMovieWatchSummary(mediaKey: String, fallbackReleaseDate: String? = null): Flow<WatchProgressSummary> =
        dao.observeMovieProgress(mediaKey).map { entity ->
            computeMovieSummary(mediaKey, entity, fallbackReleaseDate)
        }

    fun observeShowWatchSummary(
        showMediaKey: String,
        fallbackFirstAirDate: String? = null
    ): Flow<WatchProgressSummary> =
        dao.observeShowEpisodes(showMediaKey).map { episodes ->
            computeShowSummary(
                showMediaKey = showMediaKey,
                episodes = episodes,
                todayIso = todayIsoProvider(),
                fallbackFirstAirDate = fallbackFirstAirDate
            )
        }

    suspend fun getShowWatchSummary(
        showMediaKey: String,
        fallbackFirstAirDate: String? = null
    ): WatchProgressSummary = computeShowSummary(
        showMediaKey = showMediaKey,
        episodes = dao.getShowEpisodes(showMediaKey),
        todayIso = todayIsoProvider(),
        fallbackFirstAirDate = fallbackFirstAirDate
    )

    suspend fun getMovieWatchSummary(
        mediaKey: String,
        fallbackReleaseDate: String? = null
    ): WatchProgressSummary = computeMovieSummary(
        mediaKey = mediaKey,
        entity = dao.getMovieProgress(mediaKey),
        fallbackReleaseDate = fallbackReleaseDate
    )

    suspend fun getEpisode(
        showMediaKey: String,
        seasonNumber: Int,
        episodeNumber: Int
    ): EpisodeWatchProgressEntity? =
        dao.getEpisode(EpisodeWatchProgressEntity.buildKey(showMediaKey, seasonNumber, episodeNumber))

    fun observeShowEpisodes(showMediaKey: String): Flow<List<EpisodeWatchProgressEntity>> =
        dao.observeShowEpisodes(showMediaKey)

    fun observeUnwatchedAiredCount(showMediaKey: String): Flow<Int> =
        dao.observeUnwatchedAiredCount(showMediaKey, todayIsoProvider())

    fun observeAllUnwatchedAiredCounts(): Flow<Map<String, Int>> =
        dao.observeAllUnwatchedAiredCounts(todayIsoProvider()).map { rows ->
            rows.associate { it.showMediaKey to it.unwatchedCount }
        }

    fun observeAllMovieProgress(): Flow<Map<String, MovieWatchProgressEntity>> =
        dao.observeAllMovieProgress().map { list -> list.associateBy { it.mediaKey } }

    fun computeMovieSummary(
        mediaKey: String,
        entity: MovieWatchProgressEntity?,
        fallbackReleaseDate: String? = null
    ): WatchProgressSummary {
        val rawFraction = when {
            entity == null -> 0f
            entity.isWatched -> 1f
            else -> entity.progress.coerceIn(0f, 1f)
        }
        val pct = (rawFraction * 100f).roundToInt().coerceIn(0, 100)
        val releaseRaw = entity?.releaseDate?.takeIf { it.isNotBlank() } ?: fallbackReleaseDate
        return WatchProgressSummary(
            mediaKey = mediaKey,
            isShow = false,
            percentComplete = pct,
            progressFraction = rawFraction,
            watchedCount = if (entity?.isWatched == true) 1 else 0,
            totalAiredCount = 1,
            unwatchedAiredCount = if (entity?.isWatched == true) 0 else 1,
            currentEpisode = "",
            originalAirDate = formatIsoAirDate(releaseRaw),
            lastWatchedDate = formatEpochDate(entity?.lastWatchedAtMs),
            lastWatchedAtMs = entity?.lastWatchedAtMs,
            isWatched = entity?.isWatched == true,
            isCaughtUp = entity?.isWatched == true
        )
    }

    /**
     * Computes Nabo-style show summary from persisted episodes (including Season 0 specials):
     * - percentComplete = watched aired/available ÷ total aired/available
     * - currentEpisode = next unwatched aired episode formatted as S01E04, or last watched if caught up
     * - originalAirDate = earliest known episode airDate or fallback first air date
     * - lastWatchedDate = formatted most recent watch timestamp
     */
    fun computeShowSummary(
        showMediaKey: String,
        episodes: List<EpisodeWatchProgressEntity>,
        todayIso: String = todayIsoProvider(),
        fallbackFirstAirDate: String? = null
    ): WatchProgressSummary {
        val ordered = episodes.sortedWith(compareBy<EpisodeWatchProgressEntity> { it.seasonNumber }.thenBy { it.episodeNumber })
        val airedAvailableAll = ordered.filter { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
        val mainAired = airedAvailableAll.filter { it.seasonNumber >= 1 }
        val airedAvailable = mainAired.ifEmpty { airedAvailableAll }
        val watchedAired = airedAvailable.filter { it.isWatched }
        val unwatchedAired = airedAvailable.filter { !it.isWatched }

        val totalAired = airedAvailable.size
        val watchedCount = watchedAired.size
        val unwatchedCount = unwatchedAired.size
        val fraction = if (totalAired > 0) (watchedCount.toFloat() / totalAired.toFloat()).coerceIn(0f, 1f) else 0f
        val percentComplete = (fraction * 100f).roundToInt().coerceIn(0, 100)

        // Resolve next unwatched aired episode strictly after highest watched (season, episode)
        val nextUnwatched = resolveNextEpisode(episodes = episodes, todayIso = todayIso)
            ?: if (watchedAired.isEmpty()) unwatchedAired.firstOrNull() else null
        val lastWatchedEp = airedAvailable
            .filter { it.isWatched }
            .maxWithOrNull(
                compareBy<EpisodeWatchProgressEntity> { it.lastWatchedAtMs ?: 0L }
                    .thenBy { it.seasonNumber }
                    .thenBy { it.episodeNumber }
            )
            ?: ordered
                .filter { it.isWatched }
                .maxWithOrNull(
                    compareBy<EpisodeWatchProgressEntity> { it.lastWatchedAtMs ?: 0L }
                        .thenBy { it.seasonNumber }
                        .thenBy { it.episodeNumber }
                )

        val focusEp = nextUnwatched ?: lastWatchedEp
        val currentEpCode = focusEp?.let { formatEpisodeCode(it.seasonNumber, it.episodeNumber) }.orEmpty()
        val latestWatchMs = ordered
            .filter { it.isWatched }
            .mapNotNull { it.lastWatchedAtMs }
            .maxOrNull()
            ?: ordered.mapNotNull { it.lastWatchedAtMs }.maxOrNull()
        val earliestMainAirDate = ordered
            .filter { it.seasonNumber >= 1 }
            .mapNotNull { normalizeValidIsoDate(it.airDate) }
            .minOrNull()
        val earliestAnyAirDate = ordered
            .mapNotNull { normalizeValidIsoDate(it.airDate) }
            .minOrNull()
        val earliestAirDate = earliestMainAirDate ?: earliestAnyAirDate ?: fallbackFirstAirDate

        return WatchProgressSummary(
            mediaKey = showMediaKey,
            isShow = true,
            percentComplete = percentComplete,
            progressFraction = fraction,
            watchedCount = watchedCount,
            totalAiredCount = totalAired,
            unwatchedAiredCount = unwatchedCount,
            currentEpisode = currentEpCode,
            currentSeasonNumber = focusEp?.seasonNumber ?: 0,
            currentEpisodeNumber = focusEp?.episodeNumber ?: 0,
            originalAirDate = formatIsoAirDate(earliestAirDate),
            lastWatchedDate = formatEpochDate(latestWatchMs),
            lastWatchedAtMs = latestWatchMs,
            isWatched = totalAired > 0 && unwatchedCount == 0,
            isCaughtUp = totalAired > 0 && unwatchedCount == 0
        )
    }

    suspend fun getSeasonWatchSummary(
        showMediaKey: String,
        seasonNumber: Int,
        fallbackSeasonAirDate: String? = null
    ): SeasonWatchProgressSummary = computeSeasonSummary(
        showMediaKey = showMediaKey,
        seasonNumber = seasonNumber,
        episodes = dao.getSeasonEpisodes(showMediaKey, seasonNumber),
        todayIso = todayIsoProvider(),
        fallbackSeasonAirDate = fallbackSeasonAirDate
    )

    fun observeSeasonWatchSummary(
        showMediaKey: String,
        seasonNumber: Int,
        fallbackSeasonAirDate: String? = null
    ): Flow<SeasonWatchProgressSummary> =
        dao.observeShowEpisodes(showMediaKey).map { allEpisodes ->
            computeSeasonSummary(
                showMediaKey = showMediaKey,
                seasonNumber = seasonNumber,
                episodes = allEpisodes.filter { it.seasonNumber == seasonNumber },
                todayIso = todayIsoProvider(),
                fallbackSeasonAirDate = fallbackSeasonAirDate
            )
        }

    /**
     * Computes season-level progress metrics strictly excluding unaired/future/null-airDate episodes
     * from total episode count and completion percentage.
     */
    fun computeSeasonSummary(
        showMediaKey: String,
        seasonNumber: Int,
        episodes: List<EpisodeWatchProgressEntity>,
        todayIso: String = todayIsoProvider(),
        fallbackSeasonAirDate: String? = null
    ): SeasonWatchProgressSummary {
        val seasonOrdered = episodes
            .filter { it.seasonNumber == seasonNumber }
            .sortedBy { it.episodeNumber }
        val airedAvailable = seasonOrdered.filter { isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
        val watchedAired = airedAvailable.filter { it.isWatched }
        val unwatchedAired = airedAvailable.filter { !it.isWatched }

        val totalAired = airedAvailable.size
        val watchedCount = watchedAired.size
        val unwatchedCount = unwatchedAired.size
        val fraction = if (totalAired > 0) (watchedCount.toFloat() / totalAired.toFloat()).coerceIn(0f, 1f) else 0f
        val percentComplete = (fraction * 100f).roundToInt().coerceIn(0, 100)

        val focusEp = unwatchedAired.firstOrNull()
            ?: watchedAired.maxWithOrNull(
                compareBy<EpisodeWatchProgressEntity> { it.lastWatchedAtMs ?: 0L }
                    .thenBy { it.episodeNumber }
            )
        val latestWatchMs = watchedAired.mapNotNull { it.lastWatchedAtMs }.maxOrNull()
        val earliestAirDate = seasonOrdered
            .mapNotNull { normalizeValidIsoDate(it.airDate) }
            .minOrNull()
            ?: fallbackSeasonAirDate

        return SeasonWatchProgressSummary(
            showMediaKey = showMediaKey,
            seasonNumber = seasonNumber,
            percentComplete = percentComplete,
            progressFraction = fraction,
            watchedCount = watchedCount,
            totalAiredCount = totalAired,
            unwatchedAiredCount = unwatchedCount,
            currentEpisode = focusEp?.let { formatEpisodeCode(it.seasonNumber, it.episodeNumber) }.orEmpty(),
            originalAirDate = formatIsoAirDate(earliestAirDate),
            lastWatchedDate = formatEpochDate(latestWatchMs),
            isWatched = totalAired > 0 && unwatchedCount == 0,
            isCaughtUp = totalAired > 0 && unwatchedCount == 0
        )
    }
}
