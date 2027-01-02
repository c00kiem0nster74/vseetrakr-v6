package com.example.data.repository

import com.example.ember.EmberCard
import java.util.Locale

/**
 * Replicates Watch on vSeeBox's "CAM" handheld-recording detection across quality labels,
 * release tags, and catalog metadata without false positives on ordinary movie/show titles
 * (e.g., "Camera", "Camp", "Camille").
 */
object CamVideoDetector {
    /** TMDB /movie/{id}/release_dates `type` codes. */
    const val TMDB_RELEASE_PREMIERE = 1
    const val TMDB_RELEASE_THEATRICAL_LIMITED = 2
    const val TMDB_RELEASE_THEATRICAL = 3
    const val TMDB_RELEASE_DIGITAL = 4
    const val TMDB_RELEASE_PHYSICAL = 5
    const val TMDB_RELEASE_TV = 6

    private val CAM_QUALITY_TOKENS = setOf(
        "CAM", "CAMRIP", "CAM-RIP", "HDCAM", "HD-CAM", "HQCAM", "HQ-CAM",
        "TS", "HDTS", "HD-TS", "TELESYNC", "TELECINE", "TC", "HDTC",
        "SCREENER", "SCR", "DVDSCR", "WORKPRINT", "WP", "R5", "BOOTLEG"
    )

    private val CAM_QUALITY_REGEX = Regex(
        """(?i)(?:^|[\s\-_/\[\(•|])(hd[\s\-_]?cam|hq[\s\-_]?cam|cam[\s\-_]?rip|cam|hd[\s\-_]?ts|telesync|telecine|dvdscr|screener|workprint|bootleg)(?:$|[\s\-_/\]\)•|])"""
    )

    private val CAM_TITLE_TAG_REGEX = Regex(
        """(?i)(?:[\(\[\{]\s*(?:hd[\s\-_]?cam|hq[\s\-_]?cam|cam[\s\-_]?rip|cam|hd[\s\-_]?ts|ts|telesync|telecine|screener|bootleg)(?:\s+(?:rip|release|version|copy|v\d+))?\s*[\)\]\}]|(?:^|[\s\-_.\(\[\{])(?:hdcam|hd-cam|hqcam|hq-cam|camrip|cam-rip|telesync|telecine|hdts|dvdscr)(?:$|[\s\-_.\)\]\}])|\s-\s*(?:cam|hdcam|ts)\s*$)"""
    )

    fun isCamQuality(raw: String?): Boolean {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isBlank()) return false
        val upper = cleaned.uppercase(Locale.US)
        if (upper in CAM_QUALITY_TOKENS) return true
        return CAM_QUALITY_REGEX.containsMatchIn(cleaned)
    }

    fun isCamTitleTag(title: String?): Boolean {
        val cleaned = title?.trim().orEmpty()
        if (cleaned.isBlank()) return false
        return CAM_TITLE_TAG_REGEX.containsMatchIn(cleaned)
    }

    /**
     * Evaluates TMDB `/movie/{id}/release_dates` release type codes & notes:
     * - Returns true if any release note explicitly contains a CAM/TS/Screener tag.
     * - Returns true if [releaseTypes] only contain Premiere/Theatrical releases (1, 2, 3) with NO
     *   Digital (4), Physical (5), or TV (6) release available yet (the theatrical-only CAM window).
     */
    fun isCamTmdbRelease(
        releaseTypes: Collection<Int>,
        releaseNotes: Collection<String> = emptyList()
    ): Boolean {
        if (releaseNotes.any { isCamQuality(it) || isCamTitleTag(it) }) return true
        val validTypes = releaseTypes.filter { it in TMDB_RELEASE_PREMIERE..TMDB_RELEASE_TV }
        if (validTypes.isEmpty()) return false
        val hasTheatricalOrPremiere = validTypes.any {
            it == TMDB_RELEASE_PREMIERE ||
                it == TMDB_RELEASE_THEATRICAL_LIMITED ||
                it == TMDB_RELEASE_THEATRICAL
        }
        val hasHomeRelease = validTypes.any {
            it == TMDB_RELEASE_DIGITAL ||
                it == TMDB_RELEASE_PHYSICAL ||
                it == TMDB_RELEASE_TV
        }
        return hasTheatricalOrPremiere && !hasHomeRelease
    }

    fun isCam(
        quality: String? = null,
        qualityBadges: Collection<String> = emptyList(),
        title: String? = null,
        explicitCamFlag: Boolean = false,
        tmdbReleaseTypes: Collection<Int> = emptyList(),
        tmdbReleaseNotes: Collection<String> = emptyList()
    ): Boolean {
        if (explicitCamFlag) return true
        if (isCamQuality(quality)) return true
        if (qualityBadges.any { isCamQuality(it) }) return true
        if (isCamTitleTag(title)) return true
        if (isCamTmdbRelease(tmdbReleaseTypes, tmdbReleaseNotes)) return true
        return false
    }

    /**
     * Unified repository filter predicate: returns true if an item with [isCam] should be kept
     * under the active [hideCamVideos] preference.
     */
    fun shouldInclude(isCam: Boolean, hideCamVideos: Boolean): Boolean =
        !hideCamVideos || !isCam

    fun camFilterPredicate(hideCamVideos: Boolean): (Boolean) -> Boolean = { isCam ->
        shouldInclude(isCam = isCam, hideCamVideos = hideCamVideos)
    }

    fun <T> filterItems(
        items: List<T>,
        hideCamVideos: Boolean,
        isCamSelector: (T) -> Boolean
    ): List<T> = if (!hideCamVideos) items else items.filterNot(isCamSelector)
}

