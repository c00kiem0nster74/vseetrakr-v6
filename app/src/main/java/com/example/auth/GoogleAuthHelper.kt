package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

data class AppSigningDiagnostics(
    val packageName: String,
    val buildType: String,
    val firebaseProjectId: String,
    val sha1: String?,
    val sha256: String?
)

internal fun formatCertificateDigest(bytes: ByteArray, algorithm: String): String {
    val digest = MessageDigest.getInstance(algorithm).digest(bytes)
    return digest.joinToString(":") { byte -> "%02X".format(byte) }
}

@Suppress("DEPRECATION")
fun readAppSigningDiagnostics(context: Context): AppSigningDiagnostics {
    val pkg = context.packageName
    val projectId = try {
        FirebaseApp.getInstance().options.projectId.orEmpty()
    } catch (_: Exception) {
        ""
    }
    var sha1: String? = null
    var sha256: String? = null
    try {
        val pm = context.packageManager
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val signatures = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            signatures?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes != null) {
            sha1 = formatCertificateDigest(certBytes, "SHA-1")
            sha256 = formatCertificateDigest(certBytes, "SHA-256")
        }
    } catch (e: Exception) {
        Log.w("Auth", "Unable to inspect APK signing certificate: ${e.message}")
    }
    return AppSigningDiagnostics(
        packageName = pkg,
        buildType = if (BuildConfig.DEBUG) "Debug" else "Release",
        firebaseProjectId = projectId,
        sha1 = sha1,
        sha256 = sha256
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun resolveDefaultWebClientId(context: Context): String? {
    val direct = runCatching { context.getString(R.string.default_web_client_id).trim() }.getOrDefault("")
    val raw = if (direct.isNotBlank()) {
        direct
    } else {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) return null
        runCatching { context.getString(resId).trim() }.getOrDefault("")
    }
    if (raw.isBlank() ||
        raw.startsWith("placeholder", ignoreCase = true) ||
        raw.startsWith("MY_", ignoreCase = true) ||
        raw.startsWith("YOUR_", ignoreCase = true)
    ) {
        return null
    }
    return raw
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val firebaseAuth = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(context)
    if (firebaseAuth == null) {
        onUnauthenticated()
        return
    }
    if (firebaseAuth.currentUser != null) {
        onAuthSuccess()
        return
    }
    scope.launch {
        try {
            val pending = firebaseAuth.pendingAuthResult?.await()
            if (pending?.user != null || firebaseAuth.currentUser != null) {
                onAuthSuccess()
                return@launch
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Pending auth check did not complete: ${e.message}")
        }

        val clientId = resolveDefaultWebClientId(context)
        if (clientId == null) {
            onUnauthenticated()
            return@launch
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        try {
            val credentialContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(credentialContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val firebaseAuth = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(context)
    if (firebaseAuth == null) {
        onAuthError("Firebase Authentication is not configured in this build (missing google-services.json).")
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    scope.launch {
        try {
            val activityContext = context.findActivity()
                ?: throw IllegalStateException("Google Sign-In requires an Activity context")
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            if (firebaseAuth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w("Auth", "NoCredentialException on device; falling back to Google Web OAuth", e)
            launchGoogleWebOAuth(context, onAuthSuccess, onAuthError, scope)
        } catch (e: GetCredentialUnsupportedException) {
            Log.w("Auth", "Credential Manager unsupported on device; falling back to Google Web OAuth", e)
            launchGoogleWebOAuth(context, onAuthSuccess, onAuthError, scope)
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.w("Auth", "Credential provider unavailable; falling back to Google Web OAuth", e)
            launchGoogleWebOAuth(context, onAuthSuccess, onAuthError, scope)
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In via Credential Manager failed: ${e.message}", e)
            com.example.diagnostics.ErrorLogStore.recordError(
                category = "GOOGLE_AUTH",
                message = "Credential Manager Google Sign-In failed",
                context = "GoogleAuthHelper.onGoogleSignInClicked",
                throwable = e
            )
            // On Android TV / sideloaded builds, Credential Manager may reject with developer/API errors;
            // automatically try Firebase Web OAuth for Google before giving up.
            val msg = e.localizedMessage.orEmpty()
            if (msg.contains("28444") ||
                msg.contains("28436") ||
                msg.contains("10:") ||
                msg.contains("16:") ||
                msg.contains("DEVELOPER_ERROR", true) ||
                msg.contains("Cannot find a matching credential", true)
            ) {
                launchGoogleWebOAuth(context, onAuthSuccess, onAuthError, scope)
            } else {
                onAuthError(
                    msg.ifBlank { "Sign-in failed." } +
                        " If you are on a TV box, try 'Sign in via TV Browser (Google)' below."
                )
            }
        }
    }
}

fun launchGoogleWebOAuth(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    emailHint: String? = null
) {
    val cleanEmail = emailHint?.trim().orEmpty()
    if (cleanEmail.isNotEmpty() && !com.example.data.remote.GoogleAuthManager.isValidEmailFormat(cleanEmail)) {
        onAuthError("Please enter a valid Google email address (e.g. name@gmail.com) or leave it blank.")
        return
    }
    val firebaseAuth = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(context)
    if (firebaseAuth == null) {
        onAuthError("Firebase Authentication is not configured in this build (missing google-services.json).")
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to locate Activity to open Google browser sign-in.")
        return
    }
    val providerBuilder = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
    if (cleanEmail.isNotEmpty()) {
        providerBuilder.addCustomParameter("login_hint", cleanEmail)
    }
    val provider = providerBuilder.build()

    scope.launch {
        try {
            val pending = runCatching { firebaseAuth.pendingAuthResult?.await() }.getOrNull()
            if (pending?.user != null || firebaseAuth.currentUser != null) {
                onAuthSuccess()
                return@launch
            }
            val result = firebaseAuth
                .startActivityForSignInWithProvider(activity, provider)
                .await()
            if (result.user != null || firebaseAuth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthError("Google browser sign-in finished without an active session.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: android.content.ActivityNotFoundException) {
            onAuthError(
                "No web browser was found on this TV box. Install a TV browser or open 'Add Google Account in TV Settings' below."
            )
        } catch (e: Exception) {
            Log.e("Auth", "Google Web OAuth failed", e)
            com.example.diagnostics.ErrorLogStore.recordError(
                category = "GOOGLE_AUTH",
                message = "Google Web OAuth failed",
                context = "GoogleAuthHelper.launchGoogleWebOAuth",
                throwable = e
            )
            onAuthError(
                e.localizedMessage
                    ?: "Browser sign-in failed. Verify a web browser is available on this TV and internet is connected."
            )
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth()?.signOut() }
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = {
                    isLoading = false
                    onAuthError("Google sign-in didn't complete. If it returned after entering your info on TV, use 'Sign in via TV Browser (Google)' below.")
                }
            )
        },
        enabled = !isLoading,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .testTag("google_sign_in_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Login,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.sign_in_google),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
fun TvBrowserGoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    modifier: Modifier = Modifier,
    emailHint: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = {
            isLoading = true
            launchGoogleWebOAuth(
                context = context,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                emailHint = emailHint
            )
        },
        enabled = !isLoading,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("tv_browser_sign_in_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.OpenInBrowser,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.sign_in_tv_browser),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}
