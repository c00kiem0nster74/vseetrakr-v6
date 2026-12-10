package com.example.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.example.BuildConfig
import com.example.VSeeTrakrApp
import com.example.data.local.UpdateBackupManager
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.ApkInstallLaunchResult
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
    val isInstalling: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val fallbackDownloadsApkPath: String? = null,
    val backupExportedPath: String? = null,
    val isInstallConflict: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val pendingConfirmIntent: Intent? = null
)

/**
 * Application-scoped coordinator for background GitHub Releases update checking,
 * pre-uninstall settings backup (`Downloads/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json`),
 * APK streaming with integrity validation, off-main-thread `PackageInstaller` session launch,
 * Android 14 foreground confirmation handoff + FileProvider watchdog fallback,
 * conflict-driven clean reinstall (`ACTION_DELETE` -> Downloads APK), and infinite-loop protection
 * via `dismissedOrFailedUpdateTag` persisted in `UserPreferencesDataStore`.
 */
class AppUpdateManager(
    private val appContext: Context,
    private val updater: GitHubReleaseUpdater = GitHubReleaseUpdater(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val prefs: UserPreferencesDataStore = UserPreferencesDataStore(appContext),
    private val backupDirOverride: File? = null,
    private val installerWatchdogTimeoutMs: Long = DEFAULT_INSTALLER_WATCHDOG_MS
) {
    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val startupCheckInitiated = AtomicBoolean(false)
    @Volatile
    private var lastSuppressedTagInMemory: String? = null
    @Volatile
    private var installStartedAtMs: Long = 0L
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var installJob: Job? = null
    private var installerWatchdogJob: Job? = null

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
                                isInstalling = false,
                                pendingConfirmIntent = null,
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
     * [UpdateBackupManager.exportBackupBeforeUninstall], verifies APK integrity off the main thread,
     * and initiates `PackageInstaller` installation with a FileProvider fallback watchdog.
     */
    fun startDownloadAndInstall(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ): Job? {
        val release = _state.value.availableRelease ?: return null
        if (_state.value.isDownloading || _state.value.isInstalling) return downloadJob ?: installJob
        downloadJob?.cancel()
        installerWatchdogJob?.cancel()
        val job = scope.launch {
            _state.update {
                it.copy(
                    isDownloading = true,
                    isInstalling = false,
                    pendingConfirmIntent = null,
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

                // 4. Verify & launch installer off the main thread so splash dialog never freezes or sticks
                launchInstallerSuspend(context, apkFile, onStatusMessage)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                lastSuppressedTagInMemory = release.tagName
                runCatching { prefs.setDismissedOrFailedUpdateTag(release.tagName) }
                _state.update {
                    it.copy(
                        isDownloading = false,
                        isInstalling = false,
                        errorMessage = err.message ?: "Failed to download update APK."
                    )
                }
            }
        }
        downloadJob = job
        return job
    }

    /**
     * Retries launching Android `PackageInstaller` for an already downloaded APK off the main thread.
     */
    fun retryInstall(
        context: Context = appContext,
        onStatusMessage: ((String) -> Unit)? = null
    ) {
        val path = _state.value.downloadedApkPath ?: return
        if (_state.value.isInstalling) return
        installJob?.cancel()
        installJob = scope.launch {
            launchInstallerSuspend(context, File(path), onStatusMessage)
        }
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
        installerWatchdogJob?.cancel()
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
            _state.update { it.copy(isInstalling = false, errorMessage = errMsg) }
            onStatusMessage?.invoke(errMsg)
            return@launch
        }
        val backupFile = backupResult.getOrThrow()
        _state.update {
            it.copy(
                isInstalling = false,
                pendingConfirmIntent = null,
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
        statusMessage: String?,
        confirmIntent: Intent? = null,
        installerPromptOpened: Boolean = false
    ) {
        installerWatchdogJob?.cancel()
        installerWatchdogJob = null
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirmIntent != null) {
                    // Hand off confirmation intent to foreground MainActivity (bypasses Android 14 BAL block)
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            pendingConfirmIntent = confirmIntent,
                            statusMessage = "Confirm update in Android Package Installer…",
                            errorMessage = null
                        )
                    }
                } else {
                    // System confirmation activity already opened — dismiss update splash cleanly so it never sticks
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            pendingConfirmIntent = null,
                            showDialog = if (installerPromptOpened) false else it.showDialog,
                            statusMessage = "Confirm update in Android Package Installer…",
                            errorMessage = null
                        )
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                lastSuppressedTagInMemory = null
                scope.launch { runCatching { prefs.clearDismissedOrFailedUpdateTag() } }
                _state.update {
                    it.copy(
                        showDialog = false,
                        isDownloading = false,
                        isInstalling = false,
                        pendingConfirmIntent = null,
                        isInstallConflict = false,
                        errorMessage = null,
                        statusMessage = "Update installed successfully."
                    )
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                val releaseTag = _state.value.availableRelease?.tagName
                if (!releaseTag.isNullOrBlank()) {
                    lastSuppressedTagInMemory = releaseTag
                    scope.launch { runCatching { prefs.setDismissedOrFailedUpdateTag(releaseTag) } }
                }
                _state.update {
                    it.copy(
                        showDialog = false,
                        isInstalling = false,
                        pendingConfirmIntent = null,
                        errorMessage = null,
                        statusMessage = "Update installation cancelled."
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
                        isInstalling = false,
                        pendingConfirmIntent = null,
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
                        isInstalling = false,
                        pendingConfirmIntent = null,
                        errorMessage = cleanDetail
                    )
                }
            }
        }
    }

    /**
     * Invoked by foreground [MainActivity] after attempting to launch [AppUpdateState.pendingConfirmIntent].
     * Dismisses the splash dialog once the system installer takes over so it can never remain stuck behind/over it.
     */
    fun onConfirmIntentHandled(launched: Boolean, fallbackError: String? = null) {
        installerWatchdogJob?.cancel()
        installerWatchdogJob = null
        if (launched) {
            _state.update {
                it.copy(
                    pendingConfirmIntent = null,
                    isInstalling = false,
                    showDialog = false,
                    errorMessage = null,
                    statusMessage = "Confirm update in Android Package Installer…"
                )
            }
        } else {
            _state.update {
                it.copy(
                    pendingConfirmIntent = null,
                    isInstalling = false,
                    showDialog = true,
                    errorMessage = fallbackError ?: "Unable to open Android Package Installer confirmation. Select Install Update to retry."
                )
            }
        }
    }

    /**
     * Called when the foreground Activity resumes (e.g. after returning from Android's
     * "Install unknown apps" Settings or cancelling the system installer).
     * Clears any stalled verification/install state so the splash dialog never traps the user.
     */
    fun onHostActivityResumed(context: Context = appContext) {
        val current = _state.value
        if (!current.showDialog && !current.isInstalling) return

        val canInstall = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

        if (canInstall && current.errorMessage?.contains("Install unknown apps", ignoreCase = true) == true) {
            _state.update {
                it.copy(
                    isInstalling = false,
                    errorMessage = null,
                    statusMessage = "Install permission granted — select Install Update to continue."
                )
            }
            return
        }

        if (current.isInstalling && installStartedAtMs > 0L &&
            (System.currentTimeMillis() - installStartedAtMs) > 1_200L
        ) {
            installerWatchdogJob?.cancel()
            installerWatchdogJob = null
            _state.update {
                it.copy(
                    isInstalling = false,
                    pendingConfirmIntent = null,
                    statusMessage = "Installer ready — select Install Update to retry or No to dismiss."
                )
            }
        }
    }

    /**
     * Cancels any in-flight APK download or install verification, persists `dismissedOrFailedUpdateTag`
     * so the dismissed release will not re-prompt in a loop, and hides the update dialog cleanly.
     */
    fun dismissDialog() {
        downloadJob?.cancel()
        downloadJob = null
        installJob?.cancel()
        installJob = null
        installerWatchdogJob?.cancel()
        installerWatchdogJob = null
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
                isInstalling = false,
                pendingConfirmIntent = null,
                errorMessage = null
            )
        }
    }

    private suspend fun launchInstallerSuspend(
        context: Context,
        apkFile: File,
        onStatusMessage: ((String) -> Unit)?
    ) {
        installStartedAtMs = System.currentTimeMillis()
        installerWatchdogJob?.cancel()
        _state.update {
            it.copy(
                isInstalling = true,
                pendingConfirmIntent = null,
                errorMessage = null,
                statusMessage = "Verifying update package…"
            )
        }

        val outcome = try {
            updater.launchSessionInstallSuspend(
                context = context,
                apkFile = apkFile,
                onStage = { stageMsg ->
                    _state.update { it.copy(statusMessage = stageMsg) }
                }
            )
        } catch (e: CancellationException) {
            _state.update { it.copy(isInstalling = false) }
            throw e
        } catch (t: Throwable) {
            ApkInstallLaunchResult.Failed(t.message ?: "Unable to launch Android Package Installer.")
        }

        when (outcome) {
            ApkInstallLaunchResult.LaunchedInstaller -> {
                val msg = "Opening Android Package Installer — vSeeTrakr will relaunch once updated."
                _state.update {
                    it.copy(
                        isInstalling = true,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
                onStatusMessage?.invoke(msg)
                scheduleInstallerLaunchWatchdog(context, apkFile, onStatusMessage)
            }
            ApkInstallLaunchResult.LaunchedFileProviderInstaller -> {
                val msg = "Opening Android Package Installer…"
                _state.update {
                    it.copy(
                        isInstalling = false,
                        showDialog = false,
                        pendingConfirmIntent = null,
                        statusMessage = msg,
                        errorMessage = null
                    )
                }
                onStatusMessage?.invoke(msg)
            }
            ApkInstallLaunchResult.RequiresUnknownSourcesPermission -> {
                _state.update {
                    it.copy(
                        isInstalling = false,
                        errorMessage = "Enable \"Install unknown apps\" for vSeeTrakr, then return and select Install Update."
                    )
                }
            }
            is ApkInstallLaunchResult.Conflict -> {
                _state.update {
                    it.copy(
                        isInstalling = false,
                        isInstallConflict = true,
                        errorMessage = outcome.message
                    )
                }
            }
            is ApkInstallLaunchResult.Failed -> {
                _state.update {
                    it.copy(
                        isInstalling = false,
                        errorMessage = outcome.message
                    )
                }
            }
        }
    }

    /**
     * Safety watchdog: if Android TV's PackageInstaller session neither opens confirmation nor
     * completes within [installerWatchdogTimeoutMs], automatically fall back to FileProvider
     * `ACTION_VIEW` install and release the splash dialog so it never gets stuck.
     */
    private fun scheduleInstallerLaunchWatchdog(
        context: Context,
        apkFile: File,
        onStatusMessage: ((String) -> Unit)?
    ) {
        installerWatchdogJob?.cancel()
        if (installerWatchdogTimeoutMs <= 0L) return
        installerWatchdogJob = scope.launch {
            delay(installerWatchdogTimeoutMs)
            val current = _state.value
            if (!current.isInstalling || !current.showDialog || current.pendingConfirmIntent != null) {
                return@launch
            }
            when (val fallback = updater.launchPackageInstall(context, apkFile)) {
                ApkInstallLaunchResult.LaunchedFileProviderInstaller,
                ApkInstallLaunchResult.LaunchedInstaller -> {
                    val msg = "Opening Android Package Installer…"
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            showDialog = false,
                            errorMessage = null,
                            statusMessage = msg
                        )
                    }
                    onStatusMessage?.invoke(msg)
                }
                ApkInstallLaunchResult.RequiresUnknownSourcesPermission -> {
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            errorMessage = "Enable \"Install unknown apps\" for vSeeTrakr, then select Install Update."
                        )
                    }
                }
                is ApkInstallLaunchResult.Conflict -> {
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            isInstallConflict = true,
                            errorMessage = fallback.message
                        )
                    }
                }
                is ApkInstallLaunchResult.Failed -> {
                    _state.update {
                        it.copy(
                            isInstalling = false,
                            errorMessage = fallback.message
                        )
                    }
                }
            }
        }
    }

    companion object {
        internal const val DEFAULT_INSTALLER_WATCHDOG_MS = 4_500L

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
