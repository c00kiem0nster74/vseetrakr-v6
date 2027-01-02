package com.example.data.repository

import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistDao
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.TmdbPosterCacheDao
import com.example.data.local.TmdbPosterCacheEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.remote.TraktCustomList
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktMediaItem
import com.example.diagnostics.DebugLogBuffer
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
            episodesJson: String,
            profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
            unwatchedAtMs: Long? = null
        ): List<EpisodeWatchProgressEntity> {
            val resolvedProfileId = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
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
                    val epUnwatched = if (obj.has("uw")) obj.optLong("uw", 0L).takeIf { it > 0L } else null
                    val updated = obj.optLong("u", 0L)
                    val airDate = obj.optString("ad").takeIf { it.isNotBlank() }
                    add(
                        EpisodeWatchProgressEntity(
                            episodeKey = EpisodeWatchProgressEntity.buildKey(showMediaKey, s, e),
                            profileId = resolvedProfileId,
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
                            unwatchedAtMs = if (!watched) (epUnwatched ?: unwatchedAtMs) else null,
                            updatedAtMs = updated
                        )
                    )
                }
            }
        }

        internal fun normalizeBaseMediaKey(
            rawKey: String,
            mediaType: String,
            tmdbId: Int,
            profileId: String
        ): String {
            val isShow = mediaType.equals("SHOW", ignoreCase = true) ||
                mediaType.equals("TV", ignoreCase = true) ||
                mediaType.equals("EPISODE", ignoreCase = true)
            val stripped = UserProfileEntity.unscopeKey(profileId, rawKey.trim())
                .substringAfter("::", UserProfileEntity.unscopeKey(profileId, rawKey.trim()))
                .trim()
            val normalized = when {
                stripped.startsWith("movie/", ignoreCase = true) -> "movie_${stripped.substringAfter("/")}"
                stripped.startsWith("show/", ignoreCase = true) -> "tv_${stripped.substringAfter("/")}"
                stripped.startsWith("tv/", ignoreCase = true) -> "tv_${stripped.substringAfter("/")}"
                else -> stripped
            }
            if (normalized.isNotBlank() && (normalized.startsWith("movie_") || normalized.startsWith("tv_"))) {
                return normalized
            }
            if (tmdbId > 0) {
                return if (isShow) "tv_$tmdbId" else "movie_$tmdbId"
            }
            return normalized.ifBlank { if (isShow) "tv_unknown" else "movie_unknown" }
        }
    }

    /**
     * Pulls all Trakt personal & VIP lists plus Trakt Watchlist into Room + Firestore.
     * Single-flight guarded via [pullMutex] and TTL-throttled so concurrent callers never
     * duplicate network pulls; empty or failed pulls never wipe existing Room/Firestore items.
     */
    suspend fun pullTraktListsIntoLocalAndCloud(
        force: Boolean = false,
        ttlMs: Long = DEFAULT_PULL_TTL_MS,
        profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
        ownerEmail: String = ""
    ): TraktSyncSummary = withContext(Dispatchers.IO) {
        if (!traktHub.isTraktActive()) {
            return@withContext TraktSyncSummary(message = "Optional Trakt sync is inactive")
        }
        val resolvedProfileId = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val resolvedOwnerEmail = CanonicalSyncEngine.normalizeEmail(ownerEmail)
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
                val effectiveOwner = resolvedOwnerEmail.ifBlank {
                    CanonicalSyncEngine.normalizeEmail(existing?.ownerEmail)
                }
                val entity = SyncedWatchlistEntity(
                    watchlistId = TRAKT_WATCHLIST_ID,
                    profileId = resolvedProfileId,
                    ownerEmail = effectiveOwner,
                    name = "Trakt Watchlist",
                    description = "Synced two-way with Trakt.tv",
                    source = SyncedWatchlistEntity.SOURCE_TRAKT,
                    traktListId = "watchlist",
                    traktSlug = "watchlist",
                    isVipList = false,
                    showOnHome = existing?.showOnHome ?: true,
                    homeOrder = existing?.homeOrder ?: 0,
                    itemCount = watchlistItems.size,
                    isDeleted = false,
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
                val effectiveOwner = resolvedOwnerEmail.ifBlank {
                    CanonicalSyncEngine.normalizeEmail(existing?.ownerEmail)
                }
                val entity = SyncedWatchlistEntity(
                    watchlistId = watchlistId,
                    profileId = resolvedProfileId,
                    ownerEmail = effectiveOwner,
                    name = list.name,
                    description = if (isVip) "Trakt VIP List" else "Trakt Personal List",
                    source = if (isVip) SyncedWatchlistEntity.SOURCE_TRAKT_VIP else SyncedWatchlistEntity.SOURCE_TRAKT,
                    traktListId = list.id,
                    traktSlug = list.slug,
                    isVipList = isVip,
                    showOnHome = existing?.showOnHome ?: (idx < 2),
                    homeOrder = existing?.homeOrder ?: (idx + 1),
                    itemCount = list.items.size,
                    isDeleted = false,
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
            DebugLogBuffer.add(
                "TRAKT_SYNC",
                "pull_complete profileId=$resolvedProfileId owner=${resolvedOwnerEmail.ifBlank { "none" }} lists=$syncedLists items=$syncedItems"
            )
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
     * Reconciles a cloud Firestore watchlist document into Room using latest-timestamp-wins
     * with soft-delete tombstone preservation and canonical profile/email alignment.
     */
    suspend fun reconcileCloudWatchlist(
        doc: CloudWatchlistDoc,
        defaultProfileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
        defaultOwnerEmail: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val local = watchlistDao.getWatchlist(doc.watchlistId)
        if (local != null) {
            val winner = CanonicalSyncEngine.resolveMetadataLww(
                localUpdatedAtMs = local.updatedAtMs,
                remoteUpdatedAtMs = doc.updatedAtMs,
                localDeleted = local.isDeleted,
                remoteDeleted = doc.isDeleted
            )
            if (winner != SyncResolutionWinner.REMOTE) {
                return@withContext false
            }
        }
        val resolvedProfileId = doc.profileId.trim().ifBlank {
            local?.profileId?.takeIf { it.isNotBlank() }
                ?: defaultProfileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        }
        val resolvedOwnerEmail = CanonicalSyncEngine.normalizeEmail(doc.ownerEmail).ifBlank {
            CanonicalSyncEngine.normalizeEmail(local?.ownerEmail).ifBlank {
                CanonicalSyncEngine.normalizeEmail(defaultOwnerEmail)
            }
        }
        if (doc.isDeleted) {
            watchlistDao.clearWatchlistItems(doc.watchlistId)
            val tombstone = SyncedWatchlistEntity(
                watchlistId = doc.watchlistId,
                profileId = resolvedProfileId,
                ownerEmail = resolvedOwnerEmail,
                name = doc.name.ifBlank { local?.name ?: "Deleted Watchlist" },
                description = doc.description.ifBlank { local?.description.orEmpty() },
                source = doc.source.ifBlank { local?.source ?: SyncedWatchlistEntity.SOURCE_LOCAL },
                traktListId = doc.traktListId.ifBlank { local?.traktListId.orEmpty() },
                traktSlug = doc.traktSlug.ifBlank { local?.traktSlug.orEmpty() },
                sourceListIdsJson = local?.sourceListIdsJson ?: "[]",
                isVipList = doc.isVipList,
                showOnHome = false,
                homeOrder = doc.homeOrder,
                itemCount = 0,
                isDeleted = true,
                createdAtMs = local?.createdAtMs ?: doc.updatedAtMs,
                updatedAtMs = doc.updatedAtMs
            )
            watchlistDao.upsertWatchlist(tombstone)
            DebugLogBuffer.add(
                "FIRESTORE_SYNC",
                "reconcile_watchlist_tombstone id=${doc.watchlistId} profileId=$resolvedProfileId updatedAtMs=${doc.updatedAtMs}"
            )
            return@withContext true
        }
        val items = deserializeItems(doc.watchlistId, doc.itemsJson)
        val explicitlyEmpty = doc.itemsJson.trim() == "[]" && doc.itemCount == 0
        val entity = SyncedWatchlistEntity(
            watchlistId = doc.watchlistId,
            profileId = resolvedProfileId,
            ownerEmail = resolvedOwnerEmail,
            name = doc.name,
            description = doc.description,
            source = doc.source,
            traktListId = doc.traktListId,
            traktSlug = doc.traktSlug,
            sourceListIdsJson = local?.sourceListIdsJson ?: "[]",
            isVipList = doc.isVipList,
            showOnHome = doc.showOnHome,
            homeOrder = doc.homeOrder,
            itemCount = when {
                items.isNotEmpty() -> items.size
                explicitlyEmpty -> 0
                else -> doc.itemCount
            },
            isDeleted = false,
            createdAtMs = local?.createdAtMs ?: doc.updatedAtMs,
            updatedAtMs = doc.updatedAtMs
        )
        watchlistDao.upsertWatchlist(entity)
        if (items.isNotEmpty()) {
            watchlistDao.clearWatchlistItems(doc.watchlistId)
            watchlistDao.upsertWatchlistItems(items)
        } else if (explicitlyEmpty) {
            watchlistDao.clearWatchlistItems(doc.watchlistId)
        }
        true
    }

    /**
     * Reconciles a profile-scoped structured watchlist document
     * (`users/{uid}/profiles/{profileId}/watchlists/{listId}`) and optional item subcollection
     * into Room using LWW + soft-delete tombstone rules.
     */
    suspend fun reconcileStructuredWatchlist(
        doc: StructuredWatchlistDoc,
        items: List<WatchlistItemSyncRecord>? = null,
        profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
        defaultOwnerEmail: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val resolvedProfileId = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val local = watchlistDao.getWatchlist(doc.listId)
        if (local != null) {
            val winner = CanonicalSyncEngine.resolveMetadataLww(
                localUpdatedAtMs = local.updatedAtMs,
                remoteUpdatedAtMs = doc.updatedAtMs,
                localDeleted = local.isDeleted,
                remoteDeleted = doc.isDeleted
            )
            if (winner != SyncResolutionWinner.REMOTE) {
                return@withContext false
            }
        }
        val resolvedOwnerEmail = CanonicalSyncEngine.normalizeEmail(doc.ownerEmail).ifBlank {
            CanonicalSyncEngine.normalizeEmail(local?.ownerEmail).ifBlank {
                CanonicalSyncEngine.normalizeEmail(defaultOwnerEmail)
            }
        }
        val sourceIdsJson = if (doc.sourceListIds.isNotEmpty()) {
            UserPreferencesDataStore.encodeIdListJson(doc.sourceListIds)
        } else {
            local?.sourceListIdsJson ?: "[]"
        }
        if (doc.isDeleted) {
            watchlistDao.clearWatchlistItems(doc.listId)
            watchlistDao.upsertWatchlist(
                SyncedWatchlistEntity(
                    watchlistId = doc.listId,
                    profileId = resolvedProfileId,
                    ownerEmail = resolvedOwnerEmail,
                    name = doc.name.ifBlank { local?.name ?: "Deleted Watchlist" },
                    description = doc.description.ifBlank { local?.description.orEmpty() },
                    source = doc.type.ifBlank { local?.source ?: SyncedWatchlistEntity.SOURCE_LOCAL },
                    traktListId = doc.traktListId.ifBlank { local?.traktListId.orEmpty() },
                    traktSlug = doc.traktSlug.ifBlank { local?.traktSlug.orEmpty() },
                    sourceListIdsJson = sourceIdsJson,
                    isVipList = doc.isVipList,
                    showOnHome = false,
                    homeOrder = doc.homeOrder,
                    itemCount = 0,
                    isDeleted = true,
                    createdAtMs = local?.createdAtMs ?: doc.updatedAtMs,
                    updatedAtMs = doc.updatedAtMs
                )
            )
            DebugLogBuffer.add(
                "FIRESTORE_SYNC",
                "reconcile_structured_watchlist_tombstone id=${doc.listId} profileId=$resolvedProfileId updatedAtMs=${doc.updatedAtMs}"
            )
            return@withContext true
        }

        val existingItemsByKey = watchlistDao.getWatchlistItems(doc.listId).associateBy { it.mediaKey }
        val resolvedItems: List<SyncedWatchlistItemEntity>? = when {
            items != null -> {
                items.filterNot { it.isRemoved }.mapIndexedNotNull { idx, rec ->
                    val key = rec.canonicalKey.trim().ifBlank { rec.itemKey.trim() }
                    val title = rec.title.trim().ifBlank { existingItemsByKey[key]?.title.orEmpty() }
                    if (key.isBlank() || title.isBlank()) return@mapIndexedNotNull null
                    val prev = existingItemsByKey[key]
                    SyncedWatchlistItemEntity(
                        entryKey = SyncedWatchlistItemEntity.buildKey(doc.listId, key),
                        watchlistId = doc.listId,
                        mediaKey = key,
                        mediaType = rec.mediaType.trim().ifBlank { prev?.mediaType ?: "movie" },
                        title = title,
                        year = rec.year.takeIf { it > 0 } ?: (prev?.year ?: 0),
                        tmdbId = rec.tmdbId.takeIf { it > 0 } ?: (prev?.tmdbId ?: 0),
                        traktId = prev?.traktId ?: 0,
                        imdbId = rec.imdbId.ifBlank { prev?.imdbId.orEmpty() },
                        posterUrl = prev?.posterUrl,
                        backdropUrl = prev?.backdropUrl,
                        rating = prev?.rating ?: 0.0,
                        position = idx,
                        addedAtMs = rec.addedAtMs.takeIf { it > 0L } ?: (prev?.addedAtMs ?: doc.updatedAtMs),
                        updatedAtMs = rec.updatedAtMs.takeIf { it > 0L } ?: doc.updatedAtMs,
                        isRemoved = false,
                        isCam = CamVideoDetector.isCam(title = title, explicitCamFlag = prev?.isCam == true)
                    )
                }
            }
            doc.itemsJson.isNotBlank() -> deserializeItems(doc.listId, doc.itemsJson)
            else -> null
        }

        val effectiveCount = when {
            resolvedItems != null -> resolvedItems.size
            doc.itemCount > 0 -> doc.itemCount
            else -> existingItemsByKey.size
        }
        watchlistDao.upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = doc.listId,
                profileId = resolvedProfileId,
                ownerEmail = resolvedOwnerEmail,
                name = doc.name,
                description = doc.description.ifBlank { local?.description.orEmpty() },
                source = doc.type.ifBlank { local?.source ?: SyncedWatchlistEntity.SOURCE_LOCAL },
                traktListId = doc.traktListId.ifBlank { local?.traktListId.orEmpty() },
                traktSlug = doc.traktSlug.ifBlank { local?.traktSlug.orEmpty() },
                sourceListIdsJson = sourceIdsJson,
                isVipList = doc.isVipList || (local?.isVipList == true),
                showOnHome = doc.isRailEnabled,
                homeOrder = if (doc.homeOrder > 0) doc.homeOrder else (local?.homeOrder ?: 0),
                itemCount = effectiveCount,
                isDeleted = false,
                createdAtMs = local?.createdAtMs ?: doc.updatedAtMs,
                updatedAtMs = doc.updatedAtMs
            )
        )
        if (resolvedItems != null) {
            if (resolvedItems.isNotEmpty()) {
                watchlistDao.clearWatchlistItems(doc.listId)
                watchlistDao.upsertWatchlistItems(resolvedItems)
            } else if (items != null || (doc.itemsJson.trim() == "[]" && doc.itemCount == 0)) {
                watchlistDao.clearWatchlistItems(doc.listId)
            }
        }
        true
    }

    /**
     * Reconciles a cloud Firestore progress document into Room using latest-timestamp-wins
     * with canonical profile-scoped `mediaKey` / `showMediaKey` alignment.
     */
    suspend fun reconcileCloudProgress(
        doc: CloudProgressDoc,
        defaultProfileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID
    ): Boolean = withContext(Dispatchers.IO) {
        val resolvedProfileId = doc.profileId.trim().ifBlank {
            defaultProfileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        }
        val baseKey = normalizeBaseMediaKey(
            rawKey = doc.mediaKey,
            mediaType = doc.mediaType,
            tmdbId = doc.tmdbId,
            profileId = resolvedProfileId
        )
        val scopedKey = UserProfileEntity.scopeKey(resolvedProfileId, baseKey)
        if (doc.mediaType.equals("SHOW", true) || doc.mediaType.equals("TV", true)) {
            val remoteEps = deserializeEpisodesProgress(
                showMediaKey = scopedKey,
                showTmdbId = doc.tmdbId,
                showImdbId = doc.imdbId,
                episodesJson = doc.episodesJson,
                profileId = resolvedProfileId,
                unwatchedAtMs = doc.unwatchedAtMs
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
                mediaKey = scopedKey,
                profileId = resolvedProfileId,
                tmdbId = doc.tmdbId,
                traktId = doc.traktId,
                imdbId = doc.imdbId,
                title = doc.title,
                progress = doc.progress,
                isWatched = doc.isWatched,
                lastWatchedAtMs = doc.lastWatchedAtMs,
                unwatchedAtMs = doc.unwatchedAtMs,
                updatedAtMs = doc.updatedAtMs
            )
            watchProgressRepo.reconcileRemoteMovieProgress(remoteMovie)
        }
    }

    /**
     * Reconciles a profile-scoped structured progress document
     * (`users/{uid}/profiles/{profileId}/progress/{mediaKey}`) into Room with scoped keys.
     */
    suspend fun reconcileStructuredProgress(
        doc: StructuredProgressDoc,
        profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID
    ): Boolean = withContext(Dispatchers.IO) {
        val resolvedProfileId = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val fraction = (doc.progressPct / 100.0).toFloat().coerceIn(0f, 1f)
        val isShow = doc.mediaType.equals("SHOW", ignoreCase = true) ||
            doc.mediaType.equals("TV", ignoreCase = true) ||
            doc.mediaType.equals("EPISODE", ignoreCase = true)
        if (isShow) {
            if (doc.episodesJson.isNotBlank() && doc.episodesJson.trim() != "[]") {
                return@withContext reconcileCloudProgress(
                    CloudProgressDoc(
                        mediaKey = doc.canonicalKey,
                        mediaType = "SHOW",
                        tmdbId = doc.tmdbId,
                        traktId = doc.traktId,
                        imdbId = doc.imdbId,
                        title = doc.title,
                        progress = fraction,
                        percentComplete = doc.progressPct.toInt().coerceIn(0, 100),
                        isWatched = doc.isWatched,
                        lastWatchedAtMs = doc.lastWatchedAtMs,
                        episodesJson = doc.episodesJson,
                        updatedAtMs = doc.updatedAtMs,
                        profileId = resolvedProfileId,
                        unwatchedAtMs = doc.unwatchedAtMs
                    ),
                    defaultProfileId = resolvedProfileId
                )
            }
            if (doc.season >= 0 && doc.episode > 0) {
                val strippedShowKey = doc.canonicalKey.replace(Regex("_s\\d+_e\\d+$", RegexOption.IGNORE_CASE), "")
                val baseShowKey = normalizeBaseMediaKey(strippedShowKey, "SHOW", doc.tmdbId, resolvedProfileId)
                val scopedShowKey = UserProfileEntity.scopeKey(resolvedProfileId, baseShowKey)
                return@withContext watchProgressRepo.reconcileRemoteEpisodeProgress(
                    EpisodeWatchProgressEntity(
                        episodeKey = EpisodeWatchProgressEntity.buildKey(scopedShowKey, doc.season, doc.episode),
                        profileId = resolvedProfileId,
                        showMediaKey = scopedShowKey,
                        showTmdbId = doc.tmdbId,
                        showImdbId = doc.imdbId,
                        seasonNumber = doc.season,
                        episodeNumber = doc.episode,
                        progress = fraction,
                        isWatched = doc.isWatched,
                        lastWatchedAtMs = doc.lastWatchedAtMs,
                        unwatchedAtMs = doc.unwatchedAtMs,
                        updatedAtMs = doc.updatedAtMs
                    )
                )
            }
            false
        } else {
            reconcileCloudProgress(
                CloudProgressDoc(
                    mediaKey = doc.canonicalKey,
                    mediaType = "MOVIE",
                    tmdbId = doc.tmdbId,
                    traktId = doc.traktId,
                    imdbId = doc.imdbId,
                    title = doc.title,
                    progress = fraction,
                    percentComplete = doc.progressPct.toInt().coerceIn(0, 100),
                    isWatched = doc.isWatched,
                    lastWatchedAtMs = doc.lastWatchedAtMs,
                    episodesJson = "[]",
                    updatedAtMs = doc.updatedAtMs,
                    profileId = resolvedProfileId,
                    unwatchedAtMs = doc.unwatchedAtMs
                ),
                defaultProfileId = resolvedProfileId
            )
        }
    }

    suspend fun pushWatchlistToFirestoreIfSignedIn(
        entity: SyncedWatchlistEntity,
        items: List<SyncedWatchlistItemEntity>,
        onlyIfNewer: Boolean = false
    ) {
        val repo = firestoreRepo ?: return
        if (FirebaseRuntimeGuard.safeFirebaseAuth()?.currentUser == null) return
        val resolvedProfileId = entity.profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val resolvedOwnerEmail = CanonicalSyncEngine.normalizeEmail(entity.ownerEmail)
        val sourceListIds = UserPreferencesDataStore.decodeIdListJson(entity.sourceListIdsJson)
        val activeItems = items.filterNot { it.isRemoved }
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
        val cloudDoc = CloudWatchlistDoc(
            watchlistId = entity.watchlistId,
            name = entity.name,
            description = entity.description,
            source = entity.source,
            traktListId = entity.traktListId,
            traktSlug = entity.traktSlug,
            isVipList = entity.isVipList,
            showOnHome = entity.showOnHome,
            homeOrder = entity.homeOrder,
            itemCount = activeItems.size,
            itemsJson = serializeItems(activeItems),
            updatedAtMs = entity.updatedAtMs,
            profileId = resolvedProfileId,
            ownerEmail = resolvedOwnerEmail,
            isDeleted = entity.isDeleted
        )
        coroutineScope {
            launch {
                val pushed = if (onlyIfNewer) {
                    repo.upsertCloudWatchlistIfNewer(cloudDoc, profileId = resolvedProfileId).getOrDefault(false)
                } else {
                    repo.upsertCloudWatchlist(cloudDoc, profileId = resolvedProfileId).isSuccess
                }
                if (pushed) {
                    repo.upsertProfileWatchlist(
                        profileId = resolvedProfileId,
                        listId = entity.watchlistId,
                        name = entity.name,
                        type = entity.source,
                        ownerEmail = resolvedOwnerEmail,
                        sourceListIds = sourceListIds,
                        isRailEnabled = entity.showOnHome,
                        isDeleted = entity.isDeleted,
                        updatedAtMs = entity.updatedAtMs
                    )
                    if (syncRecords.isNotEmpty() && !entity.isDeleted) {
                        repo.upsertProfileWatchlistItemsBatch(
                            profileId = resolvedProfileId,
                            listId = entity.watchlistId,
                            items = syncRecords
                        )
                    }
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
