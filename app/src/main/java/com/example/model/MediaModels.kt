package com.example.model

enum class MediaType(val apiValue: String, val label: String) {
    SHOW("SHOW", "Show"),
    MOVIE("MOVIE", "Movie");

    companion object {
        fun fromRaw(raw: String?): MediaType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.apiValue.equals(raw, ignoreCase = true) }
                ?: MOVIE
    }
}

enum class VodAppTarget(val packageName: String, val displayName: String, val key: String) {
    HEAT_VOD("com.google.heatvod", "Heat", "HEAT_VOD"),
    VOD_ULTRA("com.google.heatvodultra", "Ultra", "VOD_ULTRA"),
    ASK("", "Ask Every Time", "ASK");

    companion object {
        fun fromKey(raw: String?): VodAppTarget =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: HEAT_VOD
    }
}

enum class VodLaunchMode(val key: String, val displayName: String) {
    BUILT_IN_AUTOPILOT("BUILT_IN_AUTOPILOT", "Built-in Autopilot"),
    DIRECT_VOD("DIRECT_VOD", "Direct VOD App"),
    WATCH_ON_VSEEBOX("WATCH_ON_VSEEBOX", "Watch on vSeeBox Web");

    companion object {
        fun fromKey(raw: String?): VodLaunchMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: BUILT_IN_AUTOPILOT
    }
}

object VodAvailabilityHelper {
    fun todayIsoDate(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun isFutureReleaseDate(isoDate: String?): Boolean {
        val clean = isoDate?.trim()?.take(10).orEmpty()
        if (clean.length != 10 || clean[4] != '-' || clean[7] != '-') return false
        return clean > todayIsoDate()
    }

    const val LEGACY_HEAT_VOD_PACKAGE = "com.heat.vod"
    const val LEGACY_VOD_ULTRA_PACKAGE = "com.vod.ultra"

    fun normalizePackageName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when (trimmed.lowercase(java.util.Locale.US)) {
            LEGACY_HEAT_VOD_PACKAGE -> VodAppTarget.HEAT_VOD.packageName
            LEGACY_VOD_ULTRA_PACKAGE -> VodAppTarget.VOD_ULTRA.packageName
            VodAppTarget.HEAT_VOD.packageName -> VodAppTarget.HEAT_VOD.packageName
            VodAppTarget.VOD_ULTRA.packageName -> VodAppTarget.VOD_ULTRA.packageName
            else -> trimmed
        }
    }

    fun normalizePackageNames(rawApps: Collection<String>): List<String> {
        val out = LinkedHashSet<String>()
        rawApps.forEach { app ->
            val norm = normalizePackageName(app)
            if (norm.isNotBlank()) out.add(norm)
        }
        return out.toList()
    }

    fun normalizeApps(rawApps: List<String>, hasHeatLink: Boolean = false, hasUltraLink: Boolean = false): List<String> {
        val out = LinkedHashSet<String>()
        rawApps.forEach { app ->
            val lower = normalizePackageName(app).lowercase(java.util.Locale.US)
            if (lower == VodAppTarget.VOD_ULTRA.packageName || lower.contains("ultra")) {
                out.add(VodAppTarget.VOD_ULTRA.displayName)
            } else if (lower == VodAppTarget.HEAT_VOD.packageName || lower.contains("heat")) {
                out.add(VodAppTarget.HEAT_VOD.displayName)
            }
        }
        if (hasHeatLink) out.add(VodAppTarget.HEAT_VOD.displayName)
        if (hasUltraLink) out.add(VodAppTarget.VOD_ULTRA.displayName)
        return out.toList()
    }

    fun episodeKey(season: Int, episode: Int): String = "S${season}E${episode}"
}

enum class SortOption(val apiValue: String, val label: String) {
    RELEVANCE("relevance", "Relevance"),
    POPULAR("popular", "Popular"),
    TRENDING("trending", "Trending"),
    IMDB_RATING("imdb", "Top Rated"),
    NEWEST("year", "Release Year"),
    TITLE_AZ("title", "Title A–Z")
}

data class SearchFilter(
    val query: String = "",
    val mediaType: MediaType? = null,
    val selectedGenres: Set<String> = emptySet(),
    val selectedSubGenres: Set<String> = emptySet(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val contentRating: String? = null,
    val only4k: Boolean = false,
    val hideCam: Boolean = false,
    val vodSourceFilter: String? = null,
    val sortOption: SortOption = SortOption.TRENDING
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            mediaType,
            selectedGenres.takeIf { it.isNotEmpty() },
            selectedSubGenres.takeIf { it.isNotEmpty() },
            yearFrom ?: yearTo,
            contentRating,
            only4k.takeIf { it },
            hideCam.takeIf { it },
            vodSourceFilter
        ).size
}

