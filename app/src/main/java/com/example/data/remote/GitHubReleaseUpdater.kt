package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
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
    data object RequiresUnknownSourcesPermission : ApkInstallLaunchResult
    data class Failed(val message: String) : ApkInstallLaunchResult
}

/**
 * Deterministic version code parser & comparator for GitHub Releases tags (e.g. `v6.08`, `6.10`, `v7.0`, `v6.09-tv`)
 * compared against `BuildConfig.VERSION_CODE` (`608`, `610`, `700`, etc.).
 */
object ReleaseVersionComparator {
    private val MAJOR_MINOR_REGEX = Regex("""(?i)^v?(\d+)\.(\d+)(?:\.(\d+))?""")
    private val BUILD_CODE_REGEX = Regex("""(?i)(?:versionCode|version_code|build)\s*[:=#]?\s*(\d{3,6})""")
    private val PURE_INT_REGEX = Regex("""^v?(\d{3,6})$""")

    /**
     * Converts a GitHub release `tag_name` (and optional release notes containing `versionCode: 609`)
     * into an integer version code aligned with vSeeTrakr's `major * 100 + minor` convention:
     * - `"v6.08"` -> `608`
     * - `"v6.09"` -> `609`
     * - `"v6.10"` -> `610`
     * - `"v7.0"` -> `700`
     * - `"v7.00"` -> `700`
     * - `"612"` -> `612`
     */
    fun parseTagToVersionCode(tagName: String, releaseBody: String = ""): Int? {
        val clean = tagName.trim()
        if (clean.isEmpty()) return null

        // Explicit versionCode override in release body (e.g., "versionCode: 609")
        BUILD_CODE_REGEX.find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { explicit ->
            if (explicit > 0) return explicit
        }

        // Standard semantic major.minor(.patch) tag (e.g., v6.08, v6.9, v7.00)
        MAJOR_MINOR_REGEX.find(clean)?.let { match ->
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minorStr = match.groupValues[2]
            val minorVal = minorStr.toIntOrNull() ?: return null
            val normalizedMinor = when {
                minorStr.length == 1 && minorVal == 0 -> 0
                minorStr.length == 1 -> minorVal * 10 // e.g., v6.9 -> 690 vs v6.09 -> 609; wait: handle carefully below
                else -> minorVal.coerceAtMost(99)
            }
            // Match Gradle's formatting: 608 -> "6.08", 610 -> "6.10", 700 -> "7.00".
            // If someone writes "v6.9", treat single digit minor 1..9 as 609 when major == 6? No:
            // Standard semver: v6.9 is 6.90 (minor 90) or v6.09 is 6.09 (minor 9).
            // For safety with 2-digit Gradle minor (00..99):
            // "6.09" has length 2 -> 9 -> 609. "6.10" has length 2 -> 10 -> 610. "7.0" has length 1 -> 0 -> 700.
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

    fun isRemoteNewer(
        remoteTagName: String,
        currentVersionCode: Int,
        releaseBody: String = ""
    ): Boolean {
        val remoteCode = parseTagToVersionCode(remoteTagName, releaseBody) ?: return false
        return remoteCode > currentVersionCode
    }
}

/**
 * Non-blocking GitHub Releases startup auto-updater for `c00kiem0nster74/vseetrakr-v6`.
 *
 * - Queries `https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest`
 * - Compares release `tag_name` / version code against `BuildConfig.VERSION_CODE`
 * - Downloads APK to `cacheDir/updates/app-vseetrakr.apk` with live progress reporting
 * - Launches Android system `PackageInstaller` via `FileProvider` (`ACTION_VIEW`, `application/vnd.android.package-archive`)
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

        fun buildUnknownSourcesSettingsIntent(context: Context): Intent =
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Checks GitHub Releases for a newer release than [currentVersionCode].
     * Returns `Result.success(release)` when an update with an APK asset is available,
     * `Result.success(null)` when already up-to-date, or `Result.failure(e)` on error.
     */
    suspend fun checkLatestRelease(
        currentVersionCode: Int = BuildConfig.VERSION_CODE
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
                parseReleaseJson(rawBody, currentVersionCode)
            }
        }
    }

    internal fun parseReleaseJson(
        rawJson: String,
        currentVersionCode: Int
    ): GitHubReleaseInfo? {
        val json = JSONObject(rawJson)
        if (json.optBoolean("draft", false)) return null
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank()) return null

        val releaseNotes = json.optString("body", "").trim()
        val remoteCode = ReleaseVersionComparator.parseTagToVersionCode(tagName, releaseNotes)
            ?: return null
        if (remoteCode <= currentVersionCode) return null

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
     * Launches the Android system `PackageInstaller` via `FileProvider` (`ACTION_VIEW`, `application/vnd.android.package-archive`).
     */
    fun launchPackageInstall(context: Context, apkFile: File): ApkInstallLaunchResult {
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
                ApkInstallLaunchResult.LaunchedInstaller
            }
        } catch (e: Exception) {
            ApkInstallLaunchResult.Failed(e.message ?: "Unable to launch Android Package Installer.")
        }
    }
}
