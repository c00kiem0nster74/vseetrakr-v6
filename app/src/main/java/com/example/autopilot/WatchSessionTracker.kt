package com.example.autopilot

import android.content.Context
import android.util.Log
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.TraktHubManager
import com.example.data.repository.WatchProgressRepository
import com.example.worker.WatchProgressSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Exit decision evaluated when a user returns from Heat VOD or VOD Ultra.
 */
enum class WatchExitAction {
    /** Under 5% watched — ignore accidental launches. */
    NONE,
    /** Between 5% and < watchedThreshold — persist partial progress & send POST /scrobble/pause. */
    PAUSE_SCROBBLE,
    /** Reached >= watchedThreshold (default 85%) — mark watched in Room & send POST /scrobble/stop. */
    STOP_AND_MARK_WATCHED
}

data class ActiveWatchSession(
    val mediaKey: String,
    val cardKey: String,
    val title: String,
    val isShow: Boolean,
    val tmdbId: Int,
    val traktId: Int,
    val imdbId: String = "",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String = "",
    val episodeOverview: String = "",
    val episodeAirDate: String? = null,
    val episodeStillUrl: String? = null,
    val runtimeMinutes: Int,
    val targetPackage: String,
    val watchedThreshold: Float = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD,
    val shouldScrobbleTrakt: Boolean = true,
    val startedAtMs: Long = System.currentTimeMillis(),
    val accumulatedForegroundMs: Long = 0L,
    val lastTickAtMs: Long = startedAtMs,
    val lastPersistAtMs: Long = startedAtMs,
    val hasEnteredTargetApp: Boolean = false,
    val isTargetAppForeground: Boolean = false,
    val completedAndStopped: Boolean = false
) {
    val percentWatched: Float
        get() = WatchSessionTracker.computePercentWatched(accumulatedForegroundMs, runtimeMinutes)
}

/**
 * Live "% Watched" Foreground Watch Session Tracker for Heat VOD (`com.google.heatvod`)
 * and VOD Ultra (`com.google.heatvodultra`).
 *
 * - Receives real-time foreground package transitions from [VSeeAutopilotService.onAccessibilityEvent]
 *   with a [AutopilotController.isAppInFront] (`UsageStatsManager`) fallback every 5 seconds.
 * - Computes live `percentWatched` against the resolved TMDB/Trakt runtime and persists partial
 *   progress into Room (`WatchProgressRepository`) every 15 seconds while playback is active.
 * - On exit between 5% and `< watchedThreshold` (default 85%), saves partial progress in Room and
 *   dispatches `POST /scrobble/pause` to Trakt.
 * - Once `percentWatched >= watchedThreshold`, marks watched in Room and dispatches
 *   `POST /scrobble/stop` to Trakt.
 */
object WatchSessionTracker {

    private const val TAG = "WatchSessionTracker"
    const val PERSIST_INTERVAL_MS: Long = 15_000L
    const val POLL_INTERVAL_MS: Long = 5_000L
    const val MIN_PAUSE_SCROBBLE_FRACTION: Float = 0.20f
    const val DEFAULT_EPISODE_RUNTIME_MINUTES: Int = 45
    const val DEFAULT_MOVIE_RUNTIME_MINUTES: Int = 100
    private const val LAUNCH_GRACE_WINDOW_MS: Long = 20_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var currentSession: ActiveWatchSession? = null

    @Volatile
    private var monitorJob: Job? = null

    @Volatile
    private var activeAppContext: Context? = null

    @Volatile
    private var activeProgressRepo: WatchProgressRepository? = null

    @Volatile
    private var activeTraktHub: TraktHubManager? = null

    @Volatile
    private var lastDetectedVodPackage: String? = null

    private val _activeSessionFlow = MutableStateFlow<ActiveWatchSession?>(null)
    val activeSessionFlow: StateFlow<ActiveWatchSession?> = _activeSessionFlow.asStateFlow()

    private val _livePercentWatchedFlow = MutableStateFlow(0f)
    val livePercentWatchedFlow: StateFlow<Float> = _livePercentWatchedFlow.asStateFlow()

    private val lastCompletedEpisodeByCardKey = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()

