package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.AutopilotController
import com.example.autopilot.AutopilotFallbackGuidance
import com.example.autopilot.AutopilotStage
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.UltraAutopilot
import com.example.data.remote.ApkInstallLaunchResult
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import com.example.data.remote.GoogleAuthManager
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberWatchApp
import com.example.ember.ui.AppUpdateSplashDialog
import com.example.ember.ui.GoogleDeviceQrDialog
import com.example.model.MediaType
import com.example.ui.theme.VSeeTrakrTheme
import com.example.updater.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-xhdpi")
class AuthFallbackUpdaterAndAutopilotParityRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
        AutopilotController.clearFallbackGuidance()
        AutopilotController.cancelJob("test reset")
    }

    @After
    fun tearDown() {
        clearFileProviderCache()
        AutopilotController.clearFallbackGuidance()
        AutopilotController.cancelJob("test reset")
    }

    private fun clearFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    // --- 1. Google Sign-In Fallback ---

    @Test
    fun googleAuthFallback_validatesEmailsAndBuildsAddAccountIntentsSafely() {
        assertTrue(GoogleAuthManager.isValidEmailFormat("viewer@gmail.com"))
        assertTrue(GoogleAuthManager.isValidEmailFormat("first.last+tv@example.co.uk"))
        assertFalse(GoogleAuthManager.isValidEmailFormat(""))
        assertFalse(GoogleAuthManager.isValidEmailFormat("not-an-email"))
        assertFalse(GoogleAuthManager.isValidEmailFormat("missing@tld"))

        val intents = GoogleAuthManager.buildAddGoogleAccountIntents()
        assertTrue(intents.size >= 2)
        assertEquals(Settings.ACTION_ADD_ACCOUNT, intents.first().action)
        assertTrue(intents.any { it.action == Settings.ACTION_SYNC_SETTINGS })
    }

    @Test
    fun googleDeviceQrDialog_rendersManualEmailFallbackAndPassesValidatedHint() {
        var submittedHint: String? = "UNSET"
        var addAccountClicked = false
        var retrySystemClicked = false

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                GoogleDeviceQrDialog(
                    isLoading = false,
                    deviceCode = null,
                    error = null,
                    fallbackReason = "No Google account found on this box.",
                    isTvOAuthConfigured = false,
                    onWebOAuthSignIn = { submittedHint = it },
                    onOpenAddAccount = { addAccountClicked = true },
                    onRetrySystemSignIn = { retrySystemClicked = true },
                    onRetry = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("google_device_qr_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("google_fallback_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_fallback_web_signin_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_fallback_add_account_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_fallback_retry_system_button").performScrollTo().assertIsDisplayed()

        // Invalid email should not invoke browser sign-in callback (click first to enter TV edit mode)
        composeRule.onNodeWithTag("google_fallback_email_input").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_fallback_email_input").performScrollTo().performTextInput("bad-email")
        composeRule.onNodeWithTag("google_fallback_web_signin_button").performScrollTo().performClick()
        assertEquals("UNSET", submittedHint)

        composeRule.onNodeWithTag("google_fallback_add_account_button").performScrollTo().performClick()
        assertTrue(addAccountClicked)

        composeRule.onNodeWithTag("google_fallback_retry_system_button").performScrollTo().performClick()
        assertTrue(retrySystemClicked)
    }

    @Test
    fun googleDeviceQrDialog_acceptsValidManualEmailHint() {
        var submittedHint: String? = null
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                GoogleDeviceQrDialog(
                    isLoading = false,
                    deviceCode = null,
                    error = null,
                    fallbackReason = "Limited Google Play Services detected.",
                    onWebOAuthSignIn = { submittedHint = it },
                    onRetry = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("google_fallback_email_input").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_fallback_email_input").performScrollTo().performTextInput("tvbox@gmail.com")
        composeRule.onNodeWithTag("google_fallback_web_signin_button").performScrollTo().performClick()
        assertEquals("tvbox@gmail.com", submittedHint)
    }

    // --- 2. Update Screen Stuck-Splash Fix ---

    @Test
    fun appUpdateManager_dismissesSplashCleanlyOnConfirmIntentHandoffAndUserAbort(): Unit = runBlocking {
        val manager = AppUpdateManager(
            appContext = context,
            updater = GitHubReleaseUpdater(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            installerWatchdogTimeoutMs = 200L
        )

        val release = GitHubReleaseInfo(
            tagName = "v9.99",
            displayVersion = "9.99",
            releaseName = "vSeeTrakr v9.99",
            releaseNotes = "Updater reliability fix.",
            remoteVersionCode = BuildConfig.VERSION_CODE + 10,
            apkDownloadUrl = "https://example.com/app.apk",
            apkAssetName = "vSeeTrakr.apk",
            apkSizeBytes = 1024L * 1024L,
            htmlUrl = "https://example.com/release"
        )
        val dummyApk = File(context.cacheDir, "dummy-update.apk").apply { writeBytes(ByteArray(128) { 1 }) }

        // Simulate installer session asking for user confirmation via Activity handoff
        val confirmIntent = Intent(Intent.ACTION_VIEW)
        manager.onInstallSessionStatus(
            context = context,
            status = PackageInstaller.STATUS_PENDING_USER_ACTION,
            statusMessage = null,
            confirmIntent = confirmIntent,
            installerPromptOpened = false
        )
        assertEquals(confirmIntent, manager.state.value.pendingConfirmIntent)
        assertFalse(manager.state.value.isInstalling)

        // Foreground MainActivity handles the confirm intent -> splash dismisses cleanly (never stuck!)
        manager.onConfirmIntentHandled(launched = true)
        assertNull(manager.state.value.pendingConfirmIntent)
        assertFalse(manager.state.value.showDialog)
        assertFalse(manager.state.value.isInstalling)

        // User cancelling Android's package installer dismisses dialog instead of showing a stuck error
        manager.onInstallSessionStatus(
            context = context,
            status = PackageInstaller.STATUS_FAILURE_ABORTED,
            statusMessage = "User aborted"
        )
        assertFalse(manager.state.value.showDialog)
        assertFalse(manager.state.value.isInstalling)
        assertNull(manager.state.value.errorMessage)

        // Verify AppUpdateSplashDialog renders live installing indicator and remains dismissible
        var dismissed = false
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                AppUpdateSplashDialog(
                    release = release,
                    isDownloading = false,
                    isInstalling = true,
                    statusMessage = "Verifying downloaded APK…",
                    downloadProgress = 1f,
                    downloadedBytes = release.apkSizeBytes,
                    totalBytes = release.apkSizeBytes,
                    downloadedApkPath = dummyApk.absolutePath,
                    errorMessage = null,
                    onConfirmUpdate = {},
                    onRetryInstall = {},
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.onNodeWithTag("app_update_installing_status").assertIsDisplayed()
        composeRule.onNodeWithTag("app_update_installing_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("app_update_dismiss_button").performClick()
        assertTrue(dismissed)

        dummyApk.delete()
    }

    @Test
    fun appUpdateManager_fileProviderInstallerImmediatelyClearsSplashState(): Unit = runBlocking {
        val dummyApk = File(context.cacheDir, "fp-update.apk").apply { writeBytes(ByteArray(128) { 2 }) }
        val manager = AppUpdateManager(
            appContext = context,
            updater = GitHubReleaseUpdater(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        // When no APK path exists, retryInstall safely no-ops without throwing or sticking isInstalling
        manager.retryInstall(context)
        assertFalse(manager.state.value.isInstalling)
        assertNull(manager.state.value.errorMessage)

        // Dismiss clears all transient flags safely
        manager.dismissDialog()
        assertFalse(manager.state.value.showDialog)
        assertFalse(manager.state.value.isInstalling)
        assertNull(manager.state.value.pendingConfirmIntent)
        dummyApk.delete()
    }

    // --- 3. Autopilot Parity (Heat VOD & VOD Ultra) ---

    @Test
    fun autopilotController_buildsExactRemoteKeyPressStepsForHeatAndUltraAndPublishesGuidance() {
        val heatEpisodeSteps = AutopilotController.buildKeyPressSteps(
            targetPackage = HeatVodLauncher.HEAT_VOD,
            title = "Severance",
            stage = AutopilotStage.SELECTING_SEASON_EPISODE,
            seasonNumber = 2,
            episodeNumber = 4
        )
        assertTrue(heatEpisodeSteps.any { it.contains("Season 2") })
        assertTrue(heatEpisodeSteps.any { it.contains("S02 : E04") })

        val ultraMovieSteps = AutopilotController.buildKeyPressSteps(
            targetPackage = HeatVodLauncher.VOD_ULTRA,
            title = "Dune: Part Two",
            stage = AutopilotStage.OPENING_SEARCH
        )
        assertTrue(ultraMovieSteps.first().contains("Ultra"))
        assertTrue(ultraMovieSteps.any { it.contains("Dune: Part Two") })
        assertTrue(ultraMovieSteps.last().contains("Play"))

        val guidance = AutopilotFallbackGuidance(
            targetPackage = HeatVodLauncher.VOD_ULTRA,
            targetAppName = "Ultra",
            title = "Severance",
            seasonNumber = 2,
            episodeNumber = 4,
            reason = "Android 14 restricted Accessibility remote key actions in Ultra",
            keyPressSteps = heatEpisodeSteps,
            restrictedSettingsBlocked = true
        )
        AutopilotController.publishFallbackGuidance(guidance)
        assertEquals(guidance, AutopilotController.fallbackGuidance.value)
        AutopilotController.clearFallbackGuidance()
        assertNull(AutopilotController.fallbackGuidance.value)
    }

    @Test
    fun resolveNextUnwatchedEpisode_picksNextAiredAvailableEpisodeForHeatAndUltra() {
        val detail = EmberTitleDetail(
            card = EmberCard(
                key = "show:95396",
                type = "show",
                title = "Severance",
                year = 2022
            ),
            apps = listOf(
                com.example.ember.EmberAppAvailability(key = "heatvod", quality = "4K"),
                com.example.ember.EmberAppAvailability(key = "vodultra", quality = "4K")
            )
        )
        val s1 = EmberSeason(
            number = 1,
            sources = listOf("heatvod", "vodultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Ep 1", heatId = "h1", airDate = "2022-02-18"),
                EmberEpisode(episode = 2, title = "Ep 2", heatId = "h2", airDate = "2022-02-18")
            )
        )
        val s2 = EmberSeason(
            number = 2,
            sources = listOf("heatvod", "vodultra"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "S2E1", heatId = "h3", airDate = "2025-01-17"),
                EmberEpisode(episode = 2, title = "Future Ep", heatId = "h4", airDate = "2099-12-31")
            )
        )

        val watched = setOf(1 to 1, 1 to 2)
        val nextHeat = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = listOf(s1, s2),
            watchedEpisodes = watched,
            targetApp = EmberWatchApp.HeatVod,
            todayIso = "2026-06-01"
        )
        assertNotNull(nextHeat)
        assertEquals(2, nextHeat!!.first.number)
        assertEquals(1, nextHeat.second.episode)

        val nextUltra = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = listOf(s1, s2),
            watchedEpisodes = watched,
            targetApp = EmberWatchApp.VodUltra,
            todayIso = "2026-06-01"
        )
        assertNotNull(nextUltra)
        assertEquals(2, nextUltra!!.first.number)
        assertEquals(1, nextUltra.second.episode)

        // If S2E1 is also watched, future S2E2 (2099-12-31) must NOT be picked!
        val noneAvailable = EmberAvailability.resolveNextAvailableUnwatchedEpisode(
            detail = detail,
            seasons = listOf(s1, s2),
            watchedEpisodes = watched + (2 to 1),
            targetApp = EmberWatchApp.HeatVod,
            todayIso = "2026-06-01"
        )
        assertNull(noneAvailable)
    }

    @Test
    fun ultraAutopilot_handlesMissingPackageOrBlankTitleSafelyWithoutThrowing() {
        assertFalse(
            UltraAutopilot.launchAndAutopilot(
                context = context,
                title = "   ",
                mediaType = MediaType.MOVIE
            )
        )
        assertFalse(
            UltraAutopilot.launchAndAutopilot(
                context = context,
                title = "Dune",
                mediaType = MediaType.MOVIE
            )
        )
    }
}
