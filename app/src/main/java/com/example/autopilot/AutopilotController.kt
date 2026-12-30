package com.example.autopilot

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import com.example.model.MediaType
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

enum class AutopilotStage(val label: String) {
    IDLE("Idle"),
    LAUNCHING_APP("Opening VOD app"),
    OPENING_SEARCH("Opening Search"),
    TYPING_QUERY("Entering title"),
    SELECTING_RESULT("Selecting matching title"),
    SELECTING_SEASON_EPISODE("Selecting season & episode"),
    TRIGGERING_PLAYBACK("Starting playback"),
    COMPLETED("Ready"),
    CANCELLED("Cancelled"),
    TIMED_OUT("Timed out")
}

data class AutopilotJob(
    val id: String = UUID.randomUUID().toString(),
    val targetPackage: String,
    val targetDisplayName: String,
    val title: String,
    val releaseYear: Int,
    val mediaType: MediaType,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val autoPlay: Boolean = true,
    val stage: AutopilotStage = AutopilotStage.LAUNCHING_APP,
    val startedAtMs: Long = System.currentTimeMillis(),
    val deadlineMs: Long = System.currentTimeMillis() + 60_000L,
    val seasonSelected: Boolean = false,
    val scrollAttempts: Int = 0
) {
    val isEpisodeLaunch: Boolean
        get() = seasonNumber != null && seasonNumber > 0 && episodeNumber != null && episodeNumber > 0
}

/**
 * Snapshot of Android 14 / vSeeBox V6 Plus Autopilot readiness and restricted-settings status.
 */
data class AutopilotDiagnostics(
    val serviceEnabled: Boolean,
    val serviceConnected: Boolean,
    val restrictedSettingsBlocked: Boolean,
    val supportsGlobalDpadActions: Boolean,
    val heatVodInstalled: Boolean,
    val vodUltraInstalled: Boolean,
    val adbUnlockCommand: String
)

/**
 * Structured fallback remote-control guidance emitted when Accessibility is disabled,
 * Android 14 restricts Accessibility D-pad/key actions, or Autopilot needs user handoff.
 */
