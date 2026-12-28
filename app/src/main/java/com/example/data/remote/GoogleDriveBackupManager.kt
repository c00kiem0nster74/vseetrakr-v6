package com.example.data.remote

import android.accounts.Account
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class GoogleDriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String = ""
)

sealed class GoogleDriveExportResult {
    data class Success(val fileId: String, val fileName: String, val accountEmail: String) : GoogleDriveExportResult()
    data class FallbackToQr(val reason: String) : GoogleDriveExportResult()
    data class Error(val message: String) : GoogleDriveExportResult()
}

sealed class GoogleDriveImportResult {
    data class Success(
        val fileName: String,
        val content: String,
        val accountEmail: String
    ) : GoogleDriveImportResult()
    data class FallbackToQr(val reason: String) : GoogleDriveImportResult()
    data class Error(val message: String) : GoogleDriveImportResult()
}

sealed class GoogleDriveAvatarResult {
    data class Success(val localFilePath: String, val fileName: String) : GoogleDriveAvatarResult()
    data class FallbackToQr(val reason: String) : GoogleDriveAvatarResult()
    data class Error(val message: String) : GoogleDriveAvatarResult()
}

/**
 * Google Drive REST v3 import/export helper using the currently signed-in Google account.
 *
 * When Google Play Services / Drive OAuth token acquisition is unavailable on an Android TV box
 * (or the user is not signed in with a Google account), every operation gracefully returns
 * `FallbackToQr` so the caller can automatically fall back to the local QR/HTTP companion flow.
 */
