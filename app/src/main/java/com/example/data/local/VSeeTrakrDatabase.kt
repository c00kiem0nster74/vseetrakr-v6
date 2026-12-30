package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.EpisodeSummary
import com.example.model.MediaType
import com.example.model.VodTitle
import kotlinx.coroutines.flow.Flow

/**
 * Alias exposing the cached media Room entity (carrying `isCam: Boolean`) as `MediaItemEntity`.
 */
typealias MediaItemEntity = CachedMediaEntity

@Entity(
    tableName = "cached_media",
    indices = [
        Index(value = ["mediaType", "isCam", "cachedAtMs"]),
        Index(value = ["tmdbId", "mediaType"]),
        Index(value = ["mediaType", "normalizedTitle"])
    ]
)
data class CachedMediaEntity(
    @PrimaryKey val mediaKey: String,
    val title: String,
    val mediaType: String,
    val tmdbId: Int,
    val traktId: Int,
    val imdbId: String,
    val slug: String,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: Int,
    val releaseDate: String,
    val genresCsv: String,
    val contentRating: String,
    val tmdbRating: Double,
    val imdbRating: Double,
    val rtScore: Int,
    val runtimeMinutes: Int,
    val totalSeasons: Int,
    val totalEpisodes: Int,
    val vodAppsCsv: String,
    val qualityBadgesCsv: String,
    val networksCsv: String,
    val deepLinkUrl: String?,
    val nextAirDate: String?,
    val nextEpisodeLabel: String?,
    val pinnedForOffline: Boolean = false,
    val cachedAtMs: Long = System.currentTimeMillis(),
    val isCam: Boolean = false,
    val normalizedTitle: String = normalizeSearchTitle(title)
) {
    fun toVodTitle(): VodTitle = VodTitle(
        mediaKey = mediaKey,
        title = title,
        mediaType = MediaType.fromRaw(mediaType),
        tmdbId = tmdbId,
        traktId = traktId,
        imdbId = imdbId,
        slug = slug,
        overview = overview,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        releaseYear = releaseYear,
        releaseDate = releaseDate,
        genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        contentRating = contentRating,
        tmdbRating = tmdbRating,
        imdbRating = imdbRating,
        rtScore = rtScore,
        runtimeMinutes = runtimeMinutes,
        totalSeasons = totalSeasons,
        totalEpisodes = totalEpisodes,
        vodApps = com.example.model.VodAvailabilityHelper.normalizePackageNames(
            vodAppsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        ),
        qualityBadges = qualityBadgesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        networks = networksCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        deepLinkUrl = deepLinkUrl,
        nextAirDate = nextAirDate,
        nextEpisodeLabel = nextEpisodeLabel,
        isCachedOffline = pinnedForOffline,
        isCam = isCam
    )

    companion object {
        fun normalizeSearchTitle(raw: String): String =
            java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .lowercase(java.util.Locale.US)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        fun fromVodTitle(title: VodTitle, pinned: Boolean = title.isCachedOffline): CachedMediaEntity =
            CachedMediaEntity(
                mediaKey = title.mediaKey,
                title = title.title,
                mediaType = title.mediaType.apiValue,
                tmdbId = title.tmdbId,
                traktId = title.traktId,
                imdbId = title.imdbId,
                slug = title.slug,
                overview = title.overview,
                posterUrl = title.posterUrl,
                backdropUrl = title.backdropUrl,
                releaseYear = title.releaseYear,
                releaseDate = title.releaseDate,
                genresCsv = title.genres.joinToString(","),
                contentRating = title.contentRating,
                tmdbRating = title.tmdbRating,
                imdbRating = title.imdbRating,
                rtScore = title.rtScore,
                runtimeMinutes = title.runtimeMinutes,
                totalSeasons = title.totalSeasons,
                totalEpisodes = title.totalEpisodes,
                vodAppsCsv = com.example.model.VodAvailabilityHelper.normalizePackageNames(title.vodApps).joinToString(","),
                qualityBadgesCsv = title.qualityBadges.joinToString(","),
                networksCsv = title.networks.joinToString(","),
                deepLinkUrl = title.deepLinkUrl,
                nextAirDate = title.nextAirDate,
                nextEpisodeLabel = title.nextEpisodeLabel,
                pinnedForOffline = pinned,
                cachedAtMs = System.currentTimeMillis(),
                isCam = title.isCamRelease,
                normalizedTitle = normalizeSearchTitle(title.title)
            )

        fun fromEmberCard(
            card: com.example.ember.EmberCard,
            vodPackages: Collection<String> = emptyList()
        ): CachedMediaEntity {
            val isShow = card.isShow
            val mediaKey = card.toProgressMediaKey()
            val normalizedApps = com.example.model.VodAvailabilityHelper.normalizePackageNames(vodPackages)
            return CachedMediaEntity(
                mediaKey = mediaKey,
                title = card.title,
                mediaType = if (isShow) MediaType.SHOW.apiValue else MediaType.MOVIE.apiValue,
                tmdbId = card.tmdbId,
                traktId = 0,
                imdbId = card.imdbId.orEmpty(),
                slug = "",
                overview = "",
                posterUrl = card.poster,
                backdropUrl = null,
                releaseYear = card.year ?: 0,
                releaseDate = card.releaseDate.orEmpty(),
                genresCsv = card.genres.joinToString(","),
                contentRating = card.rated.orEmpty(),
                tmdbRating = card.imdb ?: 0.0,
                imdbRating = card.imdb ?: 0.0,
                rtScore = card.rt?.toInt() ?: 0,
                runtimeMinutes = card.runtime ?: 0,
                totalSeasons = card.seasons ?: 0,
                totalEpisodes = 0,
                vodAppsCsv = normalizedApps.joinToString(","),
                qualityBadgesCsv = card.quality.orEmpty(),
                networksCsv = (card.networks + card.services).distinct().joinToString(","),
                deepLinkUrl = null,
                nextAirDate = card.lastAirDate,
                nextEpisodeLabel = null,
                pinnedForOffline = false,
                cachedAtMs = System.currentTimeMillis(),
                isCam = card.isCamRelease,
                normalizedTitle = normalizeSearchTitle(card.title)
            )
        }
    }

    fun toEmberCard(): com.example.ember.EmberCard {
        val isShow = mediaType.equals("show", ignoreCase = true) ||
            mediaType.equals("tv", ignoreCase = true) ||
            mediaKey.startsWith("tv_", ignoreCase = true) ||
            mediaKey.startsWith("show/", ignoreCase = true)
        val normalizedKey = when {
            tmdbId > 0 -> "${if (isShow) "show" else "movie"}/$tmdbId"
            mediaKey.startsWith("tv_") -> "show/${mediaKey.removePrefix("tv_")}"
            mediaKey.startsWith("movie_") -> "movie/${mediaKey.removePrefix("movie_")}"
            else -> mediaKey
        }
        val apps = com.example.model.VodAvailabilityHelper.normalizePackageNames(
            vodAppsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        )
        val hasVod = apps.any {
            com.example.data.repository.VSeeBoxCatalogCrossReferencer.isHeatOrUltraVodApp(it)
        }
        return com.example.ember.EmberCard(
            key = normalizedKey,
            type = if (isShow) "show" else "movie",
            title = title,
            year = releaseYear.takeIf { it > 1900 },
            poster = posterUrl,
            imdb = imdbRating.takeIf { it > 0.0 } ?: tmdbRating.takeIf { it > 0.0 },
            rt = rtScore.takeIf { it > 0 }?.toDouble(),
            rated = contentRating.takeIf { it.isNotBlank() },
            runtime = runtimeMinutes.takeIf { it > 0 },
            seasons = totalSeasons.takeIf { it > 0 },
            imdbId = imdbId.takeIf { it.isNotBlank() },
            genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            networks = networksCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            quality = qualityBadgesCsv.split(",").firstOrNull { it.isNotBlank() },
            isCam = isCam,
            releaseDate = releaseDate.takeIf { it.isNotBlank() },
            lastAirDate = nextAirDate?.takeIf { it.isNotBlank() },
            availableOnVseeBox = hasVod,
            catalogStatus = if (hasVod) {
                com.example.data.repository.VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW
            } else null
        )
    }
}

