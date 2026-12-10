package com.example.data.remote

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.updater.AppUpdateInstallStatusReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class GitHubReleaseInfo(
    val tagName: String,
    val displayVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val remoteVersionCode: Int,
    val apkDownloadUrl: String,
    val apkAssetName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

data class UpdateDownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val fraction: Float
)

sealed interface ApkInstallLaunchResult {
    data object LaunchedInstaller : ApkInstallLaunchResult
    data object LaunchedFileProviderInstaller : ApkInstallLaunchResult
    data object RequiresUnknownSourcesPermission : ApkInstallLaunchResult
    data class Conflict(val message: String) : ApkInstallLaunchResult
    data class Failed(val message: String) : ApkInstallLaunchResult
}

/**
 * Deterministic version comparator for GitHub Releases tags supporting BOTH:
 * - vSeeTrakr's 3-segment release convention (`v06.2612.01`, `v06.2612.02`, `v06.2701.01`)
 * - Legacy 2-segment tags (`v6.08`, `v6.09`, `6.10`, `v7.0`) and pure integer codes (`609`)
 *
 * Compares remote releases against BOTH `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE`
 * so an installed build never triggers an infinite self-update loop.
 */
object ReleaseVersionComparator {
    private val THREE_PART_REGEX = Regex("""(?i)^v?(\d+)\.(\d+)\.(\d+)""")
    private val TWO_PART_REGEX = Regex("""(?i)^v?(\d+)\.(\d+)(?:[^0-9.].*)?$""")
    private val BUILD_CODE_REGEX = Regex("""(?i)(?:versionCode|version_code|build)\s*[:=#]?\s*(\d{3,8})""")
    private val PURE_INT_REGEX = Regex("""^v?(\d{3,8})$""")

    data class VersionTuple(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val isThreePart: Boolean
    ) : Comparable<VersionTuple> {
        override fun compareTo(other: VersionTuple): Int {
            if (major != other.major) return major.compareTo(other.major)
            if (minor != other.minor) return minor.compareTo(other.minor)
            return patch.compareTo(other.patch)
        }
    }

