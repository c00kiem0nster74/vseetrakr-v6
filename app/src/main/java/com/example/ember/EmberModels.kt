package com.example.ember

import android.content.Context
import com.example.autopilot.HeatVodLauncher
import com.example.data.repository.CamVideoDetector
import com.example.model.LiveChannel
import com.example.model.LiveProgram
import com.example.model.LiveSlot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLDecoder
import java.util.Locale

@Serializable
data class EmberCard(
    val key: String,
    val type: String = "movie",
    val title: String = "",
    val year: Int? = null,
    val runtime: Int? = null,
    val poster: String? = null,
    val imdb: Double? = null,
    val votes: Int? = null,
    val rt: Double? = null,
    val mc: Double? = null,
    val lang: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("imdb_id") val imdbId: String? = null,
    val slug: String? = null,
    val quality: String? = null,
    val seasons: Int? = null,
    @SerialName("is_cam") val isCam: Boolean = false,
    @SerialName("catalog_status") val catalogStatus: String? = null,
    @SerialName("available_on_vseebox") val availableOnVseeBox: Boolean = false,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("trailer_key") val trailerKey: String? = null,
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    val services: List<String> = emptyList(),
    val networks: List<String> = emptyList(),
    @SerialName("tmdb_rating") val tmdbRating: Double? = null,
    @SerialName("trakt_rating") val traktRating: Double? = null
) {
    /** "movie" or "show". */
    val kind: String get() = key.substringBefore('/')

    /** The watchonvseebox / Heat VOD content ID (matches TMDB ID). */
    val contentId: String get() = key.substringAfter('/')

    val isShow: Boolean get() = kind == "show" || type == "show"

    val tmdbId: Int get() = contentId.toIntOrNull() ?: 0

    /** True when either explicit metadata or Watch on vSeeBox quality/release tags flag a CAM recording. */
    val isCamRelease: Boolean
        get() = CamVideoDetector.isCam(
            quality = quality,
            title = title,
            explicitCamFlag = isCam
        )

    fun toProgressMediaKey(): String {
        val prefix = if (isShow) "tv" else "movie"
        return if (tmdbId > 0) "${prefix}_$tmdbId" else "${prefix}_$contentId"
    }

    fun posterAt(width: Int = 342): String? = resolvePosterUrl(poster, width)

    /** Resolves the primary English-language originating streaming service / broadcast network when available. */
    fun originatingService(): String =
        StreamingServiceCatalog.resolveOriginatingService(services = services, networks = networks)

    companion object {
        private val TMDB_SIZE_REGEX = Regex("/t/p/(w\\d+|original)/")

        /**
         * Normalizes TMDB artwork values (relative TMDB path like "/abc.jpg" or "abc.jpg",
         * protocol-relative TMDB URL, or http/https TMDB URL with any size segment)
         * into a valid HTTPS TMDB URL (`https://image.tmdb.org/t/p/w{width}{path}`).
         *
         * Strictly enforces TMDB-only artwork: any non-TMDB HTTP/HTTPS host returns null so
         * downstream TMDB resolution/backfill fetches authentic TMDB posters, backdrops,
         * episode stills, and cast headshots.
         */
        fun resolvePosterUrl(rawPoster: String?, width: Int = 342): String? {
            val cleaned = rawPoster?.trim().orEmpty()
            if (cleaned.isBlank() || cleaned.equals("null", ignoreCase = true) || cleaned.equals("N/A", ignoreCase = true)) {
                return null
            }
            val normalized = when {
                cleaned.startsWith("//") -> "https:$cleaned"
                cleaned.startsWith("http://", ignoreCase = true) ->
                    "https://" + cleaned.removePrefix("http://").removePrefix("HTTP://")
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
                else -> {
                    val path = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
                    "https://image.tmdb.org/t/p/w$width$path"
                }
            }
            return if (normalized.contains("://image.tmdb.org/t/p/", ignoreCase = true)) {
                normalized.replace(TMDB_SIZE_REGEX, "/t/p/w$width/")
            } else {
                null
            }
        }
    }
}

/**
 * Distinguishes the exact type of item currently in D-pad focus on the Home screen so
 * the Top Hero Banner renders series overview vs. specific episode details vs. movie overview.
 */
enum class FocusedMediaFocusMode {
    TOP_LEVEL_SHOW,
    SPECIFIC_EPISODE,
    MOVIE
}

/**
 * Episode context supplied when a specific TV episode card (e.g., Continue Watching / Up Next)
 * receives D-pad focus on the Home screen.
 */
data class FocusedEpisodeContext(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String = "",
    val episodeOverview: String = "",
    val airDateIso: String = "",
    val runtimeMinutes: Int = 0
)

/**
 * Immutable UI state model for the permanent Top Nabo-style Focused Media Hero Banner on Home.
 */
data class FocusedMediaHeroUiModel(
    val cardKey: String = "",
    val title: String = "",
    val isShow: Boolean = true,
    val yearDisplay: String = "",            // e.g., "2022–2025" (TV) or "2024" (Movie)
    val contentRating: String = "",          // e.g., "TV-MA", "PG-13"
    val imdbRating: String = "",             // e.g., "8.7"
    val episodeCode: String = "",            // Specific episode focus only: e.g., "S4 E8"
    val episodeName: String = "",            // Specific episode focus only: e.g., "The Final Chapter"
    val description: String = "",            // Series overview (Top-Level TV), Episode overview (Specific Episode), or Movie overview
    val runtimeDisplay: String = "",         // e.g., "48m" or "2h 15m"
    val originalAirDate: String = "",        // e.g., "Jan 20, 2008"
    val lastWatchedDate: String = "",        // e.g., "May 15, 2026"
    val watchedEpisodes: Int = 0,            // TV watched count
    val totalAiredEpisodes: Int = 0,         // TV total aired/available count
    val progressPercent: Int = 0,            // 0..100 rounded to nearest whole number
    val progressFraction: Float = 0f,        // 0.0f..1.0f
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val isLoadingDetails: Boolean = false,
    val focusMode: FocusedMediaFocusMode = when {
        !isShow -> FocusedMediaFocusMode.MOVIE
        episodeCode.isNotBlank() || episodeName.isNotBlank() -> FocusedMediaFocusMode.SPECIFIC_EPISODE
        else -> FocusedMediaFocusMode.TOP_LEVEL_SHOW
    },
    val focusKey: String = cardKey,
    val originatingService: String = ""
)

/**
 * Single item rendered in the mandatory first "Continue Watching" rail on Home.
 */
data class ContinueWatchingRailItem(
    val card: EmberCard,
    val badgeText: String? = null,
    val subtitle: String? = null,
    val progressFraction: Float = 0f,
    val unwatchedCount: Int = 0,
    val lastActivityMs: Long = 0L,
    val traktId: Int = 0,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String = "",
    val episodeOverview: String = "",
    val episodeAirDate: String = "",
    val episodeRuntimeMinutes: Int = 0,
    val episodeStillUrl: String = ""
)

/**
 * Deterministic eligibility & priority-sorting engine for the Home Screen's #1 "Continue Watching" rail.
 *
 * Eligibility rules:
 * - Movies: partially watched (`progress > 0f`) AND `< 96%` complete (`progress < 0.96f`) and not watched.
 * - TV Shows: an episode is currently in progress (`0f < progress < watchedThreshold`) OR the show has
 *   available unwatched episodes remaining (`unwatchedCount > 0`).
 *
 * Strict sorting order:
 * 1. First: Shows and Movies currently partially watched (`0% < progress < watchedThreshold` for shows;
 *    `0% < progress < 96%` for movies).
 * 2. Second: TV Shows with available unwatched episodes ready to watch.
 * 3. Tie-breaking within each group: most recently watched (`lastActivityMs` descending), followed by
 *    TV shows with the highest count of available unwatched episodes (`unwatchedCount` descending).
 */
object ContinueWatchingSorter {
    const val MOVIE_MAX_IN_PROGRESS_FRACTION: Float = 0.96f
    const val MIN_PARTIAL_PROGRESS_FRACTION: Float = 0.05f
    const val EMPTY_STATE_MESSAGE: String = "Nothing Available to Continue Right Now."

    fun isMovieEligible(progress: Float, isWatched: Boolean): Boolean =
        !isWatched &&
            progress.isFinite() &&
            progress >= MIN_PARTIAL_PROGRESS_FRACTION &&
            progress < MOVIE_MAX_IN_PROGRESS_FRACTION

    fun isShowPartiallyWatched(
        progress: Float,
        watchedThreshold: Float = com.example.data.local.UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): Boolean {
        val threshold = watchedThreshold.coerceIn(0.50f, 1.00f)
        return progress.isFinite() &&
            progress >= MIN_PARTIAL_PROGRESS_FRACTION &&
            progress < threshold
    }

    fun isShowEligible(
        progress: Float,
        unwatchedCount: Int,
        watchedThreshold: Float = com.example.data.local.UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): Boolean = isShowPartiallyWatched(progress, watchedThreshold) || unwatchedCount > 0

    fun isPartiallyWatched(
        item: ContinueWatchingRailItem,
        watchedThreshold: Float = com.example.data.local.UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): Boolean = if (item.card.isShow) {
        isShowPartiallyWatched(item.progressFraction, watchedThreshold)
    } else {
        item.progressFraction.isFinite() &&
            item.progressFraction >= MIN_PARTIAL_PROGRESS_FRACTION &&
            item.progressFraction < MOVIE_MAX_IN_PROGRESS_FRACTION
    }

    fun isEligible(
        item: ContinueWatchingRailItem,
        watchedThreshold: Float = com.example.data.local.UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): Boolean = if (item.card.isShow) {
        isShowEligible(item.progressFraction, item.unwatchedCount, watchedThreshold)
    } else {
        item.progressFraction.isFinite() &&
            item.progressFraction >= MIN_PARTIAL_PROGRESS_FRACTION &&
            item.progressFraction < MOVIE_MAX_IN_PROGRESS_FRACTION
    }

    fun filterAndSort(
        items: List<ContinueWatchingRailItem>,
        watchedThreshold: Float = com.example.data.local.UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): List<ContinueWatchingRailItem> {
        val threshold = watchedThreshold.coerceIn(0.50f, 1.00f)
        return items
            .filter { isEligible(it, threshold) }
            .sortedWith(
                compareBy<ContinueWatchingRailItem> { item ->
                    if (isPartiallyWatched(item, threshold)) 0 else 1
                }
                    .thenByDescending { it.lastActivityMs }
                    .thenByDescending { if (it.card.isShow) it.unwatchedCount else 0 }
                    .thenBy { it.card.title.lowercase(Locale.US) }
            )
    }
}

/**
 * Metadata spec for each of the 11 Nabo-style built-in curated home screen rails
 * (plus optional legacy Hallmark collection).
 */
data class CuratedHomeRailSpec(
    val railId: String,
    val title: String,
    val sourceLabel: String,
    val defaultOrder: Int,
    val mediaTypeHint: String? = null, // "movie", "show", or null for mixed
    val isDefaultEnabled: Boolean = true,
    val isUpcomingByDefault: Boolean = false
)

/**
 * Unified list entry displayed in the Nabo-style "Home Screen Rails" configuration panel.
 * Covers all 11 Nabo-style Curated Rails, Trakt Watchlist, Trakt VIP/Personal Lists,
 * Watch on vSeeBox lists, Local & Imported lists.
 */
