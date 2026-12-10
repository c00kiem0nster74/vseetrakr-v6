package com.example.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log

/**
 * Receives session-based [PackageInstaller] callbacks for in-app updates:
 * - [PackageInstaller.STATUS_PENDING_USER_ACTION]: Launches Android's confirmation UI on TV
 * - [PackageInstaller.STATUS_SUCCESS]: Marks update complete
 * - [PackageInstaller.STATUS_FAILURE_CONFLICT]: Triggers the clean uninstall-old / install-new fallback
 * - Other failure/abort codes: Persists `dismissedOrFailedUpdateTag` so startup never loops
 */
class AppUpdateInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_INSTALL_SESSION_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

        val launchedFromReceiver = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && confirmIntent != null) {
            runCatching {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(confirmIntent)
                true
            }.onFailure { err ->
                Log.w(TAG, "Receiver confirmIntent launch deferred to foreground Activity: ${err.message}")
            }.getOrDefault(false)
        } else {
            false
        }

        runCatching {
            AppUpdateManager.from(context).onInstallSessionStatus(
                context = context,
                status = status,
                statusMessage = statusMessage,
                confirmIntent = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && !launchedFromReceiver) {
                    confirmIntent
                } else {
                    null
                },
                installerPromptOpened = launchedFromReceiver
            )
        }
    }

    companion object {
        private const val TAG = "AppUpdateInstallRx"
        const val ACTION_INSTALL_SESSION_STATUS = "com.example.updater.ACTION_INSTALL_SESSION_STATUS"
    }
}
