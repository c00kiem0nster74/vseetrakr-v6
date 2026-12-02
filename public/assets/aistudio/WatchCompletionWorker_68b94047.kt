package com.example.vseetrakr.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.vseetrakr.hub.HubMediaItem
import com.example.vseetrakr.hub.TraktHubManager
import java.util.concurrent.TimeUnit

class WatchCompletionWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val traktId = inputData.getInt("trakt_id", -1)
        if (traktId <= 0) return Result.failure()

        val isTvShow = inputData.getBoolean("is_tv_show", false)
        val season = inputData.getInt("season", 1)
        val episode = inputData.getInt("episode", 1)
        val title = inputData.getString("title") ?: ""

        val clientId = "T4zVWTVqHntLjFa_uZXG0a81FTGObnrgEKNlg2jqZzM"
        val hubManager = TraktHubManager(applicationContext, clientId, "")

        val item = HubMediaItem(
            title = title,
            subtitle = "",
            isTvShow = isTvShow,
            traktId = traktId,
            tmdbId = 0,
            season = if (isTvShow) season else null,
            episode = if (isTvShow) episode else null
        )

        // Sending stop with progress >= 80.0 marks it permanently watched on Trakt
        val success = hubManager.sendScrobble("stop", item, 85.0)
        return if (success) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "vseetrakr_80_pct_scrobble"

        fun scheduleAt80Percent(context: Context, item: HubMediaItem, runtimeMinutes: Int) {
            val delayMs = (runtimeMinutes * 60 * 1000L * 0.80).toLong().coerceAtLeast(10_000L)

            val data = workDataOf(
                "trakt_id" to item.traktId,
                "is_tv_show" to item.isTvShow,
                "season" to (item.season ?: 1),
                "episode" to (item.episode ?: 1),
                "title" to item.title
            )

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<WatchCompletionWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(data)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            // REPLACE ensures switching to a new show cancels the old show's 80% timer
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelPending(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