@Entity(tableName = "cached_episodes")
data class CachedEpisodeEntity(
    @PrimaryKey val id: String,
    val showMediaKey: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val overview: String,
    val airDate: String,
    val runtimeMinutes: Int,
    val stillUrl: String?,
    val voteAverage: Double,
    val cachedAtMs: Long = System.currentTimeMillis(),
    val isSeasonPremiere: Boolean = false,
    val isSeriesPremiere: Boolean = false,
    val isSeasonFinale: Boolean = false,
    val isSeriesFinale: Boolean = false
) {
    fun toEpisodeSummary(): EpisodeSummary = EpisodeSummary(
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        title = title,
        overview = overview,
        airDate = airDate,
        runtimeMinutes = runtimeMinutes,
        stillUrl = stillUrl,
        voteAverage = voteAverage,
        isSeasonPremiere = isSeasonPremiere,
        isSeriesPremiere = isSeriesPremiere,
        isSeasonFinale = isSeasonFinale,
        isSeriesFinale = isSeriesFinale
    )

    companion object {
        fun fromSummary(showMediaKey: String, ep: EpisodeSummary): CachedEpisodeEntity =
            CachedEpisodeEntity(
                id = "${showMediaKey}_s${ep.seasonNumber}_e${ep.episodeNumber}",
                showMediaKey = showMediaKey,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                title = ep.title,
                overview = ep.overview,
                airDate = ep.airDate,
                runtimeMinutes = ep.runtimeMinutes,
                stillUrl = ep.stillUrl,
                voteAverage = ep.voteAverage,
                isSeasonPremiere = ep.isSeasonPremiere,
                isSeriesPremiere = ep.isSeriesPremiere,
                isSeasonFinale = ep.isSeasonFinale,
                isSeriesFinale = ep.isSeriesFinale
            )
    }
}