object ExternalMediaLinks {
    fun buildImdbUrl(imdbId: String, title: String, explicitUrl: String? = null): String {
        if (!explicitUrl.isNullOrBlank() && explicitUrl.startsWith("https://", ignoreCase = true)) {
            return explicitUrl
        }
        val cleanedId = imdbId.trim()
        if (cleanedId.startsWith("tt", ignoreCase = true)) {
            return "https://www.imdb.com/title/${cleanedId.lowercase()}/"
        }
        val encoded = java.net.URLEncoder.encode(title.trim(), "UTF-8")
        return "https://www.imdb.com/find/?q=$encoded"
    }

    fun buildRottenTomatoesUrl(title: String, explicitUrl: String? = null): String {
        if (!explicitUrl.isNullOrBlank() && explicitUrl.startsWith("https://", ignoreCase = true)) {
            return explicitUrl
        }
        val encoded = java.net.URLEncoder.encode(title.trim(), "UTF-8")
        return "https://www.rottentomatoes.com/search?search=$encoded"
    }
}

data class VodTitle(
    val mediaKey: String,
    val title: String,
    val mediaType: MediaType,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val slug: String = "",
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: Int = 0,
    val releaseDate: String = "",
    val genres: List<String> = emptyList(),
    val contentRating: String = "",
    val tmdbRating: Double = 0.0,
    val imdbRating: Double = 0.0,
    val rtScore: Int = 0,
    val imdbUrl: String? = null,
    val rtUrl: String? = null,
    val runtimeMinutes: Int = 0,
    val totalSeasons: Int = 0,
    val totalEpisodes: Int = 0,
    val vodApps: List<String> = emptyList(),
    val episodeVodApps: Map<String, List<String>> = emptyMap(),
    val qualityBadges: List<String> = emptyList(),
    val networks: List<String> = emptyList(),
    val deepLinkUrl: String? = null,
    val watchOnVseeBoxUrl: String? = null,
    val heatVodLink: String? = null,
    val vodUltraLink: String? = null,
    val vseeContentId: String = "",
    val nextAirDate: String? = null,
    val nextEpisodeLabel: String? = null,
    val trailerYoutubeId: String? = null,
    val isCachedOffline: Boolean = false,
    val isCam: Boolean = false
) {
    val isCamRelease: Boolean
        get() = com.example.data.repository.CamVideoDetector.isCam(
            qualityBadges = qualityBadges,
            title = title,
            explicitCamFlag = isCam
        )

    val verifiedVodApps: List<String>
        get() = VodAvailabilityHelper.normalizeApps(
            rawApps = vodApps,
            hasHeatLink = !heatVodLink.isNullOrBlank(),
            hasUltraLink = !vodUltraLink.isNullOrBlank()
        )

    fun vodAppsFor(
        season: Int? = null,
        episode: Int? = null,
        episodeAirDate: String? = null
    ): List<String> {
        if (mediaType == MediaType.SHOW && season != null && episode != null && season > 0 && episode > 0) {
            val epKey = VodAvailabilityHelper.episodeKey(season, episode)
            if (episodeVodApps.containsKey(epKey)) {
                return VodAvailabilityHelper.normalizeApps(episodeVodApps[epKey].orEmpty())
            }
            if (episodeVodApps.isNotEmpty()) {
                return emptyList()
            }
            if (VodAvailabilityHelper.isFutureReleaseDate(episodeAirDate)) {
                return emptyList()
            }
        } else if (mediaType == MediaType.MOVIE && VodAvailabilityHelper.isFutureReleaseDate(releaseDate)) {
            if (verifiedVodApps.isEmpty()) return emptyList()
        }
        return verifiedVodApps
    }

    fun isAvailableOn(
        target: VodAppTarget,
        season: Int? = null,
        episode: Int? = null,
        episodeAirDate: String? = null
    ): Boolean {
        val apps = vodAppsFor(season, episode, episodeAirDate)
        return when (target) {
            VodAppTarget.HEAT_VOD -> apps.any { it.equals(VodAppTarget.HEAT_VOD.displayName, ignoreCase = true) }
            VodAppTarget.VOD_ULTRA -> apps.any { it.equals(VodAppTarget.VOD_ULTRA.displayName, ignoreCase = true) }
            VodAppTarget.ASK -> apps.isNotEmpty()
        }
    }

    fun availableVodTargets(
        season: Int? = null,
        episode: Int? = null,
        episodeAirDate: String? = null
    ): List<VodAppTarget> = buildList {
        if (isAvailableOn(VodAppTarget.HEAT_VOD, season, episode, episodeAirDate)) add(VodAppTarget.HEAT_VOD)
        if (isAvailableOn(VodAppTarget.VOD_ULTRA, season, episode, episodeAirDate)) add(VodAppTarget.VOD_ULTRA)
    }
    val primaryRating: Double
        get() = when {
            imdbRating > 0.0 -> imdbRating
            tmdbRating > 0.0 -> tmdbRating
            else -> 0.0
        }

    val resolvedImdbUrl: String
        get() = ExternalMediaLinks.buildImdbUrl(imdbId, title, imdbUrl)

    val resolvedRtUrl: String
        get() = ExternalMediaLinks.buildRottenTomatoesUrl(title, rtUrl)

    val subtitleSummary: String
        get() = buildList {
            if (releaseYear > 0) add(releaseYear.toString())
            if (contentRating.isNotBlank()) add(contentRating)
            if (runtimeMinutes > 0 && mediaType == MediaType.MOVIE) {
                add(com.example.data.repository.MetadataRepository.formatRuntimeHrMin(runtimeMinutes))
            }
            if (mediaType == MediaType.SHOW && totalSeasons > 0) add("$totalSeasons Seasons")
            if (genres.isNotEmpty()) add(genres.take(2).joinToString(" • "))
        }.joinToString(" · ")
}