/**
 * Season & series premiere/finale milestone flags for TV episodes.
 */
data class EpisodeMilestoneFlags(
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false
) {
    val primaryLabel: String?
        get() = when {
            isSeriesPremiere -> "SERIES PREMIERE"
            isSeriesFinale -> "SERIES FINALE"
            isSeasonPremiere -> "SEASON PREMIERE"
            isSeasonFinale -> "SEASON FINALE"
            else -> null
        }
}

object EpisodeMilestoneTagger {
    private val ENDED_STATUSES = setOf("ended", "canceled", "cancelled")

    fun isEndedStatus(showStatus: String?): Boolean =
        showStatus?.trim()?.lowercase(Locale.US) in ENDED_STATUSES

    /**
     * Resolves a concise hero status badge ("CANCELED" or "ENDED") when a TV show's status
     * indicates it has ended or been canceled, or null for returning/in-production/unknown shows.
     */
    fun resolveShowEndedOrCanceledBadge(showStatus: String?): String? {
        val normalized = showStatus?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isBlank()) return null
        return when {
            normalized.contains("cancel") -> "CANCELED"
            normalized == "ended" -> "ENDED"
            else -> null
        }
    }

    fun computeFlags(
        seasonNumber: Int,
        episodeNumber: Int,
        totalEpisodesInSeason: Int,
        showStatus: String? = null,
        lastMainSeasonNumber: Int = 0
    ): EpisodeMilestoneFlags {
        if (seasonNumber <= 0 || episodeNumber <= 0) {
            return EpisodeMilestoneFlags()
        }
        val isSeriesPremiere = seasonNumber == 1 && episodeNumber == 1
        val isSeasonPremiere = episodeNumber == 1
        val isSeasonFinale = totalEpisodesInSeason > 0 && episodeNumber == totalEpisodesInSeason
        val isSeriesFinale = isSeasonFinale &&
            isEndedStatus(showStatus) &&
            lastMainSeasonNumber > 0 &&
            seasonNumber == lastMainSeasonNumber
        return EpisodeMilestoneFlags(
            isSeasonPremiere = isSeasonPremiere,
            isSeriesPremiere = isSeriesPremiere,
            isSeasonFinale = isSeasonFinale,
            isSeriesFinale = isSeriesFinale
        )
    }
}

/**
 * Formats returning TV show status labels for hero bars:
 * - Returns null for Ended / Canceled shows (handled separately by [EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge]).
 * - When a returning show has an upcoming future expected return ISO date (e.g. `next_episode_to_air.air_date`
 *   or future season `air_date`), returns `"Returns MMM d, yyyy"`.
 * - When no expected return date is available, returns `"Returning"`.
 */
object ShowStatusFormatter {
    fun isEndedOrCanceled(showStatus: String?): Boolean =
        EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge(showStatus) != null