data class HomeRailConfigItem(
    val railId: String,
    val name: String,
    val source: String,
    val sourceLabel: String,
    val itemCount: Int,
    val isVipList: Boolean = false,
    val isEnabled: Boolean = false,
    val sortOrder: Int = 0,
    val isBuiltinCurated: Boolean = false
) {
    companion object {
        // The 11 Nabo-style Curated Home Rails (exact order 1..11)
        const val BUILTIN_SEASONAL_PICKS = "builtin_seasonal_picks"
        const val BUILTIN_RECOMMENDED_FOR_YOU = "builtin_recommended_for_you"
        const val BUILTIN_IN_THEATERS_NOW = "builtin_in_theaters_now"
        const val BUILTIN_NEWLY_AVAILABLE = "builtin_newly_available"
        const val BUILTIN_UPCOMING_TRAILERS = "builtin_upcoming_trailers"
        const val BUILTIN_UPCOMING_MOVIES = "builtin_upcoming_movies"
        const val BUILTIN_UPCOMING_TV_SHOWS = "builtin_upcoming_tv_shows"
        const val BUILTIN_POPULAR_MOVIES = "builtin_popular_movies"
        const val BUILTIN_POPULAR_TV = "builtin_popular_tv"
        const val BUILTIN_TOP_RATED_MOVIES = "builtin_top_rated_movies"
        const val BUILTIN_TOP_RATED_TV = "builtin_top_rated_tv"

        // Optional legacy curated rail preserved for compatibility
        const val BUILTIN_HALLMARK = "builtin_hallmark"

        /** All 11 Nabo-style curated home rails in default display order. */
        val CURATED_11_SPECS: List<CuratedHomeRailSpec> = listOf(
            CuratedHomeRailSpec(
                railId = BUILTIN_SEASONAL_PICKS,
                title = "Seasonal Picks",
                sourceLabel = "CURATED • SEASONAL",
                defaultOrder = 1,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_RECOMMENDED_FOR_YOU,
                title = "Recommended",
                sourceLabel = "CURATED • TRAKT",
                defaultOrder = 2,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_IN_THEATERS_NOW,
                title = "In Theaters Now",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 3,
                mediaTypeHint = "movie",
                isDefaultEnabled = true,
                isUpcomingByDefault = true
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_NEWLY_AVAILABLE,
                title = "Newly Available",
                sourceLabel = "CURATED • VOD",
                defaultOrder = 4,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_UPCOMING_TRAILERS,
                title = "Upcoming Trailers",
                sourceLabel = "CURATED • TRAILERS",
                defaultOrder = 5,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = true
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_UPCOMING_MOVIES,
                title = "Upcoming Movies",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 6,
                mediaTypeHint = "movie",
                isDefaultEnabled = true,
                isUpcomingByDefault = true
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_UPCOMING_TV_SHOWS,
                title = "Upcoming TV Shows",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 7,
                mediaTypeHint = "show",
                isDefaultEnabled = true,
                isUpcomingByDefault = true
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_POPULAR_MOVIES,
                title = "Popular Movies",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 8,
                mediaTypeHint = "movie",
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_POPULAR_TV,
                title = "Popular TV",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 9,
                mediaTypeHint = "show",
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_TOP_RATED_MOVIES,
                title = "Top Rated Movies",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 10,
                mediaTypeHint = "movie",
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_TOP_RATED_TV,
                title = "Top Rated TV",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 11,
                mediaTypeHint = "show",
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            )
        )

        val ALL_BUILTIN_SPECS: List<CuratedHomeRailSpec> = CURATED_11_SPECS + CuratedHomeRailSpec(
            railId = BUILTIN_HALLMARK,
            title = "Hallmark",
            sourceLabel = "CURATED • NETWORK",
            defaultOrder = 12,
            mediaTypeHint = null,
            isDefaultEnabled = false,
            isUpcomingByDefault = false
        )

        val DEFAULT_ENABLED_CURATED_RAIL_IDS: List<String> = CURATED_11_SPECS.map { it.railId }

        private val BUILTIN_SPEC_MAP: Map<String, CuratedHomeRailSpec> =
            ALL_BUILTIN_SPECS.associateBy { it.railId }

        fun isBuiltinRailId(railId: String): Boolean = railId in BUILTIN_SPEC_MAP

        fun curatedRailSpec(railId: String): CuratedHomeRailSpec? = BUILTIN_SPEC_MAP[railId]
    }
}

/**
 * Single unified watchlist entry merging My Watchlists (Room/Trakt/Imported/Local)
 * and Watch on vSeeBox lists with source prefixes/tags stripped.
 */
data class UnifiedWatchlistSummary(
    val id: String,
    val cleanName: String,
    val rawName: String,
    val itemCount: Int,
    val source: String,
    val isVseeBoxList: Boolean = false,
    val vseeListId: Int? = null,
    val traktSlug: String = "",
    val isDeletable: Boolean = true
)

@Serializable
data class EmberWatchList(
    val id: Int,
    val name: String = "",
    val items: List<String> = emptyList()
)

@Serializable
data class EmberListsResponse(val lists: List<EmberWatchList> = emptyList())

@Serializable
data class EmberTitlesResponse(val titles: List<EmberCard> = emptyList())

@Serializable
data class EmberAppAvailability(
    val key: String = "",
    val name: String = "",
    val quality: String? = null
)

@Serializable
data class EmberTitleDetail(
    val card: EmberCard,
    val overview: String? = null,
    val blurb: String? = null,
    val cast: List<String> = emptyList(),
    val rated: String? = null,
    val services: List<String> = emptyList(),
    val apps: List<EmberAppAvailability> = emptyList(),
    val networks: List<String> = emptyList(),
    val trailer: String? = null
) {
    val isCamRelease: Boolean
        get() = card.isCamRelease || apps.any { CamVideoDetector.isCamQuality(it.quality) }
}

@Serializable
data class EmberSearchResponse(
    val total: Int = 0,
    val page: Int = 1,
    val per: Int = 40,
    val results: List<EmberCard> = emptyList(),
    val facets: EmberFacets = EmberFacets()
)

@Serializable
data class EmberFacet(
    val value: String,
    val count: Int,
    val group: String? = null
)

@Serializable
data class EmberFacets(
    val genre: List<EmberFacet> = emptyList(),
    val lang: List<EmberFacet> = emptyList(),
    val service: List<EmberFacet> = emptyList(),
    val network: List<EmberFacet> = emptyList()
)

@Serializable
data class EmberMe(
    val email: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("default_filters") val defaultFilters: String = ""
)

@Serializable
data class EmberNewKeyResponse(val token: String)

@Serializable
data class EmberApiError(val error: String)

@Serializable
data class EmberPairing(
    val code: String,
    val secret: String,
    val url: String,
    @SerialName("expires_in") val expiresIn: Int = 600,
    val interval: Int = 3
)

@Serializable
data class EmberPairedKey(val token: String, val email: String)

sealed interface EmberPairStatus {
    data object Waiting : EmberPairStatus
    data object Expired : EmberPairStatus
    data class SignedIn(val email: String) : EmberPairStatus
}

@Serializable
data class EmberEpisodesResponse(val seasons: List<EmberSeason> = emptyList())

@Serializable
data class EmberSeason(
    @SerialName("season") val number: Int,
    val sources: List<String> = emptyList(),
    val episodes: List<EmberEpisode> = emptyList()
)

@Serializable
data class EmberEpisode(
    val episode: Int,
    val title: String = "",
    @SerialName("air_date") val airDate: String = "",
    val image: String = "",
    val minutes: Int? = null,
    @SerialName("heat_id") val heatId: String = "",
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false
)

@Serializable
data class EmberWatchedResponse(val episodes: List<EmberWatchedEpisode> = emptyList())

@Serializable
data class EmberWatchedEpisode(val season: Int, val episode: Int, val at: Long)

@Serializable
data class EmberLiveChannel(
    val number: Int? = null,
    val app: String = "heatlive",
    val name: String,
    val slug: String,
    val category: String = "",
    val network: String? = null,
    val market: String? = null,
    @SerialName("call_sign") val callSign: String? = null
)

@Serializable
data class EmberLiveProgram(
    val title: String,
    val start: String = "",
    val end: String = "",
    val description: String? = null,
    val sports: Boolean = false,
    val match: Boolean = false
)

@Serializable
data class EmberLiveSlot(
    val channel: EmberLiveChannel,
    @SerialName("on_now") val onNow: EmberLiveProgram? = null,
    val next: EmberLiveProgram? = null
) {
    fun toLiveSlot(): LiveSlot = LiveSlot(
        channel = LiveChannel(
            number = channel.number,
            app = channel.app,
            name = channel.name,
            slug = channel.slug,
            category = channel.category,
            network = channel.network,
            market = channel.market,
            callSign = channel.callSign
        ),
        onNow = onNow?.let {
            LiveProgram(
                title = it.title,
                start = it.start,
                end = it.end,
                description = it.description,
                sports = it.sports,
                match = it.match
            )
        },
        next = next?.let {
            LiveProgram(
                title = it.title,
                start = it.start,
                end = it.end,
                description = it.description,
                sports = it.sports,
                match = it.match
            )
        }
    )
}

@Serializable
data class EmberLiveNowResponse(
    val total: Int = 0,
    val page: Int = 1,
    @SerialName("per_page") val perPage: Int = 100,
    val results: List<EmberLiveSlot> = emptyList()
)

@Serializable
data class EmberFavoriteChannels(val channels: List<String> = emptyList())

/**
 * Dual-thumb 0..10 range for each Parental Guidance dimension in Advanced Filters.
 */
data class ParentalGuidanceRange(
    val min: Int = 0,
    val max: Int = 10
) {
    val isActive: Boolean
        get() = min > 0 || max < 10

    fun normalized(): ParentalGuidanceRange {
        val lo = min.coerceIn(0, 10)
        val hi = max.coerceIn(lo, 10)
        return ParentalGuidanceRange(lo, hi)
    }

    fun contains(score: Int): Boolean = score in min..max

    fun severityLabel(): String = when {
        !isActive -> "0 – 10 (Any)"
        else -> "$min – $max"
    }

    companion object {
        val ANY = ParentalGuidanceRange(0, 10)
    }
}

/**
 * Balanced TV Genre Selection grid specification:
 * - Top full-width "All" chip spanning both columns
 * - 18 genre chips arranged in 9 balanced rows × 2 equal columns (zero empty spacer)
 */
object TraktGenreGridSpec {
    const val COLUMNS = 2
    const val ROWS = 10
    const val GENRE_ONLY_ROWS = 9
    const val ALL_GENRE_LABEL = "All"

    /**
     * 9 balanced rows of `(leftLabel, rightLabel)` rendered directly beneath the full-width "All" chip:
     * Row 1: [ Action ]      | [ Adventure ]
     * Row 2: [ Animation ]   | [ Comedy ]
     * Row 3: [ Crime ]       | [ Documentary ]
     * Row 4: [ Drama ]       | [ Family ]
     * Row 5: [ Fantasy ]     | [ History ]
     * Row 6: [ Horror ]      | [ Music ]
     * Row 7: [ Mystery ]     | [ Romance ]
     * Row 8: [ Sci-Fi ]      | [ Thriller ]
     * Row 9: [ War ]         | [ Western ]
     */
    val BALANCED_GENRE_ROWS: List<Pair<String, String>> = listOf(
        "Action" to "Adventure",
        "Animation" to "Comedy",
        "Crime" to "Documentary",
        "Drama" to "Family",
        "Fantasy" to "History",
        "Horror" to "Music",
        "Mystery" to "Romance",
        "Sci-Fi" to "Thriller",
        "War" to "Western"
    )

    /** Backward-compatible 10-row view (Row 1 = full-width "All", Rows 2..10 = balanced 2-column pairs). */
    val GRID_ROWS: List<Pair<String, String?>> = listOf(ALL_GENRE_LABEL to null) +
        BALANCED_GENRE_ROWS.map { (left, right) -> left to right }

    val ALL_SELECTABLE_GENRES: List<String> = BALANCED_GENRE_ROWS
        .flatMap { listOf(it.first, it.second) }
}

/**
 * 3-option Watched filter mode rendered as the top dropdown in the Filters drawer.
 */
enum class WatchedFilterMode(val key: String, val label: String) {
    HIDE_WATCHED("hide_watched", "Hide Watched"),
    SHOW_WATCHED("show_watched", "Show Watched"),
    SHOW_ONLY_WATCHED("show_only_watched", "Show Only Watched");

    fun next(): WatchedFilterMode = when (this) {
        SHOW_WATCHED -> HIDE_WATCHED
        HIDE_WATCHED -> SHOW_ONLY_WATCHED
        SHOW_ONLY_WATCHED -> SHOW_WATCHED
    }

