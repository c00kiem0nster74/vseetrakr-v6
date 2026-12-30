package com.example.data.repository

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import com.example.autopilot.AutopilotController
import com.example.autopilot.EpisodeLaunchPayload
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.LiveLauncher
import com.example.data.local.CachedEpisodeEntity
import com.example.data.local.CachedMediaEntity
import com.example.data.local.OfflineSyncOpEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDao
import com.example.data.remote.ApiResult
import com.example.data.remote.ImportedWatchlistCandidate
import com.example.data.remote.OmdbApi
import com.example.data.remote.TmdbApi
import com.example.data.remote.TraktHubManager
import com.example.data.remote.WatchOnVseeBoxApi
import com.example.model.CalendarEntry
import com.example.model.EmberSeasonData
import com.example.model.EpisodeProgress
import com.example.model.EpisodeSummary
import com.example.model.GenreAffinityProfile
import com.example.model.HouseholdProfile
import com.example.model.LiveNowResult
import com.example.model.MediaType
import com.example.model.MovieGenreCatalog
import com.example.model.RecommendationPick
import com.example.model.SearchFilter
import com.example.model.SeasonSummary
import com.example.model.SortOption
import com.example.model.UpNextItem
import com.example.model.VodAppTarget
import com.example.model.VodAvailabilityHelper
import com.example.model.VodLaunchMode
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.model.WatchlistEntry
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class VodLaunchResult(
    val launched: Boolean,
    val message: String
)

