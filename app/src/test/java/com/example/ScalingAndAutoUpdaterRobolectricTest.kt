package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import com.example.data.remote.ReleaseVersionComparator
import com.example.data.remote.UpdateDownloadProgress
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.ui.AppUpdateSplashDialog
import com.example.ember.ui.CappedAdaptiveGridCells
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.UiScalingConfig
import com.example.ui.theme.VSeeTrakrTheme
import com.example.updater.AppUpdateReplacedReceiver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class ScalingAndAutoUpdaterRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var prefs: UserPreferencesDataStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = UserPreferencesDataStore(context)
    }

    @Test
    fun uiScalingMath_enforcesPlus40PosterBase_max10Columns_andSidebarRefinements() {
        // +40% base poster boost: 72dp * 1.40 = 100.8dp
        assertEquals(100.8f, UiScalingConfig.DEFAULT_POSTER_BASE_DP.value, 0.01f)
        assertEquals(100.8f, UiScalingConfig.scaledPosterWidth(72.dp, 1.00f).value, 0.01f)
        assertEquals(75.6f, UiScalingConfig.scaledPosterWidth(72.dp, 0.75f).value, 0.01f)
        assertEquals(141.12f, UiScalingConfig.scaledPosterWidth(72.dp, 1.40f).value, 0.05f)

        // Snapping & bounds (poster 0.75..1.40 step 0.05, font 0.80..1.50 step 0.05)
        assertEquals(0.75f, UiScalingConfig.snapPosterScale(0.50f), 0.001f)
        assertEquals(1.40f, UiScalingConfig.snapPosterScale(2.00f), 0.001f)
        assertEquals(1.15f, UiScalingConfig.snapPosterScale(1.14f), 0.001f)

        assertEquals(0.80f, UiScalingConfig.snapFontScale(0.50f), 0.001f)
        assertEquals(1.50f, UiScalingConfig.snapFontScale(2.00f), 0.001f)
        assertEquals(1.25f, UiScalingConfig.snapFontScale(1.26f), 0.001f)

        // Maximum visible grid columns strictly capped at 10 even on ultra-wide 4K displays
        val cells = CappedAdaptiveGridCells(minSize = 100.dp, maxColumns = 10)
        val density = Density(density = 1f, fontScale = 1f)
        val wideColumnWidths = with(cells) { density.calculateCrossAxisCellSizes(availableSize = 3840, spacing = 8) }
        assertEquals(10, wideColumnWidths.size)

        val compactColumnWidths = with(cells) { density.calculateCrossAxisCellSizes(availableSize = 540, spacing = 8) }
        assertEquals(5, compactColumnWidths.size)

        // Sidebar width reduced by 10% (192dp -> 172.8dp) and text expanded by +60%
        assertEquals(172.8f, UiScalingConfig.SIDEBAR_EXPANDED_WIDTH_DP.value, 0.01f)
        assertEquals(20.8f, UiScalingConfig.SIDEBAR_BRAND_EXPANDED_SP.value, 0.01f)
        assertEquals(17.6f, UiScalingConfig.SIDEBAR_TOP_NAV_SP.value, 0.01f)
        assertEquals(16.8f, UiScalingConfig.SIDEBAR_CHILD_NAV_SP.value, 0.01f)
        assertEquals(15.2f, UiScalingConfig.SIDEBAR_LEAF_NAV_SP.value, 0.01f)
    }

    @Test
    fun preferencesDataStore_persistsSnappedPosterAndFontScales() = runBlocking {
        prefs.resetDisplayScaling()
        assertEquals(1.00f, prefs.posterScaleFlow.first(), 0.001f)
        assertEquals(1.00f, prefs.fontScaleFlow.first(), 0.001f)

        prefs.setPosterScale(1.23f) // snaps to 1.25f
        prefs.setFontScale(1.37f) // snaps to 1.35f
        assertEquals(1.25f, prefs.getPosterScale(), 0.001f)
        assertEquals(1.35f, prefs.getFontScale(), 0.001f)

        // Clamps out-of-range values
        prefs.setPosterScale(0.10f)
        prefs.setFontScale(3.00f)
        assertEquals(0.75f, prefs.getPosterScale(), 0.001f)
        assertEquals(1.50f, prefs.getFontScale(), 0.001f)

        prefs.resetDisplayScaling()
        assertEquals(1.00f, prefs.getPosterScale(), 0.001f)
        assertEquals(1.00f, prefs.getFontScale(), 0.001f)
    }

    @Test
    fun settingsDisplayScalingSection_exposesSlidersLivePreviewAndSteppers() {
        var posterScale by mutableFloatStateOf(1.00f)
        var fontScale by mutableFloatStateOf(1.00f)
        var updateCheckTriggered = false

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(
                        posterScale = posterScale,
                        fontScale = fontScale
                    ),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onSetPosterScale = { posterScale = UiScalingConfig.snapPosterScale(it) },
                    onSetFontScale = { fontScale = UiScalingConfig.snapFontScale(it) },
                    onResetDisplayScaling = {
                        posterScale = 1.00f
                        fontScale = 1.00f
                    },
                    onCheckForUpdates = { updateCheckTriggered = true }
                )
            }
        }

        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_display_scaling_section"))
        composeRule.onNodeWithTag("settings_display_scaling_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_poster_scale_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_font_scale_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_scaling_live_preview").assertIsDisplayed()

        // Step poster scale +5% and font scale +5%
        composeRule.onNodeWithTag("settings_poster_scale_inc").performClick()
        composeRule.onNodeWithTag("settings_font_scale_inc").performClick()
        assertEquals(1.05f, posterScale, 0.001f)
        assertEquals(1.05f, fontScale, 0.001f)
        composeRule.onNodeWithTag("settings_poster_scale_label").assertTextContains("105%", substring = true)
        composeRule.onNodeWithTag("settings_font_scale_label").assertTextContains("105%", substring = true)

        // Reset restores 100%
        composeRule.onNodeWithTag("settings_scaling_reset_button").performClick()
        assertEquals(1.00f, posterScale, 0.001f)
        assertEquals(1.00f, fontScale, 0.001f)

        // Manual GitHub update check button works
        composeRule.onNodeWithTag("settings_check_updates_button").performClick()
        assertTrue(updateCheckTriggered)
    }

    @Test
    fun expandedSidebar_rendersRefinedWidthAndExpandedTypographyWithoutClipping() {
        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                    current = EmberScreen.Lists,
                    isExpanded = true,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithTag("sidebar_brand_title").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_lists").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_discover").assertIsDisplayed()
        composeRule.onNodeWithText("Watchlists").assertIsDisplayed()
        composeRule.onNodeWithText("Calendar").assertIsDisplayed()
        composeRule.onNodeWithText("Home Rails").assertIsDisplayed()
    }

    @Test
    fun githubReleaseUpdater_parsesVersions_checksLatest_downloadsApk_andBuildsFileProviderIntent() = runBlocking {
        // Version comparator tests
        assertEquals(608, ReleaseVersionComparator.parseTagToVersionCode("v6.08"))
        assertEquals(609, ReleaseVersionComparator.parseTagToVersionCode("v6.09"))
        assertEquals(610, ReleaseVersionComparator.parseTagToVersionCode("6.10"))
        assertEquals(700, ReleaseVersionComparator.parseTagToVersionCode("v7.0"))
        assertTrue(ReleaseVersionComparator.isRemoteNewer("v6.09", 608))
        assertFalse(ReleaseVersionComparator.isRemoteNewer("v6.08", 608))
        assertFalse(ReleaseVersionComparator.isRemoteNewer("v6.07", 608))

        val fakeApkBytes = "PK\u0003\u0004FAKE_VSEETRAKR_APK_BYTES".toByteArray()
        val releaseJson = """
            {
              "tag_name": "v6.09",
              "name": "vSeeTrakr v6.09",
              "draft": false,
              "body": "Performance improvements and display scaling polish.",
              "html_url": "https://github.com/c00kiem0nster74/vseetrakr/releases/tag/v6.09",
              "assets": [
                {
                  "name": "app-vseetrakr-release.apk",
                  "size": ${fakeApkBytes.size},
                  "browser_download_url": "https://downloads.example.test/app-vseetrakr.apk"
                }
              ]
            }
        """.trimIndent()

        var requestedLatestUrl = ""
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.endsWith("/releases/latest") -> {
                        requestedLatestUrl = url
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
                            .body(fakeApkBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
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

        val updater = GitHubReleaseUpdater(httpClient = mockClient)

        // Newer release detected against build 608
        val checkResult = updater.checkLatestRelease(currentVersionCode = 608)
        assertTrue(checkResult.isSuccess)
        assertEquals(GitHubReleaseUpdater.DEFAULT_RELEASES_LATEST_URL, requestedLatestUrl)
        val release = checkResult.getOrNull()
        assertNotNull(release)
        assertEquals("v6.09", release!!.displayVersion)
        assertEquals(609, release.remoteVersionCode)

        // Already up to date against build 609
        val upToDateResult = updater.checkLatestRelease(currentVersionCode = 609)
        assertTrue(upToDateResult.isSuccess)
        assertNull(upToDateResult.getOrNull())

        // Download APK to cacheDir/updates/app-vseetrakr.apk with progress callbacks
        val progressEvents = mutableListOf<UpdateDownloadProgress>()
        val downloadResult = updater.downloadApk(context, release) { progressEvents.add(it) }
        assertTrue(downloadResult.isSuccess)
        val apkFile = downloadResult.getOrThrow()
        assertEquals(
            File(File(context.cacheDir, "updates"), "app-vseetrakr.apk").absolutePath,
            apkFile.absolutePath
        )
        assertTrue(apkFile.exists())
        assertEquals(fakeApkBytes.size.toLong(), apkFile.length())
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(1.0f, progressEvents.last().fraction, 0.001f)

        // Verify FileProvider ACTION_VIEW PackageInstaller intent
        val installIntent = GitHubReleaseUpdater.buildInstallIntent(context, apkFile)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals(GitHubReleaseUpdater.APK_MIME_TYPE, installIntent.type)
        assertNotNull(installIntent.data)
        assertEquals("content", installIntent.data!!.scheme)
        assertEquals("${context.packageName}.fileprovider", installIntent.data!!.authority)
        assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((installIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun packageReplacedReceiver_cleansCachedApk_andRelaunchesMainActivity() {
        val cachedApk = GitHubReleaseUpdater.targetApkFile(context)
        cachedApk.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertTrue(cachedApk.exists())

        val receiver = AppUpdateReplacedReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertFalse("Cached APK should be deleted after MY_PACKAGE_REPLACED", cachedApk.exists())
        val shadowApp = Shadows.shadowOf(context.applicationContext as Application)
        val launched = shadowApp.nextStartedActivity
        assertNotNull("Expected MainActivity relaunch intent", launched)
        assertEquals(MainActivity::class.java.name, launched.component?.className)
        assertTrue(launched.getBooleanExtra(AppUpdateReplacedReceiver.EXTRA_RELAUNCHED_AFTER_UPDATE, false))
    }

    @Test
    fun appUpdateSplashDialog_displaysPromptButtonsAndDownloadProgressBar() {
        val release = GitHubReleaseInfo(
            tagName = "v6.09",
            displayVersion = "v6.09",
            releaseName = "vSeeTrakr v6.09",
            releaseNotes = "Added global scaling and auto-updater.",
            remoteVersionCode = 609,
            apkDownloadUrl = "https://github.com/c00kiem0nster74/vseetrakr/releases/download/v6.09/app-vseetrakr.apk",
            apkAssetName = "app-vseetrakr.apk",
            apkSizeBytes = 10_485_760L,
            htmlUrl = "https://github.com/c00kiem0nster74/vseetrakr/releases/tag/v6.09"
        )
        var confirmed = false
        var dismissed = false

        composeRule.setContent {
            VSeeTrakrTheme {
                AppUpdateSplashDialog(
                    release = release,
                    isDownloading = true,
                    downloadProgress = 0.50f,
                    downloadedBytes = 5_242_880L,
                    totalBytes = 10_485_760L,
                    downloadedApkPath = null,
                    errorMessage = null,
                    onConfirmUpdate = { confirmed = true },
                    onRetryInstall = {},
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("app_update_title")
            .assertTextContains("Update Available: v6.09. Download now?")
        composeRule.onNodeWithTag("app_update_progress_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("app_update_progress_label").assertTextContains("50%", substring = true)
        composeRule.onNodeWithTag("app_update_dismiss_button").performClick()
        assertTrue(dismissed)
        assertFalse(confirmed)
    }
}
