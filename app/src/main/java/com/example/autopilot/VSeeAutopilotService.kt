package com.example.autopilot

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Toast
import com.example.data.local.VSeeTrakrDatabase
import com.example.model.MediaType

/**
 * Rebuilt vSeeTrakr Autopilot Accessibility Service with full Watch on vSeeBox parity
 * for Android 14 / vSeeBox V6 Plus:
 *
 * 1. **Heat VOD (`com.google.heatvod`)**:
 *    - Detects `.MainActivity` after splash sign-in so [HeatVodLaunchActivity] fires direct
 *      PlayActivity/DetailActivity handoffs immediately.
 *    - Runs full Accessibility / programmatic D-pad Autopilot when a Heat VOD [AutopilotJob]
 *      is active: opens search, enters sanitized title, selects matching Movie or TV Show
 *      (with year disambiguation), navigates to target Season & Episode, and starts playback
 *      with zero additional user input.
 * 2. **VOD Ultra (`com.google.heatvodultra`)**:
 *    - Opens search, enters sanitized title (with clipboard paste + IME Enter fallback),
 *      picks best matching card (year-aware), scrolls seasons & episodes with settle-wait
 *      and programmatic D-pad fallback, starts playback automatically when `autoPlay` is ON,
 *      and auto-confirms the "restore the last playback progress" dialog for 15 seconds.
 * 3. **Live TV (`com.google.heatlive`, `com.google.liveultra`, `com.google.liveultraplus`)**:
 *    - Auto-tunes channels via [LiveTuner] with a non-blocking "Switching to…" pill.
 */
