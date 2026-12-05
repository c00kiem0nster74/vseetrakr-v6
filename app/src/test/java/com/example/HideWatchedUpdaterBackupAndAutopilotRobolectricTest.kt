package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.autopilot.AutopilotController
import com.example.autopilot.AutopilotStateHolder
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.LiveTuner
import com.example.autopilot.PendingHeatVodLaunch
import com.example.autopilot.VSeeAutopilotService
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.UpdateBackupManager
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubReleaseUpdater
import com.example.data.remote.ReleaseVersionComparator
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberEpisode
import com.example.ember.EmberFilters
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.SmartFilterList
import com.example.ember.WatchedFilterMode
import com.example.ember.ui.AppUpdateSplashDialog
import com.example.ember.ui.EmberTitleOverlay
import com.example.ui.theme.VSeeTrakrTheme
import com.example.updater.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class HideWatchedUpdaterBackupAndAutopilotRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempBackupDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempBackupDir = File(context.cacheDir, "test_backup_${System.nanoTime()}").apply { mkdirs() }
        AutopilotStateHolder.clearHeatVodLaunch()
        AutopilotController.onHeatVodHome = null
        AutopilotController.setServiceConnected(false, null)
    }

    @After
    fun tearDown() {
        tempBackupDir.deleteRecursively()
        AutopilotStateHolder.clearHeatVodLaunch()
        AutopilotController.onHeatVodHome = null
        AutopilotController.setServiceConnected(false, null)
    }

    // =========================================================================
    // PILLAR 1: Scope "Hide Watched" strictly to top-level poster cards
    // =========================================================================

    @Test
    fun `EmberTitleOverlay renders 100 percent of season episodes with watched checkmarks even when Hide Watched or Show Only Watched is active`() {
        val showCard = EmberCard(
            key = "show/1399",
            type = "show",
            title = "Andor",
            year = 2022,
            imdb = 8.4,
            availableOnVseeBox = true
        )
        val detail = EmberTitleDetail(
            card = showCard,
            overview = "In an era filled with danger, deception and intrigue.",
            apps = listOf(EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"))
        )
        val season1 = EmberSeason(
            number = 1,
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Kassa", airDate = "2022-09-21"),
                EmberEpisode(episode = 2, title = "That Would Be Me", airDate = "2022-09-21"),
                EmberEpisode(episode = 3, title = "Reckoning", airDate = "2022-09-21")
            )
        )

        // WatchedFilterMode.HIDE_WATCHED active globally, with S01E01 and S01E02 watched
        val uiState = EmberUiState(
            activeCard = showCard,
            activeDetail = detail,
            activeSeasons = listOf(season1),
            selectedSeasonNumber = 1,
            watchedEpisodes = setOf(1 to 1, 1 to 2),
            filters = EmberFilters(
                watchedFilter = WatchedFilterMode.HIDE_WATCHED,
                showWatched = false
            ),
            isDetailLoading = false
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = uiState,
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // ALL 3 episodes (both watched and unwatched) MUST remain visible inside the drill-down
        composeRule.onNodeWithTag("episode_row_1_1").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_row_1_2").assertIsDisplayed()
        composeRule.onNodeWithTag("episode_row_1_3").assertIsDisplayed()

        // Watched checkmark toggles preserve watched vs unwatched states
        composeRule.onNodeWithContentDescription("Mark S01E01 unwatched").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark S01E02 unwatched").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark S01E03 watched").assertIsDisplayed()
    }

    @Test
    fun `Top-level TV show cards are marked fully watched ONLY when all aired available episodes are watched`() {
        val today = LocalDate.of(2026, 12, 5)
        val airedWatched1 = EpisodeWatchProgressEntity(
            episodeKey = "tv/100:1:1",
            showMediaKey = "tv/100",
            seasonNumber = 1,
            episodeNumber = 1,
            airDate = "2026-10-01",
            isAvailable = true,
            isWatched = true
        )
        val airedWatched2 = EpisodeWatchProgressEntity(
            episodeKey = "tv/100:1:2",
            showMediaKey = "tv/100",
            seasonNumber = 1,
            episodeNumber = 2,
            airDate = "2026-10-08",
            isAvailable = true,
            isWatched = true
        )
        val airedUnwatched3 = EpisodeWatchProgressEntity(
            episodeKey = "tv/100:1:3",
            showMediaKey = "tv/100",
            seasonNumber = 1,
            episodeNumber = 3,
            airDate = "2026-10-15",
            isAvailable = true,
            isWatched = false
        )
        val futureUnaired4 = EpisodeWatchProgressEntity(
            episodeKey = "tv/100:1:4",
            showMediaKey = "tv/100",
            seasonNumber = 1,
            episodeNumber = 4,
            airDate = "2027-01-10",
            isAvailable = false,
            isWatched = false
        )

        // Partially watched (E3 aired & unwatched) -> NOT fully watched
        assertFalse(
            WatchProgressRepository.isShowFullyWatched(
                listOf(airedWatched1, airedWatched2, airedUnwatched3, futureUnaired4),
                today = today
            )
        )
        assertFalse(
            MetadataRepository.isShowFullyWatched(
                listOf(airedWatched1, airedWatched2, airedUnwatched3, futureUnaired4),
                today = today
            )
        )

        // All aired episodes watched, only future unaired episode left -> fully watched!
        val allAiredWatched = listOf(airedWatched1, airedWatched2, airedUnwatched3.copy(isWatched = true), futureUnaired4)
        assertTrue(WatchProgressRepository.isShowFullyWatched(allAiredWatched, today = today))
        assertTrue(MetadataRepository.isShowFullyWatched(allAiredWatched, today = today))

        // Top-level poster grid filtering respects HIDE_WATCHED vs SHOW_ONLY_WATCHED vs SHOW_WATCHED
        val cards = listOf(
            EmberCard(key = "show/100", type = "show", title = "Completed Show", availableOnVseeBox = true),
            EmberCard(key = "show/200", type = "show", title = "In Progress Show", availableOnVseeBox = true)
        )
        val watchedKeys = setOf("show/100")

        val hideWatched = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(watchedFilter = WatchedFilterMode.HIDE_WATCHED, showWatched = false),
            watchedKeys = watchedKeys
        )
        assertEquals(listOf("show/200"), hideWatched.map { it.key })

        val onlyWatched = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(watchedFilter = WatchedFilterMode.SHOW_ONLY_WATCHED, showWatched = true),
            watchedKeys = watchedKeys
        )
        assertEquals(listOf("show/100"), onlyWatched.map { it.key })

        val showAll = EmberCardFilterEngine.filterAndSort(
            cards = cards,
            filters = EmberFilters(watchedFilter = WatchedFilterMode.SHOW_WATCHED, showWatched = true),
            watchedKeys = watchedKeys
        )
        assertEquals(listOf("show/100", "show/200"), showAll.map { it.key })
    }

    // =========================================================================
    // PILLAR 2: UpdateBackupManager, Auto-Updater Loop Fix & Conflict Fallback
    // =========================================================================

    @Test
    fun `UpdateBackupManager exports complete snapshot and auto-restores strictly once on startup`() = runBlocking {
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        val sourceDb = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        // Seed preferences, Trakt tokens, Smart Lists, Default Filters, Scales
        prefs.saveTraktTokens(
            accessToken = "backup-access-token-xyz",
            refreshToken = "backup-refresh-token-abc",
            expiresAtSec = 1_999_999_999L
        )
        prefs.setPosterScale(1.25f)
        prefs.setFontScale(1.15f)
        prefs.setWatchedThreshold(0.85f)
        val savedFilter = EmberFilters(
            genres = listOf("Sci-Fi"),
            watchedFilter = WatchedFilterMode.HIDE_WATCHED,
            showWatched = false
        )
        prefs.saveDefaultFilter(savedFilter)
        prefs.saveSmartList(SmartFilterList(id = "sl_backup", name = "Sci-Fi Unwatched", filters = savedFilter))

        // Seed Room: profiles, watchlists, watchlist items, movie & episode progress
        sourceDb.userProfileDao().upsertProfile(
            UserProfileEntity(
                id = "profile_living_room",
                name = "Living Room",
                avatarColorHex = "#38BDF8",
                avatarInitials = "LR",
                pinCode = "1234",
                isKidsProfile = false,
                askOnStartup = true,
                createdAtMs = 1_700_000_000_000L
            )
        )
        sourceDb.syncedWatchlistDao().upsertWatchlists(
            listOf(
                SyncedWatchlistEntity(
                    watchlistId = "wl_weekend",
                    name = "Weekend Queue",
                    source = SyncedWatchlistEntity.SOURCE_LOCAL,
                    showOnHome = true,
                    homeOrder = 2,
                    itemCount = 1,
                    profileId = "profile_living_room"
                )
            )
        )
        sourceDb.syncedWatchlistDao().upsertWatchlistItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = "wl_weekend::movie/550",
                    watchlistId = "wl_weekend",
                    mediaKey = "movie/550",
                    mediaType = "movie",
                    title = "Fight Club",
                    year = 1999,
                    tmdbId = 550
                )
            )
        )
        sourceDb.watchProgressDao().upsertMovieProgress(
            MovieWatchProgressEntity(
                mediaKey = "movie/550",
                tmdbId = 550,
                title = "Fight Club",
                progress = 1.0f,
                isWatched = true,
                lastWatchedAtMs = 1_750_000_000_000L,
                profileId = "profile_living_room"
            )
        )
        sourceDb.watchProgressDao().upsertEpisode(
            EpisodeWatchProgressEntity(
                episodeKey = "tv/1399:1:1",
                showMediaKey = "tv/1399",
                showTmdbId = 1399,
                seasonNumber = 1,
                episodeNumber = 1,
                title = "Kassa",
                airDate = "2022-09-21",
                isAvailable = true,
                progress = 1.0f,
                isWatched = true,
                profileId = "profile_living_room"
            )
        )

        // Export backup snapshot
        val exportResult = UpdateBackupManager.exportBackupBeforeUninstall(
            context = context,
            dbOverride = sourceDb,
            prefsOverride = prefs,
            backupDirOverride = tempBackupDir
        )
        assertTrue(exportResult.isSuccess)
        val backupFile = exportResult.getOrThrow()
        assertTrue(backupFile.exists() && backupFile.length() > 100L)
        assertTrue(UpdateBackupManager.hasPendingBackup(context, tempBackupDir))
        sourceDb.close()

        // Simulate clean reinstall: wipe DataStore and open brand-new empty Room DB
        prefs.clearAll()
        assertNull(prefs.getTraktAccessToken())
        val freshDb = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        // First startup restore -> returns true and populates everything
        val restoredFirst = UpdateBackupManager.restoreBackupIfPresentOnStartup(
            context = context,
            dbOverride = freshDb,
            prefsOverride = prefs,
            backupDirOverride = tempBackupDir
        )
        assertTrue(restoredFirst)
        assertEquals("backup-access-token-xyz", prefs.getTraktAccessToken())
        assertEquals("backup-refresh-token-abc", prefs.getTraktRefreshToken())
        assertEquals(1.25f, prefs.getPosterScale(), 0.001f)
        assertEquals(1.15f, prefs.getFontScale(), 0.001f)
        assertEquals(0.85f, prefs.getWatchedThreshold(), 0.001f)
        assertEquals(savedFilter, prefs.getDefaultFilter())
        assertEquals(listOf("sl_backup"), prefs.getSmartLists().map { it.id })

        val restoredProfile = freshDb.userProfileDao().getProfileById("profile_living_room")
        assertNotNull(restoredProfile)
        assertEquals("Living Room", restoredProfile?.name)
        assertEquals("1234", restoredProfile?.pinCode)
        assertEquals(1, freshDb.syncedWatchlistDao().getAllWatchlists().size)
        assertEquals("Fight Club", freshDb.syncedWatchlistDao().getWatchlistItems("wl_weekend").single().title)
        assertTrue(freshDb.watchProgressDao().getMovieProgress("movie/550")?.isWatched == true)
        assertTrue(freshDb.watchProgressDao().getAllEpisodes().single().isWatched)

        // Pending backup file consumed & archived -> second startup restore MUST return false
        assertFalse(UpdateBackupManager.hasPendingBackup(context, tempBackupDir))
        assertTrue(File(tempBackupDir, UpdateBackupManager.ARCHIVED_BACKUP_FILENAME).exists())
        val restoredSecond = UpdateBackupManager.restoreBackupIfPresentOnStartup(
            context = context,
            dbOverride = freshDb,
            prefsOverride = prefs,
            backupDirOverride = tempBackupDir
        )
        assertFalse(restoredSecond)
        freshDb.close()
    }

    @Test
    fun `ReleaseVersionComparator compares v06 YYMM XX and prevents same-version self-update loop`() {
        assertEquals(261201, ReleaseVersionComparator.parseTagToVersionCode("v06.2612.01"))
        assertEquals(261202, ReleaseVersionComparator.parseTagToVersionCode("v06.2612.02"))
        assertEquals(270101, ReleaseVersionComparator.parseTagToVersionCode("v06.2701.01"))

        // Same versionName tag MUST NEVER be considered newer (stops infinite loop)
        assertFalse(
            ReleaseVersionComparator.isRemoteNewer(
                remoteTagName = "v06.2612.01",
                currentVersionCode = 608,
                currentVersionName = "v06.2612.01"
            )
        )
        // Strictly newer v06.YYMM.XX build IS newer
        assertTrue(
            ReleaseVersionComparator.isRemoteNewer(
                remoteTagName = "v06.2612.02",
                currentVersionCode = 261201,
                currentVersionName = "v06.2612.01"
            )
        )
        assertTrue(
            ReleaseVersionComparator.isRemoteNewer(
                remoteTagName = "v06.2701.01",
                currentVersionCode = 261299,
                currentVersionName = "v06.2612.99"
            )
        )
        // Older release MUST return false
        assertFalse(
            ReleaseVersionComparator.isRemoteNewer(
                remoteTagName = "v06.2612.01",
                currentVersionCode = 261202,
                currentVersionName = "v06.2612.02"
            )
        )
    }

    @Test
    fun `AppUpdateManager persists dismissed tag to block startup loop, rejects corrupt APK, and triggers clean reinstall on conflict`() = runBlocking {
        val prefs = UserPreferencesDataStore(context)
        prefs.clearAll()

        val releaseJson = """
            {
              "tag_name": "v06.9912.05",
              "name": "vSeeTrakr v06.9912.05",
              "draft": false,
              "body": "Updater reliability fix.",
              "html_url": "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/tag/v06.9912.05",
              "assets": [
                {
                  "name": "app-vseetrakr.apk",
                  "size": 2097152,
                  "browser_download_url": "https://github.com/c00kiem0nster74/vseetrakr-v6/releases/download/v06.9912.05/app-vseetrakr.apk"
                }
              ]
            }
        """.trimIndent()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(releaseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val manager = AppUpdateManager(
            appContext = context,
            updater = GitHubReleaseUpdater(httpClient = mockClient),
            scope = scope,
            prefs = prefs,
            backupDirOverride = tempBackupDir
        )

        // 1. First silent startup check shows dialog
        manager.checkForUpdate(silent = true, currentVersionCode = 261201, currentVersionName = "v06.2612.01").join()
        assertTrue(manager.state.value.showDialog)

        // 2. Dismissing "No" persists dismissedOrFailedUpdateTag
        manager.dismissDialog()
        assertFalse(manager.state.value.showDialog)
        val flushDeadline = System.currentTimeMillis() + 2_000L
        while (prefs.getDismissedOrFailedUpdateTag() == null && System.currentTimeMillis() < flushDeadline) {
            Thread.sleep(20)
        }
        assertEquals("v06.9912.05", prefs.getDismissedOrFailedUpdateTag())

        // 3. Subsequent silent check is suppressed (NO infinite loop)
        manager.checkForUpdate(silent = true, currentVersionCode = 261201, currentVersionName = "v06.2612.01").join()
        assertFalse(manager.state.value.showDialog)

        // 4. Manual check (silent = false) clears suppression and shows dialog
        manager.checkForUpdate(silent = false, currentVersionCode = 261201, currentVersionName = "v06.2612.01").join()
        assertTrue(manager.state.value.showDialog)
        assertNull(prefs.getDismissedOrFailedUpdateTag())

        // 5. APK verification rejects missing / < 1 MB / corrupt files
        val tinyApk = File(tempBackupDir, "tiny.apk").apply { writeBytes(ByteArray(256)) }
        assertTrue(GitHubReleaseUpdater.verifyDownloadedApk(context, tinyApk).isFailure)

        // 6. PackageInstaller STATUS_FAILURE_CONFLICT exposes Clean Reinstall flow
        manager.onInstallSessionStatus(context, PackageInstaller.STATUS_FAILURE_CONFLICT, "Signature conflict")
        assertTrue(manager.state.value.isInstallConflict)
        assertTrue(manager.state.value.showDialog)

        // 7. launchCleanReinstallFlow exports backup and starts Intent.ACTION_DELETE
        manager.launchCleanReinstallFlow(context).join()
        assertTrue(UpdateBackupManager.hasPendingBackup(context, tempBackupDir))
        val shadowApp = Shadows.shadowOf(context.applicationContext as Application)
        val launched = shadowApp.nextStartedActivity
        assertNotNull(launched)
        assertEquals(Intent.ACTION_DELETE, launched.action)
        assertEquals("package:${context.packageName}", launched.dataString)
    }

    @Test
    fun `AppUpdateSplashDialog displays D-pad focusable Clean Reinstall button on install conflict`() {
        val release = GitHubReleaseInfo(
            tagName = "v06.2612.02",
            displayVersion = "v06.2612.02",
            releaseName = "vSeeTrakr v06.2612.02",
            releaseNotes = "Conflict test.",
            remoteVersionCode = 261202,
            apkDownloadUrl = "https://example.com/app.apk",
            apkAssetName = "app-vseetrakr.apk",
            apkSizeBytes = 10_000_000L,
            htmlUrl = "https://example.com"
        )
        val cleanReinstallClicked = AtomicBoolean(false)

        composeRule.setContent {
            VSeeTrakrTheme {
                AppUpdateSplashDialog(
                    release = release,
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedBytes = 10_000_000L,
                    totalBytes = 10_000_000L,
                    downloadedApkPath = "/tmp/app.apk",
                    isInstallConflict = true,
                    backupExportedPath = "/sdcard/Download/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json",
                    errorMessage = "Package conflict detected.",
                    onConfirmUpdate = {},
                    onRetryInstall = {},
                    onCleanReinstall = { cleanReinstallClicked.set(true) },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_update_clean_reinstall_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(cleanReinstallClicked.get())
    }

    // =========================================================================
    // PILLAR 3: Autopilot Hardening, Heat VOD Two-Stage, LiveTuner & Fallback
    // =========================================================================

    @Test
    fun `vsee_autopilot_service_config xml uses Android 14 TV flags and omits hardcoded packageNames`() {
        val xmlResId = context.resources.getIdentifier("vsee_autopilot_service_config", "xml", context.packageName)
        assertTrue("vsee_autopilot_service_config.xml must exist", xmlResId != 0)

        val parser = context.resources.getXml(xmlResId)
        var foundServiceTag = false
        var hasPackageNamesAttr = false
        var eventTypesValue: String? = null
        var flagsValue: String? = null
        var canRetrieveWindowContent: Boolean? = null
        var notificationTimeout: String? = null

        while (parser.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG &&
                parser.name == "accessibility-service"
            ) {
                foundServiceTag = true
                for (i in 0 until parser.attributeCount) {
                    val attrName = parser.getAttributeName(i)
                    val attrVal = parser.getAttributeValue(i)
                    when (attrName) {
                        "packageNames" -> hasPackageNamesAttr = true
                        "accessibilityEventTypes" -> eventTypesValue = attrVal
                        "accessibilityFlags" -> flagsValue = attrVal
                        "canRetrieveWindowContent" -> canRetrieveWindowContent = attrVal.toBoolean()
                        "notificationTimeout" -> notificationTimeout = attrVal
                    }
                }
            }
            parser.next()
        }
        assertTrue(foundServiceTag)
        assertFalse("XML must NOT hardcode android:packageNames (filter dynamically in Kotlin)", hasPackageNamesAttr)
        assertEquals(true, canRetrieveWindowContent)
        assertEquals("100", notificationTimeout)
        assertNotNull(eventTypesValue)
        assertNotNull(flagsValue)
    }

    @Test
    fun `VSeeAutopilotService bind lifecycle updates AtomicBoolean and StateFlow safely and consumes two-stage Heat VOD launch`() {
        val controller = Robolectric.buildService(VSeeAutopilotService::class.java).create()
        val service = controller.get()

        // Invoke protected onServiceConnected() via reflection to simulate Android 14 Accessibility binding
        val onConnected = VSeeAutopilotService::class.java.getDeclaredMethod("onServiceConnected")
        onConnected.isAccessible = true
        onConnected.invoke(service)

        assertTrue(VSeeAutopilotService.isServiceBoundAtomic.get())
        assertTrue(VSeeAutopilotService.isServiceBound.value)
        assertTrue(AutopilotController.serviceConnected.value)

        // Crash-proof null & unrelated package event handling
        service.onAccessibilityEvent(null)
        val unrelatedEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = "com.android.tv.settings"
            className = "com.android.tv.settings.MainSettings"
        }
        service.onAccessibilityEvent(unrelatedEvent)

        // Two-stage Heat VOD pending launch consumption on MainActivity window event
        val homeTriggered = AtomicBoolean(false)
        AutopilotStateHolder.armHeatVodLaunch(
            PendingHeatVodLaunch(
                contentId = "hv_9001",
                title = "Dune: Part Two",
                tmdbId = 693134,
                isTvShow = false
            )
        )
        assertNotNull(AutopilotStateHolder.peekHeatVodLaunch())

        AutopilotController.onHeatVodHome = { homeTriggered.set(true) }
        val heatHomeEvent = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = HeatVodLauncher.HEAT_VOD
            className = "com.chuangkevideo.ui.MainActivity"
        }
        service.onAccessibilityEvent(heatHomeEvent)
        assertTrue("Expected Heat VOD MainActivity window event to trigger two-stage callback", homeTriggered.get())

        // Unbind resets bind flags cleanly
        service.onUnbind(Intent())
        assertFalse(VSeeAutopilotService.isServiceBoundAtomic.get())
        assertFalse(VSeeAutopilotService.isServiceBound.value)
        assertFalse(AutopilotController.serviceConnected.value)
        controller.destroy()
    }

    @Test
    fun `LiveTuner digitQuery and disabled-Autopilot fallback copy to clipboard with TV remote guidance`() {
        assertEquals("206", LiveTuner.digitQuery(206))
        assertEquals("1405", LiveTuner.digitQuery(1405))
        assertTrue(LiveTuner.HEAT_LIVE in LiveTuner.TUNABLE)
        assertTrue(LiveTuner.LIVE_ULTRA in LiveTuner.TUNABLE)
        assertTrue(LiveTuner.LIVE_ULTRA_PLUS in LiveTuner.TUNABLE)

        // Graceful disabled-Autopilot fallback
        AutopilotController.copyAndShowManualGuidance(
            context = context,
            clipboardText = "Dune: Part Two",
            remoteInstructions = "Copied \"Dune: Part Two\" — press Search on your TV remote and paste."
        )
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("Dune: Part Two", copied)
        assertTrue(ShadowToast.getTextOfLatestToast().orEmpty().contains("Dune: Part Two"))
    }
}
