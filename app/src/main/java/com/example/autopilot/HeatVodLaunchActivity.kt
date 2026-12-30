package com.example.autopilot

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import com.chuangkevideo.bean.Movie

/**
 * Season episode bundle sent to Heat VOD's PlayActivity so it plays the exact episode
 * and advances seamlessly through the rest of the season.
 */
data class EpisodeLaunchPayload(
    val season: Int,
    val episode: Int,
    val index: Int,
    val ids: ArrayList<String>,
    val titles: ArrayList<String>
)

/**
 * Helper object for direct Heat VOD and VOD Ultra launches following the Ember architecture.
 */
object HeatVodLauncher {
    const val HEAT_VOD = "com.google.heatvod"
    const val VOD_ULTRA = "com.google.heatvodultra"
    internal const val SPLASH_WAIT_MS = 4_500L
    private const val TAG = "HeatVodLauncher"

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun openInHeatVod(
        context: Context,
        contentId: String,
        title: String,
        isShow: Boolean,
        year: Int,
        autoPlay: Boolean,
        episode: EpisodeLaunchPayload? = null,
        tmdbId: Int = 0,
        imdbId: String = "",
        seasonNumber: Int? = episode?.season,
        episodeNumber: Int? = episode?.episode,
        isBounceRetry: Boolean = false
    ): Boolean {
        if (!isInstalled(context, HEAT_VOD)) return false
        AutopilotStateHolder.armHeatVodLaunch(
            PendingHeatVodLaunch(
                contentId = contentId,
                title = title,
                tmdbId = tmdbId,
                imdbId = imdbId,
                isTvShow = isShow,
                releaseYear = year,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                autoPlay = autoPlay,
                episodePayload = episode
            )
        )
        val intent = Intent(context, HeatVodLaunchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(HeatVodLaunchActivity.EXTRA_ID, contentId)
            .putExtra(HeatVodLaunchActivity.EXTRA_TITLE, title)
            .putExtra(HeatVodLaunchActivity.EXTRA_TMDB_ID, tmdbId)
            .putExtra(HeatVodLaunchActivity.EXTRA_IMDB_ID, imdbId)
            .putExtra(HeatVodLaunchActivity.EXTRA_SHOW, isShow)
            .putExtra(HeatVodLaunchActivity.EXTRA_YEAR, year)
            .putExtra(HeatVodLaunchActivity.EXTRA_AUTO_PLAY, autoPlay)
            .putExtra(HeatVodLaunchActivity.EXTRA_IS_BOUNCE_RETRY, isBounceRetry)
        seasonNumber?.let { intent.putExtra(HeatVodLaunchActivity.EXTRA_SEASON, it) }
        episodeNumber?.let { intent.putExtra(HeatVodLaunchActivity.EXTRA_EPISODE, it) }
        if (episode != null) {
            intent.putExtra(HeatVodLaunchActivity.EXTRA_EP_INDEX, episode.index)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_IDS, episode.ids)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_TITLES, episode.titles)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            AutopilotStateHolder.clearHeatVodLaunch()
            Log.w(TAG, "Unable to launch HeatVodLaunchActivity", e)
            false
        }
    }

    internal fun heatVodSplash(): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.SplashActivity")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodPlayer(id: String, title: String, year: Int): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.PlayActivity")
        putExtra("load_datas", Movie().apply {
            contentId = id
            titleEn = title
            type = 0
            releaseYear = year
        })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodEpisode(
        showId: String,
        showTitle: String,
        season: Int,
        episode: Int,
        index: Int,
        ids: ArrayList<String>,
        titles: ArrayList<String>
    ): Intent = Intent().apply {
        val safeIndex = if (ids.isEmpty()) 0 else index.coerceIn(0, ids.lastIndex)
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.PlayActivity")
        putExtra("load_datas", Movie().apply {
            contentId = ids.getOrNull(safeIndex).orEmpty()
            titleEn = showTitle
            type = 1
            seriesId = showId
            seasonIndex = season
            episodeIndex = episode
        })
        putExtra("movieContentId", showId)
        putExtra("episodeIndex", safeIndex)
        putStringArrayListExtra("episodeList", ids)
        putStringArrayListExtra("episodeTitleList", titles)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodDetail(id: String, title: String, show: Boolean, year: Int): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.DetailActivity")
        putExtra("load_datas", Movie().apply {
            contentId = id
            titleEn = title
            type = if (show) 1 else 0
            releaseYear = year
        })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun searchInHeatVod(context: Context, title: String): Boolean = try {
        context.startActivity(Intent().apply {
            component = ComponentName(HEAT_VOD, "com.chuangkevideo.VodSearchActivity")
            putExtra("data", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
    } catch (e: Exception) {
        Log.w(TAG, "Heat VOD search activity refused", e)
        false
    }

    fun openVodUltra(context: Context, fresh: Boolean = false): Boolean {
        val intent = VSeeBoxIntentDispatcher.buildNativeLaunchIntent(
            context = context,
            app = VSeeBoxNativeApp.VOD_ULTRA,
            freshTask = fresh
        )
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open VOD Ultra", e)
            false
        }
    }

    /**
     * Builds a translucent splash/overlay trampoline intent targeting [HeatVodLaunchActivity]
     * for any supported vSeeBox native app (`com.google.heatvod`, `com.google.heatvodultra`,
     * `com.google.heatlive`, `com.google.liveultra`, `com.google.liveultraplus`).
     */
    fun buildTrampolineIntent(
        context: Context,
        targetApp: VSeeBoxNativeApp,
        contentId: String = "",
        title: String = "",
        isShow: Boolean = false,
        year: Int = 0,
        autoPlay: Boolean = true,
        channelNumber: Int? = null,
        channelName: String? = null,
        episode: EpisodeLaunchPayload? = null
    ): Intent = Intent(context, HeatVodLaunchActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra(HeatVodLaunchActivity.EXTRA_TARGET_PACKAGE, targetApp.packageName)
        putExtra(HeatVodLaunchActivity.EXTRA_ID, contentId)
        putExtra(HeatVodLaunchActivity.EXTRA_TITLE, title)
        putExtra(HeatVodLaunchActivity.EXTRA_SHOW, isShow)
        putExtra(HeatVodLaunchActivity.EXTRA_YEAR, year)
        putExtra(HeatVodLaunchActivity.EXTRA_AUTO_PLAY, autoPlay)
        channelNumber?.let { putExtra(HeatVodLaunchActivity.EXTRA_CHANNEL_NUMBER, it) }
        channelName?.let { putExtra(HeatVodLaunchActivity.EXTRA_CHANNEL_NAME, it) }
        if (episode != null) {
            putExtra(HeatVodLaunchActivity.EXTRA_SEASON, episode.season)
                .putExtra(HeatVodLaunchActivity.EXTRA_EPISODE, episode.episode)
                .putExtra(HeatVodLaunchActivity.EXTRA_EP_INDEX, episode.index)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_IDS, episode.ids)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_TITLES, episode.titles)
        }
    }

    fun openViaSplashTrampoline(
        context: Context,
        targetApp: VSeeBoxNativeApp,
        contentId: String = "",
        title: String = "",
        isShow: Boolean = false,
        year: Int = 0,
        autoPlay: Boolean = true,
        channelNumber: Int? = null,
        channelName: String? = null,
        episode: EpisodeLaunchPayload? = null
    ): Boolean {
        if (!isInstalled(context, targetApp.packageName)) return false
        return try {
            context.startActivity(
                buildTrampolineIntent(
                    context = context,
                    targetApp = targetApp,
                    contentId = contentId,
                    title = title,
                    isShow = isShow,
                    year = year,
                    autoPlay = autoPlay,
                    channelNumber = channelNumber,
                    channelName = channelName,
                    episode = episode
                )
            )
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open splash trampoline for ${targetApp.packageName}", e)
            false
        }
    }
}

