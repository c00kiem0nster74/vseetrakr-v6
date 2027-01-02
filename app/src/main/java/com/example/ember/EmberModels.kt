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
    @SerialName("trakt_rating") val traktRating: Double? = null,
    val rated: String? = null,
    @SerialName("show_status") val showStatus: String? = null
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

        private val PLACEHOLDER_TITLES = setOf("tv show", "movie", "untitled", "unknown", "null", "n/a")

        /** Returns true when [raw] is blank or a generic placeholder like "TV Show" / "Untitled". */
        fun isPlaceholderTitle(raw: String?): Boolean {
            val cleaned = raw?.trim().orEmpty()
            return cleaned.isBlank() || cleaned.lowercase(Locale.US) in PLACEHOLDER_TITLES
        }

        /**
         * Resolves TV show titles strictly in order `name -> title -> original_name` before falling
         * back to [fallback] ("TV Show"), rejecting blank or placeholder tokens.
         */
        fun resolveTvShowTitle(
            name: String? = null,
            title: String? = null,
            originalName: String? = null,
            fallback: String = "TV Show"
        ): String {
            return listOf(name, title, originalName)
                .mapNotNull { it?.trim() }
                .firstOrNull { !isPlaceholderTitle(it) }
                ?: fallback
        }

        /**
         * Resolves movie titles in order `title -> original_title -> name` before falling back to [fallback].
         */
        fun resolveMovieTitle(
            title: String? = null,
            originalTitle: String? = null,
            name: String? = null,
            fallback: String = "Movie"
        ): String {
            return listOf(title, originalTitle, name)
                .mapNotNull { it?.trim() }
                .firstOrNull { !isPlaceholderTitle(it) }
                ?: fallback
        }

        /**
         * Picks the best non-placeholder title, preventing stale or unmapped "TV Show" / "Movie"
         * placeholders from overwriting an already-valid TMDB title.
         */
        fun preferResolvedTitle(primary: String?, secondary: String?, isShow: Boolean): String {
            val p = primary?.trim().orEmpty()
            if (!isPlaceholderTitle(p)) return p
            val s = secondary?.trim().orEmpty()
            if (!isPlaceholderTitle(s)) return s
            return p.ifBlank { s.ifBlank { if (isShow) "TV Show" else "Movie" } }
        }

        /**
         * Normalizes TMDB artwork values (relative TMDB path like "/abc.jpg" or "abc.jpg",
         * protocol-relative TMDB URL, scheme-less `image.tmdb.org/...`, or http/https TMDB URL
         * with any size segment) into a valid HTTPS TMDB URL (`https://image.tmdb.org/t/p/w{width}{path}`).
         *
         * Strictly enforces TMDB-only artwork: any non-TMDB HTTP/HTTPS host returns null so
         * downstream TMDB resolution/backfill fetches authentic TMDB posters, backdrops,
         * episode stills, and cast headshots.
         */
        fun resolvePosterUrl(rawPoster: String?, width: Int = 342): String? {
            val cleaned = rawPoster?.trim().orEmpty()
            if (cleaned.isBlank() ||
                cleaned.equals("null", ignoreCase = true) ||
                cleaned.equals("N/A", ignoreCase = true) ||
                cleaned.equals("none", ignoreCase = true) ||
                cleaned == "/"
            ) {
                return null
            }
            val safeWidth = width.coerceAtLeast(92)
            val normalized = when {
                cleaned.startsWith("//") -> "https:$cleaned"
                cleaned.startsWith("http://", ignoreCase = true) ->
                    "https://" + cleaned.substring(7)
                cleaned.startsWith("https://", ignoreCase = true) -> cleaned
                cleaned.startsWith("image.tmdb.org/", ignoreCase = true) -> "https://$cleaned"
                cleaned.startsWith("www.themoviedb.org/t/p/", ignoreCase = true) ||
                    cleaned.startsWith("themoviedb.org/t/p/", ignoreCase = true) ->
                    "https://image.tmdb.org/" + cleaned.substringAfter("themoviedb.org/")
                cleaned.startsWith("/t/p/", ignoreCase = true) -> "https://image.tmdb.org$cleaned"
                cleaned.startsWith("t/p/", ignoreCase = true) -> "https://image.tmdb.org/$cleaned"
                cleaned.contains("://") -> return null
                else -> {
                    val path = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
                    if (path.length <= 1 || path.contains(' ')) return null
                    "https://image.tmdb.org/t/p/w$safeWidth$path"
                }
            }
            val canonicalHost = normalized.replace(
                Regex("https://(www\\.)?themoviedb\\.org/t/p/", RegexOption.IGNORE_CASE),
                "https://image.tmdb.org/t/p/"
            )
            return if (canonicalHost.contains("://image.tmdb.org/t/p/", ignoreCase = true)) {
                canonicalHost.replace(TMDB_SIZE_REGEX, "/t/p/w$safeWidth/")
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
    val originatingService: String = "",
    val showStatus: String = "",
    val expectedReturnDateIso: String = "",
    val genres: List<String> = emptyList(),
    val airedSeasonsCount: Int = 0,
    val nextEpisodeCode: String = "",
    val unwatchedAvailableCount: Int = 0,
    val movieStatus: String = "",
    val runtimeMinutes: Int = 0,
    val rottenTomatoes: String = "",
    val metascore: String = "",
    val imdbVotes: String = "",
    val isTheatricalRelease: Boolean = false,
    val personalRating: Int? = null,
    val isWatched: Boolean = false,
    val runtimeRangeDisplay: String = ""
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
    const val MIN_PARTIAL_PROGRESS_FRACTION: Float = 0.20f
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
        const val BUILTIN_FULL_CATALOG = "builtin_full_catalog"
        const val BUILTIN_RECOMMENDED_FOR_YOU = "builtin_recommended_for_you"
        const val BUILTIN_IN_THEATERS_NOW = "builtin_in_theaters_now"
        const val BUILTIN_NEWLY_AVAILABLE = "builtin_newly_available"
        const val BUILTIN_UPCOMING_TRAILERS = "builtin_upcoming_trailers"
        const val BUILTIN_COMING_SOON = "builtin_coming_soon"
        const val BUILTIN_POPULAR_NOW = "builtin_popular_now"
        const val BUILTIN_TOP_RATED = "builtin_top_rated"
        // Legacy split rail IDs retained as aliases for seamless preference migration
        const val BUILTIN_UPCOMING_MOVIES = "builtin_upcoming_movies"
        const val BUILTIN_UPCOMING_TV_SHOWS = "builtin_upcoming_tv_shows"
        const val BUILTIN_POPULAR_MOVIES = "builtin_popular_movies"
        const val BUILTIN_POPULAR_TV = "builtin_popular_tv"
        const val BUILTIN_TOP_RATED_MOVIES = "builtin_top_rated_movies"
        const val BUILTIN_TOP_RATED_TV = "builtin_top_rated_tv"

        // Optional legacy curated rail preserved for compatibility
        const val BUILTIN_HALLMARK = "builtin_hallmark"

        /**
         * Maps legacy split Movie/TV curated rail IDs onto their consolidated media-agnostic IDs
         * so the global Shows/Movies toggle is the single source of truth.
         */
        fun canonicalizeRailId(railId: String): String = when (railId.trim()) {
            BUILTIN_UPCOMING_MOVIES, BUILTIN_UPCOMING_TV_SHOWS -> BUILTIN_COMING_SOON
            BUILTIN_POPULAR_MOVIES, BUILTIN_POPULAR_TV -> BUILTIN_POPULAR_NOW
            BUILTIN_TOP_RATED_MOVIES, BUILTIN_TOP_RATED_TV -> BUILTIN_TOP_RATED
            else -> railId.trim()
        }

        /** Curated home rails in default display order (Coming Soon, Popular Now, and Top Rated are unified across Movies & Shows). */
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
                railId = BUILTIN_FULL_CATALOG,
                title = "Full Catalog",
                sourceLabel = "CURATED • CATALOG",
                defaultOrder = 2,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_IN_THEATERS_NOW,
                title = "In Theatres Now",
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
                railId = BUILTIN_COMING_SOON,
                title = "Coming Soon",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 6,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = true
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_POPULAR_NOW,
                title = "Popular Now",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 7,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            ),
            CuratedHomeRailSpec(
                railId = BUILTIN_TOP_RATED,
                title = "Top Rated",
                sourceLabel = "CURATED • TMDB",
                defaultOrder = 8,
                mediaTypeHint = null,
                isDefaultEnabled = true,
                isUpcomingByDefault = false
            )
        )

        val ALL_BUILTIN_SPECS: List<CuratedHomeRailSpec> = CURATED_11_SPECS + CuratedHomeRailSpec(
            railId = BUILTIN_HALLMARK,
            title = "Hallmark",
            sourceLabel = "CURATED • NETWORK",
            defaultOrder = 9,
            mediaTypeHint = null,
            isDefaultEnabled = false,
            isUpcomingByDefault = false
        )

        val DEFAULT_ENABLED_CURATED_RAIL_IDS: List<String> = CURATED_11_SPECS.map { it.railId }

        private val BUILTIN_SPEC_MAP: Map<String, CuratedHomeRailSpec> =
            ALL_BUILTIN_SPECS.associateBy { it.railId }

        fun isBuiltinRailId(railId: String): Boolean {
            val canonical = canonicalizeRailId(railId)
            return canonical in BUILTIN_SPEC_MAP || canonical == BUILTIN_RECOMMENDED_FOR_YOU
        }

        fun isHomeEligibleRailId(railId: String): Boolean =
            canonicalizeRailId(railId) != BUILTIN_RECOMMENDED_FOR_YOU

        fun curatedRailSpec(railId: String): CuratedHomeRailSpec? =
            BUILTIN_SPEC_MAP[canonicalizeRailId(railId)]

        /**
         * Returns true when a rail is compatible with the active global media type ("show" or "movie").
         * Movie-only built-in rails are hidden in Shows mode and show-only built-in rails are hidden in Movies mode.
         */
        fun isRailCompatibleWithMediaType(railId: String, mediaTypeKey: String?): Boolean {
            val hint = curatedRailSpec(railId)?.mediaTypeHint ?: return true
            val normalizedActive = if (
                mediaTypeKey.equals("movie", ignoreCase = true) ||
                mediaTypeKey.equals("movies", ignoreCase = true)
            ) "movie" else "show"
            return hint.equals(normalizedActive, ignoreCase = true)
        }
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
    val isDeletable: Boolean = true,
    val isCombined: Boolean = false,
    val memberListIds: List<String> = emptyList(),
    val defaultSourceListId: String? = null
)

/**
 * Persisted definition of a dynamically merged Combined Watchlist.
 * Member items are merged and deduplicated live from [memberListIds],
 * and direct add/remove mutations inside the combined view propagate to [defaultSourceListId].
 */
@Serializable
data class CombinedWatchlistDefinition(
    val id: String,
    val name: String,
    val memberListIds: List<String>,
    val defaultSourceListId: String,
    val showOnHome: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    companion object {
        const val SOURCE_COMBINED: String = "COMBINED"
        const val ID_PREFIX: String = "combined_"
    }
}

/**
 * Pure engine for validating, merging, deduplicating, and serializing
 * persistent Combined Watchlists across Room, Trakt, vSeeBox, and Firestore sources.
 */
object CombinedWatchlistEngine {
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