data class AutopilotFallbackGuidance(
    val targetPackage: String,
    val targetAppName: String,
    val title: String,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val reason: String,
    val keyPressSteps: List<String>,
    val restrictedSettingsBlocked: Boolean = false,
    val clipboardCopied: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Pure, deterministic matching and list-navigation helpers shared by Heat VOD and VOD Ultra
 * Autopilot routines. Isolated here so matching, year disambiguation, and season/episode
 * scroll direction math can be exhaustively verified in JVM unit tests.
 */
object AutopilotMatcher {
    private val SEASON_PATTERNS = listOf(
        Regex("""(?i)\bseason\s*(\d+)\b"""),
        Regex("""(?i)^\s*s0*(\d+)\s*(?:$|\(|:|-)"""),
        Regex("""(?i)\bs0*(\d+)\s*e\d+\b""")
    )

    private val EPISODE_PATTERNS = listOf(
        Regex("""(?i)\bs\d+\s*e0*(\d+)\b"""),
        Regex("""(?i)\b(?:episode|ep\.?)\s*0*(\d+)\b"""),
        Regex("""(?i)^\s*e0*(\d+)\b"""),
        Regex("""^\s*0*(\d+)\s*(?:\.|\-|:|\)|$)""")
    )

    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")

    data class ResultCandidate(
        val title: String,
        val year: Int? = null,
        val isShowHint: Boolean? = null
    )

    private val BRACKETED_TAG_REGEX = Regex("""[\(\[\{]\s*(?:4k|uhd|hd|cam|hd-?cam|ts|telesync|screener|19\d{2}|20\d{2})\s*[\)\]\}]""", RegexOption.IGNORE_CASE)

    fun sanitizeSearchQuery(title: String): String =
        title.replace(BRACKETED_TAG_REGEX, " ")
            .uppercase(Locale.US)
            .map { c -> if (c.isLetterOrDigit() || c in " '.:&-/") c else ' ' }
            .joinToString("")
            .replace(Regex(" +"), " ")
            .trim()
            .take(32)

    fun normalizeTitle(raw: CharSequence?): String =
        raw?.toString()?.lowercase(Locale.US)?.filter { it.isLetterOrDigit() }.orEmpty()

    fun extractYear(raw: CharSequence?): Int? {
        val text = raw?.toString().orEmpty()
        return YEAR_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /**
     * Picks the best matching search result index using normalized title equality/prefix/containment
     * plus release-year disambiguation (so remakes like "Dune" 1984 vs 2021 resolve cleanly).
     */
    fun pickBestResultIndex(
        candidates: List<ResultCandidate>,
        wantedTitle: String,
        wantedYear: Int = 0,
        wantedIsShow: Boolean? = null
    ): Int? {
        val want = normalizeTitle(wantedTitle)
        if (want.isBlank() || candidates.isEmpty()) return null

        var bestIndex: Int? = null
        var bestScore = Int.MIN_VALUE

        candidates.forEachIndexed { idx, candidate ->
            val candTitleClean = candidate.title.replace(Regex("""\(\s*(?:19|20)\d{2}\s*\)"""), "").trim()
            val cand = normalizeTitle(candTitleClean)
            if (cand.isBlank()) return@forEachIndexed

            var score = when {
                cand == want -> 100
                cand.startsWith(want) || (want.startsWith(cand) && cand.length >= 4) -> 70
                cand.contains(want) && want.length >= 4 -> 50
                want.contains(cand) && cand.length >= 5 -> 40
                else -> 0
            }
            if (score <= 0) return@forEachIndexed

            val candYear = candidate.year ?: extractYear(candidate.title)
            if (wantedYear > 1900 && candYear != null && candYear > 1900) {
                score += when {
                    candYear == wantedYear -> 25
                    kotlin.math.abs(candYear - wantedYear) == 1 -> 10
                    else -> -20
                }
            }
            if (wantedIsShow != null && candidate.isShowHint != null) {
                score += if (wantedIsShow == candidate.isShowHint) 10 else -15
            }

            if (score > bestScore) {
                bestScore = score
                bestIndex = idx
            }
        }
        return bestIndex?.takeIf { bestScore >= 40 }
    }

    fun parseSeasonNumber(raw: CharSequence?): Int? {
        val text = raw?.toString()?.trim().orEmpty()
        if (text.isBlank()) return null
        for (regex in SEASON_PATTERNS) {
            val hit = regex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (hit != null && hit >= 0) return hit
        }
        return null
    }

    fun parseEpisodeNumber(raw: CharSequence?): Int? {
        val text = raw?.toString()?.trim().orEmpty()
        if (text.isBlank()) return null
        for (regex in EPISODE_PATTERNS) {
            val hit = regex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (hit != null && hit > 0) return hit
        }
        return null
    }

    /**
     * Computes scroll direction for a visible list of season or episode numbers.
     * Returns:
     * - `0` if [target] is currently visible
     * - `+1` to scroll forward / down / right
     * - `-1` to scroll backward / up / left
     * - `Int.MIN_VALUE` if [target] lies strictly between min and max visible numbers (missing from list)
     */
    fun computeScrollDirection(
        visibleNumbersInOrder: List<Int>,
        target: Int,
        defaultDescending: Boolean
    ): Int {
        if (visibleNumbersInOrder.isEmpty()) return +1
        if (target in visibleNumbersInOrder) return 0
        val minVal = visibleNumbersInOrder.min()
        val maxVal = visibleNumbersInOrder.max()
        if (target in (minVal + 1) until maxVal) return Int.MIN_VALUE

        val descending = if (visibleNumbersInOrder.size >= 2 && visibleNumbersInOrder.first() != visibleNumbersInOrder.last()) {
            visibleNumbersInOrder.first() > visibleNumbersInOrder.last()
        } else {
            defaultDescending
        }

        return if (descending) {
            if (target < minVal) +1 else -1
        } else {
            if (target > maxVal) +1 else -1
        }
    }
}

object AutopilotController {

    private const val OP_RESTRICTED = "android:access_restricted_settings"
    private const val ACTION_ACCESSIBILITY_DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    private const val SOURCE_DOWNLOADED_FILE = 3
    private const val SOURCE_LOCAL_FILE = 4

    const val WATCH_ON_VSEEBOX_PACKAGE = "app.ember.tv"

    val SUPPORTED_VOD_PACKAGES: Set<String> = setOf(
        HeatVodLauncher.HEAT_VOD,
        HeatVodLauncher.VOD_ULTRA
    )

    /**
     * Silent optional check for legacy companion package `app.ember.tv`.
     * vSeeTrakr operates 100% standalone when this returns false.
     */
    fun isWatchOnVseeBoxInstalled(context: Context): Boolean =
        HeatVodLauncher.isInstalled(context, WATCH_ON_VSEEBOX_PACKAGE)

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _activeJob = MutableStateFlow<AutopilotJob?>(null)
    val activeJob: StateFlow<AutopilotJob?> = _activeJob.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _fallbackGuidance = MutableStateFlow<AutopilotFallbackGuidance?>(null)
    val fallbackGuidance: StateFlow<AutopilotFallbackGuidance?> = _fallbackGuidance.asStateFlow()

    @Volatile
    internal var serviceInstance: VSeeAutopilotService? = null

    /** Called on the main thread when Heat VOD's home screen finishes splash sign-in. */
    @Volatile
    var onHeatVodHome: (() -> Unit)? = null

    fun setServiceConnected(connected: Boolean, service: VSeeAutopilotService? = null) {
        serviceInstance = if (connected) service else null
        _serviceConnected.value = connected
        if (!connected) {
            _activeJob.value = null
        }
    }

    /**
     * Checks whether PACKAGE_USAGE_STATS access has been granted for UsageStatsManager fallback
     * when AccessibilityService is restricted on Android 14 / vSeeBox firmware.
     */
    fun hasUsageStatsPermission(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /**
     * Queries [UsageStatsManager] for the most recently resumed foreground `(packageName, className)`
     * within [lookbackMs]. Returns null if UsageStats permission is not granted or unavailable.
     */
    fun detectForegroundComponentViaUsageStats(
        context: Context,
        lookbackMs: Long = 30_000L
    ): Pair<String, String?>? {
        if (!hasUsageStatsPermission(context)) return null
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val end = System.currentTimeMillis()
            val start = (end - lookbackMs).coerceAtLeast(0L)
            val events = usm.queryEvents(start, end) ?: return null
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestCls: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isForegroundEvent =
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        @Suppress("DEPRECATION")
                        (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
                if (isForegroundEvent && !event.packageName.isNullOrBlank()) {
                    latestPkg = event.packageName
                    latestCls = event.className
                }
            }
            latestPkg?.let { it to latestCls }
        }.getOrNull()
    }

    /**
     * Returns true when Heat VOD has transitioned past SplashActivity onto its MainActivity,
     * as detected via [UsageStatsManager] fallback when Accessibility is restricted.
     */
    fun isHeatVodHomeVisibleViaUsageStats(context: Context, lookbackMs: Long = 15_000L): Boolean {
        val component = detectForegroundComponentViaUsageStats(context, lookbackMs) ?: return false
        return component.first == HeatVodLauncher.HEAT_VOD &&
            component.second?.endsWith(".MainActivity") == true
    }

    /**
     * Returns true if [pkg] is currently in the foreground, false if another app is in front,
     * or null when neither Accessibility nor UsageStatsManager can determine foreground state.
     */
    fun isAppInFront(pkg: String, context: Context? = null): Boolean? {
        val service = serviceInstance
        if (service != null) {
            val activePkg = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull()
            if (activePkg != null) return activePkg == pkg
        }
        if (context != null) {
            val usageForeground = detectForegroundComponentViaUsageStats(context)
            if (usageForeground != null) {
                return usageForeground.first == pkg
            }
        }
        return null
    }

    /**
     * Returns true if Heat VOD is currently in the foreground, false if another app is in front,
     * or null when neither Accessibility nor UsageStatsManager is available.
     */
    fun heatVodInFront(context: Context? = null): Boolean? =
        isAppInFront(HeatVodLauncher.HEAT_VOD, context)

    /**
     * Requests Live TV auto-tuning via the running Accessibility service.
     * Returns false if the service is not active.
     */
    fun requestTune(number: Int, name: String, pkg: String = LiveTuner.HEAT_LIVE): Boolean {
        val service = serviceInstance ?: return false
        val tune = LiveTuner.Tune(
            number = number,
            name = name,
            deadline = SystemClock.elapsedRealtime() + LiveTuner.TIMEOUT_MS,
            pkg = pkg
        )
        service.startLiveTune(tune)
        return true
    }

    fun isServiceEnabled(context: Context): Boolean {
        if (_serviceConnected.value) return true
        return try {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            if (enabled.isBlank()) return false
            val expectedFlat = ComponentName(context, VSeeAutopilotService::class.java).flattenToString()
            val expectedShort = ComponentName(context, VSeeAutopilotService::class.java).flattenToShortString()
            enabled.split(':').any { token ->
                val trimmed = token.trim()
                trimmed.equals(expectedFlat, ignoreCase = true) ||
                    trimmed.equals(expectedShort, ignoreCase = true) ||
                    trimmed.endsWith("/${VSeeAutopilotService::class.java.name}", ignoreCase = true) ||
                    trimmed.endsWith("/.autopilot.VSeeAutopilotService", ignoreCase = true)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks whether Android 13+/14 restricted settings currently block toggling Accessibility
     * for sideloaded APKs on vSeeBox V6 Plus.
     */
    fun isRestrictedSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching {
            val ops = context.getSystemService(AppOpsManager::class.java)
            when (ops.unsafeCheckOpNoThrow(OP_RESTRICTED, Process.myUid(), context.packageName)) {
                AppOpsManager.MODE_ALLOWED -> false
                AppOpsManager.MODE_DEFAULT -> {
                    val source = context.packageManager.getInstallSourceInfo(context.packageName).packageSource
                    source == SOURCE_DOWNLOADED_FILE || source == SOURCE_LOCAL_FILE
                }
                else -> true
            }
        }.getOrDefault(false)
    }

    fun diagnose(context: Context): AutopilotDiagnostics {
        val enabled = isServiceEnabled(context)
        return AutopilotDiagnostics(
            serviceEnabled = enabled,
            serviceConnected = _serviceConnected.value,
            restrictedSettingsBlocked = !enabled && isRestrictedSettings(context),
            supportsGlobalDpadActions = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            heatVodInstalled = HeatVodLauncher.isInstalled(context, HeatVodLauncher.HEAT_VOD),
            vodUltraInstalled = HeatVodLauncher.isInstalled(context, HeatVodLauncher.VOD_ULTRA),
            adbUnlockCommand = adbUnlockCommand(context)
        )
    }

    fun buildAccessibilitySettingsIntents(context: Context): List<Intent> {
        val component = ComponentName(context, VSeeAutopilotService::class.java).flattenToString()
        return buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(ACTION_ACCESSIBILITY_DETAILS)
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, component)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            add(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun buildAppInfoIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Opens the app's own Accessibility switch directly on Android 11+, falling back to
     * `Settings.ACTION_ACCESSIBILITY_SETTINGS` or main Settings.
     */
    fun openAccessibilitySettings(context: Context): Boolean =
        buildAccessibilitySettingsIntents(context).any { intent ->
            runCatching { context.startActivity(intent) }.isSuccess
        }

    /**
     * Opens this app's Android App Info screen where Android 13+/14 users can tap
     * "Allow restricted settings" if sideloaded APKs have Accessibility locked.
     */
    fun openAppInfo(context: Context): Boolean =
        runCatching { context.startActivity(buildAppInfoIntent(context)) }.isSuccess

    /**
     * Android 14 smart helper: if restricted settings are blocking Accessibility, opens App Info
     * so the user can allow restricted settings first; otherwise opens Accessibility Settings directly.
     */
    fun openRestrictedSettingsGuide(context: Context): Boolean =
        if (isRestrictedSettings(context) && !isServiceEnabled(context)) {
            openAppInfo(context) || openAccessibilitySettings(context)
        } else {
            openAccessibilitySettings(context)
        }

    fun adbUnlockCommand(context: Context): String =
        "adb shell appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow"

    fun startMovieAutopilot(
        target: VodAppTarget,
        item: VodTitle,
        autoPlay: Boolean = true
    ): AutopilotJob = startJob(
        target = target,
        item = item,
        season = null,
        episode = null,
        episodeTitle = null,
        autoPlay = autoPlay
    )

    fun startShowEpisodeAutopilot(
        target: VodAppTarget,
        item: VodTitle,
        season: Int,
        episode: Int,
        episodeTitle: String? = null,
        autoPlay: Boolean = true
    ): AutopilotJob = startJob(
        target = target,
        item = item,
        season = season,
        episode = episode,
        episodeTitle = episodeTitle,
        autoPlay = autoPlay
    )

    fun startJob(
        target: VodAppTarget,
        item: VodTitle,
        season: Int?,
        episode: Int?,
        episodeTitle: String?,
        autoPlay: Boolean = true
    ): AutopilotJob {
        val now = System.currentTimeMillis()
        val hasEpisode = season != null && season > 0 && episode != null && episode > 0
        val timeoutMs = if (hasEpisode) 90_000L else 60_000L
        val job = AutopilotJob(
            targetPackage = target.packageName,
            targetDisplayName = target.displayName,
            title = item.title.trim(),
            releaseYear = item.releaseYear,
            mediaType = item.mediaType,
            seasonNumber = season?.takeIf { it > 0 },
            episodeNumber = episode?.takeIf { it > 0 },
            episodeTitle = episodeTitle?.trim()?.takeIf { it.isNotBlank() },
            autoPlay = autoPlay,
            stage = AutopilotStage.LAUNCHING_APP,
            startedAtMs = now,
            deadlineMs = now + timeoutMs
        )
        _fallbackGuidance.value = null
        _activeJob.value = job
        _statusMessage.value = "Autopilot: Opening ${target.displayName}…"
        serviceInstance?.kickVodJob()
        return job
    }

    fun updateJob(transform: (AutopilotJob) -> AutopilotJob) {
        val current = _activeJob.value ?: return
        val updated = transform(current)
        _activeJob.value = updated
        _statusMessage.value = "Autopilot: ${updated.stage.label} (${updated.targetDisplayName})"
    }

    fun completeJob(message: String) {
        _activeJob.value = null
        _fallbackGuidance.value = null
        _statusMessage.value = message
    }

    fun cancelJob(reason: String = "Autopilot cancelled") {
        _activeJob.value = null
        _statusMessage.value = reason
        serviceInstance?.cancelAllWork()
    }

    fun publishFallbackGuidance(guidance: AutopilotFallbackGuidance) {
        _fallbackGuidance.value = guidance
        _statusMessage.value = guidance.reason
    }

    fun clearFallbackGuidance() {
        _fallbackGuidance.value = null
    }

    fun publishStatus(message: String) {
        _statusMessage.value = message
    }

    /**
     * Builds concise, deterministic Android TV D-pad remote key-press prompts tailored to
     * Heat VOD (`com.google.heatvod`) or VOD Ultra (`com.google.heatvodultra`), current
     * autopilot stage, and movie vs. TV episode target.
     */
    fun buildKeyPressSteps(
        targetPackage: String,
        title: String,
        stage: AutopilotStage = AutopilotStage.LAUNCHING_APP,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null
    ): List<String> {
        val cleanTitle = title.trim().ifBlank { "the selected title" }
        val isHeat = targetPackage == HeatVodLauncher.HEAT_VOD
        val appLabel = if (isHeat) "Heat" else "Ultra"
        val hasEpisode = seasonNumber != null && seasonNumber > 0 && episodeNumber != null && episodeNumber > 0
        val epLabel = if (hasEpisode) {
            "S%02d : E%02d".format(Locale.US, seasonNumber, episodeNumber)
        } else null

        val episodeOrPlaySteps = if (hasEpisode && epLabel != null) {
            if (isHeat) {
                listOf(
                    "Use D-Pad Up/Down to select Season $seasonNumber and press OK.",
                    "Use D-Pad Left/Right to highlight $epLabel and press OK to play."
                )
            } else {
                listOf(
                    "Press D-Pad Down to scroll to Season $seasonNumber.",
                    "Press D-Pad Left/Right to highlight $epLabel and press OK to play."
                )
            }
        } else {
            listOf("Highlight Play and press OK to start \"$cleanTitle\".")
        }

        return when (stage) {
            AutopilotStage.SELECTING_SEASON_EPISODE,
            AutopilotStage.TRIGGERING_PLAYBACK -> episodeOrPlaySteps
            AutopilotStage.SELECTING_RESULT -> buildList {
                add("Use D-Pad to highlight \"$cleanTitle\" in $appLabel search results and press OK.")
                addAll(episodeOrPlaySteps)
            }
            else -> buildList {
                if (isHeat) {
                    add("Press D-Pad Up/Left to open Search in Heat (title copied to clipboard).")
                } else {
                    add("Press D-Pad Up → Left → OK to open Search in Ultra (title copied to clipboard).")
                }
                add("Paste or enter \"$cleanTitle\", highlight the matching card, and press OK.")
                addAll(episodeOrPlaySteps)
            }
        }
    }

    /**
     * Graceful disabled-Autopilot or restricted-key fallback: copies [clipboardText] to system
     * clipboard and displays an on-screen Android TV toast instructing the exact remote keys to press.
     */
    fun copyAndShowManualGuidance(
        context: Context,
        clipboardText: String,
        remoteInstructions: String
    ) {
        val cleanClip = clipboardText.trim()
        if (cleanClip.isNotEmpty()) {
            runCatching {
                val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("vSeeTrakr", cleanClip))
            }
        }
        runCatching {
            android.widget.Toast.makeText(
                context.applicationContext,
                remoteInstructions,
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
}

/**
 * Pending two-stage Heat VOD launch target armed before launching Heat VOD's SplashActivity.
 * Consumed by [VSeeAutopilotService] / [HeatVodLaunchActivity] once Heat VOD transitions from
 * Splash/Login to its MainActivity home window so `DetailActivity`/`PlayActivity` opens cleanly
 * on top without blind fixed-timer failures.
 */
@androidx.annotation.Keep
data class PendingHeatVodLaunch(
    val contentId: String,
    val title: String,
    val tmdbId: Int = 0,
    val imdbId: String = "",
    val isTvShow: Boolean = false,
    val releaseYear: Int = 0,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val autoPlay: Boolean = true,
    val episodePayload: EpisodeLaunchPayload? = null,
    val armedAtMs: Long = System.currentTimeMillis()
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis(), maxAgeMs: Long = 20_000L): Boolean =
        nowMs - armedAtMs > maxAgeMs
}

/**
 * Thread-safe state holder coordinating two-stage Heat VOD launches between UI launchers,
 * [HeatVodLaunchActivity], and [VSeeAutopilotService].
 */
@androidx.annotation.Keep
object AutopilotStateHolder {
    private val _pendingHeatVodLaunch = MutableStateFlow<PendingHeatVodLaunch?>(null)
    val pendingHeatVodLaunch: StateFlow<PendingHeatVodLaunch?> = _pendingHeatVodLaunch.asStateFlow()

    fun armHeatVodLaunch(target: PendingHeatVodLaunch) {
        _pendingHeatVodLaunch.value = target
    }

    fun peekHeatVodLaunch(nowMs: Long = System.currentTimeMillis()): PendingHeatVodLaunch? {
        val current = _pendingHeatVodLaunch.value ?: return null
        if (current.isExpired(nowMs)) {
            _pendingHeatVodLaunch.value = null
            return null
        }
        return current
    }

    fun consumeHeatVodLaunch(nowMs: Long = System.currentTimeMillis()): PendingHeatVodLaunch? {
        val current = _pendingHeatVodLaunch.value ?: return null
        _pendingHeatVodLaunch.value = null
        return if (current.isExpired(nowMs)) null else current
    }

    fun clearHeatVodLaunch() {
        _pendingHeatVodLaunch.value = null
    }
}

/**
 * Snapshot of an active VOD launch monitored for unexpected bounce-back to the VOD app's home
 * screen or TV launcher during initial stream load.
 */
@androidx.annotation.Keep
data class VodBounceTarget(
    val targetPackage: String,
    val contentId: String,
    val title: String,
    val isShow: Boolean,
    val year: Int,
    val autoPlay: Boolean,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val tmdbId: Int = 0,
    val imdbId: String = "",
    val episodePayload: EpisodeLaunchPayload? = null
)

sealed class VodBounceDecision {
    data object Ignore : VodBounceDecision()
    data class Retry(
        val target: VodBounceTarget,
        val attempt: Int,
        val maxRetries: Int
    ) : VodBounceDecision()
    data class ReturnToApp(
        val target: VodBounceTarget,
        val totalAttempts: Int
    ) : VodBounceDecision()
}

/**
 * Tracks newly launched VOD playback sessions and automatically retries up to [MAX_BOUNCE_RETRIES]
 * times if Heat VOD / VOD Ultra unexpectedly bounces back to its home screen or exits to the TV
 * launcher during startup. If all retries bounce, instructs the service to return cleanly to
 * vSeeTrakr's MainActivity instead of stranding the user in the external app.
 */
@androidx.annotation.Keep
object VodBounceRetryManager {
    const val MAX_BOUNCE_RETRIES = 3
    const val BOUNCE_WINDOW_MS = 12_000L
    const val MIN_BOUNCE_ELAPSED_MS = 350L

    private val lock = Any()
    private var activeTarget: VodBounceTarget? = null
    private var retryCount: Int = 0
    private var lastLaunchAtMs: Long = 0L
    private var playerOrDetailSeen: Boolean = false

    fun recordLaunch(target: VodBounceTarget, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            activeTarget = target
            retryCount = 0
            lastLaunchAtMs = nowMs
            playerOrDetailSeen = false
        }
    }

    fun markRetryDispatched(nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (activeTarget != null) {
                lastLaunchAtMs = nowMs
                playerOrDetailSeen = false
            }
        }
    }

    fun currentRetryCount(): Int = synchronized(lock) { retryCount }

    fun activeTarget(): VodBounceTarget? = synchronized(lock) { activeTarget }

    fun clear() {
        synchronized(lock) {
            activeTarget = null
            retryCount = 0
            lastLaunchAtMs = 0L
            playerOrDetailSeen = false
        }
    }

    fun onWindowTransition(
        foregroundPackage: String,
        className: String?,
        ownPackage: String,
        nowMs: Long = System.currentTimeMillis(),
        hasPendingTwoStageLaunch: Boolean = false
    ): VodBounceDecision = synchronized(lock) {
        val target = activeTarget ?: return VodBounceDecision.Ignore
        val cls = className.orEmpty()

        // Own trampoline launching the target is expected; returning to MainActivity disarms.
        if (foregroundPackage == ownPackage) {
            if (cls.contains("HeatVodLaunchActivity", ignoreCase = true)) {
                return VodBounceDecision.Ignore
            }
            clear()
            return VodBounceDecision.Ignore
        }

        val elapsedMs = nowMs - lastLaunchAtMs
        if (elapsedMs > BOUNCE_WINDOW_MS) {
            // Playback/detail stayed open stably past the initial load window.
            clear()
            return VodBounceDecision.Ignore
        }

        if (foregroundPackage == target.targetPackage) {
            val isPlaybackOrDetail = cls.contains("PlayActivity", ignoreCase = true) ||
                cls.contains("PlayerActivity", ignoreCase = true) ||
                cls.contains("DetailActivity", ignoreCase = true)
            if (isPlaybackOrDetail) {
                playerOrDetailSeen = true
                return VodBounceDecision.Ignore
            }
            if (cls.contains("Splash", ignoreCase = true) || cls.contains("Login", ignoreCase = true)) {
                return VodBounceDecision.Ignore
            }
            val isVodHome = cls.endsWith(".MainActivity") ||
                cls.endsWith(".HomeActivity") ||
                cls.contains("HomeActivity", ignoreCase = true)
            if (!isVodHome || hasPendingTwoStageLaunch) {
                return VodBounceDecision.Ignore
            }
            if (!playerOrDetailSeen && elapsedMs < MIN_BOUNCE_ELAPSED_MS) {
                return VodBounceDecision.Ignore
            }
            return handleBounceLocked(target, nowMs)
        }

        val pkgLower = foregroundPackage.lowercase(Locale.US)
        val isLauncherOrCrashDialog = pkgLower.contains("launcher") ||
            pkgLower == "android" ||
            cls.contains("AppErrorDialog", ignoreCase = true)
        if (isLauncherOrCrashDialog && elapsedMs >= MIN_BOUNCE_ELAPSED_MS) {
            return handleBounceLocked(target, nowMs)
        }

        VodBounceDecision.Ignore
    }

    private fun handleBounceLocked(target: VodBounceTarget, nowMs: Long): VodBounceDecision {
        retryCount += 1
        return if (retryCount <= MAX_BOUNCE_RETRIES) {
            lastLaunchAtMs = nowMs
            playerOrDetailSeen = false
            VodBounceDecision.Retry(
                target = target,
                attempt = retryCount,
                maxRetries = MAX_BOUNCE_RETRIES
            )
        } else {
            clear()
            VodBounceDecision.ReturnToApp(
                target = target,
                totalAttempts = MAX_BOUNCE_RETRIES
            )
        }
    }

    fun returnToVSeeTrakrHome(context: Context, reason: String) {
        clear()
        com.example.diagnostics.DebugLogBuffer.add("VOD_RETRY", reason)
        AutopilotController.publishStatus(reason)
        runCatching {
            val intent = Intent(context, com.example.MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        }
    }
}


