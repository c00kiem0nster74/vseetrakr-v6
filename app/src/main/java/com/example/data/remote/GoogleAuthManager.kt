package com.example.data.remote

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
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
import com.example.diagnostics.DebugLogBuffer
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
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
    data class FallbackToAlternativeAuth(
        val reason: String,
        val isPlayServicesLimited: Boolean = false,
        val deviceFlowConfigured: Boolean = false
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
 * 2. TV Fallback A: Firebase Google Web OAuth (`OAuthProvider("google.com")` with optional manual
 *    `login_hint` email entry) so vSeeBox / limited Play Services devices can sign in without a
 *    system Google account already provisioned on the box.
 * 3. TV Fallback B: Google OAuth 2.0 Device Authorization Flow (QR code) when TV OAuth client
 *    credentials are configured, plus direct Android TV "Add Google Account" settings launch.
 */
class GoogleAuthManager(
    private val auth: FirebaseAuth? = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val tvClientIdProvider: () -> String = { BuildConfig.GOOGLE_TV_OAUTH_CLIENT_ID },
    private val tvClientSecretProvider: () -> String = { BuildConfig.GOOGLE_TV_OAUTH_CLIENT_SECRET },
    private val deviceCodeEndpoint: String = GOOGLE_DEVICE_CODE_URL,
    private val tokenEndpoint: String = GOOGLE_TOKEN_URL,
    private val credentialFetcher: suspend (Activity, GetCredentialRequest) -> androidx.credentials.GetCredentialResponse =
        { activity, request -> CredentialManager.create(activity).getCredential(activity, request) },
    private val webClientIdProvider: (Context) -> String? =
        { ctx -> com.example.auth.resolveDefaultWebClientId(ctx) }
) {
    companion object {
        private const val TAG = "GoogleAuthManager"
        private const val DEBUG_TAG = "AUTH_DEBUG"
        const val GOOGLE_DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
        const val GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token"
        private const val TV_OAUTH_SCOPES = "openid email profile"
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        private fun logAuth(message: String) {
            DebugLogBuffer.add(DEBUG_TAG, message)
        }

        fun isValidEmailFormat(raw: String?): Boolean {
            val trimmed = raw?.trim().orEmpty()
            return trimmed.isNotEmpty() && trimmed.length <= 254 && EMAIL_REGEX.matches(trimmed)
        }

        /**
         * Safely checks whether Google Play Services is missing, disabled, outdated, or limited
         * on this Android TV box without throwing on stripped ROMs.
         */
        fun isPlayServicesLimited(context: Context): Boolean = runCatching {
            val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
            status != ConnectionResult.SUCCESS
        }.getOrDefault(true)

        /**
         * Builds ordered Android TV settings intents to let the user add a Google account on the box.
         */
        fun buildAddGoogleAccountIntents(): List<Intent> = listOf(
            Intent(Settings.ACTION_ADD_ACCOUNT).apply {
                putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_ADD_ACCOUNT).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_SYNC_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )

        fun openAddGoogleAccountSettings(context: Context): Boolean =
            buildAddGoogleAccountIntents().any { intent ->
                runCatching { context.startActivity(intent) }.isSuccess
            }

        private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
            is Activity -> this
            is ContextWrapper -> baseContext.findActivityOrNull()
            else -> null
        }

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
        get() = runCatching { auth?.currentUser?.let { toUserSummary(it) } }.getOrNull()

    fun isDeviceFlowConfigured(): Boolean {
        val id = tvClientIdProvider().trim()
        return id.isNotBlank() && !id.startsWith("MY_") && !id.startsWith("YOUR_")
    }

    /**
     * Checks if a previous Firebase browser OAuth sign-in finished while the Activity was recreated.
     */
    suspend fun checkPendingWebAuthResult(): GoogleUserSummary? {
        val firebaseAuth = auth ?: return null
        runCatching { firebaseAuth.currentUser }.getOrNull()?.let { return toUserSummary(it) }
        return try {
            val pending = firebaseAuth.pendingAuthResult?.awaitResult()
            val user = pending?.user ?: firebaseAuth.currentUser
            user?.let { toUserSummary(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Pending Firebase web auth result check failed: ${t.message}")
            null
        }
    }

    /**
     * Silent returning-user sign-in using `GetGoogleIdOption(filterByAuthorizedAccounts = true)`.
     * Never shows an intrusive prompt on TV launch.
     */
    suspend fun trySilentSignIn(activityContext: Context): GoogleUserSummary? {
        checkPendingWebAuthResult()?.let { return it }
        val webClientId = com.example.auth.resolveDefaultWebClientId(activityContext).orEmpty()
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
     * Always attempts the on-device Jetpack Credential Manager flow FIRST even when Play Services
     * reports a non-fatal status warning. Only falls back to `GoogleDeviceQrDialog` / browser OAuth
     * when Credential Manager explicitly throws [NoCredentialException],
     * [GetCredentialUnsupportedException], or [GetCredentialProviderConfigurationException].
     */
    suspend fun signInWithCredentialManager(activityContext: Context): GoogleSignInResult {
        logAuth("Starting Credential Manager Google Sign-In")
        checkPendingWebAuthResult()?.let {
            logAuth("Resumed pending Firebase web auth session for ${it.email.ifBlank { it.uid }}")
            return GoogleSignInResult.Success(it)
        }

        val playLimited = isPlayServicesLimited(activityContext)
        val webClientId = webClientIdProvider(activityContext).orEmpty()
        logAuth("PlayServicesLimited=$playLimited, webClientIdPresent=${webClientId.isNotBlank()}, deviceFlowConfigured=${isDeviceFlowConfigured()}")
        if (webClientId.isBlank()) {
            logAuth("Error: default_web_client_id is blank/missing in build resources")
            return GoogleSignInResult.Error(
                "Google Sign-In client ID is missing in this build. Use Manual / Browser Sign-In or TV QR Sign-In instead."
            )
        }

        val activity = activityContext.findActivityOrNull()
        if (activity == null) {
            logAuth("Error: could not resolve host Activity from Context for Credential Manager")
            return GoogleSignInResult.Error(
                "System account picker could not attach to this window. Please retry or select Manual / Browser Sign-In."
            )
        }

        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            logAuth("Requesting GetSignInWithGoogleOption via Jetpack CredentialManager…")
            val response = credentialFetcher(activity, request)
            val idToken = extractGoogleIdToken(response.credential)
            if (idToken == null) {
                logAuth("Error: CredentialManager returned unsupported credential type=${response.credential.type}")
                return GoogleSignInResult.Error(
                    "Google account picker returned an unsupported credential. Please retry or use Manual / Browser Sign-In."
                )
            }
            logAuth("Received Google ID token; exchanging with FirebaseAuth…")
            val user = signInFirebaseWithTokens(idToken = idToken, accessToken = null)
            if (user != null) {
                logAuth("Sign-In succeeded via CredentialManager (${user.email.ifBlank { user.uid }})")
                GoogleSignInResult.Success(user)
            } else {
                logAuth("Error: FirebaseAuth rejected or failed to verify Google ID token")
                GoogleSignInResult.Error(
                    "Firebase could not verify the Google account token. Please retry or use Manual / Browser Sign-In."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialCancellationException) {
            logAuth("CredentialManager sign-in cancelled by user")
            GoogleSignInResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials on TV box: ${e.message}")
            logAuth("Fallback (NoCredentialException): ${e.errorMessage ?: e.message ?: "no Google account on device"}")
            buildFallbackResult(
                reason = "No Google account found on this box. Enter your Google email to sign in via browser, or add an account in TV Settings.",
                isPlayServicesLimited = playLimited
            )
        } catch (e: GetCredentialUnsupportedException) {
            Log.w(TAG, "CredentialManager unsupported on TV: ${e.message}")
            logAuth("Fallback (GetCredentialUnsupportedException): ${e.errorMessage ?: e.message ?: "unsupported on device"}")
            buildFallbackResult(
                reason = "Google Play Services account picker is limited on this box. Use Google Browser sign-in below.",
                isPlayServicesLimited = true
            )
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.w(TAG, "CredentialManager provider missing on TV: ${e.message}")
            logAuth("Fallback (ProviderConfigurationException): ${e.errorMessage ?: e.message ?: "provider missing"}")
            buildFallbackResult(
                reason = "Google credential provider is unavailable on this box. Use Google Browser sign-in below.",
                isPlayServicesLimited = true
            )
        } catch (e: GetCredentialException) {
            Log.w(TAG, "CredentialManager failed on TV: ${e.message}")
            val detail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.message ?: e.type
            logAuth("Error (GetCredentialException/${e.type}): $detail")
            GoogleSignInResult.Error(
                e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                    ?: "Google account picker could not complete. Retry or select Manual / Browser Sign-In."
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unexpected CredentialManager error: ${t.message}")
            logAuth("Error (${t.javaClass.simpleName}): ${t.localizedMessage ?: "unexpected failure"}")
            GoogleSignInResult.Error(
                t.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Google Sign-In encountered an error. Retry or select Manual / Browser Sign-In."
            )
        }
    }

    /**
     * Alternative Google/Firebase sign-in flow using Firebase's hosted Google OAuth provider
     * (`OAuthProvider("google.com")`) with optional manual `login_hint` email entry.
     * Works on Android TV boxes with zero Google accounts installed and limited Play Services.
     */
    suspend fun signInWithWebOAuth(
        activityContext: Context,
        emailHint: String? = null
    ): GoogleSignInResult {
        logAuth("Starting Firebase Web OAuth Google Sign-In (emailHintProvided=${!emailHint.isNullOrBlank()})")
        checkPendingWebAuthResult()?.let {
            logAuth("Resumed pending Web OAuth session (${it.email.ifBlank { it.uid }})")
            return GoogleSignInResult.Success(it)
        }

        val cleanEmail = emailHint?.trim().orEmpty()
        if (cleanEmail.isNotEmpty() && !isValidEmailFormat(cleanEmail)) {
            logAuth("Validation error: invalid email hint format")
            return GoogleSignInResult.Error("Please enter a valid Google email address (e.g. name@gmail.com) or leave it blank.")
        }

        val activity = activityContext.findActivityOrNull()
        if (activity == null) {
            logAuth("Error: could not resolve host Activity for Web OAuth")
            return GoogleSignInResult.Error("Unable to open browser sign-in from this screen. Please reopen Settings and try again.")
        }

        val providerBuilder = OAuthProvider.newBuilder("google.com")
            .addCustomParameter("prompt", "select_account")
        if (cleanEmail.isNotEmpty()) {
            providerBuilder.addCustomParameter("login_hint", cleanEmail)
        }

        val firebaseAuth = auth
        if (firebaseAuth == null) {
            logAuth("Error: FirebaseAuth instance unavailable in build")
            return GoogleSignInResult.Error("Cloud sync is not configured in this build. Local Room storage remains active.")
        }

        return try {
            val result = firebaseAuth.startActivityForSignInWithProvider(activity, providerBuilder.build()).awaitResult()
            val user = result?.user ?: firebaseAuth.currentUser
            if (user != null) {
                val summary = toUserSummary(user)
                logAuth("Web OAuth sign-in succeeded (${summary.email.ifBlank { summary.uid }})")
                GoogleSignInResult.Success(summary)
            } else {
                logAuth("Error: Web OAuth returned without an active FirebaseUser")
                GoogleSignInResult.Error("Google browser sign-in finished without an active session. Please retry.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ActivityNotFoundException) {
            logAuth("Error (ActivityNotFoundException): no browser found on TV box")
            GoogleSignInResult.Error(
                "No web browser was found on this TV box. Install a TV browser or select 'Add Google Account in TV Settings' below."
            )
        } catch (t: Throwable) {
            val raw = t.localizedMessage.orEmpty()
            Log.w(TAG, "Google Web OAuth fallback failed: $raw", t)
            if (raw.contains("canceled", ignoreCase = true) || raw.contains("cancelled", ignoreCase = true)) {
                logAuth("Web OAuth cancelled by user")
                GoogleSignInResult.Cancelled
            } else {
                logAuth("Error (Web OAuth ${t.javaClass.simpleName}): ${raw.ifBlank { "unknown error" }}")
                GoogleSignInResult.Error(
                    raw.ifBlank {
                        "Browser sign-in could not complete. Verify internet connectivity and a TV browser, or add a Google account in TV Settings."
                    }
                )
            }
        }
    }

    private fun buildFallbackResult(
        reason: String,
        isPlayServicesLimited: Boolean
    ): GoogleSignInResult = if (isDeviceFlowConfigured()) {
        GoogleSignInResult.FallbackToDeviceQr(reason = reason)
    } else {
        GoogleSignInResult.FallbackToAlternativeAuth(
            reason = reason,
            isPlayServicesLimited = isPlayServicesLimited,
            deviceFlowConfigured = false
        )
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
     * Note: Signing out of Google/Firebase NEVER clears independent Trakt OAuth tokens.
     */
    suspend fun signOut(context: Context) = withContext(NonCancellable) {
        runCatching {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
        runCatching {
            auth?.signOut()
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
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            logAuth("Error: FirebaseAuth is null during token exchange")
            return null
        }
        return runCatching {
            val firebaseCred = GoogleAuthProvider.getCredential(idToken, accessToken)
            val result = firebaseAuth.signInWithCredential(firebaseCred).awaitResult()
            result?.user?.let { toUserSummary(it) }
        }.onSuccess { user ->
            if (user != null) {
                logAuth("FirebaseAuth signInWithCredential succeeded (uid=${user.uid.take(8)}…)")
            } else {
                logAuth("Error: FirebaseAuth signInWithCredential returned null user")
            }
        }.onFailure {
            Log.w(TAG, "Firebase Google credential sign-in failed: ${it.message}")
            logAuth("Error: FirebaseAuth token exchange failed (${it.javaClass.simpleName}): ${it.message ?: "unknown"}")
        }.getOrNull()
    }
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitResult(): T? =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res) { _, _, _ -> }
        }.addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWith(Result.failure(exc))
        }.addOnCanceledListener {
            cont.cancel()
        }
    }