    fun isReturningShow(showStatus: String?): Boolean {
        val normalized = showStatus?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isBlank()) return false
        if (isEndedOrCanceled(normalized)) return false
        return normalized.contains("returning") ||
            normalized.contains("in production") ||
            normalized.contains("planned") ||
            normalized.contains("continuing") ||
            normalized.contains("pilot")
    }

    fun formatIsoDateShort(rawIso: String?): String {
        val clean = rawIso?.trim()?.take(10).orEmpty()
        if (clean.length != 10) return ""
        return runCatching {
            val parsed = java.time.LocalDate.parse(clean)
            parsed.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
        }.getOrDefault("")
    }

    fun resolveReturningStatusLabel(
        showStatus: String?,
        expectedReturnDateIso: String? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): String? {
        if (isEndedOrCanceled(showStatus)) return null
        val cleanReturnIso = expectedReturnDateIso?.trim()?.take(10).orEmpty()
        val hasValidFutureReturnDate = cleanReturnIso.length == 10 &&
            cleanReturnIso >= todayIso.take(10) &&
            formatIsoDateShort(cleanReturnIso).isNotBlank()
        if (!isReturningShow(showStatus) && !hasValidFutureReturnDate) return null
        return if (hasValidFutureReturnDate) {
            "Returns ${formatIsoDateShort(cleanReturnIso)}"
        } else {
            "Returning"
        }
    }

    /**
     * Counts strictly aired regular seasons (`seasonNumber > 0`, `episodeCount > 0`, and
     * `airDate <= todayIso`). Excludes Season 0 (Specials) and unaired/future seasons.
     */
    fun countAiredSeasons(
        seasons: List<com.example.data.remote.TmdbSeasonBriefDto>,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): Int {
        val cleanToday = todayIso.trim().take(10)
        return seasons.count { season ->
            val airIso = season.airDate?.trim()?.take(10).orEmpty()
            season.seasonNumber > 0 &&
                season.episodeCount > 0 &&
                airIso.length == 10 &&
                airIso <= cleanToday
        }
    }

    /**
     * Formats an aired seasons count as `"1 SEASON"` or `"N SEASONS"`, or null when `<= 0`.
     */
    fun formatAiredSeasonsLabel(airedSeasonsCount: Int): String? = when {
        airedSeasonsCount <= 0 -> null
        airedSeasonsCount == 1 -> "1 SEASON"
        else -> "$airedSeasonsCount SEASONS"
    }

    /**
     * Resolves a concise uppercase movie release status chip label (`RELEASED`, `UPCOMING`,
     * `IN PRODUCTION`, `POST PRODUCTION`, `CANCELED`) from TMDB status and/or release date.
     */
    fun resolveMovieReleaseStatusBadge(
        movieStatus: String?,
        releaseDateIso: String? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): String {
        val normalized = movieStatus?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isNotBlank()) {
            return when {
                normalized.contains("cancel") -> "CANCELED"
                normalized.contains("post production") -> "POST PROD"
                normalized.contains("in production") -> "IN PROD"
                normalized.contains("planned") || normalized.contains("rumored") -> "UPCOMING"
                normalized.contains("released") || normalized.contains("streaming") -> "RELEASED"
                else -> normalized.uppercase(Locale.US)
            }
        }
        val cleanDate = releaseDateIso?.trim()?.take(10).orEmpty()
        val cleanToday = todayIso.trim().take(10)
        return when {
            cleanDate.length == 10 && cleanDate > cleanToday -> "UPCOMING"
            cleanDate.length == 10 -> "RELEASED"
            else -> ""
        }
    }
}

/**
 * Date-aware Seasonal Picks holiday windows plus year-round browsing metadata.
 * - Easter: Mar 1 – May 1
 * - USA Patriotic: May 30 – Jul 15
 * - Halloween / Horror: Sep 15 – Nov 3
 * - Christmas: Nov 5 – Jan 15 (spans year boundary)
 */
data class SeasonalKeywordResolution(
    val holiday: SeasonalHoliday,
    val seasonKey: String,
    val narrowKeywords: String,
    val broadKeywords: String,
    val fallbackGenres: String,
    val tvFallbackGenres: String = fallbackGenres,
    val searchQueries: List<String> = emptyList()
)

