package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Tracks movie playback progress (0.0f..1.0f), automatic watched promotion at configurable
 * threshold (default 0.90f), and timestamp-based conflict resolution across Room, Firestore, and Trakt.
 */
@Entity(
    tableName = "movie_watch_progress",
    indices = [
        Index(value = ["tmdbId"]),
        Index(value = ["imdbId"]),
        Index(value = ["updatedAtMs"]),
        Index(value = ["profileId"]),
        Index(value = ["profileId", "isWatched", "progress"])
    ]
)
data class MovieWatchProgressEntity(
    @PrimaryKey val mediaKey: String,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val title: String = "",
    val releaseDate: String? = null,
    val runtimeMinutes: Int = 0,
    val progress: Float = 0f,
    val isWatched: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val unwatchedAtMs: Long? = null
)

/**
 * Tracks per-episode metadata, aired/available status, playback progress (0.0f..1.0f),
 * and watched state. Season 0 specials are stored and included in aired/available counts.
 */
@Entity(
    tableName = "episode_watch_progress",
    indices = [
        Index(value = ["showMediaKey"]),
        Index(value = ["showMediaKey", "seasonNumber", "episodeNumber"], unique = true),
        Index(value = ["showMediaKey", "isWatched", "isAvailable", "airDate"]),
        Index(value = ["profileId"]),
        Index(value = ["profileId", "isWatched", "progress"])
    ]
)
data class EpisodeWatchProgressEntity(
    @PrimaryKey val episodeKey: String,
    val showMediaKey: String,
    val showTmdbId: Int = 0,
    val showImdbId: String = "",
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String = "",
    val overview: String = "",
    val airDate: String? = null, // ISO yyyy-MM-dd, null or future means unaired
    val isAvailable: Boolean = true,
    val runtimeMinutes: Int = 0,
    val stillUrl: String? = null,
    val voteAverage: Double = 0.0,
    val progress: Float = 0f,
    val isWatched: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false,
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val unwatchedAtMs: Long? = null
) {
    companion object {
        fun buildKey(showMediaKey: String, seasonNumber: Int, episodeNumber: Int): String =
            "${showMediaKey}_s${seasonNumber}_e${episodeNumber}"
    }
}

/**
 * 7-day Room cache for OMDb responses (keyed by IMDb ID for titles or episodes).
 */