    fun normalizeTitle(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(NON_ALNUM_REGEX, " ").trim()

    /**
     * Canonical deduplication key scoped strictly by media type (`show` vs `movie`)
     * with priority: TMDB ID -> IMDb ID -> normalized title + year.
     */
    fun canonicalMediaKey(card: EmberCard): String {
        val mediaType = if (card.isShow) "show" else "movie"
        if (card.tmdbId > 0) return "$mediaType:tmdb:${card.tmdbId}"
        val imdb = card.imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        if (imdb != null) return "$mediaType:imdb:$imdb"
        val normTitle = normalizeTitle(card.title)
        val yearPart = card.year ?: 0
        return if (normTitle.isNotBlank()) {
            "$mediaType:title:$normTitle:$yearPart"
        } else {
            "$mediaType:key:${card.key.trim().lowercase(Locale.US)}"
        }
    }

    /**
     * All match keys a card can collide on within the same media type, ensuring
     * cross-source duplicates (e.g., one list with TMDB+IMDb and another with IMDb or Title+Year)
     * collapse into a single deduplicated item.
     */
    fun aliasMatchKeys(card: EmberCard): Set<String> {
        val mediaType = if (card.isShow) "show" else "movie"
        return buildSet {
            add(canonicalMediaKey(card))
            if (card.tmdbId > 0) add("$mediaType:tmdb:${card.tmdbId}")
            val imdb = card.imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            if (imdb != null) add("$mediaType:imdb:$imdb")
            val normTitle = normalizeTitle(card.title)
            if (normTitle.isNotBlank()) {
                val yearPart = card.year ?: 0
                if (yearPart > 0) {
                    add("$mediaType:title:$normTitle:$yearPart")
                } else {
                    add("$mediaType:title:$normTitle:0")
                }
            }
        }
    }

    fun cardsMatch(a: EmberCard, b: EmberCard): Boolean {
        if (a.isShow != b.isShow) return false
        if (a.tmdbId > 0 && b.tmdbId > 0 && a.tmdbId == b.tmdbId) return true
        val imdbA = a.imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        val imdbB = b.imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        if (imdbA != null && imdbB != null && imdbA == imdbB) return true
        val titleA = normalizeTitle(a.title)
        val titleB = normalizeTitle(b.title)
        if (titleA.isNotBlank() && titleA == titleB) {
            val yearA = a.year ?: 0
            val yearB = b.year ?: 0
            if (yearA == 0 || yearB == 0 || yearA == yearB) return true
        }
        return a.key.equals(b.key, ignoreCase = true)
    }

    /**
     * Dynamically merges cards from all member source watchlists, preserving member order
     * while deduplicating by media type + canonical ID (`tmdbId`, `imdbId`, or `title + year`)
     * and enriching duplicates with the richest available metadata.
     */
    fun mergeAndDeduplicate(memberCardLists: List<List<EmberCard>>): List<EmberCard> {
        val merged = mutableListOf<EmberCard>()
        val indexByAlias = HashMap<String, Int>()

        memberCardLists.forEach { list ->
            list.forEach { card ->
                val aliases = aliasMatchKeys(card)
                var existingIndex = aliases.firstNotNullOfOrNull { indexByAlias[it] }
                if (existingIndex == null) {
                    // Fallback fuzzy match when one side has year=null and another has year=2024
                    existingIndex = merged.indexOfFirst { cardsMatch(it, card) }.takeIf { it >= 0 }
                }
                if (existingIndex == null) {
                    val idx = merged.size
                    merged.add(card)
                    aliases.forEach { indexByAlias[it] = idx }
                } else {
                    val enriched = mergeRichCardMetadata(merged[existingIndex], card)
                    merged[existingIndex] = enriched
                    aliasMatchKeys(enriched).forEach { indexByAlias[it] = existingIndex }
                    aliases.forEach { indexByAlias[it] = existingIndex }
                }
            }
        }
        return merged
    }

    private fun mergeRichCardMetadata(primary: EmberCard, incoming: EmberCard): EmberCard {
        val mergedServices = (primary.services + incoming.services)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
        val mergedNetworks = (primary.networks + incoming.networks)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
        val mergedGenres = (primary.genres + incoming.genres)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
        return primary.copy(
            year = primary.year ?: incoming.year,
            runtime = primary.runtime ?: incoming.runtime,
            poster = primary.poster?.takeIf { it.isNotBlank() } ?: incoming.poster,
            imdb = primary.imdb ?: incoming.imdb,
            votes = primary.votes ?: incoming.votes,
            rt = primary.rt ?: incoming.rt,
            mc = primary.mc ?: incoming.mc,
            imdbId = primary.imdbId?.takeIf { it.isNotBlank() } ?: incoming.imdbId,
            slug = primary.slug?.takeIf { it.isNotBlank() } ?: incoming.slug,
            genres = mergedGenres,
            services = mergedServices,
            networks = mergedNetworks,
            availableOnVseeBox = primary.availableOnVseeBox || incoming.availableOnVseeBox,
            releaseDate = primary.releaseDate?.takeIf { it.isNotBlank() } ?: incoming.releaseDate,
            catalogStatus = primary.catalogStatus?.takeIf { it.isNotBlank() } ?: incoming.catalogStatus,
            isCam = primary.isCam || incoming.isCam
        )
    }

    /**
     * Human-readable source origin badge shown in the Combined Watchlist builder
     * and default source selector (Trakt, Trakt VIP, Curated, vSeeBox, IMDb, Letterboxd, Imported, Local).
     */
    fun formatSourceOriginBadge(
        source: String,
        isVseeBoxList: Boolean = false,
        watchlistId: String = ""
    ): String {
        val norm = source.trim().lowercase(Locale.US)
        return when {
            norm.equals(CombinedWatchlistDefinition.SOURCE_COMBINED, ignoreCase = true) ||
                watchlistId.startsWith(CombinedWatchlistDefinition.ID_PREFIX) -> "COMBINED"
            norm == "trakt_vip" -> "Trakt VIP"
            norm == "trakt" || watchlistId == "trakt_watchlist" || watchlistId.startsWith("trakt_") -> "Trakt"
            isVseeBoxList || norm == "vseebox" || watchlistId.startsWith("vsee_list_") -> "vSeeBox"
            norm == "seasonal" || norm == "curated" || HomeRailConfigItem.isBuiltinRailId(watchlistId) -> "Curated"
            norm == "imdb" -> "IMDb"
            norm == "letterboxd" -> "Letterboxd"
            norm == "custom" || norm == "imported" -> "Imported"
            else -> "Local"
        }
    }

    /**
     * Strictly excludes already-combined watchlists so users can only combine
     * 2 or more non-combined source watchlists.
     */
    fun filterCombinableSourceWatchlists(
        watchlists: List<UnifiedWatchlistSummary>
    ): List<UnifiedWatchlistSummary> = watchlists.filterNot { wl ->
        wl.isCombined ||
            wl.source.equals(CombinedWatchlistDefinition.SOURCE_COMBINED, ignoreCase = true) ||
            wl.id.startsWith(CombinedWatchlistDefinition.ID_PREFIX)
    }

    fun validate(
        name: String,
        memberListIds: List<String>,
        defaultSourceListId: String,
        combinedListIds: Set<String> = emptySet()
    ): String? {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return "Enter a name in Save As."
        val distinctMembers = memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (distinctMembers.any { it in combinedListIds || it.startsWith(CombinedWatchlistDefinition.ID_PREFIX) }) {
            return "Combined watchlists cannot be re-combined. Select standard source watchlists only."
        }
        if (distinctMembers.size < 2) return "Select at least 2 watchlists to combine."
        if (defaultSourceListId.trim() !in distinctMembers) {
            return "Choose a default source watchlist from the selected lists."
        }
        return null
    }

    fun generateId(name: String, nowMs: Long = System.currentTimeMillis()): String {
        val slug = normalizeTitle(name)
            .replace(" ", "_")
            .take(28)
            .ifBlank { "list" }
        return "${CombinedWatchlistDefinition.ID_PREFIX}${nowMs}_$slug"
    }

    /**
     * Returns true when [watchlistId] / [summary] represents a read-only or guarded source
     * (Curated/Builtin, Trakt VIP, or Trakt when Trakt sync is inactive) that should not receive
     * unintended one-way writes from a Combined Watchlist.
     */
    fun isGuardedReadOnlySource(
        watchlistId: String,
        summary: UnifiedWatchlistSummary? = null,
        isTraktActive: Boolean = false
    ): Boolean {
        val normId = watchlistId.trim()
        val normSource = summary?.source?.trim()?.lowercase(Locale.US).orEmpty()
        if (HomeRailConfigItem.isBuiltinRailId(normId) || normSource in setOf("curated", "seasonal")) {
            return true
        }
        if (normSource == "trakt_vip") return true
        val isTraktSource = normSource == "trakt" || normId == "trakt_watchlist" || normId.startsWith("trakt_")
        if (isTraktSource && !isTraktActive) return true
        return false
    }

    /**
     * Resolves the designated default source list ONLY (never silently falling back to mutating
     * arbitrary non-default member lists or read-only/guarded sources).
     */
    fun resolveTargetSourceListId(
        definition: CombinedWatchlistDefinition,
        availableListIds: Set<String>
    ): String? {
        val defaultId = definition.defaultSourceListId.trim()
        if (defaultId.isEmpty()) return null
        if (availableListIds.isNotEmpty() && defaultId !in availableListIds) return null
        return defaultId
    }

    /**
     * Builds an explicit provenance label naming all constituent source lists for a Combined Watchlist.
     */
    fun formatProvenanceLabel(
        memberListIds: List<String>,
        namesById: Map<String, String>,
        defaultSourceListId: String? = null
    ): String {
        val memberNames = memberListIds.mapNotNull { id ->
            namesById[id]?.takeIf { it.isNotBlank() }
        }
        val base = if (memberNames.isNotEmpty()) {
            "COMBINED • ${memberNames.joinToString(" + ")}"
        } else {
            "COMBINED (${memberListIds.size} lists)"
        }
        val defaultName = defaultSourceListId?.let { namesById[it]?.takeIf { n -> n.isNotBlank() } }
        return if (!defaultName.isNullOrBlank()) "$base (Default: $defaultName)" else base
    }

    fun encodeDefinitionsJson(definitions: List<CombinedWatchlistDefinition>): String {
        val arr = org.json.JSONArray()
        definitions.forEach { def ->
            val cleanMembers = def.memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (def.id.isNotBlank() && def.name.isNotBlank() && cleanMembers.size >= 2) {
                val obj = org.json.JSONObject()
                obj.put("id", def.id.trim())
                obj.put("name", def.name.trim())
                val membersArr = org.json.JSONArray()
                cleanMembers.forEach { membersArr.put(it) }
                obj.put("memberListIds", membersArr)
                obj.put(
                    "defaultSourceListId",
                    def.defaultSourceListId.trim().takeIf { it in cleanMembers } ?: cleanMembers.first()
                )
                obj.put("showOnHome", def.showOnHome)
                obj.put("createdAtMs", def.createdAtMs)
                obj.put("updatedAtMs", def.updatedAtMs)
                arr.put(obj)
            }
        }
        return arr.toString()
    }

    fun decodeDefinitionsJson(raw: String?): List<CombinedWatchlistDefinition> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("[")) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    val membersArr = obj.optJSONArray("memberListIds") ?: continue
                    val members = buildList {
                        for (m in 0 until membersArr.length()) {
                            val mid = membersArr.optString(m).trim()
                            if (mid.isNotEmpty()) add(mid)
                        }
                    }.distinct()
                    if (id.isBlank() || name.isBlank() || members.size < 2) continue
                    val defaultSource = obj.optString("defaultSourceListId").trim()
                        .takeIf { it in members }
                        ?: members.first()
                    add(
                        CombinedWatchlistDefinition(
                            id = id,
                            name = name,
                            memberListIds = members,
                            defaultSourceListId = defaultSource,
                            showOnHome = obj.optBoolean("showOnHome", true),
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Compact JSON payload stored in `CloudWatchlistDoc.itemsJson` for Firestore sync
     * under `users/{uid}/watchlists/{combinedId}` with `source = "combined"`.
     */
    fun encodeMetadataJson(definition: CombinedWatchlistDefinition): String {
        val cleanMembers = definition.memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val obj = org.json.JSONObject()
        obj.put("type", "combined_watchlist")
        val membersArr = org.json.JSONArray()
        cleanMembers.forEach { membersArr.put(it) }
        obj.put("memberListIds", membersArr)
        obj.put(
            "defaultSourceListId",
            definition.defaultSourceListId.trim().takeIf { it in cleanMembers } ?: cleanMembers.firstOrNull().orEmpty()
        )
        obj.put("createdAtMs", definition.createdAtMs)
        obj.put("updatedAtMs", definition.updatedAtMs)
        return obj.toString()
    }

    fun decodeFromCloudMetadata(
        watchlistId: String,
        name: String,
        showOnHome: Boolean,
        itemsJson: String,
        updatedAtMs: Long
    ): CombinedWatchlistDefinition? {
        val trimmed = itemsJson.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = org.json.JSONObject(trimmed)
            if (obj.optString("type") != "combined_watchlist") return null
            val membersArr = obj.optJSONArray("memberListIds") ?: return null
            val members = buildList {
                for (i in 0 until membersArr.length()) {
                    val mid = membersArr.optString(i).trim()
                    if (mid.isNotEmpty()) add(mid)
                }
            }.distinct()
            if (members.size < 2) return null
            val defaultSource = obj.optString("defaultSourceListId").trim()
                .takeIf { it in members }
                ?: members.first()
            val parsedUpdated = maxOf(updatedAtMs, obj.optLong("updatedAtMs", 0L))
            val parsedCreated = obj.optLong("createdAtMs", parsedUpdated)
            CombinedWatchlistDefinition(
                id = watchlistId.trim(),
                name = name.trim().ifBlank { "Combined Watchlist" },
                memberListIds = members,
                defaultSourceListId = defaultSource,
                showOnHome = showOnHome,
                createdAtMs = parsedCreated,
                updatedAtMs = parsedUpdated
            )
        }.getOrNull()
    }
}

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
    val per: Int = 20,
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
 * Unified 2-column TV & Movie Genre Selection specification (9 rows × 2 columns = 18 unified labels):
 * - Normalizes split/combined Movie & TV genre labels (e.g., "Sci-Fi" <-> "Science Fiction" / "Sci-Fi & Fantasy",
 *   "Action / Adventure" <-> "Action" / "Adventure" / "Action & Adventure").
 * - Translates selections into comma-separated lowercase slugs for Trakt or pipe-separated genre IDs for TMDB Discover.
 */
object TraktGenreGridSpec {
    const val COLUMNS = 2
    const val ROWS = 10
    const val GENRE_ONLY_ROWS = 9
    const val ALL_GENRE_LABEL = "All"