enum class SeasonalHoliday(
    val key: String,
    val displayName: String,
    val windowLabel: String,
    val tmdbKeywords: String,
    val broadTmdbKeywords: String,
    val tmdbGenres: String,
    val tvTmdbGenres: String,
    val searchQueries: List<String>
) {
    EASTER(
        key = "easter",
        displayName = "Easter & Spring Picks",
        windowLabel = "Mar 1 – May 1",
        tmdbKeywords = "10085|156866", // easter, spring
        broadTmdbKeywords = "10085|156866|9921|18035|179431", // easter, spring, bunny, family renewal
        tmdbGenres = "10751|16|35", // Family OR Animation OR Comedy
        tvTmdbGenres = "10751|16|35|10762", // Family OR Animation OR Comedy OR Kids
        searchQueries = listOf("Easter", "Spring", "Rabbit")
    ),
    USA_PATRIOTIC(
        key = "usa_patriotic",
        displayName = "USA Patriotic Picks",
        windowLabel = "May 30 – Jul 15",
        tmdbKeywords = "210024|6075|1812", // independence day, patriotism, american history
        broadTmdbKeywords = "210024|6075|1812|1956|33457|10683", // adds military, summer classics
        tmdbGenres = "10752|36|28", // War OR History OR Action
        tvTmdbGenres = "10768|10759|18", // War & Politics OR Action & Adventure OR Drama
        searchQueries = listOf("Independence Day", "Patriot", "American")
    ),
    HALLOWEEN_HORROR(
        key = "halloween_horror",
        displayName = "Halloween & Horror",
        windowLabel = "Sep 15 – Nov 3",
        tmdbKeywords = "3335|162846", // halloween, autumn/ghost
        broadTmdbKeywords = "3335|162846|12339|6152|224636|9826", // ghost, slasher, supernatural, witch
        tmdbGenres = "27|53|9648", // Horror OR Thriller OR Mystery
        tvTmdbGenres = "9648|10765|18", // Mystery OR Sci-Fi & Fantasy OR Drama
        searchQueries = listOf("Halloween", "Haunted", "Ghost")
    ),
    CHRISTMAS(
        key = "christmas",
        displayName = "Christmas & Holiday",
        windowLabel = "Nov 5 – Jan 15",
        tmdbKeywords = "207317|65|189966", // christmas, holiday, christmas movie/special
        broadTmdbKeywords = "207317|65|189966|1991|1442|293198|10163", // adds santa claus, winter, holiday season
        tmdbGenres = "10751|10749|35", // Family OR Romance OR Comedy
        tvTmdbGenres = "10751|35|16", // Family OR Comedy OR Animation
        searchQueries = listOf("Christmas", "Holiday", "Santa")
    );

    fun isActiveOn(month: Int, dayOfMonth: Int): Boolean {
        val md = month * 100 + dayOfMonth
        return when (this) {
            EASTER -> md in 301..501
            USA_PATRIOTIC -> md in 530..715
            HALLOWEEN_HORROR -> md in 915..1103
            CHRISTMAS -> md >= 1105 || md <= 115
        }
    }

    companion object {
        fun activeForDate(month: Int, dayOfMonth: Int): SeasonalHoliday? =
            entries.firstOrNull { it.isActiveOn(month, dayOfMonth) }

        fun activeForIsoDate(isoDate: String): SeasonalHoliday? {
            val parts = isoDate.trim().take(10).split("-")
            if (parts.size != 3) return null
            val month = parts[1].toIntOrNull() ?: return null
            val day = parts[2].toIntOrNull() ?: return null
            return activeForDate(month, day)
        }

        /**
         * Returns the active holiday window when inside one, or the nearest upcoming seasonal
         * theme so the Seasonal Picks rail always has relevant content year-round.
         */
        fun nearestForIsoDate(isoDate: String): SeasonalHoliday {
            activeForIsoDate(isoDate)?.let { return it }
            val parts = isoDate.trim().take(10).split("-")
            val month = parts.getOrNull(1)?.toIntOrNull() ?: return CHRISTMAS
            val day = parts.getOrNull(2)?.toIntOrNull() ?: return CHRISTMAS
            val md = month * 100 + day
            return when {
                md < 301 -> EASTER
                md < 530 -> USA_PATRIOTIC
                md < 915 -> HALLOWEEN_HORROR
                else -> CHRISTMAS
            }
        }

        /**
         * Automatically resolves the current Nabo seasonal holiday window for [isoDate]:
         * returns the active holiday when today falls inside one of the 4 Nabo windows
         * (Easter Mar 1–May 1, USA Patriotic May 30–Jul 15, Halloween/Horror Sep 15–Nov 3,
         * Christmas Nov 5–Jan 15), or automatically selects the next upcoming season otherwise.
         */
        fun currentForIsoDate(isoDate: String = WatchProgressRepository.todayIsoDate()): SeasonalHoliday =
            activeForIsoDate(isoDate) ?: nearestForIsoDate(isoDate)

        /**
         * Resolves the active seasonal holiday, deterministic season key (grouping Nov–Jan
         * Christmas into one season), focused narrow keywords, broader fallback keywords,
         * movie/TV OR-genres, and seasonal search fallback queries.
         */
        fun resolveKeywordsForIsoDate(
            isoDate: String = WatchProgressRepository.todayIsoDate()
        ): SeasonalKeywordResolution {
            val holiday = currentForIsoDate(isoDate)
            val parts = isoDate.trim().take(10).split("-")
            val parsedYear = parts.getOrNull(0)?.toIntOrNull() ?: java.time.LocalDate.now().year
            val parsedMonth = parts.getOrNull(1)?.toIntOrNull() ?: java.time.LocalDate.now().monthValue
            val seasonYear = if (holiday == CHRISTMAS && parsedMonth == 1) parsedYear - 1 else parsedYear
            return SeasonalKeywordResolution(
                holiday = holiday,
                seasonKey = "${holiday.key}_$seasonYear",
                narrowKeywords = holiday.tmdbKeywords,
                broadKeywords = holiday.broadTmdbKeywords,
                fallbackGenres = holiday.tmdbGenres,
                tvFallbackGenres = holiday.tvTmdbGenres,
                searchQueries = holiday.searchQueries
            )
        }
    }
}

