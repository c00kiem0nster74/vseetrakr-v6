package com.example.autopilot

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast

/**
 * Launches vSeeBox Live TV apps (Heat Live, Backup by Heat, Live Ultra+, Live Ultra)
 * and requests Accessibility auto-tuning when available, falling back to a remote channel toast.
 */
object LiveLauncher {
    data class LiveApp(val pkg: String, val fallbackName: String, val splash: String)

    val APPS = listOf(
        LiveApp("com.google.heatlive", "Heat Live", "com.huishine.traveler.page.SplashActivity"),
        LiveApp("com.google.heatlivebackup", "Backup by Heat", "com.google.chuangke.page.SplashActivity")
    )

    val ULTRA = mapOf(
        "liveultraplus" to LiveApp("com.google.liveultraplus", "Live Ultra+", "com.google.chuangke.page.SplashActivity"),
        "liveultra" to LiveApp("com.google.liveultra", "Live Ultra", "com.google.chuangke.page.SplashActivity")
    )

    private const val PREFS = "live_launcher_prefs"
    private const val KEY_APP = "preferred_app"
    private const val TAG = "LiveLauncher"

    fun appsFor(context: Context, channelApp: String): List<LiveApp> {
        ULTRA[channelApp]?.let { app ->
            return listOf(app).filter { HeatVodLauncher.isInstalled(context, it.pkg) }
        }
        val installed = installed(context)
        val preferred = preferred(context, installed)
        return listOfNotNull(preferred) + installed.filter { it != preferred }
    }

    fun installedKeys(context: Context): List<String> {
        val keys = buildList {
            if (installed(context).isNotEmpty()) add("heatlive")
            ULTRA.forEach { (key, app) ->
                if (HeatVodLauncher.isInstalled(context, app.pkg)) add(key)
            }
        }
        return keys.ifEmpty { listOf("heatlive") }
    }

    fun needed(channelApp: String): String = ULTRA[channelApp]?.fallbackName ?: "Heat Live or Backup by Heat"

    fun installed(context: Context): List<LiveApp> =
        APPS.filter { HeatVodLauncher.isInstalled(context, it.pkg) }

    fun name(context: Context, app: LiveApp): String = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        pm.getApplicationLabel(pm.getApplicationInfo(app.pkg, 0)).toString()
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: app.fallbackName

    fun preferred(context: Context, installed: List<LiveApp> = installed(context)): LiveApp? {
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_APP, null)
        return installed.firstOrNull { it.pkg == last } ?: installed.firstOrNull()
    }

    fun open(context: Context, app: LiveApp, number: Int?, name: String? = null): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(app.pkg)
            ?: pm.getLaunchIntentForPackage(app.pkg)
            ?: Intent().setComponent(ComponentName(app.pkg, app.splash))
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (app in APPS) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_APP, app.pkg)
                    .apply()
            }
            if (number != null) {
                val auto = app.pkg in LiveTuner.TUNABLE &&
                    !name.isNullOrBlank() &&
                    LiveTuner.supported() &&
                    AutopilotController.requestTune(number, name, app.pkg)
                if (!auto) {
                    LiveTuner.copyChannelToClipboard(context, number, name)
                    val chLabel = name?.takeIf { it.isNotBlank() }?.let { " for $it" }.orEmpty()
                    Toast.makeText(
                        context.applicationContext,
                        "Autopilot is OFF — Press ${spaced(number)} on your remote$chLabel (or OK → Search → $number)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else if (!name.isNullOrBlank() && !AutopilotController.isServiceEnabled(context)) {
                LiveTuner.copyChannelToClipboard(context, null, name)
                Toast.makeText(
                    context.applicationContext,
                    "Autopilot is OFF — \"$name\" copied. Press OK → Search in ${app.fallbackName}.",
                    Toast.LENGTH_LONG
                ).show()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open ${app.pkg}", e)
            false
        }
    }

    fun spaced(number: Int): String = number.toString().toList().joinToString(" ")
}