    /**
     * Exact 9 balanced rows × 2 columns (18 unified genre labels):
     * Row 1: [ Action / Adventure ] | [ Animation ]
     * Row 2: [ Comedy ]             | [ Crime ]
     * Row 3: [ Documentary ]        | [ Drama ]
     * Row 4: [ Family / Kids ]      | [ Fantasy ]
     * Row 5: [ History ]            | [ Horror ]
     * Row 6: [ Music / Musical ]    | [ Mystery ]
     * Row 7: [ Reality ]            | [ Romance ]
     * Row 8: [ Sci-Fi ]             | [ Thriller ]
     * Row 9: [ War ]                | [ Western ]
     */
    val BALANCED_GENRE_ROWS: List<Pair<String, String>> = listOf(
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

    /** Backward-compatible 10-row view (Row 1 = full-width "All", Rows 2..10 = balanced 2-column pairs). */
    val GRID_ROWS: List<Pair<String, String?>> = listOf(ALL_GENRE_LABEL to null) +
        BALANCED_GENRE_ROWS.map { (left, right) -> left to right }

    val ALL_SELECTABLE_GENRES: List<String> = BALANCED_GENRE_ROWS
        .flatMap { listOf(it.first, it.second) }

    data class UnifiedGenreDefinition(
        val label: String,
        val matchSlugs: Set<String>,
        val traktSlugs: List<String>,
        val tmdbMovieIds: List<Int>,
        val tmdbTvIds: List<Int>
    )

    val DEFINITIONS: List<UnifiedGenreDefinition> = listOf(
        UnifiedGenreDefinition(
            label = "Action / Adventure",
            matchSlugs = setOf("action", "adventure", "actionadventure", "actionandadventure"),
            traktSlugs = listOf("action", "adventure"),
            tmdbMovieIds = listOf(28, 12),
            tmdbTvIds = listOf(10759)
        ),
        UnifiedGenreDefinition(
            label = "Animation",
            matchSlugs = setOf("animation", "anime"),
            traktSlugs = listOf("animation"),
            tmdbMovieIds = listOf(16),
            tmdbTvIds = listOf(16)
        ),
        UnifiedGenreDefinition(
            label = "Comedy",
            matchSlugs = setOf("comedy"),
            traktSlugs = listOf("comedy"),
            tmdbMovieIds = listOf(35),
            tmdbTvIds = listOf(35)
        ),
        UnifiedGenreDefinition(
            label = "Crime",
            matchSlugs = setOf("crime"),
            traktSlugs = listOf("crime"),
            tmdbMovieIds = listOf(80),
            tmdbTvIds = listOf(80)
        ),
        UnifiedGenreDefinition(
            label = "Documentary",
            matchSlugs = setOf("documentary", "docuseries"),
            traktSlugs = listOf("documentary"),
            tmdbMovieIds = listOf(99),
            tmdbTvIds = listOf(99)
        ),
        UnifiedGenreDefinition(
            label = "Drama",
            matchSlugs = setOf("drama"),
            traktSlugs = listOf("drama"),
            tmdbMovieIds = listOf(18),
            tmdbTvIds = listOf(18)
        ),
        UnifiedGenreDefinition(
            label = "Family / Kids",
            matchSlugs = setOf("family", "kids", "children", "familykids", "familyandkids"),
            traktSlugs = listOf("family", "children"),
            tmdbMovieIds = listOf(10751),
            tmdbTvIds = listOf(10751, 10762)
        ),
        UnifiedGenreDefinition(
            label = "Fantasy",
            matchSlugs = setOf("fantasy", "scififantasy", "scifiandfantasy"),
            traktSlugs = listOf("fantasy"),
            tmdbMovieIds = listOf(14),
            tmdbTvIds = listOf(10765)
        ),
        UnifiedGenreDefinition(
            label = "History",
            matchSlugs = setOf("history", "historical"),
            traktSlugs = listOf("history"),
            tmdbMovieIds = listOf(36),
            tmdbTvIds = listOf(36)
        ),
        UnifiedGenreDefinition(
            label = "Horror",
            matchSlugs = setOf("horror"),
            traktSlugs = listOf("horror"),
            tmdbMovieIds = listOf(27),
            tmdbTvIds = listOf(27)
        ),
        UnifiedGenreDefinition(
            label = "Music / Musical",
            matchSlugs = setOf("music", "musical", "musicmusical"),
            traktSlugs = listOf("music", "musical"),
            tmdbMovieIds = listOf(10402),
            tmdbTvIds = listOf(10402)
        ),
        UnifiedGenreDefinition(
            label = "Mystery",
            matchSlugs = setOf("mystery"),
            traktSlugs = listOf("mystery"),
            tmdbMovieIds = listOf(9648),
            tmdbTvIds = listOf(9648)
        ),
        UnifiedGenreDefinition(
            label = "Reality",
            matchSlugs = setOf("reality", "realitytv"),
            traktSlugs = listOf("reality"),
            tmdbMovieIds = emptyList(),
            tmdbTvIds = listOf(10764)
        ),
        UnifiedGenreDefinition(
            label = "Romance",
            matchSlugs = setOf("romance", "romantic"),
            traktSlugs = listOf("romance"),
            tmdbMovieIds = listOf(10749),
            tmdbTvIds = listOf(10749)
        ),
        UnifiedGenreDefinition(
            label = "Sci-Fi",
            matchSlugs = setOf("scifi", "sciencefiction", "scififantasy", "scifiandfantasy"),
            traktSlugs = listOf("science-fiction"),
            tmdbMovieIds = listOf(878),
            tmdbTvIds = listOf(10765)
        ),
        UnifiedGenreDefinition(
            label = "Thriller",
            matchSlugs = setOf("thriller", "suspense"),
            traktSlugs = listOf("thriller"),
            tmdbMovieIds = listOf(53),
            tmdbTvIds = listOf(53)
        ),
        UnifiedGenreDefinition(
            label = "War",
            matchSlugs = setOf("war", "warpolitics", "warandpolitics"),
            traktSlugs = listOf("war"),
            tmdbMovieIds = listOf(10752),
            tmdbTvIds = listOf(10768)
        ),
        UnifiedGenreDefinition(
            label = "Western",
            matchSlugs = setOf("western"),
            traktSlugs = listOf("western"),
            tmdbMovieIds = listOf(37),
            tmdbTvIds = listOf(37)
        )
    )

    fun normalizeGenreToken(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun tagSlugFor(label: String): String =
        label.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')

    fun definitionFor(rawLabel: String): UnifiedGenreDefinition? {
        val norm = normalizeGenreToken(rawLabel)
        if (norm.isEmpty()) return null
        return DEFINITIONS.firstOrNull { def ->
            normalizeGenreToken(def.label) == norm || norm in def.matchSlugs
        }
    }

    /**
     * Returns true when [cardGenres] matches the unified or legacy [selectedGenre] label
     * using slug-safe, case-insensitive normalization across movie & TV genre conventions.
     */
    fun matchesSingleGenre(cardGenres: Collection<String>, selectedGenre: String): Boolean {
        if (cardGenres.isEmpty()) return false
        val cardNormTokens = buildSet {
            cardGenres.forEach { raw ->
                val full = normalizeGenreToken(raw)
                if (full.isNotEmpty()) add(full)
                raw.split("&", "/", ",", " and ").forEach { part ->
                    val partNorm = normalizeGenreToken(part)
                    if (partNorm.isNotEmpty()) add(partNorm)
                }
            }
        }
        if (cardNormTokens.isEmpty()) return false

        val def = definitionFor(selectedGenre)
        if (def != null) {
            return def.matchSlugs.any { slug -> slug in cardNormTokens }
        }
        val selNorm = normalizeGenreToken(selectedGenre)
        return selNorm.isNotEmpty() && cardNormTokens.any { it == selNorm || (selNorm.length >= 4 && it.contains(selNorm)) }
    }

    /**
     * Filters a title's genres against [selectedGenres]:
     * - Empty [selectedGenres] -> "All Genres" (always true).
     * - [matchAll] == false -> Match Any (OR, default).
     * - [matchAll] == true -> Match All (AND).
     */
    fun matchesCardGenres(
        cardGenres: Collection<String>,
        selectedGenres: Collection<String>,
        matchAll: Boolean = false
    ): Boolean {
        val cleaned = selectedGenres.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return true
        return if (matchAll) {
            cleaned.all { sel -> matchesSingleGenre(cardGenres, sel) }
        } else {
            cleaned.any { sel -> matchesSingleGenre(cardGenres, sel) }
        }
    }

    /** Translates selected genres into comma-separated lowercase Trakt slugs (e.g. "action,adventure,science-fiction"). */
    fun toTraktGenreSlugsParam(selectedGenres: Collection<String>): String? {
        val slugs = linkedSetOf<String>()
        selectedGenres.forEach { raw ->
            val def = definitionFor(raw)
            if (def != null) {
                slugs.addAll(def.traktSlugs)
            } else {
                val fallback = raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-')
                if (fallback.isNotEmpty()) slugs.add(fallback)
            }
        }
        return slugs.takeIf { it.isNotEmpty() }?.joinToString(",")
    }

    /** Translates selected genres into pipe-separated TMDB Discover genre IDs (e.g. "28|12|878" for Movies, "10759|10765" for TV). */
    fun toTmdbGenreIdsParam(selectedGenres: Collection<String>, isShow: Boolean): String? {
        val ids = linkedSetOf<Int>()
        selectedGenres.forEach { raw ->
            val def = definitionFor(raw) ?: return@forEach
            val mapped = if (isShow) def.tmdbTvIds else def.tmdbMovieIds
            ids.addAll(mapped)
        }
        return ids.takeIf { it.isNotEmpty() }?.joinToString("|")
    }
}

/**
 * 6-step discrete Maturity Rating (Certification) ceiling across both Movies and TV Shows:
 * - Step 1: Kids (TV-Y / TV-Y7) — automatically falls back to "G" for Movies
 * - Step 2: All Ages (G / TV-G)
 * - Step 3: PG / TV-PG
 * - Step 4: PG-13 / TV-14
 * - Step 5: Mature (R / TV-MA)
 * - Step 6: Adults Only (NC-17 — Default / No Cap)
 */
enum class MaturityRatingTier(
    val step: Int,
    val label: String,
    val tickLabel: String,
    val ceilingLabel: String
) {
    KIDS(
        step = 1,
        label = "Kids (TV-Y / TV-Y7)",
        tickLabel = "Kids",
        ceilingLabel = "Up to Kids (TV-Y7)"
    ),
    ALL_AGES(
        step = 2,
        label = "All Ages (G / TV-G)",
        tickLabel = "G / TV-G",
        ceilingLabel = "Up to G / TV-G"
    ),
    PG(
        step = 3,
        label = "PG / TV-PG",
        tickLabel = "PG",
        ceilingLabel = "Up to PG / TV-PG"
    ),
    PG_13(
        step = 4,
        label = "PG-13 / TV-14",
        tickLabel = "PG-13",
        ceilingLabel = "Up to PG-13 / TV-14"
    ),
    MATURE(
        step = 5,
        label = "Mature (R / TV-MA)",
        tickLabel = "R / MA",
        ceilingLabel = "Up to R / TV-MA"
    ),
    ADULTS_ONLY(
        step = 6,
        label = "Adults Only (NC-17)",
        tickLabel = "NC-17",
        ceilingLabel = "All Ratings"
    );

    fun statusBadge(includeUnrated: Boolean): String = when {
        this == ADULTS_ONLY && includeUnrated -> "All Ratings"
        this == ADULTS_ONLY && !includeUnrated -> "Up to NC-17 (Rated Only)"
        includeUnrated -> "$ceilingLabel + NR"
        else -> ceilingLabel
    }

    /** Allowed US Movie certifications up to this ceiling (Step 1 automatically falls back to "G"). */
    fun allowedMovieCertifications(): List<String> = when (this) {
        KIDS -> listOf("G")
        ALL_AGES -> listOf("G")
        PG -> listOf("G", "PG")
        PG_13 -> listOf("G", "PG", "PG-13")
        MATURE -> listOf("G", "PG", "PG-13", "R")
        ADULTS_ONLY -> listOf("G", "PG", "PG-13", "R", "NC-17")
    }

    /** Allowed US TV certifications up to this ceiling. */
    fun allowedTvCertifications(): List<String> = when (this) {
        KIDS -> listOf("TV-Y", "TV-Y7")
        ALL_AGES -> listOf("TV-Y", "TV-Y7", "TV-G")
        PG -> listOf("TV-Y", "TV-Y7", "TV-G", "TV-PG")
        PG_13 -> listOf("TV-Y", "TV-Y7", "TV-G", "TV-PG", "TV-14")
        MATURE -> listOf("TV-Y", "TV-Y7", "TV-G", "TV-PG", "TV-14", "TV-MA")
        ADULTS_ONLY -> listOf("TV-Y", "TV-Y7", "TV-G", "TV-PG", "TV-14", "TV-MA")
    }

    /**
     * Translates this tier to lowercase comma-separated Trakt certification slugs.
     * Returns null when uncapped (Step 6 with Unrated included).
     */
    fun toTraktCertificationsParam(mediaType: String? = null, includeUnrated: Boolean = true): String? {
        if (this == ADULTS_ONLY && includeUnrated) return null
        val certs = buildList {
            when (mediaType?.lowercase(Locale.US)) {
                "movie" -> addAll(allowedMovieCertifications())
                "show", "tv" -> addAll(allowedTvCertifications())
                else -> addAll((allowedMovieCertifications() + allowedTvCertifications()).distinct())
            }
            if (includeUnrated) add("nr")
        }
        return certs.joinToString(",") { it.lowercase(Locale.US) }
    }

    /**
     * Translates this tier to uppercase pipe-separated US certifications for TMDB Discover.
     * Returns null when uncapped (Step 6 with Unrated included).
     */
    fun toTmdbUsCertificationsParam(isShow: Boolean, includeUnrated: Boolean = true): String? {
        if (this == ADULTS_ONLY && includeUnrated) return null
        val certs = buildList {
            addAll(if (isShow) allowedTvCertifications() else allowedMovieCertifications())
            if (includeUnrated) add("NR")
        }
        return certs.joinToString("|")
    }

    companion object {
        const val MIN_STEP = 1
        const val DEFAULT_STEP = 6

        val ORDERED: List<MaturityRatingTier> = listOf(
            KIDS,
            ALL_AGES,
            PG,
            PG_13,
            MATURE,
            ADULTS_ONLY
        )

        private val UNRATED_TOKENS = setOf(
            "", "NR", "N/A", "NA", "NOT RATED", "UNRATED", "NONE", "UNKNOWN", "TBD", "TBA"
        )

        fun fromStep(step: Int): MaturityRatingTier =
            ORDERED.firstOrNull { it.step == step.coerceIn(MIN_STEP, DEFAULT_STEP) } ?: ADULTS_ONLY

        fun isUnrated(rawRating: String?): Boolean {
            val cleaned = rawRating?.trim()?.uppercase(Locale.US).orEmpty()
            return cleaned in UNRATED_TOKENS
        }

        /** Normalizes US & common international certification strings into a canonical US label, or null if Unrated/NR. */
        fun normalizeCertification(rawRating: String?): String? {
            val cleaned = rawRating?.trim()?.uppercase(Locale.US)
                ?.replace(Regex("\\s+"), " ")
                .orEmpty()
            if (cleaned in UNRATED_TOKENS) return null
            val compact = cleaned.replace(" ", "").replace("_", "-")
            return when (compact) {
                "TV-Y", "TVY" -> "TV-Y"
                "TV-Y7", "TVY7", "TV-Y7-FV", "TVY7FV", "TV-Y7FV" -> "TV-Y7"
                "TV-G", "TVG" -> "TV-G"
                "TV-PG", "TVPG" -> "TV-PG"
                "TV-14", "TV14" -> "TV-14"
                "TV-MA", "TVMA" -> "TV-MA"
                "G", "U", "AL", "ALL" -> "G"
                "PG" -> "PG"
                "PG-13", "PG13", "12", "12A", "M" -> "PG-13"
                "R", "15", "16", "MA15+" -> "R"
                "NC-17", "NC17", "X", "18", "18+", "R18+", "AO", "ADULT" -> "NC-17"
                else -> null
            }
        }

        /**
         * Evaluates whether a movie or TV title passes the 6-step maturity ceiling and
         * independent Unrated/NR isolation rule in memory.
         */
        fun matchesRating(
            rawRating: String?,
            isShow: Boolean,
            maxStep: Int = DEFAULT_STEP,
            includeUnrated: Boolean = true
        ): Boolean {
            val tier = fromStep(maxStep)
            val normalized = normalizeCertification(rawRating)
            // Keep Unrated / NR titles strictly isolated from numeric ceiling inclusion unless explicitly enabled
            if (normalized == null) {
                return includeUnrated
            }
            val isTvCert = normalized.startsWith("TV-")
            val allowed = when {
                isTvCert -> tier.allowedTvCertifications()
                !isShow -> tier.allowedMovieCertifications()
                else -> tier.allowedMovieCertifications() + tier.allowedTvCertifications()
            }
            return normalized in allowed
        }
    }
}

/**
 * 4-option Watched filter mode rendered as the top dropdown in the Filters drawer.
 * Defaults to [DIM_WATCHED] (50% poster opacity on watched items).
 */
enum class WatchedFilterMode(val key: String, val label: String) {
    DIM_WATCHED("dim_watched", "Dim Watched"),
    HIDE_WATCHED("hide_watched", "Hide Watched"),
    SHOW_WATCHED("show_watched", "Show Watched"),
    SHOW_ONLY_WATCHED("show_only_watched", "Show Only Watched");

    fun next(): WatchedFilterMode = when (this) {
        DIM_WATCHED -> HIDE_WATCHED
        HIDE_WATCHED -> SHOW_WATCHED
        SHOW_WATCHED -> SHOW_ONLY_WATCHED
        SHOW_ONLY_WATCHED -> DIM_WATCHED
    }

    companion object {
        val ORDERED_OPTIONS: List<WatchedFilterMode> = listOf(
            DIM_WATCHED,
            HIDE_WATCHED,
            SHOW_WATCHED,
            SHOW_ONLY_WATCHED
        )

        fun fromKey(raw: String?): WatchedFilterMode? = when (raw?.trim()?.lowercase(Locale.US)) {
            "dim_watched", "dim" -> DIM_WATCHED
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
     * Curated 14 major Streaming Services arranged in 7 clean 2-column rows inside the
     * right-hand Filters Drawer (no "My Subscriptions" toggle on vSeeBox):
     * Row 1: Netflix      | Max / HBO
     * Row 2: Hulu         | Disney+
     * Row 3: Prime Video  | Paramount+
     * Row 4: Peacock      | Apple TV+
     * Row 5: AMC / AMC+   | FX
     * Row 6: Showtime     | Starz
     * Row 7: Hallmark     | Broadcast TV
     */
    val MAJOR_DRAWER_SERVICES: List<String> = listOf(
        "Netflix",
        "Max / HBO",
        "Hulu",
        "Disney+",
        "Prime Video",
        "Paramount+",
        "Peacock",
        "Apple TV+",
        "AMC / AMC+",
        "FX",
        "Showtime",
        "Starz",
        "Hallmark",
        "Broadcast TV"
    )

    val MAJOR_DRAWER_SERVICE_ROWS: List<Pair<String, String>> = MAJOR_DRAWER_SERVICES
        .chunked(2)
        .map { it[0] to it[1] }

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

    /** All Hallmark family networks/services aggregated under the single "Hallmark" entry. */
    val HALLMARK_FAMILY_ALIASES: Set<String> = setOf(
        "hallmark",
        "hallmark channel",
        "hallmark mystery",
        "hallmark movies & mysteries",
        "hallmark movies and mysteries",
        "hallmark movies",
        "hallmark movies and mysteries",
        "hallmark movies now",
        "hallmark family",
        "hallmark drama",
        "hallmark+",
        "hallmark plus",
        "hallmark tv",
        "hallmark+ amazon channel",
        "hallmark movies now amazon channel"
    )

    private val BROADCAST_TV_TOKENS = setOf(
        "broadcasttv",
        "abc", "abcnetwork", "abctelevision",
        "cbs", "cbstelevision", "cbstelevisionnetwork",
        "nbc", "nbctelevision",
        "fox", "foxnetwork", "foxbroadcasting", "foxbroadcastingcompany"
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

    /** Strips `+`, spaces, hyphens, slashes, and casing for punctuation-safe comparison. */
    fun normalizeServiceToken(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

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
        val compact = normalizeServiceToken(trimmed)
        if (lower in HALLMARK_FAMILY_ALIASES || lower.startsWith("hallmark") || compact.startsWith("hallmark")) {
            return "Hallmark"
        }
        if (lower == "max / hbo" || compact == "maxhbo") return "Max / HBO"
        if (lower == "amc / amc+" || compact == "amcamc") return "AMC / AMC+"
        if (lower == "broadcast tv" || compact == "broadcasttv") return "Broadcast TV"
        return when (lower) {
            "netflix", "netflix basic with ads", "netflix standard with ads", "netflix kids" -> "Netflix"
            "disney+", "disney plus", "disneyplus", "disney+ hotstar", "disney channel", "disney xd", "disney" -> "Disney+"
            "amazon", "amazon prime", "amazon prime video", "prime", "prime video", "prime video with ads", "amazon studios", "amazon video", "amazon prime video with ads" -> "Prime"
            "crunchyroll", "crunchyroll amazon channel" -> "Crunchyroll"
            "paramount+", "paramount plus", "paramountplus", "paramount+ with showtime", "paramount plus with showtime", "paramount+ amazon channel", "paramount plus apple tv channel", "cbs all access" -> "Paramount+"
            "apple", "apple tv", "apple tv+", "appletv", "appletv+", "apple tv plus", "apple tv+ amazon channel", "apple tv plus amazon channel" -> "Apple"
            "peacock", "peacock premium", "peacock premium plus", "peacock tv" -> "Peacock"
            "hulu" -> "Hulu"
            "showtime", "sho", "showtime anytime", "showtime amazon channel", "showtime apple tv channel" -> "Showtime"
            "starz", "starz play", "starzplay", "starz encore", "starz amazon channel", "starz apple tv channel" -> "Starz"
            "angel", "angel studios" -> "Angel"
            "cbs", "cbs television", "cbs television network" -> "CBS"
            "nbc", "nbc television" -> "NBC"
            "abc", "abc network", "abc television" -> "ABC"
            "espn", "espn+", "espn plus" -> "ESPN"
            "pbs", "pbs kids", "pbs masterpiece", "pbs amazon channel" -> "PBS"
            "cw", "the cw" -> "CW"
            "fox", "fox network", "fox broadcasting", "fox broadcasting company" -> "Fox"
            "max", "hbo max", "hbomax", "max amazon channel", "hbo max amazon channel", "max apple tv channel" -> "Max"
            "hbo", "hbo now", "hbo go" -> "HBO"
            "usa", "usa netw", "usa network" -> "USA Network"
            "fx", "fx networks" -> "FX"
            "fxx" -> "FXX"
            "amc", "amc networks" -> "AMC"
            "amc+", "amc plus", "amc+ amazon channel", "amc+ roku premium channel", "amc plus apple tv channel" -> "AMC+"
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

    /**
     * Expands a service filter pill (such as "Max / HBO", "Prime Video", "Apple TV+",
     * "AMC / AMC+", "Hallmark", or "Broadcast TV") into its punctuation-stripped brand aliases.
     */
    fun brandTokensFor(serviceLabel: String): Set<String> {
        val compact = normalizeServiceToken(serviceLabel)
        if (compact.isEmpty()) return emptySet()
        return when (compact) {
            "netflix" -> setOf("netflix", "netflixbasicwithads", "netflixstandardwithads", "netflixkids")
            "max", "hbo", "hbomax", "maxhbo", "hbonow", "hbogo" ->
                setOf("max", "hbo", "hbomax", "maxhbo", "hbonow", "hbogo")
            "hulu" -> setOf("hulu")
            "disney", "disneyplus" -> setOf("disney", "disneyplus", "disneyhotstar", "disneychannel", "disneyxd")
            "prime", "primevideo", "primevideowithads", "amazon", "amazonprime", "amazonprimevideo", "amazonprimevideowithads" ->
                setOf("prime", "primevideo", "primevideowithads", "amazon", "amazonprime", "amazonprimevideo", "amazonprimevideowithads", "amazonvideo", "amazonstudios")
            "paramount", "paramountplus" ->
                setOf("paramount", "paramountplus", "cbsallaccess")
            "peacock", "peacocktv", "peacockpremium", "peacockpremiumplus" ->
                setOf("peacock", "peacocktv", "peacockpremium", "peacockpremiumplus")
            "apple", "appletv", "appletvplus" ->
                setOf("apple", "appletv", "appletvplus")
            "amc", "amcplus", "amcamc", "amcnetworks" ->
                setOf("amc", "amcplus", "amcamc", "amcnetworks")
            "fx", "fxx", "fxnetworks" -> setOf("fx", "fxx", "fxnetworks")
            "showtime", "sho", "showtimeanytime" ->
                setOf("showtime", "sho", "showtimeanytime")
            "starz", "starzplay", "starzencore" ->
                setOf("starz", "starzplay", "starzencore")
            "hallmark" -> HALLMARK_FAMILY_ALIASES
                .map { normalizeServiceToken(it).removeSuffix("amazonchannel") }
                .filter { it.isNotEmpty() }
                .toSet() + "hallmark"
            "broadcasttv" -> BROADCAST_TV_TOKENS
            else -> {
                val canonCompact = normalizeServiceToken(canonicalize(serviceLabel))
                setOf(compact, canonCompact).filter { it.isNotEmpty() }.toSet()
            }
        }
    }

    /** Maps a service label to TMDB TV `with_networks` IDs. */
    fun tmdbNetworkIdsFor(serviceLabel: String): List<Int> = when (normalizeServiceToken(serviceLabel)) {
        "netflix" -> listOf(213)
        "max", "hbo", "hbomax", "maxhbo" -> listOf(49, 3186)
        "hulu" -> listOf(453)
        "disney", "disneyplus" -> listOf(2739)
        "prime", "primevideo", "amazon", "amazonprime", "amazonprimevideo" -> listOf(1024)
        "paramount", "paramountplus" -> listOf(4330)
        "peacock" -> listOf(3353)
        "apple", "appletv", "appletvplus" -> listOf(2552)
        "amc", "amcplus", "amcamc" -> listOf(174)
        "fx", "fxx" -> listOf(88)
        "showtime", "sho" -> listOf(67)
        "starz" -> listOf(318)
        "hallmark" -> listOf(384, 1525, 2158)
        "broadcasttv" -> listOf(2, 16, 6, 19)
        "abc" -> listOf(2)
        "cbs" -> listOf(16)
        "nbc" -> listOf(6)
        "fox" -> listOf(19)
        else -> emptyList()
    }

    /** Maps a service label to TMDB US `with_watch_providers` IDs (`watch_region=US`). */
    fun tmdbWatchProviderIdsFor(serviceLabel: String): List<Int> = when (normalizeServiceToken(serviceLabel)) {
        "netflix" -> listOf(8)
        "max", "hbo", "hbomax", "maxhbo" -> listOf(1899, 384)
        "hulu" -> listOf(15)
        "disney", "disneyplus" -> listOf(337)
        "prime", "primevideo", "amazon", "amazonprime", "amazonprimevideo" -> listOf(9)
        "paramount", "paramountplus" -> listOf(531)
        "peacock" -> listOf(386, 387)
        "apple", "appletv", "appletvplus" -> listOf(350)
        "amc", "amcplus", "amcamc" -> listOf(526, 528)
        "fx", "fxx" -> listOf(15, 258)
        "showtime", "sho" -> listOf(37, 1770)
        "starz" -> listOf(43)
        "hallmark" -> listOf(290, 2100)
        "broadcasttv" -> listOf(15, 386, 531)
        else -> emptyList()
    }

    /** Pipe-separated TMDB `with_networks` query parameter for TV Discover (OR logic). */
    fun toTmdbWithNetworksParam(selectedServices: Collection<String>): String? =
        selectedServices
            .flatMap { tmdbNetworkIdsFor(it) }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.joinToString("|")

    /** Pipe-separated TMDB `with_watch_providers` query parameter for Movies Discover (`watch_region=US`, OR logic). */
    fun toTmdbWithWatchProvidersParam(selectedServices: Collection<String>): String? =
        selectedServices
            .flatMap { tmdbWatchProviderIdsFor(it) }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.joinToString("|")

    fun slugFor(serviceName: String): String =
        serviceName.trim()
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
     * Multi-select OR predicate:
     * - Returns true when [selectedServices] is empty ("All Services").
     * - Uses the hero bar's resolved originating service/network as primary source of truth AND
     *   matches against US streaming providers ([itemServices] / [itemNetworks]) when available
     *   or when a movie has no originating network.
     * - Normalizes brand aliases (HBO/Max, Paramount+/Paramount Plus, Hallmark family, Prime Video,
     *   Apple TV+, AMC/AMC+, Broadcast TV) and strips `+`, spaces, hyphens, and casing.
     */
    fun matchesAny(
        itemServices: Collection<String>,
        itemNetworks: Collection<String>,
        selectedServices: Collection<String>,
        originatingService: String? = null
    ): Boolean {
        if (selectedServices.isEmpty()) return true
        val selectedGroups = selectedServices
            .map { brandTokensFor(it) }
            .filter { it.isNotEmpty() }
        if (selectedGroups.isEmpty()) return true

        val resolvedOriginating = originatingService?.takeIf { it.isNotBlank() }
            ?: resolveOriginatingService(services = itemServices, networks = itemNetworks)

        val itemRawCandidates = buildList {
            if (resolvedOriginating.isNotBlank()) add(resolvedOriginating)
            addAll(itemNetworks)
            addAll(itemServices)
        }
        val itemTokens = buildSet {
            itemRawCandidates.forEach { raw ->
                val rawNorm = normalizeServiceToken(raw)
                val strippedAddon = rawNorm
                    .removeSuffix("amazonchannel")
                    .removeSuffix("appletvchannel")
                    .removeSuffix("rokupremiumchannel")
                if (strippedAddon.isNotEmpty()) {
                    add(strippedAddon)
                } else if (rawNorm.isNotEmpty()) {
                    add(rawNorm)
                }
                val canon = canonicalize(raw)
                val canonNorm = normalizeServiceToken(canon)
                if (canonNorm.isNotEmpty()) add(canonNorm)
                if (rawNorm.contains("paramount") && rawNorm.contains("showtime")) {
                    add("paramount")
                    add("paramountplus")
                    add("showtime")
                }
                if (rawNorm.contains("fxonhulu")) {
                    add("fx")
                    add("hulu")
                }
                if (rawNorm.startsWith("hallmark") || canonNorm.startsWith("hallmark")) {
                    add("hallmark")
                }
            }
        }
        if (itemTokens.isEmpty()) return false

        return selectedGroups.any { targetTokens ->
            targetTokens.any { target ->
                target in itemTokens || itemTokens.any { token ->
                    (target.length >= 4 && token.contains(target)) ||
                        (token.length >= 4 && target.contains(token))
                }
            }
        }
    }
}

/**
 * Lightweight cached service/provider enrichment resolved by hero/preview/header TMDB lookups
 * so list, rail, watchlist, discover, and calendar cards can match Streaming Services filters
 * even when their initial list payload has empty `services` and `networks`.
 */
data class CachedCardServiceInfo(
    val originatingService: String = "",
    val usStreamingServices: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = originatingService.isBlank() && usStreamingServices.isEmpty()

    fun mergedWith(other: CachedCardServiceInfo?): CachedCardServiceInfo {
        if (other == null || other.isEmpty) return this
        val resolvedOriginating = originatingService.ifBlank { other.originatingService }
        val combined = (usStreamingServices + other.usStreamingServices)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
        return CachedCardServiceInfo(
            originatingService = resolvedOriginating,
            usStreamingServices = combined
        )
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
    val excludedGenres: List<String> = emptyList(),
    val allGenres: Boolean = false,
    val langs: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val excludedServices: List<String> = emptyList(),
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
    // 6-step Maturity Rating ceiling (1=Kids .. 6=Adults Only / No Cap) + independent Unrated/NR isolation toggle
    val maturityMaxStep: Int = MaturityRatingTier.DEFAULT_STEP,
    val includeUnrated: Boolean = true,
    val region: String? = null,
    val status: String? = null,
    // 0–10 TMDB rating scale filter (legacy traktRatingMin/Max preserved for JSON fallback)
    val tmdbRatingMin: Double? = null,
    val tmdbRatingMax: Double? = null,
    val traktRatingMin: Double? = null,
    val traktRatingMax: Double? = null,
    // Default Watched filter: Dim Watched (50% poster opacity); Default CAM Releases filter: Hide CAM
    val watchedFilter: WatchedFilterMode? = WatchedFilterMode.DIM_WATCHED,
    val showWatched: Boolean = true,
    val showWatchlisted: Boolean = true,
    val camFilter: CamFilterMode? = CamFilterMode.HIDE_CAM,
    // PARENTAL GUIDANCE section: 5 dual-thumb sliders rated 0..10
    val pgSexNudity: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgViolenceGore: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgProfanity: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgAlcoholDrugsSmoking: ParentalGuidanceRange = ParentalGuidanceRange.ANY,
    val pgFrighteningIntense: ParentalGuidanceRange = ParentalGuidanceRange.ANY
) {
    val effectiveMaturityTier: MaturityRatingTier
        get() = MaturityRatingTier.fromStep(maturityMaxStep)

    val isMaturityFilterActive: Boolean
        get() = effectiveMaturityTier != MaturityRatingTier.ADULTS_ONLY || !includeUnrated || certification != null

    val effectiveWatchedFilter: WatchedFilterMode
        get() = watchedFilter ?: if (showWatched) WatchedFilterMode.DIM_WATCHED else WatchedFilterMode.HIDE_WATCHED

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

    /**
     * Updates the 6-step Maturity Rating ceiling:
     * - Automatically turns OFF `includeUnrated` when lowered to Step 5 or below.
     * - Defaults `includeUnrated` ON when returned to Step 6 (Adults Only / No Cap).
     */
    fun withMaturityStep(step: Int): EmberFilters {
        val clamped = step.coerceIn(MaturityRatingTier.MIN_STEP, MaturityRatingTier.DEFAULT_STEP)
        val tier = MaturityRatingTier.fromStep(clamped)
        return copy(
            maturityMaxStep = clamped,
            includeUnrated = clamped >= MaturityRatingTier.DEFAULT_STEP,
            certification = if (clamped >= MaturityRatingTier.DEFAULT_STEP) null else tier.ceilingLabel
        )
    }

    fun withIncludeUnrated(enabled: Boolean): EmberFilters = copy(includeUnrated = enabled)

    fun resetMaturityRating(): EmberFilters = copy(
        maturityMaxStep = MaturityRatingTier.DEFAULT_STEP,
        includeUnrated = true,
        certification = null
    )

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
            genres.isNotEmpty() || excludedGenres.isNotEmpty(),
            langs.isNotEmpty(),
            services.isNotEmpty() || excludedServices.isNotEmpty(),
            networks.isNotEmpty() || networkGroups.isNotEmpty(),
            yearMin != null || yearMax != null || decade != null,
            imdbMin != null || imdbMax != null,
            rtMin != null,
            votesMin != null,
            fourK,
            effectiveCamFilter != CamFilterMode.HIDE_CAM,
            activeSortOption != null,
            runtimeMin != null || runtimeMax != null,
            isMaturityFilterActive,
            region != null,
            status != null,
            effectiveTmdbRatingMin != null || effectiveTmdbRatingMax != null,
            effectiveWatchedFilter != WatchedFilterMode.DIM_WATCHED,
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
        if (excludedServices.isNotEmpty()) {
            add(
                if (excludedServices.size <= 2) excludedServices.joinToString(", ") { "-$it" }
                else "-Services (${excludedServices.size})"
            )
        }
        if (genres.isNotEmpty()) add(genres.joinToString(", "))
        if (excludedGenres.isNotEmpty()) add(excludedGenres.joinToString(", ") { "-$it" })
        decade?.let { add(TraktFilterOptions.releaseDateLabel(it)) }
        if (yearMin != null || yearMax != null) {
            add("${yearMin ?: 1950}–${yearMax ?: 2026}")
        }
        if (runtimeMin != null || runtimeMax != null) {
            add("${runtimeMin ?: 0}–${runtimeMax ?: 240}m")
        }
        if (isMaturityFilterActive) {
            add(effectiveMaturityTier.statusBadge(includeUnrated))
        }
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
            WatchedFilterMode.DIM_WATCHED -> add(WatchedFilterMode.DIM_WATCHED.label)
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
        obj.put("excludedGenres", org.json.JSONArray(excludedGenres))
        obj.put("allGenres", allGenres)
        obj.put("langs", org.json.JSONArray(langs))
        obj.put("services", org.json.JSONArray(services))
        obj.put("excludedServices", org.json.JSONArray(excludedServices))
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
        obj.put("maturityMaxStep", maturityMaxStep)
        obj.put("includeUnrated", includeUnrated)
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

    /**
     * Translates active Genre & Maturity Rating selections into Trakt API query parameters:
     * - `genres`: comma-separated lowercase Trakt slugs (e.g. "action,adventure,science-fiction")
     * - `certifications`: comma-separated lowercase Trakt certification slugs (e.g. "g,pg,pg-13")
     */
    fun toTraktQueryParams(): Map<String, String> = buildMap {
        TraktGenreGridSpec.toTraktGenreSlugsParam(genres)?.let { put("genres", it) }
        if (isMaturityFilterActive) {
            effectiveMaturityTier.toTraktCertificationsParam(
                mediaType = type,
                includeUnrated = includeUnrated
            )?.let { put("certifications", it) }
        }
    }

    /**
     * Translates active Streaming Services, Genres, and Maturity Rating selections into TMDB
     * Discover query parameters:
     * - TV (`isShow == true`): `with_networks` (pipe-separated TMDB network IDs)
     * - Movies (`isShow == false`): `with_watch_providers` (pipe-separated TMDB provider IDs) + `watch_region=US`
     * - Genres: `with_genres` (pipe-separated TMDB genre IDs)
     * - Maturity Rating: `certification_country=US` + `certification` (pipe-separated uppercase US certs)
     */
    fun toTmdbDiscoverQueryParams(isShow: Boolean): Map<String, String> = buildMap {
        if (isShow) {
            StreamingServiceCatalog.toTmdbWithNetworksParam(services)?.let {
                put("with_networks", it)
            }
        } else {
            StreamingServiceCatalog.toTmdbWithWatchProvidersParam(services)?.let {
                put("with_watch_providers", it)
                put("watch_region", "US")
            }
        }
        TraktGenreGridSpec.toTmdbGenreIdsParam(genres, isShow = isShow)?.let {
            put("with_genres", it)
        }
        if (isMaturityFilterActive) {
            effectiveMaturityTier.toTmdbUsCertificationsParam(
                isShow = isShow,
                includeUnrated = includeUnrated
            )?.let { certParam ->
                put("certification_country", "US")
                put("certification", certParam)
            }
        }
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
        if (isMaturityFilterActive) {
            effectiveMaturityTier.toTraktCertificationsParam(
                mediaType = type,
                includeUnrated = includeUnrated
            )?.let { add("certifications" to it) }
        }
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
        add("per" to "20")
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
                        if (obj.optBoolean("showWatched", true)) WatchedFilterMode.DIM_WATCHED else WatchedFilterMode.HIDE_WATCHED
                    } else {
                        WatchedFilterMode.DIM_WATCHED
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
                    excludedGenres = listOfStrings("excludedGenres"),
                    allGenres = obj.optBoolean("allGenres", false),
                    langs = listOfStrings("langs"),
                    services = listOfStrings("services"),
                    excludedServices = listOfStrings("excludedServices"),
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
                    maturityMaxStep = (optIntOrNull("maturityMaxStep") ?: MaturityRatingTier.DEFAULT_STEP)
                        .coerceIn(MaturityRatingTier.MIN_STEP, MaturityRatingTier.DEFAULT_STEP),
                    includeUnrated = obj.optBoolean(
                        "includeUnrated",
                        (optIntOrNull("maturityMaxStep") ?: MaturityRatingTier.DEFAULT_STEP) >= MaturityRatingTier.DEFAULT_STEP
                    ),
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
    private fun parseDigitsDoubleOrNull(raw: String): Double? {
        if (raw.isEmpty()) return null
        var value = 0L
        var foundDigit = false
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch in '0'..'9') {
                foundDigit = true
                value = value * 10L + (ch - '0')
            }
        }
        return if (foundDigit) value.toDouble() else null
    }

    fun resolveCachedServiceInfo(
        card: EmberCard,
        serviceCacheByKey: Map<String, CachedCardServiceInfo>
    ): CachedCardServiceInfo? {
        if (serviceCacheByKey.isEmpty()) return null
        var merged: CachedCardServiceInfo? = null
        if (card.key.isNotBlank()) {
            serviceCacheByKey[card.key]?.let { merged = it }
        }
        val mediaKey = card.toProgressMediaKey()
        if (mediaKey.isNotBlank() && mediaKey != card.key) {
            serviceCacheByKey[mediaKey]?.let { hit ->
                merged = if (merged == null) hit else merged!!.mergedWith(hit)
            }
        }
        val tmdbId = card.tmdbId
        if (tmdbId > 0) {
            val k1 = if (card.isShow) "tv_$tmdbId" else "movie_$tmdbId"
            if (k1 != card.key && k1 != mediaKey) {
                serviceCacheByKey[k1]?.let { hit ->
                    merged = if (merged == null) hit else merged!!.mergedWith(hit)
                }
            }
            val k2 = if (card.isShow) "show/$tmdbId" else "movie/$tmdbId"
            if (k2 != card.key && k2 != mediaKey && k2 != k1) {
                serviceCacheByKey[k2]?.let { hit ->
                    merged = if (merged == null) hit else merged!!.mergedWith(hit)
                }
            }
        }
        return merged
    }

    fun matches(
        card: EmberCard,
        query: String = "",
        filters: EmberFilters = EmberFilters(),
        watchedKeys: Set<String> = emptySet(),
        watchlistedKeys: Set<String> = emptySet(),
        todayIso: String = TraktFilterOptions.todayIsoDate(),
        serviceCacheByKey: Map<String, CachedCardServiceInfo> = emptyMap(),
        episodeAirDatesByShowKey: Map<String, List<String>> = emptyMap()
    ): Boolean {
        val cleanQuery = if (query.isBlank()) "" else query.trim().lowercase(Locale.US)
        val normalizedLangs = if (filters.langs.isEmpty()) emptySet() else {
            filters.langs.mapTo(HashSet(filters.langs.size)) { it.trim().lowercase(Locale.US) }
        }
        val yearBounds = if (filters.decade == "recent" && filters.yearMin == null && filters.yearMax == null) {
            null
        } else {
            filters.effectiveYearBounds()
        }
        return matchesPrecomputed(
            card = card,
            cleanQuery = cleanQuery,
            filters = filters,
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistedKeys,
            todayIso = todayIso,
            serviceCacheByKey = serviceCacheByKey,
            episodeAirDatesByShowKey = episodeAirDatesByShowKey,
            normalizedLangs = normalizedLangs,
            effYearMin = yearBounds?.first,
            effYearMax = yearBounds?.second,
            tmdbMin = filters.effectiveTmdbRatingMin,
            tmdbMax = filters.effectiveTmdbRatingMax
        )
    }

    private fun resolveShowCandidateAirDates(
        card: EmberCard,
        episodeAirDatesByShowKey: Map<String, List<String>>
    ): List<String> {
        val dates = LinkedHashSet<String>()
        if (episodeAirDatesByShowKey.isNotEmpty()) {
            val candidateKeys = buildList {
                add(card.key)
                val slashNormalized = card.key.replace('/', '_')
                if (slashNormalized != card.key) add(slashNormalized)
                val mk = card.toProgressMediaKey()
                if (mk.isNotBlank()) add(mk)
                if (card.tmdbId > 0) {
                    add("tv_${card.tmdbId}")
                    add("show_${card.tmdbId}")
                }
            }.distinct()
            candidateKeys.forEach { k ->
                episodeAirDatesByShowKey[k]?.forEach { if (it.isNotBlank()) dates.add(it.trim()) }
            }
        }
        card.lastAirDate?.trim()?.takeIf { it.isNotBlank() }?.let { dates.add(it) }
        card.releaseDate?.trim()?.takeIf { it.isNotBlank() }?.let { dates.add(it) }
        return dates.toList()
    }

    private fun matchesPrecomputed(
        card: EmberCard,
        cleanQuery: String,
        filters: EmberFilters,
        watchedKeys: Set<String>,
        watchlistedKeys: Set<String>,
        todayIso: String,
        serviceCacheByKey: Map<String, CachedCardServiceInfo>,
        episodeAirDatesByShowKey: Map<String, List<String>>,
        normalizedLangs: Set<String>,
        effYearMin: Int?,
        effYearMax: Int?,
        tmdbMin: Double?,
        tmdbMax: Double?
    ): Boolean {
        if (!filters.matchesCamPolicy(card)) return false

        when (filters.type) {
            "show" -> if (!card.isShow) return false
            "movie" -> if (card.isShow) return false
        }

        // Top Watched 4-option filter (Dim Watched / Hide Watched / Show Watched / Show Only Watched) & Watchlisted toggle
        val effectiveWatchedFilter = filters.effectiveWatchedFilter
        val needMediaKey = (effectiveWatchedFilter != WatchedFilterMode.SHOW_WATCHED &&
            effectiveWatchedFilter != WatchedFilterMode.DIM_WATCHED) || !filters.showWatchlisted
        val mediaKey = if (needMediaKey) card.toProgressMediaKey() else ""
        if (effectiveWatchedFilter == WatchedFilterMode.HIDE_WATCHED ||
            effectiveWatchedFilter == WatchedFilterMode.SHOW_ONLY_WATCHED
        ) {
            val isCardWatched = mediaKey in watchedKeys || card.key in watchedKeys
            when (effectiveWatchedFilter) {
                WatchedFilterMode.HIDE_WATCHED -> if (isCardWatched) return false
                WatchedFilterMode.SHOW_ONLY_WATCHED -> if (!isCardWatched) return false
                WatchedFilterMode.DIM_WATCHED,
                WatchedFilterMode.SHOW_WATCHED -> Unit
            }
        }
        if (!filters.showWatchlisted && (mediaKey in watchlistedKeys || card.key in watchlistedKeys)) {
            return false
        }

        if (cleanQuery.isNotEmpty()) {
            val matchesTitle = card.title.contains(cleanQuery, ignoreCase = true)
            val matchesGenre = !matchesTitle && card.genres.any { it.contains(cleanQuery, ignoreCase = true) }
            val matchesYear = !matchesTitle && !matchesGenre && card.year?.toString()?.contains(cleanQuery) == true
            val matchesStatus = !matchesTitle && !matchesGenre && !matchesYear &&
                card.catalogStatus?.contains(cleanQuery, ignoreCase = true) == true
            if (!matchesTitle && !matchesGenre && !matchesYear && !matchesStatus) {
                return false
            }
        }

        if (filters.services.isNotEmpty() || filters.excludedServices.isNotEmpty()) {
            val cachedServiceInfo = resolveCachedServiceInfo(card, serviceCacheByKey)
            val combinedServices = if (cachedServiceInfo == null || cachedServiceInfo.usStreamingServices.isEmpty()) {
                card.services
            } else if (card.services.isEmpty()) {
                cachedServiceInfo.usStreamingServices
            } else {
                ArrayList<String>(card.services.size + cachedServiceInfo.usStreamingServices.size).apply {
                    addAll(card.services)
                    addAll(cachedServiceInfo.usStreamingServices)
                }
            }
            val resolvedOriginating = card.originatingService().ifBlank {
                cachedServiceInfo?.originatingService.orEmpty()
            }
            if (filters.excludedServices.isNotEmpty() &&
                StreamingServiceCatalog.matchesAny(
                    itemServices = combinedServices,
                    itemNetworks = card.networks,
                    selectedServices = filters.excludedServices,
                    originatingService = resolvedOriginating
                )
            ) {
                return false
            }
            if (filters.services.isNotEmpty() &&
                !StreamingServiceCatalog.matchesAny(
                    itemServices = combinedServices,
                    itemNetworks = card.networks,
                    selectedServices = filters.services,
                    originatingService = resolvedOriginating
                )
            ) {
                return false
            }
        }

        if (filters.excludedGenres.isNotEmpty()) {
            if (TraktGenreGridSpec.matchesCardGenres(
                    cardGenres = card.genres,
                    selectedGenres = filters.excludedGenres,
                    matchAll = false
                )
            ) {
                return false
            }
        }

        if (filters.genres.isNotEmpty()) {
            if (!TraktGenreGridSpec.matchesCardGenres(
                    cardGenres = card.genres,
                    selectedGenres = filters.genres,
                    matchAll = filters.allGenres
                )
            ) {
                return false
            }
        }

        if (filters.isMaturityFilterActive) {
            if (!MaturityRatingTier.matchesRating(
                    rawRating = card.rated,
                    isShow = card.isShow,
                    maxStep = filters.maturityMaxStep,
                    includeUnrated = filters.includeUnrated
                )
            ) {
                return false
            }
        }

        if (normalizedLangs.isNotEmpty() && !card.lang.isNullOrBlank()) {
            val langNorm = card.lang.trim().lowercase(Locale.US)
            if (langNorm !in normalizedLangs) {
                return false
            }
        }

        // Release Date ("recent" = past 24 months) or Decade / Released year range.
        // For TV shows, match against episode air dates (plus lastAirDate & releaseDate) rather than only show start year.
        if (filters.decade == "recent" && filters.yearMin == null && filters.yearMax == null) {
            if (card.isShow) {
                val showDates = resolveShowCandidateAirDates(card, episodeAirDatesByShowKey)
                val anyRecent = if (showDates.isNotEmpty()) {
                    showDates.any { d -> TraktFilterOptions.isWithinRecent24Months(d, null, todayIso) }
                } else {
                    TraktFilterOptions.isWithinRecent24Months(card.releaseDate, card.year, todayIso)
                }
                if (!anyRecent) return false
            } else {
                if (!TraktFilterOptions.isWithinRecent24Months(card.releaseDate, card.year, todayIso)) {
                    return false
                }
            }
        } else if (effYearMin != null || effYearMax != null) {
            if (card.isShow) {
                val showYears = buildList {
                    resolveShowCandidateAirDates(card, episodeAirDatesByShowKey).forEach { d ->
                        d.take(4).toIntOrNull()?.let { add(it) }
                    }
                    card.year?.let { add(it) }
                }.distinct()
                if (showYears.isEmpty()) return false
                val anyInRange = showYears.any { y ->
                    (effYearMin == null || y >= effYearMin) && (effYearMax == null || y <= effYearMax)
                }
                if (!anyInRange) return false
            } else {
                val y = card.year ?: card.releaseDate?.take(4)?.toIntOrNull() ?: return false
                if (effYearMin != null && y < effYearMin) return false
                if (effYearMax != null && y > effYearMax) return false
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
        if (tmdbMin != null || (tmdbMax != null && tmdbMax < 10.0)) {
            val rating = card.tmdbRating?.takeIf { it > 0.0 } ?: card.imdb?.takeIf { it > 0.0 } ?: return false
            if (tmdbMin != null && rating < tmdbMin) return false
            if (tmdbMax != null && tmdbMax < 10.0 && rating > tmdbMax) return false
        }

        // Explicit IMDb range if set separately
        val imdbMin = filters.imdbMin
        val imdbMax = filters.imdbMax
        if (imdbMin != null || (imdbMax != null && imdbMax < 10.0)) {
            val rating = card.imdb?.takeIf { it > 0.0 } ?: return false
            if (imdbMin != null && rating < imdbMin) return false
            if (imdbMax != null && imdbMax < 10.0 && rating > imdbMax) return false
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
            val q = card.quality.orEmpty()
            if (!q.contains("4K", ignoreCase = true) &&
                !q.contains("2160", ignoreCase = true) &&
                !q.contains("UHD", ignoreCase = true)
            ) {
                return false
            }
        }

        return true
    }

    private fun normalizedReleaseDateKey(releaseDate: String?, year: Int?): String? {
        val raw = releaseDate?.trim().orEmpty()
        if (raw.length >= 10 && raw[4] == '-' && raw[7] == '-') return raw.substring(0, 10)
        if (raw.length >= 4 && raw[0].isDigit() && raw[1].isDigit() && raw[2].isDigit() && raw[3].isDigit()) {
            return "${raw.substring(0, 4)}-01-01"
        }
        val y = year?.takeIf { it > 0 } ?: return null
        return when {
            y >= 1000 -> "$y-01-01"
            y >= 100 -> "0$y-01-01"
            y >= 10 -> "00$y-01-01"
            else -> "000$y-01-01"
        }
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

    private class CardSortEntry(
        val card: EmberCard,
        val titleKey: String,
        val dateKey: String?,
        val scoreKey: Double?
    )

    private class DiscoverSortEntry(
        val item: com.example.data.repository.CuratedDiscoverItem,
        val titleKey: String,
        val dateKey: String?,
        val scoreKey: Double?
    )

    fun sortCards(
        cards: List<EmberCard>,
        option: EmberSortOption?,
        direction: EmberSortDirection = option?.defaultDirection ?: EmberSortDirection.DESC
    ): List<EmberCard> {
        if (option == null || cards.size <= 1) return cards
        val asc = direction == EmberSortDirection.ASC
        val entries = ArrayList<CardSortEntry>(cards.size)
        for (c in cards) {
            entries.add(
                CardSortEntry(
                    card = c,
                    titleKey = if (option == EmberSortOption.ALPHABETICAL) {
                        c.title.trim().lowercase(Locale.US)
                    } else {
                        c.title.lowercase(Locale.US)
                    },
                    dateKey = if (option == EmberSortOption.RELEASE_DATE) {
                        normalizedReleaseDateKey(c.releaseDate, c.year)
                    } else null,
                    scoreKey = when (option) {
                        EmberSortOption.IMDB_RATING,
                        EmberSortOption.ROTTEN_TOMATOES,
                        EmberSortOption.META_RATING -> resolveRatingScoreWithTraktFallback(
                            option, c.imdb, c.rt, c.mc, c.traktRating
                        )
                        else -> null
                    }
                )
            )
        }
        val comparator: Comparator<CardSortEntry> = when (option) {
            EmberSortOption.ALPHABETICAL -> Comparator { a, b ->
                if (asc) a.titleKey.compareTo(b.titleKey) else b.titleKey.compareTo(a.titleKey)
            }
            EmberSortOption.RELEASE_DATE -> Comparator { a, b ->
                val da = a.dateKey
                val db = b.dateKey
                when {
                    da == null && db == null -> a.titleKey.compareTo(b.titleKey)
                    da == null -> 1
                    db == null -> -1
                    else -> {
                        val cmp = if (asc) da.compareTo(db) else db.compareTo(da)
                        if (cmp != 0) cmp else a.titleKey.compareTo(b.titleKey)
                    }
                }
            }
            EmberSortOption.IMDB_RATING,
            EmberSortOption.ROTTEN_TOMATOES,
            EmberSortOption.META_RATING -> Comparator { a, b ->
                val sa = a.scoreKey
                val sb = b.scoreKey
                when {
                    sa == null && sb == null -> a.titleKey.compareTo(b.titleKey)
                    sa == null -> 1
                    sb == null -> -1
                    else -> {
                        val cmp = if (asc) sa.compareTo(sb) else sb.compareTo(sa)
                        if (cmp != 0) cmp else a.titleKey.compareTo(b.titleKey)
                    }
                }
            }
        }
        entries.sortWith(comparator)
        return List(entries.size) { entries[it].card }
    }

    fun filterAndSort(
        cards: List<EmberCard>,
        query: String = "",
        filters: EmberFilters = EmberFilters(),
        watchedKeys: Set<String> = emptySet(),
        watchlistedKeys: Set<String> = emptySet(),
        todayIso: String = TraktFilterOptions.todayIsoDate(),
        serviceCacheByKey: Map<String, CachedCardServiceInfo> = emptyMap(),
        episodeAirDatesByShowKey: Map<String, List<String>> = emptyMap(),
        applySort: Boolean = true
    ): List<EmberCard> {
        if (cards.isEmpty()) return emptyList()
        val resolvedTodayIso = todayIso.ifBlank { TraktFilterOptions.todayIsoDate() }
        val cleanQuery = if (query.isBlank()) "" else query.trim().lowercase(Locale.US)
        val normalizedLangs = if (filters.langs.isEmpty()) emptySet() else {
            filters.langs.mapTo(HashSet(filters.langs.size)) { it.trim().lowercase(Locale.US) }
        }
        val yearBounds = if (filters.decade == "recent" && filters.yearMin == null && filters.yearMax == null) {
            null
        } else {
            filters.effectiveYearBounds()
        }
        val tmdbMin = filters.effectiveTmdbRatingMin
        val tmdbMax = filters.effectiveTmdbRatingMax
        val filtered = ArrayList<EmberCard>(cards.size)
        for (card in cards) {
            if (matchesPrecomputed(
                    card = card,
                    cleanQuery = cleanQuery,
                    filters = filters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = watchlistedKeys,
                    todayIso = resolvedTodayIso,
                    serviceCacheByKey = serviceCacheByKey,
                    episodeAirDatesByShowKey = episodeAirDatesByShowKey,
                    normalizedLangs = normalizedLangs,
                    effYearMin = yearBounds?.first,
                    effYearMax = yearBounds?.second,
                    tmdbMin = tmdbMin,
                    tmdbMax = tmdbMax
                )
            ) {
                filtered.add(card)
            }
        }
        if (!applySort) return filtered
        val sortOpt = filters.activeSortOption
        return sortCards(filtered, sortOpt, filters.effectiveSortDirection)
    }

    /**
     * Preserves previously rendered items in their exact [pinnedKeys] order (dropping any item
     * no longer present in [filteredUnsorted]) and strictly appends newly loaded items at the
     * bottom in their arrival order, ignoring active sort order until an explicit Refresh.
     */
    fun <T> mergeAppendedOrder(
        pinnedKeys: List<String>,
        filteredUnsorted: List<T>,
        keySelector: (T) -> String
    ): List<T> {
        if (pinnedKeys.isEmpty() || filteredUnsorted.isEmpty()) return filteredUnsorted
        val byKey = LinkedHashMap<String, T>(filteredUnsorted.size)
        filteredUnsorted.forEach { item -> byKey.putIfAbsent(keySelector(item), item) }
        val result = ArrayList<T>(filteredUnsorted.size)
        val emitted = HashSet<String>(pinnedKeys.size)
        for (k in pinnedKeys) {
            val item = byKey[k]
            if (item != null && emitted.add(k)) {
                result.add(item)
            }
        }
        for (item in filteredUnsorted) {
            val k = keySelector(item)
            if (emitted.add(k)) {
                result.add(item)
            }
        }
        return result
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
        todayIso: String = TraktFilterOptions.todayIsoDate(),
        serviceCacheByKey: Map<String, CachedCardServiceInfo> = emptyMap(),
        episodeAirDatesByShowKey: Map<String, List<String>> = emptyMap(),
        applySort: Boolean = true
    ): List<com.example.data.repository.CuratedDiscoverItem> {
        if (items.isEmpty()) return emptyList()
        val resolvedTodayIso = todayIso.ifBlank { TraktFilterOptions.todayIsoDate() }
        val cleanQuery = if (query.isBlank()) "" else query.trim().lowercase(Locale.US)
        val normalizedLangs = if (filters.langs.isEmpty()) emptySet() else {
            filters.langs.mapTo(HashSet(filters.langs.size)) { it.trim().lowercase(Locale.US) }
        }
        val yearBounds = if (filters.decade == "recent" && filters.yearMin == null && filters.yearMax == null) {
            null
        } else {
            filters.effectiveYearBounds()
        }
        val tmdbMin = filters.effectiveTmdbRatingMin
        val tmdbMax = filters.effectiveTmdbRatingMax
        val effectiveCamFilter = filters.effectiveCamFilter
        val filtered = ArrayList<com.example.data.repository.CuratedDiscoverItem>(items.size)
        for (item in items) {
            val card = item.card
            val itemIsCam = item.isCam || card.isCamRelease
            when (effectiveCamFilter) {
                CamFilterMode.HIDE_CAM -> if (itemIsCam) continue
                CamFilterMode.CAM_ONLY -> if (!itemIsCam) continue
                CamFilterMode.SHOW_ALL -> Unit
            }
            val needsCopy = (itemIsCam && !card.isCam) ||
                item.networks.isNotEmpty() ||
                (card.releaseDate.isNullOrBlank() && item.releaseDate.isNotBlank()) ||
                (card.imdb == null && item.imdbRating.isNotBlank()) ||
                (card.rt == null && item.rottenTomatoes.isNotBlank()) ||
                (card.mc == null && item.metascore.isNotBlank()) ||
                (card.rated.isNullOrBlank() && item.mpaaRating.isNotBlank())
            val effectiveCard = if (!needsCopy) {
                card
            } else {
                val mergedNetworks = if (item.networks.isNotEmpty()) {
                    if (card.networks.isEmpty()) item.networks else (card.networks + item.networks).distinct()
                } else {
                    card.networks
                }
                card.copy(
                    isCam = itemIsCam || card.isCam,
                    networks = mergedNetworks,
                    releaseDate = card.releaseDate?.takeIf { it.isNotBlank() } ?: item.releaseDate.takeIf { it.isNotBlank() },
                    imdb = card.imdb ?: item.imdbRating.toDoubleOrNull(),
                    rt = card.rt ?: parseDigitsDoubleOrNull(item.rottenTomatoes),
                    mc = card.mc ?: parseDigitsDoubleOrNull(item.metascore),
                    rated = card.rated?.takeIf { it.isNotBlank() } ?: item.mpaaRating.takeIf { it.isNotBlank() }
                )
            }
            if (!matchesPrecomputed(
                    card = effectiveCard,
                    cleanQuery = "",
                    filters = filters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = watchlistedKeys,
                    todayIso = resolvedTodayIso,
                    serviceCacheByKey = serviceCacheByKey,
                    episodeAirDatesByShowKey = episodeAirDatesByShowKey,
                    normalizedLangs = normalizedLangs,
                    effYearMin = yearBounds?.first,
                    effYearMax = yearBounds?.second,
                    tmdbMin = tmdbMin,
                    tmdbMax = tmdbMax
                )
            ) {
                continue
            }
            if (cleanQuery.isNotEmpty()) {
                val matchesText =
                    card.title.contains(cleanQuery, ignoreCase = true) ||
                        item.overview.contains(cleanQuery, ignoreCase = true) ||
                        card.genres.any { it.contains(cleanQuery, ignoreCase = true) } ||
                        item.networks.any { it.contains(cleanQuery, ignoreCase = true) } ||
                        item.sourceReason.contains(cleanQuery, ignoreCase = true) ||
                        item.director.contains(cleanQuery, ignoreCase = true) ||
                        item.topCast.any { it.contains(cleanQuery, ignoreCase = true) } ||
                        card.year?.toString()?.contains(cleanQuery) == true
                if (!matchesText) continue
            }
            filtered.add(item)
        }

        if (!applySort) return filtered
        val sortOpt = filters.activeSortOption ?: return filtered
        if (filtered.size <= 1) return filtered
        val asc = filters.effectiveSortDirection == EmberSortDirection.ASC
        val entries = ArrayList<DiscoverSortEntry>(filtered.size)
        for (item in filtered) {
            val card = item.card
            entries.add(
                DiscoverSortEntry(
                    item = item,
                    titleKey = if (sortOpt == EmberSortOption.ALPHABETICAL) {
                        card.title.trim().lowercase(Locale.US)
                    } else {
                        card.title.lowercase(Locale.US)
                    },
                    dateKey = if (sortOpt == EmberSortOption.RELEASE_DATE) {
                        normalizedReleaseDateKey(card.releaseDate ?: item.releaseDate, card.year)
                    } else null,
                    scoreKey = when (sortOpt) {
                        EmberSortOption.IMDB_RATING,
                        EmberSortOption.ROTTEN_TOMATOES,
                        EmberSortOption.META_RATING -> resolveRatingScoreWithTraktFallback(
                            option = sortOpt,
                            imdb = card.imdb ?: item.imdbRating.toDoubleOrNull(),
                            rt = card.rt ?: parseDigitsDoubleOrNull(item.rottenTomatoes),
                            meta = card.mc ?: parseDigitsDoubleOrNull(item.metascore),
                            trakt = card.traktRating
                        )
                        else -> null
                    }
                )
            )
        }
        val comparator: Comparator<DiscoverSortEntry> = when (sortOpt) {
            EmberSortOption.ALPHABETICAL -> Comparator { a, b ->
                if (asc) a.titleKey.compareTo(b.titleKey) else b.titleKey.compareTo(a.titleKey)
            }
            EmberSortOption.RELEASE_DATE -> Comparator { a, b ->
                val da = a.dateKey
                val db = b.dateKey
                when {
                    da == null && db == null -> a.titleKey.compareTo(b.titleKey)
                    da == null -> 1
                    db == null -> -1
                    else -> {
                        val cmp = if (asc) da.compareTo(db) else db.compareTo(da)
                        if (cmp != 0) cmp else a.titleKey.compareTo(b.titleKey)
                    }
                }
            }
            EmberSortOption.IMDB_RATING,
            EmberSortOption.ROTTEN_TOMATOES,
            EmberSortOption.META_RATING -> Comparator { a, b ->
                val sa = a.scoreKey
                val sb = b.scoreKey
                when {
                    sa == null && sb == null -> a.titleKey.compareTo(b.titleKey)
                    sa == null -> 1
                    sb == null -> -1
                    else -> {
                        val cmp = if (asc) sa.compareTo(sb) else sb.compareTo(sa)
                        if (cmp != 0) cmp else a.titleKey.compareTo(b.titleKey)
                    }
                }
            }
        }
        entries.sortWith(comparator)
        return List(entries.size) { entries[it].item }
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
     * Deduplicates and orders aired playable episodes across seasons in DESCENDING `(season, episode)`
     * order (newest-first) to match Heat VOD's native `com.chuangkevideo.PlayActivity` playlist
     * direction where D-pad Right / Play Next advances to `episodeIndex - 1` and D-pad Left /
     * Play Previous steps back to `episodeIndex + 1`.
     */
    fun buildHeatVodEpisodePayload(
        seasons: List<EmberSeason>,
        targetSeasonNumber: Int,
        targetEpisodeNumber: Int,
        todayIso: String = com.example.data.repository.WatchProgressRepository.todayIsoDate()
    ): com.example.autopilot.EpisodeLaunchPayload? {
        val orderedSeasons = seasons
            .distinctBy { it.number }
            .filter { targetSeasonNumber == 0 || it.number > 0 }
            .sortedWith(compareBy<EmberSeason> { it.number == 0 }.thenBy { it.number })
        if (orderedSeasons.none { it.number == targetSeasonNumber }) return null

        val ascendingPlaylist = mutableListOf<Triple<Int, EmberEpisode, String>>()
        for (season in orderedSeasons) {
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
                ascendingPlaylist += Triple(season.number, ep, titleLabel)
            }
        }

        // Heat VOD PlayActivity steps Next -> index - 1 and Previous -> index + 1; newest-first aligns Right=Next & Left=Previous
        val heatVodOrdered = ascendingPlaylist.asReversed()
        val targetIndex = heatVodOrdered.indexOfFirst { (sNum, ep, _) ->
            sNum == targetSeasonNumber && ep.episode == targetEpisodeNumber
        }
        if (targetIndex < 0) return null

        return com.example.autopilot.EpisodeLaunchPayload(
            season = targetSeasonNumber,
            episode = targetEpisodeNumber,
            index = targetIndex,
            ids = ArrayList(heatVodOrdered.map { it.second.heatId }),
            titles = ArrayList(heatVodOrdered.map { it.third })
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
    val preferNextOnRemoval: Boolean = false,
    val token: Long = System.nanoTime()
)

/**
 * Resolves which index in [cardKeys] should receive D-pad focus after closing a detail screen or
 * long-press action menu:
 * 1. Exact index of [targetCardKey] if it is still present in the list.
 * 2. When [preferNextOnRemoval] is true (post-long-press): the next visible item now occupying
 *    [previousIndex], or the nearest preceding visible item (`cardKeys.lastIndex`) if it was last.
 * 3. When [preferNextOnRemoval] is false (title drill-down): the immediately preceding item
 *    (`(previousIndex - 1).coerceIn(0, cardKeys.lastIndex)`).
 * 4. `-1` if [cardKeys] is empty.
 */
fun resolveReturnFocusIndex(
    cardKeys: List<String>,
    targetCardKey: String,
    previousIndex: Int,
    preferNextOnRemoval: Boolean = false
): Int {
    if (cardKeys.isEmpty()) return -1
    val exactIdx = cardKeys.indexOf(targetCardKey)
    if (exactIdx >= 0) return exactIdx
    val clampedPrev = previousIndex.coerceAtLeast(0)
    return if (preferNextOnRemoval) {
        clampedPrev.coerceIn(0, cardKeys.lastIndex)
    } else {
        (clampedPrev - 1).coerceIn(0, cardKeys.lastIndex)
    }
}

fun resolvePostLongPressFocusIndex(
    cardKeys: List<String>,
    targetCardKey: String,
    previousIndex: Int
): Int = resolveReturnFocusIndex(
    cardKeys = cardKeys,
    targetCardKey = targetCardKey,
    previousIndex = previousIndex,
    preferNextOnRemoval = true
)

/**
 * Lightweight per-key TTL cache & in-flight throttle for automatic list and calendar syncs
 * so surfaces refresh automatically on appearance without hurting D-pad scrolling responsiveness.
 */
class AutoRefreshThrottle(
    private val defaultTtlMs: Long = DEFAULT_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val lastRefreshedByKey = mutableMapOf<String, Long>()
    private val inFlightKeys = mutableSetOf<String>()

    fun isInFlight(key: String): Boolean = synchronized(lock) { key in inFlightKeys }

    fun ttlForSurface(key: String): Long = when {
        key.startsWith("calendar_") -> CALENDAR_TTL_MS
        key == "lists_discover" -> DISCOVER_TTL_MS
        key == "lists_home" -> HOME_TTL_MS
        key == "trakt_all" -> TRAKT_ALL_TTL_MS
        key == "app_open_sync" -> APP_OPEN_TTL_MS
        else -> defaultTtlMs
    }

    fun shouldRefresh(key: String, ttlMs: Long = ttlForSurface(key), force: Boolean = false): Boolean = synchronized(lock) {
        if (key in inFlightKeys) return false
        if (force) return true
        val last = lastRefreshedByKey[key] ?: return true
        return (clockMs() - last) >= ttlMs
    }

    fun tryBegin(key: String, ttlMs: Long = ttlForSurface(key), force: Boolean = false): Boolean = synchronized(lock) {
        if (key in inFlightKeys) return false
        if (!force) {
            val last = lastRefreshedByKey[key]
            if (last != null && (clockMs() - last) < ttlMs) return false
        }
        inFlightKeys += key
        true
    }

    fun markCompleted(key: String, success: Boolean = true) = synchronized(lock) {
        inFlightKeys -= key
        if (success) {
            lastRefreshedByKey[key] = clockMs()
        }
    }

    fun invalidate(key: String) = synchronized(lock) {
        lastRefreshedByKey.remove(key)
    }

    fun lastSyncedAt(key: String): Long? = synchronized(lock) { lastRefreshedByKey[key] }

    companion object {
        const val DEFAULT_TTL_MS = 90_000L
        const val HOME_TTL_MS = 90_000L
        const val DISCOVER_TTL_MS = 120_000L
        const val CALENDAR_TTL_MS = 180_000L
        const val TRAKT_ALL_TTL_MS = 90_000L
        const val APP_OPEN_TTL_MS = 90_000L
        const val DEBOUNCE_MS = 350L
    }
}

/**
 * Full Catalog pagination and merge engine for Discover -> Full Catalog.
 * Paginates across Heat VOD & VOD Ultra catalog pages beyond page 3 up to [DEFAULT_MAX_PAGES],
 * stops safely on empty results, duplicate pages, or total exhaustion, merges cached/Room catalog
 * cards deduplicated by [EmberCard.key], and respects active media type (`all` / `show` / `movie`)
 * and `hideCam`.
 */
object FullCatalogPaginationEngine {
    const val DEFAULT_MAX_PAGES = 25

    data class PaginationResult(
        val fetchedCards: List<EmberCard>,
        val mergedCards: List<EmberCard>,
        val pagesFetched: Int
    )

    suspend fun fetchAndMergeFullCatalog(
        mediaType: String?,
        hideCam: Boolean,
        cachedCatalogCards: List<EmberCard>,
        maxPages: Int = DEFAULT_MAX_PAGES,
        fetchPage: suspend (page: Int) -> EmberSearchResponse?
    ): PaginationResult {
        val safeMaxPages = maxPages.coerceAtLeast(1)
        val normalizedType = when (mediaType?.trim()?.lowercase(Locale.US)) {
            "movie", "movies" -> "movie"
            else -> "show"
        }
        val includeTv = normalizedType == "show"
        val includeMovies = normalizedType == "movie"

        val fetchedByKey = LinkedHashMap<String, EmberCard>()
        var pagesFetched = 0

        for (pageNum in 1..safeMaxPages) {
            val resp = runCatching { fetchPage(pageNum) }.getOrNull() ?: break
            if (resp.results.isEmpty()) break
            pagesFetched++

            var addedThisPage = 0
            resp.results.forEach { card ->
                if (card.key.isNotBlank() && !fetchedByKey.containsKey(card.key)) {
                    fetchedByKey[card.key] = card
                    addedThisPage++
                }
            }

            if (addedThisPage == 0) break
            if (resp.total > 0 && fetchedByKey.size >= resp.total) break
            if (resp.per > 0 && resp.results.size < resp.per) break
        }

        val mergedByKey = LinkedHashMap<String, EmberCard>()
        fun acceptIfMatching(card: EmberCard) {
            if (card.key.isBlank()) return
            val matchesType = (card.isShow && includeTv) || (!card.isShow && includeMovies)
            if (matchesType && (!hideCam || !card.isCamRelease)) {
                mergedByKey.putIfAbsent(card.key, card)
            }
        }

        fetchedByKey.values.forEach(::acceptIfMatching)
        cachedCatalogCards.forEach(::acceptIfMatching)

        return PaginationResult(
            fetchedCards = fetchedByKey.values.toList(),
            mergedCards = mergedByKey.values.toList(),
            pagesFetched = pagesFetched
        )
    }
}


