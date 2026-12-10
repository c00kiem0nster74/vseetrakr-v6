package com.example.autopilot

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.Keep
import com.example.model.MediaType

/**
 * Canonical native vSeeBox TV applications supported by vSeeTrakr's Autopilot & Deep Intent engine.
 */
@Keep
enum class VSeeBoxNativeApp(
    val packageName: String,
    val displayName: String,
    val splashActivity: String,
    val isLiveTv: Boolean,
    val channelAppKey: String
) {
    HEAT_VOD(
        packageName = HeatVodLauncher.HEAT_VOD,
        displayName = "Heat VOD",
        splashActivity = "com.chuangkevideo.SplashActivity",
        isLiveTv = false,
        channelAppKey = "heatvod"
    ),
    VOD_ULTRA(
        packageName = "com.google.heatvodultra",
        displayName = "VOD Ultra",
        splashActivity = "com.google.chuangke.page.SplashActivity",
        isLiveTv = false,
        channelAppKey = "vodultra"
    ),
    HEAT_LIVE(
        packageName = "com.google.heatlive",
        displayName = "Heat Live",
        splashActivity = "com.huishine.traveler.page.SplashActivity",
        isLiveTv = true,
        channelAppKey = "heatlive"
    ),
    LIVE_ULTRA(
        packageName = "com.google.liveultra",
        displayName = "Live Ultra",
        splashActivity = "com.google.chuangke.page.SplashActivity",
        isLiveTv = true,
        channelAppKey = "liveultra"
    ),
    LIVE_ULTRA_PLUS(
        packageName = "com.google.liveultraplus",
        displayName = "Live Ultra+",
        splashActivity = "com.google.chuangke.page.SplashActivity",
        isLiveTv = true,
        channelAppKey = "liveultraplus"
    );

    companion object {
        fun fromPackage(pkg: String?): VSeeBoxNativeApp? =
            entries.firstOrNull { it.packageName.equals(pkg?.trim(), ignoreCase = true) }

        fun fromAppKey(key: String?): VSeeBoxNativeApp? =
            entries.firstOrNull { it.channelAppKey.equals(key?.trim(), ignoreCase = true) }
    }
}

/**
 * Deep intent dispatcher for vSeeBox native applications:
 * - `com.google.heatvodultra` (VOD Ultra)
 * - `com.google.heatlive` (Heat Live)
 * - `com.google.liveultra` (Live Ultra)
 * - `com.google.liveultraplus` (Live Ultra+)
 * - `com.google.heatvod` (Heat VOD)
 *
 * Builds explicit Splash / Leanback / Deep-Link intents and coordinates with
 * [UltraAutopilot], [LiveTuner], and [HeatVodLaunchActivity].
 */
@Keep
object VSeeBoxIntentDispatcher {
    private const val TAG = "VSeeBoxIntentDispatcher"

    const val EXTRA_VSEE_QUERY = "vsee_query"
    const val EXTRA_VSEE_CHANNEL_NUMBER = "vsee_channel_number"
    const val EXTRA_VSEE_CHANNEL_NAME = "vsee_channel_name"
    const val EXTRA_VSEE_SEASON = "vsee_season"
    const val EXTRA_VSEE_EPISODE = "vsee_episode"
    const val EXTRA_VSEE_AUTO_PLAY = "vsee_auto_play"