/**
 * Reusable TMDB curated-list language filter configuration.
 *
 * Defaults to [Mode.ORIGINAL_ENGLISH] (`with_original_language=en`) across all curated
 * TMDB v3 endpoints, while keeping a clean seam for a future English-dubbed filter mode
 * ([Mode.ENGLISH_OR_DUBBED]) without refactoring endpoint signatures.
 */
object TmdbLanguageFilter {
    const val ORIGINAL_LANGUAGE_ENGLISH = "en"

    enum class Mode {
        ORIGINAL_ENGLISH,
        ENGLISH_OR_DUBBED
    }

    @Volatile
    var activeMode: Mode = Mode.ORIGINAL_ENGLISH

    /**
     * Returns the TMDB v3 `with_original_language` query value for the requested [mode].
     * Returns `"en"` for [Mode.ORIGINAL_ENGLISH] and `null` when broadened for future
     * English-dubbed filtering.
     */
    fun withOriginalLanguageParam(mode: Mode = activeMode): String? = when (mode) {
        Mode.ORIGINAL_ENGLISH -> ORIGINAL_LANGUAGE_ENGLISH
        Mode.ENGLISH_OR_DUBBED -> null
    }

    /**
     * Client-side safety filter for TMDB endpoints that do not accept `with_original_language`
     * (such as `/movie/popular`, `/tv/popular`, `/movie/upcoming`, `/movie/now_playing`).
     */
    fun matchesOriginalLanguage(
        originalLanguage: String?,
        hasEnglishDubAudio: Boolean = false,
        mode: Mode = activeMode
    ): Boolean {
        val norm = originalLanguage?.trim()?.lowercase(java.util.Locale.US).orEmpty()
        if (norm.isBlank()) return true
        val isEnglishOriginal = norm == ORIGINAL_LANGUAGE_ENGLISH || norm.startsWith("en-")
        return when (mode) {
            Mode.ORIGINAL_ENGLISH -> isEnglishOriginal
            Mode.ENGLISH_OR_DUBBED -> isEnglishOriginal || hasEnglishDubAudio
        }
    }
}

/**
 * Canonical release/air date windows for TMDB v3 curated lists:
 * - Newly Available: `today - 60 days` .. `today`
 * - Coming Soon: `today` .. `today + 60 days`
 * - In Theatres Now: `today - 30 days` .. `today + 7 days`
 */
object CuratedDateWindowPolicy {
    const val NEWLY_AVAILABLE_LOOKBACK_DAYS = 60L
    const val COMING_SOON_LOOKAHEAD_DAYS = 60L
    const val IN_THEATRES_LOOKBACK_DAYS = 30L
    const val IN_THEATRES_LOOKAHEAD_DAYS = 7L

    data class IsoDateWindow(val startIso: String, val endIso: String) {
        fun contains(dateIso: String?): Boolean {
            val clean = dateIso?.trim()?.take(10).orEmpty()
            return clean.length == 10 && clean in startIso..endIso
        }
    }

    fun shiftIsoDays(baseIso: String, deltaDays: Long): String {
        val parsed = runCatching { java.time.LocalDate.parse(baseIso.trim().take(10)) }
            .getOrElse { java.time.LocalDate.now() }
        return parsed.plusDays(deltaDays).toString()
    }

    fun newlyAvailableWindow(todayIso: String = WatchProgressRepository.todayIsoDate()): IsoDateWindow =
        IsoDateWindow(
            startIso = shiftIsoDays(todayIso, -NEWLY_AVAILABLE_LOOKBACK_DAYS),
            endIso = todayIso.trim().take(10)
        )

    fun comingSoonWindow(todayIso: String = WatchProgressRepository.todayIsoDate()): IsoDateWindow =
        IsoDateWindow(
            startIso = todayIso.trim().take(10),
            endIso = shiftIsoDays(todayIso, COMING_SOON_LOOKAHEAD_DAYS)
        )

    fun inTheatresNowWindow(todayIso: String = WatchProgressRepository.todayIsoDate()): IsoDateWindow =
        IsoDateWindow(
            startIso = shiftIsoDays(todayIso, -IN_THEATRES_LOOKBACK_DAYS),
            endIso = shiftIsoDays(todayIso, IN_THEATRES_LOOKAHEAD_DAYS)
        )
}

/**
 * Curated Discover categories supported for TV Shows and Movies.
 * Any curated list mapping to both Movies and TV Shows uses a single unified name here;
 * the active [Shows | Movies] toggle is the sole source of truth for which endpoint is queried.
 */
enum class DiscoverCategory(val key: String, val label: String) {
    FULL_CATALOG("full_catalog", "Full Catalog"),
    RECOMMENDED_FOR_YOU("recommended_for_you", "Recommended"),
    NEWLY_AVAILABLE("newly_available", "Newly Available"),
    POPULAR("popular", "Popular Now"),
    TOP_RATED("top_rated", "Top Rated"),
    COMING_SOON("coming_soon", "Coming Soon"),
    IN_THEATRES_NOW("in_theatres_now", "In Theatres Now"),
    SEASONAL_PICKS("seasonal_picks", "Seasonal Picks"),
    HALLMARK("hallmark", "Hallmark");