@Entity(
    tableName = "omdb_cache",
    indices = [Index(value = ["cachedAtMs"])]
)
data class OmdbCacheEntity(
    @PrimaryKey val imdbId: String,
    val imdbRating: String = "",
    val imdbVotes: String = "",
    val metascore: String = "",
    val rottenTomatoes: String = "",
    val rated: String = "",
    val runtime: String = "",
    val year: String = "",
    val plot: String = "",
    val cachedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persisted watchlists (local, Firestore-synced, Trakt personal/VIP lists, and imported lists).
 */
@Entity(
    tableName = "synced_watchlists",
    indices = [
        Index(value = ["showOnHome", "homeOrder"]),
        Index(value = ["traktListId"]),
        Index(value = ["profileId"]),
        Index(value = ["ownerEmail"]),
        Index(value = ["profileId", "ownerEmail", "isDeleted"])
    ]
)
data class SyncedWatchlistEntity(
    @PrimaryKey val watchlistId: String,
    val name: String,
    val description: String = "",
    val source: String = SOURCE_LOCAL, // local | trakt | trakt_vip | imdb | letterboxd | vseebox | custom
    val traktListId: String = "",
    val traktSlug: String = "",
    val isVipList: Boolean = false,
    val showOnHome: Boolean = false,
    val homeOrder: Int = 0,
    val itemCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val ownerEmail: String = "",
    val isDeleted: Boolean = false,
    val sourceListIdsJson: String = ""
) {
    companion object {
        const val SOURCE_LOCAL = "local"
        const val SOURCE_TRAKT = "trakt"
        const val SOURCE_TRAKT_VIP = "trakt_vip"
        const val SOURCE_IMDB = "imdb"
        const val SOURCE_LETTERBOXD = "letterboxd"
        const val SOURCE_VSEEBOX = "vseebox"
        const val SOURCE_CUSTOM = "custom"
        const val SOURCE_SEASONAL = "seasonal"
    }
}

/**
 * Items belonging to a SyncedWatchlistEntity.
 */
@Entity(
    tableName = "synced_watchlist_items",
    indices = [
        Index(value = ["watchlistId"]),
        Index(value = ["mediaKey"]),
        Index(value = ["watchlistId", "mediaKey"], unique = true)
    ]
)
data class SyncedWatchlistItemEntity(
    @PrimaryKey val entryKey: String,
    val watchlistId: String,
    val mediaKey: String,
    val mediaType: String, // movie | show
    val title: String,
    val year: Int = 0,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: Double = 0.0,
    val position: Int = 0,
    val addedAtMs: Long = System.currentTimeMillis(),
    val isCam: Boolean = false,
    val isAutoGenerated: Boolean = false,
    val seasonKey: String = "",
    val genresCsv: String = "",
    val releaseDate: String = "",
    val isRemoved: Boolean = false,
    val updatedAtMs: Long = addedAtMs
) {
    companion object {
        fun buildKey(watchlistId: String, mediaKey: String): String = "${watchlistId}__${mediaKey}"
    }
}

/**
 * Offline-first sync outbox for local mutations (watch progress, watchlists, watchlist items,
 * 0-4 ratings, and optional Trakt scrobbles). Replayed automatically by OfflineSyncWorker
 * whenever connectivity is available.
 */
@Entity(
    tableName = "pending_scrobbles",
    indices = [
        Index(value = ["profileId"]),
        Index(value = ["target"]),
        Index(value = ["createdAtMs"])
    ]
)
data class PendingScrobbleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val ownerEmail: String = "",
    val target: String = TARGET_FIRESTORE, // firestore | trakt | both
    val opType: String, // progress | watchlist | watchlist_item | rating | scrobble
    val canonicalKey: String = "",
    val payloadJson: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val retryCount: Int = 0
) {
    companion object {
        const val TARGET_FIRESTORE = "firestore"
        const val TARGET_TRAKT = "trakt"
        const val TARGET_BOTH = "both"

        const val OP_PROGRESS = "progress"
        const val OP_WATCHLIST = "watchlist"
        const val OP_WATCHLIST_ITEM = "watchlist_item"
        const val OP_RATING = "rating"
        const val OP_SCROBBLE = "scrobble"
    }
}

@Dao
interface PendingScrobbleDao {
    @Query("SELECT COUNT(*) FROM pending_scrobbles")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM pending_scrobbles ORDER BY createdAtMs ASC LIMIT :limit")
    suspend fun getPendingOps(limit: Int = 100): List<PendingScrobbleEntity>

    @Query("SELECT * FROM pending_scrobbles WHERE target = :target OR target = 'both' ORDER BY createdAtMs ASC LIMIT :limit")
    suspend fun getPendingOpsForTarget(target: String, limit: Int = 100): List<PendingScrobbleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(op: PendingScrobbleEntity): Long

    @Query(
        "DELETE FROM pending_scrobbles WHERE profileId = :profileId AND target = :target " +
            "AND opType = :opType AND canonicalKey = :canonicalKey"
    )
    suspend fun deleteDuplicates(
        profileId: String,
        target: String,
        opType: String,
        canonicalKey: String
    )

    @Query("DELETE FROM pending_scrobbles WHERE target = 'trakt'")
    suspend fun deleteAllTraktOnlyOps()

    /**
     * Outbox hygiene gate:
     * - Skips enqueuing Trakt-only ops when `!isTraktActive` so re-enabling Trakt never replays stale errors.
     * - Downgrades `TARGET_BOTH` to `TARGET_FIRESTORE` when `!isTraktActive`.
     * - Deduplicates queued writes by `(profileId, target, opType, canonicalKey)`.
     */
    suspend fun enqueueIfEligible(
        op: PendingScrobbleEntity,
        isTraktActive: Boolean
    ): Long {
        val resolvedTarget = when (op.target) {
            PendingScrobbleEntity.TARGET_TRAKT -> if (isTraktActive) op.target else return -1L
            PendingScrobbleEntity.TARGET_BOTH -> if (isTraktActive) op.target else PendingScrobbleEntity.TARGET_FIRESTORE
            else -> op.target
        }
        val normalized = if (resolvedTarget == op.target) op else op.copy(target = resolvedTarget)
        if (normalized.canonicalKey.isNotBlank()) {
            deleteDuplicates(
                profileId = normalized.profileId,
                target = normalized.target,
                opType = normalized.opType,
                canonicalKey = normalized.canonicalKey
            )
        }
        return enqueue(normalized)
    }