@Entity(tableName = "offline_sync_ops")
data class OfflineSyncOpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: String,
    val opType: String,
    val payloadJson: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val retryCount: Int = 0
)

@Dao
interface VSeeTrakrDao {
    @Query("SELECT * FROM cached_media ORDER BY cachedAtMs DESC LIMIT 200")
    fun observeAllCachedMedia(): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE (:hideCam = 0 OR isCam = 0) ORDER BY cachedAtMs DESC LIMIT 200")
    fun observeCachedMediaFiltered(hideCam: Boolean): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE pinnedForOffline = 1 ORDER BY cachedAtMs DESC")
    fun observePinnedOfflineMedia(): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getCachedMedia(mediaKey: String): CachedMediaEntity?

    @Query("SELECT * FROM cached_media WHERE title LIKE '%' || :query || '%' ORDER BY imdbRating DESC, tmdbRating DESC LIMIT 60")
    suspend fun searchCachedMedia(query: String): List<CachedMediaEntity>

    @Query(
        """
        SELECT * FROM cached_media
        WHERE (:mediaType IS NULL OR LOWER(mediaType) = LOWER(:mediaType)
               OR (:mediaType = 'show' AND LOWER(mediaType) = 'tv')
               OR (:mediaType = 'tv' AND LOWER(mediaType) = 'show'))
          AND (:hideCam = 0 OR isCam = 0)
          AND (normalizedTitle LIKE '%' || :normalizedQuery || '%' OR title LIKE '%' || :rawQuery || '%')
        ORDER BY
          CASE WHEN normalizedTitle LIKE :normalizedQuery || '%' THEN 0 ELSE 1 END ASC,
          imdbRating DESC,
          tmdbRating DESC,
          cachedAtMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchFullCatalogLocal(
        normalizedQuery: String,
        rawQuery: String = normalizedQuery,
        mediaType: String? = null,
        hideCam: Boolean = false,
        limit: Int = 80
    ): List<CachedMediaEntity>

    @Query("SELECT COUNT(*) FROM cached_media")
    suspend fun countFullCatalogMedia(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedia(items: List<CachedMediaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSingleMedia(item: CachedMediaEntity)

    @Query("UPDATE cached_media SET pinnedForOffline = :pinned WHERE mediaKey = :mediaKey")
    suspend fun setMediaPinnedOffline(mediaKey: String, pinned: Boolean)

    @Query("SELECT * FROM cached_episodes WHERE showMediaKey = :showMediaKey ORDER BY seasonNumber ASC, episodeNumber ASC")
    suspend fun getCachedEpisodes(showMediaKey: String): List<CachedEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<CachedEpisodeEntity>)

    @Query("SELECT COUNT(*) FROM offline_sync_ops WHERE userId = :userId")
    fun observePendingSyncCount(userId: String): Flow<Int>

    @Query("SELECT * FROM offline_sync_ops WHERE userId = :userId ORDER BY createdAtMs ASC")
    suspend fun getPendingSyncOps(userId: String): List<OfflineSyncOpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueSyncOp(op: OfflineSyncOpEntity): Long

    @Query("DELETE FROM offline_sync_ops WHERE id = :id")
    suspend fun deleteSyncOp(id: Long)

    @Query("UPDATE offline_sync_ops SET retryCount = retryCount + 1 WHERE id = :id")
    suspend fun incrementRetry(id: Long)
}

@Database(
    entities = [
        CachedMediaEntity::class,
        CachedEpisodeEntity::class,
        OfflineSyncOpEntity::class,
        MovieWatchProgressEntity::class,
        EpisodeWatchProgressEntity::class,
        OmdbCacheEntity::class,
        SyncedWatchlistEntity::class,
        SyncedWatchlistItemEntity::class,
        TmdbPosterCacheEntity::class,
        UserProfileEntity::class,
        PendingScrobbleEntity::class
    ],
    version = 10,
    exportSchema = false
)
abstract class VSeeTrakrDatabase : RoomDatabase() {
    abstract fun dao(): VSeeTrakrDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun omdbCacheDao(): OmdbCacheDao
    abstract fun syncedWatchlistDao(): SyncedWatchlistDao
    abstract fun tmdbPosterCacheDao(): TmdbPosterCacheDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun pendingScrobbleDao(): PendingScrobbleDao

    companion object {
        @Volatile
        private var INSTANCE: VSeeTrakrDatabase? = null

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `movie_watch_progress` (
                        `mediaKey` TEXT NOT NULL,
                        `tmdbId` INTEGER NOT NULL,
                        `traktId` INTEGER NOT NULL,
                        `imdbId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `releaseDate` TEXT,
                        `runtimeMinutes` INTEGER NOT NULL,
                        `progress` REAL NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `lastWatchedAtMs` INTEGER,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_movie_watch_progress_tmdbId` ON `movie_watch_progress` (`tmdbId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_movie_watch_progress_imdbId` ON `movie_watch_progress` (`imdbId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_movie_watch_progress_updatedAtMs` ON `movie_watch_progress` (`updatedAtMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episode_watch_progress` (
                        `episodeKey` TEXT NOT NULL,
                        `showMediaKey` TEXT NOT NULL,
                        `showTmdbId` INTEGER NOT NULL,
                        `showImdbId` TEXT NOT NULL,
                        `seasonNumber` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `overview` TEXT NOT NULL,
                        `airDate` TEXT,
                        `isAvailable` INTEGER NOT NULL,
                        `runtimeMinutes` INTEGER NOT NULL,
                        `stillUrl` TEXT,
                        `voteAverage` REAL NOT NULL,
                        `progress` REAL NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `lastWatchedAtMs` INTEGER,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`episodeKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episode_watch_progress_showMediaKey` ON `episode_watch_progress` (`showMediaKey`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_episode_watch_progress_showMediaKey_seasonNumber_episodeNumber` ON `episode_watch_progress` (`showMediaKey`, `seasonNumber`, `episodeNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episode_watch_progress_showMediaKey_isWatched_isAvailable_airDate` ON `episode_watch_progress` (`showMediaKey`, `isWatched`, `isAvailable`, `airDate`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `omdb_cache` (
                        `imdbId` TEXT NOT NULL,
                        `imdbRating` TEXT NOT NULL,
                        `imdbVotes` TEXT NOT NULL,
                        `metascore` TEXT NOT NULL,
                        `rottenTomatoes` TEXT NOT NULL,
                        `rated` TEXT NOT NULL,
                        `runtime` TEXT NOT NULL,
                        `year` TEXT NOT NULL,
                        `plot` TEXT NOT NULL,
                        `cachedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`imdbId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_omdb_cache_cachedAtMs` ON `omdb_cache` (`cachedAtMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `synced_watchlists` (
                        `watchlistId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `traktListId` TEXT NOT NULL,
                        `traktSlug` TEXT NOT NULL,
                        `isVipList` INTEGER NOT NULL,
                        `showOnHome` INTEGER NOT NULL,
                        `homeOrder` INTEGER NOT NULL,
                        `itemCount` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`watchlistId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlists_showOnHome_homeOrder` ON `synced_watchlists` (`showOnHome`, `homeOrder`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlists_traktListId` ON `synced_watchlists` (`traktListId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `synced_watchlist_items` (
                        `entryKey` TEXT NOT NULL,
                        `watchlistId` TEXT NOT NULL,
                        `mediaKey` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `year` INTEGER NOT NULL,
                        `tmdbId` INTEGER NOT NULL,
                        `traktId` INTEGER NOT NULL,
                        `imdbId` TEXT NOT NULL,
                        `posterUrl` TEXT,
                        `backdropUrl` TEXT,
                        `rating` REAL NOT NULL,
                        `position` INTEGER NOT NULL,
                        `addedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`entryKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlist_items_watchlistId` ON `synced_watchlist_items` (`watchlistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlist_items_mediaKey` ON `synced_watchlist_items` (`mediaKey`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_synced_watchlist_items_watchlistId_mediaKey` ON `synced_watchlist_items` (`watchlistId`, `mediaKey`)")
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tmdb_poster_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `tmdbId` INTEGER NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `imdbId` TEXT NOT NULL,
                        `posterUrl` TEXT NOT NULL,
                        `backdropUrl` TEXT,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tmdb_poster_cache_tmdbId_mediaType` ON `tmdb_poster_cache` (`tmdbId`, `mediaType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tmdb_poster_cache_imdbId` ON `tmdb_poster_cache` (`imdbId`)")
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_media` ADD COLUMN `isCam` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `isCam` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `isSeasonPremiere` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `isSeriesPremiere` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `isSeasonFinale` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `isSeriesFinale` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_episodes` ADD COLUMN `isSeasonPremiere` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_episodes` ADD COLUMN `isSeriesPremiere` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_episodes` ADD COLUMN `isSeasonFinale` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_episodes` ADD COLUMN `isSeriesFinale` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Version 5 -> 6: Adds `user_profiles` table, seeds default "Primary" profile (`prof_main`),
         * and migrates all existing watchlists, movie progress, and episode progress rows to `prof_main`.
         */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `avatarColorHex` TEXT NOT NULL,
                        `avatarInitials` TEXT NOT NULL,
                        `pinCode` TEXT,
                        `isKidsProfile` INTEGER NOT NULL,
                        `askOnStartup` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_profiles_createdAtMs` ON `user_profiles` (`createdAtMs`)")

                val nowMs = System.currentTimeMillis()
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `user_profiles`
                    (`id`, `name`, `avatarColorHex`, `avatarInitials`, `pinCode`, `isKidsProfile`, `askOnStartup`, `createdAtMs`)
                    VALUES ('${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID}', '${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_NAME}', '${UserProfileEntity.DEFAULT_PRIMARY_COLOR_HEX}', 'P', NULL, 0, 0, $nowMs)
                    """.trimIndent()
                )

