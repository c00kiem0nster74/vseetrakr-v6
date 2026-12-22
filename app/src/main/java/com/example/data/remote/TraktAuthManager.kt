package com.example.data.remote

import android.graphics.Bitmap
import android.graphics.Color
import com.example.BuildConfig
import com.example.data.local.UserPreferencesDataStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

data class TraktDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSec: Int,
    val intervalSec: Int
) {
    /**
     * Trakt activation QR URL using Trakt's official path-segment format (`https://trakt.tv/activate/<CODE>`)
     * so scanning from a phone camera automatically pre-fills the activation PIN on Trakt.tv.
     */
    val activationQrUrl: String
        get() {
            val base = verificationUrl.trim().trimEnd('/')
            val cleanCode = userCode.trim().replace(" ", "")
            val encodedCode = URLEncoder.encode(cleanCode, StandardCharsets.UTF_8.name())
            return "$base/$encodedCode"
        }
}

data class TraktConfigValidation(
    val hasClientId: Boolean,
    val hasClientSecret: Boolean = false
) {
    val canStartDeviceCode: Boolean get() = hasClientId
    // Modern Trakt apps sign in with PKCE / public OAuth and do not issue a client_secret.
    val isValid: Boolean get() = hasClientId

    fun missingSummary(): String? = when {
        !hasClientId ->
            "TRAKT_CLIENT_ID is missing. Add it in the AI Studio Secrets panel and click Apply changes before exporting."
        else -> null
    }
}

sealed class TraktDeviceCodeResult {
    data class Success(val code: TraktDeviceCode) : TraktDeviceCodeResult()
    data class Error(val message: String, val httpCode: Int? = null) : TraktDeviceCodeResult()
}

sealed class TraktPollResult {
    data class Success(val verifiedUsername: String? = null) : TraktPollResult()
    data class Error(val message: String, val httpCode: Int? = null) : TraktPollResult()
}