class GoogleDriveBackupManager(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val tokenProvider: suspend (email: String) -> String? = { email ->
        acquireDriveAccessTokenReflectively(context, email)
    },
    private val driveFilesEndpoint: String = DRIVE_FILES_URL,
    private val driveUploadEndpoint: String = DRIVE_UPLOAD_URL
) {
    companion object {
        private const val TAG = "GoogleDriveBackupMgr"
        const val DRIVE_SCOPE = "oauth2:https://www.googleapis.com/auth/drive.file"
        const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
        const val BACKUP_PREFIX = "vseetrakr_"
        private const val MULTIPART_BOUNDARY = "vseetrakr_drive_boundary_8842"

        /**
         * Attempts to obtain an OAuth2 access token for [DRIVE_SCOPE] via GoogleAuthUtil if Play
         * Services auth is available on this box; returns `null` safely on stripped TV ROMs.
         */
        private fun acquireDriveAccessTokenReflectively(context: Context, email: String): String? {
            if (email.isBlank()) return null
            if (GoogleAuthManager.isPlayServicesLimited(context)) return null
            return runCatching {
                val clazz = Class.forName("com.google.android.gms.auth.GoogleAuthUtil")
                val method = clazz.getMethod(
                    "getToken",
                    Context::class.java,
                    Account::class.java,
                    String::class.java
                )
                val account = Account(email.trim(), "com.google")
                val token = method.invoke(null, context, account, DRIVE_SCOPE) as? String
                token?.trim()?.takeIf { it.isNotEmpty() }
            }.onFailure { err ->
                Log.w(TAG, "Google Drive token unavailable on this device (${err.javaClass.simpleName}); falling back to QR/HTTP.")
            }.getOrNull()
        }

        internal fun buildMultipartPayload(
            fileName: String,
            mimeType: String,
            content: String
        ): Pair<String, String> {
            val metadataJson = JSONObject().apply {
                put("name", fileName)
                put("mimeType", mimeType)
            }.toString()
            val body = buildString {
                append("--").append(MULTIPART_BOUNDARY).append("\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadataJson).append("\r\n")
                append("--").append(MULTIPART_BOUNDARY).append("\r\n")
                append("Content-Type: ").append(mimeType).append("\r\n\r\n")
                append(content).append("\r\n")
                append("--").append(MULTIPART_BOUNDARY).append("--")
            }
            return "multipart/related; boundary=$MULTIPART_BOUNDARY" to body
        }

        internal fun parseDriveFileList(rawJson: String): List<GoogleDriveFileItem> {
            return runCatching {
                val arr: JSONArray = JSONObject(rawJson).optJSONArray("files") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val name = obj.optString("name").trim()
                        if (id.isNotEmpty() && name.isNotEmpty()) {
                            add(
                                GoogleDriveFileItem(
                                    id = id,
                                    name = name,
                                    mimeType = obj.optString("mimeType").trim(),
                                    modifiedTime = obj.optString("modifiedTime").trim()
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun exportTextFile(
        accountEmail: String?,
        fileName: String,
        mimeType: String,
        content: String
    ): GoogleDriveExportResult = withContext(Dispatchers.IO) {
        val cleanEmail = accountEmail?.trim().orEmpty()
        if (cleanEmail.isBlank()) {
            return@withContext GoogleDriveExportResult.FallbackToQr(
                "Sign in with a Google account to use Google Drive. Using local QR/HTTP download instead."
            )
        }
        val token = runCatching { tokenProvider(cleanEmail) }.getOrNull()
        if (token.isNullOrBlank()) {
            return@withContext GoogleDriveExportResult.FallbackToQr(
                "Google Drive authorization is unavailable on this TV box. Using local QR/HTTP transfer instead."
            )
        }
        val (contentType, payload) = buildMultipartPayload(
            fileName = fileName,
            mimeType = mimeType,
            content = content
        )
        val req = Request.Builder()
            .url(driveUploadEndpoint)
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(contentType.toMediaType()))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 401 || resp.code == 403) {
                        return@withContext GoogleDriveExportResult.FallbackToQr(
                            "Google Drive access was not granted (HTTP ${resp.code}). Using local QR/HTTP download instead."
                        )
                    }
                    return@withContext GoogleDriveExportResult.Error(
                        "Google Drive export failed (HTTP ${resp.code})."
                    )
                }
                val fileId = runCatching { JSONObject(body).optString("id").trim() }.getOrDefault("")
                GoogleDriveExportResult.Success(
                    fileId = fileId.ifBlank { fileName },
                    fileName = fileName,
                    accountEmail = cleanEmail
                )
            }
        }.getOrElse { err ->
            GoogleDriveExportResult.FallbackToQr(
                "Could not reach Google Drive (${err.message ?: "network error"}). Using local QR/HTTP download instead."
            )
        }
    }

    suspend fun importLatestWatchlistBackup(
        accountEmail: String?
    ): GoogleDriveImportResult = withContext(Dispatchers.IO) {
        val cleanEmail = accountEmail?.trim().orEmpty()
        if (cleanEmail.isBlank()) {
            return@withContext GoogleDriveImportResult.FallbackToQr(
                "Sign in with a Google account for Google Drive import. Ready for QR/HTTP upload below."
            )
        }
        val token = runCatching { tokenProvider(cleanEmail) }.getOrNull()
        if (token.isNullOrBlank()) {
            return@withContext GoogleDriveImportResult.FallbackToQr(
                "Google Drive services are unavailable on this box. Scan the QR code below to upload from your phone."
            )
        }
        val query = URLEncoder.encode(
            "trashed=false and (name contains '$BACKUP_PREFIX' or mimeType='application/json' or mimeType='text/csv')",
            "UTF-8"
        )
        val listUrl = "$driveFilesEndpoint?q=$query&orderBy=modifiedTime%20desc&pageSize=10&fields=files(id,name,mimeType,modifiedTime)"
        val listReq = Request.Builder()
            .url(listUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        runCatching {
            val files = client.newCall(listReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 401 || resp.code == 403) {
                        return@withContext GoogleDriveImportResult.FallbackToQr(
                            "Google Drive access is unavailable (HTTP ${resp.code}). Use the QR/HTTP upload card below."
                        )
                    }
                    return@withContext GoogleDriveImportResult.Error("Google Drive list failed (HTTP ${resp.code}).")
                }
                parseDriveFileList(body)
            }
            val latest = files.firstOrNull()
                ?: return@withContext GoogleDriveImportResult.FallbackToQr(
                    "No vSeeTrakr watchlist files found in Google Drive. You can upload one via the QR code below."
                )

            val dlReq = Request.Builder()
                .url("$driveFilesEndpoint/${latest.id}?alt=media")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(dlReq).execute().use { dlResp ->
                val content = dlResp.body?.string().orEmpty()
                if (!dlResp.isSuccessful || content.isBlank()) {
                    return@withContext GoogleDriveImportResult.Error(
                        "Failed to download ${latest.name} from Google Drive."
                    )
                }
                GoogleDriveImportResult.Success(
                    fileName = latest.name,
                    content = content,
                    accountEmail = cleanEmail
                )
            }
        }.getOrElse { err ->
            GoogleDriveImportResult.FallbackToQr(
                "Google Drive import unavailable (${err.message ?: "network error"}). Use the QR/HTTP upload card below."
            )
        }
    }

    suspend fun importLatestAvatarImage(
        accountEmail: String?,
        profileId: String
    ): GoogleDriveAvatarResult = withContext(Dispatchers.IO) {
        val cleanEmail = accountEmail?.trim().orEmpty()
        if (cleanEmail.isBlank()) {
            return@withContext GoogleDriveAvatarResult.FallbackToQr(
                "Sign in with a Google account for Google Drive avatars, or upload via QR code."
            )
        }
        val token = runCatching { tokenProvider(cleanEmail) }.getOrNull()
        if (token.isNullOrBlank()) {
            return@withContext GoogleDriveAvatarResult.FallbackToQr(
                "Google Drive is unavailable on this box. Scan the QR code to upload a custom avatar from your phone."
            )
        }
        val query = URLEncoder.encode(
            "trashed=false and mimeType contains 'image/'",
            "UTF-8"
        )
        val listUrl = "$driveFilesEndpoint?q=$query&orderBy=modifiedTime%20desc&pageSize=10&fields=files(id,name,mimeType,modifiedTime)"
        val listReq = Request.Builder()
            .url(listUrl)
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        runCatching {
            val files = client.newCall(listReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext GoogleDriveAvatarResult.FallbackToQr(
                        "Google Drive image access unavailable (HTTP ${resp.code}). Use QR upload instead."
                    )
                }
                parseDriveFileList(body)
            }
            val latest = files.firstOrNull()
                ?: return@withContext GoogleDriveAvatarResult.FallbackToQr(
                    "No avatar image found in Google Drive. Scan the QR code to upload an image from your phone."
                )
            val dlReq = Request.Builder()
                .url("$driveFilesEndpoint/${latest.id}?alt=media")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(dlReq).execute().use { dlResp ->
                val bytes = dlResp.body?.bytes()
                if (!dlResp.isSuccessful || bytes == null || bytes.isEmpty()) {
                    return@withContext GoogleDriveAvatarResult.Error("Could not download avatar image from Google Drive.")
                }
                val dir = File(context.filesDir, "avatars").apply { mkdirs() }
                val safeId = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "primary" }
                val outFile = File(dir, "avatar_${safeId}_${System.currentTimeMillis()}.img")
                outFile.writeBytes(bytes)
                GoogleDriveAvatarResult.Success(
                    localFilePath = outFile.absolutePath,
                    fileName = latest.name
                )
            }
        }.getOrElse { err ->
            GoogleDriveAvatarResult.FallbackToQr(
                "Google Drive unavailable (${err.message ?: "network error"}). Use QR upload instead."
            )
        }
    }
}