                db.execSQL("ALTER TABLE `movie_watch_progress` ADD COLUMN `profileId` TEXT NOT NULL DEFAULT '${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID}'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_movie_watch_progress_profileId` ON `movie_watch_progress` (`profileId`)")

                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `profileId` TEXT NOT NULL DEFAULT '${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID}'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episode_watch_progress_profileId` ON `episode_watch_progress` (`profileId`)")

                db.execSQL("ALTER TABLE `synced_watchlists` ADD COLUMN `profileId` TEXT NOT NULL DEFAULT '${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID}'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlists_profileId` ON `synced_watchlists` (`profileId`)")
            }
        }

        /**
         * Version 6 -> 7: Adds auto-generated seasonal item tracking (`isAutoGenerated`, `seasonKey`)
         * and normalized metadata (`genresCsv`, `releaseDate`) to `synced_watchlist_items` so
         * auto-refreshing watchlists can replace seasonal picks while preserving manually added titles.
         */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `isAutoGenerated` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `seasonKey` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `genresCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `releaseDate` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * Version 7 -> 8: Adds offline-first `pending_scrobbles` outbox table, explicit
         * `unwatchedAtMs` progress tombstones, email-scoped `ownerEmail` + soft-delete/removal
         * tombstones on watchlists/items, and profile `accountEmail` / `linkedTraktAccount` metadata.
         */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `movie_watch_progress` ADD COLUMN `unwatchedAtMs` INTEGER")
                db.execSQL("ALTER TABLE `episode_watch_progress` ADD COLUMN `unwatchedAtMs` INTEGER")

                db.execSQL("ALTER TABLE `synced_watchlists` ADD COLUMN `ownerEmail` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `synced_watchlists` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `synced_watchlists` ADD COLUMN `sourceListIdsJson` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlists_ownerEmail` ON `synced_watchlists` (`ownerEmail`)")

                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `isRemoved` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `synced_watchlist_items` ADD COLUMN `updatedAtMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `synced_watchlist_items` SET `updatedAtMs` = `addedAtMs` WHERE `updatedAtMs` = 0")

                db.execSQL("ALTER TABLE `user_profiles` ADD COLUMN `accountEmail` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `user_profiles` ADD COLUMN `linkedTraktAccount` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `user_profiles` ADD COLUMN `updatedAtMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `user_profiles` SET `updatedAtMs` = `createdAtMs` WHERE `updatedAtMs` = 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_scrobbles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `ownerEmail` TEXT NOT NULL,
                        `target` TEXT NOT NULL,
                        `opType` TEXT NOT NULL,
                        `canonicalKey` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `retryCount` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_profileId` ON `pending_scrobbles` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_target` ON `pending_scrobbles` (`target`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_createdAtMs` ON `pending_scrobbles` (`createdAtMs`)")
            }
        }

        /**
         * Version 8 -> 9: Adds composite query indexes accelerating 20%+ Continue Watching
         * queries, profile/email watchlist queries, and filtered Full Catalog cache hydration.
         */
        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_movie_watch_progress_profileId_isWatched_progress` ON `movie_watch_progress` (`profileId`, `isWatched`, `progress`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episode_watch_progress_profileId_isWatched_progress` ON `episode_watch_progress` (`profileId`, `isWatched`, `progress`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_synced_watchlists_profileId_ownerEmail_isDeleted` ON `synced_watchlists` (`profileId`, `ownerEmail`, `isDeleted`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_mediaType_isCam_cachedAtMs` ON `cached_media` (`mediaType`, `isCam`, `cachedAtMs`)")
            }
        }

        /**
         * Version 9 -> 10: Adds normalized local search column and composite `(tmdbId, mediaType)`
         * + `(mediaType, normalizedTitle)` indexes on `cached_media` to power fast off-main-thread
         * Full Catalog local search and Heat VOD / VOD Ultra availability verification.
         */
        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_media` ADD COLUMN `normalizedTitle` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `cached_media` SET `normalizedTitle` = LOWER(TRIM(`title`)) WHERE `normalizedTitle` = ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_tmdbId_mediaType` ON `cached_media` (`tmdbId`, `mediaType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_mediaType_normalizedTitle` ON `cached_media` (`mediaType`, `normalizedTitle`)")
            }
        }

        fun getInstance(context: Context): VSeeTrakrDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VSeeTrakrDatabase::class.java,
                    "vseetrakr_cache.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10
                    )
                    .addCallback(object : Callback() {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            super.onCreate(db)
                            val nowMs = System.currentTimeMillis()
                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO `user_profiles`
                                (`id`, `name`, `avatarColorHex`, `avatarInitials`, `pinCode`, `isKidsProfile`, `askOnStartup`, `createdAtMs`, `accountEmail`, `linkedTraktAccount`, `updatedAtMs`)
                                VALUES ('${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID}', '${UserProfileEntity.DEFAULT_PRIMARY_PROFILE_NAME}', '${UserProfileEntity.DEFAULT_PRIMARY_COLOR_HEX}', 'P', NULL, 0, 0, $nowMs, '', '', $nowMs)
                                """.trimIndent()
                            )
                        }
                    })
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