class VSeeAutopilotService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())

    private enum class DpadKey { UP, DOWN, LEFT, RIGHT, CENTER }

    private enum class VodRunStage { Waiting, Searched, Opened }

    private class VodRunState(val jobId: String, val targetPackage: String) {
        var stage = VodRunStage.Waiting
        var searchedAt = 0L
        var scrolls = 0
        var lastDown: Boolean? = null
        var careful = false
        var layout: String? = null
        var scrolledAt: String? = null
        var waits = 0
        var focused = 0
        var seasonClickAttempts = 0
        var playAttempts = 0
        var homeSearchDpadAttempts = 0
        var detailWaitTicks = 0
        var splashWaitTicks = 0
        var dpadActionFailures = 0
        var keyActionRestricted = false
    }

    private var vodState: VodRunState? = null
    private var resumeUntil = 0L
    private var resumeTargetPackage: String? = null
    private val vodTick = Runnable { vodStep() }
    private val resumeTick = Runnable { resumeStep() }
    private var guidanceOverlay: View? = null
    private val hideGuidanceOverlayTick = Runnable { hideGuidanceOverlay() }

    // --- Live TV tuning state ---
    @Volatile
    private var activeTune: LiveTuner.Tune? = null
    private var tuneSeen = false
    private var tuningOverlay: View? = null
    private val tuneTick = Runnable { tuneStep() }

    // --- Video playback accessibility event throttle (500ms) ---
    @Volatile
    private var lastPlaybackEventAtMs: Long = 0L

    /**
     * Lazy Room database accessor guarded with defensive error handling.
     * VSeeTrakrDatabase.getInstance() is configured with fallbackToDestructiveMigration(dropAllTables = true).
     * Never initialized eagerly during onCreate()/onServiceConnected() so early DB issues
     * can never crash or unbind the AccessibilityService on Android 14 / vSeeBox V6 Pro.
     */
    internal val lazyDatabase: VSeeTrakrDatabase? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        try {
            VSeeTrakrDatabase.getInstance(applicationContext)
        } catch (t: Throwable) {
            Log.w(TAG, "Lazy Room initialization deferred after error", t)
            null
        }
    }

    override fun onCreate() {
        try {
            super.onCreate()
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in onCreate", t)
        }
    }

    override fun onServiceConnected() {
        try {
            super.onServiceConnected()
            // Reinforce Android 14 TV AccessibilityServiceInfo flags programmatically without
            // touching Room DB or network on the main thread during bind.
            runCatching {
                val info = serviceInfo
                if (info != null) {
                    info.eventTypes =
                        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                            AccessibilityEvent.TYPE_VIEW_FOCUSED
                    info.feedbackType = android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC
                    info.flags =
                        android.accessibilityservice.AccessibilityServiceInfo.DEFAULT or
                            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                            android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                            android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                    info.notificationTimeout = 100L
                    // Filter target packages dynamically in Kotlin so Android 14 TV never drops binding
                    info.packageNames = null
                    serviceInfo = info
                }
            }
            isServiceBoundAtomic.set(true)
            _isServiceBound.value = true
            AutopilotController.setServiceConnected(true, this)
            Log.i(TAG, "vSeeTrakr Autopilot Accessibility Service connected (SDK ${Build.VERSION.SDK_INT})")
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in onServiceConnected", t)
        }
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        try {
            cancelAllWork()
            isServiceBoundAtomic.set(false)
            _isServiceBound.value = false
            AutopilotController.setServiceConnected(false, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in onUnbind", t)
        }
        return try {
            super.onUnbind(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in super.onUnbind", t)
            false
        }
    }

    override fun onDestroy() {
        try {
            cancelAllWork()
            isServiceBoundAtomic.set(false)
            _isServiceBound.value = false
            AutopilotController.setServiceConnected(false, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in onDestroy", t)
        }
        try {
            super.onDestroy()
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in super.onDestroy", t)
        }
    }

    override fun onInterrupt() {
        try {
            handler.removeCallbacks(vodTick)
            handler.removeCallbacks(tuneTick)
            handler.removeCallbacks(resumeTick)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in onInterrupt", t)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            val pkg = event?.packageName?.toString()
            if (!pkg.isNullOrBlank() && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                WatchSessionTracker.onForegroundPackageChanged(pkg)
                val hasPendingTwoStage = AutopilotController.onHeatVodHome != null ||
                    AutopilotStateHolder.peekHeatVodLaunch() != null
                when (
                    val bounceDecision = VodBounceRetryManager.onWindowTransition(
                        foregroundPackage = pkg,
                        className = event.className?.toString(),
                        ownPackage = packageName,
                        hasPendingTwoStageLaunch = hasPendingTwoStage
                    )
                ) {
                    is VodBounceDecision.Retry -> {
                        val target = bounceDecision.target
                        val msg = "VOD bounced on \"${target.title}\" — retrying (${bounceDecision.attempt}/${bounceDecision.maxRetries})…"
                        com.example.diagnostics.DebugLogBuffer.add("VOD_RETRY", msg)
                        AutopilotController.publishStatus(msg)
                        handler.postDelayed({
                            if (target.targetPackage == HeatVodLauncher.HEAT_VOD) {
                                HeatVodLauncher.openInHeatVod(
                                    context = applicationContext,
                                    contentId = target.contentId,
                                    title = target.title,
                                    isShow = target.isShow,
                                    year = target.year,
                                    autoPlay = target.autoPlay,
                                    episode = target.episodePayload,
                                    tmdbId = target.tmdbId,
                                    imdbId = target.imdbId,
                                    seasonNumber = target.seasonNumber,
                                    episodeNumber = target.episodeNumber,
                                    isBounceRetry = true
                                )
                            } else {
                                UltraAutopilot.launchAndAutopilot(
                                    context = applicationContext,
                                    title = target.title,
                                    mediaType = if (target.isShow) com.example.model.MediaType.SHOW else com.example.model.MediaType.MOVIE,
                                    releaseYear = target.year.takeIf { it > 1900 },
                                    seasonNumber = target.seasonNumber,
                                    episodeNumber = target.episodeNumber,
                                    autoPlay = target.autoPlay
                                )
                            }
                        }, 650L)
                        return
                    }
                    is VodBounceDecision.ReturnToApp -> {
                        VodBounceRetryManager.returnToVSeeTrakrHome(
                            context = applicationContext,
                            reason = "VOD bounced ${bounceDecision.totalAttempts} times for \"${bounceDecision.target.title}\" — returned to vSeeTrakr."
                        )
                        return
                    }
                    VodBounceDecision.Ignore -> Unit
                }
            }
            // Dynamic Kotlin package filter (XML intentionally omits android:packageNames)
            if (pkg != null && pkg !in TARGET_PACKAGES) return

            // 1. Heat VOD splash-ready notification (two-stage Splash -> MainActivity -> Detail/Play)
            if (pkg == HeatVodLauncher.HEAT_VOD &&
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            ) {
                val cls = event.className?.toString().orEmpty()
                val isHeatHomeWindow = cls.endsWith(".MainActivity") ||
                    cls.endsWith(".HomeActivity") ||
                    (cls.contains("chuangkevideo", ignoreCase = true) &&
                        !cls.contains("Splash", ignoreCase = true) &&
                        !cls.contains("Login", ignoreCase = true) &&
                        !cls.contains("Detail", ignoreCase = true) &&
                        !cls.contains("Play", ignoreCase = true))
                if (isHeatHomeWindow) {
                    val activeCallback = AutopilotController.onHeatVodHome
                    if (activeCallback != null) {
                        activeCallback.invoke()
                    } else {
                        val pending = AutopilotStateHolder.consumeHeatVodLaunch()
                        if (pending != null) {
                            dispatchPendingHeatVodOnHome(pending)
                        }
                    }
                }
            }

            // 2. Live TV auto-tuning
            if (pkg in LiveTuner.TUNABLE) {
                val t = activeTune ?: return
                handler.removeCallbacks(tuneTick)
                handler.postDelayed(tuneTick, if (t.stage == LiveTuner.Stage.Search) 80L else 300L)
                return
            }

            // 3. Unified VOD Autopilot (BOTH Heat VOD and VOD Ultra) & post-play resume confirmation
            val job = AutopilotController.activeJob.value
            if (job == null) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val inPlayback = WatchSessionTracker.isVodPlayerSessionActive()
                if (shouldThrottlePlaybackEvent(
                        eventType = event?.eventType ?: 0,
                        isPlaybackActive = inPlayback,
                        hasActiveAutopilotJob = false,
                        hasActiveLiveTune = activeTune != null,
                        nowElapsedMs = nowElapsed,
                        lastPlaybackEventMs = lastPlaybackEventAtMs
                    )
                ) {
                    return
                }
                if (inPlayback && (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                        event?.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED)
                ) {
                    lastPlaybackEventAtMs = nowElapsed
                }
                if (nowElapsed < resumeUntil &&
                    (pkg == null || pkg == resumeTargetPackage || pkg in AutopilotController.SUPPORTED_VOD_PACKAGES)
                ) {
                    handler.removeCallbacks(resumeTick)
                    handler.postDelayed(resumeTick, 200L)
                }
                return
            }
            if (pkg != null && pkg != job.targetPackage) return

            handler.removeCallbacks(vodTick)
            handler.postDelayed(vodTick, if (scrollingToEpisode(job)) 200L else 320L)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch handling accessibility event", t)
        }
    }

    private fun dispatchPendingHeatVodOnHome(pending: PendingHeatVodLaunch) {
        handler.postDelayed({
            runCatching {
                val trampoline = android.content.Intent(this, HeatVodLaunchActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(HeatVodLaunchActivity.EXTRA_ID, pending.contentId)
                    putExtra(HeatVodLaunchActivity.EXTRA_TITLE, pending.title)
                    putExtra(HeatVodLaunchActivity.EXTRA_TMDB_ID, pending.tmdbId)
                    putExtra(HeatVodLaunchActivity.EXTRA_IMDB_ID, pending.imdbId)
                    putExtra(HeatVodLaunchActivity.EXTRA_SHOW, pending.isTvShow)
                    putExtra(HeatVodLaunchActivity.EXTRA_YEAR, pending.releaseYear)
                    putExtra(HeatVodLaunchActivity.EXTRA_AUTO_PLAY, pending.autoPlay)
                    putExtra(HeatVodLaunchActivity.EXTRA_SKIP_SPLASH, true)
                    pending.seasonNumber?.let { putExtra(HeatVodLaunchActivity.EXTRA_SEASON, it) }
                    pending.episodeNumber?.let { putExtra(HeatVodLaunchActivity.EXTRA_EPISODE, it) }
                    pending.episodePayload?.let { ep ->
                        putExtra(HeatVodLaunchActivity.EXTRA_EP_INDEX, ep.index)
                        putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_IDS, ep.ids)
                        putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_TITLES, ep.titles)
                    }
                }
                startActivity(trampoline)
            }.onFailure { err ->
                Log.w(TAG, "Failed dispatching HeatVodLaunchActivity for pending launch", err)
            }
        }, 350L)
    }

    internal fun kickVodJob() {
        val job = AutopilotController.activeJob.value
        vodState = job?.let { VodRunState(it.id, it.targetPackage) }
        if (job != null) {
            copyToClipboard(job.title)
        }
        handler.removeCallbacks(vodTick)
        handler.postDelayed(vodTick, 450L)
    }

    internal fun startLiveTune(tune: LiveTuner.Tune) {
        activeTune = tune
        tuneSeen = false
        handler.removeCallbacks(tuneTick)
        handler.postDelayed(tuneTick, 500L)
        handler.post { showTuningOverlay(tune.name) }
    }

    internal fun cancelAllWork() {
        vodState = null
        activeTune = null
        tuneSeen = false
        resumeUntil = 0L
        resumeTargetPackage = null
        handler.removeCallbacksAndMessages(null)
        handler.post {
            hideTuningOverlay()
            hideGuidanceOverlay()
        }
    }

    // --- PROGRAMMATIC D-PAD & KEY DISPATCH (Android 13+/14 vSeeBox V6 Plus) ---

    private fun pressDpad(key: DpadKey): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val action = when (key) {
                DpadKey.UP -> GLOBAL_ACTION_DPAD_UP
                DpadKey.DOWN -> GLOBAL_ACTION_DPAD_DOWN
                DpadKey.LEFT -> GLOBAL_ACTION_DPAD_LEFT
                DpadKey.RIGHT -> GLOBAL_ACTION_DPAD_RIGHT
                DpadKey.CENTER -> GLOBAL_ACTION_DPAD_CENTER
            }
            val dispatched = runCatching { performGlobalAction(action) }.getOrDefault(false)
            if (dispatched) {
                vodState?.dpadActionFailures = 0
                return true
            }
            vodState?.let { it.dpadActionFailures++ }
        } else {
            vodState?.let { it.dpadActionFailures++ }
        }
        return false
    }

    private fun copyToClipboard(text: String) {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("vSeeTrakr Autopilot", text))
        }
    }

    private fun enterQueryText(input: AccessibilityNodeInfo, query: String): Boolean {
        input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val setOk = input.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
            }
        )
        if (!setOk) {
            copyToClipboard(query)
            input.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return true
    }

    // --- LIVE TV TUNER ---

    private fun tuneStep() {
        try {
            val t = activeTune ?: return
            handler.removeCallbacks(tuneTick)
            handler.postDelayed(tuneTick, if (t.stage == LiveTuner.Stage.Search) 120L else 700L)

            val root = rootInActiveWindow
            val onScreen = root?.packageName?.toString()
            if (onScreen == t.pkg) {
                tuneSeen = true
            } else if (tuneSeen && onScreen != null) {
                activeTune = null
                handler.removeCallbacks(tuneTick)
                hideTuningOverlay()
                Log.i(TAG, "live autopilot: ${t.number} ${t.name}: user left for $onScreen, stopped")
                return
            }

            val result = LiveTuner.step(this, root, t)
            if (result != null) {
                activeTune = null
                handler.removeCallbacks(tuneTick)
                hideTuningOverlay()
                Log.i(TAG, "live autopilot: ${t.number} ${t.name}: $result")
                if (result != LiveTuner.Result.Tuned) {
                    LiveTuner.fallback(this, t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in tuneStep", t)
        }
    }

    private fun showTuningOverlay(channelName: String) {
        hideTuningOverlay()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dp = resources.displayMetrics.density
        val label = TextView(this).apply {
            text = "Switching to $channelName…"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding((22 * dp).toInt(), (10 * dp).toInt(), (22 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 24 * dp
                setColor(Color.parseColor("#E60A0E16"))
                setStroke((2 * dp).toInt(), Color.parseColor("#F5C518"))
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (48 * dp).toInt()
        }
        runCatching {
            wm.addView(label, params)
            tuningOverlay = label
        }.onFailure {
            Log.w(TAG, "live autopilot: unable to show tuning overlay", it)
        }
    }

    private fun hideTuningOverlay() {
        val v = tuningOverlay ?: return
        tuningOverlay = null
        runCatching {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v)
        }
    }

    private fun showGuidanceOverlay(headline: String, steps: List<String>) {
        handler.post {
            hideGuidanceOverlay()
            val wm = runCatching { getSystemService(WINDOW_SERVICE) as? WindowManager }.getOrNull()
            if (wm == null) {
                showToast("$headline — ${steps.firstOrNull().orEmpty()}")
                return@post
            }
            val dp = resources.displayMetrics.density
            val body = buildString {
                append(headline)
                steps.take(3).forEachIndexed { idx, step ->
                    append('\n').append(idx + 1).append(". ").append(step)
                }
            }
            val banner = TextView(this).apply {
                text = body
                setTextColor(Color.WHITE)
                textSize = 15f
                maxLines = 6
                setLineSpacing(4f * dp, 1f)
                setPadding((20 * dp).toInt(), (14 * dp).toInt(), (20 * dp).toInt(), (14 * dp).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 18 * dp
                    setColor(Color.parseColor("#EE0B101A"))
                    setStroke((2 * dp).toInt(), Color.parseColor("#F5C518"))
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (36 * dp).toInt()
            }
            runCatching {
                wm.addView(banner, params)
                guidanceOverlay = banner
                handler.removeCallbacks(hideGuidanceOverlayTick)
                handler.postDelayed(hideGuidanceOverlayTick, GUIDANCE_OVERLAY_MS)
            }.onFailure { err ->
                Log.w(TAG, "autopilot: unable to show guidance overlay, falling back to toast", err)
                showToast("$headline: ${steps.joinToString(" ")}")
            }
        }
    }

    private fun hideGuidanceOverlay() {
        handler.removeCallbacks(hideGuidanceOverlayTick)
        val v = guidanceOverlay ?: return
        guidanceOverlay = null
        runCatching {
            (getSystemService(WINDOW_SERVICE) as? WindowManager)?.removeView(v)
        }
    }

    private fun reportRestrictedKeyFallback(
        state: VodRunState,
        job: AutopilotJob,
        stage: AutopilotStage,
        reason: String
    ) {
        state.keyActionRestricted = true
        copyToClipboard(job.title)
        val steps = AutopilotController.buildKeyPressSteps(
            targetPackage = job.targetPackage,
            title = job.title,
            stage = stage,
            seasonNumber = job.seasonNumber,
            episodeNumber = job.episodeNumber
        )
        val appLabel = if (job.targetPackage == HeatVodLauncher.HEAT_VOD) "Heat" else "Ultra"
        val guidance = AutopilotFallbackGuidance(
            targetPackage = job.targetPackage,
            targetAppName = appLabel,
            title = job.title,
            seasonNumber = job.seasonNumber,
            episodeNumber = job.episodeNumber,
            reason = reason,
            keyPressSteps = steps,
            restrictedSettingsBlocked = AutopilotController.isRestrictedSettings(this),
            clipboardCopied = true
        )
        Log.i(TAG, "autopilot: fallback guidance for \"${job.title}\" in $appLabel ($reason)")
        if (vodState === state) vodState = null
        handler.removeCallbacks(vodTick)
        AutopilotController.publishFallbackGuidance(guidance)
        AutopilotController.cancelJob(reason)
        showGuidanceOverlay("Remote Handoff ($appLabel) — $reason", steps)
    }

    // --- POST-PLAY RESUME CONFIRMATION (BOTH VOD ULTRA & HEAT VOD) ---

    private fun watchForResume(targetPackage: String) {
        resumeTargetPackage = targetPackage
        resumeUntil = SystemClock.elapsedRealtime() + RESUME_WATCH_MS
        handler.removeCallbacks(resumeTick)
        handler.postDelayed(resumeTick, 500L)
    }

    private fun resumeStep() {
        try {
            if (SystemClock.elapsedRealtime() > resumeUntil) return
            handler.removeCallbacks(resumeTick)
            handler.postDelayed(resumeTick, 700L)
            val root = rootInActiveWindow ?: return
            val activePkg = root.packageName?.toString()
            if (activePkg != resumeTargetPackage && activePkg !in AutopilotController.SUPPORTED_VOD_PACKAGES) return

            val hasResumePrompt =
                root.findAccessibilityNodeInfosByText("restore the last playback progress").isNotEmpty() ||
                    root.findAccessibilityNodeInfosByText("Continue watching").isNotEmpty() ||
                    root.findAccessibilityNodeInfosByText("Resume from").isNotEmpty()
            if (!hasResumePrompt) return

            val confirmNode = listOf("Confirm", "Resume", "Continue", "OK", "Yes").firstNotNullOfOrNull { label ->
                root.findAccessibilityNodeInfosByText(label).firstOrNull {
                    it.isVisibleToUser && it.text?.toString()?.trim().equals(label, ignoreCase = true)
                }
            } ?: return

            activateNode(confirmNode)
            Log.i(TAG, "autopilot: confirmed resume dialog in $activePkg")
            resumeUntil = 0L
            resumeTargetPackage = null
            handler.removeCallbacks(resumeTick)
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in resumeStep", t)
        }
    }

    // --- UNIFIED VOD AUTOPILOT LOOP ---

    private fun vodStep() {
        try {
            val job = AutopilotController.activeJob.value ?: return
            if (job.targetPackage !in AutopilotController.SUPPORTED_VOD_PACKAGES) return

            val state = vodState?.takeIf { it.jobId == job.id }
                ?: VodRunState(job.id, job.targetPackage).also { vodState = it }

            if (System.currentTimeMillis() > job.deadlineMs) {
                Log.i(TAG, "autopilot: timed out on \"${job.title}\" in ${job.targetDisplayName} at ${state.stage}")
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = job.stage,
                    reason = "Autopilot timed out — finish with your remote (title copied)"
                )
                return
            }

            handler.removeCallbacks(vodTick)
            handler.postDelayed(vodTick, if (scrollingToEpisode(job)) EPISODE_STEP_MS else 850L)

            val root = rootInActiveWindow
            if (root == null || root.packageName?.toString() != job.targetPackage) return

            when (job.targetPackage) {
                HeatVodLauncher.VOD_ULTRA -> stepVodUltra(root, state, job)
                HeatVodLauncher.HEAT_VOD -> stepHeatVod(root, state, job)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Defensive catch in vodStep", t)
        }
    }

    // --- VOD ULTRA ENGINE (Verified Ember view IDs + D-pad / Year Disambiguation) ---

    private fun stepVodUltra(
        root: AccessibilityNodeInfo,
        state: VodRunState,
        job: AutopilotJob
    ) {
        val pkg = HeatVodLauncher.VOD_ULTRA
        val epPair = if (job.isEpisodeLaunch) job.seasonNumber!! to job.episodeNumber!! else null

        // 1. Title detail page with episode list (for specific episode launches)
        if (epPair != null) {
            node(root, pkg, "vgv_episode")?.let { seasons ->
                state.detailWaitTicks = 0
                val pageTitle = node(root, pkg, "movie_name")?.text
                if (state.stage != VodRunStage.Opened &&
                    AutopilotMatcher.normalizeTitle(pageTitle) != AutopilotMatcher.normalizeTitle(job.title)
                ) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    return
                }
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.SELECTING_SEASON_EPISODE) }
                if (vodUltraEpisodeStep(root, seasons, state, job, epPair.first, epPair.second)) {
                    val msg = if (job.autoPlay) {
                        "Playing '${job.title}' (S%02d : E%02d) in Ultra".format(epPair.first, epPair.second)
                    } else {
                        "Ready: '${job.title}' (S%02d : E%02d) in Ultra".format(epPair.first, epPair.second)
                    }
                    finishJobSuccess(msg, pkg, job.autoPlay)
                }
                return
            }
        }

        // 2. Title detail page (Play button visible)
        (node(root, pkg, "play_text_v") ?: findPlayButtonGeneric(root))?.let { play ->
            val pageTitle = node(root, pkg, "movie_name")?.text
            val titleMatches = state.stage == VodRunStage.Opened ||
                AutopilotMatcher.normalizeTitle(pageTitle) == AutopilotMatcher.normalizeTitle(job.title)
            if (titleMatches) {
                // For TV shows with a target episode, wait briefly for the season/episode grid
                // (vgv_episode) to inflate instead of prematurely clicking generic Play (S01E01).
                if (epPair != null && state.detailWaitTicks < DETAIL_EPISODE_WAIT_TICKS) {
                    state.detailWaitTicks++
                    return
                }
                if (epPair != null) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                        reason = "Episode list did not appear in Ultra — select S%02d : E%02d manually".format(epPair.first, epPair.second)
                    )
                    return
                }
                if (job.autoPlay) {
                    AutopilotController.updateJob { it.copy(stage = AutopilotStage.TRIGGERING_PLAYBACK) }
                    if (!activateNode(play) && state.dpadActionFailures >= 1) {
                        reportRestrictedKeyFallback(
                            state = state,
                            job = job,
                            stage = AutopilotStage.TRIGGERING_PLAYBACK,
                            reason = "Android 14 restricted Play key action in Ultra"
                        )
                        return
                    }
                    finishJobSuccess("Playing '${job.title}' in Ultra", pkg, autoPlay = true)
                } else {
                    finishJobSuccess("Opened '${job.title}' in Ultra", pkg, autoPlay = false)
                }
                return
            }
            performGlobalAction(GLOBAL_ACTION_BACK)
            return
        }

        // 3. Search screen: enter sanitized query & select best matching card
        (node(root, pkg, "tv_activity_vod_search_input") ?: findSearchEditText(root))?.let { input ->
            val wanted = AutopilotMatcher.sanitizeSearchQuery(job.title)
            if (input.text?.toString()?.equals(wanted, ignoreCase = true) != true) {
                enterQueryText(input, wanted)
                state.stage = VodRunStage.Searched
                state.searchedAt = SystemClock.elapsedRealtime()
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.TYPING_QUERY) }
                return
            }
            AutopilotController.updateJob { it.copy(stage = AutopilotStage.SELECTING_RESULT) }
            val match = bestResultById(root, pkg, "movie_name", job) ?: findBestResultGeneric(root, job)
            if (match != null) {
                if (!activateNode(match) && state.dpadActionFailures >= 1) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.SELECTING_RESULT,
                        reason = "Android 14 restricted remote OK key action in Ultra"
                    )
                    return
                }
                state.stage = VodRunStage.Opened
                state.detailWaitTicks = 0
            } else if (SystemClock.elapsedRealtime() - state.searchedAt > SEARCH_NO_MATCH_MS) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_RESULT,
                    reason = "No automatic match for '${job.title}' in Ultra — pick with remote"
                )
            }
            return
        }

        // 4. Home screen: open Search (wait briefly for splash, then D-pad fallback with restriction detection)
        val searchNode = node(root, pkg, "iv_activity_main_search") ?: findSearchButtonGeneric(root)
        if (searchNode != null) {
            if (state.stage == VodRunStage.Waiting) {
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.OPENING_SEARCH) }
                if (!activateNode(searchNode) && state.dpadActionFailures >= 1) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.OPENING_SEARCH,
                        reason = "Android 14 restricted Accessibility click/D-pad actions in Ultra"
                    )
                }
            }
            return
        }
        if (state.stage == VodRunStage.Waiting) {
            if (state.splashWaitTicks < 2) {
                state.splashWaitTicks++
                return
            }
            if (state.homeSearchDpadAttempts < 6) {
                state.homeSearchDpadAttempts++
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.OPENING_SEARCH) }
                val dispatched = when (state.homeSearchDpadAttempts) {
                    1, 2 -> pressDpad(DpadKey.UP)
                    3 -> pressDpad(DpadKey.LEFT)
                    4 -> pressDpad(DpadKey.CENTER)
                    5 -> pressDpad(DpadKey.RIGHT)
                    else -> pressDpad(DpadKey.CENTER)
                }
                if (!dispatched && state.dpadActionFailures >= 2) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.OPENING_SEARCH,
                        reason = "Android 14 restricted Accessibility D-pad key actions in Ultra"
                    )
                }
            } else {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.OPENING_SEARCH,
                    reason = "Could not open Search automatically in Ultra — use remote"
                )
            }
        }
    }

    private fun vodUltraEpisodeStep(
        root: AccessibilityNodeInfo,
        seasons: AccessibilityNodeInfo,
        state: VodRunState,
        job: AutopilotJob,
        season: Int,
        episode: Int
    ): Boolean {
        val pkg = HeatVodLauncher.VOD_ULTRA
        if (state.scrolls > MAX_SCROLLS) {
            giveUpOnEpisode(state, job, "couldn't reach S$season E$episode")
            return false
        }
        val headers = all(root, pkg, "tv_item_detail_row_header").mapNotNull { h ->
            AutopilotMatcher.parseSeasonNumber(h.text)?.let { it to h }
        }
        if (headers.isEmpty()) return false

        val header = headers.firstOrNull { it.first == season }?.second
        val layout = headers.joinToString(",") { (n, h) ->
            "$n@" + Rect().also { h.getBoundsInScreen(it) }.top
        }
        if (header == null) {
            val dir = AutopilotMatcher.computeScrollDirection(
                visibleNumbersInOrder = headers.map { it.first },
                target = season,
                defaultDescending = true
            )
            if (dir == Int.MIN_VALUE) {
                giveUpOnEpisode(state, job, "season $season not listed")
                return false
            }
            scrollSeasons(state, job, seasons, layout, down = dir > 0, why = "season $season not found")
            return false
        }

        val hb = Rect().also { header.getBoundsInScreen(it) }
        val sb = Rect().also { seasons.getBoundsInScreen(it) }
        val scrollUp = {
            scrollSeasons(state, job, seasons, layout, true, "season $season episodes out of reach")
            false
        }
        val row = all(root, pkg, "row_content")
            .map { it to Rect().also { r -> it.getBoundsInScreen(r) } }
            .filter { it.second.top >= hb.top }
            .minByOrNull { it.second.top }?.first ?: return scrollUp()
        val rb = Rect().also { row.getBoundsInScreen(it) }

        val bringUp = {
            val card = all(root, pkg, "movie_item_root_v").firstOrNull { c ->
                val b = Rect().also { c.getBoundsInScreen(it) }
                b.top >= rb.top && b.top < rb.bottom
            }
            if (card != null && state.focused < FOCUS_TRIES) {
                state.focused++
                state.scrolls++
                if (!card.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
                    if (!pressDpad(DpadKey.DOWN)) scrollUp()
                }
                false
            } else {
                scrollUp()
            }
        }

        val eps = all(root, pkg, "tv_item_series_episode").mapNotNull { t ->
            val b = Rect().also { t.getBoundsInScreen(it) }
            if (b.top < rb.top || b.bottom > rb.bottom + 2) return@mapNotNull null
            AutopilotMatcher.parseEpisodeNumber(t.text)?.let {
                Triple(it, t, b.left)
            }
        }.sortedBy { it.third }

        if (eps.isEmpty()) {
            return if (rb.bottom >= sb.bottom - 4) bringUp() else false
        }

        eps.firstOrNull { it.first == episode }?.let { (_, epNode, _) ->
            AutopilotController.updateJob {
                it.copy(
                    seasonSelected = true,
                    stage = if (job.autoPlay) AutopilotStage.TRIGGERING_PLAYBACK else AutopilotStage.COMPLETED
                )
            }
            if (job.autoPlay) {
                activateNode(epNode)
            } else {
                focusCard(epNode)
            }
            return true
        }

        val numbers = eps.map { it.first }
        val dir = AutopilotMatcher.computeScrollDirection(
            visibleNumbersInOrder = numbers,
            target = episode,
            defaultDescending = true
        )
        if (dir == Int.MIN_VALUE) {
            giveUpOnEpisode(state, job, "episode $episode not listed in season $season")
            return false
        }
        state.scrolls++
        val forward = dir > 0
        val away = if (forward) {
            kotlin.math.min(kotlin.math.abs(numbers.min() - episode), kotlin.math.abs(episode - numbers.max()))
        } else {
            kotlin.math.min(kotlin.math.abs(episode - numbers.max()), kotlin.math.abs(numbers.min() - episode))
        }
        val moves = away.coerceIn(1, ROW_MOVES)
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        var moved = 0
        while (moved < moves && row.performAction(action)) moved++
        if (moved == 0) {
            val dpadOk = pressDpad(if (forward) DpadKey.RIGHT else DpadKey.LEFT)
            if (!dpadOk) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                    reason = "Android 14 restricted episode navigation keys in Ultra"
                )
            }
        }
        return false
    }

    // --- HEAT VOD ENGINE (Full Search -> Select -> Season/Episode -> Auto-Play Parity) ---

    private fun stepHeatVod(
        root: AccessibilityNodeInfo,
        state: VodRunState,
        job: AutopilotJob
    ) {
        val pkg = HeatVodLauncher.HEAT_VOD
        val epPair = if (job.isEpisodeLaunch) job.seasonNumber!! to job.episodeNumber!! else null

        // 1. Heat VOD Episode / Season Detail Page
        if (epPair != null && (state.stage == VodRunStage.Opened || hasEpisodeUi(root))) {
            if (heatVodEpisodeStep(root, state, job, epPair.first, epPair.second)) {
                val msg = if (job.autoPlay) {
                    "Playing '${job.title}' (S%02d : E%02d) in Heat".format(epPair.first, epPair.second)
                } else {
                    "Ready: '${job.title}' (S%02d : E%02d) in Heat".format(epPair.first, epPair.second)
                }
                finishJobSuccess(msg, pkg, job.autoPlay)
                return
            }
            if (hasEpisodeUi(root)) return
        }

        // 2. Heat VOD Title Detail Page (Play / Watch button)
        val playButton = findHeatVodPlayButton(root, pkg)
        if (playButton != null && (state.stage == VodRunStage.Opened || pageContainsTitle(root, job.title))) {
            // If it's a show with a target episode and episodes aren't visible yet, open Episodes/Season tab
            // and wait for episode controls instead of clicking generic Play (which may start S01E01).
            if (epPair != null) {
                val episodesTab = findNodeByExactLabels(root, listOf("Episodes", "Episode", "Seasons", "Season ${epPair.first}"))
                if (episodesTab != null && state.seasonClickAttempts < 3) {
                    state.seasonClickAttempts++
                    AutopilotController.updateJob { it.copy(stage = AutopilotStage.SELECTING_SEASON_EPISODE) }
                    if (!activateNode(episodesTab) && state.dpadActionFailures >= 1) {
                        reportRestrictedKeyFallback(
                            state = state,
                            job = job,
                            stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                            reason = "Android 14 restricted episode tab selection in Heat"
                        )
                    }
                    return
                }
                if (state.detailWaitTicks < DETAIL_EPISODE_WAIT_TICKS) {
                    state.detailWaitTicks++
                    return
                }
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                    reason = "Select S%02d : E%02d with your remote in Heat".format(epPair.first, epPair.second)
                )
                return
            }
            if (job.autoPlay) {
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.TRIGGERING_PLAYBACK) }
                if (!activateNode(playButton) && state.dpadActionFailures >= 1) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.TRIGGERING_PLAYBACK,
                        reason = "Android 14 restricted Play key action in Heat"
                    )
                    return
                }
                finishJobSuccess("Playing '${job.title}' in Heat", pkg, autoPlay = true)
            } else {
                finishJobSuccess("Opened '${job.title}' in Heat", pkg, autoPlay = false)
            }
            return
        }

        // 3. Heat VOD Search Screen (EditText present)
        val searchInput = findHeatVodSearchInput(root, pkg)
        if (searchInput != null) {
            val wanted = AutopilotMatcher.sanitizeSearchQuery(job.title)
            val currentText = searchInput.text?.toString().orEmpty()
            if (!currentText.equals(wanted, ignoreCase = true)) {
                enterQueryText(searchInput, wanted)
                // Also tap an explicit search/go button if Heat VOD exposes one beside the EditText
                findNodeByExactLabels(root, listOf("Search", "Go", "OK"))?.let { btn ->
                    if (btn != searchInput) activateNode(btn)
                }
                state.stage = VodRunStage.Searched
                state.searchedAt = SystemClock.elapsedRealtime()
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.TYPING_QUERY) }
                return
            }
            AutopilotController.updateJob { it.copy(stage = AutopilotStage.SELECTING_RESULT) }
            val match = bestResultById(root, pkg, "tv_title", job)
                ?: bestResultById(root, pkg, "movie_name", job)
                ?: bestResultById(root, pkg, "tv_name", job)
                ?: findBestResultGeneric(root, job)
            if (match != null) {
                if (!activateNode(match) && state.dpadActionFailures >= 1) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.SELECTING_RESULT,
                        reason = "Android 14 restricted result selection key in Heat"
                    )
                    return
                }
                state.stage = VodRunStage.Opened
                state.detailWaitTicks = 0
            } else if (SystemClock.elapsedRealtime() - state.searchedAt > SEARCH_NO_MATCH_MS) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_RESULT,
                    reason = "No automatic match for '${job.title}' in Heat — pick with remote"
                )
            }
            return
        }

        // 4. Heat VOD Home Screen: open Search (button or VodSearchActivity fallback)
        if (state.stage == VodRunStage.Waiting) {
            val searchBtn = findHeatVodSearchButton(root, pkg)
            if (searchBtn != null) {
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.OPENING_SEARCH) }
                if (!activateNode(searchBtn) && state.dpadActionFailures >= 1) {
                    if (!HeatVodLauncher.searchInHeatVod(this, AutopilotMatcher.sanitizeSearchQuery(job.title))) {
                        reportRestrictedKeyFallback(
                            state = state,
                            job = job,
                            stage = AutopilotStage.OPENING_SEARCH,
                            reason = "Android 14 restricted Accessibility click/D-pad actions in Heat"
                        )
                    } else {
                        state.stage = VodRunStage.Searched
                        state.searchedAt = SystemClock.elapsedRealtime()
                    }
                }
            } else {
                // Direct search intent shortcut supported by Heat VOD
                AutopilotController.updateJob { it.copy(stage = AutopilotStage.OPENING_SEARCH) }
                if (HeatVodLauncher.searchInHeatVod(this, AutopilotMatcher.sanitizeSearchQuery(job.title))) {
                    state.stage = VodRunStage.Searched
                    state.searchedAt = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    private fun heatVodEpisodeStep(
        root: AccessibilityNodeInfo,
        state: VodRunState,
        job: AutopilotJob,
        season: Int,
        episode: Int
    ): Boolean {
        if (state.scrolls > MAX_SCROLLS) {
            reportRestrictedKeyFallback(
                state = state,
                job = job,
                stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                reason = "Couldn't scroll to S%02d : E%02d in Heat".format(season, episode)
            )
            return false
        }

        val allNodes = flattenVisibleNodes(root)
        val seasonNodes = allNodes.mapNotNull { n ->
            val label = n.text?.toString().orEmpty()
            if (label.length > 24) return@mapNotNull null
            val num = AutopilotMatcher.parseSeasonNumber(label) ?: return@mapNotNull null
            num to n
        }

        // 1. Select the target season tab/row if visible and not yet selected
        val targetSeasonNode = seasonNodes.firstOrNull { it.first == season }?.second
        if (seasonNodes.isNotEmpty() && targetSeasonNode == null) {
            val dir = AutopilotMatcher.computeScrollDirection(
                visibleNumbersInOrder = seasonNodes.map { it.first },
                target = season,
                defaultDescending = false
            )
            if (dir == Int.MIN_VALUE) {
                giveUpOnEpisode(state, job, "season $season not listed in Heat")
                return false
            }
            state.scrolls++
            val container = findScrollableAncestor(seasonNodes.first().second)
            val action = if (dir > 0) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (container?.performAction(action) != true) {
                if (!pressDpad(if (dir > 0) DpadKey.DOWN else DpadKey.UP)) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                        reason = "Android 14 restricted season scroll keys in Heat"
                    )
                }
            }
            return false
        }
        if (targetSeasonNode != null && !targetSeasonNode.isSelected && state.seasonClickAttempts < 2) {
            state.seasonClickAttempts++
            AutopilotController.updateJob { it.copy(stage = AutopilotStage.SELECTING_SEASON_EPISODE, seasonSelected = true) }
            if (!activateNode(targetSeasonNode) && state.dpadActionFailures >= 1) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                    reason = "Android 14 restricted season selection key in Heat"
                )
            }
            return false
        }

        // 2. Locate target episode card/button in the visible episode grid or list
        val episodeNodes = allNodes.mapNotNull { n ->
            val label = n.text?.toString()?.trim().orEmpty()
            if (label.isBlank() || label.length > 80) return@mapNotNull null
            if (AutopilotMatcher.parseSeasonNumber(label) != null && !label.contains("E", ignoreCase = true)) {
                return@mapNotNull null
            }
            val epNum = AutopilotMatcher.parseEpisodeNumber(label) ?: return@mapNotNull null
            val bounds = Rect().also { n.getBoundsInScreen(it) }
            Triple(epNum, n, bounds.top * 10_000 + bounds.left)
        }.sortedBy { it.third }

        if (episodeNodes.isEmpty()) return false

        episodeNodes.firstOrNull { it.first == episode }?.let { (_, epNode, _) ->
            AutopilotController.updateJob {
                it.copy(
                    seasonSelected = true,
                    stage = if (job.autoPlay) AutopilotStage.TRIGGERING_PLAYBACK else AutopilotStage.COMPLETED
                )
            }
            if (job.autoPlay) {
                if (!activateNode(epNode) && state.dpadActionFailures >= 1) {
                    reportRestrictedKeyFallback(
                        state = state,
                        job = job,
                        stage = AutopilotStage.TRIGGERING_PLAYBACK,
                        reason = "Android 14 restricted episode Play key in Heat"
                    )
                    return false
                }
            } else {
                focusCard(epNode)
            }
            return true
        }

        val visibleEpNums = episodeNodes.map { it.first }.distinct()
        val dir = AutopilotMatcher.computeScrollDirection(
            visibleNumbersInOrder = visibleEpNums,
            target = episode,
            defaultDescending = false
        )
        if (dir == Int.MIN_VALUE) {
            giveUpOnEpisode(state, job, "episode $episode not listed in Heat season $season")
            return false
        }
        state.scrolls++
        val epContainer = findScrollableAncestor(episodeNodes.first().second)
        val action = if (dir > 0) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (epContainer?.performAction(action) != true) {
            if (!pressDpad(if (dir > 0) DpadKey.RIGHT else DpadKey.LEFT)) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                    reason = "Android 14 restricted episode scroll keys in Heat"
                )
            }
        }
        return false
    }

    // --- SHARED HELPERS ---

    private fun finishJobSuccess(msg: String, pkg: String, autoPlay: Boolean) {
        Log.i(TAG, "autopilot: $msg")
        vodState = null
        handler.removeCallbacks(vodTick)
        AutopilotController.completeJob(msg)
        showToast(msg)
        if (autoPlay) watchForResume(pkg)
    }

    private fun scrollSeasons(
        state: VodRunState,
        job: AutopilotJob,
        seasons: AccessibilityNodeInfo,
        layout: String,
        down: Boolean,
        why: String
    ) {
        state.lastDown?.let { if (it != down) state.careful = true }
        state.lastDown = down
        if (state.careful) {
            val settled = layout == state.layout && layout != state.scrolledAt
            state.layout = layout
            if (!settled && state.waits++ < SETTLE_LOOKS) return
            state.waits = 0
            state.scrolledAt = layout
        }
        state.scrolls++
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (!seasons.performAction(action)) {
            if (!pressDpad(if (down) DpadKey.DOWN else DpadKey.UP)) {
                reportRestrictedKeyFallback(
                    state = state,
                    job = job,
                    stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                    reason = "Android 14 restricted season scroll keys ($why)"
                )
            }
        }
    }

    private fun scrollingToEpisode(job: AutopilotJob): Boolean =
        job.isEpisodeLaunch && vodState?.stage == VodRunStage.Opened

    private fun giveUpOnEpisode(state: VodRunState, job: AutopilotJob, why: String) {
        Log.i(TAG, "autopilot: \"${job.title}\": $why; leaving on title page")
        val steps = AutopilotController.buildKeyPressSteps(
            targetPackage = job.targetPackage,
            title = job.title,
            stage = AutopilotStage.SELECTING_SEASON_EPISODE,
            seasonNumber = job.seasonNumber,
            episodeNumber = job.episodeNumber
        )
        val appLabel = if (job.targetPackage == HeatVodLauncher.HEAT_VOD) "Heat" else "Ultra"
        if (vodState === state) vodState = null
        handler.removeCallbacks(vodTick)
        AutopilotController.publishFallbackGuidance(
            AutopilotFallbackGuidance(
                targetPackage = job.targetPackage,
                targetAppName = appLabel,
                title = job.title,
                seasonNumber = job.seasonNumber,
                episodeNumber = job.episodeNumber,
                reason = "Opened '${job.title}' in $appLabel ($why)",
                keyPressSteps = steps,
                restrictedSettingsBlocked = AutopilotController.isRestrictedSettings(this)
            )
        )
        AutopilotController.cancelJob("Opened '${job.title}' in $appLabel ($why)")
        showGuidanceOverlay("Select Episode in $appLabel", steps)
    }

    private fun all(root: AccessibilityNodeInfo, pkg: String, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").filter { it.isVisibleToUser }

    private fun node(root: AccessibilityNodeInfo, pkg: String, id: String): AccessibilityNodeInfo? =
        all(root, pkg, id).firstOrNull()

    private fun bestResultById(
        root: AccessibilityNodeInfo,
        pkg: String,
        id: String,
        job: AutopilotJob
    ): AccessibilityNodeInfo? {
        val nodes = all(root, pkg, id)
        if (nodes.isEmpty()) return null
        val candidates = nodes.map { n ->
            val txt = n.text?.toString().orEmpty()
            val parentText = n.parent?.let { collectDirectChildText(it) }.orEmpty()
            AutopilotMatcher.ResultCandidate(
                title = txt,
                year = AutopilotMatcher.extractYear(txt) ?: AutopilotMatcher.extractYear(parentText),
                isShowHint = inferShowHint(parentText)
            )
        }
        val bestIdx = AutopilotMatcher.pickBestResultIndex(
            candidates = candidates,
            wantedTitle = job.title,
            wantedYear = job.releaseYear,
            wantedIsShow = job.mediaType == MediaType.SHOW
        ) ?: return null
        return findClickableOrFocusableTarget(nodes[bestIdx])
    }

    private fun findBestResultGeneric(
        root: AccessibilityNodeInfo,
        job: AutopilotJob
    ): AccessibilityNodeInfo? {
        val visible = flattenVisibleNodes(root).filter { n ->
            val txt = n.text?.toString()?.trim().orEmpty()
            txt.length >= 2 && txt.length <= 90 &&
                !n.className?.toString().orEmpty().contains("EditText", ignoreCase = true)
        }
        if (visible.isEmpty()) return null
        val candidates = visible.map { n ->
            val txt = n.text?.toString().orEmpty()
            val parentText = n.parent?.let { collectDirectChildText(it) }.orEmpty()
            AutopilotMatcher.ResultCandidate(
                title = txt,
                year = AutopilotMatcher.extractYear(txt) ?: AutopilotMatcher.extractYear(parentText),
                isShowHint = inferShowHint(parentText)
            )
        }
        val bestIdx = AutopilotMatcher.pickBestResultIndex(
            candidates = candidates,
            wantedTitle = job.title,
            wantedYear = job.releaseYear,
            wantedIsShow = job.mediaType == MediaType.SHOW
        ) ?: return null
        return findClickableOrFocusableTarget(visible[bestIdx])
    }

    private fun findHeatVodSearchButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? =
        listOf("iv_search", "search_btn", "btn_search", "iv_activity_main_search", "tv_search")
            .firstNotNullOfOrNull { node(root, pkg, it) }
            ?: findSearchButtonGeneric(root)

    private fun findHeatVodSearchInput(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? =
        listOf("et_search", "search_input", "et_input", "tv_activity_vod_search_input")
            .firstNotNullOfOrNull { node(root, pkg, it) }
            ?: findSearchEditText(root)

    private fun findHeatVodPlayButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? =
        listOf("btn_play", "tv_play", "play_btn", "play_text_v", "ll_play")
            .firstNotNullOfOrNull { node(root, pkg, it) }
            ?: findPlayButtonGeneric(root)

    private fun findSearchButtonGeneric(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        flattenVisibleNodes(root).firstOrNull { n ->
            val label = (n.contentDescription?.toString() ?: n.text?.toString()).orEmpty().trim()
            val id = n.viewIdResourceName.orEmpty().lowercase()
            (label.equals("Search", ignoreCase = true) || id.contains("search")) &&
                !n.className?.toString().orEmpty().contains("EditText", ignoreCase = true)
        }

    private fun findSearchEditText(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        flattenVisibleNodes(root).firstOrNull { n ->
            n.isEditable || n.className?.toString().orEmpty().contains("EditText", ignoreCase = true)
        }

    private fun findPlayButtonGeneric(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findNodeByExactLabels(root, listOf("Play", "Play Now", "Watch", "Watch Now", "Resume"))

    private fun findNodeByExactLabels(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            val hit = root.findAccessibilityNodeInfosByText(label).firstOrNull { n ->
                n.isVisibleToUser && n.text?.toString()?.trim().equals(label, ignoreCase = true)
            }
            if (hit != null) return hit
        }
        return null
    }

    private fun hasEpisodeUi(root: AccessibilityNodeInfo): Boolean {
        val visible = flattenVisibleNodes(root)
        val seasonHits = visible.count { AutopilotMatcher.parseSeasonNumber(it.text) != null }
        val episodeHits = visible.count { AutopilotMatcher.parseEpisodeNumber(it.text) != null }
        return seasonHits >= 1 && episodeHits >= 1
    }

    private fun pageContainsTitle(root: AccessibilityNodeInfo, title: String): Boolean {
        val want = AutopilotMatcher.normalizeTitle(title)
        if (want.isBlank()) return false
        return flattenVisibleNodes(root).any { n ->
            val cand = AutopilotMatcher.normalizeTitle(n.text)
            cand == want || (want.length >= 4 && cand.startsWith(want))
        }
    }

    private fun inferShowHint(text: String): Boolean? = when {
        text.contains("Season", ignoreCase = true) || text.contains("Episode", ignoreCase = true) ||
            text.contains("TV", ignoreCase = true) -> true
        text.contains("Movie", ignoreCase = true) || text.contains("Film", ignoreCase = true) -> false
        else -> null
    }

    private fun collectDirectChildText(parent: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        for (i in 0 until parent.childCount) {
            val child = parent.getChild(i) ?: continue
            child.text?.let { sb.append(' ').append(it) }
        }
        return sb.toString()
    }

    private fun flattenVisibleNodes(root: AccessibilityNodeInfo, maxNodes: Int = 260): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(64)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && result.size < maxNodes) {
            val cur = queue.removeFirst()
            if (cur.isVisibleToUser) {
                result.add(cur)
            }
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return result
    }

    private fun findScrollableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node.parent
        while (cur != null) {
            if (cur.isScrollable) return cur
            cur = cur.parent
        }
        return null
    }

    private fun findClickableOrFocusableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = node
        while (cur != null) {
            if (cur.isClickable || cur.isFocusable) return cur
            cur = cur.parent
        }
        return node
    }

    /**
     * Activates a UI node reliably on Android TV: tries `ACTION_CLICK` on the nearest clickable
     * ancestor, and if rejected (common on Leanback TV cards), focuses the node and dispatches
     * `GLOBAL_ACTION_DPAD_CENTER` via the Android 13+/14 Accessibility D-pad API.
     */
    private fun activateNode(n: AccessibilityNodeInfo): Boolean {
        var target: AccessibilityNodeInfo? = n
        while (target != null && !target.isClickable) target = target.parent
        val clickable = target ?: n
        if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        focusCard(n)
        return pressDpad(DpadKey.CENTER)
    }

    private fun focusCard(n: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = n
        while (target != null && !target.isFocusable && !target.isClickable) target = target.parent
        (target ?: n).performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }

    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "VSeeAutopilotService"
        private const val MAX_SCROLLS = 40
        private const val EPISODE_STEP_MS = 450L
        private const val ROW_MOVES = 12
        private const val SETTLE_LOOKS = 6
        private const val FOCUS_TRIES = 4
        private const val DETAIL_EPISODE_WAIT_TICKS = 3
        private const val GUIDANCE_OVERLAY_MS = 9_000L
        private const val RESUME_WATCH_MS = 15_000L
        private const val SEARCH_NO_MATCH_MS = 8_000L
        internal const val VIDEO_PLAYBACK_THROTTLE_MS = 500L

        /**
         * Throttles noisy window-content/focus AccessibilityEvents to once every 500ms while video
         * playback is active and no Autopilot navigation job or Live TV tune is in flight.
         */
        internal fun shouldThrottlePlaybackEvent(
            eventType: Int,
            isPlaybackActive: Boolean,
            hasActiveAutopilotJob: Boolean,
            hasActiveLiveTune: Boolean,
            nowElapsedMs: Long,
            lastPlaybackEventMs: Long
        ): Boolean {
            if (!isPlaybackActive || hasActiveAutopilotJob || hasActiveLiveTune) return false
            val isNoisyEvent = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
            if (!isNoisyEvent) return false
            return lastPlaybackEventMs > 0L && (nowElapsedMs - lastPlaybackEventMs) < VIDEO_PLAYBACK_THROTTLE_MS
        }

        /** Dynamic Kotlin package filter (replaces hardcoded XML android:packageNames). */
        val TARGET_PACKAGES: Set<String> = setOf(
            HeatVodLauncher.HEAT_VOD,
            HeatVodLauncher.VOD_ULTRA,
            LiveTuner.HEAT_LIVE,
            LiveTuner.LIVE_ULTRA,
            LiveTuner.LIVE_ULTRA_PLUS
        )

        /** Thread-safe AtomicBoolean + StateFlow publishing live AccessibilityService bind state. */
        val isServiceBoundAtomic: java.util.concurrent.atomic.AtomicBoolean =
            java.util.concurrent.atomic.AtomicBoolean(false)

        private val _isServiceBound = kotlinx.coroutines.flow.MutableStateFlow(false)
        val isServiceBound: kotlinx.coroutines.flow.StateFlow<Boolean> = _isServiceBound

        internal fun searchText(title: String): String =
            AutopilotMatcher.sanitizeSearchQuery(title)
    }
}
