package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GoogleUserSummary(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null
)

data class GoogleDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val verificationUrlComplete: String,
    val expiresInSec: Int,
    val intervalSec: Int
) {
    /**
     * Generates a high-contrast TV-scannable QR bitmap encoding [verificationUrlComplete]
     * (or [verificationUrl] if blank) using [QrCodeGenerator].
     */
    fun generateQrBitmap(sizePx: Int = 420): Bitmap? {
        val targetUrl = verificationUrlComplete.ifBlank { verificationUrl }
        if (targetUrl.isBlank()) return null
        return QrCodeGenerator.generateQrBitmap(targetUrl, sizePx = sizePx)
    }
}

sealed class GoogleSignInResult {
    data class Success(val user: GoogleUserSummary) : GoogleSignInResult()
    data class FallbackToDeviceQr(
        val reason: String,
        val deviceCode: GoogleDeviceCode? = null,
        val qrBitmap: Bitmap? = null
    ) : GoogleSignInResult()
    data object Cancelled : GoogleSignInResult()
    data class Error(val message: String) : GoogleSignInResult()
}

sealed class GoogleDeviceCodeResult {
    data class Ready(val code: GoogleDeviceCode) : GoogleDeviceCodeResult()
    data class MissingConfig(val message: String) : GoogleDeviceCodeResult()
    data class Error(val message: String) : GoogleDeviceCodeResult()
}

sealed class GoogleDevicePollResult {
    data object Pending : GoogleDevicePollResult()
    data object SlowDown : GoogleDevicePollResult()
    data object Expired : GoogleDevicePollResult()
    data object Denied : GoogleDevicePollResult()
    data class Authorized(val user: GoogleUserSummary) : GoogleDevicePollResult()
    data class Error(val message: String) : GoogleDevicePollResult()
}

/**
 * Android TV & handheld compatible Google Sign-In manager backed by Firebase Authentication.
 *
 * 1. Primary: Jetpack Credential Manager (`GetGoogleIdOption` silent auto-sign-in,
 *    `GetSignInWithGoogleOption` interactive sign-in using `R.string.default_web_client_id`).
 * 2. TV Fallback: Google OAuth 2.0 Device Authorization Flow
 *    (`https://oauth2.googleapis.com/device/code` + `https://oauth2.googleapis.com/token`)
 *    paired with ZXing QR rendering so Android TV boxes like vSeeBox V6 Plus succeed reliably
 *    even if the Play Services account picker dialog is unavailable.
 */
