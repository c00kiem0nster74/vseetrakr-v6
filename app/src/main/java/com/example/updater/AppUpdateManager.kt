package com.example.updater

import android.content.Context
import android.content.pm.PackageInstaller
import com.example.BuildConfig
import com.example.VSeeTrakrApp
import com.example.data.local.UpdateBackupManager
import com.example.data.local.UserPreferencesDataStore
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
    val fallbackDownloadsApkPath: String? = null,
    val backupExportedPath: String? = null,
    val isInstallConflict: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

/**
 * Application-scoped coordinator for background GitHub Releases update checking,
 * pre-uninstall settings backup (`Downloads/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json`),
 * APK streaming with integrity validation, session-based `PackageInstaller` installation,
 * conflict-driven clean reinstall (`ACTION_DELETE` -> Downloads APK), and infinite-loop protection
 * via `dismissedOrFailedUpdateTag` persisted in `UserPreferencesDataStore`.
 */
class AppUpdateManager(
    private val appContext: Context,
    private val updater: GitHubReleaseUpdater = GitHubReleaseUpdater(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val prefs: UserPreferencesDataStore = UserPreferencesDataStore(appContext),
    private val backupDirOverride: File? = null
) {
    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val startupCheckInitiated = AtomicBoolean(false)
    @Volatile
    private var lastSuppressedTagInMemory: String? = null
    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    /**
     * Performs a non-blocking startup check once per cold app process launch.
     * Skips prompting if the user previously dismissed or failed installing the exact remote tag.
     */
    fun checkForUpdateOnStartup(
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String? = if (currentVersionCode == BuildConfig.VERSION_CODE) BuildConfig.VERSION_NAME else null
    ) {
        if (!startupCheckInitiated.compareAndSet(false, true)) return
        checkForUpdate(
            silent = true,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName
        )
    }

    /**
     * Checks GitHub Releases for a build newer than [currentVersionCode] / [currentVersionName].
     * - When `silent == true` (automatic startup check), suppresses the dialog if `dismissedOrFailedUpdateTag`
     *   matches the remote release tag so the app never loops on recomposition or after a dismissed/failed attempt.
     * - When `silent == false` (manual Settings -> Check for Updates), always prompts if a newer release exists.
     */
    fun checkForUpdate(
        silent: Boolean = false,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String? = if (currentVersionCode == BuildConfig.VERSION_CODE) BuildConfig.VERSION_NAME else null,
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
            val result = updater.checkLatestRelease(
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName
            )
            result.onSuccess { release ->
                if (release != null) {
                    val suppressedTag = if (silent) {
                        lastSuppressedTagInMemory
                            ?: runCatching { prefs.getDismissedOrFailedUpdateTag() }.getOrNull()
                    } else {
                        null
                    }
                    val isSuppressed = silent &&
                        !suppressedTag.isNullOrBlank() &&
                        suppressedTag.equals(release.tagName, ignoreCase = true)

                    if (isSuppressed) {
                        _state.update {
                            it.copy(
                                isChecking = false,
                                availableRelease = release,
                                showDialog = false
                            )
                        }
                    } else {
                        if (!silent) {
                            lastSuppressedTagInMemory = null
                            runCatching { prefs.clearDismissedOrFailedUpdateTag() }
                        }
                        _state.update {
                            it.copy(
                                isChecking = false,
                                availableRelease = release,
                                showDialog = true,
                                isInstallConflict = false,
                                errorMessage = null,
                                statusMessage = null
                            )
                        }
                    }
                } else {
                    val upToDateMessage = "vSeeTrakr ${BuildConfig.VERSION_NAME} is up to date."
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
     * Downloads `app-vseetrakr.apk` to `cacheDir/updates/app-vseetrakr.apk`, saves a fallback copy
     * to `Downloads/vSeeTrakr_Backup/app-vseetrakr-latest.apk`, exports a full settings/DB backup via
     * [UpdateBackupManager.exportBackupBeforeUninstall], verifies APK integrity, and initiates
     * session-based `PackageInstaller` installation.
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
                    fallbackDownloadsApkPath = null,
                    isInstallConflict = false,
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
                // 1. Save a fallback APK copy to Downloads/vSeeTrakr_Backup/app-vseetrakr-latest.apk
                val fallbackApk = UpdateBackupManager.copyApkToBackupDownloads(
                    context = appContext,
                    sourceApk = apkFile,
                    backupDirOverride = backupDirOverride
                ).getOrNull()

                // 2. Export complete settings/profiles/watchlists/history/Trakt backup before install
                val backupFile = UpdateBackupManager.exportBackupBeforeUninstall(
                    context = appContext,
                    prefsOverride = prefs,
                    backupDirOverride = backupDirOverride
                ).getOrNull()

                // 3. Persist attempted tag so an aborted/failed install never triggers an infinite startup loop
                lastSuppressedTagInMemory = release.tagName
                runCatching { prefs.setDismissedOrFailedUpdateTag(release.tagName) }

                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedBytes = apkFile.length(),
                        totalBytes = apkFile.length().coerceAtLeast(it.totalBytes),
                        downloadedApkPath = apkFile.absolutePath,
                        fallbackDownloadsApkPath = fallbackApk?.absolutePath,
                        backupExportedPath = backupFile?.absolutePath,
                        errorMessage = null
                    )
                }

                // 4. Launch primary session-based PackageInstaller (validates APK > 1 MB + PackageInfo)
                launchInstaller(context, apkFile, onStatusMessage)
            }.onFailure { err ->
                lastSuppressedTagInMemory = release.tagName
                runCatching { prefs.setDismissedOrFailedUpdateTag(release.tagName) }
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
     * Retries launching session-based Android `PackageInstaller` for an already downloaded APK.
     */
    fun retryInstall(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ) {
        val path = _state.value.downloadedApkPath ?: return
        launchInstaller(context, File(path), onStatusMessage)
    }

    /**
     * Clean uninstall-old / install-new conflict fallback:
     * 1. Ensures settings/profiles/watchlists/Trakt backup is written to `Downloads/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json`.
     * 2. Ensures the downloaded APK copy is saved in `Downloads/vSeeTrakr_Backup/app-vseetrakr-latest.apk`.
     * 3. Launches `Intent.ACTION_DELETE` (`package:<packageName>`) to cleanly remove the conflicting build
     *    so the user can install the saved Downloads APK and auto-restore everything on first boot.
     */
    fun launchCleanReinstallFlow(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ): Job = scope.launch {
        val current = _state.value
        val sourceApk = current.downloadedApkPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        var fallbackPath = current.fallbackDownloadsApkPath
        if (sourceApk != null && (fallbackPath.isNullOrBlank() || !File(fallbackPath).exists())) {
            fallbackPath = UpdateBackupManager.copyApkToBackupDownloads(
                context = appContext,
                sourceApk = sourceApk,
                backupDirOverride = backupDirOverride
            ).getOrNull()?.absolutePath
        }
        val backupResult = UpdateBackupManager.exportBackupBeforeUninstall(
            context = appContext,
            prefsOverride = prefs,
            backupDirOverride = backupDirOverride
        )
        if (backupResult.isFailure) {
            val errMsg = "Backup failed before uninstall: ${backupResult.exceptionOrNull()?.message ?: "Storage error"}"
            _state.update { it.copy(errorMessage = errMsg) }
            onStatusMessage?.invoke(errMsg)
            return@launch
        }
        val backupFile = backupResult.getOrThrow()
        _state.update {
            it.copy(
                backupExportedPath = backupFile.absolutePath,
                fallbackDownloadsApkPath = fallbackPath,
                isInstallConflict = true,
                statusMessage = "Backup saved to Downloads/${UpdateBackupManager.BACKUP_SUBDIR}. Uninstalling conflicting build — open ${UpdateBackupManager.FALLBACK_APK_FILENAME} next to finish updating."
            )
        }
        val deleteIntent = GitHubReleaseUpdater.buildUninstallIntent(context)
        val launchedDelete = runCatching {
            context.startActivity(deleteIntent)
            true
        }.getOrDefault(false)

        if (!launchedDelete) {
            val fallbackApkFile = fallbackPath?.let(::File)?.takeIf { it.exists() }
            if (fallbackApkFile != null) {
                runCatching {
                    context.startActivity(GitHubReleaseUpdater.buildInstallIntent(context, fallbackApkFile))
                }
            }
            val msg = "Unable to open system uninstall dialog. Uninstall vSeeTrakr manually, then install Downloads/${UpdateBackupManager.BACKUP_SUBDIR}/${UpdateBackupManager.FALLBACK_APK_FILENAME}."
            _state.update { it.copy(errorMessage = msg) }
            onStatusMessage?.invoke(msg)
        } else {
            onStatusMessage?.invoke(
                "Settings backed up! Confirm uninstall, then open Downloads/${UpdateBackupManager.BACKUP_SUBDIR}/${UpdateBackupManager.FALLBACK_APK_FILENAME} to install."
            )
        }
    }

    /**
     * Handles session-based [PackageInstaller] status broadcasts from [AppUpdateInstallStatusReceiver].
     */
    fun onInstallSessionStatus(
        context: Context,
        status: Int,
        statusMessage: String?
    ) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                _state.update {
                    it.copy(
                        statusMessage = "Confirm update in Android Package Installer…",
                        errorMessage = null
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                lastSuppressedTagInMemory = null
                scope.launch { runCatching { prefs.clearDismissedOrFailedUpdateTag() } }
                _state.update {
                    it.copy(
                        showDialog = false,
                        isInstallConflict = false,
                        errorMessage = null,
                        statusMessage = "Update installed successfully."
                    )
                }
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                val releaseTag = _state.value.availableRelease?.tagName
                if (!releaseTag.isNullOrBlank()) {
                    lastSuppressedTagInMemory = releaseTag
                    scope.launch { runCatching { prefs.setDismissedOrFailedUpdateTag(releaseTag) } }
                }
                _state.update {
                    it.copy(
                        showDialog = true,
                        isInstallConflict = true,
                        errorMessage = "Package conflict detected with the existing build. Your settings are backed up — choose \"Conflict / Clean Reinstall\" to uninstall the old build and install cleanly."
                    )
                }
            }
            else -> {
                val releaseTag = _state.value.availableRelease?.tagName
                if (!releaseTag.isNullOrBlank()) {
                    lastSuppressedTagInMemory = releaseTag
                    scope.launch { runCatching { prefs.setDismissedOrFailedUpdateTag(releaseTag) } }
                }
                val cleanDetail = statusMessage?.trim().takeIf { !it.isNullOrBlank() }
                    ?: "Package installation did not complete (status $status)."
                _state.update {
                    it.copy(
                        errorMessage = cleanDetail
                    )
                }
            }
        }
    }

    /**
     * Cancels any in-flight APK download, persists `dismissedOrFailedUpdateTag` so the dismissed
     * release will not re-prompt in a loop, and hides the update dialog.
     */
    fun dismissDialog() {
        downloadJob?.cancel()
        downloadJob = null
        val dismissedTag = _state.value.availableRelease?.tagName
        if (!dismissedTag.isNullOrBlank()) {
            lastSuppressedTagInMemory = dismissedTag
            scope.launch {
                runCatching { prefs.setDismissedOrFailedUpdateTag(dismissedTag) }
            }
        }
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
        when (val outcome = updater.launchSessionInstall(context, apkFile)) {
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
            is ApkInstallLaunchResult.Conflict -> {
                _state.update {
                    it.copy(
                        isInstallConflict = true,
                        errorMessage = outcome.message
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