    val isBuiltinCollection: Boolean
        get() = this == SEASONAL_PICKS || this == HALLMARK

    fun displayLabel(isShow: Boolean): String = when (this) {
        POPULAR -> "Popular Now"
        else -> label
    }

    fun displayLabelForMediaType(mediaType: String): String = when (this) {
        POPULAR -> "Popular Now"
        else -> label
    }

    companion object {
        fun categoriesFor(isShow: Boolean): List<DiscoverCategory> = if (isShow) {
            listOf(FULL_CATALOG, RECOMMENDED_FOR_YOU, NEWLY_AVAILABLE, POPULAR, TOP_RATED, COMING_SOON)
        } else {
            listOf(FULL_CATALOG, RECOMMENDED_FOR_YOU, NEWLY_AVAILABLE, POPULAR, TOP_RATED, COMING_SOON, IN_THEATRES_NOW)
        }

        fun topBarCategories(mediaType: String): List<DiscoverCategory> = when {
            mediaType.equals("movie", ignoreCase = true) || mediaType.equals("movies", ignoreCase = true) -> listOf(
                FULL_CATALOG,
                RECOMMENDED_FOR_YOU,
                NEWLY_AVAILABLE,
                POPULAR,
                TOP_RATED,
                COMING_SOON,
                IN_THEATRES_NOW,
                SEASONAL_PICKS,
                HALLMARK
            )
            else -> listOf(
                FULL_CATALOG,
                RECOMMENDED_FOR_YOU,
                NEWLY_AVAILABLE,
                POPULAR,
                TOP_RATED,
                COMING_SOON,
                SEASONAL_PICKS,
                HALLMARK
            )
        }

        /**
         * Maps a curated built-in rail ID from Manage Lists to its canonical [DiscoverCategory]
         * (single list name paired across Movies & Shows).
         */
        fun fromBuiltinRailId(railId: String): DiscoverCategory? = when (
            com.example.ember.HomeRailConfigItem.canonicalizeRailId(railId)
        ) {
            com.example.ember.HomeRailConfigItem.BUILTIN_FULL_CATALOG -> FULL_CATALOG
            com.example.ember.HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU -> RECOMMENDED_FOR_YOU
            com.example.ember.HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE -> NEWLY_AVAILABLE
            com.example.ember.HomeRailConfigItem.BUILTIN_POPULAR_NOW -> POPULAR
            com.example.ember.HomeRailConfigItem.BUILTIN_TOP_RATED -> TOP_RATED
            com.example.ember.HomeRailConfigItem.BUILTIN_COMING_SOON -> COMING_SOON
            com.example.ember.HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW -> IN_THEATRES_NOW
            com.example.ember.HomeRailConfigItem.BUILTIN_SEASONAL_PICKS -> SEASONAL_PICKS
            com.example.ember.HomeRailConfigItem.BUILTIN_HALLMARK -> HALLMARK
            else -> null
        }
    }
}

/**
 * Strips source prefixes and tag decorations from watchlist names so Unified Watchlists
 * displays only clean, user-friendly list names.
 */
object WatchlistNameSanitizer {
    private val LEADING_SOURCE_PREFIX_REGEX = Regex(
        """(?i)^(?:\[(?:trakt(?:\s+vip)?|vseebox|watch\s+on\s+vseebox|imdb|letterboxd|local|imported|custom)\]\s*|(?:trakt(?:\.tv)?(?:\s+vip)?|watch\s+on\s+vseebox|vseebox|imdb|letterboxd|imported|custom)\s*[:\-–—•|]\s*)+"""
    )
    private val TRAILING_SOURCE_TAG_REGEX = Regex(
        """(?i)(?:\s*(?:★\s*vip|\(\s*(?:trakt(?:\s+vip)?|vseebox|watch\s+on\s+vseebox|imdb|letterboxd|vip|imported|local)\s*\)|\[\s*(?:trakt(?:\s+vip)?|vseebox|watch\s+on\s+vseebox|imdb|letterboxd|vip|imported|local)\s*\]))+$"""
    )

    fun clean(rawName: String, fallback: String = "Watchlist"): String {
        val trimmed = rawName.trim()
        if (trimmed.isBlank()) return fallback
        // Preserve canonical "Trakt Watchlist" as clean "Watchlist" when stripping source prefix
        val withoutPrefix = trimmed.replace(LEADING_SOURCE_PREFIX_REGEX, "").trim()
        val withoutSuffix = withoutPrefix.replace(TRAILING_SOURCE_TAG_REGEX, "").trim()
        val finalClean = when {
            withoutSuffix.equals("Trakt Watchlist", ignoreCase = true) -> "Watchlist"
            withoutSuffix.equals("Watch on vSeeBox", ignoreCase = true) -> "vSeeBox List"
            withoutSuffix.isNotBlank() -> withoutSuffix
            else -> trimmed
        }
        return finalClean.ifBlank { fallback }
    }
}