object QrCodeGenerator {
    fun generateQrBitmap(content: String, sizePx: Int = 480): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 4,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Handles the Trakt OAuth 2.0 Device Authentication flow, token refresh, token revocation,
 * and Bearer token handshake verification using BuildConfig secrets injected via Secrets Gradle Plugin.
 */
class TraktAuthManager(
    private val prefs: UserPreferencesDataStore,
    private val client: OkHttpClient = OkHttpClient(),
    private val apiBaseUrl: String = DEFAULT_API_BASE,
    private val clientIdProvider: () -> String = { BuildConfig.TRAKT_CLIENT_ID },
    private val clientSecretProvider: () -> String = { BuildConfig.TRAKT_CLIENT_SECRET }
) {
    private val baseUrl = apiBaseUrl.trimEnd('/')
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val tokenMutex = Mutex()
    private var onTokensUpdated: (suspend (accessToken: String, refreshToken: String, expiresAtSec: Long) -> Unit)? = null

    fun setOnTokensUpdatedListener(
        listener: suspend (accessToken: String, refreshToken: String, expiresAtSec: Long) -> Unit
    ) {
        onTokensUpdated = listener
    }

    val clientId: String
        get() = sanitizeSecret(clientIdProvider())

    val clientSecret: String
        get() = sanitizeSecret(clientSecretProvider())

    fun isClientConfigured(): Boolean = isConfiguredSecret(clientId, "MY_TRAKT_CLIENT_ID")

    fun isClientSecretConfigured(): Boolean = isConfiguredSecret(clientSecret, "MY_TRAKT_CLIENT_SECRET")

    fun verifyOAuthConfig(): TraktConfigValidation = TraktConfigValidation(
        hasClientId = isClientConfigured(),
        hasClientSecret = isClientSecretConfigured()
    )

    /**
     * Returns true only when the user has explicitly opted into optional Trakt sync mode.
     * Defaults to false so Local Room + Cloud Firestore remain the primary sync layer.
     */
    suspend fun isTraktSyncEnabled(): Boolean = prefs.isTraktSyncEnabled()

    /**
     * Single canonical Trakt gate: requires `traktSyncEnabled && !accessToken.isNullOrBlank()`.
     */
    suspend fun isTraktActive(): Boolean = prefs.isTraktActive()

    suspend fun requestDeviceCode(): TraktDeviceCode? =
        (requestDeviceCodeResult() as? TraktDeviceCodeResult.Success)?.code

    /**
     * Requests a Trakt OAuth 2.0 device code + QR verification URL.
     */
    suspend fun requestDeviceCodeResult(): TraktDeviceCodeResult = withContext(Dispatchers.IO) {
        if (!isClientConfigured()) {
            return@withContext TraktDeviceCodeResult.Error(
                verifyOAuthConfig().missingSummary() ?: "TRAKT_CLIENT_ID is not configured."
            )
        }
        val activeClientId = clientId
        try {
            val body = JSONObject()
                .put("client_id", activeClientId)
                .toString()
                .toRequestBody(jsonType)
            val req = Request.Builder()
                .url("$baseUrl/oauth/device/code")
                .post(body)
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", activeClientId)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractErrorDescription(raw)
                    val msg = when (resp.code) {
                        401, 403 -> "Trakt rejected TRAKT_CLIENT_ID (HTTP ${resp.code}). Verify TRAKT_CLIENT_ID in AI Studio Secrets and click Apply changes."
                        else -> "Trakt device code request failed (HTTP ${resp.code})${detail?.let { ": $it" }.orEmpty()}"
                    }
                    return@withContext TraktDeviceCodeResult.Error(msg, resp.code)
                }
                val json = JSONObject(raw.ifBlank { "{}" })
                val deviceCode = json.optString("device_code").trim()
                val userCode = json.optString("user_code").trim()
                val verificationUrl = json.optString("verification_url").trim()
                    .ifBlank { "https://trakt.tv/activate" }
                if (deviceCode.isBlank() || userCode.isBlank()) {
                    return@withContext TraktDeviceCodeResult.Error(
                        "Trakt returned an incomplete OAuth device code response."
                    )
                }
                TraktDeviceCodeResult.Success(
                    TraktDeviceCode(
                        deviceCode = deviceCode,
                        userCode = userCode,
                        verificationUrl = verificationUrl,
                        expiresInSec = json.optInt("expires_in", 600).coerceAtLeast(30),
                        intervalSec = json.optInt("interval", 5).coerceAtLeast(1)
                    )
                )
            }
        } catch (e: Exception) {
            TraktDeviceCodeResult.Error(
                "Could not reach Trakt.tv (${e.message ?: "network error"})."
            )
        }
    }

    suspend fun pollForAccessToken(
        code: TraktDeviceCode,
        initialDelayOverrideMs: Long? = null
    ): TraktPollResult = withContext(Dispatchers.IO) {
        if (!isClientConfigured()) {
            return@withContext TraktPollResult.Error(
                verifyOAuthConfig().missingSummary() ?: "TRAKT_CLIENT_ID is not configured."
            )
        }

        val activeClientId = clientId
        val activeClientSecret = clientSecret
        val hasSecret = isClientSecretConfigured()

        val deadlineMs = System.currentTimeMillis() + (code.expiresInSec * 1000L)
        var currentIntervalMs = initialDelayOverrideMs ?: (code.intervalSec * 1000L)

        while (System.currentTimeMillis() < deadlineMs) {
            if (currentIntervalMs > 0L) {
                delay(currentIntervalMs)
            }

            try {
                val payloadJson = JSONObject()
                    .put("code", code.deviceCode)
                    .put("client_id", activeClientId)
                if (hasSecret) {
                    payloadJson.put("client_secret", activeClientSecret)
                }
                val payload = payloadJson.toString().toRequestBody(jsonType)
                val req = Request.Builder()
                    .url("$baseUrl/oauth/device/token")
                    .post(payload)
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", activeClientId)
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    when (resp.code) {
                        200 -> {
                            val json = JSONObject(raw.ifBlank { "{}" })
                            val access = json.optString("access_token").trim()
                            val refresh = json.optString("refresh_token").trim()
                            val tokenType = json.optString("token_type", "bearer").trim()
                            if (access.isBlank()) {
                                return@withContext TraktPollResult.Error(
                                    "Trakt token handshake succeeded without an access_token."
                                )
                            }
                            if (tokenType.isNotBlank() && !tokenType.equals("bearer", ignoreCase = true)) {
                                return@withContext TraktPollResult.Error(
                                    "Unexpected Trakt OAuth token_type: $tokenType"
                                )
                            }

                            val verification = verifyAccessTokenHandshake(access, activeClientId)
                            if (verification is TokenVerificationResult.Rejected) {
                                return@withContext TraktPollResult.Error(
                                    "Trakt token handshake verification failed (HTTP ${verification.httpCode}). Verify TRAKT_CLIENT_ID in AI Studio Secrets.",
                                    verification.httpCode
                                )
                            }

                            val nowSec = System.currentTimeMillis() / 1000L
                            val createdAt = json.optLong("created_at", 0L).takeIf { it > 0L } ?: nowSec
                            val expiresIn = json.optLong("expires_in", 86400L).coerceAtLeast(60L)
                            val expiresAt = createdAt + expiresIn

                            val verifiedUser = (verification as? TokenVerificationResult.Verified)?.username
                            tokenMutex.withLock {
                                prefs.saveTraktTokens(access, refresh, expiresAt)
                                if (!verifiedUser.isNullOrBlank()) {
                                    prefs.saveTraktIdentity(username = verifiedUser)
                                }
                                prefs.setTraktSyncEnabled(true)
                            }
                            runCatching { onTokensUpdated?.invoke(access, refresh, expiresAt) }
                            return@withContext TraktPollResult.Success(verifiedUsername = verifiedUser)
                        }
                        400 -> Unit // Authorization still pending
                        401, 403 -> {
                            val detail = extractErrorDescription(raw)
                            val message = "Trakt rejected the OAuth token handshake (HTTP ${resp.code})${detail?.let { ": $it" }.orEmpty()}. Verify your TRAKT_CLIENT_ID in the AI Studio Secrets panel."
                            return@withContext TraktPollResult.Error(message, resp.code)
                        }
                        404 -> return@withContext TraktPollResult.Error("Invalid Trakt device code.", 404)
                        409 -> return@withContext TraktPollResult.Error("This Trakt pairing code was already used.", 409)
                        410 -> return@withContext TraktPollResult.Error("Trakt pairing code expired. Generate a new QR code.", 410)
                        418 -> return@withContext TraktPollResult.Error("Pairing was denied on Trakt.tv.", 418)
                        429 -> {
                            currentIntervalMs = (currentIntervalMs * 2L).coerceIn(5_000L, 15_000L)
                        }
                        else -> {
                            val detail = extractErrorDescription(raw)
                            return@withContext TraktPollResult.Error(
                                "Trakt token handshake failed (HTTP ${resp.code})${detail?.let { ": $it" }.orEmpty()}.",
                                resp.code
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Transient network error while polling; retry until deadline
            }
        }
        TraktPollResult.Error("Trakt pairing timed out. Tap Refresh QR Code to try again.")
    }

    internal suspend fun verifyAccessTokenHandshake(
        accessToken: String,
        activeClientId: String = clientId
    ): TokenVerificationResult = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() || !isConfiguredSecret(activeClientId, "MY_TRAKT_CLIENT_ID")) {
            return@withContext TokenVerificationResult.Rejected(401)
        }
        val req = Request.Builder()
            .url("$baseUrl/users/settings")
            .get()
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", activeClientId)
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                when {
                    resp.isSuccessful -> {
                        val username = runCatching {
                            JSONObject(raw).optJSONObject("user")?.optString("username")?.trim()
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        TokenVerificationResult.Verified(username)
                    }
                    resp.code == 401 || resp.code == 403 -> TokenVerificationResult.Rejected(resp.code)
                    else -> TokenVerificationResult.TransientFailure
                }
            }
        } catch (_: Exception) {
            TokenVerificationResult.TransientFailure
        }
    }

    suspend fun restoreFromCloudIfNeeded(
        cloudAccess: String,
        cloudRefresh: String,
        cloudExpiresAt: Long
    ): Boolean = tokenMutex.withLock {
        if (cloudAccess.isBlank() && cloudRefresh.isBlank()) return@withLock false
        val localAccess = prefs.getTraktAccessToken().orEmpty()
        val localRefresh = prefs.getTraktRefreshToken().orEmpty()
        val localExpires = prefs.getTraktExpiresAt()
        val shouldRestore = (localAccess.isBlank() && localRefresh.isBlank()) ||
            (cloudExpiresAt > localExpires && cloudAccess.isNotBlank())
        if (shouldRestore) {
            prefs.saveTraktTokens(cloudAccess, cloudRefresh, cloudExpiresAt)
            true
        } else {
            false
        }
    }

    suspend fun getValidAccessToken(
        forceRefresh: Boolean = false,
        requireSyncEnabled: Boolean = true
    ): String? = withContext(Dispatchers.IO) {
        if (requireSyncEnabled && !prefs.isTraktActive()) return@withContext null
        if (!isClientConfigured()) return@withContext null
        val activeClientId = clientId
        val activeClientSecret = clientSecret
        val hasSecret = isClientSecretConfigured()

        tokenMutex.withLock {
            val access = prefs.getTraktAccessToken().orEmpty()
            val refresh = prefs.getTraktRefreshToken().orEmpty()
            if (requireSyncEnabled && !UserPreferencesDataStore.isTraktActive(prefs.isTraktSyncEnabled(), access)) {
                return@withLock null
            }
            if (access.isBlank()) return@withLock null

            val expiresAt = prefs.getTraktExpiresAt()
            val nowSec = System.currentTimeMillis() / 1000L
            if (!forceRefresh && nowSec + 300 < expiresAt) {
                return@withLock access
            }

            if (refresh.isBlank()) {
                return@withLock access.takeIf { it.isNotBlank() }
            }

            try {
                val payloadJson = JSONObject()
                    .put("refresh_token", refresh)
                    .put("client_id", activeClientId)
                    .put("redirect_uri", OOB_REDIRECT_URI)
                    .put("grant_type", "refresh_token")
                if (hasSecret) {
                    payloadJson.put("client_secret", activeClientSecret)
                }
                val payload = payloadJson.toString().toRequestBody(jsonType)
                val req = Request.Builder()
                    .url("$baseUrl/oauth/token")
                    .post(payload)
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", activeClientId)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withLock access.takeIf { it.isNotBlank() }
                    }
                    val json = JSONObject(resp.body?.string() ?: "{}")
                    val newAccess = json.optString("access_token").trim()
                    if (newAccess.isBlank()) {
                        return@withLock access.takeIf { it.isNotBlank() }
                    }
                    val newRefresh = json.optString("refresh_token", refresh).trim().ifBlank { refresh }
                    val createdAt = json.optLong("created_at", 0L).takeIf { it > 0L } ?: nowSec
                    val newExpiresAt = createdAt + json.optLong("expires_in", 86400L).coerceAtLeast(60L)
                    prefs.saveTraktTokens(newAccess, newRefresh, newExpiresAt)
                    runCatching { onTokensUpdated?.invoke(newAccess, newRefresh, newExpiresAt) }
                    newAccess
                }
            } catch (_: Exception) {
                access.takeIf { it.isNotBlank() }
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        val activeClientId = clientId
        val activeClientSecret = clientSecret
        val hasSecret = isClientSecretConfigured()
        val tokenToRevoke = tokenMutex.withLock {
            val current = prefs.getTraktAccessToken().orEmpty()
            prefs.clearTraktTokens()
            current
        }
        if (tokenToRevoke.isNotBlank() && isClientConfigured()) {
            runCatching {
                val payloadJson = JSONObject()
                    .put("token", tokenToRevoke)
                    .put("client_id", activeClientId)
                if (hasSecret) {
                    payloadJson.put("client_secret", activeClientSecret)
                }
                val req = Request.Builder()
                    .url("$baseUrl/oauth/revoke")
                    .post(payloadJson.toString().toRequestBody(jsonType))
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", activeClientId)
                    .build()
                client.newCall(req).execute().close()
            }
        }
        runCatching { onTokensUpdated?.invoke("", "", 0L) }
    }

    /**
     * Exchanges an OAuth 2.0 Authorization Code using PKCE (`code_verifier`, no `client_secret`).
     */
    suspend fun exchangeAuthorizationCodeWithPkce(
        code: String,
        redirectUri: String,
        codeVerifier: String
    ): TraktPollResult = withContext(Dispatchers.IO) {
        if (!isClientConfigured()) {
            return@withContext TraktPollResult.Error("TRAKT_CLIENT_ID is not configured.")
        }
        val activeClientId = clientId
        try {
            val payloadJson = JSONObject()
                .put("code", code.trim())
                .put("client_id", activeClientId)
                .put("redirect_uri", redirectUri)
                .put("grant_type", "authorization_code")
                .put("code_verifier", codeVerifier)
            if (isClientSecretConfigured()) {
                payloadJson.put("client_secret", clientSecret)
            }
            val req = Request.Builder()
                .url("$baseUrl/oauth/token")
                .post(payloadJson.toString().toRequestBody(jsonType))
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", activeClientId)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractErrorDescription(raw)
                    return@withContext TraktPollResult.Error(
                        "Trakt PKCE token exchange failed (HTTP ${resp.code})${detail?.let { ": $it" }.orEmpty()}.",
                        resp.code
                    )
                }
                val json = JSONObject(raw.ifBlank { "{}" })
                val access = json.optString("access_token").trim()
                val refresh = json.optString("refresh_token").trim()
                if (access.isBlank()) {
                    return@withContext TraktPollResult.Error("Trakt PKCE exchange returned no access_token.")
                }
                val verification = verifyAccessTokenHandshake(access, activeClientId)
                if (verification is TokenVerificationResult.Rejected) {
                    return@withContext TraktPollResult.Error(
                        "Trakt token verification failed (HTTP ${verification.httpCode}).",
                        verification.httpCode
                    )
                }
                val nowSec = System.currentTimeMillis() / 1000L
                val createdAt = json.optLong("created_at", 0L).takeIf { it > 0L } ?: nowSec
                val expiresIn = json.optLong("expires_in", 86400L).coerceAtLeast(60L)
                val expiresAt = createdAt + expiresIn
                val verifiedUser = (verification as? TokenVerificationResult.Verified)?.username
                tokenMutex.withLock {
                    prefs.saveTraktTokens(access, refresh, expiresAt)
                    if (!verifiedUser.isNullOrBlank()) {
                        prefs.saveTraktIdentity(username = verifiedUser)
                    }
                    prefs.setTraktSyncEnabled(true)
                }
                runCatching { onTokensUpdated?.invoke(access, refresh, expiresAt) }
                TraktPollResult.Success(verifiedUsername = verifiedUser)
            }
        } catch (e: Exception) {
            TraktPollResult.Error("Trakt PKCE sign-in failed: ${e.message ?: "network error"}")
        }
    }

    private fun extractErrorDescription(raw: String): String? = runCatching {
        val obj = JSONObject(raw)
        obj.optString("error_description").takeIf { it.isNotBlank() }
            ?: obj.optString("error").takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        const val DEFAULT_API_BASE = "https://api.trakt.tv"
        const val DEFAULT_AUTH_BASE = "https://trakt.tv"
        const val OOB_REDIRECT_URI = "urn:ietf:wg:oauth:2.0:oob"

        /**
         * Generates an RFC 7636 PKCE code_verifier (64 URL-safe random bytes).
         */
        fun generatePkceVerifier(): String {
            val bytes = ByteArray(48)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        /**
         * Derives the RFC 7636 S256 code_challenge from a PKCE code_verifier.
         */
        fun derivePkceChallenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        fun buildPkceAuthorizeUrl(
            clientId: String,
            redirectUri: String,
            codeChallenge: String,
            state: String = ""
        ): String {
            val enc = { v: String -> URLEncoder.encode(v, "UTF-8") }
            return buildString {
                append("$DEFAULT_AUTH_BASE/oauth/authorize")
                append("?response_type=code")
                append("&client_id=").append(enc(clientId.trim()))
                append("&redirect_uri=").append(enc(redirectUri))
                append("&code_challenge=").append(enc(codeChallenge))
                append("&code_challenge_method=S256")
                if (state.isNotBlank()) {
                    append("&state=").append(enc(state))
                }
            }
        }

        private fun sanitizeSecret(raw: String): String =
            raw.trim().trim('"', '\'')

        private fun isConfiguredSecret(value: String, placeholder: String): Boolean =
            value.isNotBlank() && value != placeholder && !value.startsWith("MY_")
    }
}

internal sealed class TokenVerificationResult {
    data class Verified(val username: String?) : TokenVerificationResult()
    data class Rejected(val httpCode: Int) : TokenVerificationResult()
    data object TransientFailure : TokenVerificationResult()
}
