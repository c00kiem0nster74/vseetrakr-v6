package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val releaseNotes: String,
    val downloadUrl: String,
    val sourceHost: String,
    val isNewer: Boolean
)

sealed interface UpdateCheckResult {
    data class UpToDate(val versionName: String, val versionCode: Int) : UpdateCheckResult
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult
    data class Failure(val message: String) : UpdateCheckResult
}

class AppUpdateChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    suspend fun checkForUpdate(
        rawSource: String,
        currentVersionCode: Int,
        currentVersionName: String
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeFeedUrl(rawSource)
            ?: return@withContext UpdateCheckResult.Failure(
                "Enter a valid HTTPS JSON/GitHub URL or GitHub owner/repo."
            )

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("Accept", "application/vnd.github+json, application/json")
            .header("User-Agent", "vSeeTrakr-Android")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Failure(
                        "Update server returned HTTP ${response.code}"
                    )
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext UpdateCheckResult.Failure("Update feed returned an empty response.")
                }
                parseUpdateResponse(
                    jsonBody = body,
                    fallbackSourceUrl = normalizedUrl,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failure(e.localizedMessage ?: "Unable to reach update feed.")
        }
    }

    fun launchConfirmedUpdateUrl(context: Context, url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private val OWNER_REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

        fun normalizeFeedUrl(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return null

            if (OWNER_REPO_REGEX.matches(trimmed)) {
                return "https://api.github.com/repos/$trimmed/releases/latest"
            }

            val lower = trimmed.lowercase()
            if (!lower.startsWith("https://")) {
                return null
            }

            return try {
                val uri = URI(trimmed)
                val host = uri.host?.lowercase().orEmpty()
                if (host == "github.com" || host == "www.github.com") {
                    val segments = uri.path.orEmpty().split("/").filter { it.isNotBlank() }
                    if (segments.size >= 2 && !trimmed.endsWith(".json", ignoreCase = true)) {
                        return "https://api.github.com/repos/${segments[0]}/${segments[1]}/releases/latest"
                    }
                }
                trimmed
            } catch (_: Exception) {
                null
            }
        }

        fun parseUpdateResponse(
            jsonBody: String,
            fallbackSourceUrl: String,
            currentVersionCode: Int,
            currentVersionName: String
        ): UpdateCheckResult {
            return try {
                val obj = JSONObject(jsonBody)
                val host = try {
                    URI(fallbackSourceUrl).host.orEmpty().ifBlank { "update feed" }
                } catch (_: Exception) {
                    "update feed"
                }

                // 1. GitHub Releases API JSON
                if (obj.has("tag_name")) {
                    val tag = obj.optString("tag_name").trim().ifBlank { obj.optString("name").trim() }
                    val notes = obj.optString("body").trim()
                    val remoteCode = obj.optInt("version_code", 0)
                    val assets = obj.optJSONArray("assets")
                    var apkUrl = ""
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val assetName = asset.optString("name")
                            val dl = asset.optString("browser_download_url")
                            if (assetName.endsWith(".apk", ignoreCase = true) && dl.startsWith("https://", ignoreCase = true)) {
                                apkUrl = dl
                                break
                            }
                        }
                    }
                    val htmlUrl = obj.optString("html_url").trim()
                    val downloadUrl = apkUrl.ifBlank { htmlUrl }
                    if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
                        return UpdateCheckResult.Failure("Release has no valid HTTPS download URL.")
                    }

                    val isNewer = isRemoteVersionNewer(
                        currentCode = currentVersionCode,
                        currentName = currentVersionName,
                        remoteCode = remoteCode,
                        remoteName = tag
                    )
                    return if (isNewer) {
                        UpdateCheckResult.Available(
                            AppUpdateInfo(
                                latestVersionName = tag.ifBlank { "New Release" },
                                latestVersionCode = remoteCode,
                                releaseNotes = notes.ifBlank { "A newer GitHub release is available for download." },
                                downloadUrl = downloadUrl,
                                sourceHost = host,
                                isNewer = true
                            )
                        )
                    } else {
                        UpdateCheckResult.UpToDate(currentVersionName, currentVersionCode)
                    }
                }

                // 2. Custom JSON release manifest
                val remoteCode = when {
                    obj.has("versionCode") -> obj.optInt("versionCode", 0)
                    obj.has("version_code") -> obj.optInt("version_code", 0)
                    else -> 0
                }
                val remoteName = obj.optString("versionName").trim()
                    .ifBlank { obj.optString("version_name").trim() }
                    .ifBlank { obj.optString("version").trim() }
                val downloadUrl = obj.optString("downloadUrl").trim()
                    .ifBlank { obj.optString("download_url").trim() }
                    .ifBlank { obj.optString("apkUrl").trim() }
                    .ifBlank { obj.optString("url").trim() }
                val notes = obj.optString("releaseNotes").trim()
                    .ifBlank { obj.optString("release_notes").trim() }
                    .ifBlank { obj.optString("changelog").trim() }
                    .ifBlank { obj.optString("notes").trim() }

                if (remoteCode <= 0 && remoteName.isBlank()) {
                    return UpdateCheckResult.Failure("JSON manifest must include versionCode or versionName.")
                }

                val isNewer = isRemoteVersionNewer(
                    currentCode = currentVersionCode,
                    currentName = currentVersionName,
                    remoteCode = remoteCode,
                    remoteName = remoteName
                )
                if (!isNewer) {
                    return UpdateCheckResult.UpToDate(currentVersionName, currentVersionCode)
                }
                if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
                    return UpdateCheckResult.Failure("Update available, but manifest downloadUrl must use HTTPS.")
                }

                UpdateCheckResult.Available(
                    AppUpdateInfo(
                        latestVersionName = remoteName.ifBlank { "Build $remoteCode" },
                        latestVersionCode = remoteCode,
                        releaseNotes = notes.ifBlank { "A newer app version is ready to download." },
                        downloadUrl = downloadUrl,
                        sourceHost = host,
                        isNewer = true
                    )
                )
            } catch (_: Exception) {
                UpdateCheckResult.Failure("Unable to parse update manifest JSON.")
            }
        }

        fun isRemoteVersionNewer(
            currentCode: Int,
            currentName: String,
            remoteCode: Int,
            remoteName: String
        ): Boolean {
            if (remoteCode > 0 && currentCode > 0) {
                if (remoteCode != currentCode) {
                    return remoteCode > currentCode
                }
            }
            if (remoteName.isNotBlank()) {
                return compareSemver(remoteName, currentName) > 0
            }
            return remoteCode > currentCode
        }

        fun compareSemver(remote: String, current: String): Int {
            val rParts = parseVersionParts(remote)
            val cParts = parseVersionParts(current)
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r.compareTo(c)
            }
            return 0
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val core = cleaned.substringBefore("-").substringBefore("+")
            return core.split(".")
                .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }
                .ifEmpty { listOf(0) }
        }
    }
}