    fun buildSplashIntent(app: VSeeBoxNativeApp, freshTask: Boolean = false): Intent = Intent().apply {
        component = ComponentName(app.packageName, app.splashActivity)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (freshTask) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    fun buildNativeLaunchIntent(
        context: Context,
        app: VSeeBoxNativeApp,
        freshTask: Boolean = false
    ): Intent {
        val pm = context.packageManager
        val resolved = pm.getLeanbackLaunchIntentForPackage(app.packageName)
            ?: pm.getLaunchIntentForPackage(app.packageName)
            ?: buildSplashIntent(app, freshTask = freshTask)
        resolved.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (freshTask) resolved.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return resolved
    }

    fun buildVodUltraDeepIntent(
        context: Context,
        title: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        autoPlay: Boolean = true,
        freshTask: Boolean = false
    ): Intent = buildNativeLaunchIntent(context, VSeeBoxNativeApp.VOD_ULTRA, freshTask = freshTask).apply {
        putExtra(EXTRA_VSEE_QUERY, AutopilotMatcher.sanitizeSearchQuery(title))
        putExtra(EXTRA_VSEE_AUTO_PLAY, autoPlay)
        seasonNumber?.let { putExtra(EXTRA_VSEE_SEASON, it) }
        episodeNumber?.let { putExtra(EXTRA_VSEE_EPISODE, it) }
    }

    fun buildLiveChannelDeepIntent(
        context: Context,
        app: VSeeBoxNativeApp,
        channelNumber: Int? = null,
        channelName: String? = null
    ): Intent {
        require(app.isLiveTv) { "${app.packageName} is not a Live TV application." }
        return buildNativeLaunchIntent(context, app, freshTask = false).apply {
            channelNumber?.let { putExtra(EXTRA_VSEE_CHANNEL_NUMBER, it) }
            channelName?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_VSEE_CHANNEL_NAME, it) }
        }
    }

    fun installedNativeApps(context: Context): List<VSeeBoxNativeApp> =
        VSeeBoxNativeApp.entries.filter { HeatVodLauncher.isInstalled(context, it.packageName) }

    fun dispatchLiveChannel(
        context: Context,
        app: VSeeBoxNativeApp,
        channelNumber: Int?,
        channelName: String?
    ): Boolean {
        if (!app.isLiveTv || !HeatVodLauncher.isInstalled(context, app.packageName)) return false
        val intent = buildLiveChannelDeepIntent(context, app, channelNumber, channelName)
        return try {
            context.startActivity(intent)
            val autoTuned = channelNumber != null &&
                !channelName.isNullOrBlank() &&
                app.packageName in LiveTuner.TUNABLE &&
                LiveTuner.supported() &&
                AutopilotController.requestTune(channelNumber, channelName, app.packageName)
            if (!autoTuned && (channelNumber != null || !channelName.isNullOrBlank())) {
                LiveTuner.copyChannelToClipboard(context, channelNumber, channelName)
                val guidance = if (channelNumber != null) {
                    val label = channelName?.takeIf { it.isNotBlank() }?.let { " for $it" }.orEmpty()
                    "Autopilot is OFF — Press ${LiveLauncher.spaced(channelNumber)} on your remote$label (or OK → Search → $channelNumber)."
                } else {
                    "Autopilot is OFF — \"${channelName.orEmpty()}\" copied. Press OK → Search in ${app.displayName}."
                }
                AutopilotController.copyAndShowManualGuidance(
                    context = context,
                    clipboardText = channelNumber?.toString() ?: channelName.orEmpty(),
                    remoteInstructions = guidance
                )
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed dispatching live intent to ${app.packageName}", e)
            false
        }
    }
}

/**
 * Dedicated VOD Ultra (`com.google.heatvodultra`) autopilot coordinator & delegate wired with
 * [VSeeAutopilotService], [AutopilotController], and [VSeeBoxIntentDispatcher].
 */
@Keep
object UltraAutopilot {
    const val PACKAGE_NAME = "com.google.heatvodultra"
    const val SPLASH_ACTIVITY = "com.google.chuangke.page.SplashActivity"

    // Verified VOD Ultra Accessibility view IDs (kept intact from obfuscation)
    const val VIEW_ID_MAIN_SEARCH = "iv_activity_main_search"
    const val VIEW_ID_SEARCH_INPUT = "tv_activity_vod_search_input"
    const val VIEW_ID_MOVIE_NAME = "movie_name"
    const val VIEW_ID_PLAY_TEXT = "play_text_v"
    const val VIEW_ID_EPISODE_GRID = "vgv_episode"
    const val VIEW_ID_ROW_HEADER = "tv_item_detail_row_header"
    const val VIEW_ID_ROW_CONTENT = "row_content"
    const val VIEW_ID_SERIES_EPISODE = "tv_item_series_episode"
    const val VIEW_ID_MOVIE_ITEM_ROOT = "movie_item_root_v"