    @Query("DELETE FROM pending_scrobbles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE pending_scrobbles SET retryCount = retryCount + 1 WHERE id = :id")
    suspend fun incrementRetry(id: Long)

    @Query("DELETE FROM pending_scrobbles WHERE profileId = :profileId")
    suspend fun deleteForProfile(profileId: String)
}

data class ShowUnwatchedCountRow(
    val showMediaKey: String,
    val unwatchedCount: Int
)

/**
 * Durable Room cache of resolved TMDB poster URLs keyed by `tmdbId` + normalized `mediaType` (`"show"` | `"movie"`).
 */
@Entity(
    tableName = "tmdb_poster_cache",
    indices = [
        Index(value = ["tmdbId", "mediaType"], unique = true),
        Index(value = ["imdbId"])
    ]
)
data class TmdbPosterCacheEntity(
    @PrimaryKey val cacheKey: String,
    val tmdbId: Int,
    val mediaType: String, // "show" | "movie"
    val imdbId: String = "",
    val posterUrl: String,
    val backdropUrl: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    companion object {
        fun normalizeMediaType(raw: String): String =
            if (raw.equals("show", true) || raw.equals("tv", true) || raw.equals("series", true)) "show" else "movie"

        fun buildKey(tmdbId: Int, mediaType: String): String =
            "${normalizeMediaType(mediaType)}_$tmdbId"
    }
}

@Dao
interface WatchProgressDao {
    // ── Movies ──────────────────────────────────────────────────────────────
    @Query("SELECT * FROM movie_watch_progress WHERE mediaKey = :mediaKey LIMIT 1")
    fun observeMovieProgress(mediaKey: String): Flow<MovieWatchProgressEntity?>

