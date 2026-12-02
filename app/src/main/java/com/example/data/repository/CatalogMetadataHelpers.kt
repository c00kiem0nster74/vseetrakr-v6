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
        """(?i)(?:[\(\[\{]\s*(?:hd[\s\-_]?cam|hq[\s\-_]?cam|cam[\s\-_]?rip|cam|hd[\s\-_]?ts|ts|telesync|telecine|screener|bootleg)\s*[\)\]\}]|(?:^|[\s\-_.])(?:hdcam|hd-cam|camrip|cam-rip|telesync|telecine|hdts|dvdscr)(?:$|[\s\-_.])|\s-\s*(?:cam|hdcam|ts)\s*$)"""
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
 * Date-aware Seasonal Picks holiday windows plus year-round browsing metadata.
 * - Easter: Mar 1 – May 1
 * - USA Patriotic: May 30 – Jul 15
 * - Halloween / Horror: Sep 15 – Nov 3
 * - Christmas: Nov 5 – Jan 15 (spans year boundary)
 */
enum class SeasonalHoliday(
    val key: String,
    val displayName: String,
    val windowLabel: String,
    val tmdbKeywords: String,
    val tmdbGenres: String
) {
    EASTER(
        key = "easter",
        displayName = "Easter & Spring Picks",
        windowLabel = "Mar 1 – May 1",
        tmdbKeywords = "10085|156866|207317|9921", // easter, spring, bunny, faith/family
        tmdbGenres = "10751,16"
    ),
    USA_PATRIOTIC(
        key = "usa_patriotic",
        displayName = "USA Patriotic Picks",
        windowLabel = "May 30 – Jul 15",
        tmdbKeywords = "210024|1956|33457|6075|1812", // independence day, world war, military, patriotism, american history
        tmdbGenres = "10752,36"
    ),
    HALLOWEEN_HORROR(
        key = "halloween_horror",
        displayName = "Halloween & Horror",
        windowLabel = "Sep 15 – Nov 3",
        tmdbKeywords = "3335|162846|12339|6152", // halloween, ghost, slasher, supernatural
        tmdbGenres = "27,53"
    ),
    CHRISTMAS(
        key = "christmas",
        displayName = "Christmas & Holiday",
        windowLabel = "Nov 5 – Jan 15",
        tmdbKeywords = "207317|65|1991|1442", // christmas, holiday, santa claus, winter
        tmdbGenres = "10751,10749,35"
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
    }
}

/**
 * Curated Discover categories supported for TV Shows and Movies.
 */
enum class DiscoverCategory(val key: String, val label: String) {
    RECOMMENDED_FOR_YOU("recommended_for_you", "Recommended For You"),
    NEWLY_AVAILABLE("newly_available", "Newly Available"),
    POPULAR("popular", "Popular"),
    COMING_SOON("coming_soon", "Coming Soon"),
    IN_THEATRES_NOW("in_theatres_now", "In Theatres Now"),
    SEASONAL_PICKS("seasonal_picks", "Seasonal Picks"),
    HALLMARK("hallmark", "Hallmark");

    val isBuiltinCollection: Boolean
        get() = this == SEASONAL_PICKS || this == HALLMARK

    fun displayLabel(isShow: Boolean): String = when (this) {
        POPULAR -> if (isShow) "Popular TV Shows" else "Popular Movies"
        else -> label
    }

    companion object {
        fun categoriesFor(isShow: Boolean): List<DiscoverCategory> = if (isShow) {
            listOf(RECOMMENDED_FOR_YOU, NEWLY_AVAILABLE, POPULAR, COMING_SOON)
        } else {
            listOf(RECOMMENDED_FOR_YOU, NEWLY_AVAILABLE, POPULAR, COMING_SOON, IN_THEATRES_NOW)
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
 * Enriched item returned by curated Seasonal, Hallmark, and Discover repository queries.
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
    val isSeriesFinale: Boolean = false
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
}

/**
 * Lightweight watch history seed passed into Recommended For You ranking.
 */
data class WatchHistorySeed(
    val tmdbId: Int,
    val isShow: Boolean,
    val title: String,
    val genres: List<String> = emptyList(),
    val lastWatchedAtMs: Long = 0L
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