    private const val TAG = "UltraAutopilot"

    fun isInstalled(context: Context): Boolean =
        HeatVodLauncher.isInstalled(context, PACKAGE_NAME)

    fun isAccessibilityReady(context: Context): Boolean =
        AutopilotController.isServiceEnabled(context)

    /**
     * Launches `com.google.heatvodultra` via [VSeeBoxIntentDispatcher] and arms
     * [AutopilotController] + [VSeeAutopilotService] to search, disambiguate year/type,
     * navigate to season/episode, and trigger playback.
     *
     * If Autopilot Accessibility is disabled, still launches VOD Ultra, copies the title to
     * clipboard, and shows a clear TV toast with exact remote keys to press.
     */
    fun launchAndAutopilot(
        context: Context,
        title: String,
        mediaType: MediaType,
        releaseYear: Int? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        autoPlay: Boolean = true,
        freshTask: Boolean = false
    ): Boolean {
        if (!isInstalled(context)) {
            Log.w(TAG, "$PACKAGE_NAME is not installed on this device.")
            return false
        }
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return false

        val autopilotReady = isAccessibilityReady(context)
        val intent = VSeeBoxIntentDispatcher.buildVodUltraDeepIntent(
            context = context,
            title = cleanTitle,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            autoPlay = autoPlay,
            freshTask = freshTask && autopilotReady
        )
        return try {
            if (autopilotReady) {
                AutopilotController.startJob(
                    target = com.example.model.VodAppTarget.VOD_ULTRA,
                    item = com.example.model.VodTitle(
                        mediaKey = "ultra_${cleanTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                        title = cleanTitle,
                        mediaType = mediaType,
                        releaseYear = releaseYear ?: 0
                    ),
                    season = seasonNumber,
                    episode = episodeNumber,
                    episodeTitle = null,
                    autoPlay = autoPlay
                )
            } else {
                val steps = AutopilotController.buildKeyPressSteps(
                    targetPackage = PACKAGE_NAME,
                    title = cleanTitle,
                    stage = AutopilotStage.LAUNCHING_APP,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber
                )
                val restricted = AutopilotController.isRestrictedSettings(context)
                AutopilotController.publishFallbackGuidance(
                    AutopilotFallbackGuidance(
                        targetPackage = PACKAGE_NAME,
                        targetAppName = "Ultra",
                        title = cleanTitle,
                        seasonNumber = seasonNumber,
                        episodeNumber = episodeNumber,
                        reason = if (restricted) {
                            "Android 14 Restricted Settings blocked Autopilot — follow remote steps in Ultra."
                        } else {
                            "Autopilot is OFF — follow remote steps in Ultra."
                        },
                        keyPressSteps = steps,
                        restrictedSettingsBlocked = restricted
                    )
                )
                val epHint = if (seasonNumber != null && episodeNumber != null) {
                    " → S%02d : E%02d".format(seasonNumber, episodeNumber)
                } else ""
                AutopilotController.copyAndShowManualGuidance(
                    context = context,
                    clipboardText = cleanTitle,
                    remoteInstructions = "Autopilot is OFF — \"$cleanTitle\" copied. Press Up → Left → OK (Search) → Paste → OK$epHint in Ultra."
                )
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed launching VOD Ultra autopilot for '$cleanTitle'", e)
            AutopilotController.cancelJob("Could not launch VOD Ultra: ${e.message}")
            false
        }
    }

    /**
     * Delegates to [LiveTuner] + [VSeeBoxIntentDispatcher] for `com.google.heatlive`,
     * `com.google.liveultra`, and `com.google.liveultraplus`.
     */
    fun tuneLiveApp(
        context: Context,
        packageName: String,
        channelNumber: Int,
        channelName: String
    ): Boolean {
        val target = VSeeBoxNativeApp.fromPackage(packageName) ?: return false
        if (!target.isLiveTv) return false
        return VSeeBoxIntentDispatcher.dispatchLiveChannel(
            context = context,
            app = target,
            channelNumber = channelNumber,
            channelName = channelName
        )
    }
}