/**
 * Availability classification for movies in the Theatre Guide screen after cross-referencing
 * TMDB theatrical releases with the vSeeBox local/cloud Heat VOD & VOD Ultra catalog.
 */
enum class TheatreAvailabilityStatus(val badgeLabel: String, val isStreamable: Boolean) {
    IN_THEATERS_ONLY("In Theaters Only", false),
    STREAMING_CAM("", true),
    STREAMING_HD("", true)
}

/**
 * Persisted user reminder for a theatrical release (even when not yet streamable on VOD).
 */
data class TheatreReleaseReminder(
    val tmdbId: Int,
    val title: String,
    val releaseDate: String = "",
    val posterUrl: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Pure helper that cross-references a TMDB theatrical release against the vSeeBox local/cloud
 * catalog (Heat VOD / VOD Ultra) and assigns:
 *  - [TheatreAvailabilityStatus.IN_THEATERS_ONLY] when NOT present on VOD
 *  - [TheatreAvailabilityStatus.STREAMING_CAM] when present on VOD with a CAM source (Streaming Now + red CAM badge)
 *  - [TheatreAvailabilityStatus.STREAMING_HD] when present on VOD with a high-definition source (Streaming Now)
 */
object TheatreCatalogCrossReferencer {
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    private fun normalizeTitle(raw: String): String =
        raw.lowercase().replace(NON_ALNUM, " ").trim()

    fun findCatalogMatch(
        item: CuratedDiscoverItem,
        catalogCards: List<EmberCard>
    ): EmberCard? {
        if (catalogCards.isEmpty()) return null
        val tmdbId = item.card.tmdbId
        val imdbId = item.imdbId.ifBlank { item.card.imdbId.orEmpty() }.trim()
        val normTitle = normalizeTitle(item.card.title)
        val targetYear = item.card.year

        if (tmdbId > 0) {
            catalogCards.firstOrNull { !it.isShow && it.tmdbId == tmdbId }?.let { return it }
        }
        if (imdbId.startsWith("tt", ignoreCase = true)) {
            catalogCards.firstOrNull {
                !it.isShow && it.imdbId.equals(imdbId, ignoreCase = true)
            }?.let { return it }
        }
        if (normTitle.isNotBlank()) {
            val titleMatches = catalogCards.filter { !it.isShow && normalizeTitle(it.title) == normTitle }
            if (titleMatches.isNotEmpty()) {
                if (targetYear != null) {
                    titleMatches.firstOrNull { it.year == null || kotlin.math.abs(it.year - targetYear) <= 1 }
                        ?.let { return it }
                }
                return titleMatches.first()
            }
        }
        return null
    }

    fun applyCatalogMatch(
        item: CuratedDiscoverItem,
        matchedCard: EmberCard?,
        resolvedDetail: com.example.ember.EmberTitleDetail? = null
    ): CuratedDiscoverItem {
        val hasVodSources = matchedCard != null || (
            resolvedDetail != null && (
                resolvedDetail.apps.isNotEmpty() ||
                    resolvedDetail.services.isNotEmpty() ||
                    !resolvedDetail.card.quality.isNullOrBlank() ||
                    resolvedDetail.card.availableOnVseeBox
                )
            )

        if (!hasVodSources) {
            return item.copy(
                card = item.card.copy(
                    isCam = false,
                    quality = null,
                    availableOnVseeBox = false,
                    catalogStatus = "In Theaters Only"
                ),
                isCam = false,
                theatreAvailability = TheatreAvailabilityStatus.IN_THEATERS_ONLY,
                hasHeatVod = false,
                hasVodUltra = false,
                vodQuality = "",
                sourceReason = "In Theaters Only"
            )
        }

        val appNames = buildList {
            resolvedDetail?.apps?.forEach { if (it.name.isNotBlank()) add(it.name) }
            resolvedDetail?.services?.forEach { if (it.isNotBlank()) add(it) }
        }.distinct()
        val qualityBadges = buildList {
            matchedCard?.quality?.takeIf { it.isNotBlank() }?.let { add(it) }
            resolvedDetail?.card?.quality?.takeIf { it.isNotBlank() }?.let { add(it) }
            resolvedDetail?.apps?.mapNotNull { it.quality?.takeIf { q -> q.isNotBlank() } }?.forEach { add(it) }
        }.distinct()
        val combinedQuality = qualityBadges.firstOrNull().orEmpty()
        val matchedTitle = matchedCard?.title?.takeIf { it.isNotBlank() }
            ?: resolvedDetail?.card?.title?.takeIf { it.isNotBlank() }
            ?: item.card.title

        val isCamSource = (matchedCard?.isCamRelease == true) ||
            (resolvedDetail?.isCamRelease == true) ||
            CamVideoDetector.isCam(
                quality = combinedQuality,
                qualityBadges = qualityBadges,
                title = matchedTitle,
                explicitCamFlag = matchedCard?.isCam == true || resolvedDetail?.card?.isCam == true
            )

        val lowerApps = appNames.map { it.lowercase() }
        val hasUltra = lowerApps.any { it.contains("ultra") }
        val hasHeat = lowerApps.any { it.contains("heat") && !it.contains("ultra") } ||
            (!hasUltra && hasVodSources)

        val availability = if (isCamSource) {
            TheatreAvailabilityStatus.STREAMING_CAM
        } else {
            TheatreAvailabilityStatus.STREAMING_HD
        }

        val resolvedKey = matchedCard?.key?.takeIf { it.isNotBlank() }
            ?: resolvedDetail?.card?.key?.takeIf { it.isNotBlank() }
            ?: item.card.key
        val resolvedQuality = combinedQuality.ifBlank { if (isCamSource) "CAM" else "HD" }
        return item.copy(
            card = item.card.copy(
                key = resolvedKey,
                quality = resolvedQuality,
                isCam = isCamSource,
                availableOnVseeBox = true,
                catalogStatus = null
            ),
            isCam = isCamSource,
            theatreAvailability = availability,
            hasHeatVod = hasHeat,
            hasVodUltra = hasUltra,
            vodQuality = resolvedQuality,
            sourceReason = if (isCamSource) "CAM" else ""
        )
    }

    fun crossReferenceAll(
        items: List<CuratedDiscoverItem>,
        catalogCards: List<EmberCard>
    ): List<CuratedDiscoverItem> = items.map { item ->
        val matched = findCatalogMatch(item, catalogCards)
        applyCatalogMatch(item, matchedCard = matched, resolvedDetail = null)
    }
}

/**
 * Enriched item returned by curated Seasonal, Hallmark, Discover, and Theatre Guide repository queries.
 */
data class CuratedDiscoverItem(
    val card: EmberCard,
    val overview: String = "",
    val releaseDate: String = "",
    val expectedReleaseLabel: String = "",
    val imdbId: String = "",
    val imdbRating: String = "",
    val voteCount: Int = 0,
    val youtubeTrailerKey: String? = null,
    val networks: List<String> = emptyList(),
    val categoryTag: String = "",
    val holidayTag: SeasonalHoliday? = null,
    val isCam: Boolean = card.isCamRelease,
    val sourceReason: String = "",
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false,
    // Nabo Theatre Guide enriched metadata fields (all defaulted for full backward compatibility)
    val mpaaRating: String = "",
    val runtimeMinutes: Int = 0,
    val imdbVotes: String = "",
    val rottenTomatoes: String = "",
    val metascore: String = "",
    val director: String = "",
    val topCast: List<String> = emptyList(),
    val backdropUrl: String = "",
    val theatreAvailability: TheatreAvailabilityStatus = TheatreAvailabilityStatus.IN_THEATERS_ONLY,
    val hasHeatVod: Boolean = false,
    val hasVodUltra: Boolean = false,
    val vodQuality: String = "",
    val showStatus: String = ""
) {
    val milestoneFlags: EpisodeMilestoneFlags
        get() = EpisodeMilestoneFlags(
            isSeasonPremiere = isSeasonPremiere,
            isSeriesPremiere = isSeriesPremiere,
            isSeasonFinale = isSeasonFinale,
            isSeriesFinale = isSeriesFinale
        )

    val milestoneBadgeLabel: String?
        get() = milestoneFlags.primaryLabel

    val isStreamingNow: Boolean
        get() = theatreAvailability.isStreamable
}

/**
 * Lightweight watch history seed passed into Recommended For You ranking.
 */
data class WatchHistorySeed(
    val tmdbId: Int,
    val isShow: Boolean,
    val title: String,
    val genres: List<String> = emptyList(),
    val lastWatchedAtMs: Long = 0L,
    val sourceCategory: String = "watched",
    val personalRating: Int? = null
)

/**
 * Optional hook for Gemini AI curation (when configured) without introducing new Gradle dependencies.
 * Implementations return suggested `(title, year, isShow)` triples ordered by relevance.
 */
fun interface GeminiRecommendationProvider {
    suspend fun suggestTitles(
        history: List<WatchHistorySeed>,
        mediaTypeFilter: String?,
        limit: Int
    ): List<Triple<String, Int?, Boolean>>
}