    companion object {
        val ORDERED_OPTIONS: List<WatchedFilterMode> = listOf(
            HIDE_WATCHED,
            SHOW_WATCHED,
            SHOW_ONLY_WATCHED
        )

        fun fromKey(raw: String?): WatchedFilterMode? = when (raw?.trim()?.lowercase(Locale.US)) {
            "hide_watched", "hide" -> HIDE_WATCHED
            "show_watched", "show", "all" -> SHOW_WATCHED
            "show_only_watched", "only_watched", "only" -> SHOW_ONLY_WATCHED
            else -> null
        }
    }
}

/**
 * 3-option CAM Releases filter mode (Show All / Hide CAM / CAM Only) shared across browse rails,
 * full-grid rail views, Watchlists, Smart Lists, Discover, and Calendar.
 */
enum class CamFilterMode(val key: String, val label: String) {
    SHOW_ALL("show_all", "Show All"),
    HIDE_CAM("hide_cam", "Hide CAM"),
    CAM_ONLY("cam_only", "CAM Only");

    companion object {
        val ORDERED_OPTIONS: List<CamFilterMode> = listOf(
            SHOW_ALL,
            HIDE_CAM,
            CAM_ONLY
        )

        fun fromKey(raw: String?): CamFilterMode? = when (raw?.trim()?.lowercase(Locale.US)) {
            "show_all", "all", "show" -> SHOW_ALL
            "hide_cam", "hide" -> HIDE_CAM
            "cam_only", "only_cam", "only" -> CAM_ONLY
            else -> null
        }
    }
}

/**
 * Personal 0–4 rating scale for Movies and TV Shows (not individual episodes).
 * Persisted to Firebase Firestore and cached locally per household profile.
 */
enum class PersonalRatingLevel(
    val score: Int,
    val label: String,
    val helpNote: String
) {
    HATED_IT(0, "Hated it", "Painful to sit through"),
    DISLIKED_IT(1, "Disliked it", "Flawed or boring; wouldn't watch again"),
    IT_WAS_OKAY(2, "It was okay", "Passable, forgettable, or just average"),
    LIKED_IT(3, "Liked it", "Solid entertainment; glad I watched it"),
    LOVED_IT(4, "Loved it", "Absolute favorite; instant rewatch");

    val fullDescription: String get() = "$score: $label ($helpNote)"

    companion object {
        val ORDERED: List<PersonalRatingLevel> = listOf(
            HATED_IT,
            DISLIKED_IT,
            IT_WAS_OKAY,
            LIKED_IT,
            LOVED_IT
        )

        fun fromScore(score: Int?): PersonalRatingLevel? =
            score?.let { s -> ORDERED.firstOrNull { it.score == s } }
    }
}

/**
 * Sort direction for list sorting with visual arrow indicator and reversal on click.
 */
enum class EmberSortDirection(
    val key: String,
    val arrowSymbol: String,
    val label: String
) {
    ASC("asc", "↑", "Ascending"),
    DESC("desc", "↓", "Descending");

    fun reversed(): EmberSortDirection = if (this == ASC) DESC else ASC

    companion object {
        fun fromKey(raw: String?): EmberSortDirection? = when (raw?.trim()?.lowercase(Locale.US)) {
            "asc", "ascending" -> ASC
            "desc", "descending" -> DESC
            else -> null
        }
    }
}

/**
 * Standard list sort options:
 * - Alphabetical defaults to ASC;
 * - Release Date, IMDb Rating, Rotten Tomatoes Score, and Meta Rating default to DESC.
 */
enum class EmberSortOption(
    val key: String,
    val label: String,
    val shortLabel: String,
    val defaultDirection: EmberSortDirection
) {
    RELEASE_DATE("release_date", "Release Date", "Release Date", EmberSortDirection.DESC),
    ALPHABETICAL("title", "Alphabetical", "Alphabetical", EmberSortDirection.ASC),
    IMDB_RATING("imdb", "IMDb Rating", "IMDb", EmberSortDirection.DESC),
    ROTTEN_TOMATOES("rt", "Rotten Tomatoes Score", "Rotten Tomatoes", EmberSortDirection.DESC),
    META_RATING("meta", "Meta Rating", "Meta", EmberSortDirection.DESC);

    companion object {
        val ORDERED: List<EmberSortOption> = listOf(
            RELEASE_DATE,
            ALPHABETICAL,
            IMDB_RATING,
            ROTTEN_TOMATOES,
            META_RATING
        )

        fun fromKey(raw: String?): EmberSortOption? = when (raw?.trim()?.lowercase(Locale.US)) {
            "release_date", "year", "year_desc", "year_asc", "release" -> RELEASE_DATE
            "title", "title_asc", "title_desc", "alphabetical", "alpha" -> ALPHABETICAL
            "imdb", "imdb_desc", "imdb_asc" -> IMDB_RATING
            "rt", "rt_desc", "rt_asc", "rotten_tomatoes" -> ROTTEN_TOMATOES
            "meta", "mc", "metascore", "meta_desc", "meta_asc" -> META_RATING
            else -> null
        }
    }
}

/**
 * Canonical streaming service & broadcast network catalog with alias normalization,
 * Hallmark family aggregation, English-primary filtering, user-managed Favorites,
 * and multi-select OR matching used globally across Home, Discover, Watchlists, and Calendar.
 */
object StreamingServiceCatalog {
    /**
     * Default Favorite streaming services (English-primary, sorted alphabetically, including Hallmark).
     */
    val DEFAULT_FAVORITE_SERVICES: List<String> = listOf(
        "ABC",
        "Angel",
        "Apple",
        "CBS",
        "Crunchyroll",
        "CW",
        "Disney+",
        "ESPN",
        "Fox",
        "Hallmark",
        "Hulu",
        "NBC",
        "Netflix",
        "Paramount+",
        "PBS",
        "Peacock",
        "Prime",
        "Showtime",
        "Starz"
    ).sortedBy { it.lowercase(Locale.US) }

    /** Compatibility aliases pointing to alphabetical Favorites. */
    val MAINSTREAM_SERVICES: List<String> = DEFAULT_FAVORITE_SERVICES
    val MAJOR_US_STREAMERS: List<String> = DEFAULT_FAVORITE_SERVICES

    /** All Hallmark family networks/services aggregated under the single "Hallmark" Favorite entry. */
    val HALLMARK_FAMILY_ALIASES: Set<String> = setOf(
        "hallmark",
        "hallmark channel",
        "hallmark mystery",
        "hallmark movies & mysteries",
        "hallmark movies and mysteries",
        "hallmark movies",
        "hallmark movies now",
        "hallmark family",
        "hallmark drama",
        "hallmark+",
        "hallmark plus",
        "hallmark tv"
    )

    private val IGNORED_DYNAMIC_NAMES = setOf(
        "", "tba", "tbd", "unknown", "none", "n/a", "other"
    )

    /**
     * Non-English primary streaming services and international broadcast networks excluded
     * from the English-primary Streaming Services filter and originating service badges.
     */
    private val NON_ENGLISH_PRIMARY_EXACT = setOf(
        "telemundo", "univision", "vix", "vix+", "vix gratis", "pantaya", "unimas", "unimás",
        "galavision", "galavisión", "estrellatv", "estrella tv", "azteca", "tv azteca", "azteca uno",
        "caracol", "caracol tv", "rcn", "canal+", "canal plus", "tf1", "france 2", "france 3",
        "france 4", "france 5", "france.tv", "arte", "m6", "6play", "molotov", "ocs",
        "rai", "raiplay", "mediaset", "mediaset infinity", "canale 5", "italia 1", "la7",
        "zdf", "ard", "rtl", "rtl+", "prosieben", "sat.1", "joyn", "magenta tv", "wow",
        "globo", "globoplay", "tv globo", "recordtv", "sbt", "band", "telefe", "eltrece",
        "antena 3", "atresplayer", "telecinco", "cuatro", "la sexta", "movistar+", "movistar plus+",
        "rtve", "rtve play", "flou", "mitele", "filmin",
        "sonyliv", "zee5", "voot", "jiocinema", "altbalaji", "mx player", "eros now", "hoichoi",
        "sun nxt", "aha", "shemaroo", "shemaroome", "manoramamax", "chaupal", "dangal play",
        "tvb", "iqiyi", "youku", "tencent video", "wetv", "mango tv", "bilibili", "viu",
        "viki", "rakuten viki", "kocowa", "wavve", "tving", "coupang play", "watcha",
        "nhk", "fuji tv", "tv asahi", "nippon tv", "tv tokyo", "abema", "u-next", "dmm tv", "hulu japan",
        "shahid", "shahid vip", "osn", "osn+", "starzplay arabia", "watch it", "jawwy tv",
        "blutv", "exxen", "tod", "gain", "puhutv", "trt", "atv", "kanal d", "star tv",
        "viaplay", "svt", "svt play", "tv4", "nrk", "nrk tv", "dr", "drtv", "yle", "yle areena",
        "nos", "npo", "npo start", "videoland", "rtl xl", "vrt", "vtm", "streamz",
        "tou.tv", "ici tou.tv", "club illico", "tva", "tva+", "canal vie", "noovo",
        "canela", "canela.tv", "prensario", "blim", "claro video", "mercado play",
        "cine.ar", "dgo", "directv go", "las estrellas", "canal 5", "imagen television",
        "polsat", "tvn", "player.pl", "tvp", "ceska televize", "novaplus", "voyo", "kinopoisk", "ivi", "okko"
    )

    private val NON_ENGLISH_PRIMARY_KEYWORDS = listOf(
        "español", "espanol", "latino", "français", "francais", "deutsch", "italiano",
        "português", "portugues", "hindi", "tamil", "telugu", "malayalam", "punjabi",
        "bengali", "marathi", "arabic", "turkish", "korean", "japanese", "mandarin",
        "cantonese", "thai", "vietnamese", "russian", "polish", "dutch", "swedish",
        "norwegian", "danish", "finnish", "greek", "hebrew", "telemundo", "univision",
        "globoplay", "atresplayer", "movistar", "raiplay", "shahid", "zee5", "sonyliv"
    )

    fun isEnglishPrimaryService(rawName: String): Boolean {
        val cleaned = rawName.trim()
        if (cleaned.isEmpty()) return false
        val low = cleaned.lowercase(Locale.US).replace(Regex("\\s+"), " ")
        if (low in IGNORED_DYNAMIC_NAMES) return false
        // Exclude non-Latin script network/service names (CJK, Cyrillic, Arabic, Devanagari, Hangul, Thai, etc.)
        if (cleaned.any { ch -> ch.code > 0x024F && ch != '’' && ch != '‘' && ch != '–' && ch != '—' && ch != '•' }) {
            return false
        }
        if (low in NON_ENGLISH_PRIMARY_EXACT) return false
        if (NON_ENGLISH_PRIMARY_KEYWORDS.any { kw -> low.contains(kw) }) return false
        return true
    }

