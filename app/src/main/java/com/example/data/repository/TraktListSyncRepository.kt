package com.example.data.repository

import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistDao
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.TmdbPosterCacheDao
import com.example.data.local.TmdbPosterCacheEntity
import com.example.data.remote.TraktCustomList
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktMediaItem
import com.example.ember.EmberCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class TraktSyncSummary(
    val listsSynced: Int = 0,
    val itemsSynced: Int = 0,
    val isVipAccount: Boolean = false,
    val message: String = ""
)

/**
 * Two-way sync bridge across Room (`SyncedWatchlistDao`, `WatchProgressRepository`),
 * Cloud Firestore (`FirestoreSyncRepository`), and Trakt.tv personal/VIP lists & watchlists.
 *
 * Conflict policy: Latest `updatedAtMs` wins across Room, Firestore, and Trakt.
 */
class TraktListSyncRepository(
    private val watchlistDao: SyncedWatchlistDao,
    private val watchProgressRepo: WatchProgressRepository,
    private val traktHub: TraktHubManager,
    private val firestoreRepo: FirestoreSyncRepository? = null,
    private val posterCacheDao: TmdbPosterCacheDao? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val pullMutex = Mutex()
    @Volatile
    private var lastPullCompletedMs: Long = 0L
    @Volatile
    private var lastPullSummary: TraktSyncSummary? = null

    companion object {
        const val TRAKT_WATCHLIST_ID = "trakt_watchlist"
        const val DEFAULT_PULL_TTL_MS = 45_000L

        fun serializeItems(items: List<SyncedWatchlistItemEntity>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("mediaKey", item.mediaKey)
                        put("mediaType", item.mediaType)
                        put("title", item.title)
                        put("year", item.year)
                        put("tmdbId", item.tmdbId)
                        put("traktId", item.traktId)
                        put("imdbId", item.imdbId)
                        if (!item.posterUrl.isNullOrBlank()) put("posterUrl", item.posterUrl)
                        if (!item.backdropUrl.isNullOrBlank()) put("backdropUrl", item.backdropUrl)
                        put("rating", item.rating)
                        put("position", item.position)
                        put("addedAtMs", item.addedAtMs)
                        put("isCam", item.isCam)
                    }
                )
            }
            return arr.toString()
        }

        fun deserializeItems(watchlistId: String, itemsJson: String): List<SyncedWatchlistItemEntity> {
            val arr = runCatching { JSONArray(itemsJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val mediaKey = obj.optString("mediaKey").trim()
                    val title = obj.optString("title").trim()
                    if (mediaKey.isBlank() || title.isBlank()) continue
                    val isCam = CamVideoDetector.isCam(
                        title = title,
                        explicitCamFlag = obj.optBoolean("isCam", false)
                    )
                    add(
                        SyncedWatchlistItemEntity(
                            entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, mediaKey),
                            watchlistId = watchlistId,
                            mediaKey = mediaKey,
                            mediaType = obj.optString("mediaType", "movie").ifBlank { "movie" },
                            title = title,
                            year = obj.optInt("year", 0),
                            tmdbId = obj.optInt("tmdbId", 0),
                            traktId = obj.optInt("traktId", 0),
                            imdbId = obj.optString("imdbId"),
                            posterUrl = EmberCard.resolvePosterUrl(obj.optString("posterUrl"), width = 342),
                            backdropUrl = obj.optString("backdropUrl").takeIf { it.isNotBlank() },
                            rating = obj.optDouble("rating", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            position = obj.optInt("position", i),
                            addedAtMs = obj.optLong("addedAtMs", 0L),
                            isCam = isCam
                        )
                    )
                }
            }
        }

        /**
         * Unified repository CAM filter for synced watchlist items.
         */
        fun filterWatchlistItems(
            items: List<SyncedWatchlistItemEntity>,
            hideCamVideos: Boolean = com.example.data.local.UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
        ): List<SyncedWatchlistItemEntity> = CamVideoDetector.filterItems(items, hideCamVideos) { item ->
            CamVideoDetector.isCam(title = item.title, explicitCamFlag = item.isCam)
        }

        fun serializeEpisodesProgress(episodes: List<EpisodeWatchProgressEntity>): String {
            val arr = JSONArray()
            episodes.forEach { ep ->
                arr.put(
                    JSONObject().apply {
                        put("s", ep.seasonNumber)
                        put("e", ep.episodeNumber)
                        put("w", ep.isWatched)
                        put("p", ep.progress.toDouble())
                        if (ep.lastWatchedAtMs != null) put("lw", ep.lastWatchedAtMs)
                        put("u", ep.updatedAtMs)
                        if (!ep.airDate.isNullOrBlank()) put("ad", ep.airDate)
                    }
                )
            }
            return arr.toString()
        }

        fun deserializeEpisodesProgress(
            showMediaKey: String,
            showTmdbId: Int,
            showImdbId: String,
            episodesJson: String
        ): List<EpisodeWatchProgressEntity> {
            val arr = runCatching { JSONArray(episodesJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val s = obj.optInt("s", -1)
                    val e = obj.optInt("e", -1)
                    if (s < 0 || e <= 0) continue
                    val watched = obj.optBoolean("w", false)
                    val progress = obj.optDouble("p", if (watched) 1.0 else 0.0).toFloat().coerceIn(0f, 1f)
                    val lw = if (obj.has("lw")) obj.optLong("lw", 0L).takeIf { it > 0L } else null
                    val updated = obj.optLong("u", 0L)
                    val airDate = obj.optString("ad").takeIf { it.isNotBlank() }
                    add(
                        EpisodeWatchProgressEntity(
                            episodeKey = EpisodeWatchProgressEntity.buildKey(showMediaKey, s, e),
                            showMediaKey = showMediaKey,
                            showTmdbId = showTmdbId,
                            showImdbId = showImdbId,
                            seasonNumber = s,
                            episodeNumber = e,
                            airDate = airDate,
                            isAvailable = true,
                            progress = progress,
                            isWatched = watched,
                            lastWatchedAtMs = lw,
                            updatedAtMs = updated
                        )
                    )
                }
            }
        }
    }

    /**
     * Pulls all Trakt personal & VIP lists plus Trakt Watchlist into Room + Firestore.
     * Single-flight guarded via [pullMutex] and TTL-throttled so concurrent callers never
     * duplicate network pulls; empty or failed pulls never wipe existing Room/Firestore items.
     */
    suspend fun pullTraktListsIntoLocalAndCloud(
        force: Boolean = false,
        ttlMs: Long = DEFAULT_PULL_TTL_MS
    ): TraktSyncSummary = withContext(Dispatchers.IO) {
        if (!traktHub.isTraktActive()) {
            return@withContext TraktSyncSummary(message = "Optional Trakt sync is inactive")
        }
        val cachedBeforeLock = lastPullSummary
        if (!force && cachedBeforeLock != null && (nowProvider() - lastPullCompletedMs) < ttlMs) {
            return@withContext cachedBeforeLock
        }
        if (!pullMutex.tryLock()) {
            // Another pull is already in flight — wait for it to finish and return its summary
            return@withContext pullMutex.withLock {
                lastPullSummary ?: TraktSyncSummary(message = "Trakt list sync already completed")
            }
        }
        try {
            val cachedInLock = lastPullSummary
            if (!force && cachedInLock != null && (nowProvider() - lastPullCompletedMs) < ttlMs) {
                return@withContext cachedInLock
            }
            if (!traktHub.isTraktActive()) {
                return@withContext TraktSyncSummary(message = "Optional Trakt sync is inactive")
            }
            val profile = traktHub.fetchUserProfile()
            val isVip = profile?.isVip == true
            val watchlistItems = traktHub.fetchWatchlistMedia()
            val customLists = traktHub.fetchCustomListsWithItems()
            val now = nowProvider()

        var syncedLists = 0
        var syncedItems = 0

        if (watchlistItems.isNotEmpty()) {
            val existing = watchlistDao.getWatchlist(TRAKT_WATCHLIST_ID)
            val existingItemsByKey = watchlistDao.getWatchlistItems(TRAKT_WATCHLIST_ID)
                .associateBy { it.mediaKey }
            val entity = SyncedWatchlistEntity(
                watchlistId = TRAKT_WATCHLIST_ID,
                name = "Trakt Watchlist",
                description = "Synced two-way with Trakt.tv",
                source = SyncedWatchlistEntity.SOURCE_TRAKT,
                traktListId = "watchlist",
                traktSlug = "watchlist",
                isVipList = false,
                showOnHome = existing?.showOnHome ?: true,
                homeOrder = existing?.homeOrder ?: 0,
                itemCount = watchlistItems.size,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            val mappedItems = mapTraktItems(TRAKT_WATCHLIST_ID, watchlistItems, now, existingItemsByKey)
            watchlistDao.upsertWatchlist(entity)
            watchlistDao.clearWatchlistItems(TRAKT_WATCHLIST_ID)
            watchlistDao.upsertWatchlistItems(mappedItems)
            pushWatchlistToFirestoreIfSignedIn(entity, mappedItems)
            syncedLists++
            syncedItems += mappedItems.size
        }

        customLists.forEachIndexed { idx, list ->
            val watchlistId = "trakt_list_${list.slug.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)}"
            val existing = watchlistDao.getWatchlist(watchlistId)
            val existingItems = watchlistDao.getWatchlistItems(watchlistId)
            // Never allow an empty or transiently failed Trakt list pull to wipe non-empty local/Firestore items
            if (list.items.isEmpty() && existingItems.isNotEmpty()) {
                return@forEachIndexed
            }
            val existingItemsByKey = existingItems.associateBy { it.mediaKey }
            val entity = SyncedWatchlistEntity(
                watchlistId = watchlistId,
                name = list.name,
                description = if (isVip) "Trakt VIP List" else "Trakt Personal List",
                source = if (isVip) SyncedWatchlistEntity.SOURCE_TRAKT_VIP else SyncedWatchlistEntity.SOURCE_TRAKT,
                traktListId = list.id,
                traktSlug = list.slug,
                isVipList = isVip,
                showOnHome = existing?.showOnHome ?: (idx < 2),
                homeOrder = existing?.homeOrder ?: (idx + 1),
                itemCount = list.items.size,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            val mappedItems = mapTraktItems(watchlistId, list.items, now, existingItemsByKey)
            watchlistDao.upsertWatchlist(entity)
            if (mappedItems.isNotEmpty()) {
                watchlistDao.clearWatchlistItems(watchlistId)
                watchlistDao.upsertWatchlistItems(mappedItems)
            }
            pushWatchlistToFirestoreIfSignedIn(entity, mappedItems)
            syncedLists++
            syncedItems += mappedItems.size
        }

            val summary = TraktSyncSummary(
                listsSynced = syncedLists,
                itemsSynced = syncedItems,
                isVipAccount = isVip,
                message = if (syncedLists > 0) {
                    "Synced $syncedLists Trakt lists ($syncedItems titles)"
                } else {
                    "No Trakt lists found to sync"
                }
            )
            if (syncedLists > 0 || profile != null) {
                lastPullCompletedMs = nowProvider()
                lastPullSummary = summary
            }
            summary
        } finally {
            pullMutex.unlock()
        }
    }

    /**
     * Pushes a local watchlist item add or remove to Trakt (when linked to Trakt Watchlist or a
     * Trakt personal/VIP list) and mirrors the updated list to Firestore when signed in.
     */
    suspend fun pushWatchlistMutation(
        watchlistId: String,
        mediaType: String,
        tmdbId: Int,
        traktId: Int,
        added: Boolean
    ) = withContext(Dispatchers.IO) {
        val list = watchlistDao.getWatchlist(watchlistId) ?: return@withContext
        val isShow = mediaType.equals("show", true) || mediaType.equals("tv", true)
        if ((list.source == SyncedWatchlistEntity.SOURCE_TRAKT || list.source == SyncedWatchlistEntity.SOURCE_TRAKT_VIP) &&
            traktHub.isTraktActive()
        ) {
            if (watchlistId == TRAKT_WATCHLIST_ID || list.traktSlug == "watchlist") {
                if (added) traktHub.addToWatchlist(isShow, traktId, tmdbId)
                else traktHub.removeFromWatchlist(isShow, traktId, tmdbId)
            } else if (list.traktSlug.isNotBlank()) {
                if (added) traktHub.addToCustomList(list.traktSlug, isShow, traktId, tmdbId)
                else traktHub.removeFromCustomList(list.traktSlug, isShow, traktId, tmdbId)
            }
        }
        val items = watchlistDao.getWatchlistItems(watchlistId)
        pushWatchlistToFirestoreIfSignedIn(list.copy(itemCount = items.size, updatedAtMs = nowProvider()), items)
    }

    /**
     * Reconciles a cloud Firestore watchlist document into Room using latest-timestamp-wins.
     */
    suspend fun reconcileCloudWatchlist(doc: CloudWatchlistDoc): Boolean = withContext(Dispatchers.IO) {
        val local = watchlistDao.getWatchlist(doc.watchlistId)
        if (local != null && local.updatedAtMs >= doc.updatedAtMs) {
            return@withContext false
        }
        val items = deserializeItems(doc.watchlistId, doc.itemsJson)
        val entity = SyncedWatchlistEntity(
            watchlistId = doc.watchlistId,
            name = doc.name,
            description = doc.description,
            source = doc.source,
            traktListId = doc.traktListId,
            traktSlug = doc.traktSlug,
            isVipList = doc.isVipList,
            showOnHome = doc.showOnHome,
            homeOrder = doc.homeOrder,
            itemCount = if (items.isNotEmpty()) items.size else doc.itemCount,
            createdAtMs = local?.createdAtMs ?: doc.updatedAtMs,
            updatedAtMs = doc.updatedAtMs
        )
        watchlistDao.upsertWatchlist(entity)
        if (items.isNotEmpty()) {
            watchlistDao.clearWatchlistItems(doc.watchlistId)
            watchlistDao.upsertWatchlistItems(items)
        }
        true
    }

    /**
     * Reconciles a cloud Firestore progress document into Room using latest-timestamp-wins.
     */
    suspend fun reconcileCloudProgress(doc: CloudProgressDoc): Boolean = withContext(Dispatchers.IO) {
        if (doc.mediaType.equals("SHOW", true)) {
            val remoteEps = deserializeEpisodesProgress(
                showMediaKey = doc.mediaKey,
                showTmdbId = doc.tmdbId,
                showImdbId = doc.imdbId,
                episodesJson = doc.episodesJson
            )
            var changed = false
            remoteEps.forEach { ep ->
                if (watchProgressRepo.reconcileRemoteEpisodeProgress(ep)) {
                    changed = true
                }
            }
            changed
        } else {
            val remoteMovie = MovieWatchProgressEntity(
                mediaKey = doc.mediaKey,
                tmdbId = doc.tmdbId,
                traktId = doc.traktId,
                imdbId = doc.imdbId,
                title = doc.title,
                progress = doc.progress,
                isWatched = doc.isWatched,
                lastWatchedAtMs = doc.lastWatchedAtMs,
                updatedAtMs = doc.updatedAtMs
            )
            watchProgressRepo.reconcileRemoteMovieProgress(remoteMovie)
        }
    }

    suspend fun pushWatchlistToFirestoreIfSignedIn(
        entity: SyncedWatchlistEntity,
        items: List<SyncedWatchlistItemEntity>
    ) {
        val repo = firestoreRepo ?: return
        if (FirebaseRuntimeGuard.safeFirebaseAuth()?.currentUser == null) return
        val sourceListIds = com.example.data.local.UserPreferencesDataStore.decodeIdListJson(entity.sourceListIdsJson)
        val syncRecords = items.map { item ->
            val canonicalKey = CanonicalSyncEngine.canonicalKeyFor(
                mediaType = item.mediaType,
                tmdbId = item.tmdbId,
                title = item.title,
                year = item.year
            )
            WatchlistItemSyncRecord(
                itemKey = canonicalKey,
                canonicalKey = canonicalKey,
                tmdbId = item.tmdbId,
                imdbId = item.imdbId,
                mediaType = item.mediaType,
                title = item.title,
                year = item.year,
                addedAtMs = item.addedAtMs,
                updatedAtMs = item.updatedAtMs.takeIf { it > 0L } ?: item.addedAtMs,
                isRemoved = item.isRemoved
            )
        }
        coroutineScope {
            launch {
                repo.upsertCloudWatchlist(
                    CloudWatchlistDoc(
                        watchlistId = entity.watchlistId,
                        name = entity.name,
                        description = entity.description,
                        source = entity.source,
                        traktListId = entity.traktListId,
                        traktSlug = entity.traktSlug,
                        isVipList = entity.isVipList,
                        showOnHome = entity.showOnHome,
                        homeOrder = entity.homeOrder,
                        itemCount = items.count { !it.isRemoved },
                        itemsJson = serializeItems(items.filterNot { it.isRemoved }),
                        updatedAtMs = entity.updatedAtMs
                    )
                )
            }
            launch {
                repo.upsertProfileWatchlist(
                    profileId = entity.profileId,
                    listId = entity.watchlistId,
                    name = entity.name,
                    type = entity.source,
                    ownerEmail = entity.ownerEmail,
                    sourceListIds = sourceListIds,
                    isRailEnabled = entity.showOnHome,
                    isDeleted = entity.isDeleted,
                    updatedAtMs = entity.updatedAtMs
                )
            }
            if (syncRecords.isNotEmpty()) {
                launch {
                    repo.upsertProfileWatchlistItemsBatch(
                        profileId = entity.profileId,
                        listId = entity.watchlistId,
                        items = syncRecords
                    )
                }
            }
        }
    }

    private suspend fun mapTraktItems(
        watchlistId: String,
        items: List<TraktMediaItem>,
        nowMs: Long,
        existingByKey: Map<String, SyncedWatchlistItemEntity> = emptyMap()
    ): List<SyncedWatchlistItemEntity> = items.mapIndexed { idx, item ->
        val prefix = if (item.isShow) "tv" else "movie"
        val mediaType = if (item.isShow) "show" else "movie"
        val mediaKey = when {
            item.tmdbId > 0 -> "${prefix}_${item.tmdbId}"
            item.traktId > 0 -> "trakt_${prefix}_${item.traktId}"
            else -> "${prefix}_${item.title.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
        }
        val prev = existingByKey[mediaKey]
        val cachedEntry = when {
            item.tmdbId > 0 -> runCatching {
                posterCacheDao?.getByTmdbIdAndType(item.tmdbId, TmdbPosterCacheEntity.normalizeMediaType(mediaType))
            }.getOrNull()
            !item.imdbId.isNullOrBlank() -> runCatching {
                posterCacheDao?.getByImdbId(item.imdbId.trim())
            }.getOrNull()
            else -> null
        }
        val resolvedPoster = EmberCard.resolvePosterUrl(cachedEntry?.posterUrl ?: prev?.posterUrl, width = 342)
        val resolvedBackdrop = cachedEntry?.backdropUrl ?: prev?.backdropUrl
        SyncedWatchlistItemEntity(
            entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, mediaKey),
            watchlistId = watchlistId,
            mediaKey = mediaKey,
            mediaType = mediaType,
            title = item.title,
            year = item.year ?: 0,
            tmdbId = item.tmdbId,
            traktId = item.traktId,
            imdbId = item.imdbId.orEmpty(),
            posterUrl = resolvedPoster,
            backdropUrl = resolvedBackdrop,
            rating = prev?.rating ?: 0.0,
            position = idx,
            addedAtMs = prev?.addedAtMs ?: nowMs,
            isCam = CamVideoDetector.isCam(title = item.title, explicitCamFlag = item.isCam || (prev?.isCam == true))
        )
    }
}