data class SeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val posterUrl: String? = null,
    val airDate: String = "",
    val episodes: List<EpisodeSummary> = emptyList()
)

data class EpisodeSummary(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val overview: String = "",
    val airDate: String = "",
    val runtimeMinutes: Int = 45,
    val stillUrl: String? = null,
    val voteAverage: Double = 0.0,
    val vodApps: List<String> = emptyList(),
    val heatVodId: String = "",
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false
) {
    val isAvailableOnHeatVod: Boolean
        get() = VodAvailabilityHelper.normalizeApps(vodApps).any {
            it.equals(VodAppTarget.HEAT_VOD.displayName, ignoreCase = true)
        }

    val isAvailableOnVodUltra: Boolean
        get() = VodAvailabilityHelper.normalizeApps(vodApps).any {
            it.equals(VodAppTarget.VOD_ULTRA.displayName, ignoreCase = true)
        }

    val isAvailableOnAnyVod: Boolean
        get() = isAvailableOnHeatVod || isAvailableOnVodUltra
}

enum class UpNextViewMode(val key: String, val label: String) {
    POSTERS("POSTERS", "Posters"),
    LIST("LIST", "List"),
    BOTH("BOTH", "Both");

    companion object {
        fun fromKey(raw: String?): UpNextViewMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: BOTH
    }
}

data class UpNextItem(
    val title: String,
    val showMediaKey: String,
    val tmdbId: Int,
    val traktId: Int,
    val imdbId: String = "",
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val episodeOverview: String = "",
    val airDate: String = "",
    val lastWatchedDate: String = "",
    val slug: String = "",
    val deepLinkUrl: String? = null,
    val posterUrl: String? = null,
    val stillUrl: String? = null,
    val runtimeMinutes: Int = 45,
    val unwatchedReleasedCount: Int = 1,
    val tmdbRating: Double = 0.0,
    val imdbRating: Double = 0.0,
    val rtScore: Int = 0,
    val imdbUrl: String? = null,
    val rtUrl: String? = null,
    val vodApps: List<String> = emptyList(),
    val fromTrakt: Boolean = false
) {
    val codeLabel: String
        get() = "S%02d : E%02d".format(seasonNumber, episodeNumber)

    fun toVodTitle(): VodTitle = VodTitle(
        mediaKey = showMediaKey,
        title = title,
        mediaType = MediaType.SHOW,
        tmdbId = tmdbId,
        traktId = traktId,
        imdbId = imdbId,
        slug = slug,
        deepLinkUrl = deepLinkUrl,
        posterUrl = posterUrl,
        runtimeMinutes = runtimeMinutes,
        tmdbRating = tmdbRating,
        imdbRating = imdbRating,
        rtScore = rtScore,
        imdbUrl = imdbUrl,
        rtUrl = rtUrl,
        vodApps = vodApps
    )
}