    fun canonicalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase(Locale.US)
            .replace(Regex("\\s+"), " ")
        if (lower in HALLMARK_FAMILY_ALIASES || lower.startsWith("hallmark")) {
            return "Hallmark"
        }
        return when (lower) {
            "netflix", "netflix basic with ads", "netflix standard with ads", "netflix kids" -> "Netflix"
            "disney+", "disney plus", "disneyplus", "disney+ hotstar", "disney channel", "disney xd" -> "Disney+"
            "amazon", "amazon prime", "amazon prime video", "prime", "prime video", "amazon studios", "amazon video", "amazon prime video with ads" -> "Prime"
            "crunchyroll", "crunchyroll amazon channel" -> "Crunchyroll"
            "paramount+", "paramount plus", "paramountplus", "paramount+ with showtime", "paramount+ amazon channel", "paramount plus apple tv channel", "cbs all access" -> "Paramount+"
            "apple", "apple tv", "apple tv+", "appletv+", "apple tv plus" -> "Apple"
            "peacock", "peacock premium", "peacock premium plus", "peacock tv" -> "Peacock"
            "hulu" -> "Hulu"
            "showtime", "sho", "showtime amazon channel", "showtime apple tv channel" -> "Showtime"
            "starz", "starz play", "starz amazon channel", "starz apple tv channel" -> "Starz"
            "angel", "angel studios" -> "Angel"
            "cbs" -> "CBS"
            "nbc" -> "NBC"
            "abc" -> "ABC"
            "espn", "espn+", "espn plus" -> "ESPN"
            "pbs", "pbs kids", "pbs masterpiece", "pbs amazon channel" -> "PBS"
            "cw", "the cw" -> "CW"
            "fox", "fox broadcasting", "fox broadcasting company" -> "Fox"
            "max", "hbo max", "hbomax", "max amazon channel" -> "Max"
            "hbo" -> "HBO"
            "usa", "usa netw", "usa network" -> "USA Network"
            "fx" -> "FX"
            "fxx" -> "FXX"
            "amc" -> "AMC"
            "amc+", "amc plus", "amc+ amazon channel" -> "AMC+"
            "syfy" -> "Syfy"
            "tnt" -> "TNT"
            "tbs" -> "TBS"
            "bravo" -> "Bravo"
            "bbc", "bbc one", "bbc two" -> "BBC"
            "bbc america" -> "BBC America"
            "mgm+", "mgm plus", "epix", "mgm+ amazon channel" -> "MGM+"
            "tubi", "tubi tv" -> "Tubi"
            "roku", "the roku channel" -> "The Roku Channel"
            "pluto", "pluto tv" -> "Pluto TV"
            "freevee", "amazon freevee" -> "Freevee"
            "plex", "plex channel" -> "Plex"
            "shudder", "shudder amazon channel" -> "Shudder"
            "britbox", "britbox amazon channel" -> "BritBox"
            "acorn", "acorn tv", "acorn tv amazon channel" -> "Acorn TV"
            "discovery+", "discovery plus", "discovery+ amazon channel" -> "Discovery+"
            "lifetime", "lifetime movie club" -> "Lifetime"
            "a&e", "ae" -> "A&E"
            "history", "history channel" -> "History"
            "freeform" -> "Freeform"
            "comedy central" -> "Comedy Central"
            "nickelodeon", "nick" -> "Nickelodeon"
            "cartoon network", "adult swim" -> "Cartoon Network"
            "bet", "bet+" -> "BET+"
            "ifc", "ifc films unlimited" -> "IFC"
            "sundance", "sundance now" -> "Sundance Now"
            "mubi" -> "MUBI"
            "criterion", "criterion channel" -> "Criterion Channel"
            "great american family", "great american pure flix", "pure flix" -> "Great American Family"
            else -> trimmed
        }
    }

    fun slugFor(serviceName: String): String =
        canonicalize(serviceName)
            .lowercase(Locale.US)
            .replace("+", "_plus")
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')

    /**
     * Resolves the single primary English-language originating streaming service or broadcast network
     * for display on hero bars and the Calendar item info pane.
     */
    fun resolveOriginatingService(
        services: Collection<String>,
        networks: Collection<String> = emptyList()
    ): String {
        val orderedCandidates = buildList {
            addAll(networks)
            addAll(services)
        }
        for (raw in orderedCandidates) {
            if (!isEnglishPrimaryService(raw)) continue
            val canonical = canonicalize(raw)
            if (canonical.isNotBlank() && isEnglishPrimaryService(canonical)) {
                return canonical
            }
        }
        return ""
    }

    /**
     * Splits English-primary streaming services into `(favoritesAlphabetical, othersAlphabetical)`
     * using the active profile's user-managed [favoriteServices] list (defaulting to
     * [DEFAULT_FAVORITE_SERVICES]). Both lists are strictly alphabetical and exclude
     * non-English primary services.
     */
    fun splitFavoritesAndOthers(
        dynamicNames: Collection<String>,
        favoriteServices: Collection<String> = DEFAULT_FAVORITE_SERVICES
    ): Pair<List<String>, List<String>> {
        val normalizedFavorites = favoriteServices
            .map { canonicalize(it) }
            .filter { it.isNotBlank() && isEnglishPrimaryService(it) }
            .distinctBy { it.lowercase(Locale.US) }
            .sortedBy { it.lowercase(Locale.US) }

        val favLower = normalizedFavorites.map { it.lowercase(Locale.US) }.toSet()

        val extras = dynamicNames
            .filter { isEnglishPrimaryService(it) }
            .map { canonicalize(it) }
            .filter { name ->
                val low = name.lowercase(Locale.US)
                name.isNotBlank() &&
                    isEnglishPrimaryService(name) &&
                    low !in IGNORED_DYNAMIC_NAMES &&
                    low !in favLower
            }
            .distinctBy { it.lowercase(Locale.US) }
            .sortedBy { it.lowercase(Locale.US) }

        return normalizedFavorites to extras
    }

    /**
     * Compatibility helper delegating to [splitFavoritesAndOthers] with [DEFAULT_FAVORITE_SERVICES].
     */
    fun splitAvailableOptions(dynamicNames: Collection<String>): Pair<List<String>, List<String>> =
        splitFavoritesAndOthers(dynamicNames = dynamicNames, favoriteServices = DEFAULT_FAVORITE_SERVICES)

    fun buildAvailableOptions(
        dynamicNames: Collection<String>,
        favoriteServices: Collection<String> = DEFAULT_FAVORITE_SERVICES
    ): List<String> {
        val (favorites, extras) = splitFavoritesAndOthers(dynamicNames, favoriteServices)
        return favorites + extras
    }

    /**
     * Multi-select OR predicate: returns true if [selectedServices] is empty, or if any entry
     * in [itemServices] or [itemNetworks] (originating service + US availability) matches ANY
     * selected canonical service (including full Hallmark family aggregation).
     */
    fun matchesAny(
        itemServices: Collection<String>,
        itemNetworks: Collection<String>,
        selectedServices: Collection<String>
    ): Boolean {
        if (selectedServices.isEmpty()) return true
        val wanted = selectedServices
            .map { canonicalize(it).lowercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toSet()
        if (wanted.isEmpty()) return true

        val itemTokens = (itemServices.asSequence() + itemNetworks.asSequence())
            .map { canonicalize(it).lowercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toSet()
        if (itemTokens.isEmpty()) return false

        return wanted.any { target ->
            target in itemTokens || itemTokens.any { token ->
                (target.length >= 4 && token.contains(target)) ||
                    (token.length >= 4 && target.contains(token))
            }
        }
    }
}

/**
 * Canonical Filter options for Simple & Advanced filter rows.
 */
object TraktFilterOptions {
    val WATCHED_OPTIONS: List<WatchedFilterMode> = WatchedFilterMode.ORDERED_OPTIONS
    val CAM_OPTIONS: List<CamFilterMode> = CamFilterMode.ORDERED_OPTIONS

    /**
     * Release Date presets:
     * Any -> Recent (past 24 months) -> 2020s -> 2010s -> 2000s -> 1990s -> 1980s -> <1980
     */
    val RELEASE_DATES: List<Triple<String?, String, Pair<Int?, Int?>>> = listOf(
        Triple(null, "Any", null to null),
        Triple("recent", "Recent", null to null),
        Triple("2020s", "2020s", 2020 to 2029),
        Triple("2010s", "2010s", 2010 to 2019),
        Triple("2000s", "2000s", 2000 to 2009),
        Triple("1990s", "1990s", 1990 to 1999),
        Triple("1980s", "1980s", 1980 to 1989),
        Triple("classic", "<1980", null to 1979)
    )

    val DECADES: List<Triple<String?, String, Pair<Int?, Int?>>> = RELEASE_DATES

    val RUNTIMES: List<Triple<String?, String, Pair<Int?, Int?>>> = listOf(
        Triple(null, "Any", null to null),
        Triple("short", "< 30m", 0 to 30),
        Triple("episode", "30–60m", 30 to 60),
        Triple("feature", "60–120m", 60 to 120),
        Triple("epic", "120m+", 120 to null)
    )

    val CERTIFICATIONS: List<Pair<String?, String>> = listOf(
        null to "Any",
        "G" to "G",
        "PG" to "PG",
        "PG-13" to "PG-13",
        "R" to "R",
        "TV-PG" to "TV-PG",
        "TV-14" to "TV-14",
        "TV-MA" to "TV-MA"
    )

    val REGIONS: List<Pair<String?, String>> = listOf(
        null to "Global",
        "US" to "United States",
        "GB" to "United Kingdom",
        "CA" to "Canada",
        "AU" to "Australia",
        "JP" to "Japan",
        "KR" to "South Korea",
        "FR" to "France",
        "DE" to "Germany"
    )

    val STATUSES: List<Pair<String?, String>> = listOf(
        null to "Any",
        "returning" to "Returning",
        "ended" to "Ended",
        "in_production" to "In Production",
        "released" to "Released",
        "upcoming" to "Upcoming"
    )

    fun decadeBounds(decadeKey: String?): Pair<Int?, Int?> =
        RELEASE_DATES.firstOrNull { it.first == decadeKey }?.third ?: (null to null)

    fun releaseDateLabel(key: String?): String =
        RELEASE_DATES.firstOrNull { it.first == key }?.second ?: "Any"

    fun decadeLabel(key: String?): String = releaseDateLabel(key)

    fun regionLabel(key: String?): String =
        REGIONS.firstOrNull { it.first == key }?.second ?: "Global"

    fun statusLabel(key: String?): String =
        STATUSES.firstOrNull { it.first == key }?.second ?: "Any"

    /**
     * Computes ISO YYYY-MM-DD cutoff date exactly 24 months prior to [todayIso].
     */
    fun recent24MonthsCutoffIso(todayIso: String = todayIsoDate()): String {
        val parts = todayIso.take(10).split("-")
        val y = parts.getOrNull(0)?.toIntOrNull() ?: return "2024-01-01"
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: 1
        val d = parts.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 31) ?: 1
        val cutoffYear = y - 2
        val maxDayInMonth = when (m) {
            2 -> if ((cutoffYear % 4 == 0 && cutoffYear % 100 != 0) || cutoffYear % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return String.format(Locale.US, "%04d-%02d-%02d", cutoffYear, m, d.coerceAtMost(maxDayInMonth))
    }

    fun isWithinRecent24Months(
        releaseDateIso: String?,
        year: Int?,
        todayIso: String = todayIsoDate()
    ): Boolean {
        val cutoffIso = recent24MonthsCutoffIso(todayIso)
        val cleanDate = releaseDateIso?.trim()?.take(10).orEmpty()
        if (cleanDate.length == 10 && cleanDate[4] == '-' && cleanDate[7] == '-') {
            return cleanDate >= cutoffIso && cleanDate <= todayIso
        }
        val cutoffYear = cutoffIso.take(4).toIntOrNull() ?: return false
        val todayYear = todayIso.take(4).toIntOrNull() ?: return false
        return year != null && year in cutoffYear..todayYear
    }

    fun todayIsoDate(): String {
        val cal = java.util.Calendar.getInstance()
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }
}

data class EmberFilters(
    val type: String? = "show",
    val genres: List<String> = emptyList(),
    val allGenres: Boolean = false,
    val langs: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val networks: List<String> = emptyList(),
    val networkGroups: List<String> = emptyList(),
    val yearMin: Int? = null,
    val yearMax: Int? = null,
    val imdbMin: Double? = null,
    val imdbMax: Double? = null,
    val rtMin: Int? = null,
    val votesMin: Int? = null,
    val fourK: Boolean = false,
    val hideCam: Boolean = true,
    val sort: String? = null,
    val sortDirection: EmberSortDirection? = null,
    // Simple & Advanced Filter Extensions
    val availability: String? = null,
    val decade: String? = null, // Release Date preset ("recent", "2020s", ..., "classic")
    val runtimeMin: Int? = null,
    val runtimeMax: Int? = null,
    val certification: String? = null,
    val region: String? = null,
    val status: String? = null,
    // 0–10 TMDB rating scale filter (legacy traktRatingMin/Max preserved for JSON fallback)
    val tmdbRatingMin: Double? = null,
    val tmdbRatingMax: Double? = null,
    val traktRatingMin: Double? = null,
    val traktRatingMax: Double? = null,
    // Default Watched filter: Hide Watched; Default CAM Releases filter: Hide CAM
    val watchedFilter: WatchedFilterMode? = WatchedFilterMode.HIDE_WATCHED,
    val showWatched: Boolean = false,
    val showWatchlisted: Boolean = true,
    val camFilter: CamFilterMode? = CamFilterMode.HIDE_CAM,
    // PARENTAL GUIDANCE section: 5 dual-thumb sliders rated 0..10
    val pgSexNudity: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgViolenceGore: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgProfanity: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgAlcoholDrugsSmoking: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgFrighteningIntense: ParentalGuidanceRange = ParentalGuidanceRange.ANY
) {
    val effectiveWatchedFilter: WatchedFilterMode
        get() = watchedFilter ?: if (showWatched) WatchedFilterMode.SHOW_WATCHED else WatchedFilterMode.HIDE_WATCHED

    val effectiveCamFilter: CamFilterMode
        get() = camFilter ?: if (hideCam) CamFilterMode.HIDE_CAM else CamFilterMode.SHOW_ALL

    val effectiveTmdbRatingMin: Double?
        get() = tmdbRatingMin ?: traktRatingMin

    val effectiveTmdbRatingMax: Double?
        get() = tmdbRatingMax ?: traktRatingMax

    val activeSortOption: EmberSortOption?
        get() = EmberSortOption.fromKey(sort)

    val effectiveSortDirection: EmberSortDirection
        get() = sortDirection ?: activeSortOption?.defaultDirection ?: EmberSortDirection.DESC

    fun withWatchedFilter(mode: WatchedFilterMode): EmberFilters = copy(
        watchedFilter = mode,
        showWatched = mode != WatchedFilterMode.HIDE_WATCHED
    )

    fun withCamFilter(mode: CamFilterMode): EmberFilters = copy(
        camFilter = mode,
        hideCam = mode == CamFilterMode.HIDE_CAM
    )

    /**
     * Clicking an inactive sort selects it with its default direction (ASC for Alphabetical,
     * DESC for all other sort options). Clicking the active sort reverses its direction.
     */
    fun toggleSort(option: EmberSortOption): EmberFilters =
        if (activeSortOption == option) {
            copy(
                sort = option.key,
                sortDirection = effectiveSortDirection.reversed()
            )
        } else {
            copy(
                sort = option.key,
                sortDirection = option.defaultDirection
            )
        }

    fun clearSort(): EmberFilters = copy(sort = null, sortDirection = null)

    val hasParentalGuidanceFilters: Boolean
        get() = pgSexNudity.isActive ||
            pgViolenceGore.isActive ||
            pgProfanity.isActive ||
            pgAlcoholDrugsSmoking.isActive ||
            pgFrighteningIntense.isActive

    val advancedFilterCount: Int
        get() = listOf(
            genres.isNotEmpty(),
            langs.isNotEmpty(),
            services.isNotEmpty(),
            networks.isNotEmpty() || networkGroups.isNotEmpty(),
            yearMin != null || yearMax != null || decade != null,
            imdbMin != null || imdbMax != null,
            rtMin != null,
            votesMin != null,
            fourK,
            effectiveCamFilter != CamFilterMode.HIDE_CAM,
            activeSortOption != null,
            runtimeMin != null || runtimeMax != null,
            certification != null,
            region != null,
            status != null,
            effectiveTmdbRatingMin != null || effectiveTmdbRatingMax != null,
            effectiveWatchedFilter != WatchedFilterMode.HIDE_WATCHED,
            !showWatchlisted,
            pgSexNudity.isActive,
            pgViolenceGore.isActive,
            pgProfanity.isActive,
            pgAlcoholDrugsSmoking.isActive,
            pgFrighteningIntense.isActive
        ).count { it }

    val activeFilterCount: Int
        get() = advancedFilterCount

    fun matchesCamPolicy(card: EmberCard): Boolean = when (effectiveCamFilter) {
        CamFilterMode.SHOW_ALL -> true
        CamFilterMode.HIDE_CAM -> !card.isCamRelease
        CamFilterMode.CAM_ONLY -> card.isCamRelease
    }

    fun effectiveYearBounds(): Pair<Int?, Int?> {
        if (yearMin != null || yearMax != null) return yearMin to yearMax
        if (decade == "recent") return null to null
        return TraktFilterOptions.decadeBounds(decade)
    }

    fun summaryTags(): List<String> = buildList {
        when (type) {
            "show" -> add("Shows")
            "movie" -> add("Movies")
            else -> add("All")
        }
        activeSortOption?.let { opt ->
            add("${opt.shortLabel} ${effectiveSortDirection.arrowSymbol}")
        }
        if (services.isNotEmpty()) {
            add(
                if (services.size <= 2) services.joinToString(", ")
                else "Services (${services.size})"
            )
        }
        if (genres.isNotEmpty()) add(genres.joinToString(", "))
        decade?.let { add(TraktFilterOptions.releaseDateLabel(it)) }
        if (yearMin != null || yearMax != null) {
            add("${yearMin ?: 1950}–${yearMax ?: 2026}")
        }
        if (runtimeMin != null || runtimeMax != null) {
            add("${runtimeMin ?: 0}–${runtimeMax ?: 240}m")
        }
        certification?.let { add(it) }
        region?.let { add(it) }
        status?.let { add(TraktFilterOptions.statusLabel(it)) }
        effectiveTmdbRatingMin?.let { min ->
            val max = effectiveTmdbRatingMax
            add(
                if (max != null && max < 10.0) {
                    "TMDB ${String.format(Locale.US, "%.1f–%.1f", min, max)}"
                } else {
                    "TMDB ${String.format(Locale.US, "%.1f+", min)}"
                }
            )
        }
        imdbMin?.let { add("IMDb ${String.format(Locale.US, "%.1f+", it)}") }
        if (fourK) add("4K")
        when (effectiveCamFilter) {
            CamFilterMode.HIDE_CAM -> add("Hide CAM")
            CamFilterMode.CAM_ONLY -> add("CAM Only")
            CamFilterMode.SHOW_ALL -> add("Show CAM")
        }
        when (effectiveWatchedFilter) {
            WatchedFilterMode.HIDE_WATCHED -> add(WatchedFilterMode.HIDE_WATCHED.label)
            WatchedFilterMode.SHOW_ONLY_WATCHED -> add(WatchedFilterMode.SHOW_ONLY_WATCHED.label)
            WatchedFilterMode.SHOW_WATCHED -> add(WatchedFilterMode.SHOW_WATCHED.label)
        }
        if (!showWatchlisted) add("Hide Watchlisted")
        if (hasParentalGuidanceFilters) add("Parental Guidance")
    }

    fun toJson(): String {
        val obj = org.json.JSONObject()
        type?.let { obj.put("type", it) } ?: obj.put("type", org.json.JSONObject.NULL)
        obj.put("genres", org.json.JSONArray(genres))
        obj.put("allGenres", allGenres)
        obj.put("langs", org.json.JSONArray(langs))
        obj.put("services", org.json.JSONArray(services))
        obj.put("networks", org.json.JSONArray(networks))
        obj.put("networkGroups", org.json.JSONArray(networkGroups))
        yearMin?.let { obj.put("yearMin", it) }
        yearMax?.let { obj.put("yearMax", it) }
        imdbMin?.let { obj.put("imdbMin", it) }
        imdbMax?.let { obj.put("imdbMax", it) }
        rtMin?.let { obj.put("rtMin", it) }
        votesMin?.let { obj.put("votesMin", it) }
        obj.put("fourK", fourK)
        obj.put("hideCam", effectiveCamFilter == CamFilterMode.HIDE_CAM)
        sort?.let { obj.put("sort", it) }
        sortDirection?.let { obj.put("sortDirection", it.key) }
        decade?.let { obj.put("decade", it) }
        runtimeMin?.let { obj.put("runtimeMin", it) }
        runtimeMax?.let { obj.put("runtimeMax", it) }
        certification?.let { obj.put("certification", it) }
        region?.let { obj.put("region", it) }
        status?.let { obj.put("status", it) }
        effectiveTmdbRatingMin?.let { obj.put("tmdbRatingMin", it) }
        effectiveTmdbRatingMax?.let { obj.put("tmdbRatingMax", it) }
        obj.put("watchedFilter", effectiveWatchedFilter.key)
        obj.put("camFilter", effectiveCamFilter.key)
        obj.put("showWatched", effectiveWatchedFilter != WatchedFilterMode.HIDE_WATCHED)
        obj.put("showWatchlisted", showWatchlisted)
        fun putPg(key: String, r: ParentalGuidanceRange) {
            obj.put("${key}_min", r.min)
            obj.put("${key}_max", r.max)
        }
        putPg("pgSexNudity", pgSexNudity)
        putPg("pgViolenceGore", pgViolenceGore)
        putPg("pgProfanity", pgProfanity)
        putPg("pgAlcoholDrugsSmoking", pgAlcoholDrugsSmoking)
        putPg("pgFrighteningIntense", pgFrighteningIntense)
        return obj.toString()
    }

    fun params(query: String, page: Int): List<Pair<String, String>> = buildList {
        if (query.isNotBlank()) add("q" to query.trim())
        type?.let { add("type" to it) }
        if (genres.isNotEmpty()) add("genre" to genres.joinToString(","))
        if (allGenres && genres.size > 1) add("genre_mode" to "all")
        if (langs.isNotEmpty()) add("lang" to langs.joinToString(","))
        if (services.isNotEmpty()) add("service" to services.joinToString(","))
        if (networks.isNotEmpty()) add("network" to networks.joinToString(","))
        if (networkGroups.isNotEmpty()) add("network_group" to networkGroups.joinToString(","))
        val (effYearMin, effYearMax) = effectiveYearBounds()
        effYearMin?.let { add("year_min" to it.toString()) }
        effYearMax?.let { add("year_max" to it.toString()) }
        val effImdbMin = imdbMin ?: effectiveTmdbRatingMin
        effImdbMin?.let { add("imdb_min" to (if (it % 1.0 == 0.0) it.toInt().toString() else it.toString())) }
        rtMin?.let { add("rt_min" to it.toString()) }
        votesMin?.let { add("votes_min" to it.toString()) }
        if (fourK) add("quality" to "4k")
        if (effectiveCamFilter == CamFilterMode.HIDE_CAM) add("hide_cam" to "1")
        val apiSort = when (activeSortOption) {
            EmberSortOption.RELEASE_DATE -> "year"
            EmberSortOption.ALPHABETICAL -> "title"
            EmberSortOption.IMDB_RATING -> "imdb"
            EmberSortOption.ROTTEN_TOMATOES -> "rt"
            EmberSortOption.META_RATING -> "imdb"
            null -> sort ?: if (query.isBlank()) "popular" else "relevance"
        }
        add("sort" to apiSort)
        if (page > 1) add("page" to page.toString())
    }

    companion object {
        fun fromJson(raw: String?): EmberFilters? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
            return runCatching {
                val obj = org.json.JSONObject(trimmed)
                fun listOfStrings(key: String): List<String> {
                    val arr = obj.optJSONArray(key) ?: return emptyList()
                    return buildList {
                        for (i in 0 until arr.length()) {
                            val v = arr.optString(i).trim()
                            if (v.isNotEmpty()) add(v)
                        }
                    }
                }
                fun optIntOrNull(key: String): Int? = if (obj.has(key) && !obj.isNull(key)) obj.optInt(key) else null
                fun optDoubleOrNull(key: String): Double? = if (obj.has(key) && !obj.isNull(key)) obj.optDouble(key).takeIf { !it.isNaN() } else null
                fun optStrOrNull(key: String): String? = if (obj.has(key) && !obj.isNull(key)) obj.optString(key).trim().takeIf { it.isNotEmpty() } else null
                fun readPg(key: String): ParentalGuidanceRange {
                    val lo = optIntOrNull("${key}_min") ?: 0
                    val hi = optIntOrNull("${key}_max") ?: 10
                    return ParentalGuidanceRange(lo, hi).normalized()
                }
                val parsedType = if (obj.has("type")) {
                    if (obj.isNull("type")) null else obj.optString("type").takeIf { it == "show" || it == "movie" }
                } else "show"

                val parsedWatchedFilter = WatchedFilterMode.fromKey(optStrOrNull("watchedFilter"))
                    ?: if (obj.has("showWatched")) {
                        if (obj.optBoolean("showWatched", false)) WatchedFilterMode.SHOW_WATCHED else WatchedFilterMode.HIDE_WATCHED
                    } else {
                        WatchedFilterMode.HIDE_WATCHED
                    }
                val parsedCamFilter = CamFilterMode.fromKey(optStrOrNull("camFilter"))
                    ?: if (obj.has("hideCam")) {
                        if (obj.optBoolean("hideCam", true)) CamFilterMode.HIDE_CAM else CamFilterMode.SHOW_ALL
                    } else {
                        CamFilterMode.HIDE_CAM
                    }
                val parsedHideCam = parsedCamFilter == CamFilterMode.HIDE_CAM
                val parsedShowWatched = parsedWatchedFilter != WatchedFilterMode.HIDE_WATCHED
                val parsedTmdbMin = optDoubleOrNull("tmdbRatingMin") ?: optDoubleOrNull("traktRatingMin")
                val parsedTmdbMax = optDoubleOrNull("tmdbRatingMax") ?: optDoubleOrNull("traktRatingMax")

                EmberFilters(
                    type = parsedType,
                    genres = listOfStrings("genres"),
                    allGenres = obj.optBoolean("allGenres", false),
                    langs = listOfStrings("langs"),
                    services = listOfStrings("services"),
                    networks = listOfStrings("networks"),
                    networkGroups = listOfStrings("networkGroups"),
                    yearMin = optIntOrNull("yearMin"),
                    yearMax = optIntOrNull("yearMax"),
                    imdbMin = optDoubleOrNull("imdbMin"),
                    imdbMax = optDoubleOrNull("imdbMax"),
                    rtMin = optIntOrNull("rtMin"),
                    votesMin = optIntOrNull("votesMin"),
                    fourK = obj.optBoolean("fourK", false),
                    hideCam = parsedHideCam,
                    sort = optStrOrNull("sort"),
                    sortDirection = EmberSortDirection.fromKey(optStrOrNull("sortDirection")),
                    availability = null,
                    decade = optStrOrNull("decade"),
                    runtimeMin = optIntOrNull("runtimeMin"),
                    runtimeMax = optIntOrNull("runtimeMax"),
                    certification = optStrOrNull("certification"),
                    region = optStrOrNull("region"),
                    status = optStrOrNull("status"),
                    tmdbRatingMin = parsedTmdbMin,
                    tmdbRatingMax = parsedTmdbMax,
                    traktRatingMin = null,
                    traktRatingMax = null,
                    watchedFilter = parsedWatchedFilter,
                    showWatched = parsedShowWatched,
                    showWatchlisted = obj.optBoolean("showWatchlisted", true),
                    camFilter = parsedCamFilter,
                    pgSexNudity = readPg("pgSexNudity"),
                    pgViolenceGore = readPg("pgViolenceGore"),
                    pgProfanity = readPg("pgProfanity"),
                    pgAlcoholDrugsSmoking = readPg("pgAlcoholDrugsSmoking"),
                    pgFrighteningIntense = readPg("pgFrighteningIntense")
                )
            }.getOrNull()
        }

        fun fromQuery(qs: String): EmberFilters {
            if (qs.isBlank()) return EmberFilters()
            val p = qs.split("&").mapNotNull { kv ->
                val i = kv.indexOf('=')
                if (i <= 0) null else runCatching {
                    URLDecoder.decode(kv.substring(0, i), "UTF-8") to URLDecoder.decode(kv.substring(i + 1), "UTF-8")
                }.getOrNull()
            }.toMap()
            fun csv(k: String) = p[k]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
            val hideCamRaw = p["hide_cam"]?.lowercase(Locale.ROOT)
            val hideCam = if (hideCamRaw == null) true else (hideCamRaw == "1" || hideCamRaw == "true")
            return EmberFilters(
                type = p["type"]?.takeIf { it == "movie" || it == "show" },
                genres = csv("genre"),
                allGenres = p["genre_mode"] == "all",
                langs = csv("lang"),
                services = csv("service"),
                networks = csv("network"),
                networkGroups = csv("network_group"),
                yearMin = p["year_min"]?.toIntOrNull(),
                yearMax = p["year_max"]?.toIntOrNull(),
                imdbMin = p["imdb_min"]?.toDoubleOrNull(),
                rtMin = p["rt_min"]?.toIntOrNull(),
                votesMin = p["votes_min"]?.toIntOrNull(),
                fourK = p["quality"]?.lowercase(Locale.ROOT) == "4k",
                hideCam = hideCam,
                camFilter = if (hideCam) CamFilterMode.HIDE_CAM else CamFilterMode.SHOW_ALL,
                sort = p["sort"]?.takeIf { s -> EmberSortOption.fromKey(s) != null || EmberSorts.all.any { it.first == s } }
            )
        }
    }
}

/**
 * Saved dynamic filter preset exposed automatically under the main "Lists" menu item.
 */
data class SmartFilterList(
    val id: String,
    val name: String,
    val filters: EmberFilters,
    val showOnHome: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val homeRailId: String get() = "$RAIL_ID_PREFIX$id"

    fun toJsonObject(): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", id)
        put("name", name)
        put("filters", org.json.JSONObject(filters.toJson()))
        put("showOnHome", showOnHome)
        put("createdAtMs", createdAtMs)
        put("updatedAtMs", updatedAtMs)
    }

    companion object {
        const val RAIL_ID_PREFIX = "smart_list:"

        fun isSmartListRailId(railId: String): Boolean = railId.startsWith(RAIL_ID_PREFIX)

        fun smartListIdFromRailId(railId: String): String? =
            if (railId.startsWith(RAIL_ID_PREFIX)) railId.removePrefix(RAIL_ID_PREFIX) else null

        fun encodeListJson(lists: List<SmartFilterList>): String {
            val arr = org.json.JSONArray()
            lists.forEach { arr.put(it.toJsonObject()) }
            return arr.toString()
        }

        fun decodeListJson(raw: String?): List<SmartFilterList> {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() || !trimmed.startsWith("[")) return emptyList()
            return runCatching {
                val arr = org.json.JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val name = obj.optString("name").trim()
                        if (id.isEmpty() || name.isEmpty()) continue
                        val fObj = obj.optJSONObject("filters")?.toString()
                        val filters = EmberFilters.fromJson(fObj) ?: EmberFilters(type = null)
                        add(
                            SmartFilterList(
                                id = id,
                                name = name,
                                filters = filters,
                                showOnHome = obj.optBoolean("showOnHome", false),
                                createdAtMs = obj.optLong("createdAtMs", 0L),
                                updatedAtMs = obj.optLong("updatedAtMs", 0L)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Pure filtering and sorting engine applying Search queries and all Simple/Advanced [EmberFilters]
 * consistently across the 11 curated home rails, Smart Lists, watchlists, and catalog results.
 */
object EmberCardFilterEngine {
    fun matches(
        card: EmberCard,
        query: String = "",
        filters: EmberFilters = EmberFilters(),
        watchedKeys: Set<String> = emptySet(),
        watchlistedKeys: Set<String> = emptySet(),
        todayIso: String = TraktFilterOptions.todayIsoDate()
    ): Boolean {
        if (!filters.matchesCamPolicy(card)) return false

        when (filters.type) {
            "show" -> if (!card.isShow) return false
            "movie" -> if (card.isShow) return false
        }

        // Top Watched 3-option filter (Hide Watched / Show Watched / Show Only Watched) & Watchlisted toggle
        val mediaKey = card.toProgressMediaKey()
        val isCardWatched = mediaKey in watchedKeys || card.key in watchedKeys
        when (filters.effectiveWatchedFilter) {
            WatchedFilterMode.HIDE_WATCHED -> if (isCardWatched) return false
            WatchedFilterMode.SHOW_ONLY_WATCHED -> if (!isCardWatched) return false
            WatchedFilterMode.SHOW_WATCHED -> Unit
        }
        if (!filters.showWatchlisted && (mediaKey in watchlistedKeys || card.key in watchlistedKeys)) {
            return false
        }

        val cleanQuery = query.trim().lowercase(Locale.US)
        if (cleanQuery.isNotEmpty()) {
            val matchesTitle = card.title.lowercase(Locale.US).contains(cleanQuery)
            val matchesGenre = card.genres.any { it.lowercase(Locale.US).contains(cleanQuery) }
            val matchesYear = card.year?.toString()?.contains(cleanQuery) == true
            val matchesStatus = card.catalogStatus?.lowercase(Locale.US)?.contains(cleanQuery) == true
            if (!matchesTitle && !matchesGenre && !matchesYear && !matchesStatus) {
                return false
            }
        }

        if (filters.services.isNotEmpty()) {
            if (!StreamingServiceCatalog.matchesAny(
                    itemServices = card.services,
                    itemNetworks = card.networks,
                    selectedServices = filters.services
                )
            ) {
                return false
            }
        }

        if (filters.genres.isNotEmpty()) {
            val cardGenres = card.genres.map { it.trim().lowercase(Locale.US) }.toSet()
            val wanted = filters.genres.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
            if (wanted.isNotEmpty()) {
                val ok = if (filters.allGenres) {
                    wanted.all { g -> cardGenres.any { it == g || it.contains(g) || g.contains(it) } }
                } else {
                    wanted.any { g -> cardGenres.any { it == g || it.contains(g) || g.contains(it) } }
                }
                if (!ok) return false
            }
        }

        if (filters.langs.isNotEmpty() && !card.lang.isNullOrBlank()) {
            val langNorm = card.lang.trim().lowercase(Locale.US)
            if (filters.langs.none { it.trim().lowercase(Locale.US) == langNorm }) {
                return false
            }
        }

        // Release Date ("recent" = past 24 months) or Decade / Released year range
        if (filters.decade == "recent" && filters.yearMin == null && filters.yearMax == null) {
            if (!TraktFilterOptions.isWithinRecent24Months(card.releaseDate, card.year, todayIso)) {
                return false
            }
        } else {
            val (effYearMin, effYearMax) = filters.effectiveYearBounds()
            effYearMin?.let { minY ->
                val y = card.year ?: card.releaseDate?.take(4)?.toIntOrNull() ?: return false
                if (y < minY) return false
            }
            effYearMax?.let { maxY ->
                val y = card.year ?: card.releaseDate?.take(4)?.toIntOrNull() ?: return false
                if (y > maxY) return false
            }
        }

        // Runtime range (minutes)
        filters.runtimeMin?.let { minRt ->
            val rt = card.runtime
            if (rt != null && rt > 0 && rt < minRt) return false
        }
        filters.runtimeMax?.let { maxRt ->
            val rt = card.runtime
            if (rt != null && rt > 0 && rt > maxRt) return false
        }

        // Status filter (Advanced Filters only)
        when (filters.status) {
            "upcoming" -> {
                if (card.catalogStatus != null && !card.catalogStatus.equals("Coming Soon", ignoreCase = true)) {
                    return false
                }
            }
            "released" -> {
                if (card.catalogStatus.equals("Coming Soon", ignoreCase = true)) return false
            }
        }

        // 0–10 TMDB Ratings filter (uses TMDB rating, falling back to card.imdb only when tmdbRating is absent)
        val tmdbMin = filters.effectiveTmdbRatingMin
        val tmdbMax = filters.effectiveTmdbRatingMax
        val cardTmdbRating = card.tmdbRating?.takeIf { it > 0.0 } ?: card.imdb?.takeIf { it > 0.0 }
        tmdbMin?.let { minRating ->
            val rating = cardTmdbRating ?: return false
            if (rating < minRating) return false
        }
        tmdbMax?.let { maxRating ->
            if (maxRating < 10.0) {
                val rating = cardTmdbRating ?: return false
                if (rating > maxRating) return false
            }
        }

        // Explicit IMDb range if set separately
        filters.imdbMin?.let { minRating ->
            val rating = card.imdb?.takeIf { it > 0.0 } ?: return false
            if (rating < minRating) return false
        }
        filters.imdbMax?.let { maxRating ->
            if (maxRating < 10.0) {
                val rating = card.imdb?.takeIf { it > 0.0 } ?: return false
                if (rating > maxRating) return false
            }
        }

        filters.rtMin?.let { minRt ->
            val rt = card.rt ?: return false
            if (rt < minRt.toDouble()) return false
        }
        filters.votesMin?.let { minVotes ->
            val votes = card.votes ?: return false
            if (votes < minVotes) return false
        }
        if (filters.fourK) {
            val q = card.quality.orEmpty().uppercase(Locale.US)
            if (!q.contains("4K") && !q.contains("2160") && !q.contains("UHD")) {
                return false
            }
        }

        return true
    }

    private fun normalizedReleaseDateKey(releaseDate: String?, year: Int?): String? {
        val clean = releaseDate?.trim()?.take(10).orEmpty()
        if (clean.length == 10 && clean[4] == '-' && clean[7] == '-') return clean
        if (clean.length >= 4 && clean.take(4).all { it.isDigit() }) return "${clean.take(4)}-01-01"
        return year?.takeIf { it > 0 }?.let { String.format(Locale.US, "%04d-01-01", it) }
    }

    /**
     * Resolves sortable numeric score for IMDb, Rotten Tomatoes, or Meta Rating with strict fallback:
     * 1. Primary score (> 0.0)
     * 2. Trakt rating (> 0.0, scaled x10 for 0–100 RT/Meta scales)
     * 3. null (always pushed to the bottom regardless of ASC/DESC direction)
     */
    internal fun resolveRatingScoreWithTraktFallback(
        option: EmberSortOption,
        imdb: Double?,
        rt: Double?,
        meta: Double?,
        trakt: Double?
    ): Double? {
        val validTrakt = trakt?.takeIf { it > 0.0 }
        return when (option) {
            EmberSortOption.IMDB_RATING -> imdb?.takeIf { it > 0.0 } ?: validTrakt
            EmberSortOption.ROTTEN_TOMATOES -> rt?.takeIf { it > 0.0 } ?: validTrakt?.times(10.0)
            EmberSortOption.META_RATING -> meta?.takeIf { it > 0.0 } ?: validTrakt?.times(10.0)
            else -> null
        }
    }

    fun sortCards(
        cards: List<EmberCard>,
        option: EmberSortOption?,
        direction: EmberSortDirection = option?.defaultDirection ?: EmberSortDirection.DESC
    ): List<EmberCard> {
        if (option == null || cards.size <= 1) return cards
        val comparator: Comparator<EmberCard> = when (option) {
            EmberSortOption.ALPHABETICAL -> {
                val base = compareBy<EmberCard> { it.title.trim().lowercase(Locale.US) }
                if (direction == EmberSortDirection.ASC) base else base.reversed()
            }
            EmberSortOption.RELEASE_DATE -> Comparator { a, b ->
                val da = normalizedReleaseDateKey(a.releaseDate, a.year)
                val db = normalizedReleaseDateKey(b.releaseDate, b.year)
                when {
                    da == null && db == null -> a.title.lowercase(Locale.US).compareTo(b.title.lowercase(Locale.US))
                    da == null -> 1
                    db == null -> -1
                    else -> {
                        val cmp = if (direction == EmberSortDirection.ASC) da.compareTo(db) else db.compareTo(da)
                        if (cmp != 0) cmp else a.title.lowercase(Locale.US).compareTo(b.title.lowercase(Locale.US))
                    }
                }
            }
            EmberSortOption.IMDB_RATING,
            EmberSortOption.ROTTEN_TOMATOES,
            EmberSortOption.META_RATING -> Comparator { a, b ->
                val sa = resolveRatingScoreWithTraktFallback(option, a.imdb, a.rt, a.mc, a.traktRating)
                val sb = resolveRatingScoreWithTraktFallback(option, b.imdb, b.rt, b.mc, b.traktRating)
                when {
                    sa == null && sb == null -> a.title.lowercase(Locale.US).compareTo(b.title.lowercase(Locale.US))
                    sa == null -> 1
                    sb == null -> -1
                    else -> {
                        val cmp = if (direction == EmberSortDirection.ASC) sa.compareTo(sb) else sb.compareTo(sa)
                        if (cmp != 0) cmp else a.title.lowercase(Locale.US).compareTo(b.title.lowercase(Locale.US))
                    }
                }
            }
        }
        return cards.sortedWith(comparator)
    }

    fun filterAndSort(
        cards: List<EmberCard>,
        query: String = "",
        filters: EmberFilters = EmberFilters(),
        watchedKeys: Set<String> = emptySet(),
        watchlistedKeys: Set<String> = emptySet(),
        todayIso: String = TraktFilterOptions.todayIsoDate()
    ): List<EmberCard> {
        val filtered = cards.filter {
            matches(
                card = it,
                query = query,
                filters = filters,
                watchedKeys = watchedKeys,
                watchlistedKeys = watchlistedKeys,
                todayIso = todayIso
            )
        }
        val sortOpt = filters.activeSortOption
        return sortCards(filtered, sortOpt, filters.effectiveSortDirection)
    }

    /**
     * Unified Search & Filter pipeline for Discover and Curated Rail views (including
     * "Recommended"), applying all [EmberFilters] predicates consistently alongside
     * rich metadata text search and full multi-metric sorting.
     */
    fun filterDiscoverItems(
        items: List<com.example.data.repository.CuratedDiscoverItem>,
        query: String = "",
        filters: EmberFilters = EmberFilters(),
        watchedKeys: Set<String> = emptySet(),
        watchlistedKeys: Set<String> = emptySet(),
        todayIso: String = TraktFilterOptions.todayIsoDate()
    ): List<com.example.data.repository.CuratedDiscoverItem> {
        val cleanQuery = query.trim().lowercase(Locale.US)
        val filtered = items.filter { item ->
            val card = item.card
            val itemIsCam = item.isCam || card.isCamRelease
            when (filters.effectiveCamFilter) {
                CamFilterMode.HIDE_CAM -> if (itemIsCam) return@filter false
                CamFilterMode.CAM_ONLY -> if (!itemIsCam) return@filter false
                CamFilterMode.SHOW_ALL -> Unit
            }
            val mergedNetworks = if (item.networks.isNotEmpty()) {
                (card.networks + item.networks).distinct()
            } else {
                card.networks
            }
            val effectiveCard = card.copy(
                isCam = itemIsCam || card.isCam,
                networks = mergedNetworks,
                releaseDate = card.releaseDate?.takeIf { it.isNotBlank() } ?: item.releaseDate.takeIf { it.isNotBlank() },
                imdb = card.imdb ?: item.imdbRating.toDoubleOrNull(),
                rt = card.rt ?: item.rottenTomatoes.filter { it.isDigit() }.toDoubleOrNull(),
                mc = card.mc ?: item.metascore.filter { it.isDigit() }.toDoubleOrNull()
            )
            if (!matches(
                    card = effectiveCard,
                    query = "",
                    filters = filters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = watchlistedKeys,
                    todayIso = todayIso
                )
            ) {
                return@filter false
            }
            val targetCert = filters.certification?.trim()?.lowercase(Locale.US).orEmpty()
            if (targetCert.isNotEmpty() && item.mpaaRating.isNotBlank()) {
                val cert = item.mpaaRating.trim().lowercase(Locale.US)
                if (cert != targetCert) {
                    return@filter false
                }
            }
            if (cleanQuery.isNotEmpty()) {
                val matchesText =
                    card.title.lowercase(Locale.US).contains(cleanQuery) ||
                        item.overview.lowercase(Locale.US).contains(cleanQuery) ||
                        card.genres.any { it.lowercase(Locale.US).contains(cleanQuery) } ||
                        item.networks.any { it.lowercase(Locale.US).contains(cleanQuery) } ||
                        item.sourceReason.lowercase(Locale.US).contains(cleanQuery) ||
                        item.director.lowercase(Locale.US).contains(cleanQuery) ||
                        item.topCast.any { it.lowercase(Locale.US).contains(cleanQuery) } ||
                        card.year?.toString()?.contains(cleanQuery) == true
                if (!matchesText) return@filter false
            }
            true
        }

        val sortOpt = filters.activeSortOption ?: return filtered
        val direction = filters.effectiveSortDirection
        val comparator: Comparator<com.example.data.repository.CuratedDiscoverItem> = when (sortOpt) {
            EmberSortOption.ALPHABETICAL -> {
                val base = compareBy<com.example.data.repository.CuratedDiscoverItem> {
                    it.card.title.trim().lowercase(Locale.US)
                }
                if (direction == EmberSortDirection.ASC) base else base.reversed()
            }
            EmberSortOption.RELEASE_DATE -> Comparator { a, b ->
                val da = normalizedReleaseDateKey(a.card.releaseDate ?: a.releaseDate, a.card.year)
                val db = normalizedReleaseDateKey(b.card.releaseDate ?: b.releaseDate, b.card.year)
                when {
                    da == null && db == null -> a.card.title.lowercase(Locale.US).compareTo(b.card.title.lowercase(Locale.US))
                    da == null -> 1
                    db == null -> -1
                    else -> {
                        val cmp = if (direction == EmberSortDirection.ASC) da.compareTo(db) else db.compareTo(da)
                        if (cmp != 0) cmp else a.card.title.lowercase(Locale.US).compareTo(b.card.title.lowercase(Locale.US))
                    }
                }
            }
            EmberSortOption.IMDB_RATING,
            EmberSortOption.ROTTEN_TOMATOES,
            EmberSortOption.META_RATING -> Comparator { a, b ->
                val sa = resolveRatingScoreWithTraktFallback(
                    option = sortOpt,
                    imdb = a.card.imdb ?: a.imdbRating.toDoubleOrNull(),
                    rt = a.card.rt ?: a.rottenTomatoes.filter { it.isDigit() }.toDoubleOrNull(),
                    meta = a.card.mc ?: a.metascore.filter { it.isDigit() }.toDoubleOrNull(),
                    trakt = a.card.traktRating
                )
                val sb = resolveRatingScoreWithTraktFallback(
                    option = sortOpt,
                    imdb = b.card.imdb ?: b.imdbRating.toDoubleOrNull(),
                    rt = b.card.rt ?: b.rottenTomatoes.filter { it.isDigit() }.toDoubleOrNull(),
                    meta = b.card.mc ?: b.metascore.filter { it.isDigit() }.toDoubleOrNull(),
                    trakt = b.card.traktRating
                )
                when {
                    sa == null && sb == null -> a.card.title.lowercase(Locale.US).compareTo(b.card.title.lowercase(Locale.US))
                    sa == null -> 1
                    sb == null -> -1
                    else -> {
                        val cmp = if (direction == EmberSortDirection.ASC) sa.compareTo(sb) else sb.compareTo(sa)
                        if (cmp != 0) cmp else a.card.title.lowercase(Locale.US).compareTo(b.card.title.lowercase(Locale.US))
                    }
                }
            }
        }
        return filtered.sortedWith(comparator)
    }
}

object EmberSorts {
    val all: List<Pair<String, String>> = EmberSortOption.ORDERED.map { it.key to it.label }

    fun label(key: String?): String =
        EmberSortOption.fromKey(key)?.label ?: "Default"
}

object EmberServices {
    val all = listOf(
        "netflix" to "Netflix",
        "prime-video" to "Prime Video",
        "max" to "Max",
        "disney-plus" to "Disney+",
        "hulu" to "Hulu",
        "apple-tv-plus" to "Apple TV+",
        "paramount-plus" to "Paramount+",
        "peacock" to "Peacock",
        "discovery-plus" to "Discovery+",
        "starz" to "Starz",
        "hallmark" to "Hallmark",
        "the-cw" to "The CW",
        "plex" to "Plex"
    )

    fun name(key: String): String = all.firstOrNull { it.first == key }?.second ?: key
}

enum class EmberWatchApp(val key: String, val label: String, val pkg: String) {
    HeatVod("heatvod", "Heat", HeatVodLauncher.HEAT_VOD),
    VodUltra("heatvod_ultra", "Ultra", HeatVodLauncher.VOD_ULTRA);

    fun matchesKey(appKey: String): Boolean {
        val norm = appKey.trim().lowercase(Locale.ROOT)
        return when (this) {
            HeatVod -> norm == "heatvod" || norm == "heat_vod" || norm == "heat vod" || norm == "heat"
            VodUltra -> norm == "heatvod_ultra" || norm == "vodultra" || norm == "vod_ultra" || norm == "vod ultra" || norm == "ultra"
        }
    }
}

/**
 * Strict availability check: ONLY reports Heat VOD or VOD Ultra when the verified title detail
 * explicitly lists that app. Never assumes availability before detail arrives.
 */
object EmberAvailability {
    fun verifiedApps(detail: EmberTitleDetail?): List<Pair<EmberWatchApp, String?>> {
        if (detail == null) return emptyList()
        return EmberWatchApp.entries.mapNotNull { app ->
            detail.apps.firstOrNull { app.matchesKey(it.key) }?.let { app to it.quality }
        }
    }

    /**
     * Returns only the verified VOD apps for [detail] that are also installed on this box
     * (matching Watch on vSeeBox's `watchApps(detail, context)` behavior).
     */
    fun availableAppsOnBox(
        detail: EmberTitleDetail?,
        heatVodInstalled: Boolean,
        vodUltraInstalled: Boolean
    ): List<Pair<EmberWatchApp, String?>> = verifiedApps(detail).filter { (app, _) ->
        when (app) {
            EmberWatchApp.HeatVod -> heatVodInstalled
            EmberWatchApp.VodUltra -> vodUltraInstalled
        }
    }

    /**
     * When a title is verified on one or more VOD apps that aren't installed on this box,
     * returns their human-readable names (e.g., "VOD Ultra"). Null when at least one carrying
     * app is installed or when no app carries the title.
     */
    fun missingInstalledAppsLabel(
        detail: EmberTitleDetail?,
        heatVodInstalled: Boolean,
        vodUltraInstalled: Boolean
    ): String? {
        if (detail == null) return null
        val carrying = verifiedApps(detail)
        if (carrying.isEmpty()) return null
        if (availableAppsOnBox(detail, heatVodInstalled, vodUltraInstalled).isNotEmpty()) return null
        return carrying.joinToString(" or ") { it.first.label }
    }

    fun hasHeatVod(detail: EmberTitleDetail?): Boolean =
        verifiedApps(detail).any { it.first == EmberWatchApp.HeatVod }

    fun hasVodUltra(detail: EmberTitleDetail?): Boolean =
        verifiedApps(detail).any { it.first == EmberWatchApp.VodUltra }

    fun qualityFor(detail: EmberTitleDetail?, app: EmberWatchApp): String? =
        verifiedApps(detail).firstOrNull { it.first == app }?.second?.takeIf { it.isNotBlank() }

    fun episodeAvailableOnHeatVod(detail: EmberTitleDetail?, episode: EmberEpisode): Boolean =
        hasHeatVod(detail) && episode.heatId.isNotBlank()

    /**
     * Strictly requires both title-level VOD Ultra availability AND explicit VOD Ultra presence
     * in [season.sources]. Never assumes VOD Ultra when a season's sources list is empty or Heat-only.
     */
    fun episodeAvailableOnVodUltra(detail: EmberTitleDetail?, season: EmberSeason): Boolean {
        if (!hasVodUltra(detail)) return false
        return season.sources.any { EmberWatchApp.VodUltra.matchesKey(it) }
    }

    /**
     * Resolves the next unwatched, aired, and platform-available episode for [targetApp] in strict
     * ascending `(season, episode)` order (regular seasons 1..N first, then Season 0 specials).
     *
     * Always advances forward past [afterEpisode] (or the highest watched episode in [watchedEpisodes])
     * so "Watch Next" / "Play Next" never regresses to an earlier/previous episode when earlier
     * episodes were unmarked or watched on another device. Returns `null` when 0 unwatched
     * available episodes remain ahead.
     */
    fun resolveNextAvailableUnwatchedEpisode(
        detail: EmberTitleDetail?,
        seasons: List<EmberSeason>,
        watchedEpisodes: Set<Pair<Int, Int>>,
        targetApp: EmberWatchApp,
        todayIso: String = com.example.data.repository.WatchProgressRepository.todayIsoDate(),
        afterEpisode: Pair<Int, Int>? = null
    ): Pair<EmberSeason, EmberEpisode>? {
        val orderedSeasons = seasons
            .distinctBy { it.number }
            .sortedWith(compareBy<EmberSeason> { it.number == 0 }.thenBy { it.number })

        val orderedAvailable = mutableListOf<Pair<EmberSeason, EmberEpisode>>()
        for (season in orderedSeasons) {
            val seasonUltra = targetApp == EmberWatchApp.VodUltra && episodeAvailableOnVodUltra(detail, season)
            val orderedEps = season.episodes
                .distinctBy { it.episode }
                .sortedBy { it.episode }
            for (ep in orderedEps) {
                val availableOnTarget = when (targetApp) {
                    EmberWatchApp.HeatVod -> episodeAvailableOnHeatVod(detail, ep)
                    EmberWatchApp.VodUltra -> seasonUltra
                }
                if (!availableOnTarget) continue
                val cleanAir = ep.airDate.takeIf { it.isNotBlank() }
                val notFuture = cleanAir == null || com.example.data.repository.WatchProgressRepository.isAiredAndAvailable(
                    airDate = cleanAir,
                    isAvailable = true,
                    todayIso = todayIso
                )
                if (notFuture) {
                    orderedAvailable += (season to ep)
                }
            }
        }
        if (orderedAvailable.isEmpty()) return null

        val episodeComparator = compareBy<Pair<Int, Int>> { it.first == 0 }
            .thenBy { it.first }
            .thenBy { it.second }

        val highestWatched = watchedEpisodes
            .filter { it.first >= 0 && it.second > 0 }
            .maxWithOrNull(episodeComparator)

        val anchor: Pair<Int, Int>? = listOfNotNull(afterEpisode, highestWatched)
            .maxWithOrNull(episodeComparator)

        if (anchor != null) {
            return orderedAvailable.firstOrNull { (season, ep) ->
                val coord = season.number to ep.episode
                coord !in watchedEpisodes && episodeComparator.compare(coord, anchor) > 0
            }
        }

        return orderedAvailable.firstOrNull { (season, ep) ->
            (season.number to ep.episode) !in watchedEpisodes
        }
    }

    /**
     * Builds a strictly ascending Heat VOD [com.example.autopilot.EpisodeLaunchPayload] for
     * `(targetSeasonNumber, targetEpisodeNumber)`.
     *
     * Deduplicates and sorts episodes ascending within each season (and appends subsequent seasons'
     * aired playable episodes in ascending `(season, episode)` order) so Heat VOD's built-in
     * "Play Next" (`episodeIndex + 1`) always advances forward to the next episode in sequence
     * rather than playing the previous episode when source APIs return descending episode arrays.
     */
    fun buildHeatVodEpisodePayload(
        seasons: List<EmberSeason>,
        targetSeasonNumber: Int,
        targetEpisodeNumber: Int,
        todayIso: String = com.example.data.repository.WatchProgressRepository.todayIsoDate()
    ): com.example.autopilot.EpisodeLaunchPayload? {
        val orderedSeasons = seasons
            .distinctBy { it.number }
            .sortedWith(compareBy<EmberSeason> { it.number == 0 }.thenBy { it.number })
        val targetSeasonIdx = orderedSeasons.indexOfFirst { it.number == targetSeasonNumber }
        if (targetSeasonIdx < 0) return null

        val playlist = mutableListOf<Triple<Int, EmberEpisode, String>>()
        for (sIdx in targetSeasonIdx until orderedSeasons.size) {
            val season = orderedSeasons[sIdx]
            // Don't auto-chain from regular seasons into Season 0 specials
            if (targetSeasonNumber > 0 && season.number == 0) continue
            val sortedEps = season.episodes
                .filter { it.heatId.isNotBlank() }
                .distinctBy { it.episode }
                .sortedBy { it.episode }
            for (ep in sortedEps) {
                val isExactTarget = season.number == targetSeasonNumber && ep.episode == targetEpisodeNumber
                val cleanAir = ep.airDate.takeIf { it.isNotBlank() }
                val notFuture = cleanAir == null || com.example.data.repository.WatchProgressRepository.isAiredAndAvailable(
                    airDate = cleanAir,
                    isAvailable = true,
                    todayIso = todayIso
                )
                if (!isExactTarget && !notFuture) continue
                val titleLabel = if (season.number == targetSeasonNumber) {
                    "${ep.episode}. ${ep.title.ifBlank { "Episode ${ep.episode}" }}"
                } else {
                    "S%02dE%02d · %s".format(season.number, ep.episode, ep.title.ifBlank { "Episode ${ep.episode}" })
                }
                playlist += Triple(season.number, ep, titleLabel)
            }
        }

        val targetIndex = playlist.indexOfFirst { (sNum, ep, _) ->
            sNum == targetSeasonNumber && ep.episode == targetEpisodeNumber
        }
        if (targetIndex < 0) return null

        return com.example.autopilot.EpisodeLaunchPayload(
            season = targetSeasonNumber,
            episode = targetEpisodeNumber,
            index = targetIndex,
            ids = ArrayList(playlist.map { it.second.heatId }),
            titles = ArrayList(playlist.map { it.third })
        )
    }

    fun isInstalled(context: Context, app: EmberWatchApp): Boolean =
        HeatVodLauncher.isInstalled(context, app.pkg)
}

/**
 * Preserves the exact source screen, selected watchlist/list/rail, focused item card key, and
 * list index when the user drills into [EmberTitleOverlay] so returning restores list selection
 * and card focus (or focuses the immediately preceding item if the card was removed from the list).
 */
data class DrillDownReturnTarget(
    val screen: EmberScreen,
    val listKey: String? = null,
    val cardKey: String,
    val mediaType: String? = null,
    val selectionMode: String? = null,
    val itemIndex: Int = -1,
    val token: Long = System.nanoTime()
)

/**
 * Resolves which index in [cardKeys] should receive D-pad focus after closing a detail screen:
 * 1. Exact index of [targetCardKey] if it is still present in the list.
 * 2. The item immediately before its previous position (`(previousIndex - 1).coerceIn(0, cardKeys.lastIndex)`)
 *    if [targetCardKey] is no longer present in the list.
 * 3. `-1` if [cardKeys] is empty.
 */
fun resolveReturnFocusIndex(
    cardKeys: List<String>,
    targetCardKey: String,
    previousIndex: Int
): Int {
    if (cardKeys.isEmpty()) return -1
    val exactIdx = cardKeys.indexOf(targetCardKey)
    if (exactIdx >= 0) return exactIdx
    return if (previousIndex >= 0) {
        (previousIndex - 1).coerceIn(0, cardKeys.lastIndex)
    } else {
        0
    }
}

/**
 * Lightweight per-key TTL cache & in-flight throttle for automatic list and calendar syncs
 * so surfaces refresh automatically on appearance without hurting D-pad scrolling responsiveness.
 */
class AutoRefreshThrottle(
    private val defaultTtlMs: Long = DEFAULT_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lastRefreshedByKey = mutableMapOf<String, Long>()
    private val inFlightKeys = mutableSetOf<String>()

    fun shouldRefresh(key: String, ttlMs: Long = defaultTtlMs, force: Boolean = false): Boolean {
        if (key in inFlightKeys) return false
        if (force) return true
        val last = lastRefreshedByKey[key] ?: return true
        return (clockMs() - last) >= ttlMs
    }

    fun tryBegin(key: String, ttlMs: Long = defaultTtlMs, force: Boolean = false): Boolean {
        if (!shouldRefresh(key = key, ttlMs = ttlMs, force = force)) return false
        inFlightKeys += key
        return true
    }

    fun markCompleted(key: String, success: Boolean = true) {
        inFlightKeys -= key
        if (success) {
            lastRefreshedByKey[key] = clockMs()
        }
    }

    fun invalidate(key: String) {
        lastRefreshedByKey.remove(key)
    }

    fun lastSyncedAt(key: String): Long? = lastRefreshedByKey[key]

    companion object {
        const val DEFAULT_TTL_MS = 90_000L
        const val DEBOUNCE_MS = 350L
    }
}