    fun getLastCompletedEpisode(cardKey: String): Pair<Int, Int>? = lastCompletedEpisodeByCardKey[cardKey]

    internal fun recordCompletedEpisode(cardKey: String, season: Int, episode: Int) {
        if (cardKey.isNotBlank() && season >= 0 && episode > 0) {
            lastCompletedEpisodeByCardKey[cardKey] = season to episode
        }
    }

    /**
     * Resolves exact runtime in minutes, defaulting to 45 min for TV episodes and 100 min for movies
     * whenever TMDB/Trakt metadata omits runtime.
     */
    fun resolveRuntimeMinutes(runtimeMinutes: Int?, isShow: Boolean): Int {
        if (runtimeMinutes != null && runtimeMinutes > 0) return runtimeMinutes
        return if (isShow) DEFAULT_EPISODE_RUNTIME_MINUTES else DEFAULT_MOVIE_RUNTIME_MINUTES
    }

    /**
     * Pure deterministic calculation of watched percentage `[0.0..100.0]`:
     * `((activeForegroundMs / (runtimeMinutes * 60_000.0)) * 100.0).coerceIn(0.0, 100.0)`
     */
    fun computePercentWatchedDouble(activeForegroundMs: Long, runtimeMinutes: Int): Double {
        if (activeForegroundMs <= 0L || runtimeMinutes <= 0) return 0.0
        val runtimeMs = runtimeMinutes.toDouble() * 60_000.0
        return ((activeForegroundMs.toDouble() / runtimeMs) * 100.0).coerceIn(0.0, 100.0)
    }

    /**
     * Pure deterministic calculation of watched fraction `[0f..1f]` from foreground elapsed time
     * and resolved runtime in minutes.
     */
    fun computePercentWatched(elapsedForegroundMs: Long, runtimeMinutes: Int): Float =
        (computePercentWatchedDouble(elapsedForegroundMs, runtimeMinutes) / 100.0)
            .toFloat()
            .coerceIn(0f, 1f)

    /** True when Heat VOD or VOD Ultra is currently tracked in the foreground (used for 500ms playback throttle). */
    fun isVodPlayerSessionActive(): Boolean {
        val session = currentSession
        return (session != null && !session.completedAndStopped && session.isTargetAppForeground) ||
            lastDetectedVodPackage in AutopilotController.SUPPORTED_VOD_PACKAGES
    }

    /**
     * Pure deterministic decision for what to do when the user exits Heat VOD / VOD Ultra.
     */
    fun evaluateExitAction(
        percentWatched: Float,
        watchedThreshold: Float = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
    ): WatchExitAction {
        if (!percentWatched.isFinite()) return WatchExitAction.NONE
        val clamped = percentWatched.coerceIn(0f, 1f)
        val threshold = watchedThreshold.coerceIn(
            UserPreferencesDataStore.MIN_WATCHED_THRESHOLD,
            UserPreferencesDataStore.MAX_WATCHED_THRESHOLD
        )
        return when {
            clamped >= threshold -> WatchExitAction.STOP_AND_MARK_WATCHED
            clamped >= MIN_PAUSE_SCROBBLE_FRACTION -> WatchExitAction.PAUSE_SCROBBLE
            else -> WatchExitAction.NONE
        }
    }

    /**
     * Returns true when at least [persistIntervalMs] (15 seconds) have elapsed since the last Room save.
     */
    fun shouldPersistSnapshot(
        nowMs: Long,
        lastPersistAtMs: Long,
        persistIntervalMs: Long = PERSIST_INTERVAL_MS
    ): Boolean = (nowMs - lastPersistAtMs) >= persistIntervalMs

    /**
     * Pure deterministic state step advancing [session] by a tick at [nowMs].
     * Used by both the live coroutine monitor and Robolectric unit tests.
     */
    fun advanceSessionTick(
        session: ActiveWatchSession,
        nowMs: Long,
        targetIsForeground: Boolean
    ): ActiveWatchSession {
        val deltaMs = (nowMs - session.lastTickAtMs).coerceIn(0L, 60_000L)
        val countedMs = if (targetIsForeground) session.accumulatedForegroundMs + deltaMs else session.accumulatedForegroundMs
        return session.copy(
            accumulatedForegroundMs = countedMs,
            lastTickAtMs = nowMs,
            hasEnteredTargetApp = session.hasEnteredTargetApp || targetIsForeground,
            isTargetAppForeground = targetIsForeground
        )
    }

