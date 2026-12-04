package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import com.example.ember.ui.AppUpdateSplashDialog
import com.example.ui.theme.VSeeTrakrTheme
import com.example.updater.AppUpdateManager
import com.example.updater.AppUpdateReplacedReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.core.content.FileProvider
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateManagerRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        clearFileProviderCache()
        context = ApplicationProvider.getApplicationContext()
        val cached = GitHubReleaseUpdater.targetApkFile(context)
        if (cached.exists()) cached.delete()
        val tmp = File(cached.parentFile, "${GitHubReleaseUpdater.UPDATE_APK_FILENAME}.tmp")
        if (tmp.exists()) tmp.delete()
    }

    @After
    fun tearDown() {
        clearFileProviderCache()
    }

    private fun clearFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Test
    fun appUpdateManager_queriesV6ReleasesEndpoint_comparesBuildCode_andDownloadsWithFileProviderInstall() = runBlocking {
        assertEquals(
            "https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest",
            GitHubReleaseUpdater.DEFAULT_RELEASES_LATEST_URL
        )

        val remoteBuildCode = BuildConfig.VERSION_CODE + 1
        val remoteTag = "v${remoteBuildCode / 100}.${(remoteBuildCode % 100).toString().padStart(2, '0')}"
        val fakeApkPayload = ByteArray(96 * 1024) { index -> (index % 251).toByte() }
        val releaseJson = """
            {
              "tag_name": "$remoteTag",
              "name": "vSeeTrakr $remoteTag",
              "draft": false,
              "body": "Stability and auto-updater release.",
              "html_url": "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/tag/$remoteTag",
              "assets": [
                {
                  "name": "app-vseetrakr.apk",
                  "size": ${fakeApkPayload.size},
                  "browser_download_url": "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/download/$remoteTag/app-vseetrakr.apk"
                }
              ]
            }
        """.trimIndent()

        val apiHitCount = AtomicInteger(0)
        var capturedLatestUrl = ""
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.endsWith("/releases/latest") -> {
                        apiHitCount.incrementAndGet()
                        capturedLatestUrl = url
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(releaseJson.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    url.endsWith(".apk") -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(fakeApkPayload.toResponseBody(GitHubReleaseUpdater.APK_MIME_TYPE.toMediaType()))
                            .build()
                    }
                    else -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                }
            }
            .build()

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val manager = AppUpdateManager(
            appContext = context,
            updater = GitHubReleaseUpdater(httpClient = mockClient),
            scope = testScope
        )

        // 1. Check when remote is NOT newer -> dialog stays hidden
        manager.checkForUpdate(silent = true, currentVersionCode = remoteBuildCode).join()
        assertEquals(
            "https://api.github.com/repos/c00kiem0nster74/vseetrakr-v6/releases/latest",
            capturedLatestUrl
        )
        assertFalse(manager.state.value.showDialog)
        assertNull(manager.state.value.availableRelease)

        // 2. Startup check when remote IS newer than BuildConfig.VERSION_CODE -> opens dialog once
        manager.checkForUpdateOnStartup(currentVersionCode = BuildConfig.VERSION_CODE)
        // Second call in same process must be a no-op
        manager.checkForUpdateOnStartup(currentVersionCode = BuildConfig.VERSION_CODE)
        val deadline = System.currentTimeMillis() + 5_000L
        while (!manager.state.value.showDialog && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertEquals(2, apiHitCount.get())
        assertTrue(manager.state.value.showDialog)
        assertEquals(remoteBuildCode, manager.state.value.availableRelease?.remoteVersionCode)

        // 3. Download APK to cacheDir/updates/app-vseetrakr.apk and trigger FileProvider install
        val downloadJob = manager.startDownloadAndInstall(context)
        assertNotNull(downloadJob)
        downloadJob!!.join()

        val finalState = manager.state.value
        assertFalse(finalState.isDownloading)
        assertEquals(1.0f, finalState.downloadProgress, 0.001f)
        val expectedApk = File(File(context.cacheDir, "updates"), "app-vseetrakr.apk")
        assertEquals(expectedApk.absolutePath, finalState.downloadedApkPath)
        assertTrue(expectedApk.exists())
        assertEquals(fakeApkPayload.size.toLong(), expectedApk.length())

        // Verify FileProvider ACTION_VIEW PackageInstaller intent
        val installIntent = GitHubReleaseUpdater.buildInstallIntent(context, expectedApk)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals("application/vnd.android.package-archive", installIntent.type)
        assertEquals("content", installIntent.data?.scheme)
        assertEquals("${context.packageName}.fileprovider", installIntent.data?.authority)
        assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((installIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun startupUpdateDialog_showsExactPromptCopy_anchorsTvDpadFocus_andSupportsYesNoActions() {
        val release = GitHubReleaseInfo(
            tagName = "v6.11",
            displayVersion = "v6.11",
            releaseName = "vSeeTrakr v6.11",
            releaseNotes = "Auto-updater reliability improvements.",
            remoteVersionCode = 611,
            apkDownloadUrl = "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/download/v6.11/app-vseetrakr.apk",
            apkAssetName = "app-vseetrakr.apk",
            apkSizeBytes = 12_582_912L,
            htmlUrl = "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/tag/v6.11"
        )
        var confirmed = false
        var dismissed = false

        composeRule.setContent {
            VSeeTrakrTheme {
                AppUpdateSplashDialog(
                    release = release,
                    isDownloading = false,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                    downloadedApkPath = null,
                    errorMessage = null,
                    onConfirmUpdate = { confirmed = true },
                    onRetryInstall = {},
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_update_prompt_message")
            .assertIsDisplayed()
            .assertTextContains("A new version of vSeeTrakr is available. Would you like to update now?")

        // Verify both TV D-pad dialog actions are focusable and support focus movement
        composeRule.onNodeWithTag("app_update_dismiss_button")
            .assertIsDisplayed()
            .assertTextContains("No")
            .requestFocus()
            .assertIsFocused()

        composeRule.onNodeWithTag("app_update_confirm_button")
            .assertIsDisplayed()
            .assertTextContains("Yes, Update Now")
            .requestFocus()
            .assertIsFocused()

        composeRule.onNodeWithTag("app_update_confirm_button").performClick()
        assertTrue(confirmed)
        assertFalse(dismissed)
    }

    @Test
    fun packageReplacedReceiver_relaunchesApp_cleansUpdateCache_andPreservesRoomAuthAndTraktTokens() = runBlocking {
        // Seed Room DB, DataStore/Trakt token state, and Firebase Auth sentinel prefs
        val db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val seededProfile = UserProfileEntity(
            id = "profile-primary",
            name = "Living Room",
            avatarColorHex = "#E50914",
            avatarInitials = "LR",
            pinCode = null,
            isKidsProfile = false,
            askOnStartup = false,
            createdAtMs = 1_700_000_000_000L
        )
        db.userProfileDao().upsertProfile(seededProfile)

        val prefs = UserPreferencesDataStore(context)
        prefs.saveTraktTokens(
            accessToken = "trakt-access-preserved-123",
            refreshToken = "trakt-refresh-preserved-456",
            expiresAtSec = 1_900_000_000L
        )
        val firebasePrefs = context.getSharedPreferences("com.google.firebase.auth.api.Store.test", Context.MODE_PRIVATE)
        firebasePrefs.edit().putString("uid", "firebase-user-preserved-789").commit()

        // Create cached update APK and .tmp artifact
        val cachedApk = GitHubReleaseUpdater.targetApkFile(context)
        cachedApk.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        val tmpApk = File(cachedApk.parentFile, "${GitHubReleaseUpdater.UPDATE_APK_FILENAME}.tmp")
        tmpApk.writeBytes(byteArrayOf(1, 2, 3))

        // Trigger MY_PACKAGE_REPLACED broadcast
        val receiver = AppUpdateReplacedReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        // Cached update files cleaned up
        assertFalse(cachedApk.exists())
        assertFalse(tmpApk.exists())

        // App relaunched automatically
        val shadowApp = Shadows.shadowOf(context.applicationContext as Application)
        val launched = shadowApp.nextStartedActivity
        assertNotNull("Expected automatic relaunch intent after MY_PACKAGE_REPLACED", launched)
        assertEquals(MainActivity::class.java.name, launched.component?.className)
        assertTrue(launched.getBooleanExtra(AppUpdateReplacedReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE, false))

        // Fallback resolver still returns a valid launchable intent with relaunch flags & extra
        val resolved = AppUpdateReplacedReceiver.resolveRelaunchIntent(
            context = context,
            preferPackageManagerFallback = true
        )
        assertTrue((resolved.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue(resolved.getBooleanExtra(AppUpdateReplacedReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE, false))

        // Room DB, Trakt tokens, and Firebase Auth state remain strictly preserved
        assertEquals("Living Room", db.userProfileDao().getProfileById("profile-primary")?.name)
        assertEquals("trakt-access-preserved-123", prefs.getTraktAccessToken())
        assertTrue(prefs.isTraktConnected.first())
        assertEquals("firebase-user-preserved-789", firebasePrefs.getString("uid", null))

        db.close()
    }
}