class GoogleAuthManager(
    private val auth: FirebaseAuth = Firebase.auth,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val tvClientIdProvider: () -> String = { BuildConfig.GOOGLE_TV_OAUTH_CLIENT_ID },
    private val tvClientSecretProvider: () -> String = { BuildConfig.GOOGLE_TV_OAUTH_CLIENT_SECRET },
    private val deviceCodeEndpoint: String = GOOGLE_DEVICE_CODE_URL,
    private val tokenEndpoint: String = GOOGLE_TOKEN_URL
) {
    companion object {
        private const val TAG = "GoogleAuthManager"
        const val GOOGLE_DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
        const val GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token"
        private const val TV_OAUTH_SCOPES = "openid email profile"

        fun parseDeviceCodeResponse(rawJson: String): GoogleDeviceCode? {
            return runCatching {
                val obj = JSONObject(rawJson)
                val deviceCode = obj.optString("device_code").trim()
                val userCode = obj.optString("user_code").trim()
                val verificationUrl = obj.optString("verification_url").trim()
                    .ifBlank { obj.optString("verification_uri").trim() }
                    .ifBlank { "https://www.google.com/device" }
                if (deviceCode.isBlank() || userCode.isBlank()) return null
                val completeUrl = obj.optString("verification_uri_complete").trim()
                    .ifBlank { "$verificationUrl?user_code=$userCode" }
                GoogleDeviceCode(
                    deviceCode = deviceCode,
                    userCode = userCode,
                    verificationUrl = verificationUrl,
                    verificationUrlComplete = completeUrl,
                    expiresInSec = obj.optInt("expires_in", 1800).coerceAtLeast(60),
                    intervalSec = obj.optInt("interval", 5).coerceAtLeast(5)
                )
            }.getOrNull()
        }

        fun toUserSummary(user: FirebaseUser): GoogleUserSummary = GoogleUserSummary(
            uid = user.uid,
            displayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "vSeeBox Viewer",
            email = user.email.orEmpty(),
            photoUrl = user.photoUrl?.toString()
        )
    }

    val currentUser: GoogleUserSummary?
        get() = auth.currentUser?.let { toUserSummary(it) }

    fun isDeviceFlowConfigured(): Boolean {
        val id = tvClientIdProvider().trim()
        return id.isNotBlank() && !id.startsWith("MY_") && !id.startsWith("YOUR_")
    }

    /**
     * Silent returning-user sign-in using `GetGoogleIdOption(filterByAuthorizedAccounts = true)`.
     * Never shows an intrusive prompt on TV launch.
     */
    suspend fun trySilentSignIn(activityContext: Context): GoogleUserSummary? {
        auth.currentUser?.let { return toUserSummary(it) }
        val webClientId = runCatching { activityContext.getString(R.string.default_web_client_id).trim() }
            .getOrDefault("")
        if (webClientId.isBlank()) return null

        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setServerClientId(webClientId)
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = CredentialManager.create(activityContext).getCredential(activityContext, request)
            val idToken = extractGoogleIdToken(response.credential) ?: return null
            signInFirebaseWithTokens(idToken = idToken, accessToken = null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Interactive Sign in with Google via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
     * On Android TV boxes where Play Services credential picker is unsupported or returns
     * `NoCredentialException`, returns `GoogleSignInResult.FallbackToDeviceQr` so the UI seamlessly
     * opens the Google TV QR Device Authorization flow.
     */
    suspend fun signInWithCredentialManager(activityContext: Context): GoogleSignInResult {
        val webClientId = runCatching { activityContext.getString(R.string.default_web_client_id).trim() }
            .getOrDefault("")
        if (webClientId.isBlank()) {
            return if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr(
                    "Using TV QR sign-in because Play Services Web Client ID is not configured."
                )
            } else {
                GoogleSignInResult.Error(
                    "Google Sign-In is unavailable on this device. Watchlists, watch progress, and Trakt.tv sync continue working locally."
                )
            }
        }

        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val response = CredentialManager.create(activityContext).getCredential(activityContext, request)
            val idToken = extractGoogleIdToken(response.credential)
                ?: return GoogleSignInResult.Error("Google sign-in returned an unsupported credential.")
            val user = signInFirebaseWithTokens(idToken = idToken, accessToken = null)
            if (user != null) {
                GoogleSignInResult.Success(user)
            } else {
                GoogleSignInResult.Error("Firebase sign-in did not return an authenticated user.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials on TV box: ${e.message}")
            if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr("No Google account picker available on this TV box — scan QR on your phone.")
            } else {
                GoogleSignInResult.Error("No Google account found on this TV box. Sign into a Google account in Android TV Settings, or continue using vSeeTrakr offline with Trakt.tv.")
            }
        } catch (e: GetCredentialUnsupportedException) {
            Log.w(TAG, "CredentialManager unsupported on TV: ${e.message}")
            if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr("Credential Manager unsupported on this TV box — scan QR on your phone.")
            } else {
                GoogleSignInResult.Error("Google account picker is unsupported on this TV box. Continue offline or sync with Trakt.tv.")
            }
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.w(TAG, "CredentialManager provider missing on TV: ${e.message}")
            if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr("Google credential provider unavailable on TV — scan QR on your phone.")
            } else {
                GoogleSignInResult.Error("Google credential provider is unavailable on this TV box. Continue offline or sync with Trakt.tv.")
            }
        } catch (e: GetCredentialException) {
            Log.w(TAG, "CredentialManager failed on TV: ${e.message}")
            if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr("Google account picker unavailable on Android TV — scan QR on your phone.")
            } else {
                GoogleSignInResult.Error("Google account picker is unavailable on this TV box. Your watchlists and watch history stay saved locally and sync with Trakt.tv.")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unexpected CredentialManager error: ${t.message}")
            if (isDeviceFlowConfigured()) {
                GoogleSignInResult.FallbackToDeviceQr("Switching to Android TV QR code sign-in.")
            } else {
                GoogleSignInResult.Error("Google Sign-In could not launch on this TV box. Continue offline or sync with Trakt.tv.")
            }
        }
    }

    /**
     * Unified sign-in entry point for Android TV:
     * 1. Attempts Credential Manager (`GetSignInWithGoogleOption`).
     * 2. Whenever Credential Manager falls back (`FallbackToDeviceQr`), immediately requests a
     *    Google OAuth 2.0 Device Authorization code and generates a ready-to-render TV QR `Bitmap`
     *    via [QrCodeGenerator].
     */
    suspend fun signInWithCredentialManagerOrDeviceQr(
        activityContext: Context,
        qrSizePx: Int = 420
    ): GoogleSignInResult {
        val primary = signInWithCredentialManager(activityContext)
        if (primary !is GoogleSignInResult.FallbackToDeviceQr) return primary
        return when (val codeRes = requestDeviceAuthorizationCode()) {
            is GoogleDeviceCodeResult.Ready -> {
                val bitmap = generateDeviceQrBitmap(codeRes.code, sizePx = qrSizePx)
                GoogleSignInResult.FallbackToDeviceQr(
                    reason = primary.reason,
                    deviceCode = codeRes.code,
                    qrBitmap = bitmap
                )
            }
            is GoogleDeviceCodeResult.MissingConfig -> GoogleSignInResult.Error(codeRes.message)
            is GoogleDeviceCodeResult.Error -> GoogleSignInResult.Error(codeRes.message)
        }
    }

    /**
     * Generates a scannable QR code [Bitmap] for a Google OAuth Device Flow code.
     */
    fun generateDeviceQrBitmap(code: GoogleDeviceCode, sizePx: Int = 420): Bitmap? =
        code.generateQrBitmap(sizePx = sizePx)

    /**
     * Requests a Google OAuth 2.0 Device Authorization code for TV / limited-input devices.
     */
    suspend fun requestDeviceAuthorizationCode(): GoogleDeviceCodeResult = withContext(Dispatchers.IO) {
        val clientId = tvClientIdProvider().trim()
        if (!isDeviceFlowConfigured()) {
            return@withContext GoogleDeviceCodeResult.MissingConfig(
                "Add GOOGLE_TV_OAUTH_CLIENT_ID and GOOGLE_TV_OAUTH_CLIENT_SECRET in the AI Studio Secrets panel (from a Google Cloud 'TVs and Limited Input devices' OAuth client) to enable QR Sign-In."
            )
        }

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("scope", TV_OAUTH_SCOPES)
            .build()
        val req = Request.Builder()
            .url(deviceCodeEndpoint)
            .post(form)
            .header("Accept", "application/json")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errDesc = runCatching { JSONObject(body).optString("error_description") }.getOrDefault("")
                    return@withContext GoogleDeviceCodeResult.Error(
                        errDesc.ifBlank { "Google TV device code request failed (HTTP ${resp.code})." }
                    )
                }
                val parsed = parseDeviceCodeResponse(body)
                    ?: return@withContext GoogleDeviceCodeResult.Error("Malformed response from Google device endpoint.")
                GoogleDeviceCodeResult.Ready(parsed)
            }
        }.getOrElse { e ->
            GoogleDeviceCodeResult.Error("Could not reach Google OAuth: ${e.message ?: "network error"}")
        }
    }

    /**
     * Polls `https://oauth2.googleapis.com/token` once for the active TV device code and exchanges
     * the resulting Google `id_token` / `access_token` with `FirebaseAuth.signInWithCredential`.
     */
    suspend fun pollDeviceAuthorization(deviceCode: String): GoogleDevicePollResult = withContext(Dispatchers.IO) {
        val clientId = tvClientIdProvider().trim()
        val clientSecret = tvClientSecretProvider().trim()
        if (!isDeviceFlowConfigured() || deviceCode.isBlank()) {
            return@withContext GoogleDevicePollResult.Error("Google TV OAuth client is not configured.")
        }

        val formBuilder = FormBody.Builder()
            .add("client_id", clientId)
            .add("device_code", deviceCode)
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
        if (clientSecret.isNotBlank() && !clientSecret.startsWith("MY_") && !clientSecret.startsWith("YOUR_")) {
            formBuilder.add("client_secret", clientSecret)
        }

        val req = Request.Builder()
            .url(tokenEndpoint)
            .post(formBuilder.build())
            .header("Accept", "application/json")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
                if (resp.isSuccessful) {
                    val idToken = json.optString("id_token").takeIf { it.isNotBlank() }
                    val accessToken = json.optString("access_token").takeIf { it.isNotBlank() }
                    if (idToken == null && accessToken == null) {
                        return@withContext GoogleDevicePollResult.Error("Google token response contained no ID or access token.")
                    }
                    val user = signInFirebaseWithTokens(idToken = idToken, accessToken = accessToken)
                    if (user != null) {
                        GoogleDevicePollResult.Authorized(user)
                    } else {
                        GoogleDevicePollResult.Error("Firebase rejected the Google TV token. Verify the TV OAuth Client ID is listed in Firebase Auth Google provider.")
                    }
                } else {
                    when (json.optString("error").lowercase()) {
                        "authorization_pending" -> GoogleDevicePollResult.Pending
                        "slow_down" -> GoogleDevicePollResult.SlowDown
                        "expired_token" -> GoogleDevicePollResult.Expired
                        "access_denied" -> GoogleDevicePollResult.Denied
                        else -> GoogleDevicePollResult.Error(
                            json.optString("error_description")
                                .ifBlank { "Google TV auth error (${resp.code})" }
                        )
                    }
                }
            }
        }.getOrElse { e ->
            GoogleDevicePollResult.Error("Polling failed: ${e.message ?: "network error"}")
        }
    }

    /**
     * Signs out cleanly from Credential Manager & FirebaseAuth under `NonCancellable` so
     * cancelling a UI scope never leaves half-signed-out state.
     * Callers MUST cancel active Firestore snapshot listeners BEFORE invoking signOut.
     */
    suspend fun signOut(context: Context) = withContext(NonCancellable) {
        runCatching {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
        runCatching {
            auth.signOut()
        }
    }

    private fun extractGoogleIdToken(credential: androidx.credentials.Credential): String? {
        return if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            runCatching { GoogleIdTokenCredential.createFrom(credential.data).idToken }.getOrNull()
        } else {
            null
        }
    }

    private suspend fun signInFirebaseWithTokens(
        idToken: String?,
        accessToken: String?
    ): GoogleUserSummary? {
        return runCatching {
            val firebaseCred = GoogleAuthProvider.getCredential(idToken, accessToken)
            val result = auth.signInWithCredential(firebaseCred).awaitResult()
            result?.user?.let { toUserSummary(it) }
        }.onFailure {
            Log.w(TAG, "Firebase Google credential sign-in failed: ${it.message}")
        }.getOrNull()
    }
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitResult(): T? =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res) {}
        }.addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWith(Result.failure(exc))
        }.addOnCanceledListener {
            cont.cancel()
        }
    }