data class CalendarEntry(
    val id: String,
    val mediaKey: String,
    val title: String,
    val mediaType: MediaType,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val slug: String = "",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String = "",
    val overview: String = "",
    val airDate: String,
    val firstAiredIso: String = "",
    val airTimeLabel: String = "",
    val network: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val stillUrl: String? = null,
    val runtimeMinutes: Int = 45,
    val tmdbRating: Double = 0.0,
    val imdbRating: Double = 0.0,
    val rtScore: Int = 0,
    val imdbUrl: String? = null,
    val rtUrl: String? = null,
    val vodApps: List<String> = emptyList(),
    val deepLinkUrl: String? = null,
    val isReleased: Boolean = true,
    val isTracked: Boolean = false,
    val isWatched: Boolean = false,
    val episodeType: String = "",
    val isPremiere: Boolean = false,
    val isFinale: Boolean = false,
    val hasHeatVod: Boolean = false,
    val hasVodUltra: Boolean = false,
    val isCam: Boolean = false,
    val showStatus: String = ""
) {
    val codeLabel: String?
        get() = if (mediaType == MediaType.SHOW && seasonNumber != null && episodeNumber != null) {
            "S%02d : E%02d".format(seasonNumber, episodeNumber)
        } else {
            null
        }

    val premiereOrFinaleLabel: String?
        get() = when (episodeType.trim().lowercase()) {
            "series_premiere" -> "SERIES PREMIERE"
            "season_premiere" -> "SEASON PREMIERE"
            "series_finale" -> "SERIES FINALE"
            "season_finale" -> "SEASON FINALE"
            "mid_season_finale" -> "MID-SEASON FINALE"
            else -> when {
                isPremiere && seasonNumber == 1 && episodeNumber == 1 -> "SERIES PREMIERE"
                isPremiere -> "PREMIERE"
                isFinale -> "FINALE"
                else -> null
            }
        }

    val isPremiereOrFinale: Boolean
        get() = isPremiere || isFinale || premiereOrFinaleLabel != null

    val resolvedHasHeatVod: Boolean
        get() = hasHeatVod || vodApps.any { app ->
            val lower = app.lowercase()
            lower.contains("heat") && !lower.contains("ultra")
        }

    val resolvedHasVodUltra: Boolean
        get() = hasVodUltra || vodApps.any { it.contains("ultra", ignoreCase = true) }

    val fanartUrl: String?
        get() = backdropUrl?.takeIf { it.isNotBlank() }
            ?: stillUrl?.takeIf { it.isNotBlank() }
            ?: posterUrl?.takeIf { it.isNotBlank() }

    fun toVodTitle(): VodTitle = VodTitle(
        mediaKey = mediaKey,
        title = title,
        mediaType = mediaType,
        tmdbId = tmdbId,
        traktId = traktId,
        imdbId = imdbId,
        slug = slug,
        overview = overview,
        posterUrl = posterUrl,
        releaseDate = airDate,
        releaseYear = airDate.take(4).toIntOrNull() ?: 0,
        runtimeMinutes = runtimeMinutes,
        tmdbRating = tmdbRating,
        imdbRating = imdbRating,
        rtScore = rtScore,
        imdbUrl = imdbUrl,
        rtUrl = rtUrl,
        vodApps = vodApps,
        deepLinkUrl = deepLinkUrl
    )
}

data class RecommendationPick(
    val item: VodTitle,
    val score: Double,
    val reason: String
)

data class GenreAffinityProfile(
    val topGenres: List<Pair<String, Double>>,
    val preferredEraStart: Int?,
    val averageUserRating: Double
)

data class EmberEpisodeData(
    val episode: Int,
    val title: String,
    val airDate: String = "",
    val image: String = "",
    val minutes: Int = 45,
    val heatVodId: String = ""
)

data class EmberSeasonData(
    val seasonNumber: Int,
    val sources: List<String> = emptyList(),
    val episodes: List<EmberEpisodeData> = emptyList()
)

data class LiveChannel(
    val number: Int? = null,
    val app: String = "heatlive",
    val name: String,
    val slug: String,
    val category: String = "",
    val network: String? = null,
    val market: String? = null,
    val callSign: String? = null
)

data class LiveProgram(
    val title: String,
    val start: String,
    val end: String,
    val description: String? = null,
    val sports: Boolean = false,
    val match: Boolean = false
)

data class LiveSlot(
    val channel: LiveChannel,
    val onNow: LiveProgram? = null,
    val next: LiveProgram? = null
)

data class LiveNowResult(
    val total: Int = 0,
    val page: Int = 1,
    val perPage: Int = 100,
    val results: List<LiveSlot> = emptyList()
)
