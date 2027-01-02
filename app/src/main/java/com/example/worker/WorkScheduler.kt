package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.TmdbApi
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.WatchOnVseeBoxApi
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.MediaHubRepository
import com.example.ember.EmberApi
import com.example.ember.EmberCard
import com.example.ember.EmberSession
import com.example.ember.EmberWatchedStore
import com.example.model.MediaType
import com.example.model.VodTitle
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private fun safeWorkManager(context: Context): WorkManager? = try {
    WorkManager.getInstance(context)
} catch (_: IllegalStateException) {
    try {
        WorkManager.initialize(context, Configuration.Builder().build())
        WorkManager.getInstance(context)
    } catch (_: Throwable) {
        null
    }
}

object NotificationHelper {
    const val CHANNEL_EPISODES = "vseetrakr_episodes"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_EPISODES,
                context.getString(R.string.episode_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.episode_channel_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun postEpisodeAlert(context: Context, title: String, episodeLabel: String, notificationId: Int) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_EPISODES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("New Episode: $title")
            .setContentText("$episodeLabel is ready to stream on vSeeBox")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }
}

class WatchCompletionWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val traktId = inputData.getInt("trakt_id", -1)
        val tmdbId = inputData.getInt("tmdb_id", -1)
        val isTvShow = inputData.getBoolean("is_tv_show", false)
        val season = inputData.getInt("season", 1)
        val episode = inputData.getInt("episode", 1)
        val title = inputData.getString("title") ?: ""
        val mediaKey = inputData.getString("media_key") ?: ""
        val emberCardKey = inputData.getString("ember_card_key") ?: ""
        val profileId = inputData.getString("profile_id") ?: "prof_main"

        val prefs = UserPreferencesDataStore(applicationContext)
        val db = VSeeTrakrDatabase.getInstance(applicationContext)
        val watchProgressRepo = com.example.data.repository.WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs,
            appContext = applicationContext,
            onEnqueueSync = { _, _, _, _, _, _, _, _, _, _ -> /* handled inline below */ }
        )
        val threshold = prefs.getWatchedThreshold()
        var isUnreleased = false
        if (mediaKey.isNotBlank()) {
            if (isTvShow && season >= 0 && episode > 0) {
                val epKey = com.example.data.local.EpisodeWatchProgressEntity.buildKey(mediaKey, season, episode)
                val existingEp = db.watchProgressDao().getEpisode(epKey)
                isUnreleased = com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(existingEp?.airDate)
                if (!isUnreleased) {
                    watchProgressRepo.recordEpisodeProgress(
                        showMediaKey = mediaKey,
                        seasonNumber = season,
                        episodeNumber = episode,
                        progress = maxOf(threshold, 0.95f),
                        showTmdbId = tmdbId.coerceAtLeast(0),
                        title = title,
                        traktId = traktId.coerceAtLeast(0),
                        emberCardKey = emberCardKey
                    )
                }
            } else {
                val existingMovie = db.watchProgressDao().getMovieProgress(mediaKey)
                isUnreleased = com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(existingMovie?.releaseDate)
                if (!isUnreleased) {
                    watchProgressRepo.recordMovieProgress(
                        mediaKey = mediaKey,
                        progress = maxOf(threshold, 0.95f),
                        tmdbId = tmdbId.coerceAtLeast(0),
                        traktId = traktId.coerceAtLeast(0),
                        title = title,
                        emberCardKey = emberCardKey
                    )
                }
            }
        }
        if (isUnreleased) {
            return Result.success()
        }

        val traktActive = prefs.isTraktActive()
        val traktHub = TraktHubManager(TraktAuthManager(prefs))
        val traktStatus = if (traktActive && (traktId > 0 || tmdbId > 0)) {
            traktHub.sendScrobbleDetailed(
                action = "stop",
                isTvShow = isTvShow,
                traktId = traktId,
                tmdbId = tmdbId,
                season = if (isTvShow) season else null,
                episode = if (isTvShow) episode else null,
                progress = (threshold * 100.0).coerceIn(80.0, 100.0)
            )
        } else {
            com.example.data.remote.TraktWriteStatus.SKIPPED_INACTIVE
        }

        // Only mark watched locally and on Watch on vSeeBox once configured threshold of runtime has elapsed
        if (isTvShow && emberCardKey.isNotBlank() && season >= 0 && episode > 0) {
            EmberWatchedStore.markLocal(applicationContext, emberCardKey, season, episode)
            runCatching {
                val session = EmberSession(applicationContext)
                if (session.token != null) {
                    val emberApi = EmberApi(session = session)
                    emberApi.markWatched(
                        card = EmberCard(key = emberCardKey, type = "show", title = title),
                        season = season,
                        episode = episode
                    )
                }
            }
        }

        val uid = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(applicationContext)?.currentUser?.uid
        if (!uid.isNullOrBlank() && mediaKey.isNotBlank()) {
            val firestoreRepo = FirestoreSyncRepository(applicationContext)
            val vod = VodTitle(
                mediaKey = mediaKey,
                title = title,
                mediaType = if (isTvShow) MediaType.SHOW else MediaType.MOVIE,
                tmdbId = tmdbId.coerceAtLeast(0),
                traktId = traktId.coerceAtLeast(0)
            )
            firestoreRepo.upsertWatchedRecord(
                profileId = profileId,
                title = vod,
                watchedCompleted = !isTvShow,
                progressPercent = 100,
                lastSeason = if (isTvShow) season else 0,
                lastEpisode = if (isTvShow) episode else 0
            )
            if (isTvShow) {
                firestoreRepo.setEpisodeWatched(
                    profileId = profileId,
                    showMediaKey = mediaKey,
                    tmdbShowId = tmdbId.coerceAtLeast(0),
                    seasonNumber = season,
                    episodeNumber = episode,
                    episodeTitle = "Episode $episode",
                    watched = true
                )
            }
            val scopedMediaKey = com.example.data.local.UserProfileEntity.scopeKey(
                profileId,
                com.example.data.local.UserProfileEntity.unscopeKey(profileId, mediaKey)
            )
            val nowMs = System.currentTimeMillis()
            val episodesJson = if (isTvShow) {
                com.example.data.repository.TraktListSyncRepository.serializeEpisodesProgress(
                    db.watchProgressDao().getShowEpisodes(scopedMediaKey)
                )
            } else {
                "[]"
            }
            val summary = if (isTvShow) {
                watchProgressRepo.getShowWatchSummary(scopedMediaKey)
            } else {
                watchProgressRepo.getMovieWatchSummary(scopedMediaKey)
            }
            firestoreRepo.upsertCloudProgress(
                com.example.data.repository.CloudProgressDoc(
                    mediaKey = com.example.data.local.UserProfileEntity.unscopeKey(profileId, mediaKey),
                    mediaType = if (isTvShow) "SHOW" else "MOVIE",
                    tmdbId = tmdbId.coerceAtLeast(0),
                    traktId = traktId.coerceAtLeast(0),
                    title = title,
                    progress = summary.progressFraction,
                    percentComplete = summary.percentComplete,
                    isWatched = summary.isWatched,
                    lastWatchedAtMs = summary.lastWatchedAtMs ?: nowMs,
                    episodesJson = episodesJson,
                    updatedAtMs = nowMs,
                    profileId = profileId
                )
            )
        }
        return if (traktStatus == com.example.data.remote.TraktWriteStatus.RETRYABLE_FAILURE) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        const val WATCHED_THRESHOLD_FRACTION = 0.85
        const val WATCHED_THRESHOLD_PERCENT = 85.0
        private const val UNIQUE_WORK_NAME = "vseetrakr_90_pct_scrobble"

        fun calculateAutoWatchDelayMs(
            runtimeMinutes: Int,
            thresholdFraction: Double = WATCHED_THRESHOLD_FRACTION
        ): Long =
            (runtimeMinutes * 60 * 1000L * thresholdFraction.coerceIn(0.5, 1.0))
                .toLong()
                .coerceAtLeast(10_000L)

        fun scheduleAt90Percent(
            context: Context,
            item: VodTitle,
            profileId: String,
            runtimeMinutes: Int,
            season: Int? = null,
            episode: Int? = null,
            emberCardKey: String = "",
            thresholdFraction: Double = WATCHED_THRESHOLD_FRACTION
        ) {
            val delayMs = calculateAutoWatchDelayMs(runtimeMinutes, thresholdFraction)
            val data = workDataOf(
                "trakt_id" to item.traktId,
                "tmdb_id" to item.tmdbId,
                "is_tv_show" to (item.mediaType == MediaType.SHOW),
                "season" to (season ?: 1),
                "episode" to (episode ?: 1),
                "title" to item.title,
                "media_key" to item.mediaKey,
                "ember_card_key" to emberCardKey,
                "profile_id" to profileId
            )
            // No NetworkType.CONNECTED requirement: local Room elapsed-time completion timer must fire
            // reliably offline and without Trakt or Accessibility; cloud/Trakt pushes sync when online.
            val request = OneTimeWorkRequestBuilder<WatchCompletionWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(data)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            safeWorkManager(context)?.enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun scheduleAt90PercentForEmber(
            context: Context,
            card: EmberCard,
            runtimeMinutes: Int,
            traktId: Int = 0,
            season: Int? = null,
            episode: Int? = null,
            thresholdFraction: Double = WATCHED_THRESHOLD_FRACTION
        ) {
            val vod = VodTitle(
                mediaKey = if (card.isShow) "tv_${card.tmdbId}" else "movie_${card.tmdbId}",
                title = card.title,
                mediaType = if (card.isShow) MediaType.SHOW else MediaType.MOVIE,
                releaseYear = card.year ?: 0,
                tmdbId = card.tmdbId,
                traktId = traktId.coerceAtLeast(0)
            )
            scheduleAt90Percent(
                context = context,
                item = vod,
                profileId = "prof_main",
                runtimeMinutes = runtimeMinutes,
                season = season,
                episode = episode,
                emberCardKey = card.key,
                thresholdFraction = thresholdFraction
            )
        }

        fun cancelPending(context: Context) {
            safeWorkManager(context)?.cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

/**
 * Background WorkManager worker triggered whenever a movie, episode, or whole season
 * reaches the watched threshold or is manually toggled. Updates Trakt.tv, Watch on vSeeBox,
 * and Cloud Firestore (`users/{uid}/progress/{mediaKey}`).
 */
class WatchProgressSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val mediaKey = inputData.getString("media_key").orEmpty()
        if (mediaKey.isBlank()) return Result.success()
        val isShow = inputData.getBoolean("is_show", false)
        val season = inputData.getInt("season", 0)
        val episode = inputData.getInt("episode", 0) // -1 indicates full season toggle
        val watched = inputData.getBoolean("watched", false)
        val progress = inputData.getFloat("progress", if (watched) 1f else 0f)
        val tmdbId = inputData.getInt("tmdb_id", 0)
        val traktId = inputData.getInt("trakt_id", 0)
        val title = inputData.getString("title").orEmpty()
        val emberCardKey = inputData.getString("ember_card_key").orEmpty()
        val scrobbleAction = inputData.getString("scrobble_action").orEmpty().lowercase()
        val explicitProgressPercent = inputData.getDouble("progress_percent", -1.0)
        val effectivePercent = if (explicitProgressPercent >= 0.0) {
            explicitProgressPercent.coerceIn(0.0, 100.0)
        } else {
            (progress.toDouble() * 100.0).coerceIn(0.0, 100.0)
        }

        val prefs = UserPreferencesDataStore(applicationContext)
        val db = VSeeTrakrDatabase.getInstance(applicationContext)
        val traktActive = prefs.isTraktActive()
        val traktHub = TraktHubManager(TraktAuthManager(prefs))

        // 1. Optional Trakt.tv sync (skipped completely unless isTraktActive == true)
        if (traktActive && (traktId > 0 || tmdbId > 0)) {
            runCatching {
                when {
                    scrobbleAction == "pause" -> {
                        traktHub.sendScrobble(
                            action = "pause",
                            isTvShow = isShow,
                            traktId = traktId,
                            tmdbId = tmdbId,
                            season = if (isShow && season >= 0) season else null,
                            episode = if (isShow && episode > 0) episode else null,
                            progress = effectivePercent.coerceIn(5.0, 99.0)
                        )
                    }
                    scrobbleAction == "stop" -> {
                        traktHub.sendScrobble(
                            action = "stop",
                            isTvShow = isShow,
                            traktId = traktId,
                            tmdbId = tmdbId,
                            season = if (isShow && season >= 0) season else null,
                            episode = if (isShow && episode > 0) episode else null,
                            progress = effectivePercent.coerceIn(80.0, 100.0)
                        )
                    }
                    isShow && episode < 0 -> {
                        if (watched) {
                            traktHub.markAsWatched(
                                isTvShow = true,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                fullSeasonNumber = season
                            )
                        } else {
                            traktHub.removeFromHistory(
                                isTvShow = true,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                fullSeasonNumber = season
                            )
                        }
                    }
                    isShow && episode > 0 -> {
                        if (watched) {
                            traktHub.markAsWatched(
                                isTvShow = true,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                season = season,
                                episode = episode
                            )
                        } else if (progress > 0f) {
                            traktHub.sendScrobble(
                                action = "pause",
                                isTvShow = true,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                season = season,
                                episode = episode,
                                progress = effectivePercent.coerceIn(1.0, 99.0)
                            )
                        } else {
                            traktHub.removeFromHistory(
                                isTvShow = true,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                season = season,
                                episode = episode
                            )
                        }
                    }
                    !isShow -> {
                        if (watched) {
                            traktHub.markAsWatched(isTvShow = false, traktId = traktId, tmdbId = tmdbId)
                        } else if (progress > 0f) {
                            traktHub.sendScrobble(
                                action = "pause",
                                isTvShow = false,
                                traktId = traktId,
                                tmdbId = tmdbId,
                                season = null,
                                episode = null,
                                progress = effectivePercent.coerceIn(1.0, 99.0)
                            )
                        } else {
                            traktHub.removeFromHistory(isTvShow = false, traktId = traktId, tmdbId = tmdbId)
                        }
                    }
                }
            }
        }

        // 2. Watch on vSeeBox (Ember) sync
        if (emberCardKey.isNotBlank()) {
            runCatching {
                val session = EmberSession(applicationContext)
                if (session.token != null) {
                    val emberApi = EmberApi(session = session)
                    val card = EmberCard(key = emberCardKey, type = if (isShow) "show" else "movie", title = title)
                    if (isShow && episode > 0) {
                        if (watched) emberApi.markWatched(card, season, episode)
                        else emberApi.unmarkWatched(card, season, episode)
                    } else if (!isShow) {
                        if (watched) emberApi.markWatched(card, 0, 0)
                        else emberApi.unmarkWatched(card, 0, 0)
                    }
                }
            }
        }

        // 3. Cloud Firestore (`users/{uid}/profiles/{profileId}/progress/{mediaKey}`) sync when signed in with Google
        val uid = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(applicationContext)?.currentUser?.uid
        if (!uid.isNullOrBlank()) {
            runCatching {
                val firestoreRepo = FirestoreSyncRepository(applicationContext)
                val watchRepo = com.example.data.repository.WatchProgressRepository(
                    dao = db.watchProgressDao(),
                    prefs = prefs
                )
                val activeProfileId = runCatching { prefs.getActiveProfileId() }
                    .getOrDefault(com.example.data.local.UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                val unscopedKey = com.example.data.local.UserProfileEntity.unscopeKey(activeProfileId, mediaKey)
                val scopedMediaKey = com.example.data.local.UserProfileEntity.scopeKey(activeProfileId, unscopedKey)
                val nowMs = System.currentTimeMillis()
                if (isShow) {
                    val eps = db.watchProgressDao().getShowEpisodes(scopedMediaKey)
                    val summary = watchRepo.computeShowSummary(scopedMediaKey, eps)
                    firestoreRepo.upsertCloudProgress(
                        com.example.data.repository.CloudProgressDoc(
                            mediaKey = unscopedKey,
                            mediaType = "SHOW",
                            tmdbId = tmdbId.coerceAtLeast(0),
                            traktId = traktId.coerceAtLeast(0),
                            title = title,
                            progress = summary.progressFraction,
                            percentComplete = summary.percentComplete,
                            isWatched = summary.isWatched,
                            lastWatchedAtMs = summary.lastWatchedAtMs,
                            episodesJson = com.example.data.repository.TraktListSyncRepository.serializeEpisodesProgress(eps),
                            updatedAtMs = nowMs,
                            profileId = activeProfileId
                        )
                    )
                } else {
                    val movie = db.watchProgressDao().getMovieProgress(scopedMediaKey)
                    val summary = watchRepo.computeMovieSummary(scopedMediaKey, movie)
                    firestoreRepo.upsertCloudProgress(
                        com.example.data.repository.CloudProgressDoc(
                            mediaKey = unscopedKey,
                            mediaType = "MOVIE",
                            tmdbId = tmdbId.coerceAtLeast(0),
                            traktId = traktId.coerceAtLeast(0),
                            imdbId = movie?.imdbId.orEmpty(),
                            title = title.ifBlank { movie?.title.orEmpty() },
                            progress = summary.progressFraction,
                            percentComplete = summary.percentComplete,
                            isWatched = summary.isWatched,
                            lastWatchedAtMs = summary.lastWatchedAtMs,
                            episodesJson = "[]",
                            updatedAtMs = movie?.updatedAtMs ?: nowMs,
                            profileId = activeProfileId,
                            unwatchedAtMs = movie?.unwatchedAtMs
                        )
                    )
                }
            }
        }
        return Result.success()
    }

    companion object {
        fun enqueueSync(
            context: Context,
            mediaKey: String,
            isShow: Boolean,
            seasonNumber: Int,
            episodeNumber: Int,
            watched: Boolean,
            progress: Float,
            tmdbId: Int,
            traktId: Int,
            title: String,
            emberCardKey: String
        ) {
            val data = workDataOf(
                "media_key" to mediaKey,
                "is_show" to isShow,
                "season" to seasonNumber,
                "episode" to episodeNumber,
                "watched" to watched,
                "progress" to progress,
                "tmdb_id" to tmdbId,
                "trakt_id" to traktId,
                "title" to title,
                "ember_card_key" to emberCardKey
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<WatchProgressSyncWorker>()
                .setInputData(data)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            safeWorkManager(context)?.enqueueUniqueWork(
                "vseetrakr_progress_sync_${mediaKey}_s${seasonNumber}_e${episodeNumber}",
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        fun scrobbleWorkName(mediaKey: String, seasonNumber: Int, episodeNumber: Int): String =
            "vseetrakr_scrobble_${mediaKey}_s${seasonNumber}_e${episodeNumber}"

        /**
         * Enqueues a deduplicated WorkManager task sending `POST /scrobble/pause` with exact
         * [progressPercent] (`5.0..99.0`) to Trakt and syncing partial progress to Firestore.
         */
        fun enqueueScrobblePause(
            context: Context,
            mediaKey: String,
            isShow: Boolean,
            seasonNumber: Int,
            episodeNumber: Int,
            progressPercent: Double,
            tmdbId: Int,
            traktId: Int,
            title: String,
            emberCardKey: String
        ): Boolean {
            val clampedPct = progressPercent.coerceIn(5.0, 99.0)
            val data = workDataOf(
                "media_key" to mediaKey,
                "is_show" to isShow,
                "season" to seasonNumber,
                "episode" to episodeNumber,
                "watched" to false,
                "progress" to (clampedPct / 100.0).toFloat(),
                "progress_percent" to clampedPct,
                "scrobble_action" to "pause",
                "tmdb_id" to tmdbId,
                "trakt_id" to traktId,
                "title" to title,
                "ember_card_key" to emberCardKey
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<WatchProgressSyncWorker>()
                .setInputData(data)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            val wm = safeWorkManager(context) ?: return false
            wm.enqueueUniqueWork(
                scrobbleWorkName(mediaKey, seasonNumber, episodeNumber),
                ExistingWorkPolicy.REPLACE,
                req
            )
            return true
        }

        /**
         * Enqueues a deduplicated WorkManager task sending `POST /scrobble/stop` with exact
         * [progressPercent] (`>= watchedThreshold * 100`) to Trakt and syncing watched completion to Firestore.
         */
        fun enqueueScrobbleStop(
            context: Context,
            mediaKey: String,
            isShow: Boolean,
            seasonNumber: Int,
            episodeNumber: Int,
            progressPercent: Double,
            tmdbId: Int,
            traktId: Int,
            title: String,
            emberCardKey: String
        ): Boolean {
            val clampedPct = progressPercent.coerceIn(80.0, 100.0)
            val data = workDataOf(
                "media_key" to mediaKey,
                "is_show" to isShow,
                "season" to seasonNumber,
                "episode" to episodeNumber,
                "watched" to true,
                "progress" to (clampedPct / 100.0).toFloat(),
                "progress_percent" to clampedPct,
                "scrobble_action" to "stop",
                "tmdb_id" to tmdbId,
                "trakt_id" to traktId,
                "title" to title,
                "ember_card_key" to emberCardKey
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<WatchProgressSyncWorker>()
                .setInputData(data)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            val wm = safeWorkManager(context) ?: return false
            wm.enqueueUniqueWork(
                scrobbleWorkName(mediaKey, seasonNumber, episodeNumber),
                ExistingWorkPolicy.REPLACE,
                req
            )
            return true
        }
    }
}

/**
 * Periodic/on-demand worker keeping Trakt personal/VIP lists and Firestore watchlists synchronized.
 */
class CloudTraktSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = UserPreferencesDataStore(applicationContext)
        val db = VSeeTrakrDatabase.getInstance(applicationContext)
        val traktAuth = TraktAuthManager(prefs)
        val traktHub = TraktHubManager(traktAuth)
        val watchRepo = com.example.data.repository.WatchProgressRepository(
            dao = db.watchProgressDao(),
            prefs = prefs
        )
        val firestoreRepo = runCatching { FirestoreSyncRepository(applicationContext) }.getOrNull()
        val syncRepo = com.example.data.repository.TraktListSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchRepo,
            traktHub = traktHub,
            firestoreRepo = firestoreRepo
        )
        if (prefs.isTraktActive()) {
            val activeProfileId = runCatching { prefs.getActiveProfileId() }
                .getOrDefault(com.example.data.local.UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
            val activeOwnerEmail = runCatching { prefs.getActiveAccountEmail() }.getOrDefault("")
            runCatching {
                syncRepo.pullTraktListsIntoLocalAndCloud(
                    profileId = activeProfileId,
                    ownerEmail = activeOwnerEmail
                )
            }
        }
        runCatching {
            val metadataRepo = com.example.data.repository.MetadataRepository(
                omdbCacheDao = db.omdbCacheDao(),
                posterCacheDao = db.tmdbPosterCacheDao()
            )
            val seasonalRepo = com.example.data.repository.SeasonalWatchlistSyncRepository(
                watchlistDao = db.syncedWatchlistDao(),
                metadataRepo = metadataRepo
            )
            val hideCam = prefs.hideCamFlow.first()
            seasonalRepo.refreshSeasonalWatchlist(hideCam = hideCam)
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "vseetrakr_cloud_trakt_sync"

        fun enqueueNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<CloudTraktSyncWorker>()
                .setConstraints(constraints)
                .build()
            safeWorkManager(context)?.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/**
 * Periodic & on-demand worker that auto-refreshes the Seasonal Picks watchlist from TMDB
 * for the active season while preserving all manually added items.
 */
class SeasonalWatchlistSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = UserPreferencesDataStore(applicationContext)
        val db = VSeeTrakrDatabase.getInstance(applicationContext)
        val metadataRepo = com.example.data.repository.MetadataRepository(
            omdbCacheDao = db.omdbCacheDao(),
            posterCacheDao = db.tmdbPosterCacheDao()
        )
        val seasonalRepo = com.example.data.repository.SeasonalWatchlistSyncRepository(
            watchlistDao = db.syncedWatchlistDao(),
            metadataRepo = metadataRepo
        )
        val hideCam = runCatching { prefs.hideCamFlow.first() }.getOrDefault(true)
        val activeProfileId = runCatching { prefs.activeProfileIdFlow.first() }
            .getOrDefault(com.example.data.local.UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
        val result = runCatching {
            seasonalRepo.refreshSeasonalWatchlist(
                hideCam = hideCam,
                profileId = activeProfileId
            )
        }.getOrNull() ?: return Result.retry()

        return Result.success(
            workDataOf(
                "season_key" to result.seasonKey,
                "total_items" to result.totalItems,
                "manual_preserved" to result.manualPreservedCount
            )
        )
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "vseetrakr_seasonal_watchlist_periodic"
        private const val ONETIME_WORK_NAME = "vseetrakr_seasonal_watchlist_now"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<SeasonalWatchlistSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            safeWorkManager(context)?.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SeasonalWatchlistSyncWorker>()
                .setConstraints(constraints)
                .build()
            safeWorkManager(context)?.enqueueUniqueWork(
                ONETIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}

class EpisodeReleaseWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = UserPreferencesDataStore(applicationContext)
        if (!prefs.notificationsEnabledFlow.first()) return Result.success()

        val tmdbApi = TmdbApi()
        if (!tmdbApi.isConfigured()) return Result.success()

        val dao = VSeeTrakrDatabase.getInstance(applicationContext).dao()
        val trackedShows = dao.observeAllCachedMedia().first()
            .filter { it.mediaType == MediaType.SHOW.apiValue && it.tmdbId > 0 }
            .take(15)

        if (trackedShows.isEmpty()) return Result.success()

        val lastKnownJson = JSONObject(prefs.getLastKnownEpisodesJson())
        var alerted = 0
        trackedShows.forEach { show ->
            val detail = tmdbApi.fetchTvDetails(show.tmdbId) ?: return@forEach
            val latestLabel = detail.first.nextEpisodeLabel ?: return@forEach
            val prevLabel = lastKnownJson.optString(show.mediaKey)
            if (prevLabel.isNotBlank() && prevLabel != latestLabel && latestLabel.startsWith("Latest")) {
                NotificationHelper.postEpisodeAlert(
                    applicationContext,
                    show.title,
                    latestLabel,
                    show.tmdbId
                )
                alerted++
            }
            lastKnownJson.put(show.mediaKey, latestLabel)
        }
        prefs.saveLastKnownEpisodesJson(lastKnownJson.toString())
        return Result.success(workDataOf("alerts_sent" to alerted))
    }

    companion object {
        private const val PERIODIC_WORK = "vseetrakr_episode_release_check"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<EpisodeReleaseWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            safeWorkManager(context)?.enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}

class OfflineSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = UserPreferencesDataStore(applicationContext)
        val db = VSeeTrakrDatabase.getInstance(applicationContext)
        val uid = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(applicationContext)?.currentUser?.uid
        val traktHub = TraktHubManager(TraktAuthManager(prefs))
        val firestoreRepo = if (!uid.isNullOrBlank()) {
            runCatching { FirestoreSyncRepository(applicationContext) }.getOrNull()
        } else {
            null
        }
        if (!uid.isNullOrBlank() && firestoreRepo != null) {
            val repo = MediaHubRepository(
                context = applicationContext,
                vseeBoxApi = WatchOnVseeBoxApi(),
                tmdbApi = TmdbApi(),
                traktHub = traktHub,
                firestoreRepo = firestoreRepo,
                dao = db.dao()
            )
            runCatching { repo.flushOfflineQueue(uid) }
        }

        // Replay PendingScrobbleDao offline-first outbox (Firestore when signed in, Trakt only when isTraktActive)
        val pendingDao = db.pendingScrobbleDao()
        val traktActive = prefs.isTraktActive()
        val outcome = replayPendingOps(
            pendingDao = pendingDao,
            traktActive = traktActive,
            uid = uid,
            firestoreRepo = firestoreRepo,
            traktHub = traktHub
        )
        return if (outcome.hasRetryableFailure) Result.retry() else Result.success()
    }

    internal data class ReplayOutcome(
        val processedCount: Int,
        val traktPostsSent: Int,
        val hasRetryableFailure: Boolean
    )

    companion object {
        private const val PERIODIC_SYNC = "vseetrakr_offline_sync"
        private const val ONETIME_SYNC = "vseetrakr_offline_sync_now"
        const val TRAKT_POST_PACING_MS = 1_100L

        internal suspend fun replayPendingOps(
            pendingDao: com.example.data.local.PendingScrobbleDao,
            traktActive: Boolean,
            uid: String?,
            firestoreRepo: FirestoreSyncRepository?,
            traktHub: TraktHubManager,
            traktPostPacingMs: Long = TRAKT_POST_PACING_MS,
            paceDelay: suspend (Long) -> Unit = { ms -> kotlinx.coroutines.delay(ms) }
        ): ReplayOutcome {
            val ops = pendingDao.getPendingOps(limit = 100)
            var hasRetryableFailure = false
            var processedCount = 0
            var traktPostsSent = 0

            for (op in ops) {
                val payload = runCatching { JSONObject(op.payloadJson) }.getOrNull()
                if (payload == null) {
                    pendingDao.deleteById(op.id)
                    continue
                }
                val needsFirestore = op.target == com.example.data.local.PendingScrobbleEntity.TARGET_FIRESTORE ||
                    op.target == com.example.data.local.PendingScrobbleEntity.TARGET_BOTH
                val needsTrakt = op.target == com.example.data.local.PendingScrobbleEntity.TARGET_TRAKT ||
                    op.target == com.example.data.local.PendingScrobbleEntity.TARGET_BOTH

                if (needsFirestore && (uid.isNullOrBlank() || firestoreRepo == null)) continue
                if (needsTrakt && !needsFirestore && !traktActive) {
                    // Never replay Trakt-only rows while Trakt is inactive; purge stale entries
                    pendingDao.deleteById(op.id)
                    continue
                }

                var fsOk = true
                var traktStatus = com.example.data.remote.TraktWriteStatus.COMPLETE
                runCatching {
                    if (needsFirestore && firestoreRepo != null) {
                        fsOk = when (op.opType) {
                            com.example.data.local.PendingScrobbleEntity.OP_RATING -> {
                                firestoreRepo.upsertProfileRating(
                                    profileId = op.profileId,
                                    canonicalKey = op.canonicalKey,
                                    mediaType = payload.optString("mediaType", "movie"),
                                    personalRating = payload.optInt("personalRating", 0),
                                    updatedAtMs = payload.optLong("updatedAtMs", System.currentTimeMillis())
                                )
                            }
                            com.example.data.local.PendingScrobbleEntity.OP_PROGRESS -> {
                                firestoreRepo.upsertProfileProgress(
                                    profileId = op.profileId,
                                    canonicalKey = op.canonicalKey,
                                    tmdbId = payload.optInt("tmdbId", 0),
                                    mediaType = payload.optString("mediaType", "movie"),
                                    season = payload.optInt("season", 0),
                                    episode = payload.optInt("episode", 0),
                                    progressPct = payload.optDouble("progressPct", 0.0),
                                    isWatched = payload.optBoolean("isWatched", false),
                                    lastWatchedAtMs = payload.optLong("lastWatchedAtMs", 0L).takeIf { it > 0L },
                                    unwatchedAtMs = payload.optLong("unwatchedAtMs", 0L).takeIf { it > 0L },
                                    updatedAtMs = payload.optLong("updatedAtMs", System.currentTimeMillis())
                                )
                            }
                            com.example.data.local.PendingScrobbleEntity.OP_WATCHLIST_ITEM -> {
                                val listId = payload.optString("listId").trim()
                                if (listId.isBlank()) true else firestoreRepo.upsertProfileWatchlistItem(
                                    profileId = op.profileId,
                                    listId = listId,
                                    item = com.example.data.repository.WatchlistItemSyncRecord(
                                        itemKey = op.canonicalKey,
                                        canonicalKey = op.canonicalKey,
                                        tmdbId = payload.optInt("tmdbId", 0),
                                        imdbId = payload.optString("imdbId", ""),
                                        mediaType = payload.optString("mediaType", "movie"),
                                        title = payload.optString("title", ""),
                                        year = payload.optInt("year", 0),
                                        addedAtMs = payload.optLong("addedAtMs", System.currentTimeMillis()),
                                        updatedAtMs = payload.optLong("updatedAtMs", System.currentTimeMillis()),
                                        isRemoved = payload.optBoolean("isRemoved", false)
                                    )
                                )
                            }
                            else -> true
                        }
                    }
                    if (needsTrakt && traktActive) {
                        if (op.opType == com.example.data.local.PendingScrobbleEntity.OP_SCROBBLE) {
                            if (traktPostsSent > 0 && traktPostPacingMs > 0L) {
                                paceDelay(traktPostPacingMs)
                            }
                            traktStatus = traktHub.sendScrobbleDetailed(
                                action = payload.optString("action", "pause"),
                                isTvShow = payload.optBoolean("isTvShow", false),
                                traktId = payload.optInt("traktId", 0),
                                tmdbId = payload.optInt("tmdbId", 0),
                                season = payload.optInt("season", -1).takeIf { it >= 0 },
                                episode = payload.optInt("episode", -1).takeIf { it > 0 },
                                progress = payload.optDouble("progress", 50.0)
                            )
                            if (traktStatus != com.example.data.remote.TraktWriteStatus.SKIPPED_INACTIVE) {
                                traktPostsSent++
                            }
                        } else {
                            traktStatus = com.example.data.remote.TraktWriteStatus.COMPLETE
                        }
                    }
                }.onFailure {
                    fsOk = false
                }

                processedCount++
                val traktCompleted = !needsTrakt || !traktActive ||
                    traktStatus == com.example.data.remote.TraktWriteStatus.COMPLETE ||
                    traktStatus == com.example.data.remote.TraktWriteStatus.SKIPPED_INACTIVE
                val traktPermanentFail = traktStatus == com.example.data.remote.TraktWriteStatus.PERMANENT_FAILURE
                val traktRetryable = traktStatus == com.example.data.remote.TraktWriteStatus.RETRYABLE_FAILURE

                when {
                    fsOk && traktCompleted -> pendingDao.deleteById(op.id)
                    fsOk && traktPermanentFail -> pendingDao.deleteById(op.id)
                    op.retryCount >= 6 -> pendingDao.deleteById(op.id)
                    else -> {
                        pendingDao.incrementRetry(op.id)
                        if (!fsOk || traktRetryable) hasRetryableFailure = true
                    }
                }
            }
            return ReplayOutcome(
                processedCount = processedCount,
                traktPostsSent = traktPostsSent,
                hasRetryableFailure = hasRetryableFailure
            )
        }

        fun scheduleOnConnectivity(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<OfflineSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            safeWorkManager(context)?.enqueueUniquePeriodicWork(
                PERIODIC_SYNC,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<OfflineSyncWorker>()
                .setConstraints(constraints)
                .build()
            safeWorkManager(context)?.enqueueUniqueWork(
                ONETIME_SYNC,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
