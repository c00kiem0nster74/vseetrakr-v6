package com.example.updater

import android.content.Context
import com.example.BuildConfig
import com.example.VSeeTrakrApp
import com.example.data.remote.ApkInstallLaunchResult
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class AppUpdateState(
    val isChecking: Boolean = false,
    val availableRelease: GitHubReleaseInfo? = null,
    val showDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

/**
 * Application-scoped coordinator for background GitHub Releases update checking,
 * APK streaming with live progress tracking, and Android PackageInstaller handoff via FileProvider.
 *
 * Queries `https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest` on startup,
 * compares the remote build number against [BuildConfig.VERSION_CODE], downloads
 * `app-vseetrakr.apk` to `cacheDir/updates/app-vseetrakr.apk`, and launches `Intent.ACTION_VIEW`
 * (`application/vnd.android.package-archive`) using FileProvider.
 */
class AppUpdateManager(
    private val appContext: Context,
    private val updater: GitHubReleaseUpdater = GitHubReleaseUpdater(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val startupCheckInitiated = AtomicBoolean(false)
    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    /**
     * Performs a non-blocking startup check once per app process launch.
     */
    fun checkForUpdateOnStartup(currentVersionCode: Int = BuildConfig.VERSION_CODE) {
        if (!startupCheckInitiated.compareAndSet(false, true)) return
        checkForUpdate(silent = true, currentVersionCode = currentVersionCode)
    }

    /**
     * Checks GitHub Releases for a build newer than [currentVersionCode].
     * When a newer release with an APK asset is found, exposes it via [state] with `showDialog = true`.
     */
    fun checkForUpdate(
        silent: Boolean = false,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        onResultMessage: ((String) -> Unit)? = null
    ): Job {
        if (_state.value.isChecking) {
            return checkJob ?: scope.launch { }
        }
        val job = scope.launch {
            _state.update {
                it.copy(
                    isChecking = true,
                    errorMessage = if (silent) it.errorMessage else null
                )
            }
            val result = updater.checkLatestRelease(currentVersionCode)
            result.onSuccess { release ->
                if (release != null) {
                    _state.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = release,
                            showDialog = true,
                            errorMessage = null,
                            statusMessage = null
                        )
                    }
                } else {
                    val upToDateMessage = "vSeeTrakr v${BuildConfig.VERSION_NAME} is up to date."
                    _state.update {
                        it.copy(
                            isChecking = false,
                            statusMessage = if (silent) it.statusMessage else upToDateMessage
                        )
                    }
                    if (!silent) {
                        onResultMessage?.invoke(upToDateMessage)
                    }
                }
            }.onFailure { err ->
                val errorMsg = "Update check failed: ${err.message ?: "Unable to reach GitHub"}"
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = if (silent) it.statusMessage else errorMsg
                    )
                }
                if (!silent) {
                    onResultMessage?.invoke(errorMsg)
                }
            }
        }
        checkJob = job
        return job
    }

    /**
     * Downloads the available release APK to `cacheDir/updates/app-vseetrakr.apk` while
     * streaming live progress updates, then launches Android PackageInstaller via FileProvider.
     */
    fun startDownloadAndInstall(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ): Job? {
        val release = _state.value.availableRelease ?: return null
        if (_state.value.isDownloading) return downloadJob
        downloadJob?.cancel()
        val job = scope.launch {
            _state.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    downloadedApkPath = null,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            val downloadResult = updater.downloadApk(
                context = appContext,
                release = release,
                onProgress = { progress ->
                    _state.update {
                        it.copy(
                            downloadProgress = progress.fraction,
                            downloadedBytes = progress.bytesDownloaded,
                            totalBytes = progress.totalBytes
                        )
                    }
                }
            )
            downloadResult.onSuccess { apkFile ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedBytes = apkFile.length(),
                        totalBytes = apkFile.length().coerceAtLeast(it.totalBytes),
                        downloadedApkPath = apkFile.absolutePath,
                        errorMessage = null
                    )
                }
                launchInstaller(context, apkFile, onStatusMessage)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = err.message ?: "Failed to download update APK."
                    )
                }
            }
        }
        downloadJob = job
        return job
    }

    /**
     * Retries launching Android PackageInstaller for an already downloaded APK in cache.
     */
    fun retryInstall(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ) {
        val path = _state.value.downloadedApkPath ?: return
        launchInstaller(context, File(path), onStatusMessage)
    }

    /**
     * Cancels any in-flight APK download and dismisses the startup update dialog.
     */
    fun dismissDialog() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update {
            it.copy(
                showDialog = false,
                isDownloading = false,
                errorMessage = null
            )
        }
    }

    private fun launchInstaller(
        context: Context,
        apkFile: File,
        onStatusMessage: ((String) -> Unit)?
    ) {
        when (val outcome = updater.launchPackageInstall(context, apkFile)) {
            ApkInstallLaunchResult.LaunchedInstaller -> {
                val msg = "Launching installer — vSeeTrakr will relaunch automatically once updated."
                _state.update { it.copy(statusMessage = msg, errorMessage = null) }
                onStatusMessage?.invoke(msg)
            }
            ApkInstallLaunchResult.RequiresUnknownSourcesPermission -> {
                _state.update {
                    it.copy(
                        errorMessage = "Enable \"Install unknown apps\" for vSeeTrakr, then select Install Update."
                    )
                }
            }
            is ApkInstallLaunchResult.Failed -> {
                _state.update { it.copy(errorMessage = outcome.message) }
            }
        }
    }

    companion object {
        @Volatile
        private var fallbackInstance: AppUpdateManager? = null

        fun from(context: Context): AppUpdateManager {
            val appCtx = context.applicationContext
            if (appCtx is VSeeTrakrApp) {
                return appCtx.appUpdateManager
            }
            return fallbackInstance ?: synchronized(this) {
                fallbackInstance ?: AppUpdateManager(appCtx).also { fallbackInstance = it }
            }
        }
    }
}
