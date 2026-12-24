package com.example

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.test.core.app.ApplicationProvider
import com.example.auth.attemptAutoSignIn
import com.example.auth.launchGoogleWebOAuth
import com.example.auth.onGoogleSignInClicked
import com.example.auth.resolveDefaultWebClientId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthConfigAndTimestampFixRobolectricTest {

    @Test
    fun defaultWebClientIdIsNotHardcodedPlaceholderWhenGoogleServicesAbsent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNull(resolveDefaultWebClientId(context))
    }

    @Test
    fun googleAuthHelpersDoNotCrashWhenFirebaseIsUninitialized() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val credentialManager = CredentialManager.create(context)

        var unauthCalled = false
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {},
            onUnauthenticated = { unauthCalled = true },
            scope = scope
        )
        assertTrue(unauthCalled)

        var signInError: String? = null
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {},
            onAuthError = { signInError = it },
            scope = scope
        )
        assertNotNull(signInError)

        var webOAuthError: String? = null
        launchGoogleWebOAuth(
            context = context,
            onAuthSuccess = {},
            onAuthError = { webOAuthError = it },
            scope = scope
        )
        assertNotNull(webOAuthError)
    }

    @Test
    fun startupCrashStoreFormatsIsoTimestampInUtcRegardlessOfLocalTimezone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            // 2026-12-23T18:00:00Z == 1798048800000L
            val entry = StartupCrashStore.recordException(
                context = context,
                threadName = "main",
                throwable = IllegalStateException("test error"),
                fatal = false,
                nowMs = 1_798_048_800_000L
            )
            assertEquals("2026-12-23T18:00:00Z", entry.timestampIso)
        } finally {
            TimeZone.setDefault(originalTz)
            StartupCrashStore.clearAllCrashes(context)
        }
    }
}
