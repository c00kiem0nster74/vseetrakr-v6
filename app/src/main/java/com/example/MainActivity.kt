package com.example

import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.UserPreferencesDataStore
import com.example.ember.ui.AppUpdateSplashDialog
import com.example.ember.ui.EmberAppRoot
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.VSeeTrakrTheme
import com.example.updater.AppUpdateManager

class MainActivity : ComponentActivity() {
    private fun isTelevisionHardware(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return isTvMode || hasLeanback
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        val isTv = runCatching { isTelevisionHardware() }.getOrDefault(false)
        if (!isTv) {
            runCatching { enableEdgeToEdge() }
            runCatching { requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        }
        val prefs = UserPreferencesDataStore(applicationContext)
        val appUpdateManager = AppUpdateManager.from(applicationContext)
        val priorCrash = StartupCrashStore.readLastCrash(applicationContext)
        setContent {
            var crashBanner by remember { mutableStateOf(priorCrash) }
            val tvPreviewLandscape by prefs.tvPreviewLandscapeFlow.collectAsStateWithLifecycle(initialValue = true)
            val appUpdateState by appUpdateManager.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                appUpdateManager.checkForUpdateOnStartup()
                com.example.auth.EntitlementManager.from(applicationContext).refreshSilently()
            }

            LaunchedEffect(tvPreviewLandscape, isTv) {
                if (!isTv) {
                    runCatching {
                        requestedOrientation = if (tvPreviewLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    }
                }
            }

            LaunchedEffect(appUpdateState.pendingConfirmIntent) {
                val confirmIntent = appUpdateState.pendingConfirmIntent ?: return@LaunchedEffect
                val launched = runCatching {
                    startActivity(confirmIntent)
                    true
                }.getOrDefault(false)
                appUpdateManager.onConfirmIntentHandled(
                    launched = launched,
                    fallbackError = if (launched) null else "Android could not open the Package Installer prompt. Select Install Update to retry."
                )
            }

            VSeeTrakrTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    EmberAppRoot(renderUpdateDialog = false)

                    crashBanner?.let { details ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp)
                                .testTag("startup_crash_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Recovered from previous error",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        StartupCrashStore.clearLastCrash(applicationContext)
                                        crashBanner = null
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                ) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }

                    if (appUpdateState.showDialog) {
                        appUpdateState.availableRelease?.let { release ->
                            AppUpdateSplashDialog(
                                release = release,
                                isDownloading = appUpdateState.isDownloading,
                                isInstalling = appUpdateState.isInstalling,
                                statusMessage = appUpdateState.statusMessage,
                                downloadProgress = appUpdateState.downloadProgress,
                                downloadedBytes = appUpdateState.downloadedBytes,
                                totalBytes = appUpdateState.totalBytes,
                                downloadedApkPath = appUpdateState.downloadedApkPath,
                                errorMessage = appUpdateState.errorMessage,
                                onConfirmUpdate = {
                                    appUpdateManager.startDownloadAndInstall(this@MainActivity)
                                },
                                onRetryInstall = {
                                    appUpdateManager.retryInstall(this@MainActivity)
                                },
                                onDismiss = {
                                    appUpdateManager.dismissDialog()
                                },
                                isInstallConflict = appUpdateState.isInstallConflict,
                                backupExportedPath = appUpdateState.backupExportedPath,
                                onCleanReinstall = {
                                    appUpdateManager.launchCleanReinstallFlow(this@MainActivity)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching {
            AppUpdateManager.from(applicationContext).onHostActivityResumed(this)
        }
    }
}

@Preview(
    name = "Android TV Widescreen 16:9",
    widthDp = 1280,
    heightDp = 720,
    showBackground = true
)
@Composable
fun EmberAppRootTvPreview() {
    VSeeTrakrTheme(darkTheme = true) {
        EmberAppRoot()
    }
}