class MediaHubRepository(
    private val context: Context,
    private val vseeBoxApi: WatchOnVseeBoxApi,
    private val tmdbApi: TmdbApi,
    private val traktHub: TraktHubManager,
    private val firestoreRepo: FirestoreSyncRepository,
    private val dao: VSeeTrakrDao,
    private val omdbApi: OmdbApi = OmdbApi()
) {
    companion object {
        private const val TAG = "MediaHubRepo"
        const val OP_ADD_WATCHLIST_ITEM = "ADD_WATCHLIST_ITEM"
        const val OP_SET_WATCHED = "SET_WATCHED"
        const val OP_TOGGLE_EPISODE = "TOGGLE_EPISODE"
    }

    private val emberSeasonsCache = java.util.concurrent.ConcurrentHashMap<String, List<EmberSeasonData>>()

    val cachedMediaFlow: Flow<List<VodTitle>> =
        dao.observeAllCachedMedia().map { list -> list.map { it.toVodTitle() } }

    suspend fun fetchLiveGuide(
        category: String? = null,
        starredSlugs: List<String>? = null,
        query: String? = null,
        page: Int = 1
    ): ApiResult<LiveNowResult> {
        if (!isOnlineNow()) {
            return ApiResult.Error("Offline — connect to internet to load Live TV guide")
        }
        val apps = LiveLauncher.installedKeys(context)
        return vseeBoxApi.fetchLiveNow(
            apps = apps,
            category = category,
            channels = starredSlugs,
            query = query,
            page = page,
            perPage = 100
        )
    }

    private fun buildEpisodeAvailabilityMap(
        seasons: List<EmberSeasonData>,
        fallbackTitleApps: List<String>
    ): Map<String, List<String>> {
        val map = LinkedHashMap<String, List<String>>()
        for (season in seasons) {
            val seasonApps = VodAvailabilityHelper.normalizeApps(season.sources)
            for (ep in season.episodes) {
                val epApps = LinkedHashSet<String>()
                if (ep.heatVodId.isNotBlank()) epApps.add(VodAppTarget.HEAT_VOD.displayName)
                if (seasonApps.isNotEmpty()) {
                    epApps.addAll(seasonApps)
                } else if (!VodAvailabilityHelper.isFutureReleaseDate(ep.airDate)) {
                    epApps.addAll(fallbackTitleApps)
                }
                map[VodAvailabilityHelper.episodeKey(season.seasonNumber, ep.episode)] = epApps.toList()
            }
        }
        return map
    }

    private fun buildEpisodeLaunchPayload(
        contentId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        seasonEpisodes: List<EpisodeSummary>
    ): EpisodeLaunchPayload? {
        val cachedSeasons = emberSeasonsCache[contentId]
            ?.distinctBy { it.seasonNumber }
            ?.filter { seasonNumber == 0 || it.seasonNumber > 0 }
            ?.sortedByDescending { it.seasonNumber }
            .orEmpty()

        // Heat VOD PlayActivity treats episodeList in newest-first (descending) order:
        // Next / Right moves to index - 1, Previous / Left moves to index + 1.
        if (cachedSeasons.isNotEmpty()) {
            val playlist = mutableListOf<Triple<Int, Int, Pair<String, String>>>()
            cachedSeasons.forEach { s ->
                s.episodes
                    .filter { it.heatVodId.isNotBlank() }
                    .distinctBy { it.episode }
                    .sortedByDescending { it.episode }
                    .forEach { ep ->
                        val label = if (s.seasonNumber == seasonNumber) {
                            "${ep.episode}. ${ep.title.ifBlank { "Episode ${ep.episode}" }}"
                        } else {
                            "S%02dE%02d · %s".format(
                                s.seasonNumber,
                                ep.episode,
                                ep.title.ifBlank { "Episode ${ep.episode}" }
                            )
                        }
                        playlist += Triple(s.seasonNumber, ep.episode, ep.heatVodId to label)
                    }
            }
            val idx = playlist.indexOfFirst { it.first == seasonNumber && it.second == episodeNumber }
            if (idx >= 0) {
                return EpisodeLaunchPayload(
                    season = seasonNumber,
                    episode = episodeNumber,
                    index = idx,
                    ids = ArrayList(playlist.map { it.third.first }),
                    titles = ArrayList(playlist.map { it.third.second })
                )
            }
        }

        val fromSummary = seasonEpisodes
            .filter { it.seasonNumber == seasonNumber && it.heatVodId.isNotBlank() }
            .distinctBy { it.episodeNumber }
            .sortedByDescending { it.episodeNumber }
        if (fromSummary.isNotEmpty()) {
            val idx = fromSummary.indexOfFirst { it.episodeNumber == episodeNumber }
            if (idx >= 0) {
                return EpisodeLaunchPayload(
                    season = seasonNumber,
                    episode = episodeNumber,
                    index = idx,
                    ids = ArrayList(fromSummary.map { it.heatVodId }),
                    titles = ArrayList(fromSummary.map { "${it.episodeNumber}. ${it.title.ifBlank { "Episode ${it.episodeNumber}" }}" })
                )
            }
        }
        return null
    }

    val pinnedOfflineMediaFlow: Flow<List<VodTitle>> =
        dao.observePinnedOfflineMedia().map { list -> list.map { it.toVodTitle() } }

    fun observePendingSyncCount(userId: String): Flow<Int> = dao.observePendingSyncCount(userId)

    fun observeOnlineState(): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }
        trySend(isNetworkConnected(cm))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isNetworkConnected(cm))
            }
        }
        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)
        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    fun isOnlineNow(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return isNetworkConnected(cm)
    }

    private fun isNetworkConnected(cm: ConnectivityManager): Boolean = runCatching {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    // --- UNIFIED SEARCH & CATALOG AGGREGATION ---

    suspend fun searchAggregatedCatalog(filter: SearchFilter): Pair<List<VodTitle>, String?> {
        if (!isOnlineNow()) {
            val cached = if (filter.query.isBlank()) {
                dao.searchCachedMedia("")
            } else {
                dao.searchCachedMedia(filter.query)
            }.map { it.toVodTitle() }
            return applyFiltersAndSort(cached, filter) to "Showing offline cached catalog"
        }

        val vseeResult = vseeBoxApi.searchTitles(filter, page = 1)
        val vseeItems = when (vseeResult) {
            is ApiResult.Success -> vseeResult.data
            is ApiResult.Error -> emptyList()
        }
        val warningMsg = (vseeResult as? ApiResult.Error)?.message

        val hasTaxonomyFilters = filter.selectedGenres.isNotEmpty() || filter.selectedSubGenres.isNotEmpty()
        var taxonomyDiscoveredKeys = emptySet<String>()
        val tmdbItems = if (tmdbApi.isConfigured()) {
            when {
                filter.query.isNotBlank() -> tmdbApi.searchMulti(filter.query)
                filter.mediaType == MediaType.MOVIE && hasTaxonomyFilters -> {
                    tmdbApi.discoverMoviesByTaxonomy(
                        selectedGenres = filter.selectedGenres,
                        selectedSubGenres = filter.selectedSubGenres,
                        yearFrom = filter.yearFrom,
                        yearTo = filter.yearTo
                    ).also { items -> taxonomyDiscoveredKeys = items.map { it.mediaKey }.toSet() }
                }
                filter.mediaType == MediaType.MOVIE -> {
                    tmdbApi.discoverMovies()
                }
                filter.mediaType == MediaType.SHOW -> {
                    tmdbApi.discoverTv()
                }
                hasTaxonomyFilters -> {
                    tmdbApi.discoverMoviesByTaxonomy(
                        selectedGenres = filter.selectedGenres,
                        selectedSubGenres = filter.selectedSubGenres,
                        yearFrom = filter.yearFrom,
                        yearTo = filter.yearTo
                    ).also { items -> taxonomyDiscoveredKeys = items.map { it.mediaKey }.toSet() }
                }
                else -> tmdbApi.fetchTrending()
            }
        } else {
            emptyList()
        }

        val merged = mergeCatalogResults(vseeItems, tmdbItems)
        if (merged.isNotEmpty()) {
            val existingPinned = merged.associate { it.mediaKey to (dao.getCachedMedia(it.mediaKey)?.pinnedForOffline ?: false) }
            dao.upsertMedia(merged.take(120).map { CachedMediaEntity.fromVodTitle(it, existingPinned[it.mediaKey] == true) })
        }

        val finalList = if (merged.isEmpty()) {
            dao.searchCachedMedia(filter.query).map { it.toVodTitle() }
        } else {
            merged
        }
        return applyFiltersAndSort(finalList, filter, taxonomyDiscoveredKeys) to warningMsg
    }

    suspend fun fetchAvailableGenres(): List<String> {
        val catalogGenres = MovieGenreCatalog.groups.map { it.name }
        val vseeGenres = if (isOnlineNow()) vseeBoxApi.fetchGenres() else emptyList()
        return (catalogGenres + vseeGenres).distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    }

    private fun mergeCatalogResults(vseeItems: List<VodTitle>, tmdbItems: List<VodTitle>): List<VodTitle> {
        val byKey = LinkedHashMap<String, VodTitle>()
        val tmdbByTypeTitleYear = tmdbItems.associateBy { "${it.mediaType.apiValue}_${it.title.lowercase()}_${it.releaseYear}" }

        for (v in vseeItems) {
            val match = byKey[v.mediaKey]
                ?: tmdbByTypeTitleYear["${v.mediaType.apiValue}_${v.title.lowercase()}_${v.releaseYear}"]
            if (match != null && match.mediaType == v.mediaType) {
                byKey[match.mediaKey] = v.copy(
                    mediaKey = match.mediaKey,
                    tmdbId = if (v.tmdbId > 0) v.tmdbId else match.tmdbId,
                    imdbId = v.imdbId.ifBlank { match.imdbId },
                    imdbUrl = v.imdbUrl ?: match.imdbUrl,
                    rtUrl = v.rtUrl ?: match.rtUrl,
                    overview = v.overview.ifBlank { match.overview },
                    posterUrl = v.posterUrl ?: match.posterUrl,
                    backdropUrl = v.backdropUrl ?: match.backdropUrl,
                    tmdbRating = if (match.tmdbRating > 0.0) match.tmdbRating else v.tmdbRating,
                    imdbRating = if (v.imdbRating > 0.0) v.imdbRating else match.imdbRating,
                    rtScore = if (v.rtScore > 0) v.rtScore else match.rtScore,
                    genres = if (v.genres.isNotEmpty()) v.genres else match.genres,
                    contentRating = v.contentRating.ifBlank { match.contentRating },
                    deepLinkUrl = v.deepLinkUrl ?: match.deepLinkUrl,
                    heatVodLink = v.heatVodLink ?: match.heatVodLink,
                    vodUltraLink = v.vodUltraLink ?: match.vodUltraLink,
                    vseeContentId = v.vseeContentId.ifBlank { match.vseeContentId },
                    isCam = v.isCamRelease || match.isCamRelease
                )
            } else {
                byKey[v.mediaKey] = v
            }
        }

        for (t in tmdbItems) {
            if (!byKey.containsKey(t.mediaKey)) {
                val titleDup = byKey.values.firstOrNull {
                    it.mediaType == t.mediaType &&
                        it.title.equals(t.title, ignoreCase = true) &&
                        (it.releaseYear == 0 || t.releaseYear == 0 || it.releaseYear == t.releaseYear)
                }
                if (titleDup == null) {
                    byKey[t.mediaKey] = t
                } else {
                    byKey[titleDup.mediaKey] = titleDup.copy(
                        tmdbId = if (titleDup.tmdbId > 0) titleDup.tmdbId else t.tmdbId,
                        imdbId = titleDup.imdbId.ifBlank { t.imdbId },
                        imdbUrl = titleDup.imdbUrl ?: t.imdbUrl,
                        rtUrl = titleDup.rtUrl ?: t.rtUrl,
                        posterUrl = titleDup.posterUrl ?: t.posterUrl,
                        backdropUrl = titleDup.backdropUrl ?: t.backdropUrl,
                        overview = titleDup.overview.ifBlank { t.overview },
                        tmdbRating = if (t.tmdbRating > 0.0) t.tmdbRating else titleDup.tmdbRating,
                        imdbRating = if (titleDup.imdbRating > 0.0) titleDup.imdbRating else t.imdbRating,
                        rtScore = if (titleDup.rtScore > 0) titleDup.rtScore else t.rtScore,
                        genres = if (titleDup.genres.isNotEmpty()) titleDup.genres else t.genres,
                        contentRating = titleDup.contentRating.ifBlank { t.contentRating },
                        isCam = titleDup.isCamRelease || t.isCamRelease
                    )
                }
            }
        }
        return byKey.values.toList()
    }

    fun filterCatalogItems(
        items: List<VodTitle>,
        hideCamVideos: Boolean = UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
    ): List<VodTitle> = CamVideoDetector.filterItems(items, hideCamVideos) { it.isCamRelease }

    fun observeCachedMediaFiltered(
        hideCamVideos: Boolean = UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
    ): Flow<List<VodTitle>> = dao.observeCachedMediaFiltered(hideCamVideos).map { rows ->
        filterCatalogItems(rows.map { it.toVodTitle() }, hideCamVideos)
    }

    fun applyFiltersAndSort(
        items: List<VodTitle>,
        filter: SearchFilter,
        bypassGenreMatchKeys: Set<String> = emptySet()
    ): List<VodTitle> {
        val filtered = items.filter { item ->
            val typeOk = filter.mediaType == null || item.mediaType == filter.mediaType
            val genreOk = (filter.selectedGenres.isEmpty() && filter.selectedSubGenres.isEmpty()) ||
                item.mediaKey in bypassGenreMatchKeys ||
                MovieGenreCatalog.matchesLocalItem(item, filter.selectedGenres, filter.selectedSubGenres)
            val yearFromOk = filter.yearFrom == null || item.releaseYear == 0 || item.releaseYear >= filter.yearFrom
            val yearToOk = filter.yearTo == null || item.releaseYear == 0 || item.releaseYear <= filter.yearTo
            val ratingOk = filter.contentRating == null || item.contentRating.equals(filter.contentRating, ignoreCase = true)
            val qualityOk = !filter.only4k || item.qualityBadges.any { it.contains("4K", ignoreCase = true) }
            val camOk = CamVideoDetector.shouldInclude(item.isCamRelease, filter.hideCam)
            val sourceOk = filter.vodSourceFilter == null || item.vodApps.any { it.contains(filter.vodSourceFilter, ignoreCase = true) }
            typeOk && genreOk && yearFromOk && yearToOk && ratingOk && qualityOk && camOk && sourceOk
        }

        return when (filter.sortOption) {
            SortOption.RELEVANCE, SortOption.TRENDING, SortOption.POPULAR -> filtered
            SortOption.IMDB_RATING -> filtered.sortedByDescending { it.primaryRating }
            SortOption.NEWEST -> filtered.sortedByDescending { it.releaseYear }
            SortOption.TITLE_AZ -> filtered.sortedBy { it.title.lowercase() }
        }
    }

    // --- DETAIL, SEASONS & OFFLINE CACHING ---

    suspend fun loadFullTitleDetails(
        seed: VodTitle
    ): Pair<VodTitle, List<SeasonSummary>> {
        val cachedTitle = dao.getCachedMedia(seed.mediaKey)?.toVodTitle()
        val cachedEpisodes = dao.getCachedEpisodes(seed.mediaKey)

        if (!isOnlineNow()) {
            val offlineTitle = cachedTitle ?: seed
            val grouped = cachedEpisodes.groupBy { it.seasonNumber }.map { (seasonNum, eps) ->
                SeasonSummary(
                    seasonNumber = seasonNum,
                    name = "Season $seasonNum",
                    episodeCount = eps.size,
                    episodes = eps.map { ep ->
                        val summary = ep.toEpisodeSummary()
                        summary.copy(
                            vodApps = offlineTitle.vodAppsFor(
                                season = summary.seasonNumber,
                                episode = summary.episodeNumber,
                                episodeAirDate = summary.airDate
                            )
                        )
                    }
                )
            }.sortedBy { it.seasonNumber }
            return offlineTitle to grouped
        }

        var enriched = cachedTitle ?: seed
        var verifiedFromVseeCatalog = false
        val seedContentId = enriched.vseeContentId.ifBlank { enriched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
        if (seedContentId.isNotBlank()) {
            vseeBoxApi.fetchEmberTitleDetail(enriched.mediaType, seedContentId)?.let { emberDetail ->
                verifiedFromVseeCatalog = true
                enriched = enriched.copy(
                    tmdbId = if (enriched.tmdbId > 0) enriched.tmdbId else emberDetail.tmdbId,
                    imdbId = enriched.imdbId.ifBlank { emberDetail.imdbId },
                    slug = enriched.slug.ifBlank { emberDetail.slug },
                    overview = emberDetail.overview.ifBlank { enriched.overview },
                    posterUrl = enriched.posterUrl ?: emberDetail.posterUrl,
                    imdbRating = if (emberDetail.imdbRating > 0.0) emberDetail.imdbRating else enriched.imdbRating,
                    rtScore = if (emberDetail.rtScore > 0) emberDetail.rtScore else enriched.rtScore,
                    tmdbRating = if (enriched.tmdbRating > 0.0) enriched.tmdbRating else emberDetail.tmdbRating,
                    contentRating = emberDetail.contentRating.ifBlank { enriched.contentRating },
                    vodApps = emberDetail.verifiedVodApps,
                    qualityBadges = emberDetail.qualityBadges.ifEmpty { enriched.qualityBadges },
                    networks = emberDetail.networks.ifEmpty { enriched.networks },
                    watchOnVseeBoxUrl = emberDetail.watchOnVseeBoxUrl ?: enriched.watchOnVseeBoxUrl,
                    trailerYoutubeId = emberDetail.trailerYoutubeId ?: enriched.trailerYoutubeId,
                    vseeContentId = emberDetail.vseeContentId.ifBlank { seedContentId }
                )
            }
        }
        if (!verifiedFromVseeCatalog && enriched.slug.isNotBlank()) {
            vseeBoxApi.fetchTitleDetailByApiUrl("${if (enriched.mediaType == MediaType.SHOW) "show" else "movie"}/${enriched.slug}")
                ?.let { vseeDetail ->
                    verifiedFromVseeCatalog = true
                    enriched = enriched.copy(
                        tmdbId = if (enriched.tmdbId > 0) enriched.tmdbId else vseeDetail.tmdbId,
                        imdbId = enriched.imdbId.ifBlank { vseeDetail.imdbId },
                        imdbUrl = vseeDetail.imdbUrl ?: enriched.imdbUrl,
                        rtUrl = vseeDetail.rtUrl ?: enriched.rtUrl,
                        overview = vseeDetail.overview.ifBlank { enriched.overview },
                        imdbRating = if (vseeDetail.imdbRating > 0.0) vseeDetail.imdbRating else enriched.imdbRating,
                        rtScore = if (vseeDetail.rtScore > 0) vseeDetail.rtScore else enriched.rtScore,
                        tmdbRating = if (enriched.tmdbRating > 0.0) enriched.tmdbRating else vseeDetail.tmdbRating,
                        vodApps = vseeDetail.verifiedVodApps,
                        episodeVodApps = vseeDetail.episodeVodApps,
                        qualityBadges = vseeDetail.qualityBadges.ifEmpty { enriched.qualityBadges },
                        deepLinkUrl = vseeDetail.deepLinkUrl ?: enriched.deepLinkUrl,
                        watchOnVseeBoxUrl = vseeDetail.watchOnVseeBoxUrl ?: enriched.watchOnVseeBoxUrl,
                        heatVodLink = vseeDetail.heatVodLink ?: enriched.heatVodLink,
                        vodUltraLink = vseeDetail.vodUltraLink ?: enriched.vodUltraLink,
                        vseeContentId = vseeDetail.vseeContentId.ifBlank { enriched.vseeContentId }
                    )
                }
        }
        if (!verifiedFromVseeCatalog) {
            val vseeRes = vseeBoxApi.searchTitles(SearchFilter(query = enriched.title, mediaType = enriched.mediaType), page = 1)
            if (vseeRes is ApiResult.Success) {
                val matched = vseeRes.data.firstOrNull {
                    it.mediaType == enriched.mediaType && (
                        (enriched.tmdbId > 0 && it.tmdbId == enriched.tmdbId) ||
                            (it.title.equals(enriched.title, ignoreCase = true) &&
                                (enriched.releaseYear == 0 || it.releaseYear == 0 || kotlin.math.abs(it.releaseYear - enriched.releaseYear) <= 1))
                        )
                }
                if (matched != null) {
                    val matchedCid = matched.vseeContentId.ifBlank { matched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
                    val detailed = (if (matchedCid.isNotBlank()) vseeBoxApi.fetchEmberTitleDetail(matched.mediaType, matchedCid) else null)
                        ?: (if (matched.slug.isNotBlank()) {
                            vseeBoxApi.fetchTitleDetailByApiUrl("${if (matched.mediaType == MediaType.SHOW) "show" else "movie"}/${matched.slug}")
                        } else null)
                        ?: matched
                    enriched = enriched.copy(
                        tmdbId = if (enriched.tmdbId > 0) enriched.tmdbId else detailed.tmdbId,
                        slug = enriched.slug.ifBlank { detailed.slug },
                        imdbId = enriched.imdbId.ifBlank { detailed.imdbId },
                        imdbUrl = detailed.imdbUrl ?: enriched.imdbUrl,
                        rtUrl = detailed.rtUrl ?: enriched.rtUrl,
                        imdbRating = if (detailed.imdbRating > 0.0) detailed.imdbRating else enriched.imdbRating,
                        rtScore = if (detailed.rtScore > 0) detailed.rtScore else enriched.rtScore,
                        tmdbRating = if (enriched.tmdbRating > 0.0) enriched.tmdbRating else detailed.tmdbRating,
                        vodApps = detailed.verifiedVodApps,
                        episodeVodApps = detailed.episodeVodApps.ifEmpty { matched.episodeVodApps },
                        qualityBadges = detailed.qualityBadges.ifEmpty { enriched.qualityBadges },
                        deepLinkUrl = detailed.deepLinkUrl ?: enriched.deepLinkUrl,
                        watchOnVseeBoxUrl = detailed.watchOnVseeBoxUrl ?: enriched.watchOnVseeBoxUrl,
                        heatVodLink = detailed.heatVodLink ?: enriched.heatVodLink,
                        vodUltraLink = detailed.vodUltraLink ?: enriched.vodUltraLink,
                        trailerYoutubeId = detailed.trailerYoutubeId ?: enriched.trailerYoutubeId,
                        vseeContentId = detailed.vseeContentId.ifBlank { matchedCid.ifBlank { enriched.vseeContentId } }
                    )
                } else {
                    enriched = enriched.copy(
                        vodApps = emptyList(),
                        episodeVodApps = emptyMap(),
                        heatVodLink = null,
                        vodUltraLink = null
                    )
                }
            }
        }

        // For TV shows, fetch Ember's exact per-season sources & per-episode heat_id list
        val showCid = enriched.vseeContentId.ifBlank { enriched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
        var emberSeasons: List<EmberSeasonData> = emptyList()
        if (enriched.mediaType == MediaType.SHOW && showCid.isNotBlank()) {
            emberSeasons = vseeBoxApi.fetchEmberEpisodes(showCid)
            if (emberSeasons.isNotEmpty()) {
                emberSeasonsCache[showCid] = emberSeasons
                val epMap = buildEpisodeAvailabilityMap(emberSeasons, enriched.verifiedVodApps)
                val unionApps = (enriched.verifiedVodApps + epMap.values.flatten()).distinct()
                enriched = enriched.copy(
                    vodApps = VodAvailabilityHelper.normalizeApps(unionApps),
                    episodeVodApps = epMap.ifEmpty { enriched.episodeVodApps }
                )
            }
        }

        var resolvedTmdbId = enriched.tmdbId
        if (resolvedTmdbId <= 0 && tmdbApi.isConfigured()) {
            resolvedTmdbId = tmdbApi.findTmdbIdByTitle(enriched.title, enriched.mediaType, enriched.releaseYear)
        }

        val heatIdLookup = buildMap {
            emberSeasons.forEach { s ->
                s.episodes.forEach { e ->
                    if (e.heatVodId.isNotBlank()) {
                        put(VodAvailabilityHelper.episodeKey(s.seasonNumber, e.episode), e.heatVodId)
                    }
                }
            }
        }

        var seasons: List<SeasonSummary> = emptyList()
        if (resolvedTmdbId > 0 && tmdbApi.isConfigured()) {
            if (enriched.mediaType == MediaType.SHOW) {
                tmdbApi.fetchTvDetails(resolvedTmdbId)?.let { (tv, fetchedSeasons) ->
                    enriched = enriched.copy(
                        tmdbId = resolvedTmdbId,
                        imdbId = enriched.imdbId.ifBlank { tv.imdbId },
                        overview = enriched.overview.ifBlank { tv.overview },
                        posterUrl = enriched.posterUrl ?: tv.posterUrl,
                        backdropUrl = enriched.backdropUrl ?: tv.backdropUrl,
                        releaseYear = if (enriched.releaseYear > 0) enriched.releaseYear else tv.releaseYear,
                        releaseDate = enriched.releaseDate.ifBlank { tv.releaseDate },
                        genres = if (enriched.genres.isNotEmpty()) enriched.genres else tv.genres,
                        contentRating = enriched.contentRating.ifBlank { tv.contentRating },
                        tmdbRating = if (tv.tmdbRating > 0) tv.tmdbRating else enriched.tmdbRating,
                        runtimeMinutes = if (tv.runtimeMinutes > 0) tv.runtimeMinutes else enriched.runtimeMinutes,
                        totalSeasons = tv.totalSeasons,
                        totalEpisodes = tv.totalEpisodes,
                        networks = tv.networks.ifEmpty { enriched.networks },
                        nextAirDate = tv.nextAirDate,
                        nextEpisodeLabel = tv.nextEpisodeLabel
                    )
                    seasons = fetchedSeasons.map { season ->
                        if (season.seasonNumber == 1 || cachedEpisodes.any { it.seasonNumber == season.seasonNumber }) {
                            val eps = tmdbApi.fetchTvSeason(resolvedTmdbId, season.seasonNumber).map { ep ->
                                val key = VodAvailabilityHelper.episodeKey(ep.seasonNumber, ep.episodeNumber)
                                ep.copy(
                                    vodApps = enriched.vodAppsFor(
                                        season = ep.seasonNumber,
                                        episode = ep.episodeNumber,
                                        episodeAirDate = ep.airDate
                                    ),
                                    heatVodId = heatIdLookup[key].orEmpty()
                                )
                            }
                            if (eps.isNotEmpty()) {
                                dao.upsertEpisodes(eps.map { CachedEpisodeEntity.fromSummary(enriched.mediaKey, it) })
                            }
                            season.copy(episodes = eps)
                        } else {
                            season
                        }
                    }
                }
            } else {
                tmdbApi.fetchMovieDetails(resolvedTmdbId)?.let { movie ->
                    enriched = enriched.copy(
                        tmdbId = resolvedTmdbId,
                        imdbId = enriched.imdbId.ifBlank { movie.imdbId },
                        overview = enriched.overview.ifBlank { movie.overview },
                        posterUrl = enriched.posterUrl ?: movie.posterUrl,
                        backdropUrl = enriched.backdropUrl ?: movie.backdropUrl,
                        releaseYear = if (enriched.releaseYear > 0) enriched.releaseYear else movie.releaseYear,
                        releaseDate = enriched.releaseDate.ifBlank { movie.releaseDate },
                        genres = if (enriched.genres.isNotEmpty()) enriched.genres else movie.genres,
                        contentRating = enriched.contentRating.ifBlank { movie.contentRating },
                        tmdbRating = if (movie.tmdbRating > 0) movie.tmdbRating else enriched.tmdbRating,
                        runtimeMinutes = if (movie.runtimeMinutes > 0) movie.runtimeMinutes else enriched.runtimeMinutes
                    )
                }
            }
        } else if (enriched.mediaType == MediaType.SHOW && emberSeasons.isNotEmpty()) {
            seasons = emberSeasons.sortedBy { it.seasonNumber }.map { es ->
                SeasonSummary(
                    seasonNumber = es.seasonNumber,
                    name = "Season ${es.seasonNumber}",
                    episodeCount = es.episodes.size,
                    episodes = es.episodes.map { ep ->
                        EpisodeSummary(
                            seasonNumber = es.seasonNumber,
                            episodeNumber = ep.episode,
                            title = ep.title,
                            airDate = ep.airDate,
                            runtimeMinutes = ep.minutes,
                            stillUrl = ep.image.takeIf { it.startsWith("http") },
                            vodApps = enriched.vodAppsFor(es.seasonNumber, ep.episode, ep.airDate),
                            heatVodId = ep.heatVodId
                        )
                    }
                )
            }
        }

        // Optional OMDb API enrichment for missing IMDb & Rotten Tomatoes scores
        if ((enriched.imdbRating <= 0.0 || enriched.rtScore <= 0) && omdbApi.isConfigured()) {
            omdbApi.fetchRatings(
                imdbId = enriched.imdbId,
                title = enriched.title,
                mediaType = enriched.mediaType,
                year = enriched.releaseYear
            )?.let { omdb ->
                enriched = enriched.copy(
                    imdbId = enriched.imdbId.ifBlank { omdb.imdbId },
                    imdbRating = if (enriched.imdbRating > 0.0) enriched.imdbRating else omdb.imdbRating,
                    rtScore = if (enriched.rtScore > 0) enriched.rtScore else omdb.rtScore
                )
            }
        }

        val wasPinned = dao.getCachedMedia(enriched.mediaKey)?.pinnedForOffline ?: false
        enriched = enriched.copy(isCachedOffline = wasPinned)
        dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(enriched, pinned = wasPinned))
        return enriched to seasons
    }

    suspend fun loadSeasonEpisodes(
        showMediaKey: String,
        tmdbId: Int,
        seasonNumber: Int,
        showTitle: VodTitle? = null
    ): List<EpisodeSummary> {
        val resolvedShow = showTitle ?: dao.getCachedMedia(showMediaKey)?.toVodTitle()
        val cid = resolvedShow?.vseeContentId?.ifBlank { resolvedShow.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }.orEmpty()
        val emberSeasons = if (cid.isNotBlank()) {
            emberSeasonsCache[cid] ?: if (isOnlineNow()) {
                vseeBoxApi.fetchEmberEpisodes(cid).also { if (it.isNotEmpty()) emberSeasonsCache[cid] = it }
            } else emptyList()
        } else emptyList()
        val emberEpMap = emberSeasons
            .firstOrNull { it.seasonNumber == seasonNumber }
            ?.episodes
            ?.associateBy { it.episode }
            .orEmpty()

        fun stampAvailability(list: List<EpisodeSummary>): List<EpisodeSummary> =
            list.map { ep ->
                val heatId = emberEpMap[ep.episodeNumber]?.heatVodId.orEmpty().ifBlank { ep.heatVodId }
                val apps = if (resolvedShow != null) {
                    resolvedShow.vodAppsFor(
                        season = ep.seasonNumber,
                        episode = ep.episodeNumber,
                        episodeAirDate = ep.airDate
                    )
                } else ep.vodApps
                ep.copy(
                    vodApps = if (heatId.isNotBlank() && apps.none { it.equals(VodAppTarget.HEAT_VOD.displayName, true) }) {
                        apps + VodAppTarget.HEAT_VOD.displayName
                    } else apps,
                    heatVodId = heatId
                )
            }

        val cached = dao.getCachedEpisodes(showMediaKey).filter { it.seasonNumber == seasonNumber }
        if (!isOnlineNow() || tmdbId <= 0 || !tmdbApi.isConfigured()) {
            val fromCached = cached.map { it.toEpisodeSummary() }
            if (fromCached.isNotEmpty()) return stampAvailability(fromCached)
            return emberEpMap.values.sortedBy { it.episode }.map { ep ->
                EpisodeSummary(
                    seasonNumber = seasonNumber,
                    episodeNumber = ep.episode,
                    title = ep.title,
                    airDate = ep.airDate,
                    runtimeMinutes = ep.minutes,
                    stillUrl = ep.image.takeIf { it.startsWith("http") },
                    vodApps = resolvedShow?.vodAppsFor(seasonNumber, ep.episode, ep.airDate).orEmpty(),
                    heatVodId = ep.heatVodId
                )
            }
        }
        val fetched = tmdbApi.fetchTvSeason(tmdbId, seasonNumber)
        if (fetched.isNotEmpty()) {
            dao.upsertEpisodes(fetched.map { CachedEpisodeEntity.fromSummary(showMediaKey, it) })
            return stampAvailability(fetched)
        }
        return stampAvailability(cached.map { it.toEpisodeSummary() })
    }

    suspend fun pinTitleOffline(title: VodTitle, pinned: Boolean) {
        dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(title.copy(isCachedOffline = pinned), pinned = pinned))
        if (pinned && title.mediaType == MediaType.SHOW && title.tmdbId > 0 && tmdbApi.isConfigured() && isOnlineNow()) {
            val detail = tmdbApi.fetchTvDetails(title.tmdbId)
            detail?.second?.take(3)?.forEach { season ->
                val eps = tmdbApi.fetchTvSeason(title.tmdbId, season.seasonNumber)
                if (eps.isNotEmpty()) {
                    dao.upsertEpisodes(eps.map { CachedEpisodeEntity.fromSummary(title.mediaKey, it) })
                }
            }
        }
    }

    suspend fun cacheWatchlistOffline(entries: List<WatchlistEntry>) {
        entries.forEach { entry ->
            val vod = entry.toVodTitle().copy(isCachedOffline = true)
            dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(vod, pinned = true))
            if (isOnlineNow() && vod.tmdbId > 0 && tmdbApi.isConfigured()) {
                loadFullTitleDetails(vod)
                pinTitleOffline(vod, true)
            }
        }
    }

    // --- 3-WEEK RELEASE CALENDAR (±21 DAYS) & ENRICHED UP NEXT ---

    private fun isoDateOffset(daysOffset: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, daysOffset)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    suspend fun loadReleaseCalendar(
        watchedHistory: List<WatchedRecord>,
        watchlistEntries: List<WatchlistEntry>,
        episodeProgress: List<EpisodeProgress>
    ): List<CalendarEntry> {
        val minDate = isoDateOffset(-21)
        val today = isoDateOffset(0)
        val maxDate = isoDateOffset(21)

        val watchedEpKeys = episodeProgress.filter { it.watched }
            .map { "${it.showMediaKey}_s${it.seasonNumber}_e${it.episodeNumber}" }
            .toSet()
        val watchedMediaKeys = watchedHistory.filter { it.watchedCompleted }.map { it.mediaKey }.toSet()
        val trackedShowKeys = (
            watchedHistory.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW }.map { it.mediaKey } +
                watchlistEntries.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW }.map { it.mediaKey }
            ).toSet()

        val entriesMap = LinkedHashMap<String, CalendarEntry>()

        // 1. Optional Trakt My Shows Calendar (±21 days = 43 days), strictly gated by isTraktActive
        if (isOnlineNow() && traktHub.isTraktActive()) {
            traktHub.fetchCalendarShows(minDate, 43).forEach { entry ->
                val cached = dao.getCachedMedia(entry.mediaKey)?.toVodTitle()
                val enrichedPoster = cached?.posterUrl ?: entry.posterUrl
                entriesMap[entry.id] = entry.copy(
                    imdbId = entry.imdbId.ifBlank { cached?.imdbId.orEmpty() },
                    imdbUrl = cached?.imdbUrl ?: entry.imdbUrl,
                    rtUrl = cached?.rtUrl ?: entry.rtUrl,
                    posterUrl = enrichedPoster,
                    tmdbRating = cached?.tmdbRating ?: entry.tmdbRating,
                    imdbRating = cached?.imdbRating ?: entry.imdbRating,
                    rtScore = cached?.rtScore ?: entry.rtScore,
                    vodApps = cached?.vodApps?.ifEmpty { entry.vodApps } ?: entry.vodApps,
                    deepLinkUrl = cached?.deepLinkUrl ?: entry.deepLinkUrl,
                    isWatched = "${entry.mediaKey}_s${entry.seasonNumber}_e${entry.episodeNumber}" in watchedEpKeys
                )
            }
        }

        // 2. Tracked Shows via cached episodes + TMDB latest season
        val trackedMeta = LinkedHashMap<String, VodTitle>()
        watchedHistory.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW }.forEach { rec ->
            trackedMeta[rec.mediaKey] = VodTitle(
                mediaKey = rec.mediaKey,
                title = rec.title,
                mediaType = MediaType.SHOW,
                tmdbId = rec.tmdbId.toInt(),
                traktId = rec.traktId.toInt(),
                posterUrl = rec.posterUrl,
                runtimeMinutes = rec.runtimeMinutes.toInt()
            )
        }
        watchlistEntries.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW }.forEach { wl ->
            if (!trackedMeta.containsKey(wl.mediaKey)) {
                trackedMeta[wl.mediaKey] = wl.toVodTitle()
            }
        }

        for ((mediaKey, seedShow) in trackedMeta.entries.take(12)) {
            val cachedShow = dao.getCachedMedia(mediaKey)?.toVodTitle() ?: seedShow
            var episodes = dao.getCachedEpisodes(mediaKey)
            if (isOnlineNow() && cachedShow.tmdbId > 0 && tmdbApi.isConfigured()) {
                val detail = tmdbApi.fetchTvDetails(cachedShow.tmdbId)
                if (detail != null) {
                    val latestSeason = detail.second.maxOfOrNull { it.seasonNumber } ?: 1
                    val fetchedEps = tmdbApi.fetchTvSeason(cachedShow.tmdbId, latestSeason)
                    if (fetchedEps.isNotEmpty()) {
                        dao.upsertEpisodes(fetchedEps.map { CachedEpisodeEntity.fromSummary(mediaKey, it) })
                        episodes = dao.getCachedEpisodes(mediaKey)
                    }
                }
            }
            val cachedCatalogPool = dao.searchCachedMedia("").map { it.toVodTitle() }
            val resolvedShowVodApps = resolveVerifiedVodAppsFromPool(
                pool = cachedCatalogPool,
                seed = cachedShow
            )
            episodes.filter { it.airDate.length >= 10 && it.airDate.take(10) in minDate..maxDate }
                .forEach { ep ->
                    val dateStr = ep.airDate.take(10)
                    val isReleased = dateStr <= today
                    val id = "show_${mediaKey}_s${ep.seasonNumber}_e${ep.episodeNumber}"
                    if (!entriesMap.containsKey(id)) {
                        entriesMap[id] = CalendarEntry(
                            id = id,
                            mediaKey = mediaKey,
                            title = cachedShow.title,
                            mediaType = MediaType.SHOW,
                            tmdbId = cachedShow.tmdbId,
                            traktId = cachedShow.traktId,
                            imdbId = cachedShow.imdbId,
                            imdbUrl = cachedShow.imdbUrl,
                            rtUrl = cachedShow.rtUrl,
                            slug = cachedShow.slug,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            episodeTitle = ep.title,
                            overview = ep.overview,
                            airDate = dateStr,
                            posterUrl = cachedShow.posterUrl,
                            stillUrl = ep.stillUrl,
                            runtimeMinutes = ep.runtimeMinutes,
                            tmdbRating = cachedShow.tmdbRating,
                            imdbRating = cachedShow.imdbRating,
                            rtScore = cachedShow.rtScore,
                            vodApps = if (isReleased) resolvedShowVodApps else emptyList(),
                            deepLinkUrl = cachedShow.deepLinkUrl,
                            isReleased = isReleased,
                            isTracked = true,
                            isWatched = "${mediaKey}_s${ep.seasonNumber}_e${ep.episodeNumber}" in watchedEpKeys
                        )
                    }
                }
        }

        // 3. WatchOnVseeBox /new + TMDB On-The-Air & Upcoming/Now Playing within ±21 days
        if (isOnlineNow()) {
            val newReleases = vseeBoxApi.fetchNewReleases()
            val tmdbReleases = if (tmdbApi.isConfigured()) {
                tmdbApi.fetchMovieUpcoming() + tmdbApi.fetchMovieNowPlaying() + tmdbApi.fetchTvOnTheAir()
            } else {
                emptyList()
            }
            (newReleases + tmdbReleases).forEach { vod ->
                val dateStr = (vod.nextAirDate ?: vod.releaseDate).take(10)
                if (dateStr.length == 10 && dateStr in minDate..maxDate) {
                    val id = "vod_${vod.mediaKey}_$dateStr"
                    if (!entriesMap.containsKey(id)) {
                        entriesMap[id] = CalendarEntry(
                            id = id,
                            mediaKey = vod.mediaKey,
                            title = vod.title,
                            mediaType = vod.mediaType,
                            tmdbId = vod.tmdbId,
                            traktId = vod.traktId,
                            imdbId = vod.imdbId,
                            imdbUrl = vod.imdbUrl,
                            rtUrl = vod.rtUrl,
                            slug = vod.slug,
                            episodeTitle = vod.nextEpisodeLabel.orEmpty(),
                            overview = vod.overview,
                            airDate = dateStr,
                            posterUrl = vod.posterUrl,
                            runtimeMinutes = vod.runtimeMinutes.takeIf { it > 0 } ?: 100,
                            tmdbRating = vod.tmdbRating,
                            imdbRating = vod.imdbRating,
                            rtScore = vod.rtScore,
                            vodApps = vod.vodApps,
                            deepLinkUrl = vod.deepLinkUrl,
                            isReleased = dateStr <= today,
                            isTracked = vod.mediaKey in trackedShowKeys || vod.mediaKey in watchedMediaKeys,
                            isWatched = vod.mediaKey in watchedMediaKeys
                        )
                    }
                }
            }
        }

        // 4. Cached media fallback within ±21 days
        dao.searchCachedMedia("").forEach { entity ->
            val vod = entity.toVodTitle()
            val dateStr = (vod.nextAirDate ?: vod.releaseDate).take(10)
            if (dateStr.length == 10 && dateStr in minDate..maxDate) {
                val id = "vod_${vod.mediaKey}_$dateStr"
                if (!entriesMap.containsKey(id)) {
                    entriesMap[id] = CalendarEntry(
                        id = id,
                        mediaKey = vod.mediaKey,
                        title = vod.title,
                        mediaType = vod.mediaType,
                        tmdbId = vod.tmdbId,
                        traktId = vod.traktId,
                        imdbId = vod.imdbId,
                        imdbUrl = vod.imdbUrl,
                        rtUrl = vod.rtUrl,
                        slug = vod.slug,
                        episodeTitle = vod.nextEpisodeLabel.orEmpty(),
                        overview = vod.overview,
                        airDate = dateStr,
                        posterUrl = vod.posterUrl,
                        runtimeMinutes = vod.runtimeMinutes.takeIf { it > 0 } ?: 90,
                        tmdbRating = vod.tmdbRating,
                        imdbRating = vod.imdbRating,
                        rtScore = vod.rtScore,
                        vodApps = vod.vodApps,
                        deepLinkUrl = vod.deepLinkUrl,
                        isReleased = dateStr <= today,
                        isTracked = vod.mediaKey in trackedShowKeys,
                        isWatched = vod.mediaKey in watchedMediaKeys
                    )
                }
            }
        }

        return entriesMap.values.sortedWith(
            compareByDescending<CalendarEntry> { it.isTracked }
                .thenBy { it.airDate }
                .thenBy { it.title }
        ).sortedBy { it.airDate }
    }

    suspend fun buildEnrichedUpNext(
        traktItems: List<UpNextItem>,
        watchedHistory: List<WatchedRecord>,
        watchlistEntries: List<WatchlistEntry>,
        episodeProgress: List<EpisodeProgress>,
        dismissedUpNextKeys: Set<String> = emptySet()
    ): List<UpNextItem> {
        val today = isoDateOffset(0)
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val watchedEpSet = episodeProgress.filter { it.watched }
            .map { "${it.showMediaKey}_s${it.seasonNumber}_e${it.episodeNumber}" }
            .toSet()

        val localLastWatchedMap = mutableMapOf<String, String>()
        watchedHistory.forEach { rec ->
            val dateStr = rec.updatedAt?.toDate()?.let { dateFmt.format(it) }.orEmpty()
            if (dateStr.isNotBlank()) {
                val prev = localLastWatchedMap[rec.mediaKey].orEmpty()
                if (dateStr > prev) localLastWatchedMap[rec.mediaKey] = dateStr
            }
        }
        episodeProgress.filter { it.watched }.forEach { ep ->
            val dateStr = ep.updatedAt?.toDate()?.let { dateFmt.format(it) }.orEmpty()
            if (dateStr.isNotBlank()) {
                val prev = localLastWatchedMap[ep.showMediaKey].orEmpty()
                if (dateStr > prev) localLastWatchedMap[ep.showMediaKey] = dateStr
            }
        }

        val result = LinkedHashMap<String, UpNextItem>()
        val cachedCatalogPool = dao.searchCachedMedia("").map { it.toVodTitle() }

        // Enrich Trakt items with cached/TMDB posters, ratings, episode overview, air date, and last watched date
        for (item in traktItems) {
            if (item.showMediaKey in dismissedUpNextKeys) continue
            var cached = dao.getCachedMedia(item.showMediaKey)?.toVodTitle()
            if (cached == null && item.tmdbId > 0 && isOnlineNow() && tmdbApi.isConfigured()) {
                tmdbApi.fetchTvDetails(item.tmdbId)?.let { (tv, _) ->
                    dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(tv))
                    cached = tv
                }
            }
            var localEps = dao.getCachedEpisodes(item.showMediaKey)
            var matchedEp = localEps.firstOrNull {
                it.seasonNumber == item.seasonNumber && it.episodeNumber == item.episodeNumber
            }
            val resolvedTmdbId = item.tmdbId.takeIf { it > 0 } ?: (cached?.tmdbId ?: 0)
            val needsEpisodeMeta = matchedEp == null ||
                (item.episodeOverview.isBlank() && matchedEp.overview.isBlank()) ||
                (item.airDate.isBlank() && matchedEp.airDate.isBlank())
            if (needsEpisodeMeta && resolvedTmdbId > 0 && item.seasonNumber > 0 && isOnlineNow() && tmdbApi.isConfigured()) {
                val fetchedSeason = tmdbApi.fetchTvSeason(resolvedTmdbId, item.seasonNumber)
                if (fetchedSeason.isNotEmpty()) {
                    dao.upsertEpisodes(fetchedSeason.map { CachedEpisodeEntity.fromSummary(item.showMediaKey, it) })
                    localEps = dao.getCachedEpisodes(item.showMediaKey)
                    matchedEp = localEps.firstOrNull {
                        it.seasonNumber == item.seasonNumber && it.episodeNumber == item.episodeNumber
                    }
                }
            }
            val localUnwatchedReleased = localEps.count { ep ->
                ep.airDate.isNotBlank() && ep.airDate.take(10) <= today &&
                    "${item.showMediaKey}_s${ep.seasonNumber}_e${ep.episodeNumber}" !in watchedEpSet
            }
            val resolvedLastWatched = item.lastWatchedDate.ifBlank {
                localLastWatchedMap[item.showMediaKey].orEmpty()
            }
            val resolvedAirDate = item.airDate.ifBlank { matchedEp?.airDate.orEmpty() }
            val resolvedVodApps = if (VodAvailabilityHelper.isFutureReleaseDate(resolvedAirDate)) {
                emptyList()
            } else {
                resolveVerifiedVodAppsFromPool(
                    pool = cachedCatalogPool,
                    seed = cached ?: item.toVodTitle()
                ).ifEmpty { VodAvailabilityHelper.normalizeApps(item.vodApps) }
            }
            result[item.showMediaKey] = item.copy(
                tmdbId = resolvedTmdbId,
                imdbId = item.imdbId.ifBlank { cached?.imdbId.orEmpty() },
                imdbUrl = cached?.imdbUrl ?: item.imdbUrl,
                rtUrl = cached?.rtUrl ?: item.rtUrl,
                slug = item.slug.ifBlank { cached?.slug.orEmpty() },
                deepLinkUrl = item.deepLinkUrl ?: cached?.deepLinkUrl,
                posterUrl = cached?.posterUrl ?: item.posterUrl,
                stillUrl = matchedEp?.stillUrl ?: item.stillUrl,
                episodeTitle = item.episodeTitle.ifBlank { matchedEp?.title.orEmpty() },
                episodeOverview = item.episodeOverview.ifBlank { matchedEp?.overview.orEmpty() },
                airDate = resolvedAirDate,
                lastWatchedDate = resolvedLastWatched,
                tmdbRating = cached?.tmdbRating ?: item.tmdbRating,
                imdbRating = cached?.imdbRating ?: item.imdbRating,
                rtScore = cached?.rtScore ?: item.rtScore,
                vodApps = resolvedVodApps,
                unwatchedReleasedCount = if (localUnwatchedReleased > 0) localUnwatchedReleased else item.unwatchedReleasedCount.coerceAtLeast(0)
            )
        }

        // Also build Up Next for tracked/in-progress shows not already from Trakt
        val showCandidates = LinkedHashMap<String, VodTitle>()
        watchedHistory.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW && !it.watchedCompleted }
            .forEach { rec ->
                showCandidates[rec.mediaKey] = VodTitle(
                    mediaKey = rec.mediaKey,
                    title = rec.title,
                    mediaType = MediaType.SHOW,
                    tmdbId = rec.tmdbId.toInt(),
                    traktId = rec.traktId.toInt(),
                    posterUrl = rec.posterUrl,
                    runtimeMinutes = rec.runtimeMinutes.toInt()
                )
            }
        watchlistEntries.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW }
            .forEach { wl ->
                if (!showCandidates.containsKey(wl.mediaKey)) {
                    showCandidates[wl.mediaKey] = wl.toVodTitle()
                }
            }

        for ((mediaKey, seed) in showCandidates.entries.take(15)) {
            if (mediaKey in dismissedUpNextKeys || result.containsKey(mediaKey)) continue
            var cachedShow = dao.getCachedMedia(mediaKey)?.toVodTitle() ?: seed
            var eps = dao.getCachedEpisodes(mediaKey)
            if (eps.isEmpty() && isOnlineNow() && cachedShow.tmdbId > 0 && tmdbApi.isConfigured()) {
                val details = tmdbApi.fetchTvDetails(cachedShow.tmdbId)
                if (details != null) {
                    cachedShow = details.first
                    dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(cachedShow))
                    val targetSeason = details.second.firstOrNull()?.seasonNumber ?: 1
                    val fetched = tmdbApi.fetchTvSeason(cachedShow.tmdbId, targetSeason)
                    if (fetched.isNotEmpty()) {
                        dao.upsertEpisodes(fetched.map { CachedEpisodeEntity.fromSummary(mediaKey, it) })
                        eps = dao.getCachedEpisodes(mediaKey)
                    }
                }
            }
            val unwatchedReleased = eps.filter { ep ->
                WatchProgressRepository.isAiredAndAvailable(ep.airDate, isAvailable = true, todayIso = today) &&
                    "${mediaKey}_s${ep.seasonNumber}_e${ep.episodeNumber}" !in watchedEpSet
            }
            val nextEp = unwatchedReleased.firstOrNull()
            if (nextEp != null) {
                val resolvedVodApps = if (VodAvailabilityHelper.isFutureReleaseDate(nextEp.airDate)) {
                    emptyList()
                } else {
                    resolveVerifiedVodAppsFromPool(pool = cachedCatalogPool, seed = cachedShow)
                }
                result[mediaKey] = UpNextItem(
                    title = cachedShow.title,
                    showMediaKey = mediaKey,
                    tmdbId = cachedShow.tmdbId,
                    traktId = cachedShow.traktId,
                    imdbId = cachedShow.imdbId,
                    imdbUrl = cachedShow.imdbUrl,
                    rtUrl = cachedShow.rtUrl,
                    slug = cachedShow.slug,
                    deepLinkUrl = cachedShow.deepLinkUrl,
                    seasonNumber = nextEp.seasonNumber,
                    episodeNumber = nextEp.episodeNumber,
                    episodeTitle = nextEp.title,
                    episodeOverview = nextEp.overview,
                    airDate = nextEp.airDate,
                    lastWatchedDate = localLastWatchedMap[mediaKey].orEmpty(),
                    posterUrl = cachedShow.posterUrl,
                    stillUrl = nextEp.stillUrl,
                    runtimeMinutes = nextEp.runtimeMinutes,
                    unwatchedReleasedCount = unwatchedReleased.size,
                    tmdbRating = cachedShow.tmdbRating,
                    imdbRating = cachedShow.imdbRating,
                    rtScore = cachedShow.rtScore,
                    vodApps = resolvedVodApps,
                    fromTrakt = false
                )
            }
        }

        return result.values.toList()
    }

    private fun resolveVerifiedVodAppsFromPool(pool: List<VodTitle>, seed: VodTitle): List<String> {
        val direct = seed.verifiedVodApps
        if (direct.isNotEmpty()) return direct
        val normalizedSeed = seed.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        val matched = pool.firstOrNull { candidate ->
            candidate.verifiedVodApps.isNotEmpty() && (
                (seed.tmdbId > 0 && candidate.tmdbId == seed.tmdbId && candidate.mediaType == seed.mediaType) ||
                    (seed.imdbId.isNotBlank() && candidate.imdbId.equals(seed.imdbId, ignoreCase = true)) ||
                    (normalizedSeed.isNotBlank() &&
                        candidate.mediaType == seed.mediaType &&
                        candidate.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") == normalizedSeed)
                )
        }
        return matched?.verifiedVodApps.orEmpty()
    }

    // --- PERSONALIZED RECOMMENDATION ENGINE ---

    suspend fun computePersonalizedRecommendations(
        profile: HouseholdProfile?,
        watchedHistory: List<WatchedRecord>,
        watchlistEntries: List<WatchlistEntry>,
        catalogFallback: List<VodTitle>,
        dismissedRecommendedKeys: Set<String> = emptySet()
    ): Pair<GenreAffinityProfile, List<RecommendationPick>> {
        val genreWeights = mutableMapOf<String, Double>()
        val ratedRecords = watchedHistory.filter { it.userRating > 0 }
        val avgRating = if (ratedRecords.isNotEmpty()) ratedRecords.map { it.userRating.toDouble() }.average() else 7.5

        profile?.preferredGenres?.forEach { genre ->
            genreWeights[genre] = (genreWeights[genre] ?: 0.0) + 2.0
        }

        watchedHistory.forEach { record ->
            val ratingWeight = when {
                record.userRating >= 8 -> 4.0
                record.userRating >= 6 -> 2.0
                record.userRating in 1..4 -> -1.5
                else -> 1.2
            }
            record.genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { genre ->
                genreWeights[genre] = (genreWeights[genre] ?: 0.0) + ratingWeight
            }
        }

        watchlistEntries.forEach { entry ->
            entry.genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { genre ->
                genreWeights[genre] = (genreWeights[genre] ?: 0.0) + 1.4
            }
        }

        val topGenres = genreWeights.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }

        val years = watchedHistory.map { it.releaseYear.toInt() }.filter { it > 1920 }
        val preferredEra = if (years.isNotEmpty()) (years.average().toInt() / 10) * 10 else null
        val affinityProfile = GenreAffinityProfile(topGenres, preferredEra, avgRating)

        // Exclude any title completely marked as watched, currently on a watchlist, or dismissed by the user
        val completedRecords = watchedHistory.filter { it.watchedCompleted }
        val excludedKeys = buildSet {
            completedRecords.forEach { add(it.mediaKey) }
            watchlistEntries.forEach { add(it.mediaKey) }
            addAll(dismissedRecommendedKeys)
        }
        val excludedTmdbKeys = buildSet {
            completedRecords.filter { it.tmdbId > 0 }.forEach {
                add("${MediaType.fromRaw(it.mediaType).apiValue}_${it.tmdbId}")
            }
            watchlistEntries.filter { it.tmdbId > 0 }.forEach {
                add("${MediaType.fromRaw(it.mediaType).apiValue}_${it.tmdbId}")
            }
        }
        val excludedTitleKeys = buildSet {
            completedRecords.forEach {
                add("${MediaType.fromRaw(it.mediaType).apiValue}_${it.title.trim().lowercase()}")
            }
            watchlistEntries.forEach {
                add("${MediaType.fromRaw(it.mediaType).apiValue}_${it.title.trim().lowercase()}")
            }
        }

        val candidates = mutableListOf<VodTitle>()

        if (isOnlineNow() && tmdbApi.isConfigured()) {
            val topSeeds = watchedHistory
                .filter { it.tmdbId > 0 && (it.userRating >= 7 || it.watchedCompleted) }
                .sortedByDescending { it.userRating }
                .take(2)

            for (seed in topSeeds) {
                candidates += tmdbApi.fetchRecommendations(seed.tmdbId.toInt(), MediaType.fromRaw(seed.mediaType))
            }

            if (topGenres.isNotEmpty()) {
                val topNames = topGenres.take(3).map { it.first }
                candidates += tmdbApi.discoverByGenres(topNames, MediaType.SHOW)
                candidates += tmdbApi.discoverByGenres(topNames, MediaType.MOVIE)
            }
        }

        if (candidates.size < 12) {
            candidates += catalogFallback
        }

        val unique = candidates
            .distinctBy { it.mediaKey }
            .filter { item ->
                val tmdbKey = if (item.tmdbId > 0) "${item.mediaType.apiValue}_${item.tmdbId}" else ""
                val titleKey = "${item.mediaType.apiValue}_${item.title.trim().lowercase()}"
                item.mediaKey !in excludedKeys &&
                    (tmdbKey.isEmpty() || tmdbKey !in excludedTmdbKeys) &&
                    titleKey !in excludedTitleKeys
            }
            .filter { item ->
                profile?.kidFriendly != true ||
                    item.contentRating.isBlank() ||
                    item.contentRating in listOf("G", "PG", "TV-Y", "TV-Y7", "TV-G", "TV-PG")
            }

        val ranked = unique.map { item ->
            var score = item.primaryRating * 1.2
            val matchedGenres = item.genres.filter { g -> topGenres.any { it.first.equals(g, ignoreCase = true) } }
            score += matchedGenres.sumOf { g -> topGenres.firstOrNull { it.first.equals(g, true) }?.second ?: 1.0 }
            if (preferredEra != null && item.releaseYear >= preferredEra) {
                score += 1.0
            }
            val reason = when {
                matchedGenres.isNotEmpty() && ratedRecords.isNotEmpty() ->
                    "Matches your ${matchedGenres.take(2).joinToString(" & ")} ratings"
                matchedGenres.isNotEmpty() ->
                    "Tailored for your ${matchedGenres.first()} taste"
                item.primaryRating >= 7.5 ->
                    "Critically acclaimed (${String.format("%.1f", item.primaryRating)}★)"
                else -> "Trending on vSeeBox VOD"
            }
            RecommendationPick(item = item, score = score, reason = reason)
        }.sortedByDescending { it.score }.take(18)

        return affinityProfile to ranked
    }

    // --- OFFLINE-FIRST MUTATIONS & QUEUE ---

    suspend fun saveWatchlistItemOfflineFirst(
        userId: String,
        watchlistId: String,
        profileId: String,
        title: VodTitle
    ): Boolean {
        dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(title))
        if (isOnlineNow()) {
            val res = firestoreRepo.addTitleToWatchlist(watchlistId, profileId, title)
            if (res.isSuccess) return res.getOrDefault(true)
        }
        val payload = JSONObject().apply {
            put("watchlistId", watchlistId)
            put("profileId", profileId)
            put("mediaKey", title.mediaKey)
            put("mediaType", title.mediaType.apiValue)
            put("tmdbId", title.tmdbId)
            put("traktId", title.traktId)
            put("title", title.title)
            put("posterUrl", title.posterUrl ?: "")
            put("releaseYear", title.releaseYear)
            put("genresCsv", title.genres.joinToString(","))
            put("contentRating", title.contentRating)
            put("ratingScore", title.primaryRating)
            put("vodSourcesCsv", title.vodApps.joinToString(","))
        }
        dao.enqueueSyncOp(
            OfflineSyncOpEntity(userId = userId, opType = OP_ADD_WATCHLIST_ITEM, payloadJson = payload.toString())
        )
        return true
    }

    suspend fun hydrateImportedCandidate(candidate: ImportedWatchlistCandidate): VodTitle {
        var resolved: VodTitle? = null
        if (isOnlineNow() && tmdbApi.isConfigured()) {
            resolved = when {
                candidate.tmdbId > 0 && candidate.mediaType == MediaType.SHOW ->
                    tmdbApi.fetchTvDetails(candidate.tmdbId)?.first
                candidate.tmdbId > 0 ->
                    tmdbApi.fetchMovieDetails(candidate.tmdbId)
                else ->
                    tmdbApi.searchByTitleOrImdb(
                        title = candidate.title,
                        mediaType = candidate.mediaType,
                        year = candidate.releaseYear,
                        imdbId = candidate.imdbId
                    )
            }
        }
        val base = resolved ?: VodTitle(
            mediaKey = when {
                candidate.tmdbId > 0 -> "${candidate.mediaType.apiValue.lowercase()}_tmdb_${candidate.tmdbId}"
                candidate.imdbId.isNotBlank() -> "${candidate.mediaType.apiValue.lowercase()}_${candidate.imdbId}"
                else -> "${candidate.mediaType.apiValue.lowercase()}_${candidate.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}_${candidate.releaseYear}"
            },
            title = candidate.title,
            mediaType = candidate.mediaType,
            tmdbId = candidate.tmdbId,
            traktId = candidate.traktId,
            imdbId = candidate.imdbId,
            overview = candidate.overview,
            posterUrl = candidate.posterUrl,
            releaseYear = candidate.releaseYear
        )
        return base.copy(
            traktId = if (base.traktId > 0) base.traktId else candidate.traktId,
            imdbId = base.imdbId.ifBlank { candidate.imdbId },
            releaseYear = if (base.releaseYear > 0) base.releaseYear else candidate.releaseYear
        )
    }

    suspend fun saveWatchedOfflineFirst(
        userId: String,
        profileId: String,
        title: VodTitle,
        watchedCompleted: Boolean,
        progressPercent: Int,
        userRating: Int? = null,
        lastSeason: Int = 0,
        lastEpisode: Int = 0
    ) {
        dao.upsertSingleMedia(CachedMediaEntity.fromVodTitle(title))
        if (isOnlineNow()) {
            val res = firestoreRepo.upsertWatchedRecord(
                profileId = profileId,
                title = title,
                watchedCompleted = watchedCompleted,
                progressPercent = progressPercent,
                userRating = userRating,
                lastSeason = lastSeason,
                lastEpisode = lastEpisode
            )
            if (userRating != null && userRating in 1..10) {
                traktHub.syncRating(title.mediaType == MediaType.SHOW, title.traktId, title.tmdbId, userRating)
            }
            if (watchedCompleted) {
                traktHub.markAsWatched(
                    isTvShow = title.mediaType == MediaType.SHOW,
                    traktId = title.traktId,
                    tmdbId = title.tmdbId,
                    season = lastSeason.takeIf { it > 0 },
                    episode = lastEpisode.takeIf { it > 0 }
                )
            }
            if (res.isSuccess) return
        }

        val payload = JSONObject().apply {
            put("profileId", profileId)
            put("mediaKey", title.mediaKey)
            put("mediaType", title.mediaType.apiValue)
            put("tmdbId", title.tmdbId)
            put("traktId", title.traktId)
            put("title", title.title)
            put("posterUrl", title.posterUrl ?: "")
            put("genresCsv", title.genres.joinToString(","))
            put("releaseYear", title.releaseYear)
            put("watchedCompleted", watchedCompleted)
            put("progressPercent", progressPercent)
            put("userRating", userRating ?: -1)
            put("runtimeMinutes", title.runtimeMinutes)
            put("lastSeason", lastSeason)
            put("lastEpisode", lastEpisode)
        }
        dao.enqueueSyncOp(
            OfflineSyncOpEntity(userId = userId, opType = OP_SET_WATCHED, payloadJson = payload.toString())
        )
    }

    suspend fun toggleEpisodeOfflineFirst(
        userId: String,
        profileId: String,
        showTitle: VodTitle,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String,
        watched: Boolean
    ) {
        if (isOnlineNow()) {
            val res = firestoreRepo.setEpisodeWatched(
                profileId = profileId,
                showMediaKey = showTitle.mediaKey,
                tmdbShowId = showTitle.tmdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                episodeTitle = episodeTitle,
                watched = watched
            )
            if (watched) {
                traktHub.markAsWatched(
                    isTvShow = true,
                    traktId = showTitle.traktId,
                    tmdbId = showTitle.tmdbId,
                    season = seasonNumber,
                    episode = episodeNumber
                )
            } else {
                traktHub.removeFromHistory(
                    isTvShow = true,
                    traktId = showTitle.traktId,
                    tmdbId = showTitle.tmdbId,
                    season = seasonNumber,
                    episode = episodeNumber
                )
            }
            if (res.isSuccess) return
        }
        val payload = JSONObject().apply {
            put("profileId", profileId)
            put("showMediaKey", showTitle.mediaKey)
            put("tmdbShowId", showTitle.tmdbId)
            put("traktId", showTitle.traktId)
            put("seasonNumber", seasonNumber)
            put("episodeNumber", episodeNumber)
            put("episodeTitle", episodeTitle)
            put("watched", watched)
        }
        dao.enqueueSyncOp(
            OfflineSyncOpEntity(userId = userId, opType = OP_TOGGLE_EPISODE, payloadJson = payload.toString())
        )
    }

    suspend fun removeSeasonFromTraktHistory(showTitle: VodTitle, seasonNumber: Int) {
        if (isOnlineNow()) {
            traktHub.removeFromHistory(
                isTvShow = true,
                traktId = showTitle.traktId,
                tmdbId = showTitle.tmdbId,
                fullSeasonNumber = seasonNumber
            )
        }
    }

    suspend fun flushOfflineQueue(userId: String): Int {
        if (!isOnlineNow() || userId.isBlank()) return 0
        val pending = dao.getPendingSyncOps(userId)
        var syncedCount = 0
        for (op in pending) {
            try {
                val json = JSONObject(op.payloadJson)
                val ok = when (op.opType) {
                    OP_ADD_WATCHLIST_ITEM -> {
                        val title = VodTitle(
                            mediaKey = json.getString("mediaKey"),
                            title = json.getString("title"),
                            mediaType = MediaType.fromRaw(json.getString("mediaType")),
                            tmdbId = json.optInt("tmdbId", 0),
                            traktId = json.optInt("traktId", 0),
                            posterUrl = json.optString("posterUrl").takeIf { it.isNotBlank() },
                            releaseYear = json.optInt("releaseYear", 0),
                            genres = json.optString("genresCsv").split(",").filter { it.isNotBlank() },
                            contentRating = json.optString("contentRating"),
                            imdbRating = json.optDouble("ratingScore", 0.0),
                            vodApps = json.optString("vodSourcesCsv").split(",").filter { it.isNotBlank() }
                        )
                        firestoreRepo.addTitleToWatchlist(
                            watchlistId = json.getString("watchlistId"),
                            profileId = json.getString("profileId"),
                            title = title
                        ).isSuccess
                    }
                    OP_SET_WATCHED -> {
                        val title = VodTitle(
                            mediaKey = json.getString("mediaKey"),
                            title = json.getString("title"),
                            mediaType = MediaType.fromRaw(json.getString("mediaType")),
                            tmdbId = json.optInt("tmdbId", 0),
                            traktId = json.optInt("traktId", 0),
                            posterUrl = json.optString("posterUrl").takeIf { it.isNotBlank() },
                            releaseYear = json.optInt("releaseYear", 0),
                            genres = json.optString("genresCsv").split(",").filter { it.isNotBlank() },
                            runtimeMinutes = json.optInt("runtimeMinutes", 0)
                        )
                        val rating = json.optInt("userRating", -1).takeIf { it in 0..10 }
                        firestoreRepo.upsertWatchedRecord(
                            profileId = json.getString("profileId"),
                            title = title,
                            watchedCompleted = json.optBoolean("watchedCompleted", false),
                            progressPercent = json.optInt("progressPercent", 0),
                            userRating = rating,
                            lastSeason = json.optInt("lastSeason", 0),
                            lastEpisode = json.optInt("lastEpisode", 0)
                        ).isSuccess
                    }
                    OP_TOGGLE_EPISODE -> {
                        firestoreRepo.setEpisodeWatched(
                            profileId = json.getString("profileId"),
                            showMediaKey = json.getString("showMediaKey"),
                            tmdbShowId = json.optInt("tmdbShowId", 0),
                            seasonNumber = json.optInt("seasonNumber", 1),
                            episodeNumber = json.optInt("episodeNumber", 1),
                            episodeTitle = json.optString("episodeTitle"),
                            watched = json.optBoolean("watched", false)
                        ).isSuccess
                    }
                    else -> true
                }
                if (ok) {
                    dao.deleteSyncOp(op.id)
                    syncedCount++
                } else {
                    dao.incrementRetry(op.id)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed replaying sync op ${op.id}: ${e.message}")
                dao.incrementRetry(op.id)
            }
        }
        return syncedCount
    }

    // --- DEEP LINK LAUNCHING INTO VSEEBOX VOD APPS ---

    suspend fun enrichForVodLaunch(item: VodTitle): VodTitle {
        val cached = dao.getCachedMedia(item.mediaKey)?.toVodTitle()
        var enriched = if (cached != null) {
            item.copy(
                tmdbId = if (item.tmdbId > 0) item.tmdbId else cached.tmdbId,
                traktId = if (item.traktId > 0) item.traktId else cached.traktId,
                imdbId = item.imdbId.ifBlank { cached.imdbId },
                slug = item.slug.ifBlank { cached.slug },
                releaseYear = if (item.releaseYear > 0) item.releaseYear else cached.releaseYear,
                vodApps = item.vodApps.ifEmpty { cached.vodApps },
                episodeVodApps = item.episodeVodApps.ifEmpty { cached.episodeVodApps },
                deepLinkUrl = item.deepLinkUrl ?: cached.deepLinkUrl,
                watchOnVseeBoxUrl = item.watchOnVseeBoxUrl ?: cached.watchOnVseeBoxUrl,
                heatVodLink = item.heatVodLink ?: cached.heatVodLink,
                vodUltraLink = item.vodUltraLink ?: cached.vodUltraLink,
                vseeContentId = item.vseeContentId.ifBlank { cached.vseeContentId }
            )
        } else item

        val seedCid = enriched.vseeContentId.ifBlank { enriched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
        val needsVerification = enriched.verifiedVodApps.isEmpty() ||
            (enriched.mediaType == MediaType.SHOW && (enriched.episodeVodApps.isEmpty() || (seedCid.isNotBlank() && !emberSeasonsCache.containsKey(seedCid)))) ||
            enriched.vseeContentId.isBlank()

        if (needsVerification && isOnlineNow() && enriched.title.isNotBlank()) {
            try {
                var matchedFromCatalog = false
                val detailed = if (seedCid.isNotBlank()) {
                    vseeBoxApi.fetchEmberTitleDetail(enriched.mediaType, seedCid)?.also { matchedFromCatalog = true }
                } else {
                    null
                } ?: if (enriched.slug.isNotBlank()) {
                    vseeBoxApi.fetchTitleDetailByApiUrl("${if (enriched.mediaType == MediaType.SHOW) "show" else "movie"}/${enriched.slug}")
                        ?.also { matchedFromCatalog = true }
                } else {
                    val searchRes = vseeBoxApi.searchTitles(
                        SearchFilter(query = enriched.title, mediaType = enriched.mediaType),
                        page = 1
                    )
                    if (searchRes is ApiResult.Success) {
                        matchedFromCatalog = true
                        val matched = searchRes.data.firstOrNull {
                            it.mediaType == enriched.mediaType && (
                                (enriched.tmdbId > 0 && it.tmdbId == enriched.tmdbId) ||
                                    (it.title.equals(enriched.title, ignoreCase = true) &&
                                        (enriched.releaseYear == 0 || it.releaseYear == 0 || kotlin.math.abs(it.releaseYear - enriched.releaseYear) <= 1))
                                )
                        }
                        val matchedCid = matched?.vseeContentId?.ifBlank { matched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }.orEmpty()
                        (if (matched != null && matchedCid.isNotBlank()) {
                            vseeBoxApi.fetchEmberTitleDetail(matched.mediaType, matchedCid)
                        } else null) ?: if (matched != null && matched.slug.isNotBlank()) {
                            vseeBoxApi.fetchTitleDetailByApiUrl("${if (matched.mediaType == MediaType.SHOW) "show" else "movie"}/${matched.slug}")
                                ?: matched
                        } else matched
                    } else null
                }

                if (detailed != null) {
                    enriched = enriched.copy(
                        tmdbId = if (enriched.tmdbId > 0) enriched.tmdbId else detailed.tmdbId,
                        imdbId = enriched.imdbId.ifBlank { detailed.imdbId },
                        slug = enriched.slug.ifBlank { detailed.slug },
                        vodApps = detailed.verifiedVodApps,
                        episodeVodApps = detailed.episodeVodApps.ifEmpty { enriched.episodeVodApps },
                        deepLinkUrl = detailed.deepLinkUrl ?: enriched.deepLinkUrl,
                        watchOnVseeBoxUrl = detailed.watchOnVseeBoxUrl ?: enriched.watchOnVseeBoxUrl,
                        heatVodLink = detailed.heatVodLink ?: enriched.heatVodLink,
                        vodUltraLink = detailed.vodUltraLink ?: enriched.vodUltraLink,
                        vseeContentId = detailed.vseeContentId.ifBlank { enriched.vseeContentId }
                    )
                } else if (matchedFromCatalog) {
                    enriched = enriched.copy(
                        vodApps = emptyList(),
                        episodeVodApps = emptyMap(),
                        heatVodLink = null,
                        vodUltraLink = null
                    )
                }

                val resolvedCid = enriched.vseeContentId.ifBlank { enriched.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
                if (enriched.mediaType == MediaType.SHOW && resolvedCid.isNotBlank()) {
                    val emberSeasons = emberSeasonsCache[resolvedCid]
                        ?: vseeBoxApi.fetchEmberEpisodes(resolvedCid).also { if (it.isNotEmpty()) emberSeasonsCache[resolvedCid] = it }
                    if (emberSeasons.isNotEmpty()) {
                        val epMap = buildEpisodeAvailabilityMap(emberSeasons, enriched.verifiedVodApps)
                        val unionApps = (enriched.verifiedVodApps + epMap.values.flatten()).distinct()
                        enriched = enriched.copy(
                            vodApps = VodAvailabilityHelper.normalizeApps(unionApps),
                            episodeVodApps = epMap.ifEmpty { enriched.episodeVodApps }
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "VOD availability enrichment skipped: ${e.message}")
            }
        }
        return enriched
    }

    fun buildWatchOnVseeBoxHandoffUrl(
        item: VodTitle,
        target: VodAppTarget = VodAppTarget.HEAT_VOD,
        season: Int? = null,
        episode: Int? = null,
        autoPlay: Boolean = false
    ): String {
        val cleanTitle = item.title.trim()
        val encodedTitle = Uri.encode(cleanTitle)
        val baseUrl = listOfNotNull(
            item.watchOnVseeBoxUrl,
            item.deepLinkUrl?.takeIf { it.startsWith("https://watchonvseebox.com", ignoreCase = true) }
        ).firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }
            ?: "https://watchonvseebox.com/?q=$encodedTitle"

        return try {
            val uriBuilder = Uri.parse(baseUrl).buildUpon()
            val existingParams = Uri.parse(baseUrl).queryParameterNames
            if (target != VodAppTarget.ASK && "app" !in existingParams) {
                uriBuilder.appendQueryParameter(
                    "app",
                    if (target == VodAppTarget.VOD_ULTRA) "vod_ultra" else "heat_vod"
                )
            }
            if (item.mediaType == MediaType.SHOW && season != null && season > 0 && "season" !in existingParams) {
                uriBuilder.appendQueryParameter("season", season.toString())
            }
            if (item.mediaType == MediaType.SHOW && episode != null && episode > 0 && "episode" !in existingParams) {
                uriBuilder.appendQueryParameter("episode", episode.toString())
            }
            if (autoPlay && "autoplay" !in existingParams) {
                uriBuilder.appendQueryParameter("autoplay", "1")
            }
            uriBuilder.build().toString()
        } catch (_: Exception) {
            baseUrl
        }
    }

    private fun getAnyLaunchIntent(pkg: String): Intent? {
        val pm = context.packageManager
        return pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
    }

    fun resolveAvailableVodTarget(
        preferredTarget: VodAppTarget,
        item: VodTitle,
        season: Int? = null,
        episode: Int? = null,
        episodeAirDate: String? = null
    ): VodAppTarget? {
        val available = item.availableVodTargets(season, episode, episodeAirDate)
        if (available.isEmpty()) return null

        val hasHeat = getAnyLaunchIntent(VodAppTarget.HEAT_VOD.packageName) != null
        val hasUltra = getAnyLaunchIntent(VodAppTarget.VOD_ULTRA.packageName) != null

        return when {
            preferredTarget == VodAppTarget.HEAT_VOD && VodAppTarget.HEAT_VOD in available && (hasHeat || !hasUltra || VodAppTarget.VOD_ULTRA !in available) -> VodAppTarget.HEAT_VOD
            preferredTarget == VodAppTarget.VOD_ULTRA && VodAppTarget.VOD_ULTRA in available && (hasUltra || !hasHeat || VodAppTarget.HEAT_VOD !in available) -> VodAppTarget.VOD_ULTRA
            VodAppTarget.HEAT_VOD in available && hasHeat -> VodAppTarget.HEAT_VOD
            VodAppTarget.VOD_ULTRA in available && hasUltra -> VodAppTarget.VOD_ULTRA
            else -> available.first()
        }
    }

    fun resolveProperVodTarget(
        preferredTarget: VodAppTarget,
        item: VodTitle,
        season: Int? = null,
        episode: Int? = null,
        episodeAirDate: String? = null
    ): VodAppTarget = resolveAvailableVodTarget(preferredTarget, item, season, episode, episodeAirDate)
        ?: preferredTarget.takeIf { it != VodAppTarget.ASK }
        ?: VodAppTarget.HEAT_VOD

    private fun applyVodMetadataExtras(
        intent: Intent,
        item: VodTitle,
        cleanTitle: String,
        season: Int?,
        episode: Int?,
        autoPlay: Boolean = false
    ) {
        val isShow = item.mediaType == MediaType.SHOW
        val epQuery = if (isShow && season != null && episode != null) {
            "$cleanTitle S%02dE%02d".format(season, episode)
        } else {
            cleanTitle
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent.putExtra(SearchManager.QUERY, cleanTitle)
        intent.putExtra(Intent.EXTRA_TEXT, epQuery)
        intent.putExtra("query", cleanTitle)
        intent.putExtra("keyword", cleanTitle)
        intent.putExtra("search", cleanTitle)
        intent.putExtra("title", cleanTitle)
        intent.putExtra("name", cleanTitle)
        intent.putExtra("media_title", cleanTitle)
        intent.putExtra("type", if (isShow) "tv" else "movie")
        intent.putExtra("media_type", if (isShow) "tv" else "movie")
        intent.putExtra("is_tv", isShow)
        intent.putExtra("autoplay", autoPlay)
        intent.putExtra("auto_play", autoPlay)
        if (item.releaseYear > 0) intent.putExtra("year", item.releaseYear)
        if (item.vseeContentId.isNotBlank()) {
            intent.putExtra("id", item.vseeContentId)
            intent.putExtra("vod_id", item.vseeContentId)
            intent.putExtra("content_id", item.vseeContentId)
            item.vseeContentId.toIntOrNull()?.let { numId ->
                intent.putExtra("video_id", numId)
                intent.putExtra("movie_id", numId)
            }
        } else if (item.tmdbId > 0) {
            intent.putExtra("id", item.tmdbId.toString())
            intent.putExtra("vod_id", item.tmdbId)
        }
        if (item.tmdbId > 0) {
            intent.putExtra("tmdb_id", item.tmdbId)
            intent.putExtra("tmdbId", item.tmdbId)
        }
        if (item.imdbId.isNotBlank()) {
            intent.putExtra("imdb_id", item.imdbId)
            intent.putExtra("imdbId", item.imdbId)
        }
        if (season != null) {
            intent.putExtra("season", season)
            intent.putExtra("season_number", season)
        }
        if (episode != null) {
            intent.putExtra("episode", episode)
            intent.putExtra("episode_number", episode)
        }
    }

    private fun tryStartResolvedIntent(intent: Intent): Boolean {
        val pm = context.packageManager
        if (pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) == null &&
            pm.resolveActivity(intent, 0) == null
        ) {
            return false
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Intent start failed (${intent.action} / ${intent.data}): ${e.message}")
            false
        }
    }

    fun launchVodApp(
        target: VodAppTarget,
        item: VodTitle,
        season: Int? = null,
        episode: Int? = null,
        episodeTitle: String? = null,
        episodeAirDate: String? = null,
        launchMode: VodLaunchMode = VodLaunchMode.BUILT_IN_AUTOPILOT,
        autoPlay: Boolean = false,
        seasonEpisodes: List<EpisodeSummary> = emptyList()
    ): VodLaunchResult {
        val cleanTitle = item.title.trim()
        val epSuffix = if (season != null && episode != null) " (S%02dE%02d)".format(season, episode) else ""

        // Strict availability gating: Heat VOD and VOD Ultra can ONLY be launched when verified available
        val resolvedTarget: VodAppTarget = when (target) {
            VodAppTarget.HEAT_VOD -> {
                if (!item.isAvailableOn(VodAppTarget.HEAT_VOD, season, episode, episodeAirDate)) {
                    return VodLaunchResult(
                        launched = false,
                        message = "'$cleanTitle'$epSuffix is not available on Heat VOD."
                    )
                }
                VodAppTarget.HEAT_VOD
            }
            VodAppTarget.VOD_ULTRA -> {
                if (!item.isAvailableOn(VodAppTarget.VOD_ULTRA, season, episode, episodeAirDate)) {
                    return VodLaunchResult(
                        launched = false,
                        message = "'$cleanTitle'$epSuffix is not available on VOD Ultra."
                    )
                }
                VodAppTarget.VOD_ULTRA
            }
            VodAppTarget.ASK -> {
                resolveAvailableVodTarget(VodAppTarget.ASK, item, season, episode, episodeAirDate)
                    ?: return VodLaunchResult(
                        launched = false,
                        message = "'$cleanTitle'$epSuffix is not currently available on Heat VOD or VOD Ultra."
                    )
            }
        }

        if (cleanTitle.isNotEmpty()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("vSeeTrakrTitle", cleanTitle))
        }

        // 0A. Ember Heat VOD Direct Trampoline (PlayActivity / DetailActivity with Splash sign-in wait)
        if (resolvedTarget == VodAppTarget.HEAT_VOD && launchMode != VodLaunchMode.WATCH_ON_VSEEBOX) {
            if (!HeatVodLauncher.isInstalled(context, HeatVodLauncher.HEAT_VOD)) {
                return VodLaunchResult(
                    launched = false,
                    message = "Heat VOD is not installed on this device. Use Play on TV to launch on your vSeeBox."
                )
            }
            val contentId = item.vseeContentId.ifBlank { item.tmdbId.takeIf { it > 0 }?.toString().orEmpty() }
            if (contentId.isNotBlank()) {
                val epPayload = if (item.mediaType == MediaType.SHOW && season != null && episode != null) {
                    buildEpisodeLaunchPayload(contentId, season, episode, seasonEpisodes)
                } else null
                val launched = HeatVodLauncher.openInHeatVod(
                    context = context,
                    contentId = contentId,
                    title = cleanTitle,
                    isShow = item.mediaType == MediaType.SHOW,
                    year = item.releaseYear,
                    autoPlay = autoPlay,
                    episode = epPayload
                )
                if (launched) {
                    val modeHint = when {
                        autoPlay && (item.mediaType == MediaType.MOVIE || epPayload != null) -> "auto-playing"
                        else -> "opening title page"
                    }
                    return VodLaunchResult(
                        launched = true,
                        message = "Heat VOD: $modeHint '$cleanTitle'$epSuffix…"
                    )
                }
            }
            if (HeatVodLauncher.searchInHeatVod(context, cleanTitle)) {
                return VodLaunchResult(true, "Opened Heat VOD search for '$cleanTitle'")
            }
        }

        // 0B. Ember VOD Ultra Accessibility Autopilot (fresh task start -> verified view IDs)
        if (resolvedTarget == VodAppTarget.VOD_ULTRA && launchMode == VodLaunchMode.BUILT_IN_AUTOPILOT) {
            if (!HeatVodLauncher.isInstalled(context, HeatVodLauncher.VOD_ULTRA)) {
                return VodLaunchResult(
                    launched = false,
                    message = "VOD Ultra is not installed on this device. Use Play on TV to launch on your vSeeBox."
                )
            }
            AutopilotController.startJob(
                target = resolvedTarget,
                item = item,
                season = season,
                episode = episode,
                episodeTitle = episodeTitle,
                autoPlay = autoPlay
            )
            return if (HeatVodLauncher.openVodUltra(context, fresh = true)) {
                val modeHint = if (autoPlay) "auto-play ON" else "detail view"
                VodLaunchResult(
                    launched = true,
                    message = "Autopilot navigating VOD Ultra to '$cleanTitle'$epSuffix ($modeHint) — press Back to cancel"
                )
            } else {
                AutopilotController.cancelJob("Could not launch VOD Ultra")
                VodLaunchResult(false, "Unable to open VOD Ultra.")
            }
        }

        // 0C. Optional Watch on vSeeBox Web handoff (only if explicitly selected in Settings)
        if (launchMode == VodLaunchMode.WATCH_ON_VSEEBOX) {
            val handoffUrl = buildWatchOnVseeBoxHandoffUrl(
                item = item,
                target = resolvedTarget,
                season = season,
                episode = episode,
                autoPlay = autoPlay
            )
            val handoffIntent = Intent(Intent.ACTION_VIEW, Uri.parse(handoffUrl)).apply {
                applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
                putExtra("target_app", resolvedTarget.key)
            }
            if (tryStartResolvedIntent(handoffIntent)) {
                val modeHint = if (autoPlay) "auto-play requested" else "detail view"
                return VodLaunchResult(
                    launched = true,
                    message = "Handed off '$cleanTitle'$epSuffix to Watch on vSeeBox ($modeHint)"
                )
            }
        }

        val pkg = resolvedTarget.packageName
        val label = resolvedTarget.displayName
        val pm = context.packageManager
        val encodedTitle = Uri.encode(cleanTitle)
        val isShow = item.mediaType == MediaType.SHOW
        val typeSeg = if (isShow) "tv" else "movie"
        val altTypeSeg = if (isShow) "series" else "movie"
        val schemes = if (resolvedTarget == VodAppTarget.VOD_ULTRA) {
            listOf("vodultra", "vsee", "vseebox", "vod")
        } else {
            listOf("heatvod", "heat", "vsee", "vseebox", "vod")
        }

        // 1. Try explicit deep links (server-provided target link, intent:// URI, custom scheme item/episode/search links)
        val candidateUris = buildList {
            val targetLink = if (resolvedTarget == VodAppTarget.VOD_ULTRA) item.vodUltraLink else item.heatVodLink
            val altLink = if (resolvedTarget == VodAppTarget.VOD_ULTRA) item.heatVodLink else item.vodUltraLink
            listOfNotNull(targetLink, item.deepLinkUrl, altLink)
                .filter { it.isNotBlank() && !it.startsWith("http://") && !it.startsWith("https://") }
                .forEach { add(it) }

            for (scheme in schemes) {
                if (item.vseeContentId.isNotBlank()) {
                    val cid = Uri.encode(item.vseeContentId)
                    if (isShow && season != null && episode != null) {
                        add("$scheme://$typeSeg/$cid/$season/$episode")
                        add("$scheme://play?id=$cid&type=$typeSeg&season=$season&episode=$episode&title=$encodedTitle")
                        add("$scheme://detail?id=$cid&type=$typeSeg&season=$season&episode=$episode")
                    } else {
                        add("$scheme://$typeSeg/$cid")
                        add("$scheme://play?id=$cid&type=$typeSeg&title=$encodedTitle")
                        add("$scheme://detail?id=$cid&type=$typeSeg")
                    }
                }
                if (item.tmdbId > 0) {
                    if (isShow && season != null && episode != null) {
                        add("$scheme://$typeSeg/${item.tmdbId}/$season/$episode")
                        add("$scheme://$altTypeSeg/${item.tmdbId}/season/$season/episode/$episode")
                        add("$scheme://episode?tmdb=${item.tmdbId}&season=$season&episode=$episode&q=$encodedTitle")
                        add("$scheme://play?tmdb_id=${item.tmdbId}&type=$typeSeg&season=$season&episode=$episode&title=$encodedTitle")
                    } else {
                        add("$scheme://$typeSeg/${item.tmdbId}")
                        add("$scheme://$altTypeSeg/${item.tmdbId}")
                        add("$scheme://detail?tmdb_id=${item.tmdbId}&type=$typeSeg&title=$encodedTitle")
                        add("$scheme://play?tmdb_id=${item.tmdbId}&type=$typeSeg&title=$encodedTitle")
                    }
                }
                if (item.imdbId.isNotBlank()) {
                    val imdb = Uri.encode(item.imdbId)
                    if (isShow && season != null && episode != null) {
                        add("$scheme://imdb/$imdb/$season/$episode")
                        add("$scheme://play?imdb_id=$imdb&season=$season&episode=$episode")
                    } else {
                        add("$scheme://imdb/$imdb")
                        add("$scheme://play?imdb_id=$imdb")
                    }
                }
                if (cleanTitle.isNotEmpty()) {
                    add("$scheme://search?q=$encodedTitle")
                    add("$scheme://search?keyword=$encodedTitle")
                }
            }
        }.distinct()

        for (uriStr in candidateUris) {
            val baseIntent = try {
                if (uriStr.startsWith("intent://")) {
                    Intent.parseUri(uriStr, Intent.URI_INTENT_SCHEME)
                } else {
                    Intent(Intent.ACTION_VIEW, Uri.parse(uriStr))
                }
            } catch (_: Exception) {
                continue
            }
            applyVodMetadataExtras(baseIntent, item, cleanTitle, season, episode, autoPlay)

            val pkgScoped = Intent(baseIntent).apply { setPackage(pkg) }
            if (tryStartResolvedIntent(pkgScoped)) {
                return VodLaunchResult(true, "Opened '$cleanTitle'$epSuffix directly in $label")
            }
            if (tryStartResolvedIntent(baseIntent)) {
                return VodLaunchResult(true, "Opened '$cleanTitle'$epSuffix directly in $label")
            }
        }

        // 2. Try Android TV MEDIA_PLAY_FROM_SEARCH with explicit EXTRA_MEDIA_FOCUS for movie/episode
        if (cleanTitle.isNotEmpty()) {
            val mediaFocus = when {
                isShow && season != null && episode != null -> "vnd.android.cursor.item/episode"
                !isShow -> "vnd.android.cursor.item/movie"
                else -> "vnd.android.cursor.item/video"
            }
            val mediaSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(pkg)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, mediaFocus)
                putExtra(MediaStore.EXTRA_MEDIA_TITLE, cleanTitle)
                applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
            }
            if (tryStartResolvedIntent(mediaSearchIntent)) {
                return VodLaunchResult(true, "Launched '$cleanTitle'$epSuffix in $label")
            }
        }

        // 3. Try direct ACTION_SEARCH / GMS SEARCH_ACTION targeted to the VOD app
        if (cleanTitle.isNotEmpty()) {
            val searchActions = listOf(
                Intent.ACTION_SEARCH,
                "com.google.android.gms.actions.SEARCH_ACTION"
            )
            for (action in searchActions) {
                val searchIntent = Intent(action).apply {
                    setPackage(pkg)
                    applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
                }
                if (tryStartResolvedIntent(searchIntent)) {
                    return VodLaunchResult(true, "Opened '$cleanTitle'$epSuffix search in $label")
                }
            }
        }

        // 4. Try App Link HTTPS URL scoped directly to the VOD app package
        val httpTargetLink = listOfNotNull(
            if (resolvedTarget == VodAppTarget.VOD_ULTRA) item.vodUltraLink else item.heatVodLink,
            item.deepLinkUrl
        ).firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
        if (httpTargetLink != null) {
            val appLinkIntent = Intent(Intent.ACTION_VIEW, Uri.parse(httpTargetLink)).apply {
                setPackage(pkg)
                applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
            }
            if (tryStartResolvedIntent(appLinkIntent)) {
                return VodLaunchResult(true, "Opened '$cleanTitle'$epSuffix directly in $label")
            }
        }

        // 5. Inspect exported Detail/Play/Search activities in the installed VOD app package
        try {
            @Suppress("DEPRECATION")
            val pkgInfo = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
            val exportedActivities = pkgInfo.activities.orEmpty().filter { it.exported }
            val hasId = item.vseeContentId.isNotBlank() || item.tmdbId > 0 || item.imdbId.isNotBlank()
            val detailKeywords = listOf("detail", "play", "player", "episode", "movie", "series", "video", "vodinfo")
            val searchKeywords = listOf("search", "find", "query")

            val preferredActivity = (if (hasId) {
                exportedActivities.firstOrNull { act ->
                    val n = act.name.lowercase()
                    detailKeywords.any { kw -> n.contains(kw) }
                }
            } else null) ?: exportedActivities.firstOrNull { act ->
                val n = act.name.lowercase()
                searchKeywords.any { kw -> n.contains(kw) }
            }

            if (preferredActivity != null) {
                val componentIntent = Intent(Intent.ACTION_VIEW).apply {
                    component = ComponentName(pkg, preferredActivity.name)
                    applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
                }
                context.startActivity(componentIntent)
                return VodLaunchResult(true, "Opened '$cleanTitle'$epSuffix directly in $label")
            }
        } catch (e: Exception) {
            Log.d(TAG, "Direct activity inspection skipped for $pkg: ${e.message}")
        }

        // 6. Standard Leanback/Launcher fallback with rich title/ID/episode extras + clipboard
        val launchIntent = getAnyLaunchIntent(pkg)
        if (launchIntent != null) {
            applyVodMetadataExtras(launchIntent, item, cleanTitle, season, episode, autoPlay)
            return try {
                context.startActivity(launchIntent)
                VodLaunchResult(true, "Opened $label for '$cleanTitle'$epSuffix (title copied to clipboard)")
            } catch (e: Exception) {
                VodLaunchResult(false, "Unable to open $label: ${e.localizedMessage}")
            }
        }

        // 7. Only open Watch on vSeeBox web fallback if user explicitly selected Watch on vSeeBox mode
        if (launchMode == VodLaunchMode.WATCH_ON_VSEEBOX) {
            val fallbackUrl = buildWatchOnVseeBoxHandoffUrl(
                item = item,
                target = resolvedTarget,
                season = season,
                episode = episode,
                autoPlay = autoPlay
            )
            return try {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                    applyVodMetadataExtras(this, item, cleanTitle, season, episode, autoPlay)
                }
                context.startActivity(browserIntent)
                VodLaunchResult(true, "$label not installed here; opened Watch on vSeeBox for '$cleanTitle'$epSuffix")
            } catch (_: Exception) {
                VodLaunchResult(false, "$label ($pkg) not installed. Copied '$cleanTitle' to clipboard.")
            }
        }

        return VodLaunchResult(
            launched = false,
            message = "$label is not installed on this device. Use Play on TV to launch on your vSeeBox."
        )
    }
}