    fun normalizeTag(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    fun parseVersionTuple(tagOrVersionName: String): VersionTuple? {
        val clean = tagOrVersionName.trim()
        if (clean.isEmpty()) return null
        THREE_PART_REGEX.find(clean)?.let { match ->
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val middle = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            return VersionTuple(major = major, minor = middle, patch = patch, isThreePart = true)
        }
        TWO_PART_REGEX.find(clean)?.let { match ->
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minorStr = match.groupValues[2]
            val minorVal = minorStr.toIntOrNull() ?: return null
            val normalizedMinor = when {
                minorStr.length == 1 && minorVal == 0 -> 0
                minorStr.length == 1 -> minorVal * 10
                else -> minorVal.coerceAtMost(99)
            }
            return VersionTuple(major = major, minor = normalizedMinor, patch = 0, isThreePart = false)
        }
        return null
    }

    /**
     * Converts a GitHub release `tag_name` (and optional release notes containing `versionCode: 609`)
     * into a monotonically increasing integer version code:
     * - `"v06.2612.01"` -> `261201`
     * - `"v06.2612.02"` -> `261202`
     * - `"v6.08"` -> `608`
     * - `"v6.09"` -> `609`
     * - `"6.10"` -> `610`
     * - `"v7.0"` -> `700`
     * - `"612"` -> `612`
     */
    fun parseTagToVersionCode(tagName: String, releaseBody: String = ""): Int? {
        val clean = tagName.trim()
        if (clean.isEmpty()) return null

        // Explicit versionCode override in release body (e.g., "versionCode: 609")
        BUILD_CODE_REGEX.find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { explicit ->
            if (explicit > 0) return explicit
        }

        // 3-segment v06.YYMM.XX tag (e.g., v06.2612.01 -> 261201, v06.2612.02 -> 261202)
        THREE_PART_REGEX.find(clean)?.let { match ->
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val middleStr = match.groupValues[2]
            val middle = middleStr.toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            return if (middleStr.length == 4) {
                // v06.YYMM.XX -> monotonic YYMM * 100 + XX (e.g. 261201, 261202)
                middle * 100 + patch.coerceIn(0, 99)
            } else {
                major * 10_000 + middle.coerceIn(0, 99) * 100 + patch.coerceIn(0, 99)
            }
        }

        // Legacy 2-segment major.minor tag (e.g., v6.08 -> 608, v6.09 -> 609, v7.0 -> 700)
        TWO_PART_REGEX.find(clean)?.let { match ->
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minorStr = match.groupValues[2]
            val minorVal = minorStr.toIntOrNull() ?: return null
            val normalizedMinor = when {
                minorStr.length == 1 && minorVal == 0 -> 0
                minorStr.length == 1 -> minorVal * 10
                else -> minorVal.coerceAtMost(99)
            }
            return major * 100 + normalizedMinor
        }

        // Pure numeric tag (e.g., "609" or "v609")
        PURE_INT_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { numeric ->
            return numeric
        }

        return null
    }

    fun formatDisplayVersion(tagName: String): String {
        val clean = tagName.trim()
        if (clean.isEmpty()) return "v?"
        return if (clean.startsWith("v", ignoreCase = true)) {
            "v${clean.drop(1)}"
        } else {
            "v$clean"
        }
    }

    /**
     * Evaluates whether [remoteTagName] is strictly newer than the installed build, checking BOTH
     * [currentVersionName] (e.g., `v06.2612.02 > v06.2612.01`) and [currentVersionCode].
     */
    fun isRemoteNewer(
        remoteTagName: String,
        currentVersionCode: Int,
        releaseBody: String = "",
        currentVersionName: String? = null
    ): Boolean {
        val cleanRemote = normalizeTag(remoteTagName)
        if (cleanRemote.isEmpty()) return false

        val cleanCurrentName = currentVersionName?.let(::normalizeTag).orEmpty()
        if (cleanCurrentName.isNotEmpty()) {
            // Exact same version tag -> NEVER newer (prevents infinite self-update loop)
            if (cleanRemote.equals(cleanCurrentName, ignoreCase = true)) return false

            val remoteTuple = parseVersionTuple(remoteTagName)
            val currentTuple = parseVersionTuple(cleanCurrentName)
            if (remoteTuple != null && currentTuple != null && remoteTuple.isThreePart == currentTuple.isThreePart) {
                val cmp = remoteTuple.compareTo(currentTuple)
                if (cmp != 0) return cmp > 0
                // Tuples equal -> fall through to explicit versionCode check if present in releaseBody
                val explicitCode = BUILD_CODE_REGEX.find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
                return explicitCode != null && explicitCode > currentVersionCode
            }
        }

        val remoteCode = parseTagToVersionCode(remoteTagName, releaseBody) ?: return false
        return remoteCode > currentVersionCode
    }
}

/**
 * Non-blocking GitHub Releases startup auto-updater for `c00kiem0nster74/vseetrakr-v6`.
 *
 * - Queries `https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest`
 * - Compares release `tag_name` / version code against BOTH `BuildConfig.VERSION_NAME` & `BuildConfig.VERSION_CODE`
 * - Downloads APK to `cacheDir/updates/app-vseetrakr.apk` with live progress reporting
 * - Validates downloaded APK size (> 1 MB) and archive parse via `PackageManager.getPackageArchiveInfo()`
 * - Installs primarily via session-based `android.content.pm.PackageInstaller` with FileProvider & clean uninstall fallbacks
 */
class GitHubReleaseUpdater(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val latestReleaseUrl: String = DEFAULT_RELEASES_LATEST_URL
) {
    companion object {
        const val DEFAULT_RELEASES_LATEST_URL =
            "https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest"
        const val UPDATE_CACHE_SUBDIR = "updates"
        const val UPDATE_APK_FILENAME = "app-vseetrakr.apk"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val MIN_VALID_APK_BYTES: Long = 1L * 1024L * 1024L // 1 MB minimum valid APK threshold

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun targetApkFile(context: Context): File {
            val dir = File(context.cacheDir, UPDATE_CACHE_SUBDIR)
            if (!dir.exists()) dir.mkdirs()
            return File(dir, UPDATE_APK_FILENAME)
        }

        fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

        /**
         * Verifies that the downloaded APK file exists, exceeds [minValidBytes] (default 1 MB),
         * and parses cleanly via `PackageManager.getPackageArchiveInfo()` before launching any installer.
         */
        @Suppress("DEPRECATION")
        fun verifyDownloadedApk(
            context: Context,
            apkFile: File,
            minValidBytes: Long = MIN_VALID_APK_BYTES
        ): Result<PackageInfo> = runCatching {
            require(apkFile.exists() && apkFile.isFile) {
                "Downloaded update APK does not exist."
            }
            val size = apkFile.length()
            require(size > minValidBytes) {
                "Downloaded update APK is incomplete or too small ($size bytes; expected > $minValidBytes bytes)."
            }
            val pm = context.packageManager
            val info: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
            checkNotNull(info) {
                "Downloaded APK failed package verification (corrupt or invalid archive)."
            }
            info
        }

        /**
         * Builds the `ACTION_VIEW` installation intent backed by Android `FileProvider`
         * so the system `PackageInstaller` handles installation of the downloaded APK.
         */
        fun buildInstallIntent(context: Context, apkFile: File): Intent {
            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                fileProviderAuthority(context),
                apkFile
            )
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        /**
         * Builds `Intent.ACTION_DELETE` targeting the current package so a conflicting/mismatched
         * old build can be cleanly uninstalled before installing the saved Downloads APK.
         */
        fun buildUninstallIntent(context: Context): Intent =
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        fun buildUnknownSourcesSettingsIntent(context: Context): Intent =
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Checks GitHub Releases for a newer release than [currentVersionCode] / [currentVersionName].
     * Returns `Result.success(release)` when an update with an APK asset is available,
     * `Result.success(null)` when already up-to-date, or `Result.failure(e)` on error.
     */
    suspend fun checkLatestRelease(
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String? = if (currentVersionCode == BuildConfig.VERSION_CODE) BuildConfig.VERSION_NAME else null
    ): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(latestReleaseUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "vSeeTrakr-AndroidTV/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("GitHub Releases API returned HTTP ${response.code}")
                }
                val rawBody = response.body?.string().orEmpty()
                if (rawBody.isBlank()) return@use null
                parseReleaseJson(rawBody, currentVersionCode, currentVersionName)
            }
        }
    }

    internal fun parseReleaseJson(
        rawJson: String,
        currentVersionCode: Int,
        currentVersionName: String? = null
    ): GitHubReleaseInfo? {
        val json = JSONObject(rawJson)
        if (json.optBoolean("draft", false)) return null
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank()) return null

        val releaseNotes = json.optString("body", "").trim()
        val remoteCode = ReleaseVersionComparator.parseTagToVersionCode(tagName, releaseNotes)
            ?: return null
        val isNewer = ReleaseVersionComparator.isRemoteNewer(
            remoteTagName = tagName,
            currentVersionCode = currentVersionCode,
            releaseBody = releaseNotes,
            currentVersionName = currentVersionName
        )
        if (!isNewer) return null

        val assets = json.optJSONArray("assets")
        var bestUrl = ""
        var bestName = ""
        var bestSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                val size = asset.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    val isPreferred = name.contains("vseetrakr", ignoreCase = true) ||
                        name.contains("release", ignoreCase = true)
                    if (bestUrl.isBlank() || isPreferred) {
                        bestUrl = url
                        bestName = name
                        bestSize = size
                    }
                }
            }
        }
        val htmlUrl = json.optString(
            "html_url",
            "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/latest"
        )
        if (bestUrl.isBlank()) return null

        return GitHubReleaseInfo(
            tagName = tagName,
            displayVersion = ReleaseVersionComparator.formatDisplayVersion(tagName),
            releaseName = json.optString("name", "").trim().ifBlank { ReleaseVersionComparator.formatDisplayVersion(tagName) },
            releaseNotes = releaseNotes,
            remoteVersionCode = remoteCode,
            apkDownloadUrl = bestUrl,
            apkAssetName = bestName,
            apkSizeBytes = bestSize,
            htmlUrl = htmlUrl
        )
    }

    /**
     * Streams the APK asset into `cacheDir/updates/app-vseetrakr.apk` and emits live progress updates.
     */
    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val destFile = targetApkFile(context)
            val tmpFile = File(destFile.parentFile, "${UPDATE_APK_FILENAME}.tmp")
            if (tmpFile.exists()) tmpFile.delete()

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "vSeeTrakr-AndroidTV/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("APK download failed with HTTP ${response.code}")
                }
                val body = response.body ?: error("Empty APK response body")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastEmitBytes = -1L

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            if (!isActive) {
                                tmpFile.delete()
                                error("Update download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val shouldEmit = lastEmitBytes < 0L ||
                                (downloaded - lastEmitBytes) >= 32 * 1024 ||
                                (totalBytes > 0L && downloaded >= totalBytes)
                            if (shouldEmit) {
                                lastEmitBytes = downloaded
                                val fraction = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                onProgress(
                                    UpdateDownloadProgress(
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes,
                                        fraction = fraction
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }

                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
                onProgress(
                    UpdateDownloadProgress(
                        bytesDownloaded = destFile.length(),
                        totalBytes = destFile.length().coerceAtLeast(totalBytes),
                        fraction = 1f
                    )
                )
                destFile
            }
        }
    }

    /**
     * Off-main-thread installer path: validates the APK (`> 1 MB` + `getPackageArchiveInfo`),
     * streams and commits a `PackageInstaller` session on [Dispatchers.IO], and falls back to
     * `FileProvider` `ACTION_VIEW` if the session API fails on restricted Android TV ROMs.
     */
    suspend fun launchSessionInstallSuspend(
        context: Context,
        apkFile: File,
        minValidBytes: Long = MIN_VALID_APK_BYTES,
        onStage: ((String) -> Unit)? = null
    ): ApkInstallLaunchResult = withContext(Dispatchers.IO) {
        onStage?.invoke("Verifying update package…")
        val verification = verifyDownloadedApk(context, apkFile, minValidBytes)
        if (verification.isFailure) {
            return@withContext ApkInstallLaunchResult.Failed(
                verification.exceptionOrNull()?.message
                    ?: "Downloaded update APK failed integrity verification."
            )
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                withContext(Dispatchers.Main.immediate) {
                    runCatching { context.startActivity(buildUnknownSourcesSettingsIntent(context)) }
                }
                return@withContext ApkInstallLaunchResult.RequiresUnknownSourcesPermission
            }

            onStage?.invoke("Launching Android Package Installer…")
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setSize(apkFile.length())
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite(UPDATE_APK_FILENAME, 0L, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }
                val callbackIntent = Intent(context, AppUpdateInstallStatusReceiver::class.java).apply {
                    action = AppUpdateInstallStatusReceiver.ACTION_INSTALL_SESSION_STATUS
                    `package` = context.packageName
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val statusPendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    piFlags
                )
                session.commit(statusPendingIntent.intentSender)
            }
            ApkInstallLaunchResult.LaunchedInstaller
        } catch (_: Exception) {
            // Fall back to FileProvider ACTION_VIEW if PackageInstaller session fails on restricted TV ROM
            withContext(Dispatchers.Main.immediate) {
                launchFileProviderInstall(context, apkFile)
            }
        }
    }

    /**
     * Synchronous wrapper kept for direct/test callers; verifies APK and commits PackageInstaller session.
     */
    fun launchSessionInstall(
        context: Context,
        apkFile: File,
        minValidBytes: Long = MIN_VALID_APK_BYTES
    ): ApkInstallLaunchResult {
        val verification = verifyDownloadedApk(context, apkFile, minValidBytes)
        if (verification.isFailure) {
            return ApkInstallLaunchResult.Failed(
                verification.exceptionOrNull()?.message
                    ?: "Downloaded update APK failed integrity verification."
            )
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                context.startActivity(buildUnknownSourcesSettingsIntent(context))
                return ApkInstallLaunchResult.RequiresUnknownSourcesPermission
            }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setSize(apkFile.length())
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite(UPDATE_APK_FILENAME, 0L, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                    session.fsync(out)
                }
                val callbackIntent = Intent(context, AppUpdateInstallStatusReceiver::class.java).apply {
                    action = AppUpdateInstallStatusReceiver.ACTION_INSTALL_SESSION_STATUS
                    `package` = context.packageName
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val statusPendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    piFlags
                )
                session.commit(statusPendingIntent.intentSender)
            }
            ApkInstallLaunchResult.LaunchedInstaller
        } catch (_: Exception) {
            launchFileProviderInstall(context, apkFile)
        }
    }

    /**
     * Fallback installer path using `FileProvider` (`ACTION_VIEW`, `application/vnd.android.package-archive`).
     */
    fun launchPackageInstall(
        context: Context,
        apkFile: File,
        minValidBytes: Long = MIN_VALID_APK_BYTES
    ): ApkInstallLaunchResult {
        val verification = verifyDownloadedApk(context, apkFile, minValidBytes)
        if (verification.isFailure) {
            return ApkInstallLaunchResult.Failed(
                verification.exceptionOrNull()?.message
                    ?: "Downloaded update APK failed integrity verification."
            )
        }
        return launchFileProviderInstall(context, apkFile)
    }

    private fun launchFileProviderInstall(context: Context, apkFile: File): ApkInstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkInstallLaunchResult.Failed("Downloaded update APK is missing or empty.")
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                context.startActivity(buildUnknownSourcesSettingsIntent(context))
                ApkInstallLaunchResult.RequiresUnknownSourcesPermission
            } else {
                val installIntent = buildInstallIntent(context, apkFile)
                context.startActivity(installIntent)
                ApkInstallLaunchResult.LaunchedFileProviderInstaller
            }
        } catch (e: Exception) {
            ApkInstallLaunchResult.Failed(e.message ?: "Unable to launch Android Package Installer.")
        }
    }
}