    @Query("SELECT * FROM movie_watch_progress WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getMovieProgress(mediaKey: String): MovieWatchProgressEntity?

    @Query("SELECT * FROM movie_watch_progress ORDER BY updatedAtMs DESC")
    fun observeAllMovieProgress(): Flow<List<MovieWatchProgressEntity>>

    @Query("SELECT * FROM movie_watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    fun observeAllMovieProgressForProfile(profileId: String): Flow<List<MovieWatchProgressEntity>>

    @Query("SELECT * FROM movie_watch_progress ORDER BY updatedAtMs DESC")
    suspend fun getAllMovieProgress(): List<MovieWatchProgressEntity>

    @Query("SELECT * FROM movie_watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    suspend fun getAllMovieProgressForProfile(profileId: String): List<MovieWatchProgressEntity>

    @Query("DELETE FROM movie_watch_progress WHERE profileId = :profileId")
    suspend fun deleteMovieProgressForProfile(profileId: String)

    @Query("DELETE FROM episode_watch_progress WHERE profileId = :profileId")
    suspend fun deleteEpisodeProgressForProfile(profileId: String)

    @Query("SELECT * FROM episode_watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    suspend fun getAllEpisodeProgressForProfile(profileId: String): List<EpisodeWatchProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovieProgress(entity: MovieWatchProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMoviesProgress(entities: List<MovieWatchProgressEntity>)

    // ── Episodes ────────────────────────────────────────────────────────────
    @Query(
        """
        SELECT * FROM episode_watch_progress
        WHERE showMediaKey = :showMediaKey
        ORDER BY seasonNumber ASC, episodeNumber ASC
        """
    )
    fun observeShowEpisodes(showMediaKey: String): Flow<List<EpisodeWatchProgressEntity>>

    @Query(
        """
        SELECT * FROM episode_watch_progress
        WHERE showMediaKey = :showMediaKey
        ORDER BY seasonNumber ASC, episodeNumber ASC
        """
    )
    suspend fun getShowEpisodes(showMediaKey: String): List<EpisodeWatchProgressEntity>

    @Query(
        """
        SELECT * FROM episode_watch_progress
        WHERE showMediaKey = :showMediaKey AND seasonNumber = :seasonNumber
        ORDER BY episodeNumber ASC
        """
    )
    suspend fun getSeasonEpisodes(showMediaKey: String, seasonNumber: Int): List<EpisodeWatchProgressEntity>

    @Query("SELECT * FROM episode_watch_progress WHERE episodeKey = :episodeKey LIMIT 1")
    suspend fun getEpisode(episodeKey: String): EpisodeWatchProgressEntity?

    @Query("SELECT * FROM episode_watch_progress WHERE episodeKey = :episodeKey LIMIT 1")
    fun observeEpisode(episodeKey: String): Flow<EpisodeWatchProgressEntity?>

    @Query("SELECT * FROM episode_watch_progress ORDER BY updatedAtMs DESC")
    fun observeAllEpisodes(): Flow<List<EpisodeWatchProgressEntity>>

    @Query("SELECT * FROM episode_watch_progress ORDER BY updatedAtMs DESC")
    suspend fun getAllEpisodes(): List<EpisodeWatchProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisode(entity: EpisodeWatchProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(entities: List<EpisodeWatchProgressEntity>)

    @Query(
        """
        UPDATE episode_watch_progress
        SET isWatched = :watched,
            progress = :progress,
            lastWatchedAtMs = :lastWatchedAtMs,
            updatedAtMs = :updatedAtMs
        WHERE showMediaKey = :showMediaKey AND seasonNumber = :seasonNumber
        """
    )
    suspend fun updateSeasonWatchedState(
        showMediaKey: String,
        seasonNumber: Int,
        watched: Boolean,
        progress: Float,
        lastWatchedAtMs: Long?,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE episode_watch_progress
        SET isWatched = :watched,
            progress = :progress,
            lastWatchedAtMs = :lastWatchedAtMs,
            updatedAtMs = :updatedAtMs
        WHERE showMediaKey = :showMediaKey
          AND seasonNumber = :seasonNumber
          AND isAvailable = 1
          AND airDate IS NOT NULL
          AND LENGTH(TRIM(airDate)) >= 10
          AND SUBSTR(TRIM(airDate), 5, 1) = '-'
          AND SUBSTR(TRIM(airDate), 8, 1) = '-'
          AND SUBSTR(TRIM(airDate), 1, 10) <= :todayIso
        """
    )
    suspend fun updateAiredSeasonWatchedState(
        showMediaKey: String,
        seasonNumber: Int,
        todayIso: String,
        watched: Boolean,
        progress: Float,
        lastWatchedAtMs: Long?,
        updatedAtMs: Long
    )

    @Query(
        """
        UPDATE episode_watch_progress
        SET isWatched = :watched,
            progress = :progress,
            lastWatchedAtMs = :lastWatchedAtMs,
            updatedAtMs = :updatedAtMs
        WHERE episodeKey = :episodeKey
        """
    )
    suspend fun updateEpisodeWatchedState(
        episodeKey: String,
        watched: Boolean,
        progress: Float,
        lastWatchedAtMs: Long?,
        updatedAtMs: Long
    )

    /**
     * Exact count of aired & available unwatched episodes for a single show.
     * Includes Season 0 specials; excludes episodes where airDate is NULL, empty, after todayIso,
     * or isAvailable = 0.
     */
    @Query(
        """
        SELECT COUNT(*) FROM episode_watch_progress
        WHERE showMediaKey = :showMediaKey
          AND isWatched = 0
          AND isAvailable = 1
          AND airDate IS NOT NULL
          AND LENGTH(TRIM(airDate)) >= 10
          AND SUBSTR(TRIM(airDate), 5, 1) = '-'
          AND SUBSTR(TRIM(airDate), 8, 1) = '-'
          AND SUBSTR(TRIM(airDate), 1, 10) <= :todayIso
        """
    )
    fun observeUnwatchedAiredCount(showMediaKey: String, todayIso: String): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM episode_watch_progress
        WHERE showMediaKey = :showMediaKey
          AND isWatched = 0
          AND isAvailable = 1
          AND airDate IS NOT NULL
          AND LENGTH(TRIM(airDate)) >= 10
          AND SUBSTR(TRIM(airDate), 5, 1) = '-'
          AND SUBSTR(TRIM(airDate), 8, 1) = '-'
          AND SUBSTR(TRIM(airDate), 1, 10) <= :todayIso
        """
    )
    suspend fun getUnwatchedAiredCount(showMediaKey: String, todayIso: String): Int

    /**
     * Exact unwatched aired/available episode counts grouped by showMediaKey for poster badges.
     * Includes Season 0 specials; excludes unaired (null/blank/future airDate) and unavailable items.
     */
    @Query(
        """
        SELECT showMediaKey, COUNT(*) AS unwatchedCount
        FROM episode_watch_progress
        WHERE isWatched = 0
          AND isAvailable = 1
          AND airDate IS NOT NULL
          AND LENGTH(TRIM(airDate)) >= 10
          AND SUBSTR(TRIM(airDate), 5, 1) = '-'
          AND SUBSTR(TRIM(airDate), 8, 1) = '-'
          AND SUBSTR(TRIM(airDate), 1, 10) <= :todayIso
        GROUP BY showMediaKey
        """
    )
    fun observeAllUnwatchedAiredCounts(todayIso: String): Flow<List<ShowUnwatchedCountRow>>

    @Query(
        """
        SELECT showMediaKey, COUNT(*) AS unwatchedCount
        FROM episode_watch_progress
        WHERE isWatched = 0
          AND isAvailable = 1
          AND airDate IS NOT NULL
          AND LENGTH(TRIM(airDate)) >= 10
          AND SUBSTR(TRIM(airDate), 5, 1) = '-'
          AND SUBSTR(TRIM(airDate), 8, 1) = '-'
          AND SUBSTR(TRIM(airDate), 1, 10) <= :todayIso
        GROUP BY showMediaKey
        """
    )
    suspend fun getAllUnwatchedAiredCounts(todayIso: String): List<ShowUnwatchedCountRow>
}

@Dao
interface OmdbCacheDao {
    @Query("SELECT * FROM omdb_cache WHERE imdbId = :imdbId LIMIT 1")
    suspend fun getByImdbId(imdbId: String): OmdbCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OmdbCacheEntity)

    @Query("DELETE FROM omdb_cache WHERE cachedAtMs < :olderThanMs")
    suspend fun pruneOlderThan(olderThanMs: Long)
}

@Dao
interface SyncedWatchlistDao {
    @Query("SELECT * FROM synced_watchlists WHERE isDeleted = 0 ORDER BY homeOrder ASC, updatedAtMs DESC")
    fun observeAllWatchlists(): Flow<List<SyncedWatchlistEntity>>

    @Query("SELECT * FROM synced_watchlists WHERE isDeleted = 0 ORDER BY homeOrder ASC, updatedAtMs DESC")
    suspend fun getAllWatchlists(): List<SyncedWatchlistEntity>

    @Query("SELECT * FROM synced_watchlists WHERE profileId = :profileId ORDER BY homeOrder ASC, updatedAtMs DESC")
    suspend fun getAllWatchlistsIncludingDeleted(profileId: String): List<SyncedWatchlistEntity>

    @Query("SELECT * FROM synced_watchlists WHERE profileId = :profileId AND isDeleted = 0 ORDER BY homeOrder ASC, updatedAtMs DESC")
    fun observeWatchlistsForProfile(profileId: String): Flow<List<SyncedWatchlistEntity>>

    @Query("SELECT * FROM synced_watchlists WHERE profileId = :profileId AND isDeleted = 0 ORDER BY homeOrder ASC, updatedAtMs DESC")
    suspend fun getWatchlistsForProfile(profileId: String): List<SyncedWatchlistEntity>

    @Query(
        """
        SELECT * FROM synced_watchlists
        WHERE profileId = :profileId
          AND isDeleted = 0
          AND (
              :ownerEmail = ''
              OR ownerEmail = ''
              OR LOWER(ownerEmail) = LOWER(:ownerEmail)
              OR source IN ('seasonal', 'trakt', 'trakt_vip')
          )
        ORDER BY homeOrder ASC, updatedAtMs DESC
        """
    )
    fun observeWatchlistsForProfileAndEmail(profileId: String, ownerEmail: String): Flow<List<SyncedWatchlistEntity>>

    @Query(
        """
        SELECT * FROM synced_watchlists
        WHERE profileId = :profileId
          AND isDeleted = 0
          AND (
              :ownerEmail = ''
              OR ownerEmail = ''
              OR LOWER(ownerEmail) = LOWER(:ownerEmail)
              OR source IN ('seasonal', 'trakt', 'trakt_vip')
          )
        ORDER BY homeOrder ASC, updatedAtMs DESC
        """
    )
    suspend fun getWatchlistsForProfileAndEmail(profileId: String, ownerEmail: String): List<SyncedWatchlistEntity>

    @Query(
        """
        SELECT i.* FROM synced_watchlist_items i
        INNER JOIN synced_watchlists w ON i.watchlistId = w.watchlistId
        WHERE w.profileId = :profileId
          AND w.isDeleted = 0
          AND i.isRemoved = 0
        ORDER BY i.watchlistId ASC, i.position ASC, i.addedAtMs DESC
        """
    )
    fun observeWatchlistItemsForProfile(profileId: String): Flow<List<SyncedWatchlistItemEntity>>

    @Query(
        """
        SELECT i.* FROM synced_watchlist_items i
        INNER JOIN synced_watchlists w ON i.watchlistId = w.watchlistId
        WHERE w.profileId = :profileId
          AND w.isDeleted = 0
          AND i.isRemoved = 0
          AND (
              :ownerEmail = ''
              OR w.ownerEmail = ''
              OR LOWER(w.ownerEmail) = LOWER(:ownerEmail)
              OR w.source IN ('seasonal', 'trakt', 'trakt_vip')
          )
        ORDER BY i.watchlistId ASC, i.position ASC, i.addedAtMs DESC
        """
    )
    fun observeWatchlistItemsForProfileAndEmail(
        profileId: String,
        ownerEmail: String
    ): Flow<List<SyncedWatchlistItemEntity>>

    @Query("DELETE FROM synced_watchlist_items WHERE watchlistId IN (SELECT watchlistId FROM synced_watchlists WHERE profileId = :profileId)")
    suspend fun deleteWatchlistItemsForProfile(profileId: String)

    @Query("DELETE FROM synced_watchlists WHERE profileId = :profileId")
    suspend fun deleteWatchlistsForProfile(profileId: String)

    @Query("SELECT * FROM synced_watchlists WHERE showOnHome = 1 AND isDeleted = 0 ORDER BY homeOrder ASC, updatedAtMs DESC")
    fun observeHomeWatchlists(): Flow<List<SyncedWatchlistEntity>>

    @Query("SELECT * FROM synced_watchlists WHERE watchlistId = :watchlistId LIMIT 1")
    suspend fun getWatchlist(watchlistId: String): SyncedWatchlistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlist(entity: SyncedWatchlistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlists(entities: List<SyncedWatchlistEntity>)

    @Query("UPDATE synced_watchlists SET isDeleted = 1, showOnHome = 0, updatedAtMs = :updatedAtMs WHERE watchlistId = :watchlistId")
    suspend fun softDeleteWatchlist(watchlistId: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM synced_watchlists WHERE watchlistId = :watchlistId")
    suspend fun deleteWatchlist(watchlistId: String)

    @Query(
        """
        UPDATE synced_watchlists
        SET showOnHome = :showOnHome, updatedAtMs = :updatedAtMs
        WHERE watchlistId = :watchlistId
        """
    )
    suspend fun setShowOnHome(watchlistId: String, showOnHome: Boolean, updatedAtMs: Long)

    @Query(
        """
        UPDATE synced_watchlists
        SET homeOrder = :homeOrder, updatedAtMs = :updatedAtMs
        WHERE watchlistId = :watchlistId
        """
    )
    suspend fun setHomeOrder(watchlistId: String, homeOrder: Int, updatedAtMs: Long)

    @Query("SELECT * FROM synced_watchlist_items WHERE watchlistId = :watchlistId AND isRemoved = 0 ORDER BY position ASC, addedAtMs DESC")
    fun observeWatchlistItems(watchlistId: String): Flow<List<SyncedWatchlistItemEntity>>

    @Query("SELECT * FROM synced_watchlist_items WHERE watchlistId = :watchlistId AND isRemoved = 0 ORDER BY position ASC, addedAtMs DESC")
    suspend fun getWatchlistItems(watchlistId: String): List<SyncedWatchlistItemEntity>

    @Query("SELECT * FROM synced_watchlist_items WHERE watchlistId = :watchlistId ORDER BY position ASC, addedAtMs DESC")
    suspend fun getWatchlistItemsIncludingRemoved(watchlistId: String): List<SyncedWatchlistItemEntity>

    @Query("SELECT * FROM synced_watchlist_items WHERE isRemoved = 0 ORDER BY watchlistId ASC, position ASC, addedAtMs DESC")
    fun observeAllWatchlistItems(): Flow<List<SyncedWatchlistItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistItem(item: SyncedWatchlistItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistItems(items: List<SyncedWatchlistItemEntity>)

    @Query("UPDATE synced_watchlist_items SET isRemoved = 1, updatedAtMs = :updatedAtMs WHERE watchlistId = :watchlistId AND mediaKey = :mediaKey")
    suspend fun softRemoveWatchlistItem(
        watchlistId: String,
        mediaKey: String,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM synced_watchlist_items WHERE watchlistId = :watchlistId AND mediaKey = :mediaKey")
    suspend fun deleteWatchlistItem(watchlistId: String, mediaKey: String)

    @Query("DELETE FROM synced_watchlist_items WHERE watchlistId = :watchlistId")
    suspend fun clearWatchlistItems(watchlistId: String)

    @Query("DELETE FROM synced_watchlist_items WHERE watchlistId = :watchlistId AND isAutoGenerated = 1")
    suspend fun clearAutoGeneratedWatchlistItems(watchlistId: String)

    @Query("SELECT COUNT(*) FROM synced_watchlist_items WHERE watchlistId = :watchlistId AND isRemoved = 0")
    suspend fun countWatchlistItems(watchlistId: String): Int

    @Query(
        """
        UPDATE synced_watchlist_items
        SET posterUrl = :posterUrl,
            tmdbId = CASE WHEN :tmdbId > 0 THEN :tmdbId ELSE tmdbId END
        WHERE mediaKey = :mediaKey
        """
    )
    suspend fun updatePosterForMediaKey(mediaKey: String, posterUrl: String, tmdbId: Int = 0)

    @Query(
        """
        UPDATE synced_watchlist_items
        SET posterUrl = :posterUrl
        WHERE tmdbId = :tmdbId AND LOWER(mediaType) = LOWER(:mediaType)
        """
    )
    suspend fun updatePosterForTmdb(tmdbId: Int, mediaType: String, posterUrl: String)
}

@Dao
interface TmdbPosterCacheDao {
    @Query("SELECT * FROM tmdb_poster_cache")
    fun observeAll(): Flow<List<TmdbPosterCacheEntity>>

    @Query("SELECT * FROM tmdb_poster_cache")
    suspend fun getAll(): List<TmdbPosterCacheEntity>

    @Query("SELECT * FROM tmdb_poster_cache WHERE tmdbId = :tmdbId AND mediaType = :mediaType LIMIT 1")
    suspend fun getByTmdbIdAndType(tmdbId: Int, mediaType: String): TmdbPosterCacheEntity?

    @Query("SELECT * FROM tmdb_poster_cache WHERE LOWER(imdbId) = LOWER(:imdbId) AND TRIM(imdbId) != '' LIMIT 1")
    suspend fun getByImdbId(imdbId: String): TmdbPosterCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TmdbPosterCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TmdbPosterCacheEntity>)
}

/**
 * Household user profile persisted in Room DB ("Who's Watching?").
 * Existing system data is automatically migrated to the default "Primary" profile (`prof_main`).
 */
@Entity(
    tableName = "user_profiles",
    indices = [
        Index(value = ["createdAtMs"])
    ]
)
data class UserProfileEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val avatarColorHex: String = "#6366F1",
    val avatarInitials: String = deriveInitials(name),
    val pinCode: String? = null,
    val isKidsProfile: Boolean = false,
    val askOnStartup: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val accountEmail: String = "",
    val linkedTraktAccount: String = "",
    val updatedAtMs: Long = createdAtMs
) {
    val isPrimary: Boolean get() = id == DEFAULT_PRIMARY_PROFILE_ID
    val isPinProtected: Boolean get() = !pinCode.isNullOrBlank() && pinCode.length == 4

    fun verifyPin(candidate: String): Boolean {
        val required = pinCode?.trim().orEmpty()
        return required.isEmpty() || required == candidate.trim()
    }

    companion object {
        const val DEFAULT_PRIMARY_PROFILE_ID = "prof_main"
        const val DEFAULT_PRIMARY_PROFILE_NAME = "Primary"
        const val DEFAULT_PRIMARY_COLOR_HEX = "#6366F1"

        val AVATAR_COLOR_PALETTE: List<String> = listOf(
            "#6366F1", // Indigo
            "#EC4899", // Pink
            "#10B981", // Emerald
            "#F59E0B", // Amber
            "#0EA5E9", // Sky
            "#EF4444", // Crimson
            "#8B5CF6", // Violet
            "#14B8A6"  // Teal
        )

        fun defaultPrimaryProfile(createdAtMs: Long = System.currentTimeMillis()): UserProfileEntity =
            UserProfileEntity(
                id = DEFAULT_PRIMARY_PROFILE_ID,
                name = DEFAULT_PRIMARY_PROFILE_NAME,
                avatarColorHex = DEFAULT_PRIMARY_COLOR_HEX,
                avatarInitials = "P",
                pinCode = null,
                isKidsProfile = false,
                askOnStartup = false,
                createdAtMs = createdAtMs
            )

        fun deriveInitials(rawName: String): String {
            val parts = rawName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            return when {
                parts.isEmpty() -> "P"
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "${parts.first().first().uppercaseChar()}${parts.last().first().uppercaseChar()}"
            }
        }

        fun normalizePin(rawPin: String?): String? {
            val digits = rawPin?.filter { it.isDigit() }?.take(4).orEmpty()
            return if (digits.length == 4) digits else null
        }

        /**
         * Scopes a Room key per profile while preserving legacy unscoped keys for the migrated
         * Primary profile (`prof_main`) so existing history/watchlists stay 100% compatible.
         */
        fun scopeKey(profileId: String, rawKey: String): String {
            val cleanProfile = profileId.trim().ifBlank { DEFAULT_PRIMARY_PROFILE_ID }
            if (cleanProfile == DEFAULT_PRIMARY_PROFILE_ID) return rawKey
            val prefix = "${cleanProfile}::"
            return if (rawKey.startsWith(prefix)) rawKey else "$prefix$rawKey"
        }

        fun unscopeKey(profileId: String, scopedKey: String): String {
            val cleanProfile = profileId.trim().ifBlank { DEFAULT_PRIMARY_PROFILE_ID }
            val prefix = "${cleanProfile}::"
            return scopedKey.removePrefix(prefix)
        }
    }
}

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profiles ORDER BY CASE WHEN id = 'prof_main' THEN 0 ELSE 1 END, createdAtMs ASC")
    fun observeAllProfiles(): Flow<List<UserProfileEntity>>

    @Query("SELECT * FROM user_profiles ORDER BY CASE WHEN id = 'prof_main' THEN 0 ELSE 1 END, createdAtMs ASC")
    suspend fun getAllProfiles(): List<UserProfileEntity>

    @Query("SELECT * FROM user_profiles WHERE id = :profileId LIMIT 1")
    suspend fun getProfileById(profileId: String): UserProfileEntity?

    @Query("SELECT COUNT(*) FROM user_profiles")
    suspend fun countProfiles(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: UserProfileEntity)

    @Query("DELETE FROM user_profiles WHERE id = :profileId AND id != 'prof_main'")
    suspend fun deleteProfileById(profileId: String)
}

/**
 * Enforces the Kids/Family PG / TV-PG content ceiling when an active profile has `isKidsProfile = true`.
 */
object KidsContentFilter {
    private val ALLOWED_RATINGS = setOf(
        "G", "PG", "TV-Y", "TV-Y7", "TV-Y7-FV", "TV-G", "TV-PG", "U", "ALL", "E"
    )
    private val BLOCKED_RATINGS = setOf(
        "PG-13", "R", "NC-17", "X", "TV-14", "TV-MA", "MA", "M", "18", "18+"
    )
    private val RESTRICTED_GENRES = setOf(
        "horror", "crime", "thriller", "erotica", "adult", "war"
    )
    private val FAMILY_FRIENDLY_GENRES = setOf(
        "animation", "family", "kids", "children", "comedy", "adventure", "fantasy", "music", "documentary"
    )

    fun isAllowedForKids(
        certification: String? = null,
        genres: List<String> = emptyList()
    ): Boolean {
        val lowerGenres = genres.map { it.trim().lowercase() }
        if (lowerGenres.any { it in RESTRICTED_GENRES }) return false
        val cert = certification?.trim()?.uppercase().orEmpty()
        if (cert.isNotBlank()) {
            if (cert in BLOCKED_RATINGS) return false
            if (cert in ALLOWED_RATINGS) return true
            if (cert.contains("MA") || cert.contains("14") || cert.contains("13") || cert == "R") return false
        }
        if (cert.isBlank() && lowerGenres.isNotEmpty()) {
            return lowerGenres.any { it in FAMILY_FRIENDLY_GENRES }
        }
        return true
    }
}