/**
 * Invisible translucent splash/overlay trampoline activity for vSeeBox native apps.
 * - For Heat VOD (`com.google.heatvod`): starts `SplashActivity` to authenticate it, then opens
 *   `PlayActivity` or `DetailActivity` inside Android's background-launch grace window once home is ready.
 * - For VOD Ultra (`com.google.heatvodultra`): primes the splash/app and hands off to [UltraAutopilot].
 * - For Live TV (`com.google.heatlive`, `com.google.liveultra`, `com.google.liveultraplus`):
 *   primes splash and arms [LiveTuner] via [VSeeBoxIntentDispatcher].
 */
@androidx.annotation.Keep
class HeatVodLaunchActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }

        val targetPackage = intent.getStringExtra(EXTRA_TARGET_PACKAGE)?.takeIf { it.isNotBlank() }
            ?: HeatVodLauncher.HEAT_VOD
        val targetApp = VSeeBoxNativeApp.fromPackage(targetPackage) ?: VSeeBoxNativeApp.HEAT_VOD

        if (targetApp != VSeeBoxNativeApp.HEAT_VOD) {
            handleNativeTrampoline(targetApp)
            return
        }

        val id = intent.getStringExtra(EXTRA_ID)?.trim()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().trim()
        val show = intent.getBooleanExtra(EXTRA_SHOW, false)
        val year = intent.getIntExtra(EXTRA_YEAR, 0)
        val tmdbId = intent.getIntExtra(EXTRA_TMDB_ID, 0)
        val imdbId = intent.getStringExtra(EXTRA_IMDB_ID).orEmpty()
        val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, true)
        val skipSplash = intent.getBooleanExtra(EXTRA_SKIP_SPLASH, false)
        val isBounceRetry = intent.getBooleanExtra(EXTRA_IS_BOUNCE_RETRY, false)
        val reqSeason = intent.getIntExtra(EXTRA_SEASON, 0).takeIf { it > 0 }
        val reqEpisode = intent.getIntExtra(EXTRA_EPISODE, 0).takeIf { it > 0 }
        if (id.isNullOrBlank()) {
            if (title.isNotBlank()) {
                val autopilotReady = AutopilotController.serviceInstance != null || AutopilotController.isServiceEnabled(this)
                if (autopilotReady) {
                    val vodTitle = com.example.model.VodTitle(
                        mediaKey = "${if (show) "tv" else "movie"}_${if (tmdbId > 0) tmdbId else title.hashCode()}",
                        title = title,
                        mediaType = if (show) com.example.model.MediaType.SHOW else com.example.model.MediaType.MOVIE,
                        releaseYear = year,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        vodApps = listOf("Heat VOD")
                    )
                    if (show && reqSeason != null && reqEpisode != null) {
                        AutopilotController.startShowEpisodeAutopilot(
                            target = com.example.model.VodAppTarget.HEAT_VOD,
                            item = vodTitle,
                            season = reqSeason,
                            episode = reqEpisode,
                            autoPlay = autoPlay
                        )
                    } else {
                        AutopilotController.startMovieAutopilot(
                            target = com.example.model.VodAppTarget.HEAT_VOD,
                            item = vodTitle,
                            autoPlay = autoPlay
                        )
                    }
                } else {
                    val steps = AutopilotController.buildKeyPressSteps(
                        targetPackage = HeatVodLauncher.HEAT_VOD,
                        title = title,
                        stage = AutopilotStage.OPENING_SEARCH,
                        seasonNumber = reqSeason,
                        episodeNumber = reqEpisode
                    )
                    AutopilotController.publishFallbackGuidance(
                        AutopilotFallbackGuidance(
                            targetPackage = HeatVodLauncher.HEAT_VOD,
                            targetAppName = "Heat",
                            title = title,
                            seasonNumber = reqSeason,
                            episodeNumber = reqEpisode,
                            reason = "Autopilot is disabled — follow remote steps in Heat.",
                            keyPressSteps = steps,
                            restrictedSettingsBlocked = AutopilotController.isRestrictedSettings(this)
                        )
                    )
                    AutopilotController.copyAndShowManualGuidance(
                        context = this,
                        clipboardText = title,
                        remoteInstructions = steps.firstOrNull() ?: "Search for \"$title\" in Heat."
                    )
                }
                if (!HeatVodLauncher.searchInHeatVod(this, title)) {
                    runCatching { startActivity(HeatVodLauncher.heatVodSplash()) }
                }
            }
            finish()
            return
        }
        val detail = HeatVodLauncher.heatVodDetail(id, title, show, year)
        val ids = intent.getStringArrayListExtra(EXTRA_EP_IDS)
        val titles = intent.getStringArrayListExtra(EXTRA_EP_TITLES)
        val index = intent.getIntExtra(EXTRA_EP_INDEX, -1)

        val hasDirectEpisodePlayPayload =
            ids != null && titles != null && index in ids.indices && titles.size == ids.size

        val bounceTarget = VodBounceTarget(
            targetPackage = HeatVodLauncher.HEAT_VOD,
            contentId = id,
            title = title,
            isShow = show,
            year = year,
            autoPlay = autoPlay,
            seasonNumber = reqSeason,
            episodeNumber = reqEpisode,
            tmdbId = tmdbId,
            imdbId = imdbId,
            episodePayload = if (hasDirectEpisodePlayPayload) {
                EpisodeLaunchPayload(
                    season = reqSeason ?: 0,
                    episode = reqEpisode ?: 0,
                    index = index,
                    ids = ArrayList(ids),
                    titles = ArrayList(titles)
                )
            } else {
                null
            }
        )

        // An explicit episode launch with direct Heat episode IDs goes straight to PlayActivity;
        // a show opening DetailActivity with a target Season & Episode arms VSeeAutopilotService
        // to select that exact Season tab and Episode number and click Play automatically.
        val first = when {
            hasDirectEpisodePlayPayload -> {
                Log.i(TAG, "Launching Heat VOD episode: showId=$id epHeatId=${ids[index]} S${reqSeason ?: 0}E${reqEpisode ?: 0} idx=$index/${ids.size}")
                HeatVodLauncher.heatVodEpisode(
                    showId = id,
                    showTitle = title,
                    season = reqSeason ?: 0,
                    episode = reqEpisode ?: 0,
                    index = index,
                    ids = ids,
                    titles = titles
                )
            }
            show -> {
                Log.i(TAG, "Launching Heat VOD show detail: showId=$id title=$title year=$year")
                detail
            }
            autoPlay -> HeatVodLauncher.heatVodPlayer(id, title, year)
            else -> detail
        }

        val armEpisodeAutopilotIfNeeded: () -> Unit = {
            if (show && !hasDirectEpisodePlayPayload && reqSeason != null && reqEpisode != null) {
                if (AutopilotController.serviceInstance != null || AutopilotController.isServiceEnabled(this)) {
                    AutopilotController.startShowEpisodeAutopilot(
                        target = com.example.model.VodAppTarget.HEAT_VOD,
                        item = com.example.model.VodTitle(
                            mediaKey = "tv_${if (tmdbId > 0) tmdbId else id}",
                            title = title,
                            mediaType = com.example.model.MediaType.SHOW,
                            releaseYear = year,
                            tmdbId = tmdbId,
                            imdbId = imdbId,
                            vodApps = listOf("Heat VOD")
                        ),
                        season = reqSeason,
                        episode = reqEpisode,
                        episodeTitle = null,
                        autoPlay = autoPlay
                    )
                } else {
                    val steps = AutopilotController.buildKeyPressSteps(
                        targetPackage = HeatVodLauncher.HEAT_VOD,
                        title = title,
                        stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                        seasonNumber = reqSeason,
                        episodeNumber = reqEpisode
                    )
                    AutopilotController.publishFallbackGuidance(
                        AutopilotFallbackGuidance(
                            targetPackage = HeatVodLauncher.HEAT_VOD,
                            targetAppName = "Heat",
                            title = title,
                            seasonNumber = reqSeason,
                            episodeNumber = reqEpisode,
                            reason = "Autopilot is OFF — select S%02d : E%02d with your remote.".format(reqSeason, reqEpisode),
                            keyPressSteps = steps,
                            restrictedSettingsBlocked = AutopilotController.isRestrictedSettings(this)
                        )
                    )
                    AutopilotController.copyAndShowManualGuidance(
                        context = this,
                        clipboardText = title,
                        remoteInstructions = steps.joinToString(" ")
                    )
                }
            }
        }

        val inFront = skipSplash || AutopilotController.heatVodInFront(this) == true
        if (inFront) {
            Log.i(TAG, "Heat VOD home ready / in front: opening title directly")
            AutopilotStateHolder.clearHeatVodLaunch()
            armEpisodeAutopilotIfNeeded()
            open(first, detail, title, bounceTarget, isBounceRetry)
            return
        }

        // Stage 1: Launch Heat VOD SplashActivity first so Heat VOD completes auth/session init
        try {
            startActivity(HeatVodLauncher.heatVodSplash())
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't start Heat VOD splash; trying direct open", e)
            AutopilotStateHolder.clearHeatVodLaunch()
            armEpisodeAutopilotIfNeeded()
            open(first, detail, title, bounceTarget, isBounceRetry)
            return
        }

        // Stage 2: Wait for TYPE_WINDOW_STATE_CHANGED (MainActivity), UsageStatsManager, or 4.5s fallback
        if (AutopilotController.serviceInstance != null) {
            AutopilotController.onHeatVodHome = {
                AutopilotStateHolder.clearHeatVodLaunch()
                handler.postDelayed({
                    armEpisodeAutopilotIfNeeded()
                    open(first, detail, title, bounceTarget, isBounceRetry)
                }, READY_DELAY_MS)
            }
            handler.postDelayed({
                AutopilotStateHolder.clearHeatVodLaunch()
                armEpisodeAutopilotIfNeeded()
                open(first, detail, title, bounceTarget, isBounceRetry)
            }, WATCHED_MAX_WAIT_MS)
        } else if (AutopilotController.hasUsageStatsPermission(this)) {
            // Accessibility disabled: poll UsageStatsManager for Heat VOD Splash -> MainActivity transition
            val pollRunnable = object : Runnable {
                override fun run() {
                    if (opened) return
                    if (AutopilotController.isHeatVodHomeVisibleViaUsageStats(this@HeatVodLaunchActivity)) {
                        Log.i(TAG, "Heat VOD MainActivity detected via UsageStatsManager fallback")
                        AutopilotStateHolder.clearHeatVodLaunch()
                        handler.postDelayed({ open(first, detail, title, bounceTarget, isBounceRetry) }, READY_DELAY_MS)
                    } else {
                        handler.postDelayed(this, USAGE_STATS_POLL_MS)
                    }
                }
            }
            handler.postDelayed(pollRunnable, USAGE_STATS_POLL_MS)
            // 4.5-second safety fallback if firmware suppresses UsageEvents
            handler.postDelayed({
                AutopilotStateHolder.clearHeatVodLaunch()
                open(first, detail, title, bounceTarget, isBounceRetry)
            }, HeatVodLauncher.SPLASH_WAIT_MS)
        } else {
            // 4.5-second safety fallback when both Accessibility and UsageStats are unavailable
            handler.postDelayed({
                AutopilotStateHolder.clearHeatVodLaunch()
                open(first, detail, title, bounceTarget, isBounceRetry)
            }, HeatVodLauncher.SPLASH_WAIT_MS)
        }
    }

    private fun handleNativeTrampoline(targetApp: VSeeBoxNativeApp) {
        if (targetApp.isLiveTv) {
            val channelNum = intent.getIntExtra(EXTRA_CHANNEL_NUMBER, -1).takeIf { it > 0 }
            val channelName = intent.getStringExtra(EXTRA_CHANNEL_NAME)
            VSeeBoxIntentDispatcher.dispatchLiveChannel(
                context = this,
                app = targetApp,
                channelNumber = channelNum,
                channelName = channelName
            )
            finish()
            return
        }

        // VOD Ultra splash + UltraAutopilot handoff
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val isShow = intent.getBooleanExtra(EXTRA_SHOW, false)
        val year = intent.getIntExtra(EXTRA_YEAR, 0).takeIf { it > 1900 }
        val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, true)
        val season = intent.getIntExtra(EXTRA_SEASON, -1).takeIf { it >= 0 }
        val episode = intent.getIntExtra(EXTRA_EPISODE, -1).takeIf { it > 0 }
        val isBounceRetry = intent.getBooleanExtra(EXTRA_IS_BOUNCE_RETRY, false)
        if (title.isNotBlank()) {
            if (!isBounceRetry) {
                VodBounceRetryManager.recordLaunch(
                    VodBounceTarget(
                        targetPackage = HeatVodLauncher.VOD_ULTRA,
                        contentId = intent.getStringExtra(EXTRA_ID).orEmpty(),
                        title = title,
                        isShow = isShow,
                        year = year ?: 0,
                        autoPlay = autoPlay,
                        seasonNumber = season,
                        episodeNumber = episode
                    )
                )
            } else {
                VodBounceRetryManager.markRetryDispatched()
            }
            UltraAutopilot.launchAndAutopilot(
                context = this,
                title = title,
                mediaType = if (isShow) com.example.model.MediaType.SHOW else com.example.model.MediaType.MOVIE,
                releaseYear = year,
                seasonNumber = season,
                episodeNumber = episode,
                autoPlay = autoPlay
            )
        } else {
            HeatVodLauncher.openVodUltra(this, fresh = false)
        }
        finish()
    }

    private fun open(
        first: Intent,
        detail: Intent,
        title: String,
        bounceTarget: VodBounceTarget,
        isBounceRetry: Boolean
    ) {
        if (opened) return
        opened = true
        AutopilotController.onHeatVodHome = null
        handler.removeCallbacksAndMessages(null)
        if (isBounceRetry) {
            VodBounceRetryManager.markRetryDispatched()
            com.example.diagnostics.DebugLogBuffer.add(
                "VOD_RETRY",
                "Dispatching Heat VOD bounce retry #${VodBounceRetryManager.currentRetryCount()} for \"$title\""
            )
        } else {
            VodBounceRetryManager.recordLaunch(bounceTarget)
        }
        try {
            startActivity(first)
        } catch (e: Exception) {
            Log.w(TAG, "Heat VOD refused ${first.component?.shortClassName}; falling back to detail", e)
            try {
                startActivity(detail)
            } catch (e2: Exception) {
                Log.w(TAG, "Heat VOD detail refused; searching instead", e2)
                if (!HeatVodLauncher.searchInHeatVod(this, title)) {
                    VodBounceRetryManager.returnToVSeeTrakrHome(
                        this,
                        "Heat VOD could not open \"$title\" — returned to vSeeTrakr."
                    )
                }
            }
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (!opened) AutopilotController.onHeatVodHome = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "target_package"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SHOW = "show"
        const val EXTRA_YEAR = "year"
        const val EXTRA_AUTO_PLAY = "auto_play"
        const val EXTRA_SEASON = "season"
        const val EXTRA_EPISODE = "episode"
        const val EXTRA_EP_INDEX = "ep_index"
        const val EXTRA_EP_IDS = "ep_ids"
        const val EXTRA_EP_TITLES = "ep_titles"
        const val EXTRA_CHANNEL_NUMBER = "channel_number"
        const val EXTRA_CHANNEL_NAME = "channel_name"
        const val EXTRA_TMDB_ID = "tmdb_id"
        const val EXTRA_IMDB_ID = "imdb_id"
        const val EXTRA_SKIP_SPLASH = "skip_splash"
        const val EXTRA_IS_BOUNCE_RETRY = "is_bounce_retry"

        private const val READY_DELAY_MS = 400L
        private const val USAGE_STATS_POLL_MS = 300L
        private const val WATCHED_MAX_WAIT_MS = 12_000L
        private const val TAG = "HeatVodLaunchActivity"
    }
}
