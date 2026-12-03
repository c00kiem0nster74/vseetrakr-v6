package com.example.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.example.data.remote.GitHubReleaseUpdater

/**
 * Receives `android.intent.action.MY_PACKAGE_REPLACED` immediately after Android completes
 * installing a newer vSeeTrakr APK, cleans up the cached APK in `cacheDir/updates/`,
 * and automatically relaunches `MainActivity` on the TV screen.
 */
class AppUpdateReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // Clean up the cached APK after successful installation
        runCatching {
            val cachedApk = GitHubReleaseUpdater.targetApkFile(context)
            if (cachedApk.exists()) cachedApk.delete()
        }

        // Automatically relaunch vSeeTrakr immediately after update completion
        val launchIntent = buildRelaunchIntent(context)
        runCatching {
            context.startActivity(launchIntent)
        }
    }

    companion object {
        const val EXTRA_RELAUNCHED_AFTER_UPDATE = "com.example.extra.RELAUNCHED_AFTER_UPDATE"

        fun buildRelaunchIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(EXTRA_RELAUNCHED_AFTER_UPDATE, true)
            }
    }
}
