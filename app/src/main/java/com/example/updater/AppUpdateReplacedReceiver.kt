package com.example.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.data.remote.GitHubReleaseUpdater
import kotlinx.coroutines.launch
import java.io.File

/**
 * Receives `android.intent.action.MY_PACKAGE_REPLACED` immediately after Android completes
 * installing a newer vSeeTrakr APK, cleans up only the cached update APK in `cacheDir/updates/`
 * (strictly preserving Room databases, DataStore, Firebase Auth, and Trakt tokens),
 * and automatically relaunches vSeeTrakr on the TV screen with a PackageManager launch-intent fallback.
 */
class AppUpdateReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // Clean up only the temporary downloaded APK files in cacheDir/updates/
        runCatching {
            val cachedApk = GitHubReleaseUpdater.targetApkFile(context)
            if (cachedApk.exists()) cachedApk.delete()
            val tempApk = File(cachedApk.parentFile, "${GitHubReleaseUpdater.UPDATE_APK_FILENAME}.tmp")
            if (tempApk.exists()) tempApk.delete()
        }

        // Clear any dismissed/failed update marker now that the new package is installed
        runCatching {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    com.example.data.local.UserPreferencesDataStore(context.applicationContext)
                        .clearDismissedOrFailedUpdateTag()
                }
            }
        }

        // Automatically relaunch vSeeTrakr immediately after update completion
        val primaryIntent = buildRelaunchIntent(context)
        val launched = runCatching {
            context.startActivity(primaryIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            runCatching {
                buildPackageManagerLaunchFallbackIntent(context)?.let { fallbackIntent ->
                    context.startActivity(fallbackIntent)
                }
            }
        }
    }

    companion object {
        const val EXTRA_RELAUNCHED_AFTER_UPDATE = "com.example.extra.RELAUNCHED_AFTER_UPDATE"

        private const val RELAUNCH_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP

        fun buildRelaunchIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                addFlags(RELAUNCH_FLAGS)
                putExtra(EXTRA_RELAUNCHED_AFTER_UPDATE, true)
            }

        fun buildPackageManagerLaunchFallbackIntent(context: Context): Intent? =
            context.packageManager
                ?.getLaunchIntentForPackage(context.packageName)
                ?.apply {
                    addFlags(RELAUNCH_FLAGS)
                    putExtra(EXTRA_RELAUNCHED_AFTER_UPDATE, true)
                }

        fun resolveRelaunchIntent(
            context: Context,
            preferPackageManagerFallback: Boolean = false
        ): Intent {
            if (preferPackageManagerFallback) {
                buildPackageManagerLaunchFallbackIntent(context)?.let { return it }
            }
            return buildRelaunchIntent(context)
        }
    }
}