    /**
     * Starts live foreground tracking for a Heat VOD or VOD Ultra playback session.
     */
    fun startSession(
        context: Context,
        progressRepo: WatchProgressRepository,
        traktHub: TraktHubManager,
        mediaKey: String,
        cardKey: String,
        title: String,
        isShow: Boolean,
        tmdbId: Int,
        traktId: Int,
        imdbId: String = "",
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        episodeTitle: String = "",
        episodeOverview: String = "",
        episodeAirDate: String? = null,
        episodeStillUrl: String? = null,
        runtimeMinutes: Int,
        targetPackage: String,
        watchedThreshold: Float = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD,
        shouldScrobbleTrakt: Boolean = true,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) {
        if (targetPackage !in AutopilotController.SUPPORTED_VOD_PACKAGES) return
        if (isShow && (seasonNumber == null || episodeNumber == null)) return

        val appCtx = context.applicationContext
        val safeRuntime = resolveRuntimeMinutes(runtimeMinutes.takeIf { it > 0 }, isShow)
        val safeThreshold = watchedThreshold.coerceIn(
            UserPreferencesDataStore.MIN_WATCHED_THRESHOLD,
            UserPreferencesDataStore.MAX_WATCHED_THRESHOLD
        )

        monitorJob?.cancel()
        activeAppContext = appCtx
        activeProgressRepo = progressRepo
        activeTraktHub = traktHub

        val now = nowProvider()
        val initial = ActiveWatchSession(
            mediaKey = mediaKey,
            cardKey = cardKey,
            title = title,
            isShow = isShow,
            tmdbId = tmdbId,
            traktId = traktId,
            imdbId = imdbId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            episodeTitle = episodeTitle,
            episodeOverview = episodeOverview,
            episodeAirDate = episodeAirDate,
            episodeStillUrl = episodeStillUrl,
            runtimeMinutes = safeRuntime,
            targetPackage = targetPackage,
            watchedThreshold = safeThreshold,
            shouldScrobbleTrakt = shouldScrobbleTrakt,
            startedAtMs = now,
            accumulatedForegroundMs = 0L,
            lastTickAtMs = now,
            lastPersistAtMs = now,
            hasEnteredTargetApp = false,
            isTargetAppForeground = true,
            completedAndStopped = false
        )
        currentSession = initial
        _activeSessionFlow.value = initial
        _livePercentWatchedFlow.value = 0f

        monitorJob = scope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                val session = currentSession ?: break
                if (session.completedAndStopped) break

                val tickNow = nowProvider()
                val inFrontFromUsage = runCatching {
                    AutopilotController.isAppInFront(session.targetPackage, appCtx)
                }.getOrNull()
                val withinGrace = (tickNow - session.startedAtMs) < LAUNCH_GRACE_WINDOW_MS
                val isForeground = when {
                    inFrontFromUsage != null -> inFrontFromUsage
                    session.isTargetAppForeground -> true
                    withinGrace -> true
                    else -> false
                }

                val updated = advanceSessionTick(session, tickNow, targetIsForeground = isForeground)
                currentSession = updated
                _activeSessionFlow.value = updated
                val pct = updated.percentWatched
                _livePercentWatchedFlow.value = pct

                // Reached watched threshold live while watching -> immediately persist & stop scrobble
                if (pct >= updated.watchedThreshold) {
                    finalizeSession(updated, reason = "threshold_reached")
                    break
                }

                // Persist live partial progress every 15 seconds while in Heat VOD / VOD Ultra
                if (isForeground && pct > 0.005f && shouldPersistSnapshot(tickNow, updated.lastPersistAtMs)) {
                    persistProgressToRoom(updated, pct)
                    val persisted = updated.copy(lastPersistAtMs = tickNow)
                    currentSession = persisted
                    _activeSessionFlow.value = persisted
                }

                // Exited target VOD app after playback started -> pause/stop scrobble & save final progress
                if (!isForeground && updated.hasEnteredTargetApp && !withinGrace) {
                    finalizeSession(updated, reason = "vod_app_exited")
                    break
                }
            }
        }
    }

    /**
     * Called directly from [VSeeAutopilotService.onAccessibilityEvent] on `TYPE_WINDOW_STATE_CHANGED`
     * with zero Room DB work on the main thread.
     */
    fun onForegroundPackageChanged(packageName: String) {
        lastDetectedVodPackage = if (packageName in AutopilotController.SUPPORTED_VOD_PACKAGES) {
            packageName
        } else {
            null
        }
        val session = currentSession ?: return
        if (session.completedAndStopped) return
        val now = System.currentTimeMillis()
        val isTarget = packageName == session.targetPackage
        val updated = advanceSessionTick(session, now, targetIsForeground = isTarget)
        currentSession = updated
        _activeSessionFlow.value = updated
        _livePercentWatchedFlow.value = updated.percentWatched

        if (!isTarget && updated.hasEnteredTargetApp) {
            scope.launch {
                finalizeSession(updated, reason = "accessibility_exit_to_$packageName")
            }
        }
    }

    /**
     * Called when vSeeTrakr's MainActivity resumes (`Lifecycle.Event.ON_RESUME`) after the user
     * backs out of Heat VOD or VOD Ultra.
     */
    fun finalizeIfReturnedToApp(hostPackageName: String) {
        val session = currentSession ?: return
        if (session.completedAndStopped) return
        val now = System.currentTimeMillis()
        // Only finalize if enough time elapsed that the user actually launched & returned
        if ((now - session.startedAtMs) < 3_000L && !session.hasEnteredTargetApp) return
        val updated = advanceSessionTick(session, now, targetIsForeground = false)
        currentSession = updated
        scope.launch {
            finalizeSession(updated, reason = "returned_to_$hostPackageName")
        }
    }

    fun clearSession() {
        monitorJob?.cancel()
        monitorJob = null
        currentSession = null
        lastDetectedVodPackage = null
        _activeSessionFlow.value = null
        _livePercentWatchedFlow.value = 0f
    }

    internal suspend fun finalizeSession(
        session: ActiveWatchSession,
        reason: String,
        progressRepoOverride: WatchProgressRepository? = null,
        traktHubOverride: TraktHubManager? = null,
        contextOverride: Context? = null
    ): WatchExitAction {
        if (session.completedAndStopped) return WatchExitAction.NONE
        val finalized = session.copy(completedAndStopped = true, isTargetAppForeground = false)
        if (currentSession?.mediaKey == session.mediaKey && currentSession?.startedAtMs == session.startedAtMs) {
            currentSession = null
            _activeSessionFlow.value = null
            monitorJob?.cancel()
            monitorJob = null
        }

        val percentDouble = computePercentWatchedDouble(finalized.accumulatedForegroundMs, finalized.runtimeMinutes)
        val pct = (percentDouble / 100.0).toFloat().coerceIn(0f, 1f)
        val action = evaluateExitAction(pct, finalized.watchedThreshold)
        val repo = progressRepoOverride ?: activeProgressRepo
        val hub = traktHubOverride ?: activeTraktHub
        val ctx = contextOverride ?: activeAppContext

        when (action) {
            WatchExitAction.STOP_AND_MARK_WATCHED -> {
                if (repo != null) {
                    persistProgressToRoom(finalized, maxOf(pct, finalized.watchedThreshold), repo)
                }
                if (finalized.isShow && finalized.seasonNumber != null && finalized.episodeNumber != null) {
                    recordCompletedEpisode(finalized.cardKey, finalized.seasonNumber, finalized.episodeNumber)
                    if (ctx != null) {
                        runCatching {
                            com.example.ember.EmberWatchedStore.markLocal(
                                context = ctx,
                                cardKey = finalized.cardKey,
                                season = finalized.seasonNumber,
                                episode = finalized.episodeNumber
                            )
                        }
                    }
                }
                if (finalized.shouldScrobbleTrakt) {
                    val stopPct = percentDouble.coerceIn(finalized.watchedThreshold * 100.0, 100.0)
                    val enqueued = if (ctx != null && traktHubOverride == null) {
                        WatchProgressSyncWorker.enqueueScrobbleStop(
                            context = ctx,
                            mediaKey = finalized.mediaKey,
                            isShow = finalized.isShow,
                            seasonNumber = finalized.seasonNumber ?: 0,
                            episodeNumber = finalized.episodeNumber ?: 0,
                            progressPercent = stopPct,
                            tmdbId = finalized.tmdbId,
                            traktId = finalized.traktId,
                            title = finalized.title,
                            emberCardKey = finalized.cardKey
                        )
                    } else {
                        false
                    }
                    if (!enqueued && hub != null) {
                        runCatching {
                            hub.sendScrobble(
                                action = "stop",
                                isTvShow = finalized.isShow,
                                traktId = finalized.traktId,
                                tmdbId = finalized.tmdbId,
                                season = finalized.seasonNumber,
                                episode = finalized.episodeNumber,
                                progress = stopPct
                            )
                        }
                    }
                }
                Log.i(TAG, "Finalized '${finalized.title}' ($reason): STOP_AND_MARK_WATCHED (${percentDouble.toInt()}%)")
            }
            WatchExitAction.PAUSE_SCROBBLE -> {
                if (repo != null) {
                    persistProgressToRoom(finalized, pct, repo)
                }
                if (finalized.shouldScrobbleTrakt) {
                    val pausePct = percentDouble.coerceIn(5.0, 99.0)
                    val enqueued = if (ctx != null && traktHubOverride == null) {
                        WatchProgressSyncWorker.enqueueScrobblePause(
                            context = ctx,
                            mediaKey = finalized.mediaKey,
                            isShow = finalized.isShow,
                            seasonNumber = finalized.seasonNumber ?: 0,
                            episodeNumber = finalized.episodeNumber ?: 0,
                            progressPercent = pausePct,
                            tmdbId = finalized.tmdbId,
                            traktId = finalized.traktId,
                            title = finalized.title,
                            emberCardKey = finalized.cardKey
                        )
                    } else {
                        false
                    }
                    if (!enqueued && hub != null) {
                        runCatching {
                            hub.sendScrobble(
                                action = "pause",
                                isTvShow = finalized.isShow,
                                traktId = finalized.traktId,
                                tmdbId = finalized.tmdbId,
                                season = finalized.seasonNumber,
                                episode = finalized.episodeNumber,
                                progress = pausePct
                            )
                        }
                    }
                }
                Log.i(TAG, "Finalized '${finalized.title}' ($reason): PAUSE_SCROBBLE (${percentDouble.toInt()}%)")
            }
            WatchExitAction.NONE -> {
                Log.d(TAG, "Finalized '${finalized.title}' ($reason): under 5% (${percentDouble.toInt()}%), skipped")
            }
        }
        return action
    }

    private suspend fun persistProgressToRoom(
        session: ActiveWatchSession,
        fraction: Float,
        repoOverride: WatchProgressRepository? = null
    ) {
        val repo = repoOverride ?: activeProgressRepo ?: return
        runCatching {
            if (session.isShow && session.seasonNumber != null && session.episodeNumber != null) {
                repo.recordEpisodeProgress(
                    showMediaKey = session.mediaKey,
                    seasonNumber = session.seasonNumber,
                    episodeNumber = session.episodeNumber,
                    progress = fraction,
                    showTmdbId = session.tmdbId,
                    showImdbId = session.imdbId,
                    title = session.episodeTitle,
                    overview = session.episodeOverview,
                    airDate = session.episodeAirDate,
                    isAvailable = true,
                    runtimeMinutes = session.runtimeMinutes,
                    stillUrl = session.episodeStillUrl,
                    traktId = session.traktId,
                    emberCardKey = session.cardKey
                )
            } else if (!session.isShow) {
                repo.recordMovieProgress(
                    mediaKey = session.mediaKey,
                    progress = fraction,
                    tmdbId = session.tmdbId,
                    traktId = session.traktId,
                    imdbId = session.imdbId,
                    title = session.title,
                    runtimeMinutes = session.runtimeMinutes,
                    emberCardKey = session.cardKey
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed persisting live watch progress for ${session.mediaKey}", err)
        }
    }
}
