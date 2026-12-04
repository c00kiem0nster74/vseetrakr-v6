package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Looper
import android.os.Parcel
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.chuangkevideo.bean.Movie
import com.example.autopilot.AutopilotController
import com.example.autopilot.HeatVodLauncher
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.QrCodeGenerator
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktDeviceCode
import com.example.data.remote.TraktDeviceCodeResult
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktPollResult
import com.example.ember.EmberAppAvailability
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberSession
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchedStore
import com.example.ember.TraktUpNextCard
import com.example.ember.ui.EmberHomeScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberTitleOverlay
import com.example.ember.ui.EmberTraktScreen
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.model.UpNextItem
import com.example.ui.theme.VSeeTrakrTheme
import com.example.worker.WatchCompletionWorker
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch"
)
class TvLaunchRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `manifest exposes standard launcher, leanback launcher, singleTop launchMode, and TV banner drawable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(context.packageName)
        }
        val leanbackIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            setPackage(context.packageName)
        }

        val mainActivities = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .ifEmpty { pm.queryIntentActivities(mainIntent, 0) }
        val tvActivities = pm.queryIntentActivities(leanbackIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .ifEmpty { pm.queryIntentActivities(leanbackIntent, 0) }

        assertFalse("Standard LAUNCHER activity missing", mainActivities.isEmpty())
        assertFalse("LEANBACK_LAUNCHER activity missing", tvActivities.isEmpty())
        assertEquals(MainActivity::class.java.name, mainActivities.first().activityInfo.name)
        assertEquals(MainActivity::class.java.name, tvActivities.first().activityInfo.name)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, mainActivities.first().activityInfo.launchMode)
        assertNotNull("TV banner drawable failed to load", ContextCompat.getDrawable(context, R.drawable.tv_banner))
        assertTrue(
            "Launch intent for package should resolve",
            pm.getLaunchIntentForPackage(context.packageName) != null
        )
    }

    @Test
    fun `MainActivity launches cleanly on Android TV directly into Ember baseline`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse("Activity finished unexpectedly on TV launch", activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `Heat VOD Movie parcel writes exact 22-field layout including movieSourceType 500`() {
        val movie = Movie().apply {
            contentId = "95396"
            titleEn = "Severance"
            type = 1
            releaseYear = 2022
            seriesId = "95396"
            seasonIndex = 2
            episodeIndex = 3
        }

        val parcel = Parcel.obtain()
        try {
            movie.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)

            assertEquals("95396", parcel.readString())     // 1. contentId
            assertEquals("", parcel.readString())          // 2. casts
            assertEquals("", parcel.readString())          // 3. descriptionEn
            assertEquals("", parcel.readString())          // 4. duration
            assertEquals("", parcel.readString())          // 5. genre
            assertEquals("", parcel.readString())          // 6. imageBasePath
            assertEquals("", parcel.readString())          // 7. imageLargeScreen
            assertEquals("", parcel.readString())          // 8. imagePortraitSmall
            assertEquals("", parcel.readString())          // 9. releaseDate
            assertEquals("Severance", parcel.readString()) // 10. titleEn
            assertEquals(1, parcel.readInt())              // 11. type (1 = TV show)
            assertEquals(2022, parcel.readInt())           // 12. releaseYear
            assertEquals(500, parcel.readInt())            // 13. movieSourceType (Heat VOD constant 500)
            assertEquals("", parcel.readString())          // 14. urls
            assertEquals("", parcel.readString())          // 15. vtts
            assertEquals(0.0, parcel.readDouble(), 0.0001) // 16. scoreDouble
            assertEquals(0L, parcel.readLong())            // 17. lut
            assertEquals(0L, parcel.readLong())            // 18. playPosition
            assertEquals(0, parcel.readInt())              // 19. quality
            assertEquals("95396", parcel.readString())     // 20. seriesId
            assertEquals(2, parcel.readInt())              // 21. seasonIndex
            assertEquals(3, parcel.readInt())              // 22. episodeIndex

            parcel.setDataPosition(0)
            val roundTrip = Movie.CREATOR.createFromParcel(parcel)
            assertEquals("95396", roundTrip.contentId)
            assertEquals("Severance", roundTrip.titleEn)
            assertEquals(1, roundTrip.type)
            assertEquals(500, roundTrip.movieSourceType)
            assertEquals("95396", roundTrip.seriesId)
            assertEquals(2, roundTrip.seasonIndex)
            assertEquals(3, roundTrip.episodeIndex)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun `Live TV defaults OFF, Settings removes manual key form, and shows Restricted Settings unlock helper`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val session = EmberSession(context)
        assertFalse("Live TV must default to OFF", session.liveTvEnabled)
        assertTrue(
            AutopilotController.adbUnlockCommand(context).contains("ACCESS_RESTRICTED_SETTINGS allow")
        )

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberSettingsScreen(
                    state = EmberUiState(
                        isTraktConfigured = true,
                        isTraktSecretConfigured = true,
                        isLiveTvEnabled = false,
                        isAutopilotEnabled = false,
                        isAutopilotRestricted = true,
                        autopilotAdbCommand = AutopilotController.adbUnlockCommand(context)
                    ),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onSetLiveTvEnabled = {},
                    onOpenAccessibilitySettings = {},
                    onOpenAppInfo = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_trakt_connect_button").assertIsEnabled()
        composeRule.onNodeWithTag("settings_trakt_secret_input").assertDoesNotExist()
        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_autopilot_restricted_banner"))
        composeRule.onNodeWithTag("settings_autopilot_restricted_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_app_info_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_live_tv_switch"))
        composeRule.onNodeWithTag("settings_live_tv_switch").assertIsOff()
    }

    @Test
    fun `TraktAuthManager builds query-param QR URL, generates 480px QR bitmap, verifies token handshake, and refreshes on 401`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesDataStore(context)
        prefs.clearTraktTokens()

        val capturedTokenBodies = mutableListOf<String>()
        var verifiedBearerHeader: String? = null
        var verifiedApiKeyHeader: String? = null
        var calendarAttempts = 0
        var refreshCalled = false
        val jsonMedia = "application/json".toMediaType()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                val bodyStr = req.body?.let { body ->
                    val buf = Buffer()
                    body.writeTo(buf)
                    buf.readUtf8()
                }.orEmpty()
                val (code, payload) = when {
                    path == "/oauth/device/code" -> 200 to """
                        {"device_code":"dev_123","user_code":"ABCD1234","verification_url":"https://trakt.tv/activate","expires_in":600,"interval":1}
                    """.trimIndent()
                    path == "/oauth/device/token" -> {
                        capturedTokenBodies.add(bodyStr)
                        val nowSec = System.currentTimeMillis() / 1000L
                        200 to """
                            {"access_token":"tok_access_999","token_type":"bearer","expires_in":7776000,"refresh_token":"tok_refresh_888","created_at":$nowSec}
                        """.trimIndent()
                    }
                    path == "/users/settings" -> {
                        verifiedBearerHeader = req.header("Authorization")
                        verifiedApiKeyHeader = req.header("trakt-api-key")
                        200 to """{"user":{"username":"trakt_tester","name":"Trakt Tester"}}"""
                    }
                    path == "/oauth/token" -> {
                        refreshCalled = true
                        val nowSec = System.currentTimeMillis() / 1000L
                        200 to """
                            {"access_token":"tok_access_refreshed","token_type":"bearer","expires_in":7776000,"refresh_token":"tok_refresh_new","created_at":$nowSec}
                        """.trimIndent()
                    }
                    path.startsWith("/calendars/my/shows/") -> {
                        calendarAttempts += 1
                        if (req.header("Authorization") == "Bearer tok_access_999") {
                            401 to """{"error":"invalid_token"}"""
                        } else {
                            200 to """
                                [{"first_aired":"2026-11-29T02:00:00.000Z","episode":{"season":2,"number":4,"title":"Woe's Hollow","runtime":52},"show":{"title":"Severance","ids":{"trakt":154911,"tmdb":95396,"imdb":"tt11280740","slug":"severance"}}}]
                            """.trimIndent()
                        }
                    }
                    else -> 404 to "{}"
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(payload.toResponseBody(jsonMedia))
                    .build()
            })
            .build()

        val auth = TraktAuthManager(
            prefs = prefs,
            client = mockClient,
            clientIdProvider = { "id_real_123" },
            clientSecretProvider = { "secret_real_456" }
        )
        val codeResult = auth.requestDeviceCodeResult()
        assertTrue("Expected device code Success, got $codeResult", codeResult is TraktDeviceCodeResult.Success)
        val deviceCode = (codeResult as TraktDeviceCodeResult.Success).code
        assertEquals("https://trakt.tv/activate/ABCD1234", deviceCode.activationQrUrl)

        val qrBitmap = QrCodeGenerator.generateQrBitmap(deviceCode.activationQrUrl)
        assertNotNull("Expected non-null QR bitmap", qrBitmap)
        assertEquals(480, qrBitmap!!.width)
        assertEquals(480, qrBitmap.height)

        val pollResult = auth.pollForAccessToken(deviceCode, initialDelayOverrideMs = 0L)
        assertTrue("Expected verified Success, got $pollResult", pollResult is TraktPollResult.Success)
        assertEquals("trakt_tester", (pollResult as TraktPollResult.Success).verifiedUsername)

        val tokenPayload = JSONObject(capturedTokenBodies.single())
        assertEquals("dev_123", tokenPayload.getString("code"))
        assertEquals("id_real_123", tokenPayload.getString("client_id"))
        assertEquals("secret_real_456", tokenPayload.getString("client_secret"))
        assertEquals("Bearer tok_access_999", verifiedBearerHeader)
        assertEquals("id_real_123", verifiedApiKeyHeader)

        val hub = TraktHubManager(authManager = auth, client = mockClient)
        val calendarEntries = hub.fetchCalendarShows(startDateIso = "2026-11-28", days = 14)
        assertTrue("Expected automatic token refresh on 401", refreshCalled)
        assertEquals(2, calendarAttempts)
        assertEquals(1, calendarEntries.size)
        assertEquals("Severance", calendarEntries.first().title)
        assertEquals("S02E04", calendarEntries.first().codeLabel)
    }

    @Test
    fun `85 percent watched threshold delays completion and does not mark items watched at launch`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(51L * 60_000L, WatchCompletionWorker.calculateAutoWatchDelayMs(60))
        assertEquals(85L * 60_000L, WatchCompletionWorker.calculateAutoWatchDelayMs(100))

        assertTrue(EmberWatchedStore.loadLocal(context, "movie/999999").isEmpty())
        assertTrue(EmberWatchedStore.loadLocal(context, "show/999999").isEmpty())
    }

    @Test
    fun `EmberHomeScreen renders catalog cards cleanly on TV layout`() {
        val sampleCard = EmberCard(
            key = "show/95396",
            type = "show",
            title = "Severance",
            year = 2022,
            imdb = 8.7,
            quality = "4k"
        )
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberHomeScreen(
                    state = EmberUiState(cards = listOf(sampleCard), totalResults = 1),
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onOpenTitle = {},
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_home_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("poster_card_show/95396").assertIsDisplayed()
    }

    @Test
    fun `EmberTraktScreen renders inline QR card cleanly when disconnected`() {
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTraktScreen(
                    state = EmberUiState(
                        isTraktConfigured = true,
                        isTraktSecretConfigured = true,
                        isTraktConnected = false,
                        traktDeviceCode = TraktDeviceCode(
                            deviceCode = "dev_abc",
                            userCode = "QR987654",
                            verificationUrl = "https://trakt.tv/activate",
                            expiresInSec = 600,
                            intervalSec = 5
                        )
                    ),
                    onConnectTrakt = {},
                    onCancelPairing = {},
                    onOpenSettings = {},
                    onRefreshTrakt = {},
                    onSelectTab = {},
                    onOpenUpNext = {},
                    onMarkUpNextWatched = {},
                    onOpenCalendarEntry = {},
                    onOpenCard = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trakt_inline_qr_card").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_inline_user_code").assertIsDisplayed()
        composeRule.onNodeWithTag("connect_trakt_button").assertIsEnabled()
        composeRule.onNodeWithTag("trakt_open_settings_button").assertDoesNotExist()
    }

    @Test
    fun `EmberTraktScreen renders connected Up Next and Calendar views cleanly`() {
        val upNext = TraktUpNextCard(
            upNext = UpNextItem(
                title = "Severance",
                showMediaKey = "tv_95396",
                tmdbId = 95396,
                traktId = 154911,
                imdbId = "tt11280740",
                seasonNumber = 2,
                episodeNumber = 3,
                episodeTitle = "Who Is Alive?"
            ),
            emberCard = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022),
            posterUrl = null,
            hasHeatVod = true,
            hasVodUltra = true
        )
        val calendarEntry = CalendarEntry(
            id = "cal_154911_2_4",
            mediaKey = "tv_95396",
            title = "Severance",
            mediaType = MediaType.SHOW,
            tmdbId = 95396,
            traktId = 154911,
            seasonNumber = 2,
            episodeNumber = 4,
            episodeTitle = "Woe's Hollow",
            airDate = "2026-11-29"
        )
        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTraktScreen(
                    state = EmberUiState(
                        isTraktConfigured = true,
                        isTraktSecretConfigured = true,
                        isTraktConnected = true,
                        traktUsername = "vsee_viewer",
                        selectedTraktTab = "calendar",
                        traktUpNext = listOf(upNext),
                        traktCalendar = listOf(calendarEntry)
                    ),
                    onConnectTrakt = {},
                    onRefreshTrakt = {},
                    onSelectTab = {},
                    onOpenUpNext = {},
                    onMarkUpNextWatched = {},
                    onOpenCalendarEntry = {},
                    onOpenCard = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_trakt_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_tab_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_calendar_cal_154911_2_4").assertIsDisplayed()
    }

    @Test
    fun `EmberTitleOverlay lights up only verified available VOD chips and strictly gates episodes`() {
        val card = EmberCard(key = "show/95396", type = "show", title = "Severance", year = 2022)
        val heatOnlyDetail = EmberTitleDetail(
            card = card,
            overview = "Mark leads a team of office workers whose memories have been surgically divided.",
            apps = listOf(EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"))
        )
        val dualAppDetail = heatOnlyDetail.copy(
            apps = listOf(
                EmberAppAvailability(key = "heatvod", name = "Heat VOD", quality = "4K"),
                EmberAppAvailability(key = "heatvod_ultra", name = "VOD Ultra", quality = "1080p")
            )
        )
        assertTrue(EmberAvailability.hasHeatVod(heatOnlyDetail))
        assertFalse(EmberAvailability.hasVodUltra(heatOnlyDetail))

        val heatOnlySeason = EmberSeason(
            number = 1,
            sources = listOf("heatvod"),
            episodes = listOf(
                EmberEpisode(episode = 1, title = "Good News About Hell", heatId = "ep_1001"),
                EmberEpisode(episode = 2, title = "Half Loop", heatId = "")
            )
        )
        val emptySourcesSeason = EmberSeason(number = 2, sources = emptyList(), episodes = heatOnlySeason.episodes)
        val ultraSeason = EmberSeason(number = 3, sources = listOf("heatvod_ultra"), episodes = heatOnlySeason.episodes)

        assertTrue(EmberAvailability.episodeAvailableOnHeatVod(heatOnlyDetail, heatOnlySeason.episodes[0]))
        assertFalse(EmberAvailability.episodeAvailableOnHeatVod(heatOnlyDetail, heatOnlySeason.episodes[1]))
        assertFalse(EmberAvailability.episodeAvailableOnVodUltra(heatOnlyDetail, heatOnlySeason))
        // Even on a dual-app show, empty or heat-only season sources must NOT light up VOD Ultra
        assertFalse(EmberAvailability.episodeAvailableOnVodUltra(dualAppDetail, heatOnlySeason))
        assertFalse(EmberAvailability.episodeAvailableOnVodUltra(dualAppDetail, emptySourcesSeason))
        assertTrue(EmberAvailability.episodeAvailableOnVodUltra(dualAppDetail, ultraSeason))

        val epIntent = HeatVodLauncher.heatVodEpisode(
            showId = card.contentId,
            showTitle = card.title,
            season = 1,
            episode = 1,
            index = 0,
            ids = arrayListOf("ep_1001"),
            titles = arrayListOf("1. Good News About Hell")
        )
        assertEquals("95396", epIntent.getStringExtra("movieContentId"))
        assertEquals(0, epIntent.getIntExtra("episodeIndex", -1))
        assertEquals(listOf("ep_1001"), epIntent.getStringArrayListExtra("episodeList"))
        assertEquals(listOf("1. Good News About Hell"), epIntent.getStringArrayListExtra("episodeTitleList"))

        composeRule.setContent {
            VSeeTrakrTheme(darkTheme = true) {
                EmberTitleOverlay(
                    state = EmberUiState(
                        activeCard = card,
                        activeDetail = heatOnlyDetail,
                        activeSeasons = listOf(heatOnlySeason),
                        selectedSeasonNumber = 1,
                        isDetailLoading = false,
                        isTraktConnected = true
                    ),
                    onClose = {},
                    onSelectSeason = {},
                    onLaunchHeatVod = { _, _, _ -> },
                    onSearchHeatVod = {},
                    onLaunchVodUltra = { _, _, _ -> },
                    onPlayTrailer = {},
                    onToggleMovieWatched = {},
                    onToggleEpisodeWatched = { _, _, _ -> },
                    onToggleTraktWatchlist = {},
                    onToggleVseeList = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vod_chip_heatvod").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_chip_vodultra").assertDoesNotExist()
        composeRule.onNodeWithTag("watch_heat_vod_button").assertIsDisplayed()
        composeRule.onNodeWithTag("search_heat_vod_button").assertDoesNotExist()
        composeRule.onNodeWithTag("watch_vod_ultra_button").assertDoesNotExist()
        composeRule.onNodeWithTag("consolidated_watchlist_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("trakt_watchlist_toggle_button").assertDoesNotExist()
    }
}
